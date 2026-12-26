package com.larsons.game.mp;

import com.larsons.game.g3d.world.Scene;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Gun;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * What a shot of the looter-shooter looks like until it meets something: the fire at the gun's mouth and the light it throws on the
 * room, the sparks and the smoke that follow it out, and the line it leaves on its way. How large all of that is goes by the type of
 * the gun, and what it is made of by what the gun is loaded with: fire, frost, lightning. A plain shot's line is of the gun's own
 * colour, so that one sees whose it was.
 */
final class ShooterShots {

    /** The light of burning powder. */
    private static final double[] FIRE = {1.0, 0.36, 0.075};
    /** How many shots light up the room at once. */
    private static final int FLASHES = 4;

    /**
     * What comes out of the mouth of a type of gun: how far its star of fire reaches and how far the longest of the tongues in it, metres, how
     * many of those there are and how far the others lean out; for how long, seconds, and how many watts it lights the room with; sparks and
     * clouds of smoke; how hot it leaves the barrel; and half how wide a line its shot draws, metres.
     */
    private record Mouth(double star, double tongue, int tongues, double leans, double lasts, double watts, int sparks, int smoke, double heat, double line) {

        static Mouth of(Gun.Kind k) {
            return switch (k) {
                case PISTOL -> new Mouth(0.105, 0.30, 3, 0.28, 0.046, 70, 4, 2, 0.35, 0.012);
                case SHOTGUN -> new Mouth(0.185, 0.62, 5, 0.28, 0.070, 150, 11, 5, 0.90, 0.008);
                case SMG -> new Mouth(0.080, 0.22, 3, 0.35, 0.036, 45, 2, 1, 0.14, 0.009);
                case MACHINE_GUN -> new Mouth(0.095, 0.40, 4, 0.60, 0.042, 75, 3, 1, 0.18, 0.012);
                case LMG -> new Mouth(0.130, 0.52, 5, 0.40, 0.050, 105, 5, 2, 0.22, 0.014);
                // (its brake blows to both sides)
                case SNIPER -> new Mouth(0.140, 1.10, 3, 1.70, 0.085, 210, 9, 6, 1.20, 0.020);
                case ROCKET -> new Mouth(0.160, 0.45, 5, 0.50, 0.090, 160, 8, 6, 1.20, 0.012);
            };
        }
    }

    private static final Mouth[] MOUTHS = Arrays.stream(Gun.Kind.values()).map(Mouth::of).toArray(Mouth[]::new);

    /** A shot on its way: from the gun's mouth, along, how far, of which colour, and for how long it has been; and the thin cloud some leave behind them, for how long. */
    private static final class Flight {
        double x, y, z, dx, dy, dz, far, wide, tail, strong, age, trail;
        double[] rgb, thin;
        boolean jumps;
    }

    /** The fire at the mouth of a gun ({@code at}: it moves with that), for a moment: along which way, how large, its rim's colour, whether lightning is in it, and which of the many shapes it can have. */
    private record Flame(double[] at, double dx, double dy, double dz, Mouth mouth, double size, double[] rim, boolean jumps, long shape, double[] age) {}

    /** A barrel that still smokes, and how much; or out of which cold vapour sinks. */
    private static final class Hot {
        Fighter by;
        double heat;
        boolean cold;
    }

    private final Scene scene;
    private final ShooterDust dust;
    private final ShooterFlashes flashes;
    private final List<Flight> flights = new ArrayList<>();
    private final List<Flame> flames = new ArrayList<>();
    private final List<Hot> hot = new ArrayList<>();
    private final Random random = new Random();

