package com.larsons.game.audio;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The arcade's sounds: every one it plays has a file in {@code assets/sounds},
 * and each key falls back, is filed and is turned up or down as it was when
 * the catalogue was Larson's Game's; the pack's storage, the songs. (That
 * whole catalogue, and the test of it this one is cut from, are in {@code
 * larsons unfinished game/}.)
 */
class SoundKeysTest {

    /** The repository's sound pack (the tests run in the project folder). */
    private static final Path PACK = Path.of("assets", "sounds");

    @AfterEach
    void restore() {
        SoundPack.useDir(PACK);
        Sounds.useStore(null);
        Sounds.clear();
    }

    /** Every key the arcade plays: the interface's, each body's movement and voice, and the songs. */
    private static List<String> arcadeKeys() {
        List<String> keys = new ArrayList<>();
        for (String s : SoundKeys.UI_SOUNDS) keys.add(SoundKeys.ui(s));
        for (String body : SoundKeys.BODIES) {
            for (String s : SoundKeys.MOVEMENT_SOUNDS) keys.add(SoundKeys.player(body, s));
            for (String s : SoundKeys.VOICE_SOUNDS) keys.add(SoundKeys.player(body, s));
        }
        keys.addAll(Songs.keys());
        return keys;
    }

    @Test
    void everySoundTheArcadePlaysHasAFile() {
        for (String key : arcadeKeys()) {
            boolean found = false;
            for (String p : SoundKeys.paths(key)) found |= Files.isRegularFile(PACK.resolve(p + ".mp3"));
            assertTrue(found, key + ": none of " + SoundKeys.paths(key) + " is in " + PACK);
        }
    }

    @Test
    void aBodysSoundFallsBackToBothBodiesAndAFootstepToAnyFootstep() {
        assertEquals(List.of("player/masculine/land", "player/land"), SoundKeys.chain("player/masculine/land"));
        assertEquals(List.of("player/feminine/jump", "player/jump"), SoundKeys.chain("player/feminine/jump"));
        assertEquals(List.of("player/feminine/emote_laugh", "player/emote_laugh"),
                SoundKeys.chain("player/feminine/emote_laugh"));
        assertEquals(List.of("player/feminine/footstep_stone", "player/footstep_stone", "player/feminine/footstep",
                "player/footstep"), SoundKeys.chain("player/feminine/footstep_stone"));
        assertEquals(List.of("ui/click"), SoundKeys.chain("ui/click"));
        assertEquals(List.of("music/copper_hearts"), SoundKeys.chain("music/copper_hearts"));
        assertEquals("player/masculine/emote_cry.mp3", SoundKeys.preferredFile("player/masculine/emote_cry"));
    }

    @Test
    void eachSoundIsTurnedUpOrDownWithItsKind() {
        assertEquals(SoundCategory.MOVEMENT, SoundKeys.categoryOf("player/feminine/footstep_stone"));
        assertEquals(SoundCategory.MOVEMENT, SoundKeys.categoryOf("player/masculine/jump"));
        assertEquals(SoundCategory.MOVEMENT, SoundKeys.categoryOf("player/masculine/land"));
        assertEquals(SoundCategory.VOICES, SoundKeys.categoryOf("player/feminine/emote_surprise"));
        assertEquals(SoundCategory.INTERFACE, SoundKeys.categoryOf("ui/hover"));
        assertEquals(SoundCategory.MUSIC, SoundKeys.categoryOf("music/two_candles"));
    }

    @Test
    void onlyTheSongsLoopAndWhatIsHeardAllTheTimeInTheLooterShooter() {
        for (String key : arcadeKeys()) {
            boolean layer = Arrays.stream(Score.Piece.values()).anyMatch(p -> p.layers.stream().anyMatch(l -> p.key(l).equals(key)));
            assertEquals(key.startsWith("music/") || layer || SoundKeys.SHOOTER_HELD.stream().anyMatch(s -> SoundKeys.shooter(s).equals(key)), SoundKeys.isLooping(key), key);
        }
        assertTrue(SoundKeys.SHOOTER_SOUNDS.containsAll(SoundKeys.SHOOTER_HELD));
    }

