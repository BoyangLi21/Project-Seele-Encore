package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.world.LaunchBoardR66.Status;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * The command room's console work (StaffConsoleDirectorR66): hands that reach their keys, an answer to every phase,
 * walks that stay on the deck, and above all that it is for show: what it calls, and that nobody calls it.
 */
public final class StaffConsoleR66Test
{
    private static int checked;

    private static void that(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
        checked++;
    }

    public static void main(String[] args) throws Exception
    {
        gestures();
        table();
        reach();
        arms();
        cues();
        walks();
        hangar();
        forShowOnly();
        nobodyAsks();
        System.out.println("PASS staff consoles R66: " + checked + " checks");
    }

    // ----- gestures -----

    private static void gestures()
    {
        for (int kind = 0; kind <= StaffGestureR66.POINT; kind++)
            for (boolean seated : new boolean[] {false, true})
            {
                int packed = StaffGestureR66.pack(kind, 130, seated, 32.87, -500.5, -285.2);
                that(packed > 0 && StaffGestureR66.kind(packed) == kind && StaffGestureR66.seated(packed) == seated && StaffGestureR66.working(packed)
                        && StaffGestureR66.ticks(packed) == 130, "gesture " + kind + " survives packing");
                that(Math.abs(StaffGestureR66.offset(packed, 0) - .87) < .04 && Math.abs(StaffGestureR66.offset(packed, 1) - .5) < .04
                        && Math.abs(StaffGestureR66.offset(packed, 2) - .8) < .04, "the point to a sixteenth, below zero too");
                that(StaffGestureR66.blend(packed, -1) == 0 && StaffGestureR66.blend(packed, 400) == 0, "nothing before or after");
            }
        for (int old = 0; old <= 2; old++)
            that(!StaffGestureR66.working(old) && StaffGestureR66.kind(old) == old && StaffGestureR66.blend(old, 5) == 0,
                    "the old activity " + old + " means what it did");
        int press = StaffGestureR66.pack(StaffGestureR66.PRESS, StaffGestureR66.PRESS_TICKS, false, 0, 0, 0);
        that(StaffGestureR66.blend(press, StaffGestureR66.CONTACT) == 1 && StaffGestureR66.blend(press, StaffGestureR66.RELEASE - .1F) == 1, "the key is held down");
    }

    // ----- the table -----

    private static List<StaffStationsR66.Station> consoles()
    {
        return StaffStationsR66.builtIn().stream().flatMap(r -> r.stations().stream()).filter(StaffStationsR66.Station::hasConsole).toList();
    }

    private static void table() throws IOException
    {
        var rooms = StaffStationsR66.builtIn();
        that(rooms.size() == 2 && rooms.get(0).id().equals("command") && rooms.get(0).headquarters() && rooms.get(0).stations().size() == 6, "the command room");
        that(rooms.get(1).id().equals("reserve") && rooms.get(1).stations().size() == 15 && rooms.get(1).walk() == null, "the reserve hall's fifteen desks, nobody walks");
        var seats = new HashSet<String>();
        for (var s : rooms.get(1).stations()) seats.add(s.seat()[0] + "," + s.seat()[2]);
        for (int x : new int[] {229, 235, 241}) for (int z = 382; z <= 410; z += 7) that(seats.contains(x + "," + z), "seat " + x + " " + z);
        for (var room : rooms)
            for (var s : room.stations())
            {
                // The officers who can carry an order out by hand have no console to walk to.
                that(!(s.walk() && Set.of("misato", "ritsuko", "fuyutsuki").contains(s.staff())), s.id() + " keeps to the post");
                if (s.feet() == null) continue;
                double[] b = room.bounds();
                for (int k = 0; k < 3; k++) that(s.feet()[k] > b[k] && s.feet()[k] < b[k + 3], s.id() + " lies in its room");
            }
        String good = new String(StaffStationsR66.class.getResourceAsStream(StaffStationsR66.RESOURCE).readAllBytes(), StandardCharsets.UTF_8);
        bad(good.replace("staff-stations.v1", "staff-stations.v9"), "another schema");
        bad(good.replace("\"role\": \"deputy\"", "\"role\": \"cook\""), "an unknown role");
        bad(good.replace("\"id\": \"b2\"", "\"id\": \"b1\""), "a station twice");
        bad(good.replace("\"reach\": [32.87, -407.5, 285.5]", "\"reach\": [32.87, 285.5]"), "a point of two numbers");
        bad(good.replace("\"frame\": \"world\"", "\"frame\": \"moon\""), "an unknown frame");
        bad(good.replace(", \"console\": [32, -408, 285]", ""), "a reach point without its block");
    }

