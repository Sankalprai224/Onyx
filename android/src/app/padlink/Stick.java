package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** An analog stick, fixed or floating (it appears under the thumb inside its zone). */
final class Stick extends El {
    final boolean right, floating;
    float zl, zt, zr, zb;     // floating zone, px
    float bx, by;             // current base centre
    float kx, ky;             // knob offset shown
    float outX, outY;         // -1..1, y up
    int ptr = -1;
    float radius;

    Stick(int anchor, float ox, float oy, float size, boolean right, boolean floating) {
        super(anchor, ox, oy, size, size);
        this.right = right;
        this.floating = floating;
    }

    @Override void place(Metrics m) {
        super.place(m);
        radius = hw;
        bx = cx;
        by = cy;
        boolean onRight = right != m.mirror;
        zl = onRight ? m.w * 0.54f : 0;
        zr = onRight ? m.w : m.w * 0.46f;
        zt = m.h * 0.30f;
        zb = m.h;
    }

    @Override void scrim(Canvas c, Metrics m, int color) {
        float x = floating ? cx : bx, y = floating ? cy : by, pad = 5 * m.d;
        FILL.setColor(Theme.withAlpha(color, 0x40));
        c.drawCircle(x, y, radius + pad * 1.8f, FILL);
        FILL.setColor(Theme.withAlpha(color, 0x9A));
        c.drawCircle(x, y, radius + pad * 0.4f, FILL);
    }

    boolean wants(float x, float y) {
        if (ptr >= 0) return false;
        if (floating) return x >= zl && x <= zr && y >= zt && y <= zb;
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= radius * radius * 2.2f;
    }

    void down(int id, float x, float y, Metrics m) {
        ptr = id;
        if (floating) { // base appears under the thumb, kept inside the screen
            bx = Math.max(radius + m.left, Math.min(m.w - radius - m.right, x));
            by = Math.max(radius, Math.min(m.h - radius - m.bottom, y));
        } else {
            bx = cx;
            by = cy;
        }
        move(x, y);
    }

    void move(float x, float y) {
        float dx = x - bx, dy = y - by;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        float lim = radius * 0.9f; // full deflection a little before the rim: no need to reach the edge
        float k = dist > lim ? lim / dist : 1f;
        kx = dx * k;
        ky = dy * k;
        float n = Math.min(1f, dist / lim);
        float dead = 0.07f; // small dead zone, then rescaled so output still reaches 1
        float v = n <= dead ? 0 : (n - dead) / (1 - dead);
        float f = dist == 0 ? 0 : v / n;
        outX = kx / lim * f;
        outY = -ky / lim * f;
        outX = Math.max(-1, Math.min(1, outX));
        outY = Math.max(-1, Math.min(1, outY));
    }

    void up() {
        ptr = -1;
        outX = outY = 0;
    }

    @Override void draw(Canvas c, Metrics m, float dt) {
        boolean active = ptr >= 0;
        boolean moving = ease(active, dt);
        if (!active && (kx != 0 || ky != 0)) { // knob glides home after release
            float f = 1f - (float) Math.exp(-dt / 0.05f);
            kx -= kx * f;
            ky -= ky * f;
            if (Math.abs(kx) + Math.abs(ky) < 0.5f) kx = ky = 0;
            moving = true;
        }
        animating = moving;
        int[] k = ThemeState.c;
        float x = active || !floating ? bx : cx, y = active || !floating ? by : cy;
        float idle = floating && !active ? 0.55f : 1f; // a floating stick rests as a faint hint
        float sw = ThemeState.stroke * m.d;
        FILL.setColor(Theme.alpha(k[Theme.STICK_BASE], m.opacity * idle));
        c.drawCircle(x, y, radius, FILL);
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(Theme.lerp(k[Theme.PAD_STROKE], k[Theme.PAD_STROKE_DOWN], p), m.opacity * idle));
        c.drawCircle(x, y, radius - sw * 0.5f, LINE);
        float kr = radius * 0.42f * (1f - 0.04f * p);
        FILL.setColor(Theme.alpha(Theme.lerp(k[Theme.STICK_KNOB], k[Theme.PAD_STROKE_DOWN], p * 0.5f), m.opacity));
        c.drawCircle(x + kx, y + ky, kr, FILL);
        LINE.setColor(Theme.alpha(k[Theme.PAD_STROKE], m.opacity * 0.9f));
        c.drawCircle(x + kx, y + ky, kr - sw * 0.5f, LINE);
    }
}
