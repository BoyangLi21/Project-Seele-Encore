package com.projectseele.client.map;

import java.util.List;

import com.projectseele.world.BattleBroadcastR66;
import com.projectseele.world.BattleBroadcastR66.Contact;

/** Run with AllChecks: the command room's wireframe battle map and what each screen shows (R66). */
public final class BattleMapViewR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static final BattleMapViewR66.Terrain HILLS = new BattleMapViewR66.Terrain()
    {
        @Override
        public double height(double x, double z)
        {
            return 80 + 40 * Math.sin(x / 150.0) * Math.cos(z / 170.0);
        }

        @Override
        public boolean water(double x, double z)
        {
            return x < -600;
        }
    };

    private static final BattleMapViewR66.Terrain UNKNOWN = new BattleMapViewR66.Terrain()
    {
        @Override
        public double height(double x, double z)
        {
            return Double.NaN;
        }

        @Override
        public boolean water(double x, double z)
        {
            return false;
        }
    };

    private static Contact angel(double x, double z)
    {
        return new Contact(BattleBroadcastR66.KIND_ANGEL, 0, x, 80, z, 60F, 0.72F, BattleBroadcastR66.PRIMARY,
                "SACHIEL", "HP 72%  AT FIELD");
    }

    private static Contact unit(int variant, double x, double y, double z)
    {
        return new Contact(BattleBroadcastR66.KIND_UNIT, variant, x, y, z, 48F, 0.9F, 0, "EVA-0" + variant,
                "DEPLOYED  HP 90%");
    }

    /** Pixels of a colour family within a box (red-dominant for the Angel). */
    private static int count(MonitorRasterR66 r, int x0, int y0, int x1, int y1, java.util.function.IntPredicate test)
    {
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(r.height, y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(r.width, x1); x++)
                if (test.test(r.get(x, y))) n++;
        return n;
    }

    public static void main(String[] args)
    {
        // Frame: Tokyo-3 with no Angel; the Angel and its Units otherwise; a far contact is listed, not framed.
        BattleMapViewR66.Frame idle = BattleMapViewR66.frame(List.of());
        check(idle.x() == BattleMapViewR66.DEFAULT_X && idle.z() == BattleMapViewR66.DEFAULT_Z && !idle.underground(),
                "No Angel frames Tokyo-3");
        Contact sachiel = angel(-1268, -1435);
        Contact unit01 = unit(1, -1100, 80, -1300);
        BattleMapViewR66.Frame battle = BattleMapViewR66.frame(List.of(sachiel, unit01, unit(0, 30, -450, 300)));
        check(Math.abs(battle.x() - (-1184)) < 1e-6 && Math.abs(battle.z() - (-1367.5)) < 1e-6,
                "The frame centres between the Angel and the Unit: " + battle.x() + "," + battle.z());
        check(battle.radius() >= 84 + 140 && battle.radius() >= BattleMapViewR66.MIN_RADIUS, "Both fit inside the frame");
        check(!battle.underground(), "A surface battle is a surface map; the hangar Unit is listed below");
        BattleMapViewR66.Frame cavern = BattleMapViewR66.frame(List.of(new Contact(BattleBroadcastR66.KIND_ANGEL, 0,
                30, -460, 300, 60F, 1F, 0, "ZERUEL", "")));
        check(cavern.underground() && cavern.floor() == -460, "An Angel in the GeoFront frames the cavern floor");
        BattleMapViewR66.Frame half = BattleMapViewR66.ease(idle, battle, 0.5D);
        check(half.x() < idle.x() && half.x() > battle.x(), "The frame eases toward the battle");
        check(BattleMapViewR66.ease(idle, battle, 1.0D).equals(battle), "A full step arrives");
        check(BattleMapViewR66.ease(battle, cavern, 0.1D) == cavern, "A change of level cuts");

        // Oblique: north is up the screen, east is right, height lifts, the corners fit the content box.
        BattleMapViewR66.Frame frame = new BattleMapViewR66.Frame(0, 0, 500, false, 0);
        var oblique = new BattleMapViewR66.Oblique(frame, 80, 120, 2, 50, 18, 78, 494, 506);
        double[] a = new double[3], b = new double[3];
        check(oblique.project(0, 80, -400, a) && oblique.project(0, 80, 400, b) && a[1] < b[1],
                "North projects above south");
        check(a[2] > b[2], "North is farther than south");
        check(oblique.project(-400, 80, 0, a) && oblique.project(400, 80, 0, b) && a[0] < b[0], "West left, east right");
        check(oblique.project(0, 80, 0, a) && oblique.project(0, 120, 0, b) && b[1] < a[1], "Higher ground draws higher");
        for (double[] corner : new double[][] {{-500, -500}, {500, -500}, {500, 500}, {-500, 500}})
        {
            check(oblique.project(corner[0], 80, corner[1], a) && a[0] >= 17.9 && a[0] <= 494.1 && a[1] >= 77.9
                    && a[1] <= 506.1, "Frame corner inside the content box: " + a[0] + "," + a[1]);
        }
        var plan = new BattleMapViewR66.Plan(frame, 12, 38, 628, 350);
        check(plan.project(0, 80, 0, a) && Math.abs(a[0] - 320) < 1e-9 && Math.abs(a[1] - 194) < 1e-9,
                "The plan centres the frame");
        check(plan.project(0, 80, -100, b) && b[1] < a[1], "The plan is north up");

        // Rules for contours, grid and relief.
        check(BattleMapViewR66.contourInterval(40) == 5 && BattleMapViewR66.contourInterval(170) == 20
                && BattleMapViewR66.contourInterval(450) == 50, "Contours stay within ten lines");
        check(BattleMapViewR66.gridSpacing(320) == 128 && BattleMapViewR66.gridSpacing(720) == 256
                && BattleMapViewR66.gridSpacing(2400) == 1024, "Four to nine grid lines across");
        check(BattleMapViewR66.exaggeration(720, 0) == 3.0D && BattleMapViewR66.exaggeration(720, 400) == 1.0D,
                "Flat ground stretched, mountains left alone");

        // Painting: the Angel is red where it stands, the Unit in its colour, the caption is written.
        MonitorRasterR66 main = new MonitorRasterR66(512, 630);
        Contact here = angel(0, 0);
        Contact eva = unit(1, 150, 80, 200);
        List<Contact> contacts = List.of(here, eva, unit(0, 30, -450, 300));
        BattleMapViewR66.Frame shown = BattleMapViewR66.frame(contacts);
        BattleMapViewR66.paint(main, BattleMapViewR66.OBLIQUE, shown, HILLS, contacts,
                new BattleMapViewR66.Caption(true, "LIVE HELI-1"), 0L);
        double minH = Double.MAX_VALUE, maxH = -Double.MAX_VALUE;
        for (int j = 0; j <= 44; j++)
            for (int i = 0; i <= 44; i++)
            {
                double h = HILLS.height(shown.x() - shown.radius() + i * 2 * shown.radius() / 44,
                        shown.z() - shown.radius() + j * 2 * shown.radius() / 44);
                minH = Math.min(minH, h);
                maxH = Math.max(maxH, h);
            }
        var same = new BattleMapViewR66.Oblique(shown, minH, maxH, BattleMapViewR66.exaggeration(shown.radius(), maxH - minH),
                50, 18, 78, 494, 506);
        check(same.project(here.x(), Math.max(HILLS.height(0, 0), here.centreY()), here.z(), a), "The Angel projects");
        int red = count(main, (int) a[0] - 12, (int) a[1] - 12, (int) a[0] + 12, (int) a[1] + 12,
                c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) < 90);
        check(red > 20, "A red Angel marker where the Angel stands: " + red);
        check(same.project(eva.x(), Math.max(HILLS.height(eva.x(), eva.z()), eva.centreY()), eva.z(), b), "The Unit projects");
        int purple = count(main, (int) b[0] - 10, (int) b[1] - 10, (int) b[0] + 10, (int) b[1] + 10,
                c -> MonitorRasterR66.blue(c) > 200 && MonitorRasterR66.red(c) > 140 && MonitorRasterR66.green(c) < 120);
        check(purple > 8, "Unit-01's purple marker where it stands: " + purple);
        int caption = count(main, 16, 12, 330, 34, c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) > 120);
        check(caption > 100, "The amber title is written: " + caption);
        int orange = count(main, 18, 80, 494, 500, c -> MonitorRasterR66.red(c) > 120 && MonitorRasterR66.green(c) > 40
                && MonitorRasterR66.green(c) < MonitorRasterR66.red(c) * 0.8 && MonitorRasterR66.blue(c) < 60);
        check(orange > 4000, "The orange wireframe covers the map: " + orange);
        int yellow = count(main, 18, 80, 494, 500, c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) > 190
                && MonitorRasterR66.blue(c) < 90);
        check(yellow > 200, "The yellow grid is laid over it: " + yellow);
        int white = count(main, 0, 0, 512, 630, c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) > 200
                && MonitorRasterR66.blue(c) > 200);
        check(white > 400, "The white lattice and border are drawn: " + white);
        int teal = count(main, 0, 0, 512, 630, c -> MonitorRasterR66.blue(c) > 120 && MonitorRasterR66.red(c) < 60);
        check(teal == 0, "No water in this frame, none drawn");

        // The reserve hall's corner screen: the same map on a narrow raster, its caption clear of its title.
        MonitorRasterR66 narrow = new MonitorRasterR66(426, 630);
        BattleMapViewR66.paint(narrow, BattleMapViewR66.OBLIQUE, shown, HILLS, contacts,
                new BattleMapViewR66.Caption(true, "LIVE HELI-1 OVER TOKYO-3 SOUTH"), 0L);
        int title = count(narrow, 16, 14, BattleMapViewR66.NARROW_TITLE_END, 32,
                c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) > 120);
        check(title > 60, "The narrow map writes its title small: " + title);
        int under = count(narrow, 16, 10, BattleMapViewR66.NARROW_TITLE_END + 8, 36,
                c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) < 90);
        check(under == 0, "The narrow map's live caption stays right of its title: " + under);
        int live = count(narrow, BattleMapViewR66.NARROW_TITLE_END + 8, 10, 426, 36,
                c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) < 90);
        check(live > 30, "The narrow map still writes the live caption: " + live);

        // The plan fallback, a GeoFront frame and unknown terrain all paint without failing.
        MonitorRasterR66 flat = new MonitorRasterR66(640, 360);
        BattleMapViewR66.paint(flat, BattleMapViewR66.PLAN, shown, HILLS, contacts, new BattleMapViewR66.Caption(true, null), 0L);
        int lost = count(flat, 12, 10, 240, 24, c -> MonitorRasterR66.red(c) > 200 && MonitorRasterR66.green(c) < 90);
        check(lost > 80, "The plan fallback says the broadcast is lost: " + lost);
        BattleMapViewR66.paint(new MonitorRasterR66(512, 630), BattleMapViewR66.OBLIQUE, cavern, UNKNOWN,
                List.of(new Contact(BattleBroadcastR66.KIND_ANGEL, 0, 30, -460, 300, 60F, Float.NaN, 0, "ZERUEL", "")), null, 0L);
        BattleMapViewR66.paint(new MonitorRasterR66(512, 630), BattleMapViewR66.OBLIQUE, idle, UNKNOWN, List.of(), null, 0L);
        check(BattleMapViewR66.percent(Float.NaN).equals("--") && BattleMapViewR66.percent(0.724F).equals("72%"),
                "Health reads as a percentage");

        // The raster itself: far lines are clipped cheaply, every caption character has a glyph.
        MonitorRasterR66 small = new MonitorRasterR66(64, 32);
        small.line(-1e9, -1e9, 1e9, 1e9, BattleMapViewR66.WHITE);
        check(small.get(16, 16) != 0, "A line from far away still crosses the raster");
        small.line(Double.NaN, 0, 10, 10, BattleMapViewR66.WHITE);
        for (char c : "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 -/.:%+[]()#=<>,'!*_|".toCharArray())
            check(MonitorRasterR66.hasGlyph(c), "Glyph for '" + c + "'");
        check(MonitorRasterR66.textWidth("EVA-01", 2) == 70, "Text width is six columns a character");

        // The news captions: a red LIVE tag top left.
        MonitorRasterR66 frameImage = new MonitorRasterR66(640, 360);
        BattleMapViewR66.stampBroadcast(frameImage, "HELI-1", "SACHIEL  280M", "14:05");
        check(MonitorRasterR66.red(frameImage.get(13, 13)) > 200 && MonitorRasterR66.green(frameImage.get(13, 13)) < 90,
                "The LIVE tag is red");
        check(count(frameImage, 0, 330, 300, 360, c -> c != 0) > 100, "The subject caption sits bottom left");

        // What each screen shows.
        int s20 = CommandScreensR66.LAYOUT_S20, small3 = CommandScreensR66.LAYOUT_SMALL;
        check(CommandScreensR66.content(s20, 0, false, true) == CommandScreensR66.PILOT_FEED
                && CommandScreensR66.content(small3, 2, false, false) == CommandScreensR66.PILOT_FEED,
                "Battle screens off: the pilot feeds as before");
        check(CommandScreensR66.content(s20, 0, true, true) == CommandScreensR66.BROADCAST,
                "S20 screen 0: the live broadcast at the top");
        check(CommandScreensR66.content(s20, 0, true, false) == CommandScreensR66.MAP_PLAN,
                "S20 screen 0 without a broadcast: the plan map");
        check(CommandScreensR66.content(s20, 1, true, false) == CommandScreensR66.HOLOGRAM
                && CommandScreensR66.content(s20, 2, true, true) == CommandScreensR66.HOLOGRAM_TAGS,
                "S20 screens 1 and 2: the hologram and its names");
        check(CommandScreensR66.content(small3, 0, true, true) == CommandScreensR66.BROADCAST
                && CommandScreensR66.content(small3, 0, true, false) == CommandScreensR66.MAP_PLAN
                && CommandScreensR66.content(small3, 1, true, true) == CommandScreensR66.MAP_CROP
                && CommandScreensR66.content(small3, 2, true, true) == CommandScreensR66.MAP_PLAN,
                "Small rooms: broadcast (or plan), map, plan; screen 0 is the broadcast everywhere");
        check(Math.abs(CommandScreensR66.BROADCAST_HEIGHT * 16 - CommandScreensR66.BROADCAST_WIDTH * 9) < 1e-4
                && CommandScreensR66.BROADCAST_WIDTH > 15, "The broadcast is 16:9 and wider than the old slots");
        long now = 10_000_000_000L;
        check(CommandScreensR66.live(true, now - 2_000_000_000L, now), "A frame two seconds old is live");
        check(!CommandScreensR66.live(true, now - 3_000_000_000L, now), "Three seconds without a frame is lost");
        check(!CommandScreensR66.live(false, now, now) && !CommandScreensR66.live(true, 0L, now), "No texture, no frame: not live");
        float[] upper = CommandScreensR66.rows(CommandScreensR66.MAP_UPPER, 0.8127F);
        float[] lower = CommandScreensR66.rows(CommandScreensR66.MAP_LOWER, 0.8127F);
        check(upper[0] == 0 && upper[1] == 0.5F && lower[0] == 0.5F && lower[1] == 1, "The halves meet at the middle");
        float[] crop = CommandScreensR66.rows(CommandScreensR66.MAP_CROP, 0.8127F);
        check(Math.abs((crop[1] - crop[0]) - 0.8127F * 9 / 16) < 1e-6 && Math.abs(crop[0] + crop[1] - 1) < 1e-6,
                "A small screen shows the map's middle band at 16:9");
        System.out.println("BattleMapViewR66Test: " + checks + " checks passed.");
    }
}
