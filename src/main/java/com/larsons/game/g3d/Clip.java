package com.larsons.game.g3d;

/**
 * One animation (a walk, a wave) for one {@link Skeleton}, resampled at load
 * to a steady rate so that playing it is an index and a blend between two
 * frames - for every bone of 16 players, 120 times a second.
 *
 * <p>A bone the animation leaves still keeps no frames: it holds whatever the
 * pose had (the rest, or the clip underneath).
 *
 * <p>A clip may move a face, too: how far each of its shapes is on, frame by
 * frame ({@link #shapes}, {@link #shape}).
 */
public final class Clip {

    /** Frames a second the clips are resampled at (the models are animated at 30). */
    public static final float RATE = 30;

    public final String name;
    /** Seconds, start to end. */
    public final float duration;
    private final int frames;
    /** Per bone: frames x 10 floats (see {@link Skeleton}), or null where nothing moves. */
    private final float[][] data;
    /** The shapes it moves, by name ({@code smile}), and frames x as many numbers. */
    public final java.util.List<String> shapes;
    private final float[] shape;

    private Clip(String name, float duration, int frames, float[][] data, java.util.List<String> shapes, float[] shape) {
        this.name = name;
        this.duration = duration;
        this.frames = frames;
        this.data = data;
        this.shapes = shapes;
        this.shape = shape;
    }

    /** Animation {@code a} of model {@code g}, for skeleton {@code sk}. */
    public static Clip of(Gltf g, Gltf.Animation a, Skeleton sk) {
        float duration = Math.max(a.duration, 1 / RATE);
        int frames = Math.max(2, Math.round(duration * RATE) + 1);
        float[][] data = new float[sk.size()][];
        float[] rest = sk.restPose();
        float[] tmp = new float[4];
        java.util.List<String> shapes = java.util.List.of();
        float[] shape = null;
        for (Gltf.Channel ch : a.channels) {
            if (ch.path.equals("weights")) {
                int mesh = ch.node < 0 ? -1 : g.nodes.get(ch.node).mesh;
                if (mesh < 0 || shape != null || ch.times.length == 0) continue;
                int each = ch.values.length / ch.times.length;
                shapes = java.util.List.copyOf(g.meshes.get(mesh).targetNames);
                if (each != shapes.size() || each == 0) {
                    shapes = java.util.List.of();
                    continue;
                }
                shape = new float[frames * each];
                float[] row = new float[each];
                for (int f = 0; f < frames; f++) {
                    sample(ch, Math.min(f / RATE, duration), each, row, false);
                    System.arraycopy(row, 0, shape, f * each, each);
                }
                continue;
            }
            int bone = sk.boneOfNode(ch.node);
            if (bone < 0) continue;
            float[] d = data[bone];
            if (d == null) {
                d = data[bone] = new float[frames * Skeleton.STRIDE];
                for (int f = 0; f < frames; f++) {
                    System.arraycopy(rest, bone * Skeleton.STRIDE, d, f * Skeleton.STRIDE, Skeleton.STRIDE);
                }
            }
            int n = ch.path.equals("rotation") ? 4 : 3;
            int at = ch.path.equals("translation") ? Skeleton.T : ch.path.equals("rotation") ? Skeleton.R : Skeleton.S;
            for (int f = 0; f < frames; f++) {
                sample(ch, Math.min(f / RATE, duration), n, tmp, n == 4);
                System.arraycopy(tmp, 0, d, f * Skeleton.STRIDE + at, n);
            }
        }
        // a bone keyed but never moving is the same as one not keyed: drop its frames, keep its value as rest
        for (int b = 0; b < data.length; b++) {
            float[] d = data[b];
            if (d == null) continue;
            boolean still = true;
            for (int f = 1; f < frames && still; f++) {
                for (int k = 0; k < Skeleton.STRIDE; k++) {
                    if (Math.abs(d[f * Skeleton.STRIDE + k] - d[k]) > 1e-5f) {
                        still = false;
                        break;
                    }
                }
            }
            if (still) {
                boolean atRest = true;
                for (int k = 0; k < Skeleton.STRIDE; k++) {
                    if (Math.abs(d[k] - rest[b * Skeleton.STRIDE + k]) > 1e-5f) atRest = false;
                }
                if (atRest) data[b] = null;
                else data[b] = java.util.Arrays.copyOf(d, Skeleton.STRIDE * 2);   // one held value (twice, for sampling)
            }
        }
        return new Clip(a.name, duration, frames, data, shapes, shape);
    }

