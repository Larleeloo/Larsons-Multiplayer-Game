package com.larsons.game.tokens;

import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * A game played at a cabinet, as its {@link Match} runs it: begun with the
 * players who are ready, moved on every tick by the host, and over when it
 * says so, with each player's place. The match does the rest - the wagers,
 * the rewards, who may join - so a new cabinet game is this and its screen.
 */
public interface MatchGame {

    /** A short name the cabinet and the save files know it by ({@code lucky_draw}). */
    String id();

    /** Its name on the cabinet's panel. */
    String title();

    /** One line on how it is played. */
    String blurb();

    /** How it rewards its players (a longer game can bring its own). */
    default RewardTable rewards() {
        return Rewards.STANDARD;
    }

    /** The fewest players a round begins with (one: a lone player plays for fun). */
    default int fewest() {
        return 1;
    }

    /** The most players at once ({@link Match#MAX_SEATS} at a cabinet; two at the air hockey table). */
    default int most() {
        return Match.MAX_SEATS;
    }

    /**
     * Whether its rounds begin when the game says so ({@link Match#begin(java.util.Collection, Match.Bank)}) - as a party
     * sets out through a door - rather than once everyone at the cabinet says they are ready.
     */
    default boolean beginsItself() {
        return false;
    }

    /** Begin a round with {@code players} (their ids, in the order they sat down). */
    void begin(List<Integer> players, RandomGenerator random);

    /** Move on {@code dt} seconds; true once the round is over. */
    boolean update(double dt);

    /** A player left during the round (they forfeit; the game goes on without them). */
    void left(int player);

    /** Each finishing player's place, 1 for first (those who left are not in it). */
    Map<Integer, Integer> places();

    /** What the cabinet's panel shows for {@code player} just now (the game says what it means; -1: nothing yet). */
    int shown(int player);
}
