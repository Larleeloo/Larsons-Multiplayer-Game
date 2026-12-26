package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.net.Server;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** Stay Buried's cabinet, and the pictures that are seen on it and on the way into the game. */
class CabinetScreenTest {

    private static final Path MODELS = Path.of("assets", "models"), PICTURES = Path.of("assets", "shooter", "pictures");

    /** How large a model is: left, foot, back, right, top, front. */
    private static double[] size(Gltf g) {
        double[] b = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0) continue;
            assertEquals(-1, n.parent, n.name + " stands where it is drawn");
            for (Gltf.Primitive p : g.meshes.get(n.mesh).primitives) {
                for (int i = 0; i < p.positions.length; i++) {
                    double v = p.positions[i] * n.s[i % 3] + n.t[i % 3];
                    b[i % 3] = Math.min(b[i % 3], v);
                    b[3 + i % 3] = Math.max(b[3 + i % 3], v);
                }
            }
        }
        return b;
    }

    @Test
    void theCabinetStandsWhereTheOthersDo() throws Exception {
        Gltf own = Gltf.load(MODELS.resolve(Assets.cabinetFile(Server.ARENA_CABINET))), common = Gltf.load(MODELS.resolve(Assets.CABINET));
        double[] a = size(own), b = size(common);
        // (the room keeps players off a box that was made for the common one: what stands out beyond that is reached into; but
        // over their heads there is room for the graveyard on top of it)
        for (int i = 0; i < 6; i++) assertEquals(b[i], a[i], i == 4 ? 0.35 : 0.12, "side " + i + ": " + Arrays.toString(a) + " for " + Arrays.toString(b));
        int triangles = 0;
        for (Gltf.Mesh m : own.meshes) for (Gltf.Primitive p : m.primitives) triangles += p.indices.length / 3;
        assertTrue(triangles < 60_000, triangles + " triangles");
        Gltf.Material glass = own.materials.stream().filter(m -> CabinetScreen.GLASS.equals(m.name)).findFirst().orElseThrow();
        assertTrue(glass.baseColorTexture >= 0 && glass.emissiveTexture >= 0, "it shows a picture before there is one that moves");
    }

    @Test
    void itsPicturesAreAllThere() throws Exception {
        for (String name : CabinetScreen.pictures()) {
            BufferedImage p = picture(name);
            assertEquals(CabinetScreen.WIDE, p.getWidth(), name);
            assertEquals(CabinetScreen.HIGH, p.getHeight(), name);
        }
    }

    @Test
    void soAreThoseOfTheTitleAndOfTheRooms() throws Exception {
        assertEquals(16 / 9.0, shape("title"), 0.01);
        assertEquals(2.68, shape("sign"), 0.02);
        for (TestRoomScreen.Place p : TestRoomScreen.Place.values()) assertTrue(shape(p.room + "_card") > 1.5, p.label);
    }

    private static double shape(String name) throws Exception {
        BufferedImage p = picture(name);
        return p.getWidth() / (double) p.getHeight();
    }

    private static BufferedImage picture(String name) throws Exception {
        Path file = PICTURES.resolve(name + ".jpg");
        assertTrue(Files.isRegularFile(file), file + " is missing");
        return ImageIO.read(file.toFile());
    }
}
