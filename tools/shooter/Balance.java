import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * The numbers of the looter-shooter for cabinet 3 - guns, monsters, rooms, loot, scoring - and a simulation of whole
 * runs they were tuned with. The rule sheet's tables come from here, and the game's own code (the {@code shooter}
 * package) took its numbers from here. Where runs that bots play in the real rooms have asked for another gun since -
 * the three that fire fast use up less ammo a shot than they were planned to - it is changed in both places.
 *
 * <pre>
 *   java tools/shooter/Balance.java                 # everything below, about three minutes
 *   java tools/shooter/Balance.java guns            # each gun type: middling, dullest, brightest, and by distance
 *   java tools/shooter/Balance.java monsters        # the monsters and bosses, by room
 *   java tools/shooter/Balance.java loot            # what the guns found in each room look like, and how rare white is
 *   java tools/shooter/Balance.java runs [n]        # n runs (300) for each party size and skill: how far, how long
 *   java tools/shooter/Balance.java types           # one gun type alone against each room size
 *   java tools/shooter/Balance.java careers         # 40 runs in a row by the same people: saved guns and coins
 * </pre>
 *
 * The simulation has no map: a monster is a distance from the player it is after, which it closes at its speed less
 * what the player keeps away. A player aims with an error in degrees that the gun's spread and kick add to, picks
 * the gun that does most at that distance, reloads, shoves back what crowds in, throws grenades, uses powerups, goes
 * down and is picked up. It answers how the numbers fit together (time to kill, ammo, how far a run goes), not how
 * the game feels.
 */
public class Balance {

    // ------------------------------------------------------------------------------------------------ the guns

    /**
     * What a middling gun (#808080) of each type does. A gun's colour multiplies these: see {@link Gun}.
     *
     * @param damage   a shot, or a pellet of the shotgun's, or the rocket at the middle of its blast
     * @param rate     shots a second
     * @param spread   the cone the shots land in, degrees from the middle
     * @param kick     how far each shot throws the aim, degrees
     * @param weight   seconds to bring it up are 0.15 + a tenth of this, and it slows you by a fiftieth of it
     * @param reload   seconds
     * @param ammo     what one shot uses up
     * @param critical what a hit on a weak spot is multiplied by
     * @param common   how often it turns up among the guns found
     */
    enum Kind {
        PISTOL("Pistol", 17, 1, 4.5, 0.9, 0.7, 0.8, 1.1, 12, 9, 2.0, 0.12),
        SMG("SMG", 10, 1, 11, 2.4, 0.5, 2.0, 1.5, 32, 5, 1.75, 0.18),
        MACHINE_GUN("Machine gun", 13, 1, 8, 1.2, 0.7, 2.9, 1.9, 30, 6, 2.0, 0.18),
        LMG("LMG", 13, 1, 9, 1.9, 0.9, 4.5, 4.0, 80, 5, 1.75, 0.14),
        SHOTGUN("Shotgun", 14, 9, 1.3, 3.4, 3.0, 2.8, 2.4, 6, 20, 1.5, 0.16),
        SNIPER("Sniper", 140, 1, 0.8, 0.05, 4.0, 4.0, 2.6, 5, 50, 3.0, 0.13),
        ROCKET("Rocket launcher", 240, 1, 0.6, 0.8, 6.0, 6.0, 3.6, 1.5, 100, 1.0, 0.09);

        final String label;
        final double damage, rate, spread, kick, weight, reload, magazine, critical, common;
        final int pellets, ammo;

        Kind(String label, double damage, int pellets, double rate, double spread, double kick, double weight,
             double reload, double magazine, int ammo, double critical, double common) {
            this.label = label;
            this.damage = damage;
            this.pellets = pellets;
            this.rate = rate;
            this.spread = spread;
            this.kick = kick;
            this.weight = weight;
            this.reload = reload;
            this.magazine = magazine;
            this.ammo = ammo;
            this.critical = critical;
            this.common = common;
        }
    }

    /** How far a rocket's blast reaches, metres; what it does falls to half at the edge. */
    static final double BLAST = 4;
    /** The least of a colour's share that counts, of its middle (64, or 43 for blue): damage, and all the others. */
    static final double DAMAGE_FLOOR = 0.30, FLOOR = 0.75;

    /**
     * One gun: its colour, and each channel shared out between the stats it stands for. Red is damage and fire rate
     * (up to 128 each), green accuracy and kick (128 each), blue handling, reload and magazine (85 each). A stat is
     * the type's middling number times its share over the middle share, and no less than the floor.
     */
    static final class Gun {
        final Kind kind;
        final int red, green, blue;
        final double damage, rate, spread, kick, weight, reload;
        final int magazine;
        int loaded;
        Element element = Element.KINETIC;
        /** What it does a second to what is in front of it, for each skill, by distance in fives of metres. */
        private double[] worth;

        Gun(Kind kind, double[] share) {
            this.kind = kind;
            red = (int) Math.min(255, Math.round(share[0] + share[1]));
            green = (int) Math.min(255, Math.round(share[2] + share[3]));
            blue = (int) Math.min(255, Math.round(share[4] + share[5] + share[6]));
            damage = kind.damage * times(share[0], 64, DAMAGE_FLOOR);
            rate = kind.rate * times(share[1], 64, FLOOR);
            spread = kind.spread / times(share[2], 64, FLOOR);
            kick = kind.kick / times(share[3], 64, FLOOR);
            weight = kind.weight / times(share[4], 43, FLOOR);
            reload = kind.reload / times(share[5], 43, FLOOR);
            magazine = (int) Math.max(1, Math.round(kind.magazine * times(share[6], 43, FLOOR)));
            loaded = magazine;
        }

        static double times(double share, double middle, double floor) {
            return Math.max(share / middle, floor);
        }

        /** Every share at {@code of} of its most: 0.5 is mid-gray, 1 is white. */
        static Gun even(Kind kind, double of) {
            return new Gun(kind, new double[]{128 * of, 128 * of, 128 * of, 128 * of, 85 * of, 85 * of, 85 * of});
        }

        double burst() {
            return damage * kind.pellets * rate;
        }

        /** Damage a second with every shot landing, reloads counted. */
        double sustained() {
            return damage * kind.pellets * magazine / (magazine / rate + reload);
        }

        double swap() {
            return 0.15 + weight / 10;
        }

        double bright() {
            return (red + green + blue) / 765.0;
        }

        /** What it does a second at {@code metres} in these hands, reloads and misses counted. */
        double worth(Skill skill, double metres) {
            if (worth == null) {
                worth = new double[31];
                for (int i = 0; i < worth.length; i++) {
                    double d = Math.max(2, i * 5);
                    double hit = hits(this, skill, d, 0);
                    double crowd = kind == Kind.ROCKET ? (d < 8 ? 0.3 : 2.2) : 1;
                    double weak = 1 + skill.critical * (kind == Kind.SNIPER ? 1.3 : 1) * (kind.critical - 1);
                    worth[i] = sustained() * hit * weak * crowd;
                }
            }
            return worth[(int) Math.min(30, Math.round(metres / 5))];
        }
    }

    enum Element {FIRE, ICE, ELECTRIC, KINETIC}

    /** For each point of ammo a shot uses, the chance its fire or ice takes hold. */
    static final double TAKES_HOLD = 0.02;
    /** A fire burns this much of the hit's damage, over this many seconds, and never an overshield. */
    static final double BURNS = 1.0, BURN_TIME = 3;
    /** Ice slows walking and striking to this, for this long; electric does this to an overshield. */
    static final double CHILLED = 0.6, CHILL_TIME = 3, ELECTRIC = 2.5;
    /** A kinetic hit knocks a zombie back this many metres for each hundredth of its health. */
    static final double KNOCK = 0.03;

