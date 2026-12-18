package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.crane.Aim;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.crane.Plush;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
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
 * The skill crane on a real host over real sockets: stepping up to its controls (one player at a time, the others
 * told to watch or wait), a play's tokens taken as it starts, the claw steered by the player's stick and dropped by
 * the button - the same claw on every screen - what it wins paid as it goes down the chute, and a player who
 * leaves the lobby mid-play: the claw drops by itself, nobody else can step up till the play is over, and what it
 * wins is theirs all the same.
 */
@Timeout(150)
class ClawMachineTest {

    static final String MACHINE = "claw";

    /** Where the pit's middle is, and where its player stands (in front of it, facing +z). */
    static final double X = 0, Z = 7.0, STAND = Z - 0.95;

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The plain room with a claw machine in it, the place to play it from in front of it, everyone within reach. */
    static World withMachine() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(X, (Z - 0.64 + Z + 0.5) / 2, 1.2, 1.14, 0, 2.25));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable(Machine.KIND, MACHINE, "Skill crane", X, 0.92, Z, 1.7, 0));
        List<World.Seat> stand = List.of(new World.Seat(MACHINE, 0, X, 0, STAND, 0));
        List<World.Spawn> spawns = new ArrayList<>();
        for (int i = 0; i < 4; i++) spawns.add(new World.Spawn(-1.5 + i, 0, 4.6, 0));
        return new World(boxes, spawns, use, f.rooms(), List.of(), stand);
    }

    private Server host() throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Claw Test", "", 16, 60), withMachine(),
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

    /** The machine as {@code s} last heard it in a snapshot (its plush as the last that carried them). */
    private static Crane crane(Session s) {
        return s.craneFrames(0).isEmpty() ? null : s.craneFrames(0).peekLast().crane();
    }

    /** Whether {@code s} is told {@code why} within {@code seconds} (the games of {@code all} played on meanwhile). */
    private static boolean told(Session s, String why, double seconds, Session... all) {
        boolean[] heard = {false};
        run(seconds, () -> heard[0] |= s.takeWalletNews().stream().anyMatch(w -> w.why().equals(why)), all);
        return heard[0];
    }

    /**
     * {@code player}'s hands on the controls (the first of {@code all}), as {@code aim} has them, till the claw
     * is dropped - or, {@code press} false, till they would press the button (true then).
     */
    private static boolean steer(Aim aim, boolean press, PlayerInput[] wants, Session... all) {
        long end = System.nanoTime() + (long) ((Crane.AIM_SECONDS + 3) * 1e9);
        while (System.nanoTime() < end) {
            Crane c = crane(all[0]);
            if (c.phase() != Crane.Phase.AIM) return false;
            double[] s = aim.steer(c);
            wants[0].moveX = (float) s[0];
            wants[0].moveZ = (float) s[1];
            if (s[2] > 0) {
                if (!press) return true;
                wants[0].buttons |= Crane.DROP_BUTTON;
            }
            run(0.03, null, wants, all);
        }
        return false;
    }

    /** Whether the play is over and everything in the pit lies still (a plush won out of the prize door). */
    private static boolean over(Session s) {
        Crane c = crane(s);
        return c.phase() == Crane.Phase.IDLE && !c.lively();
    }

    @Test
    void aPlayEveryoneSeesAlike() throws IOException {
        Server server = host();
        Machine m = Machine.of(server.world()).get(0);
        Session ann = join(server, "Ann"), bob = join(server, "Bob");
        PlayerInput[] wants = {new PlayerInput(), new PlayerInput()};
        run(15, () -> in(ann) && in(bob), ann, bob);
        // every snapshot carries the machine: stocked, nobody at it
        run(3, () -> crane(ann) != null && crane(bob) != null && crane(bob).inPit() == Crane.STOCK, ann, bob);
        Crane fresh = crane(bob);
        assertEquals(Crane.Phase.IDLE, fresh.phase());
        assertEquals(0, fresh.player());
        assertEquals(Crane.STOCK, fresh.inPit());
        long tokens = ann.wallet().tokens(), tickets = ann.wallet().tickets();
        int prizes = ann.wallet().prizes();

        // a play asked for from out on the floor: step up first
        ann.cranePlay(MACHINE);
        assertTrue(told(ann, "Step up to the controls of Skill crane to play.", 2, ann, bob));
        assertEquals(Crane.Phase.IDLE, crane(bob).phase());
        assertEquals(tokens, ann.wallet().tokens());

        // Ann steps up: stood at the controls facing the glass, the machine hers
        ann.sitDown(MACHINE);
        run(5, () -> m.standing(ann.meNow()) && crane(bob).player() == ann.myId(), ann, bob);
        assertTrue(m.standing(ann.meNow()));
        assertEquals(0, Math.IEEEremainder(ann.meNow().seatYaw - m.yaw(), 2 * Math.PI), 1e-2, "facing the glass");
        assertTrue(crane(bob).here());
        // one player at a time: Bob is told to watch or wait
        bob.sitDown(MACHINE);
        assertTrue(told(bob, "Ann is playing Skill crane: watch, or wait for your turn.", 2, ann, bob));
        assertFalse(bob.meNow().atTable, "Ann is playing it");
        assertEquals(ann.myId(), crane(bob).player());

        // a play: its tokens taken as it starts, the clock running, the claw at home over the chute
        ann.cranePlay(MACHINE);
        run(3, () -> crane(bob).phase() == Crane.Phase.AIM && ann.wallet().tokens() == tokens - Crane.PRICE, ann, bob);
        assertEquals(tokens - Crane.PRICE, ann.wallet().tokens(), "a play's tokens taken as it starts");
        assertEquals(Crane.Phase.AIM, crane(bob).phase());
        assertEquals(1, crane(bob).plays());
        assertTrue(crane(bob).secondsLeft() > Crane.AIM_SECONDS - 3, "the clock started: " + crane(bob).secondsLeft());
        assertEquals(Crane.HOME_U, crane(bob).clawU(), 0.02);
        assertEquals(Crane.HOME_W, crane(bob).clawW(), 0.02);

        // the stick pushed right and away from her: the claw goes that way, the same on Bob's screen
        wants[0].moveX = 1;
        wants[0].moveZ = 1;
        run(1.0, null, wants, ann, bob);
        wants[0].moveX = wants[0].moveZ = 0;
        run(0.8, null, wants, ann, bob);
        Crane seen = crane(bob);
        assertTrue(seen.clawU() > Crane.HOME_U + 0.12, "steered right: " + seen.clawU());
        assertTrue(seen.clawW() > Crane.HOME_W + 0.12, "steered in: " + seen.clawW());
        assertEquals(0, Math.hypot(seen.clawSpeedU(), seen.clawSpeedW()), 1e-3, "stopped with the stick let go");
        assertEquals(seen.clawU(), crane(ann).clawU(), 1e-3);
        assertEquals(seen.clawW(), crane(ann).clawW(), 1e-3);
        assertEquals(Crane.Phase.AIM, seen.phase(), "the stick alone drops nothing");

        // then over a plush and the button: down it comes, closes, comes home and lets go over the chute
        steer(new Aim(7, 0), true, wants, ann, bob);
        wants[0].moveX = wants[0].moveZ = 0;
        wants[0].buttons = 0;
        assertNotEquals(Crane.Phase.AIM, crane(bob).phase(), "dropped");
        assertTrue(crane(bob).secondsLeft() > 0, "by the button, not the clock");
        run(40, () -> over(bob), wants, ann, bob);
        Crane after = crane(bob);
        assertEquals(Crane.Phase.IDLE, after.phase());
        assertEquals(Crane.HOME_U, after.clawU(), 0.01, "home again");
        assertEquals(Crane.HOME_W, after.clawW(), 0.01);
        assertEquals(ann.myId(), after.player(), "still hers: she is at the controls");
        if (after.wins() == 1) {
            // a plush down the chute: its tickets and a prize hers
            Plush.Kind won = after.lastWon();
            assertEquals(ann.myId(), after.lastWinner());
            run(3, () -> ann.wallet().tickets() == tickets + won.tickets, ann, bob);
            assertEquals(tickets + won.tickets, ann.wallet().tickets());
            assertEquals(prizes + 1, ann.wallet().prizes());
        } else {
            assertEquals(0, after.wins());
            run(1, null, ann, bob);
            assertEquals(tickets, ann.wallet().tickets(), "nothing won, nothing paid");
            assertEquals(prizes, ann.wallet().prizes());
        }
        assertEquals(tokens - Crane.PRICE, ann.wallet().tokens());

        // stepping back: on her feet, free to walk off; the controls Bob's to step up to
        ann.getUp();
        run(5, () -> !ann.meNow().atTable && crane(bob).player() == 0, ann, bob);
        assertFalse(ann.meNow().atTable);
        assertEquals(0, crane(bob).player());
        PlayerState up = ann.meNow();
        assertTrue(Move.fits(server.world(), up.x, up.y, up.z, Move.HEIGHT));
        bob.sitDown(MACHINE);
        run(5, () -> m.standing(bob.meNow()) && crane(ann).player() == bob.myId(), ann, bob);
        assertEquals(bob.myId(), crane(ann).player());
    }

    @Test
    void aPlayGoesOnForAPlayerWhoHasGone() throws IOException {
        Server server = host();
        Session ann = joinAs(server, "Ann"), bob = join(server, "Bob");
        PlayerInput[] wants = {new PlayerInput(), new PlayerInput()};
        long tokens, tickets;
        int prizes;
        Crane after;
        try {
            run(15, () -> in(ann) && in(bob), ann, bob);
            run(3, () -> crane(bob) != null, ann, bob);
            tokens = ann.wallet().tokens();
            tickets = ann.wallet().tickets();
            prizes = ann.wallet().prizes();
            ann.sitDown(MACHINE);
            run(5, () -> crane(bob).player() == ann.myId(), ann, bob);
            ann.cranePlay(MACHINE);
            run(3, () -> crane(ann).phase() == Crane.Phase.AIM, ann, bob);
            // the claw over a plush, and Ann gone before she presses the button
            assertTrue(steer(new Aim(11, 0), false, wants, ann, bob), "over a plush in time");
            double u = crane(bob).clawU(), w = crane(bob).clawW();
            int annId = ann.myId();
            ann.close();
            run(3, () -> bob.person(annId) == null && crane(bob).phase() != Crane.Phase.AIM, bob);
            assertNotEquals(Crane.Phase.AIM, crane(bob).phase(), "dropped by itself, where it was");
            assertTrue(crane(bob).secondsLeft() > 0, "at once, not by the clock");
            assertEquals(u, crane(bob).clawU(), 0.02);
            assertEquals(w, crane(bob).clawW(), 0.02);
            assertEquals(annId, crane(bob).player(), "still her play");
            assertFalse(crane(bob).here());
            // nobody else steps up till it is over
            bob.sitDown(MACHINE);
            assertTrue(told(bob, "Someone's play is still on at Skill crane: watch, or wait for your turn.", 2, bob));
            assertFalse(bob.meNow().atTable);
            run(40, () -> over(bob), bob);
            after = crane(bob);
            assertEquals(0, after.player(), "free again");
            bob.sitDown(MACHINE);
            run(5, () -> crane(bob).player() == bob.myId(), bob);
            assertEquals(bob.myId(), crane(bob).player());
        } finally {
            ann.close();
        }
        // back in: the play paid for, and what it won hers
        Session again = join(server, "Ann");
        run(15, () -> in(again), again);
        boolean won = after.wins() == 1;
        assertEquals(tokens - Crane.PRICE, again.wallet().tokens());
        assertEquals(tickets + (won ? after.lastWon().tickets : 0), again.wallet().tickets());
        assertEquals(prizes + (won ? 1 : 0), again.wallet().prizes());
    }
}
