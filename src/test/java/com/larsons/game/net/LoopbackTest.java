package com.larsons.game.net;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** A host and players on this computer, over real sockets. */
@Timeout(60)
class LoopbackTest {

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    static int freePort() {
        Random r = new Random();
        for (int i = 0; i < 200; i++) {
            int p = 2000 + r.nextInt(7000);
            try (ServerSocket s = new ServerSocket(p); java.net.DatagramSocket d = new java.net.DatagramSocket(p)) {
                return p;
            } catch (IOException e) {
                // taken: another
            }
        }
        throw new IllegalStateException("no free port");
    }

    private Server host(int maxPlayers) throws IOException {
        Server s = Server.start(new Server.Config(freePort(), "Test Arcade", "Welcome in!", maxPlayers, 60),
                World.fallback());
        open.add(s);
        return s;
    }

    /** Joining as {@code name}: signing in to that account by itself (made the first time). */
    private Session join(Server s, String name) {
        Session j = Session.join("127.0.0.1", s.port(), Appearance.defaults(),
                new Session.Credentials(name, AccountsTest.PIN));
        open.add(j);
        return j;
    }

    /** Run the sessions' frames (120 a second) until {@code done}, or fail after {@code seconds}. */
    static void run(double seconds, BooleanSupplier done, Session... sessions) {
        run(seconds, done, null, sessions);
    }

    static void run(double seconds, BooleanSupplier done, PlayerInput[] wants, Session... sessions) {
        long end = System.nanoTime() + (long) (seconds * 1e9);
        long last = System.nanoTime();
        while (System.nanoTime() < end) {
            long now = System.nanoTime();
            double dt = (now - last) / 1e9;
            last = now;
            for (int i = 0; i < sessions.length; i++) {
                sessions[i].update(dt, wants == null ? new PlayerInput() : wants[i]);
            }
            if (done != null && done.getAsBoolean()) return;
            try {
                Thread.sleep(8);
            } catch (InterruptedException e) {
                throw new RuntimeException(e);
            }
        }
        if (done != null) {
            StringBuilder why = new StringBuilder("timed out");
            for (Session s : sessions) {
                why.append("\n  ").append(s.status()).append(" joined=").append(s.joined()).append(" ended=")
                        .append(s.ended()).append(" id=").append(s.myId()).append(" world=").append(s.world() != null)
                        .append(" udp=").append(s.client().udp()).append(" snapshots=").append(s.client().snapshots());
            }
            fail(why.toString());
        }
    }

    @Test
    void twoPlayersSeeEachOtherMoveChatAndChangeClothes() throws Exception {
        Server server = host(16);
        Session ann = join(server, "Ann"), ben = join(server, "Ben");
        run(5, () -> ann.joined() && ben.joined() && ben.person(ann.myId()) != null
                && ann.person(ben.myId()) != null, ann, ben);
        assertNotEquals(ann.myId(), ben.myId());
        assertEquals("Test Arcade", ann.welcome().serverName());
        assertEquals(World.fallback().boxes().size(), ann.world().boxes().size());

        // UDP gets through on this computer
        run(5, () -> ann.client().udp() && ben.client().udp(), ann, ben);

        // Ann runs forward for a second while Ben stands
        PlayerState startAnn = new PlayerState(ann.meNow());
        PlayerInput run = new PlayerInput();
        run.moveZ = 1;
        run.yaw = (float) Math.PI;          // the spawns face -Z
        PlayerInput[] wants = {run, new PlayerInput()};
        run(1.0, null, wants, ann, ben);
        wants[0] = new PlayerInput();
        wants[0].yaw = (float) Math.PI;
        run(0.6, null, wants, ann, ben);
        double ranZ = ann.meNow().z - startAnn.z;
        assertTrue(ranZ < -3, "Ann ran " + ranZ);

        // Ben sees Ann where Ann is, and the host agrees exactly with Ann's own prediction
        PlayerState seen = ben.others().get(ann.myId());
        assertNotNull(seen);
        assertEquals(ann.meNow().x, seen.x, 0.01);
        assertEquals(ann.meNow().z, seen.z, 0.01);
        assertEquals(0, ann.predictor().corrections(), "the host and Ann disagreed");

        // chat
        ann.say("Hello, Ben!");
        run(3, () -> ben.chat().stream().anyMatch(l -> l.from() == ann.myId() && l.text().equals("Hello, Ben!")),
                ann, ben);
        assertTrue(ben.chat().stream().anyMatch(l -> l.from() == Protocol.FROM_HOST && l.text().contains("joined")));

        // a change of clothes
        ann.wear(Appearance.defaults().with("hair", "ponytail").withColor("shirt", 0xff8800));
        run(3, () -> "ponytail".equals(ben.person(ann.myId()).look.get("hair")), ann, ben);
        assertEquals(0xff8800, ben.person(ann.myId()).look.color("shirt", 0));

        // the host's own list
        run(1, () -> server.players().size() == 2, ann, ben);
        assertTrue(server.players().stream().allMatch(Server.PlayerInfo::udp));

        // Ann leaves
        int annId = ann.myId();
        ann.close();
        run(3, () -> ben.person(annId) == null, ben);
        run(1, () -> !ben.others().containsKey(annId), ben);
        // the host's line comes in its own message, maybe a frame after the one that took Ann away
        run(2, () -> ben.chat().stream().anyMatch(l -> l.text().equals("Ann left.")), ben);
    }

