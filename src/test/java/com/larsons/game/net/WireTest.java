package com.larsons.game.net;

import com.larsons.game.lobby.PlayerInput;
import com.larsons.game.lobby.PlayerState;
import com.larsons.game.lobby.World;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WireTest {

    @Test
    void numbersAndStringsRoundTrip() {
        Wire.Writer w = new Wire.Writer(4)
                .u8(200).bool(true).i16(-12345).i32(0xCAFEBABE).i64(-1234567890123L).f32(3.25f)
                .str("héllo ✓", 64).str(null, 8);
        Wire.Reader r = new Wire.Reader(w.toBytes());
        assertEquals(200, r.u8());
        assertTrue(r.bool());
        assertEquals(-12345, r.i16());
        assertEquals(0xCAFEBABE, r.i32());
        assertEquals(-1234567890123L, r.i64());
        assertEquals(3.25f, r.f32());
        assertEquals("héllo ✓", r.str(64));
        assertEquals("", r.str(8));
        assertEquals(0, r.remaining());
    }

    @Test
    void aStringIsCutBetweenCharacters() {
        byte[] b = Wire.utf8("aé✓", 4);         // a(1) é(2) ✓(3): only "aé" fits in 4
        assertEquals("aé", new String(b, java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void aShortOrHostilePacketIsMalformed() {
        assertThrows(Wire.Malformed.class, () -> new Wire.Reader(new byte[]{1, 2, 3}).i32());
        byte[] longString = new Wire.Writer().str("x".repeat(50), 100).toBytes();
        assertThrows(Wire.Malformed.class, () -> new Wire.Reader(longString).str(10));
        byte[] nan = new Wire.Writer().f32(Float.NaN).toBytes();
        assertThrows(Wire.Malformed.class, () -> new Wire.Reader(nan).f32());
    }

    @Test
    void anglesSurviveTheTripExactly() {
        for (double a = -7; a < 7; a += 0.137) {
            float once = (float) Wire.unpackAngle(Wire.packAngle(a));
            float twice = (float) Wire.unpackAngle(Wire.packAngle(once));
            assertEquals(once, twice, "angle " + a);
            float p = (float) Wire.unpackPitch((short) Wire.packPitch(a / 5));
            assertEquals(p, (float) Wire.unpackPitch((short) Wire.packPitch(p)));
        }
    }

    @Test
    void anInputIsTheSameOnBothSides() {
        PlayerInput in = new PlayerInput();
        in.seq = 77;
        in.moveX = -0.33f;
        in.moveZ = 0.9f;
        in.yaw = 2.5f;
        in.pitch = -0.4f;
        in.buttons = PlayerInput.JUMP | PlayerInput.SPRINT;
        in.emote = 3;
        Wire.Writer w = new Wire.Writer();
        in.write(w);
        assertEquals(PlayerInput.BYTES, w.length());
        PlayerInput back = PlayerInput.read(new Wire.Reader(w.toBytes()));
        PlayerInput q = new PlayerInput(in).quantize();
        assertEquals(q.moveX, back.moveX);
        assertEquals(q.moveZ, back.moveZ);
        assertEquals(q.yaw, back.yaw);
        assertEquals(q.pitch, back.pitch);
        assertEquals(q.buttons, back.buttons);
        assertEquals(q.emote, back.emote);
        assertEquals(77, back.seq);
    }

    @Test
    void aStateIsTheSameOnBothSides() {
        PlayerState s = new PlayerState();
        s.x = 1.23456789;
        s.y = 0.3;
        s.z = -4.5;
        s.vx = 2.2;
        s.vy = -1;
        s.vz = 0.1;
        s.yaw = 1.1f;
        s.pitch = 0.2f;
        s.crouching = true;
        s.lastButtons = 5;
        s.emote = 2;
        s.emoteSeq = 9;
        s.emoteLeft = 1.23456;
        s.quantize();
        Wire.Writer w = new Wire.Writer();
        s.write(w);
        assertEquals(PlayerState.BYTES, w.length());
        PlayerState back = PlayerState.read(new Wire.Reader(w.toBytes()));
        assertEquals(s.x, back.x);
        assertEquals(s.y, back.y);
        assertEquals(s.z, back.z);
        assertEquals(s.vx, back.vx);
        assertEquals(s.yaw, back.yaw);
        assertEquals(s.pitch, back.pitch);
        assertEquals(s.flags(), back.flags());
        assertEquals(s.emoteLeft, back.emoteLeft);
        assertEquals(9, back.emoteSeq);
    }

    @Test
    void messagesRoundTrip() {
        var hello = new Protocol.Hello(Protocol.MAGIC, Protocol.VERSION, "Sam", "body=masculine", "0.1.0");
        byte[] f = hello.encode();
        assertEquals(Protocol.C_HELLO, f[2]);
        var back = Protocol.Hello.decode(new Wire.Reader(f, 3, f.length - 3));
        assertEquals(hello, back);

        var welcome = new Protocol.Welcome(3, 42, 60, 30, "Arcade", "Hi",
                List.of(new Protocol.Member(1, "A", "body=feminine"), new Protocol.Member(3, "B", "")));
        f = welcome.encode();
        assertEquals(welcome, Protocol.Welcome.decode(new Wire.Reader(f, 3, f.length - 3)));
    }

    @Test
    void theRoomTravelsNumberForNumber() {
        World w = World.fallback();
        World q = w.quantized();
        assertEquals(w.boxes().size(), q.boxes().size());
        assertEquals(w.spawns().size(), q.spawns().size());
        assertEquals(w.usables().get(2).label(), q.usables().get(2).label());
        // a second trip changes nothing: the host's copy is exactly what the players get
        World again = q.quantized();
        assertEquals(q.boxes(), again.boxes());
        assertEquals(q.spawns(), again.spawns());
        assertEquals(q.usables(), again.usables());
    }

    @Test
    void namesAndChatAreCleaned() {
        assertEquals("Sam the 2nd", Protocol.cleanName("  Sam   the\t2nd!!  "));
        assertEquals("Player", Protocol.cleanName("<<>>"));
        assertTrue(Protocol.cleanName("x".repeat(50)).length() <= Protocol.MAX_NAME);
        assertEquals("hi there", Protocol.cleanChat("hi\u0000 there\n"));
        assertTrue(Protocol.validPort(7777));
        assertFalse(Protocol.validPort(80));
        assertFalse(Protocol.validPort(12345));
    }

    @Test
    void addressesAreReadLeniently() {
        assertEquals(new Addresses.Target("203.0.113.7", 7777), Addresses.parse("203.0.113.7", 7777));
        assertEquals(new Addresses.Target("203.0.113.7", 4242), Addresses.parse(" 203.0.113.7:4242 ", 7777));
        assertEquals(new Addresses.Target("arcade.example.net", 5000), Addresses.parse("arcade.example.net:5000", 7777));
        assertEquals(new Addresses.Target("2001:db8::1", 7777), Addresses.parse("2001:db8::1", 7777));
        assertEquals(new Addresses.Target("2001:db8::1", 9000), Addresses.parse("[2001:db8::1]:9000", 7777));
        assertThrows(IllegalArgumentException.class, () -> Addresses.parse("", 7777));
        assertThrows(IllegalArgumentException.class, () -> Addresses.parse("host:port", 7777));
        assertThrows(IllegalArgumentException.class, () -> Addresses.parse("a b c", 7777));
    }
}
