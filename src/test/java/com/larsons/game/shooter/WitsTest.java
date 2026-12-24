package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The players the program runs: they get about a room as a player can, and take part. */
class WitsTest {

    private static final int BOTS = 15;

    @Test
    void theyRunJumpDashShoveAndShoot() {
        Pretend p = new Pretend(new Site(Site.Size.FIELD, 21, false), 9, BOTS, 0.03, 0.004, 0.01, i -> {
            Wits w = new Wits(i + 1);
            return (play, t) -> {
                Keys k = w.think(play, 1 / 60.0);
                w.taken();                        // (each time a player here is asked, one tick is played)
                return k;
            };
        });
        Body[] was = new Body[BOTS];
        double[] went = new double[BOTS], still = new double[BOTS], longest = new double[BOTS];
        int[] did = new int[3], told = new int[BOTS], right = new int[1];
        p.then = i -> {
            Body b = p.plays[i].now();
            // (that one has taken a gun, and a heavier one, is known a moment later: until then one is some millimetres off)
            if (told[i] != p.plays[i].corrections() && p.plays[i].lastCorrection() > 0.02) right[0]++;
            told[i] = p.plays[i].corrections();
            if (was[i] == null) was[i] = new Body(b);
            Body o = was[i];
            if (!b.ground && o.ground && b.vy > 2) did[0]++;
            if (b.dash > 0 && o.dash == 0) did[1]++;
            if (b.shove == Hands.SHOVE_EVERY) did[2]++;
            double d = Math.hypot(b.x - o.x, b.z - o.z);
            went[i] += d;
            still[i] = d < 0.005 && b.climb == 0 ? still[i] + 1 / 60.0 : 0;
            longest[i] = Math.max(longest[i], still[i]);
            assertTrue(b.y > -30, "a bot fell out of the room at " + o.x + ", " + o.z);
            o.set(b);
        };
        p.run(45);
        int hits = 0;
        for (int i = 0; i < BOTS; i++) {
            assertTrue(went[i] > 80, "bot " + i + " went " + went[i] + " m");
            assertTrue(longest[i] < 8, "bot " + i + " stood still for " + longest[i] + " s");
            hits += p.hero(i).hits;
        }
        assertTrue(did[0] > 20 && did[1] > 15 && did[2] > 5 && hits > 100, did[0] + " jumps, " + did[1] + " dashes, " + did[2] + " shoves, " + hits + " hits");
        assertTrue(right[0] <= 3, right[0] + " times put right");
    }

    @Test
    void theyTakeAGunThatLiesBehindThemOrBehindAPoorerOne() {
        // (they stood in a cleared room for ever over each: near enough to stop, with their back to it, or with another nearer)
        int all = 8;
        Pretend p = new Pretend(Site.GATEHOUSE, 0, all, 0.03, 0.004, 0.01, i -> {
            Wits w = new Wits(i + 70);
            return (play, t) -> {
                Keys k = w.think(play, 1 / 60.0);
                w.taken();
                return k;
            };
        });
        // (too far from each other to take each other's)
        for (int i = 0; i < all; i++) p.arena.body(i).stand(53 + i % 4 * 6, 0.02, i / 4 * 7 - 2, 0);
        p.run(2);
        Random random = new Random(4);
        for (int i = 0; i < all; i++) {
            Body b = p.arena.body(i);
            p.arena.put(Loot.gun(b.x - 0.75 * Math.sin(b.yaw), b.y, b.z - 0.75 * Math.cos(b.yaw), Gun.find(random, 5)));
        }
        p.run(2.5);
        for (int i = 0; i < all; i++) assertNotNull(p.arena.body(i).guns[2], "bot " + i + " left the gun at their feet");
        // and a good one that lies behind a poor one, by those who carry three
        Gun good = Gun.even(Gun.Kind.PISTOL, 0.95), poor = Gun.even(Gun.Kind.PISTOL, 0.1);
        for (int i = 0; i < all; i++) {
            Body b = p.arena.body(i);
            for (int k = 0; k < Hands.GUNS; k++) b.guns[k] = Gun.even(Gun.Kind.SHOTGUN, 0.4 + k * 0.05);
            double fx = Math.sin(b.yaw), fz = Math.cos(b.yaw);
            p.arena.put(Loot.gun(b.x - 0.35 * fx, b.y, b.z - 0.35 * fz, poor));
            p.arena.put(Loot.gun(b.x - 0.85 * fx, b.y, b.z - 0.85 * fz, good));
        }
        p.run(4);
        for (int i = 0; i < all; i++) assertTrue(Arrays.asList(p.arena.body(i).guns).contains(good), "bot " + i + " never got to the good one");
    }

