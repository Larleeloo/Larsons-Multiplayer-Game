package com.larsons.game.shooter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * What there is to come upon in a room under the sky ({@link Outdoors}). A few large places, each of which one remembers a room by: a chapel on its
 * terrace, a barrow in a ring of stones, a sunken court, a street of mausoleums; and smaller ones between them: a family's plot, a well, the
 * diggers' shed. Each has the ground made the way it needs it, and says where the ways to it end. What is left between them, rows of graves and
 * dead trees fill. Those of a graveyard are here; {@link Ruins} has others.
 */
final class Places {

    /** Half a span, by which everything goes that has walls; and the ways to (u, w) for each quarter turn. */
    static final double H = Plan.HALF, QUARTER = Math.PI / 2;
    private static final int[] C = {1, 0, -1, 0}, S = {0, 1, 0, -1};
    /** How high a terrace is, and a high one. */
    static final double UP = 1.05, HIGH = 2.1;

    private final Outdoors o;
    private final Land land;
    /** What kind of place the room is, and who knows its places if it is not a graveyard. */
    private final Site.Style style;
    private final Ruins ruins;
    private final Swamp swamp;
    private final List<Frame> all = new ArrayList<>();
    /** How many lamps there may be, and how many there are. */
    private int most, lamps;
    /** All places are there, and what is left between them is filled: on nobody's terrace, though. */
    private boolean filling;

    /**
     * A place somebody thought of: how far it reaches from its middle, across and ahead (metres), and who lays it out; {@code high}: how high its ground is
     * to be ({@link Double#NaN}: as high as it is there).
     */
    record Idea(double u0, double w0, double u1, double w1, double high, Consumer<Frame> lay) {
        Idea(double u0, double w0, double u1, double w1, Consumer<Frame> lay) {
            this(u0, w0, u1, w1, Double.NaN, lay);
        }
    }

    Places(Outdoors o) {
        this.o = o;
        land = o.land;
        style = o.site.style();
        ruins = style == Site.Style.RUINS ? new Ruins(o) : null;
        swamp = style == Site.Style.SWAMP ? new Swamp(o) : null;
        most = o.spans <= 24 ? 120 : o.site.size() == Site.Size.STADIUM ? 260 : 440;
    }

    // ---- one of them

    /** Where one of them is and how it is turned: (u, w) are metres to the right and ahead, seen from behind it, for whoever looks out of its front. */
    final class Frame {
        final Idea idea;
        final double x, z;
        final int turn;
        final boolean mirrored;
        /** How high the ground is there. */
        double y;
        final int number = all.size();

        Frame(Idea idea, double x, double z, int turn, boolean mirrored) {
            this.idea = idea;
            this.x = x;
            this.z = z;
            this.turn = turn;
            this.mirrored = mirrored;
        }

        double x(double u, double w) {
            return x + C[turn] * (mirrored ? -u : u) + S[turn] * w;
        }

        double z(double u, double w) {
            return z - S[turn] * (mirrored ? -u : u) + C[turn] * w;
        }

        double yaw(double t) {
            return (mirrored ? -t : t) + turn * QUARTER;
        }

        /** Something from here to there, however it is turned: least x and z, most x and z. */
        double[] box(double u0, double w0, double u1, double w1) {
            double a = x(u0, w0), b = z(u0, w0), c = x(u1, w1), d = z(u1, w1);
            return new double[]{Math.min(a, c), Math.min(b, d), Math.max(a, c), Math.max(b, d)};
        }

        /** All of it is level, and the ground round it comes up or down to that. */
        void level(double soft) {
            double[] b = box(idea.u0, idea.w0, idea.u1, idea.w1);
            y = 0;
            for (int i = 0; i < 9; i++) y += land.lie(b[0] + (b[2] - b[0]) * (i % 3) / 2, b[1] + (b[3] - b[1]) * (i / 3) / 2) / 9;
            if (swamp != null) y = Math.max(y, 0.42);
            if (!Double.isNaN(idea.high)) y = idea.high;
            if (swamp != null) land.island(b[0], b[1], b[2], b[3], y, soft);
            else land.level(b[0], b[1], b[2], b[3], y, soft);
        }

        void shape(double u0, double w0, double u1, double w1, Land.Shape s) {
            double[] b = box(u0, w0, u1, w1);
            land.shape(b[0], b[1], b[2], b[3], s);
        }

        /** How far (x, z) is to the right of its middle, and ahead of it. */
        double u(double px, double pz) {
            double u = C[turn] * (px - x) - S[turn] * (pz - z);
            return mirrored ? -u : u;
        }

        double w(double px, double pz) {
            return S[turn] * (px - x) + C[turn] * (pz - z);
        }

        /** This piece stands there, on the ground as it will be. */
        void put(String piece, double u, double w, double yaw, double size) {
            double shade = o.next();
            boolean twin = mirrored;
            double px = x(u, w), pz = z(u, w), t = yaw(yaw);
            o.later.add(() -> set(new Layout.Copy(piece, px, land.height(px, pz), pz, t, size, twin, shade)));
        }

        /** ... or at height {@code h}. */
        void put(String piece, double u, double w, double yaw, double size, double h) {
            put(piece, u, w, yaw, size, h, false);
        }

        /** ... or its image in a mirror, if {@code twin}. */
        void put(String piece, double u, double w, double yaw, double size, double h, boolean twin) {
            double shade = o.next();
            Layout.Copy c = new Layout.Copy(piece, x(u, w), h, z(u, w), yaw(yaw), size, mirrored != twin, shade);
            o.later.add(() -> set(c));
        }

        /** A way ends here. */
        void door(double u, double w) {
            o.ends.add(new Outdoors.End(x(u, w), z(u, w), number));
        }

        /** People go along here: u, w, u, w ... */
        void way(double wide, double... p) {
            double[] q = new double[p.length];
            for (int i = 0; i < p.length; i += 2) {
                q[i] = x(p[i], p[i + 1]);
                q[i + 1] = z(p[i], p[i + 1]);
            }
            land.way(q, wide);
        }

        void yard(double u0, double w0, double u1, double w1, double r) {
            double[] b = box(u0, w0, u1, w1);
            land.yard(b[0], b[1], b[2], b[3], r);
        }

        /** Flagstones from here to there (in halves of a span; both ways a whole number of spans), on ground {@code h} high. */
        void paving(int u0, int w0, int u1, int w1, double h) {
            double[] b = box(u0 * H, w0 * H, u1 * H, w1 * H);
            land.terrace(b[0], b[1], b[2], b[3], h, true);
            for (int w = w0 + 1; w < w1; w += 2) for (int u = u0 + 1; u < u1; u += 2) put("paving", u * H, w * H, o.upTo(4) * QUARTER, 1, h);
        }

