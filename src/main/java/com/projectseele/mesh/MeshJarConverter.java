package com.projectseele.mesh;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Copies a mod jar, replacing each mesh JSON entry (assets/projectseele/mesh/...json)
 * with its binary twin ({@link MeshBinary#SUFFIX}). Every other entry keeps its local
 * header and compressed bytes unchanged; only central directory offsets move. A JSON
 * the encoder refuses, or whose binary would not be smaller in the jar, stays as it
 * is. A binary entry next to its JSON is dropped (the JSON is what the game reads), so
 * running the tool on its own output changes nothing. {@code --restore} turns binary
 * entries back into their exact JSON.
 *
 * <pre>java -Xmx6g -cp projectseele.jar com.projectseele.mesh.MeshJarConverter [--restore] in.jar out.jar</pre>
 * Uses only the JDK and this package, so the mod jar itself is the classpath.
 */
public final class MeshJarConverter
{
    static final String MESH_PREFIX = "assets/projectseele/mesh/";
    private static final int LOCAL = 0x04034b50, CENTRAL = 0x02014b50, END = 0x06054b50, ZIP64_LOCATOR = 0x07064b50;
    private static final int UTF8_FLAG = 0x0800;

    public record Converted(String name, long jsonSize, long jsonCompressed, long binarySize, long binaryCompressed) {}

    public record Report(long inputSize, long outputSize, int entries, List<Converted> converted, List<String> keptJson,
                         int droppedStale) {}

    public static void main(String[] args) throws IOException
    {
        boolean restore = args.length == 3 && args[0].equals("--restore");
        if (args.length != 2 && !restore)
        {
            System.err.println("usage: MeshJarConverter [--restore] <in.jar> <out.jar>");
            System.exit(2);
        }
        Path input = Path.of(args[args.length - 2]), output = Path.of(args[args.length - 1]);
        Report report = restore ? restore(input, output) : convert(input, output);
        long jsonCompressed = 0, binaryCompressed = 0;
        for (Converted entry : report.converted())
        {
            System.out.printf("%s %s: JSON %d bytes (%d stored), binary %d bytes (%d stored)%n", restore ? "restored" : "converted", entry.name(), entry.jsonSize(),
                    entry.jsonCompressed(), entry.binarySize(), entry.binaryCompressed());
            jsonCompressed += entry.jsonCompressed();
            binaryCompressed += entry.binaryCompressed();
        }
        for (String name : report.keptJson()) System.out.println("kept as JSON " + name);
        System.out.printf("%d entries, %d mesh %s, %d kept as JSON, %d binaries dropped beside their JSON%n", report.entries(),
                report.converted().size(), restore ? "binaries restored" : "JSON converted", report.keptJson().size(), report.droppedStale());
        System.out.printf("mesh stored bytes: JSON %d, binary %d; jar %d -> %d%n", jsonCompressed, binaryCompressed,
                report.inputSize(), report.outputSize());
    }

    public static Report convert(Path input, Path output) throws IOException
    {
        return rewrite(input, output, false);
    }

    /** Each binary mesh without a JSON beside it becomes that JSON again, byte for byte. */
    public static Report restore(Path input, Path output) throws IOException
    {
        return rewrite(input, output, true);
    }

    private static Report rewrite(Path input, Path output, boolean restore) throws IOException
    {
        if (Files.exists(output) && Files.isSameFile(input, output)) throw new IOException("Output must not be the input jar");
        Path temporary = output.resolveSibling(output.getFileName() + ".tmp");
        try (FileChannel in = FileChannel.open(input, StandardOpenOption.READ))
        {
            List<Entry> entries = readCentralDirectory(in);
            Set<String> names = new HashSet<>();
            for (Entry entry : entries) names.add(entry.name);
            long[] starts = new long[entries.size() + 1];
            for (int i = 0; i < entries.size(); i++) starts[i] = entries.get(i).localOffset;
            starts[entries.size()] = centralOffset(in);
            Arrays.sort(starts);
            List<Converted> converted = new ArrayList<>();
            List<String> keptJson = new ArrayList<>();
            int dropped = 0;
            var central = new ByteArrayOutputStream();
            int written = 0;
            try (var out = new CountingOutput(new BufferedOutputStream(Files.newOutputStream(temporary), 1 << 20)))
            {
                for (Entry entry : entries)
                {
                    if (isMeshBinary(entry.name) && names.contains(entry.name.substring(0, entry.name.length() - MeshBinary.SUFFIX.length())))
                    {
                        dropped++;
                        continue;
                    }
                    long offset = out.count;
                    if (offset > 0xFFFFFFFFL) throw new IOException("Output jar would need zip64");
                    written++;
                    if (restore && isMeshBinary(entry.name))
                    {
                        byte[] json = MeshBinary.read(new java.io.ByteArrayInputStream(inflate(in, entry))).json();
                        byte[] deflated = deflate(json, Deflater.DEFAULT_COMPRESSION);
                        String name = entry.name.substring(0, entry.name.length() - MeshBinary.SUFFIX.length());
                        writeEntry(out, central, entry, name, json, deflated, offset);
                        converted.add(new Converted(name, json.length, deflated.length, entry.size, entry.compressedSize));
                        continue;
                    }
                    MeshBinaryEncoder.Result binary = !restore && isMeshJson(entry.name) ? MeshBinaryEncoder.encode(inflate(in, entry)) : null;
                    byte[] deflated = binary == null ? null : deflate(binary.binary(), Deflater.BEST_COMPRESSION);
                    if (deflated != null && deflated.length >= entry.compressedSize) binary = null;
                    if (binary == null)
                    {
                        if (!restore && isMeshJson(entry.name)) keptJson.add(entry.name);
                        long end = starts[Arrays.binarySearch(starts, entry.localOffset) + 1];
                        copy(in, entry.localOffset, end - entry.localOffset, out);
                        byte[] record = entry.central.clone();
                        ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN).putInt(42, (int) offset);
                        central.write(record);
                    }
                    else
                    {
                        byte[] data = binary.binary();
                        String name = MeshBinary.binaryPath(entry.name);
                        writeEntry(out, central, entry, name, data, deflated, offset);
                        converted.add(new Converted(entry.name, entry.size, entry.compressedSize, data.length, deflated.length));
                    }
                }
                long centralStart = out.count;
                if (centralStart + central.size() > 0xFFFFFFFFL) throw new IOException("Output jar would need zip64");
                central.writeTo(out);
                byte[] end = new byte[22];
                ByteBuffer.wrap(end).order(ByteOrder.LITTLE_ENDIAN).putInt(END).putShort((short) 0).putShort((short) 0)
                        .putShort((short) written).putShort((short) written).putInt(central.size()).putInt((int) centralStart)
                        .putShort((short) comment(in).length);
                out.write(end);
                out.write(comment(in));
            }
            catch (IOException | RuntimeException failure)
            {
                Files.deleteIfExists(temporary);
                throw failure;
            }
            Files.move(temporary, output, StandardCopyOption.REPLACE_EXISTING);
            return new Report(Files.size(input), Files.size(output), written, converted, keptJson, dropped);
        }
    }

    static boolean isMeshJson(String name)
    {
        return name.startsWith(MESH_PREFIX) && name.endsWith(".json");
    }

    static boolean isMeshBinary(String name)
    {
        return name.startsWith(MESH_PREFIX) && name.endsWith(".json" + MeshBinary.SUFFIX);
    }

    private static void writeEntry(OutputStream out, ByteArrayOutputStream central, Entry source, String name, byte[] data,
                                   byte[] deflated, long offset) throws IOException
    {
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        CRC32 crc = new CRC32();
        crc.update(data);
        int flags = source.flags & UTF8_FLAG;
        var local = ByteBuffer.allocate(30 + nameBytes.length).order(ByteOrder.LITTLE_ENDIAN);
        local.putInt(LOCAL).putShort((short) 20).putShort((short) flags).putShort((short) Deflater.DEFLATED)
                .putShort((short) source.time).putShort((short) source.date).putInt((int) crc.getValue())
                .putInt(deflated.length).putInt(data.length).putShort((short) nameBytes.length).putShort((short) 0).put(nameBytes);
        out.write(local.array());
        out.write(deflated);
        var record = ByteBuffer.allocate(46 + nameBytes.length).order(ByteOrder.LITTLE_ENDIAN);
        record.putInt(CENTRAL).putShort((short) source.versionMadeBy).putShort((short) 20).putShort((short) flags)
                .putShort((short) Deflater.DEFLATED).putShort((short) source.time).putShort((short) source.date)
                .putInt((int) crc.getValue()).putInt(deflated.length).putInt(data.length).putShort((short) nameBytes.length)
                .putShort((short) 0).putShort((short) 0).putShort((short) 0).putShort((short) 0).putInt(source.externalAttributes)
                .putInt((int) offset).put(nameBytes);
        central.write(record.array());
    }

    private static byte[] deflate(byte[] data, int level)
    {
        var deflater = new Deflater(level, true);
        try
        {
            deflater.setInput(data);
            deflater.finish();
            var out = new ByteArrayOutputStream(data.length / 2 + 64);
            byte[] buffer = new byte[1 << 16];
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
            return out.toByteArray();
        }
        finally
        {
            deflater.end();
        }
    }

    /** The entry's uncompressed bytes, checked against its size and CRC32. */
    static byte[] inflate(FileChannel in, Entry entry) throws IOException
    {
        if (entry.size > Integer.MAX_VALUE - 16) throw new IOException("Entry too large: " + entry.name);
        ByteBuffer header = read(in, entry.localOffset, 30);
        if (header.getInt(0) != LOCAL) throw new IOException("Bad local header: " + entry.name);
        long dataStart = entry.localOffset + 30 + (header.getShort(26) & 0xFFFF) + (header.getShort(28) & 0xFFFF);
        byte[] stored = new byte[(int) entry.compressedSize];
        read(in, dataStart, stored.length).get(stored);
        byte[] data;
        if (entry.method == 0) data = stored;
        else if (entry.method == Deflater.DEFLATED)
        {
            data = new byte[(int) entry.size];
            var inflater = new Inflater(true);
            try
            {
                inflater.setInput(stored);
                int length = inflater.inflate(data);
                if (length != data.length || !inflater.finished() && inflater.inflate(new byte[1]) != 0)
                    throw new IOException("Entry size differs: " + entry.name);
            }
            catch (DataFormatException corrupt)
            {
                throw new IOException("Corrupt entry " + entry.name, corrupt);
            }
            finally
            {
                inflater.end();
            }
        }
        else throw new IOException("Unsupported compression method " + entry.method + ": " + entry.name);
        CRC32 crc = new CRC32();
        crc.update(data);
        if ((int) crc.getValue() != entry.crc) throw new IOException("Entry CRC differs: " + entry.name);
        return data;
    }

    static final class Entry
    {
        byte[] central;
        String name;
        int versionMadeBy, flags, method, time, date, crc, externalAttributes;
        long compressedSize, size, localOffset;
    }

    static List<Entry> readCentralDirectory(FileChannel in) throws IOException
    {
        long endAt = endRecord(in);
        ByteBuffer end = read(in, endAt, 22);
        int count = end.getShort(10) & 0xFFFF;
        long size = end.getInt(12) & 0xFFFFFFFFL, offset = end.getInt(16) & 0xFFFFFFFFL;
        if (end.getShort(4) != 0 || end.getShort(6) != 0 || (end.getShort(8) & 0xFFFF) != count)
            throw new IOException("Multi-disk jars are not supported");
        if (endAt >= 20 && read(in, endAt - 20, 4).getInt(0) == ZIP64_LOCATOR || count == 0xFFFF || offset == 0xFFFFFFFFL)
            throw new IOException("zip64 jars are not supported");
        ByteBuffer directory = read(in, offset, (int) size);
        List<Entry> entries = new ArrayList<>(count);
        int at = 0;
        for (int i = 0; i < count; i++)
        {
            if (directory.getInt(at) != CENTRAL) throw new IOException("Bad central directory");
            int nameLength = directory.getShort(at + 28) & 0xFFFF, extraLength = directory.getShort(at + 30) & 0xFFFF;
            int commentLength = directory.getShort(at + 32) & 0xFFFF, length = 46 + nameLength + extraLength + commentLength;
            var entry = new Entry();
            entry.central = new byte[length];
            directory.get(at, entry.central);
            entry.versionMadeBy = directory.getShort(at + 4) & 0xFFFF;
            entry.flags = directory.getShort(at + 8) & 0xFFFF;
            entry.method = directory.getShort(at + 10) & 0xFFFF;
            entry.time = directory.getShort(at + 12) & 0xFFFF;
            entry.date = directory.getShort(at + 14) & 0xFFFF;
            entry.crc = directory.getInt(at + 16);
            entry.compressedSize = directory.getInt(at + 20) & 0xFFFFFFFFL;
            entry.size = directory.getInt(at + 24) & 0xFFFFFFFFL;
            entry.externalAttributes = directory.getInt(at + 38);
            entry.localOffset = directory.getInt(at + 42) & 0xFFFFFFFFL;
            if (entry.compressedSize == 0xFFFFFFFFL || entry.size == 0xFFFFFFFFL || entry.localOffset == 0xFFFFFFFFL)
                throw new IOException("zip64 entries are not supported");
            byte[] name = new byte[nameLength];
            directory.get(at + 46, name);
            entry.name = new String(name, (entry.flags & UTF8_FLAG) != 0 ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1);
            if (entry.name.startsWith("META-INF/") && entry.name.endsWith(".SF"))
                throw new IOException("Signed jars are not supported: " + entry.name);
            entries.add(entry);
            at += length;
        }
        return entries;
    }

    private static long centralOffset(FileChannel in) throws IOException
    {
        return read(in, endRecord(in), 22).getInt(16) & 0xFFFFFFFFL;
    }

    private static byte[] comment(FileChannel in) throws IOException
    {
        long endAt = endRecord(in);
        byte[] comment = new byte[read(in, endAt, 22).getShort(20) & 0xFFFF];
        read(in, endAt + 22, comment.length).get(comment);
        return comment;
    }

    private static long endRecord(FileChannel in) throws IOException
    {
        long size = in.size();
        int window = (int) Math.min(size, 22 + 0xFFFF);
        ByteBuffer tail = read(in, size - window, window);
        for (int i = window - 22; i >= 0; i--)
            if (tail.getInt(i) == END && i + 22 + (tail.getShort(i + 20) & 0xFFFF) == window) return size - window + i;
        throw new IOException("Not a zip file");
    }

    private static ByteBuffer read(FileChannel in, long position, int length) throws IOException
    {
        ByteBuffer buffer = ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
        while (buffer.hasRemaining())
            if (in.read(buffer, position + buffer.position()) < 0) throw new IOException("Unexpected end of jar");
        return buffer.flip();
    }

    private static void copy(FileChannel in, long position, long length, OutputStream out) throws IOException
    {
        ByteBuffer buffer = ByteBuffer.allocate(1 << 20);
        while (length > 0)
        {
            buffer.clear().limit((int) Math.min(buffer.capacity(), length));
            int read = in.read(buffer, position);
            if (read < 0) throw new IOException("Unexpected end of jar");
            out.write(buffer.array(), 0, read);
            position += read;
            length -= read;
        }
    }

    private static final class CountingOutput extends OutputStream
    {
        private final OutputStream out;
        long count;

        CountingOutput(OutputStream out)
        {
            this.out = out;
        }

        @Override
        public void write(int b) throws IOException
        {
            out.write(b);
            count++;
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException
        {
            out.write(bytes, offset, length);
            count += length;
        }

        @Override
        public void close() throws IOException
        {
            out.close();
        }
    }

    private MeshJarConverter() {}
}
