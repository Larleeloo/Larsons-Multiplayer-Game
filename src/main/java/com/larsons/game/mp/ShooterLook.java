package com.larsons.game.mp;

import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.Room;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Shaper;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.PlainRoom;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the looter-shooter's plain room looks like ({@link PlainRoom}): its shapes in gray, ruled into metres so that one
 * sees how far, how high and how steep things are, under a bright moon; and gray stand-ins for its guns and monsters. All of
 * it is put together here, so there are no files to it.
 */
final class ShooterLook {

    /**
     * A gun as it is held. In its own axes (x to the left, y up, z the way it shoots, from the middle of the right palm):
     * where the left palm goes, where its shots come out, where its butt ends, and how high the eye looks over it.
     */
    record Held(Prop prop, double[] left, double[] muzzle, double butt, double sight) {}

    final Scene scene;
    final Map<Hands.Gun, Held> guns = new EnumMap<>(Hands.Gun.class);
    final Map<Monster.Kind, Prop> monsters = new EnumMap<>(Monster.Kind.class);

    /** The way to the moon, and its light's colour. */
    private static final List<Double> MOON = List.of(0.50, 0.66, -0.56), MOONLIGHT = List.of(0.56, 0.72, 1.0);

    /** Lamps hang in the air over the course: where, how strong, and warm (1) or cool (0). */
    private static final double[][] LAMPS = {
            {-3.4, 4.6, 13.0, 150, 1}, {3.4, 5.4, 30.0, 150, 0}, {-3.4, 5.4, 44.0, 150, 1},
            {11.4, 3.6, -8.0, 110, 0}, {11.4, 4.8, 8.0, 130, 1},
            {-22.0, 4.6, -7.0, 150, 1}, {-22.0, 4.6, 8.0, 150, 0},
            {5.6, 5.8, -20.0, 160, 1}, {-3.2, 3.9, -36.5, 90, 0}, {19.0, 4.4, -29.0, 150, 1}, {-20.0, 4.0, -30.0, 120, 0},
            {21.0, 2.55, 26.5, 45, 1}, {21.0, 5.85, 26.5, 45, 1}, {-18.0, 6.5, 24.5, 150, 1}};
    private static final List<Double> WARM = List.of(1.0, 0.60, 0.28), COOL = List.of(0.42, 0.72, 1.0);

    /** {@code room} and everything in it (any thread: it takes a second or two). */
    ShooterLook(PlainRoom room) throws IOException {
        Map<String, Object> surfaces = map(
                "hills", map("colour", List.of(0.125, 0.135, 0.13), "rough", 0.95, "ruled", 0.34, "hit", "earth"),
                "mud", map("colour", List.of(0.050, 0.036, 0.026), "rough", 0.30, "ruled", 0.15, "hit", "earth"),
                "pool", map("colour", List.of(0.050, 0.036, 0.026), "rough", 0.26, "ruled", 0.15, "hit", "earth"),
                "stone", map("colour", List.of(0.33, 0.335, 0.345), "rough", 0.78, "ruled", 0.45),
                "wood", map("colour", List.of(0.31, 0.205, 0.12), "rough", 0.65, "ruled", 0.35, "hit", "wood"),
                "rubble", map("colour", List.of(0.24, 0.24, 0.245), "rough", 0.9, "ruled", 0.12));
        List<Object> lamps = new ArrayList<>();
        for (double[] l : LAMPS) {
            lamps.add(map("at", List.of(l[0], l[1], l[2]), "colour", l[4] > 0 ? WARM : COOL, "watts", l[3], "kind", "steady", "size", 0.12));
        }
        RoomFile f = RoomFile.made("plain", map(
                "surfaces", surfaces, "lamps", lamps,
                "exposure", 1.35, "saturation", 1.06, "faint", 0.03,
                "fog", map("thick", 0.0011, "low", 0.0030, "top", 5.0, "colour", List.of(0.045, 0.078, 0.128), "lit", 0.012, "drift", 0.5, "ceiling", 60.0,
                        "wide", 5.0, "reach", 90.0),
                "sky", map("colour", List.of(0.040, 0.062, 0.100), "toward", MOON, "size", 1.2, "strength", 1.2),
                "moon", map("toward", MOON, "colour", MOONLIGHT, "power", 2.1, "wide", 0.016)));
        for (Ground.Part p : room.parts) f.shape(p.name(), p.name(), p.places(), p.ways(), p.triangles());
        scene = new Scene(Room.made(f, room.size > 200 ? 25 : 12));
        Prop warm = scene.keep(bulb("warm lamp", WARM)), cool = scene.keep(bulb("cool lamp", COOL));
        for (double[] l : LAMPS) scene.things.add(new Thing(l[4] > 0 ? warm : cool).stand(l[0], l[1], l[2], null, 0));
        for (Hands.Gun g : Hands.Gun.values()) {
            Held h = g == Hands.Gun.SCOPED ? heavy() : light();
            scene.keep(h.prop);
            guns.put(g, h);
        }
        for (Monster.Kind k : Monster.Kind.values()) {
            Prop p = switch (k) {
                case WALKER -> walker();
                case FLOATER -> floater();
                case RUNNER -> runner();
            };
            monsters.put(k, scene.keep(p));
        }
    }

