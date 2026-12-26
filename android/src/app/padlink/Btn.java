package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** A button or a trigger. Held while any finger is over it, so a thumb can roll across a cluster. */
final class Btn extends El {
    static final int NONE = 0, LT = 1, RT = 2;

    final String label;
    final int bit, trigger, face; // face: 0..3 for A B X Y, -1 otherwise
    boolean down;
    int accent;        // 0 = theme colours; else this colour tints the outline and glyph (racing pedals, nitro)
    boolean zone;      // a big invisible pedal area: only a faint hint and a glow while held
    boolean recenter;  // tapping it re-centres the tilt steering instead of pressing a button
    int icon;          // an {@link Icons} id: drawn above a small label, or alone when {@link #iconOnly}
    static final int BOX = 0, RING = 1, BARE = 2;
    int look;          // BOX: the usual key; RING: an open circle; BARE: an icon with nothing around it
    boolean analog;    // a pedal: how hard it is pressed depends on where the thumb is on it
    float level = 1f;  // 0..1 trigger strength while held
    boolean round;     // a circle, whatever its theme's corner radius
    boolean iconOnly;  // utility keys (pause, camera) show just the icon, quietly

    Btn(int anchor, float ox, float oy, float w, float h, String label, int bit, int trigger, int face) {
        super(anchor, ox, oy, w, h);
        this.label = label;
        this.bit = bit;
        this.trigger = trigger;
        this.face = face;
    }

    @Override void scrim(Canvas c, Metrics m, int color) { if (!zone) super.scrim(c, m, color); }

    /** Distance score if (x, y) hits this button, else -1. Lower is closer to the centre. */
    float hit(float x, float y, float d) {
        float pad = 0.12f * Math.min(hw, hh) + 4 * d;
        float dx = Math.abs(x - cx), dy = Math.abs(y - cy);
        if (dx > hw + pad || dy > hh + pad) return -1;
        // a zone sits under everything else: any real button over it wins
        return (dx / hw) * (dx / hw) + (dy / hh) * (dy / hh) + (zone ? 10f : 0f);
    }

