package com.larsons.game.tokens;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The rounds of a game at one cabinet, as the host runs them.
 *
 * <ol>
 *   <li><b>Gathering.</b> Players sit down at the cabinet, each sets a wager
 *       (none at all is fine, but then they play for fun: only a wager can
 *       win anything) and says they are ready.</li>
 *   <li><b>Countdown.</b> Once everyone sitting there is ready, a few seconds
 *       to change their mind (someone new sitting down, or anyone no longer
 *       ready, goes back to gathering). A game that begins its rounds itself
 *       ({@link MatchGame#beginsItself}) has neither: {@link #begin(Collection, Bank)}.</li>
 *   <li><b>Playing.</b> The wagers are staked - taken from each player's
 *       tokens, spent, not to be given back - and the {@link MatchGame} is
 *       played. A player who leaves now forfeits their stake. With one player
 *       alone nothing is staked (the rewards are for two or more; a lone
 *       player plays for fun).</li>
 *   <li><b>Results.</b> Each player's place, and for each who staked
 *       something, what the reward table gives for it with as many players as
 *       began, is paid; then back to gathering, with the same players.</li>
 * </ol>
 *
 * The match never touches an account itself: the host's {@link Bank} does.
 * Only the host's tick thread uses a match.
 */
public final class Match {

    public enum Phase { GATHERING, COUNTDOWN, PLAYING, RESULTS }

    /** What the host's accounts do for a match. */
    public interface Bank {
        /** The tokens {@code player} has now. */
        long tokens(int player);

        /** Take {@code amount} of {@code player}'s tokens: their wager, staked as a round begins. */
        void stake(int player, long amount, String why);

        /**
         * {@code player} came {@code place} in a round of two or more they
         * staked {@code staked} on: give them {@code reward} (which may be nothing).
         */
        void pay(int player, int place, long staked, Reward reward, String why);
    }

    /** Someone at the cabinet. */
    public static final class Seat {
        public final int player;
        /** The tokens they mean to wager on the next round. */
        public long wager;
        public boolean ready;
        /** In the round being played (they sat down before it began), and what they staked on it. */
        public boolean playing;
        public long staked;
        /** They left during the round: their stake is lost. */
        public boolean forfeited;
        /** Their place in the last round (0: none) and what it won. */
        public int place;
        public Reward reward = Reward.NONE;

        Seat(int player) {
            this.player = player;
        }
    }

    /** Seconds of the countdown, and of the results before the next round can gather. */
    public static final double COUNTDOWN = 3, RESULTS = 7;
    /** The most players at one cabinet. */
    public static final int MAX_SEATS = 16;

    private final String cabinet, label;
    private final MatchGame game;
    private final RandomGenerator random;
    private final List<Seat> seats = new ArrayList<>();
    private Phase phase = Phase.GATHERING;
    private double left;
    private int players, round, lastShown;
    private boolean changed = true;

    public Match(String cabinet, String label, MatchGame game, RandomGenerator random) {
        this.cabinet = cabinet;
        this.label = label;
        this.game = game;
        this.random = random;
    }

    // ------------------------------------------------------------------ what players do

    /** {@code player} sits down here: null, or why they cannot. During a round they wait for the next one. */
    public String join(int player) {
        Seat was = seat(player);
        if (was != null && !was.forfeited) return null;
        int most = Math.min(MAX_SEATS, game.most());
        if (active() >= most) return label + " has " + most + " players already.";
        // (whoever left the round being played and is back waits like anybody else; and whoever left it for good makes room)
        if (was == null && seats.size() >= MAX_SEATS) for (Seat s : seats) if (s.forfeited) was = s;
        if (was != null) seats.remove(was);
        seats.add(new Seat(player));
        changed = true;
        return null;
    }

    /** {@code player} gets up (or leaves the lobby): during a round they forfeit what they staked. */
    public void leave(int player) {
        Seat s = seat(player);
        if (s == null) return;
        if (phase == Phase.PLAYING && s.playing) {
            s.forfeited = true;
            s.ready = false;
            game.left(player);
        } else {
            seats.remove(s);
        }
        changed = true;
    }

    /**
     * {@code player}'s wager for the next round: kept to what they have (and
     * at least none). The wager they get, or -1 when it cannot change now.
     */
    public long wager(int player, long amount, Bank bank) {
        Seat s = seat(player);
        if (s == null || phase == Phase.PLAYING) return -1;
        long w = Math.max(0, Math.min(Math.min(amount, Tokens.MAX_WAGER), bank.tokens(player)));
        if (w != s.wager) {
            s.wager = w;
            changed = true;
        }
        return w;
    }

    /** {@code player} is ready to play (or not, after all). */
    public void ready(int player, boolean ready) {
        Seat s = seat(player);
        if (s == null || phase == Phase.PLAYING) return;
        if (phase == Phase.RESULTS) {
            // (ready for the next round, which gathers once the results have been seen)
            s.ready = ready;
            changed = true;
            return;
        }
        if (s.ready != ready) {
            s.ready = ready;
            changed = true;
        }
    }

    // ------------------------------------------------------------------ the host's tick

    /** Move on {@code dt} seconds: start a round when everyone is ready, play it, pay it out. */
    public void update(double dt, Bank bank) {
        switch (phase) {
            case GATHERING -> {
                if (!game.beginsItself() && seats.size() >= Math.max(1, game.fewest()) && allReady()) to(Phase.COUNTDOWN, COUNTDOWN);
            }
            case COUNTDOWN -> {
                if (seats.size() < Math.max(1, game.fewest()) || !allReady()) {
                    to(Phase.GATHERING, 0);
                } else if ((left -= dt) <= 0) {
                    begin(seats, bank);
                }
            }
            case PLAYING -> {
                boolean anyone = false;
                for (Seat s : seats) anyone |= s.playing && !s.forfeited;
                if (!anyone || game.update(dt)) {
                    finish(bank);
                } else {
                    // (what the game shows moves on: told when it does, not every tick)
                    int shown = 17;
                    for (Seat s : seats) shown = shown * 31 + game.shown(s.player);
                    if (shown != lastShown) changed = true;
                    lastShown = shown;
                }
            }
            case RESULTS -> {
                if ((left -= dt) <= 0) gather();
            }
        }
    }

    /** The players here who have not forfeited the round being played (those who count against the most). */
    private int active() {
        int n = 0;
        for (Seat s : seats) if (!s.forfeited) n++;
        return n;
    }

    private boolean allReady() {
        for (Seat s : seats) if (!s.ready) return false;
        return true;
    }

    private void to(Phase p, double seconds) {
        phase = p;
        left = seconds;
        changed = true;
    }

    /**
     * A round begins now, as the game itself says ({@link MatchGame#beginsItself}), for those of {@code who} that are here;
     * whoever else is waits for the next one. If the last one was still being played, or shown, that is over with this.
     */
    public void begin(Collection<Integer> who, Bank bank) {
        if (phase == Phase.PLAYING) finish(bank);
        gather();
        List<Seat> in = new ArrayList<>();
        for (Seat s : seats) if (who.contains(s.player)) in.add(s);
        if (!in.isEmpty()) begin(in, bank);
    }

    /** The round begins: who is in it, their wagers staked (with two or more), the game started. */
    private void begin(List<Seat> in, Bank bank) {
        round++;
        players = in.size();
        List<Integer> ids = new ArrayList<>(players);
        for (Seat s : in) {
            s.playing = true;
            s.ready = false;            // (ready again for the next round, once this one is over)
            s.forfeited = false;
            s.place = 0;
            s.reward = Reward.NONE;
            s.staked = 0;
            ids.add(s.player);
            if (players >= 2) {
                long stake = Math.max(0, Math.min(s.wager, bank.tokens(s.player)));
                if (stake > 0) {
                    bank.stake(s.player, stake, "Wagered " + Tokens.count(stake, "token") + " at " + label);
                    s.staked = stake;
                }
            }
            // (where nobody says that they are ready, a wager is good for one round: nothing is staked again unasked)
            if (game.beginsItself()) s.wager = 0;
        }
        game.begin(ids, random);
        to(Phase.PLAYING, 0);
    }

    /** The round is over: the places, and each player paid for theirs. */
    private void finish(Bank bank) {
        Map<Integer, Integer> places = game.places();
        RewardTable table = game.rewards();
        for (Seat s : seats) {
            if (!s.playing || s.forfeited) continue;
            Integer place = places.get(s.player);
            s.place = place == null ? 0 : place;
            // (no wager, no reward: the table is asked only for those who staked something)
            s.reward = players >= 2 && s.place > 0 && s.staked > 0 ? table.reward(s.place, players, s.staked)
                    : Reward.NONE;
            if (players >= 2) {
                String why = Tokens.place(s.place) + " of " + players + " at " + label + ": "
                        + (s.reward.any() ? s.reward.describe() : s.staked > 0 ? "the wager is lost this time"
                        : "no wager, no reward");
                bank.pay(s.player, s.place, s.staked, s.reward, why);
            }
        }
        to(Phase.RESULTS, RESULTS);
    }

    /** Back to gathering for the next round: those who left gone, the rest to say they are ready again. */
    private void gather() {
        seats.removeIf(s -> s.forfeited);
        for (Seat s : seats) {
            s.playing = false;
            s.staked = 0;
            s.place = 0;
            s.reward = Reward.NONE;
        }
        to(Phase.GATHERING, 0);
    }

    // ------------------------------------------------------------------ what is shown

    public String cabinet() {
        return cabinet;
    }

    public String label() {
        return label;
    }

    public MatchGame game() {
        return game;
    }

    public Phase phase() {
        return phase;
    }

    /** Seconds left of the countdown or of the results. */
    public double left() {
        return Math.max(0, left);
    }

    /** How many began the round being played (or last played): what the reward table goes by. */
    public int players() {
        return players;
    }

    public int round() {
        return round;
    }

    public List<Seat> seats() {
        return Collections.unmodifiableList(seats);
    }

    public Seat seat(int player) {
        for (Seat s : seats) if (s.player == player) return s;
        return null;
    }

    /** Whether nobody is at the cabinet (and so the match can go). */
    public boolean empty() {
        return seats.isEmpty();
    }

    /** Whether anything shown has changed since the last call (and so everyone should be told). */
    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }
}
