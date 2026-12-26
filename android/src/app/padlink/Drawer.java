package app.padlink;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The in-game menu: slides in from the right over a dimmed controller. */
final class Drawer extends FrameLayout {
    interface Host {
        void layoutPicked(Layout l);
        void settingsChanged();
        void recenter();
        void editLayout();
        void pickBackground();
        void clearBackground();
        void leave();
    }

    private final View scrim;
    private final ScrollView panel;
    private final float panelW;
    private boolean open;
    private final Host host;

    /** The panel's own background: rounded on its free side, in the surface colour. */
    private static final class Back extends LinearLayout {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Runnable tick = this::invalidate;

        Back(Context c) { super(c); setWillNotDraw(false); setOrientation(VERTICAL); }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float rad = Ui.dpf(getContext(), 20);
            r.set(0, 0, getWidth() + rad, getHeight());
            p.setColor(ThemeState.c[Theme.BG1]);
            c.drawRoundRect(r, rad, rad, p);
        }
    }

    Drawer(Context c, Prefs prefs, Host host) {
        super(c);
        this.host = host;
        panelW = Ui.dpf(c, 380);
        setVisibility(GONE);

        scrim = new View(c);
        scrim.setBackgroundColor(0xFF000000);
        scrim.setAlpha(0f);
        scrim.setOnClickListener(v -> close());
        addView(scrim, Ui.fill());

        panel = new ScrollView(c);
        panel.setVerticalScrollBarEnabled(false);
        panel.setOverScrollMode(OVER_SCROLL_NEVER);
        panel.setClipToPadding(false);
        Back body = new Back(c);
        int pad = Ui.dp(c, 20);
        body.setPadding(pad, Ui.dp(c, 14), pad, Ui.dp(c, 24));

        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(c, "MENU", Theme.TEXT, 22, true);
        title.setLetterSpacing(0.2f);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Ui.Chip done = new Ui.Chip(c, "Resume");
        done.setSelectedAnimated(true, false);
        done.setOnClickListener(v -> close());
        head.addView(done);
        body.addView(head);

        body.addView(label(c, "Layout"));
        body.addView(Ui.layoutPicker(c, prefs, l -> host.layoutPicked(l)));
        Ui.Chip edit = new Ui.Chip(c, "Edit buttons");
        edit.setOnClickListener(v -> { close(); host.editLayout(); });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(-1, -2);
        elp.topMargin = Ui.dp(c, 12);
        body.addView(edit, elp);
        body.addView(label(c, "Background picture"));
        body.addView(Ui.background(c, prefs, host::settingsChanged, host::pickBackground, host::clearBackground));
        body.addView(label(c, "Theme"));
        body.addView(Ui.themePicker(c, prefs, null));
        body.addView(label(c, "Racing"));
        body.addView(Ui.racing(c, prefs, host::settingsChanged, host::recenter));
        body.addView(label(c, "Comfort"));
        body.addView(Ui.comfort(c, prefs, host::settingsChanged));

        Ui.Chip leave = new Ui.Chip(c, "Disconnect and leave");
        leave.setOnClickListener(v -> { close(); host.leave(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 20);
        body.addView(leave, lp);

        panel.addView(body, new FrameLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams((int) panelW, -1, Gravity.END);
        addView(panel, pl);

        setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            panel.setPadding(0, i.top, i.right, i.bottom);
            return ins;
        });
    }

    private int sections;

    private TextView label(Context c, String s) {
        TextView t = Ui.sectionLabel(c, ++sections, s);
        t.setPadding(Ui.dp(c, 2), Ui.dp(c, 26), 0, Ui.dp(c, 10));
        return t;
    }

    boolean isOpen() { return open; }

    void open() {
        if (open) return;
        open = true;
        setVisibility(VISIBLE);
        panel.setTranslationX(panelW);
        panel.animate().translationX(0).setDuration(300).setInterpolator(new DecelerateInterpolator(2.2f)).start();
        scrim.animate().alpha(0.55f).setDuration(300).start();
    }

    void close() {
        if (!open) return;
        open = false;
        panel.animate().translationX(panelW).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        scrim.animate().alpha(0f).setDuration(220).withEndAction(() -> { if (!open) setVisibility(GONE); }).start();
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return true; } // never let touches fall through to the pad
}
