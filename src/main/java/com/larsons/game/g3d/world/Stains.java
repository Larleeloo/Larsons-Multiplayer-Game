package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What a blast leaves on whatever is there: soot with embers in it, frost, the branching burns of lightning, dust blown off in a star. Each lies
 * over all that is solid in a flat box round it, however that is shaped: it is looked up in the picture's depth, and the light that is there
 * already is dimmed or brightened. (The marks of single shots go deeper: {@link Marks}.) Whoever plays the game says every frame which there
 * are, for they fade and melt.
 */
public final class Stains {

    /** The kinds of them. */
    public static final int SOOT = 0, FROST = 1, BURN = 2, STAR = 3;

    private static final int NUMBERS = 12;
    /** The most that are drawn in one frame. */
    static final int MOST = 128;

    private final float[] all = new float[MOST * NUMBERS];
    private int count;

    /** Nothing: another frame. */
    public void clear() {
        count = 0;
    }

    /**
     * One of this {@code kind} at (x, y, z) on what faces the way (nx, ny, nz), {@code wide} metres from its middle to its rim, reaching {@code high}
     * metres up from there and down. {@code much}, 0 to 1: how much of it is left; {@code glow}: how much it still shines; {@code own}: which of many
     * shapes it has.
     */
    public void put(int kind, double x, double y, double z, double nx, double ny, double nz, double wide, double high, double much, double glow, double own) {
        if (count == MOST || much <= 0.003) return;
        int o = count++ * NUMBERS;
        all[o] = (float) x;
        all[o + 1] = (float) y;
        all[o + 2] = (float) z;
        all[o + 3] = (float) wide;
        all[o + 4] = (float) nx;
        all[o + 5] = (float) ny;
        all[o + 6] = (float) nz;
        all[o + 7] = (float) high;
        all[o + 8] = kind;
        all[o + 9] = (float) much;
        all[o + 10] = (float) glow;
        all[o + 11] = (float) own;
    }

    /** What draws them. */
    static final class Drawn implements AutoCloseable {

        private final Shader shader;
        private final int vao, buffer;
        private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * NUMBERS);

