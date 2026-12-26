package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import static org.lwjgl.opengl.GL33C.glUseProgram;

/** The shaders of the world itself: distances only, surfaces in their light, and the finished picture. */
final class WorldShaders {

    private WorldShaders() {}

    /**
     * A corner as {@link Shapes} lays it out, and the matrix that puts it where it stands: {@code uModel}, or, in a program made with {@link
     * #MANY}, that of each of its {@link Copies}. {@code own}: what is that one's own - its shade, and how open it stands.
     */
    static final String CORNERS = """
            layout(location = 0) in vec3 aPlace;
            layout(location = 1) in vec4 aWay;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aMarks;
            layout(location = 4) in vec4 aOpen;
            #ifdef COPIES
            """ + Copies.GLSL + """
            // (a part whose number is 0 goes on from one copy to the next, and has the same shade in all of them)
            vec4 shaded(vec4 own) { return vec4(aMarks.x > 0.0 ? fract(aMarks.x + own.x) : 0.0, aMarks.yzw); }
            #else
            uniform mat4 uModel;
            mat4 stands(out vec4 own) { own = vec4(0.0, 1.0, 0.0, 0.0); return uModel; }
            vec4 shaded(vec4 own) { return aMarks; }
            #endif
            """;
    /** For what stands in many places at once. */
    private static final String MANY = "#define COPIES\n";

    /** A triangle over the whole picture, from nothing. */
    static final String FULL_VS = """
            out vec2 vScreen;
            void main() {
                vScreen = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                gl_Position = vec4(vScreen * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    /** Distances alone, for a lamp's shadows; {@code many}: of {@link Copies}. */
    static Shader depth(boolean many) {
        return Glsl.link(many ? "world copies depth" : "world depth", many ? MANY : "", CORNERS + """
                uniform mat4 uMatrix;
                void main() {
                    vec4 own;
                    mat4 m = stands(own);
                    gl_Position = uMatrix * (m * vec4(aPlace, 1.0));
                }
                """, "void main() {}\n");
    }

    /** The room's depth as the camera has it, to the last bit as {@link #surface} works it out. */
    static Shader seen(boolean many) {
        return Glsl.link(many ? "world copies seen" : "world seen", many ? MANY : "", CORNERS + Glsl.FRAME + Glsl.SWAYS + """
                invariant gl_Position;
                void main() {
                    vec4 own;
                    mat4 m = stands(own);
                    vec4 at = swayed(m * vec4(aPlace, 1.0), aMarks);
                    gl_Position = uViewProj * at;
                }
                """, "void main() {}\n");
    }

    /** The same for {@link Grass}. */
    static Shader grassSeen() {
        return Glsl.link("world grass seen", "", Glsl.FRAME + Grass.BLADES + """
                invariant gl_Position;
                void main() {
                    vec3 at, way, tone;
                    float up;
                    blade(at, way, tone, up);
                    gl_Position = uViewProj * vec4(at, 1.0);
                }
                """, "void main() {}\n");
    }

    /** The same for cloth with torn rims: what is torn away is not there. */
    static Shader seenTorn(boolean many) {
        return Glsl.link(many ? "world copies seen torn" : "world seen torn", many ? MANY : "", CORNERS + Glsl.FRAME + Glsl.SWAYS + """
                invariant gl_Position;
                out vec2 vUv;
                out vec4 vMarks;
                void main() {
                    vec4 own;
                    mat4 m = stands(own);
                    vec4 at = swayed(m * vec4(aPlace, 1.0), aMarks);
                    vUv = aUv;
                    vMarks = shaded(own);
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
        return "#define SHADE " + q.shade + "\n#define DOOR_STEPS " + (q.mirror == 0 ? 20 : 36) + "\n#define MIRROR_STEPS " + q.mirror + "\n#define CONTACT " + q.contact + "\n#define CLOSE_STEPS " + q.close
                + "\n#define FOG_POWER 1.6\n";
    }