        /**
         * Ground from (u0, w0) to (u1, w1), in halves of a span, that lies {@code up} above what is round it (or below it), with walls to its sides. {@code
         * stairs}: a side (0 ahead, 1 right, 2 behind, 3 left) and where along it, each.
         */
        void terrace(int u0, int w0, int u1, int w1, double base, double up, int... stairs) {
            double[] b = box(u0 * H, w0 * H, u1 * H, w1 * H);
            land.terrace(b[0], b[1], b[2], b[3], base + up, false);
            boolean high = Math.abs(up) > 1.5, sunken = up < 0;
            String kind = high ? "terrace high " : "terrace ";
            double foot = Math.min(base, base + up);
            for (int d = 0; d < 4; d++) {
                int from = d % 2 == 0 ? u0 : w0, to = d % 2 == 0 ? u1 : w1;
                double off = d == 0 ? w1 : d == 1 ? u1 : d == 2 ? w0 : u0;
                for (int t = from; t < to; ) {
                    int next = to;
                    boolean here = false;
                    for (int i = 0; i < stairs.length; i += 2) {
                        if (stairs[i] != d) continue;
                        if (stairs[i + 1] - 1 == t) here = true;
                        else if (stairs[i + 1] - 1 > t) next = Math.min(next, stairs[i + 1] - 1);
                    }
                    int wide = here || next - t >= 2 ? 2 : 1;
                    double m = (t + wide / 2.0) * H;
                    put(kind + (here ? "stair" : wide == 2 ? "wall" : "wall short"), d % 2 == 0 ? m : off * H, d % 2 == 0 ? off * H : m, (sunken ? d + 2 : d) * QUARTER, 1, foot);
                    t += wide;
                }
            }
            if (!sunken) for (int i = 0; i < 4; i++) put(kind + "post", (i % 2 == 0 ? u0 : u1) * H, (i < 2 ? w0 : w1) * H, 0, 1, foot);
        }

        /** An iron fence from here to there, along or across, posts of stone at both ends. */
        void railing(double u0, double w0, double u1, double w1) {
            double du = u1 - u0, dw = w1 - w0, l = Math.abs(du) + Math.abs(dw);
            int n = (int) Math.round(l / H);
            for (int i = 0; i < n; i++) put(o.next() < 0.75 ? "railing 1" : "railing 2", u0 + du * (i + 0.5) / n, w0 + dw * (i + 0.5) / n, Math.abs(du) > Math.abs(dw) ? 0 : QUARTER, 1);
        }

        /** Somebody lies here; {@code yaw}: the way the stone looks. */
        void grave(double u, double w, double yaw) {
            double px = x(u, w), pz = z(u, w), t = yaw(yaw);
            o.later.add(() -> Places.this.grave(px, pz, t, true));
        }

        /** A hole for an open grave, its foot ahead of it if {@code yaw} is 0; the ground there is level. */
        void open(double u, double w, int quarter) {
            String piece = o.next() < 0.5 ? "open grave 1" : "open grave 2";
            for (double[] h : Masonry.get(piece).spots("hole")) {
                double a = (quarter % 2 == 0 ? h[4] : h[5]) / 2, b = (quarter % 2 == 0 ? h[5] : h[4]) / 2;
                double[] c = box(u - a, w - b, u + a, w + b);
                land.hole(c[0], c[1], c[2], c[3], y);
            }
            put(piece, u, w, quarter * QUARTER, 1, y);
        }
    }

    /** Put it there, unless there are too many lamps already; nothing gives way to it. */
    boolean put(Layout.Copy c) {
        int light = Masonry.get(c.piece()).spots("lamps").size();
        if (light > 0 && lamps + light > most) return false;
        set(c);
        return true;
    }

    /** Where a way goes through water. */
    void decks(List<double[]> ways) {
        if (swamp != null) swamp.decks(ways);
    }

    /** Put it there, whatever is there already. */
    private void set(Layout.Copy c) {
        lamps += Masonry.get(c.piece()).spots("lamps").size();
        o.free.put(o.put(c));
    }

    /** ... if there is room for it; {@code room}: so much more all round. */
    boolean stand(String piece, double x, double z, double yaw, double size, double room) {
        int light = Masonry.get(piece).spots("lamps").size();
        if (light > 0 && lamps + light > most || filling && land.built(x, z)) return false;
        Layout.Copy c = new Layout.Copy(piece, x, land.height(x, z), z, yaw, size, o.next() < 0.5, o.next());
        if (!o.free.free(x, z, 0.15) || !o.free.fits(c, room)) return false;
        set(c);
        return true;
    }

    // ---- which of them, and where

    /** All of the room is one place, level at height 0, and {@code lay} says what is where in it. */
    void whole(Consumer<Frame> lay) {
        Frame f = new Frame(new Idea(-o.half, -o.half, o.half, o.half, 0, lay), 0, 0, 0, false);
        all.add(f);
        f.level(9);
        lay.accept(f);
    }

    void choose() {
        if (o.site.boss() != null) {
            middle(new Lairs(o).of(o.site.boss()));
            return;
        }
        List<Idea> large = mixed(List.of(
                new Idea(-13.7, -24.2, 11.6, 9.6, this::chapel), new Idea(-14, -14, 14, 14, this::calvary), new Idea(-17.5, -28, 17.5, 4.5, this::barrow),
                new Idea(-15.5, -15.5, 15.5, 10.5, this::square), new Idea(-12.8, -11, 12.8, 11, this::court), new Idea(-14.5, -10, 14.5, 10, this::diggers),
                new Idea(-12.4, -12.4, 12.4, 12.4, this::garden), new Idea(-13, -13, 13, 13, this::oldTree), new Idea(-13.5, -13.5, 13.5, 13.5, this::marsh),
                new Idea(-10.5, -16, 10.5, 14, this::foundations)));
        List<Idea> small = mixed(List.of(
                new Idea(-5.5, -5.5, 5.5, 5.5, this::family), new Idea(-5, -5, 5, 5, this::mausoleum), new Idea(-5, -5, 5, 5, this::mourners), new Idea(-4, -4, 4, 4, this::well),
                new Idea(-5.5, -4.5, 5.5, 5, this::shed), new Idea(-6, -6, 6, 6, this::dolmen), new Idea(-5, -4, 5, 4, this::tables), new Idea(-5, -5, 5, 5, this::yews),
                new Idea(-6.5, -6.5, 6.5, 6.5, this::pond), new Idea(-5, -5.5, 5, 6, this::pyramid), new Idea(-5.2, -5.2, 5.2, 5.2, this::rotunda), new Idea(-5, -5, 5, 5, this::beacon),
                new Idea(-4.5, -4, 4.5, 4, this::cart), new Idea(-6.3, -4.2, 6.3, 4.2, this::open), new Idea(-5, -5, 5, 5, this::corner)));
        if (swamp != null) {
            List<Idea> own = new ArrayList<>(swamp.small());
            own.add(new Idea(-6, -6, 6, 6, this::dolmen));
            own.add(new Idea(-5, -5, 5, 5, this::mourners));
            own.add(new Idea(-5, -5, 5, 5, this::beacon));
            large = mixed(swamp.large());
            small = mixed(own);
        } else if (ruins != null) {
            // (its own come first, and in the largest rooms those of a graveyard as well)
            large = after(mixed(ruins.large()), large);
            List<Idea> own = new ArrayList<>(ruins.small());
            own.addAll(small.subList(0, 4));
            small = after(mixed(own), small);
        }
        Site.Size s = o.site.size();
        int hearts = s.field() ? 1 : s == Site.Size.STADIUM ? 8 : 34, others = s.field() ? 6 : s == Site.Size.STADIUM ? 18 : 60;
        for (int i = 0; i < hearts; i++) place(large.get(i % large.size()), i == 0, 6);
        if (s.field() && o.next() < 0.6) place(large.get(1), false, 5);
        for (int i = 0; i < others; i++) place(small.get(i % small.size()), false, 5);
    }

    private static List<Idea> after(List<Idea> first, List<Idea> then) {
        List<Idea> l = new ArrayList<>(first);
        l.addAll(then);
        return l;
    }

    private List<Idea> mixed(List<Idea> of) {
        List<Idea> l = new ArrayList<>(of);
        for (int i = l.size() - 1; i > 0; i--) java.util.Collections.swap(l, i, o.upTo(i + 1));
        return l;
    }

    /** It is what the room is there for. */
    private void middle(Idea idea) {
        double at = -o.half + (o.spans / 2) * Outdoors.SPAN;
        Frame f = new Frame(idea, at, at, o.upTo(4), o.next() < 0.5);
        all.add(f);
        f.level(9);
        idea.lay.accept(f);
    }

