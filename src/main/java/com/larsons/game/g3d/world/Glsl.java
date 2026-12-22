package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;

import static org.lwjgl.opengl.GL33C.*;

/**
 * What the world's shaders have in common: the numbers of the frame ({@link #FRAME}), light and shadow
 * ({@link #LIGHT}), the soft light ({@link #SOFT}), the fog ({@link #FOG}) and what surfaces are made of
 * ({@link #SURFACE}), each written once and put together by whoever draws with it. OpenGL 3.3 and no more, so that it
 * runs on everything the arcade does.
 *
 * <p>Every sampler has a texture unit of its own in every program ({@link #link}): 16 in all, the most a Mac allows.
 */
final class Glsl {

    private Glsl() {}

    static final int COLOUR = 0, BUMPS = 1, ROUGH = 2, NOISE = 3, SHADOWS = 4, LAMPS = 5, CELLS = 6, PROBES = 7, FOG_UNIT = 8,
            DEPTH = 9, CONTACT = 10, LAST = 11, MIRROR = 12, PICTURE = 13, MORPHS = 14, BONES = 15;
    private static final String[] SAMPLERS = {"uColour", "uBumps", "uRough", "uNoise", "uShadows", "uLamps", "uCells",
            "uProbes", "uFog", "uDepth", "uContact", "uLast", "uMirror", "uPicture", "uMorphs", "uBones"};
    /** Where the frame's numbers are bound. */
    static final int FRAME_BLOCK = 1;

    /** A program of these two shaders ({@code #version} and all that is shared put in front), its samplers in their places. */
    static Shader link(String name, String defines, String vertex, String fragment) {
        Shader s = new Shader(name, "#version 330 core\n" + defines + vertex, "#version 330 core\n" + defines + fragment);
        s.use();
        for (int i = 0; i < SAMPLERS.length; i++) s.set(SAMPLERS[i], i);
        int block = glGetUniformBlockIndex(s.id(), "Frame");
        if (block >= 0) glUniformBlockBinding(s.id(), block, FRAME_BLOCK);
        glUseProgram(0);
        return s;
    }

