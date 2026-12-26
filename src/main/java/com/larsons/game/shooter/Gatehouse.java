package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;
import com.larsons.game.shooter.Places.Frame;

/**
 * Where a party meets before a run and comes back to after it: the yard of a castle, a fire burning in it. At its far end stand the three gates, side by
 * side. To the right before them is a roof with the machine that sells guns and ammo under it, and the chest with what was sent home; to the
 * left are the party's tents. The bookmaker has their stand on the way there, where nobody misses it. Behind that one side of the yard has straw men to
 * try guns on, and the other ledges to climb, and mud. Stairs go up beside the gates, and from there one can go round the yard on top of its walls, with
 * something to jump, slide or climb for every part of the way. {@link Outdoors} has it built, as it does its own places.
 */
final class Gatehouse {

    private static final double H = Places.H, QUARTER = Places.QUARTER, SPAN = Plan.SPAN;
    /** How many times {@link #SPAN} the room is across: the wall, and a little land behind it. */
    static final int SPANS = 16;
    /** Where the middle of the wall is; half of how thick it is, and how high one walks on it. */
    private static final double WALL = 15 * H, THICK = 1.30, WALK = 3.36;
    /** The last anybody gets: to the middle of its breastwork. There the gates stand, too. */
    static final double LAST = WALL + 0.95;
    /** The way one looks who stands at each side of the wall and looks into the yard: ahead of who comes in, right, behind, left. */
    private static final double[] YAW = {0, -QUARTER, Math.PI, QUARTER};
    /** The fire; and the roof for shop and chest, which is turned to who comes in. */
    private static final double FIRE_U = -7.6, FIRE_W = -12.6, SHOP_U = 15.4, SHOP_W = -19.4, SHOP_YAW = -0.70;
    /** The bookmaker's stand. */
    private static final double BETS_U = 6.7, BETS_W = -14.7, BETS_YAW = -0.52;

    private final Outdoors o;
    private final Land land;

    Gatehouse(Outdoors o) {
        this.o = o;
        land = o.land;
    }

    void lay(Frame f) {
        // (trodden for hundreds of years, but no table)
        f.shape(-30, -30, 30, 30, (x, z, h) -> h + 0.13 * (o.noise(x, z, 5.2, 71) - 0.5));
        walls(f);
        gates(f);
        camp(f);
        market(f);
        range(f);
        ledges(f);
        rest(f);
        bets(f);
        for (int i = 0; i < 16; i++) {
            double u = new double[]{-0.5, 0.5, -1.5, 1.5}[i % 4] * 1.5, w = 0.4 + (i / 4) * 1.5;
            o.later.add(() -> o.starts.add(new double[]{u, land.height(u, w), w, Math.PI}));
        }
    }

    private boolean luck(double of) {
        return o.next() < of;
    }

    private double any() {
        return o.next() * 6.283;
    }

    /** A post with a board, and what is written on it. */
    private void sign(Frame f, double u, double w, double yaw, String text) {
        f.put("signpost", u, w, yaw, 1);
        o.later.add(() -> o.signs.add(new Layout.Sign(u, land.height(u, w) + 2.55, w, text)));
    }

    // ---- the wall

    private static double u(int side, double along, double in) {
        return side % 2 == 0 ? along : side == 1 ? WALL - in : -WALL + in;
    }

    private static double w(int side, double along, double in) {
        return side % 2 == 1 ? along : side == 0 ? -WALL + in : WALL - in;
    }

    /** Something {@code in} metres before the middle of the wall on {@code side}, turned as the wall is. */
    private void on(Frame f, String piece, int side, double along, double in, double h, boolean twin) {
        f.put(piece, u(side, along, in), w(side, along, in), YAW[side], 1, h, twin);
    }

    /** Something to read up there, by a lantern. */
    private void up(Frame f, int side, double along, String text) {
        double u = u(side, along, 1.12), w = w(side, along, 1.12);
        on(f, "crook lantern", side, along, 1.12, WALK, false);
        if (text != null) o.signs.add(new Layout.Sign(u, WALK + 2.5, w, text));
    }

