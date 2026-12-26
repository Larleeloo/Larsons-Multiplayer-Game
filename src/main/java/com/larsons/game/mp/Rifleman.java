package com.larsons.game.mp;

import com.larsons.game.g3d.Clip;
import com.larsons.game.g3d.Model;
import com.larsons.game.g3d.world.Figure;
import com.larsons.game.shooter.Ground;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Monster;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static com.larsons.game.mp.Limbs.LEFT;
import static com.larsons.game.mp.Limbs.RIGHT;

/**
 * The skeleton as one sees it (3D-Modeling, {@code looter_shooter/skeleton.py}): the bones of a soldier in what is left of his coat, a wide hat, an old rifle with a bayonet. It carries
 * the rifle across its breast, levels it when somebody is near, takes aim for as long as one needs to get out of the way, fires, and works the lock with its right hand. When it is beaten
 * nothing holds it together any more: every bone falls for itself ({@link Pieces}).
 */
final class Rifleman extends Walker {

    static final class Kin extends Walker.Kin {
        final Clip flown;
        final int rifle, hat;

        Kin(Model model) {
            super(model, 0.7, (kin, world) -> new Rifleman((Kin) kin, world), new String[][]{{"walk a", "jog a", "run a"}, {"walk b", "jog b", "run b"}}, SPEEDS);
            flown = clip("flown");
            rifle = model.skeleton.bone("rifle");
            hat = model.skeleton.bone("hat");
        }

        @Override
        String[] own() {
            return new String[]{"rifle", "hat"};
        }
    }

    /** How fast each manner walks, hurries and runs as it was recorded, metres a second. */
    private static final double[][] SPEEDS = {{1.23, 1.66, 2.43}, {0.83, 1.54, 2.56}};
    /** From where its right hand holds the rifle to its butt, its muzzle and the point of its bayonet, metres; and how far over that line the barrel lies. */
    private static final double BUTT = -0.34, MUZZLE = 0.78, STING = 1.17, BORE = 0.0275;
    private static final float[][] COATS = {{1, 1, 1}, {1.12f, 0.92f, 0.70f}, {0.82f, 0.94f, 0.74f}, {0.72f, 0.70f, 0.72f}};
    private static final float[][] BONES = {{1, 1, 1}, {0.88f, 0.85f, 0.80f}, {0.80f, 0.82f, 0.76f}, {1.04f, 0.98f, 0.88f}};
    private static final float[] EMBER = {0.95f, 0.30f, 0.16f};
    private static final double[] GLINT = {1.0, 0.86, 0.62};
    private static final String[] TAILS = {"coat front left 1", "coat side left 1", "coat back left 1", "coat back right 1", "coat side right 1", "coat front right 1"};

