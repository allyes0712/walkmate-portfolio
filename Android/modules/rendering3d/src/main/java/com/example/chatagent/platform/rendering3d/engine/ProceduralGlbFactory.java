package com.example.chatagent.platform.rendering3d.engine;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class ProceduralGlbFactory {

    public static byte[] createSphereGlb(
            float radius,
            int rings,
            int sectors,
            float r, float g, float b,
            float roughness,
            float metallic
    ) {
        int vertexCount = (rings + 1) * (sectors + 1);
        int indexCount = rings * sectors * 6;

        float[] positions = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        short[] indices = new short[indexCount];

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;

        int vIdx = 0;
        for (int ring = 0; ring <= rings; ring++) {
            float phi = (float) (Math.PI * ring / (float) rings);
            float sinPhi = (float) Math.sin(phi);
            float cosPhi = (float) Math.cos(phi);

            for (int sector = 0; sector <= sectors; sector++) {
                float theta = (float) (2.0 * Math.PI * sector / (float) sectors);
                float sinTheta = (float) Math.sin(theta);
                float cosTheta = (float) Math.cos(theta);

                float nx = sinPhi * cosTheta;
                float ny = cosPhi;
                float nz = sinPhi * sinTheta;

                float px = radius * nx;
                float py = radius * ny;
                float pz = radius * nz;

                positions[vIdx * 3] = px;
                positions[vIdx * 3 + 1] = py;
                positions[vIdx * 3 + 2] = pz;

                normals[vIdx * 3] = nx;
                normals[vIdx * 3 + 1] = ny;
                normals[vIdx * 3 + 2] = nz;

                minX = Math.min(minX, px);
                minY = Math.min(minY, py);
                minZ = Math.min(minZ, pz);
                maxX = Math.max(maxX, px);
                maxY = Math.max(maxY, py);
                maxZ = Math.max(maxZ, pz);

                vIdx++;
            }
        }

        int iIdx = 0;
        for (int ring = 0; ring < rings; ring++) {
            for (int sector = 0; sector < sectors; sector++) {
                int first = ring * (sectors + 1) + sector;
                int second = first + sectors + 1;

                indices[iIdx++] = (short) first;
                indices[iIdx++] = (short) (first + 1);
                indices[iIdx++] = (short) second;

                indices[iIdx++] = (short) (first + 1);
                indices[iIdx++] = (short) (second + 1);
                indices[iIdx++] = (short) second;
            }
        }

        int posBytes = positions.length * 4;
        int normBytes = normals.length * 4;
        int indBytes = indices.length * 2;

        int indOffset = 0;
        int posOffset = indBytes;
        // 4-byte align position offset if needed
        if (posOffset % 4 != 0) posOffset += (4 - (posOffset % 4));
        int normOffset = posOffset + posBytes;

        int totalBinLength = normOffset + normBytes;
        if (totalBinLength % 4 != 0) totalBinLength += (4 - (totalBinLength % 4));

        ByteBuffer binBuffer = ByteBuffer.allocate(totalBinLength).order(ByteOrder.LITTLE_ENDIAN);
        binBuffer.position(indOffset);
        for (short s : indices) binBuffer.putShort(s);

        binBuffer.position(posOffset);
        for (float p : positions) binBuffer.putFloat(p);

        binBuffer.position(normOffset);
        for (float n : normals) binBuffer.putFloat(n);

        byte[] binData = binBuffer.array();

        String json = String.format(Locale.US,
                "{" +
                "\"asset\":{\"version\":\"2.0\"}," +
                "\"scenes\":[{\"nodes\":[0]}]," +
                "\"scene\":0," +
                "\"nodes\":[{\"mesh\":0}]," +
                "\"meshes\":[{\"primitives\":[{" +
                "\"attributes\":{\"POSITION\":1,\"NORMAL\":2}," +
                "\"indices\":0," +
                "\"material\":0" +
                "}]}]," +
                "\"materials\":[{" +
                "\"pbrMetallicRoughness\":{" +
                "\"baseColorFactor\":[%.3f,%.3f,%.3f,1.0]," +
                "\"metallicFactor\":%.2f," +
                "\"roughnessFactor\":%.2f" +
                "}" +
                "}]," +
                "\"buffers\":[{\"byteLength\":%d}]," +
                "\"bufferViews\":[" +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34963}," +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34962}," +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34962}" +
                "]," +
                "\"accessors\":[" +
                "{\"bufferView\":0,\"byteOffset\":0,\"componentType\":5123,\"count\":%d,\"type\":\"SCALAR\"}," +
                "{\"bufferView\":1,\"byteOffset\":0,\"componentType\":5126,\"count\":%d,\"type\":\"VEC3\",\"min\":[%.3f,%.3f,%.3f],\"max\":[%.3f,%.3f,%.3f]}," +
                "{\"bufferView\":2,\"byteOffset\":0,\"componentType\":5126,\"count\":%d,\"type\":\"VEC3\"}" +
                "]" +
                "}",
                r, g, b, metallic, roughness,
                totalBinLength,
                indOffset, indBytes,
                posOffset, posBytes,
                normOffset, normBytes,
                indices.length,
                positions.length / 3, minX, minY, minZ, maxX, maxY, maxZ,
                normals.length / 3
        );

        byte[] jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        int jsonPaddedLength = jsonBytes.length;
        int jsonPadding = (4 - (jsonPaddedLength % 4)) % 4;
        jsonPaddedLength += jsonPadding;

        int totalGlbLength = 12 + 8 + jsonPaddedLength + 8 + totalBinLength;

        ByteBuffer glb = ByteBuffer.allocate(totalGlbLength).order(ByteOrder.LITTLE_ENDIAN);

        // Header
        glb.putInt(0x46546C67); // "glTF"
        glb.putInt(2);          // version 2
        glb.putInt(totalGlbLength);

        // JSON Chunk
        glb.putInt(jsonPaddedLength);
        glb.putInt(0x4E4F534A); // "JSON"
        glb.put(jsonBytes);
        for (int i = 0; i < jsonPadding; i++) glb.put((byte) 0x20); // space padding

        // BIN Chunk
        glb.putInt(totalBinLength);
        glb.putInt(0x004E4942); // "BIN\0"
        glb.put(binData);

        return glb.array();
    }

    public static byte[] createShadowPlaneGlb(
            float radiusX,
            float radiusZ,
            int rings,
            int sectors,
            float maxAlpha
    ) {
        int vertexCount = 1 + rings * (sectors + 1);
        int indexCount = sectors * 3 + (rings - 1) * sectors * 6;

        float[] positions = new float[vertexCount * 3];
        float[] normals = new float[vertexCount * 3];
        float[] colors = new float[vertexCount * 4];
        short[] indices = new short[indexCount];

        float minX = -radiusX, minY = 0f, minZ = -radiusZ;
        float maxX = radiusX, maxY = 0f, maxZ = radiusZ;

        // Vertex 0: Center
        positions[0] = 0f;
        positions[1] = 0f;
        positions[2] = 0f;
        normals[0] = 0f;
        normals[1] = 1f;
        normals[2] = 0f;
        colors[0] = 0.0f;
        colors[1] = 0.0f;
        colors[2] = 0.0f;
        colors[3] = maxAlpha;

        int vIdx = 1;
        for (int r = 1; r <= rings; r++) {
            float frac = (float) r / (float) rings;
            float alpha;
            if (frac < 0.40f) {
                alpha = maxAlpha;
            } else {
                float t = (1.0f - frac) / 0.60f;
                alpha = maxAlpha * (t * t);
            }

            for (int s = 0; s <= sectors; s++) {
                float theta = (float) (2.0 * Math.PI * s / (float) sectors);
                float cosT = (float) Math.cos(theta);
                float sinT = (float) Math.sin(theta);

                float px = radiusX * frac * cosT;
                float py = 0f;
                float pz = radiusZ * frac * sinT;

                positions[vIdx * 3] = px;
                positions[vIdx * 3 + 1] = py;
                positions[vIdx * 3 + 2] = pz;

                normals[vIdx * 3] = 0f;
                normals[vIdx * 3 + 1] = 1f;
                normals[vIdx * 3 + 2] = 0f;

                colors[vIdx * 4] = 0.0f;
                colors[vIdx * 4 + 1] = 0.0f;
                colors[vIdx * 4 + 2] = 0.0f;
                colors[vIdx * 4 + 3] = alpha;

                vIdx++;
            }
        }

        int iIdx = 0;
        // Ring 1 connects to center vertex (0)
        for (int s = 0; s < sectors; s++) {
            indices[iIdx++] = 0;
            indices[iIdx++] = (short) (1 + s);
            indices[iIdx++] = (short) (1 + s + 1);
        }

        // Rings 2..rings connect ring (r-1) to ring r
        for (int r = 2; r <= rings; r++) {
            int prevRingStart = 1 + (r - 2) * (sectors + 1);
            int currRingStart = 1 + (r - 1) * (sectors + 1);

            for (int s = 0; s < sectors; s++) {
                short p1 = (short) (prevRingStart + s);
                short p2 = (short) (prevRingStart + s + 1);
                short c1 = (short) (currRingStart + s);
                short c2 = (short) (currRingStart + s + 1);

                indices[iIdx++] = p1;
                indices[iIdx++] = c1;
                indices[iIdx++] = p2;

                indices[iIdx++] = p2;
                indices[iIdx++] = c1;
                indices[iIdx++] = c2;
            }
        }

        int posBytes = positions.length * 4;
        int normBytes = normals.length * 4;
        int colBytes = colors.length * 4;
        int indBytes = indices.length * 2;

        int indOffset = 0;
        int posOffset = indBytes;
        if (posOffset % 4 != 0) posOffset += (4 - (posOffset % 4));
        int normOffset = posOffset + posBytes;
        int colOffset = normOffset + normBytes;

        int totalBinLength = colOffset + colBytes;
        if (totalBinLength % 4 != 0) totalBinLength += (4 - (totalBinLength % 4));

        ByteBuffer binBuffer = ByteBuffer.allocate(totalBinLength).order(ByteOrder.LITTLE_ENDIAN);
        binBuffer.position(indOffset);
        for (short s : indices) binBuffer.putShort(s);

        binBuffer.position(posOffset);
        for (float p : positions) binBuffer.putFloat(p);

        binBuffer.position(normOffset);
        for (float n : normals) binBuffer.putFloat(n);

        binBuffer.position(colOffset);
        for (float c : colors) binBuffer.putFloat(c);

        byte[] binData = binBuffer.array();

        String json = String.format(Locale.US,
                "{" +
                "\"asset\":{\"version\":\"2.0\"}," +
                "\"extensionsUsed\":[\"KHR_materials_unlit\"]," +
                "\"scenes\":[{\"nodes\":[0]}]," +
                "\"scene\":0," +
                "\"nodes\":[{\"mesh\":0}]," +
                "\"meshes\":[{\"primitives\":[{" +
                "\"attributes\":{\"POSITION\":1,\"NORMAL\":2,\"COLOR_0\":3}," +
                "\"indices\":0," +
                "\"material\":0" +
                "}]}]," +
                "\"materials\":[{" +
                "\"pbrMetallicRoughness\":{" +
                "\"baseColorFactor\":[1.0,1.0,1.0,1.0]" +
                "}," +
                "\"extensions\":{" +
                "\"KHR_materials_unlit\":{}" +
                "}," +
                "\"alphaMode\":\"BLEND\"," +
                "\"doubleSided\":true" +
                "}]," +
                "\"buffers\":[{\"byteLength\":%d}]," +
                "\"bufferViews\":[" +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34963}," +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34962}," +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34962}," +
                "{\"buffer\":0,\"byteOffset\":%d,\"byteLength\":%d,\"target\":34962}" +
                "]," +
                "\"accessors\":[" +
                "{\"bufferView\":0,\"byteOffset\":0,\"componentType\":5123,\"count\":%d,\"type\":\"SCALAR\"}," +
                "{\"bufferView\":1,\"byteOffset\":0,\"componentType\":5126,\"count\":%d,\"type\":\"VEC3\",\"min\":[%.3f,%.3f,%.3f],\"max\":[%.3f,%.3f,%.3f]}," +
                "{\"bufferView\":2,\"byteOffset\":0,\"componentType\":5126,\"count\":%d,\"type\":\"VEC3\"}," +
                "{\"bufferView\":3,\"byteOffset\":0,\"componentType\":5126,\"count\":%d,\"type\":\"VEC4\"}" +
                "]" +
                "}",
                totalBinLength,
                indOffset, indBytes,
                posOffset, posBytes,
                normOffset, normBytes,
                colOffset, colBytes,
                indices.length,
                positions.length / 3, minX, minY, minZ, maxX, maxY, maxZ,
                normals.length / 3,
                colors.length / 4
        );

        byte[] jsonBytes = json.getBytes(StandardCharsets.UTF_8);
        int jsonPaddedLength = jsonBytes.length;
        int jsonPadding = (4 - (jsonPaddedLength % 4)) % 4;
        jsonPaddedLength += jsonPadding;

        int totalGlbLength = 12 + 8 + jsonPaddedLength + 8 + totalBinLength;

        ByteBuffer glb = ByteBuffer.allocate(totalGlbLength).order(ByteOrder.LITTLE_ENDIAN);

        // Header
        glb.putInt(0x46546C67); // "glTF"
        glb.putInt(2);          // version 2
        glb.putInt(totalGlbLength);

        // JSON Chunk
        glb.putInt(jsonPaddedLength);
        glb.putInt(0x4E4F534A); // "JSON"
        glb.put(jsonBytes);
        for (int i = 0; i < jsonPadding; i++) glb.put((byte) 0x20); // space padding

        // BIN Chunk
        glb.putInt(totalBinLength);
        glb.putInt(0x004E4942); // "BIN\0"
        glb.put(binData);

        return glb.array();
    }
}
