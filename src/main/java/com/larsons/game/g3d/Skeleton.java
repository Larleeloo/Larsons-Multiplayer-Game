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
            int o = j * STRIDE;
            M4.fromTRS(pose, o + T, pose, o + R, pose, o + S, local, 0);
            int p = parents[j];
            if (p >= 0) M4.mul(world, p * 16, local, 0, world, j * 16);
            else M4.mul(base[j], 0, local, 0, world, j * 16);
            M4.mul(world, j * 16, inverseBind, j * 16, skin, j * 16);
        }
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
