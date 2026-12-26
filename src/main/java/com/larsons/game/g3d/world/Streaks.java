package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Light in the air that is there for a moment: the way a shot went, a bolt on its way, sparks, the fire at a gun's mouth, lightning,
 * the wave a blast sends out. Whoever plays the game fills it anew every frame; it is laid over the world like embers are ({@link Particles}).
 */
public final class Streaks {

    private static final int NUMBERS = 16;
    /** The most that are drawn in one frame. */
    private static final int MOST = 2048;

    private float[] all = new float[64 * NUMBERS];
    private int count;

    /** Nothing: another frame. */
    public void clear() {
        count = 0;
    }

    /** A line of light from one place to another, {@code wide} metres to each side, of this colour and strength. */
    public void line(double x0, double y0, double z0, double x1, double y1, double z1, double wide, double r, double g, double b) {
        put(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, wide, r, g, b, 0, 0);
    }

    /** A ball of light, {@code wide} metres to each side, brightest in its middle. */
    public void ball(double x, double y, double z, double wide, double r, double g, double b) {
        put(x, y, z, 0, 0, 0, wide, r, g, b, 1, 0);
    }

    /**
     * Fire that bursts out toward all sides and is over at once, some of its points reaching up to {@code wide} metres; this colour at its rim,
     * white-hot within. {@code own}, 0 to 1: which of many shapes it has.
     */
    public void burst(double x, double y, double z, double wide, double r, double g, double b, double own) {
        put(x, y, z, 0, 0, 0, wide, r, g, b, 2, own);
    }

    /** A tongue of the same fire from one place to another, thick where it begins and torn at its end. */
    public void tongue(double x0, double y0, double z0, double x1, double y1, double z1, double wide, double r, double g, double b, double own) {
        put(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, wide, r, g, b, 3, own);
    }

    /** Light that stands over something: strongest at its foot at (x, y, z), gone {@code high} metres up, soft at its sides, with a slow drift in it. */
    public void beam(double x, double y, double z, double high, double wide, double r, double g, double b, double own) {
        put(x, y, z, 0, high, 0, wide, r, g, b, 4, own);
    }

    /** Lightning from one place to another. It strays up to {@code wide} metres to each side, and jumps to another way about thirty times a second. */
    public void arc(double x0, double y0, double z0, double x1, double y1, double z1, double wide, double r, double g, double b, double own) {
        put(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, wide, r, g, b, 5, own);
    }

    /**
     * A ring {@code wide} metres from its middle to its rim, in the plane that faces the way (nx, ny, nz): sharp outside, fading inward over
     * {@code thick} of that, 0 to 1.
     */
    public void ring(double x, double y, double z, double nx, double ny, double nz, double wide, double thick, double r, double g, double b, double own) {
        put(x, y, z, nx * thick, ny * thick, nz * thick, wide, r, g, b, 6, own);
    }

    /** A flame that stands at (x, y, z) and burns on: so high, {@code wide} metres to each side; its light pale at the heart and deep at the rim. */
    public void flame(double x, double y, double z, double high, double wide, double r, double g, double b, double own) {
        flame(x, y, z, 0, high, 0, wide, r, g, b, own);
    }

    /** ... one that the wind bends: its tip is (dx, high, dz) from its foot. */
    public void flame(double x, double y, double z, double dx, double high, double dz, double wide, double r, double g, double b, double own) {
        put(x, y, z, dx, high, dz, wide, r, g, b, 7, own);
    }

    /** Fire that runs up something that burns: many tongues side by side, without an edge at its foot, its tips (dx, high, dz) from there. */
    public void licks(double x, double y, double z, double dx, double high, double dz, double wide, double r, double g, double b, double own) {
        put(x, y, z, dx, high, dz, wide, r, g, b, 8, own);
    }

    /** How many places along an edge a {@link #sheet} takes. */
    public static final int EDGE = 5;

