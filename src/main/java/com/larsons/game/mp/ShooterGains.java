package com.larsons.game.mp;

import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Ammo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * What a player of the looter-shooter gets as a monster falls, or out of a box: drops of light in the colour of the ammo, and coins. They
 * burst out of it, and fly to whoever they are for. They have it already by then ({@link com.larsons.game.shooter.Play.Gained}): this
 * is only to be seen, and only by them.
 */
final class ShooterGains {

    /** So many in the air at most, and so many of one kind at once; how many rounds one drop is; how long to wait for the monster it is from. */
    private static final int MOST = 72, AT_ONCE = 9;
    private static final double ROUNDS = 3.2, WAITS = 0.6;
    private static final double[] GOLD = {1.0, 0.58, 0.14};
    /** How large a coin is of what it was made as: so that one sees it. */
    private static final double LARGE = 1.5;

    private static final class Drop {
        double x, y, z, vx, vy, vz, age, flies, turned, spins, floor;
        double[] of;
        Thing coin;
    }

    /** Where one of them has fallen, and when; and what somebody is to get of that. */
    private record Fell(double x, double y, double z, double floor, double at) {}
    private record Owed(Ammo kind, int ammo, int coins, double at) {}

    private final Scene scene;
    private final ShooterProps props;
    private final ShooterCast cast;
    private final List<Drop> all = new ArrayList<>();
    private final Deque<Fell> places = new ArrayDeque<>();
    private final List<Owed> owed = new ArrayList<>();
    private final Random random = new Random();
    private double time;

    ShooterGains(Scene scene, ShooterProps props, ShooterCast cast) {
        this.scene = scene;
        this.props = props;
        this.cast = cast;
    }

    private double any(double from, double to) {
        return from + (to - from) * random.nextDouble();
    }

    /** A monster is struck down at (x, y, z). */
    void falls(double x, double y, double z, double floor) {
        places.add(new Fell(x, y, z, floor, time));
    }

    /** This player's share of what one of them had. (What is told of it comes a little before one sees it fall.) */
    void gained(Ammo kind, int ammo, int coins) {
        owed.add(new Owed(kind, ammo, coins, time));
    }

    /** So much flies out of (x, y, z). */
    void bursts(double x, double y, double z, double floor, Ammo kind, int ammo, int coins) {
        double[] of = ShooterFinds.own(kind.rgb);
        int n = ammo <= 0 ? 0 : (int) Math.clamp(Math.round(ammo / ROUNDS), 2, AT_ONCE), m = Math.clamp(coins, 0, AT_ONCE);
        for (int i = 0; i < n + m && all.size() < MOST; i++) {
            Drop d = new Drop();
            double a = any(0, 6.283), v = any(0.5, 1.9);
            d.x = x + any(-0.12, 0.12);
            d.y = y + any(-0.15, 0.15);
            d.z = z + any(-0.12, 0.12);
            d.vx = v * Math.sin(a);
            d.vy = any(2.0, 4.0);
            d.vz = v * Math.cos(a);
            d.floor = floor;
            d.flies = any(0.30, 0.62);
            d.of = i < n ? of : GOLD;
            d.turned = any(0, 6.283);
            d.spins = any(9, 17) * (random.nextBoolean() ? 1 : -1);
            if (i >= n) scene.things.add(d.coin = new Thing(props.coin));
            all.add(d);
        }
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        time += dt;
        places.removeIf(p -> time - p.at > 2 * WAITS);
        for (Iterator<Owed> i = owed.iterator(); i.hasNext(); ) {
            Owed o = i.next();
            Fell p = places.poll();
            if (p != null) bursts(p.x, p.y, p.z, p.floor, o.kind, o.ammo, o.coins);
            if (p != null || time - o.at > WAITS) i.remove();
        }
        Fighter me = cast.me;
        double tx = me.x, ty = me.y + (me.down ? 0.30 : me.crouching ? 0.75 : 1.15), tz = me.z;
        for (int i = all.size() - 1; i >= 0; i--) {
            Drop d = all.get(i);
            d.age += dt;
            double dx = tx - d.x, dy = ty - d.y, dz = tz - d.z, l = Math.max(1e-3, Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (d.age < d.flies) {
                double slows = Math.exp(-1.1 * dt);
                d.vx *= slows;
                d.vz *= slows;
                d.vy -= 8.5 * dt;
                if (d.y < d.floor + 0.04 && d.vy < 0) {
                    d.vy *= -0.45;
                    d.vx *= 0.6;
                    d.vz *= 0.6;
                }
            } else {
                // (faster and faster, so that it gets there whatever they do)
                double v = 3 + 34 * (d.age - d.flies), k = 1 - Math.exp(-10 * dt);
                if (l < Math.max(0.30, v * dt * 1.2) || d.age > d.flies + 1.5) {
                    if (d.coin != null) scene.things.remove(d.coin);
                    all.remove(i);
                    continue;
                }
                d.vx += (dx / l * v - d.vx) * k;
                d.vy += (dy / l * v - d.vy) * k;
                d.vz += (dz / l * v - d.vz) * k;
            }
            d.x += d.vx * dt;
            d.y += d.vy * dt;
            d.z += d.vz * dt;
            shows(d, dt);
        }
    }

    private void shows(Drop d, double dt) {
        double strong = Math.min(1, d.age * 12) * ShooterCast.faint(1.4 * cast.far(d.x, d.y, d.z)), long_ = 0.040;
        boolean coin = d.coin != null;
        if (coin) {
            d.turned += d.spins * dt;
            ShooterCast.place(d.coin, d.x, d.y, d.z, d.turned * 0.31, d.turned, 0.4);
            for (int m = 0; m < 12; m++) if (m % 4 != 3) d.coin.matrix[m] *= (float) LARGE;
            // it flashes each time a face of it comes round
            strong *= 0.25 + 1.1 * Math.pow(Math.abs(Math.sin(d.turned)), 10);
        }
        double k = strong * (coin ? 1.1 : 2.4), r = coin ? 0.045 : 0.027;
        scene.streaks.ball(d.x, d.y, d.z, 0.12, 0.09 * k * d.of[0], 0.09 * k * d.of[1], 0.09 * k * d.of[2]);
        scene.streaks.ball(d.x, d.y, d.z, r, k * d.of[0], k * d.of[1], k * d.of[2]);
        if (!coin) scene.streaks.line(d.x - d.vx * long_, d.y - d.vy * long_, d.z - d.vz * long_, d.x, d.y, d.z, 0.010, k * d.of[0], k * d.of[1], k * d.of[2]);
    }
}
