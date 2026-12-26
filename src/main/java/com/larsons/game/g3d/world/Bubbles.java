package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Bubbles of light: the overshield round somebody, lozenges of leaded glass that are next to nothing until something strikes them; and the front
 * of a blast that throws everything back. Each is an egg the card works out for itself, for every point of the picture it is seen at, so it
 * has no corners. Whoever plays the game fills them in anew every frame.
 */
public final class Bubbles {

    private static final int NUMBERS = 20;
    /** The most that are drawn in one frame. */
    static final int MOST = 64;

    private final float[] all = new float[MOST * NUMBERS];
    private int count;

    /** Nothing: another frame. */
    public void clear() {
        count = 0;
    }

    /**
     * The shield of somebody whose middle is at (x, y, z): {@code wide} metres to each side and {@code high} up and down. {@code much}, 0 to 1: how much of it
     * there is; {@code left}, 0 to 1: how many of its panes are whole. {@code hits}: what has struck it last, two of them, each the way it came from
     * and how many seconds ago (null: nothing has).
     */
    public void shield(double x, double y, double z, double wide, double high, double r, double g, double b, double much, double left, double own, double[] hits) {
        put(x, y, z, wide, high, r, g, b, much, 1, left, own, hits);
    }

    /** The front of a blast, {@code wide} metres from its middle by now, that so much of is left. */
    public void front(double x, double y, double z, double wide, double r, double g, double b, double much, double own) {
        put(x, y, z, wide, wide, r, g, b, much, 0, 1, own, null);
    }

    private void put(double x, double y, double z, double wide, double high, double r, double g, double b, double much, double panes, double left, double own, double[] hits) {
        if (count == MOST || much <= 0.002) return;
        int o = count++ * NUMBERS;
        all[o] = (float) x;
        all[o + 1] = (float) y;
        all[o + 2] = (float) z;
        all[o + 3] = (float) wide;
        all[o + 4] = (float) (r * much);
        all[o + 5] = (float) (g * much);
        all[o + 6] = (float) (b * much);
        all[o + 7] = (float) high;
        all[o + 8] = (float) panes;
        all[o + 9] = (float) left;
        all[o + 10] = (float) own;
        all[o + 11] = 0;
        for (int i = 0; i < 8; i++) all[o + 12 + i] = hits == null ? i % 4 == 3 ? 99 : 0 : (float) hits[i];
    }

    /** What draws them. */
    static final class Drawn implements AutoCloseable {

        private final Shader shader;
        private final int vao, buffer;
        private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * NUMBERS);

