package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** An eight-way pad. Diagonals are generous so rolling down to forward feels natural. */
final class DPad extends El {
    int ptr = -1;
    int dirs;
    final float[] arm = new float[4]; // up, down, left, right

    DPad(int anchor, float ox, float oy, float size) { super(anchor, ox, oy, size, size); }

    boolean wants(float x, float y) {
        if (ptr >= 0) return false;
        float dx = Math.abs(x - cx), dy = Math.abs(y - cy);
        return dx <= hw * 1.12f && dy <= hh * 1.12f;
    }

    int dirsAt(float x, float y) {
        float dx = x - cx, dy = y - cy;
        float ax = Math.abs(dx), ay = Math.abs(dy);
        if (ax * ax + ay * ay < (hw * 0.16f) * (hw * 0.16f)) return 0;
        boolean horiz = ay < ax * 0.445f, vert = ax < ay * 0.445f; // within ~24 degrees of an axis
        int d = 0;
        if (!vert) d |= dx < 0 ? Bit.LEFT : Bit.RIGHT;
        if (!horiz) d |= dy < 0 ? Bit.UP : Bit.DOWN;
        return d;
    }

    @Override void draw(Canvas c, Metrics m, float dt) {
        int[] masks = {Bit.UP, Bit.DOWN, Bit.LEFT, Bit.RIGHT};
        boolean moving = false;
        float s = hw * 2;
        float armW = s * 0.31f, gap = s * 0.045f, inner = armW * 0.5f + gap, outer = s * 0.5f;
        int[] k = ThemeState.c;
        for (int i = 0; i < 4; i++) {
            float t = (dirs & masks[i]) != 0 ? 1f : 0f;
            float a = arm[i];
            if (a != t) {
                a += (t - a) * (1f - (float) Math.exp(-dt / (t > a ? 0.035f : 0.09f)));
                if (Math.abs(t - a) < 0.01f) a = t;
                arm[i] = a;
                if (a != t) moving = true;
            }
            float l, tp, r, b;
            if (i < 2) { // vertical arms
                l = cx - armW * 0.5f; r = cx + armW * 0.5f;
                tp = i == 0 ? cy - outer : cy + inner;
                b = i == 0 ? cy - inner : cy + outer;
            } else {
                tp = cy - armW * 0.5f; b = cy + armW * 0.5f;
                l = i == 2 ? cx - outer : cx + inner;
                r = i == 2 ? cx - inner : cx + outer;
            }
            float press = 1f - 0.05f * a;
            float mx = (l + r) * 0.5f, my = (tp + b) * 0.5f, hx = (r - l) * 0.5f * press, hy = (b - tp) * 0.5f * press;
            float radius = Math.min(hx, hy) * 2 * Math.min(ThemeState.corner, 0.4f);
            shape(c, m, mx - hx, my - hy, mx + hx, my + hy, radius,
                    Theme.lerp(k[Theme.PAD_FILL], k[Theme.PAD_FILL_DOWN], a),
                    Theme.lerp(k[Theme.PAD_STROKE], k[Theme.PAD_STROKE_DOWN], a));
            // a small chevron points each way
            float ch = armW * 0.2f;
            float ex = i == 2 ? -1 : i == 3 ? 1 : 0, ey = i == 0 ? -1 : i == 1 ? 1 : 0;
            float qx = -ey, qy = ex; // sideways
            PATH.reset();
            PATH.moveTo(mx - ex * ch * 0.6f + qx * ch, my - ey * ch * 0.6f + qy * ch);
            PATH.lineTo(mx + ex * ch * 0.8f, my + ey * ch * 0.8f);
            PATH.lineTo(mx - ex * ch * 0.6f - qx * ch, my - ey * ch * 0.6f - qy * ch);
            LINE.setStrokeCap(Paint.Cap.ROUND);
            LINE.setStrokeJoin(Paint.Join.ROUND);
            LINE.setStrokeWidth(Math.max(1.5f * m.d, ThemeState.stroke * m.d * 0.9f));
            int glyphDown = (k[Theme.PAD_FILL_DOWN] >>> 24) >= 0xB0 ? onColor(k[Theme.PAD_FILL_DOWN]) : k[Theme.PAD_GLYPH];
            LINE.setColor(Theme.alpha(Theme.lerp(k[Theme.PAD_GLYPH], glyphDown, a), m.opacity * 0.85f));
            c.drawPath(PATH, LINE);
            LINE.setStrokeCap(Paint.Cap.BUTT);
        }
        animating = moving;
    }
}
