package com.larsons.game.lobby;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * How a player looks: the body, the skin tone, and the cosmetic worn in each
 * slot with its colour - {@code body=feminine;skin=c58c6e;hair=bob;hair.color=3b2a1e;shirt=tee;...}.
 * It travels as that one line (at most {@link #MAX_LENGTH} characters), and
 * every copy that comes off the wire is cleaned ({@link #parse}): unknown
 * characters dropped, lengths capped, so another player's line can never be
 * more than a list of short names. Which names mean something is the
 * cosmetics catalogue's business ({@code mp/Cosmetics}); one it does not know
 * is simply not drawn.
 */
public final class Appearance {

    public static final int MAX_LENGTH = 800;
    public static final int MAX_ENTRIES = 64;
    private static final int MAX_KEY = 24, MAX_VALUE = 32;

    /** The body every model is built on. */
    public static final String FEMININE = "feminine", MASCULINE = "masculine";

    private final Map<String, String> values;

    private Appearance(Map<String, String> values) {
        this.values = Collections.unmodifiableMap(values);
    }

    /**
     * The look of a new player: the feminine body, its own hair and underwear, in a tee, jeans and sneakers
     * (as the wardrobe's {@code Cosmetics.defaults}; this one is for where the wardrobe is not at hand).
     */
    public static Appearance defaults() {
        return parse("body=feminine;skin=c58c6e;hair=longpart;hair.color=3b2a1e;eyes.color=hazel;"
                + "brows.color=3b2a1e;facialhair.color=3b2a1e;shirt=tee;shirt.color=2f6fd6;pants=jeans;"
                + "pants.color=33466b;shoes=sneakers;shoes.color=f2f2f2;socks=crew;socks.color=f2f2f2;"
                + "underwear=fittedbriefs;underwear.color=3a3a3a;undertop=bralette;undertop.color=3a3a3a");
    }

    /** {@code line} read leniently: what is not a {@code key=value} of the allowed characters is left out. */
    public static Appearance parse(String line) {
        Map<String, String> m = new LinkedHashMap<>();
        if (line != null) {
            String s = line.length() > MAX_LENGTH ? line.substring(0, MAX_LENGTH) : line;
            for (String part : s.split(";")) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                String k = clean(part.substring(0, eq), MAX_KEY, true);
                String v = clean(part.substring(eq + 1), MAX_VALUE, false);
                if (k.isEmpty() || v.isEmpty()) continue;
                if (m.size() >= MAX_ENTRIES && !m.containsKey(k)) break;
                m.put(k, v);
            }
        }
        if (!FEMININE.equals(m.get("body")) && !MASCULINE.equals(m.get("body"))) m.put("body", FEMININE);
        return new Appearance(m);
    }

    private static String clean(String s, int max, boolean key) {
        StringBuilder b = new StringBuilder();
        for (char c : s.trim().toLowerCase(Locale.ROOT).toCharArray()) {
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-'
                    || (key && c == '.');
            if (ok) b.append(c);
            if (b.length() >= max) break;
        }
        return b.toString();
    }

    public String get(String key) {
        return values.get(key);
    }

    public String get(String key, String fallback) {
        String v = values.get(key);
        return v == null ? fallback : v;
    }

    public String body() {
        return values.get("body");
    }

    /** The colour of a slot ({@code <slot>.color}) as 0xRRGGBB, or {@code fallback}. */
    public int color(String slot, int fallback) {
        return hex(values.get(slot + ".color"), fallback);
    }

    /** A copy with {@code key} set to {@code value} (removed when value is null or "none"). */
    public Appearance with(String key, String value) {
        Map<String, String> m = new LinkedHashMap<>(values);
        if (value == null || value.isEmpty()) m.remove(key);
        else m.put(key, value);
        return parse(toLine(m));
    }

    /** A copy with the colour of {@code slot} set. */
    public Appearance withColor(String slot, int rgb) {
        return with(slot + ".color", String.format(Locale.ROOT, "%06x", rgb & 0xFFFFFF));
    }

    public Map<String, String> values() {
        return values;
    }

    /** As it travels and is saved. */
    public String toLine() {
        return toLine(values);
    }

    private static String toLine(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet()) {
            if (b.length() > 0) b.append(';');
            b.append(e.getKey()).append('=').append(e.getValue());
        }
        return b.length() > MAX_LENGTH ? b.substring(0, MAX_LENGTH) : b.toString();
    }

    /** "c58c6e" as 0xc58c6e; {@code fallback} for anything else. */
    public static int hex(String s, int fallback) {
        if (s == null || s.length() != 6) return fallback;
        try {
            return Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Appearance a && a.values.equals(values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return toLine();
    }
}
