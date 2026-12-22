package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.M4;
import com.larsons.game.gfx.Shader;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws the looter-shooter's world: a {@link Room} as its target picture has it, sixty times a second. (The arcade's own
 * rooms and people are drawn by {@link com.larsons.game.g3d.Renderer}, which this does not touch.)
 *
 * <p>A frame goes: the lamps are sorted into the cells of what the camera sees ({@link Lamps}); what moves is drawn into
 * its shadows ({@link Shadows}); the room's depth alone, then every surface once in all its light ({@link WorldShaders});
 * and the picture is finished - glow, exposure, tone. How much of each is {@link Quality}'s to say.
 *
 * <p>Everything here is for the window's thread. It binds what it needs and leaves the usual state behind: no depth
 * test, no blending, the window's own framebuffer.
 */
public final class WorldRenderer implements AutoCloseable {

    static final float NEAR = 0.05f;

    public final Quality quality;
    private final Shader depth, seen, surface, resolve, shrink, grow, finish;
    private final Frame frame = new Frame();
    private final Lamps lamps = new Lamps();
    private final Shadows shadows;
    private final Fog fog;
    private final Flames flames;
    private final Cards cards;
    private final Contact contact;
    private final int noise, empty;
    private final float[] still = M4.identity();
    private Targets targets;
    private int now;                        // which of the two light pictures is this frame's
    private long frames;
    private float beam;                     // how much of the moon's light hangs in the fog
    private Room room;
    private final int noFog, noProbes, white;
    private IntBuffer counts = MemoryUtil.memAllocInt(1024);
    private PointerBuffer firsts = MemoryUtil.memAllocPointer(1024);

    /** Whether this card reads packed textures: what {@link Room#load} asks. */
    public static boolean packs() {
        return Pictures.packs();
    }

