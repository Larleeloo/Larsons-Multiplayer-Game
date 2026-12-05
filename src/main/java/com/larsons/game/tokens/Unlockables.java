package com.larsons.game.tokens;

import com.larsons.game.lobby.Appearance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The cosmetics that are earned rather than worn from the start: bought with
 * tickets at the prize counter, or won as prizes for finishing first or
 * second often enough. What an account has unlocked is kept by the host with
 * its tokens and tickets ({@code account/Account}), and the host shows a
 * player only in what they own there ({@link #strip}).
 *
 * <p>Each one has an id that goes over the wire and into the saves ({@code
 * hat_tophat}, {@code plate_gold}, {@code pet_puppy}). A pet comes as one of
 * several breeds or colours, picked at random when it is adopted: an account
 * owns {@code pet_puppy:3}, the fourth breed, and may adopt again for another
 * it has not got. The look line names the one out walking ({@code
 * pet=puppy-3}), the nameplate ({@code plate=gold}) and the player's own room
 * ({@code room=office}); clothes are the wardrobe's own slots and styles
 * ({@code hat=tophat}).
 */
public final class Unlockables {

    private Unlockables() {}

    /** The look's keys for what is not a piece of clothing. */
    public static final String PET = "pet", PLATE = "plate", ROOM = "room";

    /** What kind of thing an unlockable is (the prize counter's tabs, in this order). */
    public enum Kind {
        PET("Pets"), PLATE("Nameplates"), CLOTHES("Clothing"), EMOTE("Emotes"), VOICE("Voice lines"),
        ROOM("Room layouts");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /**
     * One unlockable: its id, kind, name and what it is; its price in tickets
     * (negative: it pays that many instead - a sponsored one), or, for a
     * prize, how many times a player must finish in {@code prizePlace} to win
     * it; for clothes the wardrobe slot and style it is; for a pet the key in
     * the look and its breeds or colours.
     */
    public record Item(String id, Kind kind, String name, String blurb, long price, int prizePlace, int prizeTimes,
                       String slot, String style, List<String> variants) {

        /** Won, not bought. */
        public boolean prize() {
            return prizeTimes > 0;
        }

        /** A pet (one breed or colour of it owned at a time, adopted at random). */
        public boolean pet() {
            return kind == Kind.PET;
        }

        /** The pet's key in a look ({@code puppy}), or null. */
        public String petKey() {
            return pet() ? id.substring(4) : null;
        }

        /** What unlocking it costs or brings, in words: "10,000 tickets", "+10 tickets (sponsored)", "Prize: ...". */
        public String priceText() {
            if (prize()) {
                return "Prize: finish " + Tokens.place(prizePlace) + " " + String.format(java.util.Locale.ROOT, "%,d",
                        prizeTimes) + " times";
            }
            if (price < 0) return "+" + Tokens.count(-price, "ticket") + " (sponsored)";
            return price == 0 ? "Free" : Tokens.count(price, "ticket");
        }

        /** Pets become characters to play in the arcade's later games. */
        public boolean playable() {
            return pet();
        }
    }

    // ------------------------------------------------------------------ the catalogue

    public static final List<String> PUPPIES = List.of("Golden Retriever", "Black Labrador", "Dalmatian", "Corgi",
            "Beagle", "Husky", "Pug", "German Shepherd", "Dachshund", "Shiba Inu");
    public static final List<String> KITTENS = List.of("Orange Tabby", "Siamese", "Black Cat", "Calico", "Tuxedo",
            "Russian Blue", "Bengal", "Sphynx", "Scottish Fold", "Maine Coon");
    public static final List<String> LIZARDS = List.of("Emerald", "Sapphire", "Ember");
    public static final List<String> SNAILS = List.of("Garden", "Candy Pink", "Ocean Blue", "Sunshine", "Lilac");
    public static final List<String> TIGERS = List.of("Bengal Tiger");
    public static final List<String> NARWHALS = List.of("Arctic", "Bubblegum", "Lagoon");
    public static final List<String> STEGOSAURS = List.of("Fern", "Violet", "Sunset");
    public static final List<String> ALIENS = List.of("Nebula", "Aurora", "Toxic Glow", "Galaxy Swirl",
            "Neon Tiger", "Holographic", "Lava Lamp", "Electric Zebra", "Cosmic Leopard", "Checker Pop", "Circuit",
            "Rainbow Bands", "Starfield", "Plasma", "Coral Reef", "Frostbite", "Gold Leaf", "Ultra Camo",
            "Candy Stripe", "Void Bloom");

    /**
     * Whether pets can be adopted yet: not until the game draws them following their owners round
     * the lobby (the update after this one). Until then the prize counter shows them as coming soon,
     * and the host turns away anyone asking to adopt one.
     */
    public static final boolean PETS_READY = false;

    public static final List<Item> ALL = List.of(
            pet("pet_puppy", "Puppy", "A puppy of one of 10 breeds that follows you round the lobby. Pet it, and"
                    + " feed it treats from the snack machine.", 10_000, PUPPIES),
            pet("pet_kitten", "Kitten", "A kitten of one of 10 breeds that follows you round the lobby. Pet it,"
                    + " and feed it treats from the snack machine.", 10_000, KITTENS),
            pet("pet_lizard", "Lizard", "A lizard in one of 3 colours that follows you.", 20_000, LIZARDS),
            pet("pet_snail", "Snail", "A snail in one of 5 colours that follows you (it hurries).", 7_500, SNAILS),
            pet("pet_tiger", "Tiger", "A full-sized tiger that follows you round.", 75_000, TIGERS),
            pet("pet_narwhal", "Tiny Narwhal", "A tiny narwhal in one of 3 colours that swims through the air"
                    + " beside you.", 200_000, NARWHALS),
            pet("pet_stegosaurus", "Stegosaurus", "A tiny stegosaurus in one of 3 colours that follows you.",
                    500_000, STEGOSAURS),
            pet("pet_alien", "Space Alien", "An alien in one of 20 dazzling patterns that follows you.", 1_000_000,
                    ALIENS),
            plate("plate_rainbow", "Rainbow shimmering nameplate", "Your name on a shimmering rainbow plate, in"
                    + " the lobby and the games.", 5_000, 0, 0),
            plate("plate_silver", "Silver nameplate", "A silver plate for your name, in the lobby and the games.",
                    0, 2, 100),
            plate("plate_gold", "Gold nameplate", "A gold plate for your name, in the lobby and the games.", 0, 1,
                    100),
            plate("plate_platinum", "Platinum nameplate", "A platinum plate for your name, in the lobby and the"
                    + " games.", 0, 1, 500),
            clothes("hat_tophat", "Glowing tophat", "A top hat that glows in the dark, in the colour you pick.",
                    10_000, "hat", "tophat"),
            clothes("shirt_mesh", "Glowing mesh shirt", "A mesh shirt that glows in the dark.", 10_000, "shirt",
                    "mesh"),
            clothes("pants_mesh", "Glowing mesh pants", "Mesh pants that glow in the dark.", 10_000, "pants",
                    "mesh"),
            clothes("shoes_lightup", "Light-up sneakers", "Sneakers whose soles flash with lights as you walk.",
                    30_000, "shoes", "lightup"),
            clothes("hat_tengallon", "10 gallon hat", "A tall cowboy hat with a wide brim.", 10_000, "hat",
                    "tengallon"),
            clothes("necklace_badge", "Sheriff's badge", "A sheriff's star, worn in the necklace slot.", 10_000,
                    "necklace", "badge"),
            clothes("shirt_sheriff", "Sheriff's shirt", "A sheriff's western shirt: collar, pockets, snaps.",
                    10_000, "shirt", "sheriff"),
            clothes("shoes_clown", "Clown shoes", "Big clown shoes that honk with every step.", 20_000, "shoes",
                    "clown"),
            simple("emote_fingergun", Kind.EMOTE, "Finger gun", "Point, wink, fire: an emote.", 20_000),
            simple("emote_ballet", Kind.EMOTE, "Ballet", "A pirouette en pointe: an emote.", 20_000),
            simple("emote_dap", Kind.EMOTE, "Dap", "A slap, a grip and a fist bump: an emote.", 20_000),
            simple("room_office", Kind.ROOM, "Office room", "Your arcade as an office: carpet tiles, ceiling"
                    + " panels and windows that throw sunlight across the walls. Only you see it.", 25_000),
            simple("room_medieval", Kind.ROOM, "Medieval room", "Your arcade inside a castle: stone walls,"
                    + " banners, torches and a timbered ceiling. Only you see it.", 50_000),
            simple("room_beach", Kind.ROOM, "Beach front room", "Your arcade at the beach: sand underfoot, the"
                    + " sea all round and the sky overhead. Only you see it.", 100_000),
            simple("voice_bruh", Kind.VOICE, "\"Bruh\"", "A voice line, from the emote wheel.", 10_000),
            simple("voice_tacobell", Kind.VOICE, "\"Taco Bell\"", "A voice line, from the emote wheel."
                    + " Sponsored: unlocking it gives you tickets.", -10),
            simple("voice_sixseven", Kind.VOICE, "\"Six Seven\"", "A voice line, from the emote wheel.", 20_000));

    private static final Map<String, Item> BY_ID = new LinkedHashMap<>();

    static {
        for (Item i : ALL) BY_ID.put(i.id(), i);
    }

    private static Item pet(String id, String name, String blurb, long price, List<String> variants) {
        return new Item(id, Kind.PET, name, blurb, price, 0, 0, PET, id.substring(4), variants);
    }

    private static Item plate(String id, String name, String blurb, long price, int place, int times) {
        return new Item(id, Kind.PLATE, name, blurb, price, place, times, PLATE, id.substring(6), List.of());
    }

    private static Item clothes(String id, String name, String blurb, long price, String slot, String style) {
        return new Item(id, Kind.CLOTHES, name, blurb, price, 0, 0, slot, style, List.of());
    }

    private static Item simple(String id, Kind kind, String name, String blurb, long price) {
        String key = id.substring(id.indexOf('_') + 1);
        String slot = kind == Kind.ROOM ? ROOM : null;
        return new Item(id, kind, name, blurb, price, 0, 0, slot, key, List.of());
    }

    /** The unlockable with {@code id} ({@code pet_puppy:3} is the puppy), or null. */
    public static Item of(String id) {
        if (id == null) return null;
        int c = id.indexOf(':');
        return BY_ID.get(c < 0 ? id : id.substring(0, c));
    }

    /** Every unlockable of {@code kind}, in the catalogue's order. */
    public static List<Item> of(Kind kind) {
        List<Item> out = new ArrayList<>();
        for (Item i : ALL) if (i.kind() == kind) out.add(i);
        return out;
    }

    /** The unlockable a wardrobe style is ({@code hat}, {@code tophat}), or null when anyone may wear it. */
    public static Item style(String slot, String style) {
        if (slot == null || style == null) return null;
        for (Item i : ALL) if (i.kind() == Kind.CLOTHES && i.slot().equals(slot) && i.style().equals(style)) return i;
        return null;
    }

    /** The pet whose key in a look is {@code key} ({@code puppy}), or null. */
    public static Item petKind(String key) {
        return key == null ? null : BY_ID.get("pet_" + key);
    }

    /** The nameplate {@code style} ({@code gold}), or null. */
    public static Item plate(String style) {
        return style == null ? null : BY_ID.get("plate_" + style);
    }

    /** The room layout {@code style} ({@code office}), or null. */
    public static Item room(String style) {
        return style == null ? null : BY_ID.get("room_" + style);
    }

    // ------------------------------------------------------------------ pets in a look

    /** A pet as a look names it: its kind and which of its breeds or colours. */
    public record PetPick(Item kind, int variant) {
        /** {@code puppy-3}. */
        public String value() {
            return kind.petKey() + "-" + variant;
        }

        /** What an account owns for it: {@code pet_puppy:3}. */
        public String owned() {
            return kind.id() + ":" + variant;
        }

        /** "Dalmatian puppy". */
        public String label() {
            String v = kind.variants().get(variant);
            return kind.variants().size() == 1 ? v : v + " " + kind.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** {@code puppy-3} read, or null when it names no pet there is. */
    public static PetPick pet(String value) {
        if (value == null) return null;
        int dash = value.lastIndexOf('-');
        if (dash <= 0) return null;
        Item kind = petKind(value.substring(0, dash));
        if (kind == null) return null;
        try {
            int v = Integer.parseInt(value.substring(dash + 1));
            return v >= 0 && v < kind.variants().size() ? new PetPick(kind, v) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** {@code pet_puppy:3} read (what an account owns), or null. */
    public static PetPick ownedPet(String id) {
        if (id == null) return null;
        int c = id.indexOf(':');
        if (c < 0) return null;
        Item kind = of(id.substring(0, c));
        if (kind == null || !kind.pet()) return null;
        try {
            int v = Integer.parseInt(id.substring(c + 1));
            return v >= 0 && v < kind.variants().size() ? new PetPick(kind, v) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ looks

    /**
     * {@code look} as {@code owned} lets it be shown: an unlockable style the
     * player has not got taken off (a slot that must be worn gets its first
     * style back from the wardrobe's own cleaning), and the pet, nameplate and
     * room likewise; a pet, plate or room that does not exist is dropped too.
     */
    public static Appearance strip(Appearance look, Owned owned) {
        Appearance out = look;
        for (Item i : ALL) {
            if (i.kind() != Kind.CLOTHES) continue;
            if (i.style().equals(out.get(i.slot())) && !owned.has(i.id())) out = out.with(i.slot(), null);
        }
        String pet = out.get(PET);
        if (pet != null) {
            PetPick p = pet(pet);
            if (p == null || !owned.has(p.owned())) out = out.with(PET, null);
        }
        String plate = out.get(PLATE);
        if (plate != null) {
            Item p = plate(plate);
            if (p == null || !owned.has(p.id())) out = out.with(PLATE, null);
        }
        String room = out.get(ROOM);
        if (room != null) {
            Item r = room(room);
            if (r == null || !owned.has(r.id())) out = out.with(ROOM, null);
        }
        return out;
    }

    /** What {@code look} wears that needs unlocking and {@code owned} has not got (empty: nothing). */
    public static List<Item> missing(Appearance look, Owned owned) {
        List<Item> out = new ArrayList<>();
        for (Item i : ALL) {
            boolean worn = switch (i.kind()) {
                case CLOTHES -> i.style().equals(look.get(i.slot()));
                case PLATE -> i.style().equals(look.get(PLATE));
                case ROOM -> i.style().equals(look.get(ROOM));
                case PET -> {
                    PetPick p = pet(look.get(PET));
                    yield p != null && p.kind() == i && !owned.has(p.owned());
                }
                default -> false;
            };
            if (worn && (i.pet() || !owned.has(i.id()))) out.add(i);
        }
        return Collections.unmodifiableList(out);
    }

    // ------------------------------------------------------------------ prizes

    /**
     * The prizes a player who has finished first {@code firsts} times and
     * second {@code seconds} times has won (in rounds of two or more players
     * they wagered on), by id.
     */
    public static List<Item> prizesWon(int firsts, int seconds) {
        List<Item> out = new ArrayList<>();
        for (Item i : ALL) {
            if (!i.prize()) continue;
            int n = i.prizePlace() == 1 ? firsts : i.prizePlace() == 2 ? seconds : 0;
            if (n >= i.prizeTimes()) out.add(i);
        }
        return out;
    }
}
