package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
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

    /** What NervOperationsConsole.handleDeckControl knows: the old buttons, one id each. */
    private static Set<String> orders()
    {
        var ids = new HashSet<String>(Set.of("screen_unit00", "screen_unit01", "screen_unit02", "screen_tactical", "screen_city", "armament_deploy", "armament_recall"));
        for (int unit = 0; unit < 3; unit++)
            for (String what : new String[] {"geofront", "surface", "hakone", "recover", "cancel_launch"}) ids.add("unit0" + unit + "_" + what);
        return ids;
    }

    private static void table() throws IOException
    {
        var parts = DeckPartsR66.all();
        that(parts.size() == 23, "the table's 23 blocks, found " + parts.size());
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
                    that(p[0] > 0 && p[0] < 1 && p[2] > 0 && p[2] < 1 && p[1] > .5 && p[1] < 1.2, key.id() + " lies on its desk, turn " + turns);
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
        that(rooms.size() == 2 && rooms.get(0).id().equals("command") && rooms.get(0).headquarters() && rooms.get(0).stations().size() == 6, "the command room");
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
        for (var s : rooms.get(0).stations())
        {
            that(!(s.walk() && Set.of("misato", "ritsuko", "fuyutsuki").contains(s.staff())), s.id() + " keeps to the post");
            if (!s.hasConsole()) continue;
            roles.add(s.role());
            for (int k = 0; k < 3; k++) that(s.feet()[k] > bounds[k] && s.feet()[k] < bounds[k + 3], s.id() + " lies in its room");
            that(s.feet()[0] >= walk[0] && s.feet()[0] < walk[2] + 1 && s.feet()[2] >= walk[1] && s.feet()[2] < walk[3] + 1, s.id() + " stands where people may walk");
            that(cells.add((int) Math.floor(s.feet()[0]) + "," + (int) Math.floor(s.feet()[2])), s.id() + " has a cell of its own");
            // The rack panels on the rear wall: the block one above the floor, right in front, its face 0.04 short of the cell's edge.
            that(s.console()[1] == Math.floor(s.feet()[1]) + 1 && s.console()[0] == (int) Math.floor(s.feet()[0]) && s.console()[2] == 278, s.id() + " works the rack before it");
            that(Math.abs(s.reach()[2] - 278.9625) < .01 && s.yaw() == 180, s.id() + " touches the panel's face");
            float[] t = StaffReachR66.local(s.reach()[0] - s.feet()[0], s.reach()[1] - s.feet()[1], s.reach()[2] - s.feet()[2], s.yaw());
            for (float width : new float[] {StaffReachR66.SHOULDER, StaffReachR66.SHOULDER_SLIM})
            {
                float lean = StaffReachR66.leanFor(t, StaffReachR66.handFor(t), width);
                that(lean >= 0 && lean <= StaffReachR66.MAX_LEAN + 1e-3, s.id() + ": the arm gets to the panel");
                float[] neck = StaffReachR66.lean(0, 0, 0, lean, 0);
                that(-neck[2] + 4 <= -t[2] + 1, s.id() + ": the face stays off the panel");
                for (int side = -1; side <= 1; side += 2)
                    that(StaffReachR66.leanFor(StaffArmsR66.key(t, side), side, width) >= 0, s.id() + ": hand " + side + " gets to the panel");
            }
        }
        that(roles.equals(Set.of("launch", "transport", "entry")), "the three operators have their consoles");
    }
}
