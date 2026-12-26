package app.padlink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Screen facts and user settings that decide where elements go and how they look. */
final class Metrics {
    float w, h, d;                   // view size in px, and density
    float scale = 1f, opacity = 0.9f;
    float left, top, right, bottom;  // safe-area insets in px
    boolean mirror;
    float margin;                    // extra gap to the edge, px
}
