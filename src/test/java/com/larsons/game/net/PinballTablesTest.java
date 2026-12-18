package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.crane.Crane;
import com.larsons.game.hockey.Rink;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The pinball tables on a real host over real sockets: stepping up to one (one player at a time, the others told
 * to watch or wait), a game's tokens taken as it starts, the plunger and the flippers worked by the player's
 * buttons - the same table on every screen - and the game over when its player steps back or leaves: its score
 * paid in tickets, and the best on the table's high scores, which everyone is told. And a crowd's snapshot that
 * still carries the table a player is at.
 */
@Timeout(150)
class PinballTablesTest {

    static final String TABLE = "pinball_1";

    /** Where the table's mark is (its playfield between the flippers), and where its player stands (facing +z). */
    static final double X = 0, Z = 7.0, STAND = Z - 0.42;

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with a pinball table in it, the place to play it from in front of it, everyone within reach. */
    static World withTable() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(X, Z + 0.6, 0.75, 1.4, 0, 1.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable(PinballTable.KIND, TABLE, "Neon Nights", X, 0.88, Z, 1.0, 0));
        List<World.Seat> stand = List.of(new World.Seat(TABLE, 0, X, 0, STAND, 0));
        List<World.Spawn> spawns = new ArrayList<>();
        for (int i = 0; i < 4; i++) spawns.add(new World.Spawn(-1.0 + 0.6 * i, 0, 5.2, 0));
        return new World(boxes, spawns, use, f.rooms(), List.of(), stand);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Pinball Test", "", 16, 60), withTable(),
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

    /** The table as {@code s} last heard it in a snapshot. */
    private static Pinball pin(Session s) {
        return s.pinballFrames(0).isEmpty() ? null : s.pinballFrames(0).peekLast().pinball();
    }

    /** Whether {@code s} is told {@code why} within {@code seconds} (the games of {@code all} played on meanwhile). */
    private static boolean told(Session s, String why, double seconds, Session... all) {
        boolean[] heard = {false};
        run(seconds, () -> heard[0] |= s.takeWalletNews().stream().anyMatch(w -> w.why().equals(why)), all);
        return heard[0];
    }

    /**
     * The first of {@code all} plays on till {@code until} (or {@code seconds} are up): each ball served pulled back
     * on the plunger and let go, the flippers left alone.
     */
    private static void playOn(PlayerInput[] wants, BooleanSupplier until, double seconds, Session... all) {
        run(seconds, () -> {
            Pinball q = pin(all[0]);
            wants[0].buttons = q != null && q.waiting() && q.pulled() < 0.9 ? Pinball.PULL : 0;
            return until.getAsBoolean();
        }, wants, all);
        wants[0].buttons = 0;
    }

    private static byte[] bytes(Pinball p) {
        Wire.Writer w = new Wire.Writer(Pinball.MOST_BYTES);
        p.write(w);
        return w.toBytes();
    }

    /** A host tick both {@code a} and {@code b} heard the table at: the table's bytes for each (null: none yet). */
    private static byte[][] sameTick(Session a, Session b) {
        for (Session.PinballFrame fa : a.pinballFrames(0)) {
            for (Session.PinballFrame fb : b.pinballFrames(0)) {
                if (fa.tick() == fb.tick()) return new byte[][]{bytes(fa.pinball()), bytes(fb.pinball())};
            }
        }
        return null;
    }

