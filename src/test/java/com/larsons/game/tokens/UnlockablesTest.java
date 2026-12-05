package com.larsons.game.tokens;

import com.larsons.game.lobby.Appearance;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The prize counter's catalogue (Cosmetics.md), what an account owns, and what a look may show of it. */
class UnlockablesTest {

    @Test
    void theCatalogueIsTheOneAskedFor() {
        // id -> ticket price (negative: sponsored, it pays), as Cosmetics.md has them
        Map<String, Long> prices = Map.ofEntries(
                Map.entry("pet_puppy", 10_000L), Map.entry("pet_kitten", 10_000L), Map.entry("pet_lizard", 20_000L),
                Map.entry("pet_snail", 7_500L), Map.entry("pet_tiger", 75_000L), Map.entry("pet_narwhal", 200_000L),
                Map.entry("pet_stegosaurus", 500_000L), Map.entry("pet_alien", 1_000_000L),
                Map.entry("plate_rainbow", 5_000L),
                Map.entry("hat_tophat", 10_000L), Map.entry("shirt_mesh", 10_000L), Map.entry("pants_mesh", 10_000L),
                Map.entry("shoes_lightup", 30_000L), Map.entry("hat_tengallon", 10_000L),
                Map.entry("necklace_badge", 10_000L), Map.entry("shirt_sheriff", 10_000L),
                Map.entry("shoes_clown", 20_000L),
                Map.entry("emote_fingergun", 20_000L), Map.entry("emote_ballet", 20_000L), Map.entry("emote_dap", 20_000L),
                Map.entry("room_office", 25_000L), Map.entry("room_medieval", 50_000L), Map.entry("room_beach", 100_000L),
                Map.entry("voice_bruh", 10_000L), Map.entry("voice_tacobell", -10L), Map.entry("voice_sixseven", 20_000L));
        for (Map.Entry<String, Long> e : prices.entrySet()) {
            Unlockables.Item i = Unlockables.of(e.getKey());
            assertNotNull(i, e.getKey());
            assertEquals((long) e.getValue(), i.price(), e.getKey());
            assertFalse(i.prize(), e.getKey() + " is bought");
        }
        // pets: their breeds and colours
        Map<String, Integer> kinds = Map.of("pet_puppy", 10, "pet_kitten", 10, "pet_lizard", 3, "pet_snail", 5,
                "pet_tiger", 1, "pet_narwhal", 3, "pet_stegosaurus", 3, "pet_alien", 20);
        for (Map.Entry<String, Integer> e : kinds.entrySet()) {
            assertEquals((int) e.getValue(), Unlockables.of(e.getKey()).variants().size(), e.getKey());
        }
        // the prize nameplates: won, never bought
        assertPrize("plate_silver", 2, 100);
        assertPrize("plate_gold", 1, 100);
        assertPrize("plate_platinum", 1, 500);
        assertEquals(prices.size() + 3, Unlockables.ALL.size(), "nothing more, nothing less");
    }

    private static void assertPrize(String id, int place, int times) {
        Unlockables.Item i = Unlockables.of(id);
        assertTrue(i.prize(), id);
        assertEquals(place, i.prizePlace(), id);
        assertEquals(times, i.prizeTimes(), id);
        assertEquals(0, i.price(), id);
    }

    @Test
    void everyIdIsItsOwnAndEveryKindHasATab() {
        Set<String> ids = new HashSet<>();
        Set<Unlockables.Kind> kinds = new HashSet<>();
        for (Unlockables.Item i : Unlockables.ALL) {
            assertTrue(ids.add(i.id()), "twice: " + i.id());
            kinds.add(i.kind());
            assertFalse(i.name().isBlank() || i.blurb().isBlank(), i.id());
            assertSame(i, Unlockables.of(i.id()));
        }
        assertEquals(Set.of(Unlockables.Kind.values()), kinds);
        assertNull(Unlockables.of("hat_crown"));
        assertNull(Unlockables.of((String) null));
        assertSame(Unlockables.of("pet_puppy"), Unlockables.of("pet_puppy:3"), "a breed is its pet's");
    }

