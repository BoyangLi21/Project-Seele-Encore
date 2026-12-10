package com.projectseele.client.render;

import com.projectseele.mesh.MeshBinaryEncoder;
import com.projectseele.mesh.MeshNumberText;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;

/** The triangle mesh loader reads the same document from a mesh JSON and from its binary form. */
public final class MeshBinaryLoaderTest
{
    public static void main(String[] args) throws Exception
    {
        Random random = new Random(11);
        String json = "{\"format_version\":1,\"stride\":8,\"pivot\":" + numbers(96, random) + ",\n"
                + "\"parts\":{\"body\":{\"vertices\":" + numbers(800, random) + ",\"tint\":[0.5,1,0.7],"
                + "\"bounds\":[[" + numbers(64, random).substring(1) + ",[1,2]]},"
                + "\"tiny\":{\"vertices\":[0.0,-0.0,1e-06,2.5]}},\n"
                + "\"jointSkins\":{\"body\":{\"influences\":{\"a\":" + numbers(200, random) + ",\"b\":[0,0.5,1]},"
                + "\"future\":{\"curve\":" + numbers(70, random) + ",\"javaText\":" + javaText(80, random) + "}},"
                + "\"pair\":{\"otherBone\":\"body\",\"weights\":" + numbers(128, random) + "}}}";
        compare("synthetic", json.getBytes(StandardCharsets.UTF_8));
        Path folder = Path.of("src/main/resources/assets/projectseele/mesh");
        for (String name : new String[] {"eva02_longsword.mesh.json", "seele_desk_r47.mesh.json", "synch_cradle_r47.mesh.json"})
            if (Files.exists(folder.resolve(name))) compare(name, Files.readAllBytes(folder.resolve(name)));
    }

    private static String numbers(int count, Random random)
    {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < count; i++)
        {
            if (i > 0) out.append(',');
            switch (i % 5)
            {
                case 0 -> out.append("-0.0");
                case 1 -> out.append(random.nextInt(100));
                case 2 -> MeshNumberText.appendPythonFloat(out, random.nextInt(2_000_000) / 1e6);
                case 3 -> MeshNumberText.appendPythonFloat(out, (float) random.nextGaussian());
                default -> MeshNumberText.appendPythonFloat(out, random.nextGaussian() * 1e-5);
            }
        }
        return out.append(']').toString();
    }

    /** Java number text (1.0E-5 and the like), which the encoder leaves as JSON text. */
    private static String javaText(int count, Random random)
    {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < count; i++) out.append(i > 0 ? "," : "").append(random.nextGaussian() * 1e-5);
        return out.append(']').toString();
    }

    private static void compare(String name, byte[] json) throws Exception
    {
        var encoded = MeshBinaryEncoder.encode(json);
        if (encoded == null) throw new AssertionError("Not encoded: " + name);
        var a = LocalMeshJsonR53.read(new ByteArrayInputStream(json));
        var b = LocalMeshJsonR53.readBinary(new ByteArrayInputStream(encoded.binary()));
        if (a.crc() != b.crc()) throw new AssertionError("CRC differs: " + name);
        if (!a.metadata().toString().equals(b.metadata().toString()) || !a.metadata().equals(b.metadata()))
            throw new AssertionError("Metadata differs: " + name);
        same(name, a.vertices(), b.vertices());
        same(name, a.pairWeights(), b.pairWeights());
        if (!a.influences().keySet().equals(b.influences().keySet())) throw new AssertionError("Skins differ: " + name);
        for (String skin : a.influences().keySet()) same(name, a.influences().get(skin), b.influences().get(skin));
    }

    private static void same(String name, Map<String, float[]> a, Map<String, float[]> b)
    {
        if (!a.keySet().equals(b.keySet())) throw new AssertionError("Arrays differ: " + name);
        for (String key : a.keySet())
        {
            float[] x = a.get(key), y = b.get(key);
            if (x.length != y.length) throw new AssertionError("Length differs: " + name + " " + key);
            for (int i = 0; i < x.length; i++)
                if (Float.floatToRawIntBits(x[i]) != Float.floatToRawIntBits(y[i]))
                    throw new AssertionError("Value differs: " + name + " " + key + "[" + i + "]");
        }
    }

    private MeshBinaryLoaderTest() {}
}
