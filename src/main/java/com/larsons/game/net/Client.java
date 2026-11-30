package com.larsons.game.net;

import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.World;

import java.io.IOException;
import java.net.ConnectException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;

/**
 * A player's connection to a host: the TCP link everything reliable goes
 * over, and the UDP socket the inputs and snapshots use once the host has
 * answered on it (or not - then they go by TCP too, by themselves).
 *
 * <p>Nothing here waits on the caller's thread. {@link #connect} returns at
 * once and works in the background; what arrives is queued as {@link Event}s
 * for the game to take each frame with {@link #poll}, in the order it came.
 */
public final class Client implements AutoCloseable {

    /** The version of the game, as a player tells the host (shown when the two differ). */
    public static final String BUILD = "0.1.0";

    static final int CONNECT_TIMEOUT_MS = 6000, WELCOME_TIMEOUT_MS = 10_000;
    /** Seconds without a snapshot by UDP before the client asks for them by TCP instead. */
    static final double UDP_SILENCE = 2.5;

    public enum Status { CONNECTING, JOINING, IN, CLOSED }

    /** Something that happened, for the game's thread. */
    public sealed interface Event permits Welcomed, Joined, Left, Look, Chat, Pings, Snap, Ended {}

    /** In: who you are, who is here, and the room. */
    public record Welcomed(Protocol.Welcome welcome, World world) implements Event {}

    public record Joined(Protocol.Member member) implements Event {}

    public record Left(int id, String why) implements Event {}

    /** Player {@code id} changed clothes. */
    public record Look(int id, String line) implements Event {}

    /** A chat line ({@code from} is {@link Protocol#FROM_HOST} for the host's own). */
    public record Chat(int from, String text) implements Event {}

    /** Everyone's ping, milliseconds, by id. */
    public record Pings(Map<Integer, Integer> ms) implements Event {}

    /** Where everyone was at a tick of the host's, and when it arrived ({@link System#nanoTime}). */
    public record Snap(Protocol.Snapshot snapshot, long received) implements Event {}

    /** The connection is over: why, fit to show, and whether the host turned the player away. */
    public record Ended(String why, boolean refused) implements Event {}

    private final String host;
    private final int port;
    private final Protocol.Hello hello;
    private final ConcurrentLinkedQueue<Event> events = new ConcurrentLinkedQueue<>();
    private volatile Status status = Status.CONNECTING;
    private volatile Link link;
    private volatile InetSocketAddress hostAddress;
    private volatile DatagramSocket udp;
    private volatile boolean udpReady;
    private volatile long lastUdpSnapshot;
    private volatile boolean ended;

    private volatile Protocol.Welcome welcome;
    private volatile int id = -1, token;
    private volatile double rttMs = -1;
    private final AtomicLong udpIn = new AtomicLong(), udpOut = new AtomicLong();
    private volatile int snapshots, udpSnapshots;
    private volatile int lastSnapshotTick = Integer.MIN_VALUE, missedSnapshots;
    private final Wire.Writer out = new Wire.Writer(512);

    private Client(String host, int port, Protocol.Hello hello) {
        this.host = host;
        this.port = port;
        this.hello = hello;
    }

    /**
     * Start joining the lobby at {@code host}:{@code port} as {@code name},
     * looking like {@code appearance}. Returns at once; watch {@link #status}
     * and {@link #poll}.
     */
    public static Client connect(String host, int port, String name, String appearance) {
        Client c = new Client(host.trim(), port, new Protocol.Hello(Protocol.MAGIC, Protocol.VERSION,
                Protocol.cleanName(name), appearance, BUILD));
        Thread.ofVirtual().name("join-" + host).start(c::open);
        return c;
    }

