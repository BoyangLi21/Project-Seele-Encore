package com.projectseele.mesh;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.stream.IntStream;
import java.util.zip.CRC32;

/**
 * Turns mesh JSON into {@link MeshBinary}. Only regular number arrays (flat, or
 * nested with one shape and one spacing per level) whose every number
 * reproduces its source text are cut out; everything else stays JSON text in
 * the skeleton. The result is decoded again and compared with the source
 * (all bytes, and each number as float and as double) before it is returned.
 */
public final class MeshBinaryEncoder
{
    /** Shorter arrays stay text: they save little and cost a regeneration step. */
    public static final int MIN_VALUES = 64;

    public record Stats(int arrays, long values, int textArrays, long textValues) {}
    public record Result(byte[] binary, Stats stats) {}

    private static final int THREADS = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
    private static final ExecutorService POOL = Executors.newFixedThreadPool(THREADS, task ->
    {
        Thread thread = new Thread(task, "mesh-binary-encoder");
        thread.setDaemon(true);
        return thread;
    });

    private final byte[] json;
    private int pos;
    /** Regular number arrays in document order, each being classified and laid out on the pool. */
    private final List<Pending> found = new ArrayList<>();
    private final List<Encoded> encoded = new ArrayList<>();
    /** Bounds how many arrays wait for their layout search, and so the heap. */
    private final Semaphore pending = new Semaphore(2 * THREADS);
    private int textArrays;
    private long textValues;

    private MeshBinaryEncoder(byte[] json)
    {
        this.json = json;
    }

    /** The binary form, or null when no array qualifies or the source is not strict JSON. */
    public static Result encode(byte[] json) throws IOException
    {
        if (contains(json, "\\u0001".getBytes(StandardCharsets.US_ASCII))) return null;
        var encoder = new MeshBinaryEncoder(json);
        try
        {
            encoder.skipWhitespace();
            encoder.value();
            encoder.skipWhitespace();
            if (encoder.pos != json.length) return null;
        }
        catch (IllegalArgumentException | ArrayIndexOutOfBoundsException notStrictJson)
        {
            return null;
        }
        encoder.resolve();
        if (encoder.encoded.isEmpty()) return null;
        byte[] binary = encoder.write();
        verify(json, binary, encoder.encoded);
        long values = 0;
        for (Encoded array : encoder.encoded) values += array.count();
        return new Result(binary, new Stats(encoder.encoded.size(), values, encoder.textArrays, encoder.textValues));
    }

    private void value()
    {
        switch (json[pos])
        {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true");
            case 'f' -> literal("false");
            case 'n' -> literal("null");
            default ->
            {
                int end = numberEnd(pos);
                if (end < 0) throw new IllegalArgumentException();
                pos = end;
            }
        }
    }

    private void object()
    {
        pos++;
        skipWhitespace();
        if (json[pos] == '}')
        {
            pos++;
            return;
        }
        while (true)
        {
            if (json[pos] != '"') throw new IllegalArgumentException();
            string();
            skipWhitespace();
            if (json[pos++] != ':') throw new IllegalArgumentException();
            skipWhitespace();
            value();
            skipWhitespace();
            byte next = json[pos++];
            if (next == '}') return;
            if (next != ',') throw new IllegalArgumentException();
            skipWhitespace();
        }
    }

    private void array()
    {
        Shape shape = shape(pos);
        if (shape != null && shape.count() >= MIN_VALUES)
        {
            // shape() has checked every number, so the array is skipped whether or not it gets cut out.
            found.add(new Pending(pos, shape, submit(pos, shape)));
            pos = shape.end;
            return;
        }
        pos++;
        skipWhitespace();
        if (json[pos] == ']')
        {
            pos++;
            return;
        }
        while (true)
        {
            value();
            skipWhitespace();
            byte next = json[pos++];
            if (next == ']') return;
            if (next != ',') throw new IllegalArgumentException();
            skipWhitespace();
        }
    }

    /** Nested number array of one shape and one spacing per level. */
    private static final class Shape
    {
        int end;
        final List<Integer> counts = new ArrayList<>();
        final List<String> open = new ArrayList<>(), separator = new ArrayList<>(), close = new ArrayList<>();
        int[] bounds = new int[64];
        int tokens;

