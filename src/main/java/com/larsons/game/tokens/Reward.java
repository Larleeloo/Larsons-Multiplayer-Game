package com.larsons.game.tokens;

/**
 * What a player receives for their place in a game: tokens, tickets (to spend
 * on cosmetics, once there are some to unlock) and prizes (to collect at the
 * prize counter, once it opens).
 */
public record Reward(long tokens, long tickets, int prizes) {

    public static final Reward NONE = new Reward(0, 0, 0);

    public Reward {
        if (tokens < 0 || tickets < 0 || prizes < 0) throw new IllegalArgumentException("a negative reward");
    }

    /** Whether there is anything in it. */
    public boolean any() {
        return tokens > 0 || tickets > 0 || prizes > 0;
    }

    /** "33 tokens, 375 tickets and a prize", or "nothing". */
    public String describe() {
        StringBuilder b = new StringBuilder();
        if (tokens > 0) b.append(Tokens.count(tokens, "token"));
        if (tickets > 0) b.append(b.isEmpty() ? "" : prizes > 0 ? ", " : " and ").append(Tokens.count(tickets, "ticket"));
        if (prizes > 0) b.append(b.isEmpty() ? "" : " and ").append(prizes == 1 ? "a prize" : prizes + " prizes");
        return b.isEmpty() ? "nothing" : b.toString();
    }
}
