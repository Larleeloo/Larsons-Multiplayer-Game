package com.larsons.game.shooter;

/**
 * How a player of the looter-shooter moves, one tick at a time: running, sprinting, jumping, dashing in the air, sliding,
 * and pulling themselves up onto what is not too high, over a {@link Ground} of any shape.
 *
 * <p>The host runs it on everybody, each player's own computer on that player ahead of the host, and both must come to
 * the same bits: there is nothing here but the body, what is asked of it, and the ground, and all its angles are {@link
 * StrictMath}'s.
 */
public final class Motion {

    private Motion() {}

    /** Ticks a second, and seconds a tick. */
    public static final int RATE = 60;
    public static final double TICK = 1.0 / RATE;

    /** Half as wide as the shoulders; how tall one is, upright and crouched; and the eyes, upright, crouched and sliding. */
    public static final double WIDE = 0.30, TALL = 1.78, LOW = 1.20, EYE = 1.62, LOW_EYE = 1.08, SLIDE_EYE = 0.72, DOWN_EYE = 0.45;

    /** Metres a second: running, sprinting, crouched, and crawling when one is down. */
    public static final double RUN = 4.2, SPRINT = 7, CREEP = 2.1, CRAWL = 0.9;
    /** Backwards is slower. */
    static final double BACK = 0.8;
    private static final double GAINS = 48, LOSES = 40, AIR_GAINS = 12;
    public static final double GRAVITY = 20, LEAP = 5.6, MOST_FALL = 30;

    /**
     * What is no higher than this is walked up onto; what is no farther down is walked down to; and what a foot in the air is
     * lifted onto (more than any ground that can be stood on rises while one goes {@link #AT_ONCE}).
     */
    static final double STEP = 0.45, DOWN = 0.35, AIR_STEP = 0.25;
    /** The ball the feet are. */
    static final double FOOT = 0.20;
    /** The furthest one goes before looking again. */
    private static final double AT_ONCE = 0.2;
    /** How much closer than it should be a wall may be found to be. */
    private static final double SLACK = 0.012;

    /** One who has used the powerup for it ({@link Item#JUMP}) leaps so much harder, which takes them twice as high, and dashes twice. */
    private static final double HIGHER = 1.41421356;

    /** A dash: 5 metres in a fifth of a second. */
    public static final int DASHES = 1, DASH = 12;
    public static final double DASH_SPEED = 25;

    /** A slide: this long at the speed one came with, then slower; it takes this much to begin one; and never faster than this. */
    public static final int SLIDE = 60;
    public static final double SLIDE_FROM = 5.5, SLIDE_MOST = 11;
    private static final double SLIDE_STOPS = 12, SLIDE_ENDS = 2.6, SLIDE_TURN = 1.7;

    /** The highest that is climbed, from where one last stood. */
    public static final double CLIMB = 2.2;
    /** How far in from its edge a ledge is looked for: far in, where a slope leads up to it. */
    private static final double[] IN = {0.42, 0.56, 0.72, 0.90, 1.1, 1.3};

    /** So many ticks after its edge one can still jump off the ground, and before landing already ask for the next jump or slide. */
    static final int LATE = 6, EARLY = 7, DUCK = 12;
    /** In the air and going nowhere for so long, one stands. */
    private static final int STUCK = 6;
    /**
     * Pushing on for so long without getting anywhere, and every so often after that, one looks for a way out: sideways through a gap too narrow for
     * the shoulders (half as wide as one is then, and how far one gets like that), or over whatever is in the way, however steep its top.
     */
    private static final int PRESSED = 24, AGAIN = 8;
    private static final double SLIM = 0.10, THROUGH = 1.25;
    /** However deep somebody has slipped in between things, this deep in them is as deep as they squeeze on. */
    private static final double WEDGED = 0.265;

    /** The eyes go up and down after the body by this share of the way in a tick, and never lag farther than this. */
    private static final double EYES = 0.22, LAG = 0.5;

