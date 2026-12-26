package com.larsons.game.g3d;

import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws the 3D world: models lit by the room's lights, in high dynamic range,
 * then bloom (the glow round neon and screens), tone mapping and the colour
 * settings, onto the window.
 *
 * <p><b>A frame.</b> {@link #begin} with a camera; {@link #draw} each model
 * (a character with its bones' matrices); {@link #shadow} a soft blob under
 * each player; {@link #end}. Draws are collected and then made in order: the
 * opaque ones, then the see-through ones far to near.
 *
 * <p><b>Light.</b> Each surface is lit by the room's lights (up to {@link
 * #MAX_LIGHTS}: points and spots, falling off with distance as real light
 * does, and to nothing at their range), a soft light from above and below
 * standing in for light bouncing about the room, and its own glow. Materials
 * are glTF's metallic-roughness ones. Everything is drawn {@code renderScale}
 * of the window's size with multisampling, into a floating-point picture, so
 * a lamp or a screen can be far brighter than white until the tone mapping.
 *
 * <p><b>A doorway into another room.</b> A frame may show a second room
 * through a doorway ({@link #portal}): that room is drawn in the same camera's
 * picture, moved to stand behind the doorway, but only where the doorway's
 * opening is seen (a stencil, where its quad is in front of what is already
 * drawn), and only what is behind the doorway's plane (a clip plane) - with
 * its own lamps and the light round it. What is drawn goes to the room the
 * pen is in ({@link #pen}): its view, moved by an offset, cut by a plane of its
 * own (a player halfway through a doorway is half in each room).
 */
public final class Renderer implements AutoCloseable {

    public static final int MAX_BONES = 160, MAX_LIGHTS = 32;
    /** The most morph targets one part blends in at once. */
    public static final int MAX_MORPHS = 8;
    /** Blender's watts to the shader's units: a point light's power spread over a sphere. */
    public static final float WATTS = (float) (1 / (4 * Math.PI));

    /** A light in the world. */
    public static final class Light {
        public float x, y, z;
        /** Colour times intensity, in the shader's units. */
        public float r, g, b;
        /** Metres it reaches (0: no limit). */
        public float range;
        public boolean spot;
        public float dx, dy = -1, dz, cosInner = 0.9f, cosOuter = 0.7f;

        public Light set(float x, float y, float z, float r, float g, float b, float range) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.r = r;
            this.g = g;
            this.b = b;
            this.range = range;
            return this;
        }
    }

    /** How the picture is made (Settings, Visual). */
    public static final class Options {
        public float renderScale = 1;
        public int msaa = 4;
        public boolean bloom = true;
        public float bloomStrength = 0.07f;
        public float exposure = 1;
        public float brightness = 0, contrast = 1, saturation = 1, gamma = 2.2f;
        public int maxLights = MAX_LIGHTS;
        /** Colour vision help: 0 none, 1 protanopia, 2 deuteranopia, 3 tritanopia. */
        public int colorFilter;
        public float[] sky = {0.05f, 0.05f, 0.08f}, ground = {0.03f, 0.025f, 0.03f};
        public float[] fog = {0.02f, 0.015f, 0.03f};
        public float fogDensity = 0.012f;
        public float[] clear = {0.01f, 0.01f, 0.015f};
        /** Sunlight outdoors: the way toward the sun (a unit vector) and its colour times its strength; none when null. */
        public float[] sun, sunColor;
    }

    private record Draw(Model model, Model.Part part, Model.Material mat, float[] matrix, int bones, float[] tint,
                        float fade, float dist, float[] clip, int[] morphs, float[] morphWeights, int form, int formAt,
                        float shutL, float shutR, boolean core) {
        /** Of hair: only where it is thick, as something solid. */
        Draw thick() {
            return new Draw(model, part, mat, matrix, bones, tint, fade, dist, clip, morphs, morphWeights, form, formAt, shutL, shutR, true);
        }

        boolean hair() {
            return mat != null && mat.kind == Model.Material.HAIR;
        }
    }

    /** What one room of the frame draws: the room itself (0) and, through a doorway, another (1). */
    private static final class View {
        final List<Draw> draws = new ArrayList<>();
        /** x, y, z, radius, strength and the clip plane (a, b, c, d) of each blob. */
        final List<float[]> blobs = new ArrayList<>();
        final List<Light> lights = new ArrayList<>();
        /** The light round it (view 1; view 0 uses the options). */
        final Options env = new Options();
        /** What of it is kept: a x + b y + c z + d >= 0 (null: all). */
        float[] plane;
        /** The doorway's four corners, x y z each, round its edge (view 1). */
        final float[] quad = new float[12];

        void clear() {
            draws.clear();
            blobs.clear();
            lights.clear();
            plane = null;
        }
    }

    /** No plane: everything kept. */
    private static final float[] KEEP_ALL = {0, 0, 0, 1};

    private final Shader scene, blob, down, up, composite, portal;
    private final int emptyVao;
    private final int[] boneUbos = new int[48];
    private final FloatBuffer boneData = MemoryUtil.memAllocFloat(MAX_BONES * 16);
    private int bonesUsed;
    private final int dummyUbo;

    // the pictures drawn into
    private int width, height, samples = -1;
    private int msFbo, msColor, msDepth;
    private int fbo, color, depth;
    // (the depth buffers carry a stencil: where a doorway's opening is seen)
    private final int[] bloomTex = new int[6], bloomFbo = new int[6];
    private final int[][] bloomSize = new int[6][2];
    private int bloomLevels;

    private final View[] views = {new View(), new View()};
    private boolean through;
    /** Where what is drawn goes: its view, moved by (penX, penY, penZ), cut by penClip (null: not cut). */
    private int pen;
    private float penX, penY, penZ;
    private float[] penClip;
    /** Lights moved by the pen's offset, kept from frame to frame. */
    private final List<Light> moved = new ArrayList<>();
    private int movedUsed;
    private Camera camera;
    private Options options = new Options();
    private int drawCalls, triangles;

    private final float[] lightPos = new float[MAX_LIGHTS * 4], lightColor = new float[MAX_LIGHTS * 4],
            lightDir = new float[MAX_LIGHTS * 4], lightInner = new float[MAX_LIGHTS];
    private static final float[] WHITE3 = {1, 1, 1};

    public Renderer() {
        scene = new Shader("scene3d", SCENE_VS, SCENE_FS);
        blob = new Shader("blob", BLOB_VS, BLOB_FS);
        down = new Shader("bloom-down", QUAD_VS, DOWN_FS);
        up = new Shader("bloom-up", QUAD_VS, UP_FS);
        composite = new Shader("composite", QUAD_VS, COMPOSITE_FS);
        portal = new Shader("doorway", PORTAL_VS, PORTAL_FS);
        emptyVao = glGenVertexArrays();
        int block = glGetUniformBlockIndex(scene.id(), "Bones");
        if (block >= 0) glUniformBlockBinding(scene.id(), block, 0);
        for (int i = 0; i < boneUbos.length; i++) {
            boneUbos[i] = glGenBuffers();
            glBindBuffer(GL_UNIFORM_BUFFER, boneUbos[i]);
            glBufferData(GL_UNIFORM_BUFFER, MAX_BONES * 64L, GL_DYNAMIC_DRAW);
        }
        dummyUbo = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, dummyUbo);
        glBufferData(GL_UNIFORM_BUFFER, MAX_BONES * 64L, GL_STATIC_DRAW);
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
        scene.use();
        scene.set("uBaseTex", 0);
        scene.set("uEmissiveTex", 1);
        scene.set("uMorphTex", 2);
        scene.set("uNormalTex", 3);
        scene.set("uRoughTex", 4);
        scene.set("uFormTex", 5);
        composite.use();
        composite.set("uScene", 0);
        composite.set("uBloom", 1);
        down.use();
        down.set("uSrc", 0);
        up.use();
        up.set("uSrc", 0);
        glUseProgram(0);
    }

    public Options options() {
        return options;
    }

    public void setOptions(Options o) {
        options = o;
    }

    /** Start a frame seen by {@code cam} on a window {@code fbW} x {@code fbH} pixels. */
    public void begin(Camera cam, int fbW, int fbH) {
        camera = cam;
        for (View v : views) v.clear();
        through = false;
        pen();
        movedUsed = 0;
        bonesUsed = 0;
        drawCalls = triangles = 0;
        int w = Math.max(16, Math.round(fbW * options.renderScale));
        int h = Math.max(16, Math.round(fbH * options.renderScale));
        int maxSamples = glGetInteger(GL_MAX_SAMPLES);
        int s = Math.min(options.msaa, maxSamples);
        if (w != width || h != height || s != samples) targets(w, h, s);
        cam.update(w / (double) h);
    }

    /**
     * This frame shows another room through a doorway: where its opening is seen ({@code quad}, its four
     * corners round its edge, x y z each), the other room is drawn - what the pen puts in view 1 - with
     * only what lies where {@code plane} (a, b, c, d: a x + b y + c z + d >= 0) keeps, in the light of
     * {@code env} (its sky, ground, fog and clear colours, and sun).
     */
    public void portal(float[] quad, float[] plane, Options env) {
        View v = views[1];
        System.arraycopy(quad, 0, v.quad, 0, 12);
        v.plane = plane.clone();
        v.env.sky = env.sky;
        v.env.ground = env.ground;
        v.env.fog = env.fog;
        v.env.fogDensity = env.fogDensity;
        v.env.clear = env.clear;
        v.env.sun = env.sun;
        v.env.sunColor = env.sunColor;
        through = true;
    }

    /** Whether this frame shows another room through a doorway. */
    public boolean throughDoorway() {
        return through;
    }

    /**
     * What is drawn from now on ({@link #draw}, {@link #shadow}, {@link #light}) goes to view {@code view}
     * (0: the room the camera is in; 1: the one through the doorway), moved by (ox, oy, oz), and of it
     * only what {@code clip} keeps (a, b, c, d in where it is drawn: a x + b y + c z + d >= 0; null: all).
     */
    public void pen(int view, double ox, double oy, double oz, float[] clip) {
        pen = Math.max(0, Math.min(1, view));
        penX = (float) ox;
        penY = (float) oy;
        penZ = (float) oz;
        penClip = clip;
    }

    /** The pen back to the room the camera is in, not moved, not cut. */
    public void pen() {
        pen(0, 0, 0, 0, null);
    }

    /** The lights of this frame (the nearest {@link Options#maxLights} are used), into the pen's view. */
    public void light(Light l) {
        if (penX == 0 && penY == 0 && penZ == 0) {
            views[pen].lights.add(l);
            return;
        }
        if (movedUsed == moved.size()) moved.add(new Light());
        Light m = moved.get(movedUsed++);
        m.set(l.x + penX, l.y + penY, l.z + penZ, l.r, l.g, l.b, l.range);
        m.spot = l.spot;
        m.dx = l.dx;
        m.dy = l.dy;
        m.dz = l.dz;
        m.cosInner = l.cosInner;
        m.cosOuter = l.cosOuter;
        views[pen].lights.add(m);
    }

    /**
     * Draw {@code model} placed by {@code matrix}; {@code skin} (a pose's
     * matrices, 16 floats a bone) for a character, else null. {@code show}
     * picks which parts (null: all); {@code tints} gives a colour for a
     * material's tint name (null: none).
     */
    public void draw(Model model, float[] matrix, float[] skin, java.util.function.Predicate<Model.Part> show,
                     java.util.function.Function<String, float[]> tints, float fade) {
        draw(model, matrix, skin, show, tints, fade, null);
    }

    /**
     * As {@link #draw(Model, float[], float[], java.util.function.Predicate, java.util.function.Function,
     * float)}, its parts' morph targets blended in: {@code morphs} gives how far each is on, by its name (0:
     * not at all; at most {@link #MAX_MORPHS} of a part's at once; null: none).
     */
    public void draw(Model model, float[] matrix, float[] skin, java.util.function.Predicate<Model.Part> show,
                     java.util.function.Function<String, float[]> tints, float fade,
                     java.util.function.ToDoubleFunction<String> morphs) {
        draw(model, matrix, skin, show, tints, fade, morphs, null);
    }

    /** The morph targets that shut an eye, the left one and the right one: a {@link Form} has a say in how far they go. */
    public static final String SHUT_L = "blink.L", SHUT_R = "blink.R";

    /** As above, in the shape {@code form} gives it (null: its own). */
    public void draw(Model model, float[] matrix, float[] skin, java.util.function.Predicate<Model.Part> show,
                     java.util.function.Function<String, float[]> tints, float fade,
                     java.util.function.ToDoubleFunction<String> morphs, Form form) {
        int ubo = -1;
        if (skin != null && model.skeleton != null && bonesUsed < boneUbos.length) {
            ubo = bonesUsed++;
            boneData.clear();
            int n = Math.min(MAX_BONES, model.skeleton.size());
            boneData.put(skin, 0, n * 16).flip();
            glBindBuffer(GL_UNIFORM_BUFFER, boneUbos[ubo]);
            glBufferSubData(GL_UNIFORM_BUFFER, 0, boneData);
            glBindBuffer(GL_UNIFORM_BUFFER, 0);
        }
        boolean moving = penX != 0 || penY != 0 || penZ != 0;
        float[] placed = matrix;
        if (moving) {
            placed = matrix.clone();
            placed[12] += penX;
            placed[13] += penY;
            placed[14] += penZ;
        }
        View v = views[pen];
        for (Model.Part p : model.parts) {
            if (show != null && !show.test(p)) continue;
            float[] m;
            if (p.skinned) {
                if (ubo < 0) continue;
                m = placed;
            } else {
                float[] nw = model.nodeWorld[p.node];
                m = M4.mul(placed, nw);
                // cull what cannot be seen
                float[] c = M4.transform(m, p.cx, p.cy, p.cz);
                float sc = (float) Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
                if (!camera.sees(c[0], c[1], c[2], p.radius * Math.max(1, sc))) continue;
            }
            Model.Material mat = p.material >= 0 && p.material < model.materials.size()
                    ? model.materials.get(p.material) : null;
            float[] tint = mat != null && mat.tint != null && tints != null ? tints.apply(mat.tint) : null;
            if (tint == null && mat != null) tint = mat.natural;
            float dx = (float) (m[12] - camera.x), dy = (float) (m[13] - camera.y), dz = (float) (m[14] - camera.z);
            Blend b = morphs == null ? null : Blend.of(p.morphs, morphs, MAX_MORPHS);
            int at = form == null ? -1 : form.at(p);
            v.draws.add(new Draw(model, p, mat, m, p.skinned ? ubo : -1, tint == null ? WHITE3 : tint, fade,
                    dx * dx + dy * dy + dz * dz, penClip, b == null ? null : b.shapes(), b == null ? null : b.by(),
                    at < 0 ? 0 : form.texture(), at, morphs == null || at < 0 ? 0 : (float) morphs.applyAsDouble(SHUT_L),
                    morphs == null || at < 0 ? 0 : (float) morphs.applyAsDouble(SHUT_R), false));
        }
    }

    /** A soft dark patch on the floor at (x, y, z), {@code radius} across, {@code strength} dark (0..1). */
    public void shadow(double x, double y, double z, double radius, double strength) {
        float[] c = penClip == null ? KEEP_ALL : penClip;
        views[pen].blobs.add(new float[]{(float) x + penX, (float) y + 0.012f + penY, (float) z + penZ, (float) radius,
                (float) strength, c[0], c[1], c[2], c[3]});
    }

    /** Finish the frame: draw everything, then bloom and tone map onto the window ({@code fbW} x {@code fbH}). */
    public void end(int fbW, int fbH) {
        glBindFramebuffer(GL_FRAMEBUFFER, samples > 0 ? msFbo : fbo);
        glViewport(0, 0, width, height);
        float[] cc = options.clear;
        glClearColor(cc[0], cc[1], cc[2], 1);
        glClearStencil(0);
        glStencilMask(0xFF);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        if (samples > 0) glEnable(GL_MULTISAMPLE);
        glEnable(GL_CLIP_DISTANCE0);
        glEnable(GL_CLIP_DISTANCE1);

        // the room the camera is in: opaque and cut-out first (near to far, so what is hidden costs less)
        View room = views[0];
        List<Draw> solid = new ArrayList<>(), clear = new ArrayList<>();
        split(room, solid, clear);
        look(options, room);
        for (Draw d : solid) drawOne(d);
        // the room through the doorway, where its opening is seen
        if (through) doorway(views[1]);
        // then the see-through things far to near
        look(options, room);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        drawBlobs(room);
        scene.use();
        drawClear(clear);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CLIP_DISTANCE0);
        glDisable(GL_CLIP_DISTANCE1);
        glBindVertexArray(0);

        // resolve the multisampled picture
        if (samples > 0) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, msFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, fbo);
            glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glDisable(GL_MULTISAMPLE);
        }
        glBindVertexArray(emptyVao);
        boolean bloom = options.bloom && bloomLevels > 0;
        if (bloom) bloom();

        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, fbW, fbH);
        composite.use();
        composite.set("uBloomOn", bloom ? 1 : 0);
        composite.set("uBloomStrength", options.bloomStrength);
        composite.set("uExposure", options.exposure);
        composite.set("uBrightness", options.brightness);
        composite.set("uContrast", options.contrast);
        composite.set("uSaturation", options.saturation);
        composite.set("uGamma", options.gamma);
        composite.set("uFilter", options.colorFilter);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, color);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, bloom ? bloomTex[0] : color);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindTexture(GL_TEXTURE_2D, 0);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, 0);
        glBindVertexArray(0);
        glUseProgram(0);
    }

    /** A view's draws: opaque and cut-out ones near to far, see-through ones far to near. */
    private static void split(View v, List<Draw> solid, List<Draw> clear) {
        for (Draw d : v.draws) {
            ((d.mat != null && d.mat.blend) || d.fade < 0.999f ? clear : solid).add(d);
            // (hair is layers of see-through strips in no order: where they are thick they hide each other, and only their
            // thin edges are see-through)
            if (d.hair() && d.mat.blend && d.fade >= 0.999f) solid.add(d.thick());
        }
        solid.sort((a, b) -> Float.compare(a.dist, b.dist));
        clear.sort((a, b) -> Float.compare(b.dist, a.dist));
    }

    /** The scene shader set for a view: the camera, the light round it ({@code env}), its lamps, its plane. */
    private void look(Options env, View v) {
        scene.use();
        scene.setMatrix("uViewProj", camera.viewProj());
        scene.set("uCamPos", (float) camera.x, (float) camera.y, (float) camera.z);
        scene.set("uSkyColor", env.sky[0], env.sky[1], env.sky[2]);
        scene.set("uGroundColor", env.ground[0], env.ground[1], env.ground[2]);
        scene.set("uFogColor", env.fog[0], env.fog[1], env.fog[2]);
        scene.set("uFogDensity", env.fogDensity);
        boolean sunny = env.sun != null && env.sunColor != null;
        scene.set("uSunDir", sunny ? env.sun[0] : 0, sunny ? env.sun[1] : 1, sunny ? env.sun[2] : 0);
        scene.set("uSunColor", sunny ? env.sunColor[0] : 0, sunny ? env.sunColor[1] : 0,
                sunny ? env.sunColor[2] : 0);
        uploadLights(v.lights);
        viewPlane = v.plane == null ? KEEP_ALL : v.plane;
    }

    private float[] viewPlane = KEEP_ALL;
    private final float[] clipPlanes = new float[8];

    /** Both clip planes for what is drawn next: the view's, and the draw's own (null: none). */
    private void clipFor(Shader sh, float[] own) {
        float[] o = own == null ? KEEP_ALL : own;
        System.arraycopy(viewPlane, 0, clipPlanes, 0, 4);
        System.arraycopy(o, 0, clipPlanes, 4, 4);
        sh.set4v("uClip", clipPlanes);
    }

    /**
     * The room through the doorway: marked in the stencil where the doorway's opening is in front of what
     * is drawn, cleared there to that room's own colour and depth, drawn there (only what lies behind the
     * doorway), and the opening's own depth put back over it, so what of this room is drawn after it -
     * the see-through things - is hidden behind it as by a pane.
     */
    private void doorway(View v) {
        glDisable(GL_CLIP_DISTANCE0);
        glDisable(GL_CLIP_DISTANCE1);
        glEnable(GL_STENCIL_TEST);
        glStencilMask(0xFF);
        glStencilFunc(GL_ALWAYS, 1, 0xFF);
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
        glColorMask(false, false, false, false);
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        // (clamped, not clipped: a camera stepping through the doorway is nearer it than its near plane)
        glEnable(GL_DEPTH_CLAMP);
        portal.use();
        portal.setMatrix("uViewProj", camera.viewProj());
        portal.set3v("uQuad", v.quad);
        portal.set("uFull", 0);
        glBindVertexArray(emptyVao);
        glDrawArrays(GL_TRIANGLES, 0, 6);
        // inside it: the far plane's depth and the other room's colour behind everything
        glStencilFunc(GL_EQUAL, 1, 0xFF);
        glStencilOp(GL_KEEP, GL_KEEP, GL_KEEP);
        glColorMask(true, true, true, true);
        glDepthMask(true);
        glDepthFunc(GL_ALWAYS);
        float[] cc = v.env.clear;
        portal.set("uFull", 1);
        portal.set("uColor", cc[0], cc[1], cc[2]);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glDepthFunc(GL_LEQUAL);
        glDisable(GL_DEPTH_CLAMP);
        // the other room
        glEnable(GL_CULL_FACE);
        glEnable(GL_CLIP_DISTANCE0);
        glEnable(GL_CLIP_DISTANCE1);
        List<Draw> solid = new ArrayList<>(), clear = new ArrayList<>();
        split(v, solid, clear);
        look(v.env, v);
        for (Draw d : solid) drawOne(d);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        drawBlobs(v);
        scene.use();
        drawClear(clear);
        glDepthMask(true);
        glDisable(GL_BLEND);
        // the opening's depth back over it
        glDisable(GL_CLIP_DISTANCE0);
        glDisable(GL_CLIP_DISTANCE1);
        glColorMask(false, false, false, false);
        glDepthFunc(GL_ALWAYS);
        glEnable(GL_DEPTH_CLAMP);
        glDisable(GL_CULL_FACE);
        portal.use();
        portal.set("uFull", 0);
        glBindVertexArray(emptyVao);
        glDrawArrays(GL_TRIANGLES, 0, 6);
        glDisable(GL_DEPTH_CLAMP);
        glDepthFunc(GL_LEQUAL);
        glColorMask(true, true, true, true);
        glDisable(GL_STENCIL_TEST);
        glEnable(GL_CULL_FACE);
        glEnable(GL_CLIP_DISTANCE0);
        glEnable(GL_CLIP_DISTANCE1);
        viewPlane = KEEP_ALL;
    }

    private void uploadLights(List<Light> lights) {
        // the lights nearest the camera, if there are more than the shader takes
        int max = Math.min(MAX_LIGHTS, Math.max(0, options.maxLights));
        if (lights.size() > max) {
            lights.sort((a, b) -> Double.compare(weight(b), weight(a)));
        }
        int n = Math.min(max, lights.size());
        for (int i = 0; i < n; i++) {
            Light l = lights.get(i);
            lightPos[i * 4] = l.x;
            lightPos[i * 4 + 1] = l.y;
            lightPos[i * 4 + 2] = l.z;
            lightPos[i * 4 + 3] = l.range;
            lightColor[i * 4] = l.r;
            lightColor[i * 4 + 1] = l.g;
            lightColor[i * 4 + 2] = l.b;
            lightColor[i * 4 + 3] = l.spot ? 1 : 0;
            lightDir[i * 4] = l.dx;
            lightDir[i * 4 + 1] = l.dy;
            lightDir[i * 4 + 2] = l.dz;
            lightDir[i * 4 + 3] = l.cosOuter;
            lightInner[i] = l.cosInner;
        }
        scene.set("uLightCount", n);
        scene.set4v("uLightPos", lightPos);
        scene.set4v("uLightColor", lightColor);
        scene.set4v("uLightDir", lightDir);
        scene.set1fv("uLightInner", lightInner);
    }

    /** How much a light matters from where the camera is: its brightness over its distance squared. */
    private double weight(Light l) {
        double dx = l.x - camera.x, dy = l.y - camera.y, dz = l.z - camera.z;
        return (l.r + l.g + l.b) / (dx * dx + dy * dy + dz * dz + 4);
    }

    /**
     * The see-through draws, far to near. A body drawn see-through (a skinned model's parts, faded together) is
     * drawn as one: its depth first, then its colour only where it is nearest, so that only its outside shows -
     * not its face through the back of its head, nor one arm through the other.
     */
    private void drawClear(List<Draw> clear) {
        for (int i = 0; i < clear.size(); ) {
            Draw d = clear.get(i);
            int j = i + 1;
            if (d.bones >= 0 && d.fade < 0.999f) {
                // (a skinned model's parts are all as far as its middle: together in the list)
                while (j < clear.size() && clear.get(j).bones == d.bones && clear.get(j).fade < 0.999f) j++;
                glColorMask(false, false, false, false);
                glDepthMask(true);
                for (int k = i; k < j; k++) {
                    Draw e = clear.get(k);
                    if (e.mat == null || !e.mat.blend) drawOne(e, true);
                    else if (e.hair()) drawOne(e.thick(), true);
                }
                glColorMask(true, true, true, true);
                glDepthMask(false);
            }
            for (int k = i; k < j; k++) drawOne(clear.get(k), false);
            i = j;
        }
    }

    private void drawOne(Draw d) {
        drawOne(d, false);
    }

    /** One draw; {@code depthOnly}: for its depth alone (cut-outs still cut out, however faded). */
    private void drawOne(Draw d, boolean depthOnly) {
        Model.Material mat = d.mat;
        clipFor(scene, d.clip);
        scene.setMatrix("uModel", d.matrix);
        scene.set("uSkinned", d.bones >= 0 ? 1 : 0);
        glBindBufferBase(GL_UNIFORM_BUFFER, 0, d.bones >= 0 ? boneUbos[d.bones] : dummyUbo);
        float[] base = mat == null ? new float[]{0.8f, 0.8f, 0.8f, 1} : mat.src.baseColor;
        scene.set("uBaseColor", base[0], base[1], base[2], base[3]);
        scene.set("uTint", d.tint[0], d.tint[1], d.tint[2]);
        scene.set("uFade", d.fade);
        if (mat != null) {
            float k = mat.src.emissiveStrength;
            scene.set("uEmissive", mat.src.emissive[0] * k, mat.src.emissive[1] * k, mat.src.emissive[2] * k);
            scene.set("uMetallic", mat.src.metallic);
            scene.set("uRoughness", mat.src.roughness);
            scene.set("uKind", mat.kind);
            scene.set("uAlphaMode", d.core ? 1 : mat.blend ? 2 : mat.mask ? 1 : 0);
            scene.set("uAlphaCutoff", d.core ? 0.6f : mat.src.alphaCutoff);
            if (mat.src.doubleSided) glDisable(GL_CULL_FACE);
            else glEnable(GL_CULL_FACE);
        } else {
            scene.set("uEmissive", 0f, 0f, 0f);
            scene.set("uMetallic", 0f);
            scene.set("uRoughness", 0.8f);
            scene.set("uKind", 0);
            scene.set("uAlphaMode", 0);
            glEnable(GL_CULL_FACE);
        }
        if (d.fade < 0.999f && !depthOnly) scene.set("uAlphaMode", 2);
        int colour = mat == null ? 0 : mat.playing != 0 ? mat.playing : mat.baseTexture;
        int glow = mat == null ? 0 : mat.playing != 0 ? mat.playing : mat.emissiveTexture;
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, colour);
        scene.set("uHasBase", colour != 0 ? 1 : 0);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, glow);
        scene.set("uHasEmissive", glow != 0 ? 1 : 0);
        boolean bumps = mat != null && mat.normalTexture != 0 && !depthOnly;
        scene.set("uNormalScale", bumps ? mat.src.normalScale : 0f);
        if (bumps) {
            glActiveTexture(GL_TEXTURE3);
            glBindTexture(GL_TEXTURE_2D, mat.normalTexture);
        }
        boolean rough = mat != null && mat.roughnessTexture != 0;
        scene.set("uHasRough", rough ? 1 : 0);
        if (rough) {
            glActiveTexture(GL_TEXTURE4);
            glBindTexture(GL_TEXTURE_2D, mat.roughnessTexture);
        }
        // cloth that can be dyed: the colour picked in place of its own
        float[] made = mat == null ? null : mat.natural;
        scene.set("uDyed", made != null ? 1 : 0);
        if (made != null) {
            scene.set("uDye", (d.tint[0] - made[0]) * mat.dye, (d.tint[1] - made[1]) * mat.dye,
                    (d.tint[2] - made[2]) * mat.dye);
        }
        glActiveTexture(GL_TEXTURE0);
        Model.Part p = d.part;
        if (d.morphs != null && p.morphTexture != 0) {
            glActiveTexture(GL_TEXTURE2);
            glBindTexture(GL_TEXTURE_BUFFER, p.morphTexture);
            glActiveTexture(GL_TEXTURE0);
            scene.set("uMorphCount", d.morphs.length);
            scene.set("uMorphVerts", p.vertexCount);
            scene.set1iv("uMorphIndex", d.morphs);
            scene.set1fv("uMorphWeight", d.morphWeights);
        } else {
            scene.set("uMorphCount", 0);
        }
        scene.set("uFormAt", d.form == 0 ? -1 : d.formAt);
        if (d.form != 0) {
            glActiveTexture(GL_TEXTURE5);
            glBindTexture(GL_TEXTURE_BUFFER, d.form);
            glActiveTexture(GL_TEXTURE0);
            scene.set("uShut", d.shutL, d.shutR);
        }
        glBindVertexArray(p.vao);
        glDrawElements(GL_TRIANGLES, p.count, p.shortIndices ? GL_UNSIGNED_SHORT : GL_UNSIGNED_INT, 0);
        drawCalls++;
        triangles += p.count / 3;
    }

    private final float[] blobClip = new float[4];

    private void drawBlobs(View v) {
        if (v.blobs.isEmpty()) return;
        glBlendFunc(GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(-1, -1);
        glDisable(GL_CULL_FACE);
        blob.use();
        blob.setMatrix("uViewProj", camera.viewProj());
        glBindVertexArray(emptyVao);
        for (float[] b : v.blobs) {
            System.arraycopy(b, 5, blobClip, 0, 4);
            clipFor(blob, blobClip);
            blob.set("uBlob", b[0], b[1], b[2], b[3]);
            blob.set("uStrength", b[4]);
            glDrawArrays(GL_TRIANGLES, 0, 6);
        }
        glDisable(GL_POLYGON_OFFSET_FILL);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_CULL_FACE);
    }

    private void bloom() {
        // down: the bright parts of the picture, halved again and again
        down.use();
        down.set("uThreshold", 1.0f);
        down.set("uKnee", 0.5f);
        int srcTex = color, sw = width, sh = height;
        for (int i = 0; i < bloomLevels; i++) {
            glBindFramebuffer(GL_FRAMEBUFFER, bloomFbo[i]);
            glViewport(0, 0, bloomSize[i][0], bloomSize[i][1]);
            down.set("uTexel", 1f / sw, 1f / sh);
            down.set("uFirst", i == 0 ? 1 : 0);
            glBindTexture(GL_TEXTURE_2D, srcTex);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            srcTex = bloomTex[i];
            sw = bloomSize[i][0];
            sh = bloomSize[i][1];
        }
        // up: each smaller one blurred and added to the one above it
        up.use();
        up.set("uRadius", 1.0f);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        for (int i = bloomLevels - 1; i > 0; i--) {
            glBindFramebuffer(GL_FRAMEBUFFER, bloomFbo[i - 1]);
            glViewport(0, 0, bloomSize[i - 1][0], bloomSize[i - 1][1]);
            up.set("uTexel", 1f / bloomSize[i][0], 1f / bloomSize[i][1]);
            glBindTexture(GL_TEXTURE_2D, bloomTex[i]);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
        glDisable(GL_BLEND);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    private void targets(int w, int h, int s) {
        freeTargets();
        width = w;
        height = h;
        samples = Math.max(0, s);
        // the resolved picture (and, without multisampling, the one drawn into)
        fbo = glGenFramebuffers();
        color = texture(w, h, GL_RGBA16F, GL_RGBA, GL_FLOAT);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, color, 0);
        if (samples == 0) {
            depth = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, depth);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, w, h);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, depth);
        }
        check("picture");
        if (samples > 0) {
            msFbo = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, msFbo);
            msColor = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, msColor);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_RGBA16F, w, h);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, msColor);
            msDepth = glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER, msDepth);
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_DEPTH24_STENCIL8, w, h);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, msDepth);
            check("multisampled picture");
        }
        // bloom: half size, then halved down to about 1/64
        bloomLevels = 0;
        int bw = w, bh = h;
        for (int i = 0; i < bloomTex.length; i++) {
            bw = Math.max(1, bw / 2);
            bh = Math.max(1, bh / 2);
            if (bw < 4 || bh < 4) break;
            bloomTex[i] = texture(bw, bh, GL_R11F_G11F_B10F, GL_RGB, GL_FLOAT);
            bloomFbo[i] = glGenFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, bloomFbo[i]);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, bloomTex[i], 0);
            bloomSize[i][0] = bw;
            bloomSize[i][1] = bh;
            bloomLevels++;
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glBindRenderbuffer(GL_RENDERBUFFER, 0);
    }

    private static int texture(int w, int h, int internal, int format, int type) {
        int t = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, t);
        glTexImage2D(GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (java.nio.ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, 0);
        return t;
    }

    private static void check(String what) {
        int status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
        if (status != GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("the " + what + " to draw the 3D world into could not be made (0x"
                    + Integer.toHexString(status) + ")");
        }
    }

    private void freeTargets() {
        if (fbo != 0) glDeleteFramebuffers(fbo);
        if (color != 0) glDeleteTextures(color);
        if (depth != 0) glDeleteRenderbuffers(depth);
        if (msFbo != 0) glDeleteFramebuffers(msFbo);
        if (msColor != 0) glDeleteRenderbuffers(msColor);
        if (msDepth != 0) glDeleteRenderbuffers(msDepth);
        fbo = color = depth = msFbo = msColor = msDepth = 0;
        for (int i = 0; i < bloomTex.length; i++) {
            if (bloomTex[i] != 0) glDeleteTextures(bloomTex[i]);
            if (bloomFbo[i] != 0) glDeleteFramebuffers(bloomFbo[i]);
            bloomTex[i] = bloomFbo[i] = 0;
        }
        bloomLevels = 0;
    }

    /** Draw calls and triangles last frame. */
    public int drawCalls() {
        return drawCalls;
    }

    public int triangles() {
        return triangles;
    }

    /** The size the 3D world is drawn at (the window times the render scale). */
    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public int samples() {
        return samples;
    }

    @Override
    public void close() {
        freeTargets();
        for (int u : boneUbos) glDeleteBuffers(u);
        glDeleteBuffers(dummyUbo);
        glDeleteVertexArrays(emptyVao);
        MemoryUtil.memFree(boneData);
        scene.close();
        blob.close();
        down.close();
        up.close();
        composite.close();
        portal.close();
    }

    // ------------------------------------------------------------------ shaders

    static final String SCENE_VS = """
            #version 330 core
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec3 aNormal;
            layout(location = 2) in vec2 aUv;
            layout(location = 3) in vec4 aColor;
            layout(location = 4) in uvec4 aJoints;
            layout(location = 5) in vec4 aWeights;
            layout(location = 6) in vec4 aOpen;
            uniform mat4 uModel;
            uniform mat4 uViewProj;
            uniform int uSkinned;
            uniform vec4 uClip[2];
            layout(std140) uniform Bones { mat4 uBones[160]; };
            // morph targets: two texels a vertex a target (how far it moves, how its normal turns)
            uniform samplerBuffer uMorphTex;
            uniform int uMorphCount;
            uniform int uMorphVerts;
            uniform int uMorphIndex[8];
            uniform float uMorphWeight[8];
            // the shape its player gave it: two texels a vertex from uFormAt on (-1: none), how far it goes and how its normal
            // turns; and in their fourths how much farther, up and ahead, when the eye on its side shuts (uShut)
            uniform samplerBuffer uFormTex;
            uniform int uFormAt;
            uniform vec2 uShut;
            out float gl_ClipDistance[2];
            out vec3 vPos;
            out vec3 vNormal;
            out vec2 vUv;
            out vec4 vColor;
            out vec4 vOpen;
            void main() {
                vec3 pos = aPos;
                vec3 normal = aNormal;
                for (int i = 0; i < uMorphCount; i++) {
                    int at = (uMorphIndex[i] * uMorphVerts + gl_VertexID) * 2;
                    pos += uMorphWeight[i] * texelFetch(uMorphTex, at).xyz;
                    normal += uMorphWeight[i] * texelFetch(uMorphTex, at + 1).xyz;
                }
                if (uFormAt >= 0) {
                    vec4 a = texelFetch(uFormTex, uFormAt + gl_VertexID * 2);
                    vec4 b = texelFetch(uFormTex, uFormAt + gl_VertexID * 2 + 1);
                    pos += a.xyz + vec3(0.0, a.w, b.w) * (aPos.x > 0.0 ? uShut.x : uShut.y);
                    normal += b.xyz;
                }
                mat4 m = uModel;
                if (uSkinned == 1) {
                    mat4 s = uBones[aJoints.x] * aWeights.x + uBones[aJoints.y] * aWeights.y
                           + uBones[aJoints.z] * aWeights.z + uBones[aJoints.w] * aWeights.w;
                    m = uModel * s;
                }
                vec4 wp = m * vec4(pos, 1.0);
                vPos = wp.xyz;
                vNormal = mat3(m) * normal;
                vUv = aUv;
                vColor = aColor;
                vOpen = vec4(mat3(m) * aOpen.xyz, aOpen.w);
                // what a doorway's room keeps (the part behind the doorway), and a draw's own cut
                gl_ClipDistance[0] = dot(uClip[0], wp);
                gl_ClipDistance[1] = dot(uClip[1], wp);
                gl_Position = uViewProj * wp;
            }
            """;

    static final String SCENE_FS = """
            #version 330 core
            in vec3 vPos;
            in vec3 vNormal;
            in vec2 vUv;
            in vec4 vColor;
            // where light can come from (the middle of what is free over it; nothing: anywhere), and how much of it is free
            in vec4 vOpen;
            // what it is made of: 0 anything, 1 skin, 2 an eye, 3 hair (Model.Material); of hair, vOpen says which way it lies
            uniform int uKind;
            uniform sampler2D uBaseTex;
            uniform int uHasBase;
            uniform sampler2D uEmissiveTex;
            uniform int uHasEmissive;
            // the surface's fine shape (a weave, stitches), and in one texture how rough it is (green), how much
            // of the cloth's dye is there (red) and where it is metal (blue: of a material that is metal at all)
            uniform sampler2D uNormalTex;
            uniform float uNormalScale;
            uniform sampler2D uRoughTex;
            uniform int uHasRough;
            uniform vec4 uBaseColor;
            uniform vec3 uTint;
            // cloth that can be dyed: the colour picked less the one it was made in
            uniform int uDyed;
            uniform vec3 uDye;
            uniform vec3 uEmissive;
            uniform float uMetallic;
            uniform float uRoughness;
            uniform int uAlphaMode;
            uniform float uAlphaCutoff;
            uniform float uFade;
            uniform vec3 uCamPos;
            uniform int uLightCount;
            uniform vec4 uLightPos[32];
            uniform vec4 uLightColor[32];
            uniform vec4 uLightDir[32];
            uniform float uLightInner[32];
            uniform vec3 uSkyColor;
            uniform vec3 uGroundColor;
            uniform vec3 uFogColor;
            uniform float uFogDensity;
            uniform vec3 uSunDir;
            uniform vec3 uSunColor;
            out vec4 oColor;
            const float PI = 3.14159265;

            vec3 safeNormalize(vec3 v) {
                return v * inversesqrt(max(dot(v, v), 1e-12));
            }
            float ggx(float NoH, float a) {
                float a2 = a * a;
                float d = NoH * NoH * (a2 - 1.0) + 1.0;
                return a2 / (PI * d * d);
            }
            float smith(float NoV, float NoL, float a) {
                float k = a * 0.5;
                float gv = NoV / (NoV * (1.0 - k) + k);
                float gl = NoL / (NoL * (1.0 - k) + k);
                return gv * gl / max(4.0 * NoV * NoL, 1e-4);
            }

            // how much of a lamp in direction L a corner of the body sees, past the rest of it: the cone that is free over it
            float seen(vec3 L, vec3 open, float cone) {
                return cone < 0.0 ? 1.0 : smoothstep(cone - 0.32, cone + 0.18, dot(L, open));
            }

            // Skin under one lamp. Red light goes farther in it than green and blue: fine bumps do not shade it, and it comes
            // round into the shade a little; its shine is of two kinds, one broad and one of the thin film of oil on it; and
            // where it is thin (an ear, a finger's edge) light comes through from behind.
            vec3 skinLit(vec3 L, vec3 V, vec3 N, vec3 round, float NoV, vec3 colour, float a, float shine, float thin, float free) {
                vec3 n = vec3(dot(mix(N, round, 0.80), L), dot(mix(N, round, 0.45), L), dot(mix(N, round, 0.25), L));
                const vec3 w = vec3(0.30, 0.13, 0.08);
                vec3 lit = clamp((n + w) / (1.0 + w), 0.0, 1.0);
                lit *= lit * (3.0 - 2.0 * lit) * 0.35 + 0.65;
                vec3 out_ = colour * lit * pow(vec3(free), vec3(0.55, 0.95, 1.1)) / PI;
                float NoL = dot(N, L);
                if (NoL > 0.0) {
                    vec3 H = safeNormalize(L + V);
                    float NoH = clamp(dot(N, H), 0.0, 1.0);
                    float F = 0.028 + 0.972 * pow(1.0 - clamp(dot(V, H), 0.0, 1.0), 5.0);
                    float D = mix(ggx(NoH, a), ggx(NoH, a * 0.42), 0.18);
                    out_ += D * smith(NoV, NoL, a) * F * NoL * shine * free;
                }
                float back = clamp(dot(V, -normalize(L + round * 0.35)), 0.0, 1.0);
                out_ += thin * colour * vec3(1.0, 0.24, 0.10) * (0.05 + 0.5 * back * back * back) * smoothstep(0.35, -0.6, dot(round, L));
                return out_;
            }

            // An eye under one lamp: a white that light goes a little way into, an iris behind clear skin that is brightest on the
            // side across from the lamp, and the lamp's own picture on the wet front of it all.
            vec3 eyeLit(vec3 L, vec3 V, vec3 N, vec3 dish, float NoV, vec3 colour, float iris, float a, float free) {
                float white = clamp((dot(N, L) + 0.25) / 1.25, 0.0, 1.0);
                float deep = clamp((dot(dish, L) + 0.15) / 1.15, 0.0, 1.0);
                vec3 out_ = colour * mix(white * 0.9, deep * 1.25, iris) * free / PI;
                float NoL = dot(N, L);
                if (NoL > 0.0) {
                    vec3 H = safeNormalize(L + V);
                    float F = 0.030 + 0.970 * pow(1.0 - clamp(dot(V, H), 0.0, 1.0), 5.0);
                    float NoH = clamp(dot(N, H), 0.0, 1.0);
                    out_ += ggx(NoH, a) * smith(NoV, NoL, a) * F * NoL * smoothstep(0.1, 0.7, free);
                }
                return out_;
            }

            // Hair under one lamp: a strand shines along a ring round it, once off its outside, in the lamp's colour, and once,
            // broader and farther down, through it, in its own. ``along``: which way the strands lie.
            // how light the strand here is against the others: a highlight falls on some and not on the ones under them
            float strand = 1.0;

            vec3 hairLit(vec3 L, vec3 V, vec3 N, vec3 along, vec3 colour, float free) {
                // (between two corners whose strands lie against each other there is no way they lie: no shine)
                float sure = smoothstep(0.35, 0.85, length(vOpen.xyz));
                vec3 H = safeNormalize(L + V);
                vec3 up = normalize(along + N * 0.10), low = normalize(along - N * 0.14);
                float th = dot(up, H), tl = dot(low, H);
                float NoL = dot(N, L);
                float lit = clamp(NoL * 0.65 + 0.35, 0.0, 1.0);
                float first = pow(sqrt(max(1.0 - th * th, 0.0)), 80.0), second = pow(sqrt(max(1.0 - tl * tl, 0.0)), 18.0);
                float on = smoothstep(-0.15, 0.45, NoL) * free * sure * strand;
                return colour * lit * free / PI + on * (vec3(0.017) * first + colour * 0.26 * second);
            }

            // N turned as the normal map says: its right and its up are found from how the texture lies on what is
            // seen (glTF's maps have up the way v falls)
            vec3 bumped(vec3 N) {
                vec3 dx = dFdx(vPos), dy = dFdy(vPos);
                vec2 ux = dFdx(vUv), uy = dFdy(vUv);
                vec3 px = cross(dy, N), py = cross(N, dx);
                vec3 right = px * ux.x + py * uy.x;
                vec3 down = px * ux.y + py * uy.y;
                float size = max(dot(right, right), dot(down, down));
                if (size < 1e-20) return N;
                vec2 n = (texture(uNormalTex, vUv).rg * 2.0 - 1.0) * uNormalScale;
                float up = sqrt(max(1.0 - dot(n, n), 0.05));
                return normalize((right * n.x - down * n.y) * inversesqrt(size) + N * up);
            }

            // the axes of the texture where it lies on what is seen: which ways its right and its down point
            void across(vec3 N, out vec3 right, out vec3 down) {
                vec3 dx = dFdx(vPos), dy = dFdy(vPos);
                vec2 ux = dFdx(vUv), uy = dFdy(vUv);
                vec3 px = cross(dy, N), py = cross(N, dx);
                right = safeNormalize(px * ux.x + py * uy.x);
                down = safeNormalize(px * ux.y + py * uy.y);
            }

            // where an eye's picture has its iris end (its middle is the picture's)
            const float LIMBUS = 0.1318;

            void main() {
                vec4 base = uBaseColor * vColor;
                vec2 uv = vUv;
                float iris = 0.0;
                vec3 dish = vec3(0.0);
                if (uKind == 2) {
                    // the iris lies some way behind the clear front of the eye, so from the side another part of it is seen
                    vec3 V = normalize(uCamPos - vPos), N = normalize(vNormal), right, down;
                    across(N, right, down);
                    vec2 from = vUv - 0.5;
                    float r = length(from) / LIMBUS;
                    iris = 1.0 - smoothstep(0.90, 1.04, r);
                    float up = clamp(dot(N, V), 0.25, 1.0);
                    vec3 side = V - N * dot(N, V);
                    float k = 0.050 * (1.0 - smoothstep(0.55, 1.05, r)) / sqrt(1.89 - (1.0 - up * up));
                    uv -= vec2(dot(side, right), dot(side, down)) * k * 1.376;
                    // (a dish, not a ball: it faces inward where the ball faces out)
                    dish = normalize(N - (right * from.x + down * from.y) / LIMBUS * 0.95);
                }
                if (uHasBase == 1) base *= texture(uBaseTex, uv);
                if (uKind == 3) strand = min(pow(base.g / 0.42, 1.7), 2.2);
                vec3 cloth = uHasRough == 1 ? texture(uRoughTex, vUv).rgb : vec3(0.0, 1.0, 1.0);
                if (uDyed == 1) base.rgb = max(base.rgb + cloth.r * uDye, 0.0);
                else base.rgb *= uTint;
                if (uAlphaMode == 1 && base.a < uAlphaCutoff) discard;
                // (hair where it is thick has been drawn)
                if (uAlphaMode == 2 && uKind == 3 && (base.a > 0.62 && uFade > 0.999 || base.a < 0.02)) discard;
                vec3 V = normalize(uCamPos - vPos);
                vec3 N = normalize(vNormal);
                // the inside of cloth, seen from within; but a sliver turned over in a crease, whose normal is its
                // neighbours', is lit as they are
                if (!gl_FrontFacing && dot(N, V) < 0.0) N = -N;
                vec3 round = N;
                if (uNormalScale > 0.0) N = bumped(N);
                float NoV = clamp(dot(N, V), 1e-3, 1.0);
                float rough = clamp(uRoughness * cloth.g, 0.045, 1.0);
                float a = rough * rough;
                float metal = uMetallic * cloth.b;
                vec3 f0 = mix(vec3(0.04), base.rgb, metal);
                vec3 diffuse = base.rgb * (1.0 - metal);
                vec3 color = vec3(0.0);
                // what of the room it sees past the rest of the body
                vec3 open = N;
                float cone = -1.0, free = 1.0;
                if (dot(vOpen.xyz, vOpen.xyz) > 0.2) {
                    open = normalize(vOpen.xyz);
                    free = clamp(vOpen.w, 0.0, 1.0);
                    cone = sqrt(1.0 - free);
                }
                if (uKind != 0) {
                    // (bumps too fine to be seen from here make it duller, not a field of sparks)
                    vec3 dx = dFdx(N), dy = dFdy(N);
                    a = sqrt(min(1.0, a * a + min(0.5 * (dot(dx, dx) + dot(dy, dy)), 0.12)));
                }
                for (int i = 0; i < uLightCount; i++) {
                    vec3 Lv = uLightPos[i].xyz - vPos;
                    float d2 = dot(Lv, Lv);
                    float range = uLightPos[i].w;
                    float fall = 1.0;
                    if (range > 0.0) {
                        float q = d2 / (range * range);
                        fall = clamp(1.0 - q * q, 0.0, 1.0);
                        fall *= fall;
                        if (fall <= 0.0) continue;
                    }
                    vec3 L = Lv * inversesqrt(max(d2, 1e-6));
                    float NoL = dot(N, L);
                    if (NoL <= 0.0 && uKind == 0) continue;
                    float att = fall / max(d2, 0.05);
                    if (uLightColor[i].w > 0.5) att *= smoothstep(uLightDir[i].w, uLightInner[i], dot(-L, uLightDir[i].xyz));
                    if (uKind == 3) {
                        color += hairLit(L, V, N, open, diffuse, 0.35 + 0.65 * free) * uLightColor[i].rgb * att;
                        continue;
                    }
                    float to = seen(L, open, cone);
                    if (uKind == 1) {
                        color += skinLit(L, V, N, round, NoV, diffuse, a, cloth.r, cloth.b, to) * uLightColor[i].rgb * att;
                        continue;
                    }
                    if (uKind == 2) {
                        color += eyeLit(L, V, N, dish, NoV, diffuse, iris, a, to) * uLightColor[i].rgb * att;
                        continue;
                    }
                    att *= to;
                    // (with the lamp straight behind what is seen, V.H rounds a hair over 1, and a power of
                    // anything under 0 is not a number: a black dot ringed in bloom, so each base is kept 0..1)
                    vec3 H = safeNormalize(L + V);
                    float NoH = clamp(dot(N, H), 0.0, 1.0);
                    float VoH = clamp(dot(V, H), 0.0, 1.0);
                    vec3 F = f0 + (1.0 - f0) * pow(1.0 - VoH, 5.0);
                    vec3 spec = ggx(NoH, a) * smith(NoV, NoL, a) * F;
                    vec3 kd = (1.0 - F) * diffuse / PI;
                    color += (kd + spec) * uLightColor[i].rgb * (att * NoL);
                }
                // the sun, outdoors: from far off, the same way everywhere
                float sunL = dot(N, uSunDir);
                if (uKind != 0) {
                    if (dot(uSunColor, uSunColor) > 0.0) {
                        float to = seen(uSunDir, open, cone);
                        color += uSunColor * (uKind == 3 ? hairLit(uSunDir, V, N, open, diffuse, 0.35 + 0.65 * free) : uKind == 1 ? skinLit(uSunDir, V, N, round, NoV, diffuse, a, cloth.r, cloth.b, to)
                                : eyeLit(uSunDir, V, N, dish, NoV, diffuse, iris, a, to));
                    }
                } else if (sunL > 0.0 && dot(uSunColor, uSunColor) > 0.0) {
                    vec3 H = safeNormalize(uSunDir + V);
                    vec3 F = f0 + (1.0 - f0) * pow(1.0 - clamp(dot(V, H), 0.0, 1.0), 5.0);
                    vec3 spec = ggx(clamp(dot(N, H), 0.0, 1.0), a) * smith(NoV, sunL, a) * F;
                    color += ((1.0 - F) * diffuse / PI + spec) * uSunColor * sunL;
                }
                vec3 amb = mix(uGroundColor, uSkyColor, (cone < 0.0 || uKind == 3 ? N.y : mix(N.y, open.y, 0.6)) * 0.5 + 0.5);
                vec3 Fa = f0 + (max(vec3(1.0 - rough), f0) - f0) * pow(1.0 - NoV, 5.0);
                if (uKind == 0) {
                    color += amb * free * (diffuse * (1.0 - Fa) + Fa * 0.4);
                } else if (uKind == 3) {
                    // (round about: brightest where a strand is square to the way there)
                    vec3 sky = mix(uGroundColor, uSkyColor, N.y * 0.5 + 0.5);
                    float side = dot(open, V);
                    color += sky * free * diffuse * (0.75 + 0.35 * (1.0 - side * side));
                } else {
                    // light that has been round a hollow a few times takes on its colour
                    vec3 many = max(vec3(free), ((free * (2.0404 * diffuse - 0.3324) - (4.7951 * diffuse - 0.6417)) * free
                            + (2.7552 * diffuse + 0.6903)) * free);
                    vec3 R = reflect(-V, N);
                    float glint = smoothstep(cone - 0.5, cone + 0.4, dot(R, open));
                    vec3 sky = mix(uGroundColor, uSkyColor, smoothstep(-0.35, 0.65, R.y));
                    float F = 0.03 + (uKind == 2 ? 0.97 : 0.55 * (1.0 - rough)) * pow(1.0 - NoV, 5.0);
                    color += amb * many * diffuse + sky * glint * F * (uKind == 2 ? 2.2 : 0.9 * cloth.r);
                }
                // (a tinted material's glow takes its tint too: a glowing hat in the colour picked)
                vec3 glow = uEmissive * uTint;
                if (uHasEmissive == 1) glow *= texture(uEmissiveTex, vUv).rgb;
                color += glow;
                float fog = 1.0 - exp(-uFogDensity * length(uCamPos - vPos));
                color = mix(color, uFogColor, clamp(fog, 0.0, 1.0));
                oColor = vec4(color, (uAlphaMode == 2 ? base.a : 1.0) * uFade);
            }
            """;

    static final String BLOB_VS = """
            #version 330 core
            uniform mat4 uViewProj;
            uniform vec4 uBlob;
            uniform vec4 uClip[2];
            out float gl_ClipDistance[2];
            out vec2 vXY;
            void main() {
                const vec2 c[6] = vec2[6](vec2(-1,-1), vec2(1,-1), vec2(1,1), vec2(-1,-1), vec2(1,1), vec2(-1,1));
                vXY = c[gl_VertexID];
                vec3 p = uBlob.xyz + vec3(vXY.x * uBlob.w, 0.0, vXY.y * uBlob.w);
                gl_ClipDistance[0] = dot(uClip[0], vec4(p, 1.0));
                gl_ClipDistance[1] = dot(uClip[1], vec4(p, 1.0));
                gl_Position = uViewProj * vec4(p, 1.0);
            }
            """;

    /** A doorway's opening (two triangles through its four corners), or the whole picture at the far plane. */
    static final String PORTAL_VS = """
            #version 330 core
            uniform mat4 uViewProj;
            uniform vec3 uQuad[4];
            uniform int uFull;
            void main() {
                if (uFull == 1) {
                    vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
                    gl_Position = vec4(p, 1.0, 1.0);
                } else {
                    const int k[6] = int[6](0, 1, 2, 0, 2, 3);
                    gl_Position = uViewProj * vec4(uQuad[k[gl_VertexID]], 1.0);
                }
            }
            """;

    static final String PORTAL_FS = """
            #version 330 core
            uniform vec3 uColor;
            out vec4 oColor;
            void main() {
                oColor = vec4(uColor, 1.0);
            }
            """;

    static final String BLOB_FS = """
            #version 330 core
            in vec2 vXY;
            uniform float uStrength;
            out vec4 oColor;
            void main() {
                float r = length(vXY);
                float a = (1.0 - smoothstep(0.25, 1.0, r)) * uStrength;
                oColor = vec4(0.0, 0.0, 0.0, a);
            }
            """;

    static final String QUAD_VS = """
            #version 330 core
            out vec2 vUv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                vUv = p;
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
            """;

    static final String DOWN_FS = """
            #version 330 core
            in vec2 vUv;
            uniform sampler2D uSrc;
            uniform vec2 uTexel;
            uniform int uFirst;
            uniform float uThreshold;
            uniform float uKnee;
            out vec4 oColor;
            vec3 s(float x, float y) { return texture(uSrc, vUv + vec2(x, y) * uTexel).rgb; }
            void main() {
                vec3 c = s(0.0, 0.0) * 0.125
                       + (s(-2.0, 2.0) + s(2.0, 2.0) + s(-2.0, -2.0) + s(2.0, -2.0)) * 0.03125
                       + (s(0.0, 2.0) + s(-2.0, 0.0) + s(2.0, 0.0) + s(0.0, -2.0)) * 0.0625
                       + (s(-1.0, 1.0) + s(1.0, 1.0) + s(-1.0, -1.0) + s(1.0, -1.0)) * 0.125;
                if (uFirst == 1) {
                    float br = max(c.r, max(c.g, c.b));
                    float soft = clamp(br - uThreshold + uKnee, 0.0, 2.0 * uKnee);
                    soft = soft * soft / (4.0 * uKnee + 1e-4);
                    c *= max(soft, br - uThreshold) / max(br, 1e-4);
                    c = min(c, vec3(64.0));
                }
                oColor = vec4(c, 1.0);
            }
            """;

    static final String UP_FS = """
            #version 330 core
            in vec2 vUv;
            uniform sampler2D uSrc;
            uniform vec2 uTexel;
            uniform float uRadius;
            out vec4 oColor;
            void main() {
                vec2 t = uTexel * uRadius;
                vec3 c = texture(uSrc, vUv).rgb * 4.0
                       + (texture(uSrc, vUv + vec2(t.x, 0.0)).rgb + texture(uSrc, vUv - vec2(t.x, 0.0)).rgb
                        + texture(uSrc, vUv + vec2(0.0, t.y)).rgb + texture(uSrc, vUv - vec2(0.0, t.y)).rgb) * 2.0
                       + texture(uSrc, vUv + t).rgb + texture(uSrc, vUv - t).rgb
                       + texture(uSrc, vUv + vec2(t.x, -t.y)).rgb + texture(uSrc, vUv + vec2(-t.x, t.y)).rgb;
                oColor = vec4(c / 16.0, 1.0);
            }
            """;

    static final String COMPOSITE_FS = """
            #version 330 core
            in vec2 vUv;
            uniform sampler2D uScene;
            uniform sampler2D uBloom;
            uniform int uBloomOn;
            uniform float uBloomStrength;
            uniform float uExposure;
            uniform float uBrightness;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uGamma;
            uniform int uFilter;
            out vec4 oColor;
            vec3 aces(vec3 x) {
                return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
            }
            float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }
            void main() {
                vec3 c = texture(uScene, vUv).rgb;
                if (uBloomOn == 1) c += texture(uBloom, vUv).rgb * uBloomStrength;
                c = aces(c * uExposure);
                // colour-vision help: the colours told apart less easily are pushed apart (Daltonisation)
                if (uFilter > 0) {
                    mat3 sim;
                    if (uFilter == 1) sim = mat3(0.567, 0.558, 0.0, 0.433, 0.442, 0.242, 0.0, 0.0, 0.758);
                    else if (uFilter == 2) sim = mat3(0.625, 0.70, 0.0, 0.375, 0.30, 0.30, 0.0, 0.0, 0.70);
                    else sim = mat3(0.95, 0.0, 0.0, 0.05, 0.433, 0.475, 0.0, 0.567, 0.525);
                    vec3 err = c - sim * c;
                    c += mat3(0.0, 0.7, 0.7, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0) * err;
                    c = clamp(c, 0.0, 1.0);
                }
                float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
                c = mix(vec3(l), c, uSaturation);
                c = (c - 0.5) * uContrast + 0.5 + uBrightness;
                c = pow(max(c, vec3(0.0)), vec3(1.0 / uGamma));
                c += (hash(gl_FragCoord.xy) - 0.5) / 255.0;
                oColor = vec4(c, 1.0);
            }
            """;
}
