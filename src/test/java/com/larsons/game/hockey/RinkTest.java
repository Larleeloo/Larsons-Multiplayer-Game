package com.larsons.game.hockey;

import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import static com.larsons.game.hockey.Rink.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The air hockey table's puck and mallets: off the rails and the posts, struck by a mallet as hard as it moves,
 * into a goal (and out again on the side that let it in), the mallets kept to their halves, a game to seven, the
 * puck that stays too long in one half, nobody at the table - and the same numbers from a snapshot on, as a
 * player's own game plays it.
 */
class RinkTest {

    /** A rink with both ends taken and the puck put at (u, v) going (su, sv), in play. */
    static Rink both(double u, double v, double su, double sv) {
        Rink r = new Rink();
        r.here(0, true);
        r.here(1, true);
        put(r, u, v, su, sv);
        return r;
    }

    static void put(Rink r, double u, double v, double su, double sv) {
        r.pu = u;
        r.pv = v;
        r.pvu = su;
        r.pvv = sv;
        r.phase = Phase.PLAY;
        r.halfTime = 0;
        r.half = u < 0 ? 0 : 1;
    }

    /** End {@code end}'s mallet out of the way of its goal, by the side rail. */
    static void aside(Rink r, int end) {
        r.mu[end] = side(end) * HOME;
        r.mv[end] = W - MALLET_R;
        r.aim(end, side(end) * HOME, W);
    }

    static void ticks(Rink r, int n) {
        for (int i = 0; i < n; i++) {
            r.step();
            r.quantize();
        }
    }

    @Test
    void theFirstToComeHasThePuckAndWithNobodyItRests() {
        Rink r = new Rink();
        assertEquals(Phase.IDLE, r.phase());
        assertEquals(0, r.puckU());
        r.here(1, true);
        assertEquals(Phase.PLAY, r.phase());
        assertEquals(SERVE, r.puckU(), 1e-6, "served into the middle of end 1's half");
        assertEquals(HOME, r.malletU(1), 1e-6, "the mallet in front of its goal");
        assertEquals(-PARK_U, r.malletU(0), 1e-6, "the other mallet out of play");
        r.here(1, false);
        assertEquals(Phase.IDLE, r.phase());
        assertEquals(0, r.puckU());
        assertFalse(r.scoring());
    }

    @Test
    void offTheSideRailItComesBackLessALittle() {
        Rink r = both(0.3, 0, 0, 3);
        ticks(r, 30);
        assertTrue(r.puckSpeedV() < 0, "came back off the rail");
        assertTrue(Math.abs(r.puckSpeedV()) < 3 * WALL_BOUNCE && Math.abs(r.puckSpeedV()) > 2, "most of its speed");
        assertTrue(r.bangs() >= 1);
        assertTrue(Math.abs(r.puckV()) <= W - PUCK_R + 1e-6, "never into the rail");
    }

    @Test
    void offTheEndRailBesideTheGoalButIntoTheGoalInItsMouth() {
        Rink r = both(0.5, 0.35, 4, 0);
        ticks(r, 30);
        assertTrue(r.puckSpeedU() < 0, "off end 1's rail, beside the goal");
        assertEquals(0, r.goals());

        r = both(0.5, 0.02, 4, 0);
        aside(r, 1);
        ticks(r, 30);
        assertEquals(1, r.goals(), "straight into end 1's goal");
        assertEquals(0, r.lastGoal(), "end 0 scored");
        assertEquals(Phase.GOAL, r.phase());
        assertEquals(0, r.score(0), "not in a game: nothing counts");
        ticks(r, (int) (GOAL_PAUSE * 60) + 2);
        assertEquals(Phase.PLAY, r.phase());
        assertEquals(SERVE, r.puckU(), 1e-6, "back out on the side that let it in");
        assertEquals(0, r.puckSpeedU(), 1e-12);
    }

    @Test
    void aPuckOnThePostGoesWide() {
        // aimed at the edge of the mouth: the post turns it away, out of the goal
        Rink r = both(0.6, GOAL + PUCK_R * 0.4, 3, 0);
        aside(r, 1);
        ticks(r, 40);
        assertEquals(0, r.goals());
        assertTrue(r.bangs() >= 1);
    }

    @Test
    void aMalletHitsThePuckAsHardAsItMoves() {
        Rink r = both(-0.4, 0, 0, 0);
        r.mu[0] = -0.8;
        r.mv[0] = 0;
        r.aim(0, -0.1, 0);
        ticks(r, 12);
        assertTrue(r.puckSpeedU() > MALLET_MAX, "faster than the mallet: " + r.puckSpeedU());
        assertTrue(r.puckSpeedU() <= PUCK_MAX + 1e-6);
        assertEquals(1, r.hits());
        // a mallet standing still only stops it (most of it: the puck comes back off it)
        r = both(0.2, 0, -3, 0);
        r.mu[0] = -0.4;
        r.mv[0] = 0;
        r.aim(0, -0.4, 0);
        ticks(r, 20);
        assertTrue(r.puckSpeedU() > 0 && r.puckSpeedU() < 3, "back off it, slower: " + r.puckSpeedU());
    }

    @Test
    void eachMalletStaysInItsOwnHalf() {
        Rink r = both(0.5, 0.3, 0, 0);
        r.aim(0, 0.9, 0.9);
        r.aim(1, -0.9, -0.9);
        ticks(r, 60);
        assertEquals(-MALLET_R, r.malletU(0), 1e-6, "end 0's at the centre line, no further");
        assertEquals(W - MALLET_R, r.malletV(0), 1e-6);
        assertEquals(MALLET_R, r.malletU(1), 1e-6);
        assertEquals(-W + MALLET_R, r.malletV(1), 1e-6);
        // and no faster than its hand can push it
        r = both(0.5, 0.3, 0, 0);
        r.mu[0] = -0.9;
        r.aim(0, -0.1, 0);
        ticks(r, 1);
        assertEquals(-0.9 + MALLET_MAX / 60, r.malletU(0), 1e-6);
    }

