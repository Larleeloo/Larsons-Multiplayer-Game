package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * A Texas hold'em table, as the host runs it: nine seats round it, no-limit,
 * the blinds the table's own, and every bet in tokens - taken from the
 * player's tokens as they put it in, the pot paid straight back into the
 * winners'. Nobody changes tokens into chips: what a player has is what they
 * can bet ({@link Bank#tokens}), so going all in is all of it.
 *
 * <ol>
 *   <li><b>Waiting.</b> Players sit down (with at least the big blind) and say
 *       they are ready. A hand needs two or more, and begins once every one
 *       sitting there is ready, after a {@link #COUNTDOWN}.</li>
 *   <li><b>The hand.</b> The button moves on, the two after it post the
 *       blinds (heads up, the button is the small blind), two cards each, and
 *       the betting goes round: before the flop, after it, after the turn and
 *       after the river. Each player has {@link #TURN_TIME} seconds to act -
 *       {@link #MORE_TIME} more each time they ask for it ({@link #moreTime}),
 *       up to {@link #MORE_TIMES} times a hand; then they check if they can,
 *       else fold. A raise must be at least the last
 *       raise (or all in): an all-in short of that does not open the betting
 *       again for those who had acted. When the betting is done with only one
 *       player left who could still bet, the rest of the cards are dealt out.</li>
 *   <li><b>The showdown.</b> A bet nobody called goes back; the pot is split
 *       into the main pot and side pots by what each put in, each won by the
 *       best hand among those in it (a tie splits it, an odd token to the
 *       first winner left of the button). Everyone's cards still in are shown;
 *       a hand everyone else folded to is won without showing.</li>
 *   <li>Then the next hand gathers: everyone says they are ready again. A
 *       player without the big blind left gets up.</li>
 * </ol>
 *
 * A player who gets up (or leaves the lobby) during a hand folds, and what
 * they put in stays in the pot. Only the host's tick thread uses a table.
 */
public final class Holdem {

    public enum Phase { WAITING, COUNTDOWN, PLAYING, RESULTS }

    /** The betting rounds, and the showdown after them. */
    public static final int PREFLOP = 0, FLOP = 1, TURN = 2, RIVER = 3, SHOWDOWN = 4;
    /** What a player does ({@link #act}), and what a seat shows it last did (with the blinds). */
    public static final int NONE = 0, FOLD = 1, CHECK = 2, CALL = 3, RAISE = 4, ALL_IN = 5, BET = 6,
            SMALL_BLIND = 7, BIG_BLIND = 8;

    /** Seats round one table. */
    public static final int SEATS = 9;
    /** Seconds: the countdown, a player's turn, the cards between streets (and when they are dealt out), the results. */
    public static final double COUNTDOWN = 3, TURN_TIME = 45, STREET_PAUSE = 0.8, RUN_OUT_PAUSE = 1.5,
            RESULTS = 5, SHOWDOWN_RESULTS = 8;
    /** "Need more time": the seconds it adds to a player's turn, and how many times a hand they may ask. */
    public static final double MORE_TIME = 30;
    public static final int MORE_TIMES = 2;

    /** What the host's accounts do for a table. */
    public interface Bank {
        /** The tokens {@code player} has now: what they can bet. */
        long tokens(int player);

        /** Take {@code amount} of {@code player}'s tokens: a bet or a blind, put in the pot. */
        void take(int player, long amount);

        /** Give {@code player} {@code amount} tokens: a pot won, or a bet nobody called. */
        void give(int player, long amount);

        /** The hand is over for {@code player}: they put {@code put} in and won {@code won}; {@code why} says so. */
        void hand(int player, long put, long won, String why);

        /** What {@code player} is called (for the table's news). */
        String name(int player);
    }

    /** One seat. */
    public static final class Seat {
        /** Who sits here (0: nobody). */
        public int player;
        public boolean ready;
        /** Dealt into the hand being played; out of it; with nothing more to bet; gone (they got up mid-hand). */
        public boolean inHand, folded, allIn, left;
        /** Their bet in this betting round, and all they have put in this hand. */
        public long bet, put;
        public final int[] cards = {Cards.NONE, Cards.NONE};
        /** What they last did this round (0: nothing yet), and how much it was. */
        public int last;
        public long lastAmount;
        /** At the end of the hand: what they won, their cards shown to all, their hand, the best at the table. */
        public long won, refunded;
        public boolean shown, winner;
        public int hand = -1;
        /** How many times they have asked for more time this hand ({@link #MORE_TIMES} at most). */
        public int moreTime;
        boolean acted;
        int actedAt;

        void clearHand() {
            inHand = folded = allIn = left = false;
            bet = put = won = refunded = 0;
            moreTime = 0;
            cards[0] = cards[1] = Cards.NONE;
            last = NONE;
            lastAmount = 0;
            shown = winner = false;
            hand = -1;
            acted = false;
            actedAt = 0;
        }
    }

    /** A pot at the showdown: how much, and the seats that won it. */
    public record Pot(long amount, List<Integer> winners) {}

    private final String id, label;
    private final long small, big;
    private final RandomGenerator random;
    private final Seat[] seats = new Seat[SEATS];
    private Phase phase = Phase.WAITING;
    private int street = PREFLOP;
    private double left, pause;
    /** The turn's whole length so far (its clock's full circle): {@link #TURN_TIME}, longer with more time asked. */
    private double turnLength = TURN_TIME;
    private int hand, button = -1, actor = -1;
    private long currentBet, lastRaise;
    private int raiseCount;
    private final int[] board = {Cards.NONE, Cards.NONE, Cards.NONE, Cards.NONE, Cards.NONE};
    private int boardCount;
    private int[] deck = new int[0];
    private int dealt;
    private String news = "";
    private final List<Pot> pots = new ArrayList<>();
    private final List<Integer> stood = new ArrayList<>();
    private boolean changed = true;

    public Holdem(String id, String label, long small, long big, RandomGenerator random) {
        if (small <= 0 || big < small) throw new IllegalArgumentException("blinds " + small + "/" + big);
        this.id = id;
        this.label = label;
        this.small = small;
        this.big = big;
        this.random = random;
        for (int i = 0; i < SEATS; i++) seats[i] = new Seat();
    }

    // ------------------------------------------------------------------ what players do

    /**
     * {@code player} sits down in seat {@code index}: null, or why they cannot.
     * During a hand they wait for the next one.
     */
    public String sit(int player, int index, Bank bank) {
        if (seatOf(player) >= 0) return null;
        if (index < 0 || index >= SEATS) return "There is no such seat.";
        if (seats[index].player != 0) return "That seat is taken.";
        if (bank.tokens(player) < big) {
            return label + " needs at least " + tokens(big) + " to play (the big blind).";
        }
        Seat s = seats[index];
        s.clearHand();
        s.player = player;
        s.ready = false;
        changed = true;
        return null;
    }

    /** {@code player} gets up (or leaves the lobby): in a hand, they fold, and what they put in stays. */
    public void leave(int player, Bank bank) {
        int i = seatOf(player);
        if (i < 0) return;
        Seat s = seats[i];
        s.ready = false;
        if (phase == Phase.PLAYING && s.inHand) {
            boolean wasIn = !s.folded;
            s.folded = true;
            s.left = true;
            s.last = FOLD;
            changed = true;
            if (wasIn) {
                news = bank.name(player) + " got up and folds";
                afterFold(i, bank);
            }
            return;
        }
        if (phase == Phase.RESULTS && s.inHand) {
            s.left = true;              // (their cards stay on show until the next hand)
            changed = true;
            return;
        }
        s.clearHand();
        s.player = 0;
        changed = true;
    }

    /** {@code player} is ready for the next hand (or not): null, or why they cannot be. */
    public String ready(int player, boolean ready, Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        if (ready && bank.tokens(player) < big) {
            return "You need at least " + tokens(big) + " to play at " + label + ".";
        }
        if (phase == Phase.PLAYING && s.inHand) return null;        // (the hand is on: ready again after it)
        if (s.ready != ready) {
            s.ready = ready;
            changed = true;
        }
        return null;
    }

    /**
     * {@code player} acts on their turn: {@link #FOLD}, {@link #CHECK}, {@link
     * #CALL}, {@link #RAISE} to {@code amount} (their whole bet this round:
     * kept to what the rules allow and they have) or {@link #ALL_IN}. Null, or
     * why they cannot.
     */
    public String act(int player, int action, long amount, Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.PLAYING || pause > 0 || i != actor) return "It isn't your turn.";
        Seat s = seats[i];
        long stack = Math.max(0, bank.tokens(player));
        long toCall = Math.max(0, currentBet - s.bet);
        String name = bank.name(player);
        switch (action) {
            case FOLD -> {
                s.folded = true;
                s.last = FOLD;
                s.lastAmount = 0;
                news = name + " folds";
            }
            case CHECK -> {
                if (toCall > 0) return "There is a bet of " + tokens(toCall) + " to call.";
                s.last = CHECK;
                s.lastAmount = 0;
                news = name + " checks";
            }
            case CALL -> call(s, stack, toCall, name, bank);
            case RAISE, ALL_IN -> {
                long most = s.bet + stack;
                if (most <= currentBet || !canRaise(i)) {
                    if (action == RAISE && most > currentBet) return "You can only call or fold now.";
                    call(s, stack, toCall, name, bank);
                    break;
                }
                long least = currentBet + lastRaise;
                long to = action == ALL_IN ? most : Math.max(Math.min(least, most), Math.min(amount, most));
                long raise = to - currentBet;
                boolean opened = currentBet == 0;
                if (raise >= lastRaise) {
                    // a full raise: everyone who has acted may raise again
                    lastRaise = raise;
                    raiseCount++;
                }
                long pay = to - s.bet;
                put(s, pay, bank);
                currentBet = to;
                s.allIn = pay >= stack;
                s.last = s.allIn ? ALL_IN : opened ? BET : RAISE;
                s.lastAmount = to;
                news = name + (s.allIn ? " goes all in" + (opened ? " for " : " to ") + tokens(to)
                        : opened ? " bets " + tokens(to) : " raises to " + tokens(to));
            }
            default -> {
                return "That isn't something to do at the table.";
            }
        }
        s.acted = true;
        s.actedAt = raiseCount;
        changed = true;
        if (s.folded) afterFold(i, bank);
        else next(i, bank);
        return null;
    }

    /**
     * {@code player} needs more time on their turn: {@link #MORE_TIME} more seconds on its clock, up to
     * {@link #MORE_TIMES} times a hand. Null, or why they cannot have it.
     */
    public String moreTime(int player, Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.PLAYING || pause > 0 || i != actor) return "It isn't your turn.";
        Seat s = seats[i];
        if (s.moreTime >= MORE_TIMES) {
            return "You've had all the extra time there is this hand (" + MORE_TIMES + " times).";
        }
        s.moreTime++;
        left += MORE_TIME;
        turnLength = Math.max(turnLength, left);
        news = bank.name(player) + " asks for more time";
        changed = true;
        return null;
    }

    private void call(Seat s, long stack, long toCall, String name, Bank bank) {
        if (toCall == 0) {
            s.last = CHECK;
            s.lastAmount = 0;
            news = name + " checks";
            return;
        }
        long pay = Math.min(toCall, stack);
        put(s, pay, bank);
        s.allIn = pay >= stack;
        s.last = s.allIn ? ALL_IN : CALL;
        s.lastAmount = s.allIn ? s.bet : pay;
        news = name + (s.allIn ? " calls all in with " + tokens(pay) : " calls " + tokens(pay));
    }

    private void put(Seat s, long pay, Bank bank) {
        if (pay <= 0) return;
        bank.take(s.player, pay);
        s.bet += pay;
        s.put += pay;
    }

    // ------------------------------------------------------------------ the host's tick

    /** Move on {@code dt} seconds: start a hand when everyone is ready, the turn clock, the cards between rounds. */
    public void update(double dt, Bank bank) {
        switch (phase) {
            case WAITING -> {
                if (canStart(bank)) to(Phase.COUNTDOWN, COUNTDOWN);
            }
            case COUNTDOWN -> {
                if (!canStart(bank)) to(Phase.WAITING, 0);
                else if ((left -= dt) <= 0) deal(bank);
            }
            case PLAYING -> {
                if (pause > 0) {
                    if ((pause -= dt) <= 0) {
                        pause = 0;
                        nextStreet(bank);
                    }
                } else if (actor >= 0 && (left -= dt) <= 0) {
                    // out of time: a check if there is nothing to call, else a fold
                    Seat s = seats[actor];
                    String name = bank.name(s.player);
                    boolean check = currentBet - s.bet <= 0;
                    act(s.player, check ? CHECK : FOLD, 0, bank);
                    if (phase == Phase.PLAYING) news = name + " ran out of time and " + (check ? "checks" : "folds");
                }
            }
            case RESULTS -> {
                if ((left -= dt) <= 0) endHand(bank);
            }
        }
    }

    /** Two or more sitting here, every one of them ready (and able to put in a blind). */
    private boolean canStart(Bank bank) {
        int n = 0;
        for (Seat s : seats) {
            if (s.player == 0) continue;
            if (!s.ready || bank.tokens(s.player) <= 0) return false;
            n++;
        }
        return n >= 2;
    }

    private void to(Phase p, double seconds) {
        phase = p;
        left = seconds;
        changed = true;
    }

    /** A new hand: the button moved on, the blinds posted, two cards each, the first to act. */
    private void deal(Bank bank) {
        int in = 0;
        for (Seat s : seats) {
            boolean dealtIn = s.player != 0 && s.ready && bank.tokens(s.player) > 0;
            s.clearHand();
            s.ready = false;
            s.inHand = dealtIn;
            if (dealtIn) in++;
        }
        if (in < 2) {
            for (Seat s : seats) s.inHand = false;
            to(Phase.WAITING, 0);
            return;
        }
        hand++;
        pots.clear();
        boardCount = 0;
        java.util.Arrays.fill(board, Cards.NONE);
        deck = stacked != null ? full(stacked) : Cards.shuffled(random);
        dealt = 0;
        button = button < 0 ? nextIn(random.nextInt(SEATS)) : nextIn(button);
        int sb = in == 2 ? button : nextIn(button), bb = nextIn(sb);
        street = PREFLOP;
        currentBet = big;
        lastRaise = big;
        raiseCount = 0;
        blind(seats[sb], small, SMALL_BLIND, bank);
        blind(seats[bb], big, BIG_BLIND, bank);
        // two cards each, one at a time, starting left of the button
        for (int round = 0; round < 2; round++) {
            for (int k = 1; k <= SEATS; k++) {
                Seat s = seats[(button + k) % SEATS];
                if (s.inHand) s.cards[round] = deck[dealt++];
            }
        }
        phase = Phase.PLAYING;
        pause = 0;
        news = "Hand " + hand + ": " + bank.name(seats[sb].player) + " and " + bank.name(seats[bb].player)
                + " post the blinds";
        changed = true;
        actor = nextToAct(bb);
        turnBegins();
        if (actor < 0) roundDone(bank);
    }

    /** A turn's clock starts: {@link #TURN_TIME} on it. */
    private void turnBegins() {
        left = TURN_TIME;
        turnLength = TURN_TIME;
    }

    private void blind(Seat s, long amount, int kind, Bank bank) {
        long stack = Math.max(0, bank.tokens(s.player));
        long pay = Math.min(amount, stack);
        put(s, pay, bank);
        s.allIn = pay >= stack;
        s.last = kind;
        s.lastAmount = pay;
    }

    /** The next seat dealt in after {@code from}, round the table. */
    private int nextIn(int from) {
        for (int k = 1; k <= SEATS; k++) {
            int i = Math.floorMod(from + k, SEATS);
            if (seats[i].inHand) return i;
        }
        return from;
    }

    /** Seats still in the hand who can bet (not folded, not all in). */
    private int active() {
        int n = 0;
        for (Seat s : seats) if (s.inHand && !s.folded && !s.allIn) n++;
        return n;
    }

    private int stillIn() {
        int n = 0;
        for (Seat s : seats) if (s.inHand && !s.folded) n++;
        return n;
    }

    /** Whether seat {@code i} has something to do this round: a bet to answer, or a first word with someone to play. */
    private boolean needsToAct(int i) {
        Seat s = seats[i];
        if (!s.inHand || s.folded || s.allIn) return false;
        if (s.bet < currentBet) return true;
        return !s.acted && active() >= 2;
    }

    /** Whether seat {@code i} may raise: the betting is open to them, and someone else could still answer. */
    public boolean canRaise(int i) {
        Seat s = seats[i];
        if (active() < 2) return false;         // (alone with tokens to bet: nobody to raise against)
        return !s.acted || s.actedAt < raiseCount;
    }

    private int nextToAct(int from) {
        for (int k = 1; k <= SEATS; k++) {
            int i = Math.floorMod(from + k, SEATS);
            if (needsToAct(i)) return i;
        }
        return -1;
    }

    /** After seat {@code i} acted: the next to act, or the round is done. */
    private void next(int i, Bank bank) {
        int n = nextToAct(i);
        if (n < 0) {
            roundDone(bank);
        } else {
            actor = n;
            turnBegins();
        }
    }

    /** After seat {@code i} folded: one left wins it; else on round the table. */
    private void afterFold(int i, Bank bank) {
        if (stillIn() <= 1) {
            settle(false, bank);
        } else if (i == actor || actor < 0) {
            if (pause > 0) return;          // (the cards between rounds come first)
            next(i, bank);
        } else if (!needsToAct(actor)) {
            next(actor, bank);
        }
    }

    /** The betting round is over: the bets gathered in, then the next cards (after a moment) or the showdown. */
    private void roundDone(Bank bank) {
        actor = -1;
        for (Seat s : seats) {
            s.bet = 0;
            s.acted = false;
            s.actedAt = 0;
        }
        currentBet = 0;
        lastRaise = big;
        raiseCount = 0;
        changed = true;
        if (stillIn() <= 1) {
            settle(false, bank);
        } else if (street >= RIVER) {
            settle(true, bank);
        } else {
            pause = active() >= 2 ? STREET_PAUSE : RUN_OUT_PAUSE;
        }
    }

    /** The flop, the turn or the river (a card burned first), then the betting (or straight on, all in). */
    private void nextStreet(Bank bank) {
        dealt++;                                    // (burned)
        int n = street == PREFLOP ? 3 : 1;
        for (int k = 0; k < n; k++) board[boardCount++] = deck[dealt++];
        street++;
        for (Seat s : seats) {
            if (s.last != FOLD && s.last != ALL_IN) {
                s.last = NONE;
                s.lastAmount = 0;
            }
        }
        news = switch (street) {
            case FLOP -> "The flop";
            case TURN -> "The turn";
            default -> "The river";
        };
        changed = true;
        actor = nextToAct(button);
        turnBegins();
        if (actor < 0) roundDone(bank);
    }

    /**
     * The hand is over: a bet nobody called goes back, the pots are made and
     * won (at a showdown, by the best hands; else by the last one in), and
     * everyone told how it went.
     */
    private void settle(boolean showdown, Bank bank) {
        actor = -1;
        pause = 0;
        if (showdown) street = SHOWDOWN;
        // a bet nobody called
        int top = -1;
        long second = 0;
        for (int i = 0; i < SEATS; i++) {
            Seat s = seats[i];
            if (!s.inHand) continue;
            if (top < 0 || s.put > seats[top].put) {
                if (top >= 0) second = Math.max(second, seats[top].put);
                top = i;
            } else {
                second = Math.max(second, s.put);
            }
        }
        if (top >= 0 && !seats[top].folded && seats[top].put > second) {
            Seat t = seats[top];
            long back = t.put - second;
            t.put -= back;
            t.refunded = back;
            bank.give(t.player, back);
        }
        if (showdown) {
            for (Seat s : seats) {
                if (!s.inHand || s.folded) continue;
                s.hand = HandRank.of(s.cards, java.util.Arrays.copyOf(board, boardCount)).value();
                s.shown = true;
            }
        }
        // the pots, by what each put in: a level for each different amount someone still in put in
        List<Long> levels = new ArrayList<>();
        for (Seat s : seats) if (s.inHand && !s.folded && s.put > 0 && !levels.contains(s.put)) levels.add(s.put);
        Collections.sort(levels);
        pots.clear();
        long prev = 0;
        for (long level : levels) {
            long amount = 0;
            List<Integer> in = new ArrayList<>();
            for (int i = 0; i < SEATS; i++) {
                Seat s = seats[i];
                if (!s.inHand) continue;
                amount += Math.min(s.put, level) - Math.min(s.put, prev);
                if (!s.folded && s.put >= level) in.add(i);
            }
            prev = level;
            if (amount > 0) pots.add(new Pot(amount, in));
        }
        // (what those who folded put in beyond the last level goes in the last pot)
        long dead = 0;
        for (Seat s : seats) if (s.inHand) dead += Math.max(0, s.put - prev);
        if (dead > 0) {
            if (pots.isEmpty()) {
                List<Integer> in = new ArrayList<>();
                for (int i = 0; i < SEATS; i++) if (seats[i].inHand && !seats[i].folded) in.add(i);
                pots.add(new Pot(dead, in));
            } else {
                Pot last = pots.remove(pots.size() - 1);
                pots.add(new Pot(last.amount() + dead, last.winners()));
            }
        }
        // each pot to its best hand (or split), an odd token to the first winner left of the button
        List<Pot> won = new ArrayList<>();
        for (Pot p : pots) {
            List<Integer> winners = new ArrayList<>();
            int best = Integer.MIN_VALUE;
            for (int i : p.winners()) {
                int v = showdown ? seats[i].hand : 0;
                if (v > best) {
                    best = v;
                    winners.clear();
                }
                if (v == best) winners.add(i);
            }
            winners.sort((a, b) -> Integer.compare(Math.floorMod(a - button - 1, SEATS),
                    Math.floorMod(b - button - 1, SEATS)));
            long share = p.amount() / winners.size(), odd = p.amount() % winners.size();
            for (int k = 0; k < winners.size(); k++) {
                Seat s = seats[winners.get(k)];
                s.won += share + (k < odd ? 1 : 0);
                s.winner = true;
            }
            won.add(new Pot(p.amount(), List.copyOf(winners)));
        }
        pots.clear();
        pots.addAll(won);
        long total = 0;
        for (Pot p : pots) total += p.amount();
        // paid, and told
        StringBuilder who = new StringBuilder();
        for (int i = 0; i < SEATS; i++) {
            Seat s = seats[i];
            if (!s.inHand) continue;
            if (s.won > 0 && !s.left) bank.give(s.player, s.won);
            if (s.winner) {
                if (!who.isEmpty()) who.append(" and ");
                who.append(bank.name(s.player));
            }
            if (s.left) continue;
            long net = s.won - s.put;
            String with = showdown && s.hand >= 0 ? " with " + HandRank.kindName(HandRank.kind(s.hand)) : "";
            String why = net > 0 ? "Won " + tokens(net) + " at " + label + with
                    : net == 0 ? (s.put == 0 ? "" : "Even at " + label + with)
                    : "Lost " + tokens(-net) + " at " + label;
            bank.hand(s.player, s.put, s.won, why);
        }
        if (showdown) {
            int bestValue = -1;
            for (Seat s : seats) if (s.winner && s.hand > bestValue) bestValue = s.hand;
            String hand = HandRank.describe(bestValue).toLowerCase(java.util.Locale.ROOT);
            news = countWinners() > 1 ? who + " split " + tokens(total) + ", each with " + hand
                    : who + " wins " + tokens(total) + " with " + hand;
        } else {
            news = who + " wins " + tokens(total);
        }
        to(Phase.RESULTS, showdown ? SHOWDOWN_RESULTS : RESULTS);
    }

    private int countWinners() {
        int n = 0;
        for (Seat s : seats) if (s.winner) n++;
        return n;
    }

    /** The hand's results have been seen: the seats cleared for the next, those gone (or out of tokens) up. */
    private void endHand(Bank bank) {
        for (Seat s : seats) {
            boolean keepReady = s.ready;
            boolean gone = s.left || s.player == 0;
            int p = s.player;
            s.clearHand();
            if (gone) {
                s.player = 0;
                s.ready = false;
            } else if (bank.tokens(p) < big) {
                s.player = 0;
                s.ready = false;
                stood.add(p);
            } else {
                s.ready = keepReady;
            }
        }
        actor = -1;
        boardCount = 0;
        java.util.Arrays.fill(board, Cards.NONE);
        pots.clear();
        street = PREFLOP;
        news = "";
        to(Phase.WAITING, 0);
    }

    /** The host stops mid-hand: everything put in this hand given back to those still here. */
    public void refundAll(Bank bank) {
        if (phase != Phase.PLAYING) return;
        for (Seat s : seats) {
            if (s.inHand && !s.left && s.put > 0) bank.give(s.player, s.put);
            s.put = 0;
        }
    }

    // ------------------------------------------------------------------ what is shown

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public long small() {
        return small;
    }

    public long big() {
        return big;
    }

    public Phase phase() {
        return phase;
    }

    public int street() {
        return street;
    }

    /** Seconds left of the countdown, the turn or the results. */
    public double left() {
        return Math.max(0, left);
    }

    /** The turn's whole length (its clock's full circle): {@link #TURN_TIME}, or longer with more time asked. */
    public double turnLength() {
        return turnLength;
    }

    /** Whether the cards between betting rounds are on their way (nobody's turn). */
    public boolean dealing() {
        return pause > 0;
    }

    public int hand() {
        return hand;
    }

    public int button() {
        return button;
    }

    /** The seat whose turn it is (-1: nobody's). */
    public int actor() {
        return actor;
    }

    /** The bet to match this round, and the least a raise may go to. */
    public long currentBet() {
        return currentBet;
    }

    public long minRaiseTo() {
        return currentBet + lastRaise;
    }

    /** All put in this hand (bets this round too). */
    public long pot() {
        long p = 0;
        for (Seat s : seats) p += s.put;
        return p;
    }

    /** The cards on the table so far. */
    public int[] board() {
        return java.util.Arrays.copyOf(board, boardCount);
    }

    public Seat seat(int i) {
        return seats[i];
    }

    /** The seat {@code player} sits in, or -1. */
    public int seatOf(int player) {
        if (player == 0) return -1;
        for (int i = 0; i < SEATS; i++) if (seats[i].player == player && !seats[i].left) return i;
        return -1;
    }

    /** Whether nobody sits at the table. */
    public boolean empty() {
        for (Seat s : seats) if (s.player != 0) return false;
        return true;
    }

    /** What just happened, in a line ("Joy raises to 12"). */
    public String news() {
        return news;
    }

    /** The pots of the hand just over, and who won each. */
    public List<Pot> pots() {
        return Collections.unmodifiableList(pots);
    }

    /** Players the table stood up since the last call (out of tokens for its blinds). */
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

    /** "1 token", "25 tokens". */
    static String tokens(long n) {
        return com.larsons.game.tokens.Tokens.count(n, "token");
    }

    // ------------------------------------------------------------------ for the tests

    private int[] stacked;

    /**
     * Deal the next hands from a deck in this order (the rest of the 52 after it): the first card of each
     * player dealt in, round the table from left of the button, then their second, then a card burned,
     * the flop, a burn, the turn, a burn, the river.
     */
    void stack(int[] cards) {
        stacked = cards.clone();
    }

    private static int[] full(int[] first) {
        int[] deck = new int[Cards.DECK];
        boolean[] used = new boolean[Cards.DECK];
        int n = 0;
        for (int c : first) {
            if (!used[c]) {
                used[c] = true;
                deck[n++] = c;
            }
        }
        for (int c = 0; c < Cards.DECK; c++) if (!used[c]) deck[n++] = c;
        return deck;
    }

    /** Put the button on seat {@code i} before the next hand (it moves on one as the hand is dealt). */
    void buttonBefore(int i) {
        button = i;
    }
}
