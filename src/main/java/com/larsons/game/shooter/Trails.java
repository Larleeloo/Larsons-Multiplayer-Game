package com.larsons.game.shooter;

import java.util.Arrays;

/**
 * Finds the ways through a room under the sky: from a gate to a chapel, from there to a well. Each winds a little, goes round what stands
 * in its way and rather along the slope than up it, and takes to one that is there already where it can, as trodden ways do.
 */
final class Trails {

    private final Layout room;
    /** How wide a square of its map is. */
    private final double cell;
    private final double half;
    private final int n;
    /** How hard it is to go through each square: 1 is plain ground; {@link #SHUT}: one does not. */
    private final float[] hard;
    private final boolean[] used;
    private static final float SHUT = 1e6f;

    private final double[] so;
    private final int[] from, heap;
    private final double[] key;
    private int heaped;

    Trails(Layout room, Land land, double cell) {
        this.room = room;
        this.cell = cell;
        half = land.half;
        n = (int) Math.floor(2 * half / cell);
        hard = new float[n * n];
        used = new boolean[n * n];
        so = new double[n * n];
        from = new int[n * n];
        heap = new int[n * n * 8 + 8];
        key = new double[n * n * 8 + 8];
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double x = at(i), z = at(k), e = cell, sx = land.lie(x + e, z) - land.lie(x - e, z), sz = land.lie(x, z + e) - land.lie(x, z - e), steep = Math.sqrt(sx * sx + sz * sz) / (2 * e);
                // (nobody builds a bridge where there is another way)
                double wet = land.lie(x, z) < land.flood() + 0.05 ? 0.9 : 0;
                hard[k * n + i] = Math.max(Math.abs(x), Math.abs(z)) > half - 3.5 ? 6 : (float) (0.55 + 1.5 * room.noise(x, z, 15, 61) + 7 * steep * steep + 1.2 * steep + wet);
            }
        }
    }

    private double at(int i) {
        return -half + (i + 0.5) * cell;
    }

    private int square(double v) {
        return Math.max(0, Math.min(n - 1, (int) Math.floor((v + half) / cell)));
    }

    /** No way goes through here. */
    void shut(double x0, double z0, double x1, double z1) {
        for (int k = square(Math.min(z0, z1)); k <= square(Math.max(z0, z1)); k++) for (int i = square(Math.min(x0, x1)); i <= square(Math.max(x0, x1)); i++) hard[k * n + i] = SHUT;
    }

    /** ... but here one does. */
    void open(double x, double z) {
        hard[square(z) * n + square(x)] = 0.3f;
    }

    /** The way from (ax, az) to (bx, bz), point after point (x, z, x, z ...); null: there is none. */
    double[] way(double ax, double az, double bx, double bz) {
        int a = square(az) * n + square(ax), b = square(bz) * n + square(bx);
        Arrays.fill(so, Double.MAX_VALUE);
        Arrays.fill(from, -1);
        heaped = 0;
        so[a] = 0;
        push(a, 0);
        double root = Math.sqrt(2);
        while (heaped > 0) {
            int c = heap[0];
            double k = key[0];
            pop();
            if (c == b) break;
            int i = c % n, j = c / n;
            if (k > so[c] + 0.22 * far(c, b) + 1e-9) continue;
            for (int d = 0; d < 8; d++) {
                int u = i + (d < 3 ? -1 : d < 5 ? 0 : 1), v = j + (d == 0 || d == 3 || d == 5 ? -1 : d == 1 || d == 6 ? 0 : 1);
                if (u < 0 || v < 0 || u >= n || v >= n) continue;
                int e = v * n + u;
                if (hard[e] >= SHUT && e != b) continue;
                boolean across = u != i && v != j;
                // (nobody cuts the corner of a wall)
                if (across && (hard[j * n + u] >= SHUT || hard[v * n + i] >= SHUT)) continue;
                double g = so[c] + (across ? root : 1) * (used[c] && used[e] ? 0.22 : (hard[c] >= SHUT ? 1 : hard[c]) / 2 + (hard[e] >= SHUT ? 1 : hard[e]) / 2);
                if (g >= so[e] - 1e-12) continue;
                so[e] = g;
                from[e] = c;
                push(e, g + 0.22 * far(e, b));
            }
        }
        if (from[b] < 0 && a != b) return null;
        int many = 0;
        for (int c = b; c >= 0; c = from[c]) many++;
        double[] p = new double[Math.max(2, many) * 2];
        int m = p.length / 2;
        for (int c = b, i = m - 1; c >= 0; c = from[c], i--) {
            p[i * 2] = at(c % n);
            p[i * 2 + 1] = at(c / n);
            used[c] = true;
        }
        p[0] = ax;
        p[1] = az;
        p[m * 2 - 2] = bx;
        p[m * 2 - 1] = bz;
        // (feet do not go by squares, nor straight on for long)
        for (int i = 1; i < m - 1; i++) {
            double x = p[i * 2], z = p[i * 2 + 1], much = 3.4 * Math.min(1, Math.min(i, m - 1 - i) * cell / 7);
            p[i * 2] = x + much * (room.noise(x, z, 11, 62) - 0.5);
            p[i * 2 + 1] = z + much * (room.noise(x, z, 11, 63) - 0.5);
        }
        for (int round = 0; round < 5; round++) {
            double lx = p[0], lz = p[1];
            for (int i = 1; i < m - 1; i++) {
                double x = p[i * 2], z = p[i * 2 + 1];
                p[i * 2] = x / 2 + (lx + p[i * 2 + 2]) / 4;
                p[i * 2 + 1] = z / 2 + (lz + p[i * 2 + 3]) / 4;
                lx = x;
                lz = z;
            }
        }
        return p;
    }

    private double far(int a, int b) {
        double x = a % n - b % n, z = a / n - b / n;
        return Math.sqrt(x * x + z * z);
    }

    // ---- the squares to look at next, the nearest first; of two that are as near, the one with the lower number

    private boolean before(int a, int b) {
        return key[a] != key[b] ? key[a] < key[b] : heap[a] < heap[b];
    }

    private void swap(int a, int b) {
        int h = heap[a];
        heap[a] = heap[b];
        heap[b] = h;
        double k = key[a];
        key[a] = key[b];
        key[b] = k;
    }

    private void push(int c, double k) {
        int i = heaped++;
        heap[i] = c;
        key[i] = k;
        while (i > 0 && before(i, (i - 1) / 2)) {
            swap(i, (i - 1) / 2);
            i = (i - 1) / 2;
        }
    }

    private void pop() {
        swap(0, --heaped);
        for (int i = 0; ; ) {
            int l = i * 2 + 1, r = l + 1, best = i;
            if (l < heaped && before(l, best)) best = l;
            if (r < heaped && before(r, best)) best = r;
            if (best == i) return;
            swap(i, best);
            i = best;
        }
    }
}
