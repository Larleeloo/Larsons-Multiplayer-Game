package com.larsons.game.pinball;

import com.larsons.game.lobby.Move;
import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.larsons.game.pinball.Playfield.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A pinball table: a game served onto the plunger for whoever is at the table, the plunger and the flippers, a
 * ball saved or lost, the bonus counted, three balls and the game over; the lanes and the multiplier, the drop
 * targets, the lock, multiball and its jackpot, the extra ball, the tilt; the same table in a player's own game
 * from a snapshot on; and a ball that never gets through a wall, over many games.
 */
class PinballTest {

    static final int ME = 3;

    /** A table with {@code ME} at it, a game started: ball 1 on the plunger. */
    static Pinball game() {
        Pinball p = new Pinball();
        assertTrue(p.stand(ME));
        assertTrue(p.play(ME));
        return p;
    }

    /** A tick of {@code ME}'s: their buttons and stick. */
    static void tick(Pinball p, int buttons) {
        p.operate(ME, buttons, 0, 0);
    }

    /** Ticks of {@code ME}'s, nothing pressed. */
    static void wait(Pinball p, int ticks) {
        for (int i = 0; i < ticks; i++) tick(p, 0);
    }

    /** The table as a snapshot carries it. */
    static byte[] bytes(Pinball p) {
        Wire.Writer w = new Wire.Writer(Pinball.MOST_BYTES);
        p.write(w);
        return w.toBytes();
    }

    static Pinball read(byte[] b) {
        return Pinball.read(new Wire.Reader(b, 0, b.length));
    }

    /** Ball {@code i} put at (u, w), going (vu, vw). */
    static void put(Pinball p, int i, double u, double w, double vu, double vw) {
        Pinball.Ball b = p.balls[i];
        b.state = Pinball.FIELD;
        b.u = u;
        b.w = w;
        b.vu = vu;
        b.vw = vw;
    }

    /** The ball pulled back and let go, ticked till it is out of the shooter lane, round the arch. */
    static void launch(Pinball p) {
        for (int i = 0; i < Pinball.PULL_MOST; i++) tick(p, Pinball.PULL);
        for (int i = 0; i < 120; i++) {
            tick(p, 0);
            for (int b = 0; b < Pinball.MOST_BALLS; b++) if (p.ballOn(b) && !p.ballHeld(b) && p.ballU(b) < RIGHT) return;
        }
        fail("never round the arch: " + p);
    }

    /** Whether event {@code ev} is among the last four. */
    static boolean happened(Pinball p, int ev) {
        for (int k = 0; k < 4; k++) if (p.lastEvent(k) == ev) return true;
        return false;
    }

    // ------------------------------------------------------------------ a game

    @Test
    void aGameIsServedOntoThePlungerForWhoeverIsAtTheTable() {
        Pinball p = new Pinball();
        assertFalse(p.play(ME), "nobody at the table");
        assertTrue(p.stand(ME));
        assertFalse(p.stand(ME + 1), "one player at a time");
        assertEquals(ME, p.player());
        assertTrue(p.play(ME));
        assertFalse(p.play(ME), "one game at a time");
        assertEquals(Pinball.Phase.PLAY, p.phase());
        assertEquals(1, p.ball());
        assertEquals(0, p.score());
        assertTrue(p.waiting(), "ball 1 on the plunger");
        assertEquals(SHOOTER_U, p.ballU(0), 1e-3);
        assertFalse(p.ballOn(1));
        // nobody else works it
        p.operate(ME + 1, Pinball.PULL, 0, 0);
        assertEquals(0, p.pulled());
    }

    @Test
    void thePlungerLaunchesTheBallRoundTheArch() {
        Pinball p = game();
        for (int i = 0; i < Pinball.PULL_MOST; i++) tick(p, Pinball.PULL);
        assertEquals(1.0, p.pulled(), 1e-9, "pulled all the way back");
        assertEquals(Pinball.tipW(Pinball.PULL_MOST) + BALL, p.ballW(0), 0.006, "the ball drawn back with it");
        assertTrue(p.waiting());
        launch(p);
        assertFalse(p.waiting(), "on its way");
        assertTrue(p.saveLeft() > 0, "the ball save on");
        assertEquals(0, p.pulled());
    }

