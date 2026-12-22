package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What hangs and flies in the air: embers over a fire and the smoke that leaves it, dust in a moonbeam, sparks and
 * chips where a shot goes in. None of it is kept count of: where each one is follows from the time and its own number, so
 * the card works it all out and hundreds of them cost the game nothing.
 */
final class Particles implements AutoCloseable {

    /** How many embers and puffs of smoke a fire has, how many specks of dust a beam, at {@link Quality#HIGH}. */
    private static final int EMBERS = 26, PUFFS = 9, DUST = 900;
    /** What flies out of one shot's mark; how many shots are remembered; how long it is seen, seconds. */
    private static final int CHIPS = 14, SHOTS = 48;
    private static final float SEEN = 1.4f;
    private static final int NUMBERS = 8;

    private static final String VERTEX = """
            layout(location = 0) in vec4 aFrom;     // where it comes from, and its own number (0 to 1)
            layout(location = 1) in vec4 aMore;     // embers and smoke: how large the fire; chips: the way out, and when
            """;

    /** How much light all lamps near a place send through it, from everywhere on the whole; clip: where it is on the screen. */
    static final String AROUND = """
            vec3 around(vec3 at, vec4 clip) {
                vec3 e = softAll(at);
                if (clip.w <= 0.05) return e;
                ivec2 c = cellAt(clamp(clip.xy / clip.w * 0.5 + 0.5, 0.0, 0.999) * uScreen.xy, clip.w);
                for (int i = 0; i < c.y + uNoUnroll; i++) {
                    int l = int(texelFetch(uCells, c.x + i).r) * 5;
                    vec4 p = texelFetch(uLamps, l);
                    vec3 to = p.xyz - at;
                    float d2 = dot(to, to);
                    if (d2 > p.w * p.w) continue;
                    e += texelFetch(uLamps, l + 1).rgb * (fade(d2 + 0.02, p.w) * aimed(texelFetch(uLamps, l + 2), to * inversesqrt(d2 + 1e-6)) / (4.0 * PI));
                }
                return e;
            }
            """;

    /** Whether something stands before a fragment: what is in the air is laid over the finished world, and looks for itself. */
    static final String HIDDEN = """
            uniform sampler2D uDepth;
            bool hidden() { return gl_FragCoord.z > textureLod(uDepth, gl_FragCoord.xy * uScreen.zw, 0.0).r; }
            """;

    private final Quality quality;
    private final Shader ember, smoke, dust, chips;
    private final int vao, buffer, chipVao, chipBuffer;
    private int embers, puffs, motes, shot;
    private double lastShot = -1e9;
    private final float[] beamFrom = new float[3], beamTo = new float[3];
    private float beamWide, shaft;
    private final FloatBuffer chipData = MemoryUtil.memAllocFloat(CHIPS * NUMBERS);