    /**
     * The shove (the right stick's click): everything in front of the player within this many metres goes back this far,
     * the heavy ones half of it and a boss not at all, and cannot strike for this many seconds. It does this damage at
     * room 1, which grows as the monsters' health does; it takes this long, a reload going on after it; and it is ready
     * again after this long.
     */
    static final double SHOVE_REACH = 3, SHOVE_BACK = 4, SHOVE_STUNS = 1, SHOVE_DAMAGE = 10, SHOVE_TAKES = 0.4, SHOVE_EVERY = 3;
    /** How much of what crowds round a player is in front of them, for the simulation only. */
    static final double IN_FRONT = 0.7;

    /** The most of each ammo a player carries, and what everyone starts with. */
    static final int POUCH = 600, START_AMMO = 300;
    /** Under this much kinetic ammo it creeps back at this much a second, so nobody is ever stuck. */
    static final double TRICKLE_UNDER = 90, TRICKLE = 5;

    // -------------------------------------------------------------------------------------------- the monsters

    /**
     * @param health  at room 1, for one player
     * @param shield  an overshield over it, the same way: fire does nothing to it, electric takes it down fast
     * @param speed   metres a second, coming at you
     * @param reach   how near it wants to be to strike, metres
     * @param strike  what a strike does, at room 1
     * @param every   seconds between its strikes
     * @param area    whether a strike hits everyone near its mark
     * @param threat  what it costs out of a room's budget; its loot and points go by this too
     * @param from    the first room it turns up in
     */
    enum Foe {
        ZOMBIE("Zombie", 45, 0, 2.4, 1.8, 10, 1.6, false, 1.0, 1),
        CRAWLER("Crawler", 25, 0, 4.2, 1.5, 6, 1.1, false, 0.7, 2),
        GHOST("Ghost", 36, 0, 3.0, 14, 8, 2.4, false, 1.1, 1),
        SKELETON("Skeleton", 48, 0, 2.6, 22, 6, 1.5, false, 1.3, 3),
        MUMMY("Mummy", 130, 0, 1.9, 1.9, 20, 2.0, false, 2.2, 4),
        HOUND("Grave hound", 38, 0, 6.5, 1.8, 8, 1.2, false, 1.2, 5),
        BLOATED("Bloated corpse", 90, 0, 2.0, 2.5, 35, 3.0, true, 1.8, 5),
        SPECTRE("Spectre", 50, 45, 3.4, 18, 11, 2.2, false, 2.2, 6),
        GRAVEDIGGER("Gravedigger", 330, 0, 2.8, 2.6, 28, 2.4, true, 5.0, 7),
        WRAITH("Wraith", 70, 40, 4.6, 7, 9, 1.0, false, 2.6, 8),
        BANSHEE("Banshee", 85, 35, 2.8, 12, 18, 4.5, true, 2.8, 9),
        GUARD("Risen guard", 85, 70, 2.4, 16, 10, 1.2, false, 3.4, 10),
        /** The three bosses, health for one player at room 1's level. */
        REAPER("Pale Reaper", 1600, 600, 4.0, 5, 28, 3.2, true, 40, 10),
        BEAST("Barrow Beast", 2300, 0, 5.5, 4, 30, 3.4, true, 40, 10),
        SEXTON("Iron Sexton", 1500, 800, 2.6, 20, 9, 1.0, false, 40, 10);

        final String label;
        final double health, shield, speed, reach, strike, every, threat;
        final boolean area;
        final int from;

        Foe(String label, double health, double shield, double speed, double reach, double strike, double every,
            boolean area, double threat, int from) {
            this.label = label;
            this.health = health;
            this.shield = shield;
            this.speed = speed;
            this.reach = reach;
            this.strike = strike;
            this.every = every;
            this.area = area;
            this.threat = threat;
            this.from = from;
        }

        boolean boss() {
            return ordinal() >= REAPER.ordinal();
        }

        boolean melee() {
            return reach < 6;
        }

        /** Too heavy for a shove to throw as far as the others. */
        boolean heavy() {
            return this == MUMMY || this == BLOATED || this == GRAVEDIGGER || this == GUARD;
        }
    }

    static final Foe[] COMMON = Arrays.copyOf(Foe.values(), 12);

    /** Each room's monsters have this much more health than the last one's, and strike this much harder. */
    static final double TOUGHER = 0.10, HARDER = 0.065;
    /** For each player past the first: how much more health they have. */
    static final double COMPANY = 0.06;
    /** The budget of a room for each player: at room 1, and what each room adds. */
    static final double BUDGET = 7.5, BUDGET_MORE = 1.15;
    /** The most monsters up at once: ever, for one player, and for each one more. */
    static final int CROWD = 60, CROWD_FIRST = 7, CROWD_EACH = 4;
    /** The most that strike at one player at a time, near and far. */
    static final int NEAR_AT_ONCE = 3, FAR_AT_ONCE = 3;

    static double health(Foe foe, int room, int players) {
        return foe.health * Math.pow(1 + TOUGHER, room - 1) * (1 + COMPANY * (players - 1)) * alone(foe, players);
    }

    static double shield(Foe foe, int room, int players) {
        return foe.shield * Math.pow(1 + TOUGHER, room - 1) * (1 + COMPANY * (players - 1)) * alone(foe, players);
    }

    /** A boss is one monster for the whole party, so its health goes up with the party as a room's budget does. */
    static double alone(Foe foe, int players) {
        return foe.boss() ? players : 1;
    }

    static double strike(Foe foe, int room) {
        return foe.strike * (1 + HARDER * (room - 1));
    }

    // ----------------------------------------------------------------------------------------------- the rooms

    enum Size {
        HOUSE("House", 16, 0.75, 7, 0.45, 1), HALL("Hall", 40, 1.0, 14, 0.75, 1), FIELD("Field", 100, 1.3, 30, 1, 1),
        STADIUM("Stadium", 230, 1.7, 45, 1, 3), FIVE("Five stadiums", 500, 2.3, 55, 1, 6);

        final String label;
        /** How far across; how much more is in it; how far off its monsters start; how freely you can back away. */
        final double across, more, start, open;
        /** The fewest players it is made for. */
        final int players;

        Size(String label, double across, double more, double start, double open, int players) {
            this.label = label;
            this.across = across;
            this.more = more;
            this.start = start;
            this.open = open;
            this.players = players;
        }
    }

    static final int SAVE_EVERY = 5, BOSS_EVERY = 10;
    /** Mud and fog: from this room on, this often. Mud slows you to {@link #MUD}; fog hides monsters past {@link #FOG} m. */
    static final int FOUL_FROM = 4;
    static final double FOUL = 0.35, MUD = 0.65, FOG = 24;

    // ------------------------------------------------------------------------------------------------ the loot

    /** Each player's ammo and coins from a monster, for each point of threat; both go to the whole party. */
    static final double AMMO = 26, AMMO_MORE = 0.05, COINS = 4, COINS_MORE = 0.06;
    /** Chances for each point of threat: a powerup or a grenade, and a gun. Clearing a room gives each player one. */
    static final double ITEM = 0.10, GUN = 0.035;
    /** One gun in this many is white, at room 1; each room makes it likelier by this much of that. */
    static final double WHITE = 1500, WHITE_MORE = 0.12;
    static final int SLOTS = 10, STACK = 3;
    /** How much of the coins still on you comes home when a run ends; everything else not sent back is gone. */
    static final double COINS_HOME = 0.5;
    /** Guns kept for later runs at most; guns in the shop each time; coins for a hundred ammo. */
    static final int STASH = 10, SHOP = 6, AMMO_PRICE = 20;

    /** Coins the shop asks for a gun. */
    static double price(Gun gun) {
        return Math.round(2 * Math.exp(6.2 * gun.bright())) * 5;
    }

