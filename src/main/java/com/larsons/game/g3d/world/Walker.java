package com.larsons.game.g3d.world;

import java.util.Arrays;
import java.util.function.IntPredicate;

/**
 * Someone walking about a {@link Room}: stopped by its walls, up its steps and over its rubble, but not down its holes.
 * Feet for the test rooms; sprinting, sliding, jumping and everyone else's place are for the game's own movement.
 *
 * <p>The body is a post as wide as shoulders that begins above the knee: what is lower is stepped on, what is higher
 * stops it or slides it along. The ground is felt for with rays under both feet, and what the eyes ride on ({@link
 * #ride}) follows it smoothly.
 */
public final class Walker {

    /** Half as wide as the shoulders; how high a step may be; how far down the next may be; from the soles to the crown. */
    static final double WIDE = 0.3, STEP = 0.5, DROP = 0.7, TALL = 1.8;
    /** The heights at which the body is as wide as that all round. */
    private static final double[] ROUND = {STEP + WIDE, STEP + WIDE + 0.35, TALL - WIDE};
    /** The furthest it goes at once, so that no wall is passed through. */
    private static final double AT_ONCE = 0.12;

    private final Rays rays;
    private final float[] places;
    private final int[] triangles;
    /** Which triangles give way (grass), and the part of the floor that may be walked on (null: all of it). */
    private final IntPredicate gives;
    private final float[] within;
    private final Bvh.Hit hit = new Bvh.Hit();
    private int[] near = new int[256];
    private int nears;
    private final double[] push = new double[2];

    /** Where the feet are. */
    public double x, y, z;
    /** The height the eyes are carried from: the feet's, without the jolts. */
    public double ride;

    public Walker(Room room) {
        this(room.rays, room.places, room.triangles, t -> room.surface(t).sways, room.file.walk);
    }

    /** ... or on these triangles, between {@code least} and {@code most} (x, z), where what one walks on is simpler than what is to be seen of it. */
    public Walker(Bvh rays, float[] places, int[] triangles, double[] least, double[] most) {
        this(rays, places, triangles, t -> false, new float[]{(float) (least[0] + WIDE), (float) (least[1] + WIDE), (float) (most[0] - WIDE), (float) (most[1] - WIDE)});
    }

    Walker(Rays rays, float[] places, int[] triangles, IntPredicate gives, float[] within) {
        this.rays = rays;
        this.places = places;
        this.triangles = triangles;
        this.gives = gives;
        this.within = within;
    }

    /** Stand on the ground at (x, z), looked for from {@code high} down. False: there is none, and nobody moved. */
    public boolean stand(double x, double z, double high) {
        double g = ground(x, z, high, 6);
        if (Double.isNaN(g)) return false;
        this.x = x;
        this.z = z;
        y = ride = g;
        return true;
    }

    /** Go (dx, dz), as far as the room lets one. */
    public void walk(double dx, double dz) {
        int n = (int) Math.ceil(Math.hypot(dx, dz) / AT_ONCE);
        for (int i = 0; i < n; i++) {
            // (what cannot be stepped down from is walked along, like a wall)
            if (!step(dx / n, dz / n) && !step(dx / n, 0) && !step(0, dz / n)) return;
        }
    }

    /** The eyes catch up with the feet. */
    public void update(double dt) {
        ride += (y - ride) * (1 - Math.exp(-dt * 11));
    }

    private boolean step(double dx, double dz) {
        double nx = x + dx, nz = z + dz;
        if (within != null) {
            nx = Math.max(within[0], Math.min(within[2], nx));
            nz = Math.max(within[1], Math.min(within[3], nz));
        }
        if (dx * dx + dz * dz < 1e-12) return false;
        if (!free(nx, nz)) return false;
        nx = push[0];
        nz = push[1];
        double g = ground(nx, nz, y + STEP, STEP + DROP);
        if (Double.isNaN(g)) return false;
        x = nx;
        z = nz;
        y = g;
        return true;
    }

    /** The highest ground under both feet at (x, z), no higher than {@code high} and at most {@code deep} below it; NaN: none. */
    private double ground(double px, double pz, double high, double deep) {
        double best = Double.NaN;
        int met = 0;
        for (int i = 0; i < 7; i++) {
            double r = i == 0 ? 0 : 0.16, a = i * Math.PI / 3, h = down(px + r * Math.cos(a), high, pz + r * Math.sin(a), deep);
            if (Double.isNaN(h)) continue;
            met++;
            if (!(best >= h)) best = h;
        }
        return met < 4 ? Double.NaN : best;
    }

