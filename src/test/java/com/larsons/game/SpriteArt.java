package com.larsons.game;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Whether Larson's Game's 2D sprite sheets are here. This repository leaves
 * them out (14 GB of them), so the tests that check that art run only where
 * someone has copied {@code assets/sprites} in.
 */
public final class SpriteArt {

    private SpriteArt() {}

    public static boolean present() {
        return Files.isRegularFile(Path.of("assets/sprites/pixel_palette.json"))
                && Files.isDirectory(Path.of("assets/sprites/body"));
    }
}
