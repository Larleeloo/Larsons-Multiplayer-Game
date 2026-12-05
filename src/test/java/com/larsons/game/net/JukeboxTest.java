package com.larsons.game.net;

import com.larsons.game.account.Account;
import com.larsons.game.account.Pins;
import com.larsons.game.account.Vault;
import com.larsons.game.audio.Songs;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static com.larsons.game.net.LoopbackTest.run;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The lobby's jukebox: its songs called exactly what their files are called, read from the sound
 * folder (its {@code jukebox/} folder, the sound folder itself, the arcade's own songs); the queue
 * and its clock; a host over real sockets charging a token to play a song and a token to skip one,
 * telling everyone, and turning away a player with no tokens.
 */
@Timeout(90)
class JukeboxTest {

    static final String PIN = "418293", OTHER = "570264";

    private final List<AutoCloseable> open = new ArrayList<>();

    @TempDir
    Path dir;

    @AfterEach
    void closeAll() throws Exception {
        for (int i = open.size() - 1; i >= 0; i--) open.get(i).close();
    }

    /** {@code count} silent MPEG-1 Layer III frames (44.1 kHz, mono, 128 kbps): 26 ms each. */
    static byte[] silent(int count) {
        int bytes = 417;
        byte[] out = new byte[count * bytes];
        for (int f = 0; f < count; f++) {
            int o = f * bytes;
            out[o] = (byte) 0xFF;
            out[o + 1] = (byte) 0xFB;
            out[o + 2] = (byte) 0x90;
            out[o + 3] = (byte) 0xC0;
        }
        return out;
    }

    static double secondsOf(int frames) {
        return frames * 1152 / 44100.0;
    }

    private static void write(Path f, byte[] bytes) throws IOException {
        Files.createDirectories(f.getParent());
        Files.write(f, bytes);
    }

    /** A sound folder as a player might have it: songs dropped into it, and things that are not songs. */
    private Path soundFolder() throws IOException {
        Path root = dir.resolve("sounds");
        write(root.resolve("jukebox/Song.mp3"), silent(200));
        write(root.resolve("jukebox/Road Trip/ça va (live) [2019].MP3"), silent(120));
        write(root.resolve("another song.mp3"), silent(160));                     // straight in the sound folder
        write(root.resolve("jukebox/broken.mp3"), "not music at all".repeat(40).getBytes(StandardCharsets.UTF_8));
        write(root.resolve("jukebox/notes.txt"), "hi".getBytes(StandardCharsets.UTF_8));
        write(root.resolve("jukebox/.hidden.mp3"), silent(200));
        write(root.resolve("player/footstep_stone.mp3"), silent(40));            // a sound, not a song
        Songs.Song house = Songs.ALL.get(0);
        write(root.resolve("music/" + house.id() + ".mp3"), silent(300));
        return root;
    }

    // ------------------------------------------------------------------ its songs

    @Test
    void eachSongIsCalledExactlyWhatItsFileIsCalled() throws IOException {
        Path root = soundFolder();
        Jukebox.Shelf shelf = new Jukebox.Shelf();
        List<Jukebox.Song> songs = shelf.read(root);

        List<String> titles = songs.stream().map(Jukebox.Song::title).toList();
        assertEquals(List.of("another song.mp3", "ça va (live) [2019].MP3", "Song.mp3", Songs.ALL.get(0).title()),
                titles, "the dropped songs by name, then the arcade's own");
        assertEquals(List.of("another song.mp3", "jukebox/Road Trip/ça va (live) [2019].MP3", "jukebox/Song.mp3",
                "music/" + Songs.ALL.get(0).id() + ".mp3"), songs.stream().map(Jukebox.Song::id).toList());
        assertEquals(secondsOf(200), songs.get(2).seconds(), 1e-6, "its length, read from its file");
        assertFalse(songs.get(0).house());
        assertTrue(songs.get(3).house());
        assertTrue(shelf.problems().stream().anyMatch(p -> p.startsWith("broken.mp3: ")), shelf.problems().toString());

        // every one is this computer's own file again, by its id
        for (Jukebox.Song s : songs) {
            assertEquals(root.resolve(s.id()).normalize(), Jukebox.local(root, s.id()), s.id());
        }

        // a song dropped in later, one taken away, one changed: read again
        Files.delete(root.resolve("jukebox/Song.mp3"));
        write(root.resolve("jukebox/Zebra Crossing.mp3"), silent(100));
        write(root.resolve("another song.mp3"), silent(400));
        songs = shelf.read(root);
        assertEquals(List.of("another song.mp3", "ça va (live) [2019].MP3", "Zebra Crossing.mp3",
                Songs.ALL.get(0).title()), songs.stream().map(Jukebox.Song::title).toList());
        assertEquals(secondsOf(400), songs.get(0).seconds(), 1e-6);

        // an empty sound folder: nothing to play
        assertEquals(List.of(), shelf.read(dir.resolve("nowhere")));
    }

    @Test
    void anIdFromTheHostIsFollowedOnlyToASongsPlace() throws IOException {
        Path root = soundFolder();
        write(dir.resolve("outside.mp3"), silent(100));
        for (String id : new String[]{"../outside.mp3", "jukebox/../another song.mp3", "/etc/passwd.mp3",
                "C:\\Windows\\win.mp3", "player/footstep_stone.mp3", "jukebox/notes.txt", "music/a/b.mp3", "",
                "jukebox//Song.mp3", "./another song.mp3", "jukebox/missing.mp3", "what?.mp3", null}) {
            assertNull(Jukebox.local(root, id), String.valueOf(id));
        }
        assertNotNull(Jukebox.local(root, "jukebox/Song.mp3"));
        assertNotNull(Jukebox.local(root, "another song.mp3"));
        assertNull(Jukebox.local(null, "another song.mp3"));
    }

    @Test
    void lengthsAreShownAsMinutesAndSeconds() {
        assertEquals("0:00", Jukebox.time(0));
        assertEquals("0:09", Jukebox.time(9.4));
        assertEquals("3:07", Jukebox.time(187));
        assertEquals("1:02:05", Jukebox.time(3725));
    }

    // ------------------------------------------------------------------ the queue

    private static Jukebox jukebox() {
        Jukebox j = new Jukebox();
        j.songs(List.of(new Jukebox.Song("jukebox/a.mp3", "a.mp3", 10, false),
                new Jukebox.Song("b.mp3", "b.mp3", 5, false)));
        return j;
    }

    @Test
    void songsPlayInTurnEachAfterALeadIn() {
        Jukebox j = jukebox();
        assertNull(j.playing());
        assertEquals("That song is not on this jukebox.", j.whyNot("nope.mp3"));
        assertNull(j.add("nope.mp3", 1, "Ann"));

        Jukebox.Entry a = j.add("jukebox/a.mp3", 1, "Ann");
        assertSame(a, j.playing(), "nothing was playing: it starts");
        assertEquals(-Jukebox.LEAD_IN, j.elapsed(), "after the lead-in");
        assertTrue(j.takeChanged());
        assertFalse(j.takeChanged());
        Jukebox.Entry b = j.add("b.mp3", 2, "Ben");
        assertEquals(List.of(b), j.queue());
        assertTrue(j.takeChanged());

        for (int i = 0; i < 11; i++) j.update(1);       // the lead-in, and 9 of its 10 seconds
        assertSame(a, j.playing());
        assertFalse(j.takeChanged(), "a clock moving on is not news");
        j.update(1);
        assertSame(b, j.playing(), "it ended: the next one");
        assertEquals(-Jukebox.LEAD_IN, j.elapsed());
        assertTrue(j.takeChanged());

        for (int i = 0; i < 7; i++) j.update(1);
        assertNull(j.playing(), "the queue played out");
        assertTrue(j.takeChanged());
    }

    @Test
    void aSkipSkipsTheSongMeantNotTheOneAfterIt() {
        Jukebox j = jukebox();
        assertEquals("Nothing is playing on the jukebox.", j.whyNotSkip(0));
        assertNull(j.skip());
        Jukebox.Entry a = j.add("jukebox/a.mp3", 1, "Ann");
        Jukebox.Entry b = j.add("b.mp3", 2, "Ben");
        assertNull(j.whyNotSkip(a.number()));
        assertSame(a, j.skip());
        assertSame(b, j.playing());
        // a second skip of a, sent at the same moment by someone else, does not skip b
        assertEquals("That song has ended already.", j.whyNotSkip(a.number()));
        assertNull(j.whyNotSkip(b.number()));
        assertSame(b, j.skip());
        assertNull(j.playing());
    }

    @Test
    void theQueueHoldsSoMany() {
        Jukebox j = jukebox();
        j.add("b.mp3", 1, "Ann");                        // playing
        for (int i = 0; i < Jukebox.MAX_QUEUE; i++) assertNotNull(j.add("b.mp3", 1, "Ann"));
        assertEquals(Jukebox.MAX_QUEUE, j.queue().size());
        assertTrue(j.whyNot("b.mp3").contains("full"), j.whyNot("b.mp3"));
        assertNull(j.add("b.mp3", 1, "Ann"));
        j.skip();
        assertNull(j.whyNot("b.mp3"), "one played: room again");
    }

    // ------------------------------------------------------------------ on the wire

    @Test
    void aLongListOfSongsGoesInPagesAndComesBackWhole() {
        List<Protocol.JukeboxSong> all = new ArrayList<>();
        for (int i = 0; i < 700; i++) {
            String title = "Song number " + i + " with a long, long name - ✓ é ".repeat(3) + ".mp3";
            all.add(new Protocol.JukeboxSong("jukebox/" + title, title, 60 + i, i % 7 == 0));
        }
        List<byte[]> pages = Protocol.jukeboxSongs(all);
        assertTrue(pages.size() > 2, "pages: " + pages.size());
        List<Protocol.JukeboxSong> back = new ArrayList<>();
        for (byte[] f : pages) {
            assertEquals(Protocol.S_JUKEBOX_SONGS, f[2]);
            Protocol.JukeboxSongs page = Protocol.JukeboxSongs.decode(new Wire.Reader(f, 3, f.length - 3));
            assertEquals(all.size(), page.total());
            assertEquals(back.size(), page.from());
            back.addAll(page.songs());
        }
        assertEquals(all, back);

        List<byte[]> none = Protocol.jukeboxSongs(List.of());
        assertEquals(1, none.size(), "an empty jukebox is said too");
        byte[] f = none.get(0);
        assertEquals(List.of(), Protocol.JukeboxSongs.decode(new Wire.Reader(f, 3, f.length - 3)).songs());
    }

    @Test
    void theStateTellsWhatPlaysAndTheFirstOfTheQueue() {
        List<Protocol.JukeboxEntry> queue = new ArrayList<>();
        for (int i = 0; i < 40; i++) queue.add(new Protocol.JukeboxEntry(i + 2, "s" + i + ".mp3", "s" + i + ".mp3", 61, 3, "Ben"));
        Protocol.JukeboxEntry now = new Protocol.JukeboxEntry(1, "jukebox/ça va.mp3", "ça va.mp3", 187.5f, 2, "Ann");
        byte[] f = new Protocol.JukeboxState(now, -1.5f, 40, queue).encode();
        Protocol.JukeboxState back = Protocol.JukeboxState.decode(new Wire.Reader(f, 3, f.length - 3));
        assertEquals(now, back.playing());
        assertEquals(-1.5f, back.elapsed());
        assertEquals(40, back.waiting());
        assertEquals(queue.subList(0, Protocol.JUKEBOX_SHOWN), back.queue());

        f = new Protocol.JukeboxState(null, 0, 0, List.of()).encode();
        back = Protocol.JukeboxState.decode(new Wire.Reader(f, 3, f.length - 3));
        assertNull(back.playing());
        assertEquals(List.of(), back.queue());

        f = Protocol.jukebox(Protocol.JUKEBOX_PLAY, "jukebox/ça va.mp3", 0);
        Wire.Reader r = new Wire.Reader(f, 3, f.length - 3);
        assertEquals(Protocol.C_JUKEBOX, f[2]);
        assertEquals(Protocol.JUKEBOX_PLAY, r.u8());
        assertEquals("jukebox/ça va.mp3", r.str(Jukebox.MAX_ID));
        assertEquals(0, r.i32());
    }

    // ------------------------------------------------------------------ on a real host

    /** An account made on the host beforehand, with {@code tokens} and today's already given. */
    private static void account(Vault vault, String name, String pin, long tokens) {
        Account a = vault.add(name, Pins.hash(pin, new SecureRandom()), Instant.now());
        a.daily(LocalDate.now().toString());
        a.addTokens(tokens);
    }

    private Session join(Server s, String name, String pin) {
        Session j = Session.join("127.0.0.1", s.port(), Appearance.defaults(), new Session.Credentials(name, pin));
        open.add(j);
        return j;
    }

    /** Waits for the host's answer to what {@code s} just asked: the wallet's news of it. */
    private static Protocol.Wallet answer(Session s, Session... others) {
        List<Protocol.Wallet> news = new ArrayList<>();
        Session[] all = new Session[others.length + 1];
        all[0] = s;
        System.arraycopy(others, 0, all, 1, others.length);
        run(5, () -> {
            for (Protocol.Wallet w : s.takeWalletNews()) if (w.kind() != Protocol.WALLET_DAILY) news.add(w);
            return !news.isEmpty();
        }, all);
        assertFalse(news.isEmpty(), "the host answered");
        return news.get(news.size() - 1);
    }

    @Test
    void aTokenPlaysASongAndATokenSkipsOne() throws Exception {
        Path root = soundFolder();
        Path folder = dir.resolve("host");
        Vault vault = Vault.open(folder);
        account(vault, "Ann", PIN, 3);
        account(vault, "Ben", OTHER, 0);
        Server server = Server.start(new Server.Config(LoopbackTest.freePort(), "Jukebox Test", "Hi!", 16, 60),
                World.fallback(), vault);
        open.add(server);
        server.jukeboxFolder(root);
        Session ann = join(server, "Ann", PIN);
        Session ben = join(server, "Ben", OTHER);
        run(10, () -> ann.joined() && ben.joined() && ann.wallet() != null && ben.wallet() != null
                && ann.jukeboxSongs().size() == 4 && ben.jukeboxSongs().size() == 4 && ben.jukebox() != null, ann, ben);
        assertEquals(List.of("another song.mp3", "ça va (live) [2019].MP3", "Song.mp3", Songs.ALL.get(0).title()),
                ann.jukeboxSongs().stream().map(Protocol.JukeboxSong::title).toList(), "the host's list, as sent");
        assertNull(ben.jukebox().playing());
        assertEquals(3, ann.wallet().tokens());
        ann.takeWalletNews();
        ben.takeWalletNews();

        // Ann puts a song on: a token, and everyone hears it start after the lead-in
        ann.jukeboxPlay("jukebox/Song.mp3");
        Protocol.Wallet w = answer(ann, ben);
        assertEquals(Protocol.WALLET_JUKEBOX, w.kind(), w.why());
        assertEquals(-1, w.tokensChange());
        assertEquals("Starting now: Song.mp3  -1 token", w.why());
        assertEquals(2, w.tokens());
        run(3, () -> ben.jukebox().playing() != null, ann, ben);
        Protocol.JukeboxEntry playing = ben.jukebox().playing();
        assertEquals("Song.mp3", playing.title());
        assertEquals("Ann", playing.byName());
        double in = ben.jukeboxPlaying().elapsed();
        assertTrue(in > -Jukebox.LEAD_IN - 0.5 && in < 0.5, "about to start: " + in);

        // a second one waits its turn
        ann.jukeboxPlay("another song.mp3");
        w = answer(ann, ben);
        assertEquals("Up next: another song.mp3  -1 token", w.why());
        run(3, () -> ben.jukebox().waiting() == 1, ann, ben);
        assertEquals("another song.mp3", ben.jukebox().queue().get(0).title());

        // Ben has no tokens: he cannot play one or skip one, and nothing changes
        ben.jukeboxPlay("jukebox/Song.mp3");
        w = answer(ben, ann);
        assertEquals(Protocol.WALLET_BALANCE, w.kind());
        assertEquals("A song takes 1 token, and you have none.", w.why());
        ben.jukeboxSkip(playing.number());
        w = answer(ben, ann);
        assertEquals("Skipping a song takes 1 token, and you have none.", w.why());
        ben.jukeboxPlay("../host/accounts.mp3");
        w = answer(ben, ann);
        assertEquals("That song is not on this jukebox.", w.why());
        assertEquals(0, ben.wallet().tokens());
        assertEquals("Song.mp3", ann.jukebox().playing().title());

        // Ann skips the song playing: a token, and the next one starts
        ann.jukeboxSkip(playing.number());
        w = answer(ann, ben);
        assertEquals(Protocol.WALLET_JUKEBOX, w.kind(), w.why());
        assertEquals("Skipped Song.mp3  -1 token", w.why());
        assertEquals(0, w.tokens());
        run(3, () -> ben.jukebox().playing() != null && ben.jukebox().playing().title().equals("another song.mp3"),
                ann, ben);
        assertEquals(0, ben.jukebox().waiting());

        // now Ann has none either
        ann.jukeboxPlay("jukebox/Song.mp3");
        assertEquals("A song takes 1 token, and you have none.", answer(ann, ben).why());

        // it plays to its end (the lead-in and about 4 seconds), and the jukebox goes quiet
        run(12, () -> ben.jukebox().playing() == null, ann, ben);
        assertNull(ben.jukebox().playing());
        assertNull(ann.jukeboxPlaying());

        // the tokens are spent for good: kept so on the host
        server.close();
        run(5, () -> ann.ended() != null, ann, ben);
        assertEquals(0, Vault.open(folder).find("Ann").tokens());
    }
}
