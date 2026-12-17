package com.larsons.game.mp;

import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Slots;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;

/**
 * How one slot machine's reels turn, as this game shows them - the same on
 * the machine itself ({@link SlotProps}) and over it ({@link SlotPanel}). When
 * the host says the handle was pulled, the reels turn from where they stood to
 * where the host says they stop ({@link Reels#reel}), kept to the host's clock,
 * so they land as the host pays; between spins they stand where the last one
 * left them. Joining while a machine's reels turn, they turn on from where the
 * host is in its spin.
 */
final class ReelMotion {

    /** The spin shown (its number); seconds into it (its whole length once it has landed). */
    private int spin = Integer.MIN_VALUE;
    private double t, length;
    /** Where the reels turn from and to; whether the last reel turns longer (a big win waiting on it). */
    private int[] from = new int[Reels.REELS], to = new int[Reels.REELS];
    private boolean teased;
    private Reels.Theme theme = Reels.theme(0);
    private int lines = Reels.LINES;
    private long lineBet;

    /** Moved on {@code dt} seconds, as machine {@code m} now stands. */
    void update(Session.Slot m, double dt) {
        Protocol.SlotState st = m.state();
        // how far into its spin the host's clock says it is (its whole length once the host has paid it: a game
        // behind - a slow frame - catches up then too)
        double clock = m.into();
        boolean spinning = st.phase() == Slots.Phase.SPINNING.ordinal();
        if (st.spin() != spin) {
            // a spin not seen before: from how far into it the host is (one that has landed already, landed)
            spin = st.spin();
            from = st.from();
            to = st.stops();
            theme = Reels.theme(st.theme());
            lines = st.lines();
            lineBet = st.lineBet();
            teased = Reels.teased(theme, to, lines);
            length = Reels.length(teased);
            t = spinning ? Math.max(0, Math.min(length, clock)) : length;
        } else if (t < length) {
            // on with the frame, kept to the host's clock (a slow frame never leaves the reels behind; a long
            // hold-up catches up at once) - and never back
            double next = t + dt, gap = clock - next;
            next += gap > 1 ? gap : gap * Math.min(1, dt * 4);
            t = Math.min(length, Math.max(t, next));
        }
    }

    /** Reel {@code reel} now: where it is along its strip, and how blurred. */
    Reels.Reel reel(int reel) {
        return Reels.reel(reel, from[reel], to[reel], t, teased);
    }

    /** The spin shown (its number). */
    int spin() {
        return spin;
    }

    /** Seconds into the spin shown. */
    double into() {
        return t;
    }

    /** Whether reel {@code reel} has come to its stop (just past it, settling back). */
    boolean stopped(int reel) {
        return t >= Reels.landsAt(reel, teased);
    }

    /** Whether every reel has settled in its stop. */
    boolean landed() {
        return t >= Reels.landsAt(Reels.REELS - 1, teased) + Reels.SETTLE;
    }

    /** Whether the last reel turns longer this spin: two of a big win's symbol are on a line already. */
    boolean teased() {
        return teased;
    }

    /** Where the reels stop this spin. */
    int[] stops() {
        return to.clone();
    }

    Reels.Theme theme() {
        return theme;
    }

    /** The lines played this spin, and a line's bet. */
    int lines() {
        return lines;
    }

    long lineBet() {
        return lineBet;
    }
}
