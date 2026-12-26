package com.larsons.game.mp;

import com.larsons.game.audio.Score;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Site;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Which piece is played where, and how bad the orchestra takes a fight to be. */
class ShooterMusicTest {

    private static double after(ShooterMusic.Heat h, double seconds, boolean fights, double round, int party) {
        for (double t = 0; t < seconds; t += 1 / 60.0) h.update(1 / 60.0, fights, round, party);
        return h.is();
    }

    /** So many zombies, all of them so far off. */
    private static double zombies(int many, double off) {
        return many * ShooterMusic.Heat.weighs(Monster.Kind.ZOMBIE, off);
    }

    @Test
    void everyPlaceAndEveryBossHasItsPiece() {
        Set<Score.Piece> played = EnumSet.noneOf(Score.Piece.class);
        assertEquals(Score.Piece.GATE, ShooterMusic.of(Site.GATEHOUSE));
        played.add(Score.Piece.GATE);
        for (Site.Size z : Site.Size.values()) for (int n = 0; n < 60 && z != Site.Size.GATEHOUSE; n++) {
            Site s = new Site(z, n, !z.roofed() && n % 7 == 3);
            Score.Piece p = ShooterMusic.of(s);
            assertTrue(p.layers.contains("drums"), s + " is a place to fight in: " + p);
            played.add(p);
            if (s.boss() == null) continue;
            assertTrue(ShooterMusic.of(s.boss()).layers.contains("rage"), s.boss() + "");
            played.add(ShooterMusic.of(s.boss()));
        }
        assertEquals(EnumSet.allOf(Score.Piece.class), played);
    }

    @Test
    void itGoesOnFromTheTitleAsLongAsSomebodyWantsIt() {
        ShooterMusic m = new ShooterMusic();
        m.title();
        m.rests();
        assertEquals(Score.Piece.GATE, m.piece(), "what is played in the gatehouse is played on the title");
        m.goesOn();
        m.rests();
        assertEquals(Score.Piece.GATE, m.piece(), "the way in");
        m.rests();
        assertNull(m.piece(), "they are back in the arcade, which has its own songs");
    }

    @Test
    void itGetsWorseTheMoreOfThemThereAreAndTheNearerTheyCome() {
        assertEquals(0, after(new ShooterMusic.Heat(), 10, false, zombies(5, 3), 1), "nobody fights yet");
        double begins = after(new ShooterMusic.Heat(), 10, true, 0, 1), far = after(new ShooterMusic.Heat(), 10, true, zombies(6, 22), 1), some = after(new ShooterMusic.Heat(), 10, true, zombies(6, 10), 1),
                near = after(new ShooterMusic.Heat(), 10, true, zombies(6, 3), 1);
        assertTrue(begins > 0.1, "a fight has begun: " + begins);
        assertTrue(begins < far && far < some && some < near && near < 1, begins + " " + far + " " + some + " " + near);
        double worse = after(new ShooterMusic.Heat(), 10, true, 6 * ShooterMusic.Heat.weighs(Monster.Kind.GUARD, 10), 1);
        assertTrue(worse > some, "six guards are worse than six zombies: " + worse);
        // ... and less so for four who stand together
        assertTrue(after(new ShooterMusic.Heat(), 10, true, zombies(6, 3), 4) < near - 0.15);
    }

    @Test
    void aBlowIsFeltAndItCalmsDownSlowly() {
        ShooterMusic.Heat h = new ShooterMusic.Heat();
        double before = after(h, 10, true, zombies(4, 8), 1);
        h.feels(0.6);
        double struck = after(h, 0.8, true, zombies(4, 8), 1);
        assertTrue(struck > before + 0.05, before + " and then " + struck);
        double soon = after(h, 1, false, 0, 1), late = after(h, 20, false, 0, 1);
        assertTrue(soon > 0.6 * struck, "it is over, and does not break off: " + soon);
        assertTrue(late < 0.05, "" + late);
    }
}
