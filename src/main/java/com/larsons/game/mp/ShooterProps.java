package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.g3d.world.Shaper;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Monster;
import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What stands about in the looter-shooter's rooms and what is held in them: its guns, its monsters, the doors, the shrine, boxes of
 * ammo, the chest. What the workshop has finished is read from its files ({@code assets/shooter}); gray shapes put together here
 * stand in for the rest, and for a file that is missing. One set of them serves every room of a run ({@link ShooterLook} is a room
 * itself).
 */
final class ShooterProps {

    /**
     * A gun as it is held. In its own axes (x to the left, y up, z the way it shoots, from the middle of the right palm):
     * where the left palm goes, where its shots come out, how high the eye looks over it, and whether it is held out in both
     * hands rather than against the shoulder. {@code feeds}: where the left hand puts what it is loaded with; {@code port}:
     * where it throws out what is spent. What moves on it (null: nothing does): {@code slides}, its bolt or its pump, which
     * goes {@code back} so many metres; {@code hammer}, which turns about {@code hangs}; {@code magazine}, whose neck goes into
     * it at {@code feeds}. {@code round}: what it shoots, or null. {@code shines}: where its light is.
     */
    record Held(Gun.Kind kind, Prop prop, Prop slides, Prop hammer, Prop magazine, Prop round, boolean small, double[] left, double[] muzzle, double sight, double[] feeds, double[] port,
                double[] hangs, double back, double[] shines) {}

    final Map<Gun.Kind, Held> guns = new EnumMap<>(Gun.Kind.class);
    final Map<Monster.Kind, Prop> monsters = new EnumMap<>(Monster.Kind.class);
    /** The doors, by what there is more of behind them ({@link Door#more}). */
    final Prop[] doors = new Prop[3];
    /** What a finished room's own doors are full of once they are open, and what hangs in that light to say what there is more of ({@link Door#more}). */
    final Prop veil;
    final Prop[] signs = new Prop[3];
    /** The shrine, and what hangs in the air so high over it ({@link #middle}): a crystal, and the rings that turn round that. */
    final Prop shrine, crystal, rings;
    final double middle;
    /** A box of ammo: the case, its lid, what stands in it, and where its lid hangs. */
    final Prop box, boxLid, boxLoad;
    final double[] boxHangs;
    final Prop chest, stone;
    /** The zombies and the ghosts out of the workshop; null: they are not there, and gray ones stand in for them. */
    Risen.Kin risen;
    Wraith.Kin wraith;
    private Model.Data coming, drifting;
    private final List<Prop> all = new ArrayList<>();

    /** How high a door is, and how much of its frame stands to each side of its middle, metres. */
    static final double DOOR_HIGH = 3.62, DOOR_WIDE = 1.62;
    /** The colour of what there is more of behind a door, as light: guns, ammo, coins. */
    static final double[][] MORE = {{0.72, 0.24, 1.0}, {0.12, 0.62, 1.0}, {1.0, 0.45, 0.09}};
    /** The signs of these, as the workshop calls them. */
    private static final String[] SIGNS = {"guns", "ammo", "coins"};
    /** The shrine's own light. */
    static final double[] BLESSED = {0.20, 1.0, 0.62};

    /** All of them (any thread). {@code folder}: where the workshop's things are; {@code textures}: what they are made of. */
    ShooterProps(Path folder, Textures textures) throws IOException {
        Path things = folder.resolve("things");
        coming = made(folder, "risen");
        drifting = made(folder, "wraith");
        for (Held h : List.of(gun(folder, textures, Gun.Kind.PISTOL, "bolt", "glass", "case", true), gun(folder, textures, Gun.Kind.SHOTGUN, "pump", null, "shell", false))) guns.put(h.kind, h);
        for (Held h : guns.values()) for (Prop p : new Prop[]{h.prop, h.slides, h.hammer, h.magazine, h.round}) if (p != null) all.add(p);
        monsters.put(Monster.Kind.ZOMBIE, zombie());
        monsters.put(Monster.Kind.GHOST, ghost());
        monsters.put(Monster.Kind.DUMMY, strawMan());
        all.addAll(monsters.values());
        for (int i = 0; i < doors.length; i++) all.add(doors[i] = door(i));
        for (int i = 0; i < signs.length; i++) all.add(signs[i] = Prop.load(things, "sign_" + SIGNS[i], textures));
        all.add(veil = veil());
        all.add(shrine = Prop.load(things, "shrine", textures));
        all.add(crystal = Prop.load(things, "shrine_crystal", textures));
        all.add(rings = Prop.load(things, "shrine_rings", textures));
        middle = Json.num(shrine.says, "middle", 1.3);
        all.add(chest = chest());
        all.add(stone = stone());
        all.add(box = Prop.load(things, "box", textures));
        all.add(boxLid = Prop.load(things, "box_lid", textures));
        all.add(boxLoad = Prop.load(things, "box_load", textures));
        boxHangs = place(box.says, "hangs");
    }

