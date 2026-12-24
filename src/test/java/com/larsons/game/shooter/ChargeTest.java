package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Grenades and rockets, and the shots that go through monsters or find their heads. */
class ChargeTest {

    private static final int RATE = Motion.RATE;
    private static final float DOWN = (float) -Math.PI / 2;

    /** Something player 0 has thrown goes off at their feet. */
    private static Charge drop(Yard y, Item i) {
        y.tick(4);
        Charge c = Charge.thrown(0, y.body(0), i);
        c.y = y.body(0).y + 0.1;
        c.vx = c.vy = c.vz = 0;
        c.age = Charge.FUSE - 1;
        y.seat(0).charges.add(c);
        y.tick(1);
        assertTrue(y.seat(0).charges.isEmpty());
        return c;
    }

    /** What is left of a blast's harm at {@code m}. */
    private static double left(Charge c, Monster m) {
        double flat = Math.hypot(m.x - c.x - c.nx * 0.15, m.z - c.z - c.nz * 0.15) - m.kind.wide, up = Math.max(0, m.y - c.y - c.ny * 0.15);
        double away = Math.hypot(Math.max(0, flat), up);
        return away > c.far() ? 0 : 1 - 0.5 * away / c.far();
    }

    @Test
    void whatIsThrownBouncesAndLiesAndGoesOff() {
        Yard y = new Yard(1, 1);
        y.body(0).bag[3] = Slot.of(Item.BLAST, 2);
        y.keys(0).pitch = 0.1f;
        y.once(0, k -> k.ask = Keys.USE_SLOT + 3);
        y.tick(Hands.THROWS - Hands.LEAVES - 1);
        assertTrue(y.seat(0).charges.isEmpty());
        y.tick(1);
        assertEquals(1, y.body(0).bag[3].count());
        Charge c = y.seat(0).charges.get(0);
        assertEquals(1, c.number);
        double most = 0;
        int bounces = 0;
        for (int t = 1; t < Charge.FUSE; t++) {
            double was = c.vy;
            y.tick(1);
            most = Math.max(most, c.y);
            if (was < -1 && c.vy > 0) bounces++;
        }
        assertEquals(1, y.seat(0).charges.size());
        y.tick(1);
        assertTrue(y.seat(0).charges.isEmpty());
        double far = Math.hypot(c.x - y.body(0).x, c.z - y.body(0).z);
        assertTrue(most > 1.9 && bounces > 0 && far > 12 && far < 22 && c.y < 0.6, "up to " + most + ", " + bounces + " bounces, " + far + " m away at " + c.y);
    }

    @Test
    void aBlastHurtsLessFartherAwayAndNotThroughWalls() {
        Yard y = new Yard(1, 1);
        double x = y.body(0).x, z = y.body(0).z;
        Monster[] m = {y.post(Monster.Kind.ZOMBIE, x + 1.5, 0, z, 500), y.post(Monster.Kind.ZOMBIE, x, 0, z - 3.6, 500), y.post(Monster.Kind.ZOMBIE, x - 7, 0, z, 500)};
        int health = (int) y.heroes[0].health;
        Charge c = drop(y, Item.BLAST);
        assertTrue(left(c, m[0]) > 0.8 && left(c, m[1]) < 0.7 && left(c, m[1]) >= 0.5 && left(c, m[2]) == 0);
        for (Monster o : m) assertEquals(500 - 90 * left(c, o), o.health, 1);
        assertEquals(health, y.heroes[0].health, "one's own grenade does not hurt");

        // nothing gets through a wall: somebody on the other side of the gatehouse's
        Yard w = new Yard(1, 1);
        double[] at = wall(w);
        w.body(0).stand(at[0], at[1], at[2], 0);
        Monster o = w.post(Monster.Kind.ZOMBIE, at[3], at[1], at[4], 500), here = w.post(Monster.Kind.ZOMBIE, 2 * at[0] - at[3], at[1], 2 * at[2] - at[4], 500);
        drop(w, Item.BLAST);
        assertEquals(500, o.health, "through the wall");
        assertTrue(here.health < 500);
    }

