package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * A slot machine, as the host runs it: one player on its stool at a time,
 * three reels painted with its theme's symbols and five lines across the
 * window ({@link Reels}). The player picks what a line is worth (from the
 * machine's least to its most) and how many lines to play (one to five);
 * pulling the handle takes the line's bet times the lines from their tokens,
 * and the host draws where each reel stops - every stop as likely as any other.
 * Every game shows the reels turning and landing there ({@link Reels#reel});
 * once the last has settled, every line played that pays is paid - its pay
 * times the line's bet - and the machine is ready for the next pull.
 *
 * <p>A player who gets up (or leaves the lobby) while their reels turn has
 * them land all the same, and what they win is theirs; nobody else sits down
 * until they have. A player without the machine's least left after a spin gets
 * up. Only the host's tick thread uses a machine.
 */
public final class Slots {

    public enum Phase { IDLE, SPINNING }

    /** A line pays at least this many times its bet: the whole lobby hears of it. */
    public static final int SHOUT = 100;

    private final String id, label;
    private final int theme;
    private final long least, most;
    private final RandomGenerator random;
    /** Who plays it (0: nobody); whether they got up while their reels turn. */
    private int player;
    private boolean gone;
    private Phase phase = Phase.IDLE;
    private double left, length;
    private int spin;
    /** Where the reels stood before this spin, and where they stop. */
    private final int[] from = new int[Reels.REELS], stops = new int[Reels.REELS];
    private boolean teased;
    /** This spin's (or the last one's): a line's bet, how many lines, the whole bet, what it paid (once landed). */
    private long lineBet, staked, won;
    private int lines = Reels.LINES;
    /** The player's spins since they sat down, and the number of their game's last ask the machine has heard. */
    private int played, heard;
    private String news = "", shout;
    private final List<Integer> stood = new ArrayList<>();
    private boolean changed = true;
    /** For the tests: where the next spins stop (each used once), in order. */
    private final List<int[]> rigged = new ArrayList<>();

    public Slots(String id, String label, int theme, long least, long most, RandomGenerator random) {
        if (least <= 0 || most < least) throw new IllegalArgumentException("lines of " + least + " to " + most);
        this.id = id;
        this.label = label;
        this.theme = Math.floorMod(theme, Reels.THEMES.size());
        this.least = least;
        this.most = most;
        this.random = random;
        this.lineBet = least;
        int n = theme().stops();
        for (int r = 0; r < Reels.REELS; r++) stops[r] = from[r] = random.nextInt(n);
    }

    // ------------------------------------------------------------------ what players do

    /** {@code player} sits down at the machine: null, or why they cannot. */
    public String sit(int player, Holdem.Bank bank) {
        if (playing(player)) return null;
        if (this.player != 0) {
            return gone && phase == Phase.SPINNING ? "Wait a moment: " + label + "'s reels are still turning."
                    : "Someone is playing " + label + ".";
        }
        if (bank.tokens(player) < least) {
            return label + " needs at least " + tokens(least) + " to play (one line at its smallest bet).";
        }
        this.player = player;
        gone = false;
        lineBet = least;
        lines = Reels.LINES;
        won = staked = 0;
        played = heard = 0;
        news = "";
        changed = true;
        return null;
    }

    /** {@code player} gets up (or leaves the lobby): their reels land all the same if they are turning. */
    public void leave(int player, Holdem.Bank bank) {
        if (!playing(player)) return;
        if (phase == Phase.SPINNING) gone = true;
        else clear();
        changed = true;
    }

    /**
     * {@code player} pulls the handle (their game's ask {@code ask}): {@code lines} lines (1 to 5) at {@code
     * lineBet} each. Null, or why not.
     */
    public String spin(int player, long lineBet, int lines, int ask, Holdem.Bank bank) {
        if (!playing(player)) return "Sit down at " + label + " first.";
        heard = ask;
        changed = true;
        if (phase == Phase.SPINNING) return "The reels are still turning.";
        if (lines < 1 || lines > Reels.LINES) return "Play one to " + Reels.LINES + " lines.";
        if (lineBet < least) return "The smallest bet on a line at " + label + " is " + tokens(least) + ".";
        if (lineBet > most) return "The most on a line at " + label + " is " + tokens(most) + ".";
        long cost = lineBet * lines;
        long have = bank.tokens(player);
        if (have < cost) {
            return have <= 0 ? "You're out of tokens." : "That spin takes " + tokens(cost) + ": you have " + tokens(have) + ".";
        }
        bank.take(player, cost);
        this.lineBet = lineBet;
        this.lines = lines;
        staked = cost;
        won = 0;
        System.arraycopy(stops, 0, from, 0, Reels.REELS);
        int[] to = rigged.isEmpty() ? null : rigged.remove(0);
        for (int r = 0; r < Reels.REELS; r++) {
            stops[r] = to != null ? Math.floorMod(to[r], theme().stops()) : random.nextInt(theme().stops());
        }
        teased = Reels.teased(theme(), stops, lines);
        length = Reels.length(teased);
        left = length;
        spin++;
        played++;
        phase = Phase.SPINNING;
        news = "";
        return null;
    }

    // ------------------------------------------------------------------ the host's tick

    /** Move on {@code dt} seconds: the reels turning, and the spin paid once they have landed. */
    public void update(double dt, Holdem.Bank bank) {
        if (phase == Phase.SPINNING && (left -= dt) <= 0) settle(bank);
    }

    /** The reels have landed: every line played that pays, paid; the player told how they did. */
    private void settle(Holdem.Bank bank) {
        Reels.Theme t = theme();
        List<Reels.Win> wins = Reels.wins(t, stops, lines);
        won = Reels.paid(wins, lineBet);
        if (won > 0) bank.give(player, won);
        Reels.Win best = null;
        for (Reels.Win w : wins) if (best == null || w.times() > best.times()) best = w;
        String what = best == null ? "" : t.pays().get(best.pay()).says();
        // (the screen at the machine shows each spin; one who got up from it is told how it went)
        String why = !gone ? "" : won > staked ? "Won " + tokens(won - staked) + " at " + label + " (" + what + ")"
                : won > 0 ? "Back " + tokens(won) + " of " + tokens(staked) + " at " + label
                : "Lost " + tokens(staked) + " at " + label;
        bank.hand(player, staked, won, why);
        String who = bank.name(player);
        news = won <= 0 ? "" : who + " wins " + tokens(won) + " (" + what + ")";
        if (best != null && best.times() >= SHOUT) {
            shout = who + " hits " + what + " on " + label + ": " + tokens(won) + "!";
        }
        phase = Phase.IDLE;
        left = 0;
        changed = true;
        if (gone) {
            clear();
        } else if (bank.tokens(player) < least) {
            stood.add(player);
            clear();
        }
    }

    /** The host stops: a spin that has not landed yet given back. */
    public void refundAll(Holdem.Bank bank) {
        if (phase == Phase.SPINNING && player != 0 && staked > 0) bank.give(player, staked);
        phase = Phase.IDLE;
        staked = 0;
    }

    private void clear() {
        player = 0;
        gone = false;
        played = heard = 0;
        won = 0;
    }

    // ------------------------------------------------------------------ what is shown

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** Its theme: an index into {@link Reels#THEMES}. */
    public int themeIndex() {
        return theme;
    }

    public Reels.Theme theme() {
        return Reels.theme(theme);
    }

    /** The least and the most on a line. */
    public long least() {
        return least;
    }

    public long most() {
        return most;
    }

    public Phase phase() {
        return phase;
    }

    /** Seconds left of the spin. */
    public double left() {
        return Math.max(0, left);
    }

    /** The spin's whole length ({@link Reels#length}). */
    public double length() {
        return length;
    }

    /** How many spins there have been. */
    public int spins() {
        return spin;
    }

    /** Where the reels stood before this spin. */
    public int[] from() {
        return from.clone();
    }

    /** Where the reels stop (from the moment the handle is pulled). */
    public int[] stops() {
        return stops.clone();
    }

    /** Who plays it (0: nobody), and whether they got up while their reels turn. */
    public int player() {
        return player;
    }

    public boolean gone() {
        return gone;
    }

    /** Whether {@code player} plays it (and has not got up). */
    public boolean playing(int player) {
        return player != 0 && this.player == player && !gone;
    }

    /** This spin's (or the last's) bet on a line, lines played, and the whole bet. */
    public long lineBet() {
        return lineBet;
    }

    public int lines() {
        return lines;
    }

    public long staked() {
        return staked;
    }

    /** What the last spin paid, once its reels have landed (0: nothing yet, or nothing). */
    public long won() {
        return won;
    }

    /** The player's spins since they sat down. */
    public int played() {
        return played;
    }

    /** The number of the player's game's last ask heard. */
    public int heard() {
        return heard;
    }

    /** What just happened, in a line ("Neon wins 30 (three bells)"). */
    public String news() {
        return news;
    }

    /** A win the whole lobby should hear of, once (null: none). */
    public String takeShout() {
        String s = shout;
        shout = null;
        return s;
    }

    /** Players the machine stood up since the last call (out of tokens for its least). */
    public List<Integer> takeStood() {
        if (stood.isEmpty()) return List.of();
        List<Integer> out = List.copyOf(stood);
        stood.clear();
        return out;
    }

    /** Whether anything shown has changed since the last call. */
    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    static String tokens(long n) {
        return com.larsons.game.tokens.Tokens.count(n, "token");
    }

    // ------------------------------------------------------------------ for the tests

    /** The next spins stop at these (three stops each), in order. */
    void rig(int[]... spins) {
        for (int[] s : spins) rigged.add(s.clone());
    }
}
