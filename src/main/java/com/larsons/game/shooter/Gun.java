package com.larsons.game.shooter;

import java.util.Random;

/**
 * A gun: what kind it is, and its colour, which says what it does. Red is shared out between damage and fire rate, green
 * between accuracy and kick, blue between handling, reload and magazine; what it does of each is what a mid-gray one of its
 * kind does, times that share over the middle share. So a gun can be judged from across the room, and a white one is the
 * best there is of its kind.
 *
 * <p>The numbers are those the simulation settled on ({@code tools/shooter/Balance.java}). A gun is one number on its way
 * to a player and in an account ({@link #code}).
 */
public final class Gun {

    /** What a middling one (#808080) of each kind does. (New ones go to the end: a gun's number says which one it is by its place here.) */
    public enum Kind {
        PISTOL("pistol", 17, 1, 4.5, 0.9, 0.7, 0.8, 1.1, 12, 9, 2, 0.12, 1.35),
        SHOTGUN("shotgun", 14, 9, 1.3, 3.4, 3, 2.8, 2.4, 6, 20, 1.5, 0.16, 1.12),
        SMG("SMG", 10, 1, 11, 2.4, 0.5, 2, 1.5, 32, 5, 1.75, 0.18, 1.25),
        MACHINE_GUN("machine gun", 13, 1, 8, 1.2, 0.7, 2.9, 1.9, 30, 6, 2, 0.18, 1.6),
        LMG("LMG", 13, 1, 9, 1.9, 0.9, 4.5, 4, 80, 5, 1.75, 0.14, 1.3),
        /** Its shot goes through what it hits. */
        SNIPER("sniper rifle", 140, 1, 0.8, 0.05, 4, 4, 2.6, 5, 50, 3, 0.13, 4),
        /** What it fires flies, and goes off where it strikes ({@link Charge}): what it does is what it does there. */
        ROCKET("rocket launcher", 240, 1, 0.6, 0.8, 6, 6, 3.6, 1, 100, 1, 0.09, 1.3);

        public final String label;
        /** What each of its pellets does, and how many leave it at once. */
        final double damage;
        public final int pellets;
        /** Shots a second; degrees a shot may go astray, and that each throws up the aim; what it weighs; seconds to reload; shots in it. */
        final double rate, spread, kick, weight, reload, magazine;
        /** Ammo a shot takes, and what a hit to the head is multiplied by. */
        public final int ammo;
        public final double critical;
        /** How many of the guns found are of this kind, a share of 1. */
        final double common;
        /** How many times larger things look over its sights. */
        public final double zoom;

        /** Whether it is aimed through a scope: from the hip it is anybody's guess where a shot goes. */
        public boolean scope() {
            return this == SNIPER;
        }

        /** Whether what it fires flies and goes off ({@link Charge}), rather than being there at once. */
        public boolean launches() {
            return this == ROCKET;
        }

        /** How many monsters one of its shots can go through before it stops. */
        int through() {
            return this == SNIPER ? 2 : 0;
        }

        Kind(String label, double damage, int pellets, double rate, double spread, double kick, double weight, double reload, double magazine,
             int ammo, double critical, double common, double zoom) {
            this.label = label;
            this.damage = damage;
            this.pellets = pellets;
            this.rate = rate;
            this.spread = spread;
            this.kick = kick;
            this.weight = weight;
            this.reload = reload;
            this.magazine = magazine;
            this.ammo = ammo;
            this.critical = critical;
            this.common = common;
            this.zoom = zoom;
        }
    }

    /** What a gun's colour is shared out between: red between the first two, green between the next two, blue between the others. */
    public enum Stat {DAMAGE, RATE, ACCURACY, KICK, HANDLING, RELOAD, MAGAZINE}