    /** Find room for it: near the middle, or wherever it is farthest from all others; {@code apart}: so far at least. */
    private void place(Idea idea, boolean middle, double apart) {
        Frame best = null;
        double most = -1e9, edge = o.half - 6.5;
        for (int n = 0; n < 70; n++) {
            double wide = Math.max(3, o.spans * (middle && o.spans < 30 ? 0.22 : 1));
            int i = (int) Math.round(o.spans / 2.0 + (o.next() - 0.5) * wide), k = (int) Math.round(o.spans / 2.0 + (o.next() - 0.5) * wide), turn = o.upTo(4);
            boolean mirrored = o.next() < 0.5;
            double luck = o.next();
            Frame f = new Frame(idea, -o.half + i * Outdoors.SPAN, -o.half + k * Outdoors.SPAN, turn, mirrored);
            double[] b = f.box(idea.u0, idea.w0, idea.u1, idea.w1);
            if (b[0] < -edge || b[1] < -edge || b[2] > edge || b[3] > edge) continue;
            double near = 1e9;
            for (Frame g : all) {
                double[] c = g.box(g.idea.u0, g.idea.w0, g.idea.u1, g.idea.w1);
                near = Math.min(near, Math.max(Math.max(c[0] - b[2], b[0] - c[2]), Math.max(c[1] - b[3], b[1] - c[3])));
            }
            for (Layout.Gate g : o.gates) {
                double gx = g.x() + 4 * StrictMath.sin(g.yaw()), gz = g.z() + 4 * StrictMath.cos(g.yaw());
                near = Math.min(near, Math.max(Math.max(b[0] - gx, gx - b[2]), Math.max(b[1] - gz, gz - b[3])) - 3);
            }
            if (near < apart) continue;
            double rise = Math.abs(land.lie(b[0], b[1]) - land.lie(b[2], b[3])) + Math.abs(land.lie(b[0], b[3]) - land.lie(b[2], b[1]));
            double good = 5 * luck + (middle ? 0 : 0.35 * Math.min(near, 16)) - 0.5 * rise;
            if (good > most) {
                most = good;
                best = f;
            }
        }
        if (best == null) return;
        all.add(best);
        best.level(9);
        idea.lay.accept(best);
    }

    /** No way is to go through any of them, but for where they say it does. */
    void shut(Trails t) {
        for (Frame f : all) {
            double[] b = f.box(f.idea.u0, f.idea.w0, f.idea.u1, f.idea.w1);
            t.shut(b[0] + 0.4, b[1] + 0.4, b[2] - 0.4, b[3] - 0.4);
        }
    }

    // ---- large ones

    /** A chapel, shut, with light in its windows, on a terrace of its own. */
    private void chapel(Frame f) {
        double top = f.y + UP;
        f.terrace(-6, -11, 4, 3, f.y, UP, 0, 0, 1, -4);
        f.paving(-1, 1, 1, 3, top);
        f.put("chapel", 0, -0.2, 0, 1, top);
        f.yard(-2.6, -1, 2.6, 3 * H, 1);
        f.way(1.8, 4 * H, -4 * H, 7.2, -7, 7.1, 2, 2, 4.4);
        f.way(2.6, 0, 3 * H, 0, 11);
        f.way(2.2, 4 * H + 1, -4 * H, 13, -4 * H);
        f.door(0, 11);
        f.door(13, -4 * H);
        for (int i = 0; i < 4; i++) f.grave(-11.3 + 2.0 * i, 3.1 + 0.2 * (i % 2), 0);
        f.put("yew 1", -11.5, -1.6, o.next() * 6, 1);
        f.put("yew 2", 7.3, 5.0, o.next() * 6, 1);
        f.put("grave cross 4", 7.2, -10.5, QUARTER, 1);
        for (int s = -1; s <= 1; s += 2) f.put("crook lantern", s * 2.9, 9.0, s > 0 ? Math.PI : 0, 1);
    }

    /** A great cross on two terraces, one on the other, stairs up from all sides. */
    private void calvary(Frame f) {
        boolean all = o.next() < 0.6;
        f.terrace(-5, -5, 5, 5, f.y, UP, all ? new int[]{0, 0, 1, 0, 2, 0, 3, 0} : new int[]{0, 0, 2, 0});
        f.terrace(-3, -3, 3, 3, f.y + UP, UP, all ? new int[]{0, 0, 1, 0, 2, 0, 3, 0} : new int[]{0, 0, 2, 0});
        f.paving(-3, -3, 3, 3, f.y + 2 * UP);
        f.put(o.next() < 0.7 ? "great cross" : "lantern of the dead", 0, 0, 0, 1, f.y + 2 * UP + Land.PAVED);
        for (int d = 0; d < 4; d++) {
            double du = S[d], dw = C[d];
            if (all || d % 2 == 0) {
                f.way(2.4, du * 5 * H, dw * 5 * H, du * 15.4, dw * 15.4);
                f.door(du * 15.4, dw * 15.4);
                f.way(1.6, du * 3 * H, dw * 3 * H, du * 5 * H, dw * 5 * H);
            }
            double u = (d % 2 == 0 ? 1 : -1) * 4.7, w = (d < 2 ? 1 : -1) * 4.7;
            f.put(o.next() < 0.5 ? "mourner" : "brazier", u, w, StrictMath.atan2(-u, -w), 1);
            f.put("yew 2", u * 1.82, w * 1.82, o.next() * 6, 0.9 + 0.2 * o.next());
            f.grave(u * 1.82, w * 0.75, StrictMath.atan2(u, 0));
            f.grave(u * 0.75, w * 1.82, StrictMath.atan2(0, w));
        }
    }

    /** A hill somebody lies under since long before there was a graveyard: great stones round its door, more of them all round it. */
    private void barrow(Frame f) {
        double y = f.y, mid = -12;
        f.shape(-17, -28, 17, 4, (x, z, h) -> {
            double u = f.u(x, z), w = f.w(x, z), d = Math.sqrt(u * u + (w - mid) * (w - mid)) / 14.5;
            double up = d >= 1 ? 0 : 5.0 * Land.ease((1 - d) * 1.25), a = Math.abs(u);
            // (it stands steep behind the door, and is dug away before it)
            if (w > -0.8 && a < 4.5) up *= 1 - Land.ease((4.5 - a) / 1.5) * Land.ease((w + 0.8) / 0.6);
            if (w <= -0.8 && w > -7 && a < 4.2) up = Math.max(up, 2.75 * Land.ease((-0.6 - w) / 1.5) * Land.ease((4.2 - a) / 1.4));
            return y + up;
        });
        f.put("barrow door", 0, 0, 0, 1, y);
        f.yard(-2.4, 0, 2.4, 4, 1.5);
        f.way(2.4, 0, 2, 0, 6);
        f.door(0, 6);
        int n = 13;
        for (int i = 1; i < n; i++) {
            double t = 2 * Math.PI * i / n, u = 16.2 * StrictMath.sin(t), w = mid + 15.4 * StrictMath.cos(t);
            if (w > 1.2 && Math.abs(u) < 6 || o.next() < 0.12) continue;
            boolean down = o.next() < 0.16;
            f.put(down ? "menhir fallen" : "menhir " + (1 + o.upTo(3)), u, w, t + (down ? 1.2 * o.next() : 0.3 * (o.next() - 0.5)), 0.85 + 0.35 * o.next());
        }
        f.put("dead tree " + (1 + o.upTo(4)), -0.6, mid - 1.5, o.next() * 6, 1.05);
        f.put("brazier", -2.9, 2.4, 0, 1);
        f.put("brazier", 2.9, 2.4, 0, 1);
        for (int i = 0; i < 3; i++) f.put("menhir 2", (i - 1) * 2.2, mid + 1.8 + 0.7 * (i % 2), o.next(), 0.55 + 0.2 * o.next());
    }

