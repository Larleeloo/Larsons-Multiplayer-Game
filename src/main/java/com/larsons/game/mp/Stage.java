package com.larsons.game.mp;

import com.larsons.game.core.Settings;
import com.larsons.game.g3d.Camera;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Renderer;
import com.larsons.game.lobby.World;

import java.util.ArrayList;
import java.util.List;

/**
 * The arcade as it is drawn: the room, a cabinet wherever the room marks
 * one (its own, if it has one), the room's lamps - and the camera it is seen through. A frame is
 * {@link #begin} (the room drawn), the screen's own (the players), {@link
 * #end}. A screen that shows a room a player has unlocked names it ({@link
 * #theme}) before each {@link #begin}: that room's walls, floor, ceiling,
 * lamps and light then take the place of the arcade's own, for that frame.
 *
 * <p><b>The casino's doorway.</b> The camera is in one room (the arcade or
 * the casino, whichever its place is in). That room is drawn; and when the
 * camera is in front of the room's doorway with its opening in sight, the
 * other room is drawn through it - moved to stand behind the doorway, in its
 * own light (the renderer's second view). A player or a pet is drawn where it
 * is seen ({@link #place}): in its room, through the doorway, and halfway
 * through one, the half on each side in each room. From the side or from
 * behind, a doorway is only a door frame.
 */
public final class Stage {

    private final Renderer renderer;
    private final Assets assets;
    public final Camera camera = new Camera();
    private RoomLayout layout;
    private final List<Renderer.Light> lamps = new ArrayList<>();
    private final List<RoomLayout.Lamp> lampsFrom = new ArrayList<>();
    /** A cabinet the room marks: which one, and where it stands. */
    private record Stands(String id, float[] at) {}

    private final List<Stands> cabinets = new ArrayList<>();
    private static final float[] IDENTITY = M4.identity();
    private static final java.util.function.Predicate<Model.Part> NOT_SHELL = p -> !RoomTheme.shell(p);
    /** The light round the arcade's own room. */
    private final Renderer.Options plain = new Renderer.Options();
    /** The light round the arcade as shown (its own, or a theme's), and round the casino. */
    private final Renderer.Options arcadeEnv = new Renderer.Options(), casinoEnv = new Renderer.Options();
    /** The casino's lamps, its model's place. */
    private final List<Renderer.Light> casinoLamps = new ArrayList<>();
    private final Renderer.Light portrait = new Renderer.Light();
    private final float[] casinoAt = M4.identity();
    private String themeWanted;
    private RoomTheme themeShown;
    private double time;
    /** This frame: the room the camera is in, its doorway (null: none) and whether the room beyond it is drawn. */
    private int camRoom;
    private World.Portal door;
    private boolean doorOpen;
    /** What lies on the casino's tables this frame (the cards and chips), set before each {@link #begin}; null: none. */
    private java.util.function.Consumer<Renderer> onTables;

    public Stage(Renderer renderer, Assets assets) {
        this.renderer = renderer;
        this.assets = assets;
        camera.near = 0.05;
        camera.far = 90;
        Renderer.Options o = renderer.options();
        // the room's own light is its lamps and its neon; a little bounced light fills the shadows
        o.sky = new float[]{0.14f, 0.12f, 0.2f};
        o.ground = new float[]{0.07f, 0.055f, 0.085f};
        o.fog = new float[]{0.035f, 0.02f, 0.06f};
        o.fogDensity = 0.012f;
        o.clear = new float[]{0.01f, 0.008f, 0.02f};
        plain.sky = o.sky;
        plain.ground = o.ground;
        plain.fog = o.fog;
        plain.fogDensity = o.fogDensity;
        plain.clear = o.clear;
        copyEnv(plain, arcadeEnv);
        copyEnv(plain, casinoEnv);
    }

    /** The light round a room (sky, ground, fog, clear, sun) from one set of options to another. */
    static void copyEnv(Renderer.Options from, Renderer.Options to) {
        to.sky = from.sky;
        to.ground = from.ground;
        to.fog = from.fog;
        to.fogDensity = from.fogDensity;
        to.clear = from.clear;
        to.sun = from.sun;
        to.sunColor = from.sunColor;
    }

    /**
     * The room a player has unlocked to show in the next frame ({@code office},
     * {@code medieval}, {@code beach}; null or unknown: the arcade's own). Once
     * a frame: each {@link #begin} goes back to the arcade's own after it.
     */
    public void theme(String name) {
        themeWanted = name;
    }

