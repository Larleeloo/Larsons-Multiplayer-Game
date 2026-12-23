package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Prop;
import com.larsons.game.g3d.world.Thing;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Motion;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A player of the looter-shooter as they are seen: their own character out of the arcade, dressed as there, with a gun in
 * both hands. The arcade's clips let it stand, walk, run, sprint, crouch and fall. The rest is worked out on top of them from
 * what the player is doing, for there are no clips of it: legs that go one way while the eyes look another, feet on the slope
 * they stand on, a back that bends to where the gun points, the slide, the dash, the climb and the shove.
 *
 * <p>Whoever shows it fills in what the player is doing ({@link #x} to {@link #ledge}) and calls {@link #update} once a frame.
 * A player's own body is one too: given the camera, it holds the gun in front of that and keeps its own neck out of sight.
 *
 * <p>In here x is to the left, y up and z ahead, of the body or of the gun; angles grow to the left and up.
 */
final class Fighter {

    // ---- what they are doing just now

    /** Their feet, how fast they go, and where they look. */
    double x, y, z, vx, vy, vz, yaw, pitch;
    boolean ground = true, crouching, sprinting, sliding, dashing, climbing, shoving, down;
    /** How far the gun is raised to the eye, 0 to 1; how far they are with reloading it, 0 to 1 (less than 0: they are not). */
    double aim, loads = -1;
    /** How much of what goes into it is still in it, 0 to 1, and how long it is from one of its shots to the next, seconds. */
    double full = 1, pace = 0.25;
    /** The gun in their hands: its kind, its colour (0xRRGGBB), and a number that another gun does not have. */
    Gun.Kind gun = Gun.Kind.PISTOL;
    int rgb = Gun.BASIC.rgb(), hand;
    /** Ticks it takes to have it up after a change. */
    int changes = Gun.BASIC.change();
    /** The edge they climb over: a place on it, and the way over it (flat, unit length); null: not known. */
    double[] ledge;

    // ---- what comes of it

    final Figure figure;
    /** The guns they may hold; only the one in hand is shown. */
    final Map<Gun.Kind, Arm> guns = new EnumMap<>(Gun.Kind.class);
    /** Every thing of theirs, for the room they are in; and the light of the gun in hand, which is only there while that is. */
    final List<Thing> things = new ArrayList<>();
    final Lamp glow = new Lamp();
    /** What their gun has thrown out since somebody last looked, or they have dropped. */
    final List<Spent> spent = new ArrayList<>();

    /** Something that leaves a gun: what, how it lies as it does, how fast it goes, and the colour it still shines in. */
    record Spent(Prop prop, float[] matrix, double vx, double vy, double vz, int rgb) {}
    /** Whether a foot has come down since the last update. */
    boolean stepped;
    /** What their gun, or their hands on it, are heard to do since somebody last looked: names of the shooter's sounds. */
    final List<String> sounds = new ArrayList<>();

    private final Avatar.Body body;
    private final Ground world;
    private final Skeleton sk;
    private final Limbs limbs;
    private final Gait upright, low;
    private final float[] pose, other, all;
    private final double[][] restTurn;
    /** The bones of both arms, from the shoulders to the fingertips. */
    private final int[] arms;
    private final Grip grip;
    private final Bvh.Hit hit = new Bvh.Hit();
    private boolean placed;
    /** The way the hips face, how much farther round the legs go than they do, and whether the legs go backward. */
    private double facing, swing;
    private boolean back, turning;
    private double speed, moveYaw, idle, airTime;
    /** How far they are into each of these, 0 to 1. */
    private double inCrouch, inAir, inSlide, inDash, inClimb, inSprint, inShove, inAim, inDown, inLoad;
    /** How far they are into holding a small gun rather than a long one, 0 to 1; and how far their last reload had got. */
    private double inSmall = 1, loaded;
    /** The way of the last dash. */
    private double dashX, dashZ;
    /** How hard they have just landed, metres the hips sink; how fast they last fell. */
    private double landed, fell;
    /** How far they have crawled: half a turn for each knee. */
    private double crawled;
    /** The kick of the last shots, 1 at the height of one: back and up, and to one side or the other. */
    private final Spring kick = new Spring(), aside = new Spring();
    /** How long ago the last one was, seconds, and how long a frame ago; the same of how far they were with reloading. */
    private double since = LONG_AGO, sinceBefore = LONG_AGO, loadsBefore = -1;
    /** How far they will be with reloading in {@link #ARRIVES}; and how far that was a frame ago. */
    private double soon = -1, soonBefore = -1;
    private static final double LONG_AGO = 99;
    /** How far the bolt or the pump is back, 0 to 1; and whether it is back because there is nothing left in the gun. */
    private double pulled;
    private boolean dry;
    /** What the left hand brings to a gun that is loaded shell by shell. */
    private final Map<Gun.Kind, Thing> rounds = new EnumMap<>(Gun.Kind.class);
    /** Where they looked a moment ago: a gun comes after the eyes. */
    private double wasYaw, wasPitch;
    /** The gun they hold and the one before it; how far they have got with changing it, 0 to 1. */
    private int shown = -1;
    private Gun.Kind now = Gun.Kind.PISTOL, before = now;
    private int nowRgb, beforeRgb;
    private double changed = 1;
    /** How high the ground is under each foot, against where they stand, and the way it faces. */
    private final double[] under = new double[2];
    private final double[][] slope = {{0, 1, 0}, {0, 1, 0}};
    private double soles;
    private final double[] muzzle = new double[3];
    /** What they have on, and what of it the camera sees. */
    private List<Figure.Worn> worn = List.of(), seen = List.of();

    /** Of {@code body}, in the room whose ground is {@code world}, with the guns of {@code props}. */
    Fighter(Avatar.Body body, ShooterProps props, Ground world) {
        this.body = body;
        this.world = world;
        sk = body.model.skeleton;
        limbs = new Limbs(sk);
        upright = new Gait(sk);
        low = new Gait(sk);
        pose = sk.newPose();
        other = sk.newPose();
        all = new float[sk.size() * 16];
        figure = new Figure(body.model);
        grip = new Grip(sk);
        props.guns.forEach((kind, g) -> {
            Arm a = new Arm(g);
            guns.put(kind, a);
            things.addAll(a.things);
            // (one with a magazine is given that whole)
            if (g.magazine() != null || g.round() == null) return;
            Thing t = new Thing(g.round());
            rounds.put(kind, t);
            things.add(t);
        });
        for (Thing t : things) t.shown = false;
        glow.shadow = false;
        boolean[] left = sk.below(limbs.shoulder[LEFT]), right = sk.below(limbs.shoulder[RIGHT]);
        arms = IntStream.range(0, sk.size()).filter(b -> left[b] || right[b]).toArray();
        sk.rest(pose);
        limbs.take(pose);
        restTurn = new double[sk.size()][];
        for (int b : new int[]{limbs.hips, limbs.spine[2], limbs.neck, limbs.head, limbs.foot[0], limbs.foot[1]}) if (b >= 0) restTurn[b] = limbs.turn(b, new double[4]);
    }

    /** Dress it as {@code look} says; {@code own}: seen through its own eyes, so its head is only in its shadow. */
    void wear(Appearance look, boolean own) {
        Appearance clean = Cosmetics.clean(look);
        Set<String> parts = Cosmetics.parts(clean, body.parts, body.covers);
        Map<String, float[]> tints = Avatar.tints(clean);
        List<String> shapes = Cosmetics.morphs(clean);
        List<Figure.Worn> worn = new ArrayList<>(), seen = new ArrayList<>();
        for (Model.Part p : body.model.parts) {
            if (!parts.contains(p.name)) continue;
            Model.Material m = p.material >= 0 && p.material < body.model.materials.size() ? body.model.materials.get(p.material) : null;
            int[] on = new int[p.morphs.size()];
            int n = 0;
            for (int t = 0; t < on.length; t++) if (shapes.stream().anyMatch(p.morphs.get(t)::startsWith)) on[n++] = t;
            float[] by = new float[n];
            java.util.Arrays.fill(by, 1);
            Figure.Worn w = new Figure.Worn(p, m == null || m.tint == null ? null : tints.get(m.tint), java.util.Arrays.copyOf(on, n), by);
            worn.add(w);
            if (!own || !Avatar.headPart(p.name)) seen.add(w);
        }
        figure.worn = this.worn = worn;
        figure.seen = this.seen = seen;
        String shoes = Cosmetics.worn(clean, Cosmetics.Slot.SHOES);
        soles = shoes == null ? 0 : Math.max(0, body.soles.getOrDefault(Cosmetics.Slot.SHOES.part(shoes), 0.0));
    }

    /** Not there this frame, their shadow neither. Call it after {@link #update}. */
    void nowhere() {
        figure.seen = List.of();
        figure.worn = List.of();
        for (Thing t : things) t.shown = false;
        glow.watts = 0;
        spent.clear();
        sounds.clear();
    }

    /** They have just fired. */
    void fired() {
        since = 0;
        boolean small = guns.get(now).held.small();
        kick.stiff = aside.stiff = small ? 480 : 190;
        kick.dull = aside.dull = small ? 30 : 19;
        kick.push(small ? 1 : 1.15);
        aside.push((Math.random() - 0.5) * 1.6);
    }

    /** Where shots come out of the gun they hold. */
    double[] muzzle() {
        return muzzle;
    }

    /** The place in the step, 0 to 1: a foot comes down at 0 and at a half. */
    double phase() {
        return upright.phase;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /**
     * {@code dt} seconds on. {@code eye}: the camera, if they are seen through their own eyes - its place, yaw and pitch, how far
     * ahead the nearest wall is, and how many times farther from the middle of the picture their arms and gun are drawn than they
     * are, so that they look the same through every lens ({@link #wider}).
     */
    void update(double dt, double[] eye) {
        dt = Math.max(1e-4, Math.min(0.1, dt));
        figure.worn = worn;
        figure.seen = seen;
        times(dt);
        face(dt);
        clips(dt);
        limbs.take(pose);
        if (Math.abs(swing) > 1e-3 && inAir < 1) for (int s = 0; s < 2; s++) limbs.turn(limbs.thigh[s], 0, 1, 0, swing * (1 - inAir));
        hips(eye != null);
        spine(eye != null);
        feet(dt);
        double[] at = {x, y + soles, z};
        if (eye != null) {
            // the neck a little behind the eyes, whatever the clip does with it
            double c = Math.cos(facing), s = Math.sin(facing), nx = limbs.x(limbs.neck), nz = limbs.z(limbs.neck);
            double off = 0.11 + 0.05 * Math.max(0, -Math.sin(eye[4])) + 0.12 * smooth(inSlide);
            at[0] = eye[0] - Math.sin(eye[3]) * off - (nx * c + nz * s);
            at[2] = eye[2] - Math.cos(eye[3]) * off - (nz * c - nx * s);
        }
        hold(at, eye, dt);
        grip.into(pose);
        sk.skin(pose, all, figure.bones);
        M4.placement(at[0], at[1], at[2], facing, 1, figure.matrix, 0);
        if (eye != null) lens(at, eye);
        leaves(changed < away() ? beforeRgb : nowRgb);
        wasYaw = yaw;
        wasPitch = pitch;
        loadsBefore = loads;
        placed = true;
    }

    /**
     * One's own arms and gun as through a longer lens than the room, or they would be drawn out of shape toward the edge of the
     * picture: everything of them goes farther from the line one looks along, {@code eye[6]} times as far, and stays as far ahead.
     */
    private void lens(double[] at, double[] eye) {
        double by = eye[6], cp = Math.cos(eye[4]), fx = Math.sin(eye[3]) * cp, fy = Math.sin(eye[4]), fz = Math.cos(eye[3]) * cp;
        for (Thing t : things) if (t.shown) wider(t.matrix, 0, eye[0], eye[1], eye[2], fx, fy, fz, by);
        double x = eye[0] - at[0], z = eye[2] - at[2];
        double ex = left(x, z), ez = ahead(x, z), lx = left(fx, fz), lz = ahead(fx, fz);
        for (int b : arms) wider(figure.bones, b * 16, ex, eye[1] - at[1], ez, lx, fy, lz, by);
    }

    /** What matrix {@code m} (from {@code o} on) puts somewhere goes {@code by} times as far from the line from (ex, ey, ez) along (fx, fy, fz). */
    private static void wider(float[] m, int o, double ex, double ey, double ez, double fx, double fy, double fz, double by) {
        for (int c = 0; c < 4; c++) {
            int i = o + c * 4;
            double x = m[i], y = m[i + 1], z = m[i + 2];
            if (c == 3) {
                x -= ex;
                y -= ey;
                z -= ez;
            }
            double along = (x * fx + y * fy + z * fz) * (1 - by);
            x = x * by + fx * along;
            y = y * by + fy * along;
            z = z * by + fz * along;
            m[i] = (float) (c == 3 ? x + ex : x);
            m[i + 1] = (float) (c == 3 ? y + ey : y);
            m[i + 2] = (float) (c == 3 ? z + ez : z);
        }
    }

    /** Which gun is in their hands: the last one, until that is put away. */
    private Gun.Kind hands() {
        return changed < away() ? before : now;
    }

    /** Something that is pushed, gives way and swings back. */
    private static final class Spring {
        double stiff = 480, dull = 30, off, goes;

        /** So that it goes about {@code by} far. */
        void push(double by) {
            goes += by * Math.sqrt(stiff) * 2.2;
        }

        void update(double dt) {
            for (int n = (int) Math.ceil(dt * 240); n > 0; n--) {
                double h = Math.min(dt, 1 / 240.0);
                goes -= (off * stiff + goes * dull) * h;
                off += goes * h;
                dt -= h;
            }
        }
    }

    private static double ramp(double v, boolean on, double step) {
        return on ? Math.min(1, v + step) : Math.max(0, v - step);
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double wrap(double a) {
        a = (a + Math.PI) % (2 * Math.PI);
        return (a < 0 ? a + 2 * Math.PI : a) - Math.PI;
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** How far they are into everything. */
    private void times(double dt) {
        double v = Math.hypot(vx, vz);
        speed = placed ? speed + (v - speed) * Math.min(1, dt * 14) : v;
        if (v > 0.3) moveYaw = Math.atan2(vx, vz);
        if (!ground && !climbing) {
            airTime += dt;
            fell = vy;
        } else {
            if (airTime > 0.1 && ground && fell < -2.5) landed = Math.min(0.20, -fell * 0.018);
            airTime = 0;
            fell = 0;
        }
        landed *= Math.exp(-dt * 7);
        if (down) crawled += dt * v * 6.5;
        kick.update(dt);
        aside.update(dt);
        sinceBefore = since;
        since += dt;
        idle += dt;
        if (dashing && inDash == 0) {
            double l = Math.max(1e-6, v);
            dashX = vx / l;
            dashZ = vz / l;
        }
        inCrouch = ramp(inCrouch, crouching || sliding, dt / 0.18);
        inAir = ramp(inAir, airTime > 0.12 || dashing || climbing, dt / 0.14);
        inSlide = ramp(inSlide, sliding, dt / 0.16);
        inDash = ramp(inDash, dashing, dashing ? dt / 0.07 : dt / 0.25);
        inClimb = ramp(inClimb, climbing, climbing ? dt / 0.10 : dt / 0.16);
        inSprint = ramp(inSprint, sprinting && speed > 4 && since > 0.25, dt / 0.18);
        inShove = ramp(inShove, shoving, shoving ? dt / 0.08 : dt / 0.20);
        inAim += (aim - inAim) * Math.min(1, dt * 22);
        inDown = ramp(inDown, down, dt / 0.30);
        inLoad = ramp(inLoad, loads >= 0, loads >= 0 ? dt / 0.14 : dt / 0.18);
        if (loads >= 0) loaded = loads;
        if (hand != shown || !placed) {
            before = placed ? now : gun;
            beforeRgb = placed ? nowRgb : rgb;
            changed = placed ? 0 : 1;
            shown = hand;
            since = sinceBefore = LONG_AGO;
            if (placed) sounds.add("change");
        }
        now = gun;
        nowRgb = rgb;
        changed = Math.min(1, changed + dt * Motion.RATE / Math.max(1, changes));
        rattles(dt);
        double small = guns.get(hands()).held.small() ? 1 : 0;
        inSmall = placed ? inSmall + (small - inSmall) * Math.min(1, dt * 14) : small;
    }

    /** After how much of a change the last gun is out of the hands. */
    private double away() {
        return Math.min(0.9, Gun.PUTS_AWAY / (double) Math.max(1, changes));
    }

    /** With a gun at the ready one stands a little across, the left foot ahead. */
    private static final double ACROSS = 0.30;
    /** The farthest the hips stay behind the eyes. */
    private static final double TWIST = Math.toRadians(78);

    /** Which way the hips face, and the legs. */
    private void face(double dt) {
        double want = facing, rate = 11, legs = 0;
        if (!placed) facing = want = wrap(yaw - ACROSS);
        if (climbing && ledge != null) {
            want = Math.atan2(ledge[3], ledge[4]);
            rate = 16;
        } else if (sliding && speed > 1) {
            want = yaw + clamp(wrap(moveYaw - yaw), -1.3, 1.3);
            rate = 14;
        } else if (speed > 0.5 && !dashing) {
            double rel = wrap(moveYaw - yaw), off = Math.abs(rel);
            back = off > Math.toRadians(back ? 84 : 100);
            double way = back ? wrap(rel + Math.PI) : rel;
            want = yaw + way * 0.6 - ACROSS * 0.5 * (1 - inSprint);
            legs = way * 0.4 + ACROSS * 0.5 * (1 - inSprint);
            turning = false;
        } else {
            double off = wrap(yaw - ACROSS - facing);
            if (Math.abs(off) > Math.toRadians(55)) turning = true;
            if (Math.abs(off) < Math.toRadians(4)) turning = false;
            if (turning || dashing) want = yaw - ACROSS;
            rate = 7;
        }
        facing = wrap(facing + wrap(want - facing) * Math.min(1, dt * rate));
        double off = wrap(yaw - facing);
        if (Math.abs(off) > TWIST && !climbing) facing = wrap(yaw - Math.signum(off) * TWIST);
        swing += (legs - swing) * Math.min(1, dt * 11);
    }

    private static final double[] SPEEDS = {1.6, Motion.RUN, Motion.SPRINT}, CREEPS = {1.35};

    /** The clips, blended into {@link #pose}. */
    private void clips(double dt) {
        double v = ground || airTime < 0.12 ? speed : 0, was = upright.phase;
        if (turning) v = Math.max(v, 1.1);
        sk.rest(pose);
        double k = smooth(inCrouch);
        // (one step for both: whoever crouches in the middle of a stride goes on with that stride)
        if (k < 1) {
            upright.play(dt, v, back, body.idle, idle, new Clip[]{body.walk, body.run, body.sprint}, SPEEDS, pose);
            low.phase = upright.phase;
        }
        if (k > 0) {
            float[] into = k < 1 ? other : pose;
            low.play(k < 1 ? 0 : dt, inSlide > 0.5 ? 0 : v, back, body.crouchIdle != null ? body.crouchIdle : body.idle, idle,
                    new Clip[]{body.crouchWalk != null ? body.crouchWalk : body.walk}, CREEPS, into);
            if (k < 1) Skeleton.blend(pose, other, (float) k, pose);
            else upright.phase = low.phase;
        }
        double now = upright.phase;
        stepped = v > 1 && ground && !sliding && (now < 0.5 != was < 0.5);
        if (inAir > 0) {
            sk.rest(other);
            if (body.jump != null && airTime < body.jump.duration * 0.5 && !climbing) body.jump.sample((float) (body.jump.duration * 0.28 + airTime), false, other);
            else if (body.fall != null) body.fall.sample((float) idle, true, other);
            int o = limbs.hips * Skeleton.STRIDE + 1;
            other[o] = other[o] * 0.3f + sk.restPose()[o] * 0.7f;
            Skeleton.blend(pose, other, (float) smooth(inAir), pose);
        }
    }

    // ------------------------------------------------------------------------------------------------ the body

    /** (dx, dz) in the room as the body has it: to its left and ahead. */
    private double left(double dx, double dz) {
        return dx * Math.cos(facing) - dz * Math.sin(facing);
    }

    private double ahead(double dx, double dz) {
        return dx * Math.sin(facing) + dz * Math.cos(facing);
    }

    /** What the hips do that no clip has: the slide, the dash, the climb, a hard landing. {@code own}: seen through their own eyes. */
    private void hips(boolean own) {
        double w = smooth(inDown);
        if (w > 0) {
            // on hands and knees, one knee after the other
            double[][] ankle = {limbs.at(limbs.foot[0], new double[3]), limbs.at(limbs.foot[1], new double[3])};
            double[][] was = {limbs.turn(limbs.foot[0], new double[4]), limbs.turn(limbs.foot[1], new double[4])};
            double k = length() / 0.825;
            limbs.move(limbs.hips, -limbs.x(limbs.hips) * w, (0.47 * k - limbs.y(limbs.hips)) * w, (-0.34 - limbs.z(limbs.hips)) * w);
            limbs.set(limbs.hips, Limbs.then(restTurn[limbs.hips], Limbs.about(1, 0, 0, 1.18)), w);
            for (int s = 0; s < 2; s++) {
                double side = s == LEFT ? 1 : -1, on = 0.10 * Math.sin(crawled + (s == LEFT ? 0 : Math.PI));
                leg(s, ankle[s], was[s], side * 0.13, 0.075, -0.34 - 0.40 * k + on, side * 0.12, -1, 0.42 + on, -1.35, w);
            }
        }
        w = smooth(inSlide);
        if (w > 0) {
            // sitting back on the way, one leg out ahead and the other folded under
            double[][] ankle = {limbs.at(limbs.foot[0], new double[3]), limbs.at(limbs.foot[1], new double[3])};
            double[][] was = {limbs.turn(limbs.foot[0], new double[4]), limbs.turn(limbs.foot[1], new double[4])};
            limbs.move(limbs.hips, -limbs.x(limbs.hips) * w, (0.205 - limbs.y(limbs.hips)) * w, (-0.10 - limbs.z(limbs.hips)) * w);
            limbs.set(limbs.hips, Limbs.then(restTurn[limbs.hips], Limbs.about(1, 0, 0, own ? -1.02 : -0.80)), w);
            double k = length() / 0.825;
            leg(LEFT, ankle[LEFT], was[LEFT], 0.12, 0.115, 0.74 * k - 0.05, 0.10, 1, 0.1, 0.75, w);
            leg(RIGHT, ankle[RIGHT], was[RIGHT], -0.15, 0.10, 0.30 * k, -0.35, 1, 0.25, 0.10, w);
        }
        w = smooth(inDash);
        if (w > 0) {
            // thrown into the way it goes, legs trailing
            double dx = left(dashX, dashZ), dz = ahead(dashX, dashZ);
            limbs.turn(limbs.hips, dz, 0, -dx, 0.42 * w);
            for (int s = 0; s < 2; s++) limbs.turn(limbs.thigh[s], dz, 0, -dx, (s == LEFT ? 0.10 : 0.45) * w);
            for (int s = 0; s < 2; s++) limbs.turn(limbs.shin[s], 1, 0, 0, (s == LEFT ? 0.35 : 0.5) * w);
        }
        w = smooth(inClimb);
        if (w > 0 && ledge != null) {
            // bent over the edge as soon as the shoulders are above it; the right foot onto it, and the left one once the body is over
            double[] e = edge(0, 0.10);
            double up = clamp((0.80 - e[1]) / 0.35, 0, 1), over = clamp((0.20 - e[2]) / 0.22, 0, 1);
            limbs.turn(limbs.hips, 1, 0, 0, (0.12 + 0.55 * smooth(clamp((1.35 - e[1]) / 0.6, 0, 1)) * (1 - smooth(over))) * w);
            for (int s = 0; s < 2; s++) {
                double k = w * smooth(s == RIGHT ? up : over);
                double[] a = limbs.at(limbs.foot[s], new double[3]);
                leg(s, a, limbs.turn(limbs.foot[s], new double[4]), s == RIGHT ? -0.13 : 0.10, e[1] + 0.10, e[2] + (s == RIGHT ? 0.05 : 0), s == RIGHT ? -0.3 : 0.2, 0.7, 1, 0, k);
            }
        }
        if (landed > 0.005) limbs.move(limbs.hips, 0, -landed, -landed * 0.3);
    }

    /** How long a leg is. */
    private double length() {
        return limbs.length(limbs.thigh[0], limbs.shin[0], limbs.foot[0]);
    }

    /**
     * Leg {@code s} from where its ankle was ({@code from}, its foot turned {@code was}) toward (x, y, z), the knee pointing the way
     * (kx, ky, kz), the toes raised by {@code toes}: {@code w} of the way.
     */
    private void leg(int s, double[] from, double[] was, double x, double y, double z, double kx, double ky, double kz, double toes, double w) {
        double[] knee = knee(s);
        limbs.step(s, from[0] + (x - from[0]) * w, from[1] + (y - from[1]) * w, from[2] + (z - from[2]) * w, knee[0] * (1 - w) + kx * w, knee[1] * (1 - w) + ky * w, knee[2] * (1 - w) + kz * w);
        double[] to = Limbs.then(restTurn[limbs.foot[s]], Limbs.about(1, 0, 0, -toes));
        limbs.set(limbs.foot[s], Limbs.between(was, to, w, new double[4]));
    }

    /** The way knee {@code s} points: out from the line between hip and ankle, and a little ahead. */
    private double[] knee(int s) {
        int h = limbs.thigh[s], k = limbs.shin[s], a = limbs.foot[s];
        return new double[]{limbs.x(k) - (limbs.x(h) + limbs.x(a)) / 2, limbs.y(k) - (limbs.y(h) + limbs.y(a)) / 2, limbs.z(k) - (limbs.z(h) + limbs.z(a)) / 2 + 0.03};
    }

    /** A place on the edge they climb, {@code aside} to the left of its middle and {@code in} beyond it, as the body has it. */
    private double[] edge(double aside, double in) {
        double dx = ledge[0] + ledge[3] * in + ledge[4] * aside - x, dz = ledge[2] + ledge[4] * in - ledge[3] * aside - z;
        return new double[]{left(dx, dz), ledge[1] - y - soles, ahead(dx, dz)};
    }

    /** The back turned to where they look, and the head. */
    private void spine(boolean own) {
        double look = wrap(yaw - facing), ready = 1 - smooth(inSprint), climb = smooth(inClimb), slide = smooth(inSlide);
        // (the right shoulder back, the butt of the gun against it; a small one is held out ahead in both hands)
        double prone = smooth(inDown), across = (0.52 - 0.40 * inSmall) * ready + 0.10 - 0.06 * inSmall;
        double twist = clamp(look - across * (1 - climb) * (1 - prone), -1.5, 1.5) * (1 - climb) * (1 - 0.7 * prone);
        double bow = (-pitch * 0.55 * (1 - climb) + 0.04 * ready + (own ? 0 : 0.20) * slide) * (1 - prone) - 0.10 * prone;
        double lx = Math.cos(look), lz = -Math.sin(look);
        for (int i = 0; i < 3; i++) {
            int b = limbs.spine[i];
            double ax = limbs.x(limbs.neck) - limbs.x(b), ay = limbs.y(limbs.neck) - limbs.y(b), az = limbs.z(limbs.neck) - limbs.z(b), l = Math.sqrt(ax * ax + ay * ay + az * az);
            limbs.turn(b, ax / l, ay / l, az / l, twist * (i == 0 ? 0.26 : 0.37));
            limbs.turn(b, lx, 0, lz, bow / 3);
        }
        double[] to = Limbs.then(Limbs.about(1, 0, 0, -pitch * 0.9), Limbs.about(0, 1, 0, clamp(look, -1.4, 1.4)));
        limbs.set(limbs.neck, Limbs.then(restTurn[limbs.neck], to), 0.5);
        limbs.set(limbs.head, Limbs.then(restTurn[limbs.head], to));
    }

    /** Feet on the ground that is there, however it lies. */
    private void feet(double dt) {
        double on = (1 - smooth(inAir)) * (1 - smooth(inSlide)) * (1 - smooth(inDown));
        for (int s = 0; s < 2; s++) {
            double h = 0;
            double[] n = {0, 1, 0};
            if (on > 0 && ground) {
                double ax = limbs.x(limbs.foot[s]), az = limbs.z(limbs.foot[s]) + 0.05, c = Math.cos(facing), sn = Math.sin(facing);
                double wx = x + ax * c + az * sn, wz = z + az * c - ax * sn;
                if (world.rays.hit((float) wx, (float) (y + 0.6), (float) wz, 0, -1, 0, 1.2f, hit)) {
                    h = clamp(y + 0.6 - hit.t - y, -0.5, 0.5);
                    if (hit.ny > 0.5) n = new double[]{left(hit.nx, hit.nz), hit.ny, ahead(hit.nx, hit.nz)};
                }
            }
            double k = placed ? Math.min(1, dt * 16) : 1;
            under[s] += (h - under[s]) * k;
            for (int i = 0; i < 3; i++) slope[s][i] += (n[i] - slope[s][i]) * k;
        }
        double sink = Math.min(0, Math.min(under[0], under[1])) * on, apart = on * (1 - smooth(inCrouch)) * smooth(clamp(1 - speed / 1.2, 0, 1)) * (turning ? 0.4 : 1);
        if (on <= 0 || Math.abs(under[0]) + Math.abs(under[1]) < 0.004 && landed < 0.005 && apart < 0.01) return;
        double[][] ankle = new double[2][], was = new double[2][], knees = new double[2][];
        for (int s = 0; s < 2; s++) {
            ankle[s] = limbs.at(limbs.foot[s], new double[3]);
            was[s] = limbs.turn(limbs.foot[s], new double[4]);
            knees[s] = knee(s);
        }
        limbs.move(limbs.hips, 0, sink - 0.022 * apart, 0);
        for (int s = 0; s < 2; s++) {
            // (a foot that is up in the air is not on the slope yet)
            double down = clamp(1 - (ankle[s][1] - 0.10) / 0.16, 0, 1) * on, side = s == LEFT ? 1 : -1;
            limbs.step(s, ankle[s][0] + side * 0.055 * apart, ankle[s][1] + under[s] * on + landed * down, ankle[s][2] + side * 0.135 * apart, knees[s][0], knees[s][1], knees[s][2]);
            double[] lies = Limbs.then(Limbs.about(0, 1, 0, (s == LEFT ? 0.12 : -0.35) * apart), Limbs.onto(0, 1, 0, slope[s][0], slope[s][1], slope[s][2]));
            limbs.set(limbs.foot[s], Limbs.between(was[s], Limbs.then(was[s], lies), down, new double[4]));
        }
    }

    // ------------------------------------------------------------------------------------------------ the gun and the hands

    /**
     * How a gun is held while its owner does this or that: how far to the right, up and ahead of the middle between the shoulders
     * (seen through one's own eyes: of the eye), then turned left, up, and over to the left about its own length. All as one
     * looks. {@code sight}: how far ahead of the eye it is when one looks over it.
     */
    private record Stance(double[] ready, double[] port, double[] down, double[] push, double[] close, double[] load, double sight) {}

    private static double[] of(double... six) {
        return six;
    }

    private static final Stance LONG = new Stance(of(0.145, -0.115, 0.215, 0, 0, 0), of(0.10, -0.250, 0.235, 1.08, 0.34, -0.25), of(0.13, -0.42, 0.16, 0.25, -1.0, 0),
            of(0.16, -0.09, 0.46, 1.36, 0.12, 0), of(0.13, -0.17, 0.10, 0.1, 0.62, 0), of(0.13, -0.175, 0.205, 0.30, 0.22, -0.62), 0.185);
    private static final Stance MY_LONG = new Stance(of(0.168, -0.198, 0.325, 0.105, 0.022, -0.03), of(0.120, -0.265, 0.300, 0.80, 0.24, -0.34), of(0.13, -0.46, 0.20, 0.3, -0.9, 0),
            of(0.165, -0.135, 0.45, 1.33, 0.08, 0), of(0.120, -0.165, 0.165, 0.08, 0.50, -0.05), of(0.110, -0.140, 0.330, 0.30, 0.25, -1.15), 0.205);
    private static final Stance SHORT = new Stance(of(0.045, -0.070, 0.440, 0, 0, 0), of(0.150, -0.240, 0.230, 0.35, 0.85, -0.10), of(0.16, -0.46, 0.14, 0.2, -1.1, 0),
            of(0.10, -0.06, 0.50, 1.10, 0.10, 0), of(0.10, -0.16, 0.20, 0.1, 0.75, 0), of(0.075, -0.130, 0.330, 0.30, 0.50, -0.50), 0.400);
    private static final Stance MY_SHORT = new Stance(of(0.085, -0.145, 0.405, 0.060, 0.022, -0.025), of(0.150, -0.265, 0.340, 0.40, 0.62, -0.16), of(0.16, -0.52, 0.22, 0.2, -1.0, 0),
            of(0.12, -0.12, 0.47, 1.10, 0.10, 0), of(0.110, -0.165, 0.250, 0.08, 0.62, -0.05), of(0.085, -0.150, 0.360, 0.32, 0.52, -0.55), 0.360);

    private static double[] toward(double[] a, double[] b, double w) {
        double[] out = new double[6];
        for (int i = 0; i < 6; i++) out[i] = a[i] + (b[i] - a[i]) * w;
        return out;
    }

    /** The gun where it is held, and both hands on it - or on the edge they climb. {@code at}: where the body stands. */
    private void hold(double[] at, double[] eye, double dt) {
        boolean own = eye != null;
        double look = wrap((own ? eye[3] : yaw) - facing), up = own ? eye[4] : pitch;
        double[] way = Limbs.then(Limbs.about(1, 0, 0, -up), Limbs.about(0, 1, 0, look));
        double away = away();
        Gun.Kind which = hands();
        Arm a = guns.get(which);
        ShooterProps.Held g = a.held;
        Stance as = g.small() ? own ? MY_SHORT : SHORT : own ? MY_LONG : LONG;
        // from where: the middle between the shoulders, or the camera
        double[] from = new double[3], brow = new double[3];
        if (own) {
            double dx = eye[0] - at[0], dz = eye[2] - at[2];
            from[0] = left(dx, dz);
            from[1] = eye[1] - at[1];
            from[2] = ahead(dx, dz);
            System.arraycopy(from, 0, brow, 0, 3);
        } else {
            for (int i = 0; i < 3; i++) from[i] = 0;
            from[0] = (limbs.x(limbs.arm[0]) + limbs.x(limbs.arm[1])) / 2;
            from[1] = (limbs.y(limbs.arm[0]) + limbs.y(limbs.arm[1])) / 2;
            from[2] = (limbs.z(limbs.arm[0]) + limbs.z(limbs.arm[1])) / 2;
            Limbs.rotate(way, 0, 0.10, 0.07, brow);
            for (int i = 0; i < 3; i++) brow[i] += limbs.at(limbs.head, new double[3])[i];
        }
        double raised = smooth(clamp(inAim, 0, 1)) * (1 - smooth(inSprint)), stride = upright.phase * 2 * Math.PI, sway = clamp(speed / Motion.RUN, 0, 1.4) * (1 - inAir) * (1 - inSlide);
        double[] st = as.ready;
        if (own && eye[5] < 0.9) st = toward(st, as.close, smooth(clamp((0.9 - eye[5]) / 0.5, 0, 1)));
        // (the gun lags behind the steps, side to side once in two and up and down with each)
        double[] bob = {Math.cos(stride) * 0.010 * sway, Math.cos(2 * stride + 0.6) * 0.007 * sway, 0, Math.cos(stride - 0.5) * 0.012 * sway, 0, Math.cos(stride) * 0.02 * sway};
        if (own) {
            // (it comes after the eyes, rises and sinks with each breath, and is left behind as they fall)
            trailYaw = clamp(trailYaw * Math.exp(-dt * 13) + wrap(yaw - wasYaw) * 0.50, -0.11, 0.11);
            trailPitch = clamp(trailPitch * Math.exp(-dt * 13) + (pitch - wasPitch) * 0.50, -0.09, 0.09);
            floats += (clamp(-vy * 0.0045, -0.022, 0.030) * inAir - landed * 0.30 - floats) * Math.min(1, dt * 16);
            bob[0] += 0.10 * trailYaw;
            bob[1] += floats - 0.10 * trailPitch + 0.0016 * Math.sin(idle * 1.5);
            bob[3] -= trailYaw;
            bob[4] -= trailPitch - 0.0035 * Math.sin(idle * 1.5 + 0.9);
            bob[5] += 0.4 * trailYaw + 0.0030 * Math.sin(idle * 0.8);
        }
        double p = smooth(inSprint);
        if (p > 0) {
            st = toward(st, as.port, p);
            for (int i = 0; i < 6; i++) bob[i] *= 1 + 2.2 * p;
        }
        double load = smooth(inLoad);
        if (load > 0) {
            st = toward(st, as.load, load);
            // (it gives a little as each shell or the magazine goes home)
            double home = pushed(g, loaded) * load;
            bob[1] += 0.012 * home;
            bob[4] += 0.045 * home;
            bob[5] += 0.030 * home;
            if (g.small()) {
                // (a flick of the wrist throws out what is empty; and it is never quite still while it waits for the next)
                double flick = Math.exp(-Math.pow((loaded - FALLS_OUT) / 0.045, 2)) * load, waits = Math.sin(Math.PI * clamp((loaded - FALLS_OUT) / (GOES_IN - FALLS_OUT), 0, 1)) * load;
                bob[4] += 0.10 * flick - 0.05 * waits;
                bob[5] -= 0.26 * flick - 0.05 * waits;
                bob[3] += 0.05 * waits;
            }
        }
        works(a, own);
        if (!g.small() && pulled > 0) {
            // (the pump draws the muzzle up and over, and the gun back)
            bob[1] -= 0.010 * pulled;
            bob[3] += 0.045 * pulled;
            bob[4] += 0.085 * pulled;
            bob[5] -= 0.150 * pulled;
        }
        // to the eye: the sights on the line one looks along
        double[] sight = {0, -g.sight(), as.sight, 0, 0, 0};
        double[] o = place(from, way, st), eyed = place(brow, way, sight);
        for (int i = 0; i < 3; i++) o[i] += (eyed[i] - o[i]) * raised;
        st = toward(st, sight, raised);
        double calm = 1 - 0.85 * raised;
        double d = Math.max(smooth(changed < away ? changed / away : 1 - (changed - away) / (1 - away)), smooth(inDown));
        if (d > 0) {
            double[] low = as.down, l = place(from, way, low);
            for (int i = 0; i < 3; i++) o[i] += (l[i] - o[i]) * d;
            st = toward(st, low, d);
        }
        double push = smooth(inShove);
        if (push > 0) {
            double[] to = as.push, l = place(from, way, to);
            for (int i = 0; i < 3; i++) o[i] += (l[i] - o[i]) * push;
            st = toward(st, to, push);
        }
        double back = (g.small() ? 0.034 : 0.080) * kick.off;
        double[] off = Limbs.rotate(way, bob[0] * calm, (bob[1] + (g.small() ? 0.004 : 0.010) * kick.off) * calm, -back, new double[3]);
        for (int i = 0; i < 3; i++) o[i] += off[i];
        double kicks = own ? 1 - 0.6 * raised : 1, lifted = st[4] + bob[4] * calm + (g.small() ? 0.160 : 0.190) * kick.off * kicks;
        double over = st[5] + bob[5] * calm + (g.small() ? 0.05 : 0.035) * aside.off * kicks, across = st[3] + bob[3] * calm + (g.small() ? 0.030 : 0.035) * aside.off * kicks;
        double[] turned = Limbs.then(Limbs.then(Limbs.then(Limbs.about(0, 0, 1, -over), Limbs.about(1, 0, 0, -lifted)), Limbs.about(0, 1, 0, across)), way);

        double climb = ledge == null ? 0 : smooth(inClimb);
        if (climb > 0) {
            // on the back, as long as both hands are needed
            int chest = limbs.spine[2];
            double[] now = limbs.turn(chest, new double[4]), rest = restTurn[chest].clone();
            for (int i = 0; i < 3; i++) rest[i] = -rest[i];
            double[] since = Limbs.then(rest, now), c = Limbs.rotate(since, -0.06, 0.02, -0.20, new double[3]);
            double[] lies = Limbs.turn(new double[]{0, 0, -1}, new double[]{-0.89, -0.456, 0}, new double[]{-0.456, 0.89, 0}, new double[4]);
            for (int i = 0; i < 3; i++) o[i] += (limbs.at(chest, new double[3])[i] + c[i] - o[i]) * climb;
            turned = Limbs.between(turned, Limbs.then(lies, since), climb, new double[4]);
        }

        // the hands on it
        double[] w = g.small() ? ROUND_ITS_GRIP : UNDER_ITS_PUMP;
        double[][] wrist = {Limbs.rotate(turned, g.left()[0] + w[0], g.left()[1] + w[1], g.left()[2] + w[2] - (g.small() ? 0 : g.back() * pulled), new double[3]),
                Limbs.rotate(turned, AT_ITS_GRIP[0], AT_ITS_GRIP[1], AT_ITS_GRIP[2], new double[3])};
        for (int i = 0; i < 3; i++) {
            wrist[0][i] += o[i];
            wrist[1][i] += o[i];
        }
        // (right: fingers ahead, the back of the hand outward; left: from below, fingers ahead and round to the right)
        double[][] palm = {Limbs.then(g.small() ? ROUND_IT : FROM_BELOW, turned), Limbs.then(AT_THE_GRIP, turned)};
        grip.fetches = load > 0 ? leaves(g, loaded) * load : 0;
        if (load > 0) {
            // the left hand goes to the belt and back to the gun with what it finds there
            double[] feed = Limbs.rotate(turned, 0.020 + g.feeds()[0], g.feeds()[1] - (g.magazine() == null ? 0.045 : 0.095), g.feeds()[2] - 0.040, new double[3]), belt = {0.21, own ? from[1] - 0.52 : limbs.y(limbs.hips) + 0.10, own ? from[2] + 0.10 : 0.12};
            double to = feeding(g, loaded), off2 = leaves(g, loaded) * load;
            for (int i = 0; i < 3; i++) {
                brings[i] = (belt[i] - feed[i] - o[i]) * (1 - to);
                wrist[0][i] += (feed[i] + o[i] + brings[i] - wrist[0][i]) * off2;
            }
            // (as the gun has it: so far from where it goes in)
            Limbs.rotate(new double[]{-turned[0], -turned[1], -turned[2], turned[3]}, brings[0], brings[1], brings[2], brings);
            palm[0] = Limbs.between(palm[0], Limbs.then(FROM_BELOW, turned), off2, new double[4]);
        }
        double[][] elbow = {Limbs.rotate(way, 0.45, -0.9, -0.05, new double[3]), Limbs.rotate(way, -0.62, -0.75, -0.2, new double[3])};
        if (climb > 0) {
            double[] mid = edge(0, 0);
            // as soon as the shoulders are well over the edge the hands let go of it
            double held = climb * (1 - smooth(clamp((limbs.y(limbs.arm[0]) - mid[1] - 0.45) / 0.35, 0, 1)));
            for (int s = 0; s < 2; s++) {
                double[] e = edge(s == LEFT ? 0.21 : -0.21, 0.0);
                double[] flat = Limbs.turn(new double[]{s == LEFT ? -1 : -1, 0, 0}, new double[]{0, 0.17, 0.985}, new double[]{0, 0.985, -0.17}, new double[4]);
                double[] to = {e[0], e[1] + 0.035, e[2] - 0.035};
                // (letting go, they go down to the sides until the gun is back)
                double[] free = {s == LEFT ? 0.26 : -0.26, limbs.y(limbs.hips) + 0.10, limbs.z(limbs.hips) + 0.22};
                for (int i = 0; i < 3; i++) {
                    double t = free[i] + (to[i] - free[i]) * (climb > 0 ? held / climb : 0);
                    wrist[s][i] += (t - wrist[s][i]) * climb;
                }
                palm[s] = Limbs.between(palm[s], flat, climb, new double[4]);
                elbow[s] = new double[]{(s == LEFT ? 0.6 : -0.6), -0.6, -0.5};
            }
        }
        double prone = smooth(inDown);
        if (prone > 0) {
            // both hands on the ground, one after the other
            double[] flat = Limbs.turn(new double[]{-1, 0, 0}, new double[]{0, 0.10, 0.995}, new double[]{0, 0.995, -0.10}, new double[4]);
            for (int s = 0; s < 2; s++) {
                double side = s == LEFT ? 1 : -1, step = crawled + (s == LEFT ? Math.PI : 0), ahead = 0.10 * Math.sin(step), lift = 0.05 * Math.max(0, Math.cos(step)) * clamp(speed / 0.4, 0, 1);
                double[] to = {side * 0.21, 0.055 + lift, (limbs.z(limbs.arm[0]) + limbs.z(limbs.arm[1])) / 2 + 0.10 + ahead};
                for (int i = 0; i < 3; i++) wrist[s][i] += (to[i] - wrist[s][i]) * prone;
                palm[s] = Limbs.between(palm[s], flat, prone, new double[4]);
                elbow[s] = new double[]{side * 0.7, 0.1, -0.7};
            }
        }
        for (int s = 0; s < 2; s++) arm(s, wrist[s], palm[s], elbow[s], own ? 0.45 : 0.07);
        // (down, it is out of their hands)
        show(inDown > 0.6 ? null : a, changed < away ? beforeRgb : nowRgb, at, o, turned);
        grip.climb = Math.max(climb, prone);
        grip.small = inSmall;
    }

    /** Shells a reload of a long gun is shown to take. */
    private static final int SHELLS = 3;

    /** How near the left hand is to where it puts what it fetches, 0 (at the belt) to 1, {@code t} of the way through a reload. */
    private static double feeding(ShooterProps.Held g, double t) {
        if (g.small()) return smooth(clamp((t - 0.24) / (GOES_IN - 0.25), 0, 1));
        double u = shell(t);
        return 0.5 - 0.5 * Math.cos((u - Math.floor(u)) * 2 * Math.PI);
    }

    /** How far the left hand has let go of the gun, 0 to 1, then. */
    private static double leaves(ShooterProps.Held g, double t) {
        return g.small() ? smooth(clamp(t / 0.16, 0, 1)) * (1 - smooth(clamp((t - 0.74) / 0.18, 0, 1))) : smooth(clamp(t / 0.12, 0, 1)) * (1 - smooth(clamp((t - 0.84) / 0.14, 0, 1)));
    }

    /** Where a wrist is, seen from where its palm goes: the left one on a small gun and on a long one, and the right one. */
    private static final double[] ROUND_ITS_GRIP = {0.018, -0.030, -0.055}, UNDER_ITS_PUMP = {0.048, -0.006, -0.046}, AT_ITS_GRIP = {-0.027, -0.026, -0.066};
    private static final double[] AT_THE_GRIP = Limbs.turn(new double[]{0, -1, 0}, new double[]{0, 0, 1}, new double[]{-1, 0, 0}, new double[4]);
    /** The left hand under the barrel: palm up, fingers ahead and to the right, the thumb along the left side; and round the right one, on a small gun. */
    private static final double[] FROM_BELOW = palm(new double[]{-0.70, -0.12, 0.71}, new double[]{0.17, -0.985, 0}), ROUND_IT = palm(new double[]{-0.62, -0.10, 0.78}, new double[]{0.74, -0.42, 0.52});

    /** A hand whose fingers point along {@code y}, and the back of it along {@code z}. */
    private static double[] palm(double[] y, double[] z) {
        double l = Math.sqrt(y[0] * y[0] + y[1] * y[1] + y[2] * y[2]);
        for (int i = 0; i < 3; i++) y[i] /= l;
        double[] x = Limbs.cross(y[0], y[1], y[2], z[0], z[1], z[2]);
        l = Math.sqrt(x[0] * x[0] + x[1] * x[1] + x[2] * x[2]);
        for (int i = 0; i < 3; i++) x[i] /= l;
        return Limbs.turn(x, y, Limbs.cross(x[0], x[1], x[2], y[0], y[1], y[2]), new double[4]);
    }

    /** Where a gun held like {@code st} is, seen from {@code from} along {@code way}. */
    private static double[] place(double[] from, double[] way, double[] st) {
        double[] o = Limbs.rotate(way, -st[0], st[1], st[2], new double[3]);
        for (int i = 0; i < 3; i++) o[i] += from[i];
        return o;
    }

    /** A wrist put somewhere, the shoulder drawn after it by at most {@code most} where the arm is too short. */
    private void arm(int s, double[] to, double[] palm, double[] elbow, double most) {
        int a = limbs.arm[s];
        double dx = to[0] - limbs.x(a), dy = to[1] - limbs.y(a), dz = to[2] - limbs.z(a), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double over = d - limbs.length(a, limbs.fore[s], limbs.hand[s]) * 0.985;
        if (over > 0) {
            double k = Math.min(over, most) / d;
            limbs.move(limbs.shoulder[s], dx * k, dy * k, dz * k);
        }
        limbs.reach(s, to[0], to[1], to[2], elbow[0], elbow[1], elbow[2]);
        limbs.hold(s, palm, 0.55);
    }

    /** How far a gun lags behind where they look, and how far it floats or sinks as they fall and land. */
    private double trailYaw, trailPitch, floats;
    /** How far what the left hand brings is from where it goes in, as the gun has it, metres. */
    private final double[] brings = new double[3];
    /** How bright the gun shines: as bright as what is left in it, and more for a moment after each shot. */
    private double lit = 1;

    /** On the way through the reload of a small gun: when what is left in it falls out, when the hand has the next, when that is in, and when the bolt goes home. */
    private static final double FALLS_OUT = 0.10, HAS_IT = 0.28, GOES_IN = 0.61, SHUTS = 0.76;
    /** When the pump of a long gun starts back, is all the way back, and is home again, of the time from one shot to the next. */
    private static final double DRAWS = 0.20, DRAWN = 0.42, SHUT = 0.68;
    /** When a small gun throws out what it has shot, seconds after it has. */
    private static final double THROWS = 0.012;

    /** Which shell of a reload is on its way, of {@link #SHELLS}, and after the point how far. */
    private static double shell(double t) {
        return clamp((t - 0.12) / 0.72, 0, 0.9999) * SHELLS;
    }

    /** How hard what is loaded is being pushed home, 0 to 1: the gun gives a little at it. */
    private static double pushed(ShooterProps.Held g, double t) {
        double u = shell(t), off = g.small() ? (t - GOES_IN) / 0.030 : (u - Math.floor(u) - 0.52) / 0.09;
        return Math.exp(-off * off);
    }

    /** What moves on gun {@code a} just now, and how much light is in it. */
    private void works(Arm a, boolean own) {
        boolean loading = loads >= 0;
        if (!loading) dry = full <= 0;
        else if (loads > SHUTS) dry = false;
        double left = own ? 0.28 + 0.72 * full : 1;
        if (a.held.small()) {
            // the bolt is back at once and throws the raven's head back with it; both are home again before one has seen it. After the last shot they stay
            pulled = dry || since < 0.022 ? 1 : 1 - smooth(clamp((since - 0.022) / 0.055, 0, 1));
            a.tips = -0.85 * smooth(Math.min(1, pulled * 1.2));
            if (loading && loads > FALLS_OUT) left = loads < GOES_IN ? 0.03 : 1 + 0.7 * Math.exp(-(loads - GOES_IN) * 14);
        } else {
            double u = since / Math.max(0.3, pace);
            pulled = smooth(clamp((u - DRAWS) / (DRAWN - DRAWS), 0, 1)) * (1 - smooth(clamp((u - DRAWN) / (SHUT - DRAWN), 0, 1)));
            // the skull falls with the shot, and the pump throws it back
            a.tips = u < DRAWS ? 0.72 * Math.min(1, since / 0.020) : u < DRAWN ? 0.72 - 0.95 * smooth((u - DRAWS) / (DRAWN - DRAWS)) : -0.23 * (1 - smooth(clamp((u - DRAWN) / 0.2, 0, 1)));
            // (raised to the eye it lies back, out of the way of what one looks at)
            a.tips -= 1.75 * smooth(clamp(inAim, 0, 1)) * (1 - smooth(inSprint)) * (1 - clamp(a.tips / 0.72, 0, 1));
            if (loading) left += (1 - left) * Math.floor(shell(loads) + 0.48) / SHELLS;
        }
        a.back = pulled;
        lit = left * (1 + 1.8 * Math.exp(-since * 22));
    }

    /** Gun {@code a} (null: none) at {@code o}, turned so, of this colour, on the body that stands at {@code at}; the others are not there. */
    private void show(Arm a, int rgb, double[] at, double[] o, double[] turned) {
        for (Thing t : things) t.shown = false;
        held = a;
        if (a == null) return;
        a.show(true);
        double[] q = Limbs.then(turned, Limbs.about(0, 1, 0, facing)), v = new double[3];
        double c = Math.cos(facing), s = Math.sin(facing);
        for (int i = 0; i < 3; i++) {
            Limbs.rotate(q, i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0, v);
            for (int r = 0; r < 3; r++) a.body.matrix[i * 4 + r] = (float) v[r];
        }
        a.body.matrix[12] = (float) (at[0] + o[0] * c + o[2] * s);
        a.body.matrix[13] = (float) (at[1] + o[1]);
        a.body.matrix[14] = (float) (at[2] + o[2] * c - o[0] * s);
        // what it is loaded with: loosened, gone, and the next one in the left hand until that is in
        boolean loading = loads >= 0;
        java.util.Arrays.fill(a.off, 0);
        a.full = true;
        if (loading && loads < FALLS_OUT) a.off[1] = -0.012 * smooth(loads / FALLS_OUT);
        else if (loading && loads < GOES_IN) {
            a.full = loads > HAS_IT;
            for (int i = 0; i < 3; i++) a.off[i] = brings[i];
            a.off[1] -= 0.020 * (1 - smooth(clamp((loads - GOES_IN + 0.04) / 0.04, 0, 1)));
        }
        a.dye(rgb, lit);
        // (what the hand brings is full already)
        if (loading && loads > HAS_IT && a.held.magazine() != null) a.fills(rgb, Math.max(1, lit));
        a.follow();
        Thing round = rounds.get(a.held.kind());
        double k = shell(loaded);
        k -= Math.floor(k);
        if (round == null || !loading || k < 0.10 || k > 0.56) return;
        double in = smooth(clamp((k - 0.46) / 0.10, 0, 1));
        round.shown = true;
        Arm.put(round, a.body.matrix, a.held.feeds()[0] + brings[0], a.held.feeds()[1] + brings[1] + 0.022 * in, a.held.feeds()[2] + brings[2] + 0.010 * in, 0);
        Arm.dye(round, rgb, 1);
    }

    /** The gun in their hands just now; null: none. */
    private Arm held;

    /** Once the gun is where it is seen: its mouth, its light, and what leaves it in this frame. */
    private void leaves(int rgb) {
        glow.watts = 0;
        if (held == null) return;
        ShooterProps.Held g = held.held;
        held.at(g.muzzle(), muzzle);
        double[] p = held.at(g.shines(), new double[3]);
        float[] c = held.body.dye;
        float most = Math.max(0.02f, Math.max(c[0], Math.max(c[1], c[2])));
        glow.set(p[0], p[1], p[2], new float[]{c[0] / most, c[1] / most, c[2] / most}, 0.05 * most);
        boolean loading = loads >= 0;
        if (g.round() != null && passes(sinceBefore, since, g.small() ? THROWS : DRAWN * Math.max(0.3, pace))) {
            // out to the right, up, and a little back
            held.at(g.port(), p);
            throwOut(g.round(), p, -1.5 - 0.7 * Math.random(), 1.2 + 0.7 * Math.random(), -0.5 * Math.random(), g.small() ? Gun.BASIC.rgb() : rgb);
        }
        if (g.magazine() != null && loading && passes(loadsBefore, loads, FALLS_OUT)) throwOut(g.magazine(), held.at(g.feeds(), p), 0.10, -0.6, 0.05, rgb);
    }

    /** In its sounds the clack comes so long after they begin, seconds: they begin so long before it is seen. */
    private static final double ARRIVES = 0.09;

    /** What the gun is heard to do in these {@code dt} seconds. */
    private void rattles(double dt) {
        soonBefore = soon;
        soon = loads < 0 ? -1 : Math.max(soon, loads + (loadsBefore < 0 ? 0 : Math.max(0, loads - loadsBefore) / dt * ARRIVES));
        if (guns.get(now).held.small()) {
            if (passes(soonBefore, soon, FALLS_OUT)) sounds.add("reload");
            if (passes(soonBefore, soon, GOES_IN)) sounds.add("fills");
            if (passes(soonBefore, soon, SHUTS)) sounds.add("loaded");
            return;
        }
        for (int i = 0; i < SHELLS; i++) if (passes(soonBefore, soon, 0.12 + 0.72 * (i + 0.50) / SHELLS)) sounds.add("shell_in");
        double t = Math.max(0.3, pace);
        if (passes(sinceBefore, since, DRAWN * t - ARRIVES)) sounds.add("pump");
        if (passes(sinceBefore, since, SHUT * t - ARRIVES)) sounds.add("pump_shut");
    }

    private static boolean passes(double before, double now, double at) {
        return before < at && now >= at;
    }

    /** {@code what} leaves the gun at {@code p}, so fast to its left, up and ahead. */
    private void throwOut(Prop what, double[] p, double left, double up, double ahead, int rgb) {
        float[] m = held.body.matrix.clone();
        double[] v = {vx, vy, vz};
        for (int r = 0; r < 3; r++) {
            m[12 + r] = (float) p[r];
            v[r] += m[r] * left + m[4 + r] * up + m[8 + r] * ahead;
        }
        spent.add(new Spent(what, m, v[0], v[1], v[2], rgb));
    }

    /** Fingers: closed round a grip and under a barrel, or flat on an edge. */
    private static final class Grip {
        /**
         * How far each joint is bent, degrees: from the knuckle out, forefinger to little finger, then the thumb. The right hand on its
         * grip, the left one under a pump and round the right one; a hand laid flat; and one that holds a shell or a magazine.
         */
        private static final double[][] RIGHT_HAND = {{28, 42, 25}, {68, 82, 45}, {72, 84, 45}, {76, 84, 45}, {8, 28, 25}}, LEFT_HAND = {{16, 14, 24}, {42, 26, 44}, {64, 18, 42}, {78, 14, 24}, {0, 10, 10}},
                ROUND = {{58, 56, 30}, {62, 60, 32}, {66, 62, 34}, {70, 64, 34}, {4, 10, 10}}, OPEN = {{16, 22, 12}, {16, 22, 12}, {18, 24, 12}, {20, 26, 14}, {4, 10, 8}},
                HOLDS = {{34, 46, 30}, {46, 58, 34}, {60, 68, 38}, {68, 70, 40}, {8, 26, 26}};
        /** How far the thumbs are lifted off the side of the hand, toward what is in the palm, degrees: the same five. */
        private static final double[] LIFTS = {0, 45, 0, 0, 38};
        private static final String[] FINGERS = {"Index", "Middle", "Ring", "Pinky", "Thumb"};
        private final int[][][] bones = new int[2][5][3];
        private final float[] rest, q = new float[4];
        /** How flat the hands are, how far the left one is round a small gun, and how far it holds something it has fetched, 0 to 1. */
        double climb, small, fetches;

        Grip(Skeleton sk) {
            rest = sk.restPose();
            for (int s = 0; s < 2; s++) for (int f = 0; f < 5; f++) for (int j = 0; j < 3; j++) bones[s][f][j] = sk.bone((s == LEFT ? "Left" : "Right") + "Hand" + FINGERS[f] + (j + 1));
        }

        void into(float[] pose) {
            for (int s = 0; s < 2; s++) {
                double[][] shut = s == LEFT ? LEFT_HAND : RIGHT_HAND;
                double lift = s == LEFT ? LIFTS[1] + (LIFTS[2] - LIFTS[1]) * small : LIFTS[0];
                if (s == LEFT) lift += (LIFTS[4] - lift) * fetches;
                lift += (LIFTS[3] - lift) * climb;
                for (int f = 0; f < 5; f++) {
                    for (int j = 0; j < 3; j++) {
                        int b = bones[s][f][j];
                        if (b < 0) continue;
                        double bent = shut[f][j];
                        if (s == LEFT) {
                            bent += (ROUND[f][j] - bent) * small;
                            bent += (HOLDS[f][j] - bent) * fetches;
                        }
                        M4.axisAngle(1, 0, 0, -Math.toRadians(bent + (OPEN[f][j] - bent) * climb), q, 0);
                        M4.mulQ(rest, b * Skeleton.STRIDE + Skeleton.R, q, 0, pose, b * Skeleton.STRIDE + Skeleton.R);
                        if (f != 4 || j > 0) continue;
                        M4.axisAngle(0, 1, 0, Math.toRadians(s == LEFT ? lift : -lift), q, 0);
                        M4.mulQ(q, 0, pose, b * Skeleton.STRIDE + Skeleton.R, pose, b * Skeleton.STRIDE + Skeleton.R);
                    }
                }
            }
        }
    }
}
