package com.larsons.game.shooter;

import com.larsons.game.shooter.Places.Frame;
import com.larsons.game.shooter.Places.Idea;

import java.util.ArrayList;
import java.util.List;

/**
 * The places of a room that is mostly water, nowhere deeper than one can wade, always in fog: huts on stilts, a stockade, an abbey that has gone under, the
 * bones of something huge. Who keeps to the ways gets along on planks ({@link #decks}); who leaves them is slow. {@link Places} finds
 * the room for all of it. The water lies at height 0.
 */
final class Swamp {

    private static final double H = Places.H, QUARTER = Places.QUARTER, SPAN = Plan.SPAN;
    /** So high above the water one goes on planks. */
    static final double DECK = 0.30;
    /** Half of how wide those are; how far one of them reaches; half of how wide a platform is. */
    private static final double WIDE = 0.85, LONG = 2.0, PLATFORM = 2.2;

    private final Outdoors o;
    private final Land land;

    Swamp(Outdoors o) {
        this.o = o;
        land = o.land;
    }

    List<Idea> large() {
        return List.of(new Idea(-11, -11, 11, 9.5, -0.32, this::village), new Idea(-7.5, -14.5, 7.5, 12, -0.16, this::bones), new Idea(-12.5, -12.5, 12.5, 12.5, 0.50, this::gathering),
                new Idea(-12.9, -13, 12.9, 15.4, -0.24, new Ruins(o)::abbey), new Idea(-12, -12, 12, 12, -0.28, this::grove), new Idea(-10.6, -10.6, 10.6, 10.6, 0.45, this::stockade));
    }

    List<Idea> small() {
        return List.of(new Idea(-5, -5, 5, 5.6, -0.30, this::hut), new Idea(-5, -5, 5, 5, -0.30, this::jetty), new Idea(-4.5, -4.5, 4.5, 4.5, -0.34, this::raft),
                new Idea(-4.6, -4.6, 4.6, 4.6, 0.35, this::idols), new Idea(-6, -5, 6, 5, -0.20, this::drowned), new Idea(-4.6, -4.6, 4.6, 4.6, -0.18, this::fallen),
                new Idea(-4.6, -4.6, 4.6, 4.8, 0.10, this::skull), new Idea(-5, -5, 5, 5, 0.45, this::tree));
    }

    private boolean luck(double of) {
        return o.next() < of;
    }

    private double any() {
        return o.next() * 6.283;
    }

    /** A way of the place's own, from point to point: over water it goes on planks like all the others. */
    private void lane(Frame f, double... p) {
        double[] q = new double[p.length];
        for (int i = 0; i < p.length; i += 2) {
            q[i] = f.x(p[i], p[i + 1]);
            q[i + 1] = f.z(p[i], p[i + 1]);
        }
        o.lanes.add(q);
        land.way(q, 1.6);
    }

    private void platform(Frame f, double u, double w, double yaw) {
        f.put("platform", u, w, yaw, 1, DECK + 0.02);
        platforms.add(new double[]{f.x(u, w), f.z(u, w)});
    }

    // ---- large ones

    /** Three huts round a platform, and boats. */
    private void village(Frame f) {
        platform(f, 0, 0, 0);
        f.put("hut", -PLATFORM - 4.5, 0, QUARTER, 1, DECK);
        f.put("hut", PLATFORM + 4.5, 0, -QUARTER, 1, DECK);
        if (luck(0.6)) f.put("hut", 0, -PLATFORM - 4.5, 0, 1, DECK);
        else {
            f.put("hut fallen", 0, -7.2, QUARTER * o.upTo(4), 1);
            f.put("boat", -3.9, -4.6, any(), 1, -0.16);
        }
        platform(f, 5.8, 6.2, Math.PI);
        lane(f, 0, PLATFORM - 0.3, 0, 12.4);
        lane(f, 0, 6.2, 5.8 - PLATFORM + 0.3, 6.2);
        f.put("boat", 5.6, 9.4, QUARTER + 0.12, 1, -0.16);
        f.put(luck(0.5) ? "boat sunk" : "boat", -4.6, 5.6, any(), 1, -0.16);
        f.put("rack", -4.4, 8.2, 0.3, 1);
        f.put("rack", 9.4, -6.4, any(), 1);
        f.put("crates", 6.9, 5.4, QUARTER, 0.9, DECK + 0.02);
        f.put(luck(0.5) ? "barrels" : "crate", 1.6, -1.6, any(), 0.9, DECK + 0.02);
        for (int i = 0; i < 5; i++) f.put("lilies", 16 * (o.next() - 0.5), 9 * o.next(), any(), 1, 0);
        for (int s = -1; s <= 1; s += 2) f.put("swamp tree " + (1 + o.upTo(3)), s * 9.4, -9.6, any(), 1);
        f.door(0, 12.4);
    }

