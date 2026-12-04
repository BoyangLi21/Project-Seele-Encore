package com.projectseele.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The GeoFront's stored biomes by 4 x 4 column, baked after the far-view mesh's tiles (tools/java/
 * BakeGeoFrontFarViewR65.java, writeBiomes): a column's usual biome and its one run of another biome (the meadow and
 * woodland round natural soil), as indices into names; 255 is none. A far face of grass or leaves takes the tint of the
 * biome it stands in, as the real chunk beside it does.
 *
 * Until 2026-12-04 the whole mesh took one grass and one foliage tint, the camera's own at the moment the mesh was
 * first shown, for the rest of the session. The first frame after a lift or a teleport has no chunk under the camera,
 * and the game answers for an absent chunk with the plains' colours: the far forest then stood beside the real one in
 * another green (rig, 12-04: treetops half as bright again and yellower) until the game was closed.
 */
record FarViewBiomesR66(int x0, int z0, int nx, int nz, List<String> names, byte[] base, byte[] span, short[] low, short[] high)
{
    /** Tints the shader holds: slot 0 is the facility biome's, then the mesh's biomes in their order. */
    static final int SLOTS = 16;
    private static final int NONE = 255;

    /** One column of no biome: what a mesh without biomes is drawn with (the facility biome's tints throughout). */
    static FarViewBiomesR66 none()
    {
        return new FarViewBiomesR66(0, 0, 1, 1, List.of(), new byte[]{(byte) NONE}, new byte[]{(byte) NONE}, new short[1], new short[1]);
    }

    /** Null when the mesh ends at its tiles (one baked before 2026-12-04). */
    static FarViewBiomesR66 read(DataInputStream in) throws IOException
    {
        int first = in.read();
        if (first < 0) return null;
        byte[] magic = new byte[3];
        in.readFully(magic);
        if (first != 'S' || magic[0] != 'G' || magic[1] != 'B' || magic[2] != 'M') throw new IOException("unknown data after the far-view mesh");
        int version = in.readUnsignedByte(), size = in.readUnsignedByte();
        if (version != 1 || size != 4) throw new IOException("unknown far-view biomes version " + version + ", column " + size);
        ByteBuffer head = little(in, 12);
        int x0 = head.getInt(), z0 = head.getInt(), nx = head.getShort() & 0xFFFF, nz = head.getShort() & 0xFFFF;
        if (nx == 0 || nz == 0 || nx > 4096 || nz > 4096) throw new IOException("bad far-view biomes size " + nx + " x " + nz);
        List<String> names = new ArrayList<>();
        for (int i = in.readUnsignedByte(); i > 0; i--)
        {
            byte[] text = new byte[little(in, 2).getShort() & 0xFFFF];
            in.readFully(text);
            names.add(new String(text, StandardCharsets.UTF_8));
        }
        byte[] base = new byte[nx * nz], span = new byte[nx * nz];
        in.readFully(base);
        in.readFully(span);
        short[] low = new short[nx * nz], high = new short[nx * nz];
        little(in, nx * nz * 2).asShortBuffer().get(low);
        little(in, nx * nz * 2).asShortBuffer().get(high);
        return new FarViewBiomesR66(x0, z0, nx, nz, List.copyOf(names), base, span, low, high);
    }

    private static ByteBuffer little(DataInputStream in, int length) throws IOException
    {
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /** The tint slot of a biome index: 0 (the facility biome) for none and for a biome past the slots. */
    static int slot(byte index)
    {
        int i = index & 0xFF;
        return i + 1 < SLOTS ? i + 1 : 0;
    }

    /** The tint slot of the block at x, y, z (the column's run where y lies in it, else the column's own; 0 outside). */
    int slotAt(int x, int y, int z)
    {
        int cx = Math.floorDiv(x - x0, 4), cz = Math.floorDiv(z - z0, 4);
        if (cx < 0 || cz < 0 || cx >= nx || cz >= nz) return 0;
        int i = cz * nx + cx;
        return (span[i] & 0xFF) != NONE && y >= low[i] && y <= high[i] ? slot(span[i]) : slot(base[i]);
    }

    /**
     * A column a texel, four shorts (geofront_dome_far.fsh, BiomeColumns): the run's lowest and highest block (1 and 0
     * when the column has none: no height lies in it), the run's tint slot, the column's own.
     */
    ShortBuffer texels(ShortBuffer out)
    {
        for (int i = 0; i < nx * nz; i++)
        {
            boolean run = (span[i] & 0xFF) != NONE;
            out.put(run ? low[i] : (short) 1).put(run ? high[i] : (short) 0).put((short) (run ? slot(span[i]) : 0)).put((short) slot(base[i]));
        }
        return out;
    }
}
