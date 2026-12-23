package com.larsons.game.g3d.world;

import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.lwjgl.opengl.GL33C.*;

/**
 * A night out of doors: torn clouds drifting in front of the moon, lit through where they are thin, and the stars between
 * them. The shader works it out for every pixel that nothing stands in ({@link #GLSL}), after {@code night()} of the
 * kit that made the target pictures; {@link #at} is the same in Java, for the soft light ({@link RoomLightMaker}).
 */
final class Sky implements AutoCloseable {

    /** How far a cloud drifts in a second, so that an hour brings it once round its noise. */
    private static final double DRIFT = 256 / 2.1 / 3600;
    private static final int SIZE = 256;

    private final RoomFile.Sky sky;
    /** The clouds' noise, row after row from the top (null: this room has no sky). */
    private final byte[] noise;
    private int clouds;

    /** Room {@code folder}'s own sky (any thread); one that has no picture of its clouds' noise makes some. */
    static Sky read(Path folder, RoomFile.Sky s) throws IOException {
        return new Sky(s, s.toward() == null ? null : s.clouds() == null ? noise() : noise(folder.resolve(s.clouds())));
    }

    private static byte[] noise() {
        byte[] out = new byte[SIZE * SIZE];
        new java.util.Random(26).nextBytes(out);
        return out;
    }

    private Sky(RoomFile.Sky s, byte[] noise) {
        sky = s;
        this.noise = noise;
    }

