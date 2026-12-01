package com.larsons.game.net;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;

import java.io.IOException;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.security.SecureRandom;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/**
 * The host: the one copy of the lobby that decides where everyone is.
 *
 * <p>Players connect over TCP on {@link Config#port} and, once welcomed, say
 * hello over UDP on the same port number; everything that must arrive (joining,
 * chat, a change of clothes) stays on TCP, while inputs and snapshots go by UDP
 * when it gets through and by TCP when it does not ({@link Protocol}).
 *
 * <p><b>One thread decides.</b> The connections' own threads only read and
 * write bytes; what they read goes into a queue, and the tick thread takes it
 * from there 60 times a second: it plays each player's inputs through
 * {@link Move} in the order they were made (never more than one a tick on
 * average, so a player cannot move faster by sending faster), then sends every
 * player a snapshot of everyone. Nothing about the lobby is touched by two
 * threads, so nothing needs a lock; the host's screen reads {@link #players}
 * and {@link #log}, which are copies made for it.
 */
public final class Server implements AutoCloseable {

    /** How the host runs its lobby. */
    public record Config(int port, String name, String motd, int maxPlayers, int snapshotRate) {
        public Config {
            if (!Protocol.validPort(port)) {
                throw new IllegalArgumentException("The port must be a number from " + Protocol.MIN_PORT + " to "
                        + Protocol.MAX_PORT + ".");
            }
            name = name == null || name.isBlank() ? "Arcade Lobby" : Protocol.cleanChat(name);
            if (name.length() > Protocol.MAX_NAME + 12) name = name.substring(0, Protocol.MAX_NAME + 12);
            motd = motd == null ? "" : Protocol.cleanChat(motd);
            maxPlayers = Math.max(1, Math.min(Protocol.MAX_PLAYERS, maxPlayers));
            snapshotRate = snapshotRate >= 60 ? 60 : snapshotRate >= 30 ? 30 : 20;
        }

        public static Config defaults(int port) {
            return new Config(port, "Arcade Lobby", "", Protocol.MAX_PLAYERS, 60);
        }
    }

    /** One player as the host's screen lists them. */
    public record PlayerInfo(int id, String name, String address, int pingMs, boolean udp, double seconds,
                             long bytesIn, long bytesOut) {}

    // ------------------------------------------------------------------ events for the tick thread

    private sealed interface Event permits Opened, Message, Closed, Datagram, Command {}

    private record Opened(Link link) implements Event {}

    private record Message(Link link, int type, byte[] body) implements Event {}

    private record Closed(Link link, String why) implements Event {}

    private record Datagram(InetSocketAddress from, byte[] data) implements Event {}

    private record Command(Runnable run) implements Event {}

    /** A connection that has not said hello yet. */
    private static final class Guest {
        final long since = System.nanoTime();
    }

    /** Someone in the lobby. */
    private static final class Player {
        final int id;
        final Link link;
        final String name;
        final int token;
        final long joined = System.nanoTime();
        final PlayerState state = new PlayerState();
        final ArrayDeque<PlayerInput> pending = new ArrayDeque<>();
        Appearance look;
        boolean lookChanged;
        long lookSent;
        /** The newest input received, and the last played (what snapshots acknowledge). */
        int newest = Integer.MIN_VALUE, played = -1;
        PlayerInput last = new PlayerInput();
        /** Inputs that may be played (one more each tick, a few saved up at most). */
        int budget = BUDGET;
        int idle;
        /** Where its UDP packets come from, once it has said hello there; whether it gets ours. */
        InetSocketAddress udp;
        boolean udpOk;
        int pingMs;
        /** Chat lines that may be sent now (one more every couple of seconds). */
        double chatAllowance = 4;
        long lastBytesIn;

        Player(int id, Link link, String name, int token, Appearance look) {
            this.id = id;
            this.link = link;
            this.name = name;
            this.token = token;
            this.look = look;
        }
    }

