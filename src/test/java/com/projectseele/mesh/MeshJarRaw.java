package com.projectseele.mesh;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

/** SHA-256 of each jar entry's stored bytes: local header, compressed data and any data descriptor. */
public final class MeshJarRaw
{
    public static Map<String, byte[]> storedDigests(Path jar) throws IOException
    {
        try (FileChannel in = FileChannel.open(jar, StandardOpenOption.READ))
        {
            Map<String, byte[]> digests = new LinkedHashMap<>();
            MessageDigest sha = sha256();
            ByteBuffer buffer = ByteBuffer.allocate(1 << 20);
            for (MeshJarConverter.Entry entry : MeshJarConverter.readCentralDirectory(in))
            {
                long end = storedEnd(in, entry);
                sha.reset();
                for (long position = entry.localOffset; position < end; )
                {
                    buffer.clear().limit((int) Math.min(buffer.capacity(), end - position));
                    int read = in.read(buffer, position);
                    if (read < 0) throw new IOException("Unexpected end of " + jar);
                    sha.update(buffer.array(), 0, read);
                    position += read;
                }
                digests.put(entry.name, sha.digest());
            }
            return digests;
        }
    }

    private static long storedEnd(FileChannel in, MeshJarConverter.Entry entry) throws IOException
    {
        ByteBuffer header = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN);
        in.read(header, entry.localOffset);
        if (header.getInt(0) != 0x04034b50) throw new IOException("Bad local header: " + entry.name);
        long end = entry.localOffset + 30 + (header.getShort(26) & 0xFFFF) + (header.getShort(28) & 0xFFFF) + entry.compressedSize;
        if ((entry.flags & 8) == 0) return end;
        ByteBuffer descriptor = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
        in.read(descriptor, end);
        return end + (descriptor.getInt(0) == 0x08074b50 ? 16 : 12);
    }

    private static MessageDigest sha256()
    {
        try
        {
            return MessageDigest.getInstance("SHA-256");
        }
        catch (NoSuchAlgorithmException impossible)
        {
            throw new IllegalStateException(impossible);
        }
    }

    private MeshJarRaw() {}
}
