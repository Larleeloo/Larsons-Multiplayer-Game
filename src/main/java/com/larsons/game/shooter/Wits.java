package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;

import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * How somebody plays whom the program runs ({@code mp/Bot}), so that the looter-shooter can be tried without fifteen
 * friends, and so that a computer can play hundreds of runs to find out how hard it is. They shoot at what they see, not
 * all too well, step aside of what is thrown at them, keep out of reach, get out of the way of what a monster is about to do, shove what comes too near, help up whoever is
 * down, take the better gun, load what the monster before them likes least, fetch ammo and items where they lie about, use
 * those when they need them, throw a grenade where several stand together, and go where the player goes whom they follow. They
 * press the keys anyone has, and know no more of the others than their own copy of the room shows.
 */
public final class Wits {

    /** What they are after: nothing, a friend who is down, a gun, a door, whom they follow, a monster they do not see, a box of ammo, an item. */
    private static final int NOTHING = 0, FRIEND = 1, GUN = 2, DOOR = 3, FOLLOW = 4, HUNT = 5, AMMO = 6, ITEM = 7;
    /** From how far they take on a monster, metres. */
    private static final double SEES = 45;
    /** What is so much higher or lower is on another floor, metres. */
    private static final double FLOOR = 1.8;
    /** So long at most they pick from what lies about once a room is cleared, seconds; then they go to a door. */
    private static final double LOOKS_ROUND = 25;
    /** Nearer than this they fire no rocket, metres: from here on it hurts them only a little. */
    private static final double ROCKETS = 8;
    /** With less ammo than this they fetch some even in a fight; with less than that when there is nobody to fight. */
    private static final int SHORT = 60, ENOUGH = 280;

    private final Random random;
    /** How far off they aim at worst, radians; how quick they are to turn; how often they go for the head; how much of what is thrown they see come. */
    private final double poor, quick, heads, alert;
    private final Keys keys = new Keys();
    private final Trail.Spot spot = new Trail.Spot(), other = new Trail.Spot();
    private final Bvh.Hit hit = new Bvh.Hit();

    private Play play;
    private CompletableFuture<Paths> paths;
    /** Whose lead they follow (their place; -1: nobody's), and seconds in this room, and since its phase changed. */
    private int leader = -1, phase = -1;
    private double time, since, patience;

    private int goal;
    private double goalX, goalY, goalZ, near;
    private int friend = -1, gun = -1;
    private double plans;
    /** The way there: its places, which of them is next, and where it was meant to lead. */
    private Paths.Way way;
    private int leg;
    private double wayX, wayZ, ways;
    /** For how long they have got no farther; until they jump at it again; which way they go round it, and for how long. */
    private double stuck, stuckX, stuckZ, again, round, aside;
    /** How far straight ahead of them the way goes, metres; until they slide again, and for how long they do now. */
    private double ahead, slides = 4, low;
    /** Out of the way of what is thrown at them: which way, and for how long; and until they jump again in the air (-1: they do not). */
    private double dodgeX, dodgeZ, dodges, dash = -1;
    /** How many monsters are within three metres of them. */
    private int crowd;

    private double yaw, pitch;
    /** Buttons pressed since the last tick took them, what they ask of their pockets ({@link Keys#ask}), and the gun they want in hand. */
    private int tap, ask, slot;
    /** Until they think about what is in their pockets again, and about the kind of ammo; and at whom they are throwing a grenade (-1: at nobody). */
    private double pockets = 3, kinds = 1;
    private int target = -1;
    /** Whom they fight (a monster's place, -1: nobody), since when, when they saw one last, until they look round again. */
    private int foe = -1;
    private double fights, saw, looks;
    /** Seconds until they fire, for how many more they keep the trigger down, how far off they aim, and whether they aim at the head. */
    private double wait, offYaw, offPitch;
    private boolean head;
    /** Which way they go in a fight, for how long, and which way round. */
    private double wayFX, wayFZ, steps, turns;
    private int step = 1;

    /** One of the usual sort: some better, some worse. */
    public Wits(long seed) {
        this(seed, 0.35 + 0.5 * new Random(seed * 31 + 7).nextDouble());
    }

    /** {@code skill}: 0 has hardly held a mouse, 0.5 plays now and then, 1 plays every day. */
    public Wits(long seed, double skill) {
        random = new Random(seed * 7919 + 5);
        poor = Math.toRadians(4.2 - 3.0 * skill);
        quick = 5 + 7 * skill;
        heads = 0.05 + 0.45 * skill;
        alert = 0.25 + 0.6 * skill;
        patience = 2 + random.nextDouble() * 3;
    }

    /** Go where the player in place {@code number} goes (-1: where the others go). */
    public void follow(int number) {
        leader = number;
    }