    /**
     * A part of the wall on {@code side}, from {@code from} on (halves of a span), toward more x or z, piece by piece. w: a length of it, two halves; h: one half; s:
     * stairs up to it, four halves, and z: stairs that go down where those go up; -: a half that has fallen; |: here it ends, or begins again.
     */
    private void wall(Frame f, int side, int from, String of) {
        double at = from * H;
        for (int i = 0; i < of.length(); i++) {
            char c = of.charAt(i);
            double wide = c == '|' ? 0 : c == 'h' || c == '-' ? H : c == 'w' ? SPAN : 2 * SPAN, mid = at + wide / 2;
            at += wide;
            if (c == '|') {
                boolean ends = i > 0 && of.charAt(i - 1) != '-';
                // (what is left of its breastwork is on the outer side of it)
                f.put("rampart face", u(side, mid, 0), w(side, mid, 0), side % 2 == 0 ? (ends ? QUARTER : -QUARTER) : ends ? 0 : Math.PI, 1, f.y, ends == side > 1);
            } else if (c == '-') {
                on(f, luck(0.7) ? "railing 1" : "railing 2", side, mid, WALL - LAST + 0.24, f.y, false);
            } else {
                on(f, c == 'w' ? "rampart" : c == 'h' ? "rampart short" : "rampart stair", side, mid, 0, f.y, c == 's' != side < 2 && c != 'w' && c != 'h');
                if (c == 'w') face(f, side, mid);
            }
        }
    }

    /** What is on the inner face of a length of it. */
    private void face(Frame f, int side, double along) {
        double what = o.next();
        if (what < 0.30) on(f, "torch", side, along, THICK + 0.02, f.y, false);
        else if (what < 0.48) on(f, luck(0.5) ? "banner 1" : "banner 2", side, along, THICK + 0.03, f.y - 1.40, false);
        else if (what < 0.80) on(f, "ivy 1", side, along + 1.2 * (o.next() - 0.5), THICK + 0.03, f.y, luck(0.5));
    }

    private void walls(Frame f) {
        for (int i = 0; i < 4; i++) f.put("rampart corner", i == 0 || i == 3 ? -WALL : WALL, i < 2 ? -WALL : WALL, YAW[i], 1, f.y);
        wall(f, 0, -14, "wwz|");
        wall(f, 0, 6, "|sww");
        wall(f, 1, -14, "wwwwwwwwwwwwww");
        wall(f, 2, -14, "wwwwwwzwwwwww");
        wall(f, 3, -14, "ww|--|ww|---|hww|----|www");
        // to the left: three gaps, each wider than the one before
        up(f, 3, -21.6, "A gap of 3.5 m: sprint and jump");
        up(f, 3, -9.0, "5.6 m: jump, then dash");
        up(f, 3, 7.8, "7.7 m: sprint, jump, and dash at the end");
        for (double[] gap : new double[][]{{-21.0, -16.8}, {-8.4, -2.1}, {8.4, 16.8}}) {
            double mid = (gap[0] + gap[1]) / 2, wide = (gap[1] - gap[0]) / 2 - 0.9;
            f.put("stone heap 2", -WALL - 0.1, mid + 0.4 * wide, any(), 0.9);
            f.put(luck(0.5) ? "fallen wall 1" : "fallen wall 2", -WALL + 1.9, mid - 0.5 * wide, any(), 0.8);
            if (wide > 2) f.put("stone block 1", -WALL + 0.6, mid - 0.9 * wide, any(), 1);
        }
        // behind: beams to slide under
        up(f, 2, -25.6, "Sprint and crouch: slide under the beams");
        for (int i = 0; i < 3; i++) on(f, "hurdle " + (1 + i % 2), 2, -22.2 + i * 4.6, 0, 0, luck(0.5));
        // to the right, over the straw men: things in the way
        up(f, 1, 13.4, "Jump at what stands in your way, and you climb over it");
        on(f, "crates", 1, 11.0, 0.26, WALK, false);
        on(f, "stone block 2", 1, 5.2, 0.72, WALK, false);
        on(f, "stone block 2", 1, 5.3, -0.24, WALK, true);
        on(f, "crates", 1, -0.8, 0.26, WALK, true);
        up(f, 1, -14.0, null);
        up(f, 2, 14.0, null);
    }

