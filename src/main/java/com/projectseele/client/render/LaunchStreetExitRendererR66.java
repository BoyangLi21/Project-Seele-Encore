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
     * CAUTION plate and red lamps on the selected rack's back (its "body" part), at the outer right pillar between
     * the two jaw rows; the lamps sit on its top corners. Placement is measured from the body's own vertices.
     */
    static void rackCaution(PoseStack poses, MultiBufferSource buffers, int light, float rise, float release,
            CarrierMountProfileR53.State mounting, long time)
    {
        var profile = CarrierAssemblyR53.selected();
        if (profile == null || mounting.supportOnly() || !profile.parts().containsKey("body")) return;
        double[] b = bodyBounds(profile);
        var frame = profile.frame("body", rise, release, 0, mounting);
        poses.pushPose();
        var t = frame.translation();poses.translate(t.x, t.y, t.z);poses.mulPose(frame.rotation());
        var c = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        var m = poses.last().pose();var n = poses.last().normal();
        double x1 = b[3] - .3, x0 = x1 - 3.4, y0 = b[1] + 23.5, y1 = y0 + 13.6, z = b[2] - .45;
        box(c, m, n, x0 - .15, y0 - .15, z, x1 + .15, y1 + .15, z + .3, STEEL, light, 120, true);
        quadFront(c, m, n, x0, x1, y0, y1, z - .01, CAUTION_V, light);
        boolean lit = (time / 10) % 2 == 0;
        int lampLight = lit ? LightTexture.FULL_BRIGHT : light, shade = lit ? 255 : 110;
        // On the right pillar only: the spine rises past the body's top on the left.
        for (double x : new double[] {b[3] - 1.2, b[3] - 3.0})
            box(c, m, n, x - .5, b[4], b[2] + 1, x + .5, b[4] + 1, b[2] + 2, LAMP, lampLight, shade, true);
        box(c, m, n, x1 - 1.2, y1 + .2, z - .1, x1 - .2, y1 + 1.2, z + .4, LAMP, lampLight, shade, true);
        poses.popPose();
    }

    private static String boundsKey;
    private static double[] bounds;
    /** {minX, minY, minZ, maxX, maxY, maxZ} of the body part at rest. */
    private static double[] bodyBounds(CarrierAssemblyR53.Profile profile)
    {
        if (bounds != null && profile.fingerprint().equals(boundsKey)) return bounds;
        double[] p = profile.parts().get("body").positions(), r = {1e9, 1e9, 1e9, -1e9, -1e9, -1e9};
        for (int i = 0; i + 2 < p.length; i += 3)
            for (int a = 0; a < 3; a++) { r[a] = Math.min(r[a], p[i + a]); r[a + 3] = Math.max(r[a + 3], p[i + a]); }
        boundsKey = profile.fingerprint(); bounds = r;
        return r;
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
