package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Fire: tongues of flame that always face the player, each drawn by the card out of drifting noise - white-hot at its
 * foot, red where it tears off - so no two of a hundred candles burn alike. A candle is one tongue, a torch or a brazier
 * five.
 */
final class Flames implements AutoCloseable {

    private static final int NUMBERS = 8;

    private final Shader shader;
    private final int vao, buffer;
    private int count;

    Flames() {
        shader = Glsl.link("world flames", "#define FOG_POWER 1.6\n", Glsl.FRAME + """
                layout(location = 0) in vec4 aFoot;     // where it stands, and how high
                layout(location = 1) in vec4 aShape;    // how wide, how bright, its own number, how lively
                out vec2 vAt;
                flat out vec3 vShape;
                out float vDepth;
                void main() {
                    vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1));
                    vec3 to = uEye.xyz - aFoot.xyz;
                    vec3 side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0));
                    vec3 at = aFoot.xyz + side * ((c.x - 0.5) * aShape.x) + vec3(0.0, c.y * aFoot.w, 0.0);
                    vAt = vec2(c.x * 2.0 - 1.0, c.y);
                    vShape = aShape.yzw;
                    gl_Position = uViewProj * vec4(at, 1.0);
                    vDepth = gl_Position.w;
                }
                """, Glsl.FRAME + Glsl.FOG + """
                in vec2 vAt;
                flat in vec3 vShape;
                in float vDepth;
                uniform sampler3D uNoise;
                layout(location = 0) out vec4 oLight;
                float wave(vec3 p) { return (texture(uNoise, p / 16.0).r - 0.5) * 5.0; }
                void main() {
                    float u = vAt.x, v = vAt.y, t = uEye.w * vShape.z, n = vShape.y * 11.3;
                    float a = wave(vec3(u * 0.9 + n, v * 1.7 - t * 1.5, n + t * 0.21));
                    float b = wave(vec3(u * 1.7 - n, v * 2.6 - t * 2.4, n * 1.7 + t * 0.33));
                    float wide = 0.62 * sqrt(clamp(v * 9.0, 0.0, 1.0)) * pow(clamp(1.0 - v, 0.0, 1.0), 0.75) * (1.0 + 0.45 * b * v);
                    float heat = clamp(1.0 - abs(u + a * 0.42 * v) / max(wide, 1e-3), 0.0, 1.0);
                    heat = pow(clamp(heat * 1.8, 0.0, 1.0), 1.2) * clamp(1.25 - v * 1.05 + 0.6 * b * v, 0.0, 1.0);
                    // (the colours of soot that glows: 1300 degrees at the rim, 1900 at the heart of it)
                    vec3 c = mix(vec3(1.0, 0.14, 0.008), vec3(1.0, 0.52, 0.14), clamp(heat * 1.5 - 0.25, 0.0, 1.0)) * (sq(clamp(heat * 1.7, 0.0, 1.0)) * vShape.x * 1.25);
                    oLight = vec4(c * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a, 0.0);
                }
                """);
        vao = glGenVertexArrays();
        buffer = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        for (int i = 0; i < 2; i++) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, 4, GL_FLOAT, false, NUMBERS * 4, i * 16L);
            glVertexAttribDivisor(i, 1);
        }
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    /** These, from now on. */
    void set(List<RoomFile.Flame> flames) {
        FloatBuffer b = MemoryUtil.memAllocFloat(Math.max(1, flames.size() * 5 * NUMBERS));
        int i = 0;
        for (RoomFile.Flame f : flames) {
            float h = f.height();
            if (!f.fire()) {
                tongue(b, f.x(), f.y() - h * 0.05f, f.z(), h * 1.25f, h * 0.42f, 14, i, 0.55f);
            } else {
                float k = h / 0.72f;
                for (int j = 0; j < 5; j++) {
                    tongue(b, f.x() + (j - 2) * 0.09f * k, f.y() - 0.02f * k, f.z() - 0.03f * (j % 2) * k, h * (0.75f + 0.25f * (j % 3)), 0.34f * k,
                            9, i * 5 + j, 1);
                }
            }
            i++;
        }
        b.flip();
        count = b.limit() / NUMBERS;
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, b, GL_STATIC_DRAW);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(b);
    }

    private static void tongue(FloatBuffer b, float x, float y, float z, float high, float wide, float bright, int number, float lively) {
        b.put(x).put(y).put(z).put(high).put(wide).put(bright).put((number * 0.618034f) % 1 * 8 + 0.1f).put(lively);
    }

    /** Over the world, adding their light to it. */
    void draw() {
        if (count == 0) return;
        shader.use();
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        glDepthMask(false);
        glBindVertexArray(vao);
        glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    @Override
    public void close() {
        shader.close();
        glDeleteVertexArrays(vao);
        glDeleteBuffers(buffer);
    }
}
