package com.larsons.game.net;

import com.larsons.game.crane.Crane;
import com.larsons.game.hockey.Rink;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Over;
import com.larsons.game.shooter.Place;
import com.larsons.game.shooter.Stash;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
 * <p><b>Signing in.</b> A player's hello says which version of the game they
 * have; a host lets in only its own version. Then the host asks the player to
 * sign in to their account there, or make one: a name and a six-digit PIN,
 * sealed for that connection alone ({@code account/SignInSeal}) so the PIN
 * never crosses the line as typed. Only once signed in is the player let into
 * the lobby, with what their account has: tokens, tickets and prizes.
 *
 * <p><b>Wagers.</b> At a cabinet, players sit down to a game, each with a
 * wager (or none), and the host plays the round and pays out by the reward
 * table ({@code tokens/Match}); everyone in the lobby is told how each
 * cabinet's game stands.
 *
 * <p><b>The casino's tables.</b> At a Texas hold'em table a player sits
 * down in one of its nine chairs (the host seats them there: {@code
 * PlayerState#seated}), says they are ready, and bets tokens straight from
 * their account as the hand goes round ({@code casino/Holdem}). Everyone in
 * the lobby is told how each table stands, each with only their own cards
 * face up until the showdown ({@link TableState}).
 *
 * <p><b>Air hockey.</b> A player takes an end of the table (the host stands them there: {@code
 * PlayerState#atTable}) and the table's game is a match as at a cabinet (wagers, ready, the rewards); their
 * inputs say where their mallet goes, and every snapshot carries the table as the host has it - the puck,
 * the mallets, the score ({@code hockey/Rink}) - so everyone round it sees the same game, and the players
 * play their own mallet on it ahead of the host.
 *
 * <p><b>The claw machine.</b> A player steps up to its controls (the host stands them there, as at the air
 * hockey table) and pays for a play ({@link #C_CRANE}); their inputs then steer the claw - the stick's push, and
 * the drop button - one tick of it for each input, and every snapshot carries the machine as the host has it
 * (the claw, the plush in the pit: {@code crane/Crane}), so the player plays their own claw on it ahead of the
 * host and everyone round it sees the same pile. The host decides what the claw takes hold of and keeps, and pays
 * what goes down the chute.
 *
 * <p><b>Pinball.</b> As at the claw machine: a player steps up to a table (stood at its front) and pays for a game
 * ({@link #C_PINBALL}); their inputs then work the flippers, the plunger and the nudges, one tick of the table for
 * each, and the snapshots carry each table while a game is on ({@code pinball/Pinball}: the balls, the flippers, the
 * score and the lights), so the player plays their own flippers ahead of the host and everyone round it sees the
 * same ball. The host pays each game's score in tickets as it ends, and keeps every table's high scores
 * ({@link #S_HIGH_SCORES}), and the looter-shooter's.
 *
 * <p><b>Cosmetics.</b> A player asks to unlock something at the prize counter
 * ({@code tokens/Unlockables}); the host takes the tickets, keeps it with the
 * account and tells the player all they own. A look shows what its player
 * owns there and nothing more: the host takes off the rest before anyone
 * sees it. Petting or feeding someone's pet is told to everyone, so all see
 * it wag.
 *
 * <p><b>The jukebox.</b> The host lists the jukebox's songs to each player
 * as they come in (and again when its folder changes), takes a token for each
 * song put in the queue or skipped, and tells everyone what is playing and
 * how far in, so every game plays the same moment of it from its own copy
 * ({@code net/Jukebox}).
 *
 * <p><b>The looter-shooter.</b> One cabinet opens it ({@link #S_ARENA} says
 * which, how far its party has got and who is in it; every game makes the rooms
 * itself, out of two numbers each), and a run there is a round like any other
 * cabinet's, for wagers and rewards ({@link #S_MATCH}). Whoever is in it
 * has a second pair of packets going beside the lobby's: their input there
 * ({@link #U_ARENA_KEYS}) and the host's word on that world ({@link
 * #U_ARENA_WORLD}), whose insides are {@code shooter/Play}'s and {@code
 * shooter/Arena}'s own.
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
    /**
     * Bumped whenever a message changes. The game's own version ({@code
     * GameVersion}) must match as well; this one is what a host of an older
     * version understands enough of to refuse a newer player kindly (and the
     * other way round). The hello's first fields never change for it.
     */
    public static final int VERSION = 21;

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
            C_UDP_OK = 7, C_UDP_LOST = 8, C_SIGN_IN = 9, C_MATCH_JOIN = 10, C_MATCH_LEAVE = 11, C_MATCH_WAGER = 12,
            C_MATCH_READY = 13, C_UNLOCK = 14, C_PET = 15, C_JUKEBOX = 16, C_TABLE = 17, C_WHEEL = 18, C_SLOT = 19;
    // --- TCP, host to player
    public static final int S_WELCOME = 20, S_REJECT = 21, S_JOINED = 22, S_LEFT = 23, S_APPEARANCE = 24,
            S_CHAT = 25, S_PONG = 26, S_SNAPSHOT = 27, S_PINGS = 28, S_WORLD = 29, S_SIGN_IN = 30,
            S_SIGN_IN_FAILED = 31, S_WALLET = 32, S_MATCH = 33, S_UNLOCKS = 34, S_PET = 35, S_JUKEBOX = 36,
            S_JUKEBOX_SONGS = 37, S_TABLE = 38, S_WHEEL = 39;
    // --- UDP (both ways)
    public static final int U_HELLO = 40, U_HELLO_ACK = 41, U_INPUTS = 42, U_SNAPSHOT = 43;
    // --- TCP, past the UDP ones (20 to 39 are all taken): host to player, player to host, host to player
    public static final int S_SLOT = 44, C_BLACKJACK = 45, S_BLACKJACK = 46, C_CRANE = 47, C_PINBALL = 48,
            S_HIGH_SCORES = 49;
    // --- the looter-shooter's room ({@code shooter/Arena}): which it is and who is in it (TCP, host to players); then the
    // player's input and the host's word on its world, by TCP where UDP does not get through, and by UDP
    public static final int S_ARENA = 50, C_ARENA_KEYS = 51, S_ARENA_WORLD = 52, U_ARENA_KEYS = 53, U_ARENA_WORLD = 54;
    // --- where in it the player is to go, what is behind the doors there, what they have at home, how a run ended (TCP, host
    // to player), and what they ask of their chest at home (player to host)
    public static final int S_ARENA_PLACE = 55, S_ARENA_DOORS = 56, S_ARENA_STASH = 57, S_ARENA_OVER = 58, C_ARENA_ASK = 59;
    /** What a player asks a claw machine ({@link #C_CRANE}): a play (the tokens taken as it starts). */
    public static final int CRANE_PLAY = 1;
    /** What a player asks a pinball table ({@link #C_PINBALL}): a game (the tokens taken as it starts). */
    public static final int PINBALL_PLAY = 1;

    /** Who sent a chat line: a player's id, or the host itself. */
    public static final int FROM_HOST = 0;

    // ------------------------------------------------------------------ the looter-shooter

    /**
     * The looter-shooter as the host keeps it: whether it is open, whether the next run is to be a challenge, the cabinet it is
     * played at, which room its party is in (0: none is on its way), how many are in that room, and who is in it at all: for each
     * place the player's id (0: nobody).
     */
    public record ArenaState(boolean open, boolean challenge, String cabinet, int room, int playing, int[] in) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(64).bool(open).bool(challenge).str(cabinet, 64).i16(room).u8(playing).u8(in.length);
            for (int id : in) w.u8(id);
            return frame(S_ARENA, w);
        }

        public static ArenaState decode(Wire.Reader r) {
            boolean open = r.bool(), challenge = r.bool();
            String cabinet = r.str(64);
            int room = r.u16(), playing = r.u8();
            int[] in = new int[r.u8()];
            if (in.length > MAX_PLAYERS) throw new Wire.Malformed("a room of " + in.length + " places");
            for (int i = 0; i < in.length; i++) in[i] = r.u8();
            return new ArenaState(open, challenge, cabinet, room, playing, in);
        }

        /** The place of player {@code id} in it; -1: they are not in it. */
        public int place(int id) {
            for (int i = 0; i < in.length; i++) if (in[i] == id && id != 0) return i;
            return -1;
        }

        /** How many are in it. */
        public int count() {
            int n = 0;
            for (int id : in) if (id != 0) n++;
            return n;
        }
    }

    public static byte[] arenaPlace(Place p) {
        Wire.Writer w = new Wire.Writer(32);
        p.write(w);
        return frame(S_ARENA_PLACE, w);
    }

    /** What is behind the doors of room {@code visit}, and where a shrine stands in it (null: nowhere). */
    public record ArenaDoors(int visit, List<Door> doors, double[] shrine) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(64).i16(visit).u8(doors.size());
            for (Door d : doors) d.write(w);
            w.bool(shrine != null);
            if (shrine != null) for (double v : shrine) w.f32((float) v);
            return frame(S_ARENA_DOORS, w);
        }

        public static ArenaDoors decode(Wire.Reader r) {
            int visit = r.u16(), n = r.u8();
            List<Door> doors = new ArrayList<>();
            for (int i = 0; i < n; i++) doors.add(Door.read(r));
            return new ArenaDoors(visit, List.copyOf(doors), r.bool() ? new double[]{r.f32(), r.f32(), r.f32(), r.f32()} : null);
        }
    }

    public static byte[] arenaStash(Stash s) {
        Wire.Writer w = new Wire.Writer(128);
        s.write(w);
        return frame(S_ARENA_STASH, w);
    }

    public static byte[] arenaOver(Over o) {
        Wire.Writer w = new Wire.Writer(512);
        o.write(w);
        return frame(S_ARENA_OVER, w);
    }

    /** What a player asks of their chest at home ({@code shooter/Run}: {@code SEND_GUN} and so on), and which. */
    public static byte[] arenaAsk(int what, int which) {
        return frame(C_ARENA_ASK, new Wire.Writer(4).u8(what).u8(which));
    }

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

    // ------------------------------------------------------------------ signing in

    /** How a player answers the host's sign-in: with an account they have, or a new one. */
    public static final int SIGN_IN = 0, CREATE = 1;
    /** Why a sign-in was turned down (the player may try again). */
    public static final int NO_ACCOUNT = 1, WRONG_PIN = 2, LOCKED = 3, TAKEN = 4, BAD_NAME = 5, BAD_PIN = 6,
            IN_USE = 7;
    /** The most PINs a connection may try before the host lets it go. */
    public static final int SIGN_IN_TRIES = 8;

    /** The host asks the player to sign in: where they are, its version, and its key for sealing the PIN. */
    public record SignInPrompt(String lobby, String version, byte[] key, int triesLeft) {
        public byte[] encode() {
            return frame(S_SIGN_IN, new Wire.Writer(160).str(lobby, MAX_NAME * 4 + 20).str(version, 64).blob(key)
                    .u8(triesLeft));
        }

        public static SignInPrompt decode(Wire.Reader r) {
            return new SignInPrompt(r.str(MAX_NAME * 4 + 20), r.str(64), r.blob(256), r.u8());
        }
    }

    /** The player's answer: sign in or create ({@link #SIGN_IN}, {@link #CREATE}), the name and PIN sealed. */
    public record SignIn(int mode, byte[] key, byte[] nonce, byte[] box) {
        public byte[] encode() {
            return frame(C_SIGN_IN, new Wire.Writer(200).u8(mode).blob(key).blob(nonce).blob(box));
        }

        public static SignIn decode(Wire.Reader r) {
            return new SignIn(r.u8(), r.blob(256), r.blob(64), r.blob(512));
        }
    }

    /** A sign-in turned down: why (one of {@link #NO_ACCOUNT} ...), in words, and the tries left. */
    public record SignInFailed(int code, String why, int triesLeft) {
        public byte[] encode() {
            return frame(S_SIGN_IN_FAILED, new Wire.Writer(200).u8(code).str(why, MAX_TEXT).u8(triesLeft));
        }

        public static SignInFailed decode(Wire.Reader r) {
            return new SignInFailed(r.u8(), r.str(MAX_TEXT), r.u8());
        }
    }

    // ------------------------------------------------------------------ tokens

    /** What a wallet message is about. */
    public static final int WALLET_BALANCE = 0, WALLET_DAILY = 1, WALLET_STAKE = 2, WALLET_REWARD = 3,
            WALLET_UNLOCK = 4, WALLET_PRIZE = 5, WALLET_JUKEBOX = 6, WALLET_GIFT = 7;

    /** What the player's account has now, what changed and why (a toast says so). */
    public record Wallet(long tokens, long tickets, int prizes, long tokensChange, long ticketsChange,
                         int prizesChange, int kind, String why) {
        public byte[] encode() {
            return frame(S_WALLET, new Wire.Writer(96).i64(tokens).i64(tickets).i32(prizes).i64(tokensChange)
                    .i64(ticketsChange).i32(prizesChange).u8(kind).str(why, MAX_TEXT));
        }

        public static Wallet decode(Wire.Reader r) {
            return new Wallet(r.i64(), r.i64(), r.i32(), r.i64(), r.i64(), r.i32(), r.u8(), r.str(MAX_TEXT));
        }
    }

    // ------------------------------------------------------------------ cosmetics

    /** The most unlock ids a list carries (far more than there are). */
    public static final int MAX_UNLOCKS = 400;

    /**
     * What the player owns ({@code tokens/Unlockables} ids, a pet's breed as
     * {@code pet_puppy:3}), whether the host's override shows them everything,
     * and their first and second places so far (for the prize nameplates).
     */
    public record Unlocks(boolean override, int firsts, int seconds, List<String> ids) {
        public byte[] encode() {
            int n = Math.min(MAX_UNLOCKS, ids.size());
            Wire.Writer w = new Wire.Writer(32 + n * 24).u8(override ? 1 : 0).i32(firsts).i32(seconds).i16(n);
            for (int i = 0; i < n; i++) w.str(ids.get(i), 64);
            return frame(S_UNLOCKS, w);
        }

        public static Unlocks decode(Wire.Reader r) {
            boolean override = (r.u8() & 1) != 0;
            int firsts = r.i32(), seconds = r.i32(), n = r.u16();
            if (n > MAX_UNLOCKS) throw new Wire.Malformed("too many unlocks");
            List<String> ids = new ArrayList<>(n);
            for (int i = 0; i < n; i++) ids.add(r.str(64));
            return new Unlocks(override, firsts, seconds, ids);
        }
    }

    /** Unlock {@code id} at the prize counter (adopt another of a pet). */
    public static byte[] unlock(String id) {
        return frame(C_UNLOCK, new Wire.Writer(72).str(id, 64));
    }

    /** What is done to a pet: stroked, or given a treat. */
    public static final int PET_STROKE = 1, PET_FEED = 2;

    /** Player {@code by} pets (or feeds) the pet of player {@code owner}. */
    public record PetAction(int owner, int by, int action) {
        public byte[] encode() {
            return frame(S_PET, new Wire.Writer(8).u8(owner).u8(by).u8(action));
        }

        public static PetAction decode(Wire.Reader r) {
            return new PetAction(r.u8(), r.u8(), r.u8());
        }
    }

    /** The player asks to pet (or feed) the pet of player {@code owner}. */
    public static byte[] pet(int owner, int action) {
        return frame(C_PET, new Wire.Writer(8).u8(owner).u8(action));
    }

    // ------------------------------------------------------------------ the jukebox

    /** What a player asks of the jukebox: to look at it (its folder read again), to play a song, to skip the one playing. */
    public static final int JUKEBOX_LOOK = 0, JUKEBOX_PLAY = 1, JUKEBOX_SKIP = 2;
    /** The most of the queue one message tells (the rest are counted). */
    public static final int JUKEBOX_SHOWN = 30;

    /** Ask the jukebox: {@code action}; the song's id (to play it); the number of the song playing (to skip it). */
    public static byte[] jukebox(int action, String id, int number) {
        return frame(C_JUKEBOX, new Wire.Writer(16 + Jukebox.MAX_ID).u8(action).str(id, Jukebox.MAX_ID).i32(number));
    }

    /** A song as the host lists it: where its file is in the sound folder, its title, its length, the arcade's own or not. */
    public record JukeboxSong(String id, String title, float seconds, boolean house) {}

    /** A page of the jukebox's songs: the whole list is {@code total} long, and these start at {@code from}. */
    public record JukeboxSongs(int total, int from, List<JukeboxSong> songs) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(64 + songs.size() * 64).i16(total).i16(from).u8(songs.size());
            for (JukeboxSong s : songs) {
                w.str(s.id, Jukebox.MAX_ID).str(s.title, Jukebox.MAX_TITLE).f32(s.seconds).bool(s.house);
            }
            return frame(S_JUKEBOX_SONGS, w);
        }

        public static JukeboxSongs decode(Wire.Reader r) {
            int total = r.u16(), from = r.u16(), n = r.u8();
            if (total > Jukebox.MAX_SONGS || from + n > total) throw new Wire.Malformed("a jukebox page out of place");
            List<JukeboxSong> songs = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                songs.add(new JukeboxSong(r.str(Jukebox.MAX_ID), r.str(Jukebox.MAX_TITLE), r.f32(), r.bool()));
            }
            return new JukeboxSongs(total, from, songs);
        }
    }

    /** Every song the jukebox has, as pages that each fit in a frame (one, empty, when it has none). */
    public static List<byte[]> jukeboxSongs(List<JukeboxSong> all) {
        List<byte[]> pages = new ArrayList<>();
        int from = 0;
        do {
            List<JukeboxSong> page = new ArrayList<>();
            int bytes = 0;
            while (from + page.size() < all.size() && page.size() < 255) {
                JukeboxSong s = all.get(from + page.size());
                int n = 16 + Wire.utf8Length(s.id()) + Wire.utf8Length(s.title());
                if (bytes + n > 40_000 && !page.isEmpty()) break;
                page.add(s);
                bytes += n;
            }
            pages.add(new JukeboxSongs(all.size(), from, page).encode());
            from += page.size();
        } while (from < all.size());
        return pages;
    }

    /** A song in the jukebox's queue (or playing), as everyone is told: its number in line, the song, who paid. */
    public record JukeboxEntry(int number, String id, String title, float seconds, int by, String byName) {
        void write(Wire.Writer w) {
            w.i32(number).str(id, Jukebox.MAX_ID).str(title, Jukebox.MAX_TITLE).f32(seconds).u8(by)
                    .str(byName, MAX_NAME * 4);
        }

        static JukeboxEntry read(Wire.Reader r) {
            return new JukeboxEntry(r.i32(), r.str(Jukebox.MAX_ID), r.str(Jukebox.MAX_TITLE), r.f32(), r.u8(),
                    r.str(MAX_NAME * 4));
        }
    }

    /**
     * The jukebox now: the song playing (null: none) and how many seconds in
     * (below 0: it starts in that long), then the queue, next first - the
     * first {@link #JUKEBOX_SHOWN} of {@code waiting}.
     */
    public record JukeboxState(JukeboxEntry playing, float elapsed, int waiting, List<JukeboxEntry> queue) {
        public byte[] encode() {
            int n = Math.min(JUKEBOX_SHOWN, queue.size());
            Wire.Writer w = new Wire.Writer(256 + n * 128).bool(playing != null);
            if (playing != null) playing.write(w);
            w.f32(elapsed).i16(Math.max(waiting, n)).u8(n);
            for (int i = 0; i < n; i++) queue.get(i).write(w);
            return frame(S_JUKEBOX, w);
        }

        public static JukeboxState decode(Wire.Reader r) {
            JukeboxEntry playing = r.bool() ? JukeboxEntry.read(r) : null;
            float elapsed = r.f32();
            int waiting = r.u16(), n = r.u8();
            if (n > JUKEBOX_SHOWN || n > waiting) throw new Wire.Malformed("too many songs in the jukebox's queue");
            List<JukeboxEntry> queue = new ArrayList<>(n);
            for (int i = 0; i < n; i++) queue.add(JukeboxEntry.read(r));
            return new JukeboxState(playing, elapsed, waiting, queue);
        }
    }

    /** One player at a cabinet, as everyone is told: their wager, how they stand, and what the round gave them. */
    public record Seat(int id, long wager, boolean ready, boolean playing, boolean forfeited, long staked, int place,
                       int shown, long tokens, long tickets, int prizes) {}

    /** How a cabinet's game stands: its phase ({@code Match.Phase}), seconds left in it, and who is there. */
    public record MatchState(String cabinet, String label, String game, String title, String blurb, int phase,
                             double left, int players, int round, List<Seat> seats) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(256 + seats.size() * 48).str(cabinet, 64).str(label, 120).str(game, 64)
                    .str(title, 120).str(blurb, MAX_TEXT).u8(phase)
                    .i16((int) Math.round(Math.max(0, Math.min(655, left)) * 100)).u8(players).i32(round)
                    .u8(seats.size());
            for (Seat s : seats) {
                w.u8(s.id).i64(s.wager).u8((s.ready ? 1 : 0) | (s.playing ? 2 : 0) | (s.forfeited ? 4 : 0))
                        .i64(s.staked).u8(s.place).i32(s.shown).i64(s.tokens).i64(s.tickets).i16(s.prizes);
            }
            return frame(S_MATCH, w);
        }

        public static MatchState decode(Wire.Reader r) {
            String cabinet = r.str(64), label = r.str(120), game = r.str(64), title = r.str(120), blurb = r.str(MAX_TEXT);
            int phase = r.u8();
            double left = r.u16() / 100.0;
            int players = r.u8(), round = r.i32(), n = r.u8();
            if (n > MAX_PLAYERS) throw new Wire.Malformed("too many at one cabinet");
            List<Seat> seats = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int id = r.u8();
                long wager = r.i64();
                int flags = r.u8();
                seats.add(new Seat(id, wager, (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0, r.i64(), r.u8(),
                        r.i32(), r.i64(), r.i64(), r.u16()));
            }
            return new MatchState(cabinet, label, game, title, blurb, phase, left, players, round, seats);
        }
    }

    // ------------------------------------------------------------------ the casino's tables

    /**
     * What a player asks of a table ({@link #table}): sit down (in the chair nearest them), get up, be ready or
     * not, more time on their turn.
     */
    public static final int TABLE_SIT = 10, TABLE_LEAVE = 11, TABLE_READY = 12, TABLE_NOT_READY = 13,
            TABLE_MORE_TIME = 14;
    // (and a move in the hand: casino/Holdem's FOLD 1, CHECK 2, CALL 3, RAISE 4 to the amount, ALL_IN 5)

    /** A player's ask of table {@code id}: one of {@link #TABLE_SIT}..., or a move in the hand with its amount. */
    public static byte[] table(String id, int action, long amount) {
        return frame(C_TABLE, new Wire.Writer(80).str(id, 64).u8(action).i64(amount));
    }

    /** A seat's flags in a {@link TableSeat}. */
    public static final int SEAT_READY = 1, SEAT_IN_HAND = 2, SEAT_FOLDED = 4, SEAT_ALL_IN = 8, SEAT_LEFT = 16,
            SEAT_SHOWN = 32, SEAT_WINNER = 64, SEAT_CAN_RAISE = 128;

    /**
     * One taken seat at a table: which ({@code index}, 0-8), who ({@code player}), how they stand
     * ({@code flags}: {@link #SEAT_READY}...), their bet this round and all they put in this hand, the
     * tokens they have (what they can still bet), their two cards ({@code casino/Cards}: hidden but
     * to them, until shown), what they last did and how much, at the end what they won and their
     * hand ({@code casino/HandRank}, -1: none shown), and how many more times this hand they may ask
     * for more time on their turn.
     */
    public record TableSeat(int index, int player, int flags, long bet, long put, long tokens, int card0, int card1,
                            int last, long lastAmount, long won, int hand, int more) {
        public boolean has(int flag) {
            return (flags & flag) != 0;
        }
    }

    /** A pot at the showdown: how much, and the seats that won it (a bit each). */
    public record TablePot(long amount, int winners) {}

    /**
     * How a table stands, as one player is told it: its blinds, its phase ({@code Holdem.Phase}) and
     * the betting round, seconds left (of the countdown, the turn, the results) and the turn's whole
     * length (its clock's full circle), whether the next cards are on their way, the hand's number, the
     * button's seat and whose turn it is (-1: nobody's), the bet to match and the least raise, the pot,
     * the cards on the table, the seats taken, what just happened, and at the end the pots and who won
     * them.
     */
    public record TableState(String id, String label, long small, long big, int phase, int street, double left,
                             double turn, boolean dealing, int hand, int button, int actor, long currentBet,
                             long minRaiseTo, long pot, int[] board, List<TableSeat> seats, String news,
                             List<TablePot> pots) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(256 + seats.size() * 64).str(id, 64).str(label, 120).i64(small).i64(big)
                    .u8(phase).u8(street).i16(seconds(left)).i16(seconds(turn))
                    .bool(dealing).i32(hand).u8(button + 1).u8(actor + 1).i64(currentBet).i64(minRaiseTo).i64(pot)
                    .u8(board.length);
            for (int c : board) w.u8(c);
            w.u8(seats.size());
            for (TableSeat s : seats) {
                w.u8(s.index).u8(s.player).u8(s.flags).i64(s.bet).i64(s.put).i64(s.tokens).u8(s.card0).u8(s.card1)
                        .u8(s.last).i64(s.lastAmount).i64(s.won).i32(s.hand).u8(Math.max(0, Math.min(255, s.more)));
            }
            w.str(news, MAX_TEXT).u8(pots.size());
            for (TablePot p : pots) w.i64(p.amount).i16(p.winners);
            return frame(S_TABLE, w);
        }

        public static TableState decode(Wire.Reader r) {
            String id = r.str(64), label = r.str(120);
            long small = r.i64(), big = r.i64();
            int phase = r.u8(), street = r.u8();
            double left = r.u16() / 100.0, turn = r.u16() / 100.0;
            boolean dealing = r.bool();
            int hand = r.i32(), button = r.u8() - 1, actor = r.u8() - 1;
            long currentBet = r.i64(), minRaise = r.i64(), pot = r.i64();
            int nb = r.u8();
            if (nb > 5) throw new Wire.Malformed("more than five cards on a table");
            int[] board = new int[nb];
            for (int i = 0; i < nb; i++) board[i] = r.u8();
            int n = r.u8();
            if (n > 9) throw new Wire.Malformed("more than nine at a table");
            List<TableSeat> seats = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                seats.add(new TableSeat(r.u8(), r.u8(), r.u8(), r.i64(), r.i64(), r.i64(), r.u8(), r.u8(), r.u8(),
                        r.i64(), r.i64(), r.i32(), r.u8()));
            }
            String news = r.str(MAX_TEXT);
            int np = r.u8();
            if (np > 9) throw new Wire.Malformed("more than nine pots");
            List<TablePot> pots = new ArrayList<>(np);
            for (int i = 0; i < np; i++) pots.add(new TablePot(r.i64(), r.u16()));
            return new TableState(id, label, small, big, phase, street, left, turn, dealing, hand, button, actor,
                    currentBet, minRaise, pot, board, seats, news, pots);
        }

        /** Seconds as the wire carries them: hundredths, up to 655 s. */
        static int seconds(double s) {
            return (int) Math.round(Math.max(0, Math.min(655, s)) * 100);
        }

        /** The seat {@code player} sits in, or null. */
        public TableSeat seatOf(int player) {
            for (TableSeat s : seats) if (s.player == player && !s.has(SEAT_LEFT)) return s;
            return null;
        }

        /** Seat {@code index}, or null when nobody sits there. */
        public TableSeat seat(int index) {
            for (TableSeat s : seats) if (s.index == index) return s;
            return null;
        }
    }

    // ------------------------------------------------------------------ the casino's roulette tables

    /**
     * What a player asks of a roulette table ({@link #wheel}), besides sitting down and getting up (which go as
     * at any table: {@link #table} with {@link #TABLE_SIT} or {@link #TABLE_LEAVE}): chips on a spot, taken off it
     * again, all theirs taken back, the same bets as last spin, every bet doubled, done betting (or not after
     * all), more time on the clock.
     */
    public static final int WHEEL_BET = 1, WHEEL_TAKE = 2, WHEEL_CLEAR = 3, WHEEL_SAME_AGAIN = 4, WHEEL_DOUBLE = 5,
            WHEEL_DONE = 6, WHEEL_NOT_DONE = 7, WHEEL_MORE_TIME = 8;

    /**
     * A player's ask of roulette table {@code id}: {@code action} ({@link #WHEEL_BET}...) on {@code spot}
     * ({@code casino/Wheel}'s spots) with {@code amount}, numbered {@code ask} by their game (the host says
     * which it has heard, so a player's own chips show the moment they put them down, and go again if the host
     * says no).
     */
    public static byte[] wheel(String id, int action, int spot, long amount, int ask) {
        return frame(C_WHEEL, new Wire.Writer(96).str(id, 64).u8(action).u8(spot).i64(amount).i16(ask));
    }

    /** A stool's flags in a {@link WheelSeat}. */
    public static final int WSEAT_DONE = 1, WSEAT_LEFT = 2, WSEAT_WINNER = 4;

    /** The most spots one player may have chips on at once (as {@code casino/Roulette} keeps it). */
    public static final int WHEEL_MOST_BETS = 40;

    /** Chips on the layout: on which spot ({@code casino/Wheel}), how many tokens. */
    public record WheelBet(int spot, long amount) {}

    /**
     * One taken stool at a roulette table: which ({@code index}, 0-4), who ({@code player}), how they stand
     * ({@code flags}: {@link #WSEAT_DONE}...), the tokens they have, what the spin gave back, how many more times
     * this spin they may ask for more time, the last of their game's asks the host has heard, what the same bets
     * as last spin would take (0: none), and their chips on the layout, in the order put down.
     */
    public record WheelSeat(int index, int player, int flags, long tokens, long won, int more, int heard,
                            long again, List<WheelBet> bets) {
        public boolean has(int flag) {
            return (flags & flag) != 0;
        }

        /** All they have down. */
        public long staked() {
            long n = 0;
            for (WheelBet b : bets) n += b.amount();
            return n;
        }

        /** Their chips on {@code spot} (0: none). */
        public long on(int spot) {
            for (WheelBet b : bets) if (b.spot() == spot) return b.amount();
            return 0;
        }
    }

    /**
     * How a roulette table stands (the same for everyone: nothing at it is hidden): the least bet and the most on
     * one spot, its phase ({@code casino/Roulette.Phase}), the seconds left (of the clock, the spin, the
     * results) and the clock's whole length, the spin's number, the pocket its ball lands in (-1: no spin yet)
     * and the seed its look is worked out from ({@code casino/Spin}), the last numbers (the newest first), the
     * stools taken, what just happened.
     */
    public record WheelState(String id, String label, long least, long most, int phase, double left, double length,
                             int spin, int result, int seed, int[] history, List<WheelSeat> seats, String news) {
        public byte[] encode() {
            int n = 0;
            for (WheelSeat s : seats) n += s.bets.size();
            Wire.Writer w = new Wire.Writer(256 + seats.size() * 48 + n * 6).str(id, 64).str(label, 120).i64(least)
                    .i64(most).u8(phase).i16(TableState.seconds(left)).i16(TableState.seconds(length)).i32(spin)
                    .u8(result + 1).i32(seed).u8(history.length);
            for (int h : history) w.u8(h);
            w.u8(seats.size());
            for (WheelSeat s : seats) {
                w.u8(s.index).u8(s.player).u8(s.flags).i64(s.tokens).i64(s.won).u8(Math.max(0, Math.min(255, s.more)))
                        .i16(s.heard).i64(s.again).u8(s.bets.size());
                for (WheelBet b : s.bets) w.u8(b.spot).i32((int) Math.min(Integer.MAX_VALUE, b.amount));
            }
            w.str(news, MAX_TEXT);
            return frame(S_WHEEL, w);
        }

        public static WheelState decode(Wire.Reader r) {
            String id = r.str(64), label = r.str(120);
            long least = r.i64(), most = r.i64();
            int phase = r.u8();
            double left = r.u16() / 100.0, length = r.u16() / 100.0;
            int spin = r.i32(), result = r.u8() - 1, seed = r.i32();
            int nh = r.u8();
            if (nh > 40) throw new Wire.Malformed("too long a list of numbers");
            int[] history = new int[nh];
            for (int i = 0; i < nh; i++) history[i] = r.u8();
            int n = r.u8();
            if (n > 9) throw new Wire.Malformed("more than nine at a roulette table");
            List<WheelSeat> seats = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int index = r.u8(), player = r.u8(), flags = r.u8();
                long tokens = r.i64(), won = r.i64();
                int more = r.u8(), heard = r.u16();
                long again = r.i64();
                int nb = r.u8();
                if (nb > WHEEL_MOST_BETS) throw new Wire.Malformed("too many bets on one stool");
                List<WheelBet> bets = new ArrayList<>(nb);
                for (int b = 0; b < nb; b++) bets.add(new WheelBet(r.u8(), r.i32() & 0xFFFFFFFFL));
                seats.add(new WheelSeat(index, player, flags, tokens, won, more, heard, again, List.copyOf(bets)));
            }
            String news = r.str(MAX_TEXT);
            return new WheelState(id, label, least, most, phase, left, length, spin, result, seed, history,
                    List.copyOf(seats), news);
        }

        /** The stool {@code player} sits on (not got up from), or null. */
        public WheelSeat seatOf(int player) {
            for (WheelSeat s : seats) if (s.player == player && !s.has(WSEAT_LEFT)) return s;
            return null;
        }

        /** Stool {@code index}, or null when nobody sits there. */
        public WheelSeat seat(int index) {
            for (WheelSeat s : seats) if (s.index == index) return s;
            return null;
        }
    }

    // ------------------------------------------------------------------ the casino's slot machines

    /**
     * What a player asks of a slot machine ({@link #slot}), besides sitting down and getting up (which go as at any
     * table: {@link #table} with {@link #TABLE_SIT} or {@link #TABLE_LEAVE}): a pull of the handle.
     */
    public static final int SLOT_SPIN = 1;

    /**
     * A player's ask of slot machine {@code id}: {@code action} ({@link #SLOT_SPIN}) with {@code lines} lines at
     * {@code lineBet} tokens each, numbered {@code ask} by their game (the host says which it has heard).
     */
    public static byte[] slot(String id, int action, long lineBet, int lines, int ask) {
        return frame(C_SLOT, new Wire.Writer(96).str(id, 64).u8(action).i64(lineBet).u8(lines).i16(ask));
    }

    /**
     * How a slot machine stands (the same for everyone): its theme ({@code casino/Reels.THEMES}), the least and the
     * most on a line, its phase ({@code casino/Slots.Phase}), the seconds left of the spin and its whole length, the
     * spin's number, where the reels stood before it and where they stop, who plays it (0: nobody) and whether they
     * got up while it turns, their tokens, the line's bet and the lines played, what the spin paid once it has
     * landed, the player's spins since they sat down, the last of their game's asks the host has heard, what just
     * happened.
     */
    public record SlotState(String id, String label, int theme, long least, long most, int phase, double left,
                            double length, int spin, int[] from, int[] stops, int player, boolean gone, long tokens,
                            long lineBet, int lines, long won, int played, int heard, String news) {
        public SlotState {
            if (from.length != 3 || stops.length != 3) throw new IllegalArgumentException("three reels");
            from = from.clone();
            stops = stops.clone();
        }

        @Override
        public int[] from() {
            return from.clone();
        }

        @Override
        public int[] stops() {
            return stops.clone();
        }

        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(256).str(id, 64).str(label, 120).u8(theme).i64(least).i64(most).u8(phase)
                    .i16(TableState.seconds(left)).i16(TableState.seconds(length)).i32(spin);
            for (int f : from) w.u8(f);
            for (int s : stops) w.u8(s);
            w.u8(player).bool(gone).i64(tokens).i64(lineBet).u8(lines).i64(won).i32(played).i16(heard)
                    .str(news, MAX_TEXT);
            return frame(S_SLOT, w);
        }

        public static SlotState decode(Wire.Reader r) {
            String id = r.str(64), label = r.str(120);
            int theme = r.u8();
            long least = r.i64(), most = r.i64();
            int phase = r.u8();
            double left = r.u16() / 100.0, length = r.u16() / 100.0;
            int spin = r.i32();
            int[] from = {r.u8(), r.u8(), r.u8()}, stops = {r.u8(), r.u8(), r.u8()};
            int player = r.u8();
            boolean gone = r.bool();
            long tokens = r.i64(), lineBet = r.i64();
            int lines = r.u8();
            if (lines < 1 || lines > 5) throw new Wire.Malformed(lines + " lines on a slot machine");
            long won = r.i64();
            int played = r.i32(), heard = r.u16();
            String news = r.str(MAX_TEXT);
            return new SlotState(id, label, theme, least, most, phase, left, length, spin, from, stops, player, gone,
                    tokens, lineBet, lines, won, played, heard, news);
        }

        /** Whether {@code id} plays it (and has not got up). */
        public boolean playedBy(int id) {
            return id > 0 && player == id && !gone;
        }
    }

    // ------------------------------------------------------------------ the casino's blackjack tables

    /**
     * What a player asks of a blackjack table ({@link #blackjack}), besides sitting down and getting up (which go as
     * at any table: {@link #table} with {@link #TABLE_SIT} or {@link #TABLE_LEAVE}): the bet in their circle (the
     * amount: 0 takes it up), ready for the deal (or not after all), more time on the clock, insurance (amount 1:
     * yes, 0: no), and the moves on their turn - hit, stand, double, split.
     */
    public static final int BJ_BET = 1, BJ_DONE = 2, BJ_NOT_DONE = 3, BJ_MORE_TIME = 4, BJ_INSURE = 5, BJ_HIT = 6,
            BJ_STAND = 7, BJ_DOUBLE = 8, BJ_SPLIT = 9;

    /**
     * A player's ask of blackjack table {@code id}: {@code action} ({@link #BJ_BET}...) with {@code amount}, for
     * their hand {@code hand} as it was with {@code cards} cards (so a press for a hand already moved on from, or
     * a second press of Hit, is let go), numbered {@code ask} by their game (the host says which it has heard, so
     * their own bet shows the moment it goes down).
     */
    public static byte[] blackjack(String id, int action, long amount, int hand, int cards, int ask) {
        return frame(C_BLACKJACK, new Wire.Writer(96).str(id, 64).u8(action).i64(amount).u8(hand).u8(cards).i16(ask));
    }

    /** A stool's flags in a {@link BlackjackSeat}. */
    public static final int BJS_DONE = 1, BJS_LEFT = 2, BJS_ANSWERED = 4, BJS_INSURANCE_LOST = 8, BJS_WINNER = 16;
    /** A hand's flags in a {@link BlackjackHand}. */
    public static final int BJH_DOUBLED = 1, BJH_SPLIT = 2, BJH_SPLIT_ACES = 4, BJH_DONE = 8;
    /** The dealer's flags in a {@link BlackjackState}: the card face down turned over; a blackjack (once it is). */
    public static final int BJD_SHOWN = 1, BJD_BLACKJACK = 2;
    /** The most cards a hand (or the dealer's) can be sent with, and the most hands a player can split into. */
    public static final int BJ_MOST_CARDS = 16, BJ_MOST_HANDS = 4;

    /**
     * One of a player's hands: what is bet on it, how it stands ({@code flags}: {@link #BJH_DOUBLED}...), how it
     * came out ({@code casino/Blackjack.PENDING}...) and what it gave back, and its cards.
     */
    public record BlackjackHand(long bet, int flags, int result, long won, int[] cards) {
        public BlackjackHand {
            cards = cards.clone();
        }

        @Override
        public int[] cards() {
            return cards.clone();
        }

        public boolean has(int flag) {
            return (flags & flag) != 0;
        }

        /** How many cards it holds. */
        public int size() {
            return cards.length;
        }

        /** Its {@code i}-th card. */
        public int card(int i) {
            return cards[i];
        }
    }

    /**
     * One taken stool at a blackjack table: which ({@code index}, 0-6, 0 first base), who ({@code player}), how they
     * stand ({@code flags}: {@link #BJS_DONE}...), the tokens they have, the bet in their circle before the deal
     * and the first bet of the last round they played (Same bet's), their insurance, what the round gave back,
     * how many more times this round they may ask for more time, the last of their game's asks the host has
     * heard, and their hands (none: not dealt in).
     */
    public record BlackjackSeat(int index, int player, int flags, long tokens, long bet, long last, long insurance,
                                long won, int more, int heard, List<BlackjackHand> hands) {
        public boolean has(int flag) {
            return (flags & flag) != 0;
        }

        /** Whether they were dealt into the round. */
        public boolean in() {
            return !hands.isEmpty();
        }

        /** All they have down: the bet in the circle, every hand's bet, and the insurance while it stands. */
        public long staked() {
            long n = bet + (has(BJS_INSURANCE_LOST) ? 0 : insurance);
            for (BlackjackHand h : hands) n += h.bet();
            return n;
        }
    }

    /**
     * How a blackjack table stands (the same for everyone: only the dealer's second card is hidden until it is
     * turned over): the least and the most bet, its phase ({@code casino/Blackjack.Phase}), the seconds left of
     * the clock running and its whole length, the round's number, the cards left in the shoe and how many it
     * holds, whether the dealer is shuffling, the dealer's cards and flags ({@link #BJD_SHOWN}...), whose turn it
     * is (the stool, -1: nobody's, and which of their hands), the stools taken, what just happened.
     */
    public record BlackjackState(String id, String label, long least, long most, int phase, double left,
                                 double length, int round, int shoeLeft, int shoeSize, boolean shuffling,
                                 int[] dealer, int dealerFlags, int actor, int actorHand, List<BlackjackSeat> seats,
                                 String news) {
        public BlackjackState {
            dealer = dealer.clone();
        }

        @Override
        public int[] dealer() {
            return dealer.clone();
        }

        public byte[] encode() {
            int n = dealer.length;
            for (BlackjackSeat s : seats) for (BlackjackHand h : s.hands) n += 24 + h.cards.length;
            Wire.Writer w = new Wire.Writer(256 + seats.size() * 64 + n).str(id, 64).str(label, 120).i64(least)
                    .i64(most).u8(phase).i16(TableState.seconds(left)).i16(TableState.seconds(length)).i32(round)
                    .i16(shoeLeft).i16(shoeSize).bool(shuffling).u8(dealer.length);
            for (int c : dealer) w.u8(c);
            w.u8(dealerFlags).u8(actor + 1).u8(actorHand).u8(seats.size());
            for (BlackjackSeat s : seats) {
                w.u8(s.index).u8(s.player).u8(s.flags).i64(s.tokens).i64(s.bet).i64(s.last).i64(s.insurance)
                        .i64(s.won).u8(Math.max(0, Math.min(255, s.more))).i16(s.heard).u8(s.hands.size());
                for (BlackjackHand h : s.hands) {
                    w.i64(h.bet).u8(h.flags).u8(h.result).i64(h.won).u8(h.cards.length);
                    for (int c : h.cards) w.u8(c);
                }
            }
            w.str(news, MAX_TEXT);
            return frame(S_BLACKJACK, w);
        }

        public static BlackjackState decode(Wire.Reader r) {
            String id = r.str(64), label = r.str(120);
            long least = r.i64(), most = r.i64();
            int phase = r.u8();
            double left = r.u16() / 100.0, length = r.u16() / 100.0;
            int round = r.i32(), shoeLeft = r.u16(), shoeSize = r.u16();
            boolean shuffling = r.bool();
            int[] dealer = cards(r);
            int dealerFlags = r.u8(), actor = r.u8() - 1, actorHand = r.u8();
            int n = r.u8();
            if (n > 9) throw new Wire.Malformed("more than nine at a blackjack table");
            List<BlackjackSeat> seats = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int index = r.u8(), player = r.u8(), flags = r.u8();
                long tokens = r.i64(), bet = r.i64(), last = r.i64(), insurance = r.i64(), won = r.i64();
                int more = r.u8(), heard = r.u16();
                int nh = r.u8();
                if (nh > BJ_MOST_HANDS) throw new Wire.Malformed("too many hands on one stool");
                List<BlackjackHand> hands = new ArrayList<>(nh);
                for (int h = 0; h < nh; h++) {
                    long hb = r.i64();
                    int hf = r.u8(), result = r.u8();
                    long hw = r.i64();
                    hands.add(new BlackjackHand(hb, hf, result, hw, cards(r)));
                }
                seats.add(new BlackjackSeat(index, player, flags, tokens, bet, last, insurance, won, more, heard,
                        List.copyOf(hands)));
            }
            String news = r.str(MAX_TEXT);
            return new BlackjackState(id, label, least, most, phase, left, length, round, shoeLeft, shoeSize,
                    shuffling, dealer, dealerFlags, actor, actorHand, List.copyOf(seats), news);
        }

        private static int[] cards(Wire.Reader r) {
            int n = r.u8();
            if (n > BJ_MOST_CARDS) throw new Wire.Malformed("too many cards in a hand");
            int[] out = new int[n];
            for (int i = 0; i < n; i++) out[i] = r.u8();
            return out;
        }

        public boolean dealerHas(int flag) {
            return (dealerFlags & flag) != 0;
        }

        /** The stool {@code player} sits on (not got up from), or null. */
        public BlackjackSeat seatOf(int player) {
            for (BlackjackSeat s : seats) if (s.player == player && !s.has(BJS_LEFT)) return s;
            return null;
        }

        /** Stool {@code index}, or null when nobody sits there. */
        public BlackjackSeat seat(int index) {
            for (BlackjackSeat s : seats) if (s.index == index) return s;
            return null;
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
    /** An air hockey table in a snapshot: its number among the room's ({@code hockey/Table#of}), as the host has it. */
    public record Hockey(int table, Rink rink) {}

    /**
     * A claw machine in a snapshot: its number among the room's ({@code crane/Machine#of}), as the host has it -
     * with its plush, or without them ({@code plush} false: they lie as the snapshot before had them).
     */
    public record ClawMachine(int machine, Crane crane, boolean plush) {
        public ClawMachine(int machine, Crane crane) {
            this(machine, crane, true);
        }
    }

    /**
     * A pinball table in a snapshot: its number among the room's ({@code pinball/PinballTable#of}), as the host has
     * it. A snapshot leaves out a table with no game on most of the time (it stands as the last one had it).
     */
    public record Pin(int table, Pinball pinball) {}

    public record Snapshot(int tick, int ack, List<Entry> players, List<Hockey> hockey, List<ClawMachine> cranes,
                           List<Pin> pinballs) {
        public Snapshot(int tick, int ack, List<Entry> players) {
            this(tick, ack, players, List.of(), List.of(), List.of());
        }

        public Snapshot(int tick, int ack, List<Entry> players, List<Hockey> hockey) {
            this(tick, ack, players, hockey, List.of(), List.of());
        }

        public Snapshot(int tick, int ack, List<Entry> players, List<Hockey> hockey, List<ClawMachine> cranes) {
            this(tick, ack, players, hockey, cranes, List.of());
        }

        public void write(Wire.Writer w) {
            w.i32(tick).i32(ack);
            writeEntries(w, players, hockey, cranes, pinballs);
        }

        public static Snapshot read(Wire.Reader r) {
            int tick = r.i32(), ack = r.i32(), n = r.u8();
            if (n > 255) throw new Wire.Malformed("too many players");
            List<Entry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(new Entry(r.u8(), PlayerState.read(r)));
            List<Hockey> tables = List.of();
            if (r.remaining() > 0) {
                int k = r.u8();
                if (k > 8) throw new Wire.Malformed("too many air hockey tables");
                tables = new ArrayList<>(k);
                for (int i = 0; i < k; i++) tables.add(new Hockey(r.u8(), Rink.read(r)));
            }
            List<ClawMachine> cranes = List.of();
            if (r.remaining() > 0) {
                int k = r.u8();
                if (k > 4) throw new Wire.Malformed("too many claw machines");
                cranes = new ArrayList<>(k);
                for (int i = 0; i < k; i++) {
                    int number = r.u8();
                    Crane c = Crane.read(r);
                    cranes.add(new ClawMachine(number, c, !c.kept()));
                }
            }
            List<Pin> pins = List.of();
            if (r.remaining() > 0) {
                int k = r.u8();
                if (k > 8) throw new Wire.Malformed("too many pinball tables");
                pins = new ArrayList<>(k);
                for (int i = 0; i < k; i++) pins.add(new Pin(r.u8(), Pinball.read(r)));
            }
            return new Snapshot(tick, ack, list, tables, cranes, pins);
        }
    }

    private static void writeEntries(Wire.Writer w, List<Entry> players, List<Hockey> hockey, List<ClawMachine> cranes,
                                     List<Pin> pins) {
        w.u8(players.size());
        for (Entry e : players) {
            w.u8(e.id);
            e.state.write(w);
        }
        w.u8(hockey.size());
        for (Hockey h : hockey) {
            w.u8(h.table());
            h.rink().write(w);
        }
        if (cranes.isEmpty() && pins.isEmpty()) return;
        w.u8(cranes.size());
        for (ClawMachine c : cranes) {
            w.u8(c.machine());
            c.crane().write(w, c.plush());
        }
        if (pins.isEmpty()) return;
        w.u8(pins.size());
        for (Pin p : pins) {
            w.u8(p.table());
            p.pinball().write(w);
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
        return snapshotEntries(players, List.of());
    }

    /** The same, with the air hockey tables as the host has them. */
    public static byte[] snapshotEntries(List<Entry> players, List<Hockey> hockey) {
        return snapshotEntries(players, hockey, List.of());
    }

    /** The same, with the claw machines too. */
    public static byte[] snapshotEntries(List<Entry> players, List<Hockey> hockey, List<ClawMachine> cranes) {
        return snapshotEntries(players, hockey, cranes, List.of());
    }

    /** The same, with the pinball tables too. */
    public static byte[] snapshotEntries(List<Entry> players, List<Hockey> hockey, List<ClawMachine> cranes,
                                         List<Pin> pins) {
        Wire.Writer w = new Wire.Writer(8 + players.size() * (1 + PlayerState.BYTES) + hockey.size() * (1 + Rink.BYTES)
                + cranes.size() * (1 + Crane.bytes(Crane.SLOTS)) + pins.size() * (1 + Pinball.MOST_BYTES));
        writeEntries(w, players, hockey, cranes, pins);
        return w.toBytes();
    }

    /** A player's ask of claw machine {@code id}: {@link #CRANE_PLAY}. */
    public static byte[] crane(String id, int action) {
        return frame(C_CRANE, new Wire.Writer(72).str(id, 64).u8(action));
    }

    /** A player's ask of pinball table {@code id}: {@link #PINBALL_PLAY}. */
    public static byte[] pinball(String id, int action) {
        return frame(C_PINBALL, new Wire.Writer(72).str(id, 64).u8(action));
    }

    /**
     * A high score, on a pinball table ({@code pinball/Pinball}'s) or in the looter-shooter: who, how many points, and there
     * how many {@code rooms} were cleared for it (else 0).
     */
    public record HighScore(String name, int score, int rooms) {}

    /** The longest list of high scores a table keeps. */
    public static final int HIGH_SCORES = 5;

    /**
     * Every pinball table's high scores and the looter-shooter's, by the table's id or its cabinet's, best first
     * ({@link #S_HIGH_SCORES}): sent to a player as they come in, and to everyone whenever one changes.
     */
    public record HighScores(Map<String, List<HighScore>> tables) {
        public byte[] encode() {
            Wire.Writer w = new Wire.Writer(64 + tables.size() * HIGH_SCORES * 40).u8(Math.min(16, tables.size()));
            int n = 0;
            for (var e : tables.entrySet()) {
                if (n++ >= 16) break;
                w.str(e.getKey(), 64);
                List<HighScore> list = e.getValue();
                int k = Math.min(HIGH_SCORES, list.size());
                w.u8(k);
                for (int i = 0; i < k; i++) w.str(list.get(i).name(), MAX_NAME * 4).i32(list.get(i).score()).i16(list.get(i).rooms());
            }
            return frame(S_HIGH_SCORES, w);
        }

        public static HighScores decode(Wire.Reader r) {
            int n = r.u8();
            if (n > 16) throw new Wire.Malformed("high scores of too many games");
            Map<String, List<HighScore>> tables = new LinkedHashMap<>();
            for (int i = 0; i < n; i++) {
                String id = r.str(64);
                int k = r.u8();
                if (k > HIGH_SCORES) throw new Wire.Malformed("too many high scores");
                List<HighScore> list = new ArrayList<>(k);
                for (int j = 0; j < k; j++) list.add(new HighScore(r.str(MAX_NAME * 4), Math.max(0, r.i32()), r.u16()));
                tables.put(id, List.copyOf(list));
            }
            return new HighScores(tables);
        }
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
