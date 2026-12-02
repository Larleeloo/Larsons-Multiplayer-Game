package com.larsons.game.account;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;

/**
 * Keeps a PIN from crossing the internet as it was typed.
 *
 * <p>The game's connection is plain TCP, so as a player signs in the host
 * sends a fresh X25519 public key of its own (a new one for every
 * connection); the player's game makes a key of its own, agrees a secret with
 * the host's, and seals the name and PIN with AES-256-GCM under it. Someone
 * watching the line sees two public keys and sealed bytes, never the PIN.
 * (It does not prove who the host is: the PIN warning still stands - never
 * use one that guards anything else.)
 */
public final class SignInSeal {

    private SignInSeal() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    static final int NONCE = 12;

    /** What the player's game sends: its public key, the nonce, and the sealed name and PIN. */
    public record Sealed(byte[] publicKey, byte[] nonce, byte[] box) {}

    /** What was sealed. */
    public record Opened(String name, String pin) {}

    /** The host's key for one connection. */
    public static KeyPair hostKey() {
        try {
            return KeyPairGenerator.getInstance("X25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("this Java has no X25519", e);
        }
    }

    /** {@code key}'s public half, as it is sent. */
    public static byte[] publicBytes(KeyPair key) {
        return key.getPublic().getEncoded();
    }

    /** Seal {@code name} and {@code pin} for the host whose public key is {@code hostPublic}; {@code context} too must match. */
    public static Sealed seal(byte[] hostPublic, String name, String pin, byte[] context) throws GeneralSecurityException {
        KeyPair mine = hostKey();
        byte[] myPublic = publicBytes(mine);
        byte[] secret = agree(mine, hostPublic);
        byte[] nonce = new byte[NONCE];
        RANDOM.nextBytes(nonce);
        byte[] n = name.getBytes(StandardCharsets.UTF_8);
        byte[] p = pin.getBytes(StandardCharsets.US_ASCII);
        byte[] plain = new byte[2 + n.length + p.length];
        plain[0] = (byte) (n.length >> 8);
        plain[1] = (byte) n.length;
        System.arraycopy(n, 0, plain, 2, n.length);
        System.arraycopy(p, 0, plain, 2 + n.length, p.length);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(boxKey(secret, hostPublic, myPublic), "AES"),
                new GCMParameterSpec(128, nonce));
        c.updateAAD(context);
        byte[] box = c.doFinal(plain);
        java.util.Arrays.fill(plain, (byte) 0);
        return new Sealed(myPublic, nonce, box);
    }

    /** Open what a player sealed for {@code host}; throws when it was not sealed for it, or was changed on the way. */
    public static Opened open(KeyPair host, Sealed s, byte[] context) throws GeneralSecurityException {
        if (s.nonce().length != NONCE) throw new GeneralSecurityException("bad nonce");
        byte[] hostPublic = publicBytes(host);
        byte[] secret = agree(host, s.publicKey());
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(boxKey(secret, hostPublic, s.publicKey()), "AES"),
                new GCMParameterSpec(128, s.nonce()));
        c.updateAAD(context);
        byte[] plain = c.doFinal(s.box());
        if (plain.length < 2) throw new GeneralSecurityException("too short");
        int n = ((plain[0] & 0xFF) << 8) | (plain[1] & 0xFF);
        if (2 + n > plain.length) throw new GeneralSecurityException("bad length");
        String name = new String(plain, 2, n, StandardCharsets.UTF_8);
        String pin = new String(plain, 2 + n, plain.length - 2 - n, StandardCharsets.US_ASCII);
        java.util.Arrays.fill(plain, (byte) 0);
        return new Opened(name, pin);
    }

    private static byte[] agree(KeyPair mine, byte[] theirPublic) throws GeneralSecurityException {
        PublicKey theirs = KeyFactory.getInstance("X25519").generatePublic(new X509EncodedKeySpec(theirPublic));
        KeyAgreement ka = KeyAgreement.getInstance("X25519");
        ka.init(mine.getPrivate());
        ka.doPhase(theirs, true);
        return ka.generateSecret();
    }

    /** The AES key: the agreed secret and both public keys, hashed together with what it is for. */
    private static byte[] boxKey(byte[] secret, byte[] hostPublic, byte[] playerPublic) throws GeneralSecurityException {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        d.update("Larson's Arcade sign-in v1".getBytes(StandardCharsets.US_ASCII));
        d.update(secret);
        d.update(hostPublic);
        d.update(playerPublic);
        return d.digest();
    }
}
