package com.larsons.game.mp;

import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.HandRank;
import com.larsons.game.casino.Holdem;
import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Slots;
import com.larsons.game.casino.Wheel;
import com.larsons.game.crane.Aim;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.hockey.Tactics;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.Predictor;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Server;
import com.larsons.game.net.Session;
import com.larsons.game.pinball.Autoplay;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.shooter.Keys;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Wits;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Unlockables;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntPredicate;
import java.util.function.UnaryOperator;

/**
 * A player the program runs, for trying a lobby out alone ({@code
 * --bots=N}): it signs in like anyone (to an account of its own on the host,
 * with a PIN only the host's vault can make: {@code Vault.botPin}), in a look
 * picked at random, and wanders the arcade - walking to a spot, standing a
 * while, now and then waving, dancing, hopping or saying something, and now
 * and then going through the doorway to wander the casino a while. When a
 * real player sits down at a cabinet, bots wander over and join the game,
 * each wagering a few tokens, so the wagers can be tried without friends; and
 * when one sits down at a poker table, bots come and sit down there too, and
 * play their hands (tightly, by a rough idea of how good their cards are, with
 * the odd bluff), for real tokens of their own; at a roulette table, they
 * take the stools beside the player and bet a few chips each spin (red or
 * black, a dozen, now and then a number), done once the player is; and at the
 * slot machines, they sit down at the free machines beside the player's and
 * pull their handles every few seconds, small bets, till the player goes; and
 * when a real player steps up to the air hockey table with its other end free,
 * one comes over and plays them there (a few tokens on each game, its way:
 * {@link Tactics}) - and while a game is on there, others come and stand
 * round the table to watch it, cheering the goals; and while a real player
 * plays the claw machine, a bot or two comes to watch, cheering a win and
 * groaning at a slip - and now and then, with nobody real near it, a bot has
 * a go or three at it itself (its way: {@link Aim}), for real tokens; and the
 * same at the pinball tables: a bot or two watches a real player's game over
 * their shoulder (a cheer for a jackpot or multiball, a groan for a ball gone
 * down), and with nobody real near one, a bot plays a game or two there itself
 * ({@link Autoplay}), stepping back between games for a real player who comes up. And when a real player is in the
 * looter-shooter's room, the bots who are not at any of these come in after them and play there ({@link Wits}), until
 * nobody real is left in it.
 */
final class Bot implements AutoCloseable {

    private static final String[] NAMES = {"Pixel", "Joy", "Neon", "Turbo", "Glitch", "Combo", "Arcadia", "Bit",
            "Chip", "Dash", "Echo", "Fizz", "Gizmo", "Hex", "Ion"};
    private static final String[] HELLOS = {"hi all!", "hey everyone", "hello hello", "made it!", "evening, arcade"};
    private static final String[] LINES = {"this carpet though", "anyone up for air hockey?", "the claw machine is rigged",
            "need more tokens", "first one to the prizes wins", "nice look!", "who's hosting tonight?",
            "I could live in here", "high score or bust", "brb, snacks", "gg", "love the neon"};
    private static final long[] WAGERS = {0, 5, 10, 10, 25};
    /** The names the bots in this program go by, so a bot can tell a real player at a cabinet from another bot. */
    private static final Set<String> BOTS = ConcurrentHashMap.newKeySet();

    private final String host, base;
    private String name;
    private int tries, knocks;
    private final int port;
    private final Appearance look;
    private final UnaryOperator<String> pinFor;
    private Session session;
    private double delay;
    private final World world;
    private final Random random;
    private final PlayerInput want = new PlayerInput();
    private double tx, tz, wait, stuck, lastDist, yaw, hello;
    /** The leg of the way it is on ({@link #waypoint}), and which corner of the way round things in a room. */
    private int leg;
    private final Paths.Follow way = new Paths.Follow();
    private boolean walking, started;
    /** A cabinet it is heading for (or sits at), and how long it has been heading there. */
    private World.Usable cabinet;
    private boolean seated;
    private double heading, nextLook;
    /** A poker table it is heading for (or sits at); when its turn there began, and how long it thinks. */
    private World.Usable pokerTable;
    private boolean atTable;
    private double turnWait = -1, readyWait = -1, nextTable;
    private String turnKey = "";
    /**
     * A roulette table it is heading for (or sits at); when it next puts a chip down (or says it is done); the
     * spin it is betting on, how many bets it has put down and wants this spin; the spin it last spoke up at.
     */
    private World.Usable wheelTable;
    private boolean atWheel;
    private double betWait, nextWheel;
    private int betSpin = Integer.MIN_VALUE, betsPut, betsWanted, saidSpin = Integer.MIN_VALUE;
    /**
     * A blackjack table it is heading for (or sits at); when it next bets, says Deal, answers about insurance or
     * makes a move; the round it put its bet down for, whether it has, and the round it last spoke up at; the
     * hand it last thought about.
     */
    private World.Usable blackjackTable;
    private boolean atBlackjack, bjBet;
    private double bjWait, nextBlackjack;
    private int bjRound = Integer.MIN_VALUE, bjSaid = Integer.MIN_VALUE;
    private String bjKey = "";
    /** A slot machine it is heading for (or plays); when it next pulls the handle; the spin it last spoke up at. */
    private World.Usable slotMachine;
    private boolean atSlot;
    private double pullWait, nextSlot;
    private int slotSaid = Integer.MIN_VALUE;
    /**
     * The air hockey table it heads for, plays at or watches; whether it is there (at its end, or at the spot it
     * watches from); how it plays; when it next looks for a game, says it is ready, and stops watching; the goals
     * it has seen go in.
     */
    private Table hockeyTable;
    private boolean hockeyPlays, hockeyThere;
    private Tactics tactics;
    private double nextHockey = 2, hockeyReady = -1, watchFor;
    private int hockeyGoals = -1, hockeyRound = Integer.MIN_VALUE;
    /**
     * The claw machine it heads for, plays or watches; whether it is there (at the controls, or at the spot it
     * watches from) and whether it plays; how it aims; how many plays it still means to have and when it asks for
     * the next; when it next looks for one; how long it watches; the machine's counters last seen (its cheers).
     */
    private Machine claw;
    private boolean clawPlays, clawThere;
    private Aim clawAim;
    private int clawPlaysLeft, clawWins = -1, clawSlips = -1;
    private double nextClaw = 8, clawWait, clawWatch;
    /** The claw as its own inputs since the host's word have moved it (as a player's own game has it). */
    private final Crane clawSeen = new Crane();
    /**
     * The pinball table it heads for, plays or watches; whether it is there (at its front, or at the spot it watches
     * from) and whether it plays; its hands on the flippers; how many games it still means to have and when it asks
     * for the next; when it next looks for one; how long it watches; the table's events last seen (its cheers).
     */
    private PinballTable pinTable;
    private boolean pinPlays, pinThere;
    private Autoplay pinHands;
    private int pinGamesLeft, pinEvents = -1;
    private double nextPinball = 12, pinWait, pinWatch;
    /** The table as its own inputs since the host's word have moved it (as a player's own game has it). */
    private final Pinball pinSeen = new Pinball();
    /**
     * In the looter-shooter: how it plays there, and when it was last moved on (by the true time: 0, not yet);
     * when it goes in after a real player, and when it leaves after the last of them.
     */
    private Wits wits;
    private long moved;
    /** The run there it has thought about a wager for. */
    private int wageredOn = -1;
    private double goesIn = -1, goesOut;
    /** Whether the host's override is on for it ({@code --open=override}: everything it asks to wear shown). */
    boolean overridden;
    /** Which of the bots it is: its name and its look go by it. */
    final int number;

    /**
     * Player number {@code n}, joining {@code host}:{@code port} once {@code
     * delay} seconds have gone by, signing in with the PIN {@code pinFor}
     * gives for its name.
     */
    Bot(String host, int port, int n, World world, double delay, UnaryOperator<String> pinFor) {
        this.host = host;
        this.port = port;
        number = n;
        this.world = world;
        this.delay = delay;
        this.pinFor = pinFor;
        this.random = new Random(n * 7919L + 17);
        this.base = NAMES[n % NAMES.length];
        this.name = base;
        String body = random.nextBoolean() ? Appearance.FEMININE : Appearance.MASCULINE;
        this.look = dressUp(Cosmetics.random(body, random), random);
        wait = 0.5 + random.nextDouble() * 2;
        hello = random.nextDouble() < 0.6 ? 1 + random.nextDouble() * 3 : -1;
    }

    /**
     * {@code look} with a nameplate and now and then something from the prize
     * counter (clothes, a pet): a bot has none of it unlocked, so the host shows it only under
     * its override ({@code --open=override}), for pictures of them.
     */
    private static Appearance dressUp(Appearance look, Random random) {
        Appearance out = look;
        if (random.nextDouble() < 0.75) out = out.with(Unlockables.PLATE, Plates.ALL[random.nextInt(Plates.ALL.length)]);
        if (random.nextDouble() < 0.5) {
            java.util.List<Unlockables.Item> clothes = Unlockables.of(Unlockables.Kind.CLOTHES);
            Unlockables.Item i = clothes.get(random.nextInt(clothes.size()));
            out = out.with(i.slot(), i.style());
        }
        if (random.nextDouble() < 0.7) {
            java.util.List<Unlockables.Item> pets = Unlockables.of(Unlockables.Kind.PET);
            Unlockables.Item p = pets.get(random.nextInt(pets.size()));
            out = out.with(Unlockables.PET, new Unlockables.PetPick(p, random.nextInt(p.variants().size())).value());
        }
        return Cosmetics.clean(out);
    }

    /** Its player's number in the lobby (0: not in yet). */
    int id() {
        return session != null && session.joined() ? session.myId() : 0;
    }

