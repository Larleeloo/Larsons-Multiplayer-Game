package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.tokens.Unlockables;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every breed (colour, pattern) of every pet there is to adopt has its model, as the game looks for
 * it: mid-poly, skinned, with every animation it is drawn with, and saying of itself which breed it
 * is, how big it is and how fast it goes.
 */
class PetModelsTest {

    private static final Path MODELS = Path.of("assets", "models");

    /** The file the game draws {@code p} from: the breed's own, else its kind's (null: neither). */
    private static Path file(Unlockables.PetPick p) {
        for (String f : Pet.files(p)) if (Files.isRegularFile(MODELS.resolve(f))) return MODELS.resolve(f);
        return null;
    }

    /** The armature's extras, where the pet says what it is (as {@link Pet.Body} reads them). */
    private static Map<String, Object> extras(Gltf g) {
        for (Gltf.Node n : g.nodes) if (n.extras.containsKey("pet")) return n.extras;
        return Map.of();
    }

    private static double num(Map<String, Object> ex, String key) {
        return ex.get(key) instanceof Number n ? n.doubleValue() : 0;
    }

    @Test
    void everyBreedOfEveryPetHasItsModelFullyAnimated() throws IOException {
        int breeds = 0;
        for (Unlockables.Item item : Unlockables.of(Unlockables.Kind.PET)) {
            for (int v = 0; v < item.variants().size(); v++) {
                Unlockables.PetPick pick = new Unlockables.PetPick(item, v);
                Path f = file(pick);
                assertNotNull(f, "no model for " + pick.value() + " (" + pick.label() + ")");
                Gltf g = Gltf.load(f);
                String what = pick.value() + " (" + f.getFileName() + ")";

                Set<String> clips = new HashSet<>();
                for (Gltf.Animation a : g.animations) clips.add(a.name);
                List<String> need = new ArrayList<>(List.of("idle", "walk", "run", "sprint", "sit", "lie", "jump"));
                if (Pet.pettable(pick)) need.addAll(List.of("happy", "eat"));
                assertTrue(clips.containsAll(need), what + " has " + clips + ", needs " + need);
                assertEquals(1, g.skins.size(), what + ": one armature");

                int triangles = 0;
                for (Gltf.Mesh m : g.meshes) for (Gltf.Primitive p : m.primitives) triangles += p.indices.length / 3;
                assertTrue(triangles >= 4_000 && triangles <= 20_000, what + ": mid-poly, not " + triangles);

                Map<String, Object> ex = extras(g);
                assertEquals(item.petKey(), ex.get("pet"), what);
                assertEquals(v, (int) num(ex, "variant"), what);
                assertEquals(item.variants().get(v), ex.get("breed"), what);
                double walk = num(ex, "walk_speed"), run = num(ex, "run_speed"), sprint = num(ex, "sprint_speed");
                assertTrue(0 < walk && walk < run && run < sprint, what + ": " + walk + ", " + run + ", " + sprint);
                assertTrue(num(ex, "size") > 0, what);
                breeds++;
            }
        }
        assertEquals(55, breeds);
    }

    @Test
    void eachPetIsWhatThePrizeCounterSays() throws IOException {
        // the tiger full-sized, the stegosaurus tiny, the snail in a hurry
        assertTrue(size("tiger-0") >= 1, "a full-sized tiger");
        for (int v = 0; v < 3; v++) assertTrue(size("stegosaurus-" + v) < 0.4, "a tiny stegosaurus");
        assertTrue(num(extras(load("snail-0")), "sprint_speed") >= 2, "a snail that hurries keeps up");
        // the narwhal swims through the air; the rest keep to the floor
        for (Unlockables.Item item : Unlockables.of(Unlockables.Kind.PET)) {
            double hover = num(extras(load(item.petKey() + "-0")), "hover");
            if (item.petKey().equals("narwhal")) assertTrue(hover > 0.5, "the narwhal floats: " + hover);
            else assertEquals(0, hover, item.petKey());
        }
        // the space alien's patterns glow
        for (int v = 0; v < 20; v++) {
            Gltf g = load("alien-" + v);
            assertTrue(g.materials.stream().anyMatch(m -> m.name.endsWith("_skin") && m.emissiveTexture >= 0),
                    "alien-" + v + " glows");
        }
    }

    private static Gltf load(String value) throws IOException {
        Unlockables.PetPick p = Unlockables.pet(value);
        assertNotNull(p, value);
        return Gltf.load(file(p));
    }

    private static double size(String value) throws IOException {
        return num(extras(load(value)), "size");
    }
}
