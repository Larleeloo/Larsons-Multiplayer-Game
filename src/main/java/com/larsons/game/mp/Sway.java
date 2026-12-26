package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Skeleton;

/**
 * What hangs on a player and swings: the locks of long hair, before and behind each shoulder, and (a little, and soon still) the bust. No clip moves these
 * bones ({@code hair_FL_1} and so on, {@code jig_breast.L}): each is a weight at the end of a stiff spring, left behind when what it hangs on goes, and past
 * it when that stops. Hair hangs down whichever way the head is held, and does not go into the shoulders.
 */
final class Sway {

    /** One of them: its bone, how long it is and which way its weight lies from its joint, how it swings. */
    private static final class Link {
        final int bone, parent;
        /** From its joint to its weight, along its own axes, metres. */
        final double[] arm;
        final double long_, stiff, dull, most, falls;
        /** Where its weight is in the room, and how fast that goes. */
        final double[] at = new double[3], goes = new double[3];
        final boolean hair;

        Link(int bone, int parent, double[] arm, double hertz, double dull, double most, double falls, boolean hair) {
            this.bone = bone;
            this.parent = parent;
            this.arm = arm;
            this.long_ = Math.sqrt(arm[0] * arm[0] + arm[1] * arm[1] + arm[2] * arm[2]);
            this.stiff = Math.pow(2 * Math.PI * hertz, 2);
            this.dull = 2 * dull * 2 * Math.PI * hertz;
            this.most = most;
            this.falls = falls;
            this.hair = hair;
        }
    }

    private static final double STEP = 1 / 120.0;

    private final Link[] links;
    /** What hair does not go into: a bone, how far off it along the body's own axes, and how large. */
    private final int[] balls;
    private static final double[][] ROUND = {{0, 0.05, 0.02, 0.105}, {0, 0.02, 0.01, 0.062}, {0.02, 0.012, 0, 0.075}, {-0.02, 0.012, 0, 0.075}};
    private boolean fresh = true;
    private final double[] was = new double[3];
    private final float[] m = new float[16];

    Sway(Skeleton sk) {
        java.util.List<Link> l = new java.util.ArrayList<>();
        for (String s : new String[]{"FL", "FR", "BL", "BR"}) {
            int a = sk.bone("hair_" + s + "_1"), b = sk.bone("hair_" + s + "_2");
            if (a < 0 || b < 0) continue;
            l.add(new Link(a, sk.parent(a), new double[]{0, 0.10, 0}, 2.1, 0.30, Math.toRadians(24), 0.75, true));
            l.add(new Link(b, a, new double[]{0, 0.16, 0}, 1.5, 0.26, Math.toRadians(40), 0.75, true));
        }
        for (String s : new String[]{"L", "R"}) {
            int b = sk.bone("jig_breast." + s);
            if (b >= 0) l.add(new Link(b, sk.parent(b), new double[]{0, 0.062, -0.018}, 3.1, 0.36, Math.toRadians(5), 0, false));
        }
        links = l.toArray(Link[]::new);
        balls = new int[]{sk.bone("Spine2"), sk.bone("Neck"), sk.bone("LeftArm"), sk.bone("RightArm")};
    }

    /** Whether there is anything here that swings. */
    boolean any() {
        return links.length > 0;
    }

    /** They hang still again where they belong (their player was put somewhere else). */
    void still() {
        fresh = true;
    }

