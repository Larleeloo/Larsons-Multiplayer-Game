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
            DEPTH = 9, CONTACT = 10, LAST = 11, CLOUDS = 12, PICTURE = 13, MORPHS = 14, BONES = 15;
    /** The second texture of what is made of two, in programs that have neither a picture nor bones. */
    static final int COLOUR_2 = 13, BUMPS_2 = 14, ROUGH_2 = 15;
    private static final String[] SAMPLERS = {"uColour", "uBumps", "uRough", "uNoise", "uShadows", "uLamps", "uCells",
            "uProbes", "uFog", "uDepth", "uContact", "uLast", "uClouds", "uPicture", "uMorphs", "uBones", "uColour2", "uBumps2", "uRough2",
            // (Copies: programs for what stands in many places have neither a picture nor morphs)
            "uWhich", "uCopies"};
    /** Where the frame's numbers are bound. */
    static final int FRAME_BLOCK = 1;

    /** A program of these two shaders ({@code #version} and all that is shared put in front), its samplers in their places. */
    static Shader link(String name, String defines, String vertex, String fragment) {
        Shader s = new Shader(name, "#version 330 core\n" + defines + vertex, "#version 330 core\n" + defines + fragment);
        s.use();
        for (int i = 0; i < SAMPLERS.length; i++) s.set(SAMPLERS[i], i < 16 ? i : COLOUR_2 + (i - 16) % 3);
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
                vec4 uMoonCone;     // the way it shines; w: cosine of its edge, or how large a texel of its shadow is (metres)
                vec4 uSky;          // out of doors: the way to the moon that is seen, and how large it looks (0: under a roof)
                vec4 uSkyColour;    // what is seen where there is nothing; w: how strong the sky is
                vec4 uAhead;        // the way the camera looks; w: how wide the fog's swirls are
                vec4 uWeather;      // how hard it rains, the wind along x and z, how far the clouds have drifted
                mat4 uMoonMap;      // from the world to the moon's place in the shadow map
                vec4 uMoonBox;      // the part of the shadow map that is the moon's
                mat4 uMovesMap;     // the same for what moves in its light
                vec4 uMovesBox;     // (all 0: nothing does)
                mat4 uNearMap;      // the same for the room round the player, finer, where the room is large
                vec4 uNearBox;      // (all 0: one map does for all of it)
                mat4 uFarMovesMap;  // and for what moves farther off, more roughly
                vec4 uFarMovesBox;
                vec4 uMoonMore;     // the finer map: how wide its edge is, and how large its texels are (metres); the rougher one's texels
                vec4 uShadowMap;    // one over its width; how far off a surface may be, a metre away; w: how wide a shadow's edge, texels
                mat4 uSteady;       // uViewProj without this frame's push aside (Settle), for what is drawn over the picture come to rest
                vec4 uGrain;        // that push, pixels; z: what makes this frame's noise another one than the last's
            };
            const float PI = 3.14159265;
            float sq(float x) { return x * x; }
            vec3 sq(vec3 x) { return x * x; }
            float metres(float depth) {
                return uClip.x * uClip.y / (uClip.y - depth * (uClip.y - uClip.x));
            }
            // whether that is light at all: a sum gone wrong somewhere - something divided by nothing - is no number, and whatever it is mixed
            // with is none after that. So none of it may be kept from one frame for the next, or it spreads until everything is black.
            // (told by its bits, which are those of 1e5 or more: compilers take it that everything is a number, and turn a comparison round)
            bool real(vec4 c) { return all(lessThan(floatBitsToUint(c) & 0x7FFFFFFFu, uvec4(0x47C35000u))); }
            // three whole numbers made one that says nothing of them
            uint mixed(uvec3 v) {
                v = v * 1664525u + 1013904223u;
                v.x += v.y * v.z;
                v.y += v.z * v.x;
                v.z += v.x * v.y;
                v ^= v >> 16u;
                v.x += v.y * v.z;
                return v.x ^ v.y ^ v.z;
            }
            // a number between 0 and 1 for a pixel, evenly spread among its neighbours
            float speckle(vec2 p) {
                return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
            }
            // another one every frame, for what comes to rest over several of them
            float grain(vec2 p) { return speckle(p + uGrain.z); }
            """;

    /** The lamps: which of them reach a place, and how much of one's light gets there past what stands in the way. */
    static final String LIGHT = """
            uniform samplerBuffer uLamps;       // five texels a lamp: place, reach | colour, size | way, cone | its shadow (none: how much the air takes on) | that of what moves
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
                float near = aim.w < -3.5 ? 0.16 : 0.04, far = reach * near / (reach - near);
                float d = reach / (reach - near) - far / m;
                vec2 slope = vec2(dot(n, right), dot(n, up)) * (far / (max(-dot(n, v), 0.04 * m) * k));
                float edge = uShadowMap.x * 0.6;
                return fades * shade(uv, d, slope, lo + edge, lo + box.z - edge, uShadowMap.w);
            }

            // the moon's, softened as wide as uMoonColour.w (texels), its few looks turned another way at every pixel; n: which
            // way the place faces
            float moonPart(vec3 p, vec3 n, vec2 pixel, mat4 map, vec4 box, float wide) {
                vec4 q = map * vec4(p, 1.0);
                q.xyz /= q.w;
                if (any(lessThan(q.xy, box.xy)) || any(greaterThan(q.xy, box.zw)) || q.z >= 1.0) return 1.0;
                vec2 slope = vec2(0.0);
                if (uMoonWay.w < 1.5) {
                    // (seen from far off, everything lies along the same three ways)
                    vec3 a = vec3(map[0].x, map[1].x, map[2].x), b = vec3(map[0].y, map[1].y, map[2].y), c = vec3(map[0].z, map[1].z, map[2].z);
                    float deep = dot(c, c);
                    slope = -vec2(dot(n, a) / dot(a, a), dot(n, b) / dot(b, b)) * deep / min(dot(n, c), -0.12 * sqrt(deep));
                }
            #if SHADE == 1
                return shade(q.xy, q.z, slope, box.xy, box.zw, 1.0);
            #else
                if (wide < 2.5) return shade(q.xy, q.z, slope, box.xy, box.zw, wide);
                const int LOOKS = SHADE * 5;
                float turn = speckle(pixel) * 2.0 * PI, s = 0.0;
                for (int i = 0; i < LOOKS + uNoUnroll; i++) {
                    float a = float(i) * 2.39996 + turn, r = sqrt((float(i) + 0.5) / float(LOOKS)) * wide * uShadowMap.x;
                    vec2 o = vec2(cos(a), sin(a)) * r;
                    s += textureLod(uShadows, vec3(clamp(q.xy + o, box.xy, box.zw), q.z + dot(slope, o)), 0.0);
                }
                return s / float(LOOKS);
            #endif
            }
            // whether p, moved off its surface by so much, lies well inside one of its maps
            bool mapped(vec3 p, mat4 map, vec4 box) {
                if (box.z <= 0.0) return false;
                vec2 q = (map * vec4(p, 1.0)).xy, e = 8.0 * uShadowMap.xx;
                return all(greaterThan(q, box.xy + e)) && all(lessThan(q, box.zw - e));
            }
            // lift: how far off the surface p is asked for, besides a texel of the map it is looked up in
            float moonShade(vec3 p, vec3 n, float lift, vec2 pixel) {
                float s;
                if (uMoonWay.w > 1.5) {
                    p += n * (lift + 0.02);
                    s = moonPart(p, n, pixel, uMoonMap, uMoonBox, uMoonColour.w);
                    if (uMovesBox.z > 0.0 && s > 0.0) s = min(s, moonPart(p, n, pixel, uMovesMap, uMovesBox, min(uMoonColour.w, 2.4)));
                    return s;
                }
                vec3 q = p + n * (lift + uMoonMore.y);
                if (mapped(q, uNearMap, uNearBox)) s = moonPart(q, n, pixel, uNearMap, uNearBox, uMoonMore.x);
                else s = moonPart(p + n * (lift + uMoonCone.w), n, pixel, uMoonMap, uMoonBox, uMoonColour.w);
                if (s <= 0.0) return s;
                q = p + n * (lift + 0.03);
                if (mapped(q, uMovesMap, uMovesBox)) s = min(s, moonPart(q, n, pixel, uMovesMap, uMovesBox, min(uMoonColour.w, 2.4)));
                else if (uFarMovesBox.z > 0.0) s = min(s, moonPart(p + n * (lift + uMoonMore.z), n, pixel, uFarMovesMap, uFarMovesBox, 1.5));
                return s;
            }

            // how bright the shaft of a lamp far above is at p, seen in the haze: brightest in its middle, and as bright at the
            // floor as up at the hole; wide: how far it goes to each side, a metre from the lamp
            float shaft(vec3 p, float wide) {
                vec3 L = p - uMoonWay.xyz;
                float along = dot(L, uMoonCone.xyz);
                return clamp((1.0 - length(L - uMoonCone.xyz * along) / (wide * along)) * 2.2, 0.0, 1.0);
            }

            // how much of a lamp's light goes a way: L from the place to the lamp, w which way it shines and how (Lamp)
            float aimed(vec4 w, vec3 L) {
                if (w.w < -3.5) return 1.0 - smoothstep(0.55, 0.9, abs(L.y));       // a lantern's foot and roof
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

    /** Shadows finer than any map of them: what stands within a hand's breadth in the light, found in the picture's own depth. */
    static final String CLOSE = """
            // p: a place that faces n; L: the way to the light; how much of it gets past what is seen beside it within reach
            float close(vec3 p, vec3 n, vec3 L, float z, float reach) {
                vec4 a = uViewProj * vec4(p, 1.0), b = uViewProj * vec4(p + L * reach, 1.0);
                if (b.w < 0.1) return 1.0;
                float start = grain(gl_FragCoord.xy + 5.7), high = 0.0012 + 0.0007 * z + uOff;
                for (int i = 0; i < CLOSE_STEPS + uNoUnroll; i++) {
                    float t = (float(i) + start) / float(CLOSE_STEPS);
                    vec4 q = mix(a, b, t * t * 0.95 + 0.05);
                    vec2 s = q.xy / q.w * 0.5 + 0.5;
                    if (any(lessThan(s, vec2(0.0))) || any(greaterThan(s, vec2(1.0)))) break;
                    s = (floor(s * uScreen.xy) + 0.5) * uScreen.zw;
                    float d = textureLod(uDepth, s, 0.0).r, there = metres(d), behind = q.w - there;
                    if (behind < 0.0 || behind > 0.015 + 0.006 * z) continue;
                    // (what lies in the surface itself is not in its way, nor is ground that rolls a little)
                    vec4 at = uInvViewProj * vec4(vec3(s, d) * 2.0 - 1.0, 1.0);
                    vec3 o = at.xyz / at.w - p;
                    if (dot(o, n) > high + 0.12 * length(o)) return smoothstep(0.6, 1.0, t);
                }
                return 1.0;
            }
            """;

    /** The soft light in the room: what the walls give each other, worked out as the room loads ({@link Bounce}). */
    static final String SOFT = """
            uniform sampler3D uProbes;      // three grids on top of each other, red, green and blue: how bright, and which way

            // what lights a surface at p facing n, all round it (times its colour: the light it gives back)
            vec3 softLight(vec3 p, vec3 n) {
                if (uProbeGrid.w == 0.0) return uSkyColour.rgb * (n.y * 0.25 + 0.75);
                vec3 q = (p - uProbeFrom.xyz) * uProbeStep.xyz;                 // in grid steps
                q = clamp(q, vec3(0.0), uProbeGrid.xyz - 1.0) + 0.5;
                vec3 s = q / vec3(uProbeGrid.xy, uProbeGrid.z * 3.0);
                float third = 1.0 / 3.0;
                vec4 r = textureLod(uProbes, s, 0.0), g = textureLod(uProbes, s + vec3(0.0, 0.0, third), 0.0), b = textureLod(uProbes, s + vec3(0.0, 0.0, 2.0 * third), 0.0);
                vec4 way = vec4(1.0, n);
                // (what faces away from a strong light would get less than nothing: a wall is never as dark as that where there is any light at all)
                return max(vec3(dot(r, way), dot(g, way), dot(b, way)), max(vec3(r.x, g.x, b.x), vec3(0.0)) * 0.24) * uProbeStep.w;
            }
            // and on the whole, from every side
            vec3 softAll(vec3 p) {
                if (uProbeGrid.w == 0.0) return uSkyColour.rgb * 0.75;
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
                if (s < 1.0) return mix(vec4(0.0, 0.0, 0.0, 1.0), f, s);
                if (z > uFogGrid.w) {
                    // farther off than its cells go it is even, lit by nothing, and can be worked out
                    vec4 q = uInvViewProj * vec4(screen * 2.0 - 1.0, 1.0, 1.0);
                    vec3 ray = (q.xyz / q.w - uEye.xyz) / uClip.y;
                    float y0 = max(uEye.y + ray.y * uFogGrid.w, 0.0), y1 = max(uEye.y + ray.y * z, 0.0), rise = y1 - y0, far = z - uFogGrid.w;
                    vec2 thins = vec2(1.0 / uFogMore.x, 1.6 / uFogThick.z), most = uFogThick.xy * exp(-y0 * thins);
                    vec2 all = abs(rise) < 0.05 ? most * far : most * (1.0 - exp(-rise * thins)) / thins * (far / rise);
                    float through = exp(-(all.x + all.y) * length(ray));
                    f = vec4(f.rgb + f.a * (1.0 - through) * uFogColour.rgb, f.a * through);
                }
                return f;
            }
            """;

    /** How a surface throws light back: GGX, as the arcade's own shader has it. */
    static final String SHINE = """
            float ggx(float NoH, float a) {
                float d = (NoH * a - NoH) * NoH + 1.0;
                return a / (PI * d * d);
            }
            // a place as the lamps see it: N the way it faces, bumps and all, S the way it does for what shines; V toward the
            // eye; body its own colour over pi, f0 what it mirrors head on; a2 how wide its shine is, squared; bumps how much
            // wider the bumps too fine to be seen make it
            struct Face {
                vec3 N, S, V, way, body, f0, side;
                float NoV, a2, bumps, level, hides, wide, lean;
            };
            // A bump that would mirror the ground itself (way: how the surface faces, bumps or no) sends the eye on along it
            // instead, as the next bump would (Blender does the same): so a wet road looked along shines with every lamp at its
            // end. S is the one that is seen; hides, wide, lean: how many of the unseen ones do it, and how they are spread
            Face face(vec3 N, vec3 way, vec3 V, vec3 body, vec3 f0, float rough, float bumps) {
                Face f;
                f.N = f.S = N;
                f.V = V;
                f.way = way;
                f.body = body;
                f.f0 = f0;
                f.a2 = max(sq(rough * rough), 1e-6);
                f.bumps = bumps;
                f.level = max(dot(way, N), 0.05);
                vec3 R = reflect(-V, N);
                float high = max(dot(way, V), 0.01), low = dot(R, way), least = min(0.9 * high, 0.01);
                if (low < least) {
                    vec3 r = R - way * low;
                    f.S = normalize(V + r * sqrt((1.0 - least * least) / max(dot(r, r), 1e-6)) + way * least);
                }
                f.NoV = clamp(dot(f.S, V), 0.02, 1.0);
                float x = low * 0.5 * inversesqrt(bumps + 1e-5), e = 0.5 * exp(-abs(x) * (1.128 + 0.65 * abs(x)));
                float half_ = high / (1.0 + sqrt(max(1.0 - high * high, 0.0))), s = sqrt(bumps * 0.5);
                f.hides = x > 0.0 ? e : 1.0 - e;
                f.wide = sq(half_ * s / (half_ + s)) + f.a2 * 0.5;
                f.side = cross(way, V);
                f.side *= inversesqrt(max(dot(f.side, f.side), 1e-8));
                f.lean = dot(f.S, f.side) / max(dot(f.S, way), 0.05);
                return f;
            }
            // light coming along L; wide: how wide the lamp looks from here; over: how high it stands over the surface itself
            vec3 lit(Face f, vec3 L, float wide, float over) {
                float NoL = max(dot(f.N, L), 0.0), SoL = max(dot(f.S, L), 0.0);
                vec3 H = L + f.V;
                H *= inversesqrt(max(dot(H, H), 1e-8));
                float NoH = clamp(dot(f.S, H), 0.0, 1.0), VoH = clamp(dot(f.V, H), 0.0, 1.0), away = 1.0 - VoH;
                vec3 F = f.f0 + (1.0 - f.f0) * (away * away * away * away * away);
                float k = sqrt(f.a2) * 0.5, all = f.a2 + f.bumps;
                float even = SoL * 0.25 / ((f.NoV * (1.0 - k) + k) * (SoL * (1.0 - k) + k));
                // (of the bumps those shine that stand halfway between lamp and eye, and both see them alike)
                float uneven = 0.25 * VoH / sq(VoH * (1.0 - k) + k) * smoothstep(0.0, 0.06, over);
                float s = ggx(NoH, min(sq(sqrt(all) + wide * 0.5), 1.0)) * mix(even, uneven, f.bumps / all);
                if (f.hides > 0.01) {
                    float a2 = min(sq(sqrt(f.a2) + wide * 0.5), 1.0), t = over * 0.5, y = dot(H, f.side) / max(dot(H, f.way), 0.2) - f.lean, q = a2 + t * t;
                    s = mix(s, 1.1 * a2 * inversesqrt(q * f.wide) / (q * PI * (1.0 + y * y / f.wide)) * uneven, f.hides);
                }
                // a bump that faces the lamp more than its surface does stands in the shadow of the next (Estevez, as Blender has it)
                float g = min(over / max(NoL * f.level, 1e-4), 1.0);
                return (1.0 - F) * f.body * (NoL * g * (1.0 + g - g * g)) + s * F;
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
            // what was at this place on the screen a moment ago, mirrored in p; and how much to trust it
            vec4 lately(vec2 q, vec3 p, float rough, float far) {
                float zb = textureLod(uDepth, q, 0.0).r;
                vec4 at = uInvViewProj * vec4(vec3(q, zb) * 2.0 - 1.0, 1.0);
                at /= at.w;
                vec4 l = uLastViewProj * at;
                vec2 u = l.xy / l.w * 0.5 + 0.5;
                vec2 in_ = smoothstep(vec2(0.0), vec2(0.08), u) * smoothstep(vec2(0.0), vec2(0.08), 1.0 - u);
                // the rougher the floor and the farther what it mirrors, the more it is smeared
                float off = length(at.xyz - p), wide = off * rough * rough * 1.1 / metres(zb) * uScreen.y * 0.6;
                vec3 c = textureLod(uLast, u, clamp(log2(max(wide, 1.0)), 0.0, 6.0)).rgb;
                return vec4(min(c, vec3(30.0)), in_.x * in_.y * (1.0 - smoothstep(0.7 * far, 0.98 * far, off)));
            }
            // p: a place z metres off, R: the way its mirror looks; the colour found there, and how much to trust it
            vec4 mirror(vec3 p, vec3 R, float rough, float z) {
                const float FAR = 32.0;
                float ahead = -dot(vec3(uView[0].z, uView[1].z, uView[2].z), R);
                float far = FAR;
                if (ahead < -1e-4) far = min(far, (z - uClip.x * 2.0) / -ahead * 0.96);
                vec4 a = uViewProj * vec4(p, 1.0), b = uViewProj * vec4(p + R * far, 1.0);
                // on the screen, with one over the depth: what changes evenly along a line there
                vec3 s = vec3(a.xy / a.w * 0.5 + 0.5, 1.0 / a.w), e = vec3(b.xy / b.w * 0.5 + 0.5, 1.0 / b.w) - s;
                vec2 edge = (step(vec2(0.0), e.xy) - s.xy) / (abs(e.xy) + 1e-6) * sign(e.xy + 1e-9);
                float most = clamp(min(edge.x, edge.y), 0.0, 1.0);
                float start = grain(gl_FragCoord.xy), was = 0.0, beside = -1.0;
                bool hidden = false;
                for (int i = 0; i < MIRROR_STEPS + uNoUnroll; i++) {
                    // (the last of them at the end of it, wherever the first one was, or what is there comes and goes from pixel to pixel)
                    float t = min((float(i) + start) / float(MIRROR_STEPS - 1), 1.0);
                    t = most * t * t + 0.002;
                    vec3 q = s + e * t;
                    float zr = 1.0 / q.z, zs = metres(textureLod(uDepth, q.xy, 0.0).r);
                    bool behind = zr > zs * 1.002 + 0.01;
                    if (behind) {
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
                        if (1.0 / q.z - zs < 0.25 + 0.03 * zs) return lately(q.xy, p, rough, FAR);
                        if (!hidden) beside = lo;
                    }
                    hidden = behind;
                    was = t;
                }
                // (it was lost behind something that stands nearer: what is hidden there looks much like what one sees right beside that)
                return beside < 0.0 ? vec4(0.0) : lately(s.xy + e.xy * beside, p, rough, FAR * 1.5);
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
            // five octaves of it, each 0.6 as strong as the last
            float slowly(vec3 p) {
                return 0.5 + (texture(uNoise, p / 16.0).g - 0.5) * 0.947 + (texture(uNoise, p.zxy * 0.5).g - 0.5) * 0.205;
            }
            """;

    /** Those who crumble away: {@code crumb(p)}: how far a place of the body is from the edge of what is gone, less than 0: nothing is left there. */
    static final String CRUMBS = """
            uniform vec4 uGone;         // how much of them has crumbled, 0 to 1, and the light at its edge
            float crumb(vec3 p) {
                float n = texture(uNoise, p * 0.50).r * 0.62 + texture(uNoise, p.zxy * 1.9).r * 0.38;
                n = clamp((n - 0.30) / 0.40, 0.0, 1.0);
            #ifdef SPIRIT
                // (these from their hem upward)
                n = mix(n, clamp(p.y / 1.95, 0.0, 1.0), 0.62);
            #endif
                return n + 0.03 - uGone.x * 1.06;
            }
            """;

    /** What has hold of somebody, or of a thing ({@link Figure#taken}): frost, fire, lightning; and light along their edges. */
    static final String TAKEN = """
            #if !defined(MARK) && !defined(GROUND) && !defined(GRASS)
            #define TAKEN
            uniform vec4 uTaken;        // how cold, how burnt, how much lightning runs over it, each 0 to 1; w: its own number
            uniform vec4 uAura;         // the colour of the light along its edges, and how strong that is
            // p: where in its own rest space; V: toward the eye. How much of it is ice
            float taken(inout Made m, vec3 p, vec3 V) {
                float edge = 1.0 - clamp(abs(dot(m.way, V)), 0.0, 1.0), ice = 0.0;
                m.glow += uAura.rgb * (uAura.w * edge * edge * (0.25 + edge));
                if (uTaken.x + uTaken.y + uTaken.z <= 0.0) return 0.0;
                vec3 q = p + uTaken.w * vec3(17.3, 5.1, 9.7);
                float n = texture(uNoise, q * 0.42).r * 0.6 + texture(uNoise, q.zxy * 1.5).r * 0.4 - 0.5, fine = texture(uNoise, q * 5.7).r;
                if (uTaken.y > 0.0) {
                    // charred, and burning on in the cracks
                    float char_ = smoothstep(0.0, 0.30, uTaken.y * 1.3 - 0.55 + 2.0 * n), where = texture(uNoise, q * 0.31 + vec3(0.0, -uEye.w * 0.020, 0.4)).r;
                    float crack = 1.0 - smoothstep(0.0, 0.010 + 0.035 * clamp(where * 4.0 - 1.9, 0.0, 1.0), abs(texture(uNoise, q * 0.95).r - 0.5));
                    float beat = 0.62 + 0.38 * sin(uEye.w * 7.0 + 30.0 * n);
                    m.colour *= mix(1.0, 0.13, char_);
                    m.rough = mix(m.rough, 0.95, char_);
                    m.glow += vec3(1.0, 0.20, 0.022) * (char_ * uTaken.y * beat * smoothstep(0.44, 0.60, where) * (4.0 * crack + 0.55 * smoothstep(0.52, 0.72, where)));
                }
                if (uTaken.x > 0.0) {
                    // it is blue with cold all over
                    m.colour = mix(m.colour, m.colour * vec3(0.50, 0.80, 1.10) + vec3(0.0, 0.006, 0.018), min(1.3 * uTaken.x, 1.0));
                    m.glow += vec3(0.10, 0.34, 0.72) * (uTaken.x * 0.40 * edge * edge * edge);
                    // frost, first on what faces up
                    ice = smoothstep(0.0, 0.26, uTaken.x * 1.40 - 0.70 + 1.9 * n + 0.34 * m.way.y);
                    // (deep and blue, with white in it where it has cracked and where rime lies on it)
                    float white = max(1.0 - smoothstep(0.0, 0.022, abs(texture(uNoise, q.yzx * 0.72).r - 0.5)), smoothstep(0.10, 0.85, m.way.y * 0.9 + 1.6 * (fine - 0.5) + 1.2 * n));
                    m.colour = mix(m.colour, mix(vec3(0.050, 0.150, 0.250), vec3(0.62, 0.74, 0.86), 0.12 + 0.88 * white * (0.45 + 0.55 * fine)), 0.93 * ice);
                    m.rough = mix(m.rough, mix(0.13, 0.62, white), ice);
                    m.metal *= 1.0 - ice;
                    m.glow += vec3(0.10, 0.34, 0.72) * (ice * (0.020 + 0.62 * edge * edge * edge));
                }
                if (uTaken.z > 0.0) {
                    // it jumps from place to place
                    float jump = floor(uEye.w * 22.0 + uTaken.w * 7.0);
                    vec3 o = fract(jump * vec3(0.7310, 0.4170, 0.2930));
                    float line = 1.0 - smoothstep(0.003, 0.013, abs(texture(uNoise, q * 0.50 + o).r + 0.12 * (fine - 0.5) - 0.5));
                    line *= smoothstep(0.47, 0.60, texture(uNoise, q * 0.23 + o.zxy).r);
                    m.glow += vec3(1.0, 0.61, 0.15) * (line * uTaken.z * (3.0 + 11.0 * fract(jump * 0.377)));
                }
                return ice;
            }
            #endif
            """;

    /** Of those one sees through ({@link Figure.Spirit}): how much of their shroud there is, at a place in their own rest space. */
    static final String SHROUD = """
            uniform vec4 uSpirit;       // the colour it shines in, and how strongly
            uniform vec4 uHeart;        // where its light burns, and how far that reaches
            uniform vec4 uAs;           // x: 0 every layer of its shroud, faintly, 1 the nearest one, 2 what is in it; y: how strongly its light burns
            float wisps(vec3 p) {
                p = vec3(p.x * 4.0, p.y * 1.5 - uEye.w * 0.42, p.z * 4.0) / 16.0;
                return smoothstep(0.30, 0.68, texture(uNoise, p + (texture(uNoise, p.yzx * 1.3).r - 0.5) * 0.10).r);
            }
            // (toward its hem it is nothing but mist)
            float hem(vec3 p, float wisps) {
                return smoothstep(-0.05, 0.78, p.y + (wisps - 0.5) * 0.40);
            }
            """;

    /**
     * What a room's surfaces are made of, in the words of the kit that built it ({@link Surface}): a texture laid from
     * the three axes or by the model's own coordinates, each part of it shifted and shaded a little differently; pale
     * worn edges, dark corners, damp near the ground, moss and dust on what faces up, wet patches. With {@code GROUND}
     * defined it is the ground out of doors instead: mud where people walk, dead turf beside it.
     */
    static final String SURFACE = """
            uniform sampler2D uColour, uBumps, uRough;
            uniform vec4 uLay;          // turns a metre, vary, bump, rough
            uniform vec4 uAge;          // wet, moss, dust, grime
            uniform vec4 uMore;         // wear, low, where one axis' picture gives way to the next, metal (below 0: the texture's)
            uniform vec4 uStrip;        // fray, crease, by its own coordinates, no texture at all (2: glass)
            uniform vec3 uTint;
            uniform vec4 uGlow;         // light of its own; w: threads of it, so fine
            uniform vec4 uGlowMore;     // how dark between the threads, ripples on it, how bright its texture shines, how strong its lines

            struct Made { vec3 colour; float rough; float bumps; float metal; vec3 way; vec3 glow; };

            // lines a metre apart in q, so wide: how much of a pixel they fill, however far off they are and however slanted (Golus)
            float lines(vec2 q, vec2 dx, vec2 dy, float wide) {
                vec2 w = max(sqrt(dx * dx + dy * dy), vec2(1e-6)), as = clamp(vec2(wide), w, vec2(0.5)), soft = w * 1.5;
                vec2 g = smoothstep(as + soft, as - soft, 1.0 - abs(fract(q) * 2.0 - 1.0)) * clamp(wide / as, 0.0, 1.0);
                g = mix(g, vec2(wide), clamp(w * 2.0 - 1.0, 0.0, 1.0));
                return mix(g.x, 1.0, g.y);
            }
            // a plain wall or floor ruled into metres, every fifth line a strong one: so one sees how far, how high and how steep
            float ruled(vec3 at, vec3 way) {
                vec3 a = abs(way), dx = dFdx(at), dy = dFdy(at);
                bool level = a.y > 0.6, side = a.x > a.z;
                vec2 q = level ? at.xz : side ? at.zy : at.xy, x = level ? dx.xz : side ? dx.zy : dx.xy, y = level ? dy.xz : side ? dy.zy : dy.xy;
                return max(0.55 * lines(q, x, y, 0.022), lines(q * 0.2, x * 0.2, y * 0.2, 0.0105));
            }

            // threads along a strip of cloth: so many across it and along it
            float threads(vec2 uv, float seed, float across, float along) {
                return texture(uNoise, vec3((uv.x + seed * 17.31) * across, (uv.y + seed * 9.17) * along, seed * 23.73) / 16.0).r;
            }
            // whether the rim of a strip is torn away here
            bool torn(vec2 uv, vec4 marks) {
                float e = marks.z + (threads(uv, marks.x, 260.0, 420.0) - 0.5) * 0.75 * uStrip.x + (threads(uv, marks.x, 20.0, 45.0) - 0.5) * 0.9 * uStrip.x;
                return e >= 1.0 - 0.18 * uStrip.x;
            }

            // the rings of raindrops where p lies on standing water: how it slopes there
            vec2 rings(vec2 p) {
                vec2 sum = vec2(0.0);
                for (int i = 0; i < 3 + uNoUnroll; i++) {
                    // a drop at a time in each cell of a grid
                    float size = 0.36 - 0.08 * float(i);
                    vec2 q = p / size + float(i) * 5.37, c = floor(q);
                    uint h = mixed(uvec3(uint(int(c.x) + 8192), uint(int(c.y) + 8192), uint(i)));
                    if (float(h >> 24u) > uWeather.x * 255.0) continue;
                    float clock = uEye.w * (1.2 + 0.25 * float(i)) + float(h & 255u) * 0.031, phase = fract(clock);
                    uint g = mixed(uvec3(h, uint(int(clock)), 5u));
                    vec2 o = (q - c - 0.3 - 0.4 * vec2(float(g & 255u), float(g >> 8u & 255u)) / 255.0) * size;
                    float d = length(o) + 1e-4, k = (d - phase * size * 0.29) / (0.005 + 0.006 * phase);
                    sum += o / d * (k * exp(-k * k) * 0.55 * sq(1.0 - phase));
                }
                return sum;
            }
            // water that stands: never quite still
            vec3 rippled(vec3 at, vec3 way) {
                vec3 q = at * (9.0 / 16.0) + vec3(uEye.w * 0.011, uEye.w * 0.007, uEye.w * -0.009);
                float n = texture(uNoise, q).r;
                vec2 s = vec2(texture(uNoise, q + vec3(0.03, 0.0, 0.0)).r - n, texture(uNoise, q + vec3(0.0, 0.0, 0.03)).r - n) * 0.035;
                if (uWeather.x > 0.0) s += rings(at.xz);
                return normalize(way - vec3(s.x, 0.0, s.y));
            }

            #ifdef GROUND
            uniform sampler2D uColour2, uBumps2, uRough2;
            uniform vec4 uOver;         // the mud's: turns a metre, bump; how much wetter it all is than as a rule

            Made surface(vec3 p, vec3 n, vec3 at, vec3 way, vec2 uv, vec4 marks, float corner) {
                Made m;
                m.glow = vec3(0.0);
                m.metal = 0.0;
                vec2 q = at.xz * uLay.x, o = at.xz * uOver.x;
                vec4 turf = texture(uColour, q), turfs = texture(uRough, q), mud = texture(uColour2, o), muds = texture(uRough2, o);
                vec2 b = texture(uBumps, q).rg * 2.0 - 1.0, d = texture(uBumps2, o).rg * 2.0 - 1.0;
                b *= -uLay.z / sqrt(max(1.0 - dot(b, b), 0.05));
                d *= -uOver.y / sqrt(max(1.0 - dot(d, d), 0.05));
                // mud wins where people walk, sooner where it stands higher than the turf
                float t = clamp((marks.z - 0.55 * (turfs.g - muds.g) - 0.32) / 0.30, 0.0, 1.0), k = t * t * (3.0 - 2.0 * t);
                vec2 slope = mix(b, d, k) - (muds.g - turfs.g) * (6.0 * t * (1.0 - t) / 0.30) * 0.55 * (b - d);
                float cloud = slowly(at * 0.8), wet = smoothstep(0.30 - 0.35 * uOver.z, 0.62 - 0.35 * uOver.z, cloud) * k;
                // the grain of the earth, as long as it can be seen
                vec3 g = at * (38.0 / 16.0);
                float fine = 1.0 - smoothstep(0.3, 1.2, length(fwidth(at)) * 38.0), gone = 1.0 - fine;
                if (fine > 0.0) {
                    float a = texture(uNoise, g).r;
                    slope += vec2(texture(uNoise, g + vec3(0.016, 0.0, 0.0)).r - a, a - texture(uNoise, g + vec3(0.0, 0.0, 0.016)).r) * (1.25 * fine);
                }
                m.colour = mix(turf.rgb * mix(vec3(0.60, 0.66, 0.42), vec3(0.95, 0.88, 0.62), smoothstep(0.35, 0.65, cloud)),
                               mud.rgb * vec3(0.72, 0.70, 0.68) * (1.0 - 0.5 * wet), k);
                m.rough = clamp(mix(turfs.a * (1.0 - 0.45 * max(uOver.z, 0.0)), muds.a * (1.0 - 0.64 * wet), k), 0.03, 1.0);
                m.bumps = min(mix(sq(turfs.b * turfs.b) * uLay.z * uLay.z, sq(muds.b * muds.b) * uOver.y * uOver.y, k) + 0.02 * gone, 1.0);
                vec3 s = vec3(slope.x, 0.0, -slope.y);
                m.way = normalize(way - (s - way * dot(way, s)));
                return m;
            }
            #elif defined(GRASS)
            // (its blades bring their colour along: p, which runs on past the edge of a thin one)
            Made surface(vec3 p, vec3 n, vec3 at, vec3 way, vec2 uv, vec4 marks, float corner) {
                return Made(clamp(p, 0.002, 0.3), 0.6, 0.3, 0.0, way, vec3(0.0));
            }
            #elif defined(PERSON)
            uniform sampler2D uPicture;     // what shines of itself
            uniform vec4 uBase;             // the material's own colour
            uniform vec4 uDye;              // cloth: what the colour picked for it adds where there is most dye; w: 1 it is dyed, 0 tinted all over
            uniform vec4 uSkin;             // how rough, how much metal, how deep the bumps; w: less colour than this and there is nothing
            float covers;

            Made surface(vec3 p, vec3 n, vec3 at, vec3 way, vec2 uv, vec4 marks, float corner) {
                Made m;
                vec4 c = texture(uColour, uv) * uBase * marks;
                vec3 cloth = texture(uRough, uv).rgb;   // dye, how rough, how much metal
                covers = c.a;
                m.colour = uDye.w > 0.5 ? max(c.rgb + cloth.r * uDye.rgb, 0.0) : c.rgb * uTint;
                m.rough = clamp(uSkin.x * cloth.g, 0.05, 1.0);
                m.metal = uSkin.y * cloth.b;
                m.bumps = 0.0;
                m.way = way;
                if (uSkin.z > 0.0) {
                    // its right and its up are found from how the texture lies on what is seen (glTF's maps have up the way v falls)
                    vec3 dx = dFdx(at), dy = dFdy(at), px = cross(dy, way), py = cross(way, dx);
                    vec2 ux = dFdx(uv), uy = dFdy(uv);
                    vec3 right = px * ux.x + py * uy.x, down = px * ux.y + py * uy.y;
                    float size = max(dot(right, right), dot(down, down));
                    if (size > 1e-20) {
                        vec2 b = (texture(uBumps, uv).rg * 2.0 - 1.0) * uSkin.z;
                        m.way = normalize((right * b.x - down * b.y) * inversesqrt(size) + way * sqrt(max(1.0 - dot(b, b), 0.05)));
                    }
                }
                m.glow = uGlow.rgb * uTint;
                if (uGlow.w > 0.5) m.glow *= texture(uPicture, uv).rgb;
                return m;
            }
            #elif defined(MARK)
            const float SIZES[4] = float[4](MARK_SIZES);
            vec3 own;           // the colour of what was hit
            float covers;       // how much of it the mark hides here

            // how deep it goes at uv (each -1 to 1 across it), metres; edge: how far in from its broken rim (below 0: outside);
            // kind: 0 stone, 1 wood, 2 metal, 3 earth
            float deep(vec2 uv, float seed, int kind, out float edge) {
                float far = length(uv), n = texture(uNoise, vec3(uv * 0.11 + seed * 7.3, seed * 3.1)).r - 0.5, f = texture(uNoise, vec3(uv * 0.42 - seed * 5.7, seed)).r - 0.5;
                if (kind == 0) {
                    edge = 0.40 + n * 1.0 + f * 0.35 - far;
                    float in_ = clamp(edge / 0.34, 0.0, 1.0);
                    return -0.010 * in_ * (0.7 + 1.1 * f) - 0.012 * (1.0 - smoothstep(0.07, 0.16, far));
                }
                if (kind == 1) {
                    // the grain tears along its length
                    float grain = texture(uNoise, vec3(uv.x * 1.3 + seed * 9.1, uv.y * 0.10, seed * 2.3)).r - 0.5;
                    edge = 0.34 + n * 0.5 + grain * 0.9 - length(uv * vec2(1.7, 0.75));
                    return -0.005 * clamp(edge / 0.2, 0.0, 1.0) * (0.6 + 2.0 * grain) - 0.014 * (1.0 - smoothstep(0.13, 0.20, far + f * 0.12));
                }
                if (kind == 2) {
                    edge = 0.62 + n * 0.4 + f * 0.5 - far;
                    return -0.0055 * (1.0 - smoothstep(0.0, 0.42, far)) + 0.0010 * exp(-sq((far - 0.44) * 9.0));
                }
                edge = 0.55 + n * 1.1 + f * 0.5 - far;
                return -0.022 * (1.0 - smoothstep(0.0, 0.36 + n * 0.3, far)) + 0.009 * exp(-sq((far - 0.45 - n * 0.4) * 5.0)) * (1.0 + 2.0 * f);
            }

            Made surface(vec3 p, vec3 n, vec3 at, vec3 way, vec2 uv, vec4 marks, float corner) {
                Made m;
                int kind = int(marks.y * 3.0 + 0.5);
                float seed = marks.x, edge, side, far = length(uv), here = deep(uv, seed, kind, edge), size = SIZES[kind];
                const float STEP = 0.035;
                vec2 b = vec2(deep(uv + vec2(STEP, 0.0), seed, kind, side), deep(uv + vec2(0.0, STEP), seed, kind, side)) - here;
                // (from across the mark to across the world)
                vec3 px = dFdx(at), py = dFdy(at), a = cross(py, way), d = cross(way, px);
                vec2 ux = dFdx(uv), uy = dFdy(uv);
                float det = dot(px, a);
                vec3 slope = ((a * ux.x + d * uy.x) * b.x + (a * ux.y + d * uy.y) * b.y) * (abs(det) > 1e-12 ? 1.0 / (det * STEP) : 0.0);
                float grain = texture(uNoise, vec3(uv * 1.9 + seed * 3.7, seed * 5.0)).r, in_ = smoothstep(-0.03, 0.12, edge + (grain - 0.5) * 0.12);
                float out_ = clamp(1.0 - (far - 0.25) / 0.72, 0.0, 1.0);
                m.glow = vec3(0.0);
                m.metal = 0.0;
                m.rough = 0.92;
                m.bumps = 0.03;
                if (kind == 0) {
                    // fresh stone, paler than what the years have made of it, round the hole; soot and dust beyond
                    m.colour = mix(own * 0.30, min(own * (0.95 + 0.75 * grain) + 0.022, vec3(0.6)), in_) * mix(0.06, 1.0, smoothstep(0.06, 0.24, far));
                    covers = max(in_ * 0.94, 0.62 * out_ * out_ * smoothstep(0.3, 0.6, grain + 0.1));
                } else if (kind == 1) {
                    m.colour = mix(own * 0.4, own * (1.3 + 1.5 * grain) + vec3(0.05, 0.035, 0.018), in_) * mix(0.05, 1.0, smoothstep(0.14, 0.24, far));
                    covers = max(in_, 0.30 * sq(out_));
                } else if (kind == 2) {
                    // lead and bare metal
                    m.colour = mix(vec3(0.42, 0.41, 0.40), vec3(0.62, 0.60, 0.57), grain) * mix(0.45, 1.0, smoothstep(0.05, 0.3, far));
                    m.metal = 1.0;
                    m.rough = 0.34 + 0.25 * grain;
                    covers = in_ * smoothstep(0.35, 0.62, grain + 0.75 - far * 0.65);
                } else {
                    m.colour = own * mix(0.30, 0.85, smoothstep(0.15, 0.55, far)) * (0.75 + 0.5 * grain);
                    covers = smoothstep(0.0, 0.25, edge);
                }
                m.way = normalize(way - (slope - way * dot(way, slope)));
                return m;
            }
            #else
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
                    if (uGlowMore.y > 0.0) m.way = rippled(at, way);
                    if (uGlowMore.w > 0.0) {
                        float cloud = cloudy(at * 0.35), fine = finely(at);
                        m.colour *= (0.86 + 0.28 * cloud) * (0.95 + 0.10 * fine) * (1.0 - uGlowMore.w * ruled(at, way));
                        m.rough = clamp(m.rough + 0.12 * (fine - 0.5), 0.05, 1.0);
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
                    float damp = (1.0 - smoothstep(-0.35, 0.45, p.y - 0.9 * cloud)) * uMore.y;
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
                if (uGlowMore.z > 0.0) {
                    // a window with a light behind it
                    m.glow = c.rgb * uGlowMore.z;
                    col *= 0.05;
                }
                m.colour = col;
                m.rough = clamp(rough * uLay.w, 0.03, 1.0);
                m.bumps = min(sq(r.b * r.b) * uLay.z * uLay.z, 1.0);
                m.way = normalize(way - uLay.z * (slope - way * dot(way, slope)));
                return m;
            }
            #endif
            """;

    /**
     * A corner of somebody with bones ({@link People}), as {@link com.larsons.game.g3d.Model} lays it out, put where their pose has it:
     * where in the room, and which way it faces there. The bones come three texels each, already from the model to the room.
     */
    static final String POSED = """
            layout(location = 0) in vec3 aPlace;
            layout(location = 1) in vec3 aWay;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aColour;
            layout(location = 4) in uvec4 aBones;
            layout(location = 5) in vec4 aShare;
            uniform samplerBuffer uBones, uMorphs;
            uniform ivec3 uWho;         // where their bones begin; how many shapes are blended in, and how many corners the part has
            uniform int uShape[8];
            uniform float uShapeBy[8];
            // where a corner is, and which way it faces, as the bones from number first on have it
            void posed(samplerBuffer bones, int first, out vec4 at, out vec3 way) {
                vec4 p = vec4(aPlace, 1.0), a = vec4(0.0), b = vec4(0.0), c = vec4(0.0);
                vec3 n = aWay;
                for (int i = 0; i < uWho.y + uNoUnroll; i++) {
                    int k = (uShape[i] * uWho.z + gl_VertexID) * 2;
                    p.xyz += uShapeBy[i] * texelFetch(uMorphs, k).xyz;
                    n += uShapeBy[i] * texelFetch(uMorphs, k + 1).xyz;
                }
                for (int i = 0; i < 4; i++) {
                    int k = first + int(aBones[i]) * 3;
                    a += aShare[i] * texelFetch(bones, k);
                    b += aShare[i] * texelFetch(bones, k + 1);
                    c += aShare[i] * texelFetch(bones, k + 2);
                }
                at = vec4(dot(a, p), dot(b, p), dot(c, p), 1.0);
                // (where a bone draws out what it holds, faces turn otherwise than corners go)
                way = vec3(dot(cross(b.xyz, c.xyz), n), dot(cross(c.xyz, a.xyz), n), dot(cross(a.xyz, b.xyz), n));
            }
            void posed(out vec4 at, out vec3 way) { posed(uBones, uWho.x, at, way); }
            """;

    /** Grass in the wind: where a corner is just now ({@code marks.z}: how far up its blade it is). */
    static final String SWAYS = """
            uniform float uSways;
            vec4 swayed(vec4 at, vec4 marks) {
                if (uSways == 0.0) return at;
                float t = uEye.w, gust = 0.55 + 0.30 * sin(t * 1.3 + at.x * 0.31 + at.z * 0.23) + 0.15 * sin(t * 3.7 + at.x * 1.3 - at.z * 0.9 + marks.x * 6.28);
                vec2 push = uWeather.yz * (gust * marks.z * marks.z * uSways);
                return vec4(at.x + push.x, at.y - dot(push, push) * 1.5, at.z + push.y, at.w);
            }
            """;
}
