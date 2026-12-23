package com.larsons.game.g3d.world;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Has the simpler copies of a piece ({@link Simpler}) lit as the piece itself is. A copy that has lost a narrow edge has wide
 * faces that end at the corners of that edge, and those look another way, are worn, and lie deep in a joint: every other stone
 * of a column would be dark. So a corner of a copy that looks another way than the faces round it do, or lies far deeper than
 * they, gets a corner of its own in its place, which looks and is marked like one of the piece's near by that fits them.
 */
final class Relit {

    /** Two faces that meet at a sharper angle than this are not one round shape (a cosine: 43 degrees). */
    private static final float ROUND = 0.73f;
    /** A corner that looks no farther aside than this may stay (a cosine: 12 degrees), if it does not lie so much deeper than those near by ({@link #open}). */
    private static final float NEARLY = 0.978f;
    private static final int DEEPER = 40;

    private final ByteBuffer corners;
    /** The corners of the piece, in order; which of them never looked the way their triangles do (a leaf's, a rag's: they are left alone); and the place of each. */
    private final int[] all, place;
    private final boolean[] loose;
    private int places;
    /** Its corners in heaps, by where they are: the first of each heap, and the next after each. */
    private final int[] heap, next;

    /** {@code triangles}: those of the piece itself, whose corners are in {@code corners} as {@link Shapes} lays them out. */
    Relit(ByteBuffer corners, int[] triangles) {
        this.corners = corners;
        all = Arrays.stream(triangles).distinct().sorted().toArray();
        int n = all.length;
        loose = new boolean[n];
        float[] ways = ways(triangles), along = new float[n], size = new float[n];
        for (int i = 0; i < triangles.length; i++) {
            int v = at(triangles[i]);
            along[v] += along(triangles[i], ways, i / 3 * 3);
            size[v] += length(ways, i / 3 * 3);
        }
        for (int i = 0; i < n; i++) loose[i] = along[i] < 0.5f * size[i];
        heap = new int[Integer.highestOneBit(Math.max(4, n)) * 2];
        next = new int[n];
        place = new int[n];
        Arrays.fill(heap, -1);
        for (int i = 0; i < n; i++) {
            float x = corner(all[i], 0), y = corner(all[i], 1), z = corner(all[i], 2);
            int h = heap(Float.floatToIntBits(x), Float.floatToIntBits(y), Float.floatToIntBits(z)), k = heap[h];
            while (k >= 0 && (corner(all[k], 0) != x || corner(all[k], 1) != y || corner(all[k], 2) != z)) k = next[k];
            place[i] = k >= 0 ? place[k] : places++;
            next[i] = heap[h];
            heap[h] = i;
        }
    }

    private int heap(int x, int y, int z) {
        int h = x * 0x9E3779B1 ^ y * 0x85EBCA6B ^ z * 0xC2B2AE35;
        return (h ^ h >>> 15) & heap.length - 1;
    }

    private int at(int corner) {
        return Arrays.binarySearch(all, corner);
    }

    private float corner(int v, int axis) {
        return corners.getFloat(v * Shapes.CORNER + axis * 4);
    }

    /** {@code l} with the corners of its own that it needs. */
    Simpler.Level of(Simpler.Level l) {
        int[] from = l.triangles(), to = from.clone(), where = new int[from.length], first = new int[places + 1], meet = new int[from.length];
        float[] ways = ways(from), way = new float[3];
        // the triangles that meet at each place
        for (int i = 0; i < from.length; i++) first[(where[i] = place[at(from[i])]) + 1]++;
        for (int i = 0; i < places; i++) first[i + 1] += first[i];
        int[] fill = Arrays.copyOf(first, places);
        for (int i = 0; i < from.length; i++) meet[fill[where[i]]++] = i / 3 * 3;
        float cell = Math.max(0.03f, l.off() * 2.5f);
        sort(cell);
        Map<Simpler.Own, Integer> own = new LinkedHashMap<>();
        for (int i = 0; i < from.length; i++) {
            int t = i / 3 * 3, v = from[i];
            float lt = length(ways, t);
            if (lt <= 0 || loose[at(v)]) continue;
            // as the faces round about look that go on from this one, the larger the more
            Arrays.fill(way, 0);
            for (int k = first[where[i]]; k < first[where[i] + 1]; k++) {
                int o = meet[k];
                float lo = length(ways, o);
                if (lo <= 0 || dot(ways, t, ways, o) < ROUND * lt * lo) continue;
                for (int a = 0; a < 3; a++) way[a] += ways[o + a];
            }
            float w = length(way, 0);
            if (w <= 0) continue;
            int like = like(v, way, w, cell);
            if (like == v) continue;
            // none near by looks that way: it is a face of the copy's own
            int looks = like < 0 ? Shapes.way(way[0], way[1], way[2]) : way(like);
            if (dot(looks, way(v)) >= NEARLY && (like < 0 || open(like) - open(v) < DEEPER)) continue;
            Simpler.Own is = new Simpler.Own(v, looks, like < 0 ? v : like);
            to[i] = -1 - own.computeIfAbsent(is, k -> own.size());
        }
        return new Simpler.Level(to, l.off(), List.copyOf(own.keySet()));
    }