    @Test
    void aPuckPinnedOnTheRailHoldsTheMalletOff() {
        Rink r = both(-0.5, -W + PUCK_R, 0, 0);
        r.mu[0] = -0.5;
        r.mv[0] = -0.2;
        r.aim(0, -0.5, -0.6);
        ticks(r, 30);
        double du = r.puckU() - r.malletU(0), dv = r.puckV() - r.malletV(0);
        assertTrue(Math.hypot(du, dv) >= PUCK_R + MALLET_R - 1e-3, "never through each other");
        assertTrue(Math.abs(r.puckV()) <= W - PUCK_R + 1e-6);
    }

    @Test
    void aGameToSeven() {
        Rink r = both(0, 0, 0, 0);
        r.newGame(1);
        assertTrue(r.scoring());
        assertEquals(SERVE, r.puckU(), 1e-6);
        for (int g = 1; g <= TO_WIN; g++) {
            put(r, 0.6, 0, 5, 0);
            aside(r, 1);
            ticks(r, 20);
            assertEquals(g, r.score(0));
            if (g < TO_WIN) {
                assertEquals(Phase.GOAL, r.phase());
                ticks(r, (int) (GOAL_PAUSE * 60) + 2);
            }
        }
        assertEquals(Phase.OVER, r.phase());
        assertEquals(0, r.winner());
        double was = r.overFor();
        ticks(r, 30);
        assertEquals(was + 0.5, r.overFor(), 0.001, "how long since it was won");
        r.endGame();
        assertFalse(r.scoring());
        assertEquals(Phase.PLAY, r.phase());
        assertEquals(SERVE, r.puckU(), 1e-6, "to the end that lost");
        assertEquals(TO_WIN, r.score(0), "the last game's score is still up");
    }

    @Test
    void aForfeitWinsTheGameForTheOtherEnd() {
        Rink r = both(0, 0, 0, 0);
        r.newGame(0);
        put(r, -0.6, 0, -5, 0);
        aside(r, 0);
        ticks(r, 20);
        assertEquals(1, r.score(1));
        r.forfeit(1);
        assertEquals(Phase.OVER, r.phase());
        assertEquals(0, r.winner(), "end 1 left: end 0 wins, though behind");
    }

    @Test
    void tooLongInOneHalfAndItGoesOver() {
        Rink r = both(-0.5, 0.2, 0, 0);
        ticks(r, (int) (STALL * 60) + 3);
        assertEquals(1, r.stalls());
        assertEquals(SERVE, r.puckU(), 1e-6, "over to end 1");
        // with nobody at the far end to send it back, sooner
        r = new Rink();
        r.here(0, true);
        put(r, 0.5, 0.2, 0, 0);
        ticks(r, (int) (STALL_EMPTY * 60) + 3);
        assertEquals(1, r.stalls());
        assertEquals(-SERVE, r.puckU(), 1e-6, "back to end 0");
    }

    @Test
    void neverOffTheTable() {
        // a long rally of hard hits from random places: the puck always on the table (or in a goal)
        java.util.SplittableRandom rnd = new java.util.SplittableRandom(5);
        Rink r = both(0, 0, 0, 0);
        for (int i = 0; i < 6000; i++) {
            if (i % 20 == 0) {
                r.aim(0, -rnd.nextDouble() * L, (rnd.nextDouble() * 2 - 1) * W);
                r.aim(1, rnd.nextDouble() * L, (rnd.nextDouble() * 2 - 1) * W);
            }
            ticks(r, 1);
            if (r.phase() == Phase.PLAY) {
                assertTrue(Math.abs(r.puckV()) <= W - PUCK_R + 1e-6, "across: " + r);
                assertTrue(Math.abs(r.puckU()) <= L + IN + 0.03, "along: " + r);
            }
            assertTrue(Math.hypot(r.puckSpeedU(), r.puckSpeedV()) <= PUCK_MAX + 1e-3);
            for (int e = 0; e < 2; e++) {
                assertTrue(side(e) * r.malletU(e) >= MALLET_R - 1e-6, "mallet " + e + " in its half: " + r);
            }
        }
        assertTrue(r.hits() > 20 && r.goals() > 0, r.hits() + " hits, " + r.goals() + " goals");
    }

    @Test
    void fromASnapshotOnTheSameNumbers() {
        Rink host = both(-0.3, 0.1, 2.2, -1.4);
        host.quantize();
        Wire.Writer w = new Wire.Writer();
        host.write(w);
        assertEquals(BYTES, w.length());
        Rink copy = Rink.read(new Wire.Reader(w.toBytes()));
        // the host and the copy play the same aims: the same numbers, bit for bit
        for (int i = 0; i < 300; i++) {
            double u = -0.9 + 0.6 * Math.sin(i * 0.05), v = 0.4 * Math.cos(i * 0.09);
            host.aim(0, mm(u), mm(v));
            copy.aim(0, mm(u), mm(v));
            host.step();
            host.quantize();
            copy.step();
            copy.quantize();
        }
        assertEquals(host.toString(), copy.toString());
        assertEquals(host.puckU(), copy.puckU(), 0);
        assertEquals(host.puckSpeedV(), copy.puckSpeedV(), 0);
        assertEquals(host.malletV(0), copy.malletV(0), 0);
        assertEquals(host.hits(), copy.hits());
    }
}
