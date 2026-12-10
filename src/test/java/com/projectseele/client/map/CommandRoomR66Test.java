package com.projectseele.client.map;

import java.util.List;

/** Run with AllChecks: the two command rooms' frames (R66). The S20 room's screens stand where they stood; the reserve hall's fit its wall and corners. */
public final class CommandRoomR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(double a, double b)
    {
        return Math.abs(a - b) < 1e-6;
    }

    private static double[] span(CommandRoomR66.Panel panel, int axis)
    {
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        for (double[] c : panel.corners())
        {
            lo = Math.min(lo, c[axis]);
            hi = Math.max(hi, c[axis]);
        }
        return new double[] {lo, hi};
    }

    public static void main(String[] args)
    {
        // The S20 room: the numbers its screens had before the frame.
        CommandRoomR66 s20 = CommandRoomR66.S20;
        CommandRoomR66.Panel b = s20.broadcast;
        check(s20.headquarters && near(b.x(), CommandScreensR66.BROADCAST_X) && near(b.y(), CommandScreensR66.BROADCAST_Y)
                && near(b.z(), CommandScreensR66.BROADCAST_Z) && b.width() == CommandScreensR66.BROADCAST_WIDTH
                && b.height() == CommandScreensR66.BROADCAST_HEIGHT && b.yaw() == 180.0F && b.pitch() == CommandScreensR66.SLOPE_PITCH,
                "The S20 broadcast stands where it stood");
        double[] foot = b.corners()[0];
        check(near(foot[1], CommandScreensR66.SLOPE_FOOT_Y) && near(foot[2], CommandScreensR66.SLOPE_FOOT_Z),
                "The S20 broadcast's lower edge lies on the slope's foot (the frame turns as renderScreen does)");
        double[] lowerRight = b.corners()[1];
        check(lowerRight[0] < foot[0], "Turned half round, the S20 screen's right is toward -x, as the seats see it");
        check(s20.alerts.size() == 2, "Two alert panels in the S20 room");
        for (int i = 0; i < 2; i++)
        {
            CommandRoomR66.Panel a = s20.alerts.get(i);
            check(near(a.x(), CommandAlarmR66.PANEL_X[i]) && near(a.y(), CommandAlarmR66.PANEL_Y) && near(a.z(), CommandAlarmR66.PANEL_Z)
                    && a.width() == CommandAlarmR66.PANEL_WIDTH && a.height() == CommandAlarmR66.PANEL_HEIGHT
                    && a.yaw() == b.yaw() && a.pitch() == b.pitch(), "An S20 alert panel stands where it stood");
        }
        check(s20.frameGap == 0.06F && s20.frameWidth == 0.22F, "The S20 red frame keeps its gap and width");
        double[] along = {6.865D, -3.145D, -13.155D};
        for (int i = 0; i < 3; i++)
        {
            CommandRoomR66.Panel f = s20.feeds.get(i);
            check(near(f.x(), 28.0D) && near(f.y(), CommandScreensR66.slopeY(along[i])) && near(f.z(), CommandScreensR66.slopeZ(along[i]))
                    && f.width() == 15.0F && near(f.height(), 15.0D * 720 / 1280) && f.yaw() == 180.0F
                    && f.pitch() == CommandScreensR66.SLOPE_PITCH, "An S20 pilot feed stands where it stood");
        }
        CommandRoomR66.Panel t = s20.track;
        check(near(t.x(), 12.4D) && near(t.y(), -416.2D) && near(t.z(), 314.0D) && t.width() == 6.4F && t.height() == 9.5F
                && t.yaw() == 180.0F && t.pitch() == CommandScreensR66.SLOPE_PITCH, "The S20 route screen stands in the owner's red box (2026-12-07) and leans as the broadcast does");
        CommandRoomR66.Panel g = s20.magi;
        check(near(g.x(), 45.6D) && near(g.y(), t.y() - 1) && near(g.z(), t.z()) && g.width() == t.width() && g.height() == t.height()
                && g.yaw() == t.yaw() && g.pitch() == t.pitch(), "The S20 MAGI screen stands opposite the route screen, 2 further out and 1 lower, clear of the main one (owner, 2026-12-07)");
        check(Math.abs(g.width() / g.height() - MagiFaceR66.TALL_W / (double) MagiFaceR66.TALL_H) < 0.01, "The MAGI screen has its picture's proportions");
        check(s20.tactical == null && s20.bands == null, "The S20 room has its hologram and finds its glass bands in the world");
        check(s20.beacons.size() == CommandAlarmR66.beacons() && s20.beaconBaseY == CommandAlarmR66.BEACON_BASE_Y,
                "The S20 room keeps its four beacons");
        for (int i = 0; i < s20.beacons.size(); i++)
        {
            CommandRoomR66.Beacon beacon = s20.beacons.get(i);
            double[] at = CommandAlarmR66.beacon(i);
            double[] out = beacon.world(1, 0);
            check(near(beacon.x(), at[0]) && near(beacon.z(), at[1]) && near(out[0], at[2]) && Math.abs(out[1]) < 1e-9,
                    "An S20 beacon stands where it stood and its frame looks out of its wall");
        }

        // The reserve hall.
        CommandRoomR66 hall = CommandRoomR66.RESERVE;
        b = hall.broadcast;
        double[] face = b.facing();
        check(!hall.headquarters && b.width() == 10.7F && near(b.height() / b.width(), 9.0D / 16.0D) && b.pitch() == 0.0F,
                "The hall's broadcast is 16:9, 10.7 wide, upright");
        check(near(face[0], -1) && Math.abs(face[1]) < 1e-9 && Math.abs(face[2]) < 1e-9, "It faces the seats, west");
        check(b.corners()[1][2] > b.corners()[0][2], "Its right, as the seats see it, is south (+z)");
        List<CommandRoomR66.Panel> wall = new java.util.ArrayList<>(hall.alerts);
        wall.add(b);
        wall.addAll(hall.feeds);
        wall.add(hall.magi);
        for (CommandRoomR66.Panel p : wall)
        {
            double[] x = span(p, 0), y = span(p, 1), z = span(p, 2);
            check(x[0] > CommandRoomR66.RESERVE_WALL_X - 0.1 && x[1] < CommandRoomR66.RESERVE_WALL_X,
                    "A wall screen stands just off the black wall");
            check(z[0] >= CommandRoomR66.RESERVE_WALL_NORTH + 0.25 && z[1] <= CommandRoomR66.RESERVE_WALL_SOUTH - 0.25,
                    "A wall screen keeps a quarter block inside the black wall's ends");
            check(y[0] >= CommandRoomR66.RESERVE_FLOOR && y[1] <= CommandRoomR66.RESERVE_CEILING - 0.3,
                    "A wall screen stays under the ceiling");
        }
        double[] by = span(b, 1), bz = span(b, 2);
        check(near((bz[0] + bz[1]) / 2, (CommandRoomR66.RESERVE_WALL_NORTH + CommandRoomR66.RESERVE_WALL_SOUTH) / 2),
                "The broadcast is centred on the black wall");
        for (CommandRoomR66.Panel a : hall.alerts)
        {
            double[] ay = span(a, 1), az = span(a, 2);
            check(Math.abs(a.width() / a.height() - 216.0 / 810.0) < 1e-4, "A hall alert panel has its picture's proportions");
            check(near(ay[0], by[0]) && near(ay[1], by[1]), "A hall alert panel is as tall as the broadcast, side by side");
            double gap = Math.max(az[0] - bz[1], bz[0] - az[1]);
            check(gap > hall.frameGap + hall.frameWidth + 0.1, "The broadcast's red frame keeps clear of the alert panels: " + gap);
        }
        for (int i = 0; i + 1 < hall.feeds.size(); i++)
            check(span(hall.feeds.get(i + 1), 2)[0] - span(hall.feeds.get(i), 2)[1] > 0.3, "The pilot feeds stand apart");
        double[] mz = span(hall.magi, 2);
        check(span(hall.alerts.get(0), 2)[0] - mz[1] > 0.1 && span(hall.feeds.get(0), 2)[0] - mz[1] > 0.1,
                "The hall's MAGI screen keeps clear of the alert panels and the feeds");
        check(Math.abs(hall.magi.width() / hall.magi.height() - MagiFaceR66.TALL_W / (double) MagiFaceR66.TALL_H) < 0.01
                && Math.abs(b.width() / b.height() - MagiFaceR66.WIDE_W / (double) MagiFaceR66.WIDE_H) < 0.01, "Both MAGI pictures keep their proportions in the hall");
        CommandRoomR66.Panel track = hall.track, map = hall.tactical;
        check(track.width() == 4.4F && track.height() == 6.5F && map.width() == 4.4F && map.height() == 6.5F,
                "The corner screens are 4.4 x 6.5");
        check(Math.abs(track.width() / track.height() - s20.track.width() / s20.track.height()) < 0.005,
                "The hall's route screen has the S20 one's shape, so its face is the same picture");
        check(track.z() > CommandRoomR66.RESERVE_AXIS_Z && map.z() < CommandRoomR66.RESERVE_AXIS_Z,
                "The route screen stands right of the seats, the tactical map left");
        check(near(track.x(), map.x()) && near(track.z() - CommandRoomR66.RESERVE_AXIS_Z, CommandRoomR66.RESERVE_AXIS_Z - map.z())
                && near(track.y(), map.y()), "The two corner screens mirror each other about the seats' axis");
        double mirrored = Math.floorMod(Math.round((180.0 - map.yaw()) * 1000), 360000) / 1000.0;
        check(Math.abs(mirrored - Math.floorMod(Math.round(track.yaw() * 1000), 360000) / 1000.0) < 0.01, "and are turned as mirror images");
        for (CommandRoomR66.Panel corner : List.of(track, map))
        {
            double[] look = corner.facing();
            double dx = CommandRoomR66.RESERVE_EYE[0] - corner.x(), dz = CommandRoomR66.RESERVE_EYE[2] - corner.z();
            double n = Math.hypot(dx, dz);
            check((look[0] * dx + look[2] * dz) / n > 0.9999 && corner.pitch() == 0.0F, "A corner screen stands upright, turned to the middle seat");
            double[] y = span(corner, 1);
            check(near(y[0], -459.9D) && y[1] <= CommandRoomR66.RESERVE_CEILING - 0.3, "A corner screen stands on y -459.9, under the ceiling");
            double[] z = span(corner, 2);
            check(z[1] < CommandRoomR66.RESERVE_WALL_NORTH || z[0] > CommandRoomR66.RESERVE_WALL_SOUTH,
                    "A corner screen stands in an open corner, beside the black wall");
        }
        check(hall.bands.size() == 6, "Three band runs along each side wall");
        for (CommandRoomR66.Band band : hall.bands)
            check(band.alongX() && (band.face() == 376.0D && band.normal() == 1 || band.face() == 415.0D && band.normal() == -1)
                    && band.bottom() >= -461.0D && band.top() <= -455.0D && band.to() > band.from(), "A hall band lies on a side wall's black");
        check(hall.beacons.size() == 4, "Two beacons on each side wall");
        for (CommandRoomR66.Beacon beacon : hall.beacons)
        {
            double[] out = beacon.world(1, 0);
            boolean north = beacon.z() < CommandRoomR66.RESERVE_AXIS_Z;
            check(Math.abs(out[0]) < 1e-9 && near(out[1], north ? 1 : -1), "A hall beacon's frame looks out of its wall into the room");
            check(near(beacon.z(), north ? 376.0D + CommandAlarmR66.BEACON_REACH : 415.0D - CommandAlarmR66.BEACON_REACH),
                    "A hall beacon's dome stands its reach off the wall");
        }
        check(hall.beaconBaseY + CommandAlarmR66.DOME_HEIGHT + 0.07D <= CommandRoomR66.RESERVE_CEILING - 0.3,
                "The hall beacons' domes stay under the ceiling");

        // The tactical map's caption on the corner screen's narrow raster.
        check(BattleMapViewR66.columns(512) == 40, "The main map's lines keep 40 characters");
        int columns = BattleMapViewR66.columns(426);
        check(16 + 6 * 2 * columns - 2 <= 426 - 16, "A narrow raster's lines end inside its margin");
        System.out.println("CommandRoomR66Test: " + checks + " checks passed");
    }
}
