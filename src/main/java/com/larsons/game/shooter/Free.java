package com.larsons.game.shooter;

import java.util.Arrays;

/**
 * Which parts of a room's floor are free: squares of {@link #SQUARE} metres, each of them outside, built on, kept free (one has to get by there), or
 * free. Whoever furnishes a room asks here whether something fits, and whether one still gets round it afterwards.
 */
final class Free {

    static final double SQUARE = 0.3;
    /** What a square is. */
    private static final byte OUT = 0, OPEN = 1, KEPT = 2, BUILT = 3;

    private final double x0, z0;
    private final int wide, deep;
    private final byte[] is;
    /** Which of them lie under water: only what is put into it ({@link Layout.Copy#y} below 0) goes there, and nothing else. */
    private final boolean[] wet;

    Free(double x0, double z0, double x1, double z1) {
        this.x0 = x0;
        this.z0 = z0;
        wide = (int) Math.ceil((x1 - x0) / SQUARE);
        deep = (int) Math.ceil((z1 - z0) / SQUARE);
        is = new byte[wide * deep];
        wet = new boolean[wide * deep];
    }

    private int i(double x) {
        return Math.max(0, Math.min(wide - 1, (int) Math.floor((x - x0) / SQUARE)));
    }

    private int k(double z) {
        return Math.max(0, Math.min(deep - 1, (int) Math.floor((z - z0) / SQUARE)));
    }

    /** There is floor from here to there. */
    void open(double xa, double za, double xb, double zb) {
        for (int k = k(za + 0.01); k <= k(zb - 0.01); k++) for (int i = i(xa + 0.01); i <= i(xb - 0.01); i++) if (is[k * wide + i] == OUT) is[k * wide + i] = OPEN;
    }

    /** From here to there it is under water, or not any more. */
    void flood(double xa, double za, double xb, double zb, boolean under) {
        for (int k = k(za + 0.01); k <= k(zb - 0.01); k++) for (int i = i(xa + 0.01); i <= i(xb - 0.01); i++) wet[k * wide + i] = under;
    }

    /** Whether there is dry floor all round (x, z), {@code r} metres far, free or not. */
    boolean dry(double x, double z, double r) {
        for (int k = k(z - r); k <= k(z + r); k++) for (int i = i(x - r); i <= i(x + r); i++) if (wet[k * wide + i]) return false;
        return true;
    }

    /** Whether there is water all round it. */
    boolean wet(double x, double z, double r) {
        for (int k = k(z - r); k <= k(z + r); k++) for (int i = i(x - r); i <= i(x + r); i++) if (!wet[k * wide + i]) return false;
        return true;
    }

    /** Nothing is to be put within {@code r} metres of the way from here to there. */
    void keep(double xa, double za, double xb, double zb, double r) {
        double dx = xb - xa, dz = zb - za, l = dx * dx + dz * dz;
        for (int k = k(Math.min(za, zb) - r); k <= k(Math.max(za, zb) + r); k++) {
            for (int i = i(Math.min(xa, xb) - r); i <= i(Math.max(xa, xb) + r); i++) {
                double x = x0 + (i + 0.5) * SQUARE - xa, z = z0 + (k + 0.5) * SQUARE - za, t = l == 0 ? 0 : Math.max(0, Math.min(1, (x * dx + z * dz) / l));
                if ((x - t * dx) * (x - t * dx) + (z - t * dz) * (z - t * dz) < r * r && is[k * wide + i] == OPEN) is[k * wide + i] = KEPT;
            }
        }
    }

    /** That copy stands there now. */
    void put(Layout.Copy c) {
        each(c, 0, n -> {
            is[n] = BUILT;
            return true;
        });
    }

    /** Whether it could: on free floor, all of it, and that dry or not as it is meant to be. */
    boolean fits(Layout.Copy c, double room) {
        return each(c, room, n -> is[n] == OPEN && wet[n] == c.y() < 0);
    }

    /** ... and one still gets from everywhere round it to everywhere else round it, without going far. */
    boolean spares(Layout.Copy c) {
        int[] box = {wide, deep, -1, -1};
        each(c, 0, n -> {
            box[0] = Math.min(box[0], n % wide);
            box[1] = Math.min(box[1], n / wide);
            box[2] = Math.max(box[2], n % wide);
            box[3] = Math.max(box[3], n / wide);
            return true;
        });
        if (box[2] < 0) return true;
        int round = 6, a = Math.max(0, box[0] - round), b = Math.max(0, box[1] - round), w = Math.min(wide - 1, box[2] + round) - a + 1, d = Math.min(deep - 1, box[3] + round) - b + 1;
        boolean[] now = new boolean[w * d], then = new boolean[w * d];
        for (int k = 0; k < d; k++) for (int i = 0; i < w; i++) now[k * w + i] = (is[(b + k) * wide + a + i] & 3) == OPEN || is[(b + k) * wide + a + i] == KEPT;
        System.arraycopy(now, 0, then, 0, now.length);
        each(c, 0, n -> {
            then[(n / wide - b) * w + n % wide - a] = false;
            return true;
        });
        int[] before = lanes(now, w, d), after = lanes(then, w, d);
        // whoever got from one square to another before still does, unless one of the two is gone
        int[] became = new int[now.length + 1];
        Arrays.fill(became, -1);
        for (int n = 0; n < now.length; n++) {
            if (before[n] < 0 || after[n] < 0) continue;
            if (became[before[n]] < 0) became[before[n]] = after[n];
            else if (became[before[n]] != after[n]) return false;
        }
        return true;
    }

