package com.projectseele.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * R66: the command rooms' console stations, one table for both rooms. The jar's is assets/projectseele/command/
 * staff_stations_r66.json; a command_staff_r66.json in the world's own folder replaces it whole (the same format, read
 * again when it changes), so that a rebuilt deck brings its stations along with its blocks and no code changes.
 * The fields are explained in the jar's file ("format"). No game classes: the check parses the table as the game does.
 */
public final class StaffStationsR66
{
    public static final String SCHEMA = "projectseele.r66.staff-stations.v1";
    public static final String RESOURCE = "/assets/projectseele/command/staff_stations_r66.json";
    public static final String WORLD_FILE = "command_staff_r66.json";

    /**
     * One place. {@code staff} is the roster id of the one who works it; "" for whoever is posted at it. Without
     * {@code feet} it is a post with no console: its holder stays where he stands and presses nothing.
     * {@code sit}: he walks to {@code feet}, the stand beside his seat, and sits down there, his soles at this point.
     * {@code keep}: he is at the console whenever the room is awake, not only while something is going on.
     * {@code own}: the station brings its own operator, who is on no roster; {@code staff} is then his member id.
     */
    public record Station(String id, String staff, String role, double[] feet, float yaw, double[] reach, int[] console,
                          int[] seat, boolean seated, boolean walk, double[] visit, boolean crew, double[] sit, boolean keep, Own own)
    {
        public boolean hasConsole()
        {
            return feet != null && reach != null;
        }
    }

    /**
     * An operator of the table's own: member id (his dialogue profile is his skin's), the name over his head, the
     * skin, and the post he stands at, facing {@code yaw}, while nothing is going on. Never saved, he orders nothing.
     */
    public record Own(String member, String name, String skin, double[] post, float yaw) {}

    /**
     * One room. {@code headquarters}: its numbers are in the S20 frame and take the headquarters' offset; else they
     * are the world's. {@code bounds} {x0,y0,z0,x1,y1,z1} is where its people are looked for, {@code walk}
     * {x0,z0,x1,z1} the cells they may walk on (null: nobody walks), {@code near} how close a player wakes it.
     */
    public record Room(String id, boolean headquarters, double[] bounds, double near, double[] screen, int[] walk, List<Station> stations) {}

    private StaffStationsR66() {}

    public static List<Room> builtIn()
    {
        try (var stream = StaffStationsR66.class.getResourceAsStream(RESOURCE))
        {
            if (stream == null) throw new IllegalStateException("Missing staff station table");
            return parse(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
        }
        catch (IOException error)
        {
            throw new IllegalStateException("Unreadable staff station table", error);
        }
    }

    /** Throws on anything it cannot use: a world's file that is wrong leaves the last good table in force. */
    public static List<Room> parse(JsonObject root)
    {
        require(root.has("schema") && SCHEMA.equals(root.get("schema").getAsString()), "schema");
        var rooms = new ArrayList<Room>();
        var ids = new HashSet<String>();
        for (var raw : root.getAsJsonArray("rooms"))
        {
            var r = raw.getAsJsonObject();
            String id = r.get("id").getAsString(), frame = r.get("frame").getAsString();
            require(ids.add(id) && (frame.equals("s20") || frame.equals("world")), "room " + id);
            var stations = new ArrayList<Station>();
            for (var item : r.getAsJsonArray("stations"))
            {
                var s = item.getAsJsonObject();
                String name = s.get("id").getAsString(), role = s.get("role").getAsString();
                require(ids.add(id + "/" + name) && StaffCuesR66.ROLES.contains(role), "station " + id + "/" + name);
                Own own = null;
                if (s.has("own"))
                {
                    var o = s.getAsJsonObject("own");
                    own = new Own(o.get("member").getAsString(), o.get("name").getAsString(), o.get("skin").getAsString(), numbers(o, "post", 3),
                            o.has("yaw") ? o.get("yaw").getAsFloat() : 0);
                    require(own.member().matches("[a-z0-9_]{1,40}") && own.skin().matches("[a-z0-9_]{1,40}") && !own.name().isBlank()
                            && own.name().length() <= 24 && own.post() != null && ids.add("own:" + own.member()), name + " has no operator of its own to bring");
                    require(!s.has("staff") && !flag(s, "crew"), name + " is held by one person only");
                }
                var station = new Station(name, own != null ? own.member() : s.has("staff") ? s.get("staff").getAsString() : "", role, numbers(s, "feet", 3),
                        s.has("yaw") ? s.get("yaw").getAsFloat() : 0, numbers(s, "reach", 3), whole(s, "console", 3), whole(s, "seat", 3),
                        flag(s, "seated"), flag(s, "walk"), numbers(s, "visit", 3), flag(s, "crew"), numbers(s, "sit", 3), flag(s, "keep"), own);
                require(station.feet() != null || !station.staff().isEmpty(), name + " names neither a place nor a person");
                require(!station.hasConsole() || station.console() != null, name + " has a reach point and no console block");
                require(!station.walk() || station.feet() != null && !station.seated(), name + " cannot walk");
                require(station.sit() == null || station.walk() && station.seat() != null && station.hasConsole(), name + " has no seat to walk to");
                require(station.sit() == null || Math.abs(station.sit()[1] - station.feet()[1]) < 1e-6
                        && Math.hypot(station.sit()[0] - station.feet()[0], station.sit()[2] - station.feet()[2]) <= 1.5, name + " sits too far from where he stands");
                require(!station.keep() || station.walk(), name + " keeps a console he does not walk to");
                // (his post is where he walks from: he needs a console to walk to, on the floor he stands on)
                require(own == null || station.walk() && station.hasConsole() && Math.abs(own.post()[1] - station.feet()[1]) < 1e-6,
                        name + ": an operator of the table's own walks from his post to his console");
                stations.add(station);
            }
            var bounds = numbers(r, "bounds", 6);
            var screen = numbers(r, "screen", 3);
            require(bounds != null && screen != null, id + " needs bounds and a screen");
            rooms.add(new Room(id, frame.equals("s20"), bounds, Math.min(96, r.get("near").getAsDouble()), screen, whole(r, "walk", 4), List.copyOf(stations)));
        }
        require(rooms.size() <= 8 && ids.size() <= 128, "table size");
        return List.copyOf(rooms);
    }

    private static boolean flag(JsonObject row, String name)
    {
        return row.has(name) && row.get(name).getAsBoolean();
    }

    private static double[] numbers(JsonObject row, String name, int count)
    {
        if (!row.has(name)) return null;
        JsonArray list = row.getAsJsonArray(name);
        require(list.size() == count, name);
        double[] out = new double[count];
        for (int i = 0; i < count; i++)
        {
            out[i] = list.get(i).getAsDouble();
            require(Double.isFinite(out[i]) && Math.abs(out[i]) < 3e7, name);
        }
        return out;
    }

    private static int[] whole(JsonObject row, String name, int count)
    {
        double[] values = numbers(row, name, count);
        if (values == null) return null;
        int[] out = new int[count];
        for (int i = 0; i < count; i++) out[i] = (int) Math.floor(values[i]);
        return out;
    }

    private static void require(boolean valid, String what)
    {
        if (!valid) throw new IllegalArgumentException("Staff station table: " + what);
    }
}
