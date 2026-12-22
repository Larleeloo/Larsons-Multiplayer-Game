package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Skeleton;

/**
 * Standing, walking, running and sprinting as one: the clip on either side of a speed, blended, and all of them at one
 * place in the step, so that the feet stay together while one goes over into the next.
 */
final class Gait {

    /** The place in the step, 0 to 1. */
    double phase;
    private final float[] a, b;

    Gait(Skeleton sk) {
        a = sk.newPose();
        b = sk.newPose();
    }

    /**
     * {@code dt} seconds on at {@code speed}, into {@code pose}: {@code rest} (at {@code restTime}) at no speed, then each of
     * {@code gaits} at its own of {@code speeds}. The step goes on as fast as the feet must; {@code backward}: the other way.
     */
    void play(double dt, double speed, boolean backward, Clip rest, double restTime, Clip[] gaits, double[] speeds, float[] pose) {
        int i = 0;
        while (i < gaits.length - 1 && speed > speeds[i]) i++;
        // (rest, gait 0) below the first speed, else (gait i-1, gait i)
        Clip lo = i == 0 ? null : gaits[i - 1], hi = gaits[i];
        double vLo = i == 0 ? 0 : speeds[i - 1], vHi = speeds[i];
        double t = Math.max(0, Math.min(1, (speed - vLo) / Math.max(1e-6, vHi - vLo)));
        if (hi == null) {
            if (rest != null) rest.sample((float) restTime, true, pose);
            return;
        }
        // the cycle's pace: the gaits' own, scaled to the speed they are played at
        double durLo = lo == null ? hi.duration : lo.duration;
        double cycle = durLo + (hi.duration - durLo) * t;
        double natural = lo == null ? vHi : vLo + (vHi - vLo) * t;
        double pace = lo == null ? Math.max(0.35, Math.min(1, speed / vHi)) : Math.max(0.6, Math.min(1.6, speed / natural));
        phase += (backward ? -1 : 1) * dt / Math.max(0.1, cycle) * pace;
        phase -= Math.floor(phase);
        hi.sample((float) (phase * hi.duration), true, b);
        if (lo == null) {
            if (rest != null) {
                rest.sample((float) restTime, true, a);
                Skeleton.blend(a, b, (float) (t * t * (3 - 2 * t)), pose);
            } else {
                System.arraycopy(b, 0, pose, 0, b.length);
            }
        } else {
            lo.sample((float) (phase * lo.duration), true, a);
            Skeleton.blend(a, b, (float) t, pose);
        }
    }
}
