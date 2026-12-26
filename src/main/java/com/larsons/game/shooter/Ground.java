package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;

import java.util.Arrays;
import java.util.List;

/**
 * What a room of the looter-shooter is to walk on and to run into: triangles, each made of something ({@link Kind}), and
 * a tree to find the few that matter. A room here has hills, stairs, rubble and ledges, where the arcade's {@link
 * com.larsons.game.lobby.World} is a flat floor with boxes on it.
 *
 * <p>The host and every player's computer hold the same one and must work out the same steps on it to the last bit
 * ({@link Motion}): so there are no clocks here, no randomness and no threads, and where two triangles serve as well,
 * the first in the list is taken. Asked from as many threads at once as one likes, each with a {@link Feel} of its own.
 *
 * <p>A player is two shapes to it. The body is an upright post, round at both ends, that begins above the knee: what it
 * meets is a wall ({@link #aside}). What lies lower is stepped on: the feet are a ball let down until it rests on
 * something ({@link #under}), so that stairs and rubble are walked over smoothly rather than bumped into.
 */
public final class Ground {

    /** What something is made of, underfoot and where a shot meets it. */
    public enum Kind {
        STONE(1), WOOD(1), METAL(1), EARTH(1),
        /** Slows whoever wades through it to two thirds. */
        MUD(2 / 3.0);

        /** How fast one goes on it, a share of one's speed. */
        public final double speed;

        Kind(double speed) {
            this.speed = speed;
        }
    }

    /**
     * Some of a room's triangles, all of one kind: three numbers a corner, three corners a triangle; and the way each
     * corner faces, three numbers again, which only whoever draws it asks for.
     */
    public record Part(String name, Kind kind, float[] places, float[] ways, int[] triangles) {}

    /** Ground that rises more steeply than this (the upward share of its way out: 50 degrees) cannot be stood on. */
    static final double STEEP = 0.6428;
    /** Nothing there. */
    static final double NONE = Double.NEGATIVE_INFINITY;
    /** Two heights no farther apart than this are the same place: the one that can be stood on is taken. */
    private static final double LEVEL = 0.02;

    /** What one who asks keeps for himself, and what he was told last: one for each thread. */
    public static final class Feel {
        /** For shots and looks. */
        public final Bvh.Hit ray = new Bvh.Hit();
        private int[] near = new int[256];
        private int nears;
        /** {@link #under}: how high it is, which triangle, whether it is too steep to stand on, and the way out of it. */
        public double height;
        public int triangle;
        public boolean steep;
        public double nx, ny, nz;
        /** {@link #aside}: where there is room. */
        public double x, z;
        /** ... and the way one was pushed last, or ({@link #deep}) the way out of what is in the way: level, unit length; 0, 0: none. */
        public double px, pz;
        // the nearest point of a triangle, and the point of the post it is nearest to
        private double qx, qy, qz, qh;
        private final float[] lo = new float[3], hi = new float[3];
    }

    /** All corners, three numbers each, and all triangles, three corners each. */
    public final float[] places;
    public final int[] triangles;
    /** For shots, looks and lights. */
    public final Bvh rays;
    /** The part of it that is played in: least x and z, most x and z; nobody gets out of it, whatever its walls say. */
    public final double minX, minZ, maxX, maxZ;
    /** Its lowest and its highest corner. */
    public final double lowest, highest;
    private final byte[] kinds;
    /** The way out of each triangle, turned up. */
    private final float[] ways;

    /** All of it is played in. */
    public Ground(List<Part> parts) {
        this(parts, null);
    }

