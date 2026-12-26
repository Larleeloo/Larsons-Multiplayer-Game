package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;

import static org.lwjgl.opengl.GL33C.*;

/**
 * The grass of a room out of doors. The room's files only say how thick it grows on the ground and how tall ({@link Surface#grass});
 * where each tuft stands is worked out here: none where people walk, none under a stone or in the pond, taller
 * where nobody treads. The card makes the blades themselves, each tuft's by its number, bends them in the gusts that run over the field
 * and away from whoever stands in it.
 *
 * <p>Round the player all of it stands; the farther off, the fewer tufts are left, and those a little wider, so that the field looks as
 * full as it is ({@code keeps()} in {@link #BLADES}). A tuft does not vanish, it sinks into the ground. Nothing here throws a shadow.
 *
 * <p>A field a hundred metres wide has a quarter of a million tufts, and there are rooms twenty-five times as large. So it is sown in patches, each
 * the same whenever that is done: those round where one comes in as the room is made ready, and the others quietly as the player comes near them.
 */
final class Grass implements AutoCloseable {

    /** A square of ground: which triangles are in it, the box round what grows there, and all that once it is sown. */
    static final class Patch {
        private final long at;
        private int[] triangles = new int[16];
        private int many;
        private double most;
        private final float[] lo = {1e9f, 1e9f, 1e9f}, hi = {-1e9f, -1e9f, -1e9f};
        /** Its tufts, one after the other, so mixed that any first few of them are spread evenly; on their way to the card, then null. */
        volatile byte[] tufts;
        int count;
        private boolean asked;
        /** Where on the card it is (less than 0: nowhere), and how far from the eye. */
        private int slot = -1;
        private float off;

        private Patch(long at) {
            this.at = at;
        }
    }

    /** How wide such a square is, metres. */
    private static final float PATCH = 4;
    /** Bytes a tuft takes: where it stands, its number; how tall, how dry, its place in its square, how open it lies; the way the ground faces. */
    static final int TUFT = 24;
    /** Blades a tuft has near by and far off, and corners a blade has: how it is drawn up close, farther off, and beyond that. */
    private static final int[] BLADES_OF = {8, 8, 5}, CORNERS_OF = {7, 5, 3};
    /** How far off the second and the third begin, metres. */
    private static final float[] BEGINS = {0, 8, 21};
    /** No more than so many can be seen to stand in it. */
    static final int FEET = 12;
    /** No more patches than this are on the card; how far the eye goes before what is near it is looked at anew; and how many come to the card a frame. */
    private static final int MOST = 2600, AT_ONCE = 8;
    private static final float AGAIN = 1.5f;

    private final Room room;
    private final List<RoomFile.Shape> shapes = new ArrayList<>();
    /** The first corner of each of those among all the room's. */
    private final List<Integer> corners = new ArrayList<>();
    final List<Patch> patches = new ArrayList<>();
    private final int[] noise = new int[512];
    private final float tall;
    /** So many tufts a patch may have on the card, and so many patches there may be. */
    private final int fits, slots;
    private int vao, vbo, ebo;
    private final long[] firsts = new long[3];
    private final int[] counts = new int[3];
    /** The patches that lie on the card, those in sight, nearest first, and those that have been asked for and are not there yet. */
    private final List<Patch> up = new ArrayList<>(), seen = new ArrayList<>(), coming = new ArrayList<>();
    private final float[] was = {Float.NaN, 0, 0};
    private volatile boolean closed;

    /** What grows in {@code room}; null: nothing does (any thread). */
    static Grass of(Room room) {
        float tall = 0;
        for (RoomFile.Shape s : room.file.shapes) if (s.surface.grass > 0) tall = Math.max(tall, s.surface.tall);
        if (tall <= 0) return null;
        Grass g = new Grass(room, tall);
        return g.patches.isEmpty() ? null : g;
    }

