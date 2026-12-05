package com.larsons.game.audio;

/**
 * How loud a song sounds, as broadcasters measure it (ITU-R BS.1770, in
 * LUFS): the audio weighted the way the ear hears it (the K-weighting: a lift
 * over about 1.7 kHz, the deep bass let go), its power taken over 400 ms
 * blocks, and the silent and much quieter blocks left out (the two gates).
 *
 * <p>The arcade's own songs are mastered to {@link #ARCADE} ({@code
 * tools/music/songs.py}); a song dropped into the jukebox's folder is
 * whatever its maker made it, often 10 dB louder. {@link #gain} says how much
 * to turn one down (or a little up) to sit at the arcade's level, so a paid
 * song neither blasts nor whispers.
 */
public final class Loudness {

    /** The loudness the arcade's own songs are mastered to, LUFS. */
    public static final double ARCADE = -21.0;
    /** The most a quiet song is turned up, as a gain (about +3 dB). */
    static final double MOST_UP = 1.4;
    /** What a song's loudest sample may reach once turned up (a little under full scale). */
    static final double PEAK = 0.97;

    private Loudness() {}

    /** A song's integrated loudness in LUFS; -70 or lower for silence. */
    public static double lufs(PcmClip clip) {
        if (clip == null || clip.isEmpty()) return -99;
        int rate = clip.sampleRate(), ch = clip.channels(), frames = clip.frames();
        short[] s = clip.samples();
        double[] shelf = shelf(rate), pass = highPass(rate);
        int block = Math.max(1, (int) Math.round(0.4 * rate)), hop = Math.max(1, block / 4);
        int steps = Math.max(1, frames / hop);
        // each 100 ms quarter's weighted power, summed over the channels; a block is four quarters
        double[] quarter = new double[steps + 1];
        for (int c = 0; c < ch; c++) {
            double x1 = 0, x2 = 0, y1 = 0, y2 = 0;       // the shelf's memory
            double u1 = 0, u2 = 0, v1 = 0, v2 = 0;       // the high-pass's
            for (int f = 0; f < frames; f++) {
                double x = s[f * ch + c] / 32768.0;
                double y = shelf[0] * x + shelf[1] * x1 + shelf[2] * x2 - shelf[3] * y1 - shelf[4] * y2;
                x2 = x1;
                x1 = x;
                y2 = y1;
                y1 = y;
                double v = pass[0] * y + pass[1] * u1 + pass[2] * u2 - pass[3] * v1 - pass[4] * v2;
                u2 = u1;
                u1 = y;
                v2 = v1;
                v1 = v;
                quarter[Math.min(steps, f / hop)] += v * v;
            }
        }
        int blocks = steps - 3;
        if (blocks <= 0) {
            double all = 0;
            for (double q : quarter) all += q;
            return -0.691 + 10 * Math.log10(Math.max(1e-12, all / Math.max(1, frames)));
        }
        double[] power = new double[blocks];
        for (int i = 0; i < blocks; i++) {
            power[i] = (quarter[i] + quarter[i + 1] + quarter[i + 2] + quarter[i + 3]) / (4.0 * hop);
        }
        // the absolute gate (-70 LUFS), then the relative one (10 LU under what passed it)
        double absolute = Math.pow(10, (-70 + 0.691) / 10);
        double sum = 0;
        int n = 0;
        for (double p : power) {
            if (p > absolute) {
                sum += p;
                n++;
            }
        }
        if (n == 0) return -99;
        double relative = sum / n * Math.pow(10, -1.0);
        sum = 0;
        n = 0;
        for (double p : power) {
            if (p > absolute && p > relative) {
                sum += p;
                n++;
            }
        }
        return -0.691 + 10 * Math.log10(sum / n);
    }

    /** The song's loudest sample, 0..1. */
    public static double peak(PcmClip clip) {
        int most = 0;
        for (short v : clip.samples()) most = Math.max(most, Math.abs((int) v));
        return most / 32768.0;
    }

    /**
     * What to play {@code clip} at to sound as loud as the arcade's own songs:
     * turned down as far as it takes, turned up a little at most (and never so
     * far its loudest moment clips). 1 for silence.
     */
    public static double gain(PcmClip clip) {
        double l = lufs(clip);
        if (l < -60) return 1;
        double g = Math.min(MOST_UP, Math.pow(10, (ARCADE - l) / 20));
        double p = peak(clip);
        if (g > 1 && p > 0) g = Math.max(1, Math.min(g, PEAK / p));
        return g;
    }

    /**
     * The K-weighting's first stage at {@code rate}, {b0, b1, b2, a1, a2}: a
     * high shelf, about +4 dB over 1.7 kHz (the head's effect on what reaches
     * the ear). At 48 kHz these are the standard's own numbers.
     */
    static double[] shelf(int rate) {
        double f0 = 1681.974450955533, g = 3.999843853973347, q = 0.7071752369554196;
        double k = Math.tan(Math.PI * f0 / rate), vh = Math.pow(10, g / 20), vb = Math.pow(vh, 0.4996667741545416);
        double a0 = 1 + k / q + k * k;
        return new double[]{(vh + vb * k / q + k * k) / a0, 2 * (k * k - vh) / a0, (vh - vb * k / q + k * k) / a0,
                2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0};
    }

    /** The K-weighting's second stage at {@code rate}, {b0, b1, b2, a1, a2}: a high-pass, the deep bass under 38 Hz let go. */
    static double[] highPass(int rate) {
        double f0 = 38.13547087602444, q = 0.5003270373238773;
        double k = Math.tan(Math.PI * f0 / rate), a0 = 1 + k / q + k * k;
        return new double[]{1, -2, 1, 2 * (k * k - 1) / a0, (1 - k / q + k * k) / a0};
    }
}