        long count()
        {
            long count = 1;
            for (int c : counts) count *= c;
            return count;
        }

        boolean sameLayout(Shape other)
        {
            return counts.equals(other.counts) && open.equals(other.open) && separator.equals(other.separator)
                    && close.equals(other.close);
        }
    }

    /** The regular number array starting at {@code start}, or null. */
    private Shape shape(int start)
    {
        if (json[start] != '[') return null;
        int at = start + 1, openEnd = whitespaceEnd(at);
        var shape = new Shape();
        String open = ascii(at, openEnd);
        at = openEnd;
        boolean nested = json[at] == '[';
        Shape inner = null;
        String separator = null;
        int count = 0;
        while (true)
        {
            int elementEnd;
            if (nested)
            {
                Shape element = shape(at);
                if (element == null || element.counts.size() >= MeshBinary.MAX_LEVELS) return null;
                if (inner == null) inner = element;
                else if (!inner.sameLayout(element)) return null;
                for (int t = 0; t < element.tokens; t++) addToken(shape, element.bounds[2 * t], element.bounds[2 * t + 1]);
                elementEnd = element.end;
            }
            else
            {
                elementEnd = numberEnd(at);
                if (elementEnd < 0) return null;
                addToken(shape, at, elementEnd);
            }
            count++;
            int after = whitespaceEnd(elementEnd);
            if (json[after] == ']')
            {
                String close = ascii(elementEnd, after);
                if (open.length() > 255 || close.length() > 255) return null;
                shape.end = after + 1;
                shape.counts.add(count);
                shape.open.add(open);
                shape.separator.add(separator == null ? "," : separator);
                shape.close.add(close);
                if (inner != null)
                {
                    shape.counts.addAll(inner.counts);
                    shape.open.addAll(inner.open);
                    shape.separator.addAll(inner.separator);
                    shape.close.addAll(inner.close);
                }
                return shape;
            }
            if (json[after] != ',') return null;
            int next = whitespaceEnd(after + 1);
            String found = ascii(elementEnd, next);
            if (separator == null)
            {
                if (found.length() > 255) return null;
                separator = found;
            }
            else if (!separator.equals(found)) return null;
            at = next;
            if (nested != (json[at] == '[')) return null;
        }
    }

    private static void addToken(Shape shape, int from, int to)
    {
        if (2 * shape.tokens + 2 > shape.bounds.length) shape.bounds = Arrays.copyOf(shape.bounds, shape.bounds.length * 2);
        shape.bounds[2 * shape.tokens] = from;
        shape.bounds[2 * shape.tokens + 1] = to;
        shape.tokens++;
    }

    /** Classifies and lays out one array on the pool; null when it stays text. */
    private CompletableFuture<Encoded> submit(int start, Shape shape)
    {
        pending.acquireUninterruptibly();
        return CompletableFuture.supplyAsync(() ->
        {
            try
            {
                Candidate candidate = classify(start, shape);
                shape.bounds = null;
                return candidate == null ? null
                        : new Encoded(start, shape, candidate.kinds(), candidate.count(), choose(candidate));
            }
            catch (IOException impossible)
            {
                throw new java.io.UncheckedIOException(impossible);
            }
            finally
            {
                pending.release();
            }
        }, POOL);
    }

    private void resolve()
    {
        for (Pending array : found)
        {
            Encoded result = array.result().join();
            if (result != null) encoded.add(result);
            else
            {
                textArrays++;
                textValues += array.shape().count();
            }
        }
    }