    /**
     * What it does with the rifle, by ticks: how much of it is that rather than carrying it; where its right hand holds it (to its left, up, ahead), which way it points, which way its
     * sights look; how far up it its left hand has it; how much its right hand is somewhere else, and where that is; how much of the way it points is at whom it is after; how far it leans
     * ahead, turns to its left, and rises. All of it before it as it has turned.
     */
    private static final Course SHOTS = new Course(
            new double[]{0, 0, -0.16, 1.05, 0.16, 0.16, 0.20, 0.96, 0, 1, 0, 0.26, 0, -0.10, 1.30, 0.20, 0, 0, 0, 0},
            new double[]{9, 0.75, 0.06, 1.24, 0.24, 0.10, 0.10, 0.98, 0, 1, 0, 0.24, 0, -0.10, 1.30, 0.20, 0.5, -0.02, -0.45, -0.02},
            new double[]{18, 1, 0.13, 1.385, 0.235, 0.02, 0, 1, 0, 1, 0, 0.21, 0, -0.10, 1.30, 0.20, 1, 0.05, -0.80, -0.05},
            new double[]{45, 1, 0.13, 1.385, 0.235, 0, 0, 1, 0, 1, 0, 0.21, 0, -0.10, 1.30, 0.20, 1, 0.06, -0.80, -0.05},
            new double[]{48, 1, 0.13, 1.405, 0.150, 0, 0.14, 1, 0, 1, -0.1, 0.21, 0, -0.10, 1.30, 0.20, 1, -0.10, -0.86, -0.03},
            new double[]{54, 1, 0.12, 1.360, 0.215, 0, 0.05, 1, 0, 1, 0, 0.21, 0, -0.10, 1.30, 0.20, 0.8, 0.02, -0.76, -0.04},
            new double[]{62, 1, 0.02, 1.17, 0.21, 0.14, 0.38, 0.92, -0.2, 0.9, -0.3, 0.24, 0.6, -0.14, 1.14, 0.12, 0, 0.06, -0.42, -0.02},
            new double[]{71, 1, 0, 1.15, 0.21, 0.16, 0.42, 0.90, -0.3, 0.9, -0.3, 0.24, 1, -0.24, 1.02, -0.02, 0, 0.10, -0.36, -0.02},
            new double[]{80, 1, 0, 1.15, 0.21, 0.16, 0.42, 0.90, -0.3, 0.9, -0.3, 0.24, 1, 0.01, 1.22, 0.30, 0, 0.12, -0.36, -0.02},
            new double[]{87, 1, -0.02, 1.14, 0.21, 0.16, 0.38, 0.91, -0.2, 0.9, -0.3, 0.24, 0.5, -0.02, 1.20, 0.24, 0, 0.08, -0.36, -0.01},
            new double[]{104, 0, -0.16, 1.05, 0.16, 0.16, 0.20, 0.96, 0, 1, 0, 0.26, 0, -0.10, 1.30, 0.20, 0, 0, 0, 0});
    private static final Course STABS = new Course(
            new double[]{0, 0, -0.16, 1.05, 0.16, 0.16, 0.20, 0.96, 0, 1, 0, 0.26, 0, 0, 1.3, 0.2, 0, 0, 0, 0},
            new double[]{11, 1, -0.24, 1.17, -0.02, 0.12, 0.02, 1, 0, 1, 0, 0.24, 0, 0, 1.3, 0.2, 0.6, -0.10, -0.60, -0.05},
            new double[]{20, 1, -0.25, 1.18, -0.09, 0.12, 0, 1, 0, 1, 0, 0.24, 0, 0, 1.3, 0.2, 0.8, -0.14, -0.70, -0.07},
            new double[]{26, 1, -0.05, 1.23, 0.54, 0, 0, 1, 0, 1, 0, 0.24, 0, 0, 1.3, 0.2, 0.8, 0.36, 0.05, -0.15},
            new double[]{34, 1, -0.05, 1.22, 0.55, 0, -0.03, 1, 0, 1, 0, 0.24, 0, 0, 1.3, 0.2, 0.7, 0.38, 0.05, -0.16},
            new double[]{54, 0, -0.16, 1.05, 0.16, 0.16, 0.20, 0.96, 0, 1, 0, 0.26, 0, 0, 1.3, 0.2, 0, 0, 0, 0});
    private static final int FIRES = 45, LOADS = 50, OPENS = 60, EMPTIES = 66, SHUTS = 80, STUCK = 26;
    /** Where its lock is, along it. */
    private static final double LOCK = 0.09;
    /** On its back: where its right hand would hold it, which way it points and which way its sights look, as its chest has them. */
    private static final double[][] SLUNG = {{-0.12, -0.26, -0.20}, {0.42, 0.91, 0}, {0, 0, -1}};

    private final Kin kin;
    private final Held rifle;
    private final double[] now = new double[SHOTS.wide()], muzzle = new double[3], lock = new double[3], barrel = new double[3], chest = new double[4];
    private Course does;
    private double swung, near, toYaw, toPitch;
    private boolean coat, hat, boots;
    /** What there is to be heard and seen of it in this frame. */
    private boolean thrusts, fires, opens, empties, shuts;
    private double rings, rattles;
    private Random any = new Random();

