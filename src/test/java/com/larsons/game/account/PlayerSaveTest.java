package com.larsons.game.account;

import com.larsons.game.GameVersion;
import com.larsons.game.util.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The player's own save: kept between versions of the game, read leniently, never holding a PIN. */
class PlayerSaveTest {

    @TempDir
    Path dir;

    @Test
    void whatIsSavedComesBack() throws Exception {
        Path file = dir.resolve("player.json");
        PlayerSave s = PlayerSave.load(file);
        assertFalse(s.existed());
        s.name = "Larson";
        s.look = "body=feminine";
        s.signedIn("203.0.113.7:7777", "Friday Night", "Larson", 340, 1250, 2);
        s.signedIn("127.0.0.1:7777", "Home", "Lars", 60, 0, 0);
        s.save();
        assertTrue(s.existed());

        PlayerSave back = PlayerSave.load(file);
        assertTrue(back.existed());
        assertEquals(GameVersion.NUMBER, back.writtenBy());
        assertEquals("Larson", back.name);
        assertEquals("body=feminine", back.look);
        assertEquals(2, back.lobbies().size());
        assertEquals("127.0.0.1:7777", back.lobbies().get(0).address, "the latest first");
        assertEquals("Larson", back.accountAt("203.0.113.7:7777"));
        PlayerSave.Lobby l = back.lobby("203.0.113.7:7777");
        assertEquals("Friday Night", l.lobby);
        assertEquals(340, l.tokens);
        assertEquals(1250, l.tickets);
        assertEquals(2, l.prizes);
        assertNull(back.accountAt("198.51.100.1:7777"));
        assertFalse(Files.readString(file).toLowerCase().contains("pin"), "never a PIN");
    }

    @Test
    void whatANewerVersionWroteIsWrittenBackAsItWas() throws Exception {
        Path file = dir.resolve("player.json");
        Files.writeString(file, """
                {"format": 1, "game": "0.7.0", "name": "Larson", "look": "body=masculine", "favourite": "air hockey",
                 "lobbies": [{"address": "203.0.113.7:7777", "lobby": "Friday Night", "account": "Larson",
                              "tokens": 10, "tickets": 20, "prizes": 1, "seen": "2027-01-01T00:00:00Z",
                              "pinned": true}]}""");
        PlayerSave s = PlayerSave.load(file);
        assertEquals("0.7.0", s.writtenBy());
        assertEquals("Larson", s.accountAt("203.0.113.7:7777"));
        s.signedIn("203.0.113.7:7777", "Friday Night", "Larson", 99, 20, 1);
        s.save();
        Map<String, Object> j = Json.asObject(Json.parse(Files.readString(file)));
        assertEquals(GameVersion.NUMBER, j.get("game"));
        assertEquals("air hockey", j.get("favourite"));
        Map<String, Object> l = Json.asObject(Json.asArray(j.get("lobbies")).get(0));
        assertEquals(Boolean.TRUE, l.get("pinned"));
        assertEquals(99.0, ((Number) l.get("tokens")).doubleValue());
    }

    @Test
    void aNewerFormIsKeptAsideBeforeItIsWrittenOver() throws Exception {
        Path file = dir.resolve("player.json");
        String newer = """
                {"format": 3, "game": "2.0.0", "name": "Larson", "lobbies": []}""";
        Files.writeString(file, newer);
        PlayerSave s = PlayerSave.load(file);
        assertEquals("Larson", s.name, "read as far as it can be");
        assertEquals(newer, Files.readString(dir.resolve("player.json.from-2.0.0")));
        s.save();
        assertEquals(newer, Files.readString(dir.resolve("player.json.from-2.0.0")));
    }

    @Test
    void anUnreadableSaveIsKeptAside() throws Exception {
        Path file = dir.resolve("player.json");
        Files.writeString(file, "{\"name\": \"Lar");
        PlayerSave s = PlayerSave.load(file);
        assertFalse(s.existed());
        assertEquals("{\"name\": \"Lar", Files.readString(dir.resolve("player.json.unreadable")));
        s.name = "Larson";
        s.save();
        assertEquals("Larson", PlayerSave.load(file).name);
    }

    @Test
    void theListKeepsTheLatestFifty() {
        PlayerSave s = PlayerSave.load(dir.resolve("player.json"));
        for (int i = 0; i < 60; i++) s.signedIn("198.51.100." + i + ":7777", "Lobby " + i, "Me", i, 0, 0);
        List<PlayerSave.Lobby> list = s.lobbies();
        assertEquals(50, list.size());
        assertEquals("198.51.100.59:7777", list.get(0).address);
        assertNull(s.lobby("198.51.100.0:7777"), "the oldest went");
        s.signedIn("198.51.100.30:7777", "Lobby 30", "Me", 5, 0, 0);
        assertEquals("198.51.100.30:7777", s.lobbies().get(0).address, "back to the top");
        assertEquals(50, s.lobbies().size());
    }

    @Test
    void theSaveFolderCanBeChosen() {
        Path before = SaveFolder.folder();
        try {
            SaveFolder.fromArgs(new String[]{"--name=Me", "--saves=" + dir});
            assertEquals(dir, SaveFolder.folder());
            assertEquals(dir.resolve("player.json"), SaveFolder.playerFile());
            assertEquals(dir.resolve("host"), SaveFolder.hostFolder());
        } finally {
            SaveFolder.use(null);
        }
        assertEquals(before, SaveFolder.folder());
        assertFalse(SaveFolder.systemFolder().toString().isBlank());
    }
}