    /** Picks the storages for one array, or null when its text does not reproduce exactly. */
    private Candidate classify(int start, Shape shape)
    {
        int count = shape.tokens;
        double[] values = new double[count];
        float[] floats = new float[count];
        long[] mantissas = new long[count];
        int[] scales = new int[count];
        byte[] integerBits = new byte[(count + 7) >>> 3];
        boolean anyInteger = false, anyFloat = false;
        StringBuilder text = new StringBuilder(32);
        for (int i = 0; i < count; i++)
        {
            int from = shape.bounds[2 * i], to = shape.bounds[2 * i + 1];
            String source = ascii(from, to);
            boolean integer = source.indexOf('.') < 0 && source.indexOf('e') < 0 && source.indexOf('E') < 0;
            double d = Double.parseDouble(source);
            float f = Float.parseFloat(source);
            if (!Double.isFinite(d) || !Float.isFinite(f)) return null;
            text.setLength(0);
            if (!(integer ? MeshNumberText.appendInteger(text, d) : MeshNumberText.appendPythonFloat(text, d))
                    || !text.toString().equals(source))
                return null;
            scales[i] = decimal(source, i, mantissas);
            if (integer)
            {
                integerBits[i >>> 3] |= (byte) (1 << (i & 7));
                anyInteger = true;
            }
            else anyFloat = true;
            values[i] = d;
            floats[i] = f;
        }
        // A few values the storage cannot hold go into the patch list instead of widening the whole array.
        int patchLimit = count / 64;
        List<Storage> options = new ArrayList<>();
        Storage float32 = floatStorage(MeshBinary.FLOAT32, values, floats, patchLimit);
        if (float32 != null) options.add(float32);
        Storage decimal = decimalStorage(values, floats, mantissas, scales, patchLimit);
        if (decimal != null) options.add(decimal);
        if (options.isEmpty())
        {
            Storage float64 = floatStorage(MeshBinary.FLOAT64, values, floats, patchLimit);
            if (float64 == null) return null;
            options.add(float64);
        }
        int kinds = anyInteger && anyFloat ? MeshBinary.KINDS_MIXED : anyInteger ? MeshBinary.KINDS_INTEGER : MeshBinary.KINDS_FLOAT;
        return new Candidate(start, shape, kinds, kinds == MeshBinary.KINDS_MIXED ? integerBits : null, values, floats, options);
    }

    /**
     * One way to store an array's values: storage code, decimal scale, each value's
     * signed integer view (float bits as a signed integer, or the decimal key),
     * and the ascending element indices held as patches. Every key is a function of
     * the value alone, so records equal as doubles are equal in every storage.
     */
    private record Storage(int storage, int scale, long[] keys, int[] patches)
    {
        int width()
        {
            return storage == MeshBinary.FLOAT32 || storage == MeshBinary.DECIMAL32 ? 4 : 8;
        }
    }

    /** Float32 or float64 bits; patches where the other reader would get a different value. */
    private static Storage floatStorage(int storage, double[] values, float[] floats, int patchLimit)
    {
        long[] keys = new long[values.length];
        int[] patches = new int[patchLimit];
        int patchCount = 0;
        for (int i = 0; i < values.length; i++)
        {
            boolean exact;
            if (storage == MeshBinary.FLOAT32)
            {
                keys[i] = Float.floatToRawIntBits(floats[i]);
                exact = Double.doubleToRawLongBits(floats[i]) == Double.doubleToRawLongBits(values[i]);
            }
            else
            {
                keys[i] = Double.doubleToRawLongBits(values[i]);
                exact = Float.floatToRawIntBits((float) values[i]) == Float.floatToRawIntBits(floats[i]);
            }
            if (!exact)
            {
                if (patchCount == patchLimit) return null;
                patches[patchCount++] = i;
            }
        }
        return new Storage(storage, 0, keys, Arrays.copyOf(patches, patchCount));
    }

    /**
     * Unsigned digits and scale of a token as a decimal (magnitude / 10^scale), or -1
     * when it has none within 2^53 and scale 22. The sign is the value's sign bit.
     */
    private static int decimal(String source, int i, long[] mantissas)
    {
        int exponentAt = Math.max(source.indexOf('e'), source.indexOf('E'));
        String coefficient = source.substring(source.startsWith("-") ? 1 : 0, exponentAt < 0 ? source.length() : exponentAt);
        int exponent = exponentAt < 0 ? 0 : Integer.parseInt(source.substring(exponentAt + 1).replace("+", ""));
        int point = coefficient.indexOf('.');
        String digits = point < 0 ? coefficient : coefficient.substring(0, point) + coefficient.substring(point + 1);
        long scale = (point < 0 ? 0 : coefficient.length() - point - 1) - (long) exponent;
        if (digits.length() > 18 || scale > MeshBinary.MAX_SCALE || scale < -18) return -1;
        long mantissa = Long.parseLong(digits);
        try
        {
            for (; scale < 0; scale++) mantissa = Math.multiplyExact(mantissa, 10);
        }
        catch (ArithmeticException tooLarge)
        {
            return -1;
        }
        if (mantissa > 1L << 53) return -1;
        mantissas[i] = mantissa;
        return (int) scale;
    }

