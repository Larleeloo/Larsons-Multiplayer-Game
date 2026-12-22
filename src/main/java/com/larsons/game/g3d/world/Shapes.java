package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Triangles on the card, sorted by what they are made of and cut into chunks by where they are, so that what is out of
 * sight is skipped and what is left goes down in a few calls: a room's walls and floor, or a thing that moves.
 *
 * <p>Put together on any thread ({@link #of}) and sent to the card on the window's ({@link #upload}). A corner takes 32
 * bytes: its place, the way it faces, where on the texture, its marks (the part's own number, cut edge, rim, spare) and
 * how open it lies ({@link RoomLight}: within half a metre, and all told).
 */
final class Shapes implements AutoCloseable {

    /** Triangles close together: where in the list they start and how many corners, and the box round them. */
    record Chunk(int first, int count, float[] lo, float[] hi) {}

    /** Everything made of one surface. */
    static final class Part {
        final Surface surface;
        Pictures pictures;
        final List<Chunk> chunks = new ArrayList<>();

        Part(Surface surface) {
            this.surface = surface;
        }
    }

    static final int CORNER = 32;

    final List<Part> parts = new ArrayList<>();
    final float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    int triangles;
    private ByteBuffer corners;
    private IntBuffer order;
    int vao;
    private int vbo, ebo;

    /**
     * The shapes {@code from}, cut into chunks {@code cell} metres wide (0: not at all). {@code open}: two bytes a
     * corner, shape after shape - how open it lies near by and all told ({@link RoomLight}) - or null.
     */
    static Shapes of(List<RoomFile.Shape> from, float cell, byte[] open) {
        Shapes s = new Shapes();
        int nv = 0, nt = 0;
        for (RoomFile.Shape f : from) {
            nv += f.corners();
            nt += f.triangles.length / 3;
        }
        s.triangles = nt;
        s.corners = MemoryUtil.memAlloc(Math.max(1, nv) * CORNER);
        s.order = MemoryUtil.memAllocInt(Math.max(1, nt) * 3);
        // corners one shape after the other, as they are
        int[] base = new int[from.size()];
        int at = 0;
        for (int i = 0; i < from.size(); i++) {
            RoomFile.Shape f = from.get(i);
            base[i] = at;
            for (int v = 0; v < f.corners(); v++) corner(s.corners, f, v, open, at + v);
            at += f.corners();
        }
        s.corners.flip();
        // triangles by surface, then by chunk
        Map<Surface, TreeMap<Long, List<int[]>>> by = new LinkedHashMap<>();
        for (int i = 0; i < from.size(); i++) {
            RoomFile.Shape f = from.get(i);
            TreeMap<Long, List<int[]>> cells = by.computeIfAbsent(f.surface, k -> new TreeMap<>());
            Map<Long, int[]> count = new LinkedHashMap<>();
            int n = f.triangles.length / 3;
            long[] of = new long[n];
            for (int t = 0; t < n; t++) {
                of[t] = cell <= 0 ? 0 : cell(f, t, cell);
                count.computeIfAbsent(of[t], k -> new int[1])[0] += 3;
            }
            Map<Long, int[]> lists = new LinkedHashMap<>();
            count.forEach((k, c) -> {
                int[] l = new int[c[0]];
                lists.put(k, l);
                cells.computeIfAbsent(k, q -> new ArrayList<>()).add(l);
                c[0] = 0;
            });
            for (int t = 0; t < n; t++) {
                int[] l = lists.get(of[t]), c = count.get(of[t]);
                for (int k = 0; k < 3; k++) l[c[0]++] = base[i] + f.triangles[t * 3 + k];
            }
        }
        by.forEach((surface, cells) -> {
            Part p = new Part(surface);
            cells.values().forEach(lists -> {
                int first = s.order.position();
                for (int[] l : lists) s.order.put(l);
                p.chunks.add(s.chunk(first, s.order.position() - first));
            });
            s.parts.add(p);
        });
        s.order.flip();
        return s;
    }

    private static long cell(RoomFile.Shape f, int t, float cell) {
        float x = 0, z = 0;
        for (int k = 0; k < 3; k++) {
            int v = f.triangles[t * 3 + k] * 3;
            x += f.places[v] / 3;
            z += f.places[v + 2] / 3;
        }
        return (long) Math.floor(z / cell) * 100_000 + (long) Math.floor(x / cell) + 50_000;
    }

    private Chunk chunk(int first, int count) {
        float[] a = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, b = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i = first; i < first + count; i++) {
            int v = order.get(i) * CORNER;
            for (int k = 0; k < 3; k++) {
                float x = corners.getFloat(v + k * 4);
                a[k] = Math.min(a[k], x);
                b[k] = Math.max(b[k], x);
            }
        }
        for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], a[k]);
            hi[k] = Math.max(hi[k], b[k]);
        }
        return new Chunk(first, count, a, b);
    }

    private static void corner(ByteBuffer b, RoomFile.Shape f, int v, byte[] open, int o) {
        b.putFloat(f.places[v * 3]).putFloat(f.places[v * 3 + 1]).putFloat(f.places[v * 3 + 2]);
        b.putInt(way(f.ways[v * 3], f.ways[v * 3 + 1], f.ways[v * 3 + 2]));
        b.putFloat(f.uvs[v * 2]).putFloat(f.uvs[v * 2 + 1]);
        for (int k = 0; k < 4; k++) b.put((byte) Math.round(f.marks[v * 4 + k] * 255));
        b.put(open == null ? (byte) 255 : open[o * 2]).put(open == null ? (byte) 255 : open[o * 2 + 1]).put((byte) 0).put((byte) 0);
    }

    /** A direction in four bytes: ten bits an axis. */
    static int way(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z), k = l < 1e-9f ? 0 : 511 / l;
        return Math.round(x * k) & 1023 | (Math.round(y * k) & 1023) << 10 | (Math.round(z * k) & 1023) << 20;
    }

    /** To the card (the window's thread). */
    void upload() {
        if (corners == null) return;
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        ebo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, corners, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, order, GL_STATIC_DRAW);
        layout();
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(corners);
        MemoryUtil.memFree(order);
        corners = null;
        order = null;
    }

    /** Where a corner's parts are, for the bound arrays ({@link WorldShaders#CORNERS} reads them). */
    static void layout() {
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, CORNER, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 4, GL_INT_2_10_10_10_REV, true, CORNER, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 2, GL_FLOAT, false, CORNER, 16);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 4, GL_UNSIGNED_BYTE, true, CORNER, 24);
        glEnableVertexAttribArray(4);
        glVertexAttribPointer(4, 4, GL_UNSIGNED_BYTE, true, CORNER, 28);
    }

    @Override
    public void close() {
        if (corners != null) {
            MemoryUtil.memFree(corners);
            MemoryUtil.memFree(order);
            corners = null;
        }
        if (vao != 0) {
            glDeleteVertexArrays(vao);
            glDeleteBuffers(vbo);
            glDeleteBuffers(ebo);
            vao = 0;
        }
    }
}
