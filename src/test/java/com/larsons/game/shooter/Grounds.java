package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;

/**
 * What the tests of the shooter's moves, guns and monsters stand on: plain blocks at known places. A hall with a gate, a chest, a shop and straw men; and
 * out of its back door a yard with something for each move: stairs, slopes, ledges to climb, gaps to dash across, beams to slide under, rubble, mud, a
 * house. No player ever gets there.
 */
final class Grounds extends Layout {

    /** The one there is. */
    static final Grounds ALL = new Grounds();

    /** The yard: from the least x and z to the most; and how high its walls are. */
    private static final double X0 = -46, X1 = 80, Z0 = -54, Z1 = 60, WALL = 7;
    /** The hall in it, and how high it is. */
    private static final double HX0 = 50, HX1 = 74, HZ = 10, HIGH = 6.2;

    private final Maker hills = new Maker(), floor = new Maker(), mud = new Maker(), stone = new Maker(), wood = new Maker(), rubble = new Maker(), roof = new Maker(), hidden = new Maker();

    Grounds() {
        super(new Site(Site.Size.GATEHOUSE, 0, false));
        for (double x = X0; x < X1; x += 9) {
            for (double z = Z0; z < Z1; z += 9.5) hills.flat(x, 0, z, x, 0, z + 9.5, x + 9, 0, z + 9.5, x + 9, 0, z);
        }
        stone.block(X0 - 1, -2, Z0 - 1, X1 + 1, WALL, Z0, true);
        stone.block(X0 - 1, -2, Z1, X1 + 1, WALL, Z1 + 1, true);
        stone.block(X0 - 1, -2, Z0, X0, WALL, Z1, true);
        stone.block(X1, -2, Z0, X1 + 1, WALL, Z1, true);
        hall();
        course();
        add(hills, "hills", Kind.EARTH);
        add(floor, "floor", Kind.STONE);
        add(mud, "mud", Kind.MUD);
        add(stone, "stone", Kind.STONE);
        add(wood, "wood", Kind.WOOD);
        add(rubble, "rubble", Kind.STONE);
        add(roof, "roof", Kind.STONE);
        add(hidden, UNSEEN, Kind.WOOD);
        done(new Ground(parts));
    }

    private void add(Maker m, String name, Kind kind) {
        parts.add(m.part(name, kind));
    }

    private void hall() {
        double t = 0.6, w = HZ + t;
        // the side the gate is in, and the one across from it with a way out to the yard
        stone.block(HX1, -1, -w, HX1 + t, HIGH, w, true);
        stone.block(HX0 - t, -1, -w, HX0, HIGH, -2.2, true);
        stone.block(HX0 - t, -1, 2.2, HX0, HIGH, w, true);
        stone.block(HX0 - t, 3.4, -2.2, HX0, HIGH, 2.2, false);
        // one whole side; and one open above a counter, to shoot out of
        stone.block(HX0, -1, -w, HX1, HIGH, -HZ, true);
        stone.block(HX0, -1, HZ, 56, HIGH, w, true);
        stone.block(70, -1, HZ, HX1, HIGH, w, true);
        stone.block(56, 3.6, HZ, 70, HIGH, w, false);
        wood.block(56, 0, HZ, 70, 0.95, w, true);
        floor.flat(HX0 - t, 0.02, -HZ, HX0 - t, 0.02, HZ, HX1, 0.02, HZ, HX1, 0.02, -HZ);
        roof.block(HX0 - t, HIGH, -w, HX1 + t, HIGH + 0.4, w, false);
        for (int i = 0; i < 3; i++) {
            for (int s = -1; s <= 1; s += 2) {
                double x = HX0 + 4 + i * 8;
                stone.block(x - 0.4, 0, s > 0 ? HZ - 0.5 : -HZ, x + 0.4, HIGH, s > 0 ? HZ : -HZ + 0.5, true);
            }
        }
        // the range outside
        double[][] men = {{60, 19}, {63.5, 26}, {66, 36}};
        for (double[] m : men) dummies.add(new double[]{m[0], 0, m[1], Math.PI});
        stone.block(54.5, 0, w, 55, 1.3, 40, true);
        stone.block(71, 0, w, 71.5, 1.3, 40, true);
        stone.block(54.5, 0, 40, 71.5, 4, 40.6, true);
        sign(63, 3.2, HZ + 0.4, "Straw men: try your guns and ammo on them");

        for (int i = -1; i <= 1; i++) gates.add(new Gate(HX1, 0.02, i * 6, -Math.PI / 2));
        for (int i = 0; i < 16; i++) starts.add(new double[]{61.4 - i / 4 * 1.5, 0.02, new double[]{-0.75, 0.75, -2.25, 2.25}[i % 4], Math.PI / 2});
        chest = new double[]{64, 0.02, -HZ + 1.1, 0};
        // (what one runs into there: a little smaller than what one sees)
        wood.block(chest[0] - 0.60, 0, chest[2] - 0.33, chest[0] + 0.60, 0.60, chest[2] + 0.33, true);
        sign(64, 2.5, -HZ + 1.1, "What you sent home");
        shop = new double[]{58, 0.02, -HZ + 0.45, 0};
        hidden.block(shop[0] - 1.45, 0, -HZ, shop[0] + 1.45, 2.3, -HZ + 0.78, true);
        sign(shop[0], 3.15, shop[2] + 0.2, "Guns and ammo for your coins");
        sign(HX0 - t, 3, 0, "The yard: something for each move");
        // posts out in the yard
        double[][] at = {{40, 0}, {8, 22}, {-22, 20}, {8, -24}, {-14, -46}, {22, -44}, {-40, -2}};
        for (double[] l : at) stone.block(l[0] - 0.12, 0, l[1] - 0.12, l[0] + 0.12, 4.7, l[1] + 0.12, true);
    }

