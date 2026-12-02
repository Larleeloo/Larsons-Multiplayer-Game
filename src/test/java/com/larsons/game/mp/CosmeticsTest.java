package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The wardrobe's catalogue, the looks it makes, and the two characters' models it has to match. */
class CosmeticsTest {

    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void aNewPlayerIsDressedAndNeedsNoCleaning(String body) {
        Appearance a = Cosmetics.defaults(body);
        assertEquals(body, a.body());
        assertEquals(a, Cosmetics.clean(a));
        assertNotNull(Cosmetics.worn(a, Cosmetics.Slot.SHIRT));
        assertNotNull(Cosmetics.worn(a, Cosmetics.Slot.PANTS));
        assertNotNull(Cosmetics.worn(a, Cosmetics.Slot.UNDERWEAR));
    }

    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void theFaceIsPickedFeatureByFeatureAndAlwaysWorn(String body) {
        Appearance a = Cosmetics.defaults(body);
        for (Cosmetics.Slot f : Cosmetics.FACE) {
            assertTrue(f.required(body), f.key + " is always worn");
            assertNotNull(Cosmetics.worn(a, f), f.key);
        }
        // a feature taken off comes back as its first style; one changed is drawn instead of the old
        Appearance bare = Cosmetics.clean(a.with("nose", null).with("eyes", "violetombre").with("mouth", "heart"));
        assertEquals("straight", bare.get("nose"));
        Map<String, List<String>> covers = Map.of();
        List<String> model = List.of("body", "body_head", "eyes_hazel", "eyes_violetombre", "nose_straight",
                "nose_button", "mouth_full", "mouth_full~1", "mouth_heart", "mouth_heart~1", "mouth_heart~2");
        Set<String> show = Cosmetics.parts(bare, model, covers);
        assertTrue(show.containsAll(List.of("eyes_violetombre", "nose_straight", "mouth_heart", "mouth_heart~1",
                "mouth_heart~2")), show.toString());
        assertFalse(show.contains("eyes_hazel"));
        assertFalse(show.contains("mouth_full~1"), "the other mouth's teeth");
        // the eyes have no colour of their own to pick; the brows share the hair's, the rest the skin's
        assertNull(Cosmetics.Slot.EYES.tint);
        assertEquals("hair", Cosmetics.Slot.BROWS.tint);
        assertEquals("skin", Cosmetics.Slot.NOSE.tint);
        // in first person the face is left out with the head
        for (String p : List.of("eyes_hazel", "brows_soft", "nose_button", "mouth_heart~1", "ears_elven")) {
            assertTrue(Avatar.headPart(p), p);
        }
        assertFalse(Avatar.headPart("shirt_tee"));
    }

    @Test
    void cleaningTakesOffWhatIsNotInTheCatalogueAndPutsOnWhatMustBeWorn() {
        Appearance sent = Appearance.parse("body=feminine;skin=zzzzzz;hat=crown;shirt=tee;shirt.color=nothex;"
                + "glasses=round");
        Appearance a = Cosmetics.clean(sent);
        assertNull(a.get("hat"), "no such hat");
        assertEquals("round", a.get("glasses"));
        assertEquals("tee", a.get("shirt"));
        assertNull(a.get("shirt.color"), "not a colour");
        assertNull(a.get("skin"), "not a colour");
        // underwear always; on the feminine body a top under nothing
        assertEquals(Cosmetics.Slot.UNDERWEAR.styles.get(0).key(), a.get("underwear"));
        assertEquals(Cosmetics.Slot.UNDERTOP.styles.get(0).key(), a.get("undertop"));
        Appearance m = Cosmetics.clean(Appearance.parse("body=masculine"));
        assertNull(m.get("undertop"));
        assertNotNull(m.get("underwear"));
    }

    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void surpriseMeLooksAreWearableAndTheSameForTheSameSeed(String body) {
        for (int seed = 0; seed < 60; seed++) {
            Appearance a = Cosmetics.random(body, new Random(seed));
            assertEquals(a, Cosmetics.clean(a), "seed " + seed);
            assertEquals(body, a.body());
            assertEquals(a, Cosmetics.random(body, new Random(seed)));
            assertTrue(a.toLine().length() <= Appearance.MAX_LENGTH, "fits on the wire: " + a.toLine().length());
        }
    }