    /**
     * What to draw on the casino's tables in the next frame (its cards and chips: {@link TableProps}),
     * drawn with the casino wherever it is seen - in its room, or through the doorway. Once a frame,
     * like {@link #theme}.
     */
    public void onTables(java.util.function.Consumer<Renderer> draw) {
        onTables = draw;
    }

    /** The unlocked room shown in the last frame, or null. */
    public RoomTheme themeShown() {
        return themeShown;
    }

    public Renderer renderer() {
        return renderer;
    }

    /** The room's layout (the fallback room until the model is read). */
    public RoomLayout layout() {
        RoomLayout l = assets.layout();
        if (l != layout && l != null) use(l);
        return layout == null ? RoomLayout.fallback() : layout;
    }

    public World world() {
        return layout().world;
    }

    private void use(RoomLayout l) {
        layout = l;
        relight();
        cabinets.clear();
        for (RoomLayout.Cabinet c : l.cabinets) {
            float[] m = new float[16];
            M4.placement(c.x(), 0, c.z(), c.yaw(), 1, m, 0);
            cabinets.add(new Stands(c.id(), m));
        }
        // the casino: its lamps, where its model goes, the light round it
        casinoLamps.clear();
        copyEnv(plain, casinoEnv);
        int c = l.world.room("casino");
        if (c >= 0 && c < l.areas.size()) {
            RoomLayout.Area a = l.areas.get(c);
            for (RoomLayout.Lamp lamp : a.lamps()) {
                float k = (float) lamp.watts() * Renderer.WATTS;
                casinoLamps.add(new Renderer.Light().set((float) lamp.x(), (float) lamp.y(), (float) lamp.z(),
                        lamp.r() * k, lamp.g() * k, lamp.b() * k, (float) lamp.range()));
            }
            M4.placement(a.ox(), a.oy(), a.oz(), 0, 1, casinoAt, 0);
            float[] sky = floats(a.env(), "sky"), ground = floats(a.env(), "ground"), fog = floats(a.env(), "fog"),
                    clear = floats(a.env(), "clear");
            if (sky != null) casinoEnv.sky = sky;
            if (ground != null) casinoEnv.ground = ground;
            if (fog != null) casinoEnv.fog = fog;
            if (clear != null) casinoEnv.clear = clear;
            double fd = RoomLayout.num(a.env(), "fog_density", -1);
            if (fd >= 0) casinoEnv.fogDensity = (float) fd;
            casinoEnv.sun = null;
            casinoEnv.sunColor = null;
        }
    }

    private static float[] floats(java.util.Map<String, Object> m, String key) {
        if (m == null || !(m.get(key) instanceof List<?> list) || list.size() != 3) return null;
        float[] out = new float[3];
        for (int i = 0; i < 3; i++) {
            if (!(list.get(i) instanceof Number n)) return null;
            out[i] = n.floatValue();
        }
        return out;
    }

    /** The lamps of the room as it is shown: its own, or (under an unlocked room) all but its shell's and the room's. */
    private void relight() {
        lamps.clear();
        lampsFrom.clear();
        RoomLayout l = layout == null ? RoomLayout.fallback() : layout;
        for (RoomLayout.Lamp lamp : l.lamps) if (themeShown == null || !lamp.shell()) lampsFrom.add(lamp);
        if (themeShown != null) lampsFrom.addAll(themeShown.lamps);
        for (RoomLayout.Lamp lamp : lampsFrom) {
            float k = (float) lamp.watts() * Renderer.WATTS;
            lamps.add(new Renderer.Light().set((float) lamp.x(), (float) lamp.y(), (float) lamp.z(), lamp.r() * k,
                    lamp.g() * k, lamp.b() * k, (float) lamp.range()));
        }
        Renderer.Options o = arcadeEnv;
        if (themeShown != null) {
            themeShown.apply(o, plain);
        } else {
            o.sky = plain.sky;
            o.ground = plain.ground;
            o.fog = plain.fog;
            o.fogDensity = plain.fogDensity;
            o.clear = plain.clear;
            o.sun = null;
            o.sunColor = null;
        }
    }

    /** A flame's lamp, wavering: a few waves of their own on top of each other, each lamp out of step. */
    private void flicker(Renderer.Light light, RoomLayout.Lamp lamp, int i) {
        double t = time, ph = i * 1.7;
        double f = 0.84 + 0.09 * Math.sin(t * 11.0 + ph) + 0.05 * Math.sin(t * 23.7 + ph * 2.3)
                + 0.03 * Math.sin(t * 41.3 + ph * 0.7);
        float k = (float) (lamp.watts() * Renderer.WATTS * f);
        light.r = lamp.r() * k;
        light.g = lamp.g() * k;
        light.b = lamp.b() * k;
    }

