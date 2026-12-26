package com.larsons.game.g3d;

import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import static org.lwjgl.opengl.GL33C.*;

/**
 * One player's own shape of a character model: how far every corner of what they wear, and of their skin, is from
 * where the model has it, with the wardrobe's sliders where they put them ({@link Cage}).
 *
 * <p>It is worked out once a look, on the CPU (a few milliseconds), and kept in one buffer texture: two texels a
 * corner, how far it goes and how the way it faces turns, each part's one after another. The vertex shaders add them
 * before the bones move anything. In the texels' fourth numbers is how much farther (up, then ahead) the corner goes when
 * its eye shuts: lids drawn to meet on the model's own face would not on every other.
 *
 * <p>Hair is made room for here, too: under a hat it lies as flat as the hat leaves room, and what falls over a hood or a
 * collar goes over it, however thick that is ({@link Gltf.Node#under}).
 */
public final class Form implements AutoCloseable {

    /** What tints hair of the head: what hats press down and collars hold off. */
    private static final String HAIR = "hair";
    /** How far off the cage hair always stays, metres. */
    private static final float LEAST = 0.0025f;

    /** What is on the graphics card for one: its buffer and that one's texture. */
    private static final class Held implements Runnable {
        private int buffer, texture;

        /** Nobody has the form any more (or it is closed): what it held goes with the next one's upload, on the GL thread. */
        @Override
        public void run() {
            if (buffer != 0) GONE.add(new int[]{buffer, texture});
            buffer = texture = 0;
        }
    }

    private static final java.lang.ref.Cleaner CLEANER = java.lang.ref.Cleaner.create();
    private static final java.util.concurrent.ConcurrentLinkedQueue<int[]> GONE = new java.util.concurrent.ConcurrentLinkedQueue<>();

    private final Held card = new Held();
    private final java.lang.ref.Cleaner.Cleanable end = CLEANER.register(this, card);
    private long held;
    /** What the texture is to hold (null: it does). */
    private float[] made;
    private final Map<Model.Part, Integer> at = new IdentityHashMap<>();
    private Map<String, float[]> hang = Map.of();

    /** Its texture, or 0: everything is as the model has it. On the GL thread. */
    public int texture() {
        if (made != null) upload();
        return at.isEmpty() ? 0 : card.texture;
    }

    /** Where part {@code p}'s first texel is, or -1: it is as the model has it. */
    public int at(Model.Part p) {
        Integer i = at.get(p);
        return i == null ? -1 : i;
    }

    /** How much farther than at rest some bones hang from the ones above them, by name (wide shoulders): metres, along the axes of the bone above. */
    public Map<String, float[]> hang() {
        return hang;
    }

    /** Work it out anew, for the parts {@code shown} says and the sliders as {@code sliders} gives them (-1 to 1). */
    public void set(Model m, Predicate<String> shown, ToDoubleFunction<String> sliders) {
        at.clear();
        made = null;
        hang = Map.of();
        Cage c = m.cage;
        if (c == null) return;
        Map<String, float[]> far = new LinkedHashMap<>();
        float[] fine = c.sum(sliders, far);
        hang = far;
        // the hat's room and the collar's thickness, wherever more than one says something
        float[] under = null, over = null;
        for (Model.Part p : m.parts) {
            if (p.node < 0 || !shown.test(p.name)) continue;
            Gltf.Node node = m.gltf.nodes.get(p.node);
            if (node.under != null) {
                if (under == null) under = node.under.clone();
                else for (int i = 0; i < under.length; i++) if (node.under[i] > 0 && (under[i] == 0 || node.under[i] < under[i])) under[i] = node.under[i];
            }
            if (node.over != null) {
                if (over == null) over = node.over.clone();
                else for (int i = 0; i < over.length; i++) over[i] = Math.max(over[i], node.over[i]);
            }
        }
        boolean fits = under != null || over != null;
        if (fine == null && !fits) return;
        float[] smooth = fine == null ? null : c.smoothed(fine);
        float[] turned = fine == null ? null : turned(c, fine), turnedOver = fine == null ? null : turned(c, smooth);
        int n = 0;
        Map<Model.Part, Integer> where = new HashMap<>();
        for (Model.Part p : m.parts) {
            if (p.source.cage == null || !shown.test(p.name) || fine == null && !hair(m, p)) continue;
            where.put(p, n * 2);
            n += p.vertexCount;
        }
        if (n == 0) return;
        float[] out = new float[n * 8];
        for (Map.Entry<Model.Part, Integer> e : where.entrySet()) {
            Gltf.Primitive p = e.getKey().source;
            int o = e.getValue() * 4;
            if (fine != null) {
                boolean eased = p.cage[3] == 1;
                gather(p, c, eased ? smooth : fine, eased ? turnedOver : turned, out, o);
            }
            if (fits && hair(m, e.getKey())) settle(p, c, under, over, out, o);
        }
        made = out;
        at.putAll(where);
    }

    private static boolean hair(Model m, Model.Part p) {
        if (p.material < 0) return false;
        Model.Material t = m.materials.get(p.material);
        return t.kind == Model.Material.HAIR && HAIR.equals(t.tint);
    }

