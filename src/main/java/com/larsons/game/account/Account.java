package com.larsons.game.account;

import com.larsons.game.util.Json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A player's account on one host: the name they go by there, their PIN (as a
 * hash: {@link Pins}), and what they have - tokens, tickets, prizes and the
 * cosmetics they have unlocked ({@code tokens/Unlockables}) - with the day
 * they last got their daily tokens and a few numbers about their games. It
 * lives in the host's {@link Vault}; only the host's tick thread changes it
 * while a lobby is open.
 */
public final class Account {

    private final String name;
    Pins.Hash pin;
    /** A PIN kept in a way a newer version of the game made, which this one cannot check: kept as it was. */
    String pinUnread;
    String created, lastSeen;
    long tokens, tickets;
    int prizes;
    /** The day (ISO, the host's calendar) the account last got its daily tokens. */
    String dailyDay;
    int games, wins;
    long wagered;
    /** First and second places in rounds of two or more that they wagered on (the prize nameplates count them). */
    int firsts, seconds;
    /** The cosmetics unlocked, by id ({@code hat_tophat}, a pet's breed {@code pet_puppy:3}), in the order they came. */
    final Set<String> unlocks = new LinkedHashSet<>();
    /** What a newer version of the game wrote here that this one does not know: kept as it was. */
    final Map<String, Object> unknown = new LinkedHashMap<>();

    Account(String name) {
        this.name = name;
    }

    public String name() {
        return name;
    }

    /** The name as accounts are told apart: case and spacing do not make a new one. */
    public static String key(String name) {
        return name == null ? "" : name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public String key() {
        return key(name);
    }

    public Pins.Hash pin() {
        return pin;
    }

    /** Whether the host cleared its PIN (the next sign-in sets a new one). */
    public boolean pinReset() {
        return pin == null && pinUnread == null;
    }

    /**
     * Whether its PIN was set by a newer version of the game, kept in a way
     * this one cannot check: nobody can sign in to it here (it is not taken
     * for a reset PIN - that would let anyone in).
     */
    public boolean pinUnreadable() {
        return pin == null && pinUnread != null;
    }

    public long tokens() {
        return tokens;
    }

    public long tickets() {
        return tickets;
    }

    public int prizes() {
        return prizes;
    }

    public String created() {
        return created;
    }

    public String lastSeen() {
        return lastSeen;
    }

    public String dailyDay() {
        return dailyDay;
    }

    public int games() {
        return games;
    }

    public int wins() {
        return wins;
    }

    public long wagered() {
        return wagered;
    }

    public int firsts() {
        return firsts;
    }

    public int seconds() {
        return seconds;
    }

    /** What it has unlocked, by id, oldest first. */
    public Set<String> unlocks() {
        return Collections.unmodifiableSet(unlocks);
    }

    /** Whether it has unlocked {@code id} (exactly that id: a pet's breed is {@code pet_puppy:3}). */
    public boolean unlocked(String id) {
        return unlocks.contains(id);
    }

    // ------------------------------------------------------------------ changes (the host's tick thread)

    /** Its PIN from now on; null clears it (the host's reset: the next sign-in sets a new one). */
    public void setPin(Pins.Hash h) {
        pin = h;
        pinUnread = null;
    }

    public void seen(String when) {
        lastSeen = when;
    }

    /** {@code n} tokens more (or fewer, never below none). */
    public void addTokens(long n) {
        tokens = Math.max(0, saturated(tokens, n));
    }

    public void addTickets(long n) {
        tickets = Math.max(0, saturated(tickets, n));
    }

    public void addPrizes(int n) {
        prizes = (int) Math.max(0, Math.min(Integer.MAX_VALUE, (long) prizes + n));
    }

    public void daily(String day) {
        dailyDay = day;
    }

    /** A round played: {@code staked} tokens wagered on it, and whether it was won. */
    public void played(long staked, boolean won) {
        games++;
        if (won) wins++;
        wagered = saturated(wagered, staked);
    }

    /** A round of two or more players wagered on, finished in {@code place}: firsts and seconds counted. */
    public void finished(int place) {
        if (place == 1 && firsts < Integer.MAX_VALUE) firsts++;
        if (place == 2 && seconds < Integer.MAX_VALUE) seconds++;
    }

    /** {@code id} unlocked from now on; false when it was already. */
    public boolean unlock(String id) {
        return id != null && !id.isBlank() && unlocks.add(id);
    }

    private static long saturated(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0) return b > 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
        return r;
    }

    // ------------------------------------------------------------------ in the vault

    Map<String, Object> json() {
        Map<String, Object> j = new LinkedHashMap<>(unknown);
        j.put("name", name);
        j.put("pin", pin != null ? pin.encode() : pinUnread);
        j.put("created", created);
        j.put("lastSeen", lastSeen);
        j.put("tokens", tokens);
        j.put("tickets", tickets);
        j.put("prizes", prizes);
        j.put("dailyDay", dailyDay);
        j.put("games", games);
        j.put("wins", wins);
        j.put("wagered", wagered);
        j.put("firsts", firsts);
        j.put("seconds", seconds);
        j.put("unlocks", new ArrayList<>(unlocks));
        return j;
    }

    static Account read(Map<String, Object> j) {
        String name = Json.str(j, "name", "").strip();
        if (name.isEmpty()) return null;
        Account a = new Account(name);
        String pin = j.get("pin") instanceof String s && !s.isBlank() ? s : null;
        a.pin = Pins.Hash.decode(pin);
        if (a.pin == null) a.pinUnread = pin;
        a.created = Json.str(j, "created", null);
        a.lastSeen = Json.str(j, "lastSeen", null);
        a.tokens = Math.max(0, (long) Json.num(j, "tokens", 0));
        a.tickets = Math.max(0, (long) Json.num(j, "tickets", 0));
        a.prizes = (int) Math.max(0, Json.num(j, "prizes", 0));
        a.dailyDay = Json.str(j, "dailyDay", null);
        a.games = (int) Math.max(0, Json.num(j, "games", 0));
        a.wins = (int) Math.max(0, Json.num(j, "wins", 0));
        a.wagered = Math.max(0, (long) Json.num(j, "wagered", 0));
        a.firsts = (int) Math.max(0, Json.num(j, "firsts", 0));
        a.seconds = (int) Math.max(0, Json.num(j, "seconds", 0));
        if (j.get("unlocks") instanceof List<?> list) {
            for (Object o : list) if (o instanceof String s && !s.isBlank()) a.unlocks.add(s.strip());
        }
        for (var e : j.entrySet()) if (!KNOWN.contains(e.getKey())) a.unknown.put(e.getKey(), e.getValue());
        return a;
    }

    private static final java.util.Set<String> KNOWN = java.util.Set.of("name", "pin", "created", "lastSeen", "tokens",
            "tickets", "prizes", "dailyDay", "games", "wins", "wagered", "firsts", "seconds", "unlocks");
}
