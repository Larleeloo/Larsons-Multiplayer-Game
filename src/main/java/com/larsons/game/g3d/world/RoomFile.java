package com.larsons.game.g3d.world;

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
 * A room as it is on disk, read into memory: its shapes ({@link ShapeFile}) and what they are made of, its lamps, flames,
 * fog and sky (a {@code .json} beside them), as 3D-Modeling's {@code looter_shooter/to_game.py} writes them; or one put
 * together by the game itself ({@link #made}). Nothing here touches the graphics card, so a room can be read while another
 * is played ({@link Room} puts it there).
 */
public final class RoomFile {

    /** Corners and triangles of one surface: what lies beside each corner is explained at {@code to_game.py}. */
    public static final class Shape {
        public final String name;
        public final Surface surface;
        public final float[] places, ways, uvs;
        /** Four a corner: the part's own number, whether it is a cut edge, how near a strip's rim or how much of the ground is path; the fourth is spare. */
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
     * A lamp: where, its colour, its power as Blender counts it, what kind it is ("candle", "lantern", "fire" ...), how big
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

    /**
     * The moon through a hole: a lamp far above ({@code from}), what it shines at, how wide it opens (degrees), how large it
     * is, and how wide its shaft looks in the haze a metre from the lamp (0: as wide as its light falls).
     */
    public record Beam(float[] from, float[] to, float[] colour, float watts, float cone, float soft, float shaft) {}

    /** The moon over a room without a roof: the way to it, its light on what faces it, how wide it looks (radians). */
    public record Moon(float[] toward, float[] colour, float power, float wide) {}

    /**
     * What is seen where there is nothing: its colour on the whole, and, out of doors ({@code toward} is not null), torn
     * clouds in front of the moon: the way to it, its size, how strong it all is, and the clouds' noise, a picture.
     * {@code lights}: how many times more light comes down from it than one sees in it, for a night as films have it, in whose
     * shadows one can still find one's way.
     */
    public record Sky(float[] colour, float[] toward, float size, float strength, String clouds, float lights) {}

    /**
     * Fog: how thick everywhere, how much more near the ground and up to where, its own colour, how the lamps light it,
     * how uneven it drifts, how bright a beam stands in it, the height it thins at, how wide its swirls are and how far off
     * they can still be told apart.
     */
    public record Fog(float thick, float low, float top, float[] colour, float lit, float drift, float beam,
                      float ceiling, float wide, float reach) {}

    /**
     * A thing standing in the room ({@link Prop}): its name, where, how it is turned (nine numbers, row after row, or
     * null), whether it floats and turns or drifts about, and its own light, seen from its middle (or null).
     */
    public record Stands(String thing, float[] at, float[] turn, boolean floats, boolean drifts, Lamp lamp) {}

    /** The part of a room people are in: its soft light is worked out here, a point every {@code step} metres. */
    public record Area(float[] from, float[] to, float step) {}

    /**
     * What the years have made of the stone in this room, over what its surfaces say, so that rooms of the same pieces are not all alike:
     * its tint, and so much more (or less) wet, moss and dust on it.
     */
    public record Mood(float[] tint, float wet, float moss, float dust) {}

    public final String name;
    public final List<Shape> shapes = new ArrayList<>();
    public final Map<String, Surface> surfaces = new LinkedHashMap<>();
    public final List<Lamp> lamps = new ArrayList<>();
    public final List<Flame> flames = new ArrayList<>();
    public final List<Card> cards = new ArrayList<>();
    public final List<Stands> things = new ArrayList<>();
    /** The moon through a hole; the moon over it all; either may be null. */
    public final Beam beam;
    public final Moon moon;
    public final Fog fog;
    public final Sky sky;
    /** Null: all of it. */
    public final Area area;
    /** Null: as its surfaces have it. */
    public final Mood mood;
    /** How hard it rains: 0 not at all, 1 as it pours. */
    public final float rain;
    public final float exposure, saturation;
    /** Light of a lamp's fainter than this is not drawn. */
    public final float faint;
    /** How much of the lamps' light comes back from what it falls on: 1 as it is in truth, less where it is to stay dark between two fires. */
    public final float bounce;
    /** Where the target picture was taken from, what it looks at, and how wide it sees (degrees, side to side). */
    public final float[] stand, look;
    public final float across;
    /** The floor that can be walked on lies between these: least x and z, most x and z (null: wherever there is any). */
    public final float[] walk;
    /** A way through the room for the camera ({@link Tour}): where it is and what it looks at, six numbers a stop. */
    public final List<float[]> tour = new ArrayList<>();
    /** Everything else that was written, for who wants it. */
    public final Map<String, Object> json;

    /** Read {@code <folder>/<name>.json} and {@code .shapes}. */
    public static RoomFile read(Path folder, String name) throws IOException {
        Map<String, Object> j = Json.asObject(Json.parse(
                Files.readString(folder.resolve(name + ".json"), StandardCharsets.UTF_8)));
        RoomFile f = new RoomFile(name, j);
        f.shapes.addAll(ShapeFile.read(folder.resolve(name + ".shapes"), f.surfaces));
        return f;
    }

    /**
     * A room that was never on disk: {@code json} says what the file beside the shapes would ({@link #read}), and
     * {@link #shape} puts the shapes in.
     */
    public static RoomFile made(String name, Map<String, Object> json) {
        return new RoomFile(name, json);
    }

    /**
     * Put a shape made of {@code surface} into it: where its corners are and the way each faces, three numbers each, and its
     * triangles. The rays' triangles ({@link Room#rays}) are numbered in the order they are put in.
     */
    public RoomFile shape(String name, String surface, float[] places, float[] ways, int[] triangles) {
        return shape(name, surface, places, ways, new float[places.length / 3 * 4], triangles);
    }

    /** ... with the four {@link Shape#marks} of each corner. */
    public RoomFile shape(String name, String surface, float[] places, float[] ways, float[] marks, int[] triangles) {
        Surface s = surfaces.get(surface);
        if (s == null) throw new IllegalArgumentException("there is no surface called " + surface);
        shapes.add(new Shape(name, s, places, ways, new float[places.length / 3 * 2], marks, triangles));
        return this;
    }

    private RoomFile(String name, Map<String, Object> j) {
        this.name = name;
        this.json = j;
        Map<String, Object> made = Json.obj(j, "surfaces");
        if (made != null) for (Map.Entry<String, Object> e : made.entrySet()) surfaces.put(e.getKey(), new Surface(e.getKey(), Json.asObject(e.getValue())));
        exposure = Surface.num(j, "exposure", 1);
        saturation = Surface.num(j, "saturation", 1);
        faint = Surface.num(j, "faint", com.larsons.game.g3d.world.Lamp.FAINT);
        bounce = Surface.num(j, "bounce", 1);
        Map<String, Object> s = Json.obj(j, "stand");
        stand = Surface.three(s == null ? null : s.get("at"), 0, 1.65f, 0);
        look = Surface.three(s == null ? null : s.get("look"), 0, 1.65f, 5);
        across = s == null ? 80 : Surface.num(s, "across", 80);
        walk = numbers(j.get("walk"), 4);
        if (j.get("tour") instanceof List<?> l) {
            for (Object o : l) {
                float[] stop = numbers(o, 6);
                if (stop != null) tour.add(stop);
            }
        }
        Map<String, Object> f = Json.obj(j, "fog");
        fog = f == null ? new Fog(0, 0, 1, new float[3], 0, 0, 0, 1e9f, 1, 40) : new Fog(Surface.num(f, "thick", 0),
                Surface.num(f, "low", 0), Surface.num(f, "top", 1), Surface.three(f.get("colour"), 0, 0, 0),
                Surface.num(f, "lit", 0.02), Surface.num(f, "drift", 0.5), Surface.num(f, "beam", 0),
                Surface.num(f, "ceiling", 1e9), Surface.num(f, "wide", 1), Surface.num(f, "reach", 40));
        Map<String, Object> k = Json.obj(j, "sky");
        sky = k == null ? new Sky(new float[3], null, 1, 1, null, 1) : new Sky(Surface.three(k.get("colour"), 0, 0, 0),
                k.get("toward") == null ? null : Surface.unit(Surface.three(k.get("toward"), 0, 1, 0)), Surface.num(k, "size", 1),
                Surface.num(k, "strength", 1), Json.str(k, "noise", null), Surface.num(k, "lights", 1));
        Map<String, Object> b = Json.obj(j, "beam");
        beam = b == null ? null : new Beam(Surface.three(b.get("from"), 0, 10, 0), Surface.three(b.get("to"), 0, 0, 0),
                Surface.three(b.get("colour"), 1, 1, 1), Surface.num(b, "watts", 0), Surface.num(b, "cone", 30),
                Surface.num(b, "soft", 0.1), Surface.num(b, "shaft", 0));
        Map<String, Object> m = Json.obj(j, "moon");
        moon = m == null ? null : new Moon(Surface.unit(Surface.three(m.get("toward"), 0, 1, 0)), Surface.three(m.get("colour"), 1, 1, 1),
                Surface.num(m, "power", 0), Surface.num(m, "wide", 0.01));
        Map<String, Object> w = Json.obj(j, "area");
        area = w == null ? null : new Area(Surface.three(w.get("from"), 0, 0, 0), Surface.three(w.get("to"), 1, 1, 1), Surface.num(w, "step", 1.5));
        Map<String, Object> d = Json.obj(j, "mood");
        mood = d == null ? null : new Mood(Surface.three(d.get("tint"), 1, 1, 1), Surface.num(d, "wet", 0), Surface.num(d, "moss", 0), Surface.num(d, "dust", 0));
        rain = Surface.num(j, "rain", 0);
        for (Map<String, Object> l : list(j, "lamps")) lamps.add(lamp(l));
        for (Map<String, Object> l : list(j, "things")) {
            things.add(new Stands(Json.str(l, "thing", ""), Surface.three(l.get("at"), 0, 0, 0), numbers(l.get("turn"), 9), Json.bool(l, "floats", false),
                    Json.bool(l, "drifts", false), Json.obj(l, "lamp") == null ? null : lamp(Json.obj(l, "lamp"))));
        }
        for (Map<String, Object> l : list(j, "flames")) {
            float[] at = Surface.three(l.get("at"), 0, 0, 0);
            flames.add(new Flame(at[0], at[1], at[2], Surface.num(l, "height", 0.05), "fire".equals(l.get("kind"))));
        }
        for (Map<String, Object> l : list(j, "cards")) {
            cards.add(new Card(Surface.three(l.get("from"), 0, 0, 0), Surface.three(l.get("side"), 1, 0, 0), Surface.three(l.get("up"), 0, 1, 0),
                    Json.str(l, "picture", ""), Surface.num(l, "glow", 0)));
        }
    }

    private static Lamp lamp(Map<String, Object> l) {
        float[] at = Surface.three(l.get("at"), 0, 0, 0);
        return new Lamp(at[0], at[1], at[2], Surface.three(l.get("colour"), 1, 1, 1), Surface.num(l, "watts", 0),
                Json.str(l, "kind", "lamp"), Surface.num(l, "size", 0), l.get("to") == null ? null : Surface.three(l.get("to"), 0, 0, 0));
    }

    /** {@code o} as {@code n} numbers, or null when that is not what it is. */
    private static float[] numbers(Object o, int n) {
        if (!(o instanceof List<?> l) || l.size() != n) return null;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            if (!(l.get(i) instanceof Number a)) return null;
            out[i] = a.floatValue();
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> j, String key) {
        return j.get(key) instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    public int triangles() {
        int n = 0;
        for (Shape s : shapes) n += s.triangles.length / 3;
        return n;
    }
}