    static void bind(int unit, int target, int texture) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(target, texture);
    }

    /** The frame's numbers ({@link Frame} writes them), and what everything needs. */
    static final String FRAME = """
            layout(std140) uniform Frame {
                mat4 uViewProj, uView, uLastViewProj, uInvViewProj;
                vec4 uEye;          // where from; w: seconds
                vec4 uScreen;       // pixels across and down, and one over each
                vec4 uClip;         // near, far; a depth's slice is log(z) * z + w
                vec4 uCellGrid;     // the light cells: across, down, deep; w: lamps at most in each
                vec4 uProbeFrom;    // the soft light's grid: its corner; w: how far off a surface to ask it
                vec4 uProbeStep;    // one over its steps; w: its strength
                vec4 uProbeGrid;    // how many each way; w: 0 none
                vec4 uFogThick;     // everywhere, more near the ground, up to where, how uneven
                vec4 uFogColour;    // what it gives off; w: how the lamps light it
                vec4 uFogGrid;      // the fog's cells: across, down, deep; w: how far it goes
                vec4 uFogMore;      // the height it thins at, frames so far, how much of the last frame's is kept, the moon in it
                vec4 uMoonWay;      // toward it (or where it is); w: 0 none, 1 far off, 2 a lamp far above
                vec4 uMoonColour;   // w: how wide its edge is
                vec4 uMoonCone;     // the way it shines; w: cosine of its edge
                vec4 uSkyLow;       // the sky at the horizon; w: 1 out of doors
                vec4 uSkyHigh;      // and overhead; w: how wet the weather makes things
                mat4 uMoonMap;      // from the world to the moon's place in the shadow map
                vec4 uMoonBox;      // the part of the shadow map that is the moon's
                mat4 uMovesMap;     // the same for what moves in its light
                vec4 uMovesBox;     // (all 0: nothing does)
                vec4 uShadowMap;    // one over its width; w: how wide a shadow's edge, texels
            };
            const float PI = 3.14159265;
            float sq(float x) { return x * x; }
            vec3 sq(vec3 x) { return x * x; }
            float metres(float depth) {
                return uClip.x * uClip.y / (uClip.y - depth * (uClip.y - uClip.x));
            }
            // a number between 0 and 1 for a pixel, evenly spread among its neighbours
            float speckle(vec2 p) {
                return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
            }
            """;

    /** The lamps: which of them reach a place, and how much of one's light gets there past what stands in the way. */
    static final String LIGHT = """
            uniform samplerBuffer uLamps;       // five texels a lamp: place, reach | colour, size | way, cone | its shadow | that of what moves
            uniform usamplerBuffer uCells;      // a cell: where its lamps' numbers start, and how many
            uniform sampler2DShadow uShadows;

            ivec2 cellAt(vec2 pixel, float z) {
                ivec3 n = ivec3(uCellGrid.xyz);
                ivec3 c = ivec3(vec3(pixel * uScreen.zw, 1.0) * vec3(n.xy, 0.0));
                c.z = int(clamp(log(max(z, 1e-3)) * uClip.z + uClip.w, 0.0, float(n.z) - 1.0));
                c.xy = clamp(c.xy, ivec2(0), n.xy - 1);
                uint v = texelFetch(uCells, (c.z * n.y + c.y) * n.x + c.x).r;
                return ivec2(int(v >> 8u), int(v & 255u));
            }

            // how much of the light reaches texture place p, d deep, inside a tile from lo to hi; slope: how the depth of what
            // is lit changes from place to place, so that it does not stand in its own shadow
            float shade(vec2 p, float d, vec2 slope, vec2 lo, vec2 hi, float wide) {
                float t = uShadowMap.x;
            #if SHADE == 1
                return textureLod(uShadows, vec3(clamp(p, lo, hi), d), 0.0);
            #elif SHADE == 2
                float s = 0.0;
                vec2 o = vec2(wide * 0.5 * t, -wide * 0.5 * t);
                s += textureLod(uShadows, vec3(clamp(p + o.xx, lo, hi), d + dot(slope, o.xx)), 0.0);
                s += textureLod(uShadows, vec3(clamp(p + o.xy, lo, hi), d + dot(slope, o.xy)), 0.0);
                s += textureLod(uShadows, vec3(clamp(p + o.yx, lo, hi), d + dot(slope, o.yx)), 0.0);
                s += textureLod(uShadows, vec3(clamp(p + o.yy, lo, hi), d + dot(slope, o.yy)), 0.0);
                return s * 0.25;
            #else
                float s = 0.0, total = 0.0;
                for (int y = -1; y <= 1 + uNoUnroll; y++) {
                    for (int x = -1; x <= 1; x++) {
                        float k = (x == 0 ? 2.0 : 1.0) * (y == 0 ? 2.0 : 1.0);
                        vec2 o = vec2(x, y) * wide * t;
                        s += k * textureLod(uShadows, vec3(clamp(p + o, lo, hi), d + dot(slope, o)), 0.0);
                        total += k;
                    }
                }
                return s / total;
            #endif
            }

            // a lamp's shadow: six tiles side by side, three across and two down, one for each way it can shine; a lamp that is
            // aimed has a single one that looks its way (box.w below 0)
            // box: the first tile's corner, a tile's size (texture units), how many texels it is; v: from the lamp to the place;
            // n: which way the place faces (0: it is fog); aim: which way the lamp shines, and how
            float lampShade(vec4 box, vec3 v, vec3 n, float reach, vec4 aim) {
                vec3 right, up, ahead;
                vec2 tile = vec2(0.0);
                float spread = 1.0, texels = abs(box.w);
                if (box.w < 0.0) {
                    ahead = aim.xyz;
                    right = normalize(cross(ahead, abs(ahead.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0)));
                    up = cross(right, ahead);
                    spread = aim.w < -1.5 ? 2.0 : min(2.0, sqrt(1.0 - aim.w * aim.w) / max(aim.w, 0.01) * 1.06);
                } else {
                    vec3 a = abs(v);
                    if (a.x >= a.y && a.x >= a.z) {
                        float s = v.x > 0.0 ? 1.0 : -1.0;
                        ahead = vec3(s, 0.0, 0.0);
                        right = vec3(0.0, 0.0, -s);
                        up = vec3(0.0, 1.0, 0.0);
                        tile = vec2(v.x > 0.0 ? 0.0 : 1.0, 0.0);
                    } else if (a.y >= a.z) {
                        float s = v.y > 0.0 ? 1.0 : -1.0;
                        ahead = vec3(0.0, s, 0.0);
                        right = vec3(1.0, 0.0, 0.0);
                        up = vec3(0.0, 0.0, -s);
                        tile = vec2(v.y > 0.0 ? 2.0 : 0.0, v.y > 0.0 ? 0.0 : 1.0);
                    } else {
                        float s = v.z > 0.0 ? 1.0 : -1.0;
                        ahead = vec3(0.0, 0.0, s);
                        right = vec3(s, 0.0, 0.0);
                        up = vec3(0.0, 1.0, 0.0);
                        tile = vec2(v.z > 0.0 ? 1.0 : 2.0, 1.0);
                    }
                }
                float m = dot(v, ahead);
                vec2 p = vec2(dot(v, right), dot(v, up)) / m;
                float fades = 1.0;
                if (box.w < 0.0) {
                    vec2 e = abs(p) / spread;
                    fades = 1.0 - smoothstep(0.88, 1.0, max(e.x, e.y));
                    if (m <= 0.0 || fades <= 0.0) return 0.0;
                }
                // (each tile sees a little more than its share, for the softened edge to read)
                float k = 0.5 / (spread * (1.0 + 6.0 / texels)) * box.z;
                vec2 lo = box.xy + tile * box.z, uv = lo + p * k + 0.5 * box.z;
                const float NEAREST = 0.04;
                float far = reach * NEAREST / (reach - NEAREST);
                float d = reach / (reach - NEAREST) - far / m;
                vec2 slope = vec2(dot(n, right), dot(n, up)) * (far / (max(-dot(n, v), 0.04 * m) * k));
                float edge = uShadowMap.x * 0.6;
                return fades * shade(uv, d, slope, lo + edge, lo + box.z - edge, uShadowMap.w);
            }

            // the moon's, softened as wide as uMoonColour.w (texels), its few looks turned another way at every pixel
            float moonPart(vec3 p, vec2 pixel, mat4 map, vec4 box, float wide) {
                vec4 q = map * vec4(p, 1.0);
                q.xyz /= q.w;
                if (any(lessThan(q.xy, box.xy)) || any(greaterThan(q.xy, box.zw)) || q.z >= 1.0) return 1.0;
            #if SHADE == 1
                return shade(q.xy, q.z, vec2(0.0), box.xy, box.zw, 1.0);
            #else
                if (wide < 2.5) return shade(q.xy, q.z, vec2(0.0), box.xy, box.zw, wide);
                const int LOOKS = SHADE * 5;
                float turn = speckle(pixel) * 2.0 * PI, s = 0.0;
                for (int i = 0; i < LOOKS + uNoUnroll; i++) {
                    float a = float(i) * 2.39996 + turn, r = sqrt((float(i) + 0.5) / float(LOOKS)) * wide * uShadowMap.x;
                    s += textureLod(uShadows, vec3(clamp(q.xy + vec2(cos(a), sin(a)) * r, box.xy, box.zw), q.z), 0.0);
                }
                return s / float(LOOKS);
            #endif
            }
            float moonShade(vec3 p, vec2 pixel) {
                float s = moonPart(p, pixel, uMoonMap, uMoonBox, uMoonColour.w);
                if (uMovesBox.z > 0.0 && s > 0.0) s = min(s, moonPart(p, pixel, uMovesMap, uMovesBox, min(uMoonColour.w, 4.0)));
                return s;
            }

            // how much of a lamp's light goes a way: L from the place to the lamp, w which way it shines and how (Lamp)
            float aimed(vec4 w, vec3 L) {
                if (w.w < -2.5) return 1.0;
                float c = -dot(L, w.xyz);
                return w.w < -1.5 ? max(c, 0.0) : smoothstep(w.w, mix(w.w, 1.0, 0.5), c);
            }

            // how a lamp fades with distance, down to nothing at its reach
            float fade(float d2, float reach) {
                float q = d2 / (reach * reach);
                return sq(clamp(1.0 - q * q, 0.0, 1.0)) / max(d2, 0.01);
            }
            """;

    /** The soft light in the room: what the walls give each other, worked out as the room loads ({@link Bounce}). */
    static final String SOFT = """
            uniform sampler3D uProbes;      // three grids on top of each other, red, green and blue: how bright, and which way

            // what lights a surface at p facing n, all round it (times its colour: the light it gives back)
            vec3 softLight(vec3 p, vec3 n) {
                if (uProbeGrid.w == 0.0) return mix(uSkyLow.rgb * 0.5, uSkyHigh.rgb, n.y * 0.5 + 0.5);
                vec3 q = (p - uProbeFrom.xyz) * uProbeStep.xyz;                 // in grid steps
                q = clamp(q, vec3(0.0), uProbeGrid.xyz - 1.0) + 0.5;
                vec3 s = q / vec3(uProbeGrid.xy, uProbeGrid.z * 3.0);
                float third = 1.0 / 3.0;
                vec4 way = vec4(1.0, n);
                vec3 c = vec3(dot(textureLod(uProbes, s, 0.0), way), dot(textureLod(uProbes, s + vec3(0.0, 0.0, third), 0.0), way),
                              dot(textureLod(uProbes, s + vec3(0.0, 0.0, 2.0 * third), 0.0), way));
                return max(c, vec3(0.0)) * uProbeStep.w;
            }
            // and on the whole, from every side
            vec3 softAll(vec3 p) {
                if (uProbeGrid.w == 0.0) return uSkyHigh.rgb * 0.5 + uSkyLow.rgb * 0.25;
                vec3 q = clamp((p - uProbeFrom.xyz) * uProbeStep.xyz, vec3(0.0), uProbeGrid.xyz - 1.0) + 0.5;
                vec3 s = q / vec3(uProbeGrid.xy, uProbeGrid.z * 3.0);
                float third = 1.0 / 3.0;
                return max(vec3(textureLod(uProbes, s, 0.0).x, textureLod(uProbes, s + vec3(0.0, 0.0, third), 0.0).x,
                                textureLod(uProbes, s + vec3(0.0, 0.0, 2.0 * third), 0.0).x), vec3(0.0)) * uProbeStep.w;
            }
            """;

    /** The fog between the eye and what it sees, out of the grid {@link Fog} fills. */
    static final String FOG = """
            uniform sampler3D uFog;

            // rgb: what the fog adds; a: how much gets through
            vec4 fogTo(vec2 screen, float z) {
                float s = pow(clamp(z / uFogGrid.w, 0.0, 1.0), 1.0 / FOG_POWER) * uFogGrid.z;
                vec4 f = textureLod(uFog, vec3(screen, (s - 0.5) / uFogGrid.z), 0.0);
                return s < 1.0 ? mix(vec4(0.0, 0.0, 0.0, 1.0), f, s) : f;
            }
            """;

    /** How a surface throws light back: GGX, as the arcade's own shader has it. */
    static final String SHINE = """
            float ggx(float NoH, float a) {
                float d = (NoH * a - NoH) * NoH + 1.0;
                return a / (PI * d * d);
            }
            // light coming along L onto a surface facing N, seen along V; body: its own colour over pi, f0: what it mirrors
            // head on; a2: how wide its shine is, squared; bumps: how much wider the bumps too fine to be seen make it (they
            // do not hide each other, so a floor looked along keeps its sheen); wide: how wide the lamp looks from here;
            // over: how high it stands over the surface itself, bumps or no
            vec3 lit(vec3 L, vec3 N, vec3 V, float NoV, vec3 body, vec3 f0, float a2, float bumps, float wide, float over) {
                float NoL = max(dot(N, L), 0.0);
                vec3 H = L + V;
                H *= inversesqrt(max(dot(H, H), 1e-8));
                float NoH = clamp(dot(N, H), 0.0, 1.0), VoH = clamp(dot(V, H), 0.0, 1.0);
                float f = 1.0 - VoH;
                vec3 F = f0 + (1.0 - f0) * (f * f * f * f * f);
                float k = sqrt(a2) * 0.5, all = a2 + bumps;
                float even = NoL * 0.25 / ((NoV * (1.0 - k) + k) * (NoL * (1.0 - k) + k));
                float uneven = 0.3 / max(VoH, 0.1) * smoothstep(0.0, 0.06, over);
                float s = ggx(NoH, min(sq(sqrt(all) + wide * 0.5), 1.0)) * mix(even, uneven, bumps / all);
                return (1.0 - F) * body * NoL + s * F;
            }
            // what of the light all round is mirrored toward the eye (Karis' fit, for want of a table)
            vec3 mirrored(vec3 f0, float rough, float NoV) {
                vec4 r = rough * vec4(-1.0, -0.0275, -0.572, 0.022) + vec4(1.0, 0.0425, 1.04, -0.04);
                float a = min(r.x * r.x, exp2(-9.28 * NoV)) * r.x + r.y;
                vec2 ab = vec2(-1.04, 1.04) * a + r.zw;
                return f0 * ab.x + ab.y;
            }
            """;

    /** What a wet floor mirrors: the picture of a frame ago, found by following a ray through this frame's depth. */
    static final String MIRRORS = """
            // p: a place z metres off, R: the way its mirror looks; the colour found there, and how much to trust it
            vec4 mirror(vec3 p, vec3 R, float rough, float z) {
                float ahead = -dot(vec3(uView[0].z, uView[1].z, uView[2].z), R);
                float far = 24.0;
                if (ahead < -1e-4) far = min(far, (z - uClip.x * 2.0) / -ahead * 0.96);
                vec4 a = uViewProj * vec4(p, 1.0), b = uViewProj * vec4(p + R * far, 1.0);
                // on the screen, with one over the depth: what changes evenly along a line there
                vec3 s = vec3(a.xy / a.w * 0.5 + 0.5, 1.0 / a.w), e = vec3(b.xy / b.w * 0.5 + 0.5, 1.0 / b.w) - s;
                vec2 edge = (step(vec2(0.0), e.xy) - s.xy) / (abs(e.xy) + 1e-6) * sign(e.xy + 1e-9);
                float most = clamp(min(edge.x, edge.y), 0.0, 1.0);
                float start = fract(speckle(gl_FragCoord.xy) + uFogMore.y * 0.61803399), was = 0.0;
                for (int i = 0; i < MIRROR_STEPS + uNoUnroll; i++) {
                    float t = (float(i) + start) / float(MIRROR_STEPS);
                    t = most * t * t + 0.002;
                    vec3 q = s + e * t;
                    float zr = 1.0 / q.z, zs = metres(textureLod(uDepth, q.xy, 0.0).r);
                    if (zr > zs * 1.002 + 0.01) {
                        // behind something: between here and the step before; or passing behind it at a distance
                        float lo = was, hi = t;
                        for (int k = 0; k < 5; k++) {
                            float m = (lo + hi) * 0.5;
                            q = s + e * m;
                            if (1.0 / q.z > metres(textureLod(uDepth, q.xy, 0.0).r)) hi = m;
                            else lo = m;
                        }
                        q = s + e * hi;
                        zs = metres(textureLod(uDepth, q.xy, 0.0).r);
                        if (1.0 / q.z - zs < 0.25 + 0.03 * zs) {
                            vec4 at = uInvViewProj * vec4(q.xy * 2.0 - 1.0, textureLod(uDepth, q.xy, 0.0).r * 2.0 - 1.0, 1.0);
                            at /= at.w;
                            vec4 l = uLastViewProj * at;
                            vec2 u = l.xy / l.w * 0.5 + 0.5;
                            vec2 in_ = smoothstep(vec2(0.0), vec2(0.08), u) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - u);
                            // the rougher the floor and the farther what it mirrors, the more it is smeared
                            float wide = length(at.xyz - p) * rough * rough * 1.1 / zs * uScreen.y * 0.6;
                            vec3 c = textureLod(uLast, u, clamp(log2(max(wide, 1.0)), 0.0, 6.0)).rgb;
                            return vec4(min(c, vec3(30.0)), in_.x * in_.y);
                        }
                    }
                    was = t;
                }
                return vec4(0.0);
            }
            """;

    /** Smooth uneven noise out of the 3D texture: clouds of dirt and damp, as Blender's noise makes them. */
    static final String NOISE_FN = """
            uniform sampler3D uNoise;
            float cloudy(vec3 p) {
                return texture(uNoise, p * (1.7 / 16.0)).r * 0.808 + texture(uNoise, p.zxy * (13.6 / 16.0)).r * 0.192;
            }
            float finely(vec3 p) {
                return texture(uNoise, p * (14.0 / 16.0)).g;
            }
            """;

    /**
     * What a room's surfaces are made of, in the words of the kit that built it ({@link Surface}): a texture laid from
     * the three axes or by the model's own coordinates, each part of it shifted and shaded a little differently; pale
     * worn edges, dark corners, damp near the ground, moss and dust on what faces up, wet patches.
     */
    static final String SURFACE = """
            uniform sampler2D uColour, uBumps, uRough;
            uniform vec4 uLay;          // turns a metre, vary, bump, rough
            uniform vec4 uAge;          // wet, moss, dust, grime
            uniform vec4 uMore;         // wear, low, where one axis' picture gives way to the next, metal (below 0: the texture's)
            uniform vec4 uStrip;        // fray, crease, by its own coordinates, no texture at all (2: glass)
            uniform vec3 uTint;
            uniform vec4 uGlow;         // light of its own; w: threads of it, so fine
            uniform vec4 uGlowMore;     // how dark between the threads

            struct Made { vec3 colour; float rough; float bumps; float metal; vec3 way; vec3 glow; };

            // threads along a strip of cloth: so many across it and along it
            float threads(vec2 uv, float seed, float across, float along) {
                return texture(uNoise, vec3((uv.x + seed * 17.31) * across, (uv.y + seed * 9.17) * along, seed * 23.73) / 16.0).r;
            }
            // whether the rim of a strip is torn away here
            bool torn(vec2 uv, vec4 marks) {
                float e = marks.z + (threads(uv, marks.x, 260.0, 420.0) - 0.5) * 0.75 * uStrip.x + (threads(uv, marks.x, 20.0, 45.0) - 0.5) * 0.9 * uStrip.x;
                return e >= 1.0 - 0.18 * uStrip.x;
            }

            // p, n: where and which way in the piece's own space; at: where in the world; way: its normal there
            Made surface(vec3 p, vec3 n, vec3 at, vec3 way, vec2 uv, vec4 marks, float corner) {
                Made m;
                m.glow = uGlow.rgb;
                float seed = marks.x;
                if (uStrip.w > 0.5) {
                    m.colour = uTint;
                    m.rough = uLay.w;
                    m.bumps = 0.0;
                    m.metal = uMore.w;
                    m.way = way;
                    if (uGlow.w > 0.0) {
                        float t = texture(uNoise, p * uGlow.w / 16.0 + vec3(0.0, uEye.w * 0.02, uEye.w * 0.013)).r;
                        m.glow = mix(uGlow.rgb, vec3(dot(uGlow.rgb, vec3(0.6))), smoothstep(0.56, 0.78, t) * 0.75)
                                * mix(uGlowMore.x, 1.0, smoothstep(0.36, 0.66, t));
                    }
                    return m;
                }
                vec4 c, r = vec4(0.0);
                vec3 slope = vec3(0.0);         // how the bumps climb, along the world's axes
                float fold = 1.0;
                c = vec4(0.0);
                if (uStrip.z > 0.5) {
                    vec2 q = (uv + seed * vec2(17.31, 9.17)) * uLay.x;
                    q.y = -q.y;
                    c = texture(uColour, q);
                    r = texture(uRough, q);
                    vec2 b = texture(uBumps, q).rg * 2.0 - 1.0;
                    b = -b / sqrt(max(1.0 - dot(b, b), 0.05));
                    vec3 px = dFdx(at), py = dFdy(at);
                    vec2 ux = dFdx(uv), uy = dFdy(uv);
                    vec3 a = cross(py, way), d = cross(way, px);
                    float det = dot(px, a);
                    float inv = abs(det) > 1e-12 ? 1.0 / det : 0.0;
                    if (uStrip.y > 0.0) {
                        fold = threads(uv, seed, 150.0, 16.0);
                        b += vec2(threads(uv + vec2(0.001, 0.0), seed, 150.0, 16.0) - fold, threads(uv + vec2(0.0, 0.006), seed, 150.0, 16.0) - fold)
                                * vec2(1000.0, 167.0) * (0.004 * uStrip.y);
                    }
                    slope = ((a * ux.x + d * uy.x) * b.x + (a * ux.y + d * uy.y) * b.y) * inv;
                } else {
                    vec3 q = (p + seed * vec3(17.31, 23.73, -9.17)) * uLay.x;
                    vec3 qx = dFdx(p) * uLay.x, qy = dFdy(p) * uLay.x;
                    vec3 w = abs(n);
                    w = max(w / max(w.x, max(w.y, w.z)) - uMore.z, 0.0);
                    w /= w.x + w.y + w.z;
                    vec3 s = vec3(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0, n.z < 0.0 ? -1.0 : 1.0);
                    if (w.x > 0.0) {
                        vec2 u = vec2(-q.z * s.x, -q.y), ux = vec2(-qx.z * s.x, -qx.y), uy = vec2(-qy.z * s.x, -qy.y);
                        c += w.x * textureGrad(uColour, u, ux, uy);
                        r += w.x * textureGrad(uRough, u, ux, uy);
                        vec2 b = textureGrad(uBumps, u, ux, uy).rg * 2.0 - 1.0;
                        b = -b / sqrt(max(1.0 - dot(b, b), 0.05));
                        slope += w.x * vec3(0.0, b.y, -s.x * b.x);
                    }
                    if (w.y > 0.0) {
                        vec2 u = vec2(q.z * s.y, -q.x), ux = vec2(qx.z * s.y, -qx.x), uy = vec2(qy.z * s.y, -qy.x);
                        c += w.y * textureGrad(uColour, u, ux, uy);
                        r += w.y * textureGrad(uRough, u, ux, uy);
                        vec2 b = textureGrad(uBumps, u, ux, uy).rg * 2.0 - 1.0;
                        b = -b / sqrt(max(1.0 - dot(b, b), 0.05));
                        slope += w.y * vec3(b.y, 0.0, s.y * b.x);
                    }
                    if (w.z > 0.0) {
                        vec2 u = vec2(q.x * s.z, -q.y), ux = vec2(qx.x * s.z, -qx.y), uy = vec2(qy.x * s.z, -qy.y);
                        c += w.z * textureGrad(uColour, u, ux, uy);
                        r += w.z * textureGrad(uRough, u, ux, uy);
                        vec2 b = textureGrad(uBumps, u, ux, uy).rg * 2.0 - 1.0;
                        b = -b / sqrt(max(1.0 - dot(b, b), 0.05));
                        slope += w.z * vec3(s.z * b.x, b.y, 0.0);
                    }
                }
                float rough = r.a;
                m.metal = uMore.w < 0.0 ? r.r : uMore.w;
                float cloud = 0.5, fine = 0.5;
                if (uAge.x + uAge.y + uAge.z + uMore.y > 0.0) cloud = cloudy(at);
                if (uMore.x + uAge.y > 0.0) fine = finely(at);
                // each part a little lighter or darker than the next
                vec3 col = c.rgb * uTint * (1.0 + (seed * 2.0 - 1.0) * uLay.y * vec3(1.0, 1.0, 0.8));
                col *= 1.0 - (1.0 - smoothstep(0.30, 0.52, fold)) * uStrip.y * vec3(0.49, 0.525, 0.56);
                float worn = marks.y * mix(0.2, 1.0, smoothstep(0.35, 0.65, fine)) * uMore.x;
                col *= 1.0 + worn * vec3(1.3, 1.2, 1.05);
                col *= 1.0 - (1.0 - smoothstep(0.25, 0.85, corner)) * uAge.w * vec3(0.76, 0.78, 0.81);
                if (uMore.y > 0.0) {
                    float damp = (1.0 - smoothstep(-0.35, 0.45, at.y - 0.9 * cloud)) * uMore.y;
                    col *= 1.0 - damp * vec3(0.62, 0.64, 0.70);
                    rough *= 1.0 - 0.45 * damp;
                }
                if (uAge.y > 0.0) {
                    float on = smoothstep(0.1, 0.75, way.y) * smoothstep(0.80 - 0.35 * uAge.y, 0.98 - 0.35 * uAge.y, cloud + fine * 0.35);
                    col = mix(col, mix(vec3(0.035, 0.05, 0.016), vec3(0.11, 0.14, 0.045), fine), on);
                    rough = mix(rough, 0.95, on);
                }
                if (uAge.z > 0.0) {
                    float on = smoothstep(0.35, 0.95, way.y) * smoothstep(0.62 - 0.4 * uAge.z, 0.9 - 0.4 * uAge.z, cloud);
                    col = mix(col, vec3(0.20, 0.175, 0.14), on * 0.75);
                    rough = mix(rough, 0.95, on);
                }
                float wet = uAge.x < 1.0 ? smoothstep(0.75 - 0.6 * uAge.x, 0.95 - 0.6 * uAge.x, cloud) * step(1e-4, uAge.x) : 1.0;
                col *= 1.0 - 0.45 * wet;
                rough *= 1.0 - 0.70 * wet;
                m.colour = col;
                m.rough = clamp(rough * uLay.w, 0.03, 1.0);
                m.bumps = min(sq(r.b * r.b) * uLay.z * uLay.z, 1.0);
                m.way = normalize(way - uLay.z * (slope - way * dot(way, slope)));
                return m;
            }
            """;
}
