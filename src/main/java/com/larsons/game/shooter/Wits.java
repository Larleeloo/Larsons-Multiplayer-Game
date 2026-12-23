package com.larsons.game.shooter;

import com.larsons.game.g3d.world.Bvh;

import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * How somebody plays whom the program runs ({@code mp/Bot}), so that the looter-shooter can be tried without fifteen
 * friends, and so that a computer can play hundreds of runs to find out how hard it is. They shoot at what they see, not
 * all too well, step aside of what is thrown at them, keep out of reach, shove what comes too near, help up whoever is
 * down, take the better gun, fetch ammo where it lies about, and go where the player goes whom they follow. They press the
 * keys anyone has, and know no more of the others than their own copy of the room shows.
 */
public final class Wits {

    /** What they are after: nothing, a friend who is down, a gun, a door, whom they follow, a monster they do not see, a box of ammo. */
    private static final int NOTHING = 0, FRIEND = 1, GUN = 2, DOOR = 3, FOLLOW = 4, HUNT = 5, AMMO = 6;
    /** From how far they take on a monster, metres. */
    private static final double SEES = 45;
    /** What is so much higher or lower is on another floor, metres. */
    private static final double FLOOR = 1.8;
    /** So long at most they pick from what lies about once a room is cleared, seconds; then they go to a door. */
    private static final double LOOKS_ROUND = 25;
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
    /** Buttons pressed since the last tick took them, and the gun they want in hand. */
    private int tap, slot;
    /** Whom they fight (a monster's place, -1: nobody), since when, when they saw one last, until they look round again. */
    private int foe = -1;
    private double fights, saw, looks;
    /** Seconds until they fire, how far off they aim, and whether they aim at the head. */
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
            tap = 0;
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
            boolean reach = goal == GUN || goal == FRIEND || goal == AMMO;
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
        if (aside > 0) {
            aside -= dt;
            double x = mx * 0.3 - mz * round, z = mz * 0.3 + mx * round;
            mx = x;
            mz = z;
        }
        if (dodge(p, b, dt)) {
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
        time = since = saw = 0;
        phase = -1;
        slot = b.gun;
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
        if (b.ammo < SHORT && (!over || since < LOOKS_ROUND) && box(p, b, 1e9, true)) return;
        // (the others are not kept waiting for ever for a gun that cannot be had)
        double far = over ? since < LOOKS_ROUND ? 30 : 0 : foe < 0 ? 12 : 0;
        int meant = p.meant();
        for (int i = 0; i < Arena.THINGS; i++) {
            Loot l = p.loot(i);
            if (l == null || l.box() || since < 0.5 || !better(b, l.gun())) continue;
            double d = Math.hypot(l.x() - b.x, l.z() - b.z);
            if (d >= far || nearer(p, -1, l.x(), l.z(), d)) continue;
            far = d;
            gun = i;
            // (right up to it, if another one lies nearer)
            to(GUN, l.x(), l.y(), l.z(), meant == 0 || meant == Arena.LOOT + i ? 0.9 : 0.15);
        }
        if (goal != NOTHING) return;
        // (once it is over they take along what they can carry)
        if (foe < 0 && b.ammo < (over ? Hands.POUCH * 0.9 : ENOUGH) && box(p, b, over ? since < LOOKS_ROUND ? 60 : 0 : 35, false)) return;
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
                if (!p.monster(i, spot) || Monster.kind(spot.is) == Monster.Kind.DUMMY || Monster.state(spot.is) == Monster.DOWN) continue;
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
            if (l == null || !l.box()) continue;
            double d = Math.hypot(l.x() - b.x, l.z() - b.z) + 3 * Math.abs(l.y() - b.y);
            if (d >= far || !lack && nearer(p, -1, l.x(), l.z(), d)) continue;
            far = d;
            any = true;
            to(AMMO, l.x(), l.y(), l.z(), 0.4);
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

    /** Whether they would rather have {@code g} than the poorest they carry. */
    private static boolean better(Body b, Gun g) {
        int worst = worst(b);
        return worst < 0 || g.worth() > b.guns[worst].worth() * 1.12;
    }

    /** The slot of the poorest gun they carry; -1: they have room for one more. */
    private static int worst(Body b) {
        int worst = 0;
        for (int i = 0; i < Hands.GUNS; i++) {
            if (b.guns[i] == null) return -1;
            if (b.guns[i].worth() < b.guns[worst].worth()) worst = i;
        }
        return worst;
    }

    /** Which gun they want in hand: the best for as far as the monster is. */
    private void pick(Play p, Body b) {
        double far = foe >= 0 && p.monster(foe, spot) ? Math.hypot(spot.x - b.x, spot.z - b.z) : 9, most = -1;
        int best = b.gun;
        for (int i = 0; i < Hands.GUNS; i++) {
            Gun g = b.guns[i];
            if (g == null) continue;
            double v = g.worth() * (g.kind == Gun.Kind.SHOTGUN ? Math.max(0.1, Math.min(1, (17 - far) / 9)) : 1.15);
            if (b.loaded[i] == 0) v *= b.ammo < g.kind.ammo ? 0.01 : foe >= 0 ? 0.6 : 0.95;
            if (i == b.gun) v *= 1.25;
            if (v <= most) continue;
            most = v;
            best = i;
        }
        slot = best;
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
        boolean close = b.held().kind == Gun.Kind.SHOTGUN;
        double to = far > (close ? 9 : 16) ? 0.6 : far < (close ? 4 : 7) ? -1 : 0;
        double wx = fx * to - fz * step * 0.9, wz = fz * to + fx * step * 0.9;
        double most = -1e9;
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, x = Math.sin(a), z = Math.cos(a);
            double v = x * wx + z * wz + 0.35 * (x * wayFX + z * wayFZ);
            double w = wall(p, b, x, z, 0.7, 2.6);
            v -= (2.6 - w) * 0.9;
            sides[i] = v;
        }
        crowd = 0;
        for (int m = 0; m < Arena.MONSTERS; m++) {
            if (!p.monster(m, spot) || Monster.state(spot.is) == Monster.DOWN) continue;
            double x = spot.x - b.x, z = spot.z - b.z, d = Math.hypot(x, z);
            if (d > 6 || d < 0.01) continue;
            if (d < 3) crowd++;
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8, on = (Math.sin(a) * x + Math.cos(a) * z) / d;
                if (on > 0.2) sides[i] -= on * 5 / Math.max(1, d);
            }
        }
        for (int i = 0; i < 16; i++) {
            if (sides[i] <= most) continue;
            most = sides[i];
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
        if (foe >= 0 && (!p.monster(foe, spot) || Monster.state(spot.is) == Monster.DOWN)) {
            foe = -1;
            looks = Math.min(looks, 0.12);
        }
        if ((looks -= dt) > 0) return;
        looks = 0.2 + random.nextDouble() * 0.1;
        double least = SEES;
        int before = foe;
        foe = -1;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!p.monster(i, spot) || Monster.kind(spot.is) == Monster.Kind.DUMMY || Monster.state(spot.is) == Monster.DOWN) continue;
            double dx = spot.x - b.x, dy = spot.y + Monster.kind(spot.is).tall * 0.7 - b.eyes(), dz = spot.z - b.z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            // (what is behind them they notice only once it is near)
            boolean behind = Math.abs(wrap(Math.atan2(dx, dz) - yaw)) > 1.2;
            double v = d * (i == before ? 0.7 : behind ? 1.6 : 1);
            if (v > least || behind && d > 9 && i != before) continue;
            if (p.room.ground().rays.hit((float) b.x, (float) b.eyes(), (float) b.z, (float) (dx / d), (float) (dy / d), (float) (dz / d), (float) Math.max(0.1, d - 0.4), hit)) continue;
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

