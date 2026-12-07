package com.larsons.game.net;

import com.larsons.game.GameVersion;
import com.larsons.game.account.Vault;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.World;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Tokens;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/** Accounts on a real host over real sockets: signing in, the daily tokens, wrong PINs, bans and wagers. */
@Timeout(90)
class AccountsTest {

    static final String PIN = "418293", OTHER = "570264";

    private final List<AutoCloseable> open = new ArrayList<>();

    @TempDir
    Path dir;

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** The host's calendar, moved on by the test. */
    static final class Days extends Clock {
        volatile Instant now = Instant.parse("2026-12-02T09:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private final Days days = new Days();

    private Server host(Vault vault) throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Token Test", "Hi!", 16, 60),
                World.fallback(), vault);
        s.useClock(days);
        open.add(s);
        return s;
    }

    /** Joining as {@code name}, signing in by itself (making the account the first time). */
    private Session join(Server s, String name, String pin) {
        Session j = Session.join("127.0.0.1", s.port(), Appearance.defaults(), new Session.Credentials(name, pin));
        open.add(j);
        return j;
    }

    /** Joining, as far as the host's question: name and PIN? */
    private Session atTheDoor(Server s) {
        Session j = Session.join("127.0.0.1", s.port(), "Guest", Appearance.defaults());
        open.add(j);
        run(5, j::waitingForSignIn, j);
        return j;
    }

    /** The host's answer to a sign-in: why it was turned down (null when the player came in, or was sent away). */
    private static Protocol.SignInFailed answer(Session j) {
        run(5, () -> j.signInFailure() != null || j.joined() || j.ended() != null, j);
        return j.signInFailure();
    }

    private static void allGone(Server s) {
        run(5, () -> s.players().isEmpty());
    }

    /** In, with today's tokens (a new account has none before them). */
    private static boolean settled(Session s) {
        return s.joined() && s.wallet() != null && s.wallet().tokens() > 0;
    }

    private static Server.AccountInfo account(Server s, String name) {
        for (Server.AccountInfo a : s.accounts()) if (a.name().equals(name)) return a;
        return null;
    }

    @Test
    void anAccountIsMadeOnceAndSignedInToAfterWithTheDailyTokensOnceADay() {
        Server server = hostQuietly();
        Session ann = join(server, "Ann", PIN);
        run(10, () -> settled(ann), ann);
        assertEquals("Ann", ann.account());
        long tokens = ann.wallet().tokens();
        run(3, () -> ann.takeWalletNews().stream().anyMatch(w -> w.kind() == Protocol.WALLET_DAILY), ann);
        assertTrue(tokens >= 50 && tokens <= 200, "today's tokens: " + tokens);
        run(3, () -> account(server, "Ann") != null && account(server, "Ann").online(), ann);
        assertEquals(tokens, account(server, "Ann").tokens());
        ann.close();
        allGone(server);

        // back: a wrong PIN, then the right one (the name in any case)
        Session again = atTheDoor(server);
        again.signIn("Ann", OTHER);
        Protocol.SignInFailed f = answer(again);
        assertNotNull(f);
        assertEquals(Protocol.WRONG_PIN, f.code(), f.why());
        assertEquals(Protocol.SIGN_IN_TRIES - 1, f.triesLeft());
        again.signIn("ann", PIN);
        run(5, () -> again.joined() && again.wallet() != null, again);
        assertEquals("Ann", again.account());
        assertEquals(tokens, again.wallet().tokens(), "no second helping on the same day");
        run(0.5, null, again);
        assertTrue(again.takeWalletNews().stream().noneMatch(w -> w.kind() == Protocol.WALLET_DAILY));
        again.close();
        allGone(server);

        // the next day
        days.now = days.now.plus(Duration.ofDays(1));
        Session tomorrow = join(server, "Ann", PIN);
        run(10, () -> tomorrow.joined() && tomorrow.wallet() != null && tomorrow.wallet().tokens() > tokens, tomorrow);
        long more = tomorrow.wallet().tokens() - tokens;
        assertTrue(more >= 50 && more <= 200, "tomorrow's tokens: " + more);
    }

