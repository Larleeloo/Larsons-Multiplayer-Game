package com.larsons.game.pinball;

import com.larsons.game.lobby.Move;
import com.larsons.game.net.Wire;

import java.util.ArrayList;
import java.util.List;

import static com.larsons.game.pinball.Playfield.*;

/**
 * A pinball table as the host runs it: the balls, the flippers and the plunger, every bumper, slingshot, target and
 * lane on the {@link Playfield}, and a game's rules - three balls, the score, the bonus and its multiplier, the lock,
 * two-ball multiball and its jackpot, the extra ball, the ball save, the skill shot and the tilt.
 *
 * <p><b>A game.</b> A game costs {@link #PRICE} tokens (the host takes them: {@link #play}) and is
 * {@value #BALLS} balls. Each ball is served onto the plunger in the shooter lane: pulled back ({@link #PULL} held,
 * or the stick drawn back) and let go, it launches the ball round the arch at the top. The flippers ({@link #LEFT},
 * {@link #RIGHT}) keep it in play; the ball is over when the last ball in play goes down the drain, and its bonus -
 * what the targets and lanes have added up, times the multiplier - is counted onto the score. After the last ball
 * the game is over: the host pays the score in tickets ({@link #tickets}).
 *
 * <p><b>The rules.</b> Pop bumpers, slingshots and lanes score as they are hit. Rolling through all three top lanes
 * lights them all and puts the bonus multiplier up (to 5x); the flippers move the lit lanes round. Knocking down the
 * three drop targets lights the lock at the saucer; a ball in the saucer then is locked there, and a new ball is
 * served - knock the targets down again and the locked ball is kicked out: multiball, with the jackpot lit at the
 * saucer. The third bank down lights the extra ball, collected at the saucer too. A ball lost in the first
 * {@value #SAVE_SECONDS} seconds after its launch is given back; a launch straight into the top lane that is lit
 * then is the skill shot. Nudging the table ({@link #nudge}) moves the ball a little - twice within a second is a
 * warning, and the third warning tilts the table: the flippers go dead and the ball is lost, with no bonus.
 *
 * <p><b>One tick at a time.</b> Like the claw machine, the table moves on one tick ({@link Move#TICK}) for each
 * input of the player at it ({@link #operate}), and by itself only when nobody plays it ({@link #tick}). Nothing in
 * it is random and nothing reads a clock: trigonometry is {@link StrictMath}'s and every number is rounded to what a
 * snapshot carries at the end of each tick ({@link #quantize}), so the player's own game, playing their inputs again
 * on the host's newest word ({@link #replay}), has the very same ball - their flippers answer at once.
 */
public final class Pinball {

    // ------------------------------------------------------------------ the inputs

    /** In the player's input: the flipper buttons, and the plunger pulled back (held). */
    public static final int LEFT = 64, RIGHT = 128, PULL = 1;

    // ------------------------------------------------------------------ the physics

    /** The pull down the playfield (metres a second squared: the slope's share of gravity, the ball rolling). */
    public static final double G = 1.15;
    /** Steps a tick (the ball moves under half its radius in each at its fastest). */
    static final int SUBSTEPS = 16;
    private static final double H = Move.TICK / SUBSTEPS;
    /** The fastest a ball goes, and what of its speed it loses a second rolling. */
    static final double MAX_SPEED = 6.5, DRAG = 0.08;
    /** The flippers: how fast they swing up (and how quickly they get there), and fall back on their spring. */
    static final double UP_SPEED = 44, UP_ACCEL = 2600, DOWN_SPEED = 26, DOWN_ACCEL = 1400;
    /** How hard a slingshot and a pop bumper kick the ball away (metres a second), and how hard it must hit them. */
    static final double SLING_KICK = 1.1, BUMPER_KICK = 1.3, SLING_HIT = 0.12, BUMPER_HIT = 0.03;
    /** How hard the ball must hit a drop target to knock it down, or a standup to count. */
    static final double TARGET_HIT = 0.22, STANDUP_HIT = 0.12;
    /** A launch at full pull (metres a second); how many ticks pulling back the plunger all the way takes. */
    static final double LAUNCH = 4.4;
    public static final int PULL_MOST = 30;
    /** A nudge: the ball's push (metres a second), and the stick's push that is one. */
    static final double NUDGE = 0.2, NUDGE_STICK = 0.6;
    /** How long an element stays lit after it is hit, and before it counts again (ticks). */
    static final int COOL = 5;

    // ------------------------------------------------------------------ the rules

    /** Tokens a game, and balls a game. */
    public static final int PRICE = 5, BALLS = 3;
    /** Points for each ticket a game's score brings. */
    public static final int TICKET_POINTS = 3_000;
    /** The ball save after a launch (seconds), and after multiball starts. */
    public static final int SAVE_SECONDS = 8, MULTIBALL_SAVE = 10;
    /** How long the saucer holds a ball (ticks); how long the drop targets stay down once all three are. */
    static final int SAUCER_HOLD = 60, JACKPOT_HOLD = 30, BANK_RESET = 45;
    /** A ball left on the plunger this long is launched by itself (ticks): nobody at the table, or somebody idle. */
    static final int AUTO_AWAY = 75, AUTO_IDLE = 20 * Move.TICK_RATE;
    /** How long the end-of-ball bonus count, and the game over, last (ticks). */
    static final int BONUS_TICKS = 100, OVER_TICKS = 180;
    /** Nudges: within this many ticks of the last is a warning; this many warnings tilt it. */
    static final int SHAKE = 60, WARNINGS = 2;
    /** The most balls on the playfield at once (one locked in the saucer counts). */
    public static final int MOST_BALLS = 2;
    /** The most bytes a table takes in a snapshot ({@link #write}: a game on, two balls). */
    public static final int MOST_BYTES = 76;

    public static final int SLING = 100, BUMPER = 1_000, LANE = 1_000, LANES_DONE = 10_000, INLANE = 1_000,
            OUTLANE = 5_000, TARGET = 2_500, BANK = 15_000, STANDUP = 1_500, STANDUPS_DONE = 10_000, SAUCER = 5_000,
            LOCK = 25_000, JACKPOT = 100_000, JACKPOT_UP = 50_000, MOST_JACKPOT = 2_500_000, EXTRA = 25_000,
            SKILL = 25_000;
    /** The bonus each adds. */
    static final int BONUS_SWITCH = 100, BONUS_LANE = 1_000, BONUS_TARGET = 500, BONUS_BANK = 2_000,
            BONUS_SAUCER = 1_000;