    /** Put them on the card (the window's thread). */
    void upload() {
        for (Prop p : all) p.upload();
        if (coming != null) risen = new Risen.Kin(Model.upload(coming));
        if (drifting != null) wraith = new Wraith.Kin(Model.upload(drifting));
        coming = drifting = null;
    }

    private static Model.Data made(Path folder, String monster) throws IOException {
        Path file = folder.resolve("monsters").resolve(monster + ".glb");
        return Files.isRegularFile(file) ? Model.read(file) : null;
    }

    void close() {
        for (Prop p : all) p.close();
        if (risen != null) risen.model.close();
        if (wraith != null) wraith.model.close();
        risen = null;
        wraith = null;
    }

    /** A map of these: a name and what belongs to it, one after the other. */
    static Map<String, Object> map(Object... all) {
        return ShooterLook.map(all);
    }

    // ---- the guns

    /** A gun out of the workshop (3D-Modeling, {@code looter_shooter/guns.py}), in as many things as it has parts that move; where it is not there, a gray one. */
    private static Held gun(Path folder, Textures textures, Gun.Kind kind, String slides, String magazine, String round, boolean small) throws IOException {
        Path in = folder.resolve("things");
        String name = kind.label;
        if (!Files.isRegularFile(in.resolve(name + ".shapes"))) return small ? pistol() : shotgun();
        Prop body = Prop.load(in, name, textures);
        Map<String, Object> at = Json.asObject(body.says.get("held"));
        return new Held(kind, body, Prop.load(in, name + "_" + slides, textures), Prop.load(in, name + "_hammer", textures), magazine == null ? null : Prop.load(in, name + "_" + magazine, textures),
                Prop.load(in, round, textures), small, place(at, "left"), place(at, "muzzle"), place(at, "sight")[1], place(at, "feeds"), place(at, "port"), place(at, "hangs"), Json.num(at, "back", 0), place(at, "shines"));
    }

    private static double[] place(Map<String, Object> at, String what) {
        return Json.asArray(at.get(what)).stream().mapToDouble(v -> ((Number) v).doubleValue()).toArray();
    }

    // dark steel, and what says what they do in their own colour