    /** What they ask for in {@code p}, {@code dt} seconds after the last time. The same keys each time. */
    public Keys think(Play p, double dt) {
        Body b = p.now();
        if (play != p) enter(p, b);
        if (phase != p.phase()) {
            phase = p.phase();
            since = 0;
        }
        time += dt;
        since += dt;
        keys.buttons = keys.on = 0;
        keys.gun = slot = b.guns[slot] != null ? slot : b.gun;
        if (!p.stands() || phase == Arena.LOST) {
            tap = ask = 0;
            return keys(b, 0, 0);
        }
        look(p, b, dt);
        if ((plans -= dt) <= 0) {
            plans = 0.2 + random.nextDouble() * 0.1;
            plan(p, b);
        }
        double mx = 0, mz = 0;
        if (goal != NOTHING) {
            double dx = goalX - b.x, dz = goalZ - b.z;
            // (what is to be taken or helped up has to be within a hand's reach, and before their eyes)
            boolean reach = goal == GUN || goal == FRIEND || goal == AMMO || goal == ITEM;
            if (dx * dx + dz * dz > near * near || Math.abs(goalY - b.y) > (reach ? 1.2 : FLOOR)) {
                walk(p, b, dt);
                mx = wayX2;
                mz = wayZ2;
            }
        }
        if (foe >= 0) {
            fight(p, b, dt);
            step(p, b, dt);
            // (to a friend one goes through whatever is there, and to ammo when there is none left)
            double k = goal == FRIEND ? 0.8 : goal == AMMO ? 0.7 : goal == NOTHING ? 0 : 0.2;
            mx = mx * k + wayFX * (1 - k);
            mz = mz * k + wayFZ * (1 - k);
        } else {
            if (mx * mx + mz * mz > 0.01) {
                turn(Math.atan2(mx, mz), -0.03, dt);
                if (goal != NOTHING) keys.buttons |= Keys.SPRINT;
            } else if (goal == GUN || goal == FRIEND) {
                turn(Math.atan2(goalX - b.x, goalZ - b.z), -0.6, dt);
            } else {
                turn(yaw + turns * dt * 40, -0.02, dt);
                if (random.nextDouble() < dt * 0.4) turns = (random.nextDouble() - 0.5) * 0.12;
            }
            Gun g = b.held();
            if (b.loaded[b.gun] < g.magazine * 0.6 && time - saw > 1) keys.buttons |= Keys.RELOAD;
        }
        hands(p, b);
        pockets(p, b, dt);
        if (aside > 0) {
            aside -= dt;
            double x = mx * 0.3 - mz * round, z = mz * 0.3 + mx * round;
            mx = x;
            mz = z;
        }
        if (beware(p, b)) {
            mx = outX;
            mz = outZ;
            // (nobody looks down their sights then)
            keys.buttons &= ~Keys.AIM;
        } else if (dodge(p, b, dt)) {
            mx = dodgeX;
            mz = dodgeZ;
        }
        feet(p, b, mx, mz, dt);
        double l = Math.hypot(mx, mz);
        return l > 1 ? keys(b, mx / l, mz / l) : keys(b, mx, mz);
    }

    /** A tick has been played with what they asked for: what they had pressed for a moment is let go. */
    public void taken() {
        tap = 0;
        if (keys.ask != 0) ask = 0;
    }

    private void press(int button) {
        tap |= button;
    }

    /** Push along (mx, mz), whichever way they look. */
    private Keys keys(Body b, double mx, double mz) {
        double s = Math.sin(yaw), c = Math.cos(yaw);
        keys.yaw = (float) yaw;
        keys.pitch = (float) pitch;
        keys.ahead = (float) (mx * s + mz * c);
        keys.side = (float) (mz * s - mx * c);
        // (a button that was down in the last tick has to come up before it can be pressed again)
        keys.buttons |= tap & ~b.buttons;
        keys.ask = b.asked == 0 ? ask : 0;
        return keys;
    }

    private void enter(Play p, Body b) {
        play = p;
        yaw = b.yaw;
        pitch = 0;
        goal = NOTHING;
        way = null;
        ways = 0;
        foe = -1;
        time = since = saw = goes = 0;
        phase = -1;
        slot = b.gun;
        ask = 0;
        target = -1;
        // (made on the host already, if they play in its own process; elsewhere it takes a moment)
        paths = CompletableFuture.supplyAsync(() -> Paths.of(p.room));
    }

    // ---- what they are after

    private void plan(Play p, Body b) {
        int before = goal;
        goal = NOTHING;
        friend = gun = -1;
        pick(p, b);
        double least = 30;
        for (int i = 0; i < Arena.SEATS; i++) {
            if (!p.stat(i).there || p.stat(i).state != Arena.DOWN || !p.player(i, spot)) continue;
            double d = Math.hypot(spot.x - b.x, spot.z - b.z);
            if (d >= least || nearer(p, i, spot.x, spot.z, d)) continue;
            least = d;
            friend = i;
            to(FRIEND, spot.x, spot.y, spot.z, 1.4);
        }
        if (goal != NOTHING) return;
        boolean over = phase == Arena.CLEAR;
        if (b.all() < SHORT && (!over || since < LOOKS_ROUND) && box(p, b, 1e9, true)) return;
        // (the others are not kept waiting for ever for a gun that cannot be had)
        double far = over ? since < LOOKS_ROUND ? 30 : 0 : foe < 0 ? 12 : 0;
        int meant = p.meant();
        for (int i = 0; i < Arena.THINGS; i++) {
            Loot l = p.loot(i);
            if (l == null || l.gun() == null || since < 0.5 || !better(b, l.gun())) continue;
            double d = Math.hypot(l.x() - b.x, l.z() - b.z);
            if (d >= far || nearer(p, -1, l.x(), l.z(), d)) continue;
            far = d;
            gun = i;
            // (right up to it, if another one lies nearer)
            to(GUN, l.x(), l.y(), l.z(), meant == 0 || meant == Arena.LOOT + i ? 0.9 : 0.15);
        }
        if (goal != NOTHING) return;
        if (item(p, b, over ? since < LOOKS_ROUND ? 40 : 0 : foe < 0 ? 25 : 6)) return;
        // (once it is over they take along what they can carry)
        if (foe < 0 && b.all() < (over ? Hands.POUCH * 0.9 : ENOUGH) && box(p, b, over ? since < LOOKS_ROUND ? 60 : 0 : 35, false)) return;
        boolean led = leader >= 0 && leader != p.number && p.player(leader, spot);
        double away = led ? Math.hypot(spot.x - b.x, spot.z - b.z) : 0;
        boolean floors = led && Math.abs(spot.y - b.y) > FLOOR;
        if (over || phase == Arena.GATE) {
            int d = door(p, led);
            if (d >= 0) {
                Layout.Gate g = p.room.gates.get(p.doors().get(d).gate());
                double side = ((p.number * 5 + 2) % 7 - 3) * 0.45;
                double fx = Math.sin(g.yaw()), fz = Math.cos(g.yaw());
                to(DOOR, g.x() + fx * 1.7 - fz * side, g.y(), g.z() + fz * 1.7 + fx * side, 0.7);
            } else if (led && (away > 5 || floors)) {
                to(FOLLOW, spot.x, spot.y, spot.z, 4);
            }
            return;
        }
        if (phase != Arena.FIGHT || foe >= 0) return;
        if (led && (away > 13 || floors)) {
            to(FOLLOW, spot.x, spot.y, spot.z, 7);
        } else if (p.left() > 0 && (p.left() <= 4 && time - saw > 1 || time - saw > 6)) {
            // nobody comes: go and look for them
            double least2 = 1e9;
            for (int i = 0; i < Arena.MONSTERS; i++) {
                if (!p.monster(i, spot) || Monster.kind(spot.is) == Monster.Kind.DUMMY || Monster.gone(Monster.state(spot.is))) continue;
                double d = Math.hypot(spot.x - b.x, spot.z - b.z) * (before == HUNT && Math.hypot(spot.x - goalX, spot.z - goalZ) < 3 ? 0.7 : 1);
                if (d >= least2) continue;
                least2 = d;
                to(HUNT, spot.x, spot.y, spot.z, 1.5);
            }
        }
    }

