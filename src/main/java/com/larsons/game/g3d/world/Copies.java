package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Which pieces of a {@link Kit} stand where in a room: a thousand coffins, columns and walls that each lie on the card once and are
 * drawn as often as they are in sight, each in its own place, with its stones in shades of their own ({@link #GLSL}). A copy takes 64
 * bytes instead of its hundred thousand.
 *
 * <p>For every picture that is taken of them - the camera's, a lamp's - the list of those in it goes to the card first ({@link #look},
 * {@link #near}), sorted by piece and by how simple a copy of it will do from there; then each piece takes one call however often it is seen.
 * That list holds until the next one is made.
 *
 * <p>For rays the room's own triangles come first and then every copy's: triangle {@code i} of a copy is number {@code first[copy] + i}.
 */
public final class Copies implements Rays, AutoCloseable {

    /**
     * One of them: which piece; the three rows of the matrix that puts it there, four numbers each; what is added to the numbers its
     * parts take their shades from (0 to 1); and how much of the light all round gets to where it stands (1: all).
     */
    public record Copy(String piece, float[] rows, float shade, float open) {}

    private static final int LEVELS = Simpler.MOST, LIST = 1 << 18;

    final Kit kit;
    /** The room's own triangles, first in line for rays (null: it has none), and how many they are. */
    private final Bvh own;
    private final int owns;
    /** How many copies there are; of which piece each is; its box; and its first triangle's number. */
    final int count;
    private final int[] piece;
    private final float[] box;
    private final int[] first;
    /** Its rows, shade and all, sixteen numbers each, as the card has them; and the way back from the room to the piece, twelve each. */
    private final float[] rows, back;
    /** The box round all of them. */
    final float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
    /** Squares of the room: those in one follow each other. Where each starts, and the box round it. */
    private final int[] squares;
    private final float[] squareBox;
    private final Boxes tree;

    // what is in the picture being taken: how many of each piece's each copy, and where they start in the list
    private final int[] many, starts, seen, key;
    private int seenCount, base, drawn;
    private int placesBuffer, placesTexture, listBuffer, listTexture, listSize, listEnd;
    private IntBuffer list;

    /** {@code all} of {@code kit} in squares {@code cell} metres wide, with the room's {@code own} triangles (null: none). */
    Copies(Kit kit, List<Copy> all, float cell, Bvh own) throws IOException {
        this.kit = kit;
        this.own = own;
        owns = own == null ? 0 : own.size();
        count = all.size();
        Integer[] order = new Integer[count];
        long[] square = new long[count];
        for (int i = 0; i < count; i++) {
            order[i] = i;
            float[] r = all.get(i).rows;
            square[i] = (long) Math.floor(r[11] / cell) * 100_000 + (long) Math.floor(r[3] / cell);
        }
        Arrays.sort(order, (a, b) -> Long.compare(square[a], square[b]));
        piece = new int[count];
        box = new float[count * 6];
        first = new int[count];
        rows = new float[count * 16];
        back = new float[count * 12];
        long next = owns;
        int n = 0;
        int[] at = new int[count + 1];
        for (int i = 0; i < count; i++) {
            Copy c = all.get(order[i]);
            Kit.Piece p = kit.get(c.piece);
            if (p == null) throw new IOException("the kit has no piece called " + c.piece);
            piece[i] = p.number;
            first[i] = (int) next;
            next += p.triangles();
            if (next > Integer.MAX_VALUE) throw new IOException("a room of too many triangles");
            System.arraycopy(c.rows, 0, rows, i * 16, 12);
            rows[i * 16 + 12] = c.shade;
            rows[i * 16 + 13] = c.open;
            invert(c.rows, back, i * 12);
            for (int a = 0; a < 3; a++) {
                float mid = c.rows[a * 4 + 3], reach = 0;
                for (int k = 0; k < 3; k++) {
                    mid += c.rows[a * 4 + k] * (p.lo[k] + p.hi[k]) / 2;
                    reach += Math.abs(c.rows[a * 4 + k]) * (p.hi[k] - p.lo[k]) / 2;
                }
                box[i * 6 + a] = mid - reach;
                box[i * 6 + 3 + a] = mid + reach;
                lo[a] = Math.min(lo[a], mid - reach);
                hi[a] = Math.max(hi[a], mid + reach);
            }
            if (i == 0 || square[order[i]] != square[order[i - 1]]) at[n++] = i;
        }
        at[n] = count;
        squares = Arrays.copyOf(at, n + 1);
        squareBox = new float[n * 6];
        for (int s = 0; s < n; s++) {
            Arrays.fill(squareBox, s * 6, s * 6 + 3, Float.MAX_VALUE);
            Arrays.fill(squareBox, s * 6 + 3, s * 6 + 6, -Float.MAX_VALUE);
            for (int i = squares[s]; i < squares[s + 1]; i++) {
                for (int a = 0; a < 3; a++) {
                    squareBox[s * 6 + a] = Math.min(squareBox[s * 6 + a], box[i * 6 + a]);
                    squareBox[s * 6 + 3 + a] = Math.max(squareBox[s * 6 + 3 + a], box[i * 6 + 3 + a]);
                }
            }
        }
        tree = new Boxes(box, count);
        many = new int[kit.size() * LEVELS];
        starts = new int[kit.size() * LEVELS];
        seen = new int[count];
        key = new int[count];
    }

    /** The way back of what {@code m} does: rows, four numbers each. */
    private static void invert(float[] m, float[] out, int o) {
        double a = m[0], b = m[1], c = m[2], d = m[4], e = m[5], f = m[6], g = m[8], h = m[9], i = m[10];
        double x = e * i - f * h, y = f * g - d * i, z = d * h - e * g, det = a * x + b * y + c * z, k = det == 0 ? 0 : 1 / det;
        double[] r = {x * k, (c * h - b * i) * k, (b * f - c * e) * k, y * k, (a * i - c * g) * k, (c * d - a * f) * k, z * k, (b * g - a * h) * k, (a * e - b * d) * k};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) out[o + row * 4 + col] = (float) r[row * 3 + col];
            out[o + row * 4 + 3] = (float) -(r[row * 3] * m[3] + r[row * 3 + 1] * m[7] + r[row * 3 + 2] * m[11]);
        }
    }

    // ------------------------------------------------------------------------------------------------ what a triangle's number stands for

    /** Whose triangle number {@code triangle} is; less than 0: the room's own. */
    private int copy(int triangle) {
        if (triangle < owns) return -1;
        int i = Arrays.binarySearch(first, triangle);
        // (a piece without triangles, that begins where the next one does, has none that could be asked for)
        return i >= 0 ? i : -i - 2;
    }

    Surface surface(int triangle) {
        int c = copy(triangle);
        return kit.get(piece[c]).surface(triangle - first[c]);
    }

    /** Corner {@code k} of {@code triangle} as it stands in the room: {@link Kit.Piece#corner}. */
    void corner(int triangle, int k, float[] out) {
        int c = copy(triangle), o = c * 12, r = c * 16;
        kit.get(piece[c]).corner(triangle - first[c], k, out);
        float x = out[0], y = out[1], z = out[2], nx = out[3], ny = out[4], nz = out[5];
        for (int a = 0; a < 3; a++) {
            out[a] = rows[r + a * 4] * x + rows[r + a * 4 + 1] * y + rows[r + a * 4 + 2] * z + rows[r + a * 4 + 3];
            out[3 + a] = back[o + a] * nx + back[o + 4 + a] * ny + back[o + 8 + a] * nz;
        }
        out[7] *= rows[r + 13];
    }

    // ------------------------------------------------------------------------------------------------ rays

    @Override
    public boolean hit(float ox, float oy, float oz, float dx, float dy, float dz, float max, Bvh.Hit h) {
        boolean any = own != null && own.hit(ox, oy, oz, dx, dy, dz, max, h);
        float best = any ? h.t : max;
        int[] stack = new int[64];
        int top = tree.first(stack);
        int met = -1;
        while (top > 0) {
            int node = stack[--top];
            if (!tree.meets(node, ox, oy, oz, dx, dy, dz, best)) continue;
            if (!tree.leaf(node)) {
                top = tree.open(node, stack, top, dx, dy, dz);
                continue;
            }
            for (int i = tree.from(node), n = i + tree.count(node); i < n; i++) {
                int c = tree.item(i);
                if (!Boxes.meets(box, c * 6, ox, oy, oz, dx, dy, dz, best) || !into(c, ox, oy, oz, dx, dy, dz, best, h, false)) continue;
                best = h.t;
                met = c;
                any = true;
                h.triangle += first[c];
            }
        }
        if (met >= 0) out(met, h);
        return any;
    }

    @Override
    public boolean blocked(float ox, float oy, float oz, float dx, float dy, float dz, float max, Bvh.Hit h) {
        if (own != null && own.blocked(ox, oy, oz, dx, dy, dz, max, h)) return true;
        int[] stack = new int[64];
        int top = tree.first(stack);
        while (top > 0) {
            int node = stack[--top];
            if (!tree.meets(node, ox, oy, oz, dx, dy, dz, max)) continue;
            if (!tree.leaf(node)) {
                top = tree.open(node, stack, top, dx, dy, dz);
                continue;
            }
            for (int i = tree.from(node), n = i + tree.count(node); i < n; i++) {
                int c = tree.item(i);
                if (Boxes.meets(box, c * 6, ox, oy, oz, dx, dy, dz, max) && into(c, ox, oy, oz, dx, dy, dz, max, h, true)) return true;
            }
        }
        return false;
    }

    /** The same ray in copy {@code c}'s own axes: it goes as far there for each metre here, so that how far off it meets something is the same. */
    private boolean into(int c, float ox, float oy, float oz, float dx, float dy, float dz, float max, Bvh.Hit h, boolean any) {
        float[] m = back;
        int o = c * 12;
        float x = m[o] * ox + m[o + 1] * oy + m[o + 2] * oz + m[o + 3], y = m[o + 4] * ox + m[o + 5] * oy + m[o + 6] * oz + m[o + 7],
                z = m[o + 8] * ox + m[o + 9] * oy + m[o + 10] * oz + m[o + 11];
        float vx = m[o] * dx + m[o + 1] * dy + m[o + 2] * dz, vy = m[o + 4] * dx + m[o + 5] * dy + m[o + 6] * dz, vz = m[o + 8] * dx + m[o + 9] * dy + m[o + 10] * dz;
        Bvh rays = kit.get(piece[c]).rays;
        return any ? rays.blocked(x, y, z, vx, vy, vz, max, h) : rays.hit(x, y, z, vx, vy, vz, max, h);
    }

    /** Which way what was met faces: from copy {@code c}'s own axes into the room's. */
    private void out(int c, Bvh.Hit h) {
        int o = c * 12;
        float x = back[o] * h.nx + back[o + 4] * h.ny + back[o + 8] * h.nz, y = back[o + 1] * h.nx + back[o + 5] * h.ny + back[o + 9] * h.nz,
                z = back[o + 2] * h.nx + back[o + 6] * h.ny + back[o + 10] * h.nz;
        float l = (float) Math.sqrt(x * x + y * y + z * z), k = l > 0 ? 1 / l : 0;
        h.nx = x * k;
        h.ny = y * k;
        h.nz = z * k;
    }

    @Override
    public void within(float[] a, float[] b, IntConsumer each) {
        if (own != null) own.within(a, b, each);
        int[] stack = new int[64];
        int top = tree.first(stack);
        while (top > 0) {
            int node = stack[--top];
            if (!tree.touches(node, a, b)) continue;
            if (!tree.leaf(node)) {
                top = tree.open(node, stack, top, 1, 1, 1);
                continue;
            }
            for (int i = tree.from(node), n = i + tree.count(node); i < n; i++) {
                int c = tree.item(i);
                if (!Boxes.touches(box, c * 6, a, b)) continue;
                // (the box round the box, in the piece's own axes)
                float[] lo = new float[3], hi = new float[3];
                for (int k = 0; k < 3; k++) {
                    int o = c * 12 + k * 4;
                    float mid = back[o + 3], reach = 0;
                    for (int j = 0; j < 3; j++) {
                        mid += back[o + j] * (a[j] + b[j]) / 2;
                        reach += Math.abs(back[o + j]) * (b[j] - a[j]) / 2;
                    }
                    lo[k] = mid - reach;
                    hi[k] = mid + reach;
                }
                int from = first[c];
                kit.get(piece[c]).rays.within(lo, hi, t -> each.accept(from + t));
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ on the card

    /** How a corner gets to its copy's place, for programs made with {@code COPIES}. */
    static final String GLSL = """
            uniform samplerBuffer uCopies;      // four times four numbers a copy: the rows of its matrix; its shade, how open it stands
            uniform isamplerBuffer uWhich;      // which of them are in the picture
            uniform int uFirst;                 // where in that list this piece's begin
            mat4 stands(out vec4 own) {
                int o = texelFetch(uWhich, uFirst + gl_InstanceID).r * 4;
                own = texelFetch(uCopies, o + 3);
                return transpose(mat4(texelFetch(uCopies, o), texelFetch(uCopies, o + 1), texelFetch(uCopies, o + 2), vec4(0.0, 0.0, 0.0, 1.0)));
            }
            """;
    static final int COPIES = Glsl.MORPHS, WHICH = Glsl.PICTURE;

    /** To the card (the window's thread). */
    void upload() {
        FloatBuffer b = MemoryUtil.memAllocFloat(Math.max(16, rows.length)).put(rows);
        placesBuffer = glGenBuffers();
        glBindBuffer(GL_TEXTURE_BUFFER, placesBuffer);
        glBufferData(GL_TEXTURE_BUFFER, b.clear(), GL_STATIC_DRAW);
        MemoryUtil.memFree(b);
        placesTexture = glGenTextures();
        glBindTexture(GL_TEXTURE_BUFFER, placesTexture);
        glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, placesBuffer);
        listSize = Math.max(LIST, count * 4);
        listBuffer = glGenBuffers();
        glBindBuffer(GL_TEXTURE_BUFFER, listBuffer);
        glBufferData(GL_TEXTURE_BUFFER, listSize * 4L, GL_STREAM_DRAW);
        listTexture = glGenTextures();
        glBindTexture(GL_TEXTURE_BUFFER, listTexture);
        glTexBuffer(GL_TEXTURE_BUFFER, GL_R32I, listBuffer);
        glBindTexture(GL_TEXTURE_BUFFER, 0);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
        list = MemoryUtil.memAllocInt(Math.max(1, count));
    }

    /**
     * List those the camera at {@code eye} sees through {@code planes}; {@code shows}: how far off a shape may be, a metre away, without
     * its showing. What is smaller than that is left out.
     */
    void look(float[] planes, float[] eye, float shows) {
        list(planes, eye, 1e9f, 0, shows, 2.5f);
    }

    /** ... those no farther than {@code reach} from {@code at}, for shadows; a copy may be {@code off} metres off, and so much more for each metre it is away. */
    void near(float[] planes, float[] at, float reach, float off, float more) {
        list(planes, at, reach, off, more, 1);
    }

    private void list(float[] planes, float[] eye, float reach, float off, float more, float tiny) {
        Arrays.fill(many, 0);
        int n = 0;
        float far = reach * reach;
        for (int s = 0; s < squares.length - 1; s++) {
            if (off(squareBox, s * 6, eye) > far || !sees(planes, squareBox, s * 6)) continue;
            for (int i = squares[s]; i < squares[s + 1]; i++) {
                int b = i * 6;
                float d = off(box, b, eye);
                if (d > far || !sees(planes, box, b)) continue;
                float most = off + (float) Math.sqrt(d) * more, wide = Math.max(box[b + 3] - box[b], Math.max(box[b + 4] - box[b + 1], box[b + 5] - box[b + 2]));
                if (wide < most * tiny) continue;
                int k = piece[i] * LEVELS + kit.get(piece[i]).level(most);
                many[k]++;
                key[n] = k;
                seen[n++] = i;
            }
        }
        seenCount = n;
        int sum = 0;
        for (int k = 0; k < many.length; k++) {
            starts[k] = sum;
            sum += many[k];
        }
        for (int i = 0; i < n; i++) list.put(starts[key[i]]++, seen[i]);
        for (int k = 0; k < many.length; k++) starts[k] -= many[k];
        glBindBuffer(GL_TEXTURE_BUFFER, listBuffer);
        if (listEnd + n > listSize) {
            // (a fresh one: the card may still be reading the last)
            glBufferData(GL_TEXTURE_BUFFER, listSize * 4L, GL_STREAM_DRAW);
            listEnd = 0;
        }
        base = listEnd;
        listEnd += n;
        if (n > 0) glBufferSubData(GL_TEXTURE_BUFFER, base * 4L, list.limit(n).position(0));
        list.clear();
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /** Whether there is anything in the list. */
    boolean any() {
        return seenCount > 0;
    }

    /** Everything ready for the {@code draw}s, whose program is in use. */
    void bind() {
        Glsl.bind(COPIES, GL_TEXTURE_BUFFER, placesTexture);
        Glsl.bind(WHICH, GL_TEXTURE_BUFFER, listTexture);
        glBindVertexArray(kit.shapes.vao());
        drawn = 0;
    }

    /** The depth of all that is solid of those in the list with {@code to}, or ({@code casting}) of what throws shadows: how many triangles. */
    int depths(Shader to, boolean casting) {
        for (int p = 0; p < kit.size(); p++) {
            Shapes.Whole w = kit.get(p).whole;
            if (w == null) continue;
            for (int l = 0; l < LEVELS; l++) draw(to, p * LEVELS + l, w.first()[l], casting ? w.casts()[l] : w.count()[l]);
        }
        return drawn;
    }

    /** Whether any of {@code p}, one of the kit's surfaces, is in the list. */
    boolean any(Shapes.Part p) {
        for (Shapes.Chunk c : p.chunks) for (int l = 0, k = (int) c.of() * LEVELS; l < LEVELS; l++) if (many[k + l] > 0) return true;
        return false;
    }

    /** All of {@code p} in the list with {@code to}, which is told ({@code uOff}) how far off each copy may lie if {@code tell}: how many triangles so far. */
    int draw(Shader to, Shapes.Part p, boolean tell) {
        for (int l = 0; l < LEVELS; l++) {
            float off = -1;
            for (Shapes.Chunk c : p.chunks) {
                int k = (int) c.of() * LEVELS + l;
                if (many[k] == 0) continue;
                int i = c.level(Simpler.most(l));
                if (tell && c.off()[i] > off) to.set("uOff", off = c.off()[i]);
                draw(to, k, c.first()[i], c.count()[i]);
            }
        }
        return drawn;
    }

    private void draw(Shader to, int k, int from, int corners) {
        if (many[k] == 0 || corners == 0) return;
        to.set("uFirst", base + starts[k]);
        glDrawElementsInstanced(GL_TRIANGLES, corners, GL_UNSIGNED_INT, from * 4L, many[k]);
        drawn += corners / 3 * many[k];
    }

    /** How far {@code at} is from the box at {@code o} of {@code b}, squared. */
    private static float off(float[] b, int o, float[] at) {
        float x = Math.max(0, Math.max(b[o] - at[0], at[0] - b[o + 3])), y = Math.max(0, Math.max(b[o + 1] - at[1], at[1] - b[o + 4])),
                z = Math.max(0, Math.max(b[o + 2] - at[2], at[2] - b[o + 5]));
        return x * x + y * y + z * z;
    }

    private static boolean sees(float[] p, float[] b, int o) {
        for (int i = 0; i < 24; i += 4) {
            float x = p[i] > 0 ? b[o + 3] : b[o], y = p[i + 1] > 0 ? b[o + 4] : b[o + 1], z = p[i + 2] > 0 ? b[o + 5] : b[o + 2];
            if (p[i] * x + p[i + 1] * y + p[i + 2] * z + p[i + 3] < 0) return false;
        }
        return true;
    }

    @Override
    public void close() {
        if (placesBuffer == 0) return;
        glDeleteTextures(new int[]{placesTexture, listTexture});
        glDeleteBuffers(new int[]{placesBuffer, listBuffer});
        MemoryUtil.memFree(list);
        placesBuffer = 0;
    }

    /** Boxes within boxes round a list of boxes, for rays: a leaf holds a few of them. */
    private static final class Boxes {

        private static final int LEAF = 4;

        private final int[] items;
        /** Per node: its box; and its first item and how many (a leaf), or its two children, the second of which is right after all of the first's. */
        private float[] box = new float[64 * 6];
        private int[] from = new int[64], many = new int[64], second = new int[64], axis = new int[64];
        private int nodes;

        Boxes(float[] of, int count) {
            items = new int[count];
            for (int i = 0; i < count; i++) items[i] = i;
            if (count > 0) node(of, 0, count);
        }

        private int node(float[] of, int start, int n) {
            int me = nodes++;
            if (me == from.length) {
                box = Arrays.copyOf(box, box.length * 2);
                from = Arrays.copyOf(from, me * 2);
                many = Arrays.copyOf(many, me * 2);
                second = Arrays.copyOf(second, me * 2);
                axis = Arrays.copyOf(axis, me * 2);
            }
            float[] lo = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, hi = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE}, cl = lo.clone(), ch = hi.clone();
            for (int i = start; i < start + n; i++) {
                for (int a = 0; a < 3; a++) {
                    float l = of[items[i] * 6 + a], h = of[items[i] * 6 + 3 + a];
                    lo[a] = Math.min(lo[a], l);
                    hi[a] = Math.max(hi[a], h);
                    cl[a] = Math.min(cl[a], l + h);
                    ch[a] = Math.max(ch[a], l + h);
                }
            }
            System.arraycopy(lo, 0, box, me * 6, 3);
            System.arraycopy(hi, 0, box, me * 6 + 3, 3);
            int a = ch[0] - cl[0] >= Math.max(ch[1] - cl[1], ch[2] - cl[2]) ? 0 : ch[1] - cl[1] >= ch[2] - cl[2] ? 1 : 2;
            if (n <= LEAF || ch[a] - cl[a] <= 0) {
                from[me] = start;
                many[me] = n;
                return me;
            }
            // half of them to each side, by their middles
            Integer[] some = new Integer[n];
            for (int i = 0; i < n; i++) some[i] = items[start + i];
            Arrays.sort(some, (p, q) -> Float.compare(of[p * 6 + a] + of[p * 6 + 3 + a], of[q * 6 + a] + of[q * 6 + 3 + a]));
            for (int i = 0; i < n; i++) items[start + i] = some[i];
            axis[me] = a;
            node(of, start, n / 2);
            int next = node(of, start + n / 2, n - n / 2);
            second[me] = next;
            return me;
        }

        /** Begin with all of it: how many there are on the {@code stack} now. */
        int first(int[] stack) {
            stack[0] = 0;
            return nodes == 0 ? 0 : 1;
        }

        boolean leaf(int node) {
            return many[node] > 0;
        }

        int from(int node) {
            return from[node];
        }

        int count(int node) {
            return many[node];
        }

        int item(int i) {
            return items[i];
        }

        /** Its two children onto the {@code stack}, the one a ray that goes this way meets first on top. */
        int open(int node, int[] stack, int top, float dx, float dy, float dz) {
            boolean up = (axis[node] == 0 ? dx : axis[node] == 1 ? dy : dz) >= 0;
            stack[top++] = up ? second[node] : node + 1;
            stack[top++] = up ? node + 1 : second[node];
            return top;
        }

        boolean meets(int node, float ox, float oy, float oz, float dx, float dy, float dz, float max) {
            return meets(box, node * 6, ox, oy, oz, dx, dy, dz, max);
        }

        boolean touches(int node, float[] lo, float[] hi) {
            return touches(box, node * 6, lo, hi);
        }

        /** Whether a ray meets a box before it has gone {@code max} metres. */
        static boolean meets(float[] b, int o, float ox, float oy, float oz, float dx, float dy, float dz, float max) {
            float near = 0, far = max;
            for (int a = 0; a < 3; a++) {
                float p = a == 0 ? ox : a == 1 ? oy : oz, d = a == 0 ? dx : a == 1 ? dy : dz, lo = b[o + a] - 1e-4f, hi = b[o + 3 + a] + 1e-4f;
                if (Math.abs(d) < 1e-12f) {
                    if (p < lo || p > hi) return false;
                    continue;
                }
                float s = (lo - p) / d, t = (hi - p) / d;
                near = Math.max(near, Math.min(s, t));
                far = Math.min(far, Math.max(s, t));
                if (near > far) return false;
            }
            return true;
        }

        static boolean touches(float[] b, int o, float[] lo, float[] hi) {
            return b[o] <= hi[0] && b[o + 3] >= lo[0] && b[o + 1] <= hi[1] && b[o + 4] >= lo[1] && b[o + 2] <= hi[2] && b[o + 5] >= lo[2];
        }
    }
}