    /** All corners into heaps, each for a cube {@code cell} metres wide. */
    private void sort(float cell) {
        Arrays.fill(heap, -1);
        for (int i = 0; i < all.length; i++) {
            int h = heap(cube(all[i], 0, cell), cube(all[i], 1, cell), cube(all[i], 2, cell));
            next[i] = heap[h];
            heap[h] = i;
        }
    }

    private int cube(int v, int axis, float cell) {
        return (int) Math.floor(corner(v, axis) / cell);
    }

    /** Of the corners within {@code cell} of {@code v} that look {@code way} (as long as {@code w}), more or less, the one that lies most open; below 0 if there is none. */
    private int like(int v, float[] way, float w, float cell) {
        int best = -1, cx = cube(v, 0, cell), cy = cube(v, 1, cell), cz = cube(v, 2, cell);
        float most = -1, vx = corner(v, 0), vy = corner(v, 1), vz = corner(v, 2);
        for (int d = 0; d < 27; d++) {
            for (int k = heap[heap(cx + d % 3 - 1, cy + d / 3 % 3 - 1, cz + d / 9 - 1)]; k >= 0; k = next[k]) {
                int o = all[k];
                float x = corner(o, 0) - vx, y = corner(o, 1) - vy, z = corner(o, 2) - vz, far = x * x + y * y + z * z;
                if (far > cell * cell || along(o, way, 0) < 0.9f * w) continue;
                // (the nearer the better, where it is much the same)
                float open = open(o) - 40 * (float) Math.sqrt(far) / cell;
                if (open <= most) continue;
                most = open;
                best = o;
            }
        }
        return best;
    }

    /** How open corner {@code v} lies, near by and all told, 0 to 510. */
    private int open(int v) {
        return (corners.get(v * Shapes.CORNER + 28) & 255) + (corners.get(v * Shapes.CORNER + 29) & 255);
    }

    /** The way each triangle faces, three numbers from its first corner's on, as long as twice its area. */
    private float[] ways(int[] t) {
        float[] out = new float[t.length];
        for (int i = 0; i < t.length; i += 3) {
            double x = corner(t[i], 0), y = corner(t[i], 1), z = corner(t[i], 2);
            double ux = corner(t[i + 1], 0) - x, uy = corner(t[i + 1], 1) - y, uz = corner(t[i + 1], 2) - z;
            double vx = corner(t[i + 2], 0) - x, vy = corner(t[i + 2], 1) - y, vz = corner(t[i + 2], 2) - z;
            out[i] = (float) (uy * vz - uz * vy);
            out[i + 1] = (float) (uz * vx - ux * vz);
            out[i + 2] = (float) (ux * vy - uy * vx);
        }
        return out;
    }

    /** How long the way at {@code i} is; 0: that triangle is too thin to say which way it faces. */
    private static float length(float[] a, int i) {
        float l = (float) Math.sqrt(dot(a, i, a, i));
        return l < 1e-9f ? 0 : l;
    }

    private static float dot(float[] a, int i, float[] b, int k) {
        return a[i] * b[k] + a[i + 1] * b[k + 1] + a[i + 2] * b[k + 2];
    }

    /** Which way corner {@code v} looks ({@link Shapes#way}). */
    private int way(int v) {
        return corners.getInt(v * Shapes.CORNER + 12);
    }

    /** The cosine between two such ways. */
    private static float dot(int a, int b) {
        return ((a << 22 >> 22) * (b << 22 >> 22) + (a << 12 >> 22) * (b << 12 >> 22) + (a << 2 >> 22) * (b << 2 >> 22)) / (511f * 511f);
    }

    /** How far corner {@code v} looks along the way at {@code i}. */
    private float along(int v, float[] way, int i) {
        int w = way(v);
        return ((w << 22 >> 22) * way[i] + (w << 12 >> 22) * way[i + 1] + (w << 2 >> 22) * way[i + 2]) / 511;
    }
}
