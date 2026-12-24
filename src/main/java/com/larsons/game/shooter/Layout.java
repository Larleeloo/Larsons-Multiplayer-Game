package com.larsons.game.shooter;

import com.larsons.game.shooter.Ground.Kind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * A room of the looter-shooter, as it is built: what there is to walk on and to hide behind, where a party comes in, where
 * doors may rise, and where its lamps hang. Most are in gray shapes so far, and made by the program out of the room's {@link
 * Site}, the same to the last bit on every computer ({@link Maker}): so such a room takes no files, and nobody has to be sent
 * one. The host and each player compare {@link Ground#sum}.
 *
 * <p>There are three makers of them: {@link Gatehouse}, {@link Indoors} and {@link Outdoors}. The first rooms that look the way
 * all are to look in the end come from the workshop instead: {@link Finished}.
 */
public abstract class Layout {

    /** Words that hang in the air: what one is looking at. */
    public record Sign(double x, double y, double z, String text) {}

    /** A place at the room's edge where a door can rise: the middle of its foot, and the way one looks who comes in by it. */
    public record Gate(double x, double y, double z, double yaw) {}

    /** A lamp: where, how bright, and its colour (0 warm, 1 cold). */
    public record Lamp(double x, double y, double z, double bright, double cold) {}

    /** How wide the free ground before a gate is, and how deep. */
    static final double GATE_WIDE = 3.6, GATE_DEEP = 3;

    public final Site site;
    /** What it is made of, by name: {@code floor}, {@code hills}, {@code stone}, {@code wood}, {@code rubble}, {@code mud}, {@code roof}; and last {@link
     * #UNSEEN}. */
    public final List<Ground.Part> parts = new ArrayList<>();
    public final List<Sign> signs = new ArrayList<>();
    public final List<Gate> gates = new ArrayList<>();
    public final List<Lamp> lamps = new ArrayList<>();
    /** Where players come in: x, y, z, and the way they face. */
    public final List<double[]> starts = new ArrayList<>();
    /** Straw men to shoot at: x, y, z and the way they face. */
    public final List<double[]> dummies = new ArrayList<>();
    /** Where the dead come up from, if not from just anywhere: x, y, z and the way the grave lies. */
    public final List<double[]> graves = new ArrayList<>();
    /** Where the chest with what was sent home stands (null: there is none in this room): x, y, z and the way it faces. */
    public double[] chest;
    /** ... and where one can buy things (null: nowhere). */
    public double[] shop;
    private Ground ground;
    /** What stands in for something that comes from the workshop: one runs into it, but it is not to be drawn. */
    public static final String UNSEEN = "unseen";

    final Maker stone = new Maker(), wood = new Maker(), rubble = new Maker(), floor = new Maker(), mud = new Maker(), roof = new Maker(), hills = new Maker(), unseen = new Maker();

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
                case GATEHOUSE -> new Gatehouse(site);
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

    /** All of it has been made. */
    final void done() {
        add(hills, "hills", Kind.EARTH);
        add(floor, "floor", Kind.STONE);
        add(mud, "mud", Kind.MUD);
        add(stone, "stone", Kind.STONE);
        add(wood, "wood", Kind.WOOD);
        add(rubble, "rubble", Kind.STONE);
        add(roof, "roof", Kind.STONE);
        add(unseen, UNSEEN, Kind.WOOD);
        done(new Ground(parts));
    }

    /** ... and this is what it is to walk on. */
    final void done(Ground g) {
        ground = g;
    }

    private void add(Maker m, String name, Kind kind) {
        if (!m.empty()) parts.add(m.part(name, kind));
    }

    // ---- chance and hills, the same everywhere

    /** A number of its own for each of these three, 0 to 1. */
    final double chance(int a, int b, int c) {
        int h = site.number() * 0x27D4EB2F ^ a * 0x9E3779B1 ^ b * 0x85EBCA6B ^ c * 0xC2B2AE35;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return ((h ^ h >>> 15) >>> 1) / 2147483648.0;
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
        double fx = StrictMath.sin(g.yaw), fz = StrictMath.cos(g.yaw);
        for (int i = 0; i < 16; i++) {
            // (from the middle of a row outward)
            double side = new double[]{-0.5, 0.5, -1.5, 1.5}[i % 4] * apart, on = first + (i / 4) * apart;
            double x = g.x + fx * on - fz * side, z = g.z + fz * on + fx * side;
            starts.add(new double[]{x, height(x, z), z, g.yaw});
        }
    }

    /** How high the ground is at (x, z), with nothing on it. */
    double height(double x, double z) {
        return 0;
    }

    /** How far (x, z) is from the free ground before the gate nearest to it, metres; less than 0: in it. */
    final double clear(double x, double z) {
        double least = 1e9;
        for (Gate g : gates) {
            double fx = StrictMath.sin(g.yaw), fz = StrictMath.cos(g.yaw), dx = x - g.x, dz = z - g.z;
            double on = dx * fx + dz * fz, side = Math.abs(dz * fx - dx * fz);
            least = Math.min(least, Math.max(side - GATE_WIDE / 2, on - GATE_DEEP));
        }
        for (double[] s : starts) least = Math.min(least, Math.sqrt((x - s[0]) * (x - s[0]) + (z - s[2]) * (z - s[2])) - 0.9);
        return least;
    }

    /** A chest of stone for the dead, {@code yaw} its long way: about as high as one's belt. */
    final void sarcophagus(double x, double y, double z, double yaw) {
        stone.at(x, y, z, yaw);
        stone.block(-0.62, -0.5, -1.25, 0.62, 0.78, 1.25, true);
        stone.block(-0.72, 0.78, -1.36, 0.72, 0.98, 1.36, false);
        stone.home();
    }

    /** A crate, {@code big} metres wide. */
    final void crate(double x, double y, double z, double yaw, double big) {
        wood.at(x, y, z, yaw);
        wood.block(-big / 2, -0.3, -big / 2, big / 2, big, big / 2, true);
        wood.home();
    }
}
