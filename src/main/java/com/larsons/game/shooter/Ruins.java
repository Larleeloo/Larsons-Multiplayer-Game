package com.larsons.game.shooter;

import com.larsons.game.shooter.Places.Frame;
import com.larsons.game.shooter.Places.Idea;

import java.util.List;

/**
 * The places of a room under the sky that was something else before anybody was buried there: an abbey without a roof, the walls of a castle that one
 * can still go along, a temple older than both, what is left of a king of stone; and between those a stair that leads nowhere, an
 * arch, a window with nothing behind it. {@link Places} finds the room for them.
 */
final class Ruins {

    private static final double H = Places.H, QUARTER = Places.QUARTER, SPAN = Plan.SPAN;
    /** Half of how thick a wall of the abbey is; half of how thick one of the castle is, and how high one walks on that. */
    private static final double THICK = 0.42, RAMPART = 1.30, WALK = 3.36;

    private final Outdoors o;
    private final Land land;

    Ruins(Outdoors o) {
        this.o = o;
        land = o.land;
    }

    List<Idea> large() {
        return List.of(new Idea(-12.9, -13, 12.9, 15.4, this::abbey), new Idea(-16.2, -16.2, 16.2, 17, this::castle), new Idea(-11.2, -15.4, 11.2, 15.6, this::temple),
                new Idea(-12.8, -11.5, 12.8, 12.4, this::king), new Idea(-12.6, -12.6, 11.2, 10.4, this::keep));
    }

    List<Idea> small() {
        return List.of(new Idea(-4.6, -5.8, 4.6, 5, this::nowhere), new Idea(-6.8, -4.6, 6.8, 4.6, this::arch), new Idea(-6.6, -4.4, 6.6, 4.6, this::window),
                new Idea(-7.6, -4.2, 7.6, 4.6, this::columns), new Idea(-4.8, -4.8, 4.8, 4.8, this::relic), new Idea(-8.2, -5, 8.2, 5, this::gateway),
                new Idea(-5, -5, 5, 5, this::heap));
    }

    private boolean luck(double of) {
        return o.next() < of;
    }

    private double any() {
        return o.next() * 6.283;
    }

    // ---- the abbey

    /** How much of it has fallen where: 0 nothing, 1 all of it. */
    private interface Fall {
        double at(double u, double w);
    }

    /** It has fallen from one side: somewhere it is nearly whole, and across from there hardly a stone lies on another. */
    private Fall fall(Frame f, double wide, double deep) {
        double from = any(), du = StrictMath.sin(from), dw = StrictMath.cos(from);
        int which = 120 + f.number % 60;
        return (u, w) -> 0.47 + 0.36 * (du * u / wide + dw * w / deep) + 0.60 * (o.noise(f.x(u, w), f.z(u, w), 5.5, which) - 0.5);
    }

    /** One bay of its outer wall, {@code gone} so far. {@code before}: how much of the next one is gone, on the side the wall looks from right to left. */
    private void bay(Frame f, double gone, double before, double after, double u, double w, double yaw) {
        // (both faces are the same, so it can be turned about; what comes down steps down away from its better neighbour)
        double turn = before <= after ? yaw : yaw + Math.PI;
        String piece = gone < 0.30 ? "abbey window" : gone < 0.40 ? "abbey wall" : gone < 0.58 ? "abbey window open" : gone < 0.78 ? "abbey wall broken" : gone < 0.92 ? "abbey wall low" : null;
        if (piece != null) f.put(piece, u, w, turn, 1, f.y);
        else if (luck(0.7)) f.put(luck(0.5) ? "stone heap 2" : "fallen wall " + (1 + o.upTo(2)), u, w, any(), 1);
        if (gone < 0.78) {
            for (int s = -1; s <= 1; s += 2) {
                if (!luck(0.42)) continue;
                double t = s < 0 ? yaw + Math.PI : yaw, off = THICK + 0.02;
                boolean climbs = gone >= 0.58 || luck(0.6);
                f.put(climbs ? "ivy 1" : "ivy 2", u + off * StrictMath.sin(t), w + off * StrictMath.cos(t), t, climbs ? 1.0 + 0.4 * o.next() : 0.9 + 0.2 * o.next(), f.y + (climbs ? 0 : 0.3));
            }
        }
    }

    private void pier(Frame f, double gone, double u, double w, double yaw) {
        f.put(gone < 0.58 ? "abbey pier" : gone < 0.84 ? "abbey pier broken" : "abbey pier low", u, w, yaw, 1, f.y);
    }

