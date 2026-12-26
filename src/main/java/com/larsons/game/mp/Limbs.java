package com.larsons.game.mp;

import com.larsons.game.g3d.Skeleton;

import java.util.Arrays;

/**
 * The bones that hold a body up and reach for things - hips, spine, head, arms and legs, without fingers and faces - to be
 * turned and set by hand after its clips are blended: a gun put into two hands, feet put on a slope, a back that turns to
 * where the eyes look. Works on a pose as {@link Skeleton} has it: every change goes into that pose at once.
 *
 * <p>All in the model's own space (y up, the body facing +z, its right -x), metres and radians. In these bodies every bone's
 * y runs along it; an elbow turns about z, the forearm going toward +x on the left and -x on the right; a knee turns about x,
 * the shin going back.
 */
final class Limbs {

    /** The arms and the legs, each three bones long: what is turned at the body, what bends, and what is put somewhere. */
    static final int LEFT = 0, RIGHT = 1;

    final int hips, neck, head;
    final int[] spine = new int[3], shoulder = new int[2], arm = new int[2], fore = new int[2], hand = new int[2];
    final int[] thigh = new int[2], shin = new int[2], foot = new int[2], toes = new int[2];

    private final Skeleton sk;
    /** The bones it looks after, parents first, and for each of them those of these that hang from it. */
    private final int[] order;
    private final boolean able;
    private final int[][] under;
    /** The turn and the place of each in the model's space; and of what the hips hang from. */
    private final double[] turn, at;
    private final double[] baseTurn = {0, 0, 0, 1}, baseAt = new double[3];
    private double scale = 1;
    private float[] pose;
    private final double[] a = new double[4], b = new double[4], c = new double[4], v = new double[3], w = new double[3];

    /** So many places on a body there are at most ({@link #places}). */
    static final int PLACES = 13;

    /** Places all over a body, as bones: its head, its chest, its hips, its shoulders, its elbows, its hands, its knees and its ankles. */
    int[] places() {
        return new int[]{head, spine[2], hips, arm[LEFT], arm[RIGHT], fore[LEFT], fore[RIGHT], hand[LEFT], hand[RIGHT], shin[LEFT], shin[RIGHT], foot[LEFT], foot[RIGHT]};
    }

    /** Where those are in the room, of a body that stands there as {@code stands} says, its bones in it as {@code all} does. How many. */
    static int places(int[] bones, float[] all, float[] stands, double[][] out) {
        for (int i = 0; i < bones.length; i++) Rags.room(stands, all[bones[i] * 16 + 12], all[bones[i] * 16 + 13], all[bones[i] * 16 + 14], out[i]);
        return bones.length;
    }

    /** {@code more}: bones of its own besides a person's that are to be placed as well (a belly, a weapon): each after what it hangs from. */
    Limbs(Skeleton sk, String... more) {
        this.sk = sk;
        hips = sk.bone("Hips");
        neck = sk.bone("Neck");
        head = sk.bone("Head");
        for (int i = 0; i < 3; i++) spine[i] = sk.bone(i == 0 ? "Spine" : "Spine" + i);
        for (int s = 0; s < 2; s++) {
            String side = s == LEFT ? "Left" : "Right";
            shoulder[s] = sk.bone(side + "Shoulder");
            arm[s] = sk.bone(side + "Arm");
            fore[s] = sk.bone(side + "ForeArm");
            hand[s] = sk.bone(side + "Hand");
            thigh[s] = sk.bone(side + "UpLeg");
            shin[s] = sk.bone(side + "Leg");
            foot[s] = sk.bone(side + "Foot");
            toes[s] = sk.bone(side + "ToeBase");
        }
        int[] all = {hips, spine[0], spine[1], spine[2], neck, head, shoulder[0], arm[0], fore[0], hand[0], shoulder[1], arm[1], fore[1], hand[1],
                thigh[0], shin[0], foot[0], toes[0], thigh[1], shin[1], foot[1], toes[1]};
        able = Arrays.stream(all).allMatch(i -> i >= 0);
        order = java.util.stream.IntStream.concat(Arrays.stream(all), Arrays.stream(more).mapToInt(sk::bone)).filter(i -> i >= 0).toArray();
        under = new int[sk.size()][];
        for (int i : order) {
            boolean[] below = sk.below(i);
            under[i] = Arrays.stream(order).filter(j -> j != i && below[j]).toArray();
        }
        turn = new double[sk.size() * 4];
        at = new double[sk.size() * 3];
        if (hips < 0) return;
        // (what is above the hips: the armature's own turn and scale, in every clip the same)
        float[] rest = sk.newPose(), world = new float[sk.size() * 16];
        sk.skin(rest, world, new float[world.length]);
        int o = hips * 16;
        scale = Math.sqrt(world[o] * world[o] + world[o + 1] * world[o + 1] + world[o + 2] * world[o + 2]);
        double[] own = local(rest, hips, new double[4]), whole = turnOf(world, o, scale, new double[4]);
        own[0] = -own[0];
        own[1] = -own[1];
        own[2] = -own[2];
        mul(whole, own, baseTurn);
        double[] t = rotate(baseTurn, rest[hips * Skeleton.STRIDE], rest[hips * Skeleton.STRIDE + 1], rest[hips * Skeleton.STRIDE + 2], new double[3]);
        for (int i = 0; i < 3; i++) baseAt[i] = world[o + 12 + i] - t[i] * scale;
    }

