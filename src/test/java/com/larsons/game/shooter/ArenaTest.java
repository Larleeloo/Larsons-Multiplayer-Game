package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The shooter's world on the host and what the players see of it, over lines good and bad. */
class ArenaTest {

    private static final PlainRoom LARGE = new PlainRoom(PlainRoom.LARGEST, 1), SMALL = new PlainRoom(120, 1);

    private static int sum(Pretend p, java.util.function.ToIntFunction<Play> what) {
        int n = 0;
        for (Play a : p.plays) n += what.applyAsInt(a);
        return n;
    }

    /** Runs {@code p} and counts what each player's own screen said of their shots: {fired, met a monster, was hit}. */
    private static int[] shown(Pretend p, double seconds) {
        int[] n = new int[3];
        p.then = i -> {
            for (Play.Event e; (e = p.plays[i].event()) != null; ) {
                if (e instanceof Play.Fired f && f.who() == i) {
                    n[0]++;
                    if (f.monster() >= 0) n[1]++;
                }
                if (e instanceof Play.Hurt) n[2]++;
            }
        };
        p.run(seconds);
        p.then = i -> {};
        return n;
    }

    @Test
    void onAGoodLineNobodyIsEverPutRight() {
        Pretend p = new Pretend(SMALL, 16, 60, 0.02, 0.002, 0, Pretend.Wild::new);
        int[] shown = shown(p, 40);
        assertEquals(0, sum(p, Play::corrections), "somebody was put right");
        int hits = 0, shots = 0, hurts = 0;
        for (int i = 0; i < 16; i++) {
            hits += p.arena.seat(i).hits;
            shots += p.arena.seat(i).shots;
            hurts += p.arena.seat(i).hurts;
        }
        assertTrue(shots > 500 && hits > 200, shots + " shots, " + hits + " hits");
        // what a player saw themselves hit, they hit (but for what is still on its way)
        assertEquals(shown[0], shots, 20);
        assertEquals(shown[1], hits, 12);
        assertEquals(shown[2], hurts, 4 + hurts * 0.05);
        assertEquals(hits, sum(p, Play::hits), 12);
    }

    @Test
    void sixteenPlayersAndSixtyMonstersGoThroughABadLine() {
        // a tenth of a second there and back again and half as much, uneven, one packet in fifty lost
        Pretend p = new Pretend(LARGE, 16, 60, 0.08, 0.015, 0.02, Pretend.Wild::new);
        int[] shown = shown(p, 60);
        double minutes = 16;
        assertTrue(sum(p, Play::corrections) / minutes < 2, sum(p, Play::corrections) + " corrections");
        double worst = 0;
        for (Play a : p.plays) worst = Math.max(worst, a.worst());
        assertTrue(worst < 0.4, "put right by " + worst + " m");
        int hits = 0;
        for (int i = 0; i < 16; i++) hits += p.arena.seat(i).hits;
        assertEquals(shown[1], hits, 5 + shown[1] * 0.02);
        assertTrue(p.kilobits() < 270, p.kilobits() + " kbit/s a player");
        assertTrue(p.arena.sentBytes() / (double) p.arena.sent() < 1000);
    }

    @Test
    void whatOthersSeeIsWhereOneWent() {
        // one runs in a circle at an even pace; another watches over a bad line
        Pretend p = new Pretend(SMALL, 2, 0, 0.05, 0.01, 0.01, i -> (play, t) -> {
            Keys k = new Keys();
            if (i == 0) {
                k.ahead = 1;
                k.yaw = (float) (t * 0.8);
            }
            return k;
        });
        p.run(4);
        double[] was = {Double.NaN, 0, 0, 0};
        double[] rough = new double[3];
        Trail.Spot spot = new Trail.Spot();
        p.then = i -> {
            if (i != 1 || !p.plays[1].player(0, spot)) return;
            // (it is somewhere on its circle, going at its pace)
            double vx = spot.x - was[0], vz = spot.z - was[1];
            if (!Double.isNaN(was[0]) && rough[2]++ > 1) rough[0] = Math.max(rough[0], Math.hypot(vx - was[2], vz - was[3]));
            was[0] = spot.x;
            was[1] = spot.z;
            was[2] = vx;
            was[3] = vz;
        };
        p.run(20);
        assertTrue(rough[2] > 1000, "seen " + rough[2] + " times");
        double step = Motion.RUN * Hands.Gun.LIGHT.speed() / 60;
        assertTrue(rough[0] < step * 0.45, "a step changed by " + rough[0] + " m of " + step);
        // and they stop where they stop
        for (int i = 0; i < 2; i++) p.minds[i] = (play, t) -> new Keys();
        p.run(2);
        assertTrue(p.plays[1].player(0, spot));
        Body b = p.arena.body(0);
        assertEquals(b.x, spot.x, 0.01);
        assertEquals(b.y, spot.y, 0.01);
        assertEquals(b.z, spot.z, 0.01);
    }

