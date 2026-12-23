package com.larsons.game.mp;

import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What a shot of the looter-shooter looks like until it meets something: the fire at the gun's mouth and the light it throws on the
 * room, the sparks and the smoke that follow it out, and the line it leaves on its way. Fire is fire, whatever the gun; but its rim
 * and the line are of the gun's own colour, so that one sees whose shot it was.
 */
final class ShooterShots {

    /** The light of burning powder. */
    private static final double[] FIRE = {1.0, 0.36, 0.075};
    /** How many shots light up the room at once. */
    private static final int FLASHES = 4;

    /** A shot on its way: from the gun's mouth, along, how far, whether it is one of many, of which colour, and for how long it has been. */
    private record Flight(double x, double y, double z, double dx, double dy, double dz, double far, boolean pellet, double[] rgb, double[] age) {}

    /** The fire at the mouth of somebody's gun, for a moment, and going where the gun goes: along which way, how large, its rim's colour, and which of the many shapes it can have. */
    private record Flame(Fighter by, double dx, double dy, double dz, boolean large, double size, double[] rim, long shape, double[] age) {
        double lasts() {
            return large ? 0.070 : 0.046;
        }
    }

    /** A barrel that still smokes, and how much. */
    private static final class Hot {
        Fighter by;
        double heat;
    }

    private static final class Flash {
        final Lamp lamp = new Lamp();
        double left, lasts, watts;
    }

    private final Scene scene;
    private final ShooterDust dust;
    private final List<Flight> flights = new ArrayList<>();
    private final List<Flame> flames = new ArrayList<>();
    private final List<Hot> hot = new ArrayList<>();
    private final Flash[] flashes = new Flash[FLASHES];
    private final Random random = new Random();

    ShooterShots(Scene scene, ShooterDust dust) {
        this.scene = scene;
        this.dust = dust;
        for (int i = 0; i < flashes.length; i++) flashes[i] = new Flash();
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** A gun's colour as light, as strong as every other gun's. */
    private static double[] of(int rgb) {
        float[] c = Avatar.linear(rgb);
        double most = Math.max(1e-3, Math.max(c[0], Math.max(c[1], c[2])));
        return new double[]{c[0] / most, c[1] / most, c[2] / most};
    }

    /**
     * {@code by} has fired a gun of the colour {@code rgb} the way (dx, dy, dz). {@code large}: a shotgun; {@code own}: the player's own, at the
     * end of their arm; {@code near}: whether it is near enough to light up the room.
     */
    void fired(Fighter by, double dx, double dy, double dz, int rgb, boolean large, boolean own, boolean near) {
        double[] m = by.muzzle(), c = of(rgb), rim = {0.88 * FIRE[0] + 0.12 * c[0], 0.88 * FIRE[1] + 0.12 * c[1], 0.88 * FIRE[2] + 0.12 * c[2]};
        // (one's own is close by: smaller, and smaller yet when one looks over the gun, so as not to hide what one shoots at)
        double size = own ? 0.80 - 0.30 * by.aim : 1.0;
        if (flames.size() < 40) flames.add(new Flame(by, dx, dy, dz, large, size, rim, random.nextLong(), new double[1]));
        if (!near) return;
        light(m[0] + dx * 0.25, m[1] + 0.06, m[2] + dz * 0.25, (large ? 150 : 70) * (own ? 0.45 : 0.7), large ? 0.075 : 0.050);
        for (int i = 0; i < (large ? 11 : 4); i++) {
            double k = any(4, large ? 15 : 11), out = large ? 0.24 : 0.16;
            dust.spark(m[0], m[1], m[2], (dx + any(-out, out)) * k, (dy + any(-out, out)) * k + 0.4, (dz + any(-out, out)) * k, any(0.0016, 0.0034), ShooterDust.EMBERS, any(14, 34), by.y, any(0.10, 0.38));
        }
        for (int i = 0; i < (large ? 5 : 2); i++) {
            double k = any(0.6, large ? 5.0 : 3.0), out = large ? 0.22 : 0.12;
            dust.smoke(m[0] + dx * 0.05, m[1] + dy * 0.05, m[2] + dz * 0.05, (dx + any(-out, out)) * k, (dy + any(-out, out)) * k, (dz + any(-out, out)) * k,
                    large ? 0.05 : 0.03, any(0.6, 1.0) * (large ? 0.42 : 0.24), own ? 0.26 : 0.36, any(0.8, 1.7));
        }
        Hot h = null;
        for (Hot o : hot) if (o.by == by) h = o;
        if (h == null) hot.add(h = new Hot());
        h.by = by;
        h.heat = Math.min(1.6, h.heat + (large ? 0.9 : 0.35));
    }

    /** A shot of a gun of the colour {@code rgb} flies from (from[0], from[1], from[2]) to (tx, ty, tz). */
    void flies(double[] from, double tx, double ty, double tz, int rgb, boolean pellet) {
        double dx = tx - from[0], dy = ty - from[1], dz = tz - from[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1.2 || flights.size() >= 160) return;
        double[] c = of(rgb);
        flights.add(new Flight(from[0], from[1], from[2], dx / l, dy / l, dz / l, Math.min(l, 260), pellet, new double[]{0.30 + 0.70 * c[0], 0.22 + 0.78 * c[1], 0.12 + 0.88 * c[2]}, new double[1]));
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        // a shot is too fast to follow: a line that is gone at once
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            double t = f.age[0], flown = 4 + t * 520, head = Math.min(f.far, flown), tail = Math.max(0, flown - (f.pellet ? 9 : 15));
            if (tail < f.far - 0.01) {
                double k = f.pellet ? 3 : 6;
                scene.streaks.line(f.x + f.dx * tail, f.y + f.dy * tail, f.z + f.dz * tail, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head,
                        f.pellet ? 0.008 : 0.012, f.rgb[0] * k, f.rgb[1] * k, f.rgb[2] * k);
            }
            f.age[0] += dt;
            if (tail >= f.far - 0.01) flights.remove(i);
        }
        for (int i = flames.size() - 1; i >= 0; i--) {
            Flame f = flames.get(i);
            if (f.age[0] < f.lasts()) burns(f);
            f.age[0] += dt;
            if (f.age[0] >= f.lasts()) flames.remove(i);
        }
        for (Flash f : flashes) {
            if (f.left <= 0) continue;
            f.left -= dt;
            f.lamp.watts = (float) (f.watts * Math.clamp(0.25 + f.left / f.lasts, 0.0, 1.0));
            if (f.left <= 0) scene.lamps.remove(f.lamp);
        }
        for (int i = hot.size() - 1; i >= 0; i--) {
            Hot h = hot.get(i);
            h.heat -= dt * 0.75;
            if (h.heat <= 0) {
                hot.remove(i);
                continue;
            }
            double[] m = h.by.muzzle();
            for (double n = 26 * Math.min(1, h.heat) * dt; n > random.nextDouble(); n--) {
                dust.smoke(m[0], m[1], m[2], h.by.vx * 0.5 + any(-0.06, 0.06), any(0.22, 0.42), h.by.vz * 0.5 + any(-0.06, 0.06), any(0.008, 0.014), any(0.05, 0.11), 0.22 * Math.min(1, h.heat + 0.2), any(0.7, 1.5));
            }
        }
    }