    @Test
    void theCatalogueIsTheArcadesFolders() {
        assertEquals(List.of("player", "player/feminine", "player/masculine", "ui", "music", "air_hockey",
                "claw_machine", "pinball", "looter_shooter"), SoundKeys.folders());
        for (SoundKeys.Entry e : SoundKeys.all()) {
            assertTrue(SoundKeys.folders().contains(e.folder()), e.key() + " in " + e.folder());
        }
        // the air hockey table's own, in the games' category: each a file of its own, none falling back
        for (String sound : SoundKeys.AIR_HOCKEY_SOUNDS) {
            String key = SoundKeys.airHockey(sound);
            assertEquals("air_hockey/" + sound, SoundKeys.file(key));
            assertEquals(List.of(key), SoundKeys.chain(key));
            assertEquals(SoundCategory.WORLD, SoundKeys.categoryOf(key));
            assertTrue(Files.isRegularFile(PACK.resolve(key + ".mp3")), key + " has its placeholder");
        }
        // and the claw machine's, the same way
        for (String sound : SoundKeys.CLAW_MACHINE_SOUNDS) {
            String key = SoundKeys.clawMachine(sound);
            assertEquals("claw_machine/" + sound, SoundKeys.file(key));
            assertEquals(List.of(key), SoundKeys.chain(key));
            assertEquals(SoundCategory.WORLD, SoundKeys.categoryOf(key));
            assertTrue(Files.isRegularFile(PACK.resolve(key + ".mp3")), key + " has its placeholder");
        }
        // and the pinball tables'
        for (String sound : SoundKeys.PINBALL_SOUNDS) {
            String key = SoundKeys.pinball(sound);
            assertEquals("pinball/" + sound, SoundKeys.file(key));
            assertEquals(List.of(key), SoundKeys.chain(key));
            assertEquals(SoundCategory.WORLD, SoundKeys.categoryOf(key));
            assertTrue(Files.isRegularFile(PACK.resolve(key + ".mp3")), key + " has its placeholder");
        }
        // and the looter-shooter's
        for (String sound : SoundKeys.SHOOTER_SOUNDS) {
            String key = SoundKeys.shooter(sound);
            assertEquals("looter_shooter/" + sound, SoundKeys.file(key));
            assertEquals(List.of(key), SoundKeys.chain(key));
            assertEquals(SoundCategory.WORLD, SoundKeys.categoryOf(key));
            assertTrue(Files.isRegularFile(PACK.resolve(key + ".mp3")), key + " has its file");
        }
        assertEquals("feminine", SoundKeys.bodyOf(null));
        assertEquals("masculine", SoundKeys.bodyOf("masculine"));
        assertEquals("masculine", SoundKeys.bodyOf("masculine_lh"));
    }

    @Test
    void twentySongsOfTheGamesOwnAndNoCovers() {
        assertEquals(20, Songs.ALL.size());
        for (Songs.Song s : Songs.ALL) assertFalse(s.about().isBlank(), s.id());
        for (String cover : List.of("dream_on", "wonderwall", "thunder", "espresso", "we_are_the_champions"))
            assertNull(Songs.byId(cover), cover);
    }

    @Test
    void aPlaylistIsItsSongsInTurnAndKeptAsTheirIds() {
        Songs.Song a = Songs.byId("copper_hearts"), b = Songs.byId("tavern_lights");
        String choice = Songs.choice(List.of(a, b));
        assertEquals("copper_hearts,tavern_lights", choice);
        assertEquals(List.of(a, b), Songs.playlist(choice));
        assertTrue(Songs.isPlaylist(choice));
        assertFalse(Songs.isPlaylist("copper_hearts"));
        assertFalse(Songs.isPlaylist(Songs.SHUFFLE));
        assertEquals("copper_hearts", Songs.choice(List.of(a)), "one song is just its id");
        assertEquals(Songs.NONE, Songs.choice(List.of()));
        assertEquals(List.of(a), Songs.playlist("lost_song,copper_hearts"), "songs this game does not have are left out");
        assertTrue(Songs.playlist(Songs.SHUFFLE).isEmpty());
    }

