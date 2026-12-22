package com.larsons.game.mp;

import com.larsons.game.ui.Ui;

/**
 * One of the arcade's screens: the launch prompt, hosting, joining, the
 * host's dashboard, the lobby itself, the wardrobe. The arcade calls {@link
 * #update} and then {@link #render} once a frame; a screen draws its 3D
 * through the arcade's {@link Stage} and its interface with the {@link Ui},
 * handling the interface's input as it draws it.
 */
public abstract class Screen {

    protected final Arcade arcade;
    protected final Ui ui;

    protected Screen(Arcade arcade) {
        this.arcade = arcade;
        this.ui = arcade.ui();
    }

    /** It is shown (again). */
    public void enter() {}

    /** Another screen takes its place. */
    public void leave() {}

    /** One frame's work before drawing (the interface's own input is handled as it is drawn). */
    public void update(double dt) {}

    /** Draw it: the 3D, then the interface. */
    public abstract void render(double dt);

    /** Whether the player is playing (the gamepad moves and looks, rather than driving a menu). */
    public boolean playing() {
        return false;
    }

    /** Whether the mouse turns the view (the pointer hidden and held in the window). */
    public boolean mouseLook() {
        return false;
    }

    /** Whether it shows what it is there for: while it is still loading, {@code --frames} does not count. */
    public boolean ready() {
        return true;
    }

    /** Whether the arcade's own songs and the jukebox are silent here. */
    public boolean quiet() {
        return false;
    }

    /** What the performance numbers say of its 3D, a line each; null: it is the arcade's own, drawn by the {@link Stage}. */
    public java.util.List<String> perf() {
        return null;
    }

    /** How far above the window's foot the toasts sit. */
    public float toastLift() {
        return 84;
    }

    /** How many toasts there is room for at once, the newest first. */
    public int toastRoom() {
        return 4;
    }
}
