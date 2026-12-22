package com.larsons.game.tools;

import com.larsons.game.g3d.world.Room;
import com.larsons.game.g3d.world.RoomLight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Works out the soft light of the looter-shooter's rooms - what bounces off their walls, and how dark their corners are -
 * as carefully as it is ever done, and keeps it beside them ({@code <room>.light}). To be run whenever a room, its
 * lamps or its surfaces have changed: until then the game sees that the file is out of date and works the light out
 * itself as it loads, roughly.
 *
 * <pre>
 *   ./gradlew roomLight                       # all the rooms there are
 *   ./gradlew roomLight -Proom=tomb           # one
 * </pre>
 */
public final class RoomLightTool {

    private RoomLightTool() {}

    /** {@code <assets/shooter> [room ...]}: all the rooms when none is named. */
    public static void main(String[] args) throws IOException {
        Path folder = Path.of(args.length > 0 ? args[0] : "assets/shooter"), rooms = folder.resolve("rooms");
        List<String> names = new ArrayList<>();
        for (int i = 1; i < args.length; i++) if (!args[i].isBlank()) names.add(args[i]);
        if (names.isEmpty()) {
            try (Stream<Path> files = Files.list(rooms)) {
                files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".shapes")).sorted().forEach(f -> names.add(f.substring(0, f.length() - 7)));
            }
        }
        for (String name : names) {
            Room r = Room.forLight(rooms, name, folder.resolve("surfaces"), RoomLight.Care.FULL);
            r.keepLight(rooms);
            System.out.println("[world] " + rooms.resolve(name + ".light") + " written");
        }
    }
}
