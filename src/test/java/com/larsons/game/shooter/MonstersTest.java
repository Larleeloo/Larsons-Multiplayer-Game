package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The twelve kinds of monster: what each of them does to somebody who lets it, that one can see it coming, and the way out of it. */
class MonstersTest {

    /** Ticks a second; and for how many a banshee draws her breath. */
    private static final int RATE = Motion.RATE, BREATH = 60;

    /** One of these, face to face with the player, who stands at (-9, 0, 0): {@code far} metres ahead of them, up on its feet already and about to begin. */
    private static Monster comes(Yard y, Monster.Kind k, double far) {
        Monster m = y.arena.add(k, -9, 0, far);
        m.state = Monster.WALK;
        m.wait = 0;
        m.yaw = Math.PI;
        return m;
    }

    /** Until it does {@code state}, {@code ticks} at most: how long that was. */
    private static int until(Yard y, Monster m, int state, int ticks) {
        for (int t = 0; t < ticks; t++) {
            if (m.state == state) return t;
            y.tick(1);
        }
        return fail(m.kind + " never did " + state + ", and does " + m.state + " now");
    }

    @Test
    void eachOfThemHurtsWhoeverStandsThereAndCanBeSeenToBegin() {
        for (Monster.Kind k : Monster.Kind.values()) {
            if (k.from == 0) continue;
            Yard y = new Yard(1, 1);
            Monster m = comes(y, k, Math.min(10, k.reach + 4));
            int begun = 0, state = m.state, began = -1;
            for (int t = 0; y.heroes[0].hurts == 0; t++) {
                assertTrue(t < 15 * RATE, k + " does nothing to somebody who stands there");
                y.tick(1);
                y.heroes[0].health = Hero.FULL;
                if (m.state == Monster.WALK || m.state == Monster.DOWN) continue;
                // (from the first tick of what it does until it is felt)
                if (state != m.state && began < 0) began = t;
                state = m.state;
                begun = t - began;
            }
            assertTrue(begun >= 17, k + " could be seen for " + begun + " ticks before it hurt");
        }
    }

    /** What one of these does to somebody in so many seconds, a share of their health; {@code how}: what they do about it, asked every tick. */
    private static double does(Monster.Kind k, double far, int seconds, java.util.function.BiConsumer<Yard, Monster> how) {
        double lost = 0;
        Yard y = new Yard(1, 1);
        Monster m = comes(y, k, far);
        for (int t = 0; t < seconds * RATE; t++) {
            double had = y.heroes[0].health;
            how.accept(y, m);
            y.tick(1);
            lost += Math.max(0, had - y.heroes[0].health);
            y.heroes[0].health = Hero.FULL;
        }
        return lost / Hero.FULL;
    }

    @Test
    void whoeverRunsToOneSideIsHitALotLessByThoseWithGuns() {
        for (Monster.Kind k : new Monster.Kind[]{Monster.Kind.SKELETON, Monster.Kind.GUARD, Monster.Kind.SPECTRE, Monster.Kind.GHOST}) {
            double stands = does(k, 12, 40, (y, m) -> {}), runs = does(k, 12, 40, (y, m) -> {
                // (to and fro across its way)
                Keys q = y.keys(0);
                q.ahead = 1;
                if (q.yaw == 0) q.yaw = (float) Math.PI / 2;
                if (y.body(0).x > -4) q.yaw = (float) -Math.PI / 2;
                if (y.body(0).x < -14) q.yaw = (float) Math.PI / 2;
            });
            assertTrue(stands > 0.25, k + " takes " + stands + " of one who stands there");
            assertTrue(runs < stands * 0.62, k + " takes " + runs + " of one who runs, " + stands + " of one who stands");
        }
    }

    @Test
    void whoeverStepsBackIsOutOfReachOfABlow() {
        for (Monster.Kind k : new Monster.Kind[]{Monster.Kind.ZOMBIE, Monster.Kind.MUMMY, Monster.Kind.GRAVEDIGGER, Monster.Kind.BLOATED}) {
            Yard y = new Yard(1, 1);
            Monster m = comes(y, k, 1.6);
            for (int t = 0; m.state == Monster.WALK; t++) {
                assertTrue(t < 5 * RATE);
                y.tick(1);
            }
            y.keys(0).ahead = -1;
            for (int t = 0; m.state != Monster.WALK && m.state != Monster.DOWN; t++) {
                assertTrue(t < 5 * RATE);
                y.tick(1);
            }
            y.tick(3);
            assertEquals(0, y.heroes[0].hurts, k + " hit somebody who had walked away from it");
        }
    }

