package com.larsons.game.mp;

import com.larsons.game.gfx.Batch;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;

/** Sparks that rise out of a fire below the picture's foot, over a picture that is lit by one: Stay Buried's title. */
final class Sparks implements AutoCloseable {

    private Texture spot;

    /**
     * {@code n} of them, over a picture {@code w} by {@code h}: from {@code foot} of its height upward, {@code high} of it at most.
     * {@code size}: how large one is, in the picture's own measure.
     */
    void draw(Batch batch, double time, int n, float w, float h, double foot, double high, double size) {
        if (spot == null) spot = Texture.upload(PixelData.of(round(64), 64, 64), false);
        for (int i = 0; i < n; i++) {
            // (each has its own time to live, place, way to sway and brightness, all out of its number)
            double life = 3 + i * 0.61 % 2.6, at = (time + i * 1.37) % life / life, from = 0.07 + i * 0.3877 % 0.86;
            double x = w * (from + 0.033 * Math.sin(time * 0.9 + i * 2.1) * at + 0.045 * at), y = h * (foot - high * at * (0.55 + i * 0.29 % 0.45));
            double d = size * (1 + i % 4 * 0.33);
            float lit = (float) (Math.min(1, at * 6) * (1 - at) * (0.7 + 0.3 * Math.sin(time * 9 + i)));
            batch.glowRect(spot, (float) (x - d / 2), (float) (y - d / 2), (float) d, (float) d, 0, 0, 1, 1, 1, 0.55f, 0.16f, lit);
        }
    }

    /** A soft white spot, {@code n} across. */
    private static int[] round(int n) {
        int[] argb = new int[n * n];
        for (int i = 0; i < argb.length; i++) {
            double x = (i % n + 0.5) / n * 2 - 1, y = (i / n + 0.5) / n * 2 - 1;
            argb[i] = (int) Math.round(255 * Math.pow(Math.max(0, 1 - x * x - y * y), 2)) << 24 | 0xFFFFFF;
        }
        return argb;
    }

    @Override
    public void close() {
        if (spot != null) spot.close();
        spot = null;
    }
}