        Drawn() {
            shader = Glsl.link("world stains", "#define SHADE 1\n#define FOG_POWER 1.6\n", Glsl.FRAME + """
                    layout(location = 0) in vec4 aMid;      // where, and how wide
                    layout(location = 1) in vec4 aWay;      // the way what it lies on faces; w: how high it reaches
                    layout(location = 2) in vec4 aHow;      // which kind, how much of it is left, how much it shines, which shape
                    flat out vec3 vMid, vSide, vWay, vFar, vAll;
                    flat out vec4 vHow;
                    """ + Glsl.LIGHT + Glsl.SOFT + Particles.AROUND + """
                    void main() {
                        vec3 way = aWay.xyz, side = normalize(cross(way, abs(way.y) < 0.9 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0))), up = cross(side, way);
                        // the fourteen corners of a strip that goes once round a box, and is seen from inside
                        int r = int(gl_VertexID > 6), i = r == 1 ? 13 - gl_VertexID : gl_VertexID;
                        vec3 c = vec3(float(int(i < 3 || i == 4)), float(r ^ int(i > 0 && i < 4)), float(r ^ int(i < 2 || i > 5))) * 2.0 - 1.0;
                        gl_Position = uViewProj * vec4(aMid.xyz + (side * c.x + up * c.z) * aMid.w + way * (c.y * aWay.w), 1.0);
                        vMid = aMid.xyz;
                        vSide = side;
                        vWay = way;
                        vFar = vec3(aMid.w, aWay.w, aMid.w);
                        vHow = aHow;
                        // (the light in its middle does for all of it)
                        vec3 at = aMid.xyz + way * 0.25;
                        vAll = around(at, uViewProj * vec4(at, 1.0));
                    }
                    """, Glsl.FRAME + Glsl.FOG + """
                    flat in vec3 vMid, vSide, vWay, vFar, vAll;
                    flat in vec4 vHow;
                    uniform sampler3D uNoise;
                    uniform sampler2D uDepth;
                    layout(location = 0) out vec4 oLight;
                    float rnd(int i, float own) { return fract(sin(float(i) * 12.9898 + own * 78.233) * 43758.5453); }
                    // lines that run out from the middle and stray, so many: how much of one is here (at: the angle; r: how far out)
                    float runs(float at, float r, int many, float own, float strays, float wide) {
                        float k = 0.0;
                        for (int i = 0; i < many + uNoUnroll; i++) {
                            float a = (float(i) + 0.75 * rnd(i, own)) * 6.2832 / float(many), far = 0.45 + 0.50 * rnd(i + 31, own);
                            a += strays * ((texture(uNoise, vec3(r * 0.42, float(i) * 0.173 + own, own * 3.7)).r - 0.5) * 2.6 + (texture(uNoise, vec3(r * 1.7, own * 5.1, float(i) * 0.31)).r - 0.5) * 0.9);
                            float off = abs(mod(at - a + 3.1416, 6.2832) - 3.1416) * r, w = wide * (1.0 - 0.8 * r / far);
                            k = max(k, (1.0 - smoothstep(0.5 * w, w, off)) * step(r, far));
                            // (each parts once on its way)
                            float part = far * (0.25 + 0.4 * rnd(i + 57, own)), over = r - part;
                            if (over > 0.0) {
                                off = abs(mod(at - a - (rnd(i + 83, own) < 0.5 ? -1.0 : 1.0) * 0.9 * over / max(r, 0.05) + 3.1416, 6.2832) - 3.1416) * r;
                                k = max(k, (1.0 - smoothstep(0.35 * w, 0.75 * w, off)) * step(over, far * 0.45));
                            }
                        }
                        return k;
                    }
                    void main() {
                        vec2 screen = gl_FragCoord.xy * uScreen.zw;
                        float d = textureLod(uDepth, screen, 0.0).r;
                        vec4 at = uInvViewProj * vec4(vec3(screen, d) * 2.0 - 1.0, 1.0);
                        at /= at.w;
                        // (only on what faces about the same way: not on the feet of whoever walks through)
                        vec3 faces = cross(dFdx(at.xyz), dFdy(at.xyz));
                        float flat_ = smoothstep(0.20, 0.55, abs(dot(faces, vWay)) / max(length(faces), 1e-9));
                        if (!gl_FrontFacing || d >= 1.0) discard;
                        vec3 o = at.xyz - vMid, q = vec3(dot(o, vSide), dot(o, vWay), dot(o, cross(vSide, vWay))) / vFar;
                        float r = length(q.xz);
                        if (r >= 1.0 || abs(q.y) >= 1.0) discard;
                        float own = vHow.w * 7.0, z = metres(d), stays = (1.0 - smoothstep(0.55, 1.0, abs(q.y))) * flat_, k = 1.0;
                        vec2 way = q.xz / max(r, 1e-3);
                        // (uneven round it, and all over)
                        float ray = texture(uNoise, vec3(way * 0.11 + own, own * 0.7)).r - 0.5, rays = texture(uNoise, vec3(way * 0.42 - own, r * 0.08 + own)).r - 0.5;
                        vec3 p = at.xyz + own;
                        float n = texture(uNoise, p * 0.19).r - 0.5, fine = texture(uNoise, p.zxy * 0.83).r - 0.5, grain = texture(uNoise, p * 3.7).r - 0.5;
                        vec3 light = vec3(0.0);
                        if (vHow.x < 0.5) {
                            float far = r * (1.0 + 1.5 * ray + 0.8 * rays), much = smoothstep(1.0, 0.10, far) * (0.95 + 0.9 * n + 0.5 * fine) * vHow.y * stays;
                            k = 1.0 - 0.93 * clamp(much, 0.0, 1.0);
                            // embers in it, that die one after the other
                            float ember = smoothstep(0.10, 0.22, fine + 0.7 * grain + 0.28 * (vHow.z - 0.75)) * smoothstep(0.75, 0.15, far) * vHow.z;
                            light = vec3(1.0, 0.24, 0.03) * (ember * stays * (3.4 + 1.6 * sin(uEye.w * 9.0 + n * 40.0)));
                        } else if (vHow.x < 1.5) {
                            // feathers of ice that grow outward
                            float feather = 1.0 - smoothstep(0.0, 0.075, abs(texture(uNoise, vec3(way * 0.62 + own, r * 0.30)).r - 0.5 + 0.5 * fine)), vein = 1.0 - smoothstep(0.0, 0.05, abs(texture(uNoise, p.yzx * 0.55).r - 0.5));
                            float much = smoothstep(0.0, 0.40, (1.0 - r) * 1.5 - 0.42 + 1.9 * n + 1.1 * rays + 0.22 * feather - 1.1 * (1.0 - vHow.y)) * stays;
                            much *= 0.60 + 0.25 * feather + 0.20 * vein + 0.5 * grain;
                            k = 1.0 - 0.60 * clamp(much, 0.0, 1.0);
                            vec3 V = normalize(uEye.xyz - at.xyz);
                            float glint = pow(clamp(texture(uNoise, p * 5.3 + V * 0.6).r * 1.45, 0.0, 1.0), 14.0);
                            light = vec3(0.60, 0.80, 1.0) * (much * 1.15) * (vAll * (1.0 + 9.0 * glint) + vec3(0.02, 0.05, 0.09) * vHow.z);
                        } else if (vHow.x < 2.5) {
                            float line = runs(atan(q.z, q.x), r, 9, vHow.w, 0.55, 0.055), jump = floor(uEye.w * 24.0), beat = 0.35 + 0.65 * fract(jump * 0.6180 + 5.0 * r);
                            float burnt = clamp(line * 0.85 + smoothstep(0.32, 0.0, r * (1.0 + 1.5 * rays)) * 0.9, 0.0, 1.0) * vHow.y * stays;
                            k = 1.0 - 0.85 * burnt;
                            light = vec3(1.0, 0.68, 0.20) * (line * vHow.z * beat * stays * 6.0);
                        } else {
                            // dust gone in rays, and stone that has cracked
                            float crack = runs(atan(q.z, q.x), r * 1.5, 7, vHow.w, 0.22, 0.032), bare = smoothstep(0.02, 0.16, ray * 0.6 + rays + 0.10) * smoothstep(1.0, 0.35, r) * smoothstep(0.02, 0.25, r);
                            float heap = smoothstep(0.55, 0.80, r) * smoothstep(1.0, 0.85, r) * clamp(0.5 + 2.2 * n + 1.4 * rays, 0.0, 1.0);
                            k = (1.0 - 0.72 * crack * vHow.y * stays) * (1.0 + (0.38 * bare + 0.18 * heap) * vHow.y * stays);
                        }
                        vec4 fog = fogTo(screen, z);
                        // (what was there has the fog before it in it already, and that stays as it is)
                        oLight = vec4(light * fog.a + fog.rgb * (1.0 - k), k);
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

        /** Over what is solid, whose depth is in its place already, before anything one sees through. */
        void draw(Stains s) {
            if (s.count == 0) return;
            data.clear();
            data.put(s.all, 0, s.count * NUMBERS).flip();
            glBindBuffer(GL_ARRAY_BUFFER, buffer);
            glBufferData(GL_ARRAY_BUFFER, (long) MOST * NUMBERS * 4, GL_STREAM_DRAW);
            glBufferSubData(GL_ARRAY_BUFFER, 0, data);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            shader.use();
            glDisable(GL_DEPTH_TEST);
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_SRC_ALPHA);
            glBindVertexArray(vao);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 14, s.count);
            glBindVertexArray(0);
            glDisable(GL_BLEND);
            glEnable(GL_DEPTH_TEST);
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
