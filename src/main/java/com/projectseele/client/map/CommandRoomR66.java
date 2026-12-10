package com.projectseele.client.map;

import java.util.List;

/**
 * Where this round's command-room screens stand, one frame per room (R66): the S20 room under the pyramid and the
 * reserve hall in the white building east of it (ReserveCommandHall). One drawing path takes either frame: the
 * broadcast or the pilot feeds (EvaCommandFeedClient), the Angel alert's panels, red frame, light bands and beacons
 * (CommandAlarmClientR66) and the launch-route screen (CommandLaunchTrackClientR66). The broadcast is one texture,
 * drawn by one pass whichever room shows it; the two rooms are some 220 blocks apart and never in one view.
 *
 * <p>The S20 room's numbers are the ones its screens had before the frame (CommandScreensR66, CommandAlarmR66), in its
 * frame before the headquarters offset. The reserve hall's follow the owner's choice of 2026-12-06 ("照草案摆",
 * "左前角竖屏代替"), in world coordinates, measured in the save: 15 seats at x 229/235/241 by z 382..410, y -462,
 * facing east; in front of them a black wall, face x 247, z 384 to 407, y -462 to -453 (the ceiling); open front
 * corners either side of it; side walls with faces z 376 and 415, black from y -461 to -455 between quartz pillars
 * at x 232, 240 and 248. The room is only 9 high and its wall is flat, so the broadcast stands upright at 10.7 wide;
 * there is no floor for a hologram, so the MAGI tactical map stands in the left front corner as a flat screen that
 * mirrors the route screen in the right one, both turned to the middle seat.</p>
 */
public final class CommandRoomR66
{
    /**
     * A flat screen: its centre, its size, and its turn as the room's screens take it: about up by {@code yaw}, then
     * about its own width by {@code pitch} (degrees, PoseStack order). Its face looks along local +z.
     */
    public record Panel(double x, double y, double z, float width, float height, float yaw, float pitch)
    {
        /** World offset from the centre of the point {@code along} its width (+ to the viewer's right) and {@code up}. */
        public double[] at(double along, double up)
        {
            double yaw = Math.toRadians(this.yaw), pitch = Math.toRadians(this.pitch);
            double sinYaw = Math.sin(yaw), cosYaw = Math.cos(yaw), sinPitch = Math.sin(pitch);
            return new double[] {along * cosYaw + up * sinPitch * sinYaw, up * Math.cos(pitch),
                    -along * sinYaw + up * sinPitch * cosYaw};
        }

        /** The way the face looks, a unit vector. */
        public double[] facing()
        {
            double yaw = Math.toRadians(this.yaw), pitch = Math.toRadians(this.pitch);
            return new double[] {Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
        }

        /** The four corners in world coordinates (before any frame offset): lower left, lower right, upper right, upper left. */
        public double[][] corners()
        {
            double[][] out = new double[4][];
            double hw = width / 2.0D, hh = height / 2.0D;
            double[][] local = {{-hw, -hh}, {hw, -hh}, {hw, hh}, {-hw, hh}};
            for (int i = 0; i < 4; i++)
            {
                double[] d = at(local[i][0], local[i][1]);
                out[i] = new double[] {x + d[0], y + d[1], z + d[2]};
            }
            return out;
        }

        /** The same screen moved {@code along} its width, at another size. */
        public Panel beside(double along, float width, float height)
        {
            double[] d = at(along, 0.0D);
            return new Panel(x + d[0], y + d[1], z + d[2], width, height, yaw, pitch);
        }
    }

    /**
     * A light band on a side wall: the wall's face ({@code alongX}: a face of constant z, the band running along x;
     * else of constant x, running along z), the way the face looks into the room (+1 or -1), the run, and its height.
     */
    public record Band(boolean alongX, double face, int normal, double from, double to, double bottom, double top) {}

    /** A rotating beacon: its dome's axis, and the turn of its frame (local x out of its wall, y up, z along it). */
    public record Beacon(double x, double z, float yaw)
    {
        /** World direction of a local horizontal direction (dx out of the wall, dz along it). */
        public double[] world(double dx, double dz)
        {
            double yaw = Math.toRadians(this.yaw);
            return new double[] {dx * Math.cos(yaw) + dz * Math.sin(yaw), -dx * Math.sin(yaw) + dz * Math.cos(yaw)};
        }
    }

    private static final float FEED_ASPECT = 9.0F / 16.0F;
    private static final float PANEL_ASPECT = 216.0F / 810.0F;