    ShooterShots(Scene scene, ShooterDust dust) {
        this.scene = scene;
        this.dust = dust;
        flashes = new ShooterFlashes(scene, dust, FLASHES);
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** A gun's colour as light, as strong as every other gun's. */
    static double[] of(int rgb) {
        float[] c = Avatar.linear(rgb);
        double most = Math.max(1e-3, Math.max(c[0], Math.max(c[1], c[2])));
        return new double[]{c[0] / most, c[1] / most, c[2] / most};
    }

    /** The light of what a gun is loaded with; a plain shot's is that of powder. */
    static double[] light(Ammo loads) {
        return switch (loads) {
            case KINETIC -> FIRE;
            case FIRE -> ShooterDust.FLAMES;
            case ICE -> ShooterDust.COLD;
            case ELECTRIC -> ShooterDust.BRIGHT;
        };
    }

    /** ... and as a lamp's, which is paler. */
    static double[] lamp(Ammo loads) {
        return switch (loads) {
            case KINETIC -> new double[]{1, 0.60, 0.28};
            case FIRE -> new double[]{1, 0.50, 0.18};
            case ICE -> new double[]{0.42, 0.74, 1};
            case ELECTRIC -> new double[]{1, 0.74, 0.45};
        };
    }

    /**
     * {@code by} has fired a gun of the colour {@code rgb}, loaded with {@code loads}, the way (dx, dy, dz). {@code own}: the player's own, at the
     * end of their arm; {@code near}: whether it is near enough to light up the room.
     */
    void fired(Fighter by, double dx, double dy, double dz, Gun.Kind gun, Ammo loads, int rgb, boolean own, boolean near) {
        Mouth is = MOUTHS[gun.ordinal()];
        double[] m = by.muzzle(), c = of(rgb), f = light(loads), rim = {0.88 * f[0] + 0.12 * c[0], 0.88 * f[1] + 0.12 * c[1], 0.88 * f[2] + 0.12 * c[2]};
        // (one's own is close by: smaller, and smaller yet when one looks over the gun or through a scope, so as not to hide what one shoots at)
        boolean scoped = own && by.scoped();
        double size = (scoped ? 0.16 : own ? 0.80 - 0.30 * by.aim : 1.0) * (loads == Ammo.FIRE ? 1.15 : 1);
        if (flames.size() < 40) flames.add(new Flame(m, dx, dy, dz, is, size, rim, loads == Ammo.ELECTRIC, random.nextLong(), new double[1]));
        if (!near) return;
        flashes.light(m[0] + dx * 0.25, m[1] + 0.06, m[2] + dz * 0.25, lamp(loads), is.watts * (own ? 0.45 : 0.7), Math.max(0.050, is.lasts * 1.08), false);
        boolean large = is.sparks > 5;
        int sparks = loads == Ammo.FIRE ? is.sparks * 3 / 2 + 1 : is.sparks, smoke = scoped ? 1 : is.smoke;
        for (int i = 0; i < sparks; i++) {
            double k = any(4, large ? 15 : 11), out = large ? 0.24 : 0.16, vx = (dx + any(-out, out)) * k, vy = (dy + any(-out, out)) * k + 0.4, vz = (dz + any(-out, out)) * k;
            if (loads == Ammo.ICE) dust.shard(m[0], m[1], m[2], vx * 0.6, vy * 0.6, vz * 0.6, any(0.0020, 0.0050), ShooterDust.ICE, 7, by.y, any(0.20, 0.55));
            else dust.spark(m[0], m[1], m[2], vx, vy, vz, any(0.0016, 0.0034), loads == Ammo.ELECTRIC ? ShooterDust.BRIGHT : ShooterDust.EMBERS, any(14, 34), by.y, any(0.10, 0.38));
        }
        for (int i = 0; i < smoke; i++) {
            double k = any(0.6, large ? 5.0 : 3.0), out = large ? 0.22 : 0.12, wide = large ? 0.05 : 0.03, to = any(0.6, 1.0) * (large ? 0.42 : 0.24);
            double x = m[0] + dx * 0.05, y = m[1] + dy * 0.05, z = m[2] + dz * 0.05, vx = (dx + any(-out, out)) * k, vy = (dy + any(-out, out)) * k, vz = (dz + any(-out, out)) * k;
            if (loads == Ammo.ICE) dust.vapour(x, y, z, vx, vy, vz, wide, to, own ? 0.22 : 0.32, any(0.7, 1.4));
            else dust.smoke(x, y, z, vx, vy, vz, wide, to, own ? 0.26 : 0.36, any(0.8, 1.7));
        }
        if (gun == Gun.Kind.SNIPER && !scoped) {
            // a ring of smoke that its long barrel blows
            double l = Math.hypot(dx, dz), ux = l < 1e-6 ? 1 : dz / l, uz = l < 1e-6 ? 0 : -dx / l, wx = -uz * dy, wy = uz * dx - ux * dz, wz = ux * dy;
            for (int i = 0; i < 10; i++) {
                double a = i * 0.628, cos = Math.cos(a), sin = Math.sin(a), ox = ux * cos + wx * sin, oy = wy * sin, oz = uz * cos + wz * sin;
                dust.smoke(m[0] + dx * 0.10 + ox * 0.03, m[1] + dy * 0.10 + oy * 0.03, m[2] + dz * 0.10 + oz * 0.03, dx * 3.4 + ox * 1.3, dy * 3.4 + oy * 1.3, dz * 3.4 + oz * 1.3, 0.025, 0.11, 0.22, any(0.7, 1.0));
            }
        }
        if (gun == Gun.Kind.ROCKET) blowsBack(by, dx, dy, dz, own);
        Hot h = null;
        for (Hot o : hot) if (o.by == by) h = o;
        if (h == null) hot.add(h = new Hot());
        h.by = by;
        h.cold = loads == Ammo.ICE;
        h.heat = Math.min(1.6, h.heat + is.heat);
    }

    /**
     * One of the dead fires a gun of its own, whose mouth is at {@code at} and stays there however that moves, the way (dx, dy, dz): old powder, {@code size} times as much of it as a player's
     * gun of the type {@code gun} takes. {@code floor}: how high the ground is there; {@code near}: whether it is near enough to light up the room.
     */
    void theirs(double[] at, double dx, double dy, double dz, Gun.Kind gun, double size, double floor, boolean near) {
        Mouth is = MOUTHS[gun.ordinal()];
        if (flames.size() < 40) flames.add(new Flame(at, dx, dy, dz, is, size, FIRE, false, random.nextLong(), new double[1]));
        if (!near) return;
        flashes.light(at[0] + dx * 0.3 * size, at[1] + dy * 0.3 * size + 0.06, at[2] + dz * 0.3 * size, lamp(Ammo.KINETIC), is.watts * size, Math.max(0.050, is.lasts * 1.08), false);
        for (int i = 0; i < is.sparks; i++) {
            double k = any(4, 13), out = 0.18;
            dust.spark(at[0], at[1], at[2], (dx + any(-out, out)) * k, (dy + any(-out, out)) * k + 0.4, (dz + any(-out, out)) * k, any(0.0018, 0.0038), ShooterDust.EMBERS, any(14, 34), floor, any(0.10, 0.40));
        }
        for (int i = 0; i < is.smoke; i++) {
            double k = any(0.6, 4), out = 0.15;
            dust.smoke(at[0], at[1], at[2], (dx + any(-out, out)) * k, (dy + any(-out, out)) * k, (dz + any(-out, out)) * k, 0.035 * size, any(0.25, 0.42) * size, 0.34, any(0.8, 1.8));
        }
    }

    /** What a launcher blows out of its other end. */
    private void blowsBack(Fighter by, double dx, double dy, double dz, boolean own) {
        double[] p = by.port();
        // (one's own is right beside the camera: only what is well behind that may be seen)
        double off = own ? 0.9 : 0.1, x = p[0] - dx * off, y = p[1] - dy * off, z = p[2] - dz * off;
        dust.burst(x, y, z, 0.20, 0.55, FIRE, 9, 0.10);
        flashes.light(x - dx * 0.6, y, z - dz * 0.6, lamp(Ammo.KINETIC), own ? 40 : 170, 0.14, false);
        for (int i = 0; i < 9; i++) {
            double k = -any(3, 13), out = 0.22;
            dust.fire(x, y, z, (dx + any(-out, out)) * k, (dy + any(-out, out)) * k, (dz + any(-out, out)) * k, any(0.08, 0.14), any(0.35, 0.65), 0.85, FIRE, 6, 0.30, any(0.45, 0.95));
        }
        for (int i = 0; i < 9; i++) {
            double k = -any(2, 11), out = 0.30;
            dust.smoke(x, y, z, (dx + any(-out, out)) * k, (dy + any(-out, out)) * k + 0.2, (dz + any(-out, out)) * k, any(0.10, 0.18), any(0.55, 1.05), 0.36, any(1.3, 2.6));
        }
        for (int i = 0; i < 12; i++) {
            double k = -any(5, 16), out = 0.25;
            dust.spark(x, y, z, (dx + any(-out, out)) * k, (dy + any(-out, out)) * k + 0.5, (dz + any(-out, out)) * k, any(0.0020, 0.0042), ShooterDust.EMBERS, any(16, 36), by.y, any(0.20, 0.60));
        }
        for (int i = 0; i < 7; i++) {
            // the ground behind them feels it
            double a = any(-0.7, 0.7), k = any(1.4, 3.4), cos = Math.cos(a), sin = Math.sin(a), bx = -dx * cos + dz * sin, bz = -dz * cos - dx * sin;
            dust.cloud(x + bx * any(0.4, 1.6), by.y + 0.08, z + bz * any(0.4, 1.6), bx * k, any(0.1, 0.5), bz * k, 0.14, any(0.5, 0.9), 0.24, ShooterDust.STONE, any(0.9, 1.8));
        }
    }

    /** A shot of a gun of the colour {@code rgb}, loaded with {@code loads}, flies from (from[0], from[1], from[2]) to (tx, ty, tz); {@code pellet}: one of many. */
    void flies(double[] from, double tx, double ty, double tz, Gun.Kind gun, Ammo loads, int rgb, boolean pellet) {
        double dx = tx - from[0], dy = ty - from[1], dz = tz - from[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1.2 || flights.size() >= 160) return;
        Flight f = new Flight();
        f.x = from[0];
        f.y = from[1];
        f.z = from[2];
        f.dx = dx / l;
        f.dy = dy / l;
        f.dz = dz / l;
        f.far = Math.min(l, 260);
        f.wide = MOUTHS[gun.ordinal()].line;
        f.tail = pellet ? 9 : gun == Gun.Kind.SNIPER ? 24 : 15;
        f.strong = pellet ? 3 : 6;
        double[] c = of(rgb);
        f.rgb = switch (loads) {
            case KINETIC -> new double[]{0.30 + 0.70 * c[0], 0.22 + 0.78 * c[1], 0.12 + 0.88 * c[2]};
            case FIRE -> new double[]{1.0, 0.40, 0.09};
            case ICE -> new double[]{0.50, 0.82, 1.0};
            case ELECTRIC -> ShooterDust.BRIGHT;
        };
        f.jumps = loads == Ammo.ELECTRIC;
        if (gun == Gun.Kind.SNIPER || loads == Ammo.ICE && !pellet) {
            f.trail = gun == Gun.Kind.SNIPER ? 0.60 : 0.32;
            f.thin = loads == Ammo.KINETIC ? new double[]{0.5 + 0.5 * c[0], 0.5 + 0.5 * c[1], 0.5 + 0.5 * c[2]} : f.rgb;
        }
        flights.add(f);
        if (loads != Ammo.FIRE) return;
        // embers fall out of the line it draws
        for (int i = 0; i < (pellet ? 1 : 5); i++) {
            double at = any(0.8, Math.min(f.far, 16)), k = any(4, 16);
            dust.glowing(f.x + f.dx * at, f.y + f.dy * at, f.z + f.dz * at, f.dx * k + any(-0.5, 0.5), f.dy * k + any(-0.4, 0.5), f.dz * k + any(-0.5, 0.5), any(0.004, 0.008), 0.002, 0.9, ShooterDust.EMBERS, any(12, 26), any(0.20, 0.55));
        }
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        // a shot is too fast to follow: a line that is gone at once
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            double t = f.age, flown = 4 + t * 520, head = Math.min(f.far, flown), tail = Math.max(0, flown - f.tail);
            if (f.jumps) {
                double k = 1 - t / LIGHTNING;
                if (k > 0) {
                    line(f, 0, head, f.wide * 0.7, f.strong * 0.7 * k * k);
                    scene.streaks.arc(f.x, f.y, f.z, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head, 0.05 + 0.004 * Math.min(30, head), f.rgb[0] * f.strong * k, f.rgb[1] * f.strong * k, f.rgb[2] * f.strong * k, f.x * 7.31 - Math.floor(f.x * 7.31));
                }
            } else if (tail < f.far - 0.01) line(f, tail, head, f.wide, f.strong);
            if (f.trail > 0 && t < f.trail) {
                // (a thin cloud that widens and is gone)
                double k = 1 - t / f.trail, wide = 0.006 + 0.030 * (1 - k), v = 0.16 * k * k * 0.012 / wide;
                scene.streaks.line(f.x + f.dx * 0.5, f.y + f.dy * 0.5, f.z + f.dz * 0.5, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head, wide, f.thin[0] * v, f.thin[1] * v, f.thin[2] * v);
            }
            f.age += dt;
            if (f.age >= f.trail && (f.jumps ? f.age >= LIGHTNING : tail >= f.far - 0.01)) flights.remove(i);
        }
        for (int i = flames.size() - 1; i >= 0; i--) {
            Flame f = flames.get(i);
            if (f.age[0] < f.mouth.lasts) burns(f);
            f.age[0] += dt;
            if (f.age[0] >= f.mouth.lasts) flames.remove(i);
        }
        flashes.update(dt);
        for (int i = hot.size() - 1; i >= 0; i--) {
            Hot h = hot.get(i);
            h.heat -= dt * 0.75;
            if (h.heat <= 0) {
                hot.remove(i);
                continue;
            }
            if (h.by.scoped()) continue;
            double[] m = h.by.muzzle();
            for (double n = 26 * Math.min(1, h.heat) * dt; n > random.nextDouble(); n--) {
                double thick = 0.22 * Math.min(1, h.heat + 0.2);
                if (h.cold) dust.vapour(m[0], m[1], m[2], h.by.vx * 0.5 + any(-0.06, 0.06), any(-0.18, 0.02), h.by.vz * 0.5 + any(-0.06, 0.06), any(0.008, 0.014), any(0.05, 0.11), thick, any(0.6, 1.2));
                else dust.smoke(m[0], m[1], m[2], h.by.vx * 0.5 + any(-0.06, 0.06), any(0.22, 0.42), h.by.vz * 0.5 + any(-0.06, 0.06), any(0.008, 0.014), any(0.05, 0.11), thick, any(0.7, 1.5));
            }
        }
    }

