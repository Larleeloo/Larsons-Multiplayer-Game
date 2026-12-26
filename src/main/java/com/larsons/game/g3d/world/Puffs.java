package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What hangs and tumbles in the air for a moment, with the room's light on it: dust out of a grave, smoke at a muzzle, splinters
 * of stone, the burning clouds of a blast. Whoever plays the game moves it all and fills it in anew every frame, as with
 * {@link Streaks}, which are light themselves.
 */
public final class Puffs {

    private static final int NUMBERS = 12;
    /** The most that are drawn in one frame. */
    static final int MOST = 2048;

    private float[] all = new float[64 * NUMBERS];
    private int count;

    /** Nothing: another frame. */
    public void clear() {
        count = 0;
    }

    /**
     * A cloud {@code wide} metres to each side, turned by so much, that hides {@code thick} (0 to 1) of what is behind its middle, of this
     * colour. {@code own}: which of many shapes it has. {@code glow}: how much light of that colour it gives off besides.
     */
    public void cloud(double x, double y, double z, double wide, double turn, double thick, double r, double g, double b, double own, double glow) {
        put(x, y, z, wide, turn, thick, own, 0, r, g, b, glow);
    }

    /** A splinter, {@code wide} metres to each side; {@code glow}: how much light of its colour it gives off besides. */
    public void chip(double x, double y, double z, double wide, double turn, double r, double g, double b, double own, double glow) {
        put(x, y, z, wide, turn, 1, own, 1, r, g, b, glow);
    }

    /**
     * A cloud that burns, hiding {@code thick} of what is behind it: soot with fire in it, of this colour, paler where it is hotter. {@code heat}, 1:
     * all of it burns; less: only in its cracks; 0: it has burnt out, and is black smoke.
     */
    public void fire(double x, double y, double z, double wide, double turn, double thick, double r, double g, double b, double own, double heat) {
        put(x, y, z, wide, turn, thick, own, 2, r, g, b, heat);
    }

    private void put(double... numbers) {
        if (count == MOST) return;
        int o = count++ * NUMBERS;
        if (o + NUMBERS > all.length) all = Arrays.copyOf(all, all.length * 2);
        for (int i = 0; i < NUMBERS; i++) all[o + i] = (float) numbers[i];
    }

    /** What draws them. */
    static final class Drawn implements AutoCloseable {

        private final Shader shader;
        private final int vao, buffer;
        private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * NUMBERS);