    Particles(Quality q) {
        quality = q;
        String defines = "#define SHADE 1\n#define FOG_POWER 1.6\n";
        // a drop of light, drawn out along the way it flies, never thinner than a pixel
        String streak = """
                uniform vec2 uPixel;        // how large a pixel is, a metre off
                vec4 streak(vec3 at, vec3 along, float wide, out float dim) {
                    vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                    vec3 to = at - uEye.xyz;
                    float far = length(to), least = 1.1 * far * uPixel.y, w = max(wide, least);
                    dim = wide / w;
                    vec3 side = normalize(cross(to, along) + vec3(1e-6, 0.0, 0.0));
                    vAt = c;
                    return uSteady * vec4(at + side * (c.x * w) + along * (c.y * 0.5) + normalize(along + vec3(0.0, 1e-6, 0.0)) * (c.y * w), 1.0);
                }
                """;
        String speck = HIDDEN + """
                in vec2 vAt;
                in float vDepth;
                flat in vec3 vLight;
                layout(location = 0) out vec4 oLight;
                void main() {
                    float r = dot(vAt, vAt);
                    if (r > 1.0 || hidden()) discard;
                    oLight = vec4(vLight * (sq(1.0 - r) * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a), 0.0);
                }
                """;
        ember = Glsl.link("world embers", defines, VERTEX + Glsl.FRAME + """
                out vec2 vAt;
                out float vDepth;
                flat out vec3 vLight;
                uniform sampler3D uNoise;
                """ + streak + """
                vec3 path(float t, vec4 r) {
                    vec3 p = aFrom.xyz + vec3(r.x - 0.5, 0.0, r.y - 0.5) * (0.34 * aMore.x);
                    float up = (0.7 + 0.9 * r.z) * t;
                    vec3 q = vec3(p.x * 0.4 + r.w * 5.0, p.y * 0.4 + up * 0.55, p.z * 0.4 + r.x * 3.0);
                    vec3 push = vec3(textureLod(uNoise, q / 16.0 * 1.6, 0.0).r, textureLod(uNoise, q.zxy / 16.0 * 1.6 + 0.3, 0.0).r, textureLod(uNoise, q.yzx / 16.0 * 1.6 + 0.7, 0.0).r) - 0.5;
                    return p + vec3(0.0, up, 0.0) + push * vec3(2.6, 0.9, 2.6) * up;
                }
                void main() {
                    float life = 1.6 + 2.2 * fract(aFrom.w * 7.13), clock = uEye.w / life + aFrom.w * 11.0, age = fract(clock);
                    uint h = mixed(uvec3(uint(aFrom.w * 65535.0), uint(int(clock)), 11u));
                    vec4 r = vec4(float(h & 255u), float(h >> 8u & 255u), float(h >> 16u & 255u), float(h >> 24u)) / 255.0;
                    float t = age * life;
                    vec3 at = path(t, r), next = path(t + 0.02, r);
                    float dim, glow = smoothstep(0.0, 0.05, age) * pow(1.0 - age, 1.4) * (0.65 + 0.35 * sin(uEye.w * (17.0 + 20.0 * r.x) + r.y * 6.28));
                    gl_Position = streak(at, next - at, 0.0022 + 0.0024 * r.z, dim);
                    vDepth = gl_Position.w;
                    vLight = mix(vec3(1.0, 0.16, 0.02), vec3(1.0, 0.45, 0.11), glow) * (42.0 * glow * dim);
                }
                """, Glsl.FRAME + Glsl.FOG + speck);
        dust = Glsl.link("world dust", defines, VERTEX + Glsl.FRAME + Glsl.LIGHT + """
                out vec2 vAt;
                out float vDepth;
                flat out vec3 vLight;
                uniform vec3 uFrom, uTo;
                uniform float uWide, uShaft;
                """ + streak + """
                void main() {
                    // somewhere in the beam, drifting; one that leaves it is not seen
                    vec3 way = uTo - uFrom, side = normalize(cross(way, vec3(0.31, 0.2, 0.93))), other = normalize(cross(way, side));
                    float t = uEye.w;
                    vec2 o = fract(aFrom.xy + vec2(0.0061, 0.0043) * t * (aFrom.w - 0.3)) * 2.0 - 1.0;
                    float down = fract(aFrom.z + 0.0035 * t * (0.6 + aFrom.w));
                    vec3 at = uFrom + way * down + (side * o.x + other * o.y) * uWide
                            + 0.05 * vec3(sin(t * 0.7 + aFrom.w * 40.0), sin(t * 0.5 + aFrom.w * 70.0), sin(t * 0.6 + aFrom.w * 90.0));
                    vec3 L = uMoonWay.xyz - at;
                    float d2 = dot(L, L), k = smoothstep(0.0, 1.0, (dot(-L, uMoonCone.xyz) / sqrt(d2) - uMoonCone.w) / ((1.0 - uMoonCone.w) * 0.5)) / d2;
                    if (uShaft > 0.0) k *= shaft(at, uShaft);
                    vec4 q = uMoonMap * vec4(at, 1.0);
                    q.xyz /= q.w;
                    if (k > 0.0) k *= any(lessThan(q.xy, uMoonBox.xy)) || any(greaterThan(q.xy, uMoonBox.zw)) ? 0.0 : textureLod(uShadows, q.xyz, 0.0);
                    float dim, far = length(at - uEye.xyz);
                    gl_Position = k <= 0.0 ? vec4(0.0, 0.0, -2.0, 1.0) : streak(at, vec3(0.0, 0.0005, 0.0), 0.0009 + 0.0008 * fract(aFrom.w * 13.7), dim);
                    vDepth = gl_Position.w;
                    // (each turns, and so glints and is gone)
                    vLight = uMoonColour.rgb * (k * dim * smoothstep(0.25, 0.7, far) * 0.5 * (0.35 + 0.65 * sq(sin(t * (0.8 + aFrom.w) + aFrom.w * 60.0))));
                }
                """, Glsl.FRAME + Glsl.FOG + speck);
        smoke = Glsl.link("world smoke", defines, VERTEX + Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + AROUND + """
                out vec2 vAt;
                out float vDepth, vThick;
                flat out vec3 vLight;
                flat out vec2 vOwn;
                uniform sampler3D uNoise;
                void main() {
                    float life = 5.5 + 2.0 * fract(aFrom.w * 7.13), clock = uEye.w / life + aFrom.w * 11.0, age = fract(clock);
                    uint h = mixed(uvec3(uint(aFrom.w * 65535.0), uint(int(clock)), 17u));
                    vec4 r = vec4(float(h & 255u), float(h >> 8u & 255u), float(h >> 16u & 255u), float(h >> 24u)) / 255.0;
                    vec3 at = aFrom.xyz + vec3(r.x - 0.5, 0.0, r.y - 0.5) * (0.2 * aMore.x);
                    float up = (0.45 + 2.3 * age - 0.5 * age * age) * (0.7 + 0.3 * aMore.x);
                    vec3 q = vec3(at.x, up * 0.7 - uEye.w * 0.2, at.z) / 16.0;
                    at += vec3(textureLod(uNoise, q, 0.0).r - 0.5, 0.0, textureLod(uNoise, q.zxy + 0.4, 0.0).r - 0.5) * (2.2 * up) + vec3(uWeather.y, 0.0, uWeather.z) * (up * 3.0);
                    at.y += up;
                    float size = (0.13 + 0.62 * age) * aMore.x, turn = r.z * 6.28 + (r.w - 0.5) * age * 2.0;
                    vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                    vec3 to = normalize(uEye.xyz - at), side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0)), top = cross(to, side);
                    vec4 mid = uSteady * vec4(at, 1.0);
                    vLight = around(at, mid) * 0.42;
                    vAt = c;
                    vOwn = r.zw * 7.0 + vec2(turn, age * 0.5);
                    vThick = 0.30 * smoothstep(0.0, 0.12, age) * sq(1.0 - age);
                    gl_Position = uSteady * vec4(at + (side * (c.x * cos(turn) - c.y * sin(turn)) + top * (c.x * sin(turn) + c.y * cos(turn))) * size, 1.0);
                    vDepth = gl_Position.w;
                }
                """, Glsl.FRAME + Glsl.FOG + """
                in vec2 vAt;
                in float vDepth, vThick;
                flat in vec3 vLight;
                flat in vec2 vOwn;
                uniform sampler3D uNoise;
                uniform sampler2D uDepth;
                layout(location = 0) out vec4 oLight;
                void main() {
                    float n = texture(uNoise, vec3(vAt * 0.09 + vOwn, vOwn.y * 0.3)).r * 0.65 + texture(uNoise, vec3(vAt * 0.23 - vOwn, vOwn.x)).r * 0.35;
                    float a = vThick * smoothstep(0.0, 1.0, 1.35 - length(vAt) * 1.25 + (n - 0.5) * 2.4) * smoothstep(1.0, 0.7, length(vAt));
                    vec2 screen = gl_FragCoord.xy * uScreen.zw;
                    // it does not end in a line where it meets a wall, nor at the eye
                    a *= clamp((metres(textureLod(uDepth, screen, 0.0).r) - vDepth) * 3.0, 0.0, 1.0) * clamp(vDepth * 1.5 - 0.3, 0.0, 1.0);
                    if (a <= 0.002) discard;
                    vec4 fog = fogTo(screen, vDepth);
                    oLight = vec4((vLight * fog.a + fog.rgb) * a, a);
                }
                """);
        chips = Glsl.link("world chips", defines, VERTEX + Glsl.FRAME + """
                out vec2 vAt;
                out float vDepth;
                flat out vec3 vLight;
                """ + streak + """
                void main() {
                    float t = uEye.w - aMore.w, life = 0.25 + 0.55 * fract(aFrom.w * 9.7);
                    vec3 r = fract(aFrom.w * vec3(17.13, 41.7, 73.9)) * 2.0 - 1.0;
                    vec3 v = normalize(aMore.xyz * 1.15 + r) * (1.6 + 4.5 * fract(aFrom.w * 5.3));
                    float dim = 0.0, k = clamp(1.0 - t / life, 0.0, 1.0);
                    vec3 at = aFrom.xyz + v * t - vec3(0.0, 4.9 * t * t, 0.0);
                    gl_Position = t < 0.0 || k <= 0.0 ? vec4(0.0, 0.0, -2.0, 1.0) : streak(at, (v - vec3(0.0, 9.8 * t, 0.0)) * 0.012, 0.0013, dim);
                    vDepth = gl_Position.w;
                    vLight = mix(vec3(1.0, 0.22, 0.03), vec3(1.0, 0.75, 0.42), k * k) * (90.0 * k * k * dim);
                }
                """, Glsl.FRAME + Glsl.FOG + speck);
        int[] made = arrays(0);
        vao = made[0];
        buffer = made[1];
        made = arrays((long) SHOTS * CHIPS * NUMBERS * 4);
        chipVao = made[0];
        chipBuffer = made[1];
    }

