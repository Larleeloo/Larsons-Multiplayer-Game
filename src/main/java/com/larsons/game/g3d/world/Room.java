package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.FloatBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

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
    final Map<String, Pictures> pictures = new LinkedHashMap<>();
    /** The soft light, and the shapes with how open their corners lie. */
    final RoomLight light;
    final Shapes shapes;
    /** The soft light's grid on the card. */
    int grid;

    /**
     * Read room {@code name} from {@code folder}, its textures from {@code surfaces} beneath it. {@code pack}: whether
     * the card reads packed textures ({@link WorldRenderer#packs}).
     */
    public static Room load(Path folder, String name, Quality q, boolean pack) throws IOException {
        RoomFile f = RoomFile.read(folder, name);
        Map<String, CompletableFuture<Pictures>> read = new LinkedHashMap<>();
        for (RoomFile.Shape s : f.shapes) {
            if (s.surface.texture == null) continue;
            read.computeIfAbsent(s.surface.texture, k -> CompletableFuture.supplyAsync(() -> {
                try {
                    return Pictures.read(folder.resolve("surfaces"), k, q.halvings, pack);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }));
        }
        Map<String, Pictures> pictures = new LinkedHashMap<>();
        read.forEach((k, p) -> pictures.put(k, p.join()));
        return new Room(folder, f, pictures, RoomLight.read(folder, f), null);
    }

    /**
     * Room {@code name} with its soft light worked out as carefully as {@code care} says, for {@link #keepLight} to put
     * beside it: nothing of it goes on a card.
     */
    public static Room forLight(Path folder, String name, RoomLight.Care care) throws IOException {
        RoomFile f = RoomFile.read(folder, name);
        Map<String, Pictures> pictures = new LinkedHashMap<>();
        for (Surface s : f.surfaces.values()) {
            if (s.texture != null && !pictures.containsKey(s.texture)) {
                pictures.put(s.texture, Pictures.read(folder.resolve("surfaces"), s.texture, 3, false));
            }
        }
        return new Room(folder, f, pictures, null, care);
    }

    /** Write its soft light beside it. */
    public void keepLight(Path folder) throws IOException {
        light.write(folder.resolve(file.name + ".light"));
    }

    private Room(Path folder, RoomFile f, Map<String, Pictures> pictures, RoomLight kept, RoomLight.Care care) {
        this.folder = folder;
        file = f;
        this.pictures.putAll(pictures);
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : f.shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        places = new float[nv];
        triangles = new int[nt];
        int v = 0, t = 0;
        for (RoomFile.Shape s : f.shapes) {
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        rays = Bvh.of(places, triangles);
        for (RoomFile.Lamp l : f.lamps) {
            Lamp a = new Lamp().set(l.x(), l.y(), l.z(), l.colour(), l.watts());
            a.flicker = "fire".equals(l.kind()) ? 2 : "candle".equals(l.kind()) ? 1 : 0;
            a.size = l.size() > 0 ? l.size() : l.watts() < 50 ? 0.05f : 0.13f;
            if (l.to() != null) a.toward(l.to()[0], l.to()[1], l.to()[2], Lamp.AHEAD);
            lamps.add(a);
        }
        if (kept != null) {
            light = kept;
        } else {
            long t0 = System.nanoTime();
            Map<String, float[]> colours = new LinkedHashMap<>();
            pictures.forEach((k, p) -> colours.put(k, p.mean));
            light = RoomLight.of(f, rays, places, triangles, lamps, colours, care == null ? RoomLight.Care.QUICK : care);
            System.out.printf("[world] %s: soft light worked out in %.1f s (%d x %d x %d points)%n", f.name,
                    (System.nanoTime() - t0) / 1e9, light.nx, light.ny, light.nz);
        }
        shapes = Shapes.of(f.shapes, 6, light.open);
        for (Shapes.Part p : shapes.parts) p.pictures = this.pictures.get(p.surface.texture);
    }

    /** Put it on the card (the window's thread). */
    public void upload(Quality q) {
        shapes.upload();
        for (Pictures p : pictures.values()) p.upload(q.slant);
        grid = grid(light);
    }

    /** The soft light's grid as the shader reads it ({@link Glsl#SOFT}): red's, green's and blue's on top of each other. */
    private static int grid(RoomLight l) {
        FloatBuffer b = MemoryUtil.memAllocFloat(l.grid.length);
        int points = l.nx * l.ny * l.nz;
        for (int c = 0; c < 3; c++) for (int p = 0; p < points; p++) b.put(l.grid, p * 12 + c * 4, 4);
        b.flip();
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, l.nx, l.ny, l.nz * 3, 0, GL_RGBA, GL_FLOAT, b);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_3D, 0);
        MemoryUtil.memFree(b);
        return id;
    }

    @Override
    public void close() {
        if (grid != 0) glDeleteTextures(grid);
        shapes.close();
        for (Pictures p : pictures.values()) p.close();
    }
}
