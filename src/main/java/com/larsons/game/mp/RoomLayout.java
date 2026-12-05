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
 * </ul>
 *
 * and its point lights ({@code KHR_lights_punctual}, Blender's watts, and a
 * {@code range} in metres; {@code shell}: one of the room's shell's, which a
 * room a player has unlocked replaces - see {@link RoomTheme}). The host reads
 * the same file without a window ({@link #read}), so the dedicated server
 * needs no graphics.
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

    public final World world;
    public final List<Cabinet> cabinets;
    public final List<Lamp> lamps;

    private RoomLayout(World world, List<Cabinet> cabinets, List<Lamp> lamps) {
        this.world = world;
        this.cabinets = List.copyOf(cabinets);
        this.lamps = List.copyOf(lamps);
    }

    /** The room's layout from its glTF (the markers' and lights' world positions). */
    public static RoomLayout of(Gltf g) {
        float[][] w = Model.worldMatrices(g);
        List<World.Box> boxes = new ArrayList<>();
        List<World.Spawn> spawns = new ArrayList<>();
        List<World.Usable> usables = new ArrayList<>();
        List<Cabinet> cabinets = new ArrayList<>();
        List<Lamp> lamps = new ArrayList<>();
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
            }
            Lamp lamp = lamp(g, n, m);
            if (lamp != null) lamps.add(lamp);
        }
        if (boxes.isEmpty()) return fallback();
        // (the cabinets in the order they stand: the same numbers on every machine)
        while (boxes.size() > World.MAX_BOXES) boxes.remove(boxes.size() - 1);
        while (usables.size() > World.MAX_USABLES) usables.remove(usables.size() - 1);
        while (spawns.size() > World.MAX_SPAWNS) spawns.remove(spawns.size() - 1);
        return new RoomLayout(new World(boxes, spawns, usables, minX, minZ, maxX, maxZ), cabinets, lamps);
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
        return new RoomLayout(w, cabs, lamps);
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
