package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;

/** A quiet racing dashboard for the middle of the screen: shift lights, speed and gear. Only drawn while a game sends data. */
final class Dashboard extends El {
    private static final int LEDS = 15;
    private float shownRpm, fade;

    Dashboard(int anchor, float ox, float oy, float w, float h) { super(anchor, ox, oy, w, h); }

    @Override void draw(Canvas c, Metrics m, float dt) {
        boolean live = Telemetry.fresh();
        fade += ((live ? 1f : 0f) - fade) * (1f - (float) Math.exp(-dt / 0.15f));
        if (Math.abs((live ? 1f : 0f) - fade) < 0.01f) fade = live ? 1f : 0f;
        animating = live || fade > 0f;
        if (fade <= 0f) return;
        float d = m.d;
        float max = Math.max(1f, Telemetry.maxRpm);
        shownRpm += (Telemetry.rpm - shownRpm) * (1f - (float) Math.exp(-dt / 0.04f));
        float frac = Math.max(0f, Math.min(1f, shownRpm / max));
        int white = onColor(ThemeState.c[Theme.BG0]);
        boolean limiter = Telemetry.shift >= 250;
        // the shift lights: green, then amber, then red, all flashing at the limiter
        float gap = 5 * d, lw = (2 * hw - gap * (LEDS - 1)) / LEDS, lh = 6 * d, top = cy - hh;
        boolean flash = limiter && ((System.nanoTime() / 90_000_000L) & 1) == 0;
        for (int i = 0; i < LEDS; i++) {
            float x = cx - hw + i * (lw + gap);
            int on = i < LEDS * 0.55f ? 0xFF22C55E : i < LEDS * 0.8f ? 0xFFF59E0B : 0xFFEF4444;
            boolean lit = (i + 1) / (float) LEDS <= frac + 0.001f;
            int col = lit ? (limiter && !flash ? Theme.withAlpha(on, 0x22) : on) : Theme.withAlpha(white, 0x1C);
            R.set(x, top, x + lw, top + lh);
            FILL.setColor(Theme.alpha(col, fade * m.opacity));
            c.drawRoundRect(R, lh / 2, lh / 2, FILL);
        }
        // speed, big, with its unit and the gear beside it
        float baseY = top + lh + 52 * d;
        TEXT.setTextAlign(Paint.Align.CENTER);
        android.graphics.Typeface old = TEXT.getTypeface();
        TEXT.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        TEXT.setLetterSpacing(0f);
        TEXT.setTextSize(46 * d);
        TEXT.setColor(Theme.alpha(Theme.withAlpha(white, 0xFF), fade * m.opacity));
        c.drawText(String.valueOf(Math.round(Telemetry.speed)), cx - 22 * d, baseY, TEXT);
        TEXT.setTextSize(11 * d);
        TEXT.setLetterSpacing(1.5f * d / (11 * d));
        TEXT.setColor(Theme.alpha(Theme.withAlpha(white, 0x88), fade * m.opacity));
        c.drawText("KM/H", cx - 22 * d, baseY + 16 * d, TEXT);
        String g = Telemetry.gear < 0 ? "R" : Telemetry.gear == 0 ? "N" : String.valueOf(Telemetry.gear);
        TEXT.setLetterSpacing(0f);
        TEXT.setTextSize(40 * d);
        TEXT.setColor(Theme.alpha(Theme.withAlpha(ThemeState.c[Theme.ACCENT], 0xFF), fade * m.opacity));
        c.drawText(g, cx + 70 * d, baseY, TEXT);
        TEXT.setTypeface(old);
    }
}
