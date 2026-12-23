package com.larsons.game.g3d.world;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Puts a thing together out of simple shapes - boxes with their edges taken off, round posts, balls - where no model of it
 * has been made yet: the stand-ins in the looter-shooter's gray rooms. Everything it makes is a plain surface.
 */
public final class Shaper {

    /** The corners and triangles of one surface. */
    private static final class Heap {
        float[] places = new float[1024], ways = new float[1024];
        int[] triangles = new int[2048];
        int corners, count;
    }

    private static final int AROUND = 20, RINGS = 5;

    private final RoomFile file;
    private final Map<String, Heap> heaps = new LinkedHashMap<>();
    private Heap to;
    /** Where what follows stands, seen from the thing: its ways across, up and ahead, and its place. */
    private final double[] turn = {1, 0, 0, 0, 1, 0, 0, 0, 1}, at = new double[3];

    /** A thing called {@code name}; {@code json}: what would stand in its file, its surfaces above all ({@link RoomFile#made}). */
    public Shaper(String name, Map<String, Object> json) {
        file = RoomFile.made(name, json);
    }

    /** What follows is made of {@code surface}. */
    public Shaper of(String surface) {
        to = heaps.computeIfAbsent(surface, s -> new Heap());
        return this;
    }

    /** What follows is shaped round (x, y, z), turned about z first, then x, then y (degrees). */
    public Shaper from(double x, double y, double z, double aboutX, double aboutY, double aboutZ) {
        double a = Math.toRadians(aboutX), b = Math.toRadians(aboutY), c = Math.toRadians(aboutZ);
        double ca = Math.cos(a), sa = Math.sin(a), cb = Math.cos(b), sb = Math.sin(b), cc = Math.cos(c), sc = Math.sin(c);
        // (column after column: where across, up and ahead go)
        double[] m = {cb * cc + sb * sa * sc, ca * sc, -sb * cc + cb * sa * sc, -cb * sc + sb * sa * cc, ca * cc, sb * sc + cb * sa * cc, sb * ca, -sa, cb * ca};
        System.arraycopy(m, 0, turn, 0, 9);
        at[0] = x;
        at[1] = y;
        at[2] = z;
        return this;
    }

    /** Back to the thing's own axes. */
    public Shaper plain() {
        return from(0, 0, 0, 0, 0, 0);
    }

    private int corner(double x, double y, double z, double nx, double ny, double nz) {
        Heap h = to;
        int o = h.corners * 3;
        if (o + 3 > h.places.length) {
            h.places = Arrays.copyOf(h.places, h.places.length * 2);
            h.ways = Arrays.copyOf(h.ways, h.ways.length * 2);
        }
        double l = Math.sqrt(nx * nx + ny * ny + nz * nz);
        for (int r = 0; r < 3; r++) {
            h.places[o + r] = (float) (turn[r] * x + turn[3 + r] * y + turn[6 + r] * z + at[r]);
            h.ways[o + r] = (float) ((turn[r] * nx + turn[3 + r] * ny + turn[6 + r] * nz) / l);
        }
        return h.corners++;
    }

    private void triangle(int a, int b, int c) {
        Heap h = to;
        if (h.count + 3 > h.triangles.length) h.triangles = Arrays.copyOf(h.triangles, h.triangles.length * 2);
        h.triangles[h.count++] = a;
        h.triangles[h.count++] = b;
        h.triangles[h.count++] = c;
    }

    private void four(int a, int b, int c, int d) {
        triangle(a, b, c);
        triangle(a, c, d);
    }

    /** A box round (x, y, z), so wide, high and deep, with {@code edge} metres taken off its edges. */
    public Shaper box(double x, double y, double z, double w, double h, double d, double edge) {
        double[] half = {w / 2, h / 2, d / 2}, mid = {x, y, z};
        edge = Math.min(edge, 0.45 * Math.min(w, Math.min(h, d)));
        // each of its eight corners three times: once on each face it belongs to, where the edge has been taken off
        int[][] of = new int[8][3];
        for (int c = 0; c < 8; c++) {
            for (int f = 0; f < 3; f++) {
                double[] p = new double[3], n = new double[3];
                for (int i = 0; i < 3; i++) {
                    double side = (c >> i & 1) == 0 ? -1 : 1;
                    p[i] = mid[i] + side * (half[i] - (i == f ? 0 : edge));
                    n[i] = i == f ? side : 0;
                }
                of[c][f] = corner(p[0], p[1], p[2], n[0], n[1], n[2]);
            }
        }
        for (int f = 0; f < 3; f++) {
            int u = (f + 1) % 3, v = (f + 2) % 3;
            for (int s = 0; s < 2; s++) {
                int c = s << f, a = c, b = c | 1 << u, e = c | 1 << u | 1 << v, g = c | 1 << v;
                if (s == 1) four(of[a][f], of[b][f], of[e][f], of[g][f]);
                else four(of[a][f], of[g][f], of[e][f], of[b][f]);
            }
        }
        if (edge <= 0) return this;
        for (int f = 0; f < 3; f++) {
            // the edges that run along axis f, between faces u and v
            int u = (f + 1) % 3, v = (f + 2) % 3;
            for (int k = 0; k < 4; k++) {
                int c = (k & 1) << u | (k >> 1) << v, e = c | 1 << f;
                if (k == 1 || k == 2) four(of[c][v], of[c][u], of[e][u], of[e][v]);
                else four(of[c][u], of[c][v], of[e][v], of[e][u]);
            }
        }
        for (int c = 0; c < 8; c++) {
            if (Integer.bitCount(c) % 2 == 1) triangle(of[c][0], of[c][1], of[c][2]);
            else triangle(of[c][0], of[c][2], of[c][1]);
        }
        return this;
    }

