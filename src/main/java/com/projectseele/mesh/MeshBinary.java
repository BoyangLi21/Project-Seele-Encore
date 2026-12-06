package com.projectseele.mesh;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/**
 * A mesh JSON resource stored as its JSON text with the long number arrays cut
 * out ("skeleton") plus those arrays as binary values. Decoding gives either
 * the exact source bytes back (checked against the stored length and CRC32)
 * or the arrays straight as float[] for the triangle mesh loader.
 *
 * <pre>
 * "SMB1", u8 version, 3 reserved
 * u64 source length, u32 source CRC32, 32-byte source SHA-256
 * u32 skeleton length, skeleton: UTF-8 JSON, each cut array replaced by the string "\u0001SMB&lt;index&gt;"
 * u32 array count, then per array:
 *   u32 skeleton offset of its marker, u32 marker length
 *   u8 nesting levels; per level, outermost first: u32 element count,
 *      u8-length ASCII after '[', between elements, before ']'
 *   u8 storage (1 float32 bits, 2 float64 bits, 3 / 4 decimal key in 4 / 8 bytes)
 *   u8 decimal scale, u8 kinds (0 floats, 1 integers, 2 mixed),
 *   u8 layout (bit 0 records, bit 1 whole values, bit 2 delta, bit 3 patches)
 * then per array, in the same order:
 *   kinds 2: bitmap, bit set = integer token, (count + 7) / 8 bytes
 *   patches: u32 count; per patch, ascending: u32 element index, u64 double bits, u32 float bits
 *            (values the storage cannot hold exactly; the stored value at that element is a placeholder)
 *   records: u32 record length, u8 column groups; per group: u8 columns, u32 unique rows, u32 index bytes,
 *            indices (varint per record: 0 = next new row, d = d rows back); the stored values are the
 *            groups' unique-row tables one after another
 *   delta without records: u8 stride (with records the stride of each table is its group's columns)
 *   stored values, most significant byte first: byte planes (all first bytes, then all second bytes...)
 *   or, with bit 1, whole values one after another
 * </pre>
 * A stored value is the signed view (float bits as a signed integer, or the
 * decimal key), zigzag-coded for decimals and for deltas; with delta it is
 * zigzag(v[i] - v[i - stride]). Integers are big-endian. A decimal key k >= 0
 * is mantissa k, and k < 0 is mantissa ~k negated (so -0.0 is ~0); the value is
 * mantissa / 10^scale with scale at most 22 and mantissa within 2^53, so that
 * division is the correctly rounded parse. Number text is Python's repr for
 * floats and plain digits for integers.
 */
public final class MeshBinary
{
    public static final String SUFFIX = ".smb";
    /** Skeleton marker value prefix; the encoder refuses sources containing U+0001. */
    public static final String MARKER = "\u0001SMB";
    static final byte[] MAGIC = {'S', 'M', 'B', '1'};
    static final int VERSION = 1;
    static final int FLOAT32 = 1, FLOAT64 = 2, DECIMAL32 = 3, DECIMAL64 = 4;
    static final int KINDS_FLOAT = 0, KINDS_INTEGER = 1, KINDS_MIXED = 2;
    static final int LAYOUT_RECORDS = 1, LAYOUT_INTERLEAVED = 2, LAYOUT_DELTA = 4, LAYOUT_PATCHES = 8;
    static final int MAX_LEVELS = 8, MAX_SCALE = 22;
    private static final double[] POW10 = new double[MAX_SCALE + 1];
    private static final float[] FLOAT_POW10 = new float[11];

    static
    {
        double power = 1;
        for (int i = 0; i <= MAX_SCALE; i++, power *= 10) POW10[i] = power;
        float floatPower = 1;
        for (int i = 0; i < FLOAT_POW10.length; i++, floatPower *= 10) FLOAT_POW10[i] = floatPower;
    }

    private final long sourceLength;
    private final int sourceCrc;
    private final byte[] sourceSha256;
    private final byte[] skeleton;
    private final Array[] arrays;

    private MeshBinary(long sourceLength, int sourceCrc, byte[] sourceSha256, byte[] skeleton, Array[] arrays)
    {
        this.sourceLength = sourceLength;
        this.sourceCrc = sourceCrc;
        this.sourceSha256 = sourceSha256;
        this.skeleton = skeleton;
        this.arrays = arrays;
    }

