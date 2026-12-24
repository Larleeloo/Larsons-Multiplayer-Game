package com.larsons.game.input;

import java.util.List;

import static org.lwjgl.glfw.GLFW.*;

/**
 * Everything the player does with a key or a button, by what it does rather
 * than what is pressed for it: the game asks {@link Input#pressed(Action)},
 * and {@link Bindings} says which keys, mouse buttons and gamepad inputs
 * that is - the defaults here, or the player's own (Pause, Controls).
 *
 * <p>The arcade (the multiplayer game) uses those in {@link #ARCADE}: some
 * shared with the 2D game's, some its own - an Xbox controller laid out as
 * a first-person game's is (A jump, B crouch, X use, Y the view, the
 * sticks to move and look, the d-pad for quick emotes). Its looter-shooter
 * has keys of its own ({@link #SHOOTER}), which may be the lobby's too: one
 * is never in both at once ({@link #meets}).
 */
public enum Action {

    // --- moving ---------------------------------------------------------------------
    MOVE_FORWARD("Walk forward", Group.MOVING, keys(GLFW_KEY_W), pads(Pad.LS_UP)),
    MOVE_BACK("Walk back", Group.MOVING, keys(GLFW_KEY_S), pads(Pad.LS_DOWN)),
    MOVE_LEFT("Walk left", Group.MOVING, keys(GLFW_KEY_A), pads(Pad.LS_LEFT)),
    MOVE_RIGHT("Walk right", Group.MOVING, keys(GLFW_KEY_D), pads(Pad.LS_RIGHT)),
    RUN("Run", Group.MOVING, keys(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_RIGHT_SHIFT), pads()),
    SPRINT("Sprint", Group.MOVING, keys(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_RIGHT_CONTROL), pads(Pad.LS)),
    CROUCH("Crouch / dive", Group.MOVING, keys(GLFW_KEY_C), pads(Pad.DPAD_DOWN)),
    JUMP("Jump / climb up", Group.MOVING, keys(GLFW_KEY_SPACE), pads(Pad.A)),
    DODGE("Dash (hold: roll)", Group.MOVING, keys(GLFW_KEY_LEFT_ALT, GLFW_KEY_Z), pads(Pad.B)),

    // --- fighting -------------------------------------------------------------------
    ATTACK("Attack", Group.FIGHTING, List.of(Bind.mouse(GLFW_MOUSE_BUTTON_LEFT), Bind.key(GLFW_KEY_F)),
            pads(Pad.RB)),
    HEAVY("Heavy attack", Group.FIGHTING, keys(GLFW_KEY_X), pads(Pad.RT)),
    SPIN("Spin attack", Group.FIGHTING, keys(GLFW_KEY_R), pads(Pad.Y)),
    PARRY("Parry", Group.FIGHTING, keys(GLFW_KEY_Q), pads(Pad.LT)),
    BLOCK("Block", Group.FIGHTING, keys(GLFW_KEY_B), pads(Pad.LB)),
    BASH("Shield bash", Group.FIGHTING, keys(GLFW_KEY_V), pads()),
    LOCK("Lock on", Group.FIGHTING, keys(GLFW_KEY_L), pads(Pad.RS)),
    LOCK_NEXT("Next target", Group.FIGHTING, keys(GLFW_KEY_K), pads()),

    // --- things ---------------------------------------------------------------------
    USE("Use / pick up / talk", Group.THINGS, keys(GLFW_KEY_E), pads(Pad.X)),
    DROP("Drop what you hold", Group.THINGS, keys(GLFW_KEY_G), pads()),
    INVENTORY("Inventory", Group.THINGS, keys(GLFW_KEY_I), pads(Pad.VIEW)),
    CARDS("Cards", Group.THINGS, keys(GLFW_KEY_J), pads(Pad.DPAD_UP)),
    JOURNAL("Missions", Group.THINGS, keys(GLFW_KEY_U), pads()),
    HOTBAR_1("Hotbar slot 1", Group.THINGS, keys(GLFW_KEY_1), pads()),
    HOTBAR_2("Hotbar slot 2", Group.THINGS, keys(GLFW_KEY_2), pads()),
    HOTBAR_3("Hotbar slot 3", Group.THINGS, keys(GLFW_KEY_3), pads()),
    HOTBAR_4("Hotbar slot 4", Group.THINGS, keys(GLFW_KEY_4), pads()),
    HOTBAR_5("Hotbar slot 5", Group.THINGS, keys(GLFW_KEY_5), pads()),
    HOTBAR_PREV("Hotbar: one left", Group.THINGS, keys(), pads(Pad.DPAD_LEFT)),
    HOTBAR_NEXT("Hotbar: one right", Group.THINGS, keys(), pads(Pad.DPAD_RIGHT)),

