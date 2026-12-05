package com.larsons.game.lobby;

import java.util.ArrayList;
import java.util.List;

/**
 * The emotes a player can play in the lobby: the empty-handed animations the
 * 3D models carry ({@code Emote_*} clips). Their ids go over the wire; 0 is
 * none.
 *
 * <p>The first eight are everyone's. The rest are unlocked at the prize
 * counter ({@link #unlock}: an id of {@code tokens/Unlockables}), the voice
 * lines among them saying something as they play ({@link #voice}); the host
 * plays one only for a player who owns it. Petting and feeding a pet are
 * played by the game itself, not picked from the wheel.
 */
public enum Emote {
    WAVE(1, "Wave", "emote_wave", 2.2, null, null),
    LAUGH(2, "Laugh", "emote_laugh", 1.6, null, null),
    CHEER(3, "Cheer", "emote_cheer", 2.0, null, null),
    SURPRISE(4, "Surprise", "emote_surprise", 1.2, null, null),
    SAD(5, "Cry", "emote_cry", 2.0, null, null),
    ANGRY(6, "Anger", "emote_angry", 1.6, null, null),
    DANCE(7, "Dance", "emote_dance", 4.0, null, null),
    TALK(8, "Talk", "talk", 4.0, null, null),
    FINGER_GUN(9, "Finger gun", "emote_fingergun", 2.2, "emote_fingergun", null),
    BALLET(10, "Ballet", "emote_ballet", 4.0, "emote_ballet", null),
    DAP(11, "Dap", "emote_dap", 2.4, "emote_dap", null),
    BRUH(12, "\"Bruh\"", "emote_bruh", 2.0, "voice_bruh", "voice_bruh"),
    TACO_BELL(13, "\"Taco Bell\"", "emote_tacobell", 2.0, "voice_tacobell", "voice_tacobell"),
    SIX_SEVEN(14, "\"Six Seven\"", "emote_sixseven", 2.2, "voice_sixseven", "voice_sixseven"),
    PET(15, "Pet", "emote_pet", 2.6, null, null),
    FEED(16, "Feed", "emote_feed", 2.4, null, null);

    public final int id;
    public final String label;
    /** The animation clip it plays (a model without it plays {@code talk} for a voice line, else nothing). */
    public final String clip;
    /** How long it plays before the player stands at rest again, seconds. */
    public final double seconds;
    /** What must be unlocked to play it ({@code tokens/Unlockables}), or null: everyone's. */
    public final String unlock;
    /** The voice it says as it starts (a sound of the player's body: {@code player/<body>/<voice>}), or null. */
    public final String voice;

    Emote(int id, String label, String clip, double seconds, String unlock, String voice) {
        this.id = id;
        this.label = label;
        this.clip = clip;
        this.seconds = seconds;
        this.unlock = unlock;
        this.voice = voice;
    }

    /** The emote with {@code id}, or null. */
    public static Emote of(int id) {
        for (Emote e : values()) if (e.id == id) return e;
        return null;
    }

    /** Whether a player picks it (the wheel, the keys); petting and feeding the game plays itself. */
    public boolean picked() {
        return this != PET && this != FEED;
    }

    /** The emotes everyone has, in order. */
    public static List<Emote> basic() {
        List<Emote> out = new ArrayList<>();
        for (Emote e : values()) if (e.unlock == null && e.picked()) out.add(e);
        return out;
    }
}
