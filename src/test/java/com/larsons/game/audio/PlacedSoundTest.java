package com.larsons.game.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sounds that come from a place in the world: the ear that is turned towards one hears it first and most, a wall makes it dull, it
 * glides as the head turns; what a room makes of it ({@link Echo}) lasts as long as it is said to, and no longer; and a sound's
 * takes are found beside it.
 */
@Timeout(60)
class PlacedSoundTest {

    private static final int RATE = SoundMixer.SAMPLE_RATE;

    /** A clip of {@code frames} frames that has {@code of} in it. */
    private static PcmClip clip(int frames, java.util.function.IntToDoubleFunction of) {
        short[] s = new short[frames * 2];
        for (int i = 0; i < frames; i++) s[2 * i] = s[2 * i + 1] = (short) Math.round(32767 * of.applyAsDouble(i));
        return new PcmClip(s, 2, RATE);
    }

    private static PcmClip tone(double hz) {
        return clip(RATE, i -> 0.5 * Math.sin(2 * Math.PI * hz * i / RATE));
    }

    /** What {@code v} is heard as for {@code seconds}, left and right in turn; and what goes to the walls into {@code walls}. */
    private static float[] heard(SoundMixer.Voice v, double seconds, float[][] walls) {
        int block = 512, n = (int) (seconds * RATE / block);
        float[] all = new float[2 * n * block];
        walls[0] = new float[n * block];
        for (int i = 0; i < n; i++) {
            float[] mix = new float[2 * block], to = new float[block];
            SoundMixer.render(v, 1, mix, to);
            System.arraycopy(mix, 0, all, 2 * i * block, 2 * block);
            System.arraycopy(to, 0, walls[0], i * block, block);
        }
        return all;
    }

    /** How loud one ear's part of {@code x} is from {@code from} to {@code to} seconds. */
    private static double loud(float[] x, int ear, double from, double to) {
        double sum = 0;
        int a = (int) (from * RATE), b = Math.min(x.length / 2, (int) (to * RATE));
        for (int i = a; i < b; i++) sum += x[2 * i + ear] * x[2 * i + ear];
        return Math.sqrt(sum / Math.max(1, b - a));
    }

    private static SoundMixer.Voice voice(PcmClip clip, boolean loop) {
        return new SoundMixer.Voice(clip, 1, 1, 0, loop, 0);
    }

    private static int first(float[] x, int ear) {
        for (int i = 0; i < x.length / 2; i++) if (Math.abs(x[2 * i + ear]) > 0.01) return i;
        return -1;
    }

    @Test
    void theNearerEarHearsItFirstAndMost() {
        PcmClip tick = clip(400, i -> i < 20 ? 0.9 : 0);
        float[] right = heard(voice(tick, false).placed(1, 0, 0, SoundMixer.CLEAR), 0.05, new float[1][]), left = heard(voice(tick, false).placed(-1, 0, 0, SoundMixer.CLEAR), 0.05, new float[1][]);
        int late = first(right, 0) - first(right, 1);
        assertTrue(late > 0.0004 * RATE && late < 0.0009 * RATE, "a head is " + late + " samples wide");
        assertEquals(late, first(left, 1) - first(left, 0));
        // the high notes are kept from the far ear, the low ones are not
        double[] shadow = new double[2];
        for (int i = 0; i < 2; i++) {
            float[] x = heard(voice(tone(i == 0 ? 150 : 6000), false).placed(1, 0, 0, SoundMixer.CLEAR), 0.5, new float[1][]);
            shadow[i] = loud(x, 0, 0.1, 0.4) / loud(x, 1, 0.1, 0.4);
        }
        assertTrue(shadow[1] < 0.6 * shadow[0], shadow[0] + " " + shadow[1]);
        // and in front it is the same in both
        float[] x = heard(voice(tone(900), false).placed(0, 0, 0, SoundMixer.CLEAR), 0.5, new float[1][]);
        assertEquals(loud(x, 0, 0.1, 0.4), loud(x, 1, 0.1, 0.4), 1e-6);
    }

    @Test
    void aWallTakesTheHighNotes() {
        double[] left = new double[2];
        for (int i = 0; i < 2; i++) {
            PcmClip c = tone(i == 0 ? 200 : 5000);
            left[i] = loud(heard(voice(c, false).placed(0, 0, 0, 800), 0.5, new float[1][]), 0, 0.1, 0.4) / loud(heard(voice(c, false).placed(0, 0, 0, SoundMixer.CLEAR), 0.5, new float[1][]), 0, 0.1, 0.4);
        }
        assertTrue(left[0] > 0.85, "deep: " + left[0]);
        assertTrue(left[1] < 0.10, "high: " + left[1]);
    }

    @Test
    void whatGoesToTheWallsIsNotDulledAndCanBeAllThereIs() {
        SoundMixer.Voice v = voice(tone(3000), false).placed(0.4, 0, 0.5, 500);
        v.setVolume(0);
        float[][] walls = new float[1][];
        float[] x = heard(v, 0.4, walls);
        assertEquals(0, loud(x, 0, 0, 0.4), 1e-9);
        double sum = 0;
        for (float w : walls[0]) sum += w * w;
        assertEquals(0.5 * 0.5 / Math.sqrt(2), Math.sqrt(sum / walls[0].length), 0.01);
    }

