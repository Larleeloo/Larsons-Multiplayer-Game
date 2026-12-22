package com.larsons.game.shooter;

/**
 * Which moment of the host's world is on a player's screen: a little before the newest snapshot, so that there is one on
 * either side of it to draw between. How little is measured as it goes, by how unevenly the snapshots come in. The moment
 * moves on by one tick each tick, give or take a few hundredths to keep that distance, and jumps only when the line was
 * gone for a while.
 */
public final class Clock {

    /** The most it runs fast or slow, a share of its pace; and how far off, in ticks, it jumps instead. */
    private static final double BENDS = 0.06, JUMPS = 14;

    /** Host ticks less own ticks, as snapshots come in on the whole; how far from that they come, and how far apart, ticks. */
    private double ahead, uneven = 0.5, every = Arena.EVERY;
    private double seen = Double.NaN;
    private int newest;
    private boolean heard;

    /** Snapshot {@code tick} came in at {@code now} (own ticks, with fractions). */
    public void heard(int tick, double now) {
        double o = tick - now;
        if (!heard) {
            ahead = o;
            heard = true;
        } else {
            int gap = tick - newest;
            if (gap <= 0) return;
            every += (Math.min(gap, 8) - every) * 0.05;
            double off = Math.abs(o - ahead);
            if (off > 60) {
                // (the host's computer slept, or this one did)
                ahead = o;
                off = 0;
            }
            // (more uneven at once, less only slowly)
            uneven += (off - uneven) * (off > uneven ? 0.25 : 0.01);
            uneven = Math.min(uneven, 10);
            ahead += (o - ahead) * 0.05;
        }
        newest = tick;
    }

    /** One tick on: the moment seen at {@code now}, in host ticks. NaN until the first snapshot. */
    public double tick(double now) {
        if (!heard) return Double.NaN;
        double want = now + ahead - behind();
        if (Double.isNaN(seen) || Math.abs(want - seen - 1) > JUMPS) {
            seen = Double.isNaN(seen) ? want : Math.max(seen, want);
        } else {
            double off = want - (seen + 1);
            seen += 1 + Math.max(-BENDS, Math.min(BENDS, off * 0.05));
        }
        return seen;
    }

    /** How far behind the snapshots, as they come in, that moment is meant to be, ticks. */
    public double behind() {
        return every + 2 * uneven + 0.25;
    }

    /** The moment seen now, host ticks. */
    public double seen() {
        return seen;
    }

    /** How unevenly snapshots come in, ticks. */
    public double uneven() {
        return uneven;
    }
}
