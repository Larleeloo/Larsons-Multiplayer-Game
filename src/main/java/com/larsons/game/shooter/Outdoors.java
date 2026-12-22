package com.larsons.game.shooter;

import java.util.Arrays;

/**
 * The rooms under the sky: a field a hundred metres across, a stadium, or five of them. Hills within a high wall, and on
 * them graves, vaults, dead trees and what is left of buildings, nearer together in the small ones.
 */
final class Outdoors extends Layout {

    /** How far apart the corners of the hills are, and how high the outer walls stand above the ground. */
    private static final double CELL = 2.5, WALL = 8.5;
    /** Round a door the ground is level for so far, and as it is again from so far on. */
    private static final double LEVEL = 4.5, RISES = 13;

    private final double half, steep;
    private final Site.Size size;
    /** The way in, which is no way out. */
    private Gate in;

    Outdoors(Site site) {
        super(site);
        size = site.size();
        half = size.across / 2.0;
        steep = size == Site.Size.FIELD ? 0.42 : size == Site.Size.STADIUM ? 0.75 : 1;
        gates();
        land();
        things();
        done();
    }

    private void gates() {
        int each = size == Site.Size.FIELD ? 2 : size == Site.Size.STADIUM ? 5 : 10;
        double e = half - 0.5;
        for (int side = 0; side < 4; side++) {
            for (int i = 0; i < each; i++) {
                double o = 2 * half * ((i + 0.5 + (chance(side, i, 2) - 0.5) * 0.5) / each - 0.5);
                o = Math.max(-half + 9, Math.min(half - 9, o));
                double x = side == 0 || side == 2 ? o : side == 1 ? e : -e, z = side == 0 ? -e : side == 2 ? e : o;
                gates.add(new Gate(x, lie(x, z), z, new double[]{0, -Math.PI / 2, Math.PI, Math.PI / 2}[side]));
            }
        }
        in = gates.get((int) (chance(0, 0, 4) * gates.size()));
        // (the ground is level before it, so it counts among them until the hills are done)
        starts(in, 1.8, 1.3);
    }

    // ---- the lie of the land

    /** How high the ground would be at (x, z) if there were no doors. */
    private double lie(double x, double z) {
        double h = (15 * noise(x, z, 70, 1) + 6 * noise(x, z, 31, 2) + 1.3 * noise(x, z, 12, 3) - 9) * steep;
        // (terraces here and there: steep faces between level ground)
        double t = noise(x, z, 60, 4);
        if (t > 0.55) {
            double k = Math.min(1, (t - 0.55) / 0.12), s = h / 3.2, f = Math.floor(s), w = s - f;
            w = Math.max(0, Math.min(1, (w - 0.5) / 0.34 + 0.5));
            h += ((f + w * w * (3 - 2 * w)) * 3.2 - h) * k;
        }
        return h;
    }

    @Override
    double height(double x, double z) {
        double h = lie(x, z);
        // (only at the edge are there doors)
        if (Math.max(Math.abs(x), Math.abs(z)) < half - RISES - 4) return h;
        double level = 0, much = 0, most = 0;
        for (Gate g : gates) {
            double mx = g.x() + 2.5 * StrictMath.sin(g.yaw()), mz = g.z() + 2.5 * StrictMath.cos(g.yaw());
            double d = Math.sqrt((x - mx) * (x - mx) + (z - mz) * (z - mz)), k = Math.max(0, Math.min(1, (RISES - d) / (RISES - LEVEL)));
            k = k * k * (3 - 2 * k);
            level += g.y() * k;
            much += k;
            most = Math.max(most, k);
        }
        return much == 0 ? h : h + (level / much - h) * most;
    }

    private boolean muddy(double x, double z) {
        return noise(x, z, 24, 5) > (site.foul() ? 0.44 : 0.72) && lie(x, z) < (site.foul() ? 3.5 : 1) * steep;
    }

