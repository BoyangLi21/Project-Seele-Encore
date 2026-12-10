package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.client.LaunchSurfacingClientR66;
import com.projectseele.entity.NervSiloDoorEntity;
import com.projectseele.world.CarrierAssemblyR53;
import com.projectseele.world.CarrierMountProfileR53;
import com.projectseele.world.LaunchSurfacingTimelineR66;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * What the street exits show during a surfacing (R66): the road splitting down the middle and its plates sliding
 * under the street to both sides, light from the open shaft, the two guide rails that rise before the rack, and
 * the CAUTION plate and red lamps on the rack's back. Presentation only; the hatch's server geometry and clocks
 * are unchanged. Drawn in the hatch's own frame (origin at the leaf frame, y 80.02).
 */
final class LaunchStreetExitRendererR66
{
    static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "textures/entity/launch_surfacing_r66.png");
    // Regions of the 128 x 256 sheet (tools/gen_launch_surfacing_texture_r66.py), as {u0, v0, u1, v1}.
    private static final float[] ASPHALT = {0, 0, .5F, .25F}, HAZARD = {.5F, 0, 1, .25F}, STEEL = {0, .25F, .5F, .5F},
            CAUTION_V = {0, .5F, .25F, 1}, LAMP = {.25F, .625F, .5F, .75F};
    private static final float WHITE_U = .75F, WHITE_V = .375F;
    /** Closed top of the road plates in the hatch frame: flush with the lawn at y 81. */
    private static final double TOP = .98;
    private static final double HAZARD_TILE = 4;

    private LaunchStreetExitRendererR66() {}

    static void render(NervSiloDoorEntity door, float partial, PoseStack poses, MultiBufferSource buffers, int light, float open)
    {
        int exit = LaunchSurfacingTimelineR66.streetExit(door.getX(), door.getZ());
        var solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        var m = poses.last().pose();var n = poses.last().normal();
        for (int side : new int[] {-1, 1})
            for (int i = 0; i < LaunchSurfacingTimelineR66.STRIPS; i++)
                plate(solid, m, n, side, i, open, light);
        double rails = LaunchSurfacingClientR66.railExtension(exit, partial);
        long time = door.level().getGameTime();
        if (rails > 0)
            for (int side : new int[] {-1, 1})
                rail(solid, m, n, side, rails, light, time);
        double glow = LaunchSurfacingTimelineR66.glow(open) * (LaunchSurfacingClientR66.active(exit) ? 1 : .5);
        if (glow > .01) glow(buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), m, n, glow);
    }

    private static void plate(VertexConsumer c, Matrix4f m, Matrix3f n, int side, int index, float open, int light)
    {
        double[] s = LaunchSurfacingTimelineR66.strip(index, open);
        double top = TOP - s[2], bottom = top - LaunchSurfacingTimelineR66.STRIP_THICKNESS, h = LaunchSurfacingTimelineR66.HALF_OPENING;
        double x0 = side > 0 ? s[0] : -s[1], x1 = side > 0 ? s[1] : -s[0];
        // Top: asphalt in four lengths so the grain keeps its scale.
        for (int k = 0; k < 4; k++)
        {
            double z0 = -h + k * h / 2, z1 = z0 + h / 2;
            quadUp(c, m, n, x0, x1, z0, z1, top, ASPHALT[0], ASPHALT[1], ASPHALT[0] + (ASPHALT[2] - ASPHALT[0]) * .5F, ASPHALT[3], light, 255);
        }
        // Red and black bands where the road meets the north and south rims, and along the seam.
        float du = (float) ((x1 - x0) / HAZARD_TILE * (HAZARD[2] - HAZARD[0])), dv = (float) (.8 / HAZARD_TILE * (HAZARD[3] - HAZARD[1]));
        quadUp(c, m, n, x0, x1, h - .8, h, top + .004, HAZARD[0], HAZARD[1], HAZARD[0] + du, HAZARD[1] + dv, light, 255);
        quadUp(c, m, n, x0, x1, -h, -h + .8, top + .004, HAZARD[0], HAZARD[1] + .1F, HAZARD[0] + du, HAZARD[1] + .1F + dv, light, 255);
        if (index == 0)
        {
            double sx0 = side > 0 ? x0 : x1 - .6, sx1 = side > 0 ? x0 + .6 : x1;
            for (int k = 0; k < 8; k++)
            {
                double z0 = -h + k * h / 4, z1 = z0 + h / 4;
                quadUp(c, m, n, sx0, sx1, z0, z1, top + .004, HAZARD[0], HAZARD[1], HAZARD[0] + .075F, HAZARD[1] + .242F, light, 255);
            }
        }
        box(c, m, n, x0, bottom, -h, x1, top, h, STEEL, light, 150, false);
    }

    private static void rail(VertexConsumer c, Matrix4f m, Matrix3f n, int side, double extension, int light, long time)
    {
        double rise = LaunchSurfacingTimelineR66.RAIL_RISE, below = LaunchSurfacingTimelineR66.RAIL_BELOW;
        double top = TOP + (rise + below) * extension - below, bottom = top - rise - below - 2;
        double cx = side * LaunchSurfacingClientR66.RAIL_X, cz = LaunchSurfacingClientR66.RAIL_Z;
        // (Heavy beside a sixty-block Unit: 2.6 by 2.8 blocks. At 1.6 by 2 they read as two thin posts.)
        double x0 = cx - 1.3, x1 = cx + 1.3, z0 = cz - 1.4, z1 = cz + 1.4;
        // Steel in eight-metre panels, red and black near the head, a CAUTION plate on the face towards the street.
        for (double y = bottom; y < top - 2.5; y += 8)
            box(c, m, n, x0, y, z0, x1, Math.min(top - 2.5, y + 8), z1, STEEL, light, 255, true);
        box(c, m, n, x0, top - 2.5, z0, x1, top, z1, HAZARD, light, 255, true);
        quadFront(c, m, n, x0 + .15, x1 - .15, top - 9.3, top - 3, z0 - .01, CAUTION_V, light);
        boolean lit = (time / 10) % 2 == 0;
        box(c, m, n, cx - .6, top, cz - .6, cx + .6, top + 1.2, cz + .6, LAMP, lit ? LightTexture.FULL_BRIGHT : light, lit ? 255 : 110, true);
    }

    /** Blue-white light up the open shaft: brighter at depth, a faint column above the street. */
    private static void glow(VertexConsumer c, Matrix4f m, Matrix3f n, double strength)
    {
        int r = 175, g = 215, b = 255;
        double h = LaunchSurfacingTimelineR66.HALF_OPENING - .1, a = h * .98;
        int deep = (int) (210 * strength), rim = (int) (45 * strength), air = (int) (60 * strength);
        // Each wall from one corner to the next: west, east, north, south.
        double[][] walls = {{-1, -1, -1, 1}, {1, -1, 1, 1}, {-1, -1, 1, -1}, {-1, 1, 1, 1}};
        for (double[] w : walls)
        {
            wall(c, m, n, w[0] * h, w[1] * h, w[2] * h, w[3] * h, -26, TOP - .05, deep, rim, r, g, b);
            wall(c, m, n, w[0] * a, w[1] * a, w[2] * a, w[3] * a, TOP + .05, TOP + 18, air, 0, r, g, b);
        }
    }

    private static void wall(VertexConsumer c, Matrix4f m, Matrix3f n, double ax, double az, double bx, double bz,
            double y0, double y1, int a0, int a1, int r, int g, int b)
    {
        vertexRaw(c, m, n, ax, y0, az, a0, r, g, b);vertexRaw(c, m, n, bx, y0, bz, a0, r, g, b);
        vertexRaw(c, m, n, bx, y1, bz, a1, r, g, b);vertexRaw(c, m, n, ax, y1, az, a1, r, g, b);
    }

    private static void vertexRaw(VertexConsumer c, Matrix4f m, Matrix3f n, double x, double y, double z, int a, int r, int g, int b)
    {
        c.vertex(m, (float) x, (float) y, (float) z).color(r, g, b, Math.max(0, Math.min(255, a))).uv(WHITE_U, WHITE_V)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(n, 0, 1, 0).endVertex();
    }

    /**
     * Red lamps on the selected rack's back (its "body" part): one on the top of each of its two head blocks, set
     * down on the block's own surface ({@link #seats}).
     * <p>
     * (There were first a CAUTION plate, a lamp over it and two top lamps, placed from the body's bounding box. That
     * box's right and front sides belong to the reel module low down, and all four hung in the air beside the rack:
     * the owner, 2026-12-01, "the new warning lamps seem to float". The body has no face for a plate that tall
     * either: under its head blocks it is open for seven blocks. The street rails carry the CAUTION plates.)
     */
    static void rackCaution(PoseStack poses, MultiBufferSource buffers, int light, float rise, float release,
            CarrierMountProfileR53.State mounting, long time)
    {
        var profile = CarrierAssemblyR53.selected();
        if (profile == null || mounting.supportOnly() || !profile.parts().containsKey("body")) return;
        double[][] lamps = seats(profile);
        if (lamps.length == 0) return;
        var frame = profile.frame("body", rise, release, 0, mounting);
        poses.pushPose();
        var t = frame.translation();poses.translate(t.x, t.y, t.z);poses.mulPose(frame.rotation());
        var c = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        var m = poses.last().pose();var n = poses.last().normal();
        boolean lit = (time / 10) % 2 == 0;
        int lampLight = lit ? LightTexture.FULL_BRIGHT : light, shade = lit ? 255 : 110;
        for (double[] lamp : lamps)
        {
            // A steel foot sunk a little into the block, the lamp on it.
            box(c, m, n, lamp[0] - LAMP_HALF - .1, lamp[1] - .15, lamp[2] - LAMP_HALF - .1, lamp[0] + LAMP_HALF + .1, lamp[1] + .12, lamp[2] + LAMP_HALF + .1, STEEL, light, 150, true);
            box(c, m, n, lamp[0] - LAMP_HALF, lamp[1] + .12, lamp[2] - LAMP_HALF, lamp[0] + LAMP_HALF, lamp[1] + 1.2, lamp[2] + LAMP_HALF, LAMP, lampLight, shade, true);
        }
        poses.popPose();
    }

    private static final double LAMP_HALF = .55;
    private static String seatsKey;
    private static double[][] seats = new double[0][];
    /**
     * Where the lamps stand on the rack's body at rest, as {x, y, z} of each foot's centre: on each side, the
     * highest place within fifteen blocks under the body's top where the surface under the whole foot is level
     * (five lines dropped onto the body's triangles land within five centimetres of each other).
     */
    private static double[][] seats(CarrierAssemblyR53.Profile profile)
    {
        if (profile.fingerprint().equals(seatsKey)) return seats;
        seatsKey = profile.fingerprint();
        double[] p = profile.parts().get("body").positions();
        double top = -1e9, x0 = 1e9, x1 = -1e9, z0 = 1e9, z1 = -1e9;
        for (int i = 0; i + 2 < p.length; i += 3) top = Math.max(top, p[i + 1]);
        for (int i = 0; i + 2 < p.length; i += 3)
            if (p[i + 1] >= top - 6)
            {
                x0 = Math.min(x0, p[i]);x1 = Math.max(x1, p[i]);z0 = Math.min(z0, p[i + 2]);z1 = Math.max(z1, p[i + 2]);
            }
        var found = new java.util.ArrayList<double[]>();
        double reach = LAMP_HALF + .1;
        for (int side : new int[] {-1, 1})
        {
            double[] best = null;
            // From the outer edge inwards, from the back forwards: the first of the highest level places.
            for (double inset = reach + .1; inset <= 4.5; inset += .25)
                for (double z = z1 - reach - .1; z >= z0 + reach; z -= .25)
                {
                    double x = side > 0 ? x1 - inset : x0 + inset, low = 1e9, high = -1e9;
                    boolean whole = true;
                    for (double[] d : new double[][] {{0, 0}, {-reach, -reach}, {reach, -reach}, {-reach, reach}, {reach, reach}})
                    {
                        double y = surface(p, x + d[0], z + d[1]);
                        if (Double.isNaN(y)) { whole = false;break; }
                        low = Math.min(low, y);high = Math.max(high, y);
                    }
                    if (whole && high - low < .05 && high > top - 15 && (best == null || high > best[1] + .05)) best = new double[] {x, high, z};
                }
            if (best != null) found.add(best);
        }
        return seats = found.toArray(new double[0][]);
    }

    /** Height of the highest triangle of a soup (three vertices each, x y z) over the point (x, z); NaN over none. */
    private static double surface(double[] p, double x, double z)
    {
        double best = Double.NaN;
        for (int i = 0; i + 8 < p.length; i += 9)
        {
            double ax = p[i], az = p[i + 2], bx = p[i + 3], bz = p[i + 5], cx = p[i + 6], cz = p[i + 8];
            if (x < Math.min(ax, Math.min(bx, cx)) || x > Math.max(ax, Math.max(bx, cx))
                    || z < Math.min(az, Math.min(bz, cz)) || z > Math.max(az, Math.max(bz, cz))) continue;
            double d = (bz - cz) * (ax - cx) + (cx - bx) * (az - cz);
            if (Math.abs(d) < 1e-9) continue;
            double u = ((bz - cz) * (x - cx) + (cx - bx) * (z - cz)) / d, v = ((cz - az) * (x - cx) + (ax - cx) * (z - cz)) / d, w = 1 - u - v;
            if (u < -1e-6 || v < -1e-6 || w < -1e-6) continue;
            double y = u * p[i + 1] + v * p[i + 4] + w * p[i + 7];
            if (Double.isNaN(best) || y > best) best = y;
        }
        return best;
    }

    // --- quads -------------------------------------------------------------------------------------------

    private static void vertex(VertexConsumer c, Matrix4f m, Matrix3f n, double x, double y, double z, float u, float v,
            int light, int shade, float nx, float ny, float nz)
    {
        c.vertex(m, (float) x, (float) y, (float) z).color(shade, shade, shade, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    private static void quadUp(VertexConsumer c, Matrix4f m, Matrix3f n, double x0, double x1, double z0, double z1, double y,
            float u0, float v0, float u1, float v1, int light, int shade)
    {
        vertex(c, m, n, x0, y, z0, u0, v0, light, shade, 0, 1, 0);
        vertex(c, m, n, x0, y, z1, u0, v1, light, shade, 0, 1, 0);
        vertex(c, m, n, x1, y, z1, u1, v1, light, shade, 0, 1, 0);
        vertex(c, m, n, x1, y, z0, u1, v0, light, shade, 0, 1, 0);
    }

    /** A face towards -Z (the street in front of the Unit), the whole region upright on it. */
    private static void quadFront(VertexConsumer c, Matrix4f m, Matrix3f n, double x0, double x1, double y0, double y1, double z,
            float[] uv, int light)
    {
        vertex(c, m, n, x1, y0, z, uv[0], uv[3], light, 255, 0, 0, -1);
        vertex(c, m, n, x0, y0, z, uv[2], uv[3], light, 255, 0, 0, -1);
        vertex(c, m, n, x0, y1, z, uv[2], uv[1], light, 255, 0, 0, -1);
        vertex(c, m, n, x1, y1, z, uv[0], uv[1], light, 255, 0, 0, -1);
    }

    /** An axis box with one region on every face; the top too unless it is covered (plates draw their own top). */
    private static void box(VertexConsumer c, Matrix4f m, Matrix3f n, double x0, double y0, double z0, double x1, double y1, double z1,
            float[] uv, int light, int shade, boolean top)
    {
        float u0 = uv[0], v0 = uv[1], u1 = uv[2], v1 = uv[3];
        if (top)
        {
            vertex(c, m, n, x0, y1, z0, u0, v0, light, shade, 0, 1, 0);vertex(c, m, n, x0, y1, z1, u0, v1, light, shade, 0, 1, 0);
            vertex(c, m, n, x1, y1, z1, u1, v1, light, shade, 0, 1, 0);vertex(c, m, n, x1, y1, z0, u1, v0, light, shade, 0, 1, 0);
        }
        vertex(c, m, n, x0, y0, z0, u0, v0, light, shade, 0, -1, 0);vertex(c, m, n, x1, y0, z0, u1, v0, light, shade, 0, -1, 0);
        vertex(c, m, n, x1, y0, z1, u1, v1, light, shade, 0, -1, 0);vertex(c, m, n, x0, y0, z1, u0, v1, light, shade, 0, -1, 0);
        // -Z and +Z
        vertex(c, m, n, x1, y0, z0, u0, v1, light, shade, 0, 0, -1);vertex(c, m, n, x0, y0, z0, u1, v1, light, shade, 0, 0, -1);
        vertex(c, m, n, x0, y1, z0, u1, v0, light, shade, 0, 0, -1);vertex(c, m, n, x1, y1, z0, u0, v0, light, shade, 0, 0, -1);
        vertex(c, m, n, x0, y0, z1, u0, v1, light, shade, 0, 0, 1);vertex(c, m, n, x1, y0, z1, u1, v1, light, shade, 0, 0, 1);
        vertex(c, m, n, x1, y1, z1, u1, v0, light, shade, 0, 0, 1);vertex(c, m, n, x0, y1, z1, u0, v0, light, shade, 0, 0, 1);
        // -X and +X
        vertex(c, m, n, x0, y0, z0, u0, v1, light, shade, -1, 0, 0);vertex(c, m, n, x0, y0, z1, u1, v1, light, shade, -1, 0, 0);
        vertex(c, m, n, x0, y1, z1, u1, v0, light, shade, -1, 0, 0);vertex(c, m, n, x0, y1, z0, u0, v0, light, shade, -1, 0, 0);
        vertex(c, m, n, x1, y0, z1, u0, v1, light, shade, 1, 0, 0);vertex(c, m, n, x1, y0, z0, u1, v1, light, shade, 1, 0, 0);
        vertex(c, m, n, x1, y1, z0, u1, v0, light, shade, 1, 0, 0);vertex(c, m, n, x1, y1, z1, u0, v0, light, shade, 1, 0, 0);
    }
}