    /** For how long a shot of lightning is to be seen, seconds. */
    private static final double LIGHTNING = 0.080;

    private void line(Flight f, double from, double to, double wide, double k) {
        scene.streaks.line(f.x + f.dx * from, f.y + f.dy * from, f.z + f.dz * from, f.x + f.dx * to, f.y + f.dy * to, f.z + f.dz * to, wide, f.rgb[0] * k, f.rgb[1] * k, f.rgb[2] * k);
    }

    /** A star of fire round the mouth, tongues of it ahead, and a glow of its rim's colour round it all. */
    private void burns(Flame f) {
        Mouth is = f.mouth;
        double[] m = f.at, c = f.rim;
        double t = f.age[0] / is.lasts, k = 1 - t * t, size = f.size * (0.62 + 0.38 * Math.min(1, t * 5));
        Random r = new Random(f.shape);
        double wide = is.star * size, far = is.tongue * size;
        scene.streaks.ball(m[0], m[1], m[2], wide * 1.9, c[0] * 0.55 * k, c[1] * 0.55 * k, c[2] * 0.55 * k);
        scene.streaks.burst(m[0] + f.dx * 0.02, m[1] + f.dy * 0.02, m[2] + f.dz * 0.02, wide, c[0] * 9 * k, c[1] * 9 * k, c[2] * 9 * k, r.nextDouble());
        // two ways square to the barrel
        double l = Math.hypot(f.dx, f.dz), ux = l < 1e-6 ? 1 : f.dz / l, uz = l < 1e-6 ? 0 : -f.dx / l;
        double vx = -uz * f.dy, vy = uz * f.dx - ux * f.dz, vz = ux * f.dy;
        int n = is.tongues;
        boolean sides = is.leans > 1;
        double first = sides ? 0 : r.nextDouble();
        for (int i = 0; i < n; i++) {
            // the first straight ahead, the others leaning out all round
            double a = (first + (i + (sides ? 1 : 0.6 * r.nextDouble())) / (n - 1)) * 2 * Math.PI, out = i == 0 ? 0 : is.leans * (1 + 1.5 * r.nextDouble() * (sides ? 0.2 : 1));
            double long_ = far * (i == 0 ? 1 : 0.45 + 0.30 * r.nextDouble()) / (sides && i > 0 ? 1.7 : 1), w = long_ * (i == 0 ? is.tongue > 0.8 ? 0.12 : 0.20 : 0.24);
            double x = f.dx + (ux * Math.cos(a) + vx * Math.sin(a)) * out, y = f.dy + vy * Math.sin(a) * out, z = f.dz + (uz * Math.cos(a) + vz * Math.sin(a)) * out;
            scene.streaks.tongue(m[0] - x * 0.01, m[1] - y * 0.01, m[2] - z * 0.01, m[0] + x * long_, m[1] + y * long_, m[2] + z * long_, w, c[0] * 8 * k, c[1] * 8 * k, c[2] * 8 * k, r.nextDouble());
        }
        for (int i = 0; i < (f.jumps ? 4 : 0); i++) {
            // lightning that finds its way back to the barrel
            double a = r.nextDouble() * 6.283, out = (0.10 + 0.22 * r.nextDouble()) * (0.6 + 2 * is.star) * f.size, on = (r.nextDouble() * 0.5 - 0.2) * far;
            scene.streaks.arc(m[0], m[1], m[2], m[0] + f.dx * on + (ux * Math.cos(a) + vx * Math.sin(a)) * out, m[1] + f.dy * on + vy * Math.sin(a) * out, m[2] + f.dz * on + (uz * Math.cos(a) + vz * Math.sin(a)) * out,
                    0.030 * f.size, c[0] * 6 * k, c[1] * 6 * k, c[2] * 6 * k, r.nextDouble());
        }
    }
}
