package com.projectseele.world;

import com.projectseele.world.BattleBroadcastR66.CameraRange;
import com.projectseele.world.BattleBroadcastR66.Contact;
import com.projectseele.world.BattleBroadcastR66.HeightField;
import com.projectseele.world.BattleBroadcastR66.Shot;

/**
 * The command room's news cameras for an Angel as big as Operation Yashima's Ramiel: 240 blocks tall, its foot 140 over
 * Tokyo-3 (R66). The ordinary cameras stand 150 to 300 blocks from the Angel's middle and centre it, which put two of
 * the four against its faces and one in the clouds (the owner, 2026-12-07: "现在的视角不太好").
 *
 * <p>Each camera here is given by how far it stands from the Angel's axis, how high, and what has to be in the picture
 * from bottom to top; the lens and the point it looks at follow. While the Angel drills, four cameras take turns: low in
 * the city with the crystal over the streets, level with it, at the drill, and half way up. When it charges, the camera
 * stands square to the line to the firing position, with room on that side: its beam and the cannon's cross the
 * picture. Its blast gets one still shot from the city. All of them stay under the clouds, and inside the world a
 * drawing client has loaded, which is some 200 blocks round a watcher in the command room: the firing position itself,
 * 2,200 blocks off, is never loaded there.</p>
 *
 * <p>Pure rules; BattleMapDirectorR66 asks for the shots.</p>
 */
public final class BroadcastGiantR66
{
    /** Contacts this tall, over the ground, get these cameras. */
    public static final double GIANT = 120.0D;
    /** Shot kinds, after BattleBroadcastR66's four. */
    public static final int CITY_LOW = 4, LEVEL = 5, DRILL = 6, HALF_WAY = 7, FIRE_LINE = 8, FINALE = 9;
    private static final int[] TURNS = {CITY_LOW, LEVEL, DRILL, HALF_WAY};
    /** How long after the last charge, beam or open core the fire-line camera stays: the cannon's answer is on its way. */
    public static final int LINGER_TICKS = 60;
    static final double WIDEST = 84.0D, NARROWEST = 40.0D;
    private static final double FLAT = 240.0D, DRILL_FLAT = 125.0D, STREET = 55.0D;
    /** How far the fire-line picture is moved from the Angel toward the firing position. */
    private static final double FIRE_LINE_LEAD = 60.0D;
    private static final double[] NEARER = {1.0D, 0.9D, 0.8D, 0.7D, 0.6D}, HIGHER = {0, 30, 60, 100};
    private static final double[] ROUND = {0, 45, -45, 90, -90, 135, -135, 180};
    /** Either side of the line, then a little off square. */
    private static final double[] SIDES = {0, 180, 15, -15, 195, 165, 30, -30, 210, 150};
    private static final double[] FINALE_FLAT = {600, 520, 440, 380, 320, 280, 240, 200, 160};
    private static final double GOLDEN_ANGLE = 137.50776405003785D;

    private BroadcastGiantR66() {}

    /** A shot and the point it keeps looking at. */
    public record View(Shot shot, double x, double y, double z)
    {
        public double[] look()
        {
            return new double[] {x, y, z};
        }
    }

    public static boolean giant(Contact angel)
    {
        return angel.height() >= GIANT && !angel.underground();
    }

    /** The next camera while nobody fires; {@code drilling}: there is a drill to show. */
    public static View next(int number, long start, Contact angel, boolean drilling, HeightField ground, CameraRange range)
    {
        int kind = TURNS[Math.floorMod(number, TURNS.length)];
        if (kind == DRILL && !drilling) kind = CITY_LOW;
        double foot = foot(angel, ground), base = angel.y(), tall = angel.height();
        double azimuth = 200.0D + number * GOLDEN_ANGLE;
        return switch (kind)
        {
            case LEVEL -> find(number, kind, start, angel, 0, FLAT, base + tall * 0.6D, foot, base + tall, azimuth, 0.02D, ROUND, ground, range);
            case DRILL -> find(number, kind, start, angel, 0, DRILL_FLAT, foot + STREET, foot - 20, base + tall * 0.35D, azimuth, 0.03D, ROUND, ground, range);
            case HALF_WAY -> find(number, kind, start, angel, 0, FLAT, base + tall * 0.12D, foot, base + tall, azimuth, -0.02D, ROUND, ground, range);
            default -> find(number, CITY_LOW, start, angel, 0, FLAT, foot + STREET, foot - 20, base + tall, azimuth, 0.02D, ROUND, ground, range);
        };
    }

