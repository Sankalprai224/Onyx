package app.padlink;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** One activity, two screens: Home (connect, choose) and Pad (play). */
public class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Prefs prefs;
    private Link link;

    private FrameLayout root;
    private HomeView home;
    private FrameLayout padScreen;
    private PadView pad;
    private Drawer drawer;

    private boolean playing;
    private boolean connecting;
    private int attempt;
    private Discover discover;
    private Rumble rumble;
    private boolean autoTried;
    private String connectingCode;
    private Discover.Pc connectingPc;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        link = new Link(this);
        ThemeState.set(Theme.byId(prefs.themeId), false);

        root = new FrameLayout(this);
        root.addView(new Ui.Backdrop(this), Ui.fill());

        home = new HomeView(this, prefs, new HomeView.Host() {
            @Override public void play(String host, String code) { connect(host, code); }
            @Override public void layoutPicked(Layout l) { if (pad != null) pad.setLayout(l); }
            @Override public void settingsChanged() { applySettings(); }
            @Override public void pickBackground() { chooseBackground(); }
            @Override public void clearBackground() { removeBackground(); }
        });
        root.addView(home, Ui.fill());

        padScreen = new FrameLayout(this);
        padScreen.setVisibility(View.GONE);
        pad = new PadView(this, link, prefs);
        pad.setHost(() -> drawer.open());
        padScreen.addView(pad, Ui.fill());
        drawer = new Drawer(this, prefs, new Drawer.Host() {
            @Override public void layoutPicked(Layout l) { pad.setLayout(l); }
            @Override public void settingsChanged() { applySettings(); }
            @Override public void recenter() { pad.recenterTilt(); }
            @Override public void editLayout() { pad.startEdit(); }
            @Override public void pickBackground() { chooseBackground(); }
            @Override public void clearBackground() { removeBackground(); }
            @Override public void leave() { leavePad(); }
        });
        padScreen.addView(drawer, Ui.fill());
        root.addView(padScreen, Ui.fill());

        setContentView(root);
        getWindow().setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.preferredRefreshRate = 120f; // smoothest touch response the screen can give
        getWindow().setAttributes(lp);

        link.setListener(this::onPing);
        rumble = new Rumble(this, prefs);
        link.setRumbleListener(rumble::onRumble);
        link.setTelemetryListener((kerb, slip, shift) -> { rumble.onTelemetry(kerb, slip, shift); pad.postInvalidateOnAnimation(); });
        pad.setRumble(rumble);
        discover = new Discover(this);
        home.post(home::enter);
    }

    private static final int REQ_BG = 7;

    private void removeBackground() {
        new java.io.File(getFilesDir(), "bg.jpg").delete();
        pad.reloadBackground();
        home.refreshBackground();
    }

    private void chooseBackground() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_BG);
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, "No picture picker found", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    /** Copies the chosen picture, scaled down to what a phone screen can show, into the app's own storage. */
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_BG || res != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri u = data.getData();
        new Thread(() -> {
            try {
                android.graphics.Bitmap b = android.graphics.ImageDecoder.decodeBitmap(
                        android.graphics.ImageDecoder.createSource(getContentResolver(), u), (dec, info, src) -> {
                            int w = info.getSize().getWidth(), h = info.getSize().getHeight(), max = Math.max(w, h);
                            if (max > 2400) dec.setTargetSize(Math.round(w * 2400f / max), Math.round(h * 2400f / max));
                            dec.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                java.io.File tmp = new java.io.File(getFilesDir(), "bg.tmp");
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
                    b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o);
                }
                tmp.renameTo(new java.io.File(getFilesDir(), "bg.jpg"));
                ui.post(() -> { pad.reloadBackground(); home.refreshBackground(); });
            } catch (Exception e) {
                ui.post(() -> android.widget.Toast.makeText(this, "Couldn't use that picture", android.widget.Toast.LENGTH_SHORT).show());
            }
        }, "padlink-bg-save").start();
    }

    private void applySettings() {
        link.setSlot(prefs.slot);
        pad.relayout();
    }

    // ---------------- connecting ----------------

    /** The player this phone takes: the first free one on the PC when set to Auto, else the chosen one. */
    private int joinSlot() {
        if (prefs.slotAuto && connectingPc != null && connectingPc.busy >= 0) {
            for (int i = 0; i < 4; i++) if ((connectingPc.busy & (1 << i)) == 0) { prefs.slot = i; return i; }
        }
        return prefs.slot;
    }

    private void connect(String host, String code) {
        if (connecting) return;
        connecting = true;
        connectingCode = code;
        connectingPc = null;
        for (Discover.Pc p : home.pcs()) if (p.host.equals(host)) connectingPc = p;
        final int mine = ++attempt;
        home.setConnecting();
        home.setStatus("Connecting…", 0xFFF5B942);
        new Thread(() -> {
            try {
                link.open(host, code, joinSlot());
            } catch (Exception e) {
                ui.post(() -> failConnect(mine, "That address isn't valid. Use the one the receiver printed."));
                return;
            }
            ui.post(() -> {
                if (mine != attempt) return;
                // ask for a reply right away and a few more times; the first answer means we're in
                int[] at = {0, 200, 500, 900, 1400, 2000};
                for (int t : at) ui.postDelayed(() -> { if (connecting && mine == attempt) link.pingNow(); }, t);
                ui.postDelayed(() -> {
                    if (connecting && mine == attempt) {
                        link.close();
                        failConnect(mine, "No reply from the PC. Check that the receiver is running, the address is right, and the code matches.");
                    }
                }, 3200);
            });
        }, "padlink-open").start();
    }

    private void failConnect(int mine, String msg) {
        if (mine != attempt) return;
        connecting = false;
        home.showError(msg);
        home.setStatus("Not connected", 0xFF8A8F98);
    }

    private void onPing(int ms) {
        if (connecting && ms > 0) { // first reply: connected
            connecting = false;
            prefs.rememberHost(prefs.host);
            prefs.save();
            if (connectingPc != null && connectingCode != null) { // paired: next time this PC connects by itself
                prefs.putPc(connectingPc.id, connectingCode);
                home.setPcs(home.pcs());
            }
            home.setSuccess();
            ui.postDelayed(this::showPad, 480);
        }
        pad.setPing(ms);
        if (ms > 0) home.setStatus("Connected · " + ms + " ms", 0xFF5BD16B);
        else if (!connecting && link.isOpen()) home.setStatus("Connection lost", 0xFFFF6B6B);
    }

    // ---------------- screens ----------------

    private void showPad() {
        if (playing) return;
        playing = true;
        discover.stop();
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) {
            c.hide(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.ime());
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        }
        link.setPlaying(true);
        padScreen.setAlpha(0f);
        padScreen.setScaleX(1.04f);
        padScreen.setScaleY(1.04f);
        padScreen.setVisibility(View.VISIBLE);
        padScreen.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
        home.animate().alpha(0f).setDuration(260).withEndAction(() -> home.setVisibility(View.INVISIBLE)).start();
    }

    private void leavePad() {
        if (!playing) return;
        playing = false;
        startDiscovery();
        pad.releaseAll();
        link.setPlaying(false);
        link.close();
        home.setIdle();
        home.setStatus("Not connected", 0xFF8A8F98);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        WindowInsetsController c = getWindow().getInsetsController();
        if (c != null) c.show(android.view.WindowInsets.Type.systemBars());
        home.setVisibility(View.VISIBLE);
        home.animate().alpha(1f).setDuration(320).start();
        padScreen.animate().alpha(0f).setDuration(260).withEndAction(() -> padScreen.setVisibility(View.GONE)).start();
    }

    @Override public void onBackPressed() {
        if (playing) {
            if (pad.isEditing()) pad.endEdit();
            else if (drawer.isOpen()) drawer.close();
            else { pad.releaseAll(); drawer.open(); }
        } else {
            super.onBackPressed();
        }
    }

    @Override protected void onPause() {
        if (pad != null) { pad.releaseAll(); pad.stopTilt(); }
        if (rumble != null) rumble.stop(); // never leave a button held on the PC when the app is covered
        super.onPause();
    }

    /** Looks for PCs while the first screen is showing, and joins a paired one on its own. */
    private void startDiscovery() {
        if (discover == null || playing) return;
        discover.start(pcs -> {
            home.setPcs(pcs);
            if (playing || connecting || autoTried || !prefs.autoConnect) return;
            for (Discover.Pc pc : pcs) {
                String code = prefs.pcCode(pc.id);
                if (code != null) {
                    autoTried = true; // once per launch: leaving the pad on purpose must not bounce back in
                    home.connectTo(pc, code);
                    return;
                }
            }
        });
    }

    @Override protected void onStop() {
        if (discover != null) discover.stop();
        link.setPlaying(false); // stop streaming while the app is not on screen; the PC releases held buttons itself
        super.onStop();
    }

    @Override protected void onStart() {
        super.onStart();
        if (playing) link.setPlaying(true);
        if (pad != null) pad.updateTilt();
        startDiscovery();
    }

    @Override protected void onDestroy() {
        link.close();
        super.onDestroy();
    }
}
