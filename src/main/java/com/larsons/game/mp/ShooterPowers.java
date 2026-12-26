package com.larsons.game.mp;

import com.larsons.game.g3d.world.Scene;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;

import java.util.Random;

/**
 * What the powerups look like in the looter-shooter: the light that breaks out of one in the hand and runs up whoever uses it; for as long
 * as it works, light along their edges, and what one who is fast leaves behind and one who leaps far pushes off from; and the overshield
 * that {@link Item#SHIELD} puts round them, of which one sees nothing from within but where something strikes it.
 */
final class ShooterPowers {

    /** How strong the light along somebody's edges is, and along one's own arms; how long one of several colours stays before the next. */
    private static final double SHINES = 0.55, OWN = 0.36, CHANGES = 1.1;
    /** How high over their feet the middle of an overshield is, and how far from there it reaches to each side and up: standing, and down. */
    private static final double[] STANDS = {0.93, 0.66, 1.12}, LIES = {0.40, 0.88, 0.62};
    private static final double[][] NOWHERE = {};

    /** What there is of all this on one of the players. */
    private static final class One {
        final ShooterElements.Taken shield = new ShooterElements.Taken();
        final float[] shows = new float[4];
        double before, lit;
        double[] of = {1, 1, 1};
        boolean ground = true;
    }

    private final Play play;
    private final Scene scene;
    private final ShooterDust dust;
    private final ShooterElements elements;
    private final ShooterCast cast;
    private final ShooterFlashes flashes;
    private final One[] ones = new One[Arena.SEATS];
    private final Item[] works = new Item[Item.BOOSTS];
    private final Random random = new Random();
    private double time;