    // --- the camera -----------------------------------------------------------------
    CAMERA_LEFT("Camera left", Group.CAMERA, keys(GLFW_KEY_LEFT), pads(Pad.RS_LEFT)),
    CAMERA_RIGHT("Camera right", Group.CAMERA, keys(GLFW_KEY_RIGHT), pads(Pad.RS_RIGHT)),
    CAMERA_UP("Camera up", Group.CAMERA, keys(GLFW_KEY_UP), pads(Pad.RS_UP)),
    CAMERA_DOWN("Camera down", Group.CAMERA, keys(GLFW_KEY_DOWN), pads(Pad.RS_DOWN)),
    ZOOM_IN("Zoom in", Group.CAMERA, keys(GLFW_KEY_EQUAL, GLFW_KEY_KP_ADD), pads()),
    ZOOM_OUT("Zoom out", Group.CAMERA, keys(GLFW_KEY_MINUS, GLFW_KEY_KP_SUBTRACT), pads()),
    CAMERA_HEIGHT("Camera height", Group.CAMERA, keys(GLFW_KEY_TAB), pads()),

    // --- the rest -------------------------------------------------------------------
    EMOTE_LAUGH("Laugh", Group.OTHER, keys(GLFW_KEY_F1), pads()),
    EMOTE_CRY("Cry", Group.OTHER, keys(GLFW_KEY_F2), pads()),
    EMOTE_SURPRISE("Surprise", Group.OTHER, keys(GLFW_KEY_F3), pads()),
    EMOTE_ANGRY("Anger", Group.OTHER, keys(GLFW_KEY_F4), pads()),
    TIME_LAPSE("Time-lapse (held)", Group.OTHER, keys(GLFW_KEY_N), pads()),
    HIDE_HUD("Hide the HUD", Group.OTHER, keys(GLFW_KEY_H), pads()),
    DEBUG("Developer's readout", Group.OTHER, keys(GLFW_KEY_F7), pads()),
    PERF("Performance overlay", Group.OTHER, keys(GLFW_KEY_F8), pads()),
    SETTINGS("Settings (anywhere)", Group.OTHER, keys(GLFW_KEY_F10), pads()),
    FULLSCREEN("Full screen / windowed", Group.OTHER, keys(GLFW_KEY_F11), pads()),
    PAUSE("Pause menu", Group.OTHER, keys(GLFW_KEY_ESCAPE), pads(Pad.MENU)),

    // --- the arcade's own -------------------------------------------------------------
    LOBBY_SPRINT("Sprint (hold)", Group.MOVING, keys(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_RIGHT_SHIFT), pads(Pad.LS)),
    LOBBY_WALK("Walk slowly (hold)", Group.MOVING, keys(GLFW_KEY_LEFT_ALT), pads()),
    LOBBY_CROUCH("Crouch (hold)", Group.MOVING, keys(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL), pads(Pad.B)),
    VIEW_TOGGLE("First / third person", Group.CAMERA, keys(GLFW_KEY_V), pads(Pad.Y)),
    // (held while the right stick or the mouse swings the camera round: a trigger, not a stick's click, so
    // the thumb that turns it is free)
    LOBBY_ORBIT("Look at yourself (hold)", Group.CAMERA,
            List.of(Bind.key(GLFW_KEY_O), Bind.mouse(GLFW_MOUSE_BUTTON_MIDDLE)), pads(Pad.LT)),
    PLAY("Use / play a cabinet", Group.LOBBY, keys(GLFW_KEY_E), pads(Pad.X)),
    CHAT("Chat", Group.LOBBY, keys(GLFW_KEY_ENTER, GLFW_KEY_T), pads(Pad.RB)),
    PLAYERS("Who is here; your bag in the shooter (hold)", Group.LOBBY, keys(GLFW_KEY_TAB), pads(Pad.VIEW)),
    EMOTE_WHEEL("Emotes (hold)", Group.LOBBY, keys(GLFW_KEY_Q), pads(Pad.LB)),
    WAVE("Wave", Group.LOBBY, keys(GLFW_KEY_1), pads(Pad.DPAD_UP)),
    DANCE("Dance", Group.LOBBY, keys(GLFW_KEY_2), pads(Pad.DPAD_RIGHT)),
    CHEER("Cheer", Group.LOBBY, keys(GLFW_KEY_3), pads(Pad.DPAD_DOWN)),
    LAUGH("Laugh", Group.LOBBY, keys(GLFW_KEY_4), pads(Pad.DPAD_LEFT)),
    CRY("Cry", Group.LOBBY, keys(GLFW_KEY_5), pads()),
    SURPRISE("Surprise", Group.LOBBY, keys(GLFW_KEY_6), pads()),
    ANGER("Anger", Group.LOBBY, keys(GLFW_KEY_7), pads()),
    TALK("Talk", Group.LOBBY, keys(GLFW_KEY_8), pads()),