    /** The binary resource that stands for a JSON resource path. */
    public static String binaryPath(String jsonPath)
    {
        return jsonPath + SUFFIX;
    }

    public static MeshBinary read(InputStream input) throws IOException
    {
        var data = new DataInputStream(input);
        byte[] magic = new byte[4];
        data.readFully(magic);
        if (magic[0] != MAGIC[0] || magic[1] != MAGIC[1] || magic[2] != MAGIC[2] || magic[3] != MAGIC[3])
            throw new IOException("Not a SEELE binary mesh");
        int version = data.readUnsignedByte();
        if (version != VERSION) throw new IOException("Unsupported binary mesh version " + version);
        data.skipNBytes(3);
        long sourceLength = data.readLong();
        int sourceCrc = data.readInt();
        byte[] sha = new byte[32];
        data.readFully(sha);
        byte[] skeleton = new byte[length(data.readInt())];
        data.readFully(skeleton);
        Array[] arrays = new Array[length(data.readInt())];
        int previousEnd = 0;
        for (int i = 0; i < arrays.length; i++)
        {
            int offset = data.readInt(), markerLength = data.readInt();
            if (offset < previousEnd || markerLength <= 0 || (long) offset + markerLength > skeleton.length)
                throw new IOException("Invalid binary mesh marker");
            previousEnd = offset + markerLength;
            int levels = data.readUnsignedByte();
            if (levels < 1 || levels > MAX_LEVELS) throw new IOException("Invalid binary mesh nesting");
            int[] counts = new int[levels];
            String[] open = new String[levels], separator = new String[levels], close = new String[levels];
            long count = 1;
            for (int level = 0; level < levels; level++)
            {
                counts[level] = data.readInt();
                count *= counts[level];
                if (counts[level] <= 0 || count > Integer.MAX_VALUE - 16) throw new IOException("Invalid binary mesh array size");
                open[level] = spacing(data);
                separator[level] = spacing(data);
                close[level] = spacing(data);
            }
            int storage = data.readUnsignedByte(), scale = data.readUnsignedByte();
            int kinds = data.readUnsignedByte(), layout = data.readUnsignedByte();
            if (storage < FLOAT32 || storage > DECIMAL64 || scale > MAX_SCALE || kinds > KINDS_MIXED
                    || layout > (LAYOUT_RECORDS | LAYOUT_INTERLEAVED | LAYOUT_DELTA | LAYOUT_PATCHES))
                throw new IOException("Invalid binary mesh array");
            arrays[i] = new Array(offset, markerLength, counts, open, separator, close, (int) count, storage, scale, kinds, layout);
        }
        for (Array array : arrays) readValues(data, array);
        if (data.read() != -1) throw new IOException("Trailing binary mesh data");
        return new MeshBinary(sourceLength, sourceCrc, sha, skeleton, arrays);
    }