    /** The picture as the settings have it: its size, multisampling, bloom and colour. */
    public void options(Settings s, LobbySettings ls) {
        Renderer.Options o = renderer.options();
        o.renderScale = (float) ls.renderScale;
        o.msaa = Math.max(0, s.msaa);
        o.bloom = ls.bloom;
        o.bloomStrength = (float) ls.bloomStrength;
        o.brightness = (float) ls.brightness;
        o.contrast = (float) ls.contrast;
        o.saturation = (float) ls.saturation;
        o.gamma = (float) ls.gamma;
        o.colorFilter = ls.colorFilter;
    }

    /**
     * Start a frame seen through {@link #camera} on a window {@code fbW} x
     * {@code fbH}: the lamps lit, the room and its cabinets drawn.
     */
    public void begin(double dt, int fbW, int fbH) {
        time += dt;
        layout();
        RoomTheme theme = themeWanted == null ? null : assets.theme(themeWanted);
        themeWanted = null;
        if (theme != themeShown) {
            themeShown = theme;
            relight();
        }
        for (int i = 0; i < lamps.size(); i++) {
            if (lampsFrom.get(i).flicker()) flicker(lamps.get(i), lampsFrom.get(i), i);
        }
        World w = world();
        camRoom = w.roomAt(camera.x, camera.z);
        door = w.portalIn(camRoom);
        boolean inCasino = isCasino(w, camRoom);
        copyEnv(inCasino ? casinoEnv : arcadeEnv, renderer.options());
        renderer.begin(camera, fbW, fbH);
        // the room the camera is in
        drawRoom(w, camRoom, 0, 0, 0, 0, theme);
        // and the one through its doorway, when the camera is in front of it and its opening is in sight
        doorOpen = false;
        if (door != null && door.front(camera.x, camera.z) > 0 && sees(door)) {
            World.Portal p = door;
            renderer.portal(corners(p), behind(p), isCasino(w, p.to()) ? casinoEnv : arcadeEnv);
            drawRoom(w, p.to(), 1, -p.tx(), -p.ty(), -p.tz(), theme);
            doorOpen = true;
        }
        renderer.pen();
        onTables = null;
    }

    /**
     * A soft light on someone standing at (x, z) and seen from the way {@code face} (radians), from in front
     * of them and a little to the picture's left: for the screens that show the player's own character, whose
     * clothes the room's lamps, all overhead, leave in the dark.
     */
    public void portrait(double x, double z, double face) {
        double s = Math.sin(face), c = Math.cos(face);
        float k = 46 * Renderer.WATTS;
        renderer.light(portrait.set((float) (x + s * 1.9 - c * 1.1), 1.7f, (float) (z + c * 1.9 + s * 1.1),
                k, k * 0.93f, k * 0.86f, 6));
    }

    private static boolean isCasino(World w, int room) {
        return room >= 0 && room < w.rooms().size() && "casino".equals(w.rooms().get(room).name());
    }

    /** Room {@code room} into the renderer's view {@code view}, moved by (ox, oy, oz): its lamps and its models. */
    private void drawRoom(World w, int room, int view, double ox, double oy, double oz, RoomTheme theme) {
        renderer.pen(view, ox, oy, oz, null);
        if (isCasino(w, room)) {
            for (Renderer.Light l : casinoLamps) renderer.light(l);
            Model casino = assets.casino();
            if (casino != null) renderer.draw(casino, casinoAt, null, null, null, 1);
            if (onTables != null) onTables.accept(renderer);
            return;
        }
        for (Renderer.Light l : lamps) renderer.light(l);
        Model model = assets.room();
        if (model != null) renderer.draw(model, IDENTITY, null, theme == null ? null : NOT_SHELL, null, 1);
        if (theme != null && theme.model != null) renderer.draw(theme.model, IDENTITY, null, null, null, 1);
        for (Stands c : cabinets) {
            Model cab = assets.cabinet(c.id);
            if (cab != null && camera.sees(c.at[12] + ox, 1 + oy, c.at[14] + oz, 1.4)) renderer.draw(cab, c.at, null, null, null, 1);
        }
    }