    /** A star of fire round the mouth, tongues of it ahead, and a glow of its rim's colour round it all. */
    private void burns(Flame f) {
        double[] m = f.by.muzzle(), c = f.rim;
        double t = f.age[0] / f.lasts(), k = 1 - t * t, size = f.size * (0.62 + 0.38 * Math.min(1, t * 5));
        Random r = new Random(f.shape);
        double wide = (f.large ? 0.185 : 0.105) * size, far = (f.large ? 0.62 : 0.30) * size;
        scene.streaks.ball(m[0], m[1], m[2], wide * 1.9, c[0] * 0.55 * k, c[1] * 0.55 * k, c[2] * 0.55 * k);
        scene.streaks.burst(m[0] + f.dx * 0.02, m[1] + f.dy * 0.02, m[2] + f.dz * 0.02, wide, c[0] * 9 * k, c[1] * 9 * k, c[2] * 9 * k, r.nextDouble());
        // two ways square to the barrel
        double l = Math.hypot(f.dx, f.dz), ux = l < 1e-6 ? 1 : f.dz / l, uz = l < 1e-6 ? 0 : -f.dx / l;
        double vx = -uz * f.dy, vy = uz * f.dx - ux * f.dz, vz = ux * f.dy;
        int n = f.large ? 5 : 3;
        double first = r.nextDouble();
        for (int i = 0; i < n; i++) {
            // the first straight ahead, the others leaning out all round
            double a = (first + (i + 0.6 * r.nextDouble()) / (n - 1)) * 2 * Math.PI, out = i == 0 ? 0 : 0.28 + 0.42 * r.nextDouble(), long_ = far * (i == 0 ? 1 : 0.45 + 0.30 * r.nextDouble()), w = long_ * (i == 0 ? 0.20 : 0.24);
            double x = f.dx + (ux * Math.cos(a) + vx * Math.sin(a)) * out, y = f.dy + vy * Math.sin(a) * out, z = f.dz + (uz * Math.cos(a) + vz * Math.sin(a)) * out;
            scene.streaks.tongue(m[0] - x * 0.01, m[1] - y * 0.01, m[2] - z * 0.01, m[0] + x * long_, m[1] + y * long_, m[2] + z * long_, w, c[0] * 8 * k, c[1] * 8 * k, c[2] * 8 * k, r.nextDouble());
        }
    }

    /** A lamp for the moment of a shot: one that is out, else the one that is so soonest. */
    private void light(double x, double y, double z, double watts, double lasts) {
        Flash f = flashes[0];
        for (Flash o : flashes) if (o.left < f.left) f = o;
        f.lamp.set(x, y, z, new float[]{1, 0.60f, 0.28f}, watts);
        f.lamp.shadow = false;
        if (f.left <= 0) scene.lamps.add(f.lamp);
        f.left = f.lasts = lasts;
        f.watts = watts;
    }
}
