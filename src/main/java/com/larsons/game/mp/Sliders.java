package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The wardrobe's sliders: how a player's body and face are shaped, beyond what they wear. Each goes from -1 (all the way
 * down) over 0 (as the model has it) to 1 (all the way up); the models know them by their keys ({@link
 * com.larsons.game.g3d.Cage}), and clothes, hair and hats go where the body under them goes.
 *
 * <p>A look keeps them in two entries, {@code build} for the body and {@code face}: two characters a slider in the order
 * of the lists here (0 to 200 in base 36; 100, {@code 2s}, is the middle), those left at the middle at the end cut off.
 * So the order is what is saved and sent: <b>new ones go at the end of their list</b>.
 *
 * <p>The face's five shapes in each section of the wardrobe ({@link Cosmetics.Slot#shape}) are places for its sliders to
 * start from ({@link #preset}).
 */
public final class Sliders {

    private Sliders() {}

    /** What a slider shapes: the body, or a part of the face. */
    public enum Group {
        BODY(null), FACE(null), EYES(Cosmetics.Slot.EYES), BROWS(Cosmetics.Slot.BROWS), NOSE(Cosmetics.Slot.NOSE),
        MOUTH(Cosmetics.Slot.MOUTH), EARS(Cosmetics.Slot.EARS), CHIN(Cosmetics.Slot.CHIN);

        /** The section of the wardrobe it is shown in, with that one's five shapes; null: it has a section of its own. */
        public final Cosmetics.Slot slot;

        Group(Cosmetics.Slot slot) {
            this.slot = slot;
        }

        static Group of(Cosmetics.Slot slot) {
            for (Group g : values()) if (g.slot == slot && slot != null) return g;
            return null;
        }
    }

    /** One slider: what the models call it, what the wardrobe does, and what it shapes. */
    public record Slider(String key, String label, Group group) {}

    /** The look's keys for them. */
    public static final String BODY_KEY = "build", FACE_KEY = "face";

    /** The slider that makes a player taller or shorter as a whole: it is no shape of the models, but how large they are drawn. */
    public static final String HEIGHT = "height";
    /** How much taller all the way up (and shorter all the way down) is, of one's height. */
    public static final double TALLER = 0.06;

    public static final List<Slider> BODY = list(Group.BODY, HEIGHT, "Height", "muscle", "Muscle", "weight", "Weight",
            "shoulders", "Shoulders", "chest", "Chest", "waist", "Waist", "belly", "Belly", "hips", "Hips",
            "glutes", "Glutes", "arms", "Arms", "thighs", "Thighs", "calves", "Calves", "neck", "Neck");

    public static final List<Slider> FACE = join(
            list(Group.FACE, "facewidth", "Width", "facelength", "Length", "forehead", "Forehead", "cheekbones", "Cheekbones",
                    "cheeks", "Cheeks", "age", "Age"),
            list(Group.EYES, "eyesize", "Size", "eyespace", "Apart", "eyeheight", "Height", "eyeopen", "Open", "eyetilt", "Tilt",
                    "eyelid", "Lid fold", "eyebags", "Bags"),
            list(Group.BROWS, "browheight", "Height", "browangle", "Angle", "browdepth", "Ridge", "browthick", "Thickness"),
            list(Group.NOSE, "nosewidth", "Width", "noselength", "Length", "nosedepth", "Depth", "nosebridge", "Bridge",
                    "nosetip", "Tip up", "nosetipwidth", "Tip width", "nostrils", "Nostrils"),
            list(Group.MOUTH, "mouthwidth", "Width", "mouthheight", "Height", "mouthdepth", "Depth", "upperlip", "Upper lip",
                    "lowerlip", "Lower lip", "mouthcorners", "Corners", "cupidsbow", "Cupid's bow"),
            list(Group.EARS, "earsize", "Size", "earwing", "Stand out", "earheight", "Height", "earpoint", "Pointed",
                    "earlobe", "Lobes"),
            list(Group.CHIN, "jawwidth", "Jaw width", "jawangle", "Jaw angle", "chinwidth", "Chin width", "chinlength", "Length",
                    "chindepth", "Forward", "chincleft", "Cleft"));

    private static final Map<String, Slider> BY_KEY = new HashMap<>();

    static {
        for (Slider s : BODY) BY_KEY.put(s.key, s);
        for (Slider s : FACE) BY_KEY.put(s.key, s);
    }

    private static List<Slider> list(Group g, String... keysAndLabels) {
        List<Slider> out = new ArrayList<>();
        for (int i = 0; i < keysAndLabels.length; i += 2) out.add(new Slider(keysAndLabels[i], keysAndLabels[i + 1], g));
        return List.copyOf(out);
    }

    @SafeVarargs
    private static List<Slider> join(List<Slider>... lists) {
        List<Slider> out = new ArrayList<>();
        for (List<Slider> l : lists) out.addAll(l);
        return List.copyOf(out);
    }

    /** The slider called {@code key}, or null. */
    public static Slider of(String key) {
        return BY_KEY.get(key);
    }

    /** The sliders of {@code g}, in order. */
    public static List<Slider> of(Group g) {
        List<Slider> out = new ArrayList<>();
        for (Slider s : g == Group.BODY ? BODY : FACE) if (s.group == g) out.add(s);
        return out;
    }

    // ------------------------------------------------------------------ in a look

    private static final int MIDDLE = 100, MOST = 200;

    /** Where {@code look} has the sliders that are not in the middle, -1 to 1, by key. */
    public static Map<String, Double> values(Appearance look) {
        Map<String, Double> out = new LinkedHashMap<>();
        read(look.get(BODY_KEY), BODY, out);
        read(look.get(FACE_KEY), FACE, out);
        return out;
    }

    /** Where {@code look} has the slider {@code key}, -1 to 1. */
    public static double at(Appearance look, String key) {
        return values(look).getOrDefault(key, 0.0);
    }

    /** {@code look} with the slider {@code key} at {@code v}. */
    public static Appearance with(Appearance look, String key, double v) {
        return with(look, Map.of(key, v));
    }

    /** {@code look} with the sliders in {@code to} there. */
    public static Appearance with(Appearance look, Map<String, Double> to) {
        Map<String, Double> all = values(look);
        all.putAll(to);
        return look.with(BODY_KEY, write(all, BODY)).with(FACE_KEY, write(all, FACE));
    }

    /** {@code look} with every slider of {@code g} back in the middle. */
    public static Appearance without(Appearance look, Group g) {
        Map<String, Double> zero = new LinkedHashMap<>();
        for (Slider s : of(g)) zero.put(s.key, 0.0);
        return with(look, zero);
    }

    /** {@code look} with its entries for them as they are written here: nothing in them that is no slider's. */
    static Appearance clean(Appearance look) {
        return look.get(BODY_KEY) == null && look.get(FACE_KEY) == null ? look : with(look, Map.of());
    }

    private static void read(String line, List<Slider> list, Map<String, Double> out) {
        if (line == null) return;
        for (int i = 0; i < list.size() && i * 2 + 2 <= line.length(); i++) {
            int v;
            try {
                v = Integer.parseInt(line.substring(i * 2, i * 2 + 2), 36);
            } catch (NumberFormatException e) {
                continue;
            }
            v = Math.max(0, Math.min(MOST, v));
            if (v != MIDDLE) out.put(list.get(i).key, (v - MIDDLE) / 100.0);
        }
    }

    /** As a look keeps them; null: all in the middle. */
    private static String write(Map<String, Double> all, List<Slider> list) {
        StringBuilder b = new StringBuilder();
        int last = 0;
        for (Slider s : list) {
            int v = MIDDLE + (int) Math.round(100 * Math.max(-1, Math.min(1, all.getOrDefault(s.key, 0.0))));
            String two = Integer.toString(v, 36);
            b.append(two.length() < 2 ? "0" : "").append(two);
            if (v != MIDDLE) last = b.length();
        }
        return last == 0 ? null : b.substring(0, last).toLowerCase(Locale.ROOT);
    }

    /** How large {@code look} is drawn: 1 is as the model is. */
    public static double scale(Appearance look) {
        return 1 + TALLER * at(look, HEIGHT);
    }

    // ------------------------------------------------------------------ the face's five shapes

    /**
     * What each of the wardrobe's shapes of a part of the face is, by the slot's key and the style's: where its sliders go (the others of that part to the
     * middle). First the feminine body's five, then the masculine one's, each as {@link Cosmetics.Slot} names them.
     */
    private static final Map<String, String[]> SHAPES = Map.of(
            "eyes", new String[]{
                    "eyetilt 60 eyeopen -15 eyesize 10", "eyesize 65 eyeopen 60", "eyelid 80 eyeopen -35 eyetilt 25",
                    "eyespace 65 eyesize 35 eyeopen 30", "eyetilt -65 eyesize 20 eyelid 20",
                    "eyetilt 45 eyeopen -50 eyesize -15 eyespace -10", "eyesize 50 eyeopen 50", "eyelid 90 eyeopen -30 eyebags 20",
                    "eyespace 65 eyeopen 30", "eyetilt -55 eyesize 15 eyebags -30"},
            "brows", new String[]{
                    "browangle -40 browheight -10", "browheight 70 browangle 60", "browthick 80", "browthick -80 browheight 20",
                    "browangle -20 browheight 30 browthick -20",
                    "browangle -40 browthick 45", "browangle 70", "browthick 90 browdepth 50 browheight -30", "browthick -60",
                    "browheight 50 browangle 20"},
            "nose", new String[]{
                    "noselength -60 nosetip 70 nosedepth -30 nosebridge -40", "noselength 15 nosebridge 15 nosetipwidth -30",
                    "nosetipwidth 60 nosewidth 25 nosebridge -20", "nosewidth -60 nosetipwidth -60 nostrils -40",
                    "nosebridge 70 nosedepth 20 nosetip -20",
                    "nosebridge 12 nosetipwidth -20 noselength 10", "nosebridge 90 nosedepth 40 nosetip -30",
                    "nosewidth 70 nostrils 50 nosetipwidth 40", "nosewidth -60 nosetipwidth -50 nostrils -40", "noselength -60 nosetip 60"},
            "mouth", new String[]{
                    "upperlip 70 lowerlip 80", "cupidsbow 90 mouthwidth -30 upperlip 30 lowerlip 30", "mouthwidth 70 mouthcorners 35",
                    "upperlip -60 lowerlip -60 mouthwidth -15", "lowerlip 60 mouthwidth -35 mouthdepth 50 mouthcorners -10",
                    "upperlip 50 lowerlip 60 cupidsbow 30", "cupidsbow 60 mouthwidth 10", "mouthwidth 70 mouthcorners 30",
                    "upperlip -60 lowerlip -50 mouthcorners -15", "lowerlip 35 mouthcorners 15 cupidsbow -40"},
            "ears", new String[]{
                    "earsize -60 earwing -70", "earlobe 90", "earsize 35 earheight 30 earlobe -30", "earwing 90", "earpoint 100 earsize 20",
                    "earsize -60 earwing -70", "earlobe 90", "earsize 35 earheight 30 earlobe -30", "earwing 90", "earpoint 100 earsize 20"},
            "chin", new String[]{
                    "jawwidth -70 chinwidth -60", "jawangle -30 chinwidth 30 chinlength -30", "jawangle 60 jawwidth 10 chindepth 20",
                    "jawwidth 55 chinwidth 50", "chinlength 70 jawwidth -25",
                    "jawwidth 60 jawangle 60 chinwidth 40 chincleft 40", "jawwidth 90 chinwidth 70 chindepth 30",
                    "jawwidth -50 chinwidth -30 chindepth 20", "jawwidth -30 jawangle -50 chinwidth -10", "chinlength 70 jawangle 40"});

    /** Where the sliders of {@code slot} go for its shape {@code style} on {@code body} (every one of them; all in the middle: the model's own, null). */
    static Map<String, Double> preset(String body, Cosmetics.Slot slot, String style) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Slider s : of(Group.of(slot))) out.put(s.key, 0.0);
        if (style == null) return out;
        int i = style.charAt(0) - '1' + (Appearance.MASCULINE.equals(body) ? 5 : 0);
        String[] words = SHAPES.get(slot.key)[i].split(" ");
        for (int k = 0; k + 1 < words.length; k += 2) out.put(words[k], Integer.parseInt(words[k + 1]) / 100.0);
        return out;
    }

    /** Which of {@code slot}'s shapes {@code look} has its sliders at; null: none of them (all in the middle, or somewhere else: {@link #own}). */
    static String shape(Appearance look, Cosmetics.Slot slot) {
        Map<String, Double> now = values(look);
        for (Cosmetics.Style s : slot.styles(look.body())) if (same(now, preset(look.body(), slot, s.key()))) return s.key();
        return null;
    }

    /** Whether any slider of {@code g} is not in the middle. */
    static boolean moved(Appearance look, Group g) {
        Map<String, Double> now = values(look);
        for (Slider s : of(g)) if (now.containsKey(s.key)) return true;
        return false;
    }

    private static boolean same(Map<String, Double> now, Map<String, Double> to) {
        for (Map.Entry<String, Double> e : to.entrySet()) {
            if (Math.abs(now.getOrDefault(e.getKey(), 0.0) - e.getValue()) > 0.004) return false;
        }
        return true;
    }

    /** {@code look} with a body and a face of its own: each slider somewhere about the middle, seldom far off. */
    static Appearance random(Appearance look, java.util.Random r) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (Slider s : BODY) out.put(s.key, near(r, s.key.equals(HEIGHT) ? 0.45 : 0.28));
        for (Slider s : FACE) {
            // (young more often than old, and hardly any pointed ears)
            double v = near(r, 0.26);
            out.put(s.key, s.key.equals("age") ? Math.max(-0.4, Math.min(0.7, v)) : s.key.equals("earpoint") ? Math.min(0.15, v) : v);
        }
        return with(look, out);
    }

    private static double near(java.util.Random r, double wide) {
        return Math.round(100 * Math.max(-0.9, Math.min(0.9, r.nextGaussian() * wide))) / 100.0;
    }
}
