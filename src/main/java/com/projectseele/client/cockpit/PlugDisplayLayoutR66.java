package com.projectseele.client.cockpit;

import java.util.function.IntUnaryOperator;

/**
 * R66: where the plug's display puts its windows, and when it paints them again.
 * <p>
 * The windows are on the plug's wall, not on the screen: a sphere about the pilot's eye, in the plug's own space
 * (CockpitMeshR64's frame: the eye at the origin, looking down -Z, +Y up). The plug turns against the view as the
 * cockpit's parts do: its pitch is a share of the view's pitch (the seat comes up into the view as the pilot looks
 * down), its yaw a share of how far the Unit's body still lags the pilot's look. So a window is laid in the plug's
 * degrees (yaw to the right, elevation up) and seen wherever the plug is.
 * <p>
 * The windows ride the display at half the plug's pitch ({@link #WINDOW_FOLLOW}); the frame's beams and the yokes
 * take all of it. Three bands hold them. The power window, the Unit's window and the comms window stand side by side
 * above the aim: low enough to read at a level look, high enough that the crosshair stays clear of them however the
 * pilot looks from 25 degrees up to 35 degrees down. The warnings stand below the aim, between the yokes. With the cannon's sight
 * down they move onto its housing, above its window, in the view's own space (the housing is fixed to the head).
 * Beyond the ordinary look a window that comes over the aim fades nearly out ({@link #guard}).
 * <p>
 * Pure numbers: PlugDisplayLayoutR66Test lays the windows out at several fields of view and shapes of screen.
 */
public final class PlugDisplayLayoutR66
{
    /** The windows. */
    public static final int POWER = 0, UNIT = 1, COMMS = 2, ALERTS = 3, EJECT = 4, SEQUENCE = 5, COUNT = 6;
    /** Each window's size in interface units (the font's pixels; a row of text is ten): its texture is this times the scale. */
    public static final int[] WIDE = {104, 132, 150, 120, 170, 150}, HIGH = {50, 74, 73, 30, 80, 36};
    /** The degrees of wall one interface unit covers as designed: a row of text is 1.3 degrees, 17.5 pixels at 1080p. */
    public static final float DEGREES_PER_UNIT = .13F;
    /** The windows' sphere (blocks from the eye), in front of the frame's beams; the sight housing's face. */
    public static final float WINDOW_RADIUS = 1.45F, VISOR_DISTANCE = 1.0F;
    /** The aim zone about the crosshair, in the view: half its width and half its height, degrees. */
    public static final float AIM_HALF_WIDE = 13, AIM_HALF_HIGH = 10;
    /** The plug's pitch against the view (radians): REST + COUPLING x the view's pitch, within LOW..HIGH. */
    public static final float PITCH_REST = .10F, PITCH_COUPLING = .34F, PITCH_LOW = -.22F, PITCH_HIGH = .50F;
    /** The plug's yaw against the view: this share of the body's lag behind the pilot's look, at most YAW_MOST degrees. */
    public static final float YAW_SHARE = .3F, YAW_MOST = 10;
    /**
     * How much of the plug's pitch (beyond its rest) the windows follow. They are the display's, not the frame's: they
     * turn with the plug's yaw in full but ride the wall at half its pitch, so that a look at the ground does not push
     * the power countdown off the top of the picture, nor a look at the sky bring it down over the aim so soon.
     */
    public static final float WINDOW_FOLLOW = .5F;
    /** The ordinary look, for which no window may come over the aim: from this far up to this far down (degrees). */
    public static final float ORDINARY_UP = 25, ORDINARY_DOWN = 35;
    /** How little of a window is left over the aim beyond the ordinary look. */
    public static final float GHOST = .16F;

    /** The gap between windows side by side, and the margin they keep from the picture's edges (degrees). */
    private static final float GAP = 2.5F, EDGE = 2F;
    /** The lower edge of the band above the aim and the upper edge of the band below it, as designed (degrees). */
    private static final float ABOVE = 12F, BELOW = -22.5F;

    private PlugDisplayLayoutR66() {}

    /**
     * Where a window is: its left, lower, right and upper edges. On the wall (flat false) they are degrees of the
     * plug's yaw and elevation on the sphere of {@link #WINDOW_RADIUS}; on the sight's housing (flat true) they are
     * tangents of the view's own angles on the plane {@link #VISOR_DISTANCE} ahead of the eye.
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

    /** The windows' pitch for the plug's (radians): {@link #WINDOW_FOLLOW} of the plug's beyond its rest. */
    public static float windowPitch(float framePitch)
    {
        return PITCH_REST + (framePitch - PITCH_REST) * WINDOW_FOLLOW;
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
     * The windows on the wall for a picture of this vertical field of view (degrees) and shape (width over height).
     * A window too wide for a narrow picture makes them all smaller, never off its edges.
     */
    public static Place[] layout(float fov, float aspect)
    {
        double tanHigh = Math.tan(Math.toRadians(fov / 2)), tanWide = tanHigh * aspect;
        float wide = (float) Math.toDegrees(Math.atan(tanWide)) - EDGE;
        float scale = DEGREES_PER_UNIT, gap = GAP;
        float rest = (float) Math.toDegrees(framePitch(0));
        Place[] places = new Place[COUNT];
        for (int attempt = 0; attempt < 40; attempt++)
        {
            float half = WIDE[POWER] * scale / 2;
            float left = -half - gap - WIDE[UNIT] * scale, right = half + gap + WIDE[COMMS] * scale;
            float reach = Math.max(-left, right);
            if (reach > wide) { float shrink = wide / reach; scale *= shrink; gap *= shrink; continue; }
            // The band above the aim, as low as the aim allows; lower where the picture is too short for it.
            float tallest = Math.max(HIGH[POWER], Math.max(HIGH[UNIT], HIGH[COMMS])) * scale;
            float above = ABOVE;
            float roof = (float) Math.toDegrees(Math.atan(tanHigh * .965 * Math.cos(Math.toRadians(reach)))) - rest;
            if (above + tallest > roof) above = roof - tallest;
            places[POWER] = new Place(POWER, -half, above, half, above + HIGH[POWER] * scale, false);
            places[UNIT] = new Place(UNIT, left, above, left + WIDE[UNIT] * scale, above + HIGH[UNIT] * scale, false);
            places[COMMS] = new Place(COMMS, half + gap, above, right, above + HIGH[COMMS] * scale, false);
            places[EJECT] = new Place(EJECT, -WIDE[EJECT] * scale / 2, above, WIDE[EJECT] * scale / 2, above + HIGH[EJECT] * scale, false);
            places[SEQUENCE] = new Place(SEQUENCE, -WIDE[SEQUENCE] * scale / 2, above + 2 * scale, WIDE[SEQUENCE] * scale / 2, above + (2 + HIGH[SEQUENCE]) * scale, false);
            // The band below the aim, between the yokes; higher where the picture is too short for it.
            float below = BELOW, floor = -(float) Math.toDegrees(Math.atan(tanHigh * .965)) - rest;
            if (below - HIGH[ALERTS] * scale < floor) below = floor + HIGH[ALERTS] * scale;
            places[ALERTS] = new Place(ALERTS, -WIDE[ALERTS] * scale / 2, below - HIGH[ALERTS] * scale, WIDE[ALERTS] * scale / 2, below, false);
            // The roof can leave too little room in a very short picture: smaller again until the band is above its floor.
            if (above < below + 4) { scale *= .95F; gap *= .95F; continue; }
            return places;
        }
        return places;
    }

    /**
     * The same windows on the cannon's sight housing, above its window: the power at the right, what is said at the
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