    /** A doorway's opening, its four corners round its edge (x y z each), a little wider than it is. */
    static float[] corners(World.Portal p) {
        // (2 cm into the jambs, the head and the floor: no crack of this room left round the other)
        double hw = p.width() / 2 + 0.02, y0 = p.y() - 0.02, y1 = p.y() + p.height() + 0.02;
        double sx = p.nz(), sz = -p.nx();     // along its sill
        return new float[]{
                (float) (p.x() - sx * hw), (float) y0, (float) (p.z() - sz * hw),
                (float) (p.x() + sx * hw), (float) y0, (float) (p.z() + sz * hw),
                (float) (p.x() + sx * hw), (float) y1, (float) (p.z() + sz * hw),
                (float) (p.x() - sx * hw), (float) y1, (float) (p.z() - sz * hw)};
    }

    /** The plane keeping what is behind a doorway (a x + b y + c z + d >= 0). */
    static float[] behind(World.Portal p) {
        return new float[]{(float) -p.nx(), 0, (float) -p.nz(), (float) (p.x() * p.nx() + p.z() * p.nz())};
    }

    /** The plane keeping what is in front of a doorway. */
    static float[] inFront(World.Portal p) {
        return new float[]{(float) p.nx(), 0, (float) p.nz(), (float) -(p.x() * p.nx() + p.z() * p.nz())};
    }

    /** Whether the camera's picture takes in some of a doorway's opening. */
    private boolean sees(World.Portal p) {
        double cx = p.x(), cy = p.y() + p.height() / 2, cz = p.z();
        double r = Math.hypot(p.width() / 2, p.height() / 2) + 0.05;
        return camera.sees(cx, cy, cz, r);
    }

    /**
     * Draw something at (x, y, z), about {@code r} round (a player, a pet), where it is seen this frame:
     * {@code draw} draws it at (x, y, z) into the renderer, and is called once for each place - in its
     * room, through the doorway, and, halfway through a doorway, the part on each side in the room
     * that side is in. Not at all when it is in a room neither seen nor through the doorway.
     */
    public void place(double x, double y, double z, double r, Runnable draw) {
        World w = world();
        int room = w.roomAt(x, z);
        World.Portal own = w.portalIn(room);
        boolean halfway = own != null && halfway(own, x, y, z, r);
        if (room == camRoom) {
            renderer.pen(0, 0, 0, 0, halfway ? inFront(own) : null);
            draw.run();
            // its part through the doorway, in the room beyond (what is behind the doorway, as that view keeps)
            if (halfway && doorOpen && own == door) {
                renderer.pen(1, 0, 0, 0, null);
                draw.run();
            }
        } else if (door != null && room == door.to()) {
            double ox = -door.tx(), oy = -door.ty(), oz = -door.tz();
            if (doorOpen) {
                renderer.pen(1, ox, oy, oz, null);
                draw.run();
            }
            // its part still out through its doorway, in the camera's room: in front of the doorway here
            if (halfway && own != null && own.to() == camRoom) {
                renderer.pen(0, ox, oy, oz, inFront(door));
                draw.run();
            }
        }
        renderer.pen();
    }

    /** Whether something at (x, y, z), about r round, is partway through doorway {@code p}'s opening. */
    static boolean halfway(World.Portal p, double x, double y, double z, double r) {
        return Math.abs(p.front(x, z)) < r && Math.abs(p.side(x, z)) < p.width() / 2 && y > p.y() - 1
                && y < p.y() + p.height();
    }

    /**
     * Where something at (x, y, z) is seen from the camera's room: there, in that room; moved to
     * behind the doorway, in the room beyond it; null when in neither.
     */
    public double[] seen(double x, double y, double z) {
        World w = world();
        int room = w.roomAt(x, z);
        if (room == camRoom) return new double[]{x, y, z};
        if (door != null && room == door.to()) return new double[]{x - door.tx(), y - door.ty(), z - door.tz()};
        return null;
    }

    /** Whether the room beyond the camera's doorway is drawn through it this frame. */
    public boolean doorOpen() {
        return doorOpen;
    }

    /** The room the camera is in this frame (its number in the world's rooms). */
    public int cameraRoom() {
        return camRoom;
    }

    /** The highest a camera may be in the room at (x, z): a little under its ceiling (its walls' tops). */
    public double ceiling(double x, double z) {
        World w = world();
        World.Room r = w.rooms().get(w.roomAt(x, z));
        double top = 0;
        for (World.Box b : w.boxes()) {
            if (b.maxY() > top && b.minX() >= r.minX() - 0.01 && b.maxX() <= r.maxX() + 0.01
                    && b.minZ() >= r.minZ() - 0.01 && b.maxZ() <= r.maxZ() + 0.01) top = b.maxY();
        }
        return top > 1 ? top - 0.25 : 3.95;
    }