    /** Go for the nearest box of ammo that is less than {@code far} away, unless somebody else is nearer to it - but not if they {@code lack} it. */
    private boolean box(Play p, Body b, double far, boolean lack) {
        boolean any = false;
        for (int i = 0; i < Arena.THINGS; i++) {
            Loot l = p.loot(i);
            if (l == null || !l.box() || b.ammo[l.loads().ordinal()] >= Hands.POUCH) continue;
            double d = Math.hypot(l.x() - b.x, l.z() - b.z) + 3 * Math.abs(l.y() - b.y);
            if (d >= far || !lack && nearer(p, -1, l.x(), l.z(), d)) continue;
            far = d;
            any = true;
            to(AMMO, l.x(), l.y(), l.z(), 0.4);
        }
        return any;
    }

    /** Go for the nearest item that is less than {@code far} away and that they have room for, unless somebody else is nearer to it. */
    private boolean item(Play p, Body b, double far) {
        boolean any = false;
        for (int i = 0; i < Arena.THINGS; i++) {
            Loot l = p.loot(i);
            if (l == null || l.item() == null || b.room(l.item()) < 0) continue;
            double d = Math.hypot(l.x() - b.x, l.z() - b.z) + 3 * Math.abs(l.y() - b.y);
            if (d >= far || nearer(p, -1, l.x(), l.z(), d)) continue;
            far = d;
            any = true;
            to(ITEM, l.x(), l.y(), l.z(), 0.4);
        }
        return any;
    }

    private void to(int what, double x, double y, double z, double near) {
        goal = what;
        goalX = x;
        goalY = y;
        goalZ = z;
        this.near = near;
    }

    /** Whether another player on their feet, not {@code but}, is nearer to (x, z) than {@code d}. */
    private boolean nearer(Play p, int but, double x, double z, double d) {
        for (int i = 0; i < Arena.SEATS; i++) {
            if (i == but || i == p.number || !p.stat(i).there || p.stat(i).state != Arena.UP || !p.player(i, other)) continue;
            if (Math.hypot(other.x - x, other.z - z) < d - 0.5) return true;
        }
        return false;
    }

    /** The door they go to (-1: none yet): where the one they follow waits, or where most of the others do. */
    private int door(Play p, boolean led) {
        int n = p.doors().size(), best = -1;
        for (int i = 0; i < n; i++) if (p.doors().get(i).gate() >= p.room.gates.size()) return -1;
        if (n == 0) return -1;
        if (led) {
            for (int i = 0; i < n; i++) if (Door.before(p.room.gates.get(p.doors().get(i).gate()), spot.x, spot.y, spot.z)) return i;
            return -1;
        }
        for (int i = 0; i < n; i++) if (p.waiting(i) > 0 && (best < 0 || p.waiting(i) > p.waiting(best))) best = i;
        return best >= 0 ? best : since > patience ? p.place.visit() * 7 % n : -1;
    }

    /** What a gun is worth to them: what it does in a second, less of that where it takes a better hand than theirs, and more where it is for several at once. */
    private static double worth(Gun g) {
        return g.worth() * switch (g.kind) {
            case SHOTGUN -> 0.8;
            case SNIPER -> 0.9;
            case ROCKET -> 1.6;
            default -> 1;
        };
    }

    /** Whether they would rather have {@code g} than the poorest they carry. */
    private static boolean better(Body b, Gun g) {
        int worst = worst(b);
        return worst < 0 || worth(g) > worth(b.guns[worst]) * 1.12;
    }

    /** The hand with the poorest gun they carry; -1: they have room for one more. */
    private static int worst(Body b) {
        int worst = 0;
        for (int i = 0; i < Hands.GUNS; i++) {
            if (b.guns[i] == null) return -1;
            if (worth(b.guns[i]) < worth(b.guns[worst])) worst = i;
        }
        return worst;
    }

