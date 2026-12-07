package com.projectseele.farview;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * The file the small client pack ships beside a far view whose rows are XZ. Its presence is what starts the conversion
 * back to LZ4, and it holds each packed row's content digest, so the finished database is checked against the one the
 * pack was made from. A row DH has rewritten since (the player joined before converting) has a newer time and no digest.
 */
public final class FarViewMarker
{
    public static final String NAME = "far_view_xz.seele";
    private static final int MAGIC = 0x53465631;

    public record Row(long key, long modified, long digest) {}

    /** Size the database has once its rows are LZ4. */
    public final long lz4Bytes;
    /** Decoded bytes of all rows: the unit the progress is counted in. */
    public final long rawBytes;
    private final long[] keys, modified, digests;

    private FarViewMarker(long lz4Bytes, long[] keys, long[] modified, long[] digests)
    {
        this.lz4Bytes = lz4Bytes;
        this.keys = keys;
        this.modified = modified;
        this.digests = digests;
        rawBytes = Arrays.stream(digests).map(digest -> digest >>> 32).sum();
    }

    /** FullData's compound key in one number; positions are 28-bit in DH itself. */
    public static long key(int detail, int x, int z)
    {
        return (long) detail << 56 | (x & 0xFFFFFFFL) << 28 | z & 0xFFFFFFFL;
    }

    public int rows()
    {
        return keys.length;
    }

    /** Decoded bytes of the packed row; 0 for one DH added later. */
    long raw(long key)
    {
        int at = Arrays.binarySearch(keys, key);
        return at < 0 ? 0 : digests[at] >>> 32;
    }

    /** Whether a row may have this content: the packed content, or anything if DH has written the row since. */
    boolean accepts(long key, long time, long digest)
    {
        int at = Arrays.binarySearch(keys, key);
        return at < 0 || modified[at] != time || digests[at] == digest;
    }

    public static void write(Path file, long lz4Bytes, List<Row> rows) throws IOException
    {
        long[] keys = rows.stream().mapToLong(Row::key).toArray();
        for (int i = 1; i < keys.length; i++) if (keys[i - 1] >= keys[i]) throw new IOException("Marker rows out of order");
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file))))
        {
            out.writeInt(MAGIC);
            out.writeLong(lz4Bytes);
            out.writeInt(keys.length);
            for (Row row : rows)
            {
                out.writeLong(row.key);
                out.writeLong(row.modified);
                out.writeLong(row.digest);
            }
        }
    }

    public static FarViewMarker read(Path file) throws IOException
    {
        long size = Files.size(file);
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file))))
        {
            if (size < 16 || in.readInt() != MAGIC) throw new IOException("Not a far view marker: " + file);
            long lz4Bytes = in.readLong();
            int rows = in.readInt();
            if (size != 16 + 24L * rows) throw new IOException("Far view marker cut short: " + file);
            long[] keys = new long[rows], modified = new long[rows], digests = new long[rows];
            for (int i = 0; i < rows; i++)
            {
                keys[i] = in.readLong();
                modified[i] = in.readLong();
                digests[i] = in.readLong();
            }
            return new FarViewMarker(lz4Bytes, keys, modified, digests);
        }
    }
}
