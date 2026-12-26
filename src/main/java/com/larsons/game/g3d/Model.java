package com.larsons.game.g3d;

import org.lwjgl.opengl.GL;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * A glTF model on the GPU: every mesh primitive in a vertex array (and its
 * morph targets, if any, in a buffer texture), every texture uploaded with
 * its mipmaps, the materials, and - for a character - its skeleton and
 * animation clips.
 *
 * <p>Loading is in two halves. {@link #read} parses the file and decodes the
 * textures (the slow part) and can run on any thread; {@link #upload} puts
 * what was read on the GPU, on the GL thread, in a few milliseconds.
 */
public final class Model implements AutoCloseable {

    /** One primitive on the GPU: what one draw call draws. */
    public static final class Part {
        public final int node;
        public final String name;
        public final int material;
        public final boolean skinned;
        /** Its bounds in the model's space (before skinning), and the centre and radius of a sphere round them. */
        public final float[] min, max;
        public final float cx, cy, cz, radius;
        /**
         * Its morph targets' names, in order (empty: none): shapes the renderer can blend in, each as far
         * as it is asked ({@link Renderer#draw(Model, float[], float[], java.util.function.Predicate,
         * java.util.function.Function, float, java.util.function.ToDoubleFunction)}).
         */
        public final List<String> morphs;
        public final int vertexCount;
        /** What it was made from. */
        public final Gltf.Primitive source;
        final int vao, vbo, ebo, count;
        final boolean shortIndices;
        /** The morph targets on the GPU: a buffer texture of two texels a vertex a target (0: none). */
        public final int morphTexture;
        final int morphBuffer;

        Part(int node, String name, int material, boolean skinned, float[] min, float[] max, int vao, int vbo,
             int ebo, int count, boolean shortIndices, Gltf.Primitive source, List<String> morphs, int morphBuffer,
             int morphTexture) {
            this.node = node;
            this.name = name;
            this.material = material;
            this.skinned = skinned;
            this.min = min;
            this.max = max;
            this.vao = vao;
            this.vbo = vbo;
            this.ebo = ebo;
            this.count = count;
            this.shortIndices = shortIndices;
            this.source = source;
            this.vertexCount = source.vertexCount;
            this.morphs = morphs;
            this.morphBuffer = morphBuffer;
            this.morphTexture = morphTexture;
            cx = (min[0] + max[0]) / 2;
            cy = (min[1] + max[1]) / 2;
            cz = (min[2] + max[2]) / 2;
            radius = (float) Math.sqrt(sq(max[0] - min[0]) + sq(max[1] - min[1]) + sq(max[2] - min[2])) / 2;
        }

        private static float sq(float v) {
            return v * v;
        }

        public int triangles() {
            return count / 3;
        }

        /** Draw its triangles, whatever shader is in place (the GL thread). */
        public void draw() {
            glBindVertexArray(vao);
            glDrawElements(GL_TRIANGLES, count, shortIndices ? GL_UNSIGNED_SHORT : GL_UNSIGNED_INT, 0);
        }

        /**
         * A new vertex array over its corners with the triangles in buffer {@code indices} (four bytes each) instead of
         * its own: for whoever draws it more simply, and deletes both (the GL thread).
         */
        public int with(int indices) {
            int v = glGenVertexArrays();
            glBindVertexArray(v);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            layout(skinned);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, indices);
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            return v;
        }
    }

    /** Where a corner's parts are in the bound buffer, for the bound vertex array. */
    private static void layout(boolean skinned) {
        int stride = stride(skinned);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, stride, 0);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, stride, 12);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(2, 2, GL_FLOAT, false, stride, 24);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(3, 4, GL_UNSIGNED_BYTE, true, stride, 32);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(6, 4, GL_BYTE, true, stride, 36);
        glEnableVertexAttribArray(6);
        if (skinned) {
            glVertexAttribIPointer(4, 4, GL_UNSIGNED_BYTE, stride, 40);
            glEnableVertexAttribArray(4);
            glVertexAttribPointer(5, 4, GL_FLOAT, false, stride, 44);
            glEnableVertexAttribArray(5);
        }
    }

    /** Bytes a corner takes: pos 12, normal 12, uv 8, colour 4, where light reaches it from 4 | joints 4, weights 16. */
    private static int stride(boolean skinned) {
        return skinned ? 60 : 40;
    }

    /** A material as drawn. */
    public static final class Material {
        public final Gltf.Material src;
        public final int baseTexture, emissiveTexture, normalTexture, roughnessTexture;
        /**
         * Somebody else's picture that is seen in place of its own two, the colour and the glow (0: its own): what
         * plays on a screen. Whoever made it lets it go, not the model.
         */
        public int playing;
        public final boolean blend, mask;
        /** Which colour of a player's look tints it ("hair", "shirt" ... from the material's custom property "tint"). */
        public final String tint;
        /** What light does in it (custom property {@code kind}): {@link #PLAIN}, or what a person is made of, {@link #SKIN}, {@link #EYE}, {@link #HAIR}. */
        public final int kind;
        public static final int PLAIN = 0, SKIN = 1, EYE = 2, HAIR = 3;
        /**
         * Cloth that can be dyed (custom properties {@code tint_natural} and {@code tint_amount}): the colour its
         * main fabric was made in, linear, and how much of that dye a full red channel of its roughness texture
         * stands for. The tint goes in that dye's place, and only there: the stitching, buttons and soles keep
         * their colours. Null: a tint colours all of it.
         */
        public final float[] natural;
        public final float dye;

        Material(Gltf.Material src, int base, int emissive, int normal, int roughness) {
            this.src = src;
            this.baseTexture = base;
            this.emissiveTexture = emissive;
            this.normalTexture = normal;
            this.roughnessTexture = roughness;
            blend = "BLEND".equals(src.alphaMode);
            mask = "MASK".equals(src.alphaMode);
            tint = src.extras.get("tint") instanceof String s ? s : null;
            kind = "skin".equals(src.extras.get("kind")) ? SKIN : "eye".equals(src.extras.get("kind")) ? EYE
                    : "hair".equals(src.extras.get("kind")) ? HAIR : PLAIN;
            natural = roughness != 0 && src.extras.get("tint_natural") instanceof String s ? linear(s) : null;
            dye = src.extras.get("tint_amount") instanceof Number n ? n.floatValue() : 1;
        }

        /** A colour {@code rrggbb} (sRGB) as linear RGB. */
        private static float[] linear(String hex) {
            float[] c = new float[3];
            for (int i = 0; i < 3; i++) {
                double v = Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16) / 255.0;
                c[i] = (float) (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
            }
            return c;
        }
    }

    /** A decoded image, ready to upload (RGBA, off the heap). */
    record Pixels(int width, int height, ByteBuffer rgba) {
        void free() {
            STBImage.stbi_image_free(rgba);
        }
    }

    /** What {@link #read} makes off the GL thread. */
    public static final class Data {
        final Gltf gltf;
        final Pixels[] images;
        /** Its textures packed (null: they are as they were in the file, in {@link #images}). */
        final Packed[] packed;
        final String name;

        Data(String name, Gltf gltf, Pixels[] images, Packed[] packed) {
            this.name = name;
            this.gltf = gltf;
            this.images = images;
            this.packed = packed;
        }

        /** What its textures will take on the card, if they are packed, bytes. */
        public long bytes() {
            long n = 0;
            if (packed != null) for (Packed p : packed) if (p != null) n += p.bytes();
            return n;
        }

        /** It is not needed after all. */
        public void free() {
            for (Pixels p : images) if (p != null) p.free();
            if (packed != null) for (Packed p : packed) if (p != null) p.free();
        }

        public Gltf gltf() {
            return gltf;
        }
    }

    public final String name;
    public final Gltf gltf;
    public final List<Part> parts = new ArrayList<>();
    public final List<Material> materials = new ArrayList<>();
    /** Each node's matrix in the model's space, as it stands in the file. */
    public final float[][] nodeWorld;
    public final Skeleton skeleton;
    public final Map<String, Clip> clips = new LinkedHashMap<>();
    /** What its shape hangs on, if a player may change it (null: nobody may). */
    public final Cage cage;
    private final int[] textures;
    /** The pictures it shares with other models ({@link SharedTextures}). */
    private final List<Path> shared = new ArrayList<>();
    private final int[] meshVaos;
    private boolean closed;

    /** Read and decode {@code file} (any thread). */
    public static Data read(Path file) throws IOException {
        Gltf g = Gltf.load(file);
        Pixels[] images = new Pixels[g.images.size()];
        for (int i = 0; i < images.length; i++) {
            Gltf.Image img = g.images.get(i);
            if (img.file() != null) SharedTextures.read(img.file());
            else images[i] = decode(img.name(), img.bytes());
        }
        read(g);
        return new Data(name(file), g, images, null);
    }

    /** Its pictures have been read: as they were in the file nobody needs them any more. */
    private static void read(Gltf g) {
        g.images.replaceAll(i -> new Gltf.Image(i.name(), i.mime(), null, i.file()));
    }

    private static String name(Path file) {
        return file.getFileName().toString().replaceFirst("\\.(glb|gltf)$", "");
    }

    /**
     * Read {@code file} and pack its pictures the way graphics cards keep them, each halved {@code halvings} times first ({@link Packed}; any thread): for those of
     * whom there are many kinds in a room at once. {@code pack}: whether the card reads such ones ({@link Packed#packs}); if not they stay plain.
     */
    public static Data read(Path file, int halvings, boolean pack) throws IOException {
        Gltf g = Gltf.load(file);
        Packed[] out = new Packed[g.textures.size()];
        for (Gltf.Material m : g.materials) {
            colours(g, m.baseColorTexture, !"OPAQUE".equals(m.alphaMode), halvings, pack, out);
            colours(g, m.emissiveTexture, false, halvings, pack, out);
            shapes(g, m.normalTexture, m.metallicRoughnessTexture, m.normalScale, halvings, pack, out);
        }
        read(g);
        return new Data(name(file), g, new Pixels[g.images.size()], out);
    }

    private static Packed.Px picture(Gltf g, int texture) throws IOException {
        Gltf.Image i = g.images.get(g.textures.get(texture).image());
        return Packed.decode(i.name(), i.bytes());
    }

    private static void colours(Gltf g, int texture, boolean holes, int halvings, boolean pack, Packed[] out) throws IOException {
        if (texture < 0 || out[texture] != null) return;
        Packed.Px p = picture(g, texture);
        for (int i = 0; i < halvings && p.w() > 256; i++) p = Packed.halfColour(p);
        List<ByteBuffer> levels = new ArrayList<>();
        int w = p.w(), h = p.h();
        while (true) {
            levels.add(pack ? Packed.blocks(p, holes ? 2 : 0) : Packed.plain(p));
            if (p.w() == 1 && p.h() == 1) break;
            p = Packed.halfColour(p);
        }
        out[texture] = new Packed(w, h, !pack ? GL_SRGB8_ALPHA8 : holes ? Packed.DXT5_SRGB : Packed.DXT1_SRGB, pack, levels);
    }

    /**
     * How its bumps face, and beside dye and metal how rough it is: where the smaller copies leave bumps out, it is so much rougher. ({@code normal}
     * or {@code rough} below 0: it has none.)
     */
    private static void shapes(Gltf g, int normal, int rough, float scale, int halvings, boolean pack, Packed[] out) throws IOException {
        if (normal < 0 && rough < 0 || normal >= 0 && out[normal] != null || rough >= 0 && out[rough] != null) return;
        Packed.Px n = normal < 0 ? null : picture(g, normal), r = rough < 0 ? null : picture(g, rough);
        if (n == null) n = one(r, 128, 128);
        if (r == null) r = one(n, 0, 255);
        while (n.w() > r.w()) n = Packed.halfColour(n);
        while (r.w() > n.w()) r = Packed.halfColour(r);
        for (int o = 0; o < n.p().length; o += 4) {
            // (blue: how much alike the ways are that it stands for; and the roughness first, as rooms have it)
            n.p()[o + 2] = -1;
            byte dye = r.p()[o];
            r.p()[o] = r.p()[o + 1];
            r.p()[o + 1] = dye;
        }
        List<ByteBuffer> ns = new ArrayList<>(), rs = new ArrayList<>();
        int w = 0, h = 0;
        for (int i = 0; ; i++) {
            if (i >= halvings || n.w() <= 256) {
                if (w == 0) {
                    w = n.w();
                    h = n.h();
                }
                ns.add(pack ? Packed.blocks(n, 1) : Packed.plain(n));
                Packed.Px made = rougher(n, r, scale);
                rs.add(pack ? Packed.blocks(made, 0) : Packed.plain(made));
                if (n.w() == 1 && n.h() == 1) break;
            }
            Packed.Px[] half = Packed.halfShape(n, r);
            n = half[0];
            r = half[1];
        }
        Packed a = new Packed(w, h, pack ? GL_COMPRESSED_RG_RGTC2 : GL_RG8, pack, ns), b = new Packed(w, h, pack ? Packed.DXT1 : GL_RGBA8, pack, rs);
        if (normal >= 0) out[normal] = a;
        else a.free();
        if (rough >= 0) out[rough] = b;
        else b.free();
    }

    /** As large as {@code like}, and all the same. */
    private static Packed.Px one(Packed.Px like, int red, int green) {
        byte[] p = new byte[like.p().length];
        for (int o = 0; o < p.length; o += 4) {
            p[o] = (byte) red;
            p[o + 1] = (byte) green;
        }
        return new Packed.Px(like.w(), like.h(), p);
    }

    /** Dye, roughness and metal, as the shaders read them: rougher where the bumps of {@code n} have been averaged away. */
    private static Packed.Px rougher(Packed.Px n, Packed.Px r, float scale) {
        byte[] out = new byte[r.p().length];
        Packed.rows(r.h(), y -> {
            for (int o = y * r.w() * 4; o < (y + 1) * r.w() * 4; o += 4) {
                double l = Math.max(0.3, (n.p()[o + 2] & 255) / 255.0), own = (r.p()[o] & 255) / 255.0;
                out[o] = r.p()[o + 1];
                out[o + 1] = l > 0.998 ? r.p()[o] : (byte) Math.round(255 * Math.sqrt(Math.sqrt(Math.min(1, own * own * own * own + 2 * (1 - l) / l * scale * scale))));
                out[o + 2] = r.p()[o + 2];
                out[o + 3] = -1;
            }
        });
        return new Packed.Px(r.w(), r.h(), out);
    }

    /** A PNG's or a JPEG's pixels ({@code name} for what is said if they cannot be read; then null). */
    static Pixels decode(String name, byte[] bytes) {
        if (bytes.length == 0) return null;
        ByteBuffer src = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            src.put(bytes).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
            ByteBuffer px = STBImage.stbi_load_from_memory(src, w, h, c, 4);
            if (px == null) {
                System.err.println("[model] cannot decode image " + name + ": " + STBImage.stbi_failure_reason());
                return null;
            }
            return new Pixels(w.get(0), h.get(0), px);
        } finally {
            MemoryUtil.memFree(src);
        }
    }

    /** Put {@code d} on the GPU (the GL thread). */
    public static Model upload(Data d) {
        return new Model(d);
    }

    /** Read and upload at once (the GL thread). */
    public static Model load(Path file) throws IOException {
        return upload(read(file));
    }

    private Model(Data d) {
        name = d.name;
        gltf = d.gltf;
        Gltf g = d.gltf;
        // textures: colour ones in sRGB (the shader works in linear light), the rest as they are (of a normal map
        // and a roughness texture only the first two channels are read, and the third of one that is metal in parts)
        int[] format = new int[g.textures.size()];
        java.util.Arrays.fill(format, GL_RGBA8);
        for (Gltf.Material m : g.materials) {
            if (m.normalTexture >= 0) format[m.normalTexture] = GL_RG8;
            // (skin's third says how thin it is, where light comes through)
            if (m.metallicRoughnessTexture >= 0) format[m.metallicRoughnessTexture] = m.metallic > 0 || "skin".equals(m.extras.get("kind")) ? GL_RGB8 : GL_RG8;
        }
        for (Gltf.Material m : g.materials) {
            if (m.baseColorTexture >= 0) format[m.baseColorTexture] = GL_SRGB8_ALPHA8;
            if (m.emissiveTexture >= 0) format[m.emissiveTexture] = GL_SRGB8_ALPHA8;
        }
        textures = new int[g.textures.size()];
        float aniso = GL.getCapabilities().GL_EXT_texture_filter_anisotropic
                ? Math.min(8f, glGetFloat(0x84FF)) : 0;          // GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT
        Map<Path, Integer> outside = new HashMap<>();
        for (int i = 0; i < textures.length; i++) {
            if (d.packed != null) {
                if (d.packed[i] != null) textures[i] = d.packed[i].upload(8);
                continue;
            }
            Gltf.Texture t = g.textures.get(i);
            if (t.image() < 0 || t.image() >= d.images.length) continue;
            int as = format[i];
            Path file = g.images.get(t.image()).file();
            if (file != null) {
                textures[i] = outside.computeIfAbsent(file,
                        f -> SharedTextures.upload(f, px -> uploadTexture(px, as, t, aniso)));
            } else if (d.images[t.image()] != null) {
                textures[i] = uploadTexture(d.images[t.image()], as, t, aniso);
            }
        }
        shared.addAll(outside.keySet());
        glBindTexture(GL_TEXTURE_2D, 0);
        for (Pixels px : d.images) if (px != null) px.free();

        for (Gltf.Material m : g.materials) {
            materials.add(new Material(m, tex(m.baseColorTexture), tex(m.emissiveTexture), tex(m.normalTexture),
                    tex(m.metallicRoughnessTexture)));
        }

        nodeWorld = worldMatrices(g);

        skeleton = g.skins.isEmpty() ? null : new Skeleton(g, 0);
        if (skeleton != null) {
            for (Gltf.Animation a : g.animations) clips.put(a.name, Clip.of(g, a, skeleton));
        }

        cage = Cage.of(g);
        // one vertex array per primitive of every node that has a mesh (but the cage: nobody sees that)
        List<Integer> vaos = new ArrayList<>();
        for (int n = 0; n < g.nodes.size(); n++) {
            Gltf.Node node = g.nodes.get(n);
            if (node.mesh < 0 || cage != null && node.name.equals(Cage.NODE)) continue;
            Gltf.Mesh mesh = g.meshes.get(node.mesh);
            for (Gltf.Primitive p : mesh.primitives) {
                Part part = uploadPart(n, node.name.isEmpty() ? mesh.name : node.name, p,
                        node.skin >= 0 && p.joints != null && skeleton != null, mesh.targetNames);
                parts.add(part);
                vaos.add(part.vao);
            }
        }
        meshVaos = vaos.stream().mapToInt(Integer::intValue).toArray();
    }

    /** {@code px} on the GPU with its mipmaps, stored as {@code format}, repeating and filtered as {@code t} says. */
    private static int uploadTexture(Pixels px, int format, Gltf.Texture t, float aniso) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glTexImage2D(GL_TEXTURE_2D, 0, format, px.width(), px.height(), 0, GL_RGBA, GL_UNSIGNED_BYTE, px.rgba());
        glGenerateMipmap(GL_TEXTURE_2D);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, t.nearest() ? GL_NEAREST_MIPMAP_LINEAR
                : GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, t.nearest() ? GL_NEAREST : GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, t.repeatS() ? GL_REPEAT : GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, t.repeatT() ? GL_REPEAT : GL_CLAMP_TO_EDGE);
        if (aniso > 1) glTexParameterf(GL_TEXTURE_2D, 0x84FE, aniso);   // GL_TEXTURE_MAX_ANISOTROPY_EXT
        return id;
    }

    private int tex(int i) {
        return i >= 0 && i < textures.length ? textures[i] : 0;
    }

    /** Each node's matrix in the file's space (its parents' and its own), without the GPU (a server reads markers). */
    public static float[][] worldMatrices(Gltf g) {
        float[][] out = new float[g.nodes.size()][];
        for (int r : g.roots) world(g, r, M4.identity(), out);
        for (int i = 0; i < out.length; i++) if (out[i] == null) out[i] = M4.identity();
        return out;
    }

    private static void world(Gltf g, int n, float[] parent, float[][] out) {
        Gltf.Node node = g.nodes.get(n);
        float[] m = M4.mul(parent, M4.fromTRS(node.t, node.r, node.s));
        out[n] = m;
        for (int c : node.children) world(g, c, m, out);
    }

    private Part uploadPart(int node, String name, Gltf.Primitive p, boolean skinned, List<String> targetNames) {
        int n = p.vertexCount;
        ByteBuffer vb = MemoryUtil.memAlloc(n * stride(skinned));
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        float[] normals = p.normals != null ? p.normals : flatNormals(p);
        try {
            for (int i = 0; i < n; i++) {
                float x = p.positions[i * 3], y = p.positions[i * 3 + 1], z = p.positions[i * 3 + 2];
                vb.putFloat(x).putFloat(y).putFloat(z);
                min[0] = Math.min(min[0], x);
                min[1] = Math.min(min[1], y);
                min[2] = Math.min(min[2], z);
                max[0] = Math.max(max[0], x);
                max[1] = Math.max(max[1], y);
                max[2] = Math.max(max[2], z);
                vb.putFloat(normals[i * 3]).putFloat(normals[i * 3 + 1]).putFloat(normals[i * 3 + 2]);
                if (p.uvs != null) vb.putFloat(p.uvs[i * 2]).putFloat(p.uvs[i * 2 + 1]);
                else vb.putFloat(0).putFloat(0);
                if (p.colors != null) {
                    for (int c = 0; c < 4; c++) vb.put((byte) Math.round(Math.max(0, Math.min(1, p.colors[i * 4 + c])) * 255));
                } else {
                    vb.putInt(-1);
                }
                for (int c = 0; c < 4; c++) vb.put((byte) (p.open == null ? c == 3 ? 127 : 0 : Math.round(p.open[i * 4 + c] * 127)));
                if (skinned) {
                    float sum = 0;
                    for (int k = 0; k < 4; k++) sum += p.weights[i * 4 + k];
                    for (int k = 0; k < 4; k++) vb.put((byte) Math.min(255, Math.max(0, p.joints[i * 4 + k])));
                    for (int k = 0; k < 4; k++) vb.putFloat(sum > 0 ? p.weights[i * 4 + k] / sum : (k == 0 ? 1 : 0));
                }
            }
            vb.flip();
            int vao = glGenVertexArrays(), vbo = glGenBuffers(), ebo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, vb, GL_STATIC_DRAW);
            layout(skinned);
            boolean shortIdx = n <= 65535;
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ebo);
            if (shortIdx) {
                ByteBuffer ib = MemoryUtil.memAlloc(p.indices.length * 2);
                for (int v : p.indices) ib.putShort((short) v);
                ib.flip();
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, ib, GL_STATIC_DRAW);
                MemoryUtil.memFree(ib);
            } else {
                IntBuffer ib = MemoryUtil.memAllocInt(p.indices.length);
                ib.put(p.indices).flip();
                glBufferData(GL_ELEMENT_ARRAY_BUFFER, ib, GL_STATIC_DRAW);
                MemoryUtil.memFree(ib);
            }
            glBindVertexArray(0);
            int[] morph = uploadMorphs(name, p);
            List<String> morphs = new ArrayList<>();
            for (int t = 0; morph[1] != 0 && t < p.targetPositions.length; t++) {
                morphs.add(t < targetNames.size() ? targetNames.get(t) : "target_" + t);
            }
            return new Part(node, name, p.material, skinned, min, max, vao, vbo, ebo, p.indices.length, shortIdx, p,
                    List.copyOf(morphs), morph[0], morph[1]);
        } finally {
            MemoryUtil.memFree(vb);
        }
    }

    /**
     * {@code p}'s morph targets in a buffer texture (RGBA32F; target t's vertex v at texels (t * vertices + v) * 2:
     * how far it moves, then how its normal turns): the buffer and the texture, or zeros (none, or more than
     * the GPU holds in one buffer texture).
     */
    private static int[] uploadMorphs(String name, Gltf.Primitive p) {
        int targets = p.targetPositions.length, n = p.vertexCount;
        if (targets == 0 || n == 0) return new int[2];
        long texels = (long) targets * n * 2;
        if (texels > glGetInteger(GL_MAX_TEXTURE_BUFFER_SIZE)) {
            System.err.println("[model] " + name + ": " + targets + " morph targets are more than this GPU holds");
            return new int[2];
        }
        FloatBuffer fb = MemoryUtil.memAllocFloat((int) texels * 4);
        try {
            for (int t = 0; t < targets; t++) {
                float[] dp = p.targetPositions[t], dn = p.targetNormals[t];
                for (int i = 0; i < n; i++) {
                    fb.put(dp[i * 3]).put(dp[i * 3 + 1]).put(dp[i * 3 + 2]).put(0);
                    if (dn != null) fb.put(dn[i * 3]).put(dn[i * 3 + 1]).put(dn[i * 3 + 2]).put(0);
                    else fb.put(0).put(0).put(0).put(0);
                }
            }
            fb.flip();
            int buffer = glGenBuffers();
            glBindBuffer(GL_TEXTURE_BUFFER, buffer);
            glBufferData(GL_TEXTURE_BUFFER, fb, GL_STATIC_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
            int texture = glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER, texture);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, buffer);
            glBindTexture(GL_TEXTURE_BUFFER, 0);
            return new int[]{buffer, texture};
        } finally {
            MemoryUtil.memFree(fb);
        }
    }

    /** Normals for a mesh exported without them: each triangle's own. */
    private static float[] flatNormals(Gltf.Primitive p) {
        float[] n = new float[p.vertexCount * 3];
        for (int t = 0; t + 2 < p.indices.length; t += 3) {
            int a = p.indices[t], b = p.indices[t + 1], c = p.indices[t + 2];
            float ux = p.positions[b * 3] - p.positions[a * 3], uy = p.positions[b * 3 + 1] - p.positions[a * 3 + 1],
                    uz = p.positions[b * 3 + 2] - p.positions[a * 3 + 2];
            float vx = p.positions[c * 3] - p.positions[a * 3], vy = p.positions[c * 3 + 1] - p.positions[a * 3 + 1],
                    vz = p.positions[c * 3 + 2] - p.positions[a * 3 + 2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            for (int v : new int[]{a, b, c}) {
                n[v * 3] += nx;
                n[v * 3 + 1] += ny;
                n[v * 3 + 2] += nz;
            }
        }
        for (int i = 0; i < p.vertexCount; i++) {
            float l = (float) Math.sqrt(n[i * 3] * n[i * 3] + n[i * 3 + 1] * n[i * 3 + 1] + n[i * 3 + 2] * n[i * 3 + 2]);
            if (l > 0) {
                n[i * 3] /= l;
                n[i * 3 + 1] /= l;
                n[i * 3 + 2] /= l;
            } else {
                n[i * 3 + 1] = 1;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ asking

    /** The parts whose node is named {@code name}. */
    public List<Part> parts(String name) {
        List<Part> out = new ArrayList<>();
        for (Part p : parts) if (p.name.equals(name)) out.add(p);
        return out;
    }

    public Clip clip(String name) {
        return clips.get(name);
    }

    public int triangles() {
        int t = 0;
        for (Part p : parts) t += p.triangles();
        return t;
    }

    /** The names of the nodes with meshes, each once, in order. */
    public List<String> partNames() {
        List<String> out = new ArrayList<>();
        for (Part p : parts) if (!out.contains(p.name)) out.add(p.name);
        return out;
    }

    /** Nodes by name (the room's markers, the cabinet's screen). */
    public Map<String, Integer> nodesByName() {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < gltf.nodes.size(); i++) m.put(gltf.nodes.get(i).name, i);
        return m;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        for (Part p : parts) {
            glDeleteBuffers(p.vbo);
            glDeleteBuffers(p.ebo);
            if (p.morphTexture != 0) {
                glDeleteTextures(p.morphTexture);
                glDeleteBuffers(p.morphBuffer);
            }
        }
        for (int v : meshVaos) glDeleteVertexArrays(v);
        for (int i = 0; i < textures.length; i++) {
            int image = gltf.textures.get(i).image();
            boolean own = image < 0 || gltf.images.get(image).file() == null;
            if (own && textures[i] != 0) glDeleteTextures(textures[i]);
        }
        for (Path f : shared) SharedTextures.release(f);
    }
}
