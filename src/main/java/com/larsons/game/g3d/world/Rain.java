package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Rain: thousands of drops that fall through a box round the player and come in again at its top, and the splashes where
 * they land. A picture of the room from straight above, in the same map as the shadows, says where the sky is open: no
 * drop falls through a roof, and every splash is on whatever lies highest. (The rings on puddles are the water's own
 * business: {@code rings} in {@link Glsl#SURFACE}.)
 */
final class Rain implements AutoCloseable {

    /** Drops and splashes when it pours, at {@link Quality#HIGH}. */
    private static final int DROPS = 7000, SPLASHES = 1400;

    private static final String VERTEX = """
            layout(location = 0) in vec4 aOwn;
            uniform mat4 uAbove;        // from the world to its place in the picture from above
            uniform vec4 uAboveBox;
            uniform vec4 uAboveTop;     // the height of its top and its foot, metres; how high a texel's step may be
            uniform vec2 uPixel;
            // whether nothing hangs over this place
            float open(vec3 p) {
                vec4 q = uAbove * vec4(p, 1.0);
                if (any(lessThan(q.xy, uAboveBox.xy)) || any(greaterThan(q.xy, uAboveBox.zw))) return 1.0;
                return textureLod(uShadows, vec3(q.xy, q.z), 0.0);
            }
            """;

    private final Quality quality;
    private final Shader drops, splashes;
    private final int vao, buffer;
    private final int most;

    Rain(Quality q) {
        quality = q;
        String defines = "#define SHADE 1\n#define FOG_POWER 1.6\n";
        drops = Glsl.link("world rain", defines, Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Particles.AROUND + VERTEX + """
                out vec2 vAt;
                out float vDepth;
                flat out vec3 vLight;
                const vec3 BOX = vec3(20.0, 14.0, 20.0);
                void main() {
                    vec3 fall = vec3(uWeather.y * 14.0, -9.0 - 1.5 * aOwn.w, uWeather.z * 14.0);
                    vec3 low = uEye.xyz + uAhead.xyz * 6.0 - BOX * 0.5;
                    vec3 at = low + mod(aOwn.xyz * BOX + fall * uEye.w - low, BOX), along = fall * 0.019;
                    vec3 to = at - uEye.xyz;
                    float far = length(to), wide = 0.0011, w = max(wide, far * uPixel.y);
                    if (far < 0.35 || open(at + along * 0.5) < 0.5) {
                        gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
                        vAt = vec2(0.0);
                        vDepth = 1.0;
                        vLight = vec3(0.0);
                        return;
                    }
                    vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                    vec3 side = normalize(cross(to, along));
                    vec4 mid = uSteady * vec4(at, 1.0);
                    // (a drop bends the light of all that is round it toward the eye, most of what is behind it)
                    vLight = (around(at, mid) * 1.5 + (uMoonWay.w == 1.0 ? uMoonColour.rgb * 0.02 : vec3(0.0))) * (wide / w * 1.3 * smoothstep(12.0, 5.0, far) * smoothstep(0.35, 1.2, far));
                    vAt = c;
                    gl_Position = uSteady * vec4(at + side * (c.x * w) + along * (c.y * 0.5), 1.0);
                    vDepth = gl_Position.w;
                }
                """, Glsl.FRAME + Glsl.FOG + Particles.HIDDEN + """
                in vec2 vAt;
                in float vDepth;
                flat in vec3 vLight;
                layout(location = 0) out vec4 oLight;
                void main() {
                    if (hidden()) discard;
                    float a = (1.0 - vAt.x * vAt.x) * (1.0 - vAt.y * vAt.y);
                    oLight = vec4(vLight * (a * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a), 0.0);
                }
                """);
        splashes = Glsl.link("world splashes", defines, Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Particles.AROUND + VERTEX + """
                out vec2 vAt;
                out float vDepth, vAge;
                flat out vec3 vLight;
                flat out float vOwn;
                void main() {
                    float clock = uEye.w * (3.4 + aOwn.w) + aOwn.z * 9.0;
                    uint h = mixed(uvec3(uint(aOwn.x * 65535.0), uint(aOwn.y * 65535.0), uint(int(clock))));
                    float a = float(h & 4095u) / 4096.0 * 2.0 * PI, r = 10.0 * pow(float(h >> 12u & 4095u) / 4096.0, 0.7);
                    vec3 at = vec3(uEye.x + uAhead.x * 3.5 + cos(a) * r, 0.0, uEye.z + uAhead.z * 3.5 + sin(a) * r);
                    // how high the highest thing here is: halved and halved again
                    float low = uAboveTop.y, high = uAboveTop.x;
                    for (int i = 0; i < 12 + uNoUnroll; i++) {
                        at.y = (low + high) * 0.5;
                        if (open(at) > 0.5) high = at.y;
                        else low = at.y;
                    }
                    at.y = high;
                    vec3 to = at - uEye.xyz;
                    float far = length(to);
                    vec4 mid = uSteady * vec4(at, 1.0);
                    if (high <= uAboveTop.y + 0.02 || far < 0.5) mid.w = -1.0;
                    vec3 side = normalize(vec3(to.z, 0.0, -to.x));
                    vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
                    float size = max(0.030 + 0.025 * fract(aOwn.w * 7.7), far * uPixel.y * 3.0);
                    vAt = vec2(c.x * 2.0 - 1.0, c.y);
                    vAge = fract(clock);
                    vOwn = float(h >> 24u) / 255.0;
                    vLight = around(at + vec3(0.0, 0.05, 0.0), mid) * (0.9 * smoothstep(13.0, 6.0, far));
                    gl_Position = mid.w <= 0.0 ? vec4(0.0, 0.0, -2.0, 1.0) : uSteady * vec4(at + side * ((c.x - 0.5) * 2.0 * size) + vec3(0.0, c.y * size * 1.2, 0.0), 1.0);
                    vDepth = gl_Position.w;
                }
                """, Glsl.FRAME + Glsl.FOG + Particles.HIDDEN + """
                in vec2 vAt;
                in float vDepth, vAge;
                flat in vec3 vLight;
                flat in float vOwn;
                layout(location = 0) out vec4 oLight;
                void main() {
                    if (hidden()) discard;
                    // five droplets thrown up in a ring
                    float s = 0.0;
                    for (int i = 0; i < 5 + uNoUnroll; i++) {
                        float a = (float(i) + vOwn) * 1.2566, out_ = 0.35 + 0.4 * fract(vOwn * 7.0 + float(i) * 0.37);
                        vec2 p = vec2(cos(a) * out_ * vAge * 1.3, vAge * (2.2 + out_) * (1.0 - vAge));
                        s += exp(-dot(vAt - p, vAt - p) * 130.0);
                    }
                    oLight = vec4(vLight * (min(s, 1.0) * (1.0 - vAge) * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a), 0.0);
                }
                """);
        most = Math.max(1, Math.round(DROPS * quality.particles));
        FloatBuffer b = MemoryUtil.memAllocFloat(most * 4);
        // (each number of its own, spread evenly however few of them are drawn)
        for (int i = 1; i <= most; i++) {
            b.put((float) (i * 0.8191725134 % 1)).put((float) (i * 0.6710436067 % 1)).put((float) (i * 0.5497004779 % 1)).put((float) (i * 0.4503123193 % 1));
        }
        b.flip();
        vao = glGenVertexArrays();
        buffer = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, b, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, 0);
        glVertexAttribDivisor(0, 1);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(b);
    }

    /**
     * All of it over the world, adding its light: {@code hard} from 0 to 1; {@code above}, {@code box}: the picture from
     * above and its part of the shadow map; {@code high}, {@code low}: what it takes in, metres.
     */
    void draw(float hard, float[] above, float[] box, float high, float low, float pixelX, float pixelY) {
        if (hard <= 0 || above == null) return;
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        glBindVertexArray(vao);
        for (Shader s : new Shader[]{drops, splashes}) {
            s.use();
            s.setMatrix("uAbove", above);
            s.set("uAboveBox", box[0], box[1], box[2], box[3]);
            s.set("uAboveTop", high, low, 0, 0);
            s.set("uPixel", pixelX, pixelY);
            int n = s == drops ? most : Math.min(most, Math.round(SPLASHES * quality.particles));
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, Math.round(n * Math.min(1, hard)));
        }
        glDisable(GL_BLEND);
        glBindVertexArray(0);
    }

    @Override
    public void close() {
        drops.close();
        splashes.close();
        glDeleteVertexArrays(vao);
        glDeleteBuffers(buffer);
    }
}
