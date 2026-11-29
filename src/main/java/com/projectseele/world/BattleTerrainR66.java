package com.projectseele.world;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

import com.projectseele.ProjectSeele;

/**
 * Terrain of the whole playable area at one sample per 16 blocks (tools/bake_battle_terrain_r66.py), for the
 * command room's battle map and the broadcast camera. A battle can be 1,700 blocks from the command room, so the
 * map never reads chunks; the server's camera adds the loaded chunks' own height maps where it has them.
 */
public final class BattleTerrainR66 implements BattleBroadcastR66.HeightField
{
    public static final String RESOURCE = "/assets/projectseele/command/battle_terrain_r66.bin.gz";
    private static final int MAGIC = 0x42543636;

    private final int x0, z0, cell, width, depth;
    private final short[] heights;
    private final byte[] water;

    private static final class Holder
    {
        static final BattleTerrainR66 INSTANCE = loadResource();
    }

    BattleTerrainR66(int x0, int z0, int cell, int width, int depth, short[] heights, byte[] water)
    {
        this.x0 = x0;
        this.z0 = z0;
        this.cell = cell;
        this.width = width;
        this.depth = depth;
        this.heights = heights;
        this.water = water;
    }

    /** The baked survey, or an empty one (every height unknown) when the resource is missing. */
    public static BattleTerrainR66 get()
    {
        return Holder.INSTANCE;
    }

    private static BattleTerrainR66 loadResource()
    {
        try (InputStream raw = BattleTerrainR66.class.getResourceAsStream(RESOURCE))
        {
            if (raw == null) throw new IOException("missing " + RESOURCE);
            return read(raw);
        }
        catch (IOException | RuntimeException failure)
        {
            ProjectSeele.LOGGER.warn("Battle map terrain unavailable; the map draws a flat grid", failure);
            return new BattleTerrainR66(0, 0, 16, 0, 0, new short[0], new byte[0]);
        }
    }

    static BattleTerrainR66 read(InputStream raw) throws IOException
    {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw), 65536)))
        {
            if (in.readInt() != MAGIC) throw new IOException("battle terrain format");
            int x0 = in.readInt(), z0 = in.readInt(), cell = in.readInt(), width = in.readInt(), depth = in.readInt();
            if (cell < 1 || width < 2 || depth < 2 || (long) width * depth > 4_000_000L)
                throw new IOException("battle terrain size");
            short[] heights = new short[width * depth];
            for (int i = 0; i < heights.length; i++) heights[i] = in.readShort();
            byte[] water = new byte[width * depth];
            in.readFully(water);
            if (in.read() != -1) throw new IOException("trailing battle terrain");
            ProjectSeele.LOGGER.info("Battle map terrain: {}x{} cells of {} from ({}, {})", width, depth, cell, x0, z0);
            return new BattleTerrainR66(x0, z0, cell, width, depth, heights, water);
        }
    }

    public boolean covers(double x, double z)
    {
        double fx = (x - this.x0) / this.cell - 0.5D, fz = (z - this.z0) / this.cell - 0.5D;
        return this.width > 0 && fx >= 0 && fz >= 0 && fx <= this.width - 1 && fz <= this.depth - 1;
    }

    /** Bilinear between cell centres; NaN outside the survey. */
    @Override
    public double height(double x, double z)
    {
        if (!covers(x, z)) return Double.NaN;
        double fx = (x - this.x0) / this.cell - 0.5D, fz = (z - this.z0) / this.cell - 0.5D;
        int ix = Math.min((int) fx, this.width - 2), iz = Math.min((int) fz, this.depth - 2);
        double dx = fx - ix, dz = fz - iz;
        int i = iz * this.width + ix;
        double top = this.heights[i] * (1 - dx) + this.heights[i + 1] * dx;
        double bottom = this.heights[i + this.width] * (1 - dx) + this.heights[i + this.width + 1] * dx;
        return top * (1 - dz) + bottom * dz;
    }

    /** True where the nearest cell is mostly water (Lake Ashi, the bay). */
    public boolean water(double x, double z)
    {
        if (!covers(x, z)) return false;
        int ix = (int) Math.floor((x - this.x0) / this.cell), iz = (int) Math.floor((z - this.z0) / this.cell);
        ix = Math.max(0, Math.min(this.width - 1, ix));
        iz = Math.max(0, Math.min(this.depth - 1, iz));
        return this.water[iz * this.width + ix] != 0;
    }
}