    @Test
    void underwearStaysOffUnderTrousersAndWhatIsWornCoversTheSkin() {
        Appearance a = Cosmetics.defaults(Appearance.MASCULINE);
        Map<String, List<String>> covers = Map.of("shirt_tee", List.of("chest", "belly"),
                "pants_jeans", List.of("hips", "groin"));
        Set<String> show = Cosmetics.parts(a, Cosmetics.allParts(), covers);
        assertTrue(show.contains("shirt_tee"));
        assertTrue(show.contains("pants_jeans"));
        assertFalse(show.contains("underwear_boxers"), "under the jeans");
        assertFalse(show.contains("body_chest"), "under the tee");
        assertFalse(show.contains("body_groin"), "under the jeans");
        assertTrue(show.contains("body_head"));
        for (Cosmetics.Slot f : Cosmetics.FACE) assertTrue(show.contains(f.part(Cosmetics.worn(a, f))), "the " + f.key);

        Appearance noPants = a.with("pants", null);
        Set<String> show2 = Cosmetics.parts(noPants, Cosmetics.allParts(), covers);
        assertTrue(show2.contains("underwear_boxers"));
        // a part the model lacks is never asked for
        Set<String> few = Cosmetics.parts(a, List.of("body_head", "shirt_tee"), covers);
        assertEquals(Set.of("body_head", "shirt_tee"), few);
    }

    /** The models from 3D-Modeling and this catalogue have to agree, part for part and clip for clip. */
    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void theCharacterModelHasEveryPartAndAnimation(String body) throws Exception {
        Gltf g = Gltf.load(Path.of("assets", "models", Assets.bodyFile(body)));
        Set<String> parts = new HashSet<>();
        Map<String, Object> coversOf = new HashMap<>();
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0) continue;
            String name = n.name.isEmpty() ? g.meshes.get(n.mesh).name : n.name;
            parts.add(name);
            if (n.extras.get("covers") != null) coversOf.put(name, n.extras.get("covers"));
        }
        List<String> catalogue = Cosmetics.allParts();
        for (String p : catalogue) assertTrue(parts.contains(p), body + " model has no " + p);
        // (a part may come in cells, <part>~k, each hidden by what covers it, and in variants made to lie
        // over another item, <part>@<item>: both are the item's)
        for (String p : parts) {
            assertTrue(catalogue.contains(Cosmetics.item(p)), body + " model's " + p + " is not in the catalogue");
            String over = Cosmetics.over(p);
            if (over != null) assertTrue(catalogue.contains(over), body + " model's " + p + " lies over no item");
        }
        // clothes say what they hide
        assertTrue(coversOf.containsKey("shirt_tee"), "shirt_tee covers nothing");
        assertTrue(coversOf.containsKey("pants_jeans"), "pants_jeans covers nothing");

        Set<String> clips = new HashSet<>();
        for (Gltf.Animation a : g.animations) clips.add(a.name);
        for (String c : List.of("idle", "walk", "run", "sprint", "crouch_idle", "crouch_walk", "jump", "fall")) {
            assertTrue(clips.contains(c), body + " has no " + c + " animation");
        }
        for (Emote e : Emote.values()) assertTrue(clips.contains(e.clip), body + " has no " + e.clip + " animation");
    }

    /**
     * Each shoe and sock follows its own foot: no triangle has a corner
     * moved mostly by a left bone and another moved mostly by a right one,
     * or the pair stretches into a sheet between the feet as the legs part;
     * and the half on the character's left (+x) follows the left foot, the
     * half on the right the right one, so neither foot drags the whole pair.
     */
    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void shoesAndSocksFollowTheirOwnFoot(String body) throws Exception {
        Gltf g = Gltf.load(Path.of("assets", "models", Assets.bodyFile(body)));
        Set<String> checked = new HashSet<>();
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0 || n.skin < 0 || !(n.name.startsWith("shoes_") || n.name.startsWith("socks_"))) continue;
            int[] bones = g.skins.get(n.skin).joints;
            for (Gltf.Primitive p : g.meshes.get(n.mesh).primitives) {
                int[] side = new int[p.vertexCount];
                for (int v = 0; v < p.vertexCount; v++) {
                    int best = 0;
                    for (int k = 1; k < 4; k++) if (p.weights[v * 4 + k] > p.weights[v * 4 + best]) best = k;
                    String bone = g.nodes.get(bones[p.joints[v * 4 + best]]).name;
                    side[v] = bone.contains("Left") ? 1 : bone.contains("Right") ? -1 : 0;
                    // 4 cm either side of the middle: clearly one foot's
                    float x = p.positions[v * 3];
                    if (Math.abs(x) > 0.04f) {
                        assertEquals(x > 0 ? 1 : -1, side[v], body + " " + n.name + ": a vertex at x " + x
                                + " follows " + bone);
                    }
                }
                for (int t = 0; t < p.indices.length; t += 3) {
                    int a = side[p.indices[t]], b = side[p.indices[t + 1]], c = side[p.indices[t + 2]];
                    boolean both = Math.min(a, Math.min(b, c)) < 0 && Math.max(a, Math.max(b, c)) > 0;
                    assertFalse(both, body + " " + n.name + ": a triangle tied to both feet");
                }
            }
            checked.add(Cosmetics.item(n.name));
        }
        assertEquals(6, checked.size(), "three shoes and three socks: " + checked);
    }
}