    /** Whether this body has all the bones it takes. */
    boolean able() {
        return able;
    }

    /** Work on {@code pose} from now on, as it stands. */
    void take(float[] pose) {
        this.pose = pose;
        for (int i : order) place(i);
    }

    private void place(int i) {
        int o = i * Skeleton.STRIDE, p = i == hips ? -1 : sk.parent(i);
        local(pose, i, a);
        if (p < 0) {
            mul(baseTurn, a, b);
            rotate(baseTurn, pose[o], pose[o + 1], pose[o + 2], v);
        } else {
            System.arraycopy(turn, p * 4, c, 0, 4);
            mul(c, a, b);
            rotate(c, pose[o], pose[o + 1], pose[o + 2], v);
        }
        System.arraycopy(b, 0, turn, i * 4, 4);
        for (int k = 0; k < 3; k++) at[i * 3 + k] = v[k] * scale + (p < 0 ? baseAt[k] : at[p * 3 + k]);
    }

    private void changed(int i) {
        place(i);
        for (int j : under[i]) place(j);
    }

    // ---- where things are

    double x(int bone) {
        return at[bone * 3];
    }

    double y(int bone) {
        return at[bone * 3 + 1];
    }

    double z(int bone) {
        return at[bone * 3 + 2];
    }

    /** Where a bone is, into {@code out}. */
    double[] at(int bone, double[] out) {
        System.arraycopy(at, bone * 3, out, 0, 3);
        return out;
    }

    /** How a bone is turned, into {@code out}. */
    double[] turn(int bone, double[] out) {
        System.arraycopy(turn, bone * 4, out, 0, 4);
        return out;
    }

    // ---- turning and moving them

    /** Turn a bone, and all that hangs from it, by so much about an axis of the model's (unit length) through its joint. */
    void turn(int bone, double x, double y, double z, double radians) {
        if (Math.abs(radians) < 1e-6) return;
        double s = Math.sin(radians / 2);
        double[] by = {x * s, y * s, z * s, Math.cos(radians / 2)}, own = turn(bone, new double[4]), to = new double[4];
        mul(by, own, to);
        set(bone, to);
    }