    private static final Kind[] KINDS = Kind.values();
    /** The least of the middle share that counts: of damage, and of all else. */
    private static final double LEAST_DAMAGE = 0.30, LEAST = 0.75;
    /** The most a share of red or green can be, and one of blue. */
    private static final int MOST = 128, MOST_BLUE = 85;

    /** What everyone is given: a dull gray pistol. */
    public static final Gun BASIC = even(Kind.PISTOL, 89 / 255.0);

    public final Kind kind;
    /** The gun as one number; 0 is no gun. */
    public final long code;
    /** Its colour, 0 to 255 each. */
    public final int red, green, blue;
    /** What a pellet does; shots a second; degrees astray, and up with each shot; what it weighs; seconds to reload. */
    public final double damage, rate, spread, kick, weight, reload;
    /** Shots in it when it is full. */
    public final int magazine;
    /** Its colour as it is shared out, in the order of {@link Stat}. */
    private final int[] shares;

    private Gun(Kind kind, int damage, int rate, int accuracy, int kick, int handling, int reload, int magazine) {
        this.kind = kind;
        shares = new int[]{damage, rate, accuracy, kick, handling, reload, magazine};
        red = Math.min(255, damage + rate);
        green = Math.min(255, accuracy + kick);
        blue = Math.min(255, handling + reload + magazine);
        this.damage = kind.damage * times(damage, 64, LEAST_DAMAGE);
        this.rate = kind.rate * times(rate, 64, LEAST);
        spread = kind.spread / times(accuracy, 64, LEAST);
        this.kick = kind.kick / times(kick, 64, LEAST);
        weight = kind.weight / times(handling, 43, LEAST);
        this.reload = kind.reload / times(reload, 43, LEAST);
        this.magazine = (int) Math.max(1, Math.round(kind.magazine * times(magazine, 43, LEAST)));
        code = kind.ordinal() + 1 | (long) damage << 3 | (long) rate << 11 | (long) accuracy << 19 | (long) kick << 27 | (long) handling << 35
                | (long) reload << 42 | (long) magazine << 49;
    }

    private static double times(int share, double middle, double least) {
        return Math.max(share / middle, least);
    }

    /** One with these shares: damage, fire rate, accuracy and kick up to 128 each; handling, reload and magazine up to 85. */
    public static Gun of(Kind kind, double damage, double rate, double accuracy, double kick, double handling, double reload, double magazine) {
        return new Gun(kind, share(damage, MOST), share(rate, MOST), share(accuracy, MOST), share(kick, MOST), share(handling, MOST_BLUE),
                share(reload, MOST_BLUE), share(magazine, MOST_BLUE));
    }

    private static int share(double v, int most) {
        return (int) Math.max(0, Math.min(most, Math.round(v)));
    }

    /** One with every share at {@code of} of the most: 0.5 is mid-gray, 1 is white. */
    public static Gun even(Kind kind, double of) {
        return of(kind, MOST * of, MOST * of, MOST * of, MOST * of, MOST_BLUE * of, MOST_BLUE * of, MOST_BLUE * of);
    }

    /** How much of {@code stat} it has, 0 to 1: half of it is what a mid-gray one has. */
    public double share(Stat stat) {
        return shares[stat.ordinal()] / (double) (stat.ordinal() < 4 ? MOST : MOST_BLUE);
    }

    /** The gun a number stands for; null: none, or none that is known here. */
    public static Gun of(long code) {
        int kind = (int) (code & 7) - 1;
        if (kind < 0 || kind >= KINDS.length) return null;
        return of(KINDS[kind], code >>> 3 & 255, code >>> 11 & 255, code >>> 19 & 255, code >>> 27 & 255, code >>> 35 & 127, code >>> 42 & 127, code >>> 49 & 127);
    }

    /** What is lying about in room {@code room}: how bright it is goes by the room, and what is bright in it by luck. */
    public static Gun find(Random random, int room) {
        double pick = random.nextDouble();
        Kind kind = KINDS[0];
        for (Kind k : KINDS) {
            kind = k;
            pick -= k.common;
            if (pick < 0) break;
        }
        return find(random, room, kind);
    }