    private Grass(Room room, float tall) {
        this.room = room;
        this.tall = tall;
        Random r = new Random(4);
        for (int i = 0; i < 256; i++) noise[i] = noise[i + 256] = r.nextInt(256);
        TreeMap<Long, Patch> by = new TreeMap<>();
        int corner = 0;
        for (RoomFile.Shape s : room.file.shapes) {
            if (s.surface.grass > 0) {
                for (int t = 0; t < s.triangles.length; t += 3) into(by, s, t);
                shapes.add(s);
                corners.add(corner);
            }
            corner += s.corners();
        }
        patches.addAll(by.values());
        double full = 0;
        for (Patch p : patches) full = Math.max(full, p.most + p.many / 2.0);
        fits = (int) full + 1;
        slots = Math.min(MOST, patches.size());
        // (as many as there is room for, those first that are nearest to where one comes in)
        float[] at = room.file.stand;
        for (Patch p : patches) p.off = far(p, at);
        List<Patch> first = patches.stream().sorted((a, b) -> Float.compare(a.off, b.off)).limit(slots).toList();
        first.forEach(p -> p.asked = true);
        first.parallelStream().forEach(this::sow);
        coming.addAll(first);
    }

    /** Triangle {@code t} of {@code s} goes into the patch its middle is in, if anything can grow on it. */
    private void into(TreeMap<Long, Patch> by, RoomFile.Shape s, int t) {
        float[] p = s.places;
        int a = s.triangles[t] * 3, b = s.triangles[t + 1] * 3, c = s.triangles[t + 2] * 3;
        double ux = p[b] - p[a], uy = p[b + 1] - p[a + 1], uz = p[b + 2] - p[a + 2], vx = p[c] - p[a], vy = p[c + 1] - p[a + 1], vz = p[c + 2] - p[a + 2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, twice = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (twice < 1e-9 || Math.abs(ny) < 0.72 * twice || Math.min(s.marks[a / 3 * 4 + 2], Math.min(s.marks[b / 3 * 4 + 2], s.marks[c / 3 * 4 + 2])) > 0.55) return;
        long at = (long) Math.floor((p[a + 2] + p[b + 2] + p[c + 2]) / 3 / PATCH) * 100_000 + (long) Math.floor((p[a] + p[b] + p[c]) / 3 / PATCH);
        Patch q = by.computeIfAbsent(at, Patch::new);
        if (q.many + 2 > q.triangles.length) q.triangles = Arrays.copyOf(q.triangles, q.triangles.length * 2);
        q.triangles[q.many++] = shapes.size();
        q.triangles[q.many++] = t;
        q.most += twice * 0.5 * s.surface.grass;
        for (int k = 0; k < 3; k++) {
            float lo = Math.min(p[a + k], Math.min(p[b + k], p[c + k])), hi = Math.max(p[a + k], Math.max(p[b + k], p[c + k]));
            q.lo[k] = Math.min(q.lo[k], lo - (k == 1 ? 0.05f : 0.5f));
            q.hi[k] = Math.max(q.hi[k], hi + (k == 1 ? tall * 1.7f : 0.5f));
        }
    }

    private static byte share(double v) {
        return (byte) Math.round(Math.clamp(v, 0.0, 1.0) * 255);
    }

    private static double ease(double v) {
        v = Math.clamp(v, 0.0, 1.0);
        return v * v * (3 - 2 * v);
    }

    /** How a thing that comes in patches {@code wide} metres across lies at (x, z): 0 to 1, as a rule near a half. */
    private double patch(double x, double z, double wide, int which) {
        return 0.5 + 0.62 * Noise.perlin(noise, x / wide, which * 7.3, z / wide, 256) + 0.30 * Noise.perlin(noise, x / wide * 2.3, which * 7.3 + 3.1, z / wide * 2.3, 256);
    }

    /** Work out what grows in {@code p} (any thread). */
    private void sow(Patch p) {
        if (closed) return;
        Random r = new Random(p.at * 0x9E3779B97F4A7C15L);
        ByteBuffer all = ByteBuffer.allocate(fits * TUFT).order(ByteOrder.nativeOrder());
        Bvh.Hit hit = new Bvh.Hit();
        for (int i = 0; i < p.many; i += 2) sow(shapes.get(p.triangles[i]), corners.get(p.triangles[i]), p.triangles[i + 1], r, hit, all);
        int n = all.position() / TUFT;
        byte[] a = all.array(), one = new byte[TUFT];
        for (int i = n - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            System.arraycopy(a, i * TUFT, one, 0, TUFT);
            System.arraycopy(a, j * TUFT, a, i * TUFT, TUFT);
            System.arraycopy(one, 0, a, j * TUFT, TUFT);
        }
        for (int i = 0; i < n; i++) a[i * TUFT + 18] = share((i + 0.5) / n);
        p.count = n;
        p.tufts = Arrays.copyOf(a, n * TUFT);
    }

    /** What grows on the triangle that begins at {@code t} of {@code s}, whose corners begin at {@code corner} among all the room's. */
    private void sow(RoomFile.Shape s, int corner, int t, Random r, Bvh.Hit hit, ByteBuffer into) {
        int a = s.triangles[t], b = s.triangles[t + 1], c = s.triangles[t + 2];
        float[] p = s.places;
        double ux = p[b * 3] - p[a * 3], uy = p[b * 3 + 1] - p[a * 3 + 1], uz = p[b * 3 + 2] - p[a * 3 + 2];
        double vx = p[c * 3] - p[a * 3], vy = p[c * 3 + 1] - p[a * 3 + 1], vz = p[c * 3 + 2] - p[a * 3 + 2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx, twice = Math.sqrt(nx * nx + ny * ny + nz * nz);
        int most = (int) (twice * 0.5 * s.surface.grass + r.nextDouble());
        for (int i = 0; i < most; i++) {
            double u = r.nextDouble(), v = r.nextDouble(), luck = r.nextDouble();
            if (u + v > 1) {
                u = 1 - u;
                v = 1 - v;
            }
            double w = 1 - u - v;
            float x = (float) (p[a * 3] + u * ux + v * vx), y = (float) (p[a * 3 + 1] + u * uy + v * vy), z = (float) (p[a * 3 + 2] + u * uz + v * vz);
            double walked = w * s.marks[a * 4 + 2] + u * s.marks[b * 4 + 2] + v * s.marks[c * 4 + 2];
            if (walked > 0.55) continue;
            double thick = patch(x, z, 5.5, 0), edge = patch(x, z, 0.9, 1);
            // (it frays out where the path begins)
            double left = 1 - ease((walked + 0.30 * (edge - 0.5) - 0.14) / 0.22);
            if (luck >= left * (0.30 + 0.70 * ease((thick - 0.20) / 0.34))) continue;
            if (room.rays.hit(x, y + 0.02f, z, 0, 1, 0, 1.1f, hit)) continue;
            double tall = 0.42 + 0.50 * ease((patch(x, z, 7.5, 2) - 0.2) / 0.6) + 0.22 * ease(walked / 0.12) * left + 0.16 * (r.nextDouble() - 0.5);
            double dry = 1.25 * patch(x, z, 3.4, 3) - 0.22 + 0.30 * (r.nextDouble() - 0.5), open = 1;
            if (room.open != null) {
                byte[] o = room.open;
                open = (w * (o[(corner + a) * 2 + 1] & 255) + u * (o[(corner + b) * 2 + 1] & 255) + v * (o[(corner + c) * 2 + 1] & 255)) / 255;
            }
            float k = (float) (Math.signum(ny) / twice);
            into.putFloat(x).putFloat(y).putFloat(z).putInt(r.nextInt()).put(share(tall)).put(share(dry)).put((byte) 0).put(share(open));
            into.putInt(Shapes.way((float) nx * k, (float) ny * k, (float) nz * k));
        }
    }

    /** To the card (the window's thread). */
    void upload() {
        if (vao != 0) return;
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        ebo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, (long) slots * fits * TUFT, GL_DYNAMIC_DRAW);
        for (int i = 0; i < 4; i++) {
            glEnableVertexAttribArray(i);
            glVertexAttribDivisor(i, 1);
        }
        // the triangles of a tuft's blades: pairs of corners up along each, and its tip
        ShortBuffer b = MemoryUtil.memAllocShort(3 * 5 * 8 * 3);
        for (int l = 0; l < 3; l++) {
            firsts[l] = b.position() * 2L;
            for (int k = 0; k < BLADES_OF[l]; k++) {
                int o = k * CORNERS_OF[l], rows = CORNERS_OF[l] / 2;
                for (int i = 0; i < rows - 1; i++) {
                    int q = o + i * 2;
                    b.put((short) q).put((short) (q + 1)).put((short) (q + 2)).put((short) (q + 2)).put((short) (q + 1)).put((short) (q + 3));
                }
                b.put((short) (o + rows * 2 - 2)).put((short) (o + rows * 2 - 1)).put((short) (o + rows * 2));
            }
            counts[l] = b.position() - (int) (firsts[l] / 2);
        }
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, b.flip(), GL_STATIC_DRAW);
        MemoryUtil.memFree(b);
        glBindVertexArray(0);
        comes(Integer.MAX_VALUE, 0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    /** Put what has been sown on the card, no more than {@code most} patches, in the place of what is farther than {@code range} from the eye if need be. */
    private void comes(int most, float range) {
        ByteBuffer b = null;
        for (Iterator<Patch> i = coming.iterator(); i.hasNext() && most > 0; ) {
            Patch p = i.next();
            byte[] t = p.tufts;
            if (t == null) continue;
            if (up.size() < slots) {
                p.slot = up.size();
            } else {
                Patch gone = null;
                for (Patch q : up) if (q.off > range && (gone == null || q.off > gone.off)) gone = q;
                if (gone == null || gone.off <= p.off) break;
                up.remove(gone);
                p.slot = gone.slot;
                gone.slot = -1;
                gone.asked = false;
            }
            i.remove();
            up.add(p);
            p.tufts = null;
            if (t.length == 0) continue;
            if (b == null) {
                b = MemoryUtil.memAlloc(fits * TUFT);
                glBindBuffer(GL_ARRAY_BUFFER, vbo);
            }
            glBufferSubData(GL_ARRAY_BUFFER, (long) p.slot * fits * TUFT, b.clear().put(t).flip());
            most--;
        }
        if (b != null) MemoryUtil.memFree(b);
    }

    /** How many tufts have been sown. */
    int count() {
        int n = 0;
        for (Patch p : patches) n += p.count;
        return n;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /** What of it can be seen from {@code eye}, for the {@link #draw}s of this frame; and what the player comes near is sown. */
    void look(float[] planes, float[] eye, Quality q) {
        for (Patch p : up) p.off = far(p, eye);
        if (patches.size() > slots) nears(eye, thins(q)[2]);
        seen.clear();
        for (Patch t : up) {
            boolean in = t.count > 0;
            for (int i = 0; i < 24 && in; i += 4) {
                in = planes[i] * (planes[i] > 0 ? t.hi[0] : t.lo[0]) + planes[i + 1] * (planes[i + 1] > 0 ? t.hi[1] : t.lo[1])
                        + planes[i + 2] * (planes[i + 2] > 0 ? t.hi[2] : t.lo[2]) + planes[i + 3] >= 0;
            }
            if (in) seen.add(t);
        }
        seen.sort((a, b) -> Float.compare(a.off, b.off));
    }

    /** Whether there is some that ought to be there, and is not yet. */
    boolean comes() {
        return !coming.isEmpty();
    }

    private void nears(float[] eye, float range) {
        float dx = eye[0] - was[0], dy = eye[1] - was[1], dz = eye[2] - was[2];
        if (!(dx * dx + dy * dy + dz * dz < AGAIN * AGAIN)) {
            System.arraycopy(eye, 0, was, 0, 3);
            // (what was asked for and has not come yet is no longer worth the trouble if the eye is elsewhere now)
            coming.removeIf(p -> {
                p.off = far(p, eye);
                if (p.off <= range + 2 * PATCH || p.tufts == null) return false;
                p.tufts = null;
                p.asked = false;
                return true;
            });
            List<Patch> next = new ArrayList<>();
            for (Patch p : patches) {
                if (p.asked) continue;
                p.off = far(p, eye);
                if (p.off < range + PATCH) next.add(p);
            }
            next.sort((a, b) -> Float.compare(a.off, b.off));
            for (Patch p : next) {
                p.asked = true;
                coming.add(p);
                Room.QUIET.execute(() -> sow(p));
            }
        }
        if (!coming.isEmpty()) comes(AT_ONCE, range + PATCH);
    }

    private static float far(Patch t, float[] eye) {
        double sum = 0;
        for (int k = 0; k < 3; k++) {
            double d = Math.max(0, Math.max(t.lo[k] - eye[k], eye[k] - t.hi[k]));
            sum += d * d;
        }
        return (float) Math.sqrt(sum);
    }

    /** Up to how far off all of it stands at {@code q}, how fast it gets thinner, where the last of it is, and how much of it there is at all. */
    private static float[] thins(Quality q) {
        return new float[]{4 + 5 * q.far, 1.15f, 18 + 58 * q.far, Math.min(1, 0.06f + 0.68f * q.far)};
    }

    /** Draw it with {@code to} as it was last {@link #look looked} at; {@code feet}: who stands in it (x, y, z, how wide; so many). How many triangles. */
    int draw(Shader to, Quality q, float[] feet, int trod) {
        if (seen.isEmpty()) return 0;
        float[] thin = thins(q);
        to.use();
        to.set("uThin", thin[0], thin[1], thin[2], thin[3]);
        to.set("uTall", tall);
        to.set("uFew", BEGINS[2] * q.detail);
        to.set("uTrod", trod);
        if (trod > 0) to.set4v("uFeet", feet);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        int last = -1, triangles = 0;
        for (Patch t : seen) {
            // (as keeps() has it for the nearest there could be)
            double d = t.off, ends = ease((d - 0.7 * thin[2]) / (0.3 * thin[2]));
            int n = (int) Math.min(t.count, Math.ceil(t.count * thin[3] * Math.pow(Math.min(1, thin[0] / Math.max(d, 0.01)), thin[1]) * (1 - ends)));
            if (n <= 0) continue;
            int l = d < BEGINS[1] * q.detail ? 0 : d < BEGINS[2] * q.detail ? 1 : 2;
            if (l != last) to.set("uCorners", CORNERS_OF[l]);
            last = l;
            long o = (long) t.slot * fits * TUFT;
            glVertexAttribPointer(0, 3, GL_FLOAT, false, TUFT, o);
            glVertexAttribIPointer(1, 1, GL_UNSIGNED_INT, TUFT, o + 12);
            glVertexAttribPointer(2, 4, GL_UNSIGNED_BYTE, true, TUFT, o + 16);
            glVertexAttribPointer(3, 4, GL_INT_2_10_10_10_REV, true, TUFT, o + 20);
            glDrawElementsInstanced(GL_TRIANGLES, counts[l], GL_UNSIGNED_SHORT, firsts[l], n);
            triangles += counts[l] / 3 * n;
        }
        glBindVertexArray(0);
        return triangles;
    }

    @Override
    public void close() {
        closed = true;
        if (vao != 0) {
            glDeleteVertexArrays(vao);
            glDeleteBuffers(vbo);
            glDeleteBuffers(ebo);
            vao = 0;
        }
    }

    // ------------------------------------------------------------------------------------------------ on the card

    /** A corner of a blade: {@code gl_VertexID} says which of which blade of its tuft. */
    static final String BLADES = """
            layout(location = 0) in vec3 aAt;
            layout(location = 1) in uint aSeed;
            layout(location = 2) in vec4 aTuft;     // how tall, how dry, its place among those of its square, how open it lies
            layout(location = 3) in vec4 aGround;   // the way the ground faces there
            uniform int uCorners;                   // of each blade: 3, 5 or 7
            uniform vec4 uThin;                     // up to how far off all of it stands, how fast it gets thinner, where the last is, how much there is
            uniform float uTall, uFew;              // the tallest, metres; from how far off a tuft has five blades
            uniform vec4 uFeet[12];                 // who stands in it: where, and how wide
            uniform int uTrod;
            uniform sampler3D uNoise;

            float keeps(float off) {
                return uThin.w * pow(min(1.0, uThin.x / max(off, 0.01)), uThin.y) * (1.0 - smoothstep(uThin.z * 0.7, uThin.z, off));
            }
            // where a corner is, which way its blade faces, its colour, and how far up it is
            void blade(out vec3 at, out vec3 way, out vec3 tone, out float up) {
                int k = gl_VertexID / uCorners, c = gl_VertexID - k * uCorners;
                float side = c == uCorners - 1 ? 0.0 : float(c & 1) * 2.0 - 1.0;
                up = float(c >> 1) / float(uCorners >> 1);
                uint h = mixed(uvec3(aSeed, uint(k), 3u)), g = mixed(uvec3(h, uint(k), 11u));
                vec4 r = vec4(uvec4(h, h >> 8u, h >> 16u, h >> 24u) & 255u) / 255.0, q = vec4(uvec4(g, g >> 8u, g >> 16u, g >> 24u) & 255u) / 255.0;
                vec3 far = aAt - uEye.xyz;
                float off = length(far), keep = keeps(off), ear = step(0.955, q.w);
                // the last to stand are the first of their square; the others have sunk into the ground
                float high = uTall * aTuft.x * (0.45 + 0.65 * r.x) * (1.0 + 0.55 * ear) * clamp((keep - aTuft.z) / (0.25 * keep + 1e-5), 0.0, 1.0);
                if (k >= 5) high *= 1.0 - smoothstep(uFew * 0.75, uFew, off);
                float turn = float(k) * 2.39996 + r.y * 1.4 + float(aSeed & 63u) * 0.1, lean = mix(0.10, 0.95, r.z * r.z) * (1.0 - 0.7 * ear);
                vec3 G = normalize(aGround.xyz), O = vec3(cos(turn), 0.0, sin(turn));
                at = aAt + O * (0.012 + 0.095 * r.w) + G * (high * (up - 0.30 * lean * up * up) - 0.012) + O * (high * lean * up * up);
                vec3 along = G * (1.0 - 0.60 * lean * up) + O * (2.0 * lean * up);
                // gusts that run over it, and a little shiver of its own
                float blows = length(uWeather.yz) + 1e-5, t = uEye.w;
                vec2 wind = uWeather.yz / blows;
                float gust = smoothstep(0.36, 0.66, textureLod(uNoise, vec3((aAt.xz - wind * (3.4 * t)) / 88.0, t * 0.004), 0.0).r);
                vec2 push = (wind * (0.25 + 1.6 * gust) + vec2(-wind.y, wind.x) * (0.22 * sin(t * (4.0 + 3.0 * r.x) + r.y * 6.28))) * (blows * high * 3.4);
                at.xz += push * (up * up);
                at.y -= dot(push, push) * up * up / (2.0 * high + 0.01);
                along.xz += push * (2.0 * up / (high + 0.01));
                // away from whoever stands in it, and flat under them
                for (int i = 0; i < uTrod + uNoUnroll; i++) {
                    vec2 d = at.xz - uFeet[i].xz;
                    float n = length(d) / uFeet[i].w;
                    if (n < 1.0 && abs(aAt.y - uFeet[i].y) < 0.5) {
                        float by = sq(1.0 - n) * high * up;
                        at.xz += d / (n * uFeet[i].w + 0.02) * (by * 1.1);
                        at.y -= by * 0.9;
                    }
                }
                // as wide as it is, but never thinner than can be seen, and wider for those that are gone; far off all of them face the eye
                vec3 across = vec3(-O.z, 0.0, O.x), wide = normalize(vec3(-far.z, 0.0, far.x));
                across = normalize(mix(across, dot(across, wide) < 0.0 ? -wide : wide, smoothstep(3.0, 14.0, off)));
                float half_ = (0.0024 + 0.0030 * q.x) * (1.0 - 0.5 * up) * (1.0 + ear * (up > 0.5 ? 1.4 : -0.4));
                half_ = max(half_, 0.62 * uShadowMap.y * off * (1.0 - 0.4 * up)) * min(1.0 + 0.55 * (inversesqrt(max(keep / uThin.w, 0.02)) - 1.0), 2.4);
                at += across * (side * half_);
                vec3 F = normalize(cross(across, along));
                if (dot(F, far) > 0.0) F = -F;
                way = normalize(mix(normalize(F + across * (side * 0.7)), G, 0.42 + 0.40 * smoothstep(5.0, 30.0, off)));
                float dry = clamp(aTuft.y + 0.40 * (q.y - 0.5) + 0.22 * up + 0.5 * ear, 0.0, 1.0);
                tone = mix(vec3(0.036, 0.054, 0.021), vec3(0.142, 0.110, 0.050), dry) * (0.72 + 0.56 * q.z);
                tone *= mix(mix(0.30, 1.0, smoothstep(0.0, 0.65, up)), 0.8, smoothstep(20.0, 60.0, off));
            }
            """;
}
