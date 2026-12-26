package app.padlink;

/** A look for the whole app: surfaces and text on the home screen, and the controller's buttons. */
final class Theme {
    // Colour roles, in the order the constructor takes them.
    static final int BG0 = 0, BG1 = 1, SURFACE = 2, SURFACE_HI = 3, TEXT = 4, TEXT_DIM = 5, ACCENT = 6, ON_ACCENT = 7,
            PAD_FILL = 8, PAD_FILL_DOWN = 9, PAD_STROKE = 10, PAD_STROKE_DOWN = 11, PAD_GLYPH = 12,
            STICK_BASE = 13, STICK_KNOB = 14, FACE_A = 15, FACE_B = 16, FACE_X = 17, FACE_Y = 18, N = 19;

    final String id, name;
    final int[] c;
    final float corner; // button corner radius as a fraction of its short side: 0.5 is a circle
    final float stroke; // outline width in dp
    final float faceTint; // 1 = colour A/B/X/Y like a console pad, 0 = same as other buttons

    private Theme(String id, String name, float corner, float stroke, int[] c) {
        this.id = id;
        this.name = name;
        this.corner = corner;
        this.stroke = stroke;
        this.faceTint = id.equals("console") ? 1f : 0f;
        this.c = c;
    }

    private static int[] colors(int bg0, int bg1, int surface, int surfaceHi, int text, int textDim, int accent, int onAccent,
                                int fill, int fillDown, int stroke, int strokeDown, int glyph, int stickBase, int knob,
                                int a, int b, int x, int y) {
        return new int[]{bg0, bg1, surface, surfaceHi, text, textDim, accent, onAccent, fill, fillDown, stroke, strokeDown,
                glyph, stickBase, knob, a, b, x, y};
    }

    static final Theme[] ALL = {
            new Theme("midnight", "Midnight", 0.5f, 1.6f, colors(
                    0xFF0C0F14, 0xFF151B26, 0xFF1A212C, 0xFF242D3B, 0xFFE9EDF3, 0xFF8D99AB, 0xFF4DD6C1, 0xFF06201C,
                    0x66202A38, 0xCC4DD6C1, 0xFF6C7C93, 0xFFB8FFF3, 0xFFE9EDF3, 0x33FFFFFF, 0xCC9FB2CC,
                    0xFF6C7C93, 0xFF6C7C93, 0xFF6C7C93, 0xFF6C7C93)),
            new Theme("ember", "Ember", 0.26f, 2.0f, colors(
                    0xFF14110D, 0xFF211B13, 0xFF261F16, 0xFF332A1D, 0xFFF4EBDD, 0xFFA8977C, 0xFFF5B942, 0xFF2A1C00,
                    0x99161310, 0xCCB8801F, 0xFFF5B942, 0xFFFFE08A, 0xFFF5B942, 0x33F5B942, 0xDDF5B942,
                    0xFFF5B942, 0xFFF5B942, 0xFFF5B942, 0xFFF5B942)),
            new Theme("neon", "Neon", 0.5f, 2.4f, colors(
                    0xFF070A12, 0xFF0F1426, 0xFF10172B, 0xFF1A2342, 0xFFE8F6FF, 0xFF7F93B5, 0xFF00E5FF, 0xFF00181C,
                    0x5500141A, 0xAAFF2BD6, 0xFF00E5FF, 0xFFFF2BD6, 0xFF00E5FF, 0x3300E5FF, 0xDD00E5FF,
                    0xFF00E5FF, 0xFF00E5FF, 0xFF00E5FF, 0xFF00E5FF)),
            new Theme("glass", "Glass", 0.5f, 1.2f, colors(
                    0xFF18202B, 0xFF2D3D55, 0xFF2A3748, 0xFF384A62, 0xFFFFFFFF, 0xFFB5C3D6, 0xFF9ED0FF, 0xFF0B1F33,
                    0x30FFFFFF, 0x99FFFFFF, 0xCCFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0x30FFFFFF, 0xAAFFFFFF,
                    0xCCFFFFFF, 0xCCFFFFFF, 0xCCFFFFFF, 0xCCFFFFFF)),
            new Theme("console", "Console", 0.5f, 2.0f, colors(
                    0xFF0F1113, 0xFF181B1F, 0xFF1D2125, 0xFF282D33, 0xFFEEF0F2, 0xFF949BA3, 0xFF5BD16B, 0xFF05200A,
                    0x66000000, 0xAA444444, 0xFFB0B0B0, 0xFFFFFFFF, 0xFFEEF0F2, 0x33FFFFFF, 0xCCB8BEC5,
                    0xFF4CAF50, 0xFFE53935, 0xFF2196F3, 0xFFFFC107)),
            new Theme("daylight", "Daylight", 0.5f, 2.0f, colors(
                    0xFFF2F4F8, 0xFFE3E8F0, 0xFFFFFFFF, 0xFFE8EDF5, 0xFF121722, 0xFF5B6678, 0xFF2F6BFF, 0xFFFFFFFF,
                    0xAAFFFFFF, 0xDD2F6BFF, 0xFF3B4658, 0xFF1744B8, 0xFF1B2230, 0x33000000, 0xDD3B4658,
                    0xFF3B4658, 0xFF3B4658, 0xFF3B4658, 0xFF3B4658)),
            // For low vision: black ground, white outlines, yellow when held, black text on yellow.
            new Theme("contrast", "High contrast", 0.30f, 3.4f, colors(
                    0xFF000000, 0xFF000000, 0xFF111111, 0xFF2A2A2A, 0xFFFFFFFF, 0xFFD0D0D0, 0xFFFFEB3B, 0xFF000000,
                    0xCC000000, 0xFFFFEB3B, 0xFFFFFFFF, 0xFFFFEB3B, 0xFFFFFFFF, 0x55FFFFFF, 0xFFFFFFFF,
                    0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF)),
    };

    static Theme byId(String id) {
        for (Theme t : ALL) if (t.id.equals(id)) return t;
        return ALL[0];
    }

    int color(int role) { return c[role]; }

    // ---- colour helpers (no allocation) ----

    static int lerp(int a, int b, float f) {
        int aa = a >>> 24, ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int ba = b >>> 24, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return ((int) (aa + (ba - aa) * f) << 24) | ((int) (ar + (br - ar) * f) << 16)
                | ((int) (ag + (bg - ag) * f) << 8) | (int) (ab + (bb - ab) * f);
    }

    static int alpha(int color, float mul) {
        int a = (int) ((color >>> 24) * mul);
        return (Math.min(255, Math.max(0, a)) << 24) | (color & 0xFFFFFF);
    }

    static int withAlpha(int color, int a) { return (a << 24) | (color & 0xFFFFFF); }
}
