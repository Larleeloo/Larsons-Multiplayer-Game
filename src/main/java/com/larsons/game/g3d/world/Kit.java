package com.larsons.game.g3d.world;

import com.larsons.game.util.Json;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The pieces rooms are put together from - a wall, a bay of a vault, a column, a coffin: each lies on the card once, however many
 * copies of it stand in a room ({@link Copies}) and however many rooms a run goes through. So a room the game has never seen before
 * is no more than a list of what stands where, and is ready almost at once.
 *
 * <p>In its files ({@code assets/shooter/kit}; 3D-Modeling's {@code looter_shooter/to_game.py kit} writes them) each shape is called what
 * the piece is called that it belongs to, and beside the surfaces stands what else a piece has: its lamps, flames and pictures, and
 * what will be round it where it stands. How open its corners lie is worked out beforehand ({@link #work}) and kept beside it.
 */
public final class Kit implements AutoCloseable {

    /** One of them, round its own foot. */
    public static final class Piece {
        /** What its file says of it - lamps, flames, cards - and its shapes. */
        public final RoomFile file;
        final int number;
        /** Its triangles in its own axes, and the first one of each of its shapes. */
        final Bvh rays;
        private final int[] firsts;
        /** How open its corners lie, two bytes each, shape by shape. */
        private final byte[][] open;
        /** The box round it. */
        final float[] lo, hi;
        /** All that is solid of it (null: nothing is). */
        Shapes.Whole whole;
        /** How far off each of its copies ({@link Simpler}) is at most, and the first one that is just the same. */
        final float[] off = new float[Simpler.MOST];
        final int[] same = new int[Simpler.MOST];

        private Piece(RoomFile file, int number, List<byte[]> open) {
            this.file = file;
            this.number = number;
            this.open = open.toArray(new byte[0][]);
            rays = Prop.rays(file.shapes);
            lo = rays.min;
            hi = rays.max;
            firsts = new int[file.shapes.size()];
            for (int i = 1; i < firsts.length; i++) firsts[i] = firsts[i - 1] + file.shapes.get(i - 1).triangles.length / 3;
        }

        public String name() {
            return file.name;
        }

        /** Its number of triangles, as near as can be. */
        public int triangles() {
            return rays.size();
        }

        /** The box round it, in its own axes: least x, y and z, and most. */
        public float[] box() {
            return new float[]{lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]};
        }

        private int shape(int triangle) {
            int i = Arrays.binarySearch(firsts, triangle);
            return i >= 0 ? i : -i - 2;
        }

        Surface surface(int triangle) {
            return file.shapes.get(shape(triangle)).surface;
        }

        /**
         * Corner {@code k} of {@code triangle}: where it is and which way it faces, in the piece's own axes, and how open it lies
         * near by and all told, 0 to 255: eight numbers into {@code out}.
         */
        void corner(int triangle, int k, float[] out) {
            int i = shape(triangle);
            RoomFile.Shape s = file.shapes.get(i);
            int v = s.triangles[(triangle - firsts[i]) * 3 + k];
            System.arraycopy(s.places, v * 3, out, 0, 3);
            System.arraycopy(s.ways, v * 3, out, 3, 3);
            out[6] = open[i][v * 2] & 255;
            out[7] = open[i][v * 2 + 1] & 255;
        }

        /** The simplest of its copies that is no more than {@code most} metres off. */
        int level(float most) {
            int i = Simpler.MOST - 1;
            while (i > 0 && off[i] > most) i--;
            return same[i];
        }
    }

    private static final int FORMAT = 1;
    /** Rays from each corner that say how open it lies: beforehand, and when that has to be done as the kit is loaded. */
    private static final int CAREFULLY = 128, QUICKLY = 8;

    private final Map<String, Piece> pieces = new LinkedHashMap<>();
    private final Piece[] byNumber;
    final Shapes shapes;
    /** Each surface's colour as light, on the whole. */
    private final Map<Surface, float[]> colours = new LinkedHashMap<>();
    /** What its files say of their surfaces, by name. */
    private final Map<String, Object> says = new LinkedHashMap<>();

    /** Everything in {@code folder}, made of what {@code textures} has (any thread). */
    public static Kit load(Path folder, Textures textures) throws IOException {
        List<RoomFile> files = new ArrayList<>();
        Map<String, Surface> surfaces = new LinkedHashMap<>();
        for (String name : names(folder)) files.add(read(folder, name, surfaces));
        for (RoomFile f : files) textures.want(f);
        return new Kit(folder, files, textures);
    }

    /** What the files in {@code folder} are called; none: there is no kit there. */
    public static List<String> names(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> all = Files.list(folder)) {
            return all.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".shapes")).map(n -> n.substring(0, n.length() - 7)).sorted().toList();
        }
    }

    /** One of its files. What several of them are made of is the same for all: {@code surfaces}, by name. */
    private static RoomFile read(Path folder, String name, Map<String, Surface> surfaces) throws IOException {
        RoomFile f = RoomFile.made(name, Json.asObject(Json.parse(Files.readString(folder.resolve(name + ".json"), StandardCharsets.UTF_8))));
        f.surfaces.replaceAll((n, s) -> surfaces.computeIfAbsent(n, k -> s));
        f.shapes.addAll(ShapeFile.read(folder.resolve(name + ".shapes"), f.surfaces));
        return f;
    }

    private Kit(Path folder, List<RoomFile> files, Textures textures) throws IOException {
        List<RoomFile.Shape> all = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<byte[]> open = new ArrayList<>();
        List<Piece> made = new ArrayList<>();
        for (RoomFile f : files) {
            if (Json.obj(f.json, "surfaces") != null) Json.obj(f.json, "surfaces").forEach(says::putIfAbsent);
            byte[] kept = kept(folder, f);
            if (kept == null) {
                System.out.println("[world] the kit's " + f.name + ".open is missing or out of date (./gradlew roomLight): worked out roughly");
                kept = open(f, QUICKLY);
            }
            Map<String, List<RoomFile.Shape>> by = new LinkedHashMap<>();
            Map<String, List<byte[]>> lie = new LinkedHashMap<>();
            int at = 0;
            for (RoomFile.Shape s : f.shapes) {
                byte[] o = Arrays.copyOfRange(kept, at, at += s.corners() * 2);
                by.computeIfAbsent(s.name, k -> new ArrayList<>()).add(s);
                lie.computeIfAbsent(s.name, k -> new ArrayList<>()).add(o);
                all.add(s);
                open.add(o);
            }
            Map<String, Object> each = Json.obj(f.json, "pieces");
            for (String n : by.keySet()) {
                RoomFile one = RoomFile.made(n, each == null || Json.obj(each, n) == null ? new LinkedHashMap<>() : Json.obj(each, n));
                one.shapes.addAll(by.get(n));
                names.add(n);
                made.add(new Piece(one, made.size(), lie.get(n)));
            }
        }
        for (Piece p : made) if (pieces.putIfAbsent(p.name(), p) != null) throw new IOException("two pieces called " + p.name());
        byNumber = made.toArray(new Piece[0]);
        int n = 0;
        for (byte[] o : open) n += o.length;
        byte[] one = new byte[n];
        n = 0;
        for (byte[] o : open) {
            System.arraycopy(o, 0, one, n, o.length);
            n += o.length;
        }
        shapes = Shapes.pieces(all, names, one);
        textures.give(shapes);
        for (Shapes.Part p : shapes.parts) {
            float[] c = p.pictures == null ? p.surface.colour.clone() : p.pictures.mean.clone();
            if (p.pictures != null) for (int i = 0; i < 3; i++) c[i] *= p.surface.tint[i];
            colours.put(p.surface, c);
            for (Shapes.Chunk c1 : p.chunks) {
                Piece q = byNumber[(int) c1.of()];
                for (int i = 0; i < Simpler.MOST; i++) q.off[i] = Math.max(q.off[i], c1.off()[c1.level(Simpler.most(i))]);
            }
        }
        for (Piece p : byNumber) {
            p.whole = shapes.whole.get((long) p.number);
            for (int i = 1; i < Simpler.MOST; i++) p.same[i] = p.off[i] == p.off[p.same[i - 1]] ? p.same[i - 1] : i;
        }
    }

    /** The piece called {@code name}; null: there is none. */
    public Piece get(String name) {
        return pieces.get(name);
    }

    public Iterable<Piece> all() {
        return pieces.values();
    }

    /** What its files say of the surface called {@code name}, for a room that has it on something of its own; null: there is none. */
    public Map<String, Object> surface(String name) {
        return Json.obj(says, name);
    }

    Piece get(int number) {
        return byNumber[number];
    }

    int size() {
        return byNumber.length;
    }

    float[] colour(Surface s) {
        return colours.get(s);
    }

    /** Put it on the card (the window's thread); its textures go with {@link Textures#upload}. */
    public void upload() {
        shapes.upload();
    }

    @Override
    public void close() {
        shapes.close();
    }

    // ------------------------------------------------------------------------------------------------ how open its corners lie

    /** Work out carefully how open every corner of file {@code name} in {@code folder} lies, and keep that beside it. */
    public static void work(Path folder, String name) throws IOException {
        RoomFile f = read(folder, name, new LinkedHashMap<>());
        byte[] open = open(f, CAREFULLY);
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(folder.resolve(name + ".open"))))) {
            out.writeInt(FORMAT);
            out.writeLong(mark(f));
            out.writeInt(open.length);
            out.write(open);
        }
    }

    /** What {@link #work} kept of {@code f}; null: nothing, or it is of something else. */
    private static byte[] kept(Path folder, RoomFile f) {
        Path p = folder.resolve(f.name + ".open");
        if (!Files.isRegularFile(p)) return null;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(p)))) {
            if (in.readInt() != FORMAT || in.readLong() != mark(f)) return null;
            byte[] open = new byte[in.readInt()];
            in.readFully(open);
            return open;
        } catch (IOException e) {
            return null;
        }
    }

    /** Whether what {@link #work} kept of file {@code name} still fits it. */
    public static boolean worked(Path folder, String name) throws IOException {
        return kept(folder, read(folder, name, new LinkedHashMap<>())) != null;
    }

    private static long mark(RoomFile f) {
        long h = RoomLight.mark(RoomFile.made(f.name, new LinkedHashMap<>()));
        for (RoomFile.Shape s : f.shapes) {
            h = h * 31 + s.name.hashCode();
            for (int i = 0; i < s.places.length; i += 5) h = h * 31 + Float.floatToIntBits(s.places[i]);
            h = h * 31 + s.triangles.length;
        }
        for (Map.Entry<String, List<float[]>> e : beside(f).entrySet()) {
            h = h * 31 + e.getKey().hashCode();
            for (float[] b : e.getValue()) h = h * 31 + Arrays.hashCode(b);
        }
        return h;
    }

    /** What stands round each piece that has something to say of that: boxes, six numbers each. */
    private static Map<String, List<float[]>> beside(RoomFile f) {
        Map<String, List<float[]>> out = new LinkedHashMap<>();
        Map<String, Object> each = Json.obj(f.json, "pieces");
        if (each == null) return out;
        for (String n : each.keySet()) {
            Object o = Json.obj(each, n).get("beside");
            if (!(o instanceof List<?> l)) continue;
            List<float[]> boxes = new ArrayList<>();
            for (Object b : l) {
                float[] box = new float[6];
                for (int i = 0; i < 6; i++) box[i] = ((Number) ((List<?>) b).get(i)).floatValue();
                boxes.add(box);
            }
            out.put(n, boxes);
        }
        return out;
    }

    /** Two bytes a corner, shape after shape ({@link RoomLight#open}). Whatever says nothing else of what is round it stands on a floor. */
    private static byte[] open(RoomFile f, int rays) {
        Map<String, List<RoomFile.Shape>> by = new LinkedHashMap<>();
        for (RoomFile.Shape s : f.shapes) by.computeIfAbsent(s.name, k -> new ArrayList<>()).add(s);
        Map<String, List<float[]>> beside = beside(f);
        Map<RoomFile.Shape, byte[]> all = new java.util.IdentityHashMap<>();
        by.forEach((n, shapes) -> {
            List<RoomFile.Shape> with = new ArrayList<>(shapes);
            for (float[] b : beside.getOrDefault(n, List.of(new float[]{-12, -0.5f, -12, 12, 0, 12}))) with.add(box(shapes.getFirst().surface, b));
            Bvh tree = Prop.rays(with);
            int own = 0;
            for (RoomFile.Shape s : shapes) own += s.triangles.length / 3;
            for (RoomFile.Shape s : shapes) all.put(s, RoomLight.open(s, tree, rays, own));
        });
        int n = 0;
        for (byte[] o : all.values()) n += o.length;
        byte[] one = new byte[n];
        n = 0;
        for (RoomFile.Shape s : f.shapes) {
            byte[] o = all.get(s);
            System.arraycopy(o, 0, one, n, o.length);
            n += o.length;
        }
        return one;
    }

    private static final int[] BOX = {0, 1, 3, 0, 3, 2, 4, 6, 7, 4, 7, 5, 0, 4, 5, 0, 5, 1, 2, 3, 7, 2, 7, 6, 0, 2, 6, 0, 6, 4, 1, 5, 7, 1, 7, 3};

    /** A box as rays meet it, its faces outward. */
    private static RoomFile.Shape box(Surface of, float[] b) {
        float[] places = new float[24];
        for (int i = 0; i < 8; i++) {
            // (the first bit of a corner's number says which end of z, then of y, then of x)
            places[i * 3] = b[(i & 4) != 0 ? 3 : 0];
            places[i * 3 + 1] = b[(i & 2) != 0 ? 4 : 1];
            places[i * 3 + 2] = b[(i & 1) != 0 ? 5 : 2];
        }
        return new RoomFile.Shape("", of, places, new float[24], new float[16], new float[32], BOX.clone());
    }
}