    /** Seven shares for a gun found in this room: how bright it is goes by the room, what is bright in it by luck. */
    static double[] roll(Random random, double room) {
        if (random.nextDouble() < (1 + WHITE_MORE * (room - 1)) / WHITE) {
            return new double[]{128, 128, 128, 128, 85, 85, 85};
        }
        double bright = 0.36 + 0.37 * (1 - Math.exp(-(room - 1) / 12)) + 0.11 * random.nextGaussian();
        double hue = 2 * Math.PI * random.nextDouble(), strong = 0.26 * Math.sqrt(random.nextDouble());
        double[] channel = new double[3];
        for (int i = 0; i < 3; i++) {
            channel[i] = Math.clamp(bright + strong * Math.cos(hue - i * 2 * Math.PI / 3), 0.02, 0.97);
        }
        double[] share = new double[7];
        double red = split(random, 0.5), green = split(random, 0.5);
        share[0] = Math.min(128, 256 * channel[0] * red);
        share[1] = Math.min(128, 256 * channel[0] * (1 - red));
        share[2] = Math.min(128, 256 * channel[1] * green);
        share[3] = Math.min(128, 256 * channel[1] * (1 - green));
        double a = split(random, 1 / 3.0), b = split(random, 1 / 3.0), c = split(random, 1 / 3.0), all = a + b + c;
        share[4] = Math.min(85, 255 * channel[2] * a / all);
        share[5] = Math.min(85, 255 * channel[2] * b / all);
        share[6] = Math.min(85, 255 * channel[2] * c / all);
        return share;
    }

    private static double split(Random random, double middle) {
        return Math.clamp(middle + 0.11 * random.nextGaussian(), middle * 0.4, middle * 1.6);
    }

    static Gun find(Random random, double room) {
        double pick = random.nextDouble();
        Kind kind = Kind.PISTOL;
        for (Kind k : Kind.values()) {
            kind = k;
            pick -= k.common;
            if (pick < 0) {
                break;
            }
        }
        return new Gun(kind, roll(random, room));
    }

    /** The pistol everyone is given: dull gray, #595959. */
    static Gun basic() {
        return Gun.even(Kind.PISTOL, 89 / 255.0);
    }

    /** The powerups, then the grenades. */
    enum Item {
        RELOAD(20), SPEED(20), DAMAGE(15), ELEMENT(15), JUMP(30), AUTO_AIM(10), HEALTH(0), SHIELD(0),
        BLAST(0), FIRE(6), ICE(4), ELECTRIC(0), KINETIC(0);

        final double lasts;

        Item(double lasts) {
            this.lasts = lasts;
        }

        boolean grenade() {
            return ordinal() >= BLAST.ordinal();
        }
    }

    static final double HEAL = 60, SHIELD = 75, MORE_DAMAGE = 1.5, QUICK = 0.5, FAST = 1.3;
    /** A grenade does this at room 1 within this many metres, and grows as the monsters' health does. */
    static final double GRENADE = 90, GRENADE_REACH = 5;

    // --------------------------------------------------------------------------------------------- the players

    static final double HEALTH = 100, MENDS_TO = 60, MENDS = 8, MENDS_AFTER = 5;
    static final double DOWN_FOR = 30, REVIVE = 3, REVIVED_WITH = 50, RETURN_WITH = 60;

    /**
     * How well someone plays, for the simulation only.
     *
     * @param aim      how far off their aim is, degrees, from the hip (half of it aiming down the sights)
     * @param critical how many of their hits land on a weak spot
     * @param near     how many strikes from close by they get out of the way of, and {@code far} from afar
     * @param back     how fast they keep away from what is after them, metres a second
     * @param busy     how much of the time in a fight they are shooting
     * @param wits     how readily they use powerups and grenades
     */
    enum Skill {
        NEW("New", 2.6, 0.07, 0.48, 0.48, 0.6, 0.44, 0.35), REGULAR("Regular", 1.5, 0.18, 0.62, 0.62, 1.2, 0.55, 0.7),
        EXPERT("Expert", 0.9, 0.33, 0.76, 0.76, 1.9, 0.66, 0.95);

        final String label;
        final double aim, critical, near, far, back, busy, wits;

        Skill(String label, double aim, double critical, double near, double far, double back, double busy,
              double wits) {
            this.label = label;
            this.aim = aim;
            this.critical = critical;
            this.near = near;
            this.far = far;
            this.back = back;
            this.busy = busy;
            this.wits = wits;
        }
    }

    /** The chance a shot lands at {@code metres}: a body half a metre across the middle, against every error. */
    static double hits(Gun gun, Skill skill, double metres, double held) {
        boolean sights = metres > 9 && gun.kind != Kind.SHOTGUN;
        double own = skill.aim * (sights ? 0.45 : 1), cone = gun.spread * (sights ? 0.6 : 1);
        double kick = gun.kick * Math.min(1, gun.rate / 6) * (0.4 + Math.min(1, held)) * (sights ? 0.6 : 1);
        double off = Math.sqrt(own * own + cone * cone / 2 + kick * kick / 4);
        double size = Math.toDegrees(Math.atan(0.42 / metres));
        double land = 1 - Math.exp(-size * size / (2 * off * off));
        if (gun.kind == Kind.ROCKET) {
            land = Math.min(1, 1 - Math.exp(-sq(Math.toDegrees(Math.atan(2.2 / metres))) / (2 * off * off)));
        }
        if (gun.kind == Kind.SNIPER) {
            // a scope is no help against what is close
            land *= Math.clamp((metres - 3) / 15, 0.3, 1);
        }
        return Math.min(0.97, land);
    }

    static double sq(double x) {
        return x * x;
    }

    static final class Player {
        final Skill skill;
        final List<Gun> guns = new ArrayList<>(), spare = new ArrayList<>();
        final double[] ammo = new double[4], until = new double[13];
        final int[] items = new int[13];
        double health = HEALTH, shield, hurt = -9, busy, shot, held, swapped, shoved = -9, down, coins, score;
        int hand;
        boolean isDown, out, second = true, reloading;
        Player helping;
        // what the reports are made of
        double used, dealt, taken;
        /** Sent back at save points. */
        final List<Gun> sent = new ArrayList<>();
        double saved;
        int downs;
        final Map<Kind, Double> by = new EnumMap<>(Kind.class);

        Player(Skill skill) {
            this.skill = skill;
        }

        Gun gun() {
            return guns.get(hand);
        }

        boolean up() {
            return !isDown && !out;
        }

        int slots() {
            int n = spare.size();
            for (int i : items) {
                n += (i + STACK - 1) / STACK;
            }
            return n;
        }

        double plenty() {
            double all = 0;
            for (double a : ammo) {
                all += a;
            }
            return all;
        }
    }

    static final class Monster {
        final Foe foe;
        double health, shield, metres, next, chill, burn, burning;
        Player after;
        final double aside;

        Monster(Foe foe, int room, int players, double metres, Player after, Random random) {
            this.foe = foe;
            this.health = health(foe, room, players);
            this.shield = shield(foe, room, players);
            this.metres = metres;
            this.after = after;
            this.next = 0.5 + random.nextDouble() * foe.every;
            this.aside = 4 + 9 * random.nextDouble();
        }

        double from(Player p) {
            return p == after ? metres : Math.hypot(metres, aside);
        }
    }

    // ------------------------------------------------------------------------------------------------- a run

    static final double DT = 0.1;

    static final class Run {
        final Random random;
        final List<Player> party = new ArrayList<>();
        final List<double[]> rooms = new ArrayList<>();
        int room;
        double clock, fighting;
        double coinsSent;
        int seen;
        boolean white;
        Size size;
        boolean foul;
        Size only;
        int stop = 200;
        /** Bosses met and beaten. */
        int met, beaten;
        /** Whether the guns stay as they are (for trying one type alone). */
        boolean fixed;

        Run(long seed, int players, Skill skill) {
            random = new Random(seed);
            for (int i = 0; i < players; i++) {
                Player p = new Player(skill);
                p.guns.add(basic());
                p.ammo[Element.KINETIC.ordinal()] = START_AMMO;
                party.add(p);
            }
        }

