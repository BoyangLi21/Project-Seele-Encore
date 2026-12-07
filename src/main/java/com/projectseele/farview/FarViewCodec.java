package com.projectseele.farview;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;
import java.util.zip.CRC32C;

/**
 * The LZ4, XZ and SQLite classes inside the Distant Horizons 2.3.4 jar, reached by name: the mod is optional and does
 * not compile against it. No Minecraft classes here; tools/far_view_xz runs the same code from a plain command line.
 * <p>
 * DH flushes its streams and never finishes them, so neither an LZ4 nor an XZ blob carries an end marker.
 */
public final class FarViewCodec
{
    public static final String DH_VERSION = "2.3.4-b";
    /** Values of FullData.CompressionMode. */
    public static final int LZ4 = 1, XZ = 3;
    public static final int BLOBS = 4;
    private static final String LZ4_PACKAGE = "DistantHorizons.libraries.jpountz.";

    private final Driver driver;
    private final Constructor<?> lzma2In, arrayCache, lz4In, lz4Out;
    private final Object lz4Block, lz4Compressor, lz4Hash, lz4Flags;

    public FarViewCodec(ClassLoader loader) throws ReflectiveOperationException
    {
        driver = (Driver) Class.forName("dh_sqlite.JDBC", true, loader).getConstructor().newInstance();
        arrayCache = Class.forName("org.tukaani.xz.BasicArrayCache", true, loader).getConstructor();
        // Not public: the public ones take a new dictionary of up to 4 MB for each of half a million blobs.
        lzma2In = Class.forName("org.tukaani.xz.LZMA2InputStream", true, loader)
                .getDeclaredConstructor(InputStream.class, int.class, byte[].class, Class.forName("org.tukaani.xz.ArrayCache", true, loader));
        lzma2In.setAccessible(true);
        lz4In = Class.forName(LZ4_PACKAGE + "lz4.LZ4FrameInputStream", true, loader).getConstructor(InputStream.class);
        // The six arguments DhDataOutputStream passes, so a converted blob is the one DH would have written itself.
        Class<?> out = Class.forName(LZ4_PACKAGE + "lz4.LZ4FrameOutputStream", true, loader);
        Class<?> block = Class.forName(out.getName() + "$BLOCKSIZE", true, loader), flag = Class.forName(out.getName() + "$FLG$Bits", true, loader);
        Class<?> factory = Class.forName(LZ4_PACKAGE + "lz4.LZ4Factory", true, loader), hashes = Class.forName(LZ4_PACKAGE + "xxhash.XXHashFactory", true, loader);
        lz4Block = block.getField("SIZE_64KB").get(null);
        lz4Compressor = factory.getMethod("fastCompressor").invoke(factory.getMethod("fastestInstance").invoke(null));
        lz4Hash = hashes.getMethod("hash32").invoke(hashes.getMethod("fastestInstance").invoke(null));
        lz4Flags = java.lang.reflect.Array.newInstance(flag, 1);
        java.lang.reflect.Array.set(lz4Flags, 0, flag.getField("BLOCK_INDEPENDENCE").get(null));
        lz4Out = out.getConstructor(OutputStream.class, block, long.class, Class.forName(LZ4_PACKAGE + "lz4.LZ4Compressor", true, loader),
                Class.forName(LZ4_PACKAGE + "xxhash.XXHash32", true, loader), lz4Flags.getClass());
    }

    /** The relocated driver is asked directly: DriverManager only hands out drivers the caller's loader can see. */
    public Connection connect(Path database) throws SQLException
    {
        return driver.connect("jdbc:dh_sqlite:" + database.toAbsolutePath(), new Properties());
    }

    /** One thread's buffers; not shared. */
    public Worker worker()
    {
        return new Worker();
    }

    /** A growable buffer whose array can be read in place. */
    public static final class Bytes extends ByteArrayOutputStream
    {
        Bytes()
        {
            super(1 << 16);
        }

        public byte[] array()
        {
            return buf;
        }

        boolean same(Bytes other)
        {
            return Arrays.equals(buf, 0, count, other.buf, 0, other.count);
        }
    }

    public final class Worker
    {
        private final Bytes raw = new Bytes(), again = new Bytes(), packed = new Bytes();
        private final byte[] chunk = new byte[1 << 16];
        private final Object cache = make(arrayCache);

