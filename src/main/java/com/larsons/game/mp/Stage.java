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
 * one, the room's lamps - and the camera it is seen through. A frame is
 * {@link #begin} (the room drawn), the screen's own (the players), {@link
 * #end}. A screen that shows a room a player has unlocked names it ({@link
 * #theme}) before each {@link #begin}: that room's walls, floor, ceiling,
 * lamps and light then take the place of the arcade's own, for that frame.
 */
public final class Stage {

    private final Renderer renderer;
    private final Assets assets;
    public final Camera camera = new Camera();
    private RoomLayout layout;
    private final List<Renderer.Light> lamps = new ArrayList<>();
    private final List<RoomLayout.Lamp> lampsFrom = new ArrayList<>();
    private final List<float[]> cabinets = new ArrayList<>();
    private static final float[] IDENTITY = M4.identity();
    private static final java.util.function.Predicate<Model.Part> NOT_SHELL = p -> !RoomTheme.shell(p);
    /** The light round the arcade's own room. */
    private final Renderer.Options plain = new Renderer.Options();
    private String themeWanted;
    private RoomTheme themeShown;
    private double time;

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
    }

    /**
     * The room a player has unlocked to show in the next frame ({@code office},
     * {@code medieval}, {@code beach}; null or unknown: the arcade's own). Once
     * a frame: each {@link #begin} goes back to the arcade's own after it.
     */
    public void theme(String name) {
        themeWanted = name;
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
            cabinets.add(m);
        }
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
        Renderer.Options o = renderer.options();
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
        renderer.begin(camera, fbW, fbH);
        for (int i = 0; i < lamps.size(); i++) {
            if (lampsFrom.get(i).flicker()) flicker(lamps.get(i), lampsFrom.get(i), i);
            renderer.light(lamps.get(i));
        }
        Model room = assets.room();
        if (room != null) renderer.draw(room, IDENTITY, null, theme == null ? null : NOT_SHELL, null, 1);
        if (theme != null && theme.model != null) renderer.draw(theme.model, IDENTITY, null, null, null, 1);
        Model cab = assets.cabinet();
        if (cab != null) {
            for (float[] m : cabinets) {
                if (camera.sees(m[12], 1, m[14], 1.4)) renderer.draw(cab, m, null, null, null, 1);
            }
        }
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
