package com.larsons.game;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** The game's version: one number, said in the changelog, compared part by part. */
class GameVersionTest {

    @Test
    void theNumberIsThreeParts() {
        assertTrue(GameVersion.NUMBER.matches("\\d+\\.\\d+\\.\\d+"), GameVersion.NUMBER);
        assertEquals("v" + GameVersion.NUMBER, GameVersion.label());
    }

    @Test
    void versionsCompareByTheirParts() {
        assertTrue(GameVersion.compare("0.10.0", "0.9.3") > 0);
        assertTrue(GameVersion.compare("0.2.0", "0.2.1") < 0);
        assertTrue(GameVersion.compare("1.0.0", "0.99.99") > 0);
        assertEquals(0, GameVersion.compare("1.0", "1.0.0"));
        assertEquals(0, GameVersion.compare(GameVersion.NUMBER, GameVersion.NUMBER));
        assertTrue(GameVersion.compare(null, "0.0.1") < 0);
        assertTrue(GameVersion.compare("2.0.0-beta", "1.9.9") > 0);
    }

    @Test
    void theChangelogSaysWhatThisVersionBrought() throws Exception {
        String log = Files.readString(Path.of("CHANGELOG.md"));
        Matcher m = Pattern.compile("(?m)^## (\\d+\\.\\d+\\.\\d+)").matcher(log);
        assertTrue(m.find(), "a heading for each version: ## 0.2.0 ...");
        assertEquals(GameVersion.NUMBER, m.group(1), "the newest version in CHANGELOG.md is GameVersion.NUMBER");
    }

    @Test
    void theBuildTakesItsVersionFromHere() throws Exception {
        String build = Files.readString(Path.of("build.gradle.kts"));
        assertTrue(build.contains("GameVersion.java"), "build.gradle.kts reads the version from GameVersion.java");
    }
}