    /** Inputs a player may have saved up, beyond the one each tick brings. */
    static final int BUDGET = 6;
    /** Inputs kept waiting at most; more means the player's clock runs fast, and the oldest go. */
    static final int MAX_PENDING = 24;
    /** Ticks without any input before the host stands the player still itself (a frozen game). */
    static final int IDLE_TICKS = 30;
    /** Seconds a connection may stay silent, and a newcomer may take to say hello. */
    static final double TIMEOUT = 20, HELLO_TIMEOUT = 10;
    /** Bytes a second a player may send before it is taken for a flood. */
    static final long FLOOD = 1 << 20;
    /** Connections at once, players and newcomers, and newcomers from one address. */
    static final int MAX_CONNECTIONS = Protocol.MAX_PLAYERS + 16, MAX_GUESTS_PER_ADDRESS = 4;

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Config config;
    private final World world;
    private final byte[] worldFrame;
    private final ServerSocket tcp;
    private final DatagramSocket udp;
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();
    private final SecureRandom random = new SecureRandom();
    private final Link.Listener linkListener = new Link.Listener() {
        @Override
        public void message(Link link, int type, byte[] body) {
            events.add(new Message(link, type, body));
        }

        @Override
        public void closed(Link link, String why) {
            events.add(new Closed(link, why));
        }
    };

    // the tick thread's own
    private final Map<Link, Guest> guests = new HashMap<>();
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    private int tick;
    private int arrivals;
    private boolean stopping;

    // for the host's screen
    private volatile List<PlayerInfo> roster = List.of();
    private final Deque<String> log = new ArrayDeque<>();
    private volatile boolean running = true;
    private volatile double tickMs, worstTickMs;
    private final AtomicLong udpIn = new AtomicLong(), udpOut = new AtomicLong();
    private final long started = System.nanoTime();
    private final Thread tickThread;

    private Server(Config config, World world, ServerSocket tcp, DatagramSocket udp) {
        this.config = config;
        this.world = world;
        this.tcp = tcp;
        this.udp = udp;
        Wire.Writer w = new Wire.Writer(4096);
        world.write(w);
        worldFrame = Protocol.frame(Protocol.S_WORLD, w);
        tickThread = new Thread(this::run, "lobby-host");
        tickThread.setDaemon(true);
        tickThread.setPriority(Thread.MAX_PRIORITY);
    }

    /**
     * Open a lobby on {@code config.port} (TCP and UDP, every network the
     * computer is on) with {@code world} as its room.
     *
     * @throws IOException with a message fit to show, when the port cannot be had
     */
    public static Server start(Config config, World world) throws IOException {
        ServerSocket tcp = new ServerSocket();
        try {
            tcp.setReuseAddress(true);
            tcp.bind(new InetSocketAddress(config.port()), 64);
        } catch (BindException e) {
            tcp.close();
            throw new IOException("Port " + config.port() + " is already in use on this computer - is another lobby"
                    + " (or another program) using it? Pick another port, or close the other one.", e);
        } catch (IOException e) {
            tcp.close();
            throw new IOException("Could not open port " + config.port() + ": " + e.getMessage(), e);
        }
        DatagramSocket udp = null;
        try {
            udp = new DatagramSocket(null);
            udp.setReuseAddress(true);
            udp.bind(new InetSocketAddress(config.port()));
            udp.setReceiveBufferSize(1 << 20);
            udp.setSendBufferSize(1 << 20);
        } catch (IOException e) {
            if (udp != null) udp.close();
            udp = null;       // TCP alone still works: the players fall back to it
        }
        Server s = new Server(config, world.quantized(), tcp, udp);
        s.log("Lobby \"" + config.name() + "\" open on port " + config.port()
                + (udp == null ? " (TCP only: UDP port " + config.port() + " is taken, so movement is a little"
                + " less smooth)" : " (TCP and UDP)") + ".");
        Thread.ofVirtual().name("lobby-accept").start(s::acceptLoop);
        if (udp != null) Thread.ofPlatform().daemon().name("lobby-udp").start(s::udpLoop);
        s.tickThread.start();
        return s;
    }

