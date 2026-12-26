package com.larsons.game.net;

import com.larsons.game.account.Vault;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.World;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Keys;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Stash;
import com.larsons.game.shooter.Trail;
import com.larsons.game.shooter.Wits;
import com.larsons.game.tokens.Match;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The looter-shooter's room on a real host over real sockets: opened by the host at cabinet 3 (which plays what all the
 * cabinets play until then), gone into and out of, everyone in it seen by the others, over UDP and without it.
 */
@Timeout(150)
class ArenaRoomTest {

    private static final String CABINET = Server.ARENA_CABINET;

    private final List<AutoCloseable> open = new ArrayList<>();

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    private Server host(int port) throws IOException {
        return host(port, 16, Vault.inMemory());
    }

    private Server host(int port, int most, Vault vault) throws IOException {
        World f = World.fallback();
        List<World.Usable> use = new ArrayList<>(f.usables());
        use.removeIf(u -> CABINET.equals(u.id()));
        use.add(new World.Usable("cabinet", CABINET, "Arcade cabinet 3", 0, 0, 2, 5, 0));
        Server s = Server.start(new Server.Config(port, "Arena Test", "", most, 60),
                new World(f.boxes(), f.spawns(), use, f.rooms(), List.of()), vault);
        open.add(s);
        return s;
    }

    private Session join(Server s, String name) {
        return join(s, name, "418293");
    }

    private Session join(Server s, String name, String pin) {
        Session j = Session.join("127.0.0.1", s.port(), Appearance.defaults(), new Session.Credentials(name, pin));
        open.add(j);
        return j;
    }

    private long last = System.nanoTime();

    /** Play on for {@code seconds} (or until {@code done}): each in the room runs on ahead, turning slowly. */
    private void play(double seconds, BooleanSupplier done, Session... all) {
        last = System.nanoTime();
        double from = last / 1e9;
        run(done == null ? seconds + 10 : seconds, () -> {
            long now = System.nanoTime();
            double dt = (now - last) / 1e9;
            last = now;
            Keys k = new Keys();
            k.ahead = 1;
            k.yaw = (float) ((now / 1e9 - from) * 0.7);
            for (Session s : all) if (s.play() != null) s.play().update(dt, now / 1e9, k);
            return done == null ? now / 1e9 - from > seconds : done.getAsBoolean();
        }, all);
    }

    private void visit(Server server, boolean udp) {
        Session ann = join(server, "Ann"), bob = join(server, "Bob"), cat = join(server, "Cat");
        Session[] all = {ann, bob, cat};
        run(15, () -> ann.joined() && bob.joined() && cat.joined() && ann.arena() != null, all);
        assertFalse(ann.arena().open(), "the room is open before the host opened it");
        // until it is open the cabinet plays what the others do
        ann.sitDown(CABINET);
        run(5, () -> ann.myCabinet() != null, all);
        assertNotNull(ann.myCabinet());

        server.arena(true);
        run(30, () -> ann.arena().open() && cat.arena().open(), all);
        assertTrue(ann.arena().open(), "it did not open");
        assertFalse(cat.arena().challenge());
        server.arenaChallenge(true);
        run(5, () -> ann.arena().challenge() && cat.arena().challenge(), all);
        assertTrue(ann.arena().challenge() && cat.arena().challenge(), "nobody was told that it is a challenge now");
        server.arenaChallenge(false);
        run(3, () -> ann.myCabinet() == null, all);
        assertNull(ann.myCabinet(), "still at the cabinet's old game");
        assertFalse(ann.inArena());

        ann.sitDown(CABINET);
        bob.sitDown(CABINET);
        play(30, () -> ann.play() != null && ann.play().started() && bob.play() != null && bob.play().started(), all);
        assertTrue(ann.inArena() && bob.inArena() && !cat.inArena());
        assertEquals(2, cat.arena().count());
        Play a = ann.play(), b = bob.play();
        assertNotNull(a);
        assertEquals("Bob", ann.inPlace(b.number).name);
        double x = a.now().x, z = a.now().z;
        play(3, null, all);
        assertTrue(Math.hypot(a.now().x - x, a.now().z - z) > 2, "Ann did not get anywhere");
        assertTrue(a.packets() > 60, a.packets() + " packets");
        if (udp) assertTrue(server.udpBytesOut() > 40_000);
        Trail.Spot spot = new Trail.Spot();
        assertTrue(b.player(a.number, spot), "Bob does not see Ann");
        assertEquals(a.now().x, spot.x, 1.5);
        assertEquals(a.now().z, spot.z, 1.5);
        assertTrue(a.worst() < 0.3, "Ann was put right by " + a.worst() + " m");
        double[] load = server.arenaLoad();
        assertTrue(load[0] < 8 && load[2] == 2, load[0] + " ms a tick");

        // out again, and about in the lobby as before
        ann.getUp();
        play(5, () -> !ann.inArena() && ann.play() == null && !b.player(a.number, spot), all);
        assertNull(ann.play());
        assertFalse(b.player(a.number, spot), "Bob still sees Ann");
        int before = ann.meNow() == null ? 0 : ann.predictor().nextSeq();
        run(1, null, all);
        assertTrue(ann.predictor().nextSeq() - before > 30, "Ann stands frozen in the lobby");

        // the host closes it: everyone is out
        server.arena(false);
        play(5, () -> !bob.arena().open() && bob.play() == null, all);
        assertNull(bob.play());
        assertNull(server.arenaLoad());
        bob.sitDown(CABINET);
        run(5, () -> bob.myCabinet() != null, all);
        assertNotNull(bob.myCabinet(), "the cabinet's old game does not come back");
    }

