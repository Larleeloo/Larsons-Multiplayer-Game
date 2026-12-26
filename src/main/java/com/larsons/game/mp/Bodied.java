package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Monster;

import java.util.Arrays;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A monster with a person's bones that has weight: {@link Risen} and the others on their feet, {@link Crawler} on its hands. What they all have in common is
 * here: how fast they go, the flinch of a hit, a head that turns to whom it is after, a jaw, fingers, one pose that goes over into the next, and the end of them:
 * they fall as they were struck, lie there, and crumble away.
 */
abstract class Bodied extends Creature {

    /** What all of one kind share: their model, and how they stand where nothing says otherwise. */
    static class Kin implements Creature.Kin {
        final Model model;
        private final java.util.function.BiFunction<Kin, Ground, Creature> makes;
        /** As they are where nothing says otherwise: their fingers bent into claws. */
        final float[] stands;
        /** The bones of their fingers, those of each finger one after the other: thumb first, left hand first. */
        final int[] fingers;
        /** What is above their hips. */
        final boolean[] upper;

        /** {@code claws}: how far their fingers are bent, 1: like claws. */
        Kin(Model model, double claws, java.util.function.BiFunction<Kin, Ground, Creature> makes) {
            this.model = model;
            this.makes = makes;
            Skeleton sk = model.skeleton;
            fingers = fingers(sk);
            upper = sk.below(sk.bone("Spine"));
            stands = sk.newPose();
            for (int i = 0; i < fingers.length; i++) {
                if (fingers[i] < 0) continue;
                // (no two alike, nor the two hands)
                int f = i / 3 % 5, j = i % 3 + 1;
                double bent = f == 0 ? 10 : (j == 1 ? 14 : j == 2 ? 40 : 34) + 9 * Math.sin(f * 2.3 + j + (i < 15 ? 0 : 1.9));
                bend(stands, fingers[i], 1, 0, 0, -Math.toRadians(bent * claws));
            }
        }

        static int[] fingers(Skeleton sk) {
            int[] out = new int[30];
            int n = 0;
            for (String side : new String[]{"Left", "Right"})
                for (String f : new String[]{"Thumb", "Index", "Middle", "Ring", "Pinky"}) for (int j = 1; j <= 3; j++) out[n++] = sk.bone(side + "Hand" + f + j);
            return out;
        }

        /** The bones besides a person's that this kind moves itself ({@link Limbs}). */
        String[] own() {
            return new String[0];
        }

        final Clip clip(String name) {
            Clip c = model.clips.get(name);
            if (c == null) throw new IllegalArgumentException(model.name + " has no movement called " + name);
            return c;
        }

        @Override
        public Creature another(Ground world) {
            return makes.apply(this, world);
        }

        @Override
        public Model model() {
            return model;
        }
    }

    static final float[] ONE = {1, 1, 1};

    final Skeleton sk;
    final Limbs limbs;
    final Ground world;
    final Kin of;
    private final Bvh.Hit hit = new Bvh.Hit();
    /** How it stands now, how it stood last, and where each of its bones is in its own space. */
    final float[] pose, last, all;
    private final int[] places;
    private final int jaw;
    final float[] eyes = {1, 1, 1};
    /** Which of them it is ({@link #comes}), and since when it has been here, seconds. */
    double own, time;
    boolean placed;
    int was = -1;
    private double lastX, lastZ, lastYaw;
    /** How it goes, metres a second; how fast that is ahead; and how fast it turns to its left, radians a second. */
    double vx, vz, speed, turning;
    /** Something new begins: how far it is into that, and how long that takes, seconds. */
    private double eased = 1, eases = 1;
    /** Bent by what hit it: how far ahead and over to its right, how fast that changes. */
    double bowed, bowing, leant, leaning;
    double lookYaw, lookPitch, gapes;
    /** How much lower than the host has it it is. */
    double sank;
    Down fall;
    private double[] struck;
    private double struckX, struckY, struckZ;
    double since = 9;
    /** How large it is against a man, and how thick its trunk is against his. */
    double size = 1, girth = 1;
    /** Where the middle of its head is from the joint it sits on, in the head's own axes, metres; of a person's head unless its kind says otherwise. */
    double[] crown = {0, 0.13, 0.02};
    /** How long it lies there before it begins to crumble, and how long that takes, seconds. */
    double lies = 1.0, crumbles = 1.5;
    /** The fastest its kind goes, metres a second: anything faster is a correction from the host. */
    double fastest = 9;

