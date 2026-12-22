package com.larsons.game.g3d.world;

import java.util.concurrent.RecursiveAction;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

/**
 * Triangles sorted into boxes within boxes, so that a ray finds the first one it meets by looking at a few dozen of
 * them rather than at all: what a room's soft light is worked out with as it loads ({@link Bounce}), and how a shot or
 * a step finds the wall in its way.
 *
 * <p>Built once from corners and triangles ({@link #of}), on as many threads as the machine has, in well under a second
 * for a room of 400,000 triangles; asked afterwards from any number of threads at once, each with a {@link Hit} of its
 * own.
 */
public final class Bvh {

    /** Where a ray stopped, and the scratch it needs: one for each thread that asks. */
    public static final class Hit {
        /** How far along the ray, metres. */
        public float t;
        /** The triangle, by its place in the list the tree was made from. */
        public int triangle;
        /** Where on it: the shares of its second and third corner. */
        public float u, v;
        /** The way the triangle faces (not turned toward the ray), unit length. */
        public float nx, ny, nz;
        /** Whether the ray met its back: it came from inside something. */
        public boolean back;
        /** Where on the triangle last tried. */
        private float tu, tv;
        private final int[] stack = new int[96];
        private final float[] far = new float[96];
    }

    private static final int NODE = 16, BINS = 16, LEAF = 4, BY_ITSELF = 4096;

    /** Per triangle, in the tree's order: a corner and the two edges from it (9 floats). */
    private final float[] shape;
    /** Per triangle, in the tree's order: its place in the list it came from. */
    private final int[] from;
    /**
     * Per node, 16 numbers side by side, so that looking at one fetches the memory once: the boxes of its two children
     * (min x y z, max x y z, twice), then who they are, as whole numbers in a float's clothes: another node, or
     * (negative) {@code ~(first << 4 | how many)} triangles.
     */
    private final float[] box;
    private final int count;
    /** The box round everything. */
    public final float[] min = new float[3], max = new float[3];

    // (only while it is built)
    private float[] lo, hi;
    private int[] order;
    private AtomicInteger used;

    /** A tree of the triangles {@code triangles} (three corners each) over {@code places} (x y z a corner). */
    public static Bvh of(float[] places, int[] triangles) {
        return new Bvh(places, triangles);
    }

    private Bvh(float[] p, int[] tris) {
        count = tris.length / 3;
        lo = new float[count * 3];
        hi = new float[count * 3];
        order = new int[count];
        for (int i = 0; i < count; i++) {
            order[i] = i;
            for (int a = 0; a < 3; a++) {
                float x = p[tris[i * 3] * 3 + a], y = p[tris[i * 3 + 1] * 3 + a], z = p[tris[i * 3 + 2] * 3 + a];
                lo[i * 3 + a] = Math.min(x, Math.min(y, z));
                hi[i * 3 + a] = Math.max(x, Math.max(y, z));
            }
        }
        int nodes = Math.max(1, count);
        box = new float[nodes * NODE];
        used = new AtomicInteger(1);
        java.util.Arrays.fill(min, Float.MAX_VALUE);
        java.util.Arrays.fill(max, -Float.MAX_VALUE);
        for (int i = 0; i < count; i++) {
            for (int a = 0; a < 3; a++) {
                min[a] = Math.min(min[a], lo[i * 3 + a]);
                max[a] = Math.max(max[a], hi[i * 3 + a]);
            }
        }
        if (count <= LEAF) {
            put(0, 0, 0, count, min, max);
            child(0, 1, ~0);
            empty(0, 1);
        } else {
            new Split(0, 0, count).invoke();
        }
        shape = new float[count * 9];
        from = order;
        for (int i = 0; i < count; i++) {
            int t = from[i], a = tris[t * 3] * 3, b = tris[t * 3 + 1] * 3, c = tris[t * 3 + 2] * 3;
            for (int k = 0; k < 3; k++) {
                shape[i * 9 + k] = p[a + k];
                shape[i * 9 + 3 + k] = p[b + k] - p[a + k];
                shape[i * 9 + 6 + k] = p[c + k] - p[a + k];
            }
        }
        lo = hi = null;
        order = null;
        used = null;
    }

