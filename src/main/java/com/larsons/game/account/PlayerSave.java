package com.larsons.game.account;

import com.larsons.game.GameVersion;
import com.larsons.game.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The player's own save ({@code player.json} in the {@link SaveFolder}):
 * their name and look, and the lobbies they have accounts in - the account's
 * name there, and what it had when they last played (the host keeps the real
 * numbers; these are for showing). Never a PIN.
 *
 * <pre>
 * {"format": 1, "game": "0.2.0", "saved": "2026-12-02T09:30:00Z", "name": "Larson", "look": "body=feminine;...",
 *  "lobbies": [{"address": "203.0.113.7:7777", "lobby": "Friday Night", "account": "Larson",
 *               "tokens": 340, "tickets": 1250, "prizes": 2, "seen": "2026-12-02T09:30:00Z"}]}
 * </pre>
 *
 * Kept outside the game's folder, so a new version of the game finds it; read
 * leniently, and what a newer version wrote that this one does not know is
 * written back as it was.
 */
public final class PlayerSave {

    public static final int FORMAT = 1;

    /** A lobby the player has an account in. */
    public static final class Lobby {
        public final String address;
        public String lobby = "", account = "", seen = "";
        public long tokens, tickets;
        public int prizes;
        final Map<String, Object> unknown = new LinkedHashMap<>();

        Lobby(String address) {
            this.address = address;
        }
    }

    private final Path file;
    public String name;
    public String look;
    private final List<Lobby> lobbies = new ArrayList<>();
    private final Map<String, Object> unknown = new LinkedHashMap<>();
    private String writtenBy;
    private boolean existed;

    private PlayerSave(Path file) {
        this.file = file;
    }

    /** The save in {@code file}; an empty one when there is none yet (or it cannot be read - then it is kept aside). */
    public static PlayerSave load(Path file) {
        PlayerSave s = new PlayerSave(file);
        if (file != null && Files.isRegularFile(file)) {
            try {
                Map<String, Object> j = Json.asObject(Json.parse(Files.readString(file, StandardCharsets.UTF_8)));
                if (j != null && Json.num(j, "format", FORMAT) > FORMAT) {
                    // a newer game's, in a form this one may not fully follow: a copy kept, for going back to it
                    Path aside = file.resolveSibling(file.getFileName() + ".from-" + Json.str(j, "game", "newer")
                            .replaceAll("[^0-9A-Za-z.-]", "_"));
                    Files.copy(file, aside, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    System.err.println("[save] " + file + " was written by a newer version of the game: read as far"
                            + " as this one can, with a copy kept as " + aside.getFileName());
                }
                s.read(j);
                s.existed = true;
            } catch (IOException | RuntimeException e) {
                System.err.println("[save] cannot read " + file + " (" + e.getMessage() + "): starting a new one; the old"
                        + " one is kept as " + file.getFileName() + ".unreadable");
                try {
                    Files.copy(file, file.resolveSibling(file.getFileName() + ".unreadable"),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // never mind: it is still there until the next save
                }
            }
        }
        return s;
    }

    /** Whether it was there when the game started (false: a new player, or one coming from before saves). */
    public boolean existed() {
        return existed;
    }

    public Path file() {
        return file;
    }

    /** The version of the game that wrote it last (null when new). */
    public String writtenBy() {
        return writtenBy;
    }

    public List<Lobby> lobbies() {
        return Collections.unmodifiableList(lobbies);
    }

    /** The lobby at {@code address} ("host:port"), or null. */
    public Lobby lobby(String address) {
        for (Lobby l : lobbies) if (l.address.equalsIgnoreCase(address)) return l;
        return null;
    }

    /** The account the player used at {@code address} last (null when none). */
    public String accountAt(String address) {
        Lobby l = lobby(address);
        return l == null || l.account.isBlank() ? null : l.account;
    }

    /** Remember signing in at {@code address} as {@code account}, with what it has: first in the list. */
    public void signedIn(String address, String lobbyName, String account, long tokens, long tickets, int prizes) {
        Lobby l = lobby(address);
        if (l == null) l = new Lobby(address);
        lobbies.remove(l);
        lobbies.add(0, l);
        l.lobby = lobbyName == null ? "" : lobbyName;
        l.account = account == null ? "" : account;
        l.tokens = tokens;
        l.tickets = tickets;
        l.prizes = prizes;
        l.seen = Instant.now().toString();
        while (lobbies.size() > 50) lobbies.remove(lobbies.size() - 1);
    }

    // ------------------------------------------------------------------ the file

    void read(Map<String, Object> j) {
        if (j == null) return;
        writtenBy = Json.str(j, "game", null);
        name = Json.str(j, "name", null);
        look = Json.str(j, "look", null);
        lobbies.clear();
        if (j.get("lobbies") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?>)) continue;
                Map<String, Object> m = Json.asObject(o);
                String address = Json.str(m, "address", "");
                if (address.isBlank() || lobby(address) != null) continue;
                Lobby l = new Lobby(address);
                l.lobby = Json.str(m, "lobby", "");
                l.account = Json.str(m, "account", "");
                l.seen = Json.str(m, "seen", "");
                l.tokens = Math.max(0, (long) Json.num(m, "tokens", 0));
                l.tickets = Math.max(0, (long) Json.num(m, "tickets", 0));
                l.prizes = (int) Math.max(0, Json.num(m, "prizes", 0));
                for (var e : m.entrySet()) if (!LOBBY_KEYS.contains(e.getKey())) l.unknown.put(e.getKey(), e.getValue());
                lobbies.add(l);
            }
        }
        for (var e : j.entrySet()) if (!KEYS.contains(e.getKey())) unknown.put(e.getKey(), e.getValue());
    }

    String json() {
        Map<String, Object> j = new LinkedHashMap<>(unknown);
        j.put("format", FORMAT);
        j.put("game", GameVersion.NUMBER);
        j.put("saved", Instant.now().toString());
        j.put("name", name);
        j.put("look", look);
        List<Object> list = new ArrayList<>();
        for (Lobby l : lobbies) {
            Map<String, Object> m = new LinkedHashMap<>(l.unknown);
            m.put("address", l.address);
            m.put("lobby", l.lobby);
            m.put("account", l.account);
            m.put("tokens", l.tokens);
            m.put("tickets", l.tickets);
            m.put("prizes", l.prizes);
            m.put("seen", l.seen);
            list.add(m);
        }
        j.put("lobbies", list);
        return Json.stringify(j);
    }

    /** Write it (quietly: a save that cannot be written says so on the console and the game goes on). */
    public void save() {
        if (file == null) return;
        try {
            SaveFolder.writeSafely(file, json());
            existed = true;
        } catch (IOException e) {
            System.err.println("[save] cannot write " + file + ": " + e.getMessage());
        }
    }

    private static final Set<String> KEYS = Set.of("format", "game", "saved", "name", "look", "lobbies");
    private static final Set<String> LOBBY_KEYS = Set.of("address", "lobby", "account", "tokens", "tickets", "prizes",
            "seen");
}
