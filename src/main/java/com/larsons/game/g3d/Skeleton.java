package com.larsons.game.g3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The bones a skinned model is bound to (a glTF skin), and the sums that turn
 * a pose into what the vertex shader needs.
 *
 * <p>A pose is every bone's translation, rotation and scale relative to its
 * parent, ten floats a bone ({@link #T}, {@link #R}, {@link #S} offsets) in
 * one array. {@link #skin} composes them down the tree into each bone's
 * matrix in the model's space ({@link #world} keeps those, for whatever is
 * held in a hand or set on a head) and multiplies each by the inverse of
 * where the bone was when the mesh was bound to it: the matrices the shader
 * blends four of per vertex.
 *
 * <p>Some bones no clip moves: those that lie along a limb and take a part of a
 * turn (a node's custom property {@code roll}: along which limb, whose turn, how
 * much of it), so that a wrist turned over turns the skin of the whole forearm
 * a little, not that of the wrist all at once. {@link #skin} works them out from
 * the bones they lie between.
 */
public final class Skeleton {

    /** Where a bone's translation, rotation (a quaternion) and scale sit in its ten floats. */
    public static final int T = 0, R = 3, S = 7, STRIDE = 10;

    private final String[] names;
    private final int[] parents;
    /** The order to compose bones in: every parent before its children. */
    private final int[] order;
    private final float[] inverseBind;
    /** For a bone with no bone above it: the matrix of the nodes above it (the armature's own turn and scale). */
    private final float[][] base;
    private final float[] rest;
    private final int[] nodes;
    private final Map<String, Integer> byName = new HashMap<>();
    private final Map<Integer, Integer> byNode = new HashMap<>();

    private final float[] local = new float[16];
    /** How much farther some bones hang from the ones above them than the model has it (three numbers a bone), or null. */
    private final float[] hang;

    /**
     * A bone that takes a part, {@code share}, of the turn of {@code of} along {@code limb}: of the limb's own turn
     * ({@code of} is the limb) or of the hand's below it. {@code from}: how the turning bone lay on the one it is
     * counted from when the mesh was bound (3 x 3, by columns).
     */
    private record Roll(int bone, int limb, int of, float share, float[] from) {}

    private final Roll[] rolls;
    private final boolean[] rolled;

    public Skeleton(Gltf g, int skinIndex) {
        Gltf.Skin skin = g.skins.get(skinIndex);
        int n = skin.joints.length;
        names = new String[n];
        parents = new int[n];
        nodes = skin.joints.clone();
        inverseBind = skin.inverseBind.clone();
        base = new float[n][];
        rest = new float[n * STRIDE];
        for (int j = 0; j < n; j++) byNode.put(skin.joints[j], j);
        for (int j = 0; j < n; j++) {
            Gltf.Node node = g.nodes.get(skin.joints[j]);
            names[j] = node.name;
            byName.put(node.name, j);
            Integer p = node.parent < 0 ? null : byNode.get(node.parent);
            parents[j] = p == null ? -1 : p;
            if (parents[j] < 0) base[j] = node.parent < 0 ? M4.identity() : g.worldMatrix(node.parent);
            System.arraycopy(node.t, 0, rest, j * STRIDE + T, 3);
            System.arraycopy(node.r, 0, rest, j * STRIDE + R, 4);
            System.arraycopy(node.s, 0, rest, j * STRIDE + S, 3);
        }
        // parents first
        List<Integer> out = new ArrayList<>(n);
        boolean[] done = new boolean[n];
        while (out.size() < n) {
            int before = out.size();
            for (int j = 0; j < n; j++) {
                if (!done[j] && (parents[j] < 0 || done[parents[j]])) {
                    done[j] = true;
                    out.add(j);
                }
            }
            if (out.size() == before) throw new IllegalArgumentException("a skeleton whose bones loop");
        }
        order = out.stream().mapToInt(Integer::intValue).toArray();
        List<Roll> rl = new ArrayList<>();
        rolled = new boolean[n];
        for (int j = 0; j < n; j++) {
            if (!(g.nodes.get(skin.joints[j]).extras.get("roll") instanceof Map<?, ?> m)) continue;
            Integer limb = byName.get(String.valueOf(m.get("limb"))), of = byName.get(String.valueOf(m.get("of")));
            if (limb == null || of == null || !(m.get("share") instanceof Number share)) continue;
            int from = limb.equals(of) ? parents[limb] : limb;
            if (from < 0) continue;
            rl.add(new Roll(j, limb, of, share.floatValue(), between(from, of)));
            rolled[j] = true;
        }
        rolls = rl.toArray(Roll[]::new);
        hang = null;
    }

    private Skeleton(Skeleton s, float[] hang) {
        names = s.names;
        parents = s.parents;
        order = s.order;
        inverseBind = s.inverseBind;
        base = s.base;
        rest = s.rest;
        nodes = s.nodes;
        byName.putAll(s.byName);
        byNode.putAll(s.byNode);
        rolls = s.rolls;
        rolled = s.rolled;
        this.hang = hang;
    }

    /**
     * These bones, some of them farther from the ones above them: by {@code more} (by name: metres, along the axes of the bone above), as the
     * shoulders of someone broader are ({@link Form#hang}). Poses and clips are the same for both.
     */
    public Skeleton hung(Map<String, float[]> more) {
        if (more.isEmpty() && hang == null) return this;
        float[] h = null;
        for (Map.Entry<String, float[]> e : more.entrySet()) {
            Integer b = byName.get(e.getKey());
            if (b == null) continue;
            if (h == null) h = new float[names.length * 3];
            for (int k = 0; k < 3; k++) h[b * 3 + k] += e.getValue()[k];
        }
        return new Skeleton(this, h);
    }

    /** How bone {@code b} lay on bone {@code a} when the mesh was bound to them: a turn (3 x 3, by columns). */
    private float[] between(int a, int b) {
        float[] out = new float[9];
        for (int c = 0; c < 3; c++) {
            for (int r = 0; r < 3; r++) {
                for (int k = 0; k < 3; k++) out[c * 3 + r] += inverseBind[a * 16 + k * 4 + r] * inverseBind[b * 16 + k * 4 + c];
            }
        }
        return out;
    }

    /** The bones between: each turned as far as its share of a turn along its limb. */
    private void roll(float[] world, float[] skin) {
        for (Roll r : rolls) {
            boolean own = r.limb == r.of;
            int from = (own ? parents[r.limb] : r.limb) * 16, of = r.of * 16, limb = r.limb * 16, to = r.bone * 16;
            // how the bone that turns lies on the other now: a = from' of; and of that what is not as it was bound: a turn d, of
            // which only what is about the limb's own line (y) counts: its quaternion's y and w
            float d00 = 0, d11 = 0, d22 = 0, d02 = 0, d20 = 0;
            float[] q = r.from;
            for (int k = 0; k < 3; k++) {
                // (own: d = from-bound' a, else d = a from-bound')
                float a0k, a1k, a2k;
                if (own) {
                    d00 += q[k] * dot(world, from, k, of, 0);
                    d11 += q[3 + k] * dot(world, from, k, of, 1);
                    d22 += q[6 + k] * dot(world, from, k, of, 2);
                    d02 += q[k] * dot(world, from, k, of, 2);
                    d20 += q[6 + k] * dot(world, from, k, of, 0);
                } else {
                    a0k = dot(world, from, 0, of, k);
                    a1k = dot(world, from, 1, of, k);
                    a2k = dot(world, from, 2, of, k);
                    d00 += a0k * q[k * 3];
                    d11 += a1k * q[k * 3 + 1];
                    d22 += a2k * q[k * 3 + 2];
                    d02 += a0k * q[k * 3 + 2];
                    d20 += a2k * q[k * 3];
                }
            }
            double w = Math.sqrt(Math.max(0, 1 + d00 + d11 + d22)) / 2;
            double y = w > 1e-4 ? (d02 - d20) / (4 * w) : 1;
            double turn = 2 * Math.atan2(y, w);
            if (turn > Math.PI) turn -= 2 * Math.PI;
            if (turn < -Math.PI) turn += 2 * Math.PI;
            double by = own ? turn * (r.share - 1) : turn * r.share;
            float c = (float) Math.cos(by), s = (float) Math.sin(by);
            for (int k = 0; k < 3; k++) {
                float x = world[limb + k], z = world[limb + 8 + k];
                world[to + k] = x * c - z * s;
                world[to + 4 + k] = world[limb + 4 + k];
                world[to + 8 + k] = x * s + z * c;
                world[to + 12 + k] = world[limb + 12 + k];
            }
            world[to + 3] = world[to + 7] = world[to + 11] = 0;
            world[to + 15] = 1;
            M4.mul(world, to, inverseBind, to, skin, to);
        }
    }

    /** Column {@code i} of the matrix at {@code a} along column {@code j} of the one at {@code b}. */
    private static float dot(float[] m, int a, int i, int b, int j) {
        return m[a + i * 4] * m[b + j * 4] + m[a + i * 4 + 1] * m[b + j * 4 + 1] + m[a + i * 4 + 2] * m[b + j * 4 + 2];
    }

    public int size() {
        return names.length;
    }

    public String name(int bone) {
        return names[bone];
    }

    public int parent(int bone) {
        return parents[bone];
    }

    /** The bone named {@code name} (or ending in it, as {@code "Head"} finds {@code "mixamorig:Head"}), or -1. */
    public int bone(String name) {
        Integer b = byName.get(name);
        if (b != null) return b;
        for (int j = 0; j < names.length; j++) if (names[j].endsWith(":" + name)) return j;
        return -1;
    }

    /** The bone that node {@code node} of the model is, or -1. */
    public int boneOfNode(int node) {
        Integer b = byNode.get(node);
        return b == null ? -1 : b;
    }

    public int node(int bone) {
        return nodes[bone];
    }

    /** A new pose: the rest pose. */
    public float[] newPose() {
        return rest.clone();
    }

    /** Put the rest pose into {@code pose}. */
    public void rest(float[] pose) {
        System.arraycopy(rest, 0, pose, 0, rest.length);
    }

    public float[] restPose() {
        return rest;
    }

    /**
     * Pose to matrices: each bone's matrix in the model's space into {@code
     * world} (16 floats a bone), and what the shader wants - that times the
     * inverse bind matrix - into {@code skin}.
     */
    public void skin(float[] pose, float[] world, float[] skin) {
        for (int j : order) {
            if (rolled[j]) continue;
            int o = j * STRIDE;
            M4.fromTRS(pose, o + T, pose, o + R, pose, o + S, local, 0);
            if (hang != null) for (int k = 0; k < 3; k++) local[12 + k] += hang[j * 3 + k];
            int p = parents[j];
            if (p >= 0) M4.mul(world, p * 16, local, 0, world, j * 16);
            else M4.mul(base[j], 0, local, 0, world, j * 16);
            M4.mul(world, j * 16, inverseBind, j * 16, skin, j * 16);
        }
        roll(world, skin);
    }

    /** Bone {@code b}'s own matrix {@code local}, on the bone above it, with how much farther it hangs added. */
    public void hangs(int b, float[] local) {
        if (hang != null) for (int k = 0; k < 3; k++) local[12 + k] += hang[b * 3 + k];
    }

    /** Each bone's inverse bind matrix, 16 floats a bone (not to be changed). */
    public float[] inverseBind() {
        return inverseBind;
    }

    // ------------------------------------------------------------------ poses

    /** {@code a} toward {@code b} by {@code w}, into {@code out} (may be {@code a}). */
    public static void blend(float[] a, float[] b, float w, float[] out) {
        if (w <= 0) {
            if (out != a) System.arraycopy(a, 0, out, 0, a.length);
            return;
        }
        if (w >= 1) {
            if (out != b) System.arraycopy(b, 0, out, 0, b.length);
            return;
        }
        float v = 1 - w;
        for (int o = 0; o < a.length; o += STRIDE) {
            out[o] = a[o] * v + b[o] * w;
            out[o + 1] = a[o + 1] * v + b[o + 1] * w;
            out[o + 2] = a[o + 2] * v + b[o + 2] * w;
            M4.nlerp(a, o + R, b, o + R, w, out, o + R);
            out[o + S] = a[o + S] * v + b[o + S] * w;
            out[o + S + 1] = a[o + S + 1] * v + b[o + S + 1] * w;
            out[o + S + 2] = a[o + S + 2] * v + b[o + S + 2] * w;
        }
    }

    /** As {@link #blend}, but only the bones {@code mask} says (true), by {@code w}. */
    public static void blend(float[] a, float[] b, float w, boolean[] mask, float[] out) {
        float v = 1 - w;
        for (int j = 0, o = 0; o < a.length; j++, o += STRIDE) {
            if (!mask[j]) {
                if (out != a) System.arraycopy(a, o, out, o, STRIDE);
                continue;
            }
            out[o] = a[o] * v + b[o] * w;
            out[o + 1] = a[o + 1] * v + b[o + 1] * w;
            out[o + 2] = a[o + 2] * v + b[o + 2] * w;
            M4.nlerp(a, o + R, b, o + R, w, out, o + R);
            out[o + S] = a[o + S] * v + b[o + S] * w;
            out[o + S + 1] = a[o + S + 1] * v + b[o + S + 1] * w;
            out[o + S + 2] = a[o + S + 2] * v + b[o + S + 2] * w;
        }
    }

    /** Which bones are {@code root} and everything below it. */
    public boolean[] below(int root) {
        boolean[] m = new boolean[names.length];
        if (root < 0) return m;
        for (int j : order) m[j] = j == root || (parents[j] >= 0 && m[parents[j]]);
        return m;
    }
}