    private void sign(double x, double y, double z, String text) {
        signs.add(new Sign(x, y, z, text));
    }

    // ---- the yard: something for each move

    private void course() {
        // ahead: gaps to jump and to dash across
        double top = 2.7;
        stone.stairs(-2.5, 2.5, 9.8, 0, 15, 0.28, 0.18, 0);
        stone.block(-2.5, 0, 14, 2.5, top, 19, true);
        sign(0, 2.6, 10.2, "Stairs");
        double z = 19;
        double[] gaps = {3.5, 6, 8};
        String[] say = {"A gap of 3.5 m: sprint and jump", "A gap of 6 m: jump, then dash", "A gap of 8 m: sprint, jump, dash at the end"};
        for (int i = 0; i < gaps.length; i++) {
            sign(0, top + 2.2, z - 0.6, say[i]);
            z += gaps[i];
            stone.block(-2.5, 0, z, 2.5, top, z + 5, true);
            z += 5;
        }

        // to the left: ledges, the last of them too high
        double[] high = {0.4, 0.7, 1, 1.4, 1.8, 2.2, 2.6};
        for (int i = 0; i < high.length; i++) {
            double a = -13 + i * 4;
            stone.block(13, 0, a, 17, high[i], a + 3, true);
            sign(13, high[i] + 0.5, a + 1.5, i == 0 ? "0.4 m: walk up" : i == high.length - 1 ? "2.6 m: too high to climb"
                    : i == high.length - 2 ? "2.2 m: the highest you can climb" : high[i] + " m: jump at it");
        }

        // to the right: slopes up to a gallery, the last of them too steep; stairs at both its ends
        double[] slopes = {15, 25, 35, 45, 55};
        double rise = 3;
        stone.block(-34, 0, -14, -28, rise, 14, true);
        for (int i = 0; i < slopes.length; i++) {
            double a = -11 + i * 4.4, run = rise / StrictMath.tan(Math.toRadians(slopes[i]));
            stone.at(-28 + run, 0, a + 1.7, -Math.PI / 2);
            stone.ramp(-1.7, 1.7, 0, 0, run, rise, 0);
            stone.home();
            sign(-28 + run, 1.3, a + 1.7, (int) slopes[i] + " degrees" + (i == slopes.length - 1 ? ": too steep" : ""));
        }
        stone.at(-31, 0, 14 + 17 * 0.26, Math.PI);
        stone.stairs(-2, 2, 0, 0, 17, 0.26, rise / 17, 0);
        stone.at(-31, 0, -14 - 13 * 0.25, 0);
        stone.stairs(-2, 2, 0, 0, 13, 0.25, rise / 13, 0);
        stone.home();

        // behind: down a slope and under three beams
        stone.block(-4, 0, -16, 4, 4, -11, true);
        stone.at(0, 0, -11 + 4 / 0.7, Math.PI);
        stone.ramp(-1.5, 1.5, 0, 0, 4 / 0.7, 4, 0);
        stone.at(0, 0, -28, 0);
        stone.ramp(-4, 4, 0, 0, 12, 4, 0);
        stone.home();
        sign(0, 5.6, -16, "Sprint and crouch: slide down");
        stone.block(-4.4, 0, -44, -4, 3, -28, true);
        stone.block(4, 0, -44, 4.4, 3, -28, true);
        for (int i = 0; i < 3; i++) {
            double a = -31 - i * 4.5;
            wood.block(-4, 1.32, a - 0.25, 4, 2.6, a + 0.25, false);
        }
        sign(0, 3.2, -29, "Slide under the beams");

        // behind to the left: rubble
        for (int i = 0; i < 230; i++) {
            double x = 10 + 18 * chance(i, 1, 11), c = -36 + 16 * chance(i, 2, 11), s = 0.12 + 0.5 * chance(i, 3, 11) * chance(i, 4, 11);
            rubble.at(x, 0, c, chance(i, 5, 11) * 6.3, (chance(i, 6, 11) - 0.5) * 0.7, (chance(i, 7, 11) - 0.5) * 0.7);
            rubble.block(-s, -s * 0.7, -s * 0.8, s, s * (0.35 + 0.4 * chance(i, 8, 11)), s * 0.8, false);
        }
        rubble.home();
        sign(19, 1.8, -20, "Rubble");

        // behind to the right: mud
        mud.flat(-28, 0.03, -38, -28, 0.03, -22, -12, 0.03, -22, -12, 0.03, -38);
        sign(-20, 1.6, -21.5, "Mud: a third slower");

        house(16, 22);
        tower(-20, 28);
    }

