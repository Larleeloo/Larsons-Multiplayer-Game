package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Stash;
import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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
        weighs(8_000, "shrine", "shrine_crystal", "shrine_rings");
        weighs(8_000, "box", "box_lid", "box_load");
        for (String s : List.of("ledger", "leaf", "wing")) weighs(3_000, s);
        for (String s : List.of("sign_guns", "sign_ammo", "sign_coins", "sign_items")) weighs(1_500, s);
        weighs(8_000, "shop", "shop_lamps");
    }

    /** Every item there is has a model of its own, and the shop a niche with a lamp for each of its guns and a glass for each kind of ammo. */
    @Test
    void whatIsFoundAndSoldHasAModel() throws IOException {
        Map<String, Integer> items = new HashMap<>();
        for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve("things"), "items").shapes) items.merge(s.name, s.triangles.length / 3, Integer::sum);
        Set<String> all = new HashSet<>();
        for (Item i : Item.values()) all.add(i.name().toLowerCase(Locale.ROOT));
        assertEquals(all, items.keySet());
        items.forEach((name, triangles) -> assertTrue(triangles <= 1_500, name + ": " + triangles));
        Set<String> lamps = new HashSet<>();
        for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve("things"), "shop_lamps").shapes) lamps.add(s.name);
        Map<String, Object> shop = RoomFile.read(FOLDER.resolve("things"), "shop").json;
        assertEquals(Stash.OFFERS, Json.asArray(shop.get("niches")).size());
        assertEquals(Stash.OFFERS, lamps.size());
        for (int i = 0; i < Stash.OFFERS; i++) assertTrue(lamps.contains("lamp " + i), "lamp " + i);
        assertEquals(Ammo.KINDS, Json.asArray(shop.get("hoppers")).size());
    }

    /** What the workshop calls the file of {@code k}'s parts (as {@link ShooterProps} does). */
    private static String file(Gun.Kind k) {
        return k.label.replace(' ', '_').toLowerCase(Locale.ROOT);
    }

    /** Of the heaviest of its parts, a gun is no heavier in the hand than it may be. (What it is loaded with comes on top: a belt, a rocket that waits.) */
    @Test
    void aGunIsNoHeavierThanItMayBeWhicheverPartsItHas() throws IOException {
        for (Gun.Kind k : Gun.Kind.values()) {
            // (a part is a shape for each surface it has)
            Map<String, Integer> each = new HashMap<>(), most = new HashMap<>();
            for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve("things"), file(k)).shapes) each.merge(s.name, s.triangles.length / 3, Integer::sum);
            each.forEach((name, triangles) -> most.merge(name.substring(0, name.lastIndexOf(' ')), triangles, Math::max));
            int round = most.remove("round"), all = most.values().stream().mapToInt(i -> i).sum();
            assertTrue(all <= 20_000, k + ": " + all + " " + most);
            assertTrue(round > 0 && round <= (k.launches() ? 3_000 : 1_500), k + ": " + round + " triangles a round");
        }
    }

    /** Every gun there can be has all its parts, and a place for each hand and for whatever moves on it. */
    @Test
    void aGunHasWhatTheHandsOnItLookFor() throws IOException {
        for (Gun.Kind k : Gun.Kind.values()) {
            RoomFile f = RoomFile.read(FOLDER.resolve("things"), file(k));
            Set<String> names = new HashSet<>();
            for (RoomFile.Shape s : f.shapes) names.add(s.name);
            int[] many = new int[5];
            String[] parts = {"frame", "barrel", "stock", "magazine", "sights"};
            for (int i = 0; i < 5; i++) {
                while (names.contains(parts[i] + " " + many[i])) many[i]++;
                assertTrue(many[i] >= 2, k + " has " + many[i] + " of " + parts[i]);
            }
            Handling h = Handling.of(k);
            Map<String, Object> at = Json.asObject(f.json.get("held"));
            for (String what : List.of("left", "sight", "feeds", "port", "shines")) assertEquals(3, Json.asArray(at.get(what)).size(), k + ", " + what);
            assertEquals(many[1], Json.asArray(at.get("muzzle")).size(), k + ": a muzzle for each barrel");
            assertEquals(h.works != Handling.Works.NOTHING, names.contains("slides 0") && names.contains("slides " + (many[0] - 1)), k + ": what its bolt is, for each frame");
            assertEquals(h.drawn > 0 || h.works == Handling.Works.BOLT, at.get("handle") != null, k + ": a handle to draw it by");
            assertEquals(h.works == Handling.Works.BOLT, at.get("axis") != null, k + ": what its bolt turns about");
            assertEquals(names.contains("hammer 0"), at.get("hangs") != null, k + ": what its hammer turns about");
            assertEquals(k == Gun.Kind.LMG, at.get("belt") != null, k + ": a belt");
            assertEquals(k.launches(), at.get("rack") != null, k + ": a rack");
        }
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
