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
 */
public final class Renderer implements AutoCloseable {

    public static final int MAX_BONES = 160, MAX_LIGHTS = 32;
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
                        float fade, float dist) {}

    private final Shader scene, blob, down, up, composite;
    private final int emptyVao;
    private final int[] boneUbos = new int[48];
    private final FloatBuffer boneData = MemoryUtil.memAllocFloat(MAX_BONES * 16);
    private int bonesUsed;
    private final int dummyUbo;

    // the pictures drawn into
    private int width, height, samples = -1;
    private int msFbo, msColor, msDepth;
    private int fbo, color, depth;
    private final int[] bloomTex = new int[6], bloomFbo = new int[6];
    private final int[][] bloomSize = new int[6][2];
    private int bloomLevels;

    private final List<Draw> draws = new ArrayList<>();
    private final List<float[]> blobs = new ArrayList<>();
    private final List<Light> lights = new ArrayList<>();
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
        draws.clear();
        blobs.clear();
        lights.clear();
        bonesUsed = 0;
        drawCalls = triangles = 0;
        int w = Math.max(16, Math.round(fbW * options.renderScale));
        int h = Math.max(16, Math.round(fbH * options.renderScale));
        int maxSamples = glGetInteger(GL_MAX_SAMPLES);
        int s = Math.min(options.msaa, maxSamples);
        if (w != width || h != height || s != samples) targets(w, h, s);
        cam.update(w / (double) h);
    }

    /** The lights of this frame (the nearest {@link Options#maxLights} are used). */
    public void light(Light l) {
        lights.add(l);
    }

    /**
     * Draw {@code model} placed by {@code matrix}; {@code skin} (a pose's
     * matrices, 16 floats a bone) for a character, else null. {@code show}
     * picks which parts (null: all); {@code tints} gives a colour for a
     * material's tint name (null: none).
     */
    public void draw(Model model, float[] matrix, float[] skin, java.util.function.Predicate<Model.Part> show,
                     java.util.function.Function<String, float[]> tints, float fade) {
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
        for (Model.Part p : model.parts) {
            if (show != null && !show.test(p)) continue;
            float[] m;
            if (p.skinned) {
                if (ubo < 0) continue;
                m = matrix;
            } else {
                float[] nw = model.nodeWorld[p.node];
                m = M4.mul(matrix, nw);
                // cull what cannot be seen
                float[] c = M4.transform(m, p.cx, p.cy, p.cz);
                float sc = (float) Math.sqrt(m[0] * m[0] + m[1] * m[1] + m[2] * m[2]);
                if (!camera.sees(c[0], c[1], c[2], p.radius * Math.max(1, sc))) continue;
            }
            Model.Material mat = p.material >= 0 && p.material < model.materials.size()
                    ? model.materials.get(p.material) : null;
            float[] tint = mat != null && mat.tint != null && tints != null ? tints.apply(mat.tint) : null;
            float dx = (float) (m[12] - camera.x), dy = (float) (m[13] - camera.y), dz = (float) (m[14] - camera.z);
            draws.add(new Draw(model, p, mat, m, p.skinned ? ubo : -1, tint == null ? WHITE3 : tint, fade,
                    dx * dx + dy * dy + dz * dz));
        }
    }

    /** A soft dark patch on the floor at (x, y, z), {@code radius} across, {@code strength} dark (0..1). */
    public void shadow(double x, double y, double z, double radius, double strength) {
        blobs.add(new float[]{(float) x, (float) y + 0.012f, (float) z, (float) radius, (float) strength});
    }

    /** Finish the frame: draw everything, then bloom and tone map onto the window ({@code fbW} x {@code fbH}). */
    public void end(int fbW, int fbH) {
        glBindFramebuffer(GL_FRAMEBUFFER, samples > 0 ? msFbo : fbo);
        glViewport(0, 0, width, height);
        float[] cc = options.clear;
        glClearColor(cc[0], cc[1], cc[2], 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_BACK);
        if (samples > 0) glEnable(GL_MULTISAMPLE);

        scene.use();
        scene.setMatrix("uViewProj", camera.viewProj());
        scene.set("uCamPos", (float) camera.x, (float) camera.y, (float) camera.z);
        scene.set("uSkyColor", options.sky[0], options.sky[1], options.sky[2]);
        scene.set("uGroundColor", options.ground[0], options.ground[1], options.ground[2]);
        scene.set("uFogColor", options.fog[0], options.fog[1], options.fog[2]);
        scene.set("uFogDensity", options.fogDensity);
        boolean sunny = options.sun != null && options.sunColor != null;
        scene.set("uSunDir", sunny ? options.sun[0] : 0, sunny ? options.sun[1] : 1, sunny ? options.sun[2] : 0);
        scene.set("uSunColor", sunny ? options.sunColor[0] : 0, sunny ? options.sunColor[1] : 0,
                sunny ? options.sunColor[2] : 0);
        uploadLights();

        // opaque and cut-out first (near to far, so what is hidden costs less), then see-through far to near
        List<Draw> solid = new ArrayList<>(), clear = new ArrayList<>();
        for (Draw d : draws) ((d.mat != null && d.mat.blend) || d.fade < 0.999f ? clear : solid).add(d);
        solid.sort((a, b) -> Float.compare(a.dist, b.dist));
        clear.sort((a, b) -> Float.compare(b.dist, a.dist));
        for (Draw d : solid) drawOne(d);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        drawBlobs();
        scene.use();
        for (Draw d : clear) drawOne(d);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glDisable(GL_CULL_FACE);
        glDisable(GL_DEPTH_TEST);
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

    private void uploadLights() {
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

    private void drawOne(Draw d) {
        Model.Material mat = d.mat;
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
            scene.set("uAlphaMode", mat.blend ? 2 : mat.mask ? 1 : 0);
            scene.set("uAlphaCutoff", mat.src.alphaCutoff);
            if (mat.src.doubleSided) glDisable(GL_CULL_FACE);
            else glEnable(GL_CULL_FACE);
        } else {
            scene.set("uEmissive", 0f, 0f, 0f);
            scene.set("uMetallic", 0f);
            scene.set("uRoughness", 0.8f);
            scene.set("uAlphaMode", 0);
            glEnable(GL_CULL_FACE);
        }
        if (d.fade < 0.999f) scene.set("uAlphaMode", 2);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, mat == null ? 0 : mat.baseTexture);
        scene.set("uHasBase", mat != null && mat.baseTexture != 0 ? 1 : 0);
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, mat == null ? 0 : mat.emissiveTexture);
        scene.set("uHasEmissive", mat != null && mat.emissiveTexture != 0 ? 1 : 0);
        glActiveTexture(GL_TEXTURE0);
        Model.Part p = d.part;
        glBindVertexArray(p.vao);
        glDrawElements(GL_TRIANGLES, p.count, p.shortIndices ? GL_UNSIGNED_SHORT : GL_UNSIGNED_INT, 0);
        drawCalls++;
        triangles += p.count / 3;
    }

    private void drawBlobs() {
        if (blobs.isEmpty()) return;
        glBlendFunc(GL_ZERO, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_POLYGON_OFFSET_FILL);
        glPolygonOffset(-1, -1);
        glDisable(GL_CULL_FACE);
        blob.use();
        blob.setMatrix("uViewProj", camera.viewProj());
        glBindVertexArray(emptyVao);
        for (float[] b : blobs) {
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
            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, w, h);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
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
            glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_DEPTH_COMPONENT24, w, h);
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, msDepth);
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
            uniform mat4 uModel;
            uniform mat4 uViewProj;
            uniform int uSkinned;
            layout(std140) uniform Bones { mat4 uBones[160]; };
            out vec3 vPos;
            out vec3 vNormal;
            out vec2 vUv;
            out vec4 vColor;
            void main() {
                mat4 m = uModel;
                if (uSkinned == 1) {
                    mat4 s = uBones[aJoints.x] * aWeights.x + uBones[aJoints.y] * aWeights.y
                           + uBones[aJoints.z] * aWeights.z + uBones[aJoints.w] * aWeights.w;
                    m = uModel * s;
                }
                vec4 wp = m * vec4(aPos, 1.0);
                vPos = wp.xyz;
                vNormal = mat3(m) * aNormal;
                vUv = aUv;
                vColor = aColor;
                gl_Position = uViewProj * wp;
            }
            """;

    static final String SCENE_FS = """
            #version 330 core
            in vec3 vPos;
            in vec3 vNormal;
            in vec2 vUv;
            in vec4 vColor;
            uniform sampler2D uBaseTex;
            uniform int uHasBase;
            uniform sampler2D uEmissiveTex;
            uniform int uHasEmissive;
            uniform vec4 uBaseColor;
            uniform vec3 uTint;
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

            void main() {
                vec4 base = uBaseColor * vColor;
                if (uHasBase == 1) base *= texture(uBaseTex, vUv);
                base.rgb *= uTint;
                if (uAlphaMode == 1 && base.a < uAlphaCutoff) discard;
                vec3 N = normalize(vNormal);
                if (!gl_FrontFacing) N = -N;
                vec3 V = normalize(uCamPos - vPos);
                float NoV = clamp(dot(N, V), 1e-3, 1.0);
                float rough = clamp(uRoughness, 0.045, 1.0);
                float a = rough * rough;
                vec3 f0 = mix(vec3(0.04), base.rgb, uMetallic);
                vec3 diffuse = base.rgb * (1.0 - uMetallic);
                vec3 color = vec3(0.0);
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
                    if (NoL <= 0.0) continue;
                    float att = fall / max(d2, 0.05);
                    if (uLightColor[i].w > 0.5) att *= smoothstep(uLightDir[i].w, uLightInner[i], dot(-L, uLightDir[i].xyz));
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
                if (sunL > 0.0 && dot(uSunColor, uSunColor) > 0.0) {
                    vec3 H = safeNormalize(uSunDir + V);
                    vec3 F = f0 + (1.0 - f0) * pow(1.0 - clamp(dot(V, H), 0.0, 1.0), 5.0);
                    vec3 spec = ggx(clamp(dot(N, H), 0.0, 1.0), a) * smith(NoV, sunL, a) * F;
                    color += ((1.0 - F) * diffuse / PI + spec) * uSunColor * sunL;
                }
                vec3 amb = mix(uGroundColor, uSkyColor, N.y * 0.5 + 0.5);
                vec3 Fa = f0 + (max(vec3(1.0 - rough), f0) - f0) * pow(1.0 - NoV, 5.0);
                color += amb * (diffuse * (1.0 - Fa) + Fa * 0.4);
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
            out vec2 vXY;
            void main() {
                const vec2 c[6] = vec2[6](vec2(-1,-1), vec2(1,-1), vec2(1,1), vec2(-1,-1), vec2(1,1), vec2(-1,1));
                vXY = c[gl_VertexID];
                vec3 p = uBlob.xyz + vec3(vXY.x * uBlob.w, 0.0, vXY.y * uBlob.w);
                gl_Position = uViewProj * vec4(p, 1.0);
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
