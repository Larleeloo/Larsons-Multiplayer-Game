package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The three bosses: where and when they are met, what each of them does, the way out of it, and what everybody has of beating one. */
class BossesTest {

    private static final int RATE = Motion.RATE;
    private static final Monster.Kind[] ALL = {Monster.Kind.REAPER, Monster.Kind.BEAST, Monster.Kind.SEXTON};

    /** One of them {@code far} metres ahead of the player, who stands at (-9, 0, 0), that is about to begin and has roared already. */
    private static Monster stands(Yard y, Monster.Kind k, double far) {
        Monster m = y.arena.add(k, -9, 0, far);
        m.state = Monster.WALK;
        m.wait = 0;
        m.yaw = Math.PI;
        for (int t = 0; m.state != Monster.ROAR; t++) {
            assertTrue(t < RATE, k + " does not roar");
            y.tick(1);
        }
        m.done(1000);
        m.after = y.seat(0);
        return m;
    }

    /** It begins to do {@code state} now, and has {@code ticks} for it; the player does {@code what} every tick, until it is done with it. How often they were hit. */
    private static int through(Yard y, Monster m, int state, int ticks, java.util.function.IntConsumer what) {
        int had = y.heroes[0].hurts;
        m.after = y.seat(0);
        m.begins(state, ticks);
        for (int t = 0; m.state != Monster.WALK; t++) {
            assertTrue(t < 12 * RATE, m.kind + " never ends " + state);
            what.accept(t);
            y.tick(1);
            y.heroes[0].health = Hero.FULL;
        }
        // (and whatever is on its way still)
        for (int t = 0; t < RATE; t++) {
            y.tick(1);
            m.wait = 1000;
        }
        return y.heroes[0].hurts - had;
    }

    /** The player runs that way as fast as they can, or stands still. */
    private static void sprints(Yard y, double yaw, boolean goes) {
        Keys q = y.keys(0);
        q.yaw = (float) yaw;
        q.ahead = goes ? 1 : 0;
        q.buttons = goes ? Keys.SPRINT : 0;
    }

    // ---- when and where

    @Test
    void everyTenthRoomIsABossesAndNoneComesTwiceBeforeTheOthers() {
        for (int r = 0; r < 12; r++) {
            Run run = new Run(Layout.of(Site.GATEHOUSE), t -> {}, 40 + r);
            Set<Monster.Kind> met = EnumSet.noneOf(Monster.Kind.class);
            for (int i = 1; i <= 60; i++) {
                List<Site> offered = new ArrayList<>();
                for (int k = 0; k < 3; k++) offered.add(run.offer(i, 1 + r % 4, offered));
                for (Site s : offered) assertEquals(i % 10 == 0, s.boss() != null, s + " as room " + i);
                Site s = offered.get(new Random(r * 100L + i).nextInt(3));
                run.remember(s);
                if (s.boss() == null) continue;
                assertTrue(met.add(s.boss()), s.boss() + " again in room " + i);
                if (met.size() == 3) met.clear();
            }
        }
    }

    @Test
    void aLairIsOpenEnoughForWhatIsInIt() {
        Set<Monster.Kind> seen = EnumSet.noneOf(Monster.Kind.class);
        for (int i = 0; i < 12; i++) {
            Site site = new Site(Site.Size.LAIR, i * 77 + 1, false);
            Layout l = Layout.of(site);
            Paths p = Paths.of(l);
            seen.add(site.boss());
            assertTrue(Run.fit(l, p), site.toString());
            assertNotNull(l.lair, site.toString());
            int at = p.at(l.lair[0], l.lair[1] + 0.3, l.lair[2]), from = p.at(l.starts.get(0)[0], l.starts.get(0)[1], l.starts.get(0)[2]);
            assertTrue(at >= 0 && p.from(from)[at], site + ": no way to it");
            assertTrue(p.open(at, site.boss().wide + 1), site + ": it has no room there");
            // nobody walks into it at once
            assertTrue(Math.hypot(l.lair[0] - l.starts.get(0)[0], l.lair[2] - l.starts.get(0)[2]) > 25, site.toString());
            // most of the way round it is free, ten metres out
            int free = 0;
            for (int k = 0; k < 24; k++) {
                double a = k * Math.PI / 12;
                int q = p.at(l.lair[0] + 7 * Math.sin(a), l.lair[1] + 0.3, l.lair[2] + 7 * Math.cos(a));
                if (q >= 0 && p.open(q, 1)) free++;
            }
            assertTrue(free >= 18, site + ": only " + free + " of 24 ways are free");
        }
        assertEquals(3, seen.size());
    }