    /** ... or only what lies between {@code limits}, least x and z, most x and z: nobody gets over the last wall, and yet shots and looks do. */
    public Ground(List<Part> parts, double[] limits) {
        int corners = 0, count = 0;
        for (Part p : parts) {
            corners += p.places.length;
            count += p.triangles.length;
        }
        if (count == 0) throw new IllegalArgumentException("a room with no ground");
        places = new float[corners];
        triangles = new int[count];
        kinds = new byte[count / 3];
        int c = 0, t = 0;
        for (Part p : parts) {
            System.arraycopy(p.places, 0, places, c, p.places.length);
            Arrays.fill(kinds, t / 3, (t + p.triangles.length) / 3, (byte) p.kind.ordinal());
            for (int i : p.triangles) triangles[t++] = i + c / 3;
            c += p.places.length;
        }
        ways = new float[count];
        for (int i = 0; i < count; i += 3) {
            int a = triangles[i] * 3, b = triangles[i + 1] * 3, d = triangles[i + 2] * 3;
            double ux = places[b] - places[a], uy = places[b + 1] - places[a + 1], uz = places[b + 2] - places[a + 2];
            double vx = places[d] - places[a], vy = places[d + 1] - places[a + 1], vz = places[d + 2] - places[a + 2];
            double x = uy * vz - uz * vy, y = uz * vx - ux * vz, z = ux * vy - uy * vx;
            double l = Math.sqrt(x * x + y * y + z * z);
            l = l < 1e-20 ? 0 : (y < 0 ? -1 : 1) / l;
            ways[i] = (float) (x * l);
            ways[i + 1] = (float) (y * l);
            ways[i + 2] = (float) (z * l);
        }
        rays = Bvh.of(places, triangles);
        minX = limits == null ? rays.min[0] : limits[0];
        minZ = limits == null ? rays.min[2] : limits[1];
        maxX = limits == null ? rays.max[0] : limits[2];
        maxZ = limits == null ? rays.max[2] : limits[3];
        lowest = rays.min[1];
        highest = rays.max[1];
    }

    /** What triangle {@code t} is made of. */
    public Kind kind(int t) {
        return KINDS[kinds[t]];
    }

    private static final Kind[] KINDS = Kind.values();

    /** A number that differs wherever two of these differ: the host's and a player's are compared before play. */
    public int sum() {
        int h = Arrays.hashCode(places);
        h = h * 31 + Arrays.hashCode(triangles);
        h = h * 31 + Arrays.hashCode(new double[]{minX, minZ, maxX, maxZ});
        return h * 31 + Arrays.hashCode(kinds);
    }

    /**
     * Think only of what may lie in the box from (x0, y0, z0) to (x1, y1, z1): everything asked of {@code f} until the
     * next time must lie within it.
     */
    void near(Feel f, double x0, double y0, double z0, double x1, double y1, double z1) {
        f.lo[0] = (float) x0 - 1e-3f;
        f.lo[1] = (float) y0 - 1e-3f;
        f.lo[2] = (float) z0 - 1e-3f;
        f.hi[0] = (float) x1 + 1e-3f;
        f.hi[1] = (float) y1 + 1e-3f;
        f.hi[2] = (float) z1 + 1e-3f;
        f.nears = 0;
        rays.within(f.lo, f.hi, t -> {
            if (f.nears == f.near.length) f.near = Arrays.copyOf(f.near, f.nears * 2);
            f.near[f.nears++] = t;
        });
    }

    /**
     * Where a ball {@code r} metres in radius comes to rest when it is let down at (x, z): the highest place no higher
     * than {@code high} and no lower than {@code low} (its lowest point), into {@code f}. What reaches above {@code
     * high} is a wall, not a floor. False: there is nothing.
     */
    boolean under(Feel f, double x, double z, double high, double low, double r) {
        double flat = NONE, steep = NONE;
        int onFlat = -1, onSteep = -1;
        for (int i = 0; i < f.nears; i++) {
            int t = f.near[i];
            double h = rest(t, x, z, r, 1);
            if (h > high || h < low) continue;
            if (ways[t * 3 + 1] >= STEEP) {
                if (h > flat) {
                    flat = h;
                    onFlat = t;
                }
            } else if (h > steep) {
                steep = h;
                onSteep = t;
            }
        }
        if (onFlat < 0 && onSteep < 0) {
            f.height = NONE;
            f.triangle = -1;
            return false;
        }
        f.steep = steep > flat + LEVEL;
        f.triangle = f.steep ? onSteep : onFlat;
        f.height = Math.max(flat, steep);
        f.nx = ways[f.triangle * 3];
        f.ny = ways[f.triangle * 3 + 1];
        f.nz = ways[f.triangle * 3 + 2];
        return true;
    }