    /** What died here was as long as a ship. One goes in between its ribs, and out again. */
    private void bones(Frame f) {
        int n = 8;
        double w = -13.2;
        for (int i = 0; i < n; i++) {
            double size = 0.55 + 0.60 * StrictMath.sin(Math.PI * (i + 1.0) / (n + 0.6));
            w += 1.15 * size + 0.75;
            if (i == 5 && luck(0.6)) continue;
            f.put("great rib", 0.5 * StrictMath.sin(i * 0.7), w, 0.10 * (o.next() - 0.5), size, f.y - 0.10);
            w += 0.55 * size;
        }
        f.put("great skull", 0.4, w + 3.4, 0.16, 1.2, f.y - 0.10);
        for (int s = -1; s <= 1; s += 2) {
            f.put(luck(0.5) ? "idol 1" : "idol 2", s * 4.6, w + 4.4, -s * 0.5, 1);
            f.put(luck(0.6) ? "candles " + (1 + o.upTo(3)) : "effigy", s * 2.9, w + 6.0, any(), 1);
            f.put("knees", s * 6.4, -8 + 6 * o.next(), any(), 1);
        }
        f.put("log", -5.6, -11.6, any(), 1);
        f.door(-9.2, -2.2);
        f.door(9.2, 1.4);
    }

    /** They all look into the fire, and none of them is alive. */
    private void gathering(Frame f) {
        double y = f.y;
        f.shape(-10, -11, 10, 9, (x, z, h) -> {
            double u = f.u(x, z), w = f.w(x, z) + 1, d = Math.sqrt(u * u + w * w) / 9.5;
            return d >= 1 ? h : y + 0.95 * Land.ease((1 - d) * 1.7);
        });
        f.put("brazier", 0, -1, 0, 1.7);
        int n = 7;
        for (int i = 0; i < n; i++) {
            double t = 0.62 + (2 * Math.PI - 1.24) * i / (n - 1.0);
            f.put(luck(0.8) ? "effigy" : "mourner", 4.4 * StrictMath.sin(t), -1 + 4.4 * StrictMath.cos(t), t + Math.PI, 0.95 + 0.15 * o.next());
        }
        f.put("great skull", 0, -8.4, 0, 1.0);
        for (int s = -1; s <= 1; s += 2) {
            f.put("idol " + (1 + o.upTo(2)), s * 3.6, -7.6, -s * 0.4, 1.1);
            f.put("palisade 1", s * H, -11.6, 0, 1);
            f.put("palisade 2", s * 3 * H, -11.6, 0, 1);
            f.put("palisade post", s * 4 * H, -11.6, 0, 1);
            f.put("menhir " + (1 + o.upTo(3)), s * 9.2, 3.5, any(), 0.9);
            f.put("swamp tree " + (1 + o.upTo(3)), s * 10.4, -6.6, any(), 1);
        }
        f.way(2.2, 0, 2, 0, 13.8);
        f.way(1.8, -5, 0, -13.8, 1);
        f.way(1.8, 5, 0, 13.8, 1);
        f.door(0, 13.8);
        f.door(-13.8, 1);
        f.door(13.8, 1);
    }