    @Test
    void wrongPinsRestTheAccountUntilTheHostResetsIt() {
        Server server = hostQuietly();
        Session kim = join(server, "Kim", PIN);
        run(10, kim::joined, kim);
        kim.close();
        allGone(server);

        Session guess = atTheDoor(server);
        for (int i = 1; i <= Server.LOCK_AFTER; i++) {
            guess.signIn("Kim", "90817" + i);
            Protocol.SignInFailed f = answer(guess);
            assertEquals(i < Server.LOCK_AFTER ? Protocol.WRONG_PIN : Protocol.LOCKED, f.code(), f.why());
        }
        guess.signIn("Kim", PIN);
        assertEquals(Protocol.LOCKED, answer(guess).code(), "resting, even for the right PIN");
        Session other = atTheDoor(server);
        other.signIn("Kim", PIN);
        assertEquals(Protocol.LOCKED, answer(other).code(), "and from another connection");
        assertTrue(other.signInFailure().why().contains("minutes"), other.signInFailure().why());

        // the host resets the PIN: the next sign-in sets a new one (a sensible one)
        server.resetPin("kim");
        run(3, () -> account(server, "Kim") != null && account(server, "Kim").pinReset(), other);
        other.signIn("Kim", "111111");
        assertEquals(Protocol.BAD_PIN, answer(other).code());
        other.signIn("Kim", OTHER);
        run(5, () -> other.joined() && other.wallet() != null, other);
        run(0.5, null, other);
        assertTrue(other.takeWalletNews().stream().anyMatch(w -> w.why().contains("new PIN")));
        other.close();
        allGone(server);
        Session later = atTheDoor(server);
        later.signIn("Kim", PIN);
        assertEquals(Protocol.WRONG_PIN, answer(later).code(), "the old PIN is gone");
        later.signIn("Kim", OTHER);
        run(5, later::joined, later);
    }

    @Test
    void anAccountInTheLobbyIsNotSignedInToTwice() {
        Server server = hostQuietly();
        Session sam = join(server, "Sam", PIN);
        run(10, sam::joined, sam);
        Session twin = atTheDoor(server);
        twin.signIn("SAM", PIN);
        assertEquals(Protocol.IN_USE, answer(twin).code());
        twin.createAccount("sam", PIN);
        assertEquals(Protocol.TAKEN, answer(twin).code(), "nor made again");
        twin.createAccount("Sam <3", PIN);
        assertEquals(Protocol.BAD_NAME, answer(twin).code());
        twin.createAccount("Sam Two", "123456");
        assertEquals(Protocol.BAD_PIN, answer(twin).code(), "a first guess will not do");
        twin.createAccount("Sam Two", PIN);
        run(5, () -> twin.joined() && sam.person(twin.myId()) != null, sam, twin);
        assertEquals("Sam Two", sam.person(twin.myId()).name);
    }

    @Test
    void runningOutOfTriesEndsTheConnection() {
        Server server = hostQuietly();
        Session j = atTheDoor(server);
        for (int i = 1; i < Protocol.SIGN_IN_TRIES; i++) {
            j.signIn("Nobody", PIN);
            Protocol.SignInFailed f = answer(j);
            assertEquals(Protocol.NO_ACCOUNT, f.code());
            assertEquals(Protocol.SIGN_IN_TRIES - i, f.triesLeft());
        }
        j.signIn("Nobody", PIN);
        run(5, () -> j.ended() != null, j);
        assertTrue(j.ended().contains("Too many tries"), j.ended());
    }

    @Test
    void aBanKeepsThePlayerAndTheirAccountOut() {
        Server server = hostQuietly();
        Session rex = join(server, "Rex", PIN);
        run(10, rex::joined, rex);
        server.ban(rex.myId(), "rude words");
        run(5, () -> rex.ended() != null, rex);
        assertTrue(rex.ended().contains("banned") && rex.ended().contains("rude words"), rex.ended());
        run(3, () -> server.bans().size() == 1);
        Server.BanInfo ban = server.bans().get(0);
        assertEquals("Rex", ban.account());
        assertFalse(ban.address(), "this computer's own address is never kept");
        assertTrue(account(server, "Rex").banned());

        Session back = join(server, "Rex", PIN);
        run(5, () -> back.ended() != null, back);
        assertTrue(back.ended().contains("banned"), back.ended());
        Session renamed = atTheDoor(server);
        renamed.createAccount("REX", PIN);
        assertEquals(Protocol.TAKEN, answer(renamed).code(), "the name stays the banned account's");

        server.unban(ban.index());
        run(3, () -> server.bans().isEmpty());
        Session forgiven = join(server, "Rex", PIN);
        run(5, forgiven::joined, forgiven);
    }

