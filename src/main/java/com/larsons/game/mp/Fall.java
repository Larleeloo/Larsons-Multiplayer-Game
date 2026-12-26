package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Rays;

/**
 * A body that nobody holds up any more: it goes on the way it went, is thrown the way it was struck, and comes to lie on the
 * ground as it happens to. Eighteen points joined by rods - hips, chest, head, limbs - that bounce off the room; the body's
 * bones follow them ({@link #into}). It begins in whatever pose the body was in.
 */
final class Fall extends Down {

    private static final int HIPS = 0, CHEST = 1, NECK = 2, HEAD = 3, ARMS = 4, ELBOWS = 6, WRISTS = 8, THIGHS = 10, KNEES = 12, ANKLES = 14, TOES = 16, ALL = 18;
    /** How thick it is at each of them, metres. */
    private static final double[] THICK = {0.10, 0.11, 0.07, 0.10, 0.07, 0.07, 0.045, 0.045, 0.04, 0.04, 0.09, 0.09, 0.055, 0.055, 0.05, 0.05, 0.03, 0.03};
    /** How heavy, against each other. */
    private static final double[] WEIGHS = {0.5, 0.45, 0.7, 0.8, 0.8, 0.8, 1.4, 1.4, 1.8, 1.8, 0.7, 0.7, 1.1, 1.1, 1.4, 1.4, 2.0, 2.0};
    private static final double STEP = 1 / 120.0, GRAVITY = 13.5;

    /** A rod between two points: as long as it was (or no shorter than {@code long_} if {@code least}), and how firmly. */
    private record Rod(int a, int b, double long_, double firm, boolean least) {}

    private final Limbs limbs;
    private final Rays rays;
    private final float[] stands;
    private final double[][] at = new double[ALL][3], was = new double[ALL][3], first = new double[ALL][3];
    private final double[] floor = new double[ALL];
    private final Rod[] rods;
    private final double[] light = WEIGHS.clone(), thick = new double[ALL];
    /** How each of its bones was turned when it began, and those of its back. */
    private final double[][] turns, back = new double[3][];
    private final Bvh.Hit hit = new Bvh.Hit();
    private double left;

