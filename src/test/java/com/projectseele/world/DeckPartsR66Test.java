package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The rebuilt command bridge (tools/build_command_deck_r66.py, DeckPartsR66): every key the old buttons had is on a
 * console exactly once and has its name; a key is picked where it is drawn, whichever way its block faces; the lamps
 * follow the route phases; and the bridge's own staff table is one the arms can work.
 */
public final class DeckPartsR66Test
{
    private static int checked;

    private static void that(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
        checked++;
    }

    public static void main(String[] args) throws Exception
    {
        table();
        turns();
        picks();
        lamps();
        stations();
        System.out.println("PASS command deck R66: " + checked + " checks");
    }

    private static JsonObject json(String resource) throws IOException
    {
        try (var stream = DeckPartsR66Test.class.getResourceAsStream(resource))
        {
            that(stream != null, resource + " is in the jar");
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /**
     * What NervOperationsConsole.handleDeckControl knows: the old buttons, one id each; the launch-route screen's key; and the room's light switch on
     * the commander's desk, which is its own block's business (DeckFittingsR66.LightSwitch).
     */
    private static Set<String> orders()
    {
        var ids = new HashSet<String>(Set.of("screen_unit00", "screen_unit01", "screen_unit02", "screen_tactical", "screen_city", "screen_routes", "armament_deploy", "armament_recall",
                "city_rise", "city_lower", "command_lights"));
        for (int unit = 0; unit < 3; unit++)
            for (String what : new String[] {"geofront", "surface", "hakone", "recover", "cancel_launch"}) ids.add("unit0" + unit + "_" + what);
        return ids;
    }

    private static void table() throws IOException
    {
        var parts = DeckPartsR66.all();
        that(parts.size() == 27, "the table's 27 blocks, found " + parts.size());
        JsonObject zh = json("/assets/projectseele/lang/zh_cn.json"), en = json("/assets/projectseele/lang/en_us.json");
        var seen = new HashSet<String>();
        for (var part : parts.values())
        {
            that(DeckPartsR66Test.class.getResource("/assets/projectseele/blockstates/" + part.name() + ".json") != null, part.name() + " has its block states");
            that(zh.has("block.projectseele." + part.name()) && en.has("block.projectseele." + part.name()), part.name() + " has its name");
            that(!part.outline().isEmpty() && !part.collision().isEmpty(), part.name() + " has its shapes");
            for (var box : part.outline())
                that(box[0] >= 0 && box[2] >= 0 && box[3] <= 16 && box[5] <= 16 && box[0] < box[3] && box[1] < box[4] && box[2] < box[5], part.name() + ": an outline box inside its cell");
            that(part.kind().equals("console") == !part.controls().isEmpty(), part.name() + ": a console is what has keys");
            that(part.kind().equals("gate") == (part.outlineOpen() != null && part.collisionOpen() != null), part.name() + ": only the gate opens");
            var numbers = new HashSet<Integer>();
            for (var key : part.controls())
            {
                that(seen.add(key.id()), key.id() + " is on one console only");
                that(numbers.add(key.pressed()), part.name() + ": one PRESSED value a key");
                that(part.control(key.id()) == key && part.controlFor(key.pressed()) == key, key.id() + " is found by id and by number");
                that(zh.has("deck.projectseele.control." + key.id()) && en.has("deck.projectseele.control." + key.id()), key.id() + " has its name");
                boolean unit = key.id().startsWith("unit0");
                that(!unit || key.id().charAt(5) - '0' == part.unit(), key.id() + " is on its own Unit's strip");
            }
        }
        that(seen.equals(orders()), "every old button is a key, and no key is anything else: " + seen);
        for (String id : new String[] {"screen_unit00", "screen_unit01", "screen_unit02", "screen_tactical"})
            that(zh.has("deck.projectseele.control." + id + ".classic") && en.has("deck.projectseele.control." + id + ".classic"), id + " has its name with the battle screens off");
        // The display strips stand PILOT, CAPTION, CITY, HOLO, LIVE from x 26 to 30 (DeckLampsR66.SCREENS reads unit as that index).
        String[] screens = {"screen_tactical", "screen_unit02", "screen_city", "screen_unit01", "screen_unit00"};
        for (int i = 0; i < 5; i++)
        {
            var part = parts.get("deck_display_" + (i + 1));
            that(part != null && part.role().equals("display") && part.unit() == i && part.control(screens[i]) != null, "display strip " + (i + 1));
        }
        for (int unit = 0; unit < 3; unit++)
            that(parts.get("deck_launch_0" + unit).role().equals("launch") && parts.get("deck_recover_0" + unit).role().equals("recover"), "the Unit strips' roles");
        // The commander's desk: the lever's far half raises the city, its near half lowers it; one paddle for the lights.
        var city = parts.get("deck_commander_city");
        that(city != null && city.role().equals("city") && city.controls().size() == 2, "the city lever");
        that(DeckPartsR66.point(city.control("city_rise"), 0)[2] > DeckPartsR66.point(city.control("city_lower"), 0)[2], "pushed away the city rises");
        var lights = parts.get("deck_commander_lights");
        that(lights != null && lights.role().equals("lights") && lights.controls().size() == 1 && lights.control("command_lights") != null, "the light switch");
        that(parts.get("deck_commander_mid") != null && parts.get("deck_commander_mid").controls().isEmpty(), "the desk's middle has no key");
        // The seat is low: a seated figure's thighs (4 sixteenths thick about hips 6 up) lie on the cushion.
        for (String name : new String[] {"deck_seat", "deck_seat_diag"})
        {
            var seat = parts.get(name);
            that(seat != null && seat.kind().equals("seat") && Math.abs(seat.collision().get(0)[4] - (StaffReachR66.SEAT_DROP * 16 - 2)) < .01,
                    name + ": the cushion is under the seated thighs");
        }
    }

    private static boolean same(double[] a, double... b)
    {
        for (int i = 0; i < b.length; i++) if (Math.abs(a[i] - b[i]) > 1e-9) return false;
        return a.length == b.length;
    }

    private static void turns()
    {
        double[] corner = {0, 0, 0, 4, 4, 4}, outer = {7, 0, 15, 9, 1, 16};
        that(same(DeckPartsR66.turned(corner, 0), corner), "no turn");
        that(same(DeckPartsR66.turned(corner, 1), 12, 0, 0, 16, 4, 4), "a quarter turn clockwise seen from above");
        that(same(DeckPartsR66.turned(corner, 2), 12, 0, 12, 16, 4, 16), "a half turn");
        that(same(DeckPartsR66.turned(DeckPartsR66.turned(corner, 1), 3), corner), "and back");
        // The authored outer side is south; turned once it is west, twice north, three times east (the block's FACING).
        that(same(DeckPartsR66.turned(outer, 1), 0, 0, 7, 1, 1, 9), "west");
        that(same(DeckPartsR66.turned(outer, 2), 7, 0, 0, 9, 1, 1), "north");
        that(same(DeckPartsR66.turned(outer, 3), 15, 0, 7, 16, 1, 9), "east");
    }

    /** An authored point (sixteenths) as blocks in the cell of a block turned {@code turns}. */
    private static double[] cell(double x, double y, double z, int turns)
    {
        double[] p = DeckPartsR66.turned(new double[] {x, y, z, x, y, z}, turns);
        return new double[] {p[0] / 16, p[1] / 16, p[2] / 16};
    }

    private static void picks()
    {
        for (var part : DeckPartsR66.all().values())
            for (int turns = 0; turns < 4; turns++)
            {
                // Where the one who works it stands: the next cell on the inner side, eyes 1.62 up; at a corner unit, across the corner.
                boolean corner = part.name().startsWith("deck_corner");
                double[] eye = cell(corner ? -8 : 8, 1.62 * 16, -8, turns);
                for (var key : part.controls())
                {
                    double[] p = DeckPartsR66.point(key, turns);
                    // (a lever's handle stands a little over its desk)
                    that(p[0] > 0 && p[0] < 1 && p[2] > 0 && p[2] < 1 && p[1] > .5 && p[1] < 1.35, key.id() + " lies on its desk, turn " + turns);
                    double[] above = {p[0], p[1] + 1, p[2]};
                    that(DeckPartsR66.pick(part, turns, above, new double[] {0, -1, 0}, 5, .35) == key, key.id() + " is pressed from straight above, turn " + turns);
                    double[] look = {p[0] - eye[0], p[1] - eye[1], p[2] - eye[2]};
                    that(DeckPartsR66.pick(part, turns, eye, look, 5, .35) == key, key.id() + " is pressed from where its operator stands, turn " + turns);
                    that(DeckPartsR66.pick(part, turns, eye, new double[] {-look[0], 1, -look[2]}, 5, .35) == null, key.id() + " is not pressed looking away");
                    that(DeckPartsR66.pick(part, turns, above, new double[] {0, -1, 0}, .5, .35) == null, key.id() + " is not pressed from out of reach");
                    double[][] box = DeckPartsR66.corners(key, turns);
                    that(box.length == 8 && Math.abs(box[0][1] - box[1][1]) < .4, key.id() + " has its eight corners");
                }
                // Between two keys nothing is pressed: the strip of desk in front of the keys, seen from above.
                if (!part.controls().isEmpty() && !corner)
                {
                    double[] desk = cell(8, 40, 14.5, turns);
                    that(DeckPartsR66.pick(part, turns, desk, new double[] {0, -1, 0}, 5, .35) == null, part.name() + ": the screens behind the keys are no key");
                }
            }
    }

    private static void lamps()
    {
        String[] phases = {"PARKED", "BRIDGE_RETRACTING", "PLUG_INSERTING", "PLUG_ABORT_RETURNING", "PLUG_ABORT_DOCKED", "PLUG_FAULT", "PLUG_LOCKING",
                "DRAINING", "TO_SILO", "SILO_READY", "DEPLOYED", "DESCENDING", "TO_HANGAR", "FILLING", "CANCELLED", "SERVICE_HOLD", "UNREGISTERED"};
        for (String phase : phases)
        {
            int recover = DeckPartsR66.recoverLamp(phase), launch = DeckPartsR66.launchLamp(phase);
            that(recover >= 0 && recover <= 3 && launch >= 0 && launch <= 3, phase + " lights a lamp there is");
            // Only in its bay is a Unit both home and ready; everywhere else at most one strip speaks.
            that(phase.equals("PARKED") ? recover == 1 && launch == 1 : recover == 0 || launch == 0, phase + " is shown on one strip");
        }
        that(DeckPartsR66.launchLamp("TO_SILO") == 2 && DeckPartsR66.launchLamp("SILO_READY") == 1 && DeckPartsR66.launchLamp("DEPLOYED") == 3, "out");
        that(DeckPartsR66.recoverLamp("DESCENDING") == 2 && DeckPartsR66.recoverLamp("FILLING") == 2 && DeckPartsR66.recoverLamp("SERVICE_HOLD") == 3, "and back");
        that(DeckPartsR66.recoverLamp("UNREGISTERED") == 0 && DeckPartsR66.launchLamp("UNREGISTERED") == 0 && DeckPartsR66.launchLamp("") == 0, "no Unit, no lamp");
    }

    /** The table that goes into the world folder with the bridge: the same rules as the jar's own (StaffConsoleR66Test). */
    private static void stations() throws IOException
    {
        var rooms = StaffStationsR66.parse(json("/assets/projectseele/command/staff_stations_deck_r66.json"));
        var jar = StaffStationsR66.builtIn();
        that(rooms.size() == 2 && rooms.get(0).id().equals("command") && rooms.get(0).headquarters() && rooms.get(0).stations().size() == 8, "the command room");
        JsonObject raw = json("/assets/projectseele/command/deck_parts_r66.json").getAsJsonObject("parts");
        // A corner unit's seat stands this far (sixteenths) from its cell's middle towards the unit.
        double pull = raw.getAsJsonObject("deck_seat_diag").get("pull").getAsDouble();
        that(pull > 0 && pull <= 2, "the corner seat is pulled in, its sitter's knees still under the shelf's edge");
        that(rooms.get(1).stations().size() == jar.get(1).stations().size(), "the reserve hall as the jar has it");
        for (int i = 0; i < jar.get(1).stations().size(); i++)
        {
            var a = rooms.get(1).stations().get(i);
            var b = jar.get(1).stations().get(i);
            that(a.id().equals(b.id()) && same(a.feet(), b.feet()) && same(a.reach(), b.reach()) && a.crew() == b.crew(), "reserve desk " + a.id());
        }
        var roles = new HashSet<String>();
        var cells = new HashSet<String>();
        double[] bounds = rooms.get(0).bounds();
        int[] walk = rooms.get(0).walk();
        // Which console each of the three sits at (the middle one of its bank), and the key his hand goes to.
        var desks = Map.of("launch", new String[] {"deck_launch_01", "unit01_surface"}, "transport", new String[] {"deck_recover_01", "unit01_recover"},
                "entry", new String[] {"deck_display_3", "screen_city"});
        // The two corner seats: the scope unit each looks along, and the quarter turns of that block (west 1, south 0).
        var corners = Map.of("comms", new Object[] {"deck_corner_scope_a", 1, "saegusa"}, "armament", new Object[] {"deck_corner_scope_b", 0, "kuga"});
        var posts = new HashSet<String>();
        for (var s : rooms.get(0).stations())
        {
            that(!(s.walk() && Set.of("misato", "ritsuko", "fuyutsuki").contains(s.staff())), s.id() + " keeps to the post");
            if (!s.hasConsole()) continue;
            roles.add(s.role());
            for (int k = 0; k < 3; k++) that(s.feet()[k] > bounds[k] && s.feet()[k] < bounds[k + 3], s.id() + " lies in its room");
            that(s.feet()[0] >= walk[0] && s.feet()[0] < walk[2] + 1 && s.feet()[2] >= walk[1] && s.feet()[2] < walk[3] + 1, s.id() + " stands where people may walk");
            that(cells.add((int) Math.floor(s.feet()[0]) + "," + (int) Math.floor(s.feet()[2])), s.id() + " has a cell of its own");
            // (owner, 2026-12-07: seated and busy only while an alarm, an operation or a sortie is on)
            that(s.sit() != null && !s.keep() && s.walk() && !s.seated() && s.seat() != null, s.id() + " walks to a seat when there is work");
            if (corners.containsKey(s.role()))
            {
                corner(s, raw, pull, (String) corners.get(s.role())[0], (Integer) corners.get(s.role())[1], (String) corners.get(s.role())[2], bounds, walk, cells, posts);
                continue;
            }
            that(s.own() == null, s.id() + " is held by one of the roster");
            // The seat's cell, the stand beside it, the console straight ahead of the seat: all on the floor he walks on.
            int ahead = (int) Math.round(-Math.sin(Math.toRadians(s.yaw()))), south = (int) Math.round(Math.cos(Math.toRadians(s.yaw())));
            that(Math.abs(ahead) + Math.abs(south) == 1, s.id() + " faces along the grid");
            that(s.seat()[0] == (int) Math.floor(s.sit()[0]) && s.seat()[2] == (int) Math.floor(s.sit()[2]) && s.seat()[1] == s.sit()[1] && s.sit()[1] == s.feet()[1],
                    s.id() + " sits in his seat's cell, his soles on the floor");
            that(Math.abs(s.sit()[0] - s.seat()[0] - .5) < 1e-6 && Math.abs(s.sit()[2] - s.seat()[2] - .5) < 1e-6, s.id() + " sits in the middle of the seat");
            that(s.console()[0] == s.seat()[0] + ahead && s.console()[2] == s.seat()[2] + south && s.console()[1] == s.seat()[1], s.id() + " has his console straight ahead");
            double side = (s.feet()[0] - s.sit()[0]) * south - (s.feet()[2] - s.sit()[2]) * ahead, along = (s.feet()[0] - s.sit()[0]) * ahead + (s.feet()[2] - s.sit()[2]) * south;
            that(Math.abs(Math.abs(side) - 1) < 1e-6 && Math.abs(along) < 1e-6, s.id() + " gets up to the cell beside the seat");
            that(!cells.contains(s.seat()[0] + "," + s.seat()[2]), s.id() + ": nobody stands in his seat");

            // The key under his hand is a key of that console, where the model has it.
            var desk = DeckPartsR66.part(desks.get(s.role())[0]);
            var key = desk == null ? null : desk.control(desks.get(s.role())[1]);
            that(key != null, s.id() + " has a key of the console before him");
            int turns = ahead == 1 ? 3 : ahead == -1 ? 1 : south == 1 ? 0 : 2;
            double[] point = DeckPartsR66.point(key, turns);
            for (int k = 0; k < 3; k++) that(Math.abs(s.console()[k] + point[k] - s.reach()[k]) < .01, s.id() + " touches " + key.id() + " where it is drawn, axis " + k);

            // Seated, the shoulders are a thigh's length lower (StaffReachR66.SEAT_DROP), and the hand still gets there.
            float[] t = StaffReachR66.local(s.reach()[0] - s.sit()[0], s.reach()[1] - s.sit()[1] + StaffReachR66.SEAT_DROP, s.reach()[2] - s.sit()[2], s.yaw());
            that(StaffReachR66.reachable(t), s.id() + ": the key is in reach from the seat");
            for (float width : new float[] {StaffReachR66.SHOULDER, StaffReachR66.SHOULDER_SLIM})
            {
                float lean = StaffReachR66.leanFor(t, StaffReachR66.handFor(t), width);
                that(lean >= 0 && lean <= StaffReachR66.MAX_LEAN + 1e-3, s.id() + ": the arm gets to the key");
                float[] neck = StaffReachR66.lean(0, 0, 0, lean, 0);
                that(-neck[2] + 4 <= -t[2] + 1, s.id() + ": the face stays off the panel");
                for (int hand = -1; hand <= 1; hand += 2)
                    that(StaffReachR66.leanFor(StaffArmsR66.key(t, hand), hand, width) >= 0, s.id() + ": hand " + hand + " gets to the keys");
            }

            // His legs: the thighs level from the hips to the knees 8 sixteenths ahead, 8 up at most, the shins down to
            // the floor. No collision box of the console reaches into them, and the seat's back is behind his own.
            double[] legs = {-3.9 / 16, 0, -2 / 16.0, 3.9 / 16, 8 / 16.0, 8 / 16.0};    // across, up, ahead of the sit point
            for (double[] box : desk.collision())
            {
                double[] b = DeckPartsR66.turned(box, turns);
                double[] lo = {s.console()[0] + b[0] / 16 - s.sit()[0], s.console()[2] + b[2] / 16 - s.sit()[2]};
                double[] hi = {s.console()[0] + b[3] / 16 - s.sit()[0], s.console()[2] + b[5] / 16 - s.sit()[2]};
                double a0 = Math.min(lo[0] * ahead + lo[1] * south, hi[0] * ahead + hi[1] * south), a1 = Math.max(lo[0] * ahead + lo[1] * south, hi[0] * ahead + hi[1] * south);
                double c0 = Math.min(lo[0] * south - lo[1] * ahead, hi[0] * south - hi[1] * ahead), c1 = Math.max(lo[0] * south - lo[1] * ahead, hi[0] * south - hi[1] * ahead);
                boolean meets = a0 < legs[5] - 1e-6 && a1 > legs[2] + 1e-6 && c0 < legs[3] - 1e-6 && c1 > legs[0] + 1e-6 && b[1] / 16 < legs[4] - 1e-6 && b[4] / 16 > legs[1] + 1e-6;
                that(!meets, s.id() + ": the knees stay out of the console");
            }
            for (double[] box : DeckPartsR66.part("deck_seat").collision())
                if (box[4] > StaffReachR66.SEAT_DROP * 16 - 2 + .01) that(box[5] <= 8 - 2 + .01, s.id() + ": the seat's back is behind his own");
        }
        that(roles.equals(Set.of("launch", "transport", "entry", "comms", "armament")) && posts.size() == 2, "the five operators have their consoles");
        for (var s : rooms.get(0).stations())
            that(!posts.contains(s.seat() == null ? "" : s.seat()[0] + "," + s.seat()[2]) && (s.feet() == null
                    || !posts.contains((int) Math.floor(s.feet()[0]) + "," + (int) Math.floor(s.feet()[2]))), s.id() + ": nobody is posted in a seat or on a stand");
        // The gates (24|32, 279) and the hatches (26|30, 281) stay clear of seats, stands and posts.
        for (String free : new String[] {"24,279", "32,279", "26,281", "30,281"})
            that(!cells.contains(free) && !posts.contains(free), free + " is kept free");

        // A seat needs a stand to walk to; a console is kept only by somebody who walks to it.
        String good;
        try (var stream = DeckPartsR66Test.class.getResourceAsStream("/assets/projectseele/command/staff_stations_deck_r66.json"))
        {
            good = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        that(good.contains("\"seat\": [32, -409, 286], \"walk\": true}") && good.contains("\"own\": {\"member\": \"kuga\", ")
                && good.contains("\"seat\": [31, -409, 288], \"walk\": true}"), "the table reads as the checks below expect");
        refused(good.replace("\"seat\": [32, -409, 286], \"walk\": true}", "\"seat\": [32, -409, 286], \"keep\": true}"), "a seat nobody walks to");
        // An operator of the table's own is one person, has a post and walks from it to his console.
        refused(good.replace("\"own\": {\"member\": \"kuga\", ", "\"staff\": \"hyuga\", \"own\": {\"member\": \"kuga\", "), "two people at one station");
        refused(good.replace("\"own\": {\"member\": \"kuga\", ", "\"own\": {\"member\": \"saegusa\", "), "one operator at two stations");
        refused(good.replace("\"seat\": [31, -409, 288], \"walk\": true}", "\"seat\": [31, -409, 288]}"), "an operator of its own who never leaves his post");
        refused(good.replace("\"post\": [31.5, -409, 286.5]", "\"post\": [31.5, -406, 286.5]"), "a post on another floor");
        refused(good.replace("\"seat\": [32, -409, 286], ", ""), "sitting down without a seat");
        refused(good.replace("\"sit\": [32.5, -409, 286.5]", "\"sit\": [32.5, -409, 288.5]"), "a seat two cells from its stand");
    }

    /**
     * A corner unit's seat: it faces along the diagonal, a sixteenth or so nearer the unit than its cell's middle; its
     * stand is the cell across the corner beside it; the hands go to the keypad of the scope unit it looks along.
     */
    private static void corner(StaffStationsR66.Station s, JsonObject raw, double pull, String scope, int turns, String member, double[] bounds, int[] walk,
                               Set<String> cells, Set<String> posts)
    {
        double ahead = -Math.sin(Math.toRadians(s.yaw())), south = Math.cos(Math.toRadians(s.yaw()));
        that(Math.abs(Math.abs(ahead) - Math.sqrt(.5)) < 1e-6 && Math.abs(Math.abs(south) - Math.sqrt(.5)) < 1e-6, s.id() + " faces along the diagonal");
        that(s.seat()[1] == s.sit()[1] && s.sit()[1] == s.feet()[1] && s.console()[1] == s.seat()[1], s.id() + ": seat, stand and console on one floor");
        double[] middle = {s.seat()[0] + .5, s.seat()[2] + .5};
        that(Math.abs(s.sit()[0] - middle[0] - ahead * pull / 16) < 1e-3 && Math.abs(s.sit()[2] - middle[1] - south * pull / 16) < 1e-3, s.id() + " sits on the pulled-in seat");
        // The corner's two units are the cells west or east of the seat and south of it; he looks along the scope one.
        that(s.console()[0] == s.seat()[0] + (int) Math.signum(ahead) && s.console()[2] == s.seat()[2], s.id() + " has the scope unit beside the corner");
        double side = (s.feet()[0] - middle[0]) * south - (s.feet()[2] - middle[1]) * ahead, along = (s.feet()[0] - middle[0]) * ahead + (s.feet()[2] - middle[1]) * south;
        that(Math.abs(Math.abs(side) - Math.sqrt(2)) < 1e-6 && Math.abs(along) < 1e-6, s.id() + " gets up to the cell across the corner beside the seat");
        that(!cells.contains(s.seat()[0] + "," + s.seat()[2]), s.id() + ": nobody stands in his seat");

        // His own operator: on no roster, posted on the walking floor in a cell nobody else uses.
        var own = s.own();
        that(own != null && own.member().equals(member) && s.staff().equals(member) && own.skin().equals(member), s.id() + " brings " + member);
        that(!Set.of("misato", "ritsuko", "fuyutsuki", "maya", "hyuga", "aoba", "operator").contains(own.skin()) && !StaffAuthorityR25.allows("operator", own.skin(), "launch")
                && !StaffAuthorityR25.allows("operator", own.skin(), "prepare") && !StaffAuthorityR25.allows("operator", own.skin(), "recover")
                && !StaffAuthorityR25.allows("operator", own.skin(), "city_rise"), member + " can be given no order");
        for (int k = 0; k < 3; k++) that(own.post()[k] > bounds[k] && own.post()[k] < bounds[k + 3], member + " is posted in the room");
        that(own.post()[0] >= walk[0] && own.post()[0] < walk[2] + 1 && own.post()[2] >= walk[1] && own.post()[2] < walk[3] + 1 && own.post()[1] == s.feet()[1],
                member + " is posted where people may walk");
        that(posts.add((int) Math.floor(own.post()[0]) + "," + (int) Math.floor(own.post()[2])), member + " has a post of his own");

        // The keypad his hands go to, where the scope unit's model has it.
        var numbers = raw.getAsJsonObject(scope).getAsJsonArray("keypad");
        double[] box = new double[6];
        for (int k = 0; k < 6; k++) box[k] = numbers.get(k).getAsDouble();
        double[] point = DeckPartsR66.point(new DeckPartsR66.Control("keypad", 0, box, (char) 0, 0, null, 45), turns);
        for (int k = 0; k < 3; k++) that(Math.abs(s.console()[k] + point[k] - s.reach()[k]) < .01, s.id() + " touches the keypad where it is drawn, axis " + k);
        float[] t = StaffReachR66.local(s.reach()[0] - s.sit()[0], s.reach()[1] - s.sit()[1] + StaffReachR66.SEAT_DROP, s.reach()[2] - s.sit()[2], s.yaw());
        that(StaffReachR66.reachable(t), s.id() + ": the keypad is in reach from the seat");
        for (float width : new float[] {StaffReachR66.SHOULDER, StaffReachR66.SHOULDER_SLIM})
        {
            float lean = StaffReachR66.leanFor(t, StaffReachR66.handFor(t), width);
            that(lean >= 0 && lean <= .36F, s.id() + ": the arm gets to the keypad without hunching");
            float[] neck = StaffReachR66.lean(0, 0, 0, lean, 0);
            that(-neck[2] + 4 <= -t[2] + 1, s.id() + ": the face stays off the panel");
            for (int hand = -1; hand <= 1; hand += 2)
            {
                float typing = StaffReachR66.leanFor(StaffArmsR66.key(t, hand), hand, width);
                that(typing >= 0 && typing <= .36F, s.id() + ": hand " + hand + " gets to the keys");
            }
        }
        // The seat's back, in the authored frame (the sitter faces +x +z): every box above the cushion ends behind his own.
        double hips = 8 + pull * Math.sqrt(.5);
        for (double[] b : DeckPartsR66.part("deck_seat_diag").collision())
            if (b[4] > StaffReachR66.SEAT_DROP * 16 - 2 + .01) that((b[3] + b[5] - 2 * hips) * Math.sqrt(.5) <= -2 + .01, s.id() + ": the seat's back is behind his own");
    }

    private static void refused(String text, String what)
    {
        try
        {
            StaffStationsR66.parse(JsonParser.parseString(text).getAsJsonObject());
        }
        catch (RuntimeException rejected)
        {
            checked++;
            return;
        }
        throw new AssertionError("the table takes " + what);
    }
}