    private void land() {
        int n = (int) Math.round(size.across / CELL);
        double[] high = new double[(n + 1) * (n + 1)];
        for (int k = 0; k <= n; k++) for (int i = 0; i <= n; i++) high[k * (n + 1) + i] = height(-half + i * CELL, -half + k * CELL);
        int[] inHills = new int[(n + 1) * (n + 1)], inMud = new int[(n + 1) * (n + 1)];
        Arrays.fill(inHills, -1);
        Arrays.fill(inMud, -1);
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                boolean wet = muddy(-half + (i + 0.5) * CELL, -half + (k + 0.5) * CELL);
                Maker m = wet ? mud : hills;
                int[] in = wet ? inMud : inHills;
                int a = land(m, in, high, n, i, k), b = land(m, in, high, n, i, k + 1), c = land(m, in, high, n, i + 1, k + 1), d = land(m, in, high, n, i + 1, k);
                double h0 = high[k * (n + 1) + i], h1 = high[(k + 1) * (n + 1) + i], h2 = high[(k + 1) * (n + 1) + i + 1], h3 = high[k * (n + 1) + i + 1];
                // (cut the way that bends less, so that ridges are not notched)
                if (Math.abs(h0 - h2) <= Math.abs(h1 - h3)) {
                    m.triangle(a, b, c);
                    m.triangle(a, c, d);
                } else {
                    m.triangle(a, b, d);
                    m.triangle(b, c, d);
                }
            }
        }
        // the outer walls
        double low = -20, e = half - 0.5, top = WALL + 9 * steep;
        for (double s = -half; s < half; s += 10) {
            double t = s + 10, h = Math.min(top, WALL + Math.max(height(s, half - 1), height(t, half - 1)));
            stone.flat(t, low, e, s, low, e, s, h, e, t, h, e);
            h = Math.min(top, WALL + Math.max(height(s, 1 - half), height(t, 1 - half)));
            stone.flat(s, low, -e, t, low, -e, t, h, -e, s, h, -e);
            h = Math.min(top, WALL + Math.max(height(half - 1, s), height(half - 1, t)));
            stone.flat(e, low, s, e, low, t, e, h, t, e, h, s);
            h = Math.min(top, WALL + Math.max(height(1 - half, s), height(1 - half, t)));
            stone.flat(-e, low, t, -e, low, s, -e, h, s, -e, h, t);
        }
    }

    private int land(Maker m, int[] in, double[] high, int n, int i, int k) {
        int at = k * (n + 1) + i;
        if (in[at] >= 0) return in[at];
        int l = Math.max(0, i - 1), r = Math.min(n, i + 1), u = Math.max(0, k - 1), d = Math.min(n, k + 1);
        double nx = (high[k * (n + 1) + l] - high[k * (n + 1) + r]) / ((r - l) * CELL), nz = (high[u * (n + 1) + i] - high[d * (n + 1) + i]) / ((d - u) * CELL);
        double len = Math.sqrt(nx * nx + 1 + nz * nz);
        return in[at] = m.corner(-half + i * CELL, high[at], -half + k * CELL, nx / len, 1 / len, nz / len);
    }

    // ---- what stands on it

    private void things() {
        double apart = size == Site.Size.FIELD ? 12.5 : size == Site.Size.STADIUM ? 17 : 24;
        int across = (int) Math.round(size.across / apart);
        double cell = size.across / (double) across;
        for (int k = 0; k < across; k++) {
            for (int i = 0; i < across; i++) {
                double x = -half + cell * (i + 0.28 + 0.44 * chance(i, k, 21)), z = -half + cell * (k + 0.28 + 0.44 * chance(i, k, 22));
                double y = height(x, z), turn = Math.floor(chance(i, k, 23) * 8) * Math.PI / 4 + (chance(i, k, 25) - 0.5) * 0.3, free = clear(x, z);
                double r = Math.max(Math.abs(x), Math.abs(z));
                if (r > half - 5) continue;
                // (nothing large by the wall: nobody is to be shut in behind it)
                if (r > half - 10) free = Math.min(free, 3);
                if (chance(i, k, 26) < (size == Site.Size.FIELD ? 0.3 : 0.24)) lantern(x + 3.4, z + 2.6, i, k);
                switch ((int) (chance(i, k, 24) * 16)) {
                    case 0, 1, 2, 3 -> graves(x, z, turn, i, k);
                    case 4, 5 -> {
                        if (free > 5.5) vault(x, y, z, turn, i, k);
                    }
                    case 6, 7 -> {
                        if (free > 7) walls(x, y, z, turn, i, k);
                    }
                    case 8 -> {
                        if (free > 7) pillars(x, z, turn, i, k);
                    }
                    case 9 -> {
                        if (free > 9) platform(x, y, z, turn, i, k);
                    }
                    case 10 -> {
                        if (free > 5) heap(x, z, i, k);
                    }
                    case 11 -> {
                        if (free > 6) slabs(x, y, z, turn, i, k);
                    }
                    case 12, 13 -> trees(x, z, i, k);
                    case 14 -> {
                        if (free > 2.5) sarcophagus(x, y, z, turn);
                        if (clear(x + 3, z + 1) > 2.5) sarcophagus(x + 3, height(x + 3, z + 1), z + 1, turn);
                    }
                    default -> {}
                }
            }
        }
        gates.remove(in);
    }

    private void lantern(double x, double z, int i, int k) {
        if (clear(x, z) < 1 || Math.max(Math.abs(x), Math.abs(z)) > half - 3) return;
        double y = height(x, z);
        stone.block(x - 0.11, y - 1, z - 0.11, x + 0.11, y + 2.7, z + 0.11, true);
        lamps.add(new Lamp(x, y + 3, z, 1.3, chance(i, k, 27) < 0.7 ? 0 : 1));
    }

    /** A plot of graves: rows of stones, some of them leaning. */
    private void graves(double x, double z, double turn, int i, int k) {
        int rows = 2 + (int) (2 * chance(i, k, 31)), each = 3 + (int) (2 * chance(i, k, 32));
        double c = StrictMath.cos(turn), s = StrictMath.sin(turn);
        for (int r = 0; r < rows; r++) {
            for (int e = 0; e < each; e++) {
                int n = i * 97 + r * 11 + e;
                if (chance(n, k, 33) < 0.18) continue;
                double u = (e - (each - 1) / 2.0) * 1.9, v = (r - (rows - 1) / 2.0) * 2.7, px = x + u * c + v * s, pz = z - u * s + v * c;
                if (clear(px, pz) < 0.7) continue;
                double h = 0.75 + 0.55 * chance(n, k, 34), w = 0.3 + 0.12 * chance(n, k, 35);
                stone.at(px, height(px, pz), pz, turn + (chance(n, k, 36) - 0.5) * 0.2, (chance(n, k, 37) - 0.5) * 0.24, (chance(n, k, 38) - 0.5) * 0.16);
                stone.block(-w, -0.4, -0.09, w, h, 0.09, true);
            }
        }
        stone.home();
    }

    /** A small house for the dead, with a way in and a way out, and a crate to get on its roof by. */
    private void vault(double x, double y, double z, double turn, int i, int k) {
        double w = 2.3 + 0.7 * chance(i, k, 41), d = 2.8 + 0.9 * chance(i, k, 42), t = 0.35, h = 2.9, door = 0.85, base = 0.16;
        // (as high as the highest ground it stands on)
        for (int s = 0; s < 4; s++) {
            double u = (s % 2 == 0 ? -1 : 1) * w, v = (s < 2 ? -1 : 1) * d;
            y = Math.max(y, height(x + u * StrictMath.cos(turn) + v * StrictMath.sin(turn), z - u * StrictMath.sin(turn) + v * StrictMath.cos(turn)) - 0.12);
        }
        stone.at(x, y, z, turn);
        stone.block(-w - 0.3, -4, -d - 0.3, w + 0.3, base, d + 0.3, true);
        stone.block(-w, base, -d, -w + t, h, d, true);
        stone.block(w - t, base, -d, w, h, d, true);
        for (int s = -1; s <= 1; s += 2) {
            double a = s < 0 ? -d : d - t, b = a + t;
            stone.block(-w + t, base, a, -door, h, b, true);
            stone.block(door, base, a, w - t, h, b, true);
            stone.block(-door, 2.4, a, door, h, b, false);
            // a step up to it
            double e = s < 0 ? -d - 0.3 - 0.45 : d + 0.3;
            stone.block(-1.1, -4, e, 1.1, base - 0.32 * 0.5, e + 0.45, true);
            stone.block(-1.1, -4, s < 0 ? e - 0.4 : e + 0.45, 1.1, base - 0.32, s < 0 ? e : e + 0.85, true);
        }
        stone.block(-w - 0.25, h, -d - 0.25, w + 0.25, h + 0.3, d + 0.25, false);
        stone.home();
        double u = w + 0.85, cx = x + u * StrictMath.cos(turn), cz = z - u * StrictMath.sin(turn);
        crate(cx, Math.max(height(cx, cz), y - 0.6), cz, turn, 1.15);
        if (chance(i, k, 43) < 0.6) lamps.add(new Lamp(x, y + 2.3, z, 0.7, chance(i, k, 44)));
    }

    /** What is left of a building: four corners of wall, some lower than others. */
    private void walls(double x, double y, double z, double turn, int i, int k) {
        double w = 3.6 + 2.6 * chance(i, k, 51), d = 3.6 + 3 * chance(i, k, 52);
        stone.at(x, y, z, turn);
        for (int s = 0; s < 4; s++) {
            double h = 0.9 + 3.2 * chance(i * 4 + s, k, 53), len = (s % 2 == 0 ? w : d) * (0.5 + 0.35 * chance(i * 4 + s, k, 54));
            double sx = s == 0 || s == 3 ? -1 : 1, sz = s < 2 ? -1 : 1;
            if (s % 2 == 0) stone.block(Math.min(sx * w, sx * w - sx * len), -3, sz * d - 0.25, Math.max(sx * w, sx * w - sx * len), h, sz * d + 0.25, true);
            else stone.block(sx * w - 0.25, -3, Math.min(sz * d, sz * d - sz * len), sx * w + 0.25, h, Math.max(sz * d, sz * d - sz * len), true);
        }
        stone.home();
    }

    /** A ring of pillars, some of them broken. */
    private void pillars(double x, double z, double turn, int i, int k) {
        for (int s = 0; s < 7; s++) {
            double a = turn + s * 2 * Math.PI / 7, px = x + 5 * StrictMath.sin(a), pz = z + 5 * StrictMath.cos(a), h = 1 + 4.5 * chance(i * 7 + s, k, 61);
            stone.at(px, height(px, pz), pz, a);
            stone.block(-0.45, -2, -0.45, 0.45, h, 0.45, true);
        }
        stone.home();
    }

    /** A terrace with stairs on one side. */
    private void platform(double x, double y, double z, double turn, int i, int k) {
        double w = 2.8 + 2 * chance(i, k, 71), h = 1.5 + 1.6 * chance(i, k, 72);
        int steps = (int) Math.round(h / 0.19) + 6;
        stone.at(x, y, z, turn);
        stone.block(-w, -4, -w, w, h, w, true);
        stone.stairs(-1.2, 1.2, -w - steps * 0.29, h - steps * 0.19, steps, 0.29, 0.19, -4);
        stone.home();
    }

    /** A heap of stones. */
    private void heap(double x, double z, int i, int k) {
        int n = 12 + (int) (10 * chance(i, k, 81));
        for (int s = 0; s < n; s++) {
            double a = chance(i * 40 + s, k, 82) * 2 * Math.PI, r = 3.8 * Math.sqrt(chance(i * 40 + s, k, 83)), big = (1 - r / 6) * (0.4 + 0.7 * chance(i * 40 + s, k, 84));
            double sx = x + r * StrictMath.sin(a), sz = z + r * StrictMath.cos(a);
            rubble.at(sx, height(sx, sz) + big * 0.1, sz, a * 3, (chance(i * 40 + s, k, 85) - 0.5) * 0.6, (chance(i * 40 + s, k, 86) - 0.5) * 0.6);
            rubble.block(-big, -big, -big * 0.8, big, big * 0.7, big * 0.8, false);
        }
        rubble.home();
    }

    /** Fallen slabs, leaning on each other. */
    private void slabs(double x, double y, double z, double turn, int i, int k) {
        for (int s = 0; s < 3; s++) {
            stone.at(x + (s - 1) * 3.1 * StrictMath.sin(turn), y + 0.4 + 0.5 * chance(i * 4 + s, k, 91), z + (s - 1) * 3.1 * StrictMath.cos(turn),
                    turn + (chance(i * 4 + s, k, 92) - 0.5) * 0.7, (chance(i * 4 + s, k, 93) - 0.5) * 0.9, 0);
            stone.block(-2, -0.35, -2.2, 2, 0.35, 2.2, false);
        }
        stone.home();
    }

    /** A few dead trees. */
    private void trees(double x, double z, int i, int k) {
        int n = 2 + (int) (3 * chance(i, k, 101));
        for (int s = 0; s < n; s++) {
            int m = i * 5 + s;
            double a = chance(m, k, 102) * 6.283, r = s * 1.9, px = x + r * StrictMath.sin(a), pz = z + r * StrictMath.cos(a);
            if (clear(px, pz) < 1 || Math.max(Math.abs(px), Math.abs(pz)) > half - 3) continue;
            double y = height(px, pz), h = 4.5 + 3 * chance(m, k, 103), w = 0.16 + 0.1 * chance(m, k, 104);
            wood.at(px, y, pz, a, 0.05 * (chance(m, k, 105) - 0.5), 0.05 * (chance(m, k, 106) - 0.5));
            wood.block(-w, -0.5, -w, w, h, w, true);
            for (int b = 0; b < 4; b++) {
                double up = h * (0.5 + 0.13 * b), turn = a + b * 2.2 + chance(m, k, 107), l = 1.2 + chance(m * 4 + b, k, 108) * 1.3;
                wood.at(px, y + up, pz, turn, -0.7, 0);
                wood.block(-0.06, -0.06, 0, 0.06, 0.06, l, false);
            }
        }
        wood.home();
    }
}
