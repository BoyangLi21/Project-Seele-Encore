package com.projectseele.client.cockpit;

import java.util.function.IntUnaryOperator;

import org.joml.Vector3f;

/** Display mounts in seat space, sight housing and texture refresh policy. */
public final class PlugDisplayLayoutR66
{
    /** The windows. */
    public static final int POWER = 0, UNIT = 1, COMMS = 2, ALERTS = 3, EJECT = 4, SEQUENCE = 5, COUNT = 6;
    /** Each window's size in interface units (the font's pixels; a row of text is ten): its texture is this times the scale. */
    public static final int[] WIDE = {104, 132, 150, 120, 170, 150}, HIGH = {50, 74, 73, 30, 80, 36};
    public static final float VISOR_DISTANCE = 1F;
    /** The aim zone about the crosshair, in the view: half its width and half its height, degrees. */
    public static final float AIM_HALF_WIDE = 13, AIM_HALF_HIGH = 10;
    /** The plug's pitch against the view (radians): REST + COUPLING x the view's pitch, within LOW..HIGH. */
    public static final float PITCH_REST = .10F, PITCH_COUPLING = .34F, PITCH_LOW = -.22F, PITCH_HIGH = .50F;
    /** The plug's yaw against the view: this share of the body's lag behind the pilot's look, at most YAW_MOST degrees. */
    public static final float YAW_SHARE = .3F, YAW_MOST = 10;
    private PlugDisplayLayoutR66() {}

    /** Bounds are in tangents at neutral pitch. Side consoles turn inward and both rows lean toward the seat. */
    public static final class Place
    {
        private final int id;
        private final boolean flat;
        private final float left, bottom, right, top;
        private final Vector3f origin, across, down, normal;

        Place(int id, float left, float bottom, float right, float top, boolean flat)
        {
            this.id = id;
            this.left = left;
            this.bottom = bottom;
            this.right = right;
            this.top = top;
            this.flat = flat;
            float cx = (left + right) * .5F, cy = (bottom + top) * .5F;
            float depth = flat ? VISOR_DISTANCE : id == POWER || id == SEQUENCE || id == EJECT ? .93F : .82F;
            float bank = flat ? 0 : Math.signum(cx) * .31F;
            float tilt = flat ? 0 : Math.signum(cy) * .32F;
            float roll = flat ? 0 : Math.signum(cx * cy) * .075F;
            across = new Vector3f(1, roll, bank).normalize().mul(wide() * depth);
            down = new Vector3f(0, -1, -tilt).normalize().mul(high() * depth);
            origin = new Vector3f(cx * depth, cy * depth, -depth).fma(-.5F, across).fma(-.5F, down);
            if (!flat)
            {
                origin.rotateX(-PITCH_REST);
                across.rotateX(-PITCH_REST);
                down.rotateX(-PITCH_REST);
            }
            normal = new Vector3f(down).cross(across).normalize();
        }

        public int id() { return id; }
        public float left() { return left; }
        public float right() { return right; }
        public float top() { return top; }
        public float bottom() { return bottom; }
        public float wide() { return right - left; }
        public float high() { return top - bottom; }
        public boolean flat() { return flat; }

        Vector3f point(float s, float t, float lift, Vector3f out)
        {
            return out.set(origin).fma(s, across).fma(t, down).fma(lift, normal);
        }