    @Test
    void theyFetchAmmoWhenTheyHaveNextToNone() {
        int all = 4;
        Pretend p = new Pretend(Site.GATEHOUSE, 0, all, 0.03, 0.004, 0.01, i -> {
            Wits w = new Wits(i + 90);
            return (play, t) -> {
                Keys k = w.think(play, 1 / 60.0);
                w.taken();
                return k;
            };
        });
        p.run(1);
        // (up the stairs, on the gallery, and at the yard's far end)
        double[][] at = {{0, 2.7, 17}, {21, 3.3, 24}, {64, 0.02, 5}};
        for (int i = 0; i < 3; i++) p.arena.put(Loot.box(at[i][0], at[i][1], at[i][2], 25, Ammo.of(i)));
        for (int i = 0; i < all; i++) {
            p.arena.body(i).ammo[0] = 5;
            p.arena.body(i).creep = Hands.NEVER;
        }
        p.run(25);
        assertEquals(0, p.arena.boxes(), "they left some");
        for (int i = 0; i < all; i++) assertEquals(80, p.arena.body(i).all());
    }

    @Test
    void theyGoWhereSomebodyLeadsThemUpAndDown() {
        int all = 6;
        Pretend p = new Pretend(Site.GATEHOUSE, 0, all, 0.03, 0.004, 0.01, i -> {
            if (i == 0) return (play, t) -> new Keys();
            Wits w = new Wits(i + 40);
            w.follow(0);
            return (play, t) -> {
                Keys k = w.think(play, 1 / 60.0);
                w.taken();
                return k;
            };
        });
        int[] slides = {0}, climbs = {0};
        boolean[] low = new boolean[all], up = new boolean[all];
        p.then = i -> {
            Body b = p.plays[i].now();
            if (b.slide > 0 && !low[i]) slides[0]++;
            if (b.climb > 0 && !up[i]) climbs[0]++;
            low[i] = b.slide > 0;
            up[i] = b.climb > 0;
        };
        // up the stairs, over to the ledges, onto the gallery, into the hall, up into the house
        for (double[] at : new double[][]{{0, 2.7, 17}, {15, 2.2, 8.5}, {-31, 3, 3}, {64, 0.02, 5}, {21, 3.3, 24}}) {
            Body lead = p.arena.body(0);
            lead.stand(at[0], at[1], at[2], 0);
            int away = all;
            double far = 0;
            for (int t = 0; t < 45 && away > 0; t++) {
                p.run(1);
                away = 0;
                for (int i = 1; i < all; i++) {
                    Body b = p.arena.body(i);
                    double d = Math.hypot(b.x - at[0], b.z - at[2]);
                    if (d < 5.5 && Math.abs(b.y - at[1]) < 1.9) continue;
                    away++;
                    far = d;
                }
            }
            assertEquals(0, away, "they never got to " + at[0] + ", " + at[1] + ", " + at[2] + ": one is " + far + " m off");
        }
        assertTrue(slides[0] > 3 && climbs[0] > 3, slides[0] + " slides, " + climbs[0] + " climbs");
    }
}
