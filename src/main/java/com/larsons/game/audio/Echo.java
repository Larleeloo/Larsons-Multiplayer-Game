package com.larsons.game.audio;

/**
 * The room that sounds are heard in: what is sent to its walls comes back from them. First a few answers one could count, from here
 * and from there, then more and more of them, run together and dying away, the high ones sooner. One such room for everything that
 * sounds at once: the {@link SoundMixer} hands it what of each voice goes to the walls and adds what comes back.
 *
 * <p>Inside, sixteen lines of different lengths go round and round, each fed by all of the others, so that nothing rings at one
 * pitch. Only the mixer's thread calls it.
 */
public final class Echo {

    /**
     * A room, as an ear knows it.
     *
     * @param metres  how far it is from wall to wall
     * @param seconds how long until it is silent again after a loud sound (60 dB less)
     * @param bright  how high a sound is that lasts half as long as a deep one, Hz
     * @param first   how strong the first few answers are
     * @param after   how strong all the rest is
     * @param answers what comes back from far away, one by one: after how many seconds, how strong, and from where (-1 left to 1)
     */
    public record Room(double metres, double seconds, double bright, double first, double after, double[]... answers) {}

    private static final int RATE = SoundMixer.SAMPLE_RATE, LINES = 16, LONG = 1 << 15, KEEPS = 1 << 16;
    /** How long the lines are, one to the next, as shares of the way from wall to wall and back. */
    private static final double[] LENGTHS = {0.523, 0.587, 0.641, 0.709, 0.773, 0.829, 0.887, 0.953, 1.013, 1.091, 1.163, 1.237, 1.319, 1.409, 1.499, 1.613};
    /** When the first answers come, in the same measure, and how strong each is against the one before; they come from one side and the other. */
    private static final double[] FIRST = {0.21, 0.34, 0.47, 0.66, 0.83, 1.12}, FROM = {-0.55, 0.65, 0.20, -0.80, 0.85, -0.30};
    /**
     * Short lines that what is sent goes through first, to be a rush of sound and not a tick: two before the first answers are
     * given, for no wall is a mirror, and four more before all the others.
     */
    private static final int[] SMEARS = {47, 131, 151, 397, 769, 1303};
    private static final int ROUGH = 2;
    private static final float SMEARED = 0.64f;

    private final float[][] line = new float[LINES][LONG], smear = new float[SMEARS.length][1 << 11];
    private final int[] length = new int[LINES];
    private final float[] keep = new float[LINES], dim = new float[LINES], low = new float[LINES], v = new float[LINES];
    /** What was sent, as it comes off a wall and as it comes from far away, long enough for the farthest answer. */
    private final float[] near = new float[KEEPS], rush = new float[KEEPS];
    private int[] when = {};
    private float[] left = {}, right = {};
    private float far, farLeft, farRight, nearLow, after, highL, highR;
    private Room room;
    private int at, silent = Integer.MAX_VALUE;

    /** Put the walls where {@code r} has them; what is still in the air stays in it. */
    private void enter(Room r) {
        room = r;
        double way = r.metres / 343 * 2 * RATE, c = Math.cos(2 * Math.PI * r.bright / RATE);
        for (int i = 0; i < LINES; i++) {
            // (odd, so that no two of them fall into step)
            length[i] = Math.min(LONG - 1, (int) (way * LENGTHS[i]) | 1);
            // each loses as much as a sound on so long a way would, and of the high ones as much again: so all of them die away together
            double k = Math.pow(10, -3.0 * length[i] / (r.seconds * RATE)), t = k * k, b = 1 - t * c;
            keep[i] = (float) k;
            dim[i] = (float) (1 - (b - Math.sqrt(b * b - (1 - t) * (1 - t))) / (1 - t));
        }
        far = (float) (1 - Math.exp(-2 * Math.PI * Math.min(r.bright, 1600) / RATE));
        after = (float) r.after;
        int n = FIRST.length, all = n + r.answers.length;
        when = new int[all];
        left = new float[all];
        right = new float[all];
        double strong = 1;
        for (int i = 0; i < all; i++) {
            double[] a = i < n ? new double[]{FIRST[i] * way / RATE, r.first * strong, FROM[i]} : r.answers[i - n];
            strong *= 0.78;
            double angle = (a[2] + 1) * Math.PI / 4;
            when[i] = Math.clamp((int) (a[0] * RATE), 1, KEEPS - 1);
            left[i] = (float) (a[1] * Math.cos(angle));
            right[i] = (float) (a[1] * Math.sin(angle));
        }
    }

