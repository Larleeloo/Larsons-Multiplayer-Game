package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.M4;
import com.larsons.game.gfx.Shader;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws the looter-shooter's world: a {@link Scene} as its target picture has it, sixty times a second. (The arcade's own
 * rooms and people are drawn by {@link com.larsons.game.g3d.Renderer}, which this does not touch.)
 *
 * <p>A frame goes: the lamps are sorted into the cells of what the camera sees ({@link Lamps}); what moves is drawn into
 * its shadows ({@link Shadows}); the fog is lit ({@link Fog}); the depth of everything alone, and out of it the dark
 * corners ({@link Contact}); then every surface once in all its light ({@link WorldShaders}), pictures, glass and fire
 * over it; and the picture is finished - glow, exposure, tone. How much of each is {@link Quality}'s to say.
 *
 * <p>Everything here is for the window's thread. It binds what it needs and leaves the usual state behind: no depth
 * test, no blending, the framebuffer it drew into.
 */
public final class WorldRenderer implements AutoCloseable {

    static final float NEAR = 0.05f;
    /** For how many lamps the room's shadows are drawn in one frame, once a room is on: a gun dropped lights up at once. */
    private static final int A_FRAME = 2;

    public final Quality quality;
    private final Shader depth, seen, torn, surface, resolve, shrink, grow, finish;
    private final Frame frame = new Frame();
    private final Lamps lamps = new Lamps();
    private final Shadows shadows;
    private final Fog fog;
    private final Flames flames;
    private final Cards cards;
    private final Contact contact;
    private final Timers timers = new Timers();
    private final int noise, empty, noProbes, white;
    private final float[] still = M4.identity();
    private IntBuffer counts = MemoryUtil.memAllocInt(1024);
    private PointerBuffer firsts = MemoryUtil.memAllocPointer(1024);

    private Targets targets;
    private int now;                        // which of the two light pictures is this frame's
    private long frames;                    // since the last cut
    private Scene scene;
    private final List<Lamp> lit = new ArrayList<>();
    private final Set<Lamp> placed = new HashSet<>();
    private final List<Integer> moving = new ArrayList<>();       // blocks for the lamps things move in
    private float beam;                     // how much of the moon's light hangs in the fog
    private float[] moonMatrix;             // what the moon sees, and the tile things that move in it are drawn into
    private int[] moonMoves;
    private int moonTile;
    private int drawn;                      // triangles this frame