        /** The decoded blob, in a buffer that lasts until the next call. */
        public Bytes decode(byte[] blob, int mode) throws IOException
        {
            return decode(blob, mode, raw);
        }

        private Bytes decode(byte[] blob, int mode, Bytes into) throws IOException
        {
            into.reset();
            if (mode == XZ) xz(blob, into);
            else if (mode == LZ4) lz4(blob, into);
            else throw new IOException("Compression mode " + mode);
            return into;
        }

        /**
         * XZInputStream loses the last part of a stream without an end marker (its read() throws after copying the
         * bytes and before returning their number), so the two headers are read here and LZMA2 gets its end byte.
         */
        private void xz(byte[] blob, Bytes into) throws IOException
        {
            // 12 bytes of stream header, then the block header: length, flags, filter, property length, dictionary size
            if (blob.length < 24 || blob[0] != (byte) 0xFD || blob[1] != '7' || blob[2] != 'z' || blob[13] != 0 || blob[14] != 0x21 || blob[15] != 1 || (blob[16] & 255) > 30)
                throw new IOException("Not an XZ stream as Distant Horizons writes them");
            int bits = blob[16], start = 12 + ((blob[12] & 255) + 1) * 4;
            try (InputStream in = (InputStream) make(lzma2In, new ByteArrayInputStream(Arrays.copyOfRange(blob, start, blob.length + 1)), (2 | bits & 1) << bits / 2 + 11, null, cache))
            {
                for (int n; (n = in.read(chunk)) > 0; ) into.write(chunk, 0, n);
            }
        }

        private void lz4(byte[] blob, Bytes into) throws IOException
        {
            var source = new ByteArrayInputStream(blob);
            try
            {
                InputStream in = (InputStream) make(lz4In, source);
                for (int n; (n = in.read(chunk)) > 0; ) into.write(chunk, 0, n);
            }
            catch (IOException end)
            {
                if (!"Stream ended prematurely".equals(end.getMessage()) || source.available() > 0) throw end;
            }
        }

        /** An XZ row's blobs as LZ4, each decoded again and compared before it is handed out; null blobs stay null. */
        public Converted toLz4(byte[][] blobs) throws IOException
        {
            var digest = new Digest();
            byte[][] result = new byte[BLOBS][];
            for (int i = 0; i < BLOBS; i++)
            {
                Bytes plain = blobs[i] == null ? null : decode(blobs[i], XZ, raw);
                digest.add(plain);
                if (plain == null) continue;
                packed.reset();
                OutputStream out = (OutputStream) make(lz4Out, packed, lz4Block, -1L, lz4Compressor, lz4Hash, lz4Flags);
                out.write(plain.array(), 0, plain.size());
                out.flush();
                result[i] = packed.toByteArray();
                if (!decode(result[i], LZ4, again).same(plain)) throw new IOException("LZ4 blob does not decode to its source");
            }
            return new Converted(result, digest.value());
        }

        public long digest(byte[][] blobs, int mode) throws IOException
        {
            var digest = new Digest();
            for (byte[] blob : blobs) digest.add(blob == null ? null : decode(blob, mode, raw));
            return digest.value();
        }
    }

    public record Converted(byte[][] blobs, long digest) {}

    /** A row's decoded content: length in the upper half, CRC-32C of every blob's length and bytes in the lower. */
    private static final class Digest
    {
        private final CRC32C crc = new CRC32C();
        private long length;

        void add(Bytes blob)
        {
            int size = blob == null ? -1 : blob.size();
            for (int shift = 24; shift >= 0; shift -= 8) crc.update(size >> shift);
            if (blob == null) return;
            crc.update(blob.array(), 0, size);
            length += size;
        }

        long value()
        {
            return length << 32 | crc.getValue();
        }
    }

    private static Object make(Constructor<?> constructor, Object... arguments) throws IllegalStateException
    {
        try
        {
            return constructor.newInstance(arguments);
        }
        catch (InvocationTargetException failure)
        {
            return FarViewCodec.<RuntimeException>rethrow(failure.getCause());
        }
        catch (ReflectiveOperationException failure)
        {
            throw new IllegalStateException(failure);
        }
    }

    /** The constructor's own exception, IOException included, as a direct call would have thrown it. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> Object rethrow(Throwable cause) throws T
    {
        throw (T) cause;
    }
}