    Rifleman(Kin kin, Ground world) {
        super(kin, world);
        this.kin = kin;
        size = 1.02;
        girth = 0.9;
        figure.reach = 2.0f;
        figure.ember = EMBER;
        rifle = new Held(limbs, kin.rifle, BUTT, STING);
        double[] last = new double[TAILS.length], stiff = new double[TAILS.length];
        Arrays.fill(last, 0.27);
        Arrays.fill(stiff, 9);
        rags = new Rags(sk, TAILS, last, stiff);
        for (int s = 0; s < 2; s++) rags.off(limbs.thigh[s], limbs.shin[s], 0.075).off(limbs.shin[s], limbs.foot[s], 0.095);
        rags.off(limbs.hips, limbs.spine[1], 0.125);
        rags.ring(0, TAILS.length - 1, sk);
        lies = 1.5;
        crumbles = 1.7;
    }

    @Override
    void dresses(Random n) {
        super.dresses(n);
        any = new Random(n.nextLong());
        float[] cloth = COATS[n.nextInt(COATS.length)], bone = BONES[n.nextInt(BONES.length)];
        int what = n.nextInt(100);
        coat = what < 68;
        hat = what < 50 || what >= 68 && what < 88;
        boots = what < 88;
        List<Figure.Worn> worn = new ArrayList<>();
        for (Model.Part p : kin.model.parts) {
            float[] tint = switch (p.name) {
                case "Bones" -> bone;
                case "Feet" -> boots ? null : bone;
                case "Boots" -> boots ? ONE : null;
                case "Coat" -> coat ? cloth : null;
                case "Hat" -> hat ? ONE : null;
                case "Eyes" -> eyes;
                default -> ONE;
            };
            if (tint != null) worn.add(new Figure.Worn(p, tint, null, null));
        }
        figure.worn = figure.seen = worn;
        figure.middle = 1.0f;
        does = null;
        rifle.anew();
        near = toYaw = toPitch = 0;
        thrusts = fires = opens = empties = shuts = false;
        rings = rattles = 0;
    }

    @Override
    void begins() {
        boolean shoots = state == Monster.AIM || state == Monster.FIRE || state == Monster.LOAD;
        if (shoots && does != SHOTS || state == Monster.STRIKE) {
            does = shoots ? SHOTS : STABS;
            swung = 0;
        } else if (!shoots && state != Monster.WALK && state != Monster.HURT) {
            does = null;
            eases(0.15);
        }
        if (state == Monster.FLOWN) acts(kin.flown, 0.05, 1);
    }

    /** Where it is in what it does with the rifle. */
    private void goes(double dt) {
        thrusts = false;
        Arrays.fill(now, 0);
        if (does == null) return;
        double before = swung;
        swung = switch (state) {
            // (it may have to wait for a clear line)
            case Monster.AIM -> Math.min(ticks, FIRES - 1);
            case Monster.FIRE -> FIRES + Math.min(ticks, LOADS - FIRES);
            case Monster.LOAD -> LOADS + ticks;
            case Monster.STRIKE -> Math.max(swung, ticks);
            default -> swung + dt * 60;
        };
        does.at(swung, now);
        thrusts = does == STABS && before < STUCK && swung >= STUCK;
        fires |= does == SHOTS && before < FIRES && swung >= FIRES;
        opens |= does == SHOTS && before < OPENS && swung >= OPENS;
        empties |= does == SHOTS && before < EMPTIES && swung >= EMPTIES;
        shuts |= does == SHOTS && before < SHUTS && swung >= SHUTS;
        if (swung >= does.lasts) does = null;
    }

    @Override
    double paces() {
        return state == Monster.WALK || state == Monster.HURT || does != null ? speed : 0;
    }

