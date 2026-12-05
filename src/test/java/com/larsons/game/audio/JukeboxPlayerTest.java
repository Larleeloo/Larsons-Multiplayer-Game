package com.larsons.game.audio;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The jukebox's song as a player's game plays it: not before the host's lead-in is over, then to
 * its end and not again; joined part-way, from there and faded in; skipped, faded out before the
 * next comes in; a file this game has not got, or cannot read, simply not heard. Runs without an
 * audio device (the mixer goes quiet, and the player keeps its time and fades all the same).
 */
@Timeout(60)
class JukeboxPlayerTest {

    @TempDir
    Path dir;

    @BeforeEach
    @AfterEach
    void quiet() {
        JukeboxPlayer.reset();
    }

    /** A stereo tone, {@code seconds} long, as a WAV file (the jukebox reads what the sound loader reads). */
    private Path tone(String name, double seconds) throws IOException {
        Path file = dir.resolve(name);
        int frames = (int) Math.round(seconds * 44100);
        byte[] pcm = new byte[frames * 4];
        for (int i = 0; i < frames; i++) {
            short s = (short) (Math.sin(2 * Math.PI * 330 * i / 44100) * 3000);
            for (int c = 0; c < 2; c++) {
                pcm[i * 4 + c * 2] = (byte) s;
                pcm[i * 4 + c * 2 + 1] = (byte) (s >> 8);
            }
        }
        AudioFormat f = new AudioFormat(44100, 16, 2, true, false);
        try (AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(pcm), f, frames)) {
            AudioSystem.write(in, AudioFileFormat.Type.WAVE, file.toFile());
        }
        return file;
    }

    /** The game's frames for up to {@code seconds} (the player keeps the host's time by the clock), until {@code done}. */
    private static boolean frames(double seconds, BooleanSupplier done) {
        long end = System.nanoTime() + (long) (seconds * 1e9), last = System.nanoTime();
        while (System.nanoTime() < end) {
            long now = System.nanoTime();
            JukeboxPlayer.update((now - last) / 1e9);
            last = now;
            if (done.getAsBoolean()) return true;
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return done.getAsBoolean();
    }

    private static long in(double seconds) {
        return System.nanoTime() + (long) (seconds * 1e9);
    }

    @Test
    void aSongStartsWhenTheHostSaysAndPlaysToItsEndOnce() throws IOException {
        Path song = tone("song.wav", 1.5);
        long start = in(0.6);                               // (the lead-in: every player's game reads it meanwhile)
        JukeboxPlayer.play(1, song, start);
        assertFalse(frames(0.4, JukeboxPlayer::sounding), "not before its first moment");
        assertTrue(frames(3, JukeboxPlayer::sounding), "then it starts");
        assertTrue(System.nanoTime() >= start);
        assertEquals(1, JukeboxPlayer.current());
        assertTrue(JukeboxPlayer.volume() > 0);
        assertTrue(frames(4, () -> !JukeboxPlayer.sounding()), "it plays to its end and stops");
        // the host's word on it is the same until its clock moves on: it is not played again meanwhile
        JukeboxPlayer.play(1, song, start);
        assertFalse(frames(0.6, JukeboxPlayer::sounding));
    }

    @Test
    void joinedPartWayItStartsThereAndFadesIn() throws IOException {
        Path song = tone("long.wav", 10);
        JukeboxPlayer.play(1, song, in(-4));               // four seconds in when this player walked in
        assertTrue(frames(3, JukeboxPlayer::sounding));
        double first = JukeboxPlayer.volume();
        frames(0.4, () -> false);
        assertTrue(JukeboxPlayer.volume() > first, "fading in: " + first + " then " + JukeboxPlayer.volume());

        // nearly over already: not started at all
        JukeboxPlayer.reset();
        JukeboxPlayer.play(2, song, in(-9.8));
        assertFalse(frames(1, JukeboxPlayer::sounding));
    }

    @Test
    void aSkippedSongFadesOutBeforeTheNextComesIn() throws IOException {
        Path a = tone("a.wav", 8), b = tone("b.wav", 8);
        JukeboxPlayer.play(1, a, in(0));
        JukeboxPlayer.next(2, b);
        assertTrue(frames(3, JukeboxPlayer::sounding));
        double full = JukeboxPlayer.volume();
        assertTrue(full > 0);

        // skipped: the host's next song starts after its lead-in, and this one fades out meanwhile
        JukeboxPlayer.play(2, b, in(1.5));
        frames(0.5, () -> false);
        assertEquals(1, JukeboxPlayer.current(), "still fading out");
        assertTrue(JukeboxPlayer.volume() < full);
        assertTrue(frames(4, () -> JukeboxPlayer.current() == 2), "then the next one");

        // the lobby left, or the jukebox gone quiet: faded out
        JukeboxPlayer.stop();
        assertTrue(JukeboxPlayer.sounding(), "fading, not cut");
        assertTrue(frames(JukeboxPlayer.FADE_OUT + 1, () -> !JukeboxPlayer.sounding()));
    }

    @Test
    void aSongThisGameHasNotGotOrCannotReadIsNotHeard() throws IOException {
        JukeboxPlayer.play(1, dir.resolve("missing.mp3"), in(0));
        assertFalse(frames(1, JukeboxPlayer::sounding));
        Path junk = Files.write(dir.resolve("junk.mp3"), "not music at all".repeat(50).getBytes());
        JukeboxPlayer.play(2, junk, in(0));
        assertFalse(frames(1, JukeboxPlayer::sounding));
        // and the next one that can be heard still is
        JukeboxPlayer.play(3, tone("fine.wav", 3), in(0));
        assertTrue(frames(3, JukeboxPlayer::sounding));
    }
}
