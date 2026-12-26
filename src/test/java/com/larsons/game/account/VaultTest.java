package com.larsons.game.account;

import com.larsons.game.GameVersion;
import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The host's accounts: sealed on disk, kept between versions, never written over when they cannot be read. */
class VaultTest {

    @TempDir
    Path dir;

    private final SecureRandom random = new SecureRandom();

    private Vault withAnAccount() throws IOException {
        Vault v = Vault.open(dir);
        Account a = v.add("Larson", Pins.hash("048213", random), Instant.parse("2026-12-02T09:00:00Z"));
        a.addTokens(340);
        a.addTickets(1250);
        a.addPrizes(2);
        a.daily("2026-12-02");
        v.save();
        return v;
    }

    @Test
    void accountsAreSealedAndComeBack() throws IOException {
        withAnAccount();
        byte[] onDisk = Files.readAllBytes(dir.resolve(Vault.VAULT));
        String raw = new String(onDisk, StandardCharsets.ISO_8859_1);
        for (String secret : new String[]{"Larson", "pbkdf2", "tokens", "1250"}) {
            assertFalse(raw.contains(secret), "\"" + secret + "\" is readable in the file");
        }
        Vault back = Vault.open(dir);
        Account a = back.find("  larson ");
        assertNotNull(a, "found whatever the case and spacing");
        assertEquals("Larson", a.name());
        assertEquals(340, a.tokens());
        assertEquals(1250, a.tickets());
        assertEquals(2, a.prizes());
        assertEquals("2026-12-02", a.dailyDay());
        assertTrue(Pins.matches("048213", a.pin()));
        assertEquals(GameVersion.NUMBER, back.writtenBy());
        assertNull(back.add("LARSON", Pins.hash("135790", random), Instant.now()), "the name is taken");
    }

    @Test
    void whatWasUnlockedAndThePlacesForThePrizesComeBackToo() throws IOException {
        Vault v = withAnAccount();
        Account a = v.find("Larson");
        assertTrue(a.unlock("hat_tophat"));
        assertTrue(a.unlock("pet_puppy:3"));
        assertFalse(a.unlock("hat_tophat"), "once is enough");
        assertFalse(a.unlock(" "));
        a.finished(1);
        a.finished(1);
        a.finished(2);
        a.finished(3);
        v.save();
        byte[] onDisk = Files.readAllBytes(dir.resolve(Vault.VAULT));
        assertFalse(new String(onDisk, StandardCharsets.ISO_8859_1).contains("tophat"), "sealed like the rest");
        Account back = Vault.open(dir).find("Larson");
        assertEquals(List.of("hat_tophat", "pet_puppy:3"), List.copyOf(back.unlocks()), "in the order they came");
        assertTrue(back.unlocked("pet_puppy:3"));
        assertFalse(back.unlocked("pet_puppy"), "a breed, not the whole kind");
        assertEquals(2, back.firsts());
        assertEquals(1, back.seconds());
        assertEquals(1250, back.tickets());
    }

    @Test
    void whatTheHostGaveWhileTheyWereAwayIsKeptUntilTheyAreTold() throws IOException {
        Vault v = withAnAccount();
        Account a = v.find("Larson");
        assertArrayEquals(new long[]{100, 5}, a.give(100, 5, true));
        assertArrayEquals(new long[]{-440, 0}, a.give(-1000, 0, true), "never below none");
        assertArrayEquals(new long[]{0, 1}, a.give(0, 1, false), "in the lobby: told at once, not kept");
        v.save();
        Account back = Vault.open(dir).find("Larson");
        assertEquals(0, back.tokens());
        assertEquals(1256, back.tickets());
        assertEquals(-340, back.giftTokens());
        assertEquals(5, back.giftTickets());
        assertArrayEquals(new long[]{-340, 5}, back.takeGifts());
        assertNull(back.takeGifts(), "told once");
    }

