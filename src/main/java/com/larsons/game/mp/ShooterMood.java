package com.larsons.game.mp;

import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Site;

import java.util.List;
import java.util.Map;

/**
 * The air and the light of a room that is put together out of the kit: how much one sees, its haze and its fog, what of the sky comes in, what the
 * years have made of its stone, and the colour of its one cold light. Two rooms of the same pieces are to feel like two places, and the
 * same room has the same mood on every computer, for it goes by the room's own number. {@code cold}: that light's colour (null: under the sky, where
 * windows are lit from within); {@code colds}, {@code fires}: how strong that is, and how strong fires burn.
 */
record ShooterMood(Map<String, Object> air, double[] cold, double colds, double fires) {

    /** What the stone is like: its tint; how much wetter, mossier and dustier than plain; the cold light's colour. */
    private record Stone(double red, double green, double blue, double wet, double moss, double dust, double... cold) {}

    private static final double[] MOON = {0.46, 0.66, 1.0};
    private static final Stone[] STONES = {
            new Stone(1.00, 1.00, 1.00, 0.00, 0.00, 0.00, MOON),
            new Stone(1.15, 1.05, 0.90, -0.45, -0.25, 0.30, 0.60, 0.72, 0.96),
            new Stone(0.86, 0.99, 0.88, 0.28, 0.40, 0.00, 0.46, 0.76, 0.90),
            new Stone(0.66, 0.69, 0.76, 0.18, 0.05, -0.10, 0.42, 0.62, 1.00),
            new Stone(1.08, 0.92, 0.80, -0.15, 0.00, 0.15, 0.55, 0.66, 0.98)};
    /** ... and what rock is like that somebody has cut tunnels into. */
    private static final Stone[] ROCKS = {
            new Stone(1.00, 1.00, 1.00, 0.00, 0.00, 0.00, MOON),
            new Stone(1.10, 1.02, 0.90, -0.40, -0.30, 0.20, 0.56, 0.70, 0.98),
            new Stone(0.80, 0.84, 0.88, 0.30, 0.10, -0.10, 0.44, 0.68, 0.98)};
    /** ... and the pale stone and the plaster of chapels, with more dust on them than damp in them. */
    private static final Stone[] WALLS = {
            new Stone(1.00, 1.00, 1.00, -0.30, -0.35, 0.05, 0.38, 0.60, 1.00),
            new Stone(1.06, 0.98, 0.88, -0.45, -0.45, 0.25, 0.48, 0.66, 1.00),
            new Stone(0.80, 0.90, 0.94, 0.05, 0.15, -0.05, 0.40, 0.68, 0.98),
            new Stone(0.98, 0.89, 0.83, -0.35, -0.30, 0.15, 0.38, 0.57, 1.00)};

    /** ... and old brick that stands in water. */
    private static final Stone[] BRICKS = {
            new Stone(0.94, 1.02, 1.06, 0.35, 0.30, -0.20, 0.42, 0.76, 0.92),
            new Stone(0.80, 0.94, 1.06, 0.40, 0.20, -0.20, 0.40, 0.68, 1.00),
            new Stone(1.04, 1.08, 0.98, 0.20, 0.45, -0.10, 0.46, 0.80, 0.86)};

    /**
     * What a night is like under the sky: how thick the air is, how much mist lies on the ground and up to where, how strong the moon and the clouds'
     * own light are, how hard it rains, and how wet that has made everything.
     */
    private record Night(double thick, double low, double top, double moon, double sky, double rain, double wet) {}

    private static final Night CLEAR = new Night(0.0042, 0.040, 0.75, 2.8, 0.85, 0, -0.35), HAZY = new Night(0.0058, 0.050, 1.05, 2.4, 0.75, 0, 0),
            RAIN = new Night(0.0080, 0.040, 0.90, 1.5, 0.95, 0.75, 0.60), FOUL = new Night(0.0790, 0.070, 3.00, 1.2, 0.80, 0, 0.20);
    /** The moon's colour, that of the air it shines through, and the sky's. */
    private static final double[][][] SKIES = {
            {{0.46, 0.64, 1.00}, {0.026, 0.050, 0.082}, {0.012, 0.024, 0.045}},
            {{0.60, 0.72, 0.96}, {0.036, 0.051, 0.071}, {0.017, 0.026, 0.040}},
            {{0.44, 0.74, 0.94}, {0.025, 0.056, 0.072}, {0.011, 0.027, 0.040}},
            {{0.54, 0.62, 1.00}, {0.034, 0.045, 0.084}, {0.017, 0.022, 0.046}}};

    static ShooterMood of(Layout room) {
        int h = room.site.number() * 0x2C1B3C6D;
        h ^= h >>> 15;
        return room.site.size().roofed() ? inside(room, h) : outside(room, h);
    }