    // ------------------------------------------------------------------ what happens (each counted, for the sounds and the lights)

    public static final int EV_SLING = 1, EV_BUMPER = 3, EV_LANE = 6, EV_TARGET = 9, EV_STANDUP = 12, EV_SAUCER = 14,
            EV_INLANE = 15, EV_OUTLANE = 17, EV_DRAIN = 19, EV_LAUNCH = 20, EV_BANK = 21, EV_LOCK_LIT = 22,
            EV_LOCKED = 23, EV_MULTIBALL = 24, EV_JACKPOT = 25, EV_EXTRA_LIT = 26, EV_EXTRA = 27, EV_SAVED = 28,
            EV_WARNING = 29, EV_TILT = 30, EV_SKILL = 31, EV_MULTIPLIER = 32, EV_FLIP = 33, EV_START = 35,
            EV_OVER = 36, EV_KICK = 37, EV_SERVE = 38, EV_LANES = 39, EV_STANDUPS = 40, EV_BALL_OVER = 41,
            EV_SHOOT_AGAIN = 42, EV_NUDGE = 43, EV_PLUNGE = 44;

    /** No game; a ball being played (or waiting on the plunger); the end-of-ball bonus counted; the game over. */
    public enum Phase { IDLE, PLAY, BONUS, OVER }

    /** A ball: on the playfield (in the shooter lane too), or held in the saucer. */
    static final int FIELD = 1, HELD = 2;

    /** A game over: who played it (0: nobody's) and what it scored. */
    public record Over(int player, int score) {}

    // the table (deterministic: what a player's game plays again from a snapshot)
    Phase phase = Phase.IDLE;
    int ticks;
    final Ball[] balls = {new Ball(), new Ball()};
    /** The flippers (0 left, 1 right): angle (up from rest, as the left one's), how fast it turns, the button held. */
    final double[] angle = {FLIPPER_REST, FLIPPER_REST}, spin = new double[2];
    final boolean[] held = new boolean[2];
    /** How far the plunger is pulled back (0..{@link #PULL_MOST}); ticks the served ball has waited on it. */
    int pull, waited;
    /** Last tick's nudges (1 left, 2 right, 4 up): a nudge is a fresh push. */
    int nudged;

    // the game
    int player;
    boolean here;
    int games;
    int score, bonus, mult = 1, ball, extra;
    /** Bits: the top lanes lit, the drop targets down, the standups lit. */
    int lanes, targets, standups;
    /** The skill shot's lane (-1: none); banks of drop targets knocked down this game. */
    int skill = -1, banks;
    boolean lockLit, locked, multiball, extraLit, launched, tilted;
    int jackpot = JACKPOT;
    /** Ticks: the ball save left; the saucer holding its ball; the drop targets coming back up; since the last nudge. */
    int save, saucer, bankUp, shake, warnings;
    /** The bonus still to count onto the score. */
    int counting;
    /** Each element's ticks lit after a hit (slings 0-1, bumpers 2-4, standups 5-6). */
    final int[] lit = new int[7];
    /** What has happened, counted, and the last few (for the sounds and the lights; each once). */
    int events;
    final int[] ring = new int[8];

    // the host's
    /** The last game's score, and its player. */
    int lastScore, lastPlayer;
    private final List<Over> overs = new ArrayList<>();
    /** The table moved on by its player this tick; ticks since it was. */
    private boolean operated;
    private int quiet;

    /** A ball on the table. */
    static final class Ball {
        int state;
        double u, w, vu, vw;

        void copyFrom(Ball o) {
            state = o.state;
            u = o.u;
            w = o.w;
            vu = o.vu;
            vw = o.vw;
        }
    }

    // ------------------------------------------------------------------ what the host does

    /** {@code player} steps up to the table (or back from it: 0, ending a game of theirs there). False when someone else is at it. */
    public boolean stand(int player) {
        // (between games the table goes out in every snapshot a moment: who is at it is news)
        if (phase == Phase.IDLE) ticks = 0;
        if (player == 0) {
            if (this.player != 0 && phase != Phase.IDLE && phase != Phase.OVER) end();
            here = false;
            if (phase == Phase.IDLE || phase == Phase.OVER) this.player = 0;
            return true;
        }
        if (this.player != 0 && this.player != player) return false;
        this.player = player;
        here = true;
        quiet = 0;
        return true;
    }

    /** Who plays it (0: nobody). */
    public int player() {
        return player;
    }

    /** Whether its player is at it. */
    public boolean here() {
        return here && player != 0;
    }

    /** Whether a game is on. */
    public boolean busy() {
        return phase == Phase.PLAY || phase == Phase.BONUS;
    }

    /**
     * {@code player}, at the table, has paid for a game (the host took the tokens): ball 1 is served. False when it
     * cannot start (not theirs, or a game is on).
     */
    public boolean play(int player) {
        if (player == 0 || player != this.player || !here || busy()) return false;
        phase = Phase.PLAY;
        ticks = 0;
        games++;
        score = 0;
        // (all of it fresh: a game ended early - its player stepped back - leaves its bonus, its lights, its tilt)
        bonus = 0;
        counting = 0;
        mult = 1;
        ball = 1;
        extra = 0;
        lanes = 0;
        targets = 0;
        standups = 0;
        skill = -1;
        banks = 0;
        lockLit = false;
        locked = false;
        multiball = false;
        extraLit = false;
        launched = false;
        tilted = false;
        warnings = 0;
        shake = 0;
        save = 0;
        saucer = 0;
        bankUp = 0;
        pull = 0;
        jackpot = JACKPOT;
        for (Ball b : balls) b.state = 0;
        event(EV_START);
        serve();
        quantize();
        return true;
    }

    /** One of the player's inputs: the table moves on a tick by it (the flipper buttons, the plunger, a nudge). */
    public void operate(int player, int buttons, double stickX, double stickZ) {
        if (player == 0 || player != this.player || !here) return;
        step(buttons, stickX, stickZ);
        operated = true;
    }

