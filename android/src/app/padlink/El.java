package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** One thing on the controller. Positions are in dp at scale 1, measured from an anchor point. */
abstract class El {
    static final int TL = 0, TR = 1, BL = 2, BR = 3, TC = 4, BC = 5, ML = 6, MR = 7, CC = 8;

    static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final Paint TEXT = new Paint(Paint.ANTI_ALIAS_FLAG);
    static final RectF R = new RectF();
    private static final Paint GLOW = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static float glowR = -1;

    /** A soft coloured halo around a lit control. */
    static void glow(Canvas c, Metrics m, float l, float t, float r, float b, float radius, int color, float amount) {
        if (amount <= 0.02f) return;
        float br = 12 * m.d;
        if (glowR != br) { glowR = br; GLOW.setMaskFilter(new android.graphics.BlurMaskFilter(br, android.graphics.BlurMaskFilter.Blur.NORMAL)); }
        GLOW.setColor(Theme.alpha(color, 0.75f * amount));
        R.set(l - 3 * m.d, t - 3 * m.d, r + 3 * m.d, b + 3 * m.d);
        c.drawRoundRect(R, radius, radius, GLOW);
    }

    static final Path PATH = new Path();

    static {
        LINE.setStyle(Paint.Style.STROKE);
        TEXT.setTextAlign(Paint.Align.CENTER);
        TEXT.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    final int anchor;
    final float ox, oy, w, h;
    float cx, cy, hw, hh; // placed centre and half size, px
    float p;              // 0..1 "pressed" amount, eased for drawing
    float ex, ey, es = 1f; // the user's edits: offset in dp from the default spot, and a size multiplier

    El(int anchor, float ox, float oy, float w, float h) {
        this.anchor = anchor;
        this.ox = ox;
        this.oy = oy;
        this.w = w;
        this.h = h;
    }

    void place(Metrics m) {
        int a = anchor;
        float flip = 1;
        if (m.mirror) {
            flip = -1;
            switch (a) {
                case TL: a = TR; break;
                case TR: a = TL; break;
                case BL: a = BR; break;
                case BR: a = BL; break;
                case ML: a = MR; break;
                case MR: a = ML; break;
                default: break;
            }
        }
        float u = m.d * m.scale;
        float x = ox * u, y = oy * u;
        hw = w * 0.5f * u * es;
        hh = h * 0.5f * u * es;
        switch (a) {
            case TL: case BL: case ML: cx = m.left + m.margin + x; break;
            case TR: case BR: case MR: cx = m.w - m.right - m.margin - x; break;
            default: cx = m.w * 0.5f + flip * x; break;
        }
        switch (a) {
            case TL: case TR: case TC: cy = m.top + m.margin + y; break;
            case BL: case BR: case BC: cy = m.h - m.bottom - m.margin - y; break;
            default: cy = m.h * 0.5f + y; break;
        }
        cx += ex * m.d;
        cy += ey * m.d;
        cx = Math.max(hw, Math.min(m.w - hw, cx));
        cy = Math.max(hh, Math.min(m.h - hh, cy));
    }

    /** Eases {@link #p} toward the target; true while it is still moving. */
    boolean ease(boolean down, float dt) {
        float target = down ? 1f : 0f;
        if (p == target) return false;
        if (strict()) { // the Onyx press: instant on touch, a 100 ms fade back on release
            if (down) { p = 1f; return false; }
            p = Math.max(0f, p - dt / 0.1f);
            return p != target;
        }
        float tau = down ? 0.035f : 0.09f; // quick to press, soft to release
        p += (target - p) * (1f - (float) Math.exp(-dt / tau));
        if (Math.abs(target - p) < 0.01f) p = target;
        return p != target;
    }

    abstract void draw(Canvas c, Metrics m, float dt);

    /**
     * A soft plate behind the control. With your own picture as the background, any control could end up on a
     * bright or busy patch; the plate keeps it readable. {@code color} is dark for light-on-dark themes and light
     * for themes with dark glyphs, so the control's own colours always stand out against it.
     */
    void scrim(Canvas c, Metrics m, int color) {
        float pad = 5 * m.d;
        float r = Math.min(hw, hh) * 2 * Math.min(0.5f, ThemeState.corner) + pad;
        for (int i = 0; i < 2; i++) { // a wide faint halo, then a firmer core: soft edges without a blur
            float g = i == 0 ? pad * 1.8f : pad * 0.4f;
            R.set(cx - hw - g, cy - hh - g, cx + hw + g, cy + hh + g);
            FILL.setColor(Theme.withAlpha(color, i == 0 ? 0x40 : 0x9A));
            c.drawRoundRect(R, r + g - pad, r + g - pad, FILL);
        }
    }

    /** True while the element has something still animating. */
    boolean animating;

    // ---- shared drawing ----

    static int onColor(int bg) {
        int r = (bg >> 16) & 255, g = (bg >> 8) & 255, b = bg & 255;
        return (0.299f * r + 0.587f * g + 0.114f * b) > 135 ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** A filled, outlined rounded shape: the look shared by buttons, arms and tracks. */
    static void shape(Canvas c, Metrics m, float l, float t, float r, float b, float radius,
                      int fill, int stroke) {
        shapeW(c, m, l, t, r, b, radius, fill, stroke, ThemeState.stroke * m.d);
    }

    static void shapeW(Canvas c, Metrics m, float l, float t, float r, float b, float radius,
                       int fill, int stroke, float sw) {
        R.set(l, t, r, b);
        FILL.setColor(Theme.alpha(fill, m.opacity));
        c.drawRoundRect(R, radius, radius, FILL);
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(stroke, m.opacity));
        R.inset(sw * 0.5f, sw * 0.5f);
        c.drawRoundRect(R, Math.max(0, radius - sw * 0.5f), Math.max(0, radius - sw * 0.5f), LINE);
    }

    // ---- the Onyx material ----

    /** The Onyx racing look is for the racing layout only; every other layout keeps the keycap style. */
    boolean racingLook;

    boolean strict() { return racingLook && ThemeState.theme != null && ThemeState.theme.strict; }

    private static final Paint SLAB = new Paint(Paint.ANTI_ALIAS_FLAG), SHADOW = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final android.graphics.LinearGradient SLAB_GRAD = new android.graphics.LinearGradient(0, 0, 0, 1, 0xFF1B1D22, 0xFF121418, android.graphics.Shader.TileMode.CLAMP);
    private static final android.graphics.Matrix GM = new android.graphics.Matrix();
    private static final Path SP = new Path();
    private static final float[] RAD = new float[8], IN = new float[8];
    private static float shadowR = -1;

    /** Same radius on every corner. */
    static void slab(Canvas c, Metrics m, float l, float t, float r, float b, float radius, float press, int border) {
        for (int i = 0; i < 8; i++) RAD[i] = radius;
        slabRadii(c, m, l, t, r, b, RAD, press, border);
    }

    /**
     * Every key on the controller: a vertical gradient from #1B1D22 to #121418, a 1 dp hairline of white at 8 %, a soft
     * diffuse shadow (0 6 16 at 50 % black) and nothing else. Held, it goes flat #0F1115 and the hairline takes the
     * key's accent colour at 60 % (or white at 25 % when it has none). {@code border} is the accent, or 0.
     */
    static void slabRadii(Canvas c, Metrics m, float l, float t, float r, float b, float[] rad, float press, int border) {
        float d = m.d;
        SP.reset();
        R.set(l, t, r, b);
        SP.addRoundRect(R, rad, Path.Direction.CW);
        if (shadowR != d) { shadowR = d; SHADOW.setMaskFilter(new android.graphics.BlurMaskFilter(8 * d, android.graphics.BlurMaskFilter.Blur.NORMAL)); }
        SHADOW.setColor(Theme.alpha(0x80000000, m.opacity * (1f - 0.5f * press)));
        c.save();
        c.translate(0, 6 * d);
        c.drawPath(SP, SHADOW);
        c.restore();
        GM.setScale(1, b - t);
        GM.postTranslate(0, t);
        SLAB_GRAD.setLocalMatrix(GM);
        SLAB.setShader(SLAB_GRAD);
        SLAB.setAlpha((int) (255 * m.opacity * (1f - press)));
        c.drawPath(SP, SLAB);
        SLAB.setShader(null);
        if (press > 0f) {
            SLAB.setColor(Theme.alpha(0xFF0F1115, m.opacity * press));
            c.drawPath(SP, SLAB);
        }
        int rest = 0x14FFFFFF, held = border != 0 ? Theme.withAlpha(border, 0x99) : 0x40FFFFFF;
        LINE.setStrokeWidth(d);
        LINE.setColor(Theme.alpha(Theme.lerp(rest, held, press), m.opacity));
        SP.reset();
        R.set(l + 0.5f * d, t + 0.5f * d, r - 0.5f * d, b - 0.5f * d);
        float[] in = IN;
        for (int i = 0; i < 8; i++) in[i] = Math.max(0, rad[i] - 0.5f * d);
        SP.addRoundRect(R, in, Path.Direction.CW);
        c.drawPath(SP, LINE);
    }

    /** A small coloured LED bar; it gets an 8 dp glow in its own colour while the key is held. */
    static void led(Canvas c, Metrics m, float cx, float top, float w, float h, int color, float press) {
        R.set(cx - w / 2, top, cx + w / 2, top + h);
        if (press > 0.02f) {
            float br = 8 * m.d;
            if (glowR != br) { glowR = br; GLOW.setMaskFilter(new android.graphics.BlurMaskFilter(br, android.graphics.BlurMaskFilter.Blur.NORMAL)); }
            GLOW.setColor(Theme.alpha(color, press));
            c.drawRoundRect(R, h / 2, h / 2, GLOW);
        }
        FILL.setColor(Theme.alpha(color, m.opacity));
        c.drawRoundRect(R, h / 2, h / 2, FILL);
    }

    /**
     * A key's resting fill with the user's transparency applied. Keycap themes have opaque fills, so the slider sets
     * their alpha directly; themes that are see-through by design are scaled around their own look.
     */
    static int fillAlpha(int color, Metrics m) {
        if (ThemeState.keys > 0.5f) return Theme.withAlpha(color, Math.round(255f * (1f - m.trans)));
        return Theme.alpha(color, Math.min(1.3f, (1f - m.trans) / 0.8f));
    }

    /** The lip of a keycap: a darker plate peeking out under the key, so it reads as a solid object that presses down. */
    static void lip(Canvas c, Metrics m, float l, float t, float r, float b, float radius, int color, float amount) {
        if (amount <= 0.01f) return;
        R.set(l, t + amount * 0.5f, r, b + amount * 0.5f);
        FILL.setColor(Theme.alpha(color, m.opacity));
        c.drawRoundRect(R, radius, radius, FILL);
    }

    /** How deep the lip is at this size: small keys get a thinner one. */
    float lipDepth(Metrics m) { return 2.6f * m.d * ThemeState.keys * Math.min(1f, Math.min(hw, hh) / (26 * m.d)); }

    static int darken(int c, float f) {
        return (c & 0xFF000000) | ((int) (((c >> 16) & 255) * f) << 16) | ((int) (((c >> 8) & 255) * f) << 8) | (int) ((c & 255) * f);
    }

    static void label(Canvas c, String s, float x, float y, float size, int color, float opacity) {
        TEXT.setTextSize(size);
        TEXT.setColor(Theme.alpha(color, opacity));
        c.drawText(s, x, y - (TEXT.ascent() + TEXT.descent()) * 0.5f, TEXT);
    }
}