    /**
     * Decimal keys at the smallest scale that leaves at most {@code patchLimit} values
     * out; a value is kept only if it decodes to the same float and double.
     */
    private static Storage decimalStorage(double[] values, float[] floats, long[] mantissas, int[] scales, int patchLimit)
    {
        int count = values.length;
        int[] histogram = new int[MeshBinary.MAX_SCALE + 1];
        int outside = 0;
        for (int s : scales)
            if (s < 0) outside++;
            else histogram[s]++;
        int scale = MeshBinary.MAX_SCALE;
        for (int s = MeshBinary.MAX_SCALE, above = outside; s >= 0 && above <= patchLimit; above += histogram[s--]) scale = s;
        if (outside > patchLimit) return null;
        double divisor = MeshBinary.pow10(scale);
        long[] keys = new long[count];
        boolean[] patched = new boolean[count];
        int[] patches = new int[patchLimit];
        int patchCount = 0;
        long min = Long.MAX_VALUE, max = Long.MIN_VALUE;
        for (int i = 0; i < count; i++)
        {
            long magnitude = scales[i] >= 0 && scales[i] <= scale ? scaled(mantissas[i], scale - scales[i]) : -1;
            long key = Double.doubleToRawLongBits(values[i]) < 0 ? ~magnitude : magnitude;
            boolean exact = magnitude >= 0
                    && Double.doubleToRawLongBits(MeshBinary.decimalDouble(key, divisor)) == Double.doubleToRawLongBits(values[i])
                    && Float.floatToRawIntBits(MeshBinary.decimalFloat(key, scale, divisor)) == Float.floatToRawIntBits(floats[i]);
            if (exact)
            {
                keys[i] = key;
                min = Math.min(min, key);
                max = Math.max(max, key);
            }
            else
            {
                if (patchCount == patchLimit) return null;
                patches[patchCount++] = i;
                patched[i] = true;
            }
        }
        if (patchCount > 0)
        {
            // A patched value equal to a kept one takes its key, so keys stay a function of the value.
            var kept = new java.util.HashMap<Long, Long>();
            for (int p = 0; p < patchCount; p++) kept.put(Double.doubleToRawLongBits(values[patches[p]]), null);
            for (int i = 0; i < count; i++)
                if (!patched[i]) kept.replace(Double.doubleToRawLongBits(values[i]), null, keys[i]);
            for (int p = 0; p < patchCount; p++)
            {
                int i = patches[p];
                Long same = kept.get(Double.doubleToRawLongBits(values[i]));
                keys[i] = same != null ? same : Math.max(min, Math.min(max, Math.round(values[i] * divisor)));
            }
        }
        boolean narrow = true;
        for (long key : keys)
            if ((key << 1 ^ key >> 63) >>> 32 != 0) narrow = false;
        return new Storage(narrow ? MeshBinary.DECIMAL32 : MeshBinary.DECIMAL64, scale, keys, Arrays.copyOf(patches, patchCount));
    }

    /** magnitude * 10^shift, or -1 beyond 2^53. */
    private static long scaled(long magnitude, int shift)
    {
        for (int s = 0; s < shift; s++)
        {
            if (magnitude > (1L << 53) / 10) return -1;
            magnitude *= 10;
        }
        return magnitude > 1L << 53 ? -1 : magnitude;
    }

    private void string()
    {
        pos++;
        while (true)
        {
            byte b = json[pos++];
            if (b == '"') return;
            if (b == '\\') pos++;
            else if ((b & 0xFF) < 0x20) throw new IllegalArgumentException();
        }
    }

    private void literal(String word)
    {
        for (int i = 0; i < word.length(); i++)
            if (json[pos + i] != word.charAt(i)) throw new IllegalArgumentException();
        pos += word.length();
    }

