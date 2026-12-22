package com.larsons.game.g3d.world;

import com.larsons.game.gfx.Shader;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/** Flat pictures hung in a room, some see-through: cobwebs that catch the light, and what shows beyond a doorway. */
final class Cards implements AutoCloseable {

    /** One: where, and its picture. */
    private record Card(RoomFile.Card at, int texture, float x, float y, float z) {}

    private final Shader shader;
    private final int vao, buffer;
    private final List<Card> cards = new ArrayList<>();
    private int count;

    Cards() {
        shader = Glsl.link("world cards", "#define SHADE 1\n#define FOG_POWER 1.6\n", Glsl.FRAME + """
                layout(location = 0) in vec3 aPlace;
                layout(location = 1) in vec2 aUv;
                layout(location = 2) in vec3 aWay;
                out vec3 vAt;
                out vec2 vUv;
                flat out vec3 vWay;
                void main() {
                    vAt = aPlace;
                    vUv = aUv;
                    vWay = aWay;
                    gl_Position = uViewProj * vec4(aPlace, 1.0);
                }
                """, Glsl.FRAME + Glsl.LIGHT + Glsl.SOFT + Glsl.FOG + """
                in vec3 vAt;
                in vec2 vUv;
                flat in vec3 vWay;
                uniform sampler2D uPicture;
                uniform float uBright;          // light of its own; 0: only what falls on it
                layout(location = 0) out vec4 oLight;
                void main() {
                    vec4 c = texture(uPicture, vUv);
                    float z = metres(gl_FragCoord.z);
                    vec3 light = c.rgb * uBright;
                    if (uBright <= 0.0) {
                        // thin threads: lit from both sides
                        vec3 e = softAll(vAt);
                        ivec2 cell = cellAt(gl_FragCoord.xy, z);
                        for (int i = 0; i < cell.y + uNoUnroll; i++) {
                            int l = int(texelFetch(uCells, cell.x + i).r) * 5;
                            vec4 p = texelFetch(uLamps, l);
                            vec3 to = p.xyz - vAt;
                            float d2 = dot(to, to);
                            if (d2 > p.w * p.w) continue;
                            vec3 L = to / sqrt(d2);
                            vec4 aim = texelFetch(uLamps, l + 2);
                            float on = aimed(aim, L) * (abs(dot(L, vWay)) * 0.7 + 0.3) / PI;
                            vec4 b = texelFetch(uLamps, l + 3);
                            if (b.w != 0.0) on *= lampShade(b, -to, vec3(0.0), p.w, aim);
                            e += texelFetch(uLamps, l + 1).rgb * (fade(d2, p.w) * on);
                        }
                        light = c.rgb * e;
                    }
                    vec4 fog = fogTo(gl_FragCoord.xy * uScreen.zw, z);
                    oLight = vec4(light * fog.a + fog.rgb, c.a);
                }
                """);
        vao = glGenVertexArrays();
        buffer = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 32, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 32, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 3, GL_FLOAT, false, 32, 20);
        glBindVertexArray(0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    /** The ones of a room in {@code folder}, from now on. */
    void set(Path folder, List<RoomFile.Card> from) {
        clear();
        FloatBuffer b = MemoryUtil.memAllocFloat(Math.max(1, from.size()) * 6 * 8);
        for (RoomFile.Card c : from) {
            int t = picture(folder.resolve(c.picture()));
            if (t == 0) continue;
            float[] o = c.from(), s = c.side(), u = c.up();
            float nx = s[1] * u[2] - s[2] * u[1], ny = s[2] * u[0] - s[0] * u[2], nz = s[0] * u[1] - s[1] * u[0];
            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            for (int k : new int[]{0, 1, 2, 2, 1, 3}) {
                int i = k & 1, j = k >> 1;
                b.put(o[0] + s[0] * i + u[0] * j).put(o[1] + s[1] * i + u[1] * j).put(o[2] + s[2] * i + u[2] * j);
                b.put(i).put(1 - j).put(nx / l).put(ny / l).put(nz / l);
            }
            cards.add(new Card(c, t, o[0] + (s[0] + u[0]) / 2, o[1] + (s[1] + u[1]) / 2, o[2] + (s[2] + u[2]) / 2));
        }
        b.flip();
        count = cards.size();
        glBindBuffer(GL_ARRAY_BUFFER, buffer);
        glBufferData(GL_ARRAY_BUFFER, b, GL_STATIC_DRAW);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(b);
    }

    private static int picture(Path file) {
        ByteBuffer raw = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            byte[] all = Files.readAllBytes(file);
            raw = MemoryUtil.memAlloc(all.length);
            raw.put(all).flip();
            IntBuffer w = stack.mallocInt(1), h = stack.mallocInt(1), n = stack.mallocInt(1);
            STBImage.stbi_set_flip_vertically_on_load(false);
            ByteBuffer px = STBImage.stbi_load_from_memory(raw, w, h, n, 4);
            if (px == null) throw new IOException(STBImage.stbi_failure_reason());
            int id = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, id);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_SRGB8_ALPHA8, w.get(0), h.get(0), 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
            glGenerateMipmap(GL_TEXTURE_2D);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glBindTexture(GL_TEXTURE_2D, 0);
            STBImage.stbi_image_free(px);
            return id;
        } catch (IOException e) {
            System.out.println("[world] no picture " + file + ": " + e.getMessage());
            return 0;
        } finally {
            if (raw != null) MemoryUtil.memFree(raw);
        }
    }

    /** Over the world, the farthest first. */
    void draw(double ex, double ey, double ez) {
        if (count == 0) return;
        Integer[] order = new Integer[count];
        for (int i = 0; i < count; i++) order[i] = i;
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> {
            Card c = cards.get(i);
            return -((c.x - ex) * (c.x - ex) + (c.y - ey) * (c.y - ey) + (c.z - ez) * (c.z - ez));
        }));
        shader.use();
        glEnable(GL_BLEND);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
        glBindVertexArray(vao);
        for (int i : order) {
            Card c = cards.get(i);
            boolean solid = c.at.glow() > 0;
            glDepthMask(solid);
            shader.set("uBright", c.at.glow());
            Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, c.texture);
            glDrawArrays(GL_TRIANGLES, i * 6, 6);
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    private void clear() {
        for (Card c : cards) glDeleteTextures(c.texture);
        cards.clear();
        count = 0;
    }

    @Override
    public void close() {
        clear();
        shader.close();
        glDeleteVertexArrays(vao);
        glDeleteBuffers(buffer);
    }
}
