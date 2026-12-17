package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Slots;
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
 * A slot machine on a real host over real sockets: sitting on its stool (one player at a time), a pull of the handle
 * every game sees alike, the bet taken and the lines that pay paid as the reels land, getting up - and a player who
 * leaves the lobby while their reels turn, paid all the same.
 */
@Timeout(120)
class SlotMachinesTest {

    static final String MACHINE = "slots_07";

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with a slot machine in it (beyond the spawns) and its stool in front of it. */
    static World withSlot() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.0, 0.3, 0.25, 0, 1.55));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", MACHINE, "Slot machine 7 (Lucky Stars)", 0, 0, 6.0, 0.75, Math.PI));
        List<World.Seat> seats = List.of(new World.Seat(MACHINE, 0, 0, 0, 5.25, 0));
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Slot Test", "", 16, 60), withSlot(),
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

    private static Protocol.SlotState state(Session s) {
        return s.slot(MACHINE).state();
    }

    @Test
    void theHostKnowsItsLimits() {
        assertArrayEquals(new long[]{1, 10}, Server.slotLimits("slots_01"));
        assertArrayEquals(new long[]{1, 10}, Server.slotLimits("slots_16"));
        assertArrayEquals(new long[]{5, 50}, Server.slotLimits("slots_17"));
        assertArrayEquals(new long[]{5, 50}, Server.slotLimits("slots_32"));
        assertNull(Server.slotLimits("roulette_1"));
        assertNull(Server.slotLimits("poker_1"));
    }

    @Test
    void aSpinEveryoneSeesAlike() throws IOException {
        Server server = host();
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        run(15, () -> in(ann) && in(bob), ann, bob);
        run(3, () -> ann.slot(MACHINE) != null && bob.slot(MACHINE) != null, ann, bob);
        Protocol.SlotState fresh = state(ann);
        assertEquals("Slot machine 7 (Lucky Stars)", fresh.label());
        assertEquals("Lucky Stars", Reels.theme(fresh.theme()).name());
        assertEquals(1, fresh.least());
        assertEquals(10, fresh.most());
        assertEquals(Slots.Phase.IDLE.ordinal(), fresh.phase());
        assertEquals(0, fresh.player());
        long annBefore = ann.wallet().tokens();

        // sitting down: on the stool, held there; one player at a time
        ann.sitAtTable(MACHINE);
        run(5, () -> ann.meNow().seated && state(bob).player() == ann.myId(), ann, bob);
        World.Seat stool = server.world().seat(MACHINE, 0);
        PlayerState a = ann.meNow();
        assertEquals(stool.x(), a.x, 1e-3);
        assertEquals(stool.z(), a.z, 1e-3);
        assertEquals(MACHINE, ann.mySlot().state().id());
        assertNull(bob.mySlot());
        assertNull(ann.myWheel());
        bob.sitAtTable(MACHINE);
        run(1.5, null, ann, bob);
        assertFalse(bob.meNow().seated, "Ann is playing it");
        assertTrue(bob.takeWalletNews().stream().anyMatch(w -> w.why().equals("Someone is playing Slot machine 7 (Lucky Stars).")));
        assertEquals(ann.myId(), state(bob).player());

        // a pull: the bet taken, the same reels on both screens
        ann.slotSpin(MACHINE, 2, 3);
        assertTrue(ann.slotAsking(MACHINE));
        run(5, () -> !ann.slotAsking(MACHINE) && state(bob).phase() == Slots.Phase.SPINNING.ordinal(), ann, bob);
        Protocol.SlotState spinning = state(ann);
        assertEquals(Slots.Phase.SPINNING.ordinal(), spinning.phase());
        assertArrayEquals(spinning.stops(), state(bob).stops());
        assertArrayEquals(spinning.from(), state(bob).from());
        assertEquals(1, spinning.spin());
        assertEquals(2, spinning.lineBet());
        assertEquals(3, spinning.lines());
        assertEquals(0, spinning.won(), "not paid before the reels land");
        Reels.Theme t = Reels.theme(spinning.theme());
        boolean teased = Reels.teased(t, spinning.stops(), 3);
        assertEquals(Reels.length(teased), spinning.length(), 0.01);
        run(3, () -> ann.wallet().tokens() == annBefore - 6, ann, bob);

        // landed: the lines that pay, paid
        long won = Reels.paid(Reels.wins(t, spinning.stops(), 3), 2);
        run(Reels.length(true) + 3, () -> state(ann).phase() == Slots.Phase.IDLE.ordinal()
                && state(bob).phase() == Slots.Phase.IDLE.ordinal(), ann, bob);
        assertEquals(won, state(bob).won());
        run(3, () -> ann.wallet().tokens() == annBefore - 6 + won, ann, bob);
        assertEquals(annBefore - 6 + won, ann.wallet().tokens());
        assertEquals(1, state(bob).played());

        // getting up: on her feet in front of the machine; the stool free for Bob
        ann.leaveTable(MACHINE);
        run(5, () -> !ann.meNow().seated && ann.mySlot() == null && state(bob).player() == 0, ann, bob);
        PlayerState up = ann.meNow();
        assertTrue(Math.hypot(up.x - stool.x(), up.z - stool.z()) > 0.3);
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT));
        bob.sitAtTable(MACHINE);
        run(5, () -> bob.meNow().seated && state(ann).player() == bob.myId(), ann, bob);
        assertEquals(bob.myId(), state(ann).player());
    }

    @Test
    void theReelsLandForAPlayerWhoHasGone() throws IOException {
        Server server = host();
        Session ann = joinAs(server, "Ann"), bob = join(server, "Bob");
        long before, won;
        try {
            run(15, () -> in(ann) && in(bob), ann, bob);
            run(3, () -> ann.slot(MACHINE) != null && bob.slot(MACHINE) != null, ann, bob);
            before = ann.wallet().tokens();
            ann.sitAtTable(MACHINE);
            run(5, () -> ann.mySlot() != null, ann, bob);
            ann.slotSpin(MACHINE, 1, 5);
            run(5, () -> state(bob).phase() == Slots.Phase.SPINNING.ordinal(), ann, bob);
            Protocol.SlotState spinning = state(bob);
            won = Reels.paid(Reels.wins(Reels.theme(spinning.theme()), spinning.stops(), 5), 1);
            int annId = ann.myId();
            ann.close();
            run(3, () -> bob.person(annId) == null && state(bob).gone(), bob);
            assertTrue(state(bob).gone(), "still hers while the reels turn");
            assertEquals(annId, state(bob).player());
            run(Reels.length(true) + 3, () -> state(bob).phase() == Slots.Phase.IDLE.ordinal(), bob);
            assertEquals(0, state(bob).player(), "the stool free again");
        } finally {
            ann.close();
        }
        // back in: paid all the same
        Session again = join(server, "Ann");
        run(15, () -> in(again), again);
        assertEquals(before - 5 + won, again.wallet().tokens());
    }

    @Test
    void aSlotStateIsTheSameOnBothSides() {
        Protocol.SlotState st = new Protocol.SlotState(MACHINE, "Slot machine 7 (Lucky Stars)", 3, 5, 50,
                Slots.Phase.SPINNING.ordinal(), 2.25, 3.49, 123456, new int[]{0, 19, 7}, new int[]{21, 3, 0}, 12,
                true, 9_876_543_210L, 50, 5, 12_500, 77, 65535, "Neon wins 12,500 tokens (three stars)");
        byte[] f = st.encode();
        Protocol.SlotState back = Protocol.SlotState.decode(new Wire.Reader(f, 3, f.length - 3));
        assertEquals(st.id(), back.id());
        assertEquals(st.label(), back.label());
        assertEquals(st.theme(), back.theme());
        assertEquals(st.least(), back.least());
        assertEquals(st.most(), back.most());
        assertEquals(st.phase(), back.phase());
        assertEquals(st.left(), back.left(), 0.01);
        assertEquals(st.length(), back.length(), 0.01);
        assertEquals(st.spin(), back.spin());
        assertArrayEquals(st.from(), back.from());
        assertArrayEquals(st.stops(), back.stops());
        assertEquals(st.player(), back.player());
        assertEquals(st.gone(), back.gone());
        assertEquals(st.tokens(), back.tokens());
        assertEquals(st.lineBet(), back.lineBet());
        assertEquals(st.lines(), back.lines());
        assertEquals(st.won(), back.won());
        assertEquals(st.played(), back.played());
        assertEquals(st.heard(), back.heard());
        assertEquals(st.news(), back.news());
        assertFalse(back.playedBy(12), "gone: not playing it");
        assertEquals(Protocol.S_SLOT, f[2] & 0xFF);
    }
}
