package com.projectseele.mesh;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntToDoubleFunction;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Number text against a BigDecimal reference, binary round trips, and the jar converter. */
public final class MeshBinaryTest
{
    private static final Set<Integer> storages = new HashSet<>();
    private static int layouts, nested, mixed;

    public static void main(String[] args) throws Exception
    {
        numberText();
        roundTrips();
        publicMeshes();
        corruptInput();
        converter();
        System.out.println("MeshBinaryTest passed");
    }

    private static void numberText()
    {
        Random random = new Random(42);
        List<Double> values = new ArrayList<>(List.of(0.0, -0.0, 1e-5, 1e-4, 1e16, 1e15, 1e17, 0.1, 5e-324, Double.MAX_VALUE,
                Double.MIN_NORMAL, 1.0, 0.3, 123456.789, 1e23, 8.41e21, 5.684341886080802E-14, 9007199254740993.0,
                -4.210478782653809, 1.0000000596046448, 3.4028235e38, 1e-45));
        for (int i = 0; i < 20000; i++)
        {
            double d = switch (i % 4)
            {
                case 0 -> Double.longBitsToDouble(random.nextLong());
                case 1 -> Float.intBitsToFloat(random.nextInt());
                case 2 -> Math.round(random.nextGaussian() * 1e6) / 1e4;
                default -> (float) (random.nextGaussian() * 100);
            };
            if (Double.isFinite(d)) values.add(d);
        }
        StringBuilder text = new StringBuilder();
        for (double d : values)
        {
            text.setLength(0);
            if (!MeshNumberText.appendPythonFloat(text, d) || !text.toString().equals(pythonRepr(d)))
                throw new AssertionError("Python repr of " + d + ": " + text + " vs " + pythonRepr(d));
        }
        List<Double> integers = new ArrayList<>(List.of(0.0, 1.0, -1.0, 42.0, -9007199254740991.0, 9007199254740991.0));
        for (long power = 1; power <= 1_000_000_000_000_000L; power *= 10)
            for (long near = power - 1; near <= power + 1; near++)
                if (near < 0x1p53) integers.add((double) near);
        for (long bit = 1; bit < (1L << 53); bit <<= 1) integers.add((double) bit);
        for (double d : integers)
        {
            text.setLength(0);
            if (!MeshNumberText.appendInteger(text, d) || !text.toString().equals(Long.toString((long) d)))
                throw new AssertionError("Integer text of " + d);
        }
        for (double d : new double[] {-0.0, 0.5, 9007199254740992.0, Double.NaN})
            if (MeshNumberText.appendInteger(new StringBuilder(), d)) throw new AssertionError("Integer text accepted " + d);
        for (double d : new double[] {Double.NaN, Double.POSITIVE_INFINITY})
            if (MeshNumberText.appendPythonFloat(new StringBuilder(), d)) throw new AssertionError("Float text accepted " + d);
    }

    /** Shortest digits that read back, nearest first, then Python's layout. */
    private static String pythonRepr(double d)
    {
        String sign = Double.doubleToRawLongBits(d) < 0 ? "-" : "";
        if (d == 0) return sign + "0.0";
        BigDecimal abs = new BigDecimal(d).abs();
        for (int p = 1; p <= 17; p++)
        {
            BigDecimal low = abs.round(new MathContext(p, RoundingMode.FLOOR)), high = abs.round(new MathContext(p, RoundingMode.CEILING));
            boolean lowOk = Double.parseDouble(low.toString()) == Math.abs(d), highOk = Double.parseDouble(high.toString()) == Math.abs(d);
            BigDecimal pick = null;
            if (lowOk && highOk)
            {
                int c = abs.subtract(low).compareTo(high.subtract(abs));
                pick = c < 0 ? low : c > 0 ? high : abs.round(new MathContext(p, RoundingMode.HALF_EVEN));
            }
            else if (lowOk) pick = low;
            else if (highOk) pick = high;
            if (pick == null) continue;
            pick = pick.stripTrailingZeros();
            String digits = pick.unscaledValue().toString();
            int n = digits.length(), point = n - pick.scale();
            if (point <= -4 || point > 16)
            {
                int e = point - 1;
                return sign + digits.charAt(0) + (n > 1 ? "." + digits.substring(1) : "") + "e" + (e < 0 ? "-" : "+")
                        + (Math.abs(e) < 10 ? "0" : "") + Math.abs(e);
            }
            if (point <= 0) return sign + "0." + "0".repeat(-point) + digits;
            if (point < n) return sign + digits.substring(0, point) + "." + digits.substring(point);
            return sign + digits + "0".repeat(point - n) + ".0";
        }
        throw new AssertionError("No shortest digits for " + d);
    }