    void update(double dt) {
        if (session == null) {
            delay -= dt;
            if (delay > 0) return;
            BOTS.add(name);
            session = Session.join(host, port, look, new Session.Credentials(name, pinFor.apply(name)));
        }
        if (knocks < 20 && Server.BUSY.equals(session.ended())) {
            // too many at the door at once: again in a moment
            knocks++;
            session.close();
            session = null;
            delay = 0.5 + random.nextDouble() * 0.7;
            return;
        }
        Protocol.SignInFailed f = session.signInFailure();
        if (f != null && session.waitingForSignIn() && tries < 4) {
            // the name is someone else's here (or resting): another one
            tries++;
            BOTS.remove(name);
            name = base + " " + (tries + 1);
            BOTS.add(name);
            session.signInAs(new Session.Credentials(name, pinFor.apply(name)));
        }
        PlayerState me = session.meNow();
        if (session.inArena()) shooter(dt);
        else if (me != null) think(dt, me);
        session.update(dt, want);
    }

    /** Whether it is not in the lobby any more: it has made room for somebody, or the host has closed. */
    boolean over() {
        return session != null && session.ended() != null;
    }

    // ------------------------------------------------------------------ the looter-shooter

    /** The place in it of the first who is real; -1: there is nobody. */
    private int realInArena() {
        Protocol.ArenaState a = session.arena();
        if (a == null || !a.open()) return -1;
        for (int i = 0; i < a.in().length; i++) {
            Session.Person p = a.in()[i] == 0 ? null : session.person(a.in()[i]);
            if (p != null && !BOTS.contains(p.name)) return i;
        }
        return -1;
    }

    /** With somebody real in there, and nothing else to do: in after them, a moment later. True as it goes. */
    private boolean goesIn(double dt) {
        if (cabinet != null || pokerTable != null || wheelTable != null || blackjackTable != null || slotMachine != null || hockeyTable != null
                || claw != null || pinTable != null || realInArena() < 0) {
            goesIn = -1;
            return false;
        }
        if (goesIn < 0) goesIn = 0.3 + random.nextDouble() * 4;
        if ((goesIn -= dt) > 0) return false;
        goesIn = 3;                                      // (asked again if the host has not let it in by then)
        walking = false;
        want.moveX = want.moveZ = 0;
        session.sitDown(session.arena().cabinet());
        return true;
    }

    /** Play in there, room after room: with whoever is real, and to the door they choose. */
    private void shooter(double dt) {
        int real = realInArena();
        goesOut = real >= 0 ? 2 + random.nextDouble() * 3 : goesOut - dt;
        if (goesOut <= 0) {
            session.getUp();
            goesOut = 3;
        }
        Play p = session.play();
        if (p == null) {
            wits = null;
            moved = 0;
            return;
        }
        if (wits == null) wits = new Wits(number + 1);
        wits.follow(real);
        Session.Cabinet c = session.cabinet(session.arena().cabinet());
        Protocol.Seat seat = c == null ? null : c.seat(session.myId());
        if (seat != null && c.state().round() != wageredOn && c.state().phase() != Match.Phase.PLAYING.ordinal() && random.nextDouble() < dt * 0.6) {
            // (once for each run, some time while they get ready in the gatehouse)
            wageredOn = c.state().round();
            session.wager(Math.min(session.wallet() == null ? 0 : session.wallet().tokens(), WAGERS[random.nextInt(WAGERS.length)]));
        }
        long t = System.nanoTime();
        double gone = moved == 0 ? dt : Math.min(0.25, (t - moved) / 1e9);
        moved = t;
        Keys keys = p.started() ? wits.think(p, gone) : new Keys();
        if (p.update(gone, t / 1e9, keys) > 0) wits.taken();
        // (what they see and hear there is nothing to them)
        while (p.event() != null) continue;
    }

    private void think(double dt, PlayerState me) {
        if (!started) {
            yaw = session.spawnYaw();
            started = true;
        }
        if (hello > 0 && (hello -= dt) <= 0) session.say(HELLOS[random.nextInt(HELLOS.length)]);
        want.buttons = 0;
        if (goesIn(dt)) return;
        if (hockey(dt, me)) {
            want.yaw = (float) yaw;
            want.pitch = (float) (hockeyPlays ? -0.45 : -0.3);
            return;
        }
        if (crane(dt, me)) {
            want.yaw = (float) yaw;
            want.pitch = (float) (clawThere ? -0.3 : 0);
            return;
        }
        if (pinball(dt, me)) {
            want.yaw = (float) yaw;
            want.pitch = (float) (pinThere ? -0.45 : 0);
            return;
        }
        if (cabinets(dt, me) || tables(dt, me) || wheels(dt, me) || slots(dt, me) || blackjack(dt, me)) {
            want.yaw = (float) yaw;
            want.pitch = 0;
            return;
        }
        if (!walking) {
            want.moveX = 0;
            want.moveZ = 0;
            wait -= dt;
            if (wait <= 0) {
                // somewhere to go, in the open part of the room it is in - or, now and then, of the other
                // room, through the doorway
                World w = world();
                int room = w.roomAt(me.x, me.z);
                if (w.rooms().size() > 1 && random.nextDouble() < (room == 0 ? TO_CASINO : BACK)) {
                    World.Portal p = w.portalIn(room);
                    if (p != null) room = p.to();
                }
                World.Room r = w.rooms().get(room);
                tx = r.minX() + 2 + random.nextDouble() * (r.maxX() - r.minX() - 4);
                tz = r.minZ() + 2 + random.nextDouble() * (r.maxZ() - r.minZ() - 4);
                walking = true;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
            }
        } else if (walkTo(dt, me, 0.8)) {
            walking = false;
            want.moveZ = 0;
            wait = 2 + random.nextDouble() * 5;
            if (random.nextDouble() < 0.45) {
                Emote[] all = Emote.values();
                want.emote = all[random.nextInt(all.length)].id;
            }
            if (random.nextDouble() < 0.12) session.say(LINES[random.nextInt(LINES.length)]);
        }
        want.yaw = (float) yaw;
        want.pitch = 0;
    }

    /**
     * How often a bot's next spot is in the other room (through the doorway): from the arcade (the first
     * room), and back from the casino - so about a third of them are in the casino at a time.
     */
    static final double TO_CASINO = 0.15, BACK = 0.3;

    /** The world as the host has it (as it was made here until it has said). */
    private World world() {
        return session != null && session.world() != null ? session.world() : world;
    }

    /**
     * Where to head for on the way to (tx, tz), and which leg of the way that is: there (0), in the same
     * room; else first a spot square in front of the doorway into its room (1), then straight on through
     * the doorway's middle (2).
     */
    static double[] waypoint(World w, double x, double z, double tx, double tz) {
        int here = w.roomAt(x, z), there = w.roomAt(tx, tz);
        if (here == there) return new double[]{tx, tz, 0};
        World.Portal p = w.portal(here, there);
        if (p == null) return new double[]{tx, tz, 0};
        double front = p.front(x, z), side = p.side(x, z);
        if (front > 0 && front < 2.2 && Math.abs(side) < p.width() / 2 - 0.35) {
            // lined up in front of it: on through it (until it is through: then it is in the other room)
            return new double[]{p.x() - p.nx() * 1.5, p.z() - p.nz() * 1.5, 2};
        }
        return new double[]{p.x() + p.nx() * 1.4, p.z() + p.nz() * 1.4, 1};
    }

    /**
     * One step towards (tx, tz) (through the doorway, when it is in the other room, and round what stands
     * in the way: {@link Paths}); true once there (or stuck).
     */
    private boolean walkTo(double dt, PlayerState me, double near) {
        double[] way = this.way.next(world(), me.x, me.z, tx, tz);
        int now = (int) way[2] * 1000 + (int) way[3];
        if (now != leg) {
            leg = now;
            lastDist = Double.MAX_VALUE;
            stuck = 0;
        }
        double dx = way[0] - me.x, dz = way[1] - me.z;
        double d = Math.hypot(dx, dz);
        double want0 = Math.atan2(dx, dz);
        yaw += Math.IEEEremainder(want0 - yaw, 2 * Math.PI) * Math.min(1, dt * 4);
        want.moveZ = 1;
        want.moveX = 0;
        if (random.nextDouble() < dt * 0.15) want.buttons |= PlayerInput.JUMP;
        if (d < lastDist - 0.05) {
            lastDist = d;
            stuck = 0;
        } else {
            stuck += dt;
        }
        if (stuck > 1.5) this.way.again();
        return way[2] == 0 && Math.hypot(tx - me.x, tz - me.z) < near || stuck > 1.5;
    }

