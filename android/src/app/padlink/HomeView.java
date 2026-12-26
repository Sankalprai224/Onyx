package app.padlink;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.content.res.ColorStateList;

/** The first screen: connect to the PC, pick a layout and a theme, tune the comfort settings. */
final class HomeView extends ScrollView {
    interface Host {
        void play(String host, String code);
        void layoutPicked(Layout l);
        void settingsChanged();
        void pickBackground();
        void clearBackground();
    }

    /** Connection state as a small pill: a coloured dot and a line of text. */
    static final class Status extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Runnable tick = this::invalidate;
        private String text = "Not connected";
        private int dot = 0xFF8A8F98;

        Status(Context c) { super(c); }

        void set(String t, int color) {
            text = t;
            dot = color;
            setContentDescription(t);
            requestLayout();
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            p.setTextSize(12 * d);
            p.setTypeface(Typeface.MONOSPACE);
            setMeasuredDimension((int) (p.measureText(text) + 44 * d), (int) (34 * d));
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            r.set(0, 0, getWidth(), getHeight());
            p.setStyle(Paint.Style.FILL);
            p.setColor(ThemeState.c[Theme.SURFACE_HI]);
            c.drawRoundRect(r, 10 * d, 10 * d, p);
            p.setColor(dot);
            c.drawCircle(15 * d, getHeight() / 2f, 4.5f * d, p);
            p.setColor(ThemeState.c[Theme.TEXT]);
            p.setTextSize(12 * d);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(text, 28 * d, getHeight() / 2f - (p.ascent() + p.descent()) / 2f, p);
        }
    }

    private final Host host;
    private final Prefs prefs;
    final Ui.Cta cta;
    private final EditText hostField, codeField;
    private final Status status;
    private final TextView error;
    private final TextView help;
    private final ImageView bgPreview;
    private final TextView bgEmpty;
    private final LinearLayout pcBox, pcRows;
    private final TextView pcEmpty;
    private final LinearLayout content;
    private boolean entered;

    HomeView(Context c, Prefs prefs, Host host) {
        super(c);
        this.prefs = prefs;
        this.host = host;
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setFillViewport(true);
        setClipToPadding(false);

        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(c, 20);
        content.setPadding(side, Ui.dp(c, 16), side, Ui.dp(c, 28));
        addView(content, new LayoutParams(-1, -2));

        // header
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        // The app icon itself, in a rounded tile: the same icon as on the launcher.
        ImageView logo = new ImageView(c);
        android.graphics.drawable.LayerDrawable tile = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                c.getDrawable(R.drawable.ic_background), c.getDrawable(R.drawable.ic_foreground_art)});
        int grow = -Ui.dp(c, 9); // the launcher crops the art to a window; this tile shows all of it, so draw the foreground larger
        tile.setLayerInset(1, grow, grow, grow, grow);
        logo.setImageDrawable(tile);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setClipToOutline(true);
        logo.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.22f);
            }
        });
        logo.setContentDescription("Onyx");
        head.addView(logo, new LinearLayout.LayoutParams(Ui.dp(c, 64), Ui.dp(c, 64)));
        LinearLayout titles = new LinearLayout(c);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView word = Ui.text(c, "ONYX", Theme.TEXT, 30, true);
        word.setLetterSpacing(0.22f);
        titles.addView(word);
        TextView sub = Ui.text(c, "PHONE  \u2192  PC CONTROLLER", Theme.TEXT_DIM, 11, false);
        sub.setTypeface(Typeface.MONOSPACE);
        sub.setLetterSpacing(0.1f);
        sub.setPadding(0, Ui.dp(c, 6), 0, 0);
        titles.addView(sub);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Ui.dp(c, 16);
        head.addView(titles, tl);
        content.addView(head);

        // connect, with the connection state beside its title
        status = new Status(c);
        LinearLayout connectHead = new LinearLayout(c);
        connectHead.setGravity(Gravity.BOTTOM);
        TextView ct = section(c, "Connect");
        connectHead.addView(ct, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.bottomMargin = Ui.dp(c, 4);
        connectHead.addView(status, sl);
        content.addView(connectHead);
        Ui.Card card = new Ui.Card(c, Theme.SURFACE);
        pcBox = new LinearLayout(c);
        pcBox.setOrientation(LinearLayout.VERTICAL);
        pcBox.addView(caption(c, "On this Wi-Fi"));
        pcRows = new LinearLayout(c);
        pcRows.setOrientation(LinearLayout.VERTICAL);
        pcBox.addView(pcRows);
        pcEmpty = Ui.text(c, "Looking for your PC… Open Onyx on it and keep both on the same Wi-Fi.", Theme.TEXT_DIM, 13, false);
        pcEmpty.setLineSpacing(0, 1.15f);
        pcBox.addView(pcEmpty);
        pcBox.setPadding(0, 0, 0, Ui.dp(c, 20));
        card.addView(pcBox);
        card.addView(caption(c, "PC address (if it isn't listed above)"));
        hostField = Ui.field(c, "e.g. 192.168.1.20", true);
        hostField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hostField.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        hostField.setText(prefs.host);
        card.addView(hostField, new LinearLayout.LayoutParams(-1, -2));
        if (!prefs.recent.isEmpty() && !prefs.recent.equals(prefs.host)) {
            HorizontalScrollView sv = new HorizontalScrollView(c);
            sv.setHorizontalScrollBarEnabled(false);
            LinearLayout row = new LinearLayout(c);
            for (String h : prefs.recent.split(",")) {
                if (h.isEmpty() || h.equals(prefs.host)) continue;
                Ui.Chip ch = new Ui.Chip(c, h);
                ch.setContentDescription("Use address " + h);
                ch.setOnClickListener(v -> hostField.setText(h));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(c, 8);
                row.addView(ch, lp);
            }
            sv.addView(row);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, 10);
            card.addView(sv, lp);
        }
        TextView cap2 = caption(c, "Pairing code");
        cap2.setPadding(0, Ui.dp(c, 18), 0, 0);
        card.addView(cap2);
        codeField = Ui.field(c, "XXXX-XXXX", true);
        codeField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        codeField.setImeOptions(EditorInfo.IME_ACTION_GO);
        codeField.setLetterSpacing(0.12f);
        codeField.setText(prefs.code);
        codeField.addTextChangedListener(new TextWatcher() {
            boolean busy;
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c2) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c2) { }
            @Override public void afterTextChanged(Editable e) {
                if (busy) return;
                busy = true;
                String raw = e.toString().toUpperCase().replaceAll("[^A-Z0-9]", "");
                if (raw.length() > 8) raw = raw.substring(0, 8);
                String f = raw.length() > 4 ? raw.substring(0, 4) + "-" + raw.substring(4) : raw;
                if (!f.equals(e.toString())) e.replace(0, e.length(), f);
                busy = false;
            }
        });
        card.addView(codeField, new LinearLayout.LayoutParams(-1, -2));
        help = Ui.text(c, "On Burrow or another network? Enter the PC's address. The code is shown in the Onyx window on your PC.",
                Theme.TEXT_DIM, 12.5f, false);
        help.setLineSpacing(0, 1.15f);
        help.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 16));
        card.addView(help);
        cta = new Ui.Cta(c);
        cta.setLabel("Connect & play");
        cta.setOnClickListener(v -> tryPlay());
        codeField.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_GO) { cta.performClick(); return true; }
            return false;
        });
        card.addView(cta, new LinearLayout.LayoutParams(-1, -2));
        error = Ui.text(c, "", Theme.TEXT, 13, false);
        error.setTextColor(0xFFFF6B6B);
        error.setVisibility(GONE);
        error.setLineSpacing(0, 1.15f);
        error.setPadding(0, Ui.dp(c, 12), 0, 0);
        card.addView(error);
        content.addView(card, new LinearLayout.LayoutParams(-1, -2));

        // layouts
        content.addView(section(c, "Layout"));
        content.addView(Ui.layoutPicker(c, prefs, l -> host.layoutPicked(l)));

        // themes
        content.addView(section(c, "Theme"));
        content.addView(Ui.themePicker(c, prefs, null));

        // your own picture behind the controller
        content.addView(section(c, "Background picture"));
        Ui.Card bgCard = new Ui.Card(c, Theme.SURFACE);
        bgPreview = new ImageView(c);
        bgPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bgPreview.setClipToOutline(true);
        bgPreview.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dpf(v.getContext(), 12));
            }
        });
        bgPreview.setBackgroundColor(ThemeState.c[Theme.SURFACE_HI]);
        bgCard.addView(bgPreview, new LinearLayout.LayoutParams(-1, Ui.dp(c, 120)));
        bgEmpty = Ui.text(c, "No picture yet. Pick one and the controller sits on top of it; buttons get a soft plate so they stay easy to see.",
                Theme.TEXT_DIM, 12.5f, false);
        bgEmpty.setLineSpacing(0, 1.15f);
        bgEmpty.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 6));
        bgCard.addView(bgEmpty);
        LinearLayout.LayoutParams bgLp = new LinearLayout.LayoutParams(-1, -2);
        bgLp.topMargin = Ui.dp(c, 6);
        bgCard.addView(Ui.background(c, prefs, host::settingsChanged, host::pickBackground, host::clearBackground), bgLp);
        content.addView(bgCard, new LinearLayout.LayoutParams(-1, -2));
        refreshBackground();

        // comfort
        content.addView(section(c, "Comfort"));
        Ui.Card comfort = new Ui.Card(c, Theme.SURFACE);
        comfort.setPadding(Ui.dp(c, 18), Ui.dp(c, 8), Ui.dp(c, 18), Ui.dp(c, 8));
        comfort.addView(Ui.comfort(c, prefs, host::settingsChanged));
        content.addView(comfort, new LinearLayout.LayoutParams(-1, -2));

        TextView foot = Ui.text(c, "Packets are signed with your pairing code. Works on the same Wi-Fi, or over Burrow.",
                Theme.TEXT_DIM, 12, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(Ui.dp(c, 12), Ui.dp(c, 24), Ui.dp(c, 12), 0);
        content.addView(foot);

        setOnApplyWindowInsetsListener((v, ins) -> {
            android.graphics.Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.ime());
            setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    private int sections;

    private TextView section(Context c, String s) {
        TextView t = Ui.sectionLabel(c, ++sections, s);
        t.setPadding(Ui.dp(c, 4), Ui.dp(c, 28), 0, Ui.dp(c, 12));
        return t;
    }

    private TextView caption(Context c, String s) {
        TextView t = Ui.text(c, s, Theme.TEXT_DIM, 13, true);
        t.setPadding(Ui.dp(c, 2), 0, 0, Ui.dp(c, 8));
        return t;
    }

    /** Staggered entrance. Called once when the screen first appears. */
    void enter() {
        if (entered) return;
        entered = true;
        for (int i = 0; i < content.getChildCount(); i++) Ui.rise(content.getChildAt(i), 60L * i);
    }

    /** Shows the saved background picture, or a hint when there is none. */
    void refreshBackground() {
        final java.io.File f = new java.io.File(getContext().getFilesDir(), "bg.jpg");
        bgEmpty.setVisibility(f.exists() ? GONE : VISIBLE);
        if (!f.exists()) { bgPreview.setImageDrawable(null); return; }
        new Thread(() -> {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 4;
            final android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(f.getPath(), o);
            post(() -> bgPreview.setImageBitmap(b));
        }, "padlink-bg-preview").start();
    }

    private java.util.List<Discover.Pc> pcs = new java.util.ArrayList<>();

    /** The PCs found on the network, as tappable rows. A paired one connects in a single tap. */
    void setPcs(java.util.List<Discover.Pc> list) {
        pcs = list;
        Context c = getContext();
        pcRows.removeAllViews();
        pcEmpty.setVisibility(list.isEmpty() ? VISIBLE : GONE);
        for (Discover.Pc pc : list) {
            boolean paired = prefs.pcCode(pc.id) != null;
            View row = pcRow(c, pc, paired);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(c, 8);
            pcRows.addView(row, lp);
        }
    }

    private View pcRow(Context c, Discover.Pc pc, boolean paired) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(c, 16), pv = Ui.dp(c, 12);
        row.setPadding(ph, pv, ph, pv);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(Ui.dpf(c, 14));
        bg.setColor(ThemeState.c[Theme.SURFACE_HI]);
        row.setBackground(bg);
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        TextView name = Ui.text(c, pc.name, Theme.TEXT, 15.5f, true);
        name.setSingleLine();
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(name);
        int taken = pc.busy > 0 ? Integer.bitCount(pc.busy) : 0;
        String who = taken > 0 ? " · " + taken + (taken == 1 ? " player" : " players") + " connected" : "";
        TextView sub = Ui.text(c, (paired ? "Paired · tap to connect" : pc.code != null ? "Pairing is open · tap to connect" : "Tap to pair · you'll type a code once") + who, Theme.TEXT_DIM, 12.5f, false);
        sub.setPadding(0, Ui.dp(c, 2), 0, 0);
        t.addView(sub);
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView go = Ui.text(c, "\u203A", Theme.ACCENT, 26, true);
        row.addView(go);
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(pc.name + (paired ? ", paired, tap to connect" : ", tap to pair"));
        row.setOnClickListener(v -> pick(pc));
        Ui.press(row);
        return row;
    }

    java.util.List<Discover.Pc> pcs() { return pcs; }

    /** Fills the address and, if this PC is already paired, the code, then connects. */
    void pick(Discover.Pc pc) {
        if (cta.state() == Ui.Cta.LOADING) return;
        hostField.setText(pc.host);
        String saved = prefs.pcCode(pc.id);
        if (saved == null && pc.code != null) saved = pc.code; // the PC is offering to pair: no typing
        if (saved != null) {
            codeField.setText(saved);
            tryPlay();
        } else {
            codeField.setText("");
            codeField.requestFocus();
            help.setText("Type the pairing code shown in Onyx on " + pc.name + ". You only do this once.");
            android.view.inputmethod.InputMethodManager im = getContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (im != null) im.showSoftInput(codeField, 0);
        }
    }

    /** Connects without a tap: used when a paired PC shows up. */
    void connectTo(Discover.Pc pc, String code) {
        hostField.setText(pc.host);
        codeField.setText(code);
        tryPlay();
    }

    private void tryPlay() {
        if (cta.state() == Ui.Cta.LOADING) return;
        String h = hostField.getText().toString().trim();
        String code = codeField.getText().toString().replace("-", "");
        if (h.isEmpty()) { fail("Enter your PC's address.", hostField); return; }
        if (code.length() != 8) { fail("The pairing code has 8 letters and numbers.", codeField); return; }
        error.setVisibility(GONE);
        hideKeyboard();
        prefs.host = h;
        prefs.code = codeField.getText().toString();
        prefs.save();
        host.play(h, prefs.code);
    }

    /** Closes the keyboard and drops focus, so it never stays over the controller. */
    void hideKeyboard() {
        android.view.inputmethod.InputMethodManager im = getContext().getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (im != null) im.hideSoftInputFromWindow(getWindowToken(), 0);
        codeField.clearFocus();
        hostField.clearFocus();
    }

    private void fail(String msg, View field) {
        showError(msg);
        Ui.shake(field);
        field.requestFocus();
    }

    void showError(String msg) {
        error.setText(msg);
        if (error.getVisibility() != VISIBLE) {
            error.setAlpha(0f);
            error.setVisibility(VISIBLE);
            error.animate().alpha(1f).setDuration(220).start();
        }
        cta.setState(Ui.Cta.ERROR);
        postDelayed(() -> { if (cta.state() == Ui.Cta.ERROR) cta.setState(Ui.Cta.IDLE); }, 900);
    }

    void setConnecting() { error.setVisibility(GONE); cta.setState(Ui.Cta.LOADING); }
    void setSuccess() { cta.setState(Ui.Cta.OK); }
    void setIdle() { cta.setState(Ui.Cta.IDLE); }

    void setStatus(String t, int color) { status.set(t, color); }
}
