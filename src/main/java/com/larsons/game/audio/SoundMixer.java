package com.larsons.game.audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A small software mixer: any number of {@link PcmClip}s playing at once,
 * each at its own pitch, volume and stereo position, summed into one audio
 * line by a background thread.
 *
 * <p>A {@code javax.sound Clip} per effect can only play a sound at the rate it
 * was recorded at, and restarts rather than overlaps. Mixing in software
 * instead buys the three things the sound system needs: <b>pitch</b> (a voice
 * reads its clip at whatever rate you ask, which is how the subtle
 * per-playback pitch drift works), <b>overlap</b> (footsteps, a chest
 * opening and its smoke's hum can sound together), and <b>looping</b> - an
 * animation's sound held for as long as the animation is.
 *
 * <p>Copied from Larsons-Game-Engine; a voice's stereo position can also be
 * moved while it plays ({@link Voice#setPan}), so a looping sound in the world
 * follows the camera round.
 *
 * <p>Resampling is linear interpolation between neighbouring frames — cheap,
 * and at the fractions-of-a-semitone drift the pitch option uses, inaudible.
 *
 * <p><b>Headless-safe.</b> If the machine has no audio line — CI, a dedicated
 * server, a container — the mixer disables itself silently at first use and
 * every {@code play} is a no-op that still returns a handle, so game code
 * never has to ask whether sound exists.
 *
 * <p><b>Never on the game's thread.</b> The audio device is opened by the
 * mixer's own thread, not by whoever asks for the first sound - which is the
 * main thread, the one that draws (the menu's song, as the game starts). On
 * macOS that thread is also the one the system's own events run on, and
 * opening a CoreAudio device there could hang the game for good on the
 * loading screen. Sounds asked for while the device is opening wait for it
 * (only the loops and the last moment's one-shots are kept); a device that
 * never answers leaves the game silent, not frozen.
 */
public final class SoundMixer {

    /** The rate everything is mixed and played at. */
    public static final int SAMPLE_RATE = 44100;
    /** Frames per mix block: ~12 ms, short enough that effects feel immediate. */
    private static final int BLOCK_FRAMES = 512;
    /** Voices past this are dropped rather than stealing the CPU. */
    private static final int MAX_VOICES = 48;
    /**
     * Volume groups a voice can belong to (the sound categories, and 0 for
     * none): each has a level of its own, applied while the voice plays, so a
     * category's slider moves the loops already sounding too.
     */
    public static final int GROUPS = 16;

    /** A voice that is heard up to so high is heard as it was recorded, Hz. */
    public static final double CLEAR = 18000;

    private static final AudioFormat FORMAT =
            new AudioFormat(SAMPLE_RATE, 16, 2, true, false);

    /** Sound that is made as it is needed, rather than read out of a clip: music in layers ({@link Score}). */
    public interface Feed {

        /**
         * What comes next, as left, right, left, right ...: all of {@code out} is to be filled. The mixer's own thread asks, a
         * hundred times a second, so it must not be kept waiting.
         */
        void next(float[] out);
    }

    /** One sound in flight. Handed back so the caller can stop or fade it. */
    public static final class Voice {
        private final PcmClip clip;
        /** Where it comes from instead of the clip, or null; and what it gave last. */
        private Feed feed;
        private float[] fed;
        private double position;      // playback head, in source frames
        private final double rate;    // source frames consumed per output frame
        private volatile double volume;
        private volatile double panLeft, panRight;
        private final boolean loop;
        private final int group;
        private volatile boolean stopping;
        private double fade = 1.0;    // multiplier ramped to 0 when stopping
        /**
         * One that comes from a place in the world ({@link #placed}): how much of it goes to the walls of the room it is in
         * ({@link Echo}), up to how high it is heard, how far to the side of the head it is and how far behind it, and how much
         * faster than it was recorded because it flies towards one.
         */
        private volatile boolean placed;
        private volatile double echo, dull = CLEAR, side, behind, bend = 1;
        /** What the ears had at the end of the last block, and glide on from; and what their filters keep. */
        private float atLeft = Float.NaN, atRight, atWalls, lateLeft, lateRight;
        private double bent = 1;
        private final float[] keeps = new float[6];
        /** When it was asked for (System.nanoTime): a one-shot asked for long before the device opened is dropped. */
        private long asked;

        Voice(PcmClip clip, double rate, double volume, double pan, boolean loop, int group) {
            this.clip = clip;
            this.rate = rate;
            this.volume = volume;
            this.loop = loop;
            this.group = Math.max(0, Math.min(GROUPS - 1, group));
            setPan(pan);
        }

        /**
         * Move this voice in the stereo field, -1 hard left ... +1 hard right.
         * Constant-power panning, so a sound crossing the screen keeps its
         * loudness instead of dipping through the middle.
         */
        public void setPan(double pan) {
            double angle = (Math.max(-1, Math.min(1, pan)) + 1) * Math.PI / 4;
            this.panLeft = Math.cos(angle);
            this.panRight = Math.sin(angle);
        }

        /** Fade this voice out over a few milliseconds and drop it. */
        public void stop() {
            stopping = true;
        }

        /** Whether the voice is still producing sound. */
        public boolean isPlaying() {
            return !stopping && (loop || position < clip.frames());
        }

        /** How loud this voice is. */
        public double volume() {
            return volume;
        }

        /**
         * Hear it from a place in the world: {@code side} of the head (-1 its left, 1 its right), {@code behind} it (0 to 1),
         * {@code echo} of it by way of the room's walls, and only up to {@code dull} Hz ({@link #CLEAR}: all of it) - from far off,
         * or through a wall, a sound is dull. The ear that is turned away gets it later, and less of what is high. To be told
         * anew as often as the head turns: it glides there.
         */
        public Voice placed(double side, double behind, double echo, double dull) {
            this.side = Math.max(-1, Math.min(1, side));
            this.behind = Math.max(0, Math.min(1, behind));
            this.echo = Math.max(0, Math.min(4, echo));
            this.dull = Math.max(60, dull);
            setPan(this.side * 0.62);
            placed = true;
            return this;
        }

        /** Play it {@code by} times as fast and high as it began: something that flies past. */
        public void bend(double by) {
            bend = Math.max(0.25, Math.min(4, by));
        }

        /** Change how loud this voice is while it plays (a looping sound fading with distance). */
        public void setVolume(double v) {
            this.volume = Math.max(0, Math.min(4, v));
        }
    }

    /** A handle for a sound that never actually started (headless, or silent). */
    private static final Voice NONE = new Voice(PcmClip.SILENCE, 1, 0, 0, false, 0);

    private final List<Voice> voices = new ArrayList<>();
    private SourceDataLine line;
    private Thread pump;
    private boolean initialized;
    private boolean available;
    /** The mixer's thread is still opening the device (sounds asked for meanwhile wait for it). */
    private boolean opening;
    /** When the device began opening (System.nanoTime), to say so once it is slow. */
    private long openingSince;
    private boolean slowReported;
    /** Bumped by {@link #dispose}: a thread still opening the device for an older start lets it go. */
    private int generation;
    /** One-shots older than this when the device opens are dropped: the moment for them has gone. */
    private static final long STALE_NS = 400_000_000L;
    /** How long the device may take to open before the console says the game plays on in silence. */
    static final long SLOW_OPEN_NS = 8_000_000_000L;
    private volatile boolean running;
    private volatile double masterVolume = 1.0;
    private final float[] groupGain = new float[GROUPS];
    /** The room everything is heard in (null: none), and what comes back from its walls. */
    private volatile Echo.Room room;
    private final Echo echo = new Echo();

    {
        java.util.Arrays.fill(groupGain, 1f);
    }

    /** Master level applied to every voice, 0..1. */
    public void setMasterVolume(double v) {
        masterVolume = Math.max(0, Math.min(1, v));
    }

    public double masterVolume() {
        return masterVolume;
    }

    /** From now on what a voice sends to the walls ({@link Voice#placed}) comes back as it does in {@code room} (null: nothing does). */
    public void room(Echo.Room room) {
        this.room = room;
    }

    /** The level of every voice in {@code group} (1..{@link #GROUPS}-1), 0..1 - now, and for those to come. */
    public void setGroupVolume(int group, double v) {
        if (group <= 0 || group >= GROUPS) return;
        groupGain[group] = (float) Math.max(0, Math.min(1, v));
    }

    public double groupVolume(int group) {
        return group <= 0 || group >= GROUPS ? 1 : groupGain[group];
    }

    /** Whether an audio device was found and is open (false on a headless machine, and while it opens). */
    public synchronized boolean isAvailable() {
        return initialized && available;
    }

    /** Whether the device is still being opened by the mixer's thread. */
    public synchronized boolean opening() {
        return opening;
    }

    /**
     * Start {@code clip} playing.
     *
     * @param pitch  playback speed, 1 = as recorded (2 = an octave up)
     * @param volume level, 1 = as recorded
     * @param pan    stereo position, -1 hard left … +1 hard right
     * @param loop   whether to repeat until stopped
     * @return a handle to stop it, never {@code null}
     */
    public Voice play(PcmClip clip, double pitch, double volume, double pan, boolean loop) {
        return play(clip, pitch, volume, pan, loop, 0);
    }

    /** {@link #play(PcmClip, double, double, double, boolean)} as one of a volume {@code group}'s voices. */
    public Voice play(PcmClip clip, double pitch, double volume, double pan, boolean loop, int group) {
        return play(clip, pitch, volume, pan, loop, group, 0);
    }

    /**
     * {@link #play(PcmClip, double, double, double, boolean, int)} from {@code
     * startSeconds} into the clip rather than its start - a song resumed, or
     * a preview scrubbed to the middle.
     */
    public Voice play(PcmClip clip, double pitch, double volume, double pan, boolean loop, int group,
                      double startSeconds) {
        if (clip == null || clip.isEmpty() || volume <= 0) return NONE;
        return begin(clip, pitch, volume, loop, group, startSeconds, v -> v.setPan(pan));
    }

    /**
     * One that comes from a place in the world ({@link Voice#placed}), which may also be heard by way of the walls alone. One that goes
     * round begins anywhere in it, so that two of them side by side are not one.
     */
    public Voice playPlaced(PcmClip clip, double pitch, double volume, boolean loop, int group, double side, double behind, double echo, double dull) {
        if (clip == null || clip.isEmpty() || volume <= 0 && echo <= 0) return NONE;
        double from = loop ? java.util.concurrent.ThreadLocalRandom.current().nextDouble() * clip.frames() / clip.sampleRate() : 0;
        return begin(clip, pitch, volume, loop, group, from, v -> v.placed(side, behind, echo, dull));
    }

    /** Play what {@code feed} gives, at {@code volume}, as one of a volume {@code group}'s voices, until it is stopped. */
    public Voice play(Feed feed, double volume, int group) {
        return begin(PcmClip.SILENCE, 1, volume, true, group, 0, v -> v.feed = feed);
    }

    private Voice begin(PcmClip clip, double pitch, double volume, boolean loop, int group, double startSeconds, java.util.function.Consumer<Voice> where) {
        if (!ensureStarted()) return NONE;
        double rate = clip.sampleRate() / (double) SAMPLE_RATE * Math.max(0.01, pitch);
        Voice v = new Voice(clip, rate, volume, 0, loop, group);
        where.accept(v);
        v.asked = System.nanoTime();
        v.position = Math.max(0, Math.min(clip.frames() - 1, startSeconds * clip.sampleRate()));
        synchronized (voices) {
            if (voices.size() >= MAX_VOICES) {
                // Drop the oldest one-shot rather than refuse the new sound:
                // the newest event is the one the player just caused.
                for (int i = 0; i < voices.size(); i++) {
                    if (!voices.get(i).loop) {
                        voices.remove(i);
                        break;
                    }
                }
                if (voices.size() >= MAX_VOICES) return NONE;
            }
            voices.add(v);
        }
        return v;
    }

    /** Stop every voice at once (leaving a level, closing the game). */
    public void stopAll() {
        synchronized (voices) {
            for (Voice v : voices) v.stop();
        }
    }

    /** Voices currently sounding. */
    public int activeVoices() {
        synchronized (voices) {
            return voices.size();
        }
    }

    /** Shut the mixer down and release the audio device. */
    public synchronized void dispose() {
        running = false;
        Thread t = pump;
        pump = null;
        if (t != null) t.interrupt();
        synchronized (voices) {
            voices.clear();
        }
        SourceDataLine l = line;
        line = null;
        if (l != null) {
            try {
                l.stop();
                l.close();
            } catch (RuntimeException ignored) {
                // a dying device shouldn't take the game down
            }
        }
        available = false;
        opening = false;
        initialized = false;
        generation++;
    }

    /**
     * Start the mixer's thread, which opens the device and then mixes, the
     * first time a sound is asked for; true while sounds can still be heard
     * (the device open, or opening). Never waits for the device itself.
     */
    private synchronized boolean ensureStarted() {
        if (initialized) {
            if (opening && !slowReported && System.nanoTime() - openingSince > SLOW_OPEN_NS) {
                slowReported = true;
                System.err.println("[sound] the sound device has not opened in " + SLOW_OPEN_NS / 1_000_000_000L
                        + " s; the game plays on, silent until it does");
            }
            return available || opening;
        }
        initialized = true;
        opening = true;
        openingSince = System.nanoTime();
        running = true;
        int gen = generation;
        pump = new Thread(() -> openAndPump(gen), "sound-mixer");
        pump.setDaemon(true);
        pump.start();
        return true;
    }

    /** The mixer's thread: open the device here, off the game's thread, then mix until disposed. */
    private void openAndPump(int gen) {
        SourceDataLine l;
        try {
            l = AudioSystem.getSourceDataLine(FORMAT);
            l.open(FORMAT, BLOCK_FRAMES * 8);
            l.start();
        } catch (Exception | LinkageError e) {
            synchronized (this) {
                if (gen != generation) return;  // disposed (and maybe started again) while it opened
                available = false; // headless / no sound device: stay silent
                opening = false;
                running = false;
                line = null;
            }
            synchronized (voices) {
                voices.clear();
            }
            return;
        }
        synchronized (this) {
            if (gen != generation) {  // disposed (and maybe started again: that start's state is its own) while it opened
                try {
                    l.close();
                } catch (RuntimeException ignored) {
                    // going anyway
                }
                return;
            }
            line = l;
            available = true;
            opening = false;
            if (slowReported) System.err.println("[sound] the sound device is open after all");
        }
        // what was asked for while it opened: the loops (a song) play; one-shots whose moment has passed do not
        long now = System.nanoTime();
        synchronized (voices) {
            voices.removeIf(v -> !v.loop && now - v.asked > STALE_NS);
        }
        pump();
    }

    /**
     * The mix loop: sum every voice into one block and hand it to the line,
     * which blocks until there is room — that is what paces this thread.
     */
    private void pump() {
        float[] mix = new float[BLOCK_FRAMES * 2], walls = new float[BLOCK_FRAMES];
        byte[] out = new byte[BLOCK_FRAMES * 4];
        List<Voice> snapshot = new ArrayList<>();
        while (running) {
            java.util.Arrays.fill(mix, 0f);
            java.util.Arrays.fill(walls, 0f);
            snapshot.clear();
            synchronized (voices) {
                snapshot.addAll(voices);
            }
            for (Voice v : snapshot) render(v, groupGain[v.group], mix, walls);
            echo.answer(room, walls, mix);
            if (!snapshot.isEmpty()) {
                synchronized (voices) {
                    Iterator<Voice> it = voices.iterator();
                    while (it.hasNext()) {
                        Voice v = it.next();
                        if (v.fade <= 0 || (!v.loop && v.position >= v.clip.frames())) it.remove();
                    }
                }
            }
            double master = masterVolume;
            for (int i = 0; i < mix.length; i++) {
                int s = Math.round(held(mix[i] * (float) master) * 32767f);
                out[i * 2] = (byte) s;
                out[i * 2 + 1] = (byte) (s >> 8);
            }
            SourceDataLine l = line;
            if (l == null) return;
            try {
                l.write(out, 0, out.length);
            } catch (RuntimeException e) {
                return; // the device went away; go quiet rather than spin
            }
        }
    }

    /** What is louder than a loudspeaker can be is pressed together rather than cut off, which would crackle. */
    static float held(float x) {
        float loud = Math.abs(x);
        return loud <= 0.8f ? x : Math.copySign(0.8f + 0.2f * (float) Math.tanh((loud - 0.8f) / 0.2f), x);
    }

    /** How long the way round the head is, s; below what pitch the head throws no shadow, as a share of a step towards it at each sample. */
    private static final double ROUND = 0.00062;
    private static final float SHADOW = (float) (1 - Math.exp(-2 * Math.PI * 1250 / SAMPLE_RATE));

    /** Add one voice's contribution to the block, and to what goes to the walls, advancing its playhead. */
    static void render(Voice v, float group, float[] mix, float[] walls) {
        PcmClip clip = v.clip;
        int frames = clip.frames(), n = mix.length / 2;
        if (v.feed != null) {
            renderFeed(v, group, mix);
            return;
        }
        if (frames == 0) {
            v.fade = 0;
            return;
        }
        double pos = v.position;
        double fade = v.fade;
        // A stopping voice ramps down across one block rather than cutting,
        // which would click.
        double fadeStep = v.stopping ? 1.0 / n : 0;
        // where it is to be by the end of the block: it glides there from where it was
        boolean placed = v.placed;
        float vol = (float) v.volume * group, toLeft = vol * (float) v.panLeft, toRight = vol * (float) v.panRight, toWalls = placed ? (float) v.echo * group : 0;
        double side = v.side, bend = v.bend;
        float lateL = (float) (Math.max(0, side) * ROUND * SAMPLE_RATE), lateR = (float) (Math.max(0, -side) * ROUND * SAMPLE_RATE);
        if (Float.isNaN(v.atLeft)) {
            v.atLeft = toLeft;
            v.atRight = toRight;
            v.atWalls = toWalls;
            v.lateLeft = lateL;
            v.lateRight = lateR;
            v.bent = bend;
        }
        float left = v.atLeft, right = v.atRight, back = v.atWalls, stepL = (toLeft - left) / n, stepR = (toRight - right) / n, stepW = (toWalls - back) / n;
        if (!placed) {
            for (int i = 0; i < n; i++) {
                if (fade <= 0) break;
                int i0 = (int) pos;
                if (i0 >= frames) {
                    if (!v.loop) {
                        fade = 0;
                        break;
                    }
                    pos -= frames;
                    i0 = (int) pos;
                    if (i0 >= frames) i0 = 0;
                }
                double frac = pos - i0;
                int i1 = i0 + 1 < frames ? i0 + 1 : (v.loop ? 0 : i0);
                float l = lerp(clip.sample(i0, 0), clip.sample(i1, 0), frac);
                float r = lerp(clip.sample(i0, 1), clip.sample(i1, 1), frac);
                left += stepL;
                right += stepR;
                mix[i * 2] += l * left * (float) fade;
                mix[i * 2 + 1] += r * right * (float) fade;
                pos += v.rate;
                fade -= fadeStep;
            }
        } else {
            float passes = v.dull >= CLEAR ? 1 : (float) (1 - Math.exp(-2 * Math.PI * v.dull / SAMPLE_RATE));
            float rear = (float) (1 - 0.32 * v.behind), highL = rear * (float) (side > 0 ? 1 - 0.68 * side : 1 - 0.25 * side), highR = rear * (float) (side < 0 ? 1 + 0.68 * side : 1 + 0.25 * side);
            float dl = v.lateLeft, dr = v.lateRight, stepDl = (lateL - dl) / n, stepDr = (lateR - dr) / n;
            double bent = v.bent, stepB = (bend - bent) / n;
            float[] k = v.keeps;
            for (int i = 0; i < n; i++) {
                if (fade <= 0) break;
                if (pos >= frames) {
                    if (!v.loop) {
                        fade = 0;
                        break;
                    }
                    pos %= frames;
                }
                double rate = v.rate * bent, f = fade;
                float l = at(clip, pos - dl * rate, 0, v.loop), r = at(clip, pos - dr * rate, 1, v.loop);
                // (the walls have no head between them)
                if (back != 0 || stepW != 0) walls[i] += (at(clip, pos, 0, v.loop) + at(clip, pos, 1, v.loop)) * 0.5f * back * (float) f;
                if (passes < 1) {
                    k[0] += passes * (l - k[0]);
                    k[1] += passes * (r - k[1]);
                    l = k[2] += passes * (k[0] - k[2]);
                    r = k[3] += passes * (k[1] - k[3]);
                }
                k[4] += SHADOW * (l - k[4]);
                k[5] += SHADOW * (r - k[5]);
                l = k[4] + (l - k[4]) * highL;
                r = k[5] + (r - k[5]) * highR;
                left += stepL;
                right += stepR;
                back += stepW;
                dl += stepDl;
                dr += stepDr;
                bent += stepB;
                mix[i * 2] += l * left * (float) f;
                mix[i * 2 + 1] += r * right * (float) f;
                pos += rate;
                fade -= fadeStep;
            }
            v.lateLeft = lateL;
            v.lateRight = lateR;
            v.bent = bend;
        }
        v.atLeft = toLeft;
        v.atRight = toRight;
        v.atWalls = toWalls;
        v.position = pos;
        v.fade = Math.max(0, fade);
    }

    private static void renderFeed(Voice v, float group, float[] mix) {
        if (v.fed == null || v.fed.length != mix.length) v.fed = new float[mix.length];
        v.feed.next(v.fed);
        float to = v.stopping ? 0 : (float) v.volume * group;
        if (Float.isNaN(v.atLeft)) v.atLeft = to;
        float loud = v.atLeft, step = (to - loud) / (mix.length / 2);
        for (int i = 0; i < mix.length; i += 2) {
            loud += step;
            mix[i] += v.fed[i] * loud;
            mix[i + 1] += v.fed[i + 1] * loud;
        }
        v.atLeft = to;
        if (v.stopping) v.fade = 0;
    }

    /** What {@code clip} has at {@code pos} frames into it: nothing before it begins and after it ends, unless it goes round. */
    private static float at(PcmClip clip, double pos, int channel, boolean loop) {
        int frames = clip.frames();
        if (pos < 0) {
            if (!loop) return 0;
            pos += frames;
        }
        int i0 = (int) pos, i1 = i0 + 1;
        if (loop && i1 >= frames) i1 -= frames;
        return lerp(clip.sample(i0, channel), clip.sample(i1, channel), pos - i0);
    }

    private static float lerp(float a, float b, double t) {
        return (float) (a + (b - a) * t);
    }
}
