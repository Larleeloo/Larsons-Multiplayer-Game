package com.larsons.game.mp;

import com.larsons.game.shooter.Gun;

/**
 * How a type of gun is held, shot and loaded: where it is while its owner does this or that, seen by them and by everybody else;
 * what the left hand has hold of; how it kicks; what works it between two shots; and what both hands do as it is loaded.
 * {@link Fighter} does as it says.
 *
 * <p>In here x is to the left, y up and z ahead, of the gun; a reload is told by how far through it one is, 0 to 1.
 */
final class Handling {

    /** What the left hand has hold of: the right hand, on a gun held out in both; what is under the barrel; a second grip. */
    enum Left {HAND, BARREL, GRIP}

    /** What brings the next round into the barrel: the shot itself, the left hand on a pump, the right hand on a bolt; or nothing does, for there is only one. */
    enum Works {SHOT, PUMP, BOLT, NOTHING}

    /**
     * Where it is while its owner does this or that: how far to the right, up and ahead of the middle between the shoulders (seen
     * through one's own eyes: of the eye), then turned left, up, and over to the left about its own length. All as one looks.
     * {@code sight}: how far ahead of the eye it is when one looks over it.
     */
    record Stance(double[] ready, double[] port, double[] down, double[] push, double[] close, double[] load, double sight) {}

    /**
     * What a shot does to it: a spring so stiff and so dull is pushed so hard, and at the height of that it is so far back and up, metres, and
     * tipped up, leant over and turned aside, radians.
     */
    record Kick(double stiff, double dull, double hard, double back, double up, double tips, double leans, double turns) {}

    final Gun.Kind kind;
    final Left left;
    final Works works;
    /** As others see it, and its owner. */
    final Stance theirs, mine;
    final Kick kick;
    /** How square one stands behind it: 1 facing where one shoots, 0 with the left shoulder ahead. */
    final double square;
    /** How far its hammer lies back out of the way as one looks over it, radians. */
    final double ducks;
    /** How much larger than it is it hangs in the air where one can take it. */
    final double large;

    /** Whether it is loaded round by round rather than with a magazine, and how many of them one sees go in at least. */
    final int rounds;
    /**
     * When a magazine is out, when the hand has the next, and when that is in; when a hand has the bolt all the way back, and when that is home. (Less
     * than 0: it goes home by itself.)
     */
    final double out, has, in, drawn, shut;
    /** How far below where it goes in the hand holds what it loads, metres; and the way that goes in, from where to where. */
    final double under;
    final double[] comes;

    private Handling(Gun.Kind kind, Left left, Works works, Stance theirs, Stance mine, Kick kick, double square, double ducks, double large, int rounds, double under, double[] comes, double... when) {
        this.kind = kind;
        this.left = left;
        this.works = works;
        this.theirs = theirs;
        this.mine = mine;
        this.kick = kick;
        this.square = square;
        this.ducks = ducks;
        this.large = large;
        this.rounds = rounds;
        this.under = under;
        this.comes = comes;
        out = when[0];
        has = when[1];
        in = when[2];
        drawn = when[3];
        shut = when[4];
    }

    private static double[] of(double... all) {
        return all;
    }

