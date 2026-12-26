package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Copies;
import com.larsons.game.g3d.world.Kit;
import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.Room;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Shaper;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Site;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What a room of the looter-shooter looks like ({@link Layout}). Most are put together out of the workshop's pieces ({@link Kit}), just as the
 * rules did it, in a light and an air of their own ({@link ShooterMood}). Two were built whole in the workshop, and are read from the game's
 * files. If a copy of the game has no such files, a room is gray, ruled into metres, in the light of its lamps or under a bright moon. What stands
 * and moves in a room comes from elsewhere ({@link ShooterProps}, {@link ShooterCast}).
 */
final class ShooterLook {

    final Layout room;
    final Scene scene;
    /** What a finished room was built with that can move: the slabs over its graves, what closes its gates. Empty in a gray one. */
    final List<Fixed> fixed;
    /** So many of the triangles one can run into in a gray room are to be seen, the first ones ({@link Layout#UNSEEN}). */
    final int seen;
    /** What a slab and a gate's leaf are called in its files. */
    static final String SLAB = "ledger", LEAF = "leaf", WING = "wing";

    /** One of those, and how it stands when nobody has touched it. */
    record Fixed(Thing thing, float[] lies) {}

    /** The way to the moon, and its light's colour. */
    private static final List<Double> MOON = List.of(0.50, 0.66, -0.56), MOONLIGHT = List.of(0.56, 0.72, 1.0);
    /** A lamp's colour, and how many watts one of middling brightness has, under a roof and under the sky. */
    static final double[] WARM = {1.0, 0.60, 0.28}, COOL = {0.42, 0.72, 1.0};
    private static final double INSIDE = 105, OUTSIDE = 115;
    /** So much fog a metre in a foul room that 24 metres off next to nothing is left to see: as far as the monsters see in it, too. */
    private static final double FOUL = 0.105;

    /**
     * What {@code room} looks like (any thread: it takes from some hundredths of a second to a few seconds). {@code folder}: where the
     * finished ones are, and {@code textures} what they are made of; if a copy of the game has none of it, they are gray like the rest.
     */
    static ShooterLook of(Layout room, Path folder, Textures textures, Kit kit) throws IOException {
        String name = room.site.size().name().toLowerCase(Locale.ROOT);
        if (!room.copies.isEmpty() && kit != null && room.copies.stream().allMatch(c -> kit.get(c.piece()) != null)) return new ShooterLook(room, folder, textures, kit);
        if (!room.site.size().finished() || !Files.isRegularFile(folder.resolve("rooms").resolve(name + ".shapes"))) return new ShooterLook(room);
        return new ShooterLook(room, Scene.load(folder.resolve("rooms"), name, folder.resolve("things"), textures));
    }

    private ShooterLook(Layout room, Scene scene) {
        this.room = room;
        this.scene = scene;
        fixed = scene.things.stream().map(t -> new Fixed(t, t.matrix.clone())).toList();
        seen = Integer.MAX_VALUE;
    }

    /** Whether it is one of the finished ones, with textures and all. */
    boolean finished() {
        return !fixed.isEmpty();
    }

    /** The slab or the leaf nearest to (x, z), if it is right there; null: there is none. */
    Fixed at(String what, double x, double z) {
        Fixed best = null;
        double least = 1.2;
        for (Fixed f : fixed) {
            double d = Math.hypot(f.lies[12] - x, f.lies[14] - z);
            if (!f.thing.prop.name.equals(what) || d >= least) continue;
            least = d;
            best = f;
        }
        return best;
    }

