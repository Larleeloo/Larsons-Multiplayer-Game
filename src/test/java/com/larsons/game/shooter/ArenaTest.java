package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** A room of the shooter's on the host and what the players see of it, over lines good and bad. */
class ArenaTest {

    private static final Site HALL = new Site(Site.Size.HALL, 11, false), FIELD = new Site(Site.Size.FIELD, 12, true), LARGE = new Site(Site.Size.FIVE, 13, false);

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
                    if (f.pellets().stream().anyMatch(q -> q.monster() >= 0)) n[1]++;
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
        Pretend p = new Pretend(HALL, 5, 16, 0.02, 0.002, 0, Pretend.Wild::new);
        int[] shown = shown(p, 40);
        assertEquals(0, sum(p, Play::corrections), "somebody was put right");
        int hits = 0, shots = 0, hurts = 0;
        for (int i = 0; i < 16; i++) {
            hits += p.hero(i).hits;
            shots += p.hero(i).shots;
            hurts += p.hero(i).hurts;
        }
        assertTrue(shots > 500 && hits > 120 && hurts > 50, shots + " shots, " + hits + " hits, hurt " + hurts + " times");
        // what a player saw themselves hit, they hit (but for what is still on its way)
        assertEquals(shown[0], shots, 20);
        assertEquals(shown[1], hits, 12);
        assertEquals(shown[2], hurts, 4 + hurts * 0.05);
    }

    @Test
    void whatTheyDoWithTheirPocketsIsTheSameOnBothSides() {
        Pretend p = new Pretend(HALL, 9, 16, 0.02, 0.002, 0, Pretend.Wild::busy).arm();
        // (what is given to them their own computer cannot know beforehand, all else it does)
        int[] given = new int[16];
        int[] did = new int[6];
        p.then = i -> {
            for (Play.Event e; (e = p.plays[i].event()) != null; ) {
                if (e instanceof Play.Took || e instanceof Play.Gained || e instanceof Play.Opened) given[i]++;
                if (e instanceof Play.Took t) did[t.item() != null ? 0 : 1]++;
                if (e instanceof Play.Used u && u.who() == i) did[2]++;
                if (e instanceof Play.Launched l && l.charge().who == i) did[l.charge().item == null ? 3 : 4]++;
                if (e instanceof Play.Hit h && h.burn()) did[5]++;
            }
        };
        p.run(40);
        // (with a gun they have just been given in hand they go faster or slower, until their computer knows of it: that is all it comes to)
        for (Play a : p.plays) assertTrue(a.worst() < 0.1, "put right by " + a.worst() + " m");
        for (int i = 0; i < 16; i++) assertTrue(p.plays[i].differed() <= given[i] + 1, "player " + i + ": differed " + p.plays[i].differed() + " times, and was given something " + given[i] + " times");
        int[] least = {30, 20, 60, 8, 40, 10};
        for (int i = 0; i < least.length; i++) assertTrue(did[i] >= least[i], "of " + i + " only " + did[i]);
    }

    @Test
    void sixteenPlayersAndSixtyMonstersGoThroughABadLine() {
        for (Site site : new Site[]{FIELD, LARGE}) {
            // a tenth of a second there and back again and half as much, uneven, one packet in fifty lost
            Pretend p = new Pretend(site, 12, 16, 0.08, 0.015, 0.02, Pretend.Wild::new);
            int[] most = new int[1];
            for (int i = 0; i < 30; i++) {
                p.run(0.5);
                most[0] = Math.max(most[0], (int) p.arena.monsters().stream().filter(Monster::fights).count());
                // (for so many it can be hundreds: everyone is told how many)
                if (i == 9) assertEquals(p.arena.left(), p.plays[3].left(), 6);
                if (i == 9 && site == LARGE) assertTrue(p.arena.left() > 255, "only " + p.arena.left() + " to beat");
            }
            assertTrue(most[0] > 50, "only " + most[0] + " monsters at once");
            int[] shown = shown(p, 30);
            double minutes = 16 * 0.75;
            assertTrue(sum(p, Play::corrections) / minutes < 4, site + ": " + sum(p, Play::corrections) + " corrections");
            double worst = 0;
            for (Play a : p.plays) worst = Math.max(worst, a.worst());
            assertTrue(worst < 0.4, site + ": put right by " + worst + " m");
            assertTrue(shown[1] > 100, shown[1] + " hits");
            assertTrue(p.kilobits() < 270, site + ": " + p.kilobits() + " kbit/s a player");
            assertTrue(p.arena.sentBytes() / (double) p.arena.sent() < 1000);
        }
    }

    @Test
    void whatOthersSeeIsWhereOneWent() {
        // one runs in a circle at an even pace, out in the yard; another watches over a bad line
        Pretend p = new Pretend(Grounds.ALL, 0, 2, 0.05, 0.01, 0.01, i -> (play, t) -> {
            Keys k = new Keys();
            if (i == 0) {
                k.ahead = 1;
                k.yaw = (float) (t * 0.8);
            }
            return k;
        });
        p.arena.body(0).stand(-14, 0, 0, 0);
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
        double step = Motion.RUN * Gun.BASIC.speed() / 60;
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
        Pretend p = new Pretend(Site.GATEHOUSE, 0, 16, 0.02, 0.002, 0, i -> (play, t) -> new Keys());
        p.run(3);
        long before = p.arena.sentBytes();
        int packets = p.arena.sent();
        p.run(2);
        double each = (p.arena.sentBytes() - before) / (double) (p.arena.sent() - packets);
        assertTrue(each < 106, each + " bytes a packet, though nothing moves");
    }

    @Test
    void aNewcomerSeesWhoIsThereAndSomeoneWhoLeavesIsGone() {
        Pretend p = new Pretend(FIELD, 6, 3, 0.03, 0.004, 0.02, i -> (play, t) -> new Keys());
        p.run(8);
        Trail.Spot spot = new Trail.Spot();
        assertTrue(p.plays[0].player(2, spot) && p.plays[2].player(0, spot) && !p.plays[0].player(5, spot));
        int seen = 0, there = 0;
        for (int i = 0; i < Arena.MONSTERS; i++) if (p.plays[1].monster(i, spot)) seen++;
        for (Monster m : p.arena.monsters()) if (m.there()) there++;
        assertTrue(there > 5, there + " monsters");
        assertEquals(there, seen, 1);
        assertEquals(p.arena.left(), p.plays[1].left(), 1);
        assertEquals(Arena.FIGHT, p.plays[1].phase());
        assertTrue(p.plays[1].stat(0).there && p.plays[1].stat(2).there && !p.plays[1].stat(3).there);
        p.arena.leave(2);
        p.run(1);
        assertFalse(p.plays[0].player(2, spot));
        assertFalse(p.plays[0].stat(2).there);
        assertTrue(p.plays[0].player(1, spot));
    }

    @Test
    void whoeverLeavesIsGoneForEveryoneHoweverGoodTheirLineIs() {
        // (so good that they have had the last tick's packet by the time somebody leaves)
        Pretend p = new Pretend(Site.GATEHOUSE, 0, 12, 0, 0.004, 0.02, i -> (play, t) -> {
            Keys k = new Keys();
            k.ahead = 1;
            k.yaw = (float) (t * (0.5 + i * 0.1));
            return k;
        });
        p.run(3);
        Trail.Spot spot = new Trail.Spot();
        for (int i = 11; i > 0; i--) {
            for (int k = 0; k < i; k++) assertTrue(p.plays[k].player(i, spot));
            p.arena.leave(i);
            p.run(0.8);
            for (int k = 0; k < i; k++) assertFalse(p.plays[k].player(i, spot), "player " + k + " still sees player " + i);
        }
    }

    @Test
    void theLastWordCountsWhateverTimeItIsDated() {
        Trail t = new Trail();
        t.add(100, 1, 0, 0, 0, 0, 5, true);
        t.add(110, 2, 0, 0, 0, 0, 5, false);
        t.add(104, 3, 0, 0, 0, 0, 6, false);
        Trail.Spot s = new Trail.Spot();
        assertTrue(t.at(105, s));
        assertEquals(1.5, s.x, 1e-9, "between the two it was dated between");
        assertTrue(t.at(111, s));
        assertEquals(3, s.x, 1e-9);
        assertEquals(6, s.is);
        assertEquals(6, t.lastIs());
    }

    @Test
    void whatLiesAboutAndHowEveryoneIsReachesEveryone() {
        Pretend p = new Pretend(HALL, 4, 3, 0.05, 0.01, 0.05, i -> (play, t) -> new Keys());
        p.run(1);
        Gun[] guns = {Gun.even(Gun.Kind.SHOTGUN, 0.7), Gun.of(Gun.Kind.PISTOL, 20, 90, 100, 3, 40, 50, 60)};
        Body b = p.arena.body(0);
        p.whole = false;
        // (more than what mends by itself)
        p.hero(1).health = 72;
        p.hero(1).score = 1234;
        p.hero(1).coins = 77;
        p.arena.body(2).guns[0] = guns[1];
        p.arena.body(2).loads[0] = Ammo.ICE;
        p.arena.body(2).boosts[Item.JUMP.ordinal()] = 999;
        p.hero(1).shield = 40;
        for (int i = 0; i < 2; i++) p.arena.put(Loot.of(b.x + i, b.y, b.z, Slot.of(guns[i], 3 + i, Ammo.of(2 + i))));
        p.arena.put(Loot.box(b.x - 2, b.y, b.z, 135, Ammo.FIRE));
        int item = p.arena.put(Loot.item(b.x - 3, b.y, b.z, Item.KINETIC));
        p.run(1);
        Trail.Spot spot = new Trail.Spot();
        for (Play a : p.plays) {
            assertEquals(72, a.stat(1).health);
            assertEquals(1234, a.stat(1).score);
            assertEquals(77, a.stat(1).coins);
            assertEquals(40, a.stat(1).shield);
            assertEquals(guns[1], a.stat(2).gun);
            assertTrue(a.stat(2).has(Item.JUMP) && !a.stat(2).has(Item.SPEED) && !a.stat(1).has(Item.JUMP));
            if (a.number != 2) assertTrue(a.player(2, spot) && Pack.loads(spot.is) == Ammo.ICE && Pack.using(spot.is) == null);
            for (int i = 0; i < 2; i++) {
                assertEquals(guns[i], a.loot(i).gun());
                assertEquals(3 + i, a.loot(i).loaded());
                assertEquals(Ammo.of(2 + i), a.loot(i).loads());
                assertEquals(b.x + i, a.loot(i).x(), 0.06);
            }
            assertTrue(a.loot(2).box());
            assertEquals(135, a.loot(2).loaded());
            assertEquals(Ammo.FIRE, a.loot(2).loads());
            assertEquals(b.x - 2, a.loot(2).x(), 0.06);
            assertEquals(Item.KINETIC, a.loot(item).item());
            assertFalse(a.loot(item).box());
            assertNull(a.loot(item + 1));
        }
        // it opens for whoever comes by, and all of them are told
        int[] had = new int[p.plays.length];
        for (int i = 0; i < had.length; i++) {
            p.arena.body(i).ammo[1] = had[i] = 200;
            while (p.plays[i].event() != null) {}
        }
        b.stand(b.x - 1.7, b.y, b.z, 0);
        p.run(1);
        for (int i = 0; i < had.length; i++) {
            assertNull(p.plays[i].loot(2));
            assertEquals(335, p.plays[i].now().ammo[1]);
            Play.Event e;
            int told = 0;
            while ((e = p.plays[i].event()) != null) if (e instanceof Play.Opened o) {
                assertEquals(new Play.Opened(0, Ammo.FIRE, 135), o);
                told++;
            }
            assertEquals(1, told, "player " + i);
        }
        p.arena.loot()[0] = null;
    }

    @Test
    void whatLiesThereBeforeAnybodyComesIsSeenByThemAll() {
        Pretend p = new Pretend(HALL, 3, 2, 0.03, 0.004, 0.02, i -> (play, t) -> new Keys());
        p.arena.stock(2);
        int boxes = p.arena.boxes();
        assertTrue(boxes >= 5, boxes + " boxes");
        p.run(2);
        for (Play a : p.plays) {
            int seen = 0;
            for (int i = 0; i < Arena.THINGS; i++) if (a.loot(i) != null && a.loot(i).box()) seen++;
            assertEquals(boxes, seen);
        }
    }

    @Test
    void aShoveThrowsWhatIsInFrontFourMetresBack() {
        Arena a = new Arena(1, 0, Layout.of(Site.GATEHOUSE), -1, false, 1);
        a.join(new Hero(0, "Ann", new Stash(), Pretend.guest(w -> {})));
        a.tick();
        Body b = a.body(0);
        b.stand(-9, 0, 6, 0);
        // one in front, one behind, one too far
        Monster[] m = {a.add(Monster.Kind.ZOMBIE, -9, 0, 8), a.add(Monster.Kind.ZOMBIE, -9, 0, 4), a.add(Monster.Kind.ZOMBIE, -9, 0, 10.5)};
        for (Monster o : m) {
            o.health = o.whole = 50;
            o.state = Monster.RISE;
            o.left = 500;
        }
        for (int i = 0; i < 4; i++) a.tick();
        Keys k = new Keys();
        k.buttons = Keys.SHOVE;
        k.seen = a.now() * 16;
        a.received(0, packet(k, 0));
        double far = 0;
        for (int i = 0; i < 40; i++) {
            a.tick();
            far = Math.max(far, m[0].z);
        }
        assertEquals(8 + Hands.SHOVE_BACK, far, 0.1);
        assertEquals(4, m[1].z, 0.01);
        assertEquals(10.5, m[2].z, 0.01);
        assertTrue(m[0].stunned > 0 && m[0].health < 50);
    }

    /** One input of a player's, as it comes in. */
    static com.larsons.game.net.Wire.Reader packet(Keys k, int number) {
        com.larsons.game.net.Wire.Writer w = new com.larsons.game.net.Wire.Writer().i32(number).i32(0).i16(0).u8(1);
        k.round().write(w);
        return new com.larsons.game.net.Wire.Reader(w.toBytes());
    }

    @Test
    void whoeverStandsInTheWayIsNotWalkedThrough() {
        Ground g = Course.ROOM.ground();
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
        Pretend p = new Pretend(HALL, 3, 2, 0.01, 0, 0, Pretend.Wild::new);
        p.run(2);
        java.util.Random n = new java.util.Random(4);
        for (int i = 0; i < 3000; i++) {
            byte[] b = new byte[2 + n.nextInt(120)];
            n.nextBytes(b);
            // (the right room, or nobody would look at the rest)
            b[0] = 0;
            b[1] = 7;
            p.received(n.nextInt(2), b);
            p.told(n.nextInt(2), b, p.time());
        }
        p.run(3);
        Trail.Spot spot = new Trail.Spot();
        assertTrue(p.plays[1].player(0, spot));
        Body b = p.arena.body(0);
        assertTrue(Double.isFinite(b.x) && Double.isFinite(b.y) && b.y > p.arena.ground.lowest - 2);
    }
}
