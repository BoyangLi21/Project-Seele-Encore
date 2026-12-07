package com.projectseele.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.world.FacilitySchemaV2;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;
import static org.lwjgl.opengl.GL15.*;
import static org.lwjgl.opengl.GL20.*;
import static org.lwjgl.opengl.GL30.*;
import static org.lwjgl.opengl.GL31.*;
import static org.lwjgl.opengl.GL33.*;
import static org.lwjgl.opengl.GL13.GL_TEXTURE1;
import static org.lwjgl.opengl.GL13.GL_TEXTURE2;
import static org.lwjgl.opengl.GL12.GL_TEXTURE_3D;
import static org.lwjgl.opengl.GL12.GL_TEXTURE_BINDING_3D;

/**
 * R65: the GeoFront cavity's far view. Distant Horizons cannot hold the cavity: with the vertical quality the pack
 * uses each column keeps too few spans, so the dome breaks up, and the hanging towers get no sky light underground
 * and come out black. Inside the cavity this draws the cavity's own blocks instead and holds Distant Horizons back
 * (DhGeoFrontFarViewR65Mixin).
 * <p>
 * The bake (tools/java/BakeGeoFrontFarViewR65.java) keeps every block face that looks into the cavity at one, two and
 * four blocks, in 64x64 tiles. The client groups the tiles into 128x128 cells and draws each cell at the scale its
 * distance calls for (one block near, coarser far), with the texture that side of that block shows (tinted faces with
 * the cavity biome's tint; mostly see-through blocks such as glass as their average colour), shaded by facing, fading
 * into the fog colour with distance. Nearby terrain uses real chunks. Far faces overlap the fog transition
 * and contribute only at their actual projected depth. The geometry is resolved from a four-sample target
 * into the scene's opaque colour and depth. Glass and water then blend into this background. Under Oculus the destination is the shader
 * pack's colour buffer after its deferred lighting pass. The far lake is shaded as the pack
 * shades the real one beside it (see CavernSunPack), or takes one colour under a pack without the R66 cavern sun.
 * Everything is plain GL with programs of its own: while a pack is in use, Oculus turns colour and depth
 * writes off whenever a mod's shader instance is applied, and swaps the vanilla shaders for the pack's programs.
 * <p>
 * The mesh is a private build product installed into the pack's jar; without it nothing changes.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class GeoFrontDomeFarViewR65
{
    private static final ResourceLocation MESH = new ResourceLocation(ProjectSeele.MODID, "geofront/dome_far_r65.bin.gz");
    /** The cavity (the R64 area maps' measured rim), and the band from its floor to under its roof. */
    private static final double CENTRE_X = 32, CENTRE_Z = 320, RADIUS = 1900, MIN_Y = -530, MAX_Y = 56;
    private static final float FAR = 6000F, NEAR = 8F, FOG_END = 5000F, FOG_STRENGTH = .6F;
    /** Distance to a cell's nearest point under which it is drawn block by block, then at two blocks. */
    private static final float FINE = 640F, MEDIUM = 1280F, KEEP = 192F;
    /** Under a shader pack the far view is drawn after the pack's lighting; water takes the colour the pack gives the
     *  lake (measured on the Distant Horizons far view of the same lake from the same place). */
    private static final float[] SHADER_WATER = {27 / 255F, 36 / 255F, 47 / 255F};
    /** R66 (12-07): under a pack with the cavern sun the far lake is shaded as the pack shades the real lake beside it
     *  (farWater in geofront_dome_far.fsh), from deep water's own colour there. Until then it had one colour at every
     *  hour and angle, (90, 114, 127). */
    private static final float[] DEEP_WATER = {.2436F, .3403F, .4449F};
    /** One instance (16 bytes) per quad: u16 x, y, z (blocks from the cell origin, on the face plane), u16 extents,
     *  u8 face, u8 unused, u16 look (palette entry * 6 + face), u16 unused; the vertex shader makes the corners. */
    private static final int CELL = 128, BAND = 128, INSTANCE = 16, UPLOADS_PER_FRAME = 3;
    private static final long UPLOAD_NANOS = 4_000_000L;

    private record Tile(int x, int z, byte[][] quads, int[] counts) {}

    private static final class Cell
    {
        final int x, z;
        final List<Tile> tiles = new ArrayList<>();
        final int[] vao = new int[3], vbo = new int[3], count = new int[3];
        final boolean[] built = new boolean[3];
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;

        Cell(int x, int z) { this.x = x; this.z = z; }
    }

    private static boolean loaded, missing, failed, active;
    private static java.util.concurrent.CompletableFuture<Void> loading;
    private static int levelCount;
    private static int[] scales;
    private static final List<Cell> cells = new ArrayList<>();
    private static float originX, originY, originZ;
    /** Each face stores its sprite bounds, tint/texture mode, mean opaque texel colour and which biome tint it takes. */
    private static float[] looks;
    private static int lookBuffer, lookTexture, atlasSampler;
    /** Floats a look, and the biome tints a face can take: none, the grass's, the foliage's. */
    private static final int LOOK = 16, TINT_NONE = 0, TINT_GRASS = 1, TINT_FOLIAGE = 2;
    /** The cavity's own biome: what stands wherever the mesh names none. */
    private static final ResourceLocation FACILITY_BIOME = new ResourceLocation(ProjectSeele.MODID, "geofront_surface");
    /** The mesh's biomes by column (null: a mesh without them), and each tint slot's colours for the shader. */
    private static final int TINTS = FarViewBiomesR66.SLOTS;
    private static FarViewBiomesR66 biomeColumns;
    private static final float[] grassTints = new float[TINTS * 3], foliageTints = new float[TINTS * 3];
    /** The level whose registry the slots' colours were read from: read again in another world. */
    private static java.lang.ref.WeakReference<net.minecraft.client.multiplayer.ClientLevel> tintLevel = new java.lang.ref.WeakReference<>(null);
    private static int biomeTexture;
    private static long totalQuads, vramBytes;
    private static int drawnCells;
    private static long drawnQuads;

    /** Capture the camera at the sky pass and use the same projection to compare against terrain depth. */
    private static Matrix4f pendingView, pendingProjection, sceneProjection;
    private static boolean pendingSurface;
    private static float[] pendingCamera, pendingFog;
    /** The camera in the world, as the real chunk renderer has it this frame (the hand-over to it: NativeSectionsR66). */
    private static double[] eye = new double[3];
    private static TextureTarget target;
    private static int screenVao, screenVbo, farProgram, blitProgram;
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private GeoFrontDomeFarViewR65() {}

    /** True while the camera is inside the cavity and the far view stands in for the Distant Horizons far view. */
    public static boolean suppressDistantHorizons()
    {
        return active;
    }

    /** For the review log: cells and quads drawn last frame, and the far view's vertex memory. */
    public static String stats()
    {
        return String.format(java.util.Locale.ROOT, "%d cells, %d quads drawn, %d MB of vertices on the GPU", drawnCells, drawnQuads,
                vramBytes >> 20);
    }

    private static java.lang.invoke.MethodHandle dhInstance, dhTasks;
    private static boolean dhTasksMissing;

    /**
     * Distant Horizons' queued render-thread work (uploads and frees of its far-view buffers), which its skipped render
     * passes would have run. The compatibility plugin only lets the suppressing mixin in when this method is there.
     */
    public static void runDistantHorizonsTasks()
    {
        if (dhTasksMissing) return;
        try
        {
            if (dhTasks == null)
            {
                var lookup = java.lang.invoke.MethodHandles.publicLookup();
                Class<?> proxy = Class.forName("com.seibel.distanthorizons.core.render.glObject.GLProxy");
                dhInstance = lookup.findStatic(proxy, "getInstance", java.lang.invoke.MethodType.methodType(proxy));
                dhTasks = lookup.findVirtual(proxy, "runRenderThreadTasks", java.lang.invoke.MethodType.methodType(void.class));
            }
            dhTasks.invoke(dhInstance.invoke());
        }
        catch (Throwable problem)
        {
            // without them DH's far-view buffers pile up, so the far view gives way and DH draws again
            dhTasksMissing = true;
            failed = true;
            active = false;
            ProjectSeele.LOGGER.warn("GeoFront far view R65 off: Distant Horizons' render-thread tasks cannot run: {}", problem.toString());
        }
    }

    private static boolean inCavity(Minecraft mc, double x, double y, double z)
    {
        if (mc.level == null || !mc.level.dimension().equals(FacilitySchemaV2.DIMENSION)) return false;
        double dx = x - CENTRE_X, dz = z - CENTRE_Z;
        return y >= MIN_Y && y <= MAX_Y && dx * dx + dz * dz <= RADIUS * RADIUS;
    }

    /** Real chunks remain visible until the cavern far-view fog takes over. Fluid and status-effect fog retain
     *  their shorter ranges, as does fog from a launch tunnel or another local effect. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOW)
    public static void terrainFog(net.minecraftforge.client.event.ViewportEvent.RenderFog event)
    {
        if (!active || event.getMode() != net.minecraft.client.renderer.FogRenderer.FogMode.FOG_TERRAIN
                || event.getType() != net.minecraft.world.level.material.FogType.NONE) return;
        var mc = Minecraft.getInstance();
        var eye = event.getCamera().getPosition();
        float reach = mc.options.getEffectiveRenderDistance() * 16F;
        if (!inCavity(mc, eye.x, eye.y, eye.z) || event.getFarPlaneDistance() < reach - 1F) return;
        event.setNearPlaneDistance(Math.max(event.getNearPlaneDistance(), reach));
        event.setFarPlaneDistance(Math.max(event.getFarPlaneDistance(), FOG_END));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event)
    {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS
                && pendingView != null && !com.projectseele.client.render.ShaderShadowPassR44.enabled())
        {
            afterLevel();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        if (com.projectseele.client.render.ShaderShadowPassR44.active()) return;
        Minecraft mc = Minecraft.getInstance();
        var camera = event.getCamera().getPosition();
        pendingView = null;
        pendingSurface = false;
        boolean wanted = !failed && !missing && SeeleConfig.CLIENT_SPEC.isLoaded() && SeeleConfig.GEOFRONT_FAR_VIEW.get()
                && inCavity(mc, camera.x, camera.y, camera.z);
        if (!wanted)
        {
            active = false;
            if (mc.level != null && mc.level.dimension().equals(FacilitySchemaV2.DIMENSION)
                    && SeeleConfig.CLIENT_SPEC.isLoaded() && SeeleConfig.GEOFRONT_FAR_VIEW.get()
                    && mc.level.canSeeSky(event.getCamera().getBlockPosition())
                    && GeoFrontSurfaceCoverR65.ready(mc, event.getCamera().getBlockPosition()))
            {
                pendingSurface = true;
                pendingCamera = new float[]{(float) camera.x, (float) camera.y, (float) camera.z};
                pendingView = new Matrix4f(event.getPoseStack().last().pose())
                        .translate(-pendingCamera[0], -pendingCamera[1], -pendingCamera[2]);
                sceneProjection = new Matrix4f(event.getProjectionMatrix());
                pendingProjection = farProjection(sceneProjection);
                pendingFog = RenderSystem.getShaderFogColor().clone();
            }
            else GeoFrontSurfaceCoverR65.leftSurface();
            return;
        }
        GeoFrontSurfaceCoverR65.leftSurface();
        try
        {
            if (!loaded)
            {
                // read and prepared off the render thread (about a second); Distant Horizons draws until it is ready
                if (loading == null)
                {
                    // each face takes the grass and foliage colours of the biome it stands in (FarViewBiomesR66),
                    // and a biome's colours come from the registry: nothing is asked of the chunks round the camera
                    var biomes = mc.level.registryAccess().registryOrThrow(Registries.BIOME);
                    loading = java.util.concurrent.CompletableFuture.runAsync(() -> {
                        try
                        {
                            load(mc, biomes);
                        }
                        catch (IOException problem)
                        {
                            throw new java.io.UncheckedIOException(problem);
                        }
                    }, net.minecraft.Util.backgroundExecutor());
                }
                if (!loading.isDone())
                {
                    active = false;
                    return;
                }
                loaded = true;
                try
                {
                    loading.join();
                }
                catch (java.util.concurrent.CompletionException problem)
                {
                    throw new IOException(problem.getCause());
                }
            }
            if (cells.isEmpty())
            {
                active = false;
                return;
            }
            active = true;
            float camX = (float) (camera.x - originX), camY = (float) (camera.y - originY), camZ = (float) (camera.z - originZ);
            eye = new double[]{camera.x, camera.y, camera.z};
            NativeSectionsR66.refresh(mc, camera.x, camera.y, camera.z);
            Matrix4f view = new Matrix4f(event.getPoseStack().last().pose()).translate(-camX, -camY, -camZ);
            // the frame's own projection (field of view, bobbing) with a depth range that reaches across the cavity
            sceneProjection = new Matrix4f(event.getProjectionMatrix());
            Matrix4f projection = farProjection(sceneProjection);
            float[] fog = RenderSystem.getShaderFogColor().clone();
            int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING), arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
            try
            {
                upload(mc, camX, camY, camZ);
            }
            finally
            {
                glBindVertexArray(vao);
                glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
                BufferUploader.invalidate();
            }
            pendingView = view;
            pendingProjection = projection;
            pendingCamera = new float[]{camX, camY, camZ};
            pendingFog = fog;
        }
        catch (IOException | RuntimeException problem)
        {
            failed = true;
            active = false;
            ProjectSeele.LOGGER.warn("GeoFront far view R65 off: {}", problem.toString(), problem);
        }
    }

    public static boolean hasPendingFarView()
    {
        return pendingView != null && (pendingSurface || !failed);
    }

    private static Matrix4f farProjection(Matrix4f scene)
    {
        return new Matrix4f(scene).m22((FAR + NEAR) / (NEAR - FAR)).m32(2F * FAR * NEAR / (NEAR - FAR));
    }

    public static void afterLevel()
    {
        if (hasPendingFarView()) composite(Minecraft.getInstance().getMainRenderTarget().frameBufferId);
    }

    /** Write the resolved background into the colour target used by subsequent terrain passes. */
    public static void composite(int framebuffer)
    {
        Matrix4f view = pendingView, projection = pendingProjection;
        float[] camera = pendingCamera, fog = pendingFog;
        boolean surface = pendingSurface;
        pendingSurface = false;
        pendingView = null;
        pendingProjection = null;
        pendingCamera = null;
        pendingFog = null;
        if (view == null || (!surface && (failed || cells.isEmpty()))) return;
        Minecraft mc = Minecraft.getInstance();
        if (EvaCommandFeedClient.captureTargetOverride() != null) return;
        RenderTarget main = mc.getMainRenderTarget();
        drawWithState(mc, view, projection, camera, fog, main, framebuffer, surface);
    }

    /** Preserve the caller's framebuffer and render state across the offscreen draw and composite. */
    private static void drawWithState(Minecraft mc, Matrix4f view, Matrix4f projection, float[] camera, float[] fog,
                                      RenderTarget main, int framebuffer, boolean surface)
    {
        boolean depthTest = glIsEnabled(GL_DEPTH_TEST), blend = glIsEnabled(GL_BLEND), cull = glIsEnabled(GL_CULL_FACE),
                scissor = glIsEnabled(GL_SCISSOR_TEST), depthMask = glGetBoolean(GL_DEPTH_WRITEMASK);
        int depthFunc = glGetInteger(GL_DEPTH_FUNC), program = glGetInteger(GL_CURRENT_PROGRAM), unit = glGetInteger(GL_ACTIVE_TEXTURE);
        int readTarget = glGetInteger(GL_READ_FRAMEBUFFER_BINDING), drawTarget = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        glGetIntegerv(GL_VIEWPORT, viewport);
        int vao = glGetInteger(GL_VERTEX_ARRAY_BINDING), arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
        ByteBuffer mask = BufferUtils.createByteBuffer(16);
        glGetBooleanv(GL_COLOR_WRITEMASK, mask);
        FloatBuffer clear = BufferUtils.createFloatBuffer(16);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, clear);
        int blendSrc = glGetInteger(GL_BLEND_SRC_RGB), blendDst = glGetInteger(GL_BLEND_DST_RGB),
                blendSrcA = glGetInteger(GL_BLEND_SRC_ALPHA), blendDstA = glGetInteger(GL_BLEND_DST_ALPHA);
        glActiveTexture(GL_TEXTURE0);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D), sampler = glGetInteger(GL_SAMPLER_BINDING);
        glActiveTexture(GL_TEXTURE1);
        int depthTexture = glGetInteger(GL_TEXTURE_BINDING_2D), depthSampler = glGetInteger(GL_SAMPLER_BINDING);
        glActiveTexture(GL_TEXTURE0);
        try
        {
            // Under a shader pack the world's colour is not held to 1 (a sunlit pale roof is 1.1 of its texture, a
            // lamp 2 to 3), so the far view's own colour is kept in half floats there; eight bits otherwise.
            boolean wide = com.projectseele.client.render.ShaderShadowPassR44.enabled();
            if (target == null || target.width != main.width || target.height != main.height || wide != targetWide)
            {
                if (target == null) target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                else target.resize(main.width, main.height, Minecraft.ON_OSX);
                // Both buffers need the same sized format for the multisample depth resolve.
                glBindTexture(GL_TEXTURE_2D, target.getDepthTextureId());
                glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, main.width, main.height,
                        0, GL_DEPTH_COMPONENT, GL_UNSIGNED_INT, 0L);
                glBindTexture(GL_TEXTURE_2D, target.getColorTextureId());
                glTexImage2D(GL_TEXTURE_2D, 0, wide ? GL_RGBA16F : GL_RGBA8, main.width, main.height,
                        0, GL_RGBA, wide ? GL_FLOAT : GL_UNSIGNED_BYTE, 0L);
                targetWide = wide;
            }
            if (blitProgram == 0) screenProgram();
            int sceneDepth = 0;
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            if (glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                    GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE) == GL_TEXTURE)
                sceneDepth = glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT,
                        GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
            if (surface)
            {
                if (sceneDepth == 0) return;
            }
            else
            {
                if (farProgram == 0) cavernProgram();
                ensureMultisample(main.width, main.height, wide);
            }
            glColorMask(true, true, true, true);
            glDisable(GL_BLEND);
            glDisable(GL_CULL_FACE);
            glDisable(GL_SCISSOR_TEST);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            // Four samples a pixel: a seam between the dome's panels one block wide is under a pixel from the floor, and
            // drawn with one sample it jumps from pixel to pixel as the camera moves; with four it is a steady soft line.
            glBindFramebuffer(GL_FRAMEBUFFER, surface ? target.frameBufferId : multisampleFbo);
            glViewport(0, 0, main.width, main.height);
            glClearColor(0F, 0F, 0F, 0F);
            glClearDepth(1D);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            if (surface)
            {
                var dh = RamielTerrainDepthR64.sample(sceneProjection);
                GeoFrontSurfaceCoverR65.draw(view, projection, sceneProjection, camera, fog, sceneDepth, dh);
            }
            else
            {
                glBindSampler(0, atlasSampler);
                draw(mc, view, projection, camera, fog, sceneDepth);
                glBindSampler(0, 0);
                glBindFramebuffer(GL_READ_FRAMEBUFFER, multisampleFbo);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target.frameBufferId);
                glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT, GL_NEAREST);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            // Later entities and glass must also test against the same visible cavern surface.
            glDepthMask(true);
            // the resolved colour is premultiplied (the cleared background is transparent black)
            glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_ONE, GL_ONE_MINUS_SRC_ALPHA, GL_ZERO, GL_ONE);
            glUseProgram(blitProgram);
            glUniform1i(glGetUniformLocation(blitProgram, "Sampler0"), 0);
            glUniform1i(glGetUniformLocation(blitProgram, "FarDepth"), 1);
            glUniform1f(glGetUniformLocation(blitProgram, "DepthUnits"), surface ? -2F : 2F);
            glUniform2f(glGetUniformLocation(blitProgram, "FarProjectionZ"), projection.m22(), projection.m32());
            glActiveTexture(GL_TEXTURE1);
            glBindSampler(1, 0);
            glBindTexture(GL_TEXTURE_2D, target.getDepthTextureId());
            glActiveTexture(GL_TEXTURE0);
            glUniformMatrix4fv(glGetUniformLocation(blitProgram, "SceneProjection"), false, sceneProjection.get(MATRIX));

            glBindTexture(GL_TEXTURE_2D, target.getColorTextureId());
            glBindVertexArray(screenVao);
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        }
        catch (IOException | RuntimeException problem)
        {
            if (surface) GeoFrontSurfaceCoverR65.disable(problem);
            else
            {
                failed = true;
                active = false;
                ProjectSeele.LOGGER.warn("GeoFront far view R65 off: {}", problem.toString(), problem);
            }
        }
        finally
        {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, readTarget);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawTarget);
            glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            org.lwjgl.opengl.GL14.glBlendFuncSeparate(blendSrc, blendDst, blendSrcA, blendDstA);
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
            BufferUploader.invalidate();
            glActiveTexture(GL_TEXTURE1);
            glBindTexture(GL_TEXTURE_2D, depthTexture);
            glBindSampler(1, depthSampler);
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D, texture);
            glBindSampler(0, sampler);
            glActiveTexture(unit);
            glUseProgram(program);
            glClearColor(clear.get(0), clear.get(1), clear.get(2), clear.get(3));
            glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
            glDepthMask(depthMask);
            glDepthFunc(depthFunc);
            set(GL_DEPTH_TEST, depthTest);
            set(GL_BLEND, blend);
            set(GL_CULL_FACE, cull);
            set(GL_SCISSOR_TEST, scissor);
        }
    }

    private static int multisampleFbo, multisampleColour, multisampleDepth, multisampleWidth, multisampleHeight;
    private static boolean multisampleWide, targetWide;

    private static void ensureMultisample(int width, int height, boolean wide)
    {
        if (multisampleFbo != 0 && width == multisampleWidth && height == multisampleHeight && wide == multisampleWide) return;
        if (multisampleFbo != 0)
        {
            glDeleteFramebuffers(multisampleFbo);
            glDeleteRenderbuffers(multisampleColour);
            glDeleteRenderbuffers(multisampleDepth);
        }
        int samples = Math.min(4, glGetInteger(GL_MAX_SAMPLES));
        int previous = glGetInteger(GL_RENDERBUFFER_BINDING);
        multisampleColour = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, multisampleColour);
        glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, wide ? GL_RGBA16F : GL_RGBA8, width, height);
        multisampleDepth = glGenRenderbuffers();
        glBindRenderbuffer(GL_RENDERBUFFER, multisampleDepth);
        glRenderbufferStorageMultisample(GL_RENDERBUFFER, samples, GL_DEPTH_COMPONENT24, width, height);
        glBindRenderbuffer(GL_RENDERBUFFER, previous);
        multisampleFbo = glGenFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, multisampleFbo);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, multisampleColour);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, multisampleDepth);
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("multisample target incomplete");
        multisampleWidth = width;
        multisampleHeight = height;
        multisampleWide = wide;
        ProjectSeele.LOGGER.info("GeoFront far view R65: {}x{} target with {} samples, {}", width, height, samples,
                wide ? "half-float colour" : "8-bit colour");
    }

    private static void draw(Minecraft mc, Matrix4f view, Matrix4f projection, float[] camera, float[] fog, int sceneDepth)
    {
        float nearCut = mc.options.getEffectiveRenderDistance() * 16F * .55F;
        boolean pack = com.projectseele.client.render.ShaderShadowPassR44.enabled();
        float light = (float) (double) SeeleConfig.GEOFRONT_FAR_LIGHT.get();
        glUseProgram(farProgram);
        glUniformMatrix4fv(glGetUniformLocation(farProgram, "ModelViewMat"), false, view.get(MATRIX));
        glUniformMatrix4fv(glGetUniformLocation(farProgram, "ProjMat"), false, projection.get(MATRIX));
        glUniform1f(glGetUniformLocation(farProgram, "Light"), light);
        // Under the pack with the cavern sun the faces take the pack's own light for an open cavity block
        // (CavernLightR66); otherwise the fixed factors a side.
        boolean cavern = pack && CavernSunPack.installed() && mc.level != null;
        float[] water = cavern ? DEEP_WATER : SHADER_WATER;
        glUniform1f(glGetUniformLocation(farProgram, "Lit"), cavern ? 1F : 0F);
        if (cavern)
        {
            float partial = mc.getFrameTime();
            var at = mc.gameRenderer.getMainCamera().getBlockPosition();
            var falls = mc.level.getBiome(at).value().getPrecipitationAt(at);
            float[] lit = CavernLightR66.of(mc.level.getTimeOfDay(partial), mc.level.getRainLevel(partial),
                    (float) Math.max(0.0, Math.min(1.0, mc.options.gamma().get())), CavernSunPack.sunPathRotation(),
                    falls == net.minecraft.world.level.biome.Biome.Precipitation.NONE ? 0 : falls == net.minecraft.world.level.biome.Biome.Precipitation.SNOW ? 2 : 1,
                    CavernSunPack.interiorLight(), CavernLightR66.cavity(eye[0], eye[1], eye[2]));
            glUniform3f(glGetUniformLocation(farProgram, "SunVector"), lit[CavernLightR66.VECTOR], lit[CavernLightR66.VECTOR + 1], lit[CavernLightR66.VECTOR + 2]);
            glUniform3f(glGetUniformLocation(farProgram, "SunLight"), lit[CavernLightR66.SUN], lit[CavernLightR66.SUN + 1], lit[CavernLightR66.SUN + 2]);
            glUniform3f(glGetUniformLocation(farProgram, "Bounce"), lit[CavernLightR66.BOUNCE], lit[CavernLightR66.BOUNCE + 1], lit[CavernLightR66.BOUNCE + 2]);
            glUniform3f(glGetUniformLocation(farProgram, "MinLight"), lit[CavernLightR66.MINIMUM], lit[CavernLightR66.MINIMUM + 1], lit[CavernLightR66.MINIMUM + 2]);
            glUniform2f(glGetUniformLocation(farProgram, "BlockCurve"), lit[CavernLightR66.CURVE], lit[CavernLightR66.CURVE + 1]);
        }
        glUniform4f(glGetUniformLocation(farProgram, "Water"), water[0], water[1], water[2], cavern ? CavernSunPack.stillWater() ? 3F : 2F : pack ? 1F : 0F);
        glUniform1f(glGetUniformLocation(farProgram, "WaterTime"), cavern ? (mc.level.getGameTime() % 72000L + mc.getFrameTime()) / 20F : 0F);
        glUniform1f(glGetUniformLocation(farProgram, "FogStart"), mc.options.getEffectiveRenderDistance() * 16F);
        glUniform1f(glGetUniformLocation(farProgram, "FogEnd"), FOG_END);
        glUniform4f(glGetUniformLocation(farProgram, "FogColor"), fog[0], fog[1], fog[2], FOG_STRENGTH);
        glUniform3f(glGetUniformLocation(farProgram, "Camera"), camera[0], camera[1], camera[2]);
        glUniform1f(glGetUniformLocation(farProgram, "NearCut"), nearCut);
        // The hand-over to the real chunks, section by section: Embeddium's reach is the render distance (its fog
        // cut is off under a pack, and in the cavity the terrain fog ends past it: terrainFog).
        int eyeX = (int) eye[0], eyeY = (int) eye[1], eyeZ = (int) eye[2];
        glUniform3i(glGetUniformLocation(farProgram, "CameraBlock"), eyeX, eyeY, eyeZ);
        glUniform3f(glGetUniformLocation(farProgram, "CameraFraction"), (float) (eye[0] - eyeX), (float) (eye[1] - eyeY), (float) (eye[2] - eyeZ));
        glUniform3i(glGetUniformLocation(farProgram, "MeshOrigin"), (int) originX, (int) originY, (int) originZ);
        glUniform3i(glGetUniformLocation(farProgram, "SectionOrigin"), NativeSectionsR66.originX(), NativeSectionsR66.originY(), NativeSectionsR66.originZ());
        glUniform1f(glGetUniformLocation(farProgram, "NativeRange"), mc.options.getEffectiveRenderDistance() * 16F);
        glUniform1f(glGetUniformLocation(farProgram, "NativeUp"), GeoFrontVerticalVisibilityR44.upwardReach());
        glUniform1i(glGetUniformLocation(farProgram, "Sampler0"), 0);
        glUniform1i(glGetUniformLocation(farProgram, "Looks"), 1);
        glUniform1i(glGetUniformLocation(farProgram, "NativeSections"), 2);
        if (mc.level != null && tintLevel.get() != mc.level)
        {
            biomeTints(mc.level);
            tintLevel = new java.lang.ref.WeakReference<>(mc.level);
        }
        glUniform1i(glGetUniformLocation(farProgram, "BiomeColumns"), 3);
        glUniform2i(glGetUniformLocation(farProgram, "BiomeOrigin"), biomeColumns == null ? 0 : biomeColumns.x0(), biomeColumns == null ? 0 : biomeColumns.z0());
        glUniform3fv(glGetUniformLocation(farProgram, "GrassTints"), grassTints);
        glUniform3fv(glGetUniformLocation(farProgram, "FoliageTints"), foliageTints);
        glUniform1i(glGetUniformLocation(farProgram, "SceneDepth"), 4);
        glActiveTexture(GL_TEXTURE4);
        int depth = glGetInteger(GL_TEXTURE_BINDING_2D), sceneDepthSampler = glGetInteger(GL_SAMPLER_BINDING);
        glBindTexture(GL_TEXTURE_2D, sceneDepth);
        glBindSampler(4, 0);
        glActiveTexture(GL_TEXTURE3);
        int columns = glGetInteger(GL_TEXTURE_BINDING_2D), columnSampler = glGetInteger(GL_SAMPLER_BINDING);
        glBindTexture(GL_TEXTURE_2D, biomeTexture);
        glBindSampler(3, 0);
        glActiveTexture(GL_TEXTURE2);
        int sections = glGetInteger(GL_TEXTURE_BINDING_3D), sectionSampler = glGetInteger(GL_SAMPLER_BINDING);
        glBindTexture(GL_TEXTURE_3D, NativeSectionsR66.texture());
        glBindSampler(2, 0);
        glActiveTexture(GL_TEXTURE0);
        int origin = glGetUniformLocation(farProgram, "CellOrigin");
        glBindTexture(GL_TEXTURE_2D, mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId());
        glActiveTexture(GL_TEXTURE1);
        int buffer = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
        glBindTexture(GL_TEXTURE_BUFFER, lookTexture);
        glActiveTexture(GL_TEXTURE0);
        FrustumIntersection frustum = new FrustumIntersection(new Matrix4f(projection).mul(view));
        int cellsDrawn = 0;
        long quadsDrawn = 0;
        for (Cell cell : cells)
        {
            float far = farthest(cell, camera[0], camera[1], camera[2]);
            if (far < nearCut) continue;
            if (!frustum.testAab(cell.x, cell.minY, cell.z, cell.x + CELL, cell.maxY, cell.z + CELL)) continue;
            int want = wanted(nearest(cell, camera[0], camera[1], camera[2]));
            int level = -1;
            for (int l = want; l < levelCount; l++) if (cell.built[l]) { level = l; break; }
            if (level < 0) for (int l = want - 1; l >= 0; l--) if (cell.built[l]) { level = l; break; }
            if (level < 0 || cell.count[level] == 0) continue;
            glUniform3f(origin, cell.x, 0F, cell.z);
            glBindVertexArray(cell.vao[level]);
            glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, cell.count[level]);
            cellsDrawn++;
            quadsDrawn += cell.count[level];
        }
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_BUFFER, buffer);
        glActiveTexture(GL_TEXTURE2);
        glBindTexture(GL_TEXTURE_3D, sections);
        glBindSampler(2, sectionSampler);
        glActiveTexture(GL_TEXTURE3);
        glBindTexture(GL_TEXTURE_2D, columns);
        glBindSampler(3, columnSampler);
        glActiveTexture(GL_TEXTURE4);
        glBindTexture(GL_TEXTURE_2D, depth);
        glBindSampler(4, sceneDepthSampler);
        glActiveTexture(GL_TEXTURE0);
        drawnCells = cellsDrawn;
        drawnQuads = quadsDrawn;
    }

    /**
     * Whether the shader pack in use carries the R66 cavern sun (tools/shader_cavern_sun_r66.py). The pack and the jar
     * are installed apart; the far faces follow whichever lighting the pack actually has. Read from the pack's file
     * (Oculus' current pack name), again when the name or the file changes; a folder pack is read the same way.
     */
    static final class CavernSunPack
    {
        private static final String MEMBER = "shaders/lib/lighting/mainLighting.glsl", MARKER = "SEELE R66 cavern sun";
        /** The pack keeps most of the sun off the cavity's water (tools/shader_cavern_water_r66.py). */
        private static final String WATER_MARKER = "SEELE R66 cavern water";
        private static boolean stillWater;
        private static final java.util.regex.Pattern INTERIOR_DEFAULT = java.util.regex.Pattern.compile("#define\\s+SEELE_INTERIOR_LIGHT\\s+(\\d+)");
        private static final java.util.regex.Pattern INTERIOR_CHOSEN = java.util.regex.Pattern.compile("(?m)^\\s*SEELE_INTERIOR_LIGHT\\s*=\\s*(\\d+)\\s*$");
        private static String name;
        private static long stamp, optionStamp, checkedAt, tiltCheckedAt;
        private static boolean installed, unavailable;
        private static float interior = 140F, tilt = -40F;

        /** The pack's SEELE_INTERIOR_LIGHT in percent: its default, or the player's choice (the pack's .txt). */
        static float interiorLight()
        {
            return interior;
        }

        /** The tilt of the sun's path the running pack declares, in degrees (-40 as shipped). */
        static float sunPathRotation()
        {
            long now = net.minecraft.Util.getMillis();
            if (unavailable || now - tiltCheckedAt < 2000L) return tilt;
            tiltCheckedAt = now;
            try
            {
                Object manager = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
                Object pipeline = manager.getClass().getMethod("getPipelineNullable").invoke(manager);
                if (pipeline != null)
                    tilt = (Float) Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPipeline").getMethod("getSunPathRotation").invoke(pipeline);
            }
            catch (ReflectiveOperationException | LinkageError | RuntimeException problem)
            {
                tiltCheckedAt = Long.MAX_VALUE - 4000L;
                ProjectSeele.LOGGER.warn("GeoFront far view R65: cannot read the shader pack's sun path, taking {}: {}", tilt, problem.toString());
            }
            return tilt;
        }

        static boolean installed()
        {
            if (unavailable) return false;
            long now = net.minecraft.Util.getMillis();
            if (now - checkedAt < 2000L) return installed;
            checkedAt = now;
            try
            {
                Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
                String current = (String) iris.getMethod("getCurrentPackName").invoke(null);
                java.nio.file.Path directory = (java.nio.file.Path) iris.getMethod("getShaderpacksDirectory").invoke(null);
                if (current == null || directory == null) return installed = false;
                java.nio.file.Path pack = directory.resolve(current), options = directory.resolve(current + ".txt");
                long modified = java.nio.file.Files.exists(pack) ? java.nio.file.Files.getLastModifiedTime(pack).toMillis() : -1L;
                long chosen = java.nio.file.Files.isRegularFile(options) ? java.nio.file.Files.getLastModifiedTime(options).toMillis() : -1L;
                if (current.equals(name) && modified == stamp && chosen == optionStamp) return installed;
                boolean samePack = current.equals(name) && modified == stamp;
                name = current;
                stamp = modified;
                optionStamp = chosen;
                float before = interior;
                installed = read(pack);
                if (chosen >= 0L)
                {
                    try
                    {
                        var choice = INTERIOR_CHOSEN.matcher(java.nio.file.Files.readString(options));
                        if (choice.find()) interior = Float.parseFloat(choice.group(1));
                    }
                    catch (IOException busy)
                    {
                        // Oculus rewrites this file when an option changes: keep the last value and read again
                        interior = before;
                        optionStamp = Long.MIN_VALUE;
                    }
                }
                if (!samePack || before != interior)
                    ProjectSeele.LOGGER.info("GeoFront far view R65: shader pack {} {} the cavern sun, interior light {}%", current,
                            installed ? "has" : "does not have", (int) interior);
                return installed;
            }
            catch (ReflectiveOperationException | LinkageError | IOException | RuntimeException problem)
            {
                unavailable = true;
                ProjectSeele.LOGGER.warn("GeoFront far view R65: cannot read the shader pack's cavern lighting: {}", problem.toString());
                return installed = false;
            }
        }

        private static boolean read(java.nio.file.Path pack) throws IOException
        {
            if (java.nio.file.Files.isDirectory(pack))
            {
                java.nio.file.Path file = pack.resolve(MEMBER);
                return java.nio.file.Files.isRegularFile(file) && lighting(java.nio.file.Files.readString(file));
            }
            if (!java.nio.file.Files.isRegularFile(pack)) return false;
            try (var zip = new java.util.zip.ZipFile(pack.toFile()))
            {
                var entry = zip.getEntry(MEMBER);
                if (entry == null) return false;
                try (InputStream in = zip.getInputStream(entry))
                {
                    return lighting(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }

        private static boolean lighting(String source)
        {
            var declared = INTERIOR_DEFAULT.matcher(source);
            interior = declared.find() ? Float.parseFloat(declared.group(1)) : 140F;
            stillWater = source.contains(WATER_MARKER);
            return source.contains(MARKER);
        }

        static boolean stillWater()
        {
            return stillWater;
        }
    }

    private static int wanted(float distance)
    {
        int level = distance < FINE ? 0 : distance < MEDIUM ? 1 : 2;
        return Math.min(level, levelCount - 1);
    }

    private static float nearest(Cell c, float x, float y, float z)
    {
        float dx = Math.max(Math.max(c.x - x, x - (c.x + CELL)), 0), dz = Math.max(Math.max(c.z - z, z - (c.z + CELL)), 0);
        float dy = Math.max(Math.max(c.minY - y, y - c.maxY), 0);
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** The farthest corner of a cell's box, in 3D: a cell is left out only when all of it lies within the real chunks' reach. */
    private static float farthest(Cell c, float x, float y, float z)
    {
        float dx = Math.max(Math.abs(c.x - x), Math.abs(c.x + CELL - x)), dz = Math.max(Math.abs(c.z - z), Math.abs(c.z + CELL - z));
        float dy = Math.max(Math.abs(c.minY - y), Math.abs(c.maxY - y));
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Builds the GPU buffers the camera needs, nearest first, a few a frame: every cell at its coarsest scale on the
     * first frame, then the finer scales as the camera comes near. A finer scale is freed once the camera is well past
     * the distance that wanted it.
     */
    private static void upload(Minecraft mc, float camX, float camY, float camZ)
    {
        long began = System.nanoTime();
        int coarsest = levelCount - 1;
        boolean first = false;
        for (Cell cell : cells)
            if (!cell.built[coarsest])
            {
                build(cell, coarsest);
                first = true;
            }
        if (first) ProjectSeele.LOGGER.info("GeoFront far view R65: coarsest scale of {} cells ready in {} ms", cells.size(),
                (System.nanoTime() - began) / 1_000_000);
        // cells wholly inside the vanilla render distance are never seen (the real chunks are there)
        float nearCut = mc.options.getEffectiveRenderDistance() * 16F * .55F;
        int done = 0;
        Cell best = null;
        while (done < UPLOADS_PER_FRAME && System.nanoTime() - began < UPLOAD_NANOS)
        {
            best = null;
            int bestLevel = -1;
            float bestDistance = Float.MAX_VALUE;
            for (Cell cell : cells)
            {
                float d = nearest(cell, camX, camY, camZ);
                int want = wanted(d);
                for (int l = 0; l < coarsest; l++)
                    if (cell.built[l] && l < want && d > (l == 0 ? FINE : MEDIUM) + KEEP) free(cell, l);
                if (!cell.built[want] && d < bestDistance && farthest(cell, camX, camY, camZ) >= nearCut)
                {
                    best = cell;
                    bestLevel = want;
                    bestDistance = d;
                }
            }
            if (best == null) break;
            build(best, bestLevel);
            done++;
        }
    }

    private static void free(Cell cell, int level)
    {
        glDeleteVertexArrays(cell.vao[level]);
        glDeleteBuffers(cell.vbo[level]);
        vramBytes -= (long) cell.count[level] * INSTANCE;
        cell.vao[level] = cell.vbo[level] = 0;
        cell.built[level] = false;
    }

    /** One cell at one scale: its quads as instances in a buffer. */
    private static void build(Cell cell, int level)
    {
        int scale = scales[level], quads = 0;
        for (Tile t : cell.tiles) quads += t.counts[level];
        cell.built[level] = true;
        cell.count[level] = quads;
        if (quads == 0) return;
        ByteBuffer out = MemoryUtil.memAlloc(quads * INSTANCE).order(ByteOrder.nativeOrder());
        try
        {
            for (Tile t : cell.tiles)
            {
                ByteBuffer in = ByteBuffer.wrap(t.quads[level]).order(ByteOrder.LITTLE_ENDIAN);
                int ox = t.x - cell.x, oz = t.z - cell.z;
                for (int i = 0; i < t.counts[level]; i++)
                {
                    int x = in.get() & 0xFF, y = in.getShort() & 0xFFFF, z = in.get() & 0xFF;
                    int du = in.getShort() & 0xFFFF, dv = in.getShort() & 0xFFFF, face = in.get() & 0xFF, pal = in.getShort() & 0xFFFF;
                    int bx = ox + x * scale, by = y * scale, bz = oz + z * scale;
                    // the face's own plane: a positive face lies on the far side of its cell
                    if (face == 1) bx += scale;
                    else if (face == 3) by += scale;
                    else if (face == 5) bz += scale;
                    out.putShort((short) bx).putShort((short) by).putShort((short) bz);
                    out.putShort((short) (du * scale)).putShort((short) (dv * scale));
                    out.put((byte) face).put((byte) 0).putShort((short) (pal * 6 + face)).putShort((short) 0);
                }
            }
            out.flip();
            int vao = glGenVertexArrays(), vbo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferData(GL_ARRAY_BUFFER, out, GL_STATIC_DRAW);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 3, GL_UNSIGNED_SHORT, false, INSTANCE, 0L);
            glVertexAttribDivisor(0, 1);
            glEnableVertexAttribArray(1);
            glVertexAttribPointer(1, 2, GL_UNSIGNED_SHORT, false, INSTANCE, 6L);
            glVertexAttribDivisor(1, 1);
            glEnableVertexAttribArray(2);
            glVertexAttribIPointer(2, 1, GL_UNSIGNED_BYTE, INSTANCE, 10L);
            glVertexAttribDivisor(2, 1);
            glEnableVertexAttribArray(3);
            glVertexAttribIPointer(3, 1, GL_UNSIGNED_SHORT, INSTANCE, 12L);
            glVertexAttribDivisor(3, 1);
            glBindVertexArray(0);
            cell.vao[level] = vao;
            cell.vbo[level] = vbo;
            vramBytes += (long) quads * INSTANCE;
        }
        finally
        {
            MemoryUtil.memFree(out);
        }
    }

    // ------------------------------------------------------------------ programs

    private static void cavernProgram() throws IOException
    {
        farProgram = link("geofront_dome_far", "Base", "Extent", "Face", "Look");
        // The block atlas normally changes its filtering between opaque and cutout passes. Far terrain always
        // shrinks its repeating sprites, independently of the sampler left on the unit by Minecraft or Oculus.
        atlasSampler = glGenSamplers();
        glSamplerParameteri(atlasSampler, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glSamplerParameteri(atlasSampler, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        FloatBuffer table = MemoryUtil.memAllocFloat(looks.length);
        try
        {
            table.put(looks).flip();
            lookBuffer = glGenBuffers();
            glBindBuffer(GL_TEXTURE_BUFFER, lookBuffer);
            glBufferData(GL_TEXTURE_BUFFER, table, GL_STATIC_DRAW);
            glBindBuffer(GL_TEXTURE_BUFFER, 0);
            lookTexture = glGenTextures();
            glActiveTexture(GL_TEXTURE1);
            int previous = glGetInteger(GL_TEXTURE_BINDING_BUFFER);
            glBindTexture(GL_TEXTURE_BUFFER, lookTexture);
            glTexBuffer(GL_TEXTURE_BUFFER, GL_RGBA32F, lookBuffer);
            glBindTexture(GL_TEXTURE_BUFFER, previous);
            glActiveTexture(GL_TEXTURE0);
        }
        finally
        {
            MemoryUtil.memFree(table);
        }
        // the biomes by column (one column of the facility biome for a mesh without them)
        FarViewBiomesR66 columns = biomeColumns != null ? biomeColumns : FarViewBiomesR66.none();
        java.nio.ShortBuffer texels = MemoryUtil.memAllocShort(columns.nx() * columns.nz() * 4);
        int bound = glGetInteger(GL_TEXTURE_BINDING_2D);
        int alignment = glGetInteger(GL_UNPACK_ALIGNMENT), row = glGetInteger(GL_UNPACK_ROW_LENGTH);
        int skipPixels = glGetInteger(GL_UNPACK_SKIP_PIXELS), skipRows = glGetInteger(GL_UNPACK_SKIP_ROWS);
        try
        {
            columns.texels(texels).flip();
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            biomeTexture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, biomeTexture);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_BASE_LEVEL, 0);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, 0);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16I, columns.nx(), columns.nz(), 0, GL_RGBA_INTEGER, GL_SHORT, texels);
        }
        finally
        {
            glBindTexture(GL_TEXTURE_2D, bound);
            glPixelStorei(GL_UNPACK_ALIGNMENT, alignment);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, row);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
            MemoryUtil.memFree(texels);
        }
    }

    private static void screenProgram() throws IOException
    {
        blitProgram = link("geofront_dome_blit", "Position");
        FloatBuffer corners = MemoryUtil.memAllocFloat(8);
        try
        {
            corners.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).flip();
            screenVao = glGenVertexArrays();
            screenVbo = glGenBuffers();
            glBindVertexArray(screenVao);
            glBindBuffer(GL_ARRAY_BUFFER, screenVbo);
            glBufferData(GL_ARRAY_BUFFER, corners, GL_STATIC_DRAW);
            glEnableVertexAttribArray(0);
            glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0L);
            glBindVertexArray(0);
        }
        finally
        {
            MemoryUtil.memFree(corners);
        }
    }

    private static void set(int capability, boolean on)
    {
        if (on) glEnable(capability);
        else glDisable(capability);
    }

    /** A program from shaders/core/<name>.vsh and .fsh with the given attributes at locations 0, 1, ... */
    static int link(String name, String... attributes) throws IOException
    {
        int vertex = compile(GL_VERTEX_SHADER, name + ".vsh"), fragment = compile(GL_FRAGMENT_SHADER, name + ".fsh");
        int linked = glCreateProgram();
        glAttachShader(linked, vertex);
        glAttachShader(linked, fragment);
        for (int i = 0; i < attributes.length; i++) glBindAttribLocation(linked, i, attributes[i]);
        glLinkProgram(linked);
        glDeleteShader(vertex);
        glDeleteShader(fragment);
        if (glGetProgrami(linked, GL_LINK_STATUS) == 0) throw new IOException(name + ": " + glGetProgramInfoLog(linked));
        return linked;
    }

    private static int compile(int kind, String file) throws IOException
    {
        String path = "/assets/projectseele/shaders/core/" + file;
        try (InputStream stream = GeoFrontDomeFarViewR65.class.getResourceAsStream(path))
        {
            if (stream == null) throw new IOException("missing " + path);
            int id = glCreateShader(kind);
            glShaderSource(id, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            glCompileShader(id);
            if (glGetShaderi(id, GL_COMPILE_STATUS) == 0)
            {
                String message = glGetShaderInfoLog(id);
                glDeleteShader(id);
                throw new IOException(file + ": " + message);
            }
            return id;
        }
    }

    // ------------------------------------------------------------------ loading

    private static void load(Minecraft mc, Registry<Biome> biomes) throws IOException
    {
        var resource = mc.getResourceManager().getResource(MESH);
        if (resource.isEmpty())
        {
            missing = true;
            ProjectSeele.LOGGER.info("GeoFront far view R65: no baked mesh in this jar ({}), Distant Horizons stays", MESH);
            return;
        }
        long began = System.nanoTime();
        try (InputStream raw = resource.get().open();
             DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16)))
        {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!"SGDM".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("not a GeoFront far-view mesh");
            int version = in.readUnsignedByte(), tile = in.readUnsignedByte();
            if (version != 2 || tile != 64) throw new IOException("unknown mesh version " + version);
            ByteBuffer head = little(in, 12 + 6 + 1);
            originX = head.getInt();
            originY = head.getInt();
            originZ = head.getInt();
            head.getShort();
            head.getShort();
            int height = Short.toUnsignedInt(head.getShort());
            if (height == 0) throw new IOException("empty mesh height");
            int bands = (height + BAND - 1) / BAND;
            levelCount = head.get() & 0xFF;
            if (levelCount < 1 || levelCount > 3) throw new IOException("unknown level count " + levelCount);
            scales = new int[levelCount];
            for (int l = 0; l < levelCount; l++) scales[l] = in.readUnsignedByte();
            int names = little(in, 4).getInt();
            if (names < 0 || names > 65535) throw new IOException("bad palette " + names);
            List<String> palette = new ArrayList<>(names);
            for (int i = 0; i < names; i++)
            {
                byte[] text = new byte[little(in, 2).getShort() & 0xFFFF];
                in.readFully(text);
                palette.add(new String(text, StandardCharsets.UTF_8));
            }
            // water is drawn flat in one colour, the facility biome's (every GeoFront biome has the same)
            resolve(mc, palette, tints(biomes, FACILITY_BIOME)[2]);
            int tileCount = little(in, 4).getInt();
            Map<Long, Cell> byKey = new HashMap<>();
            totalQuads = 0;
            for (int i = 0; i < tileCount; i++)
            {
                ByteBuffer id = little(in, 4);
                int tx = id.getShort() & 0xFFFF, tz = id.getShort() & 0xFFFF;
                byte[][] quads = new byte[levelCount][];
                int[] counts = new int[levelCount];
                for (int l = 0; l < levelCount; l++)
                {
                    counts[l] = little(in, 4).getInt();
                    if (counts[l] < 0 || counts[l] > 4_000_000) throw new IOException("bad tile " + counts[l]);
                    quads[l] = new byte[counts[l] * 11];
                    in.readFully(quads[l]);
                    totalQuads += counts[l];
                }
                // the tile's quads by height band: a cell is 128 x 128 and 128 high, so the scale follows the true distance
                // (the floor near, the dome far above)
                java.io.ByteArrayOutputStream[][] split = new java.io.ByteArrayOutputStream[bands][levelCount];
                int[][] splitCounts = new int[bands][levelCount];
                float[] top = new float[bands];
                for (int l = 0; l < levelCount; l++)
                {
                    int s = scales[l];
                    for (int k = 0; k < counts[l]; k++)
                    {
                        int o = k * 11;
                        int y = ((quads[l][o + 1] & 0xFF) | (quads[l][o + 2] & 0xFF) << 8) * s;
                        int face = quads[l][o + 8] & 0xFF, axis = face / 2;
                        int du = ((quads[l][o + 4] & 0xFF) | (quads[l][o + 5] & 0xFF) << 8) * s;
                        int dv = ((quads[l][o + 6] & 0xFF) | (quads[l][o + 7] & 0xFF) << 8) * s;
                        int band = Math.min(bands - 1, y / BAND);
                        if (split[band][l] == null) split[band][l] = new java.io.ByteArrayOutputStream();
                        split[band][l].write(quads[l], o, 11);
                        splitCounts[band][l]++;
                        top[band] = Math.max(top[band], y + (axis == 0 ? du : axis == 2 ? dv : s));
                    }
                }
                int cx = (tx * 64) / CELL, cz = (tz * 64) / CELL;
                for (int b = 0; b < bands; b++)
                {
                    int any = 0;
                    byte[][] q = new byte[levelCount][];
                    for (int l = 0; l < levelCount; l++)
                    {
                        q[l] = split[b][l] == null ? new byte[0] : split[b][l].toByteArray();
                        any += splitCounts[b][l];
                    }
                    if (any == 0) continue;
                    int band = b;
                    long key = (((long) cx & 0xFFFFF) << 40) | (((long) cz & 0xFFFFF) << 20) | band;
                    Cell cell = byKey.computeIfAbsent(key, k -> new Cell(cx * CELL, cz * CELL));
                    cell.tiles.add(new Tile(tx * 64, tz * 64, q, splitCounts[b]));
                    cell.minY = Math.min(cell.minY, band * BAND);
                    cell.maxY = Math.max(cell.maxY, top[b]);
                }
            }
            cells.clear();
            for (Cell c : byKey.values())
            {
                if (c.minY > c.maxY) { c.minY = 0; c.maxY = 600; }
                cells.add(c);
            }
            biomeColumns = FarViewBiomesR66.read(in);
        }
        catch (EOFException truncated)
        {
            throw new IOException("truncated GeoFront far-view mesh", truncated);
        }
        ProjectSeele.LOGGER.info("GeoFront far view R65: {} cells, {} quads over {} scales, read in {} ms", cells.size(), totalQuads,
                levelCount, (System.nanoTime() - began) / 1_000_000);
    }

    /**
     * Each tint slot's grass and foliage colours from this level's biome registry (a world's datapack may set them, as
     * tv_world_preview sets the facility biome's): the facility biome's first, then those of the mesh's biomes; a biome
     * this game does not know takes the first.
     */
    private static void biomeTints(net.minecraft.client.multiplayer.ClientLevel level)
    {
        Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
        List<String> named = biomeColumns == null ? List.of() : biomeColumns.names();
        StringBuilder listed = new StringBuilder();
        for (int slot = 0; slot < TINTS; slot++)
        {
            ResourceLocation id = slot == 0 || slot > named.size() ? FACILITY_BIOME : ResourceLocation.tryParse(named.get(slot - 1));
            int[] tint = tints(biomes, id != null && biomes.containsKey(id) ? id : FACILITY_BIOME);
            for (int c = 0; c < 3; c++)
            {
                foliageTints[slot * 3 + c] = ((tint[0] >> (16 - 8 * c)) & 0xFF) / 255F;
                grassTints[slot * 3 + c] = ((tint[1] >> (16 - 8 * c)) & 0xFF) / 255F;
            }
            if (slot <= named.size())
                listed.append(slot == 0 ? "" : ", ").append(slot == 0 ? FACILITY_BIOME.toString() : named.get(slot - 1))
                        .append(String.format(" grass %06x foliage %06x", tint[1] & 0xFFFFFF, tint[0] & 0xFFFFFF));
        }
        ProjectSeele.LOGGER.info("GeoFront far view R65: {}: {}",
                biomeColumns == null ? "no biomes in this mesh, the facility biome's tints for all of it" : "tints by the mesh's biomes", listed);
    }

    /** {foliage, grass, water} of a biome as the game tints blocks in it; the game's defaults when it is not registered. */
    private static int[] tints(Registry<Biome> biomes, ResourceLocation id)
    {
        Biome biome = biomes.get(id);
        if (biome == null) return new int[]{FoliageColor.getDefaultColor(), GrassColor.getDefaultColor(), 0x3F76E4};
        return new int[]{biome.getFoliageColor(), biome.getGrassColor(0, 0), biome.getWaterColor()};
    }

    private static ByteBuffer little(DataInputStream in, int length) throws IOException
    {
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static final Direction[] FACES = {Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};

    /**
     * Per block state and face: the sprite that side shows in the block atlas, its tint, and whether it is drawn with
     * its texture (mostly see-through sprites such as glass are drawn as their average colour instead: the far view
     * has nothing behind a window).
     */
    private static void resolve(Minecraft mc, List<String> palette, int water)
    {
        int n = palette.size();
        looks = new float[n * 6 * LOOK];
        TextureAtlas atlas = (TextureAtlas) mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        Map<ResourceLocation, int[]> sprites = new HashMap<>();
        RandomSource random = RandomSource.create(42L);
        for (int i = 0; i < n; i++)
        {
            BlockState state = parse(palette.get(i));
            Block block = state.getBlock();
            var model = mc.getBlockRenderer().getBlockModel(state);
            for (int f = 0; f < 6; f++)
            {
                TextureAtlasSprite sprite;
                boolean tinted;
                if (block == Blocks.WATER || block == Blocks.LAVA)
                {
                    sprite = atlas.getSprite(new ResourceLocation("minecraft", block == Blocks.WATER ? "block/water_still" : "block/lava_still"));
                    tinted = block == Blocks.WATER;
                }
                else
                {
                    List<BakedQuad> quads = model.getQuads(state, FACES[f], random, ModelData.EMPTY, null);
                    BakedQuad quad = quads.isEmpty() ? null : quads.get(0);
                    if (quad == null)
                        for (BakedQuad q : model.getQuads(state, null, random, ModelData.EMPTY, null))
                            if (quad == null || q.getDirection() == FACES[f]) quad = q;
                    sprite = quad != null ? quad.getSprite() : model.getParticleIcon(ModelData.EMPTY);
                    tinted = quad != null && quad.isTinted();
                }
                int[] look = sprites.computeIfAbsent(sprite.contents().name(), name -> look(mc, name));
                // spruce and birch leaves have a colour of their own; other leaves and the grass take their biome's
                // where they stand, in the fragment shader
                int kind = !tinted || block == Blocks.WATER || block == Blocks.SPRUCE_LEAVES || block == Blocks.BIRCH_LEAVES ? TINT_NONE
                        : block instanceof LeavesBlock || block == Blocks.VINE ? TINT_FOLIAGE : TINT_GRASS;
                int tint = !tinted || kind != TINT_NONE ? 0xFFFFFF : block == Blocks.WATER ? water : leafTint(block, 0xFFFFFF);
                int base = (i * 6 + f) * LOOK;
                // water has no texture here: its own colour without a pack, the pack's lake under one (Water)
                boolean isWater = block == Blocks.WATER;
                boolean textured = !isWater && look[0] >= 0 && look[1] == 0;
                int rgb = textured ? tint : multiply(look[0] >= 0 ? look[0] : mapColour(block), tint);
                looks[base] = sprite.getU0();
                looks[base + 1] = sprite.getV0();
                looks[base + 2] = sprite.getU1();
                looks[base + 3] = sprite.getV1();
                looks[base + 4] = ((rgb >> 16) & 0xFF) / 255F;
                looks[base + 5] = ((rgb >> 8) & 0xFF) / 255F;
                looks[base + 6] = (rgb & 0xFF) / 255F;
                looks[base + 7] = isWater ? .5F : textured ? 1F : 0F;
                int mean = look[0] >= 0 ? look[0] : mapColour(block);
                looks[base + 8] = ((mean >> 16) & 0xFF) / 255F;
                looks[base + 9] = ((mean >> 8) & 0xFF) / 255F;
                looks[base + 10] = (mean & 0xFF) / 255F;
                // 2 for the pack's leaves (block.properties 10009: the vanilla ones), which take direct sun by sky
                // light alone; else the block's own light, 0 to 1: a lamp's faces are lit by it (Embeddium's flat
                // light takes the greater of the neighbour's block light and the block's emission)
                looks[base + 11] = block instanceof LeavesBlock && "minecraft".equals(BuiltInRegistries.BLOCK.getKey(block).getNamespace()) ? 2F
                        : state.getLightEmission() / 15F;
                looks[base + 12] = kind;
            }
        }
    }

    private static BlockState parse(String key)
    {
        try
        {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), key, false).blockState();
        }
        catch (Exception unknown)
        {
            int bracket = key.indexOf('[');
            ResourceLocation id = ResourceLocation.tryParse(bracket < 0 ? key : key.substring(0, bracket));
            return (id == null ? Blocks.STONE : BuiltInRegistries.BLOCK.get(id)).defaultBlockState();
        }
    }

    static int leafTint(Block block, int foliage)
    {
        if (block == Blocks.SPRUCE_LEAVES) return FoliageColor.getEvergreenColor();
        if (block == Blocks.BIRCH_LEAVES) return FoliageColor.getBirchColor();
        return foliage;
    }

    private static int mapColour(Block block)
    {
        MapColor c = block.defaultMapColor();
        return c == null || c == MapColor.NONE || c.col == 0 ? 0x8C9CA4 : c.col;
    }

    /** {average colour of the opaque pixels (or -1), 1 when most of the sprite is see-through} for a sprite's texture. */
    private static int[] look(Minecraft mc, ResourceLocation sprite)
    {
        ResourceLocation file = new ResourceLocation(sprite.getNamespace(), "textures/" + sprite.getPath() + ".png");
        try (InputStream in = mc.getResourceManager().open(file); NativeImage image = NativeImage.read(in))
        {
            int w = image.getWidth(), h = Math.min(image.getHeight(), image.getWidth());
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                {
                    int abgr = image.getPixelRGBA(x, y);
                    if ((abgr >>> 24) < 128) continue;
                    r += abgr & 0xFF;
                    g += (abgr >> 8) & 0xFF;
                    b += (abgr >> 16) & 0xFF;
                    n++;
                }
            if (n == 0) return new int[]{-1, 1};
            int avg = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
            return new int[]{avg, n * 2 < (long) w * h ? 1 : 0};
        }
        catch (IOException | RuntimeException unreadable)
        {
            return new int[]{-1, 0};
        }
    }

    private static int multiply(int rgb, int tint)
    {
        return (((rgb >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255) << 16 | (((rgb >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255) << 8
                | ((rgb & 0xFF) * (tint & 0xFF) / 255);
    }
}
