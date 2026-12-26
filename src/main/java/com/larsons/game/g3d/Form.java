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
 */
public final class Form implements AutoCloseable {

    private int buffer, texture;
    private long held;
    private final Map<Model.Part, Integer> at = new IdentityHashMap<>();
    private Map<String, float[]> hang = Map.of();

    /** Its texture, or 0: everything is as the model has it. */
    public int texture() {
        return at.isEmpty() ? 0 : texture;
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

    /** Work it out anew, for the parts {@code shown} says and the sliders as {@code sliders} gives them (-1 to 1). On the GL thread. */
    public void set(Model m, Predicate<String> shown, ToDoubleFunction<String> sliders) {
        at.clear();
        hang = Map.of();
        Cage c = m.cage;
        if (c == null) return;
        Map<String, float[]> far = new LinkedHashMap<>();
        float[] fine = c.sum(sliders, far);
        hang = far;
        if (fine == null) return;
        float[] over = c.smoothed(fine);
        float[] turned = turned(c, fine), turnedOver = turned(c, over);
        int n = 0;
        Map<Model.Part, Integer> where = new HashMap<>();
        for (Model.Part p : m.parts) {
            if (p.source.cage == null || !shown.test(p.name)) continue;
            where.put(p, n * 2);
            n += p.vertexCount;
        }
        long texels = n * 2L;
        if (n == 0 || texels > glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)) return;
        FloatBuffer out = MemoryUtil.memAllocFloat((int) texels * 4);
        try {
            for (Model.Part p : m.parts) {
                Integer o = where.get(p);
                if (o == null) continue;
                boolean smooth = p.source.cage[3] == 1;
                gather(p.source, c, smooth ? over : fine, smooth ? turnedOver : turned, out, o * 4);
            }
            if (buffer == 0) {
                buffer = glGenBuffers();
                texture = glGenTextures();
            }
            glBindBuffer(GL_TEXTURE_BUFFER, buffer);
            if (texels > held || texels * 2 < held) {
                glBufferData(GL_TEXTURE_BUFFER, out, GL_DYNAMIC_DRAW);
                held = texels;
                glBindTexture(GL_TEXTURE_BUFFER, texture);
                glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, buffer);
                glBindTexture(GL_TEXTURE_BUFFER, 0);
            } else {
                glBufferSubData(GL_TEXTURE_BUFFER, 0, out);
            }
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
        } finally {
            MemoryUtil.memFree(out);
        }
        at.putAll(where);
    }

    /** The way each corner of the cage faces once it has gone {@code d}. */
    private static float[] turned(Cage c, float[] d) {
        float[] v = c.at.clone();
        for (int i = 0; i < v.length; i++) v[i] += d[i];
        return c.facing(v);
    }

    /** What the corners of {@code p} do when the cage's go {@code d} and face {@code to}: into {@code out} from {@code o}. */
    private static void gather(Gltf.Primitive p, Cage c, float[] d, float[] to, FloatBuffer out, int o) {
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
            out.put(o, x).put(o + 1, y).put(o + 2, z).put(o + 3, lidY).put(o + 7, lidZ);
            // the turn that takes the way the body faced here to the way it does now, for what lies on it here
            float la = (float) Math.sqrt(ax * ax + ay * ay + az * az), lb = (float) Math.sqrt(bx * bx + by * by + bz * bz);
            if (la < 1e-6f || lb < 1e-6f || nrm == null) {
                out.put(o + 4, 0).put(o + 5, 0).put(o + 6, 0);
                continue;
            }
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
            out.put(o + 4, cx + (vy * cz - vz * cy) * w).put(o + 5, cy + (vz * cx - vx * cz) * w)
                    .put(o + 6, cz + (vx * cy - vy * cx) * w);
        }
    }

    @Override
    public void close() {
        if (texture != 0) glDeleteTextures(texture);
        if (buffer != 0) glDeleteBuffers(buffer);
        texture = buffer = 0;
        held = 0;
        at.clear();
    }
}
