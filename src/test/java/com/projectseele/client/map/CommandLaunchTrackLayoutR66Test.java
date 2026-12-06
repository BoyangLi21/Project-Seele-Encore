package com.projectseele.client.map;

import static com.projectseele.client.map.CommandLaunchTrackLayoutR66.*;

import java.util.ArrayList;
import java.util.List;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchTrackR66;

/**
 * Run with AllChecks (R66): the command room's launch-track screen lays the routes out in its map box at one scale,
 * every Unit's line beside the others' at its own offset, every label inside the screen and clear of the others, the
 * exits, the banks and the cage marked; a Unit without a job is drawn to the surface launch; no routes, no network.
 */
public final class CommandLaunchTrackLayoutR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** As the real departures: the transfer's ramp to the bank, then the bank's own way out. */
    private static LaunchTrackR66.Profile profile(int unit, int bank)
    {
        List<float[]> points = new ArrayList<>();
        float cage = -1062 + unit * .5F;
        points.add(new float[]{0, cage});
        points.add(new float[]{30, cage + 2});
        points.add(new float[]{60 + bank * 12, -1040});
        switch (bank)
        {
            case 1 -> points.add(new float[]{60 + 12, -466});
            case 2 -> { points.add(new float[]{84 + 4, -1040}); points.add(new float[]{84 + 4, -540}); points.add(new float[]{84 + 30, 84}); }
            default -> { points.add(new float[]{96 + 200, -1000}); points.add(new float[]{96 + 1500, -400}); points.add(new float[]{96 + 1500, 175}); }
        }
        int n = points.size();
        float[] h = new float[n], y = new float[n], d = new float[n];
        for (int i = 0; i < n; i++)
        {
            h[i] = points.get(i)[0];
            y[i] = points.get(i)[1];
            if (i > 0) d[i] = d[i - 1] + (float) Math.hypot(h[i] - h[i - 1], y[i] - y[i - 1]);
        }
        return new LaunchTrackR66.Profile(h, y, d, d[2], d[n - 1]);
    }

    private static LaunchTrackR66.Routes routes(boolean withoutOne)
    {
        LaunchTrackR66.Profile[] profiles = new LaunchTrackR66.Profile[LaunchBoardR66.UNITS * LaunchTrackR66.BANKS];
        for (int unit = 0; unit < LaunchBoardR66.UNITS; unit++)
            for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
                profiles[unit * LaunchTrackR66.BANKS + bank - 1] = withoutOne && unit == 1 && bank == 2 ? null : profile(unit, bank);
        return new LaunchTrackR66.Routes(7, profiles);
    }

    private static final Width WIDTH = (text, size) -> text.length() * size * .75F;
    private static final String[] NAMES = {"GeoFront", "Tokyo-3", "Hakone"};

    private static void laidOut()
    {
        CommandLaunchTrackLayoutR66 l = CommandLaunchTrackLayoutR66.of(routes(false), NAMES, WIDTH);
        check(!l.empty() && l.reference == 1, "EVA-01's departures draw the network");
        for (Line line : l.lines)
        {
            check(line != null, "every route is laid out");
            for (int i = 0; i < line.size(); i++)
                check(line.x()[i] >= BOX_X0 && line.x()[i] <= BOX_X1 && line.y()[i] >= BOX_Y0 && line.y()[i] <= BOX_Y1,
                        "the routes stay in the map box: " + line.x()[i] + ", " + line.y()[i]);
        }
        for (int unit = 0; unit < LaunchBoardR66.UNITS; unit++)
        {
            Line line = l.lines[unit * LaunchTrackR66.BANKS + 1], shifted = l.shifted[unit * LaunchTrackR66.BANKS + 1];
            for (int i = 0; i < line.size(); i++)
            {
                double off = Math.hypot(shifted.x()[i] - line.x()[i], shifted.y()[i] - line.y()[i]);
                check(Math.abs(off - Math.abs(OFFSET[unit])) < 1e-3, "each Unit's line at its own offset: " + off);
            }
        }
        // A level stretch going right: 00 below it, 02 above it.
        Line flat0 = l.shifted[1], flat2 = l.shifted[2 * LaunchTrackR66.BANKS + 1], flat = l.lines[LaunchTrackR66.BANKS + 1];
        check(flat0.y()[0] > flat.y()[0] && flat2.y()[0] < flat.y()[0], "00 runs on the right of its travel, 02 on the left");
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            check(l.exits[bank - 1] != null && l.banks[bank - 1] != null, "every exit and bank is marked");
            Line network = l.network(bank);
            check(l.exits[bank - 1][1] == network.y()[network.size() - 1], "an exit is its route's end");
        }
        check(l.cage[0] == l.network(1).x()[0] && l.transfer != null, "the cage at the routes' foot");
        int lengths = 0;
        for (Label a : l.labels)
        {
            check(a.x() >= 2 && a.x() + a.width() <= W - 2 && a.y() >= BOX_Y0 - 2 && a.y() + a.size() <= BOX_Y1 + 2,
                    "a label inside the screen: " + a);
            for (Label b : l.labels)
                if (a != b)
                    check(a.x() >= b.x() + b.width() || b.x() >= a.x() + a.width() || a.y() >= b.y() + b.size() + .6F || b.y() >= a.y() + a.size() + .6F,
                            "labels clear of each other: " + a + " " + b);
            if (a.backed()) lengths++;
        }
        check(lengths >= 2, "the long shortened runs carry their lengths: " + lengths);
        check(l.labels.stream().anyMatch(a -> a.text().equals("y +175")) && l.labels.stream().anyMatch(a -> a.text().equals("y -466")),
                "the exits carry their heights");
        check(!l.breaks.isEmpty(), "shortened runs carry break marks");
        check(l.bank(0, 0) == LaunchTrackR66.DEFAULT_BANK && l.bank(2, LaunchTrackR66.choice(3, true)) == 3, "a job's bank, else the surface launch");
    }

    private static void gaps()
    {
        CommandLaunchTrackLayoutR66 l = CommandLaunchTrackLayoutR66.of(routes(true), NAMES, WIDTH);
        check(l.reference == 0, "a Unit missing a route gives the network to the next");
        check(l.bank(1, 0) == 1 && l.bank(1, LaunchTrackR66.choice(2, false)) == 1, "a missing route falls back to one the Unit has");
        CommandLaunchTrackLayoutR66 none = CommandLaunchTrackLayoutR66.of(null, NAMES, WIDTH);
        check(none.empty() && none.network(1) == null && none.labels.isEmpty() && none.bank(0, 0) == 0, "no routes, no network");
    }

    public static void main(String[] args)
    {
        laidOut();
        gaps();
        System.out.println("CommandLaunchTrackLayoutR66Test: " + checks + " checks passed");
    }
}
