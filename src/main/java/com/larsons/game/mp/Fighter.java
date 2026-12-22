package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Figure;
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
    final Map<Gun.Kind, Thing> guns = new EnumMap<>(Gun.Kind.class);
    /** Whether a foot has come down since the last update. */
    boolean stepped;

    private final Avatar.Body body;
    private final Map<Gun.Kind, ShooterProps.Held> held;
    private final Ground world;
    private final Skeleton sk;
    private final Limbs limbs;
    private final Gait upright, low;
    private final float[] pose, other, all;
    private final double[][] restTurn;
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
    /** The kick of the last shots, 0 to 1 and more, and how it dies away. */
    private double kick;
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
        held = props.guns;
        sk = body.model.skeleton;
        limbs = new Limbs(sk);
        upright = new Gait(sk);
        low = new Gait(sk);
        pose = sk.newPose();
        other = sk.newPose();
        all = new float[sk.size() * 16];
        figure = new Figure(body.model);
        grip = new Grip(sk);
        for (Map.Entry<Gun.Kind, ShooterProps.Held> g : held.entrySet()) {
            Thing t = new Thing(g.getValue().prop());
            t.shown = false;
            guns.put(g.getKey(), t);
        }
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
        for (Thing t : guns.values()) t.shown = false;
    }

    /** They have just fired. */
    void fired() {
        kick = Math.min(2, kick + 1);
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
     * {@code dt} seconds on. {@code eye}: the camera, if they are seen through their own eyes - its place, yaw and pitch, and how
     * far ahead the nearest wall is.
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
        hold(at, eye);
        grip.into(pose);
        sk.skin(pose, all, figure.bones);
        M4.placement(at[0], at[1], at[2], facing, 1, figure.matrix, 0);
        placed = true;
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
        kick *= Math.exp(-dt * 13);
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
        inSprint = ramp(inSprint, sprinting && speed > 4 && kick < 0.05, dt / 0.18);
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
        }
        now = gun;
        nowRgb = rgb;
        changed = Math.min(1, changed + dt * Motion.RATE / Math.max(1, changes));
        double small = held.get(changed < away() ? before : now).small() ? 1 : 0;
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

    private static final Stance LONG = new Stance(of(0.145, -0.115, 0.215, 0, 0, 0), of(0.10, -0.235, 0.235, 0.95, 0.62, -0.25), of(0.13, -0.42, 0.16, 0.25, -1.0, 0),
            of(0.16, -0.09, 0.46, 1.36, 0.12, 0), of(0.13, -0.17, 0.10, 0.1, 0.62, 0), of(0.13, -0.175, 0.205, 0.30, 0.22, -0.62), 0.185);
    private static final Stance MY_LONG = new Stance(of(0.128, -0.158, 0.285, 0.015, 0.010, -0.03), of(0.085, -0.235, 0.260, 0.92, 0.40, -0.22), of(0.13, -0.46, 0.20, 0.3, -0.9, 0),
            of(0.165, -0.135, 0.45, 1.33, 0.08, 0), of(0.120, -0.165, 0.165, 0.08, 0.50, -0.05), of(0.110, -0.185, 0.315, 0.34, 0.20, -0.70), 0.205);
    private static final Stance SHORT = new Stance(of(0.045, -0.070, 0.440, 0, 0, 0), of(0.150, -0.240, 0.230, 0.35, 0.85, -0.10), of(0.16, -0.46, 0.14, 0.2, -1.1, 0),
            of(0.10, -0.06, 0.50, 1.10, 0.10, 0), of(0.10, -0.16, 0.20, 0.1, 0.75, 0), of(0.075, -0.130, 0.330, 0.30, 0.50, -0.50), 0.400);
    private static final Stance MY_SHORT = new Stance(of(0.095, -0.150, 0.420, 0.020, 0.010, -0.02), of(0.150, -0.250, 0.330, 0.38, 0.80, -0.12), of(0.16, -0.52, 0.22, 0.2, -1.0, 0),
            of(0.12, -0.12, 0.47, 1.10, 0.10, 0), of(0.110, -0.165, 0.250, 0.08, 0.62, -0.05), of(0.085, -0.150, 0.360, 0.32, 0.52, -0.55), 0.360);

    private static double[] toward(double[] a, double[] b, double w) {
        double[] out = new double[6];
        for (int i = 0; i < 6; i++) out[i] = a[i] + (b[i] - a[i]) * w;
        return out;
    }

    /** The gun where it is held, and both hands on it - or on the edge they climb. {@code at}: where the body stands. */
    private void hold(double[] at, double[] eye) {
        boolean own = eye != null;
        double look = wrap((own ? eye[3] : yaw) - facing), up = own ? eye[4] : pitch;
        double[] way = Limbs.then(Limbs.about(1, 0, 0, -up), Limbs.about(0, 1, 0, look));
        double away = away();
        Gun.Kind which = changed < away ? before : now;
        ShooterProps.Held g = held.get(which);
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
        double p = smooth(inSprint);
        if (p > 0) {
            st = toward(st, as.port, p);
            for (int i = 0; i < 6; i++) bob[i] *= 1 + 2.2 * p;
        }
        double load = smooth(inLoad);
        if (load > 0) {
            st = toward(st, as.load, load);
            // (it gives a little as each shell or the magazine goes home)
            double home = Math.max(0, Math.sin(feeding(g, loaded) * Math.PI) - 0.75) * 4 * load;
            bob[1] += 0.010 * home;
            bob[4] += 0.05 * home;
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
        double kicks = g.small() ? 1 : 2.6;
        double[] off = Limbs.rotate(way, bob[0] * calm, bob[1] * calm, -0.016 * kick * (0.6 + kicks * 0.4), new double[3]);
        for (int i = 0; i < 3; i++) o[i] += off[i];
        double lifted = st[4] + bob[4] * calm + (g.small() ? 0.075 : 0.034) * kick * (own ? 1 - 0.6 * raised : 1);
        double[] turned = Limbs.then(Limbs.then(Limbs.then(Limbs.about(0, 0, 1, -(st[5] + bob[5] * calm)), Limbs.about(1, 0, 0, -lifted)), Limbs.about(0, 1, 0, st[3] + bob[3] * calm)), way);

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
        // (down, it is out of their hands)
        show(inDown > 0.6 ? null : which, changed < away ? beforeRgb : nowRgb, at, o, turned);

        // the hands on it
        double[][] wrist = {g.small() ? Limbs.rotate(turned, g.left()[0] + 0.018, g.left()[1] - 0.030, g.left()[2] - 0.055, new double[3])
                : Limbs.rotate(turned, 0.022, g.left()[1] - 0.030, g.left()[2] - 0.045, new double[3]), Limbs.rotate(turned, -0.027, -0.026, -0.066, new double[3])};
        for (int i = 0; i < 3; i++) {
            wrist[0][i] += o[i];
            wrist[1][i] += o[i];
        }
        // (right: fingers ahead, the back of the hand outward; left: from below, fingers ahead and round to the right)
        double[][] palm = {Limbs.then(g.small() ? ROUND_IT : FROM_BELOW, turned), Limbs.then(AT_THE_GRIP, turned)};
        if (load > 0) {
            // the left hand goes to the belt and back to the gun with what it finds there
            double[] feed = Limbs.rotate(turned, 0.020 + g.feeds()[0], g.feeds()[1] - 0.045, g.feeds()[2] - 0.040, new double[3]), belt = {0.21, own ? from[1] - 0.52 : limbs.y(limbs.hips) + 0.10, own ? from[2] + 0.10 : 0.12};
            double to = feeding(g, loaded), off2 = leaves(g, loaded) * load;
            for (int i = 0; i < 3; i++) wrist[0][i] += (belt[i] + (feed[i] + o[i] - belt[i]) * to - wrist[0][i]) * off2;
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
        for (int s = 0; s < 2; s++) arm(s, wrist[s], palm[s], elbow[s], own ? 0.20 : 0.07);
        grip.climb = Math.max(climb, prone);
        grip.small = inSmall;
    }

    /** Shells a reload of a long gun is shown to take. */
    private static final int SHELLS = 3;

    /** How near the left hand is to where it puts what it fetches, 0 (at the belt) to 1, {@code t} of the way through a reload. */
    private static double feeding(ShooterProps.Held g, double t) {
        if (g.small()) return smooth(clamp((t - 0.34) / 0.26, 0, 1));
        double u = clamp((t - 0.12) / 0.72, 0, 0.9999) * SHELLS;
        return 0.5 - 0.5 * Math.cos((u - Math.floor(u)) * 2 * Math.PI);
    }

    /** How far the left hand has let go of the gun, 0 to 1, then. */
    private static double leaves(ShooterProps.Held g, double t) {
        return g.small() ? smooth(clamp(t / 0.16, 0, 1)) * (1 - smooth(clamp((t - 0.74) / 0.18, 0, 1))) : smooth(clamp(t / 0.12, 0, 1)) * (1 - smooth(clamp((t - 0.84) / 0.14, 0, 1)));
    }

    private static final double[] AT_THE_GRIP = Limbs.turn(new double[]{0, -1, 0}, new double[]{0, 0, 1}, new double[]{-1, 0, 0}, new double[4]);
    /** The left hand under the barrel: palm up, fingers ahead and to the right, the thumb along the left side; and round the right one, on a small gun. */
    private static final double[] FROM_BELOW = palm(new double[]{-0.56, 0.20, 0.80}, new double[]{0.10, -0.95, 0.30}), ROUND_IT = palm(new double[]{-0.62, -0.10, 0.78}, new double[]{0.74, -0.42, 0.52});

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

    /** Gun {@code which} (null: none) at {@code o}, turned so, of this colour, on the body that stands at {@code at}; the others are not there. */
    private void show(Gun.Kind which, int rgb, double[] at, double[] o, double[] turned) {
        double[] q = Limbs.then(turned, Limbs.about(0, 1, 0, facing)), v = new double[3];
        double c = Math.cos(facing), s = Math.sin(facing);
        for (Map.Entry<Gun.Kind, Thing> e : guns.entrySet()) {
            Thing t = e.getValue();
            t.shown = e.getKey() == which;
            if (!t.shown) continue;
            ShooterCast.dye(t, rgb);
            for (int i = 0; i < 3; i++) {
                Limbs.rotate(q, i == 0 ? 1 : 0, i == 1 ? 1 : 0, i == 2 ? 1 : 0, v);
                for (int r = 0; r < 3; r++) t.matrix[i * 4 + r] = (float) v[r];
            }
            t.matrix[12] = (float) (at[0] + o[0] * c + o[2] * s);
            t.matrix[13] = (float) (at[1] + o[1]);
            t.matrix[14] = (float) (at[2] + o[2] * c - o[0] * s);
            double[] m = held.get(which).muzzle();
            for (int r = 0; r < 3; r++) muzzle[r] = t.matrix[r] * m[0] + t.matrix[4 + r] * m[1] + t.matrix[8 + r] * m[2] + t.matrix[12 + r];
        }
    }

    /** Fingers: closed round a grip and under a barrel, or flat on an edge. */
    private static final class Grip {
        /** How far each joint is bent, degrees: from the knuckle out, forefinger to little finger, then the thumb. */
        private static final double[][] RIGHT_HAND = {{28, 42, 25}, {68, 82, 45}, {72, 84, 45}, {76, 84, 45}, {8, 28, 25}}, LEFT_HAND = {{42, 52, 30}, {48, 56, 32}, {52, 58, 34}, {56, 60, 34}, {-6, 14, 12}},
                ROUND = {{58, 56, 30}, {62, 60, 32}, {66, 62, 34}, {70, 64, 34}, {4, 10, 10}}, OPEN = {{16, 22, 12}, {16, 22, 12}, {18, 24, 12}, {20, 26, 14}, {4, 10, 8}};
        private static final String[] FINGERS = {"Index", "Middle", "Ring", "Pinky", "Thumb"};
        private final int[][][] bones = new int[2][5][3];
        private final float[] rest, q = new float[4];
        /** How flat the hands are, and how far the left one is round a small gun, 0 to 1. */
        double climb, small;

        Grip(Skeleton sk) {
            rest = sk.restPose();
            for (int s = 0; s < 2; s++) for (int f = 0; f < 5; f++) for (int j = 0; j < 3; j++) bones[s][f][j] = sk.bone((s == LEFT ? "Left" : "Right") + "Hand" + FINGERS[f] + (j + 1));
        }

        void into(float[] pose) {
            for (int s = 0; s < 2; s++) {
                double[][] shut = s == LEFT ? LEFT_HAND : RIGHT_HAND;
                for (int f = 0; f < 5; f++) {
                    for (int j = 0; j < 3; j++) {
                        int b = bones[s][f][j];
                        if (b < 0) continue;
                        double bent = s == LEFT ? shut[f][j] + (ROUND[f][j] - shut[f][j]) * small : shut[f][j];
                        M4.axisAngle(1, 0, 0, -Math.toRadians(bent + (OPEN[f][j] - bent) * climb), q, 0);
                        M4.mulQ(rest, b * Skeleton.STRIDE + Skeleton.R, q, 0, pose, b * Skeleton.STRIDE + Skeleton.R);
                    }
                }
            }
        }
    }
}