    private static void readValues(DataInputStream data, Array array) throws IOException
    {
        if (array.kinds == KINDS_MIXED)
        {
            array.integerBits = new byte[(array.count + 7) >>> 3];
            data.readFully(array.integerBits);
        }
        if ((array.layout & LAYOUT_PATCHES) != 0)
        {
            int patches = data.readInt();
            if (patches <= 0 || patches > array.count) throw new IOException("Invalid binary mesh patches");
            array.patchIndex = new int[patches];
            array.patchDouble = new long[patches];
            array.patchFloat = new int[patches];
            for (int p = 0; p < patches; p++)
            {
                array.patchIndex[p] = data.readInt();
                array.patchDouble[p] = data.readLong();
                array.patchFloat[p] = data.readInt();
                if (array.patchIndex[p] < (p == 0 ? 0 : array.patchIndex[p - 1] + 1) || array.patchIndex[p] >= array.count)
                    throw new IOException("Invalid binary mesh patch index");
            }
        }
        long stored = array.count;
        if ((array.layout & LAYOUT_RECORDS) != 0)
        {
            array.recordLength = data.readInt();
            int groups = data.readUnsignedByte();
            if (array.recordLength <= 0 || array.count % array.recordLength != 0 || groups == 0)
                throw new IOException("Invalid binary mesh records");
            array.columns = new int[groups];
            array.uniqueRows = new int[groups];
            array.indices = new byte[groups][];
            int columns = 0;
            stored = 0;
            for (int g = 0; g < groups; g++)
            {
                array.columns[g] = data.readUnsignedByte();
                array.uniqueRows[g] = data.readInt();
                if (array.columns[g] == 0 || array.uniqueRows[g] < 0 || array.uniqueRows[g] > array.count / array.recordLength)
                    throw new IOException("Invalid binary mesh column group");
                columns += array.columns[g];
                stored += (long) array.uniqueRows[g] * array.columns[g];
                array.indices[g] = new byte[length(data.readInt())];
                data.readFully(array.indices[g]);
            }
            if (columns != array.recordLength) throw new IOException("Binary mesh column groups do not fill a record");
        }
        else if ((array.layout & LAYOUT_DELTA) != 0)
        {
            array.deltaStride = data.readUnsignedByte();
            if (array.deltaStride == 0) throw new IOException("Invalid binary mesh delta");
        }
        array.planes = new byte[length(stored * array.width())];
        data.readFully(array.planes);
        if ((array.layout & LAYOUT_INTERLEAVED) != 0) array.planes = planes(array.planes, array.width());
    }

    public long sourceLength()
    {
        return sourceLength;
    }

    /** CRC32 of the source JSON bytes. */
    public long sourceCrc32()
    {
        return sourceCrc & 0xFFFFFFFFL;
    }

    public byte[] sourceSha256()
    {
        return sourceSha256.clone();
    }

    /** The JSON text with each binary array replaced by a marker string. */
    public byte[] skeleton()
    {
        return skeleton;
    }

    public int arrayCount()
    {
        return arrays.length;
    }

    Array array(int index)
    {
        return arrays[index];
    }

    /** Whether array {@code index} was a flat number array (and not nested). */
    public boolean flat(int index)
    {
        return arrays[index].counts.length == 1;
    }

    /** The array a skeleton string value stands for, or -1 if it is not a marker. */
    public int markerIndex(String value)
    {
        if (!value.startsWith(MARKER) || value.length() > MARKER.length() + 10) return -1;
        try
        {
            int index = Integer.parseInt(value.substring(MARKER.length()));
            return index >= 0 && index < arrays.length && value.equals(MARKER + index) ? index : -1;
        }
        catch (NumberFormatException notMarker)
        {
            return -1;
        }
    }

    /** All numbers of one array in document order, each as Float.parseFloat reads its text. */
    public float[] floats(int index)
    {
        Array array = arrays[index];
        float[] values;
        double divisor = POW10[array.scale];
        if (array.width() == 4)
        {
            int[] stored = narrow(array);
            values = new float[stored.length];
            if (array.storage == FLOAT32) for (int i = 0; i < stored.length; i++) values[i] = Float.intBitsToFloat(stored[i]);
            else for (int i = 0; i < stored.length; i++) values[i] = decimalFloat(stored[i], array.scale, divisor);
        }
        else
        {
            long[] stored = wide(array);
            values = new float[stored.length];
            if (array.storage == FLOAT64) for (int i = 0; i < stored.length; i++) values[i] = (float) Double.longBitsToDouble(stored[i]);
            else for (int i = 0; i < stored.length; i++) values[i] = decimalFloat(stored[i], array.scale, divisor);
        }
        float[] result = values;
        if ((array.layout & LAYOUT_RECORDS) != 0) expand(array, values, result = new float[array.count]);
        if (array.patchIndex != null)
            for (int p = 0; p < array.patchIndex.length; p++) result[array.patchIndex[p]] = Float.intBitsToFloat(array.patchFloat[p]);
        return result;
    }