    public Config config() {
        return config;
    }

    /** The room the lobby is simulated in (as the players are sent it). */
    public World world() {
        return world;
    }

    public int port() {
        return config.port();
    }

    public boolean udpOpen() {
        return udp != null;
    }

    public boolean running() {
        return running;
    }

    // ------------------------------------------------------------------ threads that only move bytes

    private void acceptLoop() {
        while (running) {
            Socket s;
            try {
                s = tcp.accept();
            } catch (IOException e) {
                if (!running || tcp.isClosed()) return;
                continue;
            }
            try {
                Link link = new Link(s, linkListener);
                // Opened goes in the queue before the link can read anything, so the hello that
                // follows is never taken for a stranger's
                events.add(new Opened(link));
                link.start("lobby-" + link.remote());
            } catch (IOException e) {
                try {
                    s.close();
                } catch (IOException ignored) {
                    // gone anyway
                }
            }
        }
    }

    private void udpLoop() {
        byte[] buf = new byte[Protocol.MAX_DATAGRAM + 64];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        int errors = 0;
        while (running) {
            try {
                packet.setLength(buf.length);
                udp.receive(packet);
                errors = 0;
                int n = packet.getLength();
                udpIn.addAndGet(n + 28);
                if (n < 5 || n > Protocol.MAX_DATAGRAM) continue;
                if (packet.getSocketAddress() instanceof InetSocketAddress from) {
                    events.add(new Datagram(from, Arrays.copyOf(buf, n)));
                }
            } catch (IOException e) {
                // Windows reports a player's closed port as an error on the next receive: carry on
                if (!running || udp.isClosed()) return;
                if (++errors > 100) LockSupport.parkNanos(1_000_000);
            }
        }
    }

    // ------------------------------------------------------------------ the tick thread

    private void run() {
        long period = 1_000_000_000L / Move.TICK_RATE;
        long next = System.nanoTime();
        double sleepMean = 1.2e6;
        try {
            while (running) {
                long t0 = System.nanoTime();
                tick();
                long t1 = System.nanoTime();
                double ms = (t1 - t0) / 1e6;
                tickMs = tickMs * 0.95 + ms * 0.05;
                worstTickMs = Math.max(worstTickMs * 0.999, ms);
                next += period;
                if (t1 - next > period * 4) next = t1;      // far behind (the computer slept): start over
                // sleep while a sleep surely ends in time, then spin to the tick
                while (true) {
                    long left = next - System.nanoTime();
                    if (left <= 0) break;
                    if (left > sleepMean * 1.5 + 300_000) {
                        long s0 = System.nanoTime();
                        LockSupport.parkNanos(1_000_000);
                        sleepMean = sleepMean * 0.9 + (System.nanoTime() - s0) * 0.1;
                    } else {
                        Thread.onSpinWait();
                    }
                }
            }
        } catch (RuntimeException | Error e) {
            log("The lobby stopped because of an error: " + e);
            e.printStackTrace();
        } finally {
            running = false;
            shutDown();
        }
    }

    private void tick() {
        tick++;
        Event e;
        int handled = 0;
        while ((e = events.poll()) != null) {
            handle(e);
            if (++handled > 20_000) break;      // the rest next tick
        }
        if (stopping) {
            running = false;
            return;
        }
        for (Player p : players.values()) simulate(p);
        int every = Math.max(1, Move.TICK_RATE / config.snapshotRate());
        if (tick % every == 0) snapshots();
        for (Player p : players.values()) {
            if (p.lookChanged && System.nanoTime() - p.lookSent > 200_000_000L) {
                p.lookChanged = false;
                p.lookSent = System.nanoTime();
                broadcast(Protocol.appearance(p.id, p.look.toLine()), null);
            }
        }
        if (tick % (Move.TICK_RATE * 2) == 0) sendPings();
        if (tick % Move.TICK_RATE == 0) housekeeping();
        if (tick % 15 == 0) updateRoster();
    }

