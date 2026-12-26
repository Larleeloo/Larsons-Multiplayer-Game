package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.M4;
import com.larsons.game.gfx.Shader;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws the looter-shooter's world: a {@link Scene} as its target picture has it, sixty times a second. (The arcade's own
 * rooms and people are drawn by {@link com.larsons.game.g3d.Renderer}, which this does not touch.)
 *
 * <p>A frame goes: the lamps are sorted into the cells of what the camera sees ({@link Lamps}); what moves is drawn into
 * its shadows ({@link Shadows}); the fog is lit ({@link Fog}); the depth of everything alone, and out of it the dark
 * corners ({@link Contact}); then every surface once in all its light ({@link WorldShaders}), pictures, glass and fire
 * over it; the picture comes to rest ({@link Settle}), what is in the air is laid over it, and it is finished - glow,
 * exposure, tone. How much of each is {@link Quality}'s to say.
 *
 * <p>Everything here is for the window's thread. It binds what it needs and leaves the usual state behind: no depth
 * test, no blending, the framebuffer it drew into.
 */
public final class WorldRenderer implements AutoCloseable {

    static final float NEAR = 0.05f;
    /** How far the camera sees under a roof and out of doors; and as far as the first at least lamps are told apart ({@link #deep}). */
    private static final float FAR = 120, FAR_OUT = 1000;
    /** For about how many lamps the room's shadows are drawn in one frame, once a room is on: as the player walks on, others count more than those that did. */
    private static final int A_FRAME = 2;
    /** How much crisper the finished picture is made, for {@link Settle} softens it a little (an eighth is little, a fifth a lot). */
    private static final float SHARP = 0.14f;

    public final Quality quality;
    /** Of what stands in many places ({@link Copies}): the same as those of one. */
    private final Shader manyDepth, manySeen, manyTorn, manySurface;
    private final Shader depth, seen, torn, blades, moved, surface, ground, grass, marked, sky, ghost, veil, through, kept, resolve, shrink, grow, finish;
    private final Frame frame = new Frame();
    private final Lamps lamps = new Lamps();
    private final Shadows shadows;
    private final Fog fog;
    private final Flames flames;
    private final Particles particles;
    private final Rain drops;
    private final Marks marks;
    private final Cards cards;
    private final People people;
    private final Streaks.Drawn streaks;
    private final Puffs.Drawn puffs;
    private final Stains.Drawn stains;
    private final Bubbles.Drawn bubbles;
    private final Contact contact;
    private final Settle settle;
    private final Timers timers = new Timers();
    private final int noise, empty, noProbes, white;
    private final float[] still = M4.identity();
    private IntBuffer counts = MemoryUtil.memAllocInt(1024);
    private PointerBuffer firsts = MemoryUtil.memAllocPointer(1024);

    private Targets targets;
    private int now;                        // which of the two kept pictures is this frame's
    private long frames;                    // since the last cut
    private Scene scene;
    /** How hard it rains: as the room says, unless told otherwise. */
    public float rain;
    /** The picture's size to what {@link #quality} says (the settings' Resolution). */
    public float scale = 1;
    /** What the player has the picture's colour made. */
    public Look look = Look.PLAIN;

    /**
     * The player's own colour settings, over the room's: brightness added, contrast and saturation (1: as it is), gamma (2.2 is
     * a screen's), how much of the glow there is (1: all), help for colour vision (0 none, 1 red-weak, 2 green-weak, 3 blue-weak).
     */
    public record Look(float brightness, float contrast, float saturation, float gamma, float glow, int vision) {
        public static final Look PLAIN = new Look(0, 1, 1, 2.2f, 1, 0);
    }

    private final List<Lamp> lit = new ArrayList<>();
    /** The same, those first that count most from where the camera is ({@link LampPlaces#rank}); and those with a new place in the shadow map. */
    private final List<Lamp> ranked = new ArrayList<>(), changed = new ArrayList<>();
    /** The lamps of this room have not been given their places yet. */
    private boolean fresh;
    /** How far off lamps are told apart: as far as the room goes on. */
    private float deep = FAR;
    private final List<Integer> moving = new ArrayList<>();       // blocks for the lamps things move in
    private float beam;                     // how much of the moon's light hangs in the fog
    private float[] moonMatrix;             // what the moon sees, and the tile things that move in it are drawn into
    private int[] moonMoves;
    private int moonTile;
    private float[] moonWay;                // toward the moon over a room without a roof (null: it shines through a hole)
    /** How far round the player what moves has fine shadows in that moon's light, metres, and in a large room how far any at all. */
    private static final float MOON_MOVES = 13, MOON_FAR_MOVES = 52;
    /**
     * Where a room is much wider than this one picture of its shadows is too coarse: then what lies as near as this has a
     * finer one, drawn again when the player has gone so far from where it was drawn last.
     */
    private static final float MOON_NEAR = 45, MOON_AGAIN = 8;
    private int[] moonNear, moonFarMoves;   // where those are drawn (null: this room needs neither)
    private float moonLow, moonHigh;        // how far along the moon's way anything lies that throws a shadow
    private final double[] moonDrawn = new double[3];
    private float[] above;                  // from the world to its picture from straight above (null: it has a roof)
    private final float[] aboveBox = new float[4], aboveTop = new float[2];
    private boolean overhead;               // that is what is being drawn: grass is not in the rain's way
    private final float[] feet = new float[Grass.FEET * 4];     // who stands in the grass, and how many
    private int trod;
    private int drawn;                      // triangles this frame