    /** Which squares hang together for somebody a square wide on either side: a number for each such lane, -1: too narrow to be in. */
    private static int[] lanes(boolean[] free, int w, int d) {
        int[] lane = new int[w * d];
        Arrays.fill(lane, -1);
        boolean[] wideEnough = new boolean[w * d];
        for (int k = 0; k < d; k++) {
            for (int i = 0; i < w; i++) {
                boolean all = true;
                for (int b = Math.max(0, k - 1); b <= Math.min(d - 1, k + 1) && all; b++) for (int a = Math.max(0, i - 1); a <= Math.min(w - 1, i + 1); a++) all &= free[b * w + a];
                wideEnough[k * w + i] = all;
            }
        }
        int[] stack = new int[w * d];
        int count = 0;
        for (int s = 0; s < w * d; s++) {
            if (!wideEnough[s] || lane[s] >= 0) continue;
            int top = 0;
            stack[top++] = s;
            lane[s] = count;
            while (top > 0) {
                int n = stack[--top], i = n % w, k = n / w;
                for (int e = 0; e < 4; e++) {
                    int u = i + Plan.DX[e], v = k + Plan.DZ[e];
                    if (u < 0 || v < 0 || u >= w || v >= d || !wideEnough[v * w + u] || lane[v * w + u] >= 0) continue;
                    lane[v * w + u] = count;
                    stack[top++] = v * w + u;
                }
            }
            count++;
        }
        return lane;
    }

    /** Whether nobody has any use for the floor round (x, z), {@code r} metres far: nothing stands there, and nobody is to pass. */
    boolean open(double x, double z, double r) {
        for (int k = k(z - r); k <= k(z + r); k++) for (int i = i(x - r); i <= i(x + r); i++) if (is[k * wide + i] != OPEN) return false;
        return true;
    }

    /** Whether there is free floor all round (x, z), {@code r} metres far. */
    boolean free(double x, double z, double r) {
        if (x - r < x0 || z - r < z0 || x + r > x0 + wide * SQUARE || z + r > z0 + deep * SQUARE) return false;
        for (int k = k(z - r); k <= k(z + r); k++) {
            for (int i = i(x - r); i <= i(x + r); i++) {
                double dx = Math.max(0, Math.abs(x0 + (i + 0.5) * SQUARE - x) - SQUARE / 2), dz = Math.max(0, Math.abs(z0 + (k + 0.5) * SQUARE - z) - SQUARE / 2);
                if (dx * dx + dz * dz < r * r && is[k * wide + i] != OPEN && is[k * wide + i] != KEPT) return false;
            }
        }
        return true;
    }

    private interface Square {
        boolean at(int number);
    }

    /** Ask {@code f} of each square that {@code c} is in the way on, {@code more} metres wider all round, until it says no. */
    private boolean each(Layout.Copy c, double more, Square f) {
        double[] r = c.rows();
        for (double[] b : Masonry.get(c.piece()).feet()) {
            // (each outline lies turned: a square is on it if its middle is, seen from the piece)
            double mx = (b[0] + b[2]) / 2, mz = (b[1] + b[3]) / 2, hx = (b[2] - b[0]) / 2 * c.size() + more, hz = (b[3] - b[1]) / 2 * c.size() + more;
            double x = r[0] * mx + r[2] * mz + r[3], z = r[8] * mx + r[10] * mz + r[11], s = c.size(), ux = r[0] / s, uz = r[8] / s, vx = r[2] / s, vz = r[10] / s;
            double ex = Math.abs(ux) * hx + Math.abs(vx) * hz, ez = Math.abs(uz) * hx + Math.abs(vz) * hz;
            for (int k = k(z - ez); k <= k(z + ez); k++) {
                for (int i = i(x - ex); i <= i(x + ex); i++) {
                    double dx = x0 + (i + 0.5) * SQUARE - x, dz = z0 + (k + 0.5) * SQUARE - z;
                    if (Math.abs(dx * ux + dz * uz) > hx + SQUARE * 0.35 || Math.abs(dx * vx + dz * vz) > hz + SQUARE * 0.35) continue;
                    if (!f.at(k * wide + i)) return false;
                }
            }
        }
        return true;
    }
}
