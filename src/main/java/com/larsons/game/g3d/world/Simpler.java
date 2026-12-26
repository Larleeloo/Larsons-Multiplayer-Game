package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.lwjgl.util.meshoptimizer.MeshOptimizer.*;

/**
 * Simpler copies of what is far away. A gravestone a hundred steps off is a few pixels high, and nobody can tell its
 * five hundred triangles from fifty: so every piece of a room, and every thing, has copies of itself of which each is so
 * many centimetres off at most, and {@link WorldRenderer} draws the simplest that cannot be told from the original where
 * it stands. They share the corners of the original, all but a few, and are made as a room loads (by meshoptimizer), several at once.
 */
final class Simpler {

    private Simpler() {}

    /**
     * One copy: its triangles (three corners each), and how far off it is at most, metres. Some of its corners may be its own ({@link
     * Relit}): corner {@code -1 - i} is as {@code own.get(i)} says.
     */
    record Level(int[] triangles, float off, List<Own> own) {
        Level(int[] triangles, float off) {
            this(triangles, off, List.of());
        }
    }

    /** A corner where {@code corner} is, that looks {@code way} ({@link Shapes#way}) and has the marks of corner {@code like}, and lies as open. */
    record Own(int corner, int way, int like) {}

    /** How far off each copy may be, metres; how many a piece has at most, itself counted. */
    private static final float[] OFF = {0.008f, 0.03f, 0.10f, 0.35f};
    static final int MOST = OFF.length + 1;

    /** How far off copy {@code i} of anything may be, metres. */
    static float most(int i) {
        return i == 0 ? 0 : OFF[i - 1];
    }

    /** Fewer triangles than this are not worth a copy; a copy is only worth it when it saves this much of the one before. */
    private static final int FEW = 90;
    private static final float SAVES = 0.7f;

    /**
     * The original first (its triangles put in the order that is quickest to draw), then ever simpler ones. {@code corners}:
     * as {@link Shapes} lays them out, with {@code triangles} pointing at them.
     */
    static Level[] of(ByteBuffer corners, int[] triangles, Surface surface) {
        if (surface.sways) {
            // blades of grass, three triangles each: fewer of them
            return new Level[]{new Level(triangles, 0), new Level(blades(triangles, 2), 0.010f), new Level(blades(triangles, 4), 0.022f)};
        }
        Level[] all = of((v, k) -> corners.getFloat(v * Shapes.CORNER + k * 4), triangles);
        if (all.length > 1) {
            Relit r = new Relit(corners, triangles);
            for (int i = 1; i < all.length; i++) all[i] = r.of(all[i]);
        }
        return all;
    }

    /** Where a corner is, along one of the three axes. */
    interface Places {
        float at(int corner, int axis);
    }

    /** The same for any triangles, whose corners are where {@code places} says. */
    static Level[] of(Places places, int[] triangles) {
        List<Level> out = new ArrayList<>();
        // only the corners it has, numbered from 0
        int[] own = Arrays.stream(triangles).distinct().sorted().toArray();
        int n = triangles.length;
        FloatBuffer at = MemoryUtil.memAllocFloat(own.length * 3);
        IntBuffer from = MemoryUtil.memAllocInt(n), to = MemoryUtil.memAllocInt(n), was = MemoryUtil.memAllocInt(n);
        FloatBuffer off = MemoryUtil.memAllocFloat(1);
        try {
            for (int v : own) for (int k = 0; k < 3; k++) at.put(places.at(v, k));
            at.flip();
            for (int i = 0; i < n; i++) from.put(i, Arrays.binarySearch(own, triangles[i]));
            meshopt_optimizeVertexCache(was, from, own.length);
            out.add(new Level(back(was, n, own), 0));
            float scale = meshopt_simplifyScale(at, own.length, 12);
            int before = n;
            for (float most : OFF) {
                if (before <= FEW * 3 || scale <= 0) break;
                int m = (int) meshopt_simplify(to, was, at, own.length, 12, 0, most / scale, meshopt_SimplifyLockBorder, off);
                float is = off.get(0) * scale;
                if (m > before * SAVES && most > 0.05f) {
                    // (what is all edges it leaves alone: seen from so far, the corners may simply run together)
                    m = (int) meshopt_simplifySloppy(to, was, at, own.length, 12, 0, most * 0.6f / scale, off);
                    is = off.get(0) * scale;
                }
                if (m == 0 || m > before * SAVES) continue;
                IntBuffer some = to.slice(0, m), sorted = from.slice(0, m);
                meshopt_optimizeVertexCache(sorted, some, own.length);
                out.add(new Level(back(sorted, m, own), Math.max(is, most * 0.5f)));
                before = m;
            }
        } finally {
            MemoryUtil.memFree(at);
            MemoryUtil.memFree(from);
            MemoryUtil.memFree(to);
            MemoryUtil.memFree(was);
            MemoryUtil.memFree(off);
        }
        return out.toArray(new Level[0]);
    }

    private static int[] back(IntBuffer b, int n, int[] own) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = own[b.get(i)];
        return out;
    }

    private static int[] blades(int[] t, int every) {
        int n = t.length / 9 / every;
        int[] out = new int[n * 9];
        for (int i = 0; i < n; i++) System.arraycopy(t, i * every * 9, out, i * 9, 9);
        return out;
    }
}
