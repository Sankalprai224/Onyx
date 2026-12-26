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
        for (El e : l) e.racingLook = id.equals("racing");
        return l.toArray(new El[0]);
    }

    /** Whether the racing layout steers by tilting the phone. Set before {@link #build()}. */
    static boolean tilt;

    /** Whether the racing layout steers with a floating wheel under the left thumb. Set before {@link #build()}. */
    static boolean wheel;

    static final int GAS = 0xFF22C55E, BRAKE = 0xFFEF4444, NITRO = 0xFF06B6D4, HAND = 0xFFF59E0B;

    private static Btn pedal(int anchor, float ox, float oy, float w, float h, String label, int trigger, int color) {
        Btn b = new Btn(anchor, ox, oy, w, h, label, 0, trigger, -1);
        b.accent = color;
        b.icon = trigger == Btn.RT ? Icons.GAS : Icons.BRAKE;
        return b;
    }

    private static Btn ring(Btn b, int icon) {
        b.icon = icon;
        b.look = Btn.RING;
        return b;
    }

    private static Btn bare(Btn b, int icon) {
        b.icon = icon;
        b.iconOnly = true;
        b.look = Btn.BARE;
        return b;
    }

    private static Btn icon(Btn b, int icon, boolean only) {
        b.icon = icon;
        b.iconOnly = only;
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
                } else if (wheel) {
                    Steer w = new Steer(El.BL, 108, 112, 150, 150);
                    w.wheel = true;
                    l.add(w);
                } else {
                    l.add(new Steer(El.BL, 168, 56, 304, 92));
                }
                if (!tilt) { // gas low on the right, brake above it and a little to the left: where a thumb reaches
                    Btn gas = new Btn(El.BR, 76, 76, 116, 116, "GAS", 0, Btn.RT, -1);
                    gas.accent = GAS;
                    gas.analog = true;
                    l.add(ring(gas, Icons.UP));
                    Btn brake = new Btn(El.BR, 124, 196, 100, 100, "BRAKE", 0, Btn.LT, -1);
                    brake.accent = BRAKE;
                    brake.analog = true;
                    l.add(ring(brake, Icons.DOWN));
                }
                Btn hand = new Btn(El.BR, 176, 62, 56, 56, "E-BRAKE", Bit.X, Btn.NONE, -1);
                hand.accent = HAND;
                l.add(ring(hand, Icons.PARK));
                Btn nitro = new Btn(El.BR, 226, 140, 56, 56, "NITRO", Bit.A, Btn.NONE, -1);
                nitro.accent = NITRO;
                l.add(ring(nitro, Icons.BOLT));
                l.add(new Dashboard(El.TC, 0, 92, 250, 90)); // appears only while a game sends racing data
                l.add(bare(new Btn(El.TR, 36, 27, 44, 38, "CAM", Bit.Y, Btn.NONE, -1), Icons.CAM));
                l.add(bare(new Btn(El.TR, 90, 27, 44, 38, "PAUSE", Bit.START, Btn.NONE, -1), Icons.PAUSE));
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
