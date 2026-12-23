package com.larsons.game.g3d.world;

import org.lwjgl.opengl.GL;
import org.lwjgl.stb.STBDXT;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL33C.*;

/**
 * A surface's three pictures - its colour, the way its bumps face, and how rough, high and metallic it is - with all
 * their smaller copies, packed the way graphics cards keep textures (four to eight times smaller than plain pixels, so
 * twenty surfaces fit where three would).
 *
 * <p>In two halves, as a {@link com.larsons.game.g3d.Model} is: {@link #read} decodes and packs, the slow part, on any
 * thread and as many as there are; {@link #upload} puts it on the card, on the window's thread. The smaller copies are
 * made with care for what they stand for: colours are averaged as light, and where bumps are averaged away the
 * surface keeps in mind how bumpy it was, so that far stone neither glitters nor loses its sheen.
 */
public final class Pictures implements AutoCloseable {

    /** One picture and its smaller copies, ready to go on the card. */
    private record Packed(int width, int height, int format, boolean packed, List<ByteBuffer> levels) {
        long bytes() {
            long n = 0;
            for (ByteBuffer b : levels) n += b.capacity();
            return n;
        }
    }

    private static final int DXT1_SRGB = 0x8C4C, DXT5 = 0x83F3;           // (EXT_texture_sRGB, EXT_texture_compression_s3tc)

    public final String name;
    /** Its colour on the whole, as light: what it gives back of the light that falls on it. */
    public final float[] mean;
    private Packed[] read;
    /** On the card: the colour, the bumps (x and y), and metal, height, unevenness and (alpha) roughness. */
    int colour, bumps, rough;
    private final long bytes;

    /** Whether this card reads packed textures (every desktop one has for twenty years). */
    static boolean packs() {
        var c = GL.getCapabilities();
        return c.GL_EXT_texture_compression_s3tc && (c.GL_EXT_texture_sRGB || c.OpenGL21);
    }

    /**
     * Read surface {@code key} from {@code folder} ({@code <key>_colour.jpg}, {@code _normal.jpg}, {@code _rough.jpg}).
     * {@code halvings}: how many times to halve it first, for a card with less memory; {@code pack}: {@link #packs}.
     */
    public static Pictures read(Path folder, String key, int halvings, boolean pack) throws IOException {
        Px c = decode(folder.resolve(key + "_colour.jpg")), n = decode(folder.resolve(key + "_normal.jpg")),
                r = decode(folder.resolve(key + "_rough.jpg"));
        for (int i = 0; i < halvings && c.w > 256; i++) c = halfColour(c);
        for (int i = 0; i < halvings && n.w > 256; i++) {
            Px[] h = halfShape(n, r);
            n = h[0];
            r = h[1];
        }
        List<ByteBuffer> cs = new ArrayList<>(), ns = new ArrayList<>(), rs = new ArrayList<>();
        int cw = c.w, ch = c.h, nw = n.w, nh = n.h;
        float[] mean;
        while (true) {
            cs.add(pack ? blocks(c, 0) : plain(c));
            if (c.w == 1 && c.h == 1) break;
            c = halfColour(c);
        }
        mean = new float[]{LIGHT[c.p[0] & 255], LIGHT[c.p[1] & 255], LIGHT[c.p[2] & 255]};
        while (true) {
            ns.add(pack ? blocks(n, 1) : plain(n));
            Px m = made(n, r);
            rs.add(pack ? blocks(m, 2) : plain(m));
            if (n.w == 1 && n.h == 1) break;
            Px[] h = halfShape(n, r);
            n = h[0];
            r = h[1];
        }
        return new Pictures(key, mean, new Packed(cw, ch, pack ? DXT1_SRGB : GL_SRGB8_ALPHA8, pack, cs),
                new Packed(nw, nh, pack ? GL_COMPRESSED_RG_RGTC2 : GL_RG8, pack, ns),
                new Packed(nw, nh, pack ? DXT5 : GL_RGBA8, pack, rs));
    }

    private Pictures(String name, float[] mean, Packed... read) {
        this.name = name;
        this.mean = mean;
        this.read = read;
        long n = 0;
        for (Packed p : read) n += p.bytes();
        bytes = n;
    }

    /** What it takes on the card, bytes. */
    public long bytes() {
        return bytes;
    }

    /** Whether it has been read and is not on the card yet. */
    boolean waits() {
        return read != null;
    }

    /** Put it on the card (the window's thread), smoothed at a slant up to {@code slant} times. */
    public void upload(int slant) {
        if (read == null) return;
        colour = upload(read[0], slant);
        bumps = upload(read[1], slant);
        rough = upload(read[2], 1);             // (whole: how uneven the bumps are over all of a slanting pixel)
        read = null;
    }