    /**
     * The light that hangs in the air where an edge went, between two moments: {@link #EDGE} places along it now ({@code now}, from {@code a} on, three numbers
     * each, the last at its tip) and a moment before. {@code left}, 0 to 1: how much of this light is left there by now.
     */
    public void sheet(double[] now, int a, double[] before, int b, double red, double green, double blue, double left) {
        for (int i = 0; i < EDGE - 1; i++, a += 3, b += 3) {
            double sx = now[a + 3] - now[a], sy = now[a + 4] - now[a + 1], sz = now[a + 5] - now[a + 2];
            put(now[a], now[a + 1], now[a + 2], before[b] - now[a], before[b + 1] - now[a + 1], before[b + 2] - now[a + 2], before[b + 3] - before[b] - sx, red, green, blue,
                    9 + i + 0.9 * Math.max(0, Math.min(1, left)), before[b + 4] - before[b + 1] - sy, sx, sy, sz, before[b + 5] - before[b + 2] - sz);
        }
    }

    private void put(double x, double y, double z, double dx, double dy, double dz, double wide, double r, double g, double b, double kind, double own) {
        put(x, y, z, dx, dy, dz, wide, r, g, b, kind, own, 0, 0, 0, 0);
    }

    private void put(double x, double y, double z, double dx, double dy, double dz, double wide, double r, double g, double b, double kind, double own, double sx, double sy, double sz, double more) {
        if (count == MOST) return;
        int o = count++ * NUMBERS;
        if (o + NUMBERS > all.length) all = Arrays.copyOf(all, all.length * 2);
        all[o] = (float) x;
        all[o + 1] = (float) y;
        all[o + 2] = (float) z;
        all[o + 3] = (float) wide;
        all[o + 4] = (float) dx;
        all[o + 5] = (float) dy;
        all[o + 6] = (float) dz;
        all[o + 7] = (float) kind;
        all[o + 8] = (float) r;
        all[o + 9] = (float) g;
        all[o + 10] = (float) b;
        all[o + 11] = (float) own;
        all[o + 12] = (float) sx;
        all[o + 13] = (float) sy;
        all[o + 14] = (float) sz;
        all[o + 15] = (float) more;
    }

    /** What draws them. */
    static final class Drawn implements AutoCloseable {

        private final Shader shader;
        private final int vao, buffer;
        private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * NUMBERS);

