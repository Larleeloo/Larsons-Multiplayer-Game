package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The casino's roulette wheel and the layout it is bet on: double zero, as
 * the felt says ("LARSON'S CASINO · DOUBLE ZERO") - thirty-eight pockets, 0
 * and 00 then 1 to 36 - in the order an American wheel has them round it,
 * red and black as theirs are.
 *
 * <p>Every bet the layout takes is a {@link Spot}: the numbers it covers, what
 * it pays (35 to 1 on one number, 17 to 1 on two... the fewer numbers, the
 * more) and where its chips lie on the felt. The places are measured on the
 * felt's own picture (3D-Modeling's {@code casino_art.felt_roulette}, 2048 x
 * 1024): the numbers in three rows of twelve, 3 6 9 ... 36 along the top (the
 * far side from the players) and 1 4 7 ... 34 along the bottom; 0 to their
 * left over 00; the columns' "2 to 1" at their right; the dozens under them,
 * and under those the even-money bets (1 to 18, even, red, black, odd, 19 to
 * 36). A chip on a line between numbers covers both (a split), where four meet
 * all four (a corner), on the outside line of a column its three (a street),
 * where two streets meet all six; on the zeros' edge the splits and the trios
 * with them, and at its foot the top line (0, 00, 1, 2, 3: six to one).
 */
public final class Wheel {

    private Wheel() {}

    /** The pockets: 0 to 36 are those numbers, 37 is 00. */
    public static final int DOUBLE_ZERO = 37, POCKETS = 38;

    /** The pockets round the wheel, clockwise as seen from above, from 0 (casino_art's ROULETTE_ORDER). */
    private static final int[] ORDER = {0, 28, 9, 26, 30, 11, 7, 20, 32, 17, 5, 22, 34, 15, 3, 24, 36, 13, 1,
            DOUBLE_ZERO, 27, 10, 25, 29, 12, 8, 19, 31, 18, 6, 21, 33, 16, 4, 23, 35, 14, 2};
    private static final int[] PLACE = new int[POCKETS];

    /** A number's colour. */
    public static final int GREEN = 0, RED = 1, BLACK = 2;
    private static final int[] REDS = {1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36};
    private static final long RED_MASK;

    static {
        for (int i = 0; i < ORDER.length; i++) PLACE[ORDER[i]] = i;
        long m = 0;
        for (int r : REDS) m |= 1L << r;
        RED_MASK = m;
    }

    /** Whether {@code pocket} is one (0 to 36, or 00). */
    public static boolean real(int pocket) {
        return pocket >= 0 && pocket < POCKETS;
    }

    /** {@link #GREEN} (0 and 00), {@link #RED} or {@link #BLACK}. */
    public static int colour(int pocket) {
        if (pocket <= 0 || pocket >= DOUBLE_ZERO) return GREEN;
        return (RED_MASK >>> pocket & 1) != 0 ? RED : BLACK;
    }

    /** "17", "0", "00". */
    public static String name(int pocket) {
        return pocket == DOUBLE_ZERO ? "00" : String.valueOf(pocket);
    }

    /** "17 red", "00 green". */
    public static String describe(int pocket) {
        return name(pocket) + " " + switch (colour(pocket)) {
            case RED -> "red";
            case BLACK -> "black";
            default -> "green";
        };
    }

    /** Where {@code pocket} is round the wheel: 0 (the 0) to 37, clockwise seen from above. */
    public static int placeOf(int pocket) {
        return PLACE[pocket];
    }

    /** The pocket at {@code place} round the wheel. */
    public static int pocketAt(int place) {
        return ORDER[Math.floorMod(place, POCKETS)];
    }

    // ------------------------------------------------------------------ the layout

    /** What kind of bet a spot is, and what it pays to one. */
    public enum Kind {
        STRAIGHT("Straight up", 35), SPLIT("Split", 17), STREET("Street", 11), TRIO("Trio", 11),
        CORNER("Corner", 8), TOP_LINE("Top line", 6), SIX_LINE("Six line", 5), COLUMN("Column", 2),
        DOZEN("Dozen", 2), EVEN_MONEY("Even money", 1);

        public final String label;
        public final int pays;

        Kind(String label, int pays) {
            this.label = label;
            this.pays = pays;
        }
    }

    /**
     * A place on the layout to bet: its number ({@code id}: how the wire says it), its kind, its name ("Split
     * 14 · 17", "Red") and a shorter one for a move popping up ("split 14/17", "red"), the pockets it covers
     * (a bit each), and where its chips lie: {@code (u, v)}, across and down the felt's picture (0 to 1).
     */
    public record Spot(int id, Kind kind, String name, String brief, long covers, double u, double v) {

