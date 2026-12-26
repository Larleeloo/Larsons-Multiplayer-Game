package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL33C.*;

/**
 * The fog in a room, as something the light falls in: what the camera sees is cut into cells, thin ones near by and
 * deeper ones far off, and each is lit like a wall would be - by the lamps that reach it, in their shadows - so a
 * moonbeam through a hole stands in the air as a shaft and every torch has its haze. Then the cells are added up from
 * the eye outward, so that whatever is drawn at some depth finds in one look how much fog lies before it.
 *
 * <p>The cells are few (one for a hundred pixels), so each looks a little beside its middle, elsewhere every frame, and
 * keeps nine tenths of what it saw before; what moves is carried along with the camera.
 */
final class Fog implements AutoCloseable {

    /** How many of the cells' layers one draw fills: what every card can write at once. */
    private static final int AT_ONCE = 8;

    private final int w, h, d;
    private final int[] lit = new int[2], litFbo = new int[2];
    /** All fog from the eye to the end of each cell: what it adds, and (alpha) what it lets through. */
    final int sum;
    private final int sumFbo;
    private final Shader light, add;
    private int now;
    /** How wide the shaft of a beam from above looks: {@link RoomFile.Beam#shaft}. */
    float shaft;

    Fog(Quality q) {
        w = q.fogAcross;
        h = q.fogDown;
        d = q.fogDeep;
        for (int i = 0; i < 2; i++) {
            lit[i] = block();
            litFbo[i] = glGenFramebuffers();
        }
        sum = block();
        sumFbo = glGenFramebuffers();
        String defines = "#define SHADE 1\n#define FOG_POWER 1.6\n#define LAYERS " + d + "\n";
        StringBuilder outs = new StringBuilder(), all = new StringBuilder();
        for (int i = 0; i < AT_ONCE; i++) {
            outs.append("layout(location = ").append(i).append(") out vec4 o").append(i).append(";\n");
            all.append("    o").append(i).append(" = made[").append(i).append("];\n");
        }
        light = Glsl.link("world fog", defines, WorldShaders.FULL_VS, Glsl.FRAME + Glsl.LIGHT + Glsl.NOISE_FN + """
                in vec2 vScreen;
                uniform int uFirst;
                uniform sampler3D uFog;         // (here: what the cells saw a frame ago)
                uniform sampler3D uAir;         // the light in the air that no lamp sends there and then
                uniform float uShaft;           // how wide the moon's shaft looks a metre from its lamp (0: as wide as its light)
                """ + outs + """
                // a shaft's edge is as soft as the moon is wide: each cell looks once, a little to the side, elsewhere every frame
                float beam(vec3 p, vec2 aside, mat4 map, vec4 box) {
                    vec4 q = map * vec4(p, 1.0);
                    q.xyz /= q.w;
                    if (any(lessThan(q.xy, box.xy)) || any(greaterThan(q.xy, box.zw)) || q.z >= 1.0) return 1.0;
                    return textureLod(uShadows, vec3(clamp(q.xy + aside, box.xy, box.zw), q.z), 0.0);
                }
                vec4 cell(int k, vec3 ray) {
                    vec2 pixel = vScreen * uScreen.xy;
                    float jitter = uFogMore.y < 0.5 ? 0.5 : fract(speckle(gl_FragCoord.xy + float(k) * 7.31) + uFogMore.y * 0.61803399);
                    float z = uFogGrid.w * pow((float(k) + jitter) / float(LAYERS), FOG_POWER);
                    vec3 at = uEye.xyz + ray * z;
                    float up = max(at.y, 0.0);
                    float thick = uFogThick.x * exp(-up / uFogMore.x) + uFogThick.y * exp(-1.6 * up / uFogThick.z);
                    vec3 p = at * vec3(0.30, 0.42, 0.30) / (16.0 * uAhead.w) + vec3(uEye.w * 0.0011, uEye.w * -0.0004, uEye.w * 0.0007);
                    float swirl = (texture(uNoise, p).r * 0.7 + texture(uNoise, p.zxy * 3.1 + 0.37).r * 0.3 - 0.5) * 3.6;
                    thick *= clamp(1.0 + uFogThick.w * swirl, 0.12, 3.0);

                    // (light that has been round the room lights it as much as light straight from a lamp; past the grid's end it
                    // dies away)
                    vec3 gain = uFogColour.rgb;
                    if (uProbeGrid.w > 0.0) {
                        vec3 q = (at - uProbeFrom.xyz) * uProbeStep.xyz, near = clamp(q, vec3(0.0), uProbeGrid.xyz - 1.0), past = (q - near) / uProbeStep.xyz;
                        gain += textureLod(uAir, (near + 0.5) / uProbeGrid.xyz, 0.0).rgb * (uProbeStep.w * uFogColour.w * 4.0 * PI / (1.0 + 0.1 * dot(past, past)));
                    }
                    ivec2 c = cellAt(pixel, z);
                    for (int i = 0; i < c.y + uNoUnroll; i++) {
                        int l = int(texelFetch(uCells, c.x + i).r) * 5;
                        vec4 q = texelFetch(uLamps, l);
                        vec3 to = q.xyz - at;
                        float d2 = dot(to, to);
                        if (d2 > q.w * q.w) continue;
                        vec4 aim = texelFetch(uLamps, l + 2);
                        float on = aimed(aim, to / sqrt(d2 + 1e-6));
                        if (on <= 0.0) continue;
                        vec4 b = texelFetch(uLamps, l + 3);
                        on *= b.w != 0.0 ? lampShade(b, -to, vec3(0.0), q.w, aim) : b.x;
                        vec4 e = texelFetch(uLamps, l + 4);
                        if (e.w != 0.0) on *= lampShade(e, -to, vec3(0.0), q.w, aim);
                        gain += texelFetch(uLamps, l + 1).rgb * (fade(d2 + 0.05, q.w) * uFogColour.w * on);
                    }
                    if (uMoonWay.w > 0.0 && uFogMore.w > 0.0) {
                        float k1 = uFogMore.w;
                        if (uMoonWay.w > 1.5) {
                            vec3 L = uMoonWay.xyz - at;
                            float d2 = dot(L, L);
                            k1 *= smoothstep(0.0, 1.0, (dot(-L, uMoonCone.xyz) / sqrt(d2) - uMoonCone.w) / ((1.0 - uMoonCone.w) * 0.5));
                            k1 *= uShaft > 0.0 ? shaft(at, uShaft) : 1.0 / d2;
                        }
                        if (k1 > 0.0) {
                            float a = jitter * 6.0 * PI, r = sqrt(fract(jitter * 11.7 + 0.31));
                            vec2 aside = vec2(cos(a), sin(a)) * (r * uMoonColour.w * 1.6 * uShadowMap.x);
                            float on = beam(at, aside, uMoonMap, uMoonBox);
                            if (uMovesBox.z > 0.0 && on > 0.0) on = min(on, beam(at, vec2(0.0), uMovesMap, uMovesBox));
                            gain += uMoonColour.rgb * (k1 * on);
                        }
                    }
                    vec4 now = vec4(gain * thick, thick);
                    if (uFogMore.z > 0.0) {
                        // where this cell's middle was a frame ago
                        float m = uFogGrid.w * pow((float(k) + 0.5) / float(LAYERS), FOG_POWER);
                        vec4 was = uLastViewProj * vec4(uEye.xyz + ray * m, 1.0);
                        vec3 s = vec3(was.xy / was.w * 0.5 + 0.5, pow(clamp(was.w / uFogGrid.w, 0.0, 1.0), 1.0 / FOG_POWER));
                        if (was.w > 0.0 && all(greaterThan(s.xy, vec2(0.0))) && all(lessThan(s, vec3(1.0)))) {
                            vec4 old = textureLod(uFog, s, 0.0);
                            if (real(old)) now = mix(now, old, uFogMore.z);
                        }
                    }
                    return now;
                }
                void main() {
                    vec4 far = uInvViewProj * vec4(vScreen * 2.0 - 1.0, 1.0, 1.0);
                    vec3 ray = (far.xyz / far.w - uEye.xyz) / uClip.y;
                    vec4 made[8];
                    for (int i = 0; i < 8 + uNoUnroll; i++) made[i] = cell(uFirst + i, ray);
                """ + all + "}\n");
        light.use();
        light.set("uAir", Glsl.COLOUR);
        add = Glsl.link("world fog sum", defines, WorldShaders.FULL_VS, Glsl.FRAME + """
                in vec2 vScreen;
                uniform int uFirst;
                uniform sampler3D uFog;
                """ + outs + """
                void main() {
                    vec4 far = uInvViewProj * vec4(vScreen * 2.0 - 1.0, 1.0, 1.0);
                    float along = length(far.xyz / far.w - uEye.xyz) / uClip.y;
                    vec4 sum = vec4(0.0, 0.0, 0.0, 1.0), made[8];
                    float z0 = 0.0;
                    ivec2 at = ivec2(gl_FragCoord.xy);
                    for (int k = 0; k < uFirst + 8; k++) {
                        float z1 = uFogGrid.w * pow(float(k + 1) / float(LAYERS), FOG_POWER);
                        vec4 c = texelFetch(uFog, ivec3(at, k), 0);
                        float through = exp(-c.a * (z1 - z0) * along);
                        sum.rgb += sum.a * (1.0 - through) * c.rgb / max(c.a, 1e-6);
                        sum.a *= through;
                        z0 = z1;
                        if (k >= uFirst) made[k - uFirst] = sum;
                    }
                """ + all + "}\n");
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    private int block() {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, w, h, d, 0, GL_RGBA, GL_FLOAT, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_3D, 0);
        return id;
    }

