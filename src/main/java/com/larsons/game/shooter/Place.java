package com.larsons.game.shooter;

import com.larsons.game.net.Wire;

/**
 * Where a player is to go: the number their packets carry from now on ({@code visit}: no two rooms of a host's have the
 * same), which room of the run it is (0: the gatehouse), what it is made out of, whether the run is a challenge ({@link
 * Run#challenge}), and what the host's own room comes to ({@link Ground#sum}).
 */
public record Place(int visit, int number, Site site, boolean challenge, int sum) {

    public void write(Wire.Writer w) {
        w.i16(visit).i16(number);
        site.write(w);
        w.bool(challenge).i32(sum);
    }

    public static Place read(Wire.Reader r) {
        return new Place(r.u16(), r.u16(), Site.read(r), r.bool(), r.i32());
    }
}
