package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Skeleton;

import java.util.ArrayList;
import java.util.List;

/**
 * What hangs from a body and swings: the skirts of a coat, hair, the ends of a shroud. Each strand is a row of bones that no
 * clip moves; it falls, is dragged along, is stirred by the wind, slides off the legs, and a little of it always wants back to
 * where the body would have it. Worked out in the room, after the body stands in its pose.
 */
final class Rags {

    /** Something round that it cannot go through: from one bone's joint to another's, metres thick; where the two are in the room. */
    private record Round(int from, int to, double wide, double[] a, double[] b) {}

    private static final class Strand {
        final int[] bones;
        final double[] long_;
        /** The ends of its bones in the room, now, a moment ago, and where the body would have them; the first is where it hangs. */
        final double[][] at, was, goes;
        final double stiff;

        Strand(int[] bones, double[] lengths, double stiff) {
            this.bones = bones;
            this.long_ = lengths;
            this.stiff = stiff;
            at = new double[bones.length + 1][3];
            was = new double[bones.length + 1][3];
            goes = new double[bones.length + 1][3];
        }
    }

    private static final double STEP = 1 / 90.0;

    /** Two strands side by side in one cloth, and how far apart their joints are, the first where they hang. */
    private record Beside(Strand one, Strand other, double[] apart) {}

    private final List<Strand> strands = new ArrayList<>();
    private final List<Beside> cloth = new ArrayList<>();
    private final List<Round> rounds = new ArrayList<>();
    private boolean placed;
    private double left, time;
    /** How strongly it falls, and how much of its swing it keeps in a second. */
    double heavy = 9.8, keeps = 0.12;
    /** The wind on it, metres a second a second. */
    double wind = 0.9;
    /** How much of the way the body goes is taken from it: at 1 it hangs as if the body stood still. */
    double spared = 0;
    /** How much it wants to be where the body would have it, times what each strand was given. */
    double wants = 1;
    /** What blows it one way, metres a second a second. */
    final double[] blows = new double[3];

    /** {@code firsts}: the bones that the strands begin with. {@code last}: how long the last bone of each is. */
    Rags(Skeleton sk, String[] firsts, double[] last, double[] stiff) {
        float[] world = new float[sk.size() * 16];
        sk.skin(sk.newPose(), world, new float[world.length]);
        for (int f = 0; f < firsts.length; f++) {
            List<Integer> row = new ArrayList<>();
            for (int b = sk.bone(firsts[f]); b >= 0; ) {
                row.add(b);
                int next = -1;
                for (int j = 0; j < sk.size() && next < 0; j++) if (sk.parent(j) == b) next = j;
                b = next;
            }
            if (row.isEmpty()) continue;
            double[] lengths = new double[row.size()];
            for (int i = 0; i < lengths.length; i++) {
                if (i == lengths.length - 1) {
                    lengths[i] = last[f];
                    continue;
                }
                int a = row.get(i) * 16 + 12, b = row.get(i + 1) * 16 + 12;
                lengths[i] = Math.sqrt(sq(world[a] - world[b]) + sq(world[a + 1] - world[b + 1]) + sq(world[a + 2] - world[b + 2]));
            }
            strands.add(new Strand(row.stream().mapToInt(Integer::intValue).toArray(), lengths, stiff[f]));
        }
    }

    /** It slides off this too. */
    Rags off(int from, int to, double wide) {
        if (from >= 0 && to >= 0) rounds.add(new Round(from, to, wide, new double[3], new double[3]));
        return this;
    }

    /** It hangs somewhere else all at once: still, as the body would have it. */
    void anew() {
        placed = false;
    }

    /** The strands {@code from} to {@code to} (as they were given) hang round a body in one cloth: beside each other they stay about as far apart as they are at rest. */
    void ring(int from, int to, Skeleton sk) {
        float[] world = new float[sk.size() * 16];
        sk.skin(sk.newPose(), world, new float[world.length]);
        for (int f = from; f <= to; f++) {
            Strand a = strands.get(f), b = strands.get(f == to ? from : f + 1);
            double[] apart = new double[Math.min(a.at.length, b.at.length)];
            for (int i = 0; i < apart.length; i++) {
                double[] p = end(a, i, world), q = end(b, i, world);
                apart[i] = Math.sqrt(sq(p[0] - q[0]) + sq(p[1] - q[1]) + sq(p[2] - q[2]));
            }
            cloth.add(new Beside(a, b, apart));
        }
    }