    @Test
    void eachPinballTableKeepsItsBestFiveEachPlayerOnceWithTheirBest() throws IOException {
        Vault v = withAnAccount();
        String t = "pinball_1", when = "2026-12-18T08:00:00Z";
        assertEquals(0, v.highScore(t, "Larson", 0, when), "nothing scored, nothing kept");
        assertEquals(1, v.highScore(t, "Larson", 120_000, when));
        assertEquals(2, v.highScore(t, "Ann", 80_000, when));
        assertEquals(1, v.highScore(t, "Bob", 300_000, when));
        assertEquals(0, v.highScore(t, "larson", 90_000, when), "not their best");
        assertEquals(2, v.highScore(t, "Larson", 150_000, when), "a better one moves them up");
        assertEquals(4, v.highScore(t, "Cat", 70_000, when));
        assertEquals(5, v.highScore(t, "Dan", 60_000, when));
        assertEquals(0, v.highScore(t, "Eve", 50_000, when), "five places");
        assertEquals(List.of("Bob", "Larson", "Ann", "Cat", "Dan"),
                v.highScores(t).stream().map(Vault.HighScore::name).toList(), "once each, best first");
        assertEquals(150_000, v.highScores(t).get(1).score());
        assertTrue(v.highScores("pinball_2").isEmpty(), "each table its own");
        v.save();
        byte[] onDisk = Files.readAllBytes(dir.resolve(Vault.VAULT));
        assertFalse(new String(onDisk, StandardCharsets.ISO_8859_1).contains("Bob"), "sealed like the rest");
        assertEquals(v.highScores(t), Vault.open(dir).highScores(t), "kept");
    }

    @Test
    void aHighScoreKeepsHowManyRoomsWereClearedForIt() throws IOException {
        Vault v = withAnAccount();
        String t = "cabinet_03", when = "2026-12-26T15:00:00Z";
        assertEquals(1, v.highScore(t, "Larson", 14_250, when, 12));
        assertEquals(2, v.highScore(t, "Ann", 9_000, when, 14));
        v.save();
        assertEquals(List.of(new Vault.HighScore("Larson", 14_250, when, 12), new Vault.HighScore("Ann", 9_000, when, 14)),
                Vault.open(dir).highScores(t));
    }

    @Test
    void theHighScoresCanBeShownWithoutALobbyAndWithoutMakingAnything() throws IOException {
        String t = "cabinet_03";
        assertTrue(Vault.highScores(dir, t).isEmpty(), "there is no vault yet");
        assertFalse(Files.exists(dir.resolve(Vault.VAULT)) || Files.exists(dir.resolve(Vault.KEY)), "and none is made for it");
        Vault v = Vault.open(dir);
        v.highScore(t, "Larson", 14_250, "2026-12-26T00:00:00Z", 12);
        v.save();
        assertEquals(v.highScores(t), Vault.highScores(dir, t));
        Files.write(dir.resolve(Vault.VAULT), new byte[]{1, 2, 3});
        assertTrue(Vault.highScores(dir, t).isEmpty(), "a damaged one has none to show, and nothing breaks");
    }

