package com.larsons.game.mp;

import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Charge;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Play;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * What players of the looter-shooter throw and fire that flies for a while, on its way: grenades that turn over and over and shine the
 * faster the sooner they go off, rockets with fire and smoke behind them ({@link Charge}). What it looks like when they do go off is
 * another's to say ({@link ShooterBlasts}).
 */
final class ShooterCharges {

    /** So many of them light what they fly past; and how many places of its way a grenade leaves a line through. */
    private static final int LIT = 5, TAIL = 12;
    /** So long it takes from the hand, or from the gun's mouth, to where the rules have it, seconds. */
    private static final double JOINS = 0.16;
    /** How much larger than in the hand a grenade is in the air. */
    private static final double LARGE = 1.25;

    /** One of them: since when it flies, how far from where the rules have it it began, how it is turned and how fast it turns on; and where it was. */
    private static final class Flying {
        final Thing thing = new Thing();
        double age, dx, dy, dz, x, y, z, vx, vy, vz, spins, ax, az, seen, smokes;
        double[] turned = {0, 0, 0, 1};
        final double[][] tail = new double[TAIL][3];
        int filled;
        /** A rocket's fire, as it is heard; how often a grenade has bounced, and its light has beaten. */
        ShooterEars.Heard heard;
        int bounces, beats;
    }

    private final Play play;
    private final Scene scene;
    private final ShooterProps props;
    private final ShooterCast cast;
    private final ShooterDust dust;
    private final Map<Charge, Flying> all = new HashMap<>();
    private final Lamp[] lamps = new Lamp[LIT];
    private final Random random = new Random();
    private double time;

