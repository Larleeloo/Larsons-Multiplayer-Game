package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Skeleton;

/**
 * A character's hand put on something - the air hockey mallet its right plays with, the rail its left rests
 * on - by bending the arm it has
 * (a two-bone reach: the upper arm turned so the elbow is where both bones' lengths say, then the forearm
 * turned onto the target, the elbow kept bending the way it already did), the palm onto the target, the upper
 * body bowed forward over what is far off ({@link #leanFor}) and the shoulder drawn toward it. Worked on a
 * pose after its clips are blended, in the model's own space; a target out of reach is reached for as far as
 * the arm goes.
 */
final class Reach {

    /** The most the upper body bows forward (radians, shared by the three spine bones). */
    static final double MOST_LEAN = 1.0;
    /** The most the shoulder (the collarbone) is drawn toward what is out of reach (radians). */
    static final double MOST_SHRUG = 0.45;
    /** How straight the arm is at the most it reaches (of its whole length). */
    static final double STRAIGHT = 0.97;

    private final int lower, spine, chest, clavicle, arm, fore, hand, finger;
    /** Which way is out from the body for this arm, in the model's x: -1 the right (the model's right is -x). */
    private final double out;
    private final float[] t = new float[3], q = new float[4], s = new float[3];
    private final float[] qa = new float[4], qb = new float[4], qc = new float[4], qd = new float[4];

    /** The right arm's reach ({@code right}), or the left's. */
    Reach(Skeleton sk, boolean right) {
        String side = right ? "Right" : "Left";
        out = right ? -1 : 1;
        lower = sk.bone("Spine");
        spine = sk.bone("Spine1");
        chest = sk.bone("Spine2");
        clavicle = sk.bone(side + "Shoulder");
        arm = sk.bone(side + "Arm");
        fore = sk.bone(side + "ForeArm");
        hand = sk.bone(side + "Hand");
        finger = sk.bone(side + "HandMiddle1");
    }

    /** From the wrist to the middle of the palm, metres (as {@code world} has the hand). */
    private double palm(float[] world) {
        if (finger < 0) return 0.05;
        return 0.6 * len(world[finger * 16 + 12] - world[hand * 16 + 12], world[finger * 16 + 13] - world[hand * 16 + 13],
                world[finger * 16 + 14] - world[hand * 16 + 14]);
    }

    /** The arm's length, shoulder to wrist (as {@code world} has it). */
    private double arm(float[] world) {
        return len(world[fore * 16 + 12] - world[arm * 16 + 12], world[fore * 16 + 13] - world[arm * 16 + 13],
                world[fore * 16 + 14] - world[arm * 16 + 14])
                + len(world[hand * 16 + 12] - world[fore * 16 + 12], world[hand * 16 + 13] - world[fore * 16 + 13],
                world[hand * 16 + 14] - world[fore * 16 + 14]);
    }

    /**
     * How far (radians) the upper body must bow forward over the spine for the palm to reach (tx, ty, tz), in
     * the model's space, from the pose {@code world} has (upright): 0 when it reaches already, {@link #MOST_LEAN}
     * when not even that is enough. (The shoulder drawn forward after the bow is counted at a few centimetres.)
     */
    double leanFor(float[] world, double tx, double ty, double tz) {
        if (!able()) return 0;
        int[] bows = bows();
        if (bows.length == 0) return 0;
        double reach = STRAIGHT * (arm(world) + palm(world)) + 0.04;
        double lo = 0, hi = MOST_LEAN;
        if (shoulderTo(world, bows, 0, tx, ty, tz) <= reach) return 0;
        if (shoulderTo(world, bows, hi, tx, ty, tz) > reach) return hi;
        for (int i = 0; i < 14; i++) {
            double mid = (lo + hi) / 2;
            if (shoulderTo(world, bows, mid, tx, ty, tz) > reach) lo = mid;
            else hi = mid;
        }
        return hi;
    }

    /** The spine bones the bow is shared among, the highest first. */
    private int[] bows() {
        int n = 0;
        int[] all = {chest, spine, lower}, out = new int[3];
        for (int b : all) if (b >= 0) out[n++] = b;
        return java.util.Arrays.copyOf(out, n);
    }

    /** How far the shoulder is from (tx, ty, tz) once the body bows {@code lean} forward (shared among {@code bows}). */
    private double shoulderTo(float[] world, int[] bows, double lean, double tx, double ty, double tz) {
        double y = world[arm * 16 + 13], z = world[arm * 16 + 14];
        double turn = lean / bows.length, c = Math.cos(turn), sn = Math.sin(turn);
        for (int b : bows) {
            // turned about the model's x axis through this bone, the top toward +z
            double py = world[b * 16 + 13], pz = world[b * 16 + 14], dy = y - py, dz = z - pz;
            y = py + dy * c - dz * sn;
            z = pz + dy * sn + dz * c;
        }
        return len(tx - world[arm * 16 + 12], ty - y, tz - z);
    }

    /** Whether this skeleton has the bones it takes. */
    boolean able() {
        return arm >= 0 && fore >= 0 && hand >= 0;
    }