    /**
     * Of the body whose bones {@code limbs} has just posed and which stands at {@code stands}; it was going (vx, vy, vz), and is
     * struck at {@code where} (null: nowhere) with ({@code hx}, {@code hy}, {@code hz}) metres a second. {@code legs}: how much lighter than a
     * body's its legs are (one that has none to speak of is not held down by them). {@code size}: how large it is against a man, {@code girth}: how thick its trunk is, {@code crown}: where the
     * middle of its head is from its joint, in the head's own axes.
     */
    Fall(Limbs limbs, float[] stands, Rays rays, double vx, double vy, double vz, double[] where, double hx, double hy, double hz, double legs, double size, double girth, double[] crown) {
        this.limbs = limbs;
        this.rays = rays;
        this.stands = stands.clone();
        for (int i = KNEES; i < ALL; i++) light[i] *= legs;
        for (int i = 0; i < ALL; i++) thick[i] = THICK[i] * (i == HIPS || i == CHEST ? girth : size);
        int[] bones = {limbs.hips, limbs.spine[2], limbs.neck, limbs.head, limbs.arm[0], limbs.arm[1], limbs.fore[0], limbs.fore[1], limbs.hand[0], limbs.hand[1],
                limbs.thigh[0], limbs.thigh[1], limbs.shin[0], limbs.shin[1], limbs.foot[0], limbs.foot[1], limbs.toes[0], limbs.toes[1]};
        turns = new double[ALL][];
        double[] head = new double[3];
        for (int i = 0; i < ALL; i++) {
            limbs.at(bones[i], first[i]);
            turns[i] = limbs.turn(bones[i], new double[4]);
            if (i == HEAD) {
                // (the middle of the head, not the joint it sits on)
                Limbs.rotate(turns[i], crown[0], crown[1], crown[2], head);
                for (int k = 0; k < 3; k++) first[i][k] += head[k];
            }
            Rags.room(stands, first[i][0], first[i][1], first[i][2], at[i]);
        }
        for (int i = 0; i < 3; i++) back[i] = limbs.turn(limbs.spine[i], new double[4]);
        double wide = Math.max(0.17 * size, 0.13 * girth);
        rods = new Rod[]{
                rod(ARMS, ELBOWS, 1), rod(ELBOWS, WRISTS, 1), rod(ARMS + 1, ELBOWS + 1, 1), rod(ELBOWS + 1, WRISTS + 1, 1),
                rod(THIGHS, KNEES, 1), rod(KNEES, ANKLES, 1), rod(THIGHS + 1, KNEES + 1, 1), rod(KNEES + 1, ANKLES + 1, 1), rod(ANKLES, TOES, 1), rod(ANKLES + 1, TOES + 1, 1),
                rod(HIPS, THIGHS, 1), rod(HIPS, THIGHS + 1, 1), rod(THIGHS, THIGHS + 1, 1), rod(HIPS, CHEST, 0.9), rod(CHEST, NECK, 1), rod(CHEST, ARMS, 1), rod(CHEST, ARMS + 1, 1),
                rod(ARMS, ARMS + 1, 1), rod(NECK, ARMS, 1), rod(NECK, ARMS + 1, 1), rod(NECK, HEAD, 1),
                // what keeps the back a back and the neck a neck, and lets them bend
                rod(THIGHS, CHEST, 0.35), rod(THIGHS + 1, CHEST, 0.35), rod(THIGHS, ARMS, 0.06), rod(THIGHS + 1, ARMS + 1, 0.06), rod(THIGHS, ARMS + 1, 0.05), rod(THIGHS + 1, ARMS, 0.05),
                rod(HEAD, ARMS, 0.06), rod(HEAD, ARMS + 1, 0.06), rod(HEAD, CHEST, 0.08),
                least(THIGHS, ANKLES, 0.52), least(THIGHS + 1, ANKLES + 1, 0.52), least(ARMS, WRISTS, 0.40), least(ARMS + 1, WRISTS + 1, 0.40), least(KNEES, TOES, 0.85), least(KNEES + 1, TOES + 1, 0.85),
                new Rod(KNEES, KNEES + 1, 0.12 * size, 0.5, true), new Rod(ANKLES, ANKLES + 1, 0.10 * size, 0.5, true), new Rod(HEAD, HIPS, 0.42 * size, 0.6, true),
                new Rod(WRISTS, CHEST, wide, 0.5, true), new Rod(WRISTS + 1, CHEST, wide, 0.5, true)};
        for (int i = 0; i < ALL; i++) {
            double near = where == null ? 0 : Math.exp(-(sq(at[i][0] - where[0]) + sq(at[i][1] - where[1]) + sq(at[i][2] - where[2])) / (2 * 0.24 * 0.24));
            double k = 0.18 + 1.0 * near;
            was[i][0] = at[i][0] - (vx + hx * k) * STEP;
            was[i][1] = at[i][1] - (vy + hy * k) * STEP;
            was[i][2] = at[i][2] - (vz + hz * k) * STEP;
        }
    }

    private Rod rod(int a, int b, double firm) {
        return new Rod(a, b, apart(first[a], first[b]), firm, false);
    }

    /** From {@code a} to {@code b} no nearer than {@code share} of the way over the joint between them. */
    private Rod least(int a, int b, double share) {
        return new Rod(a, b, share * (apart(first[a], first[a + 2]) + apart(first[a + 2], first[b])), 0.8, true);
    }

    @Override
    double[] middle(double[] out) {
        for (int k = 0; k < 3; k++) out[k] = (at[HIPS][k] + at[CHEST][k]) / 2;
        return out;
    }

    @Override
    double low() {
        return floor[HIPS] > -1e8 ? floor[HIPS] : at[HIPS][1] - thick[HIPS];
    }

    @Override
    double lands() {
        double v = 0;
        for (int i : new int[]{HIPS, CHEST, HEAD}) if (at[i][1] - floor[i] < thick[i] + 0.03) v = Math.max(v, (was[i][1] - at[i][1]) / STEP);
        return v;
    }

    @Override
    void update(double dt) {
        age += dt;
        // what is under each of them, once a frame
        for (int i = 0; i < ALL; i++) {
            double[] p = at[i];
            floor[i] = rays.hit((float) p[0], (float) (p[1] + 0.35), (float) p[2], 0, -1, 0, 3.5f, hit) && hit.ny > 0.3 ? p[1] + 0.35 - hit.t : -1e9;
        }
        left = Math.min(0.1, left + dt);
        for (; left >= STEP; left -= STEP) step();
    }