    /** Play {@code in} on {@code s} for one tick on {@code g}, with {@code others} in the way (null: nobody). */
    public static void step(Ground g, Ground.Feel f, Body s, Keys in, Posts others) {
        double y = s.y;
        s.yaw = in.yaw;
        s.pitch = (float) Math.max(-1.5, Math.min(1.5, in.pitch));
        int pressed = in.buttons & ~s.buttons;
        s.buttons = in.buttons;
        if (s.climb > 0) {
            climb(s, in);
        } else {
            move(g, f, s, in, pressed, others);
        }
        eyes(s, s.y - y);
        Hands.step(s, in, pressed, s.climb > 0);
        s.round();
    }

    /** The eyes after a tick that took the feet up by {@code dy}. */
    private static void eyes(Body s, double dy) {
        double to = s.down ? DOWN_EYE : s.slide > 0 ? SLIDE_EYE : s.crouching ? LOW_EYE : EYE, gap = to - s.high;
        s.high = Math.abs(gap) < 0.004 ? to : s.high + gap * EYES;
        if (s.ground || s.climb > 0) {
            // on along the rise so far, a fifth nearer to the feet: a slope is followed without falling behind
            double off = s.lift + s.rise * TICK - dy;
            s.lift = off * 0.8;
            s.rise -= off * 0.02 * RATE;
            if (Math.abs(s.lift) < 1e-4 && Math.abs(s.rise) < 1e-3) s.lift = s.rise = 0;
        } else {
            s.lift *= 0.85;
            s.rise = 0;
        }
        s.lift = Math.max(-LAG, Math.min(LAG, s.lift));
    }

