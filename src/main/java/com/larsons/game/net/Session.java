package com.larsons.game.net;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.lobby.Interpolator;
import com.larsons.game.lobby.Move;
import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.Predictor;
import com.larsons.game.lobby.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Being in a lobby, as the game's own thread sees it: who is here and how
 * they look, the chat, the player's own movement played ahead of the host
 * ({@link Predictor}) and everyone else drawn smoothly a moment behind
 * ({@link Interpolator}). The game calls {@link #update} once a frame with
 * what the player is asking for, then draws {@link #me} and {@link #others}.
 */
public final class Session implements AutoCloseable {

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
    private final Map<Integer, Person> people = new LinkedHashMap<>();
    private final ArrayDeque<Line> chat = new ArrayDeque<>();
    private final ArrayDeque<PlayerInput> sent = new ArrayDeque<>();
    private final PlayerState drawnMe = new PlayerState();
    private String ended;
    private boolean refused;
    private double ticks;
    private int chatSeen;
    private float spawnYaw;

    private Session(Client client) {
        this.client = client;
    }

    /** Start joining {@code host}:{@code port}; the session is {@link #joined} once the host lets the player in. */
    public static Session join(String host, int port, String name, Appearance look) {
        return new Session(Client.connect(host, port, name, look.toLine()));
    }

    /**
     * One frame of {@code dt} seconds: take in what arrived, play the ticks
     * that fall in this frame with {@code want} (the player's stick, look and
     * buttons now; an emote in it is asked for once), send them, and move the
     * others' clock on.
     */
    public void update(double dt, PlayerInput want) {
        for (Client.Event e : client.poll()) take(e);
        if (me == null || world == null) return;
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

    private void take(Client.Event e) {
        switch (e) {
            case Client.Welcomed w -> {
                welcome = w.welcome();
                world = w.world();
                myId = welcome.id();
                people.clear();
                for (Protocol.Member m : welcome.members()) {
                    people.put(m.id(), new Person(m.id(), m.name(), Appearance.parse(m.appearance())));
                }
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
    }

    private void line(int from, String text) {
        String name = from == Protocol.FROM_HOST ? (welcome == null ? "Host" : welcome.serverName())
                : people.containsKey(from) ? people.get(from).name : "?";
        chat.addLast(new Line(System.currentTimeMillis(), from, name, text));
        chatSeen++;
        while (chat.size() > CHAT_LINES) chat.pollFirst();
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