    /** A house of two floors with a door, windows to climb through, and stairs inside. */
    private void house(double x, double z) {
        double w = 0.3, high = 3, wide = 11, deep = 9;
        for (int floor = 0; floor < 2; floor++) {
            double y = floor * (high + 0.3);
            // the front and the back: a door below, windows beside and above it
            for (int side = 0; side < 2; side++) {
                double a = side == 0 ? z : z + deep - w, b = a + w;
                boolean door = floor == 0;
                stone.block(x, y, a, x + 1.6, y + high, b, false);
                stone.block(x + 1.6, y, a, x + 3.2, y + 1, b, false);
                stone.block(x + 1.6, y + 2.4, a, x + 3.2, y + high, b, false);
                stone.block(x + 3.2, y, a, x + 4.8, y + high, b, false);
                if (!door) stone.block(x + 4.8, y, a, x + 6.2, y + 1, b, false);
                stone.block(x + 4.8, y + 2.4, a, x + 6.2, y + high, b, false);
                stone.block(x + 6.2, y, a, x + 7.8, y + high, b, false);
                stone.block(x + 7.8, y, a, x + 9.4, y + 1, b, false);
                stone.block(x + 7.8, y + 2.4, a, x + 9.4, y + high, b, false);
                stone.block(x + 9.4, y, a, x + wide, y + high, b, false);
            }
            stone.block(x, y, z + w, x + w, y + high, z + deep - w, false);
            stone.block(x + wide - w, y, z + w, x + wide, y + high, z + deep - w, false);
            // its ceiling, with a hole over the stairs
            double c = y + high;
            if (floor == 0) {
                wood.block(x, c, z, x + wide - 2.2, c + 0.3, z + deep, false);
                wood.block(x + wide - 2.2, c, z, x + wide, c + 0.3, z + 2.2, false);
                wood.block(x + wide - 2.2, c, z + 7.2, x + wide, c + 0.3, z + deep, false);
            } else {
                wood.block(x - 0.4, c, z - 0.4, x + wide + 0.4, c + 0.3, z + deep + 0.4, false);
            }
        }
        wood.stairs(x + wide - 1.8, x + wide - 0.4, z + 2.3, 0, 18, 0.27, 3.3 / 18, 0);
        sign(x + 5.5, 2.7, z - 0.3, "A house: door, windows, stairs");
    }

    /** Blocks to climb, one after another. */
    private void tower(double x, double z) {
        double y = 0;
        double[][] at = {{0, 0}, {3.4, 0.5}, {4.2, 4}, {0.8, 4.6}, {-2.4, 3.2}, {-2.6, -0.6}, {0.6, -0.4}};
        for (int i = 0; i < at.length; i++) {
            y += i == 0 ? 1.6 : 1.9;
            double a = x + at[i][0], b = z + at[i][1];
            if (i < 6) stone.block(a - 1.1, 0, b - 1.1, a + 1.1, y, b + 1.1, true);
            else stone.block(a - 1.4, y - 0.4, b - 1.4, a + 1.4, y, b + 1.4, false);
        }
        sign(x, 2.4, z - 1.2, "Climb to the top");
    }
}