        /** Whether the ball in {@code pocket} wins this bet. */
        public boolean wins(int pocket) {
            return real(pocket) && (covers >>> pocket & 1) != 0;
        }

        /** What it pays to one. */
        public int pays() {
            return kind.pays;
        }

        /** What a winning bet of {@code amount} gives back: the bet itself and what it won. */
        public long returns(long amount) {
            return amount * (kind.pays + 1L);
        }

        /** The pockets it covers, lowest first (00 last). */
        public int[] pockets() {
            int[] out = new int[Long.bitCount(covers)];
            int n = 0;
            for (int p = 0; p < POCKETS; p++) if ((covers >>> p & 1) != 0) out[n++] = p;
            return out;
        }
    }

    /**
     * The numbers' grid on the felt's picture (as fractions of it): from (X0, Y0) to (X1, Y1), twelve
     * columns across and three rows down; the zeros' left edge at ZX; the columns' "2 to 1" boxes one
     * column wide at its right; the dozens and then the even-money bets under it, each {@link #BOX} high.
     */
    public static final double X0 = 0.13, X1 = 0.86, Y0 = 0.08, Y1 = 0.58, ZX = 0.04;
    public static final double CW = (X1 - X0) / 12, CH = (Y1 - Y0) / 3, BOX = 0.8 * CH;
    /** The felt's picture is twice as wide as it is high. */
    public static final double ASPECT = 2;
    /** How near a line counts as on it, across and down (a fraction of a number's box). */
    private static final double NEAR_X = 0.24 * CW, NEAR_Y = 0.2 * CH;

    private static final List<Spot> SPOTS;
    private static final Map<Long, Integer> BY_COVERS = new HashMap<>();
    /** Where each kind's spots begin in the list. */
    public static final int FIRST_OUTSIDE;

    static {
        List<Spot> s = new ArrayList<>();
        // one number: the spot's number is the pocket's
        for (int p = 0; p < POCKETS; p++) {
            double u, v;
            if (p == 0) {
                u = (X0 + ZX) / 2;
                v = Y0 + 0.8 * CH;
            } else if (p == DOUBLE_ZERO) {
                u = (X0 + ZX) / 2;
                v = Y0 + 2.2 * CH;
            } else {
                u = cellU(col(p));
                v = cellV(row(p));
            }
            add(s, Kind.STRAIGHT, name(p), name(p), mask(p), u, v);
        }
        // two: the zeros' splits, then up and down a column, then across
        add2(s, 0, DOUBLE_ZERO, (X0 + ZX) / 2, Y0 + 1.5 * CH);
        add2(s, 0, 3, X0, Y0 + 0.5 * CH);
        add2(s, 0, 2, X0, Y0 + 1.25 * CH);
        add2(s, DOUBLE_ZERO, 2, X0, Y0 + 1.75 * CH);
        add2(s, DOUBLE_ZERO, 1, X0, Y0 + 2.5 * CH);
        for (int n = 1; n <= 36; n++) if (n % 3 != 0) add2(s, n, n + 1, cellU(col(n)), Y0 + row(n) * CH);
        for (int n = 1; n <= 33; n++) add2(s, n, n + 3, X0 + (col(n) + 1) * CW, cellV(row(n)));
        // three: the streets, on the outside line of each column; the trios with the zeros
        for (int c = 0; c < 12; c++) {
            int n = 3 * c + 1;
            add(s, Kind.STREET, "Street " + n + " · " + (n + 1) + " · " + (n + 2), "street " + n + "-" + (n + 2),
                    mask(n, n + 1, n + 2), cellU(c), Y1);
        }
        add(s, Kind.TRIO, "Trio 0 · 2 · 3", "trio 0/2/3", mask(0, 2, 3), X0, Y0 + CH);
        add(s, Kind.TRIO, "Trio 00 · 1 · 2", "trio 00/1/2", mask(DOUBLE_ZERO, 1, 2), X0, Y0 + 2 * CH);
        // four: where four numbers meet
        for (int n = 1; n <= 32; n++) {
            if (n % 3 == 0) continue;
            add(s, Kind.CORNER, "Corner " + n + " · " + (n + 1) + " · " + (n + 3) + " · " + (n + 4),
                    "corner " + n + "-" + (n + 4), mask(n, n + 1, n + 3, n + 4), X0 + (col(n) + 1) * CW,
                    Y0 + row(n) * CH);
        }
        // five: the top line, at the foot of the zeros' edge
        add(s, Kind.TOP_LINE, "Top line 0 · 00 · 1 · 2 · 3", "the top line", mask(0, DOUBLE_ZERO, 1, 2, 3), X0, Y1);
        // six: where two streets meet
        for (int c = 0; c < 11; c++) {
            int n = 3 * c + 1;
            add(s, Kind.SIX_LINE, "Six line " + n + " to " + (n + 5), "six line " + n + "-" + (n + 5),
                    mask(n, n + 1, n + 2, n + 3, n + 4, n + 5), X0 + (c + 1) * CW, Y1);
        }
        FIRST_OUTSIDE = s.size();
        // the outside bets: the columns (by the row their "2 to 1" box is on: 1 to 34 is the bottom one)
        String[] nth = {"1st", "2nd", "3rd"};
        for (int k = 0; k < 3; k++) {
            long m = 0;
            for (int n = k + 1; n <= 36; n += 3) m |= 1L << n;
            add(s, Kind.COLUMN, nth[k] + " column (" + (k + 1) + " to " + (34 + k) + ")", nth[k] + " column", m,
                    X1 + CW / 2, cellV(2 - k));
        }
        for (int k = 0; k < 3; k++) {
            long m = 0;
            for (int n = 12 * k + 1; n <= 12 * k + 12; n++) m |= 1L << n;
            add(s, Kind.DOZEN, nth[k] + " dozen (" + (12 * k + 1) + " to " + (12 * k + 12) + ")", nth[k] + " 12", m,
                    X0 + (4 * k + 2) * CW, Y1 + BOX / 2);
        }
        String[] even = {"1 to 18", "Even", "Red", "Black", "Odd", "19 to 36"};
        for (int k = 0; k < 6; k++) {
            long m = 0;
            for (int n = 1; n <= 36; n++) {
                boolean in = switch (k) {
                    case 0 -> n <= 18;
                    case 1 -> n % 2 == 0;
                    case 2 -> colour(n) == RED;
                    case 3 -> colour(n) == BLACK;
                    case 4 -> n % 2 == 1;
                    default -> n >= 19;
                };
                if (in) m |= 1L << n;
            }
            add(s, Kind.EVEN_MONEY, even[k], even[k].toLowerCase(java.util.Locale.ROOT), m, X0 + (2 * k + 1) * CW,
                    Y1 + 1.5 * BOX);
        }
        SPOTS = Collections.unmodifiableList(s);
    }

