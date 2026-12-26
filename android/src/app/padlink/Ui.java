package app.padlink;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Small themed building blocks. Everything repaints itself from {@link ThemeState} while it is on screen. */
final class Ui {
    private Ui() { }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static float dpf(Context c, float v) { return v * c.getResources().getDisplayMetrics().density; }

    /** Presses in quickly and springs back: used on everything tappable. */
    static void press(View v) {
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90)
                            .setInterpolator(new DecelerateInterpolator()).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().scaleX(1f).scaleY(1f).setDuration(280)
                            .setInterpolator(new OvershootInterpolator(2.6f)).start();
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    /** Slides a view up into place and fades it in; used to stagger the home screen on first show. */
    static void rise(View v, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(dpf(v.getContext(), 18));
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
    }

    /** A quick side to side shake for a refused action. */
    static void shake(View v) {
        float a = dpf(v.getContext(), 9);
        v.animate().cancel();
        ValueAnimator va = ValueAnimator.ofFloat(0, 1);
        va.setDuration(380);
        va.addUpdateListener(x -> {
            float t = (float) x.getAnimatedValue();
            v.setTranslationX((float) (Math.sin(t * Math.PI * 5) * (1 - t) * a));
        });
        va.start();
    }

    // ---------------- text ----------------

    static final class TText extends TextView {
        private final int role;
        private final Runnable tick;

        TText(Context c, int role, float sp, boolean bold) {
            super(c);
            this.role = role;
            this.tick = () -> setTextColor(ThemeState.c[this.role]);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            setIncludeFontPadding(false);
            tick.run();
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            ThemeState.add(tick);
            tick.run();
        }

        @Override protected void onDetachedFromWindow() {
            ThemeState.remove(tick);
            super.onDetachedFromWindow();
        }
    }

    static TText text(Context c, String s, int role, float sp, boolean bold) {
        TText t = new TText(c, role, sp, bold);
        t.setText(s);
        return t;
    }

    // ---------------- surfaces ----------------

    /** Full-screen theme backdrop. */
    static final class Backdrop extends View {
        private final Paint p = new Paint();
        private final Runnable tick = this::invalidate;
        private int h0, h1, hh;

        Backdrop(Context c) { super(c); }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            int a = ThemeState.c[Theme.BG0], b = ThemeState.c[Theme.BG1];
            if (p.getShader() == null || a != h0 || b != h1 || hh != getHeight()) {
                h0 = a; h1 = b; hh = getHeight();
                p.setShader(new LinearGradient(0, 0, 0, hh, a, b, Shader.TileMode.CLAMP));
            }
            c.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }

    /** A rounded panel in the theme's surface colour. */
    static class Card extends LinearLayout {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Runnable tick = this::invalidate;
        private final int role;

