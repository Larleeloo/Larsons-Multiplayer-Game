package com.larsons.game.input;

import org.lwjgl.BufferUtils;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.SharedLibrary;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * The controller's shaking. The window library has none, so on Windows it is asked of XInput, which Xbox controllers answer to
 * (and any that Steam passes off as one). Elsewhere, and with other controllers, nothing shakes and nothing goes wrong.
 *
 * <p>Whoever wants a shake asks for it and goes on ({@link #shake}): it is done on a thread of its own, for Windows can take
 * milliseconds to say that there is no controller where it looked for one.
 */
public final class Rumble implements AutoCloseable {

    /** What moves the motors: XInput, or a test. */
    interface Motors {
        /** Whether there is a controller in place {@code slot}, 0 to 3: a number that is another each time something on it moved; -1: none. */
        long moved(int slot);

        /** Its heavy motor and its light one, 0 to 1 each. */
        void set(int slot, double heavy, double light);
    }

    private static final int SLOTS = 4;
    /** The controller in use is looked for again when it has been still for so long, ns. */
    private static final long LOOKS = 2_000_000_000L;
    /** The motors are set anew so often while they run, ms. */
    private static final long STEP = 12;

    private record Shake(double heavy, double light, long from, long until) {
        /** Full at first, then dying away. */
        double at(long now) {
            double t = (now - from) / (double) Math.max(1, until - from);
            return t >= 1 ? 0 : t < 0.4 ? 1 : (1 - t) / 0.6;
        }
    }

    private final Motors motors;
    private final List<Shake> shakes = new ArrayList<>();
    private double strength = 1;
    private boolean closed;
    private final long[] moves = {-1, -1, -1, -1};
    private int slot = -1;
    private Thread thread;

    /** With this computer's controllers. */
    public Rumble() {
        this(XInput.load());
    }

    Rumble(Motors motors) {
        this.motors = motors;
        if (motors == null) return;
        thread = new Thread(this::run, "rumble");
        thread.setDaemon(true);
        thread.start();
    }

    /** Whether a controller can be made to shake on this computer at all. */
    public boolean there() {
        return motors != null;
    }

    /** How strongly everything shakes, 0 (not at all) to 1. */
    public synchronized void strength(double k) {
        strength = Math.max(0, Math.min(1, k));
    }

    /** Shake for {@code seconds}, dying away: the heavy motor's slow throb and the light one's quick buzz, 0 to 1 each. */
    public synchronized void shake(double heavy, double light, double seconds) {
        if (motors == null || closed || strength <= 0 || shakes.size() > 40) return;
        long now = System.nanoTime();
        shakes.add(new Shake(heavy, light, now, now + (long) (seconds * 1e9)));
        notifyAll();
    }

    /** Still at once. */
    public synchronized void still() {
        if (shakes.isEmpty()) return;
        shakes.clear();
        notifyAll();
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
            shakes.clear();
            notifyAll();
        }
        // (it is not to go on shaking when the game is gone: a moment for the thread to say so)
        try {
            if (thread != null) thread.join(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- on its own thread

    private void run() {
        double heavy = 0, light = 0;
        long looked = Long.MIN_VALUE / 2;
        try {
            while (true) {
                double h = 0, l = 0;
                boolean over;
                synchronized (this) {
                    while (shakes.isEmpty() && heavy == 0 && light == 0 && !closed) wait();
                    long now = System.nanoTime();
                    shakes.removeIf(s -> s.until <= now);
                    for (Shake s : shakes) {
                        h = Math.max(h, s.heavy * s.at(now) * strength);
                        l = Math.max(l, s.light * s.at(now) * strength);
                    }
                    over = closed;
                }
                if (h != heavy || l != light) {
                    if (heavy == 0 && light == 0 && System.nanoTime() - looked > LOOKS) {
                        look();
                        looked = System.nanoTime();
                    }
                    if (slot >= 0) motors.set(slot, h, l);
                    heavy = h;
                    light = l;
                }
                if (over) return;
                synchronized (this) {
                    if (!closed && (heavy != 0 || light != 0)) wait(STEP);
                }
            }
        } catch (InterruptedException e) {
            // the end
        } catch (RuntimeException | LinkageError e) {
            System.err.println("[rumble] given up: " + e);
        }
    }

    /** The controller in use: of those there are, the one that something was moved on since the last look. */
    private void look() {
        int best = -1;
        boolean used = false;
        for (int i = 0; i < SLOTS; i++) {
            long m = motors.moved(i);
            if (m >= 0) {
                boolean u = m != moves[i];
                if (best < 0 || u && !used) {
                    best = i;
                    used = u;
                }
            }
            moves[i] = m;
        }
        slot = best;
    }

    // ---- Windows

    /** XInput, the part of Windows that speaks to Xbox controllers. */
    static final class XInput implements Motors {
        private final long get, set;
        /** An XINPUT_STATE: a number that counts its changes, then its buttons and sticks, 16 bytes. */
        private final ByteBuffer state = BufferUtils.createByteBuffer(16);
        /** An XINPUT_VIBRATION: the heavy motor's speed and the light one's, 2 bytes each. */
        private final ByteBuffer speeds = BufferUtils.createByteBuffer(4);

        private XInput(long get, long set) {
            this.get = get;
            this.set = set;
        }

        /** The newest there is on this computer; null: none, or not Windows. */
        static XInput load() {
            return Platform.get() == Platform.WINDOWS ? load("xinput1_4", "xinput9_1_0", "xinput1_3") : null;
        }

        static XInput load(String... names) {
            for (String name : names) {
                try {
                    SharedLibrary lib = APIUtil.apiCreateLibrary(name);
                    long get = APIUtil.apiGetFunctionAddressOptional(lib, "XInputGetState"), set = APIUtil.apiGetFunctionAddressOptional(lib, "XInputSetState");
                    if (get != 0 && set != 0) return new XInput(get, set);
                    lib.free();
                } catch (LinkageError | RuntimeException e) {
                    // not this one
                }
            }
            return null;
        }

        @Override
        public long moved(int slot) {
            return JNI.invokePI(slot, MemoryUtil.memAddress(state), get) == 0 ? state.getInt(0) & 0xFFFFFFFFL : -1;
        }

        @Override
        public void set(int slot, double heavy, double light) {
            speeds.putShort(0, speed(heavy)).putShort(2, speed(light));
            JNI.invokePI(slot, MemoryUtil.memAddress(speeds), set);
        }

        private static short speed(double k) {
            return (short) Math.round(Math.max(0, Math.min(1, k)) * 65535);
        }
    }
}
