package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * The looter-shooter on the host: the gatehouse, where a party meets, and the run it sets out on from there, through room
 * after room with no last one, until everyone is down at once. Each room is an {@link Arena}. While one is played those
 * behind its doors are chosen and built, so that nobody waits at a door; whoever comes meanwhile waits in the gatehouse and
 * joins the others at the next one.
 *
 * <p>It runs on a thread of its own ({@link #tick} sixty times a second), apart from the arcade's lobby, so that neither
 * holds up the other. {@link #join}, {@link #leave}, {@link #received} and {@link #ask} may be called from any thread.
 */
public final class Run {

    /** After every so many rooms there is a shrine to send things home from; and every so many a boss waits. */
    static final int SHRINE = 5, BOSS = 10;
    /** From this room on one in about three has fog and mud. */
    private static final int FOUL_FROM = 4;
    private static final double FOUL = 0.35;
    /** How many rooms they remember, and out of how many that might come next the one is taken that reminds them least of those. */
    private static final int REMEMBERS = 8, TRIES = 8;
    /** How often a door leads to one of the two rooms that were built whole in the workshop, if they have not been there lately. */
    private static final double FINISHED = 0.10;
    /** When everyone is down: so long until they are back in the gatehouse. */
    private static final int LOST_FOR = 9 * Motion.RATE;
    /** So often the {@link Party} hears how many points everyone has. */
    private static final int COUNTS = 2 * Motion.RATE;
    /** Of the coins on a player this share comes home when a run ends. */
    private static final double COINS_HOME = 0.5;

    /**
     * What a player asks for at the chest or at a shrine: send this gun home (a hand, or {@link #BAG} and a slot of the bag), this
     * kind of ammo, the coins, or all of it; take this gun along, or this kind of ammo; send home what is in this slot of the bag,
     * take these items along; and of the shop: this gun of those it has, or this kind of ammo.
     */
    public static final int SEND_GUN = 0, SEND_AMMO = 1, SEND_COINS = 2, SEND_ALL = 3, TAKE_GUN = 4, TAKE_AMMO = 5, SEND_ITEM = 6, TAKE_ITEM = 7, BUY_GUN = 8, BUY_AMMO = 9;
    public static final int BAG = 16;
    /** So much ammo goes at a time, and what that costs in the shop, coins; and from how far away one can ask, metres. */
    public static final int AMMO_STEP = 100, AMMO_PRICE = 20;
    public static final double CHEST_REACH = 3.5;

    /** The way to a player: the packets of the room they are in, and what must not get lost. Called on the run's thread. */
    public interface Guest extends Arena.Line {
        /** They are somewhere else now. */
        void place(Place place);

        /**
         * What is behind the doors of the room {@code visit} they are in; a door at gate {@link #UNPLACED} has not risen. {@code
         * shrine}: where one stands (x, y, z, and the way it faces), null: there is none.
         */
        void doors(int visit, List<Door> doors, double[] shrine);

        /** What they have at home has changed: it is to be kept, and shown to them. */
        void stash(Stash stash);

        /** Everyone is down: this is how it went. */
        void over(Over over);

        /** Their run is over, because everyone is down or they leave: with so many points, after so many rooms cleared. */
        default void ended(int score, int rooms) {}

        /** Who they are to the {@link Party}. */
        default int id() {
            return 0;
        }
    }

    /** Whoever keeps what the party has wagered hears of its runs; each of them goes by {@link Guest#id}. Called on the run's thread. */
    public interface Party {
        /** These set out from the gatehouse. */
        void setsOut(List<Integer> who);

        /** What each of those in the run has by now, the most first. {@code over}: everyone is down, and that is how it ends. */
        void points(Map<Integer, Integer> points, boolean over);
    }

    /** Where a door will be is not settled yet. */
    public static final int UNPLACED = 255;

    /** What may be behind a door: chosen, and being built. */
    private static final class Next {
        final int more;
        final CompletableFuture<Built> built;

        Next(int more, CompletableFuture<Built> built) {
            this.more = more;
            this.built = built;
        }

        boolean ready() {
            return built.isDone() && !built.isCompletedExceptionally();
        }
    }

    private record Built(Layout layout, Paths paths) {}

    private final Executor maker;
    private final Random random;
    private final Hero[] heroes = new Hero[Arena.SEATS];
    private final ConcurrentLinkedQueue<Runnable> asked = new ConcurrentLinkedQueue<>();
    private final Arena gate;
    /** The room the party is in (null: no run is going), and how many ticks the run has gone on. */
    private Arena room;
    private int visits, ticks;
    private List<Next> next = List.of();
    /** Where they have been lately, the last room first; from one run to the next. */
    private final List<Site> been = new ArrayList<>();
    /** The bosses they have not met yet since they last had met all of them. */
    private final List<Monster.Kind> bosses = new ArrayList<>(List.of(Monster.Kind.REAPER, Monster.Kind.BEAST, Monster.Kind.SEXTON));
    /** The doors have been told as they are to be, and where they rose. */
    private boolean told, risen;
    /** Whether the next run is to be a challenge, and whether this one is. */
    private volatile boolean challenge;
    private boolean hard;
    private volatile int number, playing;
    private volatile Party party;
    /** For trying things out: every door leads to a room of this size (null: as it comes). */
    private final Site.Size only;

    public Run(Layout gatehouse, Executor maker, long seed) {
        this(gatehouse, maker, seed, null);
    }

    /**
     * {@code maker}: builds the next rooms, on threads that are in nobody's way. {@code gatehouse}: built already. {@code only}:
     * what every door leads to (null: as it comes).
     */
    public Run(Layout gatehouse, Executor maker, long seed, Site.Size only) {
        this.maker = maker;
        this.only = only;
        random = new Random(seed);
        gate = new Arena(visits++, 0, gatehouse, -1, false, random.nextLong());
        prepare();
    }

    // ---- from any thread

    /** Somebody takes place {@code number}, with {@code stash} at home: they come into the gatehouse. */
    public void join(int number, String name, Stash stash, Guest guest) {
        asked.add(() -> {
            Hero h = heroes[number] = new Hero(number, name, new Stash(stash), guest);
            h.stash.restock(random);
            gate.join(h);
            place(h, gate);
            guest.stash(new Stash(h.stash));
        });
    }

    /** They leave the game. */
    public void leave(int number) {
        asked.add(() -> {
            Hero h = heroes[number];
            if (h == null) return;
            boolean out = room != null && room.seat(number) != null;
            (out ? room : gate).leave(number);
            if (out) home(h);
            else back(h);
            h.guest.stash(new Stash(h.stash));
            heroes[number] = null;
        });
    }

    /** What the computer of the player in place {@code number} sent. */
    public void received(int number, byte[] data) {
        asked.add(() -> {
            Wire.Reader r = new Wire.Reader(data);
            int visit = r.u16();
            // (what was still on its way from the last room is dropped)
            if (visit == gate.visit) gate.received(number, r);
            else if (room != null && visit == room.visit) room.received(number, r);
        });
    }

    /** They ask for something of their chest's: {@link #SEND_GUN} and so on, and which. */
    public void ask(int number, int what, int which) {
        asked.add(() -> {
            Hero h = heroes[number];
            if (h != null && trade(h, what, which)) h.guest.stash(new Stash(h.stash));
        });
    }

    /**
     * Whether the runs that set out from now on are challenges: no ammo comes back by itself and the monsters hand none out, it
     * lies about in boxes that whoever finds them opens for all; and points count for half as much again.
     */
    public void challenge(boolean on) {
        challenge = on;
    }

    public boolean challenge() {
        return challenge;
    }

    /** Who hears of the runs from now on (null: nobody). */
    public void party(Party party) {
        this.party = party;
    }

    /** Which room the party is in; 0: there is no run going. */
    public int number() {
        return number;
    }

    /** How many are in it. */
    public int playing() {
        return playing;
    }

    // ---- its own thread

    public void tick() {
        idle();
        if (gate.count() > 0) gate.tick();
        if (room != null) {
            room.tick();
            if (++ticks % COUNTS == 0 && room.phase() != Arena.LOST) points(false);
        }
        doors();
        Arena a = room != null ? room : gate;
        int door = a.gone();
        if (door >= 0) go(a, door);
        if (room != null && room.count() == 0) {
            finish();
        } else if (room != null && room.phase() == Arena.LOST) {
            if (room.since() == 1) over();
            if (room.since() > LOST_FOR) {
                for (Hero h : heroes) if (h != null && room.seat(h.number) != null) move(h, room, gate);
                finish();
            }
        }
        playing = room == null ? 0 : room.count();
    }

    /** With nobody in it: only who comes and goes. */
    public void idle() {
        for (Runnable r; (r = asked.poll()) != null; ) {
            try {
                r.run();
            } catch (Wire.Malformed ignored) {
                // a stray or broken packet: dropped
            }
        }
    }

    private void place(Hero h, Arena a) {
        h.guest.place(new Place(a.visit, a.number, a.room.site, a.challenge, sum(a.room)));
        if (told) h.guest.doors(a.visit, a.doors(), a.shrine());
    }

    private Layout summed;
    private int sum;

    /** What a room's ground comes to; worked out once, for the whole party. */
    private int sum(Layout l) {
        if (summed != l) {
            summed = l;
            sum = l.ground().sum();
        }
        return sum;
    }

    private void move(Hero h, Arena from, Arena to) {
        from.leave(h.number);
        if (to == gate) {
            h.empty();
            h.stash.restock(random);
            h.guest.stash(new Stash(h.stash));
        } else if (from == gate) {
            h.arm();
        }
        to.join(h);
        place(h, to);
    }

    /** There is no run any more: the gatehouse's doors are up again. */
    private void finish() {
        room = null;
        number = 0;
        prepare();
    }

    // ---- what is behind the doors

    /** Choose what comes after the room the party is in, and have it built. */
    private void prepare() {
        int at = number + 1, party = 0;
        for (Hero h : heroes) if (h != null) party++;
        List<Integer> more = new ArrayList<>(List.of(Door.GUNS, Door.AMMO, Door.COINS, Door.ITEMS));
        Collections.shuffle(more, random);
        int n = 2 + (random.nextDouble() < 0.6 ? 1 : 0) + (at > 2 && random.nextDouble() < 0.25 ? 1 : 0);
        List<Next> all = new ArrayList<>();
        List<Site> offered = new ArrayList<>();
        n = Math.min(n, number == 0 ? 3 : 4);
        Collections.shuffle(bosses, random);
        for (int i = 0; i < n; i++) {
            Site site = offer(at, Math.max(1, party), offered);
            offered.add(site);
            all.add(new Next(more.get(i % more.size()), CompletableFuture.supplyAsync(() -> build(site), maker)));
        }
        next = all;
        told = risen = false;
        (room != null ? room : gate).doors(List.of());
        // (nobody sets out from the gatehouse while the others are in the middle of a run)
        if (room != null) {
            gate.doors(List.of());
            for (Hero h : heroes) if (h != null && gate.seat(h.number) != null) h.guest.doors(gate.visit, List.of(), null);
        }
    }

    /** What is behind one more of the doors to room {@code at}, besides those behind the others. Each tenth is a boss's: every door leads to another one then, as long as there are any they have not met. */
    Site offer(int at, int party, List<Site> offered) {
        return at % BOSS == 0 && only == null ? Site.lair(bosses.get(offered.size() % bosses.size()), random.nextInt(1 << 28)) : choose(at, party, offered);
    }

    /**
     * What is behind the next door: of a few rooms there could be, the one that is least like those they were in last ({@link #been}), and like those behind
     * the other doors ({@code offered}), so that there is something to choose.
     */
    Site choose(int at, int party, List<Site> offered) {
        boolean foul = at >= FOUL_FROM && random.nextDouble() < FOUL;
        Site.Size whole = random.nextBoolean() ? Site.Size.TOMB : Site.Size.GRAVEYARD, last = offered.isEmpty() ? null : offered.get(offered.size() - 1).size();
        if (only == null && random.nextDouble() < FINISHED && been.stream().noneMatch(s -> s.size() == whole) && offered.stream().noneMatch(s -> s.size() == whole)) return new Site(whole, random.nextInt(4), false);
        Site best = null;
        double least = Double.MAX_VALUE;
        for (int t = 0; t < TRIES; t++) {
            Site.Size size = only != null ? only : size(at, party, last);
            Site s = size.finished() ? new Site(size, random.nextInt(4), false) : new Site(size, random.nextInt(1 << 30), foul);
            double like = 0;
            for (int j = 0; j < been.size(); j++) like += s.like(been.get(j)) / (1 + j);
            for (Site o : offered) like += 1.2 * s.like(o);
            if (like >= least) continue;
            least = like;
            best = s;
        }
        return best;
    }

    /** They have come into this one. */
    void remember(Site s) {
        been.add(0, s);
        if (been.size() > REMEMBERS) been.remove(REMEMBERS);
        if (s.boss() == null) return;
        bosses.remove(s.boss());
        if (bosses.isEmpty()) bosses.addAll(List.of(Monster.Kind.REAPER, Monster.Kind.BEAST, Monster.Kind.SEXTON));
    }

    /** How large a room may be: the smallest are there for everyone, the largest take a party. Not twice the same if it can be helped. */
    private Site.Size size(int at, int party, Site.Size not) {
        Site.Size[] all = {Site.Size.HOUSE, Site.Size.HALL, Site.Size.FIELD, Site.Size.STADIUM, Site.Size.FIVE};
        double[] often = {at < 3 ? 3 : 2, 3, 2.2, 1.2, 0.8};
        for (int tries = 0; ; tries++) {
            double sum = 0;
            for (int i = 0; i < all.length; i++) if (party >= all[i].players) sum += often[i];
            double pick = random.nextDouble() * sum;
            for (int i = 0; i < all.length; i++) {
                if (party < all[i].players) continue;
                pick -= often[i];
                if (pick < 0 && (all[i] != not || tries > 4)) return all[i];
                if (pick < 0) break;
            }
        }
    }

    /** That room, or one like it: one in which something went wrong - too few doors one gets to, or a pit without a way out - is passed over. */
    private static Built build(Site site) {
        for (int i = 0; ; i++) {
            Layout l = Layout.of(site);
            Paths p = Paths.of(l);
            if (i > 6 || fit(l, p)) return new Built(l, p);
            Site.Style style = site.style();
            Monster.Kind boss = site.boss();
            do site = new Site(site.size(), site.number() + 7919, site.foul());
            while (site.style() != style || site.boss() != boss);
        }
    }

    static boolean fit(Layout l, Paths p) {
        double[] s = l.starts.get(0);
        int start = p.at(s[0], s[1], s[2]);
        if (start < 0) return false;
        boolean[] go = p.from(start);
        for (double[] o : l.starts) {
            int q = p.at(o[0], o[1], o[2]);
            if (q < 0 || !go[q]) return false;
        }
        int doors = 0, one = -1;
        for (Layout.Gate g : l.gates) {
            int q = p.at(g.x() + 1.4 * StrictMath.sin(g.yaw()), g.y(), g.z() + 1.4 * StrictMath.cos(g.yaw()));
            if (q < 0 || !go[q]) continue;
            doors++;
            one = q;
        }
        if (doors < Math.min(3, l.gates.size())) return false;
        boolean[] back = p.to(one);
        int shut = 0;
        for (int i = 0; i < go.length; i++) if (go[i] && !back[i]) shut++;
        return shut * p.cell * p.cell < 6;
    }

    /** As soon as they are all chosen, tell the players, so that their computers can build them too; and again when they have risen. */
    private void doors() {
        Arena a = room != null ? room : gate;
        boolean up = a.phase() == Arena.CLEAR || a == gate;
        if (!told) {
            for (Next n : next) if (!n.ready()) return;
            List<Door> l = new ArrayList<>();
            for (int i = 0; i < next.size(); i++) l.add(new Door(a == gate ? i : UNPLACED, next.get(i).built.join().layout.site, next.get(i).more));
            // (in the gatehouse the middle gate is used last)
            if (a == gate && l.size() == 2) l.set(1, new Door(2, l.get(1).to(), l.get(1).more()));
            a.doors(l);
            told = true;
            if (up && a != gate) a.rise();
            risen = up;
        } else if (up && !risen) {
            risen = true;
        } else {
            return;
        }
        for (Hero h : heroes) if (h != null && a.seat(h.number) != null) h.guest.doors(a.visit, a.doors(), a.shrine());
    }

    /** Through door {@code i} of {@code from}: the whole party, and whoever has been waiting in the gatehouse. */
    private void go(Arena from, int i) {
        Next n = i < next.size() ? next.get(i) : null;
        if (n == null || !n.ready()) {
            from.hold();
            return;
        }
        if (from == gate) {
            ticks = 0;
            hard = challenge;
        }
        Arena to = new Arena(visits++ & 0xFFFF, number + 1, n.built.join().layout, n.more, hard, random.nextLong());
        if (visits == 1 << 16) visits = 1;
        List<Hero> all = new ArrayList<>();
        for (Hero h : heroes) if (h != null) all.add(h);
        if (hard) to.stock(all.size());
        Arena before = room;
        room = to;
        remember(to.room.site);
        number = to.number;
        told = false;
        for (Hero h : all) {
            Arena was = before != null && before.seat(h.number) != null ? before : gate;
            if (was == gate) {
                h.setOut();
                h.stash.runs++;
            }
            h.health = Math.max(h.health, Hero.RETURNS);
            move(h, was, to);
        }
        prepare();
        Party p = party;
        if (from == gate && p != null) p.setsOut(all.stream().map(h -> h.guest.id()).toList());
    }

    // ---- the end of it

    /** Those in the room, whoever has the most points first. */
    private List<Hero> ranked() {
        List<Hero> all = new ArrayList<>();
        for (Hero h : heroes) if (h != null && room.seat(h.number) != null) all.add(h);
        all.sort(Comparator.comparingInt(h -> -h.score));
        return all;
    }

    private void points(boolean over) {
        Party p = party;
        if (p == null) return;
        Map<Integer, Integer> points = new LinkedHashMap<>();
        for (Hero h : ranked()) points.put(h.guest.id(), h.score);
        p.points(points, over);
    }

    /** Everyone is down: what each of them did, and what of it comes home. */
    private void over() {
        List<Hero> all = ranked();
        List<Over.Row> rows = new ArrayList<>();
        for (Hero h : all) {
            boolean best = h.score > h.stash.score && h.score > 0;
            int kills = h.kills, coins = home(h);
            rows.add(new Over.Row(h.number, h.name, h.score, kills, h.heads, h.downs, h.helped, coins, best));
        }
        Over o = new Over(cleared(), ticks / Motion.RATE, hard, List.copyOf(rows));
        for (Hero h : all) {
            h.guest.over(o);
            h.guest.stash(new Stash(h.stash));
        }
        points(true);
    }

    /** How many rooms the party has behind it, this one among them once nothing is left in it. */
    private int cleared() {
        return room.phase() == Arena.CLEAR ? number : number - 1;
    }

    /** The run is over for {@code h}: half their coins come home, the rest is lost. How many that were. */
    private int home(Hero h) {
        int coins = (int) Math.floor(h.coins * COINS_HOME);
        h.stash.coins += coins;
        h.stash.score = Math.max(h.stash.score, h.score);
        h.stash.kills += h.kills;
        h.coins = h.kills = 0;
        h.guest.ended(h.score, cleared());
        return coins;
    }

    /** They leave from the gatehouse: what they had taken along goes back into the chest, and a gun it has no room for is worth half its price. */
    private void back(Hero h) {
        Body b = h.hands;
        Stash t = h.stash;
        List<Gun> guns = new ArrayList<>();
        for (Gun g : b.guns) if (g != null && !g.equals(Gun.BASIC)) guns.add(g);
        for (Slot l : b.bag) {
            if (l == null) continue;
            if (l.gun() == null) t.gets(l.item(), l.count());
            else if (!l.gun().equals(Gun.BASIC)) guns.add(l.gun());
        }
        for (Gun g : guns) {
            if (t.guns.size() < Stash.GUNS) t.guns.add(g);
            else t.coins += g.price() / 2;
        }
        for (int i = 0; i < Ammo.KINDS; i++) t.ammo[i] = Math.min(Hands.POUCH, t.ammo[i] + spare(b, i));
        t.coins += h.coins;
    }

    /** How much ammo of kind {@code i} they have beyond what everyone is given. */
    private static int spare(Body b, int i) {
        return Math.max(0, b.ammo[i] - (i == 0 ? Hands.START : 0));
    }

    // ---- the chest and the shop

    /** Whether {@code h} may send things home from where they are, take things along, or buy some; and it is done. */
    private boolean trade(Hero h, int what, int which) {
        boolean out = room != null && room.seat(h.number) != null, buys = what == BUY_GUN || what == BUY_AMMO;
        Arena a = out ? room : gate;
        Arena.Seat s = a.seat(h.number);
        if (s == null || !s.stands() || which < 0) return false;
        double[] at = buys ? a.room.shop : out ? a.shrine() : a.room.chest;
        Body b = s.body;
        if (at == null || Math.hypot(at[0] - b.x, at[2] - b.z) > CHEST_REACH + 1) return false;
        // (from a shrine there is only a way home)
        if (out && (what == TAKE_GUN || what == TAKE_AMMO || what == TAKE_ITEM)) return false;
        Stash t = h.stash;
        switch (what) {
            case SEND_GUN -> {
                return which < Hands.GUNS ? send(b, t, which, out) : which >= BAG && which < BAG + Hands.SLOTS && sendSlot(b, t, which - BAG, out);
            }
            case SEND_ITEM -> {
                return which < Hands.SLOTS && sendSlot(b, t, which, out);
            }
            case SEND_AMMO -> {
                if (which >= Ammo.KINDS) return false;
                // (in the gatehouse everyone is given some, over and over: that stays)
                int n = Math.min(AMMO_STEP, Math.min(out ? b.ammo[which] : spare(b, which), Hands.POUCH - t.ammo[which]));
                b.ammo[which] -= n;
                t.ammo[which] += n;
                return n > 0;
            }
            case SEND_COINS -> {
                int n = h.coins;
                t.coins += n;
                h.coins = 0;
                return n > 0;
            }
            case SEND_ALL -> {
                // (but for the gun in hand, and the ammo one begins with)
                boolean any = h.coins > 0;
                t.coins += h.coins;
                h.coins = 0;
                for (int i = 0; i < Hands.GUNS; i++) if (i != b.gun) any |= send(b, t, i, out);
                for (int i = 0; i < Hands.SLOTS; i++) any |= sendSlot(b, t, i, out);
                for (int i = 0; i < Ammo.KINDS; i++) {
                    int n = Math.min(spare(b, i), Hands.POUCH - t.ammo[i]);
                    b.ammo[i] -= n;
                    t.ammo[i] += n;
                    any |= n > 0;
                }
                return any;
            }
            case TAKE_GUN -> {
                if (which >= t.guns.size()) return false;
                Gun g = t.guns.get(which);
                if (gets(b, g)) {
                    t.guns.remove(which);
                    return true;
                }
                // for the one in hand
                Gun was = b.held();
                if (was.equals(Gun.BASIC)) t.guns.remove(which);
                else t.guns.set(which, was);
                b.hold(b.gun, Slot.of(g, g.magazine, Ammo.KINETIC));
                b.change = g.change();
                b.raised = b.reload = b.wait = b.uses = 0;
                return true;
            }
            case TAKE_AMMO -> {
                if (which >= Ammo.KINDS) return false;
                int n = Math.min(AMMO_STEP, Math.min(t.ammo[which], Hands.POUCH - b.ammo[which]));
                b.ammo[which] += n;
                t.ammo[which] -= n;
                return n > 0;
            }
            case TAKE_ITEM -> {
                if (which >= t.items.size()) return false;
                Slot l = t.items.get(which);
                int n = 0;
                while (n < l.count() && b.gets(l.item())) n++;
                if (n == l.count()) t.items.remove(which);
                else t.items.set(which, Slot.of(l.item(), l.count() - n));
                return n > 0;
            }
            case BUY_GUN -> {
                Gun g = which < Stash.OFFERS ? t.offers[which] : null;
                if (g == null || g.price() > t.coins) return false;
                if (!gets(b, g)) {
                    if (t.guns.size() >= Stash.GUNS) return false;
                    t.guns.add(g);
                }
                t.coins -= g.price();
                t.offers[which] = null;
                return true;
            }
            case BUY_AMMO -> {
                if (which >= Ammo.KINDS || t.coins < AMMO_PRICE) return false;
                if (b.ammo[which] + AMMO_STEP <= Hands.POUCH) b.ammo[which] += AMMO_STEP;
                else if (t.ammo[which] + AMMO_STEP <= Hands.POUCH) t.ammo[which] += AMMO_STEP;
                else return false;
                t.coins -= AMMO_PRICE;
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** {@code g}, full, into a free hand or else into the bag. Whether there was room for it. */
    private static boolean gets(Body b, Gun g) {
        Slot l = Slot.of(g, g.magazine, Ammo.KINETIC);
        int hand = b.hand(), slot = b.room();
        if (hand >= 0) b.hold(hand, l);
        else if (slot >= 0) b.bag[slot] = l;
        return hand >= 0 || slot >= 0;
    }

    /** What was in a gun that is sent home stays with whoever sends it ({@code out}: from a run; in the gatehouse it has cost them nothing). */
    private static void unload(Body b, Slot l, boolean out) {
        int kind = l.loads().ordinal();
        if (out) b.ammo[kind] = Math.min(Hands.POUCH, b.ammo[kind] + l.count() * l.gun().kind.ammo);
    }

    /** What is in slot {@code i} of the bag goes home, or as much of it as there is room for there. */
    private static boolean sendSlot(Body b, Stash t, int i, boolean out) {
        Slot l = b.bag[i];
        if (l == null) return false;
        if (l.gun() == null) {
            int n = t.gets(l.item(), l.count());
            b.bag[i] = Slot.of(l.item(), l.count() - n);
            return n > 0;
        }
        if (l.gun().equals(Gun.BASIC) || t.guns.size() >= Stash.GUNS) return false;
        t.guns.add(l.gun());
        unload(b, l, out);
        b.bag[i] = null;
        return true;
    }

    /** The gun in hand {@code i} goes home; whoever sends their last one is given what everyone is given. */
    private static boolean send(Body b, Stash t, int i, boolean out) {
        Gun g = b.guns[i];
        if (g == null || g.equals(Gun.BASIC) || t.guns.size() >= Stash.GUNS) return false;
        t.guns.add(g);
        unload(b, Slot.of(g, b.loaded[i], b.loads[i]), out);
        b.hold(i, null);
        if (i != b.gun) return true;
        b.raised = b.reload = b.wait = b.uses = 0;
        for (int k = 0; k < Hands.GUNS; k++) {
            if (b.guns[k] == null) continue;
            b.gun = k;
            b.change = b.guns[k].change();
            return true;
        }
        b.hold(i, Slot.of(Gun.BASIC, Gun.BASIC.magazine, Ammo.KINETIC));
        b.change = Gun.BASIC.change();
        return true;
    }

    // ---- for whoever measures it

    Arena gate() {
        return gate;
    }

    Arena room() {
        return room;
    }

    Hero hero(int number) {
        return heroes[number];
    }

    public int ticks() {
        return ticks;
    }

    /** Bytes of the packets sent in the room and in the gatehouse. */
    long sentBytes() {
        return gate.sentBytes() + (room == null ? 0 : room.sentBytes());
    }

    int sent() {
        return gate.sent() + (room == null ? 0 : room.sent());
    }
}