    Bodied(Kin kin, Ground world) {
        super(kin.model);
        this.world = world;
        of = kin;
        sk = kin.model.skeleton;
        limbs = new Limbs(sk, kin.own());
        pose = sk.newPose();
        last = sk.newPose();
        all = new float[sk.size() * 16];
        jaw = sk.bone("jaw");
        places = limbs.places();
        System.arraycopy(kin.stands, 0, last, 0, last.length);
        System.arraycopy(kin.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
    }

    /** Another one comes: what it wears, and how it goes. */
    abstract void dresses(java.util.Random n);

    @Override
    final void comes(long seed) {
        java.util.Random n = new java.util.Random(seed * 0x9E3779B97F4A7C15L + 77);
        own = n.nextDouble() * 100;
        time = 0;
        taken.anew(own);
        Arrays.fill(figure.taken, 0);
        figure.gone = 0;
        figure.casts = true;
        fall = null;
        struck = null;
        since = 9;
        was = -1;
        placed = false;
        speed = turning = bowed = bowing = leant = leaning = gapes = sank = vx = vz = lookYaw = lookPitch = 0;
        eased = eases = 1;
        Arrays.fill(eyes, 1);
        dresses(n);
    }

    @Override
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
        double c = Math.cos(yaw), s = Math.sin(yaw), left = dx * c - dz * s, ahead = dx * s + dz * c, high = flinches(py - y);
        bowing += ahead * hard * 5.2 * high;
        leaning -= left * hard * 4.2 * high;
        // (a hit beside the middle turns it a little too)
        leant += ((px - x) * c - (pz - z) * s) * ahead * hard * 0.10;
    }

    /** How much a hit so high over its feet bends it, 0 to 1. */
    double flinches(double high) {
        return Math.max(0, Math.min(1, (high - 0.6) / 0.9));
    }

    @Override
    boolean gone() {
        return fall != null && fall.age > lies + crumbles;
    }

    @Override
    boolean falls() {
        return fall != null;
    }

    @Override
    int places(double[][] out) {
        return Limbs.places(places, all, figure.matrix, out);
    }

    @Override
    double ends(double[] middle) {
        if (fall == null) return 0;
        fall.middle(middle);
        return figure.gone;
    }

    /** How it stands where nothing says otherwise. */
    void rests(float[] pose) {
        System.arraycopy(of.stands, 0, pose, 0, pose.length);
    }

    // ------------------------------------------------------------------------------------------------ a frame

    @Override
    double sunk() {
        return sank;
    }

    /** What it does this frame, as a pose ({@link #pose}, by {@link #limbs}); and {@link #sank}. */
    abstract void moves(double dt);

    /** What hangs from it swings, after it stands in its pose. {@code ground}: how high the ground is under it. */
    abstract void swings(double dt, double ground);

    /** What its kind does while it falls and lies there, on top of that ({@link #pose}). */
    void dies(double dt) {}

    /** How light its legs are, against those of a body that has some. */
    double legs() {
        return 1;
    }

    @Override
    void update(double dt) {
        dt = Math.max(1e-4, Math.min(0.1, dt));
        stepped = false;
        thud = 0;
        since += dt;
        time += dt;
        if (fall == null && state == Monster.DOWN) {
            if (!placed) {
                // (dead before anybody here saw it alive: it falls from how it would have been going there)
                state = Monster.WALK;
                lives(dt);
                state = Monster.DOWN;
            }
            drops();
        }
        if (fall == null) lives(dt);
        else falling(dt);
    }