    @Test
    void theKeyIsForThisUserAlone() throws IOException {
        Vault.open(dir);
        Path key = dir.resolve(Vault.KEY);
        assertTrue(Files.isRegularFile(key));
        try {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(key)));
        } catch (UnsupportedOperationException e) {
            // not a POSIX system: Windows' permissions are set instead
        }
        assertTrue(Files.readString(key).contains("Do not share it"));
    }

    @Test
    void withTheWrongKeyNothingIsReadAndNothingWrittenOver() throws IOException {
        withAnAccount();
        byte[] before = Files.readAllBytes(dir.resolve(Vault.VAULT));
        Path other = dir.resolve("other");
        Vault.open(other);
        Files.copy(other.resolve(Vault.KEY), dir.resolve(Vault.KEY), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        IOException e = assertThrows(IOException.class, () -> Vault.open(dir));
        assertTrue(e.getMessage().contains("cannot be read"), e.getMessage());
        assertArrayEquals(before, Files.readAllBytes(dir.resolve(Vault.VAULT)), "left as it was");
    }

    @Test
    void withoutTheKeyNothingIsReadAndNoNewKeyIsMade() throws IOException {
        withAnAccount();
        byte[] before = Files.readAllBytes(dir.resolve(Vault.VAULT));
        Files.delete(dir.resolve(Vault.KEY));
        IOException e = assertThrows(IOException.class, () -> Vault.open(dir));
        assertTrue(e.getMessage().contains(Vault.KEY), e.getMessage());
        assertFalse(Files.exists(dir.resolve(Vault.KEY)), "no new key in its place");
        assertArrayEquals(before, Files.readAllBytes(dir.resolve(Vault.VAULT)));
    }

    @Test
    void aChangedFileIsNoticed() throws IOException {
        withAnAccount();
        Path file = dir.resolve(Vault.VAULT);
        byte[] b = Files.readAllBytes(file);
        b[b.length / 2] ^= 0x20;
        Files.write(file, b);
        assertThrows(IOException.class, () -> Vault.open(dir));
    }

    @Test
    void theCopyFromBeforeTheLastSaveIsKeptBesideIt() throws IOException {
        withAnAccount();
        byte[] first = Files.readAllBytes(dir.resolve(Vault.VAULT));
        Vault v = Vault.open(dir);
        v.find("Larson").addTokens(1);
        v.save();
        assertArrayEquals(first, Files.readAllBytes(dir.resolve(Vault.VAULT + ".bak")));
        assertEquals(341, Vault.open(dir).find("Larson").tokens());
    }

    @Test
    void whatANewerVersionWroteIsKept() throws Exception {
        Vault v = Vault.open(dir);
        String newer = """
                {"format": 1, "game": "0.9.0", "saved": "2027-06-01T10:00:00Z", "season": {"name": "Summer"},
                 "accounts": [{"name": "Ann", "pin": "%s", "tokens": 70, "tickets": 5, "prizes": 0,
                               "avatarFrame": "gold", "badges": ["first win"]},
                              {"name": "Ben", "pin": "argon2id$v=19$m=65536$c2FsdA$aGFzaA", "tokens": 9}],
                 "bans": [], "lobbyRules": {"maxWager": 500}}
                """.formatted(Pins.hash("048213", random).encode());
        Files.write(dir.resolve(Vault.VAULT), v.seal(newer.getBytes(StandardCharsets.UTF_8)));

        Vault read = Vault.open(dir);
        assertEquals("0.9.0", read.writtenBy());
        Account ann = read.find("ann");
        assertEquals(70, ann.tokens());
        assertTrue(Pins.matches("048213", ann.pin()));
        // a PIN kept in a way this version does not know is neither checkable nor taken for a reset one
        Account ben = read.find("Ben");
        assertTrue(ben.pinUnreadable());
        assertFalse(ben.pinReset(), "a reset PIN would let anyone in");
        ann.addTokens(30);
        read.save();

        Map<String, Object> j = Json.asObject(Json.parse(new String(read.unseal(Files.readAllBytes(
                dir.resolve(Vault.VAULT))), StandardCharsets.UTF_8)));
        assertEquals(GameVersion.NUMBER, j.get("game"));
        assertEquals("Summer", Json.asObject(j.get("season")).get("name"));
        assertEquals(500.0, ((Number) Json.asObject(j.get("lobbyRules")).get("maxWager")).doubleValue());
        List<Object> accounts = Json.asArray(j.get("accounts"));
        Map<String, Object> a = Json.asObject(accounts.get(0));
        assertEquals(100.0, ((Number) a.get("tokens")).doubleValue());
        assertEquals("gold", a.get("avatarFrame"));
        assertEquals(List.of("first win"), a.get("badges"));
        assertEquals("argon2id$v=19$m=65536$c2FsdA$aGFzaA", Json.asObject(accounts.get(1)).get("pin"));
    }

    @Test
    void aNewerFormThisVersionCannotReadIsLeftAlone() throws Exception {
        Vault v = Vault.open(dir);
        byte[] sealed = v.seal("""
                {"format": 2, "game": "3.0.0", "accounts": {"by": "a new layout"}}""".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve(Vault.VAULT), sealed);
        IOException e = assertThrows(IOException.class, () -> Vault.open(dir));
        assertTrue(e.getMessage().contains("3.0.0"), e.getMessage());
        assertArrayEquals(sealed, Files.readAllBytes(dir.resolve(Vault.VAULT)));
    }

    @Test
    void anAddressIsKeptOnlyInABan() throws Exception {
        Vault v = withAnAccount();
        assertFalse(v.snapshot().matches("(?s).*\\d+\\.\\d+\\.\\d+\\.\\d+.*"), "no address anywhere");
        v.ban(new Vault.Ban("Larson", "203.0.113.7", "rude", "2026-12-02T10:00:00Z"));
        assertNotNull(v.banned(InetAddress.getByName("203.0.113.7")));
        assertNull(v.banned(InetAddress.getByName("203.0.113.8")));
        assertNotNull(v.bannedAccount("LARSON"));
        v.save();
        Vault back = Vault.open(dir);
        assertEquals(1, back.bans().size());
        assertEquals("rude", back.bans().get(0).why());
        assertNotNull(back.unban(0));
        assertNull(back.bannedAccount("Larson"));
        assertNull(back.unban(0), "nothing left to lift");
    }

    @Test
    void theBotsPinsAreSteadyAndNeverWeak() throws IOException {
        Vault v = Vault.open(dir);
        for (String name : new String[]{"Pixel", "Joy", "Neon 2", "Turbo"}) {
            String pin = v.botPin(name);
            assertNull(Pins.problem(pin), name + ": " + pin);
            assertEquals(pin, v.botPin(name.toUpperCase()), "the same for the same name");
            assertEquals(pin, Vault.open(dir).botPin(name), "and the next time the lobby opens");
        }
        assertNotEquals(v.botPin("Pixel"), Vault.inMemory().botPin("Pixel"), "another host's differ");
    }
}