    @Test
    void theGravediggersSwingGoesRoundAndHisBlowOnlyForward() {
        Yard y = new Yard(7, 2);
        Monster m = comes(y, Monster.Kind.GRAVEDIGGER, 1.8);
        // (one before him and one behind)
        y.body(1).stand(-9, 0, 3.7, Math.PI);
        until(y, m, Monster.SPIN, 4 * RATE);
        until(y, m, Monster.WALK, 2 * RATE);
        y.tick(4);
        assertEquals(1, y.heroes[0].hurts);
        assertEquals(1, y.heroes[1].hurts);

        Yard z = new Yard(7, 2);
        z.body(1).stand(-9, 0, 40, Math.PI);
        z.tick(RATE);
        Monster o = comes(z, Monster.Kind.GRAVEDIGGER, 2.0);
        until(z, o, Monster.STRIKE, 4 * RATE);
        // (somebody comes up behind him when he is about to let go)
        while (o.left > 5) z.tick(1);
        z.body(1).stand(-9, 0, o.z + 1.6, Math.PI);
        until(z, o, Monster.WALK, 2 * RATE);
        z.tick(4);
        assertEquals(1, z.heroes[0].hurts);
        assertEquals(0, z.heroes[1].hurts, "whoever is behind him feels nothing of it");
    }

    @Test
    void aCrawlerIsInNobodysWay() {
        Yard y = new Yard(2, 1);
        Monster m = y.post(Monster.Kind.CRAWLER, -9, 0, 3, 1e6);
        y.keys(0).ahead = 1;
        y.tick(RATE * 3 / 2);
        assertTrue(y.body(0).z > 4.5, "stuck at " + y.body(0).z);
        assertTrue(m.there());
        // (a zombie is)
        Yard z = new Yard(2, 1);
        z.post(Monster.Kind.ZOMBIE, -9, 0, 3, 1e6);
        z.keys(0).ahead = 1;
        z.tick(RATE * 3 / 2);
        assertTrue(Math.hypot(z.body(0).x + 9, z.body(0).z - 3) > 0.45, "right in it");
    }

    @Test
    void aBloatedCorpseBurstsWhenItIsShotAndTakesOthersWithIt() {
        Yard y = new Yard(5, 1);
        Monster m = y.post(Monster.Kind.BLOATED, -9, 0, 12, 10), near = y.post(Monster.Kind.ZOMBIE, -9, 0, 13.4, 20), far = y.post(Monster.Kind.ZOMBIE, -9, 0, 18, 20);
        m.frozen = 0;
        double had = near.health;
        m.hit(11, Ammo.KINETIC, false, false, 0, 1, y.seat(0));
        y.arena.fell(m, y.seat(0), false);
        assertEquals(Monster.DOWN, m.state);
        y.tick(5);
        assertEquals(had, near.health, "it takes a moment");
        y.tick(RATE);
        assertEquals(Monster.DOWN, near.state);
        assertEquals(2, y.heroes[0].kills, "whoever shot it did that too");
        assertEquals(20, far.health);
        assertEquals(0, y.heroes[0].hurts, "from twelve metres off");
        // and who is near it is hurt
        Monster o = y.post(Monster.Kind.BLOATED, -9, 0, 1.6, 10);
        o.frozen = 0;
        o.hit(11, Ammo.KINETIC, false, false, 0, 1, y.seat(0));
        y.tick(RATE);
        assertEquals(1, y.heroes[0].hurts);
        // frozen through it falls to pieces instead
        Monster cold = y.post(Monster.Kind.BLOATED, -9, 0, 1.6, 10);
        cold.hit(11, Ammo.KINETIC, false, false, 0, 1, y.seat(0));
        y.tick(RATE);
        assertEquals(1, y.heroes[0].hurts);
    }

    @Test
    void aSpectreThrowsThreeOrbsOneAfterAnother() {
        Yard y = new Yard(6, 1);
        Monster m = comes(y, Monster.Kind.SPECTRE, 13);
        until(y, m, Monster.THROW, 6 * RATE);
        List<Integer> at = new ArrayList<>();
        int had = 0;
        for (int t = 0; m.state == Monster.THROW; t++) {
            int now = (int) y.arena.bolts().stream().filter(b -> b.sort == Bolt.Sort.ORB).count();
            if (now > had) at.add(t);
            had = now;
            y.tick(1);
        }
        if (y.arena.bolts().size() > had) at.add(99);
        assertEquals(3, at.size(), at.toString());
        assertTrue(at.get(1) - at.get(0) > 8, at.toString());
    }

