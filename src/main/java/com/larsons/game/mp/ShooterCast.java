package com.larsons.game.mp;

import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.g3d.world.Surface;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.g3d.world.WorldRenderer;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.net.Session;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Body;
import com.larsons.game.shooter.Bolt;
import com.larsons.game.shooter.Charge;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Hands;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Loot;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;
import com.larsons.game.shooter.Pack;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Stash;
import com.larsons.game.shooter.Trail;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everybody and everything in a room of the looter-shooter but its walls, as {@link Play} has them at this moment: the player's
 * own body, the other players, the monsters, what is in the air and what a shot strikes, the guns that lie about, the doors
 * and the shrine that rise once it is won. Once a frame ({@link #update}) it puts them into the {@link Scene} that {@link
 * WorldRenderer} then draws. Each room has one of its own.
 */
final class ShooterCast {

    /** The colour of the ghosts' bolts, and of what flies off a monster. */
    private static final double[] BOLT = {0.36, 0.60, 1.0}, CHIPS = {0.80, 0.86, 1.0};
    /** Farther off than this no mark is left on a wall, and no lamp is lit for a shot, metres. */
    private static final double MARKS = 80, LIT = 45;
    /** So far before where the rules had a shot end it is looked at again where it goes into a finished room, metres. */
    private static final double NEARLY = 0.7;
    /** So many lamps at most for the ghosts' bolts and for ghosts; so many stones in the air; and so many bits to the tail of a bolt. */
    private static final int GLOWS = 6, COLDS = 6, STONES = 24, TAIL = 9;

    private final Arcade arcade;
    private final Play play;
    private final ShooterProps props;
    private final Scene scene;
    private final ShooterLook look;

    /** The player's own body, and the others' by their places (null: nobody there). */
    final Fighter me;
    private final Fighter[] others = new Fighter[Arena.SEATS];
    private final String[] dressed = new String[Arena.SEATS];
    /** Since when each of them has been reloading ({@link #time}; less than 0: they are not). */
    private final double[] loading = new double[Arena.SEATS], using = new double[Arena.SEATS];
    private String mine = "";
    private boolean outside, climbed;
    /** What this player's gun was loaded with a frame ago. */
    private Ammo loads;

    /**
     * A monster as it is shown; for how long it has been doing what it does, in ticks of its own, of which one that is cold has fewer ({@link
     * Monster#pace}), and at which of the host's that was so; how far it has gone and how fast it goes.
     */
    private static final class Shown {
        /** What it is drawn as: a thing without bones, or one of the workshop's dead. */
        Thing thing;
        Risen risen;
        Wraith wraith;
        Monster.Kind kind;
        int is;
        double in, last, gone, x, z, vx, vz, speed;
        final double[] at = new double[3];
        /** What fire, cold and lightning do to it if it is a thing; and which way the last shot went that struck it. */
        private final ShooterElements.Taken own = new ShooterElements.Taken();
        final double[] struck = new double[3];
        /** When it is heard next, and when it may cry out again over being hit ({@link #time}). */
        double speaks, hurts;

        ShooterElements.Taken taken() {
            return risen != null ? risen.taken : wraith != null ? wraith.taken : own;
        }
    }

    /** How high above its feet the middle of each kind of monster is, and how far from there an overshield round it reaches, to each side and up, metres. */
    private static final double[][] ROUND = {{0.94, 0.62, 1.10}, {0.62, 0.70, 1.06}, {1.00, 0.70, 1.08}};
    /** Places on one without bones: on a sack of straw with its arms out. */
    private static final double[][] STRAW = {{0, 1.56, 0}, {0, 1.14, 0}, {0, 0.80, 0}, {0.36, 1.32, 0}, {-0.36, 1.32, 0}, {0.56, 1.32, 0}, {-0.56, 1.32, 0}};

    private final Shown[] monsters = new Shown[Arena.MONSTERS];
    /** Those who have fallen and lie there until they are dust, and those whom nobody needs just now. */
    private final List<Risen> fallen = new ArrayList<>(), spare = new ArrayList<>();
    /** The same of the ghosts: those who burn away. */
    private final List<Wraith> burning = new ArrayList<>(), idle = new ArrayList<>();

    /** Light that is there for a moment and dies away. */
    private record Spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {}

    /** Stones on their way, as many as there are just now. */
    private final Thing[] stones = new Thing[STONES];
    private int flying;
    /** The slabs, the doors and the shrine; and what is stirred up. */
    private final ShooterDoors doors;
    final ShooterDust dust = new ShooterDust();
    private final ShooterLitter litter;
    private final ShooterShots shots;
    private final ShooterBlasts blasts;
    private final ShooterCharges charges;
    private final ShooterElements elements;
    private final ShooterPowers powers;
    private final ShooterGains gains;
    private final ShooterFinds finds;

    private final List<Spark> sparks = new ArrayList<>();

    private final Lamp[] glows = new Lamp[GLOWS];

    private final Trail.Spot spot = new Trail.Spot();
    private final Bvh.Hit hit = new Bvh.Hit();
    private double time;
    /** The shop's cabinet, where there is one, and what it has for the player: whoever shows this fills that in. */
    private final ShooterShop shop;
    Gun[] offers = new Gun[Stash.OFFERS];
    /** What is heard of all this, and where one looks from. */
    final ShooterEars ears;
    private double earX, earY, earZ;

    ShooterCast(Arcade arcade, Play play, ShooterLook look, ShooterProps props) {
        this.arcade = arcade;
        this.play = play;
        this.props = props;
        this.look = look;
        scene = look.scene;
        // (whoever was here before - in the gatehouse one is again and again - took nothing along)
        scene.figures.clear();
        scene.things.clear();
        scene.lamps.clear();
        scene.streaks.clear();
        scene.puffs.clear();
        scene.stains.clear();
        scene.bubbles.clear();
        for (ShooterLook.Fixed f : look.fixed) {
            System.arraycopy(f.lies(), 0, f.thing().matrix, 0, 16);
            f.thing().shown = true;
            scene.things.add(f.thing());
        }
        ears = new ShooterEars(play.room.site, scene);
        doors = new ShooterDoors(play, look, props, this);
        litter = new ShooterLitter(scene, look.finished() ? scene.room.rays : play.room.ground().rays, this::hear);
        shots = new ShooterShots(scene, dust);
        blasts = new ShooterBlasts(scene, dust, this::made);
        charges = new ShooterCharges(play, scene, props, this, dust);
        elements = new ShooterElements(scene, props, dust, litter, this);
        powers = new ShooterPowers(play, scene, dust, elements, this);
        gains = new ShooterGains(scene, props, this);
        finds = new ShooterFinds(play, scene, props, this);
        me = new Fighter(arcade.assets().body(arcade.lobby().look.body()), props, play.room.ground());
        in(me);
        for (int i = 0; i < glows.length; i++) glows[i] = new Lamp();
        for (int i = 0; i < colds.length; i++) colds[i] = new Lamp();
        for (int i = 0; i < monsters.length; i++) monsters[i] = new Shown();
        for (int i = 0; i < stones.length; i++) {
            scene.things.add(stones[i] = new Thing(props.stone));
            stones[i].shown = false;
        }
        java.util.Arrays.fill(loading, -1);
        shop = play.room.shop == null ? null : new ShooterShop(props, scene, play.room.shop);
        double[] c = play.room.chest;
        if (c != null) {
            Thing t = new Thing(props.chest);
            t.lamp = lamp(1.0, 0.62, 0.22, 22);
            t.lampAt[1] = 1.0f;
            scene.things.add(t.stand(c[0], c[1], c[2], null, c[3]));
        }
    }

    static Lamp lamp(double red, double green, double blue, double watts) {
        Lamp l = new Lamp().set(0, 0, 0, new float[]{(float) red, (float) green, (float) blue}, watts);
        l.shadow = false;
        return l;
    }

    private void in(Fighter f) {
        scene.figures.add(f.figure);
        scene.things.addAll(f.things);
    }

    private void out(int i) {
        Fighter f = others[i];
        if (f == null) return;
        scene.figures.remove(f.figure);
        scene.things.removeAll(f.things);
        scene.lamps.remove(f.glow);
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
        Pack.Stat is = play.stat(play.number);
        ears.update(dt, earX, earY, earZ, away[3], is.there ? is.health / 100.0 : 1, is.there && is.state == Arena.DOWN);
        own(dt, eye);
        for (int i = 0; i < others.length; i++) other(i, dt);
        double now = play.moment() / Trail.TICK;
        for (int i = 0; i < monsters.length; i++) monster(i, now, dt);
        treads();
        fallen(dt);
        burning(dt);
        scene.streaks.clear();
        scene.bubbles.clear();
        flying = 0;
        bolts(now, dt);
        charges.update(dt);
        powers.update(dt);
        elements.update(dt);
        gains.update(dt);
        shine();
        for (int i = flying; i < stones.length; i++) stones[i].shown = false;
        finds.update(dt);
        if (shop != null) shop.update(dt, offers);
        doors.update(dt);
        litter.update(dt);
        shots.update(dt);
        blasts.update(dt);
        sparks(dt);
        dust.update(dt, scene);
    }

    /** Who stands in the grass just now, for it to bend away from ({@link Scene#feet}). */
    private void treads() {
        scene.feet.clear();
        treads(me);
        for (Fighter f : others) if (f != null) treads(f);
        for (Shown m : monsters) if (m.risen != null && m.is != 0) scene.feet.add(new float[]{(float) m.at[0], (float) m.at[1], (float) m.at[2], 0.42f});
    }

    private void treads(Fighter f) {
        if (!f.figure.worn.isEmpty()) scene.feet.add(new float[]{(float) f.x, (float) f.y, (float) f.z, f.down || f.sliding ? 0.75f : 0.45f});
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
        me.gun = g;
        int hand = Long.hashCode(g.code) * 31 + b.gun;
        // (another kind of ammo is turned to, in the same gun)
        if (loads != null && loads != b.loads() && hand == me.hand) me.sounds.add("load_" + name(b.loads()));
        loads = b.loads();
        me.hand = hand;
        me.loads = b.reload > 0 ? 1 - b.reload / (double) g.reloads() : -1;
        me.full = b.loaded[b.gun] / (double) g.magazine;
        me.using = b.using();
        me.uses = me.using == null ? -1 : 1 - b.uses / (double) (me.using.grenade() ? Hands.THROWS : Hands.USES);
        if (me.climbing && !climbed) me.ledge = edge(b);
        climbed = me.climbing;
        me.update(dt, eye);
        // (out until the next room they are nowhere)
        if (play.stat(play.number).there && play.stat(play.number).state == Arena.OUT) {
            me.nowhere();
            shows(me);
            return;
        }
        shows(me);
    }

    /** The light of the gun in somebody's hands, and what has just left it. */
    private void shows(Fighter f) {
        boolean lit = f.glow.watts > 0;
        if (!lit) scene.lamps.remove(f.glow);
        else if (!scene.lamps.contains(f.glow)) scene.lamps.add(f.glow);
        // (through a scope one would see them fly by as large as doors)
        for (Fighter.Spent s : f.spent) if (far(s.matrix()[12], s.matrix()[13], s.matrix()[14]) < 25 && !(f == me && f.scoped())) litter.add(s);
        f.spent.clear();
        double[] gun = f.muzzle();
        for (String s : f.sounds) hear(s, gun[0], gun[1], gun[2], 1);
        f.sounds.clear();
        // (one's own steps are nearer than anybody's, but one does not listen to them)
        if (f.stepped) step(f, (f == me ? 0.55 : 0.9) * (f.crouching || f.down ? 0.35 : f.sprinting ? 1.35 : 1));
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
        Gun.Kind kind = kinds[Math.min(kinds.length - 1, Pack.gun(spot.is))];
        // (what is said of theirs may be of the one they have changed to since: until that is up it is taken to be middling)
        Gun g = play.stat(i).gun.kind == kind ? play.stat(i).gun : MIDDLING[kind.ordinal()];
        // (nobody says how many shots theirs still has: it was full when they took it up or loaded it, and is one shot emptier after each)
        boolean loads = Pack.reloads(spot.is);
        if (f.hand != Pack.hand(spot.is) || !loads && loading[i] >= 0) f.full = 1;
        f.gun = g;
        f.hand = Pack.hand(spot.is);
        if (!loads) loading[i] = -1;
        else if (loading[i] < 0) loading[i] = time;
        f.loads = loading[i] < 0 ? -1 : Math.min(0.97, (time - loading[i]) / g.reload);
        // (nor how far they are with what they use: that is counted from when it was first said)
        Item uses = Pack.using(spot.is);
        if (uses == null || uses != f.using) using[i] = time;
        f.using = uses;
        f.uses = uses == null ? -1 : Math.min(0.99, (time - using[i]) * Motion.RATE / (uses.grenade() ? Hands.THROWS : Hands.USES));
        if (f.climbing && !was) f.ledge = edge(f);
        f.update(dt, null);
        shows(f);
    }

    private static final Gun[] MIDDLING = java.util.Arrays.stream(Gun.Kind.values()).map(k -> Gun.even(k, 0.5)).toArray(Gun[]::new);

    /** The edge somebody else climbs over: looked for ahead of them. */
    private double[] edge(Fighter f) {
        return edge(f.x, f.y, f.z, Math.hypot(f.vx, f.vz) > 0.5 ? Math.atan2(f.vx, f.vz) : f.yaw);
    }

    private double[] edge(double x, double y, double z, double way) {
        double dx = Math.sin(way), dz = Math.cos(way);
        Bvh rays = play.room.ground().rays;
        for (double off = 0.35; off < 0.8; off += 0.12) {
            double from = y + Motion.TALL + 0.8;
            if (!rays.hit((float) (x + dx * off), (float) from, (float) (z + dz * off), 0, -1, 0, (float) (from - y - 0.3), hit)) continue;
            double top = from - hit.t, in = off;
            if (rays.hit((float) x, (float) (top - 0.06), (float) z, (float) dx, 0, (float) dz, (float) off, hit)) in = hit.t;
            return new double[]{x + dx * in, top, z + dz * in, dx, dz};
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the monsters

    private static double smooth(double t) {
        double k = Math.max(0, Math.min(1, t));
        return k * k * (3 - 2 * k);
    }

    /** What there is on {@code m} just now: a burning one, a cold one, one with an overshield round it. */
    private void taken(Shown m, double dt) {
        ShooterElements.Taken t = m.taken();
        boolean burns = Monster.burns(m.is);
        int cold = Monster.cold(m.is);
        double shield = Monster.shield(m.is);
        if (!burns && cold == 0 && shield <= 0 && !t.shows()) return;
        double[][] at = new double[Limbs.PLACES][3];
        int n = m.risen != null ? m.risen.places(at) : m.wraith != null ? m.wraith.places(at) : STRAW.length;
        if (m.risen == null && m.wraith == null) for (int j = 0; j < n; j++) Rags.room(m.thing.matrix, STRAW[j][0], STRAW[j][1], STRAW[j][2], at[j]);
        double[] round = ROUND[m.kind.ordinal()];
        elements.on(t, burns, cold, shield, dt, at, n, m.vx, m.vz, m.at[0], m.at[1] + round[0], m.at[2], round[1], round[2], 1,
                m.risen != null ? m.risen.figure.taken : m.wraith != null ? m.wraith.figure.taken : m.thing.taken);
    }

    /** ... on one that lies there, or burns away, with so much of it left: what had hold of it does not let go of it before that. */
    private void taken(ShooterElements.Taken t, double dt, double[][] at, int n, double left, float[] shows) {
        if (t.shows()) elements.on(t, t.lit, t.chill, 0, dt, at, n, 0, 0, at[1][0], at[1][1], at[1][2], 0.6, 0.6, left, shows);
    }

    /** One that was frozen through has been struck down: it falls to pieces where it stands. */
    private void shatters(Shown m) {
        double[][] at = new double[Limbs.PLACES][3];
        int n = m.risen != null ? m.risen.places(at) : m.wraith.places(at);
        elements.shatters(at, n, m.at[1] - m.kind.floats, m.struck[0], m.struck[1], m.struck[2]);
        lets(m);
    }

    /** The zombie in place {@code i}, {@code t} ticks into what it does; {@code dt} seconds of its own time have gone by. */
    private void zombie(int i, Shown m, boolean begins, double t, double dt) {
        int state = Monster.state(spot.is);
        if (m.risen == null) {
            // (it has fallen already, and lies there without this place)
            if (state == Monster.DOWN && !begins) return;
            m.risen = spare.isEmpty() ? new Risen(props.risen, play.room.ground()) : spare.removeLast();
            m.risen.comes(i * 7919L + Math.round(spot.x * 3) * 104729L + Math.round(spot.z * 3) * 15485863L);
            scene.figures.add(m.risen.figure);
        }
        Risen r = m.risen;
        r.x = spot.x;
        r.y = spot.y;
        r.z = spot.z;
        r.yaw = spot.yaw;
        r.state = state;
        r.ticks = t;
        if (begins && state == Monster.GRAVE) r.edge = rim();
        else if (begins && state == Monster.CLIMB) r.edge = edge(spot.x, spot.y, spot.z, spot.yaw);
        r.prey = nearest(spot.x, spot.y, spot.z);
        r.update(dt);
        if (state == Monster.GRAVE) doors.climbs(spot.x, spot.z, spot.yaw, t / Monster.GRAVES);
        else if (state == Monster.THROW && t < Monster.THROWS) held.add(new double[]{r.palm[0], r.palm[1], r.palm[2], i * 2.4});
        if (r.stepped) stepsUp(spot.x, spot.y, spot.z, m.speed);
        if (!r.falls()) {
            taken(m, whole);
            return;
        }
        fallen.add(r);
        m.risen = null;
    }

    /** The ghost in place {@code i}, {@code t} ticks into what it does. */
    private void ghost(int i, Shown m, boolean begins, double t, double dt) {
        int state = Monster.state(spot.is);
        if (m.wraith == null) {
            if (state == Monster.DOWN && !begins) return;
            m.wraith = idle.isEmpty() ? new Wraith(props.wraith) : idle.removeLast();
            m.wraith.comes(i * 7919L + Math.round(spot.x * 3) * 104729L + Math.round(spot.z * 3) * 15485863L);
            scene.figures.add(m.wraith.figure);
        }
        Wraith w = m.wraith;
        w.x = spot.x;
        w.y = spot.y;
        w.z = spot.z;
        w.yaw = spot.yaw;
        w.state = state;
        w.ticks = t;
        w.prey = nearest(spot.x, spot.y, spot.z);
        w.update(dt);
        shining.add(w);
        if (!w.falls()) {
            taken(m, whole);
            return;
        }
        burning.add(w);
        m.wraith = null;
    }

    /** The ghosts of this frame that give light. */
    private final List<Wraith> shining = new ArrayList<>();
    private final Lamp[] colds = new Lamp[COLDS];

    /** The nearest ghosts light what is round them; and what one of them is about to throw grows between its hands. */
    private void shine() {
        shining.sort(java.util.Comparator.comparingDouble(w -> far(w.heart[0], w.heart[1], w.heart[2])));
        int lit = 0;
        for (Wraith w : shining) {
            double off = far(w.heart[0], w.heart[1], w.heart[2]);
            if (w.grown > 0) {
                double k = w.grown * (0.9 + 0.1 * Math.sin(time * 31)) * faint(off), size = 0.04 + 0.09 * w.grown;
                scene.streaks.ball(w.fire[0], w.fire[1], w.fire[2], size * 2.1, BOLT[0] * 1.3 * k, BOLT[1] * 1.3 * k, BOLT[2] * 1.3 * k);
                scene.streaks.ball(w.fire[0], w.fire[1], w.fire[2], size * 0.8, 2.6 * k, 4.6 * k, 7 * k);
            }
            if (lit == colds.length || off > LIT || w.watts < 0.2) continue;
            Lamp l = colds[lit++].set(w.heart[0], w.heart[1], w.heart[2], new float[]{(float) Wraith.COLD[0], (float) Wraith.COLD[1], (float) Wraith.COLD[2]}, w.watts);
            l.shadow = false;
            if (!scene.lamps.contains(l)) scene.lamps.add(l);
        }
        for (int i = lit; i < colds.length; i++) scene.lamps.remove(colds[i]);
        shining.clear();
    }

    /** The ghosts that have been shot down burn away, from the hem up. */
    private void burning(double dt) {
        double[] middle = new double[3];
        for (int i = burning.size() - 1; i >= 0; i--) {
            double[][] at = new double[Limbs.PLACES][3];
            Wraith w = burning.get(i);
            w.update(dt);
            if (w.taken.shows()) taken(w.taken, dt, at, w.places(at), 1 - w.figure.gone, w.figure.taken);
            double now = w.burnt(middle);
            if (now > 0 && now < 1) dust.wisps(middle[0], middle[1], middle[2], now, dt);
            shining.add(w);
            if (!w.gone()) continue;
            burning.remove(i);
            scene.figures.remove(w.figure);
            idle.add(w);
        }
    }

    /** A monster that is not there any more, or another kind now. */
    private void lets(Shown m) {
        if (m.thing != null) scene.things.remove(m.thing);
        m.thing = null;
        if (m.wraith != null) {
            scene.figures.remove(m.wraith.figure);
            idle.add(m.wraith);
            m.wraith = null;
        }
        if (m.risen == null) return;
        scene.figures.remove(m.risen.figure);
        spare.add(m.risen);
        m.risen = null;
    }

    private void fallen(double dt) {
        double[] middle = new double[3];
        for (int i = fallen.size() - 1; i >= 0; i--) {
            Risen r = fallen.get(i);
            double before = r.crumbled(middle);
            r.update(dt);
            if (r.taken.shows()) {
                double[][] at = new double[Limbs.PLACES][3];
                taken(r.taken, dt, at, r.places(at), 1 - r.figure.gone, r.figure.taken);
            }
            double now = r.crumbled(middle);
            if (r.thud > 0) {
                dust.crumbles(middle[0], middle[1] - 0.1, middle[2], 0.45, Math.min(0.7, 0.16 * r.thud), ShooterDust.EARTH);
                hear("body", middle[0], middle[1], middle[2], Math.min(1, 0.30 * r.thud));
            }
            if (now > 0 && before < 1) dust.fades(middle[0], middle[1], middle[2], now, dt);
            if (!r.gone()) continue;
            fallen.remove(i);
            scene.figures.remove(r.figure);
            spare.add(r);
        }
    }

    /** Where the eyes of the nearest of the players are, if they are near. */
    private double[] nearest(double x, double y, double z) {
        double[] at = null;
        double most = 14 * 14;
        for (int i = -1; i < others.length; i++) {
            Fighter f = i < 0 ? me : others[i];
            if (f == null || f.figure.worn.isEmpty()) continue;
            double d = (f.x - x) * (f.x - x) + (f.z - z) * (f.z - z) + (f.y - y) * (f.y - y);
            if (d >= most) continue;
            most = d;
            at = new double[]{f.x, f.y + (f.down ? 0.55 : f.crouching ? 1.05 : 1.55), f.z};
        }
        return at;
    }

    /** The rim of the grave it gets out of, on the side it does ({@link Monster#GRAVE}). */
    private double[] rim() {
        double dx = Math.sin(spot.yaw), dz = Math.cos(spot.yaw), from = spot.y + Monster.BURIED + 1.2;
        double high = play.room.ground().rays.hit((float) (spot.x + dx * 0.75), (float) from, (float) (spot.z + dz * 0.75), 0, -1, 0, 2.6f, hit) ? from - hit.t : spot.y + Monster.BURIED;
        return new double[]{spot.x + dx * 0.40, high, spot.z + dz * 0.40, dx, dz};
    }

    /** A foot of one of the dead comes down. */
    private void stepsUp(double x, double y, double z, double speed) {
        double d = far(x, y, z);
        if (d > 16) return;
        hear("drags", x, y, z, speed > 3 ? 1.1 : 0.8);
    }

    /** A monster in place {@code i}. One without bones leans, rocks, topples and rises as a whole. */
    private void monster(int i, double now, double dt) {
        Shown m = monsters[i];
        if (!play.monster(i, spot)) {
            lets(m);
            m.is = 0;
            return;
        }
        Monster.Kind k = Monster.kind(spot.is);
        int state = Monster.state(spot.is);
        boolean boned = k == Monster.Kind.ZOMBIE && props.risen != null || k == Monster.Kind.GHOST && props.wraith != null;
        boolean anew = m.is == 0 || m.kind != k || Monster.other(spot.is, m.is), begins = anew || state != Monster.state(m.is);
        double pace = state == Monster.FLOWN || state == Monster.DOWN ? 1 : Monster.pace(Monster.cold(spot.is)), every = Math.max(1e-3, dt), soon = Math.min(1, dt * 8);
        m.in = begins ? 0 : m.in + (now - m.last) * pace;
        m.last = now;
        if (anew) {
            m.x = spot.x;
            m.z = spot.z;
            m.speed = m.vx = m.vz = 0;
            java.util.Arrays.fill(m.struck, 0);
        }
        double gone = Math.hypot(spot.x - m.x, spot.z - m.z);
        m.gone += gone;
        m.speed += (Math.min(8, gone / every) - m.speed) * soon;
        m.vx += (Math.clamp((spot.x - m.x) / every, -8, 8) - m.vx) * soon;
        m.vz += (Math.clamp((spot.z - m.z) / every, -8, 8) - m.vz) * soon;
        m.x = spot.x;
        m.z = spot.z;
        if (boned) {
            // (one that is frozen through when it is struck down falls to pieces, and cries out no more)
            boolean breaks = begins && !anew && state == Monster.DOWN && m.kind == k && m.taken().chill == 3 && (m.risen != null || m.wraith != null);
            if (anew) {
                lets(m);
                m.speaks = time + 1 + 5 * Math.random();
            }
            if (begins && !breaks) voice(k, state);
            if (begins && !anew && state == Monster.DOWN) gains.falls(spot.x, spot.y + 0.95 - k.floats * 0.4, spot.z, spot.y - k.floats);
            mutters(m, k);
            m.kind = k;
            m.is = spot.is;
            m.at[0] = spot.x;
            m.at[1] = spot.y;
            m.at[2] = spot.z;
            whole = dt;
            if (breaks) shatters(m);
            else if (k == Monster.Kind.GHOST) ghost(i, m, begins, m.in, dt * pace);
            else zombie(i, m, begins, m.in, dt * pace);
            return;
        }
        if (m.risen != null || m.wraith != null) lets(m);
        if (m.thing == null || m.kind != k) {
            if (m.thing != null) scene.things.remove(m.thing);
            m.thing = new Thing(props.monsters.get(k));
            m.kind = k;
            scene.things.add(m.thing);
        }
        if (begins) voice(k, state);
        if (begins && !anew && state == Monster.DOWN && k != Monster.Kind.DUMMY) gains.falls(spot.x, spot.y + 0.95 - k.floats * 0.4, spot.z, spot.y - k.floats);
        if (anew) m.own.anew(i * 0.371);
        m.is = spot.is;
        double t = m.in, up = 0, lean = 0, rock = 0, turn = 0, own = i * 2.4;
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
        switch (state) {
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
            case Monster.GRAVE -> doors.climbs(spot.x, spot.z, spot.yaw, t / Monster.GRAVES);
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
        taken(m, dt);
    }

    /** How long this frame is for whom no cold holds back, seconds. */
    private double whole;

    /** Stones in the monsters' hands: where, and how each is turned. */
    private final List<double[]> held = new ArrayList<>();

    /** What a monster is heard to do as it begins to: come up, throw, strike, die. */
    private void voice(Monster.Kind k, int state) {
        if (k == Monster.Kind.DUMMY) return;
        boolean ghost = k == Monster.Kind.GHOST;
        String what = switch (state) {
            case Monster.RISE -> ghost ? "appears" : "rise";
            case Monster.THROW, Monster.STRIKE -> ghost ? "ghost" : "zombie";
            case Monster.DOWN -> ghost ? "ghost_dies" : "zombie_dies";
            default -> null;
        };
        if (what != null) hear(what, spot.x, spot.y + 1.4, spot.z, 1);
    }

    /** Somebody among them groans or whispers now and then as they come, never two at once. */
    private void mutters(Shown m, Monster.Kind k) {
        if (time < m.speaks || time < speaks || Monster.state(spot.is) != Monster.WALK) return;
        m.speaks = time + 5 + 8 * Math.random();
        speaks = time + 0.5 + 0.9 * Math.random();
        hear(k == Monster.Kind.GHOST ? "whisper" : "groan", spot.x, spot.y + 1.5, spot.z, 0.75 + 0.35 * Math.random());
    }

    /** When the next of them may be heard ({@link #time}). */
    private double speaks;

    /** A shot has gone into {@code m} at (x, y, z). */
    private void struck(Shown m, double x, double y, double z) {
        hear(m.wraith != null ? "torn" : "struck_rags", x, y, z, 1);
        if (m.risen == null || time < m.hurts) return;
        m.hurts = time + 0.7 + 0.8 * Math.random();
        hear("grunt", x, y, z, 0.8);
    }

    /** Stand {@code t} at (x, y, z), turned {@code yaw}, leaning ahead by {@code lean} and over to its left by {@code rock}, both about its feet. */
    static void place(Thing t, double x, double y, double z, double yaw, double lean, double rock) {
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

    private void bolts(double now, double dt) {
        int lit = 0;
        for (double[] h : held) stone(h[0], h[1], h[2], h[3]);
        held.clear();
        for (Bolt b : play.bolts()) {
            if (!b.flies(now)) continue;
            Flying f = flights.get(b);
            if (f == null) flights.put(b, f = new Flying());
            f.x = b.x(now);
            f.y = b.y(now);
            f.z = b.z(now);
            f.seen = time;
            if (f.heard != null) f.heard.at(f.x, f.y, f.z, 1);
            else if (!b.stone && far(f.x, f.y, f.z) < 22) f.heard = ears.goesOn("cold_fire", f.x, f.y, f.z, 1);
            if (b.stone) {
                stone(b.x(now), b.y(now), b.z(now), b.number + time * 9);
                continue;
            }
            double x = b.x(now), y = b.y(now), z = b.z(now), beat = 0.85 + 0.15 * Math.sin(time * 23 + b.number);
            double back = Math.min(1.1, (now - b.start) * Motion.TICK * Bolt.SPEED) / Bolt.SPEED, bx = x - b.vx * back, by = y - b.vy * back, bz = z - b.vz * back;
            // (the nearer it comes to the eye the fainter: one that strikes home must not fill the picture with light)
            double k = beat * faint(far(x, y, z));
            scene.streaks.ball(x, y, z, 0.27, BOLT[0] * 1.8 * k, BOLT[1] * 1.8 * k, BOLT[2] * 1.8 * k);
            scene.streaks.ball(x, y, z, 0.11, 4 * k, 6 * k, 9 * k);
            // what it leaves behind it: less and less of it, and wisps that drift off
            for (int j = 1; j <= TAIL; j++) {
                double u = (double) j / TAIL, tx = x + (bx - x) * u + 0.035 * u * Math.sin(time * 19 + j * 1.9), ty = y + (by - y) * u + 0.035 * u * Math.cos(time * 17 + j * 2.3), tz = z + (bz - z) * u;
                double l = 1.7 * (1 - u) * (1 - u) * beat * faint(far(tx, ty, tz));
                scene.streaks.ball(tx, ty, tz, 0.21 - 0.13 * u, BOLT[0] * l, BOLT[1] * l, BOLT[2] * l);
            }
            if (far(x, y, z) < LIT) dust.trails(x, y, z, b.vx * back, b.vy * back, b.vz * back, dt);
            if (lit < GLOWS && far(x, y, z) < LIT) {
                Lamp lamp = glows[lit++].set(x, y, z, new float[]{(float) BOLT[0], (float) BOLT[1], (float) BOLT[2]}, 26 * beat);
                lamp.shadow = false;
                if (!scene.lamps.contains(lamp)) scene.lamps.add(lamp);
            }
        }
        for (int i = lit; i < GLOWS; i++) scene.lamps.remove(glows[i]);
        // those that have come to an end: on a wall, or on somebody
        flights.entrySet().removeIf(e -> {
            if (e.getValue().seen == time) return false;
            breaks(e.getKey(), e.getValue());
            return true;
        });
    }

    /** One of what is in the air: where it was last seen, and when; and what is heard of it (null: nothing). */
    private static final class Flying {
        ShooterEars.Heard heard;
        double x, y, z, seen;
    }

    private final Map<Bolt, Flying> flights = new HashMap<>();

    /** {@code b} has met something where it was last seen, or a little farther on. */
    private void breaks(Bolt b, Flying f) {
        if (f.heard != null) f.heard.stop();
        double v = Bolt.SPEED, dx = b.vx / v, dy = b.vy / v, dz = b.vz / v;
        boolean wall = scene.room.rays.hit((float) (f.x - dx * 0.3), (float) (f.y - dy * 0.3), (float) (f.z - dz * 0.3), (float) dx, (float) dy, (float) dz, 1.6f, hit);
        double on = wall ? hit.t - 0.3 : 0, x = f.x + dx * on, y = f.y + dy * on, z = f.z + dz * on;
        double nx = wall ? hit.nx : -dx, ny = wall ? hit.ny : -dy, nz = wall ? hit.nz : -dz, side = nx * dx + ny * dy + nz * dz > 0 ? -1 : 1;
        if (b.stone) {
            if (wall) dust.hit(x, y, z, nx * side, ny * side, nz * side, made(hit.triangle), false, 1);
            hear(wall ? into(hit.triangle) : "body", x, y, z, 1);
            return;
        }
        if (far(x, y, z) < MARKS) dust.breaks(x, y, z, nx * side, ny * side, nz * side);
        spark(x + nx * side * 0.05, y + ny * side * 0.05, z + nz * side * 0.05, 0.42, BOLT, 3.2, 0.20, new double[1]);
        hear("cold_hit", x, y, z, 1);
    }

    /** A stone, tumbling. */
    private void stone(double x, double y, double z, double turned) {
        if (flying == stones.length) return;
        Thing t = stones[flying++];
        place(t, x, y, z, turned * 0.7, turned, 0.4);
        t.shown = true;
    }

    /** How much is left of a bolt's light so many metres from the eye. */
    static double faint(double metres) {
        return Math.clamp((metres - 0.5) / 2.5, 0.0, 1.0);
    }

    private void spark(double x, double y, double z, double wide, double[] colour, double strong, double lasts, double[] age) {
        if (sparks.size() < 160) sparks.add(new Spark(x, y, z, wide, colour, strong, lasts, age));
    }

    private void sparks(double dt) {
        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            double k = s.lasts <= 0 ? 1 : Math.max(0, 1 - s.age[0] / s.lasts), v = s.strong * k * k;
            scene.streaks.ball(s.x, s.y, s.z, s.wide * (1.4 - 0.4 * k), s.colour[0] * v, s.colour[1] * v, s.colour[2] * v);
            s.age[0] += dt;
            if (s.age[0] >= s.lasts) sparks.remove(i);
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
                // the air it pushes ahead of itself, and what that stirs up
                dust.pushes(f.x, f.y, f.z, f.yaw, made(under(f.x, f.y, f.z)));
                hear("shove", f.x + 0.6 * Math.sin(f.yaw), f.y + 1.15, f.z + 0.6 * Math.cos(f.yaw), 1);
            }
            case Play.Hit h -> {}
            case Play.Hurt h -> powers.hurt(h.x(), h.z());
            case Play.Gained g -> gains.gained(g.kind(), g.ammo(), g.coins());
            case Play.Took t -> {}
            case Play.Launched l -> charges.launched(l.charge(), l.charge().who == play.number ? me : others[l.charge().who]);
            case Play.Burst b -> {
                Charge c = b.charge();
                charges.ends(c);
                blasts.bursts(c);
                hear(c.item == Item.BLAST ? "blast" : "blast_" + name(c.item == null ? c.loads : c.item), c.x, c.y + 0.3, c.z, 1);
                if (c.item == Item.ELECTRIC || c.item == null && c.loads == Ammo.ELECTRIC) for (Shown m : monsters) {
                    if (m.is != 0 && Math.hypot(m.at[0] - c.x, m.at[2] - c.z) < c.far() && Math.abs(m.at[1] + 0.9 - c.y) < c.far()) ShooterElements.charge(m.taken(), 1.5);
                }
            }
            case Play.Used u -> powers.used(u.who(), u.item());
            case Play.Opened o -> {
                Fighter f = fighter(o.who());
                if (f == null) return;
                // (what is in it for this player flies to them, whoever has opened it)
                gains.bursts(f.x + 0.75 * Math.sin(f.yaw), f.y + 0.35, f.z + 0.75 * Math.cos(f.yaw), f.y, o.kind(), o.ammo(), 0);
                if (f != me) hear("ammo", f.x, f.y + 0.3, f.z, 1);
            }
        }
    }

    /** How heavy a shot of each type of gun is where it strikes: a pistol's, 1. */
    private static double heavy(Gun.Kind k) {
        return switch (k) {
            case PISTOL -> 1;
            case SHOTGUN -> 0.45;
            case SMG -> 0.75;
            case MACHINE_GUN, LMG -> 0.95;
            case SNIPER -> 2.6;
            case ROCKET -> 0;
        };
    }

    /** Of the many pellets of one shot so many show what they were loaded with, so that it stays to be seen what one shoots at. */
    private static final int SHOWN = 5;

    private void fired(Play.Fired e, WorldRenderer world, double now) {
        Fighter f = e.who() == play.number ? me : others[e.who()];
        if (f == null) return;
        boolean pellet = e.gun().pellets > 1, own = f == me;
        double heavy = heavy(e.gun());
        int rgb = f.gun.rgb();
        f.fired();
        if (!own) f.full = Math.max(0, f.full - 1.0 / f.gun.magazine);
        double[] from = f.muzzle();
        // (a rocket has no pellets: it goes where its owner looks)
        double ax = 0, ay = 0, az = 0;
        if (e.pellets().isEmpty()) {
            ax = Math.sin(f.yaw) * Math.cos(f.pitch);
            ay = Math.sin(f.pitch);
            az = Math.cos(f.yaw) * Math.cos(f.pitch);
        }
        int met = 0, n = 0;
        // (what goes through one of the dead and on is one shot, with one line)
        Play.Pellet longest = null;
        for (Play.Pellet p : e.pellets()) if (longest == null || p.went() > longest.went()) longest = p;
        for (Play.Pellet p : e.pellets()) {
            ax += p.dx();
            ay += p.dy();
            az += p.dz();
            double tx = e.x() + p.dx() * p.went(), ty = e.y() + p.dy() * p.went(), tz = e.z() + p.dz() * p.went();
            Shown m = p.monster() >= 0 ? monsters[p.monster()] : null;
            boolean shielded = m != null && m.kind != null && Monster.shield(m.is) > 0;
            if (m != null) {
                m.struck[0] = p.dx();
                m.struck[1] = p.dy();
                m.struck[2] = p.dz();
            }
            if (shielded) {
                // (it gets no farther than the overshield)
                double[] round = ROUND[m.kind.ordinal()];
                double back = elements.meets(m.taken(), m.at[0], m.at[1] + round[0], m.at[2], round[1], round[2], tx, ty, tz, p.dx(), p.dy(), p.dz(), e.loads(), heavy);
                tx -= p.dx() * back;
                ty -= p.dy() * back;
                tz -= p.dz() * back;
            } else if (m != null && e.loads() == Ammo.ELECTRIC) ShooterElements.charge(m.taken(), heavy);
            // (it leaves the gun and ends where the eye saw it end)
            if (pellet || p == longest) shots.flies(from, tx, ty, tz, e.gun(), e.loads(), rgb, pellet);
            if (shielded) continue;
            boolean near = far(tx, ty, tz) < LIT, shows = near && n++ < SHOWN;
            if (n == 1 && shows && e.loads() != Ammo.KINETIC) hear("hit_" + name(e.loads()), tx, ty, tz, Math.min(1.2, 0.75 + 0.25 * heavy));
            // (of a shotgun's many two are heard)
            if (m != null && (m.risen != null || m.wraith != null) && met++ < 2) struck(m, tx, ty, tz);
            if (m != null && m.risen != null) {
                m.risen.hit(tx, ty, tz, p.dx(), p.dy(), p.dz(), pellet ? 0.42 : Math.min(1.6, heavy));
                dust.struck(tx, ty, tz, p.dx(), p.dy(), p.dz(), pellet, p.head(), m.at[1]);
            } else if (m != null && m.wraith != null) {
                m.wraith.hit(tx, ty, tz, p.dx(), p.dy(), p.dz(), pellet ? 0.42 : Math.min(1.6, heavy));
                dust.torn(tx, ty, tz, p.dx(), p.dy(), p.dz(), pellet, p.head(), m.at[1]);
            } else if (m != null) {
                for (int i = 0; i < (pellet ? 1 : 4); i++) {
                    spark(tx + (Math.random() - 0.5) * 0.18, ty + (Math.random() - 0.5) * 0.18, tz + (Math.random() - 0.5) * 0.18, 0.05 + 0.05 * Math.random(), CHIPS, 3, 0.12, new double[1]);
                }
                spark(tx, ty, tz, pellet ? 0.13 : 0.20, CHIPS, 1.2, 0.09, new double[1]);
            } else if (p.triangle() >= 0 && far(tx, ty, tz) < MARKS) {
                mark(e, p, world, now, met++ < 2, shows, heavy);
            }
            if (m != null && shows) blasts.body(e.loads(), tx, ty, tz, p.dx(), p.dy(), p.dz(), heavy, m.at[1]);
        }
        double l = Math.max(1e-6, Math.sqrt(ax * ax + ay * ay + az * az));
        shots.fired(f, ax / l, ay / l, az / l, e.gun(), e.loads(), rgb, own, far(from[0], from[1], from[2]) < LIT);
        powers.fires(e.who(), f, from, e.loads());
        hear(name(e.gun()), from[0], from[1], from[2], 1);
        if (e.loads() != Ammo.KINETIC) hear(name(e.loads()) + "_shot", from[0], from[1], from[2], 1);
    }

    /** What the sounds of a type of gun, a kind of ammo or a grenade are called by. */
    private static String name(Enum<?> of) {
        return of.name().toLowerCase(Locale.ROOT);
    }

    /**
     * The mark of a shot in the wall it has met. What the game's rules know of a finished room is plainer than what is seen of it: there
     * the shot is followed once more, for the last bit of its way, to where it goes into what is to be seen. {@code heard}: it is one of
     * those that are; {@code shows}: one that shows what it was loaded with.
     */
    private void mark(Play.Fired e, Play.Pellet p, WorldRenderer world, double now, boolean heard, boolean shows, double heavy) {
        double from = look.finished() ? Math.max(0, p.went() - NEARLY) : p.went(), x = e.x() + p.dx() * from, y = e.y() + p.dy() * from, z = e.z() + p.dz() * from;
        double nx = p.nx(), ny = p.ny(), nz = p.nz();
        int triangle = p.triangle();
        ShooterLook.Fixed leaf = null;
        if (look.finished()) {
            boolean wall = scene.room.rays.hit((float) x, (float) y, (float) z, (float) p.dx(), (float) p.dy(), (float) p.dz(), (float) (2 * NEARLY), hit);
            double on = wall ? hit.t : 2 * NEARLY;
            nx = hit.nx;
            ny = hit.ny;
            nz = hit.nz;
            triangle = hit.triangle;
            // (what closes its doors stands before the wall)
            leaf = look.meets(x, y, z, p.dx(), p.dy(), p.dz(), on, hit);
            if (leaf != null) {
                on = hit.t;
                nx = hit.nx;
                ny = hit.ny;
                nz = hit.nz;
            } else if (!wall) return;
            x += p.dx() * on;
            y += p.dy() * on;
            z += p.dz() * on;
        }
        double side = nx * p.dx() + ny * p.dy() + nz * p.dz() > 0 ? -1 : 1;
        // (what only stands in for something is wood and glass, and takes no mark; nor does what can move)
        boolean iron = leaf != null && leaf.thing().prop.name.equals(ShooterLook.WING), seen = leaf == null && triangle < look.seen;
        double[] of = leaf != null ? iron ? ShooterDust.IRON : ShooterDust.STONE : seen ? made(triangle) : ShooterDust.WOOD;
        if (seen) world.mark(new float[]{(float) x, (float) y, (float) z}, new float[]{(float) (nx * side), (float) (ny * side), (float) (nz * side)}, triangle, now);
        if (far(x, y, z) < LIT) dust.hit(x, y, z, nx * side, ny * side, nz * side, of, e.gun().pellets > 1, heavy);
        if (shows) blasts.wall(e.loads(), x, y, z, nx * side, ny * side, nz * side, heavy);
        if (heard) hear(leaf != null ? iron ? "into_iron" : "into_stone" : seen ? into(triangle) : "into_wood", x, y, z, 1);
    }

    /** What flies off what triangle {@code triangle} of the room (less than 0: none of it) is made of. */
    private double[] made(int triangle) {
        return switch (triangle < 0 ? 0 : scene.room.surface(triangle).takes()) {
            case 1 -> ShooterDust.WOOD;
            case 2 -> ShooterDust.IRON;
            case 3 -> ShooterDust.EARTH;
            default -> ShooterDust.STONE;
        };
    }

    /** What a shot sounds like that goes into it. */
    private String into(int triangle) {
        Surface s = scene.room.surface(triangle);
        return s.ripples ? "step_water" : switch (s.takes()) {
            case 1 -> "into_wood";
            case 2 -> "into_iron";
            case 3 -> "into_earth";
            default -> "into_stone";
        };
    }

    /** The triangle of the room that is under (x, y, z); less than 0: there is none. */
    private int under(double x, double y, double z) {
        return scene.room.rays.hit((float) x, (float) (y + 0.5), (float) z, 0, -1, 0, 1.2f, hit) ? hit.triangle : -1;
    }

    // ------------------------------------------------------------------------------------------------ what is heard

    /** The one who plays in place {@code i} (this player too), or null: nobody is to be seen there. */
    Fighter fighter(int i) {
        return i == play.number ? me : others[i];
    }

    /** Whether this player looks out of their own eyes. */
    boolean within() {
        return !outside;
    }

    /** Where the monster nearest to (x, y, z) is, or null: there is none near. */
    double[] threat(double x, double y, double z) {
        double[] at = null;
        double most = 20;
        for (Shown m : monsters) {
            if (m.is == 0 || m.kind == Monster.Kind.DUMMY || Monster.state(m.is) == Monster.DOWN) continue;
            double d = Math.abs(m.at[0] - x) + Math.abs(m.at[1] - y) + Math.abs(m.at[2] - z);
            if (d >= most) continue;
            most = d;
            at = m.at;
        }
        return at;
    }

    /** Where one looks from. */
    double eyeX() {
        return earX;
    }

    double eyeY() {
        return earY;
    }

    double eyeZ() {
        return earZ;
    }

    /** How far (x, y, z) is from where one looks from. */
    double far(double x, double y, double z) {
        return Math.sqrt((x - earX) * (x - earX) + (y - earY) * (y - earY) + (z - earZ) * (z - earZ));
    }

    /** One of the shooter's sounds, from (x, y, z), so many times as loud as it is as a rule. */
    void hear(String sound, double x, double y, double z, double loud) {
        ears.hear(sound, x, y, z, loud);
    }

    /** A foot of theirs comes down on whatever they stand on. */
    void step(Fighter f, double loud) {
        int on = under(f.x, f.y, f.z);
        Surface s = on < 0 ? null : scene.room.surface(on);
        String what = s == null ? "step_stone" : s.ripples ? "step_water" : switch (s.takes()) {
            case 1 -> "step_wood";
            case 3 -> "step_earth";
            default -> s.sways ? "step_earth" : "step_stone";
        };
        hear(what, f.x, f.y + 0.05, f.z, loud);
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