    /** The exchange of fire, square to the line from the Angel to ({@code aimX}, {@code aimZ}). */
    public static View fireLine(int number, long start, Contact angel, double aimX, double aimZ, HeightField ground, CameraRange range)
    {
        double bearing = Math.toDegrees(Math.atan2(aimX - angel.x(), aimZ - angel.z()));
        double base = angel.y(), tall = angel.height();
        // Seen from the bearing less 90 degrees the firing position lies to the right.
        return find(number, FIRE_LINE, start, angel, bearing, FLAT, base + tall * 0.3D, base - tall * 0.2D, base + tall * 1.05D,
                bearing - 90.0D, 0, SIDES, ground, range);
    }

    /**
     * The blast and the cross of light on the ground point (x, {@code foot}, z): a still camera low in the city, as far
     * off as a client that could draw it has the world loaded, with the streets, the fireball and the cross's arms in
     * the picture, and as much of its beam as the widest lens takes.
     */
    public static View finale(int number, long start, double x, double foot, double z, double crossHeight, HeightField ground,
                              CameraRange range)
    {
        for (CameraRange where : new CameraRange[] {range, BattleBroadcastR66.ANYWHERE})
            for (double flat : FINALE_FLAT)
                for (double higher : HIGHER)
                    for (double turn : ROUND)
                    {
                        View view = view(number, FINALE, start, x, z, flat, foot + STREET + higher, foot - 20, foot + crossHeight, 200.0D + turn, 0);
                        if (stands(view, ground, where)) return view;
                    }
        return view(number, FINALE, start, x, z, 240, foot + 160, foot - 20, foot + crossHeight, 200.0D, 0);
    }

    /** The ground under the Angel, where it is known. */
    static double foot(Contact angel, HeightField ground)
    {
        double height = ground.height(angel.x(), angel.z());
        return Double.isNaN(height) || height > angel.y() ? angel.y() - angel.height() * 0.5D : height;
    }

    private static View find(int number, int kind, long start, Contact angel, double bearing, double flat, double camera,
                             double bottom, double top, double azimuth, double drift, double[] turns, HeightField ground, CameraRange range)
    {
        double lead = kind == FIRE_LINE ? FIRE_LINE_LEAD : 0;
        double x = angel.x() + Math.sin(Math.toRadians(bearing)) * lead, z = angel.z() + Math.cos(Math.toRadians(bearing)) * lead;
        for (CameraRange where : new CameraRange[] {range, BattleBroadcastR66.ANYWHERE})
            for (double nearer : NEARER)
                for (double higher : HIGHER)
                    for (double turn : turns)
                    {
                        View view = view(number, kind, start, x, z, flat * nearer, camera + higher, bottom, top, azimuth + turn, drift);
                        if (stands(view, ground, where)) return view;
                    }
        return view(number, kind, start, x, z, flat, angel.y() + angel.height() * 0.6D, bottom, top, azimuth, drift);
    }

    /**
     * A camera {@code flat} blocks from the axis (x, z), at height {@code camera}, whose picture runs from height
     * {@code bottom} to {@code top} on that axis, with two degrees to spare. Past the widest lens the top is cut.
     */
    static View view(int number, int kind, long start, double x, double z, double flat, double camera, double bottom, double top,
                     double azimuth, double drift)
    {
        double low = Math.toDegrees(Math.atan2(bottom - camera, flat)) - 2, high = Math.toDegrees(Math.atan2(top - camera, flat)) + 2;
        double fov = Math.max(NARROWEST, Math.min(WIDEST, high - low));
        double middle = high - low > WIDEST ? low + WIDEST / 2 : (low + high) / 2;
        double a = azimuth % 360.0D;
        Shot shot = new Shot(number, kind, flat / Math.cos(Math.toRadians(middle)), -middle, a < 0 ? a + 360.0D : a, drift, fov, start);
        return new View(shot, x, camera + flat * Math.tan(Math.toRadians(middle)), z);
    }

    private static boolean stands(View view, HeightField ground, CameraRange range)
    {
        return BattleBroadcastR66.heldThroughout(view.shot(), view.look(), range)
                && BattleBroadcastR66.clearThroughout(view.shot(), view.look(), ground);
    }
}
