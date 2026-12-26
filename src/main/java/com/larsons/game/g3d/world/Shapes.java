package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.IntStream;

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

    /**
     * Triangles close together, and the box round them: where in the list they start and how many corners; and after them
     * simpler copies ({@link Simpler}), each as {@code off[i]} metres off at most. {@code of}: what was kept apart from the rest by
     * ({@link Cut}).
     */
    record Chunk(long of, int[] first, int[] count, float[] off, float[] lo, float[] hi) {

        /** The simplest copy that is no more than {@code most} metres off. */
        int level(float most) {
            int i = off.length - 1;
            while (i > 0 && off[i] > most) i--;
            return i;
        }
    }

    /**
     * All that is solid of what one number ({@link Chunk#of}) stands for, whatever it is made of, side by side on the card, so that its
     * depth takes one call. It has {@link Simpler#MOST} copies, each made of those copies of its chunks that are no more than {@link
     * Simpler#most} off: where each starts, how many corners it has, and how many of them, the first ones, throw shadows.
     */
    record Whole(int[] first, int[] count, int[] casts) {}

    /** Everything made of one surface. */
    static final class Part {
        final Surface surface;
        /** Its texture, and the one that lies over it in places. */
        Pictures pictures, over;
        final List<Chunk> chunks = new ArrayList<>();

        Part(Surface surface) {
            this.surface = surface;
        }
    }

    /** What triangle {@code t} of a shape is kept together with: those of one surface with the same number make one chunk. */
    private interface Cut {
        long of(RoomFile.Shape f, int t);
    }

    static final int CORNER = 32;

    final List<Part> parts = new ArrayList<>();
    /** Only of shapes that were asked for with it ({@link #pieces}); by number. */
    final Map<Long, Whole> whole = new TreeMap<>();
    final float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    int triangles;
    private ByteBuffer corners;
    private IntBuffer order;
    /** Where the next copy's own corners begin, while they are put together. */
    private int next;
    private int vao, vbo, ebo;
    /** Whose triangles these are, where they are only some of those of others ({@link #some}); null: their own. */
    private Shapes theirs;

    /**
     * The shapes {@code from}, cut into chunks {@code cell} metres wide (0: not at all). {@code open}: two bytes a
     * corner, shape after shape - how open it lies near by and all told ({@link RoomLight}) - or null.
     */
    static Shapes of(List<RoomFile.Shape> from, float cell, byte[] open) {
        return of(from, (f, t) -> cell <= 0 ? 0 : cell(f, t, cell), open, false);
    }

    /** The shapes {@code from}, in chunks that hold only what has one name: chunk {@code i} what is called {@code names.get(i)}. */
    static Shapes named(List<RoomFile.Shape> from, List<String> names, byte[] open) {
        return of(from, (f, t) -> names.indexOf(f.name), open, false);
    }

    /** ... with all of each piece side by side as well ({@link #whole}). */
    static Shapes pieces(List<RoomFile.Shape> from, List<String> names, byte[] open) {
        Map<String, Integer> numbers = new HashMap<>();
        for (int i = 0; i < names.size(); i++) numbers.put(names.get(i), i);
        return of(from, (f, t) -> numbers.get(f.name), open, true);
    }

    private static Shapes of(List<RoomFile.Shape> from, Cut cut, byte[] open, boolean together) {
        Shapes s = new Shapes();
        int nv = 0, nt = 0;
        for (RoomFile.Shape f : from) {
            nv += f.corners();
            nt += f.triangles.length / 3;
        }
        s.triangles = nt;
        s.corners = MemoryUtil.memAlloc(Math.max(1, nv) * CORNER);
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
                of[t] = cut.of(f, t);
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
        // each chunk and its simpler copies, several at once
        List<Surface> made = new ArrayList<>();
        List<Long> of = new ArrayList<>();
        List<int[]> lists = new ArrayList<>();
        by.forEach((surface, cells) -> cells.forEach((cell, some) -> {
            made.add(surface);
            of.add(cell);
            lists.add(some.size() == 1 ? some.get(0) : some.stream().flatMapToInt(IntStream::of).toArray());
        }));
        Simpler.Level[][] levels = new Simpler.Level[lists.size()][];
        IntStream.range(0, levels.length).parallel().forEach(i -> levels[i] = Simpler.of(s.corners, lists.get(i), made.get(i)));
        int all = 0, more = 0;
        for (Simpler.Level[] l : levels) for (Simpler.Level one : l) {
            all += one.triangles().length;
            more += one.own().size();
        }
        if (more > 0) {
            // the corners that only the copies have, after all the others
            ByteBuffer b = MemoryUtil.memAlloc((nv + more) * CORNER).put(s.corners);
            for (Simpler.Level[] l : levels) for (Simpler.Level one : l) for (Simpler.Own o : one.own()) {
                int to = b.position();
                b.put(to, s.corners, o.corner() * CORNER, CORNER).putInt(to + 12, o.way()).put(to + 24, s.corners, o.like() * CORNER + 24, 8).position(to + CORNER);
            }
            MemoryUtil.memFree(s.corners);
            s.corners = b.flip();
        }
        // (all of each piece once more, side by side: at most as much again for each copy)
        s.order = MemoryUtil.memAllocInt(Math.max(3, together ? all + nt * 3 * Simpler.MOST : all));
        s.next = nv;
        Part p = null;
        for (int i = 0; i < levels.length; i++) {
            if (p == null || p.surface != made.get(i)) s.parts.add(p = new Part(made.get(i)));
            p.chunks.add(s.chunk(of.get(i), levels[i]));
        }
        if (together) for (long k : new TreeSet<>(of)) s.together(k);
        s.order.flip();
        return s;
    }

    /** Lay all that is solid of number {@code of} side by side, what throws shadows first. */
    private void together(long of) {
        List<Chunk> casting = new ArrayList<>(), others = new ArrayList<>();
        for (Part p : parts) {
            if (p.surface.clear() || p.surface.sways || p.surface.fray > 0) continue;
            for (Chunk c : p.chunks) if (c.of == of) (p.surface.casts ? casting : others).add(c);
        }
        if (casting.isEmpty() && others.isEmpty()) return;
        int[] first = new int[Simpler.MOST], count = new int[Simpler.MOST], casts = new int[Simpler.MOST];
        for (int i = 0; i < Simpler.MOST; i++) {
            boolean same = i > 0;
            for (List<Chunk> l : List.of(casting, others)) for (Chunk c : l) same = same && c.level(Simpler.most(i)) == c.level(Simpler.most(i - 1));
            if (same) {
                first[i] = first[i - 1];
                count[i] = count[i - 1];
                casts[i] = casts[i - 1];
                continue;
            }
            first[i] = order.position();
            for (Chunk c : casting) again(c, c.level(Simpler.most(i)));
            casts[i] = order.position() - first[i];
            for (Chunk c : others) again(c, c.level(Simpler.most(i)));
            count[i] = order.position() - first[i];
        }
        whole.put(of, new Whole(first, count, casts));
    }

    private void again(Chunk c, int level) {
        for (int i = 0; i < c.count[level]; i++) order.put(order.get(c.first[level] + i));
    }

    /**
     * Only those chunks of these whose number ({@link Chunk#of}) is in {@code of}, as shapes that can be drawn by themselves. They are
     * where these are on the card, and are gone when these are closed: {@link #upload} and {@link #close} do nothing to them.
     */
    Shapes some(Set<Long> of) {
        Shapes s = new Shapes();
        s.theirs = this;
        for (Part p : parts) {
            Part some = new Part(p.surface);
            some.pictures = p.pictures;
            some.over = p.over;
            for (Chunk c : p.chunks) {
                if (!of.contains(c.of)) continue;
                some.chunks.add(c);
                s.triangles += c.count[0] / 3;
                s.holds(c.lo, c.hi);
            }
            if (!some.chunks.isEmpty()) s.parts.add(some);
        }
        return s;
    }

    /** The corners and their order, for {@code glBindVertexArray}; 0: they are not on the card. */
    int vao() {
        return theirs == null ? vao : theirs.vao;
    }

    private void holds(float[] a, float[] b) {
        for (int k = 0; k < 3; k++) {
            lo[k] = Math.min(lo[k], a[k]);
            hi[k] = Math.max(hi[k], b[k]);
        }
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

    private Chunk chunk(long of, Simpler.Level[] levels) {
        float[] a = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, b = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (int i : levels[0].triangles()) {
            for (int k = 0; k < 3; k++) {
                float x = corners.getFloat(i * CORNER + k * 4);
                a[k] = Math.min(a[k], x);
                b[k] = Math.max(b[k], x);
            }
        }
        holds(a, b);
        int[] first = new int[levels.length], count = new int[levels.length];
        float[] off = new float[levels.length];
        for (int i = 0; i < levels.length; i++) {
            first[i] = order.position();
            count[i] = levels[i].triangles().length;
            off[i] = levels[i].off();
            for (int v : levels[i].triangles()) order.put(v < 0 ? next - 1 - v : v);
            next += levels[i].own().size();
        }
        return new Chunk(of, first, count, off, a, b);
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