    private void handle(Event e) {
        switch (e) {
            case Opened o -> opened(o.link());
            case Message m -> message(m.link(), m.type(), m.body());
            case Closed c -> closed(c.link(), c.why());
            case Datagram d -> datagram(d.from(), d.data());
            case Command c -> c.run().run();
        }
    }

    private void opened(Link link) {
        if (stopping) {
            link.close("the lobby is closing");
            return;
        }
        InetAddress from = link.remoteAddress();
        long same = guests.keySet().stream().filter(l -> from != null && from.equals(l.remoteAddress())).count();
        if (guests.size() + players.size() >= MAX_CONNECTIONS || same >= MAX_GUESTS_PER_ADDRESS) {
            link.send(Protocol.reject("The lobby is busy - try again in a moment."));
            link.closeAfterSending("too many connections");
            return;
        }
        guests.put(link, new Guest());
    }

    private void message(Link link, int type, byte[] body) {
        if (link.isClosed()) return;
        try {
            Wire.Reader r = new Wire.Reader(body);
            if (link.owner instanceof Player p) {
                fromPlayer(p, type, r);
            } else if (guests.containsKey(link)) {
                if (type != Protocol.C_HELLO) {
                    link.close("spoke before saying hello");
                    return;
                }
                hello(link, Protocol.Hello.decode(r));
            }
        } catch (Wire.Malformed ex) {
            String who = link.owner instanceof Player p ? p.name : link.remote();
            log(who + " sent a broken message (" + ex.getMessage() + ") and was disconnected.");
            link.close("sent a broken message");
        }
    }

    private void hello(Link link, Protocol.Hello h) {
        guests.remove(link);
        if (h.magic() != Protocol.MAGIC) {
            link.close("not this game");
            return;
        }
        if (h.version() != Protocol.VERSION) {
            String why = "The host has a " + (h.version() < Protocol.VERSION ? "newer" : "older")
                    + " version of the game (network version " + Protocol.VERSION + ", yours is " + h.version()
                    + "). Both need the same version to play together.";
            refuse(link, why, "has another version of the game (" + h.build() + ")");
            return;
        }
        if (players.size() >= config.maxPlayers()) {
            refuse(link, "The lobby is full (" + players.size() + " of " + config.maxPlayers() + " players).",
                    "found the lobby full");
            return;
        }
        int id = 1;
        while (players.containsKey(id)) id++;
        String name = uniqueName(Protocol.cleanName(h.name()));
        Player p = new Player(id, link, name, random.nextInt(), Appearance.parse(h.appearance()));
        link.owner = p;
        Move.place(p.state, freeSpawn());
        p.state.quantize();
        arrivals++;

        List<Protocol.Member> members = new ArrayList<>();
        for (Player o : players.values()) members.add(new Protocol.Member(o.id, o.name, o.look.toLine()));
        players.put(id, p);
        members.add(new Protocol.Member(id, name, p.look.toLine()));
        link.send(new Protocol.Welcome(id, p.token, Move.TICK_RATE, config.snapshotRate(), config.name(),
                config.motd(), members).encode());
        link.send(worldFrame);
        sendSnapshotTo(p, Protocol.snapshotEntries(entries()));
        broadcast(Protocol.joined(new Protocol.Member(id, name, p.look.toLine())), p);
        hostSays(name + " joined the lobby.");
        log(name + " joined from " + link.remote() + " (" + players.size() + " of " + config.maxPlayers() + ").");
        updateRoster();
    }

    private void refuse(Link link, String why, String logged) {
        log(link.remote() + " " + logged + ".");
        link.send(Protocol.reject(why));
        link.closeAfterSending("refused");
    }

