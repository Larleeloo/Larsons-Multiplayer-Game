package com.larsons.game.g3d.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A plain little room on disk, read back: its shapes, its soft light, how open its corners lie, and what a shot leaves in it. */
class SmallRoomTest {

    @TempDir
    Path folder;

    private static final String GREY = "\"surfaces\": {\"plaster\": {\"colour\": [0.5, 0.5, 0.5], \"rough\": 0.9}}";

    private Room load(String name) throws IOException {
        try (Textures none = new Textures(folder, Quality.LOW, false)) {
            return Room.load(folder, name, none);
        }
    }

    /** Four metres every way, one lamp in the middle. */
    private void closed(String more) throws IOException {
        closed(100, more);
    }

    private void closed(int watts, String more) throws IOException {
        new SmallRoom().box("plaster", -2, 0, -2, 2, 4, 2, true, 6).write(folder, "closed",
                GREY + ", \"inside\": true, \"lamps\": [{\"at\": [0, 2, 0], \"colour\": [1, 0.5, 0.25], \"watts\": " + watts + ", \"kind\": \"lamp\"}]" + more);
    }

    @Test
    void whatIsWrittenIsRead() throws IOException {
        SmallRoom s = new SmallRoom().box("plaster", -3, 0, -2, 5, 3, 4, true, 3).flat("tile", 0, 1, 0, 0, 0, 1.5, 2, 0.3, 0, 4);
        s.write(folder, "two", "\"surfaces\": {\"plaster\": {}, \"tile\": {\"sways\": true, \"tint\": [1, 0.5, 0.2]}}, \"walk\": [-1, -2, 3, 4],"
                + " \"tour\": [[0, 1, 2, 3, 4, 5], [1, 2], [6, 5, 4, 3, 2, 1]], \"rain\": 0.5, \"stand\": {\"at\": [1, 1.6, 2], \"look\": [0, 1, -3], \"across\": 75}");
        RoomFile f = RoomFile.read(folder, "two");
        assertEquals(List.of("plaster", "tile"), f.shapes.stream().map(x -> x.name).toList());
        assertEquals(6 * 18 + 32, f.triangles());
        float[] p = s.places();
        int at = 0;
        for (RoomFile.Shape x : f.shapes) {
            for (int i = 0; i < x.places.length; i++) assertEquals(p[at + i], x.places[i], 1e-3);
            for (int i = 0; i < x.ways.length; i += 3) {
                double l = Math.sqrt(x.ways[i] * x.ways[i] + x.ways[i + 1] * x.ways[i + 1] + x.ways[i + 2] * x.ways[i + 2]);
                assertEquals(1, l, 1e-4);
            }
            at += x.places.length;
        }
        RoomFile.Shape tile = f.shapes.get(1);
        assertTrue(tile.surface.sways && tile.ways[1] > 0.98, "it faces up");
        assertArrayEquals(new float[]{-1, -2, 3, 4}, f.walk);
        assertEquals(2, f.tour.size(), "a stop that is not one is passed over");
        assertEquals(0.5f, f.rain);
        assertEquals(75, f.across);
        assertNull(f.beam);
        assertNull(f.area);
    }

