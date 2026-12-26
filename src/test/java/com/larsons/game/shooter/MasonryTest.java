package com.larsons.game.shooter;

import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** The kit rooms are put together from: what the host knows of a piece and what one sees of it belong together, and no style lacks anything. */
class MasonryTest {

    private static final Path KIT = Path.of("assets", "shooter", "kit");

    @Test
    void whatOneRunsIntoIsWhatOneSees() throws IOException {
        Set<String> known = new TreeSet<>(), seen = new TreeSet<>();
        for (Masonry.Piece p : Masonry.all()) known.add(p.name());
        for (String family : Masonry.FAMILIES) {
            Map<String, Object> j = Json.asObject(Json.parse(Files.readString(KIT.resolve(family + ".json"), StandardCharsets.UTF_8)));
            for (String name : Json.obj(j, "pieces").keySet()) assertTrue(seen.add(name), "two pieces called " + name);
            assertTrue(Files.size(KIT.resolve(family + ".shapes")) > 100_000 && Files.isRegularFile(KIT.resolve(family + ".open")), family + ": its pictures");
        }
        assertEquals(known, seen);
        assertTrue(known.size() > 400);
    }

    @Test
    void everyStyleOfRoomsWithARoofHasAllThatTheirPlansAskFor() {
        String[] all = {"column", "pier", "pier 1", "pier 2", "pier 2 across", "pier 3", "lesene", "vault", "vault plain", "vault open", "wide vault", "wide vault open", "great vault", "great vault open",
                "arch", "arch under", "wide arch", "wall", "wall 2", "niches 1", "niches 2", "niches 3", "niches 4", "blind arches", "wall tomb", "broken wall", "candle wall", "high window",
                "wide wall", "wide niches", "wide shrine", "wide gate", "upper wall", "upper window", "upper arches", "wide upper", "wide upper rose", "wide upper arches", "door", "gate", "parapet", "grille",
                "floor", "floor 1", "floor 2", "floor 2 across", "floor 3", "floor 4", "floor grave", "floor drain", "floor broken"};
        for (Site.Style s : Site.Style.values()) {
            if (s.pieces.isEmpty()) continue;
            for (String n : all) assertTrue(Masonry.has(s.pieces + " " + n), "no " + s.pieces + " " + n);
            // one goes through a door, and through no wall
            Ground.Feel f = new Ground.Feel();
            Ground door = new Ground(Masonry.get(s.pieces + " door").parts()), wall = new Ground(Masonry.get(s.pieces + " wall").parts());
            for (double z = -1; z <= 1; z += 0.1) {
                door.near(f, -1, 0, z - 1, 1, 2.5, z + 1);
                assertTrue(door.free(f, 0, z, 0.4, 1.8, 0.5, 0), s.pieces + " door: something is in the way");
            }
            wall.near(f, -1, 0, -1, 1, 2.5, 1);
            assertFalse(wall.free(f, 0, 0, 0.4, 1.8, 0.5, 0), s.pieces + " wall: one goes through it");
        }
    }

    @Test
    void piecesAreAsLargeAsTheyLook() {
        for (Masonry.Piece p : Masonry.all()) {
            for (Ground.Part q : p.parts()) {
                float[] at = q.places();
                int[] t = q.triangles();
                assertTrue(t.length > 0 && t.length % 3 == 0, p.name());
                for (int i : t) assertTrue(i >= 0 && i * 3 < at.length, p.name());
                for (float v : at) assertTrue(Math.abs(v) < 40, p.name() + " reaches " + v + " m far");
            }
            for (double[] f : p.feet()) assertTrue(f[0] <= f[2] && f[1] <= f[3], p.name());
        }
    }
}