    private String uniqueName(String name) {
        String n = name;
        for (int i = 2; taken(n); i++) {
            String suffix = " " + i;
            n = (name.length() + suffix.length() > Protocol.MAX_NAME
                    ? name.substring(0, Protocol.MAX_NAME - suffix.length()) : name) + suffix;
        }
        return n;
    }

    private boolean taken(String name) {
        for (Player p : players.values()) if (p.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    /** The spawn farthest from everyone already in (so nobody appears inside someone). */
    private World.Spawn freeSpawn() {
        World.Spawn best = world.spawn(arrivals);
        double bestRoom = -1;
        for (int i = 0; i < world.spawns().size(); i++) {
            World.Spawn s = world.spawn(arrivals + i);
            double room = Double.MAX_VALUE;
            for (Player p : players.values()) {
                room = Math.min(room, Math.hypot(p.state.x - s.x(), p.state.z - s.z()));
            }
            if (room > bestRoom + 1e-9) {
                bestRoom = room;
                best = s;
            }
            if (room > 3) break;
        }
        return best;
    }

    private void fromPlayer(Player p, int type, Wire.Reader r) {
        switch (type) {
            case Protocol.C_INPUTS -> accept(p, Protocol.readInputs(r));
            case Protocol.C_PING -> {
                long nanos = r.i64();
                p.pingMs = r.u16();
                p.link.send(Protocol.pong(nanos, tick));
            }
            case Protocol.C_CHAT -> chat(p, Protocol.cleanChat(r.str(Protocol.MAX_TEXT * 4)));
            case Protocol.C_APPEARANCE -> {
                Appearance look = Appearance.parse(r.str(Protocol.MAX_TEXT * 4));
                if (!look.equals(p.look)) {      // sent on within a fifth of a second; a burst sends only the last
                    p.look = look;
                    p.lookChanged = true;
                }
            }
            case Protocol.C_UDP_OK -> p.udpOk = p.udp != null;
            case Protocol.C_UDP_LOST -> {
                if (p.udpOk) log(p.name + "'s UDP stopped getting through: their movement now goes by TCP.");
                p.udpOk = false;
            }
            case Protocol.C_BYE -> p.link.close("left");
            case Protocol.C_HELLO -> p.link.close("said hello twice");
            default -> { /* a newer player's message: not for this host */ }
        }
    }

    private void chat(Player p, String text) {
        if (text.isEmpty()) return;
        if (p.chatAllowance < 1) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, "Slow down a little - your last message was not sent."));
            return;
        }
        p.chatAllowance -= 1;
        broadcast(Protocol.chat(p.id, text), null);
        log("<" + p.name + "> " + text);
    }

    private void accept(Player p, List<PlayerInput> inputs) {
        for (PlayerInput in : inputs) {
            if (p.newest != Integer.MIN_VALUE && in.seq - p.newest <= 0) continue;     // had it already
            p.newest = in.seq;
            p.pending.addLast(in);
            while (p.pending.size() > MAX_PENDING) p.pending.pollFirst();
        }
    }

    private void datagram(InetSocketAddress from, byte[] data) {
        try {
            Wire.Reader r = new Wire.Reader(data);
            if (r.i32() != Protocol.MAGIC) return;
            int type = r.u8();
            switch (type) {
                case Protocol.U_HELLO -> {
                    Player p = players.get(r.u8());
                    if (p == null || r.i32() != p.token) return;
                    p.udp = from;
                    sendUdp(Protocol.datagram(Protocol.U_HELLO_ACK).u8(p.id), from);
                }
                case Protocol.U_INPUTS -> {
                    Player p = players.get(r.u8());
                    if (p == null || r.i32() != p.token) return;
                    if (!from.equals(p.udp)) p.udp = from;          // the player's router gave it a new port
                    p.link.lastHeard = System.nanoTime();
                    accept(p, Protocol.readInputs(r));
                }
                default -> { /* not for the host */ }
            }
        } catch (Wire.Malformed ignored) {
            // a stray or broken packet: dropped
        }
    }

    private void closed(Link link, String why) {
        guests.remove(link);
        if (!(link.owner instanceof Player p) || players.get(p.id) != p) return;
        players.remove(p.id);
        String told = switch (why) {
            case "left", "closed the connection" -> "left";
            case "kicked" -> "was removed by the host";
            default -> "lost the connection";
        };
        broadcast(Protocol.left(p.id, told), null);
        hostSays(p.name + " " + told + ".");
        log(p.name + " " + told + (told.equals("left") ? "" : " (" + why + ")") + ".");
        updateRoster();
    }

    // ------------------------------------------------------------------ simulation

    private void simulate(Player p) {
        p.budget = Math.min(BUDGET + 1, p.budget + 1);
        boolean moved = false;
        while (p.budget > 0 && !p.pending.isEmpty()) {
            PlayerInput in = p.pending.pollFirst();
            Move.step(world, p.state, in);
            p.state.quantize();
            p.played = in.seq;
            p.last = in;
            p.budget--;
            moved = true;
        }
        if (moved) {
            p.idle = 0;
        } else if (++p.idle > IDLE_TICKS) {
            // nothing heard for a while (the player's game is frozen, or the line is): stand still
            PlayerInput still = new PlayerInput(p.last);
            still.moveX = still.moveZ = 0;
            still.buttons &= PlayerInput.CROUCH;
            still.emote = 0;
            Move.step(world, p.state, still);
            p.state.quantize();
        }
    }

    private List<Protocol.Entry> entries() {
        List<Protocol.Entry> list = new ArrayList<>(players.size());
        for (Player p : players.values()) list.add(new Protocol.Entry(p.id, p.state));
        return list;
    }

    private void snapshots() {
        if (players.isEmpty()) return;
        byte[] entries = Protocol.snapshotEntries(entries());
        for (Player p : players.values()) sendSnapshotTo(p, entries);
    }

    private void sendSnapshotTo(Player p, byte[] entries) {
        if (p.udpOk && p.udp != null && udp != null) {
            Wire.Writer w = Protocol.datagram(Protocol.U_SNAPSHOT).i32(tick).i32(p.played);
            w.bytes(entries, 0, entries.length);
            sendUdp(w, p.udp);
        } else if (p.link.queued() < 6) {        // a slow line gets fewer, rather than a growing backlog
            Wire.Writer w = new Wire.Writer(entries.length + 16).i32(tick).i32(p.played);
            w.bytes(entries, 0, entries.length);
            p.link.send(Protocol.frame(Protocol.S_SNAPSHOT, w));
        }
    }

    private void sendUdp(Wire.Writer w, SocketAddress to) {
        if (udp == null) return;
        try {
            udp.send(new DatagramPacket(w.array(), w.length(), to));
            udpOut.addAndGet(w.length() + 28);
        } catch (IOException ignored) {
            // the next one may get through; the player falls back to TCP when none do
        }
    }

    private void sendPings() {
        if (players.isEmpty()) return;
        Wire.Writer w = new Wire.Writer().u8(players.size());
        for (Player p : players.values()) w.u8(p.id).i16(Math.min(65535, p.pingMs));
        broadcast(Protocol.frame(Protocol.S_PINGS, w), null);
    }

    private void housekeeping() {
        long now = System.nanoTime();
        for (var g : new ArrayList<>(guests.entrySet())) {
            if ((now - g.getValue().since) / 1e9 > HELLO_TIMEOUT) g.getKey().close("did not say hello");
        }
        for (Player p : new ArrayList<>(players.values())) {
            p.chatAllowance = Math.min(4, p.chatAllowance + 0.5);
            long in = p.link.bytesIn() - p.lastBytesIn;
            p.lastBytesIn = p.link.bytesIn();
            if ((now - p.link.lastHeard) / 1e9 > TIMEOUT) {
                p.link.close("timed out");
            } else if (in > FLOOD) {
                log(p.name + " sent far too much and was disconnected.");
                p.link.close("flooded the host");
            }
        }
    }

    // ------------------------------------------------------------------ talking to everyone

    private void broadcast(byte[] frame, Player except) {
        for (Player p : players.values()) if (p != except) p.link.send(frame);
    }

    private void hostSays(String text) {
        broadcast(Protocol.chat(Protocol.FROM_HOST, Protocol.cleanChat(text)), null);
    }

    private void updateRoster() {
        List<PlayerInfo> list = new ArrayList<>(players.size());
        long now = System.nanoTime();
        for (Player p : players.values()) {
            list.add(new PlayerInfo(p.id, p.name, p.link.remote(), p.pingMs, p.udpOk, (now - p.joined) / 1e9,
                    p.link.bytesIn(), p.link.bytesOut()));
        }
        roster = List.copyOf(list);
    }

    private void log(String line) {
        String stamped = LocalTime.now().format(CLOCK) + "  " + line;
        synchronized (log) {
            log.addLast(stamped);
            while (log.size() > 300) log.pollFirst();
        }
        System.out.println("[lobby] " + stamped);
    }

    // ------------------------------------------------------------------ what the host's screen asks

    /** Who is in the lobby now (a copy, a quarter of a second old at most). */
    public List<PlayerInfo> players() {
        return roster;
    }

    /** What has happened, oldest first: joins, leaves, chat, trouble. */
    public List<String> log() {
        synchronized (log) {
            return List.copyOf(log);
        }
    }

    /** Milliseconds a tick takes, on average and at worst lately (a tick has 16.7). */
    public double tickMs() {
        return tickMs;
    }

    public double worstTickMs() {
        return worstTickMs;
    }

    public int currentTick() {
        return tick;
    }

    public double uptime() {
        return (System.nanoTime() - started) / 1e9;
    }

    /** Bytes over UDP, both ways, since the lobby opened. */
    public long udpBytesIn() {
        return udpIn.get();
    }

    public long udpBytesOut() {
        return udpOut.get();
    }

    /** A line from the host to everyone, in the chat. */
    public void say(String text) {
        String clean = Protocol.cleanChat(text);
        if (clean.isEmpty()) return;
        events.add(new Command(() -> {
            hostSays(clean);
            log("<host> " + clean);
        }));
    }

    /** Send a player away, telling them why. */
    public void kick(int id, String why) {
        events.add(new Command(() -> {
            Player p = players.get(id);
            if (p == null) return;
            p.link.send(Protocol.reject("The host removed you from the lobby" + (why == null || why.isBlank()
                    ? "." : ": " + Protocol.cleanChat(why))));
            players.remove(id);
            broadcast(Protocol.left(id, "was removed by the host"), null);
            hostSays(p.name + " was removed by the host.");
            log(p.name + " was removed.");
            p.link.closeAfterSending("kicked");
            updateRoster();
        }));
    }

    /** Close the lobby: everyone is told, then the ports are let go. */
    @Override
    public void close() {
        if (!running) return;
        events.add(new Command(() -> stopping = true));
        try {
            tickThread.join(3000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (tickThread.isAlive()) {
            // stuck: let the ports go without touching what the tick thread owns
            running = false;
            try {
                tcp.close();
            } catch (IOException ignored) {
                // closing anyway
            }
            if (udp != null) udp.close();
        }
    }

    /** Tell everyone, close every connection and let the ports go (on the tick thread, as it ends). */
    private void shutDown() {
        byte[] bye = Protocol.reject("The host closed the lobby.");
        for (Player p : players.values()) {
            p.link.send(bye);
            p.link.closeAfterSending("the lobby closed");
        }
        for (Link l : guests.keySet()) l.close("the lobby closed");
        try {
            tcp.close();
        } catch (IOException ignored) {
            // closing anyway
        }
        // give the goodbyes a moment before the UDP port goes too
        Thread.ofVirtual().start(() -> {
            LockSupport.parkNanos(300_000_000L);
            if (udp != null) udp.close();
        });
        log("Lobby closed.");
    }
}
