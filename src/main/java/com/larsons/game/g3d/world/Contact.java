package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Dark where things meet: how much of the open air round each point of the picture is taken up by what stands near it,
 * read off the picture's own depth at half its size (ground truth ambient occlusion, Jimenez 2016). It finds what the
 * corners' own numbers ({@link RoomLight}) cannot: a candle's foot on the floor, the gaps in a heap of stones,
 * everything that moves.
 */
final class Contact implements AutoCloseable {

    private final Shader look, smooth;
    private int w, h;
    private final int[] picture = new int[2], fbo = new int[2];

    Contact(Quality q) {
        look = Glsl.link("world contact", "#define SLICES " + (q.contact + 1) + "\n#define STEPS " + (q.contact * 2 + 2) + "\n",
                WorldShaders.FULL_VS, Glsl.FRAME + """
                in vec2 vScreen;
                uniform sampler2D uDepth;
                uniform vec2 uTan;
                out float oOpen;
                const float REACH = 0.8;
                vec3 seen(vec2 s) {
                    float z = metres(textureLod(uDepth, s, 0.0).r);
                    return vec3((s * 2.0 - 1.0) * uTan * z, -z);
                }
                void main() {
                    vec3 p = seen(vScreen);
                    if (p.z < -70.0) {
                        oOpen = 1.0;
                        return;
                    }
                    // which way it faces: the flatter of the two steps to either side
                    vec2 e = uScreen.zw;
                    vec3 r = seen(vScreen + vec2(e.x, 0.0)) - p, l = p - seen(vScreen - vec2(e.x, 0.0));
                    vec3 u = seen(vScreen + vec2(0.0, e.y)) - p, d = p - seen(vScreen - vec2(0.0, e.y));
                    vec3 n = normalize(cross(abs(r.z) < abs(l.z) ? r : l, abs(u.z) < abs(d.z) ? u : d));
                    vec3 V = normalize(-p);
                    p += n * (0.0015 * -p.z);
                    vec2 reach = REACH / (2.0 * uTan * -p.z);
                    reach *= min(1.0, 0.22 / reach.y);
                    float turn = speckle(gl_FragCoord.xy), start = speckle(gl_FragCoord.yx + 17.3), open = 0.0;
                    for (int i = 0; i < SLICES + uNoUnroll; i++) {
                        float a = (float(i) + turn) * PI / float(SLICES);
                        vec2 w = vec2(cos(a), sin(a));
                        vec3 dir = vec3(w, 0.0);
                        vec3 axis = normalize(cross(dir, V)), flatN = n - axis * dot(n, axis);
                        float len = length(flatN);
                        float ang = sign(dot(dir - V * dot(dir, V), flatN)) * acos(clamp(dot(flatN, V) / max(len, 1e-4), 0.0, 1.0));
                        vec2 top = vec2(-1.0);
                        for (int k = 0; k < STEPS + uNoUnroll; k++) {
                            float t = (float(k) + start) / float(STEPS);
                            vec2 o = w * reach * (t * t + 0.004);
                            vec3 q0 = seen(vScreen + o) - p, q1 = seen(vScreen - o) - p;
                            float l0 = length(q0), l1 = length(q1);
                            top.x = max(top.x, mix(-1.0, dot(q0 / l0, V), clamp(2.0 - 2.0 * l0 / REACH, 0.0, 1.0)));
                            top.y = max(top.y, mix(-1.0, dot(q1 / l1, V), clamp(2.0 - 2.0 * l1 / REACH, 0.0, 1.0)));
                        }
                        float h1 = ang + min(acos(top.x) - ang, PI * 0.5), h0 = ang + max(-acos(top.y) - ang, -PI * 0.5);
                        float s = sin(ang), c = cos(ang);
                        open += len * 0.25 * (c + 2.0 * h1 * s - cos(2.0 * h1 - ang) + c + 2.0 * h0 * s - cos(2.0 * h0 - ang));
                    }
                    oOpen = clamp(open / float(SLICES), 0.0, 1.0);
                }
                """);
        smooth = Glsl.link("world contact smooth", "", WorldShaders.FULL_VS, Glsl.FRAME + """
                in vec2 vScreen;
                uniform sampler2D uDepth, uPicture;
                uniform vec2 uTexel;
                out float oOpen;
                void main() {
                    float z = metres(textureLod(uDepth, vScreen, 0.0).r), sum = 0.0, total = 0.0;
                    for (int y = -2; y < 2; y++) {
                        for (int x = -2; x < 2; x++) {
                            vec2 s = vScreen + (vec2(x, y) + 0.5) * uTexel;
                            float k = exp(-abs(metres(textureLod(uDepth, s, 0.0).r) - z) * 14.0 / (0.4 + z * 0.1)) + 1e-4;
                            sum += k * textureLod(uPicture, s, 0.0).r;
                            total += k;
                        }
                    }
                    oOpen = sum / total;
                }
                """);
    }

    /** What is open, from the depth picture {@code depth} of a frame {@code width} by {@code height}: a texture. */
    int draw(int depth, int width, int height, float tanX, float tanY, int empty) {
        int a = Math.max(1, width / 2), b = Math.max(1, height / 2);
        if (a != w || b != h) {
            free();
            w = a;
            h = b;
            for (int i = 0; i < 2; i++) {
                picture[i] = Targets.texture(GL_R8, w, h, GL_LINEAR);
                fbo[i] = Targets.fbo(picture[i], "dark corners");
            }
        }
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        glViewport(0, 0, w, h);
        glBindVertexArray(empty);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, depth);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]);
        look.use();
        look.set("uTan", tanX, tanY);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo[1]);
        smooth.use();
        smooth.set("uTexel", 1f / w, 1f / h);
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, picture[0]);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        return picture[1];
    }

    private void free() {
        for (int i = 0; i < 2; i++) {
            if (picture[i] == 0) continue;
            glDeleteTextures(picture[i]);
            glDeleteFramebuffers(fbo[i]);
            picture[i] = 0;
        }
    }

    @Override
    public void close() {
        look.close();
        smooth.close();
        free();
    }
}
