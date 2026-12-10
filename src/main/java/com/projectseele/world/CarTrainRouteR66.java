package com.projectseele.world;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * The episode-1 car train (R66), pure part: the world-root route file, the rail polyline and the level deck on it,
 * the trip's speed curve, the station buttons and what a press means. No Minecraft types, so the checks run without
 * the game; the server and every client compute the same deck pose from the same distance along the rail.
 *
 * Distances: s is measured in 3D along the rail-top centreline from its first point (the surface station's far end).
 * The deck is a rigid level rectangle, so its two ends lie half its length away horizontally, not along the rail;
 * h is the horizontal distance along the same line. The deck top is the highest rail point under the deck plus
 * above_rail: on a descending track that is the rail under the uphill end, as the route file describes.
 */
public final class CarTrainRouteR66
{
    public static final String FILE = "car_train_r66.json";
    public static final int SCHEMA = 1;
    public static final int MAX_POINTS = 4096;
    public static final String SURFACE = "surface";
    public static final String GEOFRONT = "geofront";

    public record Deck(double width, double length, double aboveRail) {}
    public record Station(String name, double s, int buttonX, int buttonY, int buttonZ) {}

    /** A deck pose: centre of the deck top and the horizontal unit direction of increasing s. */
    public record Pose(double x, double y, double z, double fx, double fz, double s)
    {
        /** Minecraft yaw of the +s direction (yaw 0 faces +z). */
        public float yaw()
        {
            return (float) Math.toDegrees(Math.atan2(-fx, fz));
        }

        // Lateral axis l = (-fz, fx): the deck's local frame is (lateral, up, along).
        public double worldX(double lateral, double along)
        {
            return x - fz * lateral + fx * along;
        }

        public double worldZ(double lateral, double along)
        {
            return z + fx * lateral + fz * along;
        }

        public double lateralOf(double wx, double wz)
        {
            return -(wx - x) * fz + (wz - z) * fx;
        }

        public double alongOf(double wx, double wz)
        {
            return (wx - x) * fx + (wz - z) * fz;
        }
    }

    private final String dimension;
    private final double[] px, py, pz;
    private final double[] cs, ch;
    private final Deck deck;
    private final double speed;
    private final Station[] stations;

    private CarTrainRouteR66(String dimension, double[] px, double[] py, double[] pz, Deck deck, double speed, Station[] stations)
    {
        this.dimension = dimension;
        this.px = px;
        this.py = py;
        this.pz = pz;
        this.deck = deck;
        this.speed = speed;
        this.stations = stations;
        int n = px.length;
        cs = new double[n];
        ch = new double[n];
        for (int i = 1; i < n; i++)
        {
            double dx = px[i] - px[i - 1], dy = py[i] - py[i - 1], dz = pz[i] - pz[i - 1];
            ch[i] = ch[i - 1] + Math.sqrt(dx * dx + dz * dz);
            cs[i] = cs[i - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    /** Reads the world-root file; anything unusable is an IllegalArgumentException naming the field. */
    public static CarTrainRouteR66 parse(JsonObject root)
    {
        if (root == null || !root.has("schema") || root.get("schema").getAsInt() != SCHEMA)
            throw new IllegalArgumentException("schema must be " + SCHEMA);
        String dimension = text(root, "dimension");
        JsonArray rail = array(root, "rail");
        if (rail.size() > MAX_POINTS) throw new IllegalArgumentException("rail has more than " + MAX_POINTS + " points");
        double[][] points = new double[rail.size()][];
        for (int i = 0; i < points.length; i++) points[i] = triple(rail.get(i), "rail[" + i + "]");
        JsonObject deckJson = root.has("deck") && root.get("deck").isJsonObject() ? root.getAsJsonObject("deck") : null;
        if (deckJson == null) throw new IllegalArgumentException("deck missing");
        Deck deck = new Deck(number(deckJson, "width"), number(deckJson, "length"), number(deckJson, "above_rail"));
        double speed = number(root, "speed");
        JsonArray list = array(root, "stations");
        List<Station> stations = new ArrayList<>();
        for (int i = 0; i < list.size(); i++)
        {
            if (!list.get(i).isJsonObject()) throw new IllegalArgumentException("stations[" + i + "] is not an object");
            JsonObject st = list.get(i).getAsJsonObject();
            double[] button = triple(st.get("button"), "stations[" + i + "].button");
            for (double v : button)
                if (v != Math.rint(v)) throw new IllegalArgumentException("stations[" + i + "].button must be whole block coordinates");
            stations.add(new Station(text(st, "name"), number(st, "s"), (int) button[0], (int) button[1], (int) button[2]));
        }
        return of(dimension, points, deck, speed, stations);
    }

    /** Builds and checks a route; the network decoder uses this too, so a client accepts only what a server could. */
    public static CarTrainRouteR66 of(String dimension, double[][] rail, Deck deck, double speed, List<Station> stations)
    {
        if (dimension == null || dimension.isBlank() || dimension.indexOf(':') < 0) throw new IllegalArgumentException("dimension must be namespace:path");
        if (rail == null || rail.length < 2 || rail.length > MAX_POINTS) throw new IllegalArgumentException("rail needs 2.." + MAX_POINTS + " points");
        List<double[]> kept = new ArrayList<>();
        for (double[] p : rail)
        {
            if (p == null || p.length != 3 || !finite(p[0]) || !finite(p[1]) || !finite(p[2]) || Math.abs(p[0]) > 3.0e7 || Math.abs(p[2]) > 3.0e7 || Math.abs(p[1]) > 4096)
                throw new IllegalArgumentException("rail point outside the world");
            // Repeated points carry no direction; dropping them keeps every segment usable.
            double[] last = kept.isEmpty() ? null : kept.get(kept.size() - 1);
            if (last == null || Math.abs(last[0] - p[0]) + Math.abs(last[1] - p[1]) + Math.abs(last[2] - p[2]) > 1e-6) kept.add(p.clone());
        }
        if (kept.size() < 2) throw new IllegalArgumentException("rail has fewer than two distinct points");
        if (deck == null || !finite(deck.width()) || !finite(deck.length()) || !finite(deck.aboveRail())
                || deck.width() < 1 || deck.width() > 64 || deck.length() < 1 || deck.length() > 64 || deck.aboveRail() < 0 || deck.aboveRail() > 32)
            throw new IllegalArgumentException("deck width/length must be 1..64 and above_rail 0..32");
        if (!finite(speed) || speed <= 0 || speed > 50) throw new IllegalArgumentException("speed must be in (0, 50] blocks per second");
        int n = kept.size();
        double[] px = new double[n], py = new double[n], pz = new double[n];
        for (int i = 0; i < n; i++)
        {
            px[i] = kept.get(i)[0];
            py[i] = kept.get(i)[1];
            pz[i] = kept.get(i)[2];
        }
        Station[] ordered = new Station[2];
        if (stations == null || stations.size() != 2) throw new IllegalArgumentException("exactly two stations required: surface and geofront");
        for (Station st : stations)
        {
            int index = SURFACE.equals(st.name()) ? 0 : GEOFRONT.equals(st.name()) ? 1 : -1;
            if (index < 0) throw new IllegalArgumentException("unknown station " + st.name());
            if (ordered[index] != null) throw new IllegalArgumentException("station " + st.name() + " listed twice");
            ordered[index] = st;
        }
        var route = new CarTrainRouteR66(dimension, px, py, pz, deck, speed, ordered);
        if (route.horizontalLength() <= deck.length()) throw new IllegalArgumentException("rail is shorter than the deck");
        for (Station st : ordered)
            if (!finite(st.s()) || st.s() < 0 || st.s() > route.length()) throw new IllegalArgumentException("station " + st.name() + " s outside 0.." + route.length());
        if (Math.abs(ordered[0].s() - ordered[1].s()) < 1) throw new IllegalArgumentException("the two stations stop at the same place");
        return route;
    }

    public String dimension()
    {
        return dimension;
    }

    public Deck deck()
    {
        return deck;
    }

    public double speed()
    {
        return speed;
    }

    /** 0 = surface, 1 = geofront. */
    public Station station(int index)
    {
        return stations[index];
    }

    public int pointCount()
    {
        return px.length;
    }

    public double[] railPoint(int index)
    {
        return new double[] {px[index], py[index], pz[index]};
    }

    public double length()
    {
        return cs[cs.length - 1];
    }

    public double horizontalLength()
    {
        return ch[ch.length - 1];
    }

    /** +1 when the rail ends lower than it starts (the normal surface-to-GeoFront route), else -1. */
    public int downhillSign()
    {
        return py[py.length - 1] <= py[0] ? 1 : -1;
    }

    /** The station whose stop lies within tolerance of s, or -1. */
    public int stationAt(double s, double tolerance)
    {
        for (int i = 0; i < 2; i++) if (Math.abs(stations[i].s() - s) <= tolerance) return i;
        return -1;
    }

    private int segmentByS(double s)
    {
        int lo = 0, hi = cs.length - 2;
        while (lo < hi)
        {
            int mid = (lo + hi + 1) >>> 1;
            if (cs[mid] <= s) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    private int segmentByH(double h)
    {
        int lo = 0, hi = ch.length - 2;
        while (lo < hi)
        {
            int mid = (lo + hi + 1) >>> 1;
            if (ch[mid] <= h) lo = mid;
            else hi = mid - 1;
        }
        // A vertical piece has no horizontal extent; the next piece with one carries h.
        while (lo < ch.length - 2 && ch[lo + 1] - ch[lo] <= 1e-9) lo++;
        return lo;
    }

    /** The rail point at distance s (clamped to the rail). */
    public double[] point(double s)
    {
        s = clamp(s, 0, length());
        int i = segmentByS(s);
        double span = cs[i + 1] - cs[i];
        double t = span <= 0 ? 0 : (s - cs[i]) / span;
        return new double[] {lerp(t, px[i], px[i + 1]), lerp(t, py[i], py[i + 1]), lerp(t, pz[i], pz[i + 1])};
    }

    public double horizontalAt(double s)
    {
        s = clamp(s, 0, length());
        int i = segmentByS(s);
        double span = cs[i + 1] - cs[i];
        double t = span <= 0 ? 0 : (s - cs[i]) / span;
        return lerp(t, ch[i], ch[i + 1]);
    }

    /** The rail point at horizontal distance h; beyond either end the end point (the track is taken as level there). */
    public double[] pointAtHorizontal(double h)
    {
        if (h <= 0) return new double[] {px[0], py[0], pz[0]};
        if (h >= horizontalLength())
        {
            int last = px.length - 1;
            return new double[] {px[last], py[last], pz[last]};
        }
        int i = segmentByH(h);
        double span = ch[i + 1] - ch[i];
        double t = span <= 0 ? 0 : (h - ch[i]) / span;
        return new double[] {lerp(t, px[i], px[i + 1]), lerp(t, py[i], py[i + 1]), lerp(t, pz[i], pz[i + 1])};
    }

    public double railYAtHorizontal(double h)
    {
        return pointAtHorizontal(h)[1];
    }

    /** Highest rail point between horizontal distances a and b, including any bend between them. */
    public double maxRailY(double a, double b)
    {
        double top = Math.max(railYAtHorizontal(a), railYAtHorizontal(b));
        for (int i = 0; i < ch.length; i++) if (ch[i] > a && ch[i] < b) top = Math.max(top, py[i]);
        return top;
    }

    public double minRailY(double a, double b)
    {
        double low = Math.min(railYAtHorizontal(a), railYAtHorizontal(b));
        for (int i = 0; i < ch.length; i++) if (ch[i] > a && ch[i] < b) low = Math.min(low, py[i]);
        return low;
    }

    public double deckTop(double s)
    {
        double h = horizontalAt(s), half = deck.length() / 2;
        return maxRailY(h - half, h + half) + deck.aboveRail();
    }

    public Pose pose(double s)
    {
        s = clamp(s, 0, length());
        double h = horizontalAt(s), half = deck.length() / 2;
        double[] centre = point(s);
        double[] a = pointAtHorizontal(h - half), b = pointAtHorizontal(h + half);
        double dx = b[0] - a[0], dz = b[2] - a[2], norm = Math.sqrt(dx * dx + dz * dz);
        if (norm < 1e-6)
        {
            int last = px.length - 1;
            dx = px[last] - px[0];
            dz = pz[last] - pz[0];
            norm = Math.max(1e-9, Math.sqrt(dx * dx + dz * dz));
        }
        return new Pose(centre[0], deckTop(s), centre[2], dx / norm, dz / norm, s);
    }

    /** Height of the support frame from the rail up to the deck top, at a point `along` from the deck centre. */
    public double frameHeight(double s, double along)
    {
        return deckTop(s) - railYAtHorizontal(horizontalAt(s) + along);
    }

    /** Deck top over the lowest rail under the deck: the frame's tallest leg. */
    public double maxFrameHeight(double s)
    {
        double h = horizontalAt(s), half = deck.length() / 2;
        return deckTop(s) - minRailY(h - half, h + half);
    }

    public JsonObject toJson()
    {
        JsonObject root = new JsonObject();
        root.addProperty("schema", SCHEMA);
        root.addProperty("dimension", dimension);
        JsonArray rail = new JsonArray();
        for (int i = 0; i < px.length; i++)
        {
            JsonArray p = new JsonArray();
            p.add(px[i]);
            p.add(py[i]);
            p.add(pz[i]);
            rail.add(p);
        }
        root.add("rail", rail);
        JsonObject d = new JsonObject();
        d.addProperty("width", deck.width());
        d.addProperty("length", deck.length());
        d.addProperty("above_rail", deck.aboveRail());
        root.add("deck", d);
        root.addProperty("speed", speed);
        JsonArray list = new JsonArray();
        for (Station st : stations)
        {
            JsonObject o = new JsonObject();
            o.addProperty("name", st.name());
            o.addProperty("s", st.s());
            JsonArray button = new JsonArray();
            button.add(st.buttonX());
            button.add(st.buttonY());
            button.add(st.buttonZ());
            o.add("button", button);
            list.add(o);
        }
        root.add("stations", list);
        return root;
    }

    /**
     * The trip's speed curve: half-cosine ramps of `ramp` seconds up to `speed` and back down, cruising between.
     * A trip too short to reach full speed is two ramps at the speed that covers it.
     */
    public static final class Motion
    {
        private Motion()
        {
        }

        private static double peak(double distance, double speed, double ramp)
        {
            return distance >= speed * ramp ? speed : distance / ramp;
        }

        public static double duration(double distance, double speed, double ramp)
        {
            if (distance <= 0) return 0;
            double v = peak(distance, speed, ramp);
            return 2 * ramp + (distance - v * ramp) / v;
        }

        public static int durationTicks(double distance, double speed, double ramp)
        {
            return (int) Math.ceil(duration(distance, speed, ramp) * 20 - 1e-9);
        }

        private static double ramped(double t, double v, double ramp)
        {
            return v * (t / 2 - ramp / (2 * Math.PI) * Math.sin(Math.PI * t / ramp));
        }

        public static double distanceAt(double t, double distance, double speed, double ramp)
        {
            if (distance <= 0 || t <= 0) return 0;
            double total = duration(distance, speed, ramp);
            if (t >= total) return distance;
            double v = peak(distance, speed, ramp);
            if (t > total - ramp) return distance - ramped(total - t, v, ramp);
            if (t < ramp) return ramped(t, v, ramp);
            return v * ramp / 2 + v * (t - ramp);
        }

        public static double speedAt(double t, double distance, double speed, double ramp)
        {
            if (distance <= 0 || t <= 0) return 0;
            double total = duration(distance, speed, ramp);
            if (t >= total) return 0;
            double v = peak(distance, speed, ramp);
            double edge = Math.min(t, total - t);
            return edge < ramp ? v * (1 - Math.cos(Math.PI * edge / ramp)) / 2 : v;
        }
    }

    /** A station button read once a tick: a press is the tick it turns powered after having been seen unpowered. */
    public static final class ButtonEdge
    {
        private boolean seen;
        private boolean last;

        /** Feed the powered state; true on the press edge. The first reading only primes, so a held button never fires on load. */
        public boolean update(boolean powered)
        {
            boolean press = seen && powered && !last;
            seen = true;
            last = powered;
            return press;
        }

        public void forget()
        {
            seen = false;
        }
    }

    public enum Order
    {
        IGNORE, DEPART, CALL
    }

    /**
     * What a press at station `pressed` means. Pressed where the deck waits: it leaves for the other station.
     * Pressed at the other station (or while it stands between stations): it comes to the caller. Busy: ignored.
     */
    public static Order onPress(boolean idle, int at, int pressed)
    {
        if (!idle || pressed < 0 || pressed > 1) return Order.IGNORE;
        return pressed == at ? Order.DEPART : Order.CALL;
    }

    /** Station the deck travels to for an order. */
    public static int target(Order order, int at, int pressed)
    {
        return switch (order)
        {
            case DEPART -> 1 - at;
            case CALL -> pressed;
            case IGNORE -> -1;
        };
    }

    private static String text(JsonObject o, String key)
    {
        if (!o.has(key) || !o.get(key).isJsonPrimitive()) throw new IllegalArgumentException(key + " missing");
        return o.get(key).getAsString();
    }

    private static double number(JsonObject o, String key)
    {
        if (!o.has(key) || !o.get(key).isJsonPrimitive() || !o.get(key).getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(key + " must be a number");
        double v = o.get(key).getAsDouble();
        if (!finite(v)) throw new IllegalArgumentException(key + " must be finite");
        return v;
    }

    private static JsonArray array(JsonObject o, String key)
    {
        if (!o.has(key) || !o.get(key).isJsonArray()) throw new IllegalArgumentException(key + " must be an array");
        return o.getAsJsonArray(key);
    }

    private static double[] triple(JsonElement e, String where)
    {
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() != 3) throw new IllegalArgumentException(where + " must be [x,y,z]");
        JsonArray a = e.getAsJsonArray();
        double[] out = new double[3];
        for (int i = 0; i < 3; i++)
        {
            if (!a.get(i).isJsonPrimitive() || !a.get(i).getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException(where + " must hold numbers");
            out[i] = a.get(i).getAsDouble();
        }
        return out;
    }

    private static boolean finite(double v)
    {
        return !Double.isNaN(v) && !Double.isInfinite(v);
    }

    private static double clamp(double v, double lo, double hi)
    {
        return v < lo ? lo : v > hi ? hi : v;
    }

    private static double lerp(double t, double a, double b)
    {
        return a + (b - a) * t;
    }
}