    private static void roundTrips() throws IOException
    {
        Random random = new Random(7);
        List<String> arrays = new ArrayList<>();
        arrays.add(array(256, i -> (random.nextInt(4096) - 2048) / 1024.0));
        arrays.add(array(300, i -> (random.nextInt(20_000_000) - 10_000_000) / 1e6));
        arrays.add(array(300, i -> (random.nextLong() % 1_000_000_000_000L) / 1e3));
        arrays.add(array(200, i -> random.nextGaussian() * 1e3));
        arrays.add(array(640, i -> i % 97 == 0 ? random.nextGaussian() : (random.nextInt(2_000_000) - 1_000_000) / 1e6));
        double[] edges = {-0.0, 0.0, 1e-06, -1.5e-05, 1e+16, 1e+22, 5e-324, Double.MAX_VALUE, 1e-300, 0.1, -2.2};
        arrays.add(array(128, i -> i < edges.length ? edges[i] : (random.nextInt(2000) - 1000) / 100.0));
        arrays.add(integers(200, random, 1L << 53));
        arrays.add(integers(200, random, 1000));
        arrays.add(mixed(256, random));
        arrays.add(soup(8, 3000, random));
        arrays.add(soup(6, 3000, random));
        arrays.add(soup(7, 2100, random));
        String nestedArray = nestedArray(random);
        StringBuilder json = new StringBuilder("{\n  \"format_version\": 1,\n  \"note\": \"[not, an, array]\",\n  \"parts\": {");
        for (int i = 0; i < arrays.size(); i++)
            json.append(i == 0 ? "" : ",").append("\n    \"p").append(i).append("\": {\"vertices\": ").append(arrays.get(i)).append('}');
        json.append("\n  },\n  \"nested\": ").append(nestedArray);
        json.append(",\n  \"short\": [1.0, 2.5, -0.0],\n  \"strings\": [\"0.0\"").append(", 1.5".repeat(80)).append(']');
        json.append(",\n  \"trailing_zero\": ").append(array(70, i -> i / 4.0).replace(".5,", ".50,"));
        json.append(",\n  \"exponent_case\": ").append(array(70, i -> i).replace("1.0", "1E0"));
        json.append(",\n  \"negative_zero_integer\": [").append("-0, ".repeat(70)).append("0]");
        json.append(",\n  \"empty\": [], \"literal\": [true, false, null]\n}\n");
        roundTrip("synthetic", json.toString().getBytes(StandardCharsets.UTF_8));
        for (int storage = MeshBinary.FLOAT32; storage <= MeshBinary.DECIMAL64; storage++)
            if (!storages.contains(storage)) throw new AssertionError("No test array used storage " + storage);
        if ((layouts & MeshBinary.LAYOUT_RECORDS) == 0 || (layouts & MeshBinary.LAYOUT_PATCHES) == 0
                || (layouts & MeshBinary.LAYOUT_DELTA) == 0 || nested == 0 || mixed == 0)
            throw new AssertionError("Test arrays missed a layout: " + layouts + " nested " + nested + " mixed " + mixed);
        if (MeshBinaryEncoder.encode("{\"a\":[1,2,3]}".getBytes(StandardCharsets.UTF_8)) != null)
            throw new AssertionError("Short arrays must stay text");
        if (MeshBinaryEncoder.encode(("{\"a\":\"\\u0001SMB0\",\"b\":" + array(80, i -> i) + "}").getBytes(StandardCharsets.UTF_8)) != null)
            throw new AssertionError("A source with the marker character must stay JSON");
        if (MeshBinaryEncoder.encode(("{\"a\":" + array(80, i -> i) + ",}").getBytes(StandardCharsets.UTF_8)) != null)
            throw new AssertionError("Lenient JSON must stay JSON");
    }

