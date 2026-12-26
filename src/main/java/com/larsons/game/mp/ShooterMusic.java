package com.larsons.game.mp;

import com.larsons.game.audio.Score;
import com.larsons.game.audio.SoundKeys;
import com.larsons.game.audio.Sounds;
import com.larsons.game.shooter.Arena;
import com.larsons.game.shooter.Monster;
import com.larsons.game.shooter.Play;
import com.larsons.game.shooter.Site;
import com.larsons.game.shooter.Trail;

/**
 * What the orchestra plays to a run of the looter-shooter ({@link Score}). Every kind of place has its piece, and how much of the
 * orchestra plays it goes by how bad it is there just now: a tune while nothing moves; a beat as soon as something does; drums as it
 * comes close; and the brass when there is hardly a way out. Each of the three great ones has a piece of its own, and the less is left
 * of it, the more there is to hear. What happens once - a room is cleared, a boss comes out, it falls, the run is over - is said over
 * it, while the rest of them keep still. It begins on the game's title, and goes on from there into the gatehouse.
 */
final class ShooterMusic {

    /** How loud all of it is: a fight is to be heard over it. */
    private static final double LOUD = 0.80;
    /** How loud a piece goes on while something else is said, and while one lies there. */
    private static final double UNDER = 0.30, FAINT = 0.50;
    /** How long what is said once takes, s, and how long before its end the piece after it begins. */
    private static final double CLEAR = 5.0, COMES = 6.4, FALLEN = 9.4, OVER = 12.5, INTO = 2.0;
    /** A boss falls loudly, and three bells toll for a run ({@code over}): the orchestra lets them have their say first, s. */
    private static final double DIES = 1.0, TOLLS = 3.4;
    /** The brass plays for so long at a stretch, and then leaves the others to themselves for so long, s. */
    private static final double BLOWS = 26, BREATHES = 12;
    /** A boss that has lost so much of its health rages, and one that has only so much left is at its last. */
    private static final double RAGES = 0.75, LAST = 0.25;

    private final Score score = new Score();
    private final Heat heat = new Heat();
    private final Trail.Spot spot = new Trail.Spot();
    private Play play;
    /** What was so a frame ago: how far the room was, whether its boss was there, and whether it has fallen. */
    private int phase = -1;
    private boolean met, fell;
    /** For so long something is being said, and so long it takes till the next piece may begin, s; what is about to be said, and in how long. */
    private double says, waits, soon;
    private String next;
    /** How long the brass has been playing, and for how long it still rests, s. */
    private double blown, breath;
    /** Whether somebody has wanted it since the last look ({@link #rests}), and before that. */
    private boolean wanted, was;

    /** How bad it is, 0 (nothing moves) to 1 (hardly a way out). */
    static final class Heat {
        /**
         * From so far off one of the dead is half as bad as beside one, metres; so many as a zombie at one's side make it two thirds as
         * bad as it can be, for one player, and for more of them that many more.
         */
        private static final double NEAR = 9, MANY = 3.2, PARTY = 0.55;
        /** How fast it gets worse, and better again, and how long a blow is felt, s. */
        private static final double WORSE = 0.9, BETTER = 5, FELT = 4;
        /** A fight is never less than this. */
        private static final double LEAST = 0.20;

        private double is, felt;

        double is() {
            return is;
        }

        /** How bad one of the dead is that is so many metres off. */
        static double weighs(Monster.Kind kind, double off) {
            return Math.sqrt(kind.danger) / (1 + off * off / (NEAR * NEAR));
        }

        /** Something has happened that makes it worse, 0 to 1. */
        void feels(double much) {
            felt += (1 - felt) * much;
        }

        /** {@code dt} seconds on: whether there is a fight, how bad all who are round one are together, and how many players there are. */
        void update(double dt, boolean fights, double round, int party) {
            felt *= Math.exp(-dt / FELT);
            double to = !fights ? 0 : Math.max(LEAST, 1 - Math.exp(-round / (MANY * Math.pow(Math.max(1, party), PARTY))) * (1 - 0.5 * felt));
            is += (to - is) * (1 - Math.exp(-dt / (to > is ? WORSE : BETTER)));
        }
    }

    /** The piece of a place; of a lair: the one that is played there once its boss is no more. */
    static Score.Piece of(Site site) {
        if (site.size() == Site.Size.GATEHOUSE) return Score.Piece.GATE;
        return switch (site.style()) {
            case CRYPT, CATACOMB -> Score.Piece.STONE;
            case CHAPEL, CISTERN -> Score.Piece.WATER;
            case GRAVEYARD, RUINS -> Score.Piece.SKY;
            case SWAMP -> Score.Piece.SWAMP;
        };
    }

    static Score.Piece of(Monster.Kind boss) {
        return switch (boss) {
            case BEAST -> Score.Piece.BEAST;
            case SEXTON -> Score.Piece.SEXTON;
            default -> Score.Piece.REAPER;
        };
    }

