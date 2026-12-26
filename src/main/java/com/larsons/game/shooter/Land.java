package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The ground of a room under the sky: how high it is at the corners of squares {@link #step} metres wide. The hills come first. Whoever
 * plans the room then levels what has to stand level, heaps up mounds and hollows out ponds ({@link #shape}), and gives some of it a height of its own
 * with sheer sides, for walls to stand before ({@link #terrace}). Where people walk it is trodden to mud ({@link #way}), and the rest is turf.
 *
 * <p>One walks on two triangles a square ({@link #parts}), and what is drawn is the very same surface, cut finer where a way begins. Everything here
 * is worked out alike on every computer, so there are only plain sums, roots and {@link StrictMath}.
 */
public final class Land {

    /** How high the ground is at (x, z). */
    interface Lie {
        double at(double x, double z);
    }

    /** What becomes of the height {@code h} that the ground had at (x, z). */
    interface Shape {
        double at(double x, double z, double h);
    }

    private record Stamp(double x0, double z0, double x1, double z1, Shape shape) {}

    /** Squares with a height of their own; {@code paved}: flagstones lie on them; {@code gone}: there is a hole, and a piece brings the ground in it. */
    private record Region(double y, boolean paved, boolean gone) {}

    /** Water at height {@code level}, between where and where it may stand, and in which of the squares there it does. */
    private record Pool(double x0, double z0, double x1, double z1, double level, Lie in) {}

    /** Flagstones are so much higher than what they lie on. */
    static final double PAVED = 0.035;
    /** So much lower is a way than the turf beside it. */
    private static final double TRODDEN = 0.09;

    /** How wide a square is, and how far the land that is played on goes each way from the middle. */
    public final double step, half;
    /** Squares on a side; and how many parts the side of one has where something changes faster than the ground does. */
    public final int n, fine;
    private final Layout room;
    private final Lie hills;
    private final List<Stamp> stamps = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    /** For each square, which region it is in (0: none), counted from 1. */
    private final short[] region;
    private final List<Pool> pools = new ArrayList<>();
    /** For each square, which water stands over it (0: none), counted from 1. */
    private final short[] pool;
    /** What is left of the squares a hole is in, all round it: three corners each, x and z, and how high they are. */
    public final List<double[]> rims = new ArrayList<>();
    /** How far each corner of the finer squares is from the edge of the nearest way, less than 0: on it; and, once {@link #settle}d, how trodden it is. */
    private final float[] trodden;
    private double[] high;
    /** Whatever is lower than this is under water, all over; {@link Double#NaN}: it is not that kind of land. */
    private double flood = Double.NaN;
    /** Beyond the walls the lines of the squares go on, farther and farther apart: how far each is from the wall, metres. */
    public final double[] out;

    Land(Layout room, double half, double step, int fine, Lie hills) {
        this.room = room;
        this.half = half;
        this.step = step;
        this.fine = fine;
        this.hills = hills;
        n = (int) Math.round(2 * half / step);
        region = new short[n * n];
        pool = new short[n * n];
        trodden = new float[(n * fine + 1) * (n * fine + 1)];
        Arrays.fill(trodden, 1e6f);
        List<Double> lines = new ArrayList<>();
        for (double d = 0, s = step; d < BEYOND; d += s, s = Math.min(7, s * 1.22)) lines.add(d);
        out = lines.stream().mapToDouble(d -> d).toArray();
    }

    /** So far beyond the walls it goes on, metres. */
    private static final double BEYOND = 118;

    static double ease(double v) {
        v = Math.max(0, Math.min(1, v));
        return v * v * (3 - 2 * v);
    }

    // ---- what is made of it

    /** How high it is at (x, z), as far as it has been shaped by now; also beyond the walls. */
    public double lie(double x, double z) {
        double h = hills.at(x, z);
        for (Stamp s : stamps) if (x >= s.x0 && x <= s.x1 && z >= s.z0 && z <= s.z1) h = s.shape.at(x, z, h);
        return h;
    }

    /** How high it is at (x, z), which is beyond the walls, just as it is drawn there. */
    double beyond(double x, double z) {
        double[] p = around(x), q = around(z);
        double u = (x - p[0]) / (p[1] - p[0]), v = (z - q[0]) / (q[1] - q[0]);
        double a = lie(p[0], q[0]), b = lie(p[1], q[0]), c = lie(p[1], q[1]), d = lie(p[0], q[1]);
        return u >= v ? a + (b - a) * u + (c - b) * v : a + (c - d) * u + (d - a) * v;
    }

    /** The line before {@code v} and the one after it. */
    private double[] around(double v) {
        double far = Math.abs(v) - half;
        if (far < 0) {
            double a = Math.floor((v + half) / step) * step - half;
            return new double[]{a, a + step};
        }
        int i = 0;
        while (i < out.length - 2 && out[i + 1] <= far) i++;
        return v > 0 ? new double[]{half + out[i], half + out[i + 1]} : new double[]{-half - out[i + 1], -half - out[i]};
    }

    /** From (x0, z0) to (x1, z1) it is as {@code shape} says. */
    void shape(double x0, double z0, double x1, double z1, Shape shape) {
        stamps.add(new Stamp(x0, z0, x1, z1, shape));
    }

    /** Level at height {@code y} from (x0, z0) to (x1, z1), and by and by as it was within {@code soft} metres round that. */
    void level(double x0, double z0, double x1, double z1, double y, double soft) {
        shape(x0 - soft, z0 - soft, x1 + soft, z1 + soft, (x, z, h) -> {
            double dx = Math.max(0, Math.max(x0 - x, x - x1)), dz = Math.max(0, Math.max(z0 - z, z - z1)), d = Math.sqrt(dx * dx + dz * dz);
            return d < 1e-6 ? y : y + (h - y) * ease(d / soft);
        });
    }

    /** ... but with round corners, and a shore round it that runs in and out. */
    void island(double x0, double z0, double x1, double z1, double y, double soft) {
        double r = Math.min(4, Math.min(x1 - x0, z1 - z0) / 3);
        shape(x0 - soft, z0 - soft, x1 + soft, z1 + soft, (x, z, h) -> {
            double dx = Math.max(0, Math.max(x0 + r - x, x - x1 + r)), dz = Math.max(0, Math.max(z0 + r - z, z - z1 + r));
            double d = Math.sqrt(dx * dx + dz * dz) - r - 0.42 * soft * room.noise(x, z, 6.5, 78);
            return d <= 0 ? y : y + (h - y) * ease(d / (0.58 * soft));
        });
    }

    /** ... within {@code r} metres of (x, z). */
    void level(double cx, double cz, double r, double y, double soft) {
        shape(cx - r - soft, cz - r - soft, cx + r + soft, cz + r + soft, (x, z, h) -> {
            double d = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz)) - r;
            return d <= 0 ? y : y + (h - y) * ease(d / soft);
        });
    }

    /** A mound {@code up} metres high round (cx, cz), {@code r} metres across to each side. */
    void mound(double cx, double cz, double r, double up) {
        shape(cx - r, cz - r, cx + r, cz + r, (x, z, h) -> {
            double d = Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz)) / r;
            return d >= 1 ? h : h + up * ease((1 - d) * 1.25);
        });
    }

    private int square(double v) {
        return Math.max(0, Math.min(n, (int) Math.round((v + half) / step)));
    }

    /** The squares from (x0, z0) to (x1, z1) have height {@code y}, right up to their edges. */
    void terrace(double x0, double z0, double x1, double z1, double y, boolean paved) {
        regions.add(new Region(y, paved, false));
        fill(square(Math.min(x0, x1)), square(Math.min(z0, z1)), square(Math.max(x0, x1)), square(Math.max(z0, z1)));
    }

    private void fill(int i0, int k0, int i1, int k1) {
        for (int k = k0; k < k1; k++) for (int i = i0; i < i1; i++) region[k * n + i] = (short) regions.size();
    }

    /** A hole from (x0, z0) to (x1, z1) in ground that is level there, at height {@code y}, for at least a square round it. */
    void hole(double x0, double z0, double x1, double z1, double y) {
        int i0 = (int) Math.floor((x0 + half) / step + 1e-6), k0 = (int) Math.floor((z0 + half) / step + 1e-6);
        int i1 = (int) Math.ceil((x1 + half) / step - 1e-6), k1 = (int) Math.ceil((z1 + half) / step - 1e-6);
        regions.add(new Region(y, false, true));
        fill(i0, k0, i1, k1);
        double[] in = {x0, z0, x1, z0, x1, z1, x0, z1};
        int[] out = {i0, k0, i1, k0, i1, k1, i0, k1};
        for (int s = 0; s < 4; s++) {
            int a = out[s * 2], b = out[s * 2 + 1], c = out[(s * 2 + 2) % 8], d = out[(s * 2 + 3) % 8], many = Math.abs(c - a) + Math.abs(d - b);
            double ax = in[s * 2], az = in[s * 2 + 1], bx = in[(s * 2 + 2) % 8], bz = in[(s * 2 + 3) % 8];
            for (int j = 0; j < many; j++) {
                double px = at(a + (c - a) * j / many), pz = at(b + (d - b) * j / many), qx = at(a + (c - a) * (j + 1) / many), qz = at(b + (d - b) * (j + 1) / many);
                boolean first = j < many / 2;
                rim(first ? ax : bx, first ? az : bz, px, pz, qx, qz, y);
                if (j == many / 2) rim(ax, az, px, pz, bx, bz, y);
            }
        }
    }

    private void rim(double ax, double az, double bx, double bz, double cx, double cz, double y) {
        double up = (bz - az) * (cx - ax) - (bx - ax) * (cz - az);
        if (Math.abs(up) < 1e-7) return;
        rims.add(up > 0 ? new double[]{ax, az, bx, bz, cx, cz, y} : new double[]{ax, az, cx, cz, bx, bz, y});
    }

    /** Where line {@code i} is. */
    public double at(int i) {
        return -half + i * step;
    }

    /** Water at height {@code level}, wherever the ground is lower between these two places and {@code in} is more than 0. */
    void pool(double x0, double z0, double x1, double z1, double level, Lie in) {
        pools.add(new Pool(x0, z0, x1, z1, level, in));
    }

    /** All of it that is lower than {@code level} is under water, beyond the walls too, and what is just above that is mud. */
    void flood(double level) {
        flood = level;
        pool(-half, -half, half, half, level, (x, z) -> 1);
    }

    /** How high the water stands beyond the walls; {@link Double#NaN}: there is none. */
    public double flood() {
        return flood;
    }

    // ---- where people walk

    private interface Off {
        double at(double x, double z);
    }

    private void trodden(double x0, double z0, double x1, double z1, Off off) {
        double s = step / fine;
        int m = n * fine + 1, i0 = Math.max(0, (int) Math.ceil((x0 + half) / s)), i1 = Math.min(m - 1, (int) Math.floor((x1 + half) / s));
        int k0 = Math.max(0, (int) Math.ceil((z0 + half) / s)), k1 = Math.min(m - 1, (int) Math.floor((z1 + half) / s));
        for (int k = k0; k <= k1; k++) {
            for (int i = i0; i <= i1; i++) {
                float d = (float) off.at(-half + i * s, -half + k * s);
                if (d < trodden[k * m + i]) trodden[k * m + i] = d;
            }
        }
    }

    /** People go along here, from point to point (x, z, x, z ...), {@code wide} metres abreast. */
    void way(double[] p, double wide) {
        double r = wide / 2, far = r + 2;
        for (int i = 0; i + 3 < p.length; i += 2) {
            double ax = p[i], az = p[i + 1], ux = p[i + 2] - ax, uz = p[i + 3] - az, l = Math.max(1e-9, ux * ux + uz * uz);
            trodden(Math.min(ax, ax + ux) - far, Math.min(az, az + uz) - far, Math.max(ax, ax + ux) + far, Math.max(az, az + uz) + far, (x, z) -> {
                double t = Math.max(0, Math.min(1, ((x - ax) * ux + (z - az) * uz) / l)), dx = x - ax - t * ux, dz = z - az - t * uz;
                return Math.sqrt(dx * dx + dz * dz) - r;
            });
        }
    }

    /** ... and all over the place from (x0, z0) to (x1, z1), its corners rounded by {@code r}. */
    void yard(double x0, double z0, double x1, double z1, double r) {
        trodden(x0 - 2, z0 - 2, x1 + 2, z1 + 2, (x, z) -> {
            double dx = Math.max(0, Math.max(x0 + r - x, x - x1 + r)), dz = Math.max(0, Math.max(z0 + r - z, z - z1 + r));
            return Math.sqrt(dx * dx + dz * dz) - r;
        });
    }

    /** ... and round (x, z), {@code r} metres far. */
    void trodden(double cx, double cz, double r) {
        trodden(cx - r - 2, cz - r - 2, cx + r + 2, cz + r + 2, (x, z) -> Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz)) - r);
    }

    // ---- as it is then

    /** All has been said of it: from here on it lies as it lies. */
    void settle() {
        int m = n * fine + 1;
        double s = step / fine;
        for (int k = 0; k < m; k++) {
            for (int i = 0; i < m; i++) {
                float d = trodden[k * m + i];
                // (its edge runs in and out)
                trodden[k * m + i] = d > 2 ? 0 : (float) (1 - ease((d + 0.40 + 1.1 * (room.noise(-half + i * s, -half + k * s, 2.3, 77) - 0.5)) / 0.95));
            }
        }
        high = new double[(n + 1) * (n + 1)];
        for (int k = 0; k <= n; k++) for (int i = 0; i <= n; i++) high[k * (n + 1) + i] = hills.at(at(i), at(k)) - TRODDEN * trodden[k * fine * m + i * fine];
        for (Stamp t : stamps) {
            int i0 = Math.max(0, (int) Math.ceil((t.x0 + half) / step)), i1 = Math.min(n, (int) Math.floor((t.x1 + half) / step));
            int k0 = Math.max(0, (int) Math.ceil((t.z0 + half) / step)), k1 = Math.min(n, (int) Math.floor((t.z1 + half) / step));
            for (int k = k0; k <= k1; k++) for (int i = i0; i <= i1; i++) high[k * (n + 1) + i] = t.shape.at(at(i), at(k), high[k * (n + 1) + i]);
        }
        for (int p = 0; p < pools.size(); p++) {
            Pool q = pools.get(p);
            for (int k = square(q.z0); k < square(q.z1); k++) {
                for (int i = square(q.x0); i < square(q.x1); i++) {
                    boolean in = false;
                    double low = 1e9;
                    for (int e = 0; e < 4; e++) {
                        in |= q.in.at(at(i + e % 2), at(k + e / 2)) > 0;
                        low = Math.min(low, corner(i, k, i + e % 2, k + e / 2));
                    }
                    if (in && low < q.level) pool[k * n + i] = (short) (p + 1);
                }
            }
        }
        if (!Double.isNaN(flood)) {
            for (int k = 0; k < m; k++) {
                for (int i = 0; i < m; i++) {
                    int a = Math.min(n - 1, i / fine), b = Math.min(n - 1, k / fine);
                    double h = in(a, b, i / (double) fine - a, k / (double) fine - b);
                    trodden[k * m + i] = (float) Math.max(trodden[k * m + i], ease((flood + 0.12 - h) / 0.20));
                }
            }
        }
    }

    private Region region(int i, int k) {
        int r = region[k * n + i];
        return r == 0 ? null : regions.get(r - 1);
    }

    /** How high it is where lines {@code a} and {@code b} cross, but for what has a height of its own. */
    public double high(int a, int b) {
        return high[b * (n + 1) + a];
    }

    /** Whether square (i, k) has a height of its own. */
    public boolean own(int i, int k) {
        return region[k * n + i] != 0;
    }

    /** Whether it is a hole. */
    public boolean gone(int i, int k) {
        Region r = region(i, k);
        return r != null && r.gone;
    }

    public boolean paved(int i, int k) {
        Region r = region(i, k);
        return r != null && r.paved;
    }

    /** How high square (i, k) is at its corner on lines {@code a} and {@code b} (each its own, or the next one). */
    public double corner(int i, int k, int a, int b) {
        Region r = region(i, k);
        return r != null ? r.y : high[b * (n + 1) + a];
    }

    /** Whether square (i, k) is cut from its first corner to the one across: the way that bends less, so that no ridge is notched. */
    public boolean cut(int i, int k) {
        int a = k * (n + 1) + i, b = a + n + 1;
        return own(i, k) || Math.abs(high[a] - high[b + 1]) <= Math.abs(high[a + 1] - high[b]);
    }

    /** How high the square's two triangles are at (u, v) in it, both 0 to 1. */
    public double in(int i, int k, double u, double v) {
        double a = corner(i, k, i, k), b = corner(i, k, i + 1, k), c = corner(i, k, i + 1, k + 1), d = corner(i, k, i, k + 1);
        if (cut(i, k)) return u >= v ? a + (b - a) * u + (c - b) * v : a + (c - d) * u + (d - a) * v;
        return u + v <= 1 ? a + (b - a) * u + (d - a) * v : c + (d - c) * (1 - u) + (b - c) * (1 - v);
    }

    /** How high it is at (x, z), as one walks on it. */
    double height(double x, double z) {
        double u = Math.max(0, Math.min(n - 1e-9, (x + half) / step)), v = Math.max(0, Math.min(n - 1e-9, (z + half) / step));
        int i = (int) u, k = (int) v;
        return in(i, k, u - i, v - k) + (paved(i, k) ? PAVED : 0);
    }

    /** Whether (x, z) is on a terrace, in a court, on flagstones or over a hole. */
    boolean built(double x, double z) {
        return own(Math.max(0, Math.min(n - 1, (int) Math.floor((x + half) / step))), Math.max(0, Math.min(n - 1, (int) Math.floor((z + half) / step))));
    }

    /** How trodden it is where lines {@code a} and {@code b} of the finer squares cross: 0 turf, 1 mud. */
    public float trodden(int a, int b) {
        return trodden[b * (n * fine + 1) + a];
    }

    /** ... and at (x, z). */
    public double trodden(double x, double z) {
        double s = step / fine;
        int m = n * fine, i = Math.max(0, Math.min(m, (int) Math.round((x + half) / s))), k = Math.max(0, Math.min(m, (int) Math.round((z + half) / s)));
        return trodden[k * (m + 1) + i];
    }

    /** The way the ground faces where lines {@code i} and {@code k} cross, but for what has a height of its own. */
    public void way(int i, int k, double[] into) {
        int l = Math.max(0, i - 1), r = Math.min(n, i + 1), u = Math.max(0, k - 1), d = Math.min(n, k + 1);
        double x = (high[k * (n + 1) + l] - high[k * (n + 1) + r]) / ((r - l) * step), z = (high[u * (n + 1) + i] - high[d * (n + 1) + i]) / ((d - u) * step);
        double len = Math.sqrt(x * x + 1 + z * z);
        into[0] = x / len;
        into[1] = 1 / len;
        into[2] = z / len;
    }

    /** How high the water stands in square (i, k); {@link Double#NaN}: there is none. */
    public double water(int i, int k) {
        int p = pool[k * n + i];
        return p == 0 ? Double.NaN : pools.get(p - 1).level;
    }

    /** How deep it is there, on the whole; less than 0: it is dry. */
    double wet(int i, int k) {
        int p = pool[k * n + i];
        return p == 0 ? -1 : pools.get(p - 1).level - (corner(i, k, i, k) + corner(i, k, i + 1, k) + corner(i, k, i + 1, k + 1) + corner(i, k, i, k + 1)) / 4;
    }

    /** How high hills far off are at (x, z), of which one sees no more than their outline. */
    public double ridge(double x, double z) {
        double far = Math.sqrt(x * x + z * z) - half, up = far < 60 ? 0 : far < 160 ? (far - 60) * 0.16 : far < 420 ? 16 + (far - 160) * 0.17 : 60 + (far - 420) * 0.13;
        return -16 + 0.22 * Math.max(0, Math.min(100, far - 40)) + up * (0.25 + 1.1 * room.noise(x, z, 170, 91)) + 0.16 * up * room.noise(x, z, 41, 92);
    }

    /** Those hills are drawn as so many rings, one after the other, with so many corners each. */
    public static final int RINGS = 16, ROUND = 180;

    /** How far from the middle of the room ring {@code j} is, metres. */
    public double ring(int j) {
        return half + 70 + 1100 * StrictMath.pow(j / (double) RINGS, 1.9);
    }

    /** How high those hills are at (x, z) as they are drawn: flat between the corners of two rings. */
    double hill(double x, double z) {
        double r = Math.sqrt(x * x + z * z), t = (StrictMath.atan2(x, z) / (2 * Math.PI) + 1) * ROUND;
        int j = 0, i = (int) t;
        while (j < RINGS - 1 && ring(j + 1) < r) j++;
        double u = Math.max(0, Math.min(1, (r - ring(j)) / (ring(j + 1) - ring(j)))), v = t - i, a = hill(j, i), c = hill(j + 1, i + 1);
        return u > v ? a + (hill(j + 1, i) - a) * (u - v) + (c - a) * v : a + (hill(j, i + 1) - a) * (v - u) + (c - a) * u;
    }

    private double hill(int j, int i) {
        double r = ring(j), t = 2 * Math.PI * i / ROUND;
        return ridge(r * StrictMath.sin(t), r * StrictMath.cos(t));
    }

    /** What there is to walk on, for {@link Ground}: turf and mud alike, flagstones, and what is under water, which slows one. */
    void parts(List<Ground.Part> into) {
        Maker[] of = {new Maker(), new Maker(), new Maker()};
        int[][] at = new int[3][(n + 1) * (n + 1)];
        for (int[] a : at) Arrays.fill(a, -1);
        double[] way = new double[3];
        int[] c = new int[4];
        boolean dry = pools.isEmpty();
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                if (gone(i, k)) continue;
                boolean own = own(i, k), paved = own && paved(i, k);
                int m = paved ? 1 : !dry && wet(i, k) > 0.02 ? 2 : 0;
                for (int e = 0; e < 4; e++) {
                    int a = i + (e == 1 || e == 2 ? 1 : 0), b = k + (e >= 2 ? 1 : 0), p = b * (n + 1) + a;
                    if (own) {
                        c[e] = of[m].corner(at(a), corner(i, k, a, b) + (paved ? PAVED : 0), at(b), 0, 1, 0);
                    } else {
                        if (at[m][p] < 0) {
                            way(a, b, way);
                            at[m][p] = of[m].corner(at(a), high[p], at(b), way[0], way[1], way[2]);
                        }
                        c[e] = at[m][p];
                    }
                }
                if (cut(i, k)) {
                    of[m].triangle(c[0], c[3], c[2]);
                    of[m].triangle(c[0], c[2], c[1]);
                } else {
                    of[m].triangle(c[0], c[3], c[1]);
                    of[m].triangle(c[3], c[2], c[1]);
                }
            }
        }
        for (double[] r : rims) {
            int a = of[0].corner(r[0], r[6], r[1], 0, 1, 0), b = of[0].corner(r[2], r[6], r[3], 0, 1, 0), d = of[0].corner(r[4], r[6], r[5], 0, 1, 0);
            of[0].triangle(a, b, d);
        }
        if (!of[0].empty()) into.add(of[0].part("land", Kind.EARTH));
        if (!of[1].empty()) into.add(of[1].part("paving", Kind.STONE));
        if (!of[2].empty()) into.add(of[2].part("mud", Kind.MUD));
    }
}