    @Test
    void theNameplatesArePrizesForFinishingOftenEnough() {
        assertEquals(List.of(), ids(Unlockables.prizesWon(99, 99)));
        assertEquals(List.of("plate_silver"), ids(Unlockables.prizesWon(0, 100)));
        assertEquals(List.of("plate_gold"), ids(Unlockables.prizesWon(100, 0)));
        assertEquals(List.of("plate_silver", "plate_gold", "plate_platinum"), ids(Unlockables.prizesWon(500, 100)));
        assertEquals(List.of("plate_gold"), ids(Unlockables.prizesWon(499, 99)));
    }

    private static List<String> ids(List<Unlockables.Item> items) {
        return items.stream().map(Unlockables.Item::id).toList();
    }

    @Test
    void theSponsoredLineSaysItPays() {
        assertEquals("+10 tickets (sponsored)", Unlockables.of("voice_tacobell").priceText());
        assertEquals("10,000 tickets", Unlockables.of("hat_tophat").priceText());
        assertTrue(Unlockables.of("plate_gold").priceText().startsWith("Prize: finish 1st 100 times"),
                Unlockables.of("plate_gold").priceText());
    }

    @Test
    void whatIsNotOwnedIsTakenOffTheLook() {
        Appearance look = Appearance.parse("body=feminine;hat=tophat;shoes=clown;plate=rainbow;room=office;pet=puppy-3");
        Appearance bare = Unlockables.strip(look, Owned.NOTHING);
        assertNull(bare.get("hat"));
        assertNull(bare.get("shoes"));
        assertNull(bare.get(Unlockables.PLATE));
        assertNull(bare.get(Unlockables.ROOM));
        assertNull(bare.get(Unlockables.PET));
        assertEquals("feminine", bare.get("body"));
        assertEquals(5, Unlockables.missing(look, Owned.NOTHING).size());

        Owned some = Owned.of(List.of("hat_tophat", "room_office", "pet_puppy:3"));
        Appearance kept = Unlockables.strip(look, some);
        assertEquals("tophat", kept.get("hat"));
        assertEquals("office", kept.get(Unlockables.ROOM));
        assertEquals("puppy-3", kept.get(Unlockables.PET));
        assertNull(kept.get("shoes"));
        assertNull(kept.get(Unlockables.PLATE));
        // another puppy than the one adopted is not shown
        assertNull(Unlockables.strip(look.with(Unlockables.PET, "puppy-4"), some).get(Unlockables.PET));
        // what anyone may wear stays
        Appearance plain = Appearance.parse("body=feminine;hat=cap;shoes=sneakers");
        assertEquals(plain, Unlockables.strip(plain, Owned.NOTHING));
        // a room, plate or pet that does not exist goes too
        assertNull(Unlockables.strip(look.with(Unlockables.ROOM, "moon"), Owned.everything(List.of()))
                .get(Unlockables.ROOM));
    }

    @Test
    void aPetIsOwnedBreedByBreed() {
        Owned o = Owned.of(List.of("pet_puppy:3", "pet_snail:0"));
        assertTrue(o.has("pet_puppy"), "some puppy");
        assertTrue(o.has("pet_puppy:3"));
        assertFalse(o.has("pet_puppy:2"));
        assertFalse(o.has("pet_kitten"));
        assertEquals(List.of(3), o.variants(Unlockables.of("pet_puppy")));
        assertEquals(2, o.pets().size());
        assertEquals("Dalmatian puppy", Unlockables.pet("puppy-2").label());
        assertNull(Unlockables.pet("puppy-10"), "no 11th breed");
        assertNull(Unlockables.pet("dragon-0"));
    }

    @Test
    void theHostsOverrideOpensEverythingAndRemembersWhatIsReallyOwned() {
        Owned o = Owned.everything(List.of("hat_tophat"));
        assertTrue(o.override());
        for (Unlockables.Item i : Unlockables.ALL) assertTrue(o.has(i.id()), i.id());
        assertTrue(o.has("pet_alien:19"));
        assertFalse(o.has("hat_crown"), "only what there is");
        assertEquals(Set.of("hat_tophat"), o.ids(), "what the account has, under it");
        assertEquals(20, o.variants(Unlockables.of("pet_alien")).size());
        assertFalse(Owned.of(List.of("hat_tophat")).override());
    }

    @Test
    void petsWaitForTheirModels() {
        // (adopting one turns on with the pets' own update, once they are drawn following their owners)
        assertFalse(Unlockables.PETS_READY);
    }
}