    /** Something has happened. */
    void happened(Play.Event e, int own) {
        switch (e) {
            case Play.Hurt h -> heat.feels(0.30);
            case Play.Fired f -> heat.feels(f.who() == own ? 0.05 : 0.02);
            case Play.Burst b -> heat.feels(0.15);
            default -> {}
        }
    }

    /** On the game's title: the gatehouse's piece, as it is while nobody is about to set out. */
    void title() {
        goesOn();
        score.update();
        score.play(Score.Piece.GATE);
        score.loud(LOUD);
        score.wants("bed", 1);
        score.wants("quiet", 1);
        score.wants("pulse", 0);
    }

    /** What is played now, or null. */
    Score.Piece piece() {
        return score.piece();
    }

    /** Somebody wants it in this frame. */
    void goesOn() {
        wanted = true;
    }

    /** After every frame: once nobody wants it any more it is over. */
    void rests() {
        if (was && !wanted) leaves();
        was = wanted;
        wanted = false;
    }

    /** {@code dt} seconds on in {@code play}'s room, for somebody whose eyes are at (x, y, z); {@code down}: who lies there. */
    void update(double dt, Play play, double x, double y, double z, boolean down) {
        score.update();
        says = Math.max(0, says - dt);
        waits = Math.max(0, waits - dt);
        if (next != null && (soon -= dt) <= 0) {
            Sounds.play(SoundKeys.shooter(SoundKeys.SCORE + next), LOUD);
            next = null;
        }
        if (play != this.play) {
            this.play = play;
            phase = -1;
            met = fell = false;
        }
        int now = play.phase();
        Site site = play.place.site();
        Score.Piece piece = of(site);
        double round = 0, left = 1;
        boolean stands = false;
        for (int i = 0; i < Arena.MONSTERS; i++) {
            if (!play.monster(i, spot)) continue;
            Monster.Kind k = Monster.kind(spot.is);
            boolean lies = Monster.state(spot.is) == Monster.DOWN;
            if (!lies) round += Heat.weighs(k, Math.sqrt((spot.x - x) * (spot.x - x) + (spot.y - y) * (spot.y - y) + (spot.z - z) * (spot.z - z)));
            if (!k.boss()) continue;
            left = lies ? 0 : Monster.health(spot.is);
            stands = left > 0;
        }
        int party = 0;
        for (int i = 0; i < Arena.SEATS; i++) if (play.stat(i).there) party++;
        heat.update(dt, now == Arena.FIGHT, round, party);
        if (site.boss() != null) {
            if (stands && !met) says("comes", 0, COMES);
            met |= stands;
            boolean falls = met && !stands && (left == 0 || now == Arena.CLEAR);
            if (falls && !fell) says("fallen", DIES, FALLEN);
            fell |= falls;
            // (it is quiet until it comes: there is time to wonder)
            if (!fell && now != Arena.CLEAR) piece = met ? of(site.boss()) : null;
        } else if (now == Arena.CLEAR && phase >= 0 && phase != now) {
            says("clear", 0, CLEAR);
            waits = 0;
        }
        if (now == Arena.LOST) {
            if (phase >= 0 && phase != now) says("over", TOLLS, OVER);
            piece = null;
        }
        phase = now;
        if (piece == null || waits == 0) score.play(piece);
        else if (score.piece() != piece) score.play(null);
        score.loud(LOUD * (says > 0 && waits == 0 ? UNDER : down ? FAINT : 1));
        double h = heat.is();
        if (score.piece() == Score.Piece.GATE) {
            // they get ready: somebody stands at the door
            boolean goes = play.goingTo() >= 0;
            for (int i = 0; i < 4; i++) goes |= play.waiting(i) > 0;
            h = goes ? 1 : 0;
        }
        score.wants("bed", 1);
        score.wants("quiet", 1 - between(0.05, 0.18, h));
        score.wants("pulse", between(0.06, 0.26, h));
        score.wants("drums", between(0.32, 0.54, h));
        score.wants("brass", brass(dt, between(0.58, 0.82, h)));
        score.wants("main", 1);
        score.wants("rage", left < RAGES ? 1 : 0);
        score.wants("last", left < LAST ? 1 : 0);
    }

    /** How loud the brass is to be, when it is as bad as {@code wants}: even then not all the time. */
    private double brass(double dt, double wants) {
        breath = Math.max(0, breath - dt);
        if (breath > 0) return 0;
        blown = Math.max(0, blown + (wants > 0.3 ? dt : -2 * dt));
        if (blown < BLOWS) return wants;
        blown = 0;
        breath = BREATHES;
        return 0;
    }

    /** One of the short pieces, over all else, in {@code later} seconds. */
    private void says(String what, double later, double seconds) {
        next = what;
        soon = later;
        says = later + seconds;
        waits = says - INTO;
    }

    private static double between(double from, double to, double x) {
        double k = Math.clamp((x - from) / (to - from), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** It is over, and at once. */
    void leaves() {
        score.close();
        play = null;
        next = null;
        says = waits = 0;
    }
}