    @Test
    void theBossComesFirstAndTheOthersWithEachQuarter() {
        for (int players = 1; players <= 3; players += 2) {
            Pretend p = new Pretend(new Site(Site.Size.LAIR, 6, false), 10, players, 0.02, 0.002, 0, i -> (play, t) -> new Keys());
            p.run(6);
            Monster m = p.arena.boss();
            assertNotNull(m);
            assertEquals(1, p.arena.monsters().stream().filter(Monster::fights).count(), "it is alone at first");
            int left = p.arena.left();
            assertTrue(left > 3, left + " left");
            int[] told = new int[players];
            p.then = i -> {
                for (Play.Event e; (e = p.plays[i].event()) != null; ) {
                    if (!(e instanceof Play.Quarter q)) continue;
                    assertEquals(m.slot, q.monster());
                    assertEquals(++told[i], q.which());
                }
            };
            for (int k = 1; k <= 3; k++) {
                // (below the ground nobody can hit it)
                while (Monster.gone(m.state) || m.state == Monster.SINK || m.state == Monster.EMERGE) p.run(0.1);
                // (nobody of the others strikes anybody meanwhile)
                for (Monster o : p.arena.monsters()) if (o != m) o.frozen = 1 << 28;
                m.wait = 200;
                p.run(1.5);
                p.whole = false;
                for (int i = 0; i < players; i++) p.hero(i).health = 12;
                int had = p.arena.body(0).all();
                m.shield = 0;
                m.hit(m.health - m.whole * (0.99 - 0.25 * k), Ammo.KINETIC, false, false, 0, 1, p.arena.seat(0));
                p.run(0.5);
                for (int i = 0; i < players; i++) {
                    assertEquals(k, told[i], "what player " + i + " was told");
                    // (they mend a little by themselves too)
                    assertTrue(p.hero(i).health >= 72 && p.hero(i).health < 92, "player " + i + " has " + p.hero(i).health);
                    assertEquals(Math.ceil(m.health / m.whole * 63) / 63, bossLeft(p.plays[i]), 0.02);
                }
                assertTrue(p.arena.body(0).all() > had, "no ammo came of it");
                p.whole = true;
                p.run(5);
                assertTrue(p.arena.monsters().stream().filter(Monster::fights).count() > k, "nobody came to help it");
            }
            // once it has fallen, no more come
            m.hit(m.health + 1, Ammo.KINETIC, false, false, 0, 1, p.arena.seat(0));
            p.arena.fell(m, p.arena.seat(0), false);
            p.run(1);
            assertEquals(p.arena.monsters().stream().filter(Monster::fights).count(), p.arena.left());
        }
    }

    private static double bossLeft(Play p) {
        Trail.Spot spot = new Trail.Spot();
        for (int i = 0; i < Arena.MONSTERS; i++) if (p.monster(i, spot) && Monster.kind(spot.is).boss()) return Monster.health(spot.is);
        return -1;
    }

    @Test
    void aBossLeavesMoreBehindThanAnyOther() {
        Yard y = new Yard(10, 2);
        int[] had = {y.body(0).all(), y.body(1).all(), y.heroes[0].coins, y.heroes[1].coins};
        Monster m = y.arena.add(Monster.Kind.SEXTON, -9, 0, 12);
        for (int i = 1; i <= 4; i++) {
            m.shield = 0;
            int how = m.hit(m.health - Math.max(-1, m.whole * (0.99 - 0.25 * i)), Ammo.KINETIC, false, false, 0, 1, y.seat(0));
            if ((how & Monster.ENDED) != 0) y.arena.fell(m, y.seat(0), false);
            y.tick(3);
        }
        assertEquals(Monster.DOWN, m.state);
        for (int i = 0; i < 2; i++) {
            assertTrue(y.body(i).all() - had[i] > 350, "ammo: " + (y.body(i).all() - had[i]));
            assertTrue(y.heroes[i].coins - had[2 + i] > 60, "coins: " + (y.heroes[i].coins - had[2 + i]));
        }
        assertTrue(y.lying().size() >= 3, "only " + y.lying());
        assertTrue(y.heroes[0].score > 600, "points: " + y.heroes[0].score);
    }

    @Test
    void itsHealthGrowsWithThePartyAndTheRooms() {
        for (Monster.Kind k : ALL) {
            assertEquals(k.health, Monster.health(k, 1, 1), 1e-9);
            assertEquals(Math.pow(4, 0.9), Monster.health(k, 10, 4) / Monster.health(k, 10, 1), 1e-9);
            assertTrue(Monster.health(k, 20, 1) > 2 * Monster.health(k, 10, 1));
        }
    }

