package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.Holdem;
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

/** A Texas hold'em table on a real host over real sockets: sitting in a chair, ready, a hand, the tokens, getting up. */
@Timeout(90)
class TablesTest {

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with a poker table in it (beyond the spawns) and its nine chairs in a ring round it. */
    static World withTable() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.2, 2.0, 1.0, 0, 0.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", "poker_1", "Texas hold'em table 1", 0, 0, 6.2, 2.5, Math.PI));
        List<World.Seat> seats = new ArrayList<>();
        for (int i = 0; i < Holdem.SEATS; i++) {
            double a = 2 * Math.PI * (i + 0.5) / 10;
            double x = 1.5 * Math.sin(a), z = 6.2 + 1.2 * Math.cos(a);
            seats.add(new World.Seat("poker_1", i, x, 0, z, Math.atan2(-x, 6.2 - z)));
        }
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Table Test", "", 16, 60), withTable(),
                Vault.inMemory());
        open.add(s);
        return s;
    }

    private Session join(Server s, String name) {
        Session j = Session.join("127.0.0.1", s.port(), Appearance.defaults(), new Session.Credentials(name, "418293"));
        open.add(j);
        return j;
    }

    private static boolean in(Session s) {
        return s.joined() && s.meNow() != null && s.wallet() != null && s.wallet().tokens() > 0;
    }

    @Test
    void theWorldCarriesItsChairs() {
        World w = withTable().quantized();
        assertEquals(Holdem.SEATS, w.seats("poker_1").size());
        assertEquals(4, w.seat("poker_1", 4).index());
        assertEquals("Texas hold'em table 1", w.usable("poker_1").label());
    }

    @Test
    void twoPlayersSitDownPlayAHandAndGetUp() {
        Server server;
        try {
            server = host();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        run(15, () -> in(ann) && in(bob), ann, bob);
        run(3, () -> ann.table("poker_1") != null && bob.table("poker_1") != null, ann, bob);
        long before = ann.wallet().tokens() + bob.wallet().tokens();

        // sitting down: in a chair, held there
        ann.sitAtTable("poker_1");
        bob.sitAtTable("poker_1");
        run(5, () -> ann.meNow().seated && bob.meNow().seated && ann.table("poker_1").state().seats().size() == 2,
                ann, bob);
        PlayerState a = ann.meNow();
        Protocol.TableSeat annSeat = ann.table("poker_1").seatOf(ann.myId());
        World.Seat chair = server.world().seat("poker_1", annSeat.index());
        assertEquals(chair.x(), a.x, 1e-3);
        assertEquals(chair.z(), a.z, 1e-3);
        assertEquals(chair.yaw(), a.seatYaw, 1e-3);
        assertNotEquals(annSeat.index(), ann.table("poker_1").seatOf(bob.myId()).index());

        // trying to walk away does not move them: they get up only by asking
        com.larsons.game.lobby.PlayerInput push = new com.larsons.game.lobby.PlayerInput();
        push.moveZ = 1;
        run(0.5, null, new com.larsons.game.lobby.PlayerInput[]{push, new com.larsons.game.lobby.PlayerInput()},
                ann, bob);
        assertEquals(chair.x(), ann.meNow().x, 1e-3);

        // ready: a hand is dealt; each sees their own two cards and the other's backs
        ann.tableReady("poker_1", true);
        bob.tableReady("poker_1", true);
        run(8, () -> ann.table("poker_1").state().phase() == Holdem.Phase.PLAYING.ordinal()
                && bob.table("poker_1").state().phase() == Holdem.Phase.PLAYING.ordinal(), ann, bob);
        Protocol.TableState sa = ann.table("poker_1").state();
        Protocol.TableSeat mine = sa.seatOf(ann.myId()), theirs = sa.seatOf(bob.myId());
        assertTrue(Cards.real(mine.card0()) && Cards.real(mine.card1()));
        assertEquals(Cards.HIDDEN, theirs.card0());
        assertEquals(Cards.HIDDEN, theirs.card1());
        Protocol.TableSeat bobsOwn = bob.table("poker_1").state().seatOf(bob.myId());
        assertTrue(Cards.real(bobsOwn.card0()));
        assertNotEquals(mine.card0(), bobsOwn.card0());
        assertEquals(3, sa.pot(), "the blinds");

        // whoever is to act asks for more time: the clock goes past a whole turn, an ask fewer left this hand
        Session first = sa.actor() == mine.index() ? ann : bob;
        assertEquals(Holdem.TURN_TIME, sa.turn(), 1e-9);
        assertEquals(Holdem.MORE_TIMES, sa.seat(sa.actor()).more());
        first.tableMoreTime("poker_1");
        run(3, () -> ann.table("poker_1").state().left() > Holdem.TURN_TIME, ann, bob);
        Protocol.TableState longer = ann.table("poker_1").state();
        assertTrue(longer.turn() > Holdem.TURN_TIME && longer.turn() >= longer.left() - 0.01, longer.turn() + "");
        assertEquals(Holdem.MORE_TIMES - 1, longer.seat(longer.actor()).more());
        assertTrue(longer.news().contains("asks for more time"), longer.news());

        // then folds: the other wins the blinds
        first.tableAct("poker_1", Holdem.FOLD, 0);
        run(5, () -> ann.table("poker_1").state().phase() == Holdem.Phase.RESULTS.ordinal(), ann, bob);
        run(3, () -> ann.wallet().tokens() + bob.wallet().tokens() == before, ann, bob);
        assertEquals(before, ann.wallet().tokens() + bob.wallet().tokens(), "every token still there");
        assertTrue(ann.table("poker_1").state().news().contains("wins 2 tokens"),  // (the blind nobody called back)
                ann.table("poker_1").state().news());

        // getting up: on their feet behind the chair, free to walk
        ann.leaveTable("poker_1");
        run(5, () -> !ann.meNow().seated && ann.table("poker_1").state().seatOf(ann.myId()) == null, ann, bob);
        PlayerState up = ann.meNow();
        assertTrue(Math.hypot(up.x - chair.x(), up.z - chair.z()) > 0.5);
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT));
    }

    @Test
    void tooFarAwayToSitDown() throws IOException {
        Server server = host();
        Session ann = join(server, "Ann");
        run(15, () -> in(ann), ann);
        // walk off to the far side of the room first
        com.larsons.game.lobby.PlayerInput back = new com.larsons.game.lobby.PlayerInput();
        back.moveZ = -1;
        back.yaw = 0;
        run(2.5, null, new com.larsons.game.lobby.PlayerInput[]{back}, ann);
        ann.takeWalletNews();
        ann.sitAtTable("poker_1");
        run(3, () -> ann.takeWalletNews().stream().anyMatch(w -> w.why().startsWith("Walk up to")), ann);
        assertFalse(ann.meNow().seated);
    }
}
