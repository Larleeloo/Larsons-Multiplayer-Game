package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * A blackjack table, as the host deals it: seven stools round the felt's curve, a six-deck shoe, the dealer's own
 * hand, and every bet in tokens - taken from the player's own as it goes down (and given back if they take it up
 * before the deal), and paid when the round is over: the bet back with as much again for a win, with half as
 * much again for a blackjack (3 to 2, rounded up to a whole token), the bet alone for a push. Each bet is at
 * least the table's least and no more than its most.
 *
 * <ol>
 *   <li><b>Open.</b> Those sitting there put a bet in their circle; no clock runs until the first one does.</li>
 *   <li><b>Betting.</b> The first bet starts the clock: {@link #BET_TIME} seconds, {@link #MORE_TIME} more each
 *       time a player asks ({@link #moreTime}), up to {@link #MORE_TIMES} times a round. Each player says Deal
 *       when they are ready ({@link #done}); once all who have bet have, the rest have {@link #LAST_CALL}
 *       seconds to join in (unless one of them has asked for more time), and once everyone sitting there is
 *       ready the cards come at once. When the clock runs out, the bets down are the bets.</li>
 *   <li><b>The deal.</b> A card to each bet in turn from the dealer's left ("first base", stool 0), one to the
 *       dealer face up, a second to each, and the dealer's second face down, {@link #DEAL_GAP} seconds apart. The
 *       shoe is shuffled first when fewer than {@link #CUT} cards are left in it.</li>
 *   <li><b>Insurance.</b> With an ace showing, the dealer offers insurance ({@link #insure}): half the bet
 *       (rounded down, at least a token), paying 2 to 1 if the card face down makes a blackjack;
 *       {@link #INSURANCE_TIME} seconds to say. With an ace or a ten showing the dealer looks at that card, and a
 *       blackjack ends the round there: a player's own blackjack is a push, every other hand loses.</li>
 *   <li><b>The players.</b> One hand at a time from first base ({@link #move}): Hit, a card; Stand; Double, the
 *       bet doubled for one card more, on a hand's first two; Split, two cards of the same value made two hands,
 *       each with the first bet (up to {@link #MOST_HANDS}; split aces take one card each, and 21 on a split hand
 *       is no blackjack). {@link #TURN_TIME} seconds a move, and out of time the player's hands stand. 21 stands
 *       by itself; over 21 is bust, and that bet is lost.</li>
 *   <li><b>The dealer.</b> Turns the card face down over and draws to 16, standing on every 17 (soft ones too),
 *       {@link #DEALER_GAP} seconds a card - unless every hand is bust or a blackjack already.</li>
 *   <li><b>The results.</b> Each hand paid against the dealer's, for {@link #RESULTS} seconds; then the cards are
 *       cleared and the table opens again. A player without its least left gets up.</li>
 * </ol>
 *
 * A player who gets up (or leaves the lobby) before the deal has their bet back; once the cards are out their
 * hands stand where they are and the bets ride, and what they win is theirs all the same. Only the host's tick
 * thread uses a table.
 */
public final class Blackjack {

    public enum Phase { OPEN, BETTING, DEALING, INSURANCE, PLAYING, DEALER, RESULTS }

    /** Stools round one table: 0 is first base, on the dealer's left - the first dealt to, the first to play. */
    public static final int SEATS = 7;
    /** Decks in the shoe; how few cards left in it make the dealer shuffle before a round. */
    public static final int DECKS = 6, CUT = 78;
    /** The most hands one player can split into. */
    public static final int MOST_HANDS = 4;
    /**
     * Seconds: the clock for bets, "last bets" once everyone who has bet is ready, the shuffle, between the cards
     * as they are dealt, to say yes or no to insurance, for each move, between the dealer's cards, the results.
     */
    public static final double BET_TIME = 30, LAST_CALL = 8, SHUFFLE = 2.5, DEAL_GAP = 0.45, INSURANCE_TIME = 15,
            TURN_TIME = 45, DEALER_GAP = 0.9, RESULTS = 6;
    /** "Need more time": the seconds it adds to the clock running, and how many times a round each player may ask. */
    public static final double MORE_TIME = 30;
    public static final int MORE_TIMES = 2;

    /** The moves on a player's turn ({@link #move}). */
    public static final int HIT = 1, STAND = 2, DOUBLE = 3, SPLIT = 4;
    /** How a hand came out: not yet, won, won with a blackjack, a push, lost, bust. */
    public static final int PENDING = 0, WON = 1, BLACKJACK = 2, PUSH = 3, LOST = 4, BUST = 5;

    /** One of a player's hands: its cards, what is bet on it, how it stands. */
    public static final class Hand {
        public final List<Integer> cards = new ArrayList<>();
        /** What is bet on it (twice the first bet once it is doubled). */
        public long bet;
        /** Doubled; made by a split; split from two aces (a card each, and no more); done with. */
        public boolean doubled, split, splitAces, done;
        /** How it came out ({@link #PENDING}...), and what it gave back (its bet with what it won). */
        public int result = PENDING;
        public long won;

        public int total() {
            return Blackjack.total(cards);
        }

        /** Whether an ace in it counts 11. */
        public boolean soft() {
            return Blackjack.soft(cards);
        }

        /** A blackjack: 21 in the first two cards of a hand that was not split. */
        public boolean natural() {
            return !split && cards.size() == 2 && total() == 21;
        }

        public boolean bust() {
            return total() > 21;
        }
    }

    /** One stool and who sits on it. */
    public static final class Seat {
        /** Who sits here (0: nobody). */
        public int player;
        /** Ready for the deal (with no bet: sitting the round out); gone (got up or left while their hands were out). */
        public boolean done, left;
        /** How many times they have asked for more time this round. */
        public int more;
        /** The bet in their circle before the deal; the first bet of the last round they played (Same bet's). */
        public long bet, last;
        /** Their hands this round (none: not dealt in) - one, or more once they split. */
        public final List<Hand> hands = new ArrayList<>();
        /** Insurance: what they put on it (0: none); answered the dealer's offer; lost (the dealer had no blackjack). */
        public long insurance;
        public boolean answered, insuranceLost;
        /** What the round gave back: every hand's, and the insurance's. */
        public long won;
        /** The number of the last of their game's asks the table has heard (their own bet shown at once till then). */
        public int heard;

        /** Whether they were dealt into this round. */
        public boolean in() {
            return !hands.isEmpty();
        }

        /** All they have down: the bet in the circle, every hand's bet and the insurance. */
        public long staked() {
            long n = bet + insurance;
            for (Hand h : hands) n += h.bet;
            return n;
        }

        void clear() {
            player = 0;
            done = left = false;
            more = 0;
            bet = last = 0;
            hands.clear();
            insurance = 0;
            answered = insuranceLost = false;
            won = 0;
            heard = 0;
        }
    }

    /** Who a card of the deal goes to: a stool, or the dealer. */
    private static final int TO_DEALER = -1;

    private final String id, label;
    private final long least, most;
    private final RandomGenerator random;
    private final Seat[] seats = new Seat[SEATS];
    private final List<Integer> dealer = new ArrayList<>();
    /** The dealer's second card turned over; the dealer's first two make a blackjack (the host knows from the deal). */
    private boolean holeShown, dealerBlackjack;
    private Phase phase = Phase.OPEN;
    private double left, length = BET_TIME;
    private boolean lastCall, shuffling;
    /** Whose turn it is: the stool, and which of their hands (-1: nobody's). */
    private int actor = -1, actorHand;
    private int round;
    /** The shoe, the next card in it, and how many times it has been shuffled. */
    private int[] shoe = new int[0];
    private int next, shuffles;
    /** The cards of the deal still to come, in order: to a stool, or {@link #TO_DEALER}. */
    private final List<Integer> toDeal = new ArrayList<>();
    private String news = "";
    private final List<Integer> stood = new ArrayList<>();
    private boolean changed = true;
    /** For the tests: the next cards out of the shoe (each used once), in order. */
    private final List<Integer> rigged = new ArrayList<>();

    public Blackjack(String id, String label, long least, long most, RandomGenerator random) {
        if (least <= 0 || most < least) throw new IllegalArgumentException("bets " + least + " to " + most);
        this.id = id;
        this.label = label;
        this.least = least;
        this.most = most;
        this.random = random;
        for (int i = 0; i < SEATS; i++) seats[i] = new Seat();
    }

    // ------------------------------------------------------------------ the cards

    /** What a card counts: two to ten as they say, a picture ten, an ace eleven (or one: {@link #total}). */
    public static int value(int card) {
        int r = Cards.rank(card);
        return r == Cards.ACE ? 11 : r >= Cards.TEN ? 10 : r + 2;
    }

    /** What cards make: an ace counts eleven while that does not take the hand over 21, else one. */
    public static int total(List<Integer> cards) {
        int t = 0, aces = 0;
        for (int c : cards) {
            if (!Cards.real(c)) continue;
            t += value(c);
            if (Cards.rank(c) == Cards.ACE) aces++;
        }
        while (t > 21 && aces-- > 0) t -= 10;
        return t;
    }

    /** {@link #total(List)} of cards as an array (the hidden ones left out). */
    public static int total(int[] cards) {
        return total(list(cards));
    }

    /** Whether an ace among the cards counts eleven ("soft 17"). */
    public static boolean soft(List<Integer> cards) {
        int t = 0, aces = 0;
        for (int c : cards) {
            if (!Cards.real(c)) continue;
            t += value(c);
            if (Cards.rank(c) == Cards.ACE) aces++;
        }
        while (t > 21 && aces > 0) {
            t -= 10;
            aces--;
        }
        return aces > 0 && t <= 21;
    }

    public static boolean soft(int[] cards) {
        return soft(list(cards));
    }

    /** What cards make, in words: "soft 17", "20", "bust 24". */
    public static String describe(List<Integer> cards) {
        int t = total(cards);
        if (t > 21) return "bust " + t;
        return (soft(cards) && t < 21 ? "soft " : "") + t;
    }

    private static List<Integer> list(int[] cards) {
        List<Integer> out = new ArrayList<>(cards.length);
        for (int c : cards) out.add(c);
        return out;
    }

    /** What insurance on {@code bet} costs: half of it, rounded down, and at least a token. */
    public static long insuranceFor(long bet) {
        return Math.max(1, bet / 2);
    }

    /** What a blackjack on {@code bet} gives back: the bet with half as much again, 3 to 2 (rounded up to a token). */
    public static long blackjackPays(long bet) {
        return bet + (3 * bet + 1) / 2;
    }

    /** Whether {@code h} (of {@code s}'s) may be doubled: its first two cards, and not split from aces. */
    public static boolean canDouble(Hand h) {
        return !h.done && h.cards.size() == 2 && !h.splitAces;
    }

    /** Whether {@code h} may be split: two cards of the same value, and room for one more hand. */
    public static boolean canSplit(Seat s, Hand h) {
        return !h.done && h.cards.size() == 2 && !h.splitAces && s.hands.size() < MOST_HANDS
                && value(h.cards.get(0)) == value(h.cards.get(1));
    }

    /**
     * The book's move ("basic strategy", for six decks with the dealer standing on every 17 and doubling allowed
     * after a split) for a hand of {@code cards} against the dealer's card face up, {@code up}: {@link #HIT},
     * {@link #STAND}, {@link #DOUBLE} (only when {@code canDouble}) or {@link #SPLIT} (only when
     * {@code canSplit}). The bots play by it, and so does the panel when it plays by itself.
     */
    public static int advice(List<Integer> cards, int up, boolean canDouble, boolean canSplit) {
        int d = value(up);                                   // 2..11 (an ace 11)
        int t = total(cards);
        if (t >= 21) return STAND;
        if (canSplit && cards.size() == 2) {
            int v = value(cards.get(0));
            boolean split = switch (v) {
                case 11, 8 -> true;                          // aces and eights, always
                case 9 -> d <= 9 && d != 7;                  // nines, but not against a 7, a ten or an ace
                case 7, 2, 3 -> d <= 7;
                case 6 -> d <= 6;
                case 4 -> d == 5 || d == 6;
                default -> false;                            // fives play as ten, tens stand
            };
            if (split) return SPLIT;
        }
        if (soft(cards)) {
            if (t >= 19) return STAND;
            if (t <= 12) return HIT;                         // (two aces that cannot be split again)
            if (t == 18) {
                if (d >= 3 && d <= 6) return canDouble ? DOUBLE : STAND;
                return d <= 8 ? STAND : HIT;
            }
            boolean dbl = t == 17 ? d >= 3 && d <= 6 : t >= 15 ? d >= 4 && d <= 6 : d >= 5 && d <= 6;
            return dbl && canDouble ? DOUBLE : HIT;
        }
        if (t >= 17) return STAND;
        if (t >= 13) return d <= 6 ? STAND : HIT;
        if (t == 12) return d >= 4 && d <= 6 ? STAND : HIT;
        if (t == 11) return canDouble && d <= 10 ? DOUBLE : HIT;
        if (t == 10) return canDouble && d <= 9 ? DOUBLE : HIT;
        if (t == 9) return canDouble && d >= 3 && d <= 6 ? DOUBLE : HIT;
        return HIT;
    }

    // ------------------------------------------------------------------ what players do

    /** {@code player} sits down on stool {@code index}: null, or why they cannot. */
    public String sit(int player, int index, Holdem.Bank bank) {
        if (seatOf(player) >= 0) return null;
        if (index < 0 || index >= SEATS) return "There is no such seat.";
        if (seats[index].player != 0) return "That seat is taken.";
        if (bank.tokens(player) < least) {
            return label + " needs at least " + tokens(least) + " to play (its smallest bet).";
        }
        Seat s = seats[index];
        s.clear();
        s.player = player;
        changed = true;
        return null;
    }

    /**
     * {@code player} gets up (or leaves the lobby): their bet back before the deal; once the cards are out, their
     * hands stand where they are and ride, and are paid what they win.
     */
    public void leave(int player, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return;
        Seat s = seats[i];
        if (s.in() && dealtOut()) {
            s.left = true;
            s.done = true;
            s.answered = true;
            changed = true;
            if (phase == Phase.PLAYING && actor == i) {
                standAll(s);
                nextTurn(bank);
            }
            return;
        }
        if (phase == Phase.OPEN || phase == Phase.BETTING) giveBack(s, bank);
        s.clear();
        changed = true;
        if (phase == Phase.BETTING && !anyBets()) to(Phase.OPEN, 0);
    }

    /**
     * {@code player} makes the bet in their circle {@code amount} (0: takes it up), their game's ask number
     * {@code ask}: what more it takes is taken from their tokens, what less given back. Null, or why not. Kept to
     * the table's most.
     */
    public String bet(int player, long amount, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        if (amount > 0 && amount < least) return "The smallest bet at " + label + " is " + tokens(least) + ".";
        long to = Math.max(0, Math.min(most, amount));
        long more = to - s.bet;
        if (more == 0) return null;
        if (more > 0) {
            long have = bank.tokens(player);
            if (have < more) {
                return have <= 0 ? "You're out of tokens." : s.bet > 0
                        ? "That takes " + tokens(more) + " more: you have " + tokens(have) + "."
                        : "You have only " + tokens(have) + ".";
            }
            bank.take(player, more);
        } else {
            bank.give(player, -more);
        }
        s.bet = to;
        s.done = false;
        if (to > 0) {
            news = bank.name(player) + " bets " + to;
            opened();
        } else {
            news = bank.name(player) + " takes their bet back";
            if (phase == Phase.BETTING && !anyBets()) to(Phase.OPEN, 0);
        }
        return null;
    }

    /** {@code player} is ready for the deal (or not after all); with no bet down, they sit the round out. */
    public String done(int player, boolean done, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.OPEN && phase != Phase.BETTING) return null;
        Seat s = seats[i];
        if (s.done != done) {
            s.done = done;
            if (done) news = bank.name(player) + (s.bet > 0 ? " is ready" : " sits this round out");
            changed = true;
        }
        return null;
    }

    /**
     * {@code player} needs more time - to bet, to say about insurance, or on their turn: {@link #MORE_TIME} more
     * seconds on the clock running, a few times a round. Null, or why they cannot have it.
     */
    public String moreTime(int player, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        switch (phase) {
            case OPEN -> {
                return "The clock starts with the first bet: take your time.";
            }
            case BETTING -> { /* anyone sitting here */ }
            case INSURANCE -> {
                if (!s.in() || s.answered) return "The others are still deciding.";
            }
            case PLAYING -> {
                if (actor != i) return "It isn't your turn.";
            }
            default -> {
                return "No clock is running for you now.";
            }
        }
        if (s.more >= MORE_TIMES) return "You've had all the extra time there is this round (" + MORE_TIMES + " times).";
        s.more++;
        left += MORE_TIME;
        length = Math.max(length, left);
        news = bank.name(player) + " asks for more time";
        changed = true;
        return null;
    }

    /** {@code player} takes the insurance offered (half their bet) or not: null, or why they cannot. */
    public String insure(int player, boolean yes, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.INSURANCE) return null;          // (too late: the dealer has looked)
        Seat s = seats[i];
        if (!s.in() || s.answered) return null;
        if (yes) {
            long cost = insuranceFor(s.hands.get(0).bet);
            long have = bank.tokens(player);
            if (have < cost) return "Insurance takes " + tokens(cost) + ": you have " + tokens(have) + ".";
            bank.take(player, cost);
            s.insurance = cost;
            news = bank.name(player) + " takes insurance";
        }
        s.answered = true;
        changed = true;
        return null;
    }

    /**
     * {@code player}'s move on their turn: {@link #HIT}, {@link #STAND}, {@link #DOUBLE} or {@link #SPLIT}, on their
     * hand {@code hand} as it was with {@code cards} cards (a press for a hand already moved on from is let go).
     * Null, or why they cannot.
     */
    public String move(int player, int action, int hand, int cards, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        // (a press for a hand as it no longer is - pressed twice, or after it moved on - is let go)
        boolean stale = hand < 0 || hand >= s.hands.size() || s.hands.get(hand).done
                || s.hands.get(hand).cards.size() != cards;
        if (phase != Phase.PLAYING || actor != i || hand != actorHand) return stale ? null : "It isn't your turn.";
        if (stale) return null;
        Hand h = s.hands.get(hand);
        String name = bank.name(player);
        switch (action) {
            case HIT -> {
                h.cards.add(draw());
                int t = h.total();
                if (t > 21) {
                    h.done = true;
                    h.result = BUST;
                    news = name + " busts with " + t;
                } else if (t == 21) {
                    h.done = true;
                    news = name + " hits to 21";
                } else {
                    news = name + " hits: " + describe(h.cards);
                }
            }
            case STAND -> {
                h.done = true;
                news = name + " stands on " + h.total();
            }
            case DOUBLE -> {
                if (!canDouble(h)) return "You can double only on a hand's first two cards.";
                long have = bank.tokens(player);
                if (have < h.bet) return "Doubling takes " + tokens(h.bet) + " more: you have " + tokens(have) + ".";
                bank.take(player, h.bet);
                h.bet *= 2;
                h.doubled = true;
                h.cards.add(draw());
                h.done = true;
                int t = h.total();
                if (t > 21) h.result = BUST;
                news = name + " doubles" + (t > 21 ? " and busts with " + t : ": " + describe(h.cards));
            }
            case SPLIT -> {
                if (h.cards.size() != 2 || h.splitAces || value(h.cards.get(0)) != value(h.cards.get(1))) {
                    return "You can split only two cards of the same value.";
                }
                if (s.hands.size() >= MOST_HANDS) {
                    return "That's as many hands as one player can have (" + MOST_HANDS + ").";
                }
                long have = bank.tokens(player);
                if (have < h.bet) return "Splitting takes " + tokens(h.bet) + " more: you have " + tokens(have) + ".";
                bank.take(player, h.bet);
                Hand second = new Hand();
                second.bet = h.bet;
                h.split = second.split = true;
                second.cards.add(h.cards.remove(1));
                s.hands.add(hand + 1, second);
                int a = h.cards.get(0), b = second.cards.get(0);
                news = name + " splits " + (Cards.rank(a) == Cards.rank(b) ? Cards.rankPlural(Cards.rank(a))
                        : Cards.rankName(Cards.rank(a)) + " and " + Cards.rankName(Cards.rank(b)));
                if (Cards.rank(a) == Cards.ACE) {
                    // (split aces: a card each, and that is all)
                    h.splitAces = second.splitAces = true;
                    h.cards.add(draw());
                    second.cards.add(draw());
                    h.done = second.done = true;
                } else {
                    h.cards.add(draw());
                    if (h.total() == 21) h.done = true;
                }
            }
            default -> {
                return null;        // (a newer game's move: not for this table)
            }
        }
        changed = true;
        if (h.done) {
            nextTurn(bank);
        } else {
            left = TURN_TIME;
            length = TURN_TIME;
        }
        return null;
    }

    /** Null while bets may go down, else why not. */
    private String betsOpen() {
        return switch (phase) {
            case OPEN, BETTING -> null;
            case RESULTS -> "Wait a moment for the next round.";
            default -> "The cards are out: bet on the next round.";
        };
    }

    /** A bet went down: the clock starts with the first. */
    private void opened() {
        if (phase == Phase.OPEN) {
            to(Phase.BETTING, BET_TIME);
            length = BET_TIME;
            lastCall = false;
        }
        changed = true;
    }

    private void giveBack(Seat s, Holdem.Bank bank) {
        long back = s.bet;
        s.bet = 0;
        if (back > 0) bank.give(s.player, back);
    }

    /** Whether the cards are out (from the deal to the dealer's last card). */
    private boolean dealtOut() {
        return phase == Phase.DEALING || phase == Phase.INSURANCE || phase == Phase.PLAYING || phase == Phase.DEALER;
    }

    // ------------------------------------------------------------------ the host's tick

    /** Move on {@code dt} seconds: the betting clock, the deal, insurance, the turns, the dealer, the results. */
    public void update(double dt, Holdem.Bank bank) {
        switch (phase) {
            case OPEN -> {
                if (anyBets()) opened();
            }
            case BETTING -> {
                if (!anyBets()) {
                    to(Phase.OPEN, 0);
                    return;
                }
                if (everyoneDone()) {
                    deal();
                    return;
                }
                if (!lastCall && biddersDone() && !timeAsked() && left > LAST_CALL) {
                    // everyone who has bet is ready: the rest have a last few seconds to join in (unless one of them
                    // has asked for more time: then the clock is theirs)
                    left = LAST_CALL;
                    lastCall = true;
                    news = "Last bets!";
                    changed = true;
                }
                if ((left -= dt) <= 0) deal();
            }
            case DEALING -> {
                if ((left -= dt) > 0) return;
                shuffling = false;
                if (!toDeal.isEmpty()) {
                    int to = toDeal.remove(0);
                    int card = draw();
                    if (to == TO_DEALER) dealer.add(card);
                    else seats[to].hands.get(0).cards.add(card);
                    left = DEAL_GAP;
                    changed = true;
                    return;
                }
                dealt(bank);
            }
            case INSURANCE -> {
                boolean all = true;
                for (Seat s : seats) if (s.player != 0 && s.in() && !s.answered) all = false;
                if (all || (left -= dt) <= 0) {
                    for (Seat s : seats) if (s.in()) s.answered = true;
                    peek(bank);
                }
            }
            case PLAYING -> {
                if (actor < 0) {
                    nextTurn(bank);
                } else if ((left -= dt) <= 0) {
                    // out of time: every hand of theirs stands as it is
                    Seat s = seats[actor];
                    standAll(s);
                    news = bank.name(s.player) + " ran out of time and stands";
                    changed = true;
                    nextTurn(bank);
                }
            }
            case DEALER -> {
                if ((left -= dt) > 0) return;
                left = DEALER_GAP;
                changed = true;
                if (!holeShown) {
                    holeShown = true;
                    news = dealerBlackjack ? "Blackjack for the dealer" : "The dealer has " + describe(dealer);
                    return;
                }
                if (!dealerBlackjack && anyLive() && total(dealer) < 17) {
                    dealer.add(draw());
                    int t = total(dealer);
                    news = t > 21 ? "The dealer busts with " + t : "The dealer draws: " + describe(dealer);
                    return;
                }
                settle(bank);
            }
            case RESULTS -> {
                if ((left -= dt) <= 0) endRound(bank);
            }
        }
    }

    private boolean anyBets() {
        for (Seat s : seats) if (s.player != 0 && !s.left && s.bet > 0) return true;
        return false;
    }

    /** Everyone sitting here is ready (and at least one has bet). */
    private boolean everyoneDone() {
        boolean any = false;
        for (Seat s : seats) {
            if (s.player == 0 || s.left) continue;
            if (!s.done) return false;
            any |= s.bet > 0;
        }
        return any;
    }

    /** Someone sitting here has asked for more time this round and is not ready yet. */
    private boolean timeAsked() {
        for (Seat s : seats) if (s.player != 0 && !s.left && s.more > 0 && !s.done) return true;
        return false;
    }

    /** Everyone with a bet down is ready. */
    private boolean biddersDone() {
        boolean any = false;
        for (Seat s : seats) {
            if (s.player == 0 || s.left || s.bet <= 0) continue;
            if (!s.done) return false;
            any = true;
        }
        return any;
    }

    private void to(Phase p, double seconds) {
        phase = p;
        left = seconds;
        changed = true;
    }

    /** No more bets: a hand for each bet, the cards to deal lined up (the shoe shuffled first if it is low). */
    private void deal() {
        dealer.clear();
        holeShown = dealerBlackjack = false;
        toDeal.clear();
        actor = -1;
        actorHand = 0;
        lastCall = false;
        int in = 0;
        for (Seat s : seats) {
            s.hands.clear();
            s.won = 0;
            s.insurance = 0;
            s.answered = s.insuranceLost = false;
            if (s.player == 0 || s.left || s.bet <= 0) continue;
            Hand h = new Hand();
            h.bet = s.bet;
            s.hands.add(h);
            s.last = s.bet;
            s.bet = 0;
            in++;
        }
        if (in == 0) {
            to(Phase.OPEN, 0);
            return;
        }
        round++;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < SEATS; i++) if (seats[i].in()) toDeal.add(i);
            toDeal.add(TO_DEALER);
        }
        phase = Phase.DEALING;
        if (shoe.length - next < CUT) {
            shuffle();
            shuffling = true;
            left = SHUFFLE;
            news = "The dealer shuffles the shoe";
        } else {
            shuffling = false;
            left = DEAL_GAP;
            news = "No more bets";
        }
        length = left;
        changed = true;
    }

    /** Every card is out: blackjacks stand, and the dealer offers insurance (an ace up) or looks (a ten). */
    private void dealt(Holdem.Bank bank) {
        List<String> naturals = new ArrayList<>();
        for (Seat s : seats) {
            if (!s.in()) continue;
            Hand h = s.hands.get(0);
            if (h.natural()) {
                h.done = true;
                naturals.add(bank.name(s.player));
            }
        }
        dealerBlackjack = total(dealer) == 21;
        int up = dealer.get(0);
        String bj = naturals.isEmpty() ? "" : names(naturals) + (naturals.size() == 1 ? " has" : " have") + " blackjack!";
        if (Cards.rank(up) == Cards.ACE && anyoneStill()) {
            for (Seat s : seats) s.answered = !s.in() || s.left;
            phase = Phase.INSURANCE;
            left = length = INSURANCE_TIME;
            news = "Insurance?" + (bj.isEmpty() ? "" : "  ·  " + bj);
            changed = true;
            return;
        }
        if (value(up) >= 10) {
            peek(bank);
            if (!dealerBlackjack && !bj.isEmpty()) news = news + "  ·  " + bj;
            return;
        }
        news = bj;
        play(bank);
    }

    /** Someone dealt in is still sitting there. */
    private boolean anyoneStill() {
        for (Seat s : seats) if (s.in() && !s.left) return true;
        return false;
    }

    /** The dealer looks at the card face down (an ace or a ten showing): a blackjack ends the round, else play on. */
    private void peek(Holdem.Bank bank) {
        boolean ace = Cards.rank(dealer.get(0)) == Cards.ACE;
        if (dealerBlackjack) {
            for (Seat s : seats) for (Hand h : s.hands) h.done = true;
            actor = -1;
            phase = Phase.DEALER;
            left = DEALER_GAP;
            news = "The dealer looks...";
            changed = true;
            return;
        }
        boolean insured = false;
        for (Seat s : seats) {
            if (s.insurance > 0) {
                s.insuranceLost = true;
                insured = true;
            }
        }
        news = "No blackjack for the dealer" + (ace && insured ? ": insurance loses" : "");
        play(bank);
    }

    /** The players' turns, from first base (straight to the dealer's when nobody has a move to make). */
    private void play(Holdem.Bank bank) {
        phase = Phase.PLAYING;
        actor = 0;
        actorHand = -1;
        changed = true;
        nextTurn(bank);
    }

    /**
     * The hand being played is done with: on to the next that wants a move (a split hand dealt its second card as
     * its turn comes; one at 21 standing by itself), or the dealer's turn once there is none.
     */
    private void nextTurn(Holdem.Bank bank) {
        int i = Math.max(0, actor), j = actor < 0 ? 0 : actorHand + 1;
        for (; i < SEATS; i++, j = 0) {
            Seat s = seats[i];
            if (s.player == 0 || !s.in()) continue;
            for (; j < s.hands.size(); j++) {
                Hand h = s.hands.get(j);
                if (h.done) continue;
                if (h.cards.size() < 2) h.cards.add(draw());
                if (h.total() >= 21 || s.left) {
                    h.done = true;
                    continue;
                }
                actor = i;
                actorHand = j;
                left = TURN_TIME;
                length = TURN_TIME;
                changed = true;
                return;
            }
        }
        actor = -1;
        actorHand = 0;
        phase = Phase.DEALER;
        left = DEALER_GAP;
        changed = true;
    }

    /** Every hand of {@code s}'s not done with stands (a split hand still waiting given its second card first). */
    private void standAll(Seat s) {
        for (Hand h : s.hands) {
            if (h.done) continue;
            if (h.cards.size() < 2) h.cards.add(draw());
            h.done = true;
        }
    }

    /** A hand the dealer has to beat: not bust, and no blackjack (paid whatever the dealer draws). */
    private boolean anyLive() {
        for (Seat s : seats) for (Hand h : s.hands) if (!h.bust() && !h.natural()) return true;
        return false;
    }

    /** The dealer is done: each hand paid against the dealer's, the insurance too, everyone told how they did. */
    private void settle(Holdem.Bank bank) {
        int d = total(dealer);
        boolean dealerBust = d > 21;
        List<String> winners = new ArrayList<>();
        long best = 0;
        String bestWho = "";
        for (Seat s : seats) {
            if (s.player == 0 || !s.in()) continue;
            long staked = s.staked();
            long back = s.insurance > 0 && dealerBlackjack ? s.insurance * 3 : 0;
            boolean blackjack = false;
            int bestTotal = 0;
            for (Hand h : s.hands) {
                int t = h.total();
                if (t > 21) {
                    h.result = BUST;
                    h.won = 0;
                } else if (h.natural()) {
                    h.result = dealerBlackjack ? PUSH : BLACKJACK;
                    h.won = dealerBlackjack ? h.bet : blackjackPays(h.bet);
                    blackjack |= !dealerBlackjack;
                } else if (dealerBlackjack || (!dealerBust && t < d)) {
                    h.result = LOST;
                    h.won = 0;
                } else if (dealerBust || t > d) {
                    h.result = WON;
                    h.won = 2 * h.bet;
                    bestTotal = Math.max(bestTotal, t);
                } else {
                    h.result = PUSH;
                    h.won = h.bet;
                }
                back += h.won;
            }
            s.won = back;
            if (back > 0) bank.give(s.player, back);
            long net = back - staked;
            String how = blackjack ? "blackjack" : dealerBust ? "the dealer busts"
                    : bestTotal > 0 ? bestTotal + " against " + d : dealerBlackjack ? "insurance" : "";
            String why = net > 0 ? "Won " + tokens(net) + " at " + label + (how.isEmpty() ? "" : " (" + how + ")")
                    : net == 0 ? "Even at " + label
                    : "Lost " + tokens(-net) + " at " + label;
            bank.hand(s.player, staked, back, why);
            if (net > 0) {
                String who = bank.name(s.player);
                winners.add(who);
                if (net > best) {
                    best = net;
                    bestWho = who;
                }
            }
        }
        String dealerSays = dealerBlackjack ? "Dealer blackjack" : dealerBust ? "The dealer busts with " + d
                : "The dealer has " + d;
        // (four winners named, or three and how many more: "Joy, Pixel, Larson and 2 more win")
        news = dealerSays + (winners.isEmpty() ? "  ·  no winners this time"
                : winners.size() == 1 ? "  ·  " + bestWho + " wins " + tokens(best)
                : winners.size() <= 4 ? "  ·  " + names(winners) + " win"
                : "  ·  " + String.join(", ", winners.subList(0, 3)) + " and " + (winners.size() - 3) + " more win");
        to(Phase.RESULTS, RESULTS);
    }

    /** The results have been seen: the cards cleared for the next round, those gone (or out of tokens) up. */
    private void endRound(Holdem.Bank bank) {
        for (Seat s : seats) {
            if (s.player == 0) continue;
            if (s.left) {
                s.clear();
                continue;
            }
            s.hands.clear();
            s.bet = 0;
            s.insurance = 0;
            s.answered = s.insuranceLost = false;
            s.done = false;
            s.more = 0;
            s.won = 0;
            if (bank.tokens(s.player) < least) {
                stood.add(s.player);
                s.clear();
            }
        }
        dealer.clear();
        holeShown = dealerBlackjack = false;
        actor = -1;
        actorHand = 0;
        news = "";
        to(Phase.OPEN, 0);
    }

    /** The host stops: everything down on a round not yet paid given back - to those gone already too. */
    public void refundAll(Holdem.Bank bank) {
        if (phase == Phase.RESULTS) return;
        for (Seat s : seats) {
            long back = s.player == 0 ? 0 : s.staked();
            if (back > 0) bank.give(s.player, back);
            s.bet = 0;
            s.insurance = 0;
            s.hands.clear();
        }
    }

    // ------------------------------------------------------------------ the shoe

    /** Six decks, shuffled. */
    private void shuffle() {
        int n = DECKS * Cards.DECK;
        shoe = new int[n];
        for (int i = 0; i < n; i++) shoe[i] = i % Cards.DECK;
        mix(shoe);
        next = 0;
        shuffles++;
    }

    private void mix(int[] cards) {
        for (int i = cards.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = cards[i];
            cards[i] = cards[j];
            cards[j] = t;
        }
    }

    /** The next card out of the shoe (if it runs out mid-round: every card not on the table shuffled back in). */
    private int draw() {
        if (!rigged.isEmpty()) return rigged.remove(0);
        if (next >= shoe.length) {
            int[] count = new int[Cards.DECK];
            java.util.Arrays.fill(count, DECKS);
            for (int c : dealer) if (Cards.real(c)) count[c]--;
            for (Seat s : seats) for (Hand h : s.hands) for (int c : h.cards) if (Cards.real(c)) count[c]--;
            int n = 0;
            for (int c : count) n += Math.max(0, c);
            if (n == 0) {
                shuffle();
            } else {
                shoe = new int[n];
                int k = 0;
                for (int c = 0; c < Cards.DECK; c++) for (int m = 0; m < count[c]; m++) shoe[k++] = c;
                mix(shoe);
                next = 0;
                shuffles++;
            }
        }
        return shoe[next++];
    }

    // ------------------------------------------------------------------ what is shown

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** The smallest bet, and the largest. */
    public long least() {
        return least;
    }

    public long most() {
        return most;
    }

    public Phase phase() {
        return phase;
    }

    /** Seconds left of the clock running: for bets, insurance or a move (or till the next card, the results' end). */
    public double left() {
        return Math.max(0, left);
    }

    /** The clock's whole length (its full circle), with more time asked. */
    public double length() {
        return length;
    }

    /** How many rounds have been dealt. */
    public int round() {
        return round;
    }

    /** The dealer's cards, the second face down ({@link Cards#HIDDEN}) until it is turned over. */
    public int[] dealerShown() {
        int[] out = new int[dealer.size()];
        for (int i = 0; i < out.length; i++) out[i] = i == 1 && !holeShown ? Cards.HIDDEN : dealer.get(i);
        return out;
    }

    /** Whether the dealer's second card has been turned over. */
    public boolean holeShown() {
        return holeShown;
    }

    /** Whether the dealer has a blackjack - said only once the card face down is turned over. */
    public boolean dealerBlackjackShown() {
        return holeShown && dealerBlackjack;
    }

    /** Whose turn it is: the stool (-1: nobody's) and which of their hands. */
    public int actor() {
        return phase == Phase.PLAYING ? actor : -1;
    }

    public int actorHand() {
        return actorHand;
    }

    /** Cards left in the shoe, and how many it holds. */
    public int cardsLeft() {
        return Math.max(0, shoe.length - next);
    }

    public int shoeSize() {
        return DECKS * Cards.DECK;
    }

    /** Whether the dealer is shuffling the shoe (before the round's cards come). */
    public boolean shuffling() {
        return phase == Phase.DEALING && shuffling;
    }

    public Seat seat(int i) {
        return seats[i];
    }

    /** The stool {@code player} sits on (not got up from), or -1. */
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

    /** What just happened, in a line ("Neon doubles: 19"). */
    public String news() {
        return news;
    }

    /** Players the table stood up since the last call (out of tokens for its smallest bet). */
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

    /** "Neon", "Neon and Bo", "Neon, Bo and Kit". */
    private static String names(List<String> who) {
        if (who.size() <= 1) return who.isEmpty() ? "" : who.get(0);
        return String.join(", ", who.subList(0, who.size() - 1)) + " and " + who.get(who.size() - 1);
    }

    // ------------------------------------------------------------------ for the tests

    /**
     * The next cards out of the shoe, in this order: the deal goes a card to each bet from first base, one to the
     * dealer, a second to each, the dealer's second; then each hit, double and split's card as it comes.
     */
    void rig(int... cards) {
        for (int c : cards) rigged.add(c);
    }

    /** {@link #rig} from codes ("As Kd 9h 7c"). */
    void rig(String codes) {
        rig(Cards.parseAll(codes));
    }
}
