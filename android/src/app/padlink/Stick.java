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

    /** The minimal stick: a thin ring with a tick scale and an open knob. */
    private void drawMin(Canvas c, Metrics m, boolean active) {
        float d = m.d;
        float x = active || !floating ? bx : cx, y = active || !floating ? by : cy;
        float idle = floating && !active ? 0.6f : 1f;
        int inkc = onColor(ThemeState.c[Theme.BG0]);
        FILL.setColor(Theme.alpha(Theme.withAlpha(inkc, m.onPicture ? 0x18 : 0x06), m.opacity * idle));
        c.drawCircle(x, y, radius, FILL);
        LINE.setStrokeWidth(1.5f * d);
        LINE.setColor(Theme.alpha(Theme.withAlpha(inkc, 0x55), m.opacity * idle));
        c.drawCircle(x, y, radius - 0.75f * d, LINE);
        LINE.setStrokeWidth(Math.max(1f, 1.1f * d));
        LINE.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 24; i += 6) {
            double a = i * Math.PI / 12;
            LINE.setColor(Theme.alpha(Theme.withAlpha(inkc, 0x44), m.opacity * idle));
            c.drawLine(x + (float) Math.cos(a) * radius * 0.78f, y + (float) Math.sin(a) * radius * 0.78f, x + (float) Math.cos(a) * radius * 0.9f, y + (float) Math.sin(a) * radius * 0.9f, LINE);
        }
        LINE.setStrokeCap(Paint.Cap.BUTT);
        float kr = radius * 0.42f * (1f - 0.05f * p);
        FILL.setColor(Theme.alpha(Theme.withAlpha(inkc, (int) (0x14 + 0x2E * p)), m.opacity));
        c.drawCircle(x + kx, y + ky, kr, FILL);
        LINE.setStrokeWidth((1.5f + 0.8f * p) * d);
        LINE.setColor(Theme.alpha(Theme.withAlpha(inkc, (int) (0xA0 + 0x5F * p)), m.opacity));
        c.drawCircle(x + kx, y + ky, kr, LINE);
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
        if (strict()) { drawMin(c, m, active); return; }
        int[] k = ThemeState.c;
        float x = active || !floating ? bx : cx, y = active || !floating ? by : cy;
        float idle = floating && !active ? 0.55f : 1f; // a floating stick rests as a faint hint
        float sw = ThemeState.stroke * m.d, keys = ThemeState.keys;
        // the well the knob sits in, with a ring of ticks
        FILL.setColor(Theme.alpha(fillAlpha(k[Theme.STICK_BASE], m), m.opacity * idle));
        c.drawCircle(x, y, radius, FILL);
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(Theme.lerp(k[Theme.PAD_STROKE], k[Theme.PAD_STROKE_DOWN], p), m.opacity * idle));
        c.drawCircle(x, y, radius - sw * 0.5f, LINE);
        LINE.setStrokeWidth(Math.max(1f, 1.2f * m.d));
        LINE.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            boolean major = i % 6 == 0;
            float r0 = radius * (major ? 0.78f : 0.84f), r1 = radius * 0.91f;
            LINE.setColor(Theme.alpha(k[Theme.PAD_STROKE], m.opacity * idle * (major ? 0.7f : 0.32f)));
            c.drawLine(x + (float) Math.cos(a) * r0, y + (float) Math.sin(a) * r0, x + (float) Math.cos(a) * r1, y + (float) Math.sin(a) * r1, LINE);
        }
        LINE.setStrokeCap(Paint.Cap.BUTT);
        // the knob: a cap with a lip, a groove ring and a dimple
        float kr = radius * 0.46f * (1f - 0.04f * p);
        float kx2 = x + kx, ky2 = y + ky;
        float depth = 4f * m.d * keys, off = depth * (p - 0.5f);
        if (depth > 0.2f) {
            FILL.setColor(Theme.alpha(k[Theme.LIP], m.opacity));
            c.drawCircle(kx2, ky2 + depth * 0.5f, kr, FILL);
        }
        FILL.setColor(Theme.alpha(Theme.lerp(fillAlpha(k[Theme.STICK_KNOB], m), k[Theme.PAD_FILL_DOWN], p * 0.55f), m.opacity));
        c.drawCircle(kx2, ky2 + off, kr, FILL);
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(k[Theme.PAD_STROKE], m.opacity * 0.9f));
        c.drawCircle(kx2, ky2 + off, kr - sw * 0.5f, LINE);
        LINE.setStrokeWidth(Math.max(1f, 1.1f * m.d));
        LINE.setColor(Theme.alpha(k[Theme.PAD_GLYPH], m.opacity * 0.28f));
        c.drawCircle(kx2, ky2 + off, kr * 0.62f, LINE);
        FILL.setColor(Theme.alpha(Theme.lerp(k[Theme.ACCENT], k[Theme.PAD_FILL_DOWN], p), m.opacity * 0.9f));
        c.drawCircle(kx2, ky2 + off, kr * 0.13f, FILL);
    }
}
