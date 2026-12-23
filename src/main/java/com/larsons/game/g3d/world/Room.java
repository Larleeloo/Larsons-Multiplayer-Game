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
    public final Bvh rays;
    /** The corners and triangles {@link #rays} was made from. */
    public final float[] places;
    public final int[] triangles;
    /** The lamps that belong to it. */
    public final List<Lamp> lamps = new ArrayList<>();
    /** What is seen where it has no roof. */
    final Sky sky;
    /**
     * The soft light (null: the game made this room itself, and the sky lights all of it alike), and the shapes with how
     * open their corners lie.
     */
    final RoomLight light;
    final Shapes shapes;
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
        return new Room(folder, f, textures, RoomLight.read(folder, f), null, 6);
    }

    /**
     * A room the game puts together itself ({@link RoomFile#made}; any thread): nothing but plain surfaces, and no soft light
     * worked out for it. It may be far larger than one that is read, so its chunks are {@code cell} metres wide.
     */
    public static Room made(RoomFile f, float cell) throws IOException {
        return new Room(null, f, null, null, null, cell);
    }

    /**
     * Room {@code name} with its soft light worked out as carefully as {@code care} says, for {@link #keepLight} to put
     * beside it: nothing of it goes on a card.
     */
    public static Room forLight(Path folder, String name, Path surfaces, RoomLight.Care care) throws IOException {
        return new Room(folder, RoomFile.read(folder, name), new Textures(surfaces, Quality.LOW, false), null, care, 6);
    }

    /** Write its soft light beside it. */
    public void keepLight(Path folder) throws IOException {
        light.write(folder.resolve(file.name + ".light"));
    }

    private Room(Path folder, RoomFile f, Textures textures, RoomLight kept, RoomLight.Care care, float cell) throws IOException {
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
        rays = Bvh.of(places, triangles);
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
            Map<String, float[]> colours = new LinkedHashMap<>();
            for (Surface s : f.surfaces.values()) {
                if (s.texture != null) colours.put(s.texture, textures.get(s.texture).mean);
                if (s.over != null) colours.put(s.over, textures.get(s.over).mean);
            }
            light = RoomLight.of(f, sky, rays, places, triangles, lamps, colours, care == null ? RoomLight.Care.QUICK : care);
            System.out.printf("[world] %s: soft light worked out in %.1f s (%d x %d x %d points)%n", f.name,
                    (System.nanoTime() - t0) / 1e9, light.nx, light.ny, light.nz);
        }
        shapes = Shapes.of(f.shapes, cell, light == null ? null : light.open);
        grass = textures == null || care != null ? null : Grass.of(this);
        if (textures != null) textures.give(shapes);
        for (Shapes.Part p : shapes.parts) {
            if (p.pictures == null && p.surface.texture != null) throw new IOException(p.surface.name + ", in " + f.name + ", is not a plain surface");
            float[] c = p.pictures == null ? p.surface.colour.clone() : p.pictures.mean.clone();
            if (p.pictures != null) for (int i = 0; i < 3; i++) c[i] *= p.surface.tint[i];
            colours.put(p.surface, c);
        }
    }

    /** Which of the file's shapes a triangle of {@link #rays} belongs to. */
    private int shape(int triangle) {
        int i = java.util.Arrays.binarySearch(firstTriangle, triangle);
        return i >= 0 ? i : -i - 2;
    }

    /** What a triangle of {@link #rays} is made of. */
    public Surface surface(int triangle) {
        return file.shapes.get(shape(triangle)).surface;
    }

    /** The way the room faces at corner {@code v} of {@code triangle}, into {@code out} from {@code o} on. */
    void way(int triangle, int v, float[] out, int o) {
        int i = shape(triangle);
        System.arraycopy(file.shapes.get(i).ways, (v - firstCorner[i]) * 3, out, o, 3);
    }

    /** The colour, as light, of what a ray met: its surface's on the whole. */
    float[] colour(Bvh.Hit h) {
        return colours.get(surface(h.triangle));
    }

    /** Put it on the card (the window's thread); its textures go with {@link Textures#upload}. */
    public void upload() {
        shapes.upload();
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
        if (grass != null) grass.close();
    }
}