    public WorldRenderer(Quality q) {
        quality = q;
        depth = WorldShaders.depth(false);
        seen = WorldShaders.seen(false);
        torn = WorldShaders.seenTorn(false);
        manyDepth = WorldShaders.depth(true);
        manySeen = WorldShaders.seen(true);
        manyTorn = WorldShaders.seenTorn(true);
        manySurface = WorldShaders.surface(q, true);
        blades = WorldShaders.grassSeen();
        grass = WorldShaders.grass(q);
        moved = WorldShaders.moved();
        surface = WorldShaders.surface(q, false);
        ground = WorldShaders.ground(q);
        marked = WorldShaders.marks(q);
        sky = WorldShaders.sky(q);
        ghost = WorldShaders.ghost(q);
        veil = WorldShaders.veil(q);
        through = WorldShaders.through(q);
        kept = WorldShaders.kept();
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
        particles = new Particles(q);
        drops = new Rain(q);
        marks = new Marks();
        cards = new Cards();
        people = new People(q);
        streaks = new Streaks.Drawn();
        puffs = new Puffs.Drawn();
        stains = new Stains.Drawn();
        bubbles = new Bubbles.Drawn();
        contact = q.contact > 0 ? new Contact(q) : null;
        settle = new Settle(q);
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

    /** Draw {@code s} from now on: what stands still in it is drawn into its lamps' shadows with the next frame, once. */
    public void enter(Scene s) {
        scene = s;
        Room r = s.room;
        r.light(quality);
        rain = r.file.rain;
        deep = Math.max(FAR, Math.max(r.hi[0] - r.lo[0], r.hi[2] - r.lo[2]));
        shadows.places.clear();
        moving.clear();
        lit.clear();
        s.lamps(lit);
        for (Lamp l : lit) l.tile = l.moving = -1;
        fresh = true;
        shadows.begin();
        depth.use();
        depth.setMatrix("uModel", still);
        moon(r);
        above(r);
        for (int i = 0; i < quality.moving; i++) {
            int b = shadows.places.block(quality.lampShadow, false, 0);
            if (b >= 0) moving.add(b);
        }
        shadows.end();
        glUseProgram(0);
        flames.set(r.file.flames);
        particles.set(r.file.flames, r.file.beam);
        marks.clear();
        cards.set(r.folder, r.file.cards);
        cut();
    }

    /** For how many lamps the shadows are drawn in a frame for a {@link #glimpse}, and how many frames that then comes to rest over. */
    private static final int GLIMPSED = 8, RESTS = 8;
    /** ... and how often it waits for grass that is not there yet. */
    private static final int WAITS = 240;
    private int waited;

    /**
     * Make a picture of {@code s} as one sees it from {@code camera}, who stands in one of its doors. It takes a while, so it is made a little at a time
     * and nobody stumbles over it: call this once a frame until it says that it is done. (Not with the renderer that draws the room one is in.)
     */
    public boolean glimpse(Scene s, Camera camera, double time, Glimpse into) {
        if (s != scene) {
            enter(s);
            waited = 0;
            return false;
        }
        if (fresh) {
            if (shade(camera, GLIMPSED)) shadows.end();
            glUseProgram(0);
            if (fresh) return false;
        }
        camera.fovY = 2 * Math.atan(Glimpse.UP);
        look(s, camera, time, into.width, into.height, 1);
        if (s.room.grass != null && s.room.grass.comes() && waited++ < WAITS) {
            // (how it looked without is of no use to what comes next)
            cut();
            return false;
        }
        if (frames < RESTS) return false;
        into.exposure = s.room.file.exposure;
        into.begin();
        kept.use();
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, targets.depth);
        full();
        into.done();
        rest();
        return true;
    }

    /** Leave it as whoever draws next expects it. */
    private void rest() {
        glBindVertexArray(0);
        glUseProgram(0);
        glActiveTexture(GL_TEXTURE0);
    }

    /**
     * A shot meets the room: from (x, y, z) along the unit vector (dx, dy, dz), {@code time} as {@link #draw} counts it. It
     * leaves its mark there and sparks and chips fly; {@code h} is told where. False: it met nothing within {@code reach} metres.
     */
    public boolean shot(double x, double y, double z, double dx, double dy, double dz, float reach, Bvh.Hit h, double time) {
        Room r = scene == null ? null : scene.room;
        if (r == null || !r.rays.hit((float) x, (float) y, (float) z, (float) dx, (float) dy, (float) dz, reach, h)) return false;
        float side = h.back ? -1 : 1;
        float[] at = {(float) (x + dx * h.t), (float) (y + dy * h.t), (float) (z + dz * h.t)}, way = {h.nx * side, h.ny * side, h.nz * side};
        if (marks.add(r, h, at, way)) particles.shot(at, way, time);
        return true;
    }

    /**
     * The mark of a shot somebody else has traced, and its sparks: it met triangle {@code triangle} of {@link Room#rays} at
     * {@code at}, which faces {@code way} there (unit length, toward where the shot came from).
     */
    public void mark(float[] at, float[] way, int triangle, double time) {
        Bvh.Hit h = new Bvh.Hit();
        h.triangle = triangle;
        if (scene != null && marks.add(scene.room, h, at, way)) particles.shot(at, way, time);
    }

    /** What was seen a frame ago says nothing of what is seen now: the camera has jumped. */
    public void cut() {
        frames = 0;
    }

    /**
     * Give those lamps their places in the shadow map that count most from where {@code camera} is, with the room's shadows in them; about {@code some} of them
     * at most, and {@link #fresh} says whether there are more. True: something was drawn.
     */
    private boolean shade(Camera camera, int some) {
        ranked.clear();
        ranked.addAll(lit);
        changed.clear();
        shadows.places.rank(ranked, camera.x, camera.y, camera.z);
        if (shadows.places.share(ranked, quality.lampShadow, some, changed)) fresh = false;
        if (changed.isEmpty()) return false;
        draw();
        for (Lamp l : changed) {
            // (half a texel of its picture)
            coarse(0, (l.aimed() ? l.spread() : 1) / Math.abs(shadows.box(l.tile, l.aimed())[3]));
            shadows.draw(l.tile, l, this::casters);
        }
        return true;
    }

    /** The room's moonlight: a lamp far above that shines through a hole, or the moon over it all. */
    private void moon(Room r) {
        frame.moonWay[3] = 0;
        frame.movesBox[2] = frame.nearBox[2] = frame.farMovesBox[2] = 0;
        beam = 0;
        moonMatrix = null;
        moonWay = null;
        moonMoves = moonNear = moonFarMoves = null;
        if (r.file.beam != null) beam(r.file.beam, r.file.fog.beam());
        else if (r.file.moon != null) moonOver(r);
        // (out of doors the moon is the one lamp there is, and people without a shadow would seem to float)
        if (moonMatrix == null || quality.moving == 0 && moonWay == null) return;
        moonTile = moonWay == null ? Math.min(quality.moonShadow, 1024) / 2 : quality.moonShadow / 2;
        moonMoves = shadows.take(moonTile, moonTile);
        if (moonNear != null) moonFarMoves = shadows.take(moonTile, moonTile);
    }

    private void beam(RoomFile.Beam m, float strength) {
        float[] a = m.from(), b = m.to();
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double half = Math.toRadians(m.cone()) / 2;
        int n = Math.min(quality.moonShadow, 1024);
        int[] at = shadows.take(n, n);
        float[] v = M4.lookAt(a[0], a[1], a[2], b[0], b[1], b[2], Math.abs(dy) > 0.95 * d ? 1 : 0, Math.abs(dy) > 0.95 * d ? 0 : 1, 0);
        moonMatrix = M4.mul(M4.perspective(half * 2 * 1.02, 1, d * 0.3, d * 1.6), v);
        shadows.tile(at[0], at[1], n, n);
        coarse(0.01, 0);
        casters(moonMatrix, new float[]{b[0], b[1], b[2]}, 1e6f);
        Frame.set(frame.moonWay, a[0], a[1], a[2], 2);
        float k = m.watts() * Lamp.WATTS;
        // the lamp's own width makes a soft edge: as wide, in the picture of distances, as it would be a few metres below a hole
        double soft = m.soft() * 0.35, texel = 2 * Math.tan(half) * d / n;
        Frame.set(frame.moonColour, m.colour()[0] * k, m.colour()[1] * k, m.colour()[2] * k, Math.min(24, soft / texel));
        Frame.set(frame.moonCone, dx / d, dy / d, dz / d, Math.cos(half));
        // (how bright its shaft is, is said for where it is seen; without a width of its own that is about four fifths of the way down)
        beam = (float) (m.shaft() > 0 ? strength / k : strength * 0.45 * d * d / k);
        fog.shaft = m.shaft();
        System.arraycopy(shadows.map(moonMatrix, at[0], at[1], n, n), 0, frame.moonMap, 0, 16);
        box(frame.moonBox, at, n, n);
    }