    /**
     * What of {@link #fixed} is met first, less than {@code far} metres from (x, y, z) along (dx, dy, dz) (null: nothing). Where, and which way
     * that faces, is then in {@code hit}.
     */
    Fixed meets(double x, double y, double z, double dx, double dy, double dz, double far, Bvh.Hit hit) {
        Fixed first = null;
        double t = far, nx = 0, ny = 0, nz = 0;
        for (Fixed f : fixed) {
            float[] m = f.thing.matrix;
            double ox = x - m[12], oy = y - m[13], oz = z - m[14];
            if (!f.thing.shown || ox * ox + oy * oy + oz * oz > 49 + far * far) continue;
            // (in its own axes)
            if (!f.thing.prop.rays.hit((float) (ox * m[0] + oy * m[1] + oz * m[2]), (float) (ox * m[4] + oy * m[5] + oz * m[6]), (float) (ox * m[8] + oy * m[9] + oz * m[10]),
                    (float) (dx * m[0] + dy * m[1] + dz * m[2]), (float) (dx * m[4] + dy * m[5] + dz * m[6]), (float) (dx * m[8] + dy * m[9] + dz * m[10]), (float) t, hit)) continue;
            first = f;
            t = hit.t;
            nx = hit.nx * m[0] + hit.ny * m[4] + hit.nz * m[8];
            ny = hit.nx * m[1] + hit.ny * m[5] + hit.nz * m[9];
            nz = hit.nx * m[2] + hit.ny * m[6] + hit.nz * m[10];
        }
        if (first == null) return null;
        hit.t = (float) t;
        hit.nx = (float) nx;
        hit.ny = (float) ny;
        hit.nz = (float) nz;
        return first;
    }

    /** Put together out of the kit. */
    private ShooterLook(Layout room, Path folder, Textures textures, Kit kit) throws IOException {
        this.room = room;
        seen = Integer.MAX_VALUE;
        ShooterMood mood = ShooterMood.of(room);
        List<RoomFile.Lamp> lamps = new ArrayList<>();
        List<Copies.Copy> copies = new ArrayList<>();
        Map<String, Object> json = new LinkedHashMap<>(mood.air());
        boolean roofed = room.site.size().roofed();
        // what light each piece brings along, where that then is; the widest hole in the roof has a beam of its own
        record Lit(RoomFile.Lamp lamp, double[] rows, boolean above) {}
        List<Lit> all = new ArrayList<>();
        List<Layout.Copy> stand = new ArrayList<>(room.copies);
        stand.addAll(room.beyond);
        for (Layout.Copy c : stand) {
            double[] r = c.rows();
            float[] rows = new float[12];
            for (int i = 0; i < 12; i++) rows[i] = (float) r[i];
            copies.add(new Copies.Copy(c.piece(), rows, (float) c.shade(), 1));
            for (RoomFile.Lamp l : kit.get(c.piece()).file.lamps) all.add(new Lit(l, r, c.piece().contains("vault")));
        }
        double most = 100;
        Lit best = null;
        for (Lit l : all) if (roofed && l.above && l.lamp.kind().equals("glow") && l.lamp.watts() > most) {
            most = l.lamp.watts();
            best = l;
        }
        double[] c = mood.cold();
        if (best != null) {
            double[] at = at(best.rows, best.lamp.x(), best.lamp.y(), best.lamp.z()), to = {at[0] - 0.9, room.height(at[0], at[2]), at[2] - 0.6};
            double up = 17.5 / (at[1] - to[1]);
            json.put("beam", map("from", List.of(to[0] + (at[0] - to[0]) * up, to[1] + 17.5, to[2] + (at[2] - to[2]) * up), "to", List.of(to[0], to[1], to[2]),
                    "colour", List.of(c[0], c[1], c[2]), "watts", 110 * most * mood.colds(), "cone", 26.0, "soft", 0.35, "shaft", 0.0045 * Math.sqrt(most)));
            // (what the lit floor under it sends out all round: from the middle of the vault, as near to no wall as it can be)
            lamps.add(new RoomFile.Lamp((float) best.rows[3], (float) (to[1] + 2.3), (float) best.rows[11], new float[]{(float) c[0], (float) c[1], (float) c[2]}, (float) (most * 0.22 * mood.colds()), "glow", 0.6f, null));
        }
        for (Lit l : all) {
            if (l == best) continue;
            boolean cold = roofed && l.lamp.kind().equals("glow");
            double[] at = at(l.rows, l.lamp.x(), l.lamp.y(), l.lamp.z());
            float[] to = null;
            if (l.lamp.to() != null) {
                double[] far = at(l.rows, l.lamp.x() + l.lamp.to()[0], l.lamp.y() + l.lamp.to()[1], l.lamp.z() + l.lamp.to()[2]);
                to = new float[]{(float) (far[0] - at[0]), (float) (far[1] - at[1]), (float) (far[2] - at[2])};
            }
            lamps.add(new RoomFile.Lamp((float) at[0], (float) at[1], (float) at[2], cold ? new float[]{(float) c[0], (float) c[1], (float) c[2]} : l.lamp.colour(),
                    (float) (l.lamp.watts() * (cold ? mood.colds() : mood.fires())), l.lamp.kind(), l.lamp.size(), to));
        }
        double[] g0 = room.light();
        if (g0 != null) json.put("area", map("from", List.of(g0[0], g0[1], g0[2]), "to", List.of(g0[3], g0[4], g0[5]), "step", g0[6]));
        if (!roofed) json.put("surfaces", ShooterLand.surfaces(kit));
        RoomFile f = RoomFile.made("room", json), plain = RoomFile.made("room", with(json, "surfaces", with(STAND_IN, STAND_INS.getOrDefault(room.site.style(), Map.of()))));
        f.lamps.addAll(lamps);
        plain.lamps.addAll(lamps);
        if (room.land() != null) ShooterLand.into(f, room.land());
        for (Layout.Copy a : stand) {
            double[] r = a.rows();
            RoomFile p = kit.get(a.piece()).file;
            for (RoomFile.Flame l : p.flames) {
                double[] at = at(r, l.x(), l.y(), l.z());
                f.flames.add(new RoomFile.Flame((float) at[0], (float) at[1], (float) at[2], (float) (l.height() * a.size()), l.fire()));
            }
            for (RoomFile.Card q : p.cards) f.cards.add(new RoomFile.Card(moved(r, q.from(), true), moved(r, q.side(), false), moved(r, q.up(), false), q.picture(), q.glow()));
        }
        for (Ground.Part p : room.parts) plain.shape(p.name(), STAND_IN.containsKey(p.name()) ? p.name() : STAND_IN.containsKey(p.kind().name()) ? p.kind().name() : "STONE", p.places(), p.ways(), p.triangles());
        scene = new Scene(Room.built(folder.resolve("rooms"), f, kit, copies, plain, textures, room.site.size() == Site.Size.FIVE ? 25.2f : room.site.size() == Site.Size.STADIUM ? 12.6f : 8.4f));
        List<Fixed> all2 = new ArrayList<>();
        if (roofed && !room.graves.isEmpty()) {
            Prop slab = scene.keep(Prop.load(folder.resolve("things"), SLAB, textures));
            for (double[] g : room.graves) stand(all2, slab, g[0], g[1], g[2], g[3]);
        }
        Prop leaf = scene.keep(Prop.load(folder.resolve("things"), LEAF, textures));
        for (Layout.Gate g : room.gates) stand(all2, leaf, g.x() - BEHIND * Math.sin(g.yaw()), g.y(), g.z() - BEHIND * Math.cos(g.yaw()), g.yaw());
        fixed = List.copyOf(all2);
    }

