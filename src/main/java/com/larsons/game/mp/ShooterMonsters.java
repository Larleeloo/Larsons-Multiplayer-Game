package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Trail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The monsters of a room as they are shown and heard ({@link ShooterCast} asks for that once a frame). The host says where each of them is and what it does; one of
 * the workshop's ({@link Creature}) does the rest, and a gray shape stands in for one whose file is missing, and for straw men. Whoever has fallen lies there, or burns
 * away, long after somebody else has come up in its place.
 */
final class ShooterMonsters {

    /** The most of them that light what is round them at once; and as near as that one has to be for it. */
    private static final int LIGHTS = 8;
    /** Places on one without bones: on a sack of straw with its arms out. */
    private static final double[][] STRAW = {{0, 1.56, 0}, {0, 1.14, 0}, {0, 0.80, 0}, {0.36, 1.32, 0}, {-0.36, 1.32, 0}, {0.56, 1.32, 0}, {-0.56, 1.32, 0}};
    /** How high above its feet the middle of each kind of monster is, and how far from there an overshield round it reaches, to each side and up, metres. */
    private static final Map<Monster.Kind, double[]> ROUND = new EnumMap<>(Monster.Kind.class);

    static {
        for (Monster.Kind k : Monster.Kind.values()) {
            ROUND.put(k, switch (k) {
                case REAPER -> new double[]{2.55, 1.55, 3.0};
                case SEXTON -> new double[]{1.80, 1.75, 2.15};
                default -> k.floats > 0 ? new double[]{k.tall * 0.41, k.wide + 0.34, k.tall * 0.70} : new double[]{k.tall * 0.52, k.wide + 0.30, k.tall * 0.61};
            });
        }
    }

    /**
     * A monster as it is shown; for how long it has been doing what it does, in ticks of its own, of which one that is cold has fewer ({@link
     * Monster#pace}), and at which of the host's that was so; how far it has gone and how fast it goes.
     */
    private static final class Shown {
        /** What it is drawn as: a thing without bones, or one of the workshop's. */
        Thing thing;
        Creature body;
        Monster.Kind kind;
        int is;
        double in, last, gone, x, z, vx, vz, speed;
        final double[] at = new double[3];
        /** What fire, cold and lightning do to it if it is a thing; and which way the last shot went that struck it. */
        private final ShooterElements.Taken own = new ShooterElements.Taken();
        final double[] struck = new double[3];
        final ShooterVoices.Mouth mouth = new ShooterVoices.Mouth();

        ShooterElements.Taken taken() {
            return body != null ? body.taken : own;
        }
    }

    private final ShooterCast cast;
    private final Play play;
    private final Scene scene;
    private final ShooterProps props;
    private final ShooterElements elements;
    private final ShooterVoices voices;
    private final Shown[] shown = new Shown[Arena.MONSTERS];
    /** Those who have come to their end, until nothing is left of them; and those whom nobody needs just now. */
    private final List<Creature> ended = new ArrayList<>();
    private final Map<Monster.Kind, List<Creature>> spare = new EnumMap<>(Monster.Kind.class);
    private final Map<Creature, Monster.Kind> kinds = new java.util.IdentityHashMap<>();
    /** Stones in their hands: where, and how each is turned. */
    final List<double[]> held = new ArrayList<>();
    private final List<Creature> shining = new ArrayList<>();
    private final Lamp[] lamps = new Lamp[LIGHTS];
    private final Trail.Spot spot = new Trail.Spot();
    private final Bvh.Hit hit = new Bvh.Hit();
    private double time;

    ShooterMonsters(ShooterCast cast, Play play, Scene scene, ShooterProps props, ShooterElements elements) {
        this.cast = cast;
        this.play = play;
        this.scene = scene;
        this.props = props;
        this.elements = elements;
        voices = new ShooterVoices(cast.ears);
        for (int i = 0; i < shown.length; i++) shown[i] = new Shown();
        for (int i = 0; i < lamps.length; i++) lamps[i] = new Lamp();
    }

