package com.larsons.game.crane;

import com.larsons.game.lobby.Move;
import com.larsons.game.net.Wire;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.larsons.game.crane.Crane.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The claw machine: a pile that settles where it can be reached, the claw steered within the glass and dropped
 * (by the button or the clock), down onto what is under it and home over the chute; what falls down the chute
 * won by whoever played, and the machine stocked again after; one player at a time; the same claw in a player's
 * own game from a snapshot on; the pit still again after every play; and what a play brings on the whole, to a
 * careful player and to a careless one.
 */
class CraneTest {

    static final int ME = 7, YOU = 9;

    /** A settled machine with {@code ME} at the controls. */
    static Crane machine(long seed) {
        Crane c = Crane.stocked(new Random(seed));
        assertTrue(c.stand(ME));
        return c;
    }

    /** A tick of {@code ME}'s at the controls, as the host plays it. */
    static void tick(Crane c, double su, double sw, boolean drop, Random random) {
        c.operate(ME, su, sw, drop, random);
        c.tick(random);
    }

    /** Ticks with the stick let go until the claw is home and still again. */
    static List<Won> finish(Crane c, Random random) {
        List<Won> won = new ArrayList<>();
        for (int t = 0; t < 60 * Move.TICK_RATE && c.busy(); t++) {
            tick(c, 0, 0, false, random);
            won.addAll(c.takeWon());
        }
        assertFalse(c.busy(), "the play is over");
        // (what still rolls)
        for (int t = 0; t < 3 * Move.TICK_RATE; t++) {
            tick(c, 0, 0, false, random);
            won.addAll(c.takeWon());
        }
        return won;
    }

    @Test
    void aStockedPileHasSettledInsideTheGlassClearOfTheChute() {
        for (long seed = 1; seed <= 12; seed++) {
            Crane c = Crane.stocked(new Random(seed));
            int golden = 0;
            for (int i = 0; i < SLOTS; i++) {
                Plush p = c.plush(i);
                if (p == null) continue;
                double r = p.radius();
                assertEquals(Plush.State.REST, p.state(), "settled: " + p);
                assertTrue(Math.abs(p.u()) <= PIT_U - r + 0.005 && Math.abs(p.w()) <= PIT_W - r + 0.005, "inside the glass: " + p);
                assertTrue(p.y() >= r - 0.005 && p.y() < 0.5, "on the floor or the pile: " + p);
                assertFalse(p.u() < CHUTE_U && p.w() < CHUTE_W, "not over the chute: " + p);
                if (p.kind() == Plush.Kind.GOLDEN) golden++;
                for (int j = i + 1; j < SLOTS; j++) {
                    Plush q = c.plush(j);
                    if (q == null) continue;
                    double d = Math.sqrt(Math.pow(p.u() - q.u(), 2) + Math.pow(p.w() - q.w(), 2) + Math.pow(p.y() - q.y(), 2));
                    assertTrue(d > 0.8 * (r + q.radius()), "not inside each other: " + p + " " + q);
                }
            }
            assertEquals(STOCK, c.inPit());
            assertEquals(1, golden, "one golden bear");
            assertEquals(Phase.IDLE, c.phase());
            assertEquals(HOME_U, c.clawU(), 1e-6);
            assertEquals(HOME_W, c.clawW(), 1e-6);
        }
    }

    @Test
    void theStickSteersTheClawUpToItsTopSpeedAndNoFurtherThanTheGlass() {
        Random random = new Random(3);
        Crane c = machine(3);
        assertTrue(c.play(ME));
        assertEquals(Phase.AIM, c.phase());
        assertEquals(AIM_SECONDS, c.secondsLeft(), 1e-9);
        double fastest = 0;
        for (int t = 0; t < 5 * Move.TICK_RATE; t++) {
            tick(c, 1, 1, false, random);
            fastest = Math.max(fastest, Math.hypot(c.clawSpeedU(), c.clawSpeedW()));
        }
        assertEquals(REACH_U, c.clawU(), 1e-6, "as far right as it goes");
        assertEquals(REACH_W, c.clawW(), 1e-6, "as far back as it goes");
        assertTrue(fastest <= MOVE * Math.sqrt(2) + 1e-6, "no faster than the stick's fastest: " + fastest);
        assertEquals(TOP, c.clawY(), 1e-6, "still at the top");
        for (int t = 0; t < 5 * Move.TICK_RATE; t++) tick(c, -1, -1, false, random);
        assertEquals(-REACH_U, c.clawU(), 1e-6);
        assertEquals(-REACH_W, c.clawW(), 1e-6);
        assertEquals(AIM_SECONDS - 10, c.secondsLeft(), 0.05, "the time goes down as it is steered");
    }