    @Test
    void thePlayersOwnFileBeatsTheGamesAndMutingSilencesWhatSharesIt(@TempDir Path dir) throws IOException {
        Path pack = dir.resolve("pack"), config = dir.resolve("config");
        Files.createDirectories(pack.resolve("player/feminine"));
        Files.createDirectories(config);
        Files.write(pack.resolve("player/land.mp3"), new byte[]{1});
        Path mine = Files.write(dir.resolve("my_landing.mp3"), new byte[]{1});
        Path hers = Files.write(dir.resolve("her_landing.wav"), new byte[]{1});
        SoundPack.useDir(pack);
        Sounds.useStore(config);

        Sounds.Resolution r = Sounds.describe("player/feminine/land");
        assertEquals(Sounds.Source.PACK, r.source());
        assertEquals("player/land", r.level());
        assertTrue(r.shared("player/feminine/land"));

        Sounds.choose("player/land", mine);   // the shared landing: both bodies
        assertEquals(Sounds.Source.FILE, Sounds.sourceOf("player/feminine/land"));
        assertEquals(mine.toAbsolutePath(), Sounds.describe("player/masculine/land").file());
        Sounds.choose("player/feminine/land", hers);
        assertEquals(hers.toAbsolutePath(), Sounds.describe("player/feminine/land").file());
        assertEquals(mine.toAbsolutePath(), Sounds.describe("player/masculine/land").file());

        Sounds.mute("player/land");
        assertEquals(Sounds.Source.MUTED, Sounds.sourceOf("player/masculine/land"));
        assertEquals(Sounds.Source.FILE, Sounds.sourceOf("player/feminine/land"), "her own still plays");

        assertTrue(Files.isRegularFile(config.resolve(SoundStore.FILE_NAME)), "saved as it was made");
        Sounds.clear();
        Sounds.load();
        assertEquals(Sounds.Source.MUTED, Sounds.sourceOf("player/masculine/land"), "kept for next time");

        Sounds.reset("player/land");
        assertEquals(Sounds.Source.PACK, Sounds.sourceOf("player/masculine/land"));
        Sounds.reset("player/feminine/land");
        assertNull(Sounds.get("player/feminine/land"));
        assertEquals(Sounds.Source.PACK, Sounds.sourceOf("player/feminine/land"));
    }

    @Test
    void theRepositorysSoundsAreThereForEveryListedRowAndDecodeGaplessly() {
        for (SoundKeys.Entry e : SoundKeys.all()) {
            if (!e.listed()) continue;
            assertEquals(Sounds.Source.PACK, Sounds.sourceOf(e.key()), e.key() + " has no file in assets/sounds");
        }
        // the encoder's delay and padding are trimmed: a sound is exactly as long as it was made
        PcmClip click = Mp3Decoder.decode(readPack("ui/click.mp3"));
        assertEquals(Math.round(0.06 * 44100), click.frames());
        // the songs: stereo, at least a minute, each played once through with its last chord left to ring out
        // (Farewell, Fair Moon exactly its 40 bars of 4/4 at 74 bpm and two and a half seconds of ring), down to
        // silence: no click as one ends and the next begins
        assertEquals(Math.round((40 * 4 * 60.0 / 74 + 2.5) * 44100),
                Mp3Decoder.decode(readPack("music/farewell_fair_moon.mp3")).frames());
        for (Songs.Song s : Songs.ALL) {
            PcmClip song = Mp3Decoder.decode(readPack("music/" + s.id() + ".mp3"));
            assertEquals(2, song.channels(), s.id());
            assertTrue(song.seconds() > 60, s.id() + " is at least a minute long");
            int n = song.frames();
            for (int c = 0; c < 2; c++) {
                float last = 0;
                for (int i = n - 441; i < n; i++) last = Math.max(last, Math.abs(song.sample(i, c)));
                assertTrue(last < 0.03f, s.id() + " rings out to silence: " + last);
            }
        }
    }