    /** {@code dt} seconds on. {@code now}: which of the host's ticks one sees. */
    void update(double now, double dt) {
        time += dt;
        voices.update(dt);
        for (int i = 0; i < shown.length; i++) monster(i, now, dt);
        ends(dt);
    }

    /** How long this frame is for whom no cold holds back, seconds. */
    private double whole;

    /** The monster in place {@code i}. */
    private void monster(int i, double now, double dt) {
        Shown m = shown[i];
        if (!play.monster(i, spot)) {
            lets(m);
            m.is = 0;
            return;
        }
        Monster.Kind k = Monster.kind(spot.is);
        int state = Monster.state(spot.is);
        boolean anew = m.is == 0 || m.kind != k || Monster.other(spot.is, m.is), begins = anew || state != Monster.state(m.is), ends = begins && !anew && state == Monster.DOWN;
        double pace = state == Monster.FLOWN || state == Monster.DOWN ? 1 : Monster.pace(Monster.cold(spot.is)), every = Math.max(1e-3, dt), soon = Math.min(1, dt * 8);
        m.in = begins ? 0 : m.in + (now - m.last) * pace;
        m.last = now;
        if (anew) {
            lets(m);
            m.x = spot.x;
            m.z = spot.z;
            m.speed = m.vx = m.vz = 0;
            voices.anew(m.mouth);
            Arrays.fill(m.struck, 0);
            m.own.anew(i * 0.371);
        }
        double gone = Math.hypot(spot.x - m.x, spot.z - m.z);
        m.gone += gone;
        m.speed += (Math.min(8, gone / every) - m.speed) * soon;
        m.vx += (Math.clamp((spot.x - m.x) / every, -8, 8) - m.vx) * soon;
        m.vz += (Math.clamp((spot.z - m.z) / every, -8, 8) - m.vz) * soon;
        m.x = spot.x;
        m.z = spot.z;
        // (one that is frozen through when it is struck down falls to pieces, and cries out no more)
        boolean breaks = ends && m.body != null && m.taken().chill == 3;
        m.kind = k;
        m.is = spot.is;
        m.at[0] = spot.x;
        m.at[1] = spot.y;
        m.at[2] = spot.z;
        whole = dt;
        if (begins && !breaks) voices.begins(m.mouth, k, state, spot.x, spot.y, spot.z);
        if (ends && k != Monster.Kind.DUMMY) cast.gains().falls(spot.x, spot.y + 0.95 - k.floats * 0.4, spot.z, spot.y - k.floats);
        voices.goesOn(m.mouth, k, state, Monster.cold(spot.is) == 3, spot.x, spot.y, spot.z);
        if (breaks) shatters(m);
        else if (props.kin.containsKey(k)) creature(i, m, begins, m.in, dt * pace);
        else gray(i, m, m.in, dt);
    }

    /** One of the workshop's in place {@code i}, {@code t} ticks into what it does; {@code dt} seconds of its own time have gone by. */
    private void creature(int i, Shown m, boolean begins, double t, double dt) {
        int state = Monster.state(spot.is);
        if (m.body == null) {
            // (it has come to its end already, without this place)
            if (state == Monster.DOWN && !begins) return;
            List<Creature> idle = spare.computeIfAbsent(m.kind, k -> new ArrayList<>());
            m.body = idle.isEmpty() ? props.kin.get(m.kind).another(play.room.ground()) : idle.removeLast();
            kinds.put(m.body, m.kind);
            m.body.comes(i * 7919L + Math.round(spot.x * 3) * 104729L + Math.round(spot.z * 3) * 15485863L);
            scene.figures.add(m.body.figure);
        }
        Creature c = m.body;
        c.x = spot.x;
        c.y = spot.y;
        c.z = spot.z;
        c.yaw = spot.yaw;
        c.state = state;
        c.ticks = t;
        if (m.kind.boss()) c.health = Monster.health(spot.is);
        if (begins && state == Monster.GRAVE) c.edge = rim();
        else if (begins && state == Monster.CLIMB) c.edge = cast.edge(spot.x, spot.y, spot.z, spot.yaw);
        c.prey = prey();
        c.update(dt);
        if (state == Monster.GRAVE) cast.doors().climbs(spot.x, spot.z, spot.yaw, t / Monster.GRAVES);
        else if (m.kind.throwsStones() && c.lifts()) held.add(new double[]{c.palm[0], c.palm[1], c.palm[2], i * 2.4});
        if (c.stepped) voices.steps(m.kind, spot.x, spot.y, spot.z, m.speed);
        shining.add(c);
        if (!c.falls()) {
            taken(m, whole);
            return;
        }
        ended.add(c);
        m.body = null;
    }