    private static int upload(Packed p, int slant) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        int w = p.width, h = p.height;
        for (int i = 0; i < p.levels.size(); i++) {
            ByteBuffer b = p.levels.get(i);
            if (p.packed) glCompressedTexImage2D(GL_TEXTURE_2D, i, p.format, w, h, 0, b);
            else glTexImage2D(GL_TEXTURE_2D, i, p.format, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
            MemoryUtil.memFree(b);
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, p.levels.size() - 1);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        slant(slant);
        glBindTexture(GL_TEXTURE_2D, 0);
        return id;
    }

    /** Smooth the texture bound at a slant, up to so many times. */
    private static void slant(int times) {
        if (!GL.getCapabilities().GL_EXT_texture_filter_anisotropic) return;
        glTexParameterf(GL_TEXTURE_2D, 0x84FE, Math.min(Math.max(1, times), glGetFloat(0x84FF)));
    }

    /** Use only what is left of it halved {@code halvings} times, smoothed at a slant up to {@code slant} times (the window's thread). */
    void show(int halvings, int slant) {
        for (int t : new int[]{colour, bumps, rough}) {
            if (t == 0) continue;
            glBindTexture(GL_TEXTURE_2D, t);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, Math.max(0, halvings));
            slant(t == rough ? 1 : slant);
        }
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    @Override
    public void close() {
        if (read != null) for (Packed p : read) for (ByteBuffer b : p.levels) MemoryUtil.memFree(b);
        read = null;
        for (int t : new int[]{colour, bumps, rough}) if (t != 0) glDeleteTextures(t);
        colour = bumps = rough = 0;
    }

    // ------------------------------------------------------------------ pixels

    /** Pixels, four bytes each. */
    private record Px(int w, int h, byte[] p) {}

    /** A colour byte as light, 0 to 1; and light back to a colour byte. */
    private static final float[] LIGHT = new float[256];
    private static final byte[] COLOUR = new byte[4097];

