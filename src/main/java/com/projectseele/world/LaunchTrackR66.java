package com.projectseele.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.world.phys.Vec3;

/**
 * R66: the command room's launch-track screen (CommandLaunchTrackClientR66 draws it), as numbers: the three Units'
 * real launch routes from the save's R52 directory, seen from the side, and where a launch board position
 * (LaunchBoardR66) lies on them. The owner, 2026-12-06: three Units as three coloured points on the three real launch
 * routes, from the cage through the transfer to the launch area, on an upright screen beside the hologram.
 * <p>
 * A route travels as its profile: for each kept point the horizontal distance from the cage, the height, and the
 * distance along the route, in metres, with the distance of its launch bank and the whole length. The screen draws
 * the cage, the transfer and the bank at one scale; past the bank every straight run longer than SQUEEZE_FROM metres is
 * drawn shorter along itself, so it keeps its direction, and is marked as shortened with its real length.
 * <p>
 * Pure, but sample(), which reads a directory: LaunchTrackR66Test holds the profile, the shortening and the mapping.
 */
public final class LaunchTrackR66
{
    public static final int BANKS = 3;
    /** The exits of banks 1, 2 and 3. */
    public static final String[] EXITS = {"GEOFRONT", "TOKYO-3", "HAKONE"};
    /** A Unit's route on the wire: its bank (1..3, 0 for no job) and whether the job is a recovery. */
    public static final int RECOVERY = 4;
    /** The bank the screen shows for a Unit without a job: the surface launch (bank 2, Tokyo-3). */
    public static final int DEFAULT_BANK = 2;
    /** Most points a profile keeps (a Hakone route keeps about twenty). */
    public static final int MOST_POINTS = 256;
    /** Shortening past the bank: a run of L > SQUEEZE_FROM metres is drawn SQUEEZE_FROM * (L / SQUEEZE_FROM)^p long, p from
     *  SQUEEZE_LEVEL for a level run to SQUEEZE_UPRIGHT for an upright one (the long Hakone gallery shrinks most). */
    public static final double SQUEEZE_FROM = 60, SQUEEZE_UPRIGHT = .28, SQUEEZE_LEVEL = .10;
    /** Simplification tolerance in metres, on the cage's side of the bank and past it. */
    private static final double YARD_TOLERANCE = .3, SHAFT_TOLERANCE = 1.5;

    private LaunchTrackR66() {}

    public static int choice(int bank, boolean recovery)
    {
        return bank < 1 || bank > BANKS ? 0 : bank | (recovery ? RECOVERY : 0);
    }

    public static int bank(int choice)
    {
        int bank = choice & 3;
        return bank >= 1 && bank <= BANKS ? bank : 0;
    }

    public static boolean recovery(int choice)
    {
        return (choice & RECOVERY) != 0 && bank(choice) != 0;
    }

    /**
     * One launch route from the side: per point the horizontal distance from the cage, the height, the distance along
     * the route (metres); the distance of the launch bank (0 where the route has no stopped bank) and the length.
     */
    public record Profile(float[] h, float[] y, float[] d, float ready, float total)
    {
        public Profile
        {
            if (h.length != y.length || h.length != d.length || h.length < 2 || h.length > MOST_POINTS)
                throw new IllegalArgumentException("a profile of 2.." + MOST_POINTS + " points, not " + h.length);
            for (int i = 0; i < h.length; i++)
                if (!Float.isFinite(h[i]) || !Float.isFinite(y[i]) || !Float.isFinite(d[i]) || i > 0 && (d[i] < d[i - 1] || h[i] < h[i - 1]))
                    throw new IllegalArgumentException("finite points, forward along the route");
            if (!Float.isFinite(ready) || !Float.isFinite(total) || ready < 0 || total <= 0 || ready >= total)
                throw new IllegalArgumentException("a bank inside the route");
        }

        public boolean phased()
        {
            return ready > 0;
        }

        @Override
        public boolean equals(Object other)
        {
            return other instanceof Profile p && Arrays.equals(h, p.h) && Arrays.equals(y, p.y) && Arrays.equals(d, p.d)
                    && ready == p.ready && total == p.total;
        }

        @Override
        public int hashCode()
        {
            return ((Arrays.hashCode(h) * 31 + Arrays.hashCode(y)) * 31 + Arrays.hashCode(d)) * 31 + Float.hashCode(ready) * 7 + Float.hashCode(total);
        }

        @Override
        public String toString()
        {
            return "Profile[" + h.length + " points, bank at " + ready + " of " + total + " m]";
        }
    }