    /** A tick of the host's: the table moved on by itself when nobody plays it (or their inputs have stopped coming). */
    public void tick() {
        if (operated) quiet = 0;
        else quiet++;
        if (!operated && (!here || quiet > 12 || player == 0)) step(0, 0, 0);
        operated = false;
        if (phase == Phase.IDLE && player != 0 && !here) player = 0;
    }

    /** Whether snapshot number {@code n} carries the table: every one while a game is on (and a moment after), else now and then. */
    public boolean news(int n) {
        return phase != Phase.IDLE || ticks < 30 || n % 15 == 0;
    }

    /** Whether a game of {@code player}'s is on here. */
    public boolean owes(int player) {
        return player != 0 && this.player == player && busy();
    }

    /** The games over since last asked (each once). */
    public List<Over> takeOvers() {
        if (overs.isEmpty()) return List.of();
        List<Over> out = new ArrayList<>(overs);
        overs.clear();
        return out;
    }

    /** The game on ended now, its score as it stands (its player stepped back, or the lobby closes). */
    public void end() {
        if (!busy()) return;
        for (Ball b : balls) b.state = 0;
        over();
        quantize();
    }

    /** The tickets a game's score brings. */
    public static long tickets(int score) {
        return Math.max(0, score) / TICKET_POINTS;
    }

    // ------------------------------------------------------------------ a tick

    /** The table moved on one tick by its player's input: the flipper buttons, the plunger, the stick (a nudge, a pull). */
    void step(int buttons, double stickX, double stickZ) {
        if (ticks < 30_000) ticks++;
        boolean alive = phase == Phase.PLAY && !tilted;
        // the flippers (dead between balls and once tilted), and the lit lanes moved round by a press
        for (int f = 0; f < 2; f++) {
            boolean down = alive && (buttons & (f == 0 ? LEFT : RIGHT)) != 0;
            if (down && !held[f]) {
                event(EV_FLIP + f);
                if (lanes != 0 && lanes != 7) lanes = f == 0 ? ((lanes << 2) | (lanes >> 1)) & 7 : ((lanes >> 2) | (lanes << 1)) & 7;
                if (skill >= 0 && !launched) skill = Math.floorMod(skill + (f == 0 ? -1 : 1), 3);
            }
            held[f] = down;
        }
        // the plunger: drawn back by the button or the stick, let go to launch
        int want = !alive ? 0 : (buttons & PULL) != 0 ? PULL_MOST
                : stickZ < -0.15 ? (int) Math.round(Math.min(1, -stickZ) * PULL_MOST) : 0;
        double fire = 0;
        if (want > pull) {
            pull = Math.min(want, pull + 1);
        } else if (want < pull) {
            if (want == 0 || pull - want > pull / 2) {
                fire = LAUNCH * pull / PULL_MOST;
                if (onPlunger() >= 0) event(EV_PLUNGE);
                pull = 0;
            } else {
                pull = Math.max(want, pull - 2);
            }
        }
        // a ball left on the plunger: launched by itself in the end
        int lane = onPlunger();
        if (alive && lane >= 0 && fire == 0 && pull == 0) {
            waited++;
            if (waited > (here ? AUTO_IDLE : AUTO_AWAY) || multiball && waited > 30) {
                fire = LAUNCH * 0.78;
                waited = 0;
            }
        } else if (lane < 0) {
            waited = 0;
        }
        // a nudge: a fresh push of the stick
        int nudge = 0;
        if (alive) {
            if (stickX < -NUDGE_STICK) nudge |= 1;
            if (stickX > NUDGE_STICK) nudge |= 2;
            if (stickZ > NUDGE_STICK) nudge |= 4;
        }
        int fresh = nudge & ~nudged;
        nudged = nudge;
        if (fresh != 0) nudge(fresh);
        if (shake > 0) shake--;
        for (int i = 0; i < lit.length; i++) if (lit[i] > 0) lit[i]--;
        // the ball moves
        for (int s = 0; s < SUBSTEPS; s++) substep(s, fire);
        rules();
        quantize();
    }

    /** The table nudged ({@code dirs}: 1 left, 2 right, 4 up): every ball in play pushed; too often, a warning, and a tilt. */
    private void nudge(int dirs) {
        double du = ((dirs & 2) != 0 ? NUDGE : 0) - ((dirs & 1) != 0 ? NUDGE : 0), dw = (dirs & 4) != 0 ? NUDGE : 0;
        for (Ball b : balls) {
            if (b.state != FIELD) continue;
            b.vu += du;
            b.vw += dw;
        }
        event(EV_NUDGE);
        if (shake > 0) {
            warnings++;
            if (warnings > WARNINGS) {
                tilted = true;
                held[0] = held[1] = false;
                event(EV_TILT);
            } else {
                event(EV_WARNING);
            }
        }
        shake = SHAKE;
    }

    /** The ball sitting on the plunger (its index; -1: none). */
    int onPlunger() {
        for (int i = 0; i < balls.length; i++) {
            Ball b = balls[i];
            if (b.state == FIELD && b.u > LANE_WALL_U && b.w < tipW(pull) + BALL + 0.01 && Math.abs(b.vw) < 0.3) return i;
        }
        return -1;
    }

    /** Where the plunger's tip is, pulled back {@code pull}. */
    static double tipW(int pull) {
        return PLUNGER_TIP - PULL_DIST * pull / PULL_MOST;
    }

    // ------------------------------------------------------------------ the ball, a little at a time

