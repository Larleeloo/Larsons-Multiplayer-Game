package com.larsons.game.lobby;

import java.util.Arrays;

/**
 * The player's own copy of themselves, a step ahead of the host.
 *
 * <p>Every tick the player's input is played here at once ({@link #step}), so
 * moving and looking never wait for the network, and kept - the input and
 * where it left the player - until the host has played it too. Each
 * snapshot says which input the host had played last and where that left the
 * player ({@link #reconcile}): when that is where this copy was after the same
 * input, all is well (and with {@link Move} giving the same bits on every
 * machine, it is, unless a packet went missing); when it is not, the host's
 * word is taken and the inputs it has not played yet are played again on top.
 * The jump that makes is smoothed away over a moment ({@link #drawn}) rather
 * than shown.
 */
public final class Predictor {

    /** Inputs kept for replaying (about eight seconds of them). */
    static final int HISTORY = 512;
    /** How far apart the host's numbers and these may be and still count as the same (m, m/s). */
    static final double SAME = 1e-4;
    /** A correction farther than this (a respawn) jumps instead of being smoothed. */
    static final double SMOOTH_MAX = 2.5;
    /** How long a correction takes to fade, seconds (to a third of it). */
    static final double SMOOTH_TIME = 0.1;
    /** A tick that moved the player farther than this went through a doorway (metres; a sprint is 0.12). */
    static final double THROUGH = 1.0;

    private final PlayerInput[] inputs = new PlayerInput[HISTORY];
    private final PlayerState[] after = new PlayerState[HISTORY];
    private final int[] seqs = new int[HISTORY];
    private final PlayerState now = new PlayerState(), prev = new PlayerState();
    private final PlayerState scratch = new PlayerState();
    private int next;
    private double errX, errY, errZ;
    private int corrections;
    private double lastCorrection;

    /** Start at {@code start} (where the host put the player), numbering inputs from {@code firstSeq}. */
    public Predictor(PlayerState start, int firstSeq) {
        Arrays.fill(seqs, Integer.MIN_VALUE);
        for (int i = 0; i < HISTORY; i++) after[i] = new PlayerState();
        now.copyFrom(start);
        prev.copyFrom(start);
        next = firstSeq;
        remember(firstSeq - 1, null, start);
    }

    private void remember(int seq, PlayerInput in, PlayerState s) {
        int i = Math.floorMod(seq, HISTORY);
        seqs[i] = seq;
        inputs[i] = in;
        after[i].copyFrom(s);
    }

    /**
     * Play one tick of {@code want} (numbered and rounded as it will travel)
     * and return the input as played - the one to send to the host.
     */
    public PlayerInput step(World w, PlayerInput want) {
        PlayerInput in = new PlayerInput(want);
        in.seq = next++;
        in.quantize();
        prev.copyFrom(now);
        Move.step(w, now, in);
        now.quantize();
        through();
        remember(in.seq, in, now);
        return in;
    }

    /**
     * After a tick that went through a doorway into another room (a jump far farther than any step):
     * the last tick's step taken on this side of it, so the player is drawn coming out of the doorway
     * rather than flying across the world between the two.
     */
    private void through() {
        double dx = now.x - prev.x, dy = now.y - prev.y, dz = now.z - prev.z;
        if (dx * dx + dy * dy + dz * dz < THROUGH * THROUGH) return;
        prev.copyFrom(now);
        prev.x -= now.vx * Move.TICK;
        prev.y -= now.vy * Move.TICK;
        prev.z -= now.vz * Move.TICK;
        // (and what was left of a correction belongs to where the player was)
        errX = errY = errZ = 0;
    }