    @Test
    void theFlippersSwingUpAndFallBack() {
        Pinball p = game();
        for (int i = 0; i < 3; i++) tick(p, Pinball.LEFT);
        assertEquals(FLIPPER_UP, p.flipperAngle(0), 1e-3, "up in a few ticks");
        assertTrue(p.flipperHeld(0));
        assertEquals(FLIPPER_REST, p.flipperAngle(1), 1e-3, "the other one stays down");
        wait(p, 4);
        assertEquals(FLIPPER_REST, p.flipperAngle(0), 1e-3, "back down on its spring");
        for (int i = 0; i < 3; i++) tick(p, Pinball.RIGHT);
        assertEquals(FLIPPER_UP, p.flipperAngle(1), 1e-3);
    }

    @Test
    void aBallOnAFlipperIsShotUpTheTable() {
        Pinball p = game();
        // the ball just over the left flipper, two thirds of the way to its tip
        double s = FLIPPER_L * 0.6, a = FLIPPER_REST;
        double cu = FLIPPER_U + s * Math.cos(a), cw = FLIPPER_W + s * Math.sin(a);
        double r = FLIPPER_R0 - (FLIPPER_R0 - FLIPPER_R1) * s / FLIPPER_L + BALL + 0.001;
        put(p, 0, cu - Math.sin(a) * r, cw + Math.cos(a) * r, 0, 0);
        for (int i = 0; i < 3; i++) tick(p, Pinball.LEFT);
        assertTrue(p.ballSpeedW(0) > 1.5, "flipped up the table: " + p);
        double w = p.ballW(0);
        wait(p, 10);
        assertTrue(p.ballW(0) > w + 0.1, "and away up it: " + p);
    }

    @Test
    void aBallLostEarlyIsGivenBackThenTheBonusAndTheNextBall() {
        Pinball p = game();
        launch(p);
        assertTrue(p.saveLeft() > 0);
        // straight down the middle in the ball save: given back
        put(p, 0, 0, DRAIN + 0.002, 0, -1);
        tick(p, 0);
        assertTrue(happened(p, Pinball.EV_SAVED), "saved");
        assertEquals(1, p.ball(), "still ball 1");
        assertTrue(p.waiting(), "a new one on the plunger");
        // launched again, and lost after the save: the bonus counted, times the multiplier, then ball 2
        launch(p);
        p.save = 0;
        p.bonus = 12_000;
        p.mult = 3;
        int score = p.score();
        put(p, 0, 0, DRAIN + 0.002, 0, -1);
        tick(p, 0);
        assertEquals(Pinball.Phase.BONUS, p.phase());
        assertEquals(36_000, p.counting() + p.score() - score, "12,000 at 3x, counting onto the score");
        assertFalse(p.ballOn(0));
        for (int i = 0; i < 400 && p.phase() == Pinball.Phase.BONUS; i++) tick(p, 0);
        assertEquals(Pinball.Phase.PLAY, p.phase());
        assertEquals(score + 36_000, p.score(), "the bonus onto the score");
        assertEquals(2, p.ball());
        assertEquals(1, p.multiplier(), "a new ball starts at 1x");
        assertEquals(0, p.bonus());
        assertTrue(p.waiting());
    }

    @Test
    void afterTheThirdBallTheGameIsOver() {
        Pinball p = game();
        p.score = 41_000;
        for (int ball = 1; ball <= Pinball.BALLS; ball++) {
            assertEquals(ball, p.ball());
            // (never launched: no ball save)
            put(p, 0, 0, DRAIN + 0.002, 0, -1);
            for (int i = 0; i < 400 && p.phase() != Pinball.Phase.PLAY && p.phase() != Pinball.Phase.OVER
                    || i == 0; i++) {
                tick(p, 0);
            }
        }
        assertEquals(Pinball.Phase.OVER, p.phase());
        assertEquals(List.of(new Pinball.Over(ME, 41_000)), p.takeOvers(), "its score to be paid, once");
        assertEquals(List.of(), p.takeOvers());
        assertEquals(41_000, p.lastScore());
        assertEquals(ME, p.lastPlayer());
        assertFalse(p.busy());
        wait(p, Pinball.OVER_TICKS + 2);
        assertEquals(Pinball.Phase.IDLE, p.phase());
        assertEquals(ME, p.player(), "still at the table, for another");
        assertTrue(p.play(ME));
        assertEquals(0, p.score());
        assertEquals(1, p.ball());
    }