    /** One step of {@link #SUBSTEPS}: the flippers and the plunger move, then the balls, off whatever they meet. */
    private void substep(int s, double fire) {
        for (int f = 0; f < 2; f++) {
            if (held[f]) {
                spin[f] = Math.min(UP_SPEED, spin[f] + UP_ACCEL * H);
                angle[f] += spin[f] * H;
                if (angle[f] >= FLIPPER_UP) {
                    angle[f] = FLIPPER_UP;
                    spin[f] = 0;
                }
            } else {
                spin[f] = Math.max(-DOWN_SPEED, spin[f] - DOWN_ACCEL * H);
                angle[f] += spin[f] * H;
                if (angle[f] <= FLIPPER_REST) {
                    angle[f] = FLIPPER_REST;
                    spin[f] = 0;
                }
            }
        }
        // the plunger's tip: on its way up for the first steps of a launch
        double tip = tipW(pull), tipSpeed = 0;
        if (fire > 0) {
            double from = PLUNGER_TIP - PULL_DIST * (fire / LAUNCH);
            double at = from + fire * H * (s + 1);
            if (at < PLUNGER_TIP) {
                tip = at;
                tipSpeed = fire;
            } else if (from + fire * H * s < PLUNGER_TIP) {
                tip = PLUNGER_TIP;
                tipSpeed = fire;
            } else {
                tip = PLUNGER_TIP;
            }
        }
        for (int i = 0; i < balls.length; i++) {
            Ball b = balls[i];
            if (b.state != FIELD) continue;
            double u0 = b.u, w0 = b.w;
            b.vw -= G * H;
            double k = 1 - DRAG * H;
            b.vu *= k;
            b.vw *= k;
            double sp = Math.sqrt(b.vu * b.vu + b.vw * b.vw);
            if (sp > MAX_SPEED) {
                b.vu *= MAX_SPEED / sp;
                b.vw *= MAX_SPEED / sp;
            }
            b.u += b.vu * H;
            b.w += b.vw * H;
            for (int pass = 0; pass < 2; pass++) collide(i, b, tip, tipSpeed);
            switches(b, u0, w0);
            if (b.state == FIELD) saucer(i, b);
            if (b.state == FIELD && b.w < DRAIN) drain(i);
        }
        // the balls off each other
        Ball a = balls[0], c = balls[1];
        if (a.state != 0 && c.state != 0) {
            double du = c.u - a.u, dw = c.w - a.w, d2 = du * du + dw * dw, rr = 2 * BALL;
            if (d2 < rr * rr && d2 > 1e-12) {
                double d = Math.sqrt(d2), nu = du / d, nw = dw / d, push = rr - d;
                boolean aFree = a.state == FIELD, cFree = c.state == FIELD;
                double ka = aFree && cFree ? 0.5 : aFree ? 1 : 0, kc = 1 - ka;
                a.u -= nu * push * ka;
                a.w -= nw * push * ka;
                c.u += nu * push * kc;
                c.w += nw * push * kc;
                double rel = (a.vu - c.vu) * nu + (a.vw - c.vw) * nw;
                if (rel > 0) {
                    if (aFree && cFree) {
                        double j = 0.95 * rel;
                        a.vu -= j * nu;
                        a.vw -= j * nw;
                        c.vu += j * nu;
                        c.vw += j * nw;
                    } else if (aFree) {
                        bounce(a, -nu, -nw, 0, 0, 0.5);
                    } else {
                        bounce(c, nu, nw, 0, 0, 0.5);
                    }
                }
            }
        }
    }

    /** Ball {@code b} pushed out of whatever it is in this step, its speed bounced off it. */
    private void collide(int i, Ball b, double tip, double tipSpeed) {
        // the arch over the top: the ball inside its half circle
        if (b.w > ARCH_W) {
            double du = b.u - ARCH_U, dw = b.w - ARCH_W, d = Math.sqrt(du * du + dw * dw);
            if (d > ARCH_R - BALL && d > 1e-9) {
                double nu = -du / d, nw = -dw / d;
                b.u += nu * (d - (ARCH_R - BALL));
                b.w += nw * (d - (ARCH_R - BALL));
                bounce(b, nu, nw, 0, 0, 0.3);
            }
        }
        for (Wall wl : Playfield.walls()) {
            if (wl.kind() == Kind.TARGET && (targets & (1 << wl.id())) != 0) continue;
            // (nearest point on it)
            double abU = wl.bu() - wl.au(), abW = wl.bw() - wl.aw();
            double len2 = abU * abU + abW * abW;
            double t = len2 < 1e-12 ? 0 : ((b.u - wl.au()) * abU + (b.w - wl.aw()) * abW) / len2;
            t = t < 0 ? 0 : t > 1 ? 1 : t;
            double cu = wl.au() + abU * t, cw = wl.aw() + abW * t;
            double du = b.u - cu, dw = b.w - cw, d2 = du * du + dw * dw, reach = BALL + wl.r();
            if (d2 >= reach * reach || d2 < 1e-14) continue;
            double d = Math.sqrt(d2), nu = du / d, nw = dw / d;
            if (wl.kind() == Kind.GATE) {
                // (one way: solid from above, the ball passes up through it from the lane)
                double side = (b.u - wl.au()) * -abW + (b.w - wl.aw()) * abU;
                if (side < 0) continue;
            }
            // (a target is met from the playfield's side alone: one that comes up behind a ball leaves it be)
            if (wl.kind() == Kind.TARGET && b.u < TARGET_U || wl.kind() == Kind.STANDUP && b.u > STANDUP_U) continue;
            b.u += nu * (reach - d);
            b.w += nw * (reach - d);
            double vn = b.vu * nu + b.vw * nw;
            bounce(b, nu, nw, 0, 0, wl.bounce());
            hit(wl, b, nu, nw, -vn);
        }
        // the plunger's tip, across the foot of the shooter lane
        if (b.u > LANE_WALL_U && b.w - tip < BALL) {
            b.w = tip + BALL;
            if (b.vw < tipSpeed) b.vw = tipSpeed + (tipSpeed - b.vw) * (tipSpeed > 0 ? 0 : 0.15);
        }
        // the flippers
        for (int f = 0; f < 2; f++) flipper(f, b);
    }

    /** {@code b}'s speed into the surface (normal nu, nw) bounced back ({@code e}), the surface moving at (su, sw). */
    private static void bounce(Ball b, double nu, double nw, double su, double sw, double e) {
        double ru = b.vu - su, rw = b.vw - sw, vn = ru * nu + rw * nw;
        if (vn >= 0) return;
        b.vu -= (1 + e) * vn * nu;
        b.vw -= (1 + e) * vn * nw;
        // (and a little of its slide along it)
        double tu = ru - vn * nu, tw = rw - vn * nw;
        b.vu -= 0.015 * tu;
        b.vw -= 0.015 * tw;
    }

