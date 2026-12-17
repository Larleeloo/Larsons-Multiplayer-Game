package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The slot machines' reels, as every game has them: the symbols painted round
 * them, each machine's theme (its reel strip and what it pays), the five lines
 * across the window, what a spin pays, and how the reels turn and stop. The
 * host works out what a spin pays from it ({@link Slots}); every game shows
 * the same reels turning and landing from it - on the machine itself ({@code
 * mp/SlotProps}) and big on the player's screen ({@code mp/SlotPanel}).
 *
 * <p><b>The reels.</b> Each of a machine's three reels has its theme's strip
 * painted round it, the same on all three, and every stop on it is as likely
 * as any other: no reel is weighted towards near misses, so what a theme
 * returns is plain arithmetic ({@link #rtp}) - about 95 tokens of every 100
 * played, over a long run, on every machine and every line. The window shows
 * three rows of each reel: the stop a reel lands on in the middle, the one
 * before it above and the one after it below.
 *
 * <p><b>The lines.</b> A spin plays one to five lines, in order: the middle
 * row, the top row, the bottom row, then the two diagonals (top left to bottom
 * right, bottom left to top right); each costs the line's bet. A line pays its
 * best {@link Pay}: three of a kind, any three bars on the 777 machines, or the
 * cherries from the left - one, two or three - so many times its bet.
 *
 * <p><b>The look of a spin.</b> The reels wind back a touch, set off one after
 * another and stop left to right, each running a little past its stop and
 * settling back into it ({@link #reel}). When the first two reels have left a
 * big win waiting on a line played, the third keeps turning a while longer
 * ({@link #teased}).
 *
 * <p>The art is 3D-Modeling's {@code multiplayer_lobby/casino_art.py}: the
 * symbols' picture ({@code slot_symbols.png}, in this class's order, four to a
 * row; a blurred cell last) and the machines' glass, whose paytables say what
 * {@link #THEMES} pay - change the two together.
 */
public final class Reels {

    private Reels() {}

    // ------------------------------------------------------------------ the symbols

    /** The symbols, in the order of their picture's cells. */
    public static final int BLANK = 0, SEVEN = 1, BAR = 2, DOUBLE_BAR = 3, TRIPLE_BAR = 4, CHERRY = 5, BELL = 6,
            LEMON = 7, PLUM = 8, COIN = 9, DIAMOND = 10, STAR = 11, HORSESHOE = 12, CLOVER = 13, GRAPES = 14,
            GOLD_BAR = 15, CROWN = 16, MELON = 17;
    /** How many symbols there are; the cell after them in the picture is a reel turning too fast to see. */
    public static final int SYMBOLS = 18, BLUR = 18;

    private static final String[] ONE = {"blank", "seven", "bar", "double bar", "triple bar", "cherry", "bell",
            "lemon", "plum", "coin", "diamond", "star", "horseshoe", "clover", "grapes", "gold bar", "crown", "melon"};
    private static final String[] MANY = {"blanks", "sevens", "bars", "double bars", "triple bars", "cherries",
            "bells", "lemons", "plums", "coins", "diamonds", "stars", "horseshoes", "clovers", "grapes", "gold bars",
            "crowns", "melons"};

    /** "cherry", "bell"... */
    public static String name(int symbol) {
        return symbol >= 0 && symbol < SYMBOLS ? ONE[symbol] : "?";
    }

    // ------------------------------------------------------------------ the window and its lines

    public static final int REELS = 3, ROWS = 3, LINES = 5;

    /** Each line's row on each reel (0: the top row): the middle row, the top, the bottom, the two diagonals. */
    private static final int[][] LINE_ROWS = {{1, 1, 1}, {0, 0, 0}, {2, 2, 2}, {0, 1, 2}, {2, 1, 0}};

    /** The row line {@code line} (0: the first, the middle row) crosses reel {@code reel} on. */
    public static int row(int line, int reel) {
        return LINE_ROWS[line][reel];
    }

    // ------------------------------------------------------------------ the themes

    /**
     * One way a line pays: its first {@code count} symbols from the left are each one of {@code symbols} (three of
     * a kind; any three bars; a cherry or two), and it pays {@code times} the line's bet.
     */
    public record Pay(int[] symbols, int count, int times) {
        public Pay {
            if (symbols.length == 0 || count < 1 || count > REELS || times < 1) throw new IllegalArgumentException();
            symbols = symbols.clone();
        }

        @Override
        public int[] symbols() {
            return symbols.clone();
        }

        /** Whether a line showing {@code line} (one symbol a reel, left to right) pays this. */
        public boolean on(int[] line) {
            for (int i = 0; i < count; i++) if (!has(line[i])) return false;
            return true;
        }

        /** Whether {@code symbol} is one of this pay's. */
        public boolean has(int symbol) {
            for (int s : symbols) if (s == symbol) return true;
            return false;
        }

        /** "three sevens", "any three bars", "two cherries", "a cherry". */
        public String says() {
            if (symbols.length > 1) return "any " + (count == 3 ? "three" : count == 2 ? "two" : "one") + " bars";
            int s = symbols[0];
            return switch (count) {
                case 1 -> (ONE[s].matches("[aeiou].*") ? "an " : "a ") + ONE[s];
                case 2 -> "two " + MANY[s];
                default -> "three " + MANY[s];
            };
        }
    }

    /** Three of one symbol: {@code times} the line's bet. */
    private static Pay three(int symbol, int times) {
        return new Pay(new int[]{symbol}, 3, times);
    }

    /** {@code count} of a symbol from the left (cherries): {@code times} the line's bet. */
    private static Pay left(int symbol, int count, int times) {
        return new Pay(new int[]{symbol}, count, times);
    }

    /**
     * A machine's theme: its name (as its label and its glass have it), the strip painted round each of its reels
     * (one symbol a stop) and what it pays, the most first.
     */
    public record Theme(String name, int[] strip, List<Pay> pays) {
        public Theme {
            if (strip.length < 3) throw new IllegalArgumentException("a strip of " + strip.length);
            strip = strip.clone();
            pays = List.copyOf(pays);
        }

        @Override
        public int[] strip() {
            return strip.clone();
        }

        /** How many stops round a reel. */
        public int stops() {
            return strip.length;
        }

        /** The symbol at {@code stop} (any number: round the reel). */
        public int symbol(int stop) {
            return strip[Math.floorMod(stop, strip.length)];
        }

        /** The most a line pays (times its bet). */
        public int top() {
            int m = 0;
            for (Pay p : pays) m = Math.max(m, p.times());
            return m;
        }

        /** The symbol of its biggest pay (the one its topper and its badge show). */
        public int headline() {
            Pay best = pays.get(0);
            for (Pay p : pays) if (p.times() > best.times()) best = p;
            return best.symbols()[0];
        }

        /** The theme's own symbols, as its strip has them, the rarest first (once each). */
        public int[] symbols() {
            int[] count = new int[SYMBOLS];
            for (int s : strip) count[s]++;
            List<Integer> out = new ArrayList<>();
            for (int s = 0; s < SYMBOLS; s++) if (count[s] > 0) out.add(s);
            out.sort((a, b) -> count[a] != count[b] ? Integer.compare(count[a], count[b]) : Integer.compare(a, b));
            int[] r = new int[out.size()];
            for (int i = 0; i < r.length; i++) r[i] = out.get(i);
            return r;
        }
    }

    /**
     * The five themes, in 3D-Modeling's order ({@code casino_art.SLOT_THEMES}), each returning about 95% ({@link
     * #rtp}): 777 (rare, big wins: the sevens pay 1,000), Jackpot (coins 2,000; often a little), Diamonds, Lucky
     * Stars (the gentlest: stars pay 250), Gold Rush.
     */
    public static final List<Theme> THEMES = List.of(
            new Theme("777", new int[]{SEVEN, BLANK, BLANK, TRIPLE_BAR, BLANK, BLANK, BAR, DOUBLE_BAR, BLANK, BLANK,
                    CHERRY, BLANK, BLANK, BAR, TRIPLE_BAR, BLANK, BLANK, BLANK, DOUBLE_BAR, BLANK, BAR, CHERRY},
                    List.of(three(SEVEN, 1000), three(TRIPLE_BAR, 100), three(DOUBLE_BAR, 60), three(CHERRY, 40),
                            three(BAR, 30), new Pay(new int[]{BAR, DOUBLE_BAR, TRIPLE_BAR}, 3, 12),
                            left(CHERRY, 2, 6), left(CHERRY, 1, 3))),
            new Theme("Jackpot", new int[]{COIN, BELL, PLUM, LEMON, CHERRY, LEMON, PLUM, SEVEN, BELL, CHERRY, LEMON,
                    PLUM, CHERRY, LEMON, BELL, CHERRY, PLUM, SEVEN, LEMON, CHERRY},
                    List.of(three(COIN, 2000), three(SEVEN, 100), three(BELL, 30), three(PLUM, 10), three(LEMON, 5),
                            three(CHERRY, 4), left(CHERRY, 2, 2), left(CHERRY, 1, 1))),
            new Theme("Diamonds", new int[]{DIAMOND, STAR, BELL, CHERRY, BAR, CHERRY, BELL, SEVEN, STAR, BAR, CHERRY,
                    BELL, BAR, CHERRY, STAR, BAR, BELL, SEVEN, CHERRY, BAR},
                    List.of(three(DIAMOND, 750), three(SEVEN, 120), three(STAR, 35), three(BELL, 15), three(BAR, 8),
                            three(CHERRY, 6), left(CHERRY, 2, 2), left(CHERRY, 1, 1))),
            new Theme("Lucky Stars", new int[]{HORSESHOE, CLOVER, BELL, GRAPES, CHERRY, CHERRY, BELL, STAR, CLOVER,
                    GRAPES, HORSESHOE, BELL, CHERRY, GRAPES, CLOVER, CHERRY, BELL, STAR, GRAPES, CHERRY},
                    List.of(three(STAR, 250), three(HORSESHOE, 80), three(CLOVER, 25), three(BELL, 14),
                            three(GRAPES, 8), three(CHERRY, 5), left(CHERRY, 2, 2), left(CHERRY, 1, 1))),
            new Theme("Gold Rush", new int[]{GOLD_BAR, BELL, CHERRY, MELON, SEVEN, CHERRY, MELON, CROWN, BELL, CHERRY,
                    MELON, CHERRY, MELON, MELON, SEVEN, BELL, CHERRY, CROWN, CHERRY, MELON},
                    List.of(three(GOLD_BAR, 1200), three(CROWN, 100), three(SEVEN, 60), three(BELL, 18),
                            three(MELON, 5), three(CHERRY, 4), left(CHERRY, 2, 2), left(CHERRY, 1, 1))));

    /** Theme {@code i} (any number: round the list). */
    public static Theme theme(int i) {
        return THEMES.get(Math.floorMod(i, THEMES.size()));
    }

    /**
     * The theme a machine labelled {@code label} has: the one its label names in brackets ("Slot machine 7 (Lucky
     * Stars)"), or else by its number, as 3D-Modeling deals them out. An index into {@link #THEMES}.
     */
    public static int themeOf(String label, String id) {
        int open = label.lastIndexOf('('), close = label.lastIndexOf(')');
        if (open >= 0 && close > open) {
            String named = label.substring(open + 1, close).trim().toLowerCase(Locale.ROOT);
            for (int i = 0; i < THEMES.size(); i++) {
                if (THEMES.get(i).name().toLowerCase(Locale.ROOT).equals(named)) return i;
            }
        }
        int n = 0;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c >= '0' && c <= '9') n = Math.min(1_000_000, n * 10 + (c - '0'));
        }
        return Math.floorMod(n - 1, THEMES.size());
    }

    // ------------------------------------------------------------------ what a spin shows and pays

    /** The symbol reel {@code reel} shows in row {@code row} (0: the top) when it has stopped at {@code stops[reel]}. */
    public static int shown(Theme t, int[] stops, int reel, int row) {
        return t.symbol(stops[reel] + row - 1);
    }

    /** What line {@code line} shows, left to right. */
    public static int[] line(Theme t, int[] stops, int line) {
        int[] out = new int[REELS];
        for (int r = 0; r < REELS; r++) out[r] = shown(t, stops, r, row(line, r));
        return out;
    }

    /** The best of a theme's pays a line showing {@code line} wins (an index into its pays), or -1: none. */
    public static int best(Theme t, int[] line) {
        int best = -1;
        for (int p = 0; p < t.pays().size(); p++) {
            if (t.pays().get(p).on(line) && (best < 0 || t.pays().get(p).times() > t.pays().get(best).times())) best = p;
        }
        return best;
    }

    /** A line that pays: which line (0: the middle row), which of the theme's pays, how many times the line's bet. */
    public record Win(int line, int pay, int times) {}

    /** The lines that pay when the reels stop at {@code stops} with the first {@code lines} played. */
    public static List<Win> wins(Theme t, int[] stops, int lines) {
        List<Win> out = new ArrayList<>();
        for (int l = 0; l < Math.min(lines, LINES); l++) {
            int p = best(t, line(t, stops, l));
            if (p >= 0) out.add(new Win(l, p, t.pays().get(p).times()));
        }
        return out;
    }

    /** What {@code wins} pay at {@code lineBet} a line (the tokens back). */
    public static long paid(List<Win> wins, long lineBet) {
        long n = 0;
        for (Win w : wins) n += w.times() * lineBet;
        return n;
    }

    /**
     * What a theme returns: of every token played on a line, how much comes back over all the ways the reels can
     * stop (each as likely as any other) - the same on every line.
     */
    public static double rtp(Theme t) {
        int n = t.stops();
        long back = 0;
        int[] line = new int[REELS];
        for (int a = 0; a < n; a++) {
            line[0] = t.symbol(a);
            for (int b = 0; b < n; b++) {
                line[1] = t.symbol(b);
                for (int c = 0; c < n; c++) {
                    line[2] = t.symbol(c);
                    int p = best(t, line);
                    if (p >= 0) back += t.pays().get(p).times();
                }
            }
        }
        return back / ((double) n * n * n);
    }

    // ------------------------------------------------------------------ how a spin looks

    /** Seconds: between one reel setting off and the next; the wind back before it goes; getting up to speed. */
    public static final double START_GAP = 0.1, WIND_TIME = 0.14, SPEED_UP = 0.22;
    /** Seconds: slowing to a stop, and settling back from just past it. */
    public static final double SLOW_DOWN = 0.36, SETTLE = 0.2;
    /** When each reel comes to its stop, seconds into a spin. */
    private static final double[] LANDS = {1.0, 1.42, 1.84};
    /** How much longer the last reel turns when a big win waits on it (seconds), and how big a win that is (times a line's bet). */
    public static final double TEASE = 1.3;
    public static final int TEASE_PAYS = 50;
    /** How fast a reel turns (stops a second); how far it winds back first and runs past its stop (stops). */
    public static final double SPEED = 17, WIND = 0.14, OVER = 0.2;
    /** A reel turning faster than the first (stops a second) starts to blur; faster than the second it is all blur. */
    static final double BLUR_FROM = 6, BLUR_ALL = 11;
    /** A moment between the last reel settling and the spin being paid (seconds). */
    static final double AFTER = 0.15;

    /**
     * Whether the reels stopping at {@code stops}, with {@code lines} played, leave a big win waiting on the third
     * reel: two of a symbol whose three pay at least {@link #TEASE_PAYS} times on a line played. Then it turns
     * {@link #TEASE} seconds longer.
     */
    public static boolean teased(Theme t, int[] stops, int lines) {
        for (int l = 0; l < Math.min(lines, LINES); l++) {
            int a = shown(t, stops, 0, row(l, 0)), b = shown(t, stops, 1, row(l, 1));
            if (a != b) continue;
            for (Pay p : t.pays()) {
                if (p.count() == REELS && p.symbols().length == 1 && p.has(a) && p.times() >= TEASE_PAYS) return true;
            }
        }
        return false;
    }

    /** When reel {@code reel} comes to its stop, seconds into a spin (just past it; settled {@link #SETTLE} later). */
    public static double landsAt(int reel, boolean teased) {
        return LANDS[reel] + (teased && reel == REELS - 1 ? TEASE : 0);
    }

    /** How long a spin lasts, from the handle to the pay: every reel settled, and a moment more. */
    public static double length(boolean teased) {
        return landsAt(REELS - 1, teased) + SETTLE + AFTER;
    }

    /**
     * A reel at a moment of a spin: where it is along its strip - in stops, the one at the window's middle; between
     * two while it turns - and how blurred it looks (0: sharp, to 1: all blur).
     */
    public record Reel(double position, double blur) {}

    /**
     * Reel {@code reel} {@code t} seconds into a spin from stop {@code from} (where it stood) to stop {@code to}.
     * It turns so the symbols go down the window: the position falls - a little way back up first, then faster and
     * faster; once it is all blur it is (unseen) put where it will run to its stop at the same speed, slows to a
     * stop just past it, and settles back into it. Before the spin ({@code t <= 0}) it is at {@code from}; after,
     * at {@code to}. The same in every game.
     */
    public static Reel reel(int reel, int from, int to, double t, boolean teased) {
        double start = reel * START_GAP, lands = landsAt(reel, teased);
        if (t <= start) return new Reel(from, 0);
        if (t >= lands + SETTLE) return new Reel(to, 0);
        double u = t - start;
        if (u < WIND_TIME) {
            // a touch back up, and down again
            return new Reel(from + WIND * Math.sin(Math.PI * u / WIND_TIME), 0);
        }
        u -= WIND_TIME;
        double v0 = WIND * Math.PI / WIND_TIME;     // as fast as the wind back came down again
        if (u < SPEED_UP) {
            double a = (SPEED - v0) / SPEED_UP, speed = v0 + a * u;
            return new Reel(from - v0 * u - a * u * u / 2, blur(speed));
        }
        if (t < lands) {
            // the rest of the way, worked back from the stop: at full speed, then slowing evenly to nothing just past it
            double before = lands - t;
            double left = before >= SLOW_DOWN ? SPEED * SLOW_DOWN / 2 + SPEED * (before - SLOW_DOWN)
                    : SPEED * before * before / (2 * SLOW_DOWN);
            double speed = before >= SLOW_DOWN ? SPEED : SPEED * before / SLOW_DOWN;
            return new Reel(to - OVER + left, blur(speed));
        }
        // just past the stop: back into it
        double s = (t - lands) / SETTLE;
        return new Reel(to - OVER * (1 - s * s * (3 - 2 * s)), 0);
    }

    private static double blur(double speed) {
        return Math.max(0, Math.min(1, (speed - BLUR_FROM) / (BLUR_ALL - BLUR_FROM)));
    }
}
