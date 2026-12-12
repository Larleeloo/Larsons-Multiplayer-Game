package com.larsons.game.casino;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * A roulette table, as the host runs it: five stools along the layout, a
 * double-zero wheel ({@link Wheel}), and every bet in tokens - taken from the
 * player's own as the chip goes down, given back if they take it up again
 * before the ball is spun, and paid at the table's odds when it wins (the bet
 * back with what it won: 35 to 1 on one number... 1 to 1 on red). Each bet is
 * at least the table's least and no more than its most on any one spot.
 *
 * <ol>
 *   <li><b>Open.</b> The players sitting there put chips down; no clock runs
 *       until the first one does.</li>
 *   <li><b>Betting.</b> The first chip starts the clock: {@link #BET_TIME}
 *       seconds, {@link #MORE_TIME} more each time a player asks ({@link
 *       #moreTime}), up to {@link #MORE_TIMES} times a spin. Each player says
 *       when they are done ({@link #done}); once all who have bet are, the
 *       rest have {@link #LAST_CALL} seconds to join in ("last bets") - unless
 *       one of them has asked for more time - and once everyone sitting there
 *       is done the ball is spun at once. When the clock runs out, the bets
 *       down are the bets.</li>
 *   <li><b>The spin.</b> No more bets: the host draws the pocket the ball lands
 *       in, and every game shows the ball going round and landing there
 *       ({@link Spin}) - {@link #SPIN_TIME} seconds.</li>
 *   <li><b>The results.</b> Each winning bet paid, the losing ones gone, the
 *       pocket in the table's list of the last numbers; then the table opens
 *       again. A player without the table's least left gets up.</li>
 * </ol>
 *
 * A player who gets up (or leaves the lobby) before the ball is spun has their
 * bets back; once it is spinning their bets ride, and what they win is theirs
 * all the same. Only the host's tick thread uses a table.
 */
public final class Roulette {

    public enum Phase { OPEN, BETTING, SPINNING, RESULTS }

    /** Stools along one table. */
    public static final int SEATS = 5;
    /** Seconds: the clock for bets, "last bets" once everyone who has bet is done, the spin, the results. */
    public static final double BET_TIME = 45, LAST_CALL = 10, SPIN_TIME = 8, RESULTS = 7;
    /** "Need more time": the seconds it adds to the clock, and how many times a spin each player may ask. */
    public static final double MORE_TIME = 30;
    public static final int MORE_TIMES = 2;
    /** The most spots one player may have chips on at once, and how many of the last numbers are kept. */
    public static final int MOST_SPOTS = 40, HISTORY = 20;

    /** One stool and who sits on it. */
    public static final class Seat {
        /** Who sits here (0: nobody). */
        public int player;
        /** Done betting this spin; gone (got up or left the lobby while their bets rode the spin). */
        public boolean done, left;
        /** How many times they have asked for more time this spin. */
        public int more;
        /** Their chips on the layout: on which spot ({@link Wheel#spot}), how many tokens, in the order put down. */
        public final Map<Integer, Long> bets = new LinkedHashMap<>();
        /** Their bets of the last spin (what "the same again" puts down). */
        final Map<Integer, Long> last = new LinkedHashMap<>();
        /** What the spin gave back (each winning bet with what it won). */
        public long won;
        /** The number of the last of their game's asks the table has heard (their own chips shown at once till then). */
        public int heard;

        /** All they have down this spin. */
        public long staked() {
            long n = 0;
            for (long a : bets.values()) n += a;
            return n;
        }

        /** What the same bets again would take. */
        public long lastStaked() {
            long n = 0;
            for (long a : last.values()) n += a;
            return n;
        }

        void clear() {
            player = 0;
            done = left = false;
            more = 0;
            bets.clear();
            last.clear();
            won = 0;
            heard = 0;
        }
    }

    private final String id, label;
    private final long least, most;
    private final RandomGenerator random;
    private final Seat[] seats = new Seat[SEATS];
    private Phase phase = Phase.OPEN;
    private double left, length = BET_TIME;
    private boolean lastCall;
    private int spin, result = -1, seed;
    private final List<Integer> history = new ArrayList<>();
    private String news = "";
    private final List<Integer> stood = new ArrayList<>();
    private boolean changed = true;
    /** For the tests: the pockets the next spins land in (each used once), in order. */
    private final List<Integer> rigged = new ArrayList<>();

    public Roulette(String id, String label, long least, long most, RandomGenerator random) {
        if (least <= 0 || most < least) throw new IllegalArgumentException("bets " + least + " to " + most);
        this.id = id;
        this.label = label;
        this.least = least;
        this.most = most;
        this.random = random;
        for (int i = 0; i < SEATS; i++) seats[i] = new Seat();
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
     * {@code player} gets up (or leaves the lobby): their bets back, unless the ball is already spinning - then
     * they ride, and are paid if they win.
     */
    public void leave(int player, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return;
        Seat s = seats[i];
        if (phase == Phase.SPINNING && !s.bets.isEmpty()) {
            s.left = true;
            s.done = true;
            changed = true;
            return;
        }
        if (phase == Phase.OPEN || phase == Phase.BETTING) giveBack(s, bank);
        s.clear();
        changed = true;
        if (phase == Phase.BETTING && !anyBets()) to(Phase.OPEN, 0);
    }

    /**
     * {@code player} puts {@code amount} on spot {@code spot} (their game's ask number {@code ask}): null, or
     * why they cannot. Kept to the table's most on one spot.
     */
    public String bet(int player, int spot, long amount, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        Wheel.Spot w = Wheel.spot(spot);
        if (w == null) return "That isn't a place to bet.";
        if (amount < least) return "The smallest bet at " + label + " is " + tokens(least) + ".";
        long on = s.bets.getOrDefault(spot, 0L);
        if (on >= most) return "The most on one bet at " + label + " is " + tokens(most) + ".";
        long put = Math.min(amount, most - on);
        if (on == 0 && s.bets.size() >= MOST_SPOTS) return "That's as many bets as one player can have at once.";
        long have = bank.tokens(player);
        if (have < put) return have <= 0 ? "You're out of tokens." : "You have only " + tokens(have) + ".";
        bank.take(player, put);
        s.bets.put(spot, on + put);
        s.done = false;
        news = bank.name(player) + " bets " + put + " on " + w.brief();
        opened();
        return null;
    }

    /** {@code player} takes {@code amount} back off spot {@code spot} (0 or more than is there: all of it). */
    public String take(int player, int spot, long amount, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        long on = s.bets.getOrDefault(spot, 0L);
        if (on <= 0) return null;
        long back = amount <= 0 || amount >= on ? on : amount;
        // (what is left must still be a bet the table takes)
        if (on - back > 0 && on - back < least) back = on;
        if (back == on) s.bets.remove(spot);
        else s.bets.put(spot, on - back);
        bank.give(player, back);
        s.done = false;
        if (!anyBets()) to(Phase.OPEN, 0);
        return null;
    }

    /** {@code player} takes all their chips back. */
    public String clear(int player, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        if (s.bets.isEmpty()) return null;
        giveBack(s, bank);
        s.done = false;
        news = bank.name(player) + " takes their bets back";
        if (!anyBets()) to(Phase.OPEN, 0);
        return null;
    }

    /** {@code player} puts down the same bets as last spin (on top of what they have down). */
    public String sameAgain(int player, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        if (s.last.isEmpty()) return "You haven't bet here yet.";
        return add(s, s.last, bank, "bets the same again");
    }

    /** {@code player} doubles every bet they have down. */
    public String doubleUp(int player, int ask, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        Seat s = seats[i];
        s.heard = ask;
        changed = true;
        String why = betsOpen();
        if (why != null) return why;
        if (s.bets.isEmpty()) return "Put some chips down first.";
        return add(s, new LinkedHashMap<>(s.bets), bank, "doubles up");
    }

    /** Puts {@code more} down as well, each kept to the most on a spot: all of it, or none (and why not). */
    private String add(Seat s, Map<Integer, Long> more, Holdem.Bank bank, String says) {
        Map<Integer, Long> put = new LinkedHashMap<>();
        long cost = 0;
        int spots = s.bets.size();
        for (Map.Entry<Integer, Long> e : more.entrySet()) {
            long on = s.bets.getOrDefault(e.getKey(), 0L);
            long p = Math.min(e.getValue(), most - on);
            if (p <= 0) continue;
            if (on == 0 && ++spots > MOST_SPOTS) break;
            put.put(e.getKey(), p);
            cost += p;
        }
        if (put.isEmpty()) return "Those bets are as high as " + label + " goes.";
        long have = bank.tokens(s.player);
        if (have < cost) return "That takes " + tokens(cost) + ": you have " + tokens(have) + ".";
        bank.take(s.player, cost);
        for (Map.Entry<Integer, Long> e : put.entrySet()) s.bets.merge(e.getKey(), e.getValue(), Long::sum);
        s.done = false;
        news = bank.name(s.player) + " " + says + " (" + tokens(cost) + ")";
        opened();
        return null;
    }

    /** {@code player} is done betting this spin (or not after all). */
    public String done(int player, boolean done, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.OPEN && phase != Phase.BETTING) return null;
        Seat s = seats[i];
        if (s.done != done) {
            s.done = done;
            if (done) news = bank.name(player) + (s.bets.isEmpty() ? " sits this spin out" : " is done betting");
            changed = true;
        }
        return null;
    }

    /** {@code player} needs more time to bet: {@link #MORE_TIME} more seconds on the clock, a few times a spin. */
    public String moreTime(int player, Holdem.Bank bank) {
        int i = seatOf(player);
        if (i < 0) return "Sit down first.";
        if (phase != Phase.BETTING) return phase == Phase.OPEN ? "The clock starts with the first bet: take your time."
                : "No more bets: the ball is rolling.";
        Seat s = seats[i];
        if (s.more >= MORE_TIMES) return "You've had all the extra time there is this spin (" + MORE_TIMES + " times).";
        s.more++;
        left += MORE_TIME;
        length = Math.max(length, left);
        news = bank.name(player) + " asks for more time";
        changed = true;
        return null;
    }

    /** Null while bets may go down, else why not. */
    private String betsOpen() {
        return switch (phase) {
            case OPEN, BETTING -> null;
            case SPINNING -> "No more bets: the ball is rolling.";
            case RESULTS -> "Wait a moment for the next spin.";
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
        long back = s.staked();
        s.bets.clear();
        if (back > 0) bank.give(s.player, back);
    }

    // ------------------------------------------------------------------ the host's tick

    /** Move on {@code dt} seconds: the clock, the spin, the results. */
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
                    spin(bank);
                    return;
                }
                if (!lastCall && biddersDone() && !timeAsked() && left > LAST_CALL) {
                    // everyone who has bet is done: the rest have a last few seconds to join in (unless one of them
                    // has asked for more time: then the clock is theirs)
                    left = LAST_CALL;
                    lastCall = true;
                    news = "Last bets!";
                    changed = true;
                }
                if ((left -= dt) <= 0) spin(bank);
            }
            case SPINNING -> {
                if ((left -= dt) <= 0) settle(bank);
            }
            case RESULTS -> {
                if ((left -= dt) <= 0) endSpin(bank);
            }
        }
    }

    private boolean anyBets() {
        for (Seat s : seats) if (s.player != 0 && !s.bets.isEmpty()) return true;
        return false;
    }

    /** Everyone sitting here is done (and at least one has bet). */
    private boolean everyoneDone() {
        boolean any = false;
        for (Seat s : seats) {
            if (s.player == 0 || s.left) continue;
            if (!s.done) return false;
            any |= !s.bets.isEmpty();
        }
        return any;
    }

    /** Someone sitting here has asked for more time this spin and is not done yet. */
    private boolean timeAsked() {
        for (Seat s : seats) if (s.player != 0 && !s.left && s.more > 0 && !s.done) return true;
        return false;
    }

    /** Everyone with chips down is done. */
    private boolean biddersDone() {
        boolean any = false;
        for (Seat s : seats) {
            if (s.player == 0 || s.bets.isEmpty()) continue;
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

    /** No more bets: the pocket drawn, the ball let go. */
    private void spin(Holdem.Bank bank) {
        result = rigged.isEmpty() ? random.nextInt(Wheel.POCKETS) : rigged.remove(0);
        seed = random.nextInt();
        spin++;
        lastCall = false;
        for (Seat s : seats) s.won = 0;
        news = "No more bets";
        to(Phase.SPINNING, SPIN_TIME);
    }

    /** The ball has landed: each winning bet paid (its stake back with what it won), everyone told how they did. */
    private void settle(Holdem.Bank bank) {
        history.add(0, result);
        while (history.size() > HISTORY) history.remove(history.size() - 1);
        List<String> winners = new ArrayList<>();
        long best = 0;
        String bestWho = "";
        for (Seat s : seats) {
            if (s.player == 0 || s.bets.isEmpty()) continue;
            long staked = s.staked();
            long won = 0;
            for (Map.Entry<Integer, Long> e : s.bets.entrySet()) {
                Wheel.Spot w = Wheel.spot(e.getKey());
                if (w != null && w.wins(result)) won += w.returns(e.getValue());
            }
            s.won = won;
            if (won > 0) bank.give(s.player, won);
            long net = won - staked;
            String why = net > 0 ? "Won " + tokens(net) + " at " + label + " (" + Wheel.describe(result) + ")"
                    : net == 0 ? "Even at " + label + " (" + Wheel.describe(result) + ")"
                    : "Lost " + tokens(-net) + " at " + label;
            bank.hand(s.player, staked, won, why);
            s.last.clear();
            s.last.putAll(s.bets);
            if (won > 0) {
                String who = bank.name(s.player);
                winners.add(who);
                if (won > best) {
                    best = won;
                    bestWho = who;
                }
            }
        }
        String pocket = Wheel.describe(result);
        news = capital(pocket) + (winners.isEmpty() ? "  ·  no winners this time"
                : winners.size() == 1 ? "  ·  " + bestWho + " wins " + tokens(best)
                : "  ·  " + String.join(" and ", winners.size() > 3 ? winners.subList(0, 3) : winners)
                + (winners.size() > 3 ? " and more" : "") + " win");
        to(Phase.RESULTS, RESULTS);
    }

    /** The results have been seen: the layout cleared for the next spin, those gone (or out of tokens) up. */
    private void endSpin(Holdem.Bank bank) {
        for (Seat s : seats) {
            if (s.player == 0) continue;
            if (s.left) {
                s.clear();
                continue;
            }
            s.bets.clear();
            s.done = false;
            s.more = 0;
            s.won = 0;
            if (bank.tokens(s.player) < least) {
                stood.add(s.player);
                s.clear();
            }
        }
        news = "";
        to(Phase.OPEN, 0);
    }

    /** The host stops: every bet still down (not yet paid) given back - to those gone already too. */
    public void refundAll(Holdem.Bank bank) {
        if (phase == Phase.RESULTS) return;
        for (Seat s : seats) {
            if (s.player != 0) giveBack(s, bank);
            s.bets.clear();
        }
    }

    // ------------------------------------------------------------------ what is shown

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    /** The smallest bet, and the most on any one spot. */
    public long least() {
        return least;
    }

    public long most() {
        return most;
    }

    public Phase phase() {
        return phase;
    }

    /** Seconds left of the clock, the spin or the results. */
    public double left() {
        return Math.max(0, left);
    }

    /** The clock's whole length (its full circle): {@link #BET_TIME}, or longer with more time asked. */
    public double length() {
        return length;
    }

    /** How many spins there have been. */
    public int spins() {
        return spin;
    }

    /** The pocket the ball lands in (from the moment it is spun; -1 before the first spin). */
    public int result() {
        return result;
    }

    /** What the spin's look is worked out from ({@link Spin}). */
    public int seed() {
        return seed;
    }

    /** The last numbers, the newest first. */
    public List<Integer> history() {
        return List.copyOf(history);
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

    /** What just happened, in a line ("Neon bets 5 on red"). */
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

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ for the tests

    /** The next spins land in these pockets, in order. */
    void rig(int... pockets) {
        for (int p : pockets) rigged.add(p);
    }
}