    /**
     * A round post from one place to another, so thick at each end (from its middle), its ends flat ({@code round} 0) or
     * rounded by as much of its thickness (1: half a ball).
     */
    public Shaper post(double x0, double y0, double z0, double x1, double y1, double z1, double r0, double r1, double round) {
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= l;
        dy /= l;
        dz /= l;
        double ax = Math.abs(dy) < 0.9 ? dz : 0, ay = Math.abs(dy) < 0.9 ? 0 : -dz, az = Math.abs(dy) < 0.9 ? -dx : dy, k = Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= k;
        ay /= k;
        az /= k;
        double bx = dy * az - dz * ay, by = dz * ax - dx * az, bz = dx * ay - dy * ax;
        // its outline from end to end: how far along, how far out, and which way it faces there
        double[][] line = new double[round > 0 ? 2 * RINGS + 2 : 6][];
        int n = 0;
        if (round > 0) {
            for (int i = 0; i <= RINGS; i++) {
                double a = Math.PI / 2 * i / RINGS;
                line[n++] = new double[]{r0 * round * (1 - Math.cos(a)), r0 * Math.sin(a), -Math.cos(a), Math.sin(a) * round};
            }
            for (int i = RINGS; i >= 0; i--) {
                double a = Math.PI / 2 * i / RINGS;
                line[n++] = new double[]{l - r1 * round * (1 - Math.cos(a)), r1 * Math.sin(a), Math.cos(a), Math.sin(a) * round};
            }
        } else {
            double lean = (r0 - r1) / l;
            line[n++] = new double[]{0, 0, -1, 0};
            line[n++] = new double[]{0, r0, -1, 0};
            line[n++] = new double[]{0, r0, lean, 1};
            line[n++] = new double[]{l, r1, lean, 1};
            line[n++] = new double[]{l, r1, 1, 0};
            line[n++] = new double[]{l, 0, 1, 0};
        }
        int[] was = null;
        for (double[] p : line) {
            int[] ring = new int[AROUND + 1];
            for (int i = 0; i <= AROUND; i++) {
                double t = 2 * Math.PI * i / AROUND, c = Math.cos(t), s = Math.sin(t);
                double ox = ax * c + bx * s, oy = ay * c + by * s, oz = az * c + bz * s;
                ring[i] = corner(x0 + dx * p[0] + ox * p[1], y0 + dy * p[0] + oy * p[1], z0 + dz * p[0] + oz * p[1],
                        dx * p[2] + ox * p[3], dy * p[2] + oy * p[3], dz * p[2] + oz * p[3]);
            }
            if (was != null) for (int i = 0; i < AROUND; i++) four(was[i], was[i + 1], ring[i + 1], ring[i]);
            was = ring;
        }
        return this;
    }

    /** A ball round (x, y, z), or an egg: so far out along each axis. */
    public Shaper ball(double x, double y, double z, double rx, double ry, double rz) {
        int rings = 2 * RINGS + 2;
        int[] was = null;
        for (int k = 0; k <= rings; k++) {
            double b = Math.PI * k / rings;
            int[] ring = new int[AROUND + 1];
            for (int i = 0; i <= AROUND; i++) {
                double t = 2 * Math.PI * i / AROUND, nx = Math.sin(b) * Math.sin(t), ny = -Math.cos(b), nz = Math.sin(b) * Math.cos(t);
                ring[i] = corner(x + nx * rx, y + ny * ry, z + nz * rz, nx / rx, ny / ry, nz / rz);
            }
            if (was != null) for (int i = 0; i < AROUND; i++) four(was[i], was[i + 1], ring[i + 1], ring[i]);
            was = ring;
        }
        return this;
    }

    /** What has been put together. */
    public Prop prop() throws IOException {
        return Prop.made(file());
    }

    /** ... as it would stand in its file: to be part of a room, say. */
    public RoomFile file() {
        heaps.forEach((surface, h) -> file.shape(surface, surface, Arrays.copyOf(h.places, h.corners * 3), Arrays.copyOf(h.ways, h.corners * 3),
                Arrays.copyOf(h.triangles, h.count)));
        heaps.clear();
        return file;
    }
}
