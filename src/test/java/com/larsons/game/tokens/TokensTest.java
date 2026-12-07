package com.larsons.game.tokens;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** How the arcade says amounts, and what the host gave. */
class TokensTest {

    @Test
    void amountsAreSaidPlainly() {
        assertEquals("1 token", Tokens.count(1, "token"));
        assertEquals("1,250 tickets", Tokens.count(1250, "ticket"));
        assertEquals("100 tokens and 5 tickets", Tokens.both(100, 5));
        assertEquals("1 ticket", Tokens.both(0, 1));
        assertEquals("", Tokens.both(0, 0));
    }

    @Test
    void whatTheHostGaveOrTookBack() {
        assertEquals("gave Ann 100 tokens and 5 tickets", Tokens.gift(100, 5, "Ann"));
        assertEquals("gave you 1 ticket", Tokens.gift(0, 1, "you"));
        assertEquals("took back 50 tokens from Ann", Tokens.gift(-50, 0, "Ann"));
        assertEquals("gave you 1,000 tokens and took back 3 tickets", Tokens.gift(1000, -3, "you"));
        assertEquals("gave Ann nothing", Tokens.gift(0, 0, "Ann"));
    }
}
