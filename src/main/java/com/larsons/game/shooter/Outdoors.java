package com.larsons.game.shooter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The rooms under the sky: a field a hundred metres across, a stadium, or five of them. First come the hills, the outer wall and its gates. Then
 * {@link Places} says what there is to come upon - a chapel on its terrace, a barrow, a street of the dead - and each of those has the
 * ground made the way it needs it. Trodden ways join them all ({@link Trails}), and what is left between fills with rows of
 * graves, dead trees and thorns. The land goes on beyond the wall, and so does what stands on it.
 */
final class Outdoors extends Layout {

    static final double SPAN = Plan.SPAN, HALF = Plan.HALF;
    /** How wide the paths are. */
    private static final double WAY = 2.3;

    final Land land;
    final Free free;
    final Places places;
    final double half;
    /** How many times {@link #SPAN} it is across; how high its hills are, 1 the highest. */
    final int spans;
    private final double steep;
    /** Whether it is mostly water, and all rather flat. */
    private final boolean swamp;
    private final Site.Size size;
    /** What is put in its place once the ground lies as it lies. */
    final List<Runnable> later = new ArrayList<>();
    /** Where each gate is: its side of the wall, and the line of the grid its middle is on; and which piece it is. */
    private final List<int[]> at = new ArrayList<>();
    private final List<String> looks = new ArrayList<>();
    private final List<double[]> ways = new ArrayList<>();
    /** Which gate is the way in. */
    private int way;

    /** A way that wants to be joined to the others: where it ends. */
    record End(double x, double z, int place) {}

    final List<End> ends = new ArrayList<>();
    /** Ways the places have of their own. */
    final List<double[]> lanes = new ArrayList<>();

    Outdoors(Site site) {
        super(site);
        size = site.size();
        boolean home = size == Site.Size.GATEHOUSE;
        spans = home ? Gatehouse.SPANS : size == Site.Size.LAIR ? 20 : size == Site.Size.FIELD ? 24 : size == Site.Size.STADIUM ? 55 : 119;
        half = spans * HALF;
        swamp = site.style() == Site.Style.SWAMP;
        steep = home || size.field() ? 0.42 : size == Site.Size.STADIUM ? 0.75 : 1;
        boolean five = size == Site.Size.FIVE;
        land = new Land(this, half, five ? HALF : SPAN / 4, five ? 4 : 2, this::hills);
        if (swamp) land.flood(0);
        free = new Free(-half, -half, half, half);
        if (home) {
            places = new Places(this);
            places.whole(new Gatehouse(this)::lay);
            land.settle();
            for (Runnable r : later) r.run();
            places.beyond();
            land.parts(parts);
            built(new double[]{-Gatehouse.LAST, -Gatehouse.LAST, Gatehouse.LAST, Gatehouse.LAST});
            return;
        }
        gates();
        places = new Places(this);
        places.choose();
        trails();
        ways.addAll(0, lanes);
        places.wet();
        land.settle();
        double in = 1.2;
        free.open(-half + in, -half + in, half - in, half - in);
        for (Gate g : gates) free.keep(g.x(), g.z(), g.x() + 5 * StrictMath.sin(g.yaw()), g.z() + 5 * StrictMath.cos(g.yaw()), GATE_WIDE / 2 + 0.6);
        edge();
        for (Runnable r : later) r.run();
        places.decks(ways);
        for (double[] w : ways) for (int i = 0; i + 3 < w.length; i += 2) free.keep(w[i], w[i + 1], w[i + 2], w[i + 3], WAY / 2 + 0.25);
        Gate first = gates.get(way);
        starts(first, 1.9, 1.3);
        for (double[] s : starts) free.keep(s[0], s[2], s[0], s[2], 0.9);
        places.beside(ways);
        places.fill();
        places.beyond();
        gates.remove(way);
        land.parts(parts);
        built(new double[]{-half, -half, half, half});
    }

    // ---- the lie of the land

    /** How high the ground would be at (x, z) if nobody had ever built here. */
    private double hills(double x, double z) {
        if (swamp) return bog(x, z);
        double h = (15 * noise(x, z, 70, 1) + 6 * noise(x, z, 31, 2) + 1.3 * noise(x, z, 12, 3) - 10) * steep;
        double dx = Math.max(0, Math.abs(x) - half), dz = Math.max(0, Math.abs(z) - half), off = Math.sqrt(dx * dx + dz * dz);
        // (beyond the wall it rises, so that one sees it over the wall)
        return off <= 0 ? h : h + (11 * noise(x, z, 45, 9) + 5) * Land.ease(off / 95);
    }

