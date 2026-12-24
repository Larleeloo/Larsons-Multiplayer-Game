package com.larsons.game.g3d.world;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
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
    /** Its triangles for rays, in its own axes; null: one of many pieces ({@link Pieces}), which nobody needs to know that of. */
    public final Bvh rays;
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
        rays = rays(f.shapes);
        // how open its corners lie, in its own folds: what is round it where it stands is the picture's business (Contact)
        shapes = Shapes.of(f.shapes, 0, RoomLight.open(f, rays, RAYS));
        if (textures != null) textures.give(shapes);
        casts = Json.bool(f.json, "casts", true);
        float r = 0;
        for (int i = 0; i < 3; i++) middle[i] = (shapes.lo[i] + shapes.hi[i]) / 2;
        for (RoomFile.Shape s : f.shapes) {
            for (int i = 0; i < s.places.length; i += 3) {
                float x = s.places[i] - middle[0], y = s.places[i + 1] - middle[1], z = s.places[i + 2] - middle[2];
                r = Math.max(r, x * x + y * y + z * z);
            }
        }
        reach = (float) Math.sqrt(r);
    }

    /** Some of {@code pieces}: {@code shapes} are among theirs, and it is theirs to put them on the card and take them off. */
    Prop(Pieces pieces, String name, Shapes shapes) {
        this.name = name;
        this.shapes = shapes;
        rays = null;
        says = pieces.says;
        casts = Json.bool(says, "casts", true);
        float r = 0;
        for (int i = 0; i < 3; i++) {
            middle[i] = (shapes.lo[i] + shapes.hi[i]) / 2;
            r += (shapes.hi[i] - middle[i]) * (shapes.hi[i] - middle[i]);
        }
        reach = (float) Math.sqrt(r);
    }

    /** Rays that say how open a corner lies: so many. */
    static final int RAYS = 16;

    /** All triangles of {@code shapes}, for rays. */
    static Bvh rays(List<RoomFile.Shape> shapes) {
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        float[] places = new float[nv];
        int[] triangles = new int[nt];
        int v = 0, t = 0;
        for (RoomFile.Shape s : shapes) {
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        return Bvh.of(places, triangles);
    }

    /** How far its farthest corner is from its own middle, metres. */
    public float reach() {
        return reach;
    }

    /** Where that middle is, in its own axes. */
    public float[] middle() {
        return middle.clone();
    }

    /** How far it reaches from one side to the other along each of its own axes, metres. */
    public float[] size() {
        float[] s = new float[3];
        for (int i = 0; i < 3; i++) s[i] = shapes.hi[i] - shapes.lo[i];
        return s;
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