    /** Where joint {@code i} of a strand is as the bones {@code all} stand. */
    private static double[] end(Strand s, int i, float[] all) {
        int n = s.bones.length, o = s.bones[Math.min(i, n - 1)] * 16;
        double out = i == n ? s.long_[n - 1] : 0;
        return new double[]{all[o + 12] + all[o + 4] * out, all[o + 13] + all[o + 5] * out, all[o + 14] + all[o + 6] * out};
    }

    /**
     * {@code dt} seconds on. {@code all}: every bone in the body's own space ({@link Skeleton#skin}); {@code skin}: what the
     * card gets, in which its own bones are then put right; {@code stands}: where the body is in the room; {@code ground}: how
     * high the ground is there.
     */
    void update(double dt, float[] all, float[] skin, float[] stands, double ground) {
        time += dt;
        left = Math.min(0.08, left + dt);
        int steps = (int) (left / STEP);
        left -= steps * STEP;
        double keep = Math.pow(keeps, STEP);
        for (Strand s : strands) {
            for (int i = 0; i < s.at.length; i++) {
                double[] p = end(s, i, all);
                room(stands, p[0], p[1], p[2], s.goes[i]);
                if (!placed) for (int k = 0; k < 3; k++) s.at[i][k] = s.was[i][k] = s.goes[i][k];
            }
        }
        for (Round r : rounds) {
            int u = r.from * 16 + 12, d = r.to * 16 + 12;
            room(stands, all[u], all[u + 1], all[u + 2], r.a);
            room(stands, all[d], all[d + 1], all[d + 2], r.b);
        }
        for (int q = 1; q <= steps; q++) {
            for (Strand s : strands) swings(s, 1.0 / (steps - q + 1), keep);
            for (int again = 0; again < 2; again++) {
                for (Beside b : cloth) together(b);
                for (Strand s : strands) hangs(s, ground);
            }
        }
        for (Strand s : strands) {
            System.arraycopy(s.goes[0], 0, s.at[0], 0, 3);
            // and the bones as it hangs: each turned from where the body would have it onto where it is
            double[] turned = {0, 0, 0, 1};
            for (int i = 0; i < s.bones.length; i++) {
                double[] rest = {s.goes[i + 1][0] - s.goes[i][0], s.goes[i + 1][1] - s.goes[i][1], s.goes[i + 1][2] - s.goes[i][2]};
                rest = Limbs.rotate(turned, rest[0], rest[1], rest[2], new double[3]);
                double[] now = {s.at[i + 1][0] - s.at[i][0], s.at[i + 1][1] - s.at[i][1], s.at[i + 1][2] - s.at[i][2]};
                turned = Limbs.then(turned, Limbs.onto(rest[0], rest[1], rest[2], now[0], now[1], now[2]));
                place(stands, turned, s.goes[i], s.at[i], all, skin, s.bones[i] * 16);
            }
        }
        placed = true;
    }

    /** One step on, each joint for itself; what the strand hangs from goes the share {@code far} of the way it still has to. */
    private void swings(Strand s, double far, double keep) {
        for (int k = 0; k < 3; k++) {
            double goes = (s.goes[0][k] - s.at[0][k]) * far;
            s.at[0][k] += goes;
            for (int i = 1; i < s.at.length; i++) {
                s.at[i][k] += goes * spared;
                s.was[i][k] += goes * spared;
            }
        }
        double w = wind * (0.6 + 0.4 * Math.sin(time * 1.1 + s.at[0][0] * 0.6));
        int n = s.bones.length;
        for (int i = 1; i <= n; i++) {
            double[] p = s.at[i], o = s.was[i];
            double gust = w * i / n, went = 0;
            for (int k = 0; k < 3; k++) {
                double v = (p[k] - o[k]) * keep, pull = (s.goes[i][k] - p[k]) * s.stiff * wants / i;
                o[k] = p[k];
                double push = k == 1 ? -heavy : gust * Math.sin(time * (2.3 + k) + s.at[0][2 - k] * 1.7 + i);
                p[k] += v + (pull + push + blows[k] * i / n) * STEP * STEP;
                went += sq(p[k] - o[k]);
            }
            // (however hard it is pulled it does not whip)
            double most = 14 * STEP, l = Math.sqrt(went);
            if (l > most) for (int k = 0; k < 3; k++) p[k] = o[k] + (p[k] - o[k]) * most / l;
        }
    }

