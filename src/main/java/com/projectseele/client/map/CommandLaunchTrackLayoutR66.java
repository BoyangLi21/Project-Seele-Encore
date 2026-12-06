package com.projectseele.client.map;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchTrackR66;

/**
 * Where the command room's launch-track screen (CommandLaunchTrackClientR66) puts things, in its own units (W by H,
 * y down): the routes from the side (LaunchTrackR66.drawn) fitted into the map box, heights drawn up to VERTICAL times
 * the lengths' scale where the box has the room, each Unit's line set
 * off beside the others', the break marks on shortened runs, and the exits' names placed clear of the lines and of
 * each other. The grey network is one Unit's three departures (EVA-01's where it has all three); the coloured lines
 * are each Unit's own.
 * <p>
 * The face is a NERV terminal's (the owner, 2026-12-06: "上面文字少一点，而且都用英文"): its few words are English
 * whatever the game's language, the board's statuses as the en_us board has them (word), and a Unit's row is one line
 * (row): its number, its status, its figure, and where its job goes only while it has one.
 * <p>
 * Pure: CommandLaunchTrackLayoutR66Test holds it.
 */
public final class CommandLaunchTrackLayoutR66
{
    public static final int W = 108, H = 160;
    public static final float BOX_X0 = 5, BOX_Y0 = 17, BOX_X1 = 103, BOX_Y1 = 116;
    /** Each Unit's line beside the others, across its travel: 00 to the right of it, 02 to the left. */
    public static final float[] OFFSET = {-1.7F, 0, 1.7F};
    public static final float EXIT_SIZE = 5.0F, CAGE_SIZE = 4.4F, BANK_SIZE = 4.0F;
    /** A Unit's point: its dark ring's radius, in units. */
    public static final float DOT = 3.0F;
    public static final String TITLE = "EVA LAUNCH ROUTES", NO_ROUTES = "NO ROUTE DATA", CAGE = "CAGE", HOLD = "HOLD";
    /** The exits of banks 1, 2 and 3. */
    public static final String[] EXITS = {"GEOFRONT", "TOKYO-3", "HAKONE"};
    /** How far a label keeps from a line, in units; an exit's name over it clears a Unit's point at the exit. */
    private static final float CLEAR = .8F, OVER_NAME = 3.4F;
    /** Room kept round the network inside the box: at the sides, over it for the exits' names, under it for the cage's and banks' marks. */
    private static final float SIDE = 8, OVER = 10, UNDER = 11;
    /** How far heights may be drawn larger than lengths, so a wide network still fills the box upward. */
    public static final float VERTICAL = 2.5F;
    private static final int[] REFERENCES = {1, 0, 2};

    /** The width of a text at a size, in units (the screen's font). */
    public interface Width
    {
        float of(String text, float size);
    }

    /** A route on the screen: per point x, y (units) and the distance along the route; per edge whether it was shortened, its real length. */
    public record Line(float[] x, float[] y, float[] d, boolean[] shortened, float[] length)
    {
        public float[] at(double distance)
        {
            return LaunchTrackR66.at(x, y, d, distance);
        }

        public int size()
        {
            return x.length;
        }
    }

    /** A text: its top-left corner, its size and width. */
    public record Label(String text, float x, float y, float size, float width) {}

    /** A Unit's row: its number, its status, its figure (a share, a countdown or HOLD) and where its job goes; empty where none. */
    public record Row(String number, String status, String figure, String where)
    {
        /** As the row reads, two spaces between its parts. */
        public String text()
        {
            StringBuilder out = new StringBuilder(number);
            for (String part : new String[]{status, figure, where}) if (!part.isEmpty()) out.append("  ").append(part);
            return out.toString();
        }
    }

