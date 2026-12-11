package com.larsons.game.g3d;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Reading glTF: here, the morph targets the characters' faces are made of. */
class GltfTest {

    /**
     * A triangle with two morph targets, as Blender may write them: one with every vertex's move stored,
     * one sparse (only the vertices it moves); the targets' names from the mesh's custom property.
     */
    @Test
    void morphTargetsAreReadWithTheirNamesDenseOrSparse() {
        ByteBuffer bin = ByteBuffer.allocate(96).order(ByteOrder.LITTLE_ENDIAN);
        float[] pos = {0, 0, 0, 1, 0, 0, 0, 1, 0};
        for (float f : pos) bin.putFloat(f);                                  // 0: positions
        bin.putShort((short) 0).putShort((short) 1).putShort((short) 2).putShort((short) 0);   // 36: indices
        float[] dense = {0, 0, 0.5f, 0, 0, 0, 0, 0, 0};
        for (float f : dense) bin.putFloat(f);                                // 44: the first target
        bin.put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);          // 80: the second's index
        bin.putFloat(0.25f).putFloat(0).putFloat(-1);                         // 84: and its value
        String json = """
                {"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],
                 "nodes":[{"name":"face","mesh":0}],
                 "meshes":[{"name":"face","extras":{"targetNames":["Nose_01_Classic","Jaw_02_Broad"]},
                   "primitives":[{"attributes":{"POSITION":0},"indices":1,
                     "targets":[{"POSITION":2},{"POSITION":3}]}]}],
                 "buffers":[{"byteLength":96}],
                 "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36},{"buffer":0,"byteOffset":36,"byteLength":6},
                   {"buffer":0,"byteOffset":44,"byteLength":36},{"buffer":0,"byteOffset":80,"byteLength":1},
                   {"buffer":0,"byteOffset":84,"byteLength":12}],
                 "accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"},
                   {"bufferView":1,"componentType":5123,"count":3,"type":"SCALAR"},
                   {"bufferView":2,"componentType":5126,"count":3,"type":"VEC3"},
                   {"componentType":5126,"count":3,"type":"VEC3",
                    "sparse":{"count":1,"indices":{"bufferView":3,"componentType":5121},"values":{"bufferView":4}}}]}
                """;
        Gltf g = Gltf.parse(glb(json, bin.array()));
        Gltf.Mesh mesh = g.meshes.get(0);
        assertEquals(List.of("Nose_01_Classic", "Jaw_02_Broad"), mesh.targetNames);
        Gltf.Primitive p = mesh.primitives.get(0);
        assertEquals(2, p.targetPositions.length);
        assertArrayEquals(dense, p.targetPositions[0]);
        assertArrayEquals(new float[]{0, 0, 0, 0, 0, 0, 0.25f, 0, -1}, p.targetPositions[1], "only the third vertex moves");
        assertNull(p.targetNormals[0], "no normals given");
    }

    private static byte[] glb(String json, byte[] bin) {
        byte[] j = json.getBytes(StandardCharsets.UTF_8);
        int jl = (j.length + 3) / 4 * 4;
        ByteBuffer b = ByteBuffer.allocate(12 + 8 + jl + 8 + bin.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0x46546C67).putInt(2).putInt(b.capacity());
        b.putInt(jl).putInt(0x4E4F534A).put(j);
        for (int i = j.length; i < jl; i++) b.put((byte) ' ');
        b.putInt(bin.length).putInt(0x004E4942).put(bin);
        return b.array();
    }
}