    @Override void draw(Canvas c, Metrics m, float dt) {
        animating = ease(down, dt);
        if (zone) { drawZone(c, m); return; }
        if (look == RING) { drawRing(c, m); return; }
        if (look == BARE) { drawBare(c, m); return; }
        if (strict()) { drawStrict(c, m); return; }
        // Rounded squares need more room than circles: draw them a little smaller so a tight cluster never
        // overlaps. Only the drawing shrinks; the touch area stays full size.
        float square = w == h ? Math.min(1f, Math.max(0f, (0.5f - ThemeState.corner) / 0.2f)) : 0f;
        float s = (1f - (accent != 0 ? 0.05f : 0.09f) * p) * (1f - 0.17f * square);
        int[] k = ThemeState.c;
        float keys = ThemeState.keys;
        boolean darkTheme = onColor(k[Theme.BG0]) == 0xFFFFFFFF;
        float radius = Math.min(hw, hh) * 2 * s * (round ? 0.5f : ThemeState.corner);
        float l = cx - hw * s, t = cy - hh * s, r = cx + hw * s, bt = cy + hh * s;
        float d = m.d;
        int ink, inkDown; // legend colour at rest and while held
        float off;

        boolean pedal = icon == Icons.GAS || icon == Icons.BRAKE;
        if (accent != 0) {
            // One matte material for every key. Colour lives in a small LED strip and in the lit state, never in an outline.
            int base = k[Theme.PAD_FILL];
            base = Theme.withAlpha(base, Math.max(base >>> 24, m.onPicture ? 0xE6 : 0xF4));
            float depth = lipDepth(m) * 0.8f;
            off = depth * (p - 0.5f);
            glow(c, m, l, t, r, bt, radius, accent, p * 0.55f);
            lip(c, m, l, t, r, bt, radius, Theme.withAlpha(k[Theme.LIP], 0x99), depth);
            shapeW(c, m, l, t + off, r, bt + off, radius, Theme.lerp(base, Theme.lerp(base, accent, 0.30f), p),
                    Theme.withAlpha(darkTheme ? 0xFFFFFFFF : 0xFF000000, 0x1C), 1f * d);
            grain(c, m, l, t + off, r, bt + off, radius, pedal, darkTheme);
            highlight(c, m, l, t + off, r, bt + off, radius, darkTheme);
            // the LED strip
            float lw = Math.min(24 * d, hw * s * 1.1f), lh = 3f * d, ly = t + off + Math.min(9 * d, hh * s * 0.2f);
            glow(c, m, cx - lw / 2, ly, cx + lw / 2, ly + lh, lh * 0.5f, accent, p * 0.9f);
            R.set(cx - lw / 2, ly, cx + lw / 2, ly + lh);
            FILL.setColor(Theme.alpha(Theme.lerp(Theme.withAlpha(accent, 0x99), accent, p), m.opacity));
            c.drawRoundRect(R, lh / 2, lh / 2, FILL);
            ink = k[Theme.PAD_GLYPH];
            inkDown = k[Theme.PAD_GLYPH];
        } else {
            float ft = face >= 0 ? ThemeState.faceTint : 0f; // some themes colour the face buttons
            int fc = face >= 0 ? k[Theme.FACE_A + face] : 0;
            float solid = ft * keys; // a coloured key: filled with its colour, legend in the contrasting ink
            int stroke = Theme.lerp(k[Theme.PAD_STROKE], fc, ft * (1f - keys));
            int strokeDown = Theme.lerp(k[Theme.PAD_STROKE_DOWN], fc, ft * (1f - keys));
            int rest = Theme.lerp(k[Theme.PAD_FILL], fc, solid);
            rest = fillAlpha(rest, m);
            int fillDown = Theme.lerp(Theme.lerp(k[Theme.PAD_FILL_DOWN], Theme.withAlpha(fc, 0xE0), ft * (1f - keys)), Theme.lerp(fc, 0xFFFFFFFF, 0.28f), solid);
            int glyph = Theme.lerp(k[Theme.PAD_GLYPH], fc, ft * (1f - keys));
            glyph = Theme.lerp(glyph, onColor(fc), solid);
            int glyphDown = (fillDown >>> 24) >= 0xB0 ? onColor(fillDown) : glyph;
            int lipColor = Theme.lerp(k[Theme.LIP], darken(fc, 0.55f), solid);
            float depth = lipDepth(m);
            off = depth * (p - 0.5f);
            if (solid > 0.5f) glow(c, m, l, t, r, bt, radius, fc, p * 0.8f);
            lip(c, m, l, t, r, bt, radius, lipColor, depth);
            shape(c, m, l, t + off, r, bt + off, radius, Theme.lerp(rest, fillDown, p), Theme.lerp(stroke, strokeDown, p));
            if (keys > 0.4f) highlight(c, m, l, t + off, r, bt + off, radius, darkTheme || solid > 0.5f);
            ink = glyph;
            inkDown = glyphDown;
        }

        int col = Theme.lerp(ink, inkDown, p);
        float shortSide = Math.min(hw, hh) * 2 * s;
        if (icon != Icons.NONE) {
            float isz = Math.min(shortSide * (iconOnly ? 0.5f : 0.46f), 30 * d);
            float quiet = iconOnly ? 0.6f + 0.4f * p : 1f; // utility keys stay out of the way until touched
            if (iconOnly) {
                Icons.draw(c, icon, cx, cy + off, isz, Theme.alpha(col, m.opacity * quiet), d);
            } else {
                // icon above, caption below; both sit inside the key even when it is small
                float isz2 = Math.min(isz, shortSide * 0.4f);
                float lab = Math.min(9.5f * d * Math.max(0.9f, m.scale), hw * 2 * s * 0.86f / (label.length() * 0.74f));
                float block = isz2 + lab * 1.5f;
                // pedals carry their label low, like the legend printed at the foot of a real pedal; small keys centre it
                float mid = pedal ? cy + off + hh * s * 0.46f : cy + off + 2 * d;
                float top = mid - block * 0.5f;
                Icons.draw(c, icon, cx, top + isz2 * 0.5f, isz2, Theme.alpha(col, m.opacity * 0.92f), d);
                microLabel(c, label, cx, top + isz2 + lab * 0.95f, lab, Theme.alpha(col, 0.6f), m.opacity);
            }
            return;
        }
        float size = Math.min(hh * 2 * 0.42f, (hw * 2 * 0.82f) / (label.length() * 0.62f)) * s;
        TEXT.setLetterSpacing(label.length() > 1 ? 0.06f : 0f);
        label(c, label, cx, cy + off, size, col, m.opacity);
        TEXT.setLetterSpacing(0f);
    }

