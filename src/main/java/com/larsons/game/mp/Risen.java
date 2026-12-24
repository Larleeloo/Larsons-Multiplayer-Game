package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Motion;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A zombie as one sees it. How it walks, hurries, runs, strikes, throws and is thrown back are recordings of people, bent into
 * a dead man's gait in the workshop (3D-Modeling, {@code looter_shooter/risen.py}); there are three manners of it. The rest is
 * worked out on top of them: feet on the ground they stand on, a head that turns to whom it is after, the flinch of a hit,
 * hands on the edge it climbs out over, a coat that swings, and its end: it falls as it was struck, and crumbles away.
 *
 * <p>Whoever shows it fills in what it is doing ({@link #x} to {@link #edge}) and calls {@link #update} once a frame.
 */
final class Risen {

    /** What all of them share: the model, and its movements. */
    static final class Kin {
        final Model model;
        /** By manner, and in each: walking, hurrying, running. */
        final Clip[][] gaits = new Clip[3][];
        final Clip idle, strike, grab, hurl, flown;
        private final boolean[] upper;
        /** As it is where no movement says otherwise: its fingers bent into claws. */
        private final float[] stands;

        Kin(Model model) {
            this.model = model;
            for (int i = 0; i < 3; i++) {
                String m = " " + (char) ('a' + i);
                gaits[i] = new Clip[]{clip("walk" + m), clip("jog" + m), clip("run" + m)};
            }
            idle = clip("idle");
            strike = clip("strike");
            grab = clip("grab");
            hurl = clip("throw");
            flown = clip("flown");
            Skeleton sk = model.skeleton;
            upper = sk.below(sk.bone("Spine"));
            stands = sk.newPose();
            String[] fingers = {"Thumb", "Index", "Middle", "Ring", "Pinky"};
            float[] q = new float[4], own = new float[4];
            for (String side : new String[]{"Left", "Right"}) {
                for (int f = 0; f < fingers.length; f++) {
                    for (int j = 1; j <= 3; j++) {
                        int b = sk.bone(side + "Hand" + fingers[f] + j), o = b * Skeleton.STRIDE + Skeleton.R;
                        if (b < 0) continue;
                        // (no two alike, nor the two hands)
                        double bent = f == 0 ? 10 : (j == 1 ? 14 : j == 2 ? 40 : 34) + 9 * Math.sin(f * 2.3 + j + (side.equals("Left") ? 0 : 1.9));
                        M4.axisAngle(1, 0, 0, -Math.toRadians(bent), q, 0);
                        System.arraycopy(stands, o, own, 0, 4);
                        M4.mulQ(own, 0, q, 0, stands, o);
                    }
                }
            }
        }

        private Clip clip(String name) {
            Clip c = model.clips.get(name);
            if (c == null) throw new IllegalArgumentException(model.name + " has no movement called " + name);
            return c;
        }
    }

    /** How fast each manner walks, hurries and runs as it was recorded, metres a second. */
    private static final double[][] SPEEDS = {{0.77, 2.40, 3.52}, {0.36, 2.58, 3.54}, {0.77, 2.40, 3.52}};
    /** The colours its skin and its clothes are tinted with, each some of them. */
    private static final float[][] SKINS = {{1, 1, 1}, {0.86f, 0.93f, 0.88f}, {1.04f, 0.94f, 0.82f}, {0.80f, 0.80f, 0.84f}, {0.94f, 1.0f, 0.86f}};
    private static final float[][] LINENS = {{1, 1, 1}, {0.72f, 0.78f, 0.86f}, {0.92f, 0.70f, 0.58f}, {0.70f, 0.74f, 0.58f}, {0.82f, 0.80f, 0.80f}};
    private static final float[][] WOOLS = {{1, 1, 1}, {0.78f, 0.86f, 1.05f}, {1.12f, 0.88f, 0.70f}, {0.84f, 0.94f, 0.76f}, {0.70f, 0.68f, 0.70f}};
    /** Its light, as what is left of it burns away: the colour of its eyes. */
    private static final float[] EMBER = {1.0f, 0.42f, 0.08f};
    /** How long it lies there before it begins to crumble, and how long that takes, seconds. */
    private static final double LIES = 1.0, CRUMBLES = 1.5;

    // ---- what it is doing just now

    /** Its feet, and which way it faces. */
    double x, y, z, yaw;
    /** What the host says it is doing ({@link Monster#state}), and for how many ticks it has been. */
    int state;
    double ticks;
    /** Whom it is after: where their eyes are (null: nobody near). */
    double[] prey;
    /** The edge it climbs over: a place on it, and the way over it (flat, unit length); null: not known. */
    double[] edge;

    // ---- what comes of it

    final Figure figure;
    /** Whether a foot has come down since the last update, or its body on the ground (how hard, metres a second). */
    boolean stepped;
    double thud;
    /** Where the palm of its right hand is in the room: what it throws lies in it. */
    final double[] palm = new double[3];
    /** What fire, cold and lightning do to it just now. */
    final ShooterElements.Taken taken = new ShooterElements.Taken();

    private final Kin kin;
    private final Skeleton sk;
    private final Limbs limbs;
    private final Gait gait;
    private final Rags rags;
    private final Ground world;
    private final Bvh.Hit hit = new Bvh.Hit();
    private final float[] pose, other, last, all;
    private final int jaw, hair;
    private final int[] places;
    private final double[] restFoot0, restFoot1;
    private final float[] eyes = {1, 1, 1};
    private int manner;
    private double own;
    /** Which of them it is ({@link #comes}). */
    private boolean placed;
    private int was = -1;
    private double lastX, lastZ, lastYaw, vx, vz, speed, idle, bank;
    /** What it does once: the clip, how far into it, and how much of it its legs do. */
    private Clip act;
    private double acted, legs, acts;
    /** Something new begins: how far it is into that, and how long that takes, seconds. */
    private double eased = 1, eases = 1;
    /** Bent by what hit it: how far ahead and over to its left, how fast that changes. */
    private double bowed, bowing, leant, leaning;
    private double overEdge, lookYaw, lookPitch, gapes, sank;
    private final double[] under = new double[2];
    private final double[][] slope = {{0, 1, 0}, {0, 1, 0}};
    private Fall fall;
    private double[] struck;
    private double struckX, struckY, struckZ, since = 9;

    Risen(Kin kin, Ground world) {
        this.kin = kin;
        this.world = world;
        sk = kin.model.skeleton;
        limbs = new Limbs(sk);
        gait = new Gait(sk);
        pose = sk.newPose();
        other = sk.newPose();
        last = sk.newPose();
        all = new float[sk.size() * 16];
        figure = new Figure(kin.model);
        figure.middle = 0.95f;
        figure.reach = 1.75f;
        figure.ember = EMBER;
        jaw = sk.bone("jaw");
        hair = sk.bone("hair 1");
        String[] skirts = {"back left 1", "back right 1", "side left 1", "side right 1", "front left 1", "front right 1", "hair 1"};
        rags = new Rags(sk, skirts, new double[]{0.18, 0.18, 0.18, 0.18, 0.18, 0.18, 0.16}, new double[]{16, 16, 22, 22, 20, 20, 60});
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.115).off(limbs.shin[s], limbs.foot[s], 0.085);
        rags.off(limbs.hips, limbs.spine[1], 0.135);
        places = limbs.places();
        limbs.take(pose);
        System.arraycopy(kin.stands, 0, last, 0, last.length);
        restFoot0 = limbs.turn(limbs.foot[0], new double[4]);
        restFoot1 = limbs.turn(limbs.foot[1], new double[4]);
    }

    /** Another one comes: {@code seed} says how it is dressed and how it goes. */
    void comes(long seed) {
        Random n = new Random(seed * 0x9E3779B97F4A7C15L + 77);
        manner = n.nextInt(3);
        own = n.nextDouble() * 100;
        taken.anew(own);
        java.util.Arrays.fill(figure.taken, 0);
        gait.phase = n.nextDouble();
        int dress = n.nextInt(100);
        float[] skin = SKINS[n.nextInt(SKINS.length)], linen = LINENS[n.nextInt(LINENS.length)], wool = WOOLS[n.nextInt(WOOLS.length)], trousers = WOOLS[n.nextInt(WOOLS.length)];
        boolean hairy = n.nextInt(100) < 70;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Body" -> skin;
                case "Trousers" -> trousers;
                case "Coat" -> dress < 48 ? wool : null;
                case "Shirt" -> dress >= 48 && dress < 82 ? linen : null;
                case "Hair" -> hairy ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.gone = 0;
        figure.casts = true;
        fall = null;
        act = null;
        struck = null;
        since = 9;
        was = -1;
        placed = false;
        speed = bowed = bowing = leant = leaning = overEdge = gapes = sank = vx = vz = 0;
        lookYaw = lookPitch = 0;
        eased = eases = 1;
        java.util.Arrays.fill(eyes, 1);
        rags.anew();
    }

    private static final float[] ONE = {1, 1, 1};

    /** Struck at (px, py, pz) by what came along (dx, dy, dz): {@code hard}, 1 for a pistol's shot. */
    void hit(double px, double py, double pz, double dx, double dy, double dz, double hard) {
        if (struck == null || since > 0.05) {
            struck = new double[3];
            struckX = struckY = struckZ = 0;
        }
        struck[0] = px;
        struck[1] = py;
        struck[2] = pz;
        struckX += dx * hard;
        struckY += dy * hard;
        struckZ += dz * hard;
        since = 0;
        double c = Math.cos(yaw), s = Math.sin(yaw), left = dx * c - dz * s, ahead = dx * s + dz * c, high = Math.max(0, Math.min(1, (py - y - 0.6) / 0.9));
        bowing += ahead * hard * 5.2 * high;
        leaning -= left * hard * 4.2 * high;
        // (a hit beside the middle turns it a little too)
        leant += ((px - x) * c - (pz - z) * s) * ahead * hard * 0.10;
    }

    /** Whether nothing is left of it. */
    boolean gone() {
        return fall != null && fall.age > LIES + CRUMBLES;
    }

    boolean falls() {
        return fall != null;
    }

    /** Where it is in the room, from its head to its feet ({@link Limbs#PLACES}); how many places that are. */
    int places(double[][] out) {
        return Limbs.places(places, all, figure.matrix, out);
    }

    /** How far it has crumbled, 0 to 1, and where the middle of what lies there is. */
    double crumbled(double[] middle) {
        if (fall == null) return 0;
        fall.middle(middle);
        return figure.gone;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /** {@code dt} seconds on. */
    void update(double dt) {
        dt = Math.max(1e-4, Math.min(0.1, dt));
        stepped = false;
        thud = 0;
        since += dt;
        if (fall == null && state == Monster.DOWN) {
            if (!placed) {
                // (dead before anybody here saw it alive: it falls from where it stood)
                M4.placement(x, y, z, yaw, 1, figure.matrix, 0);
                System.arraycopy(kin.stands, 0, last, 0, last.length);
                kin.idle.sample((float) own, true, last);
            }
            // it is not held up any more; what struck it last throws it
            double k = since < 0.4 ? 1 : 0;
            limbs.take(last);
            fall = new Fall(limbs, figure.matrix, world.rays, vx * 0.8, 0, vz * 0.8, struck, struckX * 2.6 * k, struckY * 1.6 * k + 0.35 * k, struckZ * 2.6 * k);
        }
        if (fall != null) {
            falling(dt);
            return;
        }
        went(dt);
        begins();
        clips(dt);
        limbs.take(pose);
        bends(dt);
        double w = smooth(overEdge);
        if (w < 1) feet(dt, 1 - w);
        if (w > 0) climbs(w);
        looks(dt, 1 - w);
        if (eased < eases) {
            eased += dt;
            Skeleton.blend(last, pose, (float) smooth(clamp(eased / eases, 0, 1)), pose);
        }
        System.arraycopy(pose, 0, last, 0, pose.length);
        jaws(dt);
        sk.skin(pose, all, figure.bones);
        M4.placement(x, y + sank, z, yaw, 1, figure.matrix, 0);
        rags.update(dt, all, figure.bones, figure.matrix, y + sank);
        int h = limbs.hand[RIGHT] * 16;
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.10, all[h + 13] + all[h + 5] * 0.10, all[h + 14] + all[h + 6] * 0.10, palm);
        placed = true;
    }

    /** The pose goes over into something else: so many seconds from what it was. */
    private void eases(double seconds) {
        if (!placed) return;
        eased = 0;
        eases = seconds;
    }

    private void went(double dt) {
        if (!placed) {
            lastX = x;
            lastZ = z;
            lastYaw = yaw;
        }
        double gx = (x - lastX) / dt, gz = (z - lastZ) / dt, k = Math.min(1, dt * 10), v = Math.hypot(gx, gz);
        if (v > 9) {
            gx *= 9 / v;
            gz *= 9 / v;
        }
        vx += (gx - vx) * k;
        vz += (gz - vz) * k;
        // (its own steps are what it goes ahead by, not what it is pushed)
        double ahead = vx * Math.sin(yaw) + vz * Math.cos(yaw), aside = vx * Math.cos(yaw) - vz * Math.sin(yaw);
        speed += (Math.hypot(Math.max(0, ahead), aside * 0.7) - speed) * k;
        double turning = wrap(yaw - lastYaw) / dt;
        bank += (clamp(-turning * speed * 0.035, -0.22, 0.22) - bank) * Math.min(1, dt * 6);
        lastX = x;
        lastZ = z;
        lastYaw = yaw;
        idle += dt;
    }

    /** Something new begins? */
    private void begins() {
        if (state == was) return;
        switch (state) {
            case Monster.STRIKE -> acts((int) (own * 7 + idle) % 5 < 3 ? kin.strike : kin.grab, 0.11, 1);
            case Monster.THROW -> acts(kin.hurl, 0.14, 1);
            case Monster.FLOWN -> acts(kin.flown, 0.05, 1);
            case Monster.CLIMB, Monster.GRAVE, Monster.RISE -> act = null;
            default -> {}
        }
        if (was == Monster.CLIMB || was == Monster.GRAVE) eases(0.28);
        was = state;
    }

    private void acts(Clip c, double in, double legs) {
        act = c;
        acted = Math.max(0, ticks / Motion.RATE);
        this.legs = legs;
        eases(in);
    }

    /** The clips, blended into {@link #pose}. */
    private void clips(double dt) {
        System.arraycopy(kin.stands, 0, pose, 0, pose.length);
        double before = gait.phase;
        boolean goes = state == Monster.WALK || state == Monster.HURT || state == Monster.STRIKE;
        gait.play(dt, goes ? speed : 0, false, kin.idle, idle + own, kin.gaits[manner], SPEEDS[manner], pose);
        stepped = goes && speed > 0.4 && act == null && (before < 0.5 != gait.phase < 0.5);
        if (act != null) {
            acted += dt;
            System.arraycopy(kin.stands, 0, other, 0, other.length);
            act.sample((float) Math.min(acted, act.duration), false, other);
            // once the blow has fallen the legs go on
            boolean done = state == Monster.WALK || state == Monster.HURT;
            if (done && speed > 0.7) legs = Math.max(0, legs - dt / 0.16);
            double end = act.duration - 0.26, out = done ? smooth(clamp((acted - end) / 0.26, 0, 1)) : 0;
            Skeleton.blend(pose, other, (float) (1 - out), kin.upper, pose);
            float low = (float) ((1 - out) * smooth(legs));
            for (int b = 0; b < sk.size(); b++) {
                if (kin.upper[b]) continue;
                int o = b * Skeleton.STRIDE;
                for (int k = 0; k < 3; k++) pose[o + k] += (other[o + k] - pose[o + k]) * low;
                M4.nlerp(pose, o + Skeleton.R, other, o + Skeleton.R, low, pose, o + Skeleton.R);
            }
            if (acted >= act.duration || out >= 1) act = null;
        }
        overEdge = state == Monster.CLIMB || state == Monster.GRAVE || state == Monster.RISE ? 1 : 0;
        // (where there is no grave it comes up through the floor)
        sank = state == Monster.RISE ? -1.85 * (1 - smooth(clamp(ticks / Monster.RISES, 0, 1))) : 0;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    // ------------------------------------------------------------------------------------------------ the body

    /** What a hit does to its back, and a turn at speed. */
    private void bends(double dt) {
        // (a spring that swings once and is still again)
        double left = dt;
        while (left > 0) {
            double t = Math.min(left, 1 / 120.0);
            bowing += (-190 * bowed - 17 * bowing) * t;
            leaning += (-170 * leant - 16 * leaning) * t;
            bowed = clamp(bowed + bowing * t, -0.75, 0.75);
            leant = clamp(leant + leaning * t, -0.7, 0.7);
            left -= t;
        }
        if (Math.abs(bank) > 1e-3) limbs.turn(limbs.hips, 0, 0, 1, bank * 0.5);
        if (Math.abs(bowed) + Math.abs(leant) < 1e-3 && Math.abs(bank) < 1e-3) return;
        double[] share = {0.30, 0.40, 0.55};
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, bowed * share[i]);
            limbs.turn(limbs.spine[i], 0, 0, 1, (leant + bank * 0.3) * share[i]);
        }
        limbs.turn(limbs.neck, 1, 0, 0, -bowing * 0.020);
        // the arms fly up
        for (int s = 0; s < 2; s++) limbs.turn(limbs.arm[s], 0, 0, s == LEFT ? 1 : -1, clamp(Math.abs(bowed) * 0.55, 0, 0.5));
    }

    /** Its head turns to whom it is after. */
    private void looks(double dt, double by) {
        double toYaw = 0, toPitch = 0;
        if (prey != null) {
            double dx = prey[0] - x, dz = prey[2] - z, d = Math.hypot(dx, dz);
            toYaw = clamp(wrap(Math.atan2(dx, dz) - yaw), -0.95, 0.95);
            toPitch = clamp(Math.atan2(prey[1] - y - limbs.y(limbs.head), Math.max(0.4, d)), -0.6, 0.7);
        }
        double k = Math.min(1, dt * 5);
        lookYaw += (toYaw - lookYaw) * k;
        lookPitch += (toPitch - lookPitch) * k;
        if (prey == null || by <= 0) return;
        // from where the clip has it, most of the way to them; it goes on lolling
        double[] h = limbs.turn(limbs.head, new double[4]), face = Limbs.rotate(h, 0, 0, 1, new double[3]);
        double has = Math.atan2(face[0], face[2]), up = Math.asin(clamp(face[1], -1, 1));
        double ty = clamp(wrap(lookYaw - has), -0.8, 0.8) * 0.75 * by, tx = -clamp(lookPitch - up, -0.7, 0.7) * 0.75 * by;
        limbs.turn(limbs.neck, 0, 1, 0, ty * 0.45);
        limbs.turn(limbs.head, 0, 1, 0, ty * 0.55);
        double c = Math.cos(lookYaw), s = Math.sin(lookYaw);
        limbs.turn(limbs.neck, c, 0, -s, tx * 0.45);
        limbs.turn(limbs.head, c, 0, -s, tx * 0.55);
    }

    /** Its feet on what is under them. */
    private void feet(double dt, double on) {
        for (int s = 0; s < 2; s++) {
            double h = 0;
            double[] n = {0, 1, 0};
            double ax = limbs.x(limbs.foot[s]), az = limbs.z(limbs.foot[s]) + 0.05, c = Math.cos(yaw), sn = Math.sin(yaw);
            if (world.rays.hit((float) (x + ax * c + az * sn), (float) (y + 0.55), (float) (z + az * c - ax * sn), 0, -1, 0, 1.1f, hit)) {
                h = clamp(0.55 - hit.t, -0.5, 0.45);
                if (hit.ny > 0.5) n = new double[]{hit.nx * c - hit.nz * sn, hit.ny, hit.nx * sn + hit.nz * c};
            }
            double k = placed ? Math.min(1, dt * 14) : 1;
            under[s] += (h - under[s]) * k;
            for (int i = 0; i < 3; i++) slope[s][i] += (n[i] - slope[s][i]) * k;
        }
        double sink = Math.min(0, Math.min(under[0], under[1])) * on;
        if (Math.abs(under[0]) + Math.abs(under[1]) < 0.004) return;
        double[][] ankle = new double[2][], turned = new double[2][], knees = new double[2][];
        for (int s = 0; s < 2; s++) {
            ankle[s] = limbs.at(limbs.foot[s], new double[3]);
            turned[s] = limbs.turn(limbs.foot[s], new double[4]);
            int h = limbs.thigh[s], k = limbs.shin[s], a = limbs.foot[s];
            knees[s] = new double[]{limbs.x(k) - (limbs.x(h) + limbs.x(a)) / 2, limbs.y(k) - (limbs.y(h) + limbs.y(a)) / 2, limbs.z(k) - (limbs.z(h) + limbs.z(a)) / 2 + 0.03};
        }
        limbs.move(limbs.hips, 0, sink, 0);
        for (int s = 0; s < 2; s++) {
            double down = clamp(1 - (ankle[s][1] - 0.11) / 0.18, 0, 1) * on;
            limbs.step(s, ankle[s][0], ankle[s][1] + under[s] * on, ankle[s][2], knees[s][0], knees[s][1], knees[s][2]);
            limbs.set(limbs.foot[s], Limbs.between(turned[s], Limbs.then(turned[s], Limbs.onto(0, 1, 0, slope[s][0], slope[s][1], slope[s][2])), down, new double[4]));
        }
    }

    /**
     * Over an edge: hands on it from below, the body drawn up between them and bent over it, a foot onto it, and the other one
     * after. Where its feet are the host says; {@code w}: how much of it is that.
     */
    private void climbs(double w) {
        double c = Math.cos(yaw), s = Math.sin(yaw), ey, ez;
        if (edge != null) {
            ey = edge[1] - y;
            ez = clamp((edge[0] - x) * s + (edge[2] - z) * c, -0.9, 0.9);
        } else {
            // (out of the bare floor: hands on it ahead)
            ey = Math.max(0, -sank);
            ez = 0.34;
        }
        double up = smooth(clamp((0.86 - ey) / 0.42, 0, 1)), over = smooth(clamp((0.16 - ez) / 0.30, 0, 1));
        double[][] ankle = {limbs.at(limbs.foot[0], new double[3]), limbs.at(limbs.foot[1], new double[3])};
        double low = smooth(clamp((1.55 - ey) / 0.7, 0, 1)) * (1 - over);
        limbs.turn(limbs.hips, 1, 0, 0, (0.10 + 0.55 * low) * w);
        limbs.turn(limbs.spine[1], 1, 0, 0, 0.22 * low * w);
        // it heaves itself from side to side
        double heave = Math.sin(idle * 7.5 + own) * (1 - over) * w;
        limbs.turn(limbs.spine[0], 0, 0, 1, 0.09 * heave);
        limbs.turn(limbs.neck, 1, 0, 0, -(0.30 + 0.45 * low) * w);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1, kick = Math.sin(idle * 9 + own + (i == LEFT ? 0 : Math.PI));
            double hang = limbs.y(limbs.hips) - 0.80, k = i == RIGHT ? up : over;
            // against the side of it, feeling for a hold; then up on it
            double fx = side * 0.12, fy = hang + 0.10 + 0.09 * kick, fz = Math.min(0.10, ez - 0.16) + 0.05 * kick;
            double gx = side * (i == RIGHT ? 0.14 : 0.11), gy = Math.max(0.10, ey + 0.10), gz = Math.max(-0.05, ez + 0.16);
            double tx = fx + (gx - fx) * k, ty = fy + (gy - fy) * k + 0.16 * Math.sin(Math.PI * k), tz = fz + (gz - fz) * k;
            limbs.step(i, ankle[i][0] + (tx - ankle[i][0]) * w, ankle[i][1] + (ty - ankle[i][1]) * w, ankle[i][2] + (tz - ankle[i][2]) * w, side * 0.35, 0.35, 1);
            double[] flat = Limbs.then(i == LEFT ? restFoot0 : restFoot1, Limbs.about(1, 0, 0, 0.75 * (1 - k)));
            limbs.set(limbs.foot[i], flat, w);
        }
        // its hands stay where they took hold until it is up
        double held = w * (1 - smooth(clamp((limbs.y(limbs.arm[0]) - ey - 0.62) / 0.35, 0, 1))) * (1 - over);
        for (int i = 0; i < 2; i++) {
            double side = i == LEFT ? 1 : -1;
            double[] at = limbs.at(limbs.hand[i], new double[3]);
            double hx = side * (0.25 + 0.03 * Math.sin(own + i * 2)), hy = ey + 0.045, hz = ez + 0.09 + 0.06 * Math.sin(own * 3 + i * 5);
            limbs.reach(i, at[0] + (hx - at[0]) * held, at[1] + (hy - at[1]) * held, at[2] + (hz - at[2]) * held, side, -0.25 + 0.9 * up, -0.7);
            // palms down, the fingers over the edge
            double[] y1 = {side * -0.12, -0.10, 1}, z1 = {0, -1, 0};
            double l = Math.sqrt(y1[0] * y1[0] + y1[1] * y1[1] + 1);
            for (int k = 0; k < 3; k++) y1[k] /= l;
            double[] x1 = Limbs.cross(y1[0], y1[1], y1[2], z1[0], z1[1], z1[2]);
            double xl = Math.sqrt(x1[0] * x1[0] + x1[1] * x1[1] + x1[2] * x1[2]);
            for (int k = 0; k < 3; k++) x1[k] /= xl;
            z1 = Limbs.cross(x1[0], x1[1], x1[2], y1[0], y1[1], y1[2]);
            double[] flat = Limbs.turn(x1, y1, z1, new double[4]);
            limbs.set(limbs.hand[i], flat, held);
        }
    }

    /** Its jaw hangs, and drops farther as it strikes. */
    private void jaws(double dt) {
        double want = act == kin.strike || act == kin.grab ? 0.52 : state == Monster.FLOWN || state == Monster.HURT ? 0.42 : 0.10 + 0.07 * Math.sin(idle * 1.7 + own);
        gapes += (want - gapes) * Math.min(1, dt * 11);
        if (jaw < 0) return;
        float[] q = new float[4], r = new float[4];
        int o = jaw * Skeleton.STRIDE + Skeleton.R;
        System.arraycopy(sk.restPose(), o, r, 0, 4);
        M4.axisAngle(1, 0, 0, gapes, q, 0);
        M4.mulQ(r, 0, q, 0, pose, o);
    }

    // ------------------------------------------------------------------------------------------------ its end

    private void falling(double dt) {
        double before = fall.age;
        fall.update(dt);
        double lands = fall.lands();
        if (lands > 0.8) thud = lands;
        limbs.take(pose);
        fall.into();
        System.arraycopy(pose, 0, last, 0, pose.length);
        idle += dt;
        jaws(dt);
        sk.skin(pose, all, figure.bones);
        rags.update(dt, all, figure.bones, figure.matrix, fall.low());
        // its eyes go out, then it crumbles
        float lit = (float) clamp(1 - fall.age / 0.6, 0, 1);
        java.util.Arrays.fill(eyes, lit * lit);
        figure.gone = (float) clamp((fall.age - LIES) / CRUMBLES, 0, 1);
        if (figure.gone > 0.55) figure.casts = false;
        if (before == 0) figure.middle = 0.6f;
    }
}
