package com.projectseele.client.cockpit;

import java.util.function.IntUnaryOperator;

/**
 * R66: where the plug's display puts its windows, and when it paints them again.
 * <p>
 * The windows are screens on consoles in the cabin (PlugConsolesR66), in the plug's own space (CockpitMeshR64's
 * frame: the eye at the origin, looking down -Z, +Y up). The plug turns against the view as the cockpit's parts do:
 * its pitch is a share of the view's pitch (the seat comes up into the view as the pilot looks down), its yaw a
 * share of how far the Unit's body still lags the pilot's look. The consoles take all of that, as the cage and the
 * yokes do: they are the cabin's. This class has the plug's turn, the rules that keep a readout off the aim (one
 * that comes over it as the pilot looks far up or down fades nearly out, {@link #guard}), the windows on the
 * cannon's sight housing (in the view's own space: the housing is fixed to the head), and when a window is painted.
 * <p>
 * Pure numbers: PlugDisplayLayoutR66Test lays the windows out at several fields of view and shapes of screen.
 */
public final class PlugDisplayLayoutR66
{
    /** The windows. */
    public static final int POWER = 0, UNIT = 1, COMMS = 2, ALERTS = 3, EJECT = 4, SEQUENCE = 5, MAP = 6, COUNT = 7;
    /** Each window's size in interface units (the font's pixels; a row of text is ten): its texture is this times the scale. */
    public static final int[] WIDE = {104, 132, 150, 120, 170, 150, 100}, HIGH = {50, 74, 73, 30, 80, 36, 120};
    /** The degrees of the view one interface unit covers on a console as designed: a row of text is 2 degrees, 27 pixels at 1080p. */
    public static final float DEGREES_PER_UNIT = .20F;
    /** The sight housing's face (blocks from the eye). */
    public static final float VISOR_DISTANCE = 1.0F;
    /** The aim zone about the crosshair, in the view: half its width and half its height, degrees. */
    public static final float AIM_HALF_WIDE = 13, AIM_HALF_HIGH = 10;
    /** The plug's pitch against the view (radians): REST + COUPLING x the view's pitch, within LOW..HIGH. */
    public static final float PITCH_REST = .10F, PITCH_COUPLING = .34F, PITCH_LOW = -.22F, PITCH_HIGH = .50F;
    /** The plug's yaw against the view: this share of the body's lag behind the pilot's look, at most YAW_MOST degrees. */
    public static final float YAW_SHARE = .3F, YAW_MOST = 8;
    /** The ordinary look, for which no window may come over the aim: from this far up to this far down (degrees). */
    public static final float ORDINARY_UP = 25, ORDINARY_DOWN = 35;
    /** How little of a window is left over the aim beyond the ordinary look. */
    public static final float GHOST = .16F;

    private PlugDisplayLayoutR66() {}

    /**
     * Where a window is: its left, lower, right and upper edges. On a console (flat false) they are the degrees of
     * the plug's yaw and elevation its screen lies within; on the sight's housing (flat true) they are tangents of
     * the view's own angles on the plane {@link #VISOR_DISTANCE} ahead of the eye.
     */
    public record Place(int id, float left, float bottom, float right, float top, boolean flat)
    {
        public float wide() { return right - left; }
        public float high() { return top - bottom; }
    }

    /** The plug's pitch for the view's pitch (degrees, down positive as the game has it), radians. */
    public static float framePitch(float viewPitch)
    {
        return Math.max(PITCH_LOW, Math.min(PITCH_HIGH, PITCH_REST + (float) Math.toRadians(viewPitch) * PITCH_COUPLING));
    }

    /** The plug's yaw for the body's lag behind the look (degrees, the look minus the body), radians. */
    public static float frameYaw(float lag)
    {
        float wrapped = lag % 360;
        if (wrapped >= 180) wrapped -= 360;
        if (wrapped < -180) wrapped += 360;
        return (float) Math.toRadians(Math.max(-YAW_MOST, Math.min(YAW_MOST, wrapped * YAW_SHARE)));
    }

