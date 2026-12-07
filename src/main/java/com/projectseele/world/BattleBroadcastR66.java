package com.projectseele.world;

import java.util.List;

/**
 * The command room's "live broadcast" of an Angel (R66, owner's idea after episode 1).
 *
 * <p>Pure rules shared by the server, which picks the shot and the client that draws it, and the client, which
 * evaluates the camera every frame. A shot is a news camera standing 150 to 300 blocks from the Angel: a helicopter
 * orbiting high, a camera on a city roof, a close helicopter pass, a camera on a ridge. Every shot keeps the Angel
 * framed together with the Units near it; the server cuts to the next shot every fifteen seconds, or sooner when the
 * ground or a building comes between the camera and the Angel.</p>
 */
public final class BattleBroadcastR66
{
    public static final int SHOT_TICKS = 300;
    public static final double MIN_DISTANCE = 150.0D, MAX_DISTANCE = 300.0D;
    /** Above this the camera is over Tokyo-3 and Hakone; below it, in the GeoFront cavern. */
    public static final double SURFACE_Y = -128.0D;
    /** Units this close to the Angel are framed with it. */
    public static final double FRAME_UNITS_WITHIN = 220.0D;
    static final double CAMERA_CLEARANCE = 24.0D, SIGHT_CLEARANCE = 3.0D;
    private static final double GOLDEN_ANGLE = 137.50776405003785D;
    private static final double[] AZIMUTH_TRIES = {0, 45, -45, 90, -90, 135, -135, 180};
    private static final double[] ELEVATION_RAISES = {0, 8, 16, 26};

    public static final int KIND_ANGEL = 0, KIND_UNIT = 1;
    /** Contact flags. */
    public static final int PRIMARY = 1, FIELD_DOWN = 2, BERSERK = 4, UNDERGROUND = 8;

    /** Shot kinds, in the order they cycle. */
    public static final int HELI_WIDE = 0, CITY_CAMERA = 1, HELI_CLOSE = 2, RIDGE_CAMERA = 3;
    private static final String[] KIND_NAMES = {"HELI-1", "CITY CAM", "HELI-2", "RIDGE CAM"};
    private static final double[] KIND_DISTANCE = {280, 200, 150, 260};
    private static final double[] KIND_ELEVATION = {32, 12, 22, 15};
    private static final double[] KIND_DRIFT = {0.05D, 0.0D, -0.07D, 0.02D};

    private BattleBroadcastR66() {}

    /** Ground (or water) height under a column; NaN where nothing is known, which never blocks a camera. */
    @FunctionalInterface
    public interface HeightField
    {
        double height(double x, double z);
    }

    /**
     * Where a camera may stand: inside the world a client that could draw the shot has loaded, with a margin, so the
     * ground in front of the camera is there to draw and the client is still asked to draw it.
     */
    @FunctionalInterface
    public interface CameraRange
    {
        boolean holds(double x, double z);
    }

    public static final CameraRange ANYWHERE = (x, z) -> true;

    /** One body on the battle map. {@code y} is the feet; {@code height} the body. Health is 0..1, NaN unknown. */
    public record Contact(int kind, int index, double x, double y, double z, float height, float health,
                          int flags, String name, String status)
    {
        public boolean underground()
        {
            return (this.flags & UNDERGROUND) != 0 || this.y < SURFACE_Y;
        }

        public double centreY()
        {
            return this.y + this.height * 0.55D;
        }
    }

    /** A news camera: where it stands relative to the point it looks at, and how it moves through the shot. */
    public record Shot(int number, int kind, double distance, double elevation, double azimuth, double drift,
                       double fov, long start)
    {
        public String label()
        {
            return KIND_NAMES[Math.floorMod(this.kind, KIND_NAMES.length)];
        }

        public double azimuthAt(double tick)
        {
            return this.azimuth + this.drift * (tick - this.start);
        }

        /** Camera position for a look point at a (fractional) game tick. */
        public double[] camera(double lookX, double lookY, double lookZ, double tick)
        {
            double a = Math.toRadians(azimuthAt(tick)), e = Math.toRadians(this.elevation);
            double flat = Math.cos(e) * this.distance;
            return new double[] {lookX + Math.sin(a) * flat, lookY + Math.sin(e) * this.distance,
                    lookZ + Math.cos(a) * flat};
        }

        public Pose pose(double lookX, double lookY, double lookZ, double tick)
        {
            double[] c = camera(lookX, lookY, lookZ, tick);
            double dx = lookX - c[0], dy = lookY - c[1], dz = lookZ - c[2];
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            return new Pose(c[0], c[1], c[2], yaw, pitch, (float) this.fov);
        }
    }

    /** Minecraft camera angles: yaw 0 looks south (+Z), positive pitch looks down. */
    public record Pose(double x, double y, double z, float yaw, float pitch, float fov) {}