    private void upload() {
        for (int[] g = GONE.poll(); g != null; g = GONE.poll()) {
            glDeleteTextures(g[1]);
            glDeleteBuffers(g[0]);
        }
        long texels = made.length / 4;
        if (texels > glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)) {
            made = null;
            at.clear();
            return;
        }
        FloatBuffer out = MemoryUtil.memAllocFloat(made.length);
        try {
            out.put(made).flip();
            made = null;
            if (card.buffer == 0) {
                card.buffer = glGenBuffers();
                card.texture = glGenTextures();
            }
            glBindBuffer(GL_TEXTURE_BUFFER, card.buffer);
            if (texels > held || texels * 2 < held) {
                glBufferData(GL_TEXTURE_BUFFER, out, GL_DYNAMIC_DRAW);
                held = texels;
                glBindTexture(GL_TEXTURE_BUFFER, card.texture);
                glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, card.buffer);
                glBindTexture(GL_TEXTURE_BUFFER, 0);
            } else {
                glBufferSubData(GL_TEXTURE_BUFFER, 0, out);
            }
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
        } finally {
            MemoryUtil.memFree(out);
        }
    }

    /**
     * Hair where something is worn on it or under it: as far off the skin as it may be. Layers of it stay in their order: under a hat of room r what was h off
     * is about h r / (h + r) off, over a collar as thick as t it is at least t and a third of h.
     */
    private static void settle(Gltf.Primitive p, Cage c, float[] under, float[] over, float[] out, int o) {
        for (int i = 0; i < p.vertexCount; i++, o += 8) {
            float x = p.positions[i * 3], y = p.positions[i * 3 + 1], z = p.positions[i * 3 + 2], room = 0, thick = 0;
            float nx = 0, ny = 0, nz = 0;
            boolean free = under == null;
            for (int k = 0; k < 3; k++) {
                float h = p.hold[i * 4 + k];
                if (h == 0) continue;
                int q = p.cage[i * 4 + k], j = q * 3;
                x -= h * c.at[j];
                y -= h * c.at[j + 1];
                z -= h * c.at[j + 2];
                nx += h * c.facing[j];
                ny += h * c.facing[j + 1];
                nz += h * c.facing[j + 2];
                if (under != null) {
                    if (under[q] == 0) free = true;
                    room += h * under[q];
                }
                if (over != null) thick += h * over[q];
            }
            float h = (float) Math.sqrt(x * x + y * y + z * z), flat = h;
            if (h < 1e-5f) continue;
            // (not flatter than the skin is round between the cage's corners)
            float up = h - LEAST;
            if (!free && up > 0) {
                room = Math.max(room - LEAST, 0.0005f);
                flat = LEAST + up * room / (up + room);
            }
            float k = flat / h - 1;
            out[o] += k * x;
            out[o + 1] += k * y;
            out[o + 2] += k * z;
            if (thick > 0) {
                float more = thick + 0.002f + 0.3f * flat - flat;
                // (no more than there is of it: at its edge it is not there all at once)
                if (more > 0) {
                    more *= Math.min(1, thick / 0.004f);
                    out[o] += more * nx;
                    out[o + 1] += more * ny;
                    out[o + 2] += more * nz;
                }
            }
        }
    }

    /** The way each corner of the cage faces once it has gone {@code d}. */
    private static float[] turned(Cage c, float[] d) {
        float[] v = c.at.clone();
        for (int i = 0; i < v.length; i++) v[i] += d[i];
        return c.facing(v);
    }

    /** What the corners of {@code p} do when the cage's go {@code d} and face {@code to}: into {@code out} from {@code o}. */
    private static void gather(Gltf.Primitive p, Cage c, float[] d, float[] to, float[] out, int o) {
        int[] on = p.cage;
        float[] hold = p.hold, was = c.facing, nrm = p.normals;
        for (int i = 0; i < p.vertexCount; i++, o += 8) {
            float x = 0, y = 0, z = 0, ax = 0, ay = 0, az = 0, bx = 0, by = 0, bz = 0, lidY = 0, lidZ = 0;
            for (int k = 0; k < 3; k++) {
                float h = hold[i * 4 + k];
                if (h == 0) continue;
                int q = on[i * 4 + k], j = q * 3;
                x += h * d[j];
                y += h * d[j + 1];
                z += h * d[j + 2];
                ax += h * was[j];
                ay += h * was[j + 1];
                az += h * was[j + 2];
                bx += h * to[j];
                by += h * to[j + 1];
                bz += h * to[j + 2];
                if (c.shut != null && c.shut[q] > 0) {
                    int l = c.lid[q] * 3;
                    lidY += h * c.shut[q] * (d[l + 1] - d[j + 1]);
                    lidZ += h * c.shut[q] * (d[l + 2] - d[j + 2]);
                }
            }
            out[o] = x;
            out[o + 1] = y;
            out[o + 2] = z;
            out[o + 3] = lidY;
            out[o + 7] = lidZ;
            // the turn that takes the way the body faced here to the way it does now, for what lies on it here
            float la = (float) Math.sqrt(ax * ax + ay * ay + az * az), lb = (float) Math.sqrt(bx * bx + by * by + bz * bz);
            if (la < 1e-6f || lb < 1e-6f || nrm == null) continue;
            ax /= la;
            ay /= la;
            az /= la;
            bx /= lb;
            by /= lb;
            bz /= lb;
            float cos = ax * bx + ay * by + az * bz, w = 1 / Math.max(1 + cos, 0.2f);
            float vx = ay * bz - az * by, vy = az * bx - ax * bz, vz = ax * by - ay * bx;
            float nx = nrm[i * 3], ny = nrm[i * 3 + 1], nz = nrm[i * 3 + 2];
            float cx = vy * nz - vz * ny, cy = vz * nx - vx * nz, cz = vx * ny - vy * nx;
            out[o + 4] = cx + (vy * cz - vz * cy) * w;
            out[o + 5] = cy + (vz * cx - vx * cz) * w;
            out[o + 6] = cz + (vx * cy - vy * cx) * w;
        }
    }

    /** What it holds on the graphics card is let go; so it is when nobody has it any more. */
    @Override
    public void close() {
        end.clean();
        held = 0;
        made = null;
        at.clear();
    }
}