    // ---- the gates, and the pavement before them

    private void gates(Frame f) {
        f.paving(-6, -16, 6, -8, f.y);
        f.paving(-1, -8, 1, -2, f.y);
        f.paving(-2, -2, 2, 2, f.y);
        land.level(-6 * H, -16 * H, 6 * H, -8 * H, f.y, 1.6);
        land.level(-H, -8 * H, H, -2 * H, f.y, 1.6);
        land.level(-2 * H, -2 * H, 2 * H, 2 * H, f.y, 1.6);
        for (int i = -1; i <= 1; i++) {
            double u = i * 4 * H, y = f.y + Land.PAVED;
            f.put(i == 0 ? "yard gate tower" : "yard gate", u, -LAST, 0, 1, y, i > 0);
            o.gates.add(new Layout.Gate(u, y, -LAST + 0.20, 0));
        }
        for (int i = 0; i < 4; i++) f.put("brazier", (i - 1.5) * 4 * H, -LAST + 3.4, 0, 1.15);
        sign(f, -11.0, -26.6, 0.5, "Up on the walls: something for every move");
    }

    // ---- the fire and the tents

    private void camp(Frame f) {
        land.level(FIRE_U - 1.6, FIRE_W - 1.6, FIRE_U + 1.6, FIRE_W + 1.6, f.y, 1.5);
        f.put("bonfire", FIRE_U, FIRE_W, 0, 1);
        double[] seats = {0.35, 1.45, 2.65, 3.75, 4.85};
        for (double t : seats) f.put("log seat", FIRE_U + 3.1 * StrictMath.sin(t), FIRE_W + 3.1 * StrictMath.cos(t), t + Math.PI + 0.16 * (o.next() - 0.5), 1);
        double[][] tents = {{-13.2, -19.0}, {-16.6, -14.6}, {-16.4, -8.8}, {-12.4, -4.6}};
        for (int i = 0; i < tents.length; i++) {
            double[] t = tents[i];
            f.put("tent " + (1 + i % 2), t[0], t[1], StrictMath.atan2(FIRE_U - t[0], FIRE_W - t[1]) + 0.3 * (o.next() - 0.5), 1);
        }
        f.put("cart", -21.4, -20.4, 0.7, 1);
        f.put("crates", -18.6, -21.6, 0.2, 1);
        f.put("barrels", -20.2, -11.9, 0.4, 1);
        f.put("sacks", -14.7, -17.0, 2.2, 1);
        f.put("log", -22.4, -6.6, 1.2, 1);
        f.put("trestle", -12.6, -8.0, 0.9, 1);
        land.trodden(FIRE_U, FIRE_W, 5.4);
        f.way(2.6, -2.6, -9, FIRE_U, FIRE_W);
        f.way(1.8, FIRE_U, FIRE_W, -13.4, -23.8, -12.0, -27.6);
        f.way(1.8, FIRE_U, FIRE_W, -20.5, -14.5);
        f.way(1.8, -12, -5, -22, 2.1);
    }

    // ---- shop and chest under their roof

