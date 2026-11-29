package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.CarTrainPlatformEntityR66;
import com.projectseele.world.CarTrainRouteR66;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * The car train deck (R66), drawn vertex by vertex like RamielRenderer: a level dark-steel deck with light edge lines,
 * side panels of red chevrons pointing downhill on light grey, amber lamps along both long edges, and below it a frame
 * of posts, braces and bogies reaching down to the rail under each post at the deck's current place on the track.
 *
 * Everything is built in the deck's own frame (lateral a, up y, along b; b grows with the route's s) relative to the
 * entity's interpolated position, so it lines up with the riders, who are interpolated the same way.
 */
public class CarTrainRendererR66 extends EntityRenderer<CarTrainPlatformEntityR66>
{
    private static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "textures/entity/car_train_r66.png");
    // Regions of the 64x32 sheet (tools/gen_car_train_texture_r66.py), inset half a texel.
    private static final float[] CHEVRON = {0.5F / 64, 0.5F / 32, 31.5F / 64, 31.5F / 32};
    private static final float[] PLATE = {32.5F / 64, 0.5F / 32, 47.5F / 64, 15.5F / 32};
    private static final float[] WHITE = {52F / 64, 4F / 32, 60F / 64, 12F / 32};
    private static final float[] LAMP = {32.5F / 64, 16.5F / 32, 47.5F / 64, 31.5F / 32};
    private static final float[] HAZARD = {48.5F / 64, 16.5F / 32, 63.5F / 64, 31.5F / 32};

    private static final float[] DECK = {0.31F, 0.32F, 0.34F};
    private static final float[] UNDER = {0.20F, 0.20F, 0.22F};
    private static final float[] EDGE = {0.86F, 0.86F, 0.82F};
    private static final float[] FRAME = {0.44F, 0.45F, 0.47F};
    private static final float[] BOGIE = {0.16F, 0.16F, 0.17F};
    private static final float[] LAMP_ON = {1.0F, 0.66F, 0.12F};
    private static final float[] LAMP_OFF = {0.42F, 0.27F, 0.08F};
    private static final float BOGIE_HEIGHT = 0.6F;

    public CarTrainRendererR66(EntityRendererProvider.Context context)
    {
        super(context);
        this.shadowRadius = 0.0F;
    }

    @Override
    public ResourceLocation getTextureLocation(CarTrainPlatformEntityR66 entity)
    {
        return TEXTURE;
    }

    @Override
    public void render(CarTrainPlatformEntityR66 entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight)
    {
        CarTrainRouteR66 route = entity.route();
        double s = entity.renderS(partialTick);
        if (route == null || Double.isNaN(s)) return;
        CarTrainRouteR66.Pose pose = route.pose(s);
        double h = route.horizontalAt(s);
        float halfW = (float) route.deck().width() / 2, halfL = (float) route.deck().length() / 2, depth = (float) CarTrainPlatformEntityR66.DECK_DEPTH;
        var mesh = new Mesh(buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), poseStack, (float) pose.fx(), (float) pose.fz(), packedLight);
        // Chevrons point the way the rail falls.
        boolean downhillAlongB = route.downhillSign() > 0;
        // A point inside the deck slab: the deck's own faces shade away from it.
        float[] core = {0, -depth / 2, 0};

        // Deck top: steel plate in one-block tiles.
        for (float a = -halfW; a < halfW - 1e-3F; a += 1)
            for (float b = -halfL; b < halfL - 1e-3F; b += 1)
            {
                float a1 = Math.min(a + 1, halfW), b1 = Math.min(b + 1, halfL);
                mesh.quad(new float[][] {{a, 0, b}, {a, 0, b1}, {a1, 0, b1}, {a1, 0, b}}, DECK, PLATE, (a1 - a), (b1 - b), packedLight, core);
            }
        // Light edge lines around the top.
        float line = 0.16F, inset = 0.06F, lift = 0.015F;
        mesh.flat(-halfW + inset, -halfW + inset + line, lift, -halfL + inset, halfL - inset, EDGE, core);
        mesh.flat(halfW - inset - line, halfW - inset, lift, -halfL + inset, halfL - inset, EDGE, core);
        mesh.flat(-halfW + inset, halfW - inset, lift, -halfL + inset, -halfL + inset + line, EDGE, core);
        mesh.flat(-halfW + inset, halfW - inset, lift, halfL - inset - line, halfL - inset, EDGE, core);
        // Underside and the two short ends (hazard striped).
        mesh.quad(new float[][] {{-halfW, -depth, -halfL}, {halfW, -depth, -halfL}, {halfW, -depth, halfL}, {-halfW, -depth, halfL}}, UNDER, WHITE, 1, 1, packedLight, core);
        for (float b : new float[] {-halfL, halfL})
        {
            int tiles = Math.max(1, Math.round(2 * halfW / depth));
            for (int k = 0; k < tiles; k++)
            {
                float a0 = -halfW + 2 * halfW * k / tiles, a1 = -halfW + 2 * halfW * (k + 1) / tiles;
                mesh.quad(new float[][] {{a0, -depth, b}, {a1, -depth, b}, {a1, 0, b}, {a0, 0, b}}, new float[] {1, 1, 1}, HAZARD, 1, 1, packedLight, core);
            }
        }
        // Long sides: chevron panels, u running downhill.
        int tiles = Math.max(1, Math.round(2 * halfL / depth));
        for (float a : new float[] {-halfW, halfW})
            for (int k = 0; k < tiles; k++)
            {
                float b0 = -halfL + 2 * halfL * k / tiles, b1 = -halfL + 2 * halfL * (k + 1) / tiles;
                float lo = downhillAlongB ? b0 : b1, hi = downhillAlongB ? b1 : b0;
                mesh.quadUv(new float[][] {{a, -depth, lo}, {a, -depth, hi}, {a, 0, hi}, {a, 0, lo}},
                        new float[][] {{CHEVRON[0], CHEVRON[3]}, {CHEVRON[2], CHEVRON[3]}, {CHEVRON[2], CHEVRON[1]}, {CHEVRON[0], CHEVRON[1]}}, new float[] {1, 1, 1}, packedLight, core);
            }
        // Amber lamps along both long edges, on the panel's top band.
        boolean lit = entity.lightsOn(partialTick);
        float[] lampColour = lit ? LAMP_ON : LAMP_OFF;
        int lampLight = lit ? LightTexture.FULL_BRIGHT : packedLight;
        int lamps = Math.max(2, Math.round(2 * halfL / 1.5F));
        for (float side : new float[] {-1, 1})
            for (int k = 0; k < lamps; k++)
            {
                float b = -halfL + 2 * halfL * (k + 0.5F) / lamps;
                float a0 = side * halfW, a1 = side * (halfW + 0.09F);
                mesh.box(Math.min(a0, a1), Math.max(a0, a1), -0.24F, -0.04F, b - 0.13F, b + 0.13F, lampColour, LAMP, lampLight);
            }

        // Frame: posts down to the rail under each, chords and braces along each side, cross beams and bogies.
        float[] posts = {-halfL + 0.45F, -halfL / 2, 0, halfL / 2, halfL - 0.45F};
        float[] rail = new float[posts.length];
        for (int i = 0; i < posts.length; i++) rail[i] = (float) (route.railYAtHorizontal(h + posts[i]) - pose.y());
        float postA = halfW - 0.6F, post = 0.25F;
        for (float side : new float[] {-1, 1})
        {
            float a = side * postA;
            for (int i = 0; i < posts.length; i++)
            {
                float bottom = rail[i] + BOGIE_HEIGHT;
                if (bottom < -depth - 0.05F) mesh.box(a - post, a + post, bottom, -depth, posts[i] - post, posts[i] + post, FRAME, WHITE, packedLight);
                if (i == 0 || i == posts.length - 1)
                {
                    // Bogie on the rail at each end, following the slope under it.
                    float b0 = posts[i] - 0.75F, b1 = posts[i] + 0.75F;
                    float y0 = (float) (route.railYAtHorizontal(h + b0) - pose.y()), y1 = (float) (route.railYAtHorizontal(h + b1) - pose.y());
                    mesh.sloped(a - 0.4F, a + 0.4F, b0, y0, b1, y1, BOGIE_HEIGHT, BOGIE, packedLight);
                }
            }
            for (int i = 0; i + 1 < posts.length; i++)
            {
                float y0 = rail[i] + BOGIE_HEIGHT, y1 = rail[i + 1] + BOGIE_HEIGHT;
                // Bottom chord following the rail, and a brace from each post head down to the next post's foot.
                mesh.sloped(a - 0.18F, a + 0.18F, posts[i], y0, posts[i + 1], y1, 0.32F, FRAME, packedLight);
                if (Math.max(y0, y1) < -depth - 0.6F) mesh.beam(a, posts[i], -depth, posts[i + 1], y1, 0.12F, FRAME, packedLight);
            }
        }
        for (int i = 0; i < posts.length; i++)
        {
            float bottom = rail[i] + BOGIE_HEIGHT;
            if (bottom < -depth - 0.4F) mesh.box(-postA, postA, -depth - 0.35F, -depth, posts[i] - 0.18F, posts[i] + 0.18F, FRAME, WHITE, packedLight);
            mesh.box(-postA, postA, bottom, bottom + 0.3F, posts[i] - 0.15F, posts[i] + 0.15F, FRAME, WHITE, packedLight);
        }
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    /** Quads in the deck frame, written straight into one entity vertex consumer. */
    private static final class Mesh
    {
        private final VertexConsumer out;
        private final Matrix4f pose;
        private final Matrix3f normal;
        private final float fx, fz;
        private final int light;

        Mesh(VertexConsumer out, PoseStack stack, float fx, float fz, int light)
        {
            this.out = out;
            this.pose = stack.last().pose();
            this.normal = stack.last().normal();
            this.fx = fx;
            this.fz = fz;
            this.light = light;
        }

        // Deck frame to world offset: lateral axis (-fz, fx), along axis (fx, fz).
        private float wx(float a, float b)
        {
            return -fz * a + fx * b;
        }

        private float wz(float a, float b)
        {
            return fx * a + fz * b;
        }

        void quad(float[][] p, float[] rgb, float[] region, float uScale, float vScale, int light, float[] inside)
        {
            float u0 = region[0], v0 = region[1], u1 = region[0] + (region[2] - region[0]) * Math.min(1, uScale), v1 = region[1] + (region[3] - region[1]) * Math.min(1, vScale);
            quadUv(p, new float[][] {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}}, rgb, light, inside);
        }

        /** One quad; its normal is turned away from `inside` (a deck-frame point in the solid it belongs to) for shading. */
        void quadUv(float[][] p, float[][] uv, float[] rgb, int light, float[] inside)
        {
            float[][] w = new float[4][];
            float cx = 0, cy = 0, cz = 0;
            for (int i = 0; i < 4; i++)
            {
                w[i] = new float[] {wx(p[i][0], p[i][2]), p[i][1], wz(p[i][0], p[i][2])};
                cx += w[i][0] / 4;
                cy += w[i][1] / 4;
                cz += w[i][2] / 4;
            }
            float ex = w[2][0] - w[0][0], ey = w[2][1] - w[0][1], ez = w[2][2] - w[0][2];
            float gx = w[3][0] - w[1][0], gy = w[3][1] - w[1][1], gz = w[3][2] - w[1][2];
            float nx = ey * gz - ez * gy, ny = ez * gx - ex * gz, nz = ex * gy - ey * gx;
            float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (len < 1e-6F) return;
            float sign = nx * (cx - wx(inside[0], inside[2])) + ny * (cy - inside[1]) + nz * (cz - wz(inside[0], inside[2])) < 0 ? -1 : 1;
            nx *= sign / len;
            ny *= sign / len;
            nz *= sign / len;
            for (int i = 0; i < 4; i++)
                out.vertex(pose, w[i][0], w[i][1], w[i][2]).color(rgb[0], rgb[1], rgb[2], 1F).uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(light).normal(normal, nx, ny, nz).endVertex();
        }

        /** A thin flat strip on the deck top. */
        void flat(float a0, float a1, float y, float b0, float b1, float[] rgb, float[] inside)
        {
            quad(new float[][] {{a0, y, b0}, {a0, y, b1}, {a1, y, b1}, {a1, y, b0}}, rgb, WHITE, 1, 1, light, inside);
        }

        /** A box with level top and bottom. */
        void box(float a0, float a1, float y0, float y1, float b0, float b1, float[] rgb, float[] region, int light)
        {
            hexa(new float[][] {{a0, y0, b0}, {a1, y0, b0}, {a1, y0, b1}, {a0, y0, b1}, {a0, y1, b0}, {a1, y1, b0}, {a1, y1, b1}, {a0, y1, b1}}, rgb, region, light);
        }

        /** A beam lying on the rail slope: bottom from (b0, y0) to (b1, y1), `height` tall. */
        void sloped(float a0, float a1, float b0, float y0, float b1, float y1, float height, float[] rgb, int light)
        {
            hexa(new float[][] {{a0, y0, b0}, {a1, y0, b0}, {a1, y1, b1}, {a0, y1, b1},
                    {a0, y0 + height, b0}, {a1, y0 + height, b0}, {a1, y1 + height, b1}, {a0, y1 + height, b1}}, rgb, WHITE, light);
        }

        /** A square brace in the side plane at lateral a, between (b0, y0) and (b1, y1). */
        void beam(float a, float b0, float y0, float b1, float y1, float half, float[] rgb, int light)
        {
            float db = b1 - b0, dy = y1 - y0, len = (float) Math.sqrt(db * db + dy * dy);
            if (len < 1e-4F) return;
            // Perpendicular to the brace inside the side plane.
            float pb = -dy / len * half, py = db / len * half;
            hexa(new float[][] {{a - half, y0 - py, b0 - pb}, {a + half, y0 - py, b0 - pb}, {a + half, y1 - py, b1 - pb}, {a - half, y1 - py, b1 - pb},
                    {a - half, y0 + py, b0 + pb}, {a + half, y0 + py, b0 + pb}, {a + half, y1 + py, b1 + pb}, {a - half, y1 + py, b1 + pb}}, rgb, WHITE, light);
        }

        /** Six faces from a bottom ring 0-3 and a top ring 4-7 (same order). */
        void hexa(float[][] c, float[] rgb, float[] region, int light)
        {
            int[][] faces = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4}, {1, 2, 6, 5}, {2, 3, 7, 6}, {3, 0, 4, 7}};
            float[] centre = new float[3];
            for (float[] corner : c)
                for (int k = 0; k < 3; k++) centre[k] += corner[k] / 8;
            for (int[] f : faces) quad(new float[][] {c[f[0]], c[f[1]], c[f[2]], c[f[3]]}, rgb, region, 1, 1, light, centre);
        }
    }
}