    /** End of a strict JSON number starting at {@code at}, or -1. */
    private int numberEnd(int at)
    {
        int i = at;
        if (json[i] == '-') i++;
        if (json[i] == '0') i++;
        else if (json[i] >= '1' && json[i] <= '9') while (isDigit(json[i])) i++;
        else return -1;
        if (json[i] == '.')
        {
            i++;
            if (!isDigit(json[i])) return -1;
            while (isDigit(json[i])) i++;
        }
        if (json[i] == 'e' || json[i] == 'E')
        {
            i++;
            if (json[i] == '+' || json[i] == '-') i++;
            if (!isDigit(json[i])) return -1;
            while (isDigit(json[i])) i++;
        }
        return i;
    }

    private static boolean isDigit(byte b)
    {
        return b >= '0' && b <= '9';
    }

    private void skipWhitespace()
    {
        pos = whitespaceEnd(pos);
    }

    private int whitespaceEnd(int at)
    {
        while (at < json.length && (json[at] == ' ' || json[at] == '\n' || json[at] == '\r' || json[at] == '\t')) at++;
        return at;
    }

    private String ascii(int from, int to)
    {
        return new String(json, from, to - from, StandardCharsets.US_ASCII);
    }

    private byte[] write() throws IOException
    {
        var skeleton = new ByteArrayOutputStream(json.length / 8 + 1024);
        int[] offsets = new int[encoded.size()], markerLengths = new int[encoded.size()];
        int from = 0;
        for (int i = 0; i < encoded.size(); i++)
        {
            Encoded array = encoded.get(i);
            skeleton.write(json, from, array.start() - from);
            byte[] marker = ("\"\\u0001SMB" + i + "\"").getBytes(StandardCharsets.US_ASCII);
            offsets[i] = skeleton.size();
            markerLengths[i] = marker.length;
            skeleton.write(marker);
            from = array.shape().end;
        }
        skeleton.write(json, from, json.length - from);
        var bytes = new ByteArrayOutputStream(json.length / 3 + 1024);
        var out = new DataOutputStream(bytes);
        out.write(MeshBinary.MAGIC);
        out.writeByte(MeshBinary.VERSION);
        out.write(new byte[3]);
        out.writeLong(json.length);
        CRC32 crc = new CRC32();
        crc.update(json);
        out.writeInt((int) crc.getValue());
        out.write(sha256(json));
        out.writeInt(skeleton.size());
        skeleton.writeTo(out);
        out.writeInt(encoded.size());
        for (int i = 0; i < encoded.size(); i++)
        {
            Encoded array = encoded.get(i);
            Shape shape = array.shape();
            Choice choice = array.choice();
            out.writeInt(offsets[i]);
            out.writeInt(markerLengths[i]);
            out.writeByte(shape.counts.size());
            for (int level = 0; level < shape.counts.size(); level++)
            {
                out.writeInt(shape.counts.get(level));
                shortAscii(out, shape.open.get(level));
                shortAscii(out, shape.separator.get(level));
                shortAscii(out, shape.close.get(level));
            }
            out.writeByte(choice.storage());
            out.writeByte(choice.scale());
            out.writeByte(array.kinds());
            out.writeByte(choice.flags());
        }
        for (Encoded array : encoded) out.write(array.choice().block());
        out.flush();
        return bytes.toByteArray();
    }

    /** Records split into column groups, each group's rows deduplicated; recordLength 0 = plain. */
    private record Layout(int recordLength, int[] columns, int[][] firstRecord, byte[][] indices)
    {
        int stored()
        {
            int stored = 0;
            for (int g = 0; g < columns.length; g++) stored += firstRecord[g].length * columns[g];
            return stored;
        }
    }

    private record Choice(int storage, int scale, int flags, byte[] block) {}