    @Override
    void leans(double dt) {
        goes(dt);
        double k = Math.min(1, dt * 9), wantYaw = 0, wantPitch = 0;
        if (prey != null) {
            double dx = prey[0] - x, dz = prey[2] - z, far = Math.hypot(dx, dz);
            wantYaw = clamp(wrap(Math.atan2(dx, dz) - yaw), -0.6, 0.6);
            wantPitch = clamp(Math.atan2(prey[1] - 0.25 - y - 1.40, Math.max(0.5, far)), -0.7, 0.7);
        }
        toYaw += (wantYaw - toYaw) * k;
        toPitch += (wantPitch - toPitch) * k;
        double lean = now[16], twist = now[17], sinks = now[18];
        if (Math.abs(lean) + Math.abs(twist) + Math.abs(sinks) < 1e-4) return;
        double c = Math.cos(twist), s = Math.sin(twist);
        // (a foot goes back with its right side)
        limbs.turn(limbs.hips, 0, 1, 0, twist * 0.55);
        shifts(0, sinks, 0.30 * Math.max(0, lean));
        for (int i = 0; i < 3; i++) {
            limbs.turn(limbs.spine[i], 0, 1, 0, twist * 0.15);
            limbs.turn(limbs.spine[i], 1, 0, 0, lean * 0.28);
        }
        limbs.turn(limbs.neck, 1, 0, 0, -lean * 0.5);
        // its cheek to the stock
        limbs.turn(limbs.neck, 0, 0, 1, -0.24 * now[15] * now[0]);
    }

    @Override
    void holds(double dt) {
        double[] v = now;
        double w = v[0], wants = prey == null ? 0 : smooth((17 - Math.hypot(prey[0] - x, prey[2] - z)) / 5);
        near += (wants - near) * Math.min(1, dt * 2.2);
        // across its breast; level, when somebody is near; in one hand when it is thrown back
        limbs.turn(limbs.spine[2], chest);
        double[] at = new double[3], way = new double[3], face = new double[3], o = limbs.at(limbs.spine[2], new double[3]);
        Limbs.rotate(chest, -0.185 + 0.015 * near, -0.330 - 0.01 * near, 0.185 - 0.02 * near, at);
        Limbs.rotate(chest, 0.66 - 0.44 * near, 0.74 - 0.50 * near, 0.12 + 0.84 * near, way);
        Limbs.rotate(chest, -0.49 * (1 - near), 0.44 + 0.54 * near, -0.74 + 0.50 * near, face);
        for (int k = 0; k < 3; k++) at[k] += o[k];
        double aims = v[15], c = Math.cos(toYaw * aims), s = Math.sin(toYaw * aims), cp = Math.cos(toPitch * aims), sp = Math.sin(toPitch * aims);
        double[] to = points(v[1], v[2] - 1.40, v[3], c, s, cp, sp), points = points(v[4], v[5], v[6], c, s, cp, sp), looks = points(v[7], v[8], v[9], c, s, cp, sp);
        to[1] += 1.40;
        for (int k = 0; k < 3; k++) {
            at[k] += (to[k] - at[k]) * w;
            way[k] += (points[k] - way[k]) * w;
            face[k] += (looks[k] - face[k]) * w;
        }
        double[] hands = slings(at, way, face, SLUNG);
        double free = v[11], left = state == Monster.FLOWN ? 0 : hands[1];
        rifle.lies(at[0], at[1], at[2], way[0], way[1], way[2], face[0], face[1], face[2]);
        rifle.grip(RIGHT, 0, 1, 1.15, 0.020, -0.8, -0.6, -0.4, (1 - free) * hands[0]);
        if (free > 0) {
            // to the pouch at its belt, and to the lock with what it has found there
            double[] h = limbs.at(limbs.hand[RIGHT], new double[3]);
            limbs.reach(RIGHT, h[0] + (v[12] - h[0]) * free, h[1] + (v[13] - h[1]) * free, h[2] + (v[14] - h[2]) * free, -0.9, -0.4, -0.5);
        }
        rifle.grip(LEFT, w > 0 ? 0.30 + (v[10] - 0.30) * w : 0.30, 1, 1.15, 0.022, 0.5, -0.9, 0.1, left);
        rifle.put();
        grips(RIGHT, (0.75 - 0.35 * free) * hands[0]);
        grips(LEFT, 0.65 * left);
        rifle.on(MUZZLE, muzzle);
        rifle.on(LOCK, lock);
        double[] up = Limbs.rotate(rifle.turn, 0, 0, 1, new double[3]);
        Limbs.rotate(rifle.turn, 0, 1, 0, barrel);
        for (int k = 0; k < 3; k++) {
            muzzle[k] += up[k] * BORE;
            lock[k] += up[k] * 2 * BORE;
        }
    }

