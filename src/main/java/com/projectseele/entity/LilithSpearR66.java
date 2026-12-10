package com.projectseele.entity;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Rules for Lilith's sealing spear, free of game classes so a plain check can run them.
 * The spear state is LilithEntity's saved spear mode; drawing the spear sets it to "removed".
 */
public final class LilithSpearR66
{
    /** "auto" follows the TV story (taken in episode 22, chapter "arael"); "present" and "removed" fix it. */
    public static final List<String> MODES = List.of("auto", "present", "removed");
    public static final String WITHDRAWN = "removed";
    /**
     * Spear axis ends relative to Lilith's origin, in blocks per unit of containment scale, at zero yaw. The tip
     * leaves her back where Kiki's mesh (lilith_spear) has it at the renderer's 0.82 model scale. The spear is
     * drawn 68 blocks long in the formal chamber (owner 11-29: the length a Unit wields it at; Kiki's is 100.2):
     * the private lilith_spear_r66 mesh is hers scaled about the tip (tools/make_longinus_lance.py), so the fork
     * goes as deep into her as before and the shaft standing out of her chest is shorter, its butt hanging over
     * the ramp just past the end of the observation gallery. Most of the shaft is under 0.5 thick.
     */
    private static final double SET_BUTT_X = -3.973, SET_BUTT_Y = 22.1794, SET_BUTT_Z = -23.9919;
    private static final double SET_TIP_X = 1.77, SET_TIP_Y = 13.85, SET_TIP_Z = 9.38;
    /**
     * Owner 12-03: the spear stands drawn back out of her along its own axis by the length its fork lost when the
     * head was pressed from the source model's 34.5% of the lance to 25% (lance.forkShare's default): 9.5% of its
     * length, 6.46 blocks in the formal chamber. The fork's collar is back at her chest where Kiki's model has it,
     * the point that much less deep, and the butt that much farther out over the ramp. The renderer shifts the
     * mesh by the same vector (LilithRenderer).
     */
    public static final double PULL_SHARE = .345 - .25;
    public static final double PULL_X = (SET_BUTT_X - SET_TIP_X) * PULL_SHARE,
            PULL_Y = (SET_BUTT_Y - SET_TIP_Y) * PULL_SHARE, PULL_Z = (SET_BUTT_Z - SET_TIP_Z) * PULL_SHARE;
    public static final double PULL_LENGTH = Math.sqrt(PULL_X * PULL_X + PULL_Y * PULL_Y + PULL_Z * PULL_Z);
    public static final double BUTT_X = SET_BUTT_X + PULL_X, BUTT_Y = SET_BUTT_Y + PULL_Y, BUTT_Z = SET_BUTT_Z + PULL_Z;
    public static final double TIP_X = SET_TIP_X + PULL_X, TIP_Y = SET_TIP_Y + PULL_Y, TIP_Z = SET_TIP_Z + PULL_Z;
    public static final double RADIUS = 0.8;
    /** An extended right-click, as the entry-plug hatch has (EvaScale.ENTRY_PLUG_INTERACTION_RANGE, 14), and
     *  longer: the butt hangs 8 blocks above the end of the gallery floor and 13 past it, 15.6 from an eye in the
     *  gallery's last row and 18.7 from its fourth. */
    public static final double PLAYER_REACH = 20.0;
    /** The server reads a view that can be a tick old. */
    public static final double SERVER_SLACK = 1.0;
    /** Containment scale tops out at 2, so the butt is at most ~96 blocks from the origin, plus reach. */
    public static final double SEARCH_RADIUS = 112.0;
    /** How far outside its hull a piloted EVA can grip the shaft. */
    public static final double EVA_MARGIN = 4.0;

    public static String readMode(String saved)
    {
        return MODES.contains(saved) ? saved : "auto";
    }

    public static boolean shown(String mode, BooleanSupplier takenInStory)
    {
        return switch (mode)
        {
            case "present" -> true;
            case "removed" -> false;
            default -> !takenInStory.getAsBoolean();
        };
    }

    /**
     * Distance along a view ray (eye relative to Lilith's origin, unit direction) to its closest approach
     * to the spear axis, or -1 when that approach is farther than reach or wider than the shaft.
     */
    public static double rayHit(double ex, double ey, double ez, double dx, double dy, double dz,
                                double scale, double reach, double slack)
    {
        double length = reach + slack;
        double d1x = dx * length, d1y = dy * length, d1z = dz * length;
        double px = BUTT_X * scale, py = BUTT_Y * scale, pz = BUTT_Z * scale;
        double d2x = (TIP_X - BUTT_X) * scale, d2y = (TIP_Y - BUTT_Y) * scale, d2z = (TIP_Z - BUTT_Z) * scale;
        double rx = ex - px, ry = ey - py, rz = ez - pz;
        double a = d1x * d1x + d1y * d1y + d1z * d1z, e = d2x * d2x + d2y * d2y + d2z * d2z;
        if (a < 1.0E-9 || e < 1.0E-9) return -1;
        double b = d1x * d2x + d1y * d2y + d1z * d2z;
        double c = d1x * rx + d1y * ry + d1z * rz, f = d2x * rx + d2y * ry + d2z * rz;
        double denominator = a * e - b * b;
        double s = denominator > 1.0E-9 ? clamp((b * f - c * e) / denominator) : 0;
        double t = (b * s + f) / e;
        if (t < 0)
        {
            t = 0;
            s = clamp(-c / a);
        }
        else if (t > 1)
        {
            t = 1;
            s = clamp((b - c) / a);
        }
        double gx = rx + d1x * s - d2x * t, gy = ry + d1y * s - d2y * t, gz = rz + d1z * s - d2z * t;
        double width = RADIUS * scale + slack;
        return gx * gx + gy * gy + gz * gz <= width * width ? s * length : -1;
    }

    /** Whether the spear axis passes through or within EVA_MARGIN of an EVA hull (corners relative to the origin). */
    public static boolean hullReaches(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                                      double scale)
    {
        for (int step = 0; step <= 64; step++)
        {
            double t = step / 64.0;
            double x = (BUTT_X + (TIP_X - BUTT_X) * t) * scale;
            double y = (BUTT_Y + (TIP_Y - BUTT_Y) * t) * scale;
            double z = (BUTT_Z + (TIP_Z - BUTT_Z) * t) * scale;
            double gx = Math.max(Math.max(minX - x, x - maxX), 0);
            double gy = Math.max(Math.max(minY - y, y - maxY), 0);
            double gz = Math.max(Math.max(minZ - z, z - maxZ), 0);
            if (gx * gx + gy * gy + gz * gz <= EVA_MARGIN * EVA_MARGIN) return true;
        }
        return false;
    }

    private static double clamp(double value)
    {
        return Math.max(0, Math.min(1, value));
    }

    private LilithSpearR66() {}
}