        Drawn() {
            shader = Glsl.link("world puffs", "#define SHADE 1\n#define FOG_POWER 1.6\n", Glsl.FRAME + """
                    layout(location = 0) in vec4 aAt;       // where, and how wide
                    layout(location = 1) in vec4 aHow;      // how it is turned, how thick, which shape; w: 1 a splinter, 2 a cloud that burns
                    layout(location = 2) in vec4 aColour;   // w: how much light it gives off, or how hot it still is
                    out vec2 vAt;
                    out float vDepth;
                    out vec3 vLight;
                    flat out vec3 vHow;
                    flat out vec4 vFire;
                    """ + Glsl.LIGHT + Glsl.SOFT + Particles.AROUND + """
                    // the moon's light in the air at a place, from everywhere on the whole
                    vec3 moonAt(vec3 at) {
                        if (uMoonWay.w <= 0.0) return vec3(0.0);
                        float k = 1.0;
                        mat4 map = uMoonMap;
                        vec4 box = uMoonBox;
                        if (uMoonWay.w > 1.5) {
                            vec3 L = uMoonWay.xyz - at;
                            float d2 = dot(L, L);
                            k = smoothstep(0.0, 1.0, (dot(-L, uMoonCone.xyz) / sqrt(d2) - uMoonCone.w) / ((1.0 - uMoonCone.w) * 0.5)) / d2;
                        } else if (mapped(at, uNearMap, uNearBox)) {
                            map = uNearMap;
                            box = uNearBox;
                        }
                        vec4 q = map * vec4(at, 1.0);
                        q.xyz /= q.w;
                        bool out_ = any(lessThan(q.xy, box.xy)) || any(greaterThan(q.xy, box.zw));
                        if (k > 0.0) k *= out_ ? (uMoonWay.w > 1.5 ? 0.0 : 1.0) : textureLod(uShadows, q.xyz, 0.0);
                        return uMoonColour.rgb * (k / (4.0 * PI));
                    }
                    void main() {
                        vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                        vec3 to = normalize(uEye.xyz - aAt.xyz + vec3(0.0, 1e-5, 0.0)), side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0)), top = cross(to, side);
                        float s = sin(aHow.x), k = cos(aHow.x);
                        vec3 at = aAt.xyz + (side * (c.x * k - c.y * s) + top * (c.x * s + c.y * k)) * aAt.w;
                        gl_Position = uSteady * vec4(at, 1.0);
                        // (each corner has the light of its own place: so a cloud is bright toward a lamp and dark on the other side)
                        bool burns = aHow.w > 1.5;
                        // (and right beside a strong one it does not let all of that through)
                        vec3 light = (around(at, gl_Position) + moonAt(at)) * 2.2;
                        light /= 1.0 + max(light.r, max(light.g, light.b)) * 0.55;
                        vLight = (burns ? vec3(0.060, 0.055, 0.050) : aColour.rgb) * (light + (burns ? 0.0 : aColour.w));
                        vFire = aColour;
                        vAt = c;
                        vHow = aHow.yzw;
                        vDepth = gl_Position.w;
                    }
                    """, Glsl.FRAME + Glsl.FOG + """
                    in vec2 vAt;
                    in float vDepth;
                    in vec3 vLight;
                    flat in vec3 vHow;
                    flat in vec4 vFire;
                    uniform sampler3D uNoise;
                    uniform sampler2D uDepth;
                    layout(location = 0) out vec4 oLight;
                    void main() {
                        vec2 screen = gl_FragCoord.xy * uScreen.zw;
                        float behind = metres(textureLod(uDepth, screen, 0.0).r) - vDepth, a, bright = 1.0;
                        vec3 fire = vec3(0.0);
                        if (vHow.z > 1.5) {
                            vec2 own = vec2(vHow.y * 7.31, vHow.y * 3.17);
                            float big = texture(uNoise, vec3(vAt * 0.085 + own, own.y * 0.3)).r, small = texture(uNoise, vec3(vAt * 0.24 - own, own.x)).r, fine = texture(uNoise, vec3(vAt * 0.62 + own.yx, own.x * 1.7)).r;
                            float n = big * 0.55 + small * 0.30 + fine * 0.15, r = length(vAt);
                            a = vHow.x * smoothstep(0.0, 0.8, 1.22 - r * 1.25 + (n - 0.5) * 3.0) * smoothstep(1.0, 0.70, r);
                            a *= clamp(behind * 3.5, 0.0, 1.0) * clamp(vDepth * 1.5 - 0.3, 0.0, 1.0);
                            // it is hottest within, and where it is thickest; what cools first is what the air has got at
                            float hot = clamp(vFire.w * (1.45 - 0.55 * r) - 0.55 * (1.0 - vFire.w) + (n - 0.5) * 2.1, 0.0, 1.25);
                            float most = max(vFire.r, max(vFire.g, vFire.b));
                            vec3 c = vFire.rgb / max(most, 1e-5);
                            c = mix(c * c, mix(c, pow(c, vec3(0.40)), smoothstep(0.55, 1.15, hot)), smoothstep(0.10, 0.60, hot));
                            fire = c * (most * hot * hot * hot);
                            bright = 0.55 + 0.9 * n;
                        } else if (vHow.z > 0.5) {
                            // three edges, no two splinters alike and none of them straight, and two faces that stand differently in the light
                            if (behind < 0.0) discard;
                            float t = vHow.y * 6.2832;
                            vec2 at = vAt + (vec2(texture(uNoise, vec3(vAt * 0.16 + t, t * 0.7)).r, texture(uNoise, vec3(vAt * 0.16 - t, t * 1.3)).r) - 0.5) * 1.1;
                            float e = max(max(dot(at, vec2(cos(t), sin(t))), dot(at, vec2(cos(t + 1.7), sin(t + 1.7)))), max(dot(at, vec2(cos(t + 3.3), sin(t + 3.3))) * 1.5, dot(at, vec2(cos(t + 4.9), sin(t + 4.9))) * 1.2));
                            a = clamp((0.62 - e) / max(fwidth(e), 1e-4) + 0.5, 0.0, 1.0);
                            bright = dot(vAt, vec2(sin(t * 1.7), cos(t * 1.7))) > 0.1 ? 1.35 : 0.65;
                        } else {
                            vec2 own = vec2(vHow.y * 7.31, vHow.y * 3.17);
                            float n = texture(uNoise, vec3(vAt * 0.09 + own, own.y * 0.3)).r * 0.62 + texture(uNoise, vec3(vAt * 0.25 - own, own.x)).r * 0.38;
                            float r = length(vAt);
                            a = vHow.x * smoothstep(0.0, 1.0, 1.30 - r * 1.25 + (n - 0.5) * 2.6) * smoothstep(1.0, 0.65, r);
                            // it does not end in a line where it meets a wall, nor at the eye
                            a *= clamp(behind * 3.5, 0.0, 1.0) * clamp(vDepth * 1.5 - 0.3, 0.0, 1.0);
                            bright = 0.75 + 0.5 * n;
                        }
                        if (a <= 0.002) discard;
                        vec4 fog = fogTo(screen, vDepth);
                        oLight = vec4(((vLight * bright + fire) * fog.a + fog.rgb) * a, a);
                    }
                    """);
            vao = glGenVertexArrays();
            buffer = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            for (int i = 0; i < 3; i++) {
                glEnableVertexAttribArray(i);
                glVertexAttribPointer(i, 4, GL_FLOAT, false, NUMBERS * 4, i * 16L);
                glVertexAttribDivisor(i, 1);
            }
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
        }

        /** Over the world, the farthest first. {@code eye}: from where. */
        void draw(Puffs p, float[] eye) {
            if (p.count == 0) return;
            // (how far off, and which: one number to sort by)
            long[] order = new long[p.count];
            for (int i = 0; i < p.count; i++) {
                int o = i * NUMBERS;
                float x = p.all[o] - eye[0], y = p.all[o + 1] - eye[1], z = p.all[o + 2] - eye[2];
                order[i] = (long) Float.floatToIntBits(x * x + y * y + z * z) << 32 | i;
            }
            Arrays.sort(order);
            data.clear();
            for (int i = p.count - 1; i >= 0; i--) data.put(p.all, (int) order[i] * NUMBERS, NUMBERS);
            data.flip();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, data);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            shader.use();
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            glBindVertexArray(vao);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, p.count);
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