    /** All numbers of one array in document order, each as Double.parseDouble reads its text. */
    public double[] doubles(int index)
    {
        Array array = arrays[index];
        double[] values;
        double divisor = POW10[array.scale];
        if (array.width() == 4)
        {
            int[] stored = narrow(array);
            values = new double[stored.length];
            if (array.storage == FLOAT32) for (int i = 0; i < stored.length; i++) values[i] = Float.intBitsToFloat(stored[i]);
            else for (int i = 0; i < stored.length; i++) values[i] = decimalDouble(stored[i], divisor);
        }
        else
        {
            long[] stored = wide(array);
            values = new double[stored.length];
            if (array.storage == FLOAT64) for (int i = 0; i < stored.length; i++) values[i] = Double.longBitsToDouble(stored[i]);
            else for (int i = 0; i < stored.length; i++) values[i] = decimalDouble(stored[i], divisor);
        }
        double[] result = values;
        if ((array.layout & LAYOUT_RECORDS) != 0) expand(array, values, result = new double[array.count]);
        if (array.patchIndex != null)
            for (int p = 0; p < array.patchIndex.length; p++) result[array.patchIndex[p]] = Double.longBitsToDouble(array.patchDouble[p]);
        return result;
    }

    /** Double.parseDouble of a decimal key's value: magnitude k, or ~k negated. */
    static double decimalDouble(long key, double divisor)
    {
        return key >= 0 ? key / divisor : -(~key / divisor);
    }

    /** Float.parseFloat of a decimal key's value. */
    static float decimalFloat(long key, int scale, double divisor)
    {
        long magnitude = key >= 0 ? key : ~key;
        float value = scale < FLOAT_POW10.length && magnitude <= 1 << 24 ? magnitude / FLOAT_POW10[scale] : (float) (magnitude / divisor);
        return key >= 0 ? value : -value;
    }

    static double pow10(int scale)
    {
        return POW10[scale];
    }

    /** Stored 4-byte values as signed views: zigzag and delta undone. */
    private static int[] narrow(Array array)
    {
        byte[] p = array.planes;
        int n = p.length / 4;
        int[] values = new int[n];
        for (int i = 0; i < n; i++)
            values[i] = (p[i] & 0xFF) << 24 | (p[n + i] & 0xFF) << 16 | (p[2 * n + i] & 0xFF) << 8 | p[3 * n + i] & 0xFF;
        boolean delta = (array.layout & LAYOUT_DELTA) != 0;
        if (delta || array.storage == DECIMAL32)
            for (int i = 0; i < n; i++) values[i] = values[i] >>> 1 ^ -(values[i] & 1);
        if (delta)
        {
            int start = 0;
            for (int segment = 0; segment < segments(array); segment++)
            {
                int stride = stride(array, segment), end = start + length(array, segment);
                for (int i = start + stride; i < end; i++) values[i] += values[i - stride];
                start = end;
            }
        }
        return values;
    }

    /** Stored 8-byte values as signed views: zigzag and delta undone. */
    private static long[] wide(Array array)
    {
        byte[] p = array.planes;
        int n = p.length / 8;
        long[] values = new long[n];
        for (int i = 0; i < n; i++)
        {
            long bits = 0;
            for (int plane = 0; plane < 8; plane++) bits = bits << 8 | (p[plane * n + i] & 0xFF);
            values[i] = bits;
        }
        boolean delta = (array.layout & LAYOUT_DELTA) != 0;
        if (delta || array.storage == DECIMAL64)
            for (int i = 0; i < n; i++) values[i] = values[i] >>> 1 ^ -(values[i] & 1);
        if (delta)
        {
            int start = 0;
            for (int segment = 0; segment < segments(array); segment++)
            {
                int stride = stride(array, segment), end = start + length(array, segment);
                for (int i = start + stride; i < end; i++) values[i] += values[i - stride];
                start = end;
            }
        }
        return values;
    }

    /** Delta runs within each column group's table, or over the whole plain array. */
    private static int segments(Array array)
    {
        return array.columns == null ? 1 : array.columns.length;
    }

    private static int stride(Array array, int segment)
    {
        return array.columns == null ? array.deltaStride : array.columns[segment];
    }

    private static int length(Array array, int segment)
    {
        return array.columns == null ? array.planes.length / array.width() : array.uniqueRows[segment] * array.columns[segment];
    }

