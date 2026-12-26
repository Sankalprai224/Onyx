package app.padlink;

import android.graphics.Canvas;

/**
 * Racing steering as two big arrow pads. Touch the left half to steer left, the right half to steer
 * right, or slide across. The output ramps up while held, like easing the wheel over, and settles
 * quickly on release. No dragging distance to judge, so it works without looking.
 */
final class Steer extends El {
    private static final float START = 0.25f, RISE = 4.2f, SWITCH = 9f, RETURN = 12f;

    int ptr = -1;
    int dir;          // -1, 0, 1: the half under the finger
    float value;      // -1..1
    boolean changed;  // value moved during the last draw: the view sends it

    Steer(int anchor, float ox, float oy, float w, float h) { super(anchor, ox, oy, w, h); }

    @Override void scrim(Canvas c, Metrics m, int color) {
        float gap = 10 * m.d, pad = 5 * m.d, radius = hh * 2 * Math.min(ThemeState.corner, 0.3f);
        for (int side = -1; side <= 1; side += 2) {
            float l = side < 0 ? cx - hw : cx + gap / 2, r = side < 0 ? cx - gap / 2 : cx + hw;
            for (int i = 0; i < 2; i++) {
                float g = i == 0 ? pad * 1.8f : pad * 0.4f;
                R.set(l - g, cy - hh - g, r + g, cy + hh + g);
                FILL.setColor(Theme.withAlpha(color, i == 0 ? 0x40 : 0x9A));
                c.drawRoundRect(R, radius + g, radius + g, FILL);
            }
        }
    }

    boolean wants(float x, float y) {
        return ptr < 0 && Math.abs(x - cx) <= hw * 1.06f && Math.abs(y - cy) <= hh * 1.35f;
    }

    void touch(float x) { dir = x < cx ? -1 : 1; }

    void up() {
        ptr = -1;
        dir = 0;
    }

    void reset() {
        up();
        value = 0;
    }

    private void step(float dt) {
        float old = value;
        if (dir != 0) {
            if (value * dir < 0) { // turning the other way: swing back through the middle fast
                value += dir * SWITCH * dt;
                if (value * dir >= 0) value = dir * START;
            } else if (value * dir < START) {
                value = dir * START;
            } else {
                value += dir * RISE * dt;
            }
        } else if (value != 0) {
            float d = RETURN * dt;
            value = Math.abs(value) <= d ? 0 : value - Math.signum(value) * d;
        }
        value = Math.max(-1f, Math.min(1f, value));
        changed = value != old;
    }

    @Override void draw(Canvas c, Metrics m, float dt) {
        step(dt);
        animating = dir != 0 || value != 0;
        int[] k = ThemeState.c;
        float gap = 10 * m.d;
        float radius = hh * 2 * Math.min(ThemeState.corner, 0.3f);
        for (int side = -1; side <= 1; side += 2) {
            float k01 = Math.max(0f, value * side); // how far this side is pressed, 0..1
            float l = side < 0 ? cx - hw : cx + gap / 2, r = side < 0 ? cx - gap / 2 : cx + hw;
            shape(c, m, l, cy - hh, r, cy + hh, radius,
                    Theme.lerp(k[Theme.PAD_FILL], k[Theme.PAD_FILL_DOWN], k01),
                    Theme.lerp(k[Theme.PAD_STROKE], k[Theme.PAD_STROKE_DOWN], k01));
            int glyph = Theme.lerp(k[Theme.PAD_GLYPH], (k[Theme.PAD_FILL_DOWN] >>> 24) >= 0xB0
                    ? onColor(k[Theme.PAD_FILL_DOWN]) : k[Theme.PAD_GLYPH], k01);
            chevrons(c, m, (l + r) * 0.5f, cy, side, hh * 0.34f, glyph);
        }
    }

    /** Two stacked chevrons pointing outward, the way racing pads show a hard turn. */
    private void chevrons(Canvas c, Metrics m, float x, float y, int side, float s, int color) {
        LINE.setStrokeWidth(ThemeState.stroke * m.d * 1.5f);
        LINE.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        LINE.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        LINE.setColor(Theme.alpha(color, m.opacity));
        for (int i = -1; i <= 1; i += 2) {
            float ax = x + i * s * 0.45f * side;
            PATH.reset();
            PATH.moveTo(ax - side * s * 0.45f, y - s);
            PATH.lineTo(ax + side * s * 0.45f, y);
            PATH.lineTo(ax - side * s * 0.45f, y + s);
            c.drawPath(PATH, LINE);
        }
        LINE.setStrokeCap(android.graphics.Paint.Cap.BUTT);
        LINE.setStrokeJoin(android.graphics.Paint.Join.MITER);
    }
}
