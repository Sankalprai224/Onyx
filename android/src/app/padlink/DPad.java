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

    private static final Path CROSS = new Path(), BAR = new Path();

    /** One solid cross, like the pad on a real controller: the arm you press lights up and dips. */
    @Override void draw(Canvas c, Metrics m, float dt) {
        int[] masks = {Bit.UP, Bit.DOWN, Bit.LEFT, Bit.RIGHT};
        boolean moving = false;
        for (int i = 0; i < 4; i++) {
            float t = (dirs & masks[i]) != 0 ? 1f : 0f;
            float a = arm[i];
            if (a != t) {
                a += (t - a) * (1f - (float) Math.exp(-dt / (t > a ? 0.035f : 0.09f)));
                if (Math.abs(t - a) < 0.01f) a = t;
                arm[i] = a;
                if (a != t) moving = true;
            }
        }
        animating = moving;
        if (strict()) { drawMin(c, m); return; }
        int[] k = ThemeState.c;
        float s = hw * 2, armW = s * 0.35f, outer = s * 0.5f;
        float radius = armW * Math.min(0.42f, 0.12f + ThemeState.corner * 0.5f);
        float depth = 3.6f * m.d * ThemeState.keys;
        float dip = 0f;
        for (float a : arm) dip = Math.max(dip, a);

        cross(cx, cy + depth * 0.5f, outer, armW, radius);       // the lip under the cross
        if (depth > 0.2f) {
            FILL.setColor(Theme.alpha(k[Theme.LIP], m.opacity));
            c.drawPath(CROSS, FILL);
        }
        float fy = cy - depth * 0.5f + depth * dip * 0.5f;
        cross(cx, fy, outer, armW, radius);
        FILL.setColor(Theme.alpha(fillAlpha(k[Theme.PAD_FILL], m), m.opacity));
        c.drawPath(CROSS, FILL);

        // pressed arms light up inside the cross
        c.save();
        c.clipPath(CROSS);
        for (int i = 0; i < 4; i++) {
            if (arm[i] <= 0.01f) continue;
            float l, tp, r, b;
            if (i < 2) { l = cx - armW * 0.5f; r = cx + armW * 0.5f; tp = i == 0 ? fy - outer : fy; b = i == 0 ? fy : fy + outer; }
            else { tp = fy - armW * 0.5f; b = fy + armW * 0.5f; l = i == 2 ? cx - outer : cx; r = i == 2 ? cx : cx + outer; }
            FILL.setColor(Theme.alpha(k[Theme.PAD_FILL_DOWN], m.opacity * arm[i]));
            c.drawRect(l, tp, r, b, FILL);
        }
        c.restore();

        float sw = ThemeState.stroke * m.d;
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(k[Theme.PAD_STROKE], m.opacity));
        c.drawPath(CROSS, LINE);

        // a triangle on each arm, and a small dimple in the middle
        int glyphDown = (k[Theme.PAD_FILL_DOWN] >>> 24) >= 0xB0 ? onColor(k[Theme.PAD_FILL_DOWN]) : k[Theme.PAD_GLYPH];
        float ch = armW * 0.2f, reach = armW * 0.5f + (outer - armW * 0.5f) * 0.55f;
        for (int i = 0; i < 4; i++) {
            float ex = i == 2 ? -1 : i == 3 ? 1 : 0, ey = i == 0 ? -1 : i == 1 ? 1 : 0;
            float mx = cx + ex * reach, my = fy + ey * reach, qx = -ey, qy = ex;
            PATH.reset();
            PATH.moveTo(mx + ex * ch * 0.9f, my + ey * ch * 0.9f);
            PATH.lineTo(mx - ex * ch * 0.5f + qx * ch, my - ey * ch * 0.5f + qy * ch);
            PATH.lineTo(mx - ex * ch * 0.5f - qx * ch, my - ey * ch * 0.5f - qy * ch);
            PATH.close();
            FILL.setColor(Theme.alpha(Theme.lerp(k[Theme.PAD_GLYPH], glyphDown, arm[i]), m.opacity * (0.55f + 0.45f * arm[i])));
            c.drawPath(PATH, FILL);
        }
        LINE.setColor(Theme.alpha(k[Theme.PAD_STROKE], m.opacity * 0.6f));
        c.drawCircle(cx, fy, armW * 0.2f, LINE);
    }

    /** The minimal cross: an outline, a faint inside, and the pressed arm filling in. */
    private void drawMin(Canvas c, Metrics m) {
        float d = m.d, s = hw * 2, armW = s * 0.35f, outer = s * 0.5f;
        float radius = armW * 0.3f;
        cross(cx, cy, outer, armW, radius);
        int inkc = onColor(ThemeState.c[Theme.BG0]);
        FILL.setColor(Theme.alpha(Theme.withAlpha(inkc, m.onPicture ? 0x1A : 0x08), m.opacity));
        c.drawPath(CROSS, FILL);
        c.save();
        c.clipPath(CROSS);
        int[] masks = {Bit.UP, Bit.DOWN, Bit.LEFT, Bit.RIGHT};
        for (int i = 0; i < 4; i++) {
            if (arm[i] <= 0.01f) continue;
            float l, tp, r, b;
            if (i < 2) { l = cx - armW * 0.5f; r = cx + armW * 0.5f; tp = i == 0 ? cy - outer : cy; b = i == 0 ? cy : cy + outer; }
            else { tp = cy - armW * 0.5f; b = cy + armW * 0.5f; l = i == 2 ? cx - outer : cx; r = i == 2 ? cx : cx + outer; }
            FILL.setColor(Theme.alpha(Theme.withAlpha(inkc, 0x30), m.opacity * arm[i]));
            c.drawRect(l, tp, r, b, FILL);
        }
        c.restore();
        LINE.setStrokeWidth(1.5f * d);
        LINE.setColor(Theme.alpha(Theme.withAlpha(inkc, 0x70), m.opacity));
        c.drawPath(CROSS, LINE);
        float ch = armW * 0.2f, reach = armW * 0.5f + (outer - armW * 0.5f) * 0.55f;
        for (int i = 0; i < 4; i++) {
            float ex = i == 2 ? -1 : i == 3 ? 1 : 0, ey = i == 0 ? -1 : i == 1 ? 1 : 0;
            float mx = cx + ex * reach, my = cy + ey * reach, qx = -ey, qy = ex;
            PATH.reset();
            PATH.moveTo(mx + ex * ch * 0.9f, my + ey * ch * 0.9f);
            PATH.lineTo(mx - ex * ch * 0.5f + qx * ch, my - ey * ch * 0.5f + qy * ch);
            PATH.lineTo(mx - ex * ch * 0.5f - qx * ch, my - ey * ch * 0.5f - qy * ch);
            PATH.close();
            FILL.setColor(Theme.alpha(Theme.withAlpha(inkc, (int) (0x99 + 0x66 * arm[i])), m.opacity));
            c.drawPath(PATH, FILL);
        }
    }

    /** The cross as one outline: a tall bar and a wide bar. */
    private static void cross(float cx, float cy, float outer, float armW, float radius) {
        CROSS.reset();
        BAR.reset();
        R.set(cx - armW * 0.5f, cy - outer, cx + armW * 0.5f, cy + outer);
        CROSS.addRoundRect(R, radius, radius, Path.Direction.CW);
        R.set(cx - outer, cy - armW * 0.5f, cx + outer, cy + armW * 0.5f);
        BAR.addRoundRect(R, radius, radius, Path.Direction.CW);
        CROSS.op(BAR, Path.Op.UNION);
    }
}
