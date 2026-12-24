package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import static org.lwjgl.opengl.GL33C.*;

/**
 * The picture come to rest: every frame looks at the world from a hair's breadth beside the last one ({@link #aside}), and
 * what the frames before it saw at each place is kept and mixed in, so that twigs, grass and wet stones are as smooth as
 * if each pixel had been looked at dozens of times. What was seen is asked for where the place was a frame ago, and never
 * believed further than what is round it now allows: nothing trails behind.
 *
 * <p>For what moves by itself that place is where it was itself: every frame has a second picture of how far each such thing
 * has gone since the last ({@link WorldShaders#moved}), so that people, monsters and the gun in the player's hands are as
 * smooth as the walls behind them.
 */
final class Settle implements AutoCloseable {

    /** Where in its pixel each frame looks, eight in turn (Halton's numbers for 2 and 3). */
    private static final float[][] ASIDE = new float[8][2];

    static {
        for (int i = 0; i < ASIDE.length; i++) {
            ASIDE[i][0] = halton(i + 1, 2) - 0.5f;
            ASIDE[i][1] = halton(i + 1, 3) - 0.5f;
        }
    }

    static float halton(int i, int base) {
        float at = 0, part = 1;
        for (; i > 0; i /= base) {
            part /= base;
            at += part * (i % base);
        }
        return at;
    }

    private final Shader shader;

    Settle(Quality q) {
        shader = Glsl.link("world settle", q == Quality.LOW ? "#define FEW\n" : "", WorldShaders.FULL_VS, Glsl.FRAME + """
                in vec2 vScreen;
                uniform sampler2D uPicture, uLast, uDepth, uMoved;
                layout(location = 0) out vec4 oLight;
                layout(location = 1) out vec4 oKept;

                // light as the eye weighs it: how bright, held back so that a flame does not outdo all that is round it, and
                // how much redder than blue, how much greener than both
                vec3 squeezed(vec3 c) {
                    c /= 1.0 + max(c.r, max(c.g, c.b));
                    return vec3(dot(c, vec3(0.25, 0.5, 0.25)), 0.5 * (c.r - c.b), dot(c, vec3(-0.25, 0.5, -0.25)));
                }
                vec3 released(vec3 c) {
                    vec3 r = max(vec3(c.x + c.y - c.z, c.x + c.z, c.x - c.y - c.z), 0.0);
                    return r / max(1.0 - max(r.r, max(r.g, r.b)), 1e-3);
                }
                // what was kept, between its pixels, as sharp as it was (Catmull and Rom's curve in five looks)
                vec3 kept(vec2 s) {
                #ifdef FEW
                    return textureLod(uLast, s, 0.0).rgb;
                #else
                    vec2 p = s * uScreen.xy, c = floor(p - 0.5) + 0.5, f = p - c;
                    vec2 a = f * (-0.5 + f * (1.0 - 0.5 * f)), d = f * f * (-0.5 + 0.5 * f), b = f * (0.5 + f * (2.0 - 1.5 * f)), m = 1.0 - a - d;
                    vec2 ta = (c - 1.0) * uScreen.zw, td = (c + 2.0) * uScreen.zw, tm = (c + b / m) * uScreen.zw;
                    vec4 r = vec4(textureLod(uLast, tm, 0.0).rgb, 1.0) * (m.x * m.y);
                    r += vec4(textureLod(uLast, vec2(tm.x, ta.y), 0.0).rgb, 1.0) * (m.x * a.y);
                    r += vec4(textureLod(uLast, vec2(ta.x, tm.y), 0.0).rgb, 1.0) * (a.x * m.y);
                    r += vec4(textureLod(uLast, vec2(td.x, tm.y), 0.0).rgb, 1.0) * (d.x * m.y);
                    r += vec4(textureLod(uLast, vec2(tm.x, td.y), 0.0).rgb, 1.0) * (m.x * d.y);
                    return r.rgb / r.a;
                #endif
                }
                void main() {
                    ivec2 p = ivec2(gl_FragCoord.xy), most = ivec2(uScreen.xy) - 1, nearest = p;
                    vec3 sum = vec3(0.0), mean = vec3(0.0), square = vec3(0.0);
                    float total = 0.0, count = 0.0, near = 1.0;
                    for (int y = -1; y <= 1 + uNoUnroll; y++) {
                        for (int x = -1; x <= 1; x++) {
                #ifdef FEW
                            if (x * y != 0) continue;
                #endif
                            ivec2 q = clamp(p + ivec2(x, y), ivec2(0), most);
                            vec4 seen = texelFetch(uPicture, q, 0);
                            if (!real(seen)) continue;      // (its neighbours stand in for it)
                            vec3 c = squeezed(seen.rgb);
                            // (what is in the middle of this pixel now lies a little to one side in the picture)
                            vec2 d = vec2(x, y) - uGrain.xy;
                            float w = exp(-2.29 * dot(d, d)), z = texelFetch(uDepth, q, 0).r;
                            sum += c * w;
                            total += w;
                            mean += c;
                            square += c * c;
                            count += 1.0;
                            if (z < near) {
                                near = z;
                                nearest = q;
                            }
                        }
                    }
                    vec3 now = sum / max(total, 1e-6);
                    mean /= max(count, 1.0);
                    if (uFogMore.y > 0.5) {
                        // how far the nearest of it has gone since the last frame: as it says itself, or as this pixel does (at a
                        // rim the nearest may not), and what says nothing stands still, and only the eye has moved
                        vec2 moved = texelFetch(uMoved, nearest, 0).rg;
                        if (moved.x > 8.0) moved = texelFetch(uMoved, p, 0).rg;
                        if (moved.x > 8.0) {
                            vec4 w = uInvViewProj * vec4(vec3((vec2(nearest) + 0.5) * uScreen.zw, near) * 2.0 - 1.0, 1.0);
                            w /= w.w;
                            vec4 a = uSteady * w, b = uLastViewProj * w;
                            moved = b.w > 0.0 ? (a.xy / a.w - b.xy / b.w) * 0.5 : vec2(4.0);
                        }
                        vec2 was = vScreen - moved;
                        if (was == clamp(was, vec2(0.0), vec2(1.0))) {
                            vec3 h = kept(was), wide = sqrt(max(square / max(count, 1.0) - mean * mean, 0.0));
                            float far = length(moved * uScreen.xy);
                            // no brighter, darker or more coloured than what is round it now
                            vec3 off = h - mean, of = abs(off) / (wide * mix(1.7, 1.1, min(far, 1.0)) + 0.0005);
                            h = mean + off / max(max(of.x, max(of.y, of.z)), 1.0);
                            float differs = abs(now.x - h.x) / max(max(now.x, h.x), 0.12);
                            float keep = min(mix(0.86, 0.95, sq(1.0 - differs)), uFogMore.y / (uFogMore.y + 1.0));
                            if (real(vec4(h, 1.0))) now = mix(now, h, keep);
                        }
                    }
                    oKept = vec4(now, 1.0);
                    oLight = vec4(released(now), 1.0);
                }
                """);
        shader.use();
        shader.set("uMoved", MOVED);
        glUseProgram(0);
    }

