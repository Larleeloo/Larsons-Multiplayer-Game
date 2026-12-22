package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import static org.lwjgl.opengl.GL33C.glUseProgram;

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
        return Glsl.link("world seen", "", CORNERS + Glsl.FRAME + Glsl.SWAYS + """
                invariant gl_Position;
                void main() {
                    vec4 at = swayed(uModel * vec4(aPlace, 1.0), aMarks);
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
        return "#define SHADE " + q.shade + "\n#define MIRROR_STEPS " + q.mirror + "\n#define CONTACT " + q.contact + "\n#define CLOSE_STEPS " + q.close
                + "\n#define FOG_POWER 1.6\n";
    }

    /** Surfaces in their light. */
    static Shader surface(Quality q) {
        return surface(q, "world surface", "");
    }

    /** The ground out of doors, made of two textures. */
    static Shader ground(Quality q) {
        return surface(q, "world ground", "#define GROUND\n");
    }

    /** The marks of shots ({@link Marks}), each laid over the surface it is in. */
    static Shader marks(Quality q) {
        StringBuilder size = new StringBuilder();
        for (float s : Marks.SIZE) size.append(size.isEmpty() ? "" : ", ").append(s);
        return surface(q, "world marks", "#define MARK\n#define MARK_SIZES " + size + "\n");
    }

    // ---- people: what has bones

    /** Somebody's distances, for a lamp's shadows. */
    static Shader personDepth() {
        return Glsl.link("world person depth", "", Glsl.POSED + """
                uniform mat4 uMatrix;
                void main() {
                    vec4 at;
                    vec3 way;
                    posed(at, way);
                    gl_Position = uMatrix * at;
                }
                """, "void main() {}\n");
    }

    /** Somebody's depth as the camera has it; {@code cut}: with the holes their clothes have. */
    static Shader personSeen(boolean cut) {
        return Glsl.link(cut ? "world person seen cut" : "world person seen", "", Glsl.POSED + Glsl.FRAME + """
                invariant gl_Position;
                out vec2 vUv;
                void main() {
                    vec4 at;
                    vec3 way;
                    posed(at, way);
                    vUv = aUv;
                    gl_Position = uViewProj * at;
                }
                """, cut ? """
                in vec2 vUv;
                uniform sampler2D uColour;
                uniform vec4 uSkin;
                void main() {
                    if (texture(uColour, vUv).a < uSkin.w) discard;
                }
                """ : "void main() {}\n");
    }

    /** Somebody in their light. */
    static Shader person(Quality q) {
        return Glsl.link("world person", defines(q) + "#define PERSON\n", Glsl.POSED + Glsl.FRAME + """
                out vec3 vAt, vWay, vOwn, vOwnWay;
                out vec2 vUv;
                out vec4 vMarks, vOpen;
                invariant gl_Position;
                void main() {
                    vec4 at;
                    posed(at, vWay);
                    vAt = at.xyz;
                    vOwn = aPlace;
                    vOwnWay = aWay;
                    vUv = aUv;
                    vMarks = aColour;
                    vOpen = vec4(1.0);
                    gl_Position = uViewProj * at;
                }
                """, lit(q));
    }

    // ---- how far what moves by itself has gone on the screen since the last frame (Settle)

    /** The unit of where everybody's bones were then. */
    static final int BEFORE = Glsl.PICTURE;

    private static final String MOVED = Glsl.FRAME + """
            in vec4 vNow, vWas;
            uniform sampler2D uDepth;
            layout(location = 0) out vec2 oMoved;
            void main() {
                // (only of what is seen: what is as far off as the depth picture has it here)
                float here = metres(gl_FragCoord.z), there = metres(texelFetch(uDepth, ivec2(gl_FragCoord.xy), 0).r);
                if (abs(there - here) > 0.01 + 0.02 * here) discard;
                oMoved = vWas.w > 0.0 ? (vNow.xy / vNow.w - vWas.xy / vWas.w) * 0.5 : vec2(4.0);
            }
            """;

    /** A thing's, which stood as {@code uWas} has it. */
    static Shader moved() {
        return Glsl.link("world moved", "", CORNERS + Glsl.FRAME + """
                uniform mat4 uWas;
                out vec4 vNow, vWas;
                void main() {
                    vec4 p = vec4(aPlace, 1.0), at = uModel * p;
                    vNow = uSteady * at;
                    vWas = uLastViewProj * (uWas * p);
                    gl_Position = uViewProj * at;
                }
                """, MOVED);
    }

    /** Somebody's, whose bones were the ones from {@code uFirst} on in {@code uBefore}. */
    static Shader personMoved() {
        Shader s = Glsl.link("world person moved", "", Glsl.POSED + Glsl.FRAME + """
                uniform samplerBuffer uBefore;
                uniform int uFirst;
                out vec4 vNow, vWas;
                void main() {
                    vec4 at, was;
                    vec3 way;
                    posed(uBefore, uFirst, was, way);
                    posed(at, way);
                    vNow = uSteady * at;
                    vWas = uLastViewProj * was;
                    gl_Position = uViewProj * at;
                }
                """, MOVED);
        s.use();
        s.set("uBefore", BEFORE);
        glUseProgram(0);
        return s;
    }

    // ---- what has no bones

    private static Shader surface(Quality q, String name, String what) {
        return Glsl.link(name, defines(q) + what, CORNERS + Glsl.FRAME + Glsl.SWAYS + """
                out vec3 vAt, vWay, vOwn, vOwnWay;
                out vec2 vUv;
                out vec4 vMarks, vOpen;
                invariant gl_Position;
                void main() {
                    vec4 at = swayed(uModel * vec4(aPlace, 1.0), aMarks);
                    vAt = at.xyz;
                    vWay = mat3(uModel) * aWay.xyz;
                    vOwn = aPlace;
                    vOwnWay = aWay.xyz;
                    vUv = aUv;
                    vMarks = aMarks;
                    vOpen = aOpen;
                #ifdef MARK
                    // a little nearer than the wall it is in, though it is seen in the same place
                    at.xyz += (uEye.xyz - at.xyz) * (0.0015 + 1.5 * uShadowMap.y) + aWay.xyz * 0.0008;
                #endif
                    gl_Position = uViewProj * at;
                }
                """, lit(q));
    }

    /** All the light there is on what is drawn. */
    private static String lit(Quality q) {
        return Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Glsl.FOG + Glsl.SHINE + Glsl.NOISE_FN + Sky.GLSL + Glsl.SURFACE + """
                in vec3 vAt, vWay, vOwn, vOwnWay;
                in vec2 vUv;
                in vec4 vMarks, vOpen;
                uniform sampler2D uContact, uLast, uDepth;
                uniform float uSways, uOff;    // (uOff: how far off itself what is drawn may lie, for it is a simpler copy)
                layout(location = 0) out vec4 oLight;
                """ + (q.close > 0 ? Glsl.CLOSE : "") + (q.mirror > 0 ? Glsl.MIRRORS : "") + """

                void main() {
                    vec3 V = uEye.xyz - vAt;
                    float far = length(V);
                    V /= far;
                #ifdef PERSON
                    // (the inside of cloth, seen from within; but a sliver turned over in a crease, whose normal is its neighbours', is
                    // lit as they are)
                    vec3 way = normalize(vWay);
                    if (!gl_FrontFacing && dot(way, V) < 0.0) way = -way;
                #else
                    if (uStrip.x > 0.0 && torn(vUv, vMarks)) discard;
                    float side = gl_FrontFacing ? 1.0 : -1.0;
                    vec3 way = normalize(vWay) * side;
                #endif
                #ifdef MARK
                    vec2 lies = vMarks.zw;
                    own = sq(vOpen.rgb);
                #else
                    vec2 lies = vOpen.xy;
                #endif
                    Made m = surface(vOwn, normalize(vOwnWay), vAt, way, vUv, vMarks, lies.x);
                #ifdef MARK
                    if (covers < 0.004) discard;
                #endif
                #ifdef PERSON
                    if (covers < uSkin.w) discard;
                #endif
                    vec3 N = m.way;
                    // where the bumps are finer than a pixel their shine spreads instead of glittering (Tokuyoshi and Kaplanyan)
                    vec3 nx = dFdx(N), ny = dFdy(N);
                    float bumps = m.bumps + min((dot(nx, nx) + dot(ny, ny)) * 0.32, 0.18);
                    vec2 screen = gl_FragCoord.xy * uScreen.zw;
                    float z = metres(gl_FragCoord.z), lift = 0.01 + uOff;        // (how far off itself it asks for its shadows)
                    // (what is all bumps faces every way at once, and so its lamp less than a smooth thing would)
                    float turned = 1.0 / (1.0 + 0.5 * m.bumps);
                    vec3 f0 = mix(vec3(0.04), m.colour, m.metal);
                    Face f = face(N, way, V, m.colour * ((1.0 - m.metal) * turned / PI), f0, m.rough, bumps);
                    float NoV = f.NoV, blurred = sqrt(sqrt(min(f.a2 + bumps, 1.0)));       // (how rough it is, bumps and all)
                    float open = lies.y;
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
                            float s = lampShade(b, vAt + way * (lift + 0.6 * d / abs(b.w)) - p.xyz, way, p.w, aim);
                            vec4 e = texelFetch(uLamps, l + 4);
                            if (e.w != 0.0 && s > 0.0) s = min(s, lampShade(e, vAt + way * (lift + 0.6 * d / abs(e.w)) - p.xyz, way, p.w, aim));
                            on *= s;
                            if (on <= 0.0) continue;
                        }
                        light += lit(f, L, c.w / d, over) * c.rgb * (fade(d2, p.w) * on);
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
                            float on = moonShade(vAt, way, lift, gl_FragCoord.xy + uGrain.z);
                #if CLOSE_STEPS > 0
                            if (on > 0.0 && z < 30.0 && uSways == 0.0) on *= mix(close(vAt, way, L, z, 0.12 + 0.02 * z), 1.0, smoothstep(20.0, 30.0, z));
                #endif
                            if (on > 0.0) light += lit(f, L, 0.01, over) * uMoonColour.rgb * (k * on);
                        }
                    }
                    // the soft light of everything round about, and its mirror image
                    vec3 ask = vAt + way * uProbeFrom.w;
                    light += softLight(ask, N * turned) * m.colour * ((1.0 - m.metal) * open);
                    vec3 R = reflect(-V, f.S);
                    float shut = clamp(pow(NoV + open, exp2(-16.0 * blurred - 1.0)) - 1.0 + open, 0.0, 1.0);
                #if MIRROR_STEPS > 0
                    // (what still water mirrors is looked for one by one, and need not be guessed at)
                    shut = mix(1.0, shut, smoothstep(0.1, 0.35, blurred));
                #endif
                    vec3 shown = mirrored(f0, m.rough, NoV), seen = softLight(ask, R) * shut;
                    if (uSky.w > 0.0 && R.y > 0.0 && blurred < 0.35) {
                        // still water has the sky itself in it
                        seen = mix(sky(R, 0.001 + blurred * blurred, false) * shut, seen, smoothstep(0.2, 0.35, blurred));
                    }
                #if MIRROR_STEPS > 0
                    float sharp = 1.0 - smoothstep(0.35, 0.6, blurred);
                    if (sharp > 0.0 && uFogMore.y > 0.5) {
                        vec4 r = mirror(vAt + way * 0.01, R, blurred, z);
                        seen = mix(seen, r.rgb, r.a * sharp);
                    }
                #endif
                    light += seen * shown;

                    vec4 fog = fogTo(screen, z);
                #ifdef MARK
                    oLight = vec4((light * fog.a + fog.rgb) * covers, covers);
                    return;
                #endif
                #ifdef PERSON
                    // (a brow, a lens: what is behind it shows through)
                    if (uStrip.w <= 1.5) covers = 1.0;
                    oLight = vec4((light * fog.a + fog.rgb) * covers, covers);
                    return;
                #endif
                    if (uStrip.w > 1.5) {
                        // glass: only what it mirrors, and it hides as much of what is behind it
                        float hides = clamp(0.06 + 0.94 * pow(1.0 - NoV, 5.0), 0.0, 1.0);
                        oLight = vec4(light * fog.a, hides);
                        return;
                    }
                    oLight = vec4(light * fog.a + fog.rgb, 1.0);
                }
                """;
    }

    /** Where nothing stands: the sky, and all the fog before it. */
    static Shader sky(Quality q) {
        return Glsl.link("world sky", defines(q), """
                void main() {
                    vec2 c = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    gl_Position = vec4(c * 2.0 - 1.0, 1.0, 1.0);
                }
                """, Glsl.FRAME + "uniform sampler3D uNoise;\n" + Glsl.FOG + Sky.GLSL + """
                layout(location = 0) out vec4 oLight;
                void main() {
                    vec2 screen = gl_FragCoord.xy * uScreen.zw;
                    vec4 far = uInvViewProj * vec4(screen * 2.0 - 1.0, 1.0, 1.0);
                    vec3 d = far.xyz / far.w - uEye.xyz;
                    // (how wide a pixel looks: between two rays side by side)
                    vec3 a = normalize(d);
                    float pixel = max(length(dFdx(a)), length(dFdy(a)));
                    vec4 fog = fogTo(screen, 700.0);
                    oLight = vec4(sky(a, pixel, true) * fog.a + fog.rgb, 1.0);
                }
                """);
    }

    /** A ghost: seen mostly at its edges, fading out toward its hem, wisps rising in it. Laid over what is behind it. */
    static Shader ghost(Quality q) {
        return Glsl.link("world ghost", defines(q), CORNERS + Glsl.FRAME + """
                out vec3 vAt, vWay, vOwn;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    vAt = at.xyz;
                    vWay = mat3(uModel) * aWay.xyz;
                    vOwn = aPlace;
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + Glsl.FOG + """
                in vec3 vAt, vWay, vOwn;
                uniform sampler3D uNoise;
                uniform vec3 uTint;
                uniform vec4 uGlow;         // x: how strong
                layout(location = 0) out vec4 oLight;
                void main() {
                    float edge = 1.0 - pow(clamp(abs(dot(normalize(vWay), normalize(uEye.xyz - vAt))), 0.0, 1.0), 0.84);
                    vec3 p = vec3(vOwn.x * 5.0, vOwn.y * 1.3 - uEye.w * 0.35, vOwn.z * 5.0) / 16.0;
                    float wisps = texture(uNoise, p + (texture(uNoise, p.yzx * 1.3).r - 0.5) * 0.12).r;
                    float k = clamp((0.80 * pow(edge, 1.9) + 0.06) * smoothstep(0.15, 1.25, vOwn.y) * mix(0.45, 1.25, smoothstep(0.25, 0.65, wisps)), 0.0, 1.0);
                    vec4 fog = fogTo(gl_FragCoord.xy * uScreen.zw, metres(gl_FragCoord.z));
                    vec3 light = mix(uTint, vec3(0.85, 0.96, 1.0), edge * edge * edge) * uGlow.x;
                    oLight = vec4((light * fog.a + fog.rgb) * k, k);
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
                vec3 at(vec2 o) { return min(textureLod(uPicture, vScreen + o * uTexel, 0.0).rgb, vec3(uMost)); }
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
                uniform vec4 uLook;         // the player's own: brightness, contrast, one over gamma, help for colour vision
                uniform vec3 uSharp;        // a pixel's step in the picture; how much crisper than it came to rest (0: not at all)
                out vec4 oColour;
                float sq(float x) { return x * x; }
                float speckle(vec2 p) {
                    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
                }
                const vec3 BRIGHT = vec3(0.2126, 0.7152, 0.0722);
                vec3 light(vec2 o) { return textureLod(uPicture, vScreen + o * uSharp.xy, 0.0).rgb; }
                // the game's tone curve
                vec3 toned(vec3 c) { return clamp(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 0.0, 1.0); }
                // how bright a place is on it, its root
                float bright(vec3 l) {
                    float c = dot(l, BRIGHT) * uFinish.x;
                    return sqrt(min(c * (2.51 * c + 0.03) / (c * (2.43 * c + 0.59) + 0.14), 1.0));
                }
                void main() {
                    vec3 glow = texture(uLast, vScreen).rgb * uFinish.y, here = light(vec2(0.0)) + glow, c = toned(here * uFinish.x);
                    if (uSharp.z > 0.0) {
                        // crisper where there is room for it, not past white or black (AMD's contrast adaptive sharpening)
                        float m = bright(here), n = bright(light(vec2(0.0, 1.0)) + glow), s = bright(light(vec2(0.0, -1.0)) + glow),
                                e = bright(light(vec2(1.0, 0.0)) + glow), w = bright(light(vec2(-1.0, 0.0)) + glow);
                        float lo = min(m, min(min(n, s), min(e, w))), hi = max(m, max(max(n, s), max(e, w)));
                        float k = sqrt(clamp(min(lo, 1.0 - hi) / max(hi, 1e-3), 0.0, 1.0)) * -uSharp.z;
                        c = min(c * sq(max((m + (n + s + e + w) * k) / ((1.0 + 4.0 * k) * max(m, 1e-3)), 0.0)), 1.0);
                    }
                    if (uLook.w > 0.0) {
                        // the colours told apart less easily are pushed apart, as the arcade's own picture has it (Daltonisation)
                        mat3 seen = uLook.w < 1.5 ? mat3(0.567, 0.558, 0.0, 0.433, 0.442, 0.242, 0.0, 0.0, 0.758)
                                : uLook.w < 2.5 ? mat3(0.625, 0.70, 0.0, 0.375, 0.30, 0.30, 0.0, 0.0, 0.70)
                                : mat3(0.95, 0.0, 0.0, 0.05, 0.433, 0.475, 0.0, 0.567, 0.525);
                        c = clamp(c + mat3(0.0, 0.7, 0.7, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0) * (c - seen * c), 0.0, 1.0);
                    }
                    float l = dot(c, BRIGHT);
                    c = (mix(vec3(l), c, uFinish.z) - 0.5) * uLook.y + 0.5 + uLook.x;
                    c = pow(clamp(c, 0.0, 1.0), vec3(uLook.z));
                    vec2 q = vScreen * 2.0 - 1.0;
                    c *= 1.0 - uFinish.w * pow(clamp(dot(q, q) * 0.5, 0.0, 1.0), 1.4);
                    oColour = vec4(c + (speckle(gl_FragCoord.xy) - 0.5) / 255.0, 1.0);
                }
                """);
    }
}