    private static void move(Ground g, Ground.Feel f, Body s, Keys in, int pressed, Posts others) {
        double side = in.side, ahead = in.ahead, len = Math.sqrt(side * side + ahead * ahead);
        if (len > 1) {
            side /= len;
            ahead /= len;
            len = 1;
        }
        boolean moving = len > 0.05;
        double fx = StrictMath.sin(in.yaw), fz = StrictMath.cos(in.yaw), dx = 0, dz = 0;
        if (moving) {
            dx = (fx * ahead - fz * side) / len;
            dz = (fz * ahead + fx * side) / len;
        }
        boolean jump = (pressed & Keys.JUMP) != 0 && !s.down;
        if (jump) s.leap = EARLY;
        else if (s.leap > 0) s.leap = s.down ? 0 : s.leap - 1;
        boolean low = in.has(Keys.CROUCH) || s.down;
        if ((pressed & Keys.CROUCH) != 0) s.duck = DUCK;
        else if (s.duck > 0) s.duck--;

        // what may matter this tick
        double speed = s.speed(), most = Math.max(speed + 1, !s.ground && jump ? DASH_SPEED : 0) * TICK;
        boolean grabs = moving && (jump || !s.ground) && !s.down;
        boolean tight = moving && !s.down && s.dash == 0 && s.press >= PRESSED && (s.press - PRESSED) % AGAIN == 0;
        double wide = Math.max(most + WIDE + 0.65, grabs || tight ? IN[IN.length - 1] + FOOT + 0.1 : 0);
        g.near(f, s.x - wide, s.y - 0.7 - Math.max(0, -s.vy * TICK * 1.1), s.z - wide,
                s.x + wide, s.y + (grabs || tight ? CLIMB + LOW + 0.3 : TALL + 0.5) + Math.max(0, s.vy * TICK), s.z + wide);

        // what one stands on: mud holds the feet, and going up a hill takes longer
        Ground.Kind kind = Ground.Kind.STONE;
        double slopeX = 0, slopeZ = 0;                      // how much it rises, a metre along x and along z
        if (s.ground && g.under(f, s.x, s.z, s.y + 0.05, s.y - 0.1, FOOT)) {
            kind = g.kind(f.triangle);
            // (on the upper edge of something upright there is no slope at all, and on what is only a bump it does not matter)
            if (!f.steep) {
                slopeX = -f.nx / f.ny;
                slopeZ = -f.nz / f.ny;
            }
        }

        if (low) {
            s.crouching = true;
        } else if (s.crouching && g.free(f, s.x, s.z, s.y + (s.ground ? STEP : AIR_STEP), s.y + TALL, WIDE, SLACK)) {
            s.crouching = false;
        }
        // (what they carry slows them down, and a powerup makes them faster)
        double fast = s.held().speed() * (s.has(Item.SPEED) ? Item.FASTER : 1);
        if (!low || s.down) {
            s.slide = 0;
        } else if (s.ground && s.slide == 0 && s.duck > 0 && speed >= SLIDE_FROM && kind != Ground.Kind.MUD) {
            s.slide = SLIDE;
            s.duck = 0;
            double k = Math.max(1, SPRINT * fast / speed);
            s.vx *= k;
            s.vz *= k;
        }
        s.sprinting = moving && !s.crouching && in.has(Keys.SPRINT) && ahead > 0.5 * len && !in.has(Keys.AIM) && !in.has(Keys.FIRE) && !Hands.shoving(s);

        double back = ahead < 0 ? 1 - (1 - BACK) * (-ahead / Math.max(len, 1e-9)) : 1;
        double want = !moving ? 0 : (s.down ? CRAWL : s.crouching ? CREEP : s.sprinting ? SPRINT : RUN) * len * back * fast * (1 - (1 - Hands.AIMING) * s.aim());
        if (s.dash > 0) {
            // (nothing else moves one meanwhile)
        } else if (s.slide > 0 && s.ground) {
            slide(s, moving, dx, dz, slopeX, slopeZ, kind);
        } else if (s.ground) {
            want *= kind.speed;
            double up = slopeX * dx + slopeZ * dz;
            if (up > 0) want /= Math.sqrt(1 + up * up);
            toward(s, dx * want, dz * want, (moving ? GAINS : LOSES) * TICK);
        } else if (moving) {
            // what one has of the way one pushes is kept
            double along = s.vx * dx + s.vz * dz;
            want = Math.max(want, along);
            toward(s, dx * want, dz * want, AIR_GAINS * TICK);
        }

        if (grabs && s.slide == 0 && ledge(g, f, s, dx, dz, jump ? 0.35 : 0.12)) return;
        if (tight && (s.ground && squeeze(g, f, s, dx, dz) || (!s.ground || in.has(Keys.JUMP)) && over(g, f, s, dx, dz))) return;
        if (s.leap > 0 && s.dash == 0 && (s.ground || s.air <= LATE)) {
            s.vy = s.has(Item.JUMP) ? LEAP * HIGHER : LEAP;
            s.ground = false;
            s.air = LATE + 1;
            s.leap = 0;
            s.slide = 0;
        } else if (jump && !s.ground && s.dash == 0 && s.dashes > 0) {
            s.dashes--;
            s.dash = DASH;
            s.leap = 0;
            s.slide = 0;
            s.vx = (moving ? dx : fx) * DASH_SPEED;
            s.vz = (moving ? dz : fz) * DASH_SPEED;
            s.vy = 0;
        }
        if (!s.ground && s.dash == 0) s.vy = Math.max(-MOST_FALL, s.vy - GRAVITY * TICK);

        double x = s.x, z = s.z;
        boolean held = go(g, f, s, others);
        // (whoever pushes against somebody else waits until they are gone)
        s.press = !moving || held || (s.x - x) * (s.x - x) + (s.z - z) * (s.z - z) > 1e-4 ? 0 : s.press < 255 ? s.press + 1 : PRESSED;

        if (s.dash > 0) {
            s.dash--;
            double v = s.speed();
            if (s.dash == 0 || v < SPRINT) {
                s.dash = 0;
                double k = Math.min(1, SPRINT / Math.max(v, 1e-9));
                s.vx *= k;
                s.vz *= k;
            }
        }
        if (s.ground) {
            s.air = 0;
            s.dashes = s.has(Item.JUMP) ? 2 * DASHES : DASHES;
            s.stood = s.y;
        } else {
            s.air = Math.min(255, s.air + 1);
        }
    }

    /** Speed toward (x, z), changing by at most {@code most}. */
    private static void toward(Body s, double x, double z, double most) {
        double ax = x - s.vx, az = z - s.vz, gap = Math.sqrt(ax * ax + az * az);
        if (gap <= most) {
            s.vx = x;
            s.vz = z;
        } else {
            s.vx += ax / gap * most;
            s.vz += az / gap * most;
        }
    }

