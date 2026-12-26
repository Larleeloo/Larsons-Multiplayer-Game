package com.larsons.game.g3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * What a character's shape hangs on: a mesh nobody sees (the node named {@code cage}) with a corner for every place
 * of the body and face, and for each slider of the wardrobe two sets of ways its corners go, one for all the way
 * down ({@code waist-}) and one for all the way up ({@code waist+}).
 *
 * <p>Everything drawn - skin, clothes, hair, a hat - says of each of its own corners which of the cage's it hangs on
 * ({@link Gltf.Primitive#cage}). So a slider is known in one place only, and a new garment need not know of any: it
 * goes where the body under it goes. What lies over the skin hangs on the cage as smoothed, so that a muscle's edge
 * does not show through a coat. {@link Form} is what comes of it for one player.
 */
public final class Cage {

    /** The node that is one. */
    public static final String NODE = "cage";
    /** How often the ways are averaged with their neighbours' for what lies over the skin. */
    private static final int SMOOTHING = 4;

    /** One end of a slider: the corners it moves and how far, and the bones it lets hang farther from the one above (by name). */
    record Way(int[] corners, float[] by, Map<String, float[]> hang) {}

    /** How many corners it has. */
    public final int size;
    final float[] at, facing;
    private final int[] triangles;
    private final Map<String, Way> ways = new LinkedHashMap<>();
    /** Its neighbours: those of corner i are next[first[i]] to next[first[i + 1]]. */
    private final int[] first, next;
    final int[] lid;
    final float[] shut;
    /** The sliders it knows, by name ({@code waist}). */
    public final List<String> sliders;

    private Cage(Gltf.Primitive p, List<String> names, Map<String, Object> hang) {
        size = p.vertexCount;
        at = p.positions;
        triangles = p.indices;
        lid = p.lid;
        shut = p.shut;
        List<String> known = new ArrayList<>();
        for (int t = 0; t < p.targetPositions.length && t < names.size(); t++) {
            float[] d = p.targetPositions[t];
            int n = 0;
            for (int i = 0; i < size; i++) if (d[i * 3] != 0 || d[i * 3 + 1] != 0 || d[i * 3 + 2] != 0) n++;
            int[] c = new int[n];
            float[] by = new float[n * 3];
            for (int i = 0, k = 0; i < size; i++) {
                if (d[i * 3] == 0 && d[i * 3 + 1] == 0 && d[i * 3 + 2] == 0) continue;
                c[k] = i;
                System.arraycopy(d, i * 3, by, k++ * 3, 3);
            }
            Map<String, float[]> far = new LinkedHashMap<>();
            if (hang.get(names.get(t)) instanceof Map<?, ?> m) {
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (!(e.getValue() instanceof List<?> l) || l.size() != 3) continue;
                    float[] v = new float[3];
                    for (int k = 0; k < 3; k++) v[k] = ((Number) l.get(k)).floatValue();
                    far.put(String.valueOf(e.getKey()), v);
                }
            }
            ways.put(names.get(t), new Way(c, by, far));
            String slider = names.get(t).substring(0, names.get(t).length() - 1);
            if (!known.contains(slider)) known.add(slider);
        }
        sliders = List.copyOf(known);
        // who is next to whom
        int[] count = new int[size + 1];
        for (int t = 0; t < triangles.length; t++) count[triangles[t] + 1] += 2;
        for (int i = 0; i < size; i++) count[i + 1] += count[i];
        first = count;
        next = new int[first[size]];
        int[] put = java.util.Arrays.copyOf(first, size);
        for (int t = 0; t + 2 < triangles.length; t += 3) {
            for (int k = 0; k < 3; k++) {
                int a = triangles[t + k];
                next[put[a]++] = triangles[t + (k + 1) % 3];
                next[put[a]++] = triangles[t + (k + 2) % 3];
            }
        }
        facing = facing(at);
    }

    /** The cage of {@code g}, or null: it has none. What it was read from is let go. */
    static Cage of(Gltf g) {
        for (Gltf.Node n : g.nodes) {
            if (!n.name.equals(NODE) || n.mesh < 0 || !n.extras.containsKey(NODE)) continue;
            Gltf.Mesh m = g.meshes.get(n.mesh);
            if (m.primitives.isEmpty()) continue;
            Gltf.Primitive p = m.primitives.get(0);
            Map<String, Object> hang = Map.of();
            if (n.extras.get("hang") instanceof Map<?, ?> h) {
                hang = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : h.entrySet()) hang.put(String.valueOf(e.getKey()), e.getValue());
            }
            Cage c = new Cage(p, m.targetNames, hang);
            p.targetPositions = new float[0][];
            p.targetNormals = new float[0][];
            return c;
        }
        return null;
    }

    /** The way each corner faces, with its corners at {@code v}. */
    float[] facing(float[] v) {
        float[] n = new float[v.length];
        for (int t = 0; t + 2 < triangles.length; t += 3) {
            int a = triangles[t] * 3, b = triangles[t + 1] * 3, c = triangles[t + 2] * 3;
            float ux = v[b] - v[a], uy = v[b + 1] - v[a + 1], uz = v[b + 2] - v[a + 2];
            float wx = v[c] - v[a], wy = v[c + 1] - v[a + 1], wz = v[c + 2] - v[a + 2];
            float x = uy * wz - uz * wy, y = uz * wx - ux * wz, z = ux * wy - uy * wx;
            for (int k = 0; k < 3; k++) {
                int i = triangles[t + k] * 3;
                n[i] += x;
                n[i + 1] += y;
                n[i + 2] += z;
            }
        }
        for (int i = 0; i < n.length; i += 3) {
            float l = (float) Math.sqrt(n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2]);
            if (l > 1e-20f) {
                n[i] /= l;
                n[i + 1] /= l;
                n[i + 2] /= l;
            } else {
                n[i + 1] = 1;
            }
        }
        return n;
    }

    /** How far each corner goes with the sliders as {@code at} says (-1 to 1 each; 0: as it was made); null: nowhere. */
    float[] sum(ToDoubleFunction<String> at, Map<String, float[]> hang) {
        float[] out = null;
        for (String s : sliders) {
            double v = at.applyAsDouble(s);
            if (Math.abs(v) < 1e-3) continue;
            Way w = ways.get(s + (v < 0 ? "-" : "+"));
            if (w == null) continue;
            if (out == null) out = new float[size * 3];
            float k = (float) Math.abs(v);
            for (int i = 0; i < w.corners.length; i++) {
                int o = w.corners[i] * 3;
                out[o] += k * w.by[i * 3];
                out[o + 1] += k * w.by[i * 3 + 1];
                out[o + 2] += k * w.by[i * 3 + 2];
            }
            for (Map.Entry<String, float[]> e : w.hang.entrySet()) {
                float[] h = hang.computeIfAbsent(e.getKey(), x -> new float[3]);
                for (int c = 0; c < 3; c++) h[c] += k * e.getValue()[c];
            }
        }
        return out;
    }

    /** {@code d} (three numbers a corner) as what lies over the skin takes it: without its small ups and downs. */
    float[] smoothed(float[] d) {
        float[] a = d.clone(), b = new float[d.length];
        for (int pass = 0; pass < SMOOTHING; pass++) {
            for (int i = 0; i < size; i++) {
                int from = first[i], to = first[i + 1];
                if (from == to) {
                    System.arraycopy(a, i * 3, b, i * 3, 3);
                    continue;
                }
                float x = 0, y = 0, z = 0;
                for (int k = from; k < to; k++) {
                    int o = next[k] * 3;
                    x += a[o];
                    y += a[o + 1];
                    z += a[o + 2];
                }
                float w = 0.5f / (to - from);
                b[i * 3] = 0.5f * a[i * 3] + w * x;
                b[i * 3 + 1] = 0.5f * a[i * 3 + 1] + w * y;
                b[i * 3 + 2] = 0.5f * a[i * 3 + 2] + w * z;
            }
            float[] t = a;
            a = b;
            b = t;
        }
        return a;
    }
}