    @Test
    void steppingBackEndsTheGameAndANewOneStartsFresh() {
        Pinball p = game();
        launch(p);
        p.score = 7_000;
        p.bonus = 4_000;
        p.mult = 4;
        p.lanes = 5;
        p.warnings = 2;
        assertTrue(p.stand(0));
        assertEquals(Pinball.Phase.OVER, p.phase());
        assertEquals(List.of(new Pinball.Over(ME, 7_000)), p.takeOvers(), "paid as it stood");
        assertEquals(0, p.player(), "free");
        assertFalse(p.ballOn(0));
        // someone else's game: nothing left over from the last
        assertTrue(p.stand(ME + 1));
        assertTrue(p.play(ME + 1));
        assertEquals(0, p.score());
        assertEquals(0, p.bonus());
        assertEquals(1, p.multiplier());
        assertEquals(0, p.lanes());
        assertEquals(0, p.warnings());
    }

    @Test
    void aTableItsPlayerHasLeftAloneMovesOnByItself() {
        Pinball p = game();
        int ticks = p.ticks();
        for (int i = 0; i < 12; i++) p.tick();
        assertEquals(ticks, p.ticks(), "its player's inputs may be on their way");
        for (int i = 0; i < 5; i++) p.tick();
        assertEquals(ticks + 5, p.ticks(), "they stopped: it goes on");
        // the served ball is launched by itself in the end, its player idle
        for (int i = 0; i < Pinball.AUTO_IDLE + 60 && p.waiting(); i++) p.tick();
        assertFalse(p.waiting(), "launched for them");
    }

    // ------------------------------------------------------------------ the rules

    @Test
    void theTopLanesPutTheMultiplierUpAndTheFlippersMoveThem() {
        Pinball p = game();
        for (int i = 0; i < 3; i++) {
            double u = (LANE_GUIDES[i] + LANE_GUIDES[i + 1]) / 2;
            put(p, 0, u, LANE_SWITCH_W - 0.01, 0, 0.9);
            tick(p, 0);
            if (i < 2) assertEquals((1 << (i + 1)) - 1, p.lanes(), "lane " + i + " lit");
        }
        assertEquals(2, p.multiplier(), "all three: 2x");
        assertEquals(0, p.lanes(), "and out again");
        assertTrue(p.score() >= 3 * Pinball.LANE + Pinball.LANES_DONE);
        // the lit lanes moved round by the flippers (the ball back on the plunger meanwhile)
        put(p, 0, SHOOTER_U, Pinball.tipW(0) + BALL, 0, 0);
        p.lanes = 1;
        tick(p, Pinball.RIGHT);
        assertEquals(2, p.lanes(), "one to the right");
        tick(p, 0);
        tick(p, Pinball.LEFT);
        assertEquals(1, p.lanes(), "and back");
        tick(p, 0);
        tick(p, Pinball.LEFT);
        assertEquals(4, p.lanes(), "round to the far side");
    }

    /** Ball {@code i} sent hard at drop target {@code k}: down it goes. */
    static void knock(Pinball p, int i, int k) {
        double w = (TARGETS[k][0] + TARGETS[k][1]) / 2;
        put(p, i, TARGET_U + BALL + 0.02, w, -1.6, 0);
        for (int t = 0; t < 6 && (p.targets() & (1 << k)) == 0; t++) tick(p, 0);
        assertNotEquals(0, p.targets() & (1 << k), "target " + k + " down: " + p);
    }

    /** Ball {@code i} rolled gently into the saucer. */
    static void intoTheSaucer(Pinball p, int i) {
        put(p, i, SAUCER_U, SAUCER_W + 0.004, 0, -0.1);
        tick(p, 0);
        assertTrue(p.ballHeld(i), "in the saucer: " + p);
    }