    /** ... of this kind. */
    public static Gun find(Random random, int room, Kind kind) {
        // (one in this many is white, and each room makes that a little likelier)
        if (random.nextDouble() < (1 + 0.12 * (room - 1)) / 1500) return even(kind, 1);
        double bright = 0.36 + 0.37 * (1 - Math.exp(-(room - 1) / 12.0)) + 0.11 * random.nextGaussian();
        double hue = 2 * Math.PI * random.nextDouble(), strong = 0.26 * Math.sqrt(random.nextDouble());
        double[] channel = new double[3];
        for (int i = 0; i < 3; i++) channel[i] = Math.max(0.02, Math.min(0.97, bright + strong * Math.cos(hue - i * 2 * Math.PI / 3)));
        double r = split(random, 0.5), g = split(random, 0.5), a = split(random, 1 / 3.0), b = split(random, 1 / 3.0), c = split(random, 1 / 3.0), all = a + b + c;
        return of(kind, 256 * channel[0] * r, 256 * channel[0] * (1 - r), 256 * channel[1] * g, 256 * channel[1] * (1 - g),
                255 * channel[2] * a / all, 255 * channel[2] * b / all, 255 * channel[2] * c / all);
    }

    private static double split(Random random, double middle) {
        return Math.max(middle * 0.4, Math.min(middle * 1.6, middle + 0.11 * random.nextGaussian()));
    }

    /** Ticks from shot number {@code shot} to the next: on the whole just what its rate says, though a tick cannot be halved. */
    int every(int shot) {
        double t = Motion.RATE / rate;
        return (int) Math.max(1, Math.floor((shot + 1) * t) - Math.floor(shot * t));
    }

    /** Ticks it takes to reload. */
    public int reloads() {
        return (int) Math.round(reload * Motion.RATE);
    }

    /** Seconds from the hip to the eye. */
    public double raise() {
        return 0.15 + 0.1 * weight;
    }

    /** Ticks from putting the last gun away until this one is up. */
    public int change() {
        return PUTS_AWAY + (int) Math.round(raise() * Motion.RATE);
    }

    /** Ticks of {@link #change} in which the last one goes down. */
    public static final int PUTS_AWAY = 12;

    /** What it leaves of its owner's speed. */
    public double speed() {
        return 1 - 0.02 * weight;
    }

    /** How bright it is, 0 to 1. */
    public double bright() {
        return (red + green + blue) / 765.0;
    }

    /** What the shop asks for it, coins: a little more brightness costs a lot. */
    public int price() {
        return (int) Math.round(2 * Math.exp(6.2 * bright())) * 5;
    }

    /** What it does in a second when every pellet meets something, its reloads counted. */
    public double worth() {
        return damage * kind.pellets * magazine / (magazine / rate + reload);
    }

    /** What to call it, for those who go by words rather than by colour. */
    public String name() {
        double b = bright();
        return (b < 0.30 ? "Dull " : b < 0.44 ? "Plain " : b < 0.57 ? "Good " : b < 0.71 ? "Bright " : b < 0.99 ? "Brilliant " : "White ") + kind.label;
    }

    /** Its colour as one number, 0xRRGGBB. */
    public int rgb() {
        return red << 16 | green << 8 | blue;
    }

    /** For an account: {@link #parse} makes the same one of it. */
    public String text() {
        return Long.toHexString(code);
    }

    /** Null: nothing that is known here. */
    public static Gun parse(String text) {
        try {
            return text == null ? null : of(Long.parseUnsignedLong(text, 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Gun g && g.code == code;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(code);
    }

    @Override
    public String toString() {
        return String.format("%s #%06X: %.0f x %d, %.1f a second, %d in it, %.1f s", name(), rgb(), damage, kind.pellets, rate, magazine, reload);
    }
}