    @Test
    void whatStandsStillCostsNothing() {
        Pretend p = new Pretend(SMALL, 16, 0, 0.02, 0.002, 0, i -> (play, t) -> new Keys());
        p.run(3);
        long before = p.arena.sentBytes();
        int packets = p.arena.sent();
        p.run(2);
        double each = (p.arena.sentBytes() - before) / (double) (p.arena.sent() - packets);
        assertTrue(each < 95, each + " bytes a packet, though nothing moves");
    }

    @Test
    void aNewcomerSeesWhoIsThereAndSomeoneWhoLeavesIsGone() {
        Pretend p = new Pretend(SMALL, 3, 20, 0.03, 0.004, 0.02, i -> (play, t) -> new Keys());
        p.run(6);
        Trail.Spot spot = new Trail.Spot();
        assertTrue(p.plays[0].player(2, spot) && p.plays[2].player(0, spot) && !p.plays[0].player(5, spot));
        int seen = 0;
        for (int i = 0; i < Arena.MONSTERS; i++) if (p.plays[1].monster(i, spot)) seen++;
        assertTrue(seen > 10, seen + " monsters");
        p.arena.leave(2);
        p.run(1);
        assertFalse(p.plays[0].player(2, spot));
        assertTrue(p.plays[0].player(1, spot));
    }

    @Test
    void aShoveThrowsWhatIsInFrontFourMetresBack() {
        Arena a = new Arena(SMALL, 3, 1);
        a.join(0, w -> {});
        a.tick();
        for (Monster m : a.monsters()) {
            m.kind = Monster.Kind.WALKER;
            m.health = 5;
            m.state = Monster.RISE;
            m.left = 500;
        }
        Body b = a.body(0);
        b.stand(-9, 0, 6, 0);
        // one in front, one behind, one too far
        put(a.monsters().get(0), -9, 8);
        put(a.monsters().get(1), -9, 4);
        put(a.monsters().get(2), -9, 10.5);
        for (int i = 0; i < 4; i++) a.tick();
        Keys k = new Keys();
        k.buttons = Keys.SHOVE;
        k.seen = a.now() * 16;
        a.received(0, packet(k, 0));
        double far = 0;
        for (int i = 0; i < 40; i++) {
            a.tick();
            far = Math.max(far, a.monsters().get(0).z);
        }
        assertEquals(8 + Hands.SHOVE_BACK, far, 0.1);
        assertEquals(4, a.monsters().get(1).z, 0.01);
        assertEquals(10.5, a.monsters().get(2).z, 0.01);
        assertTrue(a.monsters().get(0).stunned > 0);
    }

    private static void put(Monster m, double x, double z) {
        m.x = x;
        m.z = z;
        m.y = 0;
        m.vx = m.vz = 0;
    }

    static byte[] packet(Keys k, int number) {
        com.larsons.game.net.Wire.Writer w = new com.larsons.game.net.Wire.Writer().i32(number).i32(0).i16(0).u8(1);
        k.round().write(w);
        return w.toBytes();
    }

    @Test
    void whoeverStandsInTheWayIsNotWalkedThrough() {
        Ground g = SMALL.ground;
        Ground.Feel f = new Ground.Feel();
        Body b = new Body().stand(-9, 0, 0, 0);
        Posts posts = new Posts();
        posts.add(-9, 0, 3, 0.32, 1.8);
        Keys k = new Keys();
        k.ahead = 1;
        for (int i = 0; i < 120; i++) Motion.step(g, f, b, k, posts);
        assertTrue(b.z < 3 - 0.45, "walked into it, to " + b.z);
        assertTrue(b.z > 3 - 0.7);
        // a little to the side one slips past
        b.stand(-8.8, 0, 0, 0);
        for (int i = 0; i < 120; i++) Motion.step(g, f, b, k, posts);
        assertTrue(b.z > 4, "held up at " + b.z);
        // a dash goes between them
        b.stand(-9, 0, 0, 0);
        for (int i = 0; i < 40; i++) {
            k.buttons = i == 5 || i == 12 ? Keys.JUMP : 0;
            Motion.step(g, f, b, k, posts);
        }
        assertTrue(b.z > 4, "dashed only to " + b.z);
    }

    @Test
    void packetsOfNonsenseAreDropped() {
        Pretend p = new Pretend(SMALL, 2, 10, 0.01, 0, 0, Pretend.Wild::new);
        p.run(2);
        java.util.Random n = new java.util.Random(4);
        for (int i = 0; i < 3000; i++) {
            byte[] b = new byte[n.nextInt(120)];
            n.nextBytes(b);
            p.arena.received(n.nextInt(2), b);
            p.plays[n.nextInt(2)].received(b, p.time());
        }
        p.run(3);
        Trail.Spot spot = new Trail.Spot();
        assertTrue(p.plays[1].player(0, spot));
        Body b = p.arena.body(0);
        assertTrue(Double.isFinite(b.x) && Double.isFinite(b.y) && b.y > SMALL.ground.lowest - 2);
    }
}