    private void market(Frame f) {
        double s = StrictMath.sin(SHOP_YAW), c = StrictMath.cos(SHOP_YAW);
        land.level(SHOP_U - 4, SHOP_W - 4, SHOP_U + 4, SHOP_W + 4, f.y, 1.6);
        f.put("market", SHOP_U, SHOP_W, SHOP_YAW, 1, f.y);
        // (their backs against its back wall)
        double y = f.y + 0.08;
        o.shop = under(-0.55, -1.22, y);
        o.chest = under(2.75, -1.18, y);
        o.unseen.at(o.shop[0], y, o.shop[2], SHOP_YAW);
        o.unseen.block(-1.45, 0, -0.45, 1.45, 2.3, 0.33, true);
        o.unseen.at(o.chest[0], y, o.chest[2], SHOP_YAW);
        o.unseen.block(-0.60, 0, -0.33, 0.60, 0.60, 0.33, true);
        o.unseen.home();
        o.signs.add(new Layout.Sign(o.shop[0] + 0.3 * s, y + 2.62, o.shop[2] + 0.3 * c, "Guns and ammo for your coins"));
        o.signs.add(new Layout.Sign(o.chest[0], y + 1.75, o.chest[2], "What you sent home"));
        double[] shelf = under(-3.05, -1.66, y), sacks = under(-3.4, 0.6, y), barrel = under(-5.6, -0.4, y), crates = under(5.7, -0.6, y);
        f.put("shelf", shelf[0], shelf[2], SHOP_YAW, 1, y);
        f.put("sacks", sacks[0], sacks[2], SHOP_YAW + 1.9, 1, y);
        f.put("barrels", barrel[0], barrel[2], SHOP_YAW + 0.5, 1);
        f.put("crates", crates[0], crates[2], SHOP_YAW - 0.2, 1);
        double[] a = under(0, 4.4, y);
        land.trodden(a[0], a[2], 3.6);
        f.way(2.8, 1.5, -9.5, a[0], a[2]);
        f.way(2.4, a[0], a[2], 7.0, -23.0);
    }

    /** A place under that roof: {@code u} to the right and {@code w} to the front of its middle. */
    private double[] under(double u, double w, double y) {
        double s = StrictMath.sin(SHOP_YAW), c = StrictMath.cos(SHOP_YAW);
        return new double[]{SHOP_U + c * u + s * w, y, SHOP_W - s * u + c * w, SHOP_YAW};
    }

    // ---- the bookmaker's stand

    private void bets(Frame f) {
        double s = StrictMath.sin(BETS_YAW), c = StrictMath.cos(BETS_YAW);
        land.level(BETS_U - 1.6, BETS_W - 1.6, BETS_U + 1.6, BETS_W + 1.6, f.y, 1.4);
        f.put("bookmaker", BETS_U, BETS_W, BETS_YAW, 1, f.y);
        o.bets = new double[]{BETS_U, f.y, BETS_W, BETS_YAW};
        o.signs.add(new Layout.Sign(BETS_U + 0.5 * s, f.y + 3.30, BETS_W + 0.5 * c, "Wager tokens on the run"));
        land.trodden(BETS_U + 1.4 * s, BETS_W + 1.4 * c, 1.9);
    }

    // ---- straw men

    private void range(Frame f) {
        double line = -H;
        for (int i = 0; i < 4; i++) f.put(i % 2 == 0 ? "low wall 1" : "low wall 2", (5 + 2 * i) * H, line, 0, 1);
        double[][] men = {{13.4, 8.0}, {19.6, 12.5}, {15.6, 17.5}, {22.2, 24.0}};
        for (double[] m : men) o.later.add(() -> o.dummies.add(new double[]{m[0], land.height(m[0], m[1]), m[1], Math.PI}));
        sign(f, 9.0, line - 1.2, 0, "Straw men: try your guns and ammo on them");
        o.signs.add(new Layout.Sign(men[3][0], 2.6, men[3][1], "It has an overshield: try electric ammo"));
        double[][] stands = {{24.4, 9.4}, {11.2, 15.0}, {18.8, 21.6}, {26.0, 18.2}};
        for (double[] t : stands) f.put("target", t[0], t[1], Math.PI + 0.3 * (o.next() - 0.5), 1);
        f.put("bales 1", 11.8, 24.6, 0.1, 1);
        f.put("bales 2", 16.2, 26.2, 0.4, 1);
        f.put("bales 1", 25.2, 25.6, -0.2, 1);
        f.put("bales 1", 8.6, 10.4, QUARTER + 0.1, 1);
        f.put("bales 2", 8.4, 18.0, 1.2, 1);
        f.put("spear rack", 26.6, -5.2, -QUARTER - 0.1, 1);
        f.put("table", 23.2, -5.4, QUARTER, 1);
        f.put("crate", 25.0, -2.6, 0.3, 1);
        f.put("crook lantern", 8.5, -3.4, -0.5, 1);
        f.put("crook lantern", 27.2, -2.4, Math.PI, 1);
        f.put("brazier", 9.6, 14.0, 0, 1.1);
        f.put("brazier", 27.4, 22.0, 0, 1.1);
        f.yard(8.6, -6.4, 27.4, -2.4, 1.5);
        f.way(2.6, 2.5, -1.0, 10, -4.4);
        f.way(2.4, 17.6, -10.4, 16.8, -4.8);
        for (double[] m : men) land.trodden(m[0], m[1], 1.7);
    }

