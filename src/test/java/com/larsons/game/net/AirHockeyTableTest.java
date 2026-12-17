package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.tokens.Match;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The air hockey table on a real host over real sockets: a player at each end (and nobody else), each mallet
 * going where its player aims it, a game the whole lobby sees alike in its snapshots - those standing round the
 * table watching it - and a player who steps back mid-game losing it.
 */
@Timeout(120)
class AirHockeyTableTest {

    static final String TABLE = "air_hockey";

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with an air hockey table in it (lengthwise along x), its ends marked, everyone in reach. */
    static World withTable() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 1.0, 2 * (Rink.L + 0.06), 2 * (Rink.W + 0.06), 0, 0.86));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable(Table.KIND, TABLE, "Air hockey", 0, 0.8, 1.0, 1.85, Math.toRadians(90)));
        List<World.Seat> ends = List.of(new World.Seat(TABLE, 0, -1.42, 0, 1.0, Math.toRadians(90)),
                new World.Seat(TABLE, 1, 1.42, 0, 1.0, Math.toRadians(270)));
        List<World.Spawn> spawns = new ArrayList<>();
        for (int i = 0; i < 4; i++) spawns.add(new World.Spawn(-1.8 + 1.2 * i, 0, 3.0, Math.PI));
        return new World(boxes, spawns, use, f.rooms(), List.of(), ends);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Hockey Test", "", 16, 60), withTable(),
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

    /** The table as {@code s} last heard it in a snapshot. */
    private static Rink rink(Session s) {
        return s.rinkFrames(0).isEmpty() ? null : s.rinkFrames(0).peekLast().rink();
    }

    private static Protocol.MatchState match(Session s) {
        Session.Cabinet c = s.cabinet(TABLE);
        return c == null ? null : c.state();
    }

    /** The end of the table {@code s}'s player stands at (by where the host has put them), or -1. */
    private static int endOf(Session s, Table t) {
        PlayerState st = s.meNow();
        if (st == null || !st.atTable) return -1;
        for (int e = 0; e < 2; e++) {
            if (Math.hypot(st.x - t.ends()[e].x(), st.z - t.ends()[e].z()) < 1e-3) return e;
        }
        return -1;
    }

    @Test
    void aGameTheWholeLobbyWatches() throws IOException {
        Server server = host();
        Table t = Table.of(server.world()).get(0);
        Session ann = join(server, "Ann"), bob = join(server, "Bob"), cy = join(server, "Cy");
        PlayerInput[] wants = {new PlayerInput(), new PlayerInput(), new PlayerInput()};
        run(15, () -> in(ann) && in(bob) && in(cy), ann, bob, cy);
        // every snapshot carries the table: the puck resting in the middle, nobody at it
        run(3, () -> rink(ann) != null && rink(cy) != null, ann, bob, cy);
        assertEquals(Rink.Phase.IDLE, rink(cy).phase());
        assertFalse(rink(cy).here(0) || rink(cy).here(1));

        // Ann takes an end (the one nearer her), held there facing down the table; Bob the other
        ann.sitDown(TABLE);
        run(5, () -> endOf(ann, t) >= 0, ann, bob, cy);
        int a = endOf(ann, t);
        assertEquals(0, Math.IEEEremainder(ann.meNow().seatYaw - t.yaw(a), 2 * Math.PI), 1e-2, "facing down the table");
        bob.sitDown(TABLE);
        run(5, () -> endOf(bob, t) >= 0, ann, bob, cy);
        assertEquals(1 - a, endOf(bob, t));
        run(3, () -> rink(cy).here(0) && rink(cy).here(1), ann, bob, cy);
        assertNotEquals(Rink.Phase.IDLE, rink(cy).phase(), "the puck served to the first there");

        // nobody else: Cy watches
        cy.sitDown(TABLE);
        run(1.5, null, ann, bob, cy);
        assertEquals(-1, endOf(cy, t));
        assertFalse(cy.meNow().atTable);
        assertTrue(cy.chat().stream().anyMatch(l -> l.text().startsWith("Both ends of Air hockey are taken")),
                "told why");

        // Ann's mallet goes where she aims it, kept to her half, and Cy sees it there
        wants[0].buttons |= PlayerInput.AIM;
        wants[0].aimU = (int) Math.round(Rink.side(a) * 0.62 * 1000);
        wants[0].aimV = 210;
        run(3, () -> Math.abs(rink(cy).malletU(a) - Rink.side(a) * 0.62) < 0.01
                && Math.abs(rink(cy).malletV(a) - 0.21) < 0.01, wants, ann, bob, cy);
        assertEquals(Rink.side(a) * 0.62, rink(cy).malletU(a), 0.01);
        assertEquals(0.21, rink(cy).malletV(a), 0.01);
        wants[0].aimU = (int) Math.round(-Rink.side(a) * 0.5 * 1000);       // over the centre line
        run(1, null, wants, ann, bob, cy);
        assertTrue(rink(cy).malletU(a) * Rink.side(a) > 0, "never over the centre line: " + rink(cy).malletU(a));

        // a wager, both ready: a game, first to seven, the same on every screen
        long annBefore = ann.wallet().tokens();
        ann.wager(5);
        run(1, () -> match(ann) != null && match(ann).seats().size() == 2, wants, ann, bob, cy);
        ann.ready(true);
        bob.ready(true);
        run(Match.COUNTDOWN + 3, () -> match(cy) != null && match(cy).phase() == Match.Phase.PLAYING.ordinal(), wants,
                ann, bob, cy);
        assertEquals(Match.Phase.PLAYING.ordinal(), match(cy).phase(), "Cy sees the game too");
        run(2, () -> rink(cy).scoring(), wants, ann, bob, cy);
        assertTrue(rink(cy).scoring());
        assertTrue(rink(ann).scoring() && rink(bob).scoring());
        run(3, () -> ann.wallet().tokens() == annBefore - 5, wants, ann, bob, cy);
        assertEquals(annBefore - 5, ann.wallet().tokens(), "the wager staked as the game began");

        // Ann steps back mid-game: she loses it, and Bob is placed first
        ann.getUp();
        run(5, () -> !ann.meNow().atTable && match(cy) != null && match(cy).phase() == Match.Phase.RESULTS.ordinal(),
                ann, bob, cy);
        assertFalse(ann.meNow().atTable, "on her feet, free to walk off");
        assertEquals(Match.Phase.RESULTS.ordinal(), match(cy).phase());
        Protocol.Seat won = null;
        for (Protocol.Seat s : match(cy).seats()) if (s.id() == bob.myId()) won = s;
        assertNotNull(won);
        assertEquals(1, won.place());
        assertEquals(1 - a, rink(cy).winner());
        assertFalse(rink(cy).here(a), "her end is free");
        assertEquals(annBefore - 5, ann.wallet().tokens(), "the stake is gone");
        // and Cy can take it
        cy.sitDown(TABLE);
        run(5, () -> endOf(cy, t) == a, ann, bob, cy);
        assertEquals(a, endOf(cy, t));
    }

    @Test
    void aRinkIsTheSameOnBothSidesOfTheWire() {
        Rink r = new Rink();
        r.here(0, true);
        r.here(1, true);
        r.newGame(1);
        r.aim(0, -0.7, 0.2);
        r.aim(1, 0.5, -0.3);
        for (int i = 0; i < 40; i++) r.step();
        r.quantize();
        Protocol.Snapshot snap = new Protocol.Snapshot(1234, 77, List.of(), List.of(new Protocol.Hockey(0, r)));
        Wire.Writer w = new Wire.Writer(256);
        snap.write(w);
        byte[] bytes = w.toBytes();
        Protocol.Snapshot back = Protocol.Snapshot.read(new Wire.Reader(bytes, 0, bytes.length));
        assertEquals(1, back.hockey().size());
        Rink b = back.hockey().get(0).rink();
        assertEquals(0, back.hockey().get(0).table());
        assertEquals(r.phase(), b.phase());
        assertEquals(r.scoring(), b.scoring());
        assertEquals(r.puckU(), b.puckU(), 1e-3);
        assertEquals(r.puckV(), b.puckV(), 1e-3);
        assertEquals(r.puckSpeedU(), b.puckSpeedU(), 1e-2);
        assertEquals(r.puckSpeedV(), b.puckSpeedV(), 1e-2);
        for (int e = 0; e < 2; e++) {
            assertEquals(r.malletU(e), b.malletU(e), 1e-3);
            assertEquals(r.malletV(e), b.malletV(e), 1e-3);
            assertEquals(r.aimU(e), b.aimU(e), 1e-3);
            assertEquals(r.score(e), b.score(e));
            assertEquals(r.here(e), b.here(e));
        }
        assertEquals(r.hits(), b.hits());
        assertEquals(r.bangs(), b.bangs());
    }
}
