package com.larsons.game.shooter;

/**
 * A strike of a monster's as it falls: from where, which way, and what of the room it reaches - what is right before it, everything round it, or a
 * wave that runs out from it over the ground. It strikes each player at the moment they saw it do so, and once at most. Known only to the host: the others
 * see the monster do it.
 */
final class Blow {

    /** The host's tick it falls at, and whose it is. */
    final int at, from;
    final double x, y, z, yaw, harm;
    /** How far it reaches, and how far to the side of the way it goes: the least cosine of that (-1: all round). */
    private double reach = 1.9, aside = 0.55;
    /** Between these heights over its feet somebody has to be to be struck: {@code high}, whose feet are higher are out of it; {@code deep}, or lower than this; {@code low}: who is no taller is under it. */
    private double high = 1.5, deep = -1.5, low = -9;
    /** Half as wide as the strip it falls on, straight ahead (0: it is no strip). */
    private double strip;
    /** How fast it runs out from {@code first} metres off, metres a second (0: it is everywhere at once). */
    private double speed, first;
    /** What less it does as far as it reaches, a share of all; from how high over its feet it has to see somebody (0: it need not). */
    private double fades, sees;
    /** Whom it is for alone (-1: everybody), and whom it has gone by already, a bit each; several can share the same. */
    private int only = -1;
    private Once once = new Once();
    /** What it takes from somebody is the monster's own from then on: its overshield grows by it. */
    boolean feeds;

    /** Whom something has struck or gone by, a bit each. */
    static final class Once {
        int gone;
        /** How many it has struck. */
        int struck;
    }

    Blow(int at, Monster m, double harm) {
        this(at, m, m.x, m.y - m.kind.floats, m.z, m.yaw, harm);
    }

    Blow(int at, Monster m, double x, double y, double z, double yaw, double harm) {
        this.at = at;
        from = m.slot;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.harm = harm;
    }

    /** It reaches so far, and to the sides of the way it goes as far as the cosine {@code aside} (-1: all round). */
    Blow arc(double reach, double aside) {
        this.reach = reach;
        this.aside = aside;
        return this;
    }

    Blow round(double reach) {
        return arc(reach, -1);
    }

    /** A strip straight ahead, so long and so wide to each side. */
    Blow strip(double long_, double wide) {
        reach = long_;
        strip = wide;
        return this;
    }

    /** Whoever's feet are higher than this is above it, and whoever is no taller than {@code low} is under it. */
    Blow between(double low, double high) {
        this.low = low;
        this.high = high;
        return this;
    }

    /** ... and it reaches down so far below. */
    Blow deep(double deep) {
        this.deep = -deep;
        return this;
    }

    /** A wave that runs out from {@code first} metres round it. */
    Blow wave(double first, double speed) {
        this.first = first;
        this.speed = speed;
        return this;
    }

    /** At the farthest it does so much less, a share of all. */
    Blow fades(double fades) {
        this.fades = fades;
        return this;
    }

    /** Not through walls: it goes by what can be seen from so high over its feet. */
    Blow sees(double from) {
        sees = from;
        return this;
    }

    Blow only(Arena.Seat who) {
        only = who.number;
        return this;
    }

    Blow once(Once once) {
        this.once = once;
        return this;
    }

    Blow feeds() {
        feeds = true;
        return this;
    }

    /** Until when it may still reach anybody, by the host's ticks. */
    double over() {
        return at + (speed > 0 ? Math.max(0, reach - first) / speed * Motion.RATE : 0);
    }

    /** What it does to {@code b}, player number {@code who}, for whom the host's world went from tick {@code from} to {@code to} just now; 0: nothing. */
    double strikes(Arena w, int who, Body b, double from, double to) {
        if (to < at || (once.gone >>> who & 1) != 0 || only >= 0 && only != who) return 0;
        double dx = b.x - x, dz = b.z - z, far = Math.sqrt(dx * dx + dz * dz), when = at + (speed > 0 ? Math.max(0, far - first) / speed * Motion.RATE : 0);
        // (what had gone by before they came there does nothing to them)
        if (when > to || when <= from - (speed > 0 ? 2 : 0)) return 0;
        double up = b.y - y;
        if (far > reach || up > high || up < deep || up + b.tall() <= low || !faces(dx, dz, far)) {
            // (a wave that has run on under somebody's feet does not come back)
            if (speed > 0) once.gone |= 1 << who;
            return 0;
        }
        if (sees > 0 && !w.sees(x, y + sees, z, b)) return 0;
        once.gone |= 1 << who;
        once.struck++;
        return harm * (1 - fades * Math.min(1, far / reach));
    }

    private boolean faces(double dx, double dz, double far) {
        double s = StrictMath.sin(yaw), c = StrictMath.cos(yaw), ahead = dx * s + dz * c;
        if (strip > 0) return ahead > -0.4 && Math.abs(dx * c - dz * s) <= strip;
        return aside <= -1 || far < 0.4 || ahead / far > aside;
    }
}