    /** The highest thing in the column at (x, z) that a ball {@code r} in radius would rest on, none of it above {@code most}; {@link #NONE}. */
    double top(Feel f, double x, double z, double most, double r) {
        double best = NONE;
        for (int i = 0; i < f.nears; i++) {
            double h = rest(f.near[i], x, z, r, 1);
            if (h <= most && h > best) best = h;
        }
        return best;
    }

    /** The lowest thing overhead at (x, z) that a ball {@code r} in radius would meet going up from {@code from}; far up: none. */
    double roof(Feel f, double x, double z, double from, double r) {
        double best = 1e9;
        for (int i = 0; i < f.nears; i++) {
            double h = rest(f.near[i], x, z, r, -1);
            if (h == NONE) continue;
            if (-h >= from && -h < best) best = -h;
        }
        return best;
    }

    /**
     * How high the lowest point of a ball (radius r) let down on triangle {@code t} at (x, z) stops; {@link #NONE}: it
     * goes past. {@code up} -1: the same with the world upside down, heights too.
     */
    private double rest(int t, double x, double z, double r, int up) {
        float[] p = places;
        int a = triangles[t * 3] * 3, b = triangles[t * 3 + 1] * 3, c = triangles[t * 3 + 2] * 3;
        double ax = p[a] - x, az = p[a + 2] - z, bx = p[b] - x, bz = p[b + 2] - z, cx = p[c] - x, cz = p[c + 2] - z;
        if (ax > r && bx > r && cx > r || ax < -r && bx < -r && cx < -r || az > r && bz > r && cz > r || az < -r && bz < -r && cz < -r) return NONE;
        double ay = p[a + 1] * up, by = p[b + 1] * up, cy = p[c + 1] * up;
        double nx = ways[t * 3] * up, ny = ways[t * 3 + 1], nz = ways[t * 3 + 2] * up;
        if (ny > 0.02) {
            // on its face, where that is under the ball's own point
            double px = -r * nx, pz = -r * nz;
            double d = (bx - ax) * (pz - az) - (bz - az) * (px - ax), e = (cx - bx) * (pz - bz) - (cz - bz) * (px - bx),
                    g = (ax - cx) * (pz - cz) - (az - cz) * (px - cx);
            if (d >= 0 && e >= 0 && g >= 0 || d <= 0 && e <= 0 && g <= 0) {
                return ay - ((px - ax) * nx + (pz - az) * nz) / ny + r * ny - r;
            }
        }
        double best = Math.max(corner(ax, ay, az, r), Math.max(corner(bx, by, bz, r), corner(cx, cy, cz, r)));
        best = Math.max(best, edge(ax, ay, az, bx, by, bz, r));
        best = Math.max(best, edge(bx, by, bz, cx, cy, cz, r));
        return Math.max(best, edge(cx, cy, cz, ax, ay, az, r));
    }

    private static double corner(double x, double y, double z, double r) {
        double d = r * r - x * x - z * z;
        return d <= 0 ? NONE : y + Math.sqrt(d) - r;
    }

    /** ... on the edge from a to b, the ball coming down at (0, 0). */
    private static double edge(double ax, double ay, double az, double bx, double by, double bz, double r) {
        double ux = bx - ax, uy = by - ay, uz = bz - az, flat = ux * ux + uz * uz;
        if (flat < 1e-12) return NONE;                          // (upright: its upper end is all there is)
        double l = flat + uy * uy, k = -ax * ux - az * uz, m = ax * ax + az * az;
        double root = k * uy * k * uy - flat * ((m - r * r) * l - k * k);
        if (root <= 0) return NONE;
        double q = (k * uy + Math.sqrt(root)) / flat, s = (k + q * uy) / l;
        return s < 0 || s > 1 ? NONE : ay + q - r;
    }