    private static final Stance LONG = new Stance(of(0.145, -0.115, 0.215, 0, 0, 0), of(0.10, -0.250, 0.235, 1.08, 0.34, -0.25), of(0.13, -0.42, 0.16, 0.25, -1.0, 0),
            of(0.16, -0.09, 0.46, 1.36, 0.12, 0), of(0.13, -0.17, 0.10, 0.1, 0.62, 0), of(0.13, -0.175, 0.205, 0.30, 0.22, -0.62), 0.185);
    private static final Stance MY_LONG = new Stance(of(0.168, -0.198, 0.325, 0.105, 0.022, -0.03), of(0.120, -0.265, 0.300, 0.80, 0.24, -0.34), of(0.13, -0.46, 0.20, 0.3, -0.9, 0),
            of(0.165, -0.135, 0.45, 1.33, 0.08, 0), of(0.120, -0.165, 0.165, 0.08, 0.50, -0.05), of(0.110, -0.140, 0.330, 0.30, 0.25, -1.15), 0.205);
    private static final Stance SHORT = new Stance(of(0.045, -0.070, 0.440, 0, 0, 0), of(0.150, -0.240, 0.230, 0.35, 0.85, -0.10), of(0.16, -0.46, 0.14, 0.2, -1.1, 0),
            of(0.10, -0.06, 0.50, 1.10, 0.10, 0), of(0.10, -0.16, 0.20, 0.1, 0.75, 0), of(0.075, -0.130, 0.330, 0.30, 0.50, -0.50), 0.400);
    private static final Stance MY_SHORT = new Stance(of(0.085, -0.145, 0.405, 0.060, 0.022, -0.025), of(0.150, -0.265, 0.340, 0.40, 0.62, -0.16), of(0.16, -0.52, 0.22, 0.2, -1.0, 0),
            of(0.12, -0.12, 0.47, 1.10, 0.10, 0), of(0.110, -0.165, 0.250, 0.08, 0.62, -0.05), of(0.085, -0.150, 0.360, 0.32, 0.52, -0.55), 0.360);
    // (against the shoulder, and its magazine toward its owner as that is changed)
    private static final Stance HEAVY = new Stance(of(0.145, -0.135, 0.205, 0, 0, 0), of(0.10, -0.270, 0.225, 1.00, 0.30, -0.25), LONG.down, LONG.push, of(0.13, -0.19, 0.09, 0.1, 0.62, 0),
            of(0.12, -0.190, 0.215, 0.25, 0.26, -0.45), 0.185);
    private static final Stance MY_SMG = new Stance(of(0.150, -0.188, 0.335, 0.095, 0.022, -0.03), MY_LONG.port, MY_LONG.down, MY_LONG.push, MY_LONG.close, of(0.085, -0.105, 0.395, 0.30, 0.36, -0.80), 0.215);
    private static final Stance MY_RIFLE = new Stance(MY_LONG.ready, MY_LONG.port, MY_LONG.down, MY_LONG.push, MY_LONG.close, of(0.085, -0.105, 0.385, 0.30, 0.36, -0.80), 0.205);
    private static final Stance MY_HEAVY = new Stance(of(0.172, -0.226, 0.315, 0.100, 0.030, -0.03), of(0.125, -0.300, 0.300, 0.74, 0.22, -0.30), MY_LONG.down, MY_LONG.push, of(0.125, -0.200, 0.165, 0.08, 0.50, -0.05),
            of(0.090, -0.140, 0.380, 0.32, 0.32, -0.62), 0.215);
    private static final Stance MY_SNIPER = new Stance(of(0.165, -0.205, 0.315, 0.105, 0.022, -0.03), MY_LONG.port, MY_LONG.down, MY_LONG.push, of(0.120, -0.175, 0.150, 0.08, 0.62, -0.05), of(0.085, -0.120, 0.375, 0.32, 0.34, -0.70), 0.150);
    // (on the shoulder; its mouth comes down before its owner to be loaded)
    private static final Stance TUBE = new Stance(of(0.175, -0.020, 0.215, 0, 0, 0), of(0.175, -0.060, 0.205, 0.10, 0.28, -0.05), of(0.17, -0.45, 0.12, 0.2, -0.9, 0), of(0.16, -0.10, 0.42, 1.30, 0.10, 0),
            of(0.16, -0.05, 0.16, 0.1, 0.60, 0), of(0.150, -0.300, 0.180, 0.35, 0.52, 0), 0.170);
    private static final Stance MY_TUBE = new Stance(of(0.210, -0.245, 0.235, 0.075, 0.020, 0.02), of(0.190, -0.245, 0.215, 0.12, 0.26, 0.02), of(0.17, -0.56, 0.16, 0.2, -0.8, 0), of(0.17, -0.18, 0.40, 1.28, 0.08, 0),
            of(0.175, -0.235, 0.130, 0.08, 0.50, 0), of(0.140, -0.200, 0.460, 0.50, 0.20, -0.70), 0.190);

    private static final double[] FROM_BELOW = {0, -0.050, 0};

    private static final Handling[] ALL = new Handling[Gun.Kind.values().length];

    static {
        for (Handling h : new Handling[]{
                new Handling(Gun.Kind.PISTOL, Left.HAND, Works.SHOT, SHORT, MY_SHORT, new Kick(480, 30, 1, 0.034, 0.004, 0.160, 0.05, 0.030), 1, 0, 1.75,
                        0, 0.095, of(0, -0.020, 0), 0.10, 0.28, 0.61, -1, 0.76),
                new Handling(Gun.Kind.SHOTGUN, Left.BARREL, Works.PUMP, LONG, MY_LONG, new Kick(190, 19, 1.15, 0.080, 0.010, 0.190, 0.035, 0.035), 0, 1.75, 1.15,
                        3, 0.045, of(0, -0.022, -0.010), 0, 0, 0, -1, 0),
                new Handling(Gun.Kind.SMG, Left.GRIP, Works.SHOT, LONG, MY_SMG, new Kick(700, 42, 0.60, 0.024, 0.002, 0.036, 0.022, 0.022), 0.15, 1.75, 1.30,
                        0, 0.140, FROM_BELOW, 0.10, 0.28, 0.54, 0.76, 0.83),
                new Handling(Gun.Kind.MACHINE_GUN, Left.BARREL, Works.SHOT, LONG, MY_RIFLE, new Kick(560, 36, 0.70, 0.036, 0.003, 0.046, 0.022, 0.022), 0, 1.75, 1.15,
                        0, 0.130, FROM_BELOW, 0.10, 0.28, 0.54, 0.76, 0.83),
                new Handling(Gun.Kind.LMG, Left.BARREL, Works.SHOT, HEAVY, MY_HEAVY, new Kick(420, 30, 0.75, 0.040, 0.004, 0.040, 0.030, 0.026), 0, 1.75, 1.10,
                        0, 0.150, FROM_BELOW, 0.09, 0.25, 0.44, 0.80, 0.86),
                new Handling(Gun.Kind.SNIPER, Left.BARREL, Works.BOLT, LONG, MY_SNIPER, new Kick(150, 17, 1.25, 0.095, 0.012, 0.150, 0.03, 0.02), 0, 0, 1.05,
                        0, 0.085, FROM_BELOW, 0.10, 0.28, 0.55, -1, 0),
                new Handling(Gun.Kind.ROCKET, Left.GRIP, Works.NOTHING, TUBE, MY_TUBE, new Kick(110, 15, 1.10, 0.070, 0.016, 0.100, 0.05, 0.04), 0.45, 0, 1.0,
                        1, 0.060, of(0, 0, 0.300), 0, 0, 0, -1, 0)}) ALL[h.kind.ordinal()] = h;
    }