    /** Aim at them, and fire once the gun is about on them. */
    private void fight(Play p, Body b, double dt) {
        if (!p.monster(foe, spot)) return;
        Monster.Kind k = Monster.kind(spot.is);
        // (how far off they are wanders about)
        offYaw += -offYaw * dt * 2 + random.nextGaussian() * poor * Math.sqrt(dt) * 1.8;
        offPitch += -offPitch * dt * 2 + random.nextGaussian() * poor * 0.6 * Math.sqrt(dt) * 1.8;
        double dx = spot.x - b.x, dy = spot.y + (head ? k.tall - k.head : k.tall * 0.6) - b.eyes(), dz = spot.z - b.z, flat = Math.max(0.01, Math.hypot(dx, dz));
        double to = Math.atan2(dx, dz), up = Math.atan2(dy, flat);
        turn(to + offYaw, up + offPitch, dt);
        Gun g = b.held();
        double wide = Math.max(g.kind.pellets > 1 ? Math.toRadians(g.spread) * 0.8 : 0.03, 0.42 / flat);
        boolean on = Math.abs(wrap(to - yaw)) < wide && Math.abs(up - pitch) < wide * 1.5;
        if (flat > 9 && g.kind.pellets == 1) keys.buttons |= Keys.AIM;
        wait -= dt;
        if (on && wait <= 0 && (g.kind.pellets == 1 || flat < 16)) keys.buttons |= Keys.FIRE;
        // (with nothing left in it, it is reloaded by itself; before that only when there is time)
        if (b.loaded[b.gun] < g.magazine * 0.25 && flat > 9) keys.buttons |= Keys.RELOAD;
        if (flat < 2.5 && b.shove == 0 && Math.abs(wrap(to - yaw)) < 0.9 && Monster.state(spot.is) != Monster.FLOWN) press(Keys.SHOVE);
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
}