    /** Two places on level ground less than three metres apart with a wall between them: x, y, z of the one and x, z of the other. */
    private static double[] wall(Yard y) {
        Ground g = Course.ROOM.ground();
        Ground.Feel f = new Ground.Feel();
        for (double x = -20; x < 40; x += 0.5) {
            for (double z = -25; z < 25; z += 0.5) {
                for (double[] way : new double[][]{{2.6, 0}, {0, 2.6}}) {
                    double tx = x + way[0], tz = z + way[1];
                    if (!level(y, x, z) || !level(y, tx, tz) || !level(y, x - way[0], z - way[1])) continue;
                    double l = 2.6;
                    boolean shut = true, open = true;
                    for (double h = 0.3; h < 3; h += 0.3) {
                        shut &= g.rays.blocked((float) x, (float) h, (float) z, (float) (way[0] / l), 0, (float) (way[1] / l), (float) l, f.ray);
                        open &= !g.rays.blocked((float) x, (float) h, (float) z, (float) (-way[0] / l), 0, (float) (-way[1] / l), (float) l, f.ray);
                    }
                    if (shut && open) return new double[]{x, 0, z, tx, tz};
                }
            }
        }
        throw new AssertionError("no wall anywhere");
    }

    private static boolean level(Yard y, double x, double z) {
        int p = y.arena.paths.at(x, 0.3, z);
        return p >= 0 && Math.abs(y.arena.paths.y(p)) < 0.05 && y.arena.paths.open(p, 0.5);
    }

    @Test
    void eachGrenadeDoesItsOwn() {
        for (Item i : new Item[]{Item.FIRE, Item.ICE, Item.ELECTRIC, Item.KINETIC}) {
            Yard y = new Yard(1, 1);
            double x = y.body(0).x, z = y.body(0).z;
            Monster m = y.post(Monster.Kind.ZOMBIE, x, 0, z + 2, 500), g = y.post(Monster.Kind.GHOST, x + 2, 0, z, 500);
            g.shield = g.shields = 45;
            m.frozen = 0;
            m.state = Monster.RISE;
            m.left = 1 << 28;
            Charge c = drop(y, i);
            switch (i) {
                case FIRE -> {
                    assertTrue(Monster.burns(m.is()));
                    assertFalse(Monster.burns(g.is()), "through the overshield");
                    double had = m.health;
                    y.tick(3 * RATE + 5);
                    assertEquals(90 * 0.85 * left(c, m), had - m.health, 1.5);
                }
                case ICE -> {
                    assertEquals(3, Monster.cold(m.is()));
                    y.tick(4 * RATE - 8);
                    assertEquals(3, Monster.cold(m.is()));
                    y.tick(12);
                    assertEquals(1, Monster.cold(m.is()));
                }
                case ELECTRIC -> {
                    assertEquals(0, g.shield);
                    assertTrue(g.health < 500 && m.health < 500 && m.health > 440);
                }
                default -> {
                    y.tick(Monster.FLIES + 5);
                    assertEquals(2 * Hands.SHOVE_BACK, Math.hypot(m.x - x, m.z - z - 2), 0.2);
                    assertEquals(Math.atan2(x - c.x, z + 2 - c.z), Math.atan2(m.x - x, m.z - z - 2), 0.05, "away from it");
                }
            }
        }
    }

    @Test
    void aRocketAtOnesFeetHurtsButNotInTheGatehouse() {
        for (int room = 0; room < 2; room++) {
            Yard y = new Yard(room, 1);
            y.arm(0, Gun.even(Gun.Kind.ROCKET, 0.5), Ammo.KINETIC);
            Monster m = y.post(Monster.Kind.ZOMBIE, y.body(0).x, 0, y.body(0).z + 2, 1000), far = y.post(Monster.Kind.ZOMBIE, y.body(0).x, 0, y.body(0).z - 4.6, 1000);
            y.keys(0).pitch = DOWN;
            y.once(0, k -> k.buttons = Keys.FIRE);
            y.tick(20);
            assertEquals(1000 - 240 * (1 - 0.5 * (2 - 0.32) / 4), m.health, 4);
            assertEquals(1000, far.health);
            assertEquals(1, y.heroes[0].shots);
            assertEquals(1, y.heroes[0].hits);
            if (room == 0) assertEquals(100, y.heroes[0].health);
            else assertEquals(100 - 50 * 0.95, y.heroes[0].health, 2);
        }
    }

