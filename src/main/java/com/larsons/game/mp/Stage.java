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
 * #end}.
 */
public final class Stage {

    private final Renderer renderer;
    private final Assets assets;
    public final Camera camera = new Camera();
    private RoomLayout layout;
    private final List<Renderer.Light> lamps = new ArrayList<>();
    private final List<float[]> cabinets = new ArrayList<>();
    private static final float[] IDENTITY = M4.identity();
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
        lamps.clear();
        for (RoomLayout.Lamp lamp : l.lamps) {
            float k = (float) lamp.watts() * Renderer.WATTS;
            lamps.add(new Renderer.Light().set((float) lamp.x(), (float) lamp.y(), (float) lamp.z(), lamp.r() * k,
                    lamp.g() * k, lamp.b() * k, (float) lamp.range()));
        }
        cabinets.clear();
        for (RoomLayout.Cabinet c : l.cabinets) {
            float[] m = new float[16];
            M4.placement(c.x(), 0, c.z(), c.yaw(), 1, m, 0);
            cabinets.add(m);
        }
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
        renderer.begin(camera, fbW, fbH);
        for (Renderer.Light l : lamps) renderer.light(l);
        Model room = assets.room();
        if (room != null) renderer.draw(room, IDENTITY, null, null, null, 1);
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