    ShooterPowers(Play play, Scene scene, ShooterDust dust, ShooterElements elements, ShooterCast cast) {
        this.play = play;
        this.scene = scene;
        this.dust = dust;
        this.elements = elements;
        this.cast = cast;
        flashes = new ShooterFlashes(scene, dust, 3);
        for (int i = 0; i < ones.length; i++) {
            ones[i] = new One();
            ones[i].shield.anew(i * 0.371);
        }
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** The light of {@code item}. (That of what heals is paler: red at the edge of one's eye means something else.) */
    static double[] light(Item item) {
        double[] c = ShooterFinds.own(item.rgb);
        if (item == Item.HEALTH) for (int i = 0; i < 3; i++) c[i] = 0.55 * c[i] + 0.45 * new double[]{1, 0.62, 0.40}[i];
        return c;
    }

    /** The player in place {@code who} has used {@code item} up: it works from now on. */
    void used(int who, Item item) {
        Fighter f = cast.fighter(who);
        if (f == null) return;
        boolean own = who == play.number && cast.within();
        double[] of = light(item), p = f.palm();
        // it breaks in the hand ...
        // (one's own are so near that they have to be finer)
        double fine = own ? 0.36 : 1;
        dust.ball(p[0], p[1], p[2], 0.03, own ? 0.085 : 0.32, of, own ? 1.1 : 2.4, own ? 0.16 : 0.22);
        for (int i = 0; i < 18; i++) dust.spark(p[0], p[1], p[2], any(-1.7, 1.7), any(0.2, 2.7), any(-1.7, 1.7), any(0.0014, 0.0030) * fine, of, any(12, 30), f.y, any(0.2, 0.6));
        // ... and runs up whoever held it
        for (int i = 0; i < 3; i++) {
            dust.later = i * 0.11;
            dust.ring(f.x, f.y + 0.06 + i * 0.55, f.z, 0, 1, 0, 0.15, own ? 1.5 : 0.95 - 0.14 * i, 0.26, of, 0.9 - 0.2 * i, 0.44);
        }
        dust.later = 0;
        for (int i = 0; i < 52; i++) {
            double a = any(0, 6.283), r = own ? any(0.6, 1.7) : any(0.22, 0.55), s = Math.sin(a), c = Math.cos(a);
            dust.glowing(f.x + s * r, f.y + any(0, 1.6), f.z + c * r, s * 0.12 + f.vx * 0.9, any(0.8, 2.6), c * 0.12 + f.vz * 0.9, any(0.004, 0.010) * (own ? 0.6 : 1), 0.0015, 0.9, of, any(10, 26), any(0.5, 1.2));
        }
        flashes.light(f.x + 0.7 * Math.sin(f.yaw), f.y + 1.25, f.z + 0.7 * Math.cos(f.yaw), of, own ? 34 : 60, 0.50, false);
        cast.hear(item == Item.HEALTH ? "heals" : item == Item.SHIELD ? "shields" : "powers", f.x, f.y + 1.2, f.z, 1);
    }

    /** What came from (x, z) has struck this player: if there was an overshield round them, they see it there. */
    void hurt(double x, double z) {
        One o = ones[play.number];
        if (o.before <= 0) return;
        double dx = x - cast.me.x, dz = z - cast.me.z, l = Math.max(0.05, Math.hypot(dx, dz));
        strikes(o, dx / l, dz / l, cast.me);
    }

    /** It is struck from the way (dx, dz). */
    private void strikes(One o, double dx, double dz, Fighter f) {
        double[] h = o.shield.hits;
        System.arraycopy(h, 0, h, 4, 4);
        double y = any(0.05, 0.35), k = Math.sqrt(1 - y * y);
        h[0] = dx * k;
        h[1] = y;
        h[2] = dz * k;
        h[3] = 0;
        cast.hear("shield_hit", f.x + dx * 0.7, f.y + 1.2, f.z + dz * 0.7, 1);
    }

    /** A shot has left the gun of {@code f}, the player in place {@code who}, at {@code at}. */
    void fires(int who, Fighter f, double[] at, Ammo loads) {
        Pack.Stat s = play.stat(who);
        double near = who == play.number && cast.within() ? 0.55 : 1;
        if (s.has(Item.DAMAGE)) {
            double[] of = light(Item.DAMAGE);
            dust.burst(at[0], at[1], at[2], 0.05, 0.28 * near, of, 3.6 * near, 0.06);
            for (int i = 0; i < 4; i++) dust.spark(at[0], at[1], at[2], 5 * Math.sin(f.yaw) + any(-2, 2), any(-0.6, 2.2), 5 * Math.cos(f.yaw) + any(-2, 2), any(0.0015, 0.0028), of, any(14, 30), f.y, any(0.15, 0.4));
        }
        if (s.has(Item.ELEMENT)) for (int i = 0; i < 3; i++) {
            double a = any(0, 6.283), r = 0.16 * near;
            dust.arc(at[0], at[1], at[2], at[0] + r * Math.sin(a), at[1] + r * Math.cos(a), at[2] + any(-r, r), 0.05, ShooterShots.light(loads), 4 * near, any(0.05, 0.10));
        }
    }

    /** {@code dt} seconds on. (Before {@link ShooterElements#update}, which draws the overshields.) */
    void update(double dt) {
        time += dt;
        flashes.update(dt);
        for (int i = 0; i < ones.length; i++) {
            Fighter f = cast.fighter(i);
            One o = ones[i];
            Pack.Stat s = play.stat(i);
            if (f == null || !s.there || f.figure.worn.isEmpty()) {
                o.before = o.lit = 0;
                o.shield.anew(o.shield.own);
                continue;
            }
            boolean own = i == play.number && cast.within();
            shield(o, f, s.shield / (double) Item.SHIELDS, own, s.state == Arena.DOWN, dt);
            boosts(i, o, f, s, own, dt);
        }
    }

    private void shield(One o, Fighter f, double left, boolean own, boolean down, double dt) {
        if (left <= 0 && !o.shield.shows()) {
            o.before = 0;
            return;
        }
        // (of the others nobody says what struck them: whoever is nearest)
        if (left < o.before - 0.01 && f != cast.me) {
            double[] from = cast.threat(f.x, f.y, f.z);
            double dx = from == null ? any(-1, 1) : from[0] - f.x, dz = from == null ? any(-1, 1) : from[2] - f.z, l = Math.max(1e-3, Math.hypot(dx, dz));
            strikes(o, dx / l, dz / l, f);
        }
        o.before = left;
        double[] at = down ? LIES : STANDS;
        double low = down ? 1 : f.crouching ? 0.74 : 1;
        o.shield.within = own;
        elements.on(o.shield, false, 0, left, dt, NOWHERE, 0, f.vx, f.vz, f.x, f.y + at[0] * low, f.z, at[1], at[2] * low, 1, o.shows);
    }

    private void boosts(int who, One o, Fighter f, Pack.Stat s, boolean own, double dt) {
        int n = 0;
        if (s.state == Arena.UP) for (int b = 0; b < Item.BOOSTS; b++) if (s.has(Item.of(b))) works[n++] = Item.of(b);
        o.lit = Math.clamp(o.lit + (n > 0 ? dt / 0.25 : -dt / 0.5), 0, 1);
        if (n > 0) {
            // (each in its turn, one colour going over into the next)
            double u = time / CHANGES + who * 0.3, k = smooth((u - Math.floor(u) - 0.6) / 0.4);
            double[] a = light(works[(int) ((long) Math.floor(u) % n)]), b = light(works[(int) (((long) Math.floor(u) + 1) % n)]);
            for (int i = 0; i < 3; i++) o.of[i] = a[i] + (b[i] - a[i]) * k;
        }
        float[] aura = f.figure.aura;
        for (int i = 0; i < 3; i++) aura[i] = (float) o.of[i];
        aura[3] = (float) (o.lit * (own ? OWN : SHINES) * (0.82 + 0.18 * Math.sin(time * 5 + who)));
        boolean left = o.ground && !f.ground && f.vy > 1.5;
        o.ground = f.ground;
        if (n == 0 || cast.far(f.x, f.y, f.z) > 45) return;
        if (!own) dust.motes(f.x, f.y + 0.3, f.z, o.of, 5, dt);
        double v = Math.hypot(f.vx, f.vz);
        if (s.has(Item.SPEED) && v > 4) {
            double[] of = light(Item.SPEED);
            if (!own) for (double c = 46 * dt; c > random.nextDouble(); c--) {
                double back = any(0.02, 0.09);
                dust.spark(f.x - f.vx * back + any(-0.20, 0.20), f.y + any(0.08, 1.55), f.z - f.vz * back + any(-0.20, 0.20), f.vx * 0.55, 0.9, f.vz * 0.55, any(0.0022, 0.0050), of, any(7, 16), f.y, any(0.14, 0.32));
            } else for (double c = 16 * dt; c > random.nextDouble(); c--) {
                // (one's own: motes that hang in the air, and that one runs past)
                double ahead = any(2.2, 4.5), side = any(0.7, 1.7) * (random.nextBoolean() ? 1 : -1), dx = f.vx / v, dz = f.vz / v;
                dust.glowing(f.x + dx * ahead + dz * side, f.y + any(0.5, 2.3), f.z + dz * ahead - dx * side, 0, any(0, 0.2), 0, any(0.004, 0.008), 0.002, 0.9, of, any(8, 18), any(0.4, 0.8));
            }
        }
        if (s.has(Item.JUMP) && left) {
            double[] of = light(Item.JUMP);
            dust.ring(f.x, f.y + 0.05, f.z, 0, 1, 0, 0.10, 1.05, 0.30, of, 1.1, 0.42);
            for (int i = 0; i < 16; i++) {
                double a = any(0, 6.283), k = any(0.6, 2.2);
                dust.glowing(f.x + 0.2 * Math.sin(a), f.y + 0.06, f.z + 0.2 * Math.cos(a), Math.sin(a) * k, any(0.2, 1.2), Math.cos(a) * k, any(0.004, 0.009), 0.002, 0.9, of, any(12, 26), any(0.3, 0.8));
            }
        }
    }

    private static double smooth(double t) {
        double k = Math.clamp(t, 0.0, 1.0);
        return k * k * (3 - 2 * k);
    }
}
