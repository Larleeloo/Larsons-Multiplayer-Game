package com.larsons.game.mp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The command line's options, for trying the arcade out. */
class ArcadeOptionsTest {

    @Test
    void nothingGivenIsTheLaunchScreen() {
        Arcade.Options o = Arcade.Options.parse(new String[0]);
        assertEquals("launch", o.screen());
        assertEquals(-1, o.port());
        assertEquals(0, o.bots());
        assertNull(o.shot());
        assertNull(o.camera());
        assertNull(o.open());
    }

    @Test
    void everyOptionIsRead() {
        Arcade.Options o = Arcade.Options.parse(new String[]{"--screen=lobby", "--port=4321", "--bots=40",
                "--view=third", "--name=Sam", "--shot=a.png", "--frames=9", "--join=10.0.0.2:7777",
                "--open=settings:sound", "--camera=1,2,3,90,-10"});
        assertEquals("lobby", o.screen());
        assertEquals(4321, o.port());
        assertEquals(15, o.bots(), "a lobby of 16 at most");
        assertEquals("third", o.view());
        assertEquals("Sam", o.name());
        assertEquals("a.png", o.shot());
        assertEquals(9, o.frames());
        assertEquals("10.0.0.2:7777", o.join());
        assertEquals("settings:sound", o.open());
        assertArrayEquals(new double[]{1, 2, 3, 90, -10}, o.camera());
    }

    @Test
    void numbersThatAreNotNumbersAreIgnored() {
        Arcade.Options o = Arcade.Options.parse(new String[]{"--port=abc", "--bots=many", "--frames=x"});
        assertEquals(-1, o.port());
        assertEquals(0, o.bots());
        assertEquals(150, o.frames());
    }
}
