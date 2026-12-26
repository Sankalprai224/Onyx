package app.padlink;

/** A look for the whole app: surfaces and text on the home screen, and the controller's buttons. */
final class Theme {
    // Colour roles, in the order the constructor takes them.
    static final int BG0 = 0, BG1 = 1, SURFACE = 2, SURFACE_HI = 3, TEXT = 4, TEXT_DIM = 5, ACCENT = 6, ON_ACCENT = 7,
            PAD_FILL = 8, PAD_FILL_DOWN = 9, PAD_STROKE = 10, PAD_STROKE_DOWN = 11, PAD_GLYPH = 12,
            STICK_BASE = 13, STICK_KNOB = 14, FACE_A = 15, FACE_B = 16, FACE_X = 17, FACE_Y = 18, LIP = 19, N = 20;

    final String id, name;
    final int[] c;
    final float corner; // button corner radius as a fraction of its short side: 0.5 is a circle
    final float stroke; // outline width in dp
    final float faceTint; // 1 = colour A/B/X/Y like a console pad, 0 = same as other buttons
    boolean strict;       // the Onyx material: one gradient slab, 1 dp hairline, soft diffuse shadow
    final float keys;     // 0 = flat outlined buttons, 1 = solid keycaps with a visible lip that press down

    private Theme(String id, String name, float corner, float stroke, float keys, float tint, int[] c) {
        this.id = id;
        this.name = name;
        this.corner = corner;
        this.stroke = stroke;
        this.faceTint = tint;
        this.keys = keys;
        this.strict = id.equals("onyx");
        this.c = c;
    }

    private static int[] colors(int bg0, int bg1, int surface, int surfaceHi, int text, int textDim, int accent, int onAccent,
                                int fill, int fillDown, int stroke, int strokeDown, int glyph, int stickBase, int knob,
                                int a, int b, int x, int y, int lip) {
        return new int[]{bg0, bg1, surface, surfaceHi, text, textDim, accent, onAccent, fill, fillDown, stroke, strokeDown,
                glyph, stickBase, knob, a, b, x, y, lip};
    }