    /** Encodes, decodes, and checks the bytes and every number of every cut-out array. */
    private static MeshBinary roundTrip(String name, byte[] json) throws IOException
    {
        MeshBinaryEncoder.Result result = MeshBinaryEncoder.encode(json);
        if (result == null) throw new AssertionError("Not encoded: " + name);
        MeshBinary binary = MeshBinary.read(new ByteArrayInputStream(result.binary()));
        if (!Arrays.equals(binary.json(), json)) throw new AssertionError("Bytes differ: " + name);
        CRC32 crc = new CRC32();
        crc.update(json);
        if (binary.sourceCrc32() != crc.getValue() || binary.sourceLength() != json.length
                || !Arrays.equals(binary.sourceSha256(), MeshBinaryEncoder.sha256(json)))
            throw new AssertionError("Source record differs: " + name);
        String skeleton = new String(binary.skeleton(), StandardCharsets.UTF_8);
        String source = new String(json, StandardCharsets.UTF_8);
        for (int i = 0; i < binary.arrayCount(); i++)
        {
            MeshBinary.Array array = binary.array(i);
            storages.add(array.storage);
            layouts |= array.layout;
            if (array.counts.length > 1) nested++;
            if (array.kinds == MeshBinary.KINDS_MIXED) mixed++;
            // Locate the array in the source: the skeleton offset plus what earlier arrays added.
            String text = binary.arrayJson(i);
            String marker = "\"\\u0001SMB" + i + "\"";
            if (!skeleton.contains(marker) || !source.contains(text)) throw new AssertionError("Array text lost: " + name + " " + i);
            String[] tokens = text.replaceAll("[\\[\\]\\s]", "").split(",");
            float[] floats = binary.floats(i);
            double[] doubles = binary.doubles(i);
            if (tokens.length != floats.length || tokens.length != doubles.length) throw new AssertionError("Count differs: " + name + " " + i);
            for (int k = 0; k < tokens.length; k++)
                if (Float.floatToRawIntBits(Float.parseFloat(tokens[k])) != Float.floatToRawIntBits(floats[k])
                        || Double.doubleToRawLongBits(Double.parseDouble(tokens[k])) != Double.doubleToRawLongBits(doubles[k]))
                    throw new AssertionError("Value differs: " + name + " array " + i + " index " + k);
        }
        return binary;
    }