    /** The unit of the picture of how far everything has gone. */
    private static final int MOVED = Glsl.CONTACT;

    /** {@code viewProj} as frame {@code n} looks through it, pushed aside by a part of a pixel: into {@code out}; {@code grain}: by how much. */
    static void aside(float[] viewProj, long n, int width, int height, float[] out, float[] grain) {
        float[] a = ASIDE[(int) (n % ASIDE.length)];
        for (int c = 0; c < 4; c++) {
            float w = viewProj[c * 4 + 3];
            out[c * 4] = viewProj[c * 4] + w * 2 * a[0] / width;
            out[c * 4 + 1] = viewProj[c * 4 + 1] + w * 2 * a[1] / height;
            out[c * 4 + 2] = viewProj[c * 4 + 2];
            out[c * 4 + 3] = w;
        }
        // (a picture's noise goes from frame to frame with it: Jimenez' step)
        Frame.set(grain, a[0], a[1], 5.588238 * (n % 64), 0);
    }

    /**
     * {@code fresh}, this frame's picture, and what was kept, into the framebuffer {@code to} (the light, and what is kept for the
     * next frame). {@code moved}: how far what moves by itself has gone.
     */
    void draw(int fresh, int last, int depth, int moved, int to, int width, int height, int empty) {
        glBindFramebuffer(GL_FRAMEBUFFER, to);
        glViewport(0, 0, width, height);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        shader.use();
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, fresh);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, last);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, depth);
        Glsl.bind(MOVED, GL_TEXTURE_2D, moved);
        glBindVertexArray(empty);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    @Override
    public void close() {
        shader.close();
    }
}