    /**
     * The point the camera keeps centred: the Angel's body, pulled a third of the way toward the Units fighting it,
     * so they share the frame without the Angel drifting out of it.
     */
    public static double[] lookPoint(Contact angel, List<Contact> units)
    {
        double ax = angel.x(), ay = angel.centreY(), az = angel.z();
        double sx = 0, sy = 0, sz = 0;
        int count = 0;
        for (Contact unit : near(angel, units))
        {
            sx += unit.x();
            sy += unit.centreY();
            sz += unit.z();
            count++;
        }
        if (count == 0) return new double[] {ax, ay, az};
        double k = 0.33D;
        return new double[] {ax + (sx / count - ax) * k, ay + (sy / count - ay) * k, az + (sz / count - az) * k};
    }

    static List<Contact> near(Contact angel, List<Contact> units)
    {
        return units.stream().filter(u -> u.kind() == KIND_UNIT && u.underground() == angel.underground()
                && horizontal(u.x() - angel.x(), u.z() - angel.z()) <= FRAME_UNITS_WITHIN).toList();
    }

    /**
     * The next shot. Deterministic in its inputs, so every client agrees and a test can replay it. Candidates turn
     * round the Angel and climb until the camera stands clear of the ground and sees the Angel over it for the whole
     * shot; with none clear the camera looks down from high above.
     */
    public static Shot choose(int number, long start, Contact angel, List<Contact> units, HeightField ground)
    {
        return choose(number, start, angel, units, ground, ANYWHERE);
    }

    /**
     * As above, preferring cameras that stay within {@code range} for the whole shot; when no clear camera does, the
     * first clear one anywhere.
     */
    public static Shot choose(int number, long start, Contact angel, List<Contact> units, HeightField ground,
                              CameraRange range)
    {
        int kind = Math.floorMod(number, 4);
        List<Contact> framed = near(angel, units);
        double[] look = lookPoint(angel, units);
        double base;
        if (!framed.isEmpty())
        {
            double ux = 0, uz = 0;
            for (Contact unit : framed)
            {
                ux += unit.x();
                uz += unit.z();
            }
            // Bearing from the Angel toward its attackers: the wide shot stands behind them, looking at the Angel.
            base = Math.toDegrees(Math.atan2(ux / framed.size() - angel.x(), uz / framed.size() - angel.z()));
        }
        else
        {
            base = 200.0D;
        }
        if (kind != HELI_WIDE) base += number * GOLDEN_ANGLE;
        double distance = clamp(KIND_DISTANCE[kind] + (kind == HELI_WIDE ? angel.height() * 0.5D : 0),
                MIN_DISTANCE, MAX_DISTANCE);
        double fov = fov(angel, framed, look, distance);
        HeightField field = angel.underground() ? (x, z) -> Double.NaN : ground;
        Shot found = search(number, kind, distance, base, fov, start, look, field, range);
        if (found == null && range != ANYWHERE) found = search(number, kind, distance, base, fov, start, look, field, ANYWHERE);
        return found != null ? found : new Shot(number, HELI_WIDE, distance, 62.0D, wrap(base), 0.03D, fov, start);
    }

    /** How far the camera of a Ramiel's blast may stand from the cross, farthest first, and its widest lens. */
    private static final double[] FINALE_DISTANCES = {600, 520, 440, 380, 320, 280, 240, 200, 160};
    static final double FINALE_FOV = 84.0D;

    /**
     * The one shot of Ramiel's blast: a still camera level with the middle of the cross, as far off as a client that
     * could draw it has the world loaded, the lens wide enough for the fireball, both arms and most of the beam.
     */
    public static Shot finale(int number, long start, double[] look, double crossHeight, HeightField ground,
                              CameraRange range)
    {
        for (CameraRange where : new CameraRange[] {range, ANYWHERE})
        {
            for (double distance : FINALE_DISTANCES)
            {
                double fov = clamp(Math.toDegrees(2.0D * Math.atan(crossHeight * 0.42D / distance)), 40.0D, FINALE_FOV);
                for (double turn : AZIMUTH_TRIES)
                {
                    Shot shot = new Shot(number, RIDGE_CAMERA, distance, 5.0D, wrap(200.0D + turn), 0.0D, fov, start);
                    if (held(shot, look, where, start) && clear(shot, look, ground, start)) return shot;
                }
            }
        }
        return new Shot(number, RIDGE_CAMERA, 240.0D, 30.0D, 200.0D, 0.0D, FINALE_FOV, start);
    }

    private static Shot search(int number, int kind, double distance, double base, double fov, long start,
                               double[] look, HeightField field, CameraRange range)
    {
        for (double raise : ELEVATION_RAISES)
        {
            for (double turn : AZIMUTH_TRIES)
            {
                Shot shot = new Shot(number, kind, distance, Math.min(70, KIND_ELEVATION[kind] + raise),
                        wrap(base + turn), KIND_DRIFT[kind], fov, start);
                if (clearThroughout(shot, look, field) && heldThroughout(shot, look, range)) return shot;
            }
        }
        return null;
    }

    /** The camera stands within the range at this (fractional) tick. */
    public static boolean held(Shot shot, double[] look, CameraRange range, double tick)
    {
        double[] c = shot.camera(look[0], look[1], look[2], tick);
        return range.holds(c[0], c[2]);
    }