    /** Islands in shallow water, which is at height 0. */
    private double bog(double x, double z) {
        double h = 2.7 * noise(x, z, 33, 1) + 1.3 * noise(x, z, 14, 2) + 0.35 * noise(x, z, 5, 3) - 2.32;
        double dx = Math.max(0, Math.abs(x) - half), dz = Math.max(0, Math.abs(z) - half), off = Math.sqrt(dx * dx + dz * dz);
        h += (9 * noise(x, z, 45, 9) + 3) * Land.ease((off - 14) / 100);
        return h > 0 ? h : -0.46 * (1 - StrictMath.exp(2.2 * h));
    }

    @Override
    public double height(double x, double z) {
        return land.height(x, z);
    }

    @Override
    public Land land() {
        return land;
    }

    @Override
    public double[] light() {
        Ground g = ground();
        double step = spans <= 24 ? 2 : size == Site.Size.STADIUM ? 4 : 8;
        return new double[]{-half - step / 2, g.lowest + 1.7, -half - step / 2, half + step / 2, g.highest, half + step / 2, step};
    }

    // ---- the wall and its gates

    /** Which way one looks who stands at side {@code s} of the wall and looks into the room. */
    private static double yaw(int s) {
        return new double[]{0, -Math.PI / 2, Math.PI, Math.PI / 2}[s];
    }

    private double x(int side, double along, double in) {
        return side == 0 || side == 2 ? along : side == 1 ? half - in : -half + in;
    }

    private double z(int side, double along, double in) {
        return side == 0 ? -half + in : side == 2 ? half - in : along;
    }

