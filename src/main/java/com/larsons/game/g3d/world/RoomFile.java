package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.Model;
import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A room as it is on disk, read into memory: its shapes (a {@code .glb}) and what they are made of, its lamps, flames,
 * fog and sky (a {@code .json} beside it), as 3D-Modeling's {@code looter_shooter/to_game.py} writes them. Nothing
 * here touches the graphics card, so a room can be read while another is played ({@link Room} puts it there).
 */
public final class RoomFile {

    /** Corners and triangles of one surface: what lies beside each corner is explained at {@code to_game.py}. */
    public static final class Shape {
        public final String name;
        public final Surface surface;
        public final float[] places, ways, uvs;
        /** Four a corner: the part's own number, whether it is a cut edge, how near a strip's rim; the fourth is spare. */
        public final float[] marks;
        public final int[] triangles;

        Shape(String name, Surface surface, float[] places, float[] ways, float[] uvs, float[] marks, int[] triangles) {
            this.name = name;
            this.surface = surface;
            this.places = places;
            this.ways = ways;
            this.uvs = uvs;
            this.marks = marks;
            this.triangles = triangles;
        }

        public int corners() {
            return places.length / 3;
        }
    }

    /**
     * A lamp: where, its colour, its power as Blender counts it, what kind of flame it is ("candle", "fire" ...), how big
     * (0: as its kind is), and what it shines toward (null: all round).
     */
    public record Lamp(float x, float y, float z, float[] colour, float watts, String kind, float size, float[] to) {}

    /** A flame to draw: its foot and how high it stands. */
    public record Flame(float x, float y, float z, float height, boolean fire) {}

    /**
     * A flat picture hung in the room: its first corner, the way along its foot and the way up it (as long as it is wide
     * and high), its file, and how bright it is of itself (0: only what falls on it, and see-through where it says so).
     */
    public record Card(float[] from, float[] side, float[] up, String picture, float glow) {}

    /** The room's one far light: the moon through a hole, or over the whole sky. */
    public record Moon(float[] from, float[] to, float[] colour, float watts, float cone, float soft) {}

    /** Fog: how thick everywhere, how much more near the ground and up to where, its own colour, how the lamps light it. */
    public record Fog(float thick, float low, float top, float[] colour, float lit, float drift, float beam,
                      float ceiling) {}

    /**
     * A thing standing in the room ({@link Prop}): its name, where, how it is turned (nine numbers, row after row, or
     * null), whether it floats and turns, and its own light, seen from its middle (or null).
     */
    public record Stands(String thing, float[] at, float[] turn, boolean floats, Lamp lamp) {}

    public final String name;
    public final List<Shape> shapes = new ArrayList<>();
    public final Map<String, Surface> surfaces = new LinkedHashMap<>();
    public final List<Lamp> lamps = new ArrayList<>();
    public final List<Flame> flames = new ArrayList<>();
    public final List<Card> cards = new ArrayList<>();
    public final List<Stands> things = new ArrayList<>();
    public final Moon moon;
    public final Fog fog;
    public final float[] sky;
    public final float exposure, saturation;
    /** Where the target picture was taken from, what it looks at, and how wide it sees (degrees, side to side). */
    public final float[] stand, look;
    public final float across;
    /** Everything else that was written, for who wants it. */
    public final Map<String, Object> json;

    /** Read {@code <folder>/<name>.json} and {@code .glb}. */
    public static RoomFile read(Path folder, String name) throws IOException {
        Map<String, Object> j = Json.asObject(Json.parse(
                Files.readString(folder.resolve(name + ".json"), StandardCharsets.UTF_8)));
        return new RoomFile(name, j, Gltf.load(folder.resolve(name + ".glb")));
    }

