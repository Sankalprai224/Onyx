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
    boolean wheel;    // a floating wheel under the left thumb instead of two arrow pads
    float wx, wy;     // where the wheel is right now (it appears under the thumb)
    float wdx;        // thumb travel since it landed, px
    float zr, zt;     // the wheel's zone: left of zr, below zt
    float fade;       // 0 resting hint .. 1 in use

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

    @Override void place(Metrics m) {
        super.place(m);
        if (wheel) {
            boolean onRight = m.mirror;
            zr = onRight ? m.w : m.w * 0.46f;
            zt = m.h * 0.2f;
            zl = onRight ? m.w * 0.54f : 0;
            if (ptr < 0) { wx = cx; wy = cy; }
        }
    }

    float zl;

    boolean wants(float x, float y) {
        if (wheel) return ptr < 0 && x >= zl && x <= zr && y >= zt;
        return ptr < 0 && Math.abs(x - cx) <= hw * 1.06f && Math.abs(y - cy) <= hh * 1.35f;
    }

    void touch(float x) { dir = x < cx ? -1 : 1; }

    /** Wheel: the first touch plants the wheel there; sliding sideways turns it, up to full lock at about 60 dp. */
    private float ax;
    private boolean started;

    void touch(float x, float y) {
        if (!wheel) { touch(x); return; }
        if (!started) { // first contact
            started = true;
            ax = x;
            wx = Math.max(zl + hw, Math.min(zr - hw, x));
            wy = Math.max(zt + hh, Math.min(cyMax, y));
        }
        wdx = x - ax;
        float throwPx = 62 * lastD;
        float n = Math.max(-1f, Math.min(1f, wdx / throwPx));
        float dead = 0.04f;
        float v = Math.abs(n) <= dead ? 0f : Math.signum(n) * (Math.abs(n) - dead) / (1 - dead);
        if (v != value) { value = v; changed = true; }
    }

    private float cyMax = 1e9f, lastD = 1f;

    void up() {
        ptr = -1;
        dir = 0;
        ax = 0;
        wdx = 0;
        started = false;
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

    private static final android.graphics.Path FACE = new android.graphics.Path();

    /** Two halves of one rocker: big outer corners, tight inner ones, a hairline between them. */
    @Override void draw(Canvas c, Metrics m, float dt) {
        lastD = m.d;
        cyMax = m.h - hh - m.bottom;
        if (wheel) { drawWheel(c, m, dt); return; }
        step(dt);
        animating = dir != 0 || value != 0;
        if (strict()) { drawStrict(c, m); return; }
        int[] k = ThemeState.c;
        float gap = 9 * m.d;
        float outerR = hh * (0.55f + 0.5f * Math.min(ThemeState.corner, 0.3f)), innerR = hh * 0.12f;
        boolean dark = onColor(k[Theme.BG0]) == 0xFFFFFFFF;
        channel(c, m, gap);
        for (int side = -1; side <= 1; side += 2) {
            float k01 = Math.max(0f, value * side); // how far this side is pressed, 0..1
            float l = side < 0 ? cx - hw : cx + gap / 2, r = side < 0 ? cx - gap / 2 : cx + hw;
            float depth = lipDepth(m) * 0.7f, off = depth * (k01 - 0.5f);
            // corner radii, clockwise from top-left: x2 per corner
            float o = outerR, n = innerR;
            float[] rad = side < 0 ? new float[]{o, o, n, n, n, n, o, o} : new float[]{n, n, o, o, o, o, n, n};
            int base = Theme.lerp(k[Theme.PAD_FILL], dark ? 0xC7121418 : k[Theme.PAD_FILL], dark ? 0.55f : 0f);
            base = fillAlpha(base, m);
            int fill = Theme.lerp(base, k[Theme.PAD_FILL_DOWN], k01);
            int edge = Theme.lerp(k[Theme.PAD_STROKE], k[Theme.PAD_STROKE_DOWN], k01);
            if (depth > 0.2f) {
                FACE.reset();
                R.set(l, cy - hh + depth * 0.5f, r, cy + hh + depth * 0.5f);
                FACE.addRoundRect(R, rad, android.graphics.Path.Direction.CW);
                FILL.setColor(Theme.alpha(Theme.withAlpha(k[Theme.LIP], 0x99), m.opacity));
                c.drawPath(FACE, FILL);
            }
            FACE.reset();
            R.set(l, cy - hh + off, r, cy + hh + off);
            FACE.addRoundRect(R, rad, android.graphics.Path.Direction.CW);
            FILL.setColor(Theme.alpha(fill, m.opacity));
            c.drawPath(FACE, FILL);
            LINE.setStrokeWidth(Math.max(1f * m.d, ThemeState.stroke * m.d * 0.9f));
            LINE.setColor(Theme.alpha(edge, m.opacity));
            c.drawPath(FACE, LINE);
            int ink = (k[Theme.PAD_FILL_DOWN] >>> 24) >= 0xB0 ? onColor(k[Theme.PAD_FILL_DOWN]) : k[Theme.PAD_GLYPH];
            chevrons(c, m, (l + r) * 0.5f, cy + off, side, hh * 0.36f, Theme.lerp(k[Theme.PAD_GLYPH], ink, k01));
        }
    }

    /** Our own wheel: a ring with a tick scale and an index mark at the top, rotating as you slide. */
    private void drawWheel(Canvas c, Metrics m, float dt) {
        changed = false;
        if (ptr < 0 && value != 0) { // let go: it swings home
            float old = value;
            float step = RETURN * dt;
            value = Math.abs(value) <= step ? 0 : value - Math.signum(value) * step;
            changed = value != old;
        }
        float target = ptr >= 0 ? 1f : 0f;
        fade += (target - fade) * (1f - (float) Math.exp(-dt / 0.06f));
        if (Math.abs(target - fade) < 0.01f) fade = target;
        animating = ptr >= 0 || value != 0 || fade != target;
        if (ptr < 0 && fade == 0f) { wx = cx; wy = cy; }
        float Rr = hw, x = wx, y = wy, d = m.d;
        float a = 0.75f + 0.25f * fade;                 // white at 75 % at rest, full while in use
        float angle = value * 120f;
        int white = onColor(ThemeState.c[Theme.BG0]);   // white on dark grounds, black on light ones
        int red = 0xFFEF4444;
        c.save();
        c.rotate(angle, x, y);
        LINE.setStrokeCap(android.graphics.Paint.Cap.ROUND);
        LINE.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        LINE.setColor(Theme.alpha(white, a * m.opacity));
        // a flat-bottomed rim: a circle with its lower part cut off by a straight line
        float cut = 0.72f, half = (float) Math.sqrt(1 - cut * cut);
        LINE.setStrokeWidth(3 * d);
        PATH.reset();
        R.set(x - Rr, y - Rr, x + Rr, y + Rr);
        float a0 = (float) Math.toDegrees(Math.atan2(cut, half)); // where the cut meets the circle, below the horizontal
        PATH.arcTo(R, 180 - a0, 180 + 2 * a0, true);               // from lower left, over the top, to lower right
        PATH.close();
        c.drawPath(PATH, LINE);
        // three spokes: left, right and down to the flat part, around a hollow hub
        float hub = Rr * 0.17f;
        LINE.setStrokeWidth(2.4f * d);
        c.drawCircle(x, y, hub, LINE);
        c.drawLine(x - hub, y, x - Rr * 0.97f, y, LINE);
        c.drawLine(x + hub, y, x + Rr * 0.97f, y, LINE);
        c.drawLine(x, y + hub, x, y + Rr * cut - 1.5f * d, LINE);
        // the straight-ahead mark: a short red strip on top of the rim
        LINE.setStrokeWidth(5 * d);
        LINE.setColor(Theme.alpha(red, a * m.opacity));
        c.drawLine(x - Rr * 0.12f, y - Rr, x + Rr * 0.12f, y - Rr, LINE);
        LINE.setStrokeCap(android.graphics.Paint.Cap.BUTT);
        LINE.setStrokeJoin(android.graphics.Paint.Join.MITER);
        c.restore();
    }


    /** The Onyx rocker: 6 px between the halves, 28 px outer corners, 8 px inner ones, a thin divider in the gap. */
    private void drawStrict(Canvas c, Metrics m) {
        float d = m.d, u = m.d * m.scale, gap = 6 * u;
        float o = 28 * d, n = 8 * d;
        float[] a = {o, o, n, n, n, n, o, o}, b = {n, n, o, o, o, o, n, n};
        int inkc = onColor(ThemeState.c[Theme.BG0]);
        for (int side = -1; side <= 1; side += 2) {
            float k01 = Math.max(0f, value * side);
            float l = side < 0 ? cx - hw : cx + gap / 2, r = side < 0 ? cx - gap / 2 : cx + hw;
            SP2.reset();
            R.set(l, cy - hh, r, cy + hh);
            SP2.addRoundRect(R, side < 0 ? a : b, android.graphics.Path.Direction.CW);
            FILL.setColor(Theme.alpha(Theme.lerp(Theme.withAlpha(inkc, 0x08), Theme.withAlpha(inkc, 0x30), k01), m.opacity));
            c.drawPath(SP2, FILL);
            LINE.setStrokeWidth((1.5f + 0.8f * k01) * d);
            LINE.setColor(Theme.alpha(Theme.lerp(Theme.withAlpha(inkc, 0x66), Theme.withAlpha(inkc, 0xF2), k01), m.opacity));
            c.drawPath(SP2, LINE);
            LINE.setStrokeWidth(3 * u);
            LINE.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            LINE.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            LINE.setColor(Theme.alpha(Theme.withAlpha(inkc, 0xD9), m.opacity));
            float x = (l + r) * 0.5f, sz = hh * 0.5f;
            for (int i = -1; i <= 1; i += 2) {
                float ax = x + i * sz * 0.45f * side;
                PATH.reset();
                PATH.moveTo(ax - side * sz * 0.45f, cy - sz);
                PATH.lineTo(ax + side * sz * 0.45f, cy);
                PATH.lineTo(ax - side * sz * 0.45f, cy + sz);
                c.drawPath(PATH, LINE);
            }
            LINE.setStrokeCap(android.graphics.Paint.Cap.BUTT);
            LINE.setStrokeJoin(android.graphics.Paint.Join.MITER);
        }
    }

    private static final android.graphics.Path SP2 = new android.graphics.Path();

    /** A recessed channel between the halves with a small LED notch that lights toward the side being steered. */
    private void channel(Canvas c, Metrics m, float gap) {
        int[] k = ThemeState.c;
        R.set(cx - gap / 2, cy - hh * 0.96f, cx + gap / 2, cy + hh * 0.96f);
        FILL.setColor(Theme.alpha(0x66000000, m.opacity));
        c.drawRoundRect(R, gap / 2, gap / 2, FILL);
        float lh = hh * 0.34f, lw = 3 * m.d;
        R.set(cx - lw / 2, cy - lh / 2, cx + lw / 2, cy + lh / 2);
        FILL.setColor(Theme.alpha(Theme.lerp(Theme.withAlpha(k[Theme.TEXT_DIM], 0x80), k[Theme.ACCENT], Math.min(1f, Math.abs(value) * 1.4f)), m.opacity));
        c.drawRoundRect(R, lw / 2, lw / 2, FILL);
    }

    /** Two stacked chevrons pointing outward, the way racing pads show a hard turn. */
    private void chevrons(Canvas c, Metrics m, float x, float y, int side, float s, int color) {
        LINE.setStrokeWidth(3.8f * m.d);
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
