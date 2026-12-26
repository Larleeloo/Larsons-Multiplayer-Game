package com.larsons.game.mp;

import com.larsons.game.g3d.world.Outline;
import com.larsons.game.gfx.PixelData;
import com.larsons.game.gfx.Texture;
import com.larsons.game.shooter.Ammo;
import com.larsons.game.shooter.Gun;
import com.larsons.game.shooter.Item;
import com.larsons.game.ui.Ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The symbols on the looter-shooter's screen. What can be in a slot of the bag, the kinds of ammo, coins and what else is in a list are
 * drawn here, flat and plain, white to be given their colour; a gun is shown as it looks from its side ({@link ShooterProps#side}), so that
 * one knows it again. Each is drawn once, when it is first asked for.
 */
final class ShooterIcons {

    /** What has a symbol besides items and guns. */
    enum Sign { KINETIC, FIRE, ICE, ELECTRIC, COIN, BAG, SHOVE, DASH, TOKEN, TICKET, PRIZE }

    /** How large a symbol is drawn, and how many guns' are kept. */
    private static final int SIZE = 128, KEPT = 120;

    /** A symbol: what has its colour, and what of it has not (null: nothing). */
    private record Icon(Texture tinted, Texture plain) {
        void close() {
            tinted.close();
            if (plain != null) plain.close();
        }
    }

    private final Map<Item, Icon> items = new EnumMap<>(Item.class);
    private final Map<Sign, Icon> signs = new EnumMap<>(Sign.class);
    private final Map<Gun, Texture> guns = new LinkedHashMap<>(16, 0.75f, true);
    /** What guns look like; null: it is not known yet. */
    private ShooterProps props;

    /** From now on guns look like these (null: like nothing). */
    void of(ShooterProps props) {
        this.props = props;
        for (Texture t : guns.values()) t.close();
        guns.clear();
    }

    void close() {
        of(null);
        items.values().forEach(Icon::close);
        signs.values().forEach(Icon::close);
        items.clear();
        signs.clear();
    }

    /** The symbol of {@code i}, {@code size} high and wide about (cx, cy), in its colour, so plainly. */
    void item(Ui ui, Item i, float cx, float cy, float size, float alpha) {
        draw(ui, items.computeIfAbsent(i, k -> made(k)), cx, cy, size, ShooterHud.colour(i.rgb), alpha);
    }

    void ammo(Ui ui, Ammo k, float cx, float cy, float size, float alpha) {
        sign(ui, Sign.values()[k.ordinal()], cx, cy, size, ShooterHud.colour(k.rgb), alpha);
    }

    void sign(Ui ui, Sign s, float cx, float cy, float size, float[] colour, float alpha) {
        draw(ui, signs.computeIfAbsent(s, k -> made(k)), cx, cy, size, colour, alpha);
    }

    private static void draw(Ui ui, Icon i, float cx, float cy, float size, float[] c, float alpha) {
        ui.image(i.tinted, cx - size / 2, cy - size / 2, size, size, new float[]{c[0], c[1], c[2], alpha});
        if (i.plain != null) ui.image(i.plain, cx - size / 2, cy - size / 2, size, size, new float[]{1, 1, 1, alpha});
    }

    /** {@code g} from its left side in the middle of a box, as large as it fits. */
    void gun(Ui ui, Gun g, float x, float y, float w, float h, float[] c) {
        if (props == null) return;
        Texture t = guns.get(g);
        if (t == null) {
            Outline.Picture p = props.side(g);
            guns.put(g, t = Texture.upload(PixelData.of(p.argb(), p.wide(), p.high()), false));
            if (guns.size() > KEPT) {
                var first = guns.entrySet().iterator();
                first.next().getValue().close();
                first.remove();
            }
        }
        float k = Math.min(w / t.width(), h / t.height()), gw = t.width() * k, gh = t.height() * k;
        ui.image(t, x + (w - gw) / 2, y + (h - gh) / 2, gw, gh, c);
    }

    // ------------------------------------------------------------------------------------------------ how they are drawn

    /** A sheet to draw a symbol on, a hundred units high and wide. */
    private static final class Sheet {
        final BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        final Graphics2D g = image.createGraphics();
        boolean used;

        Sheet() {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.scale(SIZE / 100.0, SIZE / 100.0);
            g.setColor(Color.WHITE);
        }

        Sheet colour(int rgb) {
            g.setColor(new Color(rgb));
            return this;
        }

        /** How plain what comes next is, 0 to 1. */
        Sheet faint(double alpha) {
            Color c = g.getColor();
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * alpha)));
            return this;
        }

        Sheet fill(Shape s) {
            g.fill(s);
            used = true;
            return this;
        }

        Sheet line(Shape s, double thick) {
            g.setStroke(new BasicStroke((float) thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
            used = true;
            return this;
        }

        /** Take {@code s} out of what is drawn. */
        Sheet cut(Shape s) {
            g.setComposite(AlphaComposite.Clear);
            g.fill(s);
            g.setComposite(AlphaComposite.SrcOver);
            return this;
        }

        Sheet cut(Shape s, double thick) {
            return cut(new BasicStroke((float) thick, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(s));
        }

        Texture done() {
            g.dispose();
            return used ? Texture.upload(PixelData.of(image), false) : null;
        }
    }

    /** What of a symbol has its colour, and what is white or has colours of its own. */
    private interface Drawn {
        void on(Sheet tinted, Sheet plain);
    }

    private static Icon icon(Drawn d) {
        Sheet a = new Sheet(), b = new Sheet();
        d.on(a, b);
        return new Icon(a.done(), b.done());
    }

    private static Icon made(Sign s) {
        return icon((t, p) -> {
            switch (s) {
                case KINETIC -> t.fill(bullet());
                case FIRE -> t.fill(flame());
                case ICE -> t.line(flake(), 7.5);
                case ELECTRIC -> t.fill(bolt());
                case COIN -> {
                    t.fill(disc(50, 50, 40)).cut(disc(50, 50, 31), 4.5);
                    t.cut(part(skull(), 0.46, 50, 51));
                }
                case BAG -> {
                    t.line(path("M 34 34 C 34 8, 66 8, 66 34"), 7).fill(path("M 20 36 L 80 36 L 87 84 Q 87 92 79 92 L 21 92 Q 13 92 13 84 Z"));
                    t.cut(path("M 50 50 L 50 78 M 36 64 L 64 64"), 8);
                }
                case SHOVE -> {
                    // an open hand, from its side, and what it pushes away
                    t.fill(path("M 10 40 L 40 40 L 40 26 Q 40 20 46 20 Q 52 20 52 26 L 52 74 Q 52 80 46 80 Q 40 80 40 74 L 40 60 L 10 60 Z"));
                    t.line(path("M 64 32 L 64 68 M 77 24 L 77 76 M 90 16 L 90 84"), 6.5);
                }
                // what there is to win at the arcade's cabinets: tokens, tickets and prizes
                case TOKEN -> t.fill(disc(50, 50, 42)).cut(disc(50, 50, 33), 4).cut(star(50, 51, 25));
                case TICKET -> {
                    t.fill(path("M 6 26 L 94 26 L 94 40 Q 82 50 94 60 L 94 74 L 6 74 L 6 60 Q 18 50 6 40 Z"));
                    t.cut(path("M 68 34 L 68 39 M 68 47.5 L 68 52.5 M 68 61 L 68 66"), 4.5).cut(star(40, 51, 14));
                }
                case PRIZE -> {
                    t.fill(box(14, 46, 72, 46, 4)).fill(box(8, 28, 84, 15, 3)).cut(box(45, 28, 10, 64, 0));
                    t.line(path("M 50 27 C 40 6, 22 6, 24 17 C 25 25, 40 27, 50 27 C 60 27, 75 25, 76 17 C 78 6, 60 6, 50 27"), 6);
                }
                case DASH -> t.fill(chevron(38)).fill(chevron(66)).line(path("M 8 34 L 24 34 M 2 50 L 20 50 M 8 66 L 24 66"), 6);
            }
        });
    }

    private static Icon made(Item i) {
        return icon((t, p) -> {
            switch (i) {
                case HEALTH -> t.fill(box(37, 12, 26, 76, 6)).fill(box(12, 37, 76, 26, 6));
                case SHIELD -> {
                    Path2D s = path("M 50 7 C 61 15, 75 19, 88 19 L 88 48 C 88 71, 70 86, 50 95 C 30 86, 12 71, 12 48 L 12 19 C 25 19, 39 15, 50 7 Z");
                    t.fill(s);
                    Area left = new Area(s);
                    left.intersect(new Area(new Rectangle2D.Double(0, 0, 50, 100)));
                    p.faint(0.28).fill(left);
                }
                case SPEED -> t.line(path("M 18 18 L 48 50 L 18 82 M 50 18 L 80 50 L 50 82"), 14);
                case JUMP -> {
                    // a spring, and the way it throws one
                    t.line(path("M 24 92 L 76 92 M 28 84 L 72 74 L 28 64 L 72 54 L 28 44"), 7.5);
                    p.fill(path("M 50 4 L 76 32 L 59 32 L 59 42 L 41 42 L 41 32 L 24 32 Z"));
                }
                case RELOAD -> {
                    t.line(new Arc2D.Double(16, 16, 68, 68, 20, 128, Arc2D.OPEN), 10).line(new Arc2D.Double(16, 16, 68, 68, 200, 128, Arc2D.OPEN), 10);
                    t.fill(turned("M -19 -4 L 15 -4 L -2 21 Z", 84.5, 41, -4)).fill(turned("M -19 -4 L 15 -4 L -2 21 Z", 15.5, 59, 176));
                    p.fill(part(bullet(), 0.44, 50, 50));
                }
                case DAMAGE -> {
                    AffineTransform turn = AffineTransform.getRotateInstance(Math.PI / 4, 50, 50);
                    t.fill(turn.createTransformedShape(path("M 50 -8 L 60 10 L 58 62 L 42 62 L 40 10 Z")));
                    t.cut(turn.createTransformedShape(path("M 50 8 L 50 58")), 3.2);
                    p.fill(turn.createTransformedShape(box(28, 62, 44, 8.5, 4))).fill(turn.createTransformedShape(box(45, 68, 10, 28, 3))).fill(turn.createTransformedShape(disc(50, 100, 7.5)));
                }
                case ELEMENT -> {
                    // a drop of each of the four
                    for (int k = 0; k < 4; k++) {
                        AffineTransform turn = AffineTransform.getRotateInstance(k * Math.PI / 2, 50, 50);
                        p.colour(Ammo.of(k).rgb).fill(turn.createTransformedShape(path("M 50 42 C 42 30, 34 26, 34 18 C 34 -1, 66 -1, 66 18 C 66 26, 58 30, 50 42 Z")));
                    }
                    t.fill(disc(50, 50, 5.5));
                }
                case AUTO_AIM -> {
                    t.line(disc(50, 50, 29), 7.5).line(path("M 50 6 L 50 34 M 50 66 L 50 94 M 6 50 L 34 50 M 66 50 L 94 50"), 7.5);
                    p.fill(disc(50, 50, 6.5));
                }
                case BLAST, FIRE, ICE, ELECTRIC, KINETIC -> {
                    // the ball of it, what is in it, its neck, its lever and its ring
                    t.fill(disc(46, 61, 34));
                    switch (i) {
                        case FIRE -> t.cut(part(flame(), 0.52, 46, 60));
                        case ICE -> t.cut(part(flake(), 0.50, 46, 61), 5.5);
                        case ELECTRIC -> t.cut(part(bolt(), 0.54, 46, 61));
                        case KINETIC -> t.cut(part(bullet(), 0.50, 46, 61));
                        default -> t.cut(path("M 14 54 Q 46 66 78 54 M 14 71 Q 46 83 78 71 M 34 28 Q 27 61 34 94 M 58 28 Q 65 61 58 94"), 3.6);
                    }
                    p.fill(box(34, 14, 24, 15, 4)).line(path("M 56 18 Q 76 20 82 42"), 6.5).line(disc(74, 14, 9), 4.6);
                }
            }
        });
    }

    // ---- shapes

    /** A cartridge that stands. */
    private static Shape bullet() {
        Area a = new Area(path("M 50 4 C 62 15, 68 28, 68 42 L 32 42 C 32 28, 38 15, 50 4 Z"));
        a.add(new Area(box(30, 47, 40, 36, 2)));
        a.add(new Area(box(26, 87, 48, 9, 3)));
        return a;
    }

    private static Shape flame() {
        Area a = new Area(path("M 54 3 C 58 20, 82 34, 82 62 C 82 84, 67 97, 50 97 C 33 97, 18 84, 18 62 C 18 48, 26 40, 31 29 C 35 36, 37 41, 40 43 C 44 32, 42 16, 54 3 Z"));
        a.subtract(new Area(path("M 51 52 C 53 62, 64 67, 64 78 C 64 87, 57 91, 50 91 C 43 91, 36 87, 36 78 C 36 71, 41 68, 43 62 C 46 64, 47 66, 48 66 C 50 62, 49 57, 51 52 Z")));
        return a;
    }

    /** The lines of a snowflake. */
    private static Shape flake() {
        Path2D all = new Path2D.Double();
        for (int i = 0; i < 6; i++) {
            all.append(AffineTransform.getRotateInstance(i * Math.PI / 3, 50, 50).createTransformedShape(path("M 50 50 L 50 7 M 50 24 L 38 13 M 50 24 L 62 13")), false);
        }
        return all;
    }

    private static Shape bolt() {
        return path("M 60 3 L 20 56 L 46 56 L 38 97 L 80 42 L 53 42 Z");
    }

    private static Shape skull() {
        Area a = new Area(disc(50, 42, 36));
        a.add(new Area(box(33, 60, 34, 32, 5)));
        a.subtract(new Area(disc(35, 46, 10)));
        a.subtract(new Area(disc(65, 46, 10)));
        a.subtract(new Area(path("M 50 56 L 56 67 L 44 67 Z")));
        a.subtract(new Area(new Rectangle2D.Double(43, 78, 3.5, 16)));
        a.subtract(new Area(new Rectangle2D.Double(53.5, 78, 3.5, 16)));
        return a;
    }

    private static Shape chevron(double x) {
        return path("M " + (x - 8) + " 16 L " + (x + 6) + " 16 L " + (x + 30) + " 50 L " + (x + 6) + " 84 L " + (x - 8) + " 84 L " + (x + 14) + " 50 Z");
    }

    /** A star with five points, {@code r} to the tip of one. */
    private static Shape star(double x, double y, double r) {
        Path2D p = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double t = i * Math.PI / 5, far = i % 2 == 0 ? r : r * 0.44, px = x + far * Math.sin(t), py = y - far * Math.cos(t);
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.closePath();
        return p;
    }

    private static Shape disc(double x, double y, double r) {
        return new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
    }

    private static Shape box(double x, double y, double w, double h, double r) {
        return new RoundRectangle2D.Double(x, y, w, h, 2 * r, 2 * r);
    }

    /** {@code s}, which is a hundred high and wide, so much smaller about (x, y). */
    private static Shape part(Shape s, double scale, double x, double y) {
        AffineTransform t = AffineTransform.getTranslateInstance(x, y);
        t.scale(scale, scale);
        t.translate(-50, -50);
        return t.createTransformedShape(s);
    }

    /** ... drawn about nought, turned by so many degrees, at (x, y). */
    private static Shape turned(String path, double x, double y, double degrees) {
        AffineTransform t = AffineTransform.getTranslateInstance(x, y);
        t.rotate(Math.toRadians(degrees));
        return t.createTransformedShape(path(path));
    }

    /** Moves (M), lines (L) and curves (Q, C) and the way back (Z), as they are written in pictures on the web. */
    private static Path2D path(String says) {
        Path2D p = new Path2D.Double();
        String[] w = says.trim().split("[\\s,]+");
        char what = 'M';
        for (int i = 0; i < w.length; ) {
            if (Character.isLetter(w[i].charAt(0))) what = w[i++].charAt(0);
            int n = switch (what) {
                case 'Q' -> 4;
                case 'C' -> 6;
                case 'Z' -> 0;
                default -> 2;
            };
            double[] v = new double[n];
            for (int k = 0; k < n; k++) v[k] = Double.parseDouble(w[i++]);
            switch (what) {
                case 'M' -> p.moveTo(v[0], v[1]);
                case 'L' -> p.lineTo(v[0], v[1]);
                case 'Q' -> p.quadTo(v[0], v[1], v[2], v[3]);
                case 'C' -> p.curveTo(v[0], v[1], v[2], v[3], v[4], v[5]);
                default -> p.closePath();
            }
        }
        return p;
    }
}