    private static ShooterMood outside(Layout room, int h) {
        double k = (h * 0x27D4EB2F >>> 9 & 1023) / 1023.0, j = (h * 0x165667B1 >>> 11 & 1023) / 1023.0;
        boolean foul = room.site.foul();
        Night n = switch (room.site.night()) {
            case CLEAR -> CLEAR;
            case HAZY -> HAZY;
            case RAIN -> RAIN;
            case FOUL -> FOUL;
        };
        double[][] c = SKIES[Math.floorMod(h * 0x1B873593 >>> 6, SKIES.length)];
        // (over still water the air is a little green)
        double[] thin = room.site.style() == Site.Style.SWAMP ? new double[]{0.68, 0.93, 0.78} : new double[]{0.85, 0.85, 0.85};
        // (the moon stands low, so that shadows are long, and one sees it)
        double round = 2 * Math.PI * k, up = Math.toRadians(22 + 17 * j);
        List<Double> toward = List.of(Math.cos(up) * Math.sin(round), Math.sin(up), Math.cos(up) * Math.cos(round));
        Map<String, Object> air = ShooterLook.map(
                "exposure", 1.6, "saturation", 1.03, "faint", 0.0040,
                "sky", ShooterLook.map("colour", list(c[2], 1), "toward", toward, "size", 1.25 + 0.5 * j, "strength", n.sky, "noise", "clouds.png", "lights", 2.0),
                "moon", ShooterLook.map("toward", toward, "colour", list(c[0], 1), "power", n.moon, "wide", 0.02094),
                "fog", foul ? ShooterLook.map("thick", n.thick, "low", n.low, "top", n.top, "colour", List.of(c[1][0] * thin[0], c[1][1] * thin[1], c[1][2] * thin[2]), "lit", 0.009, "drift", 0.7, "ceiling", 26.0, "wide", 4.5, "reach", 40.0)
                        : ShooterLook.map("thick", n.thick, "low", n.low, "top", n.top, "colour", list(c[1], 1), "lit", n == HAZY ? 0.013 : 0.017, "drift", 0.8, "ceiling", 26.0, "wide", 2.2, "reach", 90.0),
                "mood", ShooterLook.map("tint", List.of(1.0, 1.0, 1.0), "wet", n.wet, "moss", 0.10 * (j - 0.5), "dust", -0.5 * n.wet),
                "rain", n.rain);
        return new ShooterMood(air, null, 1, 0.42 + 0.10 * k);
    }

    private static List<Double> list(double[] c, double by) {
        return List.of(c[0] * by, c[1] * by, c[2] * by);
    }

    private static ShooterMood inside(Layout room, int h) {
        Stone[] of = switch (room.site.style()) {
            case CATACOMB -> ROCKS;
            case CHAPEL -> WALLS;
            case CISTERN -> BRICKS;
            default -> STONES;
        };
        Stone s = of[room.site.light(of.length)];
        double k = (h * 0x27D4EB2F >>> 9 & 1023) / 1023.0, fires = 0.85 + 0.35 * k;
        // (pale walls throw back twice as much as gray ones, and wet brick half as much)
        boolean foul = room.site.foul(), pale = room.site.style() == Site.Style.CHAPEL, brick = room.site.style() == Site.Style.CISTERN;
        double[] c = s.cold;
        Map<String, Object> air = ShooterLook.map(
                "exposure", 1.65, "saturation", 1.0, "bounce", 0.45, "faint", 0.0288,
                "sky", ShooterLook.map("colour", list(new double[]{0.038 * c[0], 0.040 * c[1], 0.042 * c[2]}, brick ? 3.0 : 1)),
                "fog", foul ? ShooterLook.map("thick", 0.084, "low", 0.06, "top", 2.2, "colour", List.of(0.012, 0.016, 0.020), "lit", pale ? 0.0010 : brick ? 0.0006 : 0.0015, "drift", 0.7, "beam", 1.0, "wide", 2.6, "reach", 34.0)
                        : ShooterLook.map("thick", 0.0022 + 0.0016 * k, "low", 0.020, "top", 0.55, "colour", List.of(0.026 * c[0], 0.033 * c[1], 0.034 * c[2]), "lit", 0.0055, "drift", 0.55, "beam", 14.0),
                "mood", ShooterLook.map("tint", List.of(s.red, s.green, s.blue), "wet", s.wet + (foul ? 0.2 : 0), "moss", s.moss, "dust", s.dust));
        return new ShooterMood(air, c, pale ? 0.60 : brick ? 1.25 : 1, pale ? 0.50 * fires : brick ? 1.25 * fires : fires);
    }
}
