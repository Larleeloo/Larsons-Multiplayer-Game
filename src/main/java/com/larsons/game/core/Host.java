package com.larsons.game.core;

import com.larsons.game.gfx.Window;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;

/**
 * What a settings page needs of the program it is shown in: the window, the
 * settings, a toast, files dropped on the window. Both the multiplayer game
 * ({@code mp/Arcade}) and the older single-player shell ({@link Game}) are
 * hosts, so their pages (the Controls page, the sound files) are shared.
 */
public interface Host {

    Settings settings();

    Window window();

    /** A short line at the bottom of the screen for a few seconds. */
    void toast(String text, float[] color);

    /** {@code p} as the player would recognise it: relative to the game's folder when it is inside it. */
    default String relative(Path p) {
        Path here = Path.of("").toAbsolutePath();
        Path abs = p.toAbsolutePath().normalize();
        return abs.startsWith(here) ? here.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    /** Where files dropped on the window go next (null: the default). */
    default void setDropTarget(Predicate<List<Path>> target) {}
}
