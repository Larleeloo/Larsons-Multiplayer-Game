package com.larsons.game.g3d;

import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * A glTF 2.0 model read into plain arrays: the format Blender exports the
 * game's characters, cosmetics, cabinet and room as ({@code .glb}, one file
 * with its textures inside, or {@code .gltf} beside its {@code .bin}).
 *
 * <p>What is read is what the game draws: the node tree (with each node's
 * name and custom properties - the room's colliders and spawn points are
 * empties named and tagged in Blender), meshes with positions, normals,
 * texture coordinates, vertex colours, up to four bone influences and morph
 * targets (the characters' face shapes, by name), skins, animations,
 * materials (the metallic-roughness model, emission, alpha), the images still
 * encoded, and {@code KHR_lights_punctual} lights. Nothing here touches
 * OpenGL, so a model can be read on any thread ({@link Model} puts it on the
 * GPU).
 */
public final class Gltf {

    /**
     * An image as it was stored: PNG or JPEG bytes, or - one that is a file of its own beside the model, which
     * several models may name - the file it is in (read when it is wanted).
     */
    public record Image(String name, String mime, byte[] bytes, Path file) {}

    /** A texture: an image and how it repeats. */
    public record Texture(int image, boolean repeatS, boolean repeatT, boolean nearest) {}

    public static final class Material {
        public String name = "";
        public float[] baseColor = {1, 1, 1, 1};
        public int baseColorTexture = -1;
        public float metallic = 1, roughness = 1;
        public int metallicRoughnessTexture = -1;
        public int normalTexture = -1;
        public float normalScale = 1;
        public float[] emissive = {0, 0, 0};
        public int emissiveTexture = -1;
        public float emissiveStrength = 1;
        /** OPAQUE, MASK or BLEND. */
        public String alphaMode = "OPAQUE";
        public float alphaCutoff = 0.5f;
        public boolean doubleSided;
        public Map<String, Object> extras = Map.of();
    }

    /** One draw's worth of a mesh: a vertex array and the triangles over it. */
    public static final class Primitive {
        public int vertexCount;
        public float[] positions, normals, uvs, colors;
        /** Four bone indices and four weights a vertex (null when not skinned). */
        public int[] joints;
        public float[] weights;
        public int[] indices;
        public int material = -1;
        /**
         * Its morph targets (shape keys): per target, how far each vertex moves and how its normal turns
         * when the target is fully on (3 floats a vertex each; a target with no normals: null). Empty: none.
         */
        public float[][] targetPositions = new float[0][], targetNormals = new float[0][];
        /**
         * Which corners of the model's {@link Cage} each vertex hangs on, three of them, and how much on each (custom
         * attributes {@code _CAGE} and {@code _HOLD}, four numbers a vertex: the last of the first says whether it
         * follows the cage as smoothed, 1, or in every small shape, 0). Null: on none.
         */
        public int[] cage;
        public float[] hold;
        /** The middle of what is free over each vertex (x, y, z) and how much that is ({@code _OPEN}, four numbers a vertex): where light can reach it from. Null: anywhere. */
        public float[] open;
        /** Of the cage itself: for each corner, the one it comes down on when its eye shuts ({@code _LID}), and how much it does. */
        public int[] lid;
        public float[] shut;
    }

    public static final class Mesh {
        public String name = "";
        public final List<Primitive> primitives = new ArrayList<>();
        /** Its morph targets' names, in order (the mesh's custom property "targetNames", as Blender writes it). */
        public List<String> targetNames = List.of();
    }

    public static final class Node {
        public String name = "";
        public int parent = -1;
        public int[] children = new int[0];
        public float[] t = {0, 0, 0}, r = {0, 0, 0, 1}, s = {1, 1, 1};
        public int mesh = -1, skin = -1, light = -1;
        public Map<String, Object> extras = Map.of();
        /**
         * Of a hat: for each corner of the model's {@link Cage} how much room there is for hair under it, metres (0:
         * all the room there is); of a shirt: how far off the skin it is, where hair falls over it (0: it is not
         * there). Custom properties {@code under} and {@code over}: accessors. Null: it says nothing of it.
         */
        public float[] under, over;
    }

    public static final class Skin {
        public String name = "";
        /** The nodes that are its bones, in the order vertices name them. */
        public int[] joints;
        /** Per bone, the inverse of where it was when the mesh was bound to it (16 floats each). */
        public float[] inverseBind;
    }

    /** One animated property of one node, as keys over time: where it is, how it is turned, or how far each of its mesh's shapes is on. */
    public static final class Channel {
        public int node;
        /** "translation", "rotation" or "scale"; or "weights": as many numbers a key as the node's mesh has shapes. */
        public String path;
        public float[] times;
        public float[] values;
        /** LINEAR, STEP or CUBICSPLINE. */
        public String interpolation = "LINEAR";
    }

    public static final class Animation {
        public String name = "";
        public final List<Channel> channels = new ArrayList<>();
        public float duration;
        public Map<String, Object> extras = Map.of();
    }

    /** A light Blender exported ({@code KHR_lights_punctual}). */
    public static final class Light {
        public String name = "";
        /** point, spot or directional. */
        public String type = "point";
        public float[] color = {1, 1, 1};
        public float intensity = 1;
        /** Metres it reaches (0: no limit given). */
        public float range;
        public float innerCone, outerCone = (float) (Math.PI / 4);
    }

    public final List<Node> nodes = new ArrayList<>();
    public final List<Mesh> meshes = new ArrayList<>();
    public final List<Skin> skins = new ArrayList<>();
    public final List<Animation> animations = new ArrayList<>();
    public final List<Material> materials = new ArrayList<>();
    public final List<Texture> textures = new ArrayList<>();
    public final List<Image> images = new ArrayList<>();
    public final List<Light> lights = new ArrayList<>();
    /** The nodes at the top of the scene. */
    public int[] roots = new int[0];

    // ------------------------------------------------------------------ reading

    private Map<String, Object> json;
    private final List<ByteBuffer> buffers = new ArrayList<>();
    private Path dir;

    public static Gltf load(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        Gltf g = new Gltf();
        g.dir = file.toAbsolutePath().getParent();
        try {
            g.read(bytes);
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " is not a model this game can read: " + e.getMessage(), e);
        }
        return g;
    }

    public static Gltf parse(byte[] bytes) {
        Gltf g = new Gltf();
        g.read(bytes);
        return g;
    }

    private void read(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        String text;
        ByteBuffer bin = null;
        if (bytes.length >= 12 && b.getInt(0) == 0x46546C67) {      // "glTF"
            int length = b.getInt(8);
            int at = 12;
            text = null;
            while (at + 8 <= Math.min(length, bytes.length)) {
                int chunkLength = b.getInt(at), chunkType = b.getInt(at + 4);
                if (chunkType == 0x4E4F534A) {                         // JSON
                    text = new String(bytes, at + 8, chunkLength, StandardCharsets.UTF_8);
                } else if (chunkType == 0x004E4942) {                  // BIN
                    bin = ByteBuffer.wrap(bytes, at + 8, chunkLength).slice().order(ByteOrder.LITTLE_ENDIAN);
                }
                at += 8 + chunkLength;
            }
            if (text == null) throw new IllegalArgumentException("a .glb without its JSON");
        } else {
            text = new String(bytes, StandardCharsets.UTF_8);
        }
        json = Json.asObject(Json.parse(text));
        for (Object o : list(json, "buffers")) {
            Map<String, Object> m = Json.asObject(o);
            String uri = str(m, "uri", null);
            if (uri == null) {
                buffers.add(bin);
            } else if (uri.startsWith("data:")) {
                buffers.add(ByteBuffer.wrap(Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1)))
                        .order(ByteOrder.LITTLE_ENDIAN));
            } else {
                try {
                    buffers.add(ByteBuffer.wrap(Files.readAllBytes(dir.resolve(uri))).order(ByteOrder.LITTLE_ENDIAN));
                } catch (IOException | RuntimeException e) {
                    throw new IllegalArgumentException("cannot read its buffer " + uri);
                }
            }
        }
        readImages();
        for (Object o : list(json, "textures")) {
            Map<String, Object> m = Json.asObject(o);
            int source = num(m, "source", -1);
            boolean rs = true, rt = true, nearest = false;
            int sampler = num(m, "sampler", -1);
            if (sampler >= 0) {
                Map<String, Object> sm = Json.asObject(list(json, "samplers").get(sampler));
                rs = num(sm, "wrapS", 10497) == 10497;
                rt = num(sm, "wrapT", 10497) == 10497;
                nearest = num(sm, "magFilter", 9729) == 9728;
            }
            textures.add(new Texture(source, rs, rt, nearest));
        }
        readMaterials();
        readMeshes();
        readNodes();
        readSkins();
        readAnimations();
        readLights();
        List<Object> scenes = list(json, "scenes");
        if (!scenes.isEmpty()) {
            int scene = num(json, "scene", 0);
            roots = ints(list(Json.asObject(scenes.get(Math.min(scene, scenes.size() - 1))), "nodes"));
        } else {
            List<Integer> r = new ArrayList<>();
            for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).parent < 0) r.add(i);
            roots = r.stream().mapToInt(Integer::intValue).toArray();
        }
        json = null;
        buffers.clear();
    }

    private void readImages() {
        for (Object o : list(json, "images")) {
            Map<String, Object> m = Json.asObject(o);
            String name = str(m, "name", "");
            String mime = str(m, "mimeType", "image/png");
            byte[] data = new byte[0];
            Path file = null;
            int view = num(m, "bufferView", -1);
            if (view >= 0) {
                ByteBuffer v = view(view);
                data = new byte[v.remaining()];
                v.get(data);
            } else {
                String uri = str(m, "uri", "");
                if (uri.startsWith("data:")) {
                    data = Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1));
                } else {
                    file = dir.resolve(java.net.URLDecoder.decode(uri, StandardCharsets.UTF_8)).toAbsolutePath()
                            .normalize();
                }
            }
            images.add(new Image(name, mime, data, file));
        }
    }

    private void readMaterials() {
        for (Object o : list(json, "materials")) {
            Map<String, Object> m = Json.asObject(o);
            Material mat = new Material();
            mat.name = str(m, "name", "");
            Map<String, Object> pbr = obj(m, "pbrMetallicRoughness");
            if (pbr != null) {
                mat.baseColor = floats(pbr.get("baseColorFactor"), mat.baseColor);
                mat.baseColorTexture = texIndex(pbr, "baseColorTexture");
                mat.metallic = (float) dbl(pbr.get("metallicFactor"), 1);
                mat.roughness = (float) dbl(pbr.get("roughnessFactor"), 1);
                mat.metallicRoughnessTexture = texIndex(pbr, "metallicRoughnessTexture");
            }
            mat.normalTexture = texIndex(m, "normalTexture");
            Map<String, Object> nt = obj(m, "normalTexture");
            if (nt != null) mat.normalScale = (float) dbl(nt.get("scale"), 1);
            mat.emissive = floats(m.get("emissiveFactor"), mat.emissive);
            mat.emissiveTexture = texIndex(m, "emissiveTexture");
            Map<String, Object> ext = obj(m, "extensions");
            if (ext != null && obj(ext, "KHR_materials_emissive_strength") != null) {
                mat.emissiveStrength = (float) dbl(obj(ext, "KHR_materials_emissive_strength")
                        .get("emissiveStrength"), 1);
            }
            mat.alphaMode = str(m, "alphaMode", "OPAQUE");
            mat.alphaCutoff = (float) dbl(m.get("alphaCutoff"), 0.5);
            mat.doubleSided = Boolean.TRUE.equals(m.get("doubleSided"));
            mat.extras = extras(m);
            materials.add(mat);
        }
    }

    private void readMeshes() {
        for (Object o : list(json, "meshes")) {
            Map<String, Object> m = Json.asObject(o);
            Mesh mesh = new Mesh();
            mesh.name = str(m, "name", "");
            for (Object po : list(m, "primitives")) {
                Map<String, Object> p = Json.asObject(po);
                if (num(p, "mode", 4) != 4) continue;           // triangles only
                Map<String, Object> at = obj(p, "attributes");
                if (at == null || !at.containsKey("POSITION")) continue;
                Primitive prim = new Primitive();
                prim.positions = floats(num(at, "POSITION", -1));
                prim.vertexCount = prim.positions.length / 3;
                if (at.containsKey("NORMAL")) prim.normals = floats(num(at, "NORMAL", -1));
                if (at.containsKey("TEXCOORD_0")) prim.uvs = floats(num(at, "TEXCOORD_0", -1));
                if (at.containsKey("COLOR_0")) {
                    int acc = num(at, "COLOR_0", -1);
                    float[] c = floats(acc);
                    if (type(acc) == 3) {           // RGB: make it RGBA
                        float[] rgba = new float[prim.vertexCount * 4];
                        for (int i = 0; i < prim.vertexCount; i++) {
                            rgba[i * 4] = c[i * 3];
                            rgba[i * 4 + 1] = c[i * 3 + 1];
                            rgba[i * 4 + 2] = c[i * 3 + 2];
                            rgba[i * 4 + 3] = 1;
                        }
                        c = rgba;
                    }
                    prim.colors = c;
                }
                if (at.containsKey("JOINTS_0") && at.containsKey("WEIGHTS_0")) {
                    prim.joints = ints(num(at, "JOINTS_0", -1));
                    prim.weights = floats(num(at, "WEIGHTS_0", -1));
                }
                if (at.containsKey("_CAGE") && at.containsKey("_HOLD")) {
                    prim.cage = ints(num(at, "_CAGE", -1));
                    prim.hold = floats(num(at, "_HOLD", -1));
                }
                if (at.containsKey("_OPEN")) prim.open = floats(num(at, "_OPEN", -1));
                if (at.containsKey("_LID") && at.containsKey("_SHUT")) {
                    prim.lid = ints(num(at, "_LID", -1));
                    prim.shut = floats(num(at, "_SHUT", -1));
                }
                int ind = num(p, "indices", -1);
                if (ind >= 0) {
                    prim.indices = ints(ind);
                } else {
                    prim.indices = new int[prim.vertexCount];
                    for (int i = 0; i < prim.vertexCount; i++) prim.indices[i] = i;
                }
                prim.material = num(p, "material", -1);
                List<Object> targets = list(p, "targets");
                prim.targetPositions = new float[targets.size()][];
                prim.targetNormals = new float[targets.size()][];
                for (int t = 0; t < targets.size(); t++) {
                    Map<String, Object> tg = Json.asObject(targets.get(t));
                    prim.targetPositions[t] = tg.containsKey("POSITION") ? floats(num(tg, "POSITION", -1))
                            : new float[prim.vertexCount * 3];
                    prim.targetNormals[t] = tg.containsKey("NORMAL") ? floats(num(tg, "NORMAL", -1)) : null;
                }
                mesh.primitives.add(prim);
            }
            Object names = extras(m).get("targetNames");
            if (names instanceof List<?> l) {
                List<String> out = new ArrayList<>();
                for (Object n : l) out.add(String.valueOf(n));
                mesh.targetNames = List.copyOf(out);
            }
            meshes.add(mesh);
        }
    }

    private void readNodes() {
        List<Object> list = list(json, "nodes");
        for (Object o : list) {
            Map<String, Object> m = Json.asObject(o);
            Node n = new Node();
            n.name = str(m, "name", "");
            n.children = ints(list(m, "children"));
            if (m.containsKey("matrix")) {
                float[] mat = floats(m.get("matrix"), M4.identity());
                M4.decompose(mat, n.t, n.r, n.s);
            } else {
                n.t = floats(m.get("translation"), n.t);
                n.r = floats(m.get("rotation"), n.r);
                n.s = floats(m.get("scale"), n.s);
            }
            n.mesh = num(m, "mesh", -1);
            n.skin = num(m, "skin", -1);
            Map<String, Object> ext = obj(m, "extensions");
            if (ext != null && obj(ext, "KHR_lights_punctual") != null) {
                n.light = num(obj(ext, "KHR_lights_punctual"), "light", -1);
            }
            n.extras = extras(m);
            n.under = metres(n.extras.get("under"));
            n.over = metres(n.extras.get("over"));
            nodes.add(n);
        }
        for (int i = 0; i < nodes.size(); i++) for (int c : nodes.get(i).children) nodes.get(c).parent = i;
    }

    /** The numbers of an accessor, tenths of a millimetre each, as metres. */
    private float[] metres(Object accessor) {
        if (!(accessor instanceof Number i)) return null;
        float[] a = floats(i.intValue());
        for (int k = 0; k < a.length; k++) a[k] *= 1e-4f;
        return a;
    }

    private void readSkins() {
        for (Object o : list(json, "skins")) {
            Map<String, Object> m = Json.asObject(o);
            Skin s = new Skin();
            s.name = str(m, "name", "");
            s.joints = ints(list(m, "joints"));
            int ibm = num(m, "inverseBindMatrices", -1);
            if (ibm >= 0) {
                s.inverseBind = floats(ibm);
            } else {
                s.inverseBind = new float[s.joints.length * 16];
                for (int j = 0; j < s.joints.length; j++) M4.identity(s.inverseBind, j * 16);
            }
            skins.add(s);
        }
    }

    private void readAnimations() {
        for (Object o : list(json, "animations")) {
            Map<String, Object> m = Json.asObject(o);
            Animation a = new Animation();
            a.name = str(m, "name", "");
            a.extras = extras(m);
            List<Object> samplers = list(m, "samplers");
            for (Object co : list(m, "channels")) {
                Map<String, Object> c = Json.asObject(co);
                Map<String, Object> target = obj(c, "target");
                if (target == null || !target.containsKey("node")) continue;
                String path = str(target, "path", "");
                if (!path.equals("translation") && !path.equals("rotation") && !path.equals("scale") && !path.equals("weights")) continue;
                Map<String, Object> s = Json.asObject(samplers.get(num(c, "sampler", 0)));
                Channel ch = new Channel();
                ch.node = num(target, "node", -1);
                ch.path = path;
                ch.times = floats(num(s, "input", -1));
                ch.values = floats(num(s, "output", -1));
                ch.interpolation = str(s, "interpolation", "LINEAR");
                if (ch.times.length > 0) a.duration = Math.max(a.duration, ch.times[ch.times.length - 1]);
                a.channels.add(ch);
            }
            animations.add(a);
        }
    }

    private void readLights() {
        Map<String, Object> ext = obj(json, "extensions");
        if (ext == null || obj(ext, "KHR_lights_punctual") == null) return;
        for (Object o : list(obj(ext, "KHR_lights_punctual"), "lights")) {
            Map<String, Object> m = Json.asObject(o);
            Light l = new Light();
            l.name = str(m, "name", "");
            l.type = str(m, "type", "point");
            l.color = floats(m.get("color"), l.color);
            l.intensity = (float) dbl(m.get("intensity"), 1);
            l.range = (float) dbl(m.get("range"), 0);
            Map<String, Object> spot = obj(m, "spot");
            if (spot != null) {
                l.innerCone = (float) dbl(spot.get("innerConeAngle"), 0);
                l.outerCone = (float) dbl(spot.get("outerConeAngle"), Math.PI / 4);
            }
            lights.add(l);
        }
    }

    // ------------------------------------------------------------------ accessors

    private ByteBuffer view(int index) {
        Map<String, Object> v = Json.asObject(list(json, "bufferViews").get(index));
        ByteBuffer buf = buffers.get(num(v, "buffer", 0));
        int off = num(v, "byteOffset", 0), len = num(v, "byteLength", 0);
        return buf.duplicate().position(off).limit(off + len).slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    private int type(int accessor) {
        return components(str(Json.asObject(list(json, "accessors").get(accessor)), "type", "SCALAR"));
    }

    private static int components(String type) {
        return switch (type) {
            case "SCALAR" -> 1;
            case "VEC2" -> 2;
            case "VEC3" -> 3;
            case "VEC4", "MAT2" -> 4;
            case "MAT3" -> 9;
            case "MAT4" -> 16;
            default -> throw new IllegalArgumentException("an accessor of type " + type);
        };
    }

    private static int bytes(int componentType) {
        return switch (componentType) {
            case 5120, 5121 -> 1;
            case 5122, 5123 -> 2;
            case 5125, 5126 -> 4;
            default -> throw new IllegalArgumentException("a component type of " + componentType);
        };
    }

    /** The accessor's values as floats (normalised integers scaled to 0..1 or -1..1). */
    private float[] floats(int accessor) {
        Map<String, Object> a = Json.asObject(list(json, "accessors").get(accessor));
        int count = num(a, "count", 0), n = components(str(a, "type", "SCALAR"));
        int ct = num(a, "componentType", 5126);
        boolean norm = Boolean.TRUE.equals(a.get("normalized"));
        float[] out = new float[count * n];
        int viewIndex = num(a, "bufferView", -1);
        if (viewIndex >= 0) {                   // (none: all zeros, unless sparse values go over them)
            ByteBuffer v = view(viewIndex);
            int stride = num(Json.asObject(list(json, "bufferViews").get(viewIndex)), "byteStride", 0);
            if (stride == 0) stride = bytes(ct) * n;
            int base = num(a, "byteOffset", 0);
            for (int i = 0; i < count; i++) {
                for (int c = 0; c < n; c++) out[i * n + c] = value(v, base + i * stride + c * bytes(ct), ct, norm);
            }
        }
        // only some elements stored (Blender writes shape keys so): those, over the rest
        Map<String, Object> sparse = obj(a, "sparse");
        if (sparse != null) {
            int k = num(sparse, "count", 0);
            Map<String, Object> si = obj(sparse, "indices"), sv = obj(sparse, "values");
            ByteBuffer iv = view(num(si, "bufferView", -1)), vv = view(num(sv, "bufferView", -1));
            int ib = num(si, "byteOffset", 0), it = num(si, "componentType", 5125), vb = num(sv, "byteOffset", 0);
            for (int j = 0; j < k; j++) {
                int p = ib + j * bytes(it);
                int at = switch (it) {
                    case 5121 -> iv.get(p) & 0xFF;
                    case 5123 -> iv.getShort(p) & 0xFFFF;
                    default -> iv.getInt(p);
                };
                for (int c = 0; c < n && at < count; c++) {
                    out[at * n + c] = value(vv, vb + (j * n + c) * bytes(ct), ct, norm);
                }
            }
        }
        return out;
    }

    private static float value(ByteBuffer v, int p, int ct, boolean norm) {
        return switch (ct) {
            case 5126 -> v.getFloat(p);
            case 5121 -> norm ? (v.get(p) & 0xFF) / 255f : (v.get(p) & 0xFF);
            case 5120 -> norm ? Math.max(v.get(p) / 127f, -1f) : v.get(p);
            case 5123 -> norm ? (v.getShort(p) & 0xFFFF) / 65535f : (v.getShort(p) & 0xFFFF);
            case 5122 -> norm ? Math.max(v.getShort(p) / 32767f, -1f) : v.getShort(p);
            case 5125 -> (float) (v.getInt(p) & 0xFFFFFFFFL);
            default -> 0;
        };
    }

    private int[] ints(int accessor) {
        Map<String, Object> a = Json.asObject(list(json, "accessors").get(accessor));
        int count = num(a, "count", 0), n = components(str(a, "type", "SCALAR"));
        int ct = num(a, "componentType", 5125);
        int[] out = new int[count * n];
        int viewIndex = num(a, "bufferView", -1);
        if (viewIndex < 0) return out;
        ByteBuffer v = view(viewIndex);
        int stride = num(Json.asObject(list(json, "bufferViews").get(viewIndex)), "byteStride", 0);
        int size = bytes(ct), elem = size * n;
        if (stride == 0) stride = elem;
        int base = num(a, "byteOffset", 0);
        for (int i = 0; i < count; i++) {
            int at = base + i * stride;
            for (int c = 0; c < n; c++) {
                int p = at + c * size;
                out[i * n + c] = switch (ct) {
                    case 5121 -> v.get(p) & 0xFF;
                    case 5120 -> v.get(p);
                    case 5123 -> v.getShort(p) & 0xFFFF;
                    case 5122 -> v.getShort(p);
                    case 5125 -> v.getInt(p);
                    case 5126 -> (int) v.getFloat(p);
                    default -> 0;
                };
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ JSON helpers

    private static List<Object> list(Map<String, Object> m, String key) {
        Object o = m == null ? null : m.get(key);
        return o instanceof List<?> ? Json.asArray(o) : List.of();
    }

    private static Map<String, Object> obj(Map<String, Object> m, String key) {
        Object o = m == null ? null : m.get(key);
        return o instanceof Map<?, ?> ? Json.asObject(o) : null;
    }

    private static String str(Map<String, Object> m, String key, String fallback) {
        Object o = m.get(key);
        return o instanceof String s ? s : fallback;
    }

    private static int num(Map<String, Object> m, String key, int fallback) {
        Object o = m.get(key);
        return o instanceof Number n ? n.intValue() : fallback;
    }

    private static double dbl(Object o, double fallback) {
        return o instanceof Number n ? n.doubleValue() : fallback;
    }

    private static int[] ints(List<Object> l) {
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = ((Number) l.get(i)).intValue();
        return out;
    }

    private static float[] floats(Object o, float[] fallback) {
        if (!(o instanceof List<?> l)) return fallback.clone();
        float[] out = new float[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = ((Number) l.get(i)).floatValue();
        return out;
    }

    private static int texIndex(Map<String, Object> m, String key) {
        Map<String, Object> t = obj(m, key);
        return t == null ? -1 : num(t, "index", -1);
    }

    private static Map<String, Object> extras(Map<String, Object> m) {
        Map<String, Object> e = obj(m, "extras");
        return e == null ? Map.of() : e;
    }

    // ------------------------------------------------------------------ asking

    /** The index of the node named {@code name}, or -1. */
    public int node(String name) {
        for (int i = 0; i < nodes.size(); i++) if (nodes.get(i).name.equals(name)) return i;
        return -1;
    }

    /** Node {@code i}'s matrix in the scene (its parents' applied). */
    public float[] worldMatrix(int i) {
        Node n = nodes.get(i);
        float[] local = M4.fromTRS(n.t, n.r, n.s);
        return n.parent < 0 ? local : M4.mul(worldMatrix(n.parent), local);
    }

    public Animation animation(String name) {
        for (Animation a : animations) if (a.name.equals(name)) return a;
        return null;
    }
}