    @Override
    void carries(double dt) {
        Arrays.fill(now, 0);
        holds(dt);
    }

    /** A way as whom it aims at would have it: up or down first, then round to the side. */
    private static double[] points(double x, double y, double z, double c, double s, double cp, double sp) {
        double up = y * cp + z * sp, ahead = z * cp - y * sp;
        return new double[]{x * c + ahead * s, up, ahead * c - x * s};
    }

    @Override
    void swings(double dt, double ground) {
        super.swings(dt, ground);
        double[] p = muzzle.clone();
        Rags.room(figure.matrix, p[0], p[1], p[2], muzzle);
        System.arraycopy(lock, 0, p, 0, 3);
        Rags.room(figure.matrix, p[0], p[1], p[2], lock);
    }

    @Override
    double flinches(double high) {
        return 0.8 * super.flinches(high);
    }

    /** Its teeth chatter as it goes, and it drops its jaw when it thrusts. */
    @Override
    double gapes() {
        if (does == STABS && swung > 8 && swung < 44 || state == Monster.FLOWN) return 0.30;
        return -0.10 + 0.10 * Math.max(0, Math.sin(time * 15 + own)) * smooth(speed / 1.5) + 0.04 * Math.sin(time * 1.9 + own);
    }

    /** Nothing holds it together any more. What still has the coat on stays within that. */
    @Override
    Down downs(double[] where, double hx, double hy, double hz) {
        Pieces p = new Pieces(limbs, figure.matrix, world.rays);
        double sleeve = coat ? 0.05 : 9;
        int hips = p.piece(limbs.hips, 1.0, 0.012, new double[]{0, 0.03, -0.07}, new double[]{0.12, 0.02, 0.03}, new double[]{-0.12, 0.02, 0.03}, new double[]{0, -0.16, 0}, new double[]{0, 0.10, -0.03, -1});
        int ribs = p.piece(limbs.spine[2], 1.6, 0.014, new double[]{0, -0.16, -0.05}, new double[]{0, 0.15, -0.03}, new double[]{0.13, -0.06, 0.01}, new double[]{-0.13, -0.06, 0.01}, new double[]{0, -0.03, 0.11},
                new double[]{0, -0.22, 0.0, -1});
        p.tie(hips, 4, ribs, 5, 0.09);
        int skull = p.piece(limbs.head, 0.7, 0.010, new double[]{0, 0.02, 0.05}, new double[]{0, 0.215, 0.01}, new double[]{0, 0.12, 0.09}, new double[]{0, 0.13, -0.10}, new double[]{0.075, 0.12, 0}, new double[]{-0.075, 0.12, 0});
        if (hat) p.piece(kin.hat, 0.15, 0.008, new double[]{0, 0.11, 0}, new double[]{0, 0, 0.19}, new double[]{0.19, 0.02, 0}, new double[]{0, 0, -0.19}, new double[]{-0.19, -0.02, 0});
        double[][] shoulders = {{0.19, 0.08, 0, -1}, {-0.19, 0.08, 0, -1}};
        for (int s = 0; s < 2; s++) {
            int upper = p.limb(limbs.arm[s], limbs.fore[s], 0.4, 0.016, 0.02), fore = p.limb(limbs.fore[s], limbs.hand[s], 0.3, 0.014, 0.02);
            int hand = p.piece(limbs.hand[s], 0.25, 0.008, new double[]{0, 0, 0}, new double[]{0, 0.18, 0.02}, new double[]{0.035, 0.09, 0}, new double[]{-0.035, 0.09, 0});
            if (coat) {
                p.tie(ribs, s == LEFT ? 2 : 3, upper, 0, 0.16);
                p.tie(upper, 1, fore, 0, sleeve);
                p.tie(fore, 1, hand, 0, 0.30);
            }
            int thigh = p.limb(limbs.thigh[s], limbs.shin[s], 0.7, 0.020, 0.03), shin = p.limb(limbs.shin[s], limbs.foot[s], 0.6, boots ? 0.045 : 0.018, 0.03);
            int foot = p.piece(limbs.foot[s], 0.4, boots ? 0.030 : 0.012, new double[]{0, 0, 0}, new double[]{0, 0.14, 0}, new double[]{0.04, 0.06, 0}, new double[]{-0.04, 0.06, 0});
            if (boots) p.tie(shin, 1, foot, 0, 0.004);
        }
        p.thrown(vx * 0.8, 0.2, vz * 0.8, where, hx, hy, hz, 1.1, any);
        return p;
    }

