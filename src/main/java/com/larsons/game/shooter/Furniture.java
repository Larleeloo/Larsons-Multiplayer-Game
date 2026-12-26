package com.larsons.game.shooter;

import com.larsons.game.shooter.Indoors.Role;
import com.larsons.game.shooter.Plan.Bay;
import com.larsons.game.shooter.Plan.Line;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * What the parts of a room with a roof are there for ({@link Indoors}): where a king lies, where they pray, build coffins, stack bones, where the vault has come
 * down. That decides which walls and floors a part has, and what stands about in it. Nothing is put where it would close a way, and in the end every
 * corner gets some light.
 */
final class Furniture {

    enum Theme { HALL, WAY_IN, KING, CHAPEL, FALLEN, GUARDS, BURIAL, STORE, BONES, COFFINS, TABLES, BOOKS, SKULLS, URNS, WELL, PASSAGE }

    /**
     * What the parts of a place are there for, each as often as it is named: great bays that hang together, the one in the midst of them if they are many or
     * few, the low ones beside them, and chambers (each of those once, before one comes again).
     */
    private record Customs(Theme[] naves, Theme[] heart, Theme[] few, Theme[] aisles, Theme[] chambers) {}

    private static final Customs UNDERGROUND = new Customs(
            new Theme[]{Theme.BURIAL, Theme.BURIAL, Theme.GUARDS, Theme.HALL, Theme.GUARDS, Theme.CHAPEL},
            new Theme[]{Theme.KING, Theme.KING, Theme.FALLEN, Theme.SKULLS, Theme.WELL},
            new Theme[]{Theme.KING, Theme.FALLEN, Theme.SKULLS, Theme.WELL, Theme.HALL, Theme.BURIAL, Theme.STORE},
            new Theme[]{Theme.HALL, Theme.BURIAL, Theme.BURIAL, Theme.URNS, Theme.STORE, Theme.PASSAGE, Theme.PASSAGE, Theme.HALL, Theme.FALLEN, Theme.BURIAL},
            new Theme[]{Theme.BURIAL, Theme.BONES, Theme.COFFINS, Theme.CHAPEL, Theme.TABLES, Theme.STORE, Theme.BOOKS, Theme.FALLEN, Theme.URNS, Theme.SKULLS});
    private static final Customs CHURCH = new Customs(
            new Theme[]{Theme.CHAPEL, Theme.CHAPEL, Theme.CHAPEL, Theme.GUARDS, Theme.HALL, Theme.BURIAL},
            new Theme[]{Theme.KING, Theme.KING, Theme.FALLEN, Theme.GUARDS, Theme.KING},
            new Theme[]{Theme.KING, Theme.FALLEN, Theme.HALL, Theme.BURIAL, Theme.BOOKS, Theme.TABLES},
            new Theme[]{Theme.HALL, Theme.BURIAL, Theme.PASSAGE, Theme.CHAPEL, Theme.PASSAGE, Theme.HALL, Theme.BOOKS, Theme.FALLEN, Theme.STORE, Theme.URNS},
            new Theme[]{Theme.CHAPEL, Theme.BOOKS, Theme.TABLES, Theme.CHAPEL, Theme.STORE, Theme.BURIAL, Theme.GUARDS, Theme.FALLEN, Theme.COFFINS, Theme.KING});
    private static final Customs FLOODED = new Customs(
            new Theme[]{Theme.BURIAL, Theme.BURIAL, Theme.GUARDS, Theme.HALL, Theme.URNS, Theme.HALL},
            new Theme[]{Theme.KING, Theme.KING, Theme.KING, Theme.FALLEN, Theme.WELL},
            new Theme[]{Theme.KING, Theme.KING, Theme.FALLEN, Theme.WELL, Theme.HALL, Theme.BURIAL, Theme.GUARDS},
            new Theme[]{Theme.HALL, Theme.PASSAGE, Theme.URNS, Theme.BURIAL, Theme.PASSAGE, Theme.HALL, Theme.FALLEN, Theme.STORE, Theme.PASSAGE, Theme.BURIAL},
            new Theme[]{Theme.BURIAL, Theme.URNS, Theme.STORE, Theme.WELL, Theme.FALLEN, Theme.KING, Theme.GUARDS, Theme.COFFINS, Theme.SKULLS, Theme.TABLES});

    /** Which walls a part has where nothing but earth is behind them, and which between two parts: each as often as it is named. */
    private static final Map<Theme, String[]> EARTH = new EnumMap<>(Theme.class), INNER = new EnumMap<>(Theme.class);
    /** ... and in a chapel, which stands above the ground: there is a window wherever the night is behind a wall. */
    private static final Map<Theme, String[]> BRIGHT = new EnumMap<>(Theme.class);

