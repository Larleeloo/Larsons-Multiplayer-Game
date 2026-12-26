package com.larsons.game.shooter;

import java.lang.ref.SoftReference;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Where one gets to on foot in a room, and from where: places to stand half a metre apart (farther in the largest rooms),
 * one above another where there are floors one above another, and the ways between them - walked, dropped down, or climbed
 * up as high as a player can. Found once by feeling the ground all over ({@link Ground}), for the monsters and for the
 * players the program runs; only the host needs it.
 *
 * <p>Nothing in it changes afterwards, so as many threads as like may ask at once.
 */
public final class Paths {

    /** How one gets from a place to the next one. */
    public static final int WALK = 0, DROP = 1, CLIMB = 2;

    /** Who walks here: half as wide, and as tall. */
    private static final double WIDE = 0.31, TALL = 1.75;
    /** What is stepped up or down in passing; the deepest one drops. */
    private static final double STEP = 0.45, DEEPEST = 6;
    /** A way along a wall counts as this much longer, and one through mud. */
    private static final double BY_A_WALL = 1.3, IN_MUD = 1.5;
    /** The eight ways to the next column; the first four and their opposites, four later. */
    private static final int[] DX = {1, 1, 0, -1, -1, -1, 0, 1}, DZ = {0, 1, 1, 1, 0, -1, -1, -1};

    final Ground ground;
    /** How far apart the places are, metres. */
    public final double cell;
    private final int wide, deep;
    private final double x0, z0;
    /** The places of each column: from {@code first[c]} to before {@code first[c + 1]}, the highest first. */
    private final int[] first;
    /** Each place's column and height, and how much longer than it is a way through it counts. */
    private final int[] column;
    private final float[] high, slow;
    /** Each place's eight neighbours on foot, -1: none; the way back is the same. */
    private final int[] walks;
    /** Drops and climbs into each place, and out of each: from {@code [p]} to before {@code [p + 1]}: the other end, and how. */
    private final int[] into, intoFrom, out, outTo;
    private final byte[] intoHow, outHow;