    public final LaunchTrackR66.Profile[] profiles;
    /** unit * BANKS + bank - 1: the route as it lies, and set off for its Unit. Null where the directory has none. */
    public final Line[] lines, shifted;
    /** The Unit whose departures draw the grey network, or -1 where no Unit has a route. */
    public final int reference;
    /** Units per drawn metre, along and up. */
    public final float scale, scaleUp, originX, originY;
    /** Break marks on the network's shortened runs: x0, y0, x1, y1. */
    public final List<float[]> breaks = new ArrayList<>();
    /** The network's exits: x, y per bank (null where missing). */
    public final float[][] exits = new float[LaunchTrackR66.BANKS][];
    /** The network's banks: x, y per bank (null where missing or not stopped). */
    public final float[][] banks = new float[LaunchTrackR66.BANKS][];
    /** The cage (the network's first point); null without a network. */
    public final float[] cage;
    /** The cage's name, under the Units' points where they wait in it; null without a network. */
    public final Label cageLabel;
    /** The exits' names. */
    public final List<Label> labels = new ArrayList<>();

    private CommandLaunchTrackLayoutR66(LaunchTrackR66.Routes routes, Width width)
    {
        int count = LaunchBoardR66.UNITS * LaunchTrackR66.BANKS;
        profiles = routes == null ? new LaunchTrackR66.Profile[count] : routes.profiles().clone();
        lines = new Line[count];
        shifted = new Line[count];
        LaunchTrackR66.Drawn[] drawn = new LaunchTrackR66.Drawn[count];
        float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++)
        {
            if (profiles[i] == null) continue;
            drawn[i] = LaunchTrackR66.drawn(profiles[i]);
            for (float u : drawn[i].u()) { u0 = Math.min(u0, u); u1 = Math.max(u1, u); }
            for (float v : drawn[i].v()) { v0 = Math.min(v0, v); v1 = Math.max(v1, v); }
        }
        int best = -1, most = 0;
        for (int unit : REFERENCES)
        {
            int has = 0;
            for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++) if (drawn[unit * LaunchTrackR66.BANKS + bank - 1] != null) has++;
            if (has > most) { best = unit; most = has; }
        }
        reference = best;
        if (best < 0)
        {
            scale = scaleUp = originX = originY = 0;
            cage = null;
            cageLabel = null;
            return;
        }
        float roomU = BOX_X1 - BOX_X0 - 2 * SIDE, roomV = BOX_Y1 - BOX_Y0 - OVER - UNDER;
        float du = Math.max(1, u1 - u0), dv = Math.max(1, v1 - v0);
        scale = Math.min(roomU / du, roomV / dv);
        scaleUp = Math.min(roomV / dv, scale * VERTICAL);
        // Centred in what the fit leaves.
        originX = BOX_X0 + SIDE + (roomU - du * scale) / 2 - u0 * scale;
        originY = BOX_Y1 - UNDER - (roomV - dv * scaleUp) / 2 + v0 * scaleUp;
        for (int i = 0; i < count; i++)
        {
            if (drawn[i] == null) continue;
            LaunchTrackR66.Drawn d = drawn[i];
            int n = d.u().length;
            float[] x = new float[n], y = new float[n];
            for (int j = 0; j < n; j++)
            {
                x[j] = originX + d.u()[j] * scale;
                y[j] = originY - d.v()[j] * scaleUp;
            }
            lines[i] = new Line(x, y, d.d(), d.shortened(), d.length());
            shifted[i] = offset(lines[i], OFFSET[i / LaunchTrackR66.BANKS]);
        }

        List<float[]> taken = new ArrayList<>();
        List<float[]> near = new ArrayList<>();
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            Line line = network(bank);
            if (line == null) continue;
            for (int j = 1; j < line.size(); j++)
            {
                float dx = line.x[j] - line.x[j - 1], dy = line.y[j] - line.y[j - 1];
                int steps = Math.max(1, (int) (Math.hypot(dx, dy) / .4F));
                for (int k = 0; k <= steps; k++) near.add(new float[]{line.x[j - 1] + dx * k / steps, line.y[j - 1] + dy * k / steps});
            }
        }

        cage = new float[]{network(firstBank()).x[0], network(firstBank()).y[0]};
        // Every Unit waits in the cage at its own line's foot: the name goes under the lowest of their points.
        float under = cage[1] + 3.6F;
        for (Line line : shifted) if (line != null) under = Math.max(under, line.y[0] + DOT + .6F);
        float cageWide = width.of(CAGE, CAGE_SIZE);
        cageLabel = new Label(CAGE, cage[0] - 1.2F - cageWide / 2, under, CAGE_SIZE, cageWide);
        taken.add(new float[]{cage[0] - 4, cage[1] - 5.5F, cage[0] + 6, under + CAGE_SIZE + .6F});
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            Line line = network(bank);
            if (line == null) continue;
            LaunchTrackR66.Profile p = profiles[reference * LaunchTrackR66.BANKS + bank - 1];
            exits[bank - 1] = new float[]{line.x[line.size() - 1], line.y[line.size() - 1]};
            taken.add(new float[]{exits[bank - 1][0] - 5.5F, exits[bank - 1][1] - 2, exits[bank - 1][0] + 5.5F, exits[bank - 1][1] + .5F});
            if (p.phased())
            {
                banks[bank - 1] = line.at(p.ready());
                float[] b = banks[bank - 1];
                taken.add(new float[]{b[0] - 2.5F, b[1] - 2.6F, b[0] + 2.5F, b[1] + 3.4F + BANK_SIZE + .6F});
            }
        }

        // The exits' names: above the exit, else to its left, else to its right.
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            float[] e = exits[bank - 1];
            if (e == null) continue;
            String name = EXITS[bank - 1];
            float wide = width.of(name, EXIT_SIZE);
            float centre = Math.max(2 + wide / 2, Math.min(W - 2 - wide / 2, e[0]));
            float[][] choices = {
                    {centre - wide / 2, e[1] - OVER_NAME - EXIT_SIZE, centre + wide / 2, e[1] - OVER_NAME},
                    {e[0] - 6 - wide, e[1] - 1 - EXIT_SIZE, e[0] - 6, e[1] - 1},
                    {e[0] + 6, e[1] - 1 - EXIT_SIZE, e[0] + 6 + wide, e[1] - 1}};
            int pick = 0;
            for (int c = 0; c < choices.length; c++)
                if (inside(choices[c]) && free(choices[c], taken, near)) { pick = c; break; }
            float[] box = choices[pick];
            taken.add(box);
            labels.add(new Label(name, box[0], box[1], EXIT_SIZE, wide));
        }

        // Break marks on every shortened run of the network.
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            Line line = network(bank);
            if (line == null) continue;
            for (int j = 1; j < line.size(); j++)
            {
                if (!line.shortened[j]) continue;
                float mx = (line.x[j - 1] + line.x[j]) / 2, my = (line.y[j - 1] + line.y[j]) / 2;
                float dx = line.x[j] - line.x[j - 1], dy = line.y[j] - line.y[j - 1], n = (float) Math.hypot(dx, dy);
                if (n < 1e-4F) continue;
                float tx = dx / n, ty = dy / n, nx = ty, ny = -tx;
                for (float s : new float[]{-.9F, .9F})
                {
                    float cx = mx + tx * s, cy = my + ty * s;
                    float ax = nx * 3.4F - tx * 1.2F, ay = ny * 3.4F - ty * 1.2F;
                    breaks.add(new float[]{cx + ax, cy + ay, cx - ax, cy - ay});
                }
            }
        }
    }

    /** The layout of these routes (null routes: no network, the screen says so). */
    public static CommandLaunchTrackLayoutR66 of(LaunchTrackR66.Routes routes, Width width)
    {
        return new CommandLaunchTrackLayoutR66(routes, width);
    }

    public boolean empty()
    {
        return reference < 0;
    }

    /** The network's route out of a bank (the reference Unit's), or null. */
    public Line network(int bank)
    {
        return reference < 0 || bank < 1 || bank > LaunchTrackR66.BANKS ? null : lines[reference * LaunchTrackR66.BANKS + bank - 1];
    }

    /** The bank a Unit's line is drawn to: its job's, else the surface launch, else any it has; 0 where it has none. */
    public int bank(int unit, int choice)
    {
        int wanted = LaunchTrackR66.bank(choice);
        if (wanted == 0) wanted = LaunchTrackR66.DEFAULT_BANK;
        if (lines[unit * LaunchTrackR66.BANKS + wanted - 1] != null) return wanted;
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++) if (lines[unit * LaunchTrackR66.BANKS + bank - 1] != null) return bank;
        return 0;
    }

    /** A status as the terminal says it: the en_us board's word, whatever the game's language. */
    public static String word(LaunchBoardR66.Status status)
    {
        return switch (status)
        {
            case NONE -> "N/A";
            case STANDBY -> "STANDBY";
            case PREPARING -> "PREP";
            case ENTRY -> "ENTRY";
            case DRAINING -> "DRAIN";
            case GATES -> "GATES";
            case RELEASE -> "RELEASE";
            case RESETTING -> "RESET";
            case TRANSFER -> "XFER";
            case LAUNCH_STANDBY -> "READY";
            case LAUNCHING -> "LAUNCH";
            case OUTLET -> "OUTLET";
            case DEPLOYED -> "OUT";
            case COMBAT -> "COMBAT";
            case AIRLIFT_WAIT -> "AIR WAIT";
            case AIRLIFT -> "AIRLIFT";
            case RECOVERING -> "RECOVER";
            case STOWING -> "STOW";
            case CANCELLED -> "ABORT";
            case FAULT -> "FAULT";
            case BERSERK -> "BERSERK";
            case NO_POWER -> "NO POWER";
        };
    }

    /**
     * A Unit's row (null: the board has not come). Its job's exit only while it has one: out on the surface the exit
     * alone, on the way back an arrow from it, else an arrow to it.
     */
    public static Row row(int variant, LaunchBoardR66.Unit unit, int choice)
    {
        String number = String.format(Locale.ROOT, "%02d", variant);
        if (unit == null) return new Row(number, "--", "", "");
        String figure = unit.held() ? HOLD : unit.countdown() ? "T-" + (unit.figure() - LaunchBoardR66.COUNTDOWN)
                : unit.percent() ? unit.figure() + "%" : "";
        int bank = LaunchTrackR66.bank(choice);
        String where = "";
        if (bank != 0 && unit.status() != LaunchBoardR66.Status.NONE)
            where = unit.surface() ? EXITS[bank - 1] : (LaunchTrackR66.recovery(choice) ? "← " : "→ ") + EXITS[bank - 1];
        return new Row(number, word(unit.status()), figure, where);
    }

    private int firstBank()
    {
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++) if (network(bank) != null) return bank;
        return 0;
    }

    private static boolean inside(float[] box)
    {
        return box[0] > 2 && box[2] < W - 2 && box[1] > BOX_Y0 - 2 && box[3] < BOX_Y1 + 2;
    }

    private static boolean free(float[] box, List<float[]> taken, List<float[]> near)
    {
        for (float[] t : taken) if (box[0] < t[2] && t[0] < box[2] && box[1] < t[3] && t[1] < box[3]) return false;
        for (float[] q : near)
            if (box[0] - CLEAR < q[0] && q[0] < box[2] + CLEAR && box[1] - CLEAR < q[1] && q[1] < box[3] + CLEAR) return false;
        return true;
    }

    /** A line set off across its travel (positive: to the left of it as it runs), the corners on their neighbours' mean. */
    static Line offset(Line line, float off)
    {
        int n = line.size();
        float[] x = new float[n], y = new float[n];
        for (int i = 0; i < n; i++)
        {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            float dx = line.x[b] - line.x[a], dy = line.y[b] - line.y[a], length = (float) Math.hypot(dx, dy);
            if (length < 1e-6F) length = 1;
            x[i] = line.x[i] + dy / length * off;
            y[i] = line.y[i] - dx / length * off;
        }
        return new Line(x, y, line.d, line.shortened, line.length);
    }
}
