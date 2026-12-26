package com.larsons.game.mp;

import com.larsons.game.shooter.Monster;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/**
 * What the dead of the looter-shooter say, each kind in its own voice: on their way, as they begin to strike, so that one need not see
 * them to know what is about to come, as they are hit, and at their end; and how their feet sound. What somebody says goes along with
 * them. What they strike with, and what falls off them, is heard where it is seen ({@link Creature#shows}).
 */
final class ShooterVoices {

    /** A sound, and how many times as loud as it is as a rule. */
    private record Cry(String sound, double loud) {}

    /** A kind's voice. */
    private static final class Voice {
        /** Where its mouth is, metres above its feet. */
        private final double high;
        /** What it says on its way, and about how many seconds go by until it does so again; null: nothing. */
        private String comes;
        private double every;
        /** ... as it is hit, as it sets a foot down, what hangs from it and is heard with some of its steps, and when what is left of it comes down on the ground; null: nothing. */
        private Cry hurt, steps, hangs, lies = new Cry("body", 1);
        /** ... as it begins to do something, by what that is ({@link Monster#state}). */
        private final Map<Integer, Cry> begins = new HashMap<>();

        private Voice(double high) {
            this.high = high;
        }

        private Voice comes(String sound, double every) {
            comes = sound;
            this.every = every;
            return this;
        }

        private Voice hurt(String sound, double loud) {
            hurt = new Cry(sound, loud);
            return this;
        }

        private Voice steps(String sound, double loud) {
            steps = new Cry(sound, loud);
            return this;
        }

        private Voice hangs(String sound) {
            hangs = new Cry(sound, 1);
            return this;
        }

        private Voice lies(String sound, double loud) {
            lies = new Cry(sound, loud);
            return this;
        }

        private Voice begins(int state, String sound, double loud) {
            begins.put(state, new Cry(sound, loud));
            return this;
        }
    }

    private static final Map<Monster.Kind, Voice> VOICES = new EnumMap<>(Monster.Kind.class);

    private static Voice of(Monster.Kind kind, double high) {
        Voice v = new Voice(high);
        VOICES.put(kind, v);
        // (whoever comes up out of the floor breaks it, and whoever comes out of the air does not)
        if (!kind.boss()) v.begins(Monster.RISE, kind.floats > 0 ? "appears" : "rise", 1);
        return v;
    }

    static {
        of(Monster.Kind.ZOMBIE, 1.5).comes("groan", 9).hurt("grunt", 0.8).steps("drags", 0.8).begins(Monster.STRIKE, "zombie", 1).begins(Monster.THROW, "zombie", 1).begins(Monster.DOWN, "zombie_dies", 1);
        of(Monster.Kind.GHOST, 1.4).comes("whisper", 9).begins(Monster.THROW, "ghost", 1).begins(Monster.STRIKE, "ghost", 1).begins(Monster.DOWN, "ghost_dies", 1);
        of(Monster.Kind.CRAWLER, 0.4).comes("crawler", 6).hurt("grunt", 0.6).steps("scrabbles", 1).begins(Monster.LEAP, "crawler_leaps", 1).begins(Monster.STRIKE, "crawler_leaps", 0.7)
                .begins(Monster.DOWN, "crawler_dies", 1);
        of(Monster.Kind.MUMMY, 1.6).comes("mummy", 8).hurt("grunt", 0.6).steps("treads", 0.6).begins(Monster.STRIKE, "mummy_strikes", 1).begins(Monster.DOWN, "mummy_dies", 1);
        of(Monster.Kind.HOUND, 0.8).comes("growls", 4).hurt("yelps", 1).steps("paws", 1).hangs("chain").begins(Monster.LEAP, "barks", 1).begins(Monster.STRIKE, "snaps", 1).begins(Monster.DOWN, "hound_dies", 1);
        // (it ends with a noise of its own)
        of(Monster.Kind.BLOATED, 1.1).comes("gurgles", 5).steps("treads", 0.8).begins(Monster.SWELL, "swells", 1);
        of(Monster.Kind.SKELETON, 1.6).comes("teeth", 6).hurt("bones", 1.2).steps("bones", 1).lies("bones", 1.3).begins(Monster.STRIKE, "stabs", 1).begins(Monster.DOWN, "bones_fall", 1);
        of(Monster.Kind.SPECTRE, 1.7).comes("spectre", 9).begins(Monster.THROW, "spectre_throws", 1).begins(Monster.DOWN, "spectre_dies", 1);
        of(Monster.Kind.GRAVEDIGGER, 2.3).comes("giant", 7).hurt("giant_grunts", 1).steps("treads", 1.5).hangs("lantern").lies("topples", 1).begins(Monster.STRIKE, "giant_strikes", 1).begins(Monster.SPIN, "giant_strikes", 1)
                .begins(Monster.THROW, "giant_grunts", 1.2).begins(Monster.DOWN, "giant_dies", 1);
        of(Monster.Kind.WRAITH, 1.5).comes("wraith", 6).begins(Monster.DRAIN, "wraith_cries", 1).begins(Monster.DOWN, "wraith_dies", 1);
        of(Monster.Kind.BANSHEE, 1.6).comes("weeps", 6).begins(Monster.SCREAM, "draws_breath", 1).begins(Monster.DOWN, "banshee_dies", 1);
        of(Monster.Kind.GUARD, 1.7).comes("guard", 6).hurt("grunt", 0.7).steps("armor", 1).lies("armor_falls", 1).begins(Monster.AIM, "guard_shouts", 1).begins(Monster.DOWN, "guard_dies", 1);
        of(Monster.Kind.REAPER, 4.2).comes("reaper", 10).lies("topples", 0.7).begins(Monster.RISE, "reaper_rises", 1.2).begins(Monster.REAP, "reaper_rises", 1).begins(Monster.THROW, "reaper_throws", 1)
                .begins(Monster.SINK, "reaper_sinks", 1).begins(Monster.EMERGE, "reaper_rises", 1.2).begins(Monster.ROAR, "reaper_roars", 1).begins(Monster.DOWN, "reaper_dies", 1);
        of(Monster.Kind.BEAST, 2.0).comes("snorts", 6).lies("topples", 1.2).begins(Monster.RISE, "breaks_ground", 1).begins(Monster.STRIKE, "jaws", 1).begins(Monster.SLAM, "snorts", 1.3).begins(Monster.PAW, "snorts", 1.3)
                .begins(Monster.CHARGE, "beast_roars", 0.6).begins(Monster.LEAP, "beast_roars", 0.6).begins(Monster.DAZED, "beast_moans", 1).begins(Monster.ROAR, "beast_roars", 1).begins(Monster.DOWN, "beast_dies", 1);
        of(Monster.Kind.SEXTON, 2.2).lies("iron_doors", 0.7).begins(Monster.RISE, "breaks_ground", 1).begins(Monster.AIM, "winds_up", 1).begins(Monster.VENT, "vents", 1).begins(Monster.ROAR, "whistle", 1)
                .begins(Monster.DOWN, "seethes", 1);
    }