    public final String name;
    /** Positions are in the S20 frame and take the headquarters offset (FacilityFrameClientR52); else world coordinates. */
    public final boolean headquarters;
    public final Panel broadcast;
    public final List<Panel> alerts;
    /** The red frame round the broadcast under an alert: its gap from the screen's edge and its width. */
    public final float frameGap, frameWidth;
    /** The pilot feeds with the battle screens off, one per Unit. */
    public final List<Panel> feeds;
    public final Panel track;
    /** The MAGI screen (MagiScreenR66); its main-screen version takes the broadcast's place. */
    public final Panel magi;
    /** The flat MAGI tactical map where there is no hologram (null where there is one). */
    public final Panel tactical;
    /** Light bands drawn on the walls; null where the room's own glass bands are found in the world (CommandAlarmR66). */
    public final List<Band> bands;
    public final List<Beacon> beacons;
    /** The beacons' bracket top. */
    public final double beaconBaseY;

    private CommandRoomR66(String name, boolean headquarters, Panel broadcast, List<Panel> alerts, float frameGap,
                           float frameWidth, List<Panel> feeds, Panel track, Panel magi, Panel tactical, List<Band> bands,
                           List<Beacon> beacons, double beaconBaseY)
    {
        this.name = name;
        this.headquarters = headquarters;
        this.broadcast = broadcast;
        this.alerts = alerts;
        this.frameGap = frameGap;
        this.frameWidth = frameWidth;
        this.feeds = feeds;
        this.track = track;
        this.magi = magi;
        this.tactical = tactical;
        this.bands = bands;
        this.beacons = beacons;
        this.beaconBaseY = beaconBaseY;
    }

    private static CommandRoomR66 s20()
    {
        float yaw = 180.0F, pitch = CommandScreensR66.SLOPE_PITCH;
        Panel broadcast = new Panel(CommandScreensR66.BROADCAST_X, CommandScreensR66.BROADCAST_Y, CommandScreensR66.BROADCAST_Z,
                CommandScreensR66.BROADCAST_WIDTH, CommandScreensR66.BROADCAST_HEIGHT, yaw, pitch);
        // Yaw 180 turns the screen's width toward -x: an alert at x lies -(x - centre) along it.
        List<Panel> alerts = List.of(
                broadcast.beside(CommandScreensR66.BROADCAST_X - CommandAlarmR66.PANEL_X[0], CommandAlarmR66.PANEL_WIDTH, CommandAlarmR66.PANEL_HEIGHT),
                broadcast.beside(CommandScreensR66.BROADCAST_X - CommandAlarmR66.PANEL_X[1], CommandAlarmR66.PANEL_WIDTH, CommandAlarmR66.PANEL_HEIGHT));
        // The pilot feeds lie on the same slope, 10 blocks apart up it.
        double[] along = {6.865D, -3.145D, -13.155D};
        Panel[] feeds = new Panel[3];
        for (int i = 0; i < 3; i++)
            feeds[i] = new Panel(28.0D, CommandScreensR66.slopeY(along[i]), CommandScreensR66.slopeZ(along[i]), 15.0F, 15.0F * FEED_ASPECT, yaw, pitch);
        // Where the owner drew it on his screenshot from (28, -502, 290) on 2026-12-07: between the main screen's right
        // edge and its old place (x 10.8, upright at z 308), under the right alert panel, leaning as the broadcast does.
        Panel track = new Panel(12.4D, -416.2D, 314.0D, 6.4F, 9.5F, yaw, pitch);
        // The MAGI screen faces it from the other side, 2 blocks further out and 1 lower: from the bridge, the commander's
        // desk and the walks at their height it covers nothing of the main screen (owner, 2026-12-07).
        Panel magi = new Panel(2 * CommandScreensR66.BROADCAST_X - track.x() + 2, track.y() - 1, track.z(), track.width(), track.height(), yaw, pitch);
        Beacon[] beacons = new Beacon[CommandAlarmR66.beacons()];
        for (int i = 0; i < beacons.length; i++)
        {
            double[] at = CommandAlarmR66.beacon(i);
            beacons[i] = new Beacon(at[0], at[1], at[2] > 0 ? 0.0F : 180.0F);
        }
        return new CommandRoomR66("s20", true, broadcast, alerts, 0.06F, 0.22F, List.of(feeds), track, magi, null, null,
                List.of(beacons), CommandAlarmR66.BEACON_BASE_Y);
    }

    /*
     * Reserve hall, world coordinates. The front wall's face is x 247; screens stand 0.05 off it. The broadcast is
     * centred on the wall (z 395.5) with its top 0.4 under the ceiling, so its lower edge (y -459.42) clears the
     * consoles from the seats; the alert panels keep their picture's proportions at the broadcast's height. With the
     * battle screens off three pilot feeds stand in a row across the wall's top. The corner screens stand in the open
     * corners beside the wall, 4.4 x 6.5 (the S20 route screen's shape), each turned to the middle seat's eye and
     * mirrored about the seats' axis (z 396.5).
     */
    public static final double RESERVE_WALL_X = 247.0D, RESERVE_WALL_NORTH = 384.0D, RESERVE_WALL_SOUTH = 407.0D,
            RESERVE_FLOOR = -462.0D, RESERVE_CEILING = -453.0D, RESERVE_AXIS_Z = 396.5D;
    /** The middle seat's eye: seated on the chair at (235, -462, 396), whose rider stands 0.1 under the block. */
    public static final double[] RESERVE_EYE = {235.5D, -462.1D + 1.62D, 396.5D};
    private static final double RESERVE_SCREEN_X = RESERVE_WALL_X - 0.05D;
    // After every constant the two frames are built from (static fields are set in the order they are written).
    public static final CommandRoomR66 S20 = s20();
    public static final CommandRoomR66 RESERVE = reserve();

