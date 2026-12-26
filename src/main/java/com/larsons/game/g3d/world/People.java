package com.larsons.game.g3d.world;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.gfx.Shader;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws those who have bones ({@link Figure}) into the world: its shadows, its depth and its light, like everything else in
 * it. Every bone of everybody goes to the card once a frame ({@link #send}), already where it is in the room, and the
 * card puts each corner where its bones are.
 *
 * <p>What is far off is drawn from simpler copies of the same corners ({@link Simpler}), made on another thread the first time
 * a part is worn by anybody.
 */
final class People implements AutoCloseable {

    /** The most bones in a frame: three texels each, and no more than every card takes in one buffer. */
    private static final int MOST = 65536 / 3;
    /** Brows, lashes, a lens: farther off than this nobody misses them, metres. */
    private static final float SMALL = 14;

    /** A part's simpler copies: one vertex array with all of their triangles, where each begins, how many corners, how far off it is. */
    private static final class Copies {
        CompletableFuture<Simpler.Level[]> coming;
        int vao, ebo;
        int[] first, count;
        float[] off;

        int level(float most) {
            if (vao == 0) return 0;
            int i = off.length - 1;
            while (i > 0 && off[i] > most) i--;
            return i;
        }
    }

    private final Shader depth, seen, cut, surface, moved, spirit, shroud;
    /** Everybody's bones, this frame's and the last one's in turn. */
    private final int[] buffer = new int[2], texture = new int[2];
    private long frame;
    /** What a material without a texture of its own is drawn with: white; no bumps; as rough and as much metal as it says, without dye. */
    private final int white, flat, even;
    private final FloatBuffer data = MemoryUtil.memAllocFloat(MOST * 12);
    private final Map<Model.Part, Copies> copies = new HashMap<>();
    private final float[] matrix = new float[16], at = new float[3];
    private boolean any;
    /** Triangles drawn since {@link #send}. */
    int drawn;

    People(Quality q) {
        depth = WorldShaders.personDepth();
        seen = WorldShaders.personSeen(false);
        cut = WorldShaders.personSeen(true);
        surface = WorldShaders.person(q);
        moved = WorldShaders.personMoved();
        spirit = WorldShaders.spirit(q);
        shroud = WorldShaders.shroudSeen();
        for (int i = 0; i < 2; i++) {
            buffer[i] = glGenBuffers();
            glBindBuffer(GL_TEXTURE_BUFFER, buffer[i]);
            glBufferData(GL_TEXTURE_BUFFER, 48L, GL_STREAM_DRAW);
            texture[i] = glGenTextures();
            glBindTexture(GL_TEXTURE_BUFFER, texture[i]);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, buffer[i]);
        }
        glBindTexture(GL_TEXTURE_BUFFER, 0);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
        white = one(1, 1, 1);
        flat = one(0.5f, 0.5f, 1);
        even = one(0, 1, 1);
    }

    private static int one(float r, float g, float b) {
        int t = Targets.texture(GL_RGBA8, 1, 1, GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D, t);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_FLOAT, new float[]{r, g, b, 1});
        glBindTexture(GL_TEXTURE_2D, 0);
        return t;
    }

    /** Once a frame, before any of them is drawn: all their bones to the card. */
    void send(List<Figure> all) {
        drawn = 0;
        frame++;
        data.clear();
        int n = 0;
        for (Figure f : all) {
            f.before = f.frame == frame - 1 ? f.first : -1;
            f.first = -1;
            int bones = f.bones.length / 16;
            if (!f.shown || n + bones > MOST) continue;
            f.first = n * 3;
            f.frame = frame;
            n += bones;
            for (int b = 0; b < bones; b++) {
                M4.mul(f.matrix, 0, f.bones, b * 16, matrix, 0);
                for (int r = 0; r < 3; r++) data.put(matrix[r]).put(matrix[4 + r]).put(matrix[8 + r]).put(matrix[12 + r]);
            }
        }
        any = n > 0;
        if (!any) return;
        data.flip();
        glBindBuffer(GL_TEXTURE_BUFFER, buffer[(int) (frame & 1)]);
        glBufferData(GL_TEXTURE_BUFFER, data, GL_STREAM_DRAW);
        glBindBuffer(GL_TEXTURE_BUFFER, 0);
    }

    /** This frame's bones, for the shader that is in place. */
    private void bones() {
        Glsl.bind(Glsl.BONES, GL_TEXTURE_BUFFER, texture[(int) (frame & 1)]);
    }

    /** Whether anybody at all is there this frame. */
    boolean any() {
        return any;
    }

    /** Whether {@code f} is in this frame, and {@code planes} see them. */
    boolean sees(float[] planes, Figure f) {
        if (f.first < 0) return false;
        f.middle(at);
        return WorldRenderer.sees(planes, at, f.reach);
    }

    /**
     * Their distances: everybody within {@code reach} of {@code from} whom {@code matrix} sees, as simple as may be {@code off}
     * metres off. (It puts its own shader in place: whoever goes on drawing must put theirs back.)
     */
    void shadows(List<Figure> all, float[] matrix, float[] planes, float[] from, float reach, float off) {
        if (!any) return;
        boolean begun = false;
        for (Figure f : all) {
            if (!f.casts || !sees(planes, f)) continue;
            float dx = at[0] - from[0], dy = at[1] - from[1], dz = at[2] - from[2], far = reach + f.reach;
            if (dx * dx + dy * dy + dz * dz > far * far) continue;
            if (!begun) {
                depth.use();
                depth.setMatrix("uMatrix", matrix);
                bones();
                begun = true;
            }
            for (Figure.Worn w : f.worn) {
                Model.Material m = made(f, w);
                if (m != null && m.blend) continue;
                depth.set3i("uWho", f.first, 0, 0);
                draw(w.part(), off);
            }
        }
    }

    /** The depth of those the camera sees. {@code eye}: where from; {@code shows}: how far off a shape may be a metre away. */
    void depths(List<Figure> some, float[] eye, float shows) {
        if (some.isEmpty()) return;
        bones();
        for (int pass = 0; pass < 2; pass++) {
            Shader s = pass == 0 ? seen : cut;
            boolean begun = false;
            for (Figure f : some) {
                if (f.spirit != null) continue;
                float most = off(f, eye) * shows;
                for (Figure.Worn w : f.seen) {
                    Model.Material m = made(f, w);
                    boolean mask = m != null && m.mask;
                    if (m != null && m.blend || (mask || f.gone > 0) != (pass == 1)) continue;
                    if (!begun) s.use();
                    begun = true;
                    if (pass == 1) {
                        s.set("uSkin", 0, 0, 0, mask ? m.src.alphaCutoff : 0);
                        gone(s, f);
                        Glsl.bind(Glsl.COLOUR, GL_TEXTURE_2D, m == null || m.baseTexture == 0 ? white : m.baseTexture);
                    }
                    who(s, f, w);
                    draw(w.part(), most);
                }
            }
        }
    }

    /** Those the camera sees in their light: all of them that is solid, or ({@code clear}) what lets something through. */
    void surfaces(List<Figure> some, float[] eye, float shows, boolean clear) {
        boolean begun = false;
        for (Figure f : some) {
            float far = off(f, eye), most = far * shows;
            if (f.spirit != null || clear && far > SMALL) continue;
            for (Figure.Worn w : f.seen) {
                Model.Material m = made(f, w);
                if ((m != null && m.blend) != clear) continue;
                if (!begun) {
                    surface.use();
                    surface.set("uOff", 0f);
                    bones();
                    begun = true;
                }
                made(surface, m, w.tint());
                gone(surface, f);
                WorldRenderer.taken(surface, f.taken, f.aura);
                who(surface, f, w);
                draw(w.part(), most);
            }
        }
    }

    /**
     * Those the camera sees whom one sees through ({@link Figure.Spirit}), the farthest first. Of each: every layer of their shroud,
     * faintly; what is in it, all but solid; and of the shroud the nearest layer once more, which hides a good part of all that.
     */
    void spirits(List<Figure> some, float[] eye, float shows) {
        List<Figure> all = new ArrayList<>();
        for (Figure f : some) if (f.spirit != null) all.add(f);
        if (all.isEmpty()) return;
        all.sort((f, g) -> Float.compare(off(g, eye), off(f, eye)));
        bones();
        glEnable(GL_BLEND);
        for (Figure f : all) {
            Figure.Spirit s = f.spirit;
            float most = off(f, eye) * shows;
            spirit.use();
            spirit.set("uSpirit", s.r(), s.g(), s.b(), f.shines);
            spirit.set("uHeart", s.x(), s.y(), s.z(), s.far());
            // (none of the shadows and mirrors that are looked for in the picture of what is solid)
            spirit.set("uSways", 1f);
            spirit.set("uOff", 0f);
            gone(spirit, f);
            WorldRenderer.taken(spirit, f.taken, f.aura);
            glDepthMask(false);
            glBlendFunc(GL_ONE, GL_ONE);
            layer(f, 0, most);
            glDepthMask(true);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            layer(f, 2, most);
            glColorMask(false, false, false, false);
            shroud.use();
            gone(shroud, f);
            for (Figure.Worn w : f.seen) {
                if (w.part() != s.shroud()) continue;
                Model.Material m = made(f, w);
                Glsl.bind(Glsl.ROUGH, GL_TEXTURE_2D, m == null || m.roughnessTexture == 0 ? white : m.roughnessTexture);
                who(shroud, f, w);
                draw(w.part(), most);
            }
            glColorMask(true, true, true, true);
            glDepthMask(false);
            spirit.use();
            layer(f, 1, most);
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
    }

    /** One of a spirit's three ({@code uAs} in {@link Glsl#SHROUD}). */
    private void layer(Figure f, int as, float most) {
        spirit.set("uAs", as, f.burns, 0, 0);
        for (Figure.Worn w : f.seen) {
            if ((w.part() == f.spirit.shroud()) != (as < 2)) continue;
            made(spirit, made(f, w), w.tint());
            spirit.set("uStrip", 0, 0, 0, 2);
            who(spirit, f, w);
            draw(w.part(), most);
        }
    }

    /** How far those the camera sees have gone on the screen since the last frame; who was not in that one is left out. */
    void moves(List<Figure> some, float[] eye, float shows) {
        boolean begun = false;
        for (Figure f : some) {
            if (f.before < 0) continue;
            float most = off(f, eye) * shows;
            for (Figure.Worn w : f.seen) {
                Model.Material m = made(f, w);
                if (m != null && m.blend) continue;
                if (!begun) {
                    moved.use();
                    bones();
                    Glsl.bind(WorldShaders.BEFORE, GL_TEXTURE_BUFFER, texture[(int) (frame & 1) ^ 1]);
                    begun = true;
                }
                moved.set("uFirst", f.before);
                moved.set("uThrough", f.spirit == null ? 0 : 1);
                who(moved, f, w);
                draw(w.part(), most);
            }
        }
    }

    /** How far the nearest of {@code f} is from {@code eye}. */
    private float off(Figure f, float[] eye) {
        f.middle(at);
        float dx = at[0] - eye[0], dy = at[1] - eye[1], dz = at[2] - eye[2];
        return Math.max(0, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - f.reach);
    }

    private static Model.Material made(Figure f, Figure.Worn w) {
        int m = w.part().material;
        return m >= 0 && m < f.model.materials.size() ? f.model.materials.get(m) : null;
    }

    /** How much of them has crumbled away. */
    private static void gone(Shader s, Figure f) {
        float[] c = f.ember;
        s.set("uGone", f.gone, c == null ? 0 : c[0], c == null ? 0 : c[1], c == null ? 0 : c[2]);
    }

    /** Whose bones, and which shapes of the part's are blended in. */
    private void who(Shader s, Figure f, Figure.Worn w) {
        boolean shaped = w.shapes() != null && w.shapes().length > 0 && w.part().morphTexture != 0;
        s.set3i("uWho", f.first, shaped ? w.shapes().length : 0, w.part().vertexCount);
        if (!shaped) return;
        Glsl.bind(Glsl.MORPHS, GL_TEXTURE_BUFFER, w.part().morphTexture);
        s.set1iv("uShape", w.shapes());
        s.set1fv("uShapeBy", w.by());
    }

    /** What {@code m} is, coloured as picked ({@code tint}; null: as it was made). */
    private void made(Shader s, Model.Material m, float[] tint) {
        if (m == null) {
            s.set("uBase", 0.5f, 0.5f, 0.5f, 1);
            s.set("uDye", 0, 0, 0, 0);
            s.set("uTint", 1f, 1f, 1f);
            s.set("uSkin", 0.8f, 0, 0, 0);
            s.set("uGlow", 0, 0, 0, 0);
            s.set("uStrip", 0, 0, 0, 0);
            Glsl.bind(Glsl.COLOUR, GL_TEXTURE_2D, white);
            Glsl.bind(Glsl.ROUGH, GL_TEXTURE_2D, even);
            return;
        }
        float[] base = m.src.baseColor, own = m.natural, c = tint != null ? tint : own != null ? own : ONE;
        s.set("uBase", base[0], base[1], base[2], base[3]);
        if (own != null) s.set("uDye", (c[0] - own[0]) * m.dye, (c[1] - own[1]) * m.dye, (c[2] - own[2]) * m.dye, 1);
        else s.set("uDye", 0, 0, 0, 0);
        s.set("uTint", c[0], c[1], c[2]);
        s.set("uSkin", m.src.roughness, m.src.metallic, m.normalTexture == 0 ? 0 : m.src.normalScale, m.mask ? m.src.alphaCutoff : m.blend ? 0.004f : 0);
        float k = m.src.emissiveStrength;
        s.set("uGlow", m.src.emissive[0] * k, m.src.emissive[1] * k, m.src.emissive[2] * k, m.emissiveTexture == 0 ? 0 : 1);
        s.set("uStrip", 0, 0, 0, m.blend ? 2 : 0);
        Glsl.bind(Glsl.COLOUR, GL_TEXTURE_2D, m.baseTexture == 0 ? white : m.baseTexture);
        Glsl.bind(Glsl.BUMPS, GL_TEXTURE_2D, m.normalTexture == 0 ? flat : m.normalTexture);
        Glsl.bind(Glsl.ROUGH, GL_TEXTURE_2D, m.roughnessTexture == 0 ? even : m.roughnessTexture);
        if (m.emissiveTexture != 0) Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, m.emissiveTexture);
    }

    private static final float[] ONE = {1, 1, 1};

    /** {@code p}, as simple as may be {@code most} metres off. */
    private void draw(Model.Part p, float most) {
        Copies c = copies.get(p);
        if (c == null) copies.put(p, c = begin(p));
        if (c.coming != null && c.coming.isDone()) end(p, c);
        int i = c.level(most);
        if (i == 0) {
            p.draw();
            drawn += p.triangles();
            return;
        }
        glBindVertexArray(c.vao);
        glDrawElements(GL_TRIANGLES, c.count[i], GL_UNSIGNED_INT, c.first[i] * 4L);
        drawn += c.count[i] / 3;
    }

    private static Copies begin(Model.Part p) {
        Copies c = new Copies();
        float[] places = p.source.positions;
        int[] triangles = p.source.indices;
        c.coming = CompletableFuture.supplyAsync(() -> Simpler.of((v, k) -> places[v * 3 + k], triangles));
        return c;
    }

    private static void end(Model.Part p, Copies c) {
        Simpler.Level[] levels = c.coming.isCompletedExceptionally() ? new Simpler.Level[0] : c.coming.join();
        c.coming = null;
        if (levels.length < 2) return;
        int all = 0;
        for (int i = 1; i < levels.length; i++) all += levels[i].triangles().length;
        IntBuffer b = MemoryUtil.memAllocInt(all);
        c.first = new int[levels.length];
        c.count = new int[levels.length];
        c.off = new float[levels.length];
        for (int i = 1; i < levels.length; i++) {
            c.first[i] = b.position();
            c.count[i] = levels[i].triangles().length;
            c.off[i] = levels[i].off();
            b.put(levels[i].triangles());
        }
        b.flip();
        c.ebo = glGenBuffers();
        glBindVertexArray(0);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, c.ebo);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, b, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        MemoryUtil.memFree(b);
        c.vao = p.with(c.ebo);
    }

    @Override
    public void close() {
        for (Shader s : new Shader[]{depth, seen, cut, surface, moved, spirit, shroud}) s.close();
        for (Copies c : copies.values()) {
            if (c.vao == 0) continue;
            glDeleteVertexArrays(c.vao);
            glDeleteBuffers(c.ebo);
        }
        copies.clear();
        glDeleteTextures(new int[]{texture[0], texture[1], white, flat, even});
        glDeleteBuffers(buffer);
        MemoryUtil.memFree(data);
    }
}
