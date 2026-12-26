package com.larsons.game.g3d;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Which of a part's shapes (its morph targets) are blended in, and how far each is on: the shaders take only so many
 * at once, so the strongest.
 */
public record Blend(int[] shapes, float[] by) {

    /** Of the shapes {@code names} those that {@code how} says are on, the {@code most} strongest; null: none is. */
    public static Blend of(List<String> names, ToDoubleFunction<String> how, int most) {
        int[] on = null;
        float[] by = null;
        int n = 0;
        for (int t = 0; t < names.size(); t++) {
            float w = (float) how.applyAsDouble(names.get(t));
            if (Math.abs(w) < 1e-3f) continue;
            if (on == null) {
                on = new int[most];
                by = new float[most];
            }
            if (n < most) {
                on[n] = t;
                by[n++] = w;
                continue;
            }
            int least = 0;
            for (int k = 1; k < most; k++) if (Math.abs(by[k]) < Math.abs(by[least])) least = k;
            if (Math.abs(by[least]) < Math.abs(w)) {
                on[least] = t;
                by[least] = w;
            }
        }
        if (on == null) return null;
        return n == most ? new Blend(on, by) : new Blend(java.util.Arrays.copyOf(on, n), java.util.Arrays.copyOf(by, n));
    }
}
