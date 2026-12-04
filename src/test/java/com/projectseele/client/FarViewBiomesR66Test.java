package com.projectseele.client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;

/** Run with AllChecks: the biomes baked after the GeoFront far-view mesh, and the tint slot a far face takes (R66, 12-04). */
public final class FarViewBiomesR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static void shortLE(ByteArrayOutputStream out, int v) { out.write(v); out.write(v >>> 8); }
    private static void intLE(ByteArrayOutputStream out, int v) { shortLE(out, v); shortLE(out, v >>> 16); }

    /** As BakeGeoFrontFarViewR65.writeBiomes writes them: 3 x 2 columns from (-1920, -1600). */
    private static byte[] baked(String... names)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("SGBM".getBytes(StandardCharsets.US_ASCII));
        out.write(1);
        out.write(4);
        intLE(out, -1920);
        intLE(out, -1600);
        shortLE(out, 3);
        shortLE(out, 2);
        out.write(names.length);
        for (String name : names)
        {
            byte[] raw = name.getBytes(StandardCharsets.UTF_8);
            shortLE(out, raw.length);
            out.writeBytes(raw);
        }
        // usual biome: the facility biome (1) in five columns, no chunk in the last
        out.writeBytes(new byte[]{1, 1, 1, 1, 1, (byte) 255});
        // a run of meadow (2) in the second column, of woodland (3) in the fourth
        out.writeBytes(new byte[]{(byte) 255, 2, (byte) 255, 3, (byte) 255, (byte) 255});
        for (int low : new int[]{0, -536, 0, -540, 0, 0}) shortLE(out, low);
        for (int high : new int[]{0, -505, 0, -509, 0, 0}) shortLE(out, high);
        return out.toByteArray();
    }

    public static void main(String[] args) throws IOException
    {
        // A mesh baked before the biomes ends at its tiles.
        check(FarViewBiomesR66.read(new DataInputStream(new ByteArrayInputStream(new byte[0]))) == null, "A mesh without biomes reads as none");
        FarViewBiomesR66 none = FarViewBiomesR66.none();
        check(none.slotAt(0, -500, 0) == 0 && none.slotAt(-5000, 0, 5000) == 0, "Without biomes every block takes the facility biome's tints");

        FarViewBiomesR66 b = FarViewBiomesR66.read(new DataInputStream(new ByteArrayInputStream(
                baked("minecraft:plains", "projectseele:geofront_surface", "projectseele:geofront_meadow", "projectseele:geofront_woodland"))));
        check(b.x0() == -1920 && b.z0() == -1600 && b.nx() == 3 && b.nz() == 2 && b.names().size() == 4, "The header is read as written");
        // Slots: 0 is the facility biome's own, a mesh biome's is its index plus one.
        check(FarViewBiomesR66.slot((byte) 0) == 1 && FarViewBiomesR66.slot((byte) 14) == 15, "A mesh biome's slot is its index plus one");
        check(FarViewBiomesR66.slot((byte) 15) == 0 && FarViewBiomesR66.slot((byte) 255) == 0, "No biome, or one past the slots, takes the facility biome's");
        // The forest floor near -530: a leaf at -520 in the meadow column takes the meadow's foliage, one above the run
        // (and the dome far above) the facility biome's, as the stored biomes have it.
        check(b.slotAt(-1916, -520, -1600) == 3, "Inside the run a block takes the run's biome (meadow)");
        check(b.slotAt(-1913, -536, -1597) == 3 && b.slotAt(-1913, -505, -1597) == 3, "The run's ends are inside it");
        check(b.slotAt(-1916, -537, -1600) == 2 && b.slotAt(-1916, -504, -1600) == 2, "Below and above the run it takes the column's usual biome");
        check(b.slotAt(-1920, -520, -1600) == 2 && b.slotAt(-1917, -520, -1600) == 2, "A column without a run is its usual biome at any height");
        check(b.slotAt(-1920, -520, -1596) == 4 && b.slotAt(-1920, -541, -1596) == 2, "The second row's first column holds the woodland run");
        check(b.slotAt(-1912, -520, -1596) == 0, "A column with no chunk takes the facility biome's");
        check(b.slotAt(-1921, -520, -1600) == 0 && b.slotAt(-1908, -520, -1600) == 0 && b.slotAt(-1920, -520, -1592) == 0,
                "Outside the baked columns a block takes the facility biome's");
        // The texture the shader reads: low, high, the run's slot, the column's slot; an empty run holds no height.
        ShortBuffer texels = b.texels(ShortBuffer.allocate(6 * 4));
        texels.flip();
        short[] t = new short[24];
        texels.get(t);
        check(t[0] == 1 && t[1] == 0 && t[2] == 0 && t[3] == 2, "A column without a run: an empty range and its own slot");
        check(t[4] == -536 && t[5] == -505 && t[6] == 3 && t[7] == 2, "The meadow column: its run and both slots");
        check(t[12] == -540 && t[13] == -509 && t[14] == 4 && t[15] == 2, "The woodland column likewise");
        check(t[20] == 1 && t[21] == 0 && t[23] == 0, "The column with no chunk: slot 0");
        // What the shader computes for a texel is slotAt: y in [low, high] ? the run's : the column's.
        for (int i = 0; i < 6; i++)
            for (int y : new int[]{-541, -540, -536, -520, -509, -505, -504, 0, 1})
            {
                int shader = y >= t[i * 4] && y <= t[i * 4 + 1] ? t[i * 4 + 2] : t[i * 4 + 3];
                check(shader == b.slotAt(-1920 + (i % 3) * 4, y, -1600 + (i / 3) * 4), "The texel and slotAt agree at column " + i + ", height " + y);
            }
        // Anything else after the tiles is an error, not silently one tint.
        byte[] wrong = baked("minecraft:plains");
        wrong[3] = 'X';
        boolean refused = false;
        try { FarViewBiomesR66.read(new DataInputStream(new ByteArrayInputStream(wrong))); }
        catch (IOException expected) { refused = true; }
        check(refused, "Unknown data after the mesh is refused");
        System.out.println("FarViewBiomesR66Test: " + checks + " checks passed");
    }
}
