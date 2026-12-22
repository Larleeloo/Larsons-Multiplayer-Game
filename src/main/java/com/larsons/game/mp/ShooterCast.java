package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Bolt;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Trail;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Everybody and everything in the looter-shooter's room but its walls, as {@link Play} has them at this moment: the player's
 * own body, the other players, the monsters, what is in the air and what a shot strikes. Once a frame ({@link #update}) it
 * puts them into the {@link Scene} that {@link WorldRenderer} then draws.
 */
final class ShooterCast {

    /** The colour of each gun's shots, of the bolts, and of what flies off a monster. */
    private static final double[] LIGHT = {1.0, 0.62, 0.26}, HEAVY = {0.72, 0.86, 1.0}, BOLT = {0.36, 0.60, 1.0}, CHIPS = {0.80, 0.86, 1.0};
    /** Farther off than this no mark is left on a wall, and no lamp is lit for a shot, metres. */
    private static final double MARKS = 80, LIT = 45;
    /** So many lamps at most for the shots of a moment, and for bolts. */
    private static final int FLASHES = 4, GLOWS = 6;

    private final Arcade arcade;
    private final Play play;
    private final ShooterLook look;
    private final Scene scene;

    /** The player's own body, and the others' by their places (null: nobody there). */
    final Fighter me;
    /** Whether the player's eye is at the scope: the flash of their own gun is out of sight then. */
    boolean scoped;
    private final Fighter[] others = new Fighter[Arena.SEATS];
    private final String[] dressed = new String[Arena.SEATS];
    private String mine = "";
    private boolean outside, climbed;

    /** A monster as it is shown, and since when it has been doing what it does (ticks of the host's), how far it has gone. */
    private static final class Shown {
        Thing thing;
        Monster.Kind kind;
        int is;
        double since, gone, x, z, speed;
    }

    private final Shown[] monsters = new Shown[Arena.MONSTERS];

    /** A shot on its way: from the gun's mouth, along, how far, and for how long it has been. */
    private record Flight(double x, double y, double z, double dx, double dy, double dz, double far, boolean heavy, double[] age) {}

    /** Light that is there for a moment and dies away. */
    private record Spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {}

    /** The fire at the mouth of somebody's gun, for a moment, and going where the gun goes: along which way, and which of the many shapes it can have. */
    private record Flame(Fighter by, double dx, double dy, double dz, boolean heavy, boolean own, long shape, double[] age) {
        double lasts() {
            return heavy ? 0.075 : 0.042;
        }
    }

    private final List<Flight> flights = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final List<Flame> flames = new ArrayList<>();

    private static final class Flash {
        final Lamp lamp = new Lamp();
        double left;
    }

    private final Flash[] flashes = new Flash[FLASHES];
    private final Lamp[] glows = new Lamp[GLOWS];

    private final Trail.Spot spot = new Trail.Spot();
    private final Bvh.Hit hit = new Bvh.Hit();
    private double time;
    /** Where one looks from, and which way: what is heard is heard from there. */
    private double earX, earY, earZ, earYaw;

    ShooterCast(Arcade arcade, Play play, ShooterLook look) {
        this.arcade = arcade;
        this.play = play;
        this.look = look;
        scene = look.scene;
        me = new Fighter(arcade.assets().body(arcade.lobby().look.body()), look, play.room.ground);
        in(me);
        for (int i = 0; i < flashes.length; i++) flashes[i] = new Flash();
        for (int i = 0; i < glows.length; i++) glows[i] = new Lamp();
        for (int i = 0; i < monsters.length; i++) monsters[i] = new Shown();
    }

    private void in(Fighter f) {
        scene.figures.add(f.figure);
        scene.things.addAll(f.guns.values());
    }

    private void out(int i) {
        Fighter f = others[i];
        if (f == null) return;
        scene.figures.remove(f.figure);
        scene.things.removeAll(f.guns.values());
        others[i] = null;
        dressed[i] = null;
    }

    /** How the player in place {@code i} is dressed. */
    private Appearance wears(int i) {
        Session s = arcade.session();
        Session.Person p = s == null ? null : s.inPlace(i);
        return p == null ? Cosmetics.defaults(Appearance.MASCULINE) : p.look;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /**
     * {@code dt} seconds on. {@code eye}: where the player looks from, as {@link Fighter#update} takes it, or null: they see
     * themselves from outside. {@code away}: the camera's place and yaw.
     */
    void update(double dt, double[] eye, double[] away) {
        time += dt;
        earX = away[0];
        earY = away[1];
        earZ = away[2];
        earYaw = away[3];
        own(dt, eye);
        for (int i = 0; i < others.length; i++) other(i, dt);
        double now = play.moment() / Trail.TICK;
        for (int i = 0; i < monsters.length; i++) monster(i, now, dt);
        scene.streaks.clear();
        bolts(now);
        air(dt);
    }

    private void own(double dt, double[] eye) {
        Body b = play.drawn();
        String line = arcade.lobby().look.toLine();
        if (!line.equals(mine) || outside != (eye == null)) {
            mine = line;
            outside = eye == null;
            me.wear(arcade.lobby().look, !outside);
        }
        me.x = b.x;
        me.y = b.y + b.lift;
        me.z = b.z;
        me.vx = b.vx;
        me.vy = b.vy;
        me.vz = b.vz;
        me.yaw = b.yaw;
        me.pitch = b.pitch;
        me.ground = b.ground;
        me.crouching = b.crouching;
        me.sprinting = b.sprinting;
        me.sliding = b.slide > 0;
        me.dashing = b.dash > 0;
        me.climbing = b.climb > 0;
        me.shoving = Hands.shoving(b);
        me.aim = b.aim();
        me.gun = b.gun;
        if (me.climbing && !climbed) me.ledge = edge(b);
        climbed = me.climbing;
        me.update(dt, eye);
        if (me.stepped) step(me, b.crouching ? 0.12 : 0.28, arcade.lobby().look);
    }

    /** The edge they climb over: under where they come to stand, met on the way there. */
    private double[] edge(Body b) {
        double dx = b.toX - b.fromX, dz = b.toZ - b.fromZ, l = Math.hypot(dx, dz);
        if (l < 1e-3) {
            dx = Math.sin(b.yaw);
            dz = Math.cos(b.yaw);
        } else {
            dx /= l;
            dz /= l;
        }
        double off = 0.35;
        if (play.room.ground.rays.hit((float) b.fromX, (float) (b.toY - 0.06), (float) b.fromZ, (float) dx, 0, (float) dz, 1.6f, hit)) off = hit.t;
        return new double[]{b.fromX + dx * off, b.toY, b.fromZ + dz * off, dx, dz};
    }

    private void other(int i, double dt) {
        if (!play.player(i, spot)) {
            out(i);
            return;
        }
        Appearance dress = wears(i);
        String line = dress.toLine();
        Fighter f = others[i];
        if (f == null || !line.equals(dressed[i])) {
            out(i);
            f = others[i] = new Fighter(arcade.assets().body(dress.body()), look, play.room.ground);
            f.wear(dress, false);
            dressed[i] = line;
            in(f);
        }
        int doing = Pack.doing(spot.is);
        boolean was = f.climbing;
        f.x = spot.x;
        f.y = spot.y;
        f.z = spot.z;
        f.vx = spot.vx;
        f.vy = spot.vy;
        f.vz = spot.vz;
        f.yaw = spot.yaw;
        f.pitch = spot.pitch;
        f.ground = (doing & Pack.GROUND) != 0;
        f.crouching = (doing & Pack.CROUCHING) != 0;
        f.sprinting = (doing & Pack.SPRINTING) != 0;
        f.sliding = (doing & Pack.SLIDING) != 0;
        f.dashing = (doing & Pack.DASHING) != 0;
        f.climbing = (doing & Pack.CLIMBING) != 0;
        f.shoving = (doing & Pack.SHOVING) != 0;
        f.aim = (doing & Pack.AIMING) != 0 ? 1 : 0;
        f.gun = Pack.gun(spot.is);
        if (f.climbing && !was) f.ledge = edge(f);
        f.update(dt, null);
        if (f.stepped) step(f, f.crouching ? 0.1 : 0.24, dress);
    }

    /** The edge somebody else climbs over: looked for ahead of them. */
    private double[] edge(Fighter f) {
        double way = Math.hypot(f.vx, f.vz) > 0.5 ? Math.atan2(f.vx, f.vz) : f.yaw, dx = Math.sin(way), dz = Math.cos(way);
        Bvh rays = play.room.ground.rays;
        for (double off = 0.35; off < 0.8; off += 0.12) {
            double from = f.y + Motion.TALL + 0.8;
            if (!rays.hit((float) (f.x + dx * off), (float) from, (float) (f.z + dz * off), 0, -1, 0, (float) (from - f.y - 0.3), hit)) continue;
            double top = from - hit.t, in = off;
            if (rays.hit((float) f.x, (float) (top - 0.06), (float) f.z, (float) dx, 0, (float) dz, (float) off, hit)) in = hit.t;
            return new double[]{f.x + dx * in, top, f.z + dz * in, dx, dz};
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the monsters

    private static double smooth(double t) {
        double k = Math.max(0, Math.min(1, t));
        return k * k * (3 - 2 * k);
    }

    /** A monster in place {@code i}: it has no bones, so it leans, rocks, topples and rises as a whole. */
    private void monster(int i, double now, double dt) {
        Shown m = monsters[i];
        if (!play.monster(i, spot)) {
            if (m.thing != null) m.thing.shown = false;
            m.is = 0;
            return;
        }
        Monster.Kind k = Monster.kind(spot.is);
        if (m.thing == null || m.kind != k) {
            if (m.thing != null) scene.things.remove(m.thing);
            m.thing = new Thing(look.monsters.get(k));
            m.kind = k;
            scene.things.add(m.thing);
        }
        boolean anew = m.is == 0 || Monster.other(spot.is, m.is);
        if (anew || Monster.state(spot.is) != Monster.state(m.is)) m.since = now;
        if (anew) {
            m.x = spot.x;
            m.z = spot.z;
            m.speed = 0;
        }
        m.is = spot.is;
        double gone = Math.hypot(spot.x - m.x, spot.z - m.z);
        m.x = spot.x;
        m.z = spot.z;
        m.gone += gone;
        m.speed += (Math.min(8, gone / Math.max(1e-3, dt)) - m.speed) * Math.min(1, dt * 8);
        double t = now - m.since, up = 0, lean = 0, rock = 0, turn = 0, own = i * 2.4;
        switch (k) {
            case WALKER -> {
                double step = m.gone / 0.72 * Math.PI, w = Math.min(1, m.speed);
                rock = 0.075 * Math.sin(step) * w;
                up = 0.03 * Math.abs(Math.cos(step)) * w;
                turn = 0.10 * Math.sin(step) * w;
                lean = 0.05 * w;
            }
            case FLOATER -> {
                up = 0.07 * Math.sin(time * 1.9 + own);
                rock = 0.05 * Math.sin(time * 1.3 + own * 2);
                lean = Math.min(0.24, m.speed * 0.07);
            }
            case RUNNER -> {
                double step = m.gone / 1.5 * 2 * Math.PI, w = Math.min(1, m.speed / 3);
                lean = 0.15 * Math.sin(step) * w;
                up = 0.09 * Math.max(0, Math.cos(step)) * w;
                rock = 0.02 * Math.sin(time * 2.2 + own);
            }
        }
        switch (Monster.state(spot.is)) {
            case Monster.THROW -> {
                double u = Math.min(1, t / Monster.THROWS);
                lean += u < 0.75 ? -0.28 * smooth(u / 0.75) : -0.28 + 0.60 * smooth((u - 0.75) / 0.25);
                // what it is about to throw, growing in front of it
                double y = spot.y + k.tall * 0.8, ahead = k.wide + 0.1, x = spot.x + Math.sin(spot.yaw) * ahead, z = spot.z + Math.cos(spot.yaw) * ahead;
                spark(x, y, z, 0.05 + 0.20 * u, BOLT, 5 * u, 0, new double[1]);
            }
            case Monster.STRIKE -> {
                double u = Math.min(1, t / Monster.STRIKES);
                lean += u < 0.6 ? -0.34 * smooth(u / 0.6) : u < 0.86 ? -0.34 + 0.95 * smooth((u - 0.6) / 0.26) : 0.61 * (1 - smooth((u - 0.86) / 0.14));
            }
            case Monster.FLOWN -> lean -= 0.62 * (1 - smooth(t / Monster.FLIES));
            case Monster.HURT -> lean -= 0.20 * Math.sin(Math.PI * Math.min(1, t / Monster.HURTS));
            case Monster.DOWN -> {
                double u = Math.min(1, t / Monster.FALLS), fall = Math.min(1, u / 0.42);
                lean = lean * (1 - fall) - 1.5 * fall * fall;
                rock *= 1 - fall;
                up += k.floats > 0 ? -k.floats * fall * fall : 0;
                up += 0.16 * fall - 0.7 * smooth((u - 0.62) / 0.38);
            }
            case Monster.RISE -> {
                double u = Math.min(1, t / Monster.RISES);
                up -= (k.tall + k.floats) * (1 - smooth(u));
                rock += 0.08 * Math.sin(t * 0.9) * (1 - u);
            }
            default -> {}
        }
        place(m.thing, spot.x, spot.y + up, spot.z, spot.yaw + turn, lean, rock);
        m.thing.shown = true;
    }

    /** Stand {@code t} at (x, y, z), turned {@code yaw}, leaning ahead by {@code lean} and over to its left by {@code rock}, both about its feet. */
    private static void place(Thing t, double x, double y, double z, double yaw, double lean, double rock) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cl = Math.cos(lean), sl = Math.sin(lean), cr = Math.cos(rock), sr = Math.sin(rock);
        // its axes: first over to the side, then ahead, then round
        double[][] a = {{cr, sr, 0}, {-sr, cr, 0}, {0, 0, 1}};
        for (int i = 0; i < 3; i++) {
            double ax = a[i][0], ay = a[i][1] * cl - a[i][2] * sl, az = a[i][1] * sl + a[i][2] * cl;
            t.matrix[i * 4] = (float) (ax * cy + az * sy);
            t.matrix[i * 4 + 1] = (float) ay;
            t.matrix[i * 4 + 2] = (float) (az * cy - ax * sy);
        }
        t.matrix[12] = (float) x;
        t.matrix[13] = (float) y;
        t.matrix[14] = (float) z;
    }

    // ------------------------------------------------------------------------------------------------ what is in the air

    private void bolts(double now) {
        int lit = 0;
        for (Bolt b : play.bolts()) {
            if (!b.flies(now)) continue;
            double x = b.x(now), y = b.y(now), z = b.z(now), beat = 0.85 + 0.15 * Math.sin(time * 23 + b.number);
            double back = Math.min(1.1, (now - b.start) * Motion.TICK * Bolt.SPEED) / Bolt.SPEED, bx = x - b.vx * back, by = y - b.vy * back, bz = z - b.vz * back;
            // (the nearer it comes to the eye the fainter: one that strikes home must not fill the picture with light)
            double k = beat * faint(far(x, y, z)), l = 1.6 * faint(Math.min(far(x, y, z), Math.min(far(bx, by, bz), far((x + bx) / 2, (y + by) / 2, (z + bz) / 2))));
            scene.streaks.ball(x, y, z, 0.30, BOLT[0] * 2.2 * k, BOLT[1] * 2.2 * k, BOLT[2] * 2.2 * k);
            scene.streaks.ball(x, y, z, 0.13, 5 * k, 7 * k, 9 * k);
            scene.streaks.line(bx, by, bz, x, y, z, 0.07, BOLT[0] * l, BOLT[1] * l, BOLT[2] * l);
            if (lit < GLOWS && far(x, y, z) < LIT) {
                Lamp lamp = glows[lit++].set(x, y, z, new float[]{(float) BOLT[0], (float) BOLT[1], (float) BOLT[2]}, 26 * beat);
                lamp.shadow = false;
                if (!scene.lamps.contains(lamp)) scene.lamps.add(lamp);
            }
        }
        for (int i = lit; i < GLOWS; i++) scene.lamps.remove(glows[i]);
    }

    /** How much is left of a bolt's light so many metres from the eye. */
    private static double faint(double metres) {
        return Math.clamp((metres - 0.5) / 2.5, 0.0, 1.0);
    }

    private void spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {
        if (sparks.size() < 160) sparks.add(new Spark(x, y, z, wide, colour, strong, lasts, age));
    }

    private void air(double dt) {
        // a shot is too fast to follow: a line that is gone at once, and behind a heavy one what it leaves in the air
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            double t = f.age[0], flown = 4 + t * 520, head = Math.min(f.far, flown), tail = Math.max(0, flown - (f.heavy ? 26 : 15));
            double[] c = f.heavy ? HEAVY : LIGHT;
            if (tail < f.far - 0.01) {
                double k = f.heavy ? 9 : 6;
                scene.streaks.line(f.x + f.dx * tail, f.y + f.dy * tail, f.z + f.dz * tail, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head,
                        f.heavy ? 0.020 : 0.012, c[0] * k, c[1] * k, c[2] * k);
            }
            if (f.heavy && t < 0.5) {
                double k = 0.55 * (1 - t / 0.5);
                scene.streaks.line(f.x, f.y, f.z, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head, 0.012 + 0.05 * t, c[0] * k, c[1] * k, c[2] * k);
            }
            f.age[0] += dt;
            if (tail >= f.far - 0.01 && (!f.heavy || t >= 0.5)) flights.remove(i);
        }
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            double k = s.lasts <= 0 ? 1 : Math.max(0, 1 - s.age[0] / s.lasts), v = s.strong * k * k;
            scene.streaks.ball(s.x, s.y, s.z, s.wide * (1.4 - 0.4 * k), s.colour[0] * v, s.colour[1] * v, s.colour[2] * v);
            s.age[0] += dt;
            if (s.age[0] >= s.lasts) sparks.remove(i);
        }
        for (int i = flames.size() - 1; i >= 0; i--) {
            Flame f = flames.get(i);
            if (f.age[0] < f.lasts()) flame(f);
            f.age[0] += dt;
            if (f.age[0] >= f.lasts()) flames.remove(i);
        }
        for (Flash f : flashes) {
            if (f.left <= 0) continue;
            f.left -= dt;
            if (f.left <= 0) scene.lamps.remove(f.lamp);
        }
    }

    /** A small bright heart, a glow round it and a few tongues of fire ahead, no two alike. */
    private void flame(Flame f) {
        double[] m = f.by.muzzle(), c = f.heavy ? HEAVY : LIGHT;
        // (one's own is at the end of one's arm: smaller, so as not to hide what one shoots at)
        double k = 1 - 0.6 * f.age[0] / f.lasts(), size = (f.heavy ? 1.6 : 1) * (f.own ? 0.62 : 1);
        scene.streaks.ball(m[0], m[1], m[2], 0.060 * size, c[0] * 5 * k, c[1] * 5 * k, c[2] * 5 * k);
        scene.streaks.ball(m[0], m[1], m[2], 0.17 * size, c[0] * 0.40 * k, c[1] * 0.40 * k, c[2] * 0.40 * k);
        // two ways square to the barrel
        double l = Math.hypot(f.dx, f.dz), ux = l < 1e-6 ? 1 : f.dz / l, uz = l < 1e-6 ? 0 : -f.dx / l;
        double vx = -uz * f.dy, vy = uz * f.dx - ux * f.dz, vz = ux * f.dy;
        Random r = new Random(f.shape);
        int n = f.heavy ? 7 : 5;
        double first = r.nextDouble();
        for (int i = 0; i < n; i++) {
            double a = (first + (i + 0.5 * r.nextDouble()) / n) * 2 * Math.PI, out = 0.25 + 0.65 * r.nextDouble(), far = (0.12 + 0.15 * r.nextDouble()) * size;
            double x = f.dx + (ux * Math.cos(a) + vx * Math.sin(a)) * out, y = f.dy + vy * Math.sin(a) * out, z = f.dz + (uz * Math.cos(a) + vz * Math.sin(a)) * out;
            // (thick at the barrel and thin at the end)
            for (double t = 1; t > 0.3; t -= 0.3) {
                double w = (0.004 + 0.016 * (1 - t)) * size, b = (0.9 + 0.8 * (1 - t)) * k;
                scene.streaks.line(m[0], m[1], m[2], m[0] + x * far * t, m[1] + y * far * t, m[2] + z * far * t, w, c[0] * b, c[1] * b, c[2] * b);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ what has happened

    /** Show and sound {@code e}. */
    void happened(Play.Event e, WorldRenderer world, double now) {
        switch (e) {
            case Play.Fired f -> fired(f, world, now);
            case Play.Shoved s -> {
                Fighter f = s.who() == play.number ? me : others[s.who()];
                if (f == null) return;
                // the air it pushes ahead of itself
                double y = f.y + 1.15, cy = Math.cos(f.yaw), sy = Math.sin(f.yaw);
                for (int i = 0; i < 9; i++) {
                    double a = f.yaw + (i - 4) * 0.17, r = 1.5 + 0.35 * Math.cos((i - 4) * 0.4);
                    spark(f.x + Math.sin(a) * r, y + 0.25 * Math.sin(i * 2.1), f.z + Math.cos(a) * r, 0.28, CHIPS, 0.05, 0.22, new double[1]);
                }
                hear("shove", f.x + sy, y, f.z + cy, 0.8);
            }
            case Play.Hit h -> {}
            case Play.Hurt h -> {}
        }
    }

    private void fired(Play.Fired e, WorldRenderer world, double now) {
        Fighter f = e.who() == play.number ? me : others[e.who()];
        if (f == null) return;
        boolean heavy = Hands.Gun.of(e.gun()) == Hands.Gun.SCOPED;
        f.fired();
        double[] from = f.muzzle();
        double tx = e.x() + e.dx() * e.went(), ty = e.y() + e.dy() * e.went(), tz = e.z() + e.dz() * e.went();
        double dx = tx - from[0], dy = ty - from[1], dz = tz - from[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l > 1.2) {
            // (it leaves the gun and ends where the eye saw it end)
            if (flights.size() < 120) flights.add(new Flight(from[0], from[1], from[2], dx / l, dy / l, dz / l, Math.min(l, 260), heavy, new double[1]));
        }
        double[] c = heavy ? HEAVY : LIGHT;
        boolean own = f == me;
        if ((!own || !scoped) && flames.size() < 40) flames.add(new Flame(f, e.dx(), e.dy(), e.dz(), heavy, own, (long) (Math.random() * 1e9), new double[1]));
        if (far(from[0], from[1], from[2]) < LIT) light(from[0] + e.dx() * 0.25, from[1] + 0.06, from[2] + e.dz() * 0.25, c, (heavy ? 110 : 60) * (own ? scoped ? 0.1 : 0.45 : 1));
        if (e.monster() >= 0) {
            for (int i = 0; i < 4; i++) spark(tx + (Math.random() - 0.5) * 0.18, ty + (Math.random() - 0.5) * 0.18, tz + (Math.random() - 0.5) * 0.18, 0.05 + 0.05 * Math.random(), CHIPS, 3, 0.12, new double[1]);
            spark(tx, ty, tz, 0.20, CHIPS, 1.2, 0.09, new double[1]);
        } else if (e.triangle() >= 0 && far(tx, ty, tz) < MARKS) {
            double side = e.nx() * e.dx() + e.ny() * e.dy() + e.nz() * e.dz() > 0 ? -1 : 1;
            world.mark(new float[]{(float) tx, (float) ty, (float) tz}, new float[]{(float) (e.nx() * side), (float) (e.ny() * side), (float) (e.nz() * side)}, e.triangle(), now);
        }
        hear(heavy ? "shot_heavy" : "shot_light", from[0], from[1], from[2], e.who() == play.number ? 0.55 : 0.75);
    }

    /** A lamp for the moment of a shot: one that is out, else the one that is so soonest. */
    private void light(double x, double y, double z, double[] c, double watts) {
        Flash f = flashes[0];
        for (Flash o : flashes) if (o.left < f.left) f = o;
        f.lamp.set(x, y, z, new float[]{(float) c[0], (float) c[1], (float) c[2]}, watts);
        f.lamp.shadow = false;
        if (f.left <= 0) scene.lamps.add(f.lamp);
        f.left = 0.045;
    }

    // ------------------------------------------------------------------------------------------------ what is heard

    private double far(double x, double y, double z) {
        return Math.sqrt((x - earX) * (x - earX) + (y - earY) * (y - earY) + (z - earZ) * (z - earZ));
    }

    /** One of the shooter's sounds, from (x, y, z). */
    void hear(String sound, double x, double y, double z, double loud) {
        hearKey(SoundKeys.shooter(sound), x, y, z, loud, 70);
    }

    private void hearKey(String key, double x, double y, double z, double loud, double reach) {
        double d = far(x, y, z), k = Math.max(0, 1 - d / reach);
        double v = loud * k * k / (1 + d * 0.05);
        if (v < 0.01) return;
        double dx = x - earX, dz = z - earZ, side = d < 0.8 ? 0 : (-dx * Math.cos(earYaw) + dz * Math.sin(earYaw)) / Math.max(1, d);
        Sounds.play(key, v, side * 0.75);
    }

    private void step(Fighter f, double loud, Appearance wears) {
        hearKey(SoundKeys.player(wears.body(), "footstep_stone"), f.x, f.y, f.z, f.sprinting ? loud * 1.35 : loud, 26);
    }

    // ------------------------------------------------------------------------------------------------ for what is written over it

    /** Where the head of the player in place {@code i} is, or null: nobody is there. */
    double[] head(int i) {
        Fighter f = others[i];
        return f == null ? null : new double[]{f.x, f.y + (f.sliding ? 0.95 : f.crouching ? 1.35 : 1.85), f.z};
    }
}
