package com.larsons.game.mp;

import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.shooter.Ammo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * What fire, cold and lightning look like on whoever they have taken hold of in the looter-shooter, and an overshield on whoever has
 * one: flames that stand on one of the dead wherever it goes, embers and smoke over it; rime and mist that sinks from it; sparks that
 * run over it; a bubble of leaded glass that flares where it is struck, loses its panes and bursts.
 *
 * <p>Each frame everybody whom that concerns is told of ({@link #on}); {@link #update} then draws it all.
 */
final class ShooterElements {

    /** How strongly each kind of cold shows, slowed down, more than that, and frozen; how long all of that takes to come and to go, seconds. */
    private static final double[] RIME = {0, 0.46, 0.70, 1};
    private static final double LIGHTS = 0.16, DIES = 0.60, FREEZES = 0.14, THAWS = 0.90, CHARS = 0.9, HEALS = 3.0, RUNS = 0.40;
    /** So many lamps at most for all that burn; how many flames there are at most, near and far off, and from how far off it is far. */
    private static final int LAMPS = 3, FEW = 5;
    private static final double AWAY = 24;
    /** From so far off one hears somebody burn, metres. */
    private static final double HEARD = 24;
    /** How high the flames stand on each of the places on a body, in the order {@link Limbs#places} has them, metres. */
    private static final double[] HIGH = {0.44, 0.70, 0.56, 0.42, 0.42, 0.34, 0.34, 0.28, 0.28, 0.46, 0.46, 0.38, 0.38};
    /** How large the lump is that each of those falls off as when it was frozen, metres from its middle. */
    private static final double[] LUMPS = {0.115, 0.175, 0.155, 0.090, 0.090, 0.075, 0.075, 0.055, 0.055, 0.095, 0.095, 0.075, 0.075};
    /** The light of an overshield. */
    static final double[] SHIELD = {0.15, 0.52, 1.0};
    /** For how long the front of one that has burst is to be seen, seconds. */
    private static final double BURSTS = 0.30;

    /** What has taken hold of somebody, and how much of it shows just now, each 0 to 1. Every one of them has one of these. */
    static final class Taken {
        /** Its own number, 0 to 1: no two of them burn alike. */
        double own;
        /** Whether one sees through it, and so all that burns behind it too; and whether one looks out from within: then an overshield is seen only where it was struck. */
        boolean thin, within;
        double burns, burnt, cold, charged;
        /** What is left of its overshield, how much of that is to be seen, and since when it is gone, seconds. */
        double shield, seen, burst = 9;
        /** What struck that last: twice the way it came from and how many seconds ago. */
        final double[] hits = new double[8];
        /** How it was when it was last told of, so that it stays so when it has fallen. */
        boolean lit;
        int chill;

        /** Whether any of it is to be seen. */
        boolean shows() {
            return burns > 0 || burnt > 0 || cold > 0 || charged > 0 || seen > 0 || burst < BURSTS;
        }

        /** Another body: nothing has taken hold of it. */
        void anew(double own) {
            this.own = own - Math.floor(own);
            burns = burnt = cold = charged = shield = seen = 0;
            burst = 9;
            hits[3] = hits[7] = 99;
            lit = false;
            chill = 0;
        }
    }

    /**
     * One of them in this frame: what has hold of it; {@code n} places on it, the first ones the highest; how fast it goes; where its middle
     * is and how large an overshield round it is, to each side and up; what is left of it, 0 to 1; and what its picture takes from it.
     */
    private record On(Taken taken, double[][] at, int n, double vx, double vz, double x, double y, double z, double wide, double high, double left, float[] shows) {}

    private final Scene scene;
    private final ShooterProps props;
    private final ShooterDust dust;
    private final ShooterLitter litter;
    private final ShooterCast cast;
    private final ShooterFlashes flashes;
    private final List<On> all = new ArrayList<>();
    /** Whom one hears burn. */
    private final Map<Taken, ShooterEars.Heard> roars = new HashMap<>();
    private final Lamp[] lamps = new Lamp[LAMPS];
    private final Random random = new Random();
    private double time;

    ShooterElements(Scene scene, ShooterProps props, ShooterDust dust, ShooterLitter litter, ShooterCast cast) {
        this.scene = scene;
        this.props = props;
        this.dust = dust;
        this.litter = litter;
        this.cast = cast;
        flashes = new ShooterFlashes(scene, dust, 3);
        for (int i = 0; i < LAMPS; i++) {
            lamps[i] = new Lamp();
            lamps[i].shadow = false;
        }
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /**
     * {@code t} is on somebody, for this frame. {@code burns}, {@code cold} and {@code shield}: as the rules have it ({@link com.larsons.game.shooter.Monster});
     * the rest as {@link On} has it.
     */
    void on(Taken t, boolean burns, int cold, double shield, double dt, double[][] at, int n, double vx, double vz, double x, double y, double z, double wide, double high, double left, float[] shows) {
        t.burns = burns ? Math.min(1, t.burns + dt / LIGHTS) : Math.max(0, t.burns - dt / DIES);
        t.burnt = burns ? Math.min(1, t.burnt + dt / CHARS) : Math.max(0, t.burnt - dt / HEALS);
        double to = RIME[cold];
        t.cold = to > t.cold ? Math.min(to, t.cold + dt / FREEZES) : Math.max(to, t.cold - dt / THAWS);
        t.charged = Math.max(0, t.charged - dt / RUNS);
        t.burst += dt;
        t.hits[3] += dt;
        t.hits[7] += dt;
        On on = new On(t, at, n, vx, vz, x, y, z, wide, high, left, shows);
        if (burns && !t.lit) cast.hear("catches", x, y, z, 1);
        if (cold == 3 && t.chill != 3) freezes(on);
        else if (cold != 3 && t.chill == 3) thaws(on);
        if (t.shield > 0 && shield <= 0) breaks(on);
        t.seen = shield > 0 ? Math.min(1, t.seen + dt / 0.35) : 0;
        t.shield = shield;
        t.lit = burns;
        t.chill = cold;
        shows[0] = (float) t.cold;
        shows[1] = (float) t.burnt;
        shows[2] = (float) t.charged;
        shows[3] = (float) t.own;
        if (t.burns > 0 || t.cold > 0 || t.charged > 0 || t.seen > 0 || t.burst < BURSTS) all.add(on);
    }

    /** {@code dt} seconds on: everything there is of it in this frame. */
    void update(double dt) {
        time += dt;
        all.sort(Comparator.comparingDouble(o -> cast.far(o.x, o.y, o.z)));
        roars();
        int lit = 0, burning = 0;
        for (On o : all) if (o.taken.burns > 0) burning++;
        // (many of them together make no more smoke than a few do)
        double share = Math.min(1, 5.0 / Math.max(1, burning));
        for (On o : all) {
            double far = cast.far(o.x, o.y, o.z);
            Taken t = o.taken;
            if (t.burns > 0) {
                // (right before one's eyes it must not be all that one sees)
                double near = Math.clamp((far - 0.6) / 3.4, 0, 1);
                burns(o, far, 0.42 + 0.58 * near, share, dt);
                if (lit < LAMPS && far < 45) lights(lamps[lit++], o, 0.14 + 0.86 * near);
            }
            if (t.cold > 0 && far < AWAY) {
                for (double n = (t.chill == 3 ? 9 : 5) * t.cold * dt; n > random.nextDouble(); n--) {
                    double[] p = o.at[random.nextInt(o.n)];
                    dust.vapour(p[0] + any(-0.12, 0.12), p[1], p[2] + any(-0.12, 0.12), any(-0.14, 0.14) + 0.4 * o.vx, any(-0.45, -0.12), any(-0.14, 0.14) + 0.4 * o.vz, 0.06, any(0.20, 0.36), 0.20 * t.cold, any(0.8, 1.6));
                }
            }
            if (t.charged > 0.12 && far < AWAY) {
                for (double n = 26 * t.charged * dt; n > random.nextDouble(); n--) {
                    double[] a = o.at[random.nextInt(o.n)], b = o.at[random.nextInt(o.n)];
                    if (a == b) continue;
                    double[] e = toward(a, 0.16), g = toward(b, 0.16);
                    dust.arc(e[0], e[1], e[2], g[0], g[1], g[2], 0.10, ShooterDust.BRIGHT, 4.5 * t.charged, any(0.05, 0.10));
                }
            }
            // (one as large as a house must not hide whom it is round)
            double much = t.within ? 1.6 * Math.exp(-5 * t.hits[3]) : o.high > 2 ? 0.28 : 0.50;
            if (t.seen > 0) scene.bubbles.shield(o.x, o.y, o.z, o.wide, o.high, SHIELD[0], SHIELD[1], SHIELD[2], much * t.seen, t.shield, t.own, t.hits);
            if (t.burst < BURSTS) {
                double u = t.burst / BURSTS;
                scene.bubbles.front(o.x, o.y, o.z, o.wide * (1.1 + 1.5 * Math.sqrt(u)), SHIELD[0] * 2, SHIELD[1] * 2, SHIELD[2] * 2, (1 - u) * (1 - u), t.own);
            }
        }
        for (int i = lit; i < LAMPS; i++) scene.lamps.remove(lamps[i]);
        all.clear();
        flashes.update(dt);
    }

    /** Those near by are heard to burn, for as long as they do. */
    private void roars() {
        Set<Taken> still = new HashSet<>();
        for (On o : all) {
            if (o.taken.burns <= 0 || cast.far(o.x, o.y, o.z) > HEARD) continue;
            ShooterEars.Heard h = roars.get(o.taken);
            if (h == null && (h = cast.ears.goesOn("burning", o.x, o.y, o.z, 0)) != null) roars.put(o.taken, h);
            if (h == null) continue;
            h.at(o.x, o.y, o.z, o.taken.burns * (0.55 + 0.45 * o.left));
            still.add(o.taken);
        }
        roars.entrySet().removeIf(e -> {
            if (still.contains(e.getKey())) return false;
            e.getValue().stop();
            return true;
        });
    }

    /** So far from {@code p} toward the eye: what is on a body is on the side of it that one sees. */
    private double[] toward(double[] p, double by) {
        double dx = cast.eyeX() - p[0], dz = cast.eyeZ() - p[2], l = Math.max(1e-3, Math.hypot(dx, dz));
        return new double[]{p[0] + dx / l * by, p[1], p[2] + dz / l * by};
    }

    private void burns(On o, double far, double strong, double share, double dt) {
        Taken t = o.taken;
        double k = t.burns * o.left, size = 0.30 + 0.70 * k;
        double[] of = ShooterDust.FLAMES;
        int n = far > AWAY ? Math.min(FEW, o.n) : Math.min(HIGH.length, o.n);
        // (behind one that runs they stream away)
        double lx = Math.clamp(-0.085 * o.vx, -0.42, 0.42), lz = Math.clamp(-0.085 * o.vz, -0.42, 0.42);
        for (int i = 0; i < n; i++) {
            double beat = 0.5 + 0.5 * Math.sin(time * (3.1 + 0.7 * i) + (t.own * 7 + i) * 2.1), high = HIGH[i] * size * (0.80 + 0.35 * beat) * (far > AWAY ? 1.35 : 1), own = t.own + i * 0.173;
            own -= Math.floor(own);
            // behind it, so that they stand out all round it ...
            double[] p = toward(o.at[i], -0.04);
            double b = (t.thin ? 0.62 : 1.7) * k * strong;
            scene.streaks.licks(p[0], p[1] - 0.12, p[2], lx * high, 1.7 * high, lz * high, 0.13 + 0.14 * high, of[0] * b, of[1] * b, of[2] * b, own);
            // ... and fewer of them before it: it has to be seen what burns
            if (i % 3 != 1 || far > AWAY) continue;
            p = toward(o.at[i], 0.16);
            b = (t.thin ? 0.62 : 1.1) * k * strong;
            scene.streaks.licks(p[0], p[1] - 0.16, p[2], lx * high, 1.10 * high, lz * high, 0.14, of[0] * b, of[1] * b, of[2] * b, 1 - own);
        }
        if (far > AWAY) return;
        for (double c = 15 * k * share * dt; c > random.nextDouble(); c--) {
            double[] p = o.at[random.nextInt(o.n)];
            dust.glowing(p[0] + any(-0.16, 0.16), p[1] + any(0, 0.2), p[2] + any(-0.16, 0.16), 0.5 * o.vx + any(-0.4, 0.4), any(0.7, 2.1), 0.5 * o.vz + any(-0.4, 0.4), any(0.005, 0.011), 0.002, 0.9, ShooterDust.EMBERS, any(16, 34), any(0.5, 1.3));
        }
        for (double c = 5 * k * share * dt; c > random.nextDouble(); c--) {
            double[] p = o.at[random.nextInt(Math.min(3, o.n))];
            dust.smoke(p[0] + any(-0.1, 0.1), p[1] + 0.30, p[2] + any(-0.1, 0.1), 0.4 * o.vx + any(-0.15, 0.15), any(0.6, 1.1), 0.4 * o.vz + any(-0.15, 0.15), 0.10, any(0.35, 0.60), 0.26, any(1.0, 1.9));
        }
        for (double c = 7 * k * share * dt; c > random.nextDouble(); c--) {
            double[] p = toward(o.at[random.nextInt(o.n)], 0.10);
            dust.fire(p[0], p[1], p[2], 0.6 * o.vx + any(-0.2, 0.2), any(0.6, 1.4), 0.6 * o.vz + any(-0.2, 0.2), 0.05, any(0.13, 0.22), 0.6, of, 3.6, 0.5, any(0.25, 0.45));
        }
    }

    /** What burns lights the floor and the walls near it, and itself: the lamp hangs before it. */
    private void lights(Lamp l, On o, double strong) {
        double k = o.taken.burns * o.left * strong, beat = 0.80 + 0.14 * Math.sin(time * 11 + o.taken.own * 40) + 0.10 * Math.sin(time * 23.7 + o.taken.own * 90);
        double[] p = toward(new double[]{o.x, o.y + 0.35, o.z}, 0.62);
        l.set(p[0], p[1], p[2], new float[]{1f, 0.50f, 0.18f}, 46 * k * beat);
        l.shadow = false;
        if (!scene.lamps.contains(l)) scene.lamps.add(l);
    }

    /** Light on it for a moment. (Within it a lamp would only light the insides of its arms.) */
    private void shines(On o, double[] of, double watts, double lasts) {
        double[] p = toward(new double[]{o.x, o.y + 0.4, o.z}, 1.1);
        flashes.light(p[0], p[1], p[2], of, watts, lasts, false);
    }

    private void freezes(On o) {
        if (cast.far(o.x, o.y, o.z) > 45) return;
        shines(o, ShooterShots.lamp(Ammo.ICE), 45, 0.30);
        for (int i = 0; i < o.n; i++) {
            double[] p = o.at[i];
            dust.vapour(p[0], p[1], p[2], any(-0.7, 0.7), any(-0.3, 0.5), any(-0.7, 0.7), 0.10, any(0.30, 0.50), 0.34, any(0.7, 1.3));
        }
        cast.hear("freezes", o.x, o.y, o.z, 1);
    }

    private void thaws(On o) {
        if (cast.far(o.x, o.y, o.z) > AWAY) return;
        for (int i = 0; i < 16; i++) {
            double[] p = o.at[random.nextInt(o.n)];
            dust.shard(p[0], p[1], p[2], any(-1.6, 1.6), any(0.2, 2.2), any(-1.6, 1.6), any(0.008, 0.022), ShooterDust.ICE, 0.4, p[1] - 1.2, any(0.6, 1.3));
        }
        cast.hear("thaws", o.x, o.y, o.z, 1);
    }

    /** One that was frozen has been struck down, by what came along (dx, dy, dz): it falls to pieces, and nothing else is left of it. {@code n} places on it. */
    void shatters(double[][] at, int n, double floor, double dx, double dy, double dz) {
        double x = 0, y = 0, z = 0;
        for (int i = 0; i < n; i++) {
            double[] p = at[i];
            x += p[0] / n;
            y += p[1] / n;
            z += p[2] / n;
            for (int j = 0; j < 6; j++) {
                double k = any(0.4, 2.8);
                dust.shard(p[0] + any(-0.10, 0.10), p[1] + any(-0.10, 0.10), p[2] + any(-0.10, 0.10), dx * k + any(-1.7, 1.7), dy * k + any(-0.2, 2.8), dz * k + any(-1.7, 1.7), any(0.008, 0.026), ShooterDust.ICE, any(0.6, 1.2), floor, any(0.9, 2.2));
            }
            if (cast.far(p[0], p[1], p[2]) < AWAY) for (int j = 0; j < (i < 3 ? 2 : 1); j++) {
                double k = any(0.6, 2.4), size = LUMPS[Math.min(i, LUMPS.length - 1)] * (j == 0 ? 1 : 0.7) * any(0.8, 1.15);
                litter.ice(props.ice[random.nextInt(props.ice.length)], p[0] + any(-0.06, 0.06), p[1] + any(-0.06, 0.06), p[2] + any(-0.06, 0.06), dx * k + any(-1.2, 1.2), dy * k + any(0.2, 2.2), dz * k + any(-1.2, 1.2), size / ShooterProps.LUMP, i % 3 == 0 && j == 0 ? "ice" : null);
            }
            dust.vapour(p[0], p[1], p[2], dx * 0.8 + any(-0.6, 0.6), any(-0.2, 0.6), dz * 0.8 + any(-0.6, 0.6), 0.14, any(0.45, 0.80), 0.42, any(0.9, 1.8));
        }
        dust.ball(x, y, z, 0.3, 1.0, ShooterDust.COLD, 0.7, 0.16);
        flashes.light(x, y + 0.2, z, ShooterShots.lamp(Ammo.ICE), 120, 0.28, false);
        cast.hear("shatters", x, y, z, 1);
    }

    /** Lightning has gone into it, {@code much} of it. */
    static void charge(Taken t, double much) {
        t.charged = Math.min(1, Math.max(t.charged, 0.35) + 0.45 * much);
    }

    /**
     * What came along (dx, dy, dz) and went into somebody at (x, y, z) has met the overshield round them first, whose middle is at (mx, my, mz): it flares
     * there. How far before (x, y, z) that was, metres.
     */
    double meets(Taken t, double mx, double my, double mz, double wide, double high, double x, double y, double z, double dx, double dy, double dz, Ammo loads, double heavy) {
        // (in a room where it is a ball of one metre)
        double px = (x - mx) / wide, py = (y - my) / high, pz = (z - mz) / wide, qx = dx / wide, qy = dy / high, qz = dz / wide;
        double a = qx * qx + qy * qy + qz * qz, b = px * qx + py * qy + pz * qz, c = px * px + py * py + pz * pz - 1, in = b * b - a * c, back = in <= 0 ? 0 : Math.max(0, (b + Math.sqrt(in)) / a);
        double ux = px - qx * back, uy = py - qy * back, uz = pz - qz * back, l = Math.max(1e-6, Math.sqrt(ux * ux + uy * uy + uz * uz));
        // (of a shotgun's many pellets one flares, not all)
        if (t.hits[3] > 0.03) {
            System.arraycopy(t.hits, 0, t.hits, 4, 4);
            t.hits[0] = ux / l;
            t.hits[1] = uy / l;
            t.hits[2] = uz / l;
            t.hits[3] = 0;
            cast.hear("shield_hit", x, y, z, 1);
        }
        double sx = x - dx * back, sy = y - dy * back, sz = z - dz * back, k = Math.sqrt(heavy);
        if (cast.far(sx, sy, sz) > 45) return back;
        double[] of = loads == Ammo.ELECTRIC ? ShooterDust.BRIGHT : SHIELD;
        dust.burst(sx, sy, sz, 0.04 * k, 0.15 * k, of, 5, 0.07);
        for (int i = 0; i < 5 * k; i++) {
            double v = any(1.5, 5);
            dust.spark(sx, sy, sz, -dx * v + any(-2.2, 2.2), -dy * v + any(-1.0, 2.6), -dz * v + any(-2.2, 2.2), any(0.0016, 0.0032), of, any(14, 32), sy - 3, any(0.12, 0.40));
        }
        // lightning runs over all of it
        if (loads == Ammo.ELECTRIC) for (int i = 0; i < (heavy < 0.6 ? 2 : 5); i++) {
            double[] v = {ux / l + any(-0.9, 0.9), uy / l + any(-0.9, 0.9), uz / l + any(-0.9, 0.9)};
            double m = Math.max(1e-3, Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]));
            dust.arc(sx, sy, sz, mx + v[0] / m * wide, my + v[1] / m * high, mz + v[2] / m * wide, 0.12, ShooterDust.BRIGHT, 5.5, any(0.07, 0.14));
        }
        return back;
    }

    private void breaks(On o) {
        o.taken.burst = 0;
        if (cast.far(o.x, o.y, o.z) > 60) return;
        shines(o, new double[]{0.40, 0.72, 1}, 90, 0.26);
        if (!o.taken.within) dust.ball(o.x, o.y, o.z, 0.5, 1.3, SHIELD, 0.9, 0.16);
        for (int i = 0; i < 46; i++) {
            // its panes, all of them at once
            double a = any(0, 6.283), v = any(-0.9, 0.95), r = Math.sqrt(1 - v * v), ux = Math.sin(a) * r, uz = Math.cos(a) * r, k = any(1.2, 4.2);
            dust.shard(o.x + ux * o.wide, o.y + v * o.high, o.z + uz * o.wide, ux * k, v * k + any(0.4, 1.8), uz * k, any(0.010, 0.034), SHIELD, any(1.2, 3.6), o.y - o.high, any(0.45, 1.1));
        }
        cast.hear("shield_breaks", o.x, o.y, o.z, 1);
    }
}