    /** The three Units' launch routes: profile(variant, bank) or null where the directory has none; key names the directory. */
    public record Routes(int key, Profile[] profiles)
    {
        public Routes
        {
            if (profiles.length != LaunchBoardR66.UNITS * BANKS) throw new IllegalArgumentException("three Units by three banks");
            profiles = profiles.clone();
        }

        public Profile profile(int variant, int bank)
        {
            return variant < 0 || variant >= LaunchBoardR66.UNITS || bank < 1 || bank > BANKS ? null : profiles[variant * BANKS + bank - 1];
        }

        @Override
        public boolean equals(Object other)
        {
            return other instanceof Routes r && key == r.key && Arrays.equals(profiles, r.profiles);
        }

        @Override
        public int hashCode()
        {
            return key * 31 + Arrays.hashCode(profiles);
        }
    }

    // ----- from the directory -----

    /** The departures of every Unit from every bank, read from the installed directory (null where one is missing). */
    public static Routes sample(NervRouteDirectoryR52 directory)
    {
        Profile[] profiles = new Profile[LaunchBoardR66.UNITS * BANKS];
        Map<String, List<double[]>> legs = new HashMap<>();
        for (NervRouteDirectoryR52.Route route : directory.routes().values())
        {
            if (route.recovery() || route.variant() < 0 || route.variant() >= LaunchBoardR66.UNITS) continue;
            int at = route.variant() * BANKS + route.bank() - 1;
            if (profiles[at] != null && profiles[at].total() <= directory.routeLength(route)) continue;
            profiles[at] = sample(directory, route, legs);
        }
        return new Routes(directory.fingerprint().hashCode(), profiles);
    }

    private static Profile sample(NervRouteDirectoryR52 directory, NervRouteDirectoryR52.Route route, Map<String, List<double[]>> legs)
    {
        double ready = route.phased() ? directory.readyDistanceR53(route) : 0, before = 0, h = 0;
        List<double[]> points = new ArrayList<>();
        Vec3 last = null;
        for (String id : route.legs())
        {
            var leg = directory.leg(id);
            // A leg's own points: every two metres along a curved or graded one, its ends along a straight one.
            List<double[]> own = legs.computeIfAbsent(id, key ->
            {
                double length = directory.legLength(leg);
                int n = leg.centreCurve() != null || leg.rampProfile() != null ? (int) Math.max(8, Math.min(1024, Math.ceil(length / 2))) : 1;
                List<double[]> out = new ArrayList<>(n + 1);
                for (int i = 0; i <= n; i++)
                {
                    double f = i / (double) n;
                    Vec3 p = directory.centrePoint(leg, f);
                    out.add(new double[]{p.x, p.y, p.z, directory.legDistance(leg, f)});
                }
                return out;
            });
            for (double[] q : own)
            {
                Vec3 p = new Vec3(q[0], q[1], q[2]);
                if (last != null)
                {
                    double step = Math.hypot(p.x - last.x, p.z - last.z);
                    if (step < 1e-6 && Math.abs(p.y - last.y) < 1e-6) continue;
                    h += step;
                }
                points.add(new double[]{h, p.y, before + q[3]});
                last = p;
            }
            before += directory.legLength(leg);
        }
        double total = before;
        if (!(ready > 0 && ready < total)) ready = 0;
        List<double[]> kept = keep(points, ready);
        float[] hs = new float[kept.size()], ys = new float[kept.size()], ds = new float[kept.size()];
        for (int i = 0; i < hs.length; i++)
        {
            hs[i] = (float) kept.get(i)[0];
            ys[i] = (float) kept.get(i)[1];
            ds[i] = (float) Math.min(total, kept.get(i)[2]);
            if (i > 0)
            {
                hs[i] = Math.max(hs[i], hs[i - 1]);
                ds[i] = Math.max(ds[i], ds[i - 1]);
            }
        }
        return new Profile(hs, ys, ds, (float) ready, (float) total);
    }

    /** The points a profile keeps: simplified apart on the cage's side of the bank and past it, the bank kept. */
    static List<double[]> keep(List<double[]> points, double ready)
    {
        int split = 0;
        while (split < points.size() - 1 && points.get(split + 1)[2] <= ready + 1e-6) split++;
        List<double[]> out = new ArrayList<>();
        if (ready > 0 && split > 0)
        {
            out.addAll(simplify(points.subList(0, split + 1), YARD_TOLERANCE));
            out.remove(out.size() - 1);
            out.addAll(simplify(points.subList(split, points.size()), SHAFT_TOLERANCE));
        }
        else out.addAll(simplify(points, SHAFT_TOLERANCE));
        double tolerance = SHAFT_TOLERANCE;
        while (out.size() > MOST_POINTS)
        {
            tolerance *= 2;
            out = simplify(points, tolerance);
        }
        return out;
    }