    /** Whoever has come to an end lies there and crumbles away, or burns up into the air. */
    private void ends(double dt) {
        double[] middle = new double[3];
        for (int i = ended.size() - 1; i >= 0; i--) {
            Creature c = ended.get(i);
            double before = c.ends(middle);
            c.update(dt);
            if (c.taken.shows()) {
                double[][] at = new double[Limbs.PLACES][3];
                int n = c.places(at);
                // (what had hold of it does not let go of it before nothing is left of it)
                elements.on(c.taken, c.taken.lit, c.taken.chill, 0, dt, at, n, 0, 0, at[1][0], at[1][1], at[1][2], 0.6, 0.6, 1 - c.figure.gone, c.figure.taken);
            }
            double now = c.ends(middle);
            if (c.thud > 0) {
                cast.dust.crumbles(middle[0], middle[1] - 0.1, middle[2], 0.45, Math.min(0.7, 0.16 * c.thud), ShooterDust.EARTH);
                voices.lies(kinds.get(c), middle[0], middle[1], middle[2], c.thud);
            }
            if (c.burns()) {
                if (now > 0 && now < 1) cast.dust.wisps(middle[0], middle[1], middle[2], now, dt);
            } else if (now > 0 && before < 1) {
                cast.dust.fades(middle[0], middle[1], middle[2], now, dt);
            }
            shining.add(c);
            if (!c.gone()) continue;
            ended.remove(i);
            idle(c);
        }
    }

    private void idle(Creature c) {
        scene.figures.remove(c.figure);
        spare.get(kinds.get(c)).add(c);
    }

    /** A monster that is not there any more, or another one now. */
    private void lets(Shown m) {
        if (m.thing != null) scene.things.remove(m.thing);
        m.thing = null;
        if (m.body != null) idle(m.body);
        m.body = null;
    }

    /** What there is on {@code m} just now: a burning one, a cold one, one with an overshield round it. */
    private void taken(Shown m, double dt) {
        ShooterElements.Taken t = m.taken();
        boolean burns = Monster.burns(m.is);
        int cold = Monster.cold(m.is);
        double shield = Monster.shield(m.is);
        if (!burns && cold == 0 && shield <= 0 && !t.shows()) return;
        double[][] at = new double[Limbs.PLACES][3];
        int n = m.body != null ? m.body.places(at) : STRAW.length;
        if (m.body == null) for (int j = 0; j < n; j++) Rags.room(m.thing.matrix, STRAW[j][0], STRAW[j][1], STRAW[j][2], at[j]);
        double[] round = ROUND.get(m.kind);
        // (an overshield goes down into the ground with whoever is in it, and there is none to be seen where nobody is)
        double sunk = m.body == null ? 0 : m.body.sunk();
        elements.on(t, burns, cold, shield, dt, at, n, m.vx, m.vz, m.at[0], m.at[1] + round[0] + sunk, m.at[2], round[1], round[2], 1, m.body != null ? m.body.figure.taken : m.thing.taken);
        t.seen = Math.clamp(1.15 + sunk / (1.6 * round[2]), 0, t.seen);
    }

    /** One that was frozen through has been struck down: it falls to pieces where it stands. */
    private void shatters(Shown m) {
        double[][] at = new double[Limbs.PLACES][3];
        int n = m.body.places(at);
        elements.shatters(at, n, m.at[1] - m.kind.floats, m.struck[0], m.struck[1], m.struck[2]);
        lets(m);
    }