        /** Room after room until everyone is down. */
        Run go() {
            while (room < stop) {
                room++;
                for (Player p : party) {
                    if (p.out || p.isDown) {
                        p.out = p.isDown = false;
                        p.health = Math.max(p.health, RETURN_WITH);
                    }
                }
                double before = clock;
                met += room % BOSS_EVERY == 0 ? 1 : 0;
                if (!fight()) {
                    room--;
                    break;
                }
                beaten += room % BOSS_EVERY == 0 ? 1 : 0;
                reward();
                rooms.add(new double[]{clock - before, party.stream().mapToDouble(p -> p.health).average().orElse(0),
                    party.stream().mapToDouble(Player::plenty).average().orElse(0), size.ordinal()});
                clock += 14 + size.across / 14;
                for (Player p : party) {
                    if (p.up()) {
                        p.health = Math.max(p.health, Math.min(MENDS_TO, p.health + 60));
                        p.busy = 0;
                        p.reloading = false;
                        for (Gun g : p.guns) {
                            load(p, g);
                        }
                    }
                }
            }
            return this;
        }

        private Size pickSize() {
            if (only != null) {
                return only;
            }
            if (room % BOSS_EVERY == 0) {
                return party.size() > 6 ? Size.STADIUM : Size.FIELD;
            }
            double[] often = {room < 3 ? 3 : 2, 3, 2.2, 1.2, 0.8};
            double all = 0;
            for (Size s : Size.values()) {
                all += party.size() >= s.players ? often[s.ordinal()] : 0;
            }
            double pick = random.nextDouble() * all;
            for (Size s : Size.values()) {
                pick -= party.size() >= s.players ? often[s.ordinal()] : 0;
                if (pick < 0 && party.size() >= s.players) {
                    return s;
                }
            }
            return Size.HALL;
        }

        /** Fights this room's monsters: true once they are dead, false once the party is. */
        private boolean fight() {
            size = pickSize();
            foul = room >= FOUL_FROM && random.nextDouble() < FOUL;
            int n = party.size();
            List<Foe> waiting = new ArrayList<>();
            double budget = (BUDGET + BUDGET_MORE * (room - 1)) * size.more * n;
            if (room % BOSS_EVERY == 0) {
                waiting.add(Foe.values()[Foe.REAPER.ordinal() + (room / BOSS_EVERY - 1) % 3]);
                budget *= 0.25;
            }
            while (budget > 0) {
                Foe foe = COMMON[random.nextInt(COMMON.length)];
                if (foe.from > room || foe.threat > budget + 1 || foe.threat > 3 && random.nextInt(3) > 0) {
                    if (foe.from > room || budget > 1) {
                        continue;
                    }
                    foe = Foe.ZOMBIE;
                }
                waiting.add(foe);
                budget -= foe.threat;
            }
            int crowd = Math.min(CROWD, CROWD_FIRST + CROWD_EACH * (n - 1) + room / 4);
            int wave = Math.max(3, (int) Math.ceil(waiting.size() / 3.0));
            List<Monster> alive = new ArrayList<>();
            double t = 0;
            int came = 0;
            double walk = 0;
            while (true) {
                // the next wave, once most of this one is dead
                if (!waiting.isEmpty() && (alive.size() <= wave / 4 || came > 0)) {
                    if (came == 0) {
                        came = wave;
                        walk = 2 + size.across / 14;
                    }
                    walk -= DT;
                    while (walk <= 0 && came > 0 && !waiting.isEmpty() && alive.size() < crowd) {
                        Foe foe = waiting.remove(waiting.size() - 1);
                        double far = size.start * (0.7 + 0.6 * random.nextDouble()) * (foul ? 0.7 : 1);
                        Player after = anyone();
                        alive.add(new Monster(foe, room, n, Math.max(far, 5), after, random));
                        came--;
                    }
                    if (waiting.isEmpty()) {
                        came = 0;
                    }
                }
                if (alive.isEmpty() && waiting.isEmpty()) {
                    break;
                }
                t += DT;
                clock += DT;
                fighting += DT;
                for (Player p : party) {
                    act(p, alive);
                }
                come(alive);
                if (party.stream().noneMatch(Player::up)) {
                    Player last = party.get(0);
                    if (n == 1 && last.second) {
                        last.second = false;
                        last.isDown = false;
                        last.health = REVIVED_WITH;
                        last.hurt = clock;
                        for (Monster m : alive) {
                            m.metres = Math.max(m.metres, 10);
                        }
                    } else {
                        return false;
                    }
                }
                if (t > 1500) {
                    return false;
                }
            }
            return true;
        }

        private Player anyone() {
            List<Player> up = party.stream().filter(Player::up).toList();
            return up.isEmpty() ? party.get(0) : up.get(random.nextInt(up.size()));
        }

        // ---------------------------------------------------------------------------------- what a player does

        private void act(Player p, List<Monster> alive) {
            if (p.out) {
                return;
            }
            if (p.isDown) {
                p.down += DT;
                if (p.down > DOWN_FOR) {
                    p.out = true;
                    p.isDown = false;
                }
                return;
            }
            if (clock - p.hurt > MENDS_AFTER && p.health < MENDS_TO) {
                p.health = Math.min(MENDS_TO, p.health + MENDS * DT);
            }
            int k = Element.KINETIC.ordinal();
            if (p.ammo[k] < TRICKLE_UNDER) {
                p.ammo[k] += TRICKLE * DT;
            }
            if (alive.isEmpty()) {
                return;
            }
            // someone down, and nobody helping yet: the freest goes
            if (p.helping != null) {
                if (!p.helping.isDown) {
                    p.helping = null;
                } else {
                    p.busy -= DT;
                    if (p.busy <= 0) {
                        p.helping.isDown = false;
                        p.helping.health = REVIVED_WITH;
                        p.helping.hurt = clock;
                        p.score += 50 * room;
                        p.helping = null;
                    }
                    return;
                }
            } else {
                int close = 0;
                for (Monster m : alive) {
                    close += m.after == p && m.metres < 6 ? 1 : 0;
                }
                if (close <= 1) {
                    for (Player other : party) {
                        if (other.isDown && other.down > 2 && party.stream().noneMatch(q -> q.helping == other)) {
                            p.helping = other;
                            p.busy = REVIVE + 1 + size.start / 9 * random.nextDouble();
                            p.reloading = false;
                            return;
                        }
                    }
                }
            }
            shove(p, alive);
            useItems(p, alive);
            if (p.busy > 0) {
                p.busy -= DT;
                if (p.busy > 0) {
                    return;
                }
                if (p.reloading) {
                    p.reloading = false;
                    load(p, p.gun());
                }
            }
            Monster target = target(p, alive);
            if (target == null) {
                return;
            }
            double far = target.from(p);
            choose(p, far);
            Gun gun = p.gun();
            if (gun.loaded == 0) {
                p.busy = gun.reload * (p.until[Item.RELOAD.ordinal()] > clock ? QUICK : 1);
                p.reloading = true;
                p.held = 0;
                return;
            }
            p.shot -= DT;
            if (random.nextDouble() > p.skill.busy) {
                p.shot = Math.max(p.shot, 0);
                p.held = Math.max(0, p.held - DT);
                return;
            }
            p.held = Math.min(1, p.held + DT);
            while (p.shot <= 0 && gun.loaded > 0 && target != null) {
                p.shot += 1 / gun.rate;
                gun.loaded--;
                p.used += gun.kind.ammo;
                fire(p, gun, target, alive);
                if (target.health <= 0) {
                    target = target(p, alive);
                }
            }
        }

        /** Who to shoot: what is nearly on them first, then what shoots, then the nearest. */
        private Monster target(Player p, List<Monster> alive) {
            Monster best = null;
            double most = -1;
            for (Monster m : alive) {
                double d = m.from(p);
                if (m.health <= 0 || foul && d > FOG) {
                    continue;
                }
                double soon = m.after == p ? 1.3 : 1;
                double worth = soon * (m.foe.melee() ? 30 / (4 + d / m.foe.speed * 2.4) : 4 + 20 / (6 + d))
                    * (m.health < 60 ? 1.1 : 1);
                if (worth > most) {
                    most = worth;
                    best = m;
                }
            }
            return best;
        }

