package com.larsons.game.g3d.world;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Something that can stand anywhere, any number of times - a gun, an urn, a monster: its shapes on the card and what
 * they are made of. A {@link Thing} is one of it in a room.
 */
public final class Prop implements AutoCloseable {

    public final String name;
    final Shapes shapes;
    /** How far its farthest corner is from its own middle, metres, and where that middle is. */
    final float reach;
    final float[] middle = new float[3];

    /** Whether it throws shadows: a ghost does not. */
    final boolean casts;
    /** What its file says of it beside its shapes. */
    public final Map<String, Object> says;

    /** Read {@code <folder>/<name>.shapes} and {@code .json} (any thread). */
    public static Prop load(Path folder, String name, Textures textures) throws IOException {
        RoomFile f = RoomFile.read(folder, name);
        textures.want(f);
        return new Prop(f, textures);
    }

    /** One the game puts together itself ({@link RoomFile#made}; any thread), of nothing but plain surfaces. */
    public static Prop made(RoomFile f) throws IOException {
        return new Prop(f, null);
    }

    private Prop(RoomFile f, Textures textures) throws IOException {
        name = f.name;
        says = f.json;
        // how open its corners lie, in its own folds: what is round it where it stands is the picture's business (Contact)
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : f.shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        float[] places = new float[nv];
        int[] triangles = new int[nt];
        int v = 0, t = 0;
        for (RoomFile.Shape s : f.shapes) {
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        shapes = Shapes.of(f.shapes, 0, RoomLight.open(f, Bvh.of(places, triangles), 16));
        if (textures != null) textures.give(shapes);
        casts = Json.bool(f.json, "casts", true);
        float r = 0;
        for (int i = 0; i < 3; i++) middle[i] = (shapes.lo[i] + shapes.hi[i]) / 2;
        for (int i = 0; i < places.length; i += 3) {
            float x = places[i] - middle[0], y = places[i + 1] - middle[1], z = places[i + 2] - middle[2];
            r = Math.max(r, x * x + y * y + z * z);
        }
        reach = (float) Math.sqrt(r);
    }

    /** How far its farthest corner is from its own middle, metres. */
    public float reach() {
        return reach;
    }

    /** Put its shapes on the card (the window's thread); its textures go with {@link Textures#upload}. */
    public void upload() {
        shapes.upload();
    }

    @Override
    public void close() {
        shapes.close();
    }
}