    @Test
    void aSnipersShotGoesThroughTwoAndEndsInTheThird() {
        Yard y = new Yard(1, 1);
        Gun g = y.arm(0, Gun.even(Gun.Kind.SNIPER, 0.5), Ammo.KINETIC).held();
        Monster[] m = new Monster[4];
        for (int i = 0; i < 4; i++) m[i] = y.post(Monster.Kind.ZOMBIE, y.body(0).x, 0, y.body(0).z + 6 + 2 * i, 2000);
        y.keys(0).pitch = -0.06f;
        // (seen where they are)
        y.tick(4);
        y.body(0).raised = 255;
        y.once(0, k -> k.buttons = Keys.FIRE | Keys.AIM);
        for (int i = 0; i < 3; i++) assertEquals(2000 - g.damage, m[i].health, 0.01, "number " + i);
        assertEquals(2000, m[3].health);
        assertEquals(1, y.heroes[0].hits);
    }

    @Test
    void withAutoAimShotsFindTheHead() {
        for (Gun.Kind k : new Gun.Kind[]{Gun.Kind.PISTOL, Gun.Kind.SMG, Gun.Kind.SHOTGUN}) {
            for (boolean finds : new boolean[]{false, true}) {
                Yard y = new Yard(1, 1);
                Gun g = y.arm(0, Gun.even(k, 0.5), Ammo.KINETIC).held();
                Monster m = y.post(Monster.Kind.ZOMBIE, y.body(0).x, 0, y.body(0).z + 12, 2000);
                if (finds) y.body(0).boosts[Item.AUTO_AIM.ordinal()] = 999;
                y.keys(0).yaw = 0.15f;
                y.tick(4);
                y.once(0, q -> q.buttons = Keys.FIRE);
                if (!finds) assertEquals(2000, m.health);
                else if (k != Gun.Kind.SHOTGUN) assertEquals(2000 - g.damage * k.critical, m.health, 0.01);
                else assertTrue(m.health < 2000 - g.damage * 4);
            }
        }
    }

    /** Over a line good or bad: everyone sees a thing go off in one place, whoever threw it. */
    @Test
    void theyGoOffInOnePlaceForEveryone() {
        Pretend p = new Pretend(new Site(Site.Size.HALL, 11, false), 5, 4, 0.05, 0.01, 0.01, Pretend.Wild::busy);
        p.arm();
        Map<Integer, Charge> own = new HashMap<>();
        Map<Integer, java.util.List<Charge>> told = new HashMap<>();
        int[] launched = new int[2];
        p.then = i -> {
            for (Play.Event e; (e = p.plays[i].event()) != null; ) {
                if (e instanceof Play.Launched l) launched[l.charge().who == i ? 0 : 1]++;
                if (!(e instanceof Play.Burst b)) continue;
                Charge c = b.charge();
                int k = c.who << 8 | c.number;
                if (c.who == i) own.put(k, c);
                else told.computeIfAbsent(k, o -> new java.util.ArrayList<>()).add(c);
            }
        };
        p.run(60);
        int n = 0, off = 0;
        for (var e : told.entrySet()) {
            Charge a = own.get(e.getKey());
            for (Charge b : e.getValue()) {
                // (one of the last moments may be told of only now)
                if (a == null || a.item != b.item) continue;
                n++;
                if (Math.hypot(Math.hypot(a.x - b.x, a.y - b.y), a.z - b.z) > 0.02) off++;
            }
        }
        assertTrue(own.size() > 15 && n > 45, own.size() + " went off, told of " + n);
        assertTrue(off * 50 <= n, off + " of " + n + " went off elsewhere");
        assertEquals(launched[0] * 3, launched[1], 9);
    }
}