    private static byte[] noise(Path file) throws IOException {
        byte[] all = Files.readAllBytes(file);
        ByteBuffer raw = MemoryUtil.memAlloc(all.length);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            raw.put(all).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), n = stack.mallocInt(1);
            STBImage.stbi_set_flip_vertically_on_load(false);
            ByteBuffer px = STBImage.stbi_load_from_memory(raw, w, h, n, 1);
            if (px == null) throw new IOException(file + ": " + STBImage.stbi_failure_reason());
            byte[] out = new byte[SIZE * SIZE];
            boolean fits = w.get(0) == SIZE && h.get(0) == SIZE;
            if (fits) px.get(0, out);
            STBImage.stbi_image_free(px);
            if (!fits) throw new IOException(file + " is not " + SIZE + " by " + SIZE);
            return out;
        } finally {
            MemoryUtil.memFree(raw);
        }
    }

    /** Whether there is one: a room under a roof has none. */
    boolean open() {
        return noise != null;
    }

    /** The light that comes from the way (x, y, z) (unit length), without the moon itself and the stars: too small to matter. */
    void at(float x, float y, float z, float[] out) {
        if (noise == null) {
            System.arraycopy(sky.colour(), 0, out, 0, 3);
            return;
        }
        double up = Math.max(0, Math.min(1, y)), k = Math.pow(1 - up, 2.2) * 1.5;
        double r = 0.020 * k + 0.004, g = 0.045 * k + 0.009, b = 0.085 * k + 0.022, s = sky.strength();
        if (y < 0) {
            out[0] = (float) (r * 0.35 * s);
            out[1] = (float) (g * 0.35 * s);
            out[2] = (float) (b * 0.35 * s);
            return;
        }
        double m = y > 0.2 ? y : 0.10 + 2.5 * y * y, px = x / m, py = -z / m, f = 0, a = 1, total = 0;
        for (int o = 0; o < 7; o++) {
            f += a * look(px * 2.1 * (1 << o) + 13.7 * o + 40, py * 1.5 * (1 << o) + 7.1 * o + 40);
            total += a;
            a *= 0.56;
        }
        double cloud = Math.pow(clamp((f / total - 0.42) / 0.27), 1.3) * clamp(up * 6), thin = Math.pow(clamp(1 - Math.abs(cloud - 0.42) / 0.46), 1.5);
        float[] t = sky.toward();
        double near = Math.acos(Math.max(-1, Math.min(1, x * t[0] + y * t[1] + z * t[2])));
        double halo = Math.exp(-near / 0.14) * 0.9 + Math.exp(-near / 0.45) * 0.22;
        double lit = cloud * (0.010 + 0.40 * halo) + thin * halo * 0.55 + halo * 0.07, dim = 1 - 0.55 * cloud;
        out[0] = (float) ((r * dim + 0.55 * lit) * s);
        out[1] = (float) ((g * dim + 0.72 * lit) * s);
        out[2] = (float) ((b * dim + lit) * s);
    }

    /** The noise at a row and a column, between its pixels. */
    private double look(double row, double column) {
        int r = (int) Math.floor(row), c = (int) Math.floor(column);
        double v = row - r, u = column - c;
        return (pixel(r, c) * (1 - u) + pixel(r, c + 1) * u) * (1 - v) + (pixel(r + 1, c) * (1 - u) + pixel(r + 1, c + 1) * u) * v;
    }

    private double pixel(int r, int c) {
        return (noise[(r & SIZE - 1) * SIZE + (c & SIZE - 1)] & 255) / 255.0;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Its numbers into the frame's: {@code ahead} is the way the camera looks. */
    void fill(Frame f, double time) {
        float[] t = sky.toward(), c = sky.colour();
        if (noise == null) Frame.set(f.sky, 0, 1, 0, 0);
        else Frame.set(f.sky, t[0], t[1], t[2], 0.030 * sky.size());
        Frame.set(f.skyColour, c[0], c[1], c[2], sky.strength());
        f.weather[3] = (float) (time % 3600 * DRIFT);
    }

    /** To the card (the window's thread). */
    void upload() {
        if (noise == null || clouds != 0) return;
        ByteBuffer b = MemoryUtil.memAlloc(noise.length);
        b.put(noise).flip();
        clouds = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, clouds);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, SIZE, SIZE, 0, GL_RED, GL_UNSIGNED_BYTE, b);
        glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
        glGenerateMipmap(GL_TEXTURE_2D);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glBindTexture(GL_TEXTURE_2D, 0);
        MemoryUtil.memFree(b);
    }

    /** For the shaders that look at it. */
    void bind() {
        Glsl.bind(Glsl.CLOUDS, GL_TEXTURE_2D, clouds);
    }

    @Override
    public void close() {
        if (clouds != 0) glDeleteTextures(clouds);
        clouds = 0;
    }

    /** {@code sky(d, pixel, whole)}: the light from way d, a pixel being so many radians wide; whole: with the moon and the stars. */
    static final String GLSL = """
            uniform sampler2D uClouds;

            // one star at most in each cell of a grid on the six sides of a box round us
            float stars(vec3 d, float pixel) {
                vec3 a = abs(d);
                vec3 f = a.x >= a.y && a.x >= a.z ? vec3(d.yz / a.x, d.x > 0.0 ? 0.0 : 1.0) : a.y >= a.z ? vec3(d.xz / a.y, 2.0) : vec3(d.xy / a.z, d.z > 0.0 ? 3.0 : 4.0);
                vec2 c = floor(f.xy * 20.0), at = f.xy * 20.0 - c;
                uint h = mixed(uvec3(uint(int(c.x) + 40), uint(int(c.y) + 40), uint(f.z) + 7u));
                float u = float(h & 1023u) / 1024.0, v = float(h >> 10u & 1023u) / 1024.0, w = float(h >> 20u & 4095u) / 4096.0;
                float bright = min(pow(1.0 - w, -1.0 / 2.2) - 1.0, 5.0) * 0.20;
                vec2 o = (at - 0.12 - 0.76 * vec2(u, v)) / 20.0;
                float wide = max(0.62 * pixel, 0.0005);
                bright *= 0.8 + 0.2 * sin(uEye.w * (2.0 + 5.0 * u) + v * 40.0);
                return bright * min(2.35e-6 / (2.0 * PI * wide * wide), 2.0) * exp(-dot(o, o) / (2.0 * wide * wide));
            }
            vec3 sky(vec3 d, float pixel, bool whole) {
                if (uSky.w == 0.0) return uSkyColour.rgb;
                float up = clamp(d.y, 0.0, 1.0);
                vec3 c = vec3(0.0300, 0.0675, 0.1275) * pow(1.0 - up, 2.2) + vec3(0.004, 0.009, 0.022);
                // (under the horizon it is soon dark: between two stones that do not quite meet, one looks into the earth)
                if (d.y < 0.0) return c * (0.35 * uSkyColour.w * exp(40.0 * min(d.y + 0.02, 0.0)));
                // (the clouds lie flat overhead, and bend down to a horizon ten times as far off as they are high)
                float m = d.y > 0.2 ? d.y : 0.10 + 2.5 * d.y * d.y, f = 0.0, k = 1.0, s = 1.0;
                vec2 p = vec2(-d.z, d.x) / m + vec2(0.0, uWeather.w);
                float smaller = log2(2.1 * pixel / (m * m)) - 0.5;
                for (int o = 0; o < 7; o++) {
                    f += k * textureLod(uClouds, (p * vec2(1.5, 2.1) * s + vec2(7.1, 13.7) * float(o) + 40.5) / 256.0, smaller + float(o)).r;
                    k *= 0.56;
                    s *= 2.0;
                }
                float cloud = pow(clamp((f / 2.2335 - 0.42) / 0.27, 0.0, 1.0), 1.3) * clamp(up * 6.0, 0.0, 1.0);
                float thin = pow(clamp(1.0 - abs(cloud - 0.42) / 0.46, 0.0, 1.0), 1.5);
                float near = acos(clamp(dot(d, uSky.xyz), -1.0, 1.0));
                float halo = exp(-near / 0.14) * 0.9 + exp(-near / 0.45) * 0.22;
                if (whole) c += stars(d, pixel) * vec3(0.9, 0.95, 1.0) * sq(1.0 - cloud);
                c = c * (1.0 - 0.55 * cloud) + vec3(0.55, 0.72, 1.0) * (cloud * (0.010 + 0.40 * halo) + thin * halo * 0.55 + halo * 0.07);
                if (whole && near < uSky.w * 2.5) {
                    // the moon, round wherever in the picture it is, though a wide lens would draw it out
                    vec3 right = normalize(vec3(uSky.z, 0.0, -uSky.x) + vec3(1e-6, 0.0, 0.0)), top = cross(uSky.xyz, right);
                    float across = dot(uAhead.xyz, uSky.xyz);
                    vec3 out_ = normalize(uAhead.xyz - uSky.xyz * across + right * 1e-4), side = cross(out_, uSky.xyz);
                    vec3 q = (out_ * (dot(d, out_) / max(across, 0.3)) + side * dot(d, side)) / uSky.w;
                    float r = length(q), disc = clamp((1.0 - r) * 24.0, 0.0, 1.0) * (1.0 - 0.72 * cloud);
                    vec3 ball = vec3(dot(q, right), dot(q, top), sqrt(max(1.0 - r * r, 0.0)));
                    float seas = clamp(((textureLod(uNoise, (ball * 1.1 + 5.3) / 16.0, 0.0).r - 0.5) * 2.2 + 0.10) / 0.35, 0.0, 1.0);
                    float face = (0.60 - 0.34 * seas + 0.20 * (textureLod(uNoise, ball * 4.0 / 16.0, 0.0).r - 0.5)) * (0.55 + 0.45 * sqrt(ball.z));
                    c = mix(c, vec3(1.0, 0.96, 0.88) * face, disc);
                }
                return c * uSkyColour.w;
            }
            """;
}
