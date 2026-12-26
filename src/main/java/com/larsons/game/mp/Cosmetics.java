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
 * {@code lobby_masculine.glb}: 3D-Modeling's {@code player_bodies_v3}) carry every
 * cosmetic as an item named {@code <slot>_<style>} ({@code hair_bob}, {@code
 * shirt_hoodie}, {@code facialhair_goatee}), the eyes in each colour ({@code
 * eyes_hazel} ...), the eyebrows ({@code brows}) and the body ({@code body},
 * and {@code body_head} above the collar, with the lashes, teeth and tongue
 * among its cells). The body, and a garment worn under others, is cut into
 * cells exactly where each garment starts to cover it: a cell is a part named
 * {@code <item>~<n>} ({@code body~12}, {@code socks_crew~3}), and a garment
 * says which cells it hides (its node's {@code covers}), so that nothing it
 * covers is drawn under it and the layers never show through one another. A
 * material says which colour tints it ({@code tint}: skin, hair, brows,
 * shirt, ...): every cosmetic has its own.
 *
 * <p>The face's shapes - the eyes', the eyebrows', the nose's, the mouth's,
 * the ears' and the chin's - are not parts: they are places for the sliders
 * of a face to start from, five of each beside the model's own ({@link
 * Sliders}).
 *
 * <p>An {@link Appearance} names a style for each slot ({@code shirt=hoodie}),
 * a colour for each tint ({@code shirt.color=2f6fd6}), the eyes' colour
 * ({@code eyes.color=sapphire}) and where the sliders are; this turns it into the
 * parts to draw and the colours to draw them in. A
 * shirt, trousers or shoes with no colour picked are in the ones they were
 * made in ({@link Style#natural}), a tartan and its shades included.
 */
public final class Cosmetics {

    private Cosmetics() {}

    /**
     * A style of a slot: what an appearance calls it, what the wardrobe does, the body it is for (null: both),
     * and the colour it was made in, 0xRRGGBB (its main fabric's: what the model's materials call {@code
     * tint_natural}), in which it is worn until another is picked (-1: none; the slot's colour is always a pick).
     */
    public record Style(String key, String label, String body, int natural) {
        /** Whether it is worn on {@code body}. */
        public boolean fits(String body) {
            return this.body == null || this.body.equals(body);
        }
    }

    /** A colour on offer: 0xRRGGBB and its name. */
    public record Swatch(int rgb, String name) {}

    /** An eye colour: what an appearance calls it ({@code eyes.color=sapphire}), its name, and the colour shown for it. */
    public record EyeColour(String key, String label, int rgb) {}

    private static final String FEM = Appearance.FEMININE, MASC = Appearance.MASCULINE;

    /** What can be worn, one of each. */
    public enum Slot {
        // (the v2 models' own hair, one for each body, then the earlier styles, moved onto them as they were)
        HAIR("hair", "Hair", "hair", "Bald", false, forBody("longpart", "Long side part", FEM),
                forBody("shortpart", "Short side part", MASC), option("bob", "Bob"), option("ponytail", "Ponytail"),
                option("braids", "Braids"), option("long", "Long curls"), option("waves", "Long waves"),
                option("pixie", "Pixie"), option("crew", "Crew cut"), option("sidepart", "Side part"),
                option("undercut", "Undercut")),
        // the face: five shapes of each part of it beside the body's own (named as Larson's v2 models named theirs), each a
        // place for that part's sliders to start from (Sliders); the eyes' colour is picked with their shape, the eyebrows have a
        // colour of their own, the nose, mouth, ears and chin are skin
        EYES("eyes", "Eyes", null, "Default", true, shapes(
                new String[]{"Almond upturned", "Doe round", "Hooded sultry", "Wide-set bright", "Soft downturned"},
                new String[]{"Sharp hunter", "Open expressive", "Deep hooded", "Wide-set alert", "Soft warm"})),
        BROWS("brows", "Eyebrows", "brows", "Default", true, shapes(
                new String[]{"Straight natural", "High arch", "Full feathered", "Slender delicate", "Soft rounded"},
                new String[]{"Straight strong", "Angled defined", "Thick rugged", "Trim clean", "Soft arched"})),
        NOSE("nose", "Nose", null, "Default", true, shapes(
                new String[]{"Button upturned", "Classic straight", "Soft rounded", "Slender sculpted",
                        "Subtle aquiline"},
                new String[]{"Classic straight", "Strong aquiline", "Broad athletic", "Refined narrow",
                        "Short upturned"})),
        MOUTH("mouth", "Mouth", null, "Default", true, shapes(
                new String[]{"Full plush", "Heart cupid", "Wide warm", "Delicate thin", "Soft pout"},
                new String[]{"Full defined", "Classic sculpted", "Wide confident", "Firm trim", "Soft relaxed"})),
        EARS("ears", "Ears", null, "Default", true, shapes(
                new String[]{"Petite tucked", "Full drop lobe", "Tall slender oval", "Flared out-turned",
                        "Elven pointed"},
                new String[]{"Compact tucked", "Full drop lobe", "Tall slender oval", "Flared out-turned",
                        "Elven pointed"})),
        CHIN("chin", "Chin", null, "Default", true, shapes(
                new String[]{"Delicate V-heart", "Soft round oval", "Sculpted angular", "Classic soft-square",
                        "Elongated oval"},
                new String[]{"Chiseled square", "Strong broad", "Tapered athletic", "Soft oval", "Long angular"})),
        FACIALHAIR("facialhair", "Facial hair", "facialhair", "None", false, option("stubble", "Stubble"),
                option("shortbeard", "Short beard"), option("longbeard", "Long beard"), option("mustache", "Mustache"),
                option("goatee", "Goatee")),
        HAT("hat", "Hat", "hat", "None", false, option("cap", "Cap"), option("beanie", "Beanie"),
                option("bucket", "Bucket hat"), option("headphones", "Headphones"),
                option("tophat", "Glowing tophat"), option("tengallon", "10 gallon hat")),
        GLASSES("glasses", "Glasses", "glasses", "None", false, option("round", "Round"), option("square", "Square"),
                option("aviator", "Aviators"), option("visor", "Visor")),
        EARRINGS("earrings", "Earrings", "earrings", "None", false, option("hoops", "Hoops"), option("studs", "Studs")),
        NECKLACE("necklace", "Necklace", "necklace", "None", false, option("chain", "Chain"),
                option("pendant", "Pendant"), option("badge", "Sheriff's badge")),
        WRIST("wrist", "Wrist", "wrist", "None", false, option("watch", "Watch"), option("bangle", "Bangle")),
        // (Larson's v2 clothes, then what the prize counter has, made from them)
        SHIRT("shirt", "Top", "shirt", "None", false, made("crewtee", "Pocket tee", 0x2f6370),
                made("buttondown", "Oxford shirt", 0xbde0ff), made("hoodie", "Fleece hoodie", 0x3d4c42),
                made("flannel", "Flannel shirt", 0x982025), made("henley", "Sleeveless henley", 0xe4d7c1),
                made("mesh", "Glowing mesh shirt", 0x2f6fd6), made("sheriff", "Sheriff's shirt", 0xc5ad78)),
        // (the v2 models' own underwear first)
        UNDERTOP("undertop", "Undershirt", "undertop", "None", false, forBody("bralette", "Bralette", FEM),
                option("bandeau", "Bandeau"), option("tank", "Vest")),
        PANTS("pants", "Bottoms", "pants", "None", false, made("classicjeans", "Classic jeans", 0x283e65),
                made("chinos", "Dress chinos", 0xc6ae8b), made("cargo", "Cargo pants", 0x35383b),
                made("athleticjoggers", "Fleece joggers", 0x83868d), made("corduroy", "Wide corduroys", 0x7f4426),
                made("mesh", "Glowing mesh pants", 0x2f6fd6)),
        UNDERWEAR("underwear", "Underwear", "underwear", null, false, forBody("fittedbriefs", "Fitted briefs", FEM),
                forBody("boxerbriefs", "Boxer briefs", MASC), option("briefs", "Briefs"), option("boxers", "Boxers")),
        SOCKS("socks", "Socks", "socks", "None", false, option("ankle", "Ankle socks"), option("crew", "Crew socks"),
                option("knee", "Knee socks")),
        SHOES("shoes", "Shoes", "shoes", "Barefoot", false, made("athletic", "Running shoes", 0xedf3fd),
                made("loafers", "Penny loafers", 0x5a1e18), made("laceup", "Lace-up boots", 0x4a2c1c),
                made("canvas", "Canvas high-tops", 0x292a2c), made("sandals", "Buckle sandals", 0x9a592c),
                made("lightup", "Light-up sneakers", 0x2b2e36), made("clown", "Clown shoes", 0xd33022));

        /** What the appearance line calls it, and the start of its parts' names. */
        public final String key;
        public final String label;
        /**
         * The colour that tints it: its own, named as the slot ({@link #TINTS}); null: none to pick (the eyes,
         * whose colour is one of {@link #EYE_COLOURS}; the nose, mouth, ears and chin, which are the skin).
         */
        public final String tint;
        /** What wearing nothing here is called (for the face's shapes: the model's own); null: something must be worn. */
        public final String none;
        private final boolean shape;
        public final List<Style> styles;

        Slot(String key, String label, String tint, String none, boolean shape, Style... styles) {
            this.key = key;
            this.label = label;
            this.tint = tint;
            this.none = none;
            this.shape = shape;
            this.styles = List.of(styles);
        }

        /** The part of the model {@code style} is (not for the face's shapes: they are no parts). */
        public String part(String style) {
            return key + "_" + style;
        }

        /** Its style called {@code key}, on either body; null: none. */
        public Style style(String key) {
            for (Style s : styles) if (s.key.equals(key)) return s;
            return null;
        }

        /** Its style called {@code key} that is worn on {@code body}; null: none. */
        public Style style(String key, String body) {
            for (Style s : styles) if (s.key.equals(key) && s.fits(body)) return s;
            return null;
        }

        /** The styles worn on {@code body}, in order. */
        public List<Style> styles(String body) {
            List<Style> out = new ArrayList<>();
            for (Style s : styles) if (s.fits(body)) out.add(s);
            return out;
        }

        /** The styles anyone on {@code body} may wear (those not unlocked at the prize counter), in order. */
        public List<Style> free(String body) {
            List<Style> out = new ArrayList<>();
            for (Style s : styles(body)) if (!locked(this, s.key)) out.add(s);
            return out;
        }

        /** Whether {@code body} must wear something here (underwear always; a top under nothing, on the feminine body). */
        public boolean required(String body) {
            return none == null || (this == UNDERTOP && Appearance.FEMININE.equals(body));
        }

        /** Whether it is a part of the face, whose styles are places for its sliders (no parts of the model). */
        public boolean shape() {
            return shape;
        }

        public static Slot of(String key) {
            for (Slot s : values()) if (s.key.equals(key)) return s;
            return null;
        }
    }

    private static Style option(String key, String label) {
        return new Style(key, label, null, -1);
    }

    /** A style with a colour of its own, {@code natural}. */
    private static Style made(String key, String label, int natural) {
        return new Style(key, label, null, natural);
    }

    private static Style forBody(String key, String label, String body) {
        return new Style(key, label, body, -1);
    }

    /** A face's five shapes ({@code 1} to {@code 5}), named for each body. */
    private static Style[] shapes(String[] feminine, String[] masculine) {
        Style[] out = new Style[10];
        for (int i = 0; i < 5; i++) {
            out[i] = forBody(String.valueOf(i + 1), feminine[i], FEM);
            out[i + 5] = forBody(String.valueOf(i + 1), masculine[i], MASC);
        }
        return out;
    }

    /** Whether {@code style} of {@code slot} must be unlocked to be worn ({@link Unlockables}). */
    public static boolean locked(Slot slot, String style) {
        return Unlockables.style(slot.key, style) != null;
    }

    /** The see-through styles: what is worn under them still shows (and is still drawn). */
    public static boolean sheer(Slot slot, String style) {
        return "mesh".equals(style) && (slot == Slot.SHIRT || slot == Slot.PANTS);
    }

    /**
     * The styles made for one body that the other body has its own of: a player who changes body keeps
     * the v2 model's hair and underwear, the other body's.
     */
    private static final Map<String, String> COUNTERPART = Map.of("hair=longpart", "shortpart",
            "hair=shortpart", "longpart", "underwear=fittedbriefs", "boxerbriefs",
            "underwear=boxerbriefs", "fittedbriefs");

    /** The body below the collar, and the head and neck above it (left out when the player looks through its eyes). */
    public static final String BODY = "body", HEAD = "body_head";

    /** The eyebrows, always drawn (in their shape and colour). */
    public static final String BROWS = "brows";

    /** The look's key for the eyes' colour (one of {@link #EYE_COLOURS}' keys). */
    public static final String EYE_COLOUR = "eyes.color";

    /**
     * The eyes' colours: the eyes are drawn as {@code eyes_<key>}. The v2 models' own six are hazel (their
     * chestnut hazel, the one they start with), brown (deep espresso), honey (honey amber), emerald,
     * sapphire and silver grey.
     */
    public static final List<EyeColour> EYE_COLOURS = List.of(
            new EyeColour("hazel", "Hazel", 0x6d4520), new EyeColour("brown", "Brown", 0x4a2a17),
            new EyeColour("black", "Black", 0x231e1b), new EyeColour("auburn", "Auburn", 0x8e3d1a),
            new EyeColour("copper", "Copper", 0xb86e2a), new EyeColour("honeyblonde", "Honey", 0xa8701f),
            new EyeColour("emerald", "Emerald", 0x3f8a52), new EyeColour("mint", "Mint", 0x8fd2b4),
            new EyeColour("greenombre", "Green ombre", 0x6fa83a), new EyeColour("sapphire", "Sapphire", 0x3f78b0),
            new EyeColour("iceblue", "Ice blue", 0xb4d8f2), new EyeColour("royalblue", "Royal blue", 0x2a50d8),
            new EyeColour("electricblue", "Electric blue", 0x2ec8ff),
            new EyeColour("violetombre", "Violet ombre", 0x9a50d2), new EyeColour("pink", "Pink", 0xf08cb8),
            new EyeColour("cherryred", "Cherry red", 0xd02a2c), new EyeColour("amberslit", "Amber slit", 0xf0a028),
            new EyeColour("silver", "Silver grey", 0x7d8794), new EyeColour("platinum", "Platinum", 0xdfe3ea));

    /** The eyes' colour before one is chosen (the v2 models' own). */
    public static final String DEFAULT_EYES = "hazel";

    /** The eye colour called {@code key}, or null. */
    public static EyeColour eyeColour(String key) {
        for (EyeColour c : EYE_COLOURS) if (c.key.equals(key)) return c;
        return null;
    }

    /** The colour of {@code look}'s eyes (a key of {@link #EYE_COLOURS}). */
    public static String eyes(Appearance look) {
        String c = look.get(EYE_COLOUR);
        return eyeColour(c) == null ? DEFAULT_EYES : c;
    }

    /**
     * What a part belongs to: its name up to a {@code ~} or an {@code @} (the cells of one item: {@code
     * body}, {@code body~1} ...; its variants: {@code necklace_chain@shirt_hoodie}).
     */
    public static String item(String part) {
        int i = part.indexOf('~'), j = part.indexOf('@');
        int k = i < 0 ? j : j < 0 ? i : Math.min(i, j);
        return k < 0 ? part : part.substring(0, k);
    }

    /**
     * The item a variant of a part is made to lie over, or null: {@code necklace_chain@shirt_hoodie} is the
     * chain resting on the hoodie, drawn instead of {@code necklace_chain} while the hoodie is worn.
     */
    public static String over(String part) {
        int j = part.indexOf('@');
        if (j < 0) return null;
        int i = part.indexOf('~', j);
        return i < 0 ? part.substring(j + 1) : part.substring(j + 1, i);
    }

    /** The slots of the face's shapes (the model's own, or one of five more). */
    public static final Set<Slot> FACE = java.util.Collections.unmodifiableSet(
            java.util.EnumSet.of(Slot.EYES, Slot.BROWS, Slot.NOSE, Slot.MOUTH, Slot.EARS, Slot.CHIN));

    /** The colours that tint the model, each kept in the appearance as {@code <tint>.color}: every one its own. */
    public static final List<String> TINTS = List.of("hair", "brows", "facialhair", "hat", "glasses", "earrings",
            "necklace", "wrist", "shirt", "undertop", "pants", "underwear", "socks", "shoes");

    /** What each tint is called in the wardrobe. */
    public static String tintLabel(String tint) {
        return switch (tint) {
            case "skin" -> "Skin";
            case "hair" -> "Hair colour";
            case "brows" -> "Eyebrow colour";
            case "facialhair" -> "Facial hair colour";
            case "hat" -> "Hat colour";
            case "glasses" -> "Frames";
            case "earrings" -> "Earrings colour";
            case "necklace" -> "Necklace colour";
            case "wrist" -> "Wrist colour";
            case "shirt" -> "Top colour";
            case "undertop" -> "Undershirt colour";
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
            case "hair", "brows", "facialhair" -> HAIR;
            case "glasses" -> FRAMES;
            case "earrings", "necklace", "wrist" -> METAL;
            default -> CLOTH;
        };
    }

    /** The colour of {@code tint} before one is chosen. */
    public static int defaultColor(String tint) {
        return switch (tint) {
            case "skin" -> 0xc58c6e;
            case "hair", "brows", "facialhair" -> 0x3b2a1e;
            case "hat" -> 0xc0392b;
            case "glasses" -> 0x151515;
            case "earrings", "necklace", "wrist" -> 0xe0b040;
            case "shirt" -> 0x2f6fd6;
            case "pants" -> 0x33466b;
            case "underwear", "undertop" -> 0x3a3a3a;         // (the v2 models' own are dark)
            case "socks" -> 0xf2f2f2;
            case "shoes" -> 0xf2f2f2;
            default -> 0xffffff;
        };
    }

    /** The colour {@code look} gives {@code tint} (skin included), 0xRRGGBB. */
    public static int color(Appearance look, String tint) {
        if (tint.equals("skin")) return Appearance.hex(look.get("skin"), defaultColor("skin"));
        int own = original(look, tint);
        return look.color(tint, own >= 0 ? own : defaultColor(tint));
    }

    /**
     * The colour that what {@code look} wears in {@code tint}'s slot was made in ({@link Style#natural}), in
     * which it is drawn while the look picks none; -1: it has none, or nothing is worn there.
     */
    public static int original(Appearance look, String tint) {
        Slot slot = Slot.of(tint);                                  // (a tint is named as its slot)
        Style style = slot == null || look.get(slot.key) == null ? null : slot.style(look.get(slot.key), look.body());
        return style == null ? -1 : style.natural();
    }

    // ------------------------------------------------------------------ looks

    /**
     * A new player's look on {@code body}: the v2 model's own hair and underwear, dressed, in the default
     * colours (every one of them its own; the shirt, trousers and shoes as they were made), the face the
     * model's own.
     */
    public static Appearance defaults(String body) {
        boolean fem = !Appearance.MASCULINE.equals(body);
        String line = "body=" + (fem ? Appearance.FEMININE : Appearance.MASCULINE) + ";skin=c58c6e;"
                + "hair=" + (fem ? "longpart" : "shortpart") + ";hair.color=3b2a1e;"
                + EYE_COLOUR + "=" + DEFAULT_EYES + ";brows.color=3b2a1e;facialhair.color=3b2a1e;"
                + "shirt=crewtee;pants=classicjeans;shoes=athletic;socks=crew;socks.color=f2f2f2;"
                + "underwear=" + (fem ? "fittedbriefs" : "boxerbriefs") + ";underwear.color=3a3a3a;"
                + (fem ? "undertop=bralette;" : "") + "undertop.color=3a3a3a";
        return Appearance.parse(line);
    }

    /**
     * {@code look} made wearable: a style the catalogue does not know taken
     * off (one made for the other body: that body's own, if it has one), what
     * must be worn put on (the slot's first style for the body), a colour that
     * is not a colour dropped. What a player sends is shown only after this.
     */
    public static Appearance clean(Appearance look) {
        Appearance out = Sliders.clean(upgrade(look));
        String body = out.body();
        for (Slot s : Slot.values()) {
            if (s.shape()) continue;
            String v = out.get(s.key);
            if (v != null && s.style(v, body) == null) {
                String other = COUNTERPART.get(s.key + "=" + v);
                out = out.with(s.key, other != null && s.style(other, body) != null ? other : null);
            }
            if (out.get(s.key) == null && s.required(body)) out = out.with(s.key, s.styles(body).get(0).key);
        }
        if (out.get(EYE_COLOUR) != null && eyeColour(out.get(EYE_COLOUR)) == null) out = out.with(EYE_COLOUR, null);
        for (String t : TINTS) {
            String c = out.get(t + ".color");
            if (c != null && Appearance.hex(c, -1) < 0) out = out.with(t + ".color", null);
        }
        if (Appearance.hex(out.get("skin"), -1) < 0) out = out.with("skin", null);
        return out;
    }

    /** The shirts, trousers and shoes from before Larson's v2 ones (0.16.0), and the nearest of those to each. */
    private static final Map<String, String> FORMER = Map.ofEntries(
            Map.entry("shirt=tee", "crewtee"), Map.entry("shirt=longsleeve", "buttondown"),
            Map.entry("shirt=tank", "henley"), Map.entry("shirt=sweatshirt", "hoodie"),
            Map.entry("shirt=jacket", "flannel"), Map.entry("shirt=crop", "crewtee"),
            Map.entry("pants=jeans", "classicjeans"), Map.entry("pants=joggers", "athleticjoggers"),
            Map.entry("pants=shorts", "cargo"), Map.entry("pants=leggings", "athleticjoggers"),
            Map.entry("shoes=sneakers", "athletic"), Map.entry("shoes=hightops", "canvas"),
            Map.entry("shoes=boots", "laceup"));

    /** The colours those started in: one still in it was never dyed, and its successor is worn as it was made. */
    private static final Map<Slot, String> FORMER_COLOUR = Map.of(Slot.SHIRT, "2f6fd6", Slot.PANTS, "33466b",
            Slot.SHOES, "f2f2f2");

    /**
     * An earlier look as it is worn now. From before the v2 models (0.8.0): the eyes' colour was their style
     * ({@code eyes=hazel}); the earrings, necklace and wrist shared one colour ({@code jewelry.color}), the
     * undershirt took the underwear's and the eyebrows the hair's - each now starts as that colour, then is
     * its own. (The earlier face's features are not the v2 models': they are left for the model's own.) From
     * before the v2 clothes (0.16.0): a shirt, trousers or shoes that are no more become the nearest of the new
     * ones, dyed if a colour had been picked for them. From before the sliders (0.25.0): a face's shapes were styles
     * ({@code chin=2}); each is where those sliders start now.
     */
    static Appearance upgrade(Appearance look) {
        Appearance out = look;
        String eyes = out.get("eyes");
        if (eyes != null && eyeColour(eyes) != null) {
            if (out.get(EYE_COLOUR) == null) out = out.with(EYE_COLOUR, eyes);
            out = out.with("eyes", null);
        }
        for (Slot s : FACE) {
            String v = out.get(s.key);
            if (v == null) continue;
            out = out.with(s.key, null);
            if (s.style(v, out.body()) != null && !Sliders.moved(out, Sliders.Group.of(s))) {
                out = Sliders.with(out, Sliders.preset(out.body(), s, v));
            }
        }
        String jewellery = out.get("jewelry.color");
        if (jewellery != null) {
            for (String t : List.of("earrings", "necklace", "wrist")) {
                if (out.get(t + ".color") == null) out = out.with(t + ".color", jewellery);
            }
            out = out.with("jewelry.color", null);
        }
        String under = out.get("underwear.color");
        if (under != null && out.get("undertop.color") == null) out = out.with("undertop.color", under);
        String hair = out.get("hair.color");
        if (hair != null && out.get("brows.color") == null) out = out.with("brows.color", hair);
        if (hair != null && out.get("facialhair.color") == null) out = out.with("facialhair.color", hair);
        boolean former = false;
        for (Slot s : FORMER_COLOUR.keySet()) former |= FORMER.containsKey(s.key + "=" + out.get(s.key));
        if (former) {
            for (Map.Entry<Slot, String> e : FORMER_COLOUR.entrySet()) {
                Slot s = e.getKey();
                String style = out.get(s.key), now = FORMER.get(s.key + "=" + style);
                // (one of the prize counter's stays as it was, colour and all; a bare slot's colour waits for
                // whatever is put on next)
                if (now != null) out = out.with(s.key, now);
                if ((now != null || style == null) && e.getValue().equals(out.get(s.tint + ".color"))) {
                    out = out.with(s.tint + ".color", null);
                }
            }
        }
        return out;
    }

    /**
     * A look on {@code body} picked at random: a style for each slot (the
     * extras - hats, glasses, jewellery - often none; facial hair more often on
     * the masculine body), a body and a face of its own ({@link Sliders#random},
     * parts of the face now and then one of the five shapes), colours from the
     * swatches (the eyebrows and facial hair mostly the hair's; the shirt,
     * trousers and shoes mostly as they were made), a natural skin tone from
     * {@link #SKIN}, any eye colour.
     */
    public static Appearance random(String body, java.util.Random r) {
        boolean fem = !Appearance.MASCULINE.equals(body);
        Appearance a = defaults(body).with("skin", String.format("%06x", SKIN.get(r.nextInt(NATURAL_SKINS)).rgb()));
        a = Sliders.random(a, r);
        for (Slot s : Slot.values()) {
            double bare = switch (s) {
                case HAT, GLASSES, EARRINGS, NECKLACE, WRIST -> 0.55;
                case FACIALHAIR -> fem ? 0.95 : 0.5;
                default -> s.shape() ? 0.6 : 0.08;
            };
            List<Style> free = s.free(body);
            String style = !s.required(body) && r.nextDouble() < bare ? null : free.get(r.nextInt(free.size())).key();
            if (!s.shape()) a = a.with(s.key, style);
            else if (style != null) a = Sliders.with(a, Sliders.preset(body, s, style));
        }
        a = a.with(EYE_COLOUR, EYE_COLOURS.get(r.nextInt(EYE_COLOURS.size())).key());
        for (String t : TINTS) {
            List<Swatch> list = swatches(t);
            Swatch dye = list.get(r.nextInt(list.size()));
            a = original(a, t) >= 0 && r.nextDouble() < 0.65 ? a.with(t + ".color", null) : a.withColor(t, dye.rgb());
        }
        for (String t : List.of("brows", "facialhair")) {
            if (r.nextDouble() < 0.75) a = a.withColor(t, a.color("hair", defaultColor("hair")));
        }
        return clean(a);
    }

    /** The style {@code look} wears in {@code slot}, or null (for the face's shapes: the model's own, or one of the player's making). */
    public static String worn(Appearance look, Slot slot) {
        if (slot.shape()) return Sliders.shape(look, slot);
        String v = look.get(slot.key);
        return v == null || slot.style(v, look.body()) == null ? null : v;
    }

    /** {@code look} with {@code style} in {@code slot} (null: nothing there; for the face's shapes: the model's own). */
    public static Appearance wear(Appearance look, Slot slot, String style) {
        return clean(slot.shape() ? Sliders.with(look, Sliders.preset(look.body(), slot, style)) : look.with(slot.key, style));
    }

    /**
     * The parts of the model to draw for {@code look}: the body, the eyes in
     * their colour and the eyebrows, every cell of what is worn (of what the
     * model has: {@code available}), but the cells something worn hides; of
     * an item with variants ({@link #over}), the one made for what it is worn
     * over. {@code covers} gives the cells a part hides (its node's {@code
     * covers}).
     *
     * <p>Underwear is left off under trousers and an undershirt under a top
     * (the thin layers would show through the thicker ones as the body moves),
     * but for the see-through mesh ones ({@link #sheer}).
     */
    public static Set<String> parts(Appearance look, Collection<String> available, Map<String, ? extends Collection<String>> covers) {
        Set<String> items = new java.util.HashSet<>(List.of(BODY, HEAD, BROWS, "eyes_" + eyes(look)));
        List<String> worn = new ArrayList<>();
        String pantsStyle = worn(look, Slot.PANTS), shirtStyle = worn(look, Slot.SHIRT);
        // (a see-through mesh hides nothing: what is under it is drawn)
        boolean pants = pantsStyle != null && !sheer(Slot.PANTS, pantsStyle);
        boolean shirt = shirtStyle != null && !sheer(Slot.SHIRT, shirtStyle);
        for (Slot s : Slot.values()) {
            String style = worn(look, s);
            if (style == null || s.shape()) continue;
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

    /**
     * Every item the model of {@code body} has that this catalogue knows (for checking a model against it:
     * its parts' {@link #item}s): the body, the eyes in every colour, the eyebrows, and every style worn as
     * parts on that body.
     */
    public static List<String> allParts(String body) {
        List<String> all = new ArrayList<>(List.of(BODY, HEAD, BROWS));
        for (EyeColour c : EYE_COLOURS) all.add("eyes_" + c.key());
        for (Slot s : Slot.values()) {
            if (s.shape()) continue;
            for (Style st : s.styles(body)) all.add(s.part(st.key));
        }
        return all;
    }
}