        /** The best gun in hand for this distance: changed for one much better, or when the magazine is empty. */
        private void choose(Player p, double far) {
            Gun now = p.gun();
            int best = p.hand;
            double most = 0;
            for (int i = 0; i < p.guns.size(); i++) {
                Gun g = p.guns.get(i);
                if (g.loaded == 0 && !any(p, g)) {
                    continue;
                }
                double worth = g.worth(p.skill, far) * (g.loaded == 0 ? 0.45 : 1);
                // running low: what does most for its ammo counts for more
                if (p.plenty() < 350) {
                    worth *= Math.min(2, Math.sqrt(g.damage * g.kind.pellets / g.kind.ammo));
                }
                worth *= i == p.hand ? (now.loaded > 0 ? 1.35 : 1.1) : 1;
                if (worth > most) {
                    most = worth;
                    best = i;
                }
            }
            if (best != p.hand && clock - p.swapped > 1.2) {
                p.hand = best;
                p.swapped = clock;
                p.held = 0;
                p.shot = p.gun().swap();
            }
        }

        private static boolean any(Player p, Gun g) {
            for (double a : p.ammo) {
                if (a >= g.kind.ammo) {
                    return true;
                }
            }
            return false;
        }

        /** Fills a magazine with the ammo there is most of. */
        private void load(Player p, Gun g) {
            int want = g.magazine - g.loaded;
            if (want <= 0) {
                return;
            }
            Element most = g.element;
            for (Element e : Element.values()) {
                double have = p.ammo[e.ordinal()] * (e == g.element ? 1.2 : 1);
                if (have > p.ammo[most.ordinal()] * 1.2) {
                    most = e;
                }
            }
            if (most != g.element) {
                p.ammo[g.element.ordinal()] = Math.min(POUCH, p.ammo[g.element.ordinal()] + g.loaded * g.kind.ammo);
                g.element = most;
                g.loaded = 0;
                want = g.magazine;
            }
            int rounds = (int) Math.min(want, p.ammo[most.ordinal()] / g.kind.ammo);
            g.loaded += rounds;
            p.ammo[most.ordinal()] -= rounds * g.kind.ammo;
        }

        private void fire(Player p, Gun gun, Monster target, List<Monster> alive) {
            double far = target.from(p);
            boolean sure = p.until[Item.AUTO_AIM.ordinal()] > clock;
            double land = sure ? 0.97 : hits(gun, p.skill, far, p.held) * (foul && far > 12 ? 0.8 : 1);
            double weak = sure ? 0.85 : p.skill.critical * (gun.kind == Kind.SNIPER ? 1.3 : 1);
            double more = p.until[Item.DAMAGE.ordinal()] > clock ? MORE_DAMAGE : 1;
            boolean charged = p.until[Item.ELEMENT.ordinal()] > clock;
            if (gun.kind == Kind.ROCKET) {
                if (random.nextDouble() < land) {
                    for (Monster m : alive) {
                        double off = m == target ? 0 : Math.abs(m.metres - target.metres)
                            + (m.after == target.after ? 5 : 11) * random.nextDouble();
                        if (off < BLAST) {
                            hurt(p, gun, m, gun.damage * more * (1 - off / BLAST / 2), charged, true);
                        }
                    }
                }
                return;
            }
            double sum = 0;
            for (int i = 0; i < gun.kind.pellets; i++) {
                if (random.nextDouble() < land) {
                    sum += gun.damage * more * (random.nextDouble() < weak ? gun.kind.critical : 1);
                }
            }
            if (sum > 0) {
                hurt(p, gun, target, sum, charged, true);
                if (gun.kind == Kind.SNIPER && random.nextInt(4) == 0 && alive.size() > 1) {
                    Monster behind = alive.get(random.nextInt(alive.size()));
                    if (behind != target) {
                        hurt(p, gun, behind, sum, charged, true);
                    }
                }
            }
        }

        private void hurt(Player p, Gun gun, Monster m, double damage, boolean charged, boolean element) {
            if (m.health <= 0) {
                return;
            }
            Element e = gun == null ? Element.KINETIC : gun.element;
            boolean holds = element && gun != null
                && (charged || random.nextDouble() < TAKES_HOLD * gun.kind.ammo);
            double left = damage;
            if (m.shield > 0) {
                double through = e == Element.ELECTRIC ? ELECTRIC * (charged ? 1.5 : 1) : 1;
                double off = Math.min(m.shield, left * through);
                m.shield -= off;
                left -= off / through;
            }
            double done = Math.min(m.health, left), before = m.health;
            m.health -= left;
            if (m.foe.boss()) {
                double quarter = health(m.foe, room, party.size()) / 4;
                if (Math.ceil(before / quarter) > Math.ceil(m.health / quarter) && m.health > 0) {
                    for (Player q : party) {
                        q.health = q.up() ? Math.min(HEALTH, q.health + HEAL) : q.health;
                    }
                }
            }
            if (gun != null) {
                p.by.merge(gun.kind, damage - left + done, Double::sum);
            }
            p.dealt += damage - left + done;
            if (holds && e == Element.FIRE && m.health > 0) {
                m.burn = m.burn * Math.max(0, m.burning) / BURN_TIME + left * BURNS * (charged ? 2 : 1) / BURN_TIME;
                m.burning = BURN_TIME;
            } else if (holds && e == Element.ICE) {
                m.chill = CHILL_TIME;
            } else if (e == Element.KINETIC && !m.foe.boss()) {
                m.metres += KNOCK * 100 * damage / Math.max(60, m.foe.health) / Math.pow(1 + TOUGHER, room - 1)
                    * (charged ? 2 : 1) * 0.6;
            }
            if (m.health <= 0) {
                killed(p, m);
            }
        }

        /** Throws back what crowds in: two or more within reach, or only one during a reload or when badly hurt. */
        private void shove(Player p, List<Monster> alive) {
            if (clock - p.shoved < SHOVE_EVERY) {
                return;
            }
            List<Monster> near = alive.stream()
                .filter(m -> m.after == p && m.health > 0 && m.metres <= SHOVE_REACH && !m.foe.boss()).toList();
            if (near.size() < (p.reloading || p.health < 45 ? 1 : 2) || random.nextDouble() > p.skill.wits * DT * 5) {
                return;
            }
            p.shoved = clock;
            p.busy = Math.max(0, p.busy) + SHOVE_TAKES;
            for (Monster m : near) {
                if (random.nextDouble() < IN_FRONT) {
                    m.metres += SHOVE_BACK * (m.foe.heavy() ? 0.5 : 1);
                    m.next = Math.max(m.next, 0) + SHOVE_STUNS;
                    hurt(p, null, m, SHOVE_DAMAGE * Math.pow(1 + TOUGHER, room - 1), false, false);
                }
            }
        }

        private void useItems(Player p, List<Monster> alive) {
            if (random.nextDouble() > p.skill.wits * DT * 0.8) {
                return;
            }
            if (p.health < 45 && p.items[Item.HEALTH.ordinal()] > 0) {
                p.items[Item.HEALTH.ordinal()]--;
                p.health = Math.min(HEALTH, p.health + HEAL);
                return;
            }
            int near = 0;
            boolean boss = false;
            for (Monster m : alive) {
                near += m.after == p && m.metres < 16 ? 1 : 0;
                boss |= m.foe.boss();
            }
            if (near < 3 && !boss) {
                return;
            }
            Item[] all = Item.values();
            int start = random.nextInt(all.length);
            for (int i = 0; i < all.length; i++) {
                Item item = all[(start + i) % all.length];
                if (p.items[item.ordinal()] == 0 || item == Item.HEALTH || p.until[item.ordinal()] > clock) {
                    continue;
                }
                p.items[item.ordinal()]--;
                if (item == Item.SHIELD) {
                    p.shield = SHIELD;
                } else if (!item.grenade()) {
                    p.until[item.ordinal()] = clock + item.lasts;
                } else {
                    grenade(p, item, alive);
                    p.busy = 0.8;
                    p.reloading = false;
                }
                return;
            }
        }