    private static final android.graphics.Path CLIP_RING = new android.graphics.Path();
    private static final android.graphics.Path CLIP = new android.graphics.Path();
    private android.graphics.LinearGradient grad;
    private float gradT, gradB;
    private static final Paint GRAD = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Surface texture: a soft top-to-bottom gradient and, on pedals, machined grip ridges. */
    private void grain(Canvas c, Metrics m, float l, float t, float r, float b, float radius, boolean pedal, boolean light) {
        float d = m.d;
        c.save();
        CLIP.reset();
        R.set(l, t, r, b);
        CLIP.addRoundRect(R, radius, radius, android.graphics.Path.Direction.CW);
        c.clipPath(CLIP);
        if (grad == null || gradT != t || gradB != b) {
            gradT = t; gradB = b;
            grad = new android.graphics.LinearGradient(0, t, 0, b, 0x14FFFFFF, 0x30000000, android.graphics.Shader.TileMode.CLAMP);
        }
        GRAD.setShader(grad);
        GRAD.setAlpha((int) (255 * m.opacity));
        c.drawRect(l, t, r, b, GRAD);
        if (pedal) {
            float y0 = t + (b - t) * 0.13f, y1 = t + (b - t) * 0.56f, step = 7 * d;
            LINE.setStrokeWidth(Math.max(1f, d));
            for (float y = y0; y < y1; y += step) {
                LINE.setColor(Theme.alpha(0x59000000, m.opacity));
                c.drawLine(l + (r - l) * 0.2f, y, r - (r - l) * 0.2f, y, LINE);
                LINE.setColor(Theme.alpha(0x12FFFFFF, m.opacity));
                c.drawLine(l + (r - l) * 0.2f, y + d, r - (r - l) * 0.2f, y + d, LINE);
            }
        }
        c.restore();
    }

    private static int ink(float a) { return Theme.withAlpha(onColor(ThemeState.c[Theme.BG0]), (int) (255 * a)); }

