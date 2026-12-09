package com.projectseele.client;

import java.lang.ref.WeakReference;

import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * Owner 12-09: in the far view the launch-shaft lids were missing and the shafts stood open. The lids are entities
 * (NervSiloDoorEntity), which the client is not sent beyond the server's view distance and which Distant Horizons
 * never draws. In DH's meshing input (CitySkylineR66.surveyColumn, a transient copy; DH's data is not changed) the
 * open air of a lid's opening gets a one-block lid at the lid's height, in the block of the street around it.
 * DH draws only past the native chunks, where the shafts are shut except for the seconds of a launch.
 */
final class FarLidsR66
{
    /**
     * Top lid of each shaft, from the formal world's silo doors (12-09 scan): x0, z0, x1, z1 inclusive, lid block y.
     * Tokyo-3's three city shafts, then the western complex's three shafts and its large hatch.
     */
    private static final int[][] LIDS = {
            {-27, -51, 3, -21, 80}, {15, -51, 45, -21, 80}, {57, -51, 87, -21, 80},
            {-1386, -1536, -1356, -1506, 174}, {-1266, -1536, -1236, -1506, 174}, {-1146, -1536, -1116, -1506, 174},
            {-1271, -1424, -1233, -1372, 174}};
    /** How far around a lid the street block is looked for. */
    private static final int AROUND = 48;
    /** The street block's id in the DH data source being meshed on this thread. */
    private static final ThreadLocal<Object[]> STREET = new ThreadLocal<>();

    private FarLidsR66() {}

    static boolean near(int x, int z)
    {
        for (int[] l : LIDS) if (x >= l[0] - AROUND && x <= l[2] + AROUND && z >= l[1] - AROUND && z <= l[3] + AROUND) return true;
        return false;
    }

    private static int[] lidAt(int x, int z)
    {
        for (int[] l : LIDS) if (x >= l[0] && x <= l[2] && z >= l[1] && z <= l[3]) return l;
        return null;
    }

    private static int nearestLidY(int x, int z)
    {
        for (int[] l : LIDS) if (x >= l[0] - AROUND && x <= l[2] + AROUND && z >= l[1] - AROUND && z <= l[3] + AROUND) return l[4];
        return Integer.MIN_VALUE;
    }

    /**
     * DH 2.3.4 full-data points, top down: [light:8 | relative bottom:12 | height:12 | id:32]; the first point is the
     * open air from the build top, so its id is air's.
     */
    static LongArrayList cover(Object idMap, int x, int z, LongArrayList column, int minY)
    {
        if (column.isEmpty()) return column;
        int air = (int) column.getLong(0);
        int[] lid = lidAt(x, z);
        if (lid == null)
        {
            remember(idMap, column, air, nearestLidY(x, z) - minY);
            return column;
        }
        int y = lid[4] - minY;
        for (int i = 0; i < column.size(); i++)
        {
            long p = column.getLong(i);
            int bottom = (int) (p >>> 44) & 4095, end = bottom + ((int) (p >>> 32) & 4095);
            if (y < bottom || y >= end) continue;
            if ((int) p != air) return column;
            long id = street(idMap);
            if (id < 0) id = lowestSolid(column, air);
            if (id < 0) return column;
            LongArrayList covered = new LongArrayList(column.size() + 2);
            for (int j = 0; j < i; j++) covered.add(column.getLong(j));
            if (end > y + 1) covered.add(segment(p, y + 1, end - y - 1));
            covered.add((p & 0xff00000000000000L) | (id & 0xffffffffL) | (1L << 32) | ((long) y << 44));
            if (y > bottom) covered.add(segment(p, bottom, y - bottom));
            for (int j = i + 1; j < column.size(); j++) covered.add(column.getLong(j));
            return covered;
        }
        return column;
    }

    /** A street column next to a lid: its top block, when it lies within two blocks of the lid's height. */
    private static void remember(Object idMap, LongArrayList column, int air, int lidY)
    {
        for (int i = 0; i < column.size(); i++)
        {
            long p = column.getLong(i);
            if ((int) p == air) continue;
            int top = ((int) (p >>> 44) & 4095) + ((int) (p >>> 32) & 4095);
            if (Math.abs(top - 1 - lidY) <= 2) STREET.set(new Object[] {new WeakReference<>(idMap), (long) (int) p});
            return;
        }
    }

    private static long street(Object idMap)
    {
        Object[] known = STREET.get();
        return known != null && ((WeakReference<?>) known[0]).get() == idMap ? (Long) known[1] : -1;
    }

    private static long lowestSolid(LongArrayList column, int air)
    {
        for (int i = column.size() - 1; i >= 0; i--) if ((int) column.getLong(i) != air) return (int) column.getLong(i) & 0xffffffffL;
        return -1;
    }

    private static long segment(long p, int bottom, int height)
    {
        return (p & 0xff000000ffffffffL) | ((long) height << 32) | ((long) bottom << 44);
    }
}