    /**
     * The host had played up to input {@code ack} and found the player at
     * {@code host}: check this copy against it, and put it right if it is not.
     *
     * @return how far the player was put, metres (0: nothing to put right)
     */
    public double reconcile(World w, int ack, PlayerState host) {
        if (ack - next >= 0) return 0;              // an input never made here: not this copy's snapshot
        int i = Math.floorMod(ack, HISTORY);
        if (seqs[i] == ack && same(after[i], host)) return 0;
        // put right: from the host's word, play again what it has not seen yet
        scratch.copyFrom(host);
        boolean complete = true;
        remember(ack, seqs[i] == ack ? inputs[i] : null, scratch);
        PlayerState before = null;
        for (int seq = ack + 1; seq - next < 0; seq++) {
            int j = Math.floorMod(seq, HISTORY);
            if (seqs[j] != seq || inputs[j] == null) {
                complete = false;       // older than what is kept: the host's word as it is, then
                break;
            }
            if (seq == next - 1) before = new PlayerState(scratch);
            Move.step(w, scratch, inputs[j]);
            scratch.quantize();
            after[j].copyFrom(scratch);
        }
        double dx = now.x - scratch.x, dy = now.y - scratch.y, dz = now.z - scratch.z;
        double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
        now.copyFrom(scratch);
        if (before != null) {
            prev.copyFrom(before);
        } else {
            prev.x -= dx;           // nothing to play again: the last tick's step moves over with it
            prev.y -= dy;
            prev.z -= dz;
        }
        double sx = now.x - prev.x, sy = now.y - prev.y, sz = now.z - prev.z;
        if (sx * sx + sy * sy + sz * sz >= THROUGH * THROUGH) {
            // (the last tick played again went through a doorway: drawn coming out of it)
            prev.copyFrom(now);
            prev.x -= now.vx * Move.TICK;
            prev.y -= now.vy * Move.TICK;
            prev.z -= now.vz * Move.TICK;
        }
        if (!complete) {
            Arrays.fill(seqs, Integer.MIN_VALUE);
            remember(next - 1, null, now);
        }
        if (moved > SMOOTH_MAX) {
            errX = errY = errZ = 0;
        } else {
            errX += dx;
            errY += dy;
            errZ += dz;
        }
        if (moved > 1e-3) {
            corrections++;
            lastCorrection = moved;
        }
        return moved;
    }

    static boolean same(PlayerState a, PlayerState b) {
        return Math.abs(a.x - b.x) <= SAME && Math.abs(a.y - b.y) <= SAME && Math.abs(a.z - b.z) <= SAME
                && Math.abs(a.vx - b.vx) <= SAME * 10 && Math.abs(a.vy - b.vy) <= SAME * 10
                && Math.abs(a.vz - b.vz) <= SAME * 10 && a.flags() == b.flags() && a.lastButtons == b.lastButtons
                && a.emote == b.emote && a.emoteSeq == b.emoteSeq && Math.abs(a.emoteLeft - b.emoteLeft) < 0.0015;
    }

    /** Let the last corrections fade by {@code dt} seconds. */
    public void fade(double dt) {
        double k = Math.exp(-dt / SMOOTH_TIME);
        errX *= k;
        errY *= k;
        errZ *= k;
        if (Math.abs(errX) + Math.abs(errY) + Math.abs(errZ) < 1e-5) errX = errY = errZ = 0;
    }

    /**
     * Where to draw the player (and put the camera): {@code alpha} of the way
     * from the last tick to this one, plus what is left of a correction.
     */
    public PlayerState drawn(double alpha, PlayerState into) {
        double a = Math.max(0, Math.min(1, alpha));
        into.copyFrom(now);
        into.x = prev.x + (now.x - prev.x) * a + errX;
        into.y = prev.y + (now.y - prev.y) * a + errY;
        into.z = prev.z + (now.z - prev.z) * a + errZ;
        return into;
    }

    /** The player as of the last tick played (not smoothed). */
    public PlayerState now() {
        return now;
    }

    /** Input {@code seq} as it was played here, or null when it is not kept (too old, or never made). */
    public PlayerInput input(int seq) {
        int i = Math.floorMod(seq, HISTORY);
        return seqs[i] == seq ? inputs[i] : null;
    }

    /** The number the next input gets. */
    public int nextSeq() {
        return next;
    }

    /** How often the host's word differed from this copy's, since joining, and by how much last time. */
    public int corrections() {
        return corrections;
    }

    public double lastCorrection() {
        return lastCorrection;
    }
}
