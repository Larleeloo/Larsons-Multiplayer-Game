package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Wheel;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A roulette table on a real host over real sockets: sitting on a stool, chips down (shown at once), more time,
 * the spin every game sees alike, the tokens paid, getting up - and a player who leaves while their bets ride.
 */
@Timeout(120)
class WheelsTest {

    static final String TABLE = "roulette_1";
    static final int RED = Wheel.FIRST_OUTSIDE + 8, BLACK = Wheel.FIRST_OUTSIDE + 9;

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with a roulette table in it (beyond the spawns) and its five stools along the near side. */
    static World withWheel() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.2, 3.3, 1.3, 0, 0.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", TABLE, "Roulette table 1", 0, 0, 6.2, 2.6, Math.PI));
        List<World.Seat> seats = new ArrayList<>();
        for (int i = 0; i < Roulette.SEATS; i++) seats.add(new World.Seat(TABLE, i, 1.2 - 0.6 * i, 0, 5.1, 0));
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Wheel Test", "", 16, 60), withWheel(),
                Vault.inMemory());
        open.add(s);
        return s;
    }

    private static Session joinAs(Server s, String name) {
        return Session.join("127.0.0.1", s.port(), Appearance.defaults(), new Session.Credentials(name, "418293"));
    }

    private Session join(Server s, String name) {
        Session j = joinAs(s, name);
        open.add(j);
        return j;
    }

    private static boolean in(Session s) {
        return s.joined() && s.meNow() != null && s.wallet() != null && s.wallet().tokens() > 0;
    }

    private static Protocol.WheelState state(Session s) {
        return s.wheel(TABLE).state();
    }

    @Test
    void theHostKnowsItsLimits() {
        assertArrayEquals(new long[]{1, 100}, Server.limits("roulette_1"));
        assertArrayEquals(new long[]{5, 500}, Server.limits("roulette_2"));
        assertNull(Server.limits("poker_1"));
    }

    @Test
    void twoPlayersBetSpinAndArePaid() throws IOException {
        Server server = host();
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        run(15, () -> in(ann) && in(bob), ann, bob);
        run(3, () -> ann.wheel(TABLE) != null && bob.wheel(TABLE) != null, ann, bob);
        assertEquals("Roulette table 1", state(ann).label());
        assertEquals(Roulette.Phase.OPEN.ordinal(), state(ann).phase());
        long annBefore = ann.wallet().tokens(), bobBefore = bob.wallet().tokens();

        // sitting down: on a stool, held there
        ann.sitAtTable(TABLE);
        bob.sitAtTable(TABLE);
        run(5, () -> ann.meNow().seated && bob.meNow().seated && state(ann).seats().size() == 2, ann, bob);
        Protocol.WheelSeat annSeat = state(ann).seatOf(ann.myId());
        World.Seat stool = server.world().seat(TABLE, annSeat.index());
        PlayerState a = ann.meNow();
        assertEquals(stool.x(), a.x, 1e-3);
        assertEquals(stool.z(), a.z, 1e-3);
        assertEquals(TABLE, ann.myWheel().state().id());
        assertNull(ann.myTable(), "no poker table");
        assertNotEquals(annSeat.index(), state(ann).seatOf(bob.myId()).index());

        // chips down: Ann's own shown at once, then as the host has them, the tokens taken
        ann.wheelBet(TABLE, RED, 5);
        assertEquals(Map.of(RED, 5L), ann.myBets(TABLE), "the chip there before the host has said");
        assertTrue(ann.wheelAsking(TABLE));
        ann.wheelBet(TABLE, 17, 2);
        bob.wheelBet(TABLE, BLACK, 3);
        run(5, () -> !ann.wheelAsking(TABLE) && !bob.wheelAsking(TABLE)
                && state(bob).seatOf(ann.myId()).bets().size() == 2 && state(ann).seatOf(bob.myId()).bets().size() == 1,
                ann, bob);
        assertEquals(Map.of(RED, 5L, 17, 2L), ann.myBets(TABLE));
        assertEquals(5, state(bob).seatOf(ann.myId()).on(RED), "everyone sees everyone's chips");
        run(3, () -> ann.wallet().tokens() == annBefore - 7 && bob.wallet().tokens() == bobBefore - 3, ann, bob);
        Protocol.WheelState betting = state(ann);
        assertEquals(Roulette.Phase.BETTING.ordinal(), betting.phase(), "the first chip started the clock");
        assertTrue(betting.left() > Roulette.BET_TIME - 5 && betting.left() <= Roulette.BET_TIME, betting.left() + "");

        // Bob needs more time: the clock past its whole length, an ask fewer left
        bob.wheelMoreTime(TABLE);
        run(3, () -> state(bob).left() > Roulette.BET_TIME, ann, bob);
        assertEquals(Roulette.MORE_TIMES - 1, state(bob).seatOf(bob.myId()).more());
        assertTrue(state(bob).length() > Roulette.BET_TIME);

        // both done: the ball is spun at once, the same pocket and look on every screen
        ann.wheelDone(TABLE, true);
        bob.wheelDone(TABLE, true);
        run(5, () -> state(ann).phase() == Roulette.Phase.SPINNING.ordinal()
                && state(bob).phase() == Roulette.Phase.SPINNING.ordinal(), ann, bob);
        int result = state(ann).result();
        assertTrue(Wheel.real(result));
        assertEquals(result, state(bob).result());
        assertEquals(state(ann).seed(), state(bob).seed());
        assertEquals(1, state(ann).spin());

        // the ball lands: each paid as the wheel says
        run(Roulette.SPIN_TIME + 4, () -> state(ann).phase() == Roulette.Phase.RESULTS.ordinal(), ann, bob);
        long annBack = (Wheel.spot(RED).wins(result) ? 10 : 0) + (result == 17 ? 72 : 0);
        long bobBack = Wheel.spot(BLACK).wins(result) ? 6 : 0;
        run(3, () -> ann.wallet().tokens() == annBefore - 7 + annBack
                && bob.wallet().tokens() == bobBefore - 3 + bobBack, ann, bob);
        assertEquals(annBack, state(ann).seatOf(ann.myId()).won());
        assertEquals(annBack > 0, state(ann).seatOf(ann.myId()).has(Protocol.WSEAT_WINNER));
        assertEquals(result, state(ann).history()[0]);
        assertTrue(state(ann).news().startsWith(Wheel.name(result) + " "), state(ann).news());

        // getting up: on their feet behind the stool, free to walk
        ann.leaveTable(TABLE);
        run(5, () -> !ann.meNow().seated && ann.myWheel() == null, ann, bob);
        PlayerState up = ann.meNow();
        assertTrue(Math.hypot(up.x - stool.x(), up.z - stool.z()) > 0.5);
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT));
    }

    @Test
    void betsRideASpinAfterThePlayerHasGone() throws IOException {
        Server server = host();
        Session ann = joinAs(server, "Ann"), bob = join(server, "Bob");
        long before;
        try {
            run(15, () -> in(ann) && in(bob), ann, bob);
            run(3, () -> ann.wheel(TABLE) != null && bob.wheel(TABLE) != null, ann, bob);
            before = ann.wallet().tokens();
            ann.sitAtTable(TABLE);
            run(5, () -> ann.myWheel() != null, ann, bob);
            // a chip on every number: one of them wins, whatever the pocket (36 back for 38)
            for (int p = 0; p < Wheel.POCKETS; p++) ann.wheelBet(TABLE, p, 1);
            run(5, () -> state(ann).seatOf(ann.myId()).bets().size() == Wheel.POCKETS, ann, bob);
            ann.wheelDone(TABLE, true);
            run(5, () -> state(bob).phase() == Roulette.Phase.SPINNING.ordinal(), ann, bob);
            int annId = ann.myId();
            ann.close();
            // the stool still holds her chips, gone from the lobby
            run(3, () -> bob.person(annId) == null && state(bob).seats().stream()
                    .anyMatch(s -> s.player() == annId && s.has(Protocol.WSEAT_LEFT)), bob);
            Protocol.WheelSeat gone = null;
            for (Protocol.WheelSeat s : state(bob).seats()) if (s.player() == annId) gone = s;
            assertNotNull(gone);
            assertTrue(gone.has(Protocol.WSEAT_LEFT));
            assertNull(state(bob).seatOf(annId));
            run(Roulette.SPIN_TIME + 4, () -> state(bob).phase() == Roulette.Phase.RESULTS.ordinal(), bob);
            run(Roulette.RESULTS + 3, () -> state(bob).phase() == Roulette.Phase.OPEN.ordinal(), bob);
            assertTrue(state(bob).seats().isEmpty(), "the stool free again");
        } finally {
            ann.close();
        }
        // back in: paid all the same
        Session again = join(server, "Ann");
        run(15, () -> in(again), again);
        assertEquals(before - Wheel.POCKETS + 36, again.wallet().tokens());
    }

    @Test
    void aWheelStateIsTheSameOnBothSides() {
        List<Protocol.WheelBet> bets = List.of(new Protocol.WheelBet(RED, 25), new Protocol.WheelBet(17, 1),
                new Protocol.WheelBet(Wheel.covering(0, Wheel.DOUBLE_ZERO), 100));
        Protocol.WheelState st = new Protocol.WheelState(TABLE, "Roulette table 1", 1, 100,
                Roulette.Phase.RESULTS.ordinal(), 6.5, 105, 12, Wheel.DOUBLE_ZERO, -123456789,
                new int[]{Wheel.DOUBLE_ZERO, 17, 0, 32}, List.of(
                new Protocol.WheelSeat(0, 3, Protocol.WSEAT_DONE | Protocol.WSEAT_WINNER, 1234567, 1800, 2, 65535, 126,
                        bets),
                new Protocol.WheelSeat(4, 9, Protocol.WSEAT_LEFT, 0, 0, 0, 7, 0, List.of())),
                "00 green  ·  Neon wins 1,800 tokens");
        byte[] f = st.encode();
        Protocol.WheelState back = Protocol.WheelState.decode(new Wire.Reader(f, 3, f.length - 3));
        assertEquals(st.id(), back.id());
        assertEquals(st.label(), back.label());
        assertEquals(st.least(), back.least());
        assertEquals(st.most(), back.most());
        assertEquals(st.phase(), back.phase());
        assertEquals(st.left(), back.left(), 0.01);
        assertEquals(st.length(), back.length(), 0.01);
        assertEquals(st.spin(), back.spin());
        assertEquals(st.result(), back.result());
        assertEquals(st.seed(), back.seed());
        assertArrayEquals(st.history(), back.history());
        assertEquals(st.seats(), back.seats());
        assertEquals(st.news(), back.news());
        assertEquals(9, back.seat(4).player());
        assertNull(back.seatOf(9), "gone: not sitting there");
        assertEquals(3, back.seatOf(3).player());
        // no spin yet
        Protocol.WheelState fresh = new Protocol.WheelState(TABLE, "Roulette table 1", 1, 100, 0, 0, 45, 0, -1, 0,
                new int[0], List.of(), "");
        byte[] g = fresh.encode();
        assertEquals(-1, Protocol.WheelState.decode(new Wire.Reader(g, 3, g.length - 3)).result());
    }

    @Test
    void anAskIsHeardOnceTheHostSaysItsNumberOrALaterOne() {
        assertTrue(Session.heard(5, 5));
        assertTrue(Session.heard(6, 5));
        assertFalse(Session.heard(4, 5));
        // the numbers go round at 65535
        assertTrue(Session.heard(2, 65530));
        assertFalse(Session.heard(65530, 2));
    }
}