    /**
     * The windows on the cannon's sight housing, above its window: the power at the right, what is said at the
     * left, the warnings between them. The sight's window is {@code sightHigh} of the picture's height high (its top
     * at half the rest of it), as PlugCannonSightR64.window lays it.
     */
    public static Place[] visor(float fov, float aspect, float sightHigh)
    {
        float tanHigh = (float) Math.tan(Math.toRadians(fov / 2)), tanWide = tanHigh * aspect;
        float unit = (float) Math.tan(Math.toRadians(DEGREES_PER_UNIT));
        float floor = sightHigh * tanHigh + .012F, roof = tanHigh * .97F, edge = tanWide * .025F;
        // Smaller where the housing's band is too low for the windows' rows.
        unit = Math.min(unit, (roof - floor) / HIGH[POWER]);
        float across = tanWide - edge;
        float powerWide = WIDE[POWER] * unit, commsWide = Math.min(WIDE[COMMS] * unit, across * 2 - powerWide - WIDE[ALERTS] * unit - 4 * edge);
        Place[] places = new Place[COUNT];
        places[POWER] = new Place(POWER, across - powerWide, roof - HIGH[POWER] * unit, across, roof, true);
        places[COMMS] = new Place(COMMS, -across, Math.max(floor, roof - HIGH[COMMS] * unit), -across + Math.max(0, commsWide), roof, true);
        float alertsLeft = places[COMMS].right() + edge, alertsRight = places[POWER].left() - edge;
        float alertsWide = Math.min(WIDE[ALERTS] * unit, Math.max(0, alertsRight - alertsLeft));
        float middle = (alertsLeft + alertsRight) / 2;
        places[ALERTS] = new Place(ALERTS, middle - alertsWide / 2, roof - HIGH[ALERTS] * unit, middle + alertsWide / 2, roof, true);
        return places;
    }

    // ----- seeing the wall from the view -----

    /**
     * A direction in the plug (yaw, elevation, degrees) as the view sees it: its tangents, u to the right and v up,
     * for the plug's pitch and yaw (radians, as {@link #framePitch} and {@link #frameYaw} give them). Null behind
     * the eye.
     */
    public static float[] seen(float yaw, float elevation, float pitch, float frameYaw)
    {
        double y = Math.toRadians(yaw), e = Math.toRadians(elevation);
        double x = Math.cos(e) * Math.sin(y), up = Math.sin(e), z = -Math.cos(e) * Math.cos(y);
        // The plug's yaw first, then its pitch: the cockpit's frame is rotateX(pitch).rotateY(yaw).
        double cy = Math.cos(frameYaw), sy = Math.sin(frameYaw);
        double x1 = x * cy + z * sy, z1 = -x * sy + z * cy;
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        double y2 = up * cp - z1 * sp, z2 = up * sp + z1 * cp;
        if (z2 > -1e-4) return null;
        return new float[]{(float) (x1 / -z2), (float) (y2 / -z2)};
    }

