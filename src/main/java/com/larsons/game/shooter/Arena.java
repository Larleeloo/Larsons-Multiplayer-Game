package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * One room of the looter-shooter on the host: the players in it, the monsters that come in waves until there are no more,
 * what flies, what lies about, the doors that rise when it is over, and what each player is told of it all. The run through
 * room after room is {@link Run}'s, which makes one of these for each, calls {@link #tick} sixty times a second, and asks it
 * from its own thread only.
 *
 * <p>Each player's input is played as soon as it is here, and their computer has played it already ({@link Play}); the two
 * agree to the last bit, or the host's word goes. All else a player sees is this world a moment ago, and each input says
 * which moment ({@link Keys#seen}). By that everything is judged: what they shoot at is put back to where they saw it, and
 * what is thrown at them strikes when it reaches them on their own screen. So a slow line costs nobody a hit, and nobody
 * is hit by what they had stepped away from. A grenade and a rocket of theirs fly with their inputs too ({@link Charge}).
 *
 * <p>Thirty times a second each player gets one packet: themselves in full, and of the others and of all that lies about
 * what has changed since the last such packet they are known to have; what stays as it is costs nothing. What must not be
 * missed (a bolt thrown, a hit) is numbered, and said again until they have it.
 */
public final class Arena {

    /** Places for players, for monsters, and for what lies about; ticks from one packet to the next; and how long ago what a player saw may be, ticks. */
    public static final int SEATS = 16, MONSTERS = 64, THINGS = 64, EVERY = 2, REWIND = 40;
    /** Where in a packet's list each kind of thing begins: players, monsters, how the players are, what lies about. */
    static final int STATS = SEATS + MONSTERS, LYING = STATS + SEATS, SLOTS = LYING + THINGS;
    /** What {@link Keys#on} says: a friend to help up (and their place), or something that lies there (and its place). */
    public static final int FRIEND = 1, LOOT = 32;
    /** Inputs a player may have saved up beyond one a tick; inputs that wait at most; ticks without any before they are stood still. */
    static final int BUDGET = 6, WAITING = 24, IDLE = 30;
    /** The most bytes of a packet, and of the news in it. */
    static final int MOST = 1150, MOST_NEWS = 320;
    /** Bolts are told to whoever is no farther from them than this, metres. */
    private static final double TOLD = 140;

    /**
     * What the news in a packet is of: a bolt thrown; one that struck somebody; something of yours that hit; you were hit; what you
     * got; what you took; a box of ammo opened; a grenade or a rocket of somebody else's on its way, and where it went off; and a boss that has lost
     * another quarter of its health.
     */
    static final int BOLT = 1, STRUCK = 2, HIT = 3, HURT = 4, GAIN = 5, TOOK = 6, BOX = 7, LAUNCH = 8, BURST = 9, QUARTER = 10;
    /** How something hit, as bits, beside {@link Monster#ENDED} and the two after that: in the head; it was a fire burning on. */
    static final int HEAD = 1, BURNT = 16;
    /** In {@link #TOOK}: not into a hand but into the bag, from here on; and in {@link #HURT}: by nobody but yourself. */
    static final int INTO_BAG = 16, YOURSELF = 255;

    /**
     * How far the room is: waiting until everyone is in it; the fight; over, and the doors are up; everyone is down; or it is
     * the gatehouse, where the doors are up from the start.
     */
    public static final int COMING = 0, FIGHT = 1, CLEAR = 2, LOST = 3, GATE = 4;

    /** How a player is: up; down, and waiting for a friend; out until the next room; or not here yet. */
    public static final int UP = 0, DOWN = 1, OUT = 2, AWAY = 3;
    /** Ticks somebody can lie there before they are out; that a friend takes to get them up; until one alone gets up again. */
    public static final int DOWN_FOR = 30 * Motion.RATE, HELPS_FOR = 3 * Motion.RATE, ALONE_FOR = 3 * Motion.RATE;
    /** From how far one can help a friend up, metres. */
    public static final double HELP_REACH = 2.2;
    /** Ticks until a door takes the party along, once half of them stand before it, and at most once all do. */
    public static final int GOES = 10 * Motion.RATE, ALL_GO = 3 * Motion.RATE;
    /** The room waits this long for those who are not in it yet. */
    private static final int PATIENCE = 10 * Motion.RATE;

    /** Danger in a room for one player: in the first one, and what each one more adds; for a party it is this power of their number times that. */
    private static final double DANGER = 8.5, DANGER_MORE = 1.4;
    static final double PARTY = 0.9;
    /** The most monsters at once: ever, for one player, for each one more; and one more every so many rooms. */
    private static final int CROWD = 60, CROWD_FIRST = 7, CROWD_EACH = 4, CROWD_ROOMS = 4;
    /** Ammo and coins of a monster, for each point of danger, for the whole party, and how much more in each room; the chance of a gun, and of an item. */
    private static final double AMMO = 26, AMMO_MORE = 0.05, COINS = 4, COINS_MORE = 0.06, GUN = 0.035, ITEM = 0.10;
    /** So much of the ammo is kinetic; the rest is as much of the one as of the other three. */
    private static final double KINETIC = 0.4;
    /** How often an item is this one or that, in the order of {@link Item}. */
    private static final double[] OFTEN = {5, 5, 5, 5, 5, 5, 22, 10, 14, 6, 6, 6, 6};
    /** Whoever lays something down does not pick it up again by walking for so long, ticks. */
    private static final int LAID = 3 * Motion.RATE;
    /** In a challenge points count for so much more. */
    public static final double CHALLENGE = 1.5;
    /** ... and so much ammo lies in a room for each player, for each point of its danger ... */
    private static final double STOCK = 20;
    /** ... in how many boxes, by the room's size ({@link Site.Size}); and how many can lie about at most. */
    private static final int[] BOXES = {0, 3, 5, 8, 11, 14, 5, 8};
    private static final int MOST_BOXES = 32;
    /**
     * When most of them have no more ammo than this left and there is no box, one turns up after so many ticks, with no less in it than that; and with so much
     * more for each room so far where it is the only one there is, because this is no challenge.
     */
    private static final int SCRAPES = 50, SCRAPES_AFTER = 8 * Motion.RATE, LAST = 90, LAST_MORE = 10;
    /** What a shove does and what a grenade does right where it goes off, in the first room. */
    private static final double SHOVE = 10, BLAST = 90;
    /** What a bloated corpse does to the monsters round it when it bursts, in the first room, and how far that reaches, metres. */
    private static final double BURSTS = 60, BURSTS_FAR = 3.2;
    /** What each quarter of a boss's health gives everybody who stands; and how much of the usual danger comes besides a boss. */
    static final double QUARTER_MENDS = 60, BESIDES = 0.25;
    /** What is on a risen guard's body takes so much off every hit that is not in its helmet's slit. */
    private static final double ARMOUR = 0.8;
    /** How long an ice grenade freezes, ticks; and how far a kinetic one throws them back, times as far as a shove. */
    private static final int FREEZES = 4 * Motion.RATE;
    private static final double THROWS = 2;

    /** The way to a player's computer. Called on the arena's thread, with a packet that is used again afterwards. */
    public interface Line {
        void send(Wire.Writer packet);
    }

    /** Something a player must hear of. */
    private record News(int number, byte[] says) {}

    /** A player in it. */
    static final class Seat {
        final int number;
        final Hero hero;
        final Body body = new Body(), before = new Body();
        final boolean odd;
        final ArrayDeque<Keys> waiting = new ArrayDeque<>();
        /** The newest input that came, and the last played. */
        int newest = -1, played = -1;
        int budget = BUDGET, idle;
        Keys last = new Keys();
        /** The moment of this world they saw last, sixteenths of a tick. */
        int seen;
        /** This world's tick less the number of their input played in it, on the whole. */
        double offset = Double.NaN;
        /** The newest packet they are known to have (0: none), and since when they lack what did not fit into one. */
        int got;
        final int[] owed = new int[SLOTS];
        /** In which packet each was last. */
        final int[] said = new int[SLOTS];
        final ArrayDeque<News> news = new ArrayDeque<>();
        int told;
        /** As the last packets said it, and in which packet that was new; and when their guns last changed. */
        long a;
        int b, c, changed, gunsChanged;
        private final Body carried = new Body();
        long statA, statB;
        int statC, statD, statChanged;
        /** What of theirs is in the air. */
        final List<Charge> charges = new ArrayList<>();
        /** How they are, since when; ticks until they are out, or up again; and for how many ticks a friend has been at it. */
        int state = AWAY, left, helped;
        private Seat helps;
        int hurtAt = -1_000_000;
        /** Where in the room they are ({@link Paths}), and whether a monster cannot get right to them there. */
        int place = -1;
        boolean apart;
        /** The door they wait at, -1: none. */
        int door = -1;

        Seat(int number, Hero hero, boolean odd) {
            this.number = number;
            this.hero = hero;
            this.odd = odd;
        }

        /** Whether they are here and on their feet. */
        boolean stands() {
            return state == UP;
        }

        void tell(Wire.Writer w) {
            news.addLast(new News(++told, w.toBytes()));
            while (news.size() > 200) news.pollFirst();
        }
    }

    /** Which arena of its {@link Run} this is, what its packets begin with; and which room of the run (0: the gatehouse). */
    final int visit, number;
    public final Layout room;
    final Ground ground;
    final Ground.Feel feel = new Ground.Feel();
    final Paths paths;
    final Paths.Flow flow;
    /** The same for those who are too wide for some of it (null: there are none here). */
    private Paths.Flow broad;
    /** Everywhere one gets to from where the party came in. */
    private final boolean[] within;
    private final Pack pack;
    private final Random random;
    private final Seat[] seats = new Seat[SEATS], after = new Seat[SEATS];
    /** When the player in a place, or its emptiness, last changed. */
    private final int[] seatChanged = new int[SEATS];
    private final boolean[] odd = new boolean[SEATS];
    private final List<Monster> monsters = new ArrayList<>();
    private final Trail[] trails = new Trail[MONSTERS];
    private final long[] now = new long[MONSTERS];
    private final int[] nowMore = new int[MONSTERS], changed = new int[MONSTERS];
    private final Loot[] loot = new Loot[THINGS];
    private final int[] lootChanged = new int[THINGS];
    /** Who laid that down (null: nobody), and when. */
    private final Seat[] laidBy = new Seat[THINGS];
    private final int[] laidAt = new int[THINGS];
    private final List<Bolt> bolts = new ArrayList<>();
    private final List<Blow> blows = new ArrayList<>();
    private final Posts posts = new Posts();
    private final Shot shot = new Shot();
    private final Trail.Spot spot = new Trail.Spot();
    private final double[] way = new double[3], harm = new double[MONSTERS];
    private final int[] heads = new int[MONSTERS], places = new int[SEATS];
    private final Wire.Writer packet = new Wire.Writer(1400), words = new Wire.Writer(64);
    private final int[] order = new int[SLOTS];
    private final double[] rank = new double[SLOTS];
    private int tick, thrown, sent, came;
    private long sentBytes;

    // how far the room is
    private int phase, since, arrived = -1;
    /** What is still to come, in which order; how many of them come at a time, how many of these are still under way, for how long. */
    private final ArrayDeque<Monster.Kind> coming = new ArrayDeque<>();
    private int wave, more, waits, waves, crowd, party = 1;
    /** What comes besides a boss, a group for each quarter of its health; and the boss (null: there is none, or not yet). */
    private final List<List<Monster.Kind>> groups = new ArrayList<>();
    private Monster boss;
    /** What there is twice as much of here (-1: nothing). */
    private final int plenty;
    /** Whether this is a challenge: ammo neither comes back by itself nor is handed out, it lies about in boxes, for all to share. */
    final boolean challenge;
    /** How much for each is in a box here; what has fallen off the monsters and is not enough for one yet; and for how many ticks there has been none left to live on. */
    private int box = 40;
    private double spilled;
    private int scrapes;
    /** The doors that will rise, or have. */
    private List<Door> doors = List.of();
    private int going, goingTo = -1;
    /** Where the shrine stands, once it does (null: there is none): x, y, z, and the way it faces. */
    private double[] shrine;

    /**
     * {@code visit}: its number among the arenas of a run, {@code number}: which room it is (0: the gatehouse), {@code plenty}:
     * what there is more of ({@link Door#more}, -1: nothing), {@code challenge}: whether ammo has to be found ({@link #stock}).
     */
    Arena(int visit, int number, Layout room, int plenty, boolean challenge, long seed) {
        this.visit = visit;
        this.number = number;
        this.room = room;
        this.plenty = plenty;
        this.challenge = challenge;
        ground = room.ground();
        paths = Paths.of(room);
        flow = paths.flow();
        pack = new Pack(ground);
        random = new Random(seed);
        double[] s = room.starts.get(0);
        int start = paths.at(s[0], s[1], s[2]);
        within = start < 0 ? new boolean[paths.count()] : paths.from(start);
        phase = number == 0 ? GATE : COMING;
        for (double[] g : room.graves) grave(g);
        for (int i = 0; i < room.dummies.size(); i++) {
            double[] d = room.dummies.get(i);
            // (the last one has an overshield, to try electric ammo on)
            monster().come(Monster.Kind.DUMMY, i > 0 && i == room.dummies.size() - 1, d[0], d[1], d[2], d[3], 1, 1, random);
        }
    }

    /** A grave: where it is, the ways one can get out of it (as {@code yaw}) and how high the ground is there, and until when somebody is at it. */
    private static final class Grave {
        double x, y, z;
        int place, free;
        final List<double[]> out = new ArrayList<>();
    }

    private final List<Grave> graves = new ArrayList<>();

    /** {@code at}: one of {@link Layout#graves}. Out of it to the one side or the other, or else at its head or its foot. */
    private void grave(double[] at) {
        Grave g = new Grave();
        g.x = at[0];
        g.y = at[1];
        g.z = at[2];
        for (int i = 0; i < 4 && (i < 2 || g.out.isEmpty()); i++) {
            double yaw = at[3] + new double[]{Math.PI / 2, -Math.PI / 2, 0, Math.PI}[i], far = i < 2 ? Monster.BESIDE : 1.5;
            int p = paths.at(g.x + far * StrictMath.sin(yaw), g.y, g.z + far * StrictMath.cos(yaw));
            if (p < 0 || !within[p] || Math.abs(paths.y(p) - g.y) > 0.5 || Math.hypot(paths.x(p) - g.x, paths.z(p) - g.z) < 0.5) continue;
            g.out.add(new double[]{yaw, paths.y(p)});
            g.place = p;
        }
        if (!g.out.isEmpty()) graves.add(g);
    }

    /** A monster's place that is free, or a new one (null: they are all taken). */
    private Monster monster() {
        for (Monster m : monsters) if (!m.there()) return m;
        if (monsters.size() == MONSTERS) return null;
        Monster m = new Monster(monsters.size());
        monsters.add(m);
        trails[m.slot] = new Trail();
        return m;
    }

    // ---- who is in it

    /** {@code h} comes in, with what they carry; they are there once something is heard from their computer. */
    void join(Hero h) {
        int i = h.number;
        odd[i] = !odd[i];
        Seat s = new Seat(i, h, odd[i]);
        double[] at = room.starts.get(came++ % room.starts.size());
        s.body.hands(h.hands).stand(at[0], at[1], at[2], at[3]);
        s.body.creep = number == 0 ? Hands.FREE : challenge ? Hands.NEVER : 0;
        s.before.set(s.body);
        // (until something comes from them they look the way they were put)
        s.last.yaw = s.body.yaw;
        s.seen = tick * Trail.TICK;
        s.gunsChanged = tick + EVERY;
        s.statChanged = tick;
        seats[i] = s;
    }

    /** The player in place {@code number} is gone, or goes on to another room: what they carry goes with them. */
    void leave(int number) {
        Seat s = seats[number];
        if (s == null) return;
        s.hero.hands.set(s.body);
        seats[number] = null;
        // (between two ticks: the packet of the last one is out, and somebody close by has it already)
        seatChanged[number] = tick + 1;
        for (Monster m : monsters) {
            if (m.after == s) m.after = null;
            if (m.lit == s) m.lit = null;
        }
        for (int i = 0; i < SEATS; i++) if (after[i] == s) after[i] = null;
        for (Seat o : seats) if (o != null && o.helps == s) o.helps = null;
    }

    /** What the computer of the player in place {@code number} sent, without the number of the arena it is for. */
    void received(int number, Wire.Reader r) {
        Seat s = seats[number];
        if (s != null) take(s, r);
    }

    int count() {
        int n = 0;
        for (Seat s : seats) if (s != null) n++;
        return n;
    }

    /** The doors that rise when it is over; in the gatehouse they are up at once. */
    void doors(List<Door> doors) {
        this.doors = List.copyOf(doors);
        going = 0;
        goingTo = -1;
    }

    List<Door> doors() {
        return doors;
    }

    /** The door the party goes through now; -1: they are not. */
    int gone() {
        return going == 1 ? goingTo : -1;
    }

    /** It is time to go, but what is behind the door is not there yet: a little longer. */
    void hold() {
        going = 2;
    }

    int phase() {
        return phase;
    }

    /** Ticks since the last thing that changed how far it is. */
    int since() {
        return tick - since;
    }

    // ---- a tick

    public int tick() {
        tick++;
        for (Seat s : seats) if (s != null) play(s);
        find();
        rules();
        for (Monster m : monsters) m.tick(this, random, monsters);
        bolts.removeIf(b -> tick - b.start - b.life > REWIND + 2);
        blows.removeIf(b -> tick - b.over() > REWIND + 2);
        if (tick % EVERY == 0) {
            remember();
            for (Seat s : seats) if (s != null) tell(s);
        }
        return tick;
    }

    private void take(Seat s, Wire.Reader r) {
        int newest = r.i32(), got = r.i32(), heard = r.u16(), n = r.u8();
        if (got - s.got > 0 && got - tick <= 0) s.got = got;
        while (!s.news.isEmpty() && (short) (s.news.peekFirst().number - heard) <= 0) s.news.pollFirst();
        for (int i = n - 1; i >= 0; i--) {
            Keys k = Keys.read(r, newest - i, tick);
            if (k.number - s.newest <= 0) continue;         // had it already
            s.newest = k.number;
            s.waiting.addLast(k);
            while (s.waiting.size() > WAITING) s.waiting.pollFirst();
        }
        if (s.state == AWAY) {
            s.state = UP;
            s.statChanged = tick;
            arrived = tick;
        }
    }

    private void play(Seat s) {
        s.budget = Math.min(BUDGET + 1, s.budget + 1);
        boolean moved = false;
        while (s.budget > 0 && !s.waiting.isEmpty()) {
            Keys in = s.waiting.pollFirst();
            step(s, in);
            s.played = in.number;
            s.last = in;
            s.budget--;
            moved = true;
        }
        if (moved) {
            s.idle = 0;
            double o = tick - s.played;
            s.offset = Double.isNaN(s.offset) || Math.abs(o - s.offset) > 12 ? o : s.offset + (o - s.offset) * 0.03;
        } else if (++s.idle > IDLE) {
            // nothing heard for a while (their computer is busy, or the line is gone): they stand still, and see the world as it is
            Keys still = new Keys(s.last);
            still.side = still.ahead = 0;
            still.buttons &= Keys.CROUCH;
            still.on = 0;
            still.seen = (tick - 1) * Trail.TICK;
            step(s, still);
        }
    }

    /** One tick of a player's, and what it does to the world as they saw it, and that to them. */
    private void step(Seat s, Keys in) {
        // the moment they saw: not before the last one, not to come, and no longer ago than is kept
        int seen = Math.min(tick * Trail.TICK, Math.max(in.seen, Math.max(s.seen, (tick - REWIND) * Trail.TICK)));
        Body b = s.body;
        s.before.set(b);
        int shots = b.shots;
        Motion.step(ground, feel, b, in, posts.round(trails, seen, b));
        double from = s.seen / (double) Trail.TICK, to = seen / (double) Trail.TICK;
        s.seen = seen;
        fly(s, seen);
        if (b.shots != shots) fire(s, seen);
        if (b.threw != null) launch(s, Charge.thrown(s.number, b, b.threw));
        if (b.used == Item.HEALTH) s.hero.health = Math.min(Hero.FULL, s.hero.health + Item.MENDS);
        if (b.used == Item.SHIELD) s.hero.shield = Item.SHIELDS;
        if (b.dropped != null) lay(s, b.dropped);
        if (b.shove == Hands.SHOVE_EVERY) shove(s, seen);
        use(s, in);
        if (!s.stands()) return;
        pick(s);
        for (Bolt o : bolts) {
            // (one that has struck somebody is gone, for the others too: they are told)
            if (!o.meets(s.before, b, from, to)) continue;
            o.over = true;
            hurt(s, o.harm, o.from, o.number);
            words.reset().u8(STRUCK).i16(o.number).u8(s.number);
            for (Seat e : seats) if (e != null && e != s) e.tell(words);
        }
        for (Blow o : blows) {
            double much = o.strikes(this, s.number, b, from, to);
            if (much <= 0) continue;
            if (o.feeds) monsters.get(o.from).feeds(much);
            hurt(s, much, o.from, -1);
        }
    }

    // ---- what is done to the monsters

    /** How much stronger the monsters are here than in the first room; what does not come out of a gun has to keep up with them. */
    private double grown() {
        return Monster.health(Monster.Kind.ZOMBIE, number, party) / Monster.Kind.ZOMBIE.health;
    }

    private void fire(Seat s, int seen) {
        Body b = s.body;
        Gun g = b.held();
        double each = g.damage * (b.has(Item.DAMAGE) ? Item.HARDER : 1);
        s.hero.shots++;
        if (g.kind.launches()) {
            shot.aim(ground, feel, trails, seen, b.x, b.eyes(), b.z, b.yaw, b.pitch, b.has(Item.AUTO_AIM));
            shot.way(g, b.shots, 0, b.aim(), way);
            Charge c = Charge.fired(s.number, b, way);
            c.harm = each;
            c.more = b.has(Item.ELEMENT);
            launch(s, c);
            return;
        }
        hitting = 0;
        shot.fire(ground, feel, trails, seen, g, b.shots, b.x, b.eyes(), b.z, b.yaw, b.pitch, b.aim(), b.has(Item.AUTO_AIM), (o, way) -> {
            int m = o.monster;
            if (m < 0 || !here(m, seen)) return;
            harm[m] += each * (o.head ? g.kind.critical : monsters.get(m).kind == Monster.Kind.GUARD ? ARMOUR : 1);
            if (o.head) heads[m]++;
            alongX = way[0];
            alongZ = way[2];
            hitting++;
        });
        if (hitting == 0) return;
        s.hero.hits++;
        for (Monster m : monsters) {
            int i = m.slot;
            if (harm[i] == 0) continue;
            double much = harm[i];
            int head = heads[i];
            harm[i] = heads[i] = 0;
            if (!m.there() || Monster.gone(m.state)) continue;
            boolean more = b.has(Item.ELEMENT);
            int how = m.hit(much, b.loads(), more || random.nextDouble() < Ammo.holds(g.kind), more, alongX, alongZ, s);
            hit(s, m, much, how | (head > 0 ? HEAD : 0), head * 2 >= g.kind.pellets);
        }
    }

    /** Pellets of the shot that is being worked out that have hit something, and the way they went. */
    private int hitting;
    private double alongX, alongZ;

    /** Whether the monster in place {@code m} is still the one that was there at {@code seen}: somebody may have been faster, and another has come up in its place. */
    private boolean here(int m, double seen) {
        return trails[m].at(seen, spot) && !Monster.other(spot.is, monsters.get(m).is());
    }

    /** {@code m} was hit for {@code much} by something of {@code s}'s, and this is how: they are told, and if that was the end of it everybody has something of it. */
    private void hit(Seat s, Monster m, double much, int how, boolean head) {
        if (s != null) s.tell(words.reset().u8(HIT).u8(m.slot).u8(how).i16((int) Math.min(65535, Math.round(much))).u8((int) Math.ceil(255 * m.health / m.whole)));
        if ((how & Monster.ENDED) != 0) fell(m, s, head);
    }

    /** What has burnt on {@code m} did {@code much} to it, and maybe that was the end of it. {@code by}: who lit it (null: they are gone). */
    void burnt(Monster m, Seat by, double much, boolean end) {
        if (by == null || seats[by.number] != by) {
            if (end) fell(m, null, false);
            return;
        }
        hit(by, m, much, BURNT | (end ? Monster.ENDED : 0), false);
    }

    private void shove(Seat s, int seen) {
        Body b = s.body;
        double fx = StrictMath.sin(b.yaw), fz = StrictMath.cos(b.yaw), does = SHOVE * grown();
        for (Monster m : monsters) {
            if (!m.there() || Monster.gone(m.state) || !here(m.slot, seen)) continue;
            double dx = spot.x - b.x, dz = spot.z - b.z, far = Math.sqrt(dx * dx + dz * dz);
            if (far > Hands.SHOVE_REACH + m.kind.wide || Math.abs(spot.y - b.y) > 2) continue;
            if (far < 0.3) {
                dx = fx;
                dz = fz;
            } else {
                dx /= far;
                dz /= far;
                if (dx * fx + dz * fz < 0.3) continue;
            }
            hit(s, m, does, m.shoved(dx, dz, does), false);
        }
    }

    // ---- what flies and goes off

    /** Something of {@code s}'s is on its way: they know, the others are told. */
    private void launch(Seat s, Charge c) {
        c.start = tick;
        s.charges.add(c);
        c.writeStart(words.reset().u8(LAUNCH));
        for (Seat o : seats) if (o != null && o != s && Math.hypot(o.body.x - c.x, o.body.z - c.z) < TOLD) o.tell(words);
    }

    /** A tick of what they have in the air. */
    private void fly(Seat s, int seen) {
        for (int i = 0; i < s.charges.size(); i++) {
            Charge c = s.charges.get(i);
            if (!c.step(ground, feel, trails, seen, shot)) continue;
            s.charges.remove(i--);
            burst(s, c, seen);
        }
    }

    /** {@code c} goes off, among the monsters as {@code s} saw them. */
    private void burst(Seat s, Charge c, int seen) {
        c.writeEnd(words.reset().u8(BURST), tick);
        for (Seat o : seats) if (o != null && o != s && Math.hypot(o.body.x - c.x, o.body.z - c.z) < TOLD) o.tell(words);
        // (a little out of what it struck)
        double x = c.x + c.nx * 0.15, y = c.y + c.ny * 0.15, z = c.z + c.nz * 0.15, blast = BLAST * grown();
        boolean any = false;
        for (Monster m : monsters) {
            if (!m.there() || Monster.gone(m.state) || !here(m.slot, seen)) continue;
            double mx = spot.x, my = spot.y, mz = spot.z, dx = mx - x, dz = mz - z, flat = Math.sqrt(dx * dx + dz * dz);
            double up = Math.max(my, Math.min(my + m.kind.tall, y)) - y, away = Math.hypot(Math.max(0, flat - m.kind.wide), up);
            if (away > c.far() || !open(x, y, z, mx, my + m.kind.tall * 0.5, mz) && !open(x, y, z, mx, my + m.kind.tall * 0.9, mz)) continue;
            // (right on top of it: on the way it came)
            double l = flat < 0.05 ? Math.max(1e-6, Math.hypot(c.vx, c.vz)) : flat;
            dx = (flat < 0.05 ? c.vx : dx) / l;
            dz = (flat < 0.05 ? c.vz : dz) / l;
            double part = c.left(away), much = (c.item == null ? c.harm : blast) * part;
            int how;
            switch (c.item == null ? Item.BLAST : c.item) {
                case FIRE -> {
                    much *= 0.25;
                    how = m.hit(much, Ammo.FIRE, false, false, dx, dz, s);
                    if (m.shield <= 0) m.burns(blast * 0.85 * part, s);
                }
                case ICE -> {
                    much *= 0.3;
                    how = m.hit(much, Ammo.ICE, false, false, dx, dz, s);
                    m.freezes(FREEZES);
                }
                case ELECTRIC -> {
                    much *= 0.6;
                    how = m.strips();
                    how |= m.hit(much, Ammo.ELECTRIC, false, false, dx, dz, s);
                }
                case KINETIC -> {
                    much *= 0.4;
                    how = m.shoved(dx * THROWS, dz * THROWS, much);
                }
                default -> how = m.hit(much, c.loads, c.item == null, c.more, dx, dz, s);
            }
            hit(s, m, much, how, false);
            any = true;
        }
        if (any && c.item == null) s.hero.hits++;
        if (c.item != null || phase == GATE || !s.stands()) return;
        // a rocket does not ask who fired it
        Body b = s.body;
        double away = Math.max(0, Math.hypot(Math.hypot(b.x - x, b.z - z), b.y + b.tall() / 2 - y) - 0.4);
        if (away < Charge.CLOSE && open(x, y, z, b.x, b.y + b.tall() / 2, b.z)) hurt(s, Charge.SELF * (1 - away / Charge.CLOSE), YOURSELF, -1);
    }

    /** Whether nothing stands between two places. */
    private boolean open(double x, double y, double z, double tx, double ty, double tz) {
        double dx = tx - x, dy = ty - y, dz = tz - z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 0.4 || !ground.rays.blocked((float) x, (float) y, (float) z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.2), feel.ray);
    }

    // ---- what they leave behind

    /** That was the end of {@code m}: points for whoever did it (null: they are gone), ammo and coins for everybody, now and then an item, and rarely a gun. */
    void fell(Monster m, Seat by, boolean head) {
        if (m.kind == Monster.Kind.DUMMY || number == 0) return;
        m.slain = by;
        double d = m.danger;
        if (by != null) {
            points(by, 10 * d * (1 + 0.1 * (number - 1)));
            by.hero.kills++;
            if (head) by.hero.heads++;
        }
        // (a boss has had three quarters of its ammo taken off it already, one with each of its health)
        spoils(m, d, m.kind.boss() ? 0.25 : 1);
        for (double guns = d * GUN * (plenty == Door.GUNS ? 2 : 1); random.nextDouble() < guns; guns--) {
            int p = beside(m, m.kind.boss());
            if (p >= 0) put(Loot.gun(paths.x(p), paths.y(p), paths.z(p), Gun.find(random, number)));
        }
        for (double items = d * ITEM * (plenty == Door.ITEMS ? 2 : 1); random.nextDouble() < items; items--) {
            // (beside what else may have fallen there)
            int p = beside(m, true);
            if (p >= 0) put(Loot.item(paths.x(p), paths.y(p), paths.z(p), item(random)));
        }
    }

    /** The place where {@code m} lies, or ({@code apart}) one near that where nothing else does; -1: there is none. */
    private int beside(Monster m, boolean apart) {
        int at = where(m), p = at < 0 || !apart ? -1 : spot(paths.x(at), paths.y(at), paths.z(at), 0, m.kind.boss() ? 7 : 3, 0.1);
        return p < 0 ? at : p;
    }

    /** What {@code m} had on it of ammo and coins, {@code share} of it: something for everybody. */
    private void spoils(Monster m, double d, double share) {
        int n = Math.max(1, count());
        Ammo kind = kind();
        double ammo = share * d * AMMO * (1 + AMMO_MORE * (number - 1)) * (1 + 0.06 * (n - 1)) / n * (0.7 + 0.6 * random.nextDouble()) * (plenty == Door.AMMO ? 2 : 1);
        double coins = share * d * COINS * (1 + COINS_MORE * (number - 1)) / n * (plenty == Door.COINS ? 2 : 1);
        if (challenge) {
            // it falls where they fall, once it is enough for a box
            spilled += ammo;
            ammo = 0;
            int p = spilled < box || boxes() >= MOST_BOXES ? -1 : where(m);
            if (p >= 0) {
                put(Loot.box(paths.x(p), paths.y(p), paths.z(p), box, kind));
                spilled -= box;
            }
        }
        for (Seat s : seats) {
            if (s == null || s.state == AWAY) continue;
            int a = gain(s.body, kind, by(ammo)), c = by(coins);
            s.hero.coins += c;
            s.tell(words.reset().u8(GAIN).u8(kind.ordinal()).i16(a).i16(c));
        }
    }

    /** {@code m}, a boss, has lost {@code which} quarters of its health: that does everybody good, some of what it has on it falls off, and more of the others come. */
    void quarter(Monster m, int which) {
        words.reset().u8(QUARTER).u8(m.slot).u8(which);
        for (Seat s : seats) {
            if (s == null || s.state == AWAY) continue;
            if (s.stands()) s.hero.health = Math.min(Hero.FULL, s.hero.health + QUARTER_MENDS);
            s.tell(words);
        }
        if (number > 0) spoils(m, m.danger, 0.25);
        if (!groups.isEmpty()) coming.addAll(groups.remove(0));
    }

    /** A bloated corpse bursts: whoever is near it had better not be, and the other monsters are no better off. */
    void bursts(Monster m) {
        blows.add(new Blow(tick, m, m.strike).round(m.kind.reach + 0.3).between(-9, 2.4).deep(2.6).fades(0.45));
        double does = BURSTS * grown();
        for (Monster o : monsters) {
            if (o == m || !o.there() || Monster.gone(o.state) || o.kind == Monster.Kind.DUMMY) continue;
            double dx = o.x - m.x, dz = o.z - m.z, flat = Math.sqrt(dx * dx + dz * dz), away = Math.max(0, flat - o.kind.wide);
            if (away > BURSTS_FAR || Math.abs(o.y - m.y) > 2.5) continue;
            double much = does * (1 - 0.6 * away / BURSTS_FAR), l = Math.max(0.05, flat);
            hit(m.slain, o, much, o.hit(much, Ammo.KINETIC, false, false, dx / l, dz / l, null), false);
        }
    }

    /** What it runs through goes flying: the lesser ones in {@code m}'s way at (x, z). */
    void tramples(Monster m, double x, double z, double near) {
        for (Monster o : monsters) {
            if (o == m || !o.fights() || Monster.passes(o.state) || o.kind.boss() || Math.abs(o.y - m.y) > 2) continue;
            double dx = o.x - x, dz = o.z - z, l = Math.hypot(dx, dz);
            if (l > near + o.kind.wide) continue;
            o.shoved((dx + StrictMath.sin(m.yaw)) / (l + 1), (dz + StrictMath.cos(m.yaw)) / (l + 1), 0);
        }
    }

    /** One kind of ammo or another. */
    private Ammo kind() {
        return random.nextDouble() < KINETIC ? Ammo.KINETIC : Ammo.of(1 + random.nextInt(Ammo.KINDS - 1));
    }

    static Item item(Random random) {
        double all = 0;
        for (double o : OFTEN) all += o;
        double pick = random.nextDouble() * all;
        for (int i = 0; i < OFTEN.length; i++) if ((pick -= OFTEN[i]) < 0) return Item.of(i);
        return Item.HEALTH;
    }

    /** {@code much} more of {@code kind} for {@code b}, or as much of that as there is room for: that much. */
    private static int gain(Body b, Ammo kind, int much) {
        int a = Math.max(0, Math.min(Hands.POUCH - b.ammo[kind.ordinal()], much));
        b.ammo[kind.ordinal()] += a;
        return a;
    }

    /** The place on the ground where {@code m} is, or the nearest one that one gets to; -1: there is none. */
    private int where(Monster m) {
        int p = paths.at(m.x, m.y - m.kind.floats, m.z);
        return p < 0 || !within[p] ? nearest(m.x, m.y, m.z) : p;
    }

    private void points(Seat s, double n) {
        s.hero.score += (int) Math.round(challenge ? n * CHALLENGE : n);
    }

    /** A whole number that comes to {@code v} on the whole. */
    private int by(double v) {
        return (int) Math.floor(v + random.nextDouble());
    }

    // ---- what is done to a player

    private void hurt(Seat s, double much, int by, int bolt) {
        // (two may strike at the same moment, and the first was enough)
        if (!s.stands()) return;
        Hero h = s.hero;
        h.hurts++;
        h.taken += (int) Math.round(much);
        double over = Math.min(h.shield, much);
        h.shield -= over;
        h.health -= much - over;
        s.hurtAt = tick;
        s.tell(words.reset().u8(HURT).u8(by).i16(bolt).u8((int) Math.min(255, Math.ceil(much))));
        if (h.health <= 0) down(s);
    }

    private void down(Seat s) {
        s.hero.health = s.hero.shield = 0;
        s.hero.downs++;
        s.state = DOWN;
        s.helped = 0;
        s.helps = null;
        s.left = count() == 1 && s.hero.second ? ALONE_FOR : DOWN_FOR;
        Body b = s.body;
        b.down = b.crouching = true;
        b.climb = b.climbs = b.slide = b.dash = 0;
        b.sprinting = false;
    }

    private void up(Seat s) {
        s.state = UP;
        s.hero.health = Hero.HELPED;
        s.hurtAt = tick;
        s.body.down = false;
        s.body.change = s.body.held().change();
    }

    /** What their use button does here: help a friend up while it is held, or take what lies there; with the other one that goes into the bag. */
    private void use(Seat s, Keys in) {
        s.helps = null;
        boolean stow = in.has(Keys.STOW);
        if (!s.stands() || in.on == 0 || !stow && !in.has(Keys.USE)) return;
        if (in.on < LOOT) {
            int i = in.on - FRIEND;
            Seat o = i >= 0 && i < SEATS ? seats[i] : null;
            if (stow || o == null || o == s || o.state != DOWN || o.body.distance(s.body) > HELP_REACH + 0.5) return;
            s.helps = o;
            return;
        }
        // (pressed for this, not still held from something else)
        if ((s.before.buttons & (stow ? Keys.STOW : Keys.USE)) != 0) return;
        int i = in.on - LOOT;
        Loot l = i < THINGS ? loot[i] : null;
        if (l == null || l.gun() == null || Math.hypot(l.x() - s.body.x, l.z() - s.body.z) > Loot.REACH + 0.6 || Math.abs(l.y() - s.body.y) > 2.2) return;
        Body b = s.body;
        Slot gun = Slot.of(l.gun(), Math.min(l.gun().magazine, l.loaded()), l.loads());
        int to = stow ? b.room() : b.hand();
        if (stow && to < 0) return;
        Loot left = null;
        if (stow) {
            b.bag[to] = gun;
        } else {
            if (to < 0) {
                // three already: the one in hand stays here
                to = b.gun;
                left = Loot.of(l.x(), l.y(), l.z(), Slot.of(b.guns[to], b.loaded[to], b.loads[to]));
                b.change = l.gun().change();
                b.raised = b.reload = b.wait = b.uses = 0;
            }
            b.hold(to, gun);
        }
        // (it goes to another place in the list: who presses twice, before they have heard of the first time, does not mean that one)
        if (left != null && free() >= 0) {
            put(left);
            left = null;
        }
        loot[i] = left;
        laidBy[i] = null;
        lootChanged[i] = tick;
        s.tell(words.reset().u8(TOOK).u8(stow ? INTO_BAG + to : to).u8(255));
    }

    /** What they walk over: a box of ammo opens for everybody, an item goes into their bag if there is room in it. */
    private void pick(Seat s) {
        for (int i = 0; i < THINGS; i++) {
            Loot l = loot[i];
            if (l == null || l.gun() != null || !l.under(s.body)) continue;
            if (l.box()) {
                open(s, i, l);
                continue;
            }
            int to = s.body.room(l.item());
            if (to < 0 || laidBy[i] == s && tick - laidAt[i] < LAID) continue;
            s.body.gets(l.item());
            loot[i] = null;
            lootChanged[i] = tick;
            s.tell(words.reset().u8(TOOK).u8(INTO_BAG + to).u8(l.item().ordinal()));
        }
    }

    /** {@code s} lays {@code l} down in front of them. */
    private void lay(Seat s, Slot l) {
        Body b = s.body;
        int p = spot(b.x + 1.9 * StrictMath.sin(b.yaw), b.y, b.z + 1.9 * StrictMath.cos(b.yaw), 0, 3, 0.2);
        if (p < 0) p = s.place;
        int at = put(p < 0 ? Loot.of(b.x, b.y, b.z, l) : Loot.of(paths.x(p), paths.y(p), paths.z(p), l));
        laidBy[at] = s;
        laidAt[at] = tick;
    }

    /** An empty place in the list of what lies about; -1: there is none. */
    private int free() {
        for (int i = 0; i < THINGS; i++) if (loot[i] == null) return i;
        return -1;
    }

    /** Lay {@code l} down; if there is no room left, in place of what is worth the least of all that lies there. Where in the list it is now. */
    int put(Loot l) {
        int at = free();
        if (at < 0) {
            at = 0;
            for (int i = 1; i < THINGS; i++) if (worth(loot[i]) < worth(loot[at])) at = i;
        }
        loot[at] = l;
        laidBy[at] = null;
        // (what lies there before the first tick is news too)
        lootChanged[at] = Math.max(1, tick);
        return at;
    }

    private static double worth(Loot l) {
        return l.box() ? 2 : l.item() != null ? 0.35 : l.gun().bright();
    }

    // ---- ammo that lies about

    /** Box {@code i} opens for {@code s}, and everybody gets what is in it - unless nobody has room for any of it. */
    private void open(Seat s, int i, Loot l) {
        boolean room = false;
        for (Seat o : seats) room |= o != null && o.state != AWAY && o.body.ammo[l.loads().ordinal()] < Hands.POUCH;
        if (!room) return;
        loot[i] = null;
        lootChanged[i] = tick;
        for (Seat o : seats) {
            if (o == null || o.state == AWAY) continue;
            int a = gain(o.body, l.loads(), l.loaded());
            o.tell(words.reset().u8(BOX).u8(s.number).u8(l.loads().ordinal()).i16(a));
        }
    }

    int boxes() {
        int n = 0;
        for (Loot l : loot) if (l != null && l.box()) n++;
        return n;
    }

    /** For a challenge, before {@code party} players come in: boxes of ammo all round where they will fight, as far apart as they can be. */
    void stock(int party) {
        int n = BOXES[room.site.size().ordinal()];
        double danger = (DANGER + DANGER_MORE * (number - 1)) * room.site.size().more * Math.pow(party, PARTY - 1) * (1 + 0.06 * (party - 1));
        double all = danger * STOCK * (plenty == Door.AMMO ? 2 : 1);
        // (more of them once there would be too much in one)
        n = (int) Math.min(MOST_BOXES / 2, Math.max(n, Math.ceil(all / 120)));
        box = (int) Math.max(15, Math.min(Loot.MOST, Math.round(all / n)));
        double[] s = room.starts.get(0);
        double start = room.site.size().start;
        int first = random.nextInt(Ammo.KINDS);
        List<double[]> at = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double[] best = null;
            double most = -1;
            for (int k = 0, tries = 0; k < 24 && tries < 4000; tries++) {
                int p = random.nextInt(paths.count());
                double x = paths.x(p), z = paths.z(p), far = Math.hypot(x - s[0], z - s[2]);
                if (!within[p] || far < start * 0.35 || far > start * 2.2 || !paths.open(p, 0.5)) continue;
                k++;
                double apart = 1e9;
                for (double[] o : at) apart = Math.min(apart, Math.hypot(o[0] - x, o[2] - z));
                if (apart <= most) continue;
                most = apart;
                best = new double[]{x, paths.y(p), z};
            }
            if (best == null) break;
            at.add(best);
            // (two in five are kinetic, and there is some of each other kind)
            put(Loot.box(best[0], best[1], best[2], box, i % 5 < 2 ? Ammo.KINETIC : Ammo.of(1 + (first + i) % (Ammo.KINDS - 1))));
        }
    }

    /** Whether they have next to nothing left to shoot with, or nothing that would do for any gun of theirs. */
    private static boolean dry(Body b) {
        boolean shoots = false;
        for (int i = 0; i < Hands.GUNS; i++) {
            if (b.guns[i] == null) continue;
            shoots |= b.loaded[i] > 0;
            for (int a : b.ammo) shoots |= a >= b.guns[i].kind.ammo;
        }
        return !shoots || b.all() <= SCRAPES;
    }

    /** With next to nothing left to most of them and no box anywhere, one turns up not far from them: nobody is to stand before the last few of a room and wait for ammo. */
    private void scrape() {
        int all = 0, dry = 0;
        for (Seat s : seats) {
            if (s == null || !s.stands()) continue;
            all++;
            if (dry(s.body)) dry++;
        }
        if (2 * dry <= all || boxes() > 0) {
            scrapes = 0;
            return;
        }
        if (++scrapes < SCRAPES_AFTER) return;
        double start = room.site.size().start;
        for (int i = 0; i < 400; i++) {
            int p = random.nextInt(paths.count());
            float far = flow.far(p);
            // (somewhere they have to run to, and sooner anywhere at all than nowhere)
            if (!within[p] || far == Float.MAX_VALUE || i < 300 && (far < start * 0.6 || far > start * 1.6)) continue;
            put(Loot.box(paths.x(p), paths.y(p), paths.z(p), challenge ? Math.max(box, LAST) : LAST + LAST_MORE * number, Ammo.KINETIC));
            scrapes = 0;
            return;
        }
    }

    // ---- how it goes on

    /** Where everybody is, and from there, a little each tick, how far it is to them from everywhere. */
    private void find() {
        for (Seat s : seats) {
            if (s == null || s.state == AWAY || !s.body.ground && s.place >= 0) continue;
            Body b = s.body;
            int p = paths.at(b.x, b.y, b.z);
            s.apart = p < 0 || !within[p] || b.y - paths.y(p) > 1;
            if (s.apart) p = nearest(b.x, b.y, b.z);
            if (p >= 0) s.place = p;
        }
        if (phase == GATE) return;
        if (!flow.working()) {
            // (in a small room this is done within a tick or two: no need to be at it all the time)
            if (tick - flowed < 8) return;
            flowed = tick;
            int n = 0;
            for (Seat s : seats) {
                if (s == null || !s.stands() || s.place < 0) continue;
                next[n] = s;
                places[n++] = s.place;
            }
            if (n == 0) return;
            for (int i = n; i < SEATS; i++) next[i] = null;
            flow.begin(places, n, 150);
            if (broad != null && !broad.working()) broad.begin(places, n, 150);
        }
        if (flow.more(2000)) System.arraycopy(next, 0, after, 0, SEATS);
        if (broad != null) broad.more(1500);
    }

    /** The way to the nearest of them for {@code m}. */
    Paths.Flow flow(Monster m) {
        return m.kind.wide > 0.6 && broad != null && broad.told() ? broad : flow;
    }

    /** One that wide needs ways it can walk. */
    private void broad(Monster.Kind k) {
        if (k.wide > 0.6 && broad == null) broad = paths.flow(k.slim() + 0.15);
    }

    private final Seat[] next = new Seat[SEATS];
    private int flowed = -8;

    /** The place nearest to (x, y, z), a few metres round, that one gets to on foot; -1: there is none. */
    private int nearest(double x, double y, double z) {
        for (double r = 0; r <= 7; r += 0.5) {
            int best = -1;
            double least = 1e9;
            int n = (int) Math.max(1, r * 12);
            for (int i = 0; i < n; i++) {
                double a = i * 2 * Math.PI / n;
                for (double h = y + 0.5; h > y - 9; h -= 2.5) {
                    int p = paths.at(x + r * StrictMath.sin(a), h, z + r * StrictMath.cos(a));
                    if (p < 0 || !within[p]) continue;
                    double d = Math.abs(paths.y(p) - y);
                    if (d < least) {
                        least = d;
                        best = p;
                    }
                }
            }
            if (best >= 0) return best;
        }
        return -1;
    }

    private void rules() {
        int here = 0, standing = 0;
        for (Seat s : seats) if (s != null && s.state != AWAY) here++;
        for (Seat s : seats) {
            if (s == null || s.state == AWAY) continue;
            mend(s, here);
            if (s.stands()) standing++;
        }
        switch (phase) {
            case COMING -> {
                if (here > 0 && (here == count() && tick - arrived > 80 || tick - since > PATIENCE)) begin();
            }
            case FIGHT -> {
                if (standing == 0 && here > 0 && !someoneReturns(here)) {
                    phase(LOST);
                    break;
                }
                waves();
                scrape();
                if (coming.isEmpty() && more == 0 && fighting() == 0) clear();
            }
            case CLEAR -> {
                // (whoever got them this far has left: they get up by themselves)
                if (standing == 0) for (Seat s : seats) if (s != null && s.state != AWAY) up(s);
                leaving(standing);
            }
            case GATE -> leaving(standing);
            default -> {}
        }
    }

    private void phase(int p) {
        phase = p;
        since = tick;
    }

    /** Whether one who is down will get up by themselves: alone, once a run. */
    private boolean someoneReturns(int here) {
        if (here != 1 || count() != 1) return false;
        for (Seat s : seats) if (s != null) return s.state == DOWN && s.hero.second;
        return false;
    }

    /** A player's health, and how long they still lie there. */
    private void mend(Seat s, int here) {
        Hero h = s.hero;
        if (s.stands()) {
            if (h.health < Hero.MENDS_TO && tick - s.hurtAt > Hero.MENDS_AFTER * Motion.RATE) h.health = Math.min(Hero.MENDS_TO, h.health + Hero.MENDS * Motion.TICK);
            return;
        }
        if (s.state != DOWN) return;
        Seat helper = null;
        for (Seat o : seats) if (o != null && o.helps == s && o.stands()) helper = o;
        if (helper != null) {
            if (++s.helped < HELPS_FOR) return;
            up(s);
            helper.helps = null;
            helper.hero.helped++;
            points(helper, 50 * number);
            return;
        }
        s.helped = Math.max(0, s.helped - 2);
        if (--s.left > 0) return;
        if (here == 1 && h.second && phase == FIGHT) {
            h.second = false;
            up(s);
            // room to breathe
            for (Monster m : monsters) {
                if (!m.fights()) continue;
                double dx = m.x - s.body.x, dz = m.z - s.body.z, far = Math.max(0.3, Math.sqrt(dx * dx + dz * dz));
                if (far < 9) m.shoved(dx / far, dz / far, 0);
            }
            return;
        }
        s.state = OUT;
    }

    /** Everyone is in: this is what they are up against. */
    private void begin() {
        phase(FIGHT);
        party = 0;
        for (Seat s : seats) if (s != null) party++;
        double danger = (DANGER + DANGER_MORE * (number - 1)) * room.site.size().more * Math.pow(party, PARTY);
        Monster.Kind boss = room.site.boss();
        if (boss != null) {
            // (it comes first, and by itself; what else there is comes with each quarter of its health)
            coming.add(boss);
            List<Monster.Kind> all = Company.pick(random, number, danger * BESIDES);
            for (int i = 0; i < 3; i++) groups.add(new ArrayList<>());
            for (int i = 0; i < all.size(); i++) groups.get(i % 3).add(all.get(i));
            wave = Math.max(3, all.size());
        } else {
            coming.addAll(Company.pick(random, number, danger));
            wave = Math.max(3, (int) Math.ceil(coming.size() / 3.0));
        }
        crowd = Math.min(CROWD, CROWD_FIRST + CROWD_EACH * (party - 1) + number / CROWD_ROOMS);
        more = 0;
    }

    private int fighting() {
        int n = 0;
        for (Monster m : monsters) if (m.fights()) n++;
        return n;
    }

    /** How many are still to be beaten. */
    int left() {
        int n = coming.size() + fighting();
        // (what a boss still holds back)
        if (boss != null && boss.fights() || room.site.boss() != null && boss == null) for (List<Monster.Kind> g : groups) n += g.size();
        return n;
    }

    /** Whether these are the last few: they are in more of a hurry. */
    boolean few() {
        return phase == FIGHT && coming.isEmpty() && fighting() <= 3 && (boss == null || !boss.fights());
    }

    private void waves() {
        int alive = fighting();
        // (with a boss there the others come when it calls them; once it has fallen no more do)
        boolean calls = boss != null && boss.fights();
        if (boss != null && !calls && (!coming.isEmpty() || !groups.isEmpty())) {
            coming.clear();
            groups.clear();
            more = 0;
        }
        if (more == 0 && !coming.isEmpty() && (calls || alive <= wave / 4)) {
            more = Math.min(wave, coming.size());
            // (after the first one they are given a moment)
            waits = waves++ == 0 ? 20 : (int) ((1.2 + room.site.size().across / 60.0) * Motion.RATE);
        }
        if (more > 0 && --waits <= 0 && alive < crowd && tick % 5 == 0) {
            Monster.Kind k = coming.peekFirst();
            int p = lair(k);
            Monster m = p < 0 ? null : monster();
            if (m != null) {
                coming.pollFirst();
                broad(k);
                m.come(k, paths.x(p), paths.y(p), paths.z(p), toward(p), number, party, random);
                if (k.boss()) boss = m;
                unearth(m);
                more--;
            }
        }
        // one that finds no way comes up again somewhere nearer
        for (Monster m : monsters) {
            if (!m.fights() || m.lost < 10 * Motion.RATE || m.lost < 25 * Motion.RATE && seen(m.x, m.y + 1, m.z)) continue;
            int p = lair(m.kind);
            if (p >= 0) {
                m.put(paths.x(p), paths.y(p), paths.z(p), toward(p));
                unearth(m);
            } else {
                m.lost = 0;
            }
        }
    }

    /** Where there are graves, those who go on foot come out of one: not too near, not too far, in anybody's sight or not. */
    private void unearth(Monster m) {
        if (graves.isEmpty() || !m.kind.digs()) return;
        double start = room.site.size().start, near = start * 0.5, far = start * 1.4, best = -1e9;
        Grave at = null;
        for (Grave g : graves) {
            double way = flow.far(g.place);
            if (tick < g.free || way == Float.MAX_VALUE || alone(g.x, g.z) < 3.5) continue;
            double good = way < near ? way - near : way > far ? far - way : random.nextDouble() * 12;
            if (good <= best) continue;
            best = good;
            at = g;
        }
        if (at == null) return;
        // out on the side somebody is on
        double[] out = null;
        double toward = toward(at.place);
        for (double[] o : at.out) if (out == null || Math.cos(o[0] - toward) > Math.cos(out[0] - toward)) out = o;
        at.free = tick + Monster.GRAVES + 40;
        m.climbs(at.x, at.y, at.z, out[0], out[1]);
    }

    private double toward(int p) {
        Seat s = closest(paths.x(p), paths.y(p), paths.z(p));
        return s == null ? 0 : StrictMath.atan2(s.body.x - paths.x(p), s.body.z - paths.z(p));
    }

    /** Where the next one comes up, a {@code k}: so far from the party along the way there, and out of their sight if there is such a place. */
    private int lair(Monster.Kind k) {
        if (k.boss() && room.lair != null) return paths.at(room.lair[0], room.lair[1], room.lair[2]);
        double wide = k.wide > 0.45 ? k.wide + 0.2 : 0, start = room.site.size().start * (room.site.foul() ? 0.75 : 1), near = start * 0.7, far = start * 1.35;
        int best = -1, looked = 0;
        for (int i = 0; i < 700 && looked < 16; i++) {
            int p = random.nextInt(paths.count());
            float way = flow.far(p);
            if (way < near || way > far || !within[p] || alone(paths.x(p), paths.z(p)) < Math.min(4.5, near) || wide > 0 && i < 500 && !paths.open(p, wide)) continue;
            looked++;
            best = p;
            if (!seen(paths.x(p), paths.y(p) + 1, paths.z(p))) break;
        }
        if (best >= 0) return best;
        // nothing at that distance: the farthest there is, of some
        for (int i = 0; i < 200; i++) {
            int p = random.nextInt(paths.count());
            if (flow.far(p) != Float.MAX_VALUE && within[p] && (best < 0 || flow.far(p) > flow.far(best) && flow.far(p) < far)) best = p;
        }
        return best;
    }

    /** Whether somebody can see (x, y, z). */
    private boolean seen(double x, double y, double z) {
        for (Seat s : seats) {
            if (s == null || s.state == AWAY) continue;
            double dx = x - s.body.x, dy = y - s.body.eyes(), dz = z - s.body.z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l < 1) return true;
            if (l < 90 && !ground.rays.blocked((float) s.body.x, (float) s.body.eyes(), (float) s.body.z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.4), feel.ray)) return true;
        }
        return false;
    }

    /** The last monster has fallen: points, a gun for each, the shrine if it is time for one, and the doors rise. */
    private void clear() {
        phase(CLEAR);
        bolts.forEach(b -> b.over = true);
        blows.clear();
        int guns = 0;
        for (Seat s : seats) {
            if (s == null) continue;
            points(s, 100 * number);
            s.hero.stash.room = Math.max(s.hero.stash.room, number);
            for (int i = 0; i < (plenty == Door.GUNS && guns++ % 2 == 0 ? 2 : 1); i++) gift(s);
        }
        if (number % Run.SHRINE == 0) bless();
        rise();
    }

    /** The shrine rises before whoever is most in the middle of the party, or before the next one where there is room for it. */
    void bless() {
        List<Seat> here = new ArrayList<>();
        double x = 0, z = 0;
        for (Seat s : seats) {
            if (s == null || s.state == AWAY) continue;
            here.add(s);
            x += s.body.x;
            z += s.body.z;
        }
        double mx = x / here.size(), mz = z / here.size();
        here.sort(Comparator.comparingDouble(s -> Math.hypot(s.body.x - mx, s.body.z - mz)));
        for (double open : new double[]{1.5, 0.9, 0.4}) {
            for (Seat s : here) {
                int p = spot(s.body.x, s.body.y, s.body.z, 3.5, 14, open);
                if (p < 0) continue;
                shrine = new double[]{paths.x(p), paths.y(p), paths.z(p), toward(p)};
                return;
            }
        }
    }

    /** A gun before {@code s}, where they can get to it. */
    private void gift(Seat s) {
        Body b = s.body;
        int p = spot(b.x + 1.8 * StrictMath.sin(b.yaw), b.y, b.z + 1.8 * StrictMath.cos(b.yaw), 0, 6, 0.4);
        if (p < 0) p = s.place;
        if (p >= 0) put(Loot.gun(paths.x(p), paths.y(p), paths.z(p), Gun.find(random, number)));
    }

    /** A place with {@code open} metres of level ground round it, from {@code near} to {@code far} metres from (x, y, z), nothing lying there; -1: there is none. */
    private int spot(double x, double y, double z, double near, double far, double open) {
        // (from where one can walk to somebody, once it is known where that is)
        boolean known = false;
        for (Seat s : seats) known |= s != null && s.place >= 0 && flow.far(s.place) != Float.MAX_VALUE;
        for (double r = near; r <= far; r += 0.5) {
            int n = (int) Math.max(1, r * 6);
            double first = random.nextDouble() * 2 * Math.PI;
            next:
            for (int i = 0; i < n; i++) {
                double a = first + i * 2 * Math.PI / n;
                int p = paths.at(x + r * StrictMath.sin(a), y, z + r * StrictMath.cos(a));
                if (p < 0 || !within[p] || known && flow.far(p) == Float.MAX_VALUE || !paths.open(p, open)) continue;
                for (Loot l : loot) if (l != null && Math.hypot(l.x() - paths.x(p), l.z() - paths.z(p)) < 0.8 + open) continue next;
                if (shrine != null && Math.hypot(shrine[0] - paths.x(p), shrine[2] - paths.z(p)) < 2) continue;
                return p;
            }
        }
        return -1;
    }

    /** The doors go where the party is not far from, and not next to each other. */
    void rise() {
        List<Layout.Gate> gates = room.gates;
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < gates.size(); i++) free.add(i);
        List<Door> up = new ArrayList<>();
        for (Door d : doors) {
            int best = -1;
            double least = 1e9;
            for (int i : free) {
                Layout.Gate g = gates.get(i);
                int p = paths.at(g.x() + 1.4 * StrictMath.sin(g.yaw()), g.y(), g.z() + 1.4 * StrictMath.cos(g.yaw()));
                if (p < 0 || !within[p]) continue;
                // (a little far is as good as near; what is right beside another door is not)
                double far = Math.max(25, alone(g.x(), g.z())) * (0.8 + 0.4 * random.nextDouble());
                for (Door o : up) {
                    Layout.Gate b = gates.get(o.gate());
                    double apart = Math.hypot(b.x() - g.x(), b.z() - g.z());
                    if (apart < 22) far += (22 - apart) * 3;
                }
                if (far < least) {
                    least = far;
                    best = i;
                }
            }
            if (best < 0) break;
            free.remove((Integer) best);
            up.add(new Door(best, d.to(), d.more()));
        }
        doors = List.copyOf(up);
    }

    /** Who stands before which door, and whether it is time to go. */
    private void leaving(int standing) {
        int[] at = new int[Math.max(1, doors.size())];
        for (Seat s : seats) {
            if (s == null) continue;
            s.door = -1;
            for (int i = 0; i < doors.size() && s.stands() && doors.get(i).gate() < room.gates.size(); i++) {
                if (Door.before(room.gates.get(doors.get(i).gate()), s.body.x, s.body.y, s.body.z)) s.door = i;
            }
            if (s.door >= 0) at[s.door]++;
        }
        int most = 0;
        for (int i = 1; i < doors.size(); i++) if (at[i] > at[most] || at[i] == at[most] && i == goingTo) most = i;
        if (doors.isEmpty() || at[most] == 0 || at[most] * 2 < standing) {
            going = 0;
            goingTo = -1;
            return;
        }
        if (goingTo != most) {
            goingTo = most;
            going = GOES;
        }
        if (at[most] == standing) going = Math.min(going, ALL_GO);
        if (going > 1) going--;
    }

    // ---- what the monsters ask

    /** Whom {@code m}, at place {@code p}, goes after: whoever is nearest along the way, or else in a straight line. */
    Seat after(Monster m, int p) {
        if (p >= 0 && flow.far(p) != Float.MAX_VALUE) {
            Seat s = after[flow.whose(p)];
            if (s != null && s.stands()) return s;
        }
        return closest(m.x, m.y, m.z);
    }

    /** The player on their feet nearest to (x, y, z), or null. */
    private Seat closest(double x, double y, double z) {
        Seat best = null;
        double least = 1e12;
        for (Seat s : seats) {
            if (s == null || !s.stands()) continue;
            double dx = s.body.x - x, dy = s.body.y - y, dz = s.body.z - z, d = dx * dx + dy * dy * 2 + dz * dz;
            if (d < least) {
                least = d;
                best = s;
            }
        }
        return best;
    }

    /** How far the nearest player is from (x, z). */
    private double alone(double x, double z) {
        double least = 1e9;
        for (Seat s : seats) if (s != null && s.state != AWAY) least = Math.min(least, Math.hypot(s.body.x - x, s.body.z - z));
        return least;
    }

    /** Whether nothing stands between {@code m}'s head and a player's. */
    boolean clear(Monster m, Body b) {
        return sees(m.x, m.y + Math.max(m.kind.tall * 0.85, 0.7), m.z, b);
    }

    /** ... or between (x, y, z) and that. */
    boolean sees(double x, double y, double z, Body b) {
        double dx = b.x - x, dy = b.y + b.tall() * 0.8 - y, dz = b.z - z, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return l < 0.5 || !ground.rays.blocked((float) x, (float) y, (float) z, (float) (dx / l), (float) (dy / l), (float) (dz / l), (float) (l - 0.3), feel.ray);
    }

    /** How many monsters do one of these things ({@link Shape#states}) to {@code s} just now; to anybody, if that is null. */
    int busy(Seat s, long what) {
        int n = 0;
        for (Monster m : monsters) if ((s == null || m.after == s) && m.there() && (what >>> m.state & 1) != 0) n++;
        return n;
    }

    /** How many players stand no farther than {@code far} from there, and about as high. */
    int within(double x, double y, double z, double far) {
        int n = 0;
        for (Seat s : seats) if (s != null && s.stands() && Math.abs(s.body.y - y) < 3 && Math.hypot(s.body.x - x, s.body.z - z) < far) n++;
        return n;
    }

    /** One of the players who stand, whoever it may be (null: none does). */
    Seat anyone(Random n) {
        Seat one = null;
        int k = 0;
        for (Seat s : seats) if (s != null && s.stands() && n.nextInt(++k) == 0) one = s;
        return one;
    }

    /** {@code m} lets something fly from (x, y, z), that way. */
    void bolt(Monster m, Bolt.Sort sort, double x, double y, double z, double yaw, double pitch, double harm) {
        Bolt o = Bolt.thrown(ground, feel, ++thrown, m.slot, tick, x, y, z, yaw, pitch, sort);
        o.harm = harm;
        bolts.add(o);
        words.reset().u8(BOLT);
        o.write(words);
        for (Seat s : seats) if (s != null && Math.hypot(s.body.x - x, s.body.z - z) < TOLD) s.tell(words);
    }

    /** A strike falls. */
    void blow(Blow b) {
        blows.add(b);
    }

    // ---- what the players are told

    /** Every other tick: where everything is and how it is, as the packets will say it. */
    private void remember() {
        int time = tick * Trail.TICK;
        for (Monster m : monsters) {
            int i = m.slot, is = m.is();
            long p = is == 0 ? 0 : pack.monster(m.x, m.y, m.z, m.yaw, is);
            if (p == now[i] && is >> 8 == nowMore[i]) {
                trails[i].rest(time);
                continue;
            }
            pack.monster(trails[i], time, p == 0 ? now[i] & ~0xFFL : p, is >> 8, Monster.other(is, (int) now[i]));
            now[i] = p;
            nowMore[i] = is >> 8;
            changed[i] = tick;
        }
        for (int i = 0; i < SEATS; i++) {
            Seat s = seats[i];
            if (s == null) continue;
            long a = pack.player(s.body);
            int b = Pack.hands(s.body, s.odd), c = Pack.more(s.body);
            // (one who is on the move but of whom nothing has come is not standing still)
            boolean moves = s.body.speed() > 0.01 || !s.body.ground;
            if (a != s.a || b != s.b || c != s.c || moves) s.changed = tick;
            s.a = a;
            s.b = b;
            s.c = c;
            if (!s.carried.carries(s.body)) {
                s.carried.hands(s.body);
                s.gunsChanged = tick;
            }
            a = Pack.stat(s.hero.health, s.state, s.hero.second, s.left, s.helped, s.body.boosts, s.hero.score);
            long gun = s.body.held().code;
            c = Math.min(65535, s.hero.coins);
            int d = (int) Math.ceil(s.hero.shield);
            if (a != s.statA || gun != s.statB || c != s.statC || d != s.statD) s.statChanged = tick;
            s.statA = a;
            s.statB = gun;
            s.statC = c;
            s.statD = d;
        }
    }

    private void tell(Seat s) {
        Wire.Writer w = packet.reset();
        w.i16(visit).i32(tick).i32(s.played);
        int flags = w.length();
        w.u8(Math.max(0, Math.min(15, s.budget - s.waiting.size())));
        // how far the room is: how many are left, which wave this is, how long until they go, and who waits where
        int at = 0;
        for (Seat o : seats) if (o != null && o.door >= 0 && o.door < 4) at += 1 << 4 * o.door;
        w.u8(phase | Math.min(15, waves) << 4).i16(left()).u8(going == 0 ? 0 : (going + 14) / 15).u8(goingTo + 1).i16(at);
        s.body.write(w, s.gunsChanged > s.got);
        // the news they lack, oldest first
        int from = w.length(), n = 0;
        w.u8(0).i16(s.news.isEmpty() ? 0 : s.news.peekFirst().number);
        for (News e : s.news) {
            if (w.length() - from + e.says.length > MOST_NEWS || n == 255) break;
            w.bytes(e.says, 0, e.says.length);
            n++;
        }
        w.array()[from] = (byte) n;
        // of all the rest, what has changed: the nearest first
        int count = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (i == s.number) continue;
            int since;
            double x = s.body.x, z = s.body.z;
            if (i < SEATS) {
                Seat o = seats[i];
                since = o == null ? seatChanged[i] : o.changed;
                if (o != null) {
                    x = o.body.x;
                    z = o.body.z;
                }
            } else if (i < STATS) {
                if (i - SEATS >= monsters.size()) {
                    i = STATS - 1;
                    continue;
                }
                Monster m = monsters.get(i - SEATS);
                since = changed[i - SEATS];
                x = m.x;
                z = m.z;
            } else if (i < LYING) {
                Seat o = seats[i - STATS];
                since = o == null ? seatChanged[i - STATS] : o.statChanged;
                // (how everybody is does not wait for who is near)
                if (o != null) x += 3;
            } else {
                since = lootChanged[i - LYING];
                x += 12;
            }
            if (Math.max(since, s.owed[i]) <= s.got) continue;
            double d = (x - s.body.x) * (x - s.body.x) + (z - s.body.z) * (z - s.body.z);
            // (longer without word: sooner its turn)
            d /= 1 + (tick - s.said[i]) * 0.1;
            int k = count++;
            while (k > 0 && rank[k - 1] > d) {
                rank[k] = rank[k - 1];
                order[k] = order[k - 1];
                k--;
            }
            rank[k] = d;
            order[k] = i;
        }
        int put = 0, many = w.length();
        w.u8(0);
        for (int k = 0; k < count; k++) {
            int i = order[k];
            if (w.length() + Pack.bytes(i) > MOST - 20) {
                s.owed[i] = tick;
                order[k] = ~i;
                continue;
            }
            put++;
            s.said[i] = tick;
            w.u8(i);
            if (i < SEATS) {
                Seat o = seats[i];
                w.i64(o == null ? 0 : o.a).i32(o == null ? 0 : o.b).u8(o == null ? 0 : o.c);
                w.u8(o == null || Double.isNaN(o.offset) ? 0 : (int) Math.max(-127, Math.min(127, Math.rint((o.played + o.offset - tick) * 8))));
            } else if (i < STATS) {
                w.i64(now[i - SEATS]).i16(nowMore[i - SEATS]);
            } else if (i < LYING) {
                Seat o = seats[i - STATS];
                w.i64(o == null ? 0 : o.statA).i64(o == null ? 0 : o.statB).i16(o == null ? 0 : o.statC).u8(o == null ? 0 : o.statD);
            } else {
                Loot l = loot[i - LYING];
                w.i64(l == null ? 0 : pack.loot(l)).i64(Pack.what(l));
            }
        }
        w.array()[many] = (byte) put;
        if (put < count) {
            // what did not fit has not stood still: say so
            w.array()[flags] |= (byte) HELD;
            long[] held = new long[(SLOTS + 63) / 64];
            for (int k = 0; k < count; k++) if (order[k] < 0) held[~order[k] >> 6] |= 1L << (~order[k] & 63);
            for (long h : held) w.i64(h);
        }
        sent++;
        sentBytes += w.length();
        s.hero.guest.send(w);
    }

    /** In a packet's flags: some of what changed is not in it. */
    static final int HELD = 128;

    // ---- for whoever measures it, and for the run

    /** The body of the player in place {@code number} (null: nobody): the host's word. */
    Body body(int number) {
        return seats[number] == null ? null : seats[number].body;
    }

    Seat seat(int number) {
        return seats[number];
    }

    List<Monster> monsters() {
        return monsters;
    }

    List<Bolt> bolts() {
        return bolts;
    }

    Loot[] loot() {
        return loot;
    }

    double[] shrine() {
        return shrine;
    }

    /** How many play. */
    int party() {
        return party;
    }

    /** The boss of this room (null: there is none, or not yet). */
    Monster boss() {
        return boss;
    }

    /** A monster more, right there: for whoever tries something. */
    Monster add(Monster.Kind k, double x, double y, double z) {
        return add(k, false, x, y, z);
    }

    Monster add(Monster.Kind k, boolean shielded, double x, double y, double z) {
        Monster m = monster();
        broad(k);
        m.come(k, shielded, x, y, z, 0, Math.max(1, number), party, random);
        if (k.boss()) boss = m;
        return m;
    }

    public int now() {
        return tick;
    }

    /** Bytes of the packets sent so far, without what carries them, and how many packets. */
    public long sentBytes() {
        return sentBytes;
    }

    public int sent() {
        return sent;
    }
}