    private static int[] arrays(long bytes) {
        int v = glGenVertexArrays(), b = glGenBuffers();
        glBindVertexArray(v);
        glBindBuffer(GL_ARRAY_BUFFER, b);
        if (bytes > 0) {
            FloatBuffer none = MemoryUtil.memCallocFloat((int) (bytes / 4));
            for (int i = 7; i < none.capacity(); i += NUMBERS) none.put(i, -1e6f);
            glBufferData(GL_ARRAY_BUFFER, none, GL_DYNAMIC_DRAW);
            MemoryUtil.memFree(none);
        }
        for (int i = 0; i < 2; i++) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, 4, GL_FLOAT, false, NUMBERS * 4, i * 16L);
            glVertexAttribDivisor(i, 1);
        }
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        return new int[]{v, b};
    }

    /** What the fires of a room send up, and the dust in its beam, from now on. */
    void set(List<RoomFile.Flame> flames, RoomFile.Beam beam) {
        List<RoomFile.Flame> fires = flames.stream().filter(RoomFile.Flame::fire).toList();
        int each = Math.max(4, Math.round(EMBERS * quality.particles)), some = Math.max(3, Math.round(PUFFS * Math.min(1, quality.particles)));
        embers = fires.size() * each;
        puffs = fires.size() * some;
        motes = beam == null ? 0 : Math.round(DUST * quality.particles);
        // embers, then smoke, then dust
        FloatBuffer b = MemoryUtil.memAllocFloat(Math.max(1, embers + puffs + motes) * NUMBERS);
        for (int kind = 0; kind < 2; kind++) {
            int i = 0;
            for (RoomFile.Flame f : fires) {
                for (int k = 0; k < (kind == 0 ? each : some); k++) {
                    // (puffs follow each other at even steps, embers come as they like)
                    double own = kind == 0 ? (++i * 0.6180339887) % 1 : ((k + 0.5) / some + i++ * 0.0137) % 1;
                    b.put(f.x()).put(f.y() + f.height() * (kind == 0 ? 0.35f : 0.8f)).put(f.z()).put((float) own);
                    b.put(f.height() / 0.72f).put(0).put(0).put(0);
                }
            }
        }
        for (int i = 1; i <= motes; i++) {
            b.put((float) (i * 0.7548776662 % 1)).put((float) (i * 0.5698402910 % 1)).put((float) (i * 0.3819660113 % 1)).put((float) (i * 0.6180339887 % 1));
            b.put(0).put(0).put(0).put(0);
        }
        b.flip();
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, b, GL_STATIC_DRAW);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(b);
        if (beam != null) {
            // the last seven metres of it
            float[] from = beam.from(), to = beam.to();
            double d = Math.sqrt(Math.pow(to[0] - from[0], 2) + Math.pow(to[1] - from[1], 2) + Math.pow(to[2] - from[2], 2)), k = Math.max(0, 1 - 7 / d);
            for (int i = 0; i < 3; i++) {
                beamFrom[i] = (float) (from[i] + (to[i] - from[i]) * k);
                beamTo[i] = to[i];
            }
            shaft = beam.shaft();
            beamWide = (float) (d * (shaft > 0 ? shaft : Math.tan(Math.toRadians(beam.cone()) / 2) * 0.8));
        }
        lastShot = -1e9;
    }

    /** Sparks and chips fly from (x, y, z) along the way it faces, at {@code time} (as {@link WorldRenderer#draw} counts it). */
    void shot(float[] at, float[] way, double time) {
        chipData.clear();
        for (int i = 0; i < CHIPS; i++) {
            chipData.put(at[0] + way[0] * 0.01f).put(at[1] + way[1] * 0.01f).put(at[2] + way[2] * 0.01f).put((float) (((shot * CHIPS + i) * 0.6180339887 + 0.01) % 1));
            chipData.put(way[0]).put(way[1]).put(way[2]).put((float) (time % 3600));
        }
        chipData.flip();
        glBindBuffer(GL_ARRAY_BUFFER, chipBuffer);
        glBufferSubData(GL_ARRAY_BUFFER, (long) (shot % SHOTS) * CHIPS * NUMBERS * 4, chipData);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        shot++;
        lastShot = time;
    }

    /** Smoke first, for it hides what is behind it; then all that only adds light. */
    void draw(double time, float pixelX, float pixelY) {
        boolean flying = time - lastShot < SEEN && time >= lastShot;
        if (embers + puffs + motes == 0 && !flying) return;
        glEnable(GL_BLEND);
        glBindVertexArray(vao);
        if (puffs > 0) {
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            smoke.use();
            part(embers, puffs);
        }
        glBlendFunc(GL_ONE, GL_ONE);
        if (embers > 0) {
            ember.use();
            ember.set("uPixel", pixelX, pixelY);
            part(0, embers);
        }
        if (motes > 0) {
            dust.use();
            dust.set("uPixel", pixelX, pixelY);
            dust.set("uFrom", beamFrom[0], beamFrom[1], beamFrom[2]);
            dust.set("uTo", beamTo[0], beamTo[1], beamTo[2]);
            dust.set("uWide", beamWide);
            dust.set("uShaft", shaft);
            part(embers + puffs, motes);
        }
        if (flying) {
            chips.use();
            chips.set("uPixel", pixelX, pixelY);
            glBindVertexArray(chipVao);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, SHOTS * CHIPS);
        }
        glDisable(GL_BLEND);
        glBindVertexArray(0);
    }

    /** {@code count} of the buffer's from {@code first} on (OpenGL 3.3 has no word for where to begin). */
    private void part(int first, int count) {
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        for (int i = 0; i < 2; i++) glVertexAttribPointer(i, 4, GL_FLOAT, false, NUMBERS * 4, first * NUMBERS * 4L + i * 16L);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    @Override
    public void close() {
        for (Shader s : new Shader[]{ember, smoke, dust, chips}) s.close();
        glDeleteVertexArrays(vao);
        glDeleteBuffers(buffer);
        glDeleteVertexArrays(chipVao);
        glDeleteBuffers(chipBuffer);
        MemoryUtil.memFree(chipData);
    }
}