    /** A square with houses for the dead on three sides, and something in its middle. */
    private void square(Frame f) {
        f.paving(-4, -4, 4, 4, f.y);
        double in = o.next();
        if (in < 0.4) f.put("rotunda", 0, 0, 0, 1);
        else if (in < 0.7) f.put("obelisk", 0, 0, 0, 1.35);
        else f.put("lantern of the dead", 0, 0, 0, 1);
        for (int d = 1; d < 4; d++) {
            for (int s = -1; s <= 1; s += 2) {
                double along = s * 4.35, off = 4 * H + 3.1, yaw = (d + 2) * QUARTER;
                f.put("mausoleum", d == 2 ? along : (d == 1 ? off : -off), d == 2 ? -off : along - 0.6, yaw, 1);
            }
            f.put("yew 1", d == 2 ? 0 : (d == 1 ? 10.6 : -10.6), d == 2 ? -10.6 : -0.6, o.next() * 6, 0.9);
        }
        for (int s = -1; s <= 1; s += 2) {
            f.put("yew 2", s * 10.8, -10.8, o.next() * 6, 1);
            f.railing(s * 2 * H, 4 * H, s * 4 * H, 4 * H);
            f.put("railing post", s * 2 * H, 4 * H, 0, 1);
            f.put("railing post", s * 4 * H, 4 * H, 0, 1);
            f.put("mourner", s * 3.3, 6.0, s > 0 ? -QUARTER : QUARTER, 1);
            f.put("crook lantern", s * 2.8, 9.6, s > 0 ? Math.PI : 0, 1);
        }
        f.way(2.8, 0, 4 * H, 0, 12.2);
        f.door(0, 12.2);
    }

