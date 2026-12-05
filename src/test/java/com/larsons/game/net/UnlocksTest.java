package com.larsons.game.net;

import com.larsons.game.account.Account;
import com.larsons.game.account.Pins;
import com.larsons.game.account.Vault;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.World;
import com.larsons.game.tokens.Unlockables;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The prize counter on a real host over real sockets: tickets spent on what it sells (and the
 * sponsored line paying them), what is won and not bought turned away, the host keeping it all in
 * its accounts, a look showing only what its player owns, and the host's override (1025).
 */
@Timeout(90)
class UnlocksTest {

    static final String PIN = "418293", OTHER = "570264";

    private final List<AutoCloseable> open = new ArrayList<>();

    @TempDir
    Path dir;

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    private Server host(Vault vault) throws IOException {
        Server s = Server.start(new Server.Config(LoopbackTest.freePort(), "Prize Test", "Hi!", 16, 60),
                World.fallback(), vault);
        open.add(s);
        return s;
    }

    /** An account made on the host beforehand, with {@code tickets} to spend. */
    private static Account account(Vault vault, String name, long tickets) {
        Account a = vault.add(name, Pins.hash(PIN, new SecureRandom()), Instant.now());
        a.addTickets(tickets);
        return a;
    }

    private Session join(Server s, String name, String pin, Appearance look) {
        Session j = Session.join("127.0.0.1", s.port(), look, new Session.Credentials(name, pin));
        open.add(j);
        return j;
    }

    private static boolean settled(Session s) {
        return s.joined() && s.wallet() != null && s.unlocks() != null;
    }

    private static long tickets(Session s) {
        return s.wallet().tickets();
    }

    /** Asks for {@code id} and waits for the host's answer: the wallet's news of it (not the day's tokens). */
    private static Protocol.Wallet ask(Session s, String id) {
        s.takeWalletNews();
        s.unlock(id);
        List<Protocol.Wallet> news = new ArrayList<>();
        run(5, () -> {
            for (Protocol.Wallet w : s.takeWalletNews()) if (w.kind() != Protocol.WALLET_DAILY) news.add(w);
            return !news.isEmpty();
        }, s);
        return news.get(news.size() - 1);
    }

    @Test
    void ticketsBuyWhatTheCounterSellsAndTheHostKeepsIt() throws Exception {
        Path folder = dir.resolve("host");
        Vault vault = Vault.open(folder);
        account(vault, "Ann", 40_000);
        Server server = host(vault);
        Session ann = join(server, "Ann", PIN, Appearance.defaults());
        run(10, () -> settled(ann), ann);
        long start = tickets(ann);
        assertTrue(start >= 40_000, "the tickets the account had: " + start);

        Protocol.Wallet w = ask(ann, "hat_tophat");
        assertEquals(Protocol.WALLET_UNLOCK, w.kind(), w.why());
        assertEquals(-10_000, w.ticketsChange());
        run(3, () -> ann.owned().has("hat_tophat"), ann);
        assertEquals(start - 10_000, tickets(ann));

        // too dear: nothing taken, nothing given
        w = ask(ann, "room_beach");
        assertNotEquals(Protocol.WALLET_UNLOCK, w.kind(), w.why());
        assertTrue(w.why().contains("more"), w.why());
        assertEquals(start - 10_000, tickets(ann));
        assertFalse(ann.owned().has("room_beach"));

        // the sponsored line pays its ten tickets instead
        w = ask(ann, "voice_tacobell");
        assertEquals(Protocol.WALLET_UNLOCK, w.kind(), w.why());
        assertEquals(10, w.ticketsChange());
        run(3, () -> ann.owned().has("voice_tacobell"), ann);
        assertEquals(start - 10_000 + 10, tickets(ann));

        // won, not bought; twice is once; nothing there is; a pet's breed is not picked, it is a surprise
        for (String id : new String[]{"plate_gold", "hat_tophat", "hat_crown", "pet_puppy:3"}) {
            long before = tickets(ann);
            w = ask(ann, id);
            assertNotEquals(Protocol.WALLET_UNLOCK, w.kind(), id + ": " + w.why());
            assertEquals(before, tickets(ann), id);
        }
        assertFalse(ann.owned().has("plate_gold"));
        assertFalse(ann.owned().has("pet_puppy"));

        // kept with the account on the host: there the next time a lobby opens here
        server.close();
        run(5, () -> ann.ended() != null, ann);
        Account kept = Vault.open(folder).find("Ann");
        assertNotNull(kept);
        assertTrue(kept.unlocked("hat_tophat"));
        assertTrue(kept.unlocked("voice_tacobell"));
        assertFalse(kept.unlocked("room_beach"));
        assertEquals(start - 10_000 + 10, kept.tickets());
    }

