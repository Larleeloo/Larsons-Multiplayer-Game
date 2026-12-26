package com.larsons.game.mp;

import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Outline;
import com.larsons.game.g3d.world.Pieces;
import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.g3d.world.Shaper;
import com.larsons.game.g3d.world.Textures;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Stash;
import com.larsons.game.util.Json;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * What stands about in the looter-shooter's rooms and what is held in them: its guns, its monsters, the doors, the shrine, boxes of
 * ammo, the chest. What the workshop has finished is read from its files ({@code assets/shooter}); gray shapes put together here
 * stand in for the rest, and for a file that is missing. One set of them serves every room of a run ({@link ShooterLook} is a room
 * itself).
 */
final class ShooterProps {

    /**
     * A gun as it is held: its {@link Parts} put together, those that never move as one {@code prop}. In its own axes (x to the left, y
     * up, z the way it shoots, from the middle of the right palm): {@code left}, where the left palm goes; {@code muzzle}, where its shots
     * come out; {@code sight}, what the eye looks along; {@code feeds}, where the left hand puts what it is loaded with; {@code port}, where it throws
     * out what is spent. What moves on it (null: nothing does): {@code slides}, its bolt or its pump, which goes {@code back} so many metres
     * by its {@code handle}, and turns about {@code axis} first, where it does; {@code hammer}, which turns about {@code hangs}; {@code magazine},
     * whose neck goes into it at {@code feeds}. {@code round}: what it throws out, or is loaded with round by round; {@code belt}: the way its
     * cartridges come up into it, four places each, the last number how far they are turned over; {@code rack}: where a second rocket waits.
     * {@code shines}: where its light is.
     */
    record Held(Gun gun, Handling how, Prop prop, Prop slides, Prop hammer, Prop magazine, Prop round, double[] left, double[] muzzle, double[] sight, double[] feeds, double[] port, double[] hangs,
                double back, double[] handle, double[] axis, double[][] belt, double[] rack, double[] shines) {
        Gun.Kind kind() {
            return gun.kind;
        }
    }

    /** What the guns of each type are put together from; and those that have been. */
    private final Map<Gun.Kind, Pieces> pieces = new EnumMap<>(Gun.Kind.class);
    private final Map<Gun, Held> guns = new HashMap<>();
    final Map<Monster.Kind, Prop> monsters = new EnumMap<>(Monster.Kind.class);
    /** The powerups and the grenades, each round its own middle. */
    final Map<Item, Prop> items = new EnumMap<>(Item.class);
    private final Pieces allItems, allLamps;
    /** The shop's cabinet; what lights each of its niches, and where the middle of each is; and how wide a gun in there can be. */
    final Prop shop;
    final Prop[] shopLamps = new Prop[Stash.OFFERS];
    final double[][] niches = new double[Stash.OFFERS][];
    final double nicheWide;
    /** The doors, by what there is more of behind them ({@link Door#more}). */
    final Prop[] doors = new Prop[4];
    /** What a finished room's own doors are full of once they are open, and what hangs in that light to say what there is more of ({@link Door#more}). */
    final Prop veil;
    final Prop[] signs = new Prop[4];
    /** The shrine, and what hangs in the air so high over it ({@link #middle}): a crystal, and the rings that turn round that. */
    final Prop shrine, crystal, rings;
    final double middle;
    /** A box of ammo: the case, its lid, what stands in it, and where its lid hangs. */
    final Prop box, boxLid, boxLoad;
    final double[] boxHangs;
    final Prop chest, stone;
    /** Lumps of ice, each reaching about as far as {@link #LUMP} from its middle: what is left of one who was frozen through and struck down. */
    final Prop[] ice = new Prop[3];
    static final double LUMP = 0.1;
    /** One of the coins the dead had on them. */
    final Prop coin;
    /** The monsters out of the workshop; for one that is not there a gray one stands in ({@link #monsters}). */
    final Map<Monster.Kind, Creature.Kin> kin = new EnumMap<>(Monster.Kind.class);
    private final Map<Monster.Kind, CompletableFuture<Model.Data>> coming = new EnumMap<>(Monster.Kind.class);
    private final List<Prop> all = new ArrayList<>();

