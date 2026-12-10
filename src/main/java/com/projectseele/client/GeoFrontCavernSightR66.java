package com.projectseele.client;

import com.projectseele.ProjectSeele;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;

/**
 * R66 (owner 12-03): from inside the GeoFront cavern its roof and rim hide everything above or beyond them. Past the
 * render distance the roof is drawn by the far view, which leaves nothing for a body out there to test its depth
 * against, so an Angel over the city showed through the roof. Only what lies wholly outside the cavity is left out:
 * a tower sinking into the hanging city or a drill coming through the roof reaches into it and is still drawn.
 * <p>
 * The cavity is the far view's measured one (GeoFrontDomeFarViewR65), not the preview generator's dome: the formal
 * roof is flat around y 24 far past the generator's curve. A camera above y 20 may be in a launch shaft over the
 * roof, so it does not count as inside. Below the floor is left alone: shafts open down from it (Terminal Dogma).
 */
public final class GeoFrontCavernSightR66
{
    private static final double CENTRE_X = 32, CENTRE_Z = 320, RIM = 1900, FLOOR = -530, CAMERA_TOP = 20, ROOF_TOP = 56;
    /** Blocks past the roof or rim a body's box may start and still be drawn. */
    private static final double MARGIN = 16;
    private static final ResourceLocation GEOFRONT = new ResourceLocation(ProjectSeele.MODID, "geofront");

    public static boolean cameraInside(double x, double y, double z)
    {
        return y > FLOOR && y < CAMERA_TOP && Math.hypot(x - CENTRE_X, z - CENTRE_Z) <= RIM;
    }

    /** A body filling box lies wholly behind the roof or the rim as seen from a camera in the cavern. */
    public static boolean hides(double cameraX, double cameraY, double cameraZ, AABB box)
    {
        if (!cameraInside(cameraX, cameraY, cameraZ)) return false;
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(GEOFRONT)) return false;
        if (box.minY > ROOF_TOP + MARGIN) return true;
        double nearX = Math.max(box.minX, Math.min(box.maxX, CENTRE_X)), nearZ = Math.max(box.minZ, Math.min(box.maxZ, CENTRE_Z));
        return Math.hypot(nearX - CENTRE_X, nearZ - CENTRE_Z) > RIM + MARGIN;
    }

    private GeoFrontCavernSightR66() {}
}
