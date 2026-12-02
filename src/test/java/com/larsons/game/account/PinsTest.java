package com.larsons.game.account;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.*;

/** PINs: what will do, how the host keeps them, and how they cross the line sealed. */
class PinsTest {

    private final SecureRandom random = new SecureRandom();

    @Test
    void aPinIsSixDigits() {
        assertTrue(Pins.wellFormed("048213"));
        for (String bad : new String[]{null, "", "12345", "1234567", "12a456", " 12345", "١٢٣٤٥٦", "12 456"}) {
            assertFalse(Pins.wellFormed(bad), "\"" + bad + "\"");
            assertNotNull(Pins.problem(bad));
        }
    }

    @Test
    void theFirstGuessesWillNotDo() {
        for (String weak : new String[]{"000000", "111111", "999999", "123456", "234567", "456789", "987654",
                "654321", "012345"}) {
            assertNotNull(Pins.problem(weak), weak);
        }
        for (String fine : new String[]{"048213", "112233", "135790", "000001", "121212", "908172"}) {
            assertNull(Pins.problem(fine), fine);
        }
    }

    @Test
    void onlyAHashIsKeptAndOnlyThePinMatchesIt() {
        Pins.Hash h = Pins.hash("048213", random);
        assertTrue(Pins.matches("048213", h));
        assertFalse(Pins.matches("048214", h));
        assertFalse(Pins.matches("", h));
        assertFalse(Pins.matches("048213", null));
        String kept = h.encode();
        assertFalse(kept.contains("048213"));
        assertTrue(kept.startsWith("pbkdf2-sha256$" + Pins.ROUNDS + "$"), kept);
        Pins.Hash back = Pins.Hash.decode(kept);
        assertNotNull(back);
        assertTrue(Pins.matches("048213", back));
        // the same PIN, salted anew, hashes differently
        assertNotEquals(kept, Pins.hash("048213", random).encode());
        for (String junk : new String[]{null, "", "plain", "argon2id$1$a$b", "pbkdf2-sha256$x$a$b",
                "pbkdf2-sha256$0$AAAA$AAAA"}) {
            assertNull(Pins.Hash.decode(junk), junk);
        }
    }

    @Test
    void theSignInIsSealedForThisHostAlone() throws Exception {
        KeyPair host = SignInSeal.hostKey();
        byte[] context = {1};
        SignInSeal.Sealed s = SignInSeal.seal(SignInSeal.publicBytes(host), "Zoë Larson", "048213", context);
        assertFalse(new String(s.box(), StandardCharsets.ISO_8859_1).contains("048213"), "the PIN is not there to read");
        SignInSeal.Opened o = SignInSeal.open(host, s, context);
        assertEquals("Zoë Larson", o.name());
        assertEquals("048213", o.pin());

        // another host's key, another purpose, or a byte changed on the way: it does not open
        assertThrows(GeneralSecurityException.class, () -> SignInSeal.open(SignInSeal.hostKey(), s, context));
        assertThrows(GeneralSecurityException.class, () -> SignInSeal.open(host, s, new byte[]{0}));
        byte[] box = s.box().clone();
        box[3] ^= 1;
        assertThrows(GeneralSecurityException.class,
                () -> SignInSeal.open(host, new SignInSeal.Sealed(s.publicKey(), s.nonce(), box), context));
        assertThrows(GeneralSecurityException.class,
                () -> SignInSeal.open(host, new SignInSeal.Sealed(s.publicKey(), new byte[4], s.box()), context));
        // each sealing is new: the same name and PIN never look the same twice
        SignInSeal.Sealed again = SignInSeal.seal(SignInSeal.publicBytes(host), "Zoë Larson", "048213", context);
        assertFalse(java.util.Arrays.equals(s.box(), again.box()));
    }
}