    /**
     * The smallest after deflate of each storage, plain or as records whose
     * column groups are deduplicated (triangle lists repeat each corner, and
     * flat-shaded ones still repeat positions, UVs and normals separately),
     * each as byte planes or whole values, with or without deltas.
     */
    private static Choice choose(Candidate candidate) throws IOException
    {
        // Keys are functions of the value, so rows equal as doubles are equal in every storage.
        long[] keys = new long[candidate.count()];
        for (int i = 0; i < keys.length; i++) keys[i] = Double.doubleToRawLongBits(candidate.values()[i]);
        List<Integer> counts = candidate.shape().counts;
        int innermost = counts.get(counts.size() - 1);
        List<Layout> layouts = new ArrayList<>();
        layouts.add(new Layout(0, null, null, null));
        List<Integer> lengths = new ArrayList<>();
        for (int r : new int[] {innermost, 8, 6, 3})
            if (r >= 2 && r <= 64 && candidate.count() % r == 0 && !lengths.contains(r)) lengths.add(r);
        for (int r : lengths)
            for (int[] columns : columnGroups(r))
            {
                Layout layout = records(keys, r, columns);
                if (layout.stored() * 10L < candidate.count() * 8L) layouts.add(layout);
            }
        List<Variant> variants = new ArrayList<>();
        for (Storage storage : candidate.options())
            for (Layout layout : layouts)
                for (int delta : new int[] {0, layout.recordLength > 0 ? 1 : deltaStride(candidate)})
                    for (boolean interleaved : new boolean[] {false, true})
                        variants.add(new Variant(storage, layout, delta, interleaved));
        long[] sizes = new long[variants.size()];
        // Sizes only: blocks are rebuilt for the winner, so the parallel search holds few at once.
        IntStream.range(0, variants.size()).parallel().forEach(v ->
        {
            Variant variant = variants.get(v);
            try
            {
                sizes[v] = deflatedSize(block(candidate, variant.storage(), variant.layout(), variant.interleaved(), variant.delta()));
            }
            catch (IOException impossible)
            {
                throw new java.io.UncheckedIOException(impossible);
            }
        });
        int best = 0;
        for (int v = 1; v < sizes.length; v++) if (sizes[v] < sizes[best]) best = v;
        Variant variant = variants.get(best);
        Storage storage = variant.storage();
        int flags = (variant.layout().recordLength() > 0 ? MeshBinary.LAYOUT_RECORDS : 0)
                | (variant.interleaved() ? MeshBinary.LAYOUT_INTERLEAVED : 0) | (variant.delta() > 0 ? MeshBinary.LAYOUT_DELTA : 0)
                | (storage.patches().length > 0 ? MeshBinary.LAYOUT_PATCHES : 0);
        return new Choice(storage.storage(), storage.scale(), flags,
                block(candidate, storage, variant.layout(), variant.interleaved(), variant.delta()));
    }

    private record Variant(Storage storage, Layout layout, int delta, boolean interleaved) {}

    /** Whole records, and the vertex splits position / UV / normal (8) or position / colour (6). */
    private static List<int[]> columnGroups(int recordLength)
    {
        List<int[]> groups = new ArrayList<>();
        groups.add(new int[] {recordLength});
        if (recordLength == 8) groups.add(new int[] {3, 2, 3});
        if (recordLength == 6) groups.add(new int[] {3, 3});
        if (recordLength == 7) groups.add(new int[] {1, 3, 3});
        return groups;
    }

    /** The innermost dimension, or else the usual vertex strides: neighbouring records are alike. */
    private static int deltaStride(Candidate candidate)
    {
        List<Integer> counts = candidate.shape().counts;
        int innermost = counts.get(counts.size() - 1);
        if (innermost >= 2 && innermost <= 64) return innermost;
        for (int r : new int[] {8, 6, 3}) if (candidate.count() % r == 0) return r;
        return 1;
    }

    private static long deflatedSize(byte[] bytes)
    {
        var deflater = new java.util.zip.Deflater(6, true);
        try
        {
            deflater.setInput(bytes);
            deflater.finish();
            byte[] sink = new byte[1 << 16];
            long size = 0;
            while (!deflater.finished()) size += deflater.deflate(sink);
            return size;
        }
        finally
        {
            deflater.end();
        }
    }