    private void open() {
        Socket socket = null;
        try {
            InetAddress[] all = InetAddress.getAllByName(host);
            IOException last = null;
            for (InetAddress a : all) {
                if (ended) return;
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress(a, port), CONNECT_TIMEOUT_MS);
                    socket = s;
                    break;
                } catch (IOException e) {
                    last = e;
                    s.close();
                }
            }
            if (socket == null) throw last != null ? last : new UnknownHostException(host);
        } catch (IOException e) {
            end(explain(e), false);
            return;
        }
        if (ended) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // never mind
            }
            return;
        }
        hostAddress = new InetSocketAddress(socket.getInetAddress(), port);
        try {
            link = new Link(socket, new Link.Listener() {
                @Override
                public void message(Link l, int type, byte[] body) {
                    received(type, body);
                }

                @Override
                public void closed(Link l, String why) {
                    end(status == Status.IN ? "Lost the connection to the host (" + why + ")."
                            : "The host closed the connection before letting you in (" + why + ").", false);
                }
            });
        } catch (IOException e) {
            end("Could not talk to the host: " + e.getMessage(), false);
            return;
        }
        status = Status.JOINING;
        link.start("join");
        link.send(hello.encode());
        Thread.ofVirtual().name("join-wait").start(() -> {
            LockSupport.parkNanos(WELCOME_TIMEOUT_MS * 1_000_000L);
            if (status == Status.JOINING) {
                end("The host at " + host + ":" + port + " did not let you in - is it running this game?", false);
            }
        });
    }

    /** Why a connection could not be made, in words a player can act on. */
    String explain(IOException e) {
        String where = host + ":" + port;
        if (e instanceof UnknownHostException) {
            return "Could not find \"" + host + "\". Check the address: it is the host's IP address (like"
                    + " 203.0.113.7) or a name (like myarcade.ddns.net).";
        }
        if (e instanceof ConnectException) {
            return "Nobody is hosting at " + where + ". Check the port, and that the host has opened the lobby.";
        }
        if (e instanceof SocketTimeoutException) {
            return "No answer from " + where + ". If the host is on another network, their router must forward"
                    + " port " + port + " (TCP and UDP) to their computer, and their firewall must let the game in.";
        }
        if (e instanceof NoRouteToHostException) {
            return "There is no way to reach " + host + " from here. Check the address and your connection.";
        }
        return "Could not connect to " + where + ": " + e.getMessage();
    }

    // ------------------------------------------------------------------ what arrives

    private void received(int type, byte[] body) {
        try {
            Wire.Reader r = new Wire.Reader(body);
            switch (type) {
                case Protocol.S_WELCOME -> {
                    Protocol.Welcome w = Protocol.Welcome.decode(r);
                    id = w.id();
                    token = w.udpToken();
                    welcome = w;
                }
                case Protocol.S_WORLD -> {
                    World world = World.read(r);
                    if (welcome == null || status != Status.JOINING) return;
                    status = Status.IN;
                    events.add(new Welcomed(welcome, world));
                    Thread.ofVirtual().name("join-ping").start(this::pingLoop);
                    Thread.ofPlatform().daemon().name("join-udp").start(this::udpLoop);
                }
                case Protocol.S_REJECT -> {
                    String why = r.str(Protocol.MAX_TEXT);
                    end(why, true);
                    link.close("refused");
                }
                case Protocol.S_JOINED -> events.add(new Joined(Protocol.readMember(r)));
                case Protocol.S_LEFT -> events.add(new Left(r.u8(), r.str(Protocol.MAX_TEXT)));
                case Protocol.S_APPEARANCE -> events.add(new Look(r.u8(), r.str(Protocol.MAX_TEXT * 2)));
                case Protocol.S_CHAT -> events.add(new Chat(r.u8(), Protocol.cleanChat(r.str(Protocol.MAX_TEXT * 4))));
                case Protocol.S_PINGS -> {
                    int n = r.u8();
                    Map<Integer, Integer> ms = new HashMap<>();
                    for (int i = 0; i < n; i++) ms.put(r.u8(), r.u16());
                    events.add(new Pings(ms));
                }
                case Protocol.S_PONG -> {
                    long sent = r.i64();
                    double ms = (System.nanoTime() - sent) / 1e6;
                    if (ms >= 0 && ms < 60_000) rttMs = rttMs < 0 ? ms : rttMs * 0.75 + ms * 0.25;
                }
                case Protocol.S_SNAPSHOT -> snapshot(Protocol.Snapshot.read(r), false);
                default -> { /* from a newer host: not understood, not needed */ }
            }
        } catch (Wire.Malformed e) {
            end("The host sent something this game cannot read (" + e.getMessage() + ").", false);
            link.close("broken message");
        }
    }

    private void snapshot(Protocol.Snapshot s, boolean byUdp) {
        long now = System.nanoTime();
        snapshots++;
        if (byUdp) {
            udpSnapshots++;
            lastUdpSnapshot = now;
        }
        int last = lastSnapshotTick;
        if (last != Integer.MIN_VALUE && s.tick() - last <= 0) return;       // late, and already past it
        if (last != Integer.MIN_VALUE && welcome != null) {
            int every = Math.max(1, welcome.tickRate() / Math.max(1, welcome.snapshotRate()));
            int gap = (s.tick() - last) / every - 1;
            if (gap > 0 && gap < 1000) missedSnapshots += gap;
        }
        lastSnapshotTick = s.tick();
        events.add(new Snap(s, now));
    }

    private void udpLoop() {
        DatagramSocket socket;
        try {
            socket = new DatagramSocket();
            socket.connect(hostAddress);
            udp = socket;
        } catch (IOException e) {
            return;     // TCP alone, then
        }
        Thread.ofVirtual().name("join-udp-hello").start(this::udpHello);
        byte[] buf = new byte[Protocol.MAX_DATAGRAM + 64];
        DatagramPacket packet = new DatagramPacket(buf, buf.length);
        int errors = 0;
        while (!ended) {
            try {
                packet.setLength(buf.length);
                socket.receive(packet);
                errors = 0;
                udpIn.addAndGet(packet.getLength() + 28);
                Wire.Reader r = new Wire.Reader(buf, 0, packet.getLength());
                if (r.i32() != Protocol.MAGIC) continue;
                int type = r.u8();
                if (type == Protocol.U_HELLO_ACK) {
                    if (r.u8() == id && !udpReady) {
                        udpReady = true;
                        lastUdpSnapshot = System.nanoTime();
                        link.send(Protocol.frame(Protocol.C_UDP_OK));
                    }
                } else if (type == Protocol.U_SNAPSHOT) {
                    snapshot(Protocol.Snapshot.read(r), true);
                }
            } catch (Wire.Malformed e) {
                // a broken packet: the next one will do
            } catch (IOException e) {
                if (ended || socket.isClosed()) return;
                // the host's port refusing (ICMP) shows up here: UDP is not getting through just now
                if (++errors > 20) LockSupport.parkNanos(50_000_000L);
            }
        }
    }

    /**
     * Say hello by UDP five times a second until the host answers (three
     * seconds at most); while UDP is not getting through, try again every ten.
     */
    private void udpHello() {
        while (!ended) {
            for (int i = 0; i < 15 && !udpReady && !ended; i++) {
                sendUdp(Protocol.datagram(Protocol.U_HELLO).u8(id).i32(token));
                LockSupport.parkNanos(200_000_000L);
            }
            int waited = 0;
            while (!ended && (udpReady || waited < 10)) {
                LockSupport.parkNanos(1_000_000_000L);
                if (!udpReady) waited++;
            }
        }
    }

    private void pingLoop() {
        while (!ended) {
            Link l = link;
            if (l != null) l.send(Protocol.ping(System.nanoTime(), (int) Math.round(Math.max(0, rttMs))));
            if (udpReady && (System.nanoTime() - lastUdpSnapshot) / 1e9 > UDP_SILENCE) {
                udpReady = false;
                if (l != null) l.send(Protocol.frame(Protocol.C_UDP_LOST));
            }
            LockSupport.parkNanos(1_000_000_000L);
        }
    }

    private synchronized void sendUdp(Wire.Writer w) {
        DatagramSocket s = udp;
        if (s == null) return;
        try {
            s.send(new DatagramPacket(w.array(), w.length()));
            udpOut.addAndGet(w.length() + 28);
        } catch (IOException ignored) {
            // lost; the next one may not be
        }
    }

    private void end(String why, boolean refused) {
        if (ended) return;
        ended = true;
        status = Status.CLOSED;
        events.add(new Ended(why, refused));
        DatagramSocket s = udp;
        if (s != null) s.close();
    }

    // ------------------------------------------------------------------ what the game does

    /** What has arrived since the last call, oldest first. */
    public List<Event> poll() {
        List<Event> list = new ArrayList<>();
        Event e;
        while ((e = events.poll()) != null) list.add(e);
        return list;
    }

    /**
     * Send the player's latest inputs: {@code history} is the latest few,
     * oldest first, and the last {@code fresh} of them are new since the
     * last call. By UDP a few old ones go along too, so a lost packet loses
     * nothing; by TCP only the new ones.
     */
    public synchronized void sendInputs(List<PlayerInput> history, int fresh) {
        Link l = link;
        if (status != Status.IN || l == null || fresh <= 0) return;
        int n = history.size();
        fresh = Math.min(fresh, n);
        if (udpReady) {
            int from = n - Math.max(fresh, Math.min(n, Protocol.INPUT_REDUNDANCY));
            for (int i = from; i < n; i += 16) {
                out.reset().i32(Protocol.MAGIC).u8(Protocol.U_INPUTS).u8(id).i32(token);
                Protocol.writeInputs(out, history.subList(i, Math.min(n, i + 16)));
                sendUdp(out);
            }
        } else {
            for (int i = n - fresh; i < n; i += 16) {
                Wire.Writer w = new Wire.Writer(16 + 16 * PlayerInput.BYTES);
                Protocol.writeInputs(w, history.subList(i, Math.min(n, i + 16)));
                l.send(Protocol.frame(Protocol.C_INPUTS, w));
            }
        }
    }

    /** Say something in the lobby's chat. */
    public void chat(String text) {
        String clean = Protocol.cleanChat(text);
        Link l = link;
        if (!clean.isEmpty() && l != null && status == Status.IN) l.send(Protocol.text(Protocol.C_CHAT, clean));
    }

    /** Change clothes (an {@code Appearance} line). */
    public void sendLook(String line) {
        Link l = link;
        if (l != null && status == Status.IN) l.send(Protocol.text(Protocol.C_APPEARANCE, line));
    }

    /** Leave: the host is told, then the connection closes. */
    @Override
    public void close() {
        Link l = link;
        boolean wasIn = status == Status.IN;
        end("You left the lobby.", false);
        if (l != null) {
            if (wasIn) {
                l.send(Protocol.text(Protocol.C_BYE, "left"));
                l.closeAfterSending("left");
            } else {
                l.close("left");
            }
        }
    }

    // ------------------------------------------------------------------ how it is going

    public Status status() {
        return status;
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    /** The player's id in the lobby (-1 until welcomed). */
    public int id() {
        return id;
    }

    /** The round trip to the host, ms (-1 until measured). */
    public double rttMs() {
        return rttMs;
    }

    /** Whether inputs and snapshots go by UDP (the smoother way) just now. */
    public boolean udp() {
        return udpReady;
    }

    public long bytesIn() {
        Link l = link;
        return udpIn.get() + (l == null ? 0 : l.bytesIn());
    }

    public long bytesOut() {
        Link l = link;
        return udpOut.get() + (l == null ? 0 : l.bytesOut());
    }

    public int snapshots() {
        return snapshots;
    }

    /** Snapshots that never came (UDP lost them), since joining. */
    public int missedSnapshots() {
        return missedSnapshots;
    }
}