        private void grenade(Player p, Item item, List<Monster> alive) {
            double damage = GRENADE * Math.pow(1 + TOUGHER, room - 1);
            for (Monster m : new ArrayList<>(alive)) {
                if (m.after != p || m.metres > 16 || random.nextDouble() > 0.6) {
                    continue;
                }
                switch (item) {
                    case FIRE -> {
                        m.burn += damage * 1.1 / BURN_TIME;
                        m.burning = BURN_TIME;
                    }
                    case ICE -> {
                        m.chill = item.lasts + CHILL_TIME;
                        m.next += item.lasts;
                        hurt(p, null, m, damage * 0.3, false, false);
                    }
                    case ELECTRIC -> {
                        m.shield = 0;
                        hurt(p, null, m, damage * 0.6, false, false);
                    }
                    case KINETIC -> {
                        m.metres += m.foe.boss() ? 0 : 8;
                        hurt(p, null, m, damage * 0.4, false, false);
                    }
                    default -> hurt(p, null, m, damage, false, false);
                }
            }
        }

        // --------------------------------------------------------------------------------- what the monsters do

        private void come(List<Monster> alive) {
            Map<Player, int[]> on = new java.util.IdentityHashMap<>();
            for (Monster m : alive) {
                if (m.health <= 0) {
                    continue;
                }
                if (m.burning > 0) {
                    m.burning -= DT;
                    m.health -= m.burn * DT;
                    if (m.health <= 0) {
                        killed(m.after, m);
                        continue;
                    }
                }
                if (!m.after.up()) {
                    m.after = anyone();
                    m.metres = Math.hypot(m.metres, m.aside);
                    if (!m.after.up()) {
                        continue;
                    }
                }
                Player p = m.after;
                double slow = m.chill > 0 ? CHILLED : 1;
                m.chill -= DT;
                if (m.metres > m.foe.reach) {
                    double away = p.skill.back * size.open * (foul ? MUD : 1) * (p.helping != null ? 0 : 1)
                        * (p.until[Item.SPEED.ordinal()] > clock ? 2 * FAST - 1 : 1) * (p.until[Item.JUMP.ordinal()] > clock ? 1.2 : 1);
                    double speed = m.foe.speed * slow;
                    m.metres -= Math.max(speed * 0.3, speed - (m.metres < 12 ? away : 0)) * DT;
                    continue;
                }
                int[] n = on.computeIfAbsent(p, q -> new int[2]);
                int which = m.foe.melee() ? 0 : 1;
                if (n[which]++ >= (which == 0 ? NEAR_AT_ONCE : FAR_AT_ONCE)) {
                    continue;
                }
                m.next -= DT * slow;
                if (m.next > 0) {
                    continue;
                }
                m.next = m.foe.every * (0.85 + 0.3 * random.nextDouble());
                double clear = which == 0 ? p.skill.near * (0.7 + 0.3 * size.open) * (foul ? 0.85 : 1) : p.skill.far;
                clear *= 1.04 - p.gun().weight / 50;
                if (p.helping != null) {
                    clear *= 0.5;
                }
                if (m.foe.area) {
                    clear *= 0.9;
                }
                if (m.foe.boss()) {
                    // a boss shows what is coming
                    clear = 1 - (1 - clear) * 0.5;
                }
                if (random.nextDouble() < clear) {
                    continue;
                }
                hit(p, strike(m.foe, room));
                for (int i = 0; m.foe.boss() && i < (party.size() - 1) / 3.0; i++) {
                    Player other = anyone();
                    if (other != p && random.nextDouble() > clear) {
                        hit(other, strike(m.foe, room));
                    }
                }
                if (m.foe.area && party.size() > 1 && random.nextInt(3) == 0) {
                    Player other = anyone();
                    if (other != p) {
                        hit(other, strike(m.foe, room) * 0.6);
                    }
                }
                if (m.foe == Foe.BLOATED) {
                    m.health = 0;
                }
            }
            alive.removeIf(m -> m.health <= 0);
        }

        private void hit(Player p, double damage) {
            if (!p.up()) {
                return;
            }
            p.taken += damage;
            p.hurt = clock;
            double off = Math.min(p.shield, damage);
            p.shield -= off;
            p.health -= damage - off;
            if (p.health <= 0) {
                p.health = 0;
                p.isDown = true;
                p.down = 0;
                p.downs++;
                p.helping = null;
                p.busy = 0;
                p.reloading = false;
            }
        }

        // ------------------------------------------------------------------------------------------------- loot

        private void killed(Player by, Monster m) {
            by.score += 10 * m.foe.threat * (1 + 0.1 * (room - 1));
            int n = party.size();
            double share = m.foe.threat * AMMO * (1 + AMMO_MORE * (room - 1)) * (1 + COMPANY * (n - 1)) / n * (0.7 + 0.6 * random.nextDouble());
            double pick = random.nextDouble();
            Element e = pick < 0.4 ? Element.KINETIC : pick < 0.6 ? Element.FIRE : pick < 0.8 ? Element.ICE : Element.ELECTRIC;
            for (Player p : party) {
                p.ammo[e.ordinal()] = Math.min(POUCH, p.ammo[e.ordinal()] + share);
                p.coins += m.foe.threat * COINS * (1 + COINS_MORE * (room - 1)) / n;
            }
            double items = m.foe.threat * ITEM;
            while (random.nextDouble() < items) {
                items--;
                give(Item.values()[random.nextInt(13)]);
            }
            double guns = m.foe.threat * GUN;
            while (random.nextDouble() < guns) {
                guns--;
                offer(find(random, room), null);
            }
        }

        private void give(Item item) {
            int start = random.nextInt(party.size());
            for (int i = 0; i < party.size(); i++) {
                Player p = party.get((start + i) % party.size());
                if (p.items[item.ordinal()] < STACK && (p.items[item.ordinal()] > 0 || p.slots() < SLOTS)) {
                    p.items[item.ordinal()]++;
                    return;
                }
            }
        }

        private void reward() {
            for (Player p : party) {
                p.score += 100 * room;
                offer(find(random, room + (room % BOSS_EVERY == 0 ? 5 : 0)), p);
            }
            if (room % SAVE_EVERY == 0) {
                for (Player p : party) {
                    p.sent.addAll(p.spare);
                    p.spare.clear();
                    p.saved += p.coins;
                    coinsSent += p.coins / party.size();
                    p.coins = 0;
                }
            }
        }

        /** A gun on the ground: {@code first} looks at it, then the others; whoever it helps most takes it. */
        private void offer(Gun gun, Player first) {
            if (fixed) {
                return;
            }
            seen++;
            white |= gun.bright() > 0.999;
            Player best = null;
            double most = 1.03;
            for (Player p : party) {
                double gain = gain(p, gun) * (p == first ? 1.1 : 1);
                if (gain > most) {
                    most = gain;
                    best = p;
                }
            }
            if (best == null) {
                Player keeper = first != null ? first : party.get(random.nextInt(party.size()));
                if (keeper.slots() < SLOTS && gun.bright() > 0.4) {
                    keeper.spare.add(gun);
                }
                return;
            }
            if (best.guns.size() < 3) {
                best.guns.add(gun);
                return;
            }
            int out = 0;
            double keep = -1;
            for (int i = 0; i < 3; i++) {
                double with = loadout(best.skill, best.guns, i, gun);
                if (with > keep) {
                    keep = with;
                    out = i;
                }
            }
            Gun old = best.guns.set(out, gun);
            best.ammo[old.element.ordinal()] = Math.min(POUCH, best.ammo[old.element.ordinal()] + old.loaded * old.kind.ammo);
            old.loaded = 0;
            if (best.slots() < SLOTS) {
                best.spare.add(old);
            }
        }