    private static final int KEPT = 6;
    private static final Map<Site, SoftReference<Paths>> made = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Site, SoftReference<Paths>> e) {
            return size() > KEPT;
        }
    };

    /** Those of a room; the last few are kept. For the largest rooms this takes seconds: not for a thread that must not wait. */
    public static Paths of(Layout room) {
        Site site = room.site.same();
        synchronized (made) {
            SoftReference<Paths> r = made.get(site);
            Paths p = r == null ? null : r.get();
            if (p != null) return p;
        }
        Paths p = new Paths(room.ground(), site.size().across > 300 ? 1.25 : site.size().across > 150 ? 0.8 : 0.5);
        synchronized (made) {
            SoftReference<Paths> r = made.get(site);
            Paths before = r == null ? null : r.get();
            if (before != null) return before;
            made.put(site, new SoftReference<>(p));
        }
        return p;
    }

    /** One way of a drop or a climb. */
    private record Leap(int from, int to, int how) {}

    Paths(Ground g, double cell) {
        ground = g;
        this.cell = cell;
        wide = (int) Math.floor((g.maxX - g.minX) / cell);
        deep = (int) Math.floor((g.maxZ - g.minZ) / cell);
        x0 = (g.minX + g.maxX - (wide - 1) * cell) / 2;
        z0 = (g.minZ + g.maxZ - (deep - 1) * cell) / 2;
        float[][][] found = new float[deep][][];
        IntStream.range(0, deep).parallel().forEach(k -> {
            Ground.Feel f = new Ground.Feel();
            float[] some = new float[16];
            float[][] row = new float[wide][];
            for (int i = 0; i < wide; i++) row[i] = stand(f, x0 + i * cell, z0 + k * cell, some);
            found[k] = row;
        });
        first = new int[wide * deep + 1];
        int n = 0;
        for (int c = 0; c < wide * deep; c++) {
            first[c] = n;
            n += found[c / wide][c % wide].length;
        }
        first[wide * deep] = n;
        column = new int[n];
        high = new float[n];
        slow = new float[n];
        for (int c = 0; c < wide * deep; c++) {
            float[] h = found[c / wide][c % wide];
            for (int i = 0; i < h.length; i++) {
                column[first[c] + i] = c;
                high[first[c] + i] = h[i];
            }
        }
        walks = new int[n * 8];
        Arrays.fill(walks, -1);
        // on foot: each row looks to the next column and to the next row, and writes down both ways
        IntStream.range(0, deep).parallel().forEach(k -> {
            Ground.Feel f = new Ground.Feel();
            for (int p = first[k * wide]; p < first[(k + 1) * wide]; p++) walk(f, p);
        });
        java.util.List<java.util.List<Leap>> leaps = IntStream.range(0, deep).parallel().mapToObj(k -> {
            Ground.Feel f = new Ground.Feel();
            java.util.List<Leap> l = new java.util.ArrayList<>();
            for (int p = first[k * wide]; p < first[(k + 1) * wide]; p++) leap(f, p, l);
            return l;
        }).toList();
        Leap[] all = leaps.stream().flatMap(java.util.List::stream).toArray(Leap[]::new);
        into = new int[n + 1];
        out = new int[n + 1];
        intoFrom = new int[all.length];
        outTo = new int[all.length];
        intoHow = new byte[all.length];
        outHow = new byte[all.length];
        for (Leap l : all) {
            into[l.to + 1]++;
            out[l.from + 1]++;
        }
        for (int i = 0; i < n; i++) {
            into[i + 1] += into[i];
            out[i + 1] += out[i];
        }
        int[] a = into.clone(), b = out.clone();
        for (Leap l : all) {
            intoHow[a[l.to]] = (byte) l.how;
            intoFrom[a[l.to]++] = l.from;
            outHow[b[l.from]] = (byte) l.how;
            outTo[b[l.from]++] = l.to;
        }
        for (int p = 0; p < n; p++) {
            int ways = 0;
            for (int d = 0; d < 8; d++) if (walks[p * 8 + d] >= 0) ways++;
            if (ways < 8) slow[p] = Math.max(slow[p], 1) * (float) BY_A_WALL;
        }
    }

    /** Every height at which one can stand at (x, z), the highest first. */
    private float[] stand(Ground.Feel f, double x, double z, float[] some) {
        Ground g = ground;
        g.near(f, x - 0.55, g.lowest - 1, z - 0.55, x + 0.55, g.highest + 1, z + 0.55);
        double most = g.highest + 1;
        int n = 0;
        for (int i = 0; i < 40 && n < some.length; i++) {
            if (!g.under(f, x, z, most, g.lowest - 1, Motion.FOOT)) break;
            double h = f.height;
            most = h - 0.05;
            if (f.steep || !g.free(f, x, z, h + STEP, h + TALL, WIDE, 0.01)) continue;
            // (inside of something it is seen from within)
            if (g.rays.hit((float) x, (float) h + 0.6f, (float) z, 0, 1, 0, 300, f.ray) && f.ray.back) continue;
            some[n++] = (float) h;
            most = h - 1;
        }
        return Arrays.copyOf(some, n);
    }

    private void walk(Ground.Feel f, int p) {
        int c = column[p], i = c % wide, k = c / wide;
        double x = x0 + i * cell, z = z0 + k * cell, h = high[p];
        ground.near(f, x - cell - 0.6, h - cell * 1.3 - 1, z - 0.6, x + cell + 0.6, h + cell * 1.3 + TALL + 1, z + cell + 0.6);
        if (ground.under(f, x, z, h + 0.1, h - 0.1, Motion.FOOT) && ground.kind(f.triangle) == Ground.Kind.MUD) slow[p] = (float) IN_MUD;
        else slow[p] = 1;
        for (int d = 0; d < 4; d++) {
            int ni = i + DX[d], nk = k + DZ[d];
            if (ni < 0 || ni >= wide || nk >= deep) continue;
            int nc = nk * wide + ni;
            for (int q = first[nc]; q < first[nc + 1]; q++) {
                if (Math.abs(high[q] - h) > cell * 1.7 || !walkable(f, p, q)) continue;
                walks[p * 8 + d] = q;
                walks[q * 8 + d + 4] = p;
                break;
            }
        }
    }

    /** Whether one gets from {@code p} to {@code q} next to it by walking straight there. */
    private boolean walkable(Ground.Feel f, int p, int q) {
        double ax = x(p), az = z(p), bx = x(q), bz = z(q), l = Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az)), h = high[p];
        int n = (int) Math.ceil(l / 0.24);
        for (int s = 1; s <= n; s++) {
            double t = s / (double) n, x = ax + (bx - ax) * t, z = az + (bz - az) * t;
            if (!ground.under(f, x, z, h + STEP, h - STEP, Motion.FOOT) || f.steep) return false;
            h = f.height;
            if (s < n && (s & 1) == 1 && !ground.free(f, x, z, h + STEP, h + TALL, WIDE, 0.02)) return false;
        }
        return Math.abs(h - high[q]) < 0.12;
    }

    /** What {@code p} drops down to, and is climbed up to from. */
    private void leap(Ground.Feel f, int p, java.util.List<Leap> into) {
        int c = column[p], i = c % wide, k = c / wide, far = cell < 0.7 ? 2 : 1;
        double x = x(p), z = z(p), h = high[p];
        boolean any = false;
        for (int d = 0; d < 8 && !any; d++) any = walks[p * 8 + d] < 0;
        if (!any) return;
        double r = far * cell + 0.6;
        ground.near(f, x - r, h - DEEPEST - 1, z - r, x + r, h + TALL + 0.5, z + r);
        for (int d = 0; d < 8; d++) {
            if (walks[p * 8 + d] >= 0) continue;
            next:
            for (int s = 1; s <= far; s++) {
                int ni = i + DX[d] * s, nk = k + DZ[d] * s;
                if (ni < 0 || ni >= wide || nk < 0 || nk >= deep) break;
                int nc = nk * wide + ni;
                for (int q = first[nc]; q < first[nc + 1]; q++) {
                    double by = h - high[q];
                    if (by <= STEP || by > DEEPEST) continue;
                    // room at the height of the edge all the way over, and down from there
                    double qx = x(q), qz = z(q), l = Math.sqrt((qx - x) * (qx - x) + (qz - z) * (qz - z));
                    int n = (int) Math.ceil(l / 0.3);
                    boolean room = ground.free(f, qx, qz, high[q] + STEP, h + TALL, WIDE, 0.02);
                    for (int m = 1; m < n && room; m++) room = ground.free(f, x + (qx - x) * m / n, z + (qz - z) * m / n, h + STEP, h + TALL, WIDE, 0.02);
                    if (!room) continue;
                    into.add(new Leap(p, q, DROP));
                    // (a hand's breadth of what is felt here is only the feeling's own coarseness)
                    if (by <= Motion.CLIMB + 0.03) into.add(new Leap(q, p, CLIMB));
                    break next;
                }
            }
        }
    }

    // ---- places

    public int count() {
        return column.length;
    }

    public double x(int p) {
        return x0 + column[p] % wide * cell;
    }

    public double y(int p) {
        return high[p];
    }

    public double z(int p) {
        return z0 + column[p] / wide * cell;
    }

    /** The place somebody with their feet at (x, y, z) is at, or the one nearest to that; -1: there is none near by. */
    public int at(double x, double y, double z) {
        // (beside a wall or a stair one stands at its foot, not on it; in the air one is above where one comes down)
        double level = 0.35 + 0.7 * cell;
        int p = at(x, y, z, 1, level, -level);
        return p >= 0 ? p : at(x, y, z, 2, 1.2, -3);
    }

    /** ... within {@code round} columns, from {@code least} to {@code most} metres above those feet. */
    private int at(double x, double y, double z, int round, double most, double least) {
        int i = (int) Math.round((x - x0) / cell), k = (int) Math.round((z - z0) / cell), best = -1;
        double near = 1e9;
        for (int r = 0; r <= round && best < 0; r++) {
            for (int b = Math.max(0, k - r); b <= Math.min(deep - 1, k + r); b++) {
                for (int a = Math.max(0, i - r); a <= Math.min(wide - 1, i + r); a++) {
                    if (Math.max(Math.abs(a - i), Math.abs(b - k)) != r) continue;
                    int c = b * wide + a;
                    for (int p = first[c]; p < first[c + 1]; p++) {
                        double up = high[p] - y;
                        if (up > most || up < least) continue;
                        double dx = x0 + a * cell - x, dz = z0 + b * cell - z, d = dx * dx + dz * dz + up * up * (up > 0 ? 4 : 1);
                        if (d >= near) continue;
                        near = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Whether one can walk from {@code a} to {@code b} in a straight line. Where that line leads between two rows of places,
     * both have to be good to walk on: beside an edge one is over it otherwise.
     */
    public boolean straight(int a, int b) {
        int di = column[b] % wide - column[a] % wide, dk = column[b] / wide - column[a] / wide;
        return along(a, b, di, dk, false) && (di == 0 || dk == 0 || Math.abs(di) == Math.abs(dk) || along(a, b, di, dk, true));
    }

    /** ... by the places to the one side of that line, or to the other. */
    private boolean along(int a, int b, int di, int dk, boolean other) {
        int n = Math.max(Math.abs(di), Math.abs(dk)), p = a, i = 0, k = 0;
        for (int s = 1; s <= n; s++) {
            int ni = other ? Math.ceilDiv(di * s, n) : Math.floorDiv(di * s, n), nk = other ? Math.ceilDiv(dk * s, n) : Math.floorDiv(dk * s, n);
            p = walks[p * 8 + way(ni - i, nk - k)];
            if (p < 0) return false;
            i = ni;
            k = nk;
        }
        return p == b;
    }

    private static int way(int di, int dk) {
        return dk == 0 ? di > 0 ? 0 : 4 : dk > 0 ? di > 0 ? 1 : di == 0 ? 2 : 3 : di < 0 ? 5 : di == 0 ? 6 : 7;
    }

    /** Whether there is free, level ground all round {@code p} for {@code r} metres. */
    public boolean open(int p, double r) {
        int n = (int) Math.ceil(r / cell);
        for (int d = 0; d < 8; d++) {
            int q = p;
            int m = (d & 1) == 0 ? n : (int) Math.ceil(n * 0.71);
            for (int s = 0; s < m; s++) {
                q = walks[q * 8 + d];
                if (q < 0 || Math.abs(high[q] - high[p]) > 0.3 + s * cell * 0.25) return false;
            }
        }
        return true;
    }

    /** How long the way from {@code p} to {@code q} counts when it is taken like this. */
    private double cost(int p, int q, int how) {
        double dx = x(p) - x(q), dz = z(p) - z(q), up = high[q] - high[p], l = Math.sqrt(dx * dx + dz * dz);
        return switch (how) {
            case WALK -> Math.sqrt(l * l + up * up) * (slow[p] + slow[q]) * 0.5;
            case DROP -> l + 1;
            default -> l + 2 + up * 1.6;
        };
    }

    /** Every place one gets to from {@code start}. */
    public boolean[] from(int start) {
        return reach(start, out, outTo);
    }

    /** Every place one gets to {@code goal} from. */
    public boolean[] to(int goal) {
        return reach(goal, into, intoFrom);
    }

    private boolean[] reach(int start, int[] at, int[] other) {
        boolean[] in = new boolean[count()];
        int[] queue = new int[count()];
        int head = 0, tail = 0;
        queue[tail++] = start;
        in[start] = true;
        while (head < tail) {
            int p = queue[head++];
            for (int d = 0; d < 8; d++) {
                int q = walks[p * 8 + d];
                if (q >= 0 && !in[q]) {
                    in[q] = true;
                    queue[tail++] = q;
                }
            }
            for (int e = at[p]; e < at[p + 1]; e++) {
                int q = other[e];
                if (!in[q]) {
                    in[q] = true;
                    queue[tail++] = q;
                }
            }
        }
        return in;
    }

    // ---- the way from one place to another

    /** A way: the places on it, the first and the last one too, and how one gets to each from the one before. */
    public record Way(int[] places, int[] how) {}

    private float[] costs;
    private int[] before, stamps;
    private byte[] hows;
    private int stamp;

    /** The shortest way from {@code a} to {@code b}; null: there is none, or it is not found within {@code most} places looked at. */
    public synchronized Way route(int a, int b, int most) {
        if (costs == null) {
            costs = new float[count()];
            before = new int[count()];
            stamps = new int[count()];
            hows = new byte[count()];
        }
        stamp++;
        Heap h = new Heap();
        costs[a] = 0;
        before[a] = -1;
        stamps[a] = stamp;
        h.push(a, (float) apart(a, b));
        for (int n = 0; h.size > 0 && n < most; n++) {
            int p = h.pop();
            if (p == b) return way(b);
            float at = costs[p];
            for (int d = 0; d < 8; d++) {
                int q = walks[p * 8 + d];
                if (q >= 0) relax(h, p, q, WALK, at, b);
            }
            for (int e = out[p]; e < out[p + 1]; e++) relax(h, p, outTo[e], outHow[e], at, b);
        }
        return null;
    }

    private double apart(int a, int b) {
        double dx = x(a) - x(b), dz = z(a) - z(b);
        return Math.sqrt(dx * dx + dz * dz);
    }

    private void relax(Heap h, int p, int q, int by, float at, int goal) {
        float c = at + (float) cost(p, q, by);
        if (stamps[q] == stamp && c >= costs[q]) return;
        stamps[q] = stamp;
        costs[q] = c;
        before[q] = p;
        hows[q] = (byte) by;
        h.push(q, c + (float) apart(q, goal));
    }

    private Way way(int b) {
        int n = 0;
        for (int p = b; p >= 0; p = before[p]) n++;
        int[] places = new int[n], how = new int[n];
        for (int p = b; p >= 0; p = before[p]) {
            places[--n] = p;
            how[n] = before[p] < 0 ? WALK : hows[p];
        }
        return new Way(places, how);
    }

    /** Places to go on from, the nearest one on top. */
    private static final class Heap {
        private int[] heap = new int[1024];
        private float[] key = new float[1024];
        int size;

        void push(int p, float k) {
            if (size == heap.length) {
                heap = Arrays.copyOf(heap, size * 2);
                key = Arrays.copyOf(key, size * 2);
            }
            int i = size++;
            while (i > 0) {
                int up = (i - 1) / 2;
                if (key[up] <= k) break;
                heap[i] = heap[up];
                key[i] = key[up];
                i = up;
            }
            heap[i] = p;
            key[i] = k;
        }

        /** The least key there is; the place it belongs to is {@link #pop}ped next. */
        float least() {
            return key[0];
        }

        int pop() {
            int top = heap[0], p = heap[--size], i = 0;
            float k = key[size];
            while (true) {
                int c = i * 2 + 1;
                if (c >= size) break;
                if (c + 1 < size && key[c + 1] < key[c]) c++;
                if (key[c] >= k) break;
                heap[i] = heap[c];
                key[i] = key[c];
                i = c;
            }
            heap[i] = p;
            key[i] = k;
            return top;
        }
    }

    // ---- the way to somebody

    /**
     * How far it is from everywhere to the nearest of some places, and which way to go: worked out from those places outward,
     * a little at a time ({@link #more}), while the last one worked out goes on being used.
     */
    public final class Flow {

        private float[] cost = new float[count()], costNow = new float[count()];
        private int[] next = new int[count()], nextNow = new int[count()];
        private byte[] how = new byte[count()], howNow = new byte[count()], whose = new byte[count()], whoseNow = new byte[count()];
        private final Heap heap = new Heap();
        private double far;
        private boolean working, told;
        /** How much room there is to each side everywhere, and how much of it whoever goes this way needs (0: it does not matter). */
        private final float[] room;
        private final double needs;

        Flow(double needs) {
            this.needs = needs;
            room = needs > 0 ? room() : null;
            Arrays.fill(cost, Float.MAX_VALUE);
        }

        /** Whether it has been worked out once. */
        boolean told() {
            return told;
        }

        /** Begin again, from {@code places} (the first {@code n} of them), as far as {@code far} metres of way from them. */
        void begin(int[] places, int n, double far) {
            Arrays.fill(costNow, Float.MAX_VALUE);
            heap.size = 0;
            this.far = far;
            for (int i = 0; i < n; i++) {
                int p = places[i];
                if (p < 0 || costNow[p] == 0) continue;
                costNow[p] = 0;
                nextNow[p] = p;
                howNow[p] = WALK;
                whoseNow[p] = (byte) i;
                heap.push(p, 0);
            }
            working = true;
        }

        boolean working() {
            return working;
        }

        /** Work on it for {@code steps} places. True: it is done, and is what {@link #far} and the others tell of now. */
        boolean more(int steps) {
            if (!working) return true;
            for (int i = 0; i < steps && heap.size > 0; i++) {
                float at = heap.least();
                int p = heap.pop();
                if (at > costNow[p]) continue;
                if (at > far) {
                    heap.size = 0;
                    break;
                }
                for (int d = 0; d < 8; d++) {
                    int q = walks[p * 8 + d];
                    if (q >= 0) relax(q, p, WALK);
                }
                for (int e = into[p]; e < into[p + 1]; e++) relax(intoFrom[e], p, intoHow[e]);
            }
            if (heap.size > 0) return false;
            working = false;
            told = true;
            float[] c = cost;
            cost = costNow;
            costNow = c;
            int[] n = next;
            next = nextNow;
            nextNow = n;
            byte[] h = how;
            how = howNow;
            howNow = h;
            h = whose;
            whose = whoseNow;
            whoseNow = h;
            return true;
        }

        private void relax(int q, int p, int by) {
            // (where it is too narrow one goes only if there is no other way at all)
            float c = costNow[p] + (float) cost(q, p, by) * (room != null && room[q] < needs ? 9 : 1);
            if (c >= costNow[q]) return;
            costNow[q] = c;
            nextNow[q] = p;
            howNow[q] = (byte) by;
            whoseNow[q] = whoseNow[p];
            heap.push(q, c);
        }

        /** How far it is from {@code p}; {@link Float#MAX_VALUE}: there is no way, or it is too far. */
        public float far(int p) {
            return cost[p];
        }

        /** The place after {@code p} on the way, and how one gets there. */
        public int next(int p) {
            return next[p];
        }

        public int how(int p) {
            return how[p];
        }

        /** Which of the places it began from the way leads to. */
        public int whose(int p) {
            return whose[p];
        }
    }

    public Flow flow() {
        return new Flow(0);
    }

    /** ... for somebody who needs {@code room} metres to each side, and goes a long way round for it. */
    Flow flow(double room) {
        return new Flow(room);
    }

    private float[] room;

    /** How far it is from each place to the nearest wall, edge or step, metres, as far as one walks there. */
    synchronized float[] room() {
        if (room != null) return room;
        float[] r = new float[count()];
        Arrays.fill(r, Float.MAX_VALUE);
        Heap h = new Heap();
        for (int p = 0; p < r.length; p++) {
            boolean edge = false;
            for (int d = 0; d < 8; d++) edge |= walks[p * 8 + d] < 0;
            if (!edge) continue;
            r[p] = (float) WIDE;
            h.push(p, r[p]);
        }
        while (h.size > 0) {
            float at = h.least();
            int p = h.pop();
            if (at > r[p]) continue;
            for (int d = 0; d < 8; d++) {
                int q = walks[p * 8 + d];
                float c = at + (float) (cell * ((d & 1) == 0 ? 1 : 1.41421356));
                if (q < 0 || c >= r[q]) continue;
                r[q] = c;
                h.push(q, c);
            }
        }
        return room = r;
    }
}