    /** How far behind a gate's foot the slab stands that closes it. */
    private static final double BEHIND = 0.50;

    /** What the plain shapes of a room are taken for when its soft light is worked out: by what they are part of, or by their kind. */
    private static final Map<String, Object> STAND_IN = map("STONE", map("texture", "stone", "tint", List.of(0.9, 0.98, 1.1)), "floor", map("texture", "flags", "tint", List.of(0.72, 0.78, 0.9)),
            "vault", map("texture", "blocks", "tint", List.of(0.75, 0.79, 0.87)), "WOOD", map("texture", "wood"), "METAL", map("texture", "iron"), "EARTH", map("texture", "soil"), "MUD", map("texture", "mud"),
            "pool", map("texture", "mud", "tint", List.of(0.25, 0.30, 0.32)));

    /** ... where it is cut out of the rock, and where its walls are plastered. */
    private static final Map<Site.Style, Map<String, Object>> STAND_INS = Map.of(
            Site.Style.CATACOMB, map("STONE", map("texture", "hewn", "tint", List.of(0.96, 0.98, 1.02)), "vault", map("texture", "hewn", "tint", List.of(0.96, 0.98, 1.02)),
                    "floor", map("texture", "trodden", "tint", List.of(0.98, 0.98, 0.98))),
            Site.Style.CHAPEL, map("STONE", map("texture", "plaster"), "vault", map("texture", "plaster"), "floor", map("texture", "tiles")),
            Site.Style.CISTERN, map("STONE", map("texture", "brick", "tint", List.of(0.80, 0.90, 0.92)), "vault", map("texture", "brick", "tint", List.of(0.80, 0.90, 0.92))));