    @Test
    void aFullLobbySaysSo() throws Exception {
        Server server = host(1);
        Session a = join(server, "First");
        run(5, a::joined, a);
        Session b = join(server, "Second");
        run(5, () -> b.ended() != null, a, b);
        assertTrue(b.refused());
        assertTrue(b.ended().contains("full"), b.ended());
    }

    @Test
    void theHostAsksEachPlayerToSignIn() throws Exception {
        Server server = host(16);
        Session s = Session.join("127.0.0.1", server.port(), "Newcomer", Appearance.defaults());
        open.add(s);
        run(5, s::waitingForSignIn, s);
        assertEquals("Test Arcade", s.signInPrompt().lobby());
        assertEquals(com.larsons.game.GameVersion.NUMBER, s.signInPrompt().version());
        assertEquals(Protocol.SIGN_IN_TRIES, s.signInPrompt().triesLeft());
        assertFalse(s.joined());
        assertTrue(server.players().isEmpty(), "nobody is in before signing in");
        s.createAccount("Newcomer", AccountsTest.PIN);
        run(5, s::joined, s);
        assertEquals("Newcomer", s.account());
    }

    @Test
    void anotherVersionIsTurnedAwayKindly() throws Exception {
        Server server = host(16);
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            OutputStream out = s.getOutputStream();
            out.write(new Protocol.Hello(Protocol.MAGIC, Protocol.VERSION + 1, "Future", "", "9.9").encode());
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            int n = in.readUnsignedShort();
            assertEquals(Protocol.S_REJECT, in.readUnsignedByte());
            byte[] body = new byte[n - 1];
            in.readFully(body);
            String why = new Wire.Reader(body).str(Protocol.MAX_TEXT);
            assertTrue(why.contains("version"), why);
        }
    }

    @Test
    void nobodyHostingIsExplained() {
        int port = freePort();
        Session s = Session.join("127.0.0.1", port, "Lonely", Appearance.defaults());
        open.add(s);
        run(8, () -> s.ended() != null, s);
        assertTrue(s.ended().contains("Nobody is hosting"), s.ended());
    }

    @Test
    void closingTheLobbyTellsEveryone() throws Exception {
        Server server = host(16);
        Session a = join(server, "Stay");
        run(5, a::joined, a);
        server.close();
        run(5, () -> a.ended() != null, a);
        assertEquals("The host closed the lobby.", a.ended());
        assertFalse(server.running());
    }

    @Test
    void kickedPlayersAreToldWhy() throws Exception {
        Server server = host(16);
        Session a = join(server, "Noisy");
        run(5, a::joined, a);
        server.kick(a.myId(), "too loud");
        run(5, () -> a.ended() != null, a);
        assertTrue(a.refused());
        assertTrue(a.ended().contains("too loud"), a.ended());
    }
}