    /** What one of them says: the sound that goes along with it, and when it speaks next, and may cry out again over being hit. */
    static final class Mouth {
        private ShooterEars.Heard says;
        private double loud, speaks, hurts;
    }

    private final ShooterEars ears;
    private double time;
    /** When the next of them may be heard on its way: never two of them at once. */
    private double speaks;

    ShooterVoices(ShooterEars ears) {
        this.ears = ears;
    }

    /** {@code dt} seconds on. */
    void update(double dt) {
        time += dt;
    }

    /** Somebody else is there now. */
    void anew(Mouth m) {
        m.says = null;
        m.speaks = time + 1 + 4 * Math.random();
        m.hurts = 0;
    }

    /** One of them, its feet at (x, y, z), begins to do {@code state}. */
    void begins(Mouth m, Monster.Kind kind, int state, double x, double y, double z) {
        Voice v = VOICES.get(kind);
        Cry c = v == null ? null : v.begins.get(state);
        if (c != null) says(m, v, c, x, y, z);
    }

    /** It goes on as it did, there: now and then one of them is heard. */
    void goesOn(Mouth m, Monster.Kind kind, int state, boolean frozen, double x, double y, double z) {
        Voice v = VOICES.get(kind);
        if (v == null) return;
        if (m.says != null) m.says.at(x, y + v.high, z, m.loud);
        if (v.comes == null || frozen || state != Monster.WALK || time < m.speaks || time < speaks && !kind.boss()) return;
        m.speaks = time + v.every * (0.55 + 0.9 * Math.random());
        if (!kind.boss()) speaks = time + 0.4 + 0.8 * Math.random();
        says(m, v, new Cry(v.comes, 0.75 + 0.35 * Math.random()), x, y, z);
    }

    /** It is hit, and lets one know. */
    void hurt(Mouth m, Monster.Kind kind, int state, double x, double y, double z) {
        Voice v = VOICES.get(kind);
        // (whoever strikes just now has something else to say)
        if (v == null || v.hurt == null || time < m.hurts || v.begins.containsKey(state)) return;
        m.hurts = time + 0.7 + 0.8 * Math.random();
        says(m, v, v.hurt, x, y, z);
    }

    /** One of its feet comes down. */
    void steps(Monster.Kind kind, double x, double y, double z, double speed) {
        Voice v = VOICES.get(kind);
        if (v == null || v.steps == null) return;
        ears.hear(v.steps.sound, x, y, z, v.steps.loud * (speed > 3 ? 1.35 : 1));
        if (v.hangs != null && Math.random() < 0.4) ears.hear(v.hangs.sound, x, y + 0.5 * v.high, z, v.hangs.loud);
    }

    /** What is left of it comes down on the ground, so hard. */
    void lies(Monster.Kind kind, double x, double y, double z, double hard) {
        Voice v = VOICES.get(kind);
        if (v != null && v.lies != null) ears.hear(v.lies.sound, x, y, z, v.lies.loud * Math.min(1, 0.30 * hard));
    }

    private void says(Mouth m, Voice v, Cry c, double x, double y, double z) {
        if (m.says != null) m.says.fades();
        m.loud = c.loud;
        m.says = ears.says(c.sound, x, y + v.high, z, c.loud);
    }
}
