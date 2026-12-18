package com.larsons.game.crane;

import com.larsons.game.lobby.Move;
import com.larsons.game.net.Wire;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The claw machine as the host runs it: the claw on its gantry, the plush in the pit, the prize chute - and a
 * play's rules.
 *
 * <p><b>Where things are.</b> Everything is in the machine's own measure, in metres from the middle of the
 * pit's floor: {@code u} across it to the right of the player at the controls, {@code w} away from them into
 * the machine, {@code y} up. The pit is {@code 2 PIT_U} wide and {@code 2 PIT_W} deep inside the glass; in its
 * front left corner (the player's left, nearest them) is the prize chute, a square hole {@link #CHUTE} on a side
 * with a clear fence round its two inner sides ({@link #FENCE_H} tall), so nothing rolls in by itself. The
 * claw hangs from a carriage on a bridge across the machine's top, and rests over the chute.
 *
 * <p><b>A play.</b> A play costs {@link #PRICE} tokens (the host takes them: {@link #play}). The player then has
 * {@link #AIM_TICKS} ({@value #AIM_SECONDS} seconds) to move the claw with the joystick - the stick's push is how
 * fast it goes each way, up to {@link #MOVE} - and drops it ({@link #DROP_BUTTON} in their input), or it drops by
 * itself when the time is up. The claw opens, goes down until it meets the pile (or the floor) and presses a
 * little into it, closes, goes up, carries whatever it holds back over the chute and opens there: what falls down
 * the chute is won, and comes out of the prize door at the machine's foot. What the claw closes round is decided
 * by where it came down ({@link #candidate}): the plush whose middle the fingers close in under, nearest the
 * claw's middle. Whether it gets hold of it, and keeps hold of it all the way, is the host's roll ({@link
 * #grab}): the better the claw was centred on it and the deeper the fingers came round it, the likelier - and a
 * big, heavy plush, or one with others lying on it, slips out more often. A plush that slips falls back into
 * the pit, wherever it is: now and then over the chute, and in.
 *
 * <p><b>One tick at a time.</b> The claw moves on one tick ({@link Move#TICK}) for each input of the player at
 * the controls ({@link #operate}: as the player's own movement is played, so their game plays the same inputs
 * on the host's newest word and gets the very same claw - prediction: {@code mp/CraneView}), and by itself
 * with nobody at the controls ({@link #tick}). Nothing in the claw's moves is random and nothing reads a clock,
 * and {@link #quantize} rounds it to what a snapshot carries. The plush fall, roll and settle on the host alone,
 * every tick (balls as big as each plush, soft, barely bouncing), and every game draws them where the snapshots
 * say.
 */
public final class Crane {

    // ------------------------------------------------------------------ the machine (3D-Modeling's claw_machine.py)

    /** Half the pit's width (u) and depth (w) inside the glass, metres. */
    public static final double PIT_U = 0.55, PIT_W = 0.45;
    /** The prize chute's opening: a square this wide in the pit's front left corner. */
    public static final double CHUTE = 0.25;
    /** Where the fence round the chute stands (its inside faces: u and w), how tall and how thick it is. */
    public static final double CHUTE_U = -PIT_U + CHUTE, CHUTE_W = -PIT_W + CHUTE, FENCE_H = 0.15, FENCE_T = 0.012;
    /** Where the claw rests between plays: over the middle of the chute. */
    public static final double HOME_U = -PIT_U + CHUTE / 2, HOME_W = -PIT_W + CHUTE / 2;
    /** The hub's foot at the top of the claw's travel, over the pit's floor. */
    public static final double TOP = 0.84;
    /** How far from the pit's middle the claw goes each way (its fingers clear of the glass). */
    public static final double REACH_U = PIT_U - 0.08, REACH_W = PIT_W - 0.08;
    /** Where a plush won comes to lie in the prize door, under the chute behind the machine's front: its middle's
     * u and w, and the door's floor (a plush lies on it, its middle its radius higher). */
    public static final double DOOR_U = HOME_U, DOOR_W = -0.36, DOOR_FLOOR = -0.70;

    // ------------------------------------------------------------------ the claw

    /** The hub's radius; where each finger hangs from (out from the middle, at the hub's foot) and how long it is. */
    public static final double HUB_R = 0.04, PIVOT_R = 0.03, FINGER = 0.14;
    /** The fingers' angle out from straight down, closed (tips in) and open, radians. */
    public static final double CLOSED = Math.toRadians(-7), OPEN = Math.toRadians(40);
    /** The three fingers' places round the hub (radians from +u toward +w): one at the back, two at the front. */
    public static final double[] FINGERS = {Math.PI / 2, Math.PI / 2 + 2 * Math.PI / 3, Math.PI / 2 + 4 * Math.PI / 3};
    /** How far the claw presses into the pile once it meets it, and how far a fingertip sinks into a soft plush. */
    public static final double SINK = 0.03, SOFT = 0.03;

    // ------------------------------------------------------------------ the pace (metres a second, seconds)

    /** The joystick's fastest, and how quickly the carriage gets up to speed or stops. */
    public static final double MOVE = 0.32, ACCEL = 2.6;
    public static final double DROP = 0.55, LIFT = 0.4, CARRY = 0.26;
    public static final double OPEN_TIME = 0.35, GRAB_TIME = 0.75, RELEASE_TIME = 1.1, CLOSE_TIME = 0.45;
    public static final int AIM_SECONDS = 20;
    public static final int AIM_TICKS = AIM_SECONDS * Move.TICK_RATE;
    /** In the player's input: the drop button (held a moment: {@code lobby/PlayerInput}'s buttons). */
    public static final int DROP_BUTTON = 64;
    /** Ticks into a play before the drop button counts (the press that paid for it is not a drop). */
    public static final int DROP_AFTER = 8;

    // ------------------------------------------------------------------ the rules

    /** Tokens a play. */
    public static final int PRICE = 5;
    /** How many plush the machine keeps in its pit, and its places for them (some on the way out). */
    public static final int STOCK = 30, SLOTS = 32;
    /** Seconds a plush won waits in the prize door. */
    public static final double DOOR_SECONDS = 6;

    /** The plush's fall: gravity; what is left of a bounce and of a slide at each touch; when it is still. */
    static final double G = 9.81, BOUNCE = 0.12, SLIDE = 0.82, STILL = 0.04;
    static final int STILL_TICKS = 14, SUBSTEPS = 3;
    /** The longest a plush is let jiggle in the pile without quite stopping before it is let lie where it is (ticks). */
    static final int FALL_MOST = 6 * Move.TICK_RATE;
    private static final double H = Move.TICK;

    /** Between plays; moving the claw; opening it at the top; going down; closing; going up; carrying it home; letting go; closing again. */
    public enum Phase { IDLE, AIM, OPEN, DROP, GRAB, LIFT, CARRY, RELEASE, CLOSE }

    // the claw (deterministic: what a player's game plays again from a snapshot)
    Phase phase = Phase.IDLE;
    /** Ticks into the phase, and ticks left to aim. */
    int ticks, timer;
    double cu = HOME_U, cw = HOME_W, cy = TOP, vu, vw;
    /** How open the fingers are (0 closed, 1 open), the most they close to (on what they close round), where the claw stops going down. */
    double open, grip, foot;
    /** The plush the fingers close round (its place; -1: none). */
    int aimAt = -1;
    /** The way back to the chute: how long it is (up, then across), for where along it something slips. */
    double way;

    // the play and the plush (the host's)
    /** Who plays (0: nobody); whether they are at the controls (or left mid-play: the play goes on by itself). */
    int player;
    boolean here;
    final Plush[] slots = new Plush[SLOTS];
    /** The plush in the claw (-1: none), and how far along the way back it slips out (past 1: it never does). */
    int held = -1;
    double slipAt = 2;
    /** Counters (wrapping): plays begun, plush won, slipped from the claw, closed on nothing (or straight out). */
    int plays, wins, slips, misses;
    /** The last plush won (-1: none yet) and who won it. */
    int lastKind = -1, lastWinner;
    /** Who played last, and how long ago (ticks): a plush rolling down the chute just after is still theirs. */
    int lastPlayer, sinceLast;
    /** {@link #wins} as the play on began. */
    private int winsBefore;
    /** How long after a play a plush that goes down the chute is still its player's (ticks). */
    static final int LATE = 10 * Move.TICK_RATE;
    /** The claw moved on by its player this tick; ticks since it was. */
    private boolean operated;
    private int quiet;
    /** Ticks since anything moved in the pit (a play on, a plush falling or in the door): a snapshot then leaves the plush out. */
    private int calm;
    /** As a snapshot carried it: whether its plush were left out (they lie as the one before had them). */
    private boolean kept;
    private final List<Won> won = new ArrayList<>();

    /** A plush gone down the chute: who won it (0: nobody's play) and what. */
    public record Won(int player, Plush.Kind kind) {}

    public Crane() {
        foot = TOP;
    }

    /** A machine stocked with {@link #STOCK} plush, settled into a pile (the golden bear among them). */
    public static Crane stocked(RandomGenerator random) {
        Crane c = new Crane();
        c.stock(random);
        return c;
    }

    // ------------------------------------------------------------------ what the host does

    /** {@code player} steps up to the controls (or back from them: 0). False when someone else's play is on. */
    public boolean stand(int player) {
        if (player == 0) {
            here = false;
            if (phase == Phase.IDLE) this.player = 0;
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

    /** Whether its player is at the controls. */
    public boolean here() {
        return here && player != 0;
    }

    /** Whether a play is on (the claw out on its way). */
    public boolean busy() {
        return phase != Phase.IDLE;
    }

    /**
     * {@code player}, at the controls, has paid for a play (the host took the tokens): the time starts and the
     * joystick moves the claw. False when it cannot start (not theirs, or a play is on).
     */
    public boolean play(int player) {
        if (player == 0 || player != this.player || !here || phase != Phase.IDLE) return false;
        phase = Phase.AIM;
        ticks = 0;
        timer = AIM_TICKS;
        cu = HOME_U;
        cw = HOME_W;
        cy = TOP;
        vu = vw = 0;
        open = 0;
        aimAt = -1;
        plays++;
        winsBefore = wins;
        lastPlayer = player;
        quantize();
        return true;
    }

    /** One of the player's inputs: the claw moves on a tick by it (the stick's push and the drop button). */
    public void operate(int player, double stickU, double stickW, boolean drop, RandomGenerator random) {
        if (player == 0 || player != this.player || !here) return;
        step(stickU, stickW, drop, random);
        operated = true;
    }

    /**
     * A tick of the host's: the claw moved on by itself when nobody moves it (nobody at the controls, or their
     * inputs have stopped coming), the plush fallen, rolled and settled, the chute and the door seen to.
     */
    public void tick(RandomGenerator random) {
        if (operated) quiet = 0;
        else quiet++;
        // (its player gone from the controls mid-aim: it drops where it is)
        if (!operated && (!here || quiet > 12)) step(0, 0, !here && phase == Phase.AIM, random);
        operated = false;
        if (phase == Phase.IDLE && player != 0 && !here) player = 0;
        if (phase == Phase.IDLE) sinceLast++;
        plush(random);
        calm = lively() ? 0 : Math.min(calm + 1, 1_000);
    }

    /** Whether anything moves in the machine: a play on, a plush in the claw, falling, going down the chute or in the door. */
    public boolean lively() {
        if (phase != Phase.IDLE) return true;
        for (Plush p : slots) {
            if (p != null && p.state != Plush.State.REST && p.state != Plush.State.GONE) return true;
        }
        return false;
    }

    /**
     * Whether snapshot number {@code n} carries the plush: while anything moves and for half a second after, and
     * every half a second when all lies still (for whoever has come in since, or missed one).
     */
    public boolean plushNews(int n) {
        return calm < 30 || n % 15 == 0;
    }

    /**
     * Whether a plush that went down the chute now would be {@code player}'s: their play on, or just over with a
     * plush still on the move (the host keeps a player who has left the lobby till then, to pay them).
     */
    public boolean owes(int player) {
        if (player == 0) return false;
        if (phase != Phase.IDLE) return this.player == player;
        return lastPlayer == player && sinceLast < LATE && lively();
    }

    /**
     * Whether the play on has won nothing yet and its claw is still to let go over the chute: one the host closes
     * on now has its tokens given back.
     */
    public boolean unfinished() {
        return phase != Phase.IDLE && phase.ordinal() < Phase.RELEASE.ordinal() && wins == winsBefore;
    }

    /** The plush won since last asked (each once). */
    public List<Won> takeWon() {
        if (won.isEmpty()) return List.of();
        List<Won> out = new ArrayList<>(won);
        won.clear();
        return out;
    }

    // ------------------------------------------------------------------ the claw, a tick at a time

    /**
     * The claw moved on one tick: steered ({@code stickU}, {@code stickW}: -1..1) and dropped while aiming, and
     * through its moves after. {@code random} is the host's, for its roll when the claw has closed (null: a
     * player's own game playing the host's word again, which leaves what the claw holds to the host).
     */
    void step(double stickU, double stickW, boolean drop, RandomGenerator random) {
        if (ticks < 30_000) ticks++;
        switch (phase) {
            case IDLE -> {
                cu = HOME_U;
                cw = HOME_W;
                cy = TOP;
                open = Math.max(0, open - H / CLOSE_TIME);
            }
            case AIM -> {
                timer--;
                if (drop && ticks > DROP_AFTER || timer <= 0) {
                    // (the carriage stops where it is)
                    timer = Math.max(0, timer);
                    vu = vw = 0;
                    next(Phase.OPEN);
                } else {
                    vu = toward(vu, clamp(stickU, -1, 1) * MOVE, ACCEL * H);
                    vw = toward(vw, clamp(stickW, -1, 1) * MOVE, ACCEL * H);
                    cu += vu * H;
                    cw += vw * H;
                    if (cu < -REACH_U || cu > REACH_U) {
                        cu = clamp(cu, -REACH_U, REACH_U);
                        vu = 0;
                    }
                    if (cw < -REACH_W || cw > REACH_W) {
                        cw = clamp(cw, -REACH_W, REACH_W);
                        vw = 0;
                    }
                }
            }
            case OPEN -> {
                open = Math.min(1, open + H / OPEN_TIME);
                if (open >= 1) {
                    foot = footAt(cu, cw);
                    next(Phase.DROP);
                }
            }
            case DROP -> {
                cy -= DROP * H;
                if (cy <= foot) {
                    cy = foot;
                    aimAt = candidate(cu, cw, cy);
                    grip = aimAt < 0 ? 0 : gripFor(slots[aimAt].kind.radius);
                    next(Phase.GRAB);
                }
            }
            case GRAB -> {
                open = Math.max(grip, 1 - ticks * H / GRAB_TIME);
                if (ticks * H >= GRAB_TIME) {
                    open = grip;
                    way = (TOP - cy) + Math.max(Math.abs(cu - HOME_U), Math.abs(cw - HOME_W));
                    next(Phase.LIFT);
                    if (random != null) grab(random);
                }
            }
            case LIFT -> {
                cy += LIFT * H;
                if (cy >= TOP) {
                    cy = TOP;
                    next(Phase.CARRY);
                }
            }
            case CARRY -> {
                double du = HOME_U - cu, dw = HOME_W - cw, s = CARRY * H;
                vu = Math.abs(du) <= s ? du / H : Math.signum(du) * CARRY;
                vw = Math.abs(dw) <= s ? dw / H : Math.signum(dw) * CARRY;
                cu += vu * H;
                cw += vw * H;
                if (Math.abs(du) <= s && Math.abs(dw) <= s) {
                    cu = HOME_U;
                    cw = HOME_W;
                    vu = vw = 0;
                    next(Phase.RELEASE);
                }
            }
            case RELEASE -> {
                open = Math.min(1, grip + (1 - grip) * Math.min(1, ticks * H / 0.4));
                if (ticks * H >= RELEASE_TIME) next(Phase.CLOSE);
            }
            case CLOSE -> {
                open = Math.max(0, 1 - ticks * H / CLOSE_TIME);
                if (open <= 0) {
                    aimAt = -1;
                    grip = 0;
                    next(Phase.IDLE);
                    sinceLast = 0;
                    if (random != null) topUp(random);
                }
            }
        }
        quantize();
    }

    private void next(Phase p) {
        phase = p;
        ticks = 0;
    }

    /** How far along the way back to the chute the claw is (0: it has just closed; 1: over the chute). */
    double along() {
        if (way <= 0) return 1;
        return switch (phase) {
            case LIFT -> clamp((cy - (TOP - way + Math.max(Math.abs(cu - HOME_U), Math.abs(cw - HOME_W)))) / way, 0, 1);
            case CARRY -> clamp(1 - Math.max(Math.abs(cu - HOME_U), Math.abs(cw - HOME_W)) / way, 0, 1);
            case RELEASE, CLOSE -> 1;
            default -> 0;
        };
    }

    /** Where the tips of the fingers are at openness {@code open}: out from the claw's middle, and down from the hub's foot. */
    public static double tipOut(double open) {
        double a = CLOSED + (OPEN - CLOSED) * clamp(open, 0, 1);
        return PIVOT_R + FINGER * Math.sin(a);
    }

    public static double tipDown(double open) {
        double a = CLOSED + (OPEN - CLOSED) * clamp(open, 0, 1);
        return FINGER * Math.cos(a);
    }

    /** How open the fingers stay round a plush this big (they close till they press into it). */
    static double gripFor(double radius) {
        double out = Math.max(tipOut(0), radius * 0.55);
        double a = Math.asin(clamp((out - PIVOT_R) / FINGER, -1, 1));
        return clamp((a - CLOSED) / (OPEN - CLOSED), 0, 1);
    }

    /**
     * How low the hub's foot comes at (u, w), the claw open: on the first thing it meets going down - a plush
     * under the hub, or under a fingertip (which sinks a little into a soft one), the chute's fence, or the
     * floor - then pressed a little further in.
     */
    double footAt(double u, double w) {
        double tipOut = tipOut(1), tipDown = tipDown(1);
        double best = tipDown;                               // the fingertips on the floor
        double[] tu = new double[3], tw = new double[3];
        for (int k = 0; k < 3; k++) {
            tu[k] = u + tipOut * Math.cos(FINGERS[k]);
            tw[k] = w + tipOut * Math.sin(FINGERS[k]);
            if (onFence(tu[k], tw[k], 0)) best = Math.max(best, FENCE_H + tipDown);
        }
        if (onFence(u, w, HUB_R)) best = Math.max(best, FENCE_H);
        for (Plush p : slots) {
            if (p == null || (p.state != Plush.State.REST && p.state != Plush.State.FALL)) continue;
            double r = p.kind.radius;
            // (the hub stops on a plush's top; on its side, it pushes it aside and goes on down)
            double off = Math.max(0, Math.hypot(p.u - u, p.w - w) - HUB_R), rh = r - SOFT / 3;
            if (off < rh * 0.75) best = Math.max(best, p.y + Math.sqrt(rh * rh - off * off));
            // (a fingertip pushes a soft plush aside unless it comes down near its middle)
            double rt = r * 0.6;
            for (int k = 0; k < 3; k++) {
                double e = Math.hypot(p.u - tu[k], p.w - tw[k]);
                if (e < rt) best = Math.max(best, p.y + Math.sqrt(rt * rt - e * e) + tipDown);
            }
        }
        return Math.max(tipDown - 0.004, Math.min(TOP, best - SINK));
    }

    /** Whether (u, w) is within {@code pad} of the chute's fence (its top, seen from above). */
    static boolean onFence(double u, double w, double pad) {
        boolean along = u > CHUTE_U - pad && u < CHUTE_U + FENCE_T + pad && w < CHUTE_W + FENCE_T + pad;
        boolean across = w > CHUTE_W - pad && w < CHUTE_W + FENCE_T + pad && u < CHUTE_U + FENCE_T + pad;
        return along || across;
    }

    /**
     * The plush the claw, down at its foot, closes round: one whose middle is inside the open fingers' reach and
     * that the closed fingertips come in under (below its middle), nearest the claw's middle; -1: none.
     */
    int candidate(double cu, double cw, double cy) {
        double reach = tipOut(1), low = cy - tipDown(0);
        int best = -1;
        double bestScore = Double.MAX_VALUE;
        for (int i = 0; i < SLOTS; i++) {
            Plush p = slots[i];
            if (p == null || (p.state != Plush.State.REST && p.state != Plush.State.FALL)) continue;
            double r = p.kind.radius, d = Math.hypot(p.u - cu, p.w - cw);
            if (d > reach - r * 0.3) continue;                  // not inside the fingers
            if (p.y - r > cy + 0.01) continue;                  // over the hub
            if (p.y - low < r * 0.12) continue;                 // the tips close above its middle (or under it all)
            if (p.y + r < low) continue;
            double score = d - 0.25 * p.y;
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    /** How well centred the claw came down on plush {@code p} (1: right over its middle; 0: at the fingers' reach). */
    double centred(Plush p) {
        return clamp(1 - Math.hypot(p.u - cu, p.w - cw) / (tipOut(1) * 0.85), 0, 1);
    }

    /** How far the closed fingertips came in under plush {@code p}'s middle (0: not at all; 1: well under). */
    double under(Plush p) {
        return clamp(((p.y - (cy - tipDown(0))) / p.kind.radius - 0.12) / 0.5, 0, 1);
    }

    /** Whether another plush lies on {@code p} (it holds it down). */
    boolean buried(Plush p) {
        for (Plush q : slots) {
            if (q == null || q == p || q.state != Plush.State.REST) continue;
            double rr = (p.kind.radius + q.kind.radius) * 0.85;
            if (q.y > p.y + p.kind.radius * 0.35 && Math.hypot(q.u - p.u, q.w - p.w) < rr) return true;
        }
        return false;
    }

    /** The chance the claw, closed as it is, lifts plush {@code p} out of the pile at all. */
    double liftChance(Plush p) {
        return Math.pow(centred(p), 0.8) * under(p) * p.kind.grip * (buried(p) ? 0.3 : 1);
    }

    /** The chance plush {@code p}, lifted, stays in the claw all the way to the chute. */
    double keepChance(Plush p) {
        return p.kind.hold * (0.55 + 0.45 * centred(p));
    }

    /** The host's roll as the claw closes: whether it has hold of what it closed round, and where it lets go. */
    private void grab(RandomGenerator random) {
        if (aimAt < 0) {
            misses++;
            return;
        }
        Plush p = slots[aimAt];
        if (random.nextDouble() >= liftChance(p)) {
            // it tugs at it, and it slips straight out
            misses++;
            p.state = Plush.State.FALL;
            p.vy = 0.35;
            p.still = 0;
            spin(p, random, 1.5);
            return;
        }
        held = aimAt;
        p.state = Plush.State.HELD;
        p.falling = 0;
        p.vu = p.vw = p.vy = 0;
        p.holdU = p.u - cu;
        p.holdW = p.w - cw;
        p.holdY = p.y - cy;
        // where along the way back it slips out, if it does: often as the claw jerks up (a heavy one, mostly
        // then), else anywhere on the way short of the chute
        if (random.nextDouble() < keepChance(p)) slipAt = 2;
        else if (random.nextDouble() < (p.kind.hold < 0.1 ? 0.85 : 0.45)) slipAt = 0.02 + random.nextDouble() * 0.13;
        else slipAt = 0.15 + random.nextDouble() * 0.7;
        wakeAround(p);
    }

    // ------------------------------------------------------------------ the plush (the host's)

    /** Stock the empty machine: {@link #STOCK} plush dropped in, a few at a time, and settled (one the golden bear). */
    void stock(RandomGenerator random) {
        for (int i = 0; i < STOCK; i++) {
            Plush p = new Plush(i == 0 ? Plush.Kind.GOLDEN : pick(random));
            drop(p, random, false);
            p.y = p.kind.radius + 0.02 + (i % 10) * 0.045;
            slots[i] = p;
            if (i % 10 == 9 || i == STOCK - 1) {
                for (int t = 0; t < 900 && settling(); t++) plush(random);
            }
        }
        // (any that bounced over the fence and down the chute: in again)
        for (int round = 0; round < 5; round++) {
            boolean again = false;
            for (int i = 0; i < SLOTS; i++) {
                if (slots[i] == null || slots[i].inPit()) continue;
                Plush p = new Plush(slots[i].kind);
                drop(p, random, true);
                p.y = 0.4;
                slots[i] = p;
                again = true;
            }
            if (!again) break;
            for (int t = 0; t < 600 && settling(); t++) plush(random);
        }
        for (Plush p : slots) {
            if (p != null && p.state == Plush.State.FALL) rest(p);
            if (p != null) {
                p.pitch = p.restPitch;
                p.roll = p.restRoll;
            }
        }
        won.clear();
        wins = 0;
        lastKind = -1;
        quantize();
        quantizePlush();
    }

    /**
     * {@code p} to drop into the pit: somewhere over it clear of the chute's corner (right of it: {@code right}), turned
     * mostly toward the player (as a machine is stocked: a plush's face is what sells a play).
     */
    private static void drop(Plush p, RandomGenerator random, boolean right) {
        double r = p.kind.radius;
        do {
            p.u = right ? CHUTE_U + r + 0.03 + random.nextDouble() * (PIT_U - r - CHUTE_U - r - 0.03)
                    : -PIT_U + r + random.nextDouble() * (2 * (PIT_U - r));
            p.w = -PIT_W + r + random.nextDouble() * (2 * (PIT_W - r));
        } while (p.u < CHUTE_U + r + 0.03 && p.w < CHUTE_W + r + 0.03);
        p.yaw = (random.nextDouble() - 0.5) * 2.6;
        p.state = Plush.State.FALL;
        spin(p, random, 1);
    }

    private boolean settling() {
        for (Plush p : slots) if (p != null && p.state == Plush.State.FALL) return true;
        return false;
    }

    /** A kind to stock: by how often each is stocked. */
    static Plush.Kind pick(RandomGenerator random) {
        int total = 0;
        for (Plush.Kind k : Plush.Kind.values()) total += k.stock;
        int n = random.nextInt(total);
        for (Plush.Kind k : Plush.Kind.values()) {
            n -= k.stock;
            if (n < 0) return k;
        }
        return Plush.Kind.TEDDY;
    }

    /** Back to {@link #STOCK} in the pit after a play: a plush dropped in from the top for each won (the golden bear first). */
    private void topUp(RandomGenerator random) {
        int in = 0;
        boolean golden = false;
        for (Plush p : slots) {
            if (p == null || !p.inPit()) continue;
            in++;
            if (p.kind == Plush.Kind.GOLDEN) golden = true;
        }
        for (int i = 0; i < SLOTS && in < STOCK; i++) {
            if (slots[i] != null && slots[i].state != Plush.State.GONE) continue;
            Plush p = new Plush(golden ? pick(random) : Plush.Kind.GOLDEN);
            golden = true;
            drop(p, random, true);
            p.y = TOP - 0.1;
            slots[i] = p;
            in++;
        }
    }

    private static void spin(Plush p, RandomGenerator random, double k) {
        p.spinP = (random.nextDouble() * 2 - 1) * 5 * k;
        p.spinR = (random.nextDouble() * 2 - 1) * 3 * k;
    }

    /** Every plush moved on a tick: in the claw, falling (and coming to rest), down the chute, in the door. */
    void plush(RandomGenerator random) {
        // the one in the claw: where the claw has it; slipping out, or let go over the chute
        if (held >= 0) {
            Plush p = slots[held];
            if (phase == Phase.LIFT || phase == Phase.CARRY) {
                // (it swings in under the hub as it goes up)
                p.holdU *= 1 - 0.08;
                p.holdW *= 1 - 0.08;
                p.holdY += ((-tipDown(grip) + p.kind.radius * 0.45) - p.holdY) * 0.08;
            }
            p.u = cu + p.holdU;
            p.w = cw + p.holdW;
            p.y = cy + p.holdY;
            boolean slip = (phase == Phase.LIFT || phase == Phase.CARRY) && along() >= slipAt;
            boolean letGo = phase == Phase.RELEASE && open > grip + (1 - grip) * 0.35;
            boolean lost = phase == Phase.IDLE || phase == Phase.AIM;
            if (slip || letGo || lost) {
                held = -1;
                slipAt = 2;
                p.state = Plush.State.FALL;
                p.still = 0;
                p.vu = slip ? vu + (random.nextDouble() - 0.5) * 0.12 : 0;
                p.vw = slip ? vw + (random.nextDouble() - 0.5) * 0.12 : 0;
                p.vy = slip && phase == Phase.LIFT ? LIFT * 0.6 : 0;
                if (slip) slips++;
                spin(p, random, slip ? 1.2 : 0.6);
            }
        }
        for (int i = 0; i < SLOTS; i++) {
            Plush p = slots[i];
            if (p == null) continue;
            switch (p.state) {
                case FALL -> fall(p);
                case REST -> settleTurn(p);
                case CHUTE -> {
                    p.vy -= G * H;
                    p.y += p.vy * H;
                    p.u += (DOOR_U - p.u) * 0.2;
                    p.w += (DOOR_W - p.w) * 0.2;
                    p.pitch += p.spinP * H;
                    p.roll += p.spinR * H;
                    if (p.y <= DOOR_FLOOR + p.kind.radius) {
                        p.state = Plush.State.DOOR;
                        p.u = DOOR_U;
                        p.w = DOOR_W;
                        p.y = DOOR_FLOOR + p.kind.radius;
                        p.vu = p.vw = p.vy = 0;
                        p.doorTicks = (int) Math.round(DOOR_SECONDS * Move.TICK_RATE);
                        stable(p);
                        p.pitch = p.restPitch;
                        p.roll = p.restRoll;
                    }
                }
                case DOOR -> {
                    if (--p.doorTicks <= 0) p.state = Plush.State.GONE;
                }
                default -> { }
            }
        }
        quantizePlush();
    }

    /** A falling plush moved on a tick: in a few small steps, off the floor, the glass, the fence and the others. */
    private void fall(Plush p) {
        boolean supported = false;
        double h = H / SUBSTEPS, u0 = p.u, w0 = p.w, y0 = p.y;
        for (int s = 0; s < SUBSTEPS; s++) {
            p.vy -= G * h;
            p.u += p.vu * h;
            p.w += p.vw * h;
            p.y += p.vy * h;
            supported |= collide(p);
        }
        p.pitch += p.spinP * H;
        p.roll += p.spinR * H;
        // down the chute: won
        if (p.u < CHUTE_U && p.w < CHUTE_W && p.y < -p.kind.radius * 0.5) {
            p.state = Plush.State.CHUTE;
            wins++;
            int who = phase != Phase.IDLE ? player : sinceLast < LATE ? lastPlayer : 0;
            lastKind = p.kind.ordinal();
            lastWinner = who;
            won.add(new Won(who, p.kind));
            return;
        }
        // still: it has hardly moved over the tick, held up. (How far it went, not how fast it was going: one
        // wedged between others, or leaning on one that is falling too, jiggles where it is - pushed out of them
        // as fast as it sinks into them.)
        double du = p.u - u0, dw = p.w - w0, dy = p.y - y0, moved = Math.sqrt(du * du + dw * dw + dy * dy) / H;
        if (moved < STILL && (supported || moved < STILL / 2)) {
            if (++p.still >= STILL_TICKS) rest(p);
        } else {
            p.still = 0;
        }
        // (and one that never quite stops, in the end let lie where it is)
        if (p.state == Plush.State.FALL && ++p.falling > FALL_MOST && moved < 2 * STILL) rest(p);
        // (fallen out of the machine somehow: back in at the top)
        if (p.y < -1 || Math.abs(p.u) > PIT_U + 0.2 || Math.abs(p.w) > PIT_W + 0.2) {
            p.u = 0;
            p.w = 0;
            p.y = TOP - 0.1;
            p.vu = p.vw = p.vy = 0;
            p.falling = 0;
        }
    }

    /** Push plush {@code p} out of what it is in; true when something holds it up. */
    private boolean collide(Plush p) {
        double r = p.kind.radius;
        boolean up = false;
        // the others
        for (Plush q : slots) {
            if (q == null || q == p) continue;
            if (q.state != Plush.State.REST && q.state != Plush.State.FALL && q.state != Plush.State.HELD) continue;
            double dx = p.u - q.u, dy = p.y - q.y, dz = p.w - q.w, rr = r + q.kind.radius;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= rr * rr) continue;
            double d = Math.sqrt(d2);
            double nx, ny, nz;
            if (d < 1e-6) {
                nx = 0;
                ny = 1;
                nz = 0;
            } else {
                nx = dx / d;
                ny = dy / d;
                nz = dz / d;
            }
            // (two falling: each goes half the way; one lying still, pressed hard, gives way too)
            if (q.state == Plush.State.REST && rr - d > 0.2 * rr) {
                q.state = Plush.State.FALL;
                q.still = 0;
            }
            double push = (rr - d) * (q.state == Plush.State.FALL ? 0.5 : 1);
            if (touch(p, nx, ny, nz, push) && q.state != Plush.State.FALL) up = true;
        }
        // the fence round the chute (and the chute's walls on down)
        up |= box(p, CHUTE_U, CHUTE_U + FENCE_T, -1.0, FENCE_H, -PIT_W, CHUTE_W + FENCE_T);
        up |= box(p, -PIT_U, CHUTE_U + FENCE_T, -1.0, FENCE_H, CHUTE_W, CHUTE_W + FENCE_T);
        // the floor and the glass, last: nothing pushes a plush through them
        boolean overHole = p.u < CHUTE_U && p.w < CHUTE_W;
        if (!overHole && p.y < r) up |= touch(p, 0, 1, 0, r - p.y);
        if (p.u < -PIT_U + r) touch(p, 1, 0, 0, -PIT_U + r - p.u);
        if (p.u > PIT_U - r) touch(p, -1, 0, 0, p.u - (PIT_U - r));
        if (p.w < -PIT_W + r) touch(p, 0, 0, 1, -PIT_W + r - p.w);
        if (p.w > PIT_W - r) touch(p, 0, 0, -1, p.w - (PIT_W - r));
        return up;
    }

    /** Push {@code p} out of the box [u0, u1] x [y0, y1] x [w0, w1]; true when it rests on its top. */
    private boolean box(Plush p, double u0, double u1, double y0, double y1, double w0, double w1) {
        double r = p.kind.radius;
        double cu = clamp(p.u, u0, u1), cy = clamp(p.y, y0, y1), cw = clamp(p.w, w0, w1);
        double dx = p.u - cu, dy = p.y - cy, dz = p.w - cw, d2 = dx * dx + dy * dy + dz * dz;
        if (d2 >= r * r) return false;
        if (d2 > 1e-12) {
            double d = Math.sqrt(d2);
            return touch(p, dx / d, dy / d, dz / d, r - d);
        }
        // (its middle inside the box: out the nearest way)
        double[] outs = {p.u - u0, u1 - p.u, y1 - p.y, p.w - w0, w1 - p.w};
        int k = 0;
        for (int i = 1; i < outs.length; i++) if (outs[i] < outs[k]) k = i;
        return switch (k) {
            case 0 -> touch(p, -1, 0, 0, outs[0] + r);
            case 1 -> touch(p, 1, 0, 0, outs[1] + r);
            case 2 -> touch(p, 0, 1, 0, outs[2] + r);
            case 3 -> touch(p, 0, 0, -1, outs[3] + r);
            default -> touch(p, 0, 0, 1, outs[4] + r);
        };
    }

    /** {@code p} pushed {@code depth} out along (nx, ny, nz): its speed into it gone but a little bounce, its slide slowed. True when it holds it up. */
    private static boolean touch(Plush p, double nx, double ny, double nz, double depth) {
        p.u += nx * depth;
        p.y += ny * depth;
        p.w += nz * depth;
        double vn = p.vu * nx + p.vy * ny + p.vw * nz;
        if (vn < 0) {
            p.vu -= vn * nx;
            p.vy -= vn * ny;
            p.vw -= vn * nz;
            p.vu *= SLIDE;
            p.vy *= SLIDE;
            p.vw *= SLIDE;
            double back = -vn * BOUNCE;
            p.vu += nx * back;
            p.vy += ny * back;
            p.vw += nz * back;
            p.spinP *= 0.8;
            p.spinR *= 0.8;
        }
        return ny > 0.45;
    }

    /** {@code p} comes to rest: still, and lying the steady way nearest how it came down. */
    private void rest(Plush p) {
        p.state = Plush.State.REST;
        p.vu = p.vw = p.vy = 0;
        p.spinP = p.spinR = 0;
        p.still = 0;
        p.falling = 0;
        stable(p);
    }

    /** The steady way to lie nearest how {@code p} is turned: sitting up, on its back, on its front, or on a side. */
    private static void stable(Plush p) {
        double pt = wrap(p.pitch), rl = wrap(p.roll);
        double qp = Math.round(pt / (Math.PI / 2)) * (Math.PI / 2), qr = Math.round(rl / (Math.PI / 2)) * (Math.PI / 2);
        // (upside down: on its head, which a plush does not stay on: onto its back)
        if (Math.abs(qp) > 3 || Math.abs(qr) > 3 || Math.abs(qp) > 1 && Math.abs(qr) > 1) {
            qp = -Math.PI / 2;
            qr = 0;
        }
        if (Math.abs(qp) > 1 && Math.abs(qr) > 1) qr = 0;
        p.restPitch = qp;
        p.restRoll = qr;
    }

    /** A plush lying still eases round to the steady way it lies. */
    private static void settleTurn(Plush p) {
        double dp = wrap(p.restPitch - p.pitch), dr = wrap(p.restRoll - p.roll), k = 5 * H;
        p.pitch += clamp(dp, -k, k);
        p.roll += clamp(dr, -k, k);
    }

    /** {@code p} taken from the pile: whatever lay on it or against it falls to fill the gap. */
    private void wakeAround(Plush p) {
        List<Plush> woke = new ArrayList<>();
        woke.add(p);
        for (int k = 0; k < woke.size(); k++) {
            Plush a = woke.get(k);
            for (Plush q : slots) {
                if (q == null || q.state != Plush.State.REST || woke.contains(q)) continue;
                double rr = a.kind.radius + q.kind.radius + 0.015;
                double dx = a.u - q.u, dy = a.y - q.y, dz = a.w - q.w;
                if (dx * dx + dy * dy + dz * dz < rr * rr && q.y > a.y - 0.02) {
                    q.state = Plush.State.FALL;
                    q.still = 0;
                    woke.add(q);
                }
            }
        }
    }

    // ------------------------------------------------------------------ what the snapshots carry

    /** Every number rounded to what a snapshot carries (so a player's game, starting from one, has the host's). */
    public void quantize() {
        cu = (float) cu;
        cw = (float) cw;
        cy = (float) cy;
        vu = (float) vu;
        vw = (float) vw;
        open = (float) open;
        grip = (float) grip;
        foot = (float) foot;
        way = (float) way;
    }

    /** The plush's places rounded to the snapshot's twentieths of a millimetre. */
    void quantizePlush() {
        for (Plush p : slots) {
            if (p == null) continue;
            p.u = fromUnits(units(p.u));
            p.w = fromUnits(units(p.w));
            p.y = fromUnits(units(p.y));
        }
    }

    static int units(double m) {
        return (int) Math.max(-32_000, Math.min(32_000, Math.round(m * 20_000)));
    }

    static double fromUnits(int u) {
        return u / 20_000.0;
    }

    static int angleByte(double a) {
        return (int) Math.floorMod(Math.round(a / (2 * Math.PI) * 256), 256L);
    }

    static double byteAngle(int b) {
        return wrap(b * 2 * Math.PI / 256);
    }

    /** Bytes {@link #write} takes, with {@code n} plush in it (-1: the plush left out). */
    public static int bytes(int n) {
        return 2 + 2 + 2 + 1 + 4 * 9 + 6 + (n < 0 ? 0 : 1 + n * 11);
    }

    /** As a snapshot carries it, the plush too. */
    public void write(Wire.Writer w) {
        write(w, true);
    }

    /** As a snapshot carries it: the plush too, or not ({@code plush}: they lie as the last snapshot that had them said). */
    public void write(Wire.Writer w, boolean plush) {
        w.u8(phase.ordinal() | (here ? 16 : 0) | (plush ? 0 : 32));
        w.u8(player);
        w.i16(Math.min(ticks, 32_000)).i16(Math.max(0, timer));
        w.u8(aimAt + 1);
        w.f32((float) cu).f32((float) cw).f32((float) cy).f32((float) vu).f32((float) vw);
        w.f32((float) open).f32((float) grip).f32((float) foot).f32((float) way);
        w.u8(plays & 0xFF).u8(wins & 0xFF).u8(slips & 0xFF).u8(misses & 0xFF).u8(lastKind + 1).u8(lastWinner);
        if (!plush) return;
        int n = 0;
        for (Plush p : slots) if (p != null && p.state != Plush.State.GONE) n++;
        w.u8(n);
        for (int i = 0; i < SLOTS; i++) {
            Plush p = slots[i];
            if (p == null || p.state == Plush.State.GONE) continue;
            w.u8(i).u8(p.kind.ordinal() | p.state.ordinal() << 4);
            w.i16(units(p.u)).i16(units(p.w)).i16(units(p.y));
            w.u8(angleByte(p.yaw)).u8(angleByte(p.pitch)).u8(angleByte(p.roll));
        }
    }

    /** A machine as a snapshot carried it. */
    public static Crane read(Wire.Reader r) {
        Crane c = new Crane();
        int f = r.u8();
        if ((f & 15) >= Phase.values().length || f >= 64) throw new Wire.Malformed("no such claw phase");
        c.phase = Phase.values()[f & 15];
        c.here = (f & 16) != 0;
        c.kept = (f & 32) != 0;
        c.player = r.u8();
        c.ticks = r.i16();
        c.timer = r.i16();
        c.aimAt = r.u8() - 1;
        if (c.aimAt >= SLOTS || c.ticks < 0 || c.timer < 0) throw new Wire.Malformed("no such plush");
        c.cu = r.f32();
        c.cw = r.f32();
        c.cy = r.f32();
        c.vu = r.f32();
        c.vw = r.f32();
        c.open = r.f32();
        c.grip = r.f32();
        c.foot = r.f32();
        c.way = r.f32();
        if (!finite(c.cu, c.cw, c.cy, c.vu, c.vw, c.open, c.grip, c.foot, c.way)) throw new Wire.Malformed("not a number");
        c.plays = r.u8();
        c.wins = r.u8();
        c.slips = r.u8();
        c.misses = r.u8();
        c.lastKind = r.u8() - 1;
        c.lastWinner = r.u8();
        if (c.lastKind >= Plush.Kind.values().length) throw new Wire.Malformed("no such plush");
        if (c.kept) return c;
        int n = r.u8();
        if (n > SLOTS) throw new Wire.Malformed("too many plush");
        for (int k = 0; k < n; k++) {
            int i = r.u8(), ks = r.u8();
            Plush.Kind kind = Plush.Kind.of(ks & 15);
            int state = ks >> 4;
            if (i >= SLOTS || kind == null || state >= Plush.State.values().length) throw new Wire.Malformed("no such plush");
            Plush p = new Plush(kind);
            p.state = Plush.State.values()[state];
            p.u = fromUnits(r.i16());
            p.w = fromUnits(r.i16());
            p.y = fromUnits(r.i16());
            p.yaw = byteAngle(r.u8());
            p.pitch = byteAngle(r.u8());
            p.roll = byteAngle(r.u8());
            if (p.state == Plush.State.HELD) c.held = i;
            c.slots[i] = p;
        }
        return c;
    }

    /**
     * Whether a snapshot left its plush out ({@link #plushNews}); {@link #keepPlush} then gives it the plush of the
     * one before.
     */
    public boolean kept() {
        return kept;
    }

    /** The plush as {@code before} (the last snapshot's) had them, this one having left them out. */
    public void keepPlush(Crane before) {
        if (!kept || before == null) return;
        System.arraycopy(before.slots, 0, slots, 0, SLOTS);
        held = before.held;
        kept = false;
    }

    /** Everything as {@code o} has it (its plush shared, not copied: a player's game only moves the claw). */
    public Crane copyFrom(Crane o) {
        phase = o.phase;
        ticks = o.ticks;
        timer = o.timer;
        cu = o.cu;
        cw = o.cw;
        cy = o.cy;
        vu = o.vu;
        vw = o.vw;
        open = o.open;
        grip = o.grip;
        foot = o.foot;
        aimAt = o.aimAt;
        way = o.way;
        player = o.player;
        here = o.here;
        held = o.held;
        slipAt = o.slipAt;
        plays = o.plays;
        wins = o.wins;
        slips = o.slips;
        misses = o.misses;
        lastKind = o.lastKind;
        lastWinner = o.lastWinner;
        System.arraycopy(o.slots, 0, slots, 0, SLOTS);
        return this;
    }

    /** The claw moved on a tick as a player's own game plays it again: its moves alone (what it holds is the host's to say). */
    public void replay(double stickU, double stickW, boolean drop) {
        step(stickU, stickW, drop, null);
    }

    // ------------------------------------------------------------------ how it stands

    public Phase phase() {
        return phase;
    }

    /** Ticks into the phase. */
    public int ticks() {
        return ticks;
    }

    /** Seconds left to aim. */
    public double secondsLeft() {
        return Math.max(0, timer) * H;
    }

    public double clawU() {
        return cu;
    }

    public double clawW() {
        return cw;
    }

    /** The hub's foot over the pit floor. */
    public double clawY() {
        return cy;
    }

    public double clawSpeedU() {
        return vu;
    }

    public double clawSpeedW() {
        return vw;
    }

    /** How open the fingers are (0 closed, 1 open). */
    public double open() {
        return open;
    }

    /** Where the claw stops going down (its hub's foot) once it has opened at the top. */
    public double foot() {
        return foot;
    }

    /** The plush the fingers close round (its place; -1: none). */
    public int aimAt() {
        return aimAt;
    }

    /** The plush in its place {@code i}, or null. */
    public Plush plush(int i) {
        return i >= 0 && i < SLOTS ? slots[i] : null;
    }

    /** The plush in the claw (its place; -1: none). */
    public int held() {
        return held;
    }

    public int plays() {
        return plays;
    }

    public int wins() {
        return wins;
    }

    public int slips() {
        return slips;
    }

    public int misses() {
        return misses;
    }

    /** The kind of the last plush won, or null; and who won it (0: nobody's). */
    public Plush.Kind lastWon() {
        return Plush.Kind.of(lastKind);
    }

    public int lastWinner() {
        return lastWinner;
    }

    /** How many plush are in the pit now. */
    public int inPit() {
        int n = 0;
        for (Plush p : slots) if (p != null && p.inPit()) n++;
        return n;
    }

    /** Where the claw would come down if dropped now (its hub's foot), for the shadow under it. */
    public double footHere() {
        return footAt(cu, cw);
    }

    /** The plush the claw would close round if it came down at (u, w) (its place; -1: none). */
    public int under(double u, double w) {
        return candidate(u, w, footAt(u, w));
    }

    /**
     * How high the top of what lies under the point (u, w) is over the pit's floor (the floor itself: 0): where the
     * claw's shadow falls, from the light over it.
     */
    public double surfaceAt(double u, double w) {
        double top = 0;
        for (Plush p : slots) {
            if (p == null || !p.inPit() || p.state == Plush.State.HELD) continue;
            double r = p.kind.radius, d = Math.hypot(p.u - u, p.w - w);
            if (d < r) top = Math.max(top, p.y + Math.sqrt(r * r - d * d));
        }
        if (u < CHUTE_U && w < CHUTE_W) return top > 0 ? top : -1;
        return top;
    }

    static double toward(double v, double want, double step) {
        return v < want ? Math.min(want, v + step) : Math.max(want, v - step);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    private static boolean finite(double... vs) {
        for (double v : vs) if (!Double.isFinite(v) || Math.abs(v) > 1e3) return false;
        return true;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "crane %s claw (%.3f, %.3f, %.3f) open %.2f, %d in the pit, %d won",
                phase, cu, cw, cy, open, inPit(), wins);
    }
}