    // --- the looter-shooter's, while one is in it -----------------------------------------
    // (walking, looking, the chat and the menus are the arcade's: what follows may share its keys with the lobby)
    SHOOTER_SPRINT("Sprint (hold)", Group.SHOOTER, keys(GLFW_KEY_LEFT_SHIFT), pads(Pad.LS)),
    SHOOTER_JUMP("Jump, climb, dash in the air", Group.SHOOTER, keys(GLFW_KEY_SPACE), pads(Pad.A)),
    SHOOTER_CROUCH("Crouch (hold), slide in a sprint", Group.SHOOTER, keys(GLFW_KEY_C, GLFW_KEY_LEFT_CONTROL), pads(Pad.B)),
    SHOOTER_FIRE("Shoot", Group.SHOOTER, List.of(Bind.mouse(GLFW_MOUSE_BUTTON_LEFT)), pads(Pad.RT)),
    SHOOTER_AIM("Aim (hold)", Group.SHOOTER, List.of(Bind.mouse(GLFW_MOUSE_BUTTON_RIGHT)), pads(Pad.LT)),
    SHOOTER_SHOVE("Shove them away", Group.SHOOTER, keys(GLFW_KEY_V), pads(Pad.RS)),
    // (a controller has too few buttons for these two: the one that reloads is held for the other)
    SHOOTER_RELOAD("Reload (controller: hold to take)", Group.SHOOTER, keys(GLFW_KEY_R), pads(Pad.X)),
    SHOOTER_USE("Take, open, help up (hold)", Group.SHOOTER, keys(GLFW_KEY_E), pads()),
    SHOOTER_GUN_1("First gun", Group.SHOOTER, keys(GLFW_KEY_1), pads()),
    SHOOTER_GUN_2("Second gun", Group.SHOOTER, keys(GLFW_KEY_2), pads()),
    SHOOTER_GUN_3("Third gun", Group.SHOOTER, keys(GLFW_KEY_3), pads()),
    SHOOTER_NEXT("Next gun", Group.SHOOTER, keys(), pads(Pad.Y)),
    SHOOTER_LOAD("Next kind of ammo", Group.SHOOTER, keys(GLFW_KEY_F), pads(Pad.DPAD_UP)),
    SHOOTER_ITEM("Use or throw the chosen item", Group.SHOOTER, keys(GLFW_KEY_Q), pads(Pad.LB)),
    SHOOTER_ITEM_NEXT("Next item", Group.SHOOTER, List.of(Bind.mouse(Bind.WHEEL_DOWN)), pads(Pad.DPAD_RIGHT)),
    SHOOTER_ITEM_BACK("Item before", Group.SHOOTER, List.of(Bind.mouse(Bind.WHEEL_UP)), pads(Pad.DPAD_LEFT)),
    // (on a controller the button that looks at oneself does it while there is a gun to take)
    SHOOTER_STOW("Put a found gun in the bag", Group.SHOOTER, keys(GLFW_KEY_B), pads()),
    SHOOTER_ORBIT("Look at yourself (hold)", Group.SHOOTER,
            List.of(Bind.key(GLFW_KEY_O), Bind.mouse(GLFW_MOUSE_BUTTON_MIDDLE)), pads(Pad.DPAD_DOWN));