    @Test
    void theHostOpensTheRoomAndPlayersComeAndGo() throws IOException {
        visit(host(LoopbackTest.freePort()), true);
    }

    /** Two players the program plays go through a door together and fight; what they have at home comes from their account, and goes back there. */
    @Test
    void aPartySetsOutAndWhatComesHomeStaysWithTheAccount() throws IOException {
        Vault vault = Vault.inMemory();
        Server server = host(LoopbackTest.freePort(), 16, vault);
        Session ann = join(server, "Ann"), bob = join(server, "Bob"), cat = join(server, "Cat");
        Session[] all = {ann, bob, cat};
        server.arena(true);
        run(30, () -> ann.joined() && bob.joined() && cat.joined() && ann.arena() != null && cat.arena() != null && cat.arena().open(), all);
        Gun gun = Gun.even(Gun.Kind.SHOTGUN, 0.6);
        Stash home = new Stash();
        home.guns.add(gun);
        home.coins = 1000;
        vault.find("Ann").stash(home);
        long hers = vault.find("Ann").tokens(), his = vault.find("Bob").tokens();
        assertTrue(hers >= 20 && his >= 5, "they have " + hers + " and " + his + " tokens");
        ann.sitDown(CABINET);
        bob.sitDown(CABINET);
        Wits[] wits = {new Wits(3, 1), new Wits(4, 1)};
        long[] was = {System.nanoTime()};
        BooleanSupplier on = () -> {
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - was[0]) / 1e9);
            was[0] = now;
            for (int i = 0; i < 2; i++) {
                Play p = all[i].play();
                if (p == null) continue;
                Keys k = wits[i].think(p, dt);
                p.update(dt, now / 1e9, k);
                wits[i].taken();
            }
            return true;
        };
        run(20, () -> on.getAsBoolean() && ann.trip() != null && !ann.trip().stash().guns.isEmpty(), all);
        assertEquals(List.of(gun), ann.trip().stash().guns);
        assertEquals(1000, ann.trip().stash().coins);
        // what they wager is seen by everyone, and stays theirs until they set out
        ann.wager(20);
        bob.wager(5);
        run(10, () -> cat.cabinet(CABINET) != null && cat.cabinet(CABINET).seat(ann.myId()) != null && cat.cabinet(CABINET).seat(ann.myId()).wager() == 20
                && ann.cabinet(CABINET).seat(bob.myId()) != null && ann.cabinet(CABINET).seat(bob.myId()).wager() == 5, all);
        assertEquals(20, cat.cabinet(CABINET).seat(ann.myId()).wager());
        assertEquals(hers, ann.wallet().tokens());
        assertEquals(Match.Phase.GATHERING.ordinal(), ann.cabinet(CABINET).state().phase());
        // they go to a door together, by themselves
        run(40, () -> on.getAsBoolean() && ann.play() != null && ann.play().place.number() == 1 && bob.play() != null && bob.play().place.number() == 1, all);
        assertEquals(ann.play().place, bob.play().place);
        assertNull(ann.trip().trouble());
        // and beat something; the others in the lobby can see how far they are
        run(60, () -> on.getAsBoolean() && ann.play().stat(ann.trip().number).coins >= 6 && ann.play().stat(ann.trip().number).score > 0 && cat.arena().room() == 1, all);
        assertEquals(2, cat.arena().playing());
        // it is a round with their wagers in it; somebody who comes now is no part of it
        cat.sitDown(CABINET);
        run(5, () -> on.getAsBoolean() && cat.myCabinet() != null && cat.cabinet(CABINET).seat(cat.myId()) != null && cat.cabinet(CABINET).seat(ann.myId()).shown() > 0, all);
        Protocol.MatchState round = cat.cabinet(CABINET).state();
        assertEquals(Match.Phase.PLAYING.ordinal(), round.phase());
        assertEquals(List.of(2, ArenaGame.TITLE), List.of(round.players(), round.title()));
        assertEquals(20, cat.cabinet(CABINET).seat(ann.myId()).staked());
        assertFalse(cat.cabinet(CABINET).seat(cat.myId()).playing());
        assertEquals(hers - 20, ann.wallet().tokens());
        assertEquals(his - 5, vault.find("Bob").tokens());
        assertTrue(vault.highScores(CABINET).isEmpty(), "a high score before it is over");
        // the host closes the game in the middle of it
        int coins = ann.play().stat(ann.trip().number).coins;
        server.close();
        Stash kept = vault.find("Ann").stash();
        assertEquals(List.of(gun), kept.guns);
        assertEquals(1, kept.runs);
        assertTrue(kept.coins >= 1000 + coins / 2 && kept.coins < 1000 + coins, kept.coins + " coins at home, with " + coins + " on her");
        assertTrue(kept.score > 0 && kept.kills + vault.find("Bob").stash().kills > 0);
        // their wagers are back, and what they had by then is among the high scores
        assertEquals(hers, vault.find("Ann").tokens());
        assertEquals(his, vault.find("Bob").tokens());
        Vault.HighScore best = vault.highScores(CABINET).get(0);
        assertTrue(best.score() >= kept.score && best.rooms() <= 1 && !best.name().equals("Cat"), best.toString());
        assertTrue(vault.highScores(CABINET).stream().anyMatch(h -> h.name().equals("Ann") && h.score() == kept.score));
    }

    @Test
    void aBotMakesRoomForAFriendInAFullLobby() throws IOException {
        Server s = host(LoopbackTest.freePort(), 3, Vault.inMemory());
        Session ann = join(s, "Ann"), one = join(s, "Bot One", s.botPin("Bot One")), two = join(s, "Bot Two", s.botPin("Bot Two"));
        run(15, () -> ann.joined() && one.joined() && two.joined(), ann, one, two);
        assertEquals(3, s.players().size());
        // another bot finds it full
        Session three = join(s, "Bot Three", s.botPin("Bot Three"));
        run(10, () -> three.ended() != null, ann, one, two, three);
        assertNotNull(three.ended(), "a bot pushed somebody out");
        // a friend does not
        Session bob = join(s, "Bob");
        run(15, () -> bob.joined() && one.ended() != null | two.ended() != null, ann, one, two, bob);
        assertTrue(bob.joined(), "no room for Bob: " + bob.ended());
        assertTrue(ann.joined() && ann.ended() == null, "Ann had to go");
        assertTrue(one.ended() == null ^ two.ended() == null, "one bot makes room, not both");
        assertEquals(3, s.players().size());
        // and with nobody but people in it, it is full
        Session cat = join(s, "Cat");
        run(15, () -> cat.joined(), ann, one, two, bob, cat);
        assertTrue(cat.joined());
        Session dan = join(s, "Dan");
        run(10, () -> dan.ended() != null, ann, bob, cat, dan);
        assertNotNull(dan.ended());
        assertFalse(dan.joined());
    }

    @Test
    void itWorksWithoutUdpToo() throws Exception {
        int port = LoopbackTest.freePort();
        DatagramSocket taken = new DatagramSocket(null);
        taken.setReuseAddress(false);
        taken.bind(new InetSocketAddress(port));
        open.add(taken);
        Server s = host(port);
        assertFalse(s.udpOpen());
        visit(s, false);
    }
}
