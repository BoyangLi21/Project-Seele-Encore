package com.projectseele.world;

import com.projectseele.world.BattleBroadcastR66.Contact;
import com.projectseele.world.BattleBroadcastR66.Pose;
import com.projectseele.world.BroadcastGiantR66.View;

/** Run with AllChecks: the broadcast's cameras for Operation Yashima's Ramiel (R66). */
public final class BroadcastGiantR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** The point falls inside the camera's 16:9 picture. */
    static boolean shows(Pose pose, double x, double y, double z)
    {
        double[] at = at(pose, x, y, z);
        return Math.abs(at[0]) <= 1 && Math.abs(at[1]) <= 1;
    }

    /** Right and up, -1 to 1 across the picture. */
    private static double[] at(Pose pose, double x, double y, double z)
    {
        double yaw = Math.toRadians(pose.yaw()), pitch = Math.toRadians(pose.pitch());
        double dx = x - pose.x(), dy = y - pose.y(), dz = z - pose.z();
        double ahead = -dx * Math.sin(yaw) + dz * Math.cos(yaw), right = -dx * Math.cos(yaw) - dz * Math.sin(yaw);
        double depth = ahead * Math.cos(pitch) - dy * Math.sin(pitch), up = dy * Math.cos(pitch) + ahead * Math.sin(pitch);
        double half = Math.tan(Math.toRadians(pose.fov() / 2));
        return depth <= 0 ? new double[] {9, 9} : new double[] {right / depth / half / (16.0 / 9.0), up / depth / half};
    }

    public static void main(String[] args)
    {
        Contact ramiel = new Contact(BattleBroadcastR66.KIND_ANGEL, 0, 30.5, 222, 355.5, 240F, 1F, 0, "RAMIEL", "");
        check(BroadcastGiantR66.giant(ramiel), "Yashima's Ramiel gets these cameras");
        check(!BroadcastGiantR66.giant(new Contact(0, 0, 0, 80, 0, 60F, 1F, 0, "SACHIEL", "")), "Sachiel keeps the ordinary ones");
        BattleBroadcastR66.HeightField city = (x, z) -> 80;
        double gunX = -1268.9, gunZ = -1435.7;
        // The two command rooms, at a server view distance of 18, 16 and 12 chunks (the cameras keep three inside it).
        double[][] watchers = {{28, 290, 240}, {28, 290, 208}, {28, 290, 144}, {235, 396, 240}, {235, 396, 144}};
        for (double[] w : watchers)
        {
            BattleBroadcastR66.CameraRange held = (x, z) -> Math.hypot(x - w[0], z - w[1]) <= w[2];
            String who = " (watcher " + w[0] + ", " + w[1] + ", loaded " + w[2] + ")";
            for (int n = 0; n < 8; n++)
            {
                View v = BroadcastGiantR66.next(n, 100, ramiel, true, city, held);
                Pose p = v.shot().pose(v.x(), v.y(), v.z(), 100);
                check(v.shot().kind() == BroadcastGiantR66.CITY_LOW + n % 4, "The four cameras take turns" + who);
                check(BattleBroadcastR66.heldThroughout(v.shot(), v.look(), held), "The camera stays in the loaded world" + who);
                check(p.y() < 400, "under the clouds: " + p.y() + who);
                check(Math.hypot(p.x() - 30.5, p.z() - 355.5) > 120 * 0.6, "and outside the crystal" + who);
                check(v.shot().fov() <= BroadcastGiantR66.WIDEST + 1e-9, "with a lens no wider than the widest" + who);
                if (v.shot().kind() == BroadcastGiantR66.DRILL) check(shows(p, 30.5, 80, 355.5) && shows(p, 30.5, 225, 355.5), "The drill's whole length is in the picture" + who);
                else check(shows(p, 30.5, 110, 355.5) && shows(p, 30.5, 222, 355.5) && (w[2] < 200 || shows(p, 30.5, 462, 355.5)), "The city and the whole crystal are in the picture: shot " + n + who);
            }
            View line = BroadcastGiantR66.fireLine(3, 100, ramiel, gunX, gunZ, city, held);
            Pose p = line.shot().pose(line.x(), line.y(), line.z(), 100);
            double[] core = at(p, 30.5, 342, 355.5);
            double bx = gunX - 30.5, bz = gunZ - 355.5, bl = Math.hypot(bx, bz);
            double[] along = at(p, 30.5 + bx / bl * 130, 333, 355.5 + bz / bl * 130);
            check(line.shot().kind() == BroadcastGiantR66.FIRE_LINE && Math.abs(core[0]) < 0.5 && Math.abs(core[1]) < 0.6, "The core is in the middle half of the fire-line picture" + who);
            check(Math.abs(along[0] - core[0]) > 0.35 && Math.abs(along[0]) < 1, "and the beam crosses the picture on its way out: " + core[0] + " to " + along[0] + who);
            check(Math.abs(along[0]) > Math.abs(core[0]) || Math.signum(along[0]) != Math.signum(core[0]), "with the room on the firing position's side" + who);
        }
        check(BroadcastGiantR66.next(2, 0, ramiel, false, city, BattleBroadcastR66.ANYWHERE).shot().kind() == BroadcastGiantR66.CITY_LOW, "No drill, no drill camera");
        // A tower block by the first spot of the low camera: it finds another.
        View open = BroadcastGiantR66.next(0, 0, ramiel, true, city, BattleBroadcastR66.ANYWHERE);
        Pose spot = open.shot().pose(open.x(), open.y(), open.z(), 0);
        BattleBroadcastR66.HeightField tower = (x, z) -> Math.hypot(x - spot.x(), z - spot.z()) < 40 ? 200 : 80;
        View round = BroadcastGiantR66.next(0, 0, ramiel, true, tower, BattleBroadcastR66.ANYWHERE);
        check(BattleBroadcastR66.clearThroughout(round.shot(), round.look(), tower), "A building in the way moves the camera");
        System.out.println("BroadcastGiantR66Test: " + checks + " checks passed.");
    }
}