    private static Layout records(long[] keys, int r, int[] columns)
    {
        int records = keys.length / r;
        int[][] firstRecord = new int[columns.length][];
        byte[][] indices = new byte[columns.length][];
        int capacity = Integer.highestOneBit(Math.max(4, records)) * 4;
        int[] table = new int[capacity];
        int[] first = new int[records];
        int start = 0;
        for (int g = 0; g < columns.length; g++)
        {
            int width = columns[g];
            Arrays.fill(table, -1);
            int unique = 0;
            var stream = new ByteArrayOutputStream(records + 16);
            for (int record = 0; record < records; record++)
            {
                int base = record * r + start;
                long hash = 0;
                for (int k = 0; k < width; k++) hash = (hash + keys[base + k]) * 0x9E3779B97F4A7C15L;
                int slot = (int) (hash ^ hash >>> 31) & capacity - 1;
                int found = -1;
                while (table[slot] >= 0)
                {
                    int other = first[table[slot]] * r + start;
                    boolean same = true;
                    for (int k = 0; k < width && same; k++) same = keys[other + k] == keys[base + k];
                    if (same)
                    {
                        found = table[slot];
                        break;
                    }
                    slot = slot + 1 & capacity - 1;
                }
                long distance;
                if (found < 0)
                {
                    table[slot] = unique;
                    first[unique++] = record;
                    distance = 0;
                }
                else distance = unique - found;
                while (distance >= 0x80)
                {
                    stream.write((int) (distance & 0x7F) | 0x80);
                    distance >>>= 7;
                }
                stream.write((int) distance);
            }
            firstRecord[g] = Arrays.copyOf(first, unique);
            indices[g] = stream.toByteArray();
            start += width;
        }
        return new Layout(r, columns, firstRecord, indices);
    }

    private static byte[] block(Candidate candidate, Storage storage, Layout layout, boolean interleaved, int delta)
            throws IOException
    {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        if (candidate.integerBits() != null) out.write(candidate.integerBits());
        if (storage.patches().length > 0)
        {
            out.writeInt(storage.patches().length);
            for (int i : storage.patches())
            {
                out.writeInt(i);
                out.writeLong(Double.doubleToRawLongBits(candidate.values()[i]));
                out.writeInt(Float.floatToRawIntBits(candidate.floats()[i]));
            }
        }
        long[] keys = storage.keys();
        long[] signed;
        int[] segmentLength, segmentStride;
        if (layout.recordLength > 0)
        {
            out.writeInt(layout.recordLength);
            out.writeByte(layout.columns.length);
            for (int g = 0; g < layout.columns.length; g++)
            {
                out.writeByte(layout.columns[g]);
                out.writeInt(layout.firstRecord[g].length);
                out.writeInt(layout.indices[g].length);
                out.write(layout.indices[g]);
            }
            signed = new long[layout.stored()];
            segmentLength = new int[layout.columns.length];
            segmentStride = layout.columns.clone();
            int at = 0, start = 0;
            for (int g = 0; g < layout.columns.length; g++)
            {
                for (int record : layout.firstRecord[g])
                    for (int k = 0; k < layout.columns[g]; k++) signed[at++] = keys[record * layout.recordLength + start + k];
                segmentLength[g] = layout.firstRecord[g].length * layout.columns[g];
                start += layout.columns[g];
            }
        }
        else
        {
            if (delta > 0) out.writeByte(delta);
            signed = keys;
            segmentLength = new int[] {keys.length};
            segmentStride = new int[] {delta};
        }
        int width = storage.width();
        boolean zigzag = delta > 0 || storage.storage() == MeshBinary.DECIMAL32 || storage.storage() == MeshBinary.DECIMAL64;
        int stored = signed.length;
        byte[] planes = new byte[stored * width];
        int segment = 0, segmentStart = 0;
        for (int i = 0; i < stored; i++)
        {
            while (i >= segmentStart + segmentLength[segment]) segmentStart += segmentLength[segment++];
            int stride = segmentStride[segment];
            boolean previous = delta > 0 && i - stride >= segmentStart;
            long bits;
            if (width == 4)
            {
                int v = (int) signed[i] - (previous ? (int) signed[i - stride] : 0);
                bits = (zigzag ? v << 1 ^ v >> 31 : v) & 0xFFFFFFFFL;
            }
            else
            {
                long v = signed[i] - (previous ? signed[i - stride] : 0);
                bits = zigzag ? v << 1 ^ v >> 63 : v;
            }
            for (int plane = 0; plane < width; plane++)
                planes[interleaved ? i * width + plane : plane * stored + i] = (byte) (bits >>> (8 * (width - 1 - plane)));
        }
        out.write(planes);
        out.flush();
        return bytes.toByteArray();
    }

