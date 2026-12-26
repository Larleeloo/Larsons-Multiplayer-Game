package com.larsons.game.mp;

import com.larsons.game.audio.Echo;
import com.larsons.game.audio.SoundMixer;
import com.larsons.game.shooter.Site;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the looter-shooter's rooms make of a sound: each kind has an echo of its own that comes to its end, and an air of its own. */
@Timeout(60)
class ShooterEarsTest {

    private static final int RATE = SoundMixer.SAMPLE_RATE, BLOCK = 512;

    /** One room of every kind there is: of every size, style, night and boss. */
    private static Map<String, Site> rooms() {
        Map<String, Site> all = new LinkedHashMap<>();
        for (Site.Size z : Site.Size.values()) {
            for (int n = 0; n < 300; n++) {
                Site s = z == Site.Size.GATEHOUSE ? Site.GATEHOUSE : new Site(z, n, !z.roofed() && n % 7 == 3);
                all.putIfAbsent(z + " " + s.style() + " " + s.night() + " " + s.boss(), s);
            }
        }
        return all;
    }

    @Test
    void everyRoomsEchoComesToItsEndAndNoneOfThemPilesUp() {
        Map<String, Site> rooms = rooms();
        assertTrue(rooms.size() > 20, rooms.keySet().toString());
        rooms.forEach((name, site) -> {
            Echo.Room r = ShooterEars.walls(site);
            // a second and a half of noise, and then nothing more
            Echo echo = new Echo();
            Random random = new Random(5);
            double last = r.seconds();
            for (double[] a : r.answers()) last = Math.max(last, a[0] + 0.5);
            int on = (int) (1.5 * RATE / BLOCK), off = on + (int) ((last + 0.3) * RATE / BLOCK);
            double in = 0, steady = 0, left = 0;
            for (int b = 0; b < off; b++) {
                float[] x = new float[BLOCK], y = new float[2 * BLOCK];
                if (b < on) for (int i = 0; i < BLOCK; i++) x[i] = (float) (0.2 * random.nextGaussian());
                echo.answer(r, x, y);
                double sum = 0;
                for (float v : y) sum += v * v / 2;
                if (b < on) for (float v : x) in += v * v;
                if (b < on) steady += sum;
                if (b >= off - 4) left += sum / 4;
            }
            in = Math.sqrt(in / on);
            steady = Math.sqrt(steady / on);
            left = Math.sqrt(left);
            assertTrue(steady > 0.01 * in && steady < 0.45 * in, name + ": " + steady / in + " of what is heard comes back");
            assertTrue(left < 0.003 * steady, name + ": " + left / steady + " of its echo is still there after " + last + " s");
        });
    }

    @Test
    void boneSwallowsWhatStillWaterGivesBack() {
        double before = 0;
        for (Site.Style s : new Site.Style[]{Site.Style.CATACOMB, Site.Style.CRYPT, Site.Style.CHAPEL, Site.Style.CISTERN}) {
            Site site = rooms().values().stream().filter(r -> r.size() == Site.Size.HALL && r.style() == s).findFirst().orElseThrow();
            double now = ShooterEars.walls(site).seconds();
            assertTrue(now > before, s + " rings for " + now + " s");
            before = now;
        }
    }

    @Test
    void everyKindOfPlaceHasItsAir() {
        Path sounds = Path.of("assets/sounds/looter_shooter");
        for (Site.Style s : Site.Style.values()) {
            for (String n : new String[]{"air_" + ShooterEars.air(s), "far_" + ShooterEars.stirs(s)}) assertTrue(Files.exists(sounds.resolve(n + ".mp3")), s + " wants " + n);
        }
        assertEquals(Site.Style.values().length, java.util.Arrays.stream(Site.Style.values()).map(ShooterEars::air).distinct().count(), "no two of them sound alike");
    }
}
