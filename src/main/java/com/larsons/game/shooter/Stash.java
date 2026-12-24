package com.larsons.game.shooter;

import com.larsons.game.net.Wire;
import com.larsons.game.util.Json;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * What a player has waiting for them at home, and how far they have got: guns, items, ammo and coins they sent back from a
 * shrine, safe until they take them along again. It is kept with their account on the host. What the shop in the gatehouse has
 * for them is in here too, but only until they come back the next time.
 */
public final class Stash {

    /** The most guns it holds, and stacks of items. */
    public static final int GUNS = 10, ITEMS = 10;
    /** So many guns the shop has at a time. */
    public static final int OFFERS = 6;

    public final List<Gun> guns = new ArrayList<>();
    /** Up to three of one item in each. */
    public final List<Slot> items = new ArrayList<>();
    /** Ammo of each kind. */
    public final int[] ammo = new int[Ammo.KINDS];
    public int coins;
    /** What the shop has for them (null: sold). */
    public final Gun[] offers = new Gun[OFFERS];
    /** The farthest room they cleared, their best score, how often they set out, and what they have beaten in all. */
    public int room, score, runs, kills;
    /** Guns, items and other things a newer version of the game wrote here, which this one does not know: kept as they were. */
    private List<Object> strange = List.of(), stranger = List.of();
    private Map<String, Object> unknown = Map.of();

    public Stash() {}

    public Stash(Stash o) {
        set(o);
    }

    public Stash set(Stash o) {
        if (o != this) {
            guns.clear();
            guns.addAll(o.guns);
            items.clear();
            items.addAll(o.items);
        }
        System.arraycopy(o.ammo, 0, ammo, 0, ammo.length);
        System.arraycopy(o.offers, 0, offers, 0, offers.length);
        coins = o.coins;
        room = o.room;
        score = o.score;
        runs = o.runs;
        kills = o.kills;
        strange = o.strange;
        stranger = o.stranger;
        unknown = o.unknown;
        return this;
    }

    public boolean empty() {
        return guns.isEmpty() && items.isEmpty() && Arrays.stream(ammo).allMatch(n -> n == 0) && coins == 0;
    }

    /** Whether they have never set out, so that there is nothing to keep. */
    public boolean untouched() {
        return empty() && runs == 0 && strange.isEmpty() && stranger.isEmpty() && unknown.isEmpty();
    }

    /** Six guns for the shop, as good as those in the farthest room they have been to. */
    void restock(Random random) {
        for (int i = 0; i < OFFERS; i++) offers[i] = Gun.find(random, Math.max(1, room));
    }

    /** As many as there is room for of {@code n} more of {@code item}: that many. */
    int gets(Item item, int n) {
        int left = n;
        for (int i = 0; i < items.size() && left > 0; i++) {
            Slot l = items.get(i);
            int more = l.item() != item ? 0 : Math.min(left, Item.STACK - l.count());
            if (more <= 0) continue;
            items.set(i, Slot.of(item, l.count() + more));
            left -= more;
        }
        while (left > 0 && items.size() < ITEMS) {
            int more = Math.min(left, Item.STACK);
            items.add(Slot.of(item, more));
            left -= more;
        }
        return n - left;
    }

    // ---- in an account

    public Map<String, Object> json() {
        Map<String, Object> j = new LinkedHashMap<>(unknown);
        List<Object> g = new ArrayList<>();
        for (Gun a : guns) g.add(a.text());
        g.addAll(strange);
        j.put("guns", g);
        // (what there was before there were four kinds of ammo is kinetic)
        for (int i = 0; i < ammo.length; i++) if (i == 0 || ammo[i] > 0) j.put(NAMES[i], ammo[i]);
        List<Object> all = new ArrayList<>();
        for (Slot l : items) all.add(l.item().text() + ":" + l.count());
        all.addAll(stranger);
        if (!all.isEmpty()) j.put("items", all);
        j.put("coins", coins);
        j.put("room", room);
        j.put("score", score);
        j.put("runs", runs);
        j.put("kills", kills);
        return j;
    }

    private static final String[] NAMES = {"ammo", "fire", "ice", "electric"};
    private static final Set<String> KNOWN = Set.of("guns", "ammo", "fire", "ice", "electric", "items", "coins", "room", "score", "runs", "kills");

    /** Out of what {@link #json} made; an empty one of anything else. */
    @SuppressWarnings("unchecked")
    public static Stash of(Object o) {
        Stash s = new Stash();
        if (!(o instanceof Map<?, ?> m)) return s;
        Map<String, Object> j = (Map<String, Object>) m;
        if (j.get("guns") instanceof List<?> l) {
            List<Object> strange = new ArrayList<>();
            for (Object g : l) {
                Gun a = Gun.parse(String.valueOf(g));
                if (a == null) strange.add(g);
                else if (s.guns.size() < GUNS) s.guns.add(a);
            }
            s.strange = List.copyOf(strange);
        }
        if (j.get("items") instanceof List<?> l) {
            List<Object> strange = new ArrayList<>();
            for (Object one : l) {
                String[] t = String.valueOf(one).split(":", 2);
                Item i = Item.parse(t[0]);
                int n = t.length < 2 || !t[1].matches("[1-9]") ? 0 : Integer.parseInt(t[1]);
                if (i == null || n == 0) strange.add(one);
                else s.gets(i, n);
            }
            s.stranger = List.copyOf(strange);
        }
        for (int i = 0; i < s.ammo.length; i++) s.ammo[i] = Math.max(0, Math.min(Hands.POUCH, (int) Json.num(j, NAMES[i], 0)));
        s.coins = Math.max(0, (int) Json.num(j, "coins", 0));
        s.room = Math.max(0, (int) Json.num(j, "room", 0));
        s.score = Math.max(0, (int) Json.num(j, "score", 0));
        s.runs = Math.max(0, (int) Json.num(j, "runs", 0));
        s.kills = Math.max(0, (int) Json.num(j, "kills", 0));
        Map<String, Object> unknown = new LinkedHashMap<>();
        for (var e : j.entrySet()) if (!KNOWN.contains(e.getKey())) unknown.put(e.getKey(), e.getValue());
        s.unknown = unknown;
        return s;
    }

    // ---- on the way to its owner

    public void write(Wire.Writer w) {
        w.u8(guns.size());
        for (Gun g : guns) w.i64(g.code);
        w.u8(items.size());
        for (Slot l : items) Slot.write(w, l);
        for (int n : ammo) w.i16(n);
        for (Gun g : offers) w.i64(g == null ? 0 : g.code);
        w.i32(coins).i32(room).i32(score).i32(runs).i32(kills);
    }

    public static Stash read(Wire.Reader r) {
        Stash s = new Stash();
        int n = r.u8();
        for (int i = 0; i < n; i++) {
            Gun g = Gun.of(r.i64());
            if (g != null && s.guns.size() < GUNS) s.guns.add(g);
        }
        n = r.u8();
        for (int i = 0; i < n; i++) {
            Slot l = Slot.read(r);
            if (l != null && l.item() != null && s.items.size() < ITEMS) s.items.add(l);
        }
        for (int i = 0; i < s.ammo.length; i++) s.ammo[i] = r.u16();
        for (int i = 0; i < OFFERS; i++) s.offers[i] = Gun.of(r.i64());
        s.coins = r.i32();
        s.room = r.i32();
        s.score = r.i32();
        s.runs = r.i32();
        s.kills = r.i32();
        return s;
    }
}
