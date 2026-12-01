package com.larsons.game.net;

import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;

import java.util.ArrayList;
import java.util.List;

/**
 * What the host and the players say to each other.
 *
 * <p><b>Two channels on one port.</b> Everything that must arrive, in order -
 * joining, leaving, chat, a change of clothes - goes over TCP, each message a
 * frame of {@code [length: 2 bytes][type: 1 byte][body]}. What is sent many
 * times a second and is stale a moment later - the players' inputs, and the
 * host's snapshots of where everyone is - goes over UDP on the same port
 * number, so a lost packet is simply replaced by the next one instead of
 * holding everything up behind it. When UDP does not get through (a router
 * forwarding only TCP), both fall back to the TCP connection by themselves.
 * The host forwards one port: TCP and UDP.
 *
 * <p><b>Who decides.</b> The host simulates every player ({@code lobby/Move})
 * from their inputs and is the only word on where anyone is. A client plays
 * its own inputs at once on its own copy (so moving and looking never wait
 * for the network), checks that copy against each snapshot and replays what
 * the host has not seen yet when they differ; other players are drawn a
 * little in the past, between two snapshots, so they move smoothly.
 */
public final class Protocol {

    private Protocol() {}

    /** "LMG1": the first bytes of every hello and datagram, so strays are ignored. */
    public static final int MAGIC = 0x4C4D4731;
    /** Bumped whenever a message changes: a host and a player of different versions refuse each other kindly. */
    public static final int VERSION = 1;

    /** The port a host offers unless told otherwise. Four digits, as a router's port forward wants. */
    public static final int DEFAULT_PORT = 7777;
    /** The ports a player may pick: four digits, and none of the system's below 1024. */
    public static final int MIN_PORT = 1024, MAX_PORT = 9999;

    public static final int MAX_PLAYERS = 16;
    public static final int MAX_NAME = 20;
    public static final int MAX_CHAT = 160;
    public static final int MAX_TEXT = 400;
    /** The longest TCP frame, type and body (the room the host sends on joining is the biggest). */
    public static final int MAX_FRAME = 60 * 1024;
    public static final int MAX_DATAGRAM = 1200;
    /** Snapshots a second, by default; inputs go every simulation tick (60 a second). */
    public static final int SNAPSHOT_RATE = 30;
    /** How many of its latest inputs a client repeats in each packet, so one lost packet loses nothing. */
    public static final int INPUT_REDUNDANCY = 4;

    // --- TCP, player to host
    public static final int C_HELLO = 1, C_CHAT = 2, C_APPEARANCE = 3, C_PING = 4, C_BYE = 5, C_INPUTS = 6,
            C_UDP_OK = 7, C_UDP_LOST = 8;
    // --- TCP, host to player
    public static final int S_WELCOME = 20, S_REJECT = 21, S_JOINED = 22, S_LEFT = 23, S_APPEARANCE = 24,
            S_CHAT = 25, S_PONG = 26, S_SNAPSHOT = 27, S_PINGS = 28, S_WORLD = 29;
    // --- UDP (both ways)
    public static final int U_HELLO = 40, U_HELLO_ACK = 41, U_INPUTS = 42, U_SNAPSHOT = 43;

    /** Who sent a chat line: a player's id, or the host itself. */
    public static final int FROM_HOST = 0;

    // ------------------------------------------------------------------ messages

    /** A player's hello: who they are, how they look, and which version of the game. */
    public record Hello(int magic, int version, String name, String appearance, String build) {
        public byte[] encode() {
            return frame(C_HELLO, new Wire.Writer().i32(magic).i16(version).str(name, MAX_NAME * 4)
                    .str(appearance, MAX_TEXT * 2).str(build, 64));
        }

        public static Hello decode(Wire.Reader r) {
            return new Hello(r.i32(), r.u16(), r.str(MAX_NAME * 4), r.str(MAX_TEXT * 2), r.str(64));
        }
    }

    /** Someone in the lobby, as a newcomer is told about them. */
    public record Member(int id, String name, String appearance) {}

