package com.projectseele.client.map;

import static com.projectseele.client.map.CommandLaunchTrackLayoutR66.*;

import java.util.ArrayList;
import java.util.List;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchBoardR66.Status;
import com.projectseele.world.LaunchBoardR66.Unit;
import com.projectseele.world.LaunchTrackR66;

/**
 * Run with AllChecks (R66): the command room's launch-track screen lays the routes out in its map box (heights at most
 * VERTICAL times the lengths' scale),
 * every Unit's line beside the others' at its own offset, the exits' names inside the screen and clear of each other,
 * the exits, the banks and the cage marked; a Unit without a job is drawn to the surface launch; no routes, no network.
 * Its words are few and English (the owner, 2026-12-06): the exits' names are the only labels, every status has its
 * en_us word, and a Unit's row reads as one line, its job's exit only while it has one.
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

    private static void laidOut()
    {
        CommandLaunchTrackLayoutR66 l = CommandLaunchTrackLayoutR66.of(routes(false), WIDTH);
        check(!l.empty() && l.reference == 1, "EVA-01's departures draw the network");
        check(l.scaleUp >= l.scale - 1e-6F && l.scaleUp <= l.scale * VERTICAL + 1e-4F, "heights drawn larger than lengths, within VERTICAL: " + l.scale + " " + l.scaleUp);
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
        check(l.cage[0] == l.network(1).x()[0], "the cage at the routes' foot");
        for (Label a : l.labels)
        {
            check(a.x() >= 2 && a.x() + a.width() <= W - 2 && a.y() >= BOX_Y0 - 2 && a.y() + a.size() <= BOX_Y1 + 2,
                    "a label inside the screen: " + a);
            for (Label b : l.labels)
                if (a != b)
                    check(a.x() >= b.x() + b.width() || b.x() >= a.x() + a.width() || a.y() >= b.y() + b.size() + .6F || b.y() >= a.y() + a.size() + .6F,
                            "labels clear of each other: " + a + " " + b);
        }
        check(l.labels.stream().map(Label::text).toList().equals(List.of(EXITS)), "the exits' names are the map's only labels: " + l.labels);
        check(!l.breaks.isEmpty(), "shortened runs carry break marks");
        // The owner's close-ups read "CAΩE": the name must stay clear of every Unit's point waiting in the cage.
        Label name = l.cageLabel;
        check(name != null && name.text().equals(CAGE) && name.y() + name.size() <= BOX_Y1 + 2 && name.x() >= 2, "the cage's name in the box: " + name);
        for (Line line : l.shifted)
        {
            if (line == null) continue;
            float px = line.x()[0], py = line.y()[0];
            float nx = Math.max(name.x(), Math.min(px, name.x() + name.width())), ny = Math.max(name.y(), Math.min(py, name.y() + name.size()));
            check(Math.hypot(px - nx, py - ny) > DOT, "the cage's name clear of a waiting point: " + px + ", " + py + " " + name);
        }
        check(l.bank(0, 0) == LaunchTrackR66.DEFAULT_BANK && l.bank(2, LaunchTrackR66.choice(3, true)) == 3, "a job's bank, else the surface launch");
    }

    private static void gaps()
    {
        CommandLaunchTrackLayoutR66 l = CommandLaunchTrackLayoutR66.of(routes(true), WIDTH);
        check(l.reference == 0, "a Unit missing a route gives the network to the next");
        check(l.bank(1, 0) == 1 && l.bank(1, LaunchTrackR66.choice(2, false)) == 1, "a missing route falls back to one the Unit has");
        CommandLaunchTrackLayoutR66 none = CommandLaunchTrackLayoutR66.of(null, WIDTH);
        check(none.empty() && none.network(1) == null && none.labels.isEmpty() && none.cageLabel == null && none.bank(0, 0) == 0, "no routes, no network");
    }

    /** The terminal's words: English, upper case, short. */
    private static void words()
    {
        for (Status status : Status.values())
        {
            String word = word(status);
            check(!word.isEmpty() && word.length() <= 8 && word.equals(word.toUpperCase(java.util.Locale.ROOT)) && word.chars().allMatch(c -> c >= 32 && c < 127),
                    "a status has a short English word: " + status + " " + word);
        }
        for (String text : new String[]{TITLE, NO_ROUTES, CAGE, HOLD, EXITS[0], EXITS[1], EXITS[2]})
            check(text.chars().allMatch(c -> c >= 32 && c < 127), "the face's words are English: " + text);
    }

    /** The owner's rows (2026-12-06), and the rest of what a row may say. */
    private static void rows()
    {
        int none = 0, toHakone = LaunchTrackR66.choice(3, false), toTokyo = LaunchTrackR66.choice(2, false), back = LaunchTrackR66.choice(1, true);
        check(row(0, new Unit(Status.GATES, 30, false, false, LaunchBoardR66.NO_FIGURE), none).text().equals("00  GATES"), "a Unit in its cage");
        check(row(1, new Unit(Status.TRANSFER, LaunchBoardR66.STEPS + 37, false, false, 58), none).text().equals("01  XFER  58%"), "a share");
        check(row(2, new Unit(Status.LAUNCHING, 2 * LaunchBoardR66.STEPS + 26, false, false, 41), toHakone).text().equals("02  LAUNCH  41%  \u2192 HAKONE"),
                "a launch to its exit: " + row(2, new Unit(Status.LAUNCHING, 2 * LaunchBoardR66.STEPS + 26, false, false, 41), toHakone).text());
        check(row(0, new Unit(Status.STANDBY, 0, false, false, LaunchBoardR66.NO_FIGURE), none).text().equals("00  STANDBY"), "standby, no job");
        check(row(1, new Unit(Status.LAUNCH_STANDBY, 2 * LaunchBoardR66.STEPS, false, true, LaunchBoardR66.NO_FIGURE), toTokyo).text()
                .equals("01  READY  HOLD  \u2192 TOKYO-3"), "held at the bank");
        check(row(2, new Unit(Status.LAUNCHING, 2 * LaunchBoardR66.STEPS + 5, false, false, LaunchBoardR66.COUNTDOWN + 2), toHakone).figure().equals("T-2"),
                "a countdown");
        check(row(0, new Unit(Status.DEPLOYED, LaunchBoardR66.PLACES, true, false, LaunchBoardR66.NO_FIGURE), toTokyo).text().equals("00  OUT  TOKYO-3"),
                "out on the surface: the exit alone");
        check(row(1, new Unit(Status.RECOVERING, LaunchBoardR66.STEPS + 10, false, false, 30), back).text().equals("01  RECOVER  30%  \u2190 GEOFRONT"),
                "on the way back: from the exit");
        check(row(2, new Unit(Status.NONE, 0, false, false, LaunchBoardR66.NO_FIGURE), toHakone).text().equals("02  N/A"), "no Unit, no exit");
        check(row(1, null, none).text().equals("01  --"), "no board yet");
    }

    public static void main(String[] args)
    {
        laidOut();
        gaps();
        words();
        rows();
        System.out.println("CommandLaunchTrackLayoutR66Test: " + checks + " checks passed");
    }
}