        Drawn() {
            shader = Glsl.link("world bubbles", "#define FOG_POWER 1.6\n", Glsl.FRAME + """
                    layout(location = 0) in vec4 aMid;      // where its middle is, and how wide it is
                    layout(location = 1) in vec4 aLight;    // w: how high it is
                    layout(location = 2) in vec4 aHow;      // whether it has panes, how many of them are whole, its own number
                    layout(location = 3) in vec4 aHit;      // the way the last hit came from, and how long ago that was
                    layout(location = 4) in vec4 aHit2;     // ... and the one before
                    out vec3 vAt;
                    flat out vec4 vMid, vLight, vHow, vHit, vHit2;
                    void main() {
                        vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                        // as large as a ball looks from here that all of it is in
                        vec3 to = aMid.xyz - uEye.xyz, side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0)), up = normalize(cross(to, side));
                        float r = max(aMid.w, aLight.w) * 1.01, d2 = dot(to, to), wide = r * sqrt(d2 / max(d2 - r * r, 0.02 * d2));
                        vAt = aMid.xyz + (side * c.x + up * c.y) * wide;
                        if (d2 < r * r * 1.1) {
                            // (from within, or right before it, it is all round: the whole picture)
                            vec3 ahead = uAhead.xyz, right = normalize(vec3(ahead.z, 0.0, -ahead.x) + vec3(1e-6, 0.0, 0.0));
                            vAt = uEye.xyz + ahead + (right * c.x + normalize(cross(ahead, right)) * c.y) * 4.0;
                        }
                        vMid = aMid;
                        vLight = aLight;
                        vHow = aHow;
                        vHit = aHit;
                        vHit2 = aHit2;
                        gl_Position = uSteady * vec4(vAt, 1.0);
                    }
                    """, Glsl.FRAME + Glsl.FOG + """
                    in vec3 vAt;
                    flat in vec4 vMid, vLight, vHow, vHit, vHit2;
                    uniform sampler3D uNoise;
                    uniform sampler2D uDepth;
                    uniform float uPixel;                   // how large a pixel is, a metre off
                    layout(location = 0) out vec4 oLight;
                    float rnd(vec2 v) { return fract(sin(dot(v, vec2(12.9898, 78.233)) + vHow.z * 37.0) * 43758.5453); }
                    // how many times as wide as one round a person: what a hit does to it, and its panes, are no larger on a giant
                    float large() { return max(vMid.w / 0.70, 1.0); }
                    // what a hit does at p on it: a flash where it was, and a ring that runs out over it
                    float struck(vec4 hit, vec3 p) {
                        if (hit.w > 1.5) return 0.0;
                        float off = acos(clamp(dot(p, hit.xyz), -1.0, 1.0)) * large();
                        return exp(-off * 4.0) * exp(-hit.w * 8.0) * 2.2 + exp(-sq((off - 0.10 - hit.w * 4.6) / (0.10 + 0.25 * hit.w))) * exp(-hit.w * 3.6);
                    }
                    void main() {
                        vec3 size = vec3(vMid.w, vLight.w, vMid.w), ray = normalize(vAt - uEye.xyz), from = (uEye.xyz - vMid.xyz) / size, d = ray / size;
                        float a = dot(d, d), b = dot(from, d), in_ = b * b - a * (dot(from, from) - 1.0);
                        float soft = clamp(in_ / max(fwidth(in_), 1e-6), 0.0, 1.0);
                        if (in_ <= 0.0) discard;
                        vec2 screen = gl_FragCoord.xy * uScreen.zw;
                        float ahead = max(dot(ray, uAhead.xyz), 0.05), there = metres(textureLod(uDepth, screen, 0.0).r) / ahead, light = 0.0, near = 0.0;
                        for (int i = 0; i < 2 + uNoUnroll; i++) {
                            // where one's eye goes into it, and where it comes out
                            float t = (-b + (i == 0 ? -1.0 : 1.0) * sqrt(in_)) / a;
                            if (t <= 0.0) continue;
                            float before = there - t;
                            if (before <= 0.0) continue;
                            if (near == 0.0) near = t;
                            vec3 p = from + d * t, n = normalize(p / size);
                            float edge = 1.0 - abs(dot(n, ray)), rim = edge * edge * edge, k;
                            if (vHow.x > 0.5) {
                                float ROUND = floor(13.0 * pow(large(), 0.75) + 0.5), u = atan(p.x, p.z) / 6.2832 * ROUND, v = asin(clamp(p.y, -1.0, 1.0)) * vLight.w / vMid.w * ROUND / 6.2832 * 0.62 + 0.25;
                                vec2 q = vec2(u + v, u - v), l = abs(fract(q) - 0.5);
                                float wide = 0.022 + uPixel * t * ROUND / (6.2832 * vMid.w), lead = 1.0 - smoothstep(wide * 0.6, wide * 1.7, 0.5 - max(l.x, l.y));
                                // (no two panes let through as much; and of a shield that is going more and more are gone)
                                float pane = rnd(floor(mod(q, ROUND) + 0.001)), whole = smoothstep(-0.05, 0.10, vHow.y * 1.15 - pane), hits = struck(vHit, p) + struck(vHit2, p);
                                float drift = texture(uNoise, p * 0.12 + vec3(0.0, uEye.w * 0.035, vHow.z)).r;
                                k = (0.42 * rim + 0.008 + (0.030 + 0.25 * rim) * lead + hits * (0.16 + 0.80 * lead + 0.45 * pane * pane)) * mix(0.20, 1.0, whole) + 0.022 * pane * pane * whole;
                                k *= 0.45 + 1.1 * drift;
                                k += 0.22 * exp(-before * 22.0);
                            } else {
                                float torn = texture(uNoise, p * 0.23 + vHow.z).r;
                                k = pow(edge, 7.0) * 1.5 * (0.2 + 1.6 * torn) + 0.06 * exp(-before * 9.0);
                            }
                            light += k * (i == 0 ? 1.0 : 0.42) * clamp(before * 14.0, 0.0, 1.0);
                        }
                        if (light <= 0.0) discard;
                        oLight = vec4(vLight.rgb * (light * soft * fogTo(screen, near * ahead).a), 0.0);
                    }
                    """);
            vao = glGenVertexArrays();
            buffer = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            for (int i = 0; i < NUMBERS / 4; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, 4, GL_FLOAT, false, NUMBERS * 4, i * 16L);
                glVertexAttribDivisor(i, 1);
            }
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
        }

        void draw(Bubbles s, float pixel) {
            if (s.count == 0) return;
            data.clear();
            data.put(s.all, 0, s.count * NUMBERS).flip();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, data);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            shader.use();
            shader.set("uPixel", pixel);
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE);
            glBindVertexArray(vao);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, s.count);
            glBindVertexArray(0);
            glDisable(GL_BLEND);
        }

        @Override
        public void close() {
            shader.close();
            glDeleteVertexArrays(vao);
            glDeleteBuffers(buffer);
            MemoryUtil.memFree(data);
        }
    }
}