    private static byte[] readPack(String file) {
        try {
            return Files.readAllBytes(PACK.resolve(file));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void aFileInThePackIsFoundTheBodysOwnBeforeTheShared(@TempDir Path dir) throws IOException {
        SoundPack.useDir(dir);
        assertNull(SoundPack.fileFor("player/masculine/land"), "silent until a file is there");
        assertEquals(Sounds.Source.SILENT, Sounds.sourceOf("player/masculine/land"));
        Files.createDirectories(dir.resolve("player/masculine"));
        Files.write(dir.resolve("player/land.mp3"), new byte[]{1});
        SoundPack.reload();
        assertEquals(dir.resolve("player/land.mp3"), SoundPack.fileFor("player/masculine/land"),
                "one file for both bodies' landings");
        Files.write(dir.resolve("player/masculine/land.wav"), new byte[]{1});
        SoundPack.reload();
        assertEquals(dir.resolve("player/masculine/land.wav"), SoundPack.fileFor("player/masculine/land"));
        assertEquals(dir.resolve("player/land.mp3"), SoundPack.fileFor("player/feminine/land"));
        assertEquals(Sounds.Source.PACK, Sounds.sourceOf("player/feminine/land"));
    }

    @Test
    void anOverrideInThePacksSettingsIsKept(@TempDir Path dir) throws IOException {
        SoundPack.useDir(dir);
        SoundPack.scaffold(dir);
        SoundPack.setOverride("ui/click", 0.4, 1.0, true, true);
        SoundPack.reload();
        assertEquals(0.4, SoundPack.playbackFor("ui/click").volume(), 1e-9);
        assertTrue(Files.readString(dir.resolve(SoundPack.CONFIG_FILE)).contains("ui/click"));
    }

    @Test
    void scaffoldingMakesAFolderForEveryObject(@TempDir Path dir) throws IOException {
        SoundPack.scaffold(dir);
        for (String folder : SoundKeys.folders()) assertTrue(Files.isDirectory(dir.resolve(folder)), folder);
        assertTrue(Files.isDirectory(dir.resolve("player/feminine")));
        assertTrue(Files.isDirectory(dir.resolve("player/masculine")));
        assertTrue(Files.readString(dir.resolve(SoundPack.KEYS_FILE)).contains("player/masculine/emote_laugh.mp3"));
        assertTrue(Files.isRegularFile(dir.resolve(SoundKeys.JUKEBOX).resolve(SoundPack.JUKEBOX_NOTE)),
                "the jukebox's folder, ready for songs");
    }

    @Test
    void theRepositorysKeyListAndReadmeAreUpToDate() throws IOException {
        // the game rewrites them when they change; this says when that is due
        assertEquals(SoundPack.keysText(), Files.readString(PACK.resolve(SoundPack.KEYS_FILE)),
                "assets/sounds/SOUND_KEYS.txt is stale: run the game once, or the test's scaffold");
        assertEquals(SoundPack.readmeText(), Files.readString(PACK.resolve(SoundPack.README_FILE)));
        assertEquals(SoundPack.jukeboxNoteText(),
                Files.readString(PACK.resolve(SoundKeys.JUKEBOX).resolve(SoundPack.JUKEBOX_NOTE)));
        for (String folder : SoundKeys.folders()) assertTrue(Files.isDirectory(PACK.resolve(folder)), folder);
    }

    @Test
    void aSoundIsQuieterFartherOffAndPannedToItsSide() {
        double[] here = Sounds.placement(0, 0, 4);
        assertEquals(1, here[0], 1e-9);
        assertEquals(0, here[1], 1e-9);
        double[] right = Sounds.placement(3, 3, 4);
        double[] far = Sounds.placement(-8, 10, 4);
        assertTrue(right[1] > 0.5);
        assertEquals(-1, far[1], 1e-9);
        assertTrue(far[0] < right[0] && right[0] < 1);
    }
}