    /** On the way down a slide gathers speed and lasts; the stick bends its course a little. */
    private static void slide(Body s, boolean moving, double dx, double dz, double slopeX, double slopeZ, Ground.Kind kind) {
        double v = s.speed();
        if (v < 1e-6) {
            s.slide = 0;
            return;
        }
        double x = s.vx / v, z = s.vz / v, up = slopeX * x + slopeZ * z;
        double gains = -up / Math.sqrt(1 + up * up) * GRAVITY * 0.6;
        if (s.slide > 1 && up > -0.1) s.slide--;
        if (s.slide == 1) gains -= SLIDE_STOPS;
        if (kind == Ground.Kind.MUD) gains -= SLIDE_STOPS;
        if (moving) {
            double cross = x * dz - z * dx, dot = x * dx + z * dz;
            double turn = StrictMath.atan2(cross, dot), most = SLIDE_TURN * TICK;
            // (pushing back against it brakes instead)
            if (dot < -0.5) gains -= SLIDE_STOPS;
            else turn = Math.max(-most, Math.min(most, turn));
            if (dot >= -0.5) {
                double c = StrictMath.cos(turn), n = StrictMath.sin(turn), nx = x * c - z * n;
                z = x * n + z * c;
                x = nx;
            }
        }
        v = Math.min(Math.max(v, SLIDE_MOST), v + gains * TICK);
        if (v < SLIDE_ENDS) {
            s.slide = 0;
            v = Math.max(v, 0);
        }
        s.vx = x * v;
        s.vz = z * v;
    }

    /** How far into another one may press before going no farther, metres; how fast one is eased out of them again, metres a tick; and how fast out of what is wider than that. */
    private static final double GIVES = 0.12, EASES = 0.035, HEAVES = 0.105, LARGE = 0.65;

    /** A tick's way through the room, a piece at a time. Whether any of {@code others} is in the way. */
    private static boolean go(Ground g, Ground.Feel f, Body s, Posts others) {
        double tall = s.tall(), x0 = s.x, y0 = s.y, z0 = s.z, outX = 0, outZ = 0, most = 0;
        // (a dash goes between them)
        if (others != null && s.dash == 0) {
            for (int i = 0; i < others.count; i++) {
                double dx = s.x - others.x[i], dz = s.z - others.z[i], room = WIDE + others.wide[i], d = dx * dx + dz * dz;
                if (d >= room * room || s.y >= others.y[i] + others.tall[i] || s.y + tall <= others.y[i]) continue;
                d = Math.sqrt(d);
                if (d < 1e-6) {
                    dx = 1;
                    dz = 0;
                } else {
                    dx /= d;
                    dz /= d;
                }
                double deep = Math.min(1, (room - d) / GIVES), into = s.vx * dx + s.vz * dz, eases = others.wide[i] > LARGE ? HEAVES : EASES;
                if (into < 0) {
                    s.vx -= dx * into * deep;
                    s.vz -= dz * into * deep;
                }
                outX += dx * eases * deep;
                outZ += dz * eases * deep;
                most = Math.max(most, eases);
            }
            double out = Math.sqrt(outX * outX + outZ * outZ);
            if (out > most) {
                outX *= most / out;
                outZ *= most / out;
            }
        }
        double wantX = s.vx * TICK + outX, wantZ = s.vz * TICK + outZ;
        double far = Math.max(Math.sqrt(wantX * wantX + wantZ * wantZ), Math.abs(s.vy * TICK));
        int n = Math.max(1, (int) Math.ceil(far / AT_ONCE));
        boolean stopped = false;
        for (int i = 0; i < n; i++) {
            double x = s.x, y = s.y, z = s.z;
            stopped |= across(g, f, s, wantX / n, wantZ / n, tall);
            double mx = s.x - x, mz = s.z - z;
            if (!upright(g, f, s, s.vy * TICK / n, tall, mx, mz)) {
                // no room for the head there
                s.x = x;
                s.y = y;
                s.z = z;
                stopped = true;
            }
        }
        double mx = s.x - x0, my = s.y - y0, mz = s.z - z0;
        if (stopped) {
            // against something: what is left of the speed is what one really went
            double went = mx * mx + mz * mz, meant = wantX * wantX + wantZ * wantZ;
            double k = went > meant ? Math.sqrt(meant / went) : 1;
            s.vx = (mx - outX) / TICK * k;
            s.vz = (mz - outZ) / TICK * k;
        }
        if (s.ground) {
            if (mx * mx + mz * mz > 1e-4) s.stuck = 0;
        } else if (mx * mx + my * my + mz * mz < 1e-5 && s.vy <= 0) {
            if (++s.stuck >= STUCK) {
                s.stuck = STUCK;
                s.ground = true;
                s.vy = 0;
            }
        } else {
            s.stuck = 0;
        }
        if (s.y < g.lowest - 2) {
            // through a hole in the world: back on top of it
            g.near(f, s.x - 1, g.lowest - 1, s.z - 1, s.x + 1, g.highest + 1, s.z + 1);
            s.y = g.under(f, s.x, s.z, g.highest + 1, g.lowest - 1, FOOT) ? f.height : g.highest;
            s.vx = s.vy = s.vz = 0;
        }
        return outX != 0 || outZ != 0;
    }