    /** A frame of it while it holds itself up. */
    private void lives(double dt) {
        went(dt);
        springs(dt);
        moves(dt);
        if (eased < eases) {
            eased += dt;
            Skeleton.blend(last, pose, (float) smooth(eased / eases), pose);
        }
        System.arraycopy(pose, 0, last, 0, pose.length);
        opens(dt, gapes());
        sk.skin(pose, all, figure.bones);
        M4.placement(x, y + sank, z, yaw, 1, figure.matrix, 0);
        swings(dt, y + sank);
        int h = limbs.hand[RIGHT] * 16;
        Rags.room(figure.matrix, all[h + 12] + all[h + 4] * 0.10, all[h + 13] + all[h + 5] * 0.10, all[h + 14] + all[h + 6] * 0.10, palm);
        placed = true;
        was = state;
    }

    /** The pose goes over into something else: so many seconds from what it was. */
    final void eases(double seconds) {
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
        if (v > fastest) {
            gx *= fastest / v;
            gz *= fastest / v;
        }
        vx += (gx - vx) * k;
        vz += (gz - vz) * k;
        // (its own steps are what it goes ahead by, not what it is pushed)
        double ahead = vx * Math.sin(yaw) + vz * Math.cos(yaw), aside = vx * Math.cos(yaw) - vz * Math.sin(yaw);
        speed += (Math.hypot(Math.max(0, ahead), aside * 0.7) - speed) * k;
        turning += (clamp(wrap(yaw - lastYaw) / dt, -6, 6) - turning) * Math.min(1, dt * 6);
        lastX = x;
        lastZ = z;
        lastYaw = yaw;
    }

