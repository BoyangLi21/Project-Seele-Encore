package com.projectseele.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * R66: the rebuilt command bridge's blocks as tools/build_command_deck_r66.py drew them: for each block its outline,
 * what bodies meet, and its keys. One table (assets/projectseele/command/deck_parts_r66.json) written with the
 * models, so a key is pressed exactly where it is drawn.
 * <p>
 * Numbers are sixteenths in the block's authored frame: the operator at z &lt; 0 looking towards +z, the outer side at
 * z = 16. A block faces the way its outer side points; {@code turns} 0..3 are quarter turns clockwise seen from
 * above (south, west, north, east), as the block state turns the model. No game classes: DeckPartsR66Test reads the
 * table as the game does.
 */
public final class DeckPartsR66
{
    public static final String SCHEMA = "projectseele.r66.deck-parts.v1";
    public static final String RESOURCE = "/assets/projectseele/command/deck_parts_r66.json";

    /**
     * One key. {@code pressed} is what the block's PRESSED becomes while it is down. Its box lies in the authored
     * frame before {@code turn} (degrees about {@code axis} through {@code pivot}: the sloped panel) and
     * {@code whole} (degrees about the cell's upright centre line: a 45 degree unit).
     */
    public record Control(String id, int pressed, double[] box, char axis, double turn, double[] pivot, double whole) {}

    /** One block. {@code open}: the shapes a gate has when open. */
    public record Part(String name, String kind, String role, int unit, List<double[]> outline, List<double[]> collision,
                       List<double[]> outlineOpen, List<double[]> collisionOpen, List<Control> controls)
    {
        public Control control(String id)
        {
            for (Control control : controls) if (control.id().equals(id)) return control;
            return null;
        }

        public Control controlFor(int pressed)
        {
            for (Control control : controls) if (control.pressed() == pressed) return control;
            return null;
        }
    }

    private static Map<String, Part> parts;

    private DeckPartsR66() {}

    public static synchronized Map<String, Part> all()
    {
        if (parts == null)
        {
            try (var stream = DeckPartsR66.class.getResourceAsStream(RESOURCE))
            {
                if (stream == null) throw new IllegalStateException("Missing command deck parts table");
                parts = parse(JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject());
            }
            catch (IOException error)
            {
                throw new IllegalStateException("Unreadable command deck parts table", error);
            }
        }
        return parts;
    }

    /** A block's part by its registry path (deck_recover_00); a block without keys or shapes of its own has none. */
    public static Part part(String name)
    {
        return all().get(name);
    }

    public static Map<String, Part> parse(JsonObject root)
    {
        require(root.has("schema") && SCHEMA.equals(root.get("schema").getAsString()), "schema");
        var out = new HashMap<String, Part>();
        for (var entry : root.getAsJsonObject("parts").entrySet())
        {
            JsonObject p = entry.getValue().getAsJsonObject();
            var controls = new ArrayList<Control>();
            for (var raw : p.getAsJsonArray("controls"))
            {
                JsonObject c = raw.getAsJsonObject();
                char axis = 0;
                double turn = 0;
                double[] pivot = null;
                if (c.has("turn"))
                {
                    JsonArray t = c.getAsJsonArray("turn");
                    axis = t.get(0).getAsString().charAt(0);
                    turn = t.get(1).getAsDouble();
                    pivot = numbers(t.get(2).getAsJsonArray(), 3);
                    require(axis == 'x' || axis == 'y' || axis == 'z', entry.getKey() + " turn axis");
                }
                int pressed = c.get("pressed").getAsInt();
                require(pressed >= 1 && pressed <= 3, entry.getKey() + " pressed");
                controls.add(new Control(c.get("id").getAsString(), pressed, numbers(c.getAsJsonArray("box"), 6), axis, turn, pivot,
                        c.has("whole") ? c.get("whole").getAsDouble() : 0));
            }
            out.put(entry.getKey(), new Part(entry.getKey(), p.get("kind").getAsString(), p.has("role") ? p.get("role").getAsString() : "",
                    p.has("unit") ? p.get("unit").getAsInt() : -1, boxes(p, "outline"), boxes(p, "collision"),
                    p.has("outline_open") ? boxes(p, "outline_open") : null, p.has("collision_open") ? boxes(p, "collision_open") : null,
                    List.copyOf(controls)));
        }
        return Map.copyOf(out);
    }

    /** An authored box {x0,y0,z0,x1,y1,z1} as it lies in the cell after the block's quarter turns, in sixteenths. */
    public static double[] turned(double[] box, int turns)
    {
        double[] a = quarter(box[0], box[2], turns), b = quarter(box[3], box[5], turns);
        return new double[] {Math.min(a[0], b[0]), box[1], Math.min(a[1], b[1]), Math.max(a[0], b[0]), box[4], Math.max(a[1], b[1])};
    }

    /** The middle of a key's top, in blocks from the cell's low corner: where a fingertip lands. */
    public static double[] point(Control control, int turns)
    {
        double[] b = control.box();
        return toCell(control, new double[] {(b[0] + b[3]) / 2, b[4], (b[2] + b[5]) / 2}, turns);
    }

    /** The eight corners of a key's box, in blocks from the cell's low corner; corner i takes the high side on axis k when bit k of i is set. */
    public static double[][] corners(Control control, int turns)
    {
        double[] b = control.box();
        double[][] out = new double[8][];
        for (int i = 0; i < 8; i++)
            out[i] = toCell(control, new double[] {b[(i & 1) == 0 ? 0 : 3], b[(i & 2) == 0 ? 1 : 4], b[(i & 4) == 0 ? 2 : 5]}, turns);
        return out;
    }

