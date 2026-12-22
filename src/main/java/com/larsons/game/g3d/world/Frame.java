package com.larsons.game.g3d.world;

import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL33C.*;

/** The numbers of one frame every shader reads ({@link Glsl#FRAME}, in the same order), and the buffer they go to the card in. */
final class Frame implements AutoCloseable {

    final float[] viewProj = new float[16], view = new float[16], lastViewProj = new float[16],
            invViewProj = new float[16];
    final float[] eye = new float[4], screen = new float[4], clip = new float[4], cellGrid = new float[4],
            probeFrom = new float[4], probeStep = new float[4], probeGrid = new float[4], fogThick = new float[4],
            fogColour = new float[4], fogGrid = new float[4], fogMore = new float[4], moonWay = new float[4],
            moonColour = new float[4], moonCone = new float[4], sky = new float[4], skyColour = new float[4],
            ahead = new float[4], weather = new float[4];
    final float[] moonMap = new float[16], movesMap = new float[16], nearMap = new float[16], farMovesMap = new float[16];
    final float[] moonBox = new float[4], movesBox = new float[4], nearBox = new float[4], farMovesBox = new float[4], moonMore = new float[4],
            shadowMap = new float[4];
    final float[] steady = new float[16], grain = new float[4];

    private final float[][] all = {viewProj, view, lastViewProj, invViewProj, eye, screen, clip, cellGrid, probeFrom,
            probeStep, probeGrid, fogThick, fogColour, fogGrid, fogMore, moonWay, moonColour, moonCone, sky, skyColour,
            ahead, weather, moonMap, moonBox, movesMap, movesBox, nearMap, nearBox, farMovesMap, farMovesBox, moonMore, shadowMap, steady, grain};
    private final FloatBuffer data;
    private final int buffer;

    Frame() {
        int n = 0;
        for (float[] a : all) n += a.length;
        data = MemoryUtil.memAllocFloat(n);
        buffer = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, buffer);
        glBufferData(GL_UNIFORM_BUFFER, n * 4L, GL_DYNAMIC_DRAW);
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
    }

    static void set(float[] to, double a, double b, double c, double d) {
        to[0] = (float) a;
        to[1] = (float) b;
        to[2] = (float) c;
        to[3] = (float) d;
    }

    /** To the card, and bound where every program looks for them. */
    void send() {
        data.clear();
        for (float[] a : all) data.put(a);
        data.flip();
        glBindBuffer(GL_UNIFORM_BUFFER, buffer);
        glBufferData(GL_UNIFORM_BUFFER, data, GL_DYNAMIC_DRAW);
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
        glBindBufferBase(GL_UNIFORM_BUFFER, Glsl.FRAME_BLOCK, buffer);
    }

    @Override
    public void close() {
        glDeleteBuffers(buffer);
        MemoryUtil.memFree(data);
    }
}
