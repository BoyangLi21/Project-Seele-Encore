package com.projectseele.client.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.projectseele.client.HangarCoolantVisualR52.Tank;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Blocks;
import org.joml.Vector3f;

/**
 * One two-sided, depth-tested interface. Neighbouring patches share both height and lighting samples.
 *
 * R66: under a shader pack that gives LCL (or water) an id, the surface is instead the fluid's own top face, block
 * by block, in the translucent block layer with the LCL still texture and the bay's tint, tagged with that id: the
 * pack's water program then shades it as every other LCL and water face (reflections, refraction, waves, and the
 * depth fog through which the submerged armour is seen). Without a pack the film below.
 *
 * R66 12-02: how thick the LCL looks is SeeleConfig hangarLclDensity, in the unit of the pack's LCL depth fog. It
 * deepens the colour in both cases; without a pack the film also follows the pack's depth law.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = "projectseele", value = net.minecraftforge.api.distmarker.Dist.CLIENT)
public final class HangarLclSurface
{
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/block/white_concrete.png");
    static final RenderType MATERIAL = RenderType.entityTranslucent(WHITE);
    private static final RenderType LIT_FILM = RenderType.entityTranslucentEmissive(WHITE);
    private static final BufferBuilder BUILDER = new BufferBuilder(262144);
    private static final MultiBufferSource.BufferSource WATER = MultiBufferSource.immediate(BUILDER);
    private static final ResourceLocation STILL = new ResourceLocation("projectseele", "block/lcl_still");
    /** Bay columns and rows of the pack surface, one block each (HangarCoolantVisualR52.Bounds). */
    private static final int COLUMNS = 39, ROWS = 53;
    private static final int X = 13, Z = 14;
    private static final class Point
    {
        float x, y, z, nx, nz;
        int red, green, blue, alpha, light;
    }
    private static final Point[][] rows = new Point[2][X + 1];

    static
    {
        for (var row : rows) for (int i = 0; i < row.length; i++) row[i] = new Point();
    }

    private static final class Lighting
    {
        final int[][] grid;
        int tick = -20, height = Integer.MIN_VALUE;
        Lighting() { this(Z + 1, X + 1); }
        Lighting(int rows, int columns) { grid = new int[rows][columns]; }
    }

    private static final java.util.Map<Tank, Lighting> lights = new java.util.WeakHashMap<>();
    private static final java.util.Map<Tank, Lighting> blockLights = new java.util.WeakHashMap<>();

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void renderLevel(net.minecraftforge.client.event.RenderLevelStageEvent event)
    {
        boolean shaders = ShaderShadowPassR44.enabled();
        var pass = shaders ? net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                : net.minecraftforge.client.event.RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (event.getStage() != pass
                || ShaderShadowPassR44.active()) return;
        var mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        var poses = event.getPoseStack();
        var buffers = WATER;
        double range = mc.options.getEffectiveRenderDistance() * 16.0 + 36;
        boolean drew = false;
        for (int variant = 0; variant < 3; variant++)
        {
            var tank = com.projectseele.client.HangarCoolantVisualR52.tank(variant);
            if (tank == null || tank.gantry.level() != mc.level || tank.gantry.isRemoved()) continue;
            var b = tank.bounds;
            var box = new net.minecraft.world.phys.AABB(b.x() - 19, b.floor(), b.z() - 26, b.x() + 20, b.floor() + 44, b.z() + 27);
            if (box.distanceToSqr(camera) > range * range || !event.getFrustum().isVisible(box)) continue;
            poses.pushPose();
            try
            {
                poses.translate(tank.gantry.getX() - camera.x, tank.gantry.getY() - camera.y, tank.gantry.getZ() - camera.z);
                poses.mulPose(tank.gantry.declaredMachineRotationR52());
                render(tank, event.getPartialTick(), poses, buffers);
                drew = true;
            }
            finally { poses.popPose(); }
        }
        if (drew)
        {
            if (shaders)
            {
                // Under Oculus this is the pack's water program. Embeddium draws terrain without it, so nothing has
                // set its chunk offset; a stale one must not move the surface.
                var program = GameRenderer.getRendertypeTranslucentShader();
                if (program != null && program.CHUNK_OFFSET != null) program.CHUNK_OFFSET.set(0F, 0F, 0F);
            }
            buffers.endBatch();
        }
    }

    private static void render(Tank tank, float partial, PoseStack poses, MultiBufferSource buffers)
    {
        if (ShaderShadowPassR44.active()) return;
        var entity = tank.gantry;
        float surface = tank.surface(partial);
        if (surface <= tank.bounds.floor() + .003F) return;
        float y = (float)(surface - entity.getY());
        float time = (entity.level().getGameTime() % 24000 + partial) * .05F;
        var toEye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(entity.position());
        var inverse = entity.declaredMachineRotationR52().conjugate(new org.joml.Quaternionf());
        var eye = inverse.transform(new Vector3f((float)toEye.x, (float)toEye.y, (float)toEye.z));
        var rotation = entity.declaredMachineRotationR52();
        var world = new Vector3f();
        var at = new BlockPos.MutableBlockPos();
        boolean shaders = ShaderShadowPassR44.enabled();
        double density = com.projectseele.config.SeeleConfig.HANGAR_LCL_DENSITY.get();
        if (shaders && packSurface(tank, surface, y, eye, rotation, poses, buffers, density)) return;
        var out = buffers.getBuffer(shaders ? LIT_FILM : MATERIAL);
        int top = tint(density, shaders ? .53 : .97), deep = tint(density, shaders ? .38 : .82);
        var lighting = lights.computeIfAbsent(tank, ignored -> new Lighting());
        int height = Mth.floor(surface + .4F);
        boolean relight = lighting.height != height || entity.tickCount - lighting.tick >= 10;
        if (relight)
        {
            lighting.tick = entity.tickCount;
            lighting.height = height;
        }
        if (eye.y > y)
        {
            // The pack's depth law under the surface's quarter: of what lies d blocks down, 1 - 0.75 exp(-k d) is
            // hidden. Thin slices, each hiding an eighth so no band shows on the armour, drawn back to front; where
            // less than 1.5% would still show, one opaque floor. A shallow fill shows the bay floor instead.
            float extinction = (float)(.075 * density);
            float spacing = (float)(-Math.log(.88) / extinction);
            float depth = surface - tank.bounds.floor();
            int slices = Mth.ceil(Math.min(depth, (float)(Math.log(.75 / .015) / extinction)) / spacing);
            for (int layer = slices; layer >= 0; layer--)
            {
                float distance;
                int alpha;
                if (layer == slices)
                {
                    distance = slices * spacing;
                    if (distance > depth - .05F) continue;
                    alpha = 255;
                }
                else
                {
                    float thickness = Math.min(spacing, depth - layer * spacing);
                    distance = layer * spacing + thickness * .5F;
                    alpha = Math.round(255 * (1 - (float)Math.exp(-extinction * thickness)));
                }
                float sliceY = y - distance;
                int light = LevelRenderer.getLightColor(entity.level(), at.set(entity.getX(), entity.getY() + sliceY, entity.getZ()));
                for (int iz = 0; iz < 3; iz++) for (int ix = 0; ix < 3; ix++)
                {
                    float x0 = -19.5F + ix * 13, z0 = -26.5F + iz * (53F / 3);
                    float x1 = x0 + 13F, z1 = z0 + 53F / 3;
                    volume(out, poses.last(), x0, sliceY, z1, deep, alpha, light);
                    volume(out, poses.last(), x1, sliceY, z1, deep, alpha, light);
                    volume(out, poses.last(), x1, sliceY, z0, deep, alpha, light);
                    volume(out, poses.last(), x0, sliceY, z0, deep, alpha, light);
                }
            }
        }
        for (int iz = 0; iz <= Z; iz++)
        {
            Point[] row = rows[iz & 1], previous = rows[(iz + 1) & 1];
            for (int ix = 0; ix <= X; ix++)
            {
                float x = -19.5F + 39F * ix / X, z = -26.5F + 53F * iz / Z;
                float a = x * .30F + z * .16F + time * .72F, b = z * .39F - x * .11F - time * .53F;
                float wave = .028F * Mth.sin(a) + .018F * Mth.sin(b);
                float nx = -.0084F * Mth.cos(a) + .0020F * Mth.cos(b);
                float nz = -.0045F * Mth.cos(a) - .0070F * Mth.cos(b);
                float dx = eye.x - x, dz = eye.z - z, dy = eye.y - y;
                float length = Math.max(.001F, Mth.sqrt(dx * dx + dy * dy + dz * dz));
                float grazing = 1F - Mth.clamp(Math.abs((dy + nx * dx + nz * dz) / length), 0F, 1F);
                float reflect = grazing * grazing;
                // Soft reflections of the two long cage-side light banks in the disturbed normal.
                float bank = Math.abs(x + dx / length * 7 + nx * 90) - 15;
                float highlight = reflect * (float)Math.exp(-bank * bank * .10F);
                if (relight)
                {
                    rotation.transform(world.set(x, y + .4F, z));
                    at.set(entity.getX() + world.x, entity.getY() + world.y, entity.getZ() + world.z);
                    lighting.grid[iz][ix] = LevelRenderer.getLightColor(entity.level(), at);
                }
                var p = row[ix];
                p.x = x; p.y = y + wave * Mth.clamp(surface - tank.bounds.floor(), 0, 1); p.z = z;
                p.nx = nx; p.nz = nz; p.light = lighting.grid[iz][ix];
                if (shaders)
                {
                    // The face represents reflected lamp light. A submerged light sample on its own
                    // is nearly black after Complementary applies cave exposure to translucent entities.
                    p.light = net.minecraft.client.renderer.LightTexture.pack(
                            Math.max(11, net.minecraft.client.renderer.LightTexture.block(p.light)),
                            net.minecraft.client.renderer.LightTexture.sky(p.light));
                }
                p.red = Math.min(255, (int)(((top >> 16) & 255) + (shaders ? 60 : 25) * highlight));
                p.green = Math.min(255, (int)(((top >> 8) & 255) + (shaders ? 43 : 67) * highlight));
                p.blue = Math.min(255, (int)((top & 255) + (shaders ? 37 : 89) * highlight));
                p.alpha = (int)(64 + 69 * reflect + 28 * highlight);
                if (iz != 0 && ix != 0)
                {
                    vertex(out, poses.last(), row[ix - 1]); vertex(out, poses.last(), row[ix]);
                    vertex(out, poses.last(), previous[ix]); vertex(out, poses.last(), previous[ix - 1]);
                }
            }
        }
    }

    /**
     * LCL as thick as {@code density} (hangarLclDensity), times {@code scale}, as 0xRRGGBB: absorbed blue first, then
     * green, red barely, so it deepens from pale amber (5) through orange (8) to red-orange (12).
     */
    static int tint(double density, double scale)
    {
        int red = (int)Math.round(255 * scale * Math.exp(-.012 * density));
        int green = (int)Math.round(255 * scale * Math.exp(-.085 * density));
        int blue = (int)Math.round(255 * scale * Math.exp(-.25 * density));
        return Math.min(255, red) << 16 | Math.min(255, green) << 8 | Math.min(255, blue);
    }

    /** The pack's id for LCL, else for water; -1 if the pack names neither or Oculus cannot tag quads. */
    private static int fluidId()
    {
        int id = ShaderFluidIdsR66.id(com.projectseele.registry.ModBlocks.LCL_BLOCK.get().defaultBlockState());
        return id >= 0 ? id : ShaderFluidIdsR66.id(Blocks.WATER.defaultBlockState());
    }

    /** The surface for the pack's water program; false (nothing drawn) when the quads cannot carry a fluid id. */
    private static boolean packSurface(Tank tank, float surface, float y, Vector3f eye, org.joml.Quaternionf rotation,
                                       PoseStack poses, MultiBufferSource buffers, double density)
    {
        int id = fluidId();
        if (id < 0) return false;
        var entity = tank.gantry;
        var lighting = blockLights.computeIfAbsent(tank, ignored -> new Lighting(ROWS, COLUMNS));
        int height = Mth.floor(surface + .4F);
        if (lighting.height != height || entity.tickCount - lighting.tick >= 10)
        {
            lighting.tick = entity.tickCount;
            lighting.height = height;
            var world = new Vector3f();
            var at = new BlockPos.MutableBlockPos();
            for (int iz = 0; iz < ROWS; iz++) for (int ix = 0; ix < COLUMNS; ix++)
            {
                // The air just over the surface: inside the liquid a sample sees only the fluid's own faint glow.
                rotation.transform(world.set(ix - 19F, y + .4F, iz - 26F));
                at.set(entity.getX() + world.x, entity.getY() + world.y, entity.getZ() + world.z);
                lighting.grid[iz][ix] = LevelRenderer.getLightColor(entity.level(), at);
            }
        }
        var out = buffers.getBuffer(RenderType.translucent());
        if (!ShaderFluidIdsR66.begin(BUILDER, id)) return false;
        try
        {
            var sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(STILL);
            float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
            // The pack's water material lifts the tint (sqrt1) before it shades: half as thick again lands it on the
            // film's hue.
            int tint = tint(1.5 * density, 1);
            int red = (tint >> 16) & 255, green = (tint >> 8) & 255, blue = tint & 255;
            // As a fluid's top face: the upper side, and the lower one only to an eye under the surface.
            boolean below = eye.y < y;
            var pose = poses.last();
            for (int iz = 0; iz < ROWS; iz++) for (int ix = 0; ix < COLUMNS; ix++)
            {
                float x0 = ix - 19.5F, z0 = iz - 26.5F, x1 = x0 + 1, z1 = z0 + 1;
                int light = lighting.grid[iz][ix];
                if (!below)
                {
                    corner(out, pose, x0, y, z1, u0, v1, red, green, blue, light, 1);
                    corner(out, pose, x1, y, z1, u1, v1, red, green, blue, light, 1);
                    corner(out, pose, x1, y, z0, u1, v0, red, green, blue, light, 1);
                    corner(out, pose, x0, y, z0, u0, v0, red, green, blue, light, 1);
                }
                else
                {
                    corner(out, pose, x0, y, z0, u0, v0, red, green, blue, light, -1);
                    corner(out, pose, x1, y, z0, u1, v0, red, green, blue, light, -1);
                    corner(out, pose, x1, y, z1, u1, v1, red, green, blue, light, -1);
                    corner(out, pose, x0, y, z1, u0, v1, red, green, blue, light, -1);
                }
            }
        }
        finally
        {
            ShaderFluidIdsR66.end(BUILDER);
        }
        return true;
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               int red, int green, int blue, int light, float ny)
    {
        out.vertex(pose.pose(), x, y, z).color(red, green, blue, 255).uv(u, v).uv2(light)
                .normal(pose.normal(), 0, ny, 0).endVertex();
    }

    private static void volume(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int colour, int alpha, int light)
    {
        out.vertex(pose.pose(), x, y, z).color((colour >> 16) & 255, (colour >> 8) & 255, colour & 255, alpha)
                .uv(.5F, .5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(), 0, 1, 0).endVertex();
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Point p)
    {
        out.vertex(pose.pose(), p.x, p.y, p.z).color(p.red, p.green, p.blue, p.alpha)
                .uv(.5F, .5F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(p.light)
                .normal(pose.normal(), p.nx, 1, p.nz).endVertex();
    }

    private HangarLclSurface() {}
}