    /** Douglas-Peucker on (h, y): the fewest points within tolerance of the line through them. */
    static List<double[]> simplify(List<double[]> points, double tolerance)
    {
        int n = points.size();
        if (n < 3) return new ArrayList<>(points);
        boolean[] keep = new boolean[n];
        keep[0] = keep[n - 1] = true;
        int[] stack = {0, n - 1};
        List<int[]> spans = new ArrayList<>();
        spans.add(stack);
        while (!spans.isEmpty())
        {
            int[] span = spans.remove(spans.size() - 1);
            double[] a = points.get(span[0]), b = points.get(span[1]);
            double dx = b[0] - a[0], dy = b[1] - a[1], length = Math.hypot(dx, dy);
            double far = -1;
            int at = -1;
            for (int i = span[0] + 1; i < span[1]; i++)
            {
                double[] p = points.get(i);
                double off = length < 1e-9 ? Math.hypot(p[0] - a[0], p[1] - a[1]) : Math.abs((p[0] - a[0]) * dy - (p[1] - a[1]) * dx) / length;
                if (off > far)
                {
                    far = off;
                    at = i;
                }
            }
            if (at >= 0 && far > tolerance)
            {
                keep[at] = true;
                spans.add(new int[]{span[0], at});
                spans.add(new int[]{at, span[1]});
            }
        }
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) if (keep[i]) out.add(points.get(i));
        return out;
    }

    // ----- on the screen -----

    /**
     * A profile as drawn: per point u (forward) and v (up) in metres, the route distance; per edge (ending at point i)
     * whether it was shortened and its real length.
     */
    public record Drawn(float[] u, float[] v, float[] d, boolean[] shortened, float[] length) {}

    public static Drawn drawn(Profile p)
    {
        int n = p.h().length;
        float[] u = new float[n], v = new float[n], length = new float[n];
        boolean[] shortened = new boolean[n];
        v[0] = p.y()[0];
        for (int i = 1; i < n; i++)
        {
            double dh = p.h()[i] - p.h()[i - 1], dy = p.y()[i] - p.y()[i - 1], real = Math.hypot(dh, dy);
            boolean past = p.d()[i - 1] >= p.ready() - 1e-3;
            double k = 1;
            if (past && real > SQUEEZE_FROM)
            {
                double power = SQUEEZE_LEVEL + (SQUEEZE_UPRIGHT - SQUEEZE_LEVEL) * Math.abs(dy) / real;
                k = SQUEEZE_FROM * Math.pow(real / SQUEEZE_FROM, power) / real;
                shortened[i] = true;
            }
            u[i] = (float) (u[i - 1] + dh * k);
            v[i] = (float) (v[i - 1] + dy * k);
            length[i] = (float) real;
        }
        return new Drawn(u, v, p.d().clone(), shortened, length);
    }

    /**
     * The distance along the departure route of a board position (LaunchBoardR66.Unit.position, 0..3), as the board
     * made it: the cage's stretch (below 1) is the cage itself; the transfer runs to the bank, the shaft from it to the
     * outlet. A recovery's position comes down the same stretches, so it maps the same way.
     */
    public static double distance(float position, Profile p)
    {
        if (!(position > LaunchBoardR66.TRANSFER)) return 0;
        float share = Math.min(1, position - (position >= LaunchBoardR66.BANK ? LaunchBoardR66.BANK : LaunchBoardR66.TRANSFER));
        if (!p.phased()) return share * p.total();
        return position < LaunchBoardR66.BANK ? share * p.ready() : p.ready() + share * (p.total() - p.ready());
    }

    /** The point (u, v) of a polyline with route distances d at a distance along it. */
    public static float[] at(float[] u, float[] v, float[] d, double distance)
    {
        int n = d.length;
        if (distance <= d[0]) return new float[]{u[0], v[0]};
        for (int i = 1; i < n; i++)
            if (distance <= d[i])
            {
                double span = d[i] - d[i - 1], f = span <= 0 ? 1 : (distance - d[i - 1]) / span;
                return new float[]{(float) (u[i - 1] + (u[i] - u[i - 1]) * f), (float) (v[i - 1] + (v[i] - v[i - 1]) * f)};
            }
        return new float[]{u[n - 1], v[n - 1]};
    }
}
