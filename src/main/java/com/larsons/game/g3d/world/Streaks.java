package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.Arrays;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Light in the air that is there for a moment: the way a shot went, a bolt on its way, a muzzle's flash. Whoever plays the
 * game fills it anew every frame; it is laid over the world like embers are ({@link Particles}).
 */
public final class Streaks {

    private static final int NUMBERS = 12;
    /** The most that are drawn in one frame. */
    private static final int MOST = 1024;

    private float[] all = new float[64 * NUMBERS];
    private int count;

    /** Nothing: another frame. */
    public void clear() {
        count = 0;
    }

    /** A line of light from one place to another, {@code wide} metres to each side, of this colour and strength. */
    public void line(double x0, double y0, double z0, double x1, double y1, double z1, double wide, double r, double g, double b) {
        put(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, wide, r, g, b, 0);
    }

    /** A ball of light, {@code wide} metres to each side, brightest in its middle. */
    public void ball(double x, double y, double z, double wide, double r, double g, double b) {
        put(x, y, z, 0, 0, 0, wide, r, g, b, 1);
    }

    private void put(double x, double y, double z, double dx, double dy, double dz, double wide, double r, double g, double b, double ball) {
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
        all[o + 7] = (float) ball;
        all[o + 8] = (float) r;
        all[o + 9] = (float) g;
        all[o + 10] = (float) b;
        all[o + 11] = 0;
    }

    /** What draws them. */
    static final class Drawn implements AutoCloseable {

        private final Shader shader;
        private final int vao, buffer;
        private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * NUMBERS);

        Drawn() {
            shader = Glsl.link("world streaks", "#define FOG_POWER 1.6\n", Glsl.FRAME + """
                    layout(location = 0) in vec4 aFrom;     // where it begins, and how wide it is
                    layout(location = 1) in vec4 aAlong;    // from there to its end; w: 1 it is a ball
                    layout(location = 2) in vec4 aLight;
                    uniform vec2 uPixel;                    // how large a pixel is, a metre off
                    out vec2 vAt;
                    out float vDepth;
                    flat out vec3 vLight;
                    flat out float vBall;
                    void main() {
                        vec2 c = vec2(float(gl_VertexID & 1), float(gl_VertexID >> 1)) * 2.0 - 1.0;
                        vec3 at = aFrom.xyz + aAlong.xyz * (c.y * 0.5 + 0.5), to = at - uEye.xyz;
                        // (never thinner than a pixel: fainter instead)
                        float far = max(length(to), 0.02), least = 1.1 * far * uPixel.y, w = max(aFrom.w, least);
                        vec3 side, up;
                        if (aAlong.w > 0.5) {
                            side = normalize(vec3(to.z, 0.0, -to.x) + vec3(1e-6, 0.0, 0.0));
                            up = normalize(cross(to, side)) * w;
                        } else {
                            side = normalize(cross(to, aAlong.xyz) + vec3(1e-7, 0.0, 0.0));
                            up = normalize(aAlong.xyz + vec3(0.0, 1e-7, 0.0)) * w;
                        }
                        vAt = c;
                        vBall = aAlong.w;
                        vLight = aLight.rgb * (aFrom.w / w);
                        gl_Position = uSteady * vec4(at + side * (c.x * w) + up * c.y, 1.0);
                        vDepth = gl_Position.w;
                    }
                    """, Glsl.FRAME + Glsl.FOG + Particles.HIDDEN + """
                    in vec2 vAt;
                    in float vDepth;
                    flat in vec3 vLight;
                    flat in float vBall;
                    layout(location = 0) out vec4 oLight;
                    void main() {
                        float k = vBall > 0.5 ? sq(max(1.0 - dot(vAt, vAt), 0.0)) : sq(1.0 - vAt.x * vAt.x) * (1.0 - pow(abs(vAt.y), 6.0));
                        if (k <= 0.0 || hidden()) discard;
                        oLight = vec4(vLight * (k * fogTo(gl_FragCoord.xy * uScreen.zw, vDepth).a), 0.0);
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