    /** A court dug into the ground, a king's tomb in the middle of it. */
    private void court(Frame f) {
        double y = f.y, low = y - HIGH;
        boolean three = o.next() < 0.5;
        f.terrace(-5, -4, 5, 4, y, -HIGH, three ? new int[]{0, 0, 2, -2, 1, 1} : new int[]{0, 1, 2, -1});
        f.paving(-3, -2, 3, 2, low);
        f.put(o.next() < 0.6 ? "king's tomb" : "canopy tomb", 0, 0, 0, 1);
        for (int s = -1; s <= 1; s += 2) {
            for (int t = -1; t <= 1; t += 2) f.put("brazier", s * 5.3, t * 3.4, 0, 1);
            f.put("guardian", s * 9.4, s * 5.2, s > 0 ? -QUARTER : QUARTER, 1);
            f.put("guardian", s * 9.4, -s * 6.9, s > 0 ? -QUARTER : QUARTER, 1);
            f.put(o.next() < 0.6 ? "sarcophagus 1" : "coffins", s * 9.0, s * -2.4, 0, 1);
        }
        int[] at = three ? new int[]{0, 0, 2, -2, 1, 1} : new int[]{0, 1, 2, -1};
        for (int i = 0; i < at.length; i += 2) {
            int d = at[i];
            double along = at[i + 1] * H, off = d % 2 == 0 ? 4 * H : 5 * H, u = d % 2 == 0 ? along : off, w = d % 2 == 0 ? (d == 0 ? off : -off) : along, du = S[d], dw = C[d];
            f.way(2.6, u, w, u + du * 4.4, w + dw * 4.4);
            f.door(u + du * 4.4, w + dw * 4.4);
            f.put("crook lantern", u + du * 1.2 + dw * 2.6, w + dw * 1.2 + du * 2.6, StrictMath.atan2(du * 1, dw * 1) + QUARTER, 1);
        }
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) f.put("yew 2", s * 11.8, t * 9.8, o.next() * 6, 1);
    }

    /** Where they dig: rows of new graves, some still open, and what those need who dig them. */
    private void diggers(Frame f) {
        f.yard(-13, -8, 13, 8.5, 3);
        for (int r = 0; r < 2; r++) {
            for (int i = 0; i < 6; i++) {
                double u = -12.6 + 4.2 * i, w = r == 0 ? -5.6 : 2.8;
                if (r == 1 && i > 3) continue;
                double luck = o.next();
                if (luck < 0.34) {
                    f.open(u, w, 0);
                    if (o.next() < 0.7) f.put("dug earth", u + 2.1, w, Math.PI * o.upTo(2), 0.82);
                } else if (luck < 0.92) {
                    f.put("mound " + (1 + o.upTo(3)), u, w, 0.1 * (o.next() - 0.5), 1);
                    double[] g = {f.x(u, w), f.z(u, w), f.yaw(0)};
                    o.later.add(() -> o.graves.add(new double[]{g[0], land.height(g[0], g[1]), g[1], g[2]}));
                }
                if (o.next() < 0.75) f.put(o.next() < 0.6 ? "grave cross 3" : "headstone " + (1 + o.upTo(9)), u, w - 1.75, 0.1 * (o.next() - 0.5), 1);
            }
        }
        f.put("shed", 11, 4.6, -QUARTER, 1);
        f.put("cart", 6.8, 6.6, 0.7, 1);
        f.put("coffins", 7.4, 1.6, 0.2, 1);
        f.put("crates", -13, 6.6, QUARTER, 1);
        f.put("lantern stone", -2.1, -1.2, 0, 1);
        f.put("lantern stone", 5.6, -1.6, 0, 1);
        f.put("lantern stone", -10.2, -1.0, 0, 1);
        f.put("planks", -8, 7.6, 1.2, 1);
        f.door(0, 11.4);
        f.door(-16, -1.4);
        f.way(2.4, 0, 7, 0, 11.4);
        f.way(2.4, -12, -1.4, -16, -1.4);
    }

    /** Four beds behind railings, and one who mourns where the ways cross. */
    private void garden(Frame f) {
        double e = 5 * H;
        for (int d = 0; d < 4; d++) {
            for (int s = -1; s <= 1; s += 2) {
                double a = s * H * 0.75, b = s * e;
                if (d % 2 == 0) f.railing(a, d == 0 ? e : -e, b, d == 0 ? e : -e);
                else f.railing(d == 1 ? e : -e, a, d == 1 ? e : -e, b);
                f.put("railing post", d % 2 == 0 ? a : (d == 1 ? e : -e), d % 2 == 0 ? (d == 0 ? e : -e) : a, 0, 1);
            }
            f.put("railing post", (d % 2 == 0 ? 1 : -1) * e, (d < 2 ? 1 : -1) * e, 0, 1);
            double du = S[d], dw = C[d];
            f.way(2.0, 0, 0, du * 14, dw * 14);
            f.door(du * 14, dw * 14);
            f.put("crook lantern", du * 11.6 + dw * 1.9, dw * 11.6 + du * 1.9, 0, 1);
            // a bed: rows, or one great tomb
            double u = (d % 2 == 0 ? 1 : -1) * 5.6, w = (d < 2 ? 1 : -1) * 5.6;
            double what = o.next();
            if (what < 0.5) {
                for (int i = 0; i < 6; i++) f.grave(u + (i % 3 - 1) * 2.1, w + (i / 3 - 0.5) * 3.4 - 1.0, 0);
            } else if (what < 0.75) {
                f.put("chest tomb", u - 1.5, w, 0, 1);
                f.put("chest tomb", u + 1.5, w, 0, 1);
                f.put("grave cross 4", u, w - 2.6, 0, 1);
            } else {
                f.put("dead tree " + (1 + o.upTo(4)), u, w, o.next() * 6, 0.95);
                for (int i = 0; i < 4; i++) f.put("ledger stone", u + (i % 2 == 0 ? 2.4 : -2.4), w + (i < 2 ? 1.7 : -1.7), 0.2 * (o.next() - 0.5), 1);
            }
            f.put("yew 2", (d % 2 == 0 ? 1 : -1) * 9.2, (d < 2 ? 1 : -1) * 9.2, o.next() * 6, 0.95);
        }
        f.put(o.next() < 0.6 ? "mourner" : "great cross", 0, 0, o.upTo(4) * QUARTER, 1.25);
    }

    /** One tree, far older than all the others, on a hill of its own; those who lie round it look up to it. */
    private void oldTree(Frame f) {
        double y = f.y;
        f.shape(-13, -13, 13, 13, (x, z, h) -> {
            double d = Math.sqrt((x - f.x) * (x - f.x) + (z - f.z) * (z - f.z)) / 12;
            return d >= 1 ? h : y + 2.3 * Land.ease((1 - d) * 1.35);
        });
        f.put("dead tree 3", 0, 0, o.next() * 6, 1.75);
        int n = 8 + o.upTo(4);
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * (i + 0.3 * o.next()) / n;
            if (Math.abs(StrictMath.sin(t)) < 0.2 && StrictMath.cos(t) > 0) continue;
            f.grave(8.8 * StrictMath.sin(t), 8.8 * StrictMath.cos(t), t);
        }
        for (int i = 0; i < 3; i++) {
            double t = 0.9 + i * 2.1;
            f.put("lantern stone", 2.6 * StrictMath.sin(t), 2.6 * StrictMath.cos(t), t, 1);
        }
        f.put("thorns 1", 4.2, -3.0, 1, 1);
        f.put("thorns 2", -4.6, 2.2, 2, 1);
        f.way(1.8, 0, 3, 0.6, 8, 0, 15);
        f.door(0, 15);
    }

    /** Water that has risen: a way of planks goes over it. */
    private void marsh(Frame f) {
        double y = f.y, r = 9.5 + 2 * o.next();
        water(f.x, f.z, r, 0.62, y, 9);
        int n = (int) Math.ceil((2 * r + 3) / H);
        for (int i = 0; i < n; i++) f.put("plank way", 0, (i - (n - 1) / 2.0) * H, 0, 1, y);
        f.put("plank lantern", 0.95, 0.3 * r, Math.PI, 1, y);
        f.put("plank lantern", -0.95, -0.45 * r, 0, 1, y);
        double end = Math.max(15, n / 2.0 * H + 1);
        f.way(2, 0, (n / 2.0 - 0.3) * H, 0, end);
        f.way(2, 0, -(n / 2.0 - 0.3) * H, 0, -end);
        f.door(0, end);
        f.door(0, -end);
        for (int s = -1; s <= 1; s += 2) {
            f.put("dead tree " + (1 + o.upTo(4)), s * r * 0.62, s * r * 0.35, o.next() * 6, 0.9 + 0.3 * o.next());
            for (int i = 0; i < 4; i++) {
                double t = QUARTER * s + (i - 1.5) * 0.55, d = r * (0.95 + 0.25 * o.next());
                f.put(i % 2 == 0 ? "thorns 1" : "thorns 2", d * StrictMath.sin(t), d * StrictMath.cos(t), o.next() * 6, 0.9 + 0.4 * o.next());
            }
            f.put("headstone " + (1 + o.upTo(9)), s * r * 0.45, -s * r * 0.5, o.next() * 6, 1);
            f.put("headstone 4", s * r * 0.7, -s * r * 0.3, o.next() * 6, 1);
            f.put("menhir " + (1 + o.upTo(3)), s * r * 0.8, -s * r * 0.62, o.next() * 6, 1);
        }
        f.put("fallen tree", r * 0.45, r * 0.72, 0.6, 1);
    }

    /** What is left of a chapel: its walls as high as one's belt, its altar, on which somebody still lights candles. */
    private void foundations(Frame f) {
        int back = -7, front = 6;
        f.paving(-2, -6, 2, 0, f.y);
        for (int k = back; k < front; k += 2) {
            for (int s = -1; s <= 1; s += 2) {
                double luck = o.next();
                if (k == -3 && s > 0) continue;
                f.put("low wall " + (luck < 0.45 ? 1 : luck < 0.8 ? 2 : 3), s * 4 * H, (k + 1) * H, s * QUARTER, 1);
            }
        }
        for (int s = -1; s <= 1; s += 2) {
            f.put("low wall 1", s * H, back * H, 0, 1);
            f.put("low wall " + (1 + o.upTo(2)), s * 3 * H, back * H, 0, 1);
            f.put("low wall " + (2 + o.upTo(2)), s * 3 * H, front * H - H, 0, 1);
            for (int i = 0; i < 4; i++) f.put(o.next() < 0.75 ? "broken pillar" : "fallen slab", s * 5.1, -10.2 + 5.2 * i, o.upTo(4) * QUARTER, 1.15);
            f.put("crook lantern", s * 2.6, 11.7, s > 0 ? Math.PI : 0, 1);
        }
        f.put(o.next() < 0.7 ? "altar" : "king's tomb", 0, -11.2, 0, 1);
        for (int i = 0; i < 3; i++) f.put("bench" + (o.next() < 0.4 ? " broken" : ""), (i % 2 == 0 ? 1 : -1) * 1.9, -5.4 + i * 2.1, Math.PI + 0.2 * (o.next() - 0.5), 1);
        f.way(2.4, 0, 0, 0, 15.6);
        f.way(1.8, 4 * H - 3, -2 * H, 12.2, -2 * H);
        f.door(0, 15.6);
        f.door(12.2, -2 * H);
    }

    // ---- small ones

    /** Where one family lies. */
    private void family(Frame f) {
        double e = 2 * H;
        for (int d = 0; d < 4; d++) {
            f.put("railing post", (d % 2 == 0 ? 1 : -1) * e, (d < 2 ? 1 : -1) * e, 0, 1);
            if (d == 1) continue;
            if (d == 0) for (int s = -1; s <= 1; s += 2) f.railing(s * H, e, s * e, e);
            else if (d == 2) f.railing(-e, -e, e, -e);
        }
        f.railing(e, -e, e, e);
        f.railing(-e, -e, -e, e);
        f.put("railing gate", 0, e, 0, 1);
        f.put("chest tomb", -1.9, -1.0, 0, 1);
        f.put(o.next() < 0.5 ? "chest tomb" : "table tomb", 1.9, -1.0, 0, 1);
        f.put(o.next() < 0.5 ? "grave cross 4" : "obelisk", 0, -2.9, 0, 0.9);
        f.put("yew 2", -3.2, 3.0, 0, 0.8);
        f.put("yew 2", 3.2, 3.0, 0, 0.8);
        f.way(1.8, 0, 1, 0, 7);
        f.door(0, 7);
    }

    private void mausoleum(Frame f) {
        f.put("mausoleum", 0, -1.6, 0, 1);
        for (int s = -1; s <= 1; s += 2) f.put(o.next() < 0.6 ? "yew 1" : "great urn", s * 3.5, 1.2, o.next() * 6, 0.9);
        f.put("crook lantern", 1.7, 4.2, Math.PI, 1);
        f.way(2, 0, 1.4, 0, 6.8);
        f.door(0, 6.8);
    }

    /** They stand in a circle and look at a fire. */
    private void mourners(Frame f) {
        int n = 5 + o.upTo(2);
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * (i + 0.5) / n;
            f.put(o.next() < 0.8 ? "mourner" : "broken pillar", 3.7 * StrictMath.sin(t), 3.7 * StrictMath.cos(t), t + Math.PI, 1);
        }
        f.put("brazier", 0, 0, 0, 1.3);
        double[] m = {f.x(0, 0), f.z(0, 0)};
        land.trodden(m[0], m[1], 2.6);
        f.way(1.8, 0, 0, 0, 6.8);
        f.door(0, 6.8);
    }

    private void well(Frame f) {
        f.put("well", 0, -0.4, 0, 1);
        f.put("crates", -2.9, -1.6, 0.4, 1);
        f.put("barrel", 2.0, -2.3, 0, 1);
        f.put("crook lantern", 1.7, 1.6, 2.4, 1);
        double[] m = {f.x(0, 0), f.z(0, 0)};
        land.trodden(m[0], m[1], 2.4);
        f.way(1.8, 0, 0, 0, 5.8);
        f.door(0, 5.8);
    }

    private void shed(Frame f) {
        f.put("shed", 0, -2.2, 0, 1);
        f.put("cart", 3.6, 1.2, 0.5, 1);
        f.put("dug earth", -3.6, 1.0, 0.3, 0.8);
        f.put("crates", 3.2, -2.2, QUARTER, 1);
        f.yard(-3, -2, 3, 3, 1.4);
        f.way(2, 0, 1, 0, 6.8);
        f.door(0, 6.8);
    }

    private void dolmen(Frame f) {
        double y = f.y;
        land.shape(f.x - 6, f.z - 6, f.x + 6, f.z + 6, (x, z, h) -> {
            double d = Math.sqrt((x - f.x) * (x - f.x) + (z - f.z) * (z - f.z)) / 6;
            return d >= 1 ? h : y + 1.0 * Land.ease((1 - d) * 2);
        });
        f.put("dolmen", 0, 0, 0, 1.15);
        for (int i = 0; i < 6; i++) {
            double t = 0.52 + i * 1.047;
            if (o.next() < 0.75) f.put(o.next() < 0.2 ? "menhir fallen" : "menhir " + (1 + o.upTo(3)), 4.7 * StrictMath.sin(t), 4.7 * StrictMath.cos(t), t, 0.6 + 0.35 * o.next());
        }
        f.way(1.6, 0, 1.6, 0, 7.8);
        f.door(0, 7.8);
    }

    private void tables(Frame f) {
        for (int i = 0; i < 3; i++) f.put(o.next() < 0.7 ? "table tomb" : "chest tomb", -3.2 + 3.2 * i, -0.8 + 0.3 * (i % 2), 0.12 * (o.next() - 0.5), 1);
        f.put("grave cross " + (1 + o.upTo(4)), -1.6, -3.0, 0, 1);
        f.put("grave cross " + (1 + o.upTo(4)), 1.6, -2.9, 0, 1);
        f.put("grave light", -3.2, 0.9, 0, 1);
        f.put("grave light", 0.4, 1.1, 0, 1);
        f.put("thorns 2", 4.2, 2.2, 0, 1);
        f.door(0, 5.6);
    }

    private void yews(Frame f) {
        f.put(o.next() < 0.5 ? "obelisk" : "mourner", 0, 0, 0, 1.1);
        for (int i = 0; i < 6; i++) {
            double t = 0.52 + i * 1.047;
            f.put(o.next() < 0.5 ? "yew 1" : "yew 2", 4.0 * StrictMath.sin(t), 4.0 * StrictMath.cos(t), o.next() * 6, 0.85 + 0.25 * o.next());
        }
        f.way(1.6, 0, 1, 0, 6.8);
        f.door(0, 6.8);
    }

    private void pond(Frame f) {
        double r = 4 + 1.4 * o.next();
        water(f.x, f.z, r, 0.45, f.y, 3.5);
        f.put("dead tree " + (1 + o.upTo(4)), -r * 0.9, -r * 0.5, o.next() * 6, 0.95);
        for (int i = 0; i < 6; i++) {
            double t = i * 1.047 + 0.4 * o.next(), d = r * (0.95 + 0.2 * o.next());
            f.put(o.next() < 0.6 ? "thorns 2" : "menhir fallen", d * StrictMath.sin(t), d * StrictMath.cos(t), o.next() * 6, 0.6 + 0.4 * o.next());
        }
        f.put("lantern stone", r * 1.05, r * 0.5, 0, 1);
        f.door(0, 8);
    }

    private void pyramid(Frame f) {
        f.put("pyramid", 0, -1.4, 0, 1);
        for (int s = -1; s <= 1; s += 2) f.put(o.next() < 0.5 ? "guardian" : "great urn", s * 2.6, 3.4, 0, 1);
        f.way(2, 0, 2, 0, 7.8);
        f.door(0, 7.8);
    }

    private void rotunda(Frame f) {
        f.put("rotunda", 0, 0, 0, 1);
        double[] m = {f.x(0, 0), f.z(0, 0)};
        land.trodden(m[0], m[1], 4.0);
        for (int i = 0; i < 4; i++) f.put(o.next() < 0.6 ? "yew 2" : "great urn", (i % 2 == 0 ? 1 : -1) * 4.2, (i < 2 ? 1 : -1) * 4.2, 0, 0.9);
        f.door(0, 7);
    }

    /** A light for the dead, that is seen from afar. */
    private void beacon(Frame f) {
        f.put("lantern of the dead", 0, 0, 0, 1);
        for (int i = 0; i < 6; i++) if (i != 1 && i != 4) f.grave((i % 3 - 1) * 3.4, i < 3 ? 3.0 : -3.6, 0);
        double[] m = {f.x(0, 0), f.z(0, 0)};
        land.trodden(m[0], m[1], 1.8);
        f.way(1.8, 0, 1, 0, 6.8);
        f.door(0, 6.8);
    }

    private void cart(Frame f) {
        f.put("cart", -1.4, 0.2, 0.9, 1);
        f.put("coffins", 1.4, -0.6, 0.15, 1);
        f.put("coffin broken", 2.0, 1.9, 1.9, 1);
        f.put("lantern stone", -0.4, 2.2, 0, 1);
        f.put("spades", -2.9, 1.6, 0, 1);
        f.door(0, 5.7);
    }

    /** Three graves nobody has filled in yet. */
    private void open(Frame f) {
        for (int i = -1; i <= 1; i++) {
            if (i == 0 || o.next() < 0.7) f.open(i * 4.2, 0, 0);
            f.put(o.next() < 0.5 ? "grave cross 3" : "headstone " + (1 + o.upTo(9)), i * 4.2, -1.8, 0, 1);
            if (i < 1) f.put("dug earth", i * 4.2 + 2.1, -0.2, 0, 0.85);
        }
        f.put("lantern stone", 0.4, 3.0, 0, 1);
        f.yard(-5.5, -2, 5.5, 3.2, 1);
        f.way(2, 0, 2, 0, 6);
        f.door(0, 6);
    }

    /** A corner of some building, and what grows in it now. */
    private void corner(Frame f) {
        f.put("low wall 1", -H, -2 * H, 0, 1);
        f.put("low wall 2", H, -2 * H, 0, 1);
        f.put("low wall 1", -2 * H, -H, QUARTER, 1);
        f.put("low wall 3", -2 * H, H, QUARTER, 1);
        f.put("dead tree " + (1 + o.upTo(4)), -1.6, -1.2, o.next() * 6, 0.8);
        f.put("rubble 3", 1.8, -2.2, 0, 1);
        f.put("rubble 2", 3.4, 0.4, 1, 1);
        f.put("thorns 1", -2.6, 2.0, 0, 1);
        f.put("fallen slab", 1.2, 1.4, 0.7, 1);
        f.door(0, 6.8);
    }

    // ---- water and mud

    /** A hollow with water in it: {@code r} metres across to each side, more or less; {@code deep} in its middle; the ground round it is {@code y} high. */
    void water(double cx, double cz, double r, double deep, double y, double soft) {
        int which = 100 + pools++;
        double far = r * 1.35 + soft;
        // (its shore runs in and out)
        Land.Lie edge = (x, z) -> r * (0.72 + 0.60 * o.noise(x, z, Math.max(3.2, r * 0.7), which)), in = (x, z) -> edge.at(x, z) - Math.sqrt((x - cx) * (x - cx) + (z - cz) * (z - cz));
        land.shape(cx - far, cz - far, cx + far, cz + far, (x, z, h) -> {
            double d = in.at(x, z), e = edge.at(x, z);
            return d <= 0 ? y + (h - y) * Land.ease(-d / soft) : y - (deep + 0.10) * Land.ease(d / e * Math.max(1.4, e / 2.2));
        });
        land.pool(cx - far, cz - far, cx + far, cz + far, y - 0.10, in);
        land.trodden(cx, cz, r * 0.95);
    }

    private int pools;

    /** Ground that one sinks into, in a foul room: across the ways too, for it is to be in the way. */
    void wet() {
        if (swamp != null) return;
        Site.Size s = o.site.size();
        int n = s.field() ? 6 : s == Site.Size.STADIUM ? 20 : 60;
        if (!o.site.foul()) n /= 6;
        for (int i = 0; i < n; i++) {
            double r = o.site.foul() ? 2.6 + 3.6 * o.next() : 1.8 + 1.6 * o.next(), e = o.half - 8 - r;
            for (int t = 0; t < 12; t++) {
                double x = (2 * o.next() - 1) * e, z = (2 * o.next() - 1) * e, near = 1e9;
                for (Frame f : all) {
                    double[] b = f.box(f.idea.u0, f.idea.w0, f.idea.u1, f.idea.w1);
                    near = Math.min(near, Math.max(Math.max(b[0] - x, x - b[2]), Math.max(b[1] - z, z - b[3])));
                }
                for (Layout.Gate g : o.gates) near = Math.min(near, Math.sqrt((x - g.x()) * (x - g.x()) + (z - g.z()) * (z - g.z())) - 9);
                if (near < r * 1.35 + 2.5) continue;
                double y = 1e9;
                for (int k = 0; k < 8; k++) y = Math.min(y, land.lie(x + r * StrictMath.sin(k * 0.7854), z + r * StrictMath.cos(k * 0.7854)));
                water(x, z, r, 0.28 + 0.12 * o.next(), y + 0.15, 4);
                break;
            }
        }
    }

    // ---- what is along the ways, and between them

    void beside(List<double[]> ways) {
        Site.Size s = o.site.size();
        double apart = s.field() ? 12 : s == Site.Size.STADIUM ? 18 : 27;
        List<double[]> hang = new ArrayList<>();
        for (double[] w : ways) {
            double gone = apart * (0.2 + 0.5 * o.next()), wet = 4 + 6 * o.next();
            int side = o.upTo(2) * 2 - 1;
            for (int i = 0; i + 3 < w.length; i += 2) {
                double dx = w[i + 2] - w[i], dz = w[i + 3] - w[i + 1], l = Math.sqrt(dx * dx + dz * dz);
                if (l < 1e-6) continue;
                gone += l;
                wet += l;
                double mx = (w[i] + w[i + 2]) / 2, mz = (w[i + 1] + w[i + 3]) / 2;
                if (gone > apart) {
                    boolean near = false;
                    for (double[] h : hang) near |= (h[0] - mx) * (h[0] - mx) + (h[1] - mz) * (h[1] - mz) < apart * apart * 0.36;
                    if (near) {
                        gone = apart * 0.6;
                        continue;
                    }
                    for (int t = 0; t < 2; t++, side = -side) {
                        double x = mx + side * dz / l * 1.95, z = mz - side * dx / l * 1.95;
                        if (swamp != null && land.height(x, z) < 0.08) continue;
                        // (its light hangs over the way)
                        if (!stand(o.next() < 0.8 ? "crook lantern" : "lantern stone", x, z, StrictMath.atan2(-dx * side, -dz * side), 1, 0.1)) continue;
                        hang.add(new double[]{x, z});
                        gone = 0;
                        side = -side;
                        break;
                    }
                }
                if (wet > 12) {
                    wet = 0;
                    boolean gate = false;
                    for (Layout.Gate g : o.gates) gate |= (g.x() - mx) * (g.x() - mx) + (g.z() - mz) * (g.z() - mz) < 49;
                    if (swamp == null && !gate && o.next() < 0.40) puddle(mx, mz);
                }
            }
        }
        for (Outdoors.End e : o.ends) {
            if (e.place() < 0 && o.next() < 0.4) stand("signpost", e.x() + 2.6 * (o.next() - 0.5) + 1.9, e.z() + 2.6 * (o.next() - 0.5) + 1.9, o.next() * 6, 1, 0.2);
        }
    }

    /** Water in a rut, where the ground is level enough for it. */
    private void puddle(double x, double z) {
        double low = 1e9, high = -1e9;
        for (int i = 0; i < 9; i++) {
            double h = land.height(x + (i % 3 - 1) * 0.9, z + (i / 3 - 1) * 0.9);
            low = Math.min(low, h);
            high = Math.max(high, h);
        }
        if (high - low > 0.13) return;
        o.put(new Layout.Copy("puddle " + (1 + o.upTo(3)), x, low + 0.35 * (high - low), z, o.next() * 6.28, 0.55 + 0.45 * o.next(), false, 0));
    }

    /** One grave: its stone, looking {@code yaw}, at (x, z), and what covers it before that; {@code anyway}: whatever stands there. False: there was no room. */
    private boolean grave(double x, double z, double yaw, boolean anyway) {
        double what = o.next(), over = o.next(), size = 0.88 + 0.26 * o.next(), lean = yaw + 0.16 * (o.next() - 0.5);
        double fx = StrictMath.sin(yaw), fz = StrictMath.cos(yaw), mx = x + 1.32 * fx, mz = z + 1.32 * fz;
        if (what > 0.955) return stand("chest tomb", mx, mz, yaw, 0.9, 0.3);
        if (what > 0.93) return stand("table tomb", mx, mz, yaw, 1, 0.3);
        String stone = what < 0.17 ? "grave cross " + (1 + o.upTo(4)) : what < 0.19 ? "broken pillar" : "headstone " + (1 + o.upTo(9));
        if (!stand(stone, x, z, lean, size, anyway ? 0 : 0.3)) return false;
        if (over < 0.16) {
            if (stand("mound " + (1 + o.upTo(3)), mx + 0.1 * fx, mz + 0.1 * fz, yaw, 0.95, 0) && o.next() < 0.5) o.graves.add(new double[]{mx, land.height(mx, mz), mz, yaw});
        } else if (over < 0.26) stand("kerb", mx, mz, yaw, 1, 0);
        else if (over < 0.36) stand("ledger stone", mx, mz, yaw, 1, 0);
        double light = o.next();
        if (light < (o.site.size().field() ? 0.09 : 0.03)) stand("grave light", x + 0.42 * fx + 0.2 * fz, z + 0.42 * fz - 0.2 * fx, yaw, 1, 0);
        return true;
    }

    /** What is left of the room: fields of graves, meadows, thickets. */
    void fill() {
        filling = true;
        Site.Size s = o.site.size();
        double g = s.field() ? 7.6 : s == Site.Size.STADIUM ? 9.5 : 13;
        int n = (int) Math.floor((2 * o.half - 6) / g);
        double from = -n * g / 2;
        for (int k = 0; k < n; k++) {
            for (int i = 0; i < n; i++) {
                double x = from + (i + 0.25 + 0.5 * o.next()) * g, z = from + (k + 0.25 + 0.5 * o.next()) * g, t = o.noise(x, z, s.field() ? 27 : 42, 85), luck = o.next();
                if (swamp != null) {
                    swamp.fill(x, z);
                    continue;
                }
                if (land.trodden(x, z) > 0.8) continue;
                if (ruins != null && ruins.fill(x, z, t)) continue;
                double yaw = Math.floor(o.noise(x, z, 60, 86) * 7.99) * QUARTER + 0.24 * (o.noise(x, z, 18, 87) - 0.5);
                if (t < 0.52) rows(x, z, yaw, g);
                else if (t < 0.60 || luck < 0.2) loose(x, z);
                else if (t > 0.68) thicket(x, z);
                else if (luck < 0.65) stand("dead tree " + (1 + o.upTo(4)), x, z, o.next() * 6.28, 0.8 + 0.45 * o.next(), 0.5);
                else stand("thorns " + (1 + o.upTo(2)), x, z, o.next() * 6.28, 0.8 + 0.6 * o.next(), 0);
            }
        }
        if (swamp != null) swamp.reeds(s.field() ? 190 : s == Site.Size.STADIUM ? 560 : 1500);
    }

    private void rows(double x, double z, double yaw, double g) {
        int across = 2 + o.upTo((int) (g / 2.4)), deep = g > 9 ? 2 + o.upTo(2) : 2;
        double fx = StrictMath.sin(yaw), fz = StrictMath.cos(yaw);
        for (int r = 0; r < deep; r++) {
            for (int c = 0; c < across; c++) {
                if (o.next() < 0.14) continue;
                double a = (c - (across - 1) / 2.0) * 1.95 + 0.16 * (o.next() - 0.5), b = (r - (deep - 1) / 2.0) * 3.5 - 0.7;
                grave(x + a * fz + b * fx, z - a * fx + b * fz, yaw, false);
            }
        }
        if (o.next() < 0.3) stand("yew " + (1 + o.upTo(2)), x + (across / 2.0 + 0.6) * 1.95 * fz, z - (across / 2.0 + 0.6) * 1.95 * fx, o.next() * 6.28, 0.8 + 0.3 * o.next(), 0.5);
    }

    private void loose(double x, double z) {
        int n = 1 + o.upTo(3);
        for (int i = 0; i < n; i++) {
            double t = o.next() * 6.283, r = 2.4 * i, what = o.next();
            String p = what < 0.3 ? "menhir " + (1 + o.upTo(3)) : what < 0.42 ? "menhir fallen" : what < 0.55 ? "broken pillar" : what < 0.62 ? "obelisk" : what < 0.72 ? "fallen slab" : what < 0.8 ? "tree stump" : "headstone 4";
            stand(p, x + r * StrictMath.sin(t), z + r * StrictMath.cos(t), o.next() * 6.283, 0.8 + 0.35 * o.next(), 0.4);
        }
    }

    private void thicket(double x, double z) {
        int n = 2 + o.upTo(3);
        for (int i = 0; i < n; i++) {
            double t = o.next() * 6.283, r = 1.7 + 2.2 * Math.sqrt(o.next());
            double px = x + r * StrictMath.sin(t), pz = z + r * StrictMath.cos(t);
            if (o.next() < 0.88) stand("dead tree " + (1 + o.upTo(4)), px, pz, o.next() * 6.283, 0.75 + 0.55 * o.next(), 0.5);
            else stand("fallen tree", px, pz, o.next() * 6.283, 0.9, 0.4);
        }
        for (int i = 0; i < 3; i++) stand("thorns " + (1 + o.upTo(2)), x + 8 * (o.next() - 0.5), z + 8 * (o.next() - 0.5), o.next() * 6.283, 0.8 + 0.7 * o.next(), 0);
        if (o.next() < 0.3) stand("tree stump", x, z, o.next() * 6, 0.9, 0.3);
    }

    // ---- beyond the wall

    /** What one sees over the wall: more of the same, and houses with light in them on the next hills. */
    void beyond() {
        Site.Size s = o.site.size();
        int trees = o.spans <= 24 ? 90 : s == Site.Size.STADIUM ? 170 : 300, stones = trees * 2, lights = o.spans <= 24 ? 14 : 22, houses = o.spans <= 24 ? 5 : 9;
        if (swamp != null) {
            // (one does not see far there)
            for (int i = 0; i < trees; i++) far(Swamp.BEYOND[o.upTo(Swamp.BEYOND.length)], 3 + 34 * o.next(), 0.85 + 0.4 * o.next(), o.next() * 6.283);
            for (int i = 0; i < lights; i++) far("crook lantern", 6 + 24 * o.next(), 1.1, o.next() * 6.283);
            return;
        }
        for (int i = 0; i < trees; i++) far(o.next() < 0.8 ? "dead tree " + (1 + o.upTo(4)) : "yew " + (1 + o.upTo(2)), 3 + 95 * StrictMath.pow(o.next(), 1.3), 0.85 + 0.5 * o.next(), o.next() * 6.283);
        for (int i = 0; i < stones; i++) far(o.next() < 0.8 ? "headstone " + (1 + o.upTo(9)) : "grave cross " + (1 + o.upTo(4)), 8 + 45 * o.next(), 1 + 0.3 * o.next(), o.next() * 6.283);
        for (int i = 0; i < lights; i++) far("crook lantern", 12 + 60 * o.next(), 1.2, o.next() * 6.283);
        for (int i = 0; i < 11; i++) {
            // (and far off, on the hills after those, the next places)
            double t = (i + 0.7 * o.next()) * 2 * Math.PI / 11, d = o.half + 150 + 230 * o.next(), sin = StrictMath.sin(t), cos = StrictMath.cos(t), size = 0.9 + (d - o.half) / 190, y = 1e9;
            // (each is a row of buildings, and none of them may hang in the air where the hill falls away: their walls go down three metres, as large as they are)
            for (int e = -2; e <= 2; e++) y = Math.min(y, land.hill(d * sin + 10.5 * e * size * cos, d * cos - 10.5 * e * size * sin));
            o.beyond.add(new Layout.Copy("far " + (1 + o.upTo(6)), d * sin, y + 1.5 * size, d * cos, t + Math.PI, size, o.next() < 0.5, 0.5));
        }
        if (ruins != null) for (int i = 0; i < houses * 5; i++) far(Ruins.BEYOND[o.upTo(Ruins.BEYOND.length)], 6 + 60 * o.next(), 1, o.next() * 6.283);
        for (int i = 0; i < houses; i++) far(new String[]{"chapel", "mausoleum", "pyramid", "rotunda", "lantern of the dead", "obelisk"}[o.upTo(6)], 34 + 45 * o.next(), 1.1, o.upTo(4) * QUARTER);
    }

    private void far(String piece, double off, double size, double yaw) {
        int side = o.upTo(4);
        double along = (2 * o.next() - 1) * (o.half + 0.8 * off), out = o.half + off;
        double x = side == 0 ? along : side == 1 ? out : side == 2 ? along : -out, z = side == 0 ? -out : side == 1 ? along : side == 2 ? out : along;
        o.beyond.add(new Layout.Copy(piece, x, land.beyond(x, z) - 0.05, z, yaw, size, o.next() < 0.5, o.next()));
    }
}
