package com.larsons.game.mp;

import com.larsons.game.lobby.World;
import com.larsons.game.net.Server;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Players the program runs join a real lobby in the arcade room, and get about. */
@Timeout(60)
class BotTest {

    @Test
    void botsJoinTheArcadeAndWander() throws Exception {
        World room = RoomLayout.readOrFallback(Path.of("assets", "models", Assets.ROOM)).world;
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room)) {
            for (int i = 0; i < 3; i++) bots.add(new Bot("127.0.0.1", port, i, room, i * 0.4));
            long end = System.nanoTime() + 20_000_000_000L;
            long last = System.nanoTime();
            double walked = 0;
            double[][] seen = new double[3][];
            while (System.nanoTime() < end) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                List<Server.PlayerInfo> in = server.players();
                if (in.size() == 3) {
                    // how far they have gone from where they first stood
                    for (int i = 0; i < 3; i++) {
                        var st = bots.get(i).session() == null ? null : bots.get(i).session().meNow();
                        if (st == null) continue;
                        if (seen[i] == null) seen[i] = new double[]{st.x, st.z};
                        walked = Math.max(walked, Math.hypot(st.x - seen[i][0], st.z - seen[i][1]));
                    }
                    if (walked > 1.5) break;
                }
                Thread.sleep(8);
            }
            assertEquals(3, server.players().size(), "all three joined");
            assertTrue(walked > 1.5, "a bot walked " + walked + " m");
            for (Server.PlayerInfo p : server.players()) assertFalse(p.name().isBlank());
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    static int freePort() {
        java.util.Random r = new java.util.Random();
        for (int i = 0; i < 200; i++) {
            int p = 2000 + r.nextInt(7000);
            try (ServerSocket s = new ServerSocket(p); DatagramSocket d = new DatagramSocket(p)) {
                return p;
            } catch (java.io.IOException e) {
                // taken: another
            }
        }
        throw new IllegalStateException("no free port");
    }
}
