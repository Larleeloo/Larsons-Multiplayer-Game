package com.larsons.game.net;

import com.larsons.game.crane.Crane;
import com.larsons.game.hockey.Rink;
import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Interpolator;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.Predictor;
import com.larsons.game.lobby.World;
import com.larsons.game.pinball.Pinball;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Trip;
import com.larsons.game.tokens.Owned;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Being in a lobby, as the game's own thread sees it: signing in, who is here
 * and how they look, the chat, the player's tokens, the cabinets' games, the
 * player's own movement played ahead of the host ({@link Predictor}) and
 * everyone else drawn smoothly a moment behind ({@link Interpolator}). The
 * game calls {@link #update} once a frame with what the player is asking for,
 * then draws {@link #me} and {@link #others}.
 */
public final class Session implements AutoCloseable {

    /** A name and PIN to sign in with as soon as the host asks (bots, tests, {@code --pin}). */
    public record Credentials(String name, String pin) {}

    /** A cabinet's game as last heard, and when ({@link System#nanoTime}): its seconds left count down from then. */
    public record Cabinet(Protocol.MatchState state, long heard) {
        /** Seconds left in its phase now. */
        public double left() {
            return Math.max(0, state.left() - (System.nanoTime() - heard) / 1e9);
        }

        /** {@code id}'s seat there, or null. */
        public Protocol.Seat seat(int id) {
            for (Protocol.Seat s : state.seats()) if (s.id() == id) return s;
            return null;
        }
    }

    /**
     * An air hockey table as a snapshot had it: the host's tick, the last of this player's inputs the host had
     * played by then (its mallet aimed as that one said), and the table.
     */
    public record RinkFrame(int tick, int ack, Rink rink) {}

    /**
     * A claw machine as a snapshot had it: the host's tick, the last of this player's inputs the host had played by
     * then (its claw steered as that one said), and the machine.
     */
    public record CraneFrame(int tick, int ack, Crane crane) {}

    /**
     * A pinball table as a snapshot had it: the host's tick, the last of this player's inputs the host had played by
     * then (its flippers worked as that one said), and the table.
     */
    public record PinballFrame(int tick, int ack, Pinball pinball) {}

    /** A casino table as last heard, and when ({@link System#nanoTime}): its seconds left count down from then. */
    public record Table(Protocol.TableState state, long heard) {
        /** Seconds left of its countdown, turn or results now. */
        public double left() {
            return Math.max(0, state.left() - (System.nanoTime() - heard) / 1e9);
        }

        /** The seat {@code id} sits in, or null. */
        public Protocol.TableSeat seatOf(int id) {
            return state.seatOf(id);
        }
    }

    /** A roulette table as last heard, and when ({@link System#nanoTime}): its seconds left count down from then. */
    public record Wheel(Protocol.WheelState state, long heard) {
        /** Seconds left of its clock, its spin or its results now. */
        public double left() {
            return Math.max(0, state.left() - (System.nanoTime() - heard) / 1e9);
        }

        /** The stool {@code id} sits on, or null. */
        public Protocol.WheelSeat seatOf(int id) {
            return state.seatOf(id);
        }
    }

    /** A blackjack table as last heard, and when ({@link System#nanoTime}): its seconds left count down from then. */
    public record Blackjack(Protocol.BlackjackState state, long heard) {
        /** Seconds left of its clock now. */
        public double left() {
            return Math.max(0, state.left() - (System.nanoTime() - heard) / 1e9);
        }

        /** The stool {@code id} sits on, or null. */
        public Protocol.BlackjackSeat seatOf(int id) {
            return state.seatOf(id);
        }
    }

    /** One of the player's asks of a roulette table the host has not said it heard yet: its number, what, where, how much. */
    record WheelAsk(int ask, int action, int spot, long amount) {}

    /** A slot machine as last heard, and when ({@link System#nanoTime}): its seconds left count down from then. */
    public record Slot(Protocol.SlotState state, long heard) {
        /** Seconds left of its spin now. */
        public double left() {
            return Math.max(0, state.left() - (System.nanoTime() - heard) / 1e9);
        }

        /** Seconds into its spin now ({@code casino/Reels.reel}'s time; its whole length once it has landed). */
        public double into() {
            return state.length() - left();
        }

        /** Whether {@code id} plays it. */
        public boolean playedBy(int id) {
            return state.playedBy(id);
        }
    }

    /** Someone in the lobby. */
    public static final class Person {
        public final int id;
        public final String name;
        public Appearance look;
        public int pingMs = -1;

        Person(int id, String name, Appearance look) {
            this.id = id;
            this.name = name;
            this.look = look;
        }
    }

    /**
     * The jukebox's song playing, as this game has it: the host's word on it,
     * and when its first moment was by this computer's clock ({@link
     * System#nanoTime}; in the future while it is about to start).
     */
    public record Playing(Protocol.JukeboxEntry entry, long start) {
        /** Seconds into it now (below 0: it starts in that long). */
        public double elapsed() {
            return (System.nanoTime() - start) / 1e9;
        }
    }

    /** A line of the chat; {@code from} is 0 for the host's own messages. */
    public record Line(long when, int from, String name, String text) {}

    /** Chat lines kept. */
    static final int CHAT_LINES = 120;

    private final Client client;
    private Protocol.Welcome welcome;
    private World world;
    private int myId = -1;
    private Predictor me;
    private final Interpolator others = new Interpolator();
    /** The air hockey tables, by number: the last snapshots' worth of each (about a second and a half). */
    private final Map<Integer, ArrayDeque<RinkFrame>> rinks = new HashMap<>();
    /** The claw machines, by number: the last snapshots' worth of each. */
    private final Map<Integer, ArrayDeque<CraneFrame>> cranes = new HashMap<>();
    /** The pinball tables, by number: the last snapshots' worth of each. */
    private final Map<Integer, ArrayDeque<PinballFrame>> pinballs = new HashMap<>();
    /** Their high scores and the looter-shooter's, by id. */
    private Map<String, List<Protocol.HighScore>> highScores = Map.of();
    private final Map<Integer, Person> people = new LinkedHashMap<>();
    private final ArrayDeque<Line> chat = new ArrayDeque<>();
    private final ArrayDeque<PlayerInput> sent = new ArrayDeque<>();
    private final PlayerState drawnMe = new PlayerState();
    private String ended;
    private boolean refused;
    private double ticks;
    private int chatSeen;
    private float spawnYaw;
    private Protocol.SignInPrompt prompt;
    private Protocol.SignInFailed failure;
    private boolean signingIn;
    private Credentials auto;
    private boolean autoCreating;
    private String account;
    private Protocol.Wallet wallet;
    private final List<Protocol.Wallet> walletNews = new ArrayList<>();
    private final Map<String, Cabinet> cabinets = new LinkedHashMap<>();
    private final Map<String, Table> tables = new LinkedHashMap<>();
    private final Map<String, Wheel> wheels = new LinkedHashMap<>();
    /** The player's asks of roulette table {@link #wheelAsked} the host has not heard yet, oldest first; the last ask's number. */
    private final List<WheelAsk> wheelAsks = new ArrayList<>();
    private String wheelAsked;
    private int askNumber;
    private final Map<String, Blackjack> blackjacks = new LinkedHashMap<>();
    /** The player's last bet at blackjack table {@link #betAsked} the host has not heard yet: its ask's number (0: none), how much. */
    private int betAsk;
    private long betAmount;
    private String betAsked;
    private final Map<String, Slot> slots = new LinkedHashMap<>();
    /** The player's spin of slot machine {@link #slotAsked} the host has not heard yet (its ask's number; 0: none). */
    private int slotAsk;
    private String slotAsked;
    private Protocol.Unlocks unlocks;
    private Owned owned = Owned.NOTHING;
    private int unlocksSeen;
    private final List<Protocol.PetAction> petNews = new ArrayList<>();
    private Protocol.JukeboxState jukebox;
    private long jukeboxHeard;
    private List<Protocol.JukeboxSong> jukeboxSongs = List.of(), listing;
    private int jukeboxListings;

    /** The looter-shooter as the host last told it; the player's way through it while they are in it (null: they are not). */
    private Protocol.ArenaState arena;
    private Trip trip;
    /** What was said of it before the player was known to be in: the host's lobby and its rooms do not wait for each other. */
    private final List<java.util.function.Consumer<Trip>> early = new ArrayList<>();
    private String arenaTrouble;

    private Session(Client client) {
        this.client = client;
    }

    /**
     * Start joining {@code host}:{@code port}; the host will ask the player to
     * sign in ({@link #signInPrompt}), and the session is {@link #joined} once
     * it lets them in.
     */
    public static Session join(String host, int port, String name, Appearance look) {
        return new Session(Client.connect(host, port, name, look.toLine()));
    }

    /** As {@link #join}, signing in as {@code as} by itself (making the account if there is none). */
    public static Session join(String host, int port, Appearance look, Credentials as) {
        Session s = new Session(Client.connect(host, port, as.name(), look.toLine()));
        s.auto = as;
        return s;
    }

    /**
     * One frame of {@code dt} seconds: take in what arrived, play the ticks
     * that fall in this frame with {@code want} (the player's stick, look and
     * buttons now; an emote in it is asked for once), send them, and move the
     * others' clock on.
     */
    public void update(double dt, PlayerInput want) {
        for (Client.Event e : client.poll()) take(e);
        enterArena();
        if (me == null || world == null) return;
        if (trip != null) {
            // in the looter-shooter: here they stand where they stood, and nothing need be said
            ticks = 0;
            sent.clear();
            others.advance(dt);
            return;
        }
        ticks += dt * Move.TICK_RATE;
        int fresh = 0;
        while (ticks >= 1 && fresh < 8) {
            ticks -= 1;
            sent.addLast(me.step(world, want));
            want.emote = 0;
            fresh++;
        }
        if (ticks > 8) ticks = 0;           // a long hitch: let those ticks go rather than racing
        while (sent.size() > 32) sent.pollFirst();
        if (fresh > 0) client.sendInputs(new ArrayList<>(sent), fresh);
        me.fade(dt);
        others.advance(dt);
    }

    // ------------------------------------------------------------------ the looter-shooter

    /** Into the looter-shooter or out of it, as the host has it, and on from room to room. */
    private void enterArena() {
        int place = arena == null || !arena.open() ? -1 : arena.place(myId);
        if (place < 0) {
            if (trip != null) {
                client.arena(null);
                early.clear();
            }
            trip = null;
            return;
        }
        if (trip == null || trip.number != place) {
            Trip t = trip = new Trip(place, client::sendArena);
            client.arena((data, at) -> t.received(data, at / 1e9));
            for (var e : early) e.accept(t);
            early.clear();
        }
        trip.update();
        String trouble = trip.trouble();
        if (trouble == null) return;
        // (cannot be, with the same version of the game on both ends; but walking on other ground than the host's is no use)
        arenaTrouble = trouble;
        client.getUp();
        arena = null;
    }

    private void tell(java.util.function.Consumer<Trip> what) {
        if (trip != null) what.accept(trip);
        else if (early.size() < 64) early.add(what);
    }

    /** The looter-shooter as the host last told it: whether it is open, at which cabinet, and who is in it (null: not told). */
    public Protocol.ArenaState arena() {
        return arena;
    }

    /** The player's way through the looter-shooter; null while they are not in it. */
    public Trip trip() {
        return trip;
    }

    /** The player's side of the room they are in there; null while they are in none, or their copy of it is still being made. */
    public Play play() {
        return trip == null ? null : trip.play();
    }

    /** Whether the host has the player in the looter-shooter. */
    public boolean inArena() {
        return arena != null && arena.open() && arena.place(myId) >= 0;
    }

    /** Ask something of the chest at home there ({@code shooter/Run}: {@code SEND_GUN} and so on), and which. */
    public void askArena(int what, int which) {
        client.askArena(what, which);
    }

    /** Why the player could not go into it, once (null: nothing went wrong). */
    public String takeArenaTrouble() {
        String t = arenaTrouble;
        arenaTrouble = null;
        return t;
    }

    /** Who has place {@code place} in it, or null. */
    public Person inPlace(int place) {
        return arena == null || place < 0 || place >= arena.in().length ? null : people.get(arena.in()[place]);
    }

    private void take(Client.Event e) {
        switch (e) {
            case Client.ArenaChanged a -> arena = a.state();
            case Client.ArenaPlaced a -> tell(t -> t.place(a.place()));
            case Client.ArenaDoorsTold a -> tell(t -> t.doors(a.doors().visit(), a.doors().doors(), a.doors().shrine()));
            case Client.ArenaStashTold a -> tell(t -> t.stash(a.stash()));
            case Client.ArenaEnded a -> tell(t -> t.over(a.over()));
            case Client.SignInAsked a -> {
                prompt = a.prompt();
                if (auto != null) send(autoCreating, auto.name(), auto.pin());
            }
            case Client.SignInFailed f -> {
                signingIn = false;
                failure = f.failure();
                if (auto != null && failure.code() == Protocol.NO_ACCOUNT && !autoCreating) {
                    autoCreating = true;
                    failure = null;
                    send(true, auto.name(), auto.pin());
                }
            }
            case Client.WalletChanged w -> {
                wallet = w.wallet();
                if (!wallet.why().isBlank()) walletNews.add(wallet);
            }
            case Client.UnlocksChanged u -> {
                unlocks = u.unlocks();
                owned = unlocks.override() ? Owned.everything(unlocks.ids()) : Owned.of(unlocks.ids());
                unlocksSeen++;
            }
            case Client.PetActed p -> {
                petNews.add(p.action());
                if (petNews.size() > 64) petNews.remove(0);
            }
            case Client.JukeboxChanged j -> {
                jukebox = j.state();
                jukeboxHeard = j.received();
            }
            case Client.JukeboxListed l -> {
                // (a long list comes in pages, in order: kept once it is whole)
                Protocol.JukeboxSongs page = l.page();
                if (page.from() == 0) listing = new ArrayList<>(page.total());
                if (listing != null && listing.size() == page.from()) listing.addAll(page.songs());
                if (listing != null && listing.size() >= page.total()) {
                    jukeboxSongs = List.copyOf(listing);
                    listing = null;
                    jukeboxListings++;
                }
            }
            case Client.TableChanged t -> tables.put(t.state().id(), new Table(t.state(), t.received()));
            case Client.WheelChanged w -> {
                wheels.put(w.state().id(), new Wheel(w.state(), w.received()));
                if (w.state().id().equals(wheelAsked)) {
                    Protocol.WheelSeat mine = w.state().seatOf(myId);
                    if (mine == null) wheelAsks.clear();
                    else wheelAsks.removeIf(a -> heard(mine.heard(), a.ask()));
                }
            }
            case Client.BlackjackChanged b -> {
                blackjacks.put(b.state().id(), new Blackjack(b.state(), b.received()));
                if (betAsk != 0 && b.state().id().equals(betAsked)) {
                    Protocol.BlackjackSeat mine = b.state().seatOf(myId);
                    if (mine == null || heard(mine.heard(), betAsk)) betAsk = 0;
                }
            }
            case Client.HighScoresChanged hs -> highScores = Map.copyOf(hs.scores().tables());
            case Client.SlotChanged c -> {
                slots.put(c.state().id(), new Slot(c.state(), c.received()));
                if (slotAsk != 0 && c.state().id().equals(slotAsked)
                        && (!c.state().playedBy(myId) || heard(c.state().heard(), slotAsk))) {
                    slotAsk = 0;
                }
            }
            case Client.MatchChanged m -> {
                if (m.state().seats().isEmpty()) cabinets.remove(m.state().cabinet());
                else cabinets.put(m.state().cabinet(), new Cabinet(m.state(), m.received()));
            }
            case Client.Welcomed w -> {
                welcome = w.welcome();
                world = w.world();
                myId = welcome.id();
                signingIn = false;
                failure = null;
                people.clear();
                for (Protocol.Member m : welcome.members()) {
                    people.put(m.id(), new Person(m.id(), m.name(), Appearance.parse(m.appearance())));
                }
                Person self = people.get(myId);
                account = self == null ? null : self.name;
                if (!welcome.motd().isEmpty()) line(Protocol.FROM_HOST, welcome.motd());
            }
            case Client.Snap s -> snapshot(s.snapshot(), s.received());
            case Client.Joined j -> people.put(j.member().id(), new Person(j.member().id(), j.member().name(),
                    Appearance.parse(j.member().appearance())));
            case Client.Left l -> {
                people.remove(l.id());
                others.forget(l.id());
            }
            case Client.Look l -> {
                Person p = people.get(l.id());
                if (p != null) p.look = Appearance.parse(l.line());
            }
            case Client.Chat c -> line(c.from(), c.text());
            case Client.Pings p -> {
                for (var en : p.ms().entrySet()) {
                    Person who = people.get(en.getKey());
                    if (who != null) who.pingMs = en.getValue();
                }
            }
            case Client.Ended en -> {
                ended = en.why();
                refused = en.refused();
            }
        }
    }

    private void snapshot(Protocol.Snapshot s, long received) {
        Map<Integer, PlayerState> rest = new HashMap<>();
        PlayerState mine = null;
        for (Protocol.Entry en : s.players()) {
            if (en.id() == myId) mine = en.state();
            else rest.put(en.id(), en.state());
        }
        if (mine != null) {
            if (me == null) {
                me = new Predictor(mine, 0);
                spawnYaw = mine.yaw;
            } else {
                me.reconcile(world, s.ack(), mine);
            }
        }
        others.add(s.tick(), rest, received);
        for (Protocol.Hockey h : s.hockey()) {
            ArrayDeque<RinkFrame> q = rinks.computeIfAbsent(h.table(), k -> new ArrayDeque<>());
            q.addLast(new RinkFrame(s.tick(), s.ack(), h.rink()));
            while (q.size() > 90) q.pollFirst();
        }
        for (Protocol.ClawMachine c : s.cranes()) {
            ArrayDeque<CraneFrame> q = cranes.computeIfAbsent(c.machine(), k -> new ArrayDeque<>());
            // (a snapshot that left the plush out: they lie as the last one had them)
            CraneFrame last = q.peekLast();
            if (last != null && last.tick() >= s.tick()) continue;
            c.crane().keepPlush(last == null ? null : last.crane());
            q.addLast(new CraneFrame(s.tick(), s.ack(), c.crane()));
            while (q.size() > 90) q.pollFirst();
        }
        for (Protocol.Pin pin : s.pinballs()) {
            ArrayDeque<PinballFrame> q = pinballs.computeIfAbsent(pin.table(), k -> new ArrayDeque<>());
            PinballFrame last = q.peekLast();
            if (last != null && last.tick() >= s.tick()) continue;
            q.addLast(new PinballFrame(s.tick(), s.ack(), pin.pinball()));
            while (q.size() > 90) q.pollFirst();
        }
    }

    /** Pinball table {@code table}'s last snapshots' worth, oldest first (empty: none heard). Not to be changed. */
    public ArrayDeque<PinballFrame> pinballFrames(int table) {
        ArrayDeque<PinballFrame> q = pinballs.get(table);
        return q == null ? EMPTY_PINBALLS : q;
    }

    private static final ArrayDeque<PinballFrame> EMPTY_PINBALLS = new ArrayDeque<>();

    /** The high scores of pinball table {@code id}, or of the looter-shooter at that cabinet, best first (empty: none yet, or not heard). */
    public List<Protocol.HighScore> highScores(String id) {
        return highScores.getOrDefault(id, List.of());
    }

    /** Claw machine {@code machine}'s last snapshots' worth, oldest first (empty: none heard). Not to be changed. */
    public ArrayDeque<CraneFrame> craneFrames(int machine) {
        ArrayDeque<CraneFrame> q = cranes.get(machine);
        return q == null ? EMPTY_CRANES : q;
    }

    private static final ArrayDeque<CraneFrame> EMPTY_CRANES = new ArrayDeque<>();

    /** Air hockey table {@code table}'s last snapshots' worth, oldest first (empty: none heard). Not to be changed. */
    public ArrayDeque<RinkFrame> rinkFrames(int table) {
        ArrayDeque<RinkFrame> q = rinks.get(table);
        return q == null ? EMPTY_RINKS : q;
    }

    private static final ArrayDeque<RinkFrame> EMPTY_RINKS = new ArrayDeque<>();

    /** How far from the last tick played to the next this frame is (0..1): where between them to draw. */
    public double tickFraction() {
        return Math.max(0, Math.min(1, ticks));
    }

    private void line(int from, String text) {
        String name = from == Protocol.FROM_HOST ? (welcome == null ? "Host" : welcome.serverName())
                : people.containsKey(from) ? people.get(from).name : "?";
        chat.addLast(new Line(System.currentTimeMillis(), from, name, text));
        chatSeen++;
        while (chat.size() > CHAT_LINES) chat.pollFirst();
    }

    // ------------------------------------------------------------------ signing in

    private void send(boolean create, String name, String pin) {
        String why = client.signIn(create, name, pin);
        if (why == null) {
            signingIn = true;
            failure = null;
        } else {
            failure = new Protocol.SignInFailed(0, why, prompt == null ? 0 : prompt.triesLeft());
        }
    }

    /** Sign in to the account {@code name} with {@code pin}. */
    public void signIn(String name, String pin) {
        auto = null;
        send(false, name, pin);
    }

    /** Make the account {@code name} with {@code pin}, and come in with it. */
    public void createAccount(String name, String pin) {
        auto = null;
        send(true, name, pin);
    }

    /** Sign in as {@code as} by itself from now on (making it if there is none), at once if the host is asking. */
    public void signInAs(Credentials as) {
        auto = as;
        autoCreating = false;
        if (prompt != null && !signingIn && !joined()) send(false, as.name(), as.pin());
    }

    /** The host's request to sign in: where, its version, the tries left (null until it asks). */
    public Protocol.SignInPrompt signInPrompt() {
        return prompt;
    }

    /** Whether the host is asking the player to sign in and is not checking an answer just now. */
    public boolean waitingForSignIn() {
        return prompt != null && !signingIn && me == null && ended == null;
    }

    /** Whether a name and PIN went to the host and its answer has not come yet. */
    public boolean signingIn() {
        return signingIn;
    }

    /** Why the last sign-in was turned down (null when it was not). */
    public Protocol.SignInFailed signInFailure() {
        return failure;
    }

    /** The account the player is signed in to (their name here), or null. */
    public String account() {
        return account;
    }

    // ------------------------------------------------------------------ tokens and the cabinets

    /** What the player's account has (null before signing in). */
    public Protocol.Wallet wallet() {
        return wallet;
    }

    /** What changed in the wallet since the last call, and why (each for a toast). */
    public List<Protocol.Wallet> takeWalletNews() {
        List<Protocol.Wallet> out = List.copyOf(walletNews);
        walletNews.clear();
        return out;
    }

    // ------------------------------------------------------------------ cosmetics

    /** What the player owns here ({@link Owned#NOTHING} before the host says). */
    public Owned owned() {
        return owned;
    }

    /** The host's last word on what the player owns (null before it says): the override, the firsts and seconds. */
    public Protocol.Unlocks unlocks() {
        return unlocks;
    }

    /** How many times the host has told what the player owns (to notice a change). */
    public int unlocksCount() {
        return unlocksSeen;
    }

    /** Unlock {@code id} at the prize counter. */
    public void unlock(String id) {
        client.unlock(id);
    }

    /** Pet (or feed) player {@code owner}'s pet. */
    public void pet(int owner, int action) {
        client.pet(owner, action);
    }

    /** Pets petted or fed since the last call, oldest first. */
    public List<Protocol.PetAction> takePetNews() {
        List<Protocol.PetAction> out = List.copyOf(petNews);
        petNews.clear();
        return out;
    }

    // ------------------------------------------------------------------ the jukebox

    /** The jukebox as the host last told it: what plays, how far in, what waits (null before it says). */
    public Protocol.JukeboxState jukebox() {
        return jukebox;
    }

    /** The jukebox's song playing (or about to start), or null when it plays nothing. */
    public Playing jukeboxPlaying() {
        if (jukebox == null || jukebox.playing() == null) return null;
        return new Playing(jukebox.playing(), jukeboxHeard - (long) (jukebox.elapsed() * 1e9));
    }

    /** Every song on the jukebox, as the host lists them (its folder's first, then the arcade's own). */
    public List<Protocol.JukeboxSong> jukeboxSongs() {
        return jukeboxSongs;
    }

    /** How many times the host has listed the jukebox's songs (to notice a change). */
    public int jukeboxListings() {
        return jukeboxListings;
    }

    /** Walked up to the jukebox: the host reads its folder again (new songs dropped in show up). */
    public void jukeboxLook() {
        client.jukebox(Protocol.JUKEBOX_LOOK, "", 0);
    }

    /** Put the song {@code id} in the jukebox's queue (a token). */
    public void jukeboxPlay(String id) {
        client.jukebox(Protocol.JUKEBOX_PLAY, id, 0);
    }

    /** Skip the jukebox's song {@code number}, the one playing (a token). */
    public void jukeboxSkip(int number) {
        client.jukebox(Protocol.JUKEBOX_SKIP, "", number);
    }

    /** Every cabinet someone sits at, by its id. */
    public Map<String, Cabinet> cabinets() {
        return Collections.unmodifiableMap(cabinets);
    }

    /** Cabinet {@code id}'s game, or null when nobody is there. */
    public Cabinet cabinet(String id) {
        return cabinets.get(id);
    }

    /** The cabinet the player sits at, or null. */
    public Cabinet myCabinet() {
        for (Cabinet c : cabinets.values()) if (c.seat(myId) != null) return c;
        return null;
    }

    /** Every casino table, as last heard, by its id. */
    public Map<String, Table> tables() {
        return Collections.unmodifiableMap(tables);
    }

    /** Casino table {@code id}, or null (none heard of). */
    public Table table(String id) {
        return tables.get(id);
    }

    /** The table the player sits at, or null. */
    public Table myTable() {
        for (Table t : tables.values()) if (t.seatOf(myId) != null) return t;
        return null;
    }

    /** Sit down at casino table {@code id} (the host picks the free chair nearest the player). */
    public void sitAtTable(String id) {
        client.table(id, Protocol.TABLE_SIT, 0);
    }

    /** Get up from casino table {@code id} (folding a hand the player is in). */
    public void leaveTable(String id) {
        client.table(id, Protocol.TABLE_LEAVE, 0);
    }

    /** Ready (or not) for the next hand at casino table {@code id}. */
    public void tableReady(String id, boolean ready) {
        client.table(id, ready ? Protocol.TABLE_READY : Protocol.TABLE_NOT_READY, 0);
    }

    /** More time on the player's turn at casino table {@code id} (a few times a hand). */
    public void tableMoreTime(String id) {
        client.table(id, Protocol.TABLE_MORE_TIME, 0);
    }

    /** A move in the hand at table {@code id}: {@code casino/Holdem}'s FOLD, CHECK, CALL, RAISE (to {@code amount}), ALL_IN. */
    public void tableAct(String id, int action, long amount) {
        client.table(id, action, amount);
    }

    /** Every roulette table, as last heard, by its id. */
    public Map<String, Wheel> wheels() {
        return Collections.unmodifiableMap(wheels);
    }

    /** Roulette table {@code id}, or null (none heard of). */
    public Wheel wheel(String id) {
        return wheels.get(id);
    }

    /** The roulette table the player sits at, or null. */
    public Wheel myWheel() {
        for (Wheel w : wheels.values()) if (w.seatOf(myId) != null) return w;
        return null;
    }

    /** Put {@code amount} tokens on {@code spot} ({@code casino/Wheel}) at roulette table {@code id}. */
    public void wheelBet(String id, int spot, long amount) {
        wheelAsk(id, Protocol.WHEEL_BET, spot, amount);
    }

    /** Take {@code amount} tokens back off {@code spot} at roulette table {@code id} (0: all of them). */
    public void wheelTake(String id, int spot, long amount) {
        wheelAsk(id, Protocol.WHEEL_TAKE, spot, amount);
    }

    /** Take every chip of the player's back at roulette table {@code id}. */
    public void wheelClear(String id) {
        wheelAsk(id, Protocol.WHEEL_CLEAR, 0, 0);
    }

    /** The same bets as last spin, again, at roulette table {@code id}. */
    public void wheelSameAgain(String id) {
        wheelAsk(id, Protocol.WHEEL_SAME_AGAIN, 0, 0);
    }

    /** Double every bet the player has down at roulette table {@code id}. */
    public void wheelDouble(String id) {
        wheelAsk(id, Protocol.WHEEL_DOUBLE, 0, 0);
    }

    /** Done betting this spin at roulette table {@code id} (or not after all). */
    public void wheelDone(String id, boolean done) {
        client.wheel(id, done ? Protocol.WHEEL_DONE : Protocol.WHEEL_NOT_DONE, 0, 0, 0);
    }

    /** More time on the clock at roulette table {@code id} (a few times a spin). */
    public void wheelMoreTime(String id) {
        client.wheel(id, Protocol.WHEEL_MORE_TIME, 0, 0, 0);
    }

    private void wheelAsk(String id, int action, int spot, long amount) {
        askNumber = (askNumber % 0xFFFF) + 1;
        if (!id.equals(wheelAsked)) {
            wheelAsks.clear();
            wheelAsked = id;
        }
        wheelAsks.add(new WheelAsk(askNumber, action, spot, amount));
        while (wheelAsks.size() > 64) wheelAsks.remove(0);
        client.wheel(id, action, spot, amount, askNumber);
    }

    /** Whether the host, having heard up to ask {@code heard}, has heard ask {@code ask} (the numbers go round at 65535). */
    static boolean heard(int heard, int ask) {
        int d = (ask - heard) & 0xFFFF;
        return d == 0 || d > 0x8000;
    }

    /**
     * The player's own chips at roulette table {@code id}, by spot, as they will be once the host has heard what
     * they asked: what it last said, with their asks since put on top - so a chip shows the moment it goes down
     * (and goes again if the host says no).
     */
    public Map<Integer, Long> myBets(String id) {
        Map<Integer, Long> bets = new LinkedHashMap<>();
        Wheel w = wheels.get(id);
        Protocol.WheelSeat s = w == null ? null : w.seatOf(myId);
        if (s == null) return bets;
        for (Protocol.WheelBet b : s.bets()) bets.put(b.spot(), b.amount());
        if (!id.equals(wheelAsked)) return bets;
        long least = w.state().least(), most = w.state().most();
        for (WheelAsk a : wheelAsks) {
            switch (a.action()) {
                case Protocol.WHEEL_BET -> {
                    if (a.amount() < least) break;
                    long on = bets.getOrDefault(a.spot(), 0L);
                    if (on == 0 && bets.size() >= Protocol.WHEEL_MOST_BETS) break;
                    bets.put(a.spot(), Math.max(on, Math.min(most, on + a.amount())));
                }
                case Protocol.WHEEL_TAKE -> {
                    long on = bets.getOrDefault(a.spot(), 0L);
                    long back = a.amount() <= 0 || a.amount() >= on ? on : a.amount();
                    if (on - back > 0 && on - back < least) back = on;
                    if (back >= on) bets.remove(a.spot());
                    else bets.put(a.spot(), on - back);
                }
                case Protocol.WHEEL_CLEAR -> bets.clear();
                case Protocol.WHEEL_DOUBLE -> bets.replaceAll((k, v) -> Math.max(v, Math.min(most, v * 2)));
                default -> { /* the same again: shown once the host has put them down */ }
            }
        }
        return bets;
    }

    /** Whether the player has asked anything of roulette table {@code id} the host has not answered yet. */
    public boolean wheelAsking(String id) {
        return id.equals(wheelAsked) && !wheelAsks.isEmpty();
    }

    /** Every blackjack table, as last heard, by its id. */
    public Map<String, Blackjack> blackjacks() {
        return Collections.unmodifiableMap(blackjacks);
    }

    /** Blackjack table {@code id}, or null (none heard of). */
    public Blackjack blackjack(String id) {
        return blackjacks.get(id);
    }

    /** The blackjack table the player sits at, or null. */
    public Blackjack myBlackjack() {
        for (Blackjack b : blackjacks.values()) if (b.seatOf(myId) != null) return b;
        return null;
    }

    /** Make the bet in the player's circle at blackjack table {@code id} {@code amount} tokens (0: take it up). */
    public void blackjackBet(String id, long amount) {
        askNumber = (askNumber % 0xFFFF) + 1;
        betAsk = askNumber;
        betAmount = Math.max(0, amount);
        betAsked = id;
        client.blackjack(id, Protocol.BJ_BET, betAmount, 0, 0, askNumber);
    }

    /**
     * The bet in the player's circle at blackjack table {@code id} as it will be once the host has heard them: what
     * it last said, or what they asked since - so their chips show the moment they go down.
     */
    public long myBlackjackBet(String id) {
        Blackjack b = blackjacks.get(id);
        Protocol.BlackjackSeat s = b == null ? null : b.seatOf(myId);
        if (s == null) return 0;
        if (betAsk != 0 && id.equals(betAsked)) {
            long least = b.state().least(), most = b.state().most();
            return betAmount <= 0 ? 0 : betAmount < least ? s.bet() : Math.min(most, betAmount);
        }
        return s.bet();
    }

    /** Ready for the deal at blackjack table {@code id} (or not after all). */
    public void blackjackDone(String id, boolean done) {
        client.blackjack(id, done ? Protocol.BJ_DONE : Protocol.BJ_NOT_DONE, 0, 0, 0, 0);
    }

    /** More time on the clock at blackjack table {@code id} (a few times a round). */
    public void blackjackMoreTime(String id) {
        client.blackjack(id, Protocol.BJ_MORE_TIME, 0, 0, 0, 0);
    }

    /** Take the insurance offered at blackjack table {@code id}, or not. */
    public void blackjackInsure(String id, boolean yes) {
        client.blackjack(id, Protocol.BJ_INSURE, yes ? 1 : 0, 0, 0, 0);
    }

    /**
     * A move on the player's turn at blackjack table {@code id}: {@code Protocol.BJ_HIT}, {@code BJ_STAND},
     * {@code BJ_DOUBLE} or {@code BJ_SPLIT}, on their hand {@code hand} as it is with {@code cards} cards.
     */
    public void blackjackMove(String id, int action, int hand, int cards) {
        client.blackjack(id, action, 0, hand, cards, 0);
    }

    /** Every slot machine, as last heard, by its id. */
    public Map<String, Slot> slots() {
        return Collections.unmodifiableMap(slots);
    }

    /** Slot machine {@code id}, or null (none heard of). */
    public Slot slot(String id) {
        return slots.get(id);
    }

    /** The slot machine the player plays, or null. */
    public Slot mySlot() {
        for (Slot m : slots.values()) if (m.playedBy(myId)) return m;
        return null;
    }

    /** Pull the handle of slot machine {@code id}: {@code lines} lines (1 to 5) at {@code lineBet} tokens each. */
    public void slotSpin(String id, long lineBet, int lines) {
        askNumber = (askNumber % 0xFFFF) + 1;
        slotAsk = askNumber;
        slotAsked = id;
        client.slot(id, Protocol.SLOT_SPIN, lineBet, lines, askNumber);
    }

    /** Whether the player has pulled slot machine {@code id}'s handle and the host has not answered yet. */
    public boolean slotAsking(String id) {
        return slotAsk != 0 && id.equals(slotAsked);
    }

    /** A play of claw machine {@code id} (the player at its controls): the host takes its tokens and starts the clock. */
    public void cranePlay(String id) {
        client.crane(id, Protocol.CRANE_PLAY);
    }

    /** A game of pinball table {@code id} (the player at it): the host takes its tokens and serves ball 1. */
    public void pinballPlay(String id) {
        client.pinball(id, Protocol.PINBALL_PLAY);
    }

    /** Sit down at cabinet {@code id}'s game. */
    public void sitDown(String cabinet) {
        client.sitDown(cabinet);
    }

    /** Get up from the cabinet. */
    public void getUp() {
        client.getUp();
    }

    /** The wager for the next round. */
    public void wager(long tokens) {
        client.wager(tokens);
    }

    /** Ready (or not) for the next round. */
    public void ready(boolean ready) {
        client.ready(ready);
    }

    // ------------------------------------------------------------------ what the game asks

    /** Whether the player is in (welcomed, and placed by the host). */
    public boolean joined() {
        return me != null && ended == null;
    }

    /** Why it ended, fit to show (null while it has not). */
    public String ended() {
        return ended;
    }

    /** Whether the host turned the player away (rather than the line dropping). */
    public boolean refused() {
        return refused;
    }

    public Client.Status status() {
        return client.status();
    }

    public Client client() {
        return client;
    }

    public int myId() {
        return myId;
    }

    public World world() {
        return world;
    }

    public Protocol.Welcome welcome() {
        return welcome;
    }

    /** The player as drawn this frame (between the last two ticks, corrections smoothed). Null before joining. */
    public PlayerState me() {
        if (me == null) return null;
        return me.drawn(ticks, drawnMe);
    }

    /** The way the host had the player face where they appeared (radians): where to start looking. */
    public float spawnYaw() {
        return spawnYaw;
    }

    /** The player as of the last tick played (for what the game decides, not for drawing). */
    public PlayerState meNow() {
        return me == null ? null : me.now();
    }

    public Predictor predictor() {
        return me;
    }

    /** Everyone else, by id, as drawn this frame. */
    public Map<Integer, PlayerState> others() {
        return others.sample();
    }

    public Interpolator interpolator() {
        return others;
    }

    public Person person(int id) {
        return people.get(id);
    }

    public Collection<Person> people() {
        return Collections.unmodifiableCollection(people.values());
    }

    /** The chat, oldest first. */
    public List<Line> chat() {
        return List.copyOf(chat);
    }

    /** Lines that have arrived since joining (to tell when there is something new). */
    public int chatCount() {
        return chatSeen;
    }

    public void say(String text) {
        client.chat(text);
    }

    /** Change clothes: shown to everyone (and to the player as soon as the host says so). */
    public void wear(Appearance look) {
        client.sendLook(look.toLine());
        Person p = people.get(myId);
        if (p != null) p.look = look;
    }

    @Override
    public void close() {
        client.close();
    }
}
