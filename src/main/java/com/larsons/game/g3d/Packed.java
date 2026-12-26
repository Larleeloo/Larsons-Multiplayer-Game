package com.larsons.game.g3d;

import org.lwjgl.opengl.GL;
import org.lwjgl.stb.STBDXT;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.List;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL33C.*;

/**
 * One picture and its smaller copies, packed the way graphics cards keep textures - four to eight times smaller than plain pixels - and ready to go on the
 * card; and what it takes to make one. The smaller copies are made with care for what they stand for: colours are averaged as light, and where bumps are
 * averaged away what is left keeps in mind how bumpy it was.
 *
 * <p>Making them is the slow part, and can be done on any thread; {@link #upload} is for the window's.
 *
 * @param format how the card keeps it; {@code packed}: in blocks, else as plain pixels
 */
public record Packed(int width, int height, int format, boolean packed, List<ByteBuffer> levels) {

    /** (EXT_texture_sRGB, EXT_texture_compression_s3tc.) */
    public static final int DXT1_SRGB = 0x8C4C, DXT5_SRGB = 0x8C4F, DXT1 = 0x83F0, DXT5 = 0x83F3;

    /** Whether this card reads packed textures (every desktop one has for twenty years). */
    public static boolean packs() {
        var c = GL.getCapabilities();
        return c.GL_EXT_texture_compression_s3tc && (c.GL_EXT_texture_sRGB || c.OpenGL21);
    }

    /** What it takes on the card, bytes. */
    public long bytes() {
        long n = 0;
        for (ByteBuffer b : levels) n += b.capacity();
        return n;
    }

    /** Put it on the card (the window's thread), smoothed at a slant up to {@code slant} times, and let go of what was read. It is left bound. */
    public int upload(int slant) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, id);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        int w = width, h = height;
        for (int i = 0; i < levels.size(); i++) {
            ByteBuffer b = levels.get(i);
            if (packed) glCompressedTexImage2D(GL_TEXTURE_2D, i, format, w, h, 0, b);
            else glTexImage2D(GL_TEXTURE_2D, i, format, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, b);
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
        }
        free();
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, levels.size() - 1);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        slant(slant);
        return id;
    }

    /** Smooth the texture bound at a slant, up to so many times. */
    public static void slant(int times) {
        if (!GL.getCapabilities().GL_EXT_texture_filter_anisotropic) return;
        glTexParameterf(GL_TEXTURE_2D, 0x84FE, Math.min(Math.max(1, times), glGetFloat(0x84FF)));
    }

    /** It is not needed after all, or no more. */
    public void free() {
        for (ByteBuffer b : levels) MemoryUtil.memFree(b);
    }

    // ------------------------------------------------------------------ pixels

    /** Pixels, four bytes each. */
    public record Px(int w, int h, byte[] p) {}

    /** A colour byte as light, 0 to 1; and light back to a colour byte. */
    public static final float[] LIGHT = new float[256];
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

    /** A PNG's or a JPEG's pixels ({@code name}: for what is said if they cannot be read). */
    public static Px decode(String name, byte[] bytes) throws IOException {
        ByteBuffer src = MemoryUtil.memAlloc(bytes.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            src.put(bytes).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), c = stack.mallocInt(1);
            ByteBuffer px = STBImage.stbi_load_from_memory(src, w, h, c, 4);
            if (px == null) throw new IOException("cannot read " + name + ": " + STBImage.stbi_failure_reason());
            byte[] p = new byte[w.get(0) * h.get(0) * 4];
            px.get(0, p);                       // (by place: what is freed is where the buffer stands)
            STBImage.stbi_image_free(px);
            return new Px(w.get(0), h.get(0), p);
        } finally {
            MemoryUtil.memFree(src);
        }
    }

    /** Half the size, colours averaged as light, and how much of each there is just so. */
    public static Px halfColour(Px a) {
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
                out[q + 3] = (byte) ((p[o + 3] & 255) + (p[o + sx + 3] & 255) + (p[o + sy + 3] & 255) + (p[o + sx + sy + 3] & 255) + 2 >> 2);
            }
        });
        return new Px(w, h, out);
    }

    /**
     * Half the size: the ways the bumps face averaged. How long that mean is, in blue, says how unlike each other they
     * were, all the way down: what is made of it spreads the shine that they would have scattered. {@code r}: how rough it is, and two more things that are just averaged.
     */
    public static Px[] halfShape(Px n, Px r) {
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

    /** Each of {@code n} rows, several at once if that is worth it. */
    public static void rows(int n, java.util.function.IntConsumer each) {
        if (n < 64) for (int i = 0; i < n; i++) each.accept(i);
        else IntStream.range(0, n).parallel().forEach(each);
    }

    /** Packed in blocks of 4 x 4: {@code kind} 0 three channels (DXT1), 1 two channels (BC5), 2 four of them, the last one better than the others (DXT5). */
    public static ByteBuffer blocks(Px a, int kind) {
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
    public static ByteBuffer plain(Px a) {
        ByteBuffer out = MemoryUtil.memAlloc(a.p.length);
        out.put(a.p).flip();
        return out;
    }
}