    /**
     * Bend {@code pose} (whose bones' matrices in the model's space are in {@code world}, as {@link Skeleton#skin}
     * left them) so the right hand is at (tx, ty, tz) in the model's space, {@code weight} of the way (0..1);
     * {@code lean}: radians the upper body leans forward first (toward +z, the way the model faces).
     */
    void apply(Skeleton sk, float[] pose, float[] world, float[] skin, double tx, double ty, double tz, double weight,
               double lean) {
        if (!able() || weight <= 0) return;
        if (lean > 1e-3) {
            // the upper body bowed forward over the table, shared among the spine's bones (from the lowest up:
            // each turn read before the one above it is made)
            int[] bows = bows();
            for (int i = bows.length - 1; i >= 0; i--) {
                turnInModel(sk, pose, world, bows[i], 1, 0, 0, lean / bows.length * weight);
            }
            sk.skin(pose, world, skin);
        }
        // the palm onto the target: the wrist short of it by the palm, along the way from the shoulder
        double palm = palm(world);
        {
            double sx = world[arm * 16 + 12], sy = world[arm * 16 + 13], sz = world[arm * 16 + 14];
            double ux = tx - sx, uy = ty - sy, uz = tz - sz, ul = len(ux, uy, uz);
            if (ul > palm * 2) {
                tx -= ux / ul * palm;
                ty -= uy / ul * palm;
                tz -= uz / ul * palm;
            }
        }
        // out of reach: the shoulder drawn toward it (the collarbone turned, as far as it goes)
        if (clavicle >= 0 && weight > 0) {
            double cx = world[clavicle * 16 + 12], cy = world[clavicle * 16 + 13], cz = world[clavicle * 16 + 14];
            double sx = world[arm * 16 + 12], sy = world[arm * 16 + 13], sz = world[arm * 16 + 14];
            double over = len(tx - sx, ty - sy, tz - sz) - STRAIGHT * arm(world);
            double bone = len(sx - cx, sy - cy, sz - cz);
            if (over > 0 && bone > 1e-4) {
                // turned about the axis square to the collarbone and the way to the target
                double ax = sx - cx, ay = sy - cy, az = sz - cz, bx = tx - cx, by = ty - cy, bz = tz - cz;
                double nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, nl = len(nx, ny, nz);
                double angle = Math.min(MOST_SHRUG, Math.min(over / bone, Math.acos(Math.max(-1, Math.min(1,
                        (ax * bx + ay * by + az * bz) / (bone * len(bx, by, bz)))))));
                if (nl > 1e-9 && angle > 1e-3) {
                    turnInModel(sk, pose, world, clavicle, nx / nl, ny / nl, nz / nl, angle * weight);
                    sk.skin(pose, world, skin);
                }
            }
        }
        double sx = world[arm * 16 + 12], sy = world[arm * 16 + 13], sz = world[arm * 16 + 14];
        double ex = world[fore * 16 + 12], ey = world[fore * 16 + 13], ez = world[fore * 16 + 14];
        double wx = world[hand * 16 + 12], wy = world[hand * 16 + 13], wz = world[hand * 16 + 14];
        double a = len(ex - sx, ey - sy, ez - sz), b = len(wx - ex, wy - ey, wz - ez);
        if (a < 1e-6 || b < 1e-6) return;
        double dx = tx - sx, dy = ty - sy, dz = tz - sz, d = len(dx, dy, dz);
        if (d < 1e-6) return;
        dx /= d;
        dy /= d;
        dz /= d;
        d = Math.max((a + b) * 0.25, Math.min((a + b) * 0.995, d));
        // the elbow's way out from the line to the target: as it bends now (else down and out to the side)
        double px = ex - sx, py = ey - sy, pz = ez - sz;
        double along = px * dx + py * dy + pz * dz;
        px -= dx * along;
        py -= dy * along;
        pz -= dz * along;
        double pl = len(px, py, pz);
        if (pl < 1e-4 * a) {
            px = 0.4 * out;
            py = -1;
            pz = 0;
            along = px * dx + py * dy + pz * dz;
            px -= dx * along;
            py -= dy * along;
            pz -= dz * along;
            pl = len(px, py, pz);
            if (pl < 1e-6) return;
        }
        px /= pl;
        py /= pl;
        pz /= pl;
        double x = (a * a - b * b + d * d) / (2 * d), y = Math.sqrt(Math.max(0, a * a - x * x));
        double nex = sx + dx * x + px * y, ney = sy + dy * x + py * y, nez = sz + dz * x + pz * y;
        double ntx = sx + dx * d, nty = sy + dy * d, ntz = sz + dz * d;
        // the upper arm onto the new elbow
        between(ex - sx, ey - sy, ez - sz, nex - sx, ney - sy, nez - sz, qa);
        // where that takes the wrist, and the forearm from there onto the target
        double[] w1 = rotate(qa, wx - sx, wy - sy, wz - sz);
        between(w1[0] + sx - nex, w1[1] + sy - ney, w1[2] + sz - nez, ntx - nex, nty - ney, ntz - nez, qb);
        float[] armWorld = rotationOf(world, arm, qc);
        float[] foreWorld = rotationOf(world, fore, qd);
        // new model-space turns: the arm's qa * its own; the forearm's qb * qa * its own
        float[] armNew = new float[4], foreNew = new float[4], tmp = new float[4];
        M4.mulQ(qa, 0, armWorld, 0, armNew, 0);
        M4.mulQ(qa, 0, foreWorld, 0, tmp, 0);
        M4.mulQ(qb, 0, tmp, 0, foreNew, 0);
        // back to each bone's own turn under its parent
        int parent = sk.parent(arm);
        float[] parentWorld = parent >= 0 ? rotationOf(world, parent, new float[4]) : new float[]{0, 0, 0, 1};
        float[] armLocal = new float[4], foreLocal = new float[4];
        M4.mulQ(conj(parentWorld), 0, armNew, 0, armLocal, 0);
        M4.mulQ(conj(armNew), 0, foreNew, 0, foreLocal, 0);
        M4.normalizeQ(armLocal, 0);
        M4.normalizeQ(foreLocal, 0);
        float w = (float) Math.max(0, Math.min(1, weight));
        M4.slerp(pose, arm * Skeleton.STRIDE + Skeleton.R, armLocal, 0, w, pose, arm * Skeleton.STRIDE + Skeleton.R);
        M4.slerp(pose, fore * Skeleton.STRIDE + Skeleton.R, foreLocal, 0, w, pose, fore * Skeleton.STRIDE + Skeleton.R);
        // the hand flat, its palm down onto the mallet's knob: turned with the forearm, a little down
        sk.skin(pose, world, skin);
    }