    static {
        for (int i = 0; i < 256; i++) {
            double v = i / 255.0;
            LIGHT[i] = (float) (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        for (int i = 0; i <= 4096; i++) {
            double v = i / 4096.0;
            COLOUR[i] = (byte) Math.round(255 * (v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055));
        }
    }

    private static Px decode(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        ByteBuffer src = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            src.put(bytes).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
            ByteBuffer px = STBImage.stbi_load_from_memory(src, w, h, c, 4);
            if (px == null) throw new IOException("cannot read " + file + ": " + STBImage.stbi_failure_reason());
            byte[] p = new byte[w.get(0) * h.get(0) * 4];
            px.get(0, p);                       // (by place: what is freed is where the buffer stands)
            STBImage.stbi_image_free(px);
            return new Px(w.get(0), h.get(0), p);
        } finally {
            MemoryUtil.memFree(src);
        }
    }

    /** Half the size, colours averaged as light. */
    private static Px halfColour(Px a) {
        int w = Math.max(1, a.w / 2), h = Math.max(1, a.h / 2);
        byte[] out = new byte[w * h * 4], p = a.p;
        int sx = a.w > 1 ? 4 : 0, sy = a.h > 1 ? a.w * 4 : 0;
        rows(h, y -> {
            for (int x = 0; x < w; x++) {
                int o = (Math.min(y * 2, a.h - 1) * a.w + Math.min(x * 2, a.w - 1)) * 4, q = (y * w + x) * 4;
                for (int c = 0; c < 3; c++) {
                    float l = LIGHT[p[o + c] & 255] + LIGHT[p[o + sx + c] & 255] + LIGHT[p[o + sy + c] & 255]
                            + LIGHT[p[o + sx + sy + c] & 255];
                    out[q + c] = COLOUR[(int) (l * 1024 + 0.5f)];
                }
                out[q + 3] = -1;
            }
        });
        return new Px(w, h, out);
    }

    /**
     * Half the size: the ways the bumps face averaged. How long that mean is, in blue, says how unlike each other they
     * were, all the way down: what {@link #bumpy} makes of it spreads the shine that they would have scattered.
     */
    private static Px[] halfShape(Px n, Px r) {
        int w = Math.max(1, n.w / 2), h = Math.max(1, n.h / 2);
        byte[] on = new byte[w * h * 4], or = new byte[w * h * 4];
        int sx = n.w > 1 ? 4 : 0, sy = n.h > 1 ? n.w * 4 : 0;
        int[] at = {0, sx, sy, sx + sy};
        rows(h, y -> {
            for (int x = 0; x < w; x++) {
                int o = (Math.min(y * 2, n.h - 1) * n.w + Math.min(x * 2, n.w - 1)) * 4, q = (y * w + x) * 4;
                float vx = 0, vy = 0, vz = 0, high = 0, metal = 0, a2 = 0;
                for (int k : at) {
                    float ax = (n.p[o + k] & 255) / 127.5f - 1, ay = (n.p[o + k + 1] & 255) / 127.5f - 1, l = (n.p[o + k + 2] & 255) / 255f;
                    vx += ax * l;
                    vy += ay * l;
                    vz += (float) Math.sqrt(Math.max(0, 1 - ax * ax - ay * ay)) * l;
                    float ro = (r.p[o + k] & 255) / 255f;
                    a2 += ro * ro * ro * ro;
                    high += r.p[o + k + 1] & 255;
                    metal += r.p[o + k + 2] & 255;
                }
                float l = Math.max(1e-6f, (float) Math.sqrt(vx * vx + vy * vy + vz * vz));
                on[q] = (byte) Math.round((vx / l + 1) * 127.5f);
                on[q + 1] = (byte) Math.round((vy / l + 1) * 127.5f);
                on[q + 2] = (byte) Math.round(Math.min(1, l / 4) * 255);
                on[q + 3] = -1;
                or[q] = (byte) Math.round(Math.sqrt(Math.sqrt(a2 / 4)) * 255);
                or[q + 1] = (byte) Math.round(high / 4);
                or[q + 2] = (byte) Math.round(metal / 4);
                or[q + 3] = -1;
            }
        });
        return new Px[]{new Px(w, h, on), new Px(w, h, or)};
    }

    /**
     * Metal, height, how bumpy a pixel is within itself, and roughness, as the shaders read them; the last two alike:
     * the fourth root of the width of the shine, squared.
     */
    private static Px made(Px n, Px r) {
        byte[] out = new byte[n.p.length];
        rows(n.h, y -> {
            for (int o = y * n.w * 4; o < (y + 1) * n.w * 4; o += 4) {
                out[o] = r.p[o + 2];
                out[o + 1] = r.p[o + 1];
                out[o + 2] = BUMPY[n.p[o + 2] & 255];
                out[o + 3] = r.p[o];
            }
        });
        return new Px(n.w, n.h, out);
    }

    /** How bumpy, out of how long the mean way is. */
    private static final byte[] BUMPY = new byte[256];

    static {
        for (int i = 0; i < 256; i++) {
            double l = Math.max(0.3, i / 255.0);
            BUMPY[i] = (byte) Math.round(255 * Math.pow(Math.min(1, 2 * (1 - l) / l), 0.25));
        }
    }

    private static void rows(int n, java.util.function.IntConsumer each) {
        if (n < 64) for (int i = 0; i < n; i++) each.accept(i);
        else IntStream.range(0, n).parallel().forEach(each);
    }

    /** Packed in blocks of 4 x 4: {@code kind} 0 colour (DXT1), 1 two channels (BC5), 2 what {@link #made} makes (DXT5). */
    private static ByteBuffer blocks(Px a, int kind) {
        int bw = Math.max(1, (a.w + 3) / 4), bh = Math.max(1, (a.h + 3) / 4), size = kind == 0 ? 8 : 16;
        ByteBuffer out = MemoryUtil.memAlloc(bw * bh * size);
        long to = MemoryUtil.memAddress(out);
        rows(bh, by -> {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                ByteBuffer in = stack.malloc(16, 64);
                long at = MemoryUtil.memAddress(in);
                for (int bx = 0; bx < bw; bx++) {
                    for (int k = 0; k < 16; k++) {
                        int x = Math.min(a.w - 1, bx * 4 + (k & 3)), y = Math.min(a.h - 1, by * 4 + (k >> 2));
                        int o = (y * a.w + x) * 4;
                        if (kind == 1) {
                            in.put(k * 2, a.p[o]).put(k * 2 + 1, a.p[o + 1]);
                        } else {
                            in.put(k * 4, a.p[o]).put(k * 4 + 1, a.p[o + 1]).put(k * 4 + 2, a.p[o + 2]).put(k * 4 + 3, kind == 0 ? (byte) -1 : a.p[o + 3]);
                        }
                    }
                    long block = to + (long) (by * bw + bx) * size;
                    if (kind == 1) STBDXT.nstb_compress_bc5_block(block, at);
                    else STBDXT.nstb_compress_dxt_block(block, at, kind == 2 ? 1 : 0, STBDXT.STB_DXT_NORMAL);
                }
            }
        });
        return out;
    }

    /** Not packed: the same channels in the same places, as plain pixels. */
    private static ByteBuffer plain(Px a) {
        ByteBuffer out = MemoryUtil.memAlloc(a.p.length);
        out.put(a.p).flip();
        return out;
    }
}