    private static Map<String, Object> steel() {
        return map("surfaces", map(
                "body", map("colour", List.of(0.085, 0.09, 0.10), "rough", 0.42, "metal", 0.6),
                "barrel", map("colour", List.of(0.16, 0.165, 0.18), "rough", 0.30, "metal", 0.9),
                "grips", map("colour", List.of(0.035, 0.037, 0.04), "rough", 0.75),
                "paint", map("colour", List.of(0.78, 0.78, 0.78), "rough", 0.38, "metal", 0.15, "dyed", true),
                "inlay", map("colour", List.of(0.25, 0.25, 0.25), "rough", 0.6, "glow", List.of(1.0, 1.0, 1.0, 2.4), "dyed", true),
                "dot", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(1.0, 0.9, 0.7, 5.0))));
    }

    private static Held pistol() throws IOException {
        Shaper s = new Shaper("pistol", steel());
        // the slide and what it runs on
        s.of("barrel").box(0, 0.058, 0.058, 0.0265, 0.0290, 0.205, 0.0035);
        s.of("body").box(0, 0.0355, 0.050, 0.0240, 0.0170, 0.180, 0.0030).post(0, 0.060, 0.158, 0, 0.060, 0.1665, 0.0085, 0.0085, 0);
        s.of("paint").box(0.0128, 0.056, 0.070, 0.0022, 0.0165, 0.150, 0.0008).box(-0.0128, 0.056, 0.070, 0.0022, 0.0165, 0.150, 0.0008);
        s.of("inlay").box(0, 0.0728, 0.066, 0.0080, 0.0016, 0.150, 0.0005).box(0.0142, 0.0365, 0.066, 0.0014, 0.0036, 0.110, 0.0004).box(-0.0142, 0.0365, 0.066, 0.0014, 0.0036, 0.110, 0.0004)
                .box(0, 0.0545, -0.0452, 0.0100, 0.0070, 0.0014, 0.0004);
        // (where one pulls it back)
        for (int i = 0; i < 4; i++) s.of("body").box(0, 0.058, -0.030 + i * 0.0075, 0.0280, 0.0240, 0.0030, 0.0008);
        // the grip, the guard, the trigger
        s.from(0, 0.022, -0.006, 15, 0, 0).of("grips").box(0, -0.050, 0, 0.0290, 0.1020, 0.0460, 0.0090).of("body").box(0, -0.104, 0.001, 0.0310, 0.0100, 0.0500, 0.0030).plain();
        s.of("body").box(0, -0.0010, 0.052, 0.0090, 0.0050, 0.0560, 0.0015).box(0, 0.0130, 0.0785, 0.0090, 0.0300, 0.0050, 0.0015).box(0, 0.0130, 0.045, 0.0055, 0.0200, 0.0050, 0.0015);
        // its sights
        s.of("body").box(0.0075, 0.0765, -0.036, 0.0050, 0.0080, 0.0070, 0.0010).box(-0.0075, 0.0765, -0.036, 0.0050, 0.0080, 0.0070, 0.0010).box(0, 0.0755, 0.151, 0.0035, 0.0070, 0.0070, 0.0010);
        s.of("dot").ball(0, 0.0780, 0.1470, 0.0013, 0.0013, 0.0013).ball(0.0075, 0.0780, -0.0398, 0.0011, 0.0011, 0.0011).ball(-0.0075, 0.0780, -0.0398, 0.0011, 0.0011, 0.0011);
        return new Held(Gun.Kind.PISTOL, s.prop(), null, null, null, null, true, new double[]{0.020, -0.028, 0.012}, new double[]{0, 0.060, 0.170}, 0.0805, new double[]{0.0, -0.105, -0.030},
                new double[]{-0.014, 0.060, 0.060}, new double[3], 0, new double[]{0, 0.060, 0.060});
    }

    private static Held shotgun() throws IOException {
        Shaper s = new Shaper("shotgun", steel());
        s.of("body").box(0, 0.046, 0.085, 0.0460, 0.0700, 0.2650, 0.0090);
        // two tubes, one over the other: what it shoots out of, and what it is loaded into
        s.of("barrel").post(0, 0.064, 0.200, 0, 0.064, 0.690, 0.0150, 0.0142, 0).post(0, 0.064, 0.668, 0, 0.064, 0.704, 0.0185, 0.0185, 0).post(0, 0.030, 0.200, 0, 0.030, 0.600, 0.0125, 0.0125, 0.5);
        s.of("body").box(0, 0.047, 0.590, 0.0180, 0.0560, 0.0160, 0.0030);
        // the pump
        s.of("grips").post(0, 0.030, 0.335, 0, 0.030, 0.500, 0.0240, 0.0240, 0.25);
        for (int i = 0; i < 5; i++) s.of("body").post(0, 0.030, 0.352 + i * 0.030, 0, 0.030, 0.360 + i * 0.030, 0.0252, 0.0252, 0);
        // the stock
        s.from(0, 0.040, -0.040, -7, 0, 0).of("grips").box(0, -0.004, -0.150, 0.0360, 0.0560, 0.2500, 0.0120).box(0, -0.018, -0.282, 0.0400, 0.1180, 0.0240, 0.0090).plain();
        s.from(0, -0.020, -0.006, 20, 0, 0).of("grips").box(0, -0.020, 0, 0.0330, 0.1000, 0.0460, 0.0120).plain();
        s.of("body").box(0, -0.024, 0.060, 0.0100, 0.0060, 0.0800, 0.0020).box(0, 0.000, 0.098, 0.0100, 0.0440, 0.0060, 0.0020).box(0, -0.006, 0.050, 0.0060, 0.0240, 0.0060, 0.0015);
        // its colour: along its sides, and on the rib over the barrel, where its owner sees it
        s.of("paint").box(0.0228, 0.047, 0.090, 0.0030, 0.0400, 0.2100, 0.0010).box(-0.0228, 0.047, 0.090, 0.0030, 0.0400, 0.2100, 0.0010).box(0, 0.0815, 0.085, 0.0240, 0.0030, 0.2200, 0.0010);
        for (int i = 0; i < 3; i++) s.of("inlay").box(0.0246, 0.050, 0.025 + i * 0.060, 0.0014, 0.0130, 0.0420, 0.0005).box(-0.0246, 0.050, 0.025 + i * 0.060, 0.0014, 0.0130, 0.0420, 0.0005);
        s.of("body").box(0, 0.0810, 0.420, 0.0090, 0.0050, 0.4600, 0.0010);
        for (int i = 0; i < 6; i++) s.of("inlay").box(0, 0.0840, 0.235 + i * 0.066, 0.0060, 0.0014, 0.0480, 0.0004);
        s.of("body").box(0, 0.0870, 0.672, 0.0050, 0.0090, 0.0080, 0.0012);
        s.of("dot").ball(0, 0.0935, 0.6700, 0.0026, 0.0026, 0.0026);
        return new Held(Gun.Kind.SHOTGUN, s.prop(), null, null, null, null, false, new double[]{0, 0.006, 0.415}, new double[]{0, 0.064, 0.710}, 0.0975, new double[]{0.0, -0.005, 0.140},
                new double[]{-0.024, 0.050, 0.100}, new double[3], 0, new double[]{0, 0.050, 0.100});
    }

    // ---- the monsters

    /** Gray, with eyes that glow in this colour. */
    private static Map<String, Object> gray(double r, double g, double b) {
        return map("surfaces", map(
                "body", map("colour", List.of(0.34, 0.345, 0.36), "rough", 0.75),
                "limbs", map("colour", List.of(0.25, 0.255, 0.27), "rough", 0.8),
                "eyes", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(r, g, b, 14.0))));
    }

    private static Prop zombie() throws IOException {
        Shaper s = new Shaper("zombie", gray(1.0, 0.55, 0.12));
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

    private static Prop ghost() throws IOException {
        Shaper s = new Shaper("ghost", gray(0.20, 0.62, 1.0));
        s.of("body").post(0, 0.02, -0.10, 0, 0.62, 0, 0.045, 0.20, 1).post(0, 0.50, 0, 0, 1.13, 0, 0.19, 0.235, 0.9).ball(0, 1.08, 0, 0.30, 0.13, 0.17)
                .ball(0, 1.34, 0.03, 0.135, 0.165, 0.150);
        for (int side = -1; side <= 1; side += 2) {
            s.of("limbs").post(side * 0.28, 1.08, 0.02, side * 0.36, 0.86, 0.20, 0.05, 0.04, 0.9).post(side * 0.36, 0.86, 0.20, side * 0.26, 0.92, 0.42, 0.04, 0.03, 0.9)
                    .ball(side * 0.25, 0.93, 0.46, 0.03, 0.045, 0.06);
        }
        eyes(s, 0.050, 1.365, 0.168, 0.016);
        return s.prop();
    }

    /** A sack of straw on a post, arms out, a mark painted on its chest. */
    private static Prop strawMan() throws IOException {
        Shaper s = new Shaper("straw man", map("surfaces", map(
                "straw", map("colour", List.of(0.40, 0.29, 0.12), "rough", 0.95),
                "wood", map("colour", List.of(0.20, 0.12, 0.065), "rough", 0.8),
                "white", map("colour", List.of(0.62, 0.60, 0.55), "rough", 0.9),
                "red", map("colour", List.of(0.45, 0.05, 0.03), "rough", 0.9))));
        s.of("wood").post(0, -0.2, 0, 0, 1.45, 0, 0.040, 0.034, 0).box(0, 0.03, 0, 0.60, 0.06, 0.10, 0.010).box(0, 0.03, 0, 0.10, 0.06, 0.60, 0.010).post(-0.62, 1.34, 0, 0.62, 1.34, 0, 0.026, 0.026, 0);
        s.of("straw").post(0, 0.66, 0, 0, 1.40, 0, 0.195, 0.215, 0.7).ball(0, 1.585, 0, 0.140, 0.165, 0.140);
        for (int side = -1; side <= 1; side += 2) s.post(side * 0.20, 1.34, 0, side * 0.56, 1.34, 0, 0.070, 0.055, 0.6);
        s.of("wood").post(0, 0.700, 0, 0, 0.730, 0, 0.205, 0.205, 0).post(0, 1.425, 0, 0, 1.450, 0, 0.100, 0.100, 0);
        s.of("white").post(0, 1.10, 0.150, 0, 1.10, 0.2230, 0.120, 0.120, 0).of("red").post(0, 1.10, 0.150, 0, 1.10, 0.2260, 0.080, 0.080, 0).of("white").post(0, 1.10, 0.150, 0, 1.10, 0.2290, 0.038, 0.038, 0);
        return s.prop();
    }

    private static void eyes(Shaper s, double apart, double y, double z, double size) {
        s.of("eyes").ball(apart, y, z, size, size, size * 0.7).ball(-apart, y, z, size, size, size * 0.7);
    }

    // ---- what a room grows once it is won, and what stands in the gatehouse

    /** Stone for what is built, not laid out by the metre. */
    private static Map<String, Object> hewn() {
        return map("colour", List.of(0.27, 0.275, 0.285), "rough", 0.8);
    }

    /** A gate of stone to stand before a wall, its front toward +z: what it is filled with glows in the colour of what is behind it. */
    private static Prop door(int more) throws IOException {
        double[] c = MORE[more];
        Shaper s = new Shaper("door " + more, map("surfaces", map(
                "stone", hewn(),
                "steps", map("colour", List.of(0.20, 0.205, 0.215), "rough", 0.85),
                "veil", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(c[0], c[1], c[2], 0.30)),
                "light", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(c[0], c[1], c[2], 5.0)))));
        double w = DOOR_WIDE;
        // (nobody is stopped by its frame, so it stands out from the wall no farther than an eye can come to that)
        for (int side = -1; side <= 1; side += 2) {
            s.of("stone").box(side * (w - 0.25), 1.35, 0.08, 0.50, 2.90, 0.36, 0.045).box(side * (w - 0.25), 0.16, 0.08, 0.60, 0.42, 0.41, 0.040).box(side * (w - 0.25), 2.70, 0.08, 0.60, 0.20, 0.41, 0.035);
            s.of("light").box(side * (w - 0.25), 1.42, 0.262, 0.045, 1.70, 0.012, 0.004);
        }
        s.of("stone").box(0, 3.02, 0.17, 2 * w + 0.06, 0.46, 0.56, 0.045).box(0, 3.34, 0.17, 2 * w - 0.75, 0.24, 0.50, 0.045);
        s.of("steps").box(0, 0.02, 0.45, 2 * w - 0.40, 0.06, 0.80, 0.015);
        s.of("veil").box(0, 1.40, 0.04, 2 * w - 0.94, 2.80, 0.02, 0);
        // what there is more of: a sign of light over it
        says(s.of("light"), more, 3.02, 0.455);
        return s.prop();
    }

    /** What there is more of, as a sign about (0, {@code y}, {@code z}): a gun, cartridges, coins. */
    private static void says(Shaper s, int more, double y, double z) {
        switch (more) {
            case Door.GUNS -> s.box(0.02, y + 0.035, z, 0.40, 0.085, 0.020, 0.008).from(0.155, y - 0.065, z, 0, 0, -16).box(0, 0, 0, 0.080, 0.170, 0.020, 0.008).plain();
            case Door.AMMO -> {
                for (int i = -1; i <= 1; i++) s.box(i * 0.145, y - 0.035, z, 0.085, 0.190, 0.020, 0.006).ball(i * 0.145, y + 0.065, z, 0.042, 0.080, 0.010);
            }
            default -> {
                for (int i = -1; i <= 1; i++) s.post(i * 0.165, y + (i == 0 ? 0.045 : -0.025), z - 0.007, i * 0.165, y + (i == 0 ? 0.045 : -0.025), z + 0.011, 0.085, 0.085, 0);
            }
        }
    }

    /** The arch of a finished room's door ({@code doorway} in 3D-Modeling's {@code looter_shooter/graves.py}): so wide, upright so high, and then two bows that meet. */
    private static final double ARCH_WIDE = 2.40, ARCH_SPRING = 2.10, ARCH_RISE = 2.28;

    /** The light such a door is full of: a sheet in its arch, through which one looks down a passage that only the graphics card knows of. */
    private static Prop veil() throws IOException {
        double half = ARCH_WIDE / 2, bow = (half * half + ARCH_RISE * ARCH_RISE) / ARCH_WIDE;
        int across = 12, up = 24;
        float[] at = new float[(across + 1) * (up + 1) * 3], way = new float[at.length], marks = new float[at.length / 3 * 4];
        int[] of = new int[across * up * 6];
        for (int j = 0, v = 0; j <= up; j++) {
            double y = (ARCH_SPRING + ARCH_RISE) * j / up, over = y - ARCH_SPRING, wide = over <= 0 ? half : Math.max(0, half - bow + Math.sqrt(Math.max(0, bow * bow - over * over)));
            for (int i = 0; i <= across; i++, v++) {
                double x = (i * 2.0 / across - 1) * wide;
                at[v * 3] = (float) x;
                at[v * 3 + 1] = (float) y;
                way[v * 3 + 2] = 1;
            }
        }
        for (int j = 0, t = 0; j < up; j++) {
            for (int i = 0; i < across; i++) {
                int v = j * (across + 1) + i;
                for (int k : new int[]{v, v + 1, v + across + 2, v, v + across + 2, v + across + 1}) of[t++] = k;
            }
        }
        RoomFile f = RoomFile.made("veil", map("casts", false, "surfaces", map("veil", map("colour", List.of(1.0, 1.0, 1.0), "veil", true, "strength", 0.20, "casts", false))));
        return Prop.made(f.shape("veil", "veil", at, way, marks, of));
    }

    private static Prop chest() throws IOException {
        Shaper s = new Shaper("chest", map("surfaces", map(
                "wood", map("colour", List.of(0.22, 0.125, 0.06), "rough", 0.65, "hit", "wood"),
                "iron", map("colour", List.of(0.13, 0.135, 0.15), "rough", 0.38, "metal", 0.8, "hit", "metal"),
                "light", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(1.0, 0.62, 0.20, 5.0)))));
        s.of("wood").box(0, 0.30, 0, 1.24, 0.56, 0.72, 0.020).post(-0.62, 0.615, 0, 0.62, 0.615, 0, 0.350, 0.350, 0);
        s.of("light").box(0, 0.592, 0.004, 1.250, 0.022, 0.730, 0.004);
        for (int i = -1; i <= 1; i++) s.of("iron").box(i * 0.44, 0.30, 0, 0.075, 0.575, 0.745, 0.010).post(i * 0.44 - 0.037, 0.615, 0, i * 0.44 + 0.037, 0.615, 0, 0.362, 0.362, 0);
        s.of("iron").box(0, 0.585, 0.375, 0.150, 0.185, 0.030, 0.012).of("light").box(0, 0.565, 0.392, 0.022, 0.050, 0.004, 0.001);
        return s.prop();
    }

    private static Prop stone() throws IOException {
        Shaper s = new Shaper("stone", map("surfaces", map("stone", map("colour", List.of(0.30, 0.285, 0.265), "rough", 0.9))));
        s.of("stone").ball(0, 0, 0, 0.125, 0.105, 0.140).ball(0.045, 0.030, -0.030, 0.085, 0.085, 0.100).ball(-0.040, -0.025, 0.045, 0.090, 0.075, 0.085);
        return s.prop();
    }
}