    /** Surfaces in their light; {@code many}: those of {@link Copies}. */
    static Shader surface(Quality q, boolean many) {
        return surface(q, many ? "world copies surface" : "world surface", many ? MANY : "");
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

    /** {@link Grass} in its light. */
    static Shader grass(Quality q) {
        return Glsl.link("world grass", defines(q) + "#undef MIRROR_STEPS\n#define MIRROR_STEPS 0\n#define GRASS\n", Glsl.FRAME + Grass.BLADES + """
                out vec3 vAt, vWay, vOwn, vOwnWay;
                out vec2 vUv;
                out vec4 vMarks, vOpen;
                invariant gl_Position;
                void main() {
                    float up;
                    blade(vAt, vWay, vOwn, up);
                    vOwnWay = vWay;
                    vUv = vec2(up, 0.0);
                    vMarks = vec4(0.0);
                    vOpen = vec4(1.0, aTuft.w * mix(0.35, 1.0, up), 0.0, 0.0);
                    gl_Position = uViewProj * vec4(vAt, 1.0);
                }
                """, lit(q));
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
                out vec3 vOwn;
                void main() {
                    vec4 at;
                    vec3 way;
                    posed(at, way);
                    vUv = aUv;
                    vOwn = aPlace;
                    gl_Position = uViewProj * at;
                }
                """, cut ? "uniform sampler3D uNoise;\n" + Glsl.CRUMBS + """
                in vec2 vUv;
                in vec3 vOwn;
                uniform sampler2D uColour;
                uniform vec4 uSkin;
                void main() {
                    if (texture(uColour, vUv).a < uSkin.w || uGone.x > 0.0 && crumb(vOwn) < 0.0) discard;
                }
                """ : "void main() {}\n");
    }

    /** The depth of the shroud of somebody one sees through: of what of it hides anything at all. */
    static Shader shroudSeen() {
        return Glsl.link("world shroud seen", "#define SPIRIT\n", Glsl.POSED + Glsl.FRAME + """
                invariant gl_Position;
                out vec2 vUv;
                out vec3 vOwn;
                void main() {
                    vec4 at;
                    vec3 way;
                    posed(at, way);
                    vUv = aUv;
                    vOwn = aPlace;
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + "uniform sampler3D uNoise;\n" + Glsl.CRUMBS + Glsl.SHROUD + """
                in vec2 vUv;
                in vec3 vOwn;
                uniform sampler2D uRough;
                void main() {
                    if (texture(uRough, vUv).r * hem(vOwn, wisps(vOwn)) < 0.22 || uGone.x > 0.0 && crumb(vOwn) < 0.05) discard;
                }
                """);
    }

    /** Somebody in their light. */
    static Shader person(Quality q) {
        return person("world person", defines(q) + "#define PERSON\n", q);
    }

    /** ... somebody one sees through, who shines ({@link Figure.Spirit}). */
    static Shader spirit(Quality q) {
        return person("world spirit", defines(q) + "#define PERSON\n#define SPIRIT\n", q);
    }

    private static Shader person(String name, String defines, Quality q) {
        return Glsl.link(name, defines, Glsl.POSED + Glsl.FRAME + """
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
            uniform int uThrough;
            layout(location = 0) out vec2 oMoved;
            void main() {
                // (only of what is seen: what is as far off as the depth picture has it here, or, where one sees through it, nearer)
                float here = metres(gl_FragCoord.z), there = metres(texelFetch(uDepth, ivec2(gl_FragCoord.xy), 0).r), behind = here - there;
                if (max(behind, uThrough > 0 ? 0.0 : -behind) > 0.01 + 0.02 * here) discard;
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
                    vec4 own;
                    mat4 m = stands(own);
                    vec4 at = swayed(m * vec4(aPlace, 1.0), aMarks);
                    vAt = at.xyz;
                    // (where a thing is drawn out wider than it is long, its faces turn otherwise than its corners go)
                    vWay = mat3(cross(m[1].xyz, m[2].xyz), cross(m[2].xyz, m[0].xyz), cross(m[0].xyz, m[1].xyz)) * aWay.xyz;
                #ifdef COPIES
                    // (its texture lies in the room's space instead of its own: neighbours join, and no two copies look alike)
                    vOwn = (m * vec4(aPlace, 1.0)).xyz;
                    vOwnWay = vWay;
                #else
                    vOwn = aPlace;
                    vOwnWay = aWay.xyz;
                #endif
                    vUv = aUv;
                    vMarks = shaded(own);
                    vOpen = vec4(aOpen.x, aOpen.y * own.y, aOpen.zw);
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
        return Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Glsl.FOG + Glsl.SHINE + Glsl.NOISE_FN + Glsl.CRUMBS + "#ifdef SPIRIT\n" + Glsl.SHROUD + "#endif\n" + Sky.GLSL + Glsl.SURFACE + Glsl.TAKEN + """
                in vec3 vAt, vWay, vOwn, vOwnWay;
                in vec2 vUv;
                in vec4 vMarks, vOpen;
                uniform sampler2D uContact, uLast, uDepth;
                uniform float uSways, uOff;    // (uOff: how far off itself what is drawn may lie, for it is a simpler copy)
                layout(location = 0) out vec4 oLight;
                """ + (q.close > 0 ? Glsl.CLOSE : "") + (q.mirror > 0 ? Glsl.MIRRORS : "") + """

                // which way a place faces, unit length: the way other, where its corners do not say (of two triangles back to back each
                // cancels out what the other says)
                vec3 faces(vec3 way, vec3 other) {
                    float l = dot(way, way);
                    return l > 1e-12 ? way * inversesqrt(l) : other;
                }
                #ifdef GRASS
                // a lamp behind a blade shines through it
                vec3 through(vec3 colour, vec3 V, vec3 L) {
                    return sqrt(colour) * vec3(0.30, 0.27, 0.10) * (0.16 * pow(max(-dot(V, L), 0.0), 5.0));
                }
                #endif
                void main() {
                    vec3 V = uEye.xyz - vAt;
                    float far = length(V);
                    V /= far;
                #ifdef PERSON
                    // (the inside of cloth, seen from within; but a sliver turned over in a crease, whose normal is its neighbours', is
                    // lit as they are)
                    vec3 way = faces(vWay, V);
                    if (!gl_FrontFacing && dot(way, V) < 0.0) way = -way;
                #elif defined(GRASS)
                    vec3 way = faces(vWay, V);
                #else
                    if (uStrip.x > 0.0 && torn(vUv, vMarks)) discard;
                    float side = gl_FrontFacing ? 1.0 : -1.0;
                    vec3 way = faces(vWay * side, V);
                #endif
                #ifdef MARK
                    vec2 lies = vMarks.zw;
                    own = sq(vOpen.rgb);
                #else
                    vec2 lies = vOpen.xy;
                #endif
                    Made m = surface(vOwn, faces(vOwnWay, vec3(0.0, 1.0, 0.0)), vAt, way, vUv, vMarks, lies.x);
                #ifdef MARK
                    if (covers < 0.004) discard;
                #endif
                #ifdef TAKEN
                    vec3 own_ = m.glow;
                    m.glow = vec3(0.0);
                    float ice = taken(m, vOwn, V);
                    vec3 held = m.glow;
                    m.glow += own_ * (1.0 - 0.7 * ice);
                #endif
                #ifdef PERSON
                    if (covers < uSkin.w) discard;
                #ifdef SPIRIT
                    // it shines where one looks along it, and where the light in it falls on it from within; wisps of it rise
                    float rises = wisps(vOwn), rim = pow(1.0 - clamp(abs(dot(m.way, V)), 0.0, 1.0), 2.6), left = 1.0;
                    vec3 inner = vOwn - uHeart.xyz, burns = vec3(0.0);
                    float heart = uAs.y / (1.0 + dot(inner, inner) / sq(uHeart.w)) * (1.0 - 0.9 * smoothstep(0.12, 0.26, inner.y));
                    if (uGone.x > 0.0) {
                        float edge = crumb(vOwn);
                        if (edge < 0.0) discard;
                        left = smoothstep(0.0, 0.12, edge);
                        burns = uGone.yzw * (2.4 * sq(1.0 - min(edge / 0.16, 1.0)));
                    }
                    if (uAs.x < 1.5) {
                        covers = texture(uRough, vUv).r;
                        // (from inside it is darker: a hood with a face in it; and a whole fold of it seen along is no white wall)
                        float shines = uSpirit.w * (gl_FrontFacing ? 1.0 : 0.4) * mix(0.35, 1.5, rises) * (0.04 + rim / (1.0 + 1.3 * rim));
                        vec3 shine = uSpirit.rgb * (shines + heart * (1.3 - covers)) + burns;
                        covers *= hem(vOwn, rises) * left;
                        if (uAs.x < 0.5) {
                            oLight = vec4(shine * (covers * 0.25 * fogTo(gl_FragCoord.xy * uScreen.zw, metres(gl_FragCoord.z)).a), 0.0);
                            return;
                        }
                        covers *= mix(mix(0.60, 0.95, rim), 0.97, 0.8 * ice);
                        m.colour *= mix(0.45 * (0.45 + 0.65 * uSpirit.rgb), vec3(0.8), ice);
                        m.glow = shine * (1.0 - 0.6 * ice) + held;
                    } else {
                        covers = 0.96 * left;
                        m.colour = dot(m.colour, vec3(0.30, 0.59, 0.11)) * (0.35 + 0.85 * uSpirit.rgb);
                        // (what its heart does not light is as pale as old bone in moonlight, never black)
                        m.glow = m.glow * (uGlow.a > 0.5 ? 0.36 * uAs.y : 1.0) + uSpirit.rgb * (uSpirit.w * 0.45 * rim) + m.colour * (uSpirit.w * 0.35) + burns;
                    }
                #else
                    if (uGone.x > 0.0) {
                        // burnt at the edge of what is gone, and a thread of light along it
                        float edge = crumb(vOwn);
                        if (edge < 0.0) discard;
                        m.colour *= mix(0.12, 1.0, smoothstep(0.0, 0.16, edge));
                        m.glow += uGone.yzw * (9.0 * sq(1.0 - min(edge / 0.055, 1.0)));
                    }
                #endif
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
                #if CONTACT > 0 && !defined(SPIRIT)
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
                #ifdef PERSON
                        // (an eye used to the light of fires sees skin and cloth in it paler than a camera would)
                        c.rgb = mix(c.rgb, vec3(dot(c.rgb, vec3(0.30, 0.59, 0.11))), 0.36);
                #endif
                        vec4 b = texelFetch(uLamps, l + 3);
                        if (b.w != 0.0) {
                            float s = lampShade(b, vAt + way * (lift + 0.6 * d / abs(b.w)) - p.xyz, way, p.w, aim);
                            vec4 e = texelFetch(uLamps, l + 4);
                            if (e.w != 0.0 && s > 0.0) s = min(s, lampShade(e, vAt + way * (lift + 0.6 * d / abs(e.w)) - p.xyz, way, p.w, aim));
                            on *= s;
                            if (on <= 0.0) continue;
                        }
                        light += lit(f, L, c.w / d, over) * c.rgb * (fade(d2, p.w) * on);
                #ifdef GRASS
                        light += through(m.colour, V, L) * c.rgb * (fade(d2, p.w) * on);
                #endif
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
                #if CLOSE_STEPS > 0 && !defined(GRASS)
                            if (on > 0.0 && z < 30.0 && uSways == 0.0) on *= mix(close(vAt, way, L, z, 0.12 + 0.02 * z), 1.0, smoothstep(20.0, 30.0, z));
                #endif
                            if (on > 0.0) light += lit(f, L, 0.01, over) * uMoonColour.rgb * (k * on);
                #ifdef GRASS
                            light += through(m.colour, V, L) * uMoonColour.rgb * (k * on);
                #endif
                        }
                    }
                    // the soft light of everything round about, and its mirror image
                    vec3 ask = vAt + way * uProbeFrom.w;
                    vec3 about = softLight(ask, N * turned);
                #ifdef PERSON
                    about = mix(about, vec3(dot(about, vec3(0.30, 0.59, 0.11))), 0.30);
                #endif
                    light += about * m.colour * ((1.0 - m.metal) * open);
                    vec3 R = reflect(-V, f.S);
                    float shut = clamp(pow(NoV + open, exp2(-16.0 * blurred - 1.0)) - 1.0 + open, 0.0, 1.0);
                #if MIRROR_STEPS > 0
                    // (what still water mirrors is looked for one by one, and need not be guessed at)
                    shut = mix(1.0, shut, smoothstep(0.1, 0.35, blurred));
                #endif
                    // (in still water it is what is overhead that shows: stone, by the light that comes up to it)
                    bool still = blurred < 0.2 && m.metal < 0.5 && way.y > 0.95 && R.y > 0.0;
                    vec3 shown = mirrored(f0, m.rough, NoV), seen = softLight(still ? vAt + R * 3.0 : ask, still ? -R : R) * (still ? vec3(0.30, 0.26, 0.22) : vec3(shut));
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

    /** The world's picture as it came to rest, and how far off everything in it is, for a {@link Glimpse}. */
    static Shader kept() {
        return Glsl.link("world kept", "", FULL_VS, Glsl.FRAME + """
                in vec2 vScreen;
                uniform sampler2D uPicture, uDepth;
                layout(location = 0) out vec3 oLight;
                layout(location = 1) out float oFar;
                void main() {
                    vec4 c = textureLod(uPicture, vScreen, 0.0);
                    float d = texelFetch(uDepth, ivec2(vScreen * uScreen.xy), 0).r;
                    oLight = real(c) ? c.rgb : vec3(0.0);
                    oFar = d == 1.0 ? 5000.0 : metres(d);
                }
                """);
    }

    /**
     * A doorway one looks through into another room, of which there is a {@link Glimpse}: a ray goes on from the sheet that hangs in the door until it meets what
     * that picture shows. A film of mist hangs in the door, brighter at its edges and never quite still, for this is no hole in a wall.
     */
    static Shader through(Quality q) {
        return Glsl.link("world through", defines(q), CORNERS + Glsl.FRAME + """
                out vec3 vOwn, vInto;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    vOwn = aPlace;
                    vInto = (at.xyz - uEye.xyz) * mat3(uModel);
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + Glsl.FOG + """
                in vec3 vOwn, vInto;
                uniform sampler3D uNoise;
                uniform sampler2D uPicture, uMorphs;    // the light, and how far off
                uniform vec3 uTint;
                uniform vec4 uGlow;         // how far it has cleared up, how much brighter than this room, how strong the film is
                uniform vec4 uWide;         // half the picture across and up (tangents), how high its eye was; w: its pixels for each of this screen's
                layout(location = 0) out vec4 oLight;
                // half as wide as the door is, upright so high, and the bows over that
                const float HALF = 1.20, SPRING = 2.10, BOW = 2.766, NEAREST = 0.30, FARTHEST = 160.0;
                vec2 on(vec3 p) { return p.xy / (-p.z * uWide.xy) * 0.5 + 0.5; }
                float far(vec3 p) { return textureLod(uMorphs, clamp(on(p), vec2(0.001), vec2(0.999)), 0.0).r; }
                void main() {
                    float t = uEye.w;
                    vec3 d = normalize(vInto), o = vec3(vOwn.x, vOwn.y - uWide.z, 0.0);
                    vec3 q = vec3(vOwn.xy * 0.42, t * 0.05);
                    float a = texture(uNoise, q).r, b = texture(uNoise, q.zxy * 1.7 + 0.31).r;
                    d.xy += (vec2(a, b) - 0.5) * 0.010;
                    d.z = min(d.z, -0.04);
                    d /= -d.z;              // a metre ahead for each metre of it
                    float s = NEAREST, was = 0.05, hit = -1.0, past = -1.0, more = pow(FARTHEST / NEAREST, 1.0 / float(DOOR_STEPS));
                    for (int i = 0; i < DOOR_STEPS + uNoUnroll; i++) {
                        float z = far(o + d * s);
                        if (s > z) {
                            float lo = was, hi = s;
                            for (int k = 0; k < 6; k++) {
                                float m = (lo + hi) * 0.5;
                                if (m > far(o + d * m)) hi = m;
                                else lo = m;
                            }
                            // (what it only passes behind, a column say, it does not meet; how far one point is from the next goes by how far off they are)
                            z = far(o + d * hi);
                            if (hi - z < 0.04 + 0.003 * z * z) {
                                hit = hi;
                                break;
                            }
                            if (past < 0.0) past = lo;
                        }
                        was = s;
                        s *= more;
                    }
                    float at = hit > 0.0 ? hit : past > 0.0 && past < 12.0 ? past : FARTHEST * 4.0;
                    vec3 p = o + d * at;
                    // the floor right behind the door is below the edge of the picture: it is what lies behind that once more, the other way round
                    float edge = 1.03 * uWide.z / uWide.y, foot = d.y < 0.0 ? vOwn.y / -d.y : 1e6;
                    if (foot < edge) p = vec3(o.xy + d.xy * foot, foot - 2.0 * edge);
                    float eye = length(vInto), lod = log2(max(1.0, uWide.w * (at + eye) / at));
                    vec3 light = textureLod(uPicture, clamp(on(p), vec2(0.001), vec2(0.999)), lod).rgb * uGlow.y;
                    // the film: how far this place is from the stone round it
                    float bow = vOwn.y > SPRING ? BOW - length(vec2(abs(vOwn.x) + BOW - HALF, vOwn.y - SPRING)) : HALF - abs(vOwn.x);
                    float rim = exp(-max(min(bow, vOwn.y + 0.10), 0.0) * 6.5), mist = smoothstep(0.35, 0.80, a * 0.6 + b * 0.5);
                    light = light * (1.0 - 0.05 * mist) + uTint * (uGlow.z * (0.004 + 0.010 * mist + (0.05 + 0.25 * mist) * rim));
                    vec4 fog = fogTo(gl_FragCoord.xy * uScreen.zw, metres(gl_FragCoord.z));
                    vec4 all = vec4(light * fog.a + fog.rgb, 1.0);
                    if (!real(all)) all = vec4(0.0, 0.0, 0.0, 1.0);
                    oLight = all * uGlow.x;
                }
                """);
    }

    /**
     * A doorway one looks through, down a passage of stone that is not there: its walls, its floor and its pointed vault, lit
     * by something bright at its far end, with mist drifting in it and rays that come out of it. Worked out for every point
     * of the sheet that hangs in the door ({@code ShooterProps.veil}: its own axes are the door's). Gone where {@code
     * marks.w} is 1.
     */
    static Shader veil(Quality q) {
        return Glsl.link("world veil", defines(q), CORNERS + Glsl.FRAME + """
                out vec3 vOwn, vInto;
                out vec4 vMarks;
                void main() {
                    vec4 at = uModel * vec4(aPlace, 1.0);
                    vOwn = aPlace;
                    // (the way one looks in its own axes: z comes out of it)
                    vInto = (at.xyz - uEye.xyz) * mat3(uModel);
                    vMarks = aMarks;
                    gl_Position = uViewProj * at;
                }
                """, Glsl.FRAME + Glsl.FOG + """
                in vec3 vOwn, vInto;
                in vec4 vMarks;
                uniform sampler3D uNoise;
                uniform vec3 uTint;
                uniform vec4 uGlow;         // x: how strong
                layout(location = 0) out vec4 oLight;
                // the passage: half as wide as it is, upright so high, the bows of its vault, and how far down it shines
                const float HALF = 1.20, SPRING = 2.10, BOW = 2.766, LONG = 8.0;
                const vec3 SHINES = vec3(0.0, 1.9, -LONG - 0.6);
                float bow(vec2 q, vec2 d) {
                    float a = max(dot(d, d), 1e-6), b = dot(q, d);
                    return (sqrt(max(b * b - a * (dot(q, q) - BOW * BOW), 0.0)) - b) / a;
                }
                void main() {
                    float t = uEye.w;
                    vec3 d = normalize(vInto), p = vec3(vOwn.xy, 0.0), n, light = vec3(0.0);
                    d.z = min(d.z, -0.06);
                    // where it meets stone: a wall, the floor or the vault, or nothing but light at the end
                    float wall = ((d.x < 0.0 ? -HALF : HALF) - p.x) / (abs(d.x) < 1e-4 ? 1e-4 : d.x), vault = min(bow(p.xy - vec2(HALF - BOW, SPRING), d.xy), bow(p.xy - vec2(BOW - HALF, SPRING), d.xy));
                    float to = LONG / -d.z, over = p.y + d.y * vault, end = 1.0;
                    vec2 on = vec2(0.0);
                    if (over > SPRING ? vault < to : wall < to) {
                        to = over > SPRING ? vault : wall;
                        vec3 at = p + d * to;
                        n = over > SPRING ? vec3((vec2(at.x > 0.0 ? HALF - BOW : BOW - HALF, SPRING) - at.xy) / BOW, 0.0) : vec3(-sign(d.x), 0.0, 0.0);
                        on = vec2(-at.z, over > SPRING ? SPRING + BOW * asin(clamp((at.y - SPRING) / BOW, 0.0, 1.0)) : at.y);
                        end = 0.0;
                    }
                    if (d.y < 0.0 && p.y + d.y * to < 0.0) {
                        to = p.y / -d.y;
                        n = vec3(0.0, 1.0, 0.0);
                        on = (p + d * to).zx * vec2(-1.0, 1.0) + vec2(0.3, 7.0);
                        end = 0.0;
                    }
                    if (end == 0.0) {
                        // blocks as long as a man's arm, laid in courses
                        vec3 at = p + d * to, l = SHINES - at;
                        float far = length(l), row = floor(on.y / 0.46), along = on.x / 0.92 + 0.5 * mod(row, 2.0) + 0.23 * sin(row * 7.3);
                        vec2 in_ = abs(vec2(fract(along) - 0.5, fract(on.y / 0.46) - 0.5)) * vec2(0.92, 0.46);
                        float rough = texture(uNoise, vec3(on * 3.1, 2.0 + row) / 16.0).r, worn = texture(uNoise, vec3(on * 0.9, 9.0) / 16.0).r, block = fract(sin(dot(vec2(floor(along), row), vec2(12.99, 78.23))) * 43758.5);
                        float edge = min(0.46 - in_.x, 0.23 - in_.y) + (rough - 0.5) * 0.035;
                        float stone = (0.16 + 0.60 * rough * rough + 0.60 * worn * worn + 0.14 * block) * mix(0.35, 1.0, smoothstep(0.002, 0.040, edge));
                        // (each block lies a little askew, and catches the light its own way)
                        n = normalize(n + vec3(0.0, 0.0, (block - 0.5) * 0.26 + (rough - 0.5) * 0.9));
                        light = uTint * (stone * (100.0 * max(dot(n, l) / far, 0.0) / (far * far) + 0.012));
                    } else {
                        vec2 c = (p + d * to).xy - vec2(0.0, 1.75);
                        light = mix(uTint, vec3(1.0), 0.35) * (2.5 + 9.0 * exp(-dot(c, c) * 0.8));
                    }
                    // and what drifts in it, from the far end to here: it turns, the slower the deeper
                    for (int i = 9; i >= 0; i--) {
                        float deep = 0.12 + 0.86 * float(i), l = deep / -d.z, there = clamp((to - l) / 0.5, 0.0, 1.0);
                        if (there == 0.0) continue;
                        vec3 at = p + d * l;
                        float turn = 0.30 * deep + t * 0.09, s = sin(turn), k = cos(turn);
                        vec2 c = mat2(k, s, -s, k) * (at.xy - vec2(0.0, 1.75));
                        float a = texture(uNoise, vec3(c.x * 1.15, c.y * 0.85 - t * 0.12, deep * 1.7 + t * 0.20) / 16.0).r;
                        float b = texture(uNoise, vec3(deep * 2.3 + a * 1.8, c.x * 2.3 - a * 1.8, c.y * 1.9 - t * 0.35) / 16.0).r;
                        float low = exp(-max(at.y, 0.0) * 2.2), mist = smoothstep(0.42 - 0.10 * low, 0.78, a * 0.55 + b * 0.55);
                        float left = LONG + 0.6 - deep, shone = 0.16 + 7.5 / (1.0 + left * left * 0.42);
                        float hides = clamp((0.035 + (0.34 + 0.30 * low) * mist) * there, 0.0, 1.0);
                        light = mix(light, mix(uTint, vec3(1.0), 0.05 + 0.20 * mist) * (shone * (0.30 + 1.2 * mist)), hides);
                    }
                    // rays of it, from the end past whoever stands in it
                    vec3 q = normalize(SHINES - p), side = normalize(cross(q, vec3(0.0, 1.0, 0.0)));
                    vec2 off = vec2(dot(d, side), dot(d, cross(side, q)));
                    float round_ = atan(off.y, off.x), ray = texture(uNoise, vec3(cos(round_) * 2.9, sin(round_) * 2.9, t * 0.45) / 16.0).r, wide = length(off);
                    light += mix(uTint, vec3(1.0), 0.15) * (smoothstep(0.38, 0.80, ray) * 1.9 * exp(-wide * 3.4) + 1.3 * exp(-wide * 6.5));
                    vec4 fog = fogTo(gl_FragCoord.xy * uScreen.zw, metres(gl_FragCoord.z));
                    float here = 1.0 - smoothstep(0.0, 1.0, vMarks.w);
                    oLight = vec4((light * (uGlow.x * fog.a) + fog.rgb) * here, here);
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
