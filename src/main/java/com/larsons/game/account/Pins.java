package com.larsons.game.account;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Six-digit PINs: what one must look like, and how the host keeps them -
 * never the PIN itself, only a slow salted hash of it (PBKDF2 with SHA-256),
 * inside the host's encrypted vault besides. Checking a PIN takes a few tens
 * of milliseconds on purpose, so the host does it off its tick thread.
 */
public final class Pins {

    private Pins() {}

    /** How many digits a PIN has. */
    public static final int LENGTH = 6;
    /** PBKDF2 rounds for a new PIN (kept with each hash, so it can be raised later without breaking old ones). */
    static final int ROUNDS = 120_000;
    private static final int SALT = 16, HASH = 32;

    /** A PIN as the host keeps it. */
    public record Hash(byte[] salt, int rounds, byte[] hash) {

        /** As the vault writes it: {@code pbkdf2-sha256$rounds$salt$hash} (Base64). */
        public String encode() {
            Base64.Encoder b = Base64.getEncoder().withoutPadding();
            return "pbkdf2-sha256$" + rounds + "$" + b.encodeToString(salt) + "$" + b.encodeToString(hash);
        }

        /** From {@link #encode}; null when it is not one. */
        public static Hash decode(String s) {
            if (s == null) return null;
            String[] p = s.split("\\$");
            if (p.length != 4 || !"pbkdf2-sha256".equals(p[0])) return null;
            try {
                int rounds = Integer.parseInt(p[1]);
                if (rounds < 1 || rounds > 50_000_000) return null;
                return new Hash(Base64.getDecoder().decode(p[2]), rounds, Base64.getDecoder().decode(p[3]));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /** Whether {@code pin} is exactly six digits. */
    public static boolean wellFormed(String pin) {
        if (pin == null || pin.length() != LENGTH) return false;
        for (int i = 0; i < LENGTH; i++) if (pin.charAt(i) < '0' || pin.charAt(i) > '9') return false;
        return true;
    }

    /**
     * Why {@code pin} will not do for a new account, in words to show (null
     * when it will): it must be six digits, and not one of the PINs anyone
     * guessing tries first - one digit six times, or a straight run like
     * 123456 or 987654.
     */
    public static String problem(String pin) {
        if (!wellFormed(pin)) return "A PIN is exactly " + LENGTH + " digits (0-9).";
        boolean same = true, up = true, down = true;
        for (int i = 1; i < LENGTH; i++) {
            int d = pin.charAt(i) - pin.charAt(i - 1);
            same &= d == 0;
            up &= d == 1;
            down &= d == -1;
        }
        if (same) return "That PIN is one digit six times - the first thing anyone would guess. Pick another.";
        if (up || down) return "That PIN is a straight run of digits - the first thing anyone would guess. Pick another.";
        return null;
    }

    /** A new hash of {@code pin}, with a salt of its own. */
    public static Hash hash(String pin, SecureRandom random) {
        byte[] salt = new byte[SALT];
        random.nextBytes(salt);
        return new Hash(salt, ROUNDS, derive(pin, salt, ROUNDS, HASH));
    }

    /** Whether {@code pin} is the one {@code h} was made from (in constant time). */
    public static boolean matches(String pin, Hash h) {
        if (h == null || !wellFormed(pin)) return false;
        return MessageDigest.isEqual(derive(pin, h.salt(), h.rounds(), h.hash().length), h.hash());
    }

    static byte[] derive(String pin, byte[] salt, int rounds, int bytes) {
        char[] chars = pin.toCharArray();
        PBEKeySpec spec = new PBEKeySpec(chars, salt, rounds, bytes * 8);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("this Java has no PBKDF2", e);
        } finally {
            spec.clearPassword();
            java.util.Arrays.fill(chars, '\0');
        }
    }
}
