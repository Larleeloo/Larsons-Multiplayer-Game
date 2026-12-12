package com.larsons.game;

/**
 * Which version of Larson's Arcade this is.
 *
 * <p>{@link #NUMBER} is the one place the version is written: the build
 * reads it from here for the jar (so the jar, the game and the zip always
 * agree), a player's game says it to a host when joining, and a host lets
 * in only players with the same number. Every save file notes the version
 * that wrote it. {@code CHANGELOG.md} says what each version brought; a test
 * holds the two together.
 *
 * <p>Bump it for every copy of the game that is shared: the last number for
 * fixes, the middle one for new things to do, the first for a big change.
 */
public final class GameVersion {

    private GameVersion() {}

    /** This version, as {@code major.minor.patch}. */
    public static final String NUMBER = "0.10.0";

    /** "v0.4.0", as the screens show it. */
    public static String label() {
        return "v" + NUMBER;
    }

    /**
     * Compare two version numbers part by part ({@code 0.10.0} is after
     * {@code 0.9.3}): below zero when {@code a} came first, above when it came
     * later. What is not a number counts as 0.
     */
    public static int compare(String a, String b) {
        String[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(part(x, i), part(y, i));
            if (c != 0) return c;
        }
        return 0;
    }

    private static String[] parts(String v) {
        return v == null ? new String[0] : v.trim().split("[.\\-+ ]");
    }

    private static int part(String[] p, int i) {
        if (i >= p.length) return 0;
        try {
            return Integer.parseInt(p[i].replaceAll("\\D", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