    /** A bumper, slingshot or target hit at {@code speed} (into it): it kicks, drops, counts. */
    private void hit(Wall wl, Ball b, double nu, double nw, double speed) {
        boolean live = phase == Phase.PLAY && !tilted;
        switch (wl.kind()) {
            case SLING -> {
                if (speed < SLING_HIT || lit[wl.id()] > 0) return;
                lit[wl.id()] = COOL;
                if (!live) return;
                b.vu += nu * SLING_KICK;
                b.vw += nw * SLING_KICK;
                score(EV_SLING + wl.id(), SLING, BONUS_SWITCH);
            }
            case BUMPER -> {
                if (speed < BUMPER_HIT || lit[2 + wl.id()] > 0) return;
                lit[2 + wl.id()] = COOL;
                if (!live) return;
                b.vu += nu * BUMPER_KICK;
                b.vw += nw * BUMPER_KICK;
                score(EV_BUMPER + wl.id(), BUMPER, BONUS_SWITCH);
            }
            case TARGET -> {
                if (speed < TARGET_HIT || !live) return;
                targets |= 1 << wl.id();
                score(EV_TARGET + wl.id(), TARGET, BONUS_TARGET);
                if (targets == 7) bank();
            }
            case STANDUP -> {
                if (speed < STANDUP_HIT || lit[5 + wl.id()] > 0) return;
                lit[5 + wl.id()] = COOL;
                if (!live) return;
                standups |= 1 << wl.id();
                score(EV_STANDUP + wl.id(), STANDUP, BONUS_TARGET);
                if (standups == 3) {
                    standups = 0;
                    score(EV_STANDUPS, STANDUPS_DONE, BONUS_BANK);
                }
            }
            default -> { }
        }
    }

    /** Ball {@code b} against flipper {@code f}: pushed out of it, bounced off its rubber as the flipper swings. */
    private void flipper(int f, Ball b) {
        double k = side(f), pu = k * FLIPPER_U, pw = FLIPPER_W;
        // its frame: d along it from the pivot to the tip, p across it (up from it)
        double ca = StrictMath.cos(angle[f]), sa = StrictMath.sin(angle[f]);
        double du = k * ca, dw = sa, pU = -dw * k, pW = du * k;
        double xu = b.u - pu, xw = b.w - pw;
        double lx = xu * du + xw * dw, ly = xu * pU + xw * pW;
        if (lx < -FLIPPER_R0 - BALL || lx > FLIPPER_L + FLIPPER_R1 + BALL || Math.abs(ly) > FLIPPER_R0 + BALL) return;
        double sinP = (FLIPPER_R0 - FLIPPER_R1) / FLIPPER_L, cosP = Math.sqrt(1 - sinP * sinP);
        double ay = Math.abs(ly), sy = ly < 0 ? -1 : 1;
        double along = lx * cosP - ay * sinP;
        double dist, nx, ny;
        if (along < 0) {
            double d = Math.sqrt(lx * lx + ly * ly);
            if (d < 1e-9) return;
            dist = d - FLIPPER_R0;
            nx = lx / d;
            ny = ly / d;
        } else if (along > FLIPPER_L * cosP) {
            double ex = lx - FLIPPER_L, d = Math.sqrt(ex * ex + ly * ly);
            if (d < 1e-9) return;
            dist = d - FLIPPER_R1;
            nx = ex / d;
            ny = ly / d;
        } else {
            dist = lx * sinP + ay * cosP - FLIPPER_R0;
            nx = sinP;
            ny = sy * cosP;
        }
        if (dist >= BALL) return;
        double nu = nx * du + ny * pU, nw = nx * dw + ny * pW;
        b.u += nu * (BALL - dist);
        b.w += nw * (BALL - dist);
        // the rubber's speed where the ball meets it (the flipper turning about its pivot)
        double cu = b.u - nu * BALL - pu, cw = b.w - nw * BALL - pw;
        double om = spin[f] * k;
        double su = -om * cw, sw = om * cu;
        bounce(b, nu, nw, su, sw, FLIPPER);
    }

    /** The switches ball {@code b} rolled over between (u0, w0) and where it is now: the lanes, and its launch. */
    private void switches(Ball b, double u0, double w0) {
        for (Switch sw : Playfield.switches()) {
            if ((w0 < sw.w()) == (b.w < sw.w())) continue;
            double t = (sw.w() - w0) / (b.w - w0), u = u0 + (b.u - u0) * t;
            if (u < sw.u0() || u > sw.u1()) continue;
            lane(sw.event());
        }
        // out of the shooter lane, over the gate: launched
        if (u0 > LANE_WALL_U && w0 < GATE_W1 + BALL && b.w >= GATE_W1 + BALL && b.vw > 0) launched();
    }

    /** A lane rolled through (its switch's event). */
    private void lane(int ev) {
        if (phase != Phase.PLAY || tilted) {
            return;
        }
        if (ev >= EV_LANE && ev < EV_LANE + 3) {
            int i = ev - EV_LANE;
            if (skill == i && launched && events == skillAt) {
                score(EV_SKILL, SKILL, 0);
            }
            skill = -1;
            lanes |= 1 << i;
            score(ev, LANE, BONUS_LANE);
            if (lanes == 7) {
                lanes = 0;
                if (mult < 5) mult++;
                score(EV_MULTIPLIER, LANES_DONE, 0);
            }
        } else if (ev == EV_INLANE || ev == EV_INLANE + 1) {
            score(ev, INLANE, BONUS_SWITCH * 5);
        } else {
            score(ev, OUTLANE, BONUS_LANE);
        }
    }

    /** The events count when the ball was launched: the skill shot is the next thing it does. */
    private int skillAt = -1;

    private void launched() {
        if (phase != Phase.PLAY) return;
        if (!launched) {
            launched = true;
            if (save == 0 && !multiball) save = SAVE_SECONDS * Move.TICK_RATE;
        }
        event(EV_LAUNCH);
        skillAt = events;
    }

    /** All three drop targets down: the bank's award, and the lock, multiball or the extra ball lit. */
    private void bank() {
        banks = (banks + 1) % 255;
        bankUp = BANK_RESET;
        score(EV_BANK, BANK, BONUS_BANK);
        if (locked && !multiball) {
            startMultiball();
        } else if (!lockLit && !locked && !multiball) {
            lockLit = true;
            event(EV_LOCK_LIT);
        }
        if (banks % 3 == 0 && !extraLit) {
            extraLit = true;
            event(EV_EXTRA_LIT);
        }
    }