    private static CommandRoomR66 reserve()
    {
        float yaw = -90.0F;
        float width = 10.7F, height = width * FEED_ASPECT;
        double top = RESERVE_CEILING - 0.4D, centreZ = (RESERVE_WALL_NORTH + RESERVE_WALL_SOUTH) / 2.0D;
        Panel broadcast = new Panel(RESERVE_SCREEN_X, top - height / 2.0D, centreZ, width, height, yaw, 0.0F);
        float panelWidth = height * PANEL_ASPECT, gap = 0.35F;
        double side = width / 2.0D + gap + panelWidth / 2.0D;
        List<Panel> alerts = List.of(broadcast.beside(-side, panelWidth, height), broadcast.beside(side, panelWidth, height));
        // The MAGI screen hangs on the wall's free north end, left of the alert panels, its top level with the broadcast's.
        Panel magi = new Panel(RESERVE_SCREEN_X, top - 2.8D, RESERVE_WALL_NORTH + .25D + 1.89D, 3.78F, 5.6F, yaw, 0.0F);
        // The feeds share what is left of the wall with the same margin at its south end (6.8 wide until the MAGI screen).
        float feedWidth = 5.9F, feedHeight = feedWidth * FEED_ASPECT;
        double feedsFrom = RESERVE_WALL_NORTH + .25D + 3.78D + .12D, feedsTo = RESERVE_WALL_SOUTH - .25D;
        Panel[] feeds = new Panel[3];
        for (int i = 0; i < 3; i++)
            feeds[i] = new Panel(RESERVE_SCREEN_X, top - feedHeight / 2.0D, (feedsFrom + feedsTo) / 2.0D + (i - 1) * (feedsTo - feedsFrom - feedWidth) / 2.0D, feedWidth, feedHeight, yaw, 0.0F);
        Panel track = corner(246.0D, RESERVE_AXIS_Z + 14.3D);
        Panel tactical = corner(246.0D, RESERVE_AXIS_Z - 14.3D);
        // Bands along the top of the side walls' black between the pillars; beacons over the two front runs.
        double[][] runs = {{228, 232}, {233, 240}, {241, 248}};
        Band[] bands = new Band[runs.length * 2];
        for (int i = 0; i < runs.length; i++)
        {
            bands[i] = new Band(true, 376.0D, 1, runs[i][0], runs[i][1], -456.0D, -455.0D);
            bands[runs.length + i] = new Band(true, 415.0D, -1, runs[i][0], runs[i][1], -456.0D, -455.0D);
        }
        double reach = CommandAlarmR66.BEACON_REACH;
        List<Beacon> beacons = List.of(new Beacon(236.5D, 376.0D + reach, -90.0F), new Beacon(244.5D, 376.0D + reach, -90.0F),
                new Beacon(236.5D, 415.0D - reach, 90.0F), new Beacon(244.5D, 415.0D - reach, 90.0F));
        return new CommandRoomR66("reserve", false, broadcast, alerts, 0.04F, 0.10F, List.of(feeds), track, magi, tactical,
                List.of(bands), beacons, -454.3D);
    }

    /** Whether a point is in this room: the S20 hall from its floor to its ceiling (frame coordinates), or the reserve hall. */
    public boolean contains(double x, double y, double z)
    {
        return headquarters ? x >= CommandAlarmR66.HALL_WEST && x <= CommandAlarmR66.HALL_EAST && y >= -440.0D && y <= -385.0D
                && z >= CommandAlarmR66.HALL_NORTH && z <= CommandAlarmR66.HALL_SOUTH
                : x >= 222.0D && x <= 258.0D && y >= RESERVE_FLOOR - 1 && y <= RESERVE_CEILING + 1 && z >= 374.0D && z <= 417.0D;
    }

    /** A 4.4 x 6.5 corner screen standing on y -459.9 with its centre at (x, z), turned to the middle seat. */
    private static Panel corner(double x, double z)
    {
        float yaw = (float) Math.toDegrees(Math.atan2(RESERVE_EYE[0] - x, RESERVE_EYE[2] - z));
        return new Panel(x, -459.9D + 3.25D, z, 4.4F, 6.5F, yaw, 0.0F);
    }
}