    @Test
    void theButtonThatPaidIsNoDropButLaterItDropsAndTheClockDropsItToo() {
        Random random = new Random(4);
        Crane c = machine(4);
        assertTrue(c.play(ME));
        for (int t = 0; t < DROP_AFTER; t++) tick(c, 0, 0, true, random);
        assertEquals(Phase.AIM, c.phase(), "the press that paid for the play is not a drop");
        tick(c, 0, 0, true, random);
        assertEquals(Phase.OPEN, c.phase(), "dropped");
        finish(c, random);

        assertTrue(c.play(ME));
        for (int t = 0; t < AIM_TICKS - 1; t++) tick(c, 0.3, 0, false, random);
        assertEquals(Phase.AIM, c.phase());
        tick(c, 0.3, 0, false, random);
        assertEquals(Phase.OPEN, c.phase(), "the time is up: it drops by itself");
        assertEquals(0, c.secondsLeft());
    }

    @Test
    void aDropGoesDownOntoThePileClosesComesHomeAndOpensOverTheChute() {
        Random random = new Random(5);
        Crane c = machine(5);
        assertTrue(c.play(ME));
        for (int t = 0; t < 40; t++) tick(c, 1, 0.6, false, random);
        double u = c.clawU(), w = c.clawW(), foot = c.footHere();
        assertTrue(foot < TOP - 0.2 && foot > 0.05, "it would come down onto the pile: " + foot);
        tick(c, 0, 0, true, random);
        assertEquals(u, c.clawU(), 0, "the drop stops it where it is");
        List<Phase> seen = new ArrayList<>();
        double lowest = TOP;
        for (int t = 0; t < 30 * Move.TICK_RATE && c.busy(); t++) {
            if (seen.isEmpty() || seen.getLast() != c.phase()) seen.add(c.phase());
            lowest = Math.min(lowest, c.clawY());
            if (c.phase() == Phase.DROP || c.phase() == Phase.GRAB) {
                assertEquals(u, c.clawU(), 1e-6, "straight down");
                assertEquals(w, c.clawW(), 1e-6);
            }
            tick(c, 0, 0, false, random);
        }
        assertEquals(List.of(Phase.OPEN, Phase.DROP, Phase.GRAB, Phase.LIFT, Phase.CARRY, Phase.RELEASE, Phase.CLOSE), seen);
        assertEquals(foot, lowest, 1e-6, "down to where it met the pile");
        assertEquals(Phase.IDLE, c.phase());
        assertEquals(HOME_U, c.clawU(), 1e-6, "home over the chute");
        assertEquals(HOME_W, c.clawW(), 1e-6);
        assertEquals(TOP, c.clawY(), 1e-6);
        assertEquals(0, c.open(), 1e-6, "closed again");
        assertEquals(1, c.plays());
    }