    /** The moon over a room without a roof: the part of it people are in is drawn as the moon sees it, once. */
    private void moonOver(Room r) {
        RoomFile.Moon m = r.file.moon;
        float[] w = moonWay = m.toward(), lo = r.file.area == null ? r.lo : r.file.area.from(), hi = r.file.area == null ? r.hi : r.file.area.to();
        // turned about the way it shines so that as little of its picture as may be is wasted
        float[] best = null;
        double least = Double.MAX_VALUE;
        for (int turn = 0; turn < 90; turn++) {
            float[] a = across(w, Math.toRadians(turn)), e = extent(a, lo, hi);
            double size = Math.max(e[1] - e[0], e[3] - e[2]);
            if (size < least) {
                least = size;
                best = a;
            }
        }
        float[] e = extent(best, lo, hi), all = extent(best, r.lo, r.hi);
        int n = quality.moonShadow;
        int[] at = shadows.take(n, n);
        double half = Math.max(e[1] - e[0], e[3] - e[2]) / 2 * 1.01;
        // (what stands outside but in between throws its shadow in as well)
        moonLow = all[4];
        moonHigh = Math.min(all[5], e[5] + 150);
        moonMatrix = flat(best, (e[0] + e[1]) / 2, (e[2] + e[3]) / 2, half, moonLow, moonHigh);
        shadows.tile(at[0], at[1], n, n);
        double texel = 2 * half / n;
        coarse(texel / 2, 0);
        casters(moonMatrix, new float[]{(lo[0] + hi[0]) / 2, (lo[1] + hi[1]) / 2, (lo[2] + hi[2]) / 2}, 1e6f);
        Frame.set(frame.moonWay, w[0], w[1], w[2], 1);
        float[] c = m.colour();
        // as soft as it would be behind something three metres off
        Frame.set(frame.moonColour, c[0] * m.power(), c[1] * m.power(), c[2] * m.power(), soft(m, texel));
        Frame.set(frame.moonCone, -w[0], -w[1], -w[2], texel);
        System.arraycopy(shadows.map(moonMatrix, at[0], at[1], n, n), 0, frame.moonMap, 0, 16);
        box(frame.moonBox, at, n, n);
        if (half < MOON_NEAR * 1.5) return;
        moonNear = shadows.take(n, n);
        moonDrawn[0] = Double.NaN;
        double fine = 2 * MOON_NEAR / n;
        Frame.set(frame.moonMore, soft(m, fine), fine, 4 * MOON_FAR_MOVES / n, 0);
    }

    /** How wide the edge of a shadow is in the moon's light, in texels {@code texel} metres wide. */
    private static double soft(RoomFile.Moon m, double texel) {
        return Math.max(1.5, Math.min(24, 3 * m.wide() / texel * 0.5));
    }

    /** The finer picture of the moon's shadows round the player, if it is time to draw it again. */
    private boolean moonNear(Camera c, boolean begun) {
        if (moonNear == null) return begun;
        double dx = c.x - moonDrawn[0], dy = c.y - moonDrawn[1], dz = c.z - moonDrawn[2];
        if (dx * dx + dy * dy + dz * dz < MOON_AGAIN * MOON_AGAIN) return begun;
        moonDrawn[0] = c.x;
        moonDrawn[1] = c.y;
        moonDrawn[2] = c.z;
        if (!begun) begun = draw();
        int n = quality.moonShadow;
        float[] a = across(moonWay, 0);
        double texel = 2 * MOON_NEAR / n, x = a[0] * c.x + a[1] * c.y + a[2] * c.z, y = a[3] * c.x + a[4] * c.y + a[5] * c.z;
        // (by whole texels, so that what stands still keeps the shadow it had)
        float[] matrix = flat(a, Math.rint(x / texel) * texel, Math.rint(y / texel) * texel, MOON_NEAR, moonLow, moonHigh);
        shadows.tile(moonNear[0], moonNear[1], n, n);
        coarse(texel / 2, 0);
        casters(matrix, new float[]{(float) c.x, (float) c.y, (float) c.z}, 1e6f);
        System.arraycopy(shadows.map(matrix, moonNear[0], moonNear[1], n, n), 0, frame.nearMap, 0, 16);
        box(frame.nearBox, moonNear, n, n);
        return begun;
    }

    /** The room from straight above, for the rain: where it comes down, and what it meets there. */
    private void above(Room r) {
        above = null;
        if (r.file.moon == null || r.light == null) return;     // (a room the game made itself has no rain)
        float[] lo = r.file.area == null ? r.lo : r.file.area.from(), hi = r.file.area == null ? r.hi : r.file.area.to();
        int n = quality.moonShadow / 2;
        int[] at = shadows.take(n, n);
        if (at == null) return;
        float[] matrix = flat(across(new float[]{0, 1, 0}, 0), (lo[0] + hi[0]) / 2, -(lo[2] + hi[2]) / 2, Math.max(hi[0] - lo[0], hi[2] - lo[2]) / 2 * 1.01,
                r.lo[1] - 1, r.hi[1] + 1);
        shadows.tile(at[0], at[1], n, n);
        overhead = true;
        coarse(0.05, 0);
        casters(matrix, new float[]{(lo[0] + hi[0]) / 2, lo[1], (lo[2] + hi[2]) / 2}, 1e6f);
        overhead = false;
        above = shadows.map(matrix, at[0], at[1], n, n);
        box(aboveBox, at, n, n);
        aboveTop[0] = hi[1];
        aboveTop[1] = lo[1];
    }

    /** Three ways at right angles: two across the way {@code to}, turned by so much about it, and that way itself. */
    private static float[] across(float[] to, double turn) {
        double x = to[0], y = to[1], z = to[2], c = Math.cos(turn), s = Math.sin(turn);
        double rx = Math.abs(y) > 0.99 ? 1 : z, rz = Math.abs(y) > 0.99 ? 0 : -x, l = Math.sqrt(rx * rx + rz * rz);
        rx /= l;
        rz /= l;
        double ux = y * rz, uy = z * rx - x * rz, uz = -y * rx;
        return new float[]{(float) (c * rx + s * ux), (float) (s * uy), (float) (c * rz + s * uz), (float) (c * ux - s * rx), (float) (c * uy),
                (float) (c * uz - s * rz), (float) x, (float) y, (float) z};
    }

