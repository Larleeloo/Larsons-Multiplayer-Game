package com.larsons.game.mp;

import com.larsons.game.g3d.world.Kit;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.shooter.Land;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The land of a room under the sky as it is drawn: the very surface one walks on ({@link Land}), its squares cut finer where a way begins, so
 * that the way's edge runs as it was trodden; the water that stands in its hollows; the land beyond the walls, in squares that grow with how far
 * off they are; and behind that hills, dark against the sky.
 */
final class ShooterLand {

    /** Corners and triangles of one surface. */
    private static final class Mesh {
        float[] places = new float[3 << 14], ways = new float[3 << 14], marks = new float[4 << 14];
        int[] triangles = new int[3 << 15];
        int corners, count;

        int corner(double x, double y, double z, double nx, double ny, double nz, double trodden) {
            if (corners * 3 + 3 > places.length) {
                places = Arrays.copyOf(places, places.length * 2);
                ways = Arrays.copyOf(ways, ways.length * 2);
                marks = Arrays.copyOf(marks, marks.length * 2);
            }
            int c = corners * 3;
            places[c] = (float) x;
            places[c + 1] = (float) y;
            places[c + 2] = (float) z;
            ways[c] = (float) nx;
            ways[c + 1] = (float) ny;
            ways[c + 2] = (float) nz;
            marks[corners * 4 + 2] = (float) trodden;
            return corners++;
        }

        /** (Two corners in one place: no triangle.) */
        void triangle(int a, int b, int c) {
            if (a == b || b == c || c == a) return;
            if (count + 3 > triangles.length) triangles = Arrays.copyOf(triangles, triangles.length * 2);
            triangles[count++] = a;
            triangles[count++] = b;
            triangles[count++] = c;
        }

        void into(RoomFile f, String surface) {
            if (count == 0) return;
            f.shape(surface, surface, Arrays.copyOf(places, corners * 3), Arrays.copyOf(ways, corners * 3), Arrays.copyOf(marks, corners * 4), Arrays.copyOf(triangles, count));
        }
    }

    /** How far beyond the wall grass still grows on it, metres: farther off nobody sees any. */
    private static final double GRASS = 16;

    private final Land land;
    /** The land as far as grass grows on it, and all beyond. */
    private final Mesh near = new Mesh(), far = new Mesh();
    private Mesh ground = near;
    private final int n, fine, more, all;
    /** Where its lines are, those beyond the walls too. */
    private final double[] line;
    /** The corners where they cross, as far as they have been made: which one it is, less 1; of the near land, and of the far. */
    private final int[] atNear, atFar;
    private int[] at;

    private ShooterLand(Land land) {
        this.land = land;
        n = land.n;
        fine = land.fine;
        more = land.out.length - 1;
        all = n + 2 * more;
        line = new double[all + 1];
        for (int i = 0; i <= all; i++) line[i] = i < more ? -land.half - land.out[more - i] : i > more + n ? land.half + land.out[i - more - n] : land.at(i - more);
        at = atNear = new int[(all + 1) * (all + 1)];
        atFar = new int[(all + 1) * (all + 1)];
    }

    /** What it is all made of, as the kit's files have it. */
    static Map<String, Object> surfaces(Kit kit) {
        Map<String, Object> bare = new LinkedHashMap<>(kit.surface("ground"));
        bare.remove("grass");
        return ShooterLook.map("ground", kit.surface("ground"), "beyond", bare, "water", kit.surface("water"), "hill", kit.surface("hill"));
    }

    /** Put all of it into {@code f}, made of the kit's surfaces. */
    static void into(RoomFile f, Land land) {
        ShooterLand l = new ShooterLand(land);
        l.ground();
        l.near.into(f, "ground");
        l.far.into(f, "beyond");
        l.water().into(f, "water");
        l.hills().into(f, "hill");
    }

    // ---- the ground

    private boolean inside(int i, int k) {
        return i >= more && k >= more && i < more + n && k < more + n;
    }

    private double high(int a, int b) {
        int i = a - more, k = b - more;
        return i >= 0 && k >= 0 && i <= n && k <= n ? land.high(i, k) : land.lie(line[a], line[b]);
    }

    private float trodden(int a, int b) {
        int i = a - more, k = b - more;
        return i >= 0 && k >= 0 && i <= n && k <= n ? land.trodden(i * fine, k * fine) : 0;
    }

    /** The corner where lines {@code a} and {@code b} cross, of ground that has no height of its own. */
    private int cross(int a, int b) {
        int c = b * (all + 1) + a;
        if (at[c] > 0) return at[c] - 1;
        int l = Math.max(0, a - 1), r = Math.min(all, a + 1), u = Math.max(0, b - 1), d = Math.min(all, b + 1);
        double x = (high(l, b) - high(r, b)) / (line[r] - line[l]), z = (high(a, u) - high(a, d)) / (line[d] - line[u]), len = Math.sqrt(x * x + 1 + z * z);
        at[c] = ground.corner(line[a], high(a, b), line[b], x / len, 1 / len, z / len, trodden(a, b)) + 1;
        return at[c] - 1;
    }