    private static void bad(String text, String what)
    {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        try
        {
            StaffStationsR66.parse(root);
        }
        catch (RuntimeException rejected)
        {
            checked++;
            return;
        }
        throw new AssertionError("the table takes " + what);
    }

    // ----- the arms -----

    private static float[] target(StaffStationsR66.Station s)
    {
        return StaffReachR66.local(s.reach()[0] - s.feet()[0], s.reach()[1] - s.feet()[1], s.reach()[2] - s.feet()[2], s.yaw());
    }

    private static void reach()
    {
        float[] ahead = StaffReachR66.local(0, 1, 1, 0), east = StaffReachR66.local(1, 1, 0, -90), left = StaffReachR66.local(1, 0, 0, 0);
        that(near(ahead[2], -16) && near(ahead[1], 8) && near(ahead[0], 0), "south of a figure facing south is ahead of it");
        that(near(east[2], -16) && near(east[0], 0), "east of a figure facing east is ahead of it");
        that(near(left[0], 16) && near(left[1], 24), "and of one facing south it is to the left");
        for (var s : consoles())
            for (float width : new float[] {StaffReachR66.SHOULDER, StaffReachR66.SHOULDER_SLIM})
            {
                float[] t = target(s);
                float lean = StaffReachR66.leanFor(t, StaffReachR66.handFor(t), width);
                that(lean >= 0 && lean <= StaffReachR66.MAX_LEAN + 1e-3, s.id() + ": the arm gets to the key");
                float[] neck = StaffReachR66.lean(0, 0, 0, lean, 0);
                that(-neck[2] + 4 <= -t[2] + 1, s.id() + ": the face stays off the panel, lean " + Math.toDegrees(lean));
                for (int side = -1; side <= 1; side += 2)
                    that(StaffReachR66.leanFor(StaffArmsR66.key(t, side), side, width) >= 0, s.id() + ": hand " + side + " gets to the typing keys");
            }
        that(!StaffReachR66.reachable(StaffReachR66.local(0, 2.5, .5, 0)), "a key 2.5 blocks up is out of reach");
        that(!StaffReachR66.reachable(StaffReachR66.local(0, 1.1, 1.5, 0)), "so is a desk 1.5 blocks away");
        that(!StaffReachR66.reachable(StaffReachR66.local(0, 1.1, -.5, 0)), "and one behind the back");
    }

    private static boolean near(float a, float b)
    {
        return Math.abs(a - b) < .01F;
    }

    private static final float[] HANG = StaffArmsR66.hanging(0, 0, 0);

