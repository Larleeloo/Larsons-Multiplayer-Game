package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Cards;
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

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A blackjack table on a real host over real sockets: sitting on a stool, a bet down (shown at once), more time,
 * the deal every game sees alike (the dealer's second card hidden from all till it is turned over), the turns,
 * the tokens paid, getting up - and a player who leaves while their hands ride the round.
 */
@Timeout(120)
class BlackjackTablesTest {

    static final String TABLE = "blackjack_1";

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /**
     * The plain room with a blackjack table in it (beyond the spawns), as the casino has them: the dealer's edge
     * away from the spawns, the seven stools round its curve facing the curve's centre, first base on the
     * dealer's left.
     */
    static World withTable() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.4, 2.2, 1.4, 0, 0.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", TABLE, "Blackjack table 1", 0, 0, 6.2, 2.5, 0));
        List<World.Seat> seats = new ArrayList<>();
        for (int k = 0; k < Blackjack.SEATS; k++) {
            double a = Math.toRadians(35 + 110.0 * k / 6), sx = Math.cos(a), sz = Math.sin(a);
            // (the table's own x is the world's -x, its front - toward the players - the world's -z)
            double lx = sx * 1.53, lz = -0.45 + sz * 1.53;
            seats.add(new World.Seat(TABLE, k, -lx, 0, 6.2 - lz, Math.atan2(-sx, -sz) + Math.PI));
        }
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Blackjack Test", "", 16, 60), withTable(),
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

    private static Protocol.BlackjackState state(Session s) {
        return s.blackjack(TABLE).state();
    }

    private static Blackjack.Phase phase(Session s) {
        return Blackjack.Phase.values()[state(s).phase()];
    }

    /** Each player who is asked something answers it: no insurance, and on their turn, stand. */
    private static void play(Session... players) {
        for (Session p : players) {
            Protocol.BlackjackState st = state(p);
            Protocol.BlackjackSeat me = st.seatOf(p.myId());
            if (me == null || !me.in()) continue;
            Blackjack.Phase ph = Blackjack.Phase.values()[st.phase()];
            if (ph == Blackjack.Phase.INSURANCE && !me.has(Protocol.BJS_ANSWERED)) p.blackjackInsure(TABLE, false);
            if (ph == Blackjack.Phase.PLAYING && st.actor() == me.index() && st.actorHand() < me.hands().size()) {
                p.blackjackMove(TABLE, Protocol.BJ_STAND, st.actorHand(), me.hands().get(st.actorHand()).size());
            }
        }
    }

    @Test
    void theHostKnowsItsLimits() {
        assertArrayEquals(new long[]{1, 100}, Server.blackjackLimits("blackjack_1"));
        assertArrayEquals(new long[]{2, 200}, Server.blackjackLimits("blackjack_2"));
        assertArrayEquals(new long[]{5, 500}, Server.blackjackLimits("blackjack_3"));
        assertArrayEquals(new long[]{10, 1000}, Server.blackjackLimits("blackjack_4"));
        assertNull(Server.blackjackLimits("roulette_1"));
    }

    @Test
    void twoPlayersBetPlayAndArePaid() throws IOException {
        Server server = host();
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        run(15, () -> in(ann) && in(bob), ann, bob);
        run(3, () -> ann.blackjack(TABLE) != null && bob.blackjack(TABLE) != null, ann, bob);
        assertEquals("Blackjack table 1", state(ann).label());
        assertEquals(Blackjack.Phase.OPEN, phase(ann));
        assertEquals(1, state(ann).least());
        assertEquals(100, state(ann).most());
        // (enough for the table's most whatever today's tokens came to: 50 to 200)
        server.give("Ann", 200, 0);
        run(3, () -> ann.wallet().tokens() >= 250, ann, bob);
        long annBefore = ann.wallet().tokens(), bobBefore = bob.wallet().tokens();

        // sitting down: on a stool, held there
        ann.sitAtTable(TABLE);
        bob.sitAtTable(TABLE);
        run(5, () -> ann.meNow().seated && bob.meNow().seated && state(ann).seats().size() == 2, ann, bob);
        Protocol.BlackjackSeat annSeat = state(ann).seatOf(ann.myId());
        World.Seat stool = server.world().seat(TABLE, annSeat.index());
        PlayerState a = ann.meNow();
        assertEquals(stool.x(), a.x, 1e-3);
        assertEquals(stool.z(), a.z, 1e-3);
        assertEquals(TABLE, ann.myBlackjack().state().id());
        assertNull(ann.myWheel(), "no roulette table");
        assertNotEquals(annSeat.index(), state(ann).seatOf(bob.myId()).index());

        // a bet down: Ann's own shown at once, then as the host has it, the tokens taken; the clock started
        ann.blackjackBet(TABLE, 5);
        assertEquals(5, ann.myBlackjackBet(TABLE), "the bet there before the host has said");
        bob.blackjackBet(TABLE, 3);
        run(5, () -> state(ann).seatOf(ann.myId()).bet() == 5 && state(ann).seatOf(bob.myId()).bet() == 3
                && state(bob).seatOf(ann.myId()).bet() == 5, ann, bob);
        assertEquals(5, ann.myBlackjackBet(TABLE));
        run(3, () -> ann.wallet().tokens() == annBefore - 5 && bob.wallet().tokens() == bobBefore - 3, ann, bob);
        assertEquals(Blackjack.Phase.BETTING, phase(ann), "the first bet started the clock");
        assertTrue(state(ann).left() > Blackjack.BET_TIME - 5 && state(ann).left() <= Blackjack.BET_TIME);
        // (more than the table's most is the most; less than its least is refused, the bet as it was)
        ann.blackjackBet(TABLE, 500);
        run(3, () -> state(ann).seatOf(ann.myId()).bet() == 100, ann, bob);
        ann.blackjackBet(TABLE, 5);
        run(3, () -> state(ann).seatOf(ann.myId()).bet() == 5 && ann.wallet().tokens() == annBefore - 5, ann, bob);

        // Bob needs more time: the clock past its whole length, an ask fewer left
        bob.blackjackMoreTime(TABLE);
        run(3, () -> state(bob).left() > Blackjack.BET_TIME, ann, bob);
        assertEquals(Blackjack.MORE_TIMES - 1, state(bob).seatOf(bob.myId()).more());

        // both ready: the cards come at once, the same on every screen, the dealer's second face down to all
        ann.blackjackDone(TABLE, true);
        bob.blackjackDone(TABLE, true);
        run(5, () -> phase(ann) != Blackjack.Phase.BETTING && phase(ann) != Blackjack.Phase.OPEN, ann, bob);
        run(8, () -> phase(ann) != Blackjack.Phase.DEALING, ann, bob);
        assertEquals(1, state(ann).round());
        Protocol.BlackjackState dealt = state(ann);
        if (!dealt.dealerHas(Protocol.BJD_SHOWN)) {
            assertEquals(2, dealt.dealer().length);
            assertTrue(Cards.real(dealt.dealer()[0]));
            assertEquals(Cards.HIDDEN, dealt.dealer()[1], "the card face down is no one's to see");
        }
        for (Protocol.BlackjackSeat s : dealt.seats()) {
            assertEquals(1, s.hands().size());
            assertEquals(2, s.hands().get(0).size());
            assertEquals(s.player() == ann.myId() ? 5 : 3, s.hands().get(0).bet());
        }
        assertArrayEquals(state(bob).seatOf(ann.myId()).hands().get(0).cards(),
                dealt.seatOf(ann.myId()).hands().get(0).cards());

        // each says no to insurance and stands: the dealer plays, and each is paid as the table says
        run(Blackjack.TURN_TIME * 2 + 20, () -> {
            play(ann, bob);
            return phase(ann) == Blackjack.Phase.RESULTS && phase(bob) == Blackjack.Phase.RESULTS;
        }, ann, bob);
        Protocol.BlackjackState done = state(ann);
        assertTrue(done.dealerHas(Protocol.BJD_SHOWN));
        assertTrue(done.dealer().length >= 2);
        for (int c : done.dealer()) assertTrue(Cards.real(c));
        int dealer = Blackjack.total(done.dealer());
        assertTrue(dealer >= 17 || done.seats().stream().allMatch(s -> s.hands().get(0).result() == Blackjack.BUST),
                "the dealer draws to 16: " + dealer);
        long annWon = done.seatOf(ann.myId()).won(), bobWon = done.seatOf(bob.myId()).won();
        run(3, () -> ann.wallet().tokens() == annBefore - 5 + annWon && bob.wallet().tokens() == bobBefore - 3 + bobWon,
                ann, bob);
        assertEquals(annWon > 5, done.seatOf(ann.myId()).has(Protocol.BJS_WINNER));
        assertFalse(done.news().isEmpty());

        // the table opens again, the same bet remembered for Same bet
        run(Blackjack.RESULTS + 3, () -> phase(ann) == Blackjack.Phase.OPEN, ann, bob);
        assertEquals(5, state(ann).seatOf(ann.myId()).last());
        assertFalse(state(ann).seatOf(ann.myId()).in());

        // getting up: on their feet behind the stool, free to walk
        ann.leaveTable(TABLE);
        run(5, () -> !ann.meNow().seated && ann.myBlackjack() == null, ann, bob);
        PlayerState up = ann.meNow();
        assertTrue(Math.hypot(up.x - stool.x(), up.z - stool.z()) > 0.5);
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT));
    }

    @Test
    void aBetTakenUpOrGotUpFromBeforeTheDealComesBack() throws IOException {
        Server server = host();
        Session ann = join(server, "Ann");
        run(15, () -> in(ann), ann);
        run(3, () -> ann.blackjack(TABLE) != null, ann);
        long before = ann.wallet().tokens();
        ann.sitAtTable(TABLE);
        run(5, () -> ann.myBlackjack() != null, ann);
        ann.blackjackBet(TABLE, 7);
        run(5, () -> ann.wallet().tokens() == before - 7, ann);
        ann.blackjackBet(TABLE, 0);
        run(5, () -> ann.wallet().tokens() == before && phase(ann) == Blackjack.Phase.OPEN, ann);
        assertEquals(0, state(ann).seatOf(ann.myId()).bet());
        ann.blackjackBet(TABLE, 9);
        run(5, () -> ann.wallet().tokens() == before - 9, ann);
        ann.leaveTable(TABLE);
        run(5, () -> ann.myBlackjack() == null && ann.wallet().tokens() == before, ann);
        assertTrue(state(ann).seats().isEmpty());
    }

    @Test
    void handsRideTheRoundAfterThePlayerHasGone() throws IOException {
        Server server = host();
        Session ann = joinAs(server, "Ann"), bob = join(server, "Bob");
        long before;
        int annId;
        long won;
        try {
            run(15, () -> in(ann) && in(bob), ann, bob);
            run(3, () -> ann.blackjack(TABLE) != null && bob.blackjack(TABLE) != null, ann, bob);
            before = ann.wallet().tokens();
            ann.sitAtTable(TABLE);
            run(5, () -> ann.myBlackjack() != null, ann, bob);
            ann.blackjackBet(TABLE, 10);
            run(5, () -> state(ann).seatOf(ann.myId()).bet() == 10, ann, bob);
            ann.blackjackDone(TABLE, true);
            run(5, () -> state(bob).seats().get(0).in(), ann, bob);
            annId = ann.myId();
            ann.close();
            // the stool still holds her hand, gone from the lobby; it stands and rides
            run(3, () -> bob.person(annId) == null && state(bob).seats().stream()
                    .anyMatch(s -> s.player() == annId && s.has(Protocol.BJS_LEFT)), bob);
            assertNull(state(bob).seatOf(annId));
            run(20, () -> phase(bob) == Blackjack.Phase.RESULTS, bob);
            Protocol.BlackjackSeat gone = state(bob).seats().get(0);
            assertEquals(annId, gone.player());
            assertTrue(gone.hands().get(0).has(Protocol.BJH_DONE), "her hand stood where it was");
            assertNotEquals(Blackjack.PENDING, gone.hands().get(0).result());
            won = gone.won();
            run(Blackjack.RESULTS + 3, () -> phase(bob) == Blackjack.Phase.OPEN, bob);
            assertTrue(state(bob).seats().isEmpty(), "the stool free again");
        } finally {
            ann.close();
        }
        // back in: paid all the same
        Session again = join(server, "Ann");
        run(15, () -> in(again), again);
        assertEquals(before - 10 + won, again.wallet().tokens());
    }

    @Test
    void aBlackjackStateIsTheSameOnBothSides() {
        List<Protocol.BlackjackHand> split = List.of(
                new Protocol.BlackjackHand(25, Protocol.BJH_SPLIT | Protocol.BJH_DONE, Blackjack.WON, 50,
                        Cards.parseAll("8s 3c Td")),
                new Protocol.BlackjackHand(50, Protocol.BJH_SPLIT | Protocol.BJH_DOUBLED, Blackjack.BUST, 0,
                        Cards.parseAll("8d 5h 9c")));
        Protocol.BlackjackState st = new Protocol.BlackjackState(TABLE, "Blackjack table 1", 1, 100,
                Blackjack.Phase.RESULTS.ordinal(), 4.5, 6, 42, 211, 312, false, Cards.parseAll("6h Kc 8h"),
                Protocol.BJD_SHOWN, -1, 0, List.of(
                new Protocol.BlackjackSeat(0, 3, Protocol.BJS_DONE | Protocol.BJS_WINNER, 1234567, 0, 25, 12, 50, 2,
                        65535, split),
                new Protocol.BlackjackSeat(6, 9, Protocol.BJS_LEFT | Protocol.BJS_INSURANCE_LOST, 0, 0, 5, 2, 0, 0, 7,
                        List.of(new Protocol.BlackjackHand(5, Protocol.BJH_DONE, Blackjack.LOST, 0,
                                Cards.parseAll("Ts 7d"))))),
                "The dealer busts with 24  ·  Neon wins 25 tokens");
        byte[] f = st.encode();
        Protocol.BlackjackState back = Protocol.BlackjackState.decode(new Wire.Reader(f, 3, f.length - 3));
        assertEquals(st.id(), back.id());
        assertEquals(st.label(), back.label());
        assertEquals(st.least(), back.least());
        assertEquals(st.most(), back.most());
        assertEquals(st.phase(), back.phase());
        assertEquals(st.left(), back.left(), 0.01);
        assertEquals(st.length(), back.length(), 0.01);
        assertEquals(st.round(), back.round());
        assertEquals(211, back.shoeLeft());
        assertEquals(312, back.shoeSize());
        assertArrayEquals(st.dealer(), back.dealer());
        assertEquals(st.dealerFlags(), back.dealerFlags());
        assertEquals(-1, back.actor());
        assertEquals(st.news(), back.news());
        assertEquals(2, back.seats().size());
        Protocol.BlackjackSeat a = back.seat(0);
        assertEquals(3, a.player());
        assertEquals(1234567, a.tokens());
        assertEquals(25, a.last());
        assertEquals(12, a.insurance());
        assertEquals(50, a.won());
        assertEquals(2, a.more());
        assertEquals(65535, a.heard());
        assertTrue(a.has(Protocol.BJS_WINNER));
        assertEquals(2, a.hands().size());
        assertArrayEquals(Cards.parseAll("8d 5h 9c"), a.hands().get(1).cards());
        assertTrue(a.hands().get(1).has(Protocol.BJH_DOUBLED));
        assertEquals(Blackjack.BUST, a.hands().get(1).result());
        assertEquals(25 + 50 + 12, a.staked(), "the hands' bets and the insurance");
        assertEquals(9, back.seat(6).player());
        assertNull(back.seatOf(9), "gone: not sitting there");
        assertEquals(5, back.seat(6).staked(), "insurance lost is no longer down");
        // a hand being played, the dealer's second card face down
        Protocol.BlackjackState playing = new Protocol.BlackjackState(TABLE, "Blackjack table 1", 1, 100,
                Blackjack.Phase.PLAYING.ordinal(), 40, 45, 3, 300, 312, false, new int[]{Cards.parse("As"),
                Cards.HIDDEN}, 0, 0, 0, List.of(new Protocol.BlackjackSeat(0, 3, 0, 90, 0, 10, 0, 0, 2, 1,
                List.of(new Protocol.BlackjackHand(10, 0, Blackjack.PENDING, 0, Cards.parseAll("9s 7h"))))), "");
        byte[] g = playing.encode();
        Protocol.BlackjackState p = Protocol.BlackjackState.decode(new Wire.Reader(g, 3, g.length - 3));
        assertEquals(0, p.actor());
        assertEquals(Cards.HIDDEN, p.dealer()[1]);
        assertFalse(p.dealerHas(Protocol.BJD_SHOWN));
    }
}