    static Handling of(Gun.Kind kind) {
        return ALL[kind.ordinal()];
    }

    // ------------------------------------------------------------------------------------------------ how it is loaded

    /** From when to when the rounds go in, where it is loaded round by round. */
    private static final double FIRST = 0.12, LAST = 0.84;

    /** Which of {@code n} rounds is on its way, and after the point how far: it goes in at a half. */
    static double round(double t, int n) {
        return Math.clamp((t - FIRST) / (LAST - FIRST), 0, 0.9999) * n;
    }

    /** When the {@code i}th of {@code n} rounds is in. */
    static double when(int i, int n) {
        return FIRST + (LAST - FIRST) * (i + 0.5) / n;
    }

    /** How far the left hand has let go of the gun, 0 to 1. */
    double letsGo(double t) {
        if (rounds > 0) return smooth(t / 0.12) * (1 - smooth((t - LAST) / 0.14));
        double back = drawn > 0 ? shut + 0.01 : in + 0.13;
        return smooth(t / 0.16) * (1 - smooth((t - back) / Math.min(0.18, 0.99 - back)));
    }

    /** How near that hand is to where it puts what it fetches, 0 (at the belt) to 1; {@code n}: how many rounds it takes. */
    double feeds(double t, int n) {
        if (rounds == 0) return smooth((t - has + 0.04) / (in - has + 0.03));
        double u = round(t, n);
        return 0.5 - 0.5 * Math.cos((u - Math.floor(u)) * 2 * Math.PI);
    }

    /** How far what it brings has gone in, 0 to 1. */
    double goesIn(double t, int n) {
        if (rounds == 0) return smooth((t - in + 0.05) / 0.05);
        double u = round(t, n);
        return smooth((u - Math.floor(u) - 0.40) / 0.14);
    }

    /** How hard it is being pushed home, 0 to 1: the gun gives a little at it. */
    double pushed(double t, int n) {
        double u = round(t, n), off = rounds == 0 ? (t - in) / 0.030 : (u - Math.floor(u) - 0.52) / 0.09;
        return Math.exp(-off * off);
    }

    /** How near a hand is to the handle of the bolt, 0 to 1, and how far it has that back. (The right hand's is told by {@link #bolt}.) */
    double reaches(double t) {
        return drawn <= 0 ? 0 : smooth((t - in - 0.03) / (drawn - in - 0.10)) * (1 - smooth((t - shut - 0.01) / 0.10));
    }

    double draws(double t) {
        return drawn <= 0 ? 0 : smooth((t - drawn + 0.07) / 0.07) * (1 - smooth((t - drawn - 0.01) / (shut - drawn - 0.01)));
    }

    /** How far a new belt has come up out of its box, 0 to 1. */
    double laid(double t) {
        return smooth((t - in - 0.03) / 0.16);
    }

    /** What the right hand does at a bolt in the time {@code u}, 0 to 1, from one shot to the next: how near it is to that, how far it has turned it up, and how far it has it back. */
    static double[] bolt(double u) {
        return new double[]{smooth((u - 0.14) / 0.14) * (1 - smooth((u - 0.72) / 0.16)), smooth((u - 0.27) / 0.08) * (1 - smooth((u - 0.63) / 0.08)), smooth((u - 0.34) / 0.11) * (1 - smooth((u - 0.49) / 0.13))};
    }

    /** When in that time it is all the way back, and when it is home. */
    static final double BOLT_BACK = 0.45, BOLT_HOME = 0.62;

    /** ... and where in that time one is at the end of a reload, when it does the same. */
    double boltAt(double t) {
        return works == Works.BOLT ? (t - in - 0.02) / (1.02 - in) : 0;
    }

    static double smooth(double t) {
        double k = Math.clamp(t, 0.0, 1.0);
        return k * k * (3 - 2 * k);
    }
}