    /** Turn a bone to {@code to}, in the model's space. */
    void set(int bone, double[] to) {
        int p = bone == hips ? -1 : sk.parent(bone);
        if (p < 0) System.arraycopy(baseTurn, 0, a, 0, 4);
        else System.arraycopy(turn, p * 4, a, 0, 4);
        a[0] = -a[0];
        a[1] = -a[1];
        a[2] = -a[2];
        mul(a, to, b);
        double l = Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2] + b[3] * b[3]);
        int o = bone * Skeleton.STRIDE + Skeleton.R;
        for (int k = 0; k < 4; k++) pose[o + k] = (float) (b[k] / l);
        changed(bone);
    }

    /** ... only {@code weight} of the way there. */
    void set(int bone, double[] to, double weight) {
        if (weight <= 0) return;
        set(bone, weight >= 1 ? to : between(turn(bone, new double[4]), to, weight, new double[4]));
    }

    /** Move a bone's joint, and all that hangs from it, by so much. */
    void move(int bone, double dx, double dy, double dz) {
        int p = bone == hips ? -1 : sk.parent(bone), o = bone * Skeleton.STRIDE;
        if (p < 0) System.arraycopy(baseTurn, 0, a, 0, 4);
        else System.arraycopy(turn, p * 4, a, 0, 4);
        a[0] = -a[0];
        a[1] = -a[1];
        a[2] = -a[2];
        rotate(a, dx, dy, dz, v);
        for (int k = 0; k < 3; k++) pose[o + k] += (float) (v[k] / scale);
        changed(bone);
    }

    /** Put a bone's joint at (x, y, z) and turn it to {@code to}, wherever what it hangs from is. */
    void put(int bone, double x, double y, double z, double[] to) {
        set(bone, to);
        move(bone, x - x(bone), y - y(bone), z - z(bone));
    }

    // ---- reaching

    /** How long an arm or a leg is from its joint at the body to the one at its end. */
    double length(int upper, int lower, int end) {
        return apart(upper, lower) + apart(lower, end);
    }

    private double apart(int i, int j) {
        return Math.sqrt(sq(at[i * 3] - at[j * 3]) + sq(at[i * 3 + 1] - at[j * 3 + 1]) + sq(at[i * 3 + 2] - at[j * 3 + 2]));
    }

    /**
     * Put a wrist at (x, y, z), the elbow bending toward the way (px, py, pz) as far as it can; out of reach, as near as the
     * arm goes. The hand keeps its turn to the forearm.
     */
    void reach(int side, double x, double y, double z, double px, double py, double pz) {
        bend(arm[side], fore[side], hand[side], x, y, z, px, py, pz, side == LEFT ? 1 : -1, true);
    }

    /** Put an ankle at (x, y, z), the knee pointing the way (px, py, pz). The foot keeps its turn to the shin. */
    void step(int side, double x, double y, double z, double px, double py, double pz) {
        bend(thigh[side], shin[side], foot[side], x, y, z, px, py, pz, 1, false);
    }

    /** ... of a leg that no person has: {@code upper}, {@code lower} and {@code end} are the bones at its three joints. */
    void step(int upper, int lower, int end, double x, double y, double z, double px, double py, double pz) {
        bend(upper, lower, end, x, y, z, px, py, pz, 1, false);
    }

    private void bend(int upper, int lower, int end, double tx, double ty, double tz, double px, double py, double pz, double sign, boolean elbow) {
        double sx = x(upper), sy = y(upper), sz = z(upper), la = apart(upper, lower), lb = apart(lower, end);
        double dx = tx - sx, dy = ty - sy, dz = tz - sz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-6 || la < 1e-6 || lb < 1e-6) return;
        dx /= d;
        dy /= d;
        dz /= d;
        d = Math.max(Math.abs(la - lb) + 0.15 * Math.min(la, lb), Math.min((la + lb) * 0.998, d));
        // which way the joint between goes, square to the line from end to end
        double along = px * dx + py * dy + pz * dz;
        px -= dx * along;
        py -= dy * along;
        pz -= dz * along;
        double pl = Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1e-6) {
            px = Math.abs(dy) < 0.9 ? -dx * dy : 1 - dx * dx;
            py = Math.abs(dy) < 0.9 ? 1 - dy * dy : -dx * dy;
            pz = Math.abs(dy) < 0.9 ? -dz * dy : -dx * dz;
            pl = Math.sqrt(px * px + py * py + pz * pz);
        }
        px /= pl;
        py /= pl;
        pz /= pl;
        double far = (la * la - lb * lb + d * d) / (2 * d), out = Math.sqrt(Math.max(0, la * la - far * far));
        double ex = dx * far + px * out, ey = dy * far + py * out, ez = dz * far + pz * out;            // the joint, from the first
        double gx = dx * d - ex, gy = dy * d - ey, gz = dz * d - ez;                                    // and the end, from the joint
        // what the lower one bends toward, seen from the upper one
        double el = Math.sqrt(ex * ex + ey * ey + ez * ez);
        ex /= el;
        ey /= el;
        ez /= el;
        double gl = Math.sqrt(gx * gx + gy * gy + gz * gz);
        gx /= gl;
        gy /= gl;
        gz /= gl;
        // the hinge: square to both, and the same for both (an arm that is all but straight still has its pole's)
        double hx, hy, hz;
        if (elbow) {
            // x' = toward the bend (times sign), z = x' cross y
            hx = -(px * sign);
            hy = -(py * sign);
            hz = -(pz * sign);
            double[] z = cross(hx, hy, hz, ex, ey, ez);
            aim(upper, lower, ex, ey, ez, z, false);
            aim(lower, end, gx, gy, gz, z, false);
        } else {
            // z = the way the shin goes: away from the knee; x = y cross z
            double[] x = cross(ex, ey, ez, -px, -py, -pz);
            aim(upper, lower, ex, ey, ez, x, true);
            aim(lower, end, gx, gy, gz, x, true);
        }
    }

    /**
     * Turn {@code bone} so that {@code next} lies the way (x, y, z) (unit length) from it, with {@code hinge} as its own x axis
     * ({@code isX}) or z axis.
     */
    private void aim(int bone, int next, double x, double y, double z, double[] hinge, boolean isX) {
        double[] h = {hinge[0], hinge[1], hinge[2]};
        double along = h[0] * x + h[1] * y + h[2] * z;
        h[0] -= along * x;
        h[1] -= along * y;
        h[2] -= along * z;
        double l = Math.sqrt(h[0] * h[0] + h[1] * h[1] + h[2] * h[2]);
        if (l < 1e-9) return;
        for (int k = 0; k < 3; k++) h[k] /= l;
        double[] xx = isX ? h : cross(x, y, z, h[0], h[1], h[2]), zz = isX ? cross(h[0], h[1], h[2], x, y, z) : h;
        double[] to = turn(xx, new double[]{x, y, z}, zz, new double[4]);
        // (the next joint lies along y to within a hair: put it where it belongs)
        int o = next * Skeleton.STRIDE;
        double[] lies = rotate(to, pose[o], pose[o + 1], pose[o + 2], new double[3]);
        double[] fix = onto(lies[0], lies[1], lies[2], x, y, z), whole = new double[4];
        mul(fix, to, whole);
        set(bone, whole);
    }

    /**
     * Turn a hand to {@code to} (the model's space); {@code share} of its twist along the forearm is the forearm's, as it is
     * with an arm.
     */
    void hold(int side, double[] to, double share) {
        double[] f = turn(fore[side], new double[4]), inv = {-f[0], -f[1], -f[2], f[3]}, rel = new double[4];
        mul(inv, to, rel);
        double twist = 2 * Math.atan2(rel[1], rel[3]);
        if (twist > Math.PI) twist -= 2 * Math.PI;
        if (twist < -Math.PI) twist += 2 * Math.PI;
        double[] y = rotate(f, 0, 1, 0, new double[3]);
        turn(fore[side], y[0], y[1], y[2], twist * share);
        set(hand[side], to);
    }

    // ---- sums with turns: x, y, z, w

    private static double sq(double d) {
        return d * d;
    }

    static double[] cross(double ax, double ay, double az, double bx, double by, double bz) {
        return new double[]{ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    private static double[] local(float[] pose, int bone, double[] out) {
        for (int k = 0; k < 4; k++) out[k] = pose[bone * Skeleton.STRIDE + Skeleton.R + k];
        return out;
    }

    /** {@code p} times {@code q}: q first. {@code out} may not be either. */
    static void mul(double[] p, double[] q, double[] out) {
        out[0] = p[3] * q[0] + p[0] * q[3] + p[1] * q[2] - p[2] * q[1];
        out[1] = p[3] * q[1] - p[0] * q[2] + p[1] * q[3] + p[2] * q[0];
        out[2] = p[3] * q[2] + p[0] * q[1] - p[1] * q[0] + p[2] * q[3];
        out[3] = p[3] * q[3] - p[0] * q[0] - p[1] * q[1] - p[2] * q[2];
    }

    /** (x, y, z) turned by {@code q}. */
    static double[] rotate(double[] q, double x, double y, double z, double[] out) {
        double cx = q[1] * z - q[2] * y, cy = q[2] * x - q[0] * z, cz = q[0] * y - q[1] * x;
        out[0] = x + 2 * (q[3] * cx + q[1] * cz - q[2] * cy);
        out[1] = y + 2 * (q[3] * cy + q[2] * cx - q[0] * cz);
        out[2] = z + 2 * (q[3] * cz + q[0] * cy - q[1] * cx);
        return out;
    }

    /** The turn about an axis (unit length). */
    static double[] about(double x, double y, double z, double radians) {
        double s = Math.sin(radians / 2);
        return new double[]{x * s, y * s, z * s, Math.cos(radians / 2)};
    }

    /** {@code q} after {@code p}: first {@code p}, then {@code q}. */
    static double[] then(double[] p, double[] q) {
        double[] out = new double[4];
        mul(q, p, out);
        return out;
    }

    /** From {@code p} toward {@code q} by {@code t}, the short way. */
    static double[] between(double[] p, double[] q, double t, double[] out) {
        double dot = p[0] * q[0] + p[1] * q[1] + p[2] * q[2] + p[3] * q[3], s = dot < 0 ? -1 : 1, ka = 1 - t, kb = t * s;
        dot = Math.abs(dot);
        if (dot < 0.9995) {
            double th = Math.acos(dot), k = Math.sin(th);
            ka = Math.sin((1 - t) * th) / k;
            kb = s * Math.sin(t * th) / k;
        }
        double l = 0;
        for (int i = 0; i < 4; i++) {
            out[i] = p[i] * ka + q[i] * kb;
            l += out[i] * out[i];
        }
        l = Math.sqrt(l);
        for (int i = 0; i < 4; i++) out[i] /= l;
        return out;
    }

    /** The shortest turn from one way to another (unit length or not). */
    static double[] onto(double ax, double ay, double az, double bx, double by, double bz) {
        double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
        if (la < 1e-12 || lb < 1e-12) return new double[]{0, 0, 0, 1};
        double[] c = cross(ax / la, ay / la, az / la, bx / lb, by / lb, bz / lb);
        double w = 1 + (ax * bx + ay * by + az * bz) / (la * lb);
        if (w < 1e-6) {
            double[] n = Math.abs(ax) < 0.9 * la ? cross(ax, ay, az, 1, 0, 0) : cross(ax, ay, az, 0, 1, 0);
            double l = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            return new double[]{n[0] / l, n[1] / l, n[2] / l, 0};
        }
        double l = Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2] + w * w);
        return new double[]{c[0] / l, c[1] / l, c[2] / l, w / l};
    }

    /** The turn that takes the three axes to these ways (unit length, square to each other, right-handed). */
    static double[] turn(double[] x, double[] y, double[] z, double[] out) {
        double m00 = x[0], m11 = y[1], m22 = z[2], trace = m00 + m11 + m22;
        if (trace > 0) {
            double s = Math.sqrt(trace + 1) * 2;
            out[3] = s / 4;
            out[0] = (y[2] - z[1]) / s;
            out[1] = (z[0] - x[2]) / s;
            out[2] = (x[1] - y[0]) / s;
        } else if (m00 > m11 && m00 > m22) {
            double s = Math.sqrt(1 + m00 - m11 - m22) * 2;
            out[3] = (y[2] - z[1]) / s;
            out[0] = s / 4;
            out[1] = (y[0] + x[1]) / s;
            out[2] = (z[0] + x[2]) / s;
        } else if (m11 > m22) {
            double s = Math.sqrt(1 + m11 - m00 - m22) * 2;
            out[3] = (z[0] - x[2]) / s;
            out[0] = (y[0] + x[1]) / s;
            out[1] = s / 4;
            out[2] = (z[1] + y[2]) / s;
        } else {
            double s = Math.sqrt(1 + m22 - m00 - m11) * 2;
            out[3] = (x[1] - y[0]) / s;
            out[0] = (z[0] + x[2]) / s;
            out[1] = (z[1] + y[2]) / s;
            out[2] = s / 4;
        }
        return out;
    }

    private static double[] turnOf(float[] m, int o, double scale, double[] out) {
        double[][] axes = new double[3][3];
        for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) axes[i][k] = m[o + i * 4 + k] / scale;
        return turn(axes[0], axes[1], axes[2], out);
    }
}
