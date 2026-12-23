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
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Trail;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Everybody and everything in a room of the looter-shooter but its walls, as {@link Play} has them at this moment: the player's
 * own body, the other players, the monsters, what is in the air and what a shot strikes, the guns that lie about, the doors
 * and the shrine that rise once it is won. Once a frame ({@link #update}) it puts them into the {@link Scene} that {@link
 * WorldRenderer} then draws. Each room has one of its own.
 */
final class ShooterCast {

    /** The colour of the guns' shots, of the ghosts' bolts, and of what flies off a monster. */
    private static final double[] SHOT = {1.0, 0.62, 0.26}, BOLT = {0.36, 0.60, 1.0}, CHIPS = {0.80, 0.86, 1.0};
    /** Farther off than this no mark is left on a wall, and no lamp is lit for a shot, metres. */
    private static final double MARKS = 80, LIT = 45;
    /** So many lamps at most for the shots of a moment, for bolts, and for guns that lie about; and so many stones in the air. */
    private static final int FLASHES = 4, GLOWS = 6, SHINES = 5, STONES = 24;
    /** How long a door takes to rise out of the ground, and how long it is before a gun that has just dropped lies still, seconds. */
    private static final double RISES = 1.5, DROPS = 0.45;
    /** How strong the light of a door and of the shrine is. */
    private static final double DOOR_WATTS = 60, SHRINE_WATTS = 70;

    private final Arcade arcade;
    private final Play play;
    private final ShooterProps props;
    private final Scene scene;

    /** The player's own body, and the others' by their places (null: nobody there). */
    final Fighter me;
    private final Fighter[] others = new Fighter[Arena.SEATS];
    private final String[] dressed = new String[Arena.SEATS];
    /** Since when each of them has been reloading ({@link #time}; less than 0: they are not). */
    private final double[] loading = new double[Arena.SEATS];
    private String mine = "";
    private boolean outside, climbed;

    /** A monster as it is shown, and since when it has been doing what it does (ticks of the host's), how far it has gone. */
    private static final class Shown {
        Thing thing;
        Monster.Kind kind;
        int is;
        double since, gone, x, z, speed;
        final double[] at = new double[3];
    }

    private final Shown[] monsters = new Shown[Arena.MONSTERS];

    /** A shot on its way: from the gun's mouth, along, how far, and for how long it has been. */
    private record Flight(double x, double y, double z, double dx, double dy, double dz, double far, boolean pellet, double[] age) {}

    /** Light that is there for a moment and dies away. */
    private record Spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {}

    /** The fire at the mouth of somebody's gun, for a moment, and going where the gun goes: along which way, and which of the many shapes it can have. */
    private record Flame(Fighter by, double dx, double dy, double dz, boolean large, boolean own, long shape, double[] age) {
        double lasts() {
            return large ? 0.065 : 0.042;
        }
    }

    /** A gun that lies about as it is shown, and since when. */
    private static final class Lying {
        Loot loot;
        Thing thing;
        double since;
    }

    private final Lying[] lying = new Lying[Arena.THINGS];
    private final Lamp[] shines = new Lamp[SHINES];
    /** Stones on their way, as many as there are just now. */
    private final Thing[] stones = new Thing[STONES];
    private int flying;
    /** The doors as they stand or rise, and since when; the shrine and what floats over it. */
    private final List<Rising> doors = new ArrayList<>();
    private Rising shrine;
    private Thing crystal;

    /** Something that comes up out of the ground: where its foot will be, how high it is, and how strong its lamp then is. */
    private record Rising(Thing thing, double x, double y, double z, double yaw, double high, double watts, double since) {}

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

    ShooterCast(Arcade arcade, Play play, ShooterLook look, ShooterProps props) {
        this.arcade = arcade;
        this.play = play;
        this.props = props;
        scene = look.scene;
        // (whoever was here before - in the gatehouse one is again and again - took nothing along)
        scene.figures.clear();
        scene.things.clear();
        scene.lamps.clear();
        scene.streaks.clear();
        me = new Fighter(arcade.assets().body(arcade.lobby().look.body()), props, play.room.ground());
        in(me);
        for (int i = 0; i < flashes.length; i++) flashes[i] = new Flash();
        for (int i = 0; i < glows.length; i++) glows[i] = new Lamp();
        for (int i = 0; i < shines.length; i++) shines[i] = new Lamp();
        for (int i = 0; i < monsters.length; i++) monsters[i] = new Shown();
        for (int i = 0; i < lying.length; i++) lying[i] = new Lying();
        for (int i = 0; i < stones.length; i++) {
            scene.things.add(stones[i] = new Thing(props.stone));
            stones[i].shown = false;
        }
        java.util.Arrays.fill(loading, -1);
        double[] c = play.room.chest;
        if (c != null) {
            Thing t = new Thing(props.chest);
            t.lamp = lamp(1.0, 0.62, 0.22, 22);
            t.lampAt[1] = 1.0f;
            scene.things.add(t.stand(c[0], c[1], c[2], null, c[3]));
        }
    }

    private static Lamp lamp(double red, double green, double blue, double watts) {
        Lamp l = new Lamp().set(0, 0, 0, new float[]{(float) red, (float) green, (float) blue}, watts);
        l.shadow = false;
        return l;
    }

    /** Give {@code t} the colour 0xRRGGBB, as light. */
    static void dye(Thing t, int rgb) {
        t.dye(light(rgb >> 16 & 255), light(rgb >> 8 & 255), light(rgb & 255));
    }

    private static double light(int c) {
        return Math.pow(c / 255.0, 2.2);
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
        flying = 0;
        bolts(now);
        for (int i = flying; i < stones.length; i++) stones[i].shown = false;
        lying();
        rising();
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
        me.down = b.down;
        me.aim = b.aim();
        Gun g = b.held();
        me.gun = g.kind;
        me.rgb = g.rgb();
        me.hand = Long.hashCode(g.code) * 31 + b.gun;
        me.changes = g.change();
        me.loads = b.reload > 0 ? 1 - b.reload / (double) g.reloads() : -1;
        if (me.climbing && !climbed) me.ledge = edge(b);
        climbed = me.climbing;
        me.update(dt, eye);
        // (out until the next room they are nowhere)
        if (play.stat(play.number).there && play.stat(play.number).state == Arena.OUT) {
            me.nowhere();
            return;
        }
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
        if (play.room.ground().rays.hit((float) b.fromX, (float) (b.toY - 0.06), (float) b.fromZ, (float) dx, 0, (float) dz, 1.6f, hit)) off = hit.t;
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
            f = others[i] = new Fighter(arcade.assets().body(dress.body()), props, play.room.ground());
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
        f.down = Pack.down(spot.is);
        Gun.Kind[] kinds = Gun.Kind.values();
        f.gun = kinds[Math.min(kinds.length - 1, Pack.gun(spot.is))];
        f.hand = Pack.hand(spot.is);
        f.rgb = play.stat(i).there ? play.stat(i).rgb : Gun.BASIC.rgb();
        // (what is not said of theirs is taken to be middling)
        Gun g = MIDDLING[f.gun.ordinal()];
        f.changes = g.change();
        if (!Pack.reloads(spot.is)) loading[i] = -1;
        else if (loading[i] < 0) loading[i] = time;
        f.loads = loading[i] < 0 ? -1 : Math.min(0.97, (time - loading[i]) / g.reload);
        if (loading[i] == time) hear("reload", f.x, f.y + 1.2, f.z, 0.35);
        if (f.climbing && !was) f.ledge = edge(f);
        f.update(dt, null);
        if (f.stepped) step(f, f.crouching ? 0.1 : 0.24, dress);
    }

    private static final Gun[] MIDDLING = java.util.Arrays.stream(Gun.Kind.values()).map(k -> Gun.even(k, 0.5)).toArray(Gun[]::new);

    /** The edge somebody else climbs over: looked for ahead of them. */
    private double[] edge(Fighter f) {
        double way = Math.hypot(f.vx, f.vz) > 0.5 ? Math.atan2(f.vx, f.vz) : f.yaw, dx = Math.sin(way), dz = Math.cos(way);
        Bvh rays = play.room.ground().rays;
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
            m.thing = new Thing(props.monsters.get(k));
            m.kind = k;
            scene.things.add(m.thing);
        }
        boolean anew = m.is == 0 || Monster.other(spot.is, m.is);
        if (anew || Monster.state(spot.is) != Monster.state(m.is)) {
            m.since = now;
            voice(k, Monster.state(spot.is));
        }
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
            case ZOMBIE -> {
                double step = m.gone / 0.72 * Math.PI, w = Math.min(1, m.speed);
                rock = 0.075 * Math.sin(step) * w;
                up = 0.03 * Math.abs(Math.cos(step)) * w;
                turn = 0.10 * Math.sin(step) * w;
                // (the faster it comes the farther it leans into it)
                lean = 0.05 * w + 0.11 * smooth((m.speed - 2.8) / 2);
            }
            case GHOST -> {
                up = 0.07 * Math.sin(time * 1.9 + own);
                rock = 0.05 * Math.sin(time * 1.3 + own * 2);
                lean = Math.min(0.24, m.speed * 0.07);
            }
            case DUMMY -> {}
        }
        switch (Monster.state(spot.is)) {
            case Monster.THROW -> {
                double u = Math.min(1, t / Monster.THROWS);
                lean += u < 0.75 ? -0.28 * smooth(u / 0.75) : -0.28 + 0.60 * smooth((u - 0.75) / 0.25);
                // what it is about to throw: a stone in its hands, or fire growing in front of it
                double y = spot.y + k.tall * 0.8, ahead = k.wide + 0.1, x = spot.x + Math.sin(spot.yaw) * ahead, z = spot.z + Math.cos(spot.yaw) * ahead;
                if (k == Monster.Kind.ZOMBIE) held.add(new double[]{spot.x + Math.sin(spot.yaw) * (0.56 - 0.30 * smooth(u / 0.75)), spot.y + 1.42 + 0.30 * smooth(u / 0.75), spot.z + Math.cos(spot.yaw) * (0.56 - 0.30 * smooth(u / 0.75)), own});
                else spark(x, y, z, 0.05 + 0.20 * u, BOLT, 5 * u, 0, new double[1]);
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
            case Monster.CLIMB -> {
                if (k == Monster.Kind.ZOMBIE) {
                    lean += 0.42;
                    rock += 0.10 * Math.sin(t * 0.55);
                }
            }
            default -> {}
        }
        place(m.thing, spot.x, spot.y + up, spot.z, spot.yaw + turn, lean, rock);
        m.thing.shown = true;
        m.at[0] = spot.x;
        m.at[1] = spot.y;
        m.at[2] = spot.z;
    }

    /** Stones in the monsters' hands: where, and how each is turned. */
    private final List<double[]> held = new ArrayList<>();

    /** What a monster is heard to do as it begins to: come up, throw, strike. */
    private void voice(Monster.Kind k, int state) {
        String what = switch (state) {
            case Monster.RISE -> k == Monster.Kind.DUMMY ? null : "rise";
            case Monster.THROW -> k == Monster.Kind.GHOST ? "ghost" : "zombie";
            case Monster.STRIKE -> "zombie";
            default -> null;
        };
        if (what != null) hear(what, spot.x, spot.y + 1.3, spot.z, state == Monster.RISE ? 0.45 : 0.7);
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
        for (double[] h : held) stone(h[0], h[1], h[2], h[3]);
        held.clear();
        for (Bolt b : play.bolts()) {
            if (!b.flies(now)) continue;
            if (b.stone) {
                stone(b.x(now), b.y(now), b.z(now), b.number + time * 9);
                continue;
            }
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

    /** A stone, tumbling. */
    private void stone(double x, double y, double z, double turned) {
        if (flying == stones.length) return;
        Thing t = stones[flying++];
        place(t, x, y, z, turned * 0.7, turned, 0.4);
        t.shown = true;
    }

    // ------------------------------------------------------------------------------------------------ what there is to take

    /**
     * What lies about: guns hang in the air and turn, and light their place in their own colour; boxes of ammo stand on the
     * ground, in the colour of the door behind which there is more of it.
     */
    private void lying() {
        int lit = 0;
        double[] near = new double[SHINES];
        for (int i = 0; i < lying.length; i++) {
            Lying l = lying[i];
            Loot is = play.loot(i);
            if (is == null) {
                if (l.thing != null) scene.things.remove(l.thing);
                l.thing = null;
                l.loot = null;
                continue;
            }
            if (l.loot == null || !l.loot.equals(is)) {
                if (l.thing != null) scene.things.remove(l.thing);
                l.thing = new Thing(is.box() ? props.box : props.guns.get(is.gun().kind).prop());
                if (!is.box()) dye(l.thing, is.gun().rgb());
                scene.things.add(l.thing);
                l.loot = is;
                l.since = time;
            }
            double t = Math.min(1, (time - l.since) / DROPS), k = smooth(t), size, y, r, g, b, bright;
            if (is.box()) {
                size = 0.35 + 0.65 * k;
                y = is.y() + 0.55 * Math.sin(Math.PI * t);
                place(l.thing, is.x(), y, is.z(), i * 1.3, 0, 0);
                double[] c = ShooterProps.MORE[Door.AMMO];
                r = c[0];
                g = c[1];
                b = c[2];
                bright = 0.75 + 0.12 * Math.sin(time * 2.3 + i);
                y += 0.30;
            } else {
                boolean pistol = is.gun().kind == Gun.Kind.PISTOL;
                size = (pistol ? 1.75 : 1.15) * (0.35 + 0.65 * k);
                y = is.y() + 0.78 * k + 0.55 * Math.sin(Math.PI * t) + 0.045 * Math.sin(time * 1.7 + i);
                // (it turns about its middle, not about its grip)
                double yaw = time * 0.85 + i * 1.3, off = (pistol ? 0.05 : 0.19) * size;
                place(l.thing, is.x() - Math.sin(yaw) * off, y, is.z() - Math.cos(yaw) * off, yaw, -0.16, 0);
                float[] d = l.thing.dye;
                double most = Math.max(0.05, Math.max(d[0], Math.max(d[1], d[2])));
                r = d[0] / most;
                g = d[1] / most;
                b = d[2] / most;
                bright = 0.45 + 0.9 * is.gun().bright();
            }
            for (int c = 0; c < 12; c++) if (c % 4 != 3) l.thing.matrix[c] *= (float) size;
            double far = far(is.x(), y, is.z());
            // a thread of light over it, to be found by
            double v = 0.85 * bright * k * faint(far + 0.5);
            scene.streaks.line(is.x(), is.y() + 0.02, is.z(), is.x(), is.y() + 2.4 * k, is.z(), 0.016, r * v, g * v, b * v);
            scene.streaks.ball(is.x(), y + 0.04, is.z(), 0.42, r * 0.075 * bright, g * 0.075 * bright, b * 0.075 * bright);
            if (far > LIT) continue;
            // the nearest of them have a lamp
            boolean spare = lit < SHINES;
            int at = spare ? lit++ : farthest(near);
            if (!spare && far >= near[at]) continue;
            near[at] = far;
            Lamp lamp = shines[at].set(is.x(), y + 0.25, is.z(), new float[]{(float) r, (float) g, (float) b}, 9 * bright * k);
            lamp.shadow = false;
            if (!scene.lamps.contains(lamp)) scene.lamps.add(lamp);
        }
        for (int i = lit; i < SHINES; i++) scene.lamps.remove(shines[i]);
    }

    private static int farthest(double[] near) {
        int at = 0;
        for (int i = 1; i < near.length; i++) if (near[i] > near[at]) at = i;
        return at;
    }

    // ------------------------------------------------------------------------------------------------ what rises once the room is won

    private void rising() {
        List<Door> now = play.doors();
        if (doors.isEmpty() && !now.isEmpty() && now.get(0).gate() != Run.UNPLACED) {
            boolean there = play.phase() == Arena.GATE;
            for (Door d : now) {
                Layout.Gate g = play.room.gates.get(d.gate());
                Thing t = new Thing(props.doors[d.more()]);
                double[] c = ShooterProps.MORE[d.more()];
                t.lamp = lamp(c[0], c[1], c[2], DOOR_WATTS);
                t.lampAt[0] = (float) (Math.sin(g.yaw()) * 1.1);
                t.lampAt[1] = 1.9f;
                t.lampAt[2] = (float) (Math.cos(g.yaw()) * 1.1);
                doors.add(new Rising(t, g.x(), g.y(), g.z(), g.yaw(), ShooterProps.DOOR_HIGH, DOOR_WATTS, there ? time - 60 : time));
                scene.things.add(t);
                if (!there) hear("door", g.x(), g.y() + 1, g.z(), 1);
            }
        } else if (!doors.isEmpty() && (now.isEmpty() || now.get(0).gate() == Run.UNPLACED)) {
            for (Rising r : doors) scene.things.remove(r.thing);
            doors.clear();
        }
        double[] at = play.shrine();
        if (at != null && shrine == null) {
            shrine = new Rising(new Thing(props.shrine), at[0], at[1], at[2], at[3], 0.6, SHRINE_WATTS, time);
            shrine.thing.lamp = lamp(ShooterProps.BLESSED[0], ShooterProps.BLESSED[1], ShooterProps.BLESSED[2], SHRINE_WATTS);
            shrine.thing.lampAt[1] = 1.5f;
            crystal = new Thing(props.crystal);
            crystal.casts = false;
            scene.things.add(shrine.thing);
            scene.things.add(crystal);
            hear("shrine", at[0], at[1] + 1, at[2], 1);
        } else if (at == null && shrine != null) {
            scene.things.remove(shrine.thing);
            scene.things.remove(crystal);
            shrine = null;
        }
        for (Rising r : doors) rise(r);
        if (shrine == null) return;
        double k = rise(shrine), y = shrine.y + 1.25 * k + 0.06 * Math.sin(time * 1.3);
        crystal.stand(shrine.x, y, shrine.z, null, time * 0.6);
        scene.streaks.ball(shrine.x, y + 0.06, shrine.z, 0.55 * k, ShooterProps.BLESSED[0] * 0.10, ShooterProps.BLESSED[1] * 0.10, ShooterProps.BLESSED[2] * 0.10);
        scene.streaks.line(shrine.x, shrine.y + 0.1, shrine.z, shrine.x, shrine.y + 6 * k, shrine.z, 0.035, ShooterProps.BLESSED[0] * 0.5, ShooterProps.BLESSED[1] * 0.5, ShooterProps.BLESSED[2] * 0.5);
    }

    /** Put something that rises where it is now; how far up it is, 0 to 1. */
    private double rise(Rising r) {
        double k = smooth((time - r.since) / RISES), shakes = k > 0 && k < 1 ? 0.012 * Math.sin(time * 61) : 0;
        r.thing.stand(r.x + Math.cos(r.yaw) * shakes, r.y - r.high * (1 - k), r.z - Math.sin(r.yaw) * shakes, null, r.yaw);
        // (its lamp stays where it will be, for under the floor it would light nothing, and comes up as the rest does)
        r.thing.lamp.y = (float) (r.y + r.thing.lampAt[1]);
        r.thing.lamp.watts = (float) (r.watts * k);
        return k;
    }

    /** How much is left of a bolt's light so many metres from the eye. */
    private static double faint(double metres) {
        return Math.clamp((metres - 0.5) / 2.5, 0.0, 1.0);
    }

    private void spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {
        if (sparks.size() < 160) sparks.add(new Spark(x, y, z, wide, colour, strong, lasts, age));
    }

    private void air(double dt) {
        // a shot is too fast to follow: a line that is gone at once
        for (int i = flights.size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            double t = f.age[0], flown = 4 + t * 520, head = Math.min(f.far, flown), tail = Math.max(0, flown - (f.pellet ? 9 : 15));
            if (tail < f.far - 0.01) {
                double k = f.pellet ? 3 : 6;
                scene.streaks.line(f.x + f.dx * tail, f.y + f.dy * tail, f.z + f.dz * tail, f.x + f.dx * head, f.y + f.dy * head, f.z + f.dz * head,
                        f.pellet ? 0.008 : 0.012, SHOT[0] * k, SHOT[1] * k, SHOT[2] * k);
            }
            f.age[0] += dt;
            if (tail >= f.far - 0.01) flights.remove(i);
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
        double[] m = f.by.muzzle(), c = SHOT;
        // (one's own is at the end of one's arm: smaller, so as not to hide what one shoots at)
        double k = 1 - 0.6 * f.age[0] / f.lasts(), size = (f.large ? 1.7 : 1) * (f.own ? 0.62 : 1);
        scene.streaks.ball(m[0], m[1], m[2], 0.060 * size, c[0] * 5 * k, c[1] * 5 * k, c[2] * 5 * k);
        scene.streaks.ball(m[0], m[1], m[2], 0.17 * size, c[0] * 0.40 * k, c[1] * 0.40 * k, c[2] * 0.40 * k);
        // two ways square to the barrel
        double l = Math.hypot(f.dx, f.dz), ux = l < 1e-6 ? 1 : f.dz / l, uz = l < 1e-6 ? 0 : -f.dx / l;
        double vx = -uz * f.dy, vy = uz * f.dx - ux * f.dz, vz = ux * f.dy;
        Random r = new Random(f.shape);
        int n = f.large ? 8 : 5;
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
            case Play.Gained g -> {}
            case Play.Took t -> {}
            case Play.Opened o -> {
                Fighter f = o.who() == play.number ? me : others[o.who()];
                if (f == null) return;
                // what was in it flies up to them
                double[] c = ShooterProps.MORE[Door.AMMO], light = {c[0] * 5, c[1] * 5, c[2] * 5};
                for (int i = 0; i < 14; i++) {
                    double a = i * 0.45 + Math.random() * 0.3, r = 0.55 + 0.6 * Math.random();
                    spark(f.x + Math.sin(a) * r, f.y + 0.15 + 0.6 * Math.random(), f.z + Math.cos(a) * r, 0.012 + 0.012 * Math.random(), light, 1, 0.20 + 0.25 * Math.random(), new double[1]);
                }
                if (f != me) hear("ammo", f.x, f.y + 0.3, f.z, 0.8);
            }
        }
    }

    private void fired(Play.Fired e, WorldRenderer world, double now) {
        Fighter f = e.who() == play.number ? me : others[e.who()];
        if (f == null) return;
        boolean large = e.gun() == Gun.Kind.SHOTGUN, own = f == me;
        f.fired();
        double[] from = f.muzzle();
        double ax = 0, ay = 0, az = 0;
        for (Play.Pellet p : e.pellets()) {
            ax += p.dx();
            ay += p.dy();
            az += p.dz();
            double tx = e.x() + p.dx() * p.went(), ty = e.y() + p.dy() * p.went(), tz = e.z() + p.dz() * p.went();
            double dx = tx - from[0], dy = ty - from[1], dz = tz - from[2], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // (it leaves the gun and ends where the eye saw it end)
            if (l > 1.2 && flights.size() < 160) flights.add(new Flight(from[0], from[1], from[2], dx / l, dy / l, dz / l, Math.min(l, 260), large, new double[1]));
            if (p.monster() >= 0) {
                for (int i = 0; i < (large ? 1 : 4); i++) {
                    spark(tx + (Math.random() - 0.5) * 0.18, ty + (Math.random() - 0.5) * 0.18, tz + (Math.random() - 0.5) * 0.18, 0.05 + 0.05 * Math.random(), CHIPS, 3, 0.12, new double[1]);
                }
                spark(tx, ty, tz, large ? 0.13 : 0.20, CHIPS, 1.2, 0.09, new double[1]);
            } else if (p.triangle() >= 0 && far(tx, ty, tz) < MARKS) {
                double side = p.nx() * p.dx() + p.ny() * p.dy() + p.nz() * p.dz() > 0 ? -1 : 1;
                world.mark(new float[]{(float) tx, (float) ty, (float) tz}, new float[]{(float) (p.nx() * side), (float) (p.ny() * side), (float) (p.nz() * side)}, p.triangle(), now);
            }
        }
        double l = Math.max(1e-6, Math.sqrt(ax * ax + ay * ay + az * az));
        ax /= l;
        ay /= l;
        az /= l;
        if (flames.size() < 40) flames.add(new Flame(f, ax, ay, az, large, own, (long) (Math.random() * 1e9), new double[1]));
        if (far(from[0], from[1], from[2]) < LIT) light(from[0] + ax * 0.25, from[1] + 0.06, from[2] + az * 0.25, SHOT, (large ? 120 : 60) * (own ? 0.45 : 1));
        hear(large ? "shotgun" : "pistol", from[0], from[1], from[2], own ? 0.55 : 0.75);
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
        return f == null ? null : new double[]{f.x, f.y + (f.down ? 0.75 : f.sliding ? 0.95 : f.crouching ? 1.35 : 1.85), f.z};
    }

    /** The one in place {@code i} (null: nobody). */
    Fighter other(int i) {
        return others[i];
    }

    /** Where monster {@code i} stands, or stood last. */
    double[] monster(int i) {
        return monsters[i].at;
    }

    /** What kind it is (null: there has been none). */
    Monster.Kind kind(int i) {
        return monsters[i].kind;
    }
}
