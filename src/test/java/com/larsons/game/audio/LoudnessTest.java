package com.larsons.game.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The jukebox plays a song dropped into its folder as loud as the arcade's own: the meter reads
 * what the standard's own test signals should read, the arcade's songs are where they were mastered
 * to, and a song's gain turns a loud one down and a quiet one up a little, never into clipping.
 */
@Timeout(60)
class LoudnessTest {

    /** A sine of {@code hz} at {@code dbfs} (its peak) on both channels, {@code seconds} long. */
    static PcmClip sine(double hz, double dbfs, double seconds, int rate) {
        int frames = (int) (seconds * rate);
        short[] s = new short[frames * 2];
        double a = Math.pow(10, dbfs / 20) * 32767;
        for (int f = 0; f < frames; f++) {
            short v = (short) Math.round(a * Math.sin(2 * Math.PI * hz * f / rate));
            s[2 * f] = v;
            s[2 * f + 1] = v;
        }
        return new PcmClip(s, 2, rate);
    }

    /** EBU Tech 3341's first test: a 1 kHz sine at -23 dBFS on both channels reads -23.0 LUFS. */
    @Test
    void theStandardsOwnSignalReadsAsItShould() {
        assertEquals(-23.0, Loudness.lufs(sine(1000, -23, 20, 48000)), 0.1);
        assertEquals(-23.0, Loudness.lufs(sine(1000, -23, 20, 44100)), 0.1);
        assertEquals(-33.0, Loudness.lufs(sine(1000, -33, 20, 44100)), 0.1);
        // the K-weighting: deep bass counts for less, the top for more
        assertTrue(Loudness.lufs(sine(30, -23, 10, 44100)) < -24);
        assertTrue(Loudness.lufs(sine(5000, -23, 10, 44100)) > -22);
        // silence is not loud at all
        assertTrue(Loudness.lufs(new PcmClip(new short[88200], 2, 44100)) < -70);
        assertTrue(Loudness.lufs(PcmClip.SILENCE) < -70);
    }

    @Test
    void theArcadesOwnSongsAreAtItsLevel() throws IOException {
        for (String id : new String[]{"two_candles", "clockwork_heart", "sky_portals"}) {
            PcmClip song = Mp3Decoder.decode(Files.readAllBytes(Path.of("assets/sounds/music/" + id + ".mp3")));
            double l = Loudness.lufs(song);
            assertEquals(Loudness.ARCADE, l, 0.75, id);
            double g = Loudness.gain(song);
            assertTrue(g > 0.9 && g < 1.1, id + " is played much as it is: " + g);
        }
    }

    @Test
    void aLoudSongIsTurnedDownAndAQuietOneUpALittle() {
        // as loud as songs are often made: turned down to the arcade's level
        PcmClip loud = sine(1000, -9, 10, 44100);
        double g = Loudness.gain(loud);
        assertEquals(Math.pow(10, (Loudness.ARCADE - Loudness.lufs(loud)) / 20), g, 1e-9);
        assertTrue(g < 0.3, "turned down: " + g);

        // very quiet: turned up only so far
        assertEquals(Loudness.MOST_UP, Loudness.gain(sine(1000, -45, 10, 44100)), 1e-9);

        // quiet, but with a loud moment: turned up no further than that moment can go
        PcmClip spiky = sine(1000, -35, 10, 44100);
        spiky.samples()[1000] = (short) (0.9 * 32767);
        double s = Loudness.gain(spiky);
        assertEquals(Loudness.PEAK / Loudness.peak(spiky), s, 1e-6);
        assertTrue(s * Loudness.peak(spiky) <= Loudness.PEAK + 1e-9);

        // nothing to hear: left as it is
        assertEquals(1, Loudness.gain(PcmClip.SILENCE));
    }
}
