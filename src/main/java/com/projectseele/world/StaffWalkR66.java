package com.projectseele.world;

import java.util.List;

/**
 * R66: the only walks the console work makes: level, inside the room's walk box, every cell clear and on a solid
 * floor, and no cell beside an open drop. A wall, a glass pane, a rail or a closed door beside the way is fine; in
 * the way it ends the walk. Nothing is opened, stepped on or stepped down. Pure: StaffConsoleR66Test has the cases.
 */
public final class StaffWalkR66
{
    public interface Cells
    {
        /** Somebody may stand here: nothing to bump into, and nothing at the feet that a step could set off. */
        boolean clear(int x, int y, int z);

        /** Somebody could get or fall in here. */
        boolean open(int x, int y, int z);

        /** A full solid top under the cell (not a trapdoor over a ladder, not an open lift shaft). */
        boolean floor(int x, int y, int z);
    }

    public static final int MAX_CELLS = 40;

    private StaffWalkR66() {}

    /** {@code cells} in order, {x, y, z}; {@code box} {x0, z0, x1, z1} inclusive; {@code y} the floor everybody stands on. */
    public static boolean safe(Cells world, List<int[]> cells, int[] box, int y)
    {
        if (box == null || cells.isEmpty() || cells.size() > MAX_CELLS) return false;
        int[] last = null;
        for (int[] c : cells)
        {
            if (c[1] != y || !safe(world, c, box)) return false;
            if (last != null && (Math.abs(c[0] - last[0]) > 1 || Math.abs(c[2] - last[2]) > 1)) return false;
            last = c;
        }
        return true;
    }

    public static boolean safe(Cells world, int[] c, int[] box)
    {
        if (c[0] < box[0] || c[0] > box[2] || c[2] < box[1] || c[2] > box[3]) return false;
        if (!world.clear(c[0], c[1], c[2]) || !world.floor(c[0], c[1], c[2])) return false;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
            {
                // A cell across a corner can only be got at past one of the two cells beside it.
                if (dx != 0 && dz != 0 && !world.open(c[0] + dx, c[1], c[2]) && !world.open(c[0], c[1], c[2] + dz)) continue;
                if (world.open(c[0] + dx, c[1], c[2] + dz) && !world.floor(c[0] + dx, c[1], c[2] + dz)) return false;
            }
        return true;
    }
}
