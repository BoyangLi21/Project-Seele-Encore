package com.projectseele.entity;

import java.util.Arrays;

/**
 * R66: where the umbilical cable lies, from its socket to the ground under the Unit's plug. The Unit drops a point
 * every few blocks it walks; points the cable no longer bends around are pulled out again, so walking back shortens
 * it, and its length is measured along these points rather than in a straight line. A fixed budget a call: at most
 * {@link #CAP} points and {@link #READS} ground reads. The ground is asked through {@link Ground}, so checks run
 * without a world.
 */
public final class UmbilicalTrailR66
{
    /**
     * The top of the ground at a column: the first free block over the highest one that blocks motion. NaN when the
     * column is not known (its chunk is not loaded): the cable is then held where it lies, never pulled through it.
     */
    @FunctionalInterface
    public interface Ground
    {
        double top(int x, int z);
    }

    public static final int CAP = 48;
    /** A point is dropped once the plug's ground point is this far from the last one. */
    public static final double APPEND = 6;
    /** A stretch is clear when the ground never stands this much above the straight line between its ends. */
    public static final double RISE = 4;
    /** Ground is sampled every this many blocks along a stretch, more coarsely on stretches too long for the budget. */
    public static final double STEP = 2;
    public static final int READS = 16;

    private final double[] x = new double[CAP], y = new double[CAP], z = new double[CAP];
    private final double[] range = new double[2];
    /** The box round every point (min x, y, z, max x, y, z), worked out again after a point comes or goes. */
    private final double[] bounds = new double[6];
    private boolean boundsValid;
    private int size, cursor = 1, revision;

    /** Starts the trail at the socket's ground point. */
    public void reset(double socketX, double socketY, double socketZ)
    {
        x[0] = socketX; y[0] = socketY; z[0] = socketZ;
        size = 1;
        cursor = 1;
        revision++;
        boundsValid = false;
    }

    public int size() { return size; }
    public double x(int i) { return x[i]; }
    public double y(int i) { return y[i]; }
    public double z(int i) { return z[i]; }

    /** Changes whenever a point is added, removed or the trail restarts: the server sends the trail again then. */
    public int revision() { return revision; }

    /** Appends the plug's ground point once it is more than {@link #APPEND} from the last point; true if appended. */
    public boolean offer(double px, double py, double pz)
    {
        if (size == 0)
        {
            reset(px, py, pz);
            return true;
        }
        if (distance(size - 1, px, py, pz) <= APPEND) return false;
        if (size == CAP) removeFlattest(px, py, pz);
        x[size] = px; y[size] = py; z[size] = pz;
        size++;
        revision++;
        boundsValid = false;
        return true;
    }

    /** At the cap, the point where the cable turns least goes; the socket's point never does. */
    private void removeFlattest(double nextX, double nextY, double nextZ)
    {
        int best = -1;
        double straightest = -2;
        for (int i = 1; i < size; i++)
        {
            double nx = i + 1 < size ? x[i + 1] : nextX, ny = i + 1 < size ? y[i + 1] : nextY, nz = i + 1 < size ? z[i + 1] : nextZ;
            double ax = x[i] - x[i - 1], ay = y[i] - y[i - 1], az = z[i] - z[i - 1];
            double bx = nx - x[i], by = ny - y[i], bz = nz - z[i];
            double la = Math.sqrt(ax * ax + ay * ay + az * az), lb = Math.sqrt(bx * bx + by * by + bz * bz);
            double cos = la < 1e-9 || lb < 1e-9 ? 1 : (ax * bx + ay * by + az * bz) / (la * lb);
            if (cos > straightest)
            {
                straightest = cos;
                best = i;
            }
        }
        if (best > 0) remove(best);
    }

    private void remove(int index)
    {
        System.arraycopy(x, index + 1, x, index, size - index - 1);
        System.arraycopy(y, index + 1, y, index, size - index - 1);
        System.arraycopy(z, index + 1, z, index, size - index - 1);
        size--;
        revision++;
        boundsValid = false;
    }