    @Test
    void aWraithLivesOffWhomItHoldsUntilTheyAreAwayOrItIsHurt() {
        Yard y = new Yard(8, 1);
        Monster m = comes(y, Monster.Kind.WRAITH, 5);
        m.shield = 1;
        until(y, m, Monster.DRAIN, 6 * RATE);
        y.tick(75);
        assertEquals(Monster.DRAIN, m.state);
        assertTrue(y.heroes[0].hurts >= 1);
        assertTrue(m.shield > 1, "what it takes is its own");
        // a good hit, and it lets go
        double cut = (m.whole + m.shields) * 0.2;
        m.shield = 0;
        m.health = m.whole;
        m.hit(cut, Ammo.KINETIC, false, false, 0, 1, y.seat(0));
        assertEquals(Monster.HURT, m.state);
        int hurts = y.heroes[0].hurts;
        y.tick(RATE);
        assertEquals(hurts, y.heroes[0].hurts);
        // away from it, and it loses hold
        Yard z = new Yard(8, 1);
        Monster o = comes(z, Monster.Kind.WRAITH, 5);
        until(z, o, Monster.DRAIN, 6 * RATE);
        z.tick(5);
        z.body(0).stand(-9, 0, -8, 0);
        z.tick(62);
        assertTrue(o.state != Monster.DRAIN && z.heroes[0].hurts == 0, "held from " + Math.hypot(o.x + 9, o.z + 8) + " m");
    }

    @Test
    void aBansheesScreamReachesEveryoneNearAndNobodyBehindAWall() {
        Yard y = new Yard(9, 2);
        Monster m = comes(y, Monster.Kind.BANSHEE, 7);
        y.body(1).stand(-9, 0, 13, Math.PI);
        until(y, m, Monster.SCREAM, 8 * RATE);
        y.tick(110);
        assertEquals(1, y.heroes[0].hurts);
        assertEquals(1, y.heroes[1].hurts);
        // she loses her breath to a few good hits
        Yard z = new Yard(9, 1);
        Monster o = comes(z, Monster.Kind.BANSHEE, 7);
        until(z, o, Monster.SCREAM, 8 * RATE);
        z.tick(10);
        for (int i = 0; i < 4; i++) o.hit((o.whole + o.shields) * 0.06, Ammo.KINETIC, false, false, 0, 1, z.seat(0));
        assertEquals(Monster.HURT, o.state);
        z.tick(80);
        assertEquals(0, z.heroes[0].hurts);
        // (once she screams it is too late for that)
        until(z, o, Monster.SCREAM, 12 * RATE);
        z.tick(BREATH + 2);
        o.hit((o.whole + o.shields) * 0.3, Ammo.KINETIC, false, false, 0, 1, z.seat(0));
        assertEquals(Monster.SCREAM, o.state);
    }

    @Test
    void aShoveMovesTheHeavyHalfAsFarAndABossNotAtAll() {
        Map<Monster.Kind, Double> back = new EnumMap<>(Monster.Kind.class);
        for (Monster.Kind k : Monster.Kind.values()) {
            if (k == Monster.Kind.DUMMY) continue;
            Yard y = new Yard(1, 1);
            Monster m = y.arena.add(k, -9, 0, 12);
            m.state = Monster.WALK;
            m.health = m.whole = 1e6;
            m.shoved(0, 1, 0);
            y.tick(27);
            back.put(k, m.z - 12);
        }
        for (var e : back.entrySet()) {
            double far = switch (e.getKey()) {
                case MUMMY, BLOATED, GRAVEDIGGER, GUARD -> 2;
                case REAPER, BEAST, SEXTON -> 0;
                default -> 4;
            };
            // (a boss goes on with what it does, and that is to come nearer)
            if (far == 0) assertTrue(e.getValue() < 0.01, back.toString());
            else assertEquals(far, e.getValue(), 0.05, back.toString());
        }
    }

    @Test
    void whatIsHeavyGoesOnWithWhatItDoes() {
        for (Monster.Kind k : new Monster.Kind[]{Monster.Kind.ZOMBIE, Monster.Kind.SKELETON, Monster.Kind.MUMMY, Monster.Kind.GRAVEDIGGER, Monster.Kind.GUARD}) {
            Yard y = new Yard(1, 1);
            Monster m = comes(y, k, 1.6);
            for (int t = 0; m.state == Monster.WALK; t++) {
                assertTrue(t < 5 * RATE);
                y.tick(1);
            }
            int does = m.state;
            // (six light ones, of more than half of all it has together)
            for (int i = 0; i < 6; i++) m.hit((m.whole + m.shields) * 0.09, Ammo.KINETIC, false, false, 0, 1, null);
            assertEquals(k == Monster.Kind.ZOMBIE || k == Monster.Kind.SKELETON ? Monster.HURT : does, m.state, k.toString());
        }
    }

