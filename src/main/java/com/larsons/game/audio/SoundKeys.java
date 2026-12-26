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
     * The looter-shooter, what is in a room heard from where it is ({@code mp/ShooterEars}). Its seven guns: a shot of each, a rocket
     * on its way, the pump and the bolt drawn and pushed home, what they throw out, what is taken out of them and put in, a trigger
     * pulled in vain, another one in hand, and each kind of ammo as it is turned to; what a shot goes into, wall or monster, and that it
     * has hit. Fire, ice and lightning: beside a shot, where they strike, and on whom they take hold: one that catches fire and burns,
     * freezes, thaws, falls to pieces; an overshield struck and broken. What goes off, plain and with each kind of ammo; a grenade's
     * pin, its throw, its bounces and its fuse; what one carries as it is picked up and used, a gun that a monster leaves behind, what
     * is bought and what is sent home. What a player does and has done to them: steps on stone,
     * earth, wood and in water, jumping and landing, a dash, a slide, pulling oneself up, a shove, being hit, one's heart when
     * there is little of one left, oneself and a friend down, somebody up again. The dead: how they come up out of earth, stone or
     * mist, how they groan and whisper on their way, strike or throw, are hit, die and fall; a ghost's fire in the air and as it
     * breaks; and for each other kind its own voice, its step, what it strikes with, its end and what falls off it. The room:
     * its air, its fires, what stirs in it far off, graves and doors of all kinds opening, what comes through an open one, the
     * shrine as it rises and as it stands. What is found in it. And how a run goes: more monsters, the room cleared, the last
     * seconds before a door and the way through it, the end.
     */
    public static final List<String> SHOOTER_SOUNDS = List.of("pistol", "smg", "machine_gun", "lmg", "shotgun", "sniper", "rocket", "rocket_flies",
            "pump", "pump_shut", "bolt_back", "bolt_shut", "case", "shell", "reload", "fills", "loaded", "shell_in", "magazine_out", "magazine_in",
            "box_in", "belt", "rocket_in", "empty", "change", "load_kinetic", "load_fire", "load_ice", "load_electric", "fire_shot", "ice_shot",
            "electric_shot", "hit_fire", "hit_ice", "hit_electric", "catches", "burning", "freezes", "thaws", "shatters", "ice", "shield_hit",
            "shield_breaks", "blast", "blast_kinetic", "blast_fire", "blast_ice", "blast_electric", "pin", "throws", "bounce", "fuse", "pick",
            "powers", "heals", "shields", "find", "buys", "sends", "into_stone", "into_wood", "into_iron", "into_earth", "struck_rags", "torn", "hit",
            "hit_head", "down", "step_stone", "step_earth", "step_wood", "step_water", "jump", "land", "dash", "slide", "climb", "shove",
            "hurt", "heart", "fall", "friend_down", "up", "digs", "slab", "rise", "appears", "drags", "groan", "zombie", "grunt",
            "zombie_dies", "body", "whisper", "ghost", "ghost_dies", "cold_fire", "cold_hit", "air_tomb", "air_catacomb", "air_chapel",
            "air_cistern", "air_yard", "air_ruins", "air_swamp", "air_rain", "far_tomb", "far_catacomb", "far_chapel", "far_cistern",
            "far_yard", "far_swamp", "far_rain", "fire", "thud", "gate", "creaks", "door", "beyond", "shrine", "shrine_hums", "lid", "ammo", "take", "coins",
            "wave", "clear", "tick", "go", "over",
            // each kind of monster beyond the first two, and the three bosses
            "crawler", "crawler_leaps", "crawler_dies", "scrabbles", "mummy", "mummy_strikes", "mummy_dies", "treads", "growls", "barks", "snaps",
            "yelps", "hound_dies", "paws", "chain", "gurgles", "swells", "splits", "giant", "giant_strikes", "giant_grunts", "giant_dies", "swings",
            "shovel", "lantern", "topples", "teeth", "rifle", "stabs", "bones", "bones_fall", "iron_falls", "guard", "guard_shouts", "guard_dies",
            "armor", "armor_falls", "spectre", "spectre_throws", "spectre_dies", "crown", "wraith", "wraith_cries", "drinks", "wraith_dies", "weeps",
            "draws_breath", "screams", "banshee_dies", "reaper", "reaper_roars", "scythe", "scythe_bites", "reaper_sinks", "reaper_rises",
            "reaper_throws", "reaper_dies", "hooves", "snorts", "beast_roars", "jaws", "ribs", "crashes", "stamps", "beast_moans", "breaks_ground",
            "beast_dies", "great_heart", "iron_foot", "bell", "whistle", "winds_up", "great_gun", "drill", "drill_bites", "vents", "iron_doors",
            "seethes", "iron_rain", "engine");

    /** Those of {@link #SHOOTER_SOUNDS} that go on as long as what they are the sound of is there. */
    public static final List<String> SHOOTER_HELD = List.of("rocket_flies", "burning", "cold_fire", "air_tomb", "air_catacomb", "air_chapel", "air_cistern", "air_yard",
            "air_ruins", "air_swamp", "air_rain", "fire", "beyond", "shrine_hums", "drinks", "drill", "engine");

    /**
     * What the names of the looter-shooter's music begin with ({@link Score}): {@code score_stone_drums} is a layer of one of its
     * pieces, {@code score_clear} one of those that are played once - a room is cleared, a boss comes, one has fallen, a run is over.
     */
    public static final String SCORE = "score_";
    public static final List<String> SCORE_ONCE = List.of(SCORE + "clear", SCORE + "comes", SCORE + "fallen", SCORE + "over");

    /** Whether the file {@code name} is a layer of one of its pieces: one of those that are decoded while they are played. */
    static boolean layer(String name) {
        return name.startsWith(SCORE) && SCORE_ONCE.stream().noneMatch(s -> name.startsWith(s + "."));
    }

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
            case SHOOTER -> last.startsWith(SCORE) ? SoundCategory.MUSIC : SoundCategory.WORLD;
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
        for (Score.Piece p : Score.Piece.values()) {
            for (String l : p.layers) out.add(row(SoundCategory.MUSIC, p.key(l), scoreName(p, l), SCORE + p.label + "_" + l));
        }
        for (String s : SCORE_ONCE) out.add(row(SoundCategory.MUSIC, shooter(s), shooterName(s), s));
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

    private static String scoreName(Score.Piece piece, String layer) {
        return "Stay Buried music, " + switch (piece) {
            case GATE -> "the gatehouse";
            case STONE -> "crypts and catacombs";
            case WATER -> "chapels and flooded tombs";
            case SKY -> "graveyards and ruins";
            case SWAMP -> "the swamp";
            case REAPER -> "the Pale Reaper";
            case BEAST -> "the Barrow Beast";
            case SEXTON -> "the Iron Sexton";
        } + ": " + switch (layer) {
            case "bed", "main" -> "what always plays";
            case "quiet" -> "the tune while it is quiet";
            case "pulse" -> "the beat";
            case "brass" -> "the brass and the choir";
            case "rage" -> "once it is hurt";
            case "last" -> "its last quarter";
            default -> "the " + layer;
        };
    }

    private static String shooterName(String s) {
        return switch (s) {
            case "pistol" -> "Stay Buried: a pistol fired";
            case "smg" -> "Stay Buried: a submachine gun fired";
            case "machine_gun" -> "Stay Buried: a machine gun fired";
            case "lmg" -> "Stay Buried: a light machine gun fired";
            case "shotgun" -> "Stay Buried: a shotgun fired";
            case "sniper" -> "Stay Buried: a sniper rifle fired";
            case "rocket" -> "Stay Buried: a rocket fired";
            case "rocket_flies" -> "Stay Buried: a rocket flies past";
            case "bolt_back" -> "Stay Buried: a gun's bolt drawn back";
            case "bolt_shut" -> "Stay Buried: a gun's bolt goes home";
            case "magazine_out" -> "Stay Buried: a magazine taken out";
            case "magazine_in" -> "Stay Buried: a magazine pushed in";
            case "box_in" -> "Stay Buried: a light machine gun's box pushed in";
            case "belt" -> "Stay Buried: a light machine gun's belt laid in";
            case "rocket_in" -> "Stay Buried: a rocket pushed into its launcher";
            case "load_kinetic" -> "Stay Buried: changing to kinetic ammo";
            case "load_fire" -> "Stay Buried: changing to fire ammo";
            case "load_ice" -> "Stay Buried: changing to ice ammo";
            case "load_electric" -> "Stay Buried: changing to electric ammo";
            case "fire_shot" -> "Stay Buried: beside a shot of fire";
            case "ice_shot" -> "Stay Buried: beside a shot of ice";
            case "electric_shot" -> "Stay Buried: beside a shot of electricity";
            case "hit_fire" -> "Stay Buried: fire strikes";
            case "hit_ice" -> "Stay Buried: ice strikes";
            case "hit_electric" -> "Stay Buried: electricity strikes";
            case "catches" -> "Stay Buried: a monster catches fire";
            case "burning" -> "Stay Buried: a monster burns";
            case "freezes" -> "Stay Buried: a monster freezes";
            case "thaws" -> "Stay Buried: a frozen monster thaws";
            case "shatters" -> "Stay Buried: a frozen monster falls to pieces";
            case "ice" -> "Stay Buried: a lump of ice falls to the ground";
            case "shield_hit" -> "Stay Buried: an overshield is struck";
            case "shield_breaks" -> "Stay Buried: an overshield breaks";
            case "blast" -> "Stay Buried: a grenade goes off";
            case "blast_kinetic" -> "Stay Buried: a kinetic grenade or rocket goes off";
            case "blast_fire" -> "Stay Buried: a fire grenade or rocket goes off";
            case "blast_ice" -> "Stay Buried: an ice grenade or rocket goes off";
            case "blast_electric" -> "Stay Buried: an electric grenade or rocket goes off";
            case "pin" -> "Stay Buried: a grenade's pin drawn";
            case "throws" -> "Stay Buried: a grenade thrown";
            case "bounce" -> "Stay Buried: a grenade bounces";
            case "fuse" -> "Stay Buried: a grenade about to go off";
            case "pick" -> "Stay Buried: an item picked up";
            case "powers" -> "Stay Buried: a powerup used";
            case "heals" -> "Stay Buried: health used";
            case "shields" -> "Stay Buried: a shield used";
            case "find" -> "Stay Buried: a gun is left behind";
            case "buys" -> "Stay Buried: something bought";
            case "sends" -> "Stay Buried: something sent home";
            case "pump" -> "Stay Buried: a shotgun's pump drawn back";
            case "pump_shut" -> "Stay Buried: a shotgun's pump pushed home";
            case "case" -> "Stay Buried: a pistol's case falls to the ground";
            case "shell" -> "Stay Buried: a shotgun's shell falls to the ground";
            case "reload" -> "Stay Buried: a pistol's empty glass falls out";
            case "fills" -> "Stay Buried: a full glass goes into a pistol";
            case "loaded" -> "Stay Buried: a pistol's bolt goes home";
            case "shell_in" -> "Stay Buried: a shell pushed into a shotgun";
            case "empty" -> "Stay Buried: no ammo left";
            case "change" -> "Stay Buried: another gun taken in hand";
            case "into_stone" -> "Stay Buried: a shot goes into stone";
            case "into_wood" -> "Stay Buried: a shot goes into wood";
            case "into_iron" -> "Stay Buried: a shot meets iron";
            case "into_earth" -> "Stay Buried: a shot goes into earth";
            case "struck_rags" -> "Stay Buried: a shot goes into a zombie";
            case "torn" -> "Stay Buried: a shot goes through a ghost";
            case "hit" -> "Stay Buried: your shot hits";
            case "hit_head" -> "Stay Buried: your shot hits a head";
            case "down" -> "Stay Buried: a monster falls to your shot";
            case "step_stone" -> "Stay Buried: a step on stone";
            case "step_earth" -> "Stay Buried: a step on earth";
            case "step_wood" -> "Stay Buried: a step on wood";
            case "step_water" -> "Stay Buried: a step in water";
            case "jump" -> "Stay Buried: a jump";
            case "land" -> "Stay Buried: landing";
            case "dash" -> "Stay Buried: a dash in the air";
            case "slide" -> "Stay Buried: a slide";
            case "climb" -> "Stay Buried: pulling yourself up";
            case "shove" -> "Stay Buried: a shove";
            case "hurt" -> "Stay Buried: you are hit";
            case "heart" -> "Stay Buried: your heart, when little is left of you";
            case "fall" -> "Stay Buried: you are down";
            case "friend_down" -> "Stay Buried: a friend is down";
            case "up" -> "Stay Buried: somebody is up again";
            case "digs" -> "Stay Buried: one of the dead digs itself out";
            case "slab" -> "Stay Buried: a grave's slab pushed up";
            case "rise" -> "Stay Buried: a monster comes up through the floor";
            case "appears" -> "Stay Buried: a ghost comes out of the mist";
            case "drags" -> "Stay Buried: a zombie's step";
            case "groan" -> "Stay Buried: a zombie groans";
            case "zombie" -> "Stay Buried: a zombie about to strike";
            case "grunt" -> "Stay Buried: a zombie is hit";
            case "zombie_dies" -> "Stay Buried: a zombie's end";
            case "body" -> "Stay Buried: one of the dead falls to the ground";
            case "whisper" -> "Stay Buried: a ghost whispers";
            case "ghost" -> "Stay Buried: a ghost about to throw";
            case "ghost_dies" -> "Stay Buried: a ghost's end";
            case "cold_fire" -> "Stay Buried: a ghost's fire flies past";
            case "cold_hit" -> "Stay Buried: a ghost's fire breaks on something";
            case "air_tomb" -> "Stay Buried: the air of a tomb";
            case "air_catacomb" -> "Stay Buried: the air of a catacomb";
            case "air_chapel" -> "Stay Buried: the wind round a chapel";
            case "air_cistern" -> "Stay Buried: the water in a flooded tomb";
            case "air_yard" -> "Stay Buried: the wind over a graveyard";
            case "air_ruins" -> "Stay Buried: the wind in ruins";
            case "air_swamp" -> "Stay Buried: crickets and frogs in a swamp";
            case "air_rain" -> "Stay Buried: rain";
            case "far_tomb" -> "Stay Buried: something far off in a tomb";
            case "far_catacomb" -> "Stay Buried: something far off in a catacomb";
            case "far_chapel" -> "Stay Buried: something far off in a chapel";
            case "far_cistern" -> "Stay Buried: something far off in a flooded tomb";
            case "far_yard" -> "Stay Buried: something far off in a graveyard";
            case "far_swamp" -> "Stay Buried: something far off in a swamp";
            case "far_rain" -> "Stay Buried: thunder, far off";
            case "fire" -> "Stay Buried: an open fire";
            case "thud" -> "Stay Buried: something heavy falls shut";
            case "gate" -> "Stay Buried: a door's slab sinks into the floor";
            case "creaks" -> "Stay Buried: an iron gate swings open";
            case "door" -> "Stay Buried: a door rises";
            case "beyond" -> "Stay Buried: the draught through an open door";
            case "shrine" -> "Stay Buried: the shrine rises";
            case "shrine_hums" -> "Stay Buried: the shrine";
            case "lid" -> "Stay Buried: a box of ammo falls shut";
            case "ammo" -> "Stay Buried: a box of ammo opened";
            case "take" -> "Stay Buried: a gun picked up";
            case "coins" -> "Stay Buried: ammo and coins";
            case "wave" -> "Stay Buried: more monsters are coming";
            case "clear" -> "Stay Buried: a room is cleared";
            case "tick" -> "Stay Buried: a second before a door takes you along";
            case "go" -> "Stay Buried: through the door";
            case "over" -> "Stay Buried: the run is over";
            case "score_clear" -> "Stay Buried music: a room is cleared";
            case "score_comes" -> "Stay Buried music: a boss appears";
            case "score_fallen" -> "Stay Buried music: a boss has fallen";
            case "score_over" -> "Stay Buried music: the run is over";
            case "crawler" -> "Stay Buried: a crawler rattles on its way";
            case "crawler_leaps" -> "Stay Buried: a crawler about to leap";
            case "crawler_dies" -> "Stay Buried: a crawler's end";
            case "scrabbles" -> "Stay Buried: a crawler's hands on the ground";
            case "mummy" -> "Stay Buried: a mummy breathes";
            case "mummy_strikes" -> "Stay Buried: a mummy about to strike";
            case "mummy_dies" -> "Stay Buried: a mummy's end";
            case "treads" -> "Stay Buried: a heavy step of one of the dead";
            case "growls" -> "Stay Buried: a grave hound growls";
            case "barks" -> "Stay Buried: a grave hound about to leap";
            case "snaps" -> "Stay Buried: a grave hound snaps";
            case "yelps" -> "Stay Buried: a grave hound is hit";
            case "hound_dies" -> "Stay Buried: a grave hound's end";
            case "paws" -> "Stay Buried: a grave hound runs";
            case "chain" -> "Stay Buried: a grave hound's chain";
            case "gurgles" -> "Stay Buried: a bloated corpse gurgles";
            case "swells" -> "Stay Buried: a bloated corpse about to burst";
            case "splits" -> "Stay Buried: a bloated corpse bursts";
            case "giant" -> "Stay Buried: a gravedigger breathes";
            case "giant_strikes" -> "Stay Buried: a gravedigger about to strike";
            case "giant_grunts" -> "Stay Buried: a gravedigger is hit, or flings earth";
            case "giant_dies" -> "Stay Buried: a gravedigger's end";
            case "swings" -> "Stay Buried: a gravedigger's shovel comes through the air";
            case "shovel" -> "Stay Buried: a gravedigger's shovel goes into the ground";
            case "lantern" -> "Stay Buried: a gravedigger's lantern swings";
            case "topples" -> "Stay Buried: something as heavy as a horse falls down";
            case "teeth" -> "Stay Buried: a skeleton's teeth chatter";
            case "rifle" -> "Stay Buried: a skeleton's rifle fired";
            case "stabs" -> "Stay Buried: a skeleton about to stab";
            case "bones" -> "Stay Buried: a skeleton's step";
            case "bones_fall" -> "Stay Buried: a skeleton falls apart";
            case "iron_falls" -> "Stay Buried: a gun or a shovel falls to the ground";
            case "guard" -> "Stay Buried: a risen guard breathes in its helmet";
            case "guard_shouts" -> "Stay Buried: a risen guard about to fire";
            case "guard_dies" -> "Stay Buried: a risen guard's end";
            case "armor" -> "Stay Buried: a risen guard's step";
            case "armor_falls" -> "Stay Buried: a risen guard's armor falls to the ground";
            case "spectre" -> "Stay Buried: a spectre hums";
            case "spectre_throws" -> "Stay Buried: a spectre about to throw";
            case "spectre_dies" -> "Stay Buried: a spectre's end";
            case "crown" -> "Stay Buried: a spectre's crown falls and rolls away";
            case "wraith" -> "Stay Buried: a wraith whispers";
            case "wraith_cries" -> "Stay Buried: a wraith takes hold";
            case "drinks" -> "Stay Buried: a wraith drinks";
            case "wraith_dies" -> "Stay Buried: a wraith's end";
            case "weeps" -> "Stay Buried: a banshee weeps";
            case "draws_breath" -> "Stay Buried: a banshee about to scream";
            case "screams" -> "Stay Buried: a banshee screams";
            case "banshee_dies" -> "Stay Buried: a banshee's end";
            case "reaper" -> "Stay Buried: the Pale Reaper breathes";
            case "reaper_roars" -> "Stay Buried: the Pale Reaper roars";
            case "scythe" -> "Stay Buried: the Pale Reaper's scythe comes through the air";
            case "scythe_bites" -> "Stay Buried: the Pale Reaper's scythe goes into the ground";
            case "reaper_sinks" -> "Stay Buried: the Pale Reaper sinks into the ground";
            case "reaper_rises" -> "Stay Buried: the Pale Reaper rises";
            case "reaper_throws" -> "Stay Buried: the Pale Reaper about to throw";
            case "reaper_dies" -> "Stay Buried: the Pale Reaper's end";
            case "hooves" -> "Stay Buried: the Barrow Beast's step";
            case "snorts" -> "Stay Buried: the Barrow Beast snorts";
            case "beast_roars" -> "Stay Buried: the Barrow Beast roars";
            case "jaws" -> "Stay Buried: the Barrow Beast about to bite";
            case "ribs" -> "Stay Buried: the Barrow Beast's ribs clap";
            case "crashes" -> "Stay Buried: the Barrow Beast runs into a wall";
            case "stamps" -> "Stay Buried: a boss stamps";
            case "beast_moans" -> "Stay Buried: the Barrow Beast is dizzy";
            case "breaks_ground" -> "Stay Buried: a boss breaks out of the ground";
            case "beast_dies" -> "Stay Buried: the Barrow Beast's end";
            case "great_heart" -> "Stay Buried: the Barrow Beast's heart";
            case "iron_foot" -> "Stay Buried: the Iron Sexton's step";
            case "bell" -> "Stay Buried: the Iron Sexton's bell";
            case "whistle" -> "Stay Buried: the Iron Sexton's steam whistle";
            case "winds_up" -> "Stay Buried: the Iron Sexton's gun begins to turn";
            case "great_gun" -> "Stay Buried: the Iron Sexton's gun fired";
            case "drill" -> "Stay Buried: the Iron Sexton's drill";
            case "drill_bites" -> "Stay Buried: the Iron Sexton's drill goes into something";
            case "vents" -> "Stay Buried: the Iron Sexton lets off steam";
            case "iron_doors" -> "Stay Buried: the Iron Sexton's furnace falls shut";
            case "seethes" -> "Stay Buried: the Iron Sexton about to burst";
            case "iron_rain" -> "Stay Buried: what is left of the Iron Sexton comes down";
            case "engine" -> "Stay Buried: the Iron Sexton's engine";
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
        String[] parts = key.split("/");
        return parts[0].equals("music") || parts.length == 2 && parts[0].equals(SHOOTER)
                && (SHOOTER_HELD.contains(parts[1]) || parts[1].startsWith(SCORE) && !SCORE_ONCE.contains(parts[1]));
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