    @Test
    void theFingersCloseRoundThePlushTheClawCameDownOn() {
        Crane c = new Crane();
        Plush p = new Plush(Plush.Kind.TEDDY);
        p.u = 0.1;
        p.w = 0.05;
        p.y = p.kind.radius;
        c.slots[0] = p;
        c.cu = 0.1;
        c.cw = 0.05;
        c.cy = c.footAt(c.cu, c.cw);
        assertEquals(p.y + p.kind.radius - SOFT / 3 - SINK, c.cy, 1e-9, "its hub on the plush's top, pressed in");
        assertEquals(0, c.under(c.cu, c.cw));
        assertTrue(c.liftChance(p) > 0.95, "right over it: it comes up");
        assertEquals(2 * p.kind.radius, c.surfaceAt(0.1, 0.05), 1e-9, "its shadow on the plush's top");
        assertEquals(0, c.surfaceAt(0.4, 0.3), 1e-9, "on the floor");
        c.cu = 0.1 + tipOut(1) * 0.95;
        c.cy = c.footAt(c.cu, c.cw);
        assertEquals(-1, c.under(c.cu, c.cw), "at the fingers' reach, they close beside it");
        c.cu = 0.1 + 0.05;
        c.cy = c.footAt(c.cu, c.cw);
        assertEquals(0, c.under(c.cu, c.cw));
        assertTrue(c.liftChance(p) < 0.75, "off its middle: likelier to slip: " + c.liftChance(p));
        // another lying on it holds it down
        Plush q = new Plush(Plush.Kind.PUPPY);
        q.u = 0.1 + 0.08;
        q.w = 0.05;
        q.y = p.y + 0.1;
        q.state = Plush.State.REST;
        c.slots[1] = q;
        assertTrue(c.buried(p));
        assertFalse(c.buried(q));
    }

    @Test
    void aPlushDownTheChuteIsTheirsAndComesOutOfThePrizeDoorAndAnotherTakesItsPlace() {
        Random random = new Random(6);
        Crane c = machine(6);
        assertTrue(c.play(ME));
        // one of the pile let go of over the chute, as if it had come all the way
        int i = 3;
        Plush p = c.plush(i);
        p.state = Plush.State.FALL;
        p.u = HOME_U;
        p.w = HOME_W;
        p.y = 0.5;
        List<Won> won = new ArrayList<>();
        for (int t = 0; t < Move.TICK_RATE && won.isEmpty(); t++) {
            tick(c, 0, 0, false, random);
            won.addAll(c.takeWon());
        }
        assertEquals(List.of(new Won(ME, p.kind())), won, "won by the player whose play is on");
        assertEquals(Plush.State.CHUTE, p.state());
        assertEquals(p.kind(), c.lastWon());
        assertEquals(ME, c.lastWinner());
        assertEquals(1, c.wins());
        for (int t = 0; t < Move.TICK_RATE && p.state() == Plush.State.CHUTE; t++) tick(c, 0, 0, false, random);
        assertEquals(Plush.State.DOOR, p.state(), "out in the prize door");
        assertEquals(STOCK - 1, c.inPit());
        tick(c, 0, 0, true, random);
        tick(c, 0, 0, true, random);
        finish(c, random);
        assertEquals(STOCK, c.inPit(), "stocked again after the play");
        for (int t = 0; t < DOOR_SECONDS * Move.TICK_RATE; t++) tick(c, 0, 0, false, random);
        assertEquals(Plush.State.GONE, p.state(), "taken from the door");
        assertTrue(c.takeWon().isEmpty(), "each won once");
    }

    @Test
    void theGoldenBearWonIsTheFirstStockedAgain() {
        Random random = new Random(7);
        Crane c = machine(7);
        int g = -1;
        for (int i = 0; i < SLOTS; i++) if (c.plush(i) != null && c.plush(i).kind() == Plush.Kind.GOLDEN) g = i;
        assertTrue(g >= 0);
        assertTrue(c.play(ME));
        Plush bear = c.plush(g);
        bear.state = Plush.State.FALL;
        bear.u = HOME_U;
        bear.w = HOME_W;
        bear.y = 0.5;
        List<Won> won = new ArrayList<>();
        for (int t = 0; t < DROP_AFTER + 1; t++) {
            tick(c, 0, 0, true, random);
            won.addAll(c.takeWon());
        }
        won.addAll(finish(c, random));
        assertTrue(won.contains(new Won(ME, Plush.Kind.GOLDEN)), "won: " + won);
        int golden = 0;
        for (int i = 0; i < SLOTS; i++) {
            Plush p = c.plush(i);
            if (p != null && p.inPit() && p.kind() == Plush.Kind.GOLDEN) golden++;
        }
        assertEquals(1, golden, "another golden bear in the machine");
    }