    /** They light what is round them, the nearest ones; and what some of them are about to let fly grows in their hands. */
    void shine() {
        shining.sort(java.util.Comparator.comparingDouble(c -> cast.far(c.heart[0], c.heart[1], c.heart[2])));
        int lit = 0;
        for (Creature c : shining) {
            c.shows(cast, whole);
            double off = cast.far(c.heart[0], c.heart[1], c.heart[2]);
            if (c.grown > 0) {
                double k = c.grown * (0.9 + 0.1 * Math.sin(time * 31)) * ShooterCast.faint(off), size = 0.04 + 0.09 * c.grown;
                scene.streaks.ball(c.fire[0], c.fire[1], c.fire[2], size * 2.1, ShooterCast.BOLT[0] * 1.3 * k, ShooterCast.BOLT[1] * 1.3 * k, ShooterCast.BOLT[2] * 1.3 * k);
                scene.streaks.ball(c.fire[0], c.fire[1], c.fire[2], size * 0.8, 2.6 * k, 4.6 * k, 7 * k);
            }
            if (lit == lamps.length || off > ShooterCast.LIT || c.watts < 0.2) continue;
            Lamp l = lamps[lit++].set(c.heart[0], c.heart[1], c.heart[2], new float[]{(float) c.shines[0], (float) c.shines[1], (float) c.shines[2]}, c.watts);
            l.shadow = false;
            if (!scene.lamps.contains(l)) scene.lamps.add(l);
        }
        for (int i = lit; i < lamps.length; i++) scene.lamps.remove(lamps[i]);
        shining.clear();
    }

    /** Where the eyes of whom it is after are, as long as they are to be seen; else the nearest player's, if one is near (null: nobody). */
    private double[] prey() {
        int after = Monster.prey(spot.is);
        double[] at = after < 0 ? null : eyes(cast.fighter(after));
        if (at != null) return at;
        double most = 14 * 14;
        for (int i = 0; i < Arena.SEATS; i++) {
            Fighter f = cast.fighter(i);
            double[] e = eyes(f);
            if (e == null) continue;
            double d = (f.x - spot.x) * (f.x - spot.x) + (f.z - spot.z) * (f.z - spot.z) + (f.y - spot.y) * (f.y - spot.y);
            if (d >= most) continue;
            most = d;
            at = e;
        }
        return at;
    }

    private static double[] eyes(Fighter f) {
        return f == null || f.figure.worn.isEmpty() ? null : new double[]{f.x, f.y + (f.down ? 0.55 : f.crouching ? 1.05 : 1.55), f.z};
    }

    /** The rim of the grave it gets out of, on the side it does ({@link Monster#GRAVE}). */
    private double[] rim() {
        double dx = Math.sin(spot.yaw), dz = Math.cos(spot.yaw), from = spot.y + Monster.BURIED + 1.2;
        double high = play.room.ground().rays.hit((float) (spot.x + dx * 0.75), (float) from, (float) (spot.z + dz * 0.75), 0, -1, 0, 2.6f, hit) ? from - hit.t : spot.y + Monster.BURIED;
        return new double[]{spot.x + dx * 0.40, high, spot.z + dz * 0.40, dx, dz};
    }

    // ------------------------------------------------------------------------------------------------ those without bones

    private static double smooth(double t) {
        double k = Math.max(0, Math.min(1, t));
        return k * k * (3 - 2 * k);
    }

