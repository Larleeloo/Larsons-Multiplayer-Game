package com.larsons.game.mp;

import com.larsons.game.g3d.world.Quality;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The speed test's sums, on frames made up for it. */
class SpeedTestTest {

    /** Every walk made with frames of so many milliseconds, by quality; every fiftieth of them three times as long. */
    private static SpeedTest run(double low, double medium, double high, double ultra) {
        SpeedTest t = new SpeedTest();
        t.begin();
        double was = -1;
        while (t.now() != null) {
            double ms = switch (t.now().quality()) {
                case LOW -> low;
                case MEDIUM -> medium;
                case HIGH -> high;
                case ULTRA -> ultra;
            };
            int n = 0;
            while (!t.over()) {
                t.frame((++n % 50 == 0 ? 3 : 1) * ms / 1000, 0.001);
                assertTrue(t.share() >= was && t.share() <= 1, "it only goes on");
                was = t.share();
            }
            t.end(1920, 1080, 400_000, List.of(Map.entry("shadows", 1.5), Map.entry("surfaces", 4.25)));
        }
        return t;
    }

    @Test
    void everyWalkIsMadeOnce() {
        SpeedTest t = run(4, 6, 10, 30);
        assertEquals(Quality.values().length * TestRoomScreen.Place.values().length, t.results.size());
        assertEquals(1, t.share(), 1e-9);
        for (Quality q : Quality.values()) for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) assertNotNull(t.of(p, q));
        SpeedTest.Result high = t.of(TestRoomScreen.Place.TOMB, Quality.HIGH);
        assertEquals(1000 / 10.4, high.average(), 1);
        assertEquals(1000 / 30.0, high.slowest(), 0.1);
        assertEquals(1, high.busy(), 1e-6);
        assertEquals(Quality.HIGH, t.results.get(0).leg().quality(), "the one that matters most comes first");
    }

    @Test
    void theBestIsTheFinestThatIsSmooth() {
        assertEquals(Quality.HIGH, run(2, 3, 5, 14).best());
        assertEquals(Quality.LOW, run(6, 17, 24, 40).best());
        assertNull(run(20, 25, 40, 80).best());
        SpeedTest none = new SpeedTest();
        none.begin();
        assertNull(none.best(), "nothing has been measured");
    }

    @Test
    void theSlowestHundredthIsWhatItSays() {
        double[] f = new double[300];
        java.util.Arrays.fill(f, 0.01);
        f[7] = 0.1;
        f[200] = 0.05;
        f[201] = 0.05;
        assertEquals(3 / 0.2, SpeedTest.slowest(f), 1e-9);
        assertEquals(50, SpeedTest.slowest(new double[]{0.01, 0.02}), 1e-9);
    }

    @Test
    void theReportHasEveryWalk() {
        String s = run(4, 6, 10, 30).report(List.of("Larson's Arcade 1.2.3", "Graphics: a card"));
        assertTrue(s.startsWith("Larson's Arcade 1.2.3\nGraphics: a card\n"));
        for (Quality q : Quality.values()) assertEquals(2 * TestRoomScreen.Place.values().length, s.split(q.label, -1).length - 1, q.label + " is there twice a room");
        assertTrue(s.contains("1920 x 1080") && s.contains("400,000") && s.contains("5.75 in all, shadows 1.50, surfaces 4.25"), s);
        assertFalse(s.contains("\r"));
    }
}