    /** Off what is round, off the ground, and each joint as far from the one above it as the bone between them is long. */
    private void hangs(Strand s, double ground) {
        double[] way = new double[3];
        for (int i = 1; i < s.at.length; i++) {
            double[] p = s.at[i], h = s.at[i - 1];
            for (Round r : rounds) aside(p, r.a, r.b, r.wide);
            if (p[1] < ground + 0.025) {
                p[1] = ground + 0.025;
                for (int k = 0; k < 3; k += 2) p[k] = s.was[i][k] + (p[k] - s.was[i][k]) * 0.6;
            }
            double l = 0;
            for (int k = 0; k < 3; k++) l += sq(way[k] = p[k] - h[k]);
            l = Math.max(1e-6, Math.sqrt(l));
            for (int k = 0; k < 3; k++) p[k] = h[k] + way[k] * s.long_[i - 1] / l;
        }
    }

    /** What is one cloth neither tears apart nor folds up: its joints side by side, a little nearer or farther than they are at rest. */
    private static void together(Beside b) {
        for (int i = 1; i < b.apart.length; i++) {
            double[] p = b.one.at[i], q = b.other.at[i];
            double l = Math.sqrt(sq(p[0] - q[0]) + sq(p[1] - q[1]) + sq(p[2] - q[2])), to = Math.max(b.apart[i] * 0.62, Math.min(b.apart[i] * 1.35, l));
            if (l < 1e-6 || to == l) continue;
            double by = (to - l) / l * 0.4;
            for (int k = 0; k < 3; k++) {
                double d = (q[k] - p[k]) * by;
                q[k] += d;
                p[k] -= d;
            }
        }
    }

    /** A bone (of {@code all}, and what the card gets of it) turned in the room about {@code from} and put at {@code to}. */
    static void place(float[] stands, double[] turned, double[] from, double[] to, float[] all, float[] skin, int o) {
        // the turn in the room as the body has it: stands^-1 * (to + turned * (p - from)) * stands
        double[][] r = new double[3][];
        for (int c = 0; c < 3; c++) r[c] = Limbs.rotate(turned, stands[c * 4], stands[c * 4 + 1], stands[c * 4 + 2], new double[3]);
        double size = stands[0] * stands[0] + stands[1] * stands[1] + stands[2] * stands[2];
        double[] off = Limbs.rotate(turned, stands[12] - from[0], stands[13] - from[1], stands[14] - from[2], new double[3]);
        float[] m = new float[16];
        for (int c = 0; c < 4; c++) {
            double vx = c < 3 ? r[c][0] : off[0] + to[0] - stands[12], vy = c < 3 ? r[c][1] : off[1] + to[1] - stands[13], vz = c < 3 ? r[c][2] : off[2] + to[2] - stands[14];
            for (int k = 0; k < 3; k++) m[c * 4 + k] = (float) ((vx * stands[k * 4] + vy * stands[k * 4 + 1] + vz * stands[k * 4 + 2]) / size);
        }
        m[15] = 1;
        float[] was = new float[16];
        System.arraycopy(all, o, was, 0, 16);
        M4.mul(m, 0, was, 0, all, o);
        System.arraycopy(skin, o, was, 0, 16);
        M4.mul(m, 0, was, 0, skin, o);
    }

    /** Out of the way of what is round between a and b. */
    private static void aside(double[] p, double[] a, double[] b, double wide) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double t = Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy + (p[2] - a[2]) * dz) / Math.max(1e-9, dx * dx + dy * dy + dz * dz)));
        double x = p[0] - a[0] - dx * t, y = p[1] - a[1] - dy * t, z = p[2] - a[2] - dz * t, d = Math.sqrt(x * x + y * y + z * z);
        if (d >= wide || d < 1e-6) return;
        double k = wide / d - 1;
        p[0] += x * k;
        p[1] += y * k;
        p[2] += z * k;
    }

    static double[] room(float[] stands, double x, double y, double z, double[] out) {
        for (int k = 0; k < 3; k++) out[k] = stands[k] * x + stands[4 + k] * y + stands[8 + k] * z + stands[12 + k];
        return out;
    }

    private static double sq(double d) {
        return d * d;
    }
}
