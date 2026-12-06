package com.projectseele.client.map;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchTrackR66;

/**
 * Where the command room's launch-track screen (CommandLaunchTrackClientR66) puts things, in its own units (W by H,
 * a twentieth of a block, y down): the routes from the side (LaunchTrackR66.drawn) fitted into the map box at one
 * scale, each Unit's line set off beside the others', the break marks on shortened runs, and the labels placed clear
 * of the lines and of each other. The grey network is one Unit's three departures (EVA-01's where it has all three);
 * the coloured lines are each Unit's own.
 * <p>
 * Pure: CommandLaunchTrackLayoutR66Test holds it.
 */
public final class CommandLaunchTrackLayoutR66
{
    public static final int W = 108, H = 160;
    public static final float BOX_X0 = 5, BOX_Y0 = 21, BOX_X1 = 103, BOX_Y1 = 97;
    /** Each Unit's line beside the others, across its travel: 00 to the right of it, 02 to the left. */
    public static final float[] OFFSET = {-1.7F, 0, 1.7F};
    /** A shortened run at least this long (metres) carries its real length. */
    public static final float LABELLED = 150;
    public static final float LENGTH_SIZE = 3.8F, EXIT_SIZE = 4.6F, ALT_SIZE = 3.6F, STRETCH_SIZE = 4.4F, BANK_SIZE = 3.8F;
    /** How far a label keeps from a line, in units. */
    private static final float CLEAR = .8F;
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

    /** A text: its top-left corner, its size, whether it stands on a patch of the ground (over the lines). */
    public record Label(String text, float x, float y, float size, float width, boolean backed) {}

    public final LaunchTrackR66.Profile[] profiles;
    /** unit * BANKS + bank - 1: the route as it lies, and set off for its Unit. Null where the directory has none. */
    public final Line[] lines, shifted;
    /** The Unit whose departures draw the grey network, or -1 where no Unit has a route. */
    public final int reference;
    public final float scale, originX, originY;
    /** Break marks on the network's shortened runs: x0, y0, x1, y1. */
    public final List<float[]> breaks = new ArrayList<>();
    /** The network's exits: x, y per bank (null where missing). */
    public final float[][] exits = new float[LaunchTrackR66.BANKS][];
    /** The network's banks: x, y per bank (null where missing or not stopped). */
    public final float[][] banks = new float[LaunchTrackR66.BANKS][];
    /** The cage (the network's first point), and where the transfer's name goes; null without a network. */
    public final float[] cage, transfer;
    public final List<Label> labels = new ArrayList<>();

    private CommandLaunchTrackLayoutR66(LaunchTrackR66.Routes routes, String[] exitNames, Width width)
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
            scale = originX = originY = 0;
            cage = transfer = null;
            return;
        }
        // The fit leaves room round the network for the exits' names above it and the banks' marks below it.
        scale = Math.min((BOX_X1 - BOX_X0 - 16) / Math.max(1, u1 - u0), (BOX_Y1 - BOX_Y0 - 22) / Math.max(1, v1 - v0));
        originX = BOX_X0 + 8 - u0 * scale;
        originY = BOX_Y1 - 9 + v0 * scale;
        for (int i = 0; i < count; i++)
        {
            if (drawn[i] == null) continue;
            LaunchTrackR66.Drawn d = drawn[i];
            int n = d.u().length;
            float[] x = new float[n], y = new float[n];
            for (int j = 0; j < n; j++)
            {
                x[j] = originX + d.u()[j] * scale;
                y[j] = originY - d.v()[j] * scale;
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
        taken.add(new float[]{cage[0] - 4, cage[1] - 5.5F, cage[0] + 6, cage[1] + 8.5F});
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
        Line first = network(firstBank());
        LaunchTrackR66.Profile firstProfile = profiles[reference * LaunchTrackR66.BANKS + firstBank() - 1];
        float[] t = first.at((firstProfile.phased() ? firstProfile.ready() : firstProfile.total() * .2) * .45);
        transfer = new float[]{t[0] - 3, t[1] - 7.5F};
        taken.add(new float[]{transfer[0] - 6, transfer[1], transfer[0] + 6, transfer[1] + STRETCH_SIZE + .6F});

        // The exits' names and heights: above the exit, else to its left, else to its right.
        for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
        {
            float[] e = exits[bank - 1];
            if (e == null) continue;
            LaunchTrackR66.Profile p = profiles[reference * LaunchTrackR66.BANKS + bank - 1];
            String name = exitNames[bank - 1], height = String.format(Locale.ROOT, "y %+d", Math.round(p.y()[p.y().length - 1]));
            float wn = width.of(name, EXIT_SIZE), wh = width.of(height, ALT_SIZE), wide = Math.max(wn, wh);
            float centre = Math.max(2 + wide / 2, Math.min(W - 2 - wide / 2, e[0]));
            float[][] choices = {
                    {centre - wide / 2, e[1] - 7.6F - ALT_SIZE, centre + wide / 2, e[1] - 2.2F},
                    {e[0] - 6 - wide, e[1] - 1 - EXIT_SIZE, e[0] - 6, e[1] + 4.2F},
                    {e[0] + 6, e[1] - 1 - EXIT_SIZE, e[0] + 6 + wide, e[1] + 4.2F}};
            int pick = 0;
            for (int c = 0; c < choices.length; c++)
                if (inside(choices[c]) && free(choices[c], taken, near)) { pick = c; break; }
            float[] box = choices[pick];
            taken.add(box);
            if (pick == 0)
            {
                labels.add(new Label(name, centre - wn / 2, e[1] - 2.2F - EXIT_SIZE, EXIT_SIZE, wn, false));
                labels.add(new Label(height, centre - wh / 2, e[1] - 7.6F - ALT_SIZE, ALT_SIZE, wh, false));
            }
            else
            {
                float right = box[2];
                boolean left = pick == 1;
                labels.add(new Label(name, left ? right - wn : box[0], e[1] - 1 - EXIT_SIZE, EXIT_SIZE, wn, false));
                labels.add(new Label(height, left ? right - wh : box[0], e[1] + 4.2F - ALT_SIZE, ALT_SIZE, wh, false));
            }
        }

        // Break marks on every shortened run of the network, and the real length of the long ones beside them.
        Set<String> said = new HashSet<>();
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
                if (line.length[j] < LABELLED) continue;
                String text = Math.round(line.length[j]) + "m";
                if (!said.add(text)) continue;
                float w = width.of(text, LENGTH_SIZE);
                for (float oy : new float[]{-2.3F, -5.5F, 1.0F, -9.0F, 4.5F})
                {
                    boolean placed = false;
                    for (float ox : new float[]{3.0F, -3.0F, 5.5F, -5.5F})
                    {
                        float lx = mx + ox - (ox < 0 ? w : 0), ly = my + oy;
                        float[] box = {lx, ly, lx + w, ly + LENGTH_SIZE + .6F};
                        if (box[0] > 2 && box[2] < W - 2 && free(box, taken, near))
                        {
                            taken.add(box);
                            labels.add(new Label(text, lx, ly, LENGTH_SIZE, w, true));
                            placed = true;
                            break;
                        }
                    }
                    if (placed) break;
                }
            }
        }
    }

    /** The layout of these routes (null routes: no network, the screen says so), with the exits' names in its language. */
    public static CommandLaunchTrackLayoutR66 of(LaunchTrackR66.Routes routes, String[] exitNames, Width width)
    {
        if (exitNames.length != LaunchTrackR66.BANKS) throw new IllegalArgumentException("a name for each exit");
        return new CommandLaunchTrackLayoutR66(routes, exitNames, width);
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