    private void empty(int node, int side) {
        for (int a = 0; a < 3; a++) {
            box[node * NODE + side * 6 + a] = Float.MAX_VALUE;
            box[node * NODE + side * 6 + 3 + a] = -Float.MAX_VALUE;
        }
    }

    private void put(int node, int side, int first, int n, float[] mn, float[] mx) {
        child(node, side, ~(first << 4 | n));
        System.arraycopy(mn, 0, box, node * NODE + side * 6, 3);
        System.arraycopy(mx, 0, box, node * NODE + side * 6 + 3, 3);
    }

    private void child(int node, int side, int who) {
        box[node * NODE + 12 + side] = Float.intBitsToFloat(who);
    }

    /** One node's triangles shared out between its two children, where that makes the rays' work least. */
    private final class Split extends RecursiveAction {
        private final int node, first, n;

        Split(int node, int first, int n) {
            this.node = node;
            this.first = first;
            this.n = n;
        }

        @Override
        protected void compute() {
            float[] cmin = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] cmax = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = first; i < first + n; i++) {
                int t = order[i] * 3;
                for (int a = 0; a < 3; a++) {
                    float c = lo[t + a] + hi[t + a];
                    if (c < cmin[a]) cmin[a] = c;
                    if (c > cmax[a]) cmax[a] = c;
                }
            }
            int axis = -1, at = 0;
            float best = Float.MAX_VALUE;
            float[] bin = new float[BINS * 6];
            int[] in = new int[BINS];
            float[] right = new float[BINS];
            for (int a = 0; a < 3; a++) {
                float wide = cmax[a] - cmin[a];
                if (!(wide > 1e-9f)) continue;
                java.util.Arrays.fill(in, 0);
                for (int b = 0; b < BINS; b++) {
                    for (int k = 0; k < 3; k++) {
                        bin[b * 6 + k] = Float.MAX_VALUE;
                        bin[b * 6 + 3 + k] = -Float.MAX_VALUE;
                    }
                }
                float k = BINS * 0.9999f / wide;
                for (int i = first; i < first + n; i++) {
                    int t = order[i] * 3;
                    int b = (int) ((lo[t + a] + hi[t + a] - cmin[a]) * k);
                    in[b]++;
                    grow(bin, b * 6, t);
                }
                // from the right, what each cut would leave there; then from the left
                float[] acc = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE,
                        -Float.MAX_VALUE};
                int m = 0;
                for (int b = BINS - 1; b > 0; b--) {
                    widen(acc, bin, b * 6);
                    m += in[b];
                    right[b] = m == 0 ? Float.MAX_VALUE : area(acc) * m;
                }
                java.util.Arrays.fill(acc, 0, 3, Float.MAX_VALUE);
                java.util.Arrays.fill(acc, 3, 6, -Float.MAX_VALUE);
                m = 0;
                for (int b = 0; b < BINS - 1; b++) {
                    widen(acc, bin, b * 6);
                    m += in[b];
                    if (m == 0 || right[b + 1] == Float.MAX_VALUE) continue;
                    float cost = area(acc) * m + right[b + 1];
                    if (cost < best) {
                        best = cost;
                        axis = a;
                        at = b;
                    }
                }
            }
            int mid;
            if (axis < 0) {
                mid = first + n / 2;                          // (all in one place)
            } else {
                float k = BINS * 0.9999f / (cmax[axis] - cmin[axis]), from0 = cmin[axis];
                int i = first, j = first + n - 1;
                while (i <= j) {
                    int t = order[i] * 3;
                    if ((int) ((lo[t + axis] + hi[t + axis] - from0) * k) <= at) {
                        i++;
                    } else {
                        int s = order[i];
                        order[i] = order[j];
                        order[j--] = s;
                    }
                }
                mid = i;
                if (mid == first || mid == first + n) mid = first + n / 2;
            }
            Split a = side(0, first, mid - first), b = side(1, mid, first + n - mid);
            if (a != null && b != null && n > BY_ITSELF) {
                invokeAll(a, b);
            } else {
                if (a != null) a.compute();
                if (b != null) b.compute();
            }
        }

        private Split side(int side, int start, int m) {
            float[] mn = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] mx = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (int i = start; i < start + m; i++) {
                int t = order[i] * 3;
                for (int a = 0; a < 3; a++) {
                    mn[a] = Math.min(mn[a], lo[t + a]);
                    mx[a] = Math.max(mx[a], hi[t + a]);
                }
            }
            put(node, side, start, Math.min(m, LEAF), mn, mx);
            if (m <= LEAF) return null;
            int next = used.getAndIncrement();
            child(node, side, next);
            return new Split(next, start, m);
        }

        private void grow(float[] b, int o, int t) {
            for (int a = 0; a < 3; a++) {
                if (lo[t + a] < b[o + a]) b[o + a] = lo[t + a];
                if (hi[t + a] > b[o + 3 + a]) b[o + 3 + a] = hi[t + a];
            }
        }
    }

    private static void widen(float[] acc, float[] b, int o) {
        for (int a = 0; a < 3; a++) {
            acc[a] = Math.min(acc[a], b[o + a]);
            acc[3 + a] = Math.max(acc[3 + a], b[o + 3 + a]);
        }
    }

    private static float area(float[] b) {
        float x = b[3] - b[0], y = b[4] - b[1], z = b[5] - b[2];
        return x < 0 ? 0 : x * y + y * z + z * x;
    }

    /** How many triangles it holds. */
    public int size() {
        return count;
    }

    /** Whether anything stands in the way within {@code max} metres of (ox, oy, oz) along the unit vector (dx, dy, dz). */
    public boolean blocked(float ox, float oy, float oz, float dx, float dy, float dz, float max, Hit h) {
        return walk(ox, oy, oz, dx, dy, dz, max, h, true);
    }

    /** Every triangle that may lie in the box from {@code lo} to {@code hi}, by its place in the list (none that does is left out). */
    public void within(float[] lo, float[] hi, IntConsumer each) {
        int[] stack = new int[96];
        int top = 1;
        while (top > 0) {
            int o = stack[--top] * NODE;
            for (int side = 0; side < 2; side++) {
                int b = o + side * 6;
                if (box[b] > hi[0] || box[b + 3] < lo[0] || box[b + 1] > hi[1] || box[b + 4] < lo[1] || box[b + 2] > hi[2] || box[b + 5] < lo[2]) continue;
                int who = Float.floatToRawIntBits(box[o + 12 + side]);
                if (who > 0) stack[top++] = who;
                if (who >= 0) continue;
                for (int i = ~who >> 4, n = i + (~who & 15); i < n; i++) if (in(i, lo, hi)) each.accept(from[i]);
            }
        }
    }

    /** Whether the box round triangle {@code i} meets another. */
    private boolean in(int i, float[] lo, float[] hi) {
        for (int a = 0; a < 3; a++) {
            float x = shape[i * 9 + a], y = x + shape[i * 9 + 3 + a], z = x + shape[i * 9 + 6 + a];
            if (Math.min(x, Math.min(y, z)) > hi[a] || Math.max(x, Math.max(y, z)) < lo[a]) return false;
        }
        return true;
    }

    /** The first triangle met within {@code max} metres of (ox, oy, oz) along the unit vector (dx, dy, dz), into {@code h}. */
    public boolean hit(float ox, float oy, float oz, float dx, float dy, float dz, float max, Hit h) {
        if (!walk(ox, oy, oz, dx, dy, dz, max, h, false)) return false;
        int i = h.triangle * 9;
        float nx = shape[i + 4] * shape[i + 8] - shape[i + 5] * shape[i + 7];
        float ny = shape[i + 5] * shape[i + 6] - shape[i + 3] * shape[i + 8];
        float nz = shape[i + 3] * shape[i + 7] - shape[i + 4] * shape[i + 6];
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        l = l > 0 ? 1 / l : 0;
        h.nx = nx * l;
        h.ny = ny * l;
        h.nz = nz * l;
        h.back = h.nx * dx + h.ny * dy + h.nz * dz > 0;
        h.triangle = from[h.triangle];
        return true;
    }

    private boolean walk(float ox, float oy, float oz, float dx, float dy, float dz, float max, Hit h, boolean any) {
        float ix = 1 / (Math.abs(dx) < 1e-12f ? Math.copySign(1e-12f, dx) : dx);
        float iy = 1 / (Math.abs(dy) < 1e-12f ? Math.copySign(1e-12f, dy) : dy);
        float iz = 1 / (Math.abs(dz) < 1e-12f ? Math.copySign(1e-12f, dz) : dz);
        // (which side of a box is met first depends only on which way the ray goes)
        int nx = ix >= 0 ? 0 : 3, ny = iy >= 0 ? 1 : 4, nz = iz >= 0 ? 2 : 5;
        int fx = 3 - nx, fy = 5 - ny, fz = 7 - nz;
        int[] stack = h.stack;
        float[] far = h.far, b = box;
        int top = 0, node = 0, met = -1;
        float best = max;
        while (true) {
            int o = node * NODE;
            float n0 = (b[o + nx] - ox) * ix, m0 = (b[o + ny] - oy) * iy;
            if (m0 > n0) n0 = m0;
            m0 = (b[o + nz] - oz) * iz;
            if (m0 > n0) n0 = m0;
            float f0 = (b[o + fx] - ox) * ix;
            m0 = (b[o + fy] - oy) * iy;
            if (m0 < f0) f0 = m0;
            m0 = (b[o + fz] - oz) * iz;
            if (m0 < f0) f0 = m0;
            o += 6;
            float n1 = (b[o + nx] - ox) * ix;
            m0 = (b[o + ny] - oy) * iy;
            if (m0 > n1) n1 = m0;
            m0 = (b[o + nz] - oz) * iz;
            if (m0 > n1) n1 = m0;
            float f1 = (b[o + fx] - ox) * ix;
            m0 = (b[o + fy] - oy) * iy;
            if (m0 < f1) f1 = m0;
            m0 = (b[o + fz] - oz) * iz;
            if (m0 < f1) f1 = m0;
            // (0: not met; the root is nobody's child)
            int l = n0 <= f0 && f0 >= 0 && n0 < best ? Float.floatToRawIntBits(b[o + 6]) : 0;
            int r = n1 <= f1 && f1 >= 0 && n1 < best ? Float.floatToRawIntBits(b[o + 7]) : 0;
            for (int side = 0; side < 2; side++) {
                int leaf = side == 0 ? l : r;
                if (leaf >= 0) continue;
                int first = ~leaf >> 4, n = ~leaf & 15;
                for (int i = first; i < first + n; i++) {
                    float t = meet(i, ox, oy, oz, dx, dy, dz, best, h);
                    if (t < best) {
                        if (any) return true;
                        best = t;
                        met = i;
                        h.u = h.tu;
                        h.v = h.tv;
                    }
                }
            }
            if (l > 0 && r > 0) {
                boolean second = n1 < n0;
                stack[top] = second ? l : r;
                far[top++] = second ? n0 : n1;
                node = second ? r : l;
                continue;
            }
            if (l > 0) {
                node = l;
                continue;
            }
            if (r > 0) {
                node = r;
                continue;
            }
            do {
                if (top == 0) {
                    if (met < 0) return false;
                    h.t = best;
                    h.triangle = met;
                    return true;
                }
                top--;
            } while (far[top] > best);
            node = stack[top];
        }
    }

    /** How far to triangle {@code i} (past {@code best}: missed). */
    private float meet(int i, float ox, float oy, float oz, float dx, float dy, float dz, float best, Hit h) {
        float[] s = shape;
        int o = i * 9;
        float e1x = s[o + 3], e1y = s[o + 4], e1z = s[o + 5], e2x = s[o + 6], e2y = s[o + 7], e2z = s[o + 8];
        float px = dy * e2z - dz * e2y, py = dz * e2x - dx * e2z, pz = dx * e2y - dy * e2x;
        float det = e1x * px + e1y * py + e1z * pz;
        if (det > -1e-14f && det < 1e-14f) return Float.MAX_VALUE;
        float inv = 1 / det;
        float tx = ox - s[o], ty = oy - s[o + 1], tz = oz - s[o + 2];
        float u = (tx * px + ty * py + tz * pz) * inv;
        if (u < 0 || u > 1) return Float.MAX_VALUE;
        float qx = ty * e1z - tz * e1y, qy = tz * e1x - tx * e1z, qz = tx * e1y - ty * e1x;
        float v = (dx * qx + dy * qy + dz * qz) * inv;
        if (v < 0 || u + v > 1) return Float.MAX_VALUE;
        float t = (e2x * qx + e2y * qy + e2z * qz) * inv;
        if (t <= 1e-5f || t >= best) return Float.MAX_VALUE;
        h.tu = u;
        h.tv = v;
        return t;
    }
}