    public WorldRenderer(Quality q) {
        quality = q;
        depth = WorldShaders.depth();
        seen = WorldShaders.seen();
        surface = WorldShaders.surface(q);
        resolve = q.samples > 1 ? WorldShaders.resolve(Math.min(q.samples, glGetInteger(GL_MAX_COLOR_TEXTURE_SAMPLES))) : null;
        shrink = WorldShaders.shrink();
        grow = WorldShaders.grow();
        finish = WorldShaders.finish();
        if (resolve != null) {
            resolve.use();
            resolve.set("uSamples", 0);
            glUseProgram(0);
        }
        shadows = new Shadows(Math.min(q.shadowMap, glGetInteger(GL_MAX_TEXTURE_SIZE)));
        fog = new Fog(q);
        flames = new Flames();
        cards = new Cards();
        contact = q.contact > 0 ? new Contact(q) : null;
        noise = Noise.texture();
        empty = glGenVertexArrays();
        noFog = one3d(0, 0, 0, 1);
        noProbes = one3d(0, 0, 0, 0);
        white = Targets.texture(GL_RGBA8, 1, 1, GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D, white);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_FLOAT, new float[]{1, 1, 1, 1});
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    private static int one3d(float r, float g, float b, float a) {
        int id = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, id);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, new float[]{r, g, b, a});
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_3D, 0);
        return id;
    }

    /** Draw {@code r} from now on: every one of its lamps' shadows is drawn here, once. */
    public void enter(Room r) {
        room = r;
        shadows.clear();
        for (Lamp l : r.lamps) l.tile = l.moving = -1;
        frame.moonWay[3] = 0;
        shadows.begin();
        depth.use();
        depth.setMatrix("uModel", still);
        moon(r);
        List<Lamp> by = new ArrayList<>(r.lamps);
        by.sort((a, b) -> Float.compare(b.watts, a.watts));
        for (Lamp l : by) {
            if (!l.shadow) continue;
            l.tile = shadows.lamp(l.watts >= 20 ? quality.lampShadow : l.watts >= 8 ? quality.lampShadow * 3 / 4 : quality.lampShadow / 2);
            if (l.tile >= 0) shadows.draw(l.tile, l.x, l.y, l.z, l.reach, this::casters);
        }
        shadows.end();
        glUseProgram(0);
        flames.set(r.file.flames);
        cards.set(r.folder, r.file.cards);
        frames = 0;
    }

    /** The room's moonlight: a lamp far above that shines through a hole, or out of the whole sky. */
    private void moon(Room r) {
        RoomFile.Moon m = r.file.moon;
        if (m == null) return;
        float[] a = m.from(), b = m.to();
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double half = Math.toRadians(m.cone()) / 2;
        int n = Math.min(quality.moonShadow, 1024);
        int[] at = shadows.take(n, n);
        float[] v = M4.lookAt(a[0], a[1], a[2], b[0], b[1], b[2], Math.abs(dy) > 0.95 * d ? 1 : 0, Math.abs(dy) > 0.95 * d ? 0 : 1, 0);
        float[] matrix = M4.mul(M4.perspective(half * 2 * 1.02, 1, d * 0.3, d * 1.6), v);
        shadows.tile(at[0], at[1], n, n);
        casters(matrix, new float[]{b[0], b[1], b[2]}, 1e6f);
        Frame.set(frame.moonWay, a[0], a[1], a[2], 2);
        float k = m.watts() * Lamp.WATTS;
        // the lamp's own width makes a soft edge: as wide, in the picture of distances, as it would be a few metres below a hole
        double soft = m.soft() * 0.35, texel = 2 * Math.tan(half) * d / n;
        Frame.set(frame.moonColour, m.colour()[0] * k, m.colour()[1] * k, m.colour()[2] * k, Math.min(24, soft / texel));
        Frame.set(frame.moonCone, dx / d, dy / d, dz / d, Math.cos(half));
        // (the kit says how bright the beam is where it is seen, about four fifths of the way down)
        beam = (float) (r.file.fog.beam() * 0.64 * d * d / k);
        System.arraycopy(shadows.map(matrix, at[0], at[1], n, n), 0, frame.moonMap, 0, 16);
        float s = 1f / shadows.size;
        Frame.set(frame.moonBox, (at[0] + 1) * s, (at[1] + 1) * s, (at[0] + n - 1) * s, (at[1] + n - 1) * s);
    }

    /** Everything of the room near {@code at} that {@code matrix} sees, as distances. */
    private void casters(float[] matrix, float[] at, float reach) {
        depth.setMatrix("uMatrix", matrix);
        glBindVertexArray(room.shapes.vao);
        float[] planes = planes(matrix);
        begin();
        for (Shapes.Part p : room.shapes.parts) {
            if (p.surface.clear()) continue;
            for (Shapes.Chunk c : p.chunks) if (near(c, at, reach) && seen(c, planes)) add(c);
        }
        flush();
    }

    private static boolean near(Shapes.Chunk c, float[] at, float reach) {
        float d = 0;
        for (int i = 0; i < 3; i++) {
            float o = Math.max(0, Math.max(c.lo()[i] - at[i], at[i] - c.hi()[i]));
            d += o * o;
        }
        return d < reach * reach;
    }

    /** The six planes of what a matrix sees (as {@link Camera} has them). */
    static float[] planes(float[] m) {
        float[] p = new float[24];
        for (int i = 0; i < 6; i++) {
            int row = i / 2;
            float s = i % 2 == 0 ? 1 : -1;
            for (int k = 0; k < 4; k++) p[i * 4 + k] = m[k * 4 + 3] + s * m[k * 4 + row];
        }
        return p;
    }

    private static boolean seen(Shapes.Chunk c, float[] p) {
        for (int i = 0; i < 24; i += 4) {
            float x = p[i] > 0 ? c.hi()[0] : c.lo()[0], y = p[i + 1] > 0 ? c.hi()[1] : c.lo()[1], z = p[i + 2] > 0 ? c.hi()[2] : c.lo()[2];
            if (p[i] * x + p[i + 1] * y + p[i + 2] * z + p[i + 3] < 0) return false;
        }
        return true;
    }

    private void begin() {
        counts.clear();
        firsts.clear();
    }

    private void add(Shapes.Chunk c) {
        if (counts.remaining() == 0) flush();
        counts.put(c.count());
        firsts.put(c.first() * 4L);
    }

    private void flush() {
        counts.flip();
        firsts.flip();
        if (counts.hasRemaining()) glMultiDrawElements(GL_TRIANGLES, counts, GL_UNSIGNED_INT, firsts);
        begin();
    }

    /** One frame of the room from {@code camera} at {@code time} (seconds), {@code width} by {@code height}, into {@code target}. */
    public void draw(Camera camera, double time, int width, int height, int target) {
        int w = Math.max(16, Math.round(width * quality.scale)), h = Math.max(16, Math.round(height * quality.scale));
        if (targets == null || targets.width != w || targets.height != h) {
            if (targets != null) targets.close();
            targets = new Targets(w, h, quality.samples);
            frames = 0;
        }
        now ^= 1;
        camera.near = NEAR;
        camera.far = 120;
        camera.update(width / (double) height);
        fill(camera, time, w, h);
        for (int i = 0; i < room.lamps.size(); i++) room.lamps.get(i).burn(time, i);
        float tanY = (float) Math.tan(camera.fovY / 2), tanX = tanY * width / height;
        lamps.sort(room.lamps, camera.view(), tanX, tanY, (float) camera.far, quality.lamps, shadows);
        frame.send();
        lamps.bind();
        Glsl.bind(Glsl.NOISE, GL_TEXTURE_3D, noise);
        Glsl.bind(Glsl.SHADOWS, GL_TEXTURE_2D, shadows.texture);
        Glsl.bind(Glsl.PROBES, GL_TEXTURE_3D, room.grid == 0 ? noProbes : room.grid);
        fog.draw(empty);
        Glsl.bind(Glsl.FOG_UNIT, GL_TEXTURE_3D, fog.sum);
        Glsl.bind(Glsl.CONTACT, GL_TEXTURE_2D, white);

        float[] planes = planes(camera.viewProj());
        // the depth alone first, so that each pixel is lit once, and what lies beside it is known before it is
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        float[] sky = room.file.sky;
        glClearColor(sky[0], sky[1], sky[2], 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        seen.use();
        seen.setMatrix("uModel", still);
        glBindVertexArray(room.shapes.vao);
        begin();
        for (Shapes.Part p : room.shapes.parts) for (Shapes.Chunk c : p.chunks) if (seen(c, planes)) add(c);
        flush();
        glBindFramebuffer(GL_READ_FRAMEBUFFER, targets.main);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, targets.depthFbo);
        glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        if (contact != null) {
            int open = contact.draw(targets.depth, w, h, tanX, tanY, empty);
            Glsl.bind(Glsl.CONTACT, GL_TEXTURE_2D, open);
        }
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, targets.depth);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.light[now ^ 1]);
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(false);
        surfaces(planes);
        glDepthMask(true);
        cards.draw(camera.x, camera.y, camera.z);
        flames.draw();
        glDisable(GL_DEPTH_TEST);
        resolve();
        glow();
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        glViewport(0, 0, width, height);
        finish.use();
        finish.set("uFinish", room.file.exposure, 0.07f, room.file.saturation, 0.12f);
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light[now]);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.glow[0]);
        full();
        glBindVertexArray(0);
        glUseProgram(0);
        glActiveTexture(GL_TEXTURE0);
        frames++;
        System.arraycopy(camera.viewProj(), 0, frame.lastViewProj, 0, 16);
    }

    private void fill(Camera c, double time, int w, int h) {
        Frame f = frame;
        if (frames == 0) System.arraycopy(c.viewProj(), 0, f.lastViewProj, 0, 16);
        System.arraycopy(c.viewProj(), 0, f.viewProj, 0, 16);
        System.arraycopy(c.view(), 0, f.view, 0, 16);
        System.arraycopy(M4.invert(c.viewProj()), 0, f.invViewProj, 0, 16);
        Frame.set(f.eye, c.x, c.y, c.z, time % 3600);
        Frame.set(f.screen, w, h, 1.0 / w, 1.0 / h);
        float[] k = Lamps.slices((float) c.far);
        Frame.set(f.clip, c.near, c.far, k[0], k[1]);
        Frame.set(f.cellGrid, Lamps.ACROSS, Lamps.DOWN, Lamps.DEEP, quality.lamps);
        RoomLight l = room.light;
        Frame.set(f.probeFrom, l.from[0], l.from[1], l.from[2], 0.4 * Math.max(l.step[0], l.step[2]));
        Frame.set(f.probeStep, 1 / l.step[0], 1 / l.step[1], 1 / l.step[2], 1);
        Frame.set(f.probeGrid, l.nx, l.ny, l.nz, 1);
        float[] s = room.file.sky;
        Frame.set(f.skyLow, s[0], s[1], s[2], 0);
        Frame.set(f.skyHigh, s[0], s[1], s[2], 0);
        RoomFile.Fog g = room.file.fog;
        Frame.set(f.fogGrid, quality.fogAcross, quality.fogDown, quality.fogDeep, 40);
        Frame.set(f.fogThick, g.thick(), g.low(), g.top(), g.drift());
        // (the kit counts a lamp's watts whole; here they are spread over a ball)
        Frame.set(f.fogColour, g.colour()[0], g.colour()[1], g.colour()[2], g.lit() / Lamp.WATTS);
        Frame.set(f.fogMore, g.ceiling(), frames, frames == 0 ? 0 : 0.9, beam);
        Frame.set(f.shadowMap, 1.0 / shadows.size, shadows.size, 0, quality.shade == 1 ? 1 : 1.5);
    }

    private void surfaces(float[] planes) {
        surface.use();
        surface.setMatrix("uModel", still);
        glBindVertexArray(room.shapes.vao);
        for (Shapes.Part p : room.shapes.parts) {
            if (p.surface.clear()) continue;
            begin();
            for (Shapes.Chunk c : p.chunks) if (seen(c, planes)) add(c);
            if (counts.position() == 0) continue;
            made(p);
            flush();
        }
    }

    /** What {@code p} is made of, for the surface shader. */
    private void made(Shapes.Part p) {
        Surface s = p.surface;
        boolean plain = p.pictures == null;
        surface.set("uStrip", s.fray, s.crease, s.uv ? 1 : 0, plain ? 1 : 0);
        surface.set("uLay", s.scale / s.metres, s.vary, s.bump, s.rough);
        surface.set("uAge", s.wet, s.moss, s.dust, s.grime);
        surface.set("uMore", s.wear, s.low, 1 - s.blend, s.metal);
        float[] c = plain ? s.colour : s.tint;
        surface.set("uTint", c[0], c[1], c[2]);
        surface.set("uGlow", s.glow[0], s.glow[1], s.glow[2], s.spark ? s.sparkScale : 0);
        surface.set("uGlowMore", s.sparkDark, 0, 0, 0);
        if (plain) return;
        Glsl.bind(Glsl.COLOUR, GL_TEXTURE_2D, p.pictures.colour);
        Glsl.bind(Glsl.BUMPS, GL_TEXTURE_2D, p.pictures.bumps);
        Glsl.bind(Glsl.ROUGH, GL_TEXTURE_2D, p.pictures.rough);
    }

    private void full() {
        glBindVertexArray(empty);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    /** The world's picture down to one sample a pixel. */
    private void resolve() {
        glBindFramebuffer(GL_FRAMEBUFFER, targets.lightFbo[now]);
        glViewport(0, 0, targets.width, targets.height);
        if (targets.samples > 0) {
            resolve.use();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, targets.mainLight);
            full();
            glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, 0);
        } else {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, targets.main);
            glBlitFramebuffer(0, 0, targets.width, targets.height, 0, 0, targets.width, targets.height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
        }
        if (quality.mirror > 0) {
            // smaller copies, for what a rough floor mirrors
            Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light[now]);
            glGenerateMipmap(GL_TEXTURE_2D);
        }
    }

    /** What spills over round bright things: the picture halved six times, and all of them added up again. */
    private void glow() {
        shrink.use();
        shrink.set("uMost", 60f);
        int from = targets.light[now], fw = targets.width, fh = targets.height;
        for (int i = 0; i < Targets.GLOW; i++) {
            glBindFramebuffer(GL_FRAMEBUFFER, targets.glowFbo[i]);
            glViewport(0, 0, targets.glowW[i], targets.glowH[i]);
            shrink.set("uTexel", 1f / fw, 1f / fh);
            Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, from);
            full();
            from = targets.glow[i];
            fw = targets.glowW[i];
            fh = targets.glowH[i];
        }
        grow.use();
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE);
        for (int i = Targets.GLOW - 2; i >= 0; i--) {
            glBindFramebuffer(GL_FRAMEBUFFER, targets.glowFbo[i]);
            glViewport(0, 0, targets.glowW[i], targets.glowH[i]);
            grow.set("uTexel", 1f / targets.glowW[i + 1], 1f / targets.glowH[i + 1]);
            Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.glow[i + 1]);
            full();
        }
        glDisable(GL_BLEND);
    }

    /** The last frame as light, before it was finished: three numbers a pixel, rows from the bottom up (for tools that measure it). */
    public float[] light() {
        float[] out = new float[targets.width * targets.height * 3];
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light[now]);
        glPixelStorei(GL_PACK_ALIGNMENT, 1);
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGB, GL_FLOAT, out);
        glBindTexture(GL_TEXTURE_2D, 0);
        glActiveTexture(GL_TEXTURE0);
        return out;
    }

    @Override
    public void close() {
        for (Shader s : new Shader[]{depth, seen, surface, resolve, shrink, grow, finish}) if (s != null) s.close();
        fog.close();
        flames.close();
        cards.close();
        if (contact != null) contact.close();
        if (targets != null) targets.close();
        frame.close();
        lamps.close();
        shadows.close();
        for (int t : new int[]{noise, noFog, noProbes, white}) glDeleteTextures(t);
        glDeleteVertexArrays(empty);
        MemoryUtil.memFree(counts);
        MemoryUtil.memFree(firsts);
    }
}