    @Test
    void oneAtATimeAndAPlayLeftGoesOnByItself() {
        Random random = new Random(8);
        Crane c = machine(8);
        assertFalse(c.stand(YOU), "someone is at the controls");
        assertFalse(c.play(YOU));
        assertTrue(c.play(ME));
        assertFalse(c.play(ME), "a play is on");
        tick(c, 1, 0, false, random);
        assertTrue(c.stand(0), "they step back mid-play");
        assertFalse(c.stand(YOU), "nobody else till it is over");
        for (int t = 0; t < 30; t++) c.tick(random);
        assertNotEquals(Phase.AIM, c.phase(), "it dropped where it was");
        for (int t = 0; t < 30 * Move.TICK_RATE && c.busy(); t++) c.tick(random);
        assertFalse(c.busy());
        c.tick(random);
        assertEquals(0, c.player(), "free again");
        assertTrue(c.stand(YOU));
        assertTrue(c.play(YOU));
    }

    @Test
    void aSnapshotCarriesItAllAndAPlayersOwnGamePlaysTheSameClawFromIt() {
        Random random = new Random(9);
        Crane host = machine(9);
        assertTrue(host.play(ME));
        for (int t = 0; t < 20; t++) tick(host, 0.7, 0.4, false, random);

        Wire.Writer w = new Wire.Writer();
        host.write(w);
        int n = 0;
        for (int i = 0; i < SLOTS; i++) if (host.plush(i) != null && host.plush(i).state() != Plush.State.GONE) n++;
        assertEquals(bytes(n), w.length());
        Crane seen = Crane.read(new Wire.Reader(w.toBytes()));
        assertEquals(host.phase(), seen.phase());
        assertEquals(host.player(), seen.player());
        assertEquals(host.here(), seen.here());
        assertEquals(host.secondsLeft(), seen.secondsLeft());
        assertEquals(host.clawU(), seen.clawU());
        assertEquals(host.clawSpeedW(), seen.clawSpeedW());
        assertEquals(host.plays(), seen.plays());
        for (int i = 0; i < SLOTS; i++) {
            Plush a = host.plush(i), b = seen.plush(i);
            if (a == null) {
                assertNull(b);
                continue;
            }
            assertEquals(a.kind(), b.kind());
            assertEquals(a.state(), b.state());
            assertEquals(a.u(), b.u(), 1e-9, "the host's plush are where the snapshot says to the twentieth of a millimetre");
            assertEquals(a.y(), b.y(), 1e-9);
            assertEquals(Math.cos(a.pitch()), Math.cos(b.pitch()), 0.03);
        }

        // the player's game plays its own inputs on from there: the same claw, tick for tick, all the play
        Crane mine = new Crane().copyFrom(seen);
        Random inputs = new Random(10);
        for (int t = 0; t < 40 * Move.TICK_RATE && host.busy(); t++) {
            double su = t < 120 ? inputs.nextDouble() * 2 - 1 : 0, sw = t < 120 ? inputs.nextDouble() * 2 - 1 : 0;
            boolean drop = t == 125;
            host.operate(ME, su, sw, drop, random);
            host.tick(random);
            mine.replay(su, sw, drop);
            assertEquals(host.phase(), mine.phase(), "tick " + t);
            assertEquals(host.clawU(), mine.clawU(), 0, "tick " + t);
            assertEquals(host.clawW(), mine.clawW(), 0, "tick " + t);
            assertEquals(host.clawY(), mine.clawY(), 0, "tick " + t);
            assertEquals(host.open(), mine.open(), 0, "tick " + t);
            assertEquals(host.secondsLeft(), mine.secondsLeft(), 0, "tick " + t);
        }
        assertFalse(host.busy());
    }

    @Test
    void aSnapshotThatIsNotOneIsRefused() {
        Crane c = machine(11);
        Wire.Writer w = new Wire.Writer();
        c.write(w);
        byte[] b = w.toBytes();
        b[0] = 15;
        assertThrows(Wire.Malformed.class, () -> Crane.read(new Wire.Reader(b)));
        byte[] cut = java.util.Arrays.copyOf(w.toBytes(), 30);
        assertThrows(Wire.Malformed.class, () -> Crane.read(new Wire.Reader(cut)));
    }