    private static void add(List<Spot> s, Kind kind, String name, String brief, long covers, double u, double v) {
        Spot spot = new Spot(s.size(), kind, name, brief, covers, u, v);
        if (BY_COVERS.put(covers, spot.id()) != null) throw new IllegalStateException("two spots cover " + name);
        s.add(spot);
    }

    private static void add2(List<Spot> s, int a, int b, double u, double v) {
        int lo = said(a) <= said(b) ? a : b, hi = lo == a ? b : a;
        add(s, Kind.SPLIT, "Split " + name(lo) + " · " + name(hi), "split " + name(lo) + "/" + name(hi), mask(a, b), u, v);
    }

    /** The order numbers are said in: 0, then 00, then 1 to 36. */
    private static int said(int pocket) {
        return pocket == 0 ? -2 : pocket == DOUBLE_ZERO ? -1 : pocket;
    }

    private static long mask(int... pockets) {
        long m = 0;
        for (int p : pockets) m |= 1L << p;
        return m;
    }

    /** The column (0 to 11, from the zeros) and row (0: the top, 3 6 9 ...; 2: the bottom, 1 4 7 ...) of 1 to 36. */
    static int col(int n) {
        return (n - 1) / 3;
    }

    static int row(int n) {
        return 2 - (n - 1) % 3;
    }

    private static double cellU(int c) {
        return X0 + (c + 0.5) * CW;
    }

    private static double cellV(int r) {
        return Y0 + (r + 0.5) * CH;
    }

    /** The number in column {@code c}, row {@code r}. */
    private static int at(int c, int r) {
        return 3 * c + 3 - r;
    }

    /** Every spot, in order of their numbers. */
    public static List<Spot> spots() {
        return SPOTS;
    }

    /** Spot {@code id}, or null when there is none. */
    public static Spot spot(int id) {
        return id >= 0 && id < SPOTS.size() ? SPOTS.get(id) : null;
    }

    /** The spot that covers exactly {@code pockets}, or -1. */
    public static int covering(int... pockets) {
        Integer id = BY_COVERS.get(mask(pockets));
        return id == null ? -1 : id;
    }