    /**
     * The cabinets: off to one a real player sits at, then sitting there,
     * wagering and ready for each round, until the real players have gone.
     * True while it is busy with one (walking there or sitting).
     */
    private boolean cabinets(double dt, PlayerState me) {
        if (cabinet == null) {
            if (pokerTable != null || wheelTable != null || slotMachine != null || hockeyTable != null
                    || blackjackTable != null || claw != null || pinTable != null
                    || (nextLook -= dt) > 0) return false;
            nextLook = 1 + random.nextDouble() * 2;
            for (Session.Cabinet c : session.cabinets().values()) {
                World.Usable at = usable(c.state().cabinet());
                if (at != null && Table.KIND.equals(at.kind())) continue;     // (the air hockey table: its own way)
                Protocol.ArenaState a = session.arena();
                if (a != null && a.open() && a.cabinet().equals(c.state().cabinet())) continue;     // (the looter-shooter: its own way, too)
                int phase = c.state().phase();
                if (phase != Match.Phase.GATHERING.ordinal() && phase != Match.Phase.COUNTDOWN.ordinal()) continue;
                if (!someoneReal(c) || c.state().seats().size() >= Match.MAX_SEATS - 1) continue;
                if (random.nextDouble() > 0.5) continue;
                cabinet = usable(c.state().cabinet());
                if (cabinet == null) continue;
                tx = cabinet.x();
                tz = cabinet.z();
                heading = 0;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
                seated = false;
                walking = false;
                return true;
            }
            return false;
        }
        Session.Cabinet c = session.cabinet(cabinet.id());
        if (!seated) {
            heading += dt;
            if (c == null || !someoneReal(c)) {
                cabinet = null;
                return false;
            }
            if (walkTo(dt, me, 1.2) || heading > 8) {
                want.moveZ = 0;
                session.sitDown(cabinet.id());
                seated = true;
                heading = 0;
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        yaw += Math.IEEEremainder(cabinet.facing() - yaw, 2 * Math.PI) * Math.min(1, dt * 3);
        Protocol.Seat seat = c == null ? null : c.seat(session.myId());
        heading += dt;
        if (seat == null) {
            if (heading > 3) {
                cabinet = null;             // never sat down (full?), or stood up
                seated = false;
            }
            return cabinet != null;
        }
        heading = 0;
        Match.Phase phase = Match.Phase.values()[Math.min(3, c.state().phase())];
        if (!someoneReal(c) && phase != Match.Phase.PLAYING) {
            session.getUp();
            cabinet = null;
            seated = false;
            wait = 1 + random.nextDouble() * 3;
            return false;
        }
        if (!seat.ready() && (phase == Match.Phase.GATHERING || phase == Match.Phase.RESULTS)
                && random.nextDouble() < dt * 1.5) {
            long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
            session.wager(Math.min(tokens, WAGERS[random.nextInt(WAGERS.length)]));
            session.ready(true);
            if (phase == Match.Phase.RESULTS && seat.place() == 1 && random.nextDouble() < 0.5) session.say("gg!");
        }
        return true;
    }

    /**
     * The poker tables: off to one a real player sits at (with a chair or two left free for anyone
     * else), then sitting there, ready for each hand and playing it, until the real players have gone.
     * True while it is busy with one (walking there or sitting).
     */
    private boolean tables(double dt, PlayerState me) {
        if (pokerTable == null) {
            if (cabinet != null || wheelTable != null || slotMachine != null || hockeyTable != null
                    || blackjackTable != null || claw != null || pinTable != null
                    || (nextTable -= dt) > 0) return false;
            nextTable = 1 + random.nextDouble() * 2;
            for (Session.Table t : session.tables().values()) {
                if (!someoneReal(t.state()) || taken(t.state()) >= Holdem.SEATS - 2) continue;
                if (random.nextDouble() > 0.6) continue;
                long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
                if (tokens < t.state().big() * 10) continue;           // (too few to play: it stays out)
                pokerTable = usable(t.state().id());
                if (pokerTable == null) continue;
                double[] to = chairApproach(world(), t.state(), pokerTable, me.x, me.z);
                tx = to[0];
                tz = to[1];
                heading = 0;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
                atTable = false;
                walking = false;
                return true;
            }
            return false;
        }
        Session.Table t = session.table(pokerTable.id());
        if (!atTable) {
            heading += dt;
            if (t == null || !someoneReal(t.state()) || heading > 40) {
                pokerTable = null;
                return false;
            }
            // (up to a free chair, then the host sits it in the free chair nearest it)
            if (walkTo(dt, me, 0.5)) {
                want.moveZ = 0;
                session.sitAtTable(pokerTable.id());
                atTable = true;
                heading = 0;
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        Protocol.TableState st = t == null ? null : t.state();
        Protocol.TableSeat seat = st == null ? null : st.seatOf(session.myId());
        heading += dt;
        if (seat == null) {
            if (heading > 3) {
                pokerTable = null;          // never sat down (full, too few tokens?), or stood up
                atTable = false;
                nextTable = 4 + random.nextDouble() * 4;
            }
            return pokerTable != null;
        }
        heading = 0;
        yaw = me.seatYaw;
        Holdem.Phase phase = Holdem.Phase.values()[Math.min(3, st.phase())];
        boolean inHand = phase == Holdem.Phase.PLAYING && seat.has(Protocol.SEAT_IN_HAND)
                && !seat.has(Protocol.SEAT_FOLDED);
        if (!someoneReal(st) && !inHand) {
            session.leaveTable(pokerTable.id());
            pokerTable = null;
            atTable = false;
            wait = 1 + random.nextDouble() * 3;
            nextTable = 3;
            return false;
        }
        if (!seat.has(Protocol.SEAT_READY) && phase != Holdem.Phase.PLAYING) {
            if (readyWait < 0) readyWait = 0.6 + random.nextDouble() * 2.2;
            if ((readyWait -= dt) <= 0) {
                readyWait = -1;
                session.tableReady(pokerTable.id(), true);
                if (phase == Holdem.Phase.RESULTS && seat.won() > 0 && random.nextDouble() < 0.4) {
                    session.say(random.nextBoolean() ? "nice pot!" : "I'll take that");
                }
            }
        }
        if (inHand && st.actor() == seat.index() && !st.dealing()) {
            String key = st.hand() + "|" + st.street() + "|" + st.currentBet();
            if (!key.equals(turnKey)) {
                turnKey = key;
                turnWait = 0.9 + random.nextDouble() * 2.3;
            }
            if (turnWait >= 0 && (turnWait -= dt) < 0) {
                long[] move = move(st, seat, random);
                session.tableAct(pokerTable.id(), (int) move[0], move[1]);
            }
        }
        return true;
    }

    /** What a bot bets at roulette, in the table's smallest bets: mostly one, now and then two or five. */
    private static final int[] CHIPS = {1, 1, 1, 2, 2, 5};
    private static final String[] HOPES = {"come on...", "come on, red!", "black, black, black", "lucky number, come on",
            "this is the one", "please please please"};
    private static final String[] WINS = {"yes!", "told you", "pay me!", "lucky!", "I'll take it"};

    /**
     * The roulette tables: off to one a real player sits at (with a stool left free for anyone else), then
     * betting a few chips each spin, a moment apart - and done once the real players there are, or the clock
     * runs low - until they have gone. True while it is busy with one (walking there or sitting).
     */
    private boolean wheels(double dt, PlayerState me) {
        if (wheelTable == null) {
            if (cabinet != null || pokerTable != null || slotMachine != null || hockeyTable != null
                    || blackjackTable != null || claw != null || pinTable != null
                    || (nextWheel -= dt) > 0) return false;
            nextWheel = 1 + random.nextDouble() * 2;
            for (Session.Wheel w : session.wheels().values()) {
                Protocol.WheelState st = w.state();
                if (!someoneReal(st) || st.seats().size() >= Roulette.SEATS - 1) continue;
                if (random.nextDouble() > 0.6) continue;
                long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
                if (tokens < st.least() * 20) continue;              // (too few to play a while: it stays out)
                wheelTable = usable(st.id());
                if (wheelTable == null) continue;
                double[] to = stoolApproach(world(), st, wheelTable, me.x, me.z);
                tx = to[0];
                tz = to[1];
                heading = 0;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
                atWheel = false;
                walking = false;
                return true;
            }
            return false;
        }
        Session.Wheel w = session.wheel(wheelTable.id());
        if (!atWheel) {
            heading += dt;
            if (w == null || !someoneReal(w.state()) || heading > 40) {
                wheelTable = null;
                return false;
            }
            // (up to a free stool, then the host sits it on the free stool nearest it)
            if (walkTo(dt, me, 0.5)) {
                want.moveZ = 0;
                session.sitAtTable(wheelTable.id());
                atWheel = true;
                heading = 0;
                betSpin = Integer.MIN_VALUE;
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        Protocol.WheelState st = w == null ? null : w.state();
        Protocol.WheelSeat seat = st == null ? null : st.seatOf(session.myId());
        heading += dt;
        if (seat == null) {
            if (heading > 3) {
                wheelTable = null;          // never sat down (full, too few tokens?), or stood up
                atWheel = false;
                nextWheel = 4 + random.nextDouble() * 4;
            }
            return wheelTable != null;
        }
        heading = 0;
        yaw = me.seatYaw;
        Roulette.Phase phase = Roulette.Phase.values()[Math.min(3, st.phase())];
        if (!someoneReal(st) && phase != Roulette.Phase.SPINNING) {
            // (the real players have gone: up too, any chips down coming back)
            session.leaveTable(wheelTable.id());
            wheelTable = null;
            atWheel = false;
            wait = 1 + random.nextDouble() * 3;
            nextWheel = 3;
            return false;
        }
        if (phase == Roulette.Phase.SPINNING && saidSpin != st.spin() && !seat.bets().isEmpty()) {
            saidSpin = st.spin();
            if (random.nextDouble() < 0.15) session.say(HOPES[random.nextInt(HOPES.length)]);
        }
        if (phase == Roulette.Phase.RESULTS && saidSpin != -st.spin() && seat.won() > seat.staked()) {
            saidSpin = -st.spin();
            if (random.nextDouble() < 0.4) session.say(WINS[random.nextInt(WINS.length)]);
        }
        if (phase != Roulette.Phase.OPEN && phase != Roulette.Phase.BETTING || seat.has(Protocol.WSEAT_DONE)) return true;
        if (betSpin != st.spin()) {
            // (now and then it sits a spin out - never the first: it came to play)
            boolean first = betSpin == Integer.MIN_VALUE;
            betSpin = st.spin();
            betsPut = 0;
            betsWanted = !first && random.nextDouble() < 0.1 ? 0 : 1 + random.nextInt(3);
            // (a while for the real players to look the layout over first: no clock runs till a chip is down)
            betWait = 5 + random.nextDouble() * 7;
        }
        // (once the clock runs, quicker)
        if ((betWait -= dt * (phase == Roulette.Phase.BETTING ? 2.5 : 1)) > 0) return true;
        if (betsPut < betsWanted) {
            long chip = st.least() * CHIPS[random.nextInt(CHIPS.length)];
            chip = Math.min(st.most(), Math.min(chip, Math.max(st.least(), seat.tokens() / 15)));
            if (chip <= seat.tokens()) session.wheelBet(wheelTable.id(), pickBet(random), chip);
            betsPut++;
            betWait = 1 + random.nextDouble() * 2.5;
        } else if (phase == Roulette.Phase.BETTING && (realsDone(st) || w.left() < 12)) {
            session.wheelDone(wheelTable.id(), true);
            betWait = 1;
        } else {
            betWait = 0.5;
        }
        return true;
    }

    /** A blackjack bet a bot likes, in the table's least: mostly the least, now and then twice or five times it. */
    private static final int[] BJ_BETS = {1, 1, 1, 2, 2, 5};

    /**
     * The blackjack tables: off to one a real player sits at (while a few stools are left for anyone else), then
     * a bet each round - a moment after the real players have had time to put theirs down - and Deal once they
     * are ready (or the clock runs low); never insurance; each hand played by the book, a moment's thought a
     * move. Up again once the real players have gone. True while it is busy with one (walking there or sitting).
     */
    private boolean blackjack(double dt, PlayerState me) {
        if (blackjackTable == null) {
            if (cabinet != null || pokerTable != null || wheelTable != null || slotMachine != null
                    || hockeyTable != null || claw != null || pinTable != null || (nextBlackjack -= dt) > 0) {
                return false;
            }
            nextBlackjack = 1 + random.nextDouble() * 2;
            for (Session.Blackjack b : session.blackjacks().values()) {
                Protocol.BlackjackState st = b.state();
                if (!someoneReal(st) || taken(st) >= 4) continue;
                if (random.nextDouble() > 0.6) continue;
                long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
                if (tokens < st.least() * 20) continue;              // (too few to play a while: it stays out)
                blackjackTable = usable(st.id());
                if (blackjackTable == null) continue;
                double[] to = blackjackApproach(world(), st, blackjackTable, me.x, me.z);
                tx = to[0];
                tz = to[1];
                heading = 0;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
                atBlackjack = false;
                walking = false;
                return true;
            }
            return false;
        }
        String id = blackjackTable.id();
        Session.Blackjack b = session.blackjack(id);
        if (!atBlackjack) {
            heading += dt;
            if (b == null || !someoneReal(b.state()) || heading > 40) {
                blackjackTable = null;
                return false;
            }
            // (up to a free stool, then the host sits it on the free stool nearest it)
            if (walkTo(dt, me, 0.5)) {
                want.moveZ = 0;
                session.sitAtTable(id);
                atBlackjack = true;
                heading = 0;
                bjRound = Integer.MIN_VALUE;
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        Protocol.BlackjackState st = b == null ? null : b.state();
        Protocol.BlackjackSeat seat = st == null ? null : st.seatOf(session.myId());
        heading += dt;
        if (seat == null) {
            if (heading > 3) {
                blackjackTable = null;          // never sat down (full, too few tokens?), or stood up
                atBlackjack = false;
                nextBlackjack = 4 + random.nextDouble() * 4;
            }
            return blackjackTable != null;
        }
        heading = 0;
        yaw = me.seatYaw;
        Blackjack.Phase phase = Blackjack.Phase.values()[Math.min(Blackjack.Phase.values().length - 1, st.phase())];
        boolean open = phase == Blackjack.Phase.OPEN || phase == Blackjack.Phase.BETTING;
        if (!someoneReal(st) && (open || phase == Blackjack.Phase.RESULTS)) {
            // (the real players have gone: up too, a bet down coming back)
            session.leaveTable(id);
            blackjackTable = null;
            atBlackjack = false;
            wait = 1 + random.nextDouble() * 3;
            nextBlackjack = 3;
            return false;
        }
        if (phase == Blackjack.Phase.RESULTS && bjSaid != st.round() && seat.has(Protocol.BJS_WINNER)) {
            bjSaid = st.round();
            if (random.nextDouble() < 0.35) session.say(WINS[random.nextInt(WINS.length)]);
        }
        if (open) {
            if (seat.has(Protocol.BJS_DONE)) return true;
            if (bjRound != st.round()) {
                bjRound = st.round();
                bjBet = false;
                // (a while for the real players to bet first: no clock runs till a bet is down)
                bjWait = phase == Blackjack.Phase.OPEN ? 4 + random.nextDouble() * 6 : 1 + random.nextDouble() * 3;
            }
            if ((bjWait -= dt * (phase == Blackjack.Phase.BETTING ? 2 : 1)) > 0) return true;
            if (seat.bet() == 0 && !bjBet) {
                long bet = st.least() * BJ_BETS[random.nextInt(BJ_BETS.length)];
                bet = Math.min(st.most(), Math.min(bet, Math.max(st.least(), seat.tokens() / 15)));
                if (bet <= seat.tokens()) session.blackjackBet(id, bet);
                bjBet = true;
                bjWait = 1 + random.nextDouble() * 2;
            } else if (phase == Blackjack.Phase.BETTING && (realsReady(st) || b.left() < 12)) {
                session.blackjackDone(id, true);
                bjWait = 1.5;
            } else {
                bjWait = 0.5;
            }
            return true;
        }
        if (phase == Blackjack.Phase.INSURANCE && seat.in() && !seat.has(Protocol.BJS_ANSWERED)) {
            // (never insurance: the book says it costs more than it pays)
            if (!bjKey.equals("i" + st.round())) {
                bjKey = "i" + st.round();
                bjWait = 1 + random.nextDouble() * 2;
            }
            if ((bjWait -= dt) <= 0) {
                session.blackjackInsure(id, false);
                bjWait = 1e9;
            }
            return true;
        }
        int hi = st.actorHand();
        if (phase != Blackjack.Phase.PLAYING || st.actor() != seat.index() || hi < 0 || hi >= seat.hands().size()) {
            return true;
        }
        Protocol.BlackjackHand hand = seat.hands().get(hi);
        String key = st.round() + "|" + hi + "|" + hand.size() + "|" + seat.hands().size();
        if (!key.equals(bjKey)) {
            bjKey = key;
            bjWait = 1 + random.nextDouble() * 2;
        }
        if ((bjWait -= dt) > 0) return true;
        bjWait = 1e9;                         // (till the hand changes)
        session.blackjackMove(id, blackjackMove(st, seat, hand), hi, hand.size());
        return true;
    }

    /** The move a bot makes with {@code hand} ({@code Protocol.BJ_HIT}...): the book's, as far as its tokens go. */
    static int blackjackMove(Protocol.BlackjackState st, Protocol.BlackjackSeat seat, Protocol.BlackjackHand hand) {
        List<Integer> cards = new ArrayList<>();
        for (int c : hand.cards()) cards.add(c);
        boolean two = hand.size() == 2 && !hand.has(Protocol.BJH_SPLIT_ACES);
        boolean afford = seat.tokens() >= hand.bet();
        boolean canSplit = two && afford && seat.hands().size() < Protocol.BJ_MOST_HANDS
                && Blackjack.value(hand.card(0)) == Blackjack.value(hand.card(1));
        int[] d = st.dealer();
        int up = d.length > 0 && Cards.real(d[0]) ? d[0] : Cards.of(Cards.TEN, 0);
        return switch (Blackjack.advice(cards, up, two && afford, canSplit)) {
            case Blackjack.STAND -> Protocol.BJ_STAND;
            case Blackjack.DOUBLE -> Protocol.BJ_DOUBLE;
            case Blackjack.SPLIT -> Protocol.BJ_SPLIT;
            default -> Protocol.BJ_HIT;
        };
    }

    /** Whether every real player at blackjack table {@code st} is ready for the deal (and there is one). */
    private boolean realsReady(Protocol.BlackjackState st) {
        boolean any = false;
        for (Protocol.BlackjackSeat s : st.seats()) {
            if (s.has(Protocol.BJS_LEFT) || s.player() == session.myId()) continue;
            Session.Person p = session.person(s.player());
            if (p == null || BOTS.contains(p.name)) continue;
            if (!s.has(Protocol.BJS_DONE)) return false;
            any = true;
        }
        return any;
    }

    /**
     * The slot machines: off to a free one beside a machine a real player plays (the nearest in the same row),
     * then pulling its handle every few seconds - the machine's least a line, now and then twice it, mostly all
     * five lines - until the real players beside it have gone or its tokens run low. True while it is busy with
     * one (walking there or sitting).
     */
    private boolean slots(double dt, PlayerState me) {
        if (slotMachine == null) {
            if (cabinet != null || pokerTable != null || wheelTable != null || hockeyTable != null
                    || blackjackTable != null || claw != null || pinTable != null
                    || (nextSlot -= dt) > 0) return false;
            nextSlot = 1 + random.nextDouble() * 2;
            for (Session.Slot m : session.slots().values()) {
                Protocol.SlotState st = m.state();
                if (st.player() == 0 || st.gone() || !real(st.player()) || random.nextDouble() > 0.5) continue;
                World.Usable played = usable(st.id());
                World.Usable free = played == null ? null : freeBeside(played);
                if (free == null) continue;
                Session.Slot there = session.slot(free.id());
                long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
                if (there == null || tokens < there.state().least() * 30) continue;   // (too few to play a while)
                slotMachine = free;
                double[] to = slotApproach(world(), free);
                tx = to[0];
                tz = to[1];
                heading = 0;
                stuck = 0;
                lastDist = Double.MAX_VALUE;
                atSlot = false;
                walking = false;
                return true;
            }
            return false;
        }
        Session.Slot m = session.slot(slotMachine.id());
        if (!atSlot) {
            heading += dt;
            Protocol.SlotState st = m == null ? null : m.state();
            if (st == null || st.player() != 0 || !realBeside(slotMachine) || heading > 40) {
                slotMachine = null;            // (someone sat down there first, or the player has gone)
                return false;
            }
            if (walkTo(dt, me, 0.5)) {
                want.moveZ = 0;
                session.sitAtTable(slotMachine.id());
                atSlot = true;
                heading = 0;
                pullWait = 2 + random.nextDouble() * 2;
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        Protocol.SlotState st = m == null ? null : m.state();
        heading += dt;
        if (st == null || !st.playedBy(session.myId())) {
            if (heading > 3) {
                slotMachine = null;            // (never sat down - taken? - or stood up: out of tokens)
                atSlot = false;
                nextSlot = 4 + random.nextDouble() * 4;
            }
            return slotMachine != null;
        }
        heading = 0;
        yaw = me.seatYaw;
        boolean idle = st.phase() == Slots.Phase.IDLE.ordinal();
        if (idle && st.played() > 0 && slotSaid != st.spin() && st.won() >= st.lineBet() * 10) {
            slotSaid = st.spin();
            if (random.nextDouble() < 0.5) session.say(WINS[random.nextInt(WINS.length)]);
        }
        if (!idle) return true;
        if (!realBeside(slotMachine) || st.tokens() < st.least() * 5) {
            // (the real players have gone, or its tokens are low: up too)
            session.leaveTable(slotMachine.id());
            slotMachine = null;
            atSlot = false;
            wait = 1 + random.nextDouble() * 3;
            nextSlot = 3;
            return false;
        }
        if ((pullWait -= dt) > 0) return true;
        long lineBet = st.least() * (random.nextDouble() < 0.8 ? 1 : 2);
        int lines = random.nextDouble() < 0.65 ? Reels.LINES : 1 + random.nextInt(Reels.LINES);
        lines = (int) Math.max(1, Math.min(lines, st.tokens() / Math.max(1, lineBet)));
        session.slotSpin(slotMachine.id(), Math.min(lineBet, st.most()), lines);
        // (the reels turn about two seconds; a moment to see them, then again)
        pullWait = Reels.length(false) + 1.2 + random.nextDouble() * 3.5;
        return true;
    }

    /** Whether someone real (not one of the program's bots) plays a machine in {@code machine}'s row, beside it. */
    private boolean realBeside(World.Usable machine) {
        for (Session.Slot m : session.slots().values()) {
            Protocol.SlotState st = m.state();
            if (st.player() == 0 || st.gone() || !real(st.player())) continue;
            World.Usable u = usable(st.id());
            if (u != null && beside(u, machine)) return true;
        }
        return false;
    }

    /** The free machine nearest {@code played} in its row (beside it, facing as it does), or null. */
    private World.Usable freeBeside(World.Usable played) {
        World.Usable best = null;
        double bestD = Double.MAX_VALUE;
        for (Session.Slot m : session.slots().values()) {
            Protocol.SlotState st = m.state();
            if (st.player() != 0 || st.id().equals(played.id())) continue;
            World.Usable u = usable(st.id());
            if (u == null || !beside(u, played)) continue;
            double d = Math.hypot(u.x() - played.x(), u.z() - played.z());
            if (d < bestD) {
                bestD = d;
                best = u;
            }
        }
        return best;
    }

    /** Whether slot machines {@code a} and {@code b} stand in one row, a step or two apart, facing the same way. */
    static boolean beside(World.Usable a, World.Usable b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z()) < 1.4 && Math.cos(a.facing() - b.facing()) > 0.9;
    }

    /** Whether player {@code id} is a real player, not one of the program's bots (nor this one). */
    private boolean real(int id) {
        if (id == session.myId()) return false;
        Session.Person p = session.person(id);
        return p != null && !BOTS.contains(p.name);
    }

    /**
     * A bet a bot likes ({@code casino/Wheel}'s spot): mostly the even-money ones, then a dozen or a column, now
     * and then one number, or a split, street or corner.
     */
    static int pickBet(java.util.random.RandomGenerator random) {
        double r = random.nextDouble();
        if (r < 0.5) return Wheel.FIRST_OUTSIDE + 6 + random.nextInt(6);   // red, black, odd, even, 1-18, 19-36
        if (r < 0.72) return Wheel.FIRST_OUTSIDE + random.nextInt(6);       // a column or a dozen
        if (r < 0.9) return random.nextInt(Wheel.POCKETS);                   // one number (the zeros too)
        return Wheel.POCKETS + random.nextInt(Wheel.FIRST_OUTSIDE - Wheel.POCKETS);
    }

    /** Whether every real player at roulette table {@code st} is done betting (and there is one). */
    private boolean realsDone(Protocol.WheelState st) {
        boolean any = false;
        for (Protocol.WheelSeat s : st.seats()) {
            if (s.has(Protocol.WSEAT_LEFT) || s.player() == session.myId()) continue;
            Session.Person p = session.person(s.player());
            if (p == null || BOTS.contains(p.name)) continue;
            if (!s.has(Protocol.WSEAT_DONE)) return false;
            any = true;
        }
        return any;
    }

    /**
     * What a bot does on its turn: {action, amount} ({@code casino/Holdem}'s), by how good its two cards
     * are with the board so far ({@link #strength}) against what calling costs, now and then raising a
     * strong hand (or bluffing a weak one when it costs nothing to check).
     */
    static long[] move(Protocol.TableState st, Protocol.TableSeat seat, java.util.random.RandomGenerator random) {
        long toCall = Math.max(0, st.currentBet() - seat.bet());
        long most = seat.bet() + seat.tokens();
        boolean canRaise = seat.has(Protocol.SEAT_CAN_RAISE) && most > st.currentBet();
        double strength = strength(new int[]{seat.card0(), seat.card1()}, st.board());
        double odds = toCall == 0 ? 0 : toCall / (double) (st.pot() + toCall);
        // (bigger bets, relative to the blinds, make it raise less)
        double heat = Math.min(1, st.currentBet() / (double) Math.max(1, st.big() * 12));
        long pot = st.pot() + toCall;
        if (canRaise && (strength > 0.72 && random.nextDouble() < 0.65 - heat * 0.4
                || toCall == 0 && random.nextDouble() < 0.07)) {
            long to = st.currentBet() + Math.max(st.big(), pot / (random.nextBoolean() ? 2 : 1));
            to = Math.max(st.minRaiseTo(), Math.min(most, to));
            return new long[]{to >= most ? Holdem.ALL_IN : Holdem.RAISE, to};
        }
        if (toCall == 0) return new long[]{Holdem.CHECK, 0};
        if (strength >= odds + 0.08 || toCall <= st.big() && strength > 0.2 || random.nextDouble() < 0.05) {
            return new long[]{Holdem.CALL, 0};
        }
        return new long[]{Holdem.FOLD, 0};
    }

    /** How good two cards are with the board so far, roughly: 0 (nothing) to 1 (as good as it gets). */
    static double strength(int[] hole, int[] board) {
        if (!Cards.real(hole[0]) || !Cards.real(hole[1])) return 0;
        int a = Cards.rank(hole[0]), b = Cards.rank(hole[1]);
        if (board.length < 3) {
            // before the flop: high cards, a pair, suited, close together
            int hi = Math.max(a, b), lo = Math.min(a, b);
            double v = (hi + lo) / 24.0 * 0.55;
            if (a == b) v = 0.5 + a / 12.0 * 0.45;
            if (Cards.suit(hole[0]) == Cards.suit(hole[1])) v += 0.06;
            if (a != b && hi - lo <= 2) v += 0.04;
            return Math.min(1, v);
        }
        HandRank.Best best = HandRank.of(hole, board);
        int topBoard = 0;
        for (int c : board) topBoard = Math.max(topBoard, Cards.rank(c));
        return switch (best.kind()) {
            case HandRank.HIGH_CARD -> 0.08 + Math.max(a, b) / 12.0 * 0.12;
            case HandRank.PAIR -> {
                // (a pair the board makes on its own is little; the top pair, or one in hand, more)
                boolean own = a == b || inPair(best, a) || inPair(best, b);
                yield !own ? 0.15 : a == b && a > topBoard || pairRank(best) >= topBoard ? 0.62 : 0.42;
            }
            case HandRank.TWO_PAIR -> 0.72;
            case HandRank.THREE -> 0.8;
            case HandRank.STRAIGHT -> 0.86;
            case HandRank.FLUSH -> 0.9;
            default -> 0.97;
        };
    }

    private static boolean inPair(HandRank.Best best, int rank) {
        return pairRank(best) == rank;
    }

    /** The rank of the pair in a one-pair hand (its first two cards, as HandRank orders them: the pair first). */
    private static int pairRank(HandRank.Best best) {
        return (best.value() >> 16) & 15;
    }

    // ------------------------------------------------------------------ the air hockey table

    private static final String[] CHEERS = {"what a shot!", "ooh!", "unstoppable!", "nice one!", "so close", "defence!",
            "GOAL!"};
    private static final String[] RESULTS = {"gg!", "good game", "rematch?", "you're good at this"};
    /** The air hockey tables a bot in this program is on its way to play at (two never go for one end). */
    private static final Set<String> HOCKEY = ConcurrentHashMap.newKeySet();

    /**
     * The air hockey table: when a real player stands at one end with the other free, off to that end to play
     * them (a few tokens on each game, ready for each, playing its way) until they go; and while a game is on
     * there, now and then over to stand round the table and watch it, its eyes on the puck, cheering the goals.
     * True while it is busy there (on its way, playing or watching).
     */
    private boolean hockey(double dt, PlayerState me) {
        if (hockeyTable == null) {
            if (cabinet != null || pokerTable != null || wheelTable != null || slotMachine != null
                    || blackjackTable != null || claw != null || pinTable != null || (nextHockey -= dt) > 0) {
                return false;
            }
            nextHockey = 1.5 + random.nextDouble() * 2.5;
            for (Table t : Table.of(world())) {
                Session.RinkFrame f = session.rinkFrames(t.number()).peekLast();
                if (f == null) continue;
                Rink r = f.rink();
                int real = realAt(t);
                if (real >= 0 && !r.here(1 - real) && random.nextDouble() < 0.7 && HOCKEY.add(t.id())) {
                    goToHockey(t, true);
                    World.Seat end = t.ends()[1 - real];
                    tx = end.x();
                    tz = end.z();
                    return true;
                }
                Session.Cabinet c = session.cabinet(t.id());
                boolean on = c != null && (c.state().phase() == Match.Phase.PLAYING.ordinal()
                        || c.state().phase() == Match.Phase.COUNTDOWN.ordinal());
                if (on && r.here(0) && r.here(1) && random.nextDouble() < 0.3) {
                    double[] spot = watchSpot(t);
                    if (spot == null) continue;
                    goToHockey(t, false);
                    tx = spot[0];
                    tz = spot[1];
                    watchFor = 25 + random.nextDouble() * 35;
                    return true;
                }
            }
            return false;
        }
        Table t = hockeyTable;
        Session.RinkFrame f = session.rinkFrames(t.number()).peekLast();
        Rink r = f == null ? null : f.rink();
        Session.Cabinet c = session.cabinet(t.id());
        Match.Phase phase = c == null ? Match.Phase.GATHERING : Match.Phase.values()[Math.min(3, c.state().phase())];
        heading += dt;
        if (!hockeyThere) {
            // on its way: to the free end, or to a spot round the table
            int real = realAt(t);
            boolean still = r != null && (hockeyPlays ? real >= 0 && !r.here(1 - real) : r.here(0) && r.here(1));
            if (!still || heading > 40) return doneWithHockey(2);
            if (walkTo(dt, me, hockeyPlays ? 0.35 : 0.5) || heading > (hockeyPlays ? 14 : 18)) {
                want.moveZ = 0;
                hockeyThere = true;
                heading = 0;
                if (hockeyPlays) session.sitDown(t.id());
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        if (!hockeyPlays) {
            // watching: its eyes on the puck, a cheer for the goals; off once the game is done (or it is bored)
            if (r != null) {
                double px = t.worldX(r.puckU(), r.puckV()), pz = t.worldZ(r.puckU(), r.puckV());
                double look = Math.atan2(px - me.x, pz - me.z);
                yaw += Math.IEEEremainder(look - yaw, 2 * Math.PI) * Math.min(1, dt * 5);
                int goals = r.goals() & 0xFF;
                if (hockeyGoals >= 0 && goals != hockeyGoals && r.scoring()) {
                    if (random.nextDouble() < 0.6) want.emote = (random.nextDouble() < 0.8 ? Emote.CHEER : Emote.SURPRISE).id;
                    if (random.nextDouble() < 0.25) session.say(CHEERS[random.nextInt(CHEERS.length)]);
                }
                hockeyGoals = goals;
            }
            watchFor -= dt;
            boolean over = phase == Match.Phase.RESULTS || phase == Match.Phase.GATHERING && heading > 8;
            if (watchFor <= 0 || r == null || !(r.here(0) && r.here(1)) || over && heading > 4) {
                if (over && random.nextDouble() < 0.5) want.emote = Emote.CHEER.id;
                return doneWithHockey(3);
            }
            if (!over) heading = 0;
            return true;
        }
        // playing: at its end, the mallet its way, ready for each game; up once the real player has gone
        int end = HockeyView.endOf(t, me);
        if (!me.atTable || end < 0 || r == null || !r.here(end)) {
            if (heading > 3) return doneWithHockey(4);      // (never stood there - taken? - or sent off)
            return true;
        }
        heading = 0;
        HOCKEY.remove(t.id());
        yaw = me.seatYaw;
        if (tactics == null) tactics = new Tactics(random.nextLong(), 0.45 + random.nextDouble() * 0.4);
        double[] a = tactics.aim(r, end, dt);
        want.buttons |= PlayerInput.AIM;
        want.aimU = Rink.toMm(a[0]);
        want.aimV = Rink.toMm(a[1]);
        Protocol.Seat seat = c == null ? null : c.seat(session.myId());
        if (seat == null) return true;
        if (phase == Match.Phase.RESULTS && hockeyRound != c.state().round()) {
            hockeyRound = c.state().round();
            if (random.nextDouble() < 0.5) session.say(RESULTS[random.nextInt(RESULTS.length)]);
        }
        boolean real = realAt(t) >= 0;
        if (!real && phase != Match.Phase.PLAYING) {
            session.getUp();
            return doneWithHockey(3);
        }
        if (!seat.ready() && (phase == Match.Phase.GATHERING || phase == Match.Phase.RESULTS)) {
            if (hockeyReady < 0) hockeyReady = 1.2 + random.nextDouble() * 2.5;
            if ((hockeyReady -= dt) <= 0) {
                hockeyReady = -1;
                long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
                session.wager(Math.min(tokens, WAGERS[random.nextInt(WAGERS.length)]));
                session.ready(true);
            }
        }
        return true;
    }

    private static final String[] CLAW_WINS = {"got one!", "YES", "the claw likes me", "one for the shelf",
            "first try (not really)"};
    private static final String[] CLAW_CHEERS = {"nice!", "you got it!", "no way", "teach me", "lucky claw"};
    private static final String[] CLAW_SLIPS = {"so close", "rigged!", "it slipped!!", "noooo", "the claw is weak"};
    /** The claw machines a bot is heading to, to play (one bot to a machine). */
    private static final Set<String> CLAWS = ConcurrentHashMap.newKeySet();
    /** How many bots watch each claw machine. */
    private static final java.util.Map<String, Integer> CLAW_WATCHERS = new ConcurrentHashMap<>();

    /**
     * The claw machines: off to watch one a real player is playing (a cheer for a win, a groan for a slip), or -
     * now and then, with nobody real near it - to have a go or three at one itself. True while it is busy with one
     * (walking there, playing or watching).
     */
    private boolean crane(double dt, PlayerState me) {
        if (claw == null) {
            if (cabinet != null || pokerTable != null || wheelTable != null || slotMachine != null
                    || hockeyTable != null || blackjackTable != null || pinTable != null || (nextClaw -= dt) > 0) {
                return false;
            }
            nextClaw = 4 + random.nextDouble() * 6;
            long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
            for (Machine m : Machine.of(world())) {
                Session.CraneFrame f = session.craneFrames(m.number()).peekLast();
                if (f == null) continue;
                Crane c = f.crane();
                int who = c.player();
                if (who != 0 && real(who) && random.nextDouble() < 0.4
                        && CLAW_WATCHERS.getOrDefault(m.id(), 0) < 2) {
                    double[] spot = clawSpot(m);
                    if (spot == null) continue;
                    goToClaw(m, false);
                    CLAW_WATCHERS.merge(m.id(), 1, Integer::sum);
                    tx = spot[0];
                    tz = spot[1];
                    clawWatch = 25 + random.nextDouble() * 30;
                    return true;
                }
                if (who == 0 && !realNear(m, 4) && tokens >= 3L * Crane.PRICE && random.nextDouble() < 0.1
                        && CLAWS.add(m.id())) {
                    goToClaw(m, true);
                    double[] to = craneApproach(world(), m.id());
                    tx = to[0];
                    tz = to[1];
                    clawPlaysLeft = 1 + random.nextInt(3);
                    return true;
                }
            }
            return false;
        }
        Machine m = claw;
        Session.CraneFrame f = session.craneFrames(m.number()).peekLast();
        Crane host = f == null ? null : f.crane();
        heading += dt;
        int who = host == null ? 0 : host.player();
        if (!clawThere) {
            // on its way: to the controls (still free), or to a spot beside the player
            boolean still = host != null && (clawPlays ? who == 0 || who == session.myId() : who != 0 && real(who));
            if (!still || heading > 40) return doneWithClaw(2);
            if (walkTo(dt, me, clawPlays ? 0.4 : 0.5) || heading > 16) {
                want.moveZ = 0;
                clawThere = true;
                heading = 0;
                if (clawPlays) session.sitDown(m.id());
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        boolean won = host != null && clawWins >= 0 && host.wins() != clawWins;
        boolean slipped = host != null && clawSlips >= 0 && host.slips() != clawSlips;
        if (host != null) {
            clawWins = host.wins();
            clawSlips = host.slips();
        }
        if (!clawPlays) {
            // watching: its eyes on the claw, a cheer for a win, a groan for a slip; off once the player is done
            if (host != null) {
                double cx = m.worldX(host.clawU(), host.clawW()), cz = m.worldZ(host.clawU(), host.clawW());
                yaw += Math.IEEEremainder(Math.atan2(cx - me.x, cz - me.z) - yaw, 2 * Math.PI) * Math.min(1, dt * 4);
                if (won && random.nextDouble() < 0.7) want.emote = (random.nextDouble() < 0.8 ? Emote.CHEER : Emote.SURPRISE).id;
                if (won && random.nextDouble() < 0.3) session.say(CLAW_CHEERS[random.nextInt(CLAW_CHEERS.length)]);
                if (slipped && random.nextDouble() < 0.45) want.emote = (random.nextBoolean() ? Emote.SAD : Emote.SURPRISE).id;
                if (slipped && random.nextDouble() < 0.15) session.say(CLAW_SLIPS[random.nextInt(CLAW_SLIPS.length)]);
            }
            clawWatch -= dt;
            boolean playing = who != 0 && real(who);
            if (clawWatch <= 0 || !playing && heading > 5) return doneWithClaw(3);
            if (playing) heading = 0;
            return true;
        }
        // playing: at the controls, a play at a time, the claw steered over a plush that lies clear
        if (!m.standing(me) || who != session.myId()) {
            if (heading > 3) return doneWithClaw(4);       // (never stood there - taken? - or sent off)
            return true;
        }
        heading = 0;
        yaw = me.seatYaw;
        if (clawAim == null) clawAim = new Aim(random.nextLong(), 0.015 + random.nextDouble() * 0.025);
        clawSeen.copyFrom(host);
        Predictor pr = session.predictor();
        if (pr != null) {
            int next = pr.nextSeq();
            for (int seq = Math.max(f.ack() + 1, next - 90); seq - next < 0; seq++) {
                PlayerInput in = pr.input(seq);
                if (in != null) clawSeen.replay(in.moveX, in.moveZ, in.has(Crane.DROP_BUTTON));
            }
        }
        if (won && host.lastWinner() == session.myId()) {
            want.emote = Emote.CHEER.id;
            if (random.nextDouble() < 0.5) session.say(CLAW_WINS[random.nextInt(CLAW_WINS.length)]);
        } else if (slipped && random.nextDouble() < 0.3) {
            want.emote = Emote.SAD.id;
        }
        if (clawSeen.phase() == Crane.Phase.AIM) {
            double[] a = clawAim.steer(clawSeen);
            want.moveX = (float) a[0];
            want.moveZ = (float) a[1];
            if (a[2] > 0) want.buttons |= Crane.DROP_BUTTON;
            return true;
        }
        if (clawSeen.phase() != Crane.Phase.IDLE || host.busy()) return true;
        // between plays, a moment after the last (and after asking for one, while the host starts it - stepping
        // back then would drop the claw where it is, over the chute): another, or off (done, short of tokens,
        // or a real player has come up wanting a go)
        if ((clawWait -= dt) > 0) return true;
        long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
        if (clawPlaysLeft <= 0 || tokens < Crane.PRICE || realNear(m, 3)) {
            session.getUp();
            return doneWithClaw(3);
        }
        session.cranePlay(m.id());
        clawPlaysLeft--;
        clawWait = 2.5 + random.nextDouble() * 2.5;
        return true;
    }

    private void goToClaw(Machine m, boolean plays) {
        claw = m;
        clawPlays = plays;
        clawThere = false;
        clawAim = null;
        clawWins = -1;
        clawSlips = -1;
        clawWait = 0.8 + random.nextDouble();
        heading = 0;
        stuck = 0;
        lastDist = Double.MAX_VALUE;
        walking = false;
    }

    /** Off from the claw machine (to wander, after {@code wait} seconds or so); false: not busy there now. */
    private boolean doneWithClaw(double wait) {
        if (claw != null) {
            if (clawPlays) CLAWS.remove(claw.id());
            else CLAW_WATCHERS.computeIfPresent(claw.id(), (k, n) -> n <= 1 ? null : n - 1);
        }
        claw = null;
        clawThere = false;
        clawAim = null;
        nextClaw = 10 + random.nextDouble() * 15;
        this.wait = wait + random.nextDouble() * 2;
        return false;
    }

    /** Whether a real player (not one of the program's bots) stands within {@code r} metres of {@code m}'s controls. */
    private boolean realNear(Machine m, double r) {
        return realNear(m.stand(), r);
    }

    /** Whether a real player (not one of the program's bots) stands within {@code r} metres of {@code at}. */
    private boolean realNear(World.Seat at, double r) {
        for (java.util.Map.Entry<Integer, PlayerState> e : session.others().entrySet()) {
            if (!real(e.getKey())) continue;
            PlayerState st = e.getValue();
            if (Math.hypot(st.x - at.x(), st.z - at.z()) < r) return true;
        }
        return false;
    }

    /**
     * A spot to watch claw machine {@code m} from: beside its player, a step to one side of the controls and a
     * little back, clear of anything there; null when there is none.
     */
    private double[] clawSpot(Machine m) {
        World w = world();
        for (int tries = 0; tries < 12; tries++) {
            double side = random.nextBoolean() ? 1 : -1;
            double u = side * (0.95 + random.nextDouble() * 0.4), wv = -0.75 - random.nextDouble() * 0.7;
            double x = m.worldX(u, wv), z = m.worldZ(u, wv);
            if (clear(w, x, z)) return new double[]{x, z};
        }
        return null;
    }

    /** Where to walk to, to play claw machine {@code id}: just behind where its player stands. */
    static double[] craneApproach(World w, String id) {
        Machine m = Machine.find(Machine.of(w), id);
        if (m == null) return new double[]{0, 0};
        return new double[]{m.stand().x() - m.fx() * 0.25, m.stand().z() - m.fz() * 0.25};
    }

    private static final String[] PIN_CHEERS = {"jackpot!!", "nice shot", "MULTIBALL", "go go go", "teach me",
            "that's going on the board"};
    private static final String[] PIN_GROANS = {"right down the middle", "nooo", "outlane...", "so close", "tilt!? oof"};
    private static final String[] PIN_OWN = {"JACKPOT", "multiball!", "watch this", "come on, ball", "high score incoming"};
    /** The pinball tables a bot is heading to, to play (one bot to a table). */
    private static final Set<String> PINBALLS = ConcurrentHashMap.newKeySet();
    /** How many bots watch each pinball table. */
    private static final java.util.Map<String, Integer> PINBALL_WATCHERS = new ConcurrentHashMap<>();

    /**
     * The pinball tables: off to watch one a real player is playing (over their shoulder: a cheer for a jackpot or
     * multiball, a groan for a ball gone down), or - now and then, with nobody real near it - to play a game or two at
     * one itself. True while it is busy with one (walking there, playing or watching).
     */
    private boolean pinball(double dt, PlayerState me) {
        if (pinTable == null) {
            if (cabinet != null || pokerTable != null || wheelTable != null || slotMachine != null
                    || hockeyTable != null || blackjackTable != null || claw != null || (nextPinball -= dt) > 0) {
                return false;
            }
            nextPinball = 4 + random.nextDouble() * 6;
            long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
            for (PinballTable t : PinballTable.of(world())) {
                Session.PinballFrame f = session.pinballFrames(t.number()).peekLast();
                if (f == null) continue;
                Pinball p = f.pinball();
                int who = p.player();
                if (who != 0 && real(who) && p.busy() && random.nextDouble() < 0.4
                        && PINBALL_WATCHERS.getOrDefault(t.id(), 0) < 2) {
                    double[] spot = pinballSpot(t);
                    if (spot == null) continue;
                    goToPinball(t, false);
                    PINBALL_WATCHERS.merge(t.id(), 1, Integer::sum);
                    tx = spot[0];
                    tz = spot[1];
                    pinWatch = 30 + random.nextDouble() * 40;
                    return true;
                }
                if (who == 0 && !realNear(t.stand(), 4) && tokens >= 3L * Pinball.PRICE && random.nextDouble() < 0.08
                        && PINBALLS.add(t.id())) {
                    goToPinball(t, true);
                    double[] to = pinballApproach(world(), t.id());
                    tx = to[0];
                    tz = to[1];
                    pinGamesLeft = 1 + random.nextInt(2);
                    return true;
                }
            }
            return false;
        }
        PinballTable t = pinTable;
        Session.PinballFrame f = session.pinballFrames(t.number()).peekLast();
        Pinball host = f == null ? null : f.pinball();
        heading += dt;
        int who = host == null ? 0 : host.player();
        if (!pinThere) {
            // on its way: to the table's front (still free), or to a spot behind the player
            boolean still = host != null && (pinPlays ? who == 0 || who == session.myId() : who != 0 && real(who));
            if (!still || heading > 40) return doneWithPinball(2);
            if (walkTo(dt, me, pinPlays ? 0.4 : 0.5) || heading > 16) {
                want.moveZ = 0;
                pinThere = true;
                heading = 0;
                if (pinPlays) session.sitDown(t.id());
            }
            return true;
        }
        want.moveX = 0;
        want.moveZ = 0;
        // what has gone on at the table since it last looked: the big moments, the balls gone down
        int good = 0, bad = 0;
        if (host != null) {
            int n = pinEvents < 0 ? 0 : Math.min(4, (host.events() - pinEvents) & 0xFFFF);
            for (int k = 0; k < n; k++) {
                int ev = host.lastEvent(k);
                if (ev == Pinball.EV_JACKPOT || ev == Pinball.EV_MULTIBALL || ev == Pinball.EV_EXTRA) good++;
                if (ev == Pinball.EV_BALL_OVER || ev == Pinball.EV_TILT) bad++;
            }
            pinEvents = host.events();
        }
        if (!pinPlays) {
            // watching: its eyes on the playfield, a cheer for a big moment, a groan for a ball gone; off once the
            // player is done
            double cx = t.worldX(0, 0.45, 0), cz = t.worldZ(0, 0.45, 0);
            yaw += Math.IEEEremainder(Math.atan2(cx - me.x, cz - me.z) - yaw, 2 * Math.PI) * Math.min(1, dt * 4);
            if (good > 0 && random.nextDouble() < 0.7) want.emote = (random.nextDouble() < 0.8 ? Emote.CHEER : Emote.SURPRISE).id;
            if (good > 0 && random.nextDouble() < 0.3) session.say(PIN_CHEERS[random.nextInt(PIN_CHEERS.length)]);
            if (bad > 0 && random.nextDouble() < 0.35) want.emote = (random.nextBoolean() ? Emote.SAD : Emote.SURPRISE).id;
            if (bad > 0 && random.nextDouble() < 0.12) session.say(PIN_GROANS[random.nextInt(PIN_GROANS.length)]);
            pinWatch -= dt;
            boolean playing = host != null && who != 0 && real(who) && host.phase() != Pinball.Phase.IDLE;
            if (pinWatch <= 0 || !playing && heading > 6) return doneWithPinball(3);
            if (playing) heading = 0;
            return true;
        }
        // playing: at the front, a game at a time, the flippers worked as Autoplay works them
        if (host == null || !t.standing(me) || who != session.myId()) {
            if (heading > 3) return doneWithPinball(4);       // (never stood there - taken? - or sent off)
            return true;
        }
        heading = 0;
        yaw = me.seatYaw;
        if (pinHands == null) {
            pinHands = new Autoplay(random.nextLong(), 0.12 + random.nextDouble() * 0.2, 0.05 + random.nextDouble() * 0.15);
        }
        pinSeen.copyFrom(host);
        Predictor pr = session.predictor();
        if (pr != null) {
            int next = pr.nextSeq();
            for (int seq = Math.max(f.ack() + 1, next - 90); seq - next < 0; seq++) {
                PlayerInput in = pr.input(seq);
                if (in != null) pinSeen.replay(in.buttons, in.moveX, in.moveZ);
            }
        }
        if (good > 0 && random.nextDouble() < 0.6) {
            want.emote = Emote.CHEER.id;
            if (random.nextDouble() < 0.4) session.say(PIN_OWN[random.nextInt(PIN_OWN.length)]);
        } else if (bad > 0 && random.nextDouble() < 0.2) {
            want.emote = Emote.SAD.id;
        }
        if (pinSeen.busy()) {
            want.buttons = pinHands.buttons(pinSeen);
            return true;
        }
        // between games (and a moment after asking for one, while the host starts it): another, or off (done, short
        // of tokens, or a real player has come up wanting a go)
        if ((pinWait -= dt) > 0) return true;
        long tokens = session.wallet() == null ? 0 : session.wallet().tokens();
        if (pinGamesLeft <= 0 || tokens < Pinball.PRICE || realNear(t.stand(), 3)) {
            session.getUp();
            return doneWithPinball(3);
        }
        session.pinballPlay(t.id());
        pinGamesLeft--;
        pinWait = 3 + random.nextDouble() * 3;
        return true;
    }

    private void goToPinball(PinballTable t, boolean plays) {
        pinTable = t;
        pinPlays = plays;
        pinThere = false;
        pinHands = null;
        pinEvents = -1;
        pinWait = 1 + random.nextDouble();
        heading = 0;
        stuck = 0;
        lastDist = Double.MAX_VALUE;
        walking = false;
    }

    /** Off from the pinball table (to wander, after {@code wait} seconds or so); false: not busy there now. */
    private boolean doneWithPinball(double wait) {
        if (pinTable != null) {
            if (pinPlays) PINBALLS.remove(pinTable.id());
            else PINBALL_WATCHERS.computeIfPresent(pinTable.id(), (k, n) -> n <= 1 ? null : n - 1);
        }
        pinTable = null;
        pinThere = false;
        pinHands = null;
        nextPinball = 15 + random.nextDouble() * 20;
        this.wait = wait + random.nextDouble() * 2;
        return false;
    }

    /**
     * A spot to watch pinball table {@code t} from: behind its player, over a shoulder (a step back from where they
     * stand, a little to one side), clear of anything there; null when there is none.
     */
    private double[] pinballSpot(PinballTable t) {
        World w = world();
        double back = t.ahead(t.stand().x(), t.stand().z());
        for (int tries = 0; tries < 12; tries++) {
            double side = random.nextBoolean() ? 1 : -1;
            double u = side * (0.3 + random.nextDouble() * 0.3), a = back - 0.6 - random.nextDouble() * 0.4;
            double x = t.x() - t.fz() * u + t.fx() * a, z = t.z() + t.fx() * u + t.fz() * a;
            if (clear(w, x, z)) return new double[]{x, z};
        }
        return null;
    }

    /** Where to walk to, to play pinball table {@code id}: just behind where its player stands. */
    static double[] pinballApproach(World w, String id) {
        PinballTable t = PinballTable.find(PinballTable.of(w), id);
        if (t == null) return new double[]{0, 0};
        return new double[]{t.stand().x() - t.fx() * 0.25, t.stand().z() - t.fz() * 0.25};
    }

    private void goToHockey(Table t, boolean plays) {
        hockeyTable = t;
        hockeyPlays = plays;
        hockeyThere = false;
        hockeyGoals = -1;
        hockeyReady = -1;
        heading = 0;
        stuck = 0;
        lastDist = Double.MAX_VALUE;
        walking = false;
    }

    /** Off from the air hockey table (to wander, after {@code wait} seconds or so); false: not busy there now. */
    private boolean doneWithHockey(double wait) {
        if (hockeyTable != null) HOCKEY.remove(hockeyTable.id());
        hockeyTable = null;
        hockeyThere = false;
        tactics = null;
        nextHockey = 6 + random.nextDouble() * 6;
        this.wait = wait + random.nextDouble() * 2;
        return false;
    }

    /** The end of {@code t} a real player (not one of the program's bots) stands at, or -1. */
    private int realAt(Table t) {
        for (int e = 0; e < 2; e++) {
            int id = HockeyView.playerAt(session, t, e);
            if (id == 0 || id == session.myId()) continue;
            Session.Person p = session.person(id);
            if (p != null && !BOTS.contains(p.name)) return e;
        }
        return -1;
    }

    /**
     * A spot to watch {@code t} from: along one of its long sides, a step back from its edge, clear of anything
     * there (and of where the players stand); null when there is none.
     */
    private double[] watchSpot(Table t) {
        World w = world();
        for (int tries = 0; tries < 12; tries++) {
            double u = (random.nextDouble() * 2 - 1) * (Rink.L - 0.1);
            double side = random.nextBoolean() ? 1 : -1;
            double v = side * (Rink.W + 0.06 + 0.7 + random.nextDouble() * 0.5);
            double x = t.worldX(u, v), z = t.worldZ(u, v);
            if (clear(w, x, z)) return new double[]{x, z};
        }
        return null;
    }

    /** Whether a player can stand at (x, z): in a room, nothing solid there. */
    private static boolean clear(World w, double x, double z) {
        if (w.roomAt(x, z) < 0) return false;
        for (World.Box b : w.near(x, z, Move.RADIUS + 0.1)) {
            if (b.maxY() <= 0.3) continue;
            double cx = Math.max(b.minX(), Math.min(x, b.maxX())), cz = Math.max(b.minZ(), Math.min(z, b.maxZ()));
            if (Math.hypot(x - cx, z - cz) < Move.RADIUS + 0.1) return false;
        }
        return true;
    }

    /**
     * Where to walk to, to play at air hockey table {@code id}: the spot at its free end nearer (x, z) (or the
     * nearer end, when neither is free), as {@code s} has the table.
     */
    static double[] hockeyApproach(Session s, String id, double x, double z) {
        Table t = Table.find(Table.of(s.world()), id);
        if (t == null) return new double[]{x, z};
        Session.RinkFrame f = s.rinkFrames(t.number()).peekLast();
        int near = t.nearer(x, z), end = near;
        if (f != null && f.rink().here(near) && !f.rink().here(1 - near)) end = 1 - near;
        World.Seat at = t.ends()[end];
        return new double[]{at.x(), at.z()};
    }

    /**
     * Where to walk to, to sit down at table {@code table}: just behind its free chair nearest (x, z)
     * (the table and its chairs are one solid block), or its middle when it has no chairs.
     */
    static double[] chairApproach(World w, Protocol.TableState st, World.Usable table, double x, double z) {
        return approach(w, table, x, z, i -> {
            Protocol.TableSeat taken = st == null ? null : st.seat(i);
            return taken != null && !taken.has(Protocol.SEAT_LEFT);
        });
    }

    /**
     * Where to walk to, to sit down at roulette table {@code table}: just behind its free stool nearest (x, z)
     * (a stool whose player got up while their bets ride the spin is not free till it ends).
     */
    static double[] stoolApproach(World w, Protocol.WheelState st, World.Usable table, double x, double z) {
        return approach(w, table, x, z, i -> st != null && st.seat(i) != null);
    }

    /**
     * Where to walk to, to sit down at blackjack table {@code table}: just behind its free stool nearest (x, z) (a
     * stool whose player got up while their hands ride the round is not free till it ends).
     */
    static double[] blackjackApproach(World w, Protocol.BlackjackState st, World.Usable table, double x, double z) {
        return approach(w, table, x, z, i -> st != null && st.seat(i) != null);
    }

    /**
     * Where to walk to, to sit down at slot machine {@code machine}: just behind its stool (in front of the machine,
     * a stool's length further out).
     */
    static double[] slotApproach(World w, World.Usable machine) {
        for (World.Seat c : w.seats(machine.id())) {
            return new double[]{c.x() - Math.sin(c.yaw()) * 0.75, c.z() - Math.cos(c.yaw()) * 0.75};
        }
        return new double[]{machine.x(), machine.z()};
    }

    private static double[] approach(World w, World.Usable table, double x, double z, IntPredicate taken) {
        double[] best = {table.x(), table.z()};
        double bestD = Double.MAX_VALUE;
        for (World.Seat c : w.seats(table.id())) {
            if (taken.test(c.index())) continue;
            double ax = c.x() - Math.sin(c.yaw()) * 0.75, az = c.z() - Math.cos(c.yaw()) * 0.75;
            double d = Math.hypot(ax - x, az - z);
            if (d < bestD) {
                bestD = d;
                best = new double[]{ax, az};
            }
        }
        return best;
    }

    private static int taken(Protocol.TableState st) {
        int n = 0;
        for (Protocol.TableSeat s : st.seats()) if (!s.has(Protocol.SEAT_LEFT)) n++;
        return n;
    }

    /** Whether anyone at table {@code st} is a real player, not one of the program's bots. */
    private boolean someoneReal(Protocol.TableState st) {
        for (Protocol.TableSeat s : st.seats()) {
            if (s.has(Protocol.SEAT_LEFT) || s.player() == session.myId()) continue;
            Session.Person p = session.person(s.player());
            if (p != null && !BOTS.contains(p.name)) return true;
        }
        return false;
    }

    private static int taken(Protocol.BlackjackState st) {
        int n = 0;
        for (Protocol.BlackjackSeat s : st.seats()) if (!s.has(Protocol.BJS_LEFT)) n++;
        return n;
    }

    /** Whether anyone at blackjack table {@code st} is a real player, not one of the program's bots. */
    private boolean someoneReal(Protocol.BlackjackState st) {
        for (Protocol.BlackjackSeat s : st.seats()) {
            if (s.has(Protocol.BJS_LEFT) || s.player() == session.myId()) continue;
            Session.Person p = session.person(s.player());
            if (p != null && !BOTS.contains(p.name)) return true;
        }
        return false;
    }

    /** Whether anyone at roulette table {@code st} is a real player, not one of the program's bots. */
    private boolean someoneReal(Protocol.WheelState st) {
        for (Protocol.WheelSeat s : st.seats()) {
            if (s.has(Protocol.WSEAT_LEFT) || s.player() == session.myId()) continue;
            Session.Person p = session.person(s.player());
            if (p != null && !BOTS.contains(p.name)) return true;
        }
        return false;
    }

    /** Whether anyone at {@code c} is a real player, not one of the program's bots. */
    private boolean someoneReal(Session.Cabinet c) {
        for (Protocol.Seat s : c.state().seats()) {
            Session.Person p = session.person(s.id());
            if (p != null && !BOTS.contains(p.name) && s.id() != session.myId()) return true;
        }
        return false;
    }

    private World.Usable usable(String id) {
        World w = session.world() != null ? session.world() : world;
        for (World.Usable u : w.usables()) if (u.id().equals(id)) return u;
        return null;
    }

    /** Its way into the lobby (null until it starts to join). */
    Session session() {
        return session;
    }

    /** The name it signed in as (another, when a real player has its own). */
    String name() {
        return name;
    }

    @Override
    public void close() {
        // (what it was heading for let go, so that another bot - in this lobby or the next one - may go for it)
        if (claw != null) doneWithClaw(0);
        if (hockeyTable != null) doneWithHockey(0);
        if (pinTable != null) doneWithPinball(0);
        if (session != null) session.close();
        BOTS.remove(name);
    }
}