    /** Rebuilds every record from its column groups' table rows. */
    private static void expand(Array array, Object stored, Object result)
    {
        int groups = array.columns.length, recordLength = array.recordLength;
        int[] tableStart = new int[groups], columnStart = new int[groups], next = new int[groups], at = new int[groups];
        for (int g = 1; g < groups; g++)
        {
            tableStart[g] = tableStart[g - 1] + array.uniqueRows[g - 1] * array.columns[g - 1];
            columnStart[g] = columnStart[g - 1] + array.columns[g - 1];
        }
        for (int out = 0; out < array.count; out += recordLength)
        {
            for (int g = 0; g < groups; g++)
            {
                byte[] indices = array.indices[g];
                long distance = 0;
                int shift = 0, b;
                do
                {
                    b = indices[at[g]++];
                    distance |= (long) (b & 0x7F) << shift;
                    shift += 7;
                }
                while (b < 0);
                int row = distance == 0 ? next[g]++ : next[g] - (int) distance;
                if (row < 0 || row >= array.uniqueRows[g]) throw new IllegalStateException("Binary mesh row out of range");
                int columns = array.columns[g];
                System.arraycopy(stored, tableStart[g] + row * columns, result, out + columnStart[g], columns);
            }
        }
    }

    /** Whole values one after another, most significant byte first, regrouped into byte planes. */
    private static byte[] planes(byte[] interleaved, int width)
    {
        int n = interleaved.length / width;
        byte[] planes = new byte[interleaved.length];
        for (int i = 0; i < n; i++)
            for (int plane = 0; plane < width; plane++) planes[plane * n + i] = interleaved[i * width + plane];
        return planes;
    }

    /** Whether element {@code k} of array {@code index} is written as an integer. */
    boolean integer(int index, int k)
    {
        Array array = arrays[index];
        return array.kinds == KINDS_INTEGER || array.kinds == KINDS_MIXED && (array.integerBits[k >>> 3] & (1 << (k & 7))) != 0;
    }

    /** JSON text of one array, exactly as it stood in the source. */
    public String arrayJson(int index) throws IOException
    {
        var out = new ByteArrayOutputStream();
        writeArray(index, out, new CRC32());
        return out.toString(StandardCharsets.US_ASCII);
    }

    /** Returns the number of bytes written. */
    private long writeArray(int index, OutputStream output, CRC32 crc) throws IOException
    {
        Array array = arrays[index];
        // Decimal keys print straight from their digits; float storage and patches go through Ryu.
        boolean decimal = array.storage == DECIMAL32 || array.storage == DECIMAL64;
        long[] keys = decimal ? keys(array) : null;
        double[] values = decimal ? null : doubles(index);
        double divisor = POW10[array.scale];
        int levels = array.counts.length;
        byte[][] open = ascii(array.open), separator = ascii(array.separator), close = ascii(array.close);
        var text = new Text(output, crc);
        int[] position = new int[levels];
        for (int level = 0; level < levels; level++) text.put('[').put(open[level]);
        int nextPatch = 0;
        for (int i = 0; i < array.count; i++)
        {
            boolean patched = decimal && array.patchIndex != null && nextPatch < array.patchIndex.length
                    && array.patchIndex[nextPatch] == i;
            boolean integer = integer(index, i);
            text.reserve(MeshNumberText.MAX_LENGTH);
            int end;
            if (decimal && !patched && !integer) end = MeshNumberText.writeDecimal(text.chunk, text.length, keys[i], array.scale);
            else
            {
                double value = !decimal ? values[i]
                        : patched ? Double.longBitsToDouble(array.patchDouble[nextPatch++]) : decimalDouble(keys[i], divisor);
                end = integer ? MeshNumberText.writeInteger(text.chunk, text.length, value)
                        : MeshNumberText.writePythonFloat(text.chunk, text.length, value);
            }
            if (end < 0) throw new IOException("Binary mesh value has no JSON text");
            text.length = end;
            // Close finished levels innermost first, then open the next element.
            int level = levels - 1;
            while (level >= 0 && ++position[level] == array.counts[level])
            {
                position[level] = 0;
                text.put(close[level]).put(']');
                level--;
            }
            if (level >= 0)
            {
                text.put(separator[level]);
                for (int inner = level + 1; inner < levels; inner++) text.put('[').put(open[inner]);
            }
        }
        return text.finish();
    }