    private static void shortAscii(DataOutputStream out, String value) throws IOException
    {
        byte[] bytes = value.getBytes(StandardCharsets.US_ASCII);
        out.writeByte(bytes.length);
        out.write(bytes);
    }

    /**
     * Decodes the binary and regenerates the JSON: every byte must equal the source,
     * and every number token inside a cut-out array must parse to the decoded float
     * and double of its element.
     */
    private static void verify(byte[] json, byte[] binary, List<Encoded> encoded) throws IOException
    {
        MeshBinary decoded = MeshBinary.read(new java.io.ByteArrayInputStream(binary));
        var checker = new Checker(json, decoded, encoded);
        decoded.writeJson(checker);
        if (checker.at != json.length || checker.entered != encoded.size()) throw new IOException("Binary mesh regeneration is short");
        if (!Arrays.equals(decoded.sourceSha256(), sha256(json))) throw new IOException("Binary mesh digest differs");
    }

    private static final class Checker extends OutputStream
    {
        private final byte[] json;
        private final MeshBinary decoded;
        private final List<Encoded> encoded;
        private final byte[] token = new byte[MeshNumberText.MAX_LENGTH];
        long at;
        int entered;
        private int array = -1, tokenLength, element;
        private long arrayEnd;
        private float[] floats;
        private double[] doubles;

        Checker(byte[] json, MeshBinary decoded, List<Encoded> encoded)
        {
            this.json = json;
            this.decoded = decoded;
            this.encoded = encoded;
        }

        @Override
        public void write(int b) throws IOException
        {
            write(new byte[] {(byte) b}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException
        {
            if (at + length > json.length || !Arrays.equals(bytes, offset, offset + length, json, (int) at, (int) at + length))
                throw new IOException("Binary mesh regeneration differs at byte " + at);
            for (int i = 0; i < length; i++) step(bytes[offset + i]);
        }

        private void step(byte b) throws IOException
        {
            if (array < 0 && entered < encoded.size() && at == encoded.get(entered).start())
            {
                array = entered++;
                arrayEnd = encoded.get(array).shape().end;
                floats = decoded.floats(array);
                doubles = decoded.doubles(array);
                element = 0;
            }
            at++;
            if (array < 0) return;
            if (b == '-' || b == '+' || b == '.' || b == 'e' || b == 'E' || b >= '0' && b <= '9')
            {
                if (tokenLength == token.length) throw new IOException("Binary mesh number too long");
                token[tokenLength++] = b;
            }
            else if (tokenLength > 0) number();
            if (at == arrayEnd)
            {
                if (tokenLength > 0) number();
                if (element != floats.length || doubles.length != floats.length)
                    throw new IOException("Binary mesh array " + array + " length differs");
                array = -1;
                floats = null;
                doubles = null;
            }
        }

        private void number() throws IOException
        {
            String text = new String(token, 0, tokenLength, StandardCharsets.US_ASCII);
            tokenLength = 0;
            int k = element++;
            if (k >= floats.length || Float.floatToRawIntBits(Float.parseFloat(text)) != Float.floatToRawIntBits(floats[k])
                    || Double.doubleToRawLongBits(Double.parseDouble(text)) != Double.doubleToRawLongBits(doubles[k]))
                throw new IOException("Binary mesh value differs at array " + array + " index " + k);
        }
    }

    static byte[] sha256(byte[] bytes)
    {
        try
        {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        }
        catch (NoSuchAlgorithmException impossible)
        {
            throw new IllegalStateException(impossible);
        }
    }

    private static boolean contains(byte[] haystack, byte[] needle)
    {
        outer:
        for (int i = 0; i + needle.length <= haystack.length; i++)
        {
            for (int k = 0; k < needle.length; k++) if (haystack[i + k] != needle[k]) continue outer;
            return true;
        }
        return false;
    }

    private record Candidate(int start, Shape shape, int kinds, byte[] integerBits,
                             double[] values, float[] floats, List<Storage> options)
    {
        int count()
        {
            return values.length;
        }
    }

    /** An array as it goes into the binary; its parsed values are dropped once encoded. */
    private record Encoded(int start, Shape shape, int kinds, int count, Choice choice) {}

    private record Pending(int start, Shape shape, CompletableFuture<Encoded> result) {}
}