        Drawn() {
            shader = Glsl.link("world streaks", "#define FOG_POWER 1.6\n", Glsl.FRAME + """
                    layout(location = 0) in vec4 aFrom;     // where it begins, and how wide it is
                    layout(location = 1) in vec4 aAlong;    // from there to its end; w: 0 a line, 1 a ball, 2 a burst of fire, 3 a tongue of it, 4 a beam,
                                                            // 5 lightning, 6 a ring (the way it faces, as long as it is thick), 7 a flame, 8 many of them,
                                                            // 9 to 12 one of the four strips of a sheet, from its heel to its tip, and how much is left of it
                    layout(location = 2) in vec4 aLight;    // w: which of many shapes the fire has
                    layout(location = 3) in vec4 aSide;     // of a sheet: along its edge; how that changes on the way is in the w of three of these
                    uniform vec2 uPixel;                    // how large a pixel is, a metre off
                    out vec2 vAt;
                    out float vDepth;
                    flat out vec3 vLight;
                    flat out vec3 vKind;                    // the same w, which shape, and how many times as long as it is wide
                    void main() {
                        vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                        vAt = c;
                        vKind = vec3(aAlong.w, aLight.w, length(aAlong.xyz));
                        if (aAlong.w > 8.9) {
                            vec2 k = c * 0.5 + 0.5;
                            vLight = aLight.rgb;
                            gl_Position = uSteady * vec4(aFrom.xyz + aAlong.xyz * k.y + (aSide.xyz + vec3(aFrom.w, aLight.w, aSide.w) * k.y) * k.x, 1.0);
                            vDepth = gl_Position.w;
                            return;
                        }
                        if (aAlong.w > 5.5 && aAlong.w < 6.5) {
                            vec3 way = aAlong.xyz / max(vKind.z, 1e-5), a = normalize(cross(way, abs(way.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
                            vLight = aLight.rgb;
                            gl_Position = uSteady * vec4(aFrom.xyz + (a * c.x + cross(way, a) * c.y) * aFrom.w, 1.0);
                            vDepth = gl_Position.w;
                            return;
                        }
                        vec3 at = aFrom.xyz + aAlong.xyz * (c.y * 0.5 + 0.5), to = at - uEye.xyz;
                        // (never thinner than a pixel: fainter instead)
                        float far = max(length(to), 0.02), least = 1.1 * far * uPixel.y, w = max(aFrom.w, least);
                        vec3 side, up;
                        if (aAlong.w > 0.5 && aAlong.w < 2.5) {
                            side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0));
                            up = normalize(cross(to, side)) * w;
                        } else {
                            side = normalize(cross(to, aAlong.xyz) + vec3(1e-7, 0.0, 0.0));
                            up = normalize(aAlong.xyz + vec3(0.0, 1e-7, 0.0)) * (aAlong.w > 6.5 ? 0.0 : w);
                        }
                        vKind.z /= w;
                        vLight = aLight.rgb * (aFrom.w / w);
                        gl_Position = uSteady * vec4(at + side * (c.x * w) + up * c.y, 1.0);
                        vDepth = gl_Position.w;
                    }
                    """, Glsl.FRAME + Glsl.FOG + Particles.HIDDEN + """
                    in vec2 vAt;
                    in float vDepth;
                    flat in vec3 vLight;
                    flat in vec3 vKind;
                    uniform sampler3D uNoise;
                    layout(location = 0) out vec4 oLight;
                    float wave(vec3 p) { return (textureLod(uNoise, p / 16.0, 0.0).r - 0.5) * 5.0; }
                    // a line that jumps from side to side at every whole number: where it is at y, and how steep it is there
                    vec2 jags(float y, uint which) {
                        int i = int(floor(y));
                        float a = float(mixed(uvec3(uint(i), which, 29u)) & 65535u) / 32767.5 - 1.0, b = float(mixed(uvec3(uint(i + 1), which, 29u)) & 65535u) / 32767.5 - 1.0;
                        return vec2(mix(a, b, y - float(i)), b - a);
                    }
                    vec2 strays(float y, uint which) {
                        vec2 a = jags(y * 0.85, which), b = jags(y * 2.3, which + 1u), c = jags(y * 5.7, which + 2u);
                        return vec2(a.x * 0.44 + b.x * 0.22 + c.x * 0.09, a.y * 0.374 + b.y * 0.506 + c.y * 0.513);
                    }
                    // how bright a thread of lightning is so far beside its middle, where it is so steep; x: the thread, y: the air round it; px: a pixel
                    vec2 thread(float off, float steep, float px) {
                        float w = max(0.020, 0.8 * px);
                        return vec2(exp(-sq(off / w) / (1.0 + steep * steep)) * 0.020 / w, 0.055 * exp(-9.0 * off) * (1.0 - smoothstep(0.55, 1.0, off)));
                    }
                    void main() {
                        vec3 c = vLight;
                        float k, px = fwidth(vAt.x);
                        if (vKind.x > 8.9) {
                            // (u: from its heel to its tip; v: from now back to the moment before)
                            float strip = floor(vKind.x + 0.01) - 9.0, u = (strip + vAt.x * 0.5 + 0.5) * 0.25, v = vAt.y * 0.5 + 0.5, left = (vKind.x - 9.0 - strip) / 0.9;
                            float lines = clamp(0.62 + 0.55 * wave(vec3(u * 9.0, 0.5, 3.5)) + 0.35 * wave(vec3(u * 31.0, 7.5, 1.5)), 0.12, 1.6);
                            k = sq(mix(1.0, left, v)) * lines * smoothstep(0.0, 0.22, u) * (0.30 + 0.70 * u * u) * (smoothstep(1.0, 0.955, u) + 1.4 * exp(-sq((u - 0.955) / 0.022)));
                        } else if (vKind.x > 7.5) {
                            float v = vAt.y * 0.5 + 0.5, up = v * vKind.z, t = uEye.w, n = vKind.y * 91.0, most = max(vLight.r, max(vLight.g, vLight.b));
                            float a = wave(vec3(vAt.x * 1.0 + n, up * 0.75 - t * 4.2, n + t * 0.5)), b = wave(vec3(vAt.x * 2.6 - n, up * 1.7 - t * 7.6, n * 1.7 + t * 0.9));
                            float u = vAt.x + 0.24 * a * v;
                            // (the farther up the more it is torn apart)
                            float heat = (1.0 - 0.95 * v - (0.55 + 0.9 * v) * u * u + (0.52 * a + 0.36 * b) * (0.35 + v)) * smoothstep(0.0, 0.30, v - 0.10 * b - 0.10 * u * u);
                            c = vLight / max(most, 1e-5);
                            c = mix(c * c, pow(c, vec3(0.72)), smoothstep(0.30, 0.95, heat)) * most;
                            k = smoothstep(0.04, 0.50, heat) * (0.30 + 0.90 * max(heat, 0.0)) * smoothstep(1.0, 0.78, abs(vAt.x)) * smoothstep(1.0, 0.86, v);
                        } else if (vKind.x > 6.5) {
                            // as the room's own fires burn (Flames)
                            float u = vAt.x, v = vAt.y * 0.5 + 0.5, t = uEye.w * 0.9, n = vKind.y * 91.0, most = max(vLight.r, max(vLight.g, vLight.b));
                            float a = wave(vec3(u * 0.9 + n, v * 1.7 - t * 1.5, n + t * 0.21)), b = wave(vec3(u * 1.7 - n, v * 2.6 - t * 2.4, n * 1.7 + t * 0.33));
                            float wide = 0.62 * sqrt(clamp(v * 9.0, 0.0, 1.0)) * pow(clamp(1.0 - v, 0.0, 1.0), 0.75) * (1.0 + 0.45 * b * v);
                            float heat = clamp(1.0 - abs(u + a * 0.42 * v) / max(wide, 1e-3), 0.0, 1.0);
                            heat = pow(clamp(heat * 1.8, 0.0, 1.0), 1.2) * clamp(1.25 - v * 1.05 + 0.6 * b * v, 0.0, 1.0);
                            c = vLight / max(most, 1e-5);
                            c = mix(c * c, pow(c, vec3(0.65)), clamp(heat * 1.5 - 0.25, 0.0, 1.0)) * most;
                            k = sq(clamp(heat * 1.7, 0.0, 1.0));
                        } else if (vKind.x > 5.5) {
                            float r = length(vAt), n = vKind.y * 97.0;
                            vec2 way = vAt / max(r, 1e-4);
                            float in_ = (1.0 - r) / max(vKind.z, 1e-3) + 0.16 * wave(vec3(way * 1.7 + n, n));
                            k = r >= 1.0 ? 0.0 : smoothstep(0.0, 0.16, in_) * exp(-2.6 * max(in_ - 0.16, 0.0)) * smoothstep(1.0, 0.985, r);
                            // (torn into rays, for it is air and dust that runs out)
                            k *= clamp(0.55 + 0.50 * wave(vec3(way * 9.0 - n, r * 1.3)) + 0.35 * wave(vec3(way * 21.0 + n, r * 2.1)), 0.05, 1.7);
                            // (one that runs over the player is not to blind them)
                            k *= 0.06 + 0.94 * smoothstep(0.4, 5.0, vDepth);
                        } else if (vKind.x > 4.5) {
                            // (it is brighter at one moment than at the next, and pinned down at both ends)
                            float jump = floor(uEye.w * 30.0 + vKind.y * 13.0), far = vKind.z, y = (vAt.y * 0.5 + 0.5) * (far + 2.0) - 1.0;
                            uint which = mixed(uvec3(uint(int(jump)), uint(vKind.y * 65535.0), 7u)) & 0xFFFFFFu;
                            float ends = smoothstep(0.0, 1.0, y) * smoothstep(0.0, 1.0, far - y), beat = 0.45 + 0.75 * float(which & 255u) / 255.0;
                            vec2 p = strays(y, which);
                            vec2 all = thread(abs(vAt.x - p.x * ends), p.y * ends, px);
                            k = y < -0.1 || y > far + 0.1 ? 0.0 : all.x + all.y;
                            for (int i = 0; i < 3 + uNoUnroll; i++) {
                                // threads of it that leave it on the way
                                uint b = mixed(uvec3(which, uint(i), 3u));
                                float from = far * (0.12 + 0.70 * float(b & 255u) / 255.0), on = y - from, runs = min(1.2 + 2.6 * float(b >> 8u & 255u) / 255.0, far * 0.45);
                                if (on < 0.0 || on > runs) continue;
                                float leans = (float(b >> 16u & 255u) / 255.0 - 0.5) * 1.5;
                                vec2 q = strays(y, b & 0xFFFFFFu) - vec2(strays(from, b & 0xFFFFFFu).x, 0.0);
                                q = q * smoothstep(0.0, 0.8, on) * 0.8 + vec2(leans * on, leans);
                                all = thread(abs(vAt.x - strays(from, which).x * ends - q.x), q.y, px);
                                k += (all.x + all.y * smoothstep(0.0, 0.8, on)) * 0.5 * sq(1.0 - on / runs);
                            }
                            k *= beat * smoothstep(1.0, 0.8, abs(vAt.x));
                            c = mix(vLight, vec3(max(vLight.r, max(vLight.g, vLight.b))), clamp(k * 0.8, 0.0, 0.8));
                        } else if (vKind.x < 1.5) {
                            k = vKind.x > 0.5 ? sq(max(1.0 - dot(vAt, vAt), 0.0)) : sq(1.0 - vAt.x * vAt.x) * (1.0 - pow(abs(vAt.y), 6.0));
                        } else if (vKind.x > 3.5) {
                            float v = vAt.y * 0.5 + 0.5, drift = wave(vec3(vAt.x * 0.8, v * 5.0 - uEye.w * 0.5, vKind.y * 97.0));
                            k = pow(1.0 - v, 1.7) * smoothstep(0.0, 0.13, v + 0.05 * vAt.x * vAt.x - 0.01) * (0.30 * sq(1.0 - vAt.x * vAt.x) + 0.70 * exp(-22.0 * vAt.x * vAt.x)) * max(1.0 + 0.55 * drift, 0.0);
                        } else {
                            float n = vKind.y * 97.0, t = uEye.w * 9.0, heat;
                            if (vKind.x < 2.5) {
                                float r = length(vAt);
                                vec2 way = vAt / max(r, 1e-4);
                                // (round it goes the noise: a few long points, and short ones between)
                                float point = wave(vec3(way * 1.15 + n, n * 1.7)) + 0.6 * wave(vec3(way * 2.9 - n, n * 0.7));
                                float reach = 0.34 + 0.60 * smoothstep(-0.25, 1.05, point);
                                heat = 1.0 - r / reach + 0.30 * wave(vec3(vAt * 3.1 + n, n + t)) * r;
                            } else {
                                float v = vAt.y * 0.5 + 0.5, a = wave(vec3(vAt.x * 0.7 + n, v * 2.3 - t, n)), b = wave(vec3(vAt.x * 1.9 - n, v * 4.6 - t * 1.7, n * 1.7));
                                float wide = 0.80 * sqrt(clamp(v * 7.0, 0.0, 1.0)) * pow(1.0 - v, 0.65) * (1.0 + 0.40 * b * v);
                                heat = (1.0 - abs(vAt.x + 0.40 * a * v) / max(wide, 1e-3)) * clamp(1.25 - v + 0.45 * b * v, 0.0, 1.0);
                            }
                            heat = clamp(heat, 0.0, 1.0);
                            k = smoothstep(0.0, 0.45, heat) * (0.35 + 1.4 * heat);
                            float most = max(vLight.r, max(vLight.g, vLight.b));
                            c = mix(vLight, pow(vLight / max(most, 1e-5), vec3(0.25)) * most, smoothstep(0.25, 0.80, heat));
                        }
                        if (k <= 0.0 || hidden()) discard;
                        oLight = vec4(c * (k * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a), 0.0);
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

        void draw(Streaks s, float pixelX, float pixelY) {
            if (s.count == 0) return;
            data.clear();
            data.put(s.all, 0, s.count * NUMBERS).flip();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, data);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            shader.use();
            shader.set("uPixel", pixelX, pixelY);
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