    private void stand(List<Fixed> into, Prop p, double x, double y, double z, double yaw) {
        Thing t = new Thing(p).stand(x, y, z, null, yaw);
        scene.things.add(t);
        into.add(new Fixed(t, t.matrix.clone()));
    }

    private static Map<String, Object> with(Map<String, Object> m, String key, Object value) {
        Map<String, Object> all = new LinkedHashMap<>(m);
        all.put(key, value);
        return all;
    }

    private static Map<String, Object> with(Map<String, Object> m, Map<String, Object> more) {
        Map<String, Object> all = new LinkedHashMap<>(m);
        all.putAll(more);
        return all;
    }

    /** Where a point is that a copy's rows ({@link Layout.Copy#rows}) put there. */
    private static double[] at(double[] r, double x, double y, double z) {
        return new double[]{r[0] * x + r[1] * y + r[2] * z + r[3], r[4] * x + r[5] * y + r[6] * z + r[7], r[8] * x + r[9] * y + r[10] * z + r[11]};
    }

    private static float[] moved(double[] r, float[] p, boolean place) {
        double[] a = at(r, p[0], p[1], p[2]), o = place ? new double[3] : new double[]{r[3], r[7], r[11]};
        return new float[]{(float) (a[0] - o[0]), (float) (a[1] - o[1]), (float) (a[2] - o[2])};
    }

    /** A lamp of a gray room: where, how bright, and whether its light is cold. */
    private record Bulb(double x, double y, double z, double bright, boolean cold) {}

