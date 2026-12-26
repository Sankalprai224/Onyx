package app.padlink;

import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;

/**
 * The theme currently on screen. Changing it blends every colour, corner and outline over a short
 * time; views listen and redraw. Colours are plain ints so animating allocates nothing.
 */
final class ThemeState {
    static final int[] c = new int[Theme.N];
    static float corner = 0.5f, stroke = 1.6f, faceTint, keys;
    static Theme theme;

    private static final ArrayList<Runnable> listeners = new ArrayList<>();
    private static ValueAnimator anim;

    static void add(Runnable r) { listeners.add(r); }
    static void remove(Runnable r) { listeners.remove(r); }

    static void set(Theme t, boolean animate) {
        if (anim != null) anim.cancel();
        theme = t;
        if (!animate) {
            System.arraycopy(t.c, 0, c, 0, Theme.N);
            corner = t.corner;
            stroke = t.stroke;
            faceTint = t.faceTint;
            keys = t.keys;
            fire();
            return;
        }
        final int[] from = c.clone();
        final float fc = corner, fs = stroke, ff = faceTint, fk = keys;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(340);
        anim.setInterpolator(new DecelerateInterpolator(1.4f));
        anim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            for (int i = 0; i < Theme.N; i++) c[i] = Theme.lerp(from[i], t.c[i], f);
            corner = fc + (t.corner - fc) * f;
            stroke = fs + (t.stroke - fs) * f;
            faceTint = ff + (t.faceTint - ff) * f;
            keys = fk + (t.keys - fk) * f;
            fire();
        });
        anim.start();
    }

    private static void fire() {
        for (int i = listeners.size() - 1; i >= 0; i--) listeners.get(i).run();
    }
}