    /**
     * What comes back in room {@code r} (null: outside of any) of {@code in}, what is sent to its walls now, added to {@code out}
     * (left, right, left, right ...).
     */
    public void answer(Room r, float[] in, float[] out) {
        if (r != null && r != room) enter(r);
        boolean any = false;
        if (r != null) for (float x : in) any |= x != 0;
        silent = any ? 0 : silent == Integer.MAX_VALUE ? silent : silent + in.length;
        // (nothing sent for as long as anything of it could still be heard)
        if (room == null || silent > KEEPS + room.seconds * 1.5 * RATE) {
            if (silent != Integer.MAX_VALUE) clear();
            return;
        }
        int n = FIRST.length;
        for (int i = 0; i < in.length; i++, at++) {
            float x = r == null ? 0 : in[i];
            for (int k = 0; k < SMEARS.length; k++) {
                float[] s = smear[k];
                float old = s[at - SMEARS[k] & s.length - 1], now = x + SMEARED * old;
                s[at & s.length - 1] = now;
                x = old - SMEARED * now;
                // (stone keeps the highest notes to itself the first time)
                if (k == ROUGH - 1) near[at & KEEPS - 1] = nearLow += 0.55f * (x - nearLow);
            }
            rush[at & KEEPS - 1] = x;
            float l = 0, rr = 0;
            for (int k = 0; k < n; k++) {
                float y = near[at - when[k] & KEEPS - 1];
                l += y * left[k];
                rr += y * right[k];
            }
            float fl = 0, fr = 0;
            for (int k = n; k < when.length; k++) {
                float y = rush[at - when[k] & KEEPS - 1];
                fl += y * left[k];
                fr += y * right[k];
            }
            // (what comes from far off has lost its high notes on the way)
            farLeft += far * (fl - farLeft);
            farRight += far * (fr - farRight);
            l += farLeft;
            rr += farRight;
            for (int k = 0; k < LINES; k++) {
                low[k] += dim[k] * (line[k][at - length[k] & LONG - 1] * keep[k] - low[k]);
                v[k] = low[k];
            }
            mix(v);
            float a = 0, b = 0;
            for (int k = 0; k < LINES; k++) {
                line[k][at & LONG - 1] = v[k] + ((k & 1) == 0 ? x : -x) * 0.25f;
                // (each side hears its own half of them, and a little of the other)
                if ((k & 2) == 0) a += (k & 4) == 0 ? v[k] : -v[k];
                else b += (k & 4) == 0 ? v[k] : -v[k];
            }
            l += (a + 0.12f * b) * after;
            rr += (b + 0.12f * a) * after;
            // (nor does a room hum: what is lower than 70 Hz stays out)
            highL += 0.01f * (l - highL);
            highR += 0.01f * (rr - highR);
            out[2 * i] += l - highL;
            out[2 * i + 1] += rr - highR;
        }
    }

    /** Every line's sound to every other, none louder for it all. */
    private static void mix(float[] v) {
        for (int step = 1; step < LINES; step <<= 1) {
            for (int i = 0; i < LINES; i += step << 1) {
                for (int k = i; k < i + step; k++) {
                    float a = v[k], b = v[k + step];
                    v[k] = a + b;
                    v[k + step] = a - b;
                }
            }
        }
        for (int i = 0; i < LINES; i++) v[i] *= 0.25f;
    }

    private void clear() {
        for (float[] l : line) java.util.Arrays.fill(l, 0);
        for (float[] s : smear) java.util.Arrays.fill(s, 0);
        java.util.Arrays.fill(low, 0);
        java.util.Arrays.fill(near, 0);
        java.util.Arrays.fill(rush, 0);
        farLeft = farRight = nearLow = highL = highR = 0;
        silent = Integer.MAX_VALUE;
    }
}