    private double down(double px, double py, double pz, double deep) {
        double from = py, left = deep;
        for (int i = 0; i < 8 && left > 0; i++) {
            if (!rays.hit((float) px, (float) from, (float) pz, 0, -1, 0, (float) left, hit)) return Double.NaN;
            if (!gives.test(hit.triangle)) return from - hit.t;
            from -= hit.t + 1e-3;               // through the grass
            left -= hit.t + 1e-3;
        }
        return Double.NaN;
    }

    /** Whether the body has room at (px, pz) once what it touches has pushed it aside, and ({@link #push}) where that is. */
    private boolean free(double px, double pz) {
        double wide = WIDE + 0.15;
        float[] lo = {(float) (px - wide), (float) (y + STEP), (float) (pz - wide)}, hi = {(float) (px + wide), (float) (y + TALL), (float) (pz + wide)};
        nears = 0;
        rays.within(lo, hi, t -> {
            if (gives.test(t)) return;
            if (nears == near.length) near = Arrays.copyOf(near, nears * 2);
            near[nears++] = t;
        });
        push[0] = px;
        push[1] = pz;
        for (int round = 0; round < 8; round++) {
            double most = 0, mx = 0, mz = 0;
            for (int i = 0; i < nears; i++) {
                for (double h : ROUND) {
                    double by = nearest(near[i], push[0], y + h, push[1]);
                    if (by > most) {
                        most = by;
                        mx = dx;
                        mz = dz;
                    }
                }
            }
            if (most < 1e-4) return true;
            push[0] += mx * most;
            push[1] += mz * most;
            if (Math.hypot(push[0] - px, push[1] - pz) > wide - WIDE) return false;     // squeezed: beyond what was looked at
        }
        return false;
    }

    /** The level way out of what {@link #nearest} looked at last. */
    private double dx, dz;

    /** How far a ball as wide as the body round (cx, cy, cz) must go to the side, along (dx, dz), to be clear of triangle {@code t}: 0, if it is. */
    private double nearest(int t, double cx, double cy, double cz) {
        float[] p = places;
        int a = triangles[t * 3] * 3, b = triangles[t * 3 + 1] * 3, c = triangles[t * 3 + 2] * 3;
        double[] q = out;
        closest(p[a], p[a + 1], p[a + 2], p[b], p[b + 1], p[b + 2], p[c], p[c + 1], p[c + 2], cx, cy, cz, q);
        double x = cx - q[0], h = cy - q[1], z = cz - q[2], flat = Math.sqrt(x * x + z * z), room = WIDE * WIDE - h * h;
        if (room <= 0 || flat * flat >= room || flat < 1e-6) return 0;
        dx = x / flat;
        dz = z / flat;
        return Math.sqrt(room) - flat;
    }

    private final double[] out = new double[3];

    /** The point of triangle (a, b, c) closest to p, into {@code q}. */
    static void closest(double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz,
                        double px, double py, double pz, double[] q) {
        double abx = bx - ax, aby = by - ay, abz = bz - az, acx = cx - ax, acy = cy - ay, acz = cz - az;
        double apx = px - ax, apy = py - ay, apz = pz - az;
        double d1 = abx * apx + aby * apy + abz * apz, d2 = acx * apx + acy * apy + acz * apz;
        double v, w;
        if (d1 <= 0 && d2 <= 0) {
            v = w = 0;
        } else {
            double bpx = px - bx, bpy = py - by, bpz = pz - bz;
            double d3 = abx * bpx + aby * bpy + abz * bpz, d4 = acx * bpx + acy * bpy + acz * bpz;
            double cpx = px - cx, cpy = py - cy, cpz = pz - cz;
            double d5 = abx * cpx + aby * cpy + abz * cpz, d6 = acx * cpx + acy * cpy + acz * cpz;
            double vc = d1 * d4 - d3 * d2, vb = d5 * d2 - d1 * d6, va = d3 * d6 - d5 * d4;
            if (d3 >= 0 && d4 <= d3) {
                v = 1;
                w = 0;
            } else if (d6 >= 0 && d5 <= d6) {
                v = 0;
                w = 1;
            } else if (vc <= 0 && d1 >= 0 && d3 <= 0) {
                v = d1 / (d1 - d3);
                w = 0;
            } else if (vb <= 0 && d2 >= 0 && d6 <= 0) {
                v = 0;
                w = d2 / (d2 - d6);
            } else if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
                w = (d4 - d3) / (d4 - d3 + (d5 - d6));
                v = 1 - w;
            } else {
                double k = 1 / (va + vb + vc);
                v = vb * k;
                w = vc * k;
            }
        }
        q[0] = ax + abx * v + acx * w;
        q[1] = ay + aby * v + acy * w;
        q[2] = az + abz * v + acz * w;
    }
}