    static double smooth(double t) {
        t = clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    // ------------------------------------------------------------------------------------------------ the body

    /** What a hit does to its back: a spring that swings once and is still again. */
    private void springs(double dt) {
        for (double left = dt; left > 0; left -= 1 / 120.0) {
            double t = Math.min(left, 1 / 120.0);
            bowing += (-190 * bowed - 17 * bowing) * t;
            leaning += (-170 * leant - 16 * leaning) * t;
            bowed = clamp(bowed + bowing * t, -0.75, 0.75);
            leant = clamp(leant + leaning * t, -0.7, 0.7);
        }
    }

    /** Its head turns to whom it is after, {@code by} so much of the way from where it is; at most {@code wide} radians to each side, from {@code low} to {@code high} up. */
    final void looks(double dt, double by, double wide, double low, double high) {
        double toYaw = 0, toPitch = 0;
        if (prey != null) {
            double dx = prey[0] - x, dz = prey[2] - z, d = Math.hypot(dx, dz);
            toYaw = clamp(wrap(Math.atan2(dx, dz) - yaw), -wide, wide);
            toPitch = clamp(Math.atan2(prey[1] - y - limbs.y(limbs.head), Math.max(0.4, d)), low, high);
        }
        double k = Math.min(1, dt * 5);
        lookYaw += (toYaw - lookYaw) * k;
        lookPitch += (toPitch - lookPitch) * k;
        if (prey == null || by <= 0) return;
        // from where it has it, most of the way to them
        double[] h = limbs.turn(limbs.head, new double[4]), face = Limbs.rotate(h, 0, 0, 1, new double[3]);
        double has = Math.atan2(face[0], face[2]), up = Math.asin(clamp(face[1], -1, 1));
        double ty = clamp(wrap(lookYaw - has), -0.8, 0.8) * by, tx = -clamp(lookPitch - up, -0.7, 0.7) * by;
        limbs.turn(limbs.neck, 0, 1, 0, ty * 0.45);
        limbs.turn(limbs.head, 0, 1, 0, ty * 0.55);
        double c = Math.cos(lookYaw), s = Math.sin(lookYaw);
        limbs.turn(limbs.neck, c, 0, -s, tx * 0.45);
        limbs.turn(limbs.head, c, 0, -s, tx * 0.55);
    }

    /** How high over its own ground the ground is so far to its left and ahead of it (as many metres up and down at most as {@code most}); 0 where there is none. */
    final double under(double left, double ahead, double most) {
        double c = Math.cos(yaw), s = Math.sin(yaw);
        if (!world.rays.hit((float) (x + left * c + ahead * s), (float) (y + most), (float) (z + ahead * c - left * s), 0, -1, 0, (float) (2 * most), hit)) return 0;
        way[0] = hit.nx * c - hit.nz * s;
        way[1] = hit.ny;
        way[2] = hit.nx * s + hit.nz * c;
        return most - hit.t;
    }

    /** Which way the ground faces where {@link #under} has just looked. */
    final double[] way = {0, 1, 0};

    /** A palm flat on what is under it: which way its fingers point, and which way the palm faces (neither need be of unit length). */
    static double[] flat(double fx, double fy, double fz, double px, double py, double pz) {
        double l = Math.sqrt(fx * fx + fy * fy + fz * fz);
        double[] f = {fx / l, fy / l, fz / l}, x = Limbs.cross(f[0], f[1], f[2], px, py, pz);
        l = Math.sqrt(x[0] * x[0] + x[1] * x[1] + x[2] * x[2]);
        for (int k = 0; k < 3; k++) x[k] /= l;
        return Limbs.turn(x, f, Limbs.cross(x[0], x[1], x[2], f[0], f[1], f[2]), new double[4]);
    }

    /** How far its jaw hangs just now, radians. */
    double gapes() {
        return 0.10 + 0.07 * Math.sin(time * 1.7 + own);
    }

    private void opens(double dt, double want) {
        gapes += (want - gapes) * Math.min(1, dt * 11);
        if (jaw < 0) return;
        System.arraycopy(sk.restPose(), jaw * Skeleton.STRIDE + Skeleton.R, pose, jaw * Skeleton.STRIDE + Skeleton.R, 4);
        bend(pose, jaw, 1, 0, 0, gapes);
    }

    /** Fingers bent so much more than they are where nothing says otherwise ({@code hand}: {@link Limbs#LEFT}, {@link Limbs#RIGHT}); less than 0: straighter. */
    final void grips(int hand, double more) {
        for (int i = hand * 15; i < hand * 15 + 15; i++) if (of.fingers[i] >= 0) bend(pose, of.fingers[i], 1, 0, 0, i / 3 % 5 == 0 ? -more * 0.3 : -more);
    }

    /** A bone turned about an axis of its own by so much more. */
    static void bend(float[] pose, int bone, float x, float y, float z, double radians) {
        int o = bone * Skeleton.STRIDE + Skeleton.R;
        float[] q = new float[4], had = new float[4];
        M4.axisAngle(x, y, z, radians, q, 0);
        System.arraycopy(pose, o, had, 0, 4);
        M4.mulQ(had, 0, q, 0, pose, o);
    }

    // ------------------------------------------------------------------------------------------------ its end

    /** It is not held up any more; what struck it last throws it. */
    private void drops() {
        double k = since < 0.4 ? 1 : 0;
        limbs.take(last);
        fall = downs(struck, struckX * 2.6 * k, struckY * 1.6 * k + 0.35 * k, struckZ * 2.6 * k);
        figure.middle = Math.min(figure.middle, 0.6f);
    }

    /** How it goes down: as a body does, unless its kind has a way of its own. It is struck at {@code where} (null: nowhere) with (hx, hy, hz) metres a second. */
    Down downs(double[] where, double hx, double hy, double hz) {
        return new Fall(limbs, figure.matrix, world.rays, vx * 0.8, 0, vz * 0.8, where, hx, hy, hz, legs(), size, girth, crown);
    }

    private void falling(double dt) {
        fall.update(dt);
        double lands = fall.lands();
        if (lands > 0.8) thud = lands;
        limbs.take(pose);
        fall.into();
        System.arraycopy(pose, 0, last, 0, pose.length);
        // its eyes go out, then it crumbles
        float lit = (float) clamp(1 - fall.age / 0.6, 0, 1);
        Arrays.fill(eyes, lit * lit);
        opens(dt, gapes());
        dies(dt);
        sk.skin(pose, all, figure.bones);
        swings(dt, fall.low());
        figure.gone = (float) clamp((fall.age - lies) / crumbles, 0, 1);
        if (figure.gone > 0.55) figure.casts = false;
    }
}
