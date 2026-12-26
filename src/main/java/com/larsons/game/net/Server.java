package com.larsons.game.net;

import com.larsons.game.GameVersion;
import com.larsons.game.account.Account;
import com.larsons.game.account.Pins;
import com.larsons.game.account.SignInSeal;
import com.larsons.game.account.Vault;
import com.larsons.game.casino.Cards;
import com.larsons.game.casino.Holdem;
import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Blackjack;
import com.larsons.game.casino.Roulette;
import com.larsons.game.casino.Slots;
import com.larsons.game.crane.Crane;
import com.larsons.game.crane.Machine;
import com.larsons.game.crane.Plush;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Emote;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.pinball.PinballTable;
import com.larsons.game.tokens.LuckyDraw;
import com.larsons.game.hockey.AirHockey;
import com.larsons.game.hockey.Rink;
import com.larsons.game.hockey.Table;
import com.larsons.game.shooter.Door;
import com.larsons.game.shooter.Layout;
import com.larsons.game.shooter.Over;
import com.larsons.game.shooter.Paths;
import com.larsons.game.shooter.Place;
import com.larsons.game.shooter.Run;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Stash;
import com.larsons.game.tokens.Match;
import com.larsons.game.tokens.Owned;
import com.larsons.game.tokens.Reward;
import com.larsons.game.tokens.Tokens;
import com.larsons.game.tokens.Unlockables;