    @Test
    void eachPetAdoptedIsABreedNotHadYetUntilThereAreNoneLeft() throws Exception {
        Path folder = dir.resolve("host");
        Vault vault = Vault.open(folder);
        account(vault, "Ann", 40_000);
        Server server = host(vault);
        // Ann comes in with the first snail out with her: not hers yet, so nobody sees it
        Session ann = join(server, "Ann", PIN, Appearance.defaults().with(Unlockables.PET, "snail-0"));
        Session ben = join(server, "Ben", OTHER, Appearance.defaults());
        run(10, () -> settled(ann) && settled(ben) && ben.person(ann.myId()) != null, ann, ben);
        assertNull(ben.person(ann.myId()).look.get(Unlockables.PET));
        long start = tickets(ann);
        assertTrue(start >= 37_500, "enough for every snail: " + start);

        Unlockables.Item snail = Unlockables.of("pet_snail");
        List<Integer> had = new ArrayList<>();
        for (int i = 1; i <= snail.variants().size(); i++) {
            Protocol.Wallet w = ask(ann, "pet_snail");
            assertEquals(Protocol.WALLET_UNLOCK, w.kind(), w.why());
            assertEquals(-7_500, w.ticketsChange());
            int count = i;
            run(3, () -> ann.owned().variants(snail).size() == count, ann);
            List<Integer> now = ann.owned().variants(snail);
            List<Integer> fresh = new ArrayList<>(now);
            fresh.removeAll(had);
            assertEquals(1, fresh.size(), "one new colour: " + had + " then " + now);
            String colour = Unlockables.ownedPet("pet_snail:" + fresh.get(0)).label();
            assertTrue(w.why().startsWith("Adopted: a") && w.why().contains(colour), w.why());
            had = now;
        }
        assertEquals(start - 37_500, tickets(ann));
        assertTrue(ann.owned().has("pet_snail"));

        // every colour there is: the next is turned away, and nothing is taken
        Protocol.Wallet w = ask(ann, "pet_snail");
        assertNotEquals(Protocol.WALLET_UNLOCK, w.kind(), w.why());
        assertEquals("You have every snail there is.", w.why());
        assertEquals(start - 37_500, tickets(ann));

        // the snail she came in with is hers now, and out with her for everyone to see
        run(3, () -> "snail-0".equals(ben.person(ann.myId()).look.get(Unlockables.PET)), ann, ben);

        // kept with the account, colour by colour
        server.close();
        run(5, () -> ann.ended() != null, ann);
        Account kept = Vault.open(folder).find("Ann");
        for (int v = 0; v < snail.variants().size(); v++) assertTrue(kept.unlocked("pet_snail:" + v), "colour " + v);
        assertEquals(start - 37_500, kept.tickets());
    }

    @Test
    void othersSeeOnlyWhatAPlayerOwnsAndTheHostsOverrideShowsTheRest() throws Exception {
        Vault vault = Vault.inMemory();
        account(vault, "Ann", 30_000);
        Server server = host(vault);
        // Ann comes in asking for a tophat, an office room and a rainbow plate she has not got
        Appearance wants = Appearance.defaults().with("hat", "tophat").with(Unlockables.ROOM, "office")
                .with(Unlockables.PLATE, "rainbow").with(Unlockables.PET, "alien-7");
        Session ann = join(server, "Ann", PIN, wants);
        Session ben = join(server, "Ben", OTHER, Appearance.defaults());
        run(10, () -> settled(ann) && settled(ben) && ben.person(ann.myId()) != null, ann, ben);
        Appearance seen = ben.person(ann.myId()).look;
        assertNull(seen.get("hat"), "not hers yet: " + seen);
        assertNull(seen.get(Unlockables.ROOM));
        assertNull(seen.get(Unlockables.PLATE));
        assertNull(seen.get(Unlockables.PET));

        // bought: on at once, as she asked for it
        ask(ann, "hat_tophat");
        run(3, () -> "tophat".equals(ben.person(ann.myId()).look.get("hat")), ann, ben);
        assertNull(ben.person(ann.myId()).look.get(Unlockables.ROOM));

        // the host's override, for Ann's game on this computer: everything shows, nothing is bought
        long before = tickets(ann);
        server.override(ann.myId(), true);
        run(3, () -> ann.unlocks().override() && "office".equals(ben.person(ann.myId()).look.get(Unlockables.ROOM))
                && "rainbow".equals(ben.person(ann.myId()).look.get(Unlockables.PLATE))
                && "alien-7".equals(ben.person(ann.myId()).look.get(Unlockables.PET)), ann, ben);
        assertTrue(ann.owned().has("room_beach"), "everything open to try");
        assertEquals(20, ann.owned().variants(Unlockables.of("pet_alien")).size(), "every pattern to choose from");
        assertFalse(ben.unlocks().override(), "for the host's own player only");
        assertEquals(before, tickets(ann));

        // off again: back to what the account owns
        server.override(ann.myId(), false);
        run(3, () -> !ann.unlocks().override() && ben.person(ann.myId()).look.get(Unlockables.ROOM) == null, ann, ben);
        assertEquals("tophat", ben.person(ann.myId()).look.get("hat"), "what she bought stays on");
        assertNull(ben.person(ann.myId()).look.get(Unlockables.PLATE));
        assertNull(ben.person(ann.myId()).look.get(Unlockables.PET), "the alien was the override's");
    }
}
