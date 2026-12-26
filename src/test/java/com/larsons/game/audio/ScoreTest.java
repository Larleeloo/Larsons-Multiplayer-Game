package com.larsons.game.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The looter-shooter's music in layers: they are all there, they stay in step, and one comes in and goes again without a jump. */
@Timeout(60)
class ScoreTest {

    private static final int BLOCK = 512, RATE = SoundMixer.SAMPLE_RATE;

    private static byte[] file(String key) throws IOException {
        return Files.readAllBytes(Path.of("assets", "sounds").resolve(key + ".mp3"));
    }

    @Test
    void everyLayerIsThereAndAllOfAPieceAreAsLong() throws IOException {
        for (Score.Piece p : Score.Piece.values()) {
            long length = 0;
            for (String l : p.layers) {
                String key = p.key(l);
                Mp3Decoder.Stream s = new Mp3Decoder.Stream(file(key));
                assertEquals(RATE, s.sampleRate(), key);
                if (length == 0) length = s.length();
                assertEquals(length, s.length(), key + " is as long as the others of its piece");
                assertEquals(SoundCategory.MUSIC, SoundKeys.categoryOf(key));
                assertTrue(SoundKeys.isLooping(key), key);
                assertTrue(SoundKeys.layer(Path.of(key).getFileName() + ".mp3"), key);
            }
            assertTrue(length > 60 * RATE, p + " takes " + length / RATE + " s");
        }
        for (String s : SoundKeys.SCORE_ONCE) {
            String key = SoundKeys.shooter(s);
            assertTrue(Mp3Decoder.seconds(file(key)) > 4, key);
            assertEquals(SoundCategory.MUSIC, SoundKeys.categoryOf(key));
            assertFalse(SoundKeys.isLooping(key), key);
            assertFalse(SoundKeys.layer(s + ".mp3"), key);
        }
    }

    /** What {@code p} gives in the next {@code n} samples. */
    private static float[] hears(Score.Playing p, int n) {
        float[] all = new float[2 * n], out = new float[2 * BLOCK];
        for (int at = 0; at < n; at += BLOCK) {
            p.fill();
            p.next(out);
            System.arraycopy(out, 0, all, 2 * at, Math.min(2 * BLOCK, 2 * (n - at)));
        }
        return all;
    }

    @Test
    void whatIsHeardIsItsLayersInStepEachAsLoudAsItIsWanted() throws IOException {
        double from = 12.5;
        Score.Playing p = new Score.Playing(Score.Piece.GATE, from);
        p.wants = new float[]{1, 0.5f, 0};
        PcmClip bed = Mp3Decoder.decode(file(Score.Piece.GATE.key("bed"))), quiet = Mp3Decoder.decode(file(Score.Piece.GATE.key("quiet")));
        // by now it has faded in; and it goes round at the end of the piece, all of it at once
        int begins = 400 * BLOCK, n = bed.frames();
        hears(p, begins);
        float[] out = hears(p, n);
        for (int i = 0; i < n; i++) {
            int at = (int) ((from * RATE + begins + i) % n);
            for (int c = 0; c < 2; c++) {
                double is = (bed.samples()[2 * at + c] + 0.25 * quiet.samples()[2 * at + c]) / 32768;
                assertEquals(is, out[2 * i + c], 1e-4, "at " + at);
            }
        }
    }

    @Test
    void aLayerThatIsWantedComesInAndGoesAgain() {
        Score.Playing p = new Score.Playing(Score.Piece.STONE, 0);
        assertEquals(0, loud(hears(p, 2 * RATE)), "nothing is wanted of it");
        p.wants = new float[]{0, 0, 0, 1, 0};
        double begins = loud(hears(p, RATE / 2)), there = loud(hears(p, 6 * RATE));
        assertTrue(begins < 0.35 * there, begins + " to begin with, and then " + there);
        assertTrue(there > 0.02, "" + there);
        p.wants = new float[5];
        double goes = loud(hears(p, 2 * RATE));
        assertTrue(goes > 0.3 * there, "it does not break off: " + goes + " of " + there);
        hears(p, 5 * RATE);
        assertEquals(0, loud(hears(p, RATE)), "and then it is gone");
    }

    @Test
    void whatIsNotReadyInTimeIsSilenceAndIsNotSkipped() {
        Score.Playing p = new Score.Playing(Score.Piece.STONE, 0), late = new Score.Playing(Score.Piece.STONE, 0);
        p.wants = late.wants = new float[]{1, 0, 0, 0, 0};
        float[] out = new float[2 * BLOCK], is = hears(p, 4 * BLOCK);
        late.next(out);
        assertEquals(0, loud(out));
        float[] then = hears(late, 4 * BLOCK);
        assertArrayEquals(is, then);
    }

    @Test
    void onePieceGoesAsTheNextComes() throws InterruptedException {
        try (Score s = new Score()) {
            assertNull(s.piece());
            s.play(Score.Piece.STONE);
            s.wants("drums", 1);
            s.wants("what it does not have", 1);
            Score.Playing first = s.playing().get(0);
            assertEquals(1, first.wants[3]);
            s.play(Score.Piece.STONE);
            assertEquals(1, s.playing().size(), "it is played already");
            s.play(Score.Piece.SKY);
            assertEquals(Score.Piece.SKY, s.piece());
            assertEquals(2, s.playing().size());
            assertEquals(1, first.wants[3], "what goes is left alone");
            for (int i = 0; i < 500 && s.playing().size() > 1; i++) {
                s.update();
                Thread.sleep(10);
            }
            assertEquals(1, s.playing().size());
            assertEquals(Score.Piece.SKY, s.playing().get(0).piece);
            s.play(null);
            assertNull(s.piece());
            s.close();
            assertTrue(s.playing().isEmpty());
            // and it can begin anew
            s.play(Score.Piece.GATE);
            assertEquals(Score.Piece.GATE, s.piece());
        }
    }

    private static double loud(float[] x) {
        double sum = 0;
        for (float v : x) sum += v * v;
        return Math.sqrt(sum / x.length);
    }
}