    /** How high a door is, and how much of its frame stands to each side of its middle, metres. */
    static final double DOOR_HIGH = 3.62, DOOR_WIDE = 1.62;
    /** The colour of what there is more of behind a door, as light: guns, ammo, coins, items. */
    static final double[][] MORE = {{0.72, 0.24, 1.0}, {0.12, 0.62, 1.0}, {1.0, 0.45, 0.09}, {0.34, 1.0, 0.10}};
    /** The signs of these, as the workshop calls them. */
    private static final String[] SIGNS = {"guns", "ammo", "coins", "items"};
    /** The shrine's own light. */
    static final double[] BLESSED = {0.20, 1.0, 0.62};

    /** All of them (any thread). {@code folder}: where the workshop's things are; {@code textures}: what they are made of. */
    ShooterProps(Path folder, Textures textures) throws IOException {
        Path things = folder.resolve("things");
        // (the monsters take the longest: they come when they are ready)
        for (Monster.Kind k : Monster.Kind.values()) {
            Path file = folder.resolve("monsters").resolve(file(k) + ".glb");
            if (kin(k) == null || !Files.isRegularFile(file)) continue;
            coming.put(k, CompletableFuture.supplyAsync(() -> {
                try {
                    return textures.model(file);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }));
        }
        for (Gun.Kind k : Gun.Kind.values()) pieces.put(k, Pieces.load(things, k.label.replace(' ', '_').toLowerCase(Locale.ROOT), textures, ShooterProps::beside));
        for (Monster.Kind k : Monster.Kind.values()) {
            monsters.put(k, k == Monster.Kind.DUMMY ? Prop.load(things, "straw_man", textures) : k.shape() ? rods(k) : k.floats > 0 ? floating(k) : standing(k));
        }
        all.addAll(monsters.values());
        for (int i = 0; i < doors.length; i++) all.add(doors[i] = door(i));
        for (int i = 0; i < signs.length; i++) all.add(signs[i] = Prop.load(things, "sign_" + SIGNS[i], textures));
        all.add(veil = veil());
        all.add(shrine = Prop.load(things, "shrine", textures));
        all.add(crystal = Prop.load(things, "shrine_crystal", textures));
        all.add(rings = Prop.load(things, "shrine_rings", textures));
        middle = Json.num(shrine.says, "middle", 1.3);
        allItems = Pieces.load(things, "items", textures, (a, b) -> false);
        for (Item i : Item.values()) items.put(i, allItems.prop(i.label, i.name().toLowerCase(Locale.ROOT)));
        all.add(shop = Prop.load(things, "shop", textures));
        allLamps = Pieces.load(things, "shop_lamps", textures, (a, b) -> false);
        List<Object> middles = Json.asArray(shop.says.get("niches"));
        for (int i = 0; i < Stash.OFFERS; i++) {
            shopLamps[i] = allLamps.prop("lamp " + i, "lamp " + i);
            niches[i] = numbers(middles.get(i));
        }
        nicheWide = Json.num(shop.says, "wide", 0.8);
        all.add(chest = Prop.load(things, "chest", textures));
        all.add(stone = stone());
        for (int i = 0; i < ice.length; i++) all.add(ice[i] = ice(i));
        all.add(coin = coin());
        all.add(box = Prop.load(things, "box", textures));
        all.add(boxLid = Prop.load(things, "box_lid", textures));
        all.add(boxLoad = Prop.load(things, "box_load", textures));
        boxHangs = place(box.says, "hangs");
    }

    /** Put them on the card (the window's thread). */
    void upload() {
        for (Prop p : all) p.upload();
        for (Pieces p : pieces.values()) p.upload();
        allItems.upload();
        allLamps.upload();
    }

    /** One more of the monsters is put on the card, if one has been read since (the window's thread). True: all of them are there. */
    boolean monsters() {
        for (var e : coming.entrySet()) {
            if (!e.getValue().isDone()) continue;
            Monster.Kind k = e.getKey();
            kin.put(k, kin(k).apply(Model.upload(coming.remove(k).join())));
            break;
        }
        return coming.isEmpty();
    }

    /** The file of a kind, in the workshop's {@code monsters}. */
    static String file(Monster.Kind k) {
        return k == Monster.Kind.ZOMBIE ? "risen" : k.name().toLowerCase(Locale.ROOT);
    }

    /** What moves those of a kind once their model is there; null: nothing does yet. */
    static Function<Model, Creature.Kin> kin(Monster.Kind k) {
        return switch (k) {
            case ZOMBIE -> Risen.Kin::new;
            case GHOST -> Ghost.Kin::new;
            case CRAWLER -> Crawler.Kin::new;
            case BLOATED -> Bloated.Kin::new;
            case GRAVEDIGGER -> Gravedigger.Kin::new;
            case MUMMY -> Mummy.Kin::new;
            case HOUND -> Hound.Kin::new;
            case SKELETON -> Rifleman.Kin::new;
            case GUARD -> Guard.Kin::new;
            case SPECTRE -> Spectre.Kin::new;
            case WRAITH -> Wraith.Kin::new;
            case BANSHEE -> Banshee.Kin::new;
            case REAPER -> Reaper.Kin::new;
            case BEAST -> Beast.Kin::new;
            case SEXTON -> Sexton.Kin::new;
            default -> null;
        };
    }

    void close() {
        for (Prop p : all) p.close();
        for (Pieces p : pieces.values()) p.close();
        allItems.close();
        allLamps.close();
        for (CompletableFuture<Model.Data> c : coming.values()) c.thenAccept(Model.Data::free);
        coming.clear();
        for (Creature.Kin k : kin.values()) k.model().close();
        kin.clear();
    }

    /** A map of these: a name and what belongs to it, one after the other. */
    static Map<String, Object> map(Object... all) {
        return ShooterLook.map(all);
    }

    // ---- the guns

    /** Whether a piece of a gun is there when another is, for the light in the folds between them: the usual one of what the other is not. What moves on it leaves no shade. */
    private static boolean beside(String piece, String other) {
        String a = piece.substring(0, piece.lastIndexOf(' ')), b = other.substring(0, other.lastIndexOf(' '));
        return !a.equals(b) && FIXED.contains(a) && FIXED.contains(b) && other.endsWith(b.equals("frame") || b.equals("sights") ? "0" : "1");
    }

    private static final Set<String> FIXED = Set.of("frame", "barrel", "stock", "magazine", "sights");

    /** Gun {@code g} as it is held: out of the workshop (3D-Modeling, {@code looter_shooter/guns.py}), its parts by its colour (the window's thread). */
    Held held(Gun g) {
        return guns.computeIfAbsent(g, k -> put(k, pieces.get(k.kind)));
    }

    private final Map<Gun.Kind, Prop> spent = new EnumMap<>(Gun.Kind.class);

    /** What a gun of the type {@code k} throws out when it has fired. */
    Prop spent(Gun.Kind k) {
        return spent.computeIfAbsent(k, of -> pieces.get(of).prop(pieces.get(of).name + " round", "round 0"));
    }

    /** What {@code g} looks like from its left side, for its symbol: white, more or less bright. */
    Outline.Picture side(Gun g) {
        Pieces p = pieces.get(g.kind);
        Parts parts = Parts.of(g, p);
        Held h = held(g);
        List<String> names = new ArrayList<>(List.of(parts.body(h.how.rounds > 0)));
        List<double[]> at = new ArrayList<>(java.util.Collections.nCopies(names.size(), null));
        names.add("slides " + parts.frame());
        at.add(null);
        names.add("hammer 0");
        at.add(h.hangs);
        if (h.magazine != null) {
            names.add("magazine " + parts.magazine());
            at.add(h.feeds);
        }
        return p.side(names, at);
    }

    private static Held put(Gun g, Pieces p) {
        Parts parts = Parts.of(g, p);
        Map<String, Object> at = Json.asObject(p.says.get("held"));
        Handling how = Handling.of(g.kind);
        boolean still = how.rounds > 0;
        double[][] belt = at.get("belt") == null ? null : Json.asArray(at.get("belt")).stream().map(ShooterProps::numbers).toArray(double[][]::new);
        return new Held(g, how, p.prop(p.name, parts.body(still)), p.prop(p.name + " slides", "slides " + parts.frame()), p.prop(p.name + " hammer", "hammer 0"),
                still ? null : p.prop(p.name + " magazine", "magazine " + parts.magazine()), p.prop(p.name + " round", "round 0"),
                place(at, "left"), numbers(Json.asArray(at.get("muzzle")).get(parts.barrel())), place(at, "sight"), place(at, "feeds"), place(at, "port"), place(at, "hangs"), Json.num(at, "back", 0),
                place(at, "handle"), place(at, "axis"), belt, parts.magazine() > 0 ? place(at, "rack") : null, place(at, "shines"));
    }

    /** Null: it says nothing of that. */
    private static double[] place(Map<String, Object> at, String what) {
        return at.get(what) == null ? null : numbers(at.get(what));
    }

    private static double[] numbers(Object list) {
        return Json.asArray(list).stream().mapToDouble(v -> ((Number) v).doubleValue()).toArray();
    }

    // ---- the monsters

    /** Gray, with eyes that glow in this colour. */
    private static Map<String, Object> gray(double r, double g, double b) {
        return map("surfaces", map(
                "body", map("colour", List.of(0.34, 0.345, 0.36), "rough", 0.75),
                "limbs", map("colour", List.of(0.25, 0.255, 0.27), "rough", 0.8),
                "eyes", map("colour", List.of(0.0, 0.0, 0.0), "rough", 1.0, "glow", List.of(r, g, b, 14.0))));
    }

    /** How large one is against its gray shape: that of a man is made for a zombie, that of a floating one for a ghost. */
    static double size(Monster.Kind k) {
        return k.shape() || k == Monster.Kind.DUMMY ? 1 : k.tall / (k.floats > 0 ? 1.5 : 1.8);
    }

    /** One that is more than an upright post: the rods that the rules have it made of, and two eyes at the foremost of them. */
    private static Prop rods(Monster.Kind k) throws IOException {
        Shaper s = new Shaper(k.name().toLowerCase(Locale.ROOT), gray(1.0, 0.55, 0.12));
        double[] face = null;
        for (double[] r : k.rods()) {
            s.of(r[7] > 0 ? "limbs" : "body");
            boolean ball = r[0] == r[3] && r[1] == r[4] && r[2] == r[5];
            if (ball) s.ball(r[0], r[1], r[2], r[6], r[6], r[6]);
            else s.post(r[0], r[1], r[2], r[3], r[4], r[5], r[6], r[6], 0.9);
            if (ball && (face == null || r[2] > face[2])) face = r;
        }
        if (face != null) eyes(s, face[6] * 0.36, face[1] + face[6] * 0.15, face[2] + face[6] * 0.90, face[6] * 0.11);
        return s.prop();
    }

    private static Prop standing(Monster.Kind k) throws IOException {
        Shaper s = new Shaper(k.name().toLowerCase(Locale.ROOT), k == Monster.Kind.MUMMY ? gray(0.30, 1.0, 0.54) : gray(1.0, 0.55, 0.12));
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

    private static Prop floating(Monster.Kind k) throws IOException {
        Shaper s = new Shaper(k.name().toLowerCase(Locale.ROOT), gray(0.20, 0.62, 1.0));
        s.of("body").post(0, 0.02, -0.10, 0, 0.62, 0, 0.045, 0.20, 1).post(0, 0.50, 0, 0, 1.13, 0, 0.19, 0.235, 0.9).ball(0, 1.08, 0, 0.30, 0.13, 0.17)
                .ball(0, 1.34, 0.03, 0.135, 0.165, 0.150);
        for (int side = -1; side <= 1; side += 2) {
            s.of("limbs").post(side * 0.28, 1.08, 0.02, side * 0.36, 0.86, 0.20, 0.05, 0.04, 0.9).post(side * 0.36, 0.86, 0.20, side * 0.26, 0.92, 0.42, 0.04, 0.03, 0.9)
                    .ball(side * 0.25, 0.93, 0.46, 0.03, 0.045, 0.06);
        }
        eyes(s, 0.050, 1.365, 0.168, 0.016);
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

    /** What there is more of, as a sign about (0, {@code y}, {@code z}): a gun, cartridges, a flask, coins. */
    private static void says(Shaper s, int more, double y, double z) {
        switch (more) {
            case Door.GUNS -> s.box(0.02, y + 0.035, z, 0.40, 0.085, 0.020, 0.008).from(0.155, y - 0.065, z, 0, 0, -16).box(0, 0, 0, 0.080, 0.170, 0.020, 0.008).plain();
            case Door.AMMO -> {
                for (int i = -1; i <= 1; i++) s.box(i * 0.145, y - 0.035, z, 0.085, 0.190, 0.020, 0.006).ball(i * 0.145, y + 0.065, z, 0.042, 0.080, 0.010);
            }
            case Door.ITEMS -> s.ball(0, y - 0.030, z, 0.085, 0.085, 0.012).box(0, y + 0.075, z, 0.040, 0.070, 0.020, 0.006).box(0, y + 0.115, z, 0.075, 0.022, 0.020, 0.006)
                    .box(-0.200, y - 0.010, z, 0.100, 0.032, 0.020, 0.006).box(-0.200, y - 0.010, z, 0.032, 0.100, 0.020, 0.006).box(0.200, y - 0.010, z, 0.090, 0.090, 0.020, 0.030);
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

    private static Prop ice(int which) throws IOException {
        java.util.Random r = new java.util.Random(31 + which);
        Shaper s = new Shaper("ice " + which, map("surfaces", map("ice", map("colour", List.of(0.44, 0.62, 0.74), "rough", 0.14))));
        for (int i = 0; i < 3; i++) {
            double w = 0.055 + 0.075 * r.nextDouble(), h = 0.055 + 0.075 * r.nextDouble(), d = 0.09 + 0.09 * r.nextDouble();
            s.of("ice").from(0.05 * r.nextDouble() - 0.025, 0.05 * r.nextDouble() - 0.025, 0.05 * r.nextDouble() - 0.025, 180 * r.nextDouble(), 180 * r.nextDouble(), 180 * r.nextDouble()).box(0, 0, 0, w, h, d, 0.004 + 0.012 * r.nextDouble());
        }
        return s.prop();
    }

    private static Prop coin() throws IOException {
        Shaper s = new Shaper("coin", map("surfaces", map("gold", map("colour", List.of(0.86, 0.60, 0.20), "rough", 0.26, "metal", 1.0))));
        return s.of("gold").post(0, 0, -0.0022, 0, 0, 0.0022, 0.0165, 0.0165, 0).post(0, 0, -0.0030, 0, 0, 0.0030, 0.0120, 0.0120, 0).prop();
    }

    private static Prop stone() throws IOException {
        Shaper s = new Shaper("stone", map("surfaces", map("stone", map("colour", List.of(0.30, 0.285, 0.265), "rough", 0.9))));
        s.of("stone").ball(0, 0, 0, 0.125, 0.105, 0.140).ball(0.045, 0.030, -0.030, 0.085, 0.085, 0.100).ball(-0.040, -0.025, 0.045, 0.090, 0.075, 0.085);
        return s.prop();
    }
}
