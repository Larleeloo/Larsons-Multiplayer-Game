package com.larsons.game.mp;

import com.larsons.game.g3d.M4;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.Skeleton;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * A ghost as one sees it: a skeleton in a torn shroud (3D-Modeling, {@code looter_shooter/wraith.py}) that hangs in the air. No clip
 * moves it. It leans into the way it drifts and its shroud trails behind; one arm reaches for whom it is after; its cold fire
 * grows between its hands before it flings it; a hit makes it flicker; and shot down it burns up from the hem, its arms flung out.
 *
 * <p>Whoever shows it fills in what it is doing ({@link #x} to {@link #prey}) and calls {@link #update} once a frame.
 */
final class Wraith {

    /** What all of them share. */
    static final class Kin {
        final Model model;
        private final Model.Part shroud;
        /** As it is where nothing says otherwise, its fingers straight. */
        private final float[] stands;
        /** The bones of its fingers, those of each finger one after the other: thumb first, left hand first. */
        private final int[] fingers = new int[30];

        Kin(Model model) {
            this.model = model;
            shroud = model.parts.stream().filter(p -> p.name.equals("Shroud")).findFirst().orElseThrow(() -> new IllegalArgumentException(model.name + " wears no shroud"));
            Skeleton sk = model.skeleton;
            stands = sk.newPose();
            int n = 0;
            for (String side : new String[]{"Left", "Right"})
                for (String f : new String[]{"Thumb", "Index", "Middle", "Ring", "Pinky"}) for (int j = 1; j <= 3; j++) fingers[n++] = sk.bone(side + "Hand" + f + j);
        }
    }

    /** The colour it shines in, and the light it throws on what is round it. */
    static final double[] COLD = {0.30, 0.62, 1.0};
    /** What is left of it as it burns away. */
    private static final float[] EMBER = {0.55f, 0.90f, 1.25f};
    /** The rules have its bottom so high over the ground as nothing of it reaches; so far under that its own feet would be, metres. */
    private static final double UNDER = 0.41;
    /** How long it takes to burn away, and how high it goes meanwhile. */
    private static final double BURNS = 1.25, RISES = 0.55;
    /** The most chains its shroud hangs on. */
    private static final int SKIRTS = 8;

    // ---- what it is doing just now

    /** Its bottom, and which way it faces. */
    double x, y, z, yaw;
    /** What the host says it is doing ({@link Monster#state}), and for how many ticks it has been. */
    int state;
    double ticks;
    /** Whom it is after: where their eyes are (null: nobody near). */
    double[] prey;

    // ---- what comes of it

    final Figure figure;
    /** Where the light in it burns in the room, and how strong a lamp that is, watts. */
    final double[] heart = new double[3];
    double watts;
    /** What fire, cold and lightning do to it just now. */
    final ShooterElements.Taken taken = new ShooterElements.Taken();
    /** Where its fire grows between its hands, and how far it has: 0 to 1. */
    final double[] fire = new double[3];
    double grown;

    private final Kin kin;
    private final Skeleton sk;
    private final Limbs limbs;
    private final Rags rags;
    private final float[] pose, all;
    private final int[] places;
    private final float[] eyes = {1, 1, 1}, bones = {1, 1, 1};
    private final int jaw;
    private final double[][] wrist = new double[2][3], goes = new double[2][3];
    private final double[] rest = new double[2];
    private double own, time;
    private boolean placed;
    private int was = -1;
    private double lastX, lastZ, lastYaw, vx, vz, lean, bank, chases, lookYaw, lookPitch, gapes, grips = 1, thrown = 9;
    /** Bent by what hit it: how far back, over to its left and round, and how fast that changes; since when. */
    private final double[] bent = new double[3], bending = new double[3];
    private double since = 9;
    /** Since when it has been shot down (less than 0: it has not). */
    private double down = -1;

    Wraith(Kin kin) {
        this.kin = kin;
        sk = kin.model.skeleton;
        limbs = new Limbs(sk);
        pose = sk.newPose();
        all = new float[sk.size() * 16];
        jaw = sk.bone("jaw");
        figure = new Figure(kin.model);
        figure.middle = 1.05f;
        figure.reach = 1.9f;
        figure.casts = false;
        figure.ember = EMBER;
        figure.spirit = new Figure.Spirit((float) COLD[0], (float) COLD[1], (float) COLD[2], kin.shroud, 0, 1.35f, 0, 0.13f);
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) worn.add(new Figure.Worn(p, p.name.equals("Eyes") ? eyes : p.name.equals("Bones") ? bones : null, null, null));
        figure.worn = figure.seen = worn;
        String[] first = new String[SKIRTS + 3];
        double[] last = new double[first.length], stiff = new double[first.length];
        for (int i = 0; i < SKIRTS; i++) {
            first[i] = "skirt " + (i + 1) + " 1";
            last[i] = 0.185;
            stiff[i] = 5;
        }
        first[SKIRTS] = "left sleeve 1";
        first[SKIRTS + 1] = "right sleeve 1";
        first[SKIRTS + 2] = "hood 1";
        for (int i = SKIRTS; i < first.length; i++) {
            last[i] = 0.16;
            stiff[i] = i == SKIRTS + 2 ? 45 : 3;
        }
        rags = new Rags(sk, first, last, stiff);
        rags.ring(0, SKIRTS - 1, sk);
        rags.heavy = 6.5;
        rags.keeps = 0.03;
        rags.wind = 2.6;
        rags.spared = 0.5;
        taken.thin = true;
        places = limbs.places();
        // (it has no feet: its hem, all round it)
        for (int i = 0; i < 4; i++) places[Limbs.PLACES - 4 + i] = sk.bone("skirt " + (1 + i * SKIRTS / 4) + " 3");
        limbs.take(kin.stands.clone());
        for (int s = 0; s < 2; s++) rest[s] = limbs.length(limbs.arm[s], limbs.fore[s], limbs.hand[s]);
    }

    /** Another one comes: {@code seed} says how it hovers. */
    void comes(long seed) {
        own = new Random(seed * 0x9E3779B97F4A7C15L + 5).nextDouble() * 100;
        time = own;
        taken.anew(own);
        java.util.Arrays.fill(figure.taken, 0);
        placed = false;
        was = -1;
        down = -1;
        vx = vz = lean = bank = chases = lookYaw = lookPitch = gapes = grown = 0;
        grips = 1;
        thrown = since = 9;
        java.util.Arrays.fill(bent, 0);
        java.util.Arrays.fill(bending, 0);
        figure.gone = 0;
        rags.anew();
    }

    /** Struck at (px, py, pz) by what came along (dx, dy, dz): {@code hard}, 1 for a pistol's shot. */
    void hit(double px, double py, double pz, double dx, double dy, double dz, double hard) {
        double c = Math.cos(yaw), s = Math.sin(yaw), left = dx * c - dz * s, ahead = dx * s + dz * c;
        bending[0] += ahead * hard * 4.6;
        bending[1] -= left * hard * 3.6;
        bending[2] += ((px - x) * c - (pz - z) * s) * ahead * hard * 14;
        since = 0;
    }

    boolean falls() {
        return down >= 0;
    }

    /** Where it is in the room, from its head to its hem ({@link Limbs#PLACES}); how many places that are. */
    int places(double[][] out) {
        return Limbs.places(places, all, figure.matrix, out);
    }

    /** Whether nothing is left of it. */
    boolean gone() {
        return down > BURNS;
    }

    /** How far it has burnt away, 0 to 1, and where the middle of what is left of it is. */
    double burnt(double[] middle) {
        middle[0] = figure.matrix[12];
        middle[1] = figure.matrix[13] + 0.35 + 1.35 * figure.gone;
        middle[2] = figure.matrix[14];
        return figure.gone;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /** {@code dt} seconds on. */
    void update(double dt) {
        dt = Math.max(1e-4, Math.min(0.1, dt));
        time += dt;
        since += dt;
        thrown += dt;
        if (down < 0 && state == Monster.DOWN) down = 0;
        else if (down >= 0) down += dt;
        went(dt);
        System.arraycopy(kin.stands, 0, pose, 0, pose.length);
        limbs.take(pose);
        double rises = down >= 0 ? RISES * smooth(down / BURNS) : 0, u = state == Monster.RISE ? smooth(ticks / Monster.RISES) : 1;
        // (it comes up out of the floor as if out of water, and takes shape on the way)
        double sunk = -1.45 * (1 - u), bob = 0.055 * Math.sin(time * 1.7 + own) + 0.020 * Math.sin(time * 3.1 + own * 2);
        figure.gone = (float) (down >= 0 ? smooth((down - 0.10) / (BURNS - 0.15)) : 1 - smooth(u * 1.25));
        body(dt);
        arms(dt);
        looks(dt);
        fingers();
        shines(dt);
        sk.skin(pose, all, figure.bones);
        M4.placement(x, y - UNDER + bob + sunk + rises, z, yaw, 1, figure.matrix, 0);
        rags.update(dt, all, figure.bones, figure.matrix, y - UNDER - 1.0);
        int h = limbs.spine[2] * 16;
        Rags.room(figure.matrix, all[h + 12], all[h + 13] + 0.02, all[h + 14] + 0.05, heart);
        double[] a = limbs.at(limbs.hand[LEFT], new double[3]), b = limbs.at(limbs.hand[RIGHT], new double[3]);
        Rags.room(figure.matrix, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2 + 0.05, (a[2] + b[2]) / 2 + 0.11, fire);
        was = state;
        placed = true;
    }

    private void went(double dt) {
        if (!placed) {
            lastX = x;
            lastZ = z;
            lastYaw = yaw;
        }
        double gx = (x - lastX) / dt, gz = (z - lastZ) / dt, v = Math.hypot(gx, gz), k = Math.min(1, dt * 5);
        if (v > 9) {
            gx *= 9 / v;
            gz *= 9 / v;
        }
        vx += (gx - vx) * k;
        vz += (gz - vz) * k;
        double c = Math.cos(yaw), s = Math.sin(yaw), ahead = vx * s + vz * c, aside = vx * c - vz * s, turning = Math.IEEEremainder(yaw - lastYaw, 2 * Math.PI) / dt;
        double to = 0.05 + clamp(ahead * 0.095, -0.30, 0.34);
        if (state == Monster.FLOWN) to = -0.42 * (1 - smooth(ticks / Monster.FLIES));
        if (down >= 0) to = -0.30;
        lean += (to - lean) * Math.min(1, dt * (state == Monster.FLOWN ? 14 : 4));
        bank += (clamp(-aside * 0.085 - turning * 0.05, -0.32, 0.32) - bank) * Math.min(1, dt * 4);
        chases += ((state == Monster.WALK || state == Monster.HURT) && ahead > 0.8 ? dt : -dt) * 2.2;
        chases = clamp(chases, 0, 1);
        lastX = x;
        lastZ = z;
        lastYaw = yaw;
    }

    private static double smooth(double t) {
        t = clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** How far it has drawn its arms in, how far it has flung them out, while it throws and just after. */
    private double draws, flings;

    /** Its back: it leans, sways, is bent by what strikes it. */
    private void body(double dt) {
        for (double left = dt; left > 0; left -= 1 / 120.0) {
            double t = Math.min(left, 1 / 120.0);
            for (int i = 0; i < 3; i++) {
                bending[i] += (-150 * bent[i] - 13 * bending[i]) * t;
                bent[i] = clamp(bent[i] + bending[i] * t, -0.7, 0.7);
            }
        }
        boolean throws_ = state == Monster.THROW;
        if (was == Monster.THROW && !throws_ && placed) thrown = 0;
        double u = ticks / Monster.THROWS;
        draws = throws_ ? smooth(u / 0.45) * (1 - smooth((u - 0.80) / 0.20)) : 0;
        flings = throws_ ? smooth((u - 0.80) / 0.20) : 1 - smooth(thrown / 0.45);
        double strikes = state == Monster.STRIKE ? Math.sin(Math.PI * clamp(ticks / Monster.STRIKES, 0, 1)) : 0;
        double sway = 0.045 * Math.sin(time * 1.15 + own), nod = 0.035 * Math.sin(time * 1.7 + own + 0.8);
        // about the middle of it, so that its head stays where the rules have it
        double over = lean + 0.7 * bent[0] - 0.10 * draws + 0.16 * flings + 0.25 * strikes, aside = bank + 0.6 * bent[1] + sway;
        limbs.turn(limbs.hips, 1, 0, 0, over);
        limbs.turn(limbs.hips, 0, 0, 1, aside);
        limbs.turn(limbs.hips, 0, 1, 0, bent[2] * 0.6);
        limbs.move(limbs.hips, Math.sin(aside) * 0.42, 0, -Math.sin(over) * 0.42);
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 1, 0, 0, 0.055 + nod * 0.6 + 0.20 * bent[0] - 0.09 * draws + 0.10 * flings - (down >= 0 ? 0.14 * smooth(down / 0.35) : 0));
            limbs.turn(limbs.spine[i], 0, 0, 1, -0.35 * aside + 0.15 * bent[1]);
        }
        limbs.turn(limbs.neck, 1, 0, 0, -0.16 - 0.045 * bending[0] - lean * 0.55);
    }

    /** Where its hands are, and how they are held. */
    private void arms(double dt) {
        for (int s = 0; s < 2; s++) {
            double side = s == LEFT ? 1 : -1, w = time * 0.9 + own + s * 2.1;
            // adrift: hanging before it, never quite still; after somebody: one of them held out
            double[] to = goes[s];
            to[0] = side * (0.055 + 0.030 * Math.sin(w * 1.3));
            to[1] = -0.215 - 0.06 * s + 0.055 * Math.sin(w);
            to[2] = 0.335 - 0.05 * s + 0.045 * Math.sin(w * 0.8 + 1);
            towards(to, side * (-0.015 + 0.035 * Math.sin(w * 1.6)), (s == LEFT ? 0.035 : -0.155) + 0.035 * Math.sin(w * 1.4), s == LEFT ? 0.475 : 0.400, smooth(chases) * 0.92);
            // its fire between them, before its face; then flung
            towards(to, side * -0.055, 0.085, 0.345, draws);
            towards(to, side * -0.075, 0.020 - 0.10 * smooth(thrown / 0.3), 0.485, flings);
            if (state == Monster.STRIKE) {
                double u = clamp(ticks / Monster.STRIKES, 0, 1), up = smooth(u / 0.55), falls = smooth((u - 0.55) / 0.35);
                towards(to, side * (0.12 - 0.26 * falls), 0.24 - 0.50 * falls, 0.24 + 0.20 * falls, up * (1 - smooth((u - 0.9) / 0.1)));
            }
            if (state == Monster.FLOWN) towards(to, side * 0.05, 0.13, 0.45, 1 - smooth(ticks / Monster.FLIES * 1.1 - 0.1));
            if (down >= 0) towards(to, side * 0.36, 0.27, 0.10, smooth(down / 0.28));
            double k = placed ? 1 - Math.exp(-dt * (down >= 0 || state == Monster.FLOWN || flings > 0.05 ? 16 : 7)) : 1;
            for (int i = 0; i < 3; i++) wrist[s][i] += (to[i] - wrist[s][i]) * k;
            int a = limbs.arm[s];
            // (the shoulder goes along a little)
            limbs.turn(limbs.shoulder[s], 0, 1, 0, -side * clamp(wrist[s][2] - 0.25, -0.2, 0.3) * 0.7);
            limbs.turn(limbs.shoulder[s], 0, 0, 1, side * clamp(wrist[s][1] + 0.1, -0.2, 0.4) * 0.5);
            double open = Math.max(draws, down >= 0 ? 1 : 0);
            limbs.reach(s, limbs.x(a) + wrist[s][0], limbs.y(a) + wrist[s][1], limbs.z(a) + wrist[s][2], side * (0.85 - 0.3 * draws), -0.75, -0.35);
            // the hands droop from the wrists; round the fire their palms face each other
            limbs.turn(limbs.hand[s], 1, 0, 0, (0.42 + 0.10 * Math.sin(w * 1.1) - 0.30 * smooth(chases) * (s == LEFT ? 1 : 0.4)) * (1 - open) - 0.85 * draws - 0.55 * flings);
            limbs.turn(limbs.hand[s], 0, 0, 1, side * (-1.15 * draws));
        }
    }

    private static void towards(double[] at, double x, double y, double z, double by) {
        at[0] += (x - at[0]) * by;
        at[1] += (y - at[1]) * by;
        at[2] += (z - at[2]) * by;
    }

    /** Its head turns to whom it is after; its jaw drops as it throws and as it goes. */
    private void looks(double dt) {
        double toYaw = 0.25 * Math.sin(time * 0.5 + own), toPitch = -0.05;
        if (prey != null) {
            double dx = prey[0] - x, dz = prey[2] - z;
            toYaw = clamp(Math.IEEEremainder(Math.atan2(dx, dz) - yaw, 2 * Math.PI), -1.0, 1.0);
            toPitch = clamp(Math.atan2(prey[1] - (y - UNDER + limbs.y(limbs.head)), Math.max(0.5, Math.hypot(dx, dz))), -0.55, 0.6);
        }
        double k = Math.min(1, dt * 4);
        lookYaw += (toYaw - lookYaw) * k;
        lookPitch += (toPitch - lookPitch) * k;
        double by = down >= 0 ? 1 - smooth(down / 0.3) : 1;
        double[] face = Limbs.rotate(limbs.turn(limbs.head, new double[4]), 0, 0, 1, new double[3]);
        double has = Math.atan2(face[0], face[2]), up = Math.asin(clamp(face[1], -1, 1));
        double ty = clamp(Math.IEEEremainder(lookYaw - has, 2 * Math.PI), -1, 1) * 0.9 * by, tx = -clamp(lookPitch - up, -0.8, 0.8) * 0.9 * by;
        limbs.turn(limbs.neck, 0, 1, 0, ty * 0.45);
        limbs.turn(limbs.head, 0, 1, 0, ty * 0.55);
        double c = Math.cos(lookYaw), s = Math.sin(lookYaw);
        limbs.turn(limbs.neck, c, 0, -s, tx * 0.4);
        limbs.turn(limbs.head, c, 0, -s, tx * 0.6 - (down >= 0 ? 0.55 * smooth(down / 0.3) : 0));
        limbs.turn(limbs.head, s, 0, c, 0.10 * Math.sin(time * 0.7 + own * 3));
        double to = down >= 0 ? 0.42 : 0.06 + 0.04 * Math.sin(time * 1.3 + own) + 0.34 * Math.max(draws, flings) + (since < 0.25 ? 0.25 : 0);
        gapes += (to - gapes) * Math.min(1, dt * 12);
        if (jaw >= 0) bend(jaw, 1, 0, (float) gapes - 0.10f);
    }

    /** Its fingers: claws, more or less open, and the thumb hangs down with them. */
    private void fingers() {
        double to = down >= 0 ? 0.12 : draws > 0 ? 1 - 0.72 * draws : 1 - 0.80 * flings - 0.25 * chases;
        grips += (to - grips) * 0.35;
        for (int i = 0; i < kin.fingers.length; i++) {
            int b = kin.fingers[i], f = i / 3 % 5, j = i % 3;
            if (b < 0) continue;
            double bent = (f == 0 ? 0.16 : j == 0 ? 0.20 : j == 1 ? 0.62 : 0.50) + 0.13 * Math.sin(f * 2.3 + j + i / 15 * 1.9) + 0.06 * Math.sin(time * 1.9 + f * 0.9 + i / 15);
            bend(b, 1, 0, (float) (-bent * grips));
            if (f == 0 && j == 0) bend(b, 0, 1, (float) (i < 15 ? 0.9 * grips : -0.9 * grips));
        }
    }

    private final float[] q = new float[4], had = new float[4];

    /** A bone turned about its own x, or its own z, by so much more. */
    private void bend(int bone, int x, int z, float radians) {
        int o = bone * Skeleton.STRIDE + Skeleton.R;
        M4.axisAngle(x, 0, z, radians, q, 0);
        System.arraycopy(pose, o, had, 0, 4);
        M4.mulQ(had, 0, q, 0, pose, o);
    }

    /** How strongly it shines: it flares up as its fire grows, flickers when it is hit, and blazes as it goes. */
    private void shines(double dt) {
        double beat = 0.92 + 0.08 * Math.sin(time * 5.1 + own) * Math.sin(time * 2.3 + own * 2), left = 1 - figure.gone;
        double hurt = since < 0.5 ? (0.55 + 0.75 * Math.abs(Math.sin(since * 61)) * Math.exp(-since * 5)) + 0.45 * smooth(since / 0.5) : 1;
        double ends = down >= 0 ? 1 + 2.6 * Math.exp(-down * 3.2) : 1;
        double u = ticks / Monster.THROWS;
        grown = state == Monster.THROW ? smooth((u - 0.08) / 0.75) * (u < 1 ? 1 : 0) : 0;
        figure.shines = (float) (0.60 * beat * hurt * ends * (1 + 0.45 * grown));
        figure.burns = (float) (0.45 * beat * hurt * ends * (1 + 1.1 * grown));
        watts = 13 * beat * hurt * ends * left * (1 + 1.4 * grown);
        float e = (float) (hurt * (1 + 0.8 * grown) * (down >= 0 ? 1.6 : 1));
        java.util.Arrays.fill(eyes, e);
    }
}