    /** Decimal keys of every element in document order. */
    private static long[] keys(Array array)
    {
        long[] stored;
        if (array.width() == 4)
        {
            int[] narrow = narrow(array);
            stored = new long[narrow.length];
            for (int i = 0; i < narrow.length; i++) stored[i] = narrow[i];
        }
        else stored = wide(array);
        if ((array.layout & LAYOUT_RECORDS) == 0) return stored;
        long[] result = new long[array.count];
        expand(array, stored, result);
        return result;
    }

    private static byte[][] ascii(String[] values)
    {
        byte[][] bytes = new byte[values.length][];
        for (int i = 0; i < values.length; i++) bytes[i] = values[i].getBytes(StandardCharsets.US_ASCII);
        return bytes;
    }

    /** Writes the source JSON bytes; throws at the end if they do not match the stored length and CRC32. */
    public void writeJson(OutputStream output) throws IOException
    {
        CRC32 crc = new CRC32();
        long written = 0;
        int from = 0;
        for (int i = 0; i < arrays.length; i++)
        {
            Array array = arrays[i];
            crc.update(skeleton, from, array.offset - from);
            output.write(skeleton, from, array.offset - from);
            written += array.offset - from;
            written += writeArray(i, output, crc);
            from = array.offset + array.markerLength;
        }
        crc.update(skeleton, from, skeleton.length - from);
        output.write(skeleton, from, skeleton.length - from);
        written += skeleton.length - from;
        if (written != sourceLength || (int) crc.getValue() != sourceCrc)
            throw new IOException("Binary mesh does not reproduce its source JSON");
    }

    /** The source JSON bytes, checked against the stored length and CRC32. */
    public byte[] json() throws IOException
    {
        if (sourceLength > Integer.MAX_VALUE - 16) throw new IOException("Binary mesh source too large for one array");
        var out = new ByteArrayOutputStream((int) sourceLength);
        writeJson(out);
        return out.toByteArray();
    }

    private static String spacing(DataInputStream data) throws IOException
    {
        byte[] bytes = new byte[data.readUnsignedByte()];
        data.readFully(bytes);
        for (byte b : bytes)
            if (b != ' ' && b != '\n' && b != '\r' && b != '\t' && b != ',') throw new IOException("Invalid binary mesh spacing");
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static int length(long length) throws IOException
    {
        if (length < 0 || length > Integer.MAX_VALUE - 16) throw new IOException("Invalid binary mesh length");
        return (int) length;
    }

    /** ASCII text written through in 64 KiB chunks. */
    private static final class Text
    {
        final byte[] chunk = new byte[1 << 16];
        int length;
        private final OutputStream output;
        private final CRC32 crc;
        private long written;

        Text(OutputStream output, CRC32 crc)
        {
            this.output = output;
            this.crc = crc;
        }

        Text put(char c) throws IOException
        {
            reserve(1);
            chunk[length++] = (byte) c;
            return this;
        }

        Text put(byte[] bytes) throws IOException
        {
            reserve(bytes.length);
            System.arraycopy(bytes, 0, chunk, length, bytes.length);
            length += bytes.length;
            return this;
        }

        /** Room for {@code count} more bytes; spacing is at most 255 bytes, so this always fits. */
        void reserve(int count) throws IOException
        {
            if (length + count > chunk.length) flush();
        }

        long finish() throws IOException
        {
            flush();
            return written;
        }

        private void flush() throws IOException
        {
            crc.update(chunk, 0, length);
            output.write(chunk, 0, length);
            written += length;
            length = 0;
        }
    }

    static final class Array
    {
        final int offset, markerLength, count, storage, scale, kinds, layout;
        final int[] counts;
        final String[] open, separator, close;
        byte[] integerBits, planes;
        byte[][] indices;
        int[] columns, uniqueRows, patchIndex, patchFloat;
        long[] patchDouble;
        int recordLength, deltaStride;

        Array(int offset, int markerLength, int[] counts, String[] open, String[] separator, String[] close,
              int count, int storage, int scale, int kinds, int layout)
        {
            this.offset = offset;
            this.markerLength = markerLength;
            this.counts = counts;
            this.open = open;
            this.separator = separator;
            this.close = close;
            this.count = count;
            this.storage = storage;
            this.scale = scale;
            this.kinds = kinds;
            this.layout = layout;
        }

        int width()
        {
            return storage == FLOAT32 || storage == DECIMAL32 ? 4 : 8;
        }
    }
}
