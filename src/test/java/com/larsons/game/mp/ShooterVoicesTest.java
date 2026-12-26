package com.larsons.game.mp;

import com.larsons.game.audio.SoundKeys;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The looter-shooter's sounds as the game asks for them. One that is asked for by a name nobody knows stays silent, and nobody would
 * notice; so what the drawing side says is read here as it is written.
 */
class ShooterVoicesTest {

    private static final Path HERE = Path.of("src/main/java/com/larsons/game/mp");
    /** Where one of the sounds is asked for ({@link ShooterEars}, {@link ShooterCast}, {@link ShooterVoices}), up to the end of that line. */
    private static final Pattern ASKS = Pattern.compile("(?:\\.|\\b)(?:hear|own|goesOn|says|keeps|slams|comes|hurt|steps|hangs|lies|begins)\\((.*)");
    private static final Pattern WORD = Pattern.compile("\"([a-z_]+)\"");

    /** All that is said in the looter-shooter's part of the drawing side: every class of it says who it belongs to in its first words. */
    private static Set<String> words(Pattern where) throws IOException {
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.list(HERE)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String text = Files.readString(p);
                if (!text.contains("ShooterCast") && !text.contains("ShooterEars")) continue;
                for (String line : text.lines().toList()) {
                    Matcher m = where.matcher(line);
                    if (!m.find()) continue;
                    Matcher w = WORD.matcher(m.group(m.groupCount()));
                    while (w.find()) found.add(w.group(1));
                }
            }
        }
        return found;
    }

    @Test
    void everySoundThatIsAskedForIsThere() throws IOException {
        Set<String> asked = words(ASKS);
        assertTrue(asked.size() > 120, asked.size() + " of them were found");
        for (String s : asked) assertTrue(SoundKeys.SHOOTER_SOUNDS.stream().anyMatch(k -> is(k, s)), s + " is no sound of the looter-shooter's");
    }

    @Test
    void everySoundThatIsThereIsAskedFor() throws IOException {
        Set<String> said = words(Pattern.compile("(.*)"));
        for (String k : SoundKeys.SHOOTER_SOUNDS) assertTrue(said.stream().anyMatch(s -> is(k, s)), "nobody asks for " + k);
    }

    /** Whether {@code word} is the sound {@code key}, or the part of its name that every sound of its sort has. */
    private static boolean is(String key, String word) {
        return word.endsWith("_") ? key.startsWith(word) : word.startsWith("_") ? key.endsWith(word) : key.equals(word);
    }
}
