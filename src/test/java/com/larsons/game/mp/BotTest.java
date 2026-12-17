package com.larsons.game.mp;

import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Wheel;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Match;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Players the program runs join a real lobby in the arcade room, get about, and play at the cabinets, the tables and
 * the slot machines.
 */
@Timeout(60)
class BotTest {

    @Test
    void botsJoinTheArcadeAndWander() throws Exception {
        World room = RoomLayout.readOrFallback(Path.of("assets", "models", Assets.ROOM)).world;
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room)) {
            for (int i = 0; i < 3; i++) bots.add(new Bot("127.0.0.1", port, i, room, i * 0.4, server::botPin));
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

    @Test
    void botsSitDownWhereARealPlayerPlaysAndWager() throws Exception {
        World room = RoomLayout.readOrFallback(Path.of("assets", "models", Assets.ROOM)).world;
        World.Usable cabinet = room.usables().stream().filter(u -> "cabinet".equals(u.kind())).findFirst().orElseThrow();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            for (int i = 0; i < 3; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            boolean sat = false, ready = false;
            long before = 0;
            Session.Cabinet played = null;
            long end = System.nanoTime() + 45_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && played == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                me.update(dt, new PlayerInput());
                if (!sat && me.joined() && me.wallet() != null && me.wallet().tokens() > 0) {
                    me.sitDown(cabinet.id());
                    sat = true;
                }
                Session.Cabinet c = me.cabinet(cabinet.id());
                if (!ready && c != null && c.seat(me.myId()) != null && c.state().seats().size() >= 2) {
                    // a bot came over: a wager of five, and ready
                    before = me.wallet().tokens();
                    me.wager(5);
                    me.ready(true);
                    ready = true;
                }
                if (c != null && c.state().phase() == Match.Phase.RESULTS.ordinal() && c.state().players() >= 2) {
                    played = c;
                }
                Thread.sleep(8);
            }
            assertNotNull(played, "a round with the bots was played");
            Protocol.Seat mine = played.seat(me.myId());
            assertNotNull(mine);
            assertEquals(5, mine.staked());
            assertTrue(mine.place() >= 1, "placed");
            for (Protocol.Seat s : played.state().seats()) {
                if (s.id() == me.myId()) continue;
                String name = me.person(s.id()) == null ? "" : me.person(s.id()).name;
                assertTrue(bots.stream().anyMatch(b -> b.name().equals(name)), "a bot sat down: " + name);
            }
            // what came back is what the table says for the place
            long expected = before - 5 + mine.tokens();
            long stop = System.nanoTime() + 3_000_000_000L;
            while (System.nanoTime() < stop && me.wallet().tokens() != expected) {
                me.update(0.008, new PlayerInput());
                Thread.sleep(8);
            }
            assertEquals(expected, me.wallet().tokens());
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    /** The plain room with a roulette table in it (beyond the spawns) and its five stools along the near side. */
    private static World withWheel() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.2, 3.3, 1.3, 0, 0.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", "roulette_1", "Roulette table 1", 0, 0, 6.2, 2.6, Math.PI));
        List<World.Seat> seats = new ArrayList<>();
        for (int i = 0; i < Roulette.SEATS; i++) seats.add(new World.Seat("roulette_1", i, 1.2 - 0.6 * i, 0, 5.1, 0));
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    @Test
    @Timeout(100)
    void botsTakeTheStoolsBesideARealPlayerAtRouletteAndBet() throws Exception {
        World room = withWheel();
        int port = freePort();
        int red = Wheel.FIRST_OUTSIDE + 8;
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            for (int i = 0; i < 2; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            boolean sat = false, bet = false, done = false;
            Protocol.WheelState spun = null;
            // (at the latest the clock runs out: 45 s from the first chip, then the spin)
            long end = System.nanoTime() + 80_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && spun == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                me.update(dt, new PlayerInput());
                if (!sat && me.joined() && me.wallet() != null && me.wallet().tokens() > 0) {
                    me.sitAtTable("roulette_1");
                    sat = true;
                }
                Session.Wheel w = me.wheel("roulette_1");
                Protocol.WheelState st = w == null ? null : w.state();
                if (st != null && st.seatOf(me.myId()) != null) {
                    if (!bet) {
                        me.wheelBet("roulette_1", red, 2);
                        bet = true;
                    }
                    // done once a bot has chips down too: then the bots are done, and the ball is spun
                    boolean botsBet = st.seats().stream().anyMatch(s -> s.player() != me.myId() && !s.bets().isEmpty());
                    if (!done && botsBet) {
                        me.wheelDone("roulette_1", true);
                        done = true;
                    }
                }
                if (st != null && st.phase() == Roulette.Phase.RESULTS.ordinal()) spun = st;
                Thread.sleep(8);
            }
            assertNotNull(spun, "a spin with the bots");
            int bettors = 0;
            for (Protocol.WheelSeat s : spun.seats()) {
                if (s.player() == me.myId()) {
                    assertEquals(2, s.staked());
                    continue;
                }
                String name = me.person(s.player()) == null ? "" : me.person(s.player()).name;
                assertTrue(bots.stream().anyMatch(b -> b.name().equals(name)), "a bot sat down: " + name);
                for (Protocol.WheelBet b : s.bets()) {
                    assertNotNull(Wheel.spot(b.spot()));
                    assertTrue(b.amount() >= spun.least() && b.amount() <= spun.most());
                }
                if (!s.bets().isEmpty()) bettors++;
            }
            assertTrue(bettors >= 1, "a bot bet");
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    /**
     * The plain room with a row of three slot machines in it (beyond the spawns), as the casino has them: each used
     * from 0.95 m in front of it, its stool 0.77 m out, the next machine 0.64 m along.
     */
    private static World withSlots() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        List<World.Usable> use = new ArrayList<>(f.usables());
        List<World.Seat> seats = new ArrayList<>();
        String[] themes = {"777", "Jackpot", "Diamonds"};
        for (int i = 0; i < themes.length; i++) {
            double x = -0.64 + 0.64 * i;
            String id = "slots_0" + (i + 1);
            boxes.add(World.Box.of(x, 7.0, 0.56, 0.5, 0, 2.0));
            use.add(new World.Usable("casino", id, "Slot machine " + (i + 1) + " (" + themes[i] + ")", x, 0, 6.05,
                    0.75, 0));
            seats.add(new World.Seat(id, 0, x, 0, 6.23, 0));
        }
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
    }

    @Test
    @Timeout(100)
    void botsPlayTheSlotMachinesBesideARealPlayer() throws Exception {
        World room = withSlots();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            for (int i = 0; i < 2; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            boolean sat = false;
            Protocol.SlotState played = null;
            long end = System.nanoTime() + 80_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && played == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                me.update(dt, new PlayerInput());
                if (!sat && me.joined() && me.wallet() != null && me.wallet().tokens() > 0
                        && me.slot("slots_02") != null) {
                    me.sitAtTable("slots_02");
                    sat = true;
                }
                // a bot on the stool beside the player's machine, its reels pulled at least once
                for (String id : List.of("slots_01", "slots_03")) {
                    Session.Slot m = me.slot(id);
                    if (m != null && m.state().player() != 0 && m.state().played() >= 1) played = m.state();
                }
                Thread.sleep(8);
            }
            assertEquals(me.myId(), me.slot("slots_02").state().player(), "the player sat at the middle machine");
            assertNotNull(played, "a bot played beside the player");
            Session.Person who = me.person(played.player());
            String name = who == null ? "" : who.name;
            assertTrue(bots.stream().anyMatch(b -> b.name().equals(name)), "a bot sat down: " + name);
            assertTrue(played.lineBet() >= played.least() && played.lineBet() <= played.most(),
                    "a line bet within its limits: " + played.lineBet());
            assertTrue(played.lines() >= 1 && played.lines() <= Reels.LINES, played.lines() + " lines");
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    @Test
    void aBotsBetIsAlwaysOneOnTheLayout() {
        java.util.SplittableRandom r = new java.util.SplittableRandom(9);
        int outside = 0;
        for (int i = 0; i < 2000; i++) {
            int spot = Bot.pickBet(r);
            assertNotNull(Wheel.spot(spot), "spot " + spot);
            if (spot >= Wheel.FIRST_OUTSIDE) outside++;
        }
        assertTrue(outside > 1200 && outside < 1700, "mostly the outside bets: " + outside);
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