    /** Over the ground by (dx, dz), along what is in the way. Whether something was. */
    private static boolean across(Ground g, Ground.Feel f, Body s, double dx, double dz, double tall) {
        double step = s.ground || s.dash > 0 ? STEP : AIR_STEP;
        for (int i = 0; i < 4; i++) {
            if (dx * dx + dz * dz < 1e-14) return i > 0;
            double x = Math.max(g.minX + WIDE, Math.min(g.maxX - WIDE, s.x + dx)), z = Math.max(g.minZ + WIDE, Math.min(g.maxZ - WIDE, s.z + dz));
            if (!g.aside(f, x, z, s.y + step, s.y + tall, WIDE)) return true;
            boolean met = i > 0 || f.px != 0 || f.pz != 0;
            x = f.x;
            z = f.z;
            double wx, wz;
            boolean held = g.under(f, x, z, s.y + step + SLACK, s.ground ? s.y - DOWN : s.y, FOOT);
            if (held && f.steep && f.height > s.y + 1e-3 && s.stuck < STUCK && !over(g, f, x, z, dx, dz, s.y, step)) {
                // too steep to go up: as a wall
                double l = Math.sqrt(f.nx * f.nx + f.nz * f.nz);
                wx = f.nx / l;
                wz = f.nz / l;
            } else {
                // room for the head, with the feet where they will be?
                double feet = held ? f.height : s.y, deep = g.deep(f, x, z, feet + step, feet + tall, WIDE);
                wx = f.px;
                wz = f.pz;
                if (deep <= SLACK || deep <= g.deep(f, s.x, s.z, s.y + step, s.y + tall, WIDE) + 1e-6) {
                    s.x = x;
                    s.z = z;
                    return met;
                }
                // (else along the edge of where there is none)
            }
            double into = dx * wx + dz * wz;
            if (into > -1e-9) return true;
            dx -= into * wx * 1.0001;
            dz -= into * wz * 1.0001;
        }
        return true;
    }

    /** Whether something steep at (x, z) is only a bump on the way along (dx, dz): a stride on, it is no higher than a step. */
    private static boolean over(Ground g, Ground.Feel f, double x, double z, double dx, double dz, double feet, double step) {
        double l = Math.sqrt(dx * dx + dz * dz);
        return l > 1e-7 && g.top(f, x + dx / l * 0.4, z + dz / l * 0.4, feet + 1.6, FOOT) <= feet + step;
    }

    /** Up or down by {@code dy}, onto the ground and along it, having come (mx, mz). False: there is no room for the head. */
    private static boolean upright(Ground g, Ground.Feel f, Body s, double dy, double tall, double mx, double mz) {
        if (s.ground) {
            if (!g.under(f, s.x, s.z, s.y + STEP + SLACK, s.y - DOWN, FOOT)) {
                s.ground = false;
                s.vy = 0;
                return true;
            }
            double h = f.height;
            boolean slips = f.steep && s.stuck < STUCK && !over(g, f, s.x, s.z, mx, mz, s.y, STEP);
            if (h > s.y + 1e-6 && !fits(g, f, s, h, STEP, tall)) return false;
            s.y = h;
            s.vy = 0;
            if (slips) s.ground = false;
            return true;
        }
        double y = s.y + dy;
        if (dy > 0) {
            double roof = g.roof(f, s.x, s.z, s.y + tall - 0.25, 0.25);
            if (y + tall > roof) {
                y = Math.max(s.y, roof - tall);
                s.vy = 0;
            }
            if (g.under(f, s.x, s.z, y + AIR_STEP + SLACK, y, FOOT)) {
                // a hillside that rises faster than one does
                y = f.height;
                if (!fits(g, f, s, y, AIR_STEP, tall)) return false;
            }
            s.y = y;
            return true;
        }
        if (!g.under(f, s.x, s.z, s.y + (s.dash > 0 ? STEP : AIR_STEP) + SLACK, y, FOOT)) {
            s.y = y;
            return true;
        }
        double h = f.height;
        if (h > s.y + 1e-6 && !fits(g, f, s, h, AIR_STEP, tall)) return false;
        s.y = h;
        if (s.dash > 0) return true;
        if (!f.steep) {
            s.vy = 0;
            s.ground = true;
            return true;
        }
        // down along it
        double into = s.vx * f.nx + s.vy * f.ny + s.vz * f.nz;
        if (into < 0) {
            s.vx -= into * f.nx;
            s.vy -= into * f.ny;
            s.vz -= into * f.nz;
        }
        return true;
    }