    /** The locked ball kicked out of the saucer: two balls in play, the jackpot lit. */
    private void startMultiball() {
        multiball = true;
        locked = false;
        lockLit = false;
        saucer = 20;
        save = MULTIBALL_SAVE * Move.TICK_RATE;
        event(EV_MULTIBALL);
    }

    /** Ball {@code i} drops into the saucer if it comes slowly enough near its middle (and the saucer is empty). */
    private void saucer(int i, Ball b) {
        double du = b.u - SAUCER_U, dw = b.w - SAUCER_W;
        if (du * du + dw * dw > SAUCER_CATCH * SAUCER_CATCH) return;
        if (b.vu * b.vu + b.vw * b.vw > SAUCER_SPEED * SAUCER_SPEED) return;
        for (Ball o : balls) if (o.state == HELD) return;
        b.state = HELD;
        b.u = SAUCER_U;
        b.w = SAUCER_W;
        b.vu = b.vw = 0;
        if (phase != Phase.PLAY || tilted) {
            saucer = SAUCER_HOLD;
            return;
        }
        score(EV_SAUCER, SAUCER, BONUS_SAUCER);
        if (multiball) {
            score(EV_JACKPOT, jackpot, 0);
            jackpot = Math.min(MOST_JACKPOT, jackpot + JACKPOT_UP);
            saucer = JACKPOT_HOLD;
        } else if (lockLit && free() == 0) {
            // locked: it stays, and a new ball is served
            lockLit = false;
            locked = true;
            saucer = 0;
            score(EV_LOCKED, LOCK, 0);
            serve();
        } else {
            saucer = SAUCER_HOLD;
        }
        if (extraLit) {
            extraLit = false;
            extra = Math.min(3, extra + 1);
            score(EV_EXTRA, EXTRA, 0);
        }
    }

    /** How many balls are free on the playfield. */
    private int free() {
        int n = 0;
        for (Ball b : balls) if (b.state == FIELD) n++;
        return n;
    }

    /** Ball {@code i} down the drain. */
    private void drain(int i) {
        Ball b = balls[i];
        b.state = 0;
        event(EV_DRAIN);
        if (phase != Phase.PLAY) return;
        if (free() > 0) {
            // (one of two in multiball: multiball over unless it is saved)
            if (multiball && save > 0 && !tilted) {
                event(EV_SAVED);
                serve();
                return;
            }
            if (multiball && free() == 1 && heldBall() < 0) {
                multiball = false;
                event(EV_BALL_OVER);
            }
            return;
        }
        if (save > 0 && !tilted) {
            event(EV_SAVED);
            serve();
            return;
        }
        if (multiball) multiball = false;
        if (heldBall() >= 0) {
            // the one in play gone with a ball locked: the locked one is kicked out to play on
            if (locked) {
                locked = false;
                lockLit = true;
            }
            saucer = 20;
            return;
        }
        ballOver();
    }

    /** Whether a ball is over the drop targets' bank (where they would come up into it). */
    private boolean overBank() {
        for (Ball b : balls) {
            if (b.state == FIELD && b.u < TARGET_U + BALL + 0.003 && b.w > TARGETS[0][0] - BALL
                    && b.w < TARGETS[2][1] + BALL) {
                return true;
            }
        }
        return false;
    }

    /** The ball in the saucer (-1: none). */
    private int heldBall() {
        for (int i = 0; i < balls.length; i++) if (balls[i].state == HELD) return i;
        return -1;
    }

    /** A new ball onto the plunger, in the shooter lane. */
    private void serve() {
        for (Ball b : balls) {
            if (b.state != 0) continue;
            b.state = FIELD;
            b.u = SHOOTER_U;
            b.w = tipW(pull) + BALL;
            b.vu = b.vw = 0;
            break;
        }
        launched = false;
        waited = 0;
        if (skill < 0 && !multiball) skill = Math.floorMod((games & 0xFF) * 7 + ball * 5 + score / 100, 3);
        event(EV_SERVE);
    }

    /** The last ball in play gone: the bonus counted (none when tilted), then the next ball, or the game over. */
    private void ballOver() {
        phase = Phase.BONUS;
        ticks = 0;
        held[0] = held[1] = false;
        counting = tilted ? 0 : bonus * mult;
        event(EV_BALL_OVER);
    }

    private void nextBall() {
        bonus = 0;
        mult = 1;
        tilted = false;
        warnings = 0;
        save = 0;
        skill = -1;
        if (extra > 0) {
            extra--;
            event(EV_SHOOT_AGAIN);
        } else if (ball >= BALLS) {
            over();
            return;
        } else {
            ball++;
        }
        phase = Phase.PLAY;
        ticks = 0;
        serve();
    }

    /** The game over: its score to be paid. */
    private void over() {
        phase = Phase.OVER;
        ticks = 0;
        held[0] = held[1] = false;
        pull = 0;
        lastScore = score;
        lastPlayer = player;
        multiball = false;
        locked = false;
        tilted = false;
        overs.add(new Over(player, score));
        event(EV_OVER);
    }

    /** The rules a tick at a time: timers, the saucer's kick, the drop targets coming back, the bonus counted. */
    private void rules() {
        switch (phase) {
            case PLAY -> {
                if (launched && save > 0 && free() > 0) save--;
                if (bankUp > 0 && --bankUp == 0) {
                    // (the drop targets come back up once no ball is over them)
                    if (overBank()) bankUp = 1;
                    else targets = 0;
                }
                int h = heldBall();
                if (h >= 0 && !locked && saucer > 0 && --saucer == 0) {
                    Ball b = balls[h];
                    b.state = FIELD;
                    b.u = SAUCER_U + KICK_U * (BALL + 0.004);
                    b.w = SAUCER_W + KICK_W * (BALL + 0.004);
                    b.vu = KICK_U * KICK_SPEED;
                    b.vw = KICK_W * KICK_SPEED;
                    event(EV_KICK);
                }
                if (tilted && free() == 0 && heldBall() < 0) ballOver();
            }
            case BONUS -> {
                int step = Math.max(1_000, (bonus * mult) / 40);
                if (counting > 0) {
                    int add = Math.min(counting, step);
                    counting -= add;
                    score += add;
                }
                if (counting == 0 && ticks > BONUS_TICKS) nextBall();
            }
            case OVER -> {
                if (ticks > OVER_TICKS) {
                    phase = Phase.IDLE;
                    ticks = 0;
                    if (!here) player = 0;
                }
            }
            default -> { }
        }
    }

