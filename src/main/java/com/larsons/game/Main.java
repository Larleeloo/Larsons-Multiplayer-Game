package com.larsons.game;

import com.larsons.game.account.SaveFolder;
import com.larsons.game.core.Launcher;
import com.larsons.game.core.Settings;
import com.larsons.game.mp.Arcade;
import com.larsons.game.mp.DedicatedServer;

/**
 * Entry point: Larson's Arcade, the multiplayer game.
 *
 * <pre>
 *   ./gradlew runGpu          # what the IntelliJ "Run Game (GPU)" profile runs
 *   ./gradlew run             # the same game, the system picks the GPU
 *   ./gradlew runServer       # a lobby with no window ("Run Dedicated Server")
 *   ./gradlew shareZip        # the copy to share: build/distributions/Larsons-Arcade.zip
 * </pre>
 *
 * {@code --server} runs a lobby with no window ({@link DedicatedServer});
 * the rest of the command line is for the game ({@link Arcade.Options}).
 * {@code --saves=<folder>} keeps the player's save and the host's accounts
 * there instead of the computer's own place for them ({@link SaveFolder}).
 */
public final class Main {

    private Main() {}

    public static void main(String[] args) {
        // AWT is only ever used off-screen here (PNG decoding, the font atlas);
        // GLFW owns the window. Headless keeps AWT off the first thread on
        // macOS, which GLFW needs, and must be settled before anything touches
        // a BufferedImage.
        System.setProperty("java.awt.headless", "true");
        // the player's save and the host's accounts: the computer's own place for them, or --saves=<folder>
        SaveFolder.fromArgs(args);
        for (String a : args) {
            if (a.equals("--server")) {
                DedicatedServer.main(args);
                return;
            }
        }
        // From the jar: once more, in a JVM set up as the build sets it up (core/Launcher)
        if (Launcher.relaunchIfNeeded(args)) return;

        Settings settings = Settings.load();
        Arcade arcade;
        try {
            arcade = new Arcade(settings, Arcade.Options.parse(args));
        } catch (RuntimeException | Error e) {
            crashReport("The game could not start.", e);
            throw e;
        }
        try (arcade) {
            arcade.run();
        } catch (RuntimeException | Error e) {
            crashReport("The game crashed.", e);
            throw e;
        }
    }

    /** What went wrong, and where every thread was, in logs/ - the file a player sends (core/Watchdog). */
    private static void crashReport(String why, Throwable e) {
        try {
            java.nio.file.Path p = com.larsons.game.core.Watchdog.report(why, e);
            if (p != null) {
                System.err.println("[crash] " + why + " What happened is in " + p.toAbsolutePath()
                        + " - please send that file.");
            }
        } catch (RuntimeException | Error ignored) {
            // the report is a courtesy; the error itself is what matters
        }
    }
}