    /**
     * The key a line of sight meets first, or null. {@code eye} and {@code look} are in blocks from the cell's low
     * corner; a key counts {@code margin} sixteenths larger than drawn, so its edge need not be hit exactly.
     */
    public static Control pick(Part part, int turns, double[] eye, double[] look, double reach, double margin)
    {
        Control best = null;
        double nearest = reach * 16;
        for (Control control : part.controls())
        {
            double[] from = fromCell(control, new double[] {eye[0] * 16, eye[1] * 16, eye[2] * 16}, turns, true);
            double[] way = fromCell(control, look, turns, false);
            double t = enter(control.box(), from, way, margin);
            if (t >= 0 && t < nearest)
            {
                nearest = t;
                best = control;
            }
        }
        return best;
    }

    /** Where a ray enters a box (in the ray's own units of its direction's length), or -1. */
    private static double enter(double[] box, double[] from, double[] way, double margin)
    {
        double near = 0, far = Double.MAX_VALUE;
        for (int k = 0; k < 3; k++)
        {
            double lo = box[k] - margin, hi = box[k + 3] + margin;
            if (Math.abs(way[k]) < 1e-9)
            {
                if (from[k] < lo || from[k] > hi) return -1;
                continue;
            }
            double a = (lo - from[k]) / way[k], b = (hi - from[k]) / way[k];
            near = Math.max(near, Math.min(a, b));
            far = Math.min(far, Math.max(a, b));
            if (near > far) return -1;
        }
        return near;
    }

    private static double[] toCell(Control control, double[] p, int turns)
    {
        if (control.axis() != 0) p = about(p, control.axis(), control.turn(), control.pivot(), true);
        if (control.whole() != 0) p = about(p, 'y', control.whole(), CENTRE, true);
        double[] q = quarter(p[0], p[2], turns);
        return new double[] {q[0] / 16, p[1] / 16, q[1] / 16};
    }

    /** The other way: a point (or, with {@code point} false, a direction) of the cell into a key's own frame. */
    private static double[] fromCell(Control control, double[] p, int turns, boolean point)
    {
        double[] q = point ? quarter(p[0], p[2], (4 - turns) % 4) : spin(p[0], p[2], (4 - turns) % 4);
        p = new double[] {q[0], p[1], q[1]};
        if (control.whole() != 0) p = about(p, 'y', -control.whole(), CENTRE, point);
        if (control.axis() != 0) p = about(p, control.axis(), -control.turn(), control.pivot(), point);
        return p;
    }

    private static final double[] CENTRE = {8, 8, 8};

    /** A quarter turn clockwise seen from above about the cell's centre, {@code turns} times: south to west to north to east. */
    private static double[] quarter(double x, double z, int turns)
    {
        double[] d = spin(x - 8, z - 8, turns);
        return new double[] {d[0] + 8, d[1] + 8};
    }

    private static double[] spin(double x, double z, int turns)
    {
        for (int i = 0; i < turns; i++)
        {
            double keep = x;
            x = -z;
            z = keep;
        }
        return new double[] {x, z};
    }

    /** The game's element rotation: right-handed, {@code degrees} about {@code axis} through {@code pivot}. */
    private static double[] about(double[] p, char axis, double degrees, double[] pivot, boolean point)
    {
        double c = Math.cos(Math.toRadians(degrees)), s = Math.sin(Math.toRadians(degrees));
        double x = p[0] - (point ? pivot[0] : 0), y = p[1] - (point ? pivot[1] : 0), z = p[2] - (point ? pivot[2] : 0);
        double[] r = switch (axis)
        {
            case 'x' -> new double[] {x, c * y - s * z, s * y + c * z};
            case 'y' -> new double[] {c * x + s * z, y, -s * x + c * z};
            default -> new double[] {c * x - s * y, s * x + c * y, z};
        };
        return point ? new double[] {r[0] + pivot[0], r[1] + pivot[1], r[2] + pivot[2]} : r;
    }

    private static List<double[]> boxes(JsonObject row, String name)
    {
        var out = new ArrayList<double[]>();
        for (var box : row.getAsJsonArray(name)) out.add(numbers(box.getAsJsonArray(), 6));
        return List.copyOf(out);
    }

    private static double[] numbers(JsonArray list, int count)
    {
        require(list.size() == count, "a list of " + count);
        double[] out = new double[count];
        for (int i = 0; i < count; i++)
        {
            out[i] = list.get(i).getAsDouble();
            require(Double.isFinite(out[i]) && Math.abs(out[i]) <= 64, "number");
        }
        return out;
    }

    private static void require(boolean valid, String what)
    {
        if (!valid) throw new IllegalArgumentException("Command deck parts table: " + what);
    }

    /**
     * Which lamp of a recovery strip a Unit's route phase lights: 1 BAY in its bay, 2 RTN on the way back and being
     * put away, 3 HLD held for service, a fault or a cancelled sortie; 0 none (it is out, or on its way out).
     */
    public static int recoverLamp(String phase)
    {
        return switch (phase)
        {
            case "PARKED" -> 1;
            case "DESCENDING", "TO_HANGAR", "FILLING" -> 2;
            case "SERVICE_HOLD", "PLUG_FAULT", "CANCELLED" -> 3;
            default -> 0;
        };
    }

    /** The same for a launch strip: 1 RDY parked or on the launch pad, 2 LCH being made ready and carried out, 3 OUT deployed. */
    public static int launchLamp(String phase)
    {
        return switch (phase)
        {
            case "PARKED", "SILO_READY" -> 1;
            case "BRIDGE_RETRACTING", "PLUG_INSERTING", "PLUG_LOCKING", "DRAINING", "TO_SILO" -> 2;
            case "DEPLOYED" -> 3;
            default -> 0;
        };
    }
}