    /**
     * The spot a chip put down at {@code (u, v)} on the felt's picture goes on, or -1 (off the layout): a
     * number's box, or the line or corner it is near - the bets between numbers going on their lines.
     */
    public static int spotAt(double u, double v) {
        double outside = Y1 + 2 * BOX;
        // the dozens and the even-money bets
        if (v > Y1 + NEAR_Y && v <= outside && u >= X0 && u < X1) {
            int k = (int) ((u - X0) / CW);
            if (v < Y1 + BOX) return FIRST_OUTSIDE + 3 + Math.min(2, k / 4);
            return FIRST_OUTSIDE + 6 + Math.min(5, k / 2);
        }
        // the columns' "2 to 1"
        if (u > X1 + NEAR_X / 2 && u <= X1 + CW && v >= Y0 && v < Y1) {
            int r = Math.min(2, (int) ((v - Y0) / CH));
            return FIRST_OUTSIDE + (2 - r);
        }
        // the zeros
        if (u >= ZX && u < X0 - NEAR_X && v >= Y0 && v <= Y1) {
            if (Math.abs(v - (Y0 + 1.5 * CH)) < NEAR_Y) return covering(0, DOUBLE_ZERO);
            return v < Y0 + 1.5 * CH ? 0 : DOUBLE_ZERO;
        }
        if (u < X0 - NEAR_X || u > X1 + NEAR_X / 2 || v < Y0 - NEAR_Y || v > Y1 + NEAR_Y) return -1;
        // on the zeros' edge: the splits and trios with them, and the top line at its foot
        if (Math.abs(u - X0) < NEAR_X) {
            if (v > Y1 - NEAR_Y) return covering(0, DOUBLE_ZERO, 1, 2, 3);
            if (Math.abs(v - (Y0 + CH)) < NEAR_Y) return covering(0, 2, 3);
            if (Math.abs(v - (Y0 + 2 * CH)) < NEAR_Y) return covering(DOUBLE_ZERO, 1, 2);
            if (v < Y0 + CH) return covering(0, 3);
            if (v < Y0 + 1.5 * CH) return covering(0, 2);
            if (v < Y0 + 2 * CH) return covering(DOUBLE_ZERO, 2);
            return covering(DOUBLE_ZERO, 1);
        }
        int c = Math.max(0, Math.min(11, (int) Math.floor((u - X0) / CW)));
        int r = Math.max(0, Math.min(2, (int) Math.floor((v - Y0) / CH)));
        int jv = (int) Math.round((u - X0) / CW), ih = (int) Math.round((v - Y0) / CH);
        boolean onV = jv >= 1 && jv <= 11 && Math.abs(u - (X0 + jv * CW)) < NEAR_X;
        boolean onH = Math.abs(v - (Y0 + ih * CH)) < NEAR_Y;
        if (onH && ih == 3) {
            // the outside line of the numbers: a street, or a six line where two meet
            if (onV) return covering(at(jv - 1, 2), at(jv - 1, 1), at(jv - 1, 0), at(jv, 2), at(jv, 1), at(jv, 0));
            return covering(at(c, 2), at(c, 1), at(c, 0));
        }
        if (onH && (ih == 1 || ih == 2)) {
            if (onV) return covering(at(jv - 1, ih), at(jv - 1, ih - 1), at(jv, ih), at(jv, ih - 1));
            return covering(at(c, ih), at(c, ih - 1));
        }
        if (onV) return covering(at(jv - 1, r), at(jv, r));
        return at(c, r);
    }

    /**
     * Where a number is on the felt's picture (u0, v0, u1, v1): its box, the zeros' their half of the edge by the
     * numbers (as boxes).
     */
    public static double[] cell(int pocket) {
        if (pocket == 0) return new double[]{ZX, Y0, X0, Y0 + 1.5 * CH};
        if (pocket == DOUBLE_ZERO) return new double[]{ZX, Y0 + 1.5 * CH, X0, Y1};
        int c = col(pocket), r = row(pocket);
        return new double[]{X0 + c * CW, Y0 + r * CH, X0 + (c + 1) * CW, Y0 + (r + 1) * CH};
    }

    /** An outside bet's own box on the felt's picture (u0, v0, u1, v1), or null for a bet on the numbers. */
    public static double[] box(Spot s) {
        int k = s.id() - FIRST_OUTSIDE;
        if (k < 0) return null;
        if (k < 3) {
            int r = 2 - k;
            return new double[]{X1, Y0 + r * CH, X1 + CW, Y0 + (r + 1) * CH};
        }
        if (k < 6) {
            int d = k - 3;
            return new double[]{X0 + 4 * d * CW, Y1, X0 + 4 * (d + 1) * CW, Y1 + BOX};
        }
        int e = k - 6;
        return new double[]{X0 + 2 * e * CW, Y1 + BOX, X0 + 2 * (e + 1) * CW, Y1 + 2 * BOX};
    }

    /** "17 · 18 · 20 · 21", "0 · 00 · 1 · 2 · 3": the numbers a spot covers, as said. */
    public static String numbers(Spot s) {
        List<Integer> in = new ArrayList<>();
        for (int p : s.pockets()) in.add(p);
        in.sort((a, b) -> Integer.compare(said(a), said(b)));
        StringJoiner j = new StringJoiner(" · ");
        for (int p : in) j.add(name(p));
        return j.toString();
    }
}
