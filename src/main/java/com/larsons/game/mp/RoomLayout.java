package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.lobby.World;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the arcade room's model says beyond how it looks: where it is solid,
 * where players appear, where the arcade cabinets stand, what can be used,
 * and its lamps. The room's model ({@code assets/models/arcade_room.glb},
 * made by {@code arcade_room.py} in the 3D-Modeling repository) marks them
 * with empties:
 *
 * <ul>
 *   <li>{@code COL_*}: a solid box, the empty's cube as it is scaled;</li>
 *   <li>{@code SPAWN_*}: where a player appears, facing {@code yaw} (degrees);</li>
 *   <li>{@code CABINET_*}: where an arcade cabinet stands, its screen facing {@code yaw};</li>
 *   <li>{@code USE_<id>}: something to walk up to and use - its {@code kind},
 *       {@code label}, {@code radius} (metres) and {@code facing} (degrees, the
 *       way the player faces to use it);</li>
 *   <li>{@code PORTAL_<to>}: a doorway into the room {@code to} (the middle of
 *       its sill), its front facing {@code yaw} (degrees), its opening {@code
 *       width} x {@code height} metres;</li>
 *   <li>{@code SEAT_<usable>_<n>}: a chair at something usable (a casino
 *       table): {@code usable}, its {@code index} round it (from 0) and the
 *       {@code yaw} (degrees) someone sitting in it faces;</li>
 *   <li>{@code ENV}: the light round a room of its own (the casino): {@code
 *       sky}, {@code ground}, {@code fog}, {@code fog_density}, {@code clear};</li>
 * </ul>
 *
 * and its point lights ({@code KHR_lights_punctual}, Blender's watts, and a
 * {@code range} in metres; {@code shell}: one of the room's shell's, which a
 * room a player has unlocked replaces - see {@link RoomTheme}). The host reads
 * the same file without a window ({@link #read}), so the dedicated server
 * needs no graphics.
 *
 * <p><b>The casino.</b> A room of its own ({@code casino_room.glb}, made by
 * {@code casino_room.py}), joined to the arcade by its doorway ({@link #join}):
 * it is built {@link #CASINO_OFFSET} away, out of sight and reach of the
 * arcade, and the two doorways ({@code PORTAL_casino} in the arcade, {@code
 * PORTAL_arcade} in the casino) make one: walking through one comes out of the
 * other, and the game draws the other room through it ({@link Stage}).
 */
public final class RoomLayout {

    /** An arcade cabinet's place: the floor under its middle, and the way its screen faces (radians). */
    public record Cabinet(String id, double x, double z, double yaw) {}

    /**
     * A lamp: where, its colour (0..1), its power in watts and how far it
     * reaches (metres); shell: the room's shell's (left out under an unlocked
     * room); flicker: a flame's, which wavers.
     */
    public record Lamp(double x, double y, double z, float r, float g, float b, double watts, double range,
                       boolean shell, boolean flicker) {}

    /** A doorway marker as the room's file has it ({@code PORTAL_<to>}): yaw in radians. */
    public record Door(String to, double x, double y, double z, double yaw, double width, double height) {}

    /**
     * A room of the layout as it is drawn: its name, where its model is put (the offset it was built
     * at), its lamps (where they are in the world) and the light round it ({@code ENV}; empty: the
     * renderer's own).
     */
    public record Area(String name, double ox, double oy, double oz, List<Lamp> lamps, Map<String, Object> env) {}

    /** The casino's file, and where it is put: well away from the arcade, so nothing of one is near the other. */
    public static final String CASINO = "casino_room.glb";
    public static final double[] CASINO_OFFSET = {0, 0, -100};

    public final World world;
    public final List<Cabinet> cabinets;
    /** The arcade's own lamps (its first area's). */
    public final List<Lamp> lamps;
    /** Its doorways, as read (in the file's own places, before any join). */
    public final List<Door> doors;
    /** Its ENV marker's properties (empty: none). */
    public final Map<String, Object> env;
    /** Its rooms as they are drawn, in the order of {@code world.rooms()}. */
    public final List<Area> areas;

    private RoomLayout(World world, List<Cabinet> cabinets, List<Lamp> lamps, List<Door> doors,
                       Map<String, Object> env, List<Area> areas) {
        this.world = world;
        this.cabinets = List.copyOf(cabinets);
        this.lamps = List.copyOf(lamps);
        this.doors = List.copyOf(doors);
        this.env = env == null ? Map.of() : env;
        this.areas = areas == null ? List.of(new Area(world.rooms().get(0).name(), 0, 0, 0, this.lamps, this.env))
                : List.copyOf(areas);
    }

    /** The room's layout from its glTF (the markers' and lights' world positions). */
    public static RoomLayout of(Gltf g) {
        float[][] w = Model.worldMatrices(g);
        List<World.Box> boxes = new ArrayList<>();
        List<World.Spawn> spawns = new ArrayList<>();
        List<World.Usable> usables = new ArrayList<>();
        List<Cabinet> cabinets = new ArrayList<>();
        List<Lamp> lamps = new ArrayList<>();
        List<Door> doors = new ArrayList<>();
        List<World.Seat> seats = new ArrayList<>();
        Map<String, Object> env = Map.of();
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int i = 0; i < g.nodes.size(); i++) {
            Gltf.Node n = g.nodes.get(i);
            float[] m = w[i];
            double x = m[12], y = m[13], z = m[14];
            String name = n.name == null ? "" : n.name;
            Map<String, Object> ex = n.extras;
            if (name.startsWith("COL_")) {
                // the cube from -1 to 1, as the node places it: its eight corners' bounds
                double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
                double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
                for (int c = 0; c < 8; c++) {
                    float[] p = M4.transform(m, (c & 1) == 0 ? -1 : 1, (c & 2) == 0 ? -1 : 1, (c & 4) == 0 ? -1 : 1);
                    for (int k = 0; k < 3; k++) {
                        lo[k] = Math.min(lo[k], p[k]);
                        hi[k] = Math.max(hi[k], p[k]);
                    }
                }
                boxes.add(new World.Box(round(lo[0]), round(lo[1]), round(lo[2]), round(hi[0]), round(hi[1]),
                        round(hi[2])));
                minX = Math.min(minX, lo[0]);
                minZ = Math.min(minZ, lo[2]);
                maxX = Math.max(maxX, hi[0]);
                maxZ = Math.max(maxZ, hi[2]);
            } else if (name.startsWith("SPAWN_")) {
                spawns.add(new World.Spawn(x, Math.max(0, y), z, Math.toRadians(num(ex, "yaw", 0))));
            } else if (name.startsWith("CABINET_")) {
                cabinets.add(new Cabinet(str(ex, "id", name.substring(8).toLowerCase()), x, z,
                        Math.toRadians(num(ex, "yaw", 0))));
            } else if (name.startsWith("USE_")) {
                String id = name.substring(4);
                usables.add(new World.Usable(str(ex, "kind", "machine"), id, str(ex, "label", id), x, y, z,
                        num(ex, "radius", 1.0), Math.toRadians(num(ex, "facing", 0))));
            } else if (name.startsWith("PORTAL_")) {
                doors.add(new Door(str(ex, "to", name.substring(7).toLowerCase()), round(x), round(Math.max(0, y)),
                        round(z), Math.toRadians(num(ex, "yaw", 0)), num(ex, "width", 1.0), num(ex, "height", 2.2)));
            } else if (name.startsWith("SEAT_")) {
                seats.add(new World.Seat(str(ex, "usable", ""), (int) num(ex, "index", 0), round(x), round(Math.max(0, y)),
                        round(z), Math.toRadians(num(ex, "yaw", 0))));
            } else if (name.equals("ENV") && ex != null) {
                env = ex;
            }
            Lamp lamp = lamp(g, n, m);
            if (lamp != null) lamps.add(lamp);
        }
        if (boxes.isEmpty()) return fallback();
        // (the cabinets in the order they stand: the same numbers on every machine)
        while (boxes.size() > World.MAX_BOXES) boxes.remove(boxes.size() - 1);
        while (usables.size() > World.MAX_USABLES) usables.remove(usables.size() - 1);
        while (spawns.size() > World.MAX_SPAWNS) spawns.remove(spawns.size() - 1);
        while (seats.size() > World.MAX_SEATS) seats.remove(seats.size() - 1);
        World plain = new World(boxes, spawns, usables, minX, minZ, maxX, maxZ);
        World world = seats.isEmpty() ? plain : new World(boxes, spawns, usables, plain.rooms(), List.of(), seats);
        return new RoomLayout(world, cabinets, lamps, doors, env, null);
    }

    /**
     * The arcade with the casino joined to it: the casino's boxes, things to use and lamps put {@link
     * #CASINO_OFFSET} away, the two rooms, and the arcade's {@code PORTAL_casino} and the casino's {@code
     * PORTAL_arcade} made one doorway. The arcade alone when either has no such doorway.
     */
    public static RoomLayout join(RoomLayout arcade, RoomLayout casino) {
        Door out = door(arcade.doors, "casino"), in = door(casino.doors, "arcade");
        if (out == null || in == null || arcade.world.rooms().size() != 1) return arcade;
        double ox = CASINO_OFFSET[0], oy = CASINO_OFFSET[1], oz = CASINO_OFFSET[2];
        World a = arcade.world, c = casino.world;
        List<World.Box> boxes = new ArrayList<>(a.boxes());
        for (World.Box b : c.boxes()) {
            boxes.add(new World.Box(b.minX() + ox, b.minY() + oy, b.minZ() + oz, b.maxX() + ox, b.maxY() + oy,
                    b.maxZ() + oz));
        }
        List<World.Usable> usables = new ArrayList<>(a.usables());
        for (World.Usable u : c.usables()) {
            usables.add(new World.Usable(u.kind(), u.id(), u.label(), u.x() + ox, u.y() + oy, u.z() + oz, u.radius(),
                    u.facing()));
        }
        while (boxes.size() > World.MAX_BOXES) boxes.remove(boxes.size() - 1);
        while (usables.size() > World.MAX_USABLES) usables.remove(usables.size() - 1);
        List<World.Seat> seats = new ArrayList<>(a.seats());
        for (World.Seat s : c.seats()) {
            seats.add(new World.Seat(s.usable(), s.index(), s.x() + ox, s.y() + oy, s.z() + oz, s.yaw()));
        }
        while (seats.size() > World.MAX_SEATS) seats.remove(seats.size() - 1);
        World.Room ra = a.rooms().get(0), rc = c.rooms().get(0);
        List<World.Room> rooms = List.of(new World.Room("arcade", ra.minX(), ra.minZ(), ra.maxX(), ra.maxZ()),
                new World.Room("casino", rc.minX() + ox, rc.minZ() + oz, rc.maxX() + ox, rc.maxZ() + oz));
        double ix = in.x + ox, iy = in.y + oy, iz = in.z + oz;
        List<World.Portal> portals = List.of(
                new World.Portal(0, 1, out.x, out.y, out.z, out.yaw, out.width, out.height, ix - out.x, iy - out.y,
                        iz - out.z),
                new World.Portal(1, 0, ix, iy, iz, in.yaw, in.width, in.height, out.x - ix, out.y - iy, out.z - iz));
        List<Lamp> lamps = new ArrayList<>();
        for (Lamp l : casino.lamps) {
            lamps.add(new Lamp(l.x() + ox, l.y() + oy, l.z() + oz, l.r(), l.g(), l.b(), l.watts(), l.range(), false,
                    l.flicker()));
        }
        List<Area> areas = List.of(new Area("arcade", 0, 0, 0, arcade.lamps, arcade.env),
                new Area("casino", ox, oy, oz, lamps, casino.env));
        List<Door> doors = new ArrayList<>(arcade.doors);
        return new RoomLayout(new World(boxes, a.spawns(), usables, rooms, portals, seats), arcade.cabinets,
                arcade.lamps, doors, arcade.env, areas);
    }

    private static Door door(List<Door> doors, String to) {
        for (Door d : doors) if (d.to.equals(to)) return d;
        return null;
    }

    /**
     * The arcade ({@code assets/models/arcade_room.glb}) with the casino joined to it when its file is
     * there ({@link #join}); the plain room when the arcade's own is missing or cannot be read.
     */
    public static RoomLayout readRooms(Path models) {
        RoomLayout arcade = readOrFallback(models.resolve(Assets.ROOM));
        Path casino = models.resolve(CASINO);
        if (!Files.isRegularFile(casino)) return arcade;
        try {
            return join(arcade, read(casino));
        } catch (IOException | RuntimeException e) {
            System.err.println("[room] cannot read " + casino + ": " + e.getMessage() + " - the arcade alone");
            return arcade;
        }
    }

    /** The point (or spot) light node {@code n} carries, placed by its world matrix {@code m}, or null. */
    static Lamp lamp(Gltf g, Gltf.Node n, float[] m) {
        if (n.light < 0 || n.light >= g.lights.size()) return null;
        Gltf.Light l = g.lights.get(n.light);
        if (!"point".equals(l.type) && !"spot".equals(l.type)) return null;
        Map<String, Object> ex = n.extras;
        double range = num(ex, "range", l.range > 0 ? l.range : 8);
        return new Lamp(m[12], m[13], m[14], l.color[0], l.color[1], l.color[2], l.intensity, range,
                num(ex, "shell", 0) != 0, num(ex, "flicker", 0) != 0);
    }

    /** (to a millimetre: the same room on every machine, however its floats were rounded) */
    private static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    /** The room's layout read straight from its file (no window needed: the dedicated server). */
    public static RoomLayout read(Path glb) throws IOException {
        return of(Gltf.load(glb));
    }

    /** The room in {@code glb}, or the plain fallback room when it is missing or cannot be read. */
    public static RoomLayout readOrFallback(Path glb) {
        if (glb != null && Files.isRegularFile(glb)) {
            try {
                return read(glb);
            } catch (IOException | RuntimeException e) {
                System.err.println("[room] cannot read " + glb + ": " + e.getMessage() + " - using a plain room");
            }
        }
        return fallback();
    }

    /** A plain room (World.fallback), with its cabinets where its usable things are, and a few lamps. */
    public static RoomLayout fallback() {
        World w = World.fallback();
        List<Cabinet> cabs = new ArrayList<>();
        for (World.Usable u : w.usables()) {
            if (!"cabinet".equals(u.kind())) continue;
            cabs.add(new Cabinet(u.id(), u.x() - Math.sin(u.facing()) * 1.0, u.z() - Math.cos(u.facing()) * 1.0,
                    u.facing() + Math.PI));
        }
        List<Lamp> lamps = new ArrayList<>();
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j += 2) lamps.add(new Lamp(i * 9, 3.6, j * 5, 0.9f, 0.9f, 1f, 160, 10, true, false));
        }
        return new RoomLayout(w, cabs, lamps, List.of(), Map.of(), null);
    }

    static double num(Map<String, Object> m, String key, double fallback) {
        Object o = m == null ? null : m.get(key);
        return o instanceof Number n ? n.doubleValue() : fallback;
    }

    static String str(Map<String, Object> m, String key, String fallback) {
        Object o = m == null ? null : m.get(key);
        return o instanceof String s && !s.isBlank() ? s : fallback;
    }
}