    /** Turn bone {@code b} by {@code radians} about the model-space axis (x, y, z), in {@code pose}. */
    private void turnInModel(Skeleton sk, float[] pose, float[] world, int b, double x, double y, double z,
                             double radians) {
        float[] turn = new float[4];
        M4.axisAngle(x, y, z, radians, turn, 0);
        float[] own = rotationOf(world, b, new float[4]);
        float[] turned = new float[4];
        M4.mulQ(turn, 0, own, 0, turned, 0);
        int parent = sk.parent(b);
        float[] pw = parent >= 0 ? rotationOf(world, parent, new float[4]) : new float[]{0, 0, 0, 1};
        float[] local = new float[4];
        M4.mulQ(conj(pw), 0, turned, 0, local, 0);
        M4.normalizeQ(local, 0);
        System.arraycopy(local, 0, pose, b * Skeleton.STRIDE + Skeleton.R, 4);
    }

    /** The turn of bone {@code b}'s matrix in the model's space, into {@code out}. */
    private float[] rotationOf(float[] world, int b, float[] out) {
        float[] m = new float[16];
        System.arraycopy(world, b * 16, m, 0, 16);
        M4.decompose(m, t, q, s);
        System.arraycopy(q, 0, out, 0, 4);
        return out;
    }

    private static float[] conj(float[] q) {
        return new float[]{-q[0], -q[1], -q[2], q[3]};
    }

    /** The shortest turn taking direction (ax, ay, az) onto (bx, by, bz), into {@code out}. */
    static void between(double ax, double ay, double az, double bx, double by, double bz, float[] out) {
        double la = len(ax, ay, az), lb = len(bx, by, bz);
        if (la < 1e-9 || lb < 1e-9) {
            out[0] = out[1] = out[2] = 0;
            out[3] = 1;
            return;
        }
        ax /= la;
        ay /= la;
        az /= la;
        bx /= lb;
        by /= lb;
        bz /= lb;
        double dot = ax * bx + ay * by + az * bz;
        double cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
        if (dot < -0.999999) {
            // opposite: half a turn about any axis square to it
            double ox = Math.abs(ax) < 0.9 ? 1 : 0, oy = Math.abs(ax) < 0.9 ? 0 : 1;
            cx = ay * 0 - az * oy;
            cy = az * ox - ax * 0;
            cz = ax * oy - ay * ox;
            double l = len(cx, cy, cz);
            out[0] = (float) (cx / l);
            out[1] = (float) (cy / l);
            out[2] = (float) (cz / l);
            out[3] = 0;
            return;
        }
        out[0] = (float) cx;
        out[1] = (float) cy;
        out[2] = (float) cz;
        out[3] = (float) (1 + dot);
        M4.normalizeQ(out, 0);
    }

    /** (x, y, z) turned by {@code q}. */
    static double[] rotate(float[] q, double x, double y, double z) {
        double qx = q[0], qy = q[1], qz = q[2], qw = q[3];
        // v + 2w(q x v) + 2 q x (q x v)
        double cx = qy * z - qz * y, cy = qz * x - qx * z, cz = qx * y - qy * x;
        double ccx = qy * cz - qz * cy, ccy = qz * cx - qx * cz, ccz = qx * cy - qy * cx;
        return new double[]{x + 2 * (qw * cx + ccx), y + 2 * (qw * cy + ccy), z + 2 * (qw * cz + ccz)};
    }

    private static double len(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }
}
