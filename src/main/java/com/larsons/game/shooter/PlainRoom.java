package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * A plain gray room to move about in: no monsters' lair, but every shape one will have. Round the start is a course with
 * something for each move - stairs, slopes, ledges to climb, gaps to dash across, beams to slide under, rubble, mud, a
 * house - and beyond it hills with ruins on them, as far as the largest room goes.
 *
 * <p>It is made, not read: out of its size and a number, the same to the last bit on every computer ({@link Maker}), so
 * it takes no files and nobody has to be sent it. The host and each player compare {@link Ground#sum}.
 */
public final class PlainRoom {

    /** Words that hang in the air: what one is looking at. */
    public record Sign(double x, double y, double z, String text) {}

    /** How wide the largest is, metres. */
    public static final int LARGEST = 500;
    /** The level part in the middle, half as wide; the hills have their full height from {@link #HILLS} on. */
    private static final double LEVEL = 46, HILLS = 84;
    /** How far apart the corners of the hills are. */
    private static final double CELL = 2.5;
    /** How high its outer walls stand above the ground. */
    private static final double WALL = 14;

    public final int size;
    public final int seed;
    public final List<Ground.Part> parts = new ArrayList<>();
    public final List<Sign> signs = new ArrayList<>();
    public final Ground ground;
    /** Where players come in, and where monsters do: x, y, z, and the way they face. */
    public final List<double[]> starts = new ArrayList<>(), lairs = new ArrayList<>();

    private final Maker stone = new Maker(), wood = new Maker(), rubble = new Maker();
    private final double half;

    private static java.lang.ref.SoftReference<PlainRoom> made = new java.lang.ref.SoftReference<>(null);

    /**
     * The room of this size and number: the one made last if it is that one, so that a host, their own game and its bots
     * share it. Making one takes a second or so on a slow computer: not for a thread that must not wait.
     */
    public static synchronized PlainRoom of(int size, int seed) {
        PlainRoom r = made.get();
        if (r == null || r.size != size || r.seed != seed) made = new java.lang.ref.SoftReference<>(r = new PlainRoom(size, seed));
        return r;
    }

    public PlainRoom(int size, int seed) {
        if (size < 100 || size > LARGEST) throw new IllegalArgumentException("a room of " + size + " m");
        this.size = size;
        this.seed = seed;
        half = size / 2.0;
        hills();
        course();
        ruins();
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, r = i % 2 == 0 ? 3 : 5;
            starts.add(new double[]{r * StrictMath.sin(a), 0, r * StrictMath.cos(a), a});
        }
        parts.add(stone.part("stone", Kind.STONE));
        parts.add(wood.part("wood", Kind.WOOD));
        parts.add(rubble.part("rubble", Kind.STONE));
        ground = new Ground(parts);
    }

    // ---- the lie of the land

    /** A number of its own for each of these three, 0 to 1. */
    private double chance(int a, int b, int c) {
        int h = seed * 0x27D4EB2F ^ a * 0x9E3779B1 ^ b * 0x85EBCA6B ^ c * 0xC2B2AE35;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 1) / 2147483648.0;
    }

    /** Hills {@code wide} metres apart: smooth, 0 to 1. */
    private double noise(double x, double z, double wide, int which) {
        double u = x / wide + 1000, v = z / wide + 1000;
        int i = (int) u, k = (int) v;
        u -= i;
        v -= k;
        u = u * u * u * (u * (u * 6 - 15) + 10);
        v = v * v * v * (v * (v * 6 - 15) + 10);
        double a = chance(i, k, which), b = chance(i + 1, k, which), c = chance(i, k + 1, which), d = chance(i + 1, k + 1, which);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    /** How high the ground is at (x, z). */
    double height(double x, double z) {
        double r = Math.max(Math.abs(x), Math.abs(z)), on = Math.max(0, Math.min(1, (r - LEVEL) / (HILLS - LEVEL)));
        on = on * on * (3 - 2 * on);
        if (on == 0) return 0;
        double h = 17 * noise(x, z, 78, 1) + 6 * noise(x, z, 33, 2) + 1.4 * noise(x, z, 12, 3) - 9;
        // (terraces here and there: steep faces between level ground)
        double t = noise(x, z, 60, 4);
        if (t > 0.55) {
            double k = Math.min(1, (t - 0.55) / 0.12), s = h / 3.2, f = Math.floor(s), w = s - f;
            w = Math.max(0, Math.min(1, (w - 0.5) / 0.34 + 0.5));
            h += ((f + w * w * (3 - 2 * w)) * 3.2 - h) * k;
        }
        return h * on;
    }

    /** Whether it is muddy there: in the hollows. */
    private boolean muddy(double x, double z) {
        return Math.max(Math.abs(x), Math.abs(z)) > LEVEL + 8 && noise(x, z, 26, 5) > 0.62 && height(x, z) < 1.5;
    }

    private void hills() {
        Maker earth = new Maker(), mud = new Maker();
        int n = (int) Math.round(size / CELL);
        int[] inEarth = new int[(n + 1) * (n + 1)], inMud = new int[(n + 1) * (n + 1)];
        java.util.Arrays.fill(inEarth, -1);
        java.util.Arrays.fill(inMud, -1);
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double x = -half + i * CELL, z = -half + k * CELL;
                boolean wet = muddy(x + CELL / 2, z + CELL / 2);
                Maker m = wet ? mud : earth;
                int[] in = wet ? inMud : inEarth;
                int a = land(m, in, n, i, k), b = land(m, in, n, i, k + 1), c = land(m, in, n, i + 1, k + 1), d = land(m, in, n, i + 1, k);
                // (cut the way that bends less, so that ridges are not notched)
                double h0 = height(x, z), h1 = height(x, z + CELL), h2 = height(x + CELL, z + CELL), h3 = height(x + CELL, z);
                if (Math.abs(h0 - h2) <= Math.abs(h1 - h3)) {
                    m.triangle(a, b, c);
                    m.triangle(a, c, d);
                } else {
                    m.triangle(a, b, d);
                    m.triangle(b, c, d);
                }
            }
        }
        parts.add(earth.part("hills", Kind.EARTH));
        if (!mud.empty()) parts.add(mud.part("mud", Kind.MUD));
        // the outer walls
        double low = -14, high = WALL;
        for (double s = -half; s < half; s += 10) {
            double e = s + 10, top = high + Math.max(height(s + 5, half), height(s + 5, -half));
            stone.flat(e, low, half - 0.5, s, low, half - 0.5, s, top, half - 0.5, e, top, half - 0.5);
            stone.flat(s, low, -half + 0.5, e, low, -half + 0.5, e, top, -half + 0.5, s, top, -half + 0.5);
            top = high + Math.max(height(half, s + 5), height(-half, s + 5));
            stone.flat(half - 0.5, low, s, half - 0.5, low, e, half - 0.5, top, e, half - 0.5, top, s);
            stone.flat(-half + 0.5, low, e, -half + 0.5, low, s, -half + 0.5, top, s, -half + 0.5, top, e);
        }
    }

    private int land(Maker m, int[] in, int n, int i, int k) {
        int at = k * (n + 1) + i;
        if (in[at] >= 0) return in[at];
        double x = -half + i * CELL, z = -half + k * CELL;
        double nx = height(x - 1, z) - height(x + 1, z), nz = height(x, z - 1) - height(x, z + 1), l = Math.sqrt(nx * nx + 4 + nz * nz);
        return in[at] = m.corner(x, height(x, z), z, nx / l, 2 / l, nz / l);
    }

    // ---- the course round the start

    private void sign(double x, double y, double z, String text) {
        signs.add(new Sign(x, y, z, text));
    }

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

        // to the right: ledges, the last of them too high
        double[] high = {0.4, 0.7, 1, 1.4, 1.8, 2.2, 2.6};
        for (int i = 0; i < high.length; i++) {
            double a = -13 + i * 4;
            stone.block(13, 0, a, 17, high[i], a + 3, true);
            sign(13, high[i] + 0.5, a + 1.5, i == 0 ? "0.4 m: walk up" : i == high.length - 1 ? "2.6 m: too high to climb"
                    : i == high.length - 2 ? "2.2 m: the highest you can climb" : high[i] + " m: jump at it");
        }

        // to the left: slopes up to a gallery, the last of them too steep; stairs at both its ends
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

        // behind to the right: rubble
        for (int i = 0; i < 230; i++) {
            double x = 10 + 18 * chance(i, 1, 11), c = -36 + 16 * chance(i, 2, 11), s = 0.12 + 0.5 * chance(i, 3, 11) * chance(i, 4, 11);
            rubble.at(x, 0, c, chance(i, 5, 11) * 6.3, (chance(i, 6, 11) - 0.5) * 0.7, (chance(i, 7, 11) - 0.5) * 0.7);
            rubble.block(-s, -s * 0.7, -s * 0.8, s, s * (0.35 + 0.4 * chance(i, 8, 11)), s * 0.8, false);
        }
        rubble.home();
        sign(19, 1.8, -20, "Rubble");

        // behind to the left: mud
        Maker mud = new Maker();
        mud.flat(-28, 0.03, -38, -28, 0.03, -22, -12, 0.03, -22, -12, 0.03, -38);
        parts.add(mud.part("pool", Kind.MUD));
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

    // ---- what stands on the hills

    private void ruins() {
        int across = (int) (size / 26);
        for (int k = 0; k < across; k++) {
            for (int i = 0; i < across; i++) {
                double cell = size / (double) across;
                double x = -half + cell * (i + 0.25 + 0.5 * chance(i, k, 21)), z = -half + cell * (k + 0.25 + 0.5 * chance(i, k, 22));
                double r = Math.max(Math.abs(x), Math.abs(z));
                if (r < LEVEL + 14 || r > half - 12) continue;
                double y = height(x, z), turn = chance(i, k, 23) * 2 * Math.PI;
                int kind = (int) (chance(i, k, 24) * 8);
                switch (kind) {
                    case 0, 1 -> walls(x, y, z, turn, i, k);
                    case 2 -> platform(x, y, z, turn, i, k);
                    case 3 -> heap(x, y, z, i, k);
                    case 4 -> pillars(x, y, z, turn, i, k);
                    case 5 -> slabs(x, y, z, turn, i, k);
                    default -> lairs.add(new double[]{x, y, z, turn});
                }
            }
        }
        if (lairs.isEmpty()) lairs.add(new double[]{LEVEL, height(LEVEL, LEVEL), LEVEL, 0});
    }

    /** What is left of a building: four corners of wall, some lower than others. */
    private void walls(double x, double y, double z, double turn, int i, int k) {
        double w = 4 + 3 * chance(i, k, 31), d = 4 + 4 * chance(i, k, 32);
        stone.at(x, y, z, turn);
        for (int s = 0; s < 4; s++) {
            double h = 0.8 + 3.4 * chance(i * 4 + s, k, 33), len = (s % 2 == 0 ? w : d) * (0.5 + 0.35 * chance(i * 4 + s, k, 34));
            double sx = s == 0 || s == 3 ? -1 : 1, sz = s < 2 ? -1 : 1;
            if (s % 2 == 0) stone.block(Math.min(sx * w, sx * w - sx * len), -3, sz * d - 0.25, Math.max(sx * w, sx * w - sx * len), h, sz * d + 0.25, true);
            else stone.block(sx * w - 0.25, -3, Math.min(sz * d, sz * d - sz * len), sx * w + 0.25, h, Math.max(sz * d, sz * d - sz * len), true);
        }
        stone.home();
    }

    /** A terrace with stairs on one side. */
    private void platform(double x, double y, double z, double turn, int i, int k) {
        double w = 3 + 3 * chance(i, k, 41), h = 1.6 + 2.2 * chance(i, k, 42);
        int steps = (int) Math.round(h / 0.19) + 6;
        stone.at(x, y, z, turn);
        stone.block(-w, -4, -w, w, h, w, true);
        stone.stairs(-1.2, 1.2, -w - steps * 0.29, h - steps * 0.19, steps, 0.29, 0.19, -4);
        stone.home();
    }

    /** A heap of stones. */
    private void heap(double x, double y, double z, int i, int k) {
        int n = 14 + (int) (12 * chance(i, k, 51));
        for (int s = 0; s < n; s++) {
            double a = chance(i * 40 + s, k, 52) * 2 * Math.PI, r = 4.5 * Math.sqrt(chance(i * 40 + s, k, 53)), big = (1 - r / 7) * (0.4 + 0.8 * chance(i * 40 + s, k, 54));
            double sx = x + r * StrictMath.sin(a), sz = z + r * StrictMath.cos(a);
            rubble.at(sx, height(sx, sz) + big * 0.1, sz, a * 3, (chance(i * 40 + s, k, 55) - 0.5) * 0.6, (chance(i * 40 + s, k, 56) - 0.5) * 0.6);
            rubble.block(-big, -big, -big * 0.8, big, big * 0.7, big * 0.8, false);
        }
        rubble.home();
    }

    /** A ring of pillars, some of them broken. */
    private void pillars(double x, double y, double z, double turn, int i, int k) {
        for (int s = 0; s < 7; s++) {
            double a = turn + s * 2 * Math.PI / 7, px = x + 5.5 * StrictMath.sin(a), pz = z + 5.5 * StrictMath.cos(a), h = 1 + 4.5 * chance(i * 7 + s, k, 61);
            stone.at(px, height(px, pz), pz, a);
            stone.block(-0.45, -2, -0.45, 0.45, h, 0.45, true);
        }
        stone.home();
    }

    /** Fallen slabs, leaning on each other. */
    private void slabs(double x, double y, double z, double turn, int i, int k) {
        for (int s = 0; s < 4; s++) {
            stone.at(x + (s - 1.5) * 3.1 * StrictMath.sin(turn), y + 0.4 + 0.5 * chance(i * 4 + s, k, 71), z + (s - 1.5) * 3.1 * StrictMath.cos(turn),
                    turn + (chance(i * 4 + s, k, 72) - 0.5) * 0.7, (chance(i * 4 + s, k, 73) - 0.5) * 0.9, 0);
            stone.block(-2.2, -0.35, -2.4, 2.2, 0.35, 2.4, false);
        }
        stone.home();
    }
}