    // Palettes: a ground, one loud accent, and keys that feel like hardware.
    static final Theme[] ALL = {
            // Matte black, warm paper white, one signal orange.
            new Theme("onyx", "Onyx", 0.30f, 1.0f, 1f, 1f, colors(
                    0xFF0C0D0F, 0xFF141518, 0xFF1B1C20, 0xFF26282D, 0xFFF1EEE8, 0xFF8A8D93, 0xFFFF5A3C, 0xFF1A0800,
                    0xFF36363C, 0xFFFF5A3C, 0xFF505058, 0xFFFF8A70, 0xFFEDEAE4, 0x66000000, 0xFF3A3A40,
                    0xFFFF5A3C, 0xFFFF5A3C, 0xFFFF5A3C, 0xFFFF5A3C, 0xFF040405)),
            // Black with brushed gold legends.
            new Theme("gold", "Black & Gold", 0.5f, 1.2f, 1f, 1f, colors(
                    0xFF0B0A08, 0xFF16130D, 0xFF1D1910, 0xFF2B2518, 0xFFF4EBD6, 0xFF9C9076, 0xFFD9B25F, 0xFF1C1400,
                    0xFF1F1B13, 0xFFD9B25F, 0xFF6B5A31, 0xFFF0D590, 0xFFE8C97E, 0x66000000, 0xFF2E281A,
                    0xFFD9B25F, 0xFFD9B25F, 0xFFD9B25F, 0xFFD9B25F, 0xFF070604)),
            // Black and signal red.
            new Theme("crimson", "Black & Red", 0.22f, 1.0f, 1f, 1f, colors(
                    0xFF0A0506, 0xFF170809, 0xFF1F0E10, 0xFF2F1518, 0xFFF6ECEC, 0xFFA98588, 0xFFE50F22, 0xFFFFFFFF,
                    0xFF2A1215, 0xFFE50F22, 0xFF4F2227, 0xFFFF6A75, 0xFFFF4D5A, 0x66000000, 0xFF3A1A1E,
                    0xFFE50F22, 0xFFE50F22, 0xFFE50F22, 0xFFE50F22, 0xFF050102)),
            // White ceramic with a red button.
            new Theme("porcelain", "White & Red", 0.30f, 1.0f, 1f, 1f, colors(
                    0xFFF6F4F0, 0xFFEAE7E1, 0xFFFFFFFF, 0xFFEFECE6, 0xFF17171A, 0xFF7B7770, 0xFFE3241B, 0xFFFFFFFF,
                    0xFFFFFFFF, 0xFFE3241B, 0xFFFFFFFF, 0xFFFF7A70, 0xFF17171A, 0x1A000000, 0xFFFFFFFF,
                    0xFFE3241B, 0xFFE3241B, 0xFFE3241B, 0xFFE3241B, 0xFFBDB8AE)),
            // Light grey instrument body with coloured keys, after the classic pocket synths.
            new Theme("studio", "Studio", 0.22f, 1.0f, 1f, 1f, colors(
                    0xFFDDDBD6, 0xFFCFCDC7, 0xFFEAE8E3, 0xFFF4F2EE, 0xFF1B1B1B, 0xFF6F6D68, 0xFFFF5A1F, 0xFFFFFFFF,
                    0xFFF4F2EE, 0xFFFF5A1F, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF1B1B1B, 0x1F000000, 0xFFF4F2EE,
                    0xFF1FA463, 0xFFE8412A, 0xFF2D5BFF, 0xFFF2B705, 0xFFA9A69F)),
            // Pure white and ink: flat outlines, nothing else.
            new Theme("mono", "White", 0.5f, 1.6f, 0f, 0f, colors(
                    0xFFFFFFFF, 0xFFF1F1F1, 0xFFF7F7F7, 0xFFECECEC, 0xFF0A0A0A, 0xFF707070, 0xFF0A0A0A, 0xFFFFFFFF,
                    0x99FFFFFF, 0xFF0A0A0A, 0xFF0A0A0A, 0xFF0A0A0A, 0xFF0A0A0A, 0x14000000, 0xFF0A0A0A,
                    0xFF0A0A0A, 0xFF0A0A0A, 0xFF0A0A0A, 0xFF0A0A0A, 0xFF000000)),
            // The familiar four coloured face buttons.
            new Theme("console", "Console", 0.5f, 1.0f, 1f, 1f, colors(
                    0xFF0F1113, 0xFF181B1F, 0xFF1D2125, 0xFF282D33, 0xFFEEF0F2, 0xFF949BA3, 0xFF5BD16B, 0xFF05200A,
                    0xFF2A2E34, 0xFF4A5058, 0xFF3C424A, 0xFFFFFFFF, 0xFFEEF0F2, 0x66000000, 0xFF3A4048,
                    0xFF3FAE4F, 0xFFE0443E, 0xFF2D8CF0, 0xFFF5B90B, 0xFF05070A)),
            // See-through controls: best over your own picture.
            new Theme("glass", "Glass", 0.5f, 1.2f, 0f, 0f, colors(
                    0xFF18202B, 0xFF2D3D55, 0xFF2A3748, 0xFF384A62, 0xFFFFFFFF, 0xFFB5C3D6, 0xFF9ED0FF, 0xFF0B1F33,
                    0x30FFFFFF, 0x99FFFFFF, 0xCCFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0x30FFFFFF, 0xAAFFFFFF,
                    0xCCFFFFFF, 0xCCFFFFFF, 0xCCFFFFFF, 0xCCFFFFFF, 0xFF000000)),
            // For low vision: black ground, white outlines, yellow when held, black text on yellow.
            new Theme("contrast", "High contrast", 0.30f, 3.4f, 0f, 0f, colors(
                    0xFF000000, 0xFF000000, 0xFF111111, 0xFF2A2A2A, 0xFFFFFFFF, 0xFFD0D0D0, 0xFFFFEB3B, 0xFF000000,
                    0xCC000000, 0xFFFFEB3B, 0xFFFFFFFF, 0xFFFFEB3B, 0xFFFFFFFF, 0x55FFFFFF, 0xFFFFFFFF,
                    0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000)),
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