    /** A point of the view (tangents u, v) as a direction in the plug: yaw and elevation, degrees. */
    public static float[] inPlug(float u, float v, float pitch, float frameYaw)
    {
        double length = Math.sqrt(u * u + v * v + 1);
        double x = u / length, up = v / length, z = -1 / length;
        double cp = Math.cos(-pitch), sp = Math.sin(-pitch);
        double y1 = up * cp - z * sp, z1 = up * sp + z * cp;
        double cy = Math.cos(-frameYaw), sy = Math.sin(-frameYaw);
        double x2 = x * cy + z1 * sy, z2 = -x * sy + z1 * cy;
        return new float[]{(float) Math.toDegrees(Math.atan2(x2, -z2)), (float) Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, y1))))};
    }

    /**
     * How far a window on the wall keeps from the aim zone, in tangents of the view: positive outside it, zero or
     * less over it. Flat windows are in the view's own space already.
     */
    public static float clearance(Place place, float pitch, float frameYaw)
    {
        float aimU = (float) Math.tan(Math.toRadians(AIM_HALF_WIDE)), aimV = (float) Math.tan(Math.toRadians(AIM_HALF_HIGH));
        float nearest = Float.MAX_VALUE;
        int across = 12, down = 7;
        for (int i = 0; i <= across; i++)
            for (int k = 0; k <= down; k++)
            {
                float a = place.left + place.wide() * i / across, b = place.bottom + place.high() * k / down;
                float[] at = place.flat ? new float[]{a, b} : seen(a, b, pitch, frameYaw);
                if (at == null) continue;
                float du = Math.abs(at[0]) - aimU, dv = Math.abs(at[1]) - aimV;
                float outside = du > 0 && dv > 0 ? (float) Math.sqrt(du * du + dv * dv) : Math.max(du, dv);
                nearest = Math.min(nearest, outside);
            }
        // The aim zone inside a window larger than it: its middle is under the window.
        if (!place.flat)
        {
            float[] middle = inPlug(0, 0, pitch, frameYaw);
            if (middle[0] > place.left && middle[0] < place.right && middle[1] > place.bottom && middle[1] < place.top) nearest = Math.min(nearest, -1);
        }
        else if (place.left < 0 && place.right > 0 && place.bottom < 0 && place.top > 0) nearest = Math.min(nearest, -1);
        return nearest;
    }

    /** How much of a window is drawn: whole clear of the aim, {@link #GHOST} over it, a soft step between. */
    public static float guard(Place place, float pitch, float frameYaw)
    {
        float step = Math.max(0, Math.min(1, clearance(place, pitch, frameYaw) / .045F));
        return GHOST + (1 - GHOST) * step * step * (3 - 2 * step);
    }

    /** The window is whole in a picture of this field of view and shape, at this pitch and yaw of the plug. */
    public static boolean onPicture(Place place, float fov, float aspect, float pitch, float frameYaw)
    {
        float tanHigh = (float) Math.tan(Math.toRadians(fov / 2)), tanWide = tanHigh * aspect;
        for (int i = 0; i <= 8; i++)
            for (int k = 0; k <= 4; k++)
            {
                float a = place.left + place.wide() * i / 8, b = place.bottom + place.high() * k / 4;
                float[] at = place.flat ? new float[]{a, b} : seen(a, b, pitch, frameYaw);
                if (at == null || Math.abs(at[0]) > tanWide || Math.abs(at[1]) > tanHigh) return false;
            }
        return true;
    }

    // ----- the parts of the cockpit the windows keep off -----

    /**
     * Where the yokes, the hands on them and the forearms are, in the plug's degrees (left, lower, right, upper), and
     * the knees and the seat's front between them. PlugDisplayLayoutR66Test holds every vertex CockpitMeshR64 builds
     * for them, the yokes pushed, pulled and tilted all the way, inside these.
     */
    public static final float[][] PARTS = {{-125, -90, -24, -10}, {24, -90, 125, -10}, {-30, -90, 30, -42}, {-180, -90, 180, -68}};

    /** The window lies on none of the cockpit's parts. */
    public static boolean clearOfParts(Place place)
    {
        if (place.flat) return true;
        for (float[] part : PARTS)
            if (place.left < part[2] && place.right > part[0] && place.bottom < part[3] && place.top > part[1]) return false;
        return true;
    }

    // ----- painting -----

    /**
     * When a window's texture is painted again: when what it shows has changed and it was not painted within the
     * least interval, or, for a window that moves by itself (a line fading, a level running), when the most interval
     * has passed. Nothing changed: never.
     */
    public static final class Throttle
    {
        private final long least, most;
        private long last;
        private int key;
        private boolean painted;

        public Throttle(long leastMillis, long mostMillis)
        {
            this.least = leastMillis;
            this.most = mostMillis;
        }

        public boolean due(long now, int key, boolean moving)
        {
            if (!painted) return true;
            long since = now - last;
            if (since < 0) return true;
            return key != this.key && since >= least || moving && since >= most;
        }

        public void painted(long now, int key)
        {
            this.last = now;
            this.key = key;
            this.painted = true;
        }

        /** Painted again at the next chance whatever it shows (its texture was made anew). */
        public void reset()
        {
            painted = false;
        }

        /** When it was last painted (the least there is while it never was). */
        public long last()
        {
            return painted ? last : Long.MIN_VALUE;
        }
    }

    /**
     * R66: which of the windows due a repaint are painted this frame, at most {@code most} of them: the one that
     * waited longest first (the wall's order among equals). In the wall's order the power and the Unit, whose figures
     * move every frame, took both turns of every frame at a launch's frame rate and the comms window never had one.
     *
     * @param due  the window wants painting
     * @param last when each window was last painted (Throttle.last)
     */
    public static int[] turns(boolean[] due, long[] last, int most)
    {
        int[] order = new int[Math.min(most, due.length)];
        boolean[] taken = new boolean[due.length];
        int count = 0;
        while (count < order.length)
        {
            int pick = -1;
            for (int id = 0; id < due.length; id++)
                if (due[id] && !taken[id] && (pick < 0 || last[id] < last[pick])) pick = id;
            if (pick < 0) break;
            taken[pick] = true;
            order[count++] = pick;
        }
        return java.util.Arrays.copyOf(order, count);
    }

    /**
     * The texture's scale for a picture this many pixels high: one interface unit to so many texels, 1 to 4, at least
     * as many texels as the window covers pixels (so that the text is never blurred up).
     */
    public static int scale(int pixelsHigh, float fov)
    {
        double pixelsPerDegree = pixelsHigh / 2.0 / Math.tan(Math.toRadians(fov / 2)) * Math.PI / 180;
        return (int) Math.max(1, Math.min(4, Math.ceil(DEGREES_PER_UNIT * pixelsPerDegree - .05)));
    }

    /** As much of a line as fits so wide, cut with an ellipsis where it does not. */
    public static String fit(String text, int width, IntUnaryOperator advance)
    {
        int taken = 0;
        for (int i = 0; i < text.length(); i++) taken += advance.applyAsInt(text.charAt(i));
        if (taken <= width) return text;
        int room = width - advance.applyAsInt('…'), count = 0;
        taken = 0;
        while (count < text.length())
        {
            int next = advance.applyAsInt(text.charAt(count));
            if (taken + next > room) break;
            taken += next;
            count++;
        }
        return room <= 0 ? "" : text.substring(0, count).stripTrailing() + "…";
    }
}
