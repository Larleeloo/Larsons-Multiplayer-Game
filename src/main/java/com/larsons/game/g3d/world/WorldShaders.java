package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

/** The shaders of the world itself: distances only, surfaces in their light, and the finished picture. */
final class WorldShaders {

    private WorldShaders() {}

    /** A corner as {@link Shapes} lays it out. */
    static final String CORNERS = """
            layout(location = 0) in vec3 aPlace;
            layout(location = 1) in vec4 aWay;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aMarks;
            layout(location = 4) in vec4 aOpen;
            uniform mat4 uModel;
            """;

    /** A triangle over the whole picture, from nothing. */
    static final String FULL_VS = """
            out vec2 vScreen;
            void main() {
                vScreen = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(vScreen * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    static Shader depth() {
        return Glsl.link("world depth", "", CORNERS + """
                uniform mat4 uMatrix;
                void main() {
                    gl_Position = uMatrix * (uModel * vec4(aPlace, 1.0));
                }
                """, "void main() {}\n");
    }

    /** The room's depth as the camera has it, to the last bit as {@link #surface} works it out. */
    static Shader seen() {
        return Glsl.link("world seen", "", CORNERS + Glsl.FRAME + """
                invariant gl_Position;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    gl_Position = uViewProj * at;
                }
                """, "void main() {}\n");
    }

    /** The same for cloth with torn rims: what is torn away is not there. */
    static Shader seenTorn() {
        return Glsl.link("world seen torn", "", CORNERS + Glsl.FRAME + """
                invariant gl_Position;
                out vec2 vUv;
                out vec4 vMarks;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    vUv = aUv;
                    vMarks = aMarks;
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + Glsl.NOISE_FN + Glsl.SURFACE + """
                in vec2 vUv;
                in vec4 vMarks;
                void main() {
                    if (torn(vUv, vMarks)) discard;
                }
                """);
    }

    static String defines(Quality q) {
        return "#define SHADE " + q.shade + "\n#define MIRROR_STEPS " + q.mirror + "\n#define CONTACT " + q.contact
                + "\n#define FOG_POWER 1.6\n";
    }

    static Shader surface(Quality q) {
        return Glsl.link("world surface", defines(q), CORNERS + Glsl.FRAME + """
                out vec3 vAt, vWay, vOwn, vOwnWay;
                out vec2 vUv;
                out vec4 vMarks, vOpen;
                invariant gl_Position;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    vAt = at.xyz;
                    vWay = mat3(uModel) * aWay.xyz;
                    vOwn = aPlace;
                    vOwnWay = aWay.xyz;
                    vUv = aUv;
                    vMarks = aMarks;
                    vOpen = aOpen;
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Glsl.FOG + Glsl.SHINE + Glsl.NOISE_FN + Glsl.SURFACE + """
                in vec3 vAt, vWay, vOwn, vOwnWay;
                in vec2 vUv;
                in vec4 vMarks, vOpen;
                uniform sampler2D uContact, uLast, uDepth;
                layout(location = 0) out vec4 oLight;
                """ + (q.mirror > 0 ? Glsl.MIRRORS : "") + """

                void main() {
                    if (uStrip.x > 0.0 && torn(vUv, vMarks)) discard;
                    vec3 V = uEye.xyz - vAt;
                    float far = length(V);
                    V /= far;
                    float side = gl_FrontFacing ? 1.0 : -1.0;
                    vec3 way = normalize(vWay) * side;
                    Made m = surface(vOwn, normalize(vOwnWay), vAt, way, vUv, vMarks, vOpen.x);
                    vec3 N = m.way;
                    // where the bumps are finer than a pixel their shine spreads instead of glittering (Tokuyoshi and Kaplanyan)
                    vec3 nx = dFdx(N), ny = dFdy(N);
                    float bumps = m.bumps + min(dot(nx, nx) + dot(ny, ny), 0.36) * 0.5, a2 = max(sq(m.rough * m.rough), 1e-6);
                    float blurred = sqrt(sqrt(min(a2 + bumps, 1.0)));       // how rough it is, bumps and all
                    vec2 screen = gl_FragCoord.xy * uScreen.zw;
                    float z = metres(gl_FragCoord.z);
                    float NoV = clamp(dot(N, V), 0.02, 1.0);
                    vec3 body = m.colour * (1.0 - m.metal) / PI, f0 = mix(vec3(0.04), m.colour, m.metal);
                    float open = vOpen.y;
                #if CONTACT > 0
                    open = min(open, texture(uContact, screen).r);
                #endif

                    vec3 light = m.glow;
                    ivec2 cell = cellAt(gl_FragCoord.xy, z);
                    for (int i = 0; i < cell.y + uNoUnroll; i++) {
                        int l = int(texelFetch(uCells, cell.x + i).r) * 5;
                        vec4 p = texelFetch(uLamps, l);
                        vec3 to = p.xyz - vAt;
                        float d2 = dot(to, to);
                        if (d2 > p.w * p.w) continue;
                        float d = sqrt(d2);
                        vec3 L = to / d;
                        float over = dot(way, L);
                        if (over <= 0.0) continue;
                        vec4 aim = texelFetch(uLamps, l + 2);
                        float on = aimed(aim, L);
                        if (on <= 0.0) continue;
                        vec4 c = texelFetch(uLamps, l + 1);
                        vec4 b = texelFetch(uLamps, l + 3);
                        if (b.w != 0.0) {
                            float s = lampShade(b, vAt + way * (0.01 + 0.6 * d / abs(b.w)) - p.xyz, way, p.w, aim);
                            vec4 e = texelFetch(uLamps, l + 4);
                            if (e.w != 0.0 && s > 0.0) s = min(s, lampShade(e, vAt + way * (0.01 + 0.6 * d / abs(e.w)) - p.xyz, way, p.w, aim));
                            on *= s;
                            if (on <= 0.0) continue;
                        }
                        light += lit(L, N, V, NoV, body, f0, a2, bumps, c.w / d, over) * c.rgb * (fade(d2, p.w) * on);
                    }
                    if (uMoonWay.w > 0.0) {
                        vec3 L = uMoonWay.xyz;
                        float k = 1.0;
                        if (uMoonWay.w > 1.5) {
                            L -= vAt;
                            float d2 = dot(L, L);
                            L /= sqrt(d2);
                            k = smoothstep(0.0, 1.0, (dot(-L, uMoonCone.xyz) - uMoonCone.w) / ((1.0 - uMoonCone.w) * 0.5)) / d2;
                        }
                        float over = dot(way, L);
                        if (k > 0.0 && over > 0.0) {
                            float on = moonShade(vAt + way * 0.03, gl_FragCoord.xy);
                            if (on > 0.0) light += lit(L, N, V, NoV, body, f0, a2, bumps, 0.01, over) * uMoonColour.rgb * (k * on);
                        }
                    }
                    // the soft light of everything round about, and its mirror image
                    vec3 ask = vAt + way * uProbeFrom.w;
                    light += softLight(ask, N) * m.colour * ((1.0 - m.metal) * open);
                    vec3 R = reflect(-V, N);
                    R = normalize(R - way * min(dot(R, way) - 0.02, 0.0) * 1.05);
                    float shut = clamp(pow(NoV + open, exp2(-16.0 * blurred - 1.0)) - 1.0 + open, 0.0, 1.0);
                    vec3 shown = mirrored(f0, m.rough, NoV), seen = softLight(ask, R) * shut;
                #if MIRROR_STEPS > 0
                    float sharp = 1.0 - smoothstep(0.35, 0.6, blurred);
                    if (sharp > 0.0 && uFogMore.y > 0.5) {
                        vec4 r = mirror(vAt + way * 0.01, R, blurred, z);
                        seen = mix(seen, r.rgb, r.a * sharp);
                    }
                #endif
                    light += seen * shown;

                    vec4 fog = fogTo(screen, z);
                    if (uStrip.w > 1.5) {
                        // glass: only what it mirrors, and it hides as much of what is behind it
                        float hides = clamp(0.06 + 0.94 * pow(1.0 - NoV, 5.0), 0.0, 1.0);
                        oLight = vec4(light * fog.a, hides);
                        return;
                    }
                    oLight = vec4(light * fog.a + fog.rgb, 1.0);
                }
                """);
    }

    /** Several samples a pixel made one, bright ones held back so that a flame's edge stays smooth. */
    static Shader resolve(int samples) {
        return Glsl.link("world resolve", "#define SAMPLES " + samples + "\n", FULL_VS, """
                in vec2 vScreen;
                uniform sampler2DMS uSamples;
                out vec4 oLight;
                void main() {
                    ivec2 p = ivec2(gl_FragCoord.xy);
                    vec3 sum = vec3(0.0);
                    float total = 0.0;
                    for (int i = 0; i < SAMPLES; i++) {
                        vec3 c = texelFetch(uSamples, p, i).rgb;
                        float w = 1.0 / (1.0 + max(c.r, max(c.g, c.b)));
                        sum += c * w;
                        total += w;
                    }
                    oLight = vec4(sum / total, 1.0);
                }
                """);
    }

    static Shader shrink() {
        return Glsl.link("world shrink", "", FULL_VS, """
                in vec2 vScreen;
                uniform sampler2D uPicture;
                uniform vec2 uTexel;
                uniform float uMost;
                out vec4 oLight;
                vec3 at(vec2 o) { return min(texture(uPicture, vScreen + o * uTexel).rgb, vec3(uMost)); }
                void main() {
                    // thirteen looks that together cover 36 pixels (Jimenez)
                    vec3 c = at(vec2(0.0)) * 0.125;
                    c += (at(vec2(-2, 2)) + at(vec2(2, 2)) + at(vec2(-2, -2)) + at(vec2(2, -2))) * 0.03125;
                    c += (at(vec2(0, 2)) + at(vec2(-2, 0)) + at(vec2(2, 0)) + at(vec2(0, -2))) * 0.0625;
                    c += (at(vec2(-1, 1)) + at(vec2(1, 1)) + at(vec2(-1, -1)) + at(vec2(1, -1))) * 0.125;
                    oLight = vec4(c, 1.0);
                }
                """);
    }

    static Shader grow() {
        return Glsl.link("world grow", "", FULL_VS, """
                in vec2 vScreen;
                uniform sampler2D uPicture;
                uniform vec2 uTexel;
                out vec4 oLight;
                vec3 at(vec2 o) { return texture(uPicture, vScreen + o * uTexel).rgb; }
                void main() {
                    vec3 c = at(vec2(0.0)) * 4.0;
                    c += (at(vec2(1, 0)) + at(vec2(-1, 0)) + at(vec2(0, 1)) + at(vec2(0, -1))) * 2.0;
                    c += at(vec2(1, 1)) + at(vec2(-1, 1)) + at(vec2(1, -1)) + at(vec2(-1, -1));
                    oLight = vec4(c / 16.0, 1.0);
                }
                """);
    }

    /** The finished picture: glow round what is bright, exposure, the game's own tone curve, darker corners. */
    static Shader finish() {
        return Glsl.link("world finish", "", FULL_VS, """
                in vec2 vScreen;
                uniform sampler2D uPicture, uLast;
                uniform vec4 uFinish;       // exposure, how much glow, saturation, how dark the corners
                out vec4 oColour;
                float speckle(vec2 p) {
                    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
                }
                void main() {
                    vec3 c = (texture(uPicture, vScreen).rgb + texture(uLast, vScreen).rgb * uFinish.y) * uFinish.x;
                    c = clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0);
                    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
                    c = pow(clamp(mix(vec3(l), c, uFinish.z), 0.0, 1.0), vec3(1.0 / 2.2));
                    vec2 q = vScreen * 2.0 - 1.0;
                    c *= 1.0 - uFinish.w * pow(clamp(dot(q, q) * 0.5, 0.0, 1.0), 1.4);
                    oColour = vec4(c + (speckle(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
                }
                """);
    }
}