    /** Points (and bonus) for something hit, and it noted. */
    private void score(int ev, int points, int toBonus) {
        score = (int) Math.min(Integer.MAX_VALUE, (long) score + points);
        bonus = Math.min(9_999_900, bonus + toBonus);
        event(ev);
    }

    private void event(int ev) {
        events++;
        ring[events & 7] = ev;
    }

    // ------------------------------------------------------------------ what the snapshots carry

    /** Every number rounded to what a snapshot carries (so a player's game, starting from one, has the host's). */
    public void quantize() {
        for (Ball b : balls) {
            if (b.state == 0) {
                b.u = b.w = b.vu = b.vw = 0;
                continue;
            }
            b.u = pos(posUnits(b.u));
            b.w = pos(posUnits(b.w));
            b.vu = speed(speedUnits(b.vu));
            b.vw = speed(speedUnits(b.vw));
        }
        for (int f = 0; f < 2; f++) {
            angle[f] = ang(angUnits(angle[f]));
            spin[f] = spinOf(spinUnits(spin[f]));
        }
    }

    static int posUnits(double m) {
        return (int) Math.max(-32_000, Math.min(32_000, Math.round(m * 20_000)));
    }

    static double pos(int u) {
        return u / 20_000.0;
    }

    static int speedUnits(double v) {
        return (int) Math.max(-32_000, Math.min(32_000, Math.round(v * 2_000)));
    }

    static double speed(int u) {
        return u / 2_000.0;
    }

    static int angUnits(double a) {
        return (int) Math.max(-32_000, Math.min(32_000, Math.round(a * 8_192)));
    }

    static double ang(int u) {
        return u / 8_192.0;
    }

    static int spinUnits(double s) {
        return (int) Math.max(-32_000, Math.min(32_000, Math.round(s * 256)));
    }

    static double spinOf(int u) {
        return u / 256.0;
    }

    /** As a snapshot carries it. */
    public void write(Wire.Writer w) {
        w.u8(phase.ordinal() | (here ? 4 : 0) | (tilted ? 8 : 0) | (multiball ? 16 : 0) | (locked ? 32 : 0)
                | (launched ? 64 : 0) | (lockLit ? 128 : 0));
        w.u8(player).u8(games & 0xFF).i16(Math.min(ticks, 32_000));
        w.i32(score).i32(lastScore).u8(lastPlayer);
        if (phase == Phase.IDLE) {
            w.i16(events & 0xFFFF);
            return;
        }
        w.i32(bonus).i32(counting);
        w.u8(ball | mult << 2 | warnings << 5 | (extraLit ? 128 : 0));
        w.u8(lanes | targets << 3 | standups << 6);
        w.u8((skill + 1) | Math.min(extra, 3) << 2 | (held[0] ? 16 : 0) | (held[1] ? 32 : 0));
        w.u8(banks).u8(jackpot / 10_000);
        w.i16(save).u8(saucer).u8(bankUp).u8(shake).u8(pull | nudged << 5).i16(waited);
        for (int x : lit) w.u8(x);
        for (int f = 0; f < 2; f++) w.i16(angUnits(angle[f])).i16(spinUnits(spin[f]));
        // (a launch long ago is as good as none: no skill shot is waiting on it either way)
        w.i16(events & 0xFFFF).u8(skillAt < 0 || events - skillAt >= 0xFF ? 0xFF : events - skillAt);
        for (int k = 0; k < 4; k++) w.u8(ring[(events - k) & 7]);
        int n = 0;
        for (Ball b : balls) if (b.state != 0) n++;
        w.u8(n);
        for (int i = 0; i < balls.length; i++) {
            Ball b = balls[i];
            if (b.state == 0) continue;
            w.u8(i | b.state << 2);
            w.i16(posUnits(b.u)).i16(posUnits(b.w)).i16(speedUnits(b.vu)).i16(speedUnits(b.vw));
        }
    }

    /** A table as a snapshot carried it. */
    public static Pinball read(Wire.Reader r) {
        Pinball p = new Pinball();
        int f = r.u8();
        if ((f & 3) >= Phase.values().length) throw new Wire.Malformed("no such pinball phase");
        p.phase = Phase.values()[f & 3];
        p.here = (f & 4) != 0;
        p.tilted = (f & 8) != 0;
        p.multiball = (f & 16) != 0;
        p.locked = (f & 32) != 0;
        p.launched = (f & 64) != 0;
        p.lockLit = (f & 128) != 0;
        p.player = r.u8();
        p.games = r.u8();
        p.ticks = r.i16();
        p.score = r.i32();
        p.lastScore = r.i32();
        p.lastPlayer = r.u8();
        if (p.ticks < 0 || p.score < 0 || p.lastScore < 0) throw new Wire.Malformed("not a pinball");
        if (p.phase == Phase.IDLE) {
            p.events = r.u16();
            return p;
        }
        p.bonus = r.i32();
        p.counting = r.i32();
        int a = r.u8();
        p.ball = a & 3;
        p.mult = a >> 2 & 7;
        p.warnings = a >> 5 & 3;
        p.extraLit = (a & 128) != 0;
        int b = r.u8();
        p.lanes = b & 7;
        p.targets = b >> 3 & 7;
        p.standups = b >> 6 & 3;
        int c = r.u8();
        p.skill = (c & 3) - 1;
        p.extra = c >> 2 & 3;
        p.held[0] = (c & 16) != 0;
        p.held[1] = (c & 32) != 0;
        p.banks = r.u8();
        p.jackpot = r.u8() * 10_000;
        p.save = r.i16();
        p.saucer = r.u8();
        p.bankUp = r.u8();
        p.shake = r.u8();
        int pn = r.u8();
        p.pull = pn & 31;
        p.nudged = pn >> 5 & 7;
        p.waited = r.i16();
        for (int i = 0; i < p.lit.length; i++) p.lit[i] = r.u8();
        for (int k = 0; k < 2; k++) {
            p.angle[k] = ang(r.i16());
            p.spin[k] = spinOf(r.i16());
        }
        p.events = r.u16();
        int since = r.u8();
        p.skillAt = since == 0xFF ? -1 : p.events - since;
        for (int k = 0; k < 4; k++) p.ring[(p.events - k) & 7] = r.u8();
        int n = r.u8();
        if (n > MOST_BALLS || p.mult < 1 || p.mult > 5 || p.pull > PULL_MOST || p.bonus < 0 || p.counting < 0
                || p.save < 0 || p.waited < 0) {
            throw new Wire.Malformed("not a pinball");
        }
        for (int k = 0; k < n; k++) {
            int s = r.u8(), i = s & 3, st = s >> 2;
            if (i >= MOST_BALLS || st < FIELD || st > HELD) throw new Wire.Malformed("no such ball");
            Ball bl = p.balls[i];
            bl.state = st;
            bl.u = pos(r.i16());
            bl.w = pos(r.i16());
            bl.vu = speed(r.i16());
            bl.vw = speed(r.i16());
        }
        return p;
    }