    public void end(int fbW, int fbH) {
        renderer.end(fbW, fbH);
    }

    /** Seconds the stage has been drawn (for what moves on its own). */
    public double time() {
        return time;
    }

    /** Point the camera from {@code (x, y, z)} at {@code (tx, ty, tz)}. */
    public void look(double x, double y, double z, double tx, double ty, double tz) {
        camera.x = x;
        camera.y = y;
        camera.z = z;
        camera.yaw = Math.atan2(tx - x, tz - z);
        camera.pitch = Math.atan2(ty - y, Math.hypot(tx - x, tz - z));
    }

    /**
     * As {@link #cast}, but on through a doorway's opening into the room beyond (from in front): how far
     * the ray goes before meeting a box, on whichever side.
     */
    public static double castThrough(World w, double ox, double oy, double oz, double dx, double dy, double dz,
                                     double max) {
        double best = cast(w, ox, oy, oz, dx, dy, dz, max);
        int room = w.roomAt(ox, oz);
        for (World.Portal p : w.portals()) {
            if (p.room() != room) continue;
            double d0 = p.front(ox, oz), rate = dx * p.nx() + dz * p.nz();
            if (d0 < 0 || rate > -1e-9) continue;
            double t = d0 / -rate;
            if (t >= best) continue;
            double hx = ox + dx * t, hy = oy + dy * t, hz = oz + dz * t;
            if (Math.abs(p.side(hx, hz)) > p.width() / 2 || hy < p.y() || hy > p.y() + p.height()) continue;
            return t + cast(w, hx + p.tx(), hy + p.ty(), hz + p.tz(), dx, dy, dz, max - t);
        }
        return best;
    }

    /**
     * Where a camera at (tx, ty, tz), seen as reached from (fx, fy, fz) - the player's head - really is:
     * there, or, when the way there goes through a doorway's opening from in front, as far again from
     * the doorway beyond it, in the other room.
     */
    public static double[] carry(World w, double fx, double fy, double fz, double tx, double ty, double tz) {
        int room = w.roomAt(fx, fz);
        for (World.Portal p : w.portals()) {
            if (p.room() != room) continue;
            double d0 = p.front(fx, fz), d1 = p.front(tx, tz);
            if (!(d0 >= 0 && d1 < 0)) continue;
            double t = d0 / (d0 - d1);
            double hx = fx + (tx - fx) * t, hy = fy + (ty - fy) * t, hz = fz + (tz - fz) * t;
            if (Math.abs(p.side(hx, hz)) > p.width() / 2 + 0.05 || hy < p.y() - 0.5 || hy > p.y() + p.height() + 0.5) {
                continue;
            }
            return new double[]{tx + p.tx(), ty + p.ty(), tz + p.tz()};
        }
        return new double[]{tx, ty, tz};
    }

    /**
     * How far along the ray from {@code (ox, oy, oz)} toward {@code (dx, dy,
     * dz)} (a unit vector) it goes before meeting one of the room's solid
     * boxes - {@code max} if it meets none: what keeps a camera behind the
     * player out of the walls.
     */
    public static double cast(World w, double ox, double oy, double oz, double dx, double dy, double dz, double max) {
        double best = max;
        for (World.Box b : w.near(ox + dx * max / 2, oz + dz * max / 2, max / 2 + 0.5)) {
            double t = hit(b, ox, oy, oz, dx, dy, dz);
            if (t >= 0 && t < best) best = t;
        }
        return best;
    }

    /** Where the ray first enters box {@code b} (0 when it starts inside), or -1. */
    static double hit(World.Box b, double ox, double oy, double oz, double dx, double dy, double dz) {
        double t0 = 0, t1 = Double.MAX_VALUE;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz};
        double[] lo = {b.minX(), b.minY(), b.minZ()}, hi = {b.maxX(), b.maxY(), b.maxZ()};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (o[i] < lo[i] || o[i] > hi[i]) return -1;
                continue;
            }
            double a = (lo[i] - o[i]) / d[i], c = (hi[i] - o[i]) / d[i];
            if (a > c) {
                double s = a;
                a = c;
                c = s;
            }
            t0 = Math.max(t0, a);
            t1 = Math.min(t1, c);
            if (t0 > t1) return -1;
        }
        return t0;
    }
}
