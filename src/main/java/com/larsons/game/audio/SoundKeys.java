package com.larsons.game.audio;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Every sound the arcade makes, and the file a {@link SoundPack} expects for
 * it: the interface's clicks, the players' footsteps, jumps, landings and
 * emotes, the air hockey table's puck and goals, the claw machine, the
 * pinball tables, and the songs.
 *
 * <pre>
 *   ui/click                        -&gt; ui/click.mp3
 *   air_hockey/goal                 -&gt; air_hockey/goal.mp3
 *   claw_machine/grab               -&gt; claw_machine/grab.mp3
 *   pinball/bumper                  -&gt; pinball/bumper.mp3
 *   player/feminine/footstep_stone  -&gt; player/feminine/footstep_stone.mp3, else player/footstep_stone.mp3
 *   player/masculine/emote_laugh    -&gt; player/masculine/emote_laugh.mp3, else player/emote_laugh.mp3
 *   music/copper_hearts             -&gt; music/copper_hearts.mp3  (a song)
 * </pre>
 *
 * <p>Keys fall back from the specific to the general ({@link #chain}):
 * {@code player/masculine/land} is {@code player/masculine/land.mp3} if
 * there is one, else {@code player/land.mp3} - one file for both bodies'
 * landings, until a body is given its own. A footstep falls back to any
 * footstep ({@code player/footstep}).
 *
 * <p>Every sound belongs to a {@link SoundCategory} ({@link #categoryOf}),
 * whose volume is set in Settings &gt; Sound. This is the arcade's part of
 * Larson's Game's catalogue; the whole of it (weapons, creatures, chests,
 * the weather ...) is kept with the rest of that game in
 * {@code larsons unfinished game/}.
 */
public final class SoundKeys {

    // Folder names inside the pack, one per family of sounds.
    public static final String PLAYER = "player";
    public static final String UI = "ui";
    public static final String MUSIC = "music";
    /** The air hockey table ({@code hockey/AirHockey}): its puck and its goals. */
    public static final String AIR_HOCKEY = "air_hockey";
    public static final String CLAW_MACHINE = "claw_machine";
    /** The pinball tables ({@code pinball/Pinball}): the flippers, the bumpers, the ball, the tunes. */
    public static final String PINBALL = "pinball";
    /** The looter-shooter's ({@code mp/ShooterScreen}). */
    public static final String SHOOTER = "looter_shooter";
    /**
     * The jukebox's songs: any MP3 put in this folder (or in folders inside
     * it, or straight into the pack's own folder) is a song on the lobby's
     * jukebox, called by its file's name ({@code net/Jukebox}). Not a folder of
     * sound keys, so not one of {@link #folders()}.
     */
    public static final String JUKEBOX = "jukebox";
    /** Where a key from an unrecognised namespace lands. */
    public static final String OTHER = "other";

    /** The bodies a player can be drawn as - each has a folder of its own for its sounds. */
    public static final List<String> BODIES = List.of("feminine", "masculine");
    /** The body a player without one sounds as. */
    public static final String DEFAULT_BODY = "feminine";

    /**
     * A body's moving about ({@code mp/Crowd}): a step on the arcade's floor, a jump leaving the ground,
     * landing - and a step in clown shoes, which honk instead.
     */
    public static final List<String> MOVEMENT_SOUNDS = List.of("footstep_stone", "jump", "land", "footstep_clown");

    /**
     * A body's voice: the emotes that say something as they start, and the voice lines unlocked at the
     * prize counter ({@code mp/Crowd}).
     */
    public static final List<String> VOICE_SOUNDS = List.of("emote_laugh", "emote_cry", "emote_surprise",
            "emote_angry", "voice_bruh", "voice_tacobell", "voice_sixseven");

    /**
     * The air hockey table, heard from where it is ({@code mp/HockeyView}): the puck hit by a mallet, the
     * puck off a rail or a goal's post, and a goal - the puck down the chute and the score board's chime.
     */
    public static final List<String> AIR_HOCKEY_SOUNDS = List.of("hit", "rail", "goal");

    /**
     * The claw machine, heard from where it is ({@code mp/CraneView}): a play paid for, the carriage moved by
     * the joystick, the claw dropped (opening, going down), closing, going up, letting go over the chute, a
     * plush won (and a big one: the alien, the golden bear), a plush slipping from the claw, and the last
     * seconds to aim ticking away.
     */
    public static final List<String> CLAW_MACHINE_SOUNDS = List.of("start", "move", "drop", "grab", "lift",
            "release", "win", "golden", "slip", "tick");

    /**
     * The pinball tables, heard from where they are ({@code mp/PinballView}): a flipper, a slingshot, a pop
     * bumper, a drop target knocked down and a standup hit, a lane rolled through, the saucer taking a ball and
     * kicking it out, the ball down the drain, the plunger's launch, the bank of drop targets all down, something
     * lit, a ball locked, multiball, the jackpot, the extra ball, the ball saved, the skill shot, a nudge, the tilt's
     * warning and the tilt, a game started, a ball over and its bonus counted, and the game over.
     */
    public static final List<String> PINBALL_SOUNDS = List.of("flipper", "sling", "bumper", "target", "standup",
            "lane", "saucer", "kick", "drain", "launch", "bank", "lit", "lock", "multiball", "jackpot", "extra_ball",
            "saved", "skill_shot", "nudge", "warning", "tilt", "start", "ball_over", "bonus", "game_over");

    /**
     * The looter-shooter, what is in the room heard from where it is ({@code mp/ShooterCast}): its two kinds of guns, a
     * reload begun and done, a trigger pulled in vain, a shove, and what a player does and has done to them - a dash, a
     * slide, pulling oneself up, another gun in hand, a shot that hits, one in the head, a monster down, being hit; a monster
     * that comes up, a zombie and a ghost about to strike or throw; a gun and coins taken; more monsters, the room cleared, its
     * doors and the shrine rising, the last seconds before a door and the way through it; oneself and a friend down, somebody
     * up again, and the end of a run.
     */
    public static final List<String> SHOOTER_SOUNDS = List.of("pistol", "shotgun", "reload", "loaded", "empty", "shove", "dash",
            "slide", "climb", "change", "hit", "hit_head", "down", "hurt", "rise", "zombie", "ghost", "take", "coins", "ammo", "wave",
            "clear", "door", "shrine", "tick", "go", "fall", "friend_down", "up", "over");

    /**
     * The interface: a button clicked, the keyboard's or the controller's
     * focus moved, backing out, pausing and resuming, something put on in
     * the wardrobe, a screenshot, a choice made, a colour picked, the
     * wardrobe's changes undone, tokens or tickets won, a panel opened and
     * closed, another tab, someone else's chat, and stepping into a lobby.
     */
    public static final List<String> UI_SOUNDS = List.of("click", "hover", "back", "pause", "resume", "wear",
            "screenshot", "select", "brush", "undo", "shop_sell", "open", "close", "tab", "talk", "round_start");

    /**
     * One catalogue row: what it belongs to, the pack folder its file goes
     * in, the sound key, the file to name the audio (relative to the pack, no
     * extension), what it is called, the state the key is for, and whether
     * it is one of the shared sounds ({@code listed}; the rest are one body's
     * own, found by file name in {@code SOUND_KEYS.txt}).
     */
    public record Entry(SoundCategory category, String folder, String key, String file,
                        String name, String state, boolean listed) {

        /** Whether it loops for as long as what started it lasts ({@link #isLooping}). */
        public boolean looping() { return isLooping(key); }
    }

    private SoundKeys() {}

    /** Every pack folder, in the order the key list documents them. */
    public static List<String> folders() {
        List<String> out = new ArrayList<>();
        out.add(PLAYER);
        for (String body : BODIES) out.add(PLAYER + "/" + body);
        out.add(UI);
        out.add(MUSIC);
        out.add(AIR_HOCKEY);
        out.add(CLAW_MACHINE);
        out.add(PINBALL);
        out.add(SHOOTER);
        return out;
    }

    // --- resolution -------------------------------------------------------------------

    /**
     * The keys {@code key} is heard as, most specific first: itself, then
     * what it falls back to - a body's sound before the shared one ({@code
     * player/feminine/land}, then {@code player/land}), and a footstep on
     * one surface before any footstep:
     *
     * <pre>
     *   player/feminine/footstep_stone, player/footstep_stone,
     *   player/feminine/footstep, player/footstep
     * </pre>
     */
    public static List<String> chain(String key) {
        if (key == null || key.isBlank()) return List.of();
        String[] parts = key.split("/");
        List<String> out = new ArrayList<>();
        if (parts.length == 3 && parts[0].equals("player")) {
            String body = parts[1], state = parts[2];
            out.add(key);
            out.add("player/" + state);
            if (state.startsWith("footstep_")) {
                out.add("player/" + body + "/footstep");
                out.add("player/footstep");
            }
            return out;
        }
        out.add(key);
        if (parts.length >= 3 && family(parts[0]) != null) out.add(parts[0] + "/" + parts[parts.length - 1]);
        return out;
    }

    /**
     * The relative pack paths (no extension) a sound key accepts, most
     * specific first: one file for each key of its {@link #chain}.
     */
    public static List<String> paths(String key) {
        List<String> out = new ArrayList<>();
        for (String k : chain(key)) out.add(file(k));
        if (out.isEmpty() && key != null && !key.isBlank()) out.add(file(key));
        return out;
    }

    /** The one file (relative to the pack, no extension) that is {@code key}'s own, fallbacks aside. */
    public static String file(String key) {
        String[] parts = key.split("/");
        String family = family(parts[0]);
        if (family == null || parts.length < 2) return OTHER + "/" + key.replace('/', '_');
        if (parts.length >= 3) {
            return family + "/" + join(parts, 1, parts.length - 1, "/") + "/" + parts[parts.length - 1];
        }
        return family + "/" + parts[1];
    }

    /** The pack folder of a key's first segment, or null for an unknown one. */
    private static String family(String first) {
        return switch (first) {
            case "player" -> PLAYER;
            case "ui" -> UI;
            case "music" -> MUSIC;
            case "air_hockey" -> AIR_HOCKEY;
            case "claw_machine" -> CLAW_MACHINE;
            case "pinball" -> PINBALL;
            case "looter_shooter" -> SHOOTER;
            default -> null;
        };
    }

    /** The file a creator should drop in for {@code key} (the preferred path), e.g. {@code player/feminine/land.mp3}. */
    public static String preferredFile(String key) {
        List<String> paths = paths(key);
        return paths.isEmpty() ? "" : paths.get(0) + ".mp3";
    }

    // --- categories -------------------------------------------------------------------

    /** The category {@code key} belongs to: a body's emote its voice, its other sounds movement. */
    public static SoundCategory categoryOf(String key) {
        if (key == null || key.isBlank()) return SoundCategory.INTERFACE;
        String[] parts = key.split("/");
        String last = parts[parts.length - 1];
        return switch (parts[0]) {
            case "player" -> last.startsWith("emote_") || last.startsWith("voice_") ? SoundCategory.VOICES
                    : SoundCategory.MOVEMENT;
            case "ui" -> SoundCategory.INTERFACE;
            case "music" -> SoundCategory.MUSIC;
            default -> SoundCategory.WORLD;
        };
    }

    // --- the catalogue ----------------------------------------------------------------

    /**
     * The whole catalogue: the shared sounds and each body's voice, then
     * every body's own movement - ordered the way the key list documents it.
     */
    public static List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        for (String s : MOVEMENT_SOUNDS) out.add(row(SoundCategory.MOVEMENT, "player/" + s, playerName(s), s));
        for (String body : BODIES) {
            String who = Character.toUpperCase(body.charAt(0)) + body.substring(1) + ": ";
            for (String s : VOICE_SOUNDS) out.add(row(SoundCategory.VOICES, player(body, s), who + playerName(s), s));
        }
        for (Songs.Song song : Songs.ALL) out.add(row(SoundCategory.MUSIC, song.key(), song.label(), song.id()));
        for (String s : UI_SOUNDS) out.add(row(SoundCategory.INTERFACE, ui(s), uiName(s), s));
        for (String s : AIR_HOCKEY_SOUNDS) out.add(row(SoundCategory.WORLD, airHockey(s), airHockeyName(s), s));
        for (String s : CLAW_MACHINE_SOUNDS) out.add(row(SoundCategory.WORLD, clawMachine(s), clawMachineName(s), s));
        for (String s : PINBALL_SOUNDS) out.add(row(SoundCategory.WORLD, pinball(s), pinballName(s), s));
        for (String s : SHOOTER_SOUNDS) out.add(row(SoundCategory.WORLD, shooter(s), shooterName(s), s));
        // each body's own movement (each body's voice is listed above)
        for (String body : BODIES) {
            for (String s : MOVEMENT_SOUNDS) {
                out.add(own(player(body, s), body + " " + playerName(s).toLowerCase(), s));
            }
        }
        Set<String> seen = new HashSet<>();
        out.removeIf(e -> !seen.add(e.key()));
        return out;
    }

    private static Entry row(SoundCategory c, String key, String name, String state) {
        String file = file(key);
        return new Entry(c, file.substring(0, file.lastIndexOf('/')), key, file, name, state, true);
    }

    private static Entry own(String key, String name, String state) {
        String file = file(key);
        return new Entry(categoryOf(key), file.substring(0, file.lastIndexOf('/')), key, file, name, state, false);
    }

    private static String playerName(String s) {
        return switch (s) {
            case "footstep_stone" -> "Footstep";
            case "jump" -> "Jump";
            case "land" -> "Landing";
            case "footstep_clown" -> "Footstep in clown shoes (a honk)";
            case "voice_bruh" -> "\"Bruh\"";
            case "voice_tacobell" -> "\"Taco Bell\"";
            case "voice_sixseven" -> "\"Six Seven\"";
            case "emote_laugh" -> "laugh";
            case "emote_cry" -> "cry";
            case "emote_surprise" -> "surprise";
            case "emote_angry" -> "angry";
            default -> s;
        };
    }

    private static String uiName(String s) {
        return switch (s) {
            case "click" -> "Button clicked";
            case "hover" -> "Menu: moving between items";
            case "back" -> "Backing out of a page";
            case "pause" -> "Pausing";
            case "resume" -> "Back to the game";
            case "wear" -> "Wardrobe: something put on";
            case "screenshot" -> "Screenshot";
            case "select" -> "A choice made: sitting down, getting ready, signing in";
            case "brush" -> "Wardrobe: a colour picked";
            case "undo" -> "Wardrobe: changes undone";
            case "shop_sell" -> "Tokens or tickets won";
            case "open" -> "A panel opened";
            case "close" -> "A panel closed";
            case "tab" -> "Menu: another tab";
            case "talk" -> "Chat: someone else says something";
            case "round_start" -> "Into a lobby, or a lobby opened";
            default -> s;
        };
    }

    private static String airHockeyName(String s) {
        return switch (s) {
            case "hit" -> "Air hockey: the puck hit by a mallet";
            case "rail" -> "Air hockey: the puck off a rail";
            case "goal" -> "Air hockey: a goal (down the chute, the board's chime)";
            default -> s;
        };
    }

    private static String clawMachineName(String s) {
        return switch (s) {
            case "start" -> "Claw machine: a play paid for (the coin, the tune)";
            case "move" -> "Claw machine: the carriage moved by the joystick (a short whirr)";
            case "drop" -> "Claw machine: the claw dropped, opening and going down";
            case "grab" -> "Claw machine: the claw closing";
            case "lift" -> "Claw machine: the claw going up";
            case "release" -> "Claw machine: the claw letting go over the chute";
            case "win" -> "Claw machine: a plush won (down the chute)";
            case "golden" -> "Claw machine: a big prize won (the alien, the golden bear)";
            case "slip" -> "Claw machine: a plush slipping from the claw";
            case "tick" -> "Claw machine: the last seconds to aim";
            default -> s;
        };
    }

    private static String pinballName(String s) {
        return switch (s) {
            case "flipper" -> "Pinball: a flipper flipped";
            case "sling" -> "Pinball: a slingshot kicking the ball";
            case "bumper" -> "Pinball: a pop bumper hit";
            case "target" -> "Pinball: a drop target knocked down";
            case "standup" -> "Pinball: a standup target hit";
            case "lane" -> "Pinball: a lane rolled through";
            case "saucer" -> "Pinball: the saucer taking the ball";
            case "kick" -> "Pinball: the saucer kicking the ball out";
            case "drain" -> "Pinball: the ball down the drain";
            case "launch" -> "Pinball: the plunger launching the ball";
            case "bank" -> "Pinball: all three drop targets down";
            case "lit" -> "Pinball: something lit (the lock, the extra ball, the multiplier)";
            case "lock" -> "Pinball: a ball locked";
            case "multiball" -> "Pinball: multiball";
            case "jackpot" -> "Pinball: the jackpot";
            case "extra_ball" -> "Pinball: an extra ball (and shoot again)";
            case "saved" -> "Pinball: the ball saved";
            case "skill_shot" -> "Pinball: the skill shot";
            case "nudge" -> "Pinball: the table nudged";
            case "warning" -> "Pinball: the tilt's warning";
            case "tilt" -> "Pinball: tilt";
            case "start" -> "Pinball: a game started (the coin, the tune)";
            case "ball_over" -> "Pinball: a ball over";
            case "bonus" -> "Pinball: the bonus counted (each step of it)";
            case "game_over" -> "Pinball: the game over";
            default -> s;
        };
    }

    private static String shooterName(String s) {
        return switch (s) {
            case "pistol" -> "Looter-shooter: a pistol fired";
            case "shotgun" -> "Looter-shooter: a shotgun fired";
            case "reload" -> "Looter-shooter: a reload begun";
            case "loaded" -> "Looter-shooter: a reload done";
            case "empty" -> "Looter-shooter: no ammo left";
            case "shove" -> "Looter-shooter: a shove";
            case "dash" -> "Looter-shooter: a dash in the air";
            case "slide" -> "Looter-shooter: a slide";
            case "climb" -> "Looter-shooter: pulling yourself up";
            case "change" -> "Looter-shooter: another gun taken in hand";
            case "hit" -> "Looter-shooter: your shot hits";
            case "hit_head" -> "Looter-shooter: your shot hits a head";
            case "down" -> "Looter-shooter: a monster falls to your shot";
            case "hurt" -> "Looter-shooter: you are hit";
            case "rise" -> "Looter-shooter: a monster comes up out of the ground";
            case "zombie" -> "Looter-shooter: a zombie about to strike";
            case "ghost" -> "Looter-shooter: a ghost about to throw";
            case "take" -> "Looter-shooter: a gun picked up";
            case "coins" -> "Looter-shooter: ammo and coins";
            case "ammo" -> "Looter-shooter: a box of ammo opened";
            case "wave" -> "Looter-shooter: more monsters are coming";
            case "clear" -> "Looter-shooter: a room is cleared";
            case "door" -> "Looter-shooter: a door rises";
            case "shrine" -> "Looter-shooter: the shrine rises";
            case "tick" -> "Looter-shooter: a second before a door takes you along";
            case "go" -> "Looter-shooter: through the door";
            case "fall" -> "Looter-shooter: you are down";
            case "friend_down" -> "Looter-shooter: a friend is down";
            case "up" -> "Looter-shooter: somebody is up again";
            case "over" -> "Looter-shooter: the run is over";
            default -> s;
        };
    }

    // --- key builders (so callers never hand-splice strings) --------------------

    /** A body's sound, e.g. {@code player/feminine/land}; {@code body} is the look's body, or null for the default. */
    public static String player(String body, String sound) {
        return "player/" + bodyOf(body) + "/" + sound;
    }

    /** The body {@code body} sounds as: one of {@link #BODIES} (a style of it, {@code masculine_lh}, is that body), or the default. */
    public static String bodyOf(String body) {
        if (body == null || body.isBlank()) return DEFAULT_BODY;
        String b = body.trim();
        for (String known : BODIES) if (b.equals(known) || b.startsWith(known + "_")) return known;
        return b;
    }

    public static String ui(String name) {
        return "ui/" + name;
    }

    /** One of the air hockey table's sounds ({@link #AIR_HOCKEY_SOUNDS}), e.g. {@code air_hockey/goal}. */
    public static String airHockey(String name) {
        return AIR_HOCKEY + "/" + name;
    }

    /** One of the claw machine's sounds ({@link #CLAW_MACHINE_SOUNDS}), e.g. {@code claw_machine/grab}. */
    public static String clawMachine(String name) {
        return CLAW_MACHINE + "/" + name;
    }

    /** One of the pinball tables' sounds ({@link #PINBALL_SOUNDS}), e.g. {@code pinball/bumper}. */
    public static String pinball(String name) {
        return PINBALL + "/" + name;
    }

    /** One of the looter-shooter's sounds ({@link #SHOOTER_SOUNDS}), e.g. {@code looter_shooter/shove}. */
    public static String shooter(String name) {
        return SHOOTER + "/" + name;
    }

    /** A song ({@link Songs}), e.g. {@code music/copper_hearts}. */
    public static String music(String name) {
        return "music/" + name;
    }

    /** Whether a key names a sound that plays for as long as it is held rather than once: a song. */
    public static boolean isLooping(String key) {
        if (key == null) return false;
        return key.split("/")[0].equals("music");
    }

    /** Join key segments {@code [from, to)} with {@code sep}. */
    private static String join(String[] parts, int from, int to, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < Math.min(to, parts.length); i++) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(parts[i]);
        }
        return sb.toString();
    }
}
