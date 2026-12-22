package com.larsons.game.mp;

import com.larsons.game.g3d.Gltf;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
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
        // the v2 model's own hair and underwear
        boolean fem = body.equals(Appearance.FEMININE);
        assertEquals(fem ? "longpart" : "shortpart", Cosmetics.worn(a, Cosmetics.Slot.HAIR));
        assertEquals(fem ? "fittedbriefs" : "boxerbriefs", Cosmetics.worn(a, Cosmetics.Slot.UNDERWEAR));
        assertEquals(fem ? "bralette" : null, Cosmetics.worn(a, Cosmetics.Slot.UNDERTOP));
        // and its own face
        for (Cosmetics.Slot f : Cosmetics.FACE) assertNull(Cosmetics.worn(a, f), f.key);
        assertEquals(List.of(), Cosmetics.morphs(a));
        assertEquals(Cosmetics.DEFAULT_EYES, Cosmetics.eyes(a));
    }

    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void theFaceIsPickedShapeByShape(String body) {
        Appearance a = Cosmetics.defaults(body);
        for (Cosmetics.Slot f : Cosmetics.FACE) {
            assertTrue(f.shape(), f.key);
            assertFalse(f.required(body), f.key + ": the model's own is a choice");
            assertEquals("Default", f.none);
            assertEquals(List.of("1", "2", "3", "4", "5"), f.styles(body).stream().map(Cosmetics.Style::key).toList());
        }
        // each shape blends in its morph targets; one the catalogue does not know is the model's own
        Appearance shaped = Cosmetics.clean(a.with("eyes", "3").with("chin", "2").with("nose", "button")
                .with("ears", "5"));
        assertNull(shaped.get("nose"));
        assertEquals(List.of("EyeShape_03_", "Ear_05_", "Jaw_02_"), Cosmetics.morphs(shaped));
        // named as Larson named them, for each body
        boolean fem = body.equals(Appearance.FEMININE);
        assertEquals(fem ? "Almond upturned" : "Sharp hunter", Cosmetics.Slot.EYES.style("1", body).label());
        assertEquals(fem ? "Delicate V-heart" : "Chiseled square", Cosmetics.Slot.CHIN.style("1", body).label());
        assertEquals("Chin", Cosmetics.Slot.CHIN.label);
        assertEquals("Facial hair", Cosmetics.Slot.FACIALHAIR.label);
    }

    @Test
    void theEyesAreDrawnInTheirColourAndTheBrowsAlways() {
        Appearance a = Cosmetics.clean(Cosmetics.defaults(Appearance.FEMININE).with(Cosmetics.EYE_COLOUR, "sapphire"));
        List<String> model = List.of("body", "body_head", "body_head~lashes", "brows", "eyes_hazel", "eyes_sapphire",
                "facialhair_goatee");
        Set<String> show = Cosmetics.parts(a, model, Map.of());
        assertEquals(Set.of("body", "body_head", "body_head~lashes", "brows", "eyes_sapphire"), show);
        // facial hair is worn like anything else
        Set<String> bearded = Cosmetics.parts(a.with("facialhair", "goatee"), model, Map.of());
        assertTrue(bearded.contains("facialhair_goatee"));
        // a colour that is no eye colour: the eyes' own
        assertEquals(Cosmetics.DEFAULT_EYES, Cosmetics.eyes(Cosmetics.clean(a.with(Cosmetics.EYE_COLOUR, "plaid"))));
        assertEquals(19, Cosmetics.EYE_COLOURS.size());
        assertEquals(19, Cosmetics.EYE_COLOURS.stream().map(Cosmetics.EyeColour::rgb).distinct().count(),
                "every swatch tells its colour apart");
        // in first person the face is left out with the head
        for (String p : List.of("eyes_hazel", "brows", "body_head~lashes", "facialhair_longbeard", "hair_longpart")) {
            assertTrue(Avatar.headPart(p), p);
        }
        assertFalse(Avatar.headPart("shirt_crewtee"));
    }

    @Test
    void everyCosmeticHasItsOwnColour() {
        Set<String> seen = new HashSet<>();
        for (Cosmetics.Slot s : Cosmetics.Slot.values()) {
            if (s.tint == null) continue;
            assertEquals(s.key, s.tint, s.key + " is tinted by its own colour");
            assertTrue(seen.add(s.tint));
            assertTrue(Cosmetics.TINTS.contains(s.tint), s.tint);
        }
        assertEquals(seen, Set.copyOf(Cosmetics.TINTS));
        // the eyebrows no longer take the hair's colour, nor the earrings the necklace's ...
        Appearance a = Cosmetics.defaults(Appearance.MASCULINE).withColor("hair", 0xe9dcc0).withColor("brows", 0x0f0c0a)
                .withColor("earrings", 0xd8d8d8).withColor("necklace", 0xe0b040).withColor("underwear", 0x2f6fd6)
                .withColor("undertop", 0xc0392b);
        Map<String, float[]> tints = Avatar.tints(a);
        for (String[] pair : new String[][]{{"hair", "brows"}, {"earrings", "necklace"}, {"underwear", "undertop"}}) {
            assertFalse(java.util.Arrays.equals(tints.get(pair[0]), tints.get(pair[1])), pair[0] + " / " + pair[1]);
        }
    }

    @Test
    void aLookFromBeforeTheV2ModelsIsWornAsItWas() {
        Appearance old = Appearance.parse("body=feminine;skin=a8714f;eyes=violetombre;brows=arched;nose=button;"
                + "mouth=heart;ears=elven;hair=bob;hair.color=e0457b;jewelry.color=d8d8d8;earrings=hoops;"
                + "underwear=briefs;underwear.color=ff6fae;undertop=bandeau;shirt=tee;shirt.color=2f6fd6");
        Appearance a = Cosmetics.clean(old);
        assertEquals("violetombre", Cosmetics.eyes(a), "the eyes' colour was their style");
        for (Cosmetics.Slot f : Cosmetics.FACE) assertNull(a.get(f.key), "the earlier " + f.key + " is not v2's");
        assertEquals("e0457b", a.get("brows.color"), "the brows were the hair's colour");
        assertEquals("e0457b", a.get("facialhair.color"));
        for (String t : List.of("earrings", "necklace", "wrist")) assertEquals("d8d8d8", a.get(t + ".color"), t);
        assertNull(a.get("jewelry.color"));
        assertEquals("ff6fae", a.get("undertop.color"), "the undershirt was the underwear's colour");
        assertEquals("bob", a.get("hair"));
        assertEquals("briefs", a.get("underwear"));
        assertEquals("bandeau", a.get("undertop"));
        assertEquals("crewtee", a.get("shirt"));
        assertNull(a.get("shirt.color"), "in the colour it started in: as the new one was made");
        assertEquals(a, Cosmetics.clean(a));
        // from then on each is its own
        Appearance b = Cosmetics.clean(a.withColor("hair", 0x0f0c0a));
        assertEquals("e0457b", b.get("brows.color"));
    }

    @ParameterizedTest
    @CsvSource({"shirt,tee,crewtee", "shirt,longsleeve,buttondown", "shirt,tank,henley", "shirt,sweatshirt,hoodie",
            "shirt,jacket,flannel", "shirt,crop,crewtee", "shirt,hoodie,hoodie", "pants,jeans,classicjeans",
            "pants,joggers,athleticjoggers", "pants,shorts,cargo", "pants,leggings,athleticjoggers",
            "pants,cargo,cargo", "shoes,sneakers,athletic", "shoes,hightops,canvas", "shoes,boots,laceup"})
    void aLookFromBeforeTheV2ClothesWearsTheNearestOfThem(String slot, String was, String now) {
        String rest = ";shirt.color=2f6fd6;pants.color=33466b;shoes.color=f2f2f2;";
        String others = slot.equals("shirt") ? "pants=jeans;shoes=boots" : slot.equals("pants")
                ? "shirt=tee;shoes=boots" : "shirt=tee;pants=jeans";
        Appearance old = Appearance.parse("body=masculine;" + slot + "=" + was + rest + others);
        // the colours were the ones everything started in: the new ones are as they were made
        Appearance a = Cosmetics.clean(old);
        assertEquals(now, a.get(slot));
        if (!was.equals(now)) assertNull(a.get(slot + ".color"));
        // a colour that was picked stays
        Appearance dyed = Cosmetics.clean(old.withColor(slot, 0x27ae60));
        assertEquals(now, dyed.get(slot));
        assertEquals(0x27ae60, Cosmetics.color(dyed, slot));
        for (Appearance b : List.of(a, dyed)) assertEquals(b, Cosmetics.clean(b), "moved once");
    }

    @Test
    void aPrizeFromBeforeTheV2ClothesIsKeptWithItsColour() {
        Appearance old = Appearance.parse("body=feminine;shirt=sheriff;shirt.color=2f6fd6;pants=mesh;"
                + "pants.color=33466b;shoes=clown;shoes.color=f2f2f2;hat=cap");
        for (String was : List.of("clown", "sneakers")) {           // (beside something that is no more, too)
            Appearance a = Cosmetics.clean(old.with("shoes", was));
            assertEquals("sheriff", a.get("shirt"));
            assertEquals("2f6fd6", a.get("shirt.color"));
            assertEquals("mesh", a.get("pants"));
            assertEquals("33466b", a.get("pants.color"));
        }
    }

    @Test
    void clothesAreInTheirOwnColourUntilOneIsPicked() {
        Appearance a = Cosmetics.defaults(Appearance.FEMININE);
        for (Cosmetics.Slot s : List.of(Cosmetics.Slot.SHIRT, Cosmetics.Slot.PANTS, Cosmetics.Slot.SHOES)) {
            for (Cosmetics.Style st : s.styles(Appearance.FEMININE)) {
                Appearance worn = a.with(s.key, st.key());
                assertTrue(st.natural() >= 0, st.label() + " has a colour of its own");
                assertEquals(st.natural(), Cosmetics.original(worn, s.tint));
                assertEquals(st.natural(), Cosmetics.color(worn, s.tint), st.label() + ", as it was made");
                assertEquals(0x8e44ad, Cosmetics.color(worn.withColor(s.tint, 0x8e44ad), s.tint), st.label() + ", dyed");
            }
        }
        // nothing worn, or a slot whose colour is always a pick: none
        assertEquals(-1, Cosmetics.original(a.with("shirt", null), "shirt"));
        assertEquals(-1, Cosmetics.original(a, "hair"));
        assertEquals(Cosmetics.defaultColor("shirt"), Cosmetics.color(a.with("shirt", null), "shirt"));
    }

    @Test
    void eachBodyWearsItsOwnV2HairAndUnderwear() {
        Appearance fem = Cosmetics.defaults(Appearance.FEMININE);
        assertNotNull(Cosmetics.Slot.HAIR.style("longpart", Appearance.FEMININE));
        assertNull(Cosmetics.Slot.HAIR.style("longpart", Appearance.MASCULINE));
        // changing body: the other body's own
        Appearance masc = Cosmetics.clean(fem.with("body", Appearance.MASCULINE));
        assertEquals("shortpart", masc.get("hair"));
        assertEquals("boxerbriefs", masc.get("underwear"));
        assertNull(masc.get("undertop"), "the bralette is the feminine model's");
        Appearance back = Cosmetics.clean(masc.with("body", Appearance.FEMININE));
        assertEquals("longpart", back.get("hair"));
        assertEquals("fittedbriefs", back.get("underwear"));
        assertEquals("bralette", back.get("undertop"));
        // the earlier styles fit both
        assertEquals("bob", Cosmetics.clean(fem.with("hair", "bob").with("body", Appearance.MASCULINE)).get("hair"));
    }

    @Test
    void cleaningTakesOffWhatIsNotInTheCatalogueAndPutsOnWhatMustBeWorn() {
        Appearance sent = Appearance.parse("body=feminine;skin=zzzzzz;hat=crown;shirt=henley;shirt.color=nothex;"
                + "glasses=round");
        Appearance a = Cosmetics.clean(sent);
        assertNull(a.get("hat"), "no such hat");
        assertEquals("round", a.get("glasses"));
        assertEquals("henley", a.get("shirt"));
        assertNull(a.get("shirt.color"), "not a colour");
        assertNull(a.get("skin"), "not a colour");
        // underwear always; on the feminine body a top under nothing
        assertEquals("fittedbriefs", a.get("underwear"));
        assertEquals("bralette", a.get("undertop"));
        Appearance m = Cosmetics.clean(Appearance.parse("body=masculine"));
        assertNull(m.get("undertop"));
        assertEquals("boxerbriefs", m.get("underwear"));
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
    void theLongestLookStillFits() {
        // every slot worn in its longest style, every colour picked, a nameplate, a pet and a room
        Appearance a = Cosmetics.defaults(Appearance.FEMININE);
        for (Cosmetics.Slot s : Cosmetics.Slot.values()) {
            String longest = null;
            for (Cosmetics.Style st : s.styles(Appearance.FEMININE)) {
                if (longest == null || st.key().length() > longest.length()) longest = st.key();
            }
            a = a.with(s.key, longest);
        }
        for (String t : Cosmetics.TINTS) a = a.withColor(t, 0xabcdef);
        a = a.with(Cosmetics.EYE_COLOUR, "electricblue").with("plate", "rainbow").with("pet", "alien-19")
                .with("room", "medieval");
        Appearance line = Appearance.parse(a.toLine());
        assertEquals(a, line, "nothing cut off: " + a.toLine().length() + " characters");
        assertEquals(a, Cosmetics.clean(a));
    }

    @Test
    void underwearStaysOffUnderTrousersAndWhatIsWornCoversTheSkin() {
        Appearance a = Cosmetics.defaults(Appearance.MASCULINE);
        Map<String, List<String>> covers = Map.of("shirt_crewtee", List.of("chest", "belly"),
                "pants_classicjeans", List.of("hips", "groin"));
        Set<String> show = Cosmetics.parts(a, Cosmetics.allParts(Appearance.MASCULINE), covers);
        assertTrue(show.contains("shirt_crewtee"));
        assertTrue(show.contains("pants_classicjeans"));
        assertFalse(show.contains("underwear_boxerbriefs"), "under the jeans");
        assertFalse(show.contains("body_chest"), "under the tee");
        assertFalse(show.contains("body_groin"), "under the jeans");
        assertTrue(show.contains("body_head"));
        assertTrue(show.contains("eyes_hazel"));
        assertTrue(show.contains("brows"));

        Appearance noPants = a.with("pants", null);
        Set<String> show2 = Cosmetics.parts(noPants, Cosmetics.allParts(Appearance.MASCULINE), covers);
        assertTrue(show2.contains("underwear_boxerbriefs"));
        // a part the model lacks is never asked for
        Set<String> few = Cosmetics.parts(a, List.of("body_head", "shirt_crewtee"), covers);
        assertEquals(Set.of("body_head", "shirt_crewtee"), few);
    }

    /** The models from 3D-Modeling and this catalogue have to agree, part for part, shape for shape, clip for clip. */
    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void theCharacterModelHasEveryPartShapeAndAnimation(String body) throws Exception {
        Gltf g = Gltf.load(Path.of("assets", "models", Assets.bodyFile(body)));
        Set<String> parts = new HashSet<>();
        Map<String, Object> coversOf = new HashMap<>();
        Set<String> targets = new HashSet<>();
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0) continue;
            Gltf.Mesh mesh = g.meshes.get(n.mesh);
            String name = n.name.isEmpty() ? mesh.name : n.name;
            parts.add(name);
            if (n.extras.get("covers") != null) coversOf.put(name, n.extras.get("covers"));
            for (int t = 0; t < mesh.targetNames.size(); t++) {
                // (a target that moves nothing would be a shape that does not show)
                float[] d = mesh.primitives.get(0).targetPositions[t];
                float most = 0;
                for (float f : d) most = Math.max(most, Math.abs(f));
                if (most > 1e-4f) targets.add(mesh.targetNames.get(t));
            }
        }
        List<String> catalogue = Cosmetics.allParts(body);
        for (String p : catalogue) assertTrue(parts.contains(p), body + " model has no " + p);
        // (a part may come in cells, <part>~k, each hidden by what covers it, and in variants made to lie
        // over another item, <part>@<item>: both are the item's)
        for (String p : parts) {
            assertTrue(catalogue.contains(Cosmetics.item(p)), body + " model's " + p + " is not in the catalogue");
            String over = Cosmetics.over(p);
            if (over != null) assertTrue(catalogue.contains(over), body + " model's " + p + " lies over no item");
        }
        // clothes say what they hide
        assertTrue(coversOf.containsKey("shirt_crewtee"), "shirt_crewtee covers nothing");
        assertTrue(coversOf.containsKey("pants_classicjeans"), "pants_classicjeans covers nothing");
        // every shape the wardrobe offers is in the model
        for (Cosmetics.Slot f : Cosmetics.FACE) {
            for (Cosmetics.Style st : f.styles(body)) {
                String prefix = Cosmetics.morphs(Appearance.parse("body=" + body + ";" + f.key + "=" + st.key())).get(0);
                assertTrue(targets.stream().anyMatch(t -> t.startsWith(prefix)), body + " model has no " + prefix + "*");
            }
        }

        Set<String> clips = new HashSet<>();
        for (Gltf.Animation a : g.animations) clips.add(a.name);
        for (String c : List.of("idle", "walk", "run", "sprint", "crouch_idle", "crouch_walk", "jump", "fall")) {
            assertTrue(clips.contains(c), body + " has no " + c + " animation");
        }
        for (Emote e : Emote.values()) assertTrue(clips.contains(e.clip), body + " has no " + e.clip + " animation");
    }

    /**
     * The clothes' materials against the catalogue: each is in the colour the wardrobe calls its original, and
     * has its textures (files of their own beside the models, in {@code wardrobe/}, which both bodies share).
     */
    @ParameterizedTest
    @ValueSource(strings = {Appearance.FEMININE, Appearance.MASCULINE})
    void theClothesAreInTheColoursTheWardrobeSaysAndHaveTheirTextures(String body) throws Exception {
        Gltf g = Gltf.load(Path.of("assets", "models", Assets.bodyFile(body)));
        Set<String> cloth = new HashSet<>();
        for (Gltf.Node n : g.nodes) {
            if (n.mesh < 0) continue;
            for (Gltf.Primitive p : g.meshes.get(n.mesh).primitives) {
                if (p.material < 0 || !(g.materials.get(p.material).extras.get("tint_natural") instanceof String made)) {
                    continue;
                }
                String item = Cosmetics.item(n.name), slot = item.substring(0, item.indexOf('_'));
                Cosmetics.Style style = Cosmetics.Slot.of(slot).style(item.substring(slot.length() + 1), body);
                assertEquals(style.natural(), Integer.parseInt(made, 16), item + " was made in #" + made);
                assertEquals(slot, g.materials.get(p.material).extras.get("tint"));
                cloth.add(item);
            }
        }
        for (Cosmetics.Slot s : List.of(Cosmetics.Slot.SHIRT, Cosmetics.Slot.PANTS, Cosmetics.Slot.SHOES)) {
            for (Cosmetics.Style st : s.styles(body)) {
                // (the glowing nets have no cloth: they glow in the colour picked)
                assertEquals(!Cosmetics.sheer(s, st.key()), cloth.contains(s.part(st.key())), s.part(st.key()));
            }
        }
        int beside = 0;
        for (Gltf.Image i : g.images) {
            if (i.file() == null) continue;
            assertTrue(Files.size(i.file()) > 10_000, "no picture " + i.file());
            beside++;
        }
        assertEquals(cloth.size() * 3, beside, "a colour, a normal map and a roughness for each");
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
        assertEquals(10, checked.size(), "seven shoes and three socks: " + checked);
    }
}