        private double gain(Player p, Gun gun) {
            double now = loadout(p.skill, p.guns, -1, null), then = 0;
            if (p.guns.size() < 3) {
                List<Gun> with = new ArrayList<>(p.guns);
                with.add(gun);
                return loadout(p.skill, with, -1, null) / now;
            }
            for (int i = 0; i < 3; i++) {
                then = Math.max(then, loadout(p.skill, p.guns, i, gun));
            }
            return then / now;
        }
    }

    /** How good three guns are together: the best of them close up, across a hall, across a field and beyond. */
    static double loadout(Skill skill, List<Gun> guns, int swap, Gun in) {
        double[] metres = {4, 10, 20, 40}, often = {0.35, 0.35, 0.2, 0.1};
        double sum = 0;
        for (int i = 0; i < metres.length; i++) {
            double first = 0, second = 0;
            for (int j = 0; j < guns.size(); j++) {
                Gun g = j == swap ? in : guns.get(j);
                double w = g.worth(skill, metres[i]) * Math.min(1.3, Math.sqrt(Math.sqrt(g.damage * g.kind.pellets / g.kind.ammo / 2)));
                if (w > first) {
                    second = first;
                    first = w;
                } else if (w > second) {
                    second = w;
                }
            }
            sum += often[i] * (first + 0.35 * second);
        }
        return sum;
    }

