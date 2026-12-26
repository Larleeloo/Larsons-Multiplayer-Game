package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Rays;

import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * Something long that one of the dead holds: a shovel, a rifle, a scythe. It has a bone of its own, whose y axis runs along it; where that is, and how it lies there, is said
 * first ({@link #lies}), and the hands go to it after that ({@link #grip}). Once nobody holds it any more it falls, turns over and lies there ({@link #drop}).
 */
final class Held {

    private final Limbs limbs;
    private final int bone;
    /** How far its two ends are from its bone's joint, along it: below (less than 0) and above. */
    private final double low, high;
    /** Where its joint is and how it is turned, in the space of whoever holds it. */
    final double[] at = new double[3], turn = {0, 0, 0, 1};
    /** Which way it points, up along it. */
    final double[] way = {0, 1, 0};

    Held(Limbs limbs, int bone, double low, double high) {
        this.limbs = limbs;
        this.bone = bone;
        this.low = low;
        this.high = high;
    }

    /** It is at (x, y, z) and points the way (dx, dy, dz) (of any length); {@code face}: which way its own front (z) looks then, as nearly as it can. */
    void lies(double x, double y, double z, double dx, double dy, double dz, double fx, double fy, double fz) {
        at[0] = x;
        at[1] = y;
        at[2] = z;
        double l = Math.max(1e-9, Math.sqrt(dx * dx + dy * dy + dz * dz));
        way[0] = dx / l;
        way[1] = dy / l;
        way[2] = dz / l;
        double[] side = Limbs.cross(way[0], way[1], way[2], fx, fy, fz);
        l = Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2]);
        if (l < 1e-6) {
            side = Math.abs(way[1]) < 0.9 ? Limbs.cross(way[0], way[1], way[2], 0, 1, 0) : Limbs.cross(way[0], way[1], way[2], 0, 0, 1);
            l = Math.sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2]);
        }
        for (int k = 0; k < 3; k++) side[k] /= l;
        Limbs.turn(side, way, Limbs.cross(side[0], side[1], side[2], way[0], way[1], way[2]), turn);
    }

    /** The bone goes there. */
    void put() {
        limbs.put(bone, at[0], at[1], at[2], turn);
    }

    /** A place on it, {@code along} metres up from its joint. */
    double[] on(double along, double[] out) {
        for (int k = 0; k < 3; k++) out[k] = at[k] + way[k] * along;
        return out;
    }

    /**
     * A hand takes hold of it {@code along} metres up from its joint, {@code share} of the way from where it is; {@code thumb}: 1 with its thumb up along it, -1 down; {@code size}: how large
     * the hand is against a man's; {@code thick}: how thick it is there, metres to its middle; the elbow goes the way (px, py, pz).
     */
    void grip(int side, double along, double thumb, double size, double thick, double px, double py, double pz, double share) {
        grip(side, along, 0, 0, thumb, size, thick, px, py, pz, share);
    }

    /** ... by something on it that runs beside it: {@code over} metres toward its front (z) and {@code beside} metres to its own left (x). */
    void grip(int side, double along, double over, double beside, double thumb, double size, double thick, double px, double py, double pz, double share) {
        if (share <= 0) return;
        double[] mark = on(along, new double[3]), aside = Limbs.rotate(turn, beside, 0, over, new double[3]);
        for (int k = 0; k < 3; k++) mark[k] += aside[k];
        // its fingers go on the way the arm comes, square to what it holds
        int a = limbs.arm[side];
        double fx = mark[0] - limbs.x(a), fy = mark[1] - limbs.y(a), fz = mark[2] - limbs.z(a), in = fx * way[0] + fy * way[1] + fz * way[2];
        fx -= way[0] * in;
        fy -= way[1] * in;
        fz -= way[2] * in;
        double l = Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (l < 0.02) return;
        double s = thumb * (side == RIGHT ? 1 : -1);
        double[] x = {way[0] * s, way[1] * s, way[2] * s}, y = {fx / l, fy / l, fz / l}, z = Limbs.cross(x[0], x[1], x[2], y[0], y[1], y[2]);
        // the wrist: behind it by a palm, and off it by as much as both are thick
        double back = 0.075 * size, off = thick + 0.022 * size;
        double[] was = limbs.at(limbs.hand[side], new double[3]), had = limbs.turn(limbs.hand[side], new double[4]), to = Limbs.turn(x, y, z, new double[4]);
        double tx = mark[0] - y[0] * back - z[0] * off, ty = mark[1] - y[1] * back - z[1] * off, tz = mark[2] - y[2] * back - z[2] * off;
        limbs.reach(side, was[0] + (tx - was[0]) * share, was[1] + (ty - was[1]) * share, was[2] + (tz - was[2]) * share, px, py, pz);
        limbs.set(limbs.hand[side], share >= 1 ? to : Limbs.between(had, to, share, new double[4]));
    }

    // ------------------------------------------------------------------------------------------------ let go of

    private static final double STEP = 1 / 120.0, GRAVITY = 11;
    /** Its two ends in the room, now and a step ago; and which way its front looked. */
    private double[][] ends, before;
    private double[] front;
    private float[] stands;
    private double left;
    private final double[] floor = new double[2];
    private final Bvh.Hit hit = new Bvh.Hit();

    /** Nobody holds it any more: it falls from where it is, going (vx, vy, vz) metres a second and turning over. {@code stands}: where whoever held it stands in the room, now and from here on. */
    void drop(float[] stands, double vx, double vy, double vz) {
        this.stands = stands;
        ends = new double[2][3];
        before = new double[2][3];
        double[] p = new double[3], f = Limbs.rotate(turn, 0, 0, 1, new double[3]);
        for (int e = 0; e < 2; e++) {
            on(e == 0 ? low : high, p);
            Rags.room(stands, p[0], p[1], p[2], ends[e]);
            double more = e == 0 ? 0.8 : -0.4;
            before[e][0] = ends[e][0] - (vx - vz * more * 0.4) * STEP;
            before[e][1] = ends[e][1] - vy * STEP;
            before[e][2] = ends[e][2] - (vz + vx * more * 0.4) * STEP;
        }
        front = f;
        left = 0;
    }

    boolean dropped() {
        return ends != null;
    }

    /** Somebody else takes it up. */
    void anew() {
        ends = null;
    }

    /** {@code dt} seconds on; {@code thick}: how far its middle is off the ground when it lies. How hard it struck the ground just now, metres a second. */
    double falls(double dt, Rays rays, double thick) {
        double long_ = high - low, hard = 0;
        for (int e = 0; e < 2; e++) {
            double[] p = ends[e];
            floor[e] = rays.hit((float) p[0], (float) (p[1] + 0.4), (float) p[2], 0, -1, 0, 5f, hit) && hit.ny > 0.3 ? p[1] + 0.4 - hit.t + thick : -1e9;
        }
        left = Math.min(0.1, left + dt);
        for (; left >= STEP; left -= STEP) {
            for (int e = 0; e < 2; e++) {
                double[] p = ends[e], o = before[e];
                for (int k = 0; k < 3; k++) {
                    double v = (p[k] - o[k]) * 0.997;
                    o[k] = p[k];
                    p[k] += v - (k == 1 ? GRAVITY * STEP * STEP : 0);
                }
                if (p[1] < floor[e]) {
                    double v = (o[1] - p[1]) / STEP;
                    hard = Math.max(hard, v);
                    p[1] = floor[e];
                    // (it bounces a little, and the ground takes hold of it)
                    o[1] = p[1] - Math.max(0, v - 0.8) * 0.22 * STEP;
                    for (int k = 0; k < 3; k += 2) o[k] += (p[k] - o[k]) * 0.12;
                }
            }
            double dx = ends[1][0] - ends[0][0], dy = ends[1][1] - ends[0][1], dz = ends[1][2] - ends[0][2], d = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy + dz * dz)), k = (d - long_) / d / 2;
            double[] by = {dx * k, dy * k, dz * k};
            for (int i = 0; i < 3; i++) {
                ends[0][i] += by[i];
                ends[1][i] -= by[i];
            }
        }
        // and as the body that let go of it has it
        double[] a = own(ends[0]), b = own(ends[1]);
        double share = -low / long_;
        lies(a[0] + (b[0] - a[0]) * share, a[1] + (b[1] - a[1]) * share, a[2] + (b[2] - a[2]) * share, b[0] - a[0], b[1] - a[1], b[2] - a[2], front[0], front[1] + 0.02, front[2]);
        // (what is flat on it comes to lie flat)
        front[1] += ((front[1] >= 0 ? 1 : -1) - front[1]) * Math.min(1, dt * 3);
        put();
        return hard;
    }

    private double[] own(double[] p) {
        double x = p[0] - stands[12], y = p[1] - stands[13], z = p[2] - stands[14];
        double[] out = new double[3];
        for (int k = 0; k < 3; k++) out[k] = x * stands[k * 4] + y * stands[k * 4 + 1] + z * stands[k * 4 + 2];
        return out;
    }
}