    /** In gray: there are no pictures of the kit. */
    private ShooterLook(Layout room) throws IOException {
        this.room = room;
        fixed = List.of();
        boolean roofed = room.site.size().roofed(), foul = room.site.foul();
        Map<String, Object> surfaces = map(
                "hills", map("colour", List.of(0.125, 0.135, 0.13), "rough", 0.95, "ruled", 0.34, "hit", "earth"),
                "floor", map("colour", List.of(0.20, 0.205, 0.215), "rough", 0.82, "ruled", 0.40),
                "mud", map("colour", List.of(0.050, 0.036, 0.026), "rough", 0.30, "ruled", 0.15, "hit", "earth"),
                "stone", map("colour", List.of(0.33, 0.335, 0.345), "rough", 0.78, "ruled", 0.45),
                "wood", map("colour", List.of(0.31, 0.205, 0.12), "rough", 0.65, "ruled", 0.35, "hit", "wood"),
                "rubble", map("colour", List.of(0.24, 0.24, 0.245), "rough", 0.9, "ruled", 0.12),
                "roof", map("colour", List.of(0.21, 0.215, 0.225), "rough", 0.9, "ruled", 0.25),
                "frame", map("colour", List.of(0.05, 0.05, 0.055), "rough", 0.5, "casts", false),
                "warm", bulb(WARM), "cool", bulb(COOL));
        List<Object> lamps = new ArrayList<>();
        List<Bulb> hang = new ArrayList<>();
        // (its lamps are with its pictures, and those are missing: so one hangs at each of its gates and here and there)
        for (Layout.Gate g : room.gates) hang.add(new Bulb(g.x() + 1.5 * Math.sin(g.yaw()), g.y() + 2.2, g.z() + 1.5 * Math.cos(g.yaw()), 1.2, false));
        for (double[] s : room.starts.subList(0, Math.min(1, room.starts.size()))) hang.add(new Bulb(s[0], s[1] + 3.2, s[2], 1.2, true));
        for (int i = 0; i < room.graves.size(); i += 3) hang.add(new Bulb(room.graves.get(i)[0], room.graves.get(i)[1] + 2.2, room.graves.get(i)[2], 0.8, i / 3 % 2 == 1));
        for (Bulb l : hang) {
            double[] c = l.cold() ? COOL : WARM;
            lamps.add(map("at", List.of(l.x(), l.y(), l.z()), "colour", List.of(c[0], c[1], c[2]), "watts", l.bright() * (roofed ? INSIDE : OUTSIDE), "kind", "steady", "size", 0.12));
        }
        Map<String, Object> json = map("surfaces", surfaces, "lamps", lamps, "exposure", 1.35, "saturation", 1.06, "faint", 0.03);
        if (roofed) {
            json.put("sky", map("colour", List.of(0.040, 0.043, 0.052)));
            json.put("fog", foul ? map("thick", FOUL * 0.8, "low", 0.06, "top", 2.2, "colour", List.of(0.036, 0.044, 0.048), "lit", 0.022, "drift", 0.7, "wide", 2.6, "reach", 34.0)
                    : map("thick", 0.0030, "low", 0.0040, "top", 1.5, "colour", List.of(0.020, 0.024, 0.030), "lit", 0.012, "drift", 0.5, "wide", 2.0, "reach", 40.0));
        } else {
            json.put("sky", map("colour", List.of(0.040, 0.062, 0.100), "toward", MOON, "size", 1.2, "strength", 1.2));
            json.put("moon", map("toward", MOON, "colour", MOONLIGHT, "power", foul ? 1.2 : 2.1, "wide", 0.016));
            json.put("fog", foul ? map("thick", FOUL * 0.75, "low", 0.07, "top", 3.0, "colour", List.of(0.058, 0.080, 0.104), "lit", 0.020, "drift", 0.7, "ceiling", 26.0, "wide", 4.5, "reach", 40.0)
                    : map("thick", 0.0011, "low", 0.0030, "top", 5.0, "colour", List.of(0.045, 0.078, 0.128), "lit", 0.012, "drift", 0.5, "ceiling", 60.0, "wide", 5.0, "reach", 90.0));
        }
        RoomFile f = RoomFile.made("room", json);
        // (first what there is to walk on, in the order the ground has it: a shot is told by it what it has met)
        int n = 0;
        for (Ground.Part p : room.parts) {
            if (p.name().equals(Layout.UNSEEN)) continue;
            f.shape(p.name(), surfaces.containsKey(p.name()) ? p.name() : like(p.kind()), p.places(), p.ways(), p.triangles());
            n += p.triangles().length / 3;
        }
        seen = n;
        if (!hang.isEmpty()) {
            Shaper s = new Shaper("lamps", map("surfaces", surfaces));
            for (Bulb l : hang) {
                double r = 0.07 + 0.045 * l.bright();
                s.of(l.cold() ? "cool" : "warm").box(l.x(), l.y(), l.z(), 1.5 * r, 1.8 * r, 1.5 * r, 0.4 * r);
                s.of("frame").box(l.x(), l.y() + 1.1 * r, l.z(), 2.1 * r, 0.35 * r, 2.1 * r, 0.1 * r).box(l.x(), l.y() - 1.05 * r, l.z(), 2.0 * r, 0.25 * r, 2.0 * r, 0.08 * r);
            }
            for (RoomFile.Shape a : s.file().shapes) f.shape(a.name, a.name, a.places, a.ways, a.triangles);
        }
        scene = new Scene(Room.made(f, room.site.size() == Site.Size.FIVE ? 25 : room.site.size() == Site.Size.HOUSE ? 6 : 12));
    }

    /** Which of the gray surfaces goes for what is of kind {@code k}. */
    private static String like(Ground.Kind k) {
        return switch (k) {
            case EARTH -> "hills";
            case MUD -> "mud";
            case WOOD -> "wood";
            default -> "stone";
        };
    }

    private static Map<String, Object> bulb(double[] c) {
        return map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(c[0], c[1], c[2], 9.0), "casts", false);
    }

    /** A map of these: a name and what belongs to it, one after the other. */
    static Map<String, Object> map(Object... all) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < all.length; i += 2) m.put((String) all[i], all[i + 1]);
        return m;
    }

    /** As it is when nobody is in it: whoever was here before - in the gatehouse one is again and again - took nothing along. */
    void empties() {
        scene.figures.clear();
        scene.things.clear();
        scene.lamps.clear();
        scene.streaks.clear();
        scene.puffs.clear();
        scene.stains.clear();
        scene.bubbles.clear();
        for (Fixed f : fixed) {
            System.arraycopy(f.lies, 0, f.thing.matrix, 0, 16);
            f.thing.shown = true;
            scene.things.add(f.thing);
        }
    }

    /** Put it on the card (the window's thread). */
    void upload() {
        scene.upload();
    }

    void close() {
        scene.close();
    }
}
