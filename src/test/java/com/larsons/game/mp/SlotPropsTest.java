package com.larsons.game.mp;

import com.larsons.game.casino.Reels;
import com.larsons.game.casino.Slots;
import com.larsons.game.g3d.Gltf;
import com.larsons.game.g3d.M4;
import com.larsons.game.lobby.World;
import com.larsons.game.net.Protocol;
import com.larsons.game.net.Session;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * What the game draws of a slot machine besides its panel: each symbol's tile on its reel's drum ({@code
 * poker_props.glb}, 3D-Modeling's {@code casino_props.py}), turned where the host's spin has it - kept to the host's
 * clock, landing on the stops the host paid, so the reels show in the window what the lines drawn over them won.
 */
class SlotPropsTest {

    static final Path PROPS = Path.of("assets", "models", "poker_props.glb");
    /** A machine used from (0, 6.05) facing +z: it stands at (0, 7.0), its front toward its stool. */
    static final World.Usable MACHINE = new World.Usable("casino", "slots_01", "Slot machine 1 (777)", 0, 0, 6.05,
            0.75, 0);

    @Test
    void everySymbolHasItsTileOnTheDrumFromItsOwnPicture() throws IOException {
        Gltf g = Gltf.load(PROPS);
        int cols = 4, rows = 5;
        for (int sym = 0; sym <= Reels.SYMBOLS; sym++) {
            String name = sym == Reels.BLUR ? "slot_blur" : "slot_symbol_" + sym;
            int n = g.node(name);
            assertTrue(n >= 0, "no " + name + " in poker_props.glb");
            Gltf.Node node = g.nodes.get(n);
            assertTrue(node.mesh >= 0, name + " has no mesh");
            float[] w = g.worldMatrix(n);
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            // its picture: its own cell of slot_symbols.png (as the panel's icons have it), upright, not mirrored
            int col = sym % cols, row = sym / cols;
            for (Gltf.Primitive p : g.meshes.get(node.mesh).primitives) {
                Gltf.Material mat = g.materials.get(p.material);
                assertTrue(mat.baseColorTexture >= 0, name + ": textured");
                assertEquals("slot_symbols", g.images.get(g.textures.get(mat.baseColorTexture).image()).name(), name);
                double topV = 0, footV = 0, leftU = 0, rightU = 0, top = -9, foot = 9, left = 9, right = -9;
                for (int v = 0; v < p.vertexCount; v++) {
                    float[] q = M4.transform(w, p.positions[v * 3], p.positions[v * 3 + 1], p.positions[v * 3 + 2]);
                    assertEquals(SlotProps.DRUM, Math.hypot(q[1], q[2]), 0.002, name + ": on the drum");
                    double a = Math.atan2(q[1], q[2]);
                    lo = Math.min(lo, a);
                    hi = Math.max(hi, a);
                    // (narrower than the opening it shows through)
                    assertTrue(Math.abs(q[0]) < SlotProps.OPEN_W / 2, name + ": " + q[0] + " across");
                    double u = p.uvs[v * 2], t = p.uvs[v * 2 + 1];
                    assertTrue(u > (double) col / cols && u < (col + 1.0) / cols, name + ": u " + u);
                    assertTrue(t > (double) row / rows && t < (row + 1.0) / rows, name + ": v " + t);
                    if (a > top) { top = a; topV = t; }
                    if (a < foot) { foot = a; footV = t; }
                    if (q[0] < left) { left = q[0]; leftU = u; }
                    if (q[0] > right) { right = q[0]; rightU = u; }
                }
                assertTrue(topV < footV, name + ": its picture's top at the top");
                assertTrue(leftU < rightU, name + ": its picture's left at the left");
            }
            // one stop of the strip: from half a step below facing straight out to half a step above
            assertEquals(-SlotProps.STEP / 2, lo, 1e-3, name);
            assertEquals(SlotProps.STEP / 2, hi, 1e-3, name);
        }
    }

    @Test
    void theReelsTurnBehindTheirOpeningsReadingLeftToRightFromTheStool() {
        SlotProps.Place p = SlotProps.place(MACHINE);
        assertEquals(0, p.x(), 1e-9);
        assertEquals(7.0, p.z(), 1e-9);
        // the player on its stool faces +z: their right is -x
        double rightX = -Math.cos(MACHINE.facing()), rightZ = Math.sin(MACHINE.facing());
        double[] first = SlotProps.cell(MACHINE, 0, 1), last = SlotProps.cell(MACHINE, 2, 1);
        assertTrue((last[0] - first[0]) * rightX + (last[2] - first[2]) * rightZ > 0.25, "the first reel on the left");
        for (int r = 0; r < Reels.REELS; r++) {
            for (int row = 0; row < Reels.ROWS; row++) {
                double[] c = SlotProps.cell(MACHINE, r, row);
                // in the machine's own axes: across, up, out
                double across = (c[0] - p.x()) * p.rx() + (c[2] - p.z()) * p.rz();
                double out = (c[0] - p.x()) * p.fx() + (c[2] - p.z()) * p.fz();
                assertEquals(SlotProps.REEL_X[r], across, 1e-9);
                assertTrue(c[1] > SlotProps.OPEN_Y0 && c[1] < SlotProps.OPEN_Y1, "row " + row + " in the window: " + c[1]);
                assertTrue(out > 0 && out < SlotProps.BEZEL_Z, "behind the bezel: " + out);
                if (row > 0) assertTrue(c[1] < SlotProps.cell(MACHINE, r, row - 1)[1], "the top row first");
            }
            // each opening wider than its reel's tiles, and the reels' openings side by side, not overlapping
            double[] l = SlotProps.opening(MACHINE, r, -1, true), rt = SlotProps.opening(MACHINE, r, 1, false);
            assertEquals(SlotProps.OPEN_W, Math.hypot(rt[0] - l[0], rt[2] - l[2]), 1e-9);
            assertEquals(SlotProps.OPEN_Y1 - SlotProps.OPEN_Y0, l[1] - rt[1], 1e-9);
        }
        assertTrue(SlotProps.REEL_X[1] - SlotProps.REEL_X[0] > SlotProps.OPEN_W);
        // each line's number tabs: left of the first reel's opening and right of the last's, on the bezel
        for (int line = 0; line < Reels.LINES; line++) {
            double[] a = SlotProps.tab(MACHINE, line, -1), b = SlotProps.tab(MACHINE, line, 1);
            double ax = (a[0] - p.x()) * p.rx() + (a[2] - p.z()) * p.rz(), bx = (b[0] - p.x()) * p.rx() + (b[2] - p.z()) * p.rz();
            assertTrue(ax < SlotProps.REEL_X[0] - SlotProps.OPEN_W / 2, "line " + line + "'s left tab: " + ax);
            assertTrue(bx > SlotProps.REEL_X[2] + SlotProps.OPEN_W / 2, "line " + line + "'s right tab: " + bx);
            // at the height of the row the line starts (ends) in
            assertEquals(SlotProps.cell(MACHINE, 0, Reels.row(line, 0))[1], a[1], 0.03, "line " + line);
            assertEquals(SlotProps.cell(MACHINE, 2, Reels.row(line, 2))[1], b[1], 0.03, "line " + line);
        }
    }

    @Test
    void theTilesDrawnInTheWindowAreTheSymbolsTheHostPaidFor() {
        // (the Jackpot theme: 20 stops round each reel; the middle reel's top row shows its last stop)
        int[] stops = {7, 0, 19};
        Reels.Theme theme = Reels.theme(1);
        ReelMotion motion = new ReelMotion();
        motion.update(heard(4, 1, new int[]{3, 3, 3}, stops, 1, 5, 99, false), 0);
        assertTrue(motion.landed());
        SlotProps.Place p = SlotProps.place(MACHINE);
        float[] m = new float[16];
        for (int r = 0; r < Reels.REELS; r++) {
            double pos = motion.reel(r).position();
            assertEquals(stops[r], pos, 1e-12);
            for (int row = 0; row < Reels.ROWS; row++) {
                // the stop Reels.shown reads there, drawn where the panel draws the lines through that row
                int stop = stops[r] + row - 1;
                assertEquals(Reels.shown(theme, stops, r, row), theme.symbol(stop));
                SlotProps.tile(m, p, r, SlotProps.turned(pos, stop));
                float[] face = M4.transform(m, 0, 0, SlotProps.DRUM);
                double[] cell = SlotProps.cell(MACHINE, r, row);
                for (int k = 0; k < 3; k++) assertEquals(cell[k], face[k], 1e-5, "reel " + r + " row " + row);
                // facing out of the machine, upright, drawn the right way round (no mirror)
                double det = m[0] * (m[5] * m[10] - m[9] * m[6]) - m[4] * (m[1] * m[10] - m[9] * m[2])
                        + m[8] * (m[1] * m[6] - m[5] * m[2]);
                assertEquals(1, det, 1e-5);
            }
        }
        // the middle row's tile faces the stool square on
        SlotProps.tile(m, p, 1, 0);
        assertEquals(p.fx(), m[8], 1e-6);
        assertEquals(p.fz(), m[10], 1e-6);
        assertEquals(1, m[5], 1e-6);
    }

    @Test
    void theReelsTurnOnTheHostsClockAndLandWhenItSays() {
        int[] from = {2, 9, 17}, stops = {5, 12, 13};
        ReelMotion motion = new ReelMotion();
        boolean teased = Reels.teased(Reels.theme(0), stops, 1);
        double length = Reels.length(teased), dt = 1 / 60.0, last = -1;
        for (double into = 0; into <= length + 0.5; into += dt) {
            boolean spinning = into < length;
            motion.update(heard(1, from, stops, 1, 5, spinning ? into : length, spinning), dt);
            assertTrue(motion.into() >= last, "never back");
            assertEquals(Math.min(into, length), motion.into(), 0.02, "with the host");
            last = motion.into();
            // (a reel that has come to its stop is sharp, settling back into it from just past it)
            for (int r = 0; r < Reels.REELS; r++) {
                if (!motion.stopped(r)) continue;
                assertEquals(0, motion.reel(r).blur(), "reel " + r);
                assertEquals(stops[r], motion.reel(r).position(), Reels.OVER + 1e-9, "reel " + r);
            }
            if (into < 2 * Reels.START_GAP - 0.02) assertEquals(from[2], motion.reel(2).position(), 1e-9, "the last reel waits its turn");
            if (into > 0.6 && into < 0.9) assertTrue(motion.reel(2).blur() > 0.5, "a blur while it spins");
        }
        assertTrue(motion.landed());
        for (int r = 0; r < Reels.REELS; r++) {
            assertEquals(stops[r], motion.reel(r).position(), 1e-12);
            assertEquals(0, motion.reel(r).blur());
        }
        assertArrayEquals(stops, motion.stops());
        assertEquals(1, motion.lines());
        assertEquals(5, motion.lineBet());
    }

    @Test
    void aSlowGameKeepsUpAndJoiningMidSpinPicksUpWhereTheHostIs() {
        int[] from = {0, 0, 0}, stops = {10, 19, 4};
        double length = Reels.length(Reels.teased(Reels.theme(0), stops, 5));
        // frames four times too slow (the frame pacer gives 0.05 s a frame while the host goes on 0.2 s)
        ReelMotion slow = new ReelMotion();
        double clock = 0, last = -1;
        for (int frame = 0; clock < length + 1; frame++) {
            boolean spinning = clock < length;
            slow.update(heard(2, from, stops, 5, 1, spinning ? clock : length, spinning), 0.05);
            assertTrue(slow.into() >= last, "never back");
            last = slow.into();
            // (give or take the moments since the host's word was "heard")
            assertTrue(slow.into() <= Math.min(clock, length) + 1e-3, "never ahead of the host");
            if (spinning) assertTrue(clock - slow.into() < 0.7, "not far behind: " + (clock - slow.into()));
            clock += 0.2;
        }
        // (the host has paid it: landed with it, a few slow frames later)
        assertTrue(slow.landed());
        // a hold-up of over a second: caught up at once
        ReelMotion held = new ReelMotion();
        held.update(heard(3, from, stops, 5, 1, 0.1, true), 0.016);
        held.update(heard(3, from, stops, 5, 1, 1.5, true), 0.016);
        assertEquals(1.5, held.into(), 0.02);
        // joining while the reels turn: from where the host is, the first reel landed, the last still spinning
        ReelMotion joined = new ReelMotion();
        joined.update(heard(7, from, stops, 5, 1, 1.3, true), 0.016);
        assertEquals(1.3, joined.into(), 0.02);
        assertTrue(joined.stopped(0) && !joined.stopped(2));
        assertEquals(stops[0], joined.reel(0).position(), 1e-12);
        // and a machine heard of after its spin: landed, showing where it stopped
        ReelMotion late = new ReelMotion();
        late.update(heard(9, from, stops, 5, 1, length, false), 0.016);
        assertTrue(late.landed());
        assertEquals(stops[2], late.reel(2).position(), 1e-12);
    }

    /**
     * Machine {@link #MACHINE}'s state as the host sends it, just heard: theme {@code theme}'s spin {@code spin} from
     * {@code from} to {@code stops} ({@code lines} lines at {@code lineBet}), {@code into} seconds into it, the reels
     * turning or landed and paid.
     */
    static Session.Slot heard(int spin, int[] from, int[] stops, int lines, long lineBet, double into,
                              boolean spinning) {
        return heard(spin, 0, from, stops, lines, lineBet, into, spinning);
    }

    static Session.Slot heard(int spin, int theme, int[] from, int[] stops, int lines, long lineBet, double into,
                              boolean spinning) {
        double length = Reels.length(Reels.teased(Reels.theme(theme), stops, lines));
        Protocol.SlotState st = new Protocol.SlotState(MACHINE.id(), MACHINE.label(), theme, 1, 10,
                (spinning ? Slots.Phase.SPINNING : Slots.Phase.IDLE).ordinal(), spinning ? length - into : 0, length,
                spin, from, stops, 5, false, 100, lineBet, lines, 0, 1, 0, "");
        return new Session.Slot(st, System.nanoTime());
    }
}