    /** How far a box reaches along each of three ways: least and most. */
    private static float[] extent(float[] ways, float[] lo, float[] hi) {
        float[] out = new float[6];
        for (int a = 0; a < 3; a++) {
            for (int k = 0; k < 3; k++) {
                float w = ways[a * 3 + k];
                out[a * 2] += w * (w > 0 ? lo[k] : hi[k]);
                out[a * 2 + 1] += w * (w > 0 ? hi[k] : lo[k]);
            }
        }
        return out;
    }

    /** What is seen from far off along the third of {@code ways}: {@code half} metres to each side of (x, y), from {@code low} up to {@code high}. */
    private static float[] flat(float[] ways, double x, double y, double half, double low, double high) {
        float[] m = new float[16];
        double k = 1 / half, d = 2 / (high - low);
        for (int c = 0; c < 3; c++) {
            m[c * 4] = (float) (ways[c] * k);
            m[c * 4 + 1] = (float) (ways[3 + c] * k);
            m[c * 4 + 2] = (float) (-ways[6 + c] * d);
        }
        m[12] = (float) (-x * k);
        m[13] = (float) (-y * k);
        m[14] = (float) ((high + low) / (high - low));
        m[15] = 1;
        return m;
    }

    private void box(float[] out, int[] at, int w, int h) {
        float s = 1f / shadows.size;
        Frame.set(out, (at[0] + 1) * s, (at[1] + 1) * s, (at[0] + w - 1) * s, (at[1] + h - 1) * s);
    }