    /** A nave between two rows of columns, an aisle on either side of it, no roof over any of it. Its front still stands, and its choir. */
    void abbey(Frame f) {
        int n = 5, door = 1 + o.upTo(n - 2);
        double end = n * H, y = f.y;
        Fall fall = fall(f, 5 * H, end);
        f.put("abbey front", 0, end, 0, 1, y);
        f.put("abbey choir", 0, -end, Math.PI, 1, y);
        for (int s = -1; s <= 1; s += 2) {
            double[] gone = new double[n + 2];
            for (int j = 0; j < n; j++) gone[j + 1] = s > 0 && j == door ? 2 : fall.at(s * 4 * H, (2 * j + 1 - n) * H);
            double fore = fall.at(s * 3 * H, end) + 0.05, back = fall.at(s * 3 * H, -end) + 0.05;
            gone[0] = back;
            gone[n + 1] = fore;
            for (int j = 1; j <= n; j++) {
                double w = (2 * j - 1 - n) * H;
                // (seen from outside, the bay behind it lies to its right on this side, to its left on the other)
                if (gone[j] < 2) bay(f, gone[j], s > 0 ? gone[j + 1] : gone[j - 1], s > 0 ? gone[j - 1] : gone[j + 1], s * 4 * H, w, s * QUARTER);
            }
            for (int j = 0; j <= n; j++) pier(f, Math.min(gone[j], gone[j + 1]), s * 4 * H, (2 * j - n) * H, s * QUARTER);
            bay(f, fore, s > 0 ? 0 : gone[n], s > 0 ? gone[n] : 0, s * 3 * H, end, 0);
            bay(f, back, s > 0 ? 0 : gone[1], s > 0 ? gone[1] : 0, s * 3 * H, -end, 0);
            // the row of columns, and the arches from one to the next
            boolean[] bears = new boolean[n + 1], whole = new boolean[n];
            double[] over = new double[n];
            for (int j = 0; j < n; j++) {
                over[j] = fall.at(s * 2 * H, (2 * j + 1 - n) * H);
                whole[j] = over[j] < 0.52;
                if (whole[j]) bears[j] = bears[j + 1] = true;
            }
            for (int j = 0; j < n; j++) {
                double w = (2 * j + 1 - n) * H;
                if (whole[j]) f.put("abbey arch", s * 2 * H, w, QUARTER, 1, y);
                else if (over[j] < 0.72) {
                    boolean ahead = j == n - 1 || j > 0 && !whole[j - 1] && (whole[j + 1] || luck(0.5));
                    f.put("abbey arch broken", s * 2 * H, w, ahead ? QUARTER : -QUARTER, 1, y);
                    bears[ahead ? j + 1 : j] = true;
                }
            }
            for (int j = 1; j < n; j++) {
                double g = Math.min(over[j - 1], over[j]);
                f.put(bears[j] || g < 0.60 ? "abbey column" : g < 0.80 ? "abbey column broken" : "abbey column low", s * 2 * H, (2 * j - n) * H, 0, 1, y);
            }
        }
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < 4; i++) {
                int u = 2 * i - 4, w = 2 * j - n;
                boolean nave = i == 1 || i == 2;
                double g = fall.at((u + 1) * H, (w + 1) * H);
                if (luck(nave ? 0.95 - 0.35 * g : 0.75 - 0.6 * g)) f.paving(u, w, u + 2, w + 2, y);
                if (nave && (j == 0 || j == n - 1)) continue;
                double what = o.next() + 0.9 * (g - 0.6), x = (u + 1) * H + 0.8 * (o.next() - 0.5), z = (w + 1) * H + 0.8 * (o.next() - 0.5);
                if (!nave && what > 0.72) f.put(luck(0.45) ? "stone heap 1" : luck(0.5) ? "fallen wall 1" : "fallen wall 2", x, z, any(), 0.9);
                else if (!nave && what > 0.62) f.put(luck(0.5) ? "dead tree " + (1 + o.upTo(4)) : "drums", x, z, any(), 0.85);
                else if (!nave && what < 0.12) f.put(new String[]{"sarcophagus 1", "chest tomb", "table tomb", "sarcophagus 2"}[o.upTo(4)], x, z, 0, 1);
                else if (nave && what > 0.80) f.put(luck(0.5) ? "stone heap 2" : "drums", x, z, any(), 0.8);
                else if (nave && what > 0.55) f.put("ledger stone", (i == 1 ? -1 : 1) * 1.5, z, 0, 1);
                else if (nave && what > 0.30) f.put(luck(0.4) ? "bench" : "bench broken", (i == 1 ? -1 : 1) * 2.0, z, Math.PI + 0.3 * (o.next() - 0.5), 1);
            }
        }
        f.put(luck(0.7) ? "altar" : "king's tomb", 0, -end + 2.7, 0, 1);
        for (int s = -1; s <= 1; s += 2) {
            f.put(luck(0.5) ? "brazier" : "candle stand", s * 2.6, -end + 2.3, 0, 1);
            f.put("crook lantern", s * 2.5, end + 3.4, s > 0 ? Math.PI : 0, 1);
        }
        double w = (2 * door + 1 - n) * H;
        f.way(1.6, 0, -end + 5, 0, end);
        f.way(2.4, 0, end, 0, end + 5.8);
        f.way(1.8, 0, w, 4 * H + 5.6, w);
        f.door(0, end + 5.8);
        f.door(4 * H + 5.6, w);
        f.put("lantern stone", 4 * H + 2.2, w - 1.9, 0, 1);
    }

    // ---- the castle

    /** Something on side {@code side} of the castle (0 ahead, 1 right, 2 behind, 3 left), {@code along} metres to the left of its middle for whoever looks out from the yard. */
    private void on(Frame f, String piece, int side, double off, double along, double h, boolean twin) {
        double u = side == 0 ? -along : side == 1 ? off : side == 2 ? along : -off, w = side == 0 ? off : side == 1 ? along : side == 2 ? -off : -along;
        f.put(piece, u, w, (side + 2) * QUARTER, 1, h, twin);
    }

    /** A side of it, piece by piece: w(all), g(ate), s(tair, two of them wide), b(reach), an end of a wall (e and f, its image), - (nothing any more). */
    private void side(Frame f, String of, int side, double off) {
        double along = 0;
        for (int i = 0; i < of.length(); i++) along -= of.charAt(i) == 's' ? SPAN : H;
        for (int i = 0; i < of.length(); i++) {
            char c = of.charAt(i);
            double wide = c == 's' ? 2 * SPAN : SPAN, m = along + wide / 2;
            along += wide;
            if (c == '-') {
                String lies = luck(0.40) ? "stone heap 1" : luck(0.6) ? "fallen wall " + (1 + o.upTo(2)) : "stone block " + (1 + o.upTo(2));
                on(f, lies, side, off + 1.6 * (o.next() - 0.5), m + 1.2 * (o.next() - 0.5), f.y, luck(0.5));
                if (luck(0.6)) on(f, "stone heap 2", side, off + (luck(0.5) ? 2.6 : -2.6), m + 1.6 * (o.next() - 0.5), f.y, luck(0.5));
                continue;
            }
            on(f, c == 'w' ? "rampart" : c == 'g' ? "rampart gate" : c == 's' ? "rampart stair" : c == 'b' ? "rampart breach" : "rampart end", side, off, m, f.y, c == 'f');
            if (c == 'g') for (int s = -1; s <= 1; s += 2) on(f, "torch", side, off - RAMPART - 0.02, m + 1.85 * s, f.y, false);
            if (c == 'w') {
                double luck = o.next();
                if (luck < 0.18) on(f, luck(0.5) ? "banner 1" : "banner 2", side, off - RAMPART - 0.03, m, f.y - 1.40, false);
                else if (luck < 0.32) on(f, "torch", side, off - RAMPART - 0.02, m, f.y, false);
                else if (luck < 0.60) on(f, "ivy 1", side, off - RAMPART - 0.03, m, f.y, luck(0.5));
            }
        }
    }

    /** Four walls round a yard and a tower at each corner: up the stairs one goes along the walls from one to the next. Somewhere it has been broken into. */
    private void castle(Frame f) {
        double off = 3 * SPAN, y = f.y;
        String[] of = {luck(0.5) ? "swww" : "wsww", luck(0.5) ? "wbs" + "w" : "sbww", luck(0.5) ? "e---f" : "we-fw"};
        int first = o.upTo(3);
        side(f, "wwgww", 0, off);
        for (int d = 1; d < 4; d++) {
            String s = of[(first + d) % 3];
            side(f, s, d, off);
            int hole = s.indexOf('-') >= 0 ? s.indexOf('-') + (s.length() - 1 - s.lastIndexOf('-') == 1 ? 1 : 0) : s.indexOf('b');
            if (hole < 0) continue;
            // one gets in there as well
            double along = -2.5 * SPAN + H;
            for (int i = 0; i < hole; i++) along += s.charAt(i) == 's' ? 2 * SPAN : SPAN;
            double u = d == 1 ? 1 : d == 3 ? -1 : 0, w = d == 2 ? -1 : 0, au = d == 2 ? along : 0, aw = d == 1 ? along : d == 3 ? -along : 0;
            f.way(1.8, u * (off - 5) + au, w * (off - 5) + aw, u * (off + 5.6) + au, w * (off + 5.6) + aw);
            f.door(u * (off + 5.6) + au, w * (off + 5.6) + aw);
        }
        double[] turn = {0, -QUARTER, Math.PI, QUARTER};
        int fire = o.upTo(4);
        for (int i = 0; i < 4; i++) {
            double u = i == 0 || i == 3 ? -off : off, w = i < 2 ? -off : off;
            f.put("rampart tower", u, w, turn[i], 1, y);
            if (i == fire || i == (fire + 2) % 4) f.put("brazier", u, w, 0, 1.25, y + WALK + 0.03);
            else if (luck(0.6)) f.put(luck(0.5) ? "crate" : "barrels", u * 1.03, w * 1.03, any(), 0.9, y + WALK + 0.03);
        }
        f.yard(-8.4, -8.4, 8.4, 8.4, 3);
        double what = o.next();
        if (what < 0.35) {
            f.put("well", 0, -1, 0, 1.1);
            f.put("cart", 5.6, 3.8, any(), 1);
            f.put("spades", -2.4, -2.6, 0, 1);
        } else if (what < 0.65) {
            f.paving(-2, -2, 2, 2, y);
            f.put(luck(0.5) ? "king's tomb" : "giant sword", 0, 0, 0, 1);
            for (int i = 0; i < 4; i++) f.put("brazier", (i % 2 == 0 ? 1 : -1) * 3.2, (i < 2 ? 1 : -1) * 3.2, 0, 1);
        } else {
            f.put("stone stair", -1, -1.5, luck(0.5) ? QUARTER : -QUARTER, 1);
            f.put("fallen wall 2", 2.6, 1.6, any(), 1);
            f.put("brazier", 0.6, 3.4, 0, 1.2);
        }
        for (int i = 0; i < 4; i++) {
            double u = (i == 0 || i == 3 ? -1 : 1) * 8.6, w = (i < 2 ? -1 : 1) * 8.6;
            if (luck(0.8)) f.put(new String[]{"crates", "barrels", "coffins", "stone block 1", "stone heap 2", "cage"}[o.upTo(6)], u, w, o.upTo(4) * QUARTER, 1);
        }
        for (int s = -1; s <= 1; s += 2) f.put("torch", s * 1.85, off + RAMPART + 0.02, 0, 1, y);
        f.way(2.4, 0, 4, 0, off + 6.6);
        f.door(0, off + 6.6);
    }

    /** One corner of a castle, and nothing else of it. */
    private void keep(Frame f) {
        double e = 4 * H, y = f.y;
        f.put("rampart tower", -e, -e, 0, 1, y);
        f.put("brazier", -e, -e, 0, 1.25, y + WALK + 0.03);
        String[] back = luck(0.5) ? new String[]{"rampart", "rampart stair"} : new String[]{"rampart stair", "rampart"};
        double u = -e + H;
        for (String s : back) {
            double wide = s.equals("rampart") ? SPAN : 2 * SPAN;
            on(f, s, 2, e, u + wide / 2, y, false);
            u += wide;
        }
        on(f, "rampart end", 2, e, u + H, y, false);
        on(f, luck(0.5) ? "rampart" : "rampart breach", 3, e, e - SPAN, y, false);
        on(f, "rampart gate", 3, e, e - 2 * SPAN, y, false);
        on(f, "rampart end", 3, e, e - 3 * SPAN, y, true);
        for (int s = -1; s <= 1; s += 2) on(f, "torch", 3, e - RAMPART - 0.02, 1.85 * s, y, false);
        f.yard(-5.5, -5, 4, 5, 2.5);
        f.put("brazier", -1.0, -0.6, 0, 1.2);
        f.put("coffins", -4.8, -4.9, 0, 1);
        f.put(luck(0.5) ? "cart" : "crates", 3.0, -4.4, 0.5, 1);
        f.put("fallen wall 1", 6.6, -1.8, any(), 1);
        f.put("stone heap 1", 7.6, 3.0, any(), 0.9);
        f.put("stone block " + (1 + o.upTo(2)), 4.4, 6.4, any(), 1);
        f.put("dead tree " + (1 + o.upTo(4)), -5.6, 7.6, any(), 1);
        f.way(2.2, -1, 2, 0, 12);
        f.way(2.2, -3, 0, -e - 5.8, 0);
        f.door(0, 12);
        f.door(-e - 5.8, 0);
    }

    // ---- the temple

    /** On a terrace: columns all round, what they carried here and there still on them, and at its front a gable. */
    private void temple(Frame f) {
        double top = f.y + Places.UP, on = top + Land.PAVED;
        f.terrace(-4, -6, 4, 6, f.y, Places.UP, 0, -2, 0, 0, 0, 2, 2, 0);
        f.paving(-4, -6, 4, 6, top);
        Fall fall = fall(f, 4 * H, 6 * H);
        // round it: the front row from the left, down the right side, back along the rear, up the left
        int[][] at = new int[16][];
        int many = 0;
        for (int i = 0; i < 4; i++) at[many++] = new int[]{2 * i - 3, 5};
        for (int k = 4; k > 0; k--) at[many++] = new int[]{3, 2 * k - 5};
        for (int i = 3; i >= 0; i--) at[many++] = new int[]{2 * i - 3, -5};
        for (int k = 1; k < 5; k++) at[many++] = new int[]{-3, 2 * k - 5};
        boolean[] stands = new boolean[many];
        for (int i = 0; i < many; i++) {
            double u = at[i][0] * H, w = at[i][1] * H, gone = i < 4 ? 0 : fall.at(u, w) + 0.10;
            stands[i] = gone < 0.60;
            if (stands[i] || gone < 0.95) f.put(stands[i] ? "temple column" : gone < 0.80 ? "temple column broken" : "temple column low", u, w, 0, 1, on);
        }
        int down = 0;
        for (int i = 0; i < many; i++) {
            int j = (i + 1) % many;
            double u = (at[i][0] + at[j][0]) / 2.0 * H, w = (at[i][1] + at[j][1]) / 2.0 * H;
            boolean across = at[i][1] == at[j][1];
            if (stands[i] && stands[j] && (i < 3 || fall.at(u, w) < 0.52)) f.put("temple beam", u, w, across ? 0 : QUARTER, 1, on);
            else if (down < 3 && luck(0.45)) {
                // it lies where it fell, inside
                f.put(luck(0.5) ? "temple beam fallen" : "temple column fallen", across ? u : u * 0.62, across ? w * 0.76 : w, across ? 0.2 * (o.next() - 0.5) : QUARTER + 0.3 * (o.next() - 0.5), 0.92, on);
                down++;
            }
        }
        f.put("temple gable", 0, 5 * H, 0, 1, on);
        double what = o.next();
        if (what < 0.45) f.put("giant feet", 0, -2.4 * H, 0, 0.9, on);
        else if (what < 0.75) f.put("altar", 0, -2.6 * H, 0, 1.2, on);
        else f.put("lantern of the dead", 0, -2 * H, 0, 1, on);
        for (int s = -1; s <= 1; s += 2) {
            f.put("brazier", s * 2.4, -1.1 * H, 0, 1.1, on);
            f.put("brazier", s * 4.4, 3.9 * H, 0, 1.1, on);
            f.put(luck(0.5) ? "stone block 1" : "stone heap 2", s * 9.9, -3 + 8 * (o.next() - 0.5), any(), 0.9);
            f.put("thorns " + (1 + o.upTo(2)), s * 9.9, 9 + 2 * o.next(), any(), 1);
        }
        f.way(4.0, 0, 6 * H, 0, 6 * H + 4.9);
        f.way(2.2, 0, -6 * H, 0, -6 * H - 4.9);
        f.door(0, 6 * H + 4.9);
        f.door(0, -6 * H - 4.9);
    }

    // ---- the king

    /** He stood here, as high as a house. His feet still do. */
    private void king(Frame f) {
        f.yard(-7, -7, 7, 7, 3.5);
        f.put("giant feet", 0, -5.6, 0, 1.15);
        f.put("giant head", -4.7, 1.0, 0.55, 1.1);
        f.put("giant hand", 5.2, 3.8, -0.8, 1);
        f.put("giant sword", 7.4, -4.2, 0.35, 1);
        f.put("stone heap 2", -7.6, -4.6, any(), 1);
        f.put("fallen wall 2", 2.9, -1.7, any(), 0.8);
        f.put("stone block 1", 9.6, 1.0, any(), 1);
        f.put("candles " + (1 + o.upTo(3)), -3.6, 3.6, any(), 1);
        for (int s = -1; s <= 1; s += 2) f.put("brazier", s * 2.8, -3.2, 0, 1.15);
        int n = 9;
        for (int i = 1; i < n; i++) {
            double t = 2 * Math.PI * (i + 0.5) / n, gone = o.next();
            if (i == 2 || gone > 0.85) continue;
            f.put(gone < 0.25 ? "temple column broken" : gone < 0.5 ? "temple column low" : "broken pillar", 11.3 * StrictMath.sin(t), 10.0 * StrictMath.cos(t), any(), gone < 0.5 ? 1 : 1.3);
        }
        f.way(2.2, 0, 2, 0, 13.8);
        f.way(2.2, 3, 0.8, 14.2, 0.8);
        f.door(0, 13.8);
        f.door(14.2, 0.8);
    }

    // ---- small ones

    /** Steps up to where there was a door once. From up there one sees far. */
    private void nowhere(Frame f) {
        f.put("stone stair", 0, 0, 0, 1);
        f.put("lantern stone", 2.0, 2.9, 0, 1);
        f.put("stone heap 2", -3.0, -2.8, any(), 0.8);
        f.put("thorns 1", 3.0, -2.6, any(), 1);
        if (luck(0.6)) f.put("abbey column low", -3.1, 2.4, 0, 1);
        f.way(1.8, 0, 3, 0, 6.4);
        f.door(0, 6.4);
    }

    private void arch(Frame f) {
        for (int s = -1; s <= 1; s += 2) f.put("abbey column", s * H, 0, 0, 1);
        f.put("abbey arch", 0, 0, 0, 1, f.y);
        f.put("abbey arch broken", 2 * H, 0, 0, 1, f.y);
        f.put("abbey column broken", 3 * H, 0, 0, 1);
        f.put("abbey wall broken", -2 * H, 0, Math.PI, 1);
        f.put("ivy 1", -2 * H, THICK + 0.02, 0, 1.2);
        f.put("stone heap 2", 4.4, 2.4, any(), 0.8);
        f.way(2.0, 0, -6, 0, 6);
        f.door(0, 6);
        f.door(0, -6);
    }

    private void window(Frame f) {
        f.put("abbey window", 0, -2, 0, 1);
        for (int s = -1; s <= 1; s += 2) {
            f.put(luck(0.5) ? "abbey pier" : "abbey pier broken", s * H, -2, 0, 1);
            f.put(luck(0.5) ? "abbey wall end" : "abbey wall broken", s * 2 * H, -2, s > 0 ? 0 : Math.PI, 1);
            f.put(luck(0.5) ? "bench" : "fallen slab", s * 1.7, 1.6, Math.PI + 0.3 * (o.next() - 0.5), 1);
        }
        f.put("ivy 1", H * 2, -2 + THICK + 0.02, 0, 1.1);
        f.put(luck(0.5) ? "altar" : "sarcophagus candles", 0, -0.2, 0, 1);
        f.way(1.6, 0, 1, 0, 6);
        f.door(0, 6);
    }

    private void columns(Frame f) {
        for (int i = 0; i < 4; i++) f.put(i < 2 || luck(0.35) ? "temple column" : luck(0.5) ? "temple column broken" : "temple column low", (2 * i - 3) * H, -1.4, 0, 1);
        f.put("temple beam", -2 * H, -1.4, 0, 1, f.y);
        f.put(luck(0.6) ? "temple column fallen" : "temple beam fallen", 2.4, 2.0, 0.25 * (o.next() - 0.5), 1);
        f.put("brazier", -2 * H, 0.9, 0, 1);
        f.way(1.8, -2 * H, 2, 0, 6);
        f.door(0, 6);
    }

    /** One thing that is left of something great, and those who still bring it candles. */
    private void relic(Frame f) {
        double what = o.next();
        f.put(what < 0.4 ? "giant head" : what < 0.7 ? "giant hand" : "giant sword", 0, -0.6, 0.5 * (o.next() - 0.5), 0.9);
        int n = 5 + o.upTo(3);
        for (int i = 0; i < n; i++) {
            double t = 0.6 + (2 * Math.PI - 1.2) * i / (n - 1.0), r = 3.9;
            f.put(luck(0.3) ? "candles " + (1 + o.upTo(3)) : luck(0.5) ? "lantern stone" : "broken pillar", r * StrictMath.sin(t), r * StrictMath.cos(t), t + Math.PI, 1);
        }
        double[] m = {f.x(0, 1), f.z(0, 1)};
        land.trodden(m[0], m[1], 2.6);
        f.way(1.8, 0, 2, 0, 6.2);
        f.door(0, 6.2);
    }

    /** The way in to something that is not there any more. */
    private void gateway(Frame f) {
        f.put("rampart gate", 0, 0, 0, 1, f.y);
        f.put("rampart end", SPAN, 0, 0, 1, f.y);
        f.put("rampart end", -SPAN, 0, 0, 1, f.y, true);
        for (int s = -1; s <= 1; s += 2) f.put("torch", s * 1.85, RAMPART + 0.02, 0, 1, f.y);
        f.put("ivy 1", 3.3, RAMPART + 0.03, 0, 1.1, f.y);
        f.way(2.2, 0, -6.4, 0, 6.4);
        f.door(0, 6.4);
        f.door(0, -6.4);
    }

    private void heap(Frame f) {
        f.put("stone heap 1", 0, 0, any(), 1.1);
        f.put("fallen wall 1", -2.9, 1.9, any(), 1);
        f.put("fallen wall 2", 2.6, -2.3, any(), 1);
        f.put("dead tree " + (1 + o.upTo(4)), -2.4, -2.9, any(), 0.9);
        f.put("stone block " + (1 + o.upTo(2)), 3.4, 1.8, any(), 1);
        f.put("thorns 2", 1.0, 3.4, any(), 1);
    }

    // ---- between them

    private static final String[] LIES = {"stone block 1", "stone block 2", "fallen wall 1", "fallen wall 2", "stone heap 2", "abbey column low", "abbey column broken", "drums", "temple column fallen", "abbey pier low"};

    /** What lies about in one spot of the room; {@code t}: what kind of ground it is, 0 to 1. False: nothing in particular. */
    boolean fill(double x, double z, double t) {
        // (all of these stood in line once)
        double yaw = Math.floor(o.noise(x, z, 60, 86) * 7.99) * QUARTER, fx = StrictMath.sin(yaw), fz = StrictMath.cos(yaw);
        if (t < 0.30) return false;
        if (t < 0.45) {
            int n = 1 + o.upTo(3);
            for (int i = 0; i < n; i++) {
                double a = any(), r = 2.7 * i;
                o.places.stand(LIES[o.upTo(LIES.length)], x + r * StrictMath.sin(a), z + r * StrictMath.cos(a), any(), 0.85 + 0.3 * o.next(), 0.4);
            }
            return true;
        }
        if (t < 0.58) {
            // a piece of a wall, one or two spans of it
            boolean on = luck(0.45);
            double what = o.next(), high = land.height(x, z);
            String first = on || what < 0.35 ? "abbey wall broken" : what < 0.75 ? "abbey wall low" : "abbey wall end";
            if (!o.places.stand(first, x, z, yaw, 1, 0.5)) return true;
            if (on && Math.abs(land.height(x - SPAN * fz, z + SPAN * fx) - high) < 0.5) {
                if (o.places.stand(luck(0.5) ? "abbey window open" : "abbey wall", x - SPAN * fz, z + SPAN * fx, yaw, 1, 0)) o.places.stand("abbey pier", x - 1.5 * SPAN * fz, z + 1.5 * SPAN * fx, yaw, 1, -2);
            }
            o.places.stand(luck(0.5) ? "ivy 1" : "thorns 2", x + (THICK + 0.03) * fx, z + (THICK + 0.03) * fz, yaw, 1, 0);
            return true;
        }
        return false;
    }

    /** What one sees of it beyond the wall. */
    static final String[] BEYOND = {"abbey window open", "abbey wall broken", "abbey window", "temple column", "temple column broken", "rampart tower", "abbey front", "abbey choir", "abbey pier", "rampart end"};
}
