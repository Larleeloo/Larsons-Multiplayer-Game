package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Where a run begins: all there is in the yard is within reach, and what its signs ask of one can be done. */
class GatehouseTest {

    private static final Layout ROOM = Layout.of(Site.GATEHOUSE);
    private static final double WALK = 3.36;

    /** Somebody who knows where they want to go. */
    private static final class Runner {
        final Course c;

        Runner(double x, double z) {
            c = new Course(ROOM.ground(), x, z, 0);
        }

        /** Straight to (x, z), {@code buttons} held; {@code jump}: how far before it they ask for a jump, each once. */
        Runner to(double x, double z, int buttons, double... jump) {
            Body b = c.body;
            boolean[] did = new boolean[jump.length];
            for (int t = 0; t < 1200; t++) {
                double dx = x - b.x, dz = z - b.z, far = Math.hypot(dx, dz), yaw = Math.atan2(dx, dz);
                if (far < 0.35) return this;
                int press = 0;
                for (int i = 0; i < jump.length; i++) {
                    if (did[i] || far > jump[i]) continue;
                    did[i] = true;
                    press = Keys.JUMP;
                    break;
                }
                int and = buttons | press;
                c.run(1, 0, 1, yaw, and);
            }
            return fail("they never got to " + x + ", " + z + " but stand at " + b);
        }

        Runner up(String where) {
            assertTrue(c.body.y > WALK - 0.1, where + ": they are at " + c.body);
            return this;
        }
    }

    @Test
    void allThatIsInTheYardIsWithinReach() {
        Paths p = Paths.of(ROOM);
        assertTrue(Run.fit(ROOM, p));
        double[] s = ROOM.starts.get(0);
        boolean[] go = p.from(p.at(s[0], s[1], s[2]));
        assertEquals(3, ROOM.gates.size());
        for (Layout.Gate g : ROOM.gates) reach(p, go, g.x(), g.y(), g.z() + 1.4, 0.8, "a gate");
        // (they are opened from as far as one can reach)
        reach(p, go, ROOM.chest[0], ROOM.chest[1], ROOM.chest[2], Run.CHEST_REACH - 1, "the chest");
        reach(p, go, ROOM.shop[0], ROOM.shop[1], ROOM.shop[2], Run.CHEST_REACH - 1, "the shop");
        assertEquals(4, ROOM.dummies.size());
        for (double[] d : ROOM.dummies) reach(p, go, d[0], d[1], d[2] - 1, 1, "a straw man");
        // up on the walls beside either gate, and behind
        reach(p, go, -25, WALK, -31, 0.8, "the wall to the left");
        reach(p, go, 25, WALK, -31, 0.8, "the wall to the right");
        reach(p, go, 8, WALK, 31, 0.8, "the wall behind");
        // nobody comes to harm there, and nothing comes up out of the ground
        assertEquals(0, ROOM.site.size().more);
        assertTrue(ROOM.graves.isEmpty());
    }

    private static void reach(Paths p, boolean[] go, double x, double y, double z, double within, String what) {
        for (int i = 0; i < p.count(); i++) if (go[i] && Math.hypot(p.x(i) - x, p.z(i) - z) < within && Math.abs(p.y(i) - y) < 0.6) return;
        fail("nobody gets to " + what);
    }

    @Test
    void oneGetsAllTheWayRoundOnTheWalls() {
        double w = 31.0;
        Runner r = new Runner(-12.0, -29.45).to(-20.7, -29.45, 0).to(-22, -w, 0).up("the stairs").to(-30.6, -w, 0).to(-w, -27, 0).up("the first corner");
        // the gaps: sprint and jump; jump, then dash; sprint, jump, dash at the end
        r.to(-w, -14.5, Keys.SPRINT, 6.7).up("the first gap");
        r.to(-w, -0.9, Keys.SPRINT, 7.7, 4.4).up("the second gap");
        r.to(-w, 0.6, 0).to(-w, 18.4, Keys.SPRINT, 10.2, 5.0).up("the third gap");
        r.to(-w, 29.6, 0).to(-28.6, w, 0).up("the second corner");
        // under the beams in slides
        for (int i = 0; i < 3; i++) r.to(-24.4 + i * 4.6, w, Keys.SPRINT).to(-20.2 + i * 4.6, w, Keys.SPRINT | Keys.CROUCH).up("beam " + (i + 1));
        r.to(29.6, w, 0).to(w, 29.0, 0).up("the third corner");
        // over what stands in the way
        r.to(w, 12.6, 0).to(w, 9.0, 0, 3.3).to(w, 7.2, 0).to(w, 3.6, 0, 3.1).to(w, 1.4, 0).to(w, -3.4, 0, 4.2).up("what stands in the way");
        r.to(w, -29.6, 0).to(28, -w, 0).to(21.8, -w, 0).to(20.7, -29.45, 0).to(11.8, -29.45, 0);
        assertTrue(r.c.body.y < 0.3, "down again: " + r.c.body);
    }

    @Test
    void whoeverFallsOffTheWallClimbsUpAgain() {
        // by the ledges beside the last gap: a low one, a higher one, the wall
        Runner r = new Runner(-17.6, 5.2).to(-20.4, 5.2, 0, 2.2).to(-24.6, 5.2, 0, 2.2).to(-31.0, 5.2, 0, 1.9).up("the ledges");
        // and straight up the side of the higher one
        r = new Runner(-26.6, -2.4).to(-26.6, 1.4, 0, 2.0);
        assertEquals(Places.HIGH, r.c.body.y, 0.1);
    }

    @Test
    void nobodyGetsOut() {
        Random n = new Random(4);
        Ground g = ROOM.ground();
        for (int i = 0; i < 40; i++) {
            // from somewhere on the wall over its breastwork, or wherever they come to
            double along = n.nextDouble() * 56 - 28, yaw = i % 4 * Math.PI / 2, x = i % 4 == 1 ? 31 : i % 4 == 3 ? -31 : along, z = i % 4 == 0 ? 31 : i % 4 == 2 ? -31 : along;
            Course c = new Course(g, x, z, yaw);
            for (int t = 0; t < 240; t++) {
                c.run(1, 0, 1, yaw + 0.5 * Math.sin(t * 0.05), Keys.SPRINT | (n.nextInt(12) == 0 ? Keys.JUMP : 0));
                Body b = c.body;
                assertTrue(Math.max(Math.abs(b.x), Math.abs(b.z)) < Gatehouse.LAST + 0.01 && b.y > -1, "out: " + b);
            }
        }
    }
}