    /** Channel {@code ch} at time {@code t} into {@code out} ({@code n} values; {@code turn}: they are a quaternion). */
    private static void sample(Gltf.Channel ch, float t, int n, float[] out, boolean turn) {
        float[] times = ch.times, v = ch.values;
        boolean cubic = ch.interpolation.equals("CUBICSPLINE");
        int stride = cubic ? n * 3 : n, mid = cubic ? n : 0;
        int last = times.length - 1;
        if (t <= times[0] || last == 0) {
            System.arraycopy(v, mid, out, 0, n);
            return;
        }
        if (t >= times[last]) {
            System.arraycopy(v, last * stride + mid, out, 0, n);
            return;
        }
        int lo = 0, hi = last;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (times[m] <= t) lo = m;
            else hi = m;
        }
        float span = times[hi] - times[lo];
        float u = span <= 0 ? 0 : (t - times[lo]) / span;
        if (ch.interpolation.equals("STEP")) {
            System.arraycopy(v, lo * stride + mid, out, 0, n);
        } else if (cubic) {
            float u2 = u * u, u3 = u2 * u;
            float h00 = 2 * u3 - 3 * u2 + 1, h10 = u3 - 2 * u2 + u, h01 = -2 * u3 + 3 * u2, h11 = u3 - u2;
            for (int c = 0; c < n; c++) {
                float p0 = v[lo * stride + n + c], m0 = v[lo * stride + 2 * n + c] * span;
                float p1 = v[hi * stride + n + c], m1 = v[hi * stride + c] * span;
                out[c] = h00 * p0 + h10 * m0 + h01 * p1 + h11 * m1;
            }
            if (turn) M4.normalizeQ(out, 0);
        } else if (turn) {
            M4.slerp(v, lo * 4, v, hi * 4, u, out, 0);
        } else {
            for (int c = 0; c < n; c++) out[c] = v[lo * n + c] * (1 - u) + v[hi * n + c] * u;
        }
    }

    /**
     * This clip at {@code time} seconds (wrapped round when {@code loop}),
     * over {@code pose}: the bones it moves are set, the rest left as they are.
     */
    public void sample(float time, boolean loop, float[] pose) {
        float t;
        if (loop) {
            t = time % duration;
            if (t < 0) t += duration;
        } else {
            t = Math.max(0, Math.min(duration, time));
        }
        float x = t * RATE;
        int f0 = Math.min(frames - 1, (int) x);
        int f1 = Math.min(frames - 1, f0 + 1);
        float u = x - f0;
        if (loop && f0 == frames - 1) {
            f1 = 0;
        }
        for (int b = 0; b < data.length; b++) {
            float[] d = data[b];
            if (d == null) continue;
            int o = b * Skeleton.STRIDE;
            if (d.length == Skeleton.STRIDE * 2) {
                System.arraycopy(d, 0, pose, o, Skeleton.STRIDE);
                continue;
            }
            int a = f0 * Skeleton.STRIDE, c = f1 * Skeleton.STRIDE;
            float v = 1 - u;
            pose[o] = d[a] * v + d[c] * u;
            pose[o + 1] = d[a + 1] * v + d[c + 1] * u;
            pose[o + 2] = d[a + 2] * v + d[c + 2] * u;
            M4.nlerp(d, a + Skeleton.R, d, c + Skeleton.R, u, pose, o + Skeleton.R);
            pose[o + 7] = d[a + 7] * v + d[c + 7] * u;
            pose[o + 8] = d[a + 8] * v + d[c + 8] * u;
            pose[o + 9] = d[a + 9] * v + d[c + 9] * u;
        }
    }

    /** How far on each of {@link #shapes} is at {@code time} seconds (wrapped round when {@code loop}), into {@code out}; false: this clip has no face. */
    public boolean shape(float time, boolean loop, float[] out) {
        if (shape == null) return false;
        float t = loop ? time % duration : Math.max(0, Math.min(duration, time));
        if (t < 0) t += duration;
        float x = t * RATE;
        int f0 = Math.min(frames - 1, (int) x), f1 = f0 == frames - 1 ? loop ? 0 : f0 : f0 + 1, n = shapes.size();
        float u = x - f0;
        for (int k = 0; k < n; k++) out[k] = shape[f0 * n + k] * (1 - u) + shape[f1 * n + k] * u;
        return true;
    }

    /** Whether this clip moves bone {@code b}. */
    public boolean moves(int b) {
        return data[b] != null;
    }

    /**
     * The height of bone {@code b}'s position (translation y, in its parent's
     * space) at each frame: what tells where a jump leaves the ground.
     */
    public float[] track(int b, int component) {
        float[] out = new float[frames];
        float[] d = data[b];
        for (int f = 0; f < frames; f++) {
            out[f] = d == null ? Float.NaN : d.length == Skeleton.STRIDE * 2 ? d[component]
                    : d[f * Skeleton.STRIDE + component];
        }
        return out;
    }

    public int frames() {
        return frames;
    }
}