    /** What both the lobby and the looter-shooter use: a key of theirs does nothing else in either. */
    private static final java.util.Set<Action> BOTH = java.util.EnumSet.of(
            MOVE_FORWARD, MOVE_BACK, MOVE_LEFT, MOVE_RIGHT, CAMERA_LEFT, CAMERA_RIGHT, CAMERA_UP, CAMERA_DOWN,
            CHAT, PLAYERS, HIDE_HUD, PERF, SETTINGS, FULLSCREEN, PAUSE);
    /** What the lobby uses. */
    public static final java.util.Set<Action> LOBBY = with(BOTH, JUMP, LOBBY_SPRINT, LOBBY_WALK, LOBBY_CROUCH,
            VIEW_TOGGLE, LOBBY_ORBIT, PLAY, EMOTE_WHEEL, WAVE, DANCE, CHEER, LAUGH, CRY, SURPRISE, ANGER, TALK);
    /** What the looter-shooter uses. */
    public static final java.util.Set<Action> SHOOTER = with(BOTH, SHOOTER_SPRINT, SHOOTER_JUMP, SHOOTER_CROUCH,
            SHOOTER_FIRE, SHOOTER_AIM, SHOOTER_SHOVE, SHOOTER_RELOAD, SHOOTER_USE, SHOOTER_GUN_1, SHOOTER_GUN_2, SHOOTER_GUN_3,
            SHOOTER_NEXT, SHOOTER_LOAD, SHOOTER_ITEM, SHOOTER_ITEM_NEXT, SHOOTER_ITEM_BACK, SHOOTER_STOW, SHOOTER_ORBIT);
    /** What the arcade uses, all in all (its Controls page lists these alone, and binding one takes a key from these alone). */
    public static final java.util.Set<Action> ARCADE = with(LOBBY, SHOOTER.toArray(new Action[0]));

    private static java.util.Set<Action> with(java.util.Set<Action> some, Action... more) {
        java.util.EnumSet<Action> all = java.util.EnumSet.copyOf(some);
        java.util.Collections.addAll(all, more);
        return java.util.Collections.unmodifiableSet(all);
    }

    /** The Controls page's sections. */
    public enum Group {
        MOVING("Moving"), FIGHTING("Fighting"), THINGS("Things"), CAMERA("Camera"), LOBBY("In the arcade"),
        SHOOTER("In the looter-shooter"), OTHER("Other");

        private final String label;

        Group(String label) { this.label = label; }

        public String label() { return label; }
    }

    private final String label;
    private final Group group;
    private final List<Bind> keys, pads;

    Action(String label, Group group, List<Bind> keys, List<Bind> pads) {
        this.label = label;
        this.group = group;
        this.keys = keys;
        this.pads = pads;
    }

    private static List<Bind> keys(int... keys) {
        return java.util.Arrays.stream(keys).mapToObj(Bind::key).toList();
    }

    private static List<Bind> pads(int... inputs) {
        return java.util.Arrays.stream(inputs).mapToObj(Bind::pad).toList();
    }

    /** What the Controls page calls it. */
    public String label() { return label; }

    public Group group() { return group; }

    /** The keys and mouse buttons it comes with. */
    public List<Bind> defaultKeys() { return keys; }

    /** The gamepad inputs it comes with. */
    public List<Bind> defaultPads() { return pads; }

    /** How it is saved: its name in lower case. */
    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }

    /** Whether it must always have a key (the pause menu: there would be no way back to rebind it). */
    public boolean required() { return this == PAUSE; }

    /** Whether the arcade uses it ({@link #ARCADE}). */
    public boolean arcade() { return ARCADE.contains(this); }

    /**
     * Whether this and {@code other} are ever listened for at the same time, so that one key cannot be both: what only the
     * lobby uses and what only the looter-shooter uses never are.
     */
    public boolean meets(Action other) {
        return !(LOBBY.contains(this) && SHOOTER.contains(other) && !SHOOTER.contains(this) && !LOBBY.contains(other)
                || SHOOTER.contains(this) && LOBBY.contains(other) && !LOBBY.contains(this) && !SHOOTER.contains(other));
    }

    /** Whether only the arcade has it (the 2D game's Controls page leaves it out). */
    public boolean arcadeOnly() { return ordinal() > PAUSE.ordinal(); }
}