    /**
     * Push an upright post {@code r} in radius, reaching from {@code low} to {@code high}, out of what it is in at (x,
     * z): to the side, never up. Where it then stands, and which way it was pushed, is in {@code f}. False: it is
     * squeezed, and there is no room near by.
     */
    boolean aside(Feel f, double x, double z, double low, double high, double r) {
        double a = Math.min(low + r, (low + high) / 2), b = Math.max(high - r, a);
        f.x = x;
        f.z = z;
        f.px = f.pz = 0;
        for (int round = 0; round < 8; round++) {
            double most = 1e-4, mx = 0, mz = 0;
            for (int i = 0; i < f.nears; i++) {
                int t = f.near[i];
                double d = nearest(f, t, f.x, f.z, a, b, r);
                if (d >= r * r) continue;
                double ox = f.x - f.qx, oz = f.z - f.qz, up = f.qh - f.qy, level = Math.sqrt(ox * ox + oz * oz);
                double by = Math.sqrt(r * r - up * up) - level;
                // (what is above the head or under the feet rather than beside them is not for pushing: see deep)
                if (by <= most || level < Math.abs(up) * 0.55 && d > 1e-12) continue;
                if (level < 1e-6) {
                    // it goes right through the middle: out the way it faces, unless it is a floor or a ceiling
                    double nx = ways[t * 3], nz = ways[t * 3 + 2], l = Math.sqrt(nx * nx + nz * nz);
                    if (l < 0.5) continue;
                    ox = nx / l;
                    oz = nz / l;
                } else {
                    ox /= level;
                    oz /= level;
                }
                most = by;
                mx = ox;
                mz = oz;
            }
            if (mx == 0 && mz == 0) return true;
            f.x += mx * most;
            f.z += mz * most;
            f.px = mx;
            f.pz = mz;
            double gone = (f.x - x) * (f.x - x) + (f.z - z) * (f.z - z);
            if (gone > r * r) return false;
        }
        return false;
    }

    /**
     * Whether an upright post {@code r} in radius, reaching from {@code low} to {@code high}, has room at (x, z), give or
     * take {@code slack} all round.
     */
    boolean free(Feel f, double x, double z, double low, double high, double r, double slack) {
        double a = Math.min(low + r, (low + high) / 2), b = Math.max(high - r, a), room = r - slack;
        for (int i = 0; i < f.nears; i++) if (nearest(f, f.near[i], x, z, a, b, room) < room * room) return false;
        return true;
    }

    /** How deep the same post would be in the thing it is deepest in (0: it has room), and which way is out of that, into {@code f}. */
    double deep(Feel f, double x, double z, double low, double high, double r) {
        double a = Math.min(low + r, (low + high) / 2), b = Math.max(high - r, a), least = r * r, px = 0, pz = 0;
        for (int i = 0; i < f.nears; i++) {
            int t = f.near[i];
            double d = nearest(f, t, x, z, a, b, r);
            if (d >= least) continue;
            least = d;
            double ox = x - f.qx, oz = z - f.qz, l = Math.sqrt(ox * ox + oz * oz);
            px = l > 1e-6 ? ox / l : 0;
            pz = l > 1e-6 ? oz / l : 0;
        }
        f.px = px;
        f.pz = pz;
        return r - Math.sqrt(least);
    }

