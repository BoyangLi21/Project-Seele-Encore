package com.projectseele.client.render;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.projectseele.mesh.MeshAssets;
import com.projectseele.mesh.MeshBinary;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;

/** Keeps authored skin metadata, without boxing millions of vertex scalars. */
final class LocalMeshJsonR53
{
    record Document(JsonObject metadata, Map<String, float[]> vertices,
                    Map<String, Map<String, float[]>> influences,
                    Map<String, float[]> pairWeights, long crc) {}

    static Document read(InputStream input) throws IOException
    {
        CRC32 crc = new CRC32();
        Document parsed;
        try (var reader = new JsonReader(new InputStreamReader(
                new CheckedInputStream(input, crc), StandardCharsets.UTF_8)))
        {
            parsed = parse(reader, null);
        }
        return new Document(parsed.metadata(), parsed.vertices(), parsed.influences(),
                parsed.pairWeights(), crc.getValue());
    }

    /**
     * The same document from a {@link MeshBinary}: the cut-out arrays come
     * straight from the stored values, and the CRC is the source JSON's.
     */
    static Document readBinary(InputStream input) throws IOException
    {
        MeshBinary binary = MeshAssets.decode(input);
        Document parsed;
        try (var reader = new JsonReader(new InputStreamReader(
                new ByteArrayInputStream(binary.skeleton()), StandardCharsets.UTF_8)))
        {
            parsed = parse(reader, binary);
        }
        restoreArrays(parsed.metadata(), binary);
        return new Document(parsed.metadata(), parsed.vertices(), parsed.influences(),
                parsed.pairWeights(), binary.sourceCrc32());
    }

    private static Document parse(JsonReader reader, MeshBinary binary) throws IOException
    {
        JsonObject root = new JsonObject();
        Map<String, float[]> vertices = new HashMap<>();
        Map<String, Map<String, float[]>> influences = new HashMap<>();
        Map<String, float[]> pairWeights = new HashMap<>();
        reader.beginObject();
        while (reader.hasNext())
        {
            String name = reader.nextName();
            if (name.equals("jointSkins"))
            {
                root.add(name, readSkins(reader, binary, influences, pairWeights));
                continue;
            }
            if (!name.equals("parts"))
            {
                root.add(name, JsonParser.parseReader(reader));
                continue;
            }
            JsonObject parts = new JsonObject();
            vertices.clear();
            reader.beginObject();
            while (reader.hasNext())
            {
                String partName = reader.nextName();
                JsonObject part = new JsonObject();
                float[] values = null;
                reader.beginObject();
                while (reader.hasNext())
                {
                    String field = reader.nextName();
                    if (field.equals("vertices")) values = readVertices(reader, binary);
                    else part.add(field, JsonParser.parseReader(reader));
                }
                reader.endObject();
                if (values == null) throw new IOException("Missing vertices: " + partName);
                parts.add(partName, part);
                vertices.put(partName, values);
            }
            reader.endObject();
            root.add(name, parts);
        }
        reader.endObject();
        if (reader.peek() != JsonToken.END_DOCUMENT)
            throw new IOException("Trailing local mesh data");
        return new Document(root, Map.copyOf(vertices), Map.copyOf(influences),
                Map.copyOf(pairWeights), 0);
    }

    private static JsonObject readSkins(JsonReader reader, MeshBinary binary,
            Map<String, Map<String, float[]>> influences,
            Map<String, float[]> pairWeights) throws IOException
    {
        JsonObject skins = new JsonObject();
        influences.clear();
        pairWeights.clear();
        reader.beginObject();
        while (reader.hasNext())
        {
            String name = reader.nextName();
            JsonObject skin = new JsonObject();
            reader.beginObject();
            while (reader.hasNext())
            {
                String field = reader.nextName();
                if (field.equals("influences"))
                {
                    Map<String, float[]> palette = new HashMap<>();
                    reader.beginObject();
                    while (reader.hasNext()) palette.put(reader.nextName(), readVertices(reader, binary));
                    reader.endObject();
                    influences.put(name, Map.copyOf(palette));
                    skin.add(field, new JsonObject());
                }
                else if (field.equals("weights"))
                {
                    pairWeights.put(name, readVertices(reader, binary));
                }
                else skin.add(field, JsonParser.parseReader(reader));
            }
            reader.endObject();
            skins.add(name, skin);
        }
        reader.endObject();
        return skins;
    }

    private static float[] readVertices(JsonReader reader, MeshBinary binary) throws IOException
    {
        if (binary != null && reader.peek() == JsonToken.STRING)
        {
            // A cut-out array; its floats were checked against Float.parseFloat of every source number.
            int index = binary.markerIndex(reader.nextString());
            if (index < 0 || !binary.flat(index)) throw new IOException("Expected a vertex array");
            return binary.floats(index);
        }
        float[] values = new float[1024];
        int size = 0;
        reader.beginArray();
        while (reader.hasNext())
        {
            // Match JsonPrimitive.getAsFloat directly; nextDouble followed by
            // a cast can round differently at a float midpoint.
            float value = Float.parseFloat(reader.nextString());
            if (!Float.isFinite(value)) throw new IOException("Non-finite vertex");
            if (size == values.length) values = Arrays.copyOf(values, size * 2);
            values[size++] = value;
        }
        reader.endArray();
        return Arrays.copyOf(values, size);
    }

    /** Puts back, as parsed JSON, any cut-out array that sits in the metadata rather than in vertex data. */
    private static void restoreArrays(JsonElement element, MeshBinary binary) throws IOException
    {
        if (element.isJsonObject())
        {
            for (var entry : element.getAsJsonObject().entrySet())
            {
                JsonElement restored = restoredArray(entry.getValue(), binary);
                if (restored != null) entry.setValue(restored);
                else restoreArrays(entry.getValue(), binary);
            }
        }
        else if (element.isJsonArray())
        {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++)
            {
                JsonElement restored = restoredArray(array.get(i), binary);
                if (restored != null) array.set(i, restored);
                else restoreArrays(array.get(i), binary);
            }
        }
    }

    private static JsonElement restoredArray(JsonElement element, MeshBinary binary) throws IOException
    {
        if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) return null;
        int index = binary.markerIndex(element.getAsString());
        return index < 0 ? null : JsonParser.parseString(binary.arrayJson(index));
    }

    private LocalMeshJsonR53() {}
}
