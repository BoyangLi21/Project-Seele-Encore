package com.projectseele.client;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Red aircraft-warning lights on the tall surveyed towers, and the windows going dark during an Angel alert.
 * Pure logic: the shell survey goes in, light anchors and per-tower levels come out. {@link CitySkylineR66} draws them.
 */
public final class CityRoofBeaconsR66
{
    public static final int TOWERS = 100;
    /** Street surface (top of the y 80 road blocks) under every surveyed tower. */
    static final int STREET_Y = 81;
    /** Towers whose highest point stands this far above the street carry beacons. */
    static final int MIN_ROOF = 30;
    /** A beacon fades out over these last blocks while its tower lowers below {@link #MIN_ROOF}. */
    static final float RETRACT_FADE = 4F;
    /** One flash cycle: about one second on and one second off. */
    static final int PERIOD_TICKS = 40;
    /** Adjacent towers (the city grid is 40 blocks) keep at least this much of a cycle between their flashes. */
    static final float MIN_SEPARATION = .12F, NEIGHBOUR = 48F;
    /** Small top features up to this footprint (a mast, a 3x3 crown) get one more light on their tip. */
    static final int MAST_BOUNDS = 9;
    /** Alert darkness in fortieths: out within a second (two steps a tick), back within two (one a tick). */
    static final int DARK_STEPS = 40;
    /** Floats per light: x, y, z at full height, tower, full retraction displacement. */
    public static final int STRIDE = 5;

    public final float[] points;
    public final int count;
    final boolean[] lit = new boolean[TOWERS];
    final float[] roof = new float[TOWERS], drop = new float[TOWERS], phase = new float[TOWERS];
    final int[] x = new int[TOWERS], z = new int[TOWERS];

    private CityRoofBeaconsR66(float[] points, int count)
    {
        this.points = points;
        this.count = count;
    }

    /** Reads city_shells_r66: '>IH' header, then per tower '>8h' frame and bounds, '>I' count, '>BhhhBBBBBB' quads. */
    public static CityRoofBeaconsR66 plan(byte[] survey) throws IOException
    {
        float[] out = new float[TOWERS * 5 * STRIDE];
        int lights = 0;
        float[] roofs = new float[TOWERS], drops = new float[TOWERS];
        int[] xs = new int[TOWERS], zs = new int[TOWERS];
        boolean[] has = new boolean[TOWERS];
        try (var in = new DataInputStream(new ByteArrayInputStream(survey)))
        {
            if (in.readInt() != 0x54333636 || in.readUnsignedShort() != TOWERS) throw new IOException("Skyline header");
            for (int i = 0; i < TOWERS; i++)
            {
                int fx = in.readShort(), fy = in.readShort(), fz = in.readShort(), low = in.readShort();
                in.skipNBytes(8);
                int n = in.readInt();
                if (n <= 0 || n > 100000) throw new IOException("Invalid skyline surface count");
                // Per diagonal (+x+z, +x-z, -x+z, -x-z): the roof cell reaching furthest out, one block of height
                // worth two of reach, so parapet posts win over a ledge just below them.
                int[] bestScore = new int[4], bestU = new int[4], bestW = new int[4], bestPlane = new int[4];
                Arrays.fill(bestScore, Integer.MIN_VALUE);
                int top = Integer.MIN_VALUE, topU0 = 0, topU1 = 0, topW0 = 0, topW1 = 0;
                for (int q = 0; q < n; q++)
                {
                    int face = in.readUnsignedByte(), plane = in.readShort(), u = in.readShort(), w = in.readShort();
                    int width = in.readUnsignedByte(), height = in.readUnsignedByte();
                    in.skipNBytes(4);
                    if (face != 4 || width == 0 || height == 0) continue;
                    for (int d = 0; d < 4; d++)
                    {
                        int sx = d < 2 ? 1 : -1, sz = (d & 1) == 0 ? 1 : -1;
                        int cu = sx > 0 ? u + width - 1 : u, cw = sz > 0 ? w + height - 1 : w;
                        int score = sx * cu + sz * cw + 2 * plane;
                        // Round crowns tie all along their rim: take the cell nearest the diagonal itself.
                        if (score > bestScore[d] || score == bestScore[d] && (plane > bestPlane[d] || plane == bestPlane[d]
                                && Math.abs(sx * cu - sz * cw) < Math.abs(sx * bestU[d] - sz * bestW[d])))
                        {
                            bestScore[d] = score; bestU[d] = cu; bestW[d] = cw; bestPlane[d] = plane;
                        }
                    }
                    if (plane > top) { top = plane; topU0 = u; topU1 = u + width; topW0 = w; topW1 = w + height; }
                    else if (plane == top)
                    {
                        topU0 = Math.min(topU0, u); topU1 = Math.max(topU1, u + width);
                        topW0 = Math.min(topW0, w); topW1 = Math.max(topW1, w + height);
                    }
                }
                xs[i] = fx; zs[i] = fz; drops[i] = low - fy;
                if (top == Integer.MIN_VALUE) continue;
                roofs[i] = fy + top - STREET_Y;
                if (roofs[i] < MIN_ROOF) continue;
                has[i] = true;
                int corners = 0;
                for (int d = 0; d < 4; d++)
                {
                    boolean repeat = false;
                    for (int e = 0; e < d; e++) repeat |= bestU[e] == bestU[d] && bestW[e] == bestW[d] && bestPlane[e] == bestPlane[d];
                    if (repeat) continue;
                    int sx = d < 2 ? 1 : -1, sz = (d & 1) == 0 ? 1 : -1;
                    lights = put(out, lights, fx + bestU[d] + .5F + sx * .25F, fy + bestPlane[d] + .55F, fz + bestW[d] + .5F + sz * .25F, i, drops[i]);
                    corners = Math.max(corners, bestPlane[d]);
                }
                if (top > corners && (topU1 - topU0) * (topW1 - topW0) <= MAST_BOUNDS)
                    lights = put(out, lights, fx + (topU0 + topU1) * .5F, fy + top + .55F, fz + (topW0 + topW1) * .5F, i, drops[i]);
            }
            if (in.read() != -1) throw new IOException("Invalid skyline survey length");
        }
        var plan = new CityRoofBeaconsR66(Arrays.copyOf(out, lights * STRIDE), lights);
        System.arraycopy(has, 0, plan.lit, 0, TOWERS);
        System.arraycopy(roofs, 0, plan.roof, 0, TOWERS);
        System.arraycopy(drops, 0, plan.drop, 0, TOWERS);
        System.arraycopy(xs, 0, plan.x, 0, TOWERS);
        System.arraycopy(zs, 0, plan.z, 0, TOWERS);
        System.arraycopy(phases(xs, zs, has), 0, plan.phase, 0, TOWERS);
        return plan;
    }