    // ---- the Pale Reaper

    @Test
    void theReapersSweepGoesOverWhoeverCrouches() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.REAPER, 4);
        assertEquals(1, through(y, m, Monster.SWEEP, 66, t -> {}));
        assertEquals(0, through(y, m, Monster.SWEEP, 66, t -> y.keys(0).buttons = t > 50 ? Keys.CROUCH : 0));
        // and whoever is far enough away
        y.keys(0).buttons = 0;
        m.x = -9;
        m.z = 9;
        assertEquals(0, through(y, m, Monster.SWEEP, 66, t -> {}));
    }

    @Test
    void theReapersScytheComesDownWhereOneWas() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.REAPER, 5);
        assertEquals(1, through(y, m, Monster.REAP, 128, t -> {}));
        // (a step to one side in the last moment, and it sticks in the ground with its hood open)
        y.body(0).stand(-9, 0, 0, 0);
        assertEquals(0, through(y, m, Monster.REAP, 128, t -> {
            y.keys(0).side = t > 40 ? 1 : 0;
            if (t == 100) {
                assertEquals(Monster.REAP, m.state);
                assertTrue(m.kind.shape.weak(m.state) >= 0);
            }
        }));
        assertEquals(-1, m.kind.shape.weak(Monster.WALK));
    }

    @Test
    void theReaperSinksAndComesUpBehindSomebody() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.REAPER, 20);
        int[] at = new int[2];
        int hits = through(y, m, Monster.SINK, 40, t -> {
            if (m.state == Monster.UNDER) {
                at[0]++;
                assertEquals(0, m.hit(100, Ammo.KINETIC, false, false, 0, 1, y.seat(0)), "nobody can hit it down there");
            }
            if (m.state == Monster.EMERGE && at[1]++ == 0) assertTrue(m.z < -2 && Math.hypot(m.x + 9, m.z) < 5.5, "it comes up at " + m.x + ", " + m.z);
        });
        assertEquals(m.whole, m.health);
        assertTrue(at[0] >= 50 && at[1] > 30, at[0] + " ticks below, " + at[1] + " coming up");
        assertEquals(1, hits, "and strikes whoever does not turn round");
    }

    // ---- the Barrow Beast

    @Test
    void theBeastRunsPastWhoeverStepsAsideAndIsDizzyThen() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.BEAST, 14);
        assertEquals(1, through(y, m, Monster.PAW, 54, t -> {}));
        Yard z = new Yard(10, 1);
        Monster o = stands(z, Monster.Kind.BEAST, 14);
        int[] dizzy = new int[1];
        assertEquals(0, through(z, o, Monster.PAW, 54, t -> {
            // (running is: at a walk one is not out of its way in time)
            sprints(z, Math.PI / 2, t > 40 && t < 100);
            if (o.state != Monster.DAZED) return;
            dizzy[0]++;
            assertTrue(o.kind.shape.weak(o.state) >= 0, "nothing glows between its ribs");
        }));
        assertTrue(dizzy[0] > 100, "dizzy for " + dizzy[0] + " ticks");
        assertEquals(-1, o.kind.shape.weak(Monster.CHARGE));
    }

    @Test
    void theBeastsStampIsAWaveOneCanJumpOver() {
        for (int out = 5; out <= 7; out++) {
            Yard y = new Yard(10, 1);
            Monster m = stands(y, Monster.Kind.BEAST, out);
            assertEquals(1, through(y, m, Monster.SLAM, 46, t -> {}), out + " m off");
            m.x = -9;
            m.z = out;
            m.yaw = Math.PI;
            // (it comes to them a little after it was let go)
            int comes = 46 + (int) Math.round(60 * (out - 1.3 - 3.3) / 13);
            assertEquals(0, through(y, m, Monster.SLAM, 46, t -> y.keys(0).buttons = t > comes - 14 && t < comes - 8 ? Keys.JUMP : 0), out + " m off, jumping");
        }
        // too near for that
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.BEAST, 3);
        assertEquals(1, through(y, m, Monster.SLAM, 46, t -> y.keys(0).buttons = t > 34 && t < 40 ? Keys.JUMP : 0));
    }

    @Test
    void theBeastLeapsToWhereSomebodyWas() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.BEAST, 13);
        assertEquals(1, through(y, m, Monster.LEAP, 42, t -> {}));
        assertTrue(Math.hypot(m.x + 9, m.z) < 4, "it came down at " + m.x + ", " + m.z);
        Yard z = new Yard(10, 1);
        Monster o = stands(z, Monster.Kind.BEAST, 13);
        assertEquals(0, through(z, o, Monster.LEAP, 42, t -> {
            z.keys(0).side = t > 30 ? 1 : 0;
            z.keys(0).buttons = t > 30 ? Keys.JUMP * (t / 8 % 2) : 0;
        }));
    }

    // ---- the Iron Sexton

    @Test
    void theSextonsGunSwingsAfterSomebodyAndLosesWhoeverRuns() {
        int[] hits = new int[2];
        for (int run = 0; run < 2; run++) {
            Yard y = new Yard(10, 1);
            Monster m = stands(y, Monster.Kind.SEXTON, 11);
            boolean runs = run == 1;
            hits[run] = through(y, m, Monster.AIM, 46, t -> {
                if (!runs) return;
                // (once round it)
                Keys q = y.keys(0);
                q.yaw = (float) (StrictMath.atan2(m.x - y.body(0).x, m.z - y.body(0).z) + Math.PI / 2);
                q.ahead = 1;
                q.buttons = Keys.SPRINT;
            });
        }
        assertTrue(hits[0] >= 14, "of 22 rounds " + hits[0] + " hit one who stands");
        assertTrue(hits[1] <= 5, "of 22 rounds " + hits[1] + " hit one who runs round it");
    }

    @Test
    void theSextonHasToLetOffSteamAndItsFurnaceIsOnItsBack() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.SEXTON, 24);
        m.wait = 0;
        int fires = 0, vents = 0, was = 0;
        for (int t = 0; t < 60 * RATE && vents == 0; t++) {
            y.tick(1);
            y.heroes[0].health = Hero.FULL;
            if (m.state != was && m.state == Monster.FIRE) fires++;
            if (m.state != was && m.state == Monster.VENT) vents++;
            was = m.state;
        }
        assertEquals(1, vents);
        assertEquals(3, fires);
        // from before it nobody gets at that
        Shape s = m.kind.shape;
        int weak = s.weak(Monster.WALK);
        assertTrue(weak >= 0);
        double before = s.meets(weak, 0, 2.05, 9, 0, 0, -1, 0), body = Double.MAX_VALUE, behind = s.meets(weak, 0, 2.05, -9, 0, 0, 1, 0), back = Double.MAX_VALUE;
        for (int i = 0; i < s.rods.length; i++) {
            if (i == weak) continue;
            body = Math.min(body, s.meets(i, 0, 2.05, 9, 0, 0, -1, 0));
            back = Math.min(back, s.meets(i, 0, 2.05, -9, 0, 0, 1, 0));
        }
        assertTrue(body < before && behind < back, "before it " + body + " and " + before + ", behind it " + behind + " and " + back);
    }

    @Test
    void theSextonsDrillSticksInAWall() {
        Yard y = new Yard(10, 1);
        // (the yard's wall is at x = -46)
        y.body(0).stand(-44, 0, 0, 0);
        y.tick(RATE);
        Monster m = stands(y, Monster.Kind.SEXTON, 4);
        m.x = -37;
        m.z = 0;
        m.yaw = -Math.PI / 2;
        int[] stuck = new int[1];
        through(y, m, Monster.DRILL, 98, t -> {
            // out of its way in the last moment
            sprints(y, 0, t > 38 && t < 100);
            if (m.state == Monster.DAZED) stuck[0]++;
        });
        assertTrue(stuck[0] > 80, "stuck for " + stuck[0] + " ticks");
    }

    @Test
    void whatItRunsIntoGoesFlying() {
        Yard y = new Yard(10, 1);
        Monster m = stands(y, Monster.Kind.BEAST, 20), z = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 10);
        z.state = Monster.WALK;
        z.wait = 1000;
        boolean[] flew = new boolean[1];
        through(y, m, Monster.PAW, 54, t -> flew[0] |= z.state == Monster.FLOWN);
        assertTrue(flew[0]);
    }

    @Test
    void whoeverABossLandsOnIsOutFromUnderItAtOnce() {
        Ground g = Course.ROOM.ground();
        Ground.Feel f = new Ground.Feel();
        for (Monster.Kind k : ALL) {
            Posts posts = new Posts();
            double wide = 0;
            for (Shape.Post p : k.shape.posts) {
                posts.add(-9, 0, p.ahead(), p.wide(), p.tall());
                wide = Math.max(wide, p.wide());
            }
            Body b = new Body().stand(-8.9, 0, 0, 0);
            for (int i = 0; i < RATE / 4; i++) Motion.step(g, f, b, new Keys(), posts);
            assertTrue(b.x + 9 > wide + Motion.WIDE - 0.13, k + ": still " + (b.x + 9) + " m from its middle");
        }
    }
}