    @Test
    void noMoreThanAFewStrikeAtOneAtATime() {
        Yard y = new Yard(4, 1);
        List<Monster> all = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            double a = i * 2 * Math.PI / 9;
            Monster m = y.arena.add(i % 2 == 0 ? Monster.Kind.ZOMBIE : Monster.Kind.MUMMY, -9 + 1.5 * Math.sin(a), 0, 1.5 * Math.cos(a));
            m.state = Monster.WALK;
            m.wait = 0;
            all.add(m);
        }
        int most = 0;
        for (int t = 0; t < 5 * RATE; t++) {
            y.tick(1);
            y.heroes[0].health = Hero.FULL;
            most = Math.max(most, (int) all.stream().filter(m -> m.state == Monster.STRIKE).count());
        }
        assertEquals(Monster.AT_ONCE, most);
    }

    @Test
    void whoeverIsFarOffRunsUntilItIsNear() {
        Yard y = new Yard(4, 1);
        // (three more stand about where they do not matter: one of the last few is in a hurry sooner)
        for (int i = 0; i < 3; i++) y.arena.add(Monster.Kind.MUMMY, 40, 0, -40 + 3 * i);
        Monster m = y.arena.add(Monster.Kind.ZOMBIE, -9, 0, 30);
        m.state = Monster.WALK;
        double far = 0, near = 0;
        for (int t = 0; t < 14 * RATE; t++) {
            y.tick(1);
            y.heroes[0].health = Hero.FULL;
            double way = Math.hypot(m.x + 9, m.z), v = Math.hypot(m.vx, m.vz);
            if (way > 17) far = Math.max(far, v);
            else if (way < 14 && way > 6) near = Math.max(near, v);
        }
        double own = m.kind.speed * m.pace;
        assertEquals(1.6 * own, far, 0.1 * own);
        assertEquals(own, near, 0.1 * own);
    }

    // ---- where they can be hit

    /** Player 0 fires one shot of a sniper rifle from (-9, 0, 0) at that point; what it did to {@code m}. */
    private static double shoots(Yard y, Monster m, double tx, double ty, double tz) {
        Body b = y.arm(0, Gun.even(Gun.Kind.SNIPER, 0.5), Ammo.KINETIC);
        Keys k = y.keys(0);
        k.yaw = (float) StrictMath.atan2(tx - b.x, tz - b.z);
        k.pitch = (float) StrictMath.atan2(ty - b.eyes(), Math.hypot(tx - b.x, tz - b.z));
        k.buttons = Keys.AIM;
        k.gun = 0;
        y.tick(RATE);
        double had = m.health + m.shield;
        y.once(0, q -> q.buttons |= Keys.FIRE);
        y.tick(4);
        return had - m.health - m.shield;
    }

    @Test
    void aHeadIsWorthMoreThanABodyWhateverShapeItHas() {
        double[] out = new double[3], body = new double[3];
        for (Monster.Kind k : new Monster.Kind[]{Monster.Kind.ZOMBIE, Monster.Kind.CRAWLER, Monster.Kind.HOUND, Monster.Kind.GRAVEDIGGER, Monster.Kind.SKELETON, Monster.Kind.SPECTRE}) {
            double[] did = new double[2];
            for (int i = 0; i < 2; i++) {
                Yard y = new Yard(0, 1);
                Monster m = y.post(k, -9, 0, 11, 1e5);
                m.shield = 0;
                // (from the side: a crawler goes behind its own head)
                m.yaw = Math.PI / 2;
                Trail.Spot at = new Trail.Spot();
                at.x = m.x;
                at.y = m.y;
                at.z = m.z;
                at.yaw = m.yaw;
                at.is = m.is();
                assertTrue(k.weak(at, out), k.toString());
                k.body(at, body);
                double[] to = i == 0 ? out : body;
                did[i] = shoots(y, m, to[0], to[1], to[2]);
            }
            assertTrue(did[1] > 5, k + ": " + did[1] + " to its body");
            assertEquals(Gun.Kind.SNIPER.critical, did[0] / did[1], 0.05, k + ": " + did[0] + " and " + did[1]);
        }
    }
}
