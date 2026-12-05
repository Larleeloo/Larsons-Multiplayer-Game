package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.tokens.Unlockables;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The wardrobe: what can be worn, slot by slot, in which colours, and which
 * of the character model's parts that means.
 *
 * <p>Both character models ({@code assets/models/lobby_feminine.glb} and
 * {@code lobby_masculine.glb}) carry every cosmetic as an item named
 * {@code <slot>_<style>} ({@code hair_bob}, {@code shirt_tee}, {@code
 * wrist_watch}), the face's features likewise ({@code eyes_hazel}, {@code
 * nose_button}, {@code mouth_heart}: every variant of each, one worn at a
 * time) and the body ({@code body}, and {@code body_head} above the collar,
 * with holes where the nose and the mouth go). The body, and a garment worn under others,
 * is cut into cells exactly where each garment starts to cover it: a cell is
 * a part named {@code <item>~<n>} ({@code body~12}, {@code socks_crew~3}),
 * and a garment says which cells it hides (its node's {@code covers}), so
 * that nothing it covers is drawn under it and the layers never show through
 * one another. A material says which colour tints it ({@code tint}: skin,
 * hair, shirt, ...).
 *
 * <p>An {@link Appearance} names a style for each slot ({@code shirt=tee})
 * and a colour for each tint ({@code shirt.color=2f6fd6}); this turns it into
 * the parts to draw and the colours to draw them in.
 */
public final class Cosmetics {

    private Cosmetics() {}

    /** A style of a slot: what an appearance calls it, and what the wardrobe does. */
    public record Style(String key, String label) {}

    /** A colour on offer: 0xRRGGBB and its name. */
    public record Swatch(int rgb, String name) {}

    /** What can be worn, one of each. */
    public enum Slot {
        HAIR("hair", "Hair", "hair", "Bald", option("bob", "Bob"), option("ponytail", "Ponytail"),
                option("braids", "Braids"), option("long", "Long curls"), option("waves", "Long waves"),
                option("pixie", "Pixie"), option("crew", "Crew cut"), option("sidepart", "Side part"),
                option("undercut", "Undercut")),
        // the face: one of each always (the eyes' colour is the style itself; the brows take the hair's
        // colour, the nose, mouth and ears the skin's)
        EYES("eyes", "Eyes", null, null, option("hazel", "Hazel"), option("brown", "Brown"), option("black", "Black"),
                option("auburn", "Auburn"), option("copper", "Copper"), option("honeyblonde", "Honey"),
                option("emerald", "Emerald"), option("mint", "Mint"), option("greenombre", "Green ombre"),
                option("iceblue", "Ice blue"), option("royalblue", "Royal blue"),
                option("electricblue", "Electric blue"), option("violetombre", "Violet ombre"),
                option("pink", "Pink"), option("cherryred", "Cherry red"), option("amberslit", "Amber slit"),
                option("platinum", "Platinum")),
        BROWS("brows", "Eyebrows", "hair", null, option("arched", "Arched"), option("soft", "Soft"),
                option("thin", "Thin")),
        NOSE("nose", "Nose", "skin", null, option("straight", "Straight"), option("button", "Button"),
                option("aquiline", "Aquiline")),
        MOUTH("mouth", "Mouth", "skin", null, option("full", "Full lips"), option("wide", "Wide"),
                option("heart", "Heart")),
        EARS("ears", "Ears", "skin", null, option("round", "Round"), option("pointed", "Pointed"),
                option("elven", "Elven")),
        HAT("hat", "Hat", "hat", "None", option("cap", "Cap"), option("beanie", "Beanie"),
                option("bucket", "Bucket hat"), option("headphones", "Headphones"),
                option("tophat", "Glowing tophat"), option("tengallon", "10 gallon hat")),
        GLASSES("glasses", "Glasses", "glasses", "None", option("round", "Round"), option("square", "Square"),
                option("aviator", "Aviators"), option("visor", "Visor")),
        EARRINGS("earrings", "Earrings", "jewelry", "None", option("hoops", "Hoops"), option("studs", "Studs")),
        NECKLACE("necklace", "Necklace", "jewelry", "None", option("chain", "Chain"), option("pendant", "Pendant"),
                option("badge", "Sheriff's badge")),
        WRIST("wrist", "Wrist", "jewelry", "None", option("watch", "Watch"), option("bangle", "Bangle")),
        SHIRT("shirt", "Top", "shirt", "None", option("tee", "T-shirt"), option("longsleeve", "Long sleeves"),
                option("tank", "Tank top"), option("sweatshirt", "Sweatshirt"), option("jacket", "Varsity jacket"),
                option("crop", "Crop top"), option("mesh", "Glowing mesh shirt"), option("sheriff", "Sheriff's shirt")),
        UNDERTOP("undertop", "Undershirt", "underwear", "None", option("bandeau", "Bandeau"), option("tank", "Vest")),
        PANTS("pants", "Bottoms", "pants", "None", option("jeans", "Jeans"), option("joggers", "Joggers"),
                option("shorts", "Shorts"), option("leggings", "Leggings"), option("mesh", "Glowing mesh pants")),
        UNDERWEAR("underwear", "Underwear", "underwear", null, option("briefs", "Briefs"), option("boxers", "Boxers")),
        SOCKS("socks", "Socks", "socks", "None", option("ankle", "Ankle socks"), option("crew", "Crew socks"),
                option("knee", "Knee socks")),
        SHOES("shoes", "Shoes", "shoes", "Barefoot", option("sneakers", "Sneakers"), option("hightops", "High-tops"),
                option("boots", "Boots"), option("lightup", "Light-up sneakers"), option("clown", "Clown shoes"));

        /** What the appearance line calls it, and the start of its parts' names. */
        public final String key;
        public final String label;
        /** The colour that tints it (several slots share one: the jewellery, the underwear); null: none (the eyes). */
        public final String tint;
        /** What wearing nothing here is called; null: something must be worn. */
        public final String none;
        public final List<Style> styles;

        Slot(String key, String label, String tint, String none, Style... styles) {
            this.key = key;
            this.label = label;
            this.tint = tint;
            this.none = none;
            this.styles = List.of(styles);
        }

        /** The part of the model {@code style} is. */
        public String part(String style) {
            return key + "_" + style;
        }

        public Style style(String key) {
            for (Style s : styles) if (s.key.equals(key)) return s;
            return null;
        }

        /** The styles anyone may wear (those not unlocked at the prize counter), in order. */
        public List<Style> free() {
            List<Style> out = new ArrayList<>();
            for (Style s : styles) if (!locked(this, s.key)) out.add(s);
            return out;
        }

        /** Whether {@code body} must wear something here (underwear always; a top under nothing, on the feminine body). */
        public boolean required(String body) {
            return none == null || (this == UNDERTOP && Appearance.FEMININE.equals(body));
        }

        public static Slot of(String key) {
            for (Slot s : values()) if (s.key.equals(key)) return s;
            return null;
        }
    }

    private static Style option(String key, String label) {
        return new Style(key, label);
    }

    /** Whether {@code style} of {@code slot} must be unlocked to be worn ({@link Unlockables}). */
    public static boolean locked(Slot slot, String style) {
        return Unlockables.style(slot.key, style) != null;
    }

    /** The see-through styles: what is worn under them still shows (and is still drawn). */
    public static boolean sheer(Slot slot, String style) {
        return "mesh".equals(style) && (slot == Slot.SHIRT || slot == Slot.PANTS);
    }

    /** The body below the collar, and the head and neck above it (left out when the player looks through its eyes). */
    public static final String BODY = "body", HEAD = "body_head";

    /**
     * What a part belongs to: its name up to a {@code ~} or an {@code @} (the cells of one item: {@code
     * body}, {@code body~1} ...; its variants: {@code necklace_chain@shirt_tee}).
     */
    public static String item(String part) {
        int i = part.indexOf('~'), j = part.indexOf('@');
        int k = i < 0 ? j : j < 0 ? i : Math.min(i, j);
        return k < 0 ? part : part.substring(0, k);
    }

    /**
     * The item a variant of a part is made to lie over, or null: {@code necklace_chain@shirt_tee} is the
     * chain resting on the T-shirt, drawn instead of {@code necklace_chain} while the T-shirt is worn.
     */
    public static String over(String part) {
        int j = part.indexOf('@');
        if (j < 0) return null;
        int i = part.indexOf('~', j);
        return i < 0 ? part.substring(j + 1) : part.substring(j + 1, i);
    }

    /** The slots of the face (always worn, one style each: the features the player picks). */
    public static final Set<Slot> FACE = java.util.Collections.unmodifiableSet(
            java.util.EnumSet.of(Slot.EYES, Slot.BROWS, Slot.NOSE, Slot.MOUTH, Slot.EARS));

    /** The colours that tint the model, each kept in the appearance as {@code <tint>.color}. */
    public static final List<String> TINTS = List.of("hair", "hat", "glasses", "jewelry", "shirt", "pants",
            "underwear", "socks", "shoes");

    /** What each tint is called in the wardrobe. */
    public static String tintLabel(String tint) {
        return switch (tint) {
            case "skin" -> "Skin";
            case "hair" -> "Hair colour";
            case "hat" -> "Hat colour";
            case "glasses" -> "Frames";
            case "jewelry" -> "Jewellery";
            case "shirt" -> "Top colour";
            case "pants" -> "Bottoms colour";
            case "underwear" -> "Underwear colour";
            case "socks" -> "Socks colour";
            case "shoes" -> "Shoes colour";
            default -> tint;
        };
    }

    // ------------------------------------------------------------------ colours

    /** The skin: ten natural tones, then the arcade's own (reds, greens, blues ...). */
    public static final List<Swatch> SKIN = List.of(
            new Swatch(0xfbe3d2, "Porcelain"), new Swatch(0xf3cfb3, "Ivory"), new Swatch(0xe8b896, "Beige"),
            new Swatch(0xd6a07c, "Sand"), new Swatch(0xc58c6e, "Honey"), new Swatch(0xa8714f, "Caramel"),
            new Swatch(0x8d5a3b, "Bronze"), new Swatch(0x70452b, "Chestnut"), new Swatch(0x553220, "Mahogany"),
            new Swatch(0x3d2417, "Ebony"),
            new Swatch(0xd8443c, "Red"), new Swatch(0xf08a3c, "Orange"), new Swatch(0xead34e, "Yellow"),
            new Swatch(0x7ccf5a, "Lime"), new Swatch(0x2f9a5c, "Green"), new Swatch(0x45c9c0, "Aqua"),
            new Swatch(0x4a8be0, "Blue"), new Swatch(0x3b46b0, "Indigo"), new Swatch(0x8e5bd9, "Purple"),
            new Swatch(0xe36fc0, "Pink"), new Swatch(0xdfe6ee, "Frost"), new Swatch(0x6c7280, "Slate"));

    /** How many of {@link #SKIN} are natural tones (a random look takes one of these). */
    public static final int NATURAL_SKINS = 10;

    public static final List<Swatch> HAIR = List.of(
            new Swatch(0x0f0c0a, "Black"), new Swatch(0x3b2a1e, "Dark brown"), new Swatch(0x6a4a2f, "Brown"),
            new Swatch(0xa67b4f, "Light brown"), new Swatch(0xd8b77a, "Blonde"), new Swatch(0xe9dcc0, "Platinum"),
            new Swatch(0x8e3b22, "Auburn"), new Swatch(0xc2521e, "Ginger"), new Swatch(0x9a9a9a, "Grey"),
            new Swatch(0xf2f2f2, "White"), new Swatch(0xe0457b, "Pink"), new Swatch(0x4a7bd9, "Blue"),
            new Swatch(0x54b36b, "Green"), new Swatch(0x8f5bd9, "Purple"));

    public static final List<Swatch> CLOTH = List.of(
            new Swatch(0xf2f2f2, "White"), new Swatch(0xbdbdbd, "Light grey"), new Swatch(0x3a3a3a, "Charcoal"),
            new Swatch(0x151515, "Black"), new Swatch(0xc0392b, "Red"), new Swatch(0xe67e22, "Orange"),
            new Swatch(0xf1c40f, "Yellow"), new Swatch(0x7ed957, "Lime"), new Swatch(0x27ae60, "Green"),
            new Swatch(0x16a085, "Teal"), new Swatch(0x2ec4d6, "Cyan"), new Swatch(0x2f6fd6, "Blue"),
            new Swatch(0x1f2f5c, "Navy"), new Swatch(0x8e44ad, "Purple"), new Swatch(0xff6fae, "Pink"),
            new Swatch(0x7a5232, "Brown"), new Swatch(0x33466b, "Denim"), new Swatch(0xb8a47e, "Khaki"));

    public static final List<Swatch> FRAMES = List.of(
            new Swatch(0x151515, "Black"), new Swatch(0x6b3e1f, "Tortoiseshell"), new Swatch(0xd4af37, "Gold"),
            new Swatch(0xc0c0c0, "Silver"), new Swatch(0xc0392b, "Red"), new Swatch(0x2f6fd6, "Blue"),
            new Swatch(0xf2f2f2, "White"));

    public static final List<Swatch> METAL = List.of(
            new Swatch(0xe0b040, "Gold"), new Swatch(0xe0a080, "Rose gold"), new Swatch(0xd8d8d8, "Silver"),
            new Swatch(0x2a2a2a, "Black"));

    /** The colours offered for {@code tint}. */
    public static List<Swatch> swatches(String tint) {
        return switch (tint) {
            case "skin" -> SKIN;
            case "hair" -> HAIR;
            case "glasses" -> FRAMES;
            case "jewelry" -> METAL;
            default -> CLOTH;
        };
    }

    /** The colour of {@code tint} before one is chosen. */
    public static int defaultColor(String tint) {
        return switch (tint) {
            case "skin" -> 0xc58c6e;
            case "hair" -> 0x3b2a1e;
            case "hat" -> 0xc0392b;
            case "glasses" -> 0x151515;
            case "jewelry" -> 0xe0b040;
            case "shirt" -> 0x2f6fd6;
            case "pants" -> 0x33466b;
            case "underwear" -> 0xf2f2f2;
            case "socks" -> 0xf2f2f2;
            case "shoes" -> 0xf2f2f2;
            default -> 0xffffff;
        };
    }

    /** The colour {@code look} gives {@code tint} (skin included), 0xRRGGBB. */
    public static int color(Appearance look, String tint) {
        if (tint.equals("skin")) return Appearance.hex(look.get("skin"), defaultColor("skin"));
        return look.color(tint, defaultColor(tint));
    }

    // ------------------------------------------------------------------ looks

    /** A new player's look on {@code body}: dressed, in the default colours. */
    public static Appearance defaults(String body) {
        boolean fem = !Appearance.MASCULINE.equals(body);
        String line = "body=" + (fem ? Appearance.FEMININE : Appearance.MASCULINE) + ";skin=c58c6e;"
                + "hair=" + (fem ? "bob" : "crew") + ";hair.color=3b2a1e;shirt=tee;shirt.color=2f6fd6;"
                + "pants=jeans;pants.color=33466b;shoes=sneakers;shoes.color=f2f2f2;socks=crew;socks.color=f2f2f2;"
                + "underwear=" + (fem ? "briefs" : "boxers") + ";underwear.color=f2f2f2"
                + (fem ? ";undertop=bandeau" : "")
                + ";eyes=" + (fem ? "hazel" : "brown") + ";brows=" + (fem ? "arched" : "soft")
                + ";nose=straight;mouth=full;ears=round";
        return Appearance.parse(line);
    }

    /**
     * {@code look} made wearable: a style the catalogue does not know taken
     * off, what must be worn put on (the slot's first style), a colour that
     * is not a colour dropped. What a player sends is shown only after this.
     */
    public static Appearance clean(Appearance look) {
        Appearance out = look;
        String body = look.body();
        for (Slot s : Slot.values()) {
            String v = out.get(s.key);
            if (v != null && s.style(v) == null) out = out.with(s.key, null);
            if (out.get(s.key) == null && s.required(body)) out = out.with(s.key, s.styles.get(0).key);
        }
        for (String t : TINTS) {
            String c = out.get(t + ".color");
            if (c != null && Appearance.hex(c, -1) < 0) out = out.with(t + ".color", null);
        }
        if (Appearance.hex(out.get("skin"), -1) < 0) out = out.with("skin", null);
        return out;
    }

    /**
     * A look on {@code body} picked at random: a style for each slot (the
     * extras - hats, glasses, jewellery - often none), colours from the
     * swatches, a natural skin tone from {@link #SKIN}.
     */
    public static Appearance random(String body, java.util.Random r) {
        Appearance a = defaults(body).with("skin", String.format("%06x", SKIN.get(r.nextInt(NATURAL_SKINS)).rgb()));
        for (Slot s : Slot.values()) {
            if (FACE.contains(s) && s != Slot.EYES && r.nextDouble() < 0.5) continue;    // (often the body's own)
            boolean extra = switch (s) {
                case HAT, GLASSES, EARRINGS, NECKLACE, WRIST -> true;
                default -> false;
            };
            List<Style> free = s.free();
            String style = !s.required(body) && r.nextDouble() < (extra ? 0.55 : 0.08) ? null
                    : free.get(r.nextInt(free.size())).key();
            a = a.with(s.key, style);
        }
        for (String t : TINTS) {
            List<Swatch> list = swatches(t);
            a = a.withColor(t, list.get(r.nextInt(list.size())).rgb());
        }
        return clean(a);
    }

    /** The style {@code look} wears in {@code slot}, or null. */
    public static String worn(Appearance look, Slot slot) {
        String v = look.get(slot.key);
        return v == null || slot.style(v) == null ? null : v;
    }

    /**
     * The parts of the model to draw for {@code look}: every cell of what is
     * worn (of what the model has: {@code available}; the face's features
     * among it) and of the body, but the cells something worn hides; of an item with variants
     * ({@link #over}), the one made for what it is worn over. {@code covers}
     * gives the cells a part hides (its node's {@code covers}).
     *
     * <p>Underwear is left off under trousers and an undershirt under a top
     * (the thin layers would show through the thicker ones as the body moves),
     * but for the see-through mesh ones ({@link #sheer}).
     */
    public static Set<String> parts(Appearance look, Collection<String> available, Map<String, ? extends Collection<String>> covers) {
        Set<String> items = new java.util.HashSet<>(List.of(BODY, HEAD));
        List<String> worn = new ArrayList<>();
        String pantsStyle = worn(look, Slot.PANTS), shirtStyle = worn(look, Slot.SHIRT);
        // (a see-through mesh hides nothing: what is under it is drawn)
        boolean pants = pantsStyle != null && !sheer(Slot.PANTS, pantsStyle);
        boolean shirt = shirtStyle != null && !sheer(Slot.SHIRT, shirtStyle);
        for (Slot s : Slot.values()) {
            String style = worn(look, s);
            if (style == null) continue;
            if (s == Slot.UNDERWEAR && pants) continue;
            if (s == Slot.UNDERTOP && shirt) continue;
            items.add(s.part(style));
            worn.add(s.part(style));
        }
        // an item with a variant made for something worn takes it (the first such, slot by slot)
        Map<String, String> fitted = new java.util.HashMap<>();
        for (String p : available) {
            String o = over(p), it = item(p);
            if (o == null || !items.contains(it) || !worn.contains(o)) continue;
            String had = fitted.get(it);
            if (had == null || worn.indexOf(o) < worn.indexOf(had)) fitted.put(it, o);
        }
        Set<String> show = new LinkedHashSet<>();
        for (String p : available) {
            String it = item(p);
            if (items.contains(it) && java.util.Objects.equals(over(p), fitted.get(it))) show.add(p);
        }
        Set<String> covered = new java.util.HashSet<>();
        for (String p : show) {
            Collection<String> c = covers.get(p);
            if (c != null) covered.addAll(c);
        }
        show.removeAll(covered);
        return show;
    }

    /** Every item a model may have that this catalogue knows (for checking a model against it: its parts' {@link #item}s). */
    public static List<String> allParts() {
        List<String> all = new ArrayList<>(List.of(BODY, HEAD));
        for (Slot s : Slot.values()) for (Style st : s.styles) all.add(s.part(st.key));
        return all;
    }
}