    @Test
    void brokenFilesSaySo() throws IOException {
        closed("");
        Path p = folder.resolve("closed.shapes");
        byte[] all = Files.readAllBytes(p);
        Files.write(p, java.util.Arrays.copyOf(all, all.length / 2));
        assertThrows(IOException.class, () -> RoomFile.read(folder, "closed"));
        Files.write(p, new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9});
        assertThrows(IOException.class, () -> RoomFile.read(folder, "closed"));
        assertThrows(IOException.class, () -> RoomFile.read(folder, "nowhere"));
    }

    @Test
    void theSoftLightIsWhatBouncesOffTheWalls() throws IOException {
        closed("");
        Room r = Room.forLight(folder, "closed", folder, new RoomLight.Care(24, 1024, 8, 0.5f, 2));
        RoomLight l = r.light;
        // the lamp's 100 W fall on 96 square metres, and half of it goes on, twice: that much from every side, on the whole
        double e = 100 / 96.0, all = e * (0.5 + 0.25) / Math.PI;
        int n = l.nx * l.ny * l.nz;
        double[] mean = new double[3];
        for (int i = 0; i < n; i++) for (int c = 0; c < 3; c++) mean[c] += l.grid[i * 12 + c * 4] / n;
        assertEquals(all, mean[0], all * 0.12);
        assertEquals(all * 0.5, mean[1], all * 0.06);
        assertEquals(all * 0.25, mean[2], all * 0.03);
        // in the middle none of the six sides is brighter than the one across
        int i = (l.nx / 2 + l.nx * (l.ny / 2 + l.ny * (l.nz / 2))) * 12;
        double x = l.from[0] + l.step[0] * (l.nx / 2), y = l.from[1] + l.step[1] * (l.ny / 2);
        if (Math.abs(x) < 0.1 && Math.abs(y - 2) < 0.1) for (int k = 1; k < 4; k++) assertEquals(0, l.grid[i + k], all * 0.08);
    }

    /** Whatever the quality: what a lamp lights there and then, and what of its light is kept in the grid, are all its light. */
    @Test
    void whatALampSendsPastItsReachIsInTheSoftLight() throws IOException {
        closed(5, "");
        Room r = Room.forLight(folder, "closed", folder, new RoomLight.Care(8, 64, 32, 0.5f, 1));
        RoomLight l = r.light;
        Lamp lamp = r.lamps.get(0);
        float before = 100;
        for (Quality q : Quality.values()) {
            lamp.nearer(q.nearer);
            float[] all = l.all(q.nearer);
            int past = 0;
            for (int i = 0; i < l.nx * l.ny * l.nz; i++) {
                double x = l.from[0] + i % l.nx * l.step[0], y = l.from[1] + i / l.nx % l.ny * l.step[1], z = l.from[2] + i / (l.nx * l.ny) * l.step[2];
                float d2 = (float) (x * x + (y - 2) * (y - 2) + z * z);
                if (d2 < 0.6) continue;                         // (so near it, half a step to the side is another light)
                double whole = 5 * Lamp.WATTS / d2, here = 5 * Lamp.WATTS * Lamp.fade(d2, lamp.reach), kept = (all[i * 12] - l.grid[i * 12]) * 4 * Math.PI;
                assertEquals(whole, here + kept, whole * 0.2, q + " at " + Math.sqrt(d2) + " m");
                assertEquals((all[i * 12 + 4] - l.grid[i * 12 + 4]) * 2, all[i * 12] - l.grid[i * 12], 1e-4, "green is half as strong as red");
                if (here == 0) past++;
            }
            assertTrue(q.ordinal() == 0 || lamp.reach > before, q + ": a lamp reaches farther the better the picture");
            assertTrue(q != Quality.LOW || past > 50, "at Low most of the room is past its reach");
            before = lamp.reach;
        }
        assertSame(l.grid, l.all(3), "nobody asks for that");
    }

    @Test
    void theSoftLightIsKeptAndKnowsWhenItIsOutOfDate() throws IOException {
        closed("");
        Room r = Room.forLight(folder, "closed", folder, new RoomLight.Care(8, 64, 2, 1, 2));
        r.keepLight(folder);
        RoomLight back = RoomLight.read(folder, RoomFile.read(folder, "closed"));
        assertNotNull(back);
        assertArrayEquals(r.light.open, back.open);
        for (int i = 0; i < back.grid.length; i++) assertEquals(r.light.grid[i], back.grid[i], 1e-3 + Math.abs(back.grid[i]) * 2e-3);
        for (int k = 0; k < back.far.length; k++) assertArrayEquals(r.light.far[k], back.far[k], 1e-3f);
        closed(", \"faint\": 0.02");
        assertNull(RoomLight.read(folder, RoomFile.read(folder, "closed")), "the lamps reach less far now");
    }

    @Test
    void cornersAreDarkerThanTheOpen() throws IOException {
        closed("");
        Room r = Room.forLight(folder, "closed", folder, new RoomLight.Care(64, 64, 2, 1, 1));
        int middle = -1, edge = -1, corner = -1;
        for (int v = 0; v < r.places.length / 3; v++) {
            float x = r.places[v * 3], y = r.places[v * 3 + 1], z = r.places[v * 3 + 2];
            boolean floor = v * 3 < r.places.length && y < 1e-3 && up(r, v) > 0.9;
            if (!floor) continue;
            boolean ex = Math.abs(x) > 1.99, ez = Math.abs(z) > 1.99;
            if (Math.abs(x) < 0.01 && Math.abs(z) < 0.01) middle = v;
            if (ex && Math.abs(z) < 0.01) edge = v;
            if (ex && ez) corner = v;
        }
        int m = r.light.open[middle * 2] & 255, e = r.light.open[edge * 2] & 255, c = r.light.open[corner * 2] & 255;
        assertEquals(255, m);
        assertTrue(e > 90 && e < 190, "beside a wall about half is open: " + e);
        assertTrue(c < e - 30, "in a corner less: " + c + " and " + e);
    }

    private static float up(Room r, int v) {
        for (int t = 0; t < r.triangles.length; t++) {
            if (r.triangles[t] != v) continue;
            float[] c = new float[8];
            r.corner(t / 3, t % 3, c);
            return c[4];
        }
        return 0;
    }

    @Test
    void aMarkIsCutToWhatWasHit() throws IOException {
        new SmallRoom().flat("plaster", -2, 0, -2, 0, 0, 4, 4, 0, 0, 16).box("plaster", 0.5, 0, -0.5, 1.5, 1, 0.5, false, 5).write(folder, "marked", GREY);
        Room r = load("marked");
        assertEquals(4, area(Marks.cut(r, new float[]{-1, 0, -1}, new float[]{0, 1, 0}, 0.2f, 0.7)), 1e-3, "all of it is on the floor");
        assertEquals(2, area(Marks.cut(r, new float[]{-1, 0, -2}, new float[]{0, 1, 0}, 0.2f, 0)), 1e-3, "half of it is over the edge");
        // on the box's top beside its edge: nothing of it runs down the side or onto the floor
        List<float[]> top = Marks.cut(r, new float[]{0.6f, 1, 0}, new float[]{0, 1, 0}, 0.2f, 0);
        assertEquals(3, area(top), 1e-3);
        for (float[] v : top) {
            assertEquals(1, v[4], 1e-4);
            for (int k = 0; k < 3; k++) assertTrue(Math.abs(v[k]) < 1.001);
        }
    }

    /** How much of a mark's own square (from -1 to 1 both ways) its triangles cover. */
    private static double area(List<float[]> t) {
        double sum = 0;
        for (int i = 0; i < t.size(); i += 3) {
            float[] a = t.get(i), b = t.get(i + 1), c = t.get(i + 2);
            sum += Math.abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2;
        }
        return sum;
    }
}