    @Test
    void theDropTargetsLightTheLockThenMultiballAndItsJackpot() {
        Pinball p = game();
        launch(p);
        for (int k = 0; k < 3; k++) knock(p, 0, k);
        assertTrue(p.lockLit(), "the bank down: the lock lit");
        assertTrue(p.score() >= 3 * Pinball.TARGET + Pinball.BANK);
        // a ball into the saucer: locked there, and another served
        intoTheSaucer(p, 0);
        assertTrue(p.locked());
        assertFalse(p.lockLit());
        assertTrue(p.ballOn(1), "a new ball");
        assertTrue(p.waiting());
        // the targets back up, and down again: the locked ball kicked out, two balls in play
        wait(p, Pinball.BANK_RESET + 2);
        assertEquals(0, p.targets(), "the bank back up");
        launch(p);
        for (int k = 0; k < 3; k++) knock(p, 1, k);
        assertTrue(p.multiball(), "multiball");
        assertFalse(p.locked());
        wait(p, 25);
        assertTrue(p.ballOn(0) && !p.ballHeld(0), "kicked out of the saucer");
        assertTrue(p.ballOn(1));
        // a ball in the saucer now: the jackpot, and it goes up
        int score = p.score(), jackpot = p.jackpot();
        intoTheSaucer(p, 1);
        assertTrue(happened(p, Pinball.EV_JACKPOT), "the jackpot");
        assertTrue(p.score() >= score + Pinball.SAUCER + jackpot, p.score() + " after " + score);
        assertEquals(jackpot + Pinball.JACKPOT_UP, p.jackpot());
    }

    @Test
    void theExtraBallIsCollectedAtTheSaucerAndPlayedAgain() {
        Pinball p = game();
        launch(p);
        p.extraLit = true;
        intoTheSaucer(p, 0);
        assertEquals(1, p.extraBalls());
        assertFalse(p.extraLit());
        // kicked back out, then lost: the same ball again
        wait(p, Pinball.SAUCER_HOLD + 2);
        assertFalse(p.ballHeld(0));
        p.save = 0;
        put(p, 0, 0, DRAIN + 0.002, 0, -1);
        tick(p, 0);
        assertFalse(p.ballOn(1));
        for (int i = 0; i < 400 && p.phase() != Pinball.Phase.PLAY; i++) tick(p, 0);
        assertEquals(1, p.ball(), "shoot again");
        assertEquals(0, p.extraBalls());
        assertTrue(p.waiting());
    }

    @Test
    void shakingItTooOftenTiltsItTheFlippersDeadAndNoBonus() {
        Pinball p = game();
        launch(p);
        p.bonus = 8_000;
        // fresh pushes of the stick, each within a second of the last: a nudge, two warnings, the tilt
        for (int n = 0; n < 4; n++) {
            p.operate(ME, 0, 1, 0);
            wait(p, 5);
        }
        assertTrue(p.tilted());
        assertEquals(3, p.warnings());
        for (int i = 0; i < 3; i++) tick(p, Pinball.LEFT);
        assertEquals(FLIPPER_REST, p.flipperAngle(0), 1e-3, "the flippers dead");
        put(p, 0, 0, DRAIN + 0.002, 0, -1);
        tick(p, 0);
        assertEquals(Pinball.Phase.BONUS, p.phase());
        assertEquals(0, p.counting(), "no bonus");
        for (int i = 0; i < 400 && p.phase() == Pinball.Phase.BONUS; i++) tick(p, 0);
        assertEquals(2, p.ball());
        assertFalse(p.tilted(), "the next ball plays");
    }

    @Test
    void aGameIsWorthATicketForEveryThreeThousandPoints() {
        assertEquals(0, Pinball.tickets(0));
        assertEquals(0, Pinball.tickets(2_999));
        assertEquals(1, Pinball.tickets(3_000));
        assertEquals(53, Pinball.tickets(160_100));
        assertEquals(0, Pinball.tickets(-5));
    }

    // ------------------------------------------------------------------ the same table everywhere

    @Test
    void aPlayersOwnGameFromASnapshotOnIsTheHosts() {
        Pinball host = game();
        Autoplay hands = new Autoplay(5, 0.2, 0.1);
        List<int[]> inputs = new ArrayList<>();
        List<byte[]> seen = new ArrayList<>();
        for (int t = 0; t < 90 * Move.TICK_RATE && host.phase() != Pinball.Phase.OVER; t++) {
            int buttons = hands.buttons(host);
            // (a nudge now and then, not so often it tilts)
            int stick = t % 300 == 150 ? 1 : 0;
            host.operate(ME, buttons, stick, 0);
            inputs.add(new int[]{buttons, stick});
            seen.add(bytes(host));
        }
        assertTrue(inputs.size() > 30 * Move.TICK_RATE, "a game long enough to tell");
        // from every 97th snapshot, the inputs played again: the very same table, tick for tick
        for (int from = 0; from + 1 < inputs.size(); from += 97) {
            Pinball mine = read(seen.get(from));
            for (int t = from + 1; t < Math.min(inputs.size(), from + 300); t++) {
                mine.replay(inputs.get(t)[0], inputs.get(t)[1], 0);
                assertArrayEquals(seen.get(t), bytes(mine), "tick " + t + " played from " + from);
            }
        }
    }