    private static int put(float[] out, int index, float x, float y, float z, int tower, float drop)
    {
        int j = index * STRIDE;
        out[j] = x; out[j + 1] = y; out[j + 2] = z; out[j + 3] = tower; out[j + 4] = drop;
        return index + 1;
    }

    /**
     * Each beacon tower's flash offset in cycles. Towers are taken north to south; each takes the first of a
     * well-spread candidate run that keeps {@link #MIN_SEPARATION} from the neighbours already given one.
     */
    static float[] phases(int[] xs, int[] zs, boolean[] has)
    {
        Integer[] order = new Integer[xs.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> zs[a] != zs[b] ? Integer.compare(zs[a], zs[b]) : xs[a] != xs[b] ? Integer.compare(xs[a], xs[b]) : Integer.compare(a, b));
        float[] phase = new float[xs.length];
        boolean[] given = new boolean[xs.length];
        for (int i : order)
        {
            if (!has[i]) continue;
            float start = unit(i), best = start, bestGap = -1;
            for (int k = 0; k < 64; k++)
            {
                float candidate = (float) ((start + k * 0.6180339887) % 1.0);
                float gap = 1;
                for (int j = 0; j < xs.length; j++)
                    if (given[j] && Math.max(Math.abs(xs[j] - xs[i]), Math.abs(zs[j] - zs[i])) <= NEIGHBOUR)
                        gap = Math.min(gap, apart(candidate, phase[j]));
                if (gap >= MIN_SEPARATION) { best = candidate; break; }
                if (gap > bestGap) { bestGap = gap; best = candidate; }
            }
            phase[i] = best;
            given[i] = true;
        }
        return phase;
    }

    /** Distance between two phases around the cycle, 0 to 0.5. */
    static float apart(float a, float b)
    {
        float d = Math.abs(a - b) % 1F;
        return Math.min(d, 1F - d);
    }

    /** Flash brightness at a point of the cycle: a quick rise, half a cycle lit, a slightly slower fall, then dark. */
    static float blink(double cycles)
    {
        float c = (float) (cycles - Math.floor(cycles));
        return smooth(c / .04F) * (1F - smooth((c - .5F) / .06F));
    }

    /** 1 at night, 0 in daylight, from the level's sky darkening value (0.2 at night, 1 at noon). */
    static float night(float daylight)
    {
        return 1F - smooth((daylight - .35F) / .45F);
    }

    /** Beacons ride their roof down and go out as it sinks below {@link #MIN_ROOF} above the street. */
    static float retracted(float roofAboveStreet)
    {
        return smooth((roofAboveStreet - (MIN_ROOF - RETRACT_FADE)) / RETRACT_FADE);
    }

    /**
     * Per-tower beacon level for this frame. {@code retraction} is the shown tower offset (0 raised, 1 lowered,
     * negative unknown); {@code power} is the service-area supply and {@code district} each tower's area in it.
     */
    void levels(float[] out, float[] retraction, double cycles, float night, float[] power, int[] district)
    {
        for (int i = 0; i < TOWERS; i++)
        {
            float f = retraction[i];
            if (!lit[i] || f < 0 || night <= 0) { out[i] = 0; continue; }
            out[i] = night * blink(cycles + phase[i]) * power[district[i]] * retracted(roof[i] + drop[i] * f);
        }
    }

    /** Alert darkness, 0 normal to {@link #DARK_STEPS} all windows out, moved one client tick toward the alarm state. */
    static int stepDark(int dark, boolean alert)
    {
        return alert ? Math.min(DARK_STEPS, dark + 2) : Math.max(0, dark - 1);
    }

    /** One tower's window glow (1 lit, 0 out) at an alert darkness 0 to 1. Towers switch one after another. */
    static float windowLevel(float dark, int tower)
    {
        return 1F - smooth(dark * 2F - unit(tower ^ 0x5bd1e995));
    }

    static void windowLevels(float[] out, float dark)
    {
        for (int i = 0; i < out.length; i++) out[i] = windowLevel(dark, i);
    }

    private static float smooth(float t)
    {
        t = Math.max(0F, Math.min(1F, t));
        return t * t * (3F - 2F * t);
    }

    /** Fixed per-tower value in [0, 1). */
    static float unit(int seed)
    {
        int h = seed * 0x9E3779B9 + 0x7F4A7C15;
        h ^= h >>> 16; h *= 0x85EBCA6B; h ^= h >>> 13; h *= 0xC2B2AE35; h ^= h >>> 16;
        return (h >>> 8) / (float) (1 << 24);
    }
}
