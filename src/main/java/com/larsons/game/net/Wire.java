package com.larsons.game.net;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Bytes on the wire: a growable writer and a bounds-checked reader, both
 * big-endian (network order). Every message of the {@link Protocol} is built
 * with a {@link Writer} and taken apart with a {@link Reader}; a reader that
 * runs off the end of what arrived throws {@link Malformed}, so a cut-off or
 * hostile packet is dropped instead of being half read.
 */
public final class Wire {

    private Wire() {}

    /** A packet that is shorter than it says, or says something impossible. */
    public static final class Malformed extends RuntimeException {
        public Malformed(String why) {
            super(why);
        }
    }

    /** Builds a message. */
    public static final class Writer {
        private byte[] buf;
        private int len;

        public Writer() {
            this(64);
        }

        public Writer(int capacity) {
            buf = new byte[Math.max(8, capacity)];
        }

        private void room(int n) {
            if (len + n > buf.length) buf = Arrays.copyOf(buf, Math.max(buf.length * 2, len + n));
        }

        public Writer u8(int v) {
            room(1);
            buf[len++] = (byte) v;
            return this;
        }

        public Writer bool(boolean v) {
            return u8(v ? 1 : 0);
        }

        public Writer i16(int v) {
            room(2);
            buf[len++] = (byte) (v >> 8);
            buf[len++] = (byte) v;
            return this;
        }

        public Writer i32(int v) {
            room(4);
            buf[len++] = (byte) (v >> 24);
            buf[len++] = (byte) (v >> 16);
            buf[len++] = (byte) (v >> 8);
            buf[len++] = (byte) v;
            return this;
        }

        public Writer i64(long v) {
            i32((int) (v >> 32));
            return i32((int) v);
        }

        public Writer f32(float v) {
            return i32(Float.floatToIntBits(v));
        }

        /** A string of at most {@code max} UTF-8 bytes (cut at a character boundary), with a two-byte length. */
        public Writer str(String s, int max) {
            byte[] b = utf8(s == null ? "" : s, max);
            i16(b.length);
            room(b.length);
            System.arraycopy(b, 0, buf, len, b.length);
            len += b.length;
            return this;
        }

        /** Bytes with a two-byte length before them. */
        public Writer blob(byte[] b) {
            i16(b.length);
            return bytes(b, 0, b.length);
        }

        public Writer bytes(byte[] b, int off, int n) {
            room(n);
            System.arraycopy(b, off, buf, len, n);
            len += n;
            return this;
        }

        public int length() {
            return len;
        }

        /** Put {@code v} at {@code at} (already written), two bytes. */
        public void patch16(int at, int v) {
            buf[at] = (byte) (v >> 8);
            buf[at + 1] = (byte) v;
        }

        public byte[] array() {
            return buf;
        }

        public byte[] toBytes() {
            return Arrays.copyOf(buf, len);
        }

        public Writer reset() {
            len = 0;
            return this;
        }
    }

    /** Reads a message. */
    public static final class Reader {
        private final byte[] buf;
        private final int end;
        private int at;

        public Reader(byte[] buf) {
            this(buf, 0, buf.length);
        }

        public Reader(byte[] buf, int off, int len) {
            if (off < 0 || len < 0 || off + len > buf.length) throw new Malformed("bad slice");
            this.buf = buf;
            this.at = off;
            this.end = off + len;
        }

        private void need(int n) {
            if (at + n > end) throw new Malformed("ran off the end (" + n + " more bytes wanted, "
                    + (end - at) + " left)");
        }

        public int u8() {
            need(1);
            return buf[at++] & 0xFF;
        }

        public byte i8() {
            need(1);
            return buf[at++];
        }

        public boolean bool() {
            return u8() != 0;
        }

        public short i16() {
            need(2);
            int v = ((buf[at] & 0xFF) << 8) | (buf[at + 1] & 0xFF);
            at += 2;
            return (short) v;
        }

        public int u16() {
            return i16() & 0xFFFF;
        }

        public int i32() {
            need(4);
            int v = ((buf[at] & 0xFF) << 24) | ((buf[at + 1] & 0xFF) << 16) | ((buf[at + 2] & 0xFF) << 8)
                    | (buf[at + 3] & 0xFF);
            at += 4;
            return v;
        }

        public long i64() {
            long hi = i32() & 0xFFFFFFFFL;
            long lo = i32() & 0xFFFFFFFFL;
            return (hi << 32) | lo;
        }

        public float f32() {
            float f = Float.intBitsToFloat(i32());
            if (!Float.isFinite(f)) throw new Malformed("a number that is not finite");
            return f;
        }

        /** A string no longer than {@code max} bytes (a longer one is malformed). */
        public String str(int max) {
            int n = u16();
            if (n > max) throw new Malformed("a string of " + n + " bytes where at most " + max + " fit");
            need(n);
            String s = new String(buf, at, n, StandardCharsets.UTF_8);
            at += n;
            return s;
        }

        /** Bytes written by {@link Writer#blob}, no more than {@code max} of them. */
        public byte[] blob(int max) {
            int n = u16();
            if (n > max) throw new Malformed(n + " bytes where at most " + max + " fit");
            need(n);
            byte[] b = Arrays.copyOfRange(buf, at, at + n);
            at += n;
            return b;
        }

        public int remaining() {
            return end - at;
        }

        /** All that is left. */
        public byte[] rest() {
            byte[] b = Arrays.copyOfRange(buf, at, end);
            at = end;
            return b;
        }
    }

    /** {@code s} as UTF-8, cut to at most {@code max} bytes without splitting a character. */
    public static byte[] utf8(String s, int max) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        if (b.length <= max) return b;
        int n = max;
        // step back off a continuation byte (10xxxxxx) so the cut is between characters
        while (n > 0 && (b[n] & 0xC0) == 0x80) n--;
        return Arrays.copyOf(b, n);
    }

    /** How many bytes {@code s} takes as UTF-8. */
    public static int utf8Length(String s) {
        return s == null ? 0 : s.getBytes(StandardCharsets.UTF_8).length;
    }

    /** An angle in radians as 16 bits (a turn in 65536 steps). */
    public static int packAngle(double radians) {
        double turns = radians / (2 * Math.PI);
        turns -= Math.floor(turns);
        return (int) Math.round(turns * 65536) & 0xFFFF;
    }

    public static double unpackAngle(int packed) {
        return (packed & 0xFFFF) / 65536.0 * 2 * Math.PI;
    }

    /** A pitch in -pi/2..pi/2 as a signed 16-bit value. */
    public static int packPitch(double radians) {
        double p = Math.max(-Math.PI / 2, Math.min(Math.PI / 2, radians));
        return (int) Math.round(p / (Math.PI / 2) * 32767);
    }

    public static double unpackPitch(short packed) {
        return packed / 32767.0 * (Math.PI / 2);
    }
}