    /** Everything as {@code o} has it (the host's game as the snapshot said). */
    public Pinball copyFrom(Pinball o) {
        phase = o.phase;
        ticks = o.ticks;
        for (int i = 0; i < balls.length; i++) balls[i].copyFrom(o.balls[i]);
        for (int f = 0; f < 2; f++) {
            angle[f] = o.angle[f];
            spin[f] = o.spin[f];
            held[f] = o.held[f];
        }
        pull = o.pull;
        waited = o.waited;
        nudged = o.nudged;
        player = o.player;
        here = o.here;
        games = o.games;
        score = o.score;
        bonus = o.bonus;
        mult = o.mult;
        ball = o.ball;
        extra = o.extra;
        lanes = o.lanes;
        targets = o.targets;
        standups = o.standups;
        skill = o.skill;
        banks = o.banks;
        lockLit = o.lockLit;
        locked = o.locked;
        multiball = o.multiball;
        extraLit = o.extraLit;
        launched = o.launched;
        tilted = o.tilted;
        jackpot = o.jackpot;
        save = o.save;
        saucer = o.saucer;
        bankUp = o.bankUp;
        shake = o.shake;
        warnings = o.warnings;
        counting = o.counting;
        System.arraycopy(o.lit, 0, lit, 0, lit.length);
        events = o.events;
        System.arraycopy(o.ring, 0, ring, 0, ring.length);
        skillAt = o.skillAt;
        lastScore = o.lastScore;
        lastPlayer = o.lastPlayer;
        return this;
    }

    /** The table moved on a tick as a player's own game plays it again (their input, as the host will play it). */
    public void replay(int buttons, double stickX, double stickZ) {
        step(buttons, stickX, stickZ);
    }

    // ------------------------------------------------------------------ how it stands

    public Phase phase() {
        return phase;
    }

    /** Ticks into the phase. */
    public int ticks() {
        return ticks;
    }

    public int score() {
        return score;
    }

    public int bonus() {
        return bonus;
    }

    /** The bonus multiplier (1 to 5). */
    public int multiplier() {
        return mult;
    }

    /** The ball being played (1 to {@link #BALLS}); shoot agains to come. */
    public int ball() {
        return ball;
    }

    public int extraBalls() {
        return extra;
    }

    public int games() {
        return games;
    }

    /** Bits: the top lanes lit; the drop targets down; the standups lit. */
    public int lanes() {
        return lanes;
    }

    public int targets() {
        return targets;
    }

    public int standups() {
        return standups;
    }

    /** The skill shot's lane, lit while the ball waits to be launched (-1: none). */
    public int skillLane() {
        return launched ? -1 : skill;
    }

    public boolean lockLit() {
        return lockLit;
    }

    public boolean locked() {
        return locked;
    }

    public boolean multiball() {
        return multiball;
    }

    public boolean extraLit() {
        return extraLit;
    }

    public boolean tilted() {
        return tilted;
    }

    public int warnings() {
        return warnings;
    }

    /** The jackpot (what the saucer is worth in multiball). */
    public int jackpot() {
        return jackpot;
    }

    /** Seconds of ball save left (0: none). */
    public double saveLeft() {
        return save * Move.TICK;
    }

    /** The bonus still being counted onto the score at the end of a ball. */
    public int counting() {
        return counting;
    }

    /** The last game's score here, and who played it. */
    public int lastScore() {
        return lastScore;
    }

    public int lastPlayer() {
        return lastPlayer;
    }

    /** Ball {@code i} (0, 1): whether it is on the table, and where. */
    public boolean ballOn(int i) {
        return balls[i].state != 0;
    }

    public boolean ballHeld(int i) {
        return balls[i].state == HELD;
    }

    public double ballU(int i) {
        return balls[i].u;
    }

    public double ballW(int i) {
        return balls[i].w;
    }

    public double ballSpeedU(int i) {
        return balls[i].vu;
    }

    public double ballSpeedW(int i) {
        return balls[i].vw;
    }

    /** Flipper {@code f}'s angle up from straight across (the left one's way: the right one's is its mirror), and how fast it turns. */
    public double flipperAngle(int f) {
        return angle[f];
    }

    public double flipperSpin(int f) {
        return spin[f];
    }

    public boolean flipperHeld(int f) {
        return held[f];
    }

    /** How far back the plunger is pulled (0..1). */
    public double pulled() {
        return (double) pull / PULL_MOST;
    }

    /** How long each element is lit still after it was hit (ticks): slings 0-1, bumpers 2-4, standups 5-6. */
    public int lit(int i) {
        return lit[i];
    }

    /** How many things have happened on it, and the {@code k}-th last of them ({@code k} 0..3). */
    public int events() {
        return events;
    }

    public int lastEvent(int k) {
        return ring[(events - k) & 7];
    }

    /** Whether a ball sits on the plunger, waiting to be launched. */
    public boolean waiting() {
        return phase == Phase.PLAY && onPlunger() >= 0 && !launched;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "pinball %s ball %d score %,d x%d balls %s %s", phase, ball, score,
                mult, ball(0), ball(1));
    }

    private String ball(int i) {
        Ball b = balls[i];
        return b.state == 0 ? "-" : String.format(java.util.Locale.ROOT, "(%.3f,%.3f v %.2f,%.2f%s)", b.u, b.w, b.vu,
                b.vw, b.state == HELD ? " held" : "");
    }
}