    /**
     * Pulls the cable taut where nothing holds it: first the last point, as often as the stretch from the point
     * before it to the Unit is clear (walking back shortens the cable), then one inner point in turn. Returns the
     * number of points removed.
     */
    public int pull(double unitX, double unitY, double unitZ, Ground ground)
    {
        int budget = READS, removed = 0;
        while (size >= 2)
        {
            int i = size - 2, cost = reads(x[i], y[i], z[i], unitX, unitY, unitZ);
            if (cost > budget) break;
            budget -= cost;
            if (!clear(x[i], y[i], z[i], unitX, unitY, unitZ, ground)) break;
            size--;
            revision++;
            boundsValid = false;
            removed++;
        }
        if (size >= 3)
        {
            if (cursor < 1 || cursor > size - 2) cursor = 1;
            int i = cursor;
            int cost = reads(x[i - 1], y[i - 1], z[i - 1], x[i + 1], y[i + 1], z[i + 1]);
            if (cost <= budget)
            {
                if (clear(x[i - 1], y[i - 1], z[i - 1], x[i + 1], y[i + 1], z[i + 1], ground))
                {
                    remove(i);
                    removed++;
                }
                else cursor++;
            }
        }
        return removed;
    }

    private static int segments(double length)
    {
        return Math.min(READS + 1, Math.max(1, (int) Math.ceil(length / STEP)));
    }