    /** Everything of the room near {@code at} that {@code matrix} sees, as distances. */
    private void casters(float[] matrix, float[] at, float reach) {
        depth.setMatrix("uMatrix", matrix);
        Shapes s = scene.room.shapes;
        glBindVertexArray(s.vao());
        float[] planes = planes(matrix);
        begin();
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear() || !p.surface.casts || overhead && p.surface.sways) continue;
            for (Shapes.Chunk c : p.chunks) if (near(c, at, reach) && sees(planes, c)) add(c, 0);
        }
        flush();
        Copies many = scene.room.copies;
        if (many == null) return;
        many.near(planes, at, reach, castOff, castMore);
        if (!many.any()) return;
        manyDepth.use();
        manyDepth.setMatrix("uMatrix", matrix);
        many.bind();
        int n = many.depths(manyDepth, true);
        for (Shapes.Part p : many.kit.shapes.parts) if (p.surface.casts && !p.surface.clear() && (p.surface.fray > 0 || p.surface.sways && !overhead)) n = many.draw(manyDepth, p, false);
        drawn += n;
        depth.use();
    }

    /** How far off its shape a copy of a piece may be when it throws its shadow next, and so much more for each metre it is from the lamp. */
    private float castOff, castMore;

    private void coarse(double off, double more) {
        castOff = (float) off;
        castMore = (float) more;
    }

    /** Everything that can move near {@code at} that {@code matrix} sees, as distances. */
    private void movers(float[] matrix, float[] at, float reach) {
        movers(matrix, at, reach, 0.01f);
    }

    /** ... each no more than {@code off} metres beside where it truly is, for it is drawn as simply as may be. */
    private void movers(float[] matrix, float[] at, float reach, float off) {
        float[] planes = planes(matrix), m = new float[3];
        people.shadows(scene.figures, matrix, planes, at, reach, off);
        depth.use();
        depth.setMatrix("uMatrix", matrix);
        for (Thing t : scene.things) {
            if (!t.shown || !t.casts) continue;
            t.middle(m);
            float dx = m[0] - at[0], dy = m[1] - at[1], dz = m[2] - at[2], far = reach + t.prop.reach;
            if (dx * dx + dy * dy + dz * dz > far * far || !sees(planes, m, t.prop.reach)) continue;
            depth.setMatrix("uModel", t.matrix);
            glBindVertexArray(t.prop.shapes.vao());
            begin();
            for (Shapes.Part p : t.prop.shapes.parts) if (!p.surface.clear()) for (Shapes.Chunk c : p.chunks) add(c, c.level(off));
            flush();
        }
        depth.setMatrix("uModel", still);
    }

    // ------------------------------------------------------------------------------------------------ what is seen

    private static boolean near(Shapes.Chunk c, float[] at, float reach) {
        return off(c, at) < reach * reach;
    }

    /** How far {@code at} is from what {@code c} is in, squared. */
    private static float off(Shapes.Chunk c, float[] at) {
        float d = 0;
        for (int i = 0; i < 3; i++) {
            float o = Math.max(0, Math.max(c.lo()[i] - at[i], at[i] - c.hi()[i]));
            d += o * o;
        }
        return d;
    }

    /** What the camera sees this frame: its planes, where it is, and how far off a shape may be a metre away without its showing. */
    private float[] planes;
    private final float[] eye = new float[3];
    private float shows, pixel;

    /** What {@link #inSight} found, by which copy of it is to be drawn. */
    private final List<List<Shapes.Chunk>> levels = new ArrayList<>();

    /**
     * Find every chunk of {@code p} that is in sight, each as simple as it may be from here; {@code thing}: whose it is
     * (null: the room's). False: there is none.
     */
    private boolean inSight(Shapes.Part p, Thing thing) {
        while (levels.size() < Simpler.MOST) levels.add(new ArrayList<>());
        for (List<Shapes.Chunk> l : levels) l.clear();
        float most = 0;
        if (thing != null) {
            float[] m = new float[3];
            thing.middle(m);
            float dx = m[0] - eye[0], dy = m[1] - eye[1], dz = m[2] - eye[2];
            most = Math.max(0, (float) Math.sqrt(dx * dx + dy * dy + dz * dz) - thing.prop.reach) * shows;
        }
        boolean any = false;
        for (Shapes.Chunk c : p.chunks) {
            if (thing == null) {
                if (!sees(planes, c)) continue;
                most = (float) Math.sqrt(off(c, eye)) * shows;
            }
            levels.get(c.level(most)).add(c);
            any = true;
        }
        return any;
    }

    /** Draw all of {@code p} that is in sight with the rest. */
    private void addSeen(Shapes.Part p, Thing thing) {
        if (!inSight(p, thing)) return;
        for (int i = 0; i < levels.size(); i++) for (Shapes.Chunk c : levels.get(i)) add(c, i);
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

    /** Draw copy {@code i} of {@code c} with the rest. */
    private void add(Shapes.Chunk c, int i) {
        if (counts.remaining() == 0) flush();
        counts.put(c.count()[i]);
        firsts.put(c.first()[i] * 4L);
        drawn += c.count()[i] / 3;
    }

    private void flush() {
        counts.flip();
        firsts.flip();
        if (counts.hasRemaining()) glMultiDrawElements(GL_TRIANGLES, counts, GL_UNSIGNED_INT, firsts);
        begin();
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /** One frame of {@code s} from {@code camera} at {@code time} (seconds), {@code width} by {@code height}, into {@code target}. */
    public void draw(Scene s, Camera camera, double time, int width, int height, int target) {
        look(s, camera, time, width, height, quality.scale * scale);
        timers.begin("finish");
        glow();
        glBindFramebuffer(GL_FRAMEBUFFER, target);
        glViewport(0, 0, width, height);
        finish.use();
        finish.set("uFinish", s.room.file.exposure, 0.07f * look.glow, s.room.file.saturation * look.saturation, 0.12f);
        finish.set("uLook", look.brightness, look.contrast, 1 / look.gamma, look.vision);
        finish.set("uSharp", 1f / targets.width, 1f / targets.height, SHARP);
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.glow[0]);
        full();
        timers.next();
        rest();
    }

    /** What {@code camera} sees, as light, in {@link #targets}: {@code size} times as wide and as high as is said. */
    private void look(Scene s, Camera camera, double time, int width, int height, float size) {
        int w = Math.max(16, Math.round(width * size)), h = Math.max(16, Math.round(height * size));
        if (targets == null || targets.width != w || targets.height != h) {
            if (targets != null) targets.close();
            targets = new Targets(w, h, quality.samples);
            cut();
        }
        drawn = 0;
        if (s != scene) enter(s);
        Room room = s.room;
        now ^= 1;
        boolean out = room.sky.open();
        camera.near = NEAR;
        camera.far = out ? FAR_OUT : FAR;
        camera.update(width / (double) height);
        float tanY = (float) Math.tan(camera.fovY / 2), tanX = tanY * width / height;
        lit.clear();
        s.lamps(lit);
        for (int i = 0; i < lit.size(); i++) lit.get(i).burn(time, i);

        pixel = 2 * tanY / h;
        shows = pixel * 0.8f / quality.detail;

        timers.begin("shadows");
        people.send(s.figures);
        shadows(camera);
        fill(camera, time, w, h);
        lamps.sort(ranked, camera.view(), tanX, tanY, deep, quality.lamps, shadows);
        frame.send();
        lamps.bind();
        Glsl.bind(Glsl.NOISE, GL_TEXTURE_3D, noise);
        Glsl.bind(Glsl.SHADOWS, GL_TEXTURE_2D, shadows.texture);
        Glsl.bind(Glsl.PROBES, GL_TEXTURE_3D, room.grid == 0 ? noProbes : room.grid);
        timers.begin("fog");
        fog.draw(empty, room.air == 0 ? noProbes : room.air);
        Glsl.bind(Glsl.FOG_UNIT, GL_TEXTURE_3D, fog.sum);

        // the depth alone first, so that each pixel is lit once, and what lies beside it is known before it is
        timers.begin("depth");
        planes = planes(camera.viewProj());
        eye[0] = (float) camera.x;
        eye[1] = (float) camera.y;
        eye[2] = (float) camera.z;
        for (Thing t : s.things) t.look();
        List<Thing> things = things(planes);
        List<Figure> figures = new ArrayList<>();
        for (Figure f : s.figures) if (people.sees(planes, f)) figures.add(f);
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);
        float[] nothing = room.file.sky.colour();
        glClearColor(nothing[0], nothing[1], nothing[2], 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        depths(room.shapes, null);
        if (room.copies != null) depths(room.copies);
        for (Thing t : things) depths(t.prop.shapes, t);
        if (room.grass != null) {
            trodden(s);
            room.grass.look(planes, eye, quality);
            drawn += room.grass.draw(blades, quality, feet, trod);
        }
        people.depths(figures, eye, shows);
        glBindFramebuffer(GL_READ_FRAMEBUFFER, targets.main);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, targets.depthFbo);
        glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        moves(things, figures);
        int open = white;
        if (contact != null) {
            timers.begin("corners");
            open = contact.draw(targets.depth, w, h, tanX, tanY, empty);
        }

        timers.begin("surfaces");
        Glsl.bind(Glsl.CONTACT, GL_TEXTURE_2D, open);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, targets.depth);
        Glsl.bind(Glsl.LAST, GL_TEXTURE_2D, targets.light);
        room.sky.bind();
        glBindFramebuffer(GL_FRAMEBUFFER, targets.main);
        glViewport(0, 0, w, h);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(false);
        surfaces(room.shapes, null, false);
        if (room.copies != null) surfaces(room.copies, false);
        for (Thing t : things) surfaces(t.prop.shapes, t, false);
        if (room.grass != null) drawn += room.grass.draw(grass, quality, feet, trod);
        people.surfaces(figures, eye, shows, false);
        if (marks.any()) {
            glEnable(GL_BLEND);
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            marked.use();
            marked.setMatrix("uModel", still);
            marks.draw();
            glDisable(GL_BLEND);
        }
        stains.draw(s.stains);
        if (out) {
            timers.begin("sky");
            sky.use();
            full();
        }
        glDepthMask(true);

        timers.begin("fire");
        cards.draw(camera.x, camera.y, camera.z);
        glEnable(GL_BLEND);
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        surfaces(room.shapes, null, true);
        if (room.copies != null) surfaces(room.copies, true);
        for (Thing t : things) surfaces(t.prop.shapes, t, true);
        people.surfaces(figures, eye, shows, true);
        glDepthMask(true);
        glDisable(GL_BLEND);
        flames.draw();
        people.spirits(figures, eye, shows);
        glDisable(GL_DEPTH_TEST);

        timers.begin("settle");
        resolve();
        settle.draw(targets.samples > 0 ? targets.fresh : targets.mainLight, targets.kept[now ^ 1], targets.depth, targets.moved, targets.settleFbo[now], w, h, empty);
        // what is in the air is another every frame: it goes over the picture come to rest, and is not kept
        timers.begin("air");
        glBindFramebuffer(GL_FRAMEBUFFER, targets.lightFbo);
        puffs.draw(s.puffs, eye);
        particles.draw(time % 3600, 2 * tanX / w, 2 * tanY / h);
        bubbles.draw(s.bubbles, 2 * tanY / h);
        streaks.draw(s.streaks, 2 * tanX / w, 2 * tanY / h);
        drops.draw(rain, above, aboveBox, aboveTop[0], aboveTop[1], 2 * tanX / w, 2 * tanY / h);

        timers.begin("copies");
        if (quality.mirror > 0) {
            // smaller copies, for what a rough floor mirrors in the next frame
            Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light);
            glGenerateMipmap(GL_TEXTURE_2D);
        }
        frames++;
        drawn += people.drawn;
        System.arraycopy(camera.viewProj(), 0, frame.lastViewProj, 0, 16);
    }

    /** Those of {@link Scene#feet} nearest to the eye, for the grass. */
    private void trodden(Scene s) {
        List<float[]> all = s.feet;
        if (all.size() > Grass.FEET) {
            all = new ArrayList<>(all);
            all.sort((a, b) -> Float.compare(Math.abs(a[0] - eye[0]) + Math.abs(a[2] - eye[2]), Math.abs(b[0] - eye[0]) + Math.abs(b[2] - eye[2])));
        }
        trod = Math.min(Grass.FEET, all.size());
        for (int i = 0; i < trod; i++) System.arraycopy(all.get(i), 0, feet, i * 4, 4);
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

    /** The shadows of the lamps near the player, as far as they have changed, and those of what moves for the lamps where they show most. */
    private void shadows(Camera camera) {
        boolean begun = shade(camera, fresh ? Integer.MAX_VALUE : A_FRAME);
        // where things that move show most: bright lamps near them, near the eye
        for (Lamp l : lit) l.moving = -1;
        float[] m = new float[3];
        if (!moving.isEmpty()) {
            List<Lamp> by = new ArrayList<>();
            List<Float> how = new ArrayList<>();
            for (Lamp l : lit) {
                if (l.tile < 0) continue;
                float score = 0;
                for (Thing t : scene.things) {
                    if (!t.shown || !t.casts || t.lamp == l) continue;
                    t.middle(m);
                    score += shows(l, m, t.prop.reach, camera);
                }
                for (Figure f : scene.figures) {
                    if (f.first < 0 || !f.casts) continue;
                    f.middle(m);
                    score += shows(l, m, f.reach, camera);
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
        }
        begun = moonNear(camera, begun);
        frame.movesBox[2] = frame.farMovesBox[2] = 0;
        if (moonMoves != null) begun = moonMoves(moonMoves, frame.movesMap, frame.movesBox, moonWay == null ? moonMatrix : near(camera), camera, 0.01f, begun);
        if (moonFarMoves != null) begun = moonMoves(moonFarMoves, frame.farMovesMap, frame.farMovesBox, far(camera), camera, 0.04f, begun);
        if (begun) shadows.end();
    }

    /** How much it shows that a thing at {@code m} which reaches so far stands in the light of {@code l}. */
    private static float shows(Lamp l, float[] m, float reach, Camera camera) {
        double d = Math.sqrt((m[0] - l.x) * (m[0] - l.x) + (m[1] - l.y) * (m[1] - l.y) + (m[2] - l.z) * (m[2] - l.z)) - reach;
        if (d > l.reach) return 0;
        double e = (m[0] - camera.x) * (m[0] - camera.x) + (m[1] - camera.y) * (m[1] - camera.y) + (m[2] - camera.z) * (m[2] - camera.z);
        return (float) (l.watts / (Math.max(d, 0.4) * Math.max(d, 0.4)) / (4 + e));
    }

    /** What moves in the moon's light and {@code matrix} sees, into the part of the shadow map at {@code at}: nothing at all if nothing does. */
    private boolean moonMoves(int[] at, float[] map, float[] box, float[] matrix, Camera camera, float off, boolean begun) {
        float[] planes = planes(matrix), m = new float[3];
        boolean any = false;
        for (Thing t : scene.things) {
            if (!t.shown || !t.casts) continue;
            t.middle(m);
            any |= sees(planes, m, t.prop.reach);
        }
        for (Figure f : scene.figures) any |= f.casts && people.sees(planes, f);
        if (!any) return begun;
        if (!begun) draw();
        shadows.tile(at[0], at[1], moonTile, moonTile);
        movers(matrix, new float[]{(float) camera.x, (float) camera.y, (float) camera.z}, 1e6f, off);
        System.arraycopy(shadows.map(matrix, at[0], at[1], moonTile, moonTile), 0, map, 0, 16);
        box(box, at, moonTile, moonTile);
        return true;
    }

    /** The moon's view of all round the player that throws a shadow worth seeing. */
    private float[] far(Camera c) {
        float[] a = across(moonWay, 0);
        double[] at = new double[3];
        for (int i = 0; i < 3; i++) at[i] = a[i * 3] * c.x + a[i * 3 + 1] * c.y + a[i * 3 + 2] * c.z;
        double texel = 2 * MOON_FAR_MOVES / moonTile;
        return flat(a, Math.rint(at[0] / texel) * texel, Math.rint(at[1] / texel) * texel, MOON_FAR_MOVES, at[2] - 75, at[2] + 75);
    }

    /** The moon's view of what is round the player, more of it ahead than behind. */
    private float[] near(Camera c) {
        float[] a = across(moonWay, 0), v = c.view();
        double k = MOON_MOVES * 0.6, x = c.x - v[2] * k, y = c.y - v[6] * k, z = c.z - v[10] * k;
        double[] at = new double[3];
        for (int i = 0; i < 3; i++) at[i] = a[i * 3] * x + a[i * 3 + 1] * y + a[i * 3 + 2] * z;
        return flat(a, at[0], at[1], MOON_MOVES, at[2] - 40, at[2] + 40);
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
        System.arraycopy(c.viewProj(), 0, f.steady, 0, 16);
        System.arraycopy(c.view(), 0, f.view, 0, 16);
        Settle.aside(c.viewProj(), frames, w, h, f.viewProj, f.grain);
        System.arraycopy(M4.invert(f.viewProj), 0, f.invViewProj, 0, 16);
        Frame.set(f.eye, c.x, c.y, c.z, time % 3600);
        Frame.set(f.screen, w, h, 1.0 / w, 1.0 / h);
        float[] k = Lamps.slices(deep);
        Frame.set(f.clip, c.near, c.far, k[0], k[1]);
        Frame.set(f.cellGrid, Lamps.ACROSS, Lamps.DOWN, Lamps.DEEP, quality.lamps);
        RoomLight l = room.light;
        if (l == null) {
            Frame.set(f.probeFrom, 0, 0, 0, 0);
            Frame.set(f.probeStep, 1, 1, 1, 1);
            Frame.set(f.probeGrid, 1, 1, 1, 0);
        } else {
            Frame.set(f.probeFrom, l.from[0], l.from[1], l.from[2], 0.4 * Math.max(l.step[0], l.step[2]));
            Frame.set(f.probeStep, 1 / l.step[0], 1 / l.step[1], 1 / l.step[2], 1);
            Frame.set(f.probeGrid, l.nx, l.ny, l.nz, 1);
        }
        RoomFile.Fog g = room.file.fog;
        Frame.set(f.weather, rain, 0.09, 0.04, 0);
        room.sky.fill(f, time);
        float[] v = c.view();
        Frame.set(f.ahead, -v[2], -v[6], -v[10], g.wide());
        Frame.set(f.fogGrid, quality.fogAcross, quality.fogDown, quality.fogDeep, g.reach());
        Frame.set(f.fogThick, g.thick(), g.low(), g.top(), g.drift());
        // (the kit counts a lamp's watts whole; here they are spread over a ball)
        Frame.set(f.fogColour, g.colour()[0], g.colour()[1], g.colour()[2], g.lit() / Lamp.WATTS);
        Frame.set(f.fogMore, Math.min(g.ceiling(), 1e6), frames, Math.min(0.9, frames / (frames + 1.0)), beam);
        Frame.set(f.shadowMap, 1.0 / shadows.size, shows, 0, quality.shade == 1 ? 1 : 1.5);
    }

    /** The depth of {@code s} as the camera sees it; {@code thing}: whose shapes they are (null: the room's). */
    private void depths(Shapes s, Thing thing) {
        glBindVertexArray(s.vao());
        seen.use();
        seen.setMatrix("uModel", thing == null ? still : thing.matrix);
        begin();
        for (Shapes.Part p : s.parts) if (!p.surface.clear() && p.surface.fray <= 0 && !p.surface.sways) addSeen(p, thing);
        flush();
        for (Shapes.Part p : s.parts) {
            if (!p.surface.sways) continue;
            seen.set("uSways", 1f);
            addSeen(p, thing);
            flush();
            seen.set("uSways", 0f);
        }
        for (Shapes.Part p : s.parts) {
            if (p.surface.fray <= 0) continue;
            torn.use();
            torn.setMatrix("uModel", thing == null ? still : thing.matrix);
            torn.set("uStrip", p.surface.fray, 0, 0, 0);
            addSeen(p, thing);
            flush();
        }
    }

    /** The depth of all the copies the camera sees; which those are holds until the frame is done. */
    private void depths(Copies many) {
        many.look(planes, eye, shows);
        if (!many.any()) return;
        manySeen.use();
        many.bind();
        int n = many.depths(manySeen, false);
        for (Shapes.Part p : many.kit.shapes.parts) {
            if (!p.surface.sways || p.surface.fray > 0 || !many.any(p)) continue;
            manySeen.set("uSways", 1f);
            n = many.draw(manySeen, p, false);
            manySeen.set("uSways", 0f);
        }
        for (Shapes.Part p : many.kit.shapes.parts) {
            if (p.surface.fray <= 0 || !many.any(p)) continue;
            manyTorn.use();
            manyTorn.set("uSways", p.surface.sways ? 1f : 0f);
            manyTorn.set("uStrip", p.surface.fray, 0, 0, 0);
            n = many.draw(manyTorn, p, false);
        }
        drawn += n;
    }

    /** Their surfaces in their light, or what of them can be seen through. */
    private void surfaces(Copies many, boolean clear) {
        int n = 0;
        for (Shapes.Part p : many.kit.shapes.parts) {
            if (p.surface.clear() != clear || !many.any(p)) continue;
            if (n == 0) {
                manySurface.use();
                taken(manySurface, NOTHING, NOTHING);
                many.bind();
            }
            made(manySurface, p, null);
            n = many.draw(manySurface, p, true);
        }
        drawn += n;
    }

    /** How far on the screen what moves by itself has gone since the last frame, for {@link Settle}: into a picture of its own. */
    private void moves(List<Thing> things, List<Figure> figures) {
        glBindFramebuffer(GL_FRAMEBUFFER, targets.movedFbo);
        glClearBufferfv(GL_COLOR, 0, STILL);
        glDisable(GL_DEPTH_TEST);
        Glsl.bind(Glsl.DEPTH, GL_TEXTURE_2D, targets.depth);
        for (Thing t : things) {
            if (t.rests()) continue;
            glBindVertexArray(t.prop.shapes.vao());
            moved.use();
            moved.set("uThrough", 0);
            moved.setMatrix("uModel", t.matrix);
            moved.setMatrix("uWas", t.was);
            begin();
            for (Shapes.Part p : t.prop.shapes.parts) if (!p.surface.clear()) addSeen(p, t);
            flush();
        }
        people.moves(figures, eye, shows);
        glEnable(GL_DEPTH_TEST);
    }

    /** What that picture has where nothing moves by itself. */
    private static final float[] STILL = {9, 9, 0, 0};

    /** The surfaces of {@code s} in their light, or what of it can be seen through. */
    private void surfaces(Shapes s, Thing thing, boolean clear) {
        Shader with = null;
        for (Shapes.Part p : s.parts) {
            if (p.surface.clear() != clear || !inSight(p, thing)) continue;
            Shader need = p.surface.ghost ? ghost : p.surface.veil ? veil : p.surface.ground ? ground : surface;
            if (need != with) {
                if (with == null) glBindVertexArray(s.vao());
                with = need;
                with.use();
                with.setMatrix("uModel", thing == null ? still : thing.matrix);
            }
            if (p.surface.ghost) {
                float[] c = p.surface.colour;
                ghost.set("uTint", c[0], c[1], c[2]);
                ghost.set("uGlow", p.surface.strength, 0, 0, 0);
            } else if (p.surface.veil) {
                float[] c = p.surface.colour, d = thing == null ? UNDYED : thing.dye;
                Glimpse g = thing == null ? null : thing.through;
                if (g != null && g.ready() && thing.clears > 0) {
                    // (what is behind it has come out of the light altogether, or is still coming)
                    if (thing.clears < 1) {
                        veil(p, c, d);
                        with = null;
                    }
                    seenThrough(p, thing, g);
                    with = null;
                    continue;
                }
                veil.set("uTint", c[0] * d[0], c[1] * d[1], c[2] * d[2]);
                veil.set("uGlow", p.surface.strength, 0, 0, 0);
            } else {
                made(with, p, thing);
                if (with == surface) taken(with, thing == null ? NOTHING : thing.taken, NOTHING);
            }
            for (int i = 0; i < levels.size(); i++) {
                List<Shapes.Chunk> some = levels.get(i);
                if (some.isEmpty()) continue;
                float off = 0;
                begin();
                for (Shapes.Chunk c : some) {
                    off = Math.max(off, c.off()[i]);
                    add(c, i);
                }
                // (a copy lies a little beside the original, which is what its shadows were drawn from)
                if (!p.surface.clear() || p.surface.glass) with.set("uOff", off);
                flush();
            }
        }
    }

    private void veil(Shapes.Part p, float[] c, float[] d) {
        veil.set("uTint", c[0] * d[0], c[1] * d[1], c[2] * d[2]);
        veil.set("uGlow", p.surface.strength, 0, 0, 0);
        begin();
        for (Shapes.Chunk k : p.chunks) add(k, 0);
        flush();
    }

    /** The sheet in a door, and the room behind it. */
    private void seenThrough(Shapes.Part p, Thing thing, Glimpse g) {
        float[] d = thing.dye;
        through.use();
        through.setMatrix("uModel", thing.matrix);
        through.set("uTint", d[0], d[1], d[2]);
        through.set("uGlow", thing.clears, g.exposure / scene.room.file.exposure, p.surface.strength, 0);
        // (how many of its pixels lie on one of the screen's, for something as far from it as from here)
        through.set("uWide", (float) Glimpse.ACROSS, (float) Glimpse.UP, (float) Glimpse.EYE, (float) (g.height / (2 * Glimpse.UP) * pixel));
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, g.light);
        Glsl.bind(Glsl.MORPHS, GL_TEXTURE_2D, g.far);
        begin();
        for (Shapes.Chunk k : p.chunks) add(k, 0);
        flush();
    }

    /** What {@code p} is made of, for the shader {@code to}; {@code thing}: what it is part of (null: the room). */
    private void made(Shader to, Shapes.Part p, Thing thing) {
        Surface s = p.surface;
        boolean plain = p.pictures == null;
        to.set("uLay", s.scale / s.metres, s.vary, s.bump, s.rough);
        if (!plain) {
            Glsl.bind(Glsl.COLOUR, GL_TEXTURE_2D, p.pictures.colour);
            Glsl.bind(Glsl.BUMPS, GL_TEXTURE_2D, p.pictures.bumps);
            Glsl.bind(Glsl.ROUGH, GL_TEXTURE_2D, p.pictures.rough);
        }
        if (s.ground) {
            to.set("uOver", s.scale / s.metresOver, s.bumpOver, scene.room.file.mood == null ? 0 : scene.room.file.mood.wet(), 0);
            Glsl.bind(Glsl.COLOUR_2, GL_TEXTURE_2D, p.over.colour);
            Glsl.bind(Glsl.BUMPS_2, GL_TEXTURE_2D, p.over.bumps);
            Glsl.bind(Glsl.ROUGH_2, GL_TEXTURE_2D, p.over.rough);
            return;
        }
        to.set("uSways", s.sways ? 1f : 0f);
        to.set("uStrip", s.fray, s.crease, s.uv ? 1 : 0, s.glass ? 2 : plain ? 1 : 0);
        // (the room's own mood is that of its stone)
        RoomFile.Mood mood = thing == null && !plain && s.hit == 0 ? scene.room.file.mood : null;
        if (mood == null) to.set("uAge", s.wet, s.moss, s.dust, s.grime);
        else to.set("uAge", Math.clamp(s.wet + mood.wet(), 0, 1), Math.clamp(s.moss + mood.moss(), 0, 1), Math.clamp(s.dust + mood.dust(), 0, 1), s.grime);
        to.set("uMore", s.wear, s.low, 1 - s.blend, s.metal);
        float[] c = plain ? s.colour : s.tint, d = mood != null ? mood.tint() : s.dyed && thing != null ? thing.dye : UNDYED;
        if (s.glass) to.set("uTint", 0f, 0f, 0f);
        else to.set("uTint", c[0] * d[0], c[1] * d[1], c[2] * d[2]);
        to.set("uGlow", s.glow[0] * d[0], s.glow[1] * d[1], s.glow[2] * d[2], s.spark ? s.sparkScale : 0);
        to.set("uGlowMore", s.sparkDark, s.ripples ? 1 : 0, s.shine, s.ruled);
    }

    private static final float[] UNDYED = {1, 1, 1}, NOTHING = new float[4];

    /** What has hold of somebody or something ({@link Figure#taken}), and the light along their edges. */
    static void taken(Shader to, float[] taken, float[] aura) {
        to.set("uTaken", taken[0], taken[1], taken[2], taken[3]);
        to.set("uAura", aura[0], aura[1], aura[2], aura[3]);
    }

    private void full() {
        glBindVertexArray(empty);
        glDrawArrays(GL_TRIANGLES, 0, 3);
    }

    /** The world's picture down to one sample a pixel. */
    private void resolve() {
        if (targets.samples == 0) return;
        glBindFramebuffer(GL_FRAMEBUFFER, targets.freshFbo);
        glViewport(0, 0, targets.width, targets.height);
        resolve.use();
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, targets.mainLight);
        full();
        glBindTexture(GL_TEXTURE_2D_MULTISAMPLE, 0);
    }

    /** What spills over round bright things: the picture halved six times, and all of them added up again. */
    private void glow() {
        shrink.use();
        shrink.set("uMost", 60f);
        int from = targets.light, fw = targets.width, fh = targets.height;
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

    /** From now on count for {@link #measured}. */
    public void measure() {
        timers.restart();
    }

    /** {@link #times} as they were on average since {@link #measure}. */
    public List<Map.Entry<String, Double>> measured() {
        return timers.means();
    }

    /** How wide and how high the last frame was drawn, before it was fitted to the window. */
    public int width() {
        return targets == null ? 0 : targets.width;
    }

    public int height() {
        return targets == null ? 0 : targets.height;
    }

    /** How many lamps shone in the last frame. */
    public int lamps() {
        return lit.size();
    }

    /** How many triangles the last frame drew, all passes together. */
    public int triangles() {
        return drawn;
    }

    /** The last frame as light, before it was finished: three numbers a pixel, rows from the bottom up. */
    public float[] light() {
        float[] out = new float[targets.width * targets.height * 3];
        Glsl.bind(Glsl.PICTURE, GL_TEXTURE_2D, targets.light);
        glPixelStorei(GL_PACK_ALIGNMENT, 1);
        glGetTexImage(GL_TEXTURE_2D, 0, GL_RGB, GL_FLOAT, out);
        glBindTexture(GL_TEXTURE_2D, 0);
        glActiveTexture(GL_TEXTURE0);
        return out;
    }

    @Override
    public void close() {
        for (Shader s : new Shader[]{manyDepth, manySeen, manyTorn, manySurface, depth, seen, torn, blades, moved, surface, ground, grass, marked, sky, ghost, veil, through, kept, resolve, shrink, grow, finish}) if (s != null) s.close();
        if (targets != null) targets.close();
        frame.close();
        lamps.close();
        shadows.close();
        fog.close();
        flames.close();
        particles.close();
        drops.close();
        marks.close();
        cards.close();
        people.close();
        streaks.close();
        puffs.close();
        stains.close();
        bubbles.close();
        if (contact != null) contact.close();
        settle.close();
        timers.close();
        for (int t : new int[]{noise, noProbes, white}) glDeleteTextures(t);
        glDeleteVertexArrays(empty);
        MemoryUtil.memFree(counts);
        MemoryUtil.memFree(firsts);
    }
}