    @Test
    void aGameEveryoneSeesAlikePaidInTicketsWhenItsPlayerStepsBack() throws IOException {
        Server server = host();
        PinballTable t = PinballTable.of(server.world()).get(0);
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        PlayerInput[] wants = {new PlayerInput(), new PlayerInput()};
        run(15, () -> in(ann) && in(bob), ann, bob);
        // the snapshots carry the table: nobody at it
        run(3, () -> pin(ann) != null && pin(bob) != null, ann, bob);
        assertEquals(Pinball.Phase.IDLE, pin(bob).phase());
        assertEquals(0, pin(bob).player());
        long tokens = ann.wallet().tokens(), tickets = ann.wallet().tickets();

        // a game asked for from out on the floor: step up first
        ann.pinballPlay(TABLE);
        assertTrue(told(ann, "Step up to Neon Nights to play.", 2, ann, bob));
        assertEquals(tokens, ann.wallet().tokens());

        // Ann steps up: stood at its front, facing up the table, the table hers
        ann.sitDown(TABLE);
        run(5, () -> t.standing(ann.meNow()) && pin(bob).player() == ann.myId(), ann, bob);
        assertTrue(t.standing(ann.meNow()));
        assertEquals(0, Math.IEEEremainder(ann.meNow().seatYaw - t.yaw(), 2 * Math.PI), 1e-2, "facing up the table");
        // one player at a time: Bob is told to watch or wait
        bob.sitDown(TABLE);
        assertTrue(told(bob, "Ann is playing Neon Nights: watch, or wait for your turn.", 2, ann, bob));
        assertFalse(bob.meNow().atTable);

        // a game: its tokens taken as it starts, ball 1 on the plunger
        ann.pinballPlay(TABLE);
        run(3, () -> pin(bob).phase() == Pinball.Phase.PLAY && ann.wallet().tokens() == tokens - Pinball.PRICE, ann, bob);
        assertEquals(tokens - Pinball.PRICE, ann.wallet().tokens(), "a game's tokens taken as it starts");
        assertEquals(1, pin(bob).ball());
        assertTrue(pin(bob).waiting(), "on the plunger");
        // the plunger drawn back and let go: the ball round the arch, on Bob's screen too
        wants[0].buttons = Pinball.PULL;
        run(0.8, null, wants, ann, bob);
        wants[0].buttons = 0;
        run(4, () -> !pin(bob).waiting() && pin(bob).ballOn(0) && pin(bob).ballU(0) < Playfield.RIGHT, wants, ann, bob);
        // a flipper held up while its button is
        wants[0].buttons = Pinball.LEFT;
        run(2, () -> pin(bob).flipperHeld(0), wants, ann, bob);
        assertTrue(pin(bob).flipperHeld(0));
        wants[0].buttons = 0;
        // the same table on both screens: a tick both heard, alike to the byte
        byte[][][] both = {null};
        run(3, () -> (both[0] = sameTick(ann, bob)) != null, wants, ann, bob);
        assertArrayEquals(both[0][0], both[0][1]);
        // on till it scores
        playOn(wants, () -> pin(bob).score() > 0, 40, ann, bob);

        // stepping back: the game over as it stands, its score in tickets, the best on the table's high scores
        ann.getUp();
        run(5, () -> pin(bob).player() == 0 && !pin(bob).busy() && !ann.meNow().atTable, ann, bob);
        assertFalse(pin(bob).busy());
        assertEquals(ann.myId(), pin(bob).lastPlayer());
        int score = pin(bob).lastScore();
        assertTrue(score > 0, "it scored: " + score);
        run(3, () -> ann.wallet().tickets() == tickets + Pinball.tickets(score), ann, bob);
        assertEquals(tickets + Pinball.tickets(score), ann.wallet().tickets());
        assertEquals(tokens - Pinball.PRICE, ann.wallet().tokens());
        run(3, () -> !bob.highScores(TABLE).isEmpty(), ann, bob);
        assertEquals("Ann", bob.highScores(TABLE).get(0).name());
        assertEquals(score, bob.highScores(TABLE).get(0).score());
        PlayerState up = ann.meNow();
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT), "on her feet, clear of it");
        // the table Bob's to step up to
        bob.sitDown(TABLE);
        run(5, () -> pin(ann).player() == bob.myId(), ann, bob);
        assertEquals(bob.myId(), pin(ann).player());
    }

    @Test
    void aGameEndsWhenItsPlayerLeavesTheLobbyAndIsTheirsAllTheSame() throws IOException {
        Server server = host();
        Session ann = joinAs(server, "Ann"), bob = join(server, "Bob");
        PlayerInput[] wants = {new PlayerInput(), new PlayerInput()};
        long tokens, tickets;
        int score;
        try {
            run(15, () -> in(ann) && in(bob), ann, bob);
            run(3, () -> pin(bob) != null, ann, bob);
            tokens = ann.wallet().tokens();
            tickets = ann.wallet().tickets();
            ann.sitDown(TABLE);
            run(5, () -> pin(bob).player() == ann.myId(), ann, bob);
            ann.pinballPlay(TABLE);
            run(3, () -> pin(bob).phase() == Pinball.Phase.PLAY, ann, bob);
            playOn(wants, () -> pin(bob).score() > 0, 40, ann, bob);
            int annId = ann.myId();
            ann.close();
            // gone: the game over, the table free
            run(5, () -> bob.person(annId) == null && pin(bob).player() == 0 && !pin(bob).busy(), bob);
            assertEquals(annId, pin(bob).lastPlayer());
            score = pin(bob).lastScore();
            assertTrue(score > 0);
            bob.sitDown(TABLE);
            run(5, () -> pin(bob).player() == bob.myId(), bob);
        } finally {
            ann.close();
        }
        // back in: the game paid for, and its tickets hers
        Session again = join(server, "Ann");
        run(15, () -> in(again) && !again.highScores(TABLE).isEmpty(), again);
        assertEquals(tokens - Pinball.PRICE, again.wallet().tokens());
        assertEquals(tickets + Pinball.tickets(score), again.wallet().tickets());
        assertEquals("Ann", again.highScores(TABLE).get(0).name(), "told the high scores as she comes in");
    }

    @Test
    void aCrowdsSnapshotStillCarriesTheTableAPlayerIsAt() {
        // sixteen players, the air hockey table and a claw machine full of tumbling plush, and a table being played
        int most = 1 + Protocol.MAX_PLAYERS * (1 + PlayerState.BYTES) + 1 + (1 + Rink.BYTES)
                + 1 + (1 + Crane.bytes(Crane.SLOTS)) + 1 + (1 + Pinball.MOST_BYTES);
        assertTrue(most <= Server.SNAPSHOT_ROOM, most + " bytes in a datagram's " + Server.SNAPSHOT_ROOM);
        // and a table at its fullest is the most it says it is
        Pinball p = new Pinball();
        p.stand(1);
        p.play(1);
        Wire.Writer w = new Wire.Writer();
        p.write(w);
        assertTrue(w.length() <= Pinball.MOST_BYTES);
        Protocol.Snapshot snap = new Protocol.Snapshot(1234, 77, List.of(), List.of(), List.of(),
                List.of(new Protocol.Pin(2, p)));
        Wire.Writer sw = new Wire.Writer(256);
        snap.write(sw);
        byte[] b = sw.toBytes();
        Protocol.Snapshot back = Protocol.Snapshot.read(new Wire.Reader(b, 0, b.length));
        assertEquals(1, back.pinballs().size());
        assertEquals(2, back.pinballs().get(0).table());
        assertTrue(Arrays.equals(bytes(p), bytes(back.pinballs().get(0).pinball())));
    }
}
