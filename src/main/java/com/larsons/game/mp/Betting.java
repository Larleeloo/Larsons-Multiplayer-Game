package com.larsons.game.mp;

import com.larsons.game.casino.Holdem;

import java.util.ArrayList;
import java.util.List;

/**
 * The sums behind the poker table's betting ({@link HoldemPanel}): the quick
 * amounts to bet or raise to, the slider's scale, and what a move chosen in
 * advance does when the turn comes round.
 */
final class Betting {

    private Betting() {}

    /** A quick amount: what it is called and what it raises to (a whole bet this round). */
    record Preset(String label, long to) {}

    /**
     * The quick amounts on a turn: the least raise, half, three quarters and all of the pot (each after
     * calling, as a pot-sized raise is reckoned), and all in - each kept between {@code least} and {@code
     * most}. {@code pot} is all put in this hand so far, the bets this round too.
     */
    static List<Preset> presets(long currentBet, long pot, long toCall, long least, long most) {
        long after = pot + toCall;
        List<Preset> out = new ArrayList<>(5);
        out.add(new Preset("Min", least));
        out.add(new Preset("½ Pot", clamp(currentBet + Math.round(after / 2.0), least, most)));
        out.add(new Preset("¾ Pot", clamp(currentBet + Math.round(after * 0.75), least, most)));
        out.add(new Preset("Pot", clamp(currentBet + after, least, most)));
        out.add(new Preset("All in", most));
        return out;
    }

    static long clamp(long v, long least, long most) {
        return Math.max(least, Math.min(most, v));
    }

    /**
     * Where {@code to} sits on the slider from {@code least} (0) to {@code most} (1): the square root of the way
     * along, so the first part of the slider - the bets people make - is the finest.
     */
    static double place(long to, long least, long most) {
        if (most <= least) return 1;
        double f = (to - least) / (double) (most - least);
        return Math.sqrt(Math.max(0, Math.min(1, f)));
    }

    /**
     * The amount at {@code v} (0..1) on the slider: in steps of {@code step} (the big blind) from the least,
     * the ends exactly the least and all in.
     */
    static long amountAt(double v, long least, long most, long step) {
        if (most <= least || v <= 0) return least;
        if (v >= 1) return most;
        double f = v * v;
        long raw = least + Math.round((most - least) * f);
        long s = Math.max(1, step);
        long stepped = least + Math.round((raw - least) / (double) s) * s;
        return clamp(stepped, least, most);
    }

    /** What may be chosen before the turn comes: check or fold, check, call (so much), call anything, fold. */
    enum Ahead { CHECK_FOLD, CHECK, CALL, CALL_ANY, FOLD }

    /** The moves to choose in advance while {@code toCall} is to call. */
    static List<Ahead> aheadChoices(long toCall) {
        return toCall > 0 ? List.of(Ahead.FOLD, Ahead.CALL, Ahead.CALL_ANY)
                : List.of(Ahead.CHECK_FOLD, Ahead.CHECK, Ahead.CALL_ANY);
    }

    /** What a move chosen in advance says on its button, {@code toCall} to call out of {@code tokens}. */
    static String aheadLabel(Ahead a, long toCall, long tokens) {
        return switch (a) {
            case CHECK_FOLD -> "Check / Fold";
            case CHECK -> "Check";
            case CALL -> toCall >= tokens ? "Call all in " + tokens : "Call " + toCall;
            case CALL_ANY -> "Call any";
            case FOLD -> "Fold";
        };
    }

    /**
     * Whether a move chosen in advance (with {@code amount}: what calling cost when it was chosen) still
     * stands now that {@code toCall} is to call: a check does not once someone bets, nor a call of so
     * much once it costs more; the rest stand whatever happens.
     */
    static boolean stillGood(Ahead a, long amount, long toCall) {
        return switch (a) {
            case CHECK -> toCall == 0;
            case CALL -> toCall <= amount;
            default -> true;
        };
    }

    /** The move ({@code casino/Holdem}'s) a move chosen in advance makes when the turn comes, or -1: none. */
    static int resolve(Ahead a, long amount, long toCall) {
        if (!stillGood(a, amount, toCall)) return -1;
        return switch (a) {
            case CHECK_FOLD, FOLD -> toCall > 0 ? Holdem.FOLD : Holdem.CHECK;
            case CHECK -> Holdem.CHECK;
            case CALL, CALL_ANY -> toCall > 0 ? Holdem.CALL : Holdem.CHECK;
        };
    }
}