        Card(Context c, int role) {
            super(c);
            this.role = role;
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpf(c, 1));
            int pad = dp(c, 18);
            setPadding(pad, pad, pad, pad);
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float rad = dpf(getContext(), 22), s = dpf(getContext(), 0.5f);
            r.set(s, s, getWidth() - s, getHeight() - s);
            fill.setColor(ThemeState.c[role]);
            c.drawRoundRect(r, rad, rad, fill);
            line.setColor(Theme.alpha(ThemeState.c[Theme.TEXT], 0.07f));
            c.drawRoundRect(r, rad, rad, line);
        }
    }

    // ---------------- controls ----------------

    /** The main call to action: idle, working (spinner), done (tick), or refused (red, shakes). */
    static final class Cta extends View {
        static final int IDLE = 0, LOADING = 1, OK = 2, ERROR = 3;

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path path = new Path();
        private final Runnable tick = this::invalidate;
        private String label = "";
        private int state;
        private float mix; // 0 accent .. 1 error, eased
        private long t0;

        Cta(Context c) {
            super(c);
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
            setClickable(true);
            setFocusable(true);
            press(this);
        }

        void setLabel(String s) { label = s; setContentDescription(s); invalidate(); }

        int state() { return state; }

        void setState(int s) {
            if (s == state) return;
            state = s;
            t0 = System.nanoTime();
            if (s == ERROR) shake(this);
            invalidate();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(getContext(), 58));
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float target = state == ERROR ? 1f : 0f;
            mix += (target - mix) * 0.2f;
            if (Math.abs(target - mix) < 0.01f) mix = target;
            int accent = Theme.lerp(ThemeState.c[Theme.ACCENT], 0xFFE5484D, mix);
            int on = Theme.lerp(ThemeState.c[Theme.ON_ACCENT], 0xFFFFFFFF, mix);
            r.set(0, 0, getWidth(), getHeight());
            fill.setColor(accent);
            float rad = getHeight() * Math.min(0.5f, 0.28f + ThemeState.corner * 0.45f);
            c.drawRoundRect(r, rad, rad, fill);
            ink.setColor(on);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            boolean moving = mix != target;
            if (state == LOADING) {
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth(2.6f * d);
                float t = (System.nanoTime() - t0) / 1e6f;
                float start = (t * 0.36f) % 360f, sweep = 90f + 130f * (0.5f + 0.5f * (float) Math.sin(t / 380f));
                r.set(cx - 11 * d, cy - 11 * d, cx + 11 * d, cy + 11 * d);
                c.drawArc(r, start, sweep, false, ink);
                moving = true;
            } else if (state == OK) {
                float k = Math.min(1f, (System.nanoTime() - t0) / 280e6f);
                ink.setStyle(Paint.Style.STROKE);
                ink.setStrokeWidth(3f * d);
                path.reset();
                path.moveTo(cx - 10 * d, cy + 1 * d);
                path.lineTo(cx - 3 * d, cy + 8 * d);
                path.lineTo(cx + 11 * d, cy - 8 * d);
                android.graphics.PathMeasure pm = new android.graphics.PathMeasure(path, false);
                Path part = new Path();
                pm.getSegment(0, pm.getLength() * k, part, true);
                c.drawPath(part, ink);
                moving |= k < 1f;
            } else {
                ink.setStyle(Paint.Style.FILL);
                ink.setTextSize(17 * getResources().getConfiguration().fontScale * d);
                c.drawText(label, cx, cy - (ink.ascent() + ink.descent()) / 2f, ink);
            }
            if (moving) postInvalidateOnAnimation();
        }
    }

    /** A selectable pill: a layout name, a player number, a saved address. */
    static final class Chip extends TextView {
        private final GradientDrawable bg = new GradientDrawable();
        private float sel;
        private boolean on;
        private final Runnable tick = this::paint;

        Chip(Context c, String label) {
            super(c);
            setText(label);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setGravity(Gravity.CENTER);
            setIncludeFontPadding(false);
            setSingleLine();
            setEllipsize(TextUtils.TruncateAt.END);
            int ph = dp(c, 16), pv = dp(c, 11);
            setPadding(ph, pv, ph, pv);
            setMinimumHeight(dp(c, 48));
            setClickable(true);
            setFocusable(true);
            bg.setCornerRadius(dpf(c, 28));
            setBackground(bg);
            paint();
            press(this);
        }

        void setSelectedAnimated(boolean s, boolean animate) {
            if (s == on && animate) return;
            on = s;
            setSelected(s);
            if (!animate) { sel = s ? 1 : 0; paint(); return; }
            ValueAnimator va = ValueAnimator.ofFloat(sel, s ? 1 : 0);
            va.setDuration(220);
            va.addUpdateListener(a -> { sel = (float) a.getAnimatedValue(); paint(); });
            va.start();
        }

        private void paint() {
            bg.setColor(Theme.lerp(ThemeState.c[Theme.SURFACE_HI], ThemeState.c[Theme.ACCENT], sel));
            setTextColor(Theme.lerp(ThemeState.c[Theme.TEXT], ThemeState.c[Theme.ON_ACCENT], sel));
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); paint(); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }
    }

    /** A text field in the theme's colours. */
    static EditText field(Context c, String hint, boolean mono) {
        EditText e = new EditText(c) {
            private final Runnable tick = () -> style(this);
            @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); tick.run(); }
            @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }
        };
        e.setHint(hint);
        e.setSingleLine();
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        e.setTypeface(mono ? Typeface.MONOSPACE : Typeface.create("sans-serif", Typeface.NORMAL));
        e.setIncludeFontPadding(false);
        int ph = dp(c, 16);
        e.setPadding(ph, dp(c, 15), ph, dp(c, 15));
        e.setMinimumHeight(dp(c, 52));
        e.setCursorVisible(true);
        style(e);
        return e;
    }

    private static void style(EditText e) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ThemeState.c[Theme.SURFACE_HI]);
        g.setCornerRadius(dpf(e.getContext(), 16));
        e.setBackground(g);
        e.setTextColor(ThemeState.c[Theme.TEXT]);
        e.setHintTextColor(Theme.alpha(ThemeState.c[Theme.TEXT_DIM], 0.75f));
        e.setHighlightColor(Theme.alpha(ThemeState.c[Theme.ACCENT], 0.35f));
    }

    /** Theme picker entry: a swatch of the theme's own colours and its name. */
    static final class Swatch extends View {
        private final Theme theme;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sel;
        private final Runnable tick = this::invalidate;

        Swatch(Context c, Theme t) {
            super(c);
            theme = t;
            setClickable(true);
            setFocusable(true);
            setContentDescription(t.name + " theme");
            press(this);
        }

        void setSelectedAnimated(boolean s, boolean animate) {
            setSelected(s);
            if (!animate) { sel = s ? 1 : 0; invalidate(); return; }
            ValueAnimator va = ValueAnimator.ofFloat(sel, s ? 1 : 0);
            va.setDuration(240);
            va.addUpdateListener(a -> { sel = (float) a.getAnimatedValue(); invalidate(); });
            va.start();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(dp(getContext(), 64), dp(getContext(), 78));
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, cy = 30 * d, rad = 24 * d;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(cx, cy - rad, cx, cy + rad, theme.c[Theme.BG0], theme.c[Theme.BG1], Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, p);
            p.setShader(null);
            p.setColor(theme.c[Theme.ACCENT]);
            c.drawCircle(cx, cy, rad * 0.42f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.2f * d);
            p.setColor(Theme.alpha(ThemeState.c[Theme.TEXT], 0.25f));
            c.drawCircle(cx, cy, rad - 0.6f * d, p);
            if (sel > 0) { // selection ring grows out from the swatch
                p.setStrokeWidth(2.6f * d);
                p.setColor(Theme.alpha(ThemeState.c[Theme.ACCENT], sel));
                c.drawCircle(cx, cy, rad + (3f + 3f * sel) * d, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(11.5f * d);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setColor(Theme.lerp(ThemeState.c[Theme.TEXT_DIM], ThemeState.c[Theme.TEXT], sel));
            String n = theme.name.length() > 9 ? "Contrast" : theme.name;
            c.drawText(n, cx, 70 * d, p);
        }
    }

    /** Layout picker card: a live miniature of the arrangement, its name and the games it suits. */
    static final class LayoutCard extends View {
        private final Layout layout;
        private final El[] els;
        private final Metrics m = new Metrics();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path clip = new Path();
        private final Runnable tick = this::invalidate;
        private float sel;

        LayoutCard(Context c, Layout l) {
            super(c);
            layout = l;
            els = l.build();
            setClickable(true);
            setFocusable(true);
            setContentDescription(l.name + " layout, " + l.games);
            press(this);
        }

        void setSelectedAnimated(boolean s, boolean animate) {
            setSelected(s);
            if (!animate) { sel = s ? 1 : 0; invalidate(); return; }
            ValueAnimator va = ValueAnimator.ofFloat(sel, s ? 1 : 0);
            va.setDuration(240);
            va.addUpdateListener(a -> { sel = (float) a.getAnimatedValue(); invalidate(); });
            va.start();
        }

        @Override protected void onMeasure(int w, int h) {
            setMeasuredDimension(dp(getContext(), 224), dp(getContext(), 176));
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }

        @Override protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density;
            int[] k = ThemeState.c;
            float w = getWidth(), h = getHeight(), rad = 20 * d, pad = 8 * d;
            // card
            r.set(0, 0, w, h);
            p.setStyle(Paint.Style.FILL);
            p.setColor(k[Theme.SURFACE]);
            c.drawRoundRect(r, rad, rad, p);
            // preview: the layout drawn for real on a phone-shaped stage
            float pw = w - 2 * pad, ph = pw * 384f / 832f;
            float s = pw / 832f;
            c.save();
            c.translate(pad, pad);
            clip.reset();
            r.set(0, 0, pw, ph);
            clip.addRoundRect(r, 14 * d, 14 * d, Path.Direction.CW);
            c.clipPath(clip);
            p.setShader(new LinearGradient(0, 0, 0, ph, k[Theme.BG0], k[Theme.BG1], Shader.TileMode.CLAMP));
            c.drawRect(0, 0, pw, ph, p);
            p.setShader(null);
            m.w = pw; m.h = ph; m.d = s; m.scale = 1f; m.opacity = 0.95f; m.margin = 10 * s;
            for (El e : els) { e.place(m); e.draw(c, m, 0f); }
            c.restore();
            // text
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(15.5f * d);
            p.setColor(k[Theme.TEXT]);
            c.drawText(layout.name, 14 * d, pad + ph + 24 * d, p);
            p.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            p.setTextSize(11.5f * d);
            p.setColor(k[Theme.TEXT_DIM]);
            c.drawText(TextUtils.ellipsize(layout.games, new android.text.TextPaint(p), w - 28 * d, TextUtils.TruncateAt.END).toString(),
                    14 * d, pad + ph + 42 * d, p);
            // selection ring
            if (sel > 0) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2.4f * d);
                p.setColor(Theme.alpha(k[Theme.ACCENT], sel));
                r.set(1.2f * d, 1.2f * d, w - 1.2f * d, h - 1.2f * d);
                c.drawRoundRect(r, rad, rad, p);
            }
        }
    }

    // ---------------- composite controls ----------------

    interface Change { void run(); }

    /** Horizontal row of layout cards. */
    static View layoutPicker(Context c, Prefs prefs, java.util.function.Consumer<Layout> onPick) {
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LayoutCard[] cards = new LayoutCard[Layout.ALL.length];
        for (int i = 0; i < cards.length; i++) {
            Layout l = Layout.ALL[i];
            LayoutCard card = new LayoutCard(c, l);
            card.setSelectedAnimated(l.id.equals(prefs.layoutId), false);
            card.setOnClickListener(v -> {
                prefs.layoutId = l.id;
                prefs.save();
                for (LayoutCard o : cards) o.setSelectedAnimated(o == card, true);
                onPick.accept(l);
            });
            cards[i] = card;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(c, 12);
            row.addView(card, lp);
        }
        sv.addView(row);
        return sv;
    }

    /** Horizontal row of theme swatches. */
    static View themePicker(Context c, Prefs prefs, Change onChange) {
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(c);
        Swatch[] sw = new Swatch[Theme.ALL.length];
        for (int i = 0; i < sw.length; i++) {
            Theme t = Theme.ALL[i];
            Swatch s = new Swatch(c, t);
            s.setSelectedAnimated(t.id.equals(prefs.themeId), false);
            s.setOnClickListener(v -> {
                prefs.themeId = t.id;
                prefs.save();
                for (Swatch o : sw) o.setSelectedAnimated(o == s, true);
                ThemeState.set(t, true);
                if (onChange != null) onChange.run();
            });
            sw[i] = s;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(c, 8);
            row.addView(s, lp);
        }
        sv.addView(row);
        return sv;
    }

    static final class TSeek extends SeekBar {
        private final Runnable tick = () -> {
            int a = ThemeState.c[Theme.ACCENT];
            setProgressTintList(ColorStateList.valueOf(a));
            setThumbTintList(ColorStateList.valueOf(a));
            setProgressBackgroundTintList(ColorStateList.valueOf(ThemeState.c[Theme.SURFACE_HI]));
        };

        TSeek(Context c) { super(c); }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); tick.run(); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }
    }

    static final class TSwitch extends Switch {
        private final Runnable tick = () -> {
            int[][] st = {{android.R.attr.state_checked}, {}};
            setThumbTintList(new ColorStateList(st, new int[]{0xFFFFFFFF, ThemeState.c[Theme.TEXT_DIM]}));
            setTrackTintList(new ColorStateList(st, new int[]{ThemeState.c[Theme.ACCENT], ThemeState.c[Theme.SURFACE_HI]}));
        };

        TSwitch(Context c) { super(c); }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); ThemeState.add(tick); tick.run(); }

        @Override protected void onDetachedFromWindow() { ThemeState.remove(tick); super.onDetachedFromWindow(); }
    }

    private static LinearLayout row(Context c, String title, String sub, View control) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(c, 56));
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.addView(text(c, title, Theme.TEXT, 15.5f, true));
        if (sub != null) {
            TextView s = text(c, sub, Theme.TEXT_DIM, 12.5f, false);
            s.setPadding(0, dp(c, 3), 0, 0);
            t.addView(s);
        }
        r.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(control);
        return r;
    }

    private static LinearLayout toggle(Context c, String title, String sub, boolean on, java.util.function.Consumer<Boolean> set) {
        TSwitch sw = new TSwitch(c);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener((b, v) -> set.accept(v));
        LinearLayout r = row(c, title, sub, sw);
        r.setOnClickListener(v -> sw.toggle());
        return r;
    }

    private static LinearLayout slider(Context c, String title, int min, int max, int value, java.util.function.IntFunction<String> fmt,
                                       java.util.function.IntConsumer set) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView val = text(c, fmt.apply(value), Theme.TEXT_DIM, 14, false);
        LinearLayout head = row(c, title, null, val);
        head.setMinimumHeight(dp(c, 36));
        TSeek sb = new TSeek(c);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        sb.setContentDescription(title);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                val.setText(fmt.apply(p + min));
                if (user) set.accept(p + min);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(head);
        box.addView(sb, new LinearLayout.LayoutParams(-1, dp(c, 36)));
        return box;
    }

    /** Pick your own picture for behind the controls, and how much to darken it so the buttons stay clear. */
    static LinearLayout background(Context c, Prefs prefs, Change changed, Runnable pick, Runnable clear) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(c);
        Chip choose = new Chip(c, "Choose picture");
        choose.setOnClickListener(v -> pick.run());
        Chip remove = new Chip(c, "Remove");
        remove.setOnClickListener(v -> clear.run());
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1f), b = new LinearLayout.LayoutParams(0, -2, 1f);
        b.leftMargin = dp(c, 8);
        row.addView(choose, a);
        row.addView(remove, b);
        box.addView(row, new LinearLayout.LayoutParams(-1, -2));
        box.addView(slider(c, "Dim picture", 0, 90, prefs.bgDim, v -> v + "%", v -> {
            prefs.bgDim = v; prefs.save(); changed.run();
        }));
        return box;
    }

    /** Racing: steer by tilting the phone, how far, and a way to set the straight-ahead angle. */
    static LinearLayout racing(Context c, Prefs prefs, Change changed, Runnable recenter) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(toggle(c, "Tilt steering", "Turn the phone like a wheel; the screen halves become brake and gas",
                prefs.tilt, v -> { prefs.tilt = v; prefs.save(); changed.run(); }));
        box.addView(slider(c, "Tilt sensitivity", 0, 100, prefs.tiltSens, v -> v + "%", v -> {
            prefs.tiltSens = v; prefs.save();
        }));
        Chip centre = new Chip(c, "Set straight ahead");
        centre.setOnClickListener(v -> recenter.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, 8);
        box.addView(centre, lp);
        return box;
    }

    /** Size, opacity, haptics, handedness, ping readout and player number. */
    static LinearLayout comfort(Context c, Prefs prefs, Change changed) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(slider(c, "Button size", 70, 140, Math.round(prefs.scale * 100), v -> v + "%", v -> {
            prefs.scale = v / 100f; prefs.save(); changed.run();
        }));
        box.addView(slider(c, "Opacity", 30, 100, Math.round(prefs.opacity * 100), v -> v + "%", v -> {
            prefs.opacity = v / 100f; prefs.save(); changed.run();
        }));
        box.addView(toggle(c, "Connect automatically", "Join a paired PC as soon as it is found", prefs.autoConnect, v -> { prefs.autoConnect = v; prefs.save(); }));
        box.addView(toggle(c, "Game rumble", "Vibrate the phone when the game rumbles", prefs.rumble, v -> { prefs.rumble = v; prefs.save(); }));
        box.addView(slider(c, "Rumble strength", 20, 100, prefs.rumbleStrength, v -> v + "%", v -> { prefs.rumbleStrength = v; prefs.save(); }));
        box.addView(toggle(c, "Button feedback", "A tick when a button goes down", prefs.haptics, v -> { prefs.haptics = v; prefs.save(); }));
        box.addView(toggle(c, "Left-handed layout", "Mirror the controller", prefs.mirror, v -> { prefs.mirror = v; prefs.save(); changed.run(); }));
        box.addView(toggle(c, "Show latency", "Round trip to the PC, on the menu button", prefs.showPing, v -> { prefs.showPing = v; prefs.save(); changed.run(); }));
        LinearLayout player = new LinearLayout(c);
        player.setOrientation(LinearLayout.VERTICAL);
        player.setPadding(0, dp(c, 14), 0, 0);
        player.addView(text(c, "Player", Theme.TEXT, 15.5f, true));
        TextView ps = text(c, "Which controller this phone is on the PC", Theme.TEXT_DIM, 12.5f, false);
        ps.setPadding(0, dp(c, 3), 0, dp(c, 10));
        player.addView(ps);
        LinearLayout chips = new LinearLayout(c);
        Chip[] cs = new Chip[4];
        for (int i = 0; i < 4; i++) {
            Chip ch = new Chip(c, "P" + (i + 1));
            ch.setContentDescription("Player " + (i + 1));
            final int n = i;
            ch.setSelectedAnimated(prefs.slot == i, false);
            ch.setOnClickListener(v -> {
                prefs.slot = n; prefs.save();
                for (Chip o : cs) o.setSelectedAnimated(o == ch, true);
                changed.run();
            });
            cs[i] = ch;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) lp.leftMargin = dp(c, 8);
            chips.addView(ch, lp);
        }
        player.addView(chips, new LinearLayout.LayoutParams(-1, -2));
        box.addView(player);
        return box;
    }

    static FrameLayout.LayoutParams fill() { return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); }
}
