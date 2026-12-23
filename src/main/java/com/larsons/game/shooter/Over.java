package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

import java.util.ArrayList;
import java.util.List;

/** How a run ended: how many rooms were cleared, for how long it went, whether it was a challenge, and what each of the party did, the best score first. */
public record Over(int rooms, int seconds, boolean challenge, List<Row> rows) {

    /** One of them; {@code coins}: what came home with them. */
    public record Row(int place, String name, int score, int kills, int heads, int downs, int helped, int coins, boolean best) {}

    public void write(Wire.Writer w) {
        w.i16(rooms).i32(seconds).bool(challenge).u8(rows.size());
        for (Row r : rows) {
            w.u8(r.place).str(r.name, 80).i32(r.score).i32(r.kills).i32(r.heads).i16(r.downs).i16(r.helped).i32(r.coins).bool(r.best);
        }
    }

    public static Over read(Wire.Reader r) {
        int rooms = r.u16(), seconds = r.i32();
        boolean challenge = r.bool();
        int n = r.u8();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            rows.add(new Row(r.u8(), r.str(80), r.i32(), r.i32(), r.i32(), r.u16(), r.u16(), r.i32(), r.bool()));
        }
        return new Over(rooms, seconds, challenge, List.copyOf(rows));
    }
}
