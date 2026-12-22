package com.larsons.game.shooter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The players the program runs: they get about the plain room as a player can, and take part. */
class WitsTest {

    private static final int BOTS = 15;

    @Test
    void theyRunJumpDashSlideClimbAndShoot() {
        PlainRoom room = new PlainRoom(PlainRoom.LARGEST, 1);
        Pretend p = new Pretend(room, BOTS, 60, 0.03, 0.004, 0.01, i -> {
            Wits w = new Wits(i + 1);
            return (play, t) -> {
                Keys k = w.think(play, 1 / 60.0);
                w.taken();                        // (each time a player here is asked, one tick is played)
                return k;
            };
        });
        Body[] was = new Body[BOTS];
        double[] went = new double[BOTS], still = new double[BOTS], longest = new double[BOTS];
        int[] did = new int[5];
        p.then = i -> {
            Body b = p.plays[i].now();
            if (was[i] == null) was[i] = new Body(b);
            Body o = was[i];
            if (!b.ground && o.ground && b.vy > 2) did[0]++;
            if (b.dash > 0 && o.dash == 0) did[1]++;
            if (b.slide > 0 && o.slide == 0) did[2]++;
            if (b.climb > 0 && o.climb == 0) did[3]++;
            if (b.shove == Hands.SHOVE_EVERY) did[4]++;
            double d = Math.hypot(b.x - o.x, b.z - o.z);
            went[i] += d;
            still[i] = d < 0.005 && b.climb == 0 ? still[i] + 1 / 60.0 : 0;
            longest[i] = Math.max(longest[i], still[i]);
            assertTrue(b.y > -30, "a bot fell out of the room at " + o.x + ", " + o.z);
            o.set(b);
        };
        p.run(45);
        int hits = 0, right = 0;
        for (int i = 0; i < BOTS; i++) {
            assertTrue(went[i] > 80, "bot " + i + " went " + went[i] + " m");
            assertTrue(longest[i] < 8, "bot " + i + " stood still for " + longest[i] + " s");
            hits += p.arena.seat(i).hits;
            right += p.plays[i].corrections();
        }
        String all = did[0] + " jumps, " + did[1] + " dashes, " + did[2] + " slides, " + did[3] + " climbs, " + did[4] + " shoves, " + hits + " hits";
        assertTrue(did[0] > 40 && did[1] > 5 && did[2] > 5 && did[3] > 5 && did[4] > 0 && hits > 100, all);
        assertTrue(right <= 3, right + " times put right");
    }
}
