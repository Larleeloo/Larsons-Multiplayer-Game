package com.larsons.game.account;

import com.larsons.game.GameVersion;
import com.larsons.game.util.Json;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The host's accounts and bans, kept encrypted.
 *
 * <p>Two files, in the host's part of the {@link SaveFolder}:
 * <ul>
 *   <li>{@code accounts.vault}: every account (name, PIN hash, tokens,
 *       tickets, prizes ...) and every ban, as JSON, sealed with AES-256-GCM
 *       - unreadable, and any change to it noticed, without the key;</li>
 *   <li>{@code accounts.key}: that key, made at random the first time, readable
 *       only by the computer's user where the system allows it.</li>
 * </ul>
 * Keep the two together: copying both moves the accounts to another computer
 * or another version of the game; without the key the accounts are lost. The
 * PINs inside are hashes besides ({@link Pins}): not even the host can read them.
 *
 * <p><b>Between versions.</b> The file says which format it is and which
 * version of the game wrote it; a newer game reads an older file as it is,
 * and an older game reading a newer one keeps what it does not understand
 * and writes it back untouched.
 *
 * <p><b>Addresses.</b> The only internet addresses ever kept are those of
 * bans the host placed on a player while that player was in the lobby.
 *
 * <p>Not thread-safe: the lobby's tick thread owns it while a lobby is open
 * ({@link #snapshot} there, {@link #write} anywhere).
 */
public final class Vault {

    /** The file's format: bumped only when an older game could not read the new one at all. */
    public static final int FORMAT = 1;
    static final String VAULT = "accounts.vault", KEY = "accounts.key";
    private static final byte[] MAGIC = {'L', 'A', 'V'};
    private static final int NONCE = 12, TAG_BITS = 128;

    /** A ban: the account and (when the player was on another computer) the address it was placed on. */
    public record Ban(String account, String address, String why, String when) {}

    private final Path folder;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Account> accounts = new LinkedHashMap<>();
    private final List<Ban> bans = new ArrayList<>();
    private final Map<String, Object> unknown = new LinkedHashMap<>();
    /** The high scores of each pinball table and of the looter-shooter (by the table's id, or its cabinet's), best first. */
    private final Map<String, List<HighScore>> scores = new LinkedHashMap<>();
    private String writtenBy = GameVersion.NUMBER;

    /**
     * A high score: who (the account's name), how many points, and when (an instant); in the looter-shooter also how
     * many {@code rooms} were cleared for it (else 0).
     */
    public record HighScore(String name, int score, String when, int rooms) {}

    /** The most high scores each keeps. */
    public static final int HIGH_SCORES = 5;

    private Vault(Path folder, SecretKey key) {
        this.folder = folder;
        this.key = key;
    }

    /** Accounts kept nowhere (the tests, and a lobby that keeps none). */
    public static Vault inMemory() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return new Vault(null, new SecretKeySpec(k, "AES"));
    }

    /**
     * The vault in {@code folder}: read, or made new (with a new key) when
     * there is none yet.
     *
     * @throws IOException with a message fit to show when it is there but cannot be read - it is then left
     *                     alone, never written over
     */
    public static Vault open(Path folder) throws IOException {
        Path vault = folder.resolve(VAULT), keyFile = folder.resolve(KEY);
        boolean hasVault = Files.isRegularFile(vault), hasKey = Files.isRegularFile(keyFile);
        if (hasVault && !hasKey) {
            throw new IOException("The accounts in " + folder + " cannot be read: " + KEY + ", the key to them, is"
                    + " missing. Put it back beside " + VAULT + " (copy both when moving them), or move " + VAULT
                    + " away to start again with no accounts.");
        }
        SecretKey key = hasKey ? readKey(keyFile) : newKey(keyFile);
        Vault v = new Vault(folder, key);
        if (hasVault) {
            byte[] sealed = Files.readAllBytes(vault);
            String json;
            try {
                json = new String(v.unseal(sealed), StandardCharsets.UTF_8);
            } catch (GeneralSecurityException | RuntimeException e) {
                throw new IOException("The accounts in " + vault + " cannot be read with " + KEY + " (another"
                        + " computer's key, or a damaged file). " + VAULT + ".bak beside it is the copy from before"
                        + " the last save.", e);
            }
            Map<String, Object> j = Json.asObject(Json.parse(json));
            if (j != null && Json.num(j, "format", FORMAT) > FORMAT) {
                throw new IOException("The accounts in " + vault + " were saved by Larson's Arcade " + Json.str(j,
                        "game", "(a newer version)") + " in a newer form that this version (" + GameVersion.NUMBER
                        + ") cannot read. Host with that version or a newer one; the accounts are left as they are.");
            }
            v.read(j);
        }
        return v;
    }

    /** The high scores of {@code table} in the vault in {@code folder}, only to be shown: none when there is no vault there, or none that can be read. */
    public static List<HighScore> highScores(Path folder, String table) {
        if (!Files.isRegularFile(folder.resolve(VAULT)) || !Files.isRegularFile(folder.resolve(KEY))) return List.of();
        try {
            return open(folder).highScores(table);
        } catch (IOException e) {
            return List.of();
        }
    }

    // ------------------------------------------------------------------ accounts

    /** The account called {@code name} (any case), or null. */
    public Account find(String name) {
        return accounts.get(Account.key(name));
    }

    /** A new account; null when the name is taken. */
    public Account add(String name, Pins.Hash pin, Instant now) {
        String k = Account.key(name);
        if (k.isEmpty() || accounts.containsKey(k)) return null;
        Account a = new Account(name.strip().replaceAll("\\s+", " "));
        a.pin = pin;
        a.created = now.toString();
        a.lastSeen = a.created;
        accounts.put(k, a);
        return a;
    }

    public Collection<Account> accounts() {
        return Collections.unmodifiableCollection(accounts.values());
    }

    public int size() {
        return accounts.size();
    }

    // ------------------------------------------------------------------ bans

    public List<Ban> bans() {
        return Collections.unmodifiableList(bans);
    }

    public void ban(Ban b) {
        bans.add(b);
    }

    /** Lift ban {@code i} (as {@link #bans} lists them); the ban lifted, or null. */
    public Ban unban(int i) {
        return i >= 0 && i < bans.size() ? bans.remove(i) : null;
    }

    /** The ban on {@code address}, or null. */
    public Ban banned(InetAddress address) {
        if (address == null) return null;
        String a = address.getHostAddress();
        for (Ban b : bans) if (b.address() != null && b.address().equals(a)) return b;
        return null;
    }

    /** The ban on the account called {@code name}, or null. */
    public Ban bannedAccount(String name) {
        String k = Account.key(name);
        for (Ban b : bans) if (b.account() != null && Account.key(b.account()).equals(k)) return b;
        return null;
    }

    // ------------------------------------------------------------------ the high scores

    /** The high scores of pinball table {@code table}, or of the game at that cabinet, best first (empty: none yet). */
    public List<HighScore> highScores(String table) {
        return scores.getOrDefault(table, List.of());
    }

    /** All the high scores, by table. */
    public Map<String, List<HighScore>> highScores() {
        return Collections.unmodifiableMap(scores);
    }

    /** {@link #highScore(String, String, int, String, int)} where there are no rooms. */
    public int highScore(String table, String name, int score, String when) {
        return highScore(table, name, score, when, 0);
    }

    /**
     * A game of {@code score} by {@code name} on pinball table {@code table} (or at that cabinet, with {@code rooms}
     * cleared): its place among the high scores there (1: the best), kept; 0 when it is not among them (or scored
     * nothing). A player is on a list once, with their best.
     */
    public int highScore(String table, String name, int score, String when, int rooms) {
        if (score <= 0 || name == null || name.isBlank()) return 0;
        List<HighScore> list = new ArrayList<>(highScores(table));
        String key = Account.key(name);
        for (HighScore h : list) {
            if (Account.key(h.name()).equals(key) && h.score() >= score) return 0;
        }
        list.removeIf(h -> Account.key(h.name()).equals(key));
        int place = 0;
        while (place < list.size() && list.get(place).score() >= score) place++;
        if (place >= HIGH_SCORES) return 0;
        list.add(place, new HighScore(name, score, when, rooms));
        while (list.size() > HIGH_SCORES) list.remove(list.size() - 1);
        scores.put(table, List.copyOf(list));
        return place + 1;
    }

    // ------------------------------------------------------------------ the bots' PINs

    /**
     * The PIN the arcade's own bots use for the account {@code name} on this
     * host: always the same for the same name, known to nobody (it is made
     * from the vault's key), and never one {@link Pins#problem} refuses.
     */
    public String botPin(String name) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getEncoded(), "HmacSHA256"));
            byte[] h = mac.doFinal(("bot-pin|" + Account.key(name)).getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i + 4 <= h.length; i += 4) {
                int v = ((h[i] & 0x7F) << 24) | ((h[i + 1] & 0xFF) << 16) | ((h[i + 2] & 0xFF) << 8) | (h[i + 3] & 0xFF);
                String pin = String.format("%06d", v % 1_000_000);
                if (Pins.problem(pin) == null) return pin;
            }
            return "582914";
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the file

    /** Where it is kept (null in memory). */
    public Path folder() {
        return folder;
    }

    /** The version of the game that last wrote it. */
    public String writtenBy() {
        return writtenBy;
    }

    /** Everything, as the file holds it (on the thread that owns the vault). */
    public String snapshot() {
        Map<String, Object> j = new LinkedHashMap<>(unknown);
        j.put("format", FORMAT);
        j.put("game", GameVersion.NUMBER);
        j.put("saved", Instant.now().toString());
        List<Object> list = new ArrayList<>();
        for (Account a : accounts.values()) list.add(a.json());
        j.put("accounts", list);
        List<Object> bl = new ArrayList<>();
        for (Ban b : bans) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("account", b.account());
            m.put("address", b.address());
            m.put("why", b.why());
            m.put("when", b.when());
            bl.add(m);
        }
        j.put("bans", bl);
        if (!scores.isEmpty()) {
            Map<String, Object> pm = new LinkedHashMap<>();
            for (var e : scores.entrySet()) {
                List<Object> hl = new ArrayList<>();
                for (HighScore h : e.getValue()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("name", h.name());
                    m.put("score", h.score());
                    m.put("when", h.when());
                    if (h.rooms() > 0) m.put("rooms", h.rooms());
                    hl.add(m);
                }
                pm.put(e.getKey(), hl);
            }
            // (called so since there was only pinball: every version finds them there)
            j.put("pinball", pm);
        }
        return Json.stringify(j);
    }

    /** Seal {@code snapshot} and write it (any thread; one write at a time). Nothing is written in memory. */
    public synchronized void write(String snapshot) throws IOException {
        if (folder == null) return;
        try {
            SaveFolder.writeSafely(folder.resolve(VAULT), seal(snapshot.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IOException("cannot seal the accounts: " + e.getMessage(), e);
        }
    }

    /** {@link #snapshot} and {@link #write}, now. */
    public void save() throws IOException {
        write(snapshot());
    }

    private void read(Map<String, Object> j) {
        if (j == null) return;
        writtenBy = Json.str(j, "game", "?");
        if (j.get("accounts") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?>)) continue;
                Account a = Account.read(Json.asObject(o));
                if (a != null) accounts.putIfAbsent(a.key(), a);
            }
        }
        if (j.get("bans") instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?>)) continue;
                Map<String, Object> m = Json.asObject(o);
                bans.add(new Ban(Json.str(m, "account", null), Json.str(m, "address", null), Json.str(m, "why", ""),
                        Json.str(m, "when", "")));
            }
        }
        if (j.get("pinball") instanceof Map<?, ?> pm) {
            for (var e : pm.entrySet()) {
                if (!(e.getKey() instanceof String table) || !(e.getValue() instanceof List<?> hl)) continue;
                List<HighScore> list = new ArrayList<>();
                for (Object o : hl) {
                    if (!(o instanceof Map<?, ?>)) continue;
                    Map<String, Object> m = Json.asObject(o);
                    String name = Json.str(m, "name", null);
                    double score = Json.num(m, "score", 0);
                    if (name == null || !(score >= 1) || score > Integer.MAX_VALUE) continue;
                    list.add(new HighScore(name, (int) score, Json.str(m, "when", ""), (int) Math.max(0, Math.min(9999, Json.num(m, "rooms", 0)))));
                }
                list.sort((a, b) -> Integer.compare(b.score(), a.score()));
                if (list.size() > HIGH_SCORES) list = list.subList(0, HIGH_SCORES);
                if (!list.isEmpty()) scores.put(table, List.copyOf(list));
            }
        }
        for (var e : j.entrySet()) if (!KEYS.contains(e.getKey())) unknown.put(e.getKey(), e.getValue());
    }

    byte[] seal(byte[] plain) throws GeneralSecurityException {
        byte[] nonce = new byte[NONCE];
        random.nextBytes(nonce);
        byte[] head = header();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
        c.updateAAD(head);
        byte[] body = c.doFinal(plain);
        byte[] out = new byte[head.length + NONCE + body.length];
        System.arraycopy(head, 0, out, 0, head.length);
        System.arraycopy(nonce, 0, out, head.length, NONCE);
        System.arraycopy(body, 0, out, head.length + NONCE, body.length);
        return out;
    }

    byte[] unseal(byte[] sealed) throws GeneralSecurityException {
        if (sealed.length < 4 + NONCE + 16 || sealed[0] != MAGIC[0] || sealed[1] != MAGIC[1] || sealed[2] != MAGIC[2]) {
            throw new GeneralSecurityException("not an accounts vault");
        }
        byte[] head = java.util.Arrays.copyOf(sealed, 4);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, sealed, 4, NONCE));
        c.updateAAD(head);
        return c.doFinal(sealed, 4 + NONCE, sealed.length - 4 - NONCE);
    }

    private static final Set<String> KEYS = Set.of("format", "game", "saved", "accounts", "bans", "pinball");

    private static byte[] header() {
        return new byte[]{MAGIC[0], MAGIC[1], MAGIC[2], (byte) FORMAT};
    }

    // ------------------------------------------------------------------ the key

    private static SecretKey readKey(Path file) throws IOException {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("#")) continue;
            try {
                byte[] k = Base64.getDecoder().decode(l);
                if (k.length == 32) return new SecretKeySpec(k, "AES");
            } catch (IllegalArgumentException ignored) {
                // not the key line
            }
        }
        throw new IOException(file + " is not a key for the accounts (it has been changed?). Without the right key the"
                + " accounts cannot be read.");
    }

    private static SecretKey newKey(Path file) throws IOException {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        String text = "# Larson's Arcade: the key to accounts.vault, the accounts of everyone who plays in lobbies hosted\n"
                + "# on this computer. Keep it next to accounts.vault and copy both together; without it the accounts\n"
                + "# cannot be read. Do not share it.\n" + Base64.getEncoder().encodeToString(k) + "\n";
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
        ownerOnly(file);
        return new SecretKeySpec(k, "AES");
    }

    /** Make {@code file} readable by this computer's user alone, as far as the system lets a program. */
    static void ownerOnly(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            return;
        } catch (UnsupportedOperationException | IOException ignored) {
            // not a POSIX system: Windows' own permissions below
        }
        try {
            AclFileAttributeView view = Files.getFileAttributeView(file, AclFileAttributeView.class);
            if (view == null) return;
            AclEntry owner = AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(file))
                    .setPermissions(EnumSet.of(AclEntryPermission.READ_DATA, AclEntryPermission.WRITE_DATA,
                            AclEntryPermission.APPEND_DATA, AclEntryPermission.READ_ATTRIBUTES,
                            AclEntryPermission.WRITE_ATTRIBUTES, AclEntryPermission.READ_NAMED_ATTRS,
                            AclEntryPermission.WRITE_NAMED_ATTRS, AclEntryPermission.READ_ACL,
                            AclEntryPermission.WRITE_ACL, AclEntryPermission.DELETE, AclEntryPermission.SYNCHRONIZE))
                    .build();
            view.setAcl(List.of(owner));
        } catch (IOException | RuntimeException ignored) {
            // the key is still only in this user's own folder
        }
    }
}