    /** The largest trees, in a ring round one small island. */
    private void grove(Frame f) {
        double y = f.y;
        f.shape(-5, -5, 5, 5, (x, z, h) -> {
            double d = Math.sqrt((x - f.x) * (x - f.x) + (z - f.z) * (z - f.z)) / 4.8;
            return d >= 1 ? h : y + 0.85 * Land.ease((1 - d) * 2);
        });
        f.put(luck(0.6) ? "lantern of the dead" : "idol 1", 0, 0, 0, 1);
        int n = 6;
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * (i + 0.5) / n + 0.2 * (o.next() - 0.5);
            f.put("swamp tree " + (1 + o.upTo(3)), 8.2 * StrictMath.sin(t), 8.2 * StrictMath.cos(t), any(), 1.1 + 0.25 * o.next());
            f.put("knees", 6.6 * StrictMath.sin(t + 0.45), 6.6 * StrictMath.cos(t + 0.45), any(), 1.1);
        }
        f.put("coffins", -2.1, -1.3, 0.8, 1);
        f.put("raft", 5.4, -1.0, 0.4, 1, 0);
        lane(f, 0, 2.6, 0, 13.4);
        f.door(0, 13.4);
    }

    /** Stakes all round; those who dug here kept the water out, and other things. */
    private void stockade(Frame f) {
        for (int d = 0; d < 4; d++) {
            for (int i = 0; i < 4; i++) {
                if (d == 0 && i == 2 || d == 2 && i == 1) continue;
                double along = (2 * i - 3) * H, off = 4 * H, u = d == 0 || d == 2 ? along : d == 1 ? off : -off, w = d == 0 ? off : d == 2 ? -off : along;
                double luck = o.next();
                f.put("palisade " + (luck < 0.55 ? 1 : luck < 0.85 ? 2 : 3), u, w, d * QUARTER, 1);
            }
            f.put("palisade post", (d % 2 == 0 ? 1 : -1) * 4 * H, (d < 2 ? 1 : -1) * 4 * H, 0, 1.1);
        }
        for (double[] p : new double[][]{{0, 4 * H}, {2 * H, 4 * H}, {-2 * H, -4 * H}, {0, -4 * H}}) f.put("palisade post", p[0], p[1], 0, 1.1);
        f.yard(-6.5, -6.5, 6.5, 6.5, 2);
        f.put("shed", -5.0, 4.6, QUARTER, 1);
        f.put("brazier", 0.4, 0, 0, 1.4);
        f.put("cart", 4.4, -5.0, any(), 1);
        f.put("crates", 6.3, -0.6, QUARTER, 1);
        f.put("barrels", 6.2, 1.9, 0, 1);
        f.put("coffins", 4.8, 5.4, 0.1, 1);
        f.put(luck(0.5) ? "well" : "idol 2", -4.4, -3.2, 0, 1);
        f.put("torch", H + 1.4, 4 * H - 0.22, Math.PI, 1);
        f.way(2.2, H, 3, H, 12.2);
        f.way(2.2, -H, -3, -H, -12.2);
        f.door(H, 12.2);
        f.door(-H, -12.2);
    }

    // ---- small ones

    private void hut(Frame f) {
        f.put("hut", 0, -1.3, 0, 1, DECK);
        lane(f, 0, 3.0, 0, 7.4);
        f.put("boat", 3.7, 0.8, 0.3 * (o.next() - 0.5), 1, -0.16);
        f.put("rack", -3.9, 1.4, QUARTER + 0.2, 1);
        f.put("reeds 1", -3.6, -3.8, any(), 1);
        f.put("swamp tree " + (1 + o.upTo(3)), 4.0, -4.2, any(), 0.95);
        f.door(0, 7.4);
    }

    private void jetty(Frame f) {
        platform(f, 0, -1.4, 0);
        lane(f, 0, 0.5, 0, 6.8);
        for (int s = -1; s <= 1; s += 2) f.put(luck(0.6) ? "boat" : "boat sunk", s * 3.4, -1.2, 0.3 * (o.next() - 0.5), 1, -0.16);
        f.put(luck(0.5) ? "crates" : "barrels", -1.3, -2.6, QUARTER * o.upTo(4), 0.9, DECK + 0.02);
        f.put("rack", 0.2, -4.3, 0, 1);
        f.door(0, 6.8);
    }

    /** Somebody's last journey. It has not got far. */
    private void raft(Frame f) {
        f.put("raft", 0, 0, any(), 1, 0);
        for (int i = 0; i < 4; i++) f.put("lilies", 6 * (o.next() - 0.5), 6 * (o.next() - 0.5), any(), 1, 0);
        for (int i = 0; i < 3; i++) f.put(luck(0.5) ? "mourner" : "drowned stone " + (1 + o.upTo(3)), 3.7 * StrictMath.sin(i * 2.1 + 0.6), 3.7 * StrictMath.cos(i * 2.1 + 0.6), i * 2.1 + 0.6 + Math.PI, 1);
        f.door(0, 6.2);
    }

    private void idols(Frame f) {
        f.put("idol 1", 0, -1.2, 0, 1.15);
        for (int s = -1; s <= 1; s += 2) f.put(luck(0.5) ? "idol 2" : "effigy", s * 2.6, 0.2, -s * 0.5, 1);
        f.put("candles " + (1 + o.upTo(3)), 0.3, 1.6, any(), 1);
        f.way(1.6, 0, 1, 0, 6.4);
        f.door(0, 6.4);
    }

    private void drowned(Frame f) {
        for (int i = 0; i < 9; i++) {
            if (luck(0.15)) continue;
            f.put(luck(0.75) ? "drowned stone " + (1 + o.upTo(3)) : "grave cross " + (1 + o.upTo(4)), (i % 3 - 1) * 3.4 + o.next() - 0.5, (i / 3 - 1) * 2.9 + o.next() - 0.5, 0.5 * (o.next() - 0.5), 0.95 + 0.2 * o.next(), f.y - 0.05);
        }
        f.put(luck(0.5) ? "coffin open" : "coffin broken", 1.6, 1.3, any(), 1);
        f.put("grave light", -1.7, 1.0, 0, 1);
    }

    private void fallen(Frame f) {
        f.put("hut fallen", 0, 0, any(), 1);
        f.put("boat sunk", 3.7, 2.4, any(), 1, -0.1);
        f.put("crate", -3.2, 2.8, any(), 1);
        f.put("log", -1.0, -4.0, any(), 0.8);
    }

    private void skull(Frame f) {
        f.put("great skull", 0, -0.6, 0.3 * (o.next() - 0.5), 1.05);
        for (int s = -1; s <= 1; s += 2) f.put(luck(0.6) ? "candles " + (1 + o.upTo(3)) : "idol 2", s * 2.0, 2.4, any(), 1);
        f.door(0, 6.4);
    }

    private void tree(Frame f) {
        f.put("swamp tree 3", 0, -0.8, any(), 1.3);
        f.put("coffins", 2.6, 1.4, 0.4, 1);
        f.put("lantern stone", -2.0, 2.0, 0, 1);
        f.put("lantern stone", 1.2, 2.9, 0, 1);
        f.put("knees", -2.9, -2.2, any(), 1);
        f.way(1.6, 0, 2.4, 0, 6.6);
        f.door(0, 6.6);
    }

    // ---- planks

    private final List<double[]> platforms = new ArrayList<>();

    /** Wherever one of these ways goes through water, it goes on planks, a lantern beside them now and then; where two of them part over water, there is a platform. */
    void decks(List<double[]> ways) {
        List<double[]> laid = new ArrayList<>();
        for (int n = 0; n < ways.size(); n++) {
            double[] w = ways.get(n);
            int m = w.length / 2;
            double[] far = new double[m];
            for (int i = 1; i < m; i++) far[i] = far[i - 1] + Math.sqrt((w[i * 2] - w[i * 2 - 2]) * (w[i * 2] - w[i * 2 - 2]) + (w[i * 2 + 1] - w[i * 2 - 1]) * (w[i * 2 + 1] - w[i * 2 - 1]));
            double all = far[m - 1], step = 0.25;
            int parts = (int) (all / step);
            double since = o.next() * 6;
            int side = o.upTo(2) * 2 - 1;
            // from where to where it is wet; a dry step or two between makes no difference
            for (int i = 0; i <= parts; i++) {
                if (!wet(w, far, i * step)) continue;
                int from = i, to = i;
                for (int j = i; j <= parts && j - to < 10; j++) if (wet(w, far, j * step)) to = j;
                i = to + 1;
                if (to - from < 2) continue;
                double a = Math.max(0, from * step - 0.7), b = Math.min(all, to * step + 0.7), high = DECK + 0.012 * (n % 3);
                int many = (int) Math.ceil((b - a) / LONG);
                double[] before = null;
                boolean met = false;
                for (int q = 0; q < many; q++) {
                    double s = a + (q + 0.5) * (b - a) / many, x = at(w, far, s, 0), z = at(w, far, s, 1);
                    double yaw = StrictMath.atan2(at(w, far, s + 0.9, 0) - at(w, far, s - 0.9, 0), at(w, far, s + 0.9, 1) - at(w, far, s - 0.9, 1));
                    double[] near = null;
                    for (double[] d : laid) if (d[2] != n && (d[0] - x) * (d[0] - x) + (d[1] - z) * (d[1] - z) < 1.3 * 1.3) near = d;
                    if (near != null != met && (near != null ? q > 0 : before != null)) {
                        double[] d = near != null ? near : before;
                        boolean room = true;
                        for (double[] p : platforms) room &= (p[0] - d[0]) * (p[0] - d[0]) + (p[1] - d[1]) * (p[1] - d[1]) > 49;
                        if (room && o.places.put(new Layout.Copy("platform", d[0], DECK + 0.045, d[1], d[3], 1, false, o.next()))) platforms.add(new double[]{d[0], d[1]});
                    }
                    met = near != null;
                    if (met) {
                        before = near;
                        continue;
                    }
                    boolean on = false;
                    for (double[] p : platforms) on |= (p[0] - x) * (p[0] - x) + (p[1] - z) * (p[1] - z) < 2.3 * 2.3;
                    if (on) continue;
                    double luck = o.next();
                    o.put(new Layout.Copy(luck < 0.60 ? "deck 1" : luck < 0.82 ? "deck 2" : "deck 3", x, high, z, yaw + (luck * 37 % 1 < 0.5 ? Math.PI : 0), 1, false, o.next()));
                    laid.add(new double[]{x, z, n, yaw});
                    since += LONG;
                    if (since > 11) {
                        double c = StrictMath.cos(yaw), t = StrictMath.sin(yaw), off = side * (WIDE + 0.14);
                        boolean lit = false;
                        for (double[] p : platforms) lit |= (p[0] - x) * (p[0] - x) + (p[1] - z) * (p[1] - z) < 25;
                        if (!lit) o.places.put(new Layout.Copy("plank lantern", x + off * c, high, z - off * t, side > 0 ? yaw + Math.PI : yaw, 1, false, o.next()));
                        since = 0;
                        side = -side;
                    }
                }
            }
        }
    }

    private boolean wet(double[] w, double[] far, double s) {
        return land.height(at(w, far, s, 0), at(w, far, s, 1)) < 0.08;
    }

    /** Where one is {@code s} metres along way {@code w}: x (0) or z (1). */
    private static double at(double[] w, double[] far, double s, int of) {
        int i = 1;
        while (i < far.length - 1 && far[i] < s) i++;
        double t = Math.max(0, Math.min(1, (s - far[i - 1]) / Math.max(1e-9, far[i] - far[i - 1])));
        return w[i * 2 - 2 + of] + (w[i * 2 + of] - w[i * 2 - 2 + of]) * t;
    }

    // ---- between them

    /** What grows in one spot, or has sunk there. */
    void fill(double x, double z) {
        double h = land.height(x, z), luck = o.next();
        String tree = "swamp tree " + (1 + o.upTo(3));
        if (h < -0.05) {
            if (luck < 0.36) {
                if (o.places.stand(tree, x, z, any(), 0.85 + 0.4 * o.next(), 0.6) && luck(0.7)) o.places.stand("knees", x + 2.4 * (o.next() - 0.5) + 1.6, z + 2.4 * (o.next() - 0.5) + 1.6, any(), 0.8 + 0.4 * o.next(), 0.2);
            } else if (luck < 0.44) o.places.stand("drowned stone " + (1 + o.upTo(3)), x, z, any(), 1, 0.3);
            else if (luck < 0.52) o.places.stand("log", x, z, any(), 0.8 + 0.3 * o.next(), 0.4);
            else if (luck < 0.55) o.places.stand("boat sunk", x, z, any(), 1, 0.4);
            else if (luck < 0.59) o.places.stand("fallen tree", x, z, any(), 1, 0.4);
            else if (luck < 0.80) for (int i = 0; i < 2; i++) wild("lilies", x + 5 * (o.next() - 0.5), z + 5 * (o.next() - 0.5), 0, 0.9 + 0.5 * o.next(), 1.0);
            return;
        }
        if (luck < 0.34) o.places.stand(tree, x, z, any(), 0.8 + 0.4 * o.next(), 0.6);
        else if (luck < 0.44) o.places.stand("dead tree " + (1 + o.upTo(4)), x, z, any(), 0.8 + 0.4 * o.next(), 0.5);
        else if (luck < 0.54) o.places.stand("log", x, z, any(), 0.8 + 0.3 * o.next(), 0.4);
        else if (luck < 0.62) o.places.stand("menhir " + (1 + o.upTo(3)), x, z, any(), 0.8 + 0.3 * o.next(), 0.4);
        else if (luck < 0.74) for (int i = 0; i < 3; i++) o.places.stand("headstone " + (1 + o.upTo(9)), x + (i - 1) * 2.1, z + 0.6 * (o.next() - 0.5), 0.3 * (o.next() - 0.5), 1, 0.3);
        else if (luck < 0.86) o.places.stand("thorns " + (1 + o.upTo(2)), x, z, any(), 0.9 + 0.5 * o.next(), 0);
        else if (luck < 0.92) o.places.stand("tree stump", x, z, any(), 1, 0.3);
        else o.places.stand("effigy", x, z, any(), 1, 0.4);
    }

    /** Reeds, {@code many} clumps of them: along every shore, and out in the water where it is not deep. */
    void reeds(int many) {
        for (int i = 0; i < many; i++) {
            double x = (2 * o.next() - 1) * (o.half - 2), z = (2 * o.next() - 1) * (o.half - 2), h = land.height(x, z);
            if (h > 0.12 || h < -0.30 && o.noise(x, z, 9, 91) < 0.55) continue;
            for (int k = 0; k < 3; k++) wild("reeds " + (1 + o.upTo(2)), x + 1.7 * (o.next() - 0.5), z + 1.7 * (o.next() - 0.5), Double.NaN, 0.8 + 0.5 * o.next(), 0.5);
        }
    }

    /** Something that is in nobody's way, at height {@code y}, or on the ground: only not where people go. */
    private void wild(String piece, double x, double z, double y, double size, double room) {
        if (!o.free.open(x, z, room)) return;
        o.put(new Layout.Copy(piece, x, Double.isNaN(y) ? land.height(x, z) : y, z, any(), size, luck(0.5), o.next()));
    }

    /** What one sees of it beyond the wall, if the fog lets one. */
    static final String[] BEYOND = {"swamp tree 1", "swamp tree 2", "swamp tree 3", "hut", "swamp tree 1", "swamp tree 2"};
}