    // ---------------------------------------------------------------------------------------------- the reports

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        String what = args.length > 0 ? args[0] : "all";
        int n = args.length > 1 ? Integer.parseInt(args[1]) : 300;
        if (what.equals("all") || what.equals("guns")) {
            guns();
        }
        if (what.equals("all") || what.equals("monsters")) {
            monsters();
        }
        if (what.equals("all") || what.equals("loot")) {
            loot();
        }
        if (what.equals("all") || what.equals("types")) {
            types();
        }
        if (what.equals("all") || what.equals("runs")) {
            runs(n);
        }
        if (what.equals("all") || what.equals("careers")) {
            careers();
        }
    }

    static void guns() {
        System.out.println("GUNS  a middling one (#808080), then the dullest and the brightest (white)");
        System.out.printf("%-16s %14s %14s %13s %13s %13s %14s %12s %5s  %s%n", "", "damage", "shots/s", "spread", "kick",
            "weight", "reload s", "magazine", "ammo", "damage/s with reloads; per ammo");
        for (Kind k : Kind.values()) {
            Gun mid = Gun.even(k, 0.5), low = Gun.even(k, 0), top = Gun.even(k, 1);
            System.out.printf("%-16s %s %s %s %s %s %s %4d %3d-%-4d %5d  %4.0f (%.0f-%.0f); %.2f%n", k.label,
                three(low.damage * k.pellets, mid.damage * k.pellets, top.damage * k.pellets), three(low.rate, mid.rate, top.rate),
                three(low.spread, mid.spread, top.spread), three(low.kick, mid.kick, top.kick),
                three(low.weight, mid.weight, top.weight), three(low.reload, mid.reload, top.reload),
                mid.magazine, low.magazine, top.magazine, k.ammo, mid.sustained(), low.sustained(), top.sustained(),
                k.damage * k.pellets / k.ammo);
        }
        Gun b = basic();
        System.out.printf("Basic pistol     %.1f damage, %.1f/s, %.1f s reload, %d rounds: %.0f a second%n", b.damage, b.rate,
            b.reload, b.magazine, b.sustained());
        for (Skill s : Skill.values()) {
            System.out.println("\nDamage a second by distance, middling guns, " + s.label.toLowerCase() + " player (misses and reloads counted)");
            System.out.printf("%-16s", "metres");
            int[] at = {2, 5, 10, 15, 20, 30, 40, 60, 80, 100};
            for (int d : at) {
                System.out.printf("%6d", d);
            }
            System.out.println();
            for (Kind k : Kind.values()) {
                Gun g = Gun.even(k, 0.5);
                System.out.printf("%-16s", k.label);
                for (int d : at) {
                    double weak = 1 + s.critical * (k == Kind.SNIPER ? 1.3 : 1) * (k.critical - 1);
                    System.out.printf("%6.0f", g.sustained() * hits(g, s, d, 0.5) * weak * (k == Kind.ROCKET && d >= 8 ? 2.2 : 1));
                }
                System.out.println();
            }
        }
        System.out.println();
    }

    private static String three(double low, double mid, double top) {
        String f = mid >= 20 ? "%.0f" : mid >= 3 ? "%.1f" : "%.2f";
        return String.format("%14s", String.format(f + " (" + f + "-" + f + ")", mid, low, top));
    }

    static void monsters() {
        System.out.println("MONSTERS  health+overshield at rooms 1, 10, 20, 30 for one player; strike at the same");
        for (Foe f : Foe.values()) {
            StringBuilder s = new StringBuilder(String.format("%-15s", f.label));
            for (int r : new int[]{1, 10, 20, 30}) {
                s.append(String.format("%12s", String.format("%.0f%s", health(f, r, 1), f.shield > 0 ? "+" + Math.round(shield(f, r, 1)) : "")));
            }
            s.append("   ");
            for (int r : new int[]{1, 10, 20, 30}) {
                s.append(String.format("%5.0f", strike(f, r)));
            }
            s.append(String.format("   %.1f m/s, within %.0f m, every %.1f s, threat %.1f, from room %d", f.speed, f.reach, f.every, f.threat, f.from));
            System.out.println(s);
        }
        System.out.println();
    }

    static void loot() {
        System.out.println("GUNS FOUND  by room: brightness (10th, middle, 90th in a hundred), damage/s against a middling gun, one white in");
        for (int room : new int[]{1, 3, 5, 10, 15, 20, 30, 40}) {
            Random random = new Random(room);
            int n = 60000;
            double[] bright = new double[n], worth = new double[n];
            StringBuilder some = new StringBuilder();
            for (int i = 0; i < n; i++) {
                Gun g = find(random, room);
                bright[i] = g.bright();
                worth[i] = g.sustained() / Gun.even(g.kind, 0.5).sustained();
                if (i < 8) {
                    some.append(String.format(" #%02x%02x%02x", g.red, g.green, g.blue));
                }
            }
            Arrays.sort(bright);
            Arrays.sort(worth);
            System.out.printf("room %2d  %.2f %.2f %.2f   x%.2f x%.2f x%.2f   1 in %.0f  %s%n", room, bright[n / 10], bright[n / 2], bright[n * 9 / 10],
                worth[n / 10], worth[n / 2], worth[n * 9 / 10], WHITE / (1 + WHITE_MORE * (room - 1)), some);
        }
        System.out.println();
    }

    static void types() {
        System.out.println("ONE TYPE ALONE  a regular player, three middling guns of one type, rooms 1 to 12: seconds a room / damage taken a room / rooms cleared");
        System.out.printf("%-16s", "");
        for (Size s : new Size[]{Size.HOUSE, Size.HALL, Size.FIELD}) {
            System.out.printf("%24s", s.label);
        }
        System.out.println();
        for (Kind k : Kind.values()) {
            System.out.printf("%-16s", k.label);
            for (Size s : new Size[]{Size.HOUSE, Size.HALL, Size.FIELD}) {
                double[] sum = IntStream.range(0, 200).parallel().mapToObj(i -> alone(new Run(i, 1, Skill.REGULAR), k, s)).reduce(new double[3], (a, b) -> new double[]{a[0] + b[0], a[1] + b[1], a[2] + b[2]});
                System.out.printf("%24s", String.format("%.0f / %.0f / %.1f", sum[0] / 200, sum[1] / 200, sum[2] / 200));
            }
            System.out.println();
        }
        System.out.println();
    }

    private static double[] alone(Run run, Kind k, Size s) {
        Player p = run.party.get(0);
        p.guns.clear();
        for (int i = 0; i < 3; i++) {
            p.guns.add(Gun.even(k, 0.5));
        }
        Arrays.fill(p.ammo, POUCH);
        run.only = s;
        run.stop = 12;
        run.fixed = true;
        run.go();
        int rooms = Math.max(1, run.room);
        return new double[]{run.fighting / (rooms + 0.5), p.taken / (rooms + 0.5), run.room};
    }

    record Outcome(int room, double minutes, double coins, double ammo, double downs, double bright, double[] by, double seconds, double score, int met, int beaten, int seen, boolean white) {}

    static Outcome outcome(Run run) {
        double all = 0;
        double[] by = new double[Kind.values().length];
        for (Player p : run.party) {
            for (Map.Entry<Kind, Double> e : p.by.entrySet()) {
                by[e.getKey().ordinal()] += e.getValue();
                all += e.getValue();
            }
        }
        for (int i = 0; i < by.length; i++) {
            by[i] /= Math.max(1, all);
        }
        int n = run.party.size();
        return new Outcome(run.room, run.clock / 60, run.coinsSent + run.party.stream().mapToDouble(p -> p.coins).sum() / n * COINS_HOME, run.rooms.stream().mapToDouble(r -> r[2]).average().orElse(0),
            run.party.stream().mapToInt(p -> p.downs).sum() / (double) n,
            run.party.stream().flatMap(p -> p.guns.stream()).mapToDouble(Gun::bright).average().orElse(0), by,
            run.rooms.stream().mapToDouble(r -> r[0]).average().orElse(0), run.party.stream().mapToDouble(p -> p.score).sum() / n,
            run.met, run.beaten, run.seen, run.white);
    }

    static void runs(int n) {
        System.out.println("RUNS  " + n + " of each: rooms cleared (10th, middle, 90th in a hundred), minutes, seconds a room, ammo carried, downs, coins sent back, score, share of damage by gun");
        for (Skill skill : Skill.values()) {
            for (int party : new int[]{1, 2, 4, 8, 16}) {
                int runs = party > 8 ? n / 2 : n;
                List<Outcome> all = IntStream.range(0, runs).parallel().mapToObj(i -> outcome(new Run(i * 7919L + party, party, skill).go())).toList();
                report(skill.label + ", " + party, all);
            }
        }
        System.out.println();
    }

    private static void report(String name, List<Outcome> all) {
        int n = all.size();
        int[] rooms = all.stream().mapToInt(Outcome::room).sorted().toArray();
        StringBuilder by = new StringBuilder();
        for (Kind k : Kind.values()) {
            by.append(String.format("%3.0f", 100 * all.stream().mapToDouble(o -> o.by[k.ordinal()]).average().orElse(0)));
        }
        double[] minutes = all.stream().mapToDouble(Outcome::minutes).sorted().toArray();
        System.out.printf("%-12s %3d %3d %3d   %4.0f min   %4.0f s   %5.0f ammo   %4.1f downs   %5.0f coins   %7.0f   bright %.2f   %s   first boss %.0f%% of %.0f%%   %.0f guns seen, white in %.1f%%%n", name,
            rooms[n / 10], rooms[n / 2], rooms[n * 9 / 10], minutes[n / 2],
            all.stream().mapToDouble(Outcome::seconds).average().orElse(0), all.stream().mapToDouble(Outcome::ammo).average().orElse(0),
            all.stream().mapToDouble(Outcome::downs).average().orElse(0), all.stream().mapToDouble(Outcome::coins).average().orElse(0),
            all.stream().mapToDouble(Outcome::score).average().orElse(0), all.stream().mapToDouble(Outcome::bright).average().orElse(0), by,
            100.0 * all.stream().filter(o -> o.beaten > 0).count() / Math.max(1, all.stream().filter(o -> o.met > 0).count()),
            100.0 * all.stream().filter(o -> o.met > 0).count() / n, all.stream().mapToInt(Outcome::seen).average().orElse(0),
            100.0 * all.stream().filter(Outcome::white).count() / n);
    }

    /** What a player has between runs. */
    static final class Account {
        final List<Gun> stash = new ArrayList<>();
        double coins;
        int best;
    }

    /**
     * Runs in a row by the same people. Each takes their two best saved guns along (gone, unless they send guns back
     * again), buys a gun from the shop if one beats what they have and they can pay, and ammo with a third of the
     * rest. At a save point they send their spare guns and all their coins; half the coins on them at the end come
     * home too.
     */
    static void careers() {
        System.out.println("CAREERS  100 of each, 40 runs in a row: middle of rooms cleared in runs 1, 2-5, 6-10, 11-20, 21-40; then saved guns, their middle brightness, coins held, at the end");
        int[][] spans = {{0, 1}, {1, 5}, {5, 10}, {10, 20}, {20, 40}};
        for (Skill skill : Skill.values()) {
            for (int party : new int[]{1, 4}) {
                List<double[]> all = IntStream.range(0, 100).parallel().mapToObj(i -> career(i * 104729L + party, party, skill)).toList();
                StringBuilder s = new StringBuilder(String.format("%-12s", skill.label + ", " + party));
                for (int[] span : spans) {
                    double[] rooms = all.stream().flatMapToDouble(c -> Arrays.stream(c, span[0], span[1])).sorted().toArray();
                    s.append(String.format("%5.0f", rooms[rooms.length / 2]));
                }
                s.append(String.format("   %4.1f guns, %.2f, %.0f coins; a white gun seen in %.0f%% of careers", all.stream().mapToDouble(c -> c[40]).average().orElse(0),
                    all.stream().mapToDouble(c -> c[41]).average().orElse(0), all.stream().mapToDouble(c -> c[42]).average().orElse(0),
                    100 * all.stream().mapToDouble(c -> c[43]).average().orElse(0)));
                System.out.println(s);
            }
        }
        System.out.println();
    }

    private static double[] career(long seed, int party, Skill skill) {
        Random random = new Random(seed);
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < party; i++) {
            accounts.add(new Account());
        }
        double[] told = new double[44];
        for (int r = 0; r < 40; r++) {
            Run run = new Run(random.nextLong(), party, skill);
            for (int i = 0; i < party; i++) {
                Account a = accounts.get(i);
                Player p = run.party.get(i);
                a.stash.sort((x, y) -> Double.compare(y.bright(), x.bright()));
                while (p.guns.size() < 3 && !a.stash.isEmpty()) {
                    p.guns.add(a.stash.remove(0));
                }
                for (int g = 0; g < SHOP; g++) {
                    Gun gun = find(random, Math.max(1, a.best));
                    if (price(gun) < a.coins * 0.8 && run.gain(p, gun) > 1.1) {
                        a.coins -= price(gun);
                        run.offer(gun, p);
                    }
                }
                for (int e = 0; e < 4 && a.coins > AMMO_PRICE * 2; e++) {
                    double more = Math.min(3, Math.floor(a.coins * 0.3 / AMMO_PRICE));
                    a.coins -= more * AMMO_PRICE;
                    p.ammo[e] = Math.min(POUCH, p.ammo[e] + more * 100);
                }
            }
            run.go();
            told[r] = run.room;
            for (int i = 0; i < party; i++) {
                Account a = accounts.get(i);
                Player p = run.party.get(i);
                a.best = Math.max(a.best, run.room);
                a.coins += p.saved + p.coins * COINS_HOME;
                a.stash.addAll(p.sent);
                a.stash.sort((x, y) -> Double.compare(y.bright(), x.bright()));
                while (a.stash.size() > STASH) {
                    a.stash.remove(a.stash.size() - 1);
                }
            }
            told[43] = Math.max(told[43], run.white ? 1 : 0);
        }
        for (Account a : accounts) {
            told[40] += a.stash.size() / (double) party;
            told[41] += a.stash.stream().mapToDouble(Gun::bright).average().orElse(0) / party;
            told[42] += a.coins / party;
        }
        return told;
    }
}