    /** So many parts the sides of square (i, k) have: more than one where it is not trodden alike all over. */
    private int parts(int i, int k) {
        if (!inside(i, k)) return 1;
        int a = (i - more) * fine, b = (k - more) * fine;
        float least = 2, most = -1;
        for (int v = 0; v <= fine; v++) {
            for (int u = 0; u <= fine; u++) {
                float t = land.trodden(a + u, b + v);
                least = Math.min(least, t);
                most = Math.max(most, t);
            }
        }
        return most - least > 0.03f ? fine : 1;
    }

    private void ground() {
        byte[] parts = new byte[(all + 2) * (all + 2)];
        Arrays.fill(parts, (byte) 1);
        for (int k = more; k < more + n; k++) for (int i = more; i < more + n; i++) parts[(k + 1) * (all + 2) + i + 1] = (byte) parts(i, k);
        for (int k = 0; k < all; k++) {
            for (int i = 0; i < all; i++) {
                if (inside(i, k) && land.gone(i - more, k - more)) continue;
                boolean off = Math.max(Math.abs(line[i] + line[i + 1]), Math.abs(line[k] + line[k + 1])) / 2 > land.half + GRASS;
                ground = off ? far : near;
                at = off ? atFar : atNear;
                int p = (k + 1) * (all + 2) + i + 1;
                square(i, k, parts[p], new int[]{Math.max(parts[p], parts[p - all - 2]), Math.max(parts[p], parts[p + 1]), Math.max(parts[p], parts[p + all + 2]), Math.max(parts[p], parts[p - 1])});
            }
        }
        ground = near;
        for (double[] r : land.rims) {
            int[] c = new int[3];
            for (int e = 0; e < 3; e++) c[e] = ground.corner(r[e * 2], r[6], r[e * 2 + 1], 0, 1, 0, land.trodden(r[e * 2], r[e * 2 + 1]));
            ground.triangle(c[0], c[1], c[2]);
        }
    }

    /** Square (i, k), {@code own} parts to a side; along its sides, the first one that of least z and so on round, it has as many as whoever is beyond ({@code sides}). */
    private void square(int i, int k, int own, int[] sides) {
        boolean inside = inside(i, k), alone = inside && land.own(i - more, k - more);
        int[] c = new int[4];
        double[][] q = new double[4][];
        for (int e = 0; e < 4; e++) {
            int a = i + (e == 1 || e == 2 ? 1 : 0), b = k + (e >= 2 ? 1 : 0);
            c[e] = alone ? ground.corner(line[a], land.corner(i - more, k - more, a - more, b - more), line[b], 0, 1, 0, trodden(a, b)) : cross(a, b);
            q[e] = new double[]{ground.places[c[e] * 3], ground.places[c[e] * 3 + 1], ground.places[c[e] * 3 + 2], ground.ways[c[e] * 3], ground.ways[c[e] * 3 + 1], ground.ways[c[e] * 3 + 2]};
        }
        boolean cut = inside ? land.cut(i - more, k - more) : Math.abs(q[0][1] - q[2][1]) <= Math.abs(q[1][1] - q[3][1]);
        if (own == 1 && sides[0] + sides[1] + sides[2] + sides[3] == 4) {
            if (cut) {
                ground.triangle(c[0], c[3], c[2]);
                ground.triangle(c[0], c[2], c[1]);
            } else {
                ground.triangle(c[0], c[3], c[1]);
                ground.triangle(c[3], c[2], c[1]);
            }
            return;
        }
        // the corners all round it, from the first against the clock as one sees it from below: the four sides one after the other
        int[][] round = new int[4][];
        for (int s = 0; s < 4; s++) {
            int m = sides[s];
            round[s] = new int[m + 1];
            for (int j = 0; j <= m; j++) round[s][j] = j == 0 ? c[s] : j == m ? c[(s + 1) % 4] : between(i, k, q, s, j, m);
        }
        if (own == 1) {
            // a fan about its middle
            double[] m = mix(cut ? q[0] : q[1], cut ? q[2] : q[3], 0.5);
            int mid = corner(m, inside ? land.trodden((i - more) * fine + fine / 2, (k - more) * fine + fine / 2) : 0);
            for (int[] s : round) for (int j = 0; j + 1 < s.length; j++) ground.triangle(mid, s[j + 1], s[j]);
            return;
        }
        int m = own;
        int[] in = new int[(m + 1) * (m + 1)];
        for (int v = 0; v <= m; v++) {
            for (int u = 0; u <= m; u++) {
                in[v * (m + 1) + u] = v == 0 ? round[0][u] : u == m ? round[1][v] : v == m ? round[2][m - u] : u == 0 ? round[3][m - v]
                        : corner(on(q, cut, u / (double) m, v / (double) m), land.trodden((i - more) * fine + u, (k - more) * fine + v));
            }
        }
        for (int v = 0; v < m; v++) {
            for (int u = 0; u < m; u++) {
                int a = in[v * (m + 1) + u], b = in[v * (m + 1) + u + 1], d = in[(v + 1) * (m + 1) + u + 1], e = in[(v + 1) * (m + 1) + u];
                if (cut) {
                    ground.triangle(a, e, d);
                    ground.triangle(a, d, b);
                } else {
                    ground.triangle(a, e, b);
                    ground.triangle(e, d, b);
                }
            }
        }
    }

