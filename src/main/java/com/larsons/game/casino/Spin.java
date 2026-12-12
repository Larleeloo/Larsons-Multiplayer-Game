package com.larsons.game.casino;

/**
 * How a spin of the roulette wheel looks, second by second: the wheel's
 * turning part going round one way, the ball the other way round the track
 * above it, slowing, dropping off the track onto the diamonds, rattling over
 * the numbers and settling in a pocket - the pocket the host drew.
 *
 * <p>Every game works the spin out for itself from what the host says of it
 * (the pocket and the spin's seed: {@link Roulette#result}, {@link
 * Roulette#seed}), so the ball lands where the host's numbers say on every
 * screen - the big wheel on the screen ({@code mp/RoulettePanel}) and the one
 * on the table ({@code mp/WheelProps}) alike. Where the turning part was as the
 * spin began is each game's own: it has been turning slowly all along, and the
 * ball's way is worked out from it, backwards from the pocket it ends in.
 *
 * <p>Angles are as the wheel's picture has them (3D-Modeling's {@code
 * casino_art.roulette_wheel}): across it and down it, so going round
 * clockwise seen from above; the 0's pocket at angle 0 on the turning part.
 * Distances out are fractions of the turning part's radius (0.405 m).
 */
public final class Spin {

    private Spin() {}

    /** The turning part's own slow speed, the kick a spin gives it, and how slowly that dies away (radians a second; seconds). */
    public static final double ROTOR_IDLE = 0.5, ROTOR_KICK = 2.3, ROTOR_FADE = 3.6;
    /** The ball: let go at about this speed round the track (radians a second), slowing over {@code BALL_FADE} seconds. */
    public static final double BALL_SPEED = 16.5, BALL_FADE = 4.4;
    /** When it leaves the track, and when it has settled in its pocket (seconds into the spin). */
    public static final double DROP = 4.6, LANDS = 7.2;
    /** How far out it runs: the track, the diamonds it strikes coming off it, the pockets (the turning part's radius 1). */
    public static final double TRACK = 1.136, DIAMONDS = 1.079, POCKET = 0.72;

    /**
     * How far the turning part has turned {@code t} seconds after a spin began (radians, from where it was then):
     * anticlockwise seen from above, so the angle falls - fast after the spin's kick, then slowly again.
     */
    public static double rotor(double t) {
        if (t <= 0) return -ROTOR_IDLE * t;
        return -(ROTOR_IDLE * t + (ROTOR_KICK - ROTOR_IDLE) * ROTOR_FADE * (1 - Math.exp(-t / ROTOR_FADE)));
    }

    /** How fast the turning part turns {@code t} seconds after a spin began (radians a second: negative, anticlockwise). */
    public static double rotorSpeed(double t) {
        if (t <= 0) return -ROTOR_IDLE;
        return -(ROTOR_IDLE + (ROTOR_KICK - ROTOR_IDLE) * Math.exp(-t / ROTOR_FADE));
    }

    /** Whether {@code pocket} is one of the wheel's (a spin's result; -1 before the first). */
    public static boolean real(int pocket) {
        return Wheel.real(pocket);
    }

    /** Where {@code pocket} is on the turning part: its angle from the 0's, clockwise seen from above. */
    public static double pocketAngle(int pocket) {
        return 2 * Math.PI * Wheel.placeOf(pocket) / Wheel.POCKETS;
    }

    /**
     * Where the ball is: its angle (as the turning part's are, and the same way round), how far out (the turning
     * part's radius 1), how high it hops off what it rolls on (metres), and whether it has settled in its pocket.
     */
    public record Ball(double angle, double out, double hop, boolean settled) {}