    private static void arms()
    {
        that(near(HANG[0], 0) && near(HANG[1], 1) && near(HANG[2], 0), "an arm at rest hangs down");
        that(StaffArmsR66.hanging(-(float) Math.PI / 2, 0, 0)[2] < -.99, "and points ahead when raised");
        float worst = 0;
        for (var s : consoles())
            for (float width : new float[] {StaffReachR66.SHOULDER, StaffReachR66.SHOULDER_SLIM})
                for (float frame : new float[] {.11F, .33F, 1})
                {
                    float[] t = target(s);
                    int hand = StaffReachR66.handFor(t), i = hand < 0 ? 0 : 1;
                    var arms = new StaffArmsR66();
                    int press = StaffGestureR66.pack(StaffGestureR66.PRESS, StaffGestureR66.PRESS_TICKS, false, 0, 0, 0);
                    float[][] last = null;
                    boolean touched = false;
                    for (float age = -4; age < 50; age += frame)
                    {
                        arms.update(100 + age, press, age, 7, t.clone(), HANG, HANG, width);
                        last = sound(arms, last, frame, s.id() + " press at " + age);
                        if (age >= StaffGestureR66.RELEASE - 2 && age < StaffGestureR66.RELEASE)
                        {
                            float off = StaffReachR66.distance(arms.hand[i], t);
                            worst = Math.max(worst, off);
                            that(arms.drawn && off < .8F, s.id() + ": the fingertips are on the key, off by " + off + " px");
                            float on = StaffReachR66.UPPER / (StaffReachR66.UPPER + StaffReachR66.FORE);
                            float line = arms.shoulder[i][1] + (arms.hand[i][1] - arms.shoulder[i][1]) * on;
                            that(arms.elbow[i][1] > line, s.id() + ": the elbow hangs under the arm's line");
                            that(hand * arms.elbow[i][0] > 4, s.id() + ": and outside the chest");
                            touched = true;
                        }
                    }
                    that(touched && !arms.drawn && arms.forward < .01F, s.id() + ": afterwards the game's own arms are back");

                    int type = StaffGestureR66.pack(StaffGestureR66.TYPE, 100, false, 0, 0, 0);
                    last = null;
                    for (float age = 0; age < 130; age += frame)
                    {
                        arms.update(200 + age, type, age, 7, t.clone(), HANG, HANG, width);
                        last = sound(arms, last, frame, s.id() + " typing at " + age);
                        if (age > 16 && age < 90) for (int k = 0; k < 2; k++)
                            that(StaffReachR66.distance(arms.hand[k], StaffArmsR66.key(t, k == 0 ? -1 : 1)) < 2, s.id() + ": typing hands stay at the keys");
                    }
                }

        // One gesture broken off by the next, all of them, with the point on every side.
        for (float[] t : new float[][] {{-4, 2, -9}, {5, 4, -9}, {0, 1, -300}, {120, -20, -200}, {-90, 5, 60}})
        {
            var arms = new StaffArmsR66();
            float[][] last = null;
            float time = 0;
            for (int kind : new int[] {4, 3, 7, 6, 8, 5, 4, 8, 7, 3, 6, 0, 1})
            {
                int packed = kind == 1 ? 1 : StaffGestureR66.pack(kind, 60, false, 0, 0, 0);
                for (float age = 0; age < (kind < 2 ? 40 : 13); age += .25F, time += .25F)
                {
                    arms.update(time, packed, age, 3, t.clone(), HANG, HANG, StaffReachR66.SHOULDER);
                    last = sound(arms, last, .25F, "gesture " + kind + " at " + age);
                    if (!arms.drawn) continue;
                    float[][] once = {arms.hand[0].clone(), arms.hand[1].clone()};
                    arms.update(time, packed, age, 3, t.clone(), HANG, HANG, StaffReachR66.SHOULDER);
                    that(StaffReachR66.distance(once[0], arms.hand[0]) < 1e-3 && StaffReachR66.distance(once[1], arms.hand[1]) < 1e-3,
                            "a second pass of the same frame draws the same arms");
                }
            }
            that(!arms.drawn, "all done, the game's own arms are back");
        }
        System.out.printf("StaffConsoleR66Test: fingertips at most %.2f px (%.0f mm) off their key%n", worst, worst / 16 * 1000);
    }

    /** Bones of their length, no elbow bent backwards past the chest's back, no jump from one frame to the next. */
    private static float[][] sound(StaffArmsR66 arms, float[][] last, float frame, String at)
    {
        for (int i = 0; i < 2; i++)
        {
            float upper = StaffReachR66.distance(arms.shoulder[i], arms.elbow[i]), fore = StaffReachR66.distance(arms.elbow[i], arms.hand[i]);
            that(Math.abs(upper - StaffReachR66.UPPER) < .02 && Math.abs(fore - StaffReachR66.FORE) < .05, at + ": bones " + upper + " " + fore);
            that(Float.isFinite(arms.hand[i][0] + arms.elbow[i][1] + arms.forward + arms.over), at + ": finite");
            if (last != null && arms.drawn)
            {
                float moved = StaffReachR66.distance(last[i], arms.hand[i]);
                that(moved < 18 * (1 - Math.exp(-.6 * frame)) + .3, at + ": hand " + i + " jumps " + moved + " px in " + frame + " ticks");
            }
        }
        return new float[][] {arms.hand[0].clone(), arms.hand[1].clone()};
    }

    // ----- cues -----

    private static StaffCuesR66.Facts facts(Status unit01, boolean alert, String mission, int city, int shots, boolean gun)
    {
        return new StaffCuesR66.Facts(List.of(Status.STANDBY, unit01, Status.STANDBY), alert, mission, city, shots, gun);
    }

    private static Set<String> presses(StaffCuesR66.Facts before, StaffCuesR66.Facts now)
    {
        var out = new TreeSet<String>();
        for (var happening : StaffCuesR66.changes(before, now))
            for (var cue : StaffCuesR66.cues(happening)) if (cue.gesture() == StaffGestureR66.PRESS) out.add(cue.role());
        return out;
    }