    @Test
    void aSnapshotCarriesItAllInItsBytes() {
        Pinball p = game();
        Wire.Writer idle = new Wire.Writer();
        new Pinball().write(idle);
        assertTrue(idle.length() < 20, "a table nobody plays is a few bytes: " + idle.length());
        // the most: two balls on the table, everything lit
        launch(p);
        put(p, 1, 0.1, 0.6, -1.2, 2.3);
        p.multiball = true;
        p.lanes = 5;
        p.targets = 3;
        p.standups = 1;
        p.extra = 2;
        p.extraLit = true;
        p.mult = 4;
        p.bonus = 23_400;
        p.jackpot = 450_000;
        p.warnings = 1;
        p.quantize();
        byte[] b = bytes(p);
        assertEquals(Pinball.MOST_BYTES, b.length);
        Pinball back = read(b);
        assertArrayEquals(b, bytes(back), "read back as written");
        assertEquals(p.score(), back.score());
        assertEquals(p.multiplier(), back.multiplier());
        assertEquals(p.extraBalls(), back.extraBalls());
        assertEquals(p.jackpot(), back.jackpot());
        assertEquals(p.ballW(1), back.ballW(1), 1e-9);
        assertEquals(p.ballSpeedU(1), back.ballSpeedU(1), 1e-9);
        assertTrue(back.multiball() && back.extraLit());
        // what no host sends
        byte[] bad = b.clone();
        bad[b.length - 19] = 3;                             // (three balls)
        assertThrows(Wire.Malformed.class, () -> read(bad));
    }

    // ------------------------------------------------------------------ many games

    @Test
    void overManyGamesTheBallNeverGetsThroughAWall() {
        double tol = 0.004;
        int over = 0;
        long points = 0;
        for (int g = 0; g < 6; g++) {
            Pinball p = game();
            Autoplay hands = new Autoplay(100 + g, 0.15, 0.1);
            for (int t = 0; t < 30 * 60 * Move.TICK_RATE && p.phase() != Pinball.Phase.OVER; t++) {
                p.operate(ME, hands.buttons(p), t % 700 == 350 ? -1 : 0, 0);
                for (int i = 0; i < Pinball.MOST_BALLS; i++) {
                    if (!p.ballOn(i) || p.ballHeld(i)) continue;
                    double u = p.ballU(i), w = p.ballW(i);
                    String at = "game " + g + " tick " + t + ": " + p;
                    assertTrue(u > LEFT + BALL - tol && u < OUTER - BALL + tol, "across the playfield, " + at);
                    assertTrue(w < LENGTH - BALL + tol, "under the top, " + at);
                    if (w > ARCH_W) {
                        assertTrue(Math.hypot(u - ARCH_U, w - ARCH_W) < ARCH_R - BALL + tol, "under the arch, " + at);
                    }
                    if (w < LANE_TOP - BALL) {
                        // (either side of the shooter lane's wall, never through it)
                        double off = Math.abs(u - LANE_WALL_U);
                        assertTrue(off > LANE_WALL_R + BALL - tol, "clear of the lane's wall, " + at);
                    }
                    for (double[] b : BUMPERS) {
                        assertTrue(Math.hypot(u - b[0], w - b[1]) > BUMPER_R + BALL - tol, "outside a bumper, " + at);
                    }
                    if (w > TARGETS[0][0] && w < TARGETS[2][1]) {
                        assertTrue(u > BANK_U + BALL - tol, "never behind the drop targets, " + at);
                    }
                    if (w > STANDUPS[0][0] && w < STANDUPS[1][1]) {
                        assertTrue(u < STANDUP_U - BALL + tol || u > LANE_WALL_U, "never behind the standups, " + at);
                    }
                }
            }
            assertEquals(Pinball.Phase.OVER, p.phase(), "game " + g + " over: " + p);
            over++;
            points += p.lastScore();
        }
        assertEquals(6, over);
        assertTrue(points > 6 * 20_000, "points scored: " + points);
    }
}
