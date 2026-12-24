package com.larsons.game.shooter;

/**
 * What a player's hands do in a tick: hold one of three guns, raise it to the eye, fire it, reload it, change it or what it is
 * loaded with, shove, take a powerup or throw a grenade out of the bag. Worked out with the rest of them by {@link Motion}, on
 * their own computer and on the host alike.
 *
 * <p>An empty gun is reloaded without being asked, with another kind of ammo if there is none left of its own, and a reload is
 * broken off by a shot, if there is still one in it, and by a change of guns; a shove holds it up and no more, and so does
 * whatever is used meanwhile. Ammo leaves the pocket when it goes into the gun, and goes back there when the gun is given
 * another kind. Whoever has next to no kinetic ammo finds a little more every now and then, so nobody ever stands there with
 * nothing to do - but not in a challenge, where it has to be found lying about ({@link Arena}).
 */
public final class Hands {

    private Hands() {}

    /** Guns one can carry in hand, and slots in the bag. */
    public static final int GUNS = 3, SLOTS = 10;
    /** Ticks until the next shove, and how many of them the shove itself takes. */
    public static final int SHOVE_EVERY = 180, SHOVE_TAKES = 24;
    /** How far a shove reaches, and how far it throws what it meets, metres. */
    public static final double SHOVE_REACH = 3, SHOVE_BACK = 4;
    /** Ticks it takes to use a powerup, and how many of them are left when it works; the same for a grenade, and when it leaves the hand. */
    public static final int USES = 30, WORKS = 10, THROWS = 36, LEAVES = 22;
    /** Ticks until the next shot once a gun has been given another kind of ammo. */
    public static final int LOADS = 21;
    /** For so many ticks something that is to be used waits for the hands to be free. */
    private static final int WISHES = 15;
    /** The longest a powerup can work, however many of them one uses, ticks. */
    static final int LONGEST = 60 * Motion.RATE;
    /** The kinetic ammo one begins with, and the most of each kind one picks up; under so much of it, one more turns up every so many ticks. */
    public static final int START = 300, POUCH = 600;
    static final int CREEPS_UNDER = 90, CREEPS_EVERY = Motion.RATE / 5;
    /** What {@link Body#creep} is where no ammo turns up by itself, and where nothing at all is used up. */
    static final int NEVER = 255, FREE = 254;
    /** With the gun at the eye one goes at this share of one's speed. */
    static final double AIMING = 0.6;
    /** At the eye a gun strays by this share of what it does from the hip; one that fires a charge of shot does not care. */
    private static final double AIMED = 0.6;
    /** What a gun with a scope strays from the hip, degrees. */
    private static final double BLIND = 2.2;

    /** One tick. {@code pressed}: the buttons that were not down before; {@code busy}: the hands are needed to climb. */
    static void step(Body s, Keys in, int pressed, boolean busy) {
        s.used = s.threw = null;
        s.dropped = null;
        if (s.shove > 0) s.shove--;
        if (s.wait > 0) s.wait--;
        for (int i = 0; i < s.boosts.length; i++) if (s.boosts[i] > 0) s.boosts[i]--;
        creeps(s);
        int ask = in.ask == s.asked ? 0 : in.ask;
        s.asked = in.ask;
        if (s.down) {
            s.raised = s.change = s.reload = s.uses = s.wish = 0;
            return;
        }
        if (ask != 0) asked(s, ask);
        if (in.gun != s.gun && in.gun < GUNS && s.guns[in.gun] != null) {
            up(s, in.gun);
        } else if (s.change > 0) {
            s.change--;
        }
        if (busy) {
            s.raised = Math.max(0, s.raised - 32);
            s.uses = 0;
            return;
        }
        if ((pressed & Keys.SHOVE) != 0 && s.shove == 0) {
            s.shove = SHOVE_EVERY;
            s.uses = 0;
        }
        use(s);
        Gun g = s.held();
        boolean free = s.change == 0 && s.uses == 0 && !shoving(s);
        if (free) reload(s, in, pressed, g);
        double step = 255 / (g.raise() * Motion.RATE);
        if (in.has(Keys.AIM) && free && s.reload == 0) {
            s.raised = (int) Math.min(255, s.raised + Math.ceil(step));
        } else {
            s.raised = (int) Math.max(0, s.raised - Math.ceil(step * 2));
        }
        if (in.has(Keys.FIRE) && free && s.reload == 0 && s.wait == 0 && s.dash == 0 && s.loaded[s.gun] > 0) {
            s.shots = s.shots + 1 & 0xFFFF;
            if (g.kind.launches()) s.launched = s.launched + 1 & 255;
            s.loaded[s.gun]--;
            s.wait = g.every(s.shots);
        }
    }

    /** A little kinetic ammo by itself for whoever has next to none: enough for one shot of some gun of theirs at least. */
    private static void creeps(Body s) {
        if (s.creep >= FREE) return;
        int shot = Integer.MAX_VALUE;
        for (Gun g : s.guns) if (g != null) shot = Math.min(shot, g.kind.ammo);
        if (s.ammo[0] >= Math.max(CREEPS_UNDER, shot)) {
            s.creep = 0;
        } else if (++s.creep >= CREEPS_EVERY) {
            s.creep = 0;
            s.ammo[0]++;
        }
    }

    /** Gun {@code i} comes up in place of the one that is. */
    private static void up(Body s, int i) {
        s.gun = i;
        s.change = s.held().change();
        s.raised = s.reload = s.wait = s.uses = 0;
    }

