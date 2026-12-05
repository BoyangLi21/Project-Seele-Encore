package com.projectseele.client.map;

/** Run with AllChecks: where the command room's alert panels and beacons stand, and how the alert moves (R66). */
public final class CommandAlarmR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        double up = Math.cos(Math.toRadians(-CommandScreensR66.SLOPE_PITCH));
        double screenWest = CommandScreensR66.BROADCAST_X - CommandScreensR66.BROADCAST_WIDTH / 2;
        double screenEast = CommandScreensR66.BROADCAST_X + CommandScreensR66.BROADCAST_WIDTH / 2;
        double screenBottom = CommandScreensR66.BROADCAST_Y - CommandScreensR66.BROADCAST_HEIGHT / 2 * up;
        for (double x : CommandAlarmR66.PANEL_X)
        {
            double west = x - CommandAlarmR66.PANEL_WIDTH / 2, east = x + CommandAlarmR66.PANEL_WIDTH / 2;
            check(west >= CommandAlarmR66.HALL_WEST + 0.5 && east <= CommandAlarmR66.HALL_EAST - 0.5,
                    "An alert panel keeps half a block from the hall walls");
            check(east <= screenWest - 0.5 || west >= screenEast + 0.5, "An alert panel keeps clear of the main screen");
            double bottom = CommandAlarmR66.PANEL_Y - CommandAlarmR66.PANEL_HEIGHT / 2 * up;
            check(Math.abs(bottom - screenBottom) < 0.01, "The panels' lower edge is the main screen's");
        }
        check(Math.abs(CommandAlarmR66.PANEL_WIDTH / CommandAlarmR66.PANEL_HEIGHT - 216.0 / 810.0) < 1e-4,
                "A panel has the proportions of its picture");

        int lit = 0;
        float lowest = 1, highest = 0;
        for (long ms = 0; ms < CommandAlarmR66.BLINK_MS; ms++)
        {
            float b = CommandAlarmR66.blink(ms);
            lowest = Math.min(lowest, b);
            highest = Math.max(highest, b);
            if (b > 0.5F) lit++;
        }
        check(lowest == 0 && highest == 1, "The flash goes fully up and fully down");
        check(Math.abs(lit / (double) CommandAlarmR66.BLINK_MS - CommandAlarmR66.BLINK_LIT) < 0.05,
                "The flash is lit for its share of the cycle");
        check(CommandAlarmR66.blink(-1) == CommandAlarmR66.blink(CommandAlarmR66.BLINK_MS - 1), "The flash repeats");
        float low = CommandAlarmR66.BAND_COVER_LOW;
        check(CommandAlarmR66.shade(low, 0) == low && Math.abs(CommandAlarmR66.shade(low, 1) - 1) < 1e-6,
                "A flashing layer runs from its low shade to full");
        check(low <= 0.35F && CommandAlarmR66.BAND_LOW <= 0.1F,
                "Between flashes the band's filter falls to a third or less and its glow nearly out");

        float level = 0;
        for (int frame = 0; frame < 60 && level < 1; frame++) level = CommandAlarmR66.ease(level, true, 1 / 60F);
        check(level == 1, "The alert comes up within a second");
        float half = CommandAlarmR66.ease(1, false, CommandAlarmR66.FALL_SECONDS / 2);
        check(half > 0.4F && half < 0.6F && CommandAlarmR66.ease(half, false, CommandAlarmR66.FALL_SECONDS) == 0,
                "The alert goes out more slowly than it came");

        check(CommandAlarmR66.beacons() == 4, "Two beacons on each side wall");
        for (int i = 0; i < CommandAlarmR66.beacons(); i++)
        {
            double[] at = CommandAlarmR66.beacon(i);
            double wall = at[2] > 0 ? CommandAlarmR66.HALL_WEST : CommandAlarmR66.HALL_EAST;
            check(Math.abs(at[0] - wall - at[2] * CommandAlarmR66.BEACON_REACH) < 1e-9, "A beacon hangs off its wall");
            check(at[1] - CommandAlarmR66.BEAM_LENGTH > CommandAlarmR66.HALL_NORTH
                    && at[1] + CommandAlarmR66.BEAM_LENGTH < CommandAlarmR66.HALL_SOUTH,
                    "A beam along the wall ends before the end walls");
            // Where the panels' plane crosses the beams' height, and how near that comes to the beacon.
            double along = (CommandAlarmR66.BEACON_BASE_Y + CommandAlarmR66.DOME_HEIGHT * 0.55 - CommandAlarmR66.PANEL_Y) / up;
            double panelZ = CommandAlarmR66.PANEL_Z + along * Math.sin(Math.toRadians(-CommandScreensR66.SLOPE_PITCH));
            for (double x : CommandAlarmR66.PANEL_X)
            {
                double dx = Math.max(0, Math.max(x - CommandAlarmR66.PANEL_WIDTH / 2 - at[0], at[0] - x - CommandAlarmR66.PANEL_WIDTH / 2));
                check(Math.abs(along) > CommandAlarmR66.PANEL_HEIGHT / 2
                        || Math.hypot(dx, panelZ - at[1]) > CommandAlarmR66.BEAM_LENGTH + CommandAlarmR66.BEAM_END,
                        "No beam sweeps through an alert panel");
            }
        }
        check(CommandAlarmR66.beamShown(-1, 1) == 0 && CommandAlarmR66.beamShown(1, 1) == 1
                && CommandAlarmR66.beamShown(1, -1) == 0, "A beam pointing into its own wall is not shown");
        check(Math.abs(CommandAlarmR66.domeFace(0.3, 0.3) - 1) < 1e-6 && Math.abs(CommandAlarmR66.domeFace(0, Math.PI / 2) - 0.3) < 1e-6
                && Math.abs(CommandAlarmR66.domeFace(Math.PI, 0) - 1) < 1e-6, "The dome is brightest where either beam leaves it");
        check(CommandAlarmR66.flare(1) == 1 && CommandAlarmR66.flare(-1) < 0.2F && CommandAlarmR66.flare(0.5) < 0.2F,
                "The flare flashes only as a beam passes the viewer");
        double a0 = CommandAlarmR66.beaconAngle(0, 0), a1 = CommandAlarmR66.beaconAngle(CommandAlarmR66.BEACON_TURN_MS / 4, 0);
        check(Math.abs(a1 - a0 - Math.PI / 2) < 1e-6, "A beacon turns a quarter in a quarter of its period");
        System.out.println("CommandAlarmR66Test: " + checks + " checks passed.");
    }
}