    @Override
    void dies(double dt) {
        if (!rifle.dropped()) rifle.drop(figure.matrix, vx, 0.4, vz);
        double hard = rifle.falls(dt, world.rays, 0.02);
        if (hard > 1.2) rings = Math.min(1, hard / 5);
        // (its own weight lands as a rattle, not as a body does)
        rattles = Math.max(rattles, thud > 0.8 ? Math.min(1, thud / 4) : 0);
        thud = 0;
    }

    @Override
    void shows(ShooterCast cast, double dt) {
        if (state == Monster.AIM && fall == null && ticks > 14) {
            // a glint runs along the barrel before it fires
            double u = clamp((ticks - 14) / (FIRES - 14.0), 0, 1), k = 0.35 + 1.5 * u * u;
            cast.scene.streaks.ball(muzzle[0], muzzle[1], muzzle[2], 0.05 + 0.13 * u, GLINT[0] * k, GLINT[1] * k, GLINT[2] * k);
            cast.scene.streaks.ball(muzzle[0], muzzle[1], muzzle[2], 0.022, GLINT[0] * 6 * k, GLINT[1] * 6 * k, GLINT[2] * 6 * k);
        }
        double s = Math.sin(yaw), c = Math.cos(yaw);
        if (fires && fall == null) {
            // (an old charge: much fire and more smoke)
            cast.shoots(muzzle, barrel[0] * c + barrel[2] * s, barrel[1], barrel[2] * c - barrel[0] * s, Gun.Kind.SHOTGUN, 0.90, y);
            cast.hear("rifle", muzzle[0], muzzle[1], muzzle[2], 1);
        }
        if (opens && fall == null) cast.hear("bolt_back", lock[0], lock[1], lock[2], 0.8);
        if (shuts && fall == null) cast.hear("bolt_shut", lock[0], lock[1], lock[2], 0.8);
        // (the old case flies out over its right hand)
        if (empties && fall == null) cast.spends(lock[0], lock[1], lock[2], -0.9 * c - 0.5 * s, 1.9, 0.9 * s - 0.5 * c, yaw, Gun.Kind.SNIPER, 0.95);
        if (rings > 0) cast.hear("iron_falls", muzzle[0], muzzle[1], muzzle[2], rings);
        if (rattles > 0 && fall != null) {
            double[] m = fall.middle(new double[3]);
            cast.hear("bones", m[0], m[1], m[2], 1.6 * rattles);
        }
        rings = rattles = 0;
        thrusts = fires = opens = empties = shuts = false;
    }
}
