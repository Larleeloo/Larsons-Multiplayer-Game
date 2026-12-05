package com.larsons.game.audio;

import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The jukebox's song as this game plays it: the one the host says is playing,
 * from this game's own copy of its file, started where the host's clock has
 * it (so everyone in the lobby hears the same moment of it), at the arcade's
 * loudness ({@link Loudness}), faded in when joined part-way and faded out
 * when skipped.
 *
 * <p>The game says each frame what should play ({@link #play}, or {@link
 * #stop}) and calls {@link #update}; while a song sounds, the game keeps the
 * lobby's own music quiet ({@code mp/Arcade}). A song is decoded on a thread
 * of its own and held in memory only while it plays (a jukebox folder can
 * hold hours of music); the next one in the queue is read in the last seconds
 * of this one ({@link #next}), so one follows the other without a wait.
 */
public final class JukeboxPlayer {

    /** How loud the jukebox plays, of a song at the arcade's loudness: a little over the lobby's music (0.5). */
    public static final double LEVEL = 0.75;
    /** Seconds to fade in (a song joined part-way) and out (a song skipped, or the lobby left). */
    static final double FADE_IN = 1.0, FADE_OUT = 1.2;
    /** How long before a song ends that the next one is read, seconds. */
    static final double READ_AHEAD = 12;

    /** A song read: the host's number for it, its audio (empty: silent), and the gain that sets it at the arcade's level. */
    record Decoded(int number, PcmClip clip, double gain) {}

    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "jukebox-loader");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** The song asked for: the host's number for it (0: none), its file, and when its first moment was ({@link System#nanoTime}). */
    private static int wanted;
    private static Path wantedFile;
    private static long wantedStart;
    /** The next song in the queue, to read ahead (0: none). */
    private static int nextNumber;
    private static Path nextFile;
    /** The song sounding (or fading out): its number, its voice, how far faded in, its gain, length and start. */
    private static int current;
    private static SoundMixer.Voice voice;
    private static double fade, gain, length;
    private static long currentStart;
    /** The song being read, and a song read ahead that is not playing yet. */
    private static Future<Decoded> pending;
    private static int pendingNumber;
    private static Decoded ready;
    /** The last song that could not be played (no audio, sound off) or has played to its end: not started again. */
    private static int done;

    private JukeboxPlayer() {}

    /**
     * Play the host's song {@code number} from {@code file}, its first moment
     * at {@code startNanos} ({@link System#nanoTime}); a song sounding fades
     * out first. Said again every frame it should play.
     */
    public static synchronized void play(int number, Path file, long startNanos) {
        if (number <= 0 || file == null) {
            stop();
            return;
        }
        if (number != wanted) {
            wanted = number;
            wantedFile = file;
        }
        wantedStart = startNanos;
    }

    /** The song after this one in the queue ({@code number} 0 or {@code file} null: none), read in this one's last seconds. */
    public static synchronized void next(int number, Path file) {
        nextNumber = file == null ? 0 : Math.max(0, number);
        nextFile = file;
    }

    /** Nothing from the jukebox: the song sounding fades out. */
    public static synchronized void stop() {
        wanted = 0;
        wantedFile = null;
        nextNumber = 0;
        nextFile = null;
        done = 0;
    }

    /** Whether a song of the jukebox's is sounding (fading out included). */
    public static synchronized boolean sounding() {
        return voice != null;
    }

    /** The host's number for the song sounding, or 0. */
    public static synchronized int current() {
        return voice == null ? 0 : current;
    }

    /** How loud the song sounding is now (its gain, the level and the fade), 0 with none. */
    public static synchronized double volume() {
        return voice == null ? 0 : level();
    }

    /** Move the fades on by {@code dt} seconds, start the song asked for once it is read, stop one that has ended. */
    public static synchronized void update(double dt) {
        long now = System.nanoTime();
        // read the song asked for while the last one fades out (or the next one, near this one's end)
        int toRead = 0;
        Path file = null;
        if (wanted != 0 && wanted != done && wanted != current && (ready == null || ready.number() != wanted)) {
            toRead = wanted;
            file = wantedFile;
        } else if (voice != null && current == wanted && nextNumber != 0 && nextNumber != current
                && (now - currentStart) / 1e9 >= length - READ_AHEAD && (ready == null || ready.number() != nextNumber)) {
            toRead = nextNumber;
            file = nextFile;
        }
        if (toRead != 0 && (pending == null || pendingNumber != toRead)) {
            int n = toRead;
            Path f = file;
            pendingNumber = n;
            pending = LOADER.submit(() -> decode(n, f));
        }
        if (pending != null && pending.isDone()) {
            int n = pendingNumber;
            Decoded d = result(pending);
            pending = null;
            pendingNumber = 0;
            if (d != null) ready = d;
            else done = n;                              // (not tried again and again)
        }

        if (voice != null) {
            if (current != wanted) {
                fade -= dt / FADE_OUT;
                if (fade > 0) {
                    apply();
                    return;
                }
                release();
            } else {
                if ((now - currentStart) / 1e9 >= length - 0.03) {
                    // played to its end (held, it would go round again): stopped here
                    done = current;
                    release();
                } else if (fade < 1) {
                    fade = Math.min(1, fade + dt / FADE_IN);
                    apply();
                }
                return;
            }
        }
        if (wanted == 0 || wanted == done || ready == null || ready.number() != wanted) return;
        double at = (now - wantedStart) / 1e9;
        if (at < 0) return;                             // the host's lead-in: everyone starts it together
        Decoded d = ready;
        ready = null;
        if (d.clip().isEmpty() || at >= d.clip().seconds() - 0.5) {
            done = wanted;                              // nothing to hear, or it is all but over
            return;
        }
        gain = d.gain();
        length = d.clip().seconds();
        fade = at < 0.5 ? 1 : 0;                        // from its start as it was made; part-way, faded in
        current = wanted;
        currentStart = wantedStart;
        voice = Sounds.startSong(d.clip(), Math.max(1e-4, level()), Math.max(0, at));
        if (voice == null) {                            // sound is off
            done = wanted;
            current = 0;
        }
    }

    /** Forget everything at once, with no fade (tests; the game shutting down). */
    public static synchronized void reset() {
        release();
        wanted = nextNumber = pendingNumber = done = 0;
        wantedFile = nextFile = null;
        pending = null;
        ready = null;
    }

    private static void release() {
        if (voice != null) voice.stop();
        voice = null;
        current = 0;
        fade = 0;
    }

    private static double level() {
        return gain * LEVEL * Music.curve(fade);
    }

    private static void apply() {
        if (voice != null) voice.setVolume(level());
    }

    /** Read song {@code number} from {@code file} and measure how loud it is (on the loader's thread). */
    static Decoded decode(int number, Path file) {
        PcmClip clip = SoundLoader.loadOnce(file);
        return new Decoded(number, clip, clip.isEmpty() ? 1 : Loudness.gain(clip));
    }

    private static Decoded result(Future<Decoded> f) {
        try {
            return f.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException e) {
            System.err.println("[sound] cannot read the jukebox's song: " + e.getCause());
            return null;
        }
    }
}
