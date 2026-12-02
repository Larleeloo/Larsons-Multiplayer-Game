package com.larsons.game.net;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One TCP connection, framed as the {@link Protocol} says: a thread reads
 * whole frames and hands each to the {@link Listener}; another writes what
 * {@link #send} queued, so a slow network never holds up the caller (the
 * host's simulation, the game's frame). A peer that falls too far behind -
 * its queue past {@link #MAX_QUEUED} frames - is cut off rather than let
 * the host's memory grow.
 */
public final class Link {

    /** Frames that may wait to be written before the link is given up as too slow. */
    static final int MAX_QUEUED = 2048;
    private static final byte[] CLOSE = new byte[0];

    public interface Listener {
        /** A whole frame arrived (on the link's reading thread). */
        void message(Link link, int type, byte[] body);

        /** The link is closed, once, with why. */
        void closed(Link link, String why);
    }

    private final Socket socket;
    private final Listener listener;
    private final LinkedBlockingQueue<byte[]> outbox = new LinkedBlockingQueue<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    final AtomicLong bytesIn = new AtomicLong(), bytesOut = new AtomicLong();
    /** When anything last arrived, System.nanoTime(). */
    volatile long lastHeard = System.nanoTime();
    /** Anything the owner wants to keep with the link (the host's player). */
    volatile Object owner;

    public Link(Socket socket, Listener listener) throws IOException {
        this.socket = socket;
        this.listener = listener;
        socket.setTcpNoDelay(true);
        socket.setKeepAlive(true);
    }

    public void start(String name) {
        Thread.ofVirtual().name(name + "-read").start(this::readLoop);
        Thread.ofVirtual().name(name + "-write").start(this::writeLoop);
    }

    private void readLoop() {
        try (InputStream raw = socket.getInputStream()) {
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(raw, 16 * 1024));
            while (!closed.get()) {
                int n = in.readUnsignedShort();
                if (n < 1 || n > Protocol.MAX_FRAME) {
                    close("sent a message of " + n + " bytes");
                    return;
                }
                int type = in.readUnsignedByte();
                byte[] body = new byte[n - 1];
                in.readFully(body);
                bytesIn.addAndGet(n + 2);
                lastHeard = System.nanoTime();
                listener.message(this, type, body);
            }
        } catch (EOFException e) {
            close("closed the connection");
        } catch (SocketException e) {
            close(closed.get() ? "closed" : "connection lost (" + e.getMessage() + ")");
        } catch (IOException | RuntimeException e) {
            close("connection error: " + e.getMessage());
        }
    }

    private void writeLoop() {
        try {
            OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 16 * 1024);
            while (true) {
                byte[] f = outbox.take();
                if (f == CLOSE) break;
                out.write(f);
                bytesOut.addAndGet(f.length);
                // whatever else is waiting goes in the same flush
                byte[] more;
                while ((more = outbox.poll()) != null) {
                    if (more == CLOSE) {
                        out.flush();
                        return;
                    }
                    out.write(more);
                    bytesOut.addAndGet(more.length);
                }
                out.flush();
            }
            out.flush();
        } catch (IOException e) {
            close("connection lost (" + e.getMessage() + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Queue a frame ({@link Protocol#frame}) to be written. */
    public void send(byte[] frame) {
        if (closed.get()) return;
        if (outbox.size() > MAX_QUEUED) {
            close("fell too far behind");
            return;
        }
        outbox.add(frame);
    }

    /** Write what is queued, then close. */
    public void closeAfterSending(String why) {
        if (closed.get()) return;
        outbox.add(CLOSE);
        Thread.ofVirtual().start(() -> {
            try {
                // give the last frames (a goodbye) a moment to go
                for (int i = 0; i < 50 && !outbox.isEmpty(); i++) Thread.sleep(10);
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            close(why);
        });
    }

    public void close(String why) {
        if (!closed.compareAndSet(false, true)) return;
        outbox.clear();
        outbox.add(CLOSE);
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
        listener.closed(this, why);
    }

    public boolean isClosed() {
        return closed.get();
    }

    /** Frames waiting to be written (a snapshot is not worth queueing behind many). */
    public int queued() {
        return outbox.size();
    }

    /**
     * The address at the other end: for the host's checks while the
     * connection is open (a ban, too many from one place), never to be
     * written down - see {@link Server}'s note on addresses.
     */
    public java.net.InetAddress remoteAddress() {
        return socket.getInetAddress();
    }

    public long bytesIn() {
        return bytesIn.get();
    }

    public long bytesOut() {
        return bytesOut.get();
    }
}
