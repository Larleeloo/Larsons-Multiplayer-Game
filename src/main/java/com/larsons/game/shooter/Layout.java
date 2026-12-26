package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A room of the looter-shooter, as it is built: what there is to walk on and to hide behind, where a party comes in, and where
 * doors may rise. The program puts it together out of the pieces of a kit ({@link Masonry}), and plans it from nothing but the room's {@link
 * Site}, the same to the last bit on every computer: so nobody has to be sent one. The host and each player compare {@link
 * Ground#sum}.
 *
 * <p>There are two makers of them, {@link Indoors} and {@link Outdoors}. Two rooms were built whole in the workshop instead: {@link Finished}.
 */
public abstract class Layout {

    /** Words that hang in the air: what one is looking at. */
    public record Sign(double x, double y, double z, String text) {}

    /** A place at the room's edge where a door can rise: the middle of its foot, and the way one looks who comes in by it. */
    public record Gate(double x, double y, double z, double yaw) {}

    /**
     * A piece of the kit that stands in this room ({@link Masonry}): where its foot is, how it is turned about the upright axis (radians), how
     * large it is made, whether it is turned round like a glove, and how light its stone is among others of its kind (0 to 1).
     */
    public record Copy(String piece, double x, double y, double z, double yaw, double size, boolean mirrored, double shade) {

        /** Where a point (x, y, z) of the piece is in the room: three rows of four numbers. A quarter turn is one to the last bit. */
        public double[] rows() {
            double c = StrictMath.cos(yaw), s = StrictMath.sin(yaw), m = mirrored ? -size : size;
            if (Math.abs(c) < 1e-9) {
                c = 0;
                s = s < 0 ? -1 : 1;
            } else if (Math.abs(s) < 1e-9) {
                s = 0;
                c = c < 0 ? -1 : 1;
            }
            return new double[]{c * m, 0, s * size, x, 0, size, 0, y, -s * m, 0, c * size, z};
        }
    }

    /** How wide the free ground before a gate is, and how deep. */
    static final double GATE_WIDE = 3.6, GATE_DEEP = 3;

    public final Site site;
    /** What there is to walk on and to run into, by the names the kit's pieces have for it; and last {@link #UNSEEN}. */
    public final List<Ground.Part> parts = new ArrayList<>();
    /** The pieces it is put together from (none: it is one of the finished ones). */
    public final List<Copy> copies = new ArrayList<>();
    public final List<Sign> signs = new ArrayList<>();
    public final List<Gate> gates = new ArrayList<>();
    /** The gate players come in by, which is none of {@link #gates}, and where they then stand: x, y, z, and the way they face. */
    public Gate entry;
    public final List<double[]> starts = new ArrayList<>();
    /** Straw men to shoot at: x, y, z and the way they face. */
    public final List<double[]> dummies = new ArrayList<>();
    /** Where the dead come up from, if not from just anywhere: x, y, z and the way the grave lies. */
    public final List<double[]> graves = new ArrayList<>();
    /** Where the chest with what was sent home stands (null: there is none in this room): x, y, z and the way it faces. */
    public double[] chest;
    /** ... and where one can buy things (null: nowhere). */
    public double[] shop;
    /** ... and where one wagers tokens on the run (null: nowhere). */
    public double[] bets;
    /** Where the boss of this room waits for them (null: there is none): x, y, z. */
    public double[] lair;
    private Ground ground;
    /** What stands in for something that comes from the workshop: one runs into it, but it is not to be drawn. */
    public static final String UNSEEN = "unseen";

    final Maker unseen = new Maker();

    private static final int KEPT = 12;
    private static final Map<Site, java.lang.ref.SoftReference<Layout>> made = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Site, java.lang.ref.SoftReference<Layout>> e) {
            return size() > KEPT;
        }
    };

    /** Those being made just now: who asks for one of them waits for it. */
    private static final Map<Site, CompletableFuture<Layout>> making = new HashMap<>();

    /**
     * That room. The last few are kept, so that a host, their own game and its bots share them. Making one takes from a few
     * hundredths of a second to a second or so on a slow computer: not for a thread that must not wait.
     */
    public static Layout of(Site site) {
        CompletableFuture<Layout> theirs, mine = new CompletableFuture<>();
        synchronized (made) {
            java.lang.ref.SoftReference<Layout> r = made.get(site);
            Layout l = r == null ? null : r.get();
            if (l != null) return l;
            theirs = making.putIfAbsent(site, mine);
        }
        if (theirs != null) return theirs.join();
        try {
            Layout l = switch (site.size()) {
                case HOUSE, HALL -> new Indoors(site);
                case TOMB, GRAVEYARD -> new Finished(site);
                default -> new Outdoors(site);
            };
            synchronized (made) {
                made.put(site, new java.lang.ref.SoftReference<>(l));
            }
            mine.complete(l);
            return l;
        } catch (RuntimeException | Error e) {
            mine.completeExceptionally(e);
            throw e;
        } finally {
            synchronized (made) {
                making.remove(site);
            }
        }
    }

    Layout(Site site) {
        this.site = site;
    }

    public final Ground ground() {
        return ground;
    }

    /** This is what it is to walk on. */
    final void done(Ground g) {
        ground = g;
    }

    // ---- pieces of the kit

    /** What the plain shapes of all pieces come to: by what they are part of and what that is made of. */
    private final Map<String, Maker> plain = new java.util.TreeMap<>();
    private final Map<String, Kind> madeOf = new HashMap<>();

    /** Put this one there: what it looks like is {@link #copies}', and what one runs into goes into {@link #parts} once all is {@link #built}. */
    final Copy put(Copy c) {
        copies.add(c);
        double[] r = c.rows();
        for (Ground.Part p : Masonry.get(c.piece).parts()) {
            Maker m = plain.computeIfAbsent(p.name() + " " + p.kind(), k -> new Maker());
            madeOf.put(p.name() + " " + p.kind(), p.kind());
            m.at(r);
            int[] t = p.triangles();
            float[] at = p.places(), way = p.ways();
            int first = -1;
            for (int i = 0; i < at.length; i += 3) {
                int n = m.corner(at[i], at[i + 1], at[i + 2], way[i] / c.size, way[i + 1] / c.size, way[i + 2] / c.size);
                if (first < 0) first = n;
            }
            for (int i = 0; i < t.length; i += 3) m.triangle(first + t[i], first + t[c.mirrored ? i + 2 : i + 1], first + t[c.mirrored ? i + 1 : i + 2]);
        }
        return c;
    }

    /** What stands beyond the walls: nobody gets there, so only whoever draws the room asks for it. */
    public final List<Copy> beyond = new ArrayList<>();

    /** The ground, if it is under the sky; null: it has floors, and those are pieces like all the rest. */
    public Land land() {
        return null;
    }

    /** All pieces are in their places; {@code limits}: as in {@link Ground#Ground(List, double[])}. */
    final void built(double[] limits) {
        plain.forEach((k, m) -> {
            if (!m.empty()) parts.add(m.part(k.substring(0, k.lastIndexOf(' ')), madeOf.get(k)));
        });
        if (!unseen.empty()) parts.add(unseen.part(UNSEEN, Kind.WOOD));
        done(new Ground(parts, limits));
    }

    // ---- chance and hills, the same everywhere

    /** A number of its own for each of these three, 0 to 1. */
    public final double chance(int a, int b, int c) {
        return chance(site, a, b, c);
    }

    private static double chance(Site site, int a, int b, int c) {
        int h = site.number() * 0x27D4EB2F ^ a * 0x9E3779B1 ^ b * 0x85EBCA6B ^ c * 0xC2B2AE35;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 1) / 2147483648.0;
    }

    private int asked;

    /** One number after the other, 0 to 1 each. */
    final double next() {
        return drawn(site, asked++);
    }

    /** The one that is drawn as the {@code nth} for {@code site} (0: the first), whether that has been built or not. */
    static double drawn(Site site, int nth) {
        return chance(site, nth, 7, 911);
    }

    /** ... 0 to n - 1. */
    final int upTo(int n) {
        return (int) (next() * n);
    }

    /** Hills {@code wide} metres apart: smooth, 0 to 1. */
    final double noise(double x, double z, double wide, int which) {
        double u = x / wide + 1000, v = z / wide + 1000;
        int i = (int) u, k = (int) v;
        u -= i;
        v -= k;
        u = u * u * u * (u * (u * 6 - 15) + 10);
        v = v * v * v * (v * (v * 6 - 15) + 10);
        double a = chance(i, k, which), b = chance(i + 1, k, which), c = chance(i, k + 1, which), d = chance(i + 1, k + 1, which);
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v;
    }

    // ---- what the makers have in common

    /** Sixteen places before gate {@code g}, four in a row, looking the way it does; {@code first} metres in from it. */
    final void starts(Gate g, double first, double apart) {
        entry = g;
        double fx = StrictMath.sin(g.yaw), fz = StrictMath.cos(g.yaw);
        for (int i = 0; i < 16; i++) {
            // (from the middle of a row outward)
            double side = new double[]{-0.5, 0.5, -1.5, 1.5}[i % 4] * apart, on = first + (i / 4) * apart;
            double x = g.x + fx * on - fz * side, z = g.z + fz * on + fx * side;
            starts.add(new double[]{x, height(x, z), z, g.yaw});
        }
    }

    /**
     * Where its soft light is best looked at: the first and the last point (x, y, z), and how far apart they lie at least. null: wherever there
     * is anything.
     */
    public double[] light() {
        return null;
    }

    /** How high the ground is at (x, z), with nothing on it. */
    public double height(double x, double z) {
        return 0;
    }
}
