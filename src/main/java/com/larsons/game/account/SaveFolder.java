package com.larsons.game.account;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Where the arcade keeps its saves: the player's own ({@link PlayerSave}) and,
 * on a computer that hosts, the accounts of everyone who plays there ({@link
 * Vault}). Not in the game's folder, which a new version of the game replaces,
 * but in the computer's own place for a program's data, so every version of
 * the game finds them:
 *
 * <pre>
 *   Windows   %APPDATA%\Larsons Arcade\
 *   macOS     ~/Library/Application Support/Larsons Arcade/
 *   Linux     ~/.local/share/larsons-arcade/  (or $XDG_DATA_HOME/larsons-arcade/)
 * </pre>
 *
 * {@code --saves=<folder>} on the command line (or {@code -Dlarsons.saves=...})
 * keeps them somewhere else instead - beside the game, on a USB stick. To move
 * them to another computer, copy the whole folder.
 */
public final class SaveFolder {

    private SaveFolder() {}

    private static Path chosen;

    /** Keep the saves in {@code dir} from now on (the command line's {@code --saves=}). */
    public static void use(Path dir) {
        chosen = dir;
    }

    /** {@code --saves=<dir>} among {@code args}, if there is one: used from now on. */
    public static void fromArgs(String[] args) {
        for (String a : args) {
            if (a.startsWith("--saves=") && a.length() > 8) use(Path.of(a.substring(8)));
        }
    }

    /** The folder the saves are in (made when something is first saved there). */
    public static Path folder() {
        if (chosen != null) return chosen;
        String prop = System.getProperty("larsons.saves");
        if (prop != null && !prop.isBlank()) return Path.of(prop);
        return systemFolder();
    }

    /** The computer's own place for the arcade's data. */
    static Path systemFolder() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            return Path.of(appData != null && !appData.isBlank() ? appData : home, "Larsons Arcade");
        }
        if (os.contains("mac")) return Path.of(home, "Library", "Application Support", "Larsons Arcade");
        String xdg = System.getenv("XDG_DATA_HOME");
        return Path.of(xdg != null && !xdg.isBlank() ? xdg : Path.of(home, ".local", "share").toString(),
                "larsons-arcade");
    }

    /** The player's own save. */
    public static Path playerFile() {
        return folder().resolve("player.json");
    }

    /** The host's accounts, bans and the key to them. */
    public static Path hostFolder() {
        return folder().resolve("host");
    }

    /**
     * Write {@code bytes} to {@code file} so that a crash halfway never leaves
     * half a file: written beside it first, the old one kept as {@code .bak},
     * then put in its place in one step.
     */
    public static void writeSafely(Path file, byte[] bytes) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        if (Files.isRegularFile(file)) {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void writeSafely(Path file, String text) throws IOException {
        writeSafely(file, text.getBytes(StandardCharsets.UTF_8));
    }
}
