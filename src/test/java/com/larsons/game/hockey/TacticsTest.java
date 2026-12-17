package com.larsons.game.hockey;

import com.larsons.game.lobby.Move;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How a bot plays air hockey: it plays a whole game out, both ends score, and it keeps its mallet in its half. */
class TacticsTest {

    /** A game between two bots, to 7: how it ended ({score 0, score 1, seconds taken}). */
    private static int[] game(long seed, double skill0, double skill1) {
        Rink r = new Rink();
        r.here(0, true);
        r.here(1, true);
        r.newGame((int) (seed & 1));
        Tactics[] bots = {new Tactics(seed * 31 + 1, skill0), new Tactics(seed * 31 + 2, skill1)};
        int ticks = 0;
        while (r.phase() != Rink.Phase.OVER && ticks < Move.TICK_RATE * 60 * 15) {
            for (int e = 0; e < 2; e++) {
                double[] a = bots[e].aim(r, e, Move.TICK);
                double lo = e == 0 ? -Rink.L : 0, hi = e == 0 ? 0 : Rink.L;
                assertTrue(a[0] >= lo && a[0] <= hi, "end " + e + " aims in its own half: " + a[0]);
                assertTrue(Math.abs(a[1]) < Rink.W, "and on the table: " + a[1]);
                r.aim(e, a[0], a[1]);
            }
            r.step();
            r.quantize();
            ticks++;
        }
        return new int[]{r.score(0), r.score(1), ticks / Move.TICK_RATE};
    }

    @Test
    void twoBotsPlayAGameToTheEnd() {
        int[] g = game(3, 0.7, 0.7);
        assertTrue(g[0] == Rink.TO_WIN || g[1] == Rink.TO_WIN, "someone got to " + Rink.TO_WIN + ": " + g[0] + "-" + g[1]);
        assertTrue(g[2] < 60 * 10, "in under ten minutes: " + g[2] + " s");
    }

    @Test
    void bothEndsScoreOverAFewGames() {
        int[] goals = new int[2];
        for (long seed = 1; seed <= 4; seed++) {
            int[] g = game(seed, 0.6, 0.6);
            goals[0] += g[0];
            goals[1] += g[1];
        }
        assertTrue(goals[0] > 3 && goals[1] > 3, "goals at both ends: " + goals[0] + " and " + goals[1]);
    }

    @Test
    void theSharperBotWinsMoreOften() {
        int sharp = 0;
        for (long seed = 1; seed <= 6; seed++) {
            int[] g = seed % 2 == 0 ? game(seed, 0.95, 0.15) : game(seed, 0.15, 0.95);
            int sharpEnd = seed % 2 == 0 ? 0 : 1;
            if (g[sharpEnd] == Rink.TO_WIN) sharp++;
        }
        assertTrue(sharp >= 4, "the sharp one won " + sharp + " of 6");
    }

    @Test
    void aPuckComingAtTheGoalIsMetInFrontOfIt() {
        Rink r = new Rink();
        r.here(0, true);
        r.here(1, true);
        Rink shot = put(r, -0.2, 0.05, -3.0, 0.0);
        Tactics t = new Tactics(5, 1);
        double[] a = t.aim(shot, 0, 0.5);
        assertEquals(-(Rink.L - 0.22), a[0], 0.05, "out in front of its goal");
        assertEquals(0.05, a[1], 0.05, "where the puck will cross");
    }

    @Test
    void whereAPuckCrossesOffTheRails() {
        double[] c = Tactics.crossing(0, 0.3, -2, 1, -0.6, 2);
        assertNotNull(c);
        // (0.3 m out, then on 0.3 m more: off the rail at 0.526 and back)
        double straight = 0.3 + 0.3 * (1 + 0.0);
        assertTrue(c[0] < straight && c[0] < Rink.W - Rink.PUCK_R, "folded back off the rail: " + c[0]);
        assertNull(Tactics.crossing(0, 0, 2, 0, -0.6, 2), "going the other way it never crosses");
        assertEquals(0.2, Tactics.fold(0.2), 1e-9);
        assertEquals(Rink.W - Rink.PUCK_R - 0.1, Tactics.fold(Rink.W - Rink.PUCK_R + 0.1), 1e-9);
        assertEquals(-(Rink.W - Rink.PUCK_R) + 0.1, Tactics.fold(-(Rink.W - Rink.PUCK_R) - 0.1), 1e-9);
    }

    /** {@code r} with the puck at (pu, pv) going (vu, vv), in play. */
    private static Rink put(Rink r, double pu, double pv, double vu, double vv) {
        r.pu = pu;
        r.pv = pv;
        r.pvu = vu;
        r.pvv = vv;
        r.phase = Rink.Phase.PLAY;
        return r;
    }
}
