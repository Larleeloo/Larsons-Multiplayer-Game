package com.larsons.game.audio;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.LockSupport;

/**
 * Music that follows what happens. A piece is made of layers - what always goes on, a tune for when it is quiet, the beat, the drums,
 * the brass - all of the same length and played in step; whoever plays it says how loud each of them is to be just now
 * ({@link #wants}), and it glides there. So a fight does not start another song: more of the orchestra joins in, and leaves again.
 *
 * <p>The looter-shooter's ({@code tools/music/looter_shooter.py} writes them): {@code score_stone_drums.mp3} is one layer of one
 * piece. Five layers of a hundred seconds would be ninety megabytes once they are decoded, so they are decoded while they are heard
 * ({@link Mp3Decoder.Stream}), a third of a second ahead, on a thread of their own.
 *
 * <p>Like the rest of the sound system it goes through the motions in silence where there is no sound.
 */
public final class Score implements AutoCloseable {

    /**
     * What there is to play: its name, how long a bar of it is (s), the bars it may begin at - it is not always the same one - and its
     * layers.
     */
    public enum Piece {
        GATE("gate", 4 * 60 / 66.0, new int[]{0, 8, 16}, "bed", "quiet", "pulse"),
        STONE("stone", 4 * 60 / 112.0, new int[]{0, 8, 24, 32}, "bed", "quiet", "pulse", "drums", "brass"),
        WATER("water", 4 * 60 / 72.0, new int[]{0, 8, 16, 24}, "bed", "quiet", "pulse", "drums", "brass"),
        SKY("sky", 4 * 60 / 138.0, new int[]{0, 8, 16, 32, 40}, "bed", "quiet", "pulse", "drums", "brass"),
        SWAMP("swamp", 4 * 60 / 84.0, new int[]{0, 12, 20}, "bed", "quiet", "pulse", "drums", "brass"),
        REAPER("reaper", 3 * 60 / 172.0, new int[]{0}, "main", "rage", "last"),
        BEAST("beast", 4 * 60 / 150.0, new int[]{0}, "main", "rage", "last"),
        SEXTON("sexton", 4 * 60 / 98.0, new int[]{0}, "main", "rage", "last");

        public final String label;
        private final double bar;
        private final int[] begins;
        public final List<String> layers;

        Piece(String label, double bar, int[] begins, String... layers) {
            this.label = label;
            this.bar = bar;
            this.begins = begins;
            this.layers = List.of(layers);
        }

        /** The sound that is its layer {@code layer}. */
        public String key(String layer) {
            return SoundKeys.shooter(SoundKeys.SCORE + label + "_" + layer);
        }
    }

    private static final int RATE = SoundMixer.SAMPLE_RATE;
    /** So many samples are decoded at once, and so many blocks of them are ready before they are needed. */
    private static final int BLOCK = 1024, AHEAD = 14;
    /** How long a layer takes to come in, and to go again, s; and a piece to begin, and to make room for the next. */
    private static final double RISES = 1.4, FALLS = 6, BEGINS = 2.2, ENDS = 1.8;

    private final List<Playing> playing = new CopyOnWriteArrayList<>();
    private final Random random = new Random();
    private Playing now;
    /** Decodes, as long as it is this one. */
    private volatile Thread thread;