    static int reads(double ax, double ay, double az, double bx, double by, double bz)
    {
        return segments(Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az))) - 1;
    }

    static boolean clear(double ax, double ay, double az, double bx, double by, double bz, Ground ground)
    {
        int n = segments(Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az)));
        for (int k = 1; k < n; k++)
        {
            double t = k / (double) n;
            double px = ax + (bx - ax) * t, py = ay + (by - ay) * t, pz = az + (bz - az) * t;
            if (!(ground.top((int) Math.floor(px), (int) Math.floor(pz)) <= py + RISE)) return false;
        }
        return true;
    }

    /** Length along the cable: the socket to each point in turn, then the last point to the Unit's ground point. */
    public double length(double unitX, double unitY, double unitZ)
    {
        if (size == 0) return 0;
        double total = 0;
        for (int i = 1; i < size; i++) total += distance(i - 1, x[i], y[i], z[i]);
        return total + distance(size - 1, unitX, unitY, unitZ);
    }

    private double distance(int i, double px, double py, double pz)
    {
        double dx = px - x[i], dy = py - y[i], dz = pz - z[i];
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Whether an attack box crosses the cable: any stretch on the ground, or the hanging part from the ground under
     * the plug up to the plug.
     */
    public boolean crosses(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            double groundX, double groundY, double groundZ, double plugX, double plugY, double plugZ)
    {
        return crossing(minX, minY, minZ, maxX, maxY, maxZ, groundX, groundY, groundZ, plugX, plugY, plugZ, null);
    }

    /**
     * As {@link #crosses}, and writes where the cable parts into {@code at} (x, y, z): the middle of the first
     * stretch's run inside the box, counted from the socket.
     */
    public boolean crossing(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            double groundX, double groundY, double groundZ, double plugX, double plugY, double plugZ, double[] at)
    {
        return crossing(minX, minY, minZ, maxX, maxY, maxZ, groundX, groundY, groundZ, plugX, plugY, plugZ, null, at);
    }

    /**
     * As above, leaving out the cable inside {@code skip} (min x, y, z, max x, y, z; null for none): the Unit's own
     * hull, where an attack box meets the body rather than the cable. The cut is the middle of the first run inside
     * the box and outside {@code skip}.
     */
    public boolean crossing(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            double groundX, double groundY, double groundZ, double plugX, double plugY, double plugZ,
            double[] skip, double[] at)
    {
        if (size == 0) return false;
        for (int i = 1; i < size; i++)
            if (hit(x[i - 1], y[i - 1], z[i - 1], x[i], y[i], z[i], minX, minY, minZ, maxX, maxY, maxZ, skip, at)) return true;
        int last = size - 1;
        return hit(x[last], y[last], z[last], groundX, groundY, groundZ, minX, minY, minZ, maxX, maxY, maxZ, skip, at)
                || hit(groundX, groundY, groundZ, plugX, plugY, plugZ, minX, minY, minZ, maxX, maxY, maxZ, skip, at);
    }

    /**
     * Whether a box can touch the stretches between the points at all: it meets the box round every point. The
     * stretch on to the Unit and the drop to its plug are not in it; the caller adds the Unit's own box.
     */
    public boolean near(double minX, double minY, double minZ, double maxX, double maxY, double maxZ)
    {
        if (size == 0) return false;
        double[] b = bounds();
        return maxX >= b[0] && minX <= b[3] && maxY >= b[1] && minY <= b[4] && maxZ >= b[2] && minZ <= b[5];
    }

    /** The box round every point, min x, y, z, max x, y, z; worked out again only after a point came or went. */
    double[] bounds()
    {
        if (!boundsValid && size > 0)
        {
            bounds[0] = bounds[3] = x[0];
            bounds[1] = bounds[4] = y[0];
            bounds[2] = bounds[5] = z[0];
            for (int i = 1; i < size; i++)
            {
                bounds[0] = Math.min(bounds[0], x[i]); bounds[3] = Math.max(bounds[3], x[i]);
                bounds[1] = Math.min(bounds[1], y[i]); bounds[4] = Math.max(bounds[4], y[i]);
                bounds[2] = Math.min(bounds[2], z[i]); bounds[5] = Math.max(bounds[5], z[i]);
            }
            boundsValid = true;
        }
        return bounds;
    }

    private boolean hit(double ax, double ay, double az, double bx, double by, double bz,
            double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double[] skip, double[] at)
    {
        range[0] = 0;
        range[1] = 1;
        if (!(slab(ax, bx - ax, minX, maxX, range) && slab(ay, by - ay, minY, maxY, range) && slab(az, bz - az, minZ, maxZ, range)))
            return false;
        double t0 = range[0], t1 = range[1];
        if (skip != null)
        {
            range[0] = 0;
            range[1] = 1;
            if (slab(ax, bx - ax, skip[0], skip[3], range) && slab(ay, by - ay, skip[1], skip[4], range)
                    && slab(az, bz - az, skip[2], skip[5], range))
            {
                // What is left of the run with the hull's part taken out: the piece before the hull, else the one after.
                if (Math.min(t1, range[0]) - t0 > 1e-6) t1 = Math.min(t1, range[0]);
                else if (t1 - Math.max(t0, range[1]) > 1e-6) t0 = Math.max(t0, range[1]);
                else return false;
            }
        }
        if (at != null)
        {
            double t = (t0 + t1) * .5;
            at[0] = ax + (bx - ax) * t;
            at[1] = ay + (by - ay) * t;
            at[2] = az + (bz - az) * t;
        }
        return true;
    }

    private static boolean slab(double origin, double delta, double min, double max, double[] range)
    {
        if (Math.abs(delta) < 1e-9) return origin >= min && origin <= max;
        double a = (min - origin) / delta, b = (max - origin) / delta;
        range[0] = Math.max(range[0], Math.min(a, b));
        range[1] = Math.min(range[1], Math.max(a, b));
        return range[0] <= range[1];
    }

    /** The points after the socket as half-block offsets from it, three ints a point. */
    public int[] pack()
    {
        int[] packed = new int[Math.max(0, size - 1) * 3];
        for (int i = 1; i < size; i++)
        {
            packed[(i - 1) * 3] = (int) Math.round((x[i] - x[0]) * 2);
            packed[(i - 1) * 3 + 1] = (int) Math.round((y[i] - y[0]) * 2);
            packed[(i - 1) * 3 + 2] = (int) Math.round((z[i] - z[0]) * 2);
        }
        return packed;
    }

    public void unpack(double socketX, double socketY, double socketZ, int[] packed)
    {
        reset(socketX, socketY, socketZ);
        for (int i = 0; i + 2 < packed.length && size < CAP; i += 3)
        {
            x[size] = socketX + packed[i] / 2.0;
            y[size] = socketY + packed[i + 1] / 2.0;
            z[size] = socketZ + packed[i + 2] / 2.0;
            size++;
        }
        boundsValid = false;
    }

    @Override
    public String toString()
    {
        return "UmbilicalTrailR66" + Arrays.toString(pack());
    }
}