    private static void reload(Body s, Keys in, int pressed, Gun g) {
        int left = s.loaded[s.gun];
        if (s.reload > 0) {
            if ((pressed & Keys.FIRE) != 0 && left > 0) {
                s.reload = 0;
                return;
            }
            s.reload = Math.max(0, s.reload - (s.has(Item.RELOAD) ? 2 : 1));
            if (s.reload > 0) return;
            int n = g.magazine - left;
            if (s.creep != FREE) {
                n = Math.min(n, s.pouch() / g.kind.ammo);
                s.ammo[s.loads().ordinal()] -= n * g.kind.ammo;
            }
            s.loaded[s.gun] += n;
        } else if (left < g.magazine && (in.has(Keys.RELOAD) || left == 0 && s.wait == 0)) {
            if (left == 0 && !shot(s, s.loads(), g)) {
                for (int i = 0; i < Ammo.KINDS; i++) if (s.ammo[i] > s.pouch()) s.loads[s.gun] = Ammo.of(i);
            }
            if (shot(s, s.loads(), g)) s.reload = g.reloads();
        }
    }

    /** Whether they have enough of {@code kind} for one shot of {@code g}. */
    private static boolean shot(Body s, Ammo kind, Gun g) {
        return s.creep == FREE || s.ammo[kind.ordinal()] >= g.kind.ammo;
    }

    // ---- the pockets

    /** Something was asked of them ({@link Keys#ask}). All but the using of something is done at once. */
    private static void asked(Body s, int ask) {
        if (ask >= Keys.DROP_GUN) {
            away(s, ask - Keys.DROP_GUN, false);
        } else if (ask >= Keys.STOW_GUN) {
            away(s, ask - Keys.STOW_GUN, true);
        } else if (ask >= Keys.DROP_SLOT) {
            int i = ask - Keys.DROP_SLOT;
            if (i >= SLOTS || s.bag[i] == null || s.creep == FREE) return;
            s.dropped = s.bag[i].gun() != null ? s.bag[i] : Slot.of(s.bag[i].item(), 1);
            s.bag[i] = s.bag[i].gun() != null ? null : s.bag[i].less();
        } else if (ask >= Keys.USE_SLOT) {
            if (ask - Keys.USE_SLOT >= SLOTS) return;
            s.wish = ask - Keys.USE_SLOT + 1;
            s.wishes = WISHES;
        } else if (ask - Keys.LOAD < Ammo.KINDS) {
            load(s, Ammo.of(ask - Keys.LOAD));
        }
    }

    /** Another kind of ammo into the gun in hand: as many shots of it as there were of the last, which go back to the rest of theirs. */
    private static void load(Body s, Ammo kind) {
        Gun g = s.held();
        if (kind == s.loads() || !shot(s, kind, g)) return;
        if (s.creep != FREE) {
            int one = g.kind.ammo, n = Math.min(s.loaded[s.gun], s.ammo[kind.ordinal()] / one);
            s.ammo[s.loads().ordinal()] += s.loaded[s.gun] * one;
            s.ammo[kind.ordinal()] -= n * one;
            s.loaded[s.gun] = n;
        }
        s.loads[s.gun] = kind;
        s.wait = Math.max(s.wait, LOADS);
    }

    /** Gun {@code i} goes into the bag or onto the ground. The last one stays where it is. */
    private static void away(Body s, int i, boolean bag) {
        if (i >= GUNS || s.guns[i] == null) return;
        int next = (i + 1) % GUNS;
        if (s.guns[next] == null) next = (i + 2) % GUNS;
        int at = bag ? s.room() : -1;
        if (s.guns[next] == null || (bag ? at < 0 : s.creep == FREE)) return;
        Slot l = Slot.of(s.guns[i], s.loaded[i], s.loads[i]);
        if (bag) s.bag[at] = l;
        else s.dropped = l;
        s.hold(i, null);
        if (i == s.gun) up(s, next);
    }

    /** Go on with what is being used, or begin with what is to be used next. */
    private static void use(Body s) {
        if (s.uses > 0) {
            Item i = s.using();
            int at = s.using & 15;
            if (--s.uses != (i.grenade() ? LEAVES : WORKS)) return;
            Slot l = s.bag[at];
            if (l == null || l.item() != i) {
                // (it was laid down again meanwhile)
                s.uses = 0;
                return;
            }
            if (s.creep != FREE) s.bag[at] = l.less();
            if (i.grenade()) {
                s.threw = i;
                s.launched = s.launched + 1 & 255;
            } else {
                s.used = i;
                if (i.lasts > 0) s.boosts[i.ordinal()] = Math.min(LONGEST, s.boosts[i.ordinal()] + i.lasts);
            }
        } else if (s.wish > 0) {
            int at = s.wish - 1;
            Slot l = s.bag[at];
            if (l != null && (s.change > 0 || shoving(s))) {
                if (--s.wishes == 0) s.wish = 0;
                return;
            }
            s.wish = 0;
            if (l == null) return;
            if (l.gun() != null) {
                draw(s, at, l);
            } else {
                s.uses = l.item().grenade() ? THROWS : USES;
                s.using = at | l.item().ordinal() << 4;
            }
        }
    }

    /** The spare gun {@code l} out of slot {@code at}, into an empty hand if there is one, else in place of the one that is up. */
    private static void draw(Body s, int at, Slot l) {
        int hand = s.hand();
        if (hand < 0) {
            s.bag[at] = Slot.of(s.held(), s.loaded[s.gun], s.loads());
            s.hold(s.gun, l);
            up(s, s.gun);
        } else {
            s.bag[at] = null;
            s.hold(hand, l);
        }
    }

    // ---- where a shot goes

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
        double stray = Math.toRadians(n > 1 ? g.spread : g.kind.scope() ? g.spread + (BLIND - g.spread) * (1 - aim) : g.spread * (1 - (1 - AIMED) * aim));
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