    // ---- ledges against the wall, and mud

    private void ledges(Frame f) {
        // (whoever has fallen off the wall gets up again here)
        f.terrace(-15, 0, -11, 4, f.y, Places.HIGH);
        f.terrace(-11, 0, -9, 4, f.y, Places.UP);
        sign(f, -18.2, -0.9, 0.6, "1 m, and 1 m more: jump at a ledge, and you climb it");
        sign(f, -25.4, -1.2, 0.2, "2.1 m: as high as you can climb");
        f.put("crate", -27.6, 7.2, 0.2, 1);
        f.put("target", -29.4, 2.8, QUARTER, 1);
        f.put("brazier", -23.9, 7.6, 0, 1.1);
        o.places.water(-14.6, 15.0, 3.3, 0.32, f.y, 2.2);
        sign(f, -10.4, 12.4, 0.8, "Mud: a third slower");
        f.way(2.2, -4.5, 3.0, -16.4, 3.0);
        f.way(2.0, -4.5, 4.0, -10.8, 14.2);
    }

    // ---- what else there is

    private void rest(Frame f) {
        f.put("well", 1.2, 13.0, 0.3, 1.1);
        f.put("dead tree 1", 4.4, 15.6, 0.7, 1.1);
        f.put("bench", -1.6, 14.4, 2.2, 1);
        f.put("dead tree 3", -23.4, 21.4, 2.1, 1.25);
        f.put("dead tree 2", 25.6, -13.0, 4.0, 1);
        f.put("shed", 26.8, -20.4, -QUARTER, 1);
        f.put("spades", 24.7, -19.0, -QUARTER, 1);
        f.way(1.8, 0, 4.4, 0.2, 27.4);
        f.way(1.6, 20.5, -13.6, 23.8, -20);
        // those who came back, but not all of them
        for (int i = 0; i < 4; i++) f.put("headstone " + (1 + (i * 4 + 2) % 9), -27.6 + i * 2.2, 25.6 + 0.3 * o.next(), Math.PI + 0.14 * (o.next() - 0.5), 1);
        for (int i = 0; i < 3; i++) f.put("grave cross " + (1 + i), -26.4 + i * 2.2, 20.6 + 0.3 * o.next(), Math.PI + 0.14 * (o.next() - 0.5), 1);
        f.put("grave light", -25.0, 24.4, 0, 1);
        f.put("lantern stone", -18.6, 22.0, 0.4, 1);
        double[][] lights = {{-3.6, -5.0, QUARTER}, {8.9, -11.8, 0.4}, {-4.2, 8.6, 0.4}, {3.4, 21.0, 2.6}, {-16.0, 9.0, 1.0}};
        for (double[] l : lights) f.put("crook lantern", l[0], l[1], l[2], 1);
        for (int i = 0; i < 9; i++) {
            double[][] at = {{-28.6, -26.4}, {28.4, -27.0}, {28.6, 28.2}, {-28.4, 28.6}, {-28.8, -11.0}, {29.0, 4.6}, {-8.0, 28.6}, {8.6, 28.8}, {-26.0, 11.6}};
            f.put("thorns " + (1 + i % 2), at[i][0], at[i][1], any(), 0.8 + 0.4 * o.next());
        }
    }
}