    static {
        String[] graves = {"niches 1", "niches 2", "niches 3", "niches 4"}, any = {"niches 1", "niches 2", "niches 3", "niches 4", "wall tomb", "broken wall", "candle wall", "blind arches", "wall", "wall 2", "high window"};
        String[] plain = {"wall", "wall 2"}, inner = {"wall", "wall", "wall 2", "blind arches", "candle wall"};
        for (Theme t : Theme.values()) {
            EARTH.put(t, any);
            INNER.put(t, inner);
        }
        EARTH.put(Theme.BURIAL, new String[]{"niches 1", "niches 2", "niches 3", "niches 4", "niches 2", "wall tomb", "wall"});
        EARTH.put(Theme.PASSAGE, new String[]{"niches 1", "niches 2", "niches 3", "niches 4", "wall", "wall 2", "broken wall"});
        EARTH.put(Theme.URNS, new String[]{"niches 1", "niches 4", "blind arches", "candle wall", "wall"});
        EARTH.put(Theme.FALLEN, new String[]{"broken wall", "broken wall", "wall", "niches 3", "wall 2"});
        EARTH.put(Theme.CHAPEL, new String[]{"blind arches", "candle wall", "wall", "high window", "wall tomb"});
        EARTH.put(Theme.WAY_IN, new String[]{"wall", "blind arches", "wall 2", "candle wall", "niches 4"});
        EARTH.put(Theme.SKULLS, graves);
        INNER.put(Theme.CHAPEL, new String[]{"blind arches", "candle wall", "wall"});
        for (Theme t : List.of(Theme.STORE, Theme.BONES, Theme.COFFINS, Theme.TABLES, Theme.BOOKS)) {
            EARTH.put(t, new String[]{"wall", "wall 2", "wall", "high window"});
            INNER.put(t, plain);
        }
        for (Theme t : Theme.values()) BRIGHT.put(t, new String[]{"high window", "high window", "high window", "blind arches", "candle wall", "niches 2", "wall", "niches 1"});
        BRIGHT.put(Theme.BURIAL, new String[]{"high window", "wall tomb", "niches 1", "niches 1", "niches 3", "high window", "wall 2"});
        BRIGHT.put(Theme.PASSAGE, new String[]{"high window", "high window", "niches 1", "niches 2", "wall", "wall 2", "broken wall", "niches 4"});
        BRIGHT.put(Theme.FALLEN, new String[]{"broken wall", "high window", "broken wall", "wall 2", "niches 1"});
        BRIGHT.put(Theme.HALL, new String[]{"high window", "high window", "high window", "wall", "blind arches", "niches 4", "wall tomb"});
        for (Theme t : List.of(Theme.STORE, Theme.BONES, Theme.COFFINS, Theme.TABLES, Theme.BOOKS)) BRIGHT.put(t, new String[]{"high window", "wall", "high window", "wall 2"});
    }

    private final Indoors room;
    private final Plan plan;
    /** What each bay of the plan is there for. */
    private Theme[] theme;
    /** The side of a bay an altar stands on, -1: none does. */
    private int[] altar;
    /** Where the vault has come down, and the sky looks in. */
    private boolean[] open;
    /** Which walls are flat, so that something can stand against them: (i * 4 + side) in row k. */
    private final boolean[] flat;
    private final int size;
    private final boolean church;
    private final Customs customs;
    /** What light one meets here most: 0 torches and fires, 1 candles, 2 lanterns. */
    private final int light;
    private int asked;

    Furniture(Indoors room) {
        this.room = room;
        plan = room.plan;
        size = plan.wide;
        church = room.site.style() == Site.Style.CHAPEL;
        customs = church ? CHURCH : room.site.style() == Site.Style.CISTERN ? FLOODED : UNDERGROUND;
        flat = new boolean[size * size * 4];
        double c = next();
        light = c < 0.45 ? 0 : c < 0.82 ? 1 : 2;
    }

    private double next() {
        return room.chance(asked++, 13, 977);
    }

    private int upTo(int n) {
        return (int) (next() * n);
    }

    private <T> T one(T[] of) {
        return of[upTo(of.length)];
    }

    // ------------------------------------------------------------------------------------------------ what each part is for

    /** Once the plan is drawn and its gates are known. */
    void choose() {
        int n = plan.bays.size();
        theme = new Theme[n];
        altar = new int[n];
        open = new boolean[n];
        Arrays.fill(altar, -1);
        List<Theme> deck = new ArrayList<>();
        int spaces = 0;
        for (Bay b : plan.bays) spaces = Math.max(spaces, b.space() + 1);
        for (int s = 0; s < spaces; s++) {
            List<Integer> high = new ArrayList<>(), low = new ArrayList<>();
            for (int i = 0; i < n; i++) if (plan.bays.get(i).space() == s) (room.roles.get(i) == Role.NAVE ? high : low).add(i);
            if (!high.isEmpty()) nave(high);
            if (low.isEmpty()) continue;
            Role is = room.roles.get(low.get(0));
            if (is == Role.PASSAGE) for (int i : low) theme[i] = Theme.PASSAGE;
            else if (is == Role.CHAMBER) chamber(low, deck);
            else aisles(low);
        }
        // where there is no roof any more; and there is no room that no moonlight falls into
        int best = -1;
        double most = -1;
        boolean any = false;
        for (int i = 0; i < n; i++) {
            Bay b = plan.bays.get(i);
            double c = room.chance(b.x(), b.z(), 604), cells = b.w() * b.d();
            open[i] = c < (theme[i] == Theme.FALLEN ? cells == 4 ? 1 : 0.4 : theme[i] == Theme.KING ? 0.6 : cells == 4 ? 0.07 : 0.05);
            any |= open[i] && cells == 4;
            double good = cells * 2 + c + (theme[i] == Theme.KING ? 3 : theme[i] == Theme.CHAPEL ? 1 : 0) - (gate(b) >= 0 ? 6 : 0) - 0.02 * StrictMath.hypot(b.midX(plan), b.midZ(plan));
            if (good > most) {
                most = good;
                best = i;
            }
        }
        if (!any) open[best] = true;
    }

    /** The great bays that hang together: one in the midst of them is the heart of it, and those at the ends look toward it. */
    private void nave(List<Integer> bays) {
        int heart = -1;
        double best = -1e9;
        for (int i : bays) {
            Bay b = plan.bays.get(i);
            double good = 3 * neighbours(b, bays) - 0.25 * StrictMath.hypot(b.midX(plan), b.midZ(plan)) + (gate(b) >= 0 ? -9 : 0);
            if (b.w() * b.d() == 4 && good > best) {
                best = good;
                heart = i;
            }
        }
        Theme all = one(customs.naves);
        Theme[] hearts = bays.size() > 3 ? customs.heart : customs.few;
        boolean altars = all == Theme.CHAPEL || next() < 0.5;
        for (int i : bays) {
            Bay b = plan.bays.get(i);
            int end = altars && neighbours(b, bays) <= 1 ? broadWall(b) : -1;
            if (gate(b) >= 0) theme[i] = Theme.WAY_IN;
            else if (i == heart && gate(b) < 0 && (all != Theme.CHAPEL || end < 0) && next() < 0.85) theme[i] = one(hearts);
            else if (end >= 0) {
                theme[i] = Theme.CHAPEL;
                altar[i] = end;
                altars = all == Theme.CHAPEL && next() < 0.4;
            } else theme[i] = next() < 0.14 ? Theme.FALLEN : all;
        }
    }

