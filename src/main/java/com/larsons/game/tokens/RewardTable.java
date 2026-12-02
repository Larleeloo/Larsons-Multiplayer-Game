package com.larsons.game.tokens;

/**
 * How a game rewards its players: from a player's place, how many played and
 * how many tokens that player wagered. Most games use {@link Rewards#STANDARD};
 * a game that runs longer can bring its own table.
 */
@FunctionalInterface
public interface RewardTable {

    /**
     * What the player who came {@code place} (1 for first) of {@code players}
     * receives for wagering {@code wager} tokens: nothing for a place the
     * table does not list. (A player who wagered nothing wins nothing, and a
     * {@link Match} does not ask.)
     */
    Reward reward(int place, int players, long wager);
}
