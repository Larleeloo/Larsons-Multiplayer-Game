package com.larsons.game.mp;

import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Wheel;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.hockey.Tactics;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.pinball.Playfield;
import com.larsons.game.shooter.Keys;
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
 * Players the program runs join a real lobby in the arcade room, get about, and play at the cabinets, the tables
 * (hold'em, roulette, blackjack), the slot machines, the air hockey table, the skill crane and the pinball tables.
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

    /** With a real player in the looter-shooter the bots come in after them and go where they go; they do not stay on alone. */
    @Test
    void botsPlayTheShooterWithARealPlayer() throws Exception {
        World room = RoomLayout.readOrFallback(Path.of("assets", "models", Assets.ROOM)).world;
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(), new Session.Credentials("Larson", "418293"))) {
            server.arena(true);
            for (int i = 0; i < 3; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            double[][] first = new double[3][];
            boolean asked = false, alone = false, left = false;
            double went = 0, runs = 0;
            long end = System.nanoTime() + 50_000_000_000L, last = System.nanoTime(), out = 0;
            while (System.nanoTime() < end && !left) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                me.update(dt, new PlayerInput());
                boolean here = bots.stream().allMatch(b -> b.session() != null && b.session().joined());
                if (!asked && here && me.joined() && me.arena() != null && me.arena().open()) {
                    // (nobody goes in as long as nobody real is there)
                    assertEquals(0, me.arena().count());
                    me.sitDown(Server.ARENA_CABINET);
                    asked = true;
                }
                if (me.play() != null) {
                    // (once they are all there: ten metres or so through the hall)
                    Keys k = new Keys();
                    k.yaw = (float) me.play().now().yaw;
                    if (first[0] != null && first[1] != null && first[2] != null && (runs += dt) < 2.5) k.ahead = 1;
                    me.play().update(dt, now / 1e9, k);
                }
                for (int i = 0; i < 3 && asked && out == 0; i++) {
                    var play = bots.get(i).session().play();
                    if (play == null || !play.started()) continue;
                    if (first[i] == null) first[i] = new double[]{play.now().x, play.now().z};
                    went = 100;
                    for (int j = 0; j < 3; j++) {
                        var p = bots.get(j).session().play();
                        went = Math.min(went, first[j] == null || p == null ? 0 : Math.hypot(p.now().x - first[j][0], p.now().z - first[j][1]));
                    }
                }
                if (out == 0 && went > 3) {
                    assertEquals(4, me.arena().count());
                    me.getUp();
                    out = now;
                }
                if (out != 0 && !me.inArena() && me.arena().count() > 0) alone = true;
                left = alone && me.arena().count() == 0;
                Thread.sleep(8);
            }
            assertTrue(out != 0, "the bots went " + went + " m in it, " + (me.arena() == null ? "?" : me.arena().count()) + " in there");
            assertTrue(left, "the bots stay in there with nobody real");
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    /**
     * The plain room with a blackjack table in it (beyond the spawns), its seven stools round its curve facing the
     * curve's centre, first base on the dealer's left.
     */
    private static World withBlackjack() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 6.4, 2.2, 1.4, 0, 0.9));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable("casino", "blackjack_1", "Blackjack table 1", 0, 0, 6.2, 2.5, 0));
        List<World.Seat> seats = new ArrayList<>();
        for (int k = 0; k < Blackjack.SEATS; k++) {
            double a = Math.toRadians(35 + 110.0 * k / 6), sx = Math.cos(a), sz = Math.sin(a);
            double lx = sx * 1.53, lz = -0.45 + sz * 1.53;
            seats.add(new World.Seat("blackjack_1", k, -lx, 0, 6.2 - lz, Math.atan2(-sx, -sz) + Math.PI));
        }
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), seats);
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

    @Test
    @Timeout(100)
    void botsTakeTheStoolsBesideARealPlayerAtBlackjackAndPlay() throws Exception {
        World room = withBlackjack();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        String table = "blackjack_1";
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            for (int i = 0; i < 2; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            boolean sat = false, bet = false, done = false;
            Protocol.BlackjackState played = null;
            // (at the latest the clock runs out: 30 s from the first bet, then the deal and the turns)
            long end = System.nanoTime() + 85_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && played == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                me.update(dt, new PlayerInput());
                if (!sat && me.joined() && me.wallet() != null && me.wallet().tokens() > 0) {
                    me.sitAtTable(table);
                    sat = true;
                }
                Session.Blackjack b = me.blackjack(table);
                Protocol.BlackjackState st = b == null ? null : b.state();
                Protocol.BlackjackSeat mine = st == null ? null : st.seatOf(me.myId());
                if (mine != null) {
                    Blackjack.Phase phase = Blackjack.Phase.values()[st.phase()];
                    if (!bet) {
                        me.blackjackBet(table, 2);
                        bet = true;
                    }
                    // ready once a bot has a bet down too: then the bots say Deal, and the cards come
                    boolean botsBet = st.seats().stream().anyMatch(x -> x.player() != me.myId() && x.bet() > 0);
                    if (!done && botsBet) {
                        me.blackjackDone(table, true);
                        done = true;
                    }
                    if (phase == Blackjack.Phase.INSURANCE && mine.in() && !mine.has(Protocol.BJS_ANSWERED)) {
                        me.blackjackInsure(table, false);
                    }
                    if (phase == Blackjack.Phase.PLAYING && st.actor() == mine.index()
                            && st.actorHand() < mine.hands().size()) {
                        me.blackjackMove(table, Protocol.BJ_STAND, st.actorHand(),
                                mine.hands().get(st.actorHand()).size());
                    }
                    if (phase == Blackjack.Phase.RESULTS) played = st;
                }
                Thread.sleep(8);
            }
            assertNotNull(played, "a round with the bots");
            int dealtIn = 0;
            for (Protocol.BlackjackSeat x : played.seats()) {
                if (x.player() == me.myId()) {
                    assertEquals(2, x.hands().get(0).bet());
                    continue;
                }
                String name = me.person(x.player()) == null ? "" : me.person(x.player()).name;
                assertTrue(bots.stream().anyMatch(b -> b.name().equals(name)), "a bot sat down: " + name);
                for (Protocol.BlackjackHand h : x.hands()) {
                    assertTrue(h.size() >= 2);
                    assertTrue(h.bet() >= played.least() && h.bet() <= played.most() * 2);
                    assertNotEquals(Blackjack.PENDING, h.result(), "played out");
                }
                if (x.in()) dealtIn++;
            }
            assertTrue(dealtIn >= 1, "a bot was dealt in");
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    @Test
    void aBotPlaysItsBlackjackHandsByTheBook() {
        Protocol.BlackjackState st = new Protocol.BlackjackState("blackjack_1", "Blackjack table 1", 1, 100,
                Blackjack.Phase.PLAYING.ordinal(), 40, 45, 3, 300, 312, false,
                new int[]{Cards.parse("6h"), Cards.HIDDEN}, 0, 0, 0, List.of(), "");
        Protocol.BlackjackHand eights = new Protocol.BlackjackHand(10, 0, Blackjack.PENDING, 0, Cards.parseAll("8s 8d"));
        Protocol.BlackjackHand eleven = new Protocol.BlackjackHand(10, 0, Blackjack.PENDING, 0, Cards.parseAll("6s 5d"));
        Protocol.BlackjackHand twelve = new Protocol.BlackjackHand(10, 0, Blackjack.PENDING, 0, Cards.parseAll("Ts 2d"));
        Protocol.BlackjackSeat rich = new Protocol.BlackjackSeat(0, 3, 0, 500, 0, 10, 0, 0, 2, 0, List.of(eights));
        Protocol.BlackjackSeat poor = new Protocol.BlackjackSeat(0, 3, 0, 4, 0, 10, 0, 0, 2, 0, List.of(eights));
        assertEquals(Protocol.BJ_SPLIT, Bot.blackjackMove(st, rich, eights));
        // (too few tokens to split or double: the book's next best, by the total)
        assertEquals(Protocol.BJ_STAND, Bot.blackjackMove(st, poor, eights));
        assertEquals(Protocol.BJ_DOUBLE, Bot.blackjackMove(st, rich, eleven));
        assertEquals(Protocol.BJ_HIT, Bot.blackjackMove(st, poor, eleven));
        assertEquals(Protocol.BJ_STAND, Bot.blackjackMove(st, rich, twelve));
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

    /** The plain room with an air hockey table in it (lengthwise along x, beyond the spawns), its ends marked. */
    private static World withHockey() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        boxes.add(World.Box.of(0, 7.0, 2 * (Rink.L + 0.06), 2 * (Rink.W + 0.06), 0, 0.86));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable(Table.KIND, "air_hockey", "Air hockey", 0, 0.8, 7.0, 1.85, Math.toRadians(90)));
        List<World.Seat> ends = List.of(new World.Seat("air_hockey", 0, -1.42, 0, 7.0, Math.toRadians(90)),
                new World.Seat("air_hockey", 1, 1.42, 0, 7.0, Math.toRadians(270)));
        List<World.Spawn> spawns = new ArrayList<>();
        for (int i = 0; i < 4; i++) spawns.add(new World.Spawn(-1.8 + 1.2 * i, 0, 4.6, 0));
        return new World(boxes, spawns, use, f.rooms(), List.of(), ends);
    }

    @Test
    @Timeout(90)
    void aBotTakesTheOtherEndOfTheAirHockeyTableAndPlays() throws Exception {
        World room = withHockey();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            Table t = Table.of(room).get(0);
            for (int i = 0; i < 2; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            boolean sat = false, ready = false, left = false, another = false;
            int myEnd = -1;
            double[] moved = {Double.MAX_VALUE, -Double.MAX_VALUE};
            Protocol.MatchState played = null;
            Rink gone = null;
            Tactics mine = new Tactics(3, 0.6);
            long end = System.nanoTime() + 75_000_000_000L, last = System.nanoTime(), playing = 0;
            while (System.nanoTime() < end && gone == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                Rink r = me.rinkFrames(0).isEmpty() ? null : me.rinkFrames(0).peekLast().rink();
                PlayerInput in = new PlayerInput();
                if (myEnd >= 0 && r != null && !left) {
                    // the player plays too (the bots' own way, as a real player would move the mouse)
                    double[] aim = mine.aim(r, myEnd, dt);
                    in.buttons |= PlayerInput.AIM;
                    in.aimU = Rink.toMm(aim[0]);
                    in.aimV = Rink.toMm(aim[1]);
                }
                me.update(dt, in);
                if (!sat && me.joined() && me.wallet() != null && me.wallet().tokens() > 0
                        && !me.rinkFrames(0).isEmpty()) {
                    me.sitDown("air_hockey");
                    sat = true;
                }
                if (myEnd < 0 && me.meNow() != null && me.meNow().atTable) myEnd = t.nearer(me.meNow().x, me.meNow().z);
                Session.Cabinet c = me.cabinet("air_hockey");
                if (!ready && !another && myEnd >= 0 && r != null && r.here(1 - myEnd) && c != null) {
                    // a bot came over to the other end: a game with it, once it has put a wager down. (One time in
                    // five a bot plays for nothing: then the player steps back, it goes, and they wait for another.)
                    for (Protocol.Seat s : c.state().seats()) {
                        if (s.id() == me.myId() || !s.ready()) continue;
                        if (s.wager() > 0) {
                            me.ready(true);
                            ready = true;
                        } else {
                            me.getUp();
                            another = true;
                        }
                    }
                }
                if (another && r != null && !r.here(0) && !r.here(1)) {
                    another = sat = false;
                    myEnd = -1;
                }
                if (c != null && c.state().phase() == Match.Phase.PLAYING.ordinal() && r != null) {
                    if (played == null) {
                        played = c.state();
                        playing = now;
                    }
                    // the bot's mallet going its way about its half
                    moved[0] = Math.min(moved[0], r.malletU(1 - myEnd));
                    moved[1] = Math.max(moved[1], r.malletU(1 - myEnd));
                    if (!left && now - playing > 9_000_000_000L) {
                        me.getUp();      // and the real player steps back: the bot is done there too
                        left = true;
                    }
                }
                if (left && r != null && !r.here(1 - myEnd) && !r.here(myEnd)) gone = r;
                Thread.sleep(8);
            }
            assertTrue(myEnd >= 0, "the player took an end");
            assertNotNull(played, "a game with a bot at the other end");
            for (Protocol.Seat s : played.seats()) {
                if (s.id() == me.myId()) continue;
                String name = me.person(s.id()) == null ? "" : me.person(s.id()).name;
                assertTrue(bots.stream().anyMatch(b -> b.name().equals(name)), "a bot took the end: " + name);
                assertTrue(s.wager() > 0, "and wagered on it");
            }
            assertTrue(moved[1] - moved[0] > 0.1, "the bot played: its mallet went " + (moved[1] - moved[0]) + " m");
            assertTrue(moved[0] * Rink.side(1 - myEnd) > 0 && moved[1] * Rink.side(1 - myEnd) > 0, "in its own half");
            assertNotNull(gone, "the bot stepped back once the real player had");
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    /** The plain room with a claw machine in it (beyond the cabinets' end of the room, away from the spawns). */
    private static World withClaw() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        // (its player stands on its +z side, facing -z: the spawns' way)
        boxes.add(World.Box.of(-9, -5.0 - (0.5 - 0.64) / 2, 1.2, 1.14, 0, 2.25));
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.add(new World.Usable(Machine.KIND, "claw", "Skill crane", -9, 0.92, -5.0, 1.7, Math.PI));
        List<World.Seat> stand = List.of(new World.Seat("claw", 0, -9, 0, -4.05, Math.PI));
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), stand);
    }

    @Test
    @Timeout(150)
    void botsHaveAGoAtTheClawMachineAndWatchARealPlayersPlay() throws Exception {
        World room = withClaw();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            Machine m = Machine.of(room).get(0);
            for (int i = 0; i < 3; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            int botPlayed = 0;
            double steered = 0;
            boolean dropped = false, over = false, up = false;
            String watcher = null;
            java.util.Map<Integer, Double> near = new java.util.HashMap<>();
            long end = System.nanoTime() + 135_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && watcher == null) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                for (Bot b : bots) b.update(dt);
                PlayerInput in = new PlayerInput();
                Crane c = me.craneFrames(0).isEmpty() ? null : me.craneFrames(0).peekLast().crane();
                PlayerState st = me.meNow();
                // nobody real near it: a bot has a go, the claw steered over the pit and dropped
                if (c != null && !over && c.player() != 0 && c.player() != me.myId()) {
                    botPlayed = c.player();
                    if (c.phase() == Crane.Phase.AIM) {
                        steered = Math.max(steered, Math.hypot(c.clawU() - Crane.HOME_U, c.clawW() - Crane.HOME_W));
                    }
                    if (c.busy() && c.phase() != Crane.Phase.AIM) dropped = true;
                    if (dropped && !c.busy()) over = true;
                }
                // that play over, the player walks up, and steps up once the bot has given way
                if (over && !up && st != null && c != null) {
                    double dx = m.stand().x() - st.x, dz = m.stand().z() - st.z;
                    if (Math.hypot(dx, dz) > 1.2) {
                        in.yaw = (float) Math.atan2(dx, dz);
                        in.moveZ = 1;
                    } else if (c.player() == 0) {
                        me.sitDown("claw");
                        up = true;
                    }
                }
                // at the controls: a bot comes over to watch, and stays beside them (not the one that gave way)
                if (up && c != null && c.player() == me.myId()) {
                    for (var e : me.others().entrySet()) {
                        PlayerState o = e.getValue();
                        boolean by = !o.atTable && Math.hypot(o.x - m.stand().x(), o.z - m.stand().z()) < 2.0;
                        double t = by ? near.merge(e.getKey(), dt, Double::sum) : 0;
                        if (!by) near.remove(e.getKey());
                        if (t > 3 && e.getKey() != botPlayed && me.person(e.getKey()) != null) {
                            watcher = me.person(e.getKey()).name;
                        }
                    }
                }
                me.update(dt, in);
                Thread.sleep(8);
            }
            String played = me.person(botPlayed) == null ? "" : me.person(botPlayed).name;
            assertTrue(bots.stream().anyMatch(b -> b.name().equals(played)), "a bot had a go: " + played);
            assertTrue(steered > 0.05, "steering the claw: " + steered + " m from home");
            assertTrue(dropped && over, "and dropping it, the play over");
            assertTrue(up, "the player stepped up once the bot had given way");
            String saw = watcher;
            assertTrue(bots.stream().anyMatch(b -> b.name().equals(saw)), "a bot came over to watch: " + saw);
        } finally {
            for (Bot b : bots) b.close();
        }
    }

    /**
     * The plain room with three pinball tables in it, beyond the cabinets' ends of the room (each facing -z, its
     * player on its +z side): two side by side at one end, the third far off at the other.
     */
    private static World withPinball() {
        World f = World.fallback();
        List<World.Box> boxes = new ArrayList<>(f.boxes());
        List<World.Usable> use = new ArrayList<>(f.usables());
        List<World.Seat> stand = new ArrayList<>();
        String[] names = {"Neon Nights", "Star Voyager", "Hot Rod"};
        double[] xs = {-11, -9.5, 10};
        for (int i = 0; i < 3; i++) {
            String id = "pinball_" + (i + 1);
            boxes.add(World.Box.of(xs[i], -5.6, 0.72, 1.4, 0, 1.9));
            use.add(new World.Usable(PinballTable.KIND, id, names[i], xs[i], 0.88, -5.0, 1.0, Math.PI));
            stand.add(new World.Seat(id, 0, xs[i], 0, -4.58, Math.PI));
        }
        return new World(boxes, f.spawns(), use, f.rooms(), List.of(), stand);
    }

    @Test
    @Timeout(150)
    void botsPlayPinballAndWatchARealPlayersGame() throws Exception {
        World room = withPinball();
        int port = freePort();
        List<Bot> bots = new ArrayList<>();
        try (Server server = Server.start(new Server.Config(port, "Bot Test", "Hi", 16, 60), room);
             Session me = Session.join("127.0.0.1", port, Appearance.defaults(),
                     new Session.Credentials("Larson", "418293"))) {
            List<PinballTable> tables = PinballTable.of(room);
            PinballTable mine = tables.get(2);
            // (up to two of them watch the player at a time, for up to a minute: the other three have the time to play)
            for (int i = 0; i < 5; i++) bots.add(new Bot("127.0.0.1", port, i, room, 0.2 + i * 0.3, server::botPin));
            int botPlayed = 0;
            boolean launched = false, flipped = false, up = false, asked = false;
            String watcher = null;
            java.util.Map<Integer, Double> near = new java.util.HashMap<>();
            long end = System.nanoTime() + 135_000_000_000L, last = System.nanoTime();
            while (System.nanoTime() < end && !(launched && flipped && watcher != null)) {
                long now = System.nanoTime();
                double dt = (now - last) / 1e9;
                last = now;
                // (they come once the player is at the far table, so that none of them has taken it)
                if (up) for (Bot b : bots) b.update(dt);
                PlayerInput in = new PlayerInput();
                PlayerState st = me.meNow();
                // the two tables far from the player: a bot has a game at one, the ball launched and flipped at
                for (PinballTable t : tables.subList(0, 2)) {
                    Session.PinballFrame f = me.pinballFrames(t.number()).peekLast();
                    Pinball p = f == null ? null : f.pinball();
                    if (p == null || p.player() == 0 || p.player() == me.myId() || !p.busy()) continue;
                    botPlayed = p.player();
                    for (int i = 0; i < Pinball.MOST_BALLS; i++) {
                        launched |= p.ballOn(i) && !p.ballHeld(i) && p.ballU(i) < Playfield.RIGHT;
                    }
                    flipped |= p.flipperHeld(0) || p.flipperHeld(1);
                }
                // the player walks over to the far table, steps up to it and starts a game
                Session.PinballFrame f = me.pinballFrames(mine.number()).peekLast();
                Pinball p = f == null ? null : f.pinball();
                if (!up && st != null && p != null) {
                    double dx = mine.stand().x() - st.x, dz = mine.stand().z() - st.z;
                    if (Math.hypot(dx, dz) > 1.2) {
                        in.yaw = (float) Math.atan2(dx, dz);
                        in.moveZ = 1;
                    } else if (p.player() == 0) {
                        me.sitDown(mine.id());
                        up = true;
                    }
                }
                if (up && p != null && p.player() == me.myId() && !asked) {
                    me.pinballPlay(mine.id());
                    asked = true;
                }
                // their game on: a bot comes over to watch it, over their shoulder, and stays
                if (p != null && p.player() == me.myId() && p.busy()) {
                    for (var e : me.others().entrySet()) {
                        PlayerState o = e.getValue();
                        boolean by = !o.atTable && Math.hypot(o.x - mine.stand().x(), o.z - mine.stand().z()) < 2.0;
                        double t = by ? near.merge(e.getKey(), dt, Double::sum) : 0;
                        if (!by) near.remove(e.getKey());
                        if (t > 3 && me.person(e.getKey()) != null) watcher = me.person(e.getKey()).name;
                    }
                }
                me.update(dt, in);
                Thread.sleep(8);
            }
            String played = me.person(botPlayed) == null ? "" : me.person(botPlayed).name;
            assertTrue(bots.stream().anyMatch(b -> b.name().equals(played)), "a bot had a game: " + played);
            assertTrue(launched, "the bot launched the ball");
            assertTrue(flipped, "and worked the flippers");
            assertTrue(up && asked, "the player stepped up to the far table and started a game");
            String saw = watcher;
            assertTrue(bots.stream().anyMatch(b -> b.name().equals(saw)), "a bot came over to watch: " + saw);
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