    /** Play {@code piece} from now on: the one before it fades out as it comes in. Null: nothing. */
    public void play(Piece piece) {
        if (now != null && now.piece == piece || now == null && piece == null) return;
        if (now != null) now.ends = true;
        now = null;
        if (piece == null) return;
        now = new Playing(piece, piece.begins[random.nextInt(piece.begins.length)] * piece.bar);
        playing.add(now);
        now.voice = Sounds.startFeed(now);
        if (thread != null) return;
        Thread t = new Thread(this::decodes, "score");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    /** What is played now, or null. */
    public Piece piece() {
        return now == null ? null : now.piece;
    }

    /** Layer {@code layer} of what is played is to be so loud from now on, 0 to 1; one it does not have is passed over. */
    public void wants(String layer, double loud) {
        if (now == null) return;
        int i = now.piece.layers.indexOf(layer);
        float to = (float) Math.clamp(loud, 0, 1);
        if (i < 0 || now.wants[i] == to) return;
        // (another thread reads it: it is given a new list, rather than one that changes under its hands)
        float[] w = now.wants.clone();
        w[i] = to;
        now.wants = w;
    }

    /** All of it is to be so loud from now on, 0 to 1: something else is to be heard over it. */
    public void loud(double loud) {
        if (now != null) now.all = (float) Math.clamp(loud, 0, 1);
    }

    /** Every frame: what has faded out is over (and where nothing is heard it need not fade). */
    public void update() {
        for (Playing p : playing) {
            if (p.over || p.ends && !Sounds.mixer().isAvailable()) {
                if (p.voice != null) p.voice.stop();
                playing.remove(p);
            } else if (!p.ends && (p.voice == null || !p.voice.isPlaying())) {
                // (sound was off, and may be on again)
                p.voice = Sounds.startFeed(p);
            }
        }
    }

    /** It is over, and at once; {@link #play} begins anew. */
    @Override
    public void close() {
        for (Playing p : playing) if (p.voice != null) p.voice.stop();
        playing.clear();
        now = null;
        thread = null;
    }

    private void decodes() {
        while (thread == Thread.currentThread()) {
            for (Playing p : playing) p.fill();
            LockSupport.parkNanos(30_000_000L);
        }
    }

    /** One piece as it is heard: decoded, each layer as loud as it is to be, all of them together, a little ahead of time. */
    static final class Playing implements SoundMixer.Feed {
        final Piece piece;
        private final double from;
        /** How loud each layer is to be; how loud it is; and how loud it is at the most. */
        volatile float[] wants;
        private final float[] loud, own;
        volatile float all = 1;
        private float whole, fade;
        private volatile boolean ends, over;
        private SoundMixer.Voice voice;
        private Mp3Decoder.Stream[] layers;
        /** What is ready: written up to {@code made}, heard up to {@code heard}. */
        private final float[] ring = new float[2 * BLOCK * (AHEAD + 1)];
        private volatile long made, heard;
        private final short[] pcm = new short[2 * BLOCK];

        Playing(Piece piece, double from) {
            this.piece = piece;
            this.from = from;
            wants = new float[piece.layers.size()];
            loud = new float[wants.length];
            own = new float[wants.length];
        }

        private void reads() {
            layers = new Mp3Decoder.Stream[wants.length];
            for (int i = 0; i < layers.length; i++) {
                Sounds.Resolution r = Sounds.describe(piece.key(piece.layers.get(i)));
                if (r.file() == null) continue;
                try {
                    layers[i] = new Mp3Decoder.Stream(Files.readAllBytes(r.file()));
                    layers[i].to((long) (from * RATE));
                    own[i] = (float) r.def().volume();
                } catch (IOException | Mp3Decoder.Mp3FormatException e) {
                    System.err.println("[sound] cannot read the music " + r.file() + ": " + e.getMessage());
                    layers[i] = null;
                }
            }
        }

        /** As many blocks as there is room for. */
        void fill() {
            if (over) return;
            if (layers == null) reads();
            while (made - heard <= (long) BLOCK * (AHEAD - 1) && !over) block();
        }

        private void block() {
            int at = (int) (made % (ring.length / 2)) * 2;
            Arrays.fill(ring, at, at + 2 * BLOCK, 0);
            float dt = (float) BLOCK / RATE, w0 = whole * fade * fade;
            whole += Math.clamp(all - whole, -dt / 0.5f, dt / 1.5f);
            fade = Math.clamp(fade + (ends ? -dt / (float) ENDS : dt / (float) BEGINS), 0, 1);
            float w1 = whole * fade * fade;
            float[] to = wants;
            for (int i = 0; i < layers.length; i++) {
                float a = loud[i];
                loud[i] += Math.clamp(to[i] - a, -dt / (float) FALLS, dt / (float) RISES);
                if (layers[i] == null) continue;
                // (even one that is not heard goes on, or it would be out of step when it is)
                layers[i].read(pcm, BLOCK);
                float g = a * a * w0 * own[i] / 32768, step = (loud[i] * loud[i] * w1 * own[i] / 32768 - g) / BLOCK;
                if (g == 0 && step == 0) continue;
                for (int k = 0; k < 2 * BLOCK; k += 2) {
                    g += step;
                    ring[at + k] += pcm[k] * g;
                    ring[at + k + 1] += pcm[k + 1] * g;
                }
            }
            made += BLOCK;
            if (ends && fade == 0) over = true;
        }

        @Override
        public void next(float[] out) {
            int n = out.length / 2, ready = (int) Math.min(n, made - heard), size = ring.length / 2;
            int at = (int) (heard % size);
            for (int i = 0; i < ready; i++) {
                int k = at + i < size ? at + i : at + i - size;
                out[2 * i] = ring[2 * k];
                out[2 * i + 1] = ring[2 * k + 1];
            }
            // (what is not ready in time is silence, and comes a moment later)
            if (ready < n) Arrays.fill(out, 2 * ready, out.length, 0);
            heard += ready;
        }
    }

    /** All that is played, those that fade out too (tests). */
    List<Playing> playing() {
        return new ArrayList<>(playing);
    }
}
