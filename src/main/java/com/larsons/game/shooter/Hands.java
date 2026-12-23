package com.larsons.game.shooter;

/**
 * What a player's hands do in a tick: hold one of three guns, raise it to the eye, fire it, reload it, change it, shove.
 * Worked out with the rest of them by {@link Motion}, on their own computer and on the host alike.
 *
 * <p>An empty gun is reloaded without being asked, and a reload is broken off by a shot, if there is still one in it, and by
 * a change of guns; a shove holds it up and no more. Ammo leaves the pocket when it goes into the gun. Whoever has next to
 * none finds a little more every now and then, so nobody ever stands there with nothing to do - but not in a challenge, where
 * it has to be found lying about ({@link Arena}).
 */
public final class Hands {

    private Hands() {}

    /** Guns one can carry. */
    public static final int GUNS = 3;
    /** Ticks until the next shove, and how many of them the shove itself takes. */
    public static final int SHOVE_EVERY = 180, SHOVE_TAKES = 24;
    /** How far a shove reaches, and how far it throws what it meets, metres. */
    public static final double SHOVE_REACH = 3, SHOVE_BACK = 4;
    /** Ammo one begins with, and the most one can carry; under so much of it, one more turns up every so many ticks. */
    public static final int START = 300, POUCH = 600;
    static final int CREEPS_UNDER = 90, CREEPS_EVERY = Motion.RATE / 5;
    /** What {@link Body#creep} is where no ammo turns up by itself. */
    static final int NEVER = 255;
    /** With the gun at the eye one goes at this share of one's speed. */
    static final double AIMING = 0.6;
    /** At the eye a gun strays by this share of what it does from the hip; one that fires a charge of shot does not care. */
    private static final double AIMED = 0.6;

    /** One tick. {@code pressed}: the buttons that were not down before; {@code busy}: the hands are needed to climb. */
    static void step(Body s, Keys in, int pressed, boolean busy) {
        if (s.shove > 0) s.shove--;
        if (s.wait > 0) s.wait--;
        if (s.creep != NEVER) {
            if (s.ammo >= CREEPS_UNDER) {
                s.creep = 0;
            } else if (++s.creep >= CREEPS_EVERY) {
                s.creep = 0;
                s.ammo++;
            }
        }
        if (s.down) {
            s.raised = s.change = s.reload = 0;
            return;
        }
        if (in.gun != s.gun && in.gun < GUNS && s.guns[in.gun] != null) {
            s.gun = in.gun;
            s.change = s.held().change();
            s.raised = s.reload = s.wait = 0;
        } else if (s.change > 0) {
            s.change--;
        }
        if (busy) {
            s.raised = Math.max(0, s.raised - 32);
            return;
        }
        Gun g = s.held();
        if ((pressed & Keys.SHOVE) != 0 && s.shove == 0) s.shove = SHOVE_EVERY;
        boolean free = s.change == 0 && !shoving(s);
        if (free) reload(s, in, pressed, g);
        double step = 255 / (g.raise() * Motion.RATE);
        if (in.has(Keys.AIM) && free && s.reload == 0) {
            s.raised = (int) Math.min(255, s.raised + Math.ceil(step));
        } else {
            s.raised = (int) Math.max(0, s.raised - Math.ceil(step * 2));
        }
        if (in.has(Keys.FIRE) && free && s.reload == 0 && s.wait == 0 && s.dash == 0 && s.loaded[s.gun] > 0) {
            s.shots = s.shots + 1 & 0xFFFF;
            s.loaded[s.gun]--;
            s.wait = g.every(s.shots);
        }
    }

    private static void reload(Body s, Keys in, int pressed, Gun g) {
        int left = s.loaded[s.gun];
        if (s.reload > 0) {
            if ((pressed & Keys.FIRE) != 0 && left > 0) {
                s.reload = 0;
            } else if (--s.reload == 0) {
                int n = Math.min(g.magazine - left, s.ammo / g.kind.ammo);
                s.loaded[s.gun] += n;
                s.ammo -= n * g.kind.ammo;
            }
        } else if (left < g.magazine && s.ammo >= g.kind.ammo && (in.has(Keys.RELOAD) || left == 0 && s.wait == 0)) {
            s.reload = g.reloads();
        }
    }

    /** Whether they are in the middle of a shove. */
    public static boolean shoving(Body s) {
        return s.shove > SHOVE_EVERY - SHOVE_TAKES;
    }

    /**
     * The way pellet {@code pellet} of {@code s}'s last shot goes, into {@code out}: where they look, and off it by as much as
     * the gun strays. The straying comes from the shot's own number, so the host's shot goes where the player saw theirs go.
     */
    public static void way(Body s, int pellet, double[] out) {
        Gun g = s.held();
        way(g, s.shots, pellet, s.yaw, s.pitch, s.aim(), out);
    }

    static void way(Gun g, int shot, int pellet, double yaw, double pitch, double aim, double[] out) {
        int n = g.kind.pellets;
        double stray = Math.toRadians(g.spread) * (n > 1 ? 1 : 1 - (1 - AIMED) * aim);
        double a = chance(shot, pellet), b = chance(shot, 100 + pellet), far, turn;
        if (n > 1) {
            // spread over the whole of it, no two in one place: each has its own ring, a little further round than the last one
            far = stray * Math.sqrt((pellet + 0.15 + 0.7 * a) / n);
            turn = pellet * 2.39996 + chance(shot, 99) * 2 * Math.PI + (b - 0.5) * 0.7;
        } else {
            // (even over the circle: as many shots near its rim as its area asks for)
            far = stray * Math.sqrt(a);
            turn = b * 2 * Math.PI;
        }
        look(yaw + far * StrictMath.cos(turn) / Math.max(0.2, StrictMath.cos(pitch)), pitch + far * StrictMath.sin(turn), out);
    }

    /** A number of its own for each of these two, 0 to 1. */
    private static double chance(int a, int b) {
        int h = a * 0x9E3779B1 ^ b * 0xC2B2AE35;
        h = (h ^ h >>> 15) * 0x85EBCA6B;
        h = (h ^ h >>> 13) * 0x2C1B3C6D;
        return ((h ^ h >>> 16) >>> 1) / 2147483648.0;
    }

    /** The way of a look, unit length. */
    public static void look(double yaw, double pitch, double[] out) {
        double flat = StrictMath.cos(pitch);
        out[0] = StrictMath.sin(yaw) * flat;
        out[1] = StrictMath.sin(pitch);
        out[2] = StrictMath.cos(yaw) * flat;
    }
}