    /** Whether there is room for {@code s} with their feet at {@code y} instead, or no less than there is now. */
    private static boolean fits(Ground g, Ground.Feel f, Body s, double y, double step, double tall) {
        double deep = g.deep(f, s.x, s.z, y + step, y + tall, WIDE);
        return deep <= SLACK || deep <= g.deep(f, s.x, s.z, s.y + step, s.y + tall, WIDE) + 1e-6;
    }

    /**
     * Pushing along (dx, dz) against something no more than {@link #CLIMB} high from where one last stood, with room on top of
     * it: begin to pull oneself up. {@code near}: how far away it may still be.
     */
    private static boolean ledge(Ground g, Ground.Feel f, Body s, double dx, double dz, double near) {
        double step = s.ground ? STEP : AIR_STEP;
        g.aside(f, s.x + dx * near, s.z + dz * near, s.y + step, s.y + s.tall(), WIDE);
        double wx = -f.px, wz = -f.pz;
        if (wx == 0 && wz == 0) {
            // not a wall; a slope too steep to walk up?
            if (!g.under(f, s.x + dx * (near + 0.1), s.z + dz * (near + 0.1), s.y + step, s.y - 0.05, FOOT) || !f.steep) return false;
            double l = Math.sqrt(f.nx * f.nx + f.nz * f.nz);
            wx = -f.nx / l;
            wz = -f.nz / l;
        }
        return wx * dx + wz * dz >= 0.35 && up(g, f, s, wx, wz, step, false);
    }

    /** ... up onto what stands the way (wx, wz), if there is anything not too high; {@code steep}: even if one cannot stay up there. */
    private static boolean up(Ground g, Ground.Feel f, Body s, double wx, double wz, double step, boolean steep) {
        // (whoever is wedged in has less room than they need already, and gets by with it)
        double most = Math.min(s.y, s.stood) + CLIMB + 0.03, less = steep ? Math.min(0.17, g.deep(f, s.x, s.z, s.y + step, s.y + LOW, WIDE) + SLACK) : SLACK;
        for (double in : IN) {
            double x = s.x + wx * in, z = s.z + wz * in;
            if (x < g.minX + WIDE || x > g.maxX - WIDE || z < g.minZ + WIDE || z > g.maxZ - WIDE) return false;
            if (!g.under(f, x, z, most, s.y + step, FOOT) || f.steep && !steep) continue;
            double top = f.height;
            // room above oneself, room up there, and nothing in between
            boolean room = g.free(f, s.x, s.z, s.y + step, top + LOW, WIDE, less) && g.free(f, x, z, top + STEP, top + LOW, WIDE, SLACK);
            for (double d = in - WIDE; d > 0 && room; d -= WIDE) room = g.free(f, s.x + wx * d, s.z + wz * d, top + STEP, top + LOW, WIDE, less);
            if (!room) continue;
            to(s, x, top, z, 0.2 + 0.2 * (top - s.y));
            s.crouching = true;
            return true;
        }
        return false;
    }

    /** Be on one's way to (x, y, z), whatever is in between, and there in {@code seconds}. */
    private static void to(Body s, double x, double y, double z, double seconds) {
        s.climb = 1;
        s.climbs = (int) Math.round(seconds * RATE);
        s.fromX = s.x;
        s.fromY = s.y;
        s.fromZ = s.z;
        s.toX = x;
        s.toY = y;
        s.toZ = z;
        s.vx = s.vy = s.vz = 0;
        s.ground = s.sprinting = false;
        s.dash = s.slide = s.leap = s.air = s.stuck = s.press = 0;
        s.dashes = DASHES;
    }

