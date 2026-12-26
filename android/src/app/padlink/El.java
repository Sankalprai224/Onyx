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
        return (0.299f * r + 0.587f * g + 0.114f * b) > 150 ? 0xFF000000 : 0xFFFFFFFF;
    }

    /** A filled, outlined rounded shape: the look shared by buttons, arms and tracks. */
    static void shape(Canvas c, Metrics m, float l, float t, float r, float b, float radius,
                      int fill, int stroke) {
        R.set(l, t, r, b);
        FILL.setColor(Theme.alpha(fill, m.opacity));
        c.drawRoundRect(R, radius, radius, FILL);
        float sw = ThemeState.stroke * m.d;
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(stroke, m.opacity));
        R.inset(sw * 0.5f, sw * 0.5f);
        c.drawRoundRect(R, Math.max(0, radius - sw * 0.5f), Math.max(0, radius - sw * 0.5f), LINE);
    }

    static void label(Canvas c, String s, float x, float y, float size, int color, float opacity) {
        TEXT.setTextSize(size);
        TEXT.setColor(Theme.alpha(color, opacity));
        c.drawText(s, x, y - (TEXT.ascent() + TEXT.descent()) * 0.5f, TEXT);
    }
}