    /** The host's welcome: the player's id and the key for its UDP packets, the rates, and who is here. */
    public record Welcome(int id, int udpToken, int tickRate, int snapshotRate, String serverName, String motd,
                          List<Member> members) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(256).u8(id).i32(udpToken).u8(tickRate).u8(snapshotRate)
                    .str(serverName, MAX_NAME * 4 + 20).str(motd, MAX_TEXT).u8(members.size());
            for (Member m : members) w.u8(m.id).str(m.name, MAX_NAME * 4).str(m.appearance, MAX_TEXT * 2);
            return frame(S_WELCOME, w);
        }

        public static Welcome decode(Wire.Reader r) {
            int id = r.u8(), token = r.i32(), tick = r.u8(), snap = r.u8();
            String name = r.str(MAX_NAME * 4 + 20), motd = r.str(MAX_TEXT);
            int n = r.u8();
            List<Member> members = new ArrayList<>(n);
            for (int i = 0; i < n; i++) members.add(new Member(r.u8(), r.str(MAX_NAME * 4), r.str(MAX_TEXT * 2)));
            return new Welcome(id, token, tick, snap, name, motd, members);
        }
    }

    /** One player as a snapshot has them. */
    public record Entry(int id, PlayerState state) {}

    /**
     * Where everyone is at host tick {@code tick}; {@code ack} is the last of
     * the receiving player's inputs the host had played by then.
     */
    public record Snapshot(int tick, int ack, List<Entry> players) {
        public void write(Wire.Writer w) {
            w.i32(tick).i32(ack).u8(players.size());
            for (Entry e : players) {
                w.u8(e.id);
                e.state.write(w);
            }
        }

        public static Snapshot read(Wire.Reader r) {
            int tick = r.i32(), ack = r.i32(), n = r.u8();
            if (n > 255) throw new Wire.Malformed("too many players");
            List<Entry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(new Entry(r.u8(), PlayerState.read(r)));
            return new Snapshot(tick, ack, list);
        }
    }

    /** A batch of a player's latest inputs, oldest first (the newest repeated in a few packets). */
    public static void writeInputs(Wire.Writer w, List<PlayerInput> inputs) {
        int n = Math.min(inputs.size(), 16);
        w.u8(n);
        for (int i = inputs.size() - n; i < inputs.size(); i++) inputs.get(i).write(w);
    }

    public static List<PlayerInput> readInputs(Wire.Reader r) {
        int n = r.u8();
        if (n > 16) throw new Wire.Malformed("too many inputs in one packet");
        List<PlayerInput> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(PlayerInput.read(r));
        return list;
    }

    /** The entries of a snapshot, written once and sent to every player (each with their own tick and ack). */
    public static byte[] snapshotEntries(List<Entry> players) {
        Wire.Writer w = new Wire.Writer(8 + players.size() * (1 + PlayerState.BYTES));
        w.u8(players.size());
        for (Entry e : players) {
            w.u8(e.id);
            e.state.write(w);
        }
        return w.toBytes();
    }

    // ------------------------------------------------------------------ small messages

    public static byte[] reject(String why) {
        return frame(S_REJECT, new Wire.Writer().str(why, MAX_TEXT));
    }

    public static byte[] joined(Member m) {
        return frame(S_JOINED, new Wire.Writer().u8(m.id).str(m.name, MAX_NAME * 4).str(m.appearance, MAX_TEXT * 2));
    }

    public static Member readMember(Wire.Reader r) {
        return new Member(r.u8(), r.str(MAX_NAME * 4), r.str(MAX_TEXT * 2));
    }

    public static byte[] left(int id, String why) {
        return frame(S_LEFT, new Wire.Writer().u8(id).str(why, MAX_TEXT));
    }

    public static byte[] appearance(int id, String line) {
        return frame(S_APPEARANCE, new Wire.Writer().u8(id).str(line, MAX_TEXT * 2));
    }

    public static byte[] chat(int from, String text) {
        return frame(S_CHAT, new Wire.Writer().u8(from).str(text, MAX_TEXT * 4));
    }

    /** A player's chat line, a new look, or why they leave. */
    public static byte[] text(int type, String text) {
        return frame(type, new Wire.Writer().str(text, MAX_TEXT * 4));
    }

    /** A ping: when the player sent it (their clock) and the round trip they measured last (ms). */
    public static byte[] ping(long nanos, int lastRttMs) {
        return frame(C_PING, new Wire.Writer().i64(nanos).i16(Math.max(0, Math.min(65535, lastRttMs))));
    }

    /** The answer to a ping: its time back, and the host's tick when it answered. */
    public static byte[] pong(long nanos, int tick) {
        return frame(S_PONG, new Wire.Writer().i64(nanos).i32(tick));
    }

    // ------------------------------------------------------------------ framing

    /** A TCP frame: length, type, body. */
    public static byte[] frame(int type, Wire.Writer body) {
        int n = body.length() + 1;
        if (n > MAX_FRAME) throw new IllegalArgumentException("message too long: " + n);
        byte[] out = new byte[n + 2];
        out[0] = (byte) (n >> 8);
        out[1] = (byte) n;
        out[2] = (byte) type;
        System.arraycopy(body.array(), 0, out, 3, body.length());
        return out;
    }

    public static byte[] frame(int type) {
        return frame(type, new Wire.Writer(1));
    }

    /** A UDP datagram's start: the magic number and the type. */
    public static Wire.Writer datagram(int type) {
        return new Wire.Writer(256).i32(MAGIC).u8(type);
    }

    /** Whether a name is fit to show: 1 to {@link #MAX_NAME} printable characters, trimmed. */
    public static String cleanName(String s) {
        StringBuilder b = new StringBuilder();
        if (s != null) {
            for (int i = 0; i < s.length() && b.length() < MAX_NAME; ) {
                int cp = s.codePointAt(i);
                i += Character.charCount(cp);
                if (Character.isWhitespace(cp)) cp = ' ';
                if (Character.isLetterOrDigit(cp) || cp == ' ' || cp == '_' || cp == '-' || cp == '.' || cp == '\'') {
                    b.appendCodePoint(cp);
                }
            }
        }
        String out = b.toString().trim().replaceAll(" {2,}", " ");
        return out.isEmpty() ? "Player" : out;
    }

    /** A chat line made safe: printable characters only, at most {@link #MAX_CHAT}. */
    public static String cleanChat(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length() && b.length() < MAX_CHAT; ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp >= 32 && cp != 127 && !Character.isISOControl(cp)) b.appendCodePoint(cp);
        }
        return b.toString().trim();
    }

    /** Whether {@code port} is one a host may offer. */
    public static boolean validPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }
}
