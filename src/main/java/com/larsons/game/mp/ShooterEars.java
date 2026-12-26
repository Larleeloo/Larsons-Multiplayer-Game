package com.larsons.game.mp;

import com.larsons.game.audio.Echo;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.SoundMixer;
import com.larsons.game.audio.Sounds;
import com.larsons.game.g3d.world.Bvh;
import com.larsons.game.g3d.world.Lamp;
import com.larsons.game.g3d.world.Scene;
import com.larsons.game.shooter.Site;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * What is heard in a room of the looter-shooter. Every sound is heard from where it is made: as far off, as much to one side and
 * behind as that is, dull if a wall is between, and with what the room's own walls make of it ({@link Echo}). Beside what happens
 * there is the air of the place, its fires, and what stirs in it when nobody does. Once a frame ({@link #update}) all that still
 * sounds is put where it now is for somebody who looks where the player does.
 */
final class ShooterEars {

    /**
     * How one of the sounds carries: how loud it is where it is made (1: as it was recorded), how large that is, metres (at so many
     * it is half as loud), how much of it goes to the walls, from how far off it is heard at all, metres, and how many of it at once.
     */
    private record Carries(double loud, double size, double walls, double reach, int most) {}

    private static final Carries ANY = new Carries(1, 3.5, 1, 55, 4);
    private static final Map<String, Carries> CARRIES = new HashMap<>();

    private static void of(double loud, double size, double walls, double reach, int most, String... sounds) {
        for (String s : sounds) CARRIES.put(s, new Carries(loud, size, walls, reach, most));
    }

    static {
        of(0.80, 9, 1, 160, 6, "pistol", "smg", "machine_gun", "lmg", "shotgun", "sniper", "rocket", "rifle", "great_gun");
        of(1, 14, 1.2, 240, 3, "blast", "blast_kinetic", "blast_fire", "blast_ice", "blast_electric", "splits");
        of(0.55, 5, 0.6, 40, 3, "fire_shot", "ice_shot", "electric_shot");
        of(0.75, 3.5, 0.9, 45, 3, "hit_fire", "hit_ice", "hit_electric");
        of(1, 5, 0.8, 80, 4, "rocket_flies");
        of(0.70, 1.6, 0.6, 18, 4, "pump", "pump_shut", "reload", "fills", "loaded", "shell_in", "change", "empty", "take", "bolt_back", "bolt_shut", "magazine_out", "magazine_in", "box_in", "belt",
                "rocket_in", "load_kinetic", "load_fire", "load_ice", "load_electric", "pin");
        of(0.95, 4.5, 1, 60, 3, "catches", "freezes", "thaws", "shatters", "shield_breaks");
        of(0.80, 3.5, 0.8, 45, 3, "shield_hit");
        of(1, 2.2, 0.5, 26, 4, "burning");
        of(0.70, 1.5, 0.7, 16, 4, "ice");
        of(0.85, 3, 0.7, 34, 3, "throws", "powers", "heals", "shields");
        of(0.80, 2.2, 0.9, 32, 4, "bounce");
        of(0.90, 2.5, 0.5, 24, 6, "fuse");
        of(1, 5, 1, 60, 3, "find");
        of(0.75, 1.5, 0.7, 14, 5, "case", "shell");
        of(0.75, 2.2, 0.9, 30, 6, "step_stone", "step_earth", "step_wood", "step_water", "drags");
        of(0.85, 3, 0.8, 34, 3, "dash", "slide", "climb", "shove", "body");
        of(0.75, 5, 1.2, 70, 4, "groan", "zombie", "grunt", "zombie_dies", "ghost", "ghost_dies");
        of(0.90, 3.5, 1.3, 40, 3, "whisper", "appears");
        // the voices of the dead, and what they strike with
        of(0.75, 5, 1.2, 70, 4, "crawler", "crawler_leaps", "crawler_dies", "mummy", "mummy_strikes", "mummy_dies", "growls", "barks", "snaps", "yelps", "hound_dies", "gurgles", "swells", "teeth", "stabs",
                "guard", "guard_shouts", "guard_dies");
        of(0.85, 4.5, 1.3, 70, 3, "spectre", "spectre_throws", "spectre_dies", "wraith", "wraith_cries", "wraith_dies", "weeps", "draws_breath", "banshee_dies");
        of(0.90, 7, 1.2, 90, 3, "giant", "giant_strikes", "giant_grunts", "giant_dies", "swings", "shovel");
        of(1, 10, 1.4, 130, 2, "screams");
        of(0.90, 3, 0.6, 40, 3, "drinks");
        // their feet, and what they carry
        of(0.75, 2.2, 0.9, 30, 6, "scrabbles", "paws", "bones", "armor");
        of(0.75, 1.8, 0.7, 20, 3, "chain", "lantern");
        of(0.80, 4, 1, 50, 4, "treads", "bones_fall", "armor_falls", "crown", "iron_falls", "topples");
        // the three great ones
        of(1, 11, 1.4, 160, 2, "reaper", "reaper_roars", "reaper_sinks", "reaper_rises", "reaper_throws", "reaper_dies", "beast_roars", "beast_moans", "beast_dies", "breaks_ground", "whistle", "winds_up",
                "vents", "seethes", "iron_rain", "bell");
        of(0.95, 8, 1.1, 110, 3, "scythe", "scythe_bites", "snorts", "jaws", "ribs", "crashes", "stamps", "great_heart", "drill_bites", "iron_doors");
        of(0.90, 6, 1, 90, 6, "hooves", "iron_foot");
        of(0.90, 6, 0.7, 90, 2, "drill", "engine");
        of(1, 7, 1.2, 90, 4, "gate", "door", "creaks", "shrine", "thud", "slab", "digs", "rise");
        of(0.85, 3, 0.9, 45, 3, "into_stone", "into_wood", "into_iron", "into_earth", "struck_rags", "torn", "cold_hit");
        of(1, 1.7, 0.35, 17, 4, "fire");
        of(1, 2.0, 0.5, 26, 4, "cold_fire");
        of(1, 2.4, 0.5, 24, 1, "shrine_hums");
        of(1, 2.6, 0.5, 26, 4, "beyond");
        of(1, 12, 1.6, 200, 2, "far_tomb", "far_yard", "far_catacomb", "far_chapel", "far_cistern", "far_swamp");
        // (thunder is as large as the sky)
        of(1, 90, 0.5, 600, 2, "far_rain");
        // what is told, rather than heard from somewhere
        of(0.8, 9, 0.10, 99, 3, "hit", "hit_head", "down");
        of(0.8, 9, 0.25, 99, 2, "coins", "ammo", "tick", "pick", "buys", "sends");
        of(0.65, 9, 0.25, 99, 2, "hurt");
        of(0.9, 9, 0.8, 99, 2, "wave", "clear", "over", "go", "fall", "friend_down", "up");
        of(1, 9, 0, 99, 1, "heart");
    }

    /** Those that are so loud that for a moment one hears little else. */
    private static final Set<String> DEAFENS = Set.of("pistol", "smg", "machine_gun", "lmg", "shotgun", "sniper", "rocket", "blast", "blast_kinetic", "blast_fire", "blast_ice", "blast_electric",
            "rifle", "great_gun", "splits");
    /** How much of a sound comes back from the walls, for one that is made beside one: under a roof, and under the sky. */
    private static final double INSIDE = 0.42, OUTSIDE = 0.55;
    /** Of what stirs far off where it rains so much is thunder. */
    private static final double THUNDERS = 0.45;
    /** No more fires than this are heard at once, and none again within so many seconds of another of the same sounds. */
    private static final int FIRES = 4;
    private static final double AGAIN = 0.035;
    /** By how much a shot drowns everything else that is made in the room, and for how long, seconds. */
    private static final double DROWNS = 0.45, DEAF = 0.22;
    /** Below so much of one's health one hears one's heart. */
    private static final double FAILS = 0.36;

    /** One that still sounds. */
    final class Heard {
        private SoundMixer.Voice voice;
        private final String sound;
        private final Carries carries;
        /** What its loudness is a share of ({@link Sounds#level}). */
        private final double level;
        private final boolean own, loops;
        private double x, y, z, loud;
        /** How freely it comes here, 0 (a wall is between) to 1, and in how many seconds to look again; how far off it was a frame ago. */
        private double open = 1, looks = 0.1 + random.nextDouble() * 0.2, off = -1;
        private boolean fades;

        private Heard(String sound, Carries carries, boolean own, boolean loops) {
            this.sound = sound;
            this.carries = carries;
            this.own = own;
            this.loops = loops;
            level = Sounds.level(SoundKeys.shooter(sound));
        }

        /** It is here now, and so loud (1: as loud as it is). */
        void at(double x, double y, double z, double loud) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.loud = loud;
        }

        void stop() {
            voice.stop();
        }

        /** It dies away in no time: whoever made it has something else to say. */
        void fades() {
            fades = true;
        }
    }

    /** What goes on only for as long as somebody says so every frame ({@link #keeps}); {@code said}: whether they have since the last one. */
    private static final class Kept {
        Heard heard;
        boolean said;
    }

    private final Map<Object, Map<String, Kept>> kept = new java.util.IdentityHashMap<>();

    /** The air of the place, or a part of it: it goes on, and comes in slowly. */
    private static final class Air {
        final String key;
        SoundMixer.Voice voice;
        double loud;

        Air(String name) {
            key = SoundKeys.shooter("air_" + name);
        }
    }

    private final Scene scene;
    private final Echo.Room room;
    private final double wet;
    /** What stirs far off here, and whether it rains. */
    private final String far;
    private final boolean rains;
    private final List<Heard> all = new ArrayList<>();
    private final Map<String, Double> last = new HashMap<>();
    private final Bvh.Hit hit = new Bvh.Hit();
    private final Random random = new Random();
    /** Where one looks from, and which way; and how far one's senses have gone, 0 to 1. */
    private double x, y, z, yaw, faint;
    private double time, stirs, beats;
    /** How much of a shot is still in one's ears, 0 to 1. */
    private double rings;
    private boolean begun;
    private final List<Air> airs = new ArrayList<>();
    /** The room's fires, and those that are heard. */
    private final List<Lamp> fires = new ArrayList<>();
    private final Map<Lamp, Heard> burning = new HashMap<>();

    ShooterEars(Site site, Scene scene) {
        this.scene = scene;
        room = walls(site);
        wet = site.size().roofed() ? INSIDE : OUTSIDE;
        far = stirs(site.style());
        airs.add(new Air(air(site.style())));
        rains = !site.size().roofed() && site.night() == Site.Night.RAIN;
        if (rains) airs.add(new Air("rain"));
        for (Lamp l : scene.room.lamps) if (l.flicker == 2) fires.add(l);
        stirs = 5 + random.nextDouble() * 6;
    }

    /** What stirs far off in a place of one kind... */
    static String stirs(Site.Style s) {
        return switch (s) {
            case CRYPT -> "tomb";
            case CATACOMB -> "catacomb";
            case CHAPEL -> "chapel";
            case CISTERN -> "cistern";
            case SWAMP -> "swamp";
            case GRAVEYARD, RUINS -> "yard";
        };
    }

    /** ... and its air. */
    static String air(Site.Style s) {
        return s == Site.Style.RUINS ? "ruins" : stirs(s);
    }

    /** What the walls of {@code site} make of a sound: that goes by how large it is, by what it is built of, and by what stands about in it. */
    static Echo.Room walls(Site site) {
        double wide = site.size().across, fog = site.foul() ? 0.8 : 1;
        boolean large = site.size() == Site.Size.HALL;
        if (site.size() == Site.Size.LAIR) {
            // walls and vaults all round it, and what lives here is loud
            return switch (site.boss()) {
                case BEAST -> new Echo.Room(28, 1.8, 2700, 0.14, 0.19, new double[]{0.12, 0.29, -0.6}, new double[]{0.20, 0.24, 0.6}, new double[]{0.34, 0.16, 0.1}, new double[]{0.55, 0.09, -0.3});
                case SEXTON -> new Echo.Room(30, 1.6, 2100, 0.10, 0.17, new double[]{0.13, 0.24, -0.6}, new double[]{0.22, 0.18, 0.6}, new double[]{0.42, 0.11, 0.1});
                default -> new Echo.Room(30, 2.1, 2000, 0.08, 0.20, new double[]{0.15, 0.25, -0.6}, new double[]{0.24, 0.20, 0.6}, new double[]{0.46, 0.13, 0.1});
            };
        }
        return switch (site.size()) {
            // four vaults, one after the other
            case TOMB -> new Echo.Room(15, 2.3, 3800, 0.30, 0.30);
            // the grass swallows it, but the chapel and the wall round it do not
            case GRAVEYARD -> new Echo.Room(26, 1.2, 1800, 0.05, 0.12, new double[]{0.19, 0.22, -0.5}, new double[]{0.34, 0.14, 0.7}, new double[]{0.55, 0.07, 0.1});
            // a wall of a castle on every side of it
            case GATEHOUSE -> new Echo.Room(34, 1.3, 2300, 0.08, 0.12, new double[]{0.12, 0.20, -0.7}, new double[]{0.20, 0.20, 0.7}, new double[]{0.36, 0.12, 0}, new double[]{0.55, 0.07, -0.3});
            default -> switch (site.style()) {
                case CRYPT -> large ? new Echo.Room(13, 1.9, 3700, 0.30, 0.27) : new Echo.Room(7, 1.1, 3400, 0.34, 0.22);
                // low and narrow, and earth and bones give little back: only the next bend of the way does
                case CATACOMB -> new Echo.Room(large ? 5.5 : 4, large ? 0.8 : 0.55, 2100, 0.42, 0.16, new double[]{0.085, 0.13, -0.7}, new double[]{0.14, 0.09, 0.7});
                // as high as it is long: it is late, and then it does not end
                case CHAPEL -> large ? new Echo.Room(24, 3.5, 2800, 0.17, 0.24, new double[]{0.13, 0.13, 0.1}) : new Echo.Room(11, 2.2, 3000, 0.20, 0.26);
                // wet stone and still water: nothing in here swallows anything
                case CISTERN -> large ? new Echo.Room(18, 3.8, 5000, 0.34, 0.24) : new Echo.Room(9, 2.4, 5200, 0.38, 0.27);
                // what still stands of the walls answers, each for itself
                case RUINS -> new Echo.Room(22, 1.3, 2600 * fog, 0.12, 0.13, new double[]{0.10, 0.25, -0.6}, new double[]{0.17, 0.21, 0.65}, new double[]{0.29, 0.14, -0.2}, new double[]{Math.min(0.9, wide * 1.1 / 343), 0.09, 0.4});
                // reeds, mud and mist: a shot, and it is quiet
                case SWAMP -> new Echo.Room(30, 0.6, 900, 0.03, 0.05, new double[]{0.42, 0.07, 0.2}, new double[]{0.75, 0.05, -0.5});
                case GRAVEYARD -> new Echo.Room(28, 1.1, 1700 * fog, 0.05, 0.10, new double[]{Math.min(0.5, wide * 0.7 / 343), 0.16, -0.4}, new double[]{Math.min(0.9, wide * 1.3 / 343), 0.10, 0.5});
            };
        };
    }

    // ------------------------------------------------------------------------------------------------ what is made to sound

    /** {@code sound} is made at (x, y, z), {@code loud} times as loud as it is as a rule. */
    void hear(String sound, double x, double y, double z, double loud) {
        begin(sound, x, y, z, loud, false, false);
    }

    /** ... and goes along with whoever makes it ({@link Heard#at}); null: it is too far off to be heard. */
    Heard says(String sound, double x, double y, double z, double loud) {
        return begin(sound, x, y, z, loud, false, false);
    }

    /** {@code by} makes this sound for as long as they say so every frame: a machine that runs, somebody who drinks. */
    void keeps(Object by, String sound, double x, double y, double z, double loud) {
        Kept k = kept.computeIfAbsent(by, b -> new HashMap<>()).computeIfAbsent(sound, n -> new Kept());
        k.said = true;
        if (k.heard != null) k.heard.at(x, y, z, loud);
        else if (Math.sqrt((x - this.x) * (x - this.x) + (y - this.y) * (y - this.y) + (z - this.z) * (z - this.z)) < CARRIES.getOrDefault(sound, ANY).reach) k.heard = goesOn(sound, x, y, z, loud);
    }

    /** One that comes from nowhere in the room: what the game tells one, or one's own body. */
    void own(String sound, double loud) {
        begin(sound, x, y, z, loud, true, false);
    }

    /** One that goes on until it is stopped; null: it cannot be heard. */
    Heard goesOn(String sound, double x, double y, double z, double loud) {
        return begin(sound, x, y, z, loud, false, true);
    }

    private Heard begin(String sound, double x, double y, double z, double loud, boolean own, boolean loops) {
        Carries c = CARRIES.getOrDefault(sound, ANY);
        double off = own ? 0 : Math.sqrt((x - this.x) * (x - this.x) + (y - this.y) * (y - this.y) + (z - this.z) * (z - this.z));
        if (!loops) {
            if (off > c.reach || time - last.getOrDefault(sound, -9.0) < AGAIN) return null;
            last.put(sound, time);
        }
        // (the oldest of them makes room)
        int same = 0;
        Heard first = null;
        for (Heard h : all) if (h.sound.equals(sound)) {
            if (first == null) first = h;
            same++;
        }
        if (same >= c.most) {
            if (loops) return null;
            first.stop();
            all.remove(first);
        }
        double[] to = new double[5];
        Heard h = new Heard(sound, c, own, loops);
        h.at(x, y, z, loud);
        if (!own) h.open = open(h);
        comes(h, to);
        if (shot(sound)) rings = Math.max(rings, Math.min(1, to[0] * 1.6));
        h.voice = Sounds.playPlaced(SoundKeys.shooter(sound), loops, to[0], to[1], to[2], to[3], to[4]);
        if (h.voice == null) return null;
        all.add(h);
        return h;
    }

    private static boolean shot(String sound) {
        return DEAFENS.contains(sound);
    }

    /** How {@code h} comes to the ears: how loud, how far to the side, how far behind, how much by way of the walls, and up to how high. */
    private void comes(Heard h, double[] to) {
        double loud = h.loud * h.carries.loud;
        if (h.own) {
            to[0] = loud * (h.sound.equals("heart") ? 1 : 1 - 0.35 * faint);
            to[1] = to[2] = 0;
            to[3] = loud * h.carries.walls * wet;
            to[4] = SoundMixer.CLEAR;
            return;
        }
        double dx = h.x - x, dy = h.y - y, dz = h.z - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz), near = Math.max(1.2, d);
        double ends = Math.max(0, 1 - d * d / (h.carries.reach * h.carries.reach));
        ends *= ends;
        if (!shot(h.sound)) loud *= 1 - DROWNS * rings;
        to[0] = loud * ends / (1 + d / h.carries.size) * (0.42 + 0.58 * h.open) * (1 - 0.35 * faint);
        to[1] = (-dx * Math.cos(yaw) + dz * Math.sin(yaw)) / near;
        to[2] = Math.max(0, -(dx * Math.sin(yaw) + dz * Math.cos(yaw)) / near);
        // (it fills the room, so that farther off there is little less of it, and a wall does not keep it back)
        to[3] = loud * ends * h.carries.walls * wet / (1 + d / (h.carries.size + 20)) * (1 - 0.4 * faint);
        double clear = SoundMixer.CLEAR / (1 + d / 30);
        to[4] = Math.exp(Math.log(850) + (Math.log(clear) - Math.log(850)) * h.open);
        if (faint > 0) to[4] = Math.min(to[4], Math.exp(Math.log(SoundMixer.CLEAR) + (Math.log(700) - Math.log(SoundMixer.CLEAR)) * faint));
    }

    /** Whether something is between it and the ears: 1 nothing, 0 a wall, a half something one hears it over. */
    private double open(Heard h) {
        double sum = 0;
        for (int i = 0; i < 2; i++) {
            double dx = h.x - x, dy = h.y + i * 1.3 - y, dz = h.z - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1.6 || !scene.room.rays.hit((float) x, (float) y, (float) z, (float) (dx / d), (float) (dy / d), (float) (dz / d), (float) (d - 0.7), hit)) sum += 0.5;
        }
        return sum;
    }

    // ------------------------------------------------------------------------------------------------ a frame

    /**
     * {@code dt} seconds on, looking from (x, y, z) to {@code yaw}. {@code health}: how much of it is left, 0 to 1; {@code down}: they lie
     * there, and everything is far away.
     */
    void update(double dt, double x, double y, double z, double yaw, double health, boolean down) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        time += dt;
        if (!begun) {
            begun = true;
            Sounds.room(room);
        }
        // (what nobody has kept going since the last frame ends)
        for (var of = kept.values().iterator(); of.hasNext(); ) {
            Map<String, Kept> theirs = of.next();
            theirs.values().removeIf(k -> {
                if (k.said) {
                    k.said = false;
                    return false;
                }
                if (k.heard != null) k.heard.fades();
                return true;
            });
            if (theirs.isEmpty()) of.remove();
        }
        faint += ((down ? 1 : 0) - faint) * Math.min(1, dt * (down ? 2.5 : 4));
        rings *= Math.exp(-dt / DEAF);
        double[] to = new double[5];
        for (int i = all.size() - 1; i >= 0; i--) {
            Heard h = all.get(i);
            if (!h.voice.isPlaying()) {
                all.remove(i);
                continue;
            }
            if (!h.own) {
                if ((h.looks -= dt) <= 0) {
                    h.looks = 0.22;
                    double open = open(h);
                    h.open += Math.clamp(open - h.open, -0.5, 0.5);
                }
                if (h.loops) flies(h, dt);
            }
            if (h.fades && (h.loud *= Math.exp(-dt / 0.045)) < 0.01) {
                h.stop();
                all.remove(i);
                continue;
            }
            comes(h, to);
            h.voice.setVolume(h.level * to[0]);
            h.voice.placed(to[1], to[2], h.level * to[3], to[4]);
        }
        air(dt);
        fires();
        if (health < FAILS || down) {
            double hurry = down ? 0.35 : 1 - Math.max(0, health) / FAILS;
            if ((beats -= dt) <= 0) {
                beats = 60 / (72 + 46 * hurry);
                own("heart", 0.45 + 0.55 * hurry);
            }
        } else {
            beats = 0;
        }
    }

    /** Something that comes towards one is heard a little higher. */
    private void flies(Heard h, double dt) {
        double d = Math.sqrt((h.x - x) * (h.x - x) + (h.y - y) * (h.y - y) + (h.z - z) * (h.z - z));
        if (h.off >= 0 && dt > 1e-4) h.voice.bend(343 / (343 - Math.clamp((h.off - d) / dt, -40.0, 40.0)));
        h.off = d;
    }

    /** The air of the place, and now and then something in it. */
    private void air(double dt) {
        for (Air a : airs) {
            if (a.voice == null || !a.voice.isPlaying()) a.voice = Sounds.playPlaced(a.key, true, 0.001, 0, 0, 0, SoundMixer.CLEAR);
            a.loud = Math.min(1, a.loud + dt / 2.5);
            if (a.voice == null) continue;
            a.voice.setVolume(Sounds.level(a.key) * a.loud * (1 - 0.6 * faint) * (1 - DROWNS * rings));
            a.voice.placed(0, 0, 0, faint > 0.02 ? 700 + 17000 * (1 - faint) : SoundMixer.CLEAR);
        }
        if ((stirs -= dt) > 0) return;
        stirs = 7 + 15 * random.nextDouble();
        boolean thunder = rains && random.nextDouble() < THUNDERS;
        double a = random.nextDouble() * 2 * Math.PI, d = thunder ? 70 + 60 * random.nextDouble() : 16 + 16 * random.nextDouble();
        hear(thunder ? "far_rain" : "far_" + far, x + Math.sin(a) * d, y + (thunder ? 40 : 1 + 3 * random.nextDouble()), z + Math.cos(a) * d, 0.7 + 0.5 * random.nextDouble());
    }

    /** The nearest of the fires crackle. */
    private void fires() {
        double reach = CARRIES.get("fire").reach;
        burning.entrySet().removeIf(e -> {
            Lamp l = e.getKey();
            if (off(l) < reach * 1.1 && e.getValue().voice.isPlaying()) return false;
            e.getValue().stop();
            return true;
        });
        for (Lamp l : fires) {
            if (burning.containsKey(l) || off(l) > reach) continue;
            if (burning.size() == FIRES) {
                // (the farthest of them makes room for a nearer one)
                Lamp worst = null;
                for (Lamp o : burning.keySet()) if (worst == null || off(o) > off(worst)) worst = o;
                if (off(worst) < off(l) + 1) continue;
                Heard h = burning.remove(worst);
                h.stop();
                all.remove(h);
            }
            Heard h = goesOn("fire", l.x, l.y, l.z, Math.clamp(Math.sqrt(l.watts / 55), 0.4, 1.3));
            if (h != null) burning.put(l, h);
        }
    }

    private double off(Lamp l) {
        return Math.sqrt((l.x - x) * (l.x - x) + (l.y - y) * (l.y - y) + (l.z - z) * (l.z - z));
    }

    /** Nobody is in this room any more: what still sounds in it ends, but for what only takes a moment. */
    void leaves() {
        for (Heard h : all) if (h.loops) h.stop();
        all.removeIf(h -> h.loops);
        kept.clear();
        burning.clear();
        for (Air a : airs) {
            if (a.voice != null) a.voice.stop();
            a.voice = null;
        }
    }
}
