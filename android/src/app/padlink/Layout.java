package app.padlink;

import java.util.ArrayList;

/**
 * A controller arrangement for one kind of game. Positions are dp on a 832 x 384 landscape phone
 * and scale with the user's size setting. Touch targets are at least 52 dp.
 */
final class Layout {
    interface Maker { void make(ArrayList<El> out); }

    final String id, name, games;
    private final Maker maker;

    private Layout(String id, String name, String games, Maker maker) {
        this.id = id;
        this.name = name;
        this.games = games;
        this.maker = maker;
    }

    /** Fresh elements each call, so the live controller and the previews never share positions. */
    El[] build() {
        ArrayList<El> l = new ArrayList<>();
        maker.make(l);
        return l.toArray(new El[0]);
    }

    /** Whether the racing layout steers by tilting the phone. Set before {@link #build()}. */
    static boolean tilt;

    static final int GAS = 0xFF3DDC84, BRAKE = 0xFFFF5A5F, NITRO = 0xFF2EC4FF, HAND = 0xFFFFB020;

    private static Btn pedal(int anchor, float ox, float oy, float w, float h, String label, int trigger, int color) {
        Btn b = new Btn(anchor, ox, oy, w, h, label, 0, trigger, -1);
        b.accent = color;
        return b;
    }

    private static Btn zone(int anchor, float ox, float oy, float w, float h, String label, int trigger, int color) {
        Btn b = pedal(anchor, ox, oy, w, h, label, trigger, color);
        b.zone = true;
        return b;
    }

    static Layout byId(String id) {
        for (Layout l : ALL) if (l.id.equals(id)) return l;
        return ALL[0];
    }