    private void step() {
        double keep = 0.996;
        for (int i = 0; i < ALL; i++) {
            double[] p = at[i], o = was[i];
            double vx = (p[0] - o[0]) * keep, vy = (p[1] - o[1]) * keep, vz = (p[2] - o[2]) * keep, l = Math.sqrt(vx * vx + vy * vy + vz * vz), most = 16 * STEP;
            if (l > most) {
                vx *= most / l;
                vy *= most / l;
                vz *= most / l;
                l = most;
            }
            // not through a wall
            if (l > 0.012 && (i == CHEST || i == HIPS || i == HEAD || i == KNEES || i == KNEES + 1 || i == WRISTS || i == WRISTS + 1)
                    && rays.hit((float) p[0], (float) p[1], (float) p[2], (float) (vx / l), (float) (vy / l), (float) (vz / l), (float) (l + thick[i]), hit) && Math.abs(hit.ny) < 0.7) {
                double in = vx * hit.nx + vy * hit.ny + vz * hit.nz;
                if (in < 0) {
                    vx -= 1.2 * in * hit.nx;
                    vy -= 1.2 * in * hit.ny;
                    vz -= 1.2 * in * hit.nz;
                }
            }
            System.arraycopy(p, 0, o, 0, 3);
            p[0] += vx;
            p[1] += vy - GRAVITY * STEP * STEP;
            p[2] += vz;
        }
        for (int again = 0; again < 8; again++) {
            for (Rod r : rods) {
                double[] a = at[r.a], b = at[r.b];
                double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], d = Math.max(1e-6, Math.sqrt(dx * dx + dy * dy + dz * dz));
                if (r.least && d >= r.long_) continue;
                double wa = light[r.a], wb = light[r.b], k = (d - r.long_) / d * r.firm / (wa + wb);
                a[0] += dx * k * wa;
                a[1] += dy * k * wa;
                a[2] += dz * k * wa;
                b[0] -= dx * k * wb;
                b[1] -= dy * k * wb;
                b[2] -= dz * k * wb;
            }
            for (int s = 0; s < 2; s++) knee(s);
            for (int i = 0; i < ALL; i++) {
                double low = floor[i] + thick[i];
                if (at[i][1] >= low) continue;
                at[i][1] = low;
                // the ground holds it
                double hold = again == 0 ? 0.42 : 0;
                at[i][0] += (was[i][0] - at[i][0]) * hold;
                at[i][2] += (was[i][2] - at[i][2]) * hold;
                if (was[i][1] < low) was[i][1] += (low - was[i][1]) * 0.8;
            }
        }
    }

    /** A knee does not bend the other way: it stays ahead of the line from the hip to the ankle. */
    private void knee(int s) {
        double[] h = at[THIGHS + s], k = at[KNEES + s], a = at[ANKLES + s], l = at[THIGHS], r = at[THIGHS + 1], up = at[CHEST], m = at[HIPS];
        double[] fwd = Limbs.cross(l[0] - r[0], l[1] - r[1], l[2] - r[2], up[0] - m[0], up[1] - m[1], up[2] - m[2]);
        double fl = Math.sqrt(fwd[0] * fwd[0] + fwd[1] * fwd[1] + fwd[2] * fwd[2]);
        if (fl < 1e-6) return;
        double dx = a[0] - h[0], dy = a[1] - h[1], dz = a[2] - h[2], d2 = Math.max(1e-9, dx * dx + dy * dy + dz * dz);
        // ahead, square to the leg
        double along = (fwd[0] * dx + fwd[1] * dy + fwd[2] * dz) / d2;
        double fx = fwd[0] - dx * along, fy = fwd[1] - dy * along, fz = fwd[2] - dz * along, n = Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (n < 0.25 * fl) return;
        double t = ((k[0] - h[0]) * dx + (k[1] - h[1]) * dy + (k[2] - h[2]) * dz) / d2;
        double off = ((k[0] - h[0] - dx * t) * fx + (k[1] - h[1] - dy * t) * fy + (k[2] - h[2] - dz * t) * fz) / n, miss = 0.012 - off;
        if (miss <= 0) return;
        miss *= 0.35 / n;
        for (int q = 0; q < 3; q++) {
            double by = (q == 0 ? fx : q == 1 ? fy : fz) * miss;
            k[q] += by;
            h[q] -= by * 0.5;
            a[q] -= by * 0.5;
        }
    }

    // ---- and the bones after them

    /** A point as the body has it. */
    private double[] own(int i) {
        double x = at[i][0] - stands[12], y = at[i][1] - stands[13], z = at[i][2] - stands[14];
        double[] out = new double[3];
        for (int k = 0; k < 3; k++) out[k] = x * stands[k * 4] + y * stands[k * 4 + 1] + z * stands[k * 4 + 2];
        return out;
    }

    @Override
    void into() {
        double[][] p = new double[ALL][];
        for (int i = 0; i < ALL; i++) p[i] = own(i);
        double[] hips = Limbs.then(inverse(axes(first[THIGHS], first[THIGHS + 1], first[HIPS], first[CHEST])), axes(p[THIGHS], p[THIGHS + 1], p[HIPS], p[CHEST]));
        double[] chest = Limbs.then(inverse(axes(first[ARMS], first[ARMS + 1], first[CHEST], first[NECK])), axes(p[ARMS], p[ARMS + 1], p[CHEST], p[NECK]));
        limbs.move(limbs.hips, p[HIPS][0] - limbs.x(limbs.hips), p[HIPS][1] - limbs.y(limbs.hips), p[HIPS][2] - limbs.z(limbs.hips));
        limbs.set(limbs.hips, Limbs.then(turns[HIPS], hips));
        for (int i = 0; i < 3; i++) limbs.set(limbs.spine[i], Limbs.then(back[i], Limbs.between(hips, chest, (i + 1) / 3.0, new double[4])));
        double[] skull = follow(chest, NECK, HEAD, p);
        limbs.set(limbs.neck, Limbs.then(turns[NECK], Limbs.between(chest, skull, 0.6, new double[4])));
        limbs.set(limbs.head, Limbs.then(turns[HEAD], skull));
        for (int s = 0; s < 2; s++) {
            double[] upper = follow(chest, ARMS + s, ELBOWS + s, p), fore = follow(upper, ELBOWS + s, WRISTS + s, p);
            limbs.set(limbs.arm[s], Limbs.then(turns[ARMS + s], upper));
            limbs.set(limbs.fore[s], Limbs.then(turns[ELBOWS + s], fore));
            limbs.set(limbs.hand[s], Limbs.then(turns[WRISTS + s], fore));
            double[] thigh = follow(hips, THIGHS + s, KNEES + s, p), shin = follow(thigh, KNEES + s, ANKLES + s, p), foot = follow(shin, ANKLES + s, TOES + s, p);
            limbs.set(limbs.thigh[s], Limbs.then(turns[THIGHS + s], thigh));
            limbs.set(limbs.shin[s], Limbs.then(turns[KNEES + s], shin));
            limbs.set(limbs.foot[s], Limbs.then(turns[ANKLES + s], foot));
        }
    }

    /** How the piece from a to b has turned since the beginning: as what it hangs from has, and then the shortest way onto where it lies. */
    private double[] follow(double[] parent, int a, int b, double[][] p) {
        double[] d = Limbs.rotate(parent, first[b][0] - first[a][0], first[b][1] - first[a][1], first[b][2] - first[a][2], new double[3]);
        return Limbs.then(parent, Limbs.onto(d[0], d[1], d[2], p[b][0] - p[a][0], p[b][1] - p[a][1], p[b][2] - p[a][2]));
    }

    /** The turn of a trunk: from its right to its left, and up. */
    private static double[] axes(double[] left, double[] right, double[] low, double[] high) {
        double[] y = unit(high[0] - low[0], high[1] - low[1], high[2] - low[2]), x = {left[0] - right[0], left[1] - right[1], left[2] - right[2]};
        double[] z = Limbs.cross(x[0], x[1], x[2], y[0], y[1], y[2]);
        z = unit(z[0], z[1], z[2]);
        x = Limbs.cross(y[0], y[1], y[2], z[0], z[1], z[2]);
        return Limbs.turn(x, y, z, new double[4]);
    }

    private static double[] unit(double x, double y, double z) {
        double l = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[]{x / l, y / l, z / l};
    }

    private static double[] inverse(double[] q) {
        return new double[]{-q[0], -q[1], -q[2], q[3]};
    }

    private static double apart(double[] a, double[] b) {
        return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
    }

    private static double sq(double d) {
        return d * d;
    }
}