    private static void cues()
    {
        var keys = new HashSet<String>();
        for (var s : StaffStationsR66.builtIn().get(0).stations()) if (s.hasConsole()) keys.add(s.role());
        // (the rebuilt bridge's table adds the two corner desks: without it their cues find nobody)
        try (var stream = StaffConsoleR66Test.class.getResourceAsStream("/assets/projectseele/command/staff_stations_deck_r66.json"))
        {
            var deck = StaffStationsR66.parse(com.google.gson.JsonParser.parseString(new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject());
            for (var s : deck.get(0).stations()) if (s.hasConsole()) keys.add(s.role());
        }
        catch (java.io.IOException unreadable)
        {
            throw new AssertionError(unreadable);
        }
        for (Status status : Status.values())
        {
            var cues = StaffCuesR66.cues(new StaffCuesR66.Happening(StaffCuesR66.Event.UNIT, status));
            that(status == Status.NONE || cues.stream().anyMatch(c -> c.gesture() == StaffGestureR66.PRESS && c.delay() <= 10), status + " has its key, at once");
            for (var cue : cues) that(cue.gesture() != StaffGestureR66.PRESS || keys.contains(cue.role()), status + ": " + cue.role() + " has a console");
        }
        for (var event : StaffCuesR66.Event.values())
            if (event != StaffCuesR66.Event.UNIT)
                that(StaffCuesR66.cues(new StaffCuesR66.Happening(event, null)).stream().anyMatch(c -> c.gesture() == StaffGestureR66.PRESS && keys.contains(c.role())),
                        event + " has its key");

        that(StaffCuesR66.changes(null, facts(Status.TRANSFER, true, "sachiel", 1, 0, true)).isEmpty(), "somebody walking in mid-launch sets nothing off");
        var calm = facts(Status.STANDBY, false, "", 0, 0, true);
        that(!calm.busy() && StaffCuesR66.changes(calm, calm).isEmpty(), "peacetime");
        Object[][] launch = {{Status.PREPARING, "launch"}, {Status.ENTRY, "entry"}, {Status.DRAINING, "entry"}, {Status.GATES, "transport"},
                {Status.RELEASE, "launch"}, {Status.TRANSFER, "transport"}, {Status.LAUNCH_STANDBY, "launch"}, {Status.LAUNCHING, "launch"},
                {Status.OUTLET, "transport"}, {Status.DEPLOYED, "launch"}, {Status.COMBAT, "entry"}, {Status.RECOVERING, "transport"},
                {Status.STOWING, "entry"}, {Status.RESETTING, "launch"}, {Status.STANDBY, "entry"}};
        var before = calm;
        for (Object[] step : launch)
        {
            var now = facts((Status) step[0], false, "", 0, 0, true);
            that(presses(before, now).contains((String) step[1]), step[0] + " is pressed by " + step[1]);
            // (a sortie keeps them at it from the first preparation to the stowing, out on the surface included)
            that(now.busy() == (step[0] != Status.STANDBY), step[0] + " keeps the room busy, and only that");
            before = now;
        }
        var alert = facts(Status.STANDBY, true, "ramiel", 0, 0, true);
        that(alert.busy() && presses(calm, alert).equals(Set.of("transport", "entry", "launch", "comms", "armament")), "the alarm and Yashima");
        // A sortie without an operation: every state from the cage and back is one; at rest, called off or unknown is not.
        for (Status status : Status.values())
            that(facts(status, false, "", 0, 0, true).busy() == !Set.of(Status.NONE, Status.STANDBY, Status.CANCELLED).contains(status), status + " is or is not a sortie");
        that(presses(alert, facts(Status.STANDBY, true, "ramiel", StaffCuesR66.CITY_LOWERING, 0, true)).contains("transport"), "the city goes down");
        that(presses(alert, facts(Status.STANDBY, true, "ramiel", 0, 1, false)).equals(Set.of("launch")), "the cannon fires");
        that(presses(facts(Status.STANDBY, true, "ramiel", 0, 1, false), facts(Status.STANDBY, true, "ramiel", 0, 1, true)).contains("entry"), "and is ready again");
        that(presses(alert, calm).containsAll(Set.of("launch", "entry", "transport")), "the operation is over");
    }

    // ----- walks -----

    /**
     * The command deck as saved (2026-12-07), x 22..34 by z 278..290: '.' floor, '#' wall, rail, shutter, lamp or
     * chair, 'o' a drop, 'k' keys lying on the floor, 'T' a trapdoor over a ladder.
     */
    private static final String[] DECK = {
            "#############",
            "oo#.......#oo",
            "o#....#....#o",
            "o#..T...T..#o",
            "o#.........#o",
            "o#.........#o",
            "o#.........#o",
            "o#.........#o",
            "o#.........#o",
            "o#.........#o",
            "oo#...#...#oo",
            "ooo#kkkkk#ooo",
            "oooo#####oooo"};
    private static final int[] BOX = {24, 279, 32, 289};

    private record Deck(String[] rows, boolean trapsOpen) implements StaffWalkR66.Cells
    {
        private char at(int x, int z)
        {
            return z < 278 || z > 290 || x < 22 || x > 34 ? 'o' : rows[z - 278].charAt(x - 22);
        }

        @Override
        public boolean clear(int x, int y, int z)
        {
            return at(x, z) == '.' || at(x, z) == 'o';
        }

        @Override
        public boolean open(int x, int y, int z)
        {
            return at(x, z) != '#' && (at(x, z) != 'T' || trapsOpen);
        }

        @Override
        public boolean floor(int x, int y, int z)
        {
            return at(x, z) == '.' || at(x, z) == 'k' || at(x, z) == '#';
        }
    }

    private static List<int[]> route(StaffWalkR66.Cells deck, int x, int z, int toX, int toZ, Set<String> taken)
    {
        var from = new java.util.HashMap<String, int[]>();
        var queue = new ArrayDeque<int[]>();
        if (!StaffWalkR66.safe(deck, new int[] {x, -502, z}, BOX)) return null;
        queue.add(new int[] {x, -502, z});
        from.put(x + "," + z, null);
        while (!queue.isEmpty())
        {
            int[] c = queue.remove();
            if (c[0] == toX && c[2] == toZ)
            {
                var out = new ArrayList<int[]>();
                for (int[] at = c; at != null; at = from.get(at[0] + "," + at[2])) out.add(0, at);
                return out;
            }
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}})
            {
                int[] n = {c[0] + d[0], -502, c[2] + d[1]};
                if (from.containsKey(n[0] + "," + n[2]) || taken.contains(n[0] + "," + n[2]) || !StaffWalkR66.safe(deck, n, BOX)) continue;
                from.put(n[0] + "," + n[2], c);
                queue.add(n);
            }
        }
        return null;
    }

    private static void walks()
    {
        // Misato where she stands in the save, over four cells.
        var misato = Set.of("29,283", "30,283", "29,284", "30,284");
        for (boolean trapsOpen : new boolean[] {false, true})
        {
            var deck = new Deck(DECK, trapsOpen);
            int[][] ways = {{24, 280, 32, 285}, {25, 283, 24, 285}, {26, 288, 24, 287}};
            for (int[] w : ways)
            {
                var there = route(deck, w[0], w[1], w[2], w[3], misato);
                that(there != null && StaffWalkR66.safe(deck, there, BOX, -502), "a way from post " + w[0] + "," + w[1] + " to the keys, trapdoors open " + trapsOpen);
                that(route(deck, w[2], w[3], w[0], w[1], misato) != null, "and back");
            }
            for (var s : StaffStationsR66.builtIn().get(0).stations())
                if (s.visit() != null) that(route(deck, 25, 283, (int) s.visit()[0], (int) s.visit()[2], misato) != null, "a place to look over " + s.id() + "'s shoulder");
            for (int x = 22; x <= 34; x++)
                for (int z = 278; z <= 290; z++)
                    that(deck.at(x, z) == '.' || !StaffWalkR66.safe(deck, new int[] {x, -502, z}, BOX), "nobody stands at " + x + "," + z);
        }
        var open = new Deck(DECK, true);
        that(!StaffWalkR66.safe(open, new int[] {26, -502, 282}, BOX), "nor beside an open hatch");

        // The same deck with a rail gone, and with the glass shut across it.
        String[] broken = DECK.clone();
        broken[6] = "o#.........oo";
        that(!StaffWalkR66.safe(new Deck(broken, false), new int[] {32, -502, 284}, BOX), "a ledge whose rail is gone is kept away from");
        that(StaffWalkR66.safe(new Deck(broken, false), new int[] {31, -502, 284}, BOX), "one block in is safe");
        String[] shut = DECK.clone();
        shut[4] = "o############";
        that(route(new Deck(shut, false), 24, 280, 32, 285, Set.of()) == null, "nobody walks through glass or a closed door");
        var deck = new Deck(DECK, false);
        that(!StaffWalkR66.safe(deck, List.of(new int[] {24, -502, 282}, new int[] {26, -502, 282}), BOX, -502), "no gap in a way");
        that(!StaffWalkR66.safe(deck, List.of(new int[] {24, -502, 282}, new int[] {24, -501, 283}), BOX, -502), "no step up");
        that(!StaffWalkR66.safe(deck, List.of(), BOX, -502) && !StaffWalkR66.safe(deck, List.of(new int[] {24, -502, 282}), null, -502), "no way, no box, no walk");
        that(!StaffWalkR66.safe(deck, new int[] {24, -502, 282}, new int[] {25, 279, 32, 289}), "nor out of the box");
    }

    // ----- for show only -----

    private static final String OWN = "com/projectseele/world/StaffConsoleDirectorR66", HANGAR = "com/projectseele/world/HangarCrewR66", STAFF = "com/projectseele/entity/NervStaffEntity";

    /** Everything of the mod's the director calls. The records are read; the only thing it acts on is the staff member's own body. */
    private static final Set<String> MOD_CALLS = Set.of(
            // the pure parts
            "StaffCuesR66.changes", "StaffCuesR66.cues", "StaffCuesR66$Facts.<init>", "StaffCuesR66$Facts.busy", "StaffCuesR66$Cue.role",
            "StaffCuesR66$Cue.gesture", "StaffCuesR66$Cue.delay", "StaffGestureR66.pack", "StaffReachR66.local", "StaffReachR66.reachable", "StaffWalkR66.safe",
            "LaunchBoardR66$Status.ordinal", "LaunchBoardR66$Status.values", "StaffStationsR66.builtIn", "StaffStationsR66.parse", "StaffStationsR66$Room.*", "StaffStationsR66$Station.*", "StaffStationsR66$Own.*",
            // the records it looks at
            "LaunchBoardServerR66.recent", "LaunchBoardR66$Board.units", "LaunchBoardR66$Unit.status", "AngelAlarmSystem.sounding", "TvCampaignSavedData.peek",
            "TvYashimaSavedDataR50.peek", "DialogueContextR66.contexts", "IntegratedNervMapBuilder.tokyo3Origin", "CityCreateDistrictR45.owns",
            "CityCreateDistrictR45.status", "Tokyo3RetractionDirector$Status.depth", "Tokyo3RetractionDirector$Status.targetDepth", "Tokyo3RetractionSavedData.get",
            "Tokyo3RetractionSavedData$StoredDistrict.depth", "Tokyo3RetractionSavedData$StoredDistrict.targetDepth", "NervRouteRuntimeR52.claimed",
            "NervHeadquartersFrameR52.frame", "NervHeadquartersFrameR52$Frame.translation", "NervOriginalActorsR52.mappedPersonnel",
            "StaffAuthorityR25.commandContact", "StaffConversationR24.inConversation", "StaffCommandBookR24.order", "StaffPilotOrdersR25.pending",
            "StaffPilotOrdersR25$Pending.officer",
            // the body
            "NervStaffEntity.*");

    /** Of the staff member: never begin, pressing, beginPressGesture or finishTask, the four that belong to a real order. */
    private static final Set<String> STAFF_CALLS = Set.of("work", "workWalk", "endWork", "walkOnly", "atWork", "free", "busy", "greetedWithin", "crew", "isCrew",
            "assign", "station", "stationYaw", "memberId", "getUUID", "setUUID", "getRandom", "isRemoved", "isAlive", "isPassenger", "discard", "position",
            "blockPosition", "getBoundingBox", "getEyePosition", "getX", "getY", "getZ", "getEyeY", "getYRot", "setYRot", "getXRot", "setXRot", "getYHeadRot",
            "setYHeadRot", "setPos", "moveTo", "distanceToSqr", "getNavigation", "getMoveControl", "setNoAi", "setDeltaMovement", "setOnGround");

    /** Of the world: look at blocks and people, make a sound, add a crew extra. No block is set, used, powered or updated. */
    private static final Set<String> WORLD_CALLS = Set.of("players", "getServer", "getWorldPath", "getLevel", "getTickCount", "hasChunkAt", "getBlockState",
            "getEntitiesOfClass", "getEntity", "noCollision", "addFreshEntity", "playSound");
    private static final Set<String> BLOCK_CALLS = Set.of("isAir", "getBlock", "getValue", "is", "getCollisionShape", "isFaceSturdy");

    private static Path classes() throws Exception
    {
        return Path.of(StaffReachR66.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }

    private static ClassNode read(Path file) throws IOException
    {
        var node = new ClassNode();
        new ClassReader(Files.readAllBytes(file)).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    private interface Call
    {
        void on(String owner, String name);
    }

    /** Every method called or handed on as a lambda. */
    private static void calls(MethodNode method, Call call)
    {
        for (var instruction : method.instructions)
        {
            if (instruction instanceof MethodInsnNode m) call.on(m.owner, m.name);
            else if (instruction instanceof InvokeDynamicInsnNode d)
                for (Object argument : d.bsmArgs) if (argument instanceof Handle h) call.on(h.getOwner(), h.getName());
        }
    }

    // ----- the hangar's crew -----

    private static void hangar()
    {
        // The piers as they stand in the world: an open end at both, two side galleries with lamps, a wall between them.
        for (int pier = 0; pier < HangarCrewR66.PIERS.length; pier++)
        {
            int[] box = HangarCrewR66.PIERS[pier];
            StaffWalkR66.Cells cells = new StaffWalkR66.Cells()
            {
                @Override public boolean clear(int x, int y, int z)
                {
                    if (x < box[0] || x > box[2] || z < box[1] || z > box[3]) return false;
                    boolean lamp = (z == 320 || z == 327 || z == 335 || z == 342) && (x == box[2]);
                    return !lamp && (z < 319 || z > 347 || x < box[0] + 2 || x > box[2] - 2);
                }
                @Override public boolean open(int x, int y, int z) { return clear(x, y, z); }
                @Override public boolean floor(int x, int y, int z) { return true; }
            };
            for (int unit : HangarCrewR66.SIDES[pier])
            {
                if (unit < 0) continue;
                int rail = HangarCrewR66.rail(pier, unit);
                that(rail == box[0] || rail == box[2], "pier " + pier + ": the rail row along Unit " + unit + " is the pier's own edge");
                for (int[] post : HangarCrewR66.EXTRAS)
                    if (post[0] == pier) for (int z : HangarCrewR66.PLACES)
                    {
                        var way = HangarCrewR66.way(cells, box, post[1], post[2], rail, z);
                        that(!way.isEmpty() && way.size() < 90 && way.get(way.size() - 1)[0] == rail && way.get(way.size() - 1)[1] == z,
                                "pier " + pier + ": from " + post[1] + ", " + post[2] + " to " + rail + ", " + z);
                    }
            }
        }
        for (int pier = 0; pier < HangarCrewR66.PIERS.length; pier++)
            for (int unit : HangarCrewR66.SIDES[pier])
                for (int z : unit < 0 ? new int[0] : HangarCrewR66.CONSOLES)
                {
                    int rail = HangarCrewR66.rail(pier, unit), out = Integer.signum(HangarCrewR66.BAY[unit] - rail);
                    var keys = HangarCrewR66.keys(new int[] {rail, z}, unit);
                    that(StaffReachR66.reachable(StaffReachR66.local(keys.x - (rail + .5 + out * .6), keys.y - HangarCrewR66.FLOOR, keys.z - z - .5, out > 0 ? -90 : 90)), "hands reach the console at " + rail + ", " + z);
                    that(HangarConsoleBlockR66.unitFrom(new net.minecraft.core.BlockPos(rail + out, HangarCrewR66.FLOOR + 1, z), out > 0 ? net.minecraft.core.Direction.EAST : net.minecraft.core.Direction.WEST) == unit, "and it tells of Unit " + unit);
                }
        that(HangarCrewR66.PLACES.length >= 5 && HangarCrewR66.way(null, HangarCrewR66.PIERS[0], 30, 320, 6, 320).isEmpty(), "nobody leaves his pier");
        that(HangarCrewR66.gathers(LaunchBoardR66.Status.PREPARING) && HangarCrewR66.gathers(LaunchBoardR66.Status.STOWING)
                && !HangarCrewR66.gathers(LaunchBoardR66.Status.STANDBY) && !HangarCrewR66.gathers(LaunchBoardR66.Status.COMBAT), "made ready or brought home, not parked or out");
    }

    private static void forShowOnly() throws Exception
    {
        Path folder = classes().resolve("com/projectseele/world");
        List<Path> own;
        try (var files = Files.list(folder))
        {
            own = files.filter(p -> p.getFileName().toString().matches("(StaffConsoleDirectorR66|HangarCrewR66)(\\$.*)?\\.class")).toList();
        }
        that(own.size() >= 5, "the director's classes are found");
        var refused = new TreeSet<String>();
        for (Path file : own)
        {
            ClassNode node = read(file);
            for (MethodNode method : node.methods)
            {
                calls(method, (owner, name) ->
                {
                    if (!allowed(owner, name)) refused.add(owner + "." + name);
                    else checked++;
                });
                // No field of anybody else's is written either.
                for (var instruction : method.instructions)
                    if (instruction instanceof FieldInsnNode f && (f.getOpcode() == org.objectweb.asm.Opcodes.PUTFIELD || f.getOpcode() == org.objectweb.asm.Opcodes.PUTSTATIC)
                            && !f.owner.startsWith(OWN) && !f.owner.startsWith(HANGAR) && !(f.owner.equals(STAFF) && f.name.equals("yBodyRot"))) refused.add("write " + f.owner + "." + f.name);
            }
        }
        that(refused.isEmpty(), "the console work calls what it is not known to need: " + refused);

        // What it calls on the body touches the body's own shown state and the way-finder, nothing else.
        for (MethodNode method : read(classes().resolve(STAFF + ".class")).methods)
            if (Set.of("work", "workWalk", "endWork", "walkOnly").contains(method.name))
                calls(method, (owner, name) -> that(owner.equals("net/minecraft/network/syncher/SynchedEntityData") || owner.startsWith("java/")
                        || Set.of("getNavigation", "walkOnly", "level", "getGameTime", "immutable").contains(name), "NervStaffEntity." + method.name + " calls " + owner + "." + name));
    }

    private static boolean allowed(String owner, String name)
    {
        String simple = owner.substring(owner.lastIndexOf('/') + 1);
        if (owner.startsWith(OWN) || owner.startsWith("[L" + OWN) || owner.startsWith(HANGAR) || owner.startsWith("java/") || owner.startsWith("com/google/gson/") || owner.startsWith("org/slf4j/")) return true;
        if (owner.equals(STAFF)) return STAFF_CALLS.contains(name);
        if (owner.startsWith("com/projectseele/")) return MOD_CALLS.contains(simple + "." + name) || MOD_CALLS.contains(simple + ".*");
        if (owner.startsWith("net/minecraftforge/")) return Set.of("get", "getServer").contains(name);
        return switch (simple)
        {
            case "ServerLevel", "Level", "MinecraftServer" -> WORLD_CALLS.contains(name);
            case "BlockState" -> BLOCK_CALLS.contains(name);
            case "ServerPlayer", "Player" -> Set.of("distanceToSqr", "isSpectator", "getY").contains(name);
            case "EntityType" -> name.equals("create");
            case "PathNavigation" -> Set.of("createPath", "moveTo", "stop", "isDone", "getPath").contains(name);
            case "MoveControl" -> name.equals("setWantedPosition");
            case "Path" -> Set.of("canReach", "getNode", "getNodeCount", "getNextNodeIndex", "isDone").contains(name);
            case "BlockPos", "Vec3", "AABB", "Mth", "RandomSource", "VoxelShape" -> true;
            default -> false;
        };
    }

    /** Nobody in the mod names the director, and only the renderer and the director look at what it made a body do. */
    private static void nobodyAsks() throws Exception
    {
        var asking = new TreeSet<String>();
        int seen = 0;
        try (var files = Files.walk(classes().resolve("com/projectseele")))
        {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList())
            {
                seen++;
                String name = classes().relativize(file).toString().replace('\\', '/').replace(".class", "");
                if (name.startsWith(OWN)) continue;
                // The hangar's crew is the same kind of show, held to the same list above; nobody may name it either.
                if (name.startsWith(HANGAR)) continue;
                String raw = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
                if (raw.contains(OWN) || raw.contains(HANGAR)) asking.add(name + " names the director");
                if (!raw.contains(STAFF) || name.equals(STAFF) || name.startsWith("com/projectseele/client/render/NervStaffRenderer")) continue;
                for (MethodNode method : read(file).methods)
                    calls(method, (owner, called) ->
                    {
                        if (owner.equals(STAFF) && Set.of("atWork", "free", "gesture", "gestureStart", "greetedWithin", "isCrew", "work", "workWalk", "endWork", "walkOnly", "crew")
                                .contains(called)) asking.add(name + " asks " + called);
                    });
            }
        }
        that(seen > 500, "the mod's classes are found");
        that(asking.isEmpty(), "something depends on the console work: " + asking);
    }
}
