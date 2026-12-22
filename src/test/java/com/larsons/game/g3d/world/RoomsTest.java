package com.larsons.game.g3d.world;

import com.larsons.game.g3d.Camera;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The looter-shooter's rooms as they are in {@code assets/shooter}: nothing they are made of is missing, and one can walk in them. */
class RoomsTest {

    private static final Path SHOOTER = Path.of("assets/shooter"), ROOMS = SHOOTER.resolve("rooms"), THINGS = SHOOTER.resolve("things");

    @ParameterizedTest
    @ValueSource(strings = {"tomb", "graveyard"})
    void aRoomIsWhole(String name) throws IOException {
        RoomFile f = RoomFile.read(ROOMS, name);
        assertTrue(f.triangles() > 100_000);
        textures(f);
        for (RoomFile.Card c : f.cards) there(ROOMS.resolve(c.picture()));
        if (f.sky.clouds() != null) there(ROOMS.resolve(f.sky.clouds()));
        for (RoomFile.Stands s : f.things) {
            RoomFile t = RoomFile.read(THINGS, s.thing());
            assertTrue(t.triangles() > 0);
            textures(t);
        }
        there(SHOOTER.resolve("pictures").resolve(name + ".jpg"));
        assertFalse(f.lamps.isEmpty());
        for (RoomFile.Lamp l : f.lamps) assertTrue(l.watts() > 0 && l.colour()[0] >= 0);

        RoomLight light = RoomLight.read(ROOMS, f);
        assertNotNull(light, "the soft light is older than the room: ./gradlew roomLight -Proom=" + name);
        int corners = 0;
        for (RoomFile.Shape s : f.shapes) corners += s.corners();
        assertEquals(corners * 2, light.open.length);
        for (float v : light.grid) assertTrue(Float.isFinite(v));
    }

    private static void textures(RoomFile f) {
        for (RoomFile.Shape s : f.shapes) {
            for (String t : new String[]{s.surface.texture, s.surface.over}) {
                if (t == null) continue;
                for (String part : new String[]{"_colour.jpg", "_normal.jpg", "_rough.jpg"}) there(SHOOTER.resolve("surfaces").resolve(t + part));
            }
        }
    }

    private static void there(Path p) {
        assertTrue(Files.isRegularFile(p), p + " is missing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"tomb", "graveyard"})
    void oneCanWalkInIt(String name) throws IOException {
        RoomFile f = RoomFile.read(ROOMS, name);
        int nv = 0, nt = 0;
        for (RoomFile.Shape s : f.shapes) {
            nv += s.places.length;
            nt += s.triangles.length;
        }
        float[] places = new float[nv];
        int[] triangles = new int[nt], from = new int[f.shapes.size() + 1];
        int v = 0, t = 0, one = 0;
        for (RoomFile.Shape s : f.shapes) {
            from[one++] = t / 3;
            System.arraycopy(s.places, 0, places, v, s.places.length);
            for (int i : s.triangles) triangles[t++] = i + v / 3;
            v += s.places.length;
        }
        from[one] = t / 3;
        Bvh rays = Bvh.of(places, triangles);
        assertNotNull(f.walk);
        Walker w = new Walker(rays, places, triangles, i -> {
            int at = java.util.Arrays.binarySearch(from, i);
            return f.shapes.get(at >= 0 ? at : -at - 2).surface.sways;
        }, f.walk);
        // from where its picture was taken, a good way in
        assertTrue(f.stand[0] > f.walk[0] && f.stand[0] < f.walk[2] && f.stand[2] > f.walk[1] && f.stand[2] < f.walk[3]);
        assertTrue(w.stand(f.stand[0], f.stand[2], f.stand[1]));
        assertEquals(1.65, f.stand[1] - w.y, 0.12, "the picture was taken at the height of the eyes");
        double z = w.z;
        for (int i = 0; i < 300; i++) w.walk(0, -0.02);
        assertEquals(z - 6, w.z, 0.5);
        // the speed test's way runs through no wall
        assertTrue(f.tour.size() > 3);
        Tour tour = new Tour(f);
        Camera a = new Camera(), b = new Camera();
        Bvh.Hit h = new Bvh.Hit();
        int steps = 400;
        for (int i = 0; i < steps; i++) {
            tour.at(i / (double) steps, a);
            tour.at((i + 1) / (double) steps, b);
            double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l > 1e-6) {
                assertFalse(rays.blocked((float) a.x, (float) a.y, (float) a.z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) l + 0.25f, h),
                        "something is in the way at " + a.x + ", " + a.y + ", " + a.z);
            }
        }
    }
}