    /** One without bones leans, rocks, topples and rises as a whole. */
    private void gray(int i, Shown m, double t, double dt) {
        Monster.Kind k = m.kind;
        int state = Monster.state(spot.is);
        if (m.thing == null) {
            m.thing = new Thing(props.monsters.get(k));
            scene.things.add(m.thing);
        }
        double up = 0, lean = 0, rock = 0, turn = 0, size = ShooterProps.size(k), own = i * 2.4;
        if (k.floats > 0) {
            up = 0.07 * Math.sin(time * 1.9 + own);
            rock = 0.05 * Math.sin(time * 1.3 + own * 2);
            lean = Math.min(0.24, m.speed * 0.07);
        } else if (k != Monster.Kind.DUMMY) {
            double step = m.gone / 0.72 / size * Math.PI, w = Math.min(1, m.speed);
            rock = 0.075 * Math.sin(step) * w;
            up = 0.03 * Math.abs(Math.cos(step)) * w;
            turn = 0.10 * Math.sin(step) * w;
            // (the faster it comes the farther it leans into it)
            lean = 0.05 * w + 0.11 * smooth((m.speed - 2.8) / 2);
        }
        if (k.shape()) {
            lean *= 0.3;
            rock *= 0.5;
        }
        switch (state) {
            case Monster.THROW -> {
                double u = Math.min(1, t / Monster.THROWS);
                lean += u < 0.75 ? -0.28 * smooth(u / 0.75) : -0.28 + 0.60 * smooth((u - 0.75) / 0.25);
                // what it is about to throw: a stone in its hands, or fire growing in front of it
                double y = spot.y + k.tall * 0.8, ahead = k.wide + 0.1, x = spot.x + Math.sin(spot.yaw) * ahead, z = spot.z + Math.cos(spot.yaw) * ahead;
                if (k.throwsStones()) held.add(new double[]{spot.x + Math.sin(spot.yaw) * (0.56 - 0.30 * smooth(u / 0.75)) * size, spot.y + (1.42 + 0.30 * smooth(u / 0.75)) * size, spot.z + Math.cos(spot.yaw) * (0.56 - 0.30 * smooth(u / 0.75)) * size, own});
                else cast.spark(x, y, z, 0.05 + 0.20 * u, ShooterCast.BOLT, 5 * u, 0, new double[1]);
            }
            case Monster.STRIKE, Monster.SWEEP, Monster.REAP, Monster.SLAM -> {
                double u = Math.min(1, t / (k.boss() ? 60 : Monster.STRIKES)), by = k.shape() ? 0.35 : 1;
                lean += by * (u < 0.6 ? -0.34 * smooth(u / 0.6) : u < 0.86 ? -0.34 + 0.95 * smooth((u - 0.6) / 0.26) : 0.61 * (1 - smooth((u - 0.86) / 0.14)));
            }
            case Monster.SPIN -> turn += 2 * Math.PI * smooth((t - 30) / 20);
            case Monster.SWELL -> size *= 1 + 0.004 * t;
            case Monster.SCREAM, Monster.ROAR -> lean -= 0.20 * smooth(t / 40);
            case Monster.DAZED, Monster.VENT -> rock += 0.06 * Math.sin(t * 0.12);
            case Monster.PAW -> lean += 0.12 * Math.sin(t * 0.3);
            case Monster.CHARGE, Monster.DRILL -> lean += 0.10;
            case Monster.SINK -> up -= (k.tall + k.floats) * smooth(t / 40);
            case Monster.EMERGE -> up -= (k.tall + k.floats) * (1 - smooth(t / 40));
            case Monster.FLOWN -> lean -= 0.62 * (1 - smooth(t / Monster.FLIES));
            case Monster.HURT -> lean -= 0.20 * Math.sin(Math.PI * Math.min(1, t / Monster.HURTS));
            case Monster.DOWN -> {
                double u = Math.min(1, t / Monster.FALLS), fall = Math.min(1, u / 0.42);
                lean = lean * (1 - fall) - 1.5 * fall * fall;
                rock *= 1 - fall;
                up += k.floats > 0 ? -k.floats * fall * fall : 0;
                up += (0.16 * fall - 0.7 * smooth((u - 0.62) / 0.38)) * size;
            }
            case Monster.RISE -> {
                double u = Math.min(1, t / Monster.RISES);
                up -= (k.tall + k.floats) * (1 - smooth(u));
                rock += 0.08 * Math.sin(t * 0.9) * (1 - u);
            }
            case Monster.GRAVE -> cast.doors().climbs(spot.x, spot.z, spot.yaw, t / Monster.GRAVES);
            case Monster.CLIMB -> {
                lean += 0.42;
                rock += 0.10 * Math.sin(t * 0.55);
            }
            default -> {}
        }
        ShooterCast.place(m.thing, spot.x, spot.y + up, spot.z, spot.yaw + turn, lean, rock);
        for (int j = 0; j < 12; j++) if (j % 4 < 3) m.thing.matrix[j] *= (float) size;
        m.thing.shown = state != Monster.UNDER;
        taken(m, dt);
    }

