package com.larsons.game.shooter;

/**
 * The shape of a monster that is not just an upright post with a head on it: what of it a shot can meet, rods with round ends that lie the
 * way its body does and turn with it; and what of it stands in a player's way. Some of its rods are weak spots, and a few of those are open
 * only while it does certain things ({@link Monster#state}).
 *
 * <p>In its own axes: x to its left, y up, z ahead, from the ground between its feet. The host and every player's computer work with the
 * same one and come to the same to the last bit.
 */
final class Shape {

    /**
     * One rod from one end to the other, {@code thick} metres to each side. {@code open}: the states in which it is a weak spot, a bit each (0: never); {@code there}: those in which it
     * is there at all, for a body that lies otherwise in some of them.
     */
    record Rod(double x0, double y0, double z0, double x1, double y1, double z1, double thick, long open, long there) {
        /** Whether it is there while its monster does {@code state}. */
        boolean there(int state) {
            return (there >>> state & 1) != 0;
        }

        Rod only(long states) {
            return new Rod(x0, y0, z0, x1, y1, z1, thick, open, states);
        }
    }

    /** What blocks the way: an upright post so far {@code ahead} of its middle. */
    record Post(double ahead, double wide, double tall) {}

    /** Always open; and never. */
    static final long ALWAYS = -1, NEVER = 0;

    final Rod[] rods;
    final Post[] posts;
    /** A ball that all of it is in: so high over its feet, and so far round that. */
    final double middle, reach;
    /** Which rod is its trunk: the thickest that is never a weak spot. */
    final int thick;

    private Shape(Post[] posts, Rod... rods) {
        this.rods = rods;
        this.posts = posts;
        double low = 1e9, high = -1e9;
        for (Rod r : rods) {
            low = Math.min(low, Math.min(r.y0, r.y1) - r.thick);
            high = Math.max(high, Math.max(r.y0, r.y1) + r.thick);
        }
        middle = (low + high) / 2;
        double far = 0;
        for (Rod r : rods) {
            far = Math.max(far, Math.sqrt(r.x0 * r.x0 + (r.y0 - middle) * (r.y0 - middle) + r.z0 * r.z0) + r.thick);
            far = Math.max(far, Math.sqrt(r.x1 * r.x1 + (r.y1 - middle) * (r.y1 - middle) + r.z1 * r.z1) + r.thick);
        }
        reach = far;
        int most = -1;
        for (int i = 0; i < rods.length; i++) if (rods[i].open == NEVER && (most < 0 || rods[i].thick > rods[most].thick)) most = i;
        thick = Math.max(0, most);
    }

    /** Where the middle of rod {@code i} is in the room, of one that is where {@code at} says: x, y, z into {@code out}. */
    void middle(int i, Trail.Spot at, double[] out) {
        Rod r = rods[i];
        double x = (r.x0 + r.x1) / 2, z = (r.z0 + r.z1) / 2, c = StrictMath.cos(at.yaw), s = StrictMath.sin(at.yaw);
        out[0] = at.x + x * c + z * s;
        out[1] = at.y + (r.y0 + r.y1) / 2;
        out[2] = at.z + z * c - x * s;
    }

    private static Rod rod(double x0, double y0, double z0, double x1, double y1, double z1, double thick) {
        return new Rod(x0, y0, z0, x1, y1, z1, thick, NEVER, ALWAYS);
    }

    private static Rod ball(double x, double y, double z, double thick, long open) {
        return new Rod(x, y, z, x, y, z, thick, open, ALWAYS);
    }

    private static Post[] posts(double... of) {
        Post[] p = new Post[of.length / 3];
        for (int i = 0; i < p.length; i++) p[i] = new Post(of[i * 3], of[i * 3 + 1], of[i * 3 + 2]);
        return p;
    }

    /** These states, a bit each. */
    static long states(int... which) {
        long l = 0;
        for (int s : which) l |= 1L << s;
        return l;
    }

    /** Half a zombie on its hands: its head goes ahead, low over the ground. (It is in nobody's way: one steps over it.) */
    static Shape crawler() {
        return new Shape(posts(), ball(0, 0.44, 0.44, 0.17, ALWAYS), rod(0, 0.32, 0.22, 0, 0.17, -0.52, 0.19));
    }

    static Shape hound() {
        return new Shape(posts(0.30, 0.26, 0.95, -0.32, 0.24, 0.90), ball(0, 0.86, 0.72, 0.18, ALWAYS), rod(0, 0.68, 0.36, 0, 0.64, -0.42, 0.20),
                rod(0, 0.10, 0.32, 0, 0.55, 0.32, 0.13), rod(0, 0.10, -0.38, 0, 0.55, -0.38, 0.13));
    }

    static Shape gravedigger() {
        return new Shape(posts(0, 0.60, 2.60), ball(0, 2.33, 0.30, 0.25, ALWAYS), rod(0, 1.45, 0, 0, 1.70, 0.04, 0.50), rod(0, 0.30, 0, 0, 1.05, 0, 0.34));
    }

