package com.larsons.game.tools;

import com.larsons.game.g3d.world.Kit;
import com.larsons.game.g3d.world.Room;
import com.larsons.game.g3d.world.RoomLight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Works out the soft light of the looter-shooter's finished rooms - what bounces off their walls, and how dark their corners are -
 * as carefully as it is ever done, and keeps it beside them ({@code <room>.light}); and how dark the corners are of the pieces that all other
 * rooms are put together from ({@code <kit>.open}). To be run whenever a room, its lamps or its surfaces have changed, or a piece has: until
 * then the game sees that the file is out of date and works it out itself as it loads, roughly.
 *
 * <pre>
 *   ./gradlew roomLight                       # all there are
 *   ./gradlew roomLight -Proom=tomb           # one, a room or a file of pieces
 * </pre>
 */
public final class RoomLightTool {

    private RoomLightTool() {}

    /** {@code <assets/shooter> [name ...]}: all of them when none is named. */
    public static void main(String[] args) throws IOException {
        Path folder = Path.of(args.length > 0 ? args[0] : "assets/shooter"), rooms = folder.resolve("rooms"), kit = folder.resolve("kit");
        List<String> names = new ArrayList<>();
        for (int i = 1; i < args.length; i++) if (!args[i].isBlank()) names.add(args[i]);
        if (names.isEmpty()) {
            for (Path in : List.of(kit, rooms)) {
                try (Stream<Path> files = Files.list(in)) {
                    files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".shapes")).sorted().forEach(f -> names.add(f.substring(0, f.length() - 7)));
                }
            }
        }
        for (String name : names) {
            if (Files.isRegularFile(kit.resolve(name + ".shapes"))) {
                Kit.work(kit, name);
                System.out.println("[world] " + kit.resolve(name + ".open") + " written");
                continue;
            }
            Room r = Room.forLight(rooms, name, folder.resolve("surfaces"), RoomLight.Care.FULL);
            r.keepLight(rooms);
            System.out.println("[world] " + rooms.resolve(name + ".light") + " written");
        }
    }
}