    /** How many great bays among these stand open toward this one. */
    private int neighbours(Bay b, List<Integer> among) {
        int n = 0;
        for (int i : among) {
            Bay o = plan.bays.get(i);
            if (o.z() == b.z() && (o.x() + o.w() == b.x() || b.x() + b.w() == o.x()) || o.x() == b.x() && (o.z() + o.d() == b.z() || b.z() + b.d() == o.z())) n++;
        }
        return n;
    }

    /** The side of a bay that has a gate in it, or -1. */
    private int gate(Bay b) {
        for (int k = b.z(); k < b.z() + b.d(); k++) for (int i = b.x(); i < b.x() + b.w(); i++) for (int d = 0; d < 4; d++) if (plan.line(i, k, d) == Line.GATE) return d;
        return -1;
    }

    /** A side of it that is one wall from end to end, or -1. */
    private int broadWall(Bay b) {
        for (int d = 0; d < 4; d++) {
            int i = d == 1 ? b.x() + b.w() - 1 : b.x(), k = d == 0 ? b.z() + b.d() - 1 : b.z();
            if (plan.broad(b, d) && plan.line(i, k, d) == Line.WALL) return d;
        }
        return -1;
    }

    /** The low cells beside a nave, or a forest of columns: what is there changes every few cells. */
    private void aisles(List<Integer> bays) {
        Theme[] some = customs.aisles;
        int salt = upTo(1 << 20);
        for (int i : bays) {
            Bay b = plan.bays.get(i);
            theme[i] = some[(int) (room.chance((b.x() + 1) / 3 + salt, (b.z() + 1) / 3, 650) * some.length)];
        }
    }

    private void chamber(List<Integer> bays, List<Theme> deck) {
        if (deck.isEmpty()) {
            deck.addAll(List.of(customs.chambers));
            for (int i = deck.size() - 1; i > 0; i--) Collections.swap(deck, i, upTo(i + 1));
        }
        Theme t = deck.remove(deck.size() - 1);
        for (int i : bays) {
            Bay b = plan.bays.get(i);
            theme[i] = gate(b) >= 0 && b.w() * b.d() == 4 && bays.size() > 2 ? Theme.WAY_IN : t;
            if (t == Theme.CHAPEL && altar[bays.get(0)] < 0) {
                int end = broadWall(b);
                if (end >= 0 && gate(b) < 0) {
                    altar[i] = end;
                    if (i != bays.get(0)) altar[bays.get(0)] = 9;
                }
            }
        }
        if (altar[bays.get(0)] == 9) altar[bays.get(0)] = -1;
    }

    Theme theme(int i, int k) {
        Bay b = plan.bay(i, k);
        return b == null ? Theme.PASSAGE : theme[plan.bays.indexOf(b)];
    }

    // ------------------------------------------------------------------------------------------------ which pieces it is built of

    String wall(int i, int k, int d, boolean earth) {
        String[] some = (!earth ? INNER : church ? BRIGHT : EARTH).get(theme(i, k));
        String w = some[(int) (room.chance(i * 4 + d, k, 600) * some.length)];
        // (a window needs the open sky behind it)
        if (w.equals("high window") && (d == 0 ? k < size - 1 : d == 2 ? k > 0 : d == 1 ? i < size - 1 : i > 0)) w = "wall";
        flat[(k * size + i) * 4 + d] = w.equals("wall") || w.equals("wall 2");
        return w;
    }

    String broad(Bay b, int d, boolean earth) {
        int n = plan.bays.indexOf(b);
        if (altar[n] == d) return "wide shrine";
        double c = room.chance(b.x() * 4 + d, b.z(), 602);
        if (theme[n] == Theme.BURIAL || theme[n] == Theme.SKULLS) return earth ? "wide niches" : "wide wall";
        return earth && c < 0.4 ? "wide niches" : c < 0.86 ? "wide wall" : "wide shrine";
    }

    String upper(Bay b, int d, boolean two) {
        double c = room.chance(b.x() * 4 + d, b.z(), 603);
        if (!two) return c < 0.4 ? "upper window" : c < 0.7 ? "upper arches" : "upper wall";
        if (altar[plan.bays.indexOf(b)] == d) return "wide upper rose";
        return c < 0.35 ? "wide upper" : c < 0.42 ? "wide upper rose" : "wide upper arches";
    }

    String vault(Bay b) {
        if (open[plan.bays.indexOf(b)]) return "vault open";
        // (not over a gate: in catacombs that is a low ceiling of boards)
        return b.w() * b.d() == 1 && gate(b) < 0 && room.chance(b.x(), b.z(), 606) < 0.35 ? "vault plain" : "vault";
    }

    String floor(int i, int k) {
        double c = room.chance(i, k, 605);
        Theme t = theme(i, k);
        double graves = switch (t) {
            case KING, WELL, SKULLS, CHAPEL, WAY_IN -> 0.05;
            case BURIAL, HALL, PASSAGE, BONES -> 0.34;
            default -> 0.22;
        };
        if (c < graves) return "floor grave";
        double broken = t == Theme.FALLEN ? 0.4 : 0.08;
        return c < graves + broken ? "floor broken" : c < graves + broken + 0.06 && t != Theme.KING ? "floor drain" : "floor";
    }