    /**
     * The ball {@code t} seconds into a spin that lands in {@code pocket}, the turning part having been at angle
     * {@code rotor0} as the spin began; {@code seed} decides where it was let go, how fast, and how it bounces.
     * After {@link #LANDS} it goes round in its pocket with the wheel.
     */
    public static Ball ball(double t, int pocket, double rotor0, int seed) {
        long h = mix(seed);
        double start = 2 * Math.PI * unit(h), speed = BALL_SPEED * (0.93 + 0.14 * unit(h >>> 21));
        double kick = unit(h >>> 42);
        double target = pocketAngle(pocket);
        if (t >= LANDS) return new Ball(rotor0 + rotor(t) + target, POCKET, 0, true);
        if (t <= DROP) return new Ball(start + track(Math.max(0, t), speed), TRACK, 0, false);
        // off the track: its angle against the turning part's, from what it was as it dropped to its pocket's,
        // slowing to the wheel's own speed as it gets there (and never going back)
        double span = LANDS - DROP, s = (t - DROP) / span;
        double from = start + track(DROP, speed) - (rotor0 + rotor(DROP));
        double rel = (speed * Math.exp(-DROP / BALL_FADE) - rotorSpeed(DROP)) * span;
        double least = 0.34 * rel;
        double d = Math.IEEEremainder(target - from, 2 * Math.PI);
        if (d < 0) d += 2 * Math.PI;
        while (d < least) d += 2 * Math.PI;
        double s2 = s * s, s3 = s2 * s;
        double psi = from + rel * (s - 2 * s2 + s3) + d * (3 * s2 - 2 * s3);
        double out, hop;
        if (s < 0.14) {
            // down the slope from the track, onto a diamond
            double e = s / 0.14;
            out = TRACK - (TRACK - DIAMONDS) * e * e;
            hop = 0;
        } else if (s < 0.34) {
            // knocked up off it, and on in over the rim of the wheel
            double e = (s - 0.14) / 0.2;
            out = DIAMONDS + (0.97 - DIAMONDS) * e + 0.025 * Math.sin(Math.PI * e);
            hop = (0.02 + 0.015 * kick) * Math.sin(Math.PI * e);
        } else if (s < 0.6) {
            // rattling over the numbers
            double e = (s - 0.34) / 0.26;
            out = 0.97 + (0.86 - 0.97) * e;
            hop = 0.011 * (1 - 0.5 * e) * Math.abs(Math.sin(Math.PI * (2 + kick) * e));
        } else if (s < 0.86) {
            // hopping the frets into the pockets
            double e = (s - 0.6) / 0.26;
            out = 0.86 + (POCKET - 0.86) * e * e * (3 - 2 * e);
            hop = 0.006 * (1 - e) * Math.abs(Math.sin(Math.PI * 2 * e));
        } else {
            out = POCKET;
            hop = 0;
        }
        return new Ball(rotor0 + rotor(t) + psi, out, hop, false);
    }

    /** How far round the track the ball has gone {@code t} seconds after it was let go at {@code speed}. */
    private static double track(double t, double speed) {
        return speed * BALL_FADE * (1 - Math.exp(-t / BALL_FADE));
    }

    /** {@code seed} stirred into 64 bits (splitmix64's finish). */
    private static long mix(int seed) {
        long z = seed * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** 0 to 1 from the low 21 bits of {@code h}. */
    private static double unit(long h) {
        return (h & 0x1FFFFF) / (double) 0x200000;
    }

    /**
     * How high the ball's middle is off the floor when it is {@code out} from the wheel's middle (the turning part's
     * radius 1) and resting on the bowl or the wheel (metres, as 3D-Modeling's casino_room.py and casino_props.py
     * turn them): the track, the slope down past the diamonds, the gilt lip, the numbers, the pockets lower still.
     */
    public static double rest(double out) {
        double r = out * RADIUS;
        double surface;
        if (r >= 0.455) surface = 0.866;
        else if (r >= 0.42) surface = 0.846 + (r - 0.42) / 0.035 * 0.02;
        else if (r >= 0.408) surface = 0.838 + (r - 0.408) / 0.012 * 0.008;
        else if (r >= 0.324) surface = 0.837;
        else surface = 0.833;
        return surface + BALL;
    }

    /** The turning part's radius, and the ball's (metres). */
    public static final double RADIUS = 0.405, BALL = 0.011;
}
