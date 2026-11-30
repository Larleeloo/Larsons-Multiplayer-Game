package com.larsons.game.lobby;

/**
 * The emotes a player can play in the lobby: the empty-handed animations the
 * 3D models carry ({@code Emote_*} clips). Their ids go over the wire; 0 is
 * none.
 */
public enum Emote {
    WAVE(1, "Wave", "emote_wave", 2.2),
    LAUGH(2, "Laugh", "emote_laugh", 1.6),
    CHEER(3, "Cheer", "emote_cheer", 2.0),
    SURPRISE(4, "Surprise", "emote_surprise", 1.2),
    SAD(5, "Cry", "emote_cry", 2.0),
    ANGRY(6, "Anger", "emote_angry", 1.6),
    DANCE(7, "Dance", "emote_dance", 4.0),
    TALK(8, "Talk", "talk", 4.0);

    public final int id;
    public final String label;
    /** The animation clip it plays. */
    public final String clip;
    /** How long it plays before the player stands at rest again, seconds. */
    public final double seconds;

    Emote(int id, String label, String clip, double seconds) {
        this.id = id;
        this.label = label;
        this.clip = clip;
        this.seconds = seconds;
    }

    /** The emote with {@code id}, or null. */
    public static Emote of(int id) {
        for (Emote e : values()) if (e.id == id) return e;
        return null;
    }
}