    // ------------------------------------------------------------------------------------------------ putting things there

    /** That thing there, if there is room for it and one still gets by. */
    private boolean put(String piece, double x, double z, double yaw) {
        return put(piece, x, z, yaw, 0);
    }

    private boolean put(String piece, double x, double z, double yaw, double margin) {
        Layout.Copy c = new Layout.Copy(piece, x, 0, z, yaw, 1, false, next());
        if (!room.free.fits(c, margin) || !room.free.spares(c)) return false;
        room.put(c);
        room.free.put(c);
        lit(c);
        return true;
    }

    /** What is in nobody's way: it hangs, or lies flat. (No two at the same place: a bay that is dark in two corners has its hoop already.) */
    private void hang(String piece, double x, double z, double yaw) {
        Layout.Copy c = new Layout.Copy(piece, x, 0, z, yaw, 1, false, next());
        if (piece.equals("hoop") && !hoops.add(x + " " + z)) return;
        room.put(c);
        lit(c);
    }

    /** Beside the middle of something: {@code side} metres to the right of who looks along {@code yaw}, {@code on} metres ahead. */
    private boolean by(String piece, double x, double z, double yaw, double side, double on, double turn) {
        double s = StrictMath.sin(yaw), c = StrictMath.cos(yaw);
        return put(piece, x + s * on - c * side, z + c * on + s * side, yaw + turn);
    }

    private static double quarter(int d) {
        return Math.floorMod(d, 4) * (Math.PI / 2);
    }

    /** Against the wall on side {@code d} of cell (i, k), {@code along} metres from its middle. */
    private boolean lean(String piece, int i, int k, int d, double along) {
        double in = Plan.HALF - Plan.BAND, x = plan.x(i) + Plan.DX[d] * in + Plan.DZ[d] * along, z = plan.z(k) + Plan.DZ[d] * in + Plan.DX[d] * along;
        if (Masonry.get(piece).feet().isEmpty()) {
            hang(piece, x, z, quarter(d + 2));
            return true;
        }
        return put(piece, x, z, quarter(d + 2));
    }

    /** A flat wall of this bay that nothing stands against yet: (cell, cell, side), or null. */
    private int[] wall(Bay b) {
        List<int[]> all = new ArrayList<>();
        for (int k = b.z(); k < b.z() + b.d(); k++) for (int i = b.x(); i < b.x() + b.w(); i++) for (int d = 0; d < 4; d++) if (plan.line(i, k, d) == Line.WALL && flat[(k * size + i) * 4 + d]) all.add(new int[]{i, k, d});
        if (all.isEmpty()) return null;
        int[] w = all.get(upTo(all.size()));
        flat[(w[1] * size + w[0]) * 4 + w[2]] = false;
        return w;
    }

    /** Lean this against some wall of the bay. */
    private boolean lean(String piece, Bay b) {
        for (int tries = 0; tries < 3; tries++) {
            int[] w = wall(b);
            if (w == null) return false;
            if (lean(piece, w[0], w[1], w[2], 0)) return true;
        }
        return false;
    }

    /** Somewhere in this bay, against a wall if it can be: what stands about in a corner. */
    private boolean about(String piece, Bay b) {
        double hx = b.w() * Plan.HALF - 0.45, hz = b.d() * Plan.HALF - 0.45;
        for (int tries = 0; tries < 14; tries++) {
            double x = (2 * next() - 1) * hx, z = (2 * next() - 1) * hz;
            if (tries < 9) {
                // (close to an edge of it)
                if (next() < 0.5) x = Math.signum(x) * (hx - 0.55 - 0.3 * next());
                else z = Math.signum(z) * (hz - 0.55 - 0.3 * next());
            }
            double yaw = quarter(upTo(4)) + (next() - 0.5) * 0.5;
            if (put(piece, b.midX(plan) + x, b.midZ(plan) + z, yaw, 0.15)) return true;
        }
        return false;
    }

    /** By one of the four columns at the corners of this bay. */
    private boolean corner(String piece, Bay b, double in) {
        int c = upTo(4);
        for (int t = 0; t < 4; t++, c++) {
            double sx = c % 2 == 0 ? -1 : 1, sz = c / 2 % 2 == 0 ? -1 : 1, x = b.midX(plan) + sx * (b.w() * Plan.HALF - in), z = b.midZ(plan) + sz * (b.d() * Plan.HALF - in);
            if (put(piece, x, z, StrictMath.atan2(-sx, -sz))) return true;
        }
        return false;
    }