    /** What is under its hood is open while its scythe is up, or stuck in the ground. */
    static Shape reaper() {
        return new Shape(posts(0, 0.70, 4.6), ball(0, 4.42, 0.42, 0.46, states(Monster.SWEEP, Monster.REAP, Monster.DAZED)), rod(0, 0.90, 0, 0, 3.75, 0.10, 0.62), rod(-0.75, 3.70, 0.1, 0.75, 3.70, 0.1, 0.30));
    }

    /** The light between its ribs is open once it has run itself dizzy: it is on its knees then, and all that is ahead of its hips lies lower. */
    static Shape beast() {
        long dizzy = states(Monster.DAZED), up = ~dizzy;
        return new Shape(posts(1.55, 0.85, 2.7, 0, 0.90, 2.7, -1.5, 0.80, 2.5), ball(0.62, 1.14, 0.12, 0.58, dizzy).only(dizzy), ball(-0.62, 1.14, 0.12, 0.58, dizzy).only(dizzy),
                rod(0, 1.90, 1.55, 0, 1.75, -1.55, 0.80).only(up), ball(0, 1.70, 2.70, 0.52, NEVER).only(up), rod(0.80, 0.15, 1.45, 0.60, 1.60, 1.35, 0.20).only(up),
                rod(-0.80, 0.15, 1.45, -0.60, 1.60, 1.35, 0.20).only(up), rod(0, 1.22, 1.50, 0, 1.68, -1.50, 0.80).only(dizzy), ball(0, 0.88, 2.55, 0.52, NEVER).only(dizzy),
                rod(0.76, 0.15, 1.60, 0.62, 0.95, 1.45, 0.24).only(dizzy), rod(-0.76, 0.15, 1.60, -0.62, 0.95, 1.45, 0.24).only(dizzy),
                rod(0.95, 0.15, 0, 0.70, 1.50, 0, 0.18), rod(-0.95, 0.15, 0, -0.70, 1.50, 0, 0.18), rod(0.80, 0.15, -1.55, 0.60, 1.50, -1.40, 0.20), rod(-0.80, 0.15, -1.55, -0.60, 1.50, -1.40, 0.20));
    }

    /** The furnace on its back is always open to whoever gets round there. */
    static Shape sexton() {
        return new Shape(posts(0, 1.00, 3.4), ball(0, 2.05, -0.92, 0.46, ALWAYS), rod(0, 1.90, 0, 0, 2.60, 0, 0.78), rod(0.54, 0.20, 0.05, 0.50, 1.40, 0, 0.27), rod(-0.54, 0.20, 0.05, -0.50, 1.40, 0, 0.27),
                rod(1.12, 2.35, 0.05, 1.10, 1.85, 1.35, 0.26), rod(-1.12, 2.35, 0.05, -1.10, 1.85, 1.35, 0.26), rod(0, 3.35, 0, 0, 4.00, 0, 0.22));
    }

    /** The rod that is a weak spot while it does {@code state}; -1: there is none just now. */
    int weak(int state) {
        for (int i = 0; i < rods.length; i++) if ((rods[i].open >>> state & 1) != 0) return i;
        return -1;
    }

    /**
     * How far along ({@code wx}, {@code wy}, {@code wz}) (unit length) from ({@code x}, {@code y}, {@code z}) rod {@code i} is met, all of it in its own axes and
     * {@code more} metres thicker; {@link Double#MAX_VALUE}: it is not.
     */
    double meets(int i, double x, double y, double z, double wx, double wy, double wz, double more) {
        Rod r = rods[i];
        double bx = r.x1 - r.x0, by = r.y1 - r.y0, bz = r.z1 - r.z0, thick = r.thick + more;
        double ox = x - r.x0, oy = y - r.y0, oz = z - r.z0, bb = bx * bx + by * by + bz * bz;
        if (bb < 1e-12) return ball(ox, oy, oz, wx, wy, wz, thick);
        double bw = bx * wx + by * wy + bz * wz, bo = bx * ox + by * oy + bz * oz, wo = wx * ox + wy * oy + wz * oz, oo = ox * ox + oy * oy + oz * oz;
        double a = bb - bw * bw, b = bb * wo - bo * bw, c = bb * oo - bo * bo - thick * thick * bb, best = Double.MAX_VALUE;
        if (a > 1e-9 * bb) {
            double d = b * b - a * c;
            if (d > 0) {
                double t = (-b - Math.sqrt(d)) / a, at = bo + t * bw;
                if (at > 0 && at < bb) {
                    if (t >= 0) return t;
                    // (from within it)
                    if (c < 0) return 0;
                }
            }
        }
        best = Math.min(best, ball(ox, oy, oz, wx, wy, wz, thick));
        return Math.min(best, ball(ox - bx, oy - by, oz - bz, wx, wy, wz, thick));
    }

    private static double ball(double x, double y, double z, double wx, double wy, double wz, double r) {
        double b = x * wx + y * wy + z * wz, c = x * x + y * y + z * z - r * r, d = b * b - c;
        if (d <= 0) return Double.MAX_VALUE;
        double t = -b - Math.sqrt(d);
        return t >= 0 ? t : c < 0 ? 0 : Double.MAX_VALUE;
    }
}