    @Test
    void itGoesRoundWithoutAGapAndGlidesWhenTheHeadTurns() {
        // (a whole number of turns in the clip, so that its end is its beginning)
        SoundMixer.Voice v = voice(tone(441), true).placed(-1, 0, 0, SoundMixer.CLEAR);
        float[] x = heard(v, 1.5, new float[1][]);
        double most = 0;
        for (int i = (int) (0.05 * RATE); i < x.length / 2 - 1; i++) most = Math.max(most, Math.abs(x[2 * i + 2] - x[2 * i]));
        double step = 2 * Math.PI * 441 / RATE * 0.5;
        assertTrue(most < step * 1.1, "it jumps by " + most + " where a step is " + step);
        v.placed(1, 0, 0, SoundMixer.CLEAR);
        x = heard(v, 0.3, new float[1][]);
        most = 0;
        for (int i = 0; i < x.length / 2 - 1; i++) most = Math.max(most, Math.max(Math.abs(x[2 * i + 2] - x[2 * i]), Math.abs(x[2 * i + 3] - x[2 * i + 1])));
        assertTrue(most < step * 1.6, "it jumps by " + most + " as the head turns");
    }

    /** What {@code r} answers to one tick, {@code seconds} of it. */
    private static float[] answer(Echo.Room r, double seconds) {
        Echo e = new Echo();
        int block = 512, n = (int) (seconds * RATE / block);
        float[] all = new float[2 * n * block];
        for (int i = 0; i < n; i++) {
            float[] in = new float[block], out = new float[2 * block];
            if (i == 0) in[0] = 1;
            e.answer(r, in, out);
            System.arraycopy(out, 0, all, 2 * i * block, 2 * block);
        }
        return all;
    }

    @Test
    void aVaultRingsForAsLongAsItIsSaidTo() {
        float[] x = answer(new Echo.Room(15, 2.3, 3800, 0.30, 0.30), 4);
        // 60 dB less after 2.3 s: from 0.3 s to 1.3 s it is about 26 dB
        double fall = 20 * Math.log10(loud(x, 0, 0.25, 0.35) / loud(x, 0, 1.25, 1.35));
        assertTrue(fall > 20 && fall < 36, "it falls by " + fall + " dB a second");
        assertTrue(loud(x, 0, 3.6, 3.9) < 2e-5, "and then it is silent");
        // both ears hear the same room, but not the same sound
        double same = 0, a = 0, b = 0;
        for (int i = (int) (0.2 * RATE); i < RATE; i++) {
            same += x[2 * i] * x[2 * i + 1];
            a += x[2 * i] * x[2 * i];
            b += x[2 * i + 1] * x[2 * i + 1];
        }
        assertTrue(Math.abs(same / Math.sqrt(a * b)) < 0.7);
        assertEquals(1, Math.sqrt(a / b), 0.35);
    }

    @Test
    void outsideOneHearsWhatComesBackFromFarOff() {
        float[] x = answer(new Echo.Room(26, 1.2, 1800, 0.05, 0.02, new double[]{0.5, 0.5, -1}), 1.5);
        assertTrue(loud(x, 0, 0.495, 0.53) > 6 * loud(x, 0, 0.40, 0.48), "the chapel answers after half a second");
        assertTrue(loud(x, 0, 0.495, 0.53) > 3 * loud(x, 1, 0.495, 0.53), "from the left");
    }

    @Test
    void withoutARoomNothingComesBack() {
        Echo e = new Echo();
        float[] in = new float[512], out = new float[1024];
        in[0] = 1;
        e.answer(null, in, out);
        assertArrayEquals(new float[1024], out);
    }

    @Test
    void whatIsTooLoudIsPressedTogetherAndNeverPastTheEnd() {
        assertEquals(0.5f, SoundMixer.held(0.5f));
        assertEquals(-0.8f, SoundMixer.held(-0.8f));
        float last = 0;
        for (float x = 0; x < 6; x += 0.01f) {
            float y = SoundMixer.held(x);
            assertTrue(y >= last && y <= 1);
            assertEquals(-y, SoundMixer.held(-x));
            last = y;
        }
    }

    @Test
    void aSoundsOtherTakesLieBesideIt(@TempDir Path dir) throws IOException {
        for (String n : List.of("step.mp3", "step_2.mp3", "step_3.mp3", "step_5.mp3", "step_stone.mp3")) Files.writeString(dir.resolve(n), "");
        assertEquals(List.of(dir.resolve("step_2.mp3"), dir.resolve("step_3.mp3")), SoundPack.takes(dir.resolve("step.mp3")), "as far as they are numbered one by one");
        assertEquals(List.of(), SoundPack.takes(dir.resolve("step_stone.mp3")));
        assertEquals(List.of(), SoundPack.takes(dir.resolve("step")));
        // the looter-shooter's: every one of them can be played
        Path pack = Path.of("assets/sounds/looter_shooter");
        int takes = 0;
        for (String s : SoundKeys.SHOOTER_SOUNDS) for (Path p : SoundPack.takes(pack.resolve(s + ".mp3"))) {
            assertTrue(SoundLoader.load(p).frames() > RATE / 10, p + " is a sound");
            takes++;
        }
        assertTrue(takes > 100, takes + " more takes of them");
    }
}