    public WorldRenderer(Quality q) {
        quality = q;
        depth = WorldShaders.depth();
        seen = WorldShaders.seen();
        torn = WorldShaders.seenTorn();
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
        noProbes = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, noProbes);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA16F, 1, 1, 1, 0, GL_RGBA, GL_FLOAT, new float[4]);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_3D, 0);
        white = Targets.texture(GL_RGBA8, 1, 1, GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D, white);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_FLOAT, new float[]{1, 1, 1, 1});
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    // ------------------------------------------------------------------------------------------------ a scene

    /** Draw {@code s} from now on: what stands still in it is drawn into every lamp's shadows here, once. */
    public void enter(Scene s) {
        scene = s;
        Room r = s.room;
        shadows.clear();
        moving.clear();
        placed.clear();
        lit.clear();
        s.lamps(lit);
        for (Lamp l : lit) {
            l.tile = l.moving = Lamp.NOT_YET;
        }
        shadows.begin();
        depth.use();
        depth.setMatrix("uModel", still);
        moon(r);
        for (int i = 0; i < quality.moving; i++) {
            int b = shadows.lamp(quality.lampShadow);
            if (b >= 0) moving.add(b);
        }
        List<Lamp> by = new ArrayList<>(lit);
        by.sort((a, b) -> Float.compare(b.watts, a.watts));
        for (Lamp l : by) place(l);
        shadows.end();
        glUseProgram(0);
        flames.set(r.file.flames);
        cards.set(r.folder, r.file.cards);
        cut();
    }

    /** What was seen a frame ago says nothing of what is seen now: the camera has jumped. */
    public void cut() {
        frames = 0;
    }

    /** A lamp's place in the shadow map, with the room's shadows in it. */
    private void place(Lamp l) {
        l.tile = -1;
        l.moving = -1;
        placed.add(l);
        if (!l.shadow) return;
        int n = l.watts >= 20 ? quality.lampShadow : l.watts >= 8 ? quality.lampShadow * 3 / 4 : quality.lampShadow / 2;
        l.tile = l.aimed() ? shadows.aimed(n * 3) : shadows.lamp(n);
        if (l.tile >= 0) shadows.draw(l.tile, l, this::casters);
    }

    /** The room's moonlight: a lamp far above that shines through a hole, or out of the whole sky. */
    private void moon(Room r) {
        frame.moonWay[3] = 0;
        frame.movesBox[2] = 0;
        beam = 0;
        moonMatrix = null;
        RoomFile.Moon m = r.file.moon;
        if (m == null) return;
        float[] a = m.from(), b = m.to();
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double half = Math.toRadians(m.cone()) / 2;
        int n = Math.min(quality.moonShadow, 1024);
        int[] at = shadows.take(n, n);
        float[] v = M4.lookAt(a[0], a[1], a[2], b[0], b[1], b[2], Math.abs(dy) > 0.95 * d ? 1 : 0, Math.abs(dy) > 0.95 * d ? 0 : 1, 0);
        moonMatrix = M4.mul(M4.perspective(half * 2 * 1.02, 1, d * 0.3, d * 1.6), v);
        shadows.tile(at[0], at[1], n, n);
        casters(moonMatrix, new float[]{b[0], b[1], b[2]}, 1e6f);
        Frame.set(frame.moonWay, a[0], a[1], a[2], 2);
        float k = m.watts() * Lamp.WATTS;
        // the lamp's own width makes a soft edge: as wide, in the picture of distances, as it would be a few metres below a hole
        double soft = m.soft() * 0.35, texel = 2 * Math.tan(half) * d / n;
        Frame.set(frame.moonColour, m.colour()[0] * k, m.colour()[1] * k, m.colour()[2] * k, Math.min(24, soft / texel));
        Frame.set(frame.moonCone, dx / d, dy / d, dz / d, Math.cos(half));
        // (the kit says how bright the beam is where it is seen, about four fifths of the way down)
        beam = (float) (r.file.fog.beam() * 0.45 * d * d / k);
        System.arraycopy(shadows.map(moonMatrix, at[0], at[1], n, n), 0, frame.moonMap, 0, 16);
        box(frame.moonBox, at, n);
        moonTile = n / 2;
        moonMoves = quality.moving > 0 ? shadows.take(moonTile, moonTile) : null;
    }

    private void box(float[] out, int[] at, int n) {
        float s = 1f / shadows.size;
        Frame.set(out, (at[0] + 1) * s, (at[1] + 1) * s, (at[0] + n - 1) * s, (at[1] + n - 1) * s);
    }

    /** Everything of the room near {@code at} that {@code matrix} sees, as distances. */
    private void casters(float[] matrix, float[] at, float reach) {
        depth.setMatrix("uMatrix", matrix);
        Shapes s = scene.room.shapes;
        glBindVertexArray(s.vao);
        float[] planes = planes(matrix);
        begin();
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear()) continue;
            for (Shapes.Chunk c : p.chunks) if (near(c, at, reach) && sees(planes, c)) add(c);
        }
        flush();
    }

    /** Everything that can move near {@code at} that {@code matrix} sees, as distances. */
    private void movers(float[] matrix, float[] at, float reach) {
        depth.setMatrix("uMatrix", matrix);
        float[] planes = planes(matrix), m = new float[3];
        for (Thing t : scene.things) {
            if (!t.shown || !t.casts) continue;
            t.middle(m);
            float dx = m[0] - at[0], dy = m[1] - at[1], dz = m[2] - at[2], far = reach + t.prop.reach;
            if (dx * dx + dy * dy + dz * dz > far * far || !sees(planes, m, t.prop.reach)) continue;
            depth.setMatrix("uModel", t.matrix);
            solid(t.prop.shapes, null);
        }
        depth.setMatrix("uModel", still);
    }

    // ------------------------------------------------------------------------------------------------ what is seen

    private static boolean near(Shapes.Chunk c, float[] at, float reach) {
        float d = 0;
        for (int i = 0; i < 3; i++) {
            float o = Math.max(0, Math.max(c.lo()[i] - at[i], at[i] - c.hi()[i]));
            d += o * o;
        }
        return d < reach * reach;
    }

    /** The six planes of what a matrix sees, each of unit length (as {@link Camera} has them). */
    static float[] planes(float[] m) {
        float[] p = new float[24];
        for (int i = 0; i < 6; i++) {
            int row = i / 2;
            float s = i % 2 == 0 ? 1 : -1;
            for (int k = 0; k < 4; k++) p[i * 4 + k] = m[k * 4 + 3] + s * m[k * 4 + row];
            float l = (float) Math.sqrt(p[i * 4] * p[i * 4] + p[i * 4 + 1] * p[i * 4 + 1] + p[i * 4 + 2] * p[i * 4 + 2]);
            for (int k = 0; k < 4; k++) p[i * 4 + k] /= l;
        }
        return p;
    }

    static boolean sees(float[] p, Shapes.Chunk c) {
        for (int i = 0; i < 24; i += 4) {
            float x = p[i] > 0 ? c.hi()[0] : c.lo()[0], y = p[i + 1] > 0 ? c.hi()[1] : c.lo()[1], z = p[i + 2] > 0 ? c.hi()[2] : c.lo()[2];
            if (p[i] * x + p[i + 1] * y + p[i + 2] * z + p[i + 3] < 0) return false;
        }
        return true;
    }

    static boolean sees(float[] p, float[] at, float reach) {
        for (int i = 0; i < 24; i += 4) if (p[i] * at[0] + p[i + 1] * at[1] + p[i + 2] * at[2] + p[i + 3] < -reach) return false;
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
        drawn += c.count() / 3;
    }

    private void flush() {
        counts.flip();
        firsts.flip();
        if (counts.hasRemaining()) glMultiDrawElements(GL_TRIANGLES, counts, GL_UNSIGNED_INT, firsts);
        begin();
    }

    /** All of {@code s} that is not glass, as far as {@code planes} see it (null: whatever), with the shader in use. */
    private void solid(Shapes s, float[] planes) {
        glBindVertexArray(s.vao);
        begin();
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear()) continue;
            for (Shapes.Chunk c : p.chunks) if (planes == null || sees(planes, c)) add(c);
        }
        flush();
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /** One frame of {@code s} from {@code camera} at {@code time} (seconds), {@code width} by {@code height}, into {@code target}. */
    public void draw(Scene s, Camera camera, double time, int width, int height, int target) {
        int w = Math.max(16, Math.round(width * quality.scale)), h = Math.max(16, Math.round(height * quality.scale));
        if (targets == null || targets.width != w || targets.height != h) {
            if (targets != null) targets.close();
            targets = new Targets(w, h, quality.samples);
            cut();
        }
        drawn = 0;
        if (s != scene) enter(s);
        Room room = s.room;
        now ^= 1;
        camera.near = NEAR;
        camera.far = 120;
        camera.update(width / (double) height);
        float tanY = (float) Math.tan(camera.fovY / 2), tanX = tanY * width / height;
        lit.clear();
        s.lamps(lit);
        for (int i = 0; i < lit.size(); i++) lit.get(i).burn(time, i);

        timers.begin("shadows");
        shadows(camera);
        fill(camera, time, w, h);
        lamps.sort(lit, camera.view(), tanX, tanY, (float) camera.far, quality.lamps, shadows);
        frame.send();
        lamps.bind();
        Glsl.bind(Glsl.NOISE, GL_TEXTURE_3D, noise);
        Glsl.bind(Glsl.SHADOWS, GL_TEXTURE_2D, shadows.texture);
        Glsl.bind(Glsl.PROBES, GL_TEXTURE_3D, room.grid == 0 ? noProbes : room.grid);
        timers.begin("fog");
        fog.draw(empty);
        Glsl.bind(Glsl.FOG_UNIT, GL_TEXTURE_3D, fog.sum);

        // the depth alone first, so that each pixel is lit once, and what lies beside it is known before it is
        timers.begin("depth");
        float[] planes = planes(camera.viewProj());
        List<Thing> things = things(planes);
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        glClearColor(room.file.sky[0], room.file.sky[1], room.file.sky[2], 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        depths(room.shapes, planes, still);
        for (Thing t : things) depths(t.prop.shapes, null, t.matrix);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, targets.main);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, targets.depthFbo);
        glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        int open = white;
        if (contact != null) {
            timers.begin("corners");
            open = contact.draw(targets.depth, w, h, tanX, tanY, empty);
        }

        timers.begin("surfaces");
        Glsl.bind(Glsl.CONTACT, GL_TEXTURE_2D, open);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, targets.depth);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.light[now ^ 1]);
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(false);
        surface.use();
        surfaces(room.shapes, planes, still, false);
        for (Thing t : things) surfaces(t.prop.shapes, null, t.matrix, false);
        glDepthMask(true);

        timers.begin("fire");
        cards.draw(camera.x, camera.y, camera.z);
        surface.use();
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        surfaces(room.shapes, planes, still, true);
        for (Thing t : things) surfaces(t.prop.shapes, null, t.matrix, true);
        glDepthMask(true);
        glDisable(GL_BLEND);
        flames.draw();
        glDisable(GL_DEPTH_TEST);

        timers.begin("finish");
        resolve();
        glow();
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        glViewport(0, 0, width, height);
        finish.use();
        finish.set("uFinish", room.file.exposure, 0.07f, room.file.saturation, 0.12f);
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light[now]);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.glow[0]);
        full();
        timers.next();
        glBindVertexArray(0);
        glUseProgram(0);
        glActiveTexture(GL_TEXTURE0);
        frames++;
        System.arraycopy(camera.viewProj(), 0, frame.lastViewProj, 0, 16);
    }

    /** The things that can be seen. */
    private List<Thing> things(float[] planes) {
        List<Thing> out = new ArrayList<>();
        float[] m = new float[3];
        for (Thing t : scene.things) {
            if (!t.shown) continue;
            t.middle(m);
            if (sees(planes, m, t.prop.reach)) out.add(t);
        }
        return out;
    }

    /** New lamps' shadows, and those of what moves for the lamps where they show most. */
    private void shadows(Camera camera) {
        // lamps that have gone out give their places back
        if (placed.size() > lit.size() || !placed.containsAll(lit)) {
            Set<Lamp> here = new HashSet<>(lit);
            placed.removeIf(l -> {
                if (here.contains(l)) return false;
                if (l.tile >= 0) shadows.free(l.tile);
                l.tile = l.moving = Lamp.NOT_YET;
                return true;
            });
        }
        boolean begun = false;
        int left = A_FRAME;
        for (Lamp l : lit) {
            if (l.tile != Lamp.NOT_YET || left == 0) continue;
            if (!begun) begun = draw();
            place(l);
            left--;
        }
        // where things that move show most: bright lamps near them, near the eye
        for (Lamp l : lit) l.moving = -1;
        if (!moving.isEmpty()) {
            List<Lamp> by = new ArrayList<>();
            List<Float> how = new ArrayList<>();
            float[] m = new float[3];
            for (Lamp l : lit) {
                if (l.tile < 0) continue;
                float score = 0;
                for (Thing t : scene.things) {
                    if (!t.shown || !t.casts || t.lamp == l) continue;
                    t.middle(m);
                    double d = Math.sqrt((m[0] - l.x) * (m[0] - l.x) + (m[1] - l.y) * (m[1] - l.y) + (m[2] - l.z) * (m[2] - l.z)) - t.prop.reach;
                    if (d > l.reach) continue;
                    double e = (m[0] - camera.x) * (m[0] - camera.x) + (m[1] - camera.y) * (m[1] - camera.y) + (m[2] - camera.z) * (m[2] - camera.z);
                    score += (float) (l.watts / (Math.max(d, 0.4) * Math.max(d, 0.4)) / (4 + e));
                }
                if (score <= 0) continue;
                int i = 0;
                while (i < how.size() && how.get(i) >= score) i++;
                how.add(i, score);
                by.add(i, l);
            }
            for (int i = 0; i < Math.min(by.size(), moving.size()); i++) {
                Lamp l = by.get(i);
                l.moving = moving.get(i);
                if (!begun) begun = draw();
                shadows.draw(l.moving, l, this::movers);
            }
            frame.movesBox[2] = 0;
            if (moonMatrix != null && moonMoves != null) {
                float[] planes = planes(moonMatrix);
                boolean any = false;
                for (Thing t : scene.things) {
                    t.middle(m);
                    any |= t.shown && t.casts && sees(planes, m, t.prop.reach);
                }
                if (any) {
                    if (!begun) begun = draw();
                    shadows.tile(moonMoves[0], moonMoves[1], moonTile, moonTile);
                    movers(moonMatrix, new float[]{(float) camera.x, (float) camera.y, (float) camera.z}, 1e6f);
                    System.arraycopy(shadows.map(moonMatrix, moonMoves[0], moonMoves[1], moonTile, moonTile), 0, frame.movesMap, 0, 16);
                    box(frame.movesBox, moonMoves, moonTile);
                }
            }
        }
        if (begun) shadows.end();
    }

    private boolean draw() {
        shadows.begin();
        depth.use();
        depth.setMatrix("uModel", still);
        return true;
    }

    private void fill(Camera c, double time, int w, int h) {
        Frame f = frame;
        Room room = scene.room;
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

    /** The depth of {@code s} as the camera sees it. */
    private void depths(Shapes s, float[] planes, float[] matrix) {
        glBindVertexArray(s.vao);
        seen.use();
        seen.setMatrix("uModel", matrix);
        begin();
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear() || p.surface.fray > 0) continue;
            for (Shapes.Chunk c : p.chunks) if (planes == null || sees(planes, c)) add(c);
        }
        flush();
        for (Shapes.Part p : s.parts) {
            if (p.surface.fray <= 0) continue;
            torn.use();
            torn.setMatrix("uModel", matrix);
            torn.set("uStrip", p.surface.fray, 0, 0, 0);
            for (Shapes.Chunk c : p.chunks) if (planes == null || sees(planes, c)) add(c);
            flush();
        }
    }

    /** The surfaces of {@code s} in their light, or its glass. */
    private void surfaces(Shapes s, float[] planes, float[] matrix, boolean glass) {
        boolean bound = false;
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear() != glass) continue;
            begin();
            for (Shapes.Chunk c : p.chunks) if (planes == null || sees(planes, c)) add(c);
            if (counts.position() == 0) continue;
            if (!bound) {
                glBindVertexArray(s.vao);
                surface.setMatrix("uModel", matrix);
                bound = true;
            }
            made(p);
            flush();
        }
    }

    /** What {@code p} is made of, for the surface shader. */
    private void made(Shapes.Part p) {
        Surface s = p.surface;
        boolean plain = p.pictures == null;
        surface.set("uStrip", s.fray, s.crease, s.uv ? 1 : 0, s.glass ? 2 : plain ? 1 : 0);
        surface.set("uLay", s.scale / s.metres, s.vary, s.bump, s.rough);
        surface.set("uAge", s.wet, s.moss, s.dust, s.grime);
        surface.set("uMore", s.wear, s.low, 1 - s.blend, s.metal);
        float[] c = plain ? s.colour : s.tint;
        if (s.glass) surface.set("uTint", 0f, 0f, 0f);
        else surface.set("uTint", c[0], c[1], c[2]);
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

    // ------------------------------------------------------------------------------------------------ for who measures

    /** How long the card takes over each part of a frame, milliseconds, in the order they are drawn. */
    public List<Map.Entry<String, Double>> times() {
        return timers.read();
    }

    /** How many triangles the last frame drew, all passes together. */
    public int triangles() {
        return drawn;
    }

    /** The last frame as light, before it was finished: three numbers a pixel, rows from the bottom up. */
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
        for (Shader s : new Shader[]{depth, seen, torn, surface, resolve, shrink, grow, finish}) if (s != null) s.close();
        if (targets != null) targets.close();
        frame.close();
        lamps.close();
        shadows.close();
        fog.close();
        flames.close();
        cards.close();
        if (contact != null) contact.close();
        timers.close();
        for (int t : new int[]{noise, noProbes, white}) glDeleteTextures(t);
        glDeleteVertexArrays(empty);
        MemoryUtil.memFree(counts);
        MemoryUtil.memFree(firsts);
    }
}
