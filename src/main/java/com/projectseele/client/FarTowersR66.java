package com.projectseele.client;

import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * R66: who draws a surveyed Tokyo-3 tower beyond the native render distance (CitySkylineR66). Distant Horizons draws
 * it from its own data, lit by the shader pack like every other far building and like the native towers in front of
 * it. The skyline's flat-coloured shells, drawn over the finished picture, stand in only while the city is not at
 * rest (a tower moving or down, an Angel alert, the Yashima night or its restore waves) and for a tower whose DH data
 * does not hold it standing (DH last read its chunks while it was down). Pure, for FarTowersR66Test.
 */
final class FarTowersR66
{
    static final byte UNSEEN = 0, STANDING = 1, ABSENT = 2;
    /** The street the towers stand on; their columns are cut out of DH from here up while a shell stands in. */
    static final int STREET = 81;
    /** Only roof columns at least this far above the street take part in the standing check. */
    static final int TALL = 16;
    /** DH's top may lie this far under the surveyed roof (slabs and parapet gaps at coarse detail). */
    static final int SLACK = 4;
    /**
     * After DH last read one of a taken-back tower's columns into its picture uncut, its shell stays this long more:
     * DH still builds and uploads the section's mesh after reading its columns.
     */
    static final long QUIET_MILLIS = 5_000L;
    /** While DH is still reading towers back after a rise it is asked to rebuild the city's sections at most this often. */
    static final long TAKE_BACK_MILLIS = 10_000L;
    /**
     * From this share of the render distance on a tower has its shell. Native chunks load in a circle and the shader
     * pack fades them out over the last eighth of it; the pack shows DH whole from 0.7.
     */
    static final double REACH = .8;

    /**
     * The top of the highest point of a Distant Horizons 2.3.4 full-data column (FullDataPointUtil: id 32 bits,
     * height 12 at 32, bottom 12 at 44, both from the build bottom), or 0 for an empty column. The column runs top
     * down and starts with the open air from the build top, which is skipped.
     */
    static int solidTop(LongArrayList column, int buildHeight)
    {
        if (column == null || column.isEmpty()) return 0;
        long first = column.getLong(0);
        int bottom = (int) (first >>> 44) & 4095, end = bottom + ((int) (first >>> 32) & 4095);
        if (end < buildHeight) return end;
        return column.size() > 1 ? bottom : 0;
    }

    /** One roof column seen in DH's data: the tower stands there when DH's top reaches the surveyed roof. */
    static byte observe(int solidTop, int surveyTop)
    {
        return solidTop >= surveyTop - SLACK ? STANDING : ABSENT;
    }

    /** DH lacks the standing tower once any of its tall roof columns was last seen without it. */
    static boolean absent(byte[] cells, int[] tall)
    {
        for (int k : tall) if (cells[k] == ABSENT) return true;
        return false;
    }

    /** Every tower at full height (the server's offsets all 0) and nothing special drawn over the city. */
    static boolean atRest(float[] shown, boolean special)
    {
        if (special || shown == null) return false;
        for (float offset : shown) if (offset != 0F) return false;
        return true;
    }

    /** DH draws the tower: its columns are left in DH's picture and no shell stands in. */
    static boolean dhDraws(boolean enabled, boolean atRest, boolean absent)
    {
        return enabled && atRest && !absent;
    }

    /**
     * The shell is drawn while DH does not draw the tower, and after DH took it back until DH has read the tower into
     * its picture again uncut. Owner 12-09: a far tower missing, the far hills showing through where it stood, after
     * a rise. The shell used to go 30 s after the rebuild was asked for, but the whole far view took longer than that
     * to rebuild, and the tower was still cut out of DH's picture. A shell set behind a tower DH draws is not seen.
     *
     * @param settled     the shell had already gone since DH took the tower back
     * @param dhSince     when DH took the tower back
     * @param lastRebuild when DH was last asked to rebuild the city's sections
     * @param lastUncut   when DH last read one of the tower's columns uncut, 0 for never
     */
    static boolean shell(boolean dhDraws, boolean settled, long dhSince, long lastRebuild, long lastUncut, long now)
    {
        if (!dhDraws) return true;
        // Owner 12-09: back in the far view after a visit to the city, towers flickered between DH and their shells.
        // DH reads a tower's columns again whenever its chunks load or change, and each read used to bring the shell
        // back for QUIET_MILLIS over the tower DH already drew. Once taken back, a tower stays DH's.
        if (settled) return false;
        return lastRebuild < dhSince || lastUncut < lastRebuild || now - lastUncut < QUIET_MILLIS;
    }

    /**
     * Distant Horizons' shells (12-08): the tower's farthest footprint corner lies in or past the band where the
     * native picture ends. A square test on the tower's origin left the towers on the diagonal and in the fade with
     * neither blocks nor shell, and only their window points were seen.
     */
    static boolean pastNative(double eyeX, double eyeZ, double minX, double minZ, double maxX, double maxZ, double renderBlocks)
    {
        double x = Math.max(Math.abs(minX - eyeX), Math.abs(maxX - eyeX)), z = Math.max(Math.abs(minZ - eyeZ), Math.abs(maxZ - eyeZ));
        double reach = renderBlocks * REACH;
        return x * x + z * z >= reach * reach;
    }

    /** No DH column stands for more blocks across than this (data detail 12); farther columns cannot reach the city. */
    static final int WIDEST = 4096;

    /**
     * The blocks across one column of a Distant Horizons 2.3.4 section (DhSectionPos: detail level in the low 7 bits;
     * a section holds 64 columns a side, so its data detail is the section's detail less 6).
     */
    static int columnWidth(long sectionPos)
    {
        int detail = (int) (sectionPos & 0x7F) - 6;
        return detail <= 0 ? 1 : 1 << Math.min(detail, 12);
    }

    /** A column of {@code width} blocks from (x, z) covers part of the box (min..max inclusive). */
    static boolean touches(int x, int z, int width, int minX, int minZ, int maxX, int maxZ)
    {
        return x <= maxX && x + width > minX && z <= maxZ && z + width > minZ;
    }

    private FarTowersR66() {}
}
