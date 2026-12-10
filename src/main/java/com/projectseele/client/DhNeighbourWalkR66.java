package com.projectseele.client;

import com.projectseele.ProjectSeele;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * Which points of a neighbour column Distant Horizons' mesh builder has to look at for one layer (DhMeshBuildR66Mixin). A
 * column's points run from the top down and end in empty (zero) slots, in DH 2.3.4's render format: the bottom in bits
 * 8 to 19, the top in bits 20 to 31.
 */
public final class DhNeighbourWalkR66
{
    static
    {
        ProjectSeele.LOGGER.info("Distant Horizons R66: the mesh builder looks only at the neighbour points beside a layer");
    }

    /** The first point that starts below the layer's top; those above it never touch the layer. */
    public static int first(LongArrayList points, int offset, int size, int top)
    {
        int low = 0, high = size;
        while (low < high)
        {
            int middle = (low + high) >>> 1;
            if ((points.getLong(offset + middle) >>> 8 & 4095) < top) high = middle;
            else low = middle + 1;
        }
        return low;
    }

    /** One past the first point that ends at or under the layer's bottom: the air over that point may still be beside it. */
    public static int end(LongArrayList points, int offset, int size, int bottom)
    {
        int low = 0, high = size;
        while (low < high)
        {
            int middle = (low + high) >>> 1;
            if ((points.getLong(offset + middle) >>> 20 & 4095) <= bottom) high = middle;
            else low = middle + 1;
        }
        return Math.min(size, low + 1);
    }

    private DhNeighbourWalkR66() {}
}