    /** An open circle: thin and quiet at rest, thicker and filled with its colour while held. */
    private void drawRing(Canvas c, Metrics m) {
        float d = m.d, s = 1f - 0.05f * p;
        boolean big = icon == Icons.UP || icon == Icons.DOWN;
        float R0 = Math.min(hw, hh) * s;
        float sw = big ? (1.5f + 3f * p) * d : (1.5f + 1f * p) * d;
        int rest = ink(big ? 0.25f : 0.5f);
        boolean showLevel = big && analog && p > 0 && level < 0.995f;
        int stroke = Theme.lerp(rest, Theme.withAlpha(accent, 0xFF), p);
        int disc = Theme.withAlpha(accent, (int) (0x2E * p));
        FILL.setColor(Theme.alpha(disc, m.opacity));
        c.drawCircle(cx, cy, R0 - sw, FILL);
        if (showLevel) { // how hard the pedal is pressed: the ring fills from the bottom up to the thumb's level
            c.save();
            CLIP_RING.reset();
            CLIP_RING.addCircle(cx, cy, R0 - sw, android.graphics.Path.Direction.CW);
            c.clipPath(CLIP_RING);
            FILL.setColor(Theme.alpha(Theme.withAlpha(accent, 0x70), m.opacity));
            c.drawRect(cx - R0, cy + R0 - 2 * R0 * level, cx + R0, cy + R0, FILL);
            c.restore();
        }
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(stroke, m.opacity));
        c.drawCircle(cx, cy, R0 - sw / 2, LINE);
        if (big) { // a short inner arc in the pedal's colour, faint until pressed
            LINE.setStrokeWidth(3 * d);
            LINE.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            LINE.setColor(Theme.alpha(Theme.withAlpha(accent, (int) (0x59 + 0xA6 * p)), m.opacity));
            float r2 = R0 - 11 * d;
            R.set(cx - r2, cy - r2, cx + r2, cy + r2);
            c.drawArc(R, -145, 110, false, LINE);
            LINE.setStrokeCap(android.graphics.Paint.Cap.BUTT);
        }
        float isz = big ? R0 * 0.52f : Math.min(R0 * 0.9f, 26 * d);
        int icol = big ? Theme.lerp(ink(0.7f), ink(1f), p) : Theme.lerp(ink(0.75f), accent, p);
        Icons.draw(c, icon, cx, cy, isz, Theme.alpha(icol, m.opacity), d);
    }

    /** Just an icon, no box: the utility keys. */
    private void drawBare(Canvas c, Metrics m) {
        float s = 1f - 0.05f * p;
        Icons.draw(c, icon, cx, cy, Math.min(hh * 2 * 0.62f, 26 * m.d) * s, Theme.alpha(Theme.lerp(ink(0.7f), ink(1f), p), m.opacity), m.d);
    }

    private static final int INK_PEDAL = 0xFF9CA3AF, INK_UTIL = 0xFFD1D5DB, INK_KEY = 0xFFE5E7EB;

    /**
     * Every other key in the Onyx theme, in the same minimal language as the racing rings: a thin outline, a nearly
     * transparent inside and a legend. The four face buttons wear their colour on the outline and the letter; held, any
     * key brightens, fills a little and shrinks to 0.95.
     */
    private void drawStrict(Canvas c, Metrics m) {
        float d = m.d, s = 1f - 0.05f * p;
        float l = cx - hw * s, t = cy - hh * s, r = cx + hw * s, b = cy + hh * s;
        boolean circle = Math.abs(hw - hh) < 1f;
        float radius = circle ? Math.min(hw, hh) * s : Math.min(14 * d, Math.min(hw, hh) * s);
        int tint = face >= 0 ? ThemeState.c[Theme.FACE_A + face] : ink(1f);
        int rest = face >= 0 ? Theme.withAlpha(tint, 0xC0) : ink(0.42f);
        int held = face >= 0 ? tint : ink(0.95f);
        float sw = (1.5f + 0.8f * p) * d;
        int fill = Theme.lerp(ink(m.onPicture ? 0.10f : 0.03f), Theme.withAlpha(tint, 0x33), p);
        FILL.setColor(Theme.alpha(fill, m.opacity));
        R.set(l, t, r, b);
        c.drawRoundRect(R, radius, radius, FILL);
        LINE.setStrokeWidth(sw);
        LINE.setColor(Theme.alpha(Theme.lerp(rest, held, p), m.opacity));
        R.set(l + sw / 2, t + sw / 2, r - sw / 2, b - sw / 2);
        c.drawRoundRect(R, Math.max(0, radius - sw / 2), Math.max(0, radius - sw / 2), LINE);
        int legend = face >= 0 ? Theme.lerp(Theme.withAlpha(tint, 0xE6), tint, p) : Theme.lerp(ink(0.85f), ink(1f), p);
        float size = Math.min(hh * 2 * 0.40f, (hw * 2 * 0.80f) / (label.length() * 0.62f)) * s;
        if (label.length() > 1) tracked(c, label, cx, cy, Math.min(size, 15 * d), d, legend, m.opacity, (r - l) - 20 * d);
        else label(c, label, cx, cy, size, legend, m.opacity);
    }

    /** Uppercase condensed label with 1.5 dp tracking, shrunk to fit {@code room} px when given. */
    private static void tracked(Canvas c, String s, float x, float y, float size, float d, int color, float opacity, float room) {
        android.graphics.Typeface old = TEXT.getTypeface();
        TEXT.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        TEXT.setTextSize(size);
        TEXT.setLetterSpacing(1.5f * d / size);
        if (room > 0 && TEXT.measureText(s) > room) size = size * room / TEXT.measureText(s);
        TEXT.setLetterSpacing(1.5f * d / size);
        label(c, s, x, y, size, color, opacity);
        TEXT.setLetterSpacing(0f);
        TEXT.setTypeface(old);
    }

    /** A thin lit edge along the top of a key and a hairline around it: an anodised, machined look. */
    private void highlight(Canvas c, Metrics m, float l, float t, float r, float b, float radius, boolean light) {
        float d = m.d;
        int hi = light ? 0xFFFFFFFF : 0xFFFFFFFF;
        LINE.setStrokeWidth(d);
        LINE.setColor(Theme.alpha(Theme.withAlpha(hi, 0x24), m.opacity));
        c.save();
        c.clipRect(l, t, r, t + Math.min(radius, (b - t) * 0.5f) + 2 * d);
        R.set(l + 1.5f * d, t + 1.5f * d, r - 1.5f * d, b - 1.5f * d);
        c.drawRoundRect(R, Math.max(0, radius - 1.5f * d), Math.max(0, radius - 1.5f * d), LINE);
        c.restore();
    }

    /** A small, wide-tracked caption in a condensed face. */
    private static void microLabel(Canvas c, String s, float x, float y, float size, int color, float opacity) {
        android.graphics.Typeface old = TEXT.getTypeface();
        TEXT.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        TEXT.setLetterSpacing(0.14f);
        label(c, s, x, y, size, color, opacity);
        TEXT.setLetterSpacing(0f);
        TEXT.setTypeface(old);
    }

    /** A pedal zone: invisible until touched, then a soft glow in the pedal's colour. */
    private void drawZone(Canvas c, Metrics m) {
        int[] k = ThemeState.c;
        if (p > 0) {
            R.set(cx - hw, cy - hh, cx + hw, cy + hh);
            FILL.setColor(Theme.alpha(Theme.withAlpha(accent, 0x70), p * Math.max(0.4f, m.opacity)));
            c.drawRoundRect(R, 28 * m.d, 28 * m.d, FILL);
        }
        // faint hint at the lower outer corner so the zone can be found
        float side = cx < m.w / 2 ? 1f : -1f;
        float tx = side > 0 ? cx - hw + 58 * m.d : cx + hw - 58 * m.d, ty = cy + hh - 30 * m.d;
        label(c, label, tx, ty, 13 * m.d, Theme.lerp(k[Theme.PAD_GLYPH], accent, 0.6f), 0.35f + 0.5f * p);
    }
}