    /** Which gun they want in hand: the best for as far as the monster is; and when there is none about, whichever wants reloading. */
    private void pick(Play p, Body b) {
        boolean one = foe >= 0 && p.monster(foe, spot);
        if (!one && time - saw > 1.5) {
            for (int i = 0; i < Hands.GUNS; i++) {
                Gun g = b.guns[i];
                if (g == null || b.loaded[i] >= g.magazine * 0.6 || b.ammo[b.loads[i].ordinal()] < g.kind.ammo && (b.loaded[i] > 0 || !feeds(b, g))) continue;
                slot = i;
                return;
            }
        }
        double far = one ? Math.hypot(spot.x - b.x, spot.z - b.z) : 9, most = -1;
        int best = b.gun, beside = one ? beside(p, spot.x, spot.z) : 0;
        for (int i = 0; i < Hands.GUNS; i++) {
            Gun g = b.guns[i];
            if (g == null) continue;
            double v = worth(g) * switch (g.kind) {
                case SHOTGUN -> Math.max(0.1, Math.min(1.3, (17 - far) / 7));
                case SMG -> Math.max(0.5, Math.min(1.2, (32 - far) / 16));
                case SNIPER -> Math.max(0.25, Math.min(1.4, far / 12));
                // (it does not ask who fired it, and what it costs is for more than one of them)
                case ROCKET -> beside < 1 || far < ROCKETS + (i == b.gun ? 0 : 2) ? 0.05 : 0.6 + 0.6 * Math.min(4, beside);
                default -> 1.1;
            };
            if (b.loaded[i] == 0) v *= !feeds(b, g) ? 0.01 : foe >= 0 ? 0.6 : 0.95;
            if (i == b.gun) v *= 1.25;
            if (v <= most) continue;
            most = v;
            best = i;
        }
        slot = best;
    }

