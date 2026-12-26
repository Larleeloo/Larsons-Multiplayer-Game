package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.world.RoomFile;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Item;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Stash;
import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * the style guide allows (3D-Modeling, {@code looter_shooter/README.md}): 25,000 triangles a monster, 60,000 a boss, 20,000 a
 * gun in the hand, 8,000 a showpiece, 3,000 a larger prop, 1,500 a small one.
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

    /** The parts of each monster, as the game asks for them by name: one that is called something else has no glow, or hangs on all of its kind alike. */
    private static Set<String> wears(Monster.Kind k) {
        return switch (k) {
            case ZOMBIE -> Set.of("Body", "Eyes", "Hair", "Trousers", "Shirt", "Coat");
            case GHOST -> Set.of("Bones", "Shroud", "Eyes");
            case CRAWLER -> Set.of("Body", "Spine", "Shirt", "Hair", "Eyes");
            case SKELETON -> Set.of("Bones", "Feet", "Coat", "Hat", "Belts", "Boots", "Rifle", "Eyes");
            case MUMMY -> Set.of("Body", "Mask", "Ends", "Skirts", "Eyes");
            case HOUND -> Set.of("Body", "Collar", "Fur", "Eyes");
            case BLOATED -> Set.of("Body", "Rope", "Glow", "Shirt", "Hair", "Eyes");
            case SPECTRE -> Set.of("Robe", "Mantle", "Collar", "Hood", "Crown", "Chain", "Hands", "Eyes");
            case GRAVEDIGGER -> Set.of("Body", "Apron", "Scarf", "Lantern", "Shovel", "Glow", "Eyes");
            case WRAITH -> Set.of("Body", "Cloak", "Shroud", "Shawl", "Cowl", "Bands", "Throat", "Eyes");
            case BANSHEE -> Set.of("Body", "Gown", "Over", "Girdle", "Sleeves", "Hair", "Locks", "Throat", "Eyes");
            case GUARD -> Set.of("Body", "Flange", "Spikes", "Keys", "Cloth", "Cloak", "Gun", "Eyes");
            case REAPER -> Set.of("Robe", "Coat", "Cape", "Hood", "Skull", "Hands", "Belt", "Trophies", "Glass", "Sand", "Scythe", "Edge", "Halo", "Eyes");
            case BEAST -> Set.of("Hide", "Mound", "Skull", "Jaw", "Horns", "Ribs", "Legs", "Tail", "Stones", "Spears", "Roots", "Core", "Fur", "Eyes");
            case SEXTON -> Set.of("Body", "Works", "Driver", "Fire", "Heat", "Lamp", "Eyes");
            case DUMMY -> Set.of();
        };
    }

    /** The bones each has besides a person's: what it carries, and what else of it moves. */
    private static List<String> own(Monster.Kind k) {
        return switch (k) {
            case BLOATED -> List.of("belly");
            case SKELETON -> List.of("rifle", "hat");
            case GUARD -> List.of("gun");
            case GRAVEDIGGER -> List.of("shovel", "lantern 1");
            case SPECTRE -> List.of("crown");
            case REAPER -> List.of("scythe", "skull");
            default -> List.of();
        };
    }

    /** So many ways to walk each of those on two feet has; 0: it has no clips, the game moves it bone by bone. */
    private static int gaits(Monster.Kind k) {
        return switch (k) {
            case ZOMBIE -> 3;
            case MUMMY, SKELETON -> 2;
            case BLOATED, GRAVEDIGGER, GUARD -> 1;
            default -> 0;
        };
    }

    @Test
    void everyMonsterHasWhatTheGameLooksForAndIsNoHeavierThanItMayBe() throws IOException {
        for (Monster.Kind k : Monster.Kind.values()) {
            if (k == Monster.Kind.DUMMY) continue;
            Gltf g = Gltf.load(FOLDER.resolve("monsters").resolve(ShooterProps.file(k) + ".glb"));
            Map<String, Integer> t = parts(g);
            assertEquals(wears(k), t.keySet(), k + "'s parts");
            int all = t.values().stream().mapToInt(i -> i).sum();
            // (a coat or a shirt, never both)
            if (k == Monster.Kind.ZOMBIE) all -= Math.min(t.get("Shirt"), t.get("Coat"));
            assertTrue(all <= (k.boss() ? 60_000 : 25_000), k + " has " + all + " triangles: " + t);
            Set<String> bones = bones(g);
            // (the hound and the Beast go on four legs and on six, and the Sexton is a machine)
            if (k != Monster.Kind.HOUND && k != Monster.Kind.BEAST && k != Monster.Kind.SEXTON) hasLimbs(bones, k.label);
            for (String b : own(k)) assertTrue(bones.contains(b), k + " has no " + b + ": " + bones);
            Set<String> clips = new HashSet<>();
            for (Gltf.Animation a : g.animations) clips.add(a.name);
            for (String m : List.of("walk", "jog", "run")) for (int i = 0; i < gaits(k); i++) assertTrue(clips.contains(m + " " + (char) ('a' + i)), k + ", " + m + " " + i + " of " + clips);
            if (gaits(k) > 0) assertTrue(clips.containsAll(List.of("idle", "flown")), k + ": " + clips);
            if (k == Monster.Kind.ZOMBIE) assertTrue(clips.containsAll(List.of("strike", "grab", "throw")), clips.toString());
        }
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
        List<Path> bodies = new ArrayList<>(List.of(Path.of("assets", "models", "lobby_masculine.glb"), Path.of("assets", "models", "lobby_feminine.glb")));
        bodies.addAll(in("monsters", ".glb"));
        for (Path p : bodies) for (Gltf.Mesh m : Gltf.load(p).meshes) for (Gltf.Primitive q : m.primitives) face(q.normals, p + ", " + m.name);
        for (String folder : List.of("things", "rooms")) {
            for (Path p : in(folder, ".shapes")) {
                String name = p.getFileName().toString().replace(".shapes", "");
                for (RoomFile.Shape s : RoomFile.read(FOLDER.resolve(folder), name).shapes) face(s.ways, folder + "/" + name + ", " + s.name);
            }
        }
    }

    /** The files of one kind in one of the workshop's folders: there are some. */
    private static List<Path> in(String folder, String kind) throws IOException {
        try (Stream<Path> all = Files.list(FOLDER.resolve(folder))) {
            List<Path> out = all.filter(f -> f.toString().endsWith(kind)).toList();
            assertFalse(out.isEmpty(), folder);
            return out;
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