    public static boolean heldThroughout(Shot shot, double[] look, CameraRange range)
    {
        return held(shot, look, range, shot.start()) && held(shot, look, range, shot.start() + SHOT_TICKS / 2.0D)
                && held(shot, look, range, shot.start() + SHOT_TICKS);
    }

    /** Field of view framing the Angel and the Units beside it, with a margin; a long lens for a lone Angel. */
    static double fov(Contact angel, List<Contact> framed, double[] look, double distance)
    {
        double radius = Math.max(angel.height() * 0.5D, 12.0D);
        double half = angel.height() * 0.5D;
        radius = Math.max(radius, Math.sqrt(sq(angel.x() - look[0]) + sq(angel.centreY() - look[1])
                + sq(angel.z() - look[2])) + half);
        for (Contact unit : framed)
        {
            radius = Math.max(radius, Math.sqrt(sq(unit.x() - look[0]) + sq(unit.centreY() - look[1])
                    + sq(unit.z() - look[2])) + unit.height() * 0.5D);
        }
        return clamp(Math.toDegrees(2.0D * Math.atan(radius * 1.35D / distance)), 16.0D, 60.0D);
    }

    static boolean clearThroughout(Shot shot, double[] look, HeightField ground)
    {
        return clear(shot, look, ground, shot.start())
                && clear(shot, look, ground, shot.start() + SHOT_TICKS / 2.0D)
                && clear(shot, look, ground, shot.start() + SHOT_TICKS);
    }

    /** The camera stands clear of the ground and nothing known rises into its line to the look point. */
    public static boolean clear(Shot shot, double[] look, HeightField ground, double tick)
    {
        double[] c = shot.camera(look[0], look[1], look[2], tick);
        double under = ground.height(c[0], c[2]);
        if (!Double.isNaN(under) && c[1] < under + CAMERA_CLEARANCE) return false;
        double length = Math.sqrt(sq(look[0] - c[0]) + sq(look[1] - c[1]) + sq(look[2] - c[2]));
        int steps = Math.max(2, (int) Math.ceil(length / 8.0D));
        for (int i = 1; i < steps; i++)
        {
            double t = i / (double) steps;
            // The last 30 blocks are the subject's own footprint; its feet stand on that ground.
            if ((1 - t) * length < 30.0D) break;
            double x = c[0] + (look[0] - c[0]) * t, y = c[1] + (look[1] - c[1]) * t, z = c[2] + (look[2] - c[2]) * t;
            double h = ground.height(x, z);
            if (!Double.isNaN(h) && h > y - SIGHT_CLEARANCE) return false;
        }
        return true;
    }

    /** The Angel the broadcast follows: the one nearest a Unit on its own level, else the first. */
    public static Contact primary(List<Contact> contacts)
    {
        Contact best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Contact angel : contacts)
        {
            if (angel.kind() != KIND_ANGEL) continue;
            if (best == null) best = angel;
            for (Contact unit : contacts)
            {
                if (unit.kind() != KIND_UNIT || unit.underground() != angel.underground()) continue;
                double d = horizontal(unit.x() - angel.x(), unit.z() - angel.z());
                if (d < bestDistance)
                {
                    bestDistance = d;
                    best = angel;
                }
            }
        }
        return best;
    }

    /** A client that could draw the shot: it has the Angel and the camera's ground loaded. */
    public record Candidate(Object id, boolean commandViewer, boolean pilot, double distanceToAngel) {}

    /**
     * Who draws the broadcast. An operator in the command room comes first: it is watching the screens anyway and
     * is not in a fight. Then anyone else near the battle, and a pilot last, so a fight never pays for the camera
     * when someone else can. The current renderer keeps the job within its rank, so the feed does not hop.
     */
    public static Candidate pick(List<Candidate> candidates, Object current)
    {
        Candidate best = null;
        for (Candidate c : candidates)
        {
            if (best == null || better(c, best, current)) best = c;
        }
        return best;
    }

    private static boolean better(Candidate a, Candidate b, Object current)
    {
        int ra = rank(a), rb = rank(b);
        if (ra != rb) return ra < rb;
        boolean ca = a.id().equals(current), cb = b.id().equals(current);
        if (ca != cb) return ca;
        return a.distanceToAngel() < b.distanceToAngel();
    }

    static int rank(Candidate c)
    {
        return c.commandViewer() ? 0 : c.pilot() ? 2 : 1;
    }

    /** A renderer that has sent nothing this long after being asked is passed over for a while. */
    public static final long RENDER_GRACE_TICKS = 100L, DECLINE_TICKS = 1200L, LIVE_TICKS = 60L;

    public static boolean timedOut(long assigned, long lastFrame, long now)
    {
        return now - Math.max(assigned, lastFrame) > RENDER_GRACE_TICKS;
    }

    public static double horizontal(double dx, double dz)
    {
        return Math.sqrt(dx * dx + dz * dz);
    }

    static double wrap(double degrees)
    {
        double d = degrees % 360.0D;
        return d < 0 ? d + 360.0D : d;
    }

    private static double clamp(double v, double lo, double hi)
    {
        return Math.max(lo, Math.min(hi, v));
    }

    private static double sq(double v)
    {
        return v * v;
    }
}