    /**
     * Sideways through a gap too narrow for the shoulders, to where there is room for them again: the way one pushes, or nearly so. Whoever has slipped
     * in deeper than one could walk in gets by with the room they have; and whoever hangs in it, above the ground, comes out of it at that height.
     */
    private static boolean squeeze(Ground g, Ground.Feel f, Body s, double dx, double dz) {
        double tall = s.tall(), in = g.deep(f, s.x, s.z, s.y + STEP, s.y + tall, WIDE);
        boolean deep = in > WIDE - SLIM, hangs = s.stuck >= STUCK;
        for (int i = 0; i < 5; i++) {
            double turn = (i + 1) / 2 * (i % 2 == 0 ? 0.35 : -0.35), c = StrictMath.cos(turn), n = StrictMath.sin(turn), wx = dx * c - dz * n, wz = dz * c + dx * n;
            for (int k = 1; k * 0.05 <= THROUGH; k++) {
                double on = k * 0.05, x = s.x + wx * on, z = s.z + wz * on;
                if (x < g.minX + WIDE || x > g.maxX - WIDE || z < g.minZ + WIDE || z > g.maxZ - WIDE) break;
                // (looked at so often that nobody gets through a wall, however thin it is)
                if (!g.free(f, x, z, s.y + STEP, s.y + tall, deep ? WIDE : SLIM, deep ? Math.min(WEDGED, in + SLACK) : 0)) break;
                if (on < 0.25) continue;
                boolean stands = g.under(f, x, z, s.y + STEP + SLACK, s.y - DOWN, FOOT);
                if (stands ? f.steep : !hangs) continue;
                double h = stands ? f.height : s.y;
                if (!g.free(f, x, z, h + STEP, h + tall, WIDE, SLACK)) continue;
                to(s, x, h, z, 0.15 + 0.25 * on);
                return true;
            }
        }
        return false;
    }

    /** Over what is in the way, though one cannot stay up there: whoever got in between things that way gets out that way too. */
    private static boolean over(Ground g, Ground.Feel f, Body s, double dx, double dz) {
        for (int i = 0; i < 5; i++) {
            double turn = (i + 1) / 2 * (i % 2 == 0 ? 0.35 : -0.35), c = StrictMath.cos(turn), n = StrictMath.sin(turn);
            if (up(g, f, s, dx * c - dz * n, dz * c + dx * n, s.ground ? STEP : AIR_STEP, true)) return true;
        }
        return false;
    }

    /** The next tick of pulling oneself up: first up, then in over the edge. */
    private static void climb(Body s, Keys in) {
        double a = Math.min(1, ++s.climb / (double) s.climbs), up = Math.min(1, a / 0.75), over = Math.max(0, (a - 0.45) / 0.55);
        up = 1 - (1 - up) * (1 - up);
        over = over * over * (3 - 2 * over);
        s.x = s.fromX + (s.toX - s.fromX) * over;
        s.y = s.fromY + (s.toY - s.fromY) * up;
        s.z = s.fromZ + (s.toZ - s.fromZ) * over;
        s.leap = s.duck = 0;
        if (s.climb < s.climbs) return;
        // on top: on one's way, if one pushes on
        double wx = s.toX - s.fromX, wz = s.toZ - s.fromZ, l = Math.sqrt(wx * wx + wz * wz);
        double fx = StrictMath.sin(in.yaw), fz = StrictMath.cos(in.yaw), on = 0;
        if (l > 1e-6) on = Math.max(0, ((fx * in.ahead - fz * in.side) * wx + (fz * in.ahead + fx * in.side) * wz) / l);
        double v = Math.min(1, on) * (s.toY - s.fromY < 1.2 ? RUN : RUN * 0.6);
        s.vx = l > 1e-6 ? wx / l * v : 0;
        s.vz = l > 1e-6 ? wz / l * v : 0;
        s.vy = 0;
        s.climb = s.climbs = 0;
        s.ground = true;
        s.stood = s.y;
        s.air = 0;
    }
}