    private int corner(double[] p, double trodden) {
        double l = Math.sqrt(p[3] * p[3] + p[4] * p[4] + p[5] * p[5]);
        return ground.corner(p[0], p[1], p[2], p[3] / l, p[4] / l, p[5] / l, trodden);
    }

    private static double[] mix(double[] a, double[] b, double t) {
        double[] c = new double[6];
        for (int i = 0; i < 6; i++) c[i] = a[i] + (b[i] - a[i]) * t;
        return c;
    }

    /** Part {@code j} of {@code m} along side {@code s}: worked out the same way from both sides, from its first corner on, so that no gap shows. */
    private int between(int i, int k, double[][] q, int s, int j, int m) {
        boolean back = s >= 2;
        double[] p = back ? mix(q[(s + 1) % 4], q[s], (m - j) / (double) m) : mix(q[s], q[s + 1], j / (double) m);
        int u = s == 0 ? j : s == 1 ? m : s == 2 ? m - j : 0, v = s == 0 ? 0 : s == 1 ? j : s == 2 ? m : m - j;
        // (beyond the wall, beside a square within)
        int a = (i - more) * fine + u * fine / m, b = (k - more) * fine + v * fine / m;
        return corner(p, a >= 0 && b >= 0 && a <= n * fine && b <= n * fine ? land.trodden(a, b) : 0);
    }

    /** ... at (u, v) on its two triangles. */
    private static double[] on(double[][] q, boolean cut, double u, double v) {
        double[] c = new double[6];
        for (int i = 0; i < 6; i++) {
            double a = q[0][i], b = q[1][i], d = q[2][i], e = q[3][i];
            c[i] = cut ? u >= v ? a + (b - a) * u + (d - b) * v : a + (d - e) * u + (e - a) * v : u + v <= 1 ? a + (b - a) * u + (e - a) * v : d + (e - d) * (1 - u) + (b - d) * (1 - v);
        }
        return c;
    }

    // ---- water, and the hills

    private Mesh water() {
        Mesh m = new Mesh();
        if (!Double.isNaN(land.flood())) {
            // (it does not end at the wall)
            for (int k = 0; k < all; k++) {
                for (int i = 0; i < all; i++) {
                    if (!inside(i, k) && Math.min(Math.min(high(i, k), high(i + 1, k)), Math.min(high(i, k + 1), high(i + 1, k + 1))) < land.flood()) water(m, line[i], line[k], line[i + 1], line[k + 1], land.flood());
                }
            }
        }
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double y = land.water(i, k);
                if (Double.isNaN(y)) continue;
                water(m, land.at(i), land.at(k), land.at(i + 1), land.at(k + 1), y);
            }
        }
        return m;
    }

    private static void water(Mesh m, double x0, double z0, double x1, double z1, double y) {
        int a = m.corner(x0, y, z0, 0, 1, 0, 0), b = m.corner(x1, y, z0, 0, 1, 0, 0), c = m.corner(x1, y, z1, 0, 1, 0, 0), d = m.corner(x0, y, z1, 0, 1, 0, 0);
        m.triangle(a, d, c);
        m.triangle(a, c, b);
    }

    private Mesh hills() {
        Mesh m = new Mesh();
        int round = 180, deep = 16;
        for (int j = 0; j <= deep; j++) {
            double r = land.half + 70 + 1100 * Math.pow(j / (double) deep, 1.9);
            for (int i = 0; i < round; i++) {
                double t = 2 * Math.PI * i / round, x = r * Math.sin(t), z = r * Math.cos(t), e = 4 + r * 0.01;
                double nx = land.ridge(x - e, z) - land.ridge(x + e, z), nz = land.ridge(x, z - e) - land.ridge(x, z + e), l = Math.sqrt(nx * nx + 4 * e * e + nz * nz);
                m.corner(x, land.ridge(x, z), z, nx / l, 2 * e / l, nz / l, 0);
            }
        }
        for (int j = 0; j < deep; j++) {
            for (int i = 0; i < round; i++) {
                int a = j * round + i, b = j * round + (i + 1) % round, c = b + round, d = a + round;
                m.triangle(a, d, c);
                m.triangle(a, c, b);
            }
        }
        return m;
    }
}
