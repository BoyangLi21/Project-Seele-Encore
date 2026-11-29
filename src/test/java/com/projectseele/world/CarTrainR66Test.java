package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Run with AllChecks: the R66 car train's route file, polyline, level deck, stops, speed curve and buttons. */
public final class CarTrainR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(double a, double b, double eps)
    {
        return Math.abs(a - b) <= eps;
    }

    private static final double TAN40 = Math.tan(Math.toRadians(40));
    private static final double DROP = 100 * TAN40;

    /** A made-up route: 30 level blocks north, 100 horizontal blocks of 40-degree incline, 30 level blocks. */
    private static String routeJson(String stations)
    {
        return "{\"schema\":1,\"dimension\":\"projectseele:geofront\",\"rail\":[[0,100,0],[0,100,30],[0,100,30],[0," + (100 - DROP) + ",130],[0,"
                + (100 - DROP) + ",160]],\"deck\":{\"width\":11,\"length\":12,\"above_rail\":2.0},\"speed\":10.0,\"stations\":" + stations + "}";
    }

    private static final String STATIONS = "[{\"name\":\"surface\",\"s\":15,\"button\":[3,101,20]},{\"name\":\"geofront\",\"s\":175,\"button\":[-4,17,150]}]";

    private static CarTrainRouteR66 parse(String json)
    {
        return CarTrainRouteR66.parse(JsonParser.parseString(json).getAsJsonObject());
    }

    private static boolean rejects(String json)
    {
        try
        {
            parse(json);
            return false;
        }
        catch (IllegalArgumentException | IllegalStateException expected)
        {
            return true;
        }
    }

    public static void main(String[] args)
    {
        CarTrainRouteR66 route = parse(routeJson(STATIONS));
        double incline = 100 / Math.cos(Math.toRadians(40));

        // Parsing and the polyline.
        check(route.dimension().equals("projectseele:geofront"), "dimension read");
        check(route.pointCount() == 4, "a repeated rail point is dropped");
        check(near(route.horizontalLength(), 160, 1e-9), "horizontal length");
        check(near(route.length(), 60 + incline, 1e-9), "3D length along the rail");
        check(route.station(0).name().equals("surface") && route.station(1).name().equals("geofront"), "stations ordered surface, geofront");
        check(route.station(1).buttonX() == -4 && route.station(1).buttonY() == 17 && route.station(1).buttonZ() == 150, "button read");
        check(near(route.deck().width(), 11, 0) && near(route.deck().length(), 12, 0) && near(route.deck().aboveRail(), 2, 0), "deck read");
        check(route.downhillSign() == 1, "the route descends with s");
        double[] p = route.point(15);
        check(near(p[0], 0, 1e-9) && near(p[1], 100, 1e-9) && near(p[2], 15, 1e-9), "point on the level start");
        p = route.point(30 + incline / 2);
        check(near(p[1], 100 - DROP / 2, 1e-9) && near(p[2], 80, 1e-9), "point halfway down the incline");
        check(near(route.point(-5)[2], 0, 0) && near(route.point(1e6)[2], 160, 1e-9), "s is clamped to the rail");
        check(near(route.horizontalAt(30 + incline), 130, 1e-9), "horizontal distance at the foot of the incline");
        check(near(route.railYAtHorizontal(-3), 100, 0) && near(route.railYAtHorizontal(170), 100 - DROP, 1e-9), "rail beyond the ends is level");

        // The level deck and its frame.
        var flat = route.pose(15);
        check(near(flat.y(), 102, 1e-9), "deck top on level track = rail + above_rail");
        check(near(flat.yaw(), 0, 1e-4), "a track running +z has yaw 0");
        check(near(route.frameHeight(15, -6), 2, 1e-9) && near(route.frameHeight(15, 6), 2, 1e-9), "level track: frame 2 at both ends");
        double mid = 30 + incline / 2;
        var slope = route.pose(mid);
        double uphillRail = 100 - (80 - 6 - 30) * TAN40;
        check(near(slope.y(), uphillRail + 2, 1e-9), "on the incline the deck top follows the uphill end");
        check(near(route.frameHeight(mid, -6), 2, 1e-9), "uphill leg is above_rail tall");
        check(near(route.frameHeight(mid, 6), 2 + 12 * TAN40, 1e-9), "downhill leg is length*tan(40) taller");
        check(near(route.maxFrameHeight(mid), 2 + 12 * TAN40, 1e-9), "tallest leg on the incline");
        check(near(route.frameHeight(mid, 0), 2 + 6 * TAN40, 1e-9), "frame grows linearly along the deck");
        var crest = route.pose(30);
        check(near(crest.y(), 102, 1e-9), "over the crest the deck stays at the level rail");
        check(near(route.frameHeight(30, 6), 2 + 6 * TAN40, 1e-9), "front half over the incline");
        double foot = 30 + incline + 3;
        check(near(route.pose(foot).y(), 100 - DROP + 2 + 3 * TAN40, 1e-9), "rolling onto the floor: uphill end still on the incline");
        check(near(route.pose(175).y(), 100 - DROP + 2, 1e-9) && near(route.maxFrameHeight(175), 2, 1e-9), "level at the floor station");
        // The deck pose moves continuously: no jump between neighbouring ticks at 10 blocks/s. While the centre is on the
        // level floor and the uphill end still on the incline, the deck drops tan(40) per block run, so a half-block
        // step can reach 0.5/cos(40).
        double worst = 0;
        for (double s = 0; s < route.length(); s += 0.5)
        {
            var a = route.pose(s);
            var b = route.pose(s + 0.5);
            worst = Math.max(worst, Math.sqrt(Math.pow(a.y() - b.y(), 2) + Math.pow(a.x() - b.x(), 2) + Math.pow(a.z() - b.z(), 2)));
        }
        check(worst <= 0.5 / Math.cos(Math.toRadians(40)) + 1e-9, "deck has no jumps between half-block steps: " + worst);

        // Local deck frame round trip, on a diagonal heading.
        var diag = CarTrainRouteR66.parse(JsonParser.parseString(routeJson(STATIONS).replace("[0,100,0],[0,100,30],[0,100,30],[0," + (100 - DROP) + ",130],[0," + (100 - DROP) + ",160]",
                "[0,50,0],[100,50,100],[200,0,200]")).getAsJsonObject());
        var dp = diag.pose(40);
        check(near(dp.yaw(), -45, 1e-4), "a track running +x+z has yaw -45");
        double wx = dp.worldX(3.5, -2), wz = dp.worldZ(3.5, -2);
        check(near(dp.lateralOf(wx, wz), 3.5, 1e-9) && near(dp.alongOf(wx, wz), -2, 1e-9), "deck-local offsets round trip");
        var east = CarTrainRouteR66.parse(JsonParser.parseString(routeJson(STATIONS).replace("[0,100,0],[0,100,30],[0,100,30],[0," + (100 - DROP) + ",130],[0," + (100 - DROP) + ",160]",
                "[0,50,0],[200,50,0]")).getAsJsonObject());
        check(near(east.pose(50).yaw(), -90, 1e-4), "a track running +x has yaw -90 (east)");
        check(near(east.pose(50).worldZ(2, 0), 2, 1e-9), "on an eastbound deck +lateral is +z");

        // Station stops and presses.
        check(route.stationAt(15, 0.01) == 0 && route.stationAt(175.005, 0.01) == 1 && route.stationAt(100, 0.5) == -1, "station at s");
        check(CarTrainRouteR66.onPress(true, 0, 0) == CarTrainRouteR66.Order.DEPART, "press where it waits: departs");
        check(CarTrainRouteR66.target(CarTrainRouteR66.Order.DEPART, 0, 0) == 1, "departs for the other station");
        check(CarTrainRouteR66.onPress(true, 0, 1) == CarTrainRouteR66.Order.CALL, "press at the other station: called");
        check(CarTrainRouteR66.target(CarTrainRouteR66.Order.CALL, 0, 1) == 1, "travels to the caller");
        check(CarTrainRouteR66.onPress(true, -1, 0) == CarTrainRouteR66.Order.CALL && CarTrainRouteR66.target(CarTrainRouteR66.Order.CALL, -1, 0) == 0,
                "between stations a press calls it to that station");
        check(CarTrainRouteR66.onPress(false, 0, 0) == CarTrainRouteR66.Order.IGNORE && CarTrainRouteR66.onPress(false, 1, 0) == CarTrainRouteR66.Order.IGNORE,
                "busy: presses are ignored");
        check(CarTrainRouteR66.onPress(true, 0, 2) == CarTrainRouteR66.Order.IGNORE, "an unknown station is ignored");

        // The speed curve: about 2 s each way, never over speed, continuous.
        double distance = route.station(1).s() - route.station(0).s();
        double total = CarTrainRouteR66.Motion.duration(distance, 10, 2);
        check(near(total, 4 + (distance - 20) / 10, 1e-9), "long trip: two ramps plus cruise");
        check(CarTrainRouteR66.Motion.durationTicks(distance, 10, 2) == (int) Math.ceil(total * 20 - 1e-9), "duration in ticks");
        check(near(CarTrainRouteR66.Motion.distanceAt(2, distance, 10, 2), 10, 1e-9), "the 2 s ramp covers speed*ramp/2");
        check(near(CarTrainRouteR66.Motion.speedAt(1, distance, 10, 2), 5, 1e-9), "half speed halfway up the ramp");
        check(near(CarTrainRouteR66.Motion.speedAt(total / 2, distance, 10, 2), 10, 1e-9), "cruise at the route speed");
        check(CarTrainRouteR66.Motion.distanceAt(0, distance, 10, 2) == 0 && near(CarTrainRouteR66.Motion.distanceAt(total, distance, 10, 2), distance, 1e-9),
                "starts at 0 and ends exactly at the stop");
        check(near(CarTrainRouteR66.Motion.distanceAt(total - 2, distance, 10, 2), distance - 10, 1e-9), "the braking ramp mirrors the start");
        double prev = 0, prevV = 0, maxStep = 0, maxDv = 0;
        for (int tick = 1; tick <= Math.ceil(total * 20) + 2; tick++)
        {
            double d = CarTrainRouteR66.Motion.distanceAt(tick / 20.0, distance, 10, 2);
            double v = d - prev;
            check(v >= -1e-12, "never runs backwards");
            maxStep = Math.max(maxStep, v);
            maxDv = Math.max(maxDv, Math.abs(v - prevV));
            prev = d;
            prevV = v;
        }
        check(maxStep <= 0.5 + 1e-9, "never over 10 blocks/s (0.5 per tick): " + maxStep);
        check(maxDv <= 10 * Math.PI / 4 / 400 + 1e-6, "acceleration bounded by the half-cosine ramp: " + maxDv);
        check(near(CarTrainRouteR66.Motion.duration(5, 10, 2), 4, 1e-9) && near(CarTrainRouteR66.Motion.distanceAt(2, 5, 10, 2), 2.5, 1e-9),
                "a short trip is two ramps at a lower peak");
        check(CarTrainRouteR66.Motion.speedAt(2, 5, 10, 2) <= 2.5 + 1e-9, "short-trip peak");
        check(CarTrainRouteR66.Motion.duration(0, 10, 2) == 0 && CarTrainRouteR66.Motion.distanceAt(3, 0, 10, 2) == 0, "no trip, no motion");

        // Button press edges.
        var edge = new CarTrainRouteR66.ButtonEdge();
        check(!edge.update(false), "unpowered");
        check(edge.update(true), "press edge fires");
        check(!edge.update(true), "a held button fires once");
        check(!edge.update(false), "release is not a press");
        check(edge.update(true), "a second press fires");
        var held = new CarTrainRouteR66.ButtonEdge();
        check(!held.update(true) && !held.update(true), "a button already powered at load does not fire");
        check(!held.update(false) && held.update(true), "it fires on the next real press");
        held.forget();
        check(!held.update(true), "after the chunk unloads the first reading only primes again");

        // Route file checks.
        JsonObject round = route.toJson();
        var again = CarTrainRouteR66.parse(round);
        check(again.toJson().equals(round) && near(again.length(), route.length(), 1e-9), "route survives its JSON round trip");
        check(rejects(routeJson(STATIONS).replace("\"schema\":1", "\"schema\":2")), "unknown schema rejected");
        check(rejects(routeJson("[{\"name\":\"surface\",\"s\":15,\"button\":[3,101,20]}]")), "one station rejected");
        check(rejects(routeJson(STATIONS.replace("geofront", "depot"))), "unknown station name rejected");
        check(rejects(routeJson(STATIONS.replace("\"s\":175", "\"s\":500"))), "stop beyond the rail rejected");
        check(rejects(routeJson(STATIONS.replace("[3,101,20]", "[3.5,101,20]"))), "button must be a block position");
        check(rejects(routeJson(STATIONS.replace("\"s\":175", "\"s\":15.2"))), "two stops at one place rejected");
        check(rejects(routeJson(STATIONS).replace("\"speed\":10.0", "\"speed\":0")), "zero speed rejected");
        check(rejects(routeJson(STATIONS).replace("\"width\":11", "\"width\":\"wide\"")), "deck width must be a number");
        check(rejects(routeJson(STATIONS).replace("\"dimension\":\"projectseele:geofront\",", "")), "dimension required");
        check(rejects(routeJson(STATIONS).replace("[0,100,0],[0,100,30],[0,100,30],[0," + (100 - DROP) + ",130],[0," + (100 - DROP) + ",160]", "[0,100,0],[0,100,8]")),
                "a rail shorter than the deck rejected");
        check(rejects(routeJson(STATIONS).replace("[0,100,0],", "[0,100],")), "a rail point needs three coordinates");
        System.out.println("CarTrainR66Test: " + checks + " checks passed.");
    }
}
