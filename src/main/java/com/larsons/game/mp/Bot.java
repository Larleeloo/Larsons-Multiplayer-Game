package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Unlockables;

import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * A player the program runs, for trying a lobby out alone ({@code
 * --bots=N}): it signs in like anyone (to an account of its own on the host,
 * with a PIN only the host's vault can make: {@code Vault.botPin}), in a look
 * picked at random, and wanders the arcade - walking to a spot, standing a
 * while, now and then waving, dancing, hopping or saying something, and now
 * and then going through the doorway to wander the casino a while. When a
 * real player sits down at a cabinet, bots wander over and join the game,
 * each wagering a few tokens, so the wagers can be tried without friends.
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
    private int tries;
    private final int port;
    private final Appearance look;
    private final UnaryOperator<String> pinFor;
    private Session session;
    private double delay;
    private final World world;
    private final Random random;
    private final PlayerInput want = new PlayerInput();
    private double tx, tz, wait, stuck, lastDist, yaw, hello;
    /** The leg of the way it is on ({@link #waypoint}). */
    private int leg;
    private boolean walking, started;
    /** A cabinet it is heading for (or sits at), and how long it has been heading there. */
    private World.Usable cabinet;
    private boolean seated;
    private double heading, nextLook;
    /** Whether the host's override is on for it ({@code --open=override}: everything it asks to wear shown). */
    boolean overridden;

    /**
     * Player number {@code n}, joining {@code host}:{@code port} once {@code
     * delay} seconds have gone by, signing in with the PIN {@code pinFor}
     * gives for its name.
     */
    Bot(String host, int port, int n, World world, double delay, UnaryOperator<String> pinFor) {
        this.host = host;
        this.port = port;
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
        if (me != null) think(dt, me);
        session.update(dt, want);
    }

    private void think(double dt, PlayerState me) {
        if (!started) {
            yaw = session.spawnYaw();
            started = true;
        }
        if (hello > 0 && (hello -= dt) <= 0) session.say(HELLOS[random.nextInt(HELLOS.length)]);
        want.buttons = 0;
        if (cabinets(dt, me)) {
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

    /** One step towards (tx, tz) (through the doorway, when it is in the other room); true once there (or stuck). */
    private boolean walkTo(double dt, PlayerState me, double near) {
        double[] way = waypoint(world(), me.x, me.z, tx, tz);
        int now = (int) way[2];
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
        return leg == 0 && d < near || stuck > 1.5;
    }

    /**
     * The cabinets: off to one a real player sits at, then sitting there,
     * wagering and ready for each round, until the real players have gone.
     * True while it is busy with one (walking there or sitting).
     */
    private boolean cabinets(double dt, PlayerState me) {
        if (cabinet == null) {
            if ((nextLook -= dt) > 0) return false;
            nextLook = 1 + random.nextDouble() * 2;
            for (Session.Cabinet c : session.cabinets().values()) {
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
        if (session != null) session.close();
        BOTS.remove(name);
    }
}