        Place mirror()
        {
            return new Place(id, -right, bottom, -left, top, flat);
        }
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
     * The windows on the wall for a picture of this vertical field of view (degrees) and shape (width over height).
     * A window too wide for a narrow picture makes them all smaller, never off its edges.
     */
    public static Place[] layout(float fov, float aspect)
    {
        float h = (float) Math.tan(Math.toRadians(fov / 2)), w = h * Math.min(aspect, 2.1F);
        float unit = Math.min(h * .0057F, w * .0038F);
        Place[] result = new Place[COUNT];
        // Reserve the projected outer corner of the canted glass, including its cast rim.
        float halfWide = WIDE[COMMS] * unit * .5F, halfHigh = HIGH[UNIT] * unit * .5F;
        float closest = 1 - .45F * halfWide - .32F * halfHigh;
        float side = Math.min(w * .65F, w * .94F * closest - halfWide);
        result[POWER] = centered(POWER, 0, h * .715F, unit);
        result[UNIT] = centered(UNIT, -side, -h * .385F, unit);
        result[COMMS] = centered(COMMS, side, h * .50F, unit * .90F);
        result[ALERTS] = centered(ALERTS, side, -h * .385F, unit);
        // Insertion and ejection use the crown display in place of its power page.
        for (int id : new int[]{EJECT, SEQUENCE})
            result[id] = centered(id, 0, h * .715F, unit * Math.min((float) WIDE[POWER] / WIDE[id], (float) HIGH[POWER] / HIGH[id]));
        return result;
    }

    private static Place centered(int id, float x, float y, float unit)
    {
        return new Place(id, x - WIDE[id] * unit / 2, y - HIGH[id] * unit / 2, x + WIDE[id] * unit / 2, y + HIGH[id] * unit / 2, false);
    }

    /**
     * The same windows on the cannon's sight housing, above its window: power in the middle, comms to its
     * right and warnings to its left. The sight's window is {@code sightHigh} of the picture's height high (its top
     * at half the rest of it), as PlugCannonSightR64.window lays it.
     */
    public static Place[] visor(float fov, float aspect, float sightHigh)
    {
        float tanHigh = (float) Math.tan(Math.toRadians(fov / 2)), tanWide = tanHigh * aspect;
        float floor = sightHigh * tanHigh + .012F, roof = tanHigh * .97F, edge = tanWide * .025F;
        float unit = Math.min(.0035F, Math.min((roof - floor) / HIGH[COMMS],
                (2 * tanWide - 4 * edge) / (WIDE[POWER] + 2 * WIDE[COMMS])));
        float half = WIDE[POWER] * unit / 2, outer = tanWide - edge;
        Place[] places = new Place[COUNT];
        places[POWER] = new Place(POWER, -half, roof - HIGH[POWER] * unit, half, roof, true);
        places[COMMS] = new Place(COMMS, outer - WIDE[COMMS] * unit, roof - HIGH[COMMS] * unit, outer, roof, true);
        places[ALERTS] = new Place(ALERTS, -outer, roof - HIGH[ALERTS] * unit, -outer + WIDE[ALERTS] * unit, roof, true);
        float confirmUnit = Math.min(2 * half / WIDE[EJECT], (roof - floor) / HIGH[EJECT]);
        float halfConfirm = WIDE[EJECT] * confirmUnit / 2;
        places[EJECT] = new Place(EJECT, -halfConfirm, roof - HIGH[EJECT] * confirmUnit, halfConfirm, roof, true);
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

    // ----- painting -----

    /** Inspect a readout at most ten times per second. A matching content key keeps the existing texture. */
    public static final class Throttle
    {
        private long nextSample = Long.MIN_VALUE;
        private int key;
        private boolean painted;

        boolean sample(long now)
        {
            if (now < nextSample && nextSample - now <= 100) return false;
            nextSample = now + 100;
            return true;
        }

        boolean changed(int nextKey)
        {
            return !painted || nextKey != key;
        }

        void painted(int key)
        {
            this.key = key;
            painted = true;
        }

        void reset()
        {
            nextSample = Long.MIN_VALUE;
            painted = false;
        }
    }

    /**
     * The texture's scale for a picture this many pixels high: one interface unit to so many texels, 1 to 4, at least
     * as many texels as the window covers pixels (so that the text is never blurred up).
     */
    public static int scale(int pixelsHigh, float fov)
    {
        double pixelsPerUnit = pixelsHigh * .0057 / 2;
        return (int) Math.max(1, Math.min(4, Math.ceil(pixelsPerUnit * 1.25)));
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
