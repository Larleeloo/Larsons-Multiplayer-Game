package com.larsons.game.shooter;

import com.larsons.game.net.Wire;
import com.larsons.game.util.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a player has waiting for them at home, and how far they have got: guns, ammo and coins they sent back from a shrine,
 * safe until they take them along again. It is kept with their account on the host.
 */
public final class Stash {

    /** The most guns it holds. */
    public static final int GUNS = 10;

    public final List<Gun> guns = new ArrayList<>();
    public int ammo, coins;
    /** The farthest room they cleared, their best score, how often they set out, and what they have beaten in all. */
    public int room, score, runs, kills;
    /** Guns and other things a newer version of the game wrote here, which this one does not know: kept as they were. */
    private List<Object> strange = List.of();
    private Map<String, Object> unknown = Map.of();

    public Stash() {}

    public Stash(Stash o) {
        set(o);
    }

    public Stash set(Stash o) {
        if (o != this) {
            guns.clear();
            guns.addAll(o.guns);
        }
        ammo = o.ammo;
        coins = o.coins;
        room = o.room;
        score = o.score;
        runs = o.runs;
        kills = o.kills;
        strange = o.strange;
        unknown = o.unknown;
        return this;
    }

    public boolean empty() {
        return guns.isEmpty() && ammo == 0 && coins == 0;
    }

    /** Whether they have never set out, so that there is nothing to keep. */
    public boolean untouched() {
        return empty() && runs == 0 && strange.isEmpty() && unknown.isEmpty();
    }

    // ---- in an account

    public Map<String, Object> json() {
        Map<String, Object> j = new LinkedHashMap<>(unknown);
        List<Object> g = new ArrayList<>();
        for (Gun a : guns) g.add(a.text());
        g.addAll(strange);
        j.put("guns", g);
        j.put("ammo", ammo);
        j.put("coins", coins);
        j.put("room", room);
        j.put("score", score);
        j.put("runs", runs);
        j.put("kills", kills);
        return j;
    }

    private static final java.util.Set<String> KNOWN = java.util.Set.of("guns", "ammo", "coins", "room", "score", "runs", "kills");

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
        s.ammo = Math.max(0, Math.min(Hands.POUCH, (int) Json.num(j, "ammo", 0)));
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
        w.i32(ammo).i32(coins).i32(room).i32(score).i32(runs).i32(kills);
    }

    public static Stash read(Wire.Reader r) {
        Stash s = new Stash();
        int n = r.u8();
        for (int i = 0; i < n; i++) {
            Gun g = Gun.of(r.i64());
            if (g != null && s.guns.size() < GUNS) s.guns.add(g);
        }
        s.ammo = r.i32();
        s.coins = r.i32();
        s.room = r.i32();
        s.score = r.i32();
        s.runs = r.i32();
        s.kills = r.i32();
        return s;
    }
}
