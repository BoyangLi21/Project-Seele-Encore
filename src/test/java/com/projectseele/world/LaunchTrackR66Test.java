package com.projectseele.world;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonParser;

/**
 * Run with AllChecks (R66): the command room's launch-track screen as numbers. A Unit's route packs into a byte and
 * back; a profile keeps the route's points forward, its bank and its length; the cage, the transfer and the bank are
 * drawn at one scale and only straight runs past the bank longer than SQUEEZE_FROM are shortened, along themselves,
 * upright ones most; a board position lands where the board meant it on the route; the departures of every Unit and
 * bank are read from a directory. With a world folder as its argument it reads that save's directory and prints what
 * the screen would get.
 */
public final class LaunchTrackR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(double a, double b, double within)
    {
        return Math.abs(a - b) <= within;
    }

    /** A route like the real ones: up the transfer's ramp to its bank, a short level run, then up its shaft. */
    static LaunchTrackR66.Profile profile(float level, float rise)
    {
        float[] h = {0, 20, 60, 60 + level, 60 + level};
        float[] y = {-1062, -1060, -1040, -1040, -1040 + rise};
        float[] d = new float[h.length];
        for (int i = 1; i < h.length; i++) d[i] = d[i - 1] + (float) Math.hypot(h[i] - h[i - 1], y[i] - y[i - 1]);
        return new LaunchTrackR66.Profile(h, y, d, d[2], d[d.length - 1]);
    }

    private static void choices()
    {
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
            for (boolean recovery : new boolean[]{false, true})
            {
                int choice = LaunchTrackR66.choice(bank, recovery);
                check(choice > 0 && choice < 256, "a route fits in a byte");
                check(LaunchTrackR66.bank(choice) == bank && LaunchTrackR66.recovery(choice) == recovery, "a route packs and unpacks: " + bank + " " + recovery);
            }
        check(LaunchTrackR66.choice(0, true) == 0 && LaunchTrackR66.choice(4, false) == 0, "no bank is no route");
        check(LaunchTrackR66.bank(0) == 0 && !LaunchTrackR66.recovery(0), "no route has no bank and is no recovery");
    }

    private static void profiles()
    {
        LaunchTrackR66.Profile p = profile(10, 600);
        check(p.phased() && near(p.ready(), p.d()[2], 1e-4), "the bank is where the transfer ends");
        check(p.equals(profile(10, 600)) && p.hashCode() == profile(10, 600).hashCode(), "equal profiles are equal");
        check(!p.equals(profile(10, 601)), "different profiles are not");
        for (Runnable bad : List.<Runnable>of(
                () -> new LaunchTrackR66.Profile(new float[]{0}, new float[]{0}, new float[]{0}, 0, 1),
                () -> new LaunchTrackR66.Profile(new float[]{0, 1}, new float[]{0, 1}, new float[]{1, 0}, 0, 2),
                () -> new LaunchTrackR66.Profile(new float[]{1, 0}, new float[]{0, 1}, new float[]{0, 1}, 0, 2),
                () -> new LaunchTrackR66.Profile(new float[]{0, 1}, new float[]{0, Float.NaN}, new float[]{0, 1}, 0, 2),
                () -> new LaunchTrackR66.Profile(new float[]{0, 1}, new float[]{0, 1}, new float[]{0, 1}, 2, 2),
                () -> new LaunchTrackR66.Profile(new float[LaunchTrackR66.MOST_POINTS + 1], new float[LaunchTrackR66.MOST_POINTS + 1],
                        new float[LaunchTrackR66.MOST_POINTS + 1], 0, 1)))
        {
            boolean refused = false;
            try { bad.run(); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "a broken profile is refused");
        }
    }

    private static void drawing()
    {
        LaunchTrackR66.Profile p = profile(300, 600);
        LaunchTrackR66.Drawn d = LaunchTrackR66.drawn(p);
        for (int i = 1; i <= 2; i++)
        {
            check(!d.shortened()[i], "the transfer is drawn at scale");
            check(near(d.u()[i] - d.u()[i - 1], p.h()[i] - p.h()[i - 1], 1e-3) && near(d.v()[i] - d.v()[i - 1], p.y()[i] - p.y()[i - 1], 1e-3),
                    "the transfer keeps its shape");
        }
        double level = Math.hypot(d.u()[3] - d.u()[2], d.v()[3] - d.v()[2]);
        double upright = Math.hypot(d.u()[4] - d.u()[3], d.v()[4] - d.v()[3]);
        check(d.shortened()[3] && d.shortened()[4], "long runs past the bank are shortened");
        check(near(level, 60 * Math.pow(300 / 60.0, LaunchTrackR66.SQUEEZE_LEVEL), 1e-2), "a level run shortens least: " + level);
        check(near(upright, 60 * Math.pow(600 / 60.0, LaunchTrackR66.SQUEEZE_UPRIGHT), 1e-2), "an upright run shortens most: " + upright);
        check(near(d.v()[3], d.v()[2], 1e-4) && near(d.u()[4], d.u()[3], 1e-4), "a shortened run keeps its direction");
        check(near(d.length()[3], 300, 1e-3) && near(d.length()[4], 600, 1e-3), "a shortened run keeps its real length");
        LaunchTrackR66.Drawn short_ = LaunchTrackR66.drawn(profile(10, 50));
        check(!short_.shortened()[3] && !short_.shortened()[4], "runs up to SQUEEZE_FROM are drawn at scale");
        check(level < 300 && upright < 600 && upright > level * .9, "the shaft still reads as the longest part");
    }

    private static void positions()
    {
        LaunchTrackR66.Profile p = profile(10, 600);
        check(LaunchTrackR66.distance(0, p) == 0 && LaunchTrackR66.distance(.7F, p) == 0 && LaunchTrackR66.distance(1, p) == 0,
                "the cage's stretch is the cage");
        check(near(LaunchTrackR66.distance(1.5F, p), p.ready() / 2, 1e-3), "half the transfer is half way to the bank");
        check(near(LaunchTrackR66.distance(2, p), p.ready(), 1e-3), "the bank");
        check(near(LaunchTrackR66.distance(2.5F, p), p.ready() + (p.total() - p.ready()) / 2, 1e-3), "half the shaft");
        check(near(LaunchTrackR66.distance(3, p), p.total(), 1e-3) && near(LaunchTrackR66.distance(3.5F, p), p.total(), 1e-3), "the outlet, and no further");
        float[] h = {0, 100}, y = {0, 100}, d = {0, 141.42F};
        LaunchTrackR66.Profile unphased = new LaunchTrackR66.Profile(h, y, d, 0, 141.42F);
        check(near(LaunchTrackR66.distance(1.25F, unphased), 141.42F / 4, 1e-3) && near(LaunchTrackR66.distance(2.5F, unphased), 141.42F / 2, 1e-3),
                "a route without a stopped bank: each stretch its share of the whole");
        float[] u = {0, 10, 10}, v = {0, 0, 20}, dist = {0, 10, 30};
        float[] a = LaunchTrackR66.at(u, v, dist, 5), b = LaunchTrackR66.at(u, v, dist, 20), c = LaunchTrackR66.at(u, v, dist, 99), e = LaunchTrackR66.at(u, v, dist, -1);
        check(near(a[0], 5, 1e-4) && near(a[1], 0, 1e-4) && near(b[0], 10, 1e-4) && near(b[1], 10, 1e-4), "points between the kept ones");
        check(near(c[0], 10, 1e-4) && near(c[1], 20, 1e-4) && near(e[0], 0, 1e-4) && near(e[1], 0, 1e-4), "ends held");
    }

    private static void keeping()
    {
        List<double[]> points = new ArrayList<>();
        for (int i = 0; i <= 50; i++) points.add(new double[]{i, i * .5, i * 1.118});
        for (int i = 1; i <= 50; i++) points.add(new double[]{50, 25 + i * 4, 55.9 + i * 4});
        List<double[]> kept = LaunchTrackR66.keep(points, 55.9);
        check(kept.size() == 3, "straight runs keep their ends and the corner: " + kept.size());
        boolean bank = false;
        for (double[] q : kept) bank |= near(q[2], 55.9, 1e-6);
        check(bank, "the bank's point is kept");
        List<double[]> wavy = new ArrayList<>();
        for (int i = 0; i <= 400; i++) wavy.add(new double[]{i, Math.sin(i * .3) * 20, i});
        check(LaunchTrackR66.keep(wavy, 0).size() <= LaunchTrackR66.MOST_POINTS, "never more than MOST_POINTS");
    }

    private static void sampled(NervRouteDirectoryR52 directory, boolean print)
    {
        LaunchTrackR66.Routes routes = LaunchTrackR66.sample(directory);
        check(routes.key() == directory.fingerprint().hashCode(), "the routes are named by their directory");
        int count = 0, points = 0;
        for (var route : directory.routes().values())
        {
            if (route.recovery() || route.variant() < 0 || route.variant() >= LaunchBoardR66.UNITS) continue;
            LaunchTrackR66.Profile p = routes.profile(route.variant(), route.bank());
            check(p != null, "every departure has its profile: " + route.id());
            check(near(p.total(), directory.routeLength(route), 1e-2 * Math.max(1, p.total())), "a profile is its route's length: " + route.id());
            check(p.d()[0] == 0 && near(p.d()[p.d().length - 1], p.total(), 1e-2 * Math.max(1, p.total())), "from the cage to the outlet: " + route.id());
            if (route.phased()) check(near(p.ready(), directory.readyDistanceR53(route), 1e-2), "the bank is the route's own: " + route.id());
            if (print)
                System.out.printf("  %s: %d points, bank at %.1f of %.1f m, top y %.0f%n", route.id(), p.h().length, p.ready(), p.total(), p.y()[p.y().length - 1]);
        }
        for (LaunchTrackR66.Profile p : routes.profiles()) if (p != null) { count++; points += p.h().length; }
        check(count > 0, "a directory with departures gives profiles");
        if (print) System.out.printf("  %d profiles, %d points, %d bytes of points%n", count, points, points * 12);
    }

    public static void main(String[] args) throws Exception
    {
        choices();
        profiles();
        drawing();
        positions();
        keeping();
        sampled(NervRouteDirectoryR52.parse(NervRouteFixtureR52.rootFixture()), false);
        if (args.length == 1)
            sampled(NervRouteDirectoryR52.parse(JsonParser.parseString(Files.readString(Path.of(args[0]).resolve("ROOT_RUNTIME_DIRECTORY.json"))).getAsJsonObject()), true);
        System.out.println("LaunchTrackR66Test: " + checks + " checks passed");
    }
}