    /** A lamp as one sees it: a small bright ball in a frame. */
    private static Prop bulb(String name, List<Double> colour) throws IOException {
        Shaper s = new Shaper(name, map("casts", false, "surfaces", map(
                "frame", map("colour", List.of(0.05, 0.05, 0.055), "rough", 0.5),
                "bulb", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(colour.get(0), colour.get(1), colour.get(2), 9.0)))));
        s.of("bulb").ball(0, 0, 0, 0.12, 0.12, 0.12);
        s.of("frame").post(0, 0.11, 0, 0, 0.20, 0, 0.17, 0.06, 0.5);
        return s.prop();
    }

    // ---- the guns

    private static Map<String, Object> steel() {
        return map("surfaces", map(
                "body", map("colour", List.of(0.085, 0.09, 0.10), "rough", 0.42, "metal", 0.6),
                "barrel", map("colour", List.of(0.16, 0.165, 0.18), "rough", 0.30, "metal", 0.9),
                "grips", map("colour", List.of(0.035, 0.037, 0.04), "rough", 0.75),
                "band", map("colour", List.of(0.55, 0.30, 0.07), "rough", 0.5),
                "lens", map("colour", List.of(0.01, 0.015, 0.03), "rough", 0.08, "glow", List.of(0.05, 0.12, 0.3, 0.025)),
                "dot", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(1.0, 0.35, 0.05, 6.0))));
    }

    private static Held light() throws IOException {
        Shaper s = new Shaper("light gun", steel());
        s.of("body").box(0, 0.048, 0.055, 0.044, 0.066, 0.30, 0.008);
        s.of("barrel").post(0, 0.054, 0.19, 0, 0.054, 0.415, 0.0105, 0.0105, 0).post(0, 0.054, 0.385, 0, 0.054, 0.43, 0.0155, 0.0155, 0);
        s.of("grips").box(0, 0.046, 0.275, 0.044, 0.052, 0.16, 0.010);
        s.of("body").box(0, 0.086, 0.12, 0.020, 0.010, 0.40, 0.002);
        // (the butt, folded out)
        s.box(0, 0.050, -0.165, 0.026, 0.030, 0.16, 0.006).of("grips").box(0, 0.022, -0.252, 0.034, 0.110, 0.022, 0.008);
        s.from(0, -0.022, -0.004, 16, 0, 0).of("grips").box(0, -0.018, 0, 0.032, 0.100, 0.044, 0.010).plain();
        s.from(0, -0.050, 0.118, -8, 0, 0).of("body").box(0, -0.030, 0, 0.026, 0.150, 0.046, 0.005).of("band").box(0, -0.098, 0, 0.028, 0.012, 0.048, 0.003).plain();
        s.of("body").box(0, -0.022, 0.058, 0.010, 0.006, 0.075, 0.002).box(0, 0.000, 0.094, 0.010, 0.040, 0.006, 0.002);
        // a small sight: a frame, and a dot in it
        s.of("body").box(0, 0.095, 0.05, 0.026, 0.010, 0.040, 0.002).box(0.0145, 0.117, 0.055, 0.003, 0.040, 0.012, 0.001).box(-0.0145, 0.117, 0.055, 0.003, 0.040, 0.012, 0.001)
                .box(0, 0.137, 0.055, 0.032, 0.003, 0.012, 0.001);
        s.of("dot").ball(0, 0.118, 0.055, 0.0009, 0.0009, 0.0009);
        s.of("band").box(0.0225, 0.050, 0.0, 0.002, 0.014, 0.09, 0.0008).box(-0.0225, 0.050, 0.0, 0.002, 0.014, 0.09, 0.0008);
        return new Held(s.prop(), new double[]{0, 0.012, 0.27}, new double[]{0, 0.054, 0.44}, -0.263, 0.118);
    }

    private static Held heavy() throws IOException {
        Shaper s = new Shaper("heavy gun", steel());
        s.of("body").box(0, 0.050, 0.095, 0.050, 0.074, 0.36, 0.010);
        s.of("barrel").post(0, 0.058, 0.26, 0, 0.058, 0.86, 0.0145, 0.0125, 0).post(0, 0.058, 0.84, 0, 0.058, 0.93, 0.021, 0.021, 0);
        s.of("grips").box(0, 0.045, 0.40, 0.052, 0.058, 0.27, 0.012);
        s.of("body").box(0, 0.050, -0.19, 0.038, 0.052, 0.24, 0.010).of("grips").box(0, 0.030, -0.322, 0.042, 0.140, 0.026, 0.010).box(0, 0.086, -0.19, 0.034, 0.026, 0.15, 0.010);
        s.from(0, -0.022, -0.004, 18, 0, 0).of("grips").box(0, -0.018, 0, 0.036, 0.105, 0.048, 0.012).plain();
        s.of("body").box(0, -0.018, 0.150, 0.034, 0.075, 0.090, 0.008).of("band").box(0, -0.052, 0.150, 0.036, 0.010, 0.092, 0.003);
        s.of("body").box(0, -0.024, 0.062, 0.010, 0.006, 0.080, 0.002).box(0, 0.000, 0.100, 0.010, 0.044, 0.006, 0.002);
        // the scope on its two rings
        s.of("body").box(0, 0.098, 0.03, 0.020, 0.040, 0.022, 0.003).box(0, 0.098, 0.17, 0.020, 0.040, 0.022, 0.003);
        s.of("grips").post(0, 0.140, -0.06, 0, 0.140, 0.24, 0.0165, 0.0165, 0).post(0, 0.140, 0.21, 0, 0.140, 0.32, 0.0170, 0.0285, 0).post(0, 0.140, -0.12, 0, 0.140, -0.05, 0.0225, 0.0170, 0)
                .post(0, 0.140, 0.09, 0, 0.172, 0.09, 0.010, 0.010, 0);
        s.of("lens").post(0, 0.140, 0.316, 0, 0.140, 0.3215, 0.0265, 0.0265, 0).post(0, 0.140, -0.1215, 0, 0.140, -0.117, 0.0205, 0.0205, 0);
        s.of("band").box(0.0257, 0.055, 0.03, 0.002, 0.016, 0.12, 0.0008).box(-0.0257, 0.055, 0.03, 0.002, 0.016, 0.12, 0.0008);
        return new Held(s.prop(), new double[]{0, 0.006, 0.36}, new double[]{0, 0.058, 0.94}, -0.335, 0.140);
    }

    // ---- the monsters

    /** Gray, with eyes that glow in this colour. */
    private static Map<String, Object> gray(double r, double g, double b) {
        return map("surfaces", map(
                "body", map("colour", List.of(0.34, 0.345, 0.36), "rough", 0.75),
                "limbs", map("colour", List.of(0.25, 0.255, 0.27), "rough", 0.8),
                "eyes", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(r, g, b, 14.0))));
    }

    private static Prop walker() throws IOException {
        Shaper s = new Shaper("walker", gray(1.0, 0.55, 0.12));
        for (int side = -1; side <= 1; side += 2) {
            s.of("limbs").post(side * 0.105, 0.03, -0.01 + side * 0.09, side * 0.10, 0.47, 0.02 + side * 0.05, 0.055, 0.065, 0.9)
                    .post(side * 0.10, 0.44, 0.02 + side * 0.05, side * 0.09, 0.90, 0, 0.065, 0.088, 0.9)
                    .box(side * 0.105, 0.045, 0.05 + side * 0.09, 0.10, 0.09, 0.25, 0.035)
                    .post(side * 0.235, 1.40, 0, side * 0.225, 1.25, 0.27, 0.052, 0.045, 0.9)
                    .post(side * 0.225, 1.25, 0.27, side * 0.17, 1.30 + side * 0.05, 0.54, 0.045, 0.035, 0.9)
                    .ball(side * 0.165, 1.30 + side * 0.05, 0.60, 0.035, 0.05, 0.075);
        }
        s.of("body").ball(0, 1.18, 0, 0.205, 0.33, 0.135).ball(0, 0.94, 0, 0.155, 0.13, 0.12).ball(0, 1.385, -0.02, 0.265, 0.095, 0.10)
                .post(0, 1.42, 0, 0, 1.56, 0.03, 0.055, 0.05, 0).ball(0, 1.655, 0.045, 0.095, 0.130, 0.110);
        eyes(s, 0.036, 1.672, 0.147, 0.0125);
        return s.prop();
    }

    private static Prop floater() throws IOException {
        Shaper s = new Shaper("floater", gray(0.20, 0.62, 1.0));
        s.of("body").post(0, 0.02, -0.10, 0, 0.62, 0, 0.045, 0.20, 1).post(0, 0.50, 0, 0, 1.13, 0, 0.19, 0.235, 0.9).ball(0, 1.08, 0, 0.30, 0.13, 0.17)
                .ball(0, 1.34, 0.03, 0.135, 0.165, 0.150);
        for (int side = -1; side <= 1; side += 2) {
            s.of("limbs").post(side * 0.28, 1.08, 0.02, side * 0.36, 0.86, 0.20, 0.05, 0.04, 0.9).post(side * 0.36, 0.86, 0.20, side * 0.26, 0.92, 0.42, 0.04, 0.03, 0.9)
                    .ball(side * 0.25, 0.93, 0.46, 0.03, 0.045, 0.06);
        }
        eyes(s, 0.050, 1.365, 0.168, 0.016);
        return s.prop();
    }

    private static Prop runner() throws IOException {
        Shaper s = new Shaper("runner", gray(1.0, 0.22, 0.10));
        s.of("body").post(0, 0.58, -0.36, 0, 0.66, 0.26, 0.125, 0.185, 1).ball(0, 0.80, 0.42, 0.105, 0.105, 0.17).ball(0, 0.76, 0.56, 0.06, 0.055, 0.10)
                .post(0, 0.60, -0.42, 0, 0.72, -0.72, 0.035, 0.012, 1);
        for (int side = -1; side <= 1; side += 2) {
            s.of("limbs").post(side * 0.145, 0.60, 0.22, side * 0.17, 0.30, 0.16, 0.065, 0.045, 0.9).post(side * 0.17, 0.30, 0.16, side * 0.165, 0.03, 0.27, 0.042, 0.032, 0.9)
                    .post(side * 0.115, 0.56, -0.32, side * 0.15, 0.32, -0.40, 0.075, 0.05, 0.9).post(side * 0.15, 0.32, -0.40, side * 0.15, 0.03, -0.27, 0.045, 0.034, 0.9)
                    .ball(side * 0.165, 0.035, 0.30, 0.045, 0.035, 0.075).ball(side * 0.15, 0.035, -0.24, 0.045, 0.035, 0.075);
        }
        eyes(s, 0.045, 0.845, 0.545, 0.0135);
        return s.prop();
    }

    private static void eyes(Shaper s, double apart, double y, double z, double size) {
        s.of("eyes").ball(apart, y, z, size, size, size * 0.7).ball(-apart, y, z, size, size, size * 0.7);
    }

    /** A map of these: a name and what belongs to it, one after the other. */
    static Map<String, Object> map(Object... all) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < all.length; i += 2) m.put((String) all[i], all[i + 1]);
        return m;
    }

    /** Put it on the card (the window's thread). */
    void upload() {
        scene.upload();
    }

    void close() {
        scene.close();
    }
}
