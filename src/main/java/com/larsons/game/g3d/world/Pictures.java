package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Packed;
import com.larsons.game.g3d.Packed.Px;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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

    public final String name;
    /** Its colour on the whole, as light: what it gives back of the light that falls on it. */
    public final float[] mean;
    private Packed[] read;
    /** On the card: the colour, the bumps (x and y), and metal, height, unevenness and (alpha) roughness. */
    int colour, bumps, rough;
    private final long bytes;

    /**
     * Read surface {@code key} from {@code folder} ({@code <key>_colour.jpg}, {@code _normal.jpg}, {@code _rough.jpg}).
     * {@code halvings}: how many times to halve it first, for a card with less memory; {@code pack}: {@link Packed#packs}.
     */
    public static Pictures read(Path folder, String key, int halvings, boolean pack) throws IOException {
        Px c = decode(folder, key + "_colour.jpg"), n = decode(folder, key + "_normal.jpg"),
                r = decode(folder, key + "_rough.jpg");
        for (int i = 0; i < halvings && c.w() > 256; i++) c = Packed.halfColour(c);
        for (int i = 0; i < halvings && n.w() > 256; i++) {
            Px[] h = Packed.halfShape(n, r);
            n = h[0];
            r = h[1];
        }
        List<ByteBuffer> cs = new ArrayList<>(), ns = new ArrayList<>(), rs = new ArrayList<>();
        int cw = c.w(), ch = c.h(), nw = n.w(), nh = n.h();
        float[] mean;
        while (true) {
            cs.add(pack ? Packed.blocks(c, 0) : Packed.plain(c));
            if (c.w() == 1 && c.h() == 1) break;
            c = Packed.halfColour(c);
        }
        mean = new float[]{Packed.LIGHT[c.p()[0] & 255], Packed.LIGHT[c.p()[1] & 255], Packed.LIGHT[c.p()[2] & 255]};
        while (true) {
            ns.add(pack ? Packed.blocks(n, 1) : Packed.plain(n));
            Px m = made(n, r);
            rs.add(pack ? Packed.blocks(m, 2) : Packed.plain(m));
            if (n.w() == 1 && n.h() == 1) break;
            Px[] h = Packed.halfShape(n, r);
            n = h[0];
            r = h[1];
        }
        return new Pictures(key, mean, new Packed(cw, ch, pack ? Packed.DXT1_SRGB : GL_SRGB8_ALPHA8, pack, cs),
                new Packed(nw, nh, pack ? GL_COMPRESSED_RG_RGTC2 : GL_RG8, pack, ns),
                new Packed(nw, nh, pack ? Packed.DXT5 : GL_RGBA8, pack, rs));
    }

    private static Px decode(Path folder, String file) throws IOException {
        return Packed.decode(folder.resolve(file).toString(), Files.readAllBytes(folder.resolve(file)));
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
        colour = read[0].upload(slant);
        bumps = read[1].upload(slant);
        rough = read[2].upload(1);              // (whole: how uneven the bumps are over all of a slanting pixel)
        glBindTexture(GL_TEXTURE_2D, 0);
        read = null;
    }

    /** Use only what is left of it halved {@code halvings} times, smoothed at a slant up to {@code slant} times (the window's thread). */
    void show(int halvings, int slant) {
        for (int t : new int[]{colour, bumps, rough}) {
            if (t == 0) continue;
            glBindTexture(GL_TEXTURE_2D, t);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, Math.max(0, halvings));
            Packed.slant(t == rough ? 1 : slant);
        }
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    @Override
    public void close() {
        if (read != null) for (Packed p : read) p.free();
        read = null;
        for (int t : new int[]{colour, bumps, rough}) if (t != 0) glDeleteTextures(t);
        colour = bumps = rough = 0;
    }

    // ------------------------------------------------------------------ what the shaders read

    /**
     * Metal, height, how bumpy a pixel is within itself, and roughness, as the shaders read them; the last two alike:
     * the fourth root of the width of the shine, squared.
     */
    private static Px made(Px n, Px r) {
        byte[] out = new byte[n.p().length];
        Packed.rows(n.h(), y -> {
            for (int o = y * n.w() * 4; o < (y + 1) * n.w() * 4; o += 4) {
                out[o] = r.p()[o + 2];
                out[o + 1] = r.p()[o + 1];
                out[o + 2] = BUMPY[n.p()[o + 2] & 255];
                out[o + 3] = r.p()[o];
            }
        });
        return new Px(n.w(), n.h(), out);
    }

    /** How bumpy, out of how long the mean way is. */
    private static final byte[] BUMPY = new byte[256];

    static {
        for (int i = 0; i < 256; i++) {
            double l = Math.max(0.3, i / 255.0);
            BUMPY[i] = (byte) Math.round(255 * Math.pow(Math.min(1, 2 * (1 - l) / l), 0.25));
        }
    }
}
