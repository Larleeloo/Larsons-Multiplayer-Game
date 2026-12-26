package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * A room ready to be drawn and walked in: its shapes and textures on the card, its lamps, and a ray tree of its walls
 * for shots and steps. {@link #load} does the slow part on any thread, {@link #upload} the rest on the window's.
 */
public final class Room implements AutoCloseable {

    public final RoomFile file;
    /** Where its files are. */
    final Path folder;
    /** Its walls and everything standing in it, for rays: a shot, a step, a camera. */
    public final Rays rays;
    /** The corners and triangles of what is this room's alone: they come first among those {@link #rays} meet. */
    public final float[] places;
    public final int[] triangles;
    /** The pieces of a kit that stand in it as well; null: there are none. */
    final Copies copies;
    /** The box round all of it. */
    final float[] lo = new float[3], hi = new float[3];
    /** The lamps that belong to it. */
    public final List<Lamp> lamps = new ArrayList<>();
    /** What is seen where it has no roof. */
    final Sky sky;
    /**
     * The soft light (null: the game made this room itself, and the sky lights all of it alike), and the shapes with how
     * open their corners lie: two bytes a corner of {@link #places} (null: all of them quite open).
     */
    final RoomLight light;
    final Shapes shapes;
    final byte[] open;
    /** What grows on its ground; null: nothing. */
    final Grass grass;
    /** The soft light's grid on the card, and how much of the lamps' own light is in it ({@link Quality#nearer}; 0: not on the card). */
    int grid;
    /** The light in the air ({@link RoomLight#air}), for the fog. */
    int air;
    private int nearer;
    /** Where each of the file's shapes begins among all corners and triangles, and each surface's colour as light. */
    private final int[] firstCorner, firstTriangle;
    private final Map<Surface, float[]> colours = new LinkedHashMap<>();

    /** Read room {@code name} from {@code folder} (any thread), made of what {@code textures} has. */
    public static Room load(Path folder, String name, Textures textures) throws IOException {
        RoomFile f = RoomFile.read(folder, name);
        textures.want(f);
        return new Room(folder, f, textures, RoomLight.read(folder, f), null, 6, null, null, null);
    }

    /**
     * A room the game puts together itself ({@link RoomFile#made}; any thread): nothing but plain surfaces, and no soft light
     * worked out for it. It may be far larger than one that is read, so its chunks are {@code cell} metres wide.
     */
    public static Room made(RoomFile f, float cell) throws IOException {
        return new Room(null, f, null, null, null, cell, null, null, null);
    }

    /**
     * A room the game puts together out of the pieces of {@code kit} (any thread): {@code copies} say which stand where, {@code f} what
     * else there is - land that is this room's alone, lamps, fog, sky - and {@code folder} has the pictures it names. {@code plain}
     * is the same room in a few large triangles, seen from inside; its soft light is worked out from those, in a second or two, on a few threads that give way to
     * everything else.
     */
    public static Room built(Path folder, RoomFile f, Kit kit, List<Copies.Copy> copies, RoomFile plain, Textures textures, float cell) throws IOException {
        textures.want(f);
        return new Room(folder, f, textures, null, RoomLight.Care.QUICK, cell, kit, copies, plain);
    }

    /**
     * Room {@code name} with its soft light worked out as carefully as {@code care} says, for {@link #keepLight} to put
     * beside it: nothing of it goes on a card.
     */
    public static Room forLight(Path folder, String name, Path surfaces, RoomLight.Care care) throws IOException {
        return new Room(folder, RoomFile.read(folder, name), new Textures(surfaces, Quality.LOW, false), null, care, 6, null, null, null);
    }

    /** Write its soft light beside it. */
    public void keepLight(Path folder) throws IOException {
        light.write(folder.resolve(file.name + ".light"));
    }

    private Room(Path folder, RoomFile f, Textures textures, RoomLight kept, RoomLight.Care care, float cell, Kit kit, List<Copies.Copy> stand, RoomFile plain) throws IOException {
        this.folder = folder;
        file = f;
        sky = Sky.read(folder, f.sky);
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : f.shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        places = new float[nv];
        triangles = new int[nt];
        firstCorner = new int[f.shapes.size()];
        firstTriangle = new int[f.shapes.size()];
        int v = 0, t = 0, one = 0;
        for (RoomFile.Shape s : f.shapes) {
            firstCorner[one] = v / 3;
            firstTriangle[one++] = t / 3;
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        Bvh own = Bvh.of(places, triangles);
        copies = kit == null ? null : new Copies(kit, stand, cell, own);
        rays = copies == null ? own : copies;
        for (RoomFile.Lamp l : f.lamps) {
            Lamp a = new Lamp().set(l.x(), l.y(), l.z(), l.colour(), l.watts()).faint(f.faint);
            a.flicker = "fire".equals(l.kind()) ? 2 : "candle".equals(l.kind()) || "lantern".equals(l.kind()) ? 1 : 0;
            if ("lantern".equals(l.kind())) a.cone = Lamp.LANTERN;
            a.size = l.size() > 0 ? l.size() : l.watts() < 50 ? 0.05f : 0.13f;
            if (l.to() != null) {
                // (Blender's window lamp sends all it has to one side, four times as much straight ahead as a round one)
                a.set(l.x(), l.y(), l.z(), l.colour(), l.watts() * 4).faint(f.faint);
                a.toward(l.to()[0], l.to()[1], l.to()[2], Lamp.AHEAD);
            }
            a.inSoft = textures != null;
            lamps.add(a);
        }
        if (kept != null || textures == null) {
            light = kept;
        } else {
            long t0 = System.nanoTime();
            RoomFile lit = plain == null ? f : plain;
            Map<String, float[]> colours = new LinkedHashMap<>();
            for (Surface s : lit.surfaces.values()) {
                if (s.texture != null) colours.put(s.texture, textures.get(s.texture).mean);
                if (s.over != null) colours.put(s.over, textures.get(s.over).mean);
            }
            light = plain == null ? RoomLight.of(f, sky, own, places, triangles, lamps, colours, care == null ? RoomLight.Care.QUICK : care)
                    : quietly(() -> RoomLight.plain(plain, sky, lamps, colours, care));
            System.out.printf("[world] %s: soft light worked out in %.1f s (%d x %d x %d points)%n", f.name,
                    (System.nanoTime() - t0) / 1e9, light.nx, light.ny, light.nz);
        }
        open = plain != null ? quietly(() -> RoomLight.open(f, rays, care.cornerRays())) : light == null ? null : light.open;
        shapes = Shapes.of(f.shapes, cell, open);
        for (int i = 0; i < 3; i++) {
            lo[i] = copies == null ? shapes.lo[i] : Math.min(shapes.lo[i], copies.lo[i]);
            hi[i] = copies == null ? shapes.hi[i] : Math.max(shapes.hi[i], copies.hi[i]);
        }
        grass = textures == null || care != null && plain == null ? null : plain != null ? quietly(() -> Grass.of(this)) : Grass.of(this);
        if (textures != null) textures.give(shapes);
        for (Shapes.Part p : shapes.parts) {
            if (p.pictures == null && p.surface.texture != null) throw new IOException(p.surface.name + ", in " + f.name + ", is not a plain surface");
            float[] c = p.pictures == null ? p.surface.colour.clone() : p.pictures.mean.clone();
            if (p.pictures != null) for (int i = 0; i < 3; i++) c[i] *= p.surface.tint[i];
            colours.put(p.surface, c);
        }
    }

    /** The threads a room is made ready on while another is played: a few, and whatever else there is to do goes first. */
    static final java.util.concurrent.ForkJoinPool QUIET = new java.util.concurrent.ForkJoinPool(Math.max(1, Runtime.getRuntime().availableProcessors() / 2), p -> {
        java.util.concurrent.ForkJoinWorkerThread t = java.util.concurrent.ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
        t.setName("room maker");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        return t;
    }, null, false);

    /** Work {@code what} out on those threads, as many of them as it takes. */
    private static <T> T quietly(java.util.concurrent.Callable<T> what) throws IOException {
        try {
            return QUIET.submit(what).get();
        } catch (InterruptedException e) {
            throw new java.io.InterruptedIOException("nobody wants that room any more");
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException("a room's light cannot be worked out", e.getCause());
        }
    }

    /** Which of the file's shapes a triangle of the room's own belongs to. */
    private int shape(int triangle) {
        int i = java.util.Arrays.binarySearch(firstTriangle, triangle);
        return i >= 0 ? i : -i - 2;
    }

    /** What a triangle of {@link #rays} is made of. */
    public Surface surface(int triangle) {
        return triangle >= triangles.length / 3 ? copies.surface(triangle) : file.shapes.get(shape(triangle)).surface;
    }

    /**
     * Corner {@code k} of a triangle of {@link #rays}: where it is, which way it faces, and how open it lies near by and all told, 0 to 255:
     * eight numbers into {@code out}.
     */
    void corner(int triangle, int k, float[] out) {
        if (triangle >= triangles.length / 3) {
            copies.corner(triangle, k, out);
            return;
        }
        int i = shape(triangle), v = triangles[triangle * 3 + k];
        System.arraycopy(places, v * 3, out, 0, 3);
        System.arraycopy(file.shapes.get(i).ways, (v - firstCorner[i]) * 3, out, 3, 3);
        out[6] = open == null ? 255 : open[v * 2] & 255;
        out[7] = open == null ? 255 : open[v * 2 + 1] & 255;
    }

    /** The colour, as light, of what a ray met: its surface's on the whole. */
    float[] colour(Bvh.Hit h) {
        Surface s = surface(h.triangle);
        float[] c = colours.get(s);
        if (c == null) c = copies.kit.colour(s);
        if (file.mood == null || s.hit != 0) return c;
        float[] t = file.mood.tint();
        return new float[]{c[0] * t[0], c[1] * t[1], c[2] * t[2]};
    }

    /** Put it on the card (the window's thread); its textures go with {@link Textures#upload}. */
    public void upload() {
        shapes.upload();
        if (copies != null) copies.upload();
        sky.upload();
        if (grass != null) grass.upload();
    }

    /** Put the soft light on the card, with what the lamps send farther than {@code q} lets them reach in it. */
    void light(Quality q) {
        if (nearer == q.nearer || light == null) return;
        nearer = q.nearer;
        for (Lamp l : lamps) l.nearer(nearer);
        if (grid != 0) glDeleteTextures(new int[]{grid, air});
        // (the shader reads red's grid, green's and blue's on top of each other: Glsl.SOFT)
        float[] all = light.all(nearer);
        int points = light.nx * light.ny * light.nz;
        FloatBuffer b = MemoryUtil.memAllocFloat(all.length);
        for (int c = 0; c < 3; c++) for (int p = 0; p < points; p++) b.put(all, p * 12 + c * 4, 4);
        grid = grid(light.nx, light.ny, light.nz * 3, GL_RGBA16F, GL_RGBA, b.flip());
        b.clear();
        air = grid(light.nx, light.ny, light.nz, GL_RGB16F, GL_RGB, b.put(light.air(nearer, file.moon == null)).flip());
        MemoryUtil.memFree(b);
    }

    private static int grid(int across, int up, int deep, int as, int of, FloatBuffer b) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glTexImage3D(GL_TEXTURE_3D, 0, as, across, up, deep, 0, of, GL_FLOAT, b);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_3D, 0);
        return id;
    }

    @Override
    public void close() {
        if (grid != 0) glDeleteTextures(new int[]{grid, air});
        grid = air = nearer = 0;
        sky.close();
        shapes.close();
        if (copies != null) copies.close();
        if (grass != null) grass.close();
    }
}