    /** How many more monsters stand about the one at (x, z), near enough for one blast. */
    private int beside(Play p, double x, double z) {
        int n = -1;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (p.monster(i, spot) && Monster.kind(spot.is) != Monster.Kind.DUMMY && !Monster.gone(Monster.state(spot.is)) && Math.hypot(spot.x - x, spot.z - z) < 4) n++;
        }
        return Math.max(0, n);
    }

    /** Whether they have enough of any kind of ammo for a shot of it. */
    private static boolean feeds(Body b, Gun g) {
        for (int n : b.ammo) if (n >= g.kind.ammo) return true;
        return false;
    }

    // ---- the way there

    private double wayX2, wayZ2;

    /** Along the way to the goal, into {@code wayX2, wayZ2}. */
    private void walk(Play p, Body b, double dt) {
        Paths at = paths.isDone() && !paths.isCompletedExceptionally() ? paths.join() : null;
        double tx = goalX, tz = goalZ;
        if (at != null) {
            ways -= dt;
            if (ways <= 0 || Math.hypot(goalX - wayX, goalZ - wayZ) > 1.3) {
                ways = 1.5 + random.nextDouble();
                int a = at.at(b.x, b.y, b.z), g = at.at(goalX, goalY, goalZ);
                way = a < 0 || g < 0 ? null : at.route(a, g, 60_000);
                leg = 0;
                wayX = goalX;
                wayZ = goalZ;
            }
            if (way == null && Math.hypot(goalX - b.x, goalZ - b.z) < near) {
                // right above or below, and no way there: wait
                wayX2 = wayZ2 = stuck = 0;
                return;
            }
            if (way != null) {
                int here = at.at(b.x, b.y, b.z), n = way.places().length;
                if (here >= 0 && b.ground) {
                    int on = leg;
                    for (int i = leg; i < Math.min(n, leg + 16); i++) {
                        if (i > leg && way.how()[i] != Paths.WALK) {
                            // up or down from the edge
                            int e = way.places()[i - 1];
                            if (on == i - 1 && Math.hypot(at.x(e) - b.x, at.z(e) - b.z) < 0.55) on = i;
                            break;
                        }
                        if (at.straight(here, way.places()[i])) on = i;
                    }
                    leg = on;
                }
                int q = way.places()[Math.min(leg, n - 1)];
                if (leg < n - 1 || Math.hypot(at.x(q) - b.x, at.z(q) - b.z) > 0.4) {
                    tx = at.x(q);
                    tz = at.z(q);
                }
                if (way.how()[Math.min(leg, n - 1)] == Paths.CLIMB && at.y(q) > b.y + 0.5 && b.ground && again <= 0) {
                    press(Keys.JUMP);
                    again = 0.7;
                }
            }
        }
        double dx = tx - b.x, dz = tz - b.z, l = Math.max(0.05, Math.hypot(dx, dz));
        ahead = at == null ? 0 : l;
        wayX2 = dx / l;
        wayZ2 = dz / l;
        if ((stuck += dt) > 1.1) {
            if (Math.hypot(b.x - stuckX, b.z - stuckZ) < 0.7) {
                press(Keys.JUMP);
                aside = 0.35 + random.nextDouble() * 0.6;
                round = random.nextBoolean() ? 1 : -1;
                ways = 0;
            }
            stuck = 0;
            stuckX = b.x;
            stuckZ = b.z;
        }
    }

    // ---- the feet

    private void feet(Play p, Body b, double mx, double mz, double dt) {
        double speed = b.speed(), pushes = Math.hypot(mx, mz);
        again -= dt;
        if (dash >= 0 && (dash -= dt) < 0 && !b.ground && b.dashes > 0) press(Keys.JUMP);
        if (b.climb > 0 || pushes < 0.1) return;
        if (b.ground && speed < 1.1 && pushes > 0.5 && again <= 0 && wall(p, b, mx / pushes, mz / pushes, 0.6, 0.6) < 0.6) {
            press(Keys.JUMP);
            again = 0.8;
        }
        // a slide, when there is nothing else to do and room for it
        if (foe < 0 && b.ground && speed > 6 && b.slide == 0 && ahead > 6.5 && (slides -= dt) <= 0) {
            low = 0.8;
            slides = 5 + random.nextDouble() * 9;
        }
        if (low > 0) {
            low = foe < 0 && speed > 2.5 ? low - dt : 0;
            keys.buttons |= Keys.CROUCH;
        }
    }

    /** Up, and in the air the way they push: farther than anybody can follow at once. */
    private void dash(Body b) {
        if (!b.ground || b.dashes == 0 || dash >= 0) return;
        press(Keys.JUMP);
        dash = 0.1 + random.nextDouble() * 0.12;
    }

    /** Whether something is about to hit them, and they saw it come: then they step to where it does not. */
    private boolean dodge(Play p, Body b, double dt) {
        if (dodges > 0) {
            dodges -= dt;
            return true;
        }
        double now = p.moment() / Trail.TICK;
        for (Bolt o : p.bolts()) {
            // (each is seen, or it is not)
            if (!o.flies(now) || (o.number * 0x9E3779B1 + p.number * 0x5bd1e995 >>> 16) / 65536.0 > alert) continue;
            double x = b.x - o.x(now), z = b.z - o.z(now), fast = Math.max(1e-6, Math.hypot(o.vx, o.vz)), in = (x * o.vx + z * o.vz) / (fast * fast);
            if (in < 0 || in > 0.8 || Math.abs(o.y(now) + o.vy * in - b.y - 0.9) > 1.3) continue;
            // (how far to its right it passes them)
            double off = (x * o.vz - z * o.vx) / fast;
            if (Math.abs(off) > 0.8) continue;
            double side = off >= 0 ? 1 : -1, sx = o.vz / fast, sz = -o.vx / fast;
            if (wall(p, b, sx * side, sz * side, 0.7, 1.3) < 1.3) side = -side;
            dodgeX = sx * side;
            dodgeZ = sz * side;
            dodges = in + 0.05;
            if (in < 0.35) dash(b);
            return true;
        }
        return false;
    }

    /** What each monster is doing, and since when; and the last wave that ran out over the ground: from where, since when, and whether they saw it (0: there is none). */
    private final int[] does = new int[Arena.MONSTERS];
    private final double[] began = new double[Arena.MONSTERS];
    private double waveX, waveZ, waved;
    private double outX, outZ;
    /** Until when they still go that way, and whether they are down on their knees: nobody stands up in the very moment in which a blow falls. */
    private double goes;
    private boolean ducks;

    /** Whether they see what the one in place {@code i} is up to; each time anew. {@code large}: it can hardly be overlooked. */
    private boolean notices(Play p, int i, boolean large) {
        long h = (Double.doubleToLongBits(began[i]) ^ i * 0x9E3779B97F4A7C15L ^ p.number * 0x5bd1e995L) * 0xBF58476D1CE4E5B9L;
        return ((h ^ h >>> 31) >>> 40) / (double) (1 << 24) < (large ? Math.min(0.97, 1.4 * alert - 0.05) : alert);
    }

    /** Whether one of the monsters is about to do something that would hit them where they are, and they have seen it: then ({@code outX}, {@code outZ}) is the way out of it. */
    private boolean beware(Play p, Body b) {
        double worst = 0;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!p.monster(i, spot)) {
                does[i] = -1;
                continue;
            }
            Monster.Kind k = Monster.kind(spot.is);
            int state = Monster.state(spot.is), was = does[i];
            if (state != was) {
                boolean seen = was >= 0 && notices(p, i, true);
                does[i] = state;
                began[i] = time;
                if (k.boss() && (was == Monster.SLAM || was == Monster.LEAP) && seen) {
                    waveX = spot.x;
                    waveZ = spot.z;
                    waved = time;
                }
            }
            if (state == Monster.WALK || k == Monster.Kind.DUMMY) continue;
            double x = b.x - spot.x, z = b.z - spot.z, d = Math.max(0.01, Math.hypot(x, z)), ago = (time - began[i]) * Motion.RATE;
            if (d > 28 || !notices(p, i, k.boss())) continue;
            // (how far they are before it, and to its left)
            double s = Math.sin(spot.yaw), c = Math.cos(spot.yaw), on = x * s + z * c, left = x * c - z * s, away = 0, aside = 0;
            switch (state) {
                case Monster.STRIKE, Monster.SPIN -> {
                    away = k.boss() && on > -1 && d < 6.6 || k == Monster.Kind.GRAVEDIGGER && d < 4.1 ? 3 : 0;
                    if (away > 0 && ago > 6 && d < 5.8) dash(b);
                }
                case Monster.SWELL -> away = d < 5 ? 3 : 0;
                case Monster.SCREAM -> away = d > 4.5 && d < 13.5 ? 1 : 0;
                case Monster.SWEEP -> {
                    // out of it, or down under it
                    away = d < 6.8 ? 2 : 0;
                    if (away > 0 && ago > 22 && d < 6.4 && b.ground) keys.buttons |= Keys.CROUCH;
                }
                case Monster.EMERGE -> {
                    away = d < 7 ? 3 : 0;
                    if (away > 0 && ago > 12) dash(b);
                }
                case Monster.REAP -> {
                    aside = on > -1 && on < 8.4 && Math.abs(left) < 2 ? 3 : 0;
                    if (aside > 0 && ago > 36) dash(b);
                }
                case Monster.PAW, Monster.CHARGE -> {
                    aside = on > -1 && Math.abs(left) < 3 ? 4 : 0;
                    if (state == Monster.CHARGE && aside > 0 && on < 7) dash(b);
                }
                case Monster.DRILL -> {
                    aside = on > -1 && on < 14 && Math.abs(left) < 2.6 ? 4 : 0;
                    if (aside > 0 && ago > 40 && on < 6) dash(b);
                }
                case Monster.LEAP -> {
                    // (it comes down where they were when it took off)
                    aside = k.boss() ? 3 : d < 7 && on > 0 ? 1.2 : 0;
                    if (aside > 0 && (k.boss() ? ago > 56 && d < 9 : ago > 12 && d < 5)) dash(b);
                }
                case Monster.DRAIN -> {
                    away = Monster.prey(spot.is) == p.number && d < 9.5 ? 1.5 : 0;
                    if (away > 0 && ago > 14 && d > 5) dash(b);
                }
                case Monster.SLAM -> {
                    away = d < 5.5 ? 3 : 0;
                    if (away > 0 && ago > 8) dash(b);
                }
                case Monster.AIM, Monster.FIRE -> aside = k.boss() ? Math.abs(left) < 4 ? 1.5 : 0 : Monster.prey(spot.is) == p.number && (ago > 26 || state == Monster.FIRE) ? 1 : 0;
                default -> {}
            }
            double v = Math.max(away, aside) / (1 + 0.05 * d);
            if (v <= worst) continue;
            worst = v;
            double side = left >= 0 ? 1 : -1;
            // (which way one jumps from a gun that is aimed at one, nobody can know)
            if (!k.boss() && (state == Monster.AIM || state == Monster.FIRE)) side = (long) (began[i] * 7919) % 2 == 0 ? 1 : -1;
            double gx = away > 0 ? x / d : c * side, gz = away > 0 ? z / d : -s * side;
            // (not into a wall: round to that side of it where there is room)
            if (wall(p, b, gx, gz, 0.7, 1.6) < 1.5) {
                double t = away > 0 ? 1 : 0, ox = away > 0 ? gz * step : -gx, oz = away > 0 ? -gx * step : -gz;
                gx = ox + 0.2 * t * gx;
                gz = oz + 0.2 * t * gz;
            }
            outX = gx;
            outZ = gz;
        }
        if (worst > 0) {
            goes = time + 0.25;
            ducks = (keys.buttons & Keys.CROUCH) != 0;
        } else if (time < goes) {
            worst = 1;
            if (ducks) keys.buttons |= Keys.CROUCH;
        }
        if (waved > 0) {
            double d = Math.hypot(b.x - waveX, b.z - waveZ), in = waved + Math.max(0, d - 3.3) / 13 - time;
            if (in < -0.2 || d > 9.5) {
                waved = 0;
            } else if (in < 0.15 && b.ground) {
                press(Keys.JUMP);
                waved = 0;
            }
        }
        return worst > 0;
    }

    /** How far it is to a wall from {@code high} above their feet, along (dx, dz); at most {@code far}. */
    private double wall(Play p, Body b, double dx, double dz, double high, double far) {
        return p.room.ground().rays.hit((float) b.x, (float) (b.y + high), (float) b.z, (float) dx, 0, (float) dz, (float) far, hit) ? hit.t : far;
    }

    /** Which way to go in a fight: away from whatever is near, round whatever is not, and never into a corner. */
    private void step(Play p, Body b, double dt) {
        if ((steps -= dt) > 0) return;
        steps = 0.1 + random.nextDouble() * 0.05;
        if (random.nextInt(14) == 0) step = -step;
        p.monster(foe, spot);
        double fx = spot.x - b.x, fz = spot.z - b.z, far = Math.max(0.01, Math.hypot(fx, fz));
        fx /= far;
        fz /= far;
        Monster.Kind k = Monster.kind(spot.is);
        boolean close = b.held().kind == Gun.Kind.SHOTGUN, large = k.wide > 0.55, dazed = Monster.state(spot.is) == Monster.DAZED;
        double most = close || dazed ? 9 : 16, least = (close || dazed ? 4 : 7) + (large && !dazed ? 2.5 : 0) + (k == Monster.Kind.BLOATED ? 2 : 0);
        double to = far > most ? 0.6 : far < least ? -1 : 0;
        // (round to where its weak spot is, if that is behind it)
        if (k == Monster.Kind.SEXTON) step = -fx * Math.cos(spot.yaw) + fz * Math.sin(spot.yaw) > 0 ? 1 : -1;
        double wx = fx * to - fz * step * 0.9, wz = fz * to + fx * step * 0.9;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, x = Math.sin(a), z = Math.cos(a);
            double v = x * wx + z * wz + 0.35 * (x * wayFX + z * wayFZ);
            double w = wall(p, b, x, z, 0.7, 2.6);
            v -= (2.6 - w) * 0.9;
            sides[i] = v;
        }
        crowd = 0;
        for (int m = 0; m < Arena.MONSTERS; m++) {
            if (!p.monster(m, spot) || Monster.gone(Monster.state(spot.is))) continue;
            double x = spot.x - b.x, z = spot.z - b.z, d = Math.hypot(x, z), wide = Monster.kind(spot.is).wide;
            if (d > 6 + 2 * wide || d < 0.01) continue;
            // (as near as the nearest of it)
            if (wide > 0.55) d = Math.max(0.5, d - wide);
            if (d < 3) crowd++;
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8, on = (Math.sin(a) * x + Math.cos(a) * z) / d;
                if (on > 0.2) sides[i] -= on * 5 / Math.max(1, d);
            }
        }
        double best = -1e9;
        for (int i = 0; i < 16; i++) {
            if (sides[i] <= best) continue;
            best = sides[i];
            wayFX = Math.sin(i * Math.PI / 8);
            wayFZ = Math.cos(i * Math.PI / 8);
        }
    }

    private final double[] sides = new double[16];

    // ---- the hands

    private static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    /** Turn toward {@code to} and {@code up}, as fast as a hand would. */
    private void turn(double to, double up, double dt) {
        double k = Math.min(1, dt * quick), most = 7 * dt;
        yaw = wrap(yaw + Math.max(-most, Math.min(most, wrap(to - yaw) * k)));
        pitch += Math.max(-most, Math.min(most, (up - pitch) * k));
    }

    /** Whom to fight: the nearest monster they can see, looked for now and then. */
    private void look(Play p, Body b, double dt) {
        fights += dt;
        if (foe >= 0 && (!p.monster(foe, spot) || Monster.gone(Monster.state(spot.is)))) {
            foe = -1;
            looks = Math.min(looks, 0.12);
        }
        if ((looks -= dt) > 0) return;
        looks = 0.2 + random.nextDouble() * 0.1;
        double least = SEES;
        int before = foe;
        foe = -1;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!p.monster(i, spot) || Monster.kind(spot.is) == Monster.Kind.DUMMY || Monster.gone(Monster.state(spot.is))) continue;
            Monster.Kind k = Monster.kind(spot.is);
            double dx = spot.x - b.x, dy = spot.y + k.tall * 0.7 - b.eyes(), dz = spot.z - b.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // (what is behind them they notice only once it is near)
            boolean behind = Math.abs(wrap(Math.atan2(dx, dz) - yaw)) > 1.2;
            double v = d * (i == before ? 0.7 : behind ? 1.6 : 1) * presses(p, k);
            if (v > least || behind && d > 9 && i != before) continue;
            // (of what is that large one sees some of it wherever it stands)
            if (hidden(p, b, dx, dy, dz) && (k.tall < 2.2 || hidden(p, b, dx, spot.y + 1 - b.eyes(), dz))) continue;
            least = v;
            foe = i;
        }
        if (foe < 0) return;
        saw = time;
        if (foe != before) {
            fights = 0;
            head = random.nextDouble() < heads;
            wait = 0.12 + random.nextDouble() * 0.2;
        }
    }

    /** Whether something stands before what is so far from their eyes. */
    private boolean hidden(Play p, Body b, double dx, double dy, double dz) {
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return p.room.ground().rays.hit((float) b.x, (float) b.eyes(), (float) b.z, (float) (dx / d), (float) (dy / d), (float) (dz / d), (float) Math.max(0.1, d - 0.4), hit);
    }

    /** How near the one in {@code spot}, a {@code k}, seems to be against how near it is: what is about to do something, or can be hurt right now, comes first. */
    private double presses(Play p, Monster.Kind k) {
        return switch (Monster.state(spot.is)) {
            case Monster.SCREAM, Monster.DRAIN -> Monster.prey(spot.is) == p.number || k == Monster.Kind.BANSHEE ? 0.45 : 0.8;
            case Monster.SWELL, Monster.DAZED, Monster.VENT -> 0.5;
            // (whatever else is near comes before a boss)
            default -> k.boss() ? 1.5 : k == Monster.Kind.BLOATED ? 0.8 : 1;
        };
    }

    private final double[] at = new double[3];

    /** Aim at them, and fire once the gun is about on them. */
    private void fight(Play p, Body b, double dt) {
        if (!p.monster(foe, spot)) return;
        Monster.Kind k = Monster.kind(spot.is);
        // (how far off they are wanders about)
        offYaw += -offYaw * dt * 2 + random.nextGaussian() * poor * Math.sqrt(dt) * 1.8;
        offPitch += -offPitch * dt * 2 + random.nextGaussian() * poor * 0.6 * Math.sqrt(dt) * 1.8;
        // (a weak spot that is open for a moment only is what everybody aims at who knows of it)
        boolean open = k.weak(spot, at), there = head || k.boss() && open && notices(p, foe, true);
        double dx = spot.x - b.x, dy = spot.y + k.tall * 0.6 - b.eyes(), dz = spot.z - b.z;
        if (there || k.shape != null) {
            if (!there) k.body(spot, at);
            dx = at[0] - b.x;
            dy = at[1] - b.eyes();
            dz = at[2] - b.z;
        }
        double flat = Math.max(0.01, Math.hypot(dx, dz));
        double to = Math.atan2(dx, dz), up = Math.atan2(dy, flat);
        turn(to + offYaw, up + offPitch, dt);
        Gun g = b.held();
        double wide = g.kind.scope() ? Math.max(0.008, 0.25 / flat) : Math.max(g.kind.pellets > 1 ? Math.toRadians(g.spread) * 0.8 : 0.03, Math.max(0.42, k.wide * 0.8) / flat);
        double off = Math.max(Math.abs(wrap(to - yaw)), Math.abs(up - pitch) / 1.5);
        if (flat > (k.boss() ? 14 : 9) && g.kind.pellets == 1) keys.buttons |= Keys.AIM;
        wait -= dt;
        if (off < wide && wait <= 0 && (g.kind.pellets == 1 || flat < 16)) keys.buttons |= Keys.FIRE;
        // (nobody fires a rocket at their own feet)
        if (g.kind.launches() && flat < ROCKETS) keys.buttons &= ~Keys.FIRE;
        // (with nothing left in it, it is reloaded by itself; before that only when there is time)
        if (b.loaded[b.gun] < g.magazine * 0.25 && flat > 9) keys.buttons |= Keys.RELOAD;
        if (flat < 2.5 && b.shove == 0 && !k.boss() && Math.abs(wrap(to - yaw)) < 0.9 && Monster.state(spot.is) != Monster.FLOWN) press(Keys.SHOVE);
        else if ((flat < 1.9 || crowd > 2) && b.shove > 0 && random.nextDouble() < dt * 2) dash(b);
    }

    /** Help up, take. */
    private void hands(Play p, Body b) {
        keys.gun = slot;
        if (goal != FRIEND && goal != GUN) return;
        int on = p.meant();
        if (on == 0) return;
        if (goal == FRIEND && on == Arena.FRIEND + friend) {
            keys.on = on;
            keys.buttons |= Keys.USE;
        } else if (goal == GUN && on >= Arena.LOOT && (on == Arena.LOOT + gun || p.loot(on - Arena.LOOT) != null && better(b, p.loot(on - Arena.LOOT).gun()))) {
            // (what is in hand stays there: so it has to be the poorest)
            int worst = worst(b);
            if (worst >= 0 && b.gun != worst) {
                keys.gun = slot = worst;
                return;
            }
            keys.on = on;
            press(Keys.USE);
        }
    }

    // ---- the pockets

    /** Now and then: another kind of ammo, a powerup, a grenade. */
    private void pockets(Play p, Body b, double dt) {
        if (target >= 0) {
            throwing(p, b, dt);
            return;
        }
        if (ask != 0 || b.uses > 0) return;
        if ((kinds -= dt) <= 0) {
            kinds = 1 + random.nextDouble();
            int k = kind(p, b);
            if (k != b.loads().ordinal() && b.reload == 0) {
                ask = Keys.LOAD + k;
                return;
            }
        }
        if ((pockets -= dt) > 0) return;
        pockets = 0.4 + random.nextDouble() * 0.5;
        Pack.Stat me = p.stat(p.number);
        for (int i = 0; i < Hands.SLOTS; i++) {
            Item item = b.bag[i] == null ? null : b.bag[i].item();
            if (item == null || !wants(p, b, me, item)) continue;
            if (item.grenade()) {
                target = foe;
                throwing(p, b, dt);
            }
            ask = Keys.USE_SLOT + i;
            return;
        }
    }

    private boolean wants(Play p, Body b, Pack.Stat me, Item item) {
        boolean fight = phase == Arena.FIGHT && foe >= 0 && p.monster(foe, spot);
        if (item == Item.HEALTH) return me.health < (fight ? 45 : 65) && phase != Arena.GATE;
        if (!fight) return false;
        double x = spot.x, z = spot.z, far = Math.hypot(x - b.x, z - b.z);
        if (item == Item.SHIELD) return me.shield == 0 && (me.health < 80 || crowd > 1);
        if (item.grenade()) {
            if (far < 6 || far > 17) return false;
            return item == Item.ELECTRIC ? Monster.shield(spot.is) > 0 : beside(p, x, z) > 1;
        }
        // (nobody keeps them for ever, and nobody uses them on the last one of a room)
        return p.left() > 5 && !b.has(item) && random.nextDouble() < 0.12;
    }

    /** A grenade leaves the hand a moment after it is taken out: until then they look where it has to go. */
    private void throwing(Play p, Body b, double dt) {
        if (!p.monster(target, spot) || ask == 0 && b.asked == 0 && b.wish == 0 && b.uses <= Hands.LEAVES) {
            target = -1;
            return;
        }
        double dx = spot.x - b.x, dz = spot.z - b.z, far = Math.max(1, Math.hypot(dx, dz)), v = Charge.THROWN * Charge.THROWN, g = Charge.FALLS, down = spot.y + 0.4 - b.eyes();
        double in = v * v - g * (g * far * far + 2 * down * v);
        turn(Math.atan2(dx, dz), (in < 0 ? 0.6 : Math.atan((v - Math.sqrt(in)) / (g * far))) - Charge.LIFT, dt * 2);
        keys.buttons &= ~(Keys.FIRE | Keys.AIM);
    }

    /** Which kind of ammo they would rather have in the gun just now: what they have enough of, and what the monster before them likes least. */
    private int kind(Play p, Body b) {
        int one = b.held().kind.ammo, now = b.loads().ordinal(), best = now;
        boolean shielded = foe >= 0 && p.monster(foe, spot) && Monster.shield(spot.is) > 0;
        double most = -1;
        for (int i = 0; i < Ammo.KINDS; i++) {
            int have = b.ammo[i] + (i == now ? b.loaded[b.gun] * one : 0);
            if (have < one * 2) continue;
            double v = switch (Ammo.of(i)) {
                case KINETIC -> 1;
                case FIRE -> shielded ? 0.8 : 1.5;
                case ICE -> crowd > 1 ? 1.6 : 1.2;
                case ELECTRIC -> shielded ? 3 : 0.7;
            } * Math.min(1, have / 90.0) * (i == now ? 1.25 : 1);
            if (v <= most) continue;
            most = v;
            best = i;
        }
        return best;
    }
}
