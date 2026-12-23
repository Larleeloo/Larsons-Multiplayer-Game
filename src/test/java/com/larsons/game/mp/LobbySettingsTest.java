package com.larsons.game.mp;

import com.larsons.game.lobby.Appearance;
import com.larsons.game.net.Protocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** config/lobby.json: what the player chose, kept between runs, and kept sensible. */
class LobbySettingsTest {

    @TempDir
    Path dir;

    @Test
    void whatIsSavedComesBack() {
        Path file = dir.resolve("lobby.json");
        LobbySettings s = LobbySettings.load(file);
        s.name = "Robin";
        s.look = Cosmetics.random(Appearance.MASCULINE, new java.util.Random(3));
        s.hostPort = 4242;
        s.serverName = "Friday Night";
        s.maxPlayers = 8;
        s.challenge = true;
        s.view = "third";
        s.fov = 100;
        s.invertY = true;
        s.worldQuality = "ultra";
        s.renderScale = 0.75;
        s.use(LobbySettings.PRESETS.get(2));
        s.joined("203.0.113.7", 7777);
        s.save();

        LobbySettings t = LobbySettings.load(file);
        assertEquals("Robin", t.name);
        assertEquals(s.look, t.look);
        assertEquals(4242, t.hostPort);
        assertEquals("Friday Night", t.serverName);
        assertEquals(8, t.maxPlayers);
        assertTrue(t.challenge);
        assertTrue(t.thirdPerson());
        assertEquals(100, t.fov);
        assertTrue(t.invertY);
        assertEquals(0.75, t.renderScale);
        assertEquals("ultra", t.worldQuality);
        assertEquals(LobbySettings.PRESETS.get(2).name(), t.colorPreset);
        assertEquals(LobbySettings.PRESETS.get(2).saturation(), t.saturation);
        assertEquals("203.0.113.7", t.lastAddress);
        assertEquals(java.util.List.of("203.0.113.7:7777"), t.recent);
    }

    @Test
    void nonsenseInTheFileIsPutRight() throws Exception {
        Path file = dir.resolve("lobby.json");
        Files.writeString(file, "{\"name\": \"   \", \"hostPort\": 80, \"maxPlayers\": 99, \"fov\": 500,"
                + " \"view\": \"sideways\", \"renderScale\": 9, \"gamma\": -1, \"look\": \"body=masculine;hat=crown\"}");
        LobbySettings s = LobbySettings.load(file);
        assertEquals("Player", s.name);
        assertEquals(Protocol.DEFAULT_PORT, s.hostPort, "a port of four digits");
        assertEquals(Protocol.MAX_PLAYERS, s.maxPlayers);
        assertEquals(120, s.fov);
        assertFalse(s.thirdPerson());
        assertEquals(1.5, s.renderScale);
        assertEquals(1.6, s.gamma);
        assertEquals(Appearance.MASCULINE, s.look.body());
        assertNull(s.look.get("hat"));
    }

    @Test
    void aBrokenFileIsTheDefaults() throws Exception {
        Path file = dir.resolve("lobby.json");
        Files.writeString(file, "{ this is not json");
        LobbySettings s = LobbySettings.load(file);
        assertEquals("Player", s.name);
        assertEquals(Protocol.DEFAULT_PORT, s.hostPort);
    }

    @Test
    void placesJoinedBeforeAreNewestFirstAndFew() {
        LobbySettings s = new LobbySettings(null);
        for (int i = 0; i < 10; i++) s.joined("10.0.0." + i, 7777);
        s.joined("10.0.0.5", 7777);
        assertEquals(LobbySettings.RECENT, s.recent.size());
        assertEquals("10.0.0.5:7777", s.recent.get(0));
        assertEquals(1, s.recent.stream().filter("10.0.0.5:7777"::equals).count());
        assertEquals("10.0.0.9:7777", s.recent.get(1));
    }

    @Test
    void lookSpeedsRiseWithTheirSliders() {
        LobbySettings s = new LobbySettings(null);
        s.mouseSensitivity = 0.2;
        double slow = s.mouseRadiansPerPixel();
        s.mouseSensitivity = 0.8;
        assertTrue(s.mouseRadiansPerPixel() > slow);
        s.padLookSpeed = 0;
        double pad = s.padRadiansPerSecond();
        s.padLookSpeed = 1;
        assertTrue(s.padRadiansPerSecond() > pad && pad > 0);
    }
}
