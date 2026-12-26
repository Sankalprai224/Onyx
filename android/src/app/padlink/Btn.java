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
        // Rounded squares need more room than circles: draw them a little smaller so a tight cluster never
        // overlaps. Only the drawing shrinks; the touch area stays full size.
        float square = w == h ? Math.min(1f, Math.max(0f, (0.5f - ThemeState.corner) / 0.2f)) : 0f;
        float s = (1f - 0.09f * p) * (1f - 0.17f * square);
        int[] k = ThemeState.c;
        float ft = face >= 0 ? ThemeState.faceTint : 0f; // console theme colours the face buttons
        int fc = face >= 0 ? k[Theme.FACE_A + face] : 0;
        if (accent != 0) { ft = 0.85f; fc = accent; }
        int stroke = Theme.lerp(k[Theme.PAD_STROKE], fc, ft);
        int strokeDown = Theme.lerp(k[Theme.PAD_STROKE_DOWN], fc, ft);
        int fillDown = Theme.lerp(k[Theme.PAD_FILL_DOWN], Theme.withAlpha(fc, 0xE0), ft);
        int glyph = Theme.lerp(k[Theme.PAD_GLYPH], fc, ft);
        int glyphDown = (fillDown >>> 24) >= 0xB0 ? onColor(fillDown) : glyph;
        float radius = Math.min(hw, hh) * 2 * s * ThemeState.corner;
        shape(c, m, cx - hw * s, cy - hh * s, cx + hw * s, cy + hh * s, radius,
                Theme.lerp(k[Theme.PAD_FILL], fillDown, p), Theme.lerp(stroke, strokeDown, p));
        float size = Math.min(hh * 2 * 0.42f, (hw * 2 * 0.82f) / (label.length() * 0.62f)) * s;
        label(c, label, cx, cy, size, Theme.lerp(glyph, glyphDown, p), m.opacity);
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