    /** What plays bring, on the whole: {@code err} metres off, at plush that lie clear (or at any: {@code careless}). */
    static double[] plays(long seed, int plays, double err, boolean careless) {
        Random random = new Random(seed);
        Crane c = machine(seed);
        int won = 0;
        long tickets = 0, golden = 0;
        for (int n = 0; n < plays; n++) {
            assertTrue(c.play(ME));
            int target = target(c, careless, random);
            Plush t = c.plush(target);
            double au = t.u() + random.nextGaussian() * err, aw = t.w() + random.nextGaussian() * err;
            for (int k = 0; k < 40 * Move.TICK_RATE && c.busy(); k++) {
                double su = 0, sw = 0;
                boolean drop = false;
                if (c.phase() == Phase.AIM) {
                    double du = au - c.clawU(), dw = aw - c.clawW();
                    su = clamp(du / 0.06, -1, 1);
                    sw = clamp(dw / 0.06, -1, 1);
                    drop = Math.hypot(du, dw) < 0.004 && Math.hypot(c.clawSpeedU(), c.clawSpeedW()) < 0.03;
                }
                tick(c, su, sw, drop, random);
                for (Won wn : c.takeWon()) {
                    won++;
                    tickets += wn.kind().tickets;
                    if (wn.kind() == Plush.Kind.GOLDEN) golden++;
                }
            }
            for (int k = 0; k < 2 * Move.TICK_RATE; k++) {
                tick(c, 0, 0, false, random);
                for (Won wn : c.takeWon()) {
                    won++;
                    tickets += wn.kind().tickets;
                }
            }
        }
        return new double[]{won / (double) plays, tickets / (double) plays / PRICE, golden / (double) plays};
    }

    /** A plush to go for: one lying clear (the claw would close round it), or any at all. */
    static int target(Crane c, boolean careless, Random random) {
        List<Integer> ok = new ArrayList<>();
        for (int i = 0; i < SLOTS; i++) {
            Plush p = c.plush(i);
            if (p == null || p.state() != Plush.State.REST || Math.abs(p.u()) > REACH_U || Math.abs(p.w()) > REACH_W) continue;
            if (careless || clear(c, i)) ok.add(i);
        }
        if (ok.isEmpty()) {
            for (int i = 0; i < SLOTS; i++) if (c.plush(i) != null && c.plush(i).state() == Plush.State.REST) ok.add(i);
        }
        return ok.get(random.nextInt(ok.size()));
    }

    static boolean clear(Crane c, int i) {
        return Aim.clear(c, i);
    }

    @Test
    void afterEveryPlayThePitComesToRest() {
        // (a plush wedged between others, or leaning on one falling too, once jiggled there for good: the pit never
        // still again, every snapshot carrying the plush)
        for (int m = 0; m < 6; m++) {
            Random random = new Random(500 + m);
            Crane c = machine(500 + m);
            Aim aim = new Aim(m, 0.012);
            for (int n = 0; n < 15; n++) {
                assertTrue(c.play(ME));
                for (int t = 0; c.busy(); t++) {
                    assertTrue(t < 60 * Move.TICK_RATE, "a play ends");
                    double[] s = aim.steer(c);
                    tick(c, s[0], s[1], s[2] > 0, random);
                    c.takeWon();
                }
                for (int t = 0; c.lively(); t++) {
                    assertTrue(t < (DOOR_SECONDS + 2) * Move.TICK_RATE, "machine " + m + ", play " + n + ": the pit still moving");
                    tick(c, 0, 0, false, random);
                    c.takeWon();
                }
                assertEquals(STOCK, c.inPit(), "stocked again");
            }
        }
    }

    @Test
    void aCarefulPlayerWinsAboutOnePlayInThreeAndACarelessOneFarFewer() {
        double[] careful = plays(21, 500, 0.01, false), careless = plays(22, 500, 0.035, true);
        assertTrue(careful[0] > 0.2 && careful[0] < 0.55, "a careful player's wins: " + careful[0]);
        assertTrue(careful[1] > 5 && careful[1] < 16, "about ten tickets a token: " + careful[1]);
        assertTrue(careful[2] < 0.02, "the golden bear seldom: " + careful[2]);
        assertTrue(careless[0] < careful[0] * 0.8, "a careless player's wins: " + careless[0]);
        assertTrue(careless[1] > 1 && careless[1] < 10, careless[1] + " tickets a token");
    }
}