    /** This frame's fog, into {@link #sum}: with the frame's numbers sent, the lamps sorted and the shadows bound. {@code air}: {@link Room#air}. */
    void draw(int empty, int air) {
        now ^= 1;
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        glViewport(0, 0, w, h);
        glBindVertexArray(empty);
        Glsl.bind(Glsl.COLOUR, GL_TEXTURE_3D, air);
        light.use();
        light.set("uShaft", shaft);
        fill(light, litFbo[now], lit[now], lit[now ^ 1]);
        fill(add, sumFbo, sum, lit[now]);
    }

    private void fill(Shader s, int fbo, int to, int from) {
        s.use();
        Glsl.bind(Glsl.FOG_UNIT, GL_TEXTURE_3D, from);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        int[] all = new int[AT_ONCE];
        for (int i = 0; i < AT_ONCE; i++) all[i] = GL_COLOR_ATTACHMENT0 + i;
        for (int k = 0; k < d; k += AT_ONCE) {
            for (int i = 0; i < AT_ONCE; i++) glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0 + i, to, 0, k + i);
            glDrawBuffers(all);
            if (k == 0) Targets.check("the fog");
            s.set("uFirst", k);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
    }

    @Override
    public void close() {
        light.close();
        add.close();
        for (int i = 0; i < 2; i++) {
            glDeleteTextures(lit[i]);
            glDeleteFramebuffers(litFbo[i]);
        }
        glDeleteTextures(sum);
        glDeleteFramebuffers(sumFbo);
    }
}