    @Test
    void aBanNeverKeepsAnAddressOfTheHostsOwnComputer() throws Exception {
        assertTrue(Server.thisComputer(java.net.InetAddress.getLoopbackAddress()));
        assertTrue(Server.thisComputer(java.net.InetAddress.getByName("::1")));
        for (var nic : java.util.Collections.list(java.net.NetworkInterface.getNetworkInterfaces())) {
            for (var a : java.util.Collections.list(nic.getInetAddresses())) {
                assertTrue(Server.thisComputer(a), a + " is this computer's");
            }
        }
        // an address from the range kept for examples, never anyone's computer
        assertFalse(Server.thisComputer(java.net.InetAddress.getByName("203.0.113.7")));
    }

    @Test
    void anotherVersionOfTheGameIsToldBothNumbers() throws Exception {
        Server server = hostQuietly();
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            OutputStream out = s.getOutputStream();
            out.write(new Protocol.Hello(Protocol.MAGIC, Protocol.VERSION, "Old", "", "0.1.0").encode());
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            int n = in.readUnsignedShort();
            assertEquals(Protocol.S_REJECT, in.readUnsignedByte());
            byte[] body = new byte[n - 1];
            in.readFully(body);
            String why = new Wire.Reader(body).str(Protocol.MAX_TEXT);
            assertTrue(why.contains("version " + GameVersion.NUMBER) && why.contains("version 0.1.0"), why);
            assertTrue(why.contains("get version " + GameVersion.NUMBER), why);
        }
        assertTrue(Server.versionMessage("99.0.0").contains("the host needs to update"));
        assertTrue(Server.versionMessage("").contains("an older version"));
    }

    @Test
    void wagersAreStakedAndPaidByTheTable() {
        Server server = hostQuietly();
        Session ann = join(server, "Ann", PIN), ben = join(server, "Ben", PIN);
        run(10, () -> settled(ann) && settled(ben), ann, ben);
        long annBefore = ann.wallet().tokens(), benBefore = ben.wallet().tokens();
        ann.sitDown("cabinet_1");
        ben.sitDown("cabinet_1");
        run(5, () -> seats(ann) == 2 && seats(ben) == 2, ann, ben);
        ann.wager(10);
        ben.wager(25);
        run(3, () -> seat(ann, ann).wager() == 10 && seat(ann, ben).wager() == 25, ann, ben);
        ann.ready(true);
        ben.ready(true);
        // the countdown, the draw, then the results
        run(15, () -> phase(ann) == Match.Phase.RESULTS.ordinal(), ann, ben);
        Protocol.Seat a = seat(ann, ann), b = seat(ann, ben);
        assertEquals(Set.of(1, 2), Set.of(a.place(), b.place()));
        boolean annWon = a.place() == 1;
        Session winner = annWon ? ann : ben, loser = annWon ? ben : ann;
        long won = annWon ? 10 : 25, lost = annWon ? 25 : 10;
        long winnerBefore = annWon ? annBefore : benBefore, loserBefore = annWon ? benBefore : annBefore;
        // first of two: as many tokens as were wagered (the stake is spent) and ten times it in tickets;
        // second: the wager is lost
        run(3, () -> winner.wallet().tokens() == winnerBefore && winner.wallet().tickets() == 10 * won
                && loser.wallet().tokens() == loserBefore - lost && loser.wallet().tickets() == 0, ann, ben);
        assertTrue(winner.takeWalletNews().stream().anyMatch(w -> w.kind() == Protocol.WALLET_REWARD
                && w.tokensChange() == won && w.ticketsChange() == 10 * won && w.why().startsWith("1st of 2")));
        assertTrue(loser.takeWalletNews().stream().anyMatch(w -> w.kind() == Protocol.WALLET_STAKE
                && w.tokensChange() == -lost));
        Protocol.Seat w = seat(ann, winner);
        assertEquals(won, w.tokens());
        assertEquals(10 * won, w.tickets());
        String name = annWon ? "Ann" : "Ben";
        run(3, () -> account(server, name).tickets() == 10 * won, ann, ben);
        assertEquals(winnerBefore, account(server, name).tokens());
    }

    @Test
    void accountsAreKeptWhenTheLobbyClosesMidRound() throws Exception {
        Path folder = dir.resolve("host");
        Server first = host(Vault.open(folder));
        Session ann = join(first, "Ann", PIN), ben = join(first, "Ben", PIN);
        run(10, () -> settled(ann) && settled(ben), ann, ben);
        long annBefore = ann.wallet().tokens();
        ann.sitDown("cabinet_2");
        ben.sitDown("cabinet_2");
        run(5, () -> seats(ann) == 2, ann, ben);
        ann.wager(20);
        run(3, () -> seat(ann, ann).wager() == 20, ann, ben);
        ann.ready(true);
        ben.ready(true);
        run(10, () -> phase(ann) == Match.Phase.PLAYING.ordinal(), ann, ben);
        run(3, () -> ann.wallet().tokens() == annBefore - 20, ann, ben);
        first.close();
        run(5, () -> ann.ended() != null, ann);
        assertTrue(Files.isRegularFile(folder.resolve("accounts.vault")));

        // the same accounts, the next time a lobby opens here: the stake back, the daily tokens not twice
        Server second = host(Vault.open(folder));
        Session back = join(second, "Ann", PIN);
        run(10, () -> back.joined() && back.wallet() != null, back);
        assertEquals(annBefore, back.wallet().tokens());
        Session wrong = atTheDoor(second);
        wrong.signIn("Ben", OTHER);
        assertEquals(Protocol.WRONG_PIN, answer(wrong).code(), "the PINs came back too");
    }

    /** The first wallet news of the host's gifts {@code s} hears within a few seconds (kept in {@code news}). */
    private static Protocol.Wallet gift(Session s, List<Protocol.Wallet> news) {
        news.clear();
        run(5, () -> {
            news.addAll(s.takeWalletNews());
            return news.stream().anyMatch(w -> w.kind() == Protocol.WALLET_GIFT);
        }, s);
        return news.stream().filter(w -> w.kind() == Protocol.WALLET_GIFT).findFirst().orElse(null);
    }

    /** Whether {@code s} hears of no gift from the host for a while. */
    private static boolean noGift(Session s) {
        s.takeWalletNews();
        run(0.8, null, s);
        return s.takeWalletNews().stream().noneMatch(w -> w.kind() == Protocol.WALLET_GIFT);
    }

    @Test
    void theHostGivesTokensAndTicketsAndTakesThemBack() {
        Server server = hostQuietly();
        Session ann = join(server, "Ann", PIN);
        run(10, () -> settled(ann), ann);
        run(3, () -> account(server, "Ann") != null && account(server, "Ann").online(), ann);
        long tokens = ann.wallet().tokens();
        List<Protocol.Wallet> news = new ArrayList<>();

        server.give("ann", 100, 25);
        Protocol.Wallet w = gift(ann, news);
        assertNotNull(w, "Ann is told at once");
        assertEquals(100, w.tokensChange());
        assertEquals(25, w.ticketsChange());
        assertEquals("The host gave you 100 tokens and 25 tickets.", w.why());
        assertEquals(tokens + 100, ann.wallet().tokens());
        assertEquals(25, ann.wallet().tickets());
        run(3, () -> account(server, "Ann").tokens() == tokens + 100 && account(server, "Ann").tickets() == 25, ann);
        assertEquals(tokens + 100, account(server, "Ann").tokens(), "kept with the account");

        // a slip: taken back again, never below none
        server.give("Ann", -Server.MAX_GIFT * 5, -5);
        w = gift(ann, news);
        assertNotNull(w);
        assertEquals(-(tokens + 100), w.tokensChange(), "all there was, no more");
        assertEquals(-5, w.ticketsChange());
        assertEquals("The host took back " + Tokens.count(tokens + 100, "token") + " and 5 tickets from you.", w.why());
        assertEquals(0, ann.wallet().tokens());
        assertEquals(20, ann.wallet().tickets());

        // nothing, and nobody of that name: nothing changes
        server.give("Ann", 0, 0);
        server.give("Nobody", 10, 0);
        run(3, () -> server.log().stream().anyMatch(l -> l.contains("No account called Nobody.")), ann);
        assertTrue(server.log().stream().anyMatch(l -> l.endsWith("The host gave Ann 100 tokens and 25 tickets.")),
                String.join("\n", server.log()));
        assertTrue(noGift(ann));
        assertEquals(20, ann.wallet().tickets());
    }

    @Test
    void aGiftWhileAwayIsToldOnceOnTheNextJoin() {
        Server server = hostQuietly();
        Session ann = join(server, "Ann", PIN);
        run(10, () -> settled(ann), ann);
        ann.close();
        allGone(server);
        run(3, () -> account(server, "Ann") != null && !account(server, "Ann").online());
        long tokens = account(server, "Ann").tokens();

        server.give("Ann", 50, 7);
        run(3, () -> account(server, "Ann").tickets() == 7);
        assertEquals(tokens + 50, account(server, "Ann").tokens(), "given at once");
        assertTrue(server.log().stream().anyMatch(l -> l.contains("The host gave Ann 50 tokens and 7 tickets (not in the"
                + " lobby: told when they next join).")), String.join("\n", server.log()));

        Session back = join(server, "Ann", PIN);
        run(10, back::joined, back);
        Protocol.Wallet w = gift(back, new ArrayList<>());
        assertNotNull(w, "told on coming back");
        assertEquals("While you were away, the host gave you 50 tokens and 7 tickets.", w.why());
        assertEquals(50, w.tokensChange());
        assertEquals(7, back.wallet().tickets());
        back.close();
        allGone(server);

        Session again = join(server, "Ann", PIN);
        run(10, again::joined, again);
        run(3, () -> again.wallet() != null, again);
        assertTrue(noGift(again), "told once");
        assertEquals(7, again.wallet().tickets());
    }

    @Test
    void theHostGivesEveryoneInTheLobbyTheSame() {
        Server server = hostQuietly();
        Session ann = join(server, "Ann", PIN), ben = join(server, "Ben", OTHER);
        run(10, () -> settled(ann) && settled(ben), ann, ben);
        run(1, null, ann, ben);
        long a = ann.wallet().tokens(), b = ben.wallet().tokens();
        server.give(null, 30, 2);
        run(5, () -> ann.wallet().tickets() == 2 && ben.wallet().tickets() == 2, ann, ben);
        assertEquals(a + 30, ann.wallet().tokens());
        assertEquals(b + 30, ben.wallet().tokens());
        assertEquals(2, ann.wallet().tickets());
        assertEquals(2, ben.wallet().tickets());
        assertTrue(server.log().stream().anyMatch(l -> l.endsWith("The host gave everyone in the lobby (2 players) 30"
                + " tokens and 2 tickets, each.")), String.join("\n", server.log()));
    }

    private Server hostQuietly() {
        try {
            return host(Vault.inMemory());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Session.Cabinet cabinet(Session s) {
        Session.Cabinet c = s.myCabinet();
        return c != null ? c : s.cabinets().values().stream().findFirst().orElse(null);
    }

    private static int seats(Session s) {
        Session.Cabinet c = cabinet(s);
        return c == null ? 0 : c.state().seats().size();
    }

    private static int phase(Session s) {
        Session.Cabinet c = cabinet(s);
        return c == null ? -1 : c.state().phase();
    }

    /** {@code who}'s seat, as {@code s} hears of it. */
    private static Protocol.Seat seat(Session s, Session who) {
        Session.Cabinet c = cabinet(s);
        Protocol.Seat seat = c == null ? null : c.seat(who.myId());
        return seat != null ? seat : new Protocol.Seat(who.myId(), -1, false, false, false, 0, 0, -1, 0, 0, 0);
    }
}