import java.io.IOException;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
 * <p><b>Accounts.</b> Nobody is let in without signing in: after the hello
 * (same version of the game, or a kind refusal) the host asks for an account's
 * name and six-digit PIN, or a new account; the accounts live in the host's
 * encrypted {@link Vault}. Checking a PIN is slow on purpose, so it is done on
 * a worker thread, and an account that gets five wrong PINs rests for five
 * minutes. The first sign-in of each day (the host's calendar) brings 50 to
 * 200 tokens.
 *
 * <p><b>Cabinets.</b> At each cabinet a {@link Match} gathers players, takes
 * their wagers, plays its game and pays out by the reward table.
 *
 * <p><b>The casino's tables.</b> Each Texas hold'em table ({@code poker_1}
 * to {@code poker_3} in the casino, with the chairs the room's model marks)
 * is a {@link Holdem} the host deals: a player sitting down is put in the
 * chair nearest them, held there until they get up, and bets their account's
 * tokens straight into the pot. Each player is told how every table stands,
 * with only their own cards face up. Each roulette table ({@code roulette_1}
 * and {@code roulette_2}) is a {@link Roulette} the host spins: the same, a
 * stool of five, each chip taken from the account as it goes down and every
 * winning bet paid as the ball lands. A player who leaves the lobby while the
 * ball is rolling has their bets ride, and is paid all the same ({@link #riders}).
 * Each blackjack table ({@code blackjack_1} to {@code blackjack_4}) is a
 * {@link Blackjack} the host deals from its shoe: seven stools, each bet
 * taken as it goes down and each hand paid against the dealer's at the end
 * of the round; a player who leaves once the cards are out has their hands
 * stand and ride, paid all the same.
 * Each slot machine ({@code slots_01} to {@code slots_32}) is a {@link Slots}
 * for one player on its stool: a pull of the handle takes the bet, the host
 * draws where the reels stop, and the lines that pay are paid as they land
 * (and paid all the same to a player gone by then).
 *
 * <p><b>The jukebox.</b> A token puts a song in the jukebox's queue, and a
 * token skips the one playing ({@link Jukebox}); everyone is told what plays
 * and how far in it is. Its songs are read from the sound folder ({@link
 * #jukeboxFolder}) off the tick thread, and read again (what changed) when
 * someone walks up to it.
 *
 * <p><b>Cosmetics.</b> Tickets unlock cosmetics at the prize counter
 * ({@link Unlockables}), kept with the account; a player's look and emotes
 * are shown only as far as they own them here ({@link Unlockables#strip}).
 * Finishing first or second often enough in rounds with a wager wins the
 * prize nameplates. The host's own game can show its player everything
 * ({@link #override}: 1025 on the number pad).
 *
 * <p><b>Gifts.</b> The host can give tokens and tickets to an account, or to
 * everyone in the lobby, and take them back ({@link #give}); a player in the
 * lobby is told at once, one away when they next join.
 *
 * <p><b>Addresses.</b> A player's internet address is used only while they are
 * connected, never written down - not in the log, not on the host's screen -
 * except in a ban the host places on a player who is in the lobby.
 *
 * <p><b>One thread decides.</b> The connections' own threads only read and
 * write bytes; what they read goes into a queue, and the tick thread takes it
 * from there 60 times a second: it plays each player's inputs through
 * {@link Move} in the order they were made (never more than one a tick on
 * average, so a player cannot move faster by sending faster), then sends every
 * player a snapshot of everyone. Nothing about the lobby is touched by two
 * threads, so nothing needs a lock; the host's screen reads {@link #players},
 * {@link #accounts}, {@link #bans} and {@link #log}, which are copies made for it.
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

    /** One player as the host's screen lists them (their address is not among it: see the class's note). */
    public record PlayerInfo(int id, String name, int pingMs, boolean udp, double seconds, long bytesIn, long bytesOut,
                             long tokens, String cabinet) {}

    /** An account as the host's screen lists it. */
    public record AccountInfo(String name, long tokens, long tickets, int prizes, int games, int wins, String lastSeen,
                              boolean online, boolean pinReset, boolean banned, int unlocks) {}

    /** A ban as the host's screen lists it: which one ({@link #unban} takes it), whose, and why. */
    public record BanInfo(int index, String account, boolean address, String why, String when) {}

    // ------------------------------------------------------------------ events for the tick thread

    private sealed interface Event permits Opened, Message, Closed, Datagram, Command {}

    private record Opened(Link link) implements Event {}

    private record Message(Link link, int type, byte[] body) implements Event {}

    private record Closed(Link link, String why) implements Event {}

    private record Datagram(InetSocketAddress from, byte[] data) implements Event {}

    private record Command(Runnable run) implements Event {}

    /** A connection that has not signed in yet. */
    private static final class Guest {
        final long since = System.nanoTime();
        /** Its hello (null until it says it), and the key its sign-in is sealed for. */
        Protocol.Hello hello;
        KeyPair key;
        int tries = Protocol.SIGN_IN_TRIES;
        /** A PIN of its is being checked off the tick thread. */
        boolean checking;
    }

    /** Someone in the lobby. */
    private static final class Player {
        final int id;
        final Link link;
        final String name;
        final Account account;
        final int token;
        /** The cabinet they sit at (null: none). */
        String cabinet;
        /** The casino table they sit at (null: none), and its chair. */
        String table;
        World.Seat chair;
        final long joined = System.nanoTime();
        final PlayerState state = new PlayerState();
        final ArrayDeque<PlayerInput> pending = new ArrayDeque<>();
        /** The look shown to everyone: what they asked to wear ({@link #wanted}), as far as they own it here. */
        Appearance look;
        /** The look their game sent, the unlockables they have not got still in it (shown once they have). */
        Appearance wanted;
        boolean lookChanged;
        long lookSent;
        /** The newest input received, and the last played (what snapshots acknowledge). */
        int newest = Integer.MIN_VALUE, played = -1;
        PlayerInput last = new PlayerInput();
        /** Inputs that may be played (one more each tick, a few saved up at most). */
        int budget = BUDGET;
        int idle;
        /** Where its UDP packets come from, once it has said hello there; whether it gets ours. */
        volatile InetSocketAddress udp;
        volatile boolean udpOk;
        int pingMs;
        /** Chat lines that may be sent now (one more every couple of seconds); pets petted, jukebox asks likewise. */
        double chatAllowance = 4, petAllowance = 4, jukeboxAllowance = 4;
        /** The host's override (its own player only): every cosmetic shown, none bought. */
        boolean override;
        long lastBytesIn;

        Player(int id, Link link, Account account, int token, Appearance look) {
            this.id = id;
            this.link = link;
            this.name = account.name();
            this.account = account;
            this.token = token;
            this.look = look;
            this.wanted = look;
        }
    }

    /** Inputs a player may have saved up, beyond the one each tick brings. */
    static final int BUDGET = 6;
    /** Inputs kept waiting at most; more means the player's clock runs fast, and the oldest go. */
    static final int MAX_PENDING = 24;
    /** Ticks without any input before the host stands the player still itself (a frozen game). */
    static final int IDLE_TICKS = 30;
    /** Seconds a connection may stay silent, a newcomer may take to say hello, and then to sign in. */
    static final double TIMEOUT = 20, HELLO_TIMEOUT = 10, SIGN_IN_TIMEOUT = 300;
    /** Wrong PINs in a row before an account rests, and for how long (seconds). */
    static final int LOCK_AFTER = 5;
    static final long LOCK_SECONDS = 300;
    /** Bytes a second a player may send before it is taken for a flood. */
    static final long FLOOD = 1 << 20;
    /** The most tokens, and tickets, the host gives or takes back at a time ({@link #give}): a slip's extra zeros stop here. */
    public static final long MAX_GIFT = 1_000_000;
    /** Connections at once, players and newcomers, and newcomers from one address. */
    static final int MAX_CONNECTIONS = Protocol.MAX_PLAYERS + 16, MAX_GUESTS_PER_ADDRESS = 4;
    /** What one is told who knocks while too many others are at the door. */
    public static final String BUSY = "The lobby is busy - try again in a moment.";

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Config config;
    private final World world;
    private final Vault vault;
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

    /** Where PINs are checked (slow on purpose), and where the vault is written: off the tick thread. */
    private final ExecutorService pinWork = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "lobby-pins");
        t.setDaemon(true);
        return t;
    });
    private final ExecutorService vaultWriter = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "lobby-vault");
        t.setDaemon(true);
        return t;
    });
    /** Where the jukebox's folder is read (every song's length, from its file): off the tick thread. */
    private final ExecutorService jukeboxReader = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "lobby-jukebox");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private final Jukebox.Shelf shelf = new Jukebox.Shelf();
    private volatile java.nio.file.Path soundFolder;
    private final AtomicInteger connections = new AtomicInteger();
    private final Match.Bank bank = new Match.Bank() {
        @Override
        public long tokens(int player) {
            Player p = players.get(player);
            return p == null ? 0 : p.account.tokens();
        }

        @Override
        public void stake(int player, long amount, String why) {
            Player p = players.get(player);
            if (p == null || amount <= 0) return;
            p.account.addTokens(-amount);
            wallet(p, -amount, 0, 0, Protocol.WALLET_STAKE, why);
            vaultChanged();
        }

        @Override
        public void pay(int player, int place, long staked, Reward reward, String why) {
            Player p = players.get(player);
            if (p == null) return;
            p.account.addTokens(reward.tokens());
            p.account.addTickets(reward.tickets());
            p.account.addPrizes(reward.prizes());
            p.account.played(staked, place == 1);
            wallet(p, reward.tokens(), reward.tickets(), reward.prizes(), Protocol.WALLET_REWARD, why);
            if (staked > 0 && (place == 1 || place == 2)) {
                // (no wager, no reward: only a round with a wager counts toward the prize nameplates)
                p.account.finished(place);
                prizes(p);
            }
            vaultChanged();
        }
    };

    /** What the accounts do for the casino's tables: a bet taken as it is put in, a pot paid as it is won. */
    private final Holdem.Bank tableBank = new Holdem.Bank() {
        @Override
        public long tokens(int player) {
            Player p = players.get(player);
            return p == null ? 0 : p.account.tokens();
        }

        @Override
        public void take(int player, long amount) {
            Player p = players.get(player);
            if (p == null || amount <= 0) return;
            p.account.addTokens(-amount);
            wallet(p, -amount, 0, 0, Protocol.WALLET_STAKE, "");
            vaultChanged();
        }

        @Override
        public void give(int player, long amount) {
            Player p = players.get(player);
            if (p == null || amount <= 0) return;
            p.account.addTokens(amount);
            wallet(p, amount, 0, 0, Protocol.WALLET_STAKE, "");
            vaultChanged();
        }

        @Override
        public void hand(int player, long put, long won, String why) {
            Player p = players.get(player);
            if (p == null) return;
            if (put > 0) p.account.played(put, won > put);
            if (!why.isBlank()) wallet(p, won - put, 0, 0, Protocol.WALLET_REWARD, why);
            vaultChanged();
        }

        @Override
        public String name(int player) {
            Player p = players.get(player);
            return p == null ? "Someone" : p.name;
        }
    };

    /**
     * A player gone from the lobby while their bets ride a roulette spin (or a slot machine's reels turn): their
     * account, and what they were called.
     */
    private record Rider(Account account, String name) {}

    /**
     * What the accounts do for the roulette tables: as for the poker tables, and for a player who left the lobby
     * while the ball was rolling too ({@link #riders}) - their account paid, and told if they are back already.
     */
    private final Holdem.Bank wheelBank = new Holdem.Bank() {
        @Override
        public long tokens(int player) {
            Account a = accountOf(player);
            return a == null ? 0 : a.tokens();
        }

        @Override
        public void take(int player, long amount) {
            Account a = accountOf(player);
            if (a == null || amount <= 0) return;
            a.addTokens(-amount);
            Player p = playerWith(a);
            if (p != null) wallet(p, -amount, 0, 0, Protocol.WALLET_STAKE, "");
            vaultChanged();
        }

        @Override
        public void give(int player, long amount) {
            Account a = accountOf(player);
            if (a == null || amount <= 0) return;
            a.addTokens(amount);
            Player p = playerWith(a);
            if (p != null) wallet(p, amount, 0, 0, Protocol.WALLET_STAKE, "");
            vaultChanged();
        }

        @Override
        public void hand(int player, long put, long won, String why) {
            Account a = accountOf(player);
            if (a == null) return;
            if (put > 0) a.played(put, won > put);
            Player p = playerWith(a);
            if (p != null && !why.isBlank()) wallet(p, won - put, 0, 0, Protocol.WALLET_REWARD, why);
            vaultChanged();
        }

        @Override
        public String name(int player) {
            Player p = players.get(player);
            if (p != null) return p.name;
            Rider r = riders.get(player);
            return r == null ? "Someone" : r.name();
        }
    };

    /** The account of the player with id {@code id} in the lobby, or of one who left it while their bets ride a spin. */
    private Account accountOf(int id) {
        Player p = players.get(id);
        if (p != null) return p.account;
        Rider r = riders.get(id);
        return r == null ? null : r.account();
    }

    /** Who in the lobby is signed in to {@code a}, or null. */
    private Player playerWith(Account a) {
        for (Player p : players.values()) if (p.account == a) return p;
        return null;
    }

    // the tick thread's own
    private final Map<Link, Guest> guests = new HashMap<>();
    private final Map<String, Holdem> tables = new LinkedHashMap<>();
    private final Map<String, Roulette> wheels = new LinkedHashMap<>();
    private final Map<String, Slots> slots = new LinkedHashMap<>();
    private final Map<String, Blackjack> blackjacks = new LinkedHashMap<>();
    /** Roulette tables with news not sent yet; the tick each was last sent on, and in which phase. */
    private final Map<String, int[]> wheelSent = new HashMap<>();
    /** The same for the blackjack tables. */
    private final Map<String, int[]> blackjackSent = new HashMap<>();
    /**
     * Players gone from the lobby while their bets rode a roulette spin, by the id they had: their account (paid
     * what the spin gives them all the same) and name. Their ids are not given to anyone else until it is over.
     */
    private final Map<Integer, Rider> riders = new HashMap<>();
    private final Map<Integer, Player> players = new LinkedHashMap<>();
    private final Map<String, World.Usable> cabinets = new LinkedHashMap<>();
    private final Map<String, Match> matches = new LinkedHashMap<>();
    /** The air hockey tables, by id: each its place, its rink, its game and the match that plays rounds of it. */
    private final Map<String, Hockey> hockey = new LinkedHashMap<>();

    private record Hockey(Table table, Rink rink, AirHockey game, Match match) {}
    /** The claw machines, by id: each its place and the machine; the rooms they are in; snapshots sent. */
    private final Map<String, Claw> cranes = new LinkedHashMap<>();
    private final java.util.Set<Integer> craneRooms = new java.util.HashSet<>();
    private int snapshotsSent;

    private record Claw(Machine machine, Crane crane) {}
    /** The pinball tables, by id: each its place and its table; the rooms they are in. */
    private final Map<String, PinballAt> pinballs = new LinkedHashMap<>();
    private final java.util.Set<Integer> pinballRooms = new java.util.HashSet<>();

    private record PinballAt(PinballTable table, Pinball pinball) {}
    /** The looter-shooter (null: it is not open, or not yet); whether its gatehouse is being made. The UDP thread reads it too. */
    private volatile ArenaHost arena;
    private boolean arenaMaking;
    private volatile boolean arenaWanted, arenaChallenge;
    private volatile Site.Size arenaOnly;
    /** The accounts signed in as the arcade's own bots (with their PIN, {@link Vault#botPin}): no high scores for them. */
    private final java.util.Set<String> botAccounts = new java.util.HashSet<>();
    private final Jukebox jukebox = new Jukebox();
    /** The jukebox's folder is being read; when it was read last (System.nanoTime); what it left out, told once. */
    private boolean jukeboxReading;
    private long jukeboxReadAt = Long.MIN_VALUE / 2;
    private final java.util.Set<String> jukeboxProblems = new java.util.HashSet<>();
    /** Wrong PINs in a row by account, and until when (System.nanoTime) an account rests. */
    private final Map<String, Integer> wrongPins = new HashMap<>();
    private final Map<String, Long> resting = new HashMap<>();
    private volatile Clock clock = Clock.systemDefaultZone();
    private boolean vaultDirty;
    private int tick;
    private int arrivals;
    private boolean stopping;

    // for the host's screen
    private volatile List<PlayerInfo> roster = List.of();
    private volatile List<AccountInfo> accountList = List.of();
    private volatile List<BanInfo> banList = List.of();
    private final Deque<String> log = new ArrayDeque<>();
    private volatile boolean running = true;
    private volatile double tickMs, worstTickMs;
    private final AtomicLong udpIn = new AtomicLong(), udpOut = new AtomicLong();
    private final long started = System.nanoTime();
    private final Thread tickThread;

    private Server(Config config, World world, Vault vault, ServerSocket tcp, DatagramSocket udp) {
        this.config = config;
        this.world = world;
        this.vault = vault;
        this.tcp = tcp;
        this.udp = udp;
        for (World.Usable u : world.usables()) if ("cabinet".equals(u.kind())) cabinets.put(u.id(), u);
        for (Table t : Table.of(world)) {
            Rink rink = new Rink();
            AirHockey game = new AirHockey(rink);
            hockey.put(t.id(), new Hockey(t, rink, game, new Match(t.id(), t.label(), game, random)));
        }
        for (Machine m : Machine.of(world)) {
            cranes.put(m.id(), new Claw(m, Crane.stocked(random)));
            craneRooms.add(world.roomAt(m.x(), m.z()));
        }
        for (PinballTable t : PinballTable.of(world)) {
            pinballs.put(t.id(), new PinballAt(t, new Pinball()));
            pinballRooms.add(world.roomAt(t.x(), t.z()));
        }
        for (World.Usable u : world.usables()) {
            long[] blinds = blinds(u.id());
            if (blinds != null && world.seats(u.id()).size() >= 2) {
                tables.put(u.id(), new Holdem(u.id(), u.label(), blinds[0], blinds[1], random));
            }
            long[] limits = limits(u.id());
            if (limits != null && !world.seats(u.id()).isEmpty()) {
                wheels.put(u.id(), new Roulette(u.id(), u.label(), limits[0], limits[1], random));
            }
            long[] bets = blackjackLimits(u.id());
            if (bets != null && !world.seats(u.id()).isEmpty()) {
                blackjacks.put(u.id(), new Blackjack(u.id(), u.label(), bets[0], bets[1], random));
            }
            long[] lines = slotLimits(u.id());
            if (lines != null && !world.seats(u.id()).isEmpty()) {
                slots.put(u.id(), new Slots(u.id(), u.label(), Reels.themeOf(u.label(), u.id()), lines[0], lines[1],
                        random));
            }
        }
        Wire.Writer w = new Wire.Writer(4096);
        world.write(w);
        worldFrame = Protocol.frame(Protocol.S_WORLD, w);
        tickThread = new Thread(this::run, "lobby-host");
        tickThread.setDaemon(true);
        tickThread.setPriority(Thread.MAX_PRIORITY);
    }

    /** A lobby whose accounts are kept nowhere ({@link Vault#inMemory}): for the tests. */
    public static Server start(Config config, World world) throws IOException {
        return start(config, world, Vault.inMemory());
    }

    /**
     * Open a lobby on {@code config.port} (TCP and UDP, every network the
     * computer is on) with {@code world} as its room and the accounts in
     * {@code vault} (the lobby owns it until it closes, and writes it as it goes).
     *
     * @throws IOException with a message fit to show, when the port cannot be had
     */
    public static Server start(Config config, World world, Vault vault) throws IOException {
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
        Server s = new Server(config, world.quantized(), vault, tcp, udp);
        s.log("Lobby \"" + config.name() + "\" open on port " + config.port()
                + (udp == null ? " (TCP only: UDP port " + config.port() + " is taken, so movement is a little"
                + " less smooth)" : " (TCP and UDP)") + ", Larson's Arcade " + GameVersion.NUMBER + ", "
                + Tokens.count(vault.size(), "account") + ".");
        s.updateAccounts();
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
                link.start("lobby-" + connections.incrementAndGet());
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
                if ((buf[4] & 0xFF) == Protocol.U_ARENA_KEYS) {
                    arenaKeys(buf, n);
                    continue;
                }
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

    /** A player's input in the looter-shooter's room: straight to its own thread, not by way of the lobby's. */
    private void arenaKeys(byte[] buf, int n) {
        ArenaHost a = arena;
        if (a == null || n < 11) return;
        Wire.Reader r = new Wire.Reader(buf, 0, n);
        if (r.i32() != Protocol.MAGIC) return;
        r.u8();
        int id = r.u8(), token = r.i32();
        a.received(id, token, Arrays.copyOfRange(buf, 10, n));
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
        matches();
        hockey();
        cranes();
        pinballs();
        tables();
        wheels();
        blackjacks();
        slots();
        if (!riders.isEmpty()) riders.keySet().removeIf(id -> !riding(id));
        jukebox.update(1.0 / Move.TICK_RATE);
        if (jukebox.takeChanged()) broadcast(jukeboxState().encode(), null);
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
        if (vaultDirty && tick % 30 == 0) saveVault(false);
        if (arenaWanted != (arena != null)) arenaSwitch();
        ArenaHost a = arena;
        if (a != null && tick % 30 == 0 && (a.room() != arenaRoom || a.playing() != arenaPlaying || arenaChallenge != arenaSaid)) broadcast(arenaState().encode(), null);
    }

    // ------------------------------------------------------------------ the looter-shooter

    /** The cabinet the looter-shooter is played at. */
    public static final String ARENA_CABINET = "cabinet_03";

    /** It is to be open, or closed: its gatehouse is made (on another thread: it takes a moment) and whoever waits at the cabinet goes in, or everybody is let out and it goes. */
    private void arenaSwitch() {
        if (!arenaWanted) {
            ArenaHost a = arena;
            clearCabinet(ARENA_CABINET);
            arena = null;
            a.close();
            broadcast(arenaState().encode(), null);
            log(ArenaGame.TITLE + " is closed.");
            return;
        }
        if (arenaMaking) return;
        arenaMaking = true;
        Thread.ofPlatform().daemon().name("arena-making").start(() -> {
            Layout gatehouse = Layout.of(Site.GATEHOUSE);
            Paths.of(gatehouse);
            events.add(new Command(() -> {
                arenaMaking = false;
                if (!arenaWanted || arena != null) return;
                // (whoever plays what all the cabinets play there gets up from it first)
                if (matches.containsKey(ARENA_CABINET)) clearCabinet(ARENA_CABINET);
                arena = new ArenaHost(gatehouse, arenaOnly, party);
                arena.challenge(arenaChallenge);
                broadcast(arenaState().encode(), null);
                for (Player p : players.values()) if (ARENA_CABINET.equals(p.cabinet)) enterArena(p);
                log(ArenaGame.TITLE + " is open at " + cabinetLabel() + ".");
            }));
        });
    }

    /** Everyone gets up from cabinet {@code id}, those in the middle of a round with what they had staked on it. */
    private void clearCabinet(String id) {
        Match m = matches.get(id);
        if (m != null) refund(m);
        for (Player p : players.values()) if (id.equals(p.cabinet)) getUp(p);
        if (m != null) dropMatch(m);
    }

    /** {@code m} is cut short by the host: everyone's stake back. */
    private void refund(Match m) {
        if (m.phase() != Match.Phase.PLAYING) return;
        for (Match.Seat seat : m.seats()) {
            Player p = players.get(seat.player);
            if (p == null || seat.staked <= 0 || seat.forfeited) continue;
            p.account.addTokens(seat.staked);
            wallet(p, seat.staked, 0, 0, Protocol.WALLET_REWARD, "The round at " + m.label() + " was cut short: your wager is back.");
            vaultChanged();
        }
    }

    /** What the looter-shooter's own thread tells of its runs: each is a round at its cabinet. */
    private final Run.Party party = new Run.Party() {
        @Override
        public void setsOut(List<Integer> who) {
            onLobby(() -> {
                Match m = matches.get(ARENA_CABINET);
                if (m != null) m.begin(who, bank);
            });
        }

        @Override
        public void points(Map<Integer, Integer> points, boolean over) {
            onLobby(() -> {
                Match m = matches.get(ARENA_CABINET);
                if (m != null && m.game() instanceof ArenaGame g) g.told(points, over);
            });
        }
    };

    /** Have {@code what} done on the lobby's thread, which alone may touch accounts and matches: at once, if this is it. */
    private void onLobby(Runnable what) {
        if (Thread.currentThread() == tickThread) what.run();
        else events.add(new Command(what));
    }

    /** A run of the looter-shooter is over for {@code a}: its points go among the high scores, if they are any. */
    private void ran(Account a, int score, int rooms) {
        int place = botAccounts.contains(a.key()) ? 0 : vault.highScore(ARENA_CABINET, a.name(), score, clock.instant().toString(), rooms);
        if (place == 0) return;
        Player p = playerWith(a);
        String name = p != null ? p.name : a.name(), points = String.format(java.util.Locale.ROOT, "%,d points", score);
        if (p != null) notice(p, points + (place == 1 ? ": the high score!" : ": #" + place + " on the high scores!"));
        // (whoever has not cleared a room has not done anything to be shouted about, even if they are the first)
        if (place == 1 && rooms > 0) hostSays(name + " set the high score in " + ArenaGame.TITLE + ": " + points + "!");
        broadcast(highScores().encode(), null);
        log(name + " got to " + points + " in " + ArenaGame.TITLE + " (#" + place + " on its high scores).");
        vaultChanged();
    }

    private String cabinetLabel() {
        World.Usable u = cabinets.get(ARENA_CABINET);
        return u == null ? ARENA_CABINET : u.label();
    }

    private Protocol.ArenaState arenaState() {
        ArenaHost a = arena;
        arenaRoom = a == null ? 0 : a.room();
        arenaPlaying = a == null ? 0 : a.playing();
        arenaSaid = arenaChallenge;
        return a == null ? new Protocol.ArenaState(false, arenaSaid, ARENA_CABINET, 0, 0, new int[0])
                : new Protocol.ArenaState(true, arenaSaid, ARENA_CABINET, arenaRoom, arenaPlaying, a.in());
    }

    /** What the lobby was told last: which room the party is in, how many are in it, and whether the next run is a challenge. */
    private int arenaRoom, arenaPlaying;
    private boolean arenaSaid;

    /** {@code p} goes into the looter-shooter's gatehouse. */
    private void enterArena(Player p) {
        Account account = p.account;
        boolean in = arena.join(p.id, p.token, p.name, account.stash(), new Run.Guest() {
            @Override
            public void send(Wire.Writer w) {
                InetSocketAddress to = p.udp;
                if (p.udpOk && to != null && udp != null) {
                    sendUdp(new Wire.Writer(w.length() + 8).i32(Protocol.MAGIC).u8(Protocol.U_ARENA_WORLD).bytes(w.array(), 0, w.length()), to);
                } else if (p.link.queued() < 6) {        // a slow line gets fewer, rather than a growing backlog
                    p.link.send(Protocol.frame(Protocol.S_ARENA_WORLD, w));
                }
            }

            @Override
            public void place(Place place) {
                p.link.send(Protocol.arenaPlace(place));
            }

            @Override
            public void doors(int visit, List<Door> doors, double[] shrine) {
                p.link.send(new Protocol.ArenaDoors(visit, doors, shrine).encode());
            }

            @Override
            public void stash(Stash stash) {
                p.link.send(Protocol.arenaStash(stash));
                onLobby(() -> {
                    account.stash(stash);
                    vaultChanged();
                });
            }

            @Override
            public void over(Over over) {
                p.link.send(Protocol.arenaOver(over));
            }

            @Override
            public void ended(int score, int rooms) {
                onLobby(() -> ran(account, score, rooms));
            }

            @Override
            public int id() {
                return p.id;
            }
        });
        p.cabinet = in ? ARENA_CABINET : null;
        if (!in) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, "The gatehouse is full."));
            return;
        }
        matches.computeIfAbsent(ARENA_CABINET, k -> new Match(k, cabinetLabel(), new ArenaGame(), random)).join(p.id);
        broadcast(arenaState().encode(), null);
    }

    /** Whether the looter-shooter is to be open at {@link #ARENA_CABINET}, as whoever opens a lobby has it; otherwise that plays what all of them play. */
    public void arena(boolean open) {
        arenaWanted = open;
    }

    /** For trying things out: every door of the runs leads to a room of this size (null: as it comes). From the next time it is opened. */
    public void arenaOnly(Site.Size size) {
        arenaOnly = size;
    }

    /** Whether the looter-shooter's runs that set out from now on are challenges: ammo has to be found, and points count for more. */
    public void arenaChallenge(boolean on) {
        arenaChallenge = on;
        ArenaHost a = arena;
        if (a != null) a.challenge(on);
    }

    public boolean arenaChallenge() {
        return arenaChallenge;
    }

    /** Whether the looter-shooter's room is open. */
    public boolean arenaOpen() {
        return arena != null;
    }

    /** Whether it is meant to be (it takes a moment to open). */
    public boolean arenaWanted() {
        return arenaWanted;
    }

    /** Milliseconds a tick of the looter-shooter's world takes, on average and at worst lately, and who is in it; null: it is closed. */
    public double[] arenaLoad() {
        ArenaHost a = arena;
        return a == null ? null : new double[]{a.tickMs(), a.worstMs(), a.count()};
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
        Vault.Ban ban = vault.banned(from);
        if (ban != null) {
            // (the address is in the ban already; it is not written anywhere else)
            log("A banned player was turned away" + (ban.account() == null ? "." : " (" + ban.account() + ")."));
            link.send(Protocol.reject(banMessage(ban)));
            link.closeAfterSending("banned");
            return;
        }
        long same = guests.keySet().stream().filter(l -> from != null && from.equals(l.remoteAddress())).count();
        if (guests.size() + players.size() >= MAX_CONNECTIONS || same >= MAX_GUESTS_PER_ADDRESS) {
            link.send(Protocol.reject(BUSY));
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
            } else if (guests.get(link) instanceof Guest g) {
                if (g.hello == null) {
                    if (type != Protocol.C_HELLO) {
                        guests.remove(link);
                        link.close("spoke before saying hello");
                        return;
                    }
                    hello(link, g, Protocol.Hello.decode(r));
                } else if (type == Protocol.C_SIGN_IN) {
                    signIn(link, g, Protocol.SignIn.decode(r));
                } else if (type == Protocol.C_BYE) {
                    guests.remove(link);
                    link.close("left");
                }
                // (nothing else before signing in)
            }
        } catch (Wire.Malformed ex) {
            String who = link.owner instanceof Player p ? p.name : "A newcomer";
            log(who + " sent a broken message (" + ex.getMessage() + ") and was disconnected.");
            guests.remove(link);
            link.close("sent a broken message");
        }
    }

    private void hello(Link link, Guest g, Protocol.Hello h) {
        if (h.magic() != Protocol.MAGIC) {
            guests.remove(link);
            link.close("not this game");
            return;
        }
        if (h.version() != Protocol.VERSION || !GameVersion.NUMBER.equals(h.build().strip())) {
            refuse(link, versionMessage(h.build()), "has version " + Protocol.cleanChat(h.build()) + " of the game, not "
                    + GameVersion.NUMBER);
            return;
        }
        if (players.size() >= config.maxPlayers() && bot() == null) {
            refuse(link, "The lobby is full (" + players.size() + " of " + config.maxPlayers() + " players).",
                    "found the lobby full");
            return;
        }
        g.hello = h;
        g.key = SignInSeal.hostKey();
        link.send(new Protocol.SignInPrompt(config.name(), GameVersion.NUMBER, SignInSeal.publicBytes(g.key), g.tries)
                .encode());
    }

    /** Why a player of another version cannot come in, and what to do about it. */
    static String versionMessage(String theirs) {
        String t = theirs == null || theirs.isBlank() ? "an older version" : "version " + Protocol.cleanChat(theirs);
        boolean older = GameVersion.compare(theirs, GameVersion.NUMBER) < 0;
        return "This lobby runs Larson's Arcade version " + GameVersion.NUMBER + ", and you have " + t + ". Both need"
                + " the same version to play together: " + (older ? "get version " + GameVersion.NUMBER + " (ask the host"
                + " for the zip)." : "the host needs to update to yours.");
    }

    private void refuse(Link link, String why, String logged) {
        guests.remove(link);
        log("A newcomer " + logged + ".");
        link.send(Protocol.reject(why));
        link.closeAfterSending("refused");
    }

    private static String banMessage(Vault.Ban ban) {
        return "You are banned from this lobby" + (ban.why() == null || ban.why().isBlank() ? "." : ": " + ban.why());
    }

    // ------------------------------------------------------------------ signing in

    private void signIn(Link link, Guest g, Protocol.SignIn s) {
        if (g.checking) return;                 // (one at a time: the last one is still being checked)
        SignInSeal.Opened o;
        try {
            o = SignInSeal.open(g.key, new SignInSeal.Sealed(s.key(), s.nonce(), s.box()), new byte[]{(byte) s.mode()});
        } catch (GeneralSecurityException | RuntimeException e) {
            log("A newcomer's sign-in could not be opened, and they were disconnected.");
            guests.remove(link);
            link.close("broken sign-in");
            return;
        }
        String name = o.name().strip().replaceAll("\\s+", " ");
        if (o.pin().equals(vault.botPin(name))) botAccounts.add(Account.key(name));
        else botAccounts.remove(Account.key(name));
        if (s.mode() == Protocol.CREATE) create(link, g, name, o.pin());
        else check(link, g, name, o.pin());
    }

    /** Signing in to an account there is. */
    private void check(Link link, Guest g, String name, String pin) {
        Account a = vault.find(name);
        if (a == null) {
            fail(link, g, Protocol.NO_ACCOUNT, "There is no account called \"" + Protocol.cleanChat(name) + "\" in this"
                    + " lobby. To play here the first time, create one.");
            return;
        }
        Vault.Ban ban = vault.bannedAccount(a.name());
        if (ban != null) {
            refuse(link, banMessage(ban), "was turned away: " + a.name() + " is banned");
            return;
        }
        long rest = restingSeconds(a);
        if (rest > 0) {
            fail(link, g, Protocol.LOCKED, "Too many wrong PINs for " + a.name() + ". Try again in "
                    + (rest > 90 ? (rest + 59) / 60 + " minutes." : rest + " seconds."));
            return;
        }
        if (inLobby(a)) {
            fail(link, g, Protocol.IN_USE, a.name() + " is in the lobby already.");
            return;
        }
        if (a.pinUnreadable()) {
            fail(link, g, Protocol.WRONG_PIN, a.name() + "'s PIN was set in a newer version of the game, which this"
                    + " lobby cannot check: the host can open the lobby with that version, or reset the PIN.");
            return;
        }
        g.checking = true;
        if (a.pinReset()) {
            // the host cleared the PIN: the one given now becomes it
            String problem = Pins.problem(pin);
            if (problem != null) {
                g.checking = false;
                fail(link, g, Protocol.BAD_PIN, "The host reset this account's PIN: choose a new one. " + problem);
                return;
            }
            pinWork.execute(() -> {
                Pins.Hash h = Pins.hash(pin, random);
                events.add(new Command(() -> {
                    g.checking = false;
                    if (link.isClosed() || !guests.containsKey(link)) return;
                    a.setPin(h);
                    vaultChanged();
                    log(a.name() + " set a new PIN (the host had reset it).");
                    admit(link, g, a, "Your new PIN is set.");
                }));
            });
            return;
        }
        Pins.Hash h = a.pin();
        pinWork.execute(() -> {
            boolean ok = Pins.matches(pin, h);
            events.add(new Command(() -> checked(link, g, a, ok)));
        });
    }

    private void checked(Link link, Guest g, Account a, boolean ok) {
        g.checking = false;
        if (link.isClosed() || !guests.containsKey(link)) return;
        if (!ok) {
            int wrong = wrongPins.merge(a.key(), 1, Integer::sum);
            if (wrong >= LOCK_AFTER) {
                wrongPins.remove(a.key());
                resting.put(a.key(), System.nanoTime() + LOCK_SECONDS * 1_000_000_000L);
                log(a.name() + "'s account rests for " + LOCK_SECONDS / 60 + " minutes after " + LOCK_AFTER
                        + " wrong PINs.");
                fail(link, g, Protocol.LOCKED, "That PIN is not right either. After " + LOCK_AFTER + " wrong PINs "
                        + a.name() + " rests for " + LOCK_SECONDS / 60 + " minutes: try again then.");
            } else {
                fail(link, g, Protocol.WRONG_PIN, "That PIN is not right. " + (LOCK_AFTER - wrong) + " more wrong"
                        + " and the account rests for " + LOCK_SECONDS / 60 + " minutes.");
            }
            return;
        }
        wrongPins.remove(a.key());
        if (inLobby(a)) {
            fail(link, g, Protocol.IN_USE, a.name() + " is in the lobby already.");
            return;
        }
        admit(link, g, a, null);
    }

    /** Making an account. */
    private void create(Link link, Guest g, String name, String pin) {
        String clean = Protocol.cleanName(name);
        if (name.isEmpty() || !clean.equals(name)) {
            fail(link, g, Protocol.BAD_NAME, "A name is 1 to " + Protocol.MAX_NAME + " letters, digits, spaces or"
                    + " _ - . ' (no other marks).");
            return;
        }
        Account existing = vault.find(clean);
        if (existing != null || vault.bannedAccount(clean) != null) {
            fail(link, g, Protocol.TAKEN, "There is already an account called " + (existing == null ? clean
                    : existing.name()) + " here. Sign in to it if it is yours, or pick another name.");
            return;
        }
        String problem = Pins.problem(pin);
        if (problem != null) {
            fail(link, g, Protocol.BAD_PIN, problem);
            return;
        }
        g.checking = true;
        pinWork.execute(() -> {
            Pins.Hash h = Pins.hash(pin, random);
            events.add(new Command(() -> {
                g.checking = false;
                if (link.isClosed() || !guests.containsKey(link)) return;
                Account a = vault.add(clean, h, clock.instant());
                if (a == null) {
                    fail(link, g, Protocol.TAKEN, "Someone made an account called " + clean + " just now. Pick another"
                            + " name.");
                    return;
                }
                vaultChanged();
                log("New account: " + clean + ".");
                admit(link, g, a, "Your account is made: welcome, " + clean + "!");
            }));
        });
    }

    /** A sign-in turned down: the player may try again, a few times. */
    private void fail(Link link, Guest g, int code, String why) {
        g.tries--;
        if (g.tries <= 0) {
            refuse(link, "Too many tries. Connect again to try once more.", "ran out of tries to sign in");
            return;
        }
        link.send(new Protocol.SignInFailed(code, why, g.tries).encode());
    }

    private long restingSeconds(Account a) {
        Long until = resting.get(a.key());
        if (until == null) return 0;
        long left = (until - System.nanoTime()) / 1_000_000_000L;
        if (left <= 0) {
            resting.remove(a.key());
            return 0;
        }
        return left + 1;
    }

    /** One of the arcade's own bots in the lobby, the last that came, or null. */
    private Player bot() {
        Player last = null;
        for (Player p : players.values()) if (botAccounts.contains(p.account.key())) last = p;
        return last;
    }

    private boolean inLobby(Account a) {
        for (Player p : players.values()) if (p.account == a) return true;
        return false;
    }

    /** Signed in: into the lobby, with what the account has (and today's tokens, the first time today). */
    private void admit(Link link, Guest g, Account account, String note) {
        guests.remove(link);
        // (a bot makes room for anyone but another bot)
        Player bot = players.size() < config.maxPlayers() || botAccounts.contains(account.key()) ? null : bot();
        if (bot != null) {
            bot.link.closeAfterSending("left");
            closed(bot.link, "left");
        }
        if (players.size() >= config.maxPlayers()) {
            refuse(link, "The lobby is full (" + players.size() + " of " + config.maxPlayers() + " players).",
                    "found the lobby full");
            return;
        }
        int id = 1;
        while (players.containsKey(id) || riders.containsKey(id)) id++;
        Player p = new Player(id, link, account, random.nextInt(), Appearance.parse(g.hello.appearance()));
        p.look = Unlockables.strip(p.wanted, owned(p));
        link.owner = p;
        Move.place(p.state, freeSpawn());
        p.state.quantize();
        arrivals++;
        account.seen(clock.instant().toString());

        List<Protocol.Member> members = new ArrayList<>();
        for (Player o : players.values()) members.add(new Protocol.Member(o.id, o.name, o.look.toLine()));
        players.put(id, p);
        members.add(new Protocol.Member(id, p.name, p.look.toLine()));
        link.send(new Protocol.Welcome(id, p.token, Move.TICK_RATE, config.snapshotRate(), config.name(),
                config.motd(), members).encode());
        link.send(worldFrame);
        sendSnapshotTo(p, Protocol.snapshotEntries(entries()));
        wallet(p, 0, 0, 0, Protocol.WALLET_BALANCE, note == null ? "" : note);
        long[] gifts = account.takeGifts();
        if (gifts != null) {
            wallet(p, gifts[0], gifts[1], 0, Protocol.WALLET_GIFT, "While you were away, the host "
                    + Tokens.gift(gifts[0], gifts[1], "you") + ".");
        }
        sendUnlocks(p);
        String today = LocalDate.now(clock).toString();
        if (Tokens.dailyDue(account.dailyDay(), LocalDate.now(clock))) {
            int n = Tokens.daily(random);
            account.addTokens(n);
            account.daily(today);
            wallet(p, n, 0, 0, Protocol.WALLET_DAILY, "Today's tokens: +" + n);
        }
        for (Match m : matches.values()) link.send(matchState(m).encode());
        for (Hockey h : hockey.values()) link.send(matchState(h.match()).encode());
        for (Holdem t : tables.values()) link.send(tableState(t, p).encode());
        for (Roulette w : wheels.values()) link.send(wheelState(w).encode());
        for (Blackjack b : blackjacks.values()) link.send(blackjackState(b).encode());
        for (Slots m : slots.values()) link.send(slotState(m).encode());
        link.send(highScores().encode());
        for (byte[] page : jukeboxPages()) link.send(page);
        link.send(jukeboxState().encode());
        link.send(arenaState().encode());
        broadcast(Protocol.joined(new Protocol.Member(id, p.name, p.look.toLine())), p);
        hostSays(p.name + " joined the lobby.");
        log(p.name + " signed in and joined (" + players.size() + " of " + config.maxPlayers() + ").");
        vaultChanged();
        updateRoster();
    }

    /** Tell {@code p} what their account has now, and what changed and why. */
    private void wallet(Player p, long tokens, long tickets, int prizes, int kind, String why) {
        Account a = p.account;
        p.link.send(new Protocol.Wallet(a.tokens(), a.tickets(), a.prizes(), tokens, tickets, prizes, kind,
                Protocol.cleanChat(why)).encode());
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
                Appearance sent = Appearance.parse(r.str(Protocol.MAX_TEXT * 4));
                p.wanted = sent;
                // (only what they own here is shown: the rest taken off before anyone sees it)
                Appearance look = Unlockables.strip(sent, owned(p));
                if (!look.equals(p.look)) {      // sent on within a fifth of a second; a burst sends only the last
                    p.look = look;
                    p.lookChanged = true;
                } else if (!look.equals(sent)) {
                    p.link.send(Protocol.appearance(p.id, look.toLine()));      // (their game showed it on)
                }
            }
            case Protocol.C_UNLOCK -> unlock(p, r.str(64));
            case Protocol.C_JUKEBOX -> {
                int action = r.u8();
                String id = r.str(Jukebox.MAX_ID);
                jukeboxAsk(p, action, id, r.i32());
            }
            case Protocol.C_PET -> {
                int owner = r.u8(), action = r.u8();
                petAction(p, owner, action);
            }
            case Protocol.C_UDP_OK -> p.udpOk = p.udp != null;
            case Protocol.C_UDP_LOST -> {
                if (p.udpOk) log(p.name + "'s UDP stopped getting through: their movement now goes by TCP.");
                p.udpOk = false;
            }
            case Protocol.C_BYE -> p.link.close("left");
            case Protocol.C_HELLO -> p.link.close("said hello twice");
            case Protocol.C_MATCH_JOIN -> sitDown(p, r.str(64));
            case Protocol.C_CRANE -> craneAsk(p, r.str(64), r.u8());
            case Protocol.C_PINBALL -> pinballAsk(p, r.str(64), r.u8());
            case Protocol.C_MATCH_LEAVE -> getUp(p);
            case Protocol.C_MATCH_WAGER -> {
                long amount = r.i64();
                Match m = matchAt(p.cabinet);
                if (m != null) m.wager(p.id, amount, bank);
            }
            case Protocol.C_MATCH_READY -> {
                boolean ready = r.bool();
                Match m = matchAt(p.cabinet);
                if (m != null) m.ready(p.id, ready);
            }
            case Protocol.C_TABLE -> {
                String id = r.str(64);
                int action = r.u8();
                tableAsk(p, id, action, r.i64());
            }
            case Protocol.C_WHEEL -> {
                String id = r.str(64);
                int action = r.u8(), spot = r.u8();
                long amount = r.i64();
                wheelAsk(p, id, action, spot, amount, r.u16());
            }
            case Protocol.C_SLOT -> {
                String id = r.str(64);
                int action = r.u8();
                long lineBet = r.i64();
                int lines = r.u8();
                slotAsk(p, id, action, lineBet, lines, r.u16());
            }
            case Protocol.C_BLACKJACK -> {
                String id = r.str(64);
                int action = r.u8();
                long amount = r.i64();
                int hand = r.u8(), cards = r.u8();
                blackjackAsk(p, id, action, amount, hand, cards, r.u16());
            }
            case Protocol.C_ARENA_KEYS -> {
                ArenaHost a = arena;
                if (a != null) a.received(p.id, p.token, r.rest());
            }
            case Protocol.C_ARENA_ASK -> {
                ArenaHost a = arena;
                if (a != null) a.ask(p.id, r.u8(), r.u8());
            }
            case Protocol.C_SIGN_IN -> { /* signed in already */ }
            default -> { /* a newer player's message: not for this host */ }
        }
    }

    // ------------------------------------------------------------------ cosmetics

    /** What {@code p} may wear and play here: what their account has unlocked (everything, under the override). */
    private static Owned owned(Player p) {
        return p.override ? Owned.everything(p.account.unlocks()) : Owned.of(p.account.unlocks());
    }

    /** Tell {@code p} what they own, and how near the prize nameplates they are. */
    private void sendUnlocks(Player p) {
        Account a = p.account;
        p.link.send(new Protocol.Unlocks(p.override, a.firsts(), a.seconds(), new ArrayList<>(a.unlocks())).encode());
    }

    /** Whether {@code p} may play emote {@code id}: everyone's, or one they unlocked. */
    private static boolean mayPlay(Player p, int id) {
        Emote e = Emote.of(id);
        return e == null || e.unlock == null || owned(p).has(e.unlock);
    }

    /** {@code p} asks to unlock {@code id} at the prize counter: the tickets taken, and it is theirs. */
    private void unlock(Player p, String id) {
        Unlockables.Item item = Unlockables.of(id);
        if (item == null || id.indexOf(':') >= 0) {
            notice(p, "There is nothing called that to unlock.");
            return;
        }
        if (item.prize()) {
            notice(p, item.name() + " is won, not bought: " + item.priceText().substring(7) + ".");
            return;
        }
        Account a = p.account;
        String grant;
        String what;
        if (item.pet()) {
            List<Integer> left = new ArrayList<>();
            for (int v = 0; v < item.variants().size(); v++) if (!a.unlocked(item.id() + ":" + v)) left.add(v);
            if (left.isEmpty()) {
                notice(p, "You have every " + item.name().toLowerCase(java.util.Locale.ROOT) + " there is.");
                return;
            }
            Unlockables.PetPick pick = new Unlockables.PetPick(item, left.get(random.nextInt(left.size())));
            grant = pick.owned();
            String label = pick.label();
            what = "Adopted: " + ("AEIOU".indexOf(Character.toUpperCase(label.charAt(0))) >= 0 ? "an " : "a ") + label
                    + "!";
        } else {
            if (a.unlocked(item.id())) {
                notice(p, "You have " + item.name() + " already.");
                sendUnlocks(p);
                return;
            }
            grant = item.id();
            what = "Unlocked " + item.name();
        }
        long price = item.price();
        if (price > 0 && a.tickets() < price) {
            notice(p, item.name() + " takes " + Tokens.count(price, "ticket") + ": you need "
                    + String.format(java.util.Locale.ROOT, "%,d", price - a.tickets()) + " more.");
            return;
        }
        a.addTickets(-price);
        a.unlock(grant);
        String why = what + (price > 0 ? "  -" + Tokens.count(price, "ticket")
                : price < 0 ? "  +" + Tokens.count(-price, "ticket") + " (sponsored)" : "");
        wallet(p, 0, -price, 0, Protocol.WALLET_UNLOCK, why);
        sendUnlocks(p);
        restyle(p);
        vaultChanged();
        log(p.name + " unlocked " + grant + (price != 0 ? " (" + (price > 0 ? "-" : "+") + Math.abs(price) + " tickets)"
                : "") + ".");
    }

    /** The prize nameplates {@code p} has now won and had not: theirs, and they are told. */
    private void prizes(Player p) {
        Account a = p.account;
        boolean any = false;
        for (Unlockables.Item i : Unlockables.prizesWon(a.firsts(), a.seconds())) {
            if (!a.unlock(i.id())) continue;
            any = true;
            wallet(p, 0, 0, 0, Protocol.WALLET_PRIZE, "You won the " + i.name() + ": "
                    + String.format(java.util.Locale.ROOT, "%,d", i.prizeTimes()) + " " + Tokens.place(i.prizePlace())
                    + " places!");
            log(p.name + " won the " + i.name() + ".");
        }
        if (any || p.account.firsts() + p.account.seconds() > 0) sendUnlocks(p);
        if (any) restyle(p);
    }

    /**
     * {@code p}'s look again from what they asked to wear, now that what they
     * own has changed: what they had on but did not own is shown once they do
     * (and what the override showed is taken off when it ends).
     */
    private void restyle(Player p) {
        Appearance look = Unlockables.strip(p.wanted, owned(p));
        if (!look.equals(p.look)) {
            p.look = look;
            p.lookChanged = true;
        }
    }

    /** A line for {@code p} alone (a toast in their game), nothing in their wallet changed. */
    private void notice(Player p, String why) {
        wallet(p, 0, 0, 0, Protocol.WALLET_BALANCE, why);
    }

    /** {@code p} pets (or feeds) {@code owner}'s pet: everyone is told, so everyone sees it. */
    private void petAction(Player p, int owner, int action) {
        Player o = players.get(owner);
        if (o == null || (action != Protocol.PET_STROKE && action != Protocol.PET_FEED)) return;
        if (Unlockables.pet(o.look.get(Unlockables.PET)) == null) return;
        // (a pet keeps within a few metres of its owner)
        if (Math.hypot(o.state.x - p.state.x, o.state.z - p.state.z) > 9) return;
        if (p.petAllowance < 1) return;
        p.petAllowance -= 1;
        broadcast(new Protocol.PetAction(owner, p.id, action).encode(), null);
    }

    // ------------------------------------------------------------------ the jukebox

    /**
     * The sound folder the jukebox's songs are read from: the MP3s in its
     * {@code jukebox/} folder and straight in it, and the arcade's own songs
     * in {@code music/} ({@link Jukebox.Shelf}). Read now, off the tick
     * thread, and again whenever someone walks up to the jukebox.
     */
    public void jukeboxFolder(java.nio.file.Path folder) {
        soundFolder = folder;
        events.add(new Command(() -> readJukebox(true)));
    }

    /** Read the jukebox's folder (off the tick thread): at once, or when it has not been read for a few seconds. */
    private void readJukebox(boolean now) {
        java.nio.file.Path root = soundFolder;
        if (root == null || jukeboxReading || stopping) return;
        if (!now && System.nanoTime() - jukeboxReadAt < 3_000_000_000L) return;
        jukeboxReading = true;
        jukeboxReadAt = System.nanoTime();
        jukeboxReader.execute(() -> {
            List<Jukebox.Song> songs;
            try {
                songs = shelf.read(root);
            } catch (RuntimeException e) {
                songs = null;
                log("Could not read the jukebox's songs: " + e);
            }
            List<Jukebox.Song> read = songs;
            List<String> problems = shelf.problems();
            events.add(new Command(() -> {
                jukeboxReading = false;
                for (String problem : problems) {
                    if (jukeboxProblems.add(problem)) log("The jukebox left out " + Protocol.cleanChat(problem) + ".");
                }
                if (read == null || !jukebox.songs(read)) return;
                long own = read.stream().filter(s -> !s.house()).count();
                log("The jukebox has " + Tokens.count(own, "song") + " from its folder and "
                        + Tokens.count(read.size() - own, "song") + " of the arcade's.");
                List<byte[]> pages = jukeboxPages();
                for (Player p : players.values()) for (byte[] page : pages) p.link.send(page);
            }));
        });
    }

    /** The jukebox's songs, as pages to send. */
    private List<byte[]> jukeboxPages() {
        List<Protocol.JukeboxSong> list = new ArrayList<>(jukebox.songs().size());
        for (Jukebox.Song s : jukebox.songs()) {
            list.add(new Protocol.JukeboxSong(s.id(), s.title(), (float) s.seconds(), s.house()));
        }
        return Protocol.jukeboxSongs(list);
    }

    /** What the jukebox is playing, how far in, and what waits (as everyone is told). */
    private Protocol.JukeboxState jukeboxState() {
        Jukebox.Entry now = jukebox.playing();
        List<Jukebox.Entry> waiting = jukebox.queue();
        List<Protocol.JukeboxEntry> shown = new ArrayList<>();
        for (int i = 0; i < Math.min(waiting.size(), Protocol.JUKEBOX_SHOWN); i++) shown.add(entry(waiting.get(i)));
        return new Protocol.JukeboxState(now == null ? null : entry(now), (float) jukebox.elapsed(), waiting.size(),
                shown);
    }

    private static Protocol.JukeboxEntry entry(Jukebox.Entry e) {
        return new Protocol.JukeboxEntry(e.number(), e.song().id(), e.song().title(), (float) e.song().seconds(),
                e.by(), e.byName());
    }

    /**
     * {@code p} asks the jukebox: to look at it (its folder read again, if a
     * while has passed), to play song {@code id} or to skip song {@code
     * number} - a token each, spent.
     */
    private void jukeboxAsk(Player p, int action, String id, int number) {
        if (action == Protocol.JUKEBOX_LOOK) {
            readJukebox(false);
            return;
        }
        if (action != Protocol.JUKEBOX_PLAY && action != Protocol.JUKEBOX_SKIP) return;
        if (p.jukeboxAllowance < 1) {
            notice(p, "One at a time - try again in a moment.");
            return;
        }
        p.jukeboxAllowance -= 1;
        boolean play = action == Protocol.JUKEBOX_PLAY;
        String why = play ? jukebox.whyNot(id) : jukebox.whyNotSkip(number);
        if (why == null && p.account.tokens() < Jukebox.PRICE) {
            why = (play ? "A song" : "Skipping a song") + " takes " + Tokens.count(Jukebox.PRICE, "token")
                    + ", and you have none.";
        }
        if (why != null) {
            notice(p, why);
            return;
        }
        p.account.addTokens(-Jukebox.PRICE);
        String price = "  -" + Tokens.count(Jukebox.PRICE, "token");
        if (play) {
            Jukebox.Entry e = jukebox.add(id, p.id, p.name);
            String title = e.song().title();
            int place = jukebox.queue().size();
            wallet(p, -Jukebox.PRICE, 0, 0, Protocol.WALLET_JUKEBOX, (jukebox.playing() == e ? "Starting now: "
                    : place == 1 ? "Up next: " : "Number " + place + " in the queue: ") + title + price);
            hostSays(p.name + " put " + title + " on the jukebox.");
            log(p.name + " put " + title + " on the jukebox (-" + Jukebox.PRICE + " token).");
        } else {
            Jukebox.Entry was = jukebox.skip();
            wallet(p, -Jukebox.PRICE, 0, 0, Protocol.WALLET_JUKEBOX, "Skipped " + was.song().title() + price);
            hostSays(p.name + " skipped " + was.song().title() + ".");
            log(p.name + " skipped " + was.song().title() + " (-" + Jukebox.PRICE + " token).");
        }
        vaultChanged();
    }

    // ------------------------------------------------------------------ the cabinets

    /**
     * {@code p} sits down at cabinet {@code id} (getting up from any other first), takes an end of air hockey table
     * {@code id}, or steps up to the controls of claw machine {@code id}.
     */
    private void sitDown(Player p, String id) {
        Claw claw = cranes.get(id);
        if (claw != null) {
            stepUp(p, claw);
            return;
        }
        PinballAt pin = pinballs.get(id);
        if (pin != null) {
            stepUp(p, pin);
            return;
        }
        Hockey h = hockey.get(id);
        World.Usable u = h != null ? null : cabinets.get(id);
        if ((u == null && h == null) || id.equals(p.cabinet)) return;
        if (p.table != null) {
            Holdem t = tables.get(p.table);
            Holdem.Seat at = t == null ? null : t.seat(Math.max(0, t.seatOf(p.id)));
            if (t != null && t.phase() == Holdem.Phase.PLAYING && at != null && at.player == p.id && at.inHand
                    && !at.folded) {
                p.link.send(Protocol.chat(Protocol.FROM_HOST, "Your hand at " + t.label() + " is still on."));
                return;
            }
            leaveTable(p);
        }
        if (p.cabinet != null) {
            Match old = matches.get(p.cabinet);
            Match.Seat seat = old == null ? null : old.seat(p.id);
            if (seat != null && seat.playing && !seat.forfeited && old.phase() == Match.Phase.PLAYING) {
                p.link.send(Protocol.chat(Protocol.FROM_HOST, "Your round at " + old.label() + " is still on."));
                return;
            }
            getUp(p);
        }
        if (h != null) {
            takeEnd(p, h);
            return;
        }
        if (arenaWanted && ARENA_CABINET.equals(id)) {
            // (while it is still being made they wait at the cabinet)
            if (arena != null) enterArena(p);
            else p.cabinet = id;
            return;
        }
        Match m = matches.computeIfAbsent(id, k -> new Match(k, u.label(), new LuckyDraw(), random));
        String why = m.join(p.id);
        if (why != null) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, why));
            if (m.empty()) dropMatch(m);
            return;
        }
        p.cabinet = id;
    }

    /** {@code p} gets up from their cabinet, or steps back from the air hockey table (forfeiting a round being played). */
    private void getUp(Player p) {
        if (p.cabinet == null) return;
        Claw claw = cranes.get(p.cabinet);
        if (claw != null) {
            stepDown(p, claw);
            return;
        }
        PinballAt pin = pinballs.get(p.cabinet);
        if (pin != null) {
            stepDown(p, pin);
            return;
        }
        Hockey h = hockey.get(p.cabinet);
        if (h != null) {
            leaveEnd(p, h);
            return;
        }
        ArenaHost a = arena;
        if (a != null && a.has(p.id)) {
            a.leave(p.id);
            broadcast(arenaState().encode(), null);
        }
        Match m = matches.get(p.cabinet);
        p.cabinet = null;
        if (m != null) m.leave(p.id);
    }

    /** The match played at cabinet or air hockey table {@code id}, or null. */
    private Match matchAt(String id) {
        if (id == null) return null;
        Match m = matches.get(id);
        if (m != null) return m;
        Hockey h = hockey.get(id);
        return h == null ? null : h.match();
    }

    // ------------------------------------------------------------------ the air hockey tables

    /** How near the middle of an air hockey table a player must be to take an end (metres). */
    static final double HOCKEY_REACH = 3.2;

    /**
     * {@code p} takes an end of air hockey table {@code h} - the free one nearer them - and is stood there,
     * facing down the table, in its match (they play the next game; with nobody at the other end, they knock
     * the puck about alone).
     */
    private void takeEnd(Player p, Hockey h) {
        Table t = h.table();
        if (Math.hypot(p.state.x - t.x(), p.state.z - t.z()) > HOCKEY_REACH) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, "Walk up to " + t.label() + " to play."));
            return;
        }
        int near = t.nearer(p.state.x, p.state.z), end = h.game().at(near) == 0 ? near
                : h.game().at(1 - near) == 0 ? 1 - near : -1;
        if (end < 0) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, "Both ends of " + t.label() + " are taken: watch, or wait"
                    + " for an end to come free."));
            return;
        }
        String why = h.match().join(p.id);
        if (why != null) {
            p.link.send(Protocol.chat(Protocol.FROM_HOST, why));
            return;
        }
        if (p.table != null) leaveTable(p);
        h.game().at(end, p.id);
        h.rink().here(end, true);
        p.cabinet = t.id();
        Move.standAt(p.state, t.ends()[end]);
        p.state.quantize();
    }

    /** {@code p} steps back from air hockey table {@code h}: a game they were playing is lost. */
    private void leaveEnd(Player p, Hockey h) {
        int end = h.game().endOf(p.id);
        p.cabinet = null;
        h.match().leave(p.id);
        if (end >= 0) {
            h.game().at(end, 0);
            h.rink().here(end, false);
        }
        if (p.state.atTable) {
            Move.leaveTable(p.state);
            p.state.quantize();
        }
    }

    /** Every air hockey table moved on a tick: the mallets where their players aim them, the puck, the match. */
    private void hockey() {
        for (Hockey h : hockey.values()) {
            for (int e = 0; e < 2; e++) {
                Player p = players.get(h.game().at(e));
                if (p == null) continue;
                PlayerInput in = p.last;
                if (in != null && in.has(PlayerInput.AIM)) h.rink().aim(e, in.aimU / 1000.0, in.aimV / 1000.0);
            }
            h.rink().step();
            h.rink().quantize();
            h.match().update(1.0 / Move.TICK_RATE, bank);
            // (the game over and its results up: the puck back in play, for fun)
            if (h.match().phase() != Match.Phase.PLAYING && h.rink().scoring()) h.rink().endGame();
            if (h.match().takeChanged()) broadcast(matchState(h.match()).encode(), null);
        }
    }

    // ------------------------------------------------------------------ the claw machines

    /** How near a claw machine's controls a player must be to step up to them (metres). */
    static final double CRANE_REACH = 2.5;

    /**
     * {@code p} steps up to the controls of claw machine {@code c} and is stood there, facing the glass (up from
     * anything else first). Someone else at the controls, or their play still going on: not now.
     */
    private void stepUp(Player p, Claw c) {
        Machine m = c.machine();
        if (m.id().equals(p.cabinet)) return;
        World.Seat at = m.stand();
        if (Math.hypot(p.state.x - at.x(), p.state.z - at.z()) > CRANE_REACH) {
            notice(p, "Walk up to " + m.label() + " to play.");
            return;
        }
        Crane crane = c.crane();
        if (crane.player() != 0 && crane.player() != p.id) {
            Player other = players.get(crane.player());
            notice(p, (other == null ? "Someone" : other.name) + (crane.here() ? " is playing " : "'s play is still on at ")
                    + m.label() + ": watch, or wait for your turn.");
            return;
        }
        if (!upFromTheRest(p)) return;
        if (!crane.stand(p.id)) return;
        p.cabinet = m.id();
        Move.standAt(p.state, at);
        p.state.quantize();
        updateRoster();
    }

    /** {@code p} steps back from claw machine {@code c}: a play of theirs on goes on by itself (what it wins is theirs). */
    private void stepDown(Player p, Claw c) {
        p.cabinet = null;
        if (c.crane().player() == p.id) c.crane().stand(0);
        if (p.state.atTable) {
            Move.leaveTable(p.state);
            p.state.quantize();
        }
        updateRoster();
    }

    /** {@code p} asks claw machine {@code id} for a play: the tokens taken, the clock started. */
    private void craneAsk(Player p, String id, int action) {
        Claw c = cranes.get(id);
        if (c == null || action != Protocol.CRANE_PLAY) return;
        Crane crane = c.crane();
        String label = c.machine().label();
        if (!id.equals(p.cabinet) || crane.player() != p.id || !crane.here()) {
            notice(p, "Step up to the controls of " + label + " to play.");
            return;
        }
        if (crane.busy()) return;           // (pressed twice: one play is on)
        if (p.account.tokens() < Crane.PRICE) {
            notice(p, "A play of " + label + " is " + Tokens.count(Crane.PRICE, "token") + ": you have "
                    + Tokens.count(p.account.tokens(), "token") + ".");
            return;
        }
        if (!crane.play(p.id)) return;
        p.account.addTokens(-Crane.PRICE);
        p.account.played(Crane.PRICE, false);
        wallet(p, -Crane.PRICE, 0, 0, Protocol.WALLET_STAKE, "");
        vaultChanged();
    }

    /** Every claw machine moved on a tick: its claw (by itself when nobody steers it), its plush; each won paid. */
    private void cranes() {
        for (Claw c : cranes.values()) {
            c.crane().tick(random);
            for (Crane.Won won : c.crane().takeWon()) paid(c, won);
        }
    }

    /** A plush down claw machine {@code c}'s chute: its tickets and a prize to whoever played (gone: their account). */
    private void paid(Claw c, Crane.Won won) {
        Plush.Kind kind = won.kind();
        String label = c.machine().label();
        Account a = won.player() == 0 ? null : accountOf(won.player());
        if (a == null) {
            log(Character.toUpperCase(kind.withArticle().charAt(0)) + kind.withArticle().substring(1)
                    + " went down " + label + "'s chute by itself.");
            return;
        }
        a.addTickets(kind.tickets);
        a.addPrizes(1);
        a.wonOne();
        Player p = playerWith(a);
        String name = p != null ? p.name : riders.containsKey(won.player()) ? riders.get(won.player()).name() : a.name();
        if (p != null) {
            wallet(p, 0, kind.tickets, 1, Protocol.WALLET_REWARD, "You won " + kind.withArticle() + " from " + label
                    + ": " + kind.brings() + "!");
        }
        if (kind.tickets >= 500) hostSays(name + " won " + kind.withArticle() + " from " + label + "! ("
                + Tokens.count(kind.tickets, "ticket") + ")");
        log(name + " won " + kind.withArticle() + " from " + label + " (" + Tokens.count(kind.tickets, "ticket") + ").");
        vaultChanged();
    }

    /** The claw machines as a snapshot carries them (the plush when they have moved, and now and then). */
    private List<Protocol.ClawMachine> craneEntries() {
        if (cranes.isEmpty()) return List.of();
        List<Protocol.ClawMachine> list = new ArrayList<>(cranes.size());
        for (Claw c : cranes.values()) {
            list.add(new Protocol.ClawMachine(c.machine().number(), c.crane(), c.crane().plushNews(snapshotsSent)));
        }
        return list;
    }

    // ------------------------------------------------------------------ the pinball tables

    /** How near a pinball table's front a player must be to step up to it (metres). */
    static final double PINBALL_REACH = 2.5;

    /**
     * {@code p} steps up to pinball table {@code t} and is stood at its front, facing up the table (up from anything
     * else first). Someone else at it, or their game still going on: not now.
     */
    private void stepUp(Player p, PinballAt t) {
        PinballTable table = t.table();
        if (table.id().equals(p.cabinet)) return;
        World.Seat at = table.stand();
        if (Math.hypot(p.state.x - at.x(), p.state.z - at.z()) > PINBALL_REACH) {
            notice(p, "Walk up to " + table.label() + " to play.");
            return;
        }
        Pinball pb = t.pinball();
        if (pb.player() != 0 && pb.player() != p.id) {
            Player other = players.get(pb.player());
            notice(p, (other == null ? "Someone" : other.name) + " is playing " + table.label()
                    + ": watch, or wait for your turn.");
            return;
        }
        if (!upFromTheRest(p)) return;
        if (!pb.stand(p.id)) return;
        p.cabinet = table.id();
        Move.standAt(p.state, at);
        p.state.quantize();
        updateRoster();
    }

    /** {@code p} steps back from pinball table {@code t}: a game of theirs on ends there, its score paid at once. */
    private void stepDown(Player p, PinballAt t) {
        p.cabinet = null;
        if (t.pinball().player() == p.id) {
            t.pinball().stand(0);
            for (Pinball.Over over : t.pinball().takeOvers()) paid(t, over);
        }
        if (p.state.atTable) {
            Move.leaveTable(p.state);
            p.state.quantize();
        }
        updateRoster();
    }

    /** {@code p} asks pinball table {@code id} for a game: the tokens taken, ball 1 served. */
    private void pinballAsk(Player p, String id, int action) {
        PinballAt t = pinballs.get(id);
        if (t == null || action != Protocol.PINBALL_PLAY) return;
        Pinball pb = t.pinball();
        String label = t.table().label();
        if (!id.equals(p.cabinet) || pb.player() != p.id || !pb.here()) {
            notice(p, "Step up to " + label + " to play.");
            return;
        }
        if (pb.busy()) return;              // (pressed twice: one game is on)
        if (p.account.tokens() < Pinball.PRICE) {
            notice(p, "A game of " + label + " is " + Tokens.count(Pinball.PRICE, "token") + ": you have "
                    + Tokens.count(p.account.tokens(), "token") + ".");
            return;
        }
        if (!pb.play(p.id)) return;
        p.account.addTokens(-Pinball.PRICE);
        p.account.played(Pinball.PRICE, false);
        wallet(p, -Pinball.PRICE, 0, 0, Protocol.WALLET_STAKE, "");
        vaultChanged();
    }

    /** Every pinball table moved on a tick (by itself when nobody plays it); each game over paid. */
    private void pinballs() {
        for (PinballAt t : pinballs.values()) {
            t.pinball().tick();
            for (Pinball.Over over : t.pinball().takeOvers()) paid(t, over);
        }
    }

    /** A game over at pinball table {@code t}: its score in tickets to whoever played it, and the high scores. */
    private void paid(PinballAt t, Pinball.Over over) {
        String label = t.table().label();
        Account a = over.player() == 0 ? null : accountOf(over.player());
        if (a == null) return;
        int score = over.score();
        long tickets = Pinball.tickets(score);
        if (tickets > 0) a.addTickets(tickets);
        Player p = playerWith(a);
        String name = p != null ? p.name : riders.containsKey(over.player()) ? riders.get(over.player()).name() : a.name();
        String points = String.format(java.util.Locale.ROOT, "%,d", score);
        int place = botAccounts.contains(a.key()) ? 0
                : vault.highScore(t.table().id(), a.name(), score, clock.instant().toString());
        if (place == 1) a.wonOne();
        if (p != null) {
            String why = "Game over on " + label + ": " + points + (score == 1 ? " point" : " points")
                    + (tickets > 0 ? ", " + Tokens.count(tickets, "ticket") : "")
                    + (place == 1 ? ". The high score!" : place > 1 ? ". #" + place + " on its high scores!" : ".");
            wallet(p, 0, tickets, 0, tickets > 0 ? Protocol.WALLET_REWARD : Protocol.WALLET_BALANCE, why);
        }
        if (place == 1 && score >= PINBALL_SHOUT) hostSays(name + " set the high score on " + label + ": " + points + "!");
        if (place > 0) broadcast(highScores().encode(), null);
        log(name + " scored " + points + " on " + label + " (" + Tokens.count(tickets, "ticket")
                + (place > 0 ? ", #" + place + " on its high scores" : "") + ").");
        vaultChanged();
    }

    /** A new best on a table this high is shouted to the lobby. */
    static final int PINBALL_SHOUT = 100_000;

    /** The high scores of every pinball table and of the looter-shooter, as the players are told them. */
    private Protocol.HighScores highScores() {
        Map<String, List<Protocol.HighScore>> out = new LinkedHashMap<>();
        List<String> of = new ArrayList<>(pinballs.keySet());
        of.add(ARENA_CABINET);
        for (String id : of) {
            List<Protocol.HighScore> list = new ArrayList<>();
            for (Vault.HighScore h : vault.highScores(id)) list.add(new Protocol.HighScore(h.name(), h.score(), h.rooms()));
            out.put(id, list);
        }
        return new Protocol.HighScores(out);
    }

    /** The pinball tables a snapshot numbered {@code n} carries: those with a game on, and the rest now and then. */
    private List<Protocol.Pin> pinballEntries(int n) {
        if (pinballs.isEmpty()) return List.of();
        List<Protocol.Pin> list = new ArrayList<>(pinballs.size());
        for (PinballAt t : pinballs.values()) {
            if (t.pinball().news(n)) list.add(new Protocol.Pin(t.table().number(), t.pinball()));
        }
        return list;
    }

    private List<Protocol.Hockey> hockeyEntries() {
        if (hockey.isEmpty()) return List.of();
        List<Protocol.Hockey> list = new ArrayList<>(hockey.size());
        for (Hockey h : hockey.values()) list.add(new Protocol.Hockey(h.table().number(), h.rink()));
        return list;
    }

    /** Every cabinet's game moved on a tick; everyone told of each that changed. */
    private void matches() {
        if (matches.isEmpty()) return;
        for (Match m : new ArrayList<>(matches.values())) {
            m.update(1.0 / Move.TICK_RATE, bank);
            if (m.empty() && m.phase() == Match.Phase.GATHERING) {
                dropMatch(m);
            } else if (m.takeChanged()) {
                broadcast(matchState(m).encode(), null);
            }
        }
    }

    /** Nobody is at {@code m}'s cabinet any more: gone, and everyone told. */
    private void dropMatch(Match m) {
        matches.remove(m.cabinet());
        broadcast(new Protocol.MatchState(m.cabinet(), m.label(), m.game().id(), m.game().title(), m.game().blurb(),
                Match.Phase.GATHERING.ordinal(), 0, 0, m.round(), List.of()).encode(), null);
    }

    private Protocol.MatchState matchState(Match m) {
        List<Protocol.Seat> seats = new ArrayList<>(m.seats().size());
        boolean showing = m.phase() == Match.Phase.PLAYING || m.phase() == Match.Phase.RESULTS;
        for (Match.Seat s : m.seats()) {
            seats.add(new Protocol.Seat(s.player, s.wager, s.ready, s.playing, s.forfeited, s.staked, s.place,
                    showing && s.playing ? m.game().shown(s.player) : -1, s.reward.tokens(), s.reward.tickets(),
                    s.reward.prizes()));
        }
        return new Protocol.MatchState(m.cabinet(), m.label(), m.game().id(), m.game().title(), m.game().blurb(),
                m.phase().ordinal(), m.left(), m.players(), m.round(), seats);
    }

    // ------------------------------------------------------------------ the casino's tables

    /** The blinds at casino table {@code id} (small, big), or null when it is no poker table. */
    static long[] blinds(String id) {
        return switch (id) {
            case "poker_1" -> new long[]{1, 2};
            case "poker_2" -> new long[]{2, 4};
            case "poker_3" -> new long[]{5, 10};
            default -> id.startsWith("poker_") ? new long[]{1, 2} : null;
        };
    }

    /** How far from a table's middle a player may be to sit down at it (metres). */
    static final double TABLE_REACH = 4.5;

    /** {@code p} asks table {@code id}: to sit, get up, be ready, more time, or a move in the hand. */
    private void tableAsk(Player p, String id, int action, long amount) {
        Slots m = slots.get(id);
        if (m != null) {
            if (action == Protocol.TABLE_SIT) sitAtSlot(p, m);
            else if (action == Protocol.TABLE_LEAVE && id.equals(p.table)) leaveTable(p);
            return;
        }
        Roulette w = wheels.get(id);
        if (w != null) {
            if (action == Protocol.TABLE_SIT) sitAtWheel(p, w);
            else if (action == Protocol.TABLE_LEAVE && id.equals(p.table)) leaveTable(p);
            return;
        }
        Blackjack b = blackjacks.get(id);
        if (b != null) {
            if (action == Protocol.TABLE_SIT) sitAtBlackjack(p, b);
            else if (action == Protocol.TABLE_LEAVE && id.equals(p.table)) leaveTable(p);
            return;
        }
        Holdem t = tables.get(id);
        if (t == null) return;
        switch (action) {
            case Protocol.TABLE_SIT -> sitAtTable(p, t);
            case Protocol.TABLE_LEAVE -> {
                if (id.equals(p.table)) leaveTable(p);
            }
            case Protocol.TABLE_READY, Protocol.TABLE_NOT_READY -> {
                if (!id.equals(p.table)) return;
                String why = t.ready(p.id, action == Protocol.TABLE_READY, tableBank);
                if (why != null) notice(p, why);
            }
            case Protocol.TABLE_MORE_TIME -> {
                if (!id.equals(p.table)) return;
                String why = t.moreTime(p.id, tableBank);
                if (why != null) notice(p, why);
            }
            case Holdem.FOLD, Holdem.CHECK, Holdem.CALL, Holdem.RAISE, Holdem.ALL_IN -> {
                if (!id.equals(p.table)) return;
                String why = t.act(p.id, action, amount, tableBank);
                if (why != null) notice(p, why);
            }
            default -> { /* a newer player's ask: not for this host */ }
        }
    }

    /** {@code p} sits down at {@code t}: in the free chair nearest them, held there. */
    private void sitAtTable(Player p, Holdem t) {
        if (t.id().equals(p.table)) return;
        World.Usable u = world.usable(t.id());
        if (u == null || Math.hypot(u.x() - p.state.x, u.z() - p.state.z) > TABLE_REACH) {
            notice(p, "Walk up to " + t.label() + " to sit down.");
            return;
        }
        if (!upFromTheRest(p)) return;
        World.Seat best = null;
        double bestD = Double.MAX_VALUE;
        for (World.Seat c : world.seats(t.id())) {
            if (c.index() < 0 || c.index() >= Holdem.SEATS || t.seat(c.index()).player != 0) continue;
            double d = Math.hypot(c.x() - p.state.x, c.z() - p.state.z);
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        if (best == null) {
            notice(p, t.label() + " is full: all " + Holdem.SEATS + " seats are taken.");
            return;
        }
        String why = t.sit(p.id, best.index(), tableBank);
        if (why != null) {
            notice(p, why);
            return;
        }
        p.table = t.id();
        p.chair = best;
        Move.sit(p.state, best);
        p.state.quantize();
        log(p.name + " sat down at " + t.label() + ".");
        updateRoster();
    }

    /**
     * {@code p}, about to sit down somewhere, gets up from their cabinet and any table first: true, or false (and
     * told why) when a hand of theirs is still on.
     */
    private boolean upFromTheRest(Player p) {
        if (p.table == null && p.cabinet == null) return true;
        if (p.table != null) {
            Holdem old = tables.get(p.table);
            int i = old == null ? -1 : old.seatOf(p.id);
            if (i >= 0 && old.phase() == Holdem.Phase.PLAYING && old.seat(i).inHand && !old.seat(i).folded) {
                notice(p, "Your hand at " + old.label() + " is still on.");
                return false;
            }
        }
        getUp(p);
        leaveTable(p);
        return true;
    }

    /** {@code p} gets up from their table (folding a hand they are in), back on their feet behind the chair. */
    private void leaveTable(Player p) {
        if (p.table == null) return;
        Holdem t = tables.get(p.table);
        Roulette w = wheels.get(p.table);
        Blackjack b = blackjacks.get(p.table);
        Slots m = slots.get(p.table);
        World.Seat chair = p.chair;
        p.table = null;
        p.chair = null;
        if (t != null) t.leave(p.id, tableBank);
        if (w != null) w.leave(p.id, wheelBank);
        if (b != null) b.leave(p.id, wheelBank);
        if (m != null) m.leave(p.id, wheelBank);
        if (chair != null && p.state.seated) {
            Move.standUp(world, p.state, chair);
            p.state.quantize();
        }
        updateRoster();
    }

    /** Every table moved on a tick; everyone told of each that changed (each with their own cards). */
    private void tables() {
        for (Holdem t : tables.values()) {
            t.update(1.0 / Move.TICK_RATE, tableBank);
            for (int id : t.takeStood()) {
                Player p = players.get(id);
                if (p == null || !t.id().equals(p.table)) continue;
                notice(p, "You're out of tokens for the blinds at " + t.label() + ", so you got up.");
                World.Seat chair = p.chair;
                p.table = null;
                p.chair = null;
                if (chair != null) {
                    Move.standUp(world, p.state, chair);
                    p.state.quantize();
                }
                updateRoster();
            }
            if (t.takeChanged()) for (Player p : players.values()) p.link.send(tableState(t, p).encode());
        }
    }

    /** How table {@code t} stands as {@code viewer} is told it: their own cards, and the rest face down until shown. */
    private Protocol.TableState tableState(Holdem t, Player viewer) {
        List<Protocol.TableSeat> seats = new ArrayList<>();
        for (int i = 0; i < Holdem.SEATS; i++) {
            Holdem.Seat s = t.seat(i);
            if (s.player == 0) continue;
            int flags = (s.ready ? Protocol.SEAT_READY : 0) | (s.inHand ? Protocol.SEAT_IN_HAND : 0)
                    | (s.folded ? Protocol.SEAT_FOLDED : 0) | (s.allIn ? Protocol.SEAT_ALL_IN : 0)
                    | (s.left ? Protocol.SEAT_LEFT : 0) | (s.shown ? Protocol.SEAT_SHOWN : 0)
                    | (s.winner ? Protocol.SEAT_WINNER : 0) | (t.actor() == i && t.canRaise(i) ? Protocol.SEAT_CAN_RAISE : 0);
            boolean see = s.shown || (viewer != null && viewer.id == s.player && !s.left);
            int c0 = Cards.NONE, c1 = Cards.NONE;
            if (s.inHand && Cards.real(s.cards[0])) {
                if (see) {
                    c0 = s.cards[0];
                    c1 = s.cards[1];
                } else if (!s.folded) {
                    c0 = c1 = Cards.HIDDEN;
                }
            }
            Player sp = players.get(s.player);
            seats.add(new Protocol.TableSeat(i, s.player, flags, s.bet, s.put, sp == null ? 0 : sp.account.tokens(),
                    c0, c1, s.last, s.lastAmount, s.won, s.shown ? s.hand : -1, Holdem.MORE_TIMES - s.moreTime));
        }
        List<Protocol.TablePot> pots = new ArrayList<>();
        for (Holdem.Pot pot : t.pots()) {
            int mask = 0;
            for (int w : pot.winners()) mask |= 1 << w;
            pots.add(new Protocol.TablePot(pot.amount(), mask));
        }
        return new Protocol.TableState(t.id(), t.label(), t.small(), t.big(), t.phase().ordinal(), t.street(), t.left(),
                t.turnLength(), t.dealing(), t.hand(), t.button(), t.actor(), t.currentBet(), t.minRaiseTo(), t.pot(),
                t.board(), seats, Protocol.cleanChat(t.news()), pots);
    }

    // ------------------------------------------------------------------ the casino's roulette tables

    /** The least bet and the most on one spot at roulette table {@code id}, or null when it is no roulette table. */
    static long[] limits(String id) {
        return switch (id) {
            case "roulette_1" -> new long[]{1, 100};
            case "roulette_2" -> new long[]{5, 500};
            default -> id.startsWith("roulette_") ? new long[]{1, 100} : null;
        };
    }

    /** How often a roulette table's news goes out at most while chips go down (ticks), so a flurry is one message. */
    static final int WHEEL_EVERY = 6;

    /** {@code p} asks roulette table {@code id}: chips down or up, the same again, double, done, more time. */
    private void wheelAsk(Player p, String id, int action, int spot, long amount, int ask) {
        Roulette w = wheels.get(id);
        if (w == null || !id.equals(p.table)) return;
        String why = switch (action) {
            case Protocol.WHEEL_BET -> w.bet(p.id, spot, amount, ask, wheelBank);
            case Protocol.WHEEL_TAKE -> w.take(p.id, spot, amount, ask, wheelBank);
            case Protocol.WHEEL_CLEAR -> w.clear(p.id, ask, wheelBank);
            case Protocol.WHEEL_SAME_AGAIN -> w.sameAgain(p.id, ask, wheelBank);
            case Protocol.WHEEL_DOUBLE -> w.doubleUp(p.id, ask, wheelBank);
            case Protocol.WHEEL_DONE, Protocol.WHEEL_NOT_DONE -> w.done(p.id, action == Protocol.WHEEL_DONE, wheelBank);
            case Protocol.WHEEL_MORE_TIME -> w.moreTime(p.id, wheelBank);
            default -> null;        // a newer player's ask: not for this host
        };
        if (why != null) notice(p, why);
    }

    /** {@code p} sits down at roulette table {@code w}: on the free stool nearest them, held there. */
    private void sitAtWheel(Player p, Roulette w) {
        sitOnStool(p, w.id(), w.label(), Roulette.SEATS, i -> w.seat(i).player == 0, i -> w.sit(p.id, i, wheelBank));
    }

    /**
     * {@code p} sits down at casino table {@code id} of {@code seats} stools ({@code free} says which are free, and
     * {@code sit} sits them on one: null, or why not): on the free stool nearest them, held there.
     */
    private void sitOnStool(Player p, String id, String label, int seats, java.util.function.IntPredicate free,
                            java.util.function.IntFunction<String> sit) {
        if (id.equals(p.table)) return;
        World.Usable u = world.usable(id);
        if (u == null || Math.hypot(u.x() - p.state.x, u.z() - p.state.z) > TABLE_REACH) {
            notice(p, "Walk up to " + label + " to sit down.");
            return;
        }
        if (!upFromTheRest(p)) return;
        World.Seat best = null;
        double bestD = Double.MAX_VALUE;
        for (World.Seat c : world.seats(id)) {
            if (c.index() < 0 || c.index() >= seats || !free.test(c.index())) continue;
            double d = Math.hypot(c.x() - p.state.x, c.z() - p.state.z);
            if (d < bestD) {
                bestD = d;
                best = c;
            }
        }
        if (best == null) {
            notice(p, label + " is full: all " + seats + " stools are taken.");
            return;
        }
        String why = sit.apply(best.index());
        if (why != null) {
            notice(p, why);
            return;
        }
        p.table = id;
        p.chair = best;
        Move.sit(p.state, best);
        p.state.quantize();
        log(p.name + " sat down at " + label + ".");
        updateRoster();
    }

    /**
     * Every roulette table moved on a tick; everyone told of each that changed - at once when its phase did, else
     * at most every {@link #WHEEL_EVERY} ticks (all the chips put down meanwhile in one message).
     */
    private void wheels() {
        for (Roulette w : wheels.values()) {
            w.update(1.0 / Move.TICK_RATE, wheelBank);
            for (int id : w.takeStood()) {
                Player p = players.get(id);
                if (p == null || !w.id().equals(p.table)) continue;
                notice(p, "You're out of tokens for the smallest bet at " + w.label() + ", so you got up.");
                World.Seat chair = p.chair;
                p.table = null;
                p.chair = null;
                if (chair != null) {
                    Move.standUp(world, p.state, chair);
                    p.state.quantize();
                }
                updateRoster();
            }
            int[] sent = wheelSent.computeIfAbsent(w.id(), k -> new int[]{0, -WHEEL_EVERY, -1});
            if (w.takeChanged()) sent[0] = 1;
            if (sent[0] != 0 && (sent[2] != w.phase().ordinal() || tick - sent[1] >= WHEEL_EVERY)) {
                sent[0] = 0;
                sent[1] = tick;
                sent[2] = w.phase().ordinal();
                broadcast(wheelState(w).encode(), null);
            }
        }
    }

    /**
     * Whether {@code id} still has bets riding a spin at a roulette table (or hands out at a blackjack table, a
     * slot machine's reels turning, or a play of the claw machine on).
     */
    private boolean riding(int id) {
        for (Roulette w : wheels.values()) {
            for (int i = 0; i < Roulette.SEATS; i++) if (w.seat(i).player == id) return true;
        }
        for (Blackjack b : blackjacks.values()) {
            for (int i = 0; i < Blackjack.SEATS; i++) if (b.seat(i).player == id) return true;
        }
        for (Slots m : slots.values()) if (m.player() == id) return true;
        for (Claw c : cranes.values()) if (c.crane().owes(id)) return true;
        return false;
    }

    /** How roulette table {@code w} stands (the same for everyone). */
    private Protocol.WheelState wheelState(Roulette w) {
        List<Protocol.WheelSeat> seats = new ArrayList<>();
        for (int i = 0; i < Roulette.SEATS; i++) {
            Roulette.Seat s = w.seat(i);
            if (s.player == 0) continue;
            List<Protocol.WheelBet> bets = new ArrayList<>(s.bets.size());
            for (Map.Entry<Integer, Long> b : s.bets.entrySet()) bets.add(new Protocol.WheelBet(b.getKey(), b.getValue()));
            int flags = (s.done ? Protocol.WSEAT_DONE : 0) | (s.left ? Protocol.WSEAT_LEFT : 0)
                    | (s.won > 0 ? Protocol.WSEAT_WINNER : 0);
            Account a = accountOf(s.player);
            seats.add(new Protocol.WheelSeat(i, s.player, flags, a == null ? 0 : a.tokens(), s.won,
                    Roulette.MORE_TIMES - s.more, s.heard & 0xFFFF, s.lastStaked(), bets));
        }
        List<Integer> history = w.history();
        int[] h = new int[history.size()];
        for (int i = 0; i < h.length; i++) h[i] = history.get(i);
        return new Protocol.WheelState(w.id(), w.label(), w.least(), w.most(), w.phase().ordinal(), w.left(),
                w.length(), w.spins(), w.result(), w.seed(), h, seats, Protocol.cleanChat(w.news()));
    }

    // ------------------------------------------------------------------ the casino's blackjack tables

    /** The least and the most bet at blackjack table {@code id}, or null when it is no blackjack table. */
    static long[] blackjackLimits(String id) {
        return switch (id) {
            case "blackjack_1" -> new long[]{1, 100};
            case "blackjack_2" -> new long[]{2, 200};
            case "blackjack_3" -> new long[]{5, 500};
            case "blackjack_4" -> new long[]{10, 1000};
            default -> id.startsWith("blackjack_") ? new long[]{1, 100} : null;
        };
    }

    /** {@code p} asks blackjack table {@code id}: their bet, ready, more time, insurance, or a move on their turn. */
    private void blackjackAsk(Player p, String id, int action, long amount, int hand, int cards, int ask) {
        Blackjack b = blackjacks.get(id);
        if (b == null || !id.equals(p.table)) return;
        String why = switch (action) {
            case Protocol.BJ_BET -> b.bet(p.id, amount, ask, wheelBank);
            case Protocol.BJ_DONE, Protocol.BJ_NOT_DONE -> b.done(p.id, action == Protocol.BJ_DONE, wheelBank);
            case Protocol.BJ_MORE_TIME -> b.moreTime(p.id, wheelBank);
            case Protocol.BJ_INSURE -> b.insure(p.id, amount > 0, wheelBank);
            case Protocol.BJ_HIT -> b.move(p.id, Blackjack.HIT, hand, cards, wheelBank);
            case Protocol.BJ_STAND -> b.move(p.id, Blackjack.STAND, hand, cards, wheelBank);
            case Protocol.BJ_DOUBLE -> b.move(p.id, Blackjack.DOUBLE, hand, cards, wheelBank);
            case Protocol.BJ_SPLIT -> b.move(p.id, Blackjack.SPLIT, hand, cards, wheelBank);
            default -> null;        // a newer player's ask: not for this host
        };
        if (why != null) notice(p, why);
    }

    /** {@code p} sits down at blackjack table {@code b}: on the free stool nearest them, held there. */
    private void sitAtBlackjack(Player p, Blackjack b) {
        sitOnStool(p, b.id(), b.label(), Blackjack.SEATS, i -> b.seat(i).player == 0, i -> b.sit(p.id, i, wheelBank));
    }

    /**
     * Every blackjack table moved on a tick; everyone told of each that changed - at once when its phase did, else
     * at most every {@link #WHEEL_EVERY} ticks (as for the roulette tables).
     */
    private void blackjacks() {
        for (Blackjack b : blackjacks.values()) {
            b.update(1.0 / Move.TICK_RATE, wheelBank);
            for (int id : b.takeStood()) {
                Player p = players.get(id);
                if (p == null || !b.id().equals(p.table)) continue;
                notice(p, "You're out of tokens for the smallest bet at " + b.label() + ", so you got up.");
                World.Seat chair = p.chair;
                p.table = null;
                p.chair = null;
                if (chair != null) {
                    Move.standUp(world, p.state, chair);
                    p.state.quantize();
                }
                updateRoster();
            }
            int[] sent = blackjackSent.computeIfAbsent(b.id(), k -> new int[]{0, -WHEEL_EVERY, -1});
            if (b.takeChanged()) sent[0] = 1;
            // (a card dealt or a move made goes at once: the next one follows close behind)
            boolean play = b.phase() != Blackjack.Phase.OPEN && b.phase() != Blackjack.Phase.BETTING;
            if (sent[0] != 0 && (play || sent[2] != b.phase().ordinal() || tick - sent[1] >= WHEEL_EVERY)) {
                sent[0] = 0;
                sent[1] = tick;
                sent[2] = b.phase().ordinal();
                broadcast(blackjackState(b).encode(), null);
            }
        }
    }

    /** How blackjack table {@code b} stands (the same for everyone: the dealer's second card hidden till it turns). */
    private Protocol.BlackjackState blackjackState(Blackjack b) {
        List<Protocol.BlackjackSeat> seats = new ArrayList<>();
        for (int i = 0; i < Blackjack.SEATS; i++) {
            Blackjack.Seat s = b.seat(i);
            if (s.player == 0) continue;
            List<Protocol.BlackjackHand> hands = new ArrayList<>(s.hands.size());
            for (Blackjack.Hand h : s.hands) {
                int[] cards = new int[Math.min(Protocol.BJ_MOST_CARDS, h.cards.size())];
                for (int c = 0; c < cards.length; c++) cards[c] = h.cards.get(c);
                int flags = (h.doubled ? Protocol.BJH_DOUBLED : 0) | (h.split ? Protocol.BJH_SPLIT : 0)
                        | (h.splitAces ? Protocol.BJH_SPLIT_ACES : 0) | (h.done ? Protocol.BJH_DONE : 0);
                hands.add(new Protocol.BlackjackHand(h.bet, flags, h.result, h.won, cards));
            }
            int flags = (s.done ? Protocol.BJS_DONE : 0) | (s.left ? Protocol.BJS_LEFT : 0)
                    | (s.answered ? Protocol.BJS_ANSWERED : 0) | (s.insuranceLost ? Protocol.BJS_INSURANCE_LOST : 0)
                    | (b.phase() == Blackjack.Phase.RESULTS && s.won > s.staked() ? Protocol.BJS_WINNER : 0);
            Account a = accountOf(s.player);
            seats.add(new Protocol.BlackjackSeat(i, s.player, flags, a == null ? 0 : a.tokens(), s.bet, s.last,
                    s.insurance, s.won, Blackjack.MORE_TIMES - s.more, s.heard & 0xFFFF, hands));
        }
        int[] dealer = b.dealerShown();
        if (dealer.length > Protocol.BJ_MOST_CARDS) dealer = java.util.Arrays.copyOf(dealer, Protocol.BJ_MOST_CARDS);
        int dealerFlags = (b.holeShown() ? Protocol.BJD_SHOWN : 0) | (b.dealerBlackjackShown() ? Protocol.BJD_BLACKJACK : 0);
        return new Protocol.BlackjackState(b.id(), b.label(), b.least(), b.most(), b.phase().ordinal(), b.left(),
                b.length(), b.round(), b.cardsLeft(), b.shoeSize(), b.shuffling(), dealer, dealerFlags, b.actor(),
                b.actorHand(), seats, Protocol.cleanChat(b.news()));
    }

    // ------------------------------------------------------------------ the casino's slot machines

    /** The least and the most on a line at slot machine {@code id}, or null when it is no slot machine. */
    static long[] slotLimits(String id) {
        if (!id.startsWith("slots_")) return null;
        int n;
        try {
            n = Integer.parseInt(id.substring("slots_".length()));
        } catch (NumberFormatException e) {
            return new long[]{1, 10};
        }
        // (the two banks on the left as you come in: 1 to 10 a line; the two on the right: 5 to 50)
        return n <= 16 ? new long[]{1, 10} : new long[]{5, 50};
    }

    /** {@code p} asks slot machine {@code id}: a pull of the handle. */
    private void slotAsk(Player p, String id, int action, long lineBet, int lines, int ask) {
        Slots m = slots.get(id);
        if (m == null || !id.equals(p.table)) return;
        String why = switch (action) {
            case Protocol.SLOT_SPIN -> m.spin(p.id, lineBet, lines, ask, wheelBank);
            default -> null;        // a newer player's ask: not for this host
        };
        if (why != null) notice(p, why);
    }

    /** {@code p} sits down at slot machine {@code m}: on its stool, held there. */
    private void sitAtSlot(Player p, Slots m) {
        if (m.id().equals(p.table)) return;
        World.Usable u = world.usable(m.id());
        if (u == null || Math.hypot(u.x() - p.state.x, u.z() - p.state.z) > TABLE_REACH) {
            notice(p, "Walk up to " + m.label() + " to sit down.");
            return;
        }
        List<World.Seat> stools = world.seats(m.id());
        if (stools.isEmpty()) return;
        if (m.player() != 0 && !m.playing(p.id)) {
            notice(p, m.sit(p.id, wheelBank));
            return;
        }
        if (!upFromTheRest(p)) return;
        String why = m.sit(p.id, wheelBank);
        if (why != null) {
            notice(p, why);
            return;
        }
        World.Seat stool = stools.get(0);
        p.table = m.id();
        p.chair = stool;
        Move.sit(p.state, stool);
        p.state.quantize();
        log(p.name + " sat down at " + m.label() + ".");
        updateRoster();
    }

    /**
     * Every slot machine moved on a tick: each spin paid as its reels land, those out of tokens stood up, everyone
     * told of each machine that changed, and the whole lobby of a big win.
     */
    private void slots() {
        for (Slots m : slots.values()) {
            m.update(1.0 / Move.TICK_RATE, wheelBank);
            for (int id : m.takeStood()) {
                Player p = players.get(id);
                if (p == null || !m.id().equals(p.table)) continue;
                notice(p, "You're out of tokens for a line at " + m.label() + ", so you got up.");
                World.Seat chair = p.chair;
                p.table = null;
                p.chair = null;
                if (chair != null) {
                    Move.standUp(world, p.state, chair);
                    p.state.quantize();
                }
                updateRoster();
            }
            String shout = m.takeShout();
            if (shout != null) {
                hostSays(shout);
                log(shout);
            }
            if (m.takeChanged()) broadcast(slotState(m).encode(), null);
        }
    }

    /** How slot machine {@code m} stands (the same for everyone). */
    private Protocol.SlotState slotState(Slots m) {
        Account a = m.player() == 0 ? null : accountOf(m.player());
        return new Protocol.SlotState(m.id(), m.label(), m.themeIndex(), m.least(), m.most(), m.phase().ordinal(),
                m.left(), m.length(), m.spins(), m.from(), m.stops(), m.player(), m.gone(), a == null ? 0 : a.tokens(),
                m.lineBet(), m.lines(), m.won(), m.played(), m.heard() & 0xFFFF, Protocol.cleanChat(m.news()));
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
        gone(p);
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
            if (in.emote != 0 && !mayPlay(p, in.emote)) in.emote = 0;
            Move.step(world, p.state, in);
            p.state.quantize();
            p.played = in.seq;
            p.last = in;
            p.budget--;
            moved = true;
            // (at a claw machine's controls: a tick of its claw, steered by the input)
            Claw claw = p.cabinet == null ? null : cranes.get(p.cabinet);
            if (claw != null) claw.crane().operate(p.id, in.moveX, in.moveZ, in.has(Crane.DROP_BUTTON), random);
            // (at a pinball table: a tick of it, by the flipper buttons, the plunger and the stick)
            PinballAt pin = p.cabinet == null ? null : pinballs.get(p.cabinet);
            if (pin != null) pin.pinball().operate(p.id, in.buttons, in.moveX, in.moveZ);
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
        snapshotsSent++;
        List<Protocol.Entry> everyone = entries();
        List<Protocol.Hockey> rinks = hockeyEntries();
        List<Protocol.ClawMachine> claws = craneEntries();
        List<Protocol.Pin> pins = pinballEntries(snapshotsSent);
        byte[] entries = Protocol.snapshotEntries(everyone, rinks, claws, pins), without = null;
        Map<Integer, byte[]> trimmed = null;
        ArenaHost a = arena;
        for (Player p : players.values()) {
            // (in the looter-shooter's room they see nothing of the lobby: six a second keep them in touch)
            if (a != null && snapshotsSent % 10 != 0 && a.has(p.id)) continue;
            // (in another room than the claw machines and the pinball tables - the casino - a few a second carry them)
            int room = world.roomAt(p.state.x, p.state.z);
            boolean near = claws.isEmpty() && pins.isEmpty() || snapshotsSent % 6 == 0 || craneRooms.contains(room)
                    || pinballRooms.contains(room);
            if (!near) {
                if (without == null) without = Protocol.snapshotEntries(everyone, rinks, List.of());
                sendSnapshotTo(p, without);
            } else if (entries.length <= SNAPSHOT_ROOM || pins.size() < 2) {
                sendSnapshotTo(p, entries);
            } else {
                // (games on at every pinball table, and a crowd: more than a datagram holds - the table the player
                // is at, and one other in turn)
                PinballAt at = p.cabinet == null ? null : pinballs.get(p.cabinet);
                int mine = at == null ? -1 : at.table().number();
                if (trimmed == null) trimmed = new HashMap<>();
                sendSnapshotTo(p, trimmed.computeIfAbsent(mine, k -> fewer(everyone, rinks, claws, pins, k)));
            }
        }
    }

    /** Room in a datagram for a snapshot's entries (past its magic, type, tick and ack). */
    static final int SNAPSHOT_ROOM = Protocol.MAX_DATAGRAM - 13;

    /** A snapshot's entries with fewer pinball tables: table {@code mine} (-1: none) and one other in turn, if it fits. */
    private byte[] fewer(List<Protocol.Entry> everyone, List<Protocol.Hockey> rinks, List<Protocol.ClawMachine> claws,
                         List<Protocol.Pin> pins, int mine) {
        Protocol.Pin own = null, turn = null;
        int k = Math.floorMod(snapshotsSent, pins.size());
        for (int i = 0; i < pins.size(); i++) {
            Protocol.Pin pin = pins.get(i);
            if (pin.table() == mine) own = pin;
            else if (turn == null || i == k) turn = pin;
        }
        List<Protocol.Pin> two = new ArrayList<>(2);
        if (own != null) two.add(own);
        if (turn != null) two.add(turn);
        byte[] e = Protocol.snapshotEntries(everyone, rinks, claws, two);
        if (e.length <= SNAPSHOT_ROOM || two.size() < 2) return e;
        return Protocol.snapshotEntries(everyone, rinks, claws, List.of(two.get(0)));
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

    /** {@code p} is leaving the lobby: up from their cabinet, and their account noted as seen. */
    private void gone(Player p) {
        getUp(p);
        leaveTable(p);
        // (bets riding a roulette spin stay down: paid to the account as the ball lands; a slot machine's
        // reels land all the same)
        for (Roulette w : wheels.values()) {
            for (int i = 0; i < Roulette.SEATS; i++) {
                if (w.seat(i).player == p.id) riders.put(p.id, new Rider(p.account, p.name));
            }
        }
        // (and hands out at a blackjack table stand and ride: paid as the round ends)
        for (Blackjack b : blackjacks.values()) {
            for (int i = 0; i < Blackjack.SEATS; i++) {
                if (b.seat(i).player == p.id) riders.put(p.id, new Rider(p.account, p.name));
            }
        }
        for (Slots m : slots.values()) if (m.player() == p.id) riders.put(p.id, new Rider(p.account, p.name));
        // (and a play of the claw machine goes on: what goes down the chute is paid to the account)
        for (Claw c : cranes.values()) if (c.crane().owes(p.id)) riders.put(p.id, new Rider(p.account, p.name));
        p.account.seen(clock.instant().toString());
        vaultChanged();
    }

    private void housekeeping() {
        long now = System.nanoTime();
        for (var g : new ArrayList<>(guests.entrySet())) {
            Guest guest = g.getValue();
            double waited = (now - guest.since) / 1e9;
            if (guest.hello == null ? waited > HELLO_TIMEOUT : waited > SIGN_IN_TIMEOUT && !guest.checking) {
                guests.remove(g.getKey());
                g.getKey().send(Protocol.reject(guest.hello == null ? "The game did not say hello in time."
                        : "Signing in took too long. Connect again to try once more."));
                g.getKey().closeAfterSending(guest.hello == null ? "did not say hello" : "did not sign in");
            }
        }
        for (Player p : new ArrayList<>(players.values())) {
            p.chatAllowance = Math.min(4, p.chatAllowance + 0.5);
            p.petAllowance = Math.min(4, p.petAllowance + 1);
            p.jukeboxAllowance = Math.min(4, p.jukeboxAllowance + 1);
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
            World.Usable at = p.cabinet == null ? null : cabinets.get(p.cabinet);
            if (at == null && p.cabinet != null && (hockey.containsKey(p.cabinet) || cranes.containsKey(p.cabinet)
                    || pinballs.containsKey(p.cabinet))) {
                at = world.usable(p.cabinet);
            }
            Holdem t = p.table == null ? null : tables.get(p.table);
            Roulette w = p.table == null ? null : wheels.get(p.table);
            Blackjack b = p.table == null ? null : blackjacks.get(p.table);
            Slots m = p.table == null ? null : slots.get(p.table);
            list.add(new PlayerInfo(p.id, p.name, p.pingMs, p.udpOk, (now - p.joined) / 1e9, p.link.bytesIn(),
                    p.link.bytesOut(), p.account.tokens(), arena != null && ARENA_CABINET.equals(p.cabinet) ? ArenaGame.TITLE
                    : at != null ? at.label() : t != null ? t.label()
                    : w != null ? w.label() : b != null ? b.label() : m != null ? m.label() : null));
        }
        roster = List.copyOf(list);
    }

    /** The accounts and bans as the host's screen lists them (copies). */
    private void updateAccounts() {
        List<AccountInfo> list = new ArrayList<>(vault.size());
        for (Account a : vault.accounts()) {
            list.add(new AccountInfo(a.name(), a.tokens(), a.tickets(), a.prizes(), a.games(), a.wins(), a.lastSeen(),
                    inLobby(a), a.pinReset(), vault.bannedAccount(a.name()) != null, a.unlocks().size()));
        }
        accountList = List.copyOf(list);
        List<BanInfo> bl = new ArrayList<>();
        for (int i = 0; i < vault.bans().size(); i++) {
            Vault.Ban b = vault.bans().get(i);
            bl.add(new BanInfo(i, b.account(), b.address() != null, b.why(), b.when()));
        }
        banList = List.copyOf(bl);
    }

    /** Something in the vault changed: written soon (within half a second), not on every change. */
    private void vaultChanged() {
        vaultDirty = true;
    }

    /** Write the vault: its snapshot made here, sealed and written by the vault's own thread (or now, closing). */
    private void saveVault(boolean now) {
        vaultDirty = false;
        String snapshot = vault.snapshot();
        updateAccounts();
        Runnable write = () -> {
            try {
                vault.write(snapshot);
            } catch (IOException e) {
                log("Could not save the accounts: " + e.getMessage());
            }
        };
        if (now) write.run();
        else vaultWriter.execute(write);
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
            gone(p);
            players.remove(id);
            broadcast(Protocol.left(id, "was removed by the host"), null);
            hostSays(p.name + " was removed by the host.");
            log(p.name + " was removed.");
            p.link.closeAfterSending("kicked");
            updateRoster();
        }));
    }

    /**
     * Ban a player who is in the lobby: their account, and the internet
     * address they are connected from (unless it is one of this computer's
     * own), so neither comes back. The only time the host keeps anyone's
     * address.
     */
    public void ban(int id, String why) {
        events.add(new Command(() -> {
            Player p = players.get(id);
            if (p == null) return;
            InetAddress a = p.link.remoteAddress();
            boolean keepAddress = a != null && !thisComputer(a);
            String reason = why == null ? "" : Protocol.cleanChat(why);
            vault.ban(new Vault.Ban(p.account.name(), keepAddress ? a.getHostAddress() : null, reason,
                    clock.instant().toString()));
            p.link.send(Protocol.reject("You were banned from this lobby" + (reason.isBlank() ? "." : ": " + reason)));
            gone(p);
            players.remove(id);
            broadcast(Protocol.left(id, "was banned by the host"), null);
            hostSays(p.name + " was banned by the host.");
            log(p.name + " was banned" + (keepAddress ? ", their account and address" : ", their account") + ".");
            p.link.closeAfterSending("banned");
            saveVault(false);
            updateRoster();
        }));
    }

    /** Whether {@code a} is one of this computer's own addresses (never kept in a ban: it would shut out the host). */
    static boolean thisComputer(InetAddress a) {
        if (a.isLoopbackAddress() || a.isAnyLocalAddress()) return true;
        try {
            return java.net.NetworkInterface.getByInetAddress(a) != null;
        } catch (java.net.SocketException e) {
            return false;
        }
    }

    /** Lift ban {@code index} (as {@link #bans} lists them). */
    public void unban(int index) {
        events.add(new Command(() -> {
            Vault.Ban b = vault.unban(index);
            if (b == null) return;
            log("The ban on " + (b.account() == null ? "an address" : b.account()) + " was lifted.");
            saveVault(false);
        }));
    }

    /** Clear {@code name}'s PIN: the next sign-in to it sets a new one (for a player who forgot theirs). */
    public void resetPin(String name) {
        events.add(new Command(() -> {
            Account a = vault.find(name);
            if (a == null) {
                log("No account called " + Protocol.cleanChat(name) + ".");
                return;
            }
            a.setPin(null);
            wrongPins.remove(a.key());
            resting.remove(a.key());
            log(a.name() + "'s PIN was reset: the next sign-in to it sets a new one.");
            saveVault(false);
        }));
    }

    /**
     * The host gives {@code tokens} and {@code tickets} to the account called
     * {@code name} (in any case) - or, with no name (null), to everyone in the
     * lobby, each the same. A minus takes them back, never below none. At most
     * {@link #MAX_GIFT} of each at a time. A player in the lobby is told at
     * once; an account that is not in it is told when its player next joins.
     */
    public void give(String name, long tokens, long tickets) {
        long t = Math.max(-MAX_GIFT, Math.min(MAX_GIFT, tokens)), k = Math.max(-MAX_GIFT, Math.min(MAX_GIFT, tickets));
        if (t == 0 && k == 0) return;
        events.add(new Command(() -> {
            if (name == null) {
                if (players.isEmpty()) {
                    log("No one is in the lobby to give to.");
                    return;
                }
                for (Player p : players.values()) gift(p.account, p, t, k);
                log("The host " + Tokens.gift(t, k, "everyone in the lobby (" + Tokens.count(players.size(), "player")
                        + ")") + (players.size() > 1 ? ", each." : "."));
            } else {
                Account a = vault.find(name);
                if (a == null) {
                    log("No account called " + Protocol.cleanChat(name) + ".");
                    return;
                }
                Player in = null;
                for (Player p : players.values()) if (p.account == a) in = p;
                long[] changed = gift(a, in, t, k);
                if (changed[0] == 0 && changed[1] == 0) {
                    log(a.name() + " had none of that to take back.");
                    return;
                }
                log("The host " + Tokens.gift(changed[0], changed[1], a.name()) + (in == null
                        ? " (not in the lobby: told when they next join)." : "."));
            }
            saveVault(false);
            updateRoster();
        }));
    }

    /** One account's gift: changed, and its player told if they are in the lobby ({@code in}). Returns what changed. */
    private long[] gift(Account a, Player in, long tokens, long tickets) {
        long[] changed = a.give(tokens, tickets, in == null);
        if (in != null && (changed[0] != 0 || changed[1] != 0)) {
            wallet(in, changed[0], changed[1], 0, Protocol.WALLET_GIFT, "The host " + Tokens.gift(changed[0],
                    changed[1], "you") + ".");
        }
        return changed;
    }

    /**
     * The host's override (1025 on the number pad, in the host's own game):
     * player {@code id} - the host's own, connected from this computer - is
     * shown every cosmetic there is, to look at and wear, without unlocking
     * any of it; off again, they are back to what their account owns.
     */
    public void override(int id, boolean on) {
        events.add(new Command(() -> {
            Player p = players.get(id);
            if (p == null || p.override == on) return;
            java.net.InetAddress from = p.link.remoteAddress();
            if (from != null && !thisComputer(from)) return;           // (only the host's own game, here)
            p.override = on;
            log("The host's cosmetics override (1025) is " + (on ? "on" : "off") + " for " + p.name + ".");
            sendUnlocks(p);
            restyle(p);
        }));
    }

    /** Every account (a copy, refreshed as they change). */
    public List<AccountInfo> accounts() {
        return accountList;
    }

    /** Every ban (a copy). */
    public List<BanInfo> bans() {
        return banList;
    }

    /** Where the accounts are kept (null when nowhere). */
    public java.nio.file.Path vaultFolder() {
        return vault.folder();
    }

    /** The PIN the arcade's own bots use for {@code name} here ({@link Vault#botPin}). */
    public String botPin(String name) {
        return vault.botPin(name);
    }

    /** The clock the daily tokens go by (the tests set one; before anyone joins). */
    void useClock(Clock c) {
        clock = c;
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
        // (a run cut short: half the coins come home, as when somebody leaves it)
        if (arena != null) arena.close();
        byte[] bye = Protocol.reject("The host closed the lobby.");
        // a round cut short by the lobby closing: everyone's stake back
        for (Match m : matches.values()) refund(m);
        matches.clear();
        for (Hockey h : hockey.values()) refund(h.match());
        // (and a hand cut short: everything put in it back)
        for (Holdem t : tables.values()) t.refundAll(tableBank);
        tables.clear();
        // (and bets on a spin the ball never finished)
        for (Roulette w : wheels.values()) w.refundAll(wheelBank);
        wheels.clear();
        // (and a blackjack round never finished)
        for (Blackjack b : blackjacks.values()) b.refundAll(wheelBank);
        blackjacks.clear();
        // (and a slot machine's spin that never landed)
        for (Slots m : slots.values()) m.refundAll(wheelBank);
        slots.clear();
        // (and a play of a claw machine that has won nothing yet)
        for (Claw c : cranes.values()) {
            if (c.crane().unfinished() && c.crane().player() != 0) wheelBank.give(c.crane().player(), Crane.PRICE);
        }
        // (and a pinball game on: it ends there, its score paid)
        for (PinballAt t : pinballs.values()) {
            t.pinball().end();
            for (Pinball.Over over : t.pinball().takeOvers()) paid(t, over);
        }
        riders.clear();
        for (Player p : new ArrayList<>(players.values())) {
            gone(p);
            p.link.send(bye);
            p.link.closeAfterSending("the lobby closed");
        }
        pinWork.shutdownNow();
        jukeboxReader.shutdownNow();
        vaultWriter.shutdown();
        try {
            vaultWriter.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        saveVault(true);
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