    /**
     * {@code dt} seconds on: the bones of {@code world} and {@code skin} (as {@link Skeleton#skin} left them for {@code pose}) that swing, turned to where
     * their weights are. {@code matrix}: where the model stands in the room.
     */
    void swing(double dt, Skeleton sk, float[] pose, float[] world, float[] skin, float[] matrix) {
        if (links.length == 0) return;
        double[] here = {matrix[12], matrix[13], matrix[14]};
        double far = Math.abs(here[0] - was[0]) + Math.abs(here[1] - was[1]) + Math.abs(here[2] - was[2]);
        boolean put = fresh || far > 1.2 || dt > 0.25;
        System.arraycopy(here, 0, was, 0, 3);
        fresh = false;
        int steps = put ? 1 : (int) Math.max(1, Math.min(12, Math.ceil(dt / STEP)));
        double h = Math.min(dt, 0.1) / steps;
        for (Link l : links) {
            // where its joint is, and how it would lie on what it hangs on
            M4.fromTRS(pose, l.bone * Skeleton.STRIDE + Skeleton.T, pose, l.bone * Skeleton.STRIDE + Skeleton.R, pose, l.bone * Skeleton.STRIDE + Skeleton.S, m, 0);
            sk.hangs(l.bone, m);
            M4.mul(world, l.parent * 16, m, 0, world, l.bone * 16);
            int o = l.bone * 16;
            double jx = world[o + 12], jy = world[o + 13], jz = world[o + 14];
            double[] d = {
                    world[o] * l.arm[0] + world[o + 4] * l.arm[1] + world[o + 8] * l.arm[2],
                    world[o + 1] * l.arm[0] + world[o + 5] * l.arm[1] + world[o + 9] * l.arm[2],
                    world[o + 2] * l.arm[0] + world[o + 6] * l.arm[1] + world[o + 10] * l.arm[2]};
            double[] to = d.clone();
            if (l.falls > 0) {
                // (down, however the head is held)
                to[0] *= 1 - l.falls;
                to[2] *= 1 - l.falls;
                to[1] = to[1] * (1 - l.falls) - l.long_ * l.falls;
                scale(to, l.long_);
            }
            double[] aim = room(matrix, jx + to[0], jy + to[1], jz + to[2]);
            if (put) {
                System.arraycopy(aim, 0, l.at, 0, 3);
                java.util.Arrays.fill(l.goes, 0);
            } else {
                for (int s = 0; s < steps; s++) {
                    for (int k = 0; k < 3; k++) {
                        l.goes[k] += (l.stiff * (aim[k] - l.at[k]) - l.dull * l.goes[k]) * h;
                        l.at[k] += l.goes[k] * h;
                    }
                }
            }
            // back among the model's own axes: as far off its joint as it is long, not too far from where it would lie, and not in the body
            double[] p = model(matrix, l.at);
            double[] v = {p[0] - jx, p[1] - jy, p[2] - jz};
            if (l.hair) {
                for (int b = 0; b < balls.length; b++) {
                    if (balls[b] < 0) continue;
                    int q = balls[b] * 16;
                    double[] r = ROUND[b];
                    double bx = world[q + 12] + r[0], by = world[q + 13] + r[1], bz = world[q + 14] + r[2];
                    double ex = jx + v[0] - bx, ey = jy + v[1] - by, ez = jz + v[2] - bz, e = Math.sqrt(ex * ex + ey * ey + ez * ez);
                    // (where it lies at rest is never too near)
                    double rx = jx + d[0] - bx, ry = jy + d[1] - by, rz = jz + d[2] - bz;
                    double least = Math.min(r[3], Math.sqrt(rx * rx + ry * ry + rz * rz));
                    if (e < least && e > 1e-5) {
                        double more = least / e - 1;
                        v[0] += ex * more;
                        v[1] += ey * more;
                        v[2] += ez * more;
                    }
                }
            }
            scale(v, l.long_);
            double cos = (v[0] * d[0] + v[1] * d[1] + v[2] * d[2]) / (l.long_ * l.long_);
            double off = Math.acos(Math.max(-1, Math.min(1, cos)));
            double most = l.falls > 0 ? Math.max(l.most, angle(d, to) + 0.3 * l.most) : l.most;
            if (off > most) {
                double u = Math.sin(most) / Math.max(1e-6, Math.sin(off)), w = Math.sin(off - most) / Math.max(1e-6, Math.sin(off));
                for (int k = 0; k < 3; k++) v[k] = v[k] * u + d[k] * w;
                scale(v, l.long_);
            }
            double[] back = room(matrix, jx + v[0], jy + v[1], jz + v[2]);
            for (int k = 0; k < 3; k++) {
                if (Math.abs(back[k] - l.at[k]) > 1e-4) l.goes[k] *= 0.9;
                l.at[k] = back[k];
            }
            turn(world, o, d, v);
            M4.mul(world, o, sk.inverseBind(), o, skin, o);
        }
    }

    private static double angle(double[] a, double[] b) {
        double ab = a[0] * b[0] + a[1] * b[1] + a[2] * b[2], aa = a[0] * a[0] + a[1] * a[1] + a[2] * a[2], bb = b[0] * b[0] + b[1] * b[1] + b[2] * b[2];
        return Math.acos(Math.max(-1, Math.min(1, ab / Math.sqrt(Math.max(1e-12, aa * bb)))));
    }

    private static void scale(double[] v, double to) {
        double l = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (l < 1e-9) return;
        for (int k = 0; k < 3; k++) v[k] *= to / l;
    }

    /** The turn that takes {@code a} onto {@code b}, on the bone whose matrix is at {@code o} of {@code world} (it stays where it is). */
    private static void turn(float[] world, int o, double[] a, double[] b) {
        float[] q = new float[4];
        Reach.between(a[0], a[1], a[2], b[0], b[1], b[2], q);
        for (int c = 0; c < 3; c++) {
            double[] v = Reach.rotate(q, world[o + c * 4], world[o + c * 4 + 1], world[o + c * 4 + 2]);
            for (int k = 0; k < 3; k++) world[o + c * 4 + k] = (float) v[k];
        }
    }

    private static double[] room(float[] m, double x, double y, double z) {
        return new double[]{m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14]};
    }

    /** Back from the room: {@code m} turns, is as large one way as another, and puts somewhere. */
    private static double[] model(float[] m, double[] p) {
        double x = p[0] - m[12], y = p[1] - m[13], z = p[2] - m[14];
        double ss = m[0] * m[0] + m[1] * m[1] + m[2] * m[2];
        return new double[]{(m[0] * x + m[1] * y + m[2] * z) / ss, (m[4] * x + m[5] * y + m[6] * z) / ss, (m[8] * x + m[9] * y + m[10] * z) / ss};
    }
}