    // ------------------------------------------------------------------------------------------------ what is heard of them

    // ------------------------------------------------------------------------------------------------ what others ask of them

    /** Where the one in place {@code i} stands, and what it is (null: nobody has been there yet). */
    double[] at(int i) {
        return shown[i].at;
    }

    Monster.Kind kind(int i) {
        return shown[i].kind;
    }

    /** Whether an overshield is round the one in place {@code i}. */
    boolean shielded(int i) {
        return shown[i].kind != null && Monster.shield(shown[i].is) > 0;
    }

    /** A shot along (dx, dy, dz) has got to the one in place {@code i} at (x, y, z), and no farther than its overshield: so far back from there that is. */
    double meets(int i, double x, double y, double z, double dx, double dy, double dz, Ammo loads, double heavy) {
        Shown m = shown[i];
        double[] round = ROUND.get(m.kind);
        return elements.meets(m.taken(), m.at[0], m.at[1] + round[0], m.at[2], round[1], round[2], x, y, z, dx, dy, dz, loads, heavy);
    }

    /** One goes the way of the last shot that struck it. */
    void struck(int i, double dx, double dy, double dz) {
        double[] s = shown[i].struck;
        s[0] = dx;
        s[1] = dy;
        s[2] = dz;
    }

    /**
     * A shot has gone into the one in place {@code i} at (x, y, z): {@code hard}, 1 for a pistol's. {@code pellet}: one of many; {@code heard}: it is to be heard. False: it has no bones to show that by.
     */
    boolean hit(int i, double x, double y, double z, double dx, double dy, double dz, double hard, boolean pellet, boolean head, boolean heard) {
        Shown m = shown[i];
        if (m.body == null) return false;
        m.body.hit(x, y, z, dx, dy, dz, hard);
        if (m.body.burns()) cast.dust.torn(x, y, z, dx, dy, dz, pellet, head, m.at[1]);
        else cast.dust.struck(x, y, z, dx, dy, dz, pellet, head, m.at[1]);
        if (!heard) return true;
        cast.hear(m.body.burns() ? "torn" : "struck_rags", x, y, z, 1);
        voices.hurt(m.mouth, m.kind, Monster.state(m.is), m.at[0], m.at[1], m.at[2]);
        return true;
    }

    /** Lightning goes over the one in place {@code i}: a shot of so much. */
    void charge(int i, double heavy) {
        ShooterElements.charge(shown[i].taken(), heavy);
    }

    /** ... and over all of them within {@code far} metres of (x, y, z). */
    void charge(double x, double y, double z, double far) {
        for (Shown m : shown) if (m.is != 0 && Math.hypot(m.at[0] - x, m.at[2] - z) < far && Math.abs(m.at[1] + 0.9 - y) < far) ShooterElements.charge(m.taken(), 1.5);
    }

    /** Those who go through the grass on their feet, for it to bend away from ({@link Scene#feet}). */
    void treads() {
        for (Shown m : shown) {
            if (m.is == 0 || m.body == null || m.kind.floats > 0) continue;
            scene.feet.add(new float[]{(float) m.at[0], (float) m.at[1], (float) m.at[2], (float) (m.kind.wide + 0.10)});
        }
    }

    /** Where the one nearest to (x, y, z) is, or null: there is none near. */
    double[] threat(double x, double y, double z) {
        double[] at = null;
        double most = 20;
        for (Shown m : shown) {
            if (m.is == 0 || m.kind == Monster.Kind.DUMMY || Monster.state(m.is) == Monster.DOWN) continue;
            double d = Math.abs(m.at[0] - x) + Math.abs(m.at[1] - y) + Math.abs(m.at[2] - z);
            if (d >= most) continue;
            most = d;
            at = m.at;
        }
        return at;
    }
}