    private void gates() {
        int[] each = size == Site.Size.LAIR ? new int[]{1, 2, 1, 1} : size == Site.Size.FIELD ? new int[]{2, 1, 2, 1} : size == Site.Size.STADIUM ? new int[]{2, 2, 2, 2} : new int[]{3, 3, 3, 3};
        int turn = upTo(4);
        way = upTo(each[0] + each[1] + each[2] + each[3]);
        for (int s = 0; s < 4; s++) {
            int side = (s + turn) % 4, many = each[s];
            for (int i = 0; i < many; i++) {
                int line = (int) Math.round(spans * (i + 0.5 + (next() - 0.5) * 0.55) / many);
                line = Math.max(3, Math.min(spans - 3, line));
                double along = -half + line * SPAN, y = 0;
                for (int k = -1; k <= 1; k++) y += hills(x(side, along + k * 4, 2), z(side, along + k * 4, 2)) / 3;
                if (swamp) y = Math.max(y, 0.42);
                double a = SPAN + 1.6, x0 = x(side, along - a, -4), z0 = z(side, along - a, -4), x1 = x(side, along + a, 6.3), z1 = z(side, along + a, 6.3);
                land.level(Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1), y, 8);
                gates.add(new Gate(x(side, along, 0.20), y, z(side, along, 0.20), yaw(side)));
                at.add(new int[]{side, line});
                looks.add(next() < 0.4 ? "yard gate tower" : "yard gate");
                double ex = x(side, along, 5.5), ez = z(side, along, 5.5);
                ends.add(new End(ex, ez, -1 - i - side * 10));
                land.way(new double[]{x(side, along, 0), z(side, along, 0), ex, ez}, 3.0);
                land.trodden(x(side, along, 1.6), z(side, along, 1.6), 2.6);
            }
        }
    }

    /**
     * The wall all round, a piece of it every {@link #SPAN}, each as high as the ground before it lies; here and there it is a fence, and one sees the
     * land beyond. Where there are ruins, a part of it is what is left of the outermost of them.
     */
    private void edge() {
        for (int i = 0; i < gates.size(); i++) {
            int[] a = at.get(i);
            double along = -half + a[1] * SPAN;
            free.put(put(new Copy(looks.get(i), x(a[0], along, 0), gates.get(i).y(), z(a[0], along, 0), yaw(a[0]), 1, next() < 0.5, next())));
        }
        boolean ruins = site.style() == Site.Style.RUINS;
        for (int s = 0; s < 4; s++) {
            double before = 1e9;
            String was = "";
            for (int i = 0; i <= spans; i++) {
                boolean gate = i == spans, close = false;
                for (int[] a : at) {
                    if (a[0] == s && (i == a[1] - 1 || i == a[1])) gate = true;
                    if (a[0] == s && (i == a[1] - 1 || i == a[1] + 1)) close = true;
                }
                double line = -half + i * SPAN, mid = line + HALF, h = gate ? 1e9 : height(x(s, mid, 0.3), z(s, mid, 0.3));
                boolean open = noise(x(s, mid, 0) * 1.3, z(s, mid, 0) * 1.3, 34, 81) > 0.60, old = ruins && noise(x(s, mid, 0), z(s, mid, 0), 19, 88) > 0.50;
                double luck = chance(i, s, 82);
                String what = gate ? "" : swamp ? luck < 0.55 ? "palisade 1" : luck < 0.92 ? "palisade 2" : "palisade 3" : old ? luck < 0.36 ? "abbey window" : luck < 0.64 ? "abbey wall" : "abbey window open"
                        : open ? "yard fence" : luck < 0.60 ? "yard wall 1" : luck < 0.90 ? "yard wall 2" : "yard wall 3";
                if (!gate) free.put(put(new Copy(what, x(s, mid, 0), h, z(s, mid, 0), yaw(s), 1, luck * 7 % 1 < 0.5, chance(i, s, 83))));
                // a pillar where two of them meet that are not level, or not of a kind, at each corner of the room, and now and then
                double top = Math.max(before > 1e8 ? -1e9 : before, h > 1e8 ? -1e9 : h);
                boolean corner = i == 0 || i == spans;
                if (swamp) {
                    if (!close && top > -1e8) put(new Copy("palisade post", x(s, line, 0), top + (corner ? 0.3 : 0.1 * chance(i, s, 85)), z(s, line, 0), yaw(s), corner ? 1.3 : 1, false, chance(i, s, 84)));
                } else if (!close && !corner && top > -1e8 && (what.startsWith("abbey") || was.startsWith("abbey"))) {
                    free.put(put(new Copy("abbey pier", x(s, line, 0), top, z(s, line, 0), yaw(s), 1, false, chance(i, s, 84))));
                } else if (!close && (corner && s % 2 == 0 || !corner && (Math.abs(before - h) > 0.09 || !what.equals(was) || i % 4 == 0)) && top > -1e8) {
                    put(new Copy(open || i % 8 == 0 ? "yard pillar 2" : "yard pillar 1", x(s, line, 0), top + (corner ? 0.25 : 0), z(s, line, 0), yaw(s), corner ? 1.15 : 1, false, chance(i, s, 84)));
                }
                before = h;
                was = what;
            }
        }
    }

    // ---- the ways

    /** Join all ends: each to the nearest it is not joined to yet until one gets everywhere, and then a few more for whoever does not like to go back the way they came. */
    private void trails() {
        Trails t = new Trails(this, land, size == Site.Size.FIVE ? 3.0 : 1.5);
        places.shut(t);
        for (End e : ends) t.open(e.x, e.z);
        int n = ends.size();
        record Pair(int a, int b, double far) {}
        List<Pair> pairs = new ArrayList<>();
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                End p = ends.get(a), q = ends.get(b);
                double far = Math.sqrt((p.x - q.x) * (p.x - q.x) + (p.z - q.z) * (p.z - q.z));
                // (whoever goes through a place needs no way round it)
                pairs.add(new Pair(a, b, p.place == q.place ? 0 : far));
            }
        }
        pairs.sort((p, q) -> p.far != q.far ? Double.compare(p.far, q.far) : p.a != q.a ? Integer.compare(p.a, q.a) : Integer.compare(p.b, q.b));
        int[] part = new int[n], many = new int[n];
        for (int i = 0; i < n; i++) part[i] = i;
        List<Pair> join = new ArrayList<>(), more = new ArrayList<>();
        for (Pair p : pairs) {
            if (part[p.a] != part[p.b]) {
                if (p.far > 0) {
                    join.add(p);
                    many[p.a]++;
                    many[p.b]++;
                }
                int gone = part[p.b], stays = part[p.a];
                for (int i = 0; i < n; i++) if (part[i] == gone) part[i] = stays;
            } else if (p.far > 0 && many[p.a] < 2 && many[p.b] < 3) {
                more.add(p);
                many[p.a]++;
                many[p.b]++;
            }
        }
        join.addAll(more);
        for (Pair p : join) {
            End a = ends.get(p.a), b = ends.get(p.b);
            double[] w = t.way(a.x, a.z, b.x, b.z);
            if (w == null) continue;
            ways.add(w);
            land.way(w, WAY);
        }
    }
}