    private RoomFile(String name, Map<String, Object> j, Gltf g) {
        this.name = name;
        this.json = j;
        for (Map.Entry<String, Object> e : Json.obj(j, "surfaces").entrySet()) {
            surfaces.put(e.getKey(), new Surface(e.getKey(), Json.asObject(e.getValue())));
        }
        exposure = Surface.num(j, "exposure", 1);
        saturation = Surface.num(j, "saturation", 1);
        Map<String, Object> s = Json.obj(j, "stand");
        stand = Surface.three(s == null ? null : s.get("at"), 0, 1.65f, 0);
        look = Surface.three(s == null ? null : s.get("look"), 0, 1.65f, 5);
        across = s == null ? 80 : Surface.num(s, "across", 80);
        Map<String, Object> f = Json.obj(j, "fog");
        fog = f == null ? new Fog(0, 0, 1, new float[3], 0, 0, 0, 1e9f) : new Fog(Surface.num(f, "thick", 0),
                Surface.num(f, "low", 0), Surface.num(f, "top", 1), Surface.three(f.get("colour"), 0, 0, 0),
                Surface.num(f, "lit", 0.02), Surface.num(f, "drift", 0.5), Surface.num(f, "beam", 0),
                Surface.num(f, "ceiling", 1e9));
        Map<String, Object> k = Json.obj(j, "sky");
        sky = Surface.three(k == null ? null : k.get("colour"), 0, 0, 0);
        Map<String, Object> m = Json.obj(j, "beam");
        moon = m == null ? null : new Moon(Surface.three(m.get("from"), 0, 10, 0), Surface.three(m.get("to"), 0, 0, 0),
                Surface.three(m.get("colour"), 1, 1, 1), Surface.num(m, "watts", 0), Surface.num(m, "cone", 30),
                Surface.num(m, "soft", 0.1));
        for (Map<String, Object> l : list(j, "lamps")) lamps.add(lamp(l));
        for (Map<String, Object> l : list(j, "things")) {
            float[] turn = null;
            if (l.get("turn") instanceof List<?> t && t.size() == 9) {
                turn = new float[9];
                for (int i = 0; i < 9; i++) turn[i] = ((Number) t.get(i)).floatValue();
            }
            things.add(new Stands(Json.str(l, "thing", ""), Surface.three(l.get("at"), 0, 0, 0), turn, Json.bool(l, "floats", false),
                    Json.obj(l, "lamp") == null ? null : lamp(Json.obj(l, "lamp"))));
        }
        for (Map<String, Object> l : list(j, "flames")) {
            float[] at = Surface.three(l.get("at"), 0, 0, 0);
            flames.add(new Flame(at[0], at[1], at[2], Surface.num(l, "height", 0.05), "fire".equals(l.get("kind"))));
        }
        for (Map<String, Object> l : list(j, "cards")) {
            cards.add(new Card(Surface.three(l.get("from"), 0, 0, 0), Surface.three(l.get("side"), 1, 0, 0), Surface.three(l.get("up"), 0, 1, 0),
                    Json.str(l, "picture", ""), Surface.num(l, "glow", 0)));
        }
        shapes(g);
    }

    private static Lamp lamp(Map<String, Object> l) {
        float[] at = Surface.three(l.get("at"), 0, 0, 0);
        return new Lamp(at[0], at[1], at[2], Surface.three(l.get("colour"), 1, 1, 1), Surface.num(l, "watts", 0),
                Json.str(l, "kind", "lamp"), Surface.num(l, "size", 0), l.get("to") == null ? null : Surface.three(l.get("to"), 0, 0, 0));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> j, String key) {
        return j.get(key) instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    private void shapes(Gltf g) {
        float[][] world = Model.worldMatrices(g);
        for (int n = 0; n < g.nodes.size(); n++) {
            Gltf.Node node = g.nodes.get(n);
            if (node.mesh < 0) continue;
            for (Gltf.Primitive p : g.meshes.get(node.mesh).primitives) {
                String made = p.material < 0 ? "" : g.materials.get(p.material).name;
                Surface s = surfaces.get(made);
                if (s == null) throw new IllegalArgumentException("nothing says what \"" + made + "\" is made of");
                float[] m = world[n], at = new float[p.vertexCount * 3], way = new float[p.vertexCount * 3];
                for (int i = 0; i < p.vertexCount; i++) {
                    float x = p.positions[i * 3], y = p.positions[i * 3 + 1], z = p.positions[i * 3 + 2];
                    float u = p.normals[i * 3], v = p.normals[i * 3 + 1], w = p.normals[i * 3 + 2];
                    for (int a = 0; a < 3; a++) {
                        at[i * 3 + a] = m[a] * x + m[4 + a] * y + m[8 + a] * z + m[12 + a];
                        way[i * 3 + a] = m[a] * u + m[4 + a] * v + m[8 + a] * w;
                    }
                }
                shapes.add(new Shape(node.name, s, at, way, p.uvs == null ? new float[p.vertexCount * 2] : p.uvs,
                        p.colors == null ? new float[p.vertexCount * 4] : p.colors, p.indices));
            }
        }
    }

    public int triangles() {
        int n = 0;
        for (Shape s : shapes) n += s.triangles.length / 3;
        return n;
    }
}