    static final Layout[] ALL = {
            // FIFA / EA FC, PES, NBA 2K: stick and a diamond, sprint on the right trigger.
            new Layout("football", "Football", "FIFA · EA FC · PES · NBA 2K", l -> {
                l.add(new Stick(El.BL, 120, 120, 140, false, true));
                l.add(new DPad(El.BC, -10, 62, 104));
                diamond(l, 150, 125, 66, 58);
                top(l);
            }),
            // Mortal Kombat, Tekken, Street Fighter: big d-pad with wide diagonals, four attacks, block on RT.
            new Layout("fighter", "Fighting", "Mortal Kombat · Tekken · Street Fighter", l -> {
                l.add(new DPad(El.BL, 128, 128, 210));
                diamond(l, 152, 128, 72, 60);
                top(l);
            }),
            // Racing, in the style of arcade racers: arrow pads to steer (or tilt the phone), pedals on the right.
            new Layout("racing", "Racing", "Forza · NFS · Dirt · GRID", l -> {
                if (tilt) { // tilt steers: the left half of the screen is the brake, the right half the gas
                    l.add(zone(El.BL, 203, 150, 406, 300, "BRAKE", Btn.LT, BRAKE));
                    l.add(zone(El.BR, 203, 150, 406, 300, "GAS", Btn.RT, GAS));
                    Btn mid = new Btn(El.TL, 48, 96, 60, 44, "CENTRE", 0, Btn.NONE, -1);
                    mid.recenter = true;
                    l.add(mid);
                } else {
                    l.add(new Steer(El.BL, 172, 78, 312, 140));
                    l.add(pedal(El.BR, 62, 108, 104, 196, "GAS", Btn.RT, GAS));
                    l.add(pedal(El.BR, 184, 88, 96, 156, "BRAKE", Btn.LT, BRAKE));
                }
                Btn nitro = new Btn(El.BR, 276, 190, 72, 72, "NITRO", Bit.A, Btn.NONE, -1);
                nitro.accent = NITRO;
                l.add(nitro);
                Btn hand = new Btn(El.BR, 276, 100, 72, 72, "E-BRAKE", Bit.X, Btn.NONE, -1);
                hand.accent = HAND;
                l.add(hand);
                l.add(new Btn(El.TR, 40, 30, 60, 52, "CAM", Bit.Y, Btn.NONE, -1));
                l.add(new Btn(El.TR, 118, 28, 68, 44, "PAUSE", Bit.START, Btn.NONE, -1));
            }),
            // Dead Cells: the same arrangement as the Moonlight "minimal" layout. Fixed stick on the left,
            // four face buttons and two bumpers in an arc under the right thumb, triggers above, start at the top.
            new Layout("action", "Action", "Dead Cells · Hades · Hollow Knight", l -> {
                l.add(new Stick(El.BL, 81, 92, 139, false, false));
                l.add(new Btn(El.BR, 54, 75, 64, 64, "A", Bit.A, Btn.NONE, 0));
                l.add(new Btn(El.BR, 131, 67, 59, 59, "X", Bit.X, Btn.NONE, 2));
                l.add(new Btn(El.BR, 46, 163, 59, 59, "B", Bit.B, Btn.NONE, 1));
                l.add(new Btn(El.BR, 123, 150, 53, 53, "Y", Bit.Y, Btn.NONE, 3));
                l.add(new Btn(El.BR, 201, 115, 48, 48, "RB", Bit.RB, Btn.NONE, -1));
                l.add(new Btn(El.BR, 115, 233, 48, 48, "LB", Bit.LB, Btn.NONE, -1));
                l.add(new Btn(El.BR, 38, 241, 53, 53, "RT", 0, Btn.RT, -1));
                l.add(new Btn(El.BR, 190, 201, 48, 48, "LT", 0, Btn.LT, -1));
                l.add(new Btn(El.TC, 100, 26, 76, 44, "START", Bit.START, Btn.NONE, -1));
            }),
            // The whole Xbox pad.
            new Layout("classic", "Classic", "Any game · full Xbox controller", l -> {
                l.add(new Stick(El.ML, 112, -10, 128, false, false));
                l.add(new DPad(El.BL, 250, 84, 128));
                l.add(new Stick(El.BR, 250, 84, 128, true, false));
                diamond(l, 118, 190, 62, 54);
                top(l);
                l.add(new Btn(El.TC, -34, 84, 60, 48, "L3", Bit.L3, Btn.NONE, -1));
                l.add(new Btn(El.TC, 34, 84, 60, 48, "R3", Bit.R3, Btn.NONE, -1));
            }),
    };

    // ---- shared pieces ----

    /** Triggers and bumpers along the top, back and start in the middle. */
    private static void top(ArrayList<El> l) {
        l.add(new Btn(El.TL, 60, 30, 96, 52, "LT", 0, Btn.LT, -1));
        l.add(new Btn(El.TL, 170, 30, 96, 52, "LB", Bit.LB, Btn.NONE, -1));
        l.add(new Btn(El.TR, 60, 30, 96, 52, "RT", 0, Btn.RT, -1));
        l.add(new Btn(El.TR, 170, 30, 96, 52, "RB", Bit.RB, Btn.NONE, -1));
        l.add(new Btn(El.TC, -100, 26, 76, 44, "BACK", Bit.BACK, Btn.NONE, -1));
        l.add(new Btn(El.TC, 100, 26, 76, 44, "START", Bit.START, Btn.NONE, -1));
    }

    /** X left, Y top, A bottom, B right: the usual diamond, measured from the bottom-right corner. */
    private static void diamond(ArrayList<El> l, float fromRight, float fromBottom, float size, float spread) {
        l.add(new Btn(El.BR, fromRight + spread, fromBottom, size, size, "X", Bit.X, Btn.NONE, 2));
        l.add(new Btn(El.BR, fromRight - spread, fromBottom, size, size, "B", Bit.B, Btn.NONE, 1));
        l.add(new Btn(El.BR, fromRight, fromBottom + spread, size, size, "Y", Bit.Y, Btn.NONE, 3));
        l.add(new Btn(El.BR, fromRight, fromBottom - spread, size, size, "A", Bit.A, Btn.NONE, 0));
    }
}