    ShooterCharges(Play play, Scene scene, ShooterProps props, ShooterCast cast, ShooterDust dust) {
        this.play = play;
        this.scene = scene;
        this.props = props;
        this.cast = cast;
        this.dust = dust;
        for (int i = 0; i < lamps.length; i++) {
            lamps[i] = new Lamp();
            lamps[i].shadow = false;
        }
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** {@code c} has just left the hand, or the gun, of {@code by} (null: of somebody who is not to be seen). */
    void launched(Charge c, Fighter by) {
        double[] at = new double[3];
        play.place(c, at);
        Flying f = new Flying();
        if (by != null) {
            double[] from = c.item == null ? by.muzzle() : by.palm();
            // (never from farther off than an arm and a gun are long)
            double dx = from[0] - at[0], dy = from[1] - at[1], dz = from[2] - at[2];
            if (dx * dx + dy * dy + dz * dz < 9) {
                f.dx = dx;
                f.dy = dy;
                f.dz = dz;
            }
        }
        f.x = at[0] + f.dx;
        f.y = at[1] + f.dy;
        f.z = at[2] + f.dz;
        if (c.item != null) {
            f.thing.be(props.items.get(c.item));
            f.spins = any(9, 15);
            f.turned = Limbs.then(Limbs.about(0, 0, 1, any(0, 6.28)), Limbs.about(0, 1, 0, any(0, 6.28)));
            cast.hear("throws", f.x, f.y, f.z, 1);
        } else {
            f.heard = cast.ears.goesOn("rocket_flies", f.x, f.y, f.z, 0);
            Gun gun = by != null && by.gun.kind == Gun.Kind.ROCKET ? by.gun : Gun.even(Gun.Kind.ROCKET, 0.5);
            f.thing.be(props.held(gun).round());
            Arm.dye(f.thing, gun.rgb(), 1.6);
            f.spins = 11;
        }
        double v = Math.max(1e-6, Math.hypot(c.vx, c.vz));
        f.ax = c.vz / v;
        f.az = -c.vx / v;
        all.put(c, f);
        scene.things.add(f.thing);
    }

    /** {@code c} is not in the air any more. */
    void ends(Charge c) {
        // (that of somebody else goes off as another one than the one that flew: the same number of the same player's)
        Charge is = null;
        for (Charge o : all.keySet()) if (o == c || o.who == c.who && o.number == c.number) is = o;
        if (is != null) lets(all.remove(is));
    }

    private void lets(Flying f) {
        scene.things.remove(f.thing);
        if (f.heard != null) f.heard.stop();
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        time += dt;
        int lit = 0;
        double[] at = new double[3];
        for (Charge c : play.charges()) {
            Flying f = all.get(c);
            if (f == null) continue;
            f.seen = time;
            f.age += dt;
            play.place(c, at);
            double joins = Math.max(0, 1 - f.age / JOINS);
            joins *= joins;
            double x = at[0] + f.dx * joins, y = at[1] + f.dy * joins, z = at[2] + f.dz * joins;
            if (dt > 1e-5) {
                f.vx = (x - f.x) / dt;
                f.vy = (y - f.y) / dt;
                f.vz = (z - f.z) / dt;
            }
            boolean near = cast.far(x, y, z) < 60;
            double[] light;
            double watts;
            if (c.item == null) {
                light = ShooterShots.lamp(c.loads);
                watts = 130;
                if (f.heard != null) f.heard.at(x, y, z, Math.min(1, f.age / 0.10));
                rocket(c, f, x, y, z, dt, near);
            } else {
                light = ShooterFinds.own(c.item.rgb);
                watts = grenade(c, f, x, y, z, dt, near);
            }
            f.x = x;
            f.y = y;
            f.z = z;
            f.thing.shown = true;
            if (lit < LIT && near) {
                Lamp l = lamps[lit++].set(x, y + 0.12, z, new float[]{(float) light[0], (float) light[1], (float) light[2]}, watts);
                l.shadow = false;
                if (!scene.lamps.contains(l)) scene.lamps.add(l);
            }
        }
        for (int i = lit; i < LIT; i++) scene.lamps.remove(lamps[i]);
        // (one of whose end nothing has been heard)
        all.values().removeIf(f -> {
            if (f.seen == time) return false;
            lets(f);
            return true;
        });
    }

    /** A grenade: how many watts it shines with. */
    private double grenade(Charge c, Flying f, double x, double y, double z, double dt, boolean near) {
        double v = Math.sqrt(f.vx * f.vx + f.vy * f.vy + f.vz * f.vz), left = Math.max(0, 1 - f.age * 60 / Charge.FUSE);
        // (it rolls on when it lies, and stops)
        double spin = f.age < 0.05 ? f.spins : Math.min(f.spins, v * 1.6);
        f.turned = Limbs.then(f.turned, Limbs.about(f.ax, 0, f.az, spin * dt));
        turn(f.thing, f.turned, x, y, z, LARGE);
        // it beats like a heart, faster and faster
        double beats = 2.2 * f.age + 3.4 * f.age * f.age, beat = Math.pow(0.5 + 0.5 * Math.sin(2 * Math.PI * beats), 3), shines = 0.45 + 0.55 * beat + 1.4 * Math.max(0, 1 - left * 9);
        double[] of = ShooterFinds.own(c.item.rgb);
        Arm.dye(f.thing, c.item.rgb, 0.6 + 1.5 * shines);
        if ((int) (beats + 0.75) > f.beats) {
            f.beats = (int) (beats + 0.75);
            cast.hear("fuse", x, y, z, 0.35 + 0.65 * (1 - left));
        }
        if (c.bounces > f.bounces) {
            f.bounces = c.bounces;
            cast.hear("bounce", x, y, z, Math.clamp(v / 9, 0.12, 1));
        }
        // (one that has just left one's own hand must not fill the picture with light)
        double off = 0.55 * shines * ShooterCast.faint(cast.far(x, y, z));
        scene.streaks.ball(x, y, z, 0.16 + 0.05 * beat, of[0] * off, of[1] * off, of[2] * off);
        // a line of light through where it has been
        System.arraycopy(f.tail, 0, f.tail, 1, TAIL - 1);
        f.tail[0] = new double[]{x, y, z};
        f.filled = Math.min(TAIL, f.filled + 1);
        if (v > 1.5) for (int i = 1; i < f.filled; i++) {
            double[] a = f.tail[i - 1], b = f.tail[i];
            double k = 1 - (i - 0.5) / TAIL, much = 0.9 * k * k * ShooterCast.faint(cast.far(b[0], b[1], b[2]) + 0.3);
            scene.streaks.line(a[0], a[1], a[2], b[0], b[1], b[2], 0.026 * k, of[0] * much, of[1] * much, of[2] * much);
        }
        if (!near) return 0;
        for (double n = (c.item == Item.ELECTRIC ? 34 : 22) * dt; n > random.nextDouble(); n--) {
            switch (c.item) {
                case ICE -> dust.vapour(x, y, z, any(-0.2, 0.2), any(-0.3, 0.1), any(-0.2, 0.2), 0.03, any(0.10, 0.18), 0.30, any(0.4, 0.8));
                case ELECTRIC -> dust.arc(x, y, z, x + any(-0.2, 0.2), y + any(-0.2, 0.2), z + any(-0.2, 0.2), 0.05, ShooterDust.BRIGHT, 4, any(0.04, 0.08));
                case FIRE -> dust.fire(x, y, z, any(-0.2, 0.2), any(0.1, 0.5), any(-0.2, 0.2), 0.03, any(0.08, 0.14), 0.7, ShooterDust.FLAMES, 4, 0.6, any(0.25, 0.45));
                default -> dust.spark(x, y, z, any(-1.2, 1.2), any(0.4, 2.2), any(-1.2, 1.2), 0.0020, of, any(10, 24), y - 2, any(0.15, 0.40));
            }
        }
        return 7 * shines + 26 * Math.max(0, 1 - left * 9);
    }

    private void rocket(Charge c, Flying f, double x, double y, double z, double dt, boolean near) {
        double v = Math.sqrt(c.vx * c.vx + c.vy * c.vy + c.vz * c.vz), dx = c.vx / v, dy = c.vy / v, dz = c.vz / v;
        // it turns about the way it flies
        double[] head = {dx, dy, dz}, left = Limbs.cross(0, 1, 0, dx, dy, dz);
        double l = Math.max(1e-6, Math.sqrt(left[0] * left[0] + left[1] * left[1] + left[2] * left[2]));
        for (int i = 0; i < 3; i++) left[i] /= l;
        double[] up = Limbs.cross(dx, dy, dz, left[0], left[1], left[2]);
        turn(f.thing, Limbs.then(Limbs.about(0, 0, 1, f.age * f.spins), Limbs.turn(left, up, head, new double[4])), x, y, z, 1);
        double tx = x - dx * 0.24, ty = y - dy * 0.24, tz = z - dz * 0.24, beat = 0.8 + 0.4 * random.nextDouble();
        double[] of = ShooterShots.light(c.loads);
        double glows = 0.8 * beat * ShooterCast.faint(cast.far(tx, ty, tz) * 0.7);
        scene.streaks.ball(tx, ty, tz, 0.30, of[0] * glows, of[1] * glows, of[2] * glows);
        for (int i = 0; i < 2; i++) {
            double far = (i == 0 ? 0.95 : 0.50) * beat;
            scene.streaks.tongue(tx, ty, tz, tx - dx * far, ty - dy * far, tz - dz * far, 0.10, of[0] * 7, of[1] * 7, of[2] * 7, random.nextDouble());
        }
        if (c.loads == Ammo.ELECTRIC) for (int i = 0; i < 2; i++) {
            scene.streaks.arc(x + dx * 0.15, y + dy * 0.15, z + dz * 0.15, tx - dx * any(0.2, 0.9) + any(-0.25, 0.25), ty - dy * any(0.2, 0.9) + any(-0.25, 0.25), tz - dz * any(0.2, 0.9) + any(-0.25, 0.25), 0.08, of[0] * 5, of[1] * 5, of[2] * 5, random.nextDouble());
        }
        if (!near) return;
        // smoke all along its way, however far that was since the last frame
        double went = Math.sqrt((x - f.x) * (x - f.x) + (y - f.y) * (y - f.y) + (z - f.z) * (z - f.z));
        for (f.smokes += went; f.smokes > 0.30; f.smokes -= 0.30) {
            double back = f.smokes - 0.30, sx = tx - dx * back, sy = ty - dy * back, sz = tz - dz * back;
            if (c.loads == Ammo.ICE) dust.vapour(sx, sy, sz, any(-0.3, 0.3) - dx * 1.5, any(-0.2, 0.3), any(-0.3, 0.3) - dz * 1.5, 0.08, any(0.32, 0.55), 0.34, any(0.9, 1.7));
            else {
                dust.smoke(sx, sy, sz, any(-0.3, 0.3) - dx * 1.5, any(-0.1, 0.4), any(-0.3, 0.3) - dz * 1.5, 0.08, any(0.34, 0.62), 0.38, any(1.0, 1.9));
                if (random.nextInt(3) == 0) dust.fire(sx, sy, sz, -dx * 2, any(0, 0.4), -dz * 2, 0.07, any(0.16, 0.26), 0.7, of, 4, 0.5, any(0.20, 0.38));
            }
            if (random.nextInt(2) == 0) dust.spark(sx, sy, sz, any(-2, 2) - dx * 4, any(-1.5, 2.5), any(-2, 2) - dz * 4, any(0.0018, 0.0036), c.loads == Ammo.ICE ? ShooterDust.COLD : c.loads == Ammo.ELECTRIC ? ShooterDust.BRIGHT : ShooterDust.EMBERS, any(14, 34), sy - 3, any(0.2, 0.6));
        }
    }

    /** {@code t} at (x, y, z), turned by {@code q}, so many times as large. */
    private static void turn(Thing t, double[] q, double x, double y, double z, double large) {
        double[] v = new double[3];
        for (int i = 0; i < 3; i++) {
            Limbs.rotate(q, i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0, v);
            for (int r = 0; r < 3; r++) t.matrix[i * 4 + r] = (float) (v[r] * large);
        }
        t.matrix[12] = (float) x;
        t.matrix[13] = (float) y;
        t.matrix[14] = (float) z;
    }
}
