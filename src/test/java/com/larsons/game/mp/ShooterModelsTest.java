package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.world.RoomFile;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the workshop has made for the looter-shooter ({@code assets/shooter}) is what the game looks for, and no heavier than
 * the style guide allows (3D-Modeling, {@code looter_shooter/README.md}): 25,000 triangles a monster, 20,000 a gun in the
 * hand, 8,000 a showpiece, 3,000 a larger prop, 1,500 a small one.
 */
class ShooterModelsTest {

    private static final Path FOLDER = Path.of("assets", "shooter");

    /** So many triangles each part of a model has. */
    private static Map<String, Integer> parts(Gltf g) {
        Map<String, Integer> out = new HashMap<>();
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0) continue;
            int triangles = 0;
            for (Gltf.Primitive p : g.meshes.get(n.mesh).primitives) triangles += p.indices.length / 3;
            out.merge(n.name, triangles, Integer::sum);
        }
        return out;
    }

    /** What its bones are called, less what the workshop's skeletons put before a name (as {@link com.larsons.game.g3d.Skeleton#bone} finds them). */
    private static Set<String> bones(Gltf g) {
        Set<String> out = new HashSet<>();
        assertEquals(1, g.skins.size(), "one armature");
        for (int j : g.skins.getFirst().joints) {
            String name = g.nodes.get(j).name;
            out.add(name.substring(name.lastIndexOf(':') + 1));
        }
        return out;
    }

    /** A body as people have it, for {@link Limbs}, and hands with every finger. */
    private static void hasLimbs(Set<String> bones, String what) {
        for (String b : List.of("Hips", "Spine", "Spine1", "Spine2", "Neck", "Head", "jaw")) assertTrue(bones.contains(b), what + " has no " + b + ": " + bones);
        for (String side : List.of("Left", "Right")) {
            for (String b : List.of("Shoulder", "Arm", "ForeArm", "Hand", "UpLeg", "Leg", "Foot")) assertTrue(bones.contains(side + b), what + " has no " + side + b);
            for (String f : List.of("Thumb", "Index", "Middle", "Ring", "Pinky")) for (int i = 1; i <= 3; i++) assertTrue(bones.contains(side + "Hand" + f + i), what + ", " + side + f + i);
        }
    }

    @Test
    void theZombieHasWhatItWearsAndHowItMoves() throws IOException {
        Gltf g = Gltf.load(FOLDER.resolve("monsters").resolve("risen.glb"));
        hasLimbs(bones(g), "the zombie");
        Set<String> clips = new HashSet<>();
        for (Gltf.Animation a : g.animations) clips.add(a.name);
        for (String m : List.of("walk", "jog", "run")) for (char c = 'a'; c <= 'c'; c++) assertTrue(clips.contains(m + " " + c), m + " " + c + " of " + clips);
        assertTrue(clips.containsAll(List.of("idle", "strike", "grab", "throw", "flown")), clips.toString());
        Map<String, Integer> t = parts(g);
        assertEquals(Set.of("Body", "Eyes", "Hair", "Trousers", "Shirt", "Coat"), t.keySet());
        // (a coat or a shirt, never both)
        int most = t.values().stream().mapToInt(i -> i).sum() - Math.min(t.get("Shirt"), t.get("Coat"));
        assertTrue(most <= 25_000, "at its most " + most + ": " + t);
    }

    @Test
    void theGhostHasItsBonesAndItsShroud() throws IOException {
        Gltf g = Gltf.load(FOLDER.resolve("monsters").resolve("wraith.glb"));
        hasLimbs(bones(g), "the ghost");
        Map<String, Integer> t = parts(g);
        assertEquals(Set.of("Bones", "Shroud", "Eyes"), t.keySet());
        int all = t.values().stream().mapToInt(i -> i).sum();
        assertTrue(all <= 25_000, all + ": " + t);
    }

    @Test
    void nothingThatStandsAboutIsHeavierThanItMayBe() throws IOException {
        weighs(20_000, "pistol", "pistol_bolt", "pistol_glass", "pistol_hammer");
        weighs(20_000, "shotgun", "shotgun_pump", "shotgun_hammer");
        weighs(8_000, "shrine", "shrine_crystal", "shrine_rings");
        weighs(8_000, "box", "box_lid", "box_load");
        for (String s : List.of("ledger", "leaf", "wing")) weighs(3_000, s);
        for (String s : List.of("sign_guns", "sign_ammo", "sign_coins", "shell", "case")) weighs(1_500, s);
    }

    /** (Light on a corner that faces no way is no number at all, and the picture once went black from the tip of a ghost's finger that had some.) */
    @Test
    void everyCornerSaysWhichWayItFaces() throws IOException {
        for (Path p : List.of(FOLDER.resolve("monsters").resolve("risen.glb"), FOLDER.resolve("monsters").resolve("wraith.glb"),
                Path.of("assets", "models", "lobby_masculine.glb"), Path.of("assets", "models", "lobby_feminine.glb"))) {
            for (Gltf.Mesh m : Gltf.load(p).meshes) for (Gltf.Primitive q : m.primitives) face(q.normals, p + ", " + m.name);
        }
        for (String folder : List.of("things", "rooms")) {
            List<Path> all;
            try (Stream<Path> in = Files.list(FOLDER.resolve(folder))) {
                all = in.filter(f -> f.toString().endsWith(".shapes")).toList();
            }
            assertFalse(all.isEmpty(), folder);
            for (Path p : all) {
                String name = p.getFileName().toString().replace(".shapes", "");
                for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve(folder), name).shapes) face(s.ways, folder + "/" + name + ", " + s.name);
            }
        }
    }

    private static void face(float[] ways, String what) {
        for (int i = 0; i < ways.length; i += 3) {
            double l = Math.sqrt(ways[i] * ways[i] + ways[i + 1] * ways[i + 1] + ways[i + 2] * ways[i + 2]);
            assertTrue(l > 0.5 && l < 1.5, what + ": corner " + i / 3 + " faces the way " + ways[i] + ", " + ways[i + 1] + ", " + ways[i + 2]);
        }
    }

    /** What is drawn as one thing, out of these files, has no more than {@code most} triangles. */
    private static void weighs(int most, String... files) throws IOException {
        int all = 0;
        for (String f : files) {
            int n = 0;
            for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve("things"), f).shapes) n += s.triangles.length / 3;
            assertTrue(n > 0, f + " is empty");
            all += n;
        }
        assertTrue(all <= most, String.join(" + ", files) + ": " + all + " triangles, not " + most);
    }
}