    /** Once it is built, and there is a map of what is free. */
    void put() {
        for (Layout.Copy c : List.copyOf(room.copies)) lit(c);
        // first what has its place, then what just stands about
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < theme.length; i++) furnish(plan.bays.get(i), theme[i], i, pass);
        lights();
        litter();
        if (room.site.foul()) mire();
    }

    private void furnish(Bay b, Theme t, int number, int pass) {
        if (room.wet(b)) {
            drowned(b, t, pass);
            return;
        }
        boolean high = b.w() * b.d() == 4;
        double x = b.midX(plan), z = b.midZ(plan);
        int gate = gate(b);
        // which way it lies: toward the altar, or away from a gate, or along the bays it is in a row with
        double yaw = quarter(altar[number] >= 0 ? altar[number] : gate >= 0 ? gate + 2 : axis(b));
        if (pass == 1) {
            loose(b, t);
            return;
        }
        switch (t) {
            case KING -> {
                put(next() < 0.6 ? "king's tomb" : "canopy tomb", x, z, yaw);
                String by = new String[]{"brazier", "candle stand", "guardian", "bone post"}[light == 0 && next() < 0.5 ? 0 : upTo(4)];
                for (int c = 0; c < 4; c++) by(by, x, z, yaw, c % 2 == 0 ? -2.95 : 2.95, c / 2 == 0 ? -2.95 : 2.95, by.equals("guardian") ? (c / 2 == 0 ? 0 : Math.PI) : 0);
            }
            case CHAPEL -> chapel(b, altar[number], high);
            case WAY_IN -> {
                if (high) {
                    String by = light == 1 ? "candle stand" : "brazier";
                    if (light != 2 || next() < 0.4) for (int s = -1; s < 2; s += 2) by(by, x, z, yaw, s * 2.35, -2.75, 0);
                    hang("hoop", x, z, 0);
                    if (next() < 0.5) for (int s = -1; s < 2; s += 2) by(next() < 0.5 ? "guardian" : "great urn", x, z, yaw, s * 2.9, 2.9, s > 0 ? -Math.PI / 2 : Math.PI / 2);
                }
            }
            case GUARDS -> {
                String who = next() < 0.55 ? "guardian" : "mourner";
                if (high) {
                    for (int s = -1; s < 2; s += 2) for (int e = -1; e < 2; e += 2) by(next() < 0.12 ? "guardian fallen" : who, x, z, yaw, s * 2.75, e * 2.0, s > 0 ? -Math.PI / 2 : Math.PI / 2);
                    if (next() < 0.6) hang("hoop", x, z, 0);
                    else put("brazier", x, z, 0);
                } else {
                    put(who, x, z, yaw);
                }
            }
            case BURIAL -> {
                if (high) {
                    int many = 1 + upTo(2);
                    for (int s = -1; s < 2; s += 2) for (int e = 0; e < many; e++) by(tomb(), x, z, yaw, s * 1.75, many == 1 ? 0 : e == 0 ? -1.75 : 1.75, next() < 0.5 ? 0 : Math.PI);
                    if (next() < 0.7) hang("hoop", x, z, 0);
                } else if (b.wide()) {
                    for (int e = -1; e < 2; e += 2) by(tomb(), x, z, yaw, 0, e * 2.1, next() < 0.5 ? 0 : Math.PI);
                } else if (next() < 0.6) {
                    put(next() < 0.8 ? tomb() : "bier", x, z, yaw);
                }
            }
            case FALLEN -> {
                put(high || next() < 0.4 ? "rubble 3" : "rubble 2", x + (next() - 0.5) * 1.2, z + (next() - 0.5) * 1.2, next() * 6);
                if (high) {
                    about("ribs", b);
                    about(next() < 0.5 ? "drums" : "stump", b);
                    if (next() < 0.5) about("ribs", b);
                }
            }
            case SKULLS -> {
                put("skulls", x, z, yaw);
                if (high) for (int c = 0; c < 4; c++) by("bone post", x, z, yaw, c % 2 == 0 ? -2.8 : 2.8, c / 2 == 0 ? -2.8 : 2.8, 0);
            }
            case WELL -> {
                put("well", x, z, yaw);
                if (high) {
                    hang(next() < 0.5 ? "hoop" : "chains", x, z, 0);
                    for (int s = -1; s < 2; s += 2) if (next() < 0.6) by("bench", x, z, yaw, s * 2.2, 0, s > 0 ? Math.PI / 2 : -Math.PI / 2);
                }
            }
            case COFFINS -> {
                put(next() < 0.6 ? "trestle" : "coffins", x, z, yaw + (next() - 0.5) * 0.3);
                lean("coffins standing", b);
                if (high) {
                    about("coffins", b);
                    about("coffins low", b);
                    hang("hoop", x, z, 0);
                }
            }
            case TABLES -> {
                if (high) for (int s = -1; s < 2; s += 2) by("table", x, z, yaw, s * 1.6, 0, 0);
                else put("table", x, z, yaw);
                lean("shelf", b);
                if (high) lean("shelf", b);
                hang(high ? "hoop" : "low lantern", x, z, 0);
            }
            case BOOKS -> {
                for (int i = 0; i < (high ? 4 : 2); i++) lean("shelf", b);
                put("lectern", x, z, yaw);
                if (high) {
                    hang("hoop", x, z, 0);
                    by("table", x, z, yaw, 0, 2.2, Math.PI / 2);
                }
            }
            case BONES -> {
                for (int i = 0; i < (high ? 3 : 2); i++) lean("bone wall", b);
                if (high) put("skulls", x, z, yaw);
                else if (next() < 0.35) corner("bone post", b, 0.95);
            }
            case URNS -> {
                if (high) {
                    for (int c = 0; c < 4; c++) by("great urn", x, z, yaw, c % 2 == 0 ? -1.9 : 1.9, c / 2 == 0 ? -1.9 : 1.9, 0);
                } else {
                    corner(next() < 0.5 ? "great urn" : "urns 1", b, 0.95);
                    corner("urns 3", b, 0.95);
                }
            }
            case STORE -> {
                about(next() < 0.5 ? "crates" : "barrels", b);
                if (high) {
                    about("cart", b);
                    about("crates", b);
                    about("barrels", b);
                    hang("hoop", x, z, 0);
                }
            }
            default -> {
                if (high && next() < 0.75) hang("hoop", x, z, 0);
            }
        }
    }

    /** What there is that floats, and has not been put anywhere yet. */
    private final List<String> floats = new ArrayList<>(List.of("raft", "boat", "boat sunk"));

    /** How far below the floor the water stands, and what floats in it lies. */
    private static final double WATER = -0.12;

    /** That thing in the water, its foot at {@code y}, if there is room for it and one still gets by. */
    private boolean sink(String piece, double x, double z, double yaw, double y) {
        Layout.Copy c = new Layout.Copy(piece, x, y, z, yaw, 1, false, next());
        if (!room.free.fits(c, 0.1) || !room.free.spares(c)) return false;
        room.put(c);
        room.free.put(c);
        lit(c);
        return true;
    }

    /** ... beside the middle of something, as {@link #by} does. */
    private boolean sinkBy(String piece, double x, double z, double yaw, double side, double on, double turn, double y) {
        double s = StrictMath.sin(yaw), c = StrictMath.cos(yaw);
        return sink(piece, x + s * on - c * side, z + c * on + s * side, yaw + turn, y);
    }

    /** What is in the water of a bay that lies under it: tombs that stand in it, watchers, coffins that have floated up, a boat; and an island for a king. */
    private void drowned(Bay b, Theme t, int pass) {
        boolean high = b.w() * b.d() == 4;
        double x = b.midX(plan), z = b.midZ(plan), yaw = quarter(axis(b)), low = room.low;
        if (pass == 1) {
            if (next() < (high ? 0.45 : 0.16)) sink(next() < 0.6 ? "coffin" : next() < 0.5 ? "coffin broken" : "coffin open", x + (next() - 0.5) * (b.w() * Plan.SPAN - 3), z + (next() - 0.5) * (b.d() * Plan.SPAN - 3), next() * 6, WATER - 0.20);
            else if (next() < 0.25) sink(next() < 0.5 ? "drums" : "stump", x + (next() - 0.5) * (b.w() * Plan.SPAN - 2), z + (next() - 0.5) * (b.d() * Plan.SPAN - 2), next() * 6, low);
            return;
        }
        switch (t) {
            case KING, CHAPEL, SKULLS -> {
                if (!high) {
                    sink("sarcophagus candles", x, z, yaw, low);
                    return;
                }
                room.put(new Layout.Copy(room.style + " island", x, 0, z, yaw, 1, false, next()));
                room.free.flood(x - 2.05, z - 2.05, x + 2.05, z + 2.05, false);
                for (int c = 0; c < 4; c++) room.free.keep(x + (c % 2 == 0 ? -1.88 : 1.88), z + (c / 2 == 0 ? -1.88 : 1.88), x + (c % 2 == 0 ? -1.88 : 1.88), z + (c / 2 == 0 ? -1.88 : 1.88), 0.25);
                put(t == Theme.SKULLS ? "skulls" : next() < 0.7 ? "king's tomb" : "sarcophagus candles", x, z, yaw);
                for (int s = -1; s < 2; s += 2) if (next() < 0.8) hang(next() < 0.5 ? "candles 1" : "candles 3", x + s * 1.45, z + (next() - 0.5) * 2.2, next() * 6);
            }
            case GUARDS -> {
                String who = next() < 0.5 ? "guardian" : "mourner";
                if (high) for (int s = -1; s < 2; s += 2) for (int e = -1; e < 2; e += 2) sinkBy(next() < 0.2 ? "guardian fallen" : who, x, z, yaw, s * 2.6, e * 1.9, s > 0 ? -Math.PI / 2 : Math.PI / 2, low);
                else sink(who, x, z, yaw, low);
            }
            case BURIAL -> {
                if (high) {
                    int many = 1 + upTo(2);
                    for (int s = -1; s < 2; s += 2) for (int e = 0; e < many; e++) sinkBy(tomb(), x, z, yaw, s * 1.75, many == 1 ? 0 : e == 0 ? -1.75 : 1.75, next() < 0.5 ? 0 : Math.PI, low);
                } else if (b.wide()) {
                    for (int e = -1; e < 2; e += 2) sinkBy(tomb(), x, z, yaw, 0, e * 1.9, next() < 0.5 ? 0 : Math.PI, low);
                } else if (next() < 0.5) {
                    sink(tomb(), x, z, yaw, low);
                }
            }
            case FALLEN -> {
                sink(high ? "rubble 3" : "rubble 2", x + (next() - 0.5) * 1.2, z + (next() - 0.5) * 1.2, next() * 6, low);
                if (high) for (int s = -1; s < 2; s += 2) sinkBy(next() < 0.5 ? "drums" : "stump", x, z, yaw, s * 2.4, (next() - 0.5) * 3, next() * 6, low);
            }
            case URNS -> {
                if (high) for (int c = 0; c < 4; c++) sinkBy("great urn", x, z, yaw, c % 2 == 0 ? -1.9 : 1.9, c / 2 == 0 ? -1.9 : 1.9, 0, low);
                else if (next() < 0.5) sink("great urn", x + next() - 0.5, z + next() - 0.5, 0, low);
            }
            default -> {
                // a boat that somebody has left, or a raft that was to take one of the dead away: one of each is enough
                String what = high && !floats.isEmpty() && next() < 0.7 ? floats.remove(upTo(floats.size())) : "";
                if (!what.isEmpty()) sink(what, x + (next() - 0.5) * 1.6, z + (next() - 0.5) * 1.6, yaw + (next() - 0.5) * 0.8, WATER - 0.02);
                else if (high && next() < 0.5) for (int s = -1; s < 2; s += 2) sinkBy(next() < 0.5 ? "drums" : next() < 0.5 ? "stump" : "great urn", x, z, yaw, s * 2.2, (next() - 0.5) * 4, next() * 6, low);
            }
        }
        if (b.wide() && next() < 0.55) hang("hoop", x, z, 0);
    }

    private String tomb() {
        double c = next();
        return c < 0.34 ? "sarcophagus 1" : c < 0.52 ? "sarcophagus 2" : c < 0.72 ? "sarcophagus 3" : "sarcophagus candles";
    }

    /** Which way the bay lies: 0 along z, 1 along x. */
    private int axis(Bay b) {
        if (b.w() != b.d()) return b.w() > b.d() ? 1 : 0;
        int across = 0, along = 0;
        for (int s = -1; s < 2; s += 2) {
            Bay o = plan.bay(s < 0 ? b.x() - 1 : b.x() + b.w(), b.z()), q = plan.bay(b.x(), s < 0 ? b.z() - 1 : b.z() + b.d());
            if (o != null && o.space() == b.space()) across++;
            if (q != null && q.space() == b.space()) along++;
        }
        return across > along ? 1 : 0;
    }

    /** An altar at the wall on side {@code d}, benches before it, and who watches over it; without such a wall: a place for candles. */
    private void chapel(Bay b, int d, boolean high) {
        double x = b.midX(plan), z = b.midZ(plan);
        if (d < 0) {
            if (high) hang("hoop", x, z, 0);
            for (int e = -2; e < 3; e++) for (int s = -1; s < 2; s += 2) if (next() < (high ? 0.8 : 0.25)) by(next() < 0.8 ? "bench" : "bench broken", x, z, quarter(axis(b)), s * 1.55, e * 1.3, Math.PI + (next() - 0.5) * 0.12);
            return;
        }
        double on = (d % 2 == 0 ? b.d() : b.w()) * Plan.HALF, yaw = quarter(d);
        // (a chapel's altar stands against the wall, under the window there)
        if (!church) by(next() < 0.8 ? "altar" : "altar bare", x, z, yaw, 0, on - 1.75, Math.PI);
        for (int s = -1; s < 2; s += 2) by(high ? "mourner" : "candle stand", x, z, yaw, s * 2.85, on - 1.2, Math.PI + s * 0.5);
        by("lectern", x, z, yaw, -1.7, on - 3.4, Math.PI);
        if (high) {
            for (int e = 0; e < 3; e++) for (int s = -1; s < 2; s += 2) if (next() < 0.85) by(next() < 0.85 ? "bench" : "bench broken", x, z, yaw, s * 1.55, on - 4.9 - e * 1.25, (next() - 0.5) * 0.10);
            hang("hoop", x, z, 0);
        }
    }

    /** The small things that go with it. */
    private void loose(Bay b, Theme t) {
        boolean high = b.w() * b.d() == 4;
        int more = high ? 2 : 1;
        String[] some = switch (t) {
            case STORE -> new String[]{"crate", "barrel", "crates", "barrels", "planks", "cart", "coffin"};
            case COFFINS -> new String[]{"planks", "coffin", "coffin open", "coffins low", "crate"};
            case BURIAL, HALL, PASSAGE -> new String[]{"urns 1", "urns 2", "coffin", "coffin broken", "rubble 2", "candles 1", "urns 3", ""};
            case FALLEN -> new String[]{"rubble 2", "drums", "stump", "coffin broken", "rubble 2"};
            case BONES, SKULLS -> new String[]{"urns 1", "coffin broken", "coffin open", ""};
            case TABLES -> new String[]{"urns 1", "urns 3", "barrel", "crate"};
            case BOOKS -> new String[]{"candle stand", "crate", "bench", ""};
            case URNS -> new String[]{"urns 1", "urns 2", "urns 3", "great urn"};
            case GUARDS, WAY_IN -> new String[]{"urns 1", "stump", "", "", "candles 1"};
            default -> new String[]{"urns 2", "", "candles 2", ""};
        };
        for (int i = 0; i < more; i++) {
            String s = one(some);
            if (s.isEmpty()) continue;
            if (Masonry.get(s).feet().isEmpty()) candle(s, b);
            else about(s, b);
        }
        if (t == Theme.COFFINS || t == Theme.STORE) lean(next() < 0.5 ? "planks leaning" : "spades", b);
        if (t == Theme.STORE && next() < 0.3) lean("ladder", b);
        if (t == Theme.HALL && high && next() < 0.12) hang("cage", b.midX(plan) + 1.9, b.midZ(plan) - 1.7, next() * 6);
    }

    /** Candles on the floor, at the foot of a column. */
    private boolean candle(String piece, Bay b) {
        int c = upTo(4);
        for (int t = 0; t < 4; t++, c++) {
            double x = b.midX(plan) + (c % 2 == 0 ? -1 : 1) * (b.w() * Plan.HALF - 0.72), z = b.midZ(plan) + (c / 2 % 2 == 0 ? -1 : 1) * (b.d() * Plan.HALF - 0.72);
            if (!room.free.free(x, z, 0.3) || !room.free.dry(x, z, 0.3)) continue;
            hang(piece, x, z, next() * 6);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------ light

    private final List<double[]> lamps = new ArrayList<>();
    /** Where a hoop with candles hangs from a high vault. */
    private final java.util.Set<String> hoops = new java.util.HashSet<>();

    private void lit(Layout.Copy c) {
        double[] r = c.rows();
        for (double[] l : Masonry.get(c.piece()).spots("lamps")) lamps.add(new double[]{r[0] * l[0] + r[2] * l[2] + r[3], l[1], r[8] * l[0] + r[10] * l[2] + r[11], l[4]});
    }

    /** How much light comes to the middle of cell (i, k), counted roughly. */
    private double lightAt(int i, int k) {
        double x = plan.x(i), z = plan.z(k), sum = 0;
        for (double[] l : lamps) {
            double d2 = (l[0] - x) * (l[0] - x) + (l[2] - z) * (l[2] - z);
            if (d2 < 110 && sees(x, z, l[0], l[2])) sum += l[3] / (d2 + 3);
        }
        return sum;
    }

    /** Whether there is no wall between here and there. */
    private boolean sees(double x0, double z0, double x1, double z1) {
        int n = (int) Math.ceil(StrictMath.hypot(x1 - x0, z1 - z0) / 0.4), i = cell(x0 - plan.x0), k = cell(z0 - plan.z0);
        for (int s = 1; s <= n; s++) {
            int u = cell(x0 + (x1 - x0) * s / n - plan.x0), v = cell(z0 + (z1 - z0) * s / n - plan.z0);
            if (u == i && v == k) continue;
            if (!plan.inside(u, v) || plan.bay(u, v) == null) return s == n;
            boolean open = false;
            // (round a corner by either way)
            for (int way = 0; way < 2 && !open; way++) {
                int a = way == 0 ? u : i, b = way == 0 ? k : v;
                if (!plan.inside(a, b) || plan.bay(a, b) == null) continue;
                open = passes(i, k, a, b) && passes(a, b, u, v);
            }
            if (!open) return false;
            i = u;
            k = v;
        }
        return true;
    }

    private boolean passes(int i, int k, int u, int v) {
        if (i == u && k == v) return true;
        for (int d = 0; d < 4; d++) if (i + Plan.DX[d] == u && k + Plan.DZ[d] == v) return plan.line(i, k, d) == Line.NONE || plan.line(i, k, d).arch();
        return false;
    }

    private static int cell(double v) {
        return (int) Math.floor(v / Plan.SPAN);
    }

    /** One lamp after the other where it is darkest, until one sees everywhere what comes, and best at the doors; but some corners stay darker than others. */
    private void lights() {
        int most = size == 4 ? 40 : 150;
        boolean[] given = new boolean[size * size];
        for (int n = 0; n < 130 && lamps.size() < most; n++) {
            int best = -1;
            double least = 1;
            for (int k = 0; k < size; k++) {
                for (int i = 0; i < size; i++) {
                    Bay b = plan.bay(i, k);
                    if (b == null || given[k * size + i]) continue;
                    double l = lightAt(i, k) / ((gate(b) >= 0 || room.wet(i, k) ? 11.0 : 7.5) + 3.5 * room.chance(i, k, 660));
                    if (l < least) {
                        least = l;
                        best = k * size + i;
                    }
                }
            }
            if (best < 0) break;
            given[best] = true;
            lamp(best % size, best / size);
        }
    }

    private void lamp(int i, int k) {
        Bay b = plan.bay(i, k);
        boolean high = b.w() * b.d() == 4;
        String wall = light == 2 ? "wall lantern" : "torch", low = light == 0 ? "low hoop" : light == 1 ? "low hoop" : "low lantern";
        double c = next();
        // on a wall, if there is a flat one here
        for (int d = 0; d < 4 && (c < 0.7 || light != 1); d++) {
            int e = (d + (int) (c * 40)) % 4;
            if (plan.line(i, k, e) == Line.WALL && flat[(k * size + i) * 4 + e]) {
                lean(wall, i, k, e, 0);
                flat[(k * size + i) * 4 + e] = false;
                return;
            }
        }
        if (light == 1 && c > 0.45 || c > 0.8) {
            Bay cell = new Bay(i, k, 1, 1, b.space());
            if (c > 0.72 ? corner("candle stand", cell, 0.85) : candle(c > 0.6 ? "candles 3" : "candles 1", cell)) return;
        }
        if (light == 0 && c > 0.5 && corner("brazier", new Bay(i, k, 1, 1, b.space()), 0.95)) return;
        if (!b.wide()) hang(low, plan.x(i), plan.z(k), next() * 3);
        else if (high || room.wet(i, k)) hang("hoop", b.midX(plan), b.midZ(plan), 0);
        else corner("candle stand", b, 0.85);
    }

    // ------------------------------------------------------------------------------------------------ what lies about

    /** In foul rooms there is mud on the floor that slows down whoever walks through it: in the midst of a high bay, or a few low cells of it together. */
    private void mire() {
        for (Bay b : plan.bays) {
            double x = b.midX(plan), z = b.midZ(plan), c = room.chance(b.x(), b.z(), 680);
            if (b.w() * b.d() == 4) {
                if (c < 0.42 && dry(b) && !buried(x, z, 4.4)) hang("mud great", x, z, c * 60);
                continue;
            }
            for (int k = b.z(); k < b.z() + b.d(); k++) {
                for (int i = b.x(); i < b.x() + b.w(); i++) {
                    if (room.wet(i, k) || room.chance((i + 1) / 2, (k + 1) / 2, 681) > 0.46 || buried(plan.x(i), plan.z(k), 1)) continue;
                    double e = room.chance(i, k, 682);
                    hang("mud " + (1 + (int) (e * 3)), plan.x(i), plan.z(k), e * 60);
                }
            }
        }
    }

    private boolean dry(Bay b) {
        for (int k = b.z(); k < b.z() + b.d(); k++) for (int i = b.x(); i < b.x() + b.w(); i++) if (room.wet(i, k)) return false;
        return true;
    }

    /** Whether one of the dead lies in the floor there, who is to come up out of it. */
    private boolean buried(double x, double z, double far) {
        for (double[] g : room.graves) if (Math.max(Math.abs(g[0] - x), Math.abs(g[2] - z)) < far) return true;
        return false;
    }

    private void litter() {
        for (int k = 0; k < size; k++) {
            for (int i = 0; i < size; i++) {
                Bay b = plan.bay(i, k);
                if (b == null) continue;
                double c = room.chance(i, k, 670), x = plan.x(i) + (room.chance(i, k, 671) - 0.5) * 2.6, z = plan.z(k) + (room.chance(i, k, 672) - 0.5) * 2.6;
                String what = c < 0.10 ? "bones 1" : c < 0.18 ? "bones 2" : c < 0.24 ? "bones 3" : c < 0.44 ? "rubble 1" : "";
                if (!what.isEmpty() && room.free.free(x, z, 0.5) && room.free.dry(x, z, 0.4)) hang(what, x, z, c * 60);
                for (int d = 0; d < 4; d++) {
                    if (plan.line(i, k, d) != Line.WALL || !flat[(k * size + i) * 4 + d]) continue;
                    double w = room.chance(i * 4 + d, k, 673);
                    if (w < 0.14) lean("wall roots", i, k, d, 0);
                    else if (w < 0.30) lean(w < 0.22 ? "banner 1" : "banner 2", i, k, d, 0);
                }
            }
        }
    }
}