    /**
     * How far, squared, triangle {@code t} is from the upright line from {@code low} to {@code high} at (x, z), and where
     * both are nearest, into {@code f}. Farther than {@code r} it says so without looking closely.
     */
    private double nearest(Feel f, int t, double x, double z, double low, double high, double r) {
        float[] p = places;
        int a = triangles[t * 3] * 3, b = triangles[t * 3 + 1] * 3, c = triangles[t * 3 + 2] * 3;
        double ax = p[a] - x, az = p[a + 2] - z, bx = p[b] - x, bz = p[b + 2] - z, cx = p[c] - x, cz = p[c + 2] - z;
        double far = Double.MAX_VALUE;
        if (ax > r && bx > r && cx > r || ax < -r && bx < -r && cx < -r || az > r && bz > r && cz > r || az < -r && bz < -r && cz < -r) return far;
        double ay = p[a + 1], by = p[b + 1], cy = p[c + 1];
        if (ay > high + r && by > high + r && cy > high + r || ay < low - r && by < low - r && cy < low - r) return far;
        // through its face?
        double ny = ways[t * 3 + 1];
        if (ny > 1e-6) {
            double d = (bx - ax) * -az - (bz - az) * -ax, e = (cx - bx) * -bz - (cz - bz) * -bx, g = (ax - cx) * -cz - (az - cz) * -cx;
            if (d >= 0 && e >= 0 && g >= 0 || d <= 0 && e <= 0 && g <= 0) {
                double y = ay + (ax * ways[t * 3] + az * ways[t * 3 + 2]) / ny;
                if (y >= low && y <= high) {
                    f.qx = x;
                    f.qz = z;
                    f.qy = f.qh = y;
                    return 0;
                }
            }
        }
        double best = point(f, ax, ay, az, bx, by, bz, cx, cy, cz, low, far);
        if (high > low) best = point(f, ax, ay, az, bx, by, bz, cx, cy, cz, high, best);
        if (high > low) {
            best = line(f, ax, ay, az, bx, by, bz, low, high, best);
            best = line(f, bx, by, bz, cx, cy, cz, low, high, best);
            best = line(f, cx, cy, cz, ax, ay, az, low, high, best);
        }
        if (best < far) {
            f.qx += x;
            f.qz += z;
        }
        return best;
    }

    /** The point of triangle (a, b, c) nearest to (0, h, 0), if it is nearer than {@code best}. */
    private static double point(Feel f, double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz,
                                double h, double best) {
        double abx = bx - ax, aby = by - ay, abz = bz - az, acx = cx - ax, acy = cy - ay, acz = cz - az;
        double apx = -ax, apy = h - ay, apz = -az;
        double d1 = abx * apx + aby * apy + abz * apz, d2 = acx * apx + acy * apy + acz * apz;
        double v, w;
        if (d1 <= 0 && d2 <= 0) {
            v = w = 0;
        } else {
            double bpx = -bx, bpy = h - by, bpz = -bz;
            double d3 = abx * bpx + aby * bpy + abz * bpz, d4 = acx * bpx + acy * bpy + acz * bpz;
            double cpx = -cx, cpy = h - cy, cpz = -cz;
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
        double x = ax + abx * v + acx * w, y = ay + aby * v + acy * w, z = az + abz * v + acz * w;
        double d = x * x + (y - h) * (y - h) + z * z;
        if (!(d < best)) return best;
        f.qx = x;
        f.qy = y;
        f.qz = z;
        f.qh = h;
        return d;
    }

    /** The point of the edge from a to b nearest to the upright line at (0, 0) from {@code low} to {@code high}, if it is nearer than {@code best}. */
    private static double line(Feel f, double ax, double ay, double az, double bx, double by, double bz, double low, double high, double best) {
        double ux = bx - ax, uy = by - ay, uz = bz - az, flat = ux * ux + uz * uz;
        // where the two lines pass closest; an end of either takes over beyond it (which the corners and ends have looked at)
        double s = flat < 1e-12 ? 0 : Math.max(0, Math.min(1, -(ax * ux + az * uz) / flat));
        double y = ay + uy * s, h = Math.max(low, Math.min(high, y));
        if (h != y) {
            // past the line's end: nearest to that end instead
            double l = flat + uy * uy;
            s = l < 1e-20 ? 0 : Math.max(0, Math.min(1, (-ax * ux + (h - ay) * uy - az * uz) / l));
            y = ay + uy * s;
            h = Math.max(low, Math.min(high, y));
        }
        double x = ax + ux * s, z = az + uz * s, d = x * x + (y - h) * (y - h) + z * z;
        if (!(d < best)) return best;
        f.qx = x;
        f.qy = y;
        f.qz = z;
        f.qh = h;
        return d;
    }
}