    private static String array(int count, IntToDoubleFunction value)
    {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < count; i++)
        {
            if (i > 0) out.append(", ");
            MeshNumberText.appendPythonFloat(out, value.applyAsDouble(i));
        }
        return out.append(']').toString();
    }

    private static String integers(int count, Random random, long range)
    {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < count; i++) out.append(i > 0 ? "," : "").append(random.nextLong() % range);
        return out.append(']').toString();
    }

    private static String mixed(int count, Random random)
    {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < count; i++)
        {
            if (i > 0) out.append(',');
            if (i % 3 == 0) out.append(random.nextInt(100));
            else MeshNumberText.appendPythonFloat(out, random.nextInt(100_000) / 1000.0);
        }
        return out.append(']').toString();
    }

    /** Triangle corners: each vertex reused, flat-shaded so the whole record repeats less than its columns. */
    private static String soup(int stride, int corners, Random random)
    {
        double[][] points = new double[200][3];
        for (double[] point : points) for (int k = 0; k < 3; k++) point[k] = random.nextInt(2_000_000) / 1e6 - 1;
        StringBuilder out = new StringBuilder("[");
        for (int c = 0; c < corners; c++)
        {
            double[] point = points[random.nextInt(points.length)];
            int face = c / 3;
            for (int k = 0; k < stride; k++)
            {
                if (c > 0 || k > 0) out.append(',');
                double v = k < 3 ? point[k] : ((face * 31 + k * 7) % 17 - 8) / 8.0;
                MeshNumberText.appendPythonFloat(out, v);
            }
        }
        return out.append(']').toString();
    }

    private static String nestedArray(Random random)
    {
        StringBuilder out = new StringBuilder("[\n");
        for (int i = 0; i < 40; i++)
        {
            out.append(i == 0 ? "" : ",\n").append("    [\n");
            for (int k = 0; k < 3; k++)
            {
                out.append(k == 0 ? "" : ",\n").append("      ");
                MeshNumberText.appendPythonFloat(out, random.nextInt(1000) / 10.0);
            }
            out.append("\n    ]");
        }
        return out.append("\n  ]").toString();
    }

    private static void publicMeshes() throws IOException
    {
        Path folder = Path.of("src/main/resources/assets/projectseele/mesh");
        if (!Files.isDirectory(folder))
        {
            System.out.println("MeshBinaryTest: no public meshes from " + Path.of("").toAbsolutePath());
            return;
        }
        for (String name : new String[] {"air_cradle_r31.json", "dead_sea_archive_r45.mesh.json", "eva02_longsword.mesh.json",
                "seele_desk_r47.mesh.json", "synch_cradle_r47.mesh.json", "tv_guide_r52.json", "hangar_pylon_clamps_r66.json"})
        {
            Path file = folder.resolve(name);
            if (Files.exists(file)) roundTrip(name, Files.readAllBytes(file));
        }
    }

    private static void corruptInput() throws IOException
    {
        byte[] json = ("{\"v\":" + array(100, i -> i / 3.0) + "}").getBytes(StandardCharsets.UTF_8);
        byte[] binary = MeshBinaryEncoder.encode(json).binary();
        for (int cut : new int[] {3, 40, binary.length / 2, binary.length - 1})
        {
            try
            {
                MeshBinary.read(new ByteArrayInputStream(Arrays.copyOf(binary, cut)));
                throw new AssertionError("Read a truncated binary");
            }
            catch (IOException expected) {}
        }
        byte[] flipped = binary.clone();
        flipped[flipped.length - 3] ^= 0x10;
        try
        {
            MeshBinary.read(new ByteArrayInputStream(flipped)).json();
            throw new AssertionError("Regenerated a damaged binary");
        }
        catch (IOException expected) {}
    }

    private static void converter() throws IOException
    {
        Path folder = Files.createTempDirectory("seele-mesh-jar");
        try
        {
            byte[] mesh = ("{\"parts\":{\"a\":{\"vertices\":" + soup(8, 6000, new Random(3)) + "}}}").getBytes(StandardCharsets.UTF_8);
            byte[] other = ("{\"w\":" + array(200, i -> i * 0.25) + "}").getBytes(StandardCharsets.UTF_8);
            Path input = folder.resolve("in.jar"), output = folder.resolve("out.jar"), again = folder.resolve("again.jar");
            try (var zip = new ZipOutputStream(Files.newOutputStream(input)))
            {
                put(zip, "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n".getBytes(StandardCharsets.UTF_8), false);
                put(zip, MeshJarConverter.MESH_PREFIX + "a.json", mesh, false);
                put(zip, MeshJarConverter.MESH_PREFIX + "a.json.smb", "stale".getBytes(StandardCharsets.UTF_8), false);
                put(zip, MeshJarConverter.MESH_PREFIX + "b.json.smb", MeshBinaryEncoder.encode(other).binary(), false);
                put(zip, MeshJarConverter.MESH_PREFIX + "small.json", "{\"v\":[1,2]}".getBytes(StandardCharsets.UTF_8), true);
                put(zip, "assets/projectseele/other.json", other, true);
                put(zip, "com/projectseele/Some.class", new byte[] {(byte) 0xCA, (byte) 0xFE, 1, 2, 3}, false);
            }
            MeshJarConverter.Report report = MeshJarConverter.convert(input, output);
            if (report.converted().size() != 1 || report.droppedStale() != 1 || !report.keptJson().equals(List.of(MeshJarConverter.MESH_PREFIX + "small.json")))
                throw new AssertionError("Converter report: " + report);
            Map<String, byte[]> before = MeshJarRaw.storedDigests(input), after = MeshJarRaw.storedDigests(output);
            for (String name : List.of("META-INF/MANIFEST.MF", MeshJarConverter.MESH_PREFIX + "b.json.smb",
                    MeshJarConverter.MESH_PREFIX + "small.json", "assets/projectseele/other.json", "com/projectseele/Some.class"))
                if (!Arrays.equals(before.get(name), after.get(name))) throw new AssertionError("Stored bytes changed: " + name);
            try (var zip = new ZipFile(output.toFile()))
            {
                if (zip.getEntry(MeshJarConverter.MESH_PREFIX + "a.json") != null) throw new AssertionError("JSON left beside its binary");
                try (InputStream stream = zip.getInputStream(zip.getEntry(MeshJarConverter.MESH_PREFIX + "a.json.smb")))
                {
                    if (!Arrays.equals(MeshBinary.read(stream).json(), mesh)) throw new AssertionError("Converted mesh differs");
                }
                if (zip.size() != 6) throw new AssertionError("Entry count " + zip.size());
            }
            MeshJarConverter.convert(output, again);
            if (!Arrays.equals(Files.readAllBytes(output), Files.readAllBytes(again))) throw new AssertionError("Converter is not idempotent");
            Path restored = folder.resolve("restored.jar");
            if (MeshJarConverter.restore(output, restored).converted().size() != 2) throw new AssertionError("Restore count");
            try (var zip = new ZipFile(restored.toFile()))
            {
                if (!Arrays.equals(read(zip, MeshJarConverter.MESH_PREFIX + "a.json"), mesh)
                        || !Arrays.equals(read(zip, MeshJarConverter.MESH_PREFIX + "b.json"), other)
                        || zip.getEntry(MeshJarConverter.MESH_PREFIX + "a.json.smb") != null || zip.size() != 6)
                    throw new AssertionError("Restored jar differs");
            }
            Map<String, byte[]> back = MeshJarRaw.storedDigests(restored);
            for (String name : List.of("META-INF/MANIFEST.MF", MeshJarConverter.MESH_PREFIX + "small.json",
                    "assets/projectseele/other.json", "com/projectseele/Some.class"))
                if (!Arrays.equals(before.get(name), back.get(name))) throw new AssertionError("Restore changed stored bytes: " + name);
        }
        finally
        {
            try (var files = Files.walk(folder))
            {
                for (Path path : files.sorted((a, b) -> b.compareTo(a)).toList()) Files.deleteIfExists(path);
            }
        }
    }

    private static byte[] read(ZipFile zip, String name) throws IOException
    {
        try (InputStream stream = zip.getInputStream(zip.getEntry(name)))
        {
            return stream.readAllBytes();
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] data, boolean stored) throws IOException
    {
        var entry = new ZipEntry(name);
        if (stored)
        {
            CRC32 crc = new CRC32();
            crc.update(data);
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(data.length);
            entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
    }

    private MeshBinaryTest() {}
}
