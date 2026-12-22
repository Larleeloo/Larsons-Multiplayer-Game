package com.larsons.game.shooter;

/**
 * What a player's hands do in a tick: hold a gun, raise it to the eye, fire it, change it, shove. Worked out with the
 * rest of them by {@link Motion}, on their own computer and on the host alike.
 *
 * <p>The guns are stand-ins for the plain room, there to feel what weight does and to have something to aim with and to
 * hit with. The game's own guns come with its first real run.
 */
public final class Hands {

    private Hands() {}

    /** A gun of the plain room. */
    public enum Gun {
        LIGHT("Light test gun", 2, 6, true, 1, 1.4, 1.1, 0.35),
        SCOPED("Heavy test gun, with a scope", 4, 54, false, 4, 5, 3.0, 2.4);

        public final String label;
        /** Each point of it makes one 2% slower and the gun a tenth of a second longer to raise. */
        public final double weight;
        /** Ticks from one shot to the next, and whether it goes on by itself while the trigger is held. */
        public final int every;
        public final boolean itself;
        /** What a hit of it does to a stand-in monster ({@link Monster.Kind#health}); twice that to the head. */
        final int harm;
        /** How many times larger things look over its sights; how far a shot from the hip may stray, and how far each kicks it up, degrees. */
        public final double zoom, stray, kick;

        Gun(String label, double weight, int every, boolean itself, int harm, double zoom, double stray, double kick) {
            this.label = label;
            this.weight = weight;
            this.every = every;
            this.itself = itself;
            this.harm = harm;
            this.zoom = zoom;
            this.stray = stray;
            this.kick = kick;
        }

        /** Seconds from the hip to the eye. */
        public double raise() {
            return 0.15 + 0.1 * weight;
        }

        /** What it leaves of its owner's speed. */
        public double speed() {
            return 1 - 0.02 * weight;
        }

        public static Gun of(int i) {
            return ALL[Math.max(0, Math.min(ALL.length - 1, i))];
        }

        private static final Gun[] ALL = values();
    }

    /** Ticks a change of gun takes; ticks until the next shove, and how many of them the shove itself takes. */
    public static final int CHANGE = 24, SHOVE_EVERY = 180, SHOVE_TAKES = 24;
    /** How far a shove reaches, and how far it throws what it meets, metres. */
    public static final double SHOVE_REACH = 3, SHOVE_BACK = 4;
    /** With the gun at the eye one goes at this share of one's speed. */
    static final double AIMING = 0.6;

    /** One tick. {@code pressed}: the buttons that were not down before; {@code busy}: the hands are needed to climb. */
    static void step(Body s, Keys in, int pressed, boolean busy) {
        if (s.shove > 0) s.shove--;
        if (s.wait > 0) s.wait--;
        Gun g = Gun.of(s.gun);
        Gun want = Gun.of(in.gun);
        if (want != g && s.change == 0) {
            s.gun = want.ordinal();
            s.change = CHANGE;
            s.raised = 0;
            g = want;
        } else if (s.change > 0) {
            s.change--;
        }
        if (busy) {
            s.raised = Math.max(0, s.raised - 32);
            return;
        }
        if ((pressed & Keys.SHOVE) != 0 && s.shove == 0) s.shove = SHOVE_EVERY;
        boolean free = s.change == 0 && !shoving(s);
        double step = 255 / (g.raise() * Motion.RATE);
        if (in.has(Keys.AIM) && free) {
            s.raised = (int) Math.min(255, s.raised + Math.ceil(step));
        } else {
            s.raised = (int) Math.max(0, s.raised - Math.ceil(step * 2));
        }
        boolean pulls = g.itself ? in.has(Keys.FIRE) : (pressed & Keys.FIRE) != 0;
        if (pulls && free && s.wait == 0 && s.dash == 0) {
            s.shots = s.shots + 1 & 0xFFFF;
            s.wait = g.every;
        }
    }

    /** Whether they are in the middle of a shove. */
    public static boolean shoving(Body s) {
        return s.shove > SHOVE_EVERY - SHOVE_TAKES;
    }

    /**
     * The way {@code s}'s last shot goes, into {@code out}: where they look, and off it by as much as the gun strays from
     * the hip. The straying comes from the shot's own number, so the host's shot goes where the player saw theirs go.
     */
    public static void way(Body s, double[] out) {
        double stray = Math.toRadians(Gun.of(s.gun).stray) * (1 - s.aim());
        int h = s.shots * 0x9E3779B1;
        h = (h ^ h >>> 15) * 0x85EBCA6B;
        h ^= h >>> 13;
        // (even over the circle: as many shots near its rim as its area asks for)
        double far = stray * Math.sqrt((h & 0xFFFF) / 65536.0), turn = (h >>> 16) / 65536.0 * 2 * Math.PI;
        look(s.yaw + far * StrictMath.cos(turn) / Math.max(0.2, StrictMath.cos(s.pitch)), s.pitch + far * StrictMath.sin(turn), out);
    }

    /** The way of a look, unit length. */
    public static void look(double yaw, double pitch, double[] out) {
        double flat = StrictMath.cos(pitch);
        out[0] = StrictMath.sin(yaw) * flat;
        out[1] = StrictMath.sin(pitch);
        out[2] = StrictMath.cos(yaw) * flat;
    }
}
