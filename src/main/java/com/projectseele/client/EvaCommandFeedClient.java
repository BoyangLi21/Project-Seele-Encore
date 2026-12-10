package com.projectseele.client;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;


import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.client.map.BattleHologramR66;
import com.projectseele.client.map.CommandRoomR66;
import com.projectseele.client.map.CommandScreensR66;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.network.ClientboundPilotStatusPacket;
import com.projectseele.network.EvaVideoFrameTransport;
import com.projectseele.network.EvaFrameCodec;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundEvaVideoFramePacket;
import com.projectseele.visual.GeoFrontCommands;
import com.projectseele.world.IntegratedNervMapBuilder;
import com.projectseele.world.EvaPilotResolver;
import com.projectseele.world.FacilitySchemaV2;
import com.projectseele.world.FacilityV2CommandInteriorDirector;
import net.minecraft.world.level.block.Blocks;
import com.projectseele.world.NervOperationsCentreBuilder;
import com.projectseele.world.S20CommandPresentationDirector;
import com.projectseele.world.ReserveCommandHall;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.CameraType;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.Util;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Captures an independent first-person optical view and renders authenticated
 * remote frames on three physical 16:9 screens in NERV operations.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT)
public final class EvaCommandFeedClient
{
    public static boolean isOpticalRenderPass(){return captureRenderPass;}
    public static final IGuiOverlay CAPTURE_OVERLAY =
            (gui, graphics, partialTick, width, height) ->
            {
                if(!Minecraft.getInstance().options.getCameraType().isFirstPerson())captureIfDue(partialTick);
            };

    public static void opticalWorldRendered(float partial)
    {
        if(!captureRenderPass&&Minecraft.getInstance().options.getCameraType().isFirstPerson())captureIfDue(partial);
    }

    /**
     * Capture runs on operator demand; each JPEG fits the configured byte
     * budget before it reaches Minecraft's bounded chunk transport.
     */
    private static final long FRAME_STALE_NANOS = 1_500_000_000L;
    private static final double DISPLAY_RANGE_SQR = 150.0D * 150.0D;
    private static final float SCREEN_WIDTH = 10.5F;
    private static final float SCREEN_HEIGHT =
            SCREEN_WIDTH * ServerboundEvaVideoFramePacket.FRAME_HEIGHT
                    / ServerboundEvaVideoFramePacket.FRAME_WIDTH;
    private static final int[] SCREEN_X = {-12, 0, 12};
    /*
     * The S19 command asset already owns one measured amber sloped screen.
     * Divide that authored 15-block face into three optical feeds; never draw
     * the retired z=-68 video wall in front of it.
     */
    private static final double[] V2_SCREEN_X = {-4.0D, 1.0D, 6.0D};
    private static final double[] V2_SCREEN_Y =
            {-319.5D, -319.5D, -319.5D};
    private static final double[] V2_SCREEN_Z =
            {-36.0D, -36.0D, -36.0D};
    private static final float[] V2_SCREEN_YAW = {0.0F, 0.0F, 0.0F};
    private static final float[] V2_SCREEN_PITCH =
            {-27.3F, -27.3F, -27.3F};
    private static final float[] V2_SCREEN_WIDTH =
            {4.5F, 4.5F, 4.5F};
    private static final float S20_SCREEN_YAW = 180.0F;
    /** The reserve hall's city status strip under its pilot feeds (as before R66's frame: 14 x 4.6, its centre at y -459.67). */
    private static final double RESERVE_CITY_Y = -459.67D;
    private static final float RESERVE_CITY_WIDTH = 14.0F, RESERVE_CITY_HEIGHT = 4.60F;
    /**
     * The measured mask lies at -68.8 degrees, which is almost flat: its
     * normal points nearly straight at the ceiling, so an operator standing in
     * front of it reads the pilot rows at a glancing angle.  Standing the
     * board up by seven degrees turns the face toward the room without pulling
     * the raster off the authored slope.
     */
    private static final float S20_LOWER_SCREEN_PITCH = -61.8F;
    private static final long SCREEN_TRANSITION_NANOS = 400_000_000L;
    private static final float[] SCREEN_VISIBILITY =
            {1.0F, 1.0F, 1.0F, 1.0F, 1.0F};
    private static final float[] SCREEN_TARGET =
            {1.0F, 1.0F, 1.0F, 1.0F, 1.0F};
    private static final AtomicBoolean CAPTURE_IN_FLIGHT =
            new AtomicBoolean();
    private static final AtomicInteger NEXT_CAPTURE_FRAME_ID =
            new AtomicInteger();
    private static final AtomicInteger CONNECTION_GENERATION =
            new AtomicInteger();
    /** Channels 0-2 are the Units' feeds; channel 3 is the R66 live broadcast. */
    private static final int CHANNELS = 4;
    private static final int BROADCAST = ServerboundEvaVideoFramePacket.BROADCAST_CHANNEL;
    private static final EvaVideoFrameTransport.Assembly[] INCOMING_FRAMES =
            new EvaVideoFrameTransport.Assembly[CHANNELS];
    private record QueuedFrame(byte[] bytes,int generation) {}
    private record DecodedFrame(NativeImage image,int generation) {}
    private static final java.util.List<AtomicReference<QueuedFrame>> WAITING = java.util.List.of(
            new AtomicReference<>(),new AtomicReference<>(),new AtomicReference<>(),new AtomicReference<>());
    private static final java.util.List<AtomicReference<DecodedFrame>> DECODED = java.util.List.of(
            new AtomicReference<>(),new AtomicReference<>(),new AtomicReference<>(),new AtomicReference<>());
    private static final java.util.List<AtomicBoolean> DECODING = java.util.List.of(
            new AtomicBoolean(),new AtomicBoolean(),new AtomicBoolean(),new AtomicBoolean());
    private static final java.util.List<AtomicBoolean> UPLOADING = java.util.List.of(
            new AtomicBoolean(),new AtomicBoolean(),new AtomicBoolean(),new AtomicBoolean());
    private static final int[] NEWEST_FRAME_ID = new int[CHANNELS];
    private static final boolean[] HAS_FRAME_ID = new boolean[CHANNELS];
    private static TextureTarget firstPersonCaptureTarget;
    private static RenderTarget captureTargetOverride;
    private static boolean captureRenderPass;
    private static TextureTarget broadcastTarget;
    /** Switch broadcastWindowSize: the window-sized frame halved on the card, then the frame that is read back. */
    private static final TextureTarget[] BROADCAST_HALVES = new TextureTarget[3];
    private static TextureTarget broadcastOut;
    private static boolean broadcastRenderPass;
    private static final AtomicBoolean BROADCAST_IN_FLIGHT = new AtomicBoolean();
    private static long nextBroadcastNanos;
    private static long screensDrawnNanos;
    /** Switch broadcastOnlyInView: when the broadcast screen was last in this client's view, and the last pass. */
    private static long broadcastSeenNanos, lastBroadcastPassNanos;
    /** Out of view, a pass this often keeps the server's renderer grace (BattleBroadcastR66.RENDER_GRACE_TICKS, 5 s). */
    private static final long SPARSE_BROADCAST_NANOS = 4_000_000_000L;
    private static final long BROADCAST_SEEN_NANOS = 500_000_000L;
    private static long broadcastWorldNanos, broadcastReadNanos;
    private static final DynamicTexture[] TEXTURES =
            new DynamicTexture[CHANNELS];
    private static final long[] LAST_FRAME_NANOS = new long[CHANNELS];
    private static final ResourceLocation[] TEXTURE_IDS = {
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_feed_00"),
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_feed_01"),
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_feed_02"),
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/nerv_live_broadcast_r66")
    };
    private static final DynamicTexture[] STANDBY_TEXTURES =
            new DynamicTexture[3];
    private static final ResourceLocation[] STANDBY_TEXTURE_IDS = {
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_standby_00"),
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_standby_01"),
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/eva_command_standby_02")
    };
    private static DynamicTexture tacticalTexture;
    private static DynamicTexture tacticalTableTexture;
    private static final ResourceLocation TACTICAL_TABLE_ID =
            new ResourceLocation(ProjectSeele.MODID, "dynamic/nerv_tactical_table_r66");
    private static final ResourceLocation TACTICAL_TEXTURE_ID =
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/nerv_tactical_overview");
    private static DynamicTexture cityTexture;
    private static final ResourceLocation CITY_TEXTURE_ID =
            new ResourceLocation(ProjectSeele.MODID,
                    "dynamic/tokyo3_retraction_monitor");
    private static final int CITY_TEXTURE_WIDTH = 768;
    private static final int CITY_TEXTURE_HEIGHT = 256;
    private static String cityPhase = "STANDBY";
    private static int cityDepth;
    private static int cityTargetDepth;
    private static int cityMaximumDepth = 1;
    private static float cityPhysicalRetractionFraction;
    private static String armamentState = "OFFLINE";
    private static boolean armamentStocked;
    private static int armamentLiftPercent;
    private static boolean cityTextureDirty = true;
    /*
     * The board is 15 blocks wide.  At 1/0.070 font pixels per block a line of
     * thirty-five characters just fits between its amber margins, which is the
     * widest row the status layout below ever produces.
     */
    private static final float TACTICAL_TEXT_SCALE = 0.070F;
    private static final int TACTICAL_LINE_HEIGHT = 20;
    private static final int TACTICAL_LEFT = -97;
    private static final int TACTICAL_TOP = -272;
    private static ClientboundPilotStatusPacket.Unit[] pilotStatus;
    private static final int[][] UNIT_COLOURS = {
            {232, 143, 38}, {144, 62, 205}, {210, 45, 52}
    };

    private static long nextCaptureNanos;
    private static volatile float compressionHint=.86F;
    private static ClientLevel captureLevel;
    private static int captureEvaId = Integer.MIN_VALUE;
    private static ClientLevel activeLevel;
    private static boolean captureDemanded;
    private static long lastScreenTransitionNanos = net.minecraft.Util.getNanos();

    private EvaCommandFeedClient() {}

    private static void captureIfDue(float partialTick)
    {
        Minecraft minecraft = Minecraft.getInstance();
        EvaUnit01Entity eva = minecraft.player == null
                ? null : EvaPilotResolver.controlTarget(minecraft.player);
        if (!SeeleConfig.liveCockpitVideoEnabled()
                || !captureDemanded
                || minecraft.player == null || minecraft.level == null
                || minecraft.screen != null
                || eva == null
                || eva.isExperimentalUnit()
                || EvaPilotResolver.pilot(eva) != minecraft.player
                || !eva.isAlive())
        {
            return;
        }
        if (captureLevel != minecraft.level || captureEvaId != eva.getId())
        {
            captureLevel = minecraft.level;
            captureEvaId = eva.getId();
            nextCaptureNanos = 0;
        }
        long now = net.minecraft.Util.getNanos();
        long interval=1_000_000_000L / SeeleConfig.VIDEO_TARGET_FPS.get();
        if (now < nextCaptureNanos
                || !CAPTURE_IN_FLIGHT.compareAndSet(false, true))
        {
            return;
        }
        // Preserve cadence across render-frame rounding, without queuing a
        // catch-up burst after a pause or a slow encode.
        nextCaptureNanos = Math.max(nextCaptureNanos+interval,now+interval/4);

        NativeImage full;
        try
        {
            full = captureFirstPersonFrame(minecraft, partialTick);
        }
        catch (RuntimeException exception)
        {
            CAPTURE_IN_FLIGHT.set(false);
            ProjectSeele.LOGGER.warn(
                    "Unable to capture EVA command feed", exception);
            return;
        }
        int variant = eva.getUnitVariant();
        int sourceId = eva.getId();
        int generation = CONNECTION_GENERATION.get();
        Util.ioPool().execute(() -> encodeAndSend(
                minecraft, variant, generation, sourceId, full));
    }

    /**
     * Produces the pilot's optical view without changing the camera selected
     * on the pilot's monitor.  When the player is using third person, one
     * additional world+hand pass is rendered into a private target while the
     * normal framebuffer remains untouched.
     */
    private static NativeImage captureFirstPersonFrame(
            Minecraft minecraft, float partialTick)
    {
        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        int readBuffer=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER_BINDING);
        int drawBuffer=org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int width=SeeleConfig.VIDEO_CAPTURE_WIDTH.get()/16*16,height=width*9/16;
        if(firstPersonCaptureTarget==null)
            firstPersonCaptureTarget=new TextureTarget(width,height,true,Minecraft.ON_OSX);
        else if(firstPersonCaptureTarget.viewWidth!=width||firstPersonCaptureTarget.viewHeight!=height)
            firstPersonCaptureTarget.resize(width,height,Minecraft.ON_OSX);
        if (minecraft.options.getCameraType().isFirstPerson()&&!FirstBattleClient.active())
        {
            // Read back the stream-sized image, not a possible 4K/ultrawide display.
            int sourceWidth=mainTarget.viewWidth,sourceHeight=mainTarget.viewHeight;
            int cropWidth=Math.min(sourceWidth,sourceHeight*16/9),cropHeight=Math.min(sourceHeight,sourceWidth*9/16);
            int x=(sourceWidth-cropWidth)/2,y=(sourceHeight-cropHeight)/2;
            try
            {
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,mainTarget.frameBufferId);
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,firstPersonCaptureTarget.frameBufferId);
                org.lwjgl.opengl.GL30.glBlitFramebuffer(x,y,x+cropWidth,y+cropHeight,0,0,width,height,
                        org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT,org.lwjgl.opengl.GL11.GL_LINEAR);
                return Screenshot.takeScreenshot(firstPersonCaptureTarget);
            }
            finally
            {
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER,readBuffer);
                org.lwjgl.opengl.GL30.glBindFramebuffer(org.lwjgl.opengl.GL30.GL_DRAW_FRAMEBUFFER,drawBuffer);
            }
        }

        CameraType originalCamera = minecraft.options.getCameraType();
        var modelView=com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        var projection=new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        var sorting=com.mojang.blaze3d.systems.RenderSystem.getVertexSorting();
        var inverseView=new Matrix3f(com.mojang.blaze3d.systems.RenderSystem.getInverseViewRotationMatrix());
        modelView.pushPose();
        try
        {
            // This pass starts inside a GUI overlay. Its global model-view
            // matrix still contains the GUI far-plane translation; world
            // entities would otherwise be clipped despite submitting vertices.
            modelView.setIdentity();com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
            captureTargetOverride = firstPersonCaptureTarget;
            captureRenderPass = true;
            firstPersonCaptureTarget.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            firstPersonCaptureTarget.clear(Minecraft.ON_OSX);
            firstPersonCaptureTarget.bindWrite(true);
            minecraft.gameRenderer.renderLevel(
                    partialTick, Util.getNanos(), new PoseStack());
            // renderLevel already includes GameRenderer's first-person hand
            // pass.  Calling it a second time produces doubled arms and depth
            // flicker in the command-room feed.
            return Screenshot.takeScreenshot(firstPersonCaptureTarget);
        }
        finally
        {
            captureTargetOverride = null;
            captureRenderPass = false;
            minecraft.options.setCameraType(originalCamera);
            modelView.popPose();com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(projection,sorting);
            com.mojang.blaze3d.systems.RenderSystem.setInverseViewRotationMatrix(inverseView);
            mainTarget.bindWrite(true);
        }
    }

    /** Used only by the Minecraft render-target mixin during the extra pass. */
    public static RenderTarget captureTargetOverride()
    {
        return captureRenderPass || broadcastRenderPass ? captureTargetOverride : null;
    }

    /** True inside the R66 broadcast pass: the world drawn from the news camera, not from anyone's eyes. */
    public static boolean isBroadcastRenderPass()
    {
        return broadcastRenderPass;
    }

    /**
     * Draws one broadcast frame, at the start of a render tick before the normal frame, so the normal frame's own
     * camera setup puts everything back. The frame is captioned and compressed off the render thread and uploaded
     * on channel 3; a client that also stands at the command-room screens shows it at once.
     */
    static void captureBroadcastIfDue(float partialTick, int fps, int width, String[] captions, boolean sparse,
                                      boolean async, boolean windowSize)
    {
        Minecraft minecraft = Minecraft.getInstance();
        long now = net.minecraft.Util.getNanos();
        long interval = 1_000_000_000L / Math.max(1, fps);
        if (now < nextBroadcastNanos || captureRenderPass
                || sparse && now - lastBroadcastPassNanos < SPARSE_BROADCAST_NANOS
                || !BROADCAST_IN_FLIGHT.compareAndSet(false, true))
        {
            return;
        }
        nextBroadcastNanos = Math.max(nextBroadcastNanos + interval, now + interval / 4);
        lastBroadcastPassNanos = now;
        int generation = CONNECTION_GENERATION.get();
        boolean local = now - screensDrawnNanos < 2_000_000_000L;
        NativeImage full;
        long started = System.nanoTime();
        try
        {
            full = renderBroadcastFrame(minecraft, partialTick, width, windowSize,
                    async ? new BroadcastReadbackR66.Frame(generation, captions, local) : null);
        }
        catch (RuntimeException exception)
        {
            BROADCAST_IN_FLIGHT.set(false);
            ProjectSeele.LOGGER.warn("Unable to draw the NERV broadcast", exception);
            return;
        }
        BattleMapClientR66.passCost(System.nanoTime() - started, broadcastWorldNanos, broadcastReadNanos);
        if (full != null) Util.ioPool().execute(() -> encodeAndSendBroadcast(minecraft, generation, full, captions, local));
    }

    /** Switch broadcastOnlyInView: the broadcast screen was inside this client's view a moment ago. */
    static boolean broadcastInView()
    {
        return net.minecraft.Util.getNanos() - broadcastSeenNanos < BROADCAST_SEEN_NANOS;
    }

    /** A frame collected by BroadcastReadbackR66: rows top down, 0xRRGGBB with any alpha. */
    static void sendBroadcast(int generation, int[] pixels, int width, int height, String[] captions, boolean local)
    {
        Minecraft minecraft = Minecraft.getInstance();
        Util.ioPool().execute(() ->
        {
            for (int index = 0; index < pixels.length; index++) pixels[index] |= 0xFF000000;
            encodeAndSendBroadcast(minecraft, generation, pixels, width, height, captions, local);
        });
    }

    static void broadcastDropped()
    {
        BROADCAST_IN_FLIGHT.set(false);
    }

    /**
     * Draws the broadcast; read back at once, or with {@code later} set handed to BroadcastReadbackR66 (null returned).
     * With {@code windowSize} the world is drawn at the window's size (a shader pack then keeps its buffers as they
     * are) and shrunk on the card to {@code requestedWidth}.
     */
    private static NativeImage renderBroadcastFrame(Minecraft minecraft, float partialTick, int requestedWidth,
                                                    boolean windowSize, BroadcastReadbackR66.Frame later)
    {
        RenderTarget mainTarget = minecraft.getMainRenderTarget();
        int width = Math.max(320, requestedWidth / 16 * 16), height = width * 9 / 16;
        int drawWidth = windowSize ? mainTarget.width : width, drawHeight = windowSize ? mainTarget.height : height;
        broadcastTarget = sized(broadcastTarget, drawWidth, drawHeight, true);
        CameraType originalCamera = minecraft.options.getCameraType();
        boolean bob = minecraft.options.bobView().get();
        double tilt = minecraft.options.damageTiltStrength().get();
        // A helicopter shot can stand above the cloud layer, which would lay a grey sheet over the whole frame.
        net.minecraft.client.CloudStatus clouds = minecraft.options.cloudStatus().get();
        var modelView = com.mojang.blaze3d.systems.RenderSystem.getModelViewStack();
        var projection = new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
        var sorting = com.mojang.blaze3d.systems.RenderSystem.getVertexSorting();
        var inverseView = new Matrix3f(com.mojang.blaze3d.systems.RenderSystem.getInverseViewRotationMatrix());
        modelView.pushPose();
        try
        {
            modelView.setIdentity();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            // Third person: no hand, no cockpit, no hidden head on the camera's own Unit.
            minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            minecraft.options.bobView().set(false);
            minecraft.options.damageTiltStrength().set(0.0D);
            minecraft.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            captureTargetOverride = broadcastTarget;
            broadcastRenderPass = true;
            // The surface's day and night of the news camera, not of the operator in the cavern, and a light map
            // built for it (the light map is otherwise rebuilt once a tick, by whichever frame comes first).
            BattleMapClientR66.beginBroadcastPass(minecraft, partialTick);
            refreshLightMap(minecraft);
            broadcastTarget.setClearColor(0.0F, 0.0F, 0.0F, 1.0F);
            broadcastTarget.clear(Minecraft.ON_OSX);
            broadcastTarget.bindWrite(true);
            long world = System.nanoTime();
            minecraft.gameRenderer.renderLevel(partialTick, Util.getNanos(), new PoseStack());
            long read = System.nanoTime();
            broadcastWorldNanos = read - world;
            RenderTarget frame = windowSize ? shrinkBroadcast(broadcastTarget, width, height) : broadcastTarget;
            NativeImage full = null;
            if (later != null) BroadcastReadbackR66.issue(frame, later);
            else full = Screenshot.takeScreenshot(frame);
            broadcastReadNanos = System.nanoTime() - read;
            return full;
        }
        finally
        {
            BattleMapClientR66.endBroadcastPass();
            refreshLightMap(minecraft);
            captureTargetOverride = null;
            broadcastRenderPass = false;
            minecraft.options.setCameraType(originalCamera);
            minecraft.options.bobView().set(bob);
            minecraft.options.damageTiltStrength().set(tilt);
            minecraft.options.cloudStatus().set(clouds);
            modelView.popPose();
            com.mojang.blaze3d.systems.RenderSystem.applyModelViewMatrix();
            com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(projection, sorting);
            com.mojang.blaze3d.systems.RenderSystem.setInverseViewRotationMatrix(inverseView);
            mainTarget.bindWrite(true);
        }
    }

    private static void refreshLightMap(Minecraft minecraft)
    {
        ((com.projectseele.mixin.client.LightTextureRefreshR66Accessor) minecraft.gameRenderer.lightTexture())
                .seele$setUpdateLightTexture(true);
    }

    private static TextureTarget sized(TextureTarget target, int width, int height, boolean depth)
    {
        if (target == null) return new TextureTarget(width, height, depth, Minecraft.ON_OSX);
        if (target.viewWidth != width || target.viewHeight != height) target.resize(width, height, Minecraft.ON_OSX);
        return target;
    }

    /**
     * Switch broadcastWindowSize: the middle 16:9 of the window-sized frame, shrunk to width x height. Halved while it
     * is twice the width or more (each halving takes the mean of 2 x 2 pixels), then one last linear step.
     */
    private static RenderTarget shrinkBroadcast(RenderTarget source, int width, int height)
    {
        int cropWidth = Math.min(source.width, source.height * 16 / 9), cropHeight = Math.min(source.height, source.width * 9 / 16);
        int x0 = (source.width - cropWidth) / 2, y0 = (source.height - cropHeight) / 2, x1 = x0 + cropWidth, y1 = y0 + cropHeight;
        RenderTarget from = source;
        for (int step = 0; step < BROADCAST_HALVES.length && x1 - x0 >= width * 2; step++)
        {
            int w = (x1 - x0) / 2, h = (y1 - y0) / 2;
            TextureTarget half = BROADCAST_HALVES[step] = sized(BROADCAST_HALVES[step], w, h, false);
            blit(from, x0, y0, x1, y1, half, w, h);
            from = half;
            x0 = y0 = 0;
            x1 = w;
            y1 = h;
        }
        broadcastOut = sized(broadcastOut, width, height, false);
        blit(from, x0, y0, x1, y1, broadcastOut, width, height);
        return broadcastOut;
    }

    private static void blit(RenderTarget from, int x0, int y0, int x1, int y1, RenderTarget to, int width, int height)
    {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to.frameBufferId);
        GlStateManager._glBlitFrameBuffer(x0, y0, x1, y1, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
    }

    /**
     * Switch broadcastWindowSize: a window narrower than 16:9 keeps its middle 16:9, so the pass draws a taller view
     * (vertical field of view, degrees) for the camera's own field to fill the part that is kept.
     */
    public static double broadcastFov(double fov)
    {
        RenderTarget target = broadcastRenderPass ? captureTargetOverride : null;
        if (target == null || target.viewHeight <= 0) return fov;
        double aspect = target.viewWidth / (double) target.viewHeight;
        if (aspect >= 16.0D / 9.0D - 1.0E-3D) return fov;
        return Math.toDegrees(2.0D * Math.atan(Math.tan(Math.toRadians(fov) / 2.0D) * (16.0D / 9.0D) / aspect));
    }

    private static void encodeAndSendBroadcast(Minecraft minecraft, int generation, NativeImage full,
                                               String[] captions, boolean local)
    {
        int width = full.getWidth(), height = full.getHeight();
        int[] pixels;
        try (full)
        {
            pixels = full.getPixelsRGBA();
        }
        catch (RuntimeException exception)
        {
            BROADCAST_IN_FLIGHT.set(false);
            ProjectSeele.LOGGER.warn("Unable to encode the NERV broadcast", exception);
            return;
        }
        encodeAndSendBroadcast(minecraft, generation, pixels, width, height, captions, local);
    }

    private static void encodeAndSendBroadcast(Minecraft minecraft, int generation, int[] pixels, int width, int height,
                                               String[] captions, boolean local)
    {
        try
        {
            var raster = new com.projectseele.client.map.MonitorRasterR66(width, height, pixels);
            com.projectseele.client.map.BattleMapViewR66.stampBroadcast(raster, captions[0], captions[1], captions[2]);
            EvaFrameCodec.Encoded encoded = encodeJpeg(pixels, width, height);
            byte[] frame = encoded.bytes();
            if (frame.length <= ServerboundEvaVideoFramePacket.MAX_FRAME_BYTES)
            {
                int frameId = NEXT_CAPTURE_FRAME_ID.incrementAndGet();
                int chunks = EvaVideoFrameTransport.chunkCount(frame.length);
                minecraft.execute(() ->
                {
                    if (generation != CONNECTION_GENERATION.get() || minecraft.getConnection() == null) return;
                    for (int index = 0; index < chunks; index++)
                    {
                        SeeleNetwork.CHANNEL.sendToServer(new ServerboundEvaVideoFramePacket(BROADCAST, frameId,
                                index, chunks, frame.length, EvaVideoFrameTransport.chunk(frame, index)));
                    }
                    if (local) acceptFrame(BROADCAST, frame);
                });
            }
        }
        catch (IOException | RuntimeException exception)
        {
            ProjectSeele.LOGGER.warn("Unable to encode the NERV broadcast", exception);
        }
        finally
        {
            BROADCAST_IN_FLIGHT.set(false);
        }
    }

    /**
     * The pilot client cannot know whether a remote operator is watching the
     * command wall. Server demand keeps GPU readback and image compression at
     * zero cost in normal one-player testing.
     */
    public static void setCaptureDemand(boolean demanded)
    {
        captureDemanded = demanded;
    }


    /** Applies the server-authoritative power state; rendering eases to it. */
    public static void setCommandScreenMask(int visibleMask)
    {
        for (int screen = 0; screen < SCREEN_TARGET.length; screen++)
        {
            SCREEN_TARGET[screen] = (visibleMask & 1 << screen) != 0
                    ? 1.0F : 0.0F;
        }
        lastScreenTransitionNanos = net.minecraft.Util.getNanos();
        com.projectseele.client.map.CommandLaunchTrackClientR66.setOn(
                (visibleMask & 1 << com.projectseele.world.NervCommandDisplayState.ROUTE_SCREEN) != 0);
    }

    private static void updateCommandScreenTransitions()
    {
        long now = net.minecraft.Util.getNanos();
        float step = Math.min(1.0F,
                (now - lastScreenTransitionNanos)
                        / (float) SCREEN_TRANSITION_NANOS);
        lastScreenTransitionNanos = now;
        for (int screen = 0; screen < SCREEN_VISIBILITY.length; screen++)
        {
            float current = SCREEN_VISIBILITY[screen];
            float target = SCREEN_TARGET[screen];
            if (current < target)
            {
                SCREEN_VISIBILITY[screen] = Math.min(target, current + step);
            }
            else if (current > target)
            {
                SCREEN_VISIBILITY[screen] = Math.max(target, current - step);
            }
        }
    }

    private static void encodeAndSend(Minecraft minecraft, int variant,
                                      int generation, int sourceId, NativeImage full)
    {
        try (full)
        {
            EvaFrameCodec.Encoded encoded = encodeJpeg(full);
            byte[] png = encoded.bytes();
            compressionHint=encoded.quality();
            if (png.length <= ServerboundEvaVideoFramePacket.MAX_FRAME_BYTES)
            {
                int frameId = NEXT_CAPTURE_FRAME_ID.incrementAndGet();
                int chunks = EvaVideoFrameTransport.chunkCount(png.length);
                minecraft.execute(() -> sendFrameChunks(minecraft, variant,
                        generation, sourceId, frameId, chunks, png));
            }
        }
        catch (IOException | RuntimeException exception)
        {
            ProjectSeele.LOGGER.warn(
                    "Unable to encode EVA command feed", exception);
        }
        finally
        {
            CAPTURE_IN_FLIGHT.set(false);
        }
    }

    private static void sendFrameChunks(Minecraft minecraft, int variant,
                                        int generation, int sourceId, int frameId,
                                        int chunks, byte[] frame)
    {
        if (generation != CONNECTION_GENERATION.get()
                || !captureDemanded || minecraft.player == null
                || minecraft.level == null || minecraft.getConnection() == null)
        {
            return;
        }
        EvaUnit01Entity source=EvaPilotResolver.controlTarget(minecraft.player);
        if(source==null||source.getId()!=sourceId)return;
        for (int index = 0; index < chunks; index++)
        {
            SeeleNetwork.CHANNEL.sendToServer(
                    new ServerboundEvaVideoFramePacket(variant, frameId,
                            index, chunks, frame.length,
                            EvaVideoFrameTransport.chunk(frame, index)));
        }
    }

    public static void acceptFrameChunk(int variant, int frameId,
                                        int chunkIndex, int chunkCount,
                                        int totalBytes, byte[] chunk)
    {
        if (variant < EvaUnit01Entity.UNIT_00
                || variant > BROADCAST
                || !EvaVideoFrameTransport.validHeader(chunkIndex,
                chunkCount, totalBytes, chunk))
        {
            return;
        }
        EvaVideoFrameTransport.Assembly assembly = INCOMING_FRAMES[variant];
        if(HAS_FRAME_ID[variant]&&frameId!=NEWEST_FRAME_ID[variant]&&frameId-NEWEST_FRAME_ID[variant]<=0)return;
        if(HAS_FRAME_ID[variant]&&frameId==NEWEST_FRAME_ID[variant]&&assembly==null)return;
        NEWEST_FRAME_ID[variant]=frameId;HAS_FRAME_ID[variant]=true;
        if (assembly == null || assembly.expired(System.nanoTime())
                || !assembly.matches(frameId, chunkCount, totalBytes))
        {
            assembly = new EvaVideoFrameTransport.Assembly(frameId,
                    chunkCount, totalBytes);
            INCOMING_FRAMES[variant] = assembly;
        }
        if (!assembly.accept(chunkIndex, chunk))
        {
            INCOMING_FRAMES[variant] = null;
            return;
        }
        if (assembly.complete())
        {
            INCOMING_FRAMES[variant] = null;
            byte[] frame = assembly.join();
            if (frame != null)
            {
                acceptFrame(variant, frame);
            }
        }
    }

    public static void resetConnectionState()
    {
        captureDemanded = false;
        BattleMapClientR66.reset();
        CommandAlarmClientR66.reset();
        cityPhysicalRetractionFraction = 0;
        cityPhase = "STANDBY"; cityDepth = cityTargetDepth = 0; cityMaximumDepth = 1;
        cityTextureDirty = true;
        CONNECTION_GENERATION.incrementAndGet();
        captureLevel = null;
        captureEvaId = Integer.MIN_VALUE;
        for (int variant = 0; variant < INCOMING_FRAMES.length; variant++)
        {
            INCOMING_FRAMES[variant] = null;
            HAS_FRAME_ID[variant]=false;WAITING.get(variant).set(null);
            var decoded=DECODED.get(variant).getAndSet(null);
            if(decoded!=null)decoded.image().close();
        }
    }

    public static void acceptFrame(int variant, byte[] png)
    {
        if (!SeeleConfig.videoFrameRelayEnabled()
                || variant < EvaUnit01Entity.UNIT_00
                || variant > BROADCAST)
        {
            return;
        }
        if(EvaFrameCodec.inspect(png)==null)return;
        WAITING.get(variant).set(new QueuedFrame(png,CONNECTION_GENERATION.get()));
        startDecode(variant);
    }

    private static void startDecode(int variant)
    {
        if(!DECODING.get(variant).compareAndSet(false,true))return;
        Util.ioPool().execute(()->{
            try
            {
                QueuedFrame frame;
                while((frame=WAITING.get(variant).getAndSet(null))!=null)
                {
                    if(frame.generation()!=CONNECTION_GENERATION.get())continue;
                    // NativeImage.read(byte[]) copies the complete image onto
                    // LWJGL's small per-thread stack. Use heap-owned native input.
                    NativeImage image;
                    var input=org.lwjgl.system.MemoryUtil.memAlloc(frame.bytes().length);
                    try { input.put(frame.bytes()).flip();image=NativeImage.read(input); }
                    finally { org.lwjgl.system.MemoryUtil.memFree(input); }
                    if(!EvaFrameCodec.allowedSize(image.getWidth(),image.getHeight())
                            ||frame.generation()!=CONNECTION_GENERATION.get()||WAITING.get(variant).get()!=null)
                    {
                        image.close();continue;
                    }
                    var old=DECODED.get(variant).getAndSet(new DecodedFrame(image,frame.generation()));
                    if(old!=null)old.image().close();
                    scheduleUpload(variant);
                }
            }
            catch(IOException|RuntimeException failure)
            {
                ProjectSeele.LOGGER.warn("Rejected EVA command feed frame",failure);
            }
            finally
            {
                DECODING.get(variant).set(false);
                if(WAITING.get(variant).get()!=null)startDecode(variant);
            }
        });
    }

    private static void scheduleUpload(int variant)
    {
        if(!UPLOADING.get(variant).compareAndSet(false,true))return;
        Minecraft.getInstance().execute(()->{
            try
            {
                var frame=DECODED.get(variant).getAndSet(null);
                if(frame!=null)
                {
                    if(frame.generation()==CONNECTION_GENERATION.get())uploadFrame(variant,frame.image());
                    else frame.image().close();
                }
            }
            finally
            {
                UPLOADING.get(variant).set(false);
                if(DECODED.get(variant).get()!=null)scheduleUpload(variant);
            }
        });
    }

    private static void uploadFrame(int variant,NativeImage image)
    {
        try
        {
            Minecraft minecraft = Minecraft.getInstance();
            DynamicTexture texture = TEXTURES[variant];
            if(texture!=null&&(texture.getPixels()==null||texture.getPixels().getWidth()!=image.getWidth()
                    ||texture.getPixels().getHeight()!=image.getHeight()))
            {
                texture.close();texture=null;TEXTURES[variant]=null;
            }
            if (texture == null)
            {
                texture = new DynamicTexture(image);
                TEXTURES[variant] = texture;
                minecraft.getTextureManager().register(
                        TEXTURE_IDS[variant], texture);
            }
            else
            {
                texture.setPixels(image);
            }
            texture.upload();
            texture.setFilter(true, false);
            LAST_FRAME_NANOS[variant] = net.minecraft.Util.getNanos();
        }
        catch (RuntimeException exception)
        {
            if (image != null)
            {
                image.close();
            }
            ProjectSeele.LOGGER.warn(
                    "Rejected EVA command feed frame", exception);
        }
    }




    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event)
    {
        if (captureRenderPass || broadcastRenderPass)
        {
            return;
        }
        /*
         * Screens must be drawn before the translucent chunk layer.  Glass
         * writes depth, so the old AFTER_PARTICLES pass rejected every screen
         * fragment viewed through glass even though the glass was transparent.
         */
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS)
        {
            return;
        }
        // Chunk-layer stages also come in the shader pack's shadow pass. The screens' own targets bind the main picture
        // again afterwards, so the rest of the room was drawn into it as the sun sees it (owner, 12-08: screens and
        // alarm lamps in the air outside the second command room's windows).
        if (com.projectseele.client.render.ShaderShadowPassR44.active())
        {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null
                || !level.dimension().equals(GeoFrontCommands.GEOFRONT))
        {
            activeLevel = level;
            return;
        }
        boolean r52Headquarters=FacilityFrameClientR52.claimed(level);
        if(r52Headquarters&&!FacilityFrameClientR52.headquartersBound(level))return;
        boolean reserve = r52Headquarters && ReserveCommandHall.viewer(level,event.getCamera().getPosition());
        if(r52Headquarters&&!reserve&&!FacilityFrameClientR52.insidePyramid(level,event.getCamera().getPosition()))
        {return;}
        if (activeLevel != level)
        {
            activeLevel = level;
            for (int index = 0; index < LAST_FRAME_NANOS.length; index++)
            {
                LAST_FRAME_NANOS[index] = 0L;
            }
        }

        if (reserve)
        {
            renderReserveHall(event,minecraft,level);
            return;
        }

        var v2Centre = FacilitySchemaV2.CANDIDATE_CENTRES.get(
                FacilitySchemaV2.ACTIVE_CANDIDATE_INDEX);
        var v2Marker = v2Centre.offset(
                FacilityV2CommandInteriorDirector.MARKER_X,
                FacilityV2CommandInteriorDirector.MARKER_Y,
                FacilityV2CommandInteriorDirector.MARKER_Z);
        boolean facilityV2 = !r52Headquarters && level.getBlockState(v2Marker)
                .is(Blocks.RED_NETHER_BRICKS);
        boolean s20Marker = level.getBlockState(
                FacilityFrameClientR52.headquarters(level,S20CommandPresentationDirector.COMMAND_MARKER))
                .is(Blocks.STRUCTURE_VOID);
        /*
         * The marker lives six chunks behind the command seats and may reach
         * the client after the room itself at short render distance.  The
         * approved physical screen-control bank is an equally strict local
         * signature and keeps every display from vanishing during that load
         * window.
         */
        boolean s20Controls = level.getBlockState(
                FacilityFrameClientR52.headquarters(level,new net.minecraft.core.BlockPos(32, -407, 286)))
                .getBlock()
                instanceof net.minecraft.world.level.block.ButtonBlock;
        // The rebuilt bridge replaced the old buttons with five display consoles.
        // Its centre strip stays loaded with the seats when the distant marker is out of range.
        boolean s20 = s20Marker || s20Controls || r52Headquarters && level.getBlockState(
                FacilityFrameClientR52.headquarters(level, new net.minecraft.core.BlockPos(28, -409, 290)))
                .getBlock() instanceof com.projectseele.world.DeckConsoleBlockR66;
        if(r52Headquarters&&!s20)return;

        var origin = IntegratedNervMapBuilder.GEOFRONT_ORIGIN;
        var importedAnchor = origin.offset(0, 17, 58);
        boolean importedVideoWall = level.getBlockState(
                importedAnchor.offset(0, 4, -1)).is(Blocks.BLACK_CONCRETE)
                && level.getBlockState(importedAnchor.offset(-18, 4, -1))
                .is(Blocks.POLISHED_DEEPSLATE);
        var anchor = s20 ? FacilityFrameClientR52.headquarters(level,new net.minecraft.core.BlockPos(
                (int) S20CommandPresentationDirector.UPPER_SCREEN_X,
                (int) S20CommandPresentationDirector.UPPER_SCREEN_Y,
                (int) S20CommandPresentationDirector.UPPER_SCREEN_Z))
                : facilityV2 ? v2Centre.offset(1, -320, -36)
                : importedVideoWall ? importedAnchor
                : origin.offset(0, 7,
                        NervOperationsCentreBuilder.DISPLAY_Z + 1);
        if (minecraft.player.position().distanceToSqr(
                Vec3.atCenterOf(anchor)) > DISPLAY_RANGE_SQR)
        {
            return;
        }

        ensureStandbyTextures(minecraft);
        updateCommandScreenTransitions();
        if (s20)
        {
            ensureTacticalTexture(minecraft);
            ensureCityTexture(minecraft);
        }
        long now = net.minecraft.Util.getNanos();
        Vec3 camera = event.getCamera().getPosition();
        boolean battle = BattleMapClientR66.battleScreens();
        boolean live = CommandScreensR66.live(TEXTURES[BROADCAST] != null, LAST_FRAME_NANOS[BROADCAST], now);
        screensDrawnNanos = now;
        if (!(s20 && battle) && !broadcastRenderPass) broadcastSeenNanos = now;
        if (battle)
        {
            BattleMapClientR66.prepareMaps(minecraft, false);
        }
        if (s20 && battle)
        {
            renderBroadcast(event, level, minecraft, camera, live, now, CommandRoomR66.S20);
        }
        for (int variant = 0; variant < 3 && !(s20 && battle); variant++)
        {
            int content = CommandScreensR66.content(CommandScreensR66.LAYOUT_SMALL, variant, battle, live);
            ResourceLocation texture = slotTexture(content, variant, now);
            float[] rows = CommandScreensR66.rows(content, BattleMapClientR66.OBLIQUE_ASPECT);
            if (s20)
            {
                CommandRoomR66.Panel feed = CommandRoomR66.S20.feeds.get(variant);
                renderScreen(event.getPoseStack(), camera, place(level, CommandRoomR66.S20, feed), texture, minecraft,
                        feed.width(), feed.height(), feed.yaw(), feed.pitch(), SCREEN_VISIBILITY[variant]);
            }
            else if (facilityV2)
            {
                Vec3 centre = new Vec3(
                        v2Centre.getX() + V2_SCREEN_X[variant] + 0.5D,
                        V2_SCREEN_Y[variant],
                        v2Centre.getZ() + V2_SCREEN_Z[variant] + 0.56D);
                float width = V2_SCREEN_WIDTH[variant];
                renderScreen(event.getPoseStack(), camera, centre,
                        texture, minecraft, width,
                        width * ServerboundEvaVideoFramePacket.FRAME_HEIGHT
                                / ServerboundEvaVideoFramePacket.FRAME_WIDTH,
                        V2_SCREEN_YAW[variant],
                        V2_SCREEN_PITCH[variant], 1.0F, rows[0], rows[1]);
            }
            else
            {
                Vec3 centre = Vec3.atCenterOf(
                        anchor.offset(SCREEN_X[variant], 4, 0))
                        .add(0.0D, 0.0D, -0.48D);
                renderScreen(event.getPoseStack(), camera, centre,
                        texture, minecraft, SCREEN_WIDTH, SCREEN_HEIGHT,
                        0.0F, 0.0F, 1.0F, rows[0], rows[1]);
            }
        }
        if (s20 && battle && tacticalTexture != null)
        {
            // Owner 2026-11-30: the long pilot board lies flat, a table under the MAGI hologram.
            Vec3 table = FacilityFrameClientR52.headquarters(level, new Vec3(CommandScreensR66.TABLE_X,
                    CommandScreensR66.TABLE_Y, CommandScreensR66.TABLE_Z));
            ensureTacticalTableTexture(minecraft);
            renderScreen(event.getPoseStack(), camera, table, TACTICAL_TABLE_ID, minecraft,
                    CommandScreensR66.TABLE_WIDTH, CommandScreensR66.TABLE_LENGTH, S20_SCREEN_YAW, -90.0F,
                    SCREEN_VISIBILITY[3]);
            renderPilotStatusBoard(event.getPoseStack(), camera, minecraft, SCREEN_VISIBILITY[3], table, 0.0F, 90.0F, 1.0F);
        }
        else if (s20 && tacticalTexture != null)
        {
            renderScreen(event.getPoseStack(), camera, FacilityFrameClientR52.headquarters(level,new Vec3(
                            S20CommandPresentationDirector.LOWER_SCREEN_X,
                            S20CommandPresentationDirector.LOWER_SCREEN_Y,
                            S20CommandPresentationDirector.LOWER_SCREEN_Z)),
                    TACTICAL_TEXTURE_ID, minecraft, 15.0F, 40.5F,
                    S20_SCREEN_YAW, S20_LOWER_SCREEN_PITCH,
                    SCREEN_VISIBILITY[3]);
            renderPilotStatusBoard(event.getPoseStack(), camera, minecraft, SCREEN_VISIBILITY[3],
                    FacilityFrameClientR52.headquarters(level,new Vec3(
                        S20CommandPresentationDirector.LOWER_SCREEN_X,S20CommandPresentationDirector.LOWER_SCREEN_Y,
                        S20CommandPresentationDirector.LOWER_SCREEN_Z)),0.0F,-S20_LOWER_SCREEN_PITCH,1.0F);
        }
        if (s20 && cityTexture != null)
        {
            renderScreen(event.getPoseStack(), camera, FacilityFrameClientR52.headquarters(level,new Vec3(
                            S20CommandPresentationDirector.CITY_STATUS_CENTRE_X,
                            (S20CommandPresentationDirector.CITY_STATUS_FACE_TOP
                                    + S20CommandPresentationDirector
                                    .CITY_STATUS_FACE_BOTTOM) * 0.5D,
                            S20CommandPresentationDirector.CITY_STATUS_Z)),
                    CITY_TEXTURE_ID, minecraft, 38.0F, 12.5F,
                    180.0F, 0.0F, SCREEN_VISIBILITY[4]);
        }
        if (s20)
        {
            float main = battle ? SCREEN_VISIBILITY[0] * SCREEN_VISIBILITY[0] * (3.0F - 2.0F * SCREEN_VISIBILITY[0]) : 0.0F;
            CommandAlarmClientR66.render(event.getPoseStack(), event.getCamera(), minecraft, level, main, CommandRoomR66.S20);
            com.projectseele.client.map.CommandLaunchTrackClientR66.render(event.getPoseStack(), camera, minecraft, level, CommandRoomR66.S20);
            com.projectseele.client.map.MagiScreenR66.render(event.getPoseStack(), camera, minecraft, level, CommandRoomR66.S20, SCREEN_VISIBILITY[0] > .5F);
        }
        if (s20 && battle)
        {
            // Last, so its lines blend over the board and the city wall behind it.
            BattleHologramClientR66.render(event.getPoseStack(), event.getCamera(),
                    position -> FacilityFrameClientR52.headquarters(level, position), minecraft,
                    BattleMapClientR66.contacts(), SCREEN_VISIBILITY[1], SCREEN_VISIBILITY[2],
                    BattleMapClientR66.broadcastCaption());
        }
    }

    private static ResourceLocation feedTexture(int variant,long now)
    {
        boolean live = TEXTURES[variant]!=null && now-LAST_FRAME_NANOS[variant]<=FRAME_STALE_NANOS;
        return live ? TEXTURE_IDS[variant] : STANDBY_TEXTURE_IDS[variant];
    }

    /** The texture for a screen's content (CommandScreensR66). */
    private static ResourceLocation slotTexture(int content, int variant, long now)
    {
        return switch (content)
        {
            case CommandScreensR66.BROADCAST -> TEXTURE_IDS[BROADCAST];
            case CommandScreensR66.MAP_PLAN -> BattleMapClientR66.PLAN_ID;
            case CommandScreensR66.MAP_UPPER, CommandScreensR66.MAP_LOWER, CommandScreensR66.MAP_CROP ->
                    BattleMapClientR66.OBLIQUE_ID;
            default -> feedTexture(variant, now);
        };
    }

    /** Where a room's screen stands in this world: its frame's position, with the headquarters offset where it takes one. */
    private static Vec3 place(ClientLevel level, CommandRoomR66 room, CommandRoomR66.Panel panel)
    {
        Vec3 at = new Vec3(panel.x(), panel.y(), panel.z());
        return room.headquarters ? FacilityFrameClientR52.headquarters(level, at) : at;
    }

    /**
     * A room's main screen with the battle screens on: the live broadcast, or the plan map while no broadcast arrives.
     * Screen 0's button powers it. Both rooms show the one broadcast texture; the pass that draws it runs while a
     * room's broadcast screen is in this client's view (switch broadcastOnlyInView), not once per room.
     */
    private static void renderBroadcast(RenderLevelStageEvent event, ClientLevel level, Minecraft minecraft, Vec3 camera,
                                        boolean live, long now, CommandRoomR66 room)
    {
        CommandRoomR66.Panel screen = room.broadcast;
        Vec3 centre = place(level, room, screen);
        int content = CommandScreensR66.content(CommandScreensR66.LAYOUT_S20, 0, true, live);
        renderScreen(event.getPoseStack(), camera, centre, slotTexture(content, 0, now), minecraft, screen.width(),
                screen.height(), screen.yaw(), screen.pitch(), SCREEN_VISIBILITY[0]);
        if (broadcastRenderPass || event.getFrustum() == null) return;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (double[] corner : screen.corners())
        {
            minX = Math.min(minX, corner[0]); minY = Math.min(minY, corner[1]); minZ = Math.min(minZ, corner[2]);
            maxX = Math.max(maxX, corner[0]); maxY = Math.max(maxY, corner[1]); maxZ = Math.max(maxZ, corner[2]);
        }
        Vec3 shift = centre.subtract(screen.x(), screen.y(), screen.z());
        var box = new net.minecraft.world.phys.AABB(minX, minY, minZ, maxX, maxY, maxZ).move(shift).inflate(0.05D);
        if (event.getFrustum().isVisible(box)) broadcastSeenNanos = now;
    }

    /**
     * The reserve hall (ReserveCommandHall, lights on), on its frame (CommandRoomR66.RESERVE; owner 2026-12-06): on the
     * black front wall the broadcast with the alert panels beside it while the battle screens are on, else the three
     * pilot feeds with the city status under them; the launch-route screen in the right front corner; in the left
     * front corner the MAGI tactical map (the S20 hologram's stand-in, on its button) with the battle screens on, else
     * the pilot status board.
     */
    private static void renderReserveHall(RenderLevelStageEvent event, Minecraft minecraft, ClientLevel level)
    {
        CommandRoomR66 room = CommandRoomR66.RESERVE;
        ensureStandbyTextures(minecraft);
        ensureTacticalTexture(minecraft);
        ensureCityTexture(minecraft);
        updateCommandScreenTransitions();
        long now = net.minecraft.Util.getNanos();
        Vec3 camera = event.getCamera().getPosition();
        var poses = event.getPoseStack();
        boolean battle = BattleMapClientR66.battleScreens();
        boolean live = CommandScreensR66.live(TEXTURES[BROADCAST] != null, LAST_FRAME_NANOS[BROADCAST], now);
        screensDrawnNanos = now;
        if (!battle && !broadcastRenderPass) broadcastSeenNanos = now;
        if (battle)
        {
            BattleMapClientR66.prepareMaps(minecraft, true);
            renderBroadcast(event, level, minecraft, camera, live, now, room);
        }
        // (the feeds and the city's strip reach past the MAGI's wide screen, so they make way for it)
        else if (com.projectseele.client.map.MagiScreenR66.main() < 1.0F || SCREEN_VISIBILITY[0] <= .5F)
        {
            for (int unit = 0; unit < 3; unit++)
            {
                CommandRoomR66.Panel feed = room.feeds.get(unit);
                renderScreen(poses, camera, place(level, room, feed), feedTexture(unit, now), minecraft, feed.width(),
                        feed.height(), feed.yaw(), feed.pitch(), SCREEN_VISIBILITY[unit]);
            }
            CommandRoomR66.Panel city = room.feeds.get(1);
            renderScreen(poses, camera, new Vec3(city.x(), RESERVE_CITY_Y, city.z()), CITY_TEXTURE_ID, minecraft,
                    RESERVE_CITY_WIDTH, RESERVE_CITY_HEIGHT, city.yaw(), 0.0F, SCREEN_VISIBILITY[4]);
        }
        CommandRoomR66.Panel corner = room.tactical;
        Vec3 cornerAt = place(level, room, corner);
        if (battle)
        {
            renderScreen(poses, camera, cornerAt, BattleMapClientR66.CORNER_ID, minecraft, corner.width(), corner.height(),
                    corner.yaw(), corner.pitch(), SCREEN_VISIBILITY[1]);
        }
        else if (tacticalTexture != null)
        {
            // The board keeps its own proportions at the corner screen's height.
            float scale = corner.height() / 40.5F;
            renderScreen(poses, camera, cornerAt, TACTICAL_TEXTURE_ID, minecraft, 15.0F * scale, 40.5F * scale,
                    corner.yaw(), corner.pitch(), SCREEN_VISIBILITY[3]);
            renderPilotStatusBoard(poses, camera, minecraft, SCREEN_VISIBILITY[3], cornerAt, corner.yaw() + 180.0F,
                    -corner.pitch(), scale);
        }
        float main = battle ? SCREEN_VISIBILITY[0] * SCREEN_VISIBILITY[0] * (3.0F - 2.0F * SCREEN_VISIBILITY[0]) : 0.0F;
        CommandAlarmClientR66.render(poses, event.getCamera(), minecraft, level, main, room);
        com.projectseele.client.map.CommandLaunchTrackClientR66.render(poses, camera, minecraft, level, room);
        com.projectseele.client.map.MagiScreenR66.render(poses, camera, minecraft, level, room, SCREEN_VISIBILITY[0] > .5F);
    }

    /** Receives the server-sampled fleet telemetry for the tactical board. */
    public static void setPilotStatus(
            ClientboundPilotStatusPacket.Unit[] units,
            String phase, int depth, int targetDepth, int maximumDepth,
            float physicalRetractionFraction,
            String towerState, boolean towerStocked, int towerLiftPercent)
    {
        pilotStatus = units;
        armamentState = towerState == null ? "OFFLINE" : towerState;
        armamentStocked = towerStocked;
        armamentLiftPercent = Mth.clamp(towerLiftPercent, 0, 100);
        String safePhase = phase == null ? "UNKNOWN" : phase;
        int safeMaximum = Math.max(1, maximumDepth);
        float safePhysicalFraction = Float.isFinite(physicalRetractionFraction) && physicalRetractionFraction >= 0
                ? Mth.clamp(physicalRetractionFraction, 0, 1) : cityPhysicalRetractionFraction;
        if (!safePhase.equals(cityPhase) || cityDepth != depth
                || cityTargetDepth != targetDepth
                || cityMaximumDepth != safeMaximum
                || Float.compare(cityPhysicalRetractionFraction, safePhysicalFraction) != 0)
        {
            cityPhase = safePhase;
            cityDepth = Math.max(0, depth);
            cityTargetDepth = Math.max(0, targetDepth);
            cityMaximumDepth = safeMaximum;
            cityPhysicalRetractionFraction = safePhysicalFraction;
            cityTextureDirty = true;
        }
    }

    private static EvaFrameCodec.Encoded encodeJpeg(NativeImage image) throws IOException
    {
        return encodeJpeg(image.getPixelsRGBA(), image.getWidth(), image.getHeight());
    }

    /** ABGR pixels (NativeImage order) to the budgeted JPEG; the array is rewritten as RGB on the way. */
    private static EvaFrameCodec.Encoded encodeJpeg(int[] rgb, int width, int height) throws IOException
    {
        for (int i = 0; i < rgb.length; i++)
        {
            int abgr = rgb[i];
            rgb[i] = (abgr & 0xFF) << 16
                    | (abgr >> 8 & 0xFF) << 8
                    | abgr >> 16 & 0xFF;
        }
        BufferedImage buffered = new BufferedImage(
                width, height, BufferedImage.TYPE_INT_RGB);
        buffered.setRGB(0, 0, width, height, rgb, 0, width);

        return EvaFrameCodec.encode(buffered,
                Math.min(SeeleConfig.VIDEO_JPEG_QUALITY.get().floatValue(),compressionHint+.01F),
                SeeleConfig.VIDEO_FRAME_BUDGET_KIB.get()*1024);
    }

    /**
     * Draws pilot telemetry on the lower orange board.
     *
     * <p>The board used to be a static painted texture, so it never said
     * anything about the three pilots it exists to monitor.  Text is laid on
     * the same authored plane as the raster and collapses with it when the
     * operator switches the screen off.</p>
     */
    private static void renderPilotStatusBoard(
            PoseStack poseStack, Vec3 camera, Minecraft minecraft,
            float visibility, Vec3 actual, float yaw, float pitch, float scale)
    {
        float eased = visibility * visibility * (3.0F - 2.0F * visibility);
        if (eased <= 0.05F)
        {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(actual.x-camera.x,actual.y-camera.y,actual.z-camera.z);
        /*
         * The raster plane is built as yaw 180 then pitch.  Conjugating that
         * pair by the yaw leaves a single opposite X rotation, which lands the
         * glyphs on the same plane while keeping the transform right-handed:
         * mirroring it instead reverses the winding and the text render type
         * culls every quad away.
         */
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.scale(scale,scale,scale);
        poseStack.translate(0.0D, 0.0D, -0.03D);
        poseStack.scale(1.0F, eased, 1.0F);
        poseStack.scale(-TACTICAL_TEXT_SCALE, -TACTICAL_TEXT_SCALE,
                TACTICAL_TEXT_SCALE);

        MultiBufferSource.BufferSource buffers =
                minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;
        Matrix4f pose = poseStack.last().pose();
        int amber = 0xFFF6A020;
        int rule = 0xFF6B4418;
        int label = 0xFF9FB2BD;
        int value = 0xFFE6ECEF;
        int alert = 0xFFFF4C4C;

        int row = 0;
        row = line(font, pose, buffers, row,
                "NERV MAGI / PILOT STATUS", amber);
        row = line(font, pose, buffers, row,
                "===============================", rule);
        ClientboundPilotStatusPacket.Unit[] units = pilotStatus;
        for (int variant = 0; variant < 3; variant++)
        {
            ClientboundPilotStatusPacket.Unit unit =
                    units == null || variant >= units.length
                            ? null : units[variant];
            int[] tint = UNIT_COLOURS[variant];
            int unitColour = 0xFF000000 | tint[0] << 16
                    | tint[1] << 8 | tint[2];
            if (unit == null)
            {
                row = line(font, pose, buffers, row,
                        String.format(Locale.ROOT, "EVA-%02d  AWAITING MAGI LINK",
                                variant), unitColour);
                row++;
                continue;
            }
            row = line(font, pose, buffers, row, String.format(Locale.ROOT,
                    "EVA-%02d  %s", variant, unit.phase()), unitColour);
            if (!unit.present())
            {
                row = line(font, pose, buffers, row,
                        "  NO CANONICAL CHASSIS", alert);
                row = line(font, pose, buffers, row,
                        "-------------------------------", rule);
                continue;
            }
            row = line(font, pose, buffers, row, String.format(Locale.ROOT,
                    "  PILOT  %s", unit.pilot().isEmpty()
                            ? "NONE / DUMMY PLUG" : unit.pilot()),
                    unit.pilot().isEmpty() ? label : value);
            row = line(font, pose, buffers, row, String.format(Locale.ROOT,
                    "  SYNC   %s   AT %4.0f/%4.0f",
                    unit.sync() < 0 ? "----" : String.format(Locale.ROOT, "%.1f%%", unit.sync()), unit.atEnergy(),
                    unit.atCapacity()), value);
            row = line(font, pose, buffers, row, String.format(Locale.ROOT,
                    "  POWER  %s", powerLabel(unit)),
                    unit.externalPower() ? value : amber);
            // R66: with the battle screens on, the column says whether the Unit is on the battle map.
            boolean battleScreens = BattleMapClientR66.battleScreens();
            row = line(font, pose, buffers, row, String.format(Locale.ROOT,
                    "  HULL   %4.0f / %4.0f   %s %s",
                    unit.health(), unit.maxHealth(), battleScreens ? "MAP" : "FEED",
                    battleScreens ? (unit.liveFeed() ? "TRACK" : "----") : unit.liveFeed() ? "LIVE" : "STBY"), value);
            if (unit.berserk())
            {
                row = line(font, pose, buffers, row,
                        "  *** BERSERK - NO CONTROL ***", alert);
            }
            row = line(font, pose, buffers, row,
                    "-------------------------------", rule);
        }
        row = line(font, pose, buffers, row,
                "GEOFRONT COMMAND LINK   ONLINE", amber);
        row++;
        row = line(font, pose, buffers, row,
                String.format(Locale.ROOT,
                        "ARMAMENT TOWER  %-12s %3d%%",
                        armamentState, armamentLiftPercent), amber);
        line(font, pose, buffers, row,
                "PALLET RIFLE    "
                        + (armamentStocked ? "LOADED" : "ISSUED / EMPTY"),
                armamentStocked ? value : alert);
        buffers.endBatch();
        poseStack.popPose();
    }

    private static int line(Font font, Matrix4f pose,
                            MultiBufferSource.BufferSource buffers,
                            int row, String text, int colour)
    {
        font.drawInBatch(text, TACTICAL_LEFT,
                TACTICAL_TOP + row * TACTICAL_LINE_HEIGHT, colour, false,
                pose, buffers, Font.DisplayMode.POLYGON_OFFSET, 0,
                LightTexture.FULL_BRIGHT);
        return row + 1;
    }

    private static String powerLabel(ClientboundPilotStatusPacket.Unit unit)
    {
        if (unit.externalPower())
        {
            return "EXTERNAL UMBILICAL";
        }
        int seconds = Math.max(0, unit.powerTicks()) / 20;
        return String.format(Locale.ROOT, "INTERNAL %02d:%02d",
                seconds / 60, seconds % 60);
    }

    /**
     * The flat board's raster: the same frame, bands and grid as the standing board on a dark glass plate, a little
     * of the well's lit floor showing through it, so it reads as a table under the hologram. The plate stays dark
     * enough for the pilot rows over the green-lit glass below.
     */
    private static void ensureTacticalTableTexture(Minecraft minecraft)
    {
        if (tacticalTableTexture != null)
        {
            return;
        }
        NativeImage image = new NativeImage(192, 384, false);
        int plate = rgba(4, 6, 8, 210);
        int grid = rgba(110, 55, 24, 235);
        int amber = rgba(246, 150, 32, 255);
        int red = rgba(215, 45, 42, 255);
        int dim = rgba(110, 55, 24, 200);
        for (int y = 0; y < image.getHeight(); y++)
        {
            for (int x = 0; x < image.getWidth(); x++)
            {
                image.setPixelRGBA(x, y, x % 24 == 0 || y % 24 == 0 ? grid : plate);
            }
        }
        fillRect(image, 0, 0, 192, 4, amber);
        fillRect(image, 0, 380, 192, 4, amber);
        fillRect(image, 0, 0, 4, 384, amber);
        fillRect(image, 188, 0, 4, 384, amber);
        fillRect(image, 14, 30, 164, 2, red);
        for (int unit = 0; unit < 3; unit++)
        {
            int top = 52 + unit * 104;
            fillRect(image, 14, top, 164, 1, dim);
            fillRect(image, 14, top + 96, 164, 1, dim);
        }
        fillRect(image, 14, 356, 164, 2, red);
        tacticalTableTexture = new DynamicTexture(image);
        tacticalTableTexture.setFilter(true, false);
        minecraft.getTextureManager().register(TACTICAL_TABLE_ID, tacticalTableTexture);
    }

    private static void ensureTacticalTexture(Minecraft minecraft)
    {
        if (tacticalTexture != null)
        {
            return;
        }
        NativeImage image = new NativeImage(192, 384, false);
        int background = rgba(4, 6, 8, 255);
        int amber = rgba(246, 150, 32, 255);
        int red = rgba(215, 45, 42, 255);
        int dim = rgba(70, 35, 20, 255);
        for (int y = 0; y < image.getHeight(); y++)
        {
            for (int x = 0; x < image.getWidth(); x++)
            {
                boolean grid = x % 24 == 0 || y % 24 == 0;
                image.setPixelRGBA(x, y, grid ? dim : background);
            }
        }
        fillRect(image, 0, 0, 192, 4, amber);
        fillRect(image, 0, 380, 192, 4, amber);
        fillRect(image, 0, 0, 4, 384, amber);
        fillRect(image, 188, 0, 4, 384, amber);
        /*
         * Backdrop only.  The former painted bars and tactical diamond sat
         * where the pilot rows are now drawn and read as data they were not:
         * three faint bands mark the unit blocks and nothing else claims to
         * mean anything.
         */
        fillRect(image, 14, 30, 164, 2, red);
        for (int unit = 0; unit < 3; unit++)
        {
            int top = 52 + unit * 104;
            fillRect(image, 14, top, 164, 1, dim);
            fillRect(image, 14, top + 96, 164, 1, dim);
        }
        fillRect(image, 14, 356, 164, 2, red);
        tacticalTexture = new DynamicTexture(image);
        tacticalTexture.setFilter(true, false);
        minecraft.getTextureManager().register(
                TACTICAL_TEXTURE_ID, tacticalTexture);
    }

    /**
     * Animated cross-section of the armoured Tokyo-3 blocks retracting into
     * GeoFront.  The rear wall is intentionally a model, not another page of
     * status text: each server telemetry update moves the tower silhouettes
     * along their guide shafts toward the reported depth.
     */
    private static void ensureCityTexture(Minecraft minecraft)
    {
        if (cityTexture != null && !cityTextureDirty)
        {
            return;
        }
        NativeImage image = new NativeImage(
                CITY_TEXTURE_WIDTH, CITY_TEXTURE_HEIGHT, false);
        int background = rgba(2, 9, 15, 255);
        int grid = rgba(8, 39, 52, 255);
        int cyan = rgba(75, 229, 240, 255);
        int dimCyan = rgba(14, 79, 91, 255);
        int amber = rgba(249, 155, 28, 255);
        int red = rgba(223, 54, 48, 255);
        for (int y = 0; y < CITY_TEXTURE_HEIGHT; y++)
        {
            for (int x = 0; x < CITY_TEXTURE_WIDTH; x++)
            {
                boolean major = x % 64 == 0 || y % 64 == 0;
                boolean minor = x % 16 == 0 || y % 16 == 0;
                image.setPixelRGBA(x, y,
                        major ? dimCyan : minor ? grid : background);
            }
        }
        fillRect(image, 0, 0, CITY_TEXTURE_WIDTH, 4, amber);
        fillRect(image, 0, CITY_TEXTURE_HEIGHT - 4,
                CITY_TEXTURE_WIDTH, 4, amber);
        fillRect(image, 0, 0, 4, CITY_TEXTURE_HEIGHT, amber);
        fillRect(image, CITY_TEXTURE_WIDTH - 4, 0,
                4, CITY_TEXTURE_HEIGHT, amber);

        String title = "CITY RETRACTION MONITOR";
        int titleScale = 4;
        int titleWidth = title.length() * 6 * titleScale - titleScale;
        drawMonitorText(image, (CITY_TEXTURE_WIDTH - titleWidth) / 2,
                13, title, titleScale, amber);

        /*
         * Keep a dedicated header band.  At the former surfaceY=72 the
         * tallest 65-pixel tower started at y=12 and crossed the four-times
         * scale title at y=13.  The city now begins below y=64 while retaining
         * enough shaft travel to make retraction legible.
         */
        int surfaceY = 126;
        int chamberY = 222;
        fillRect(image, 24, surfaceY, CITY_TEXTURE_WIDTH - 48, 3, cyan);
        fillRect(image, 24, chamberY, CITY_TEXTURE_WIDTH - 48, 3, cyan);
        for (int shaftX = 48; shaftX < CITY_TEXTURE_WIDTH - 40;
             shaftX += 48)
        {
            fillRect(image, shaftX, surfaceY + 4, 1,
                    chamberY - surfaceY - 5, dimCyan);
            for (int y = surfaceY + 8; y < chamberY - 5; y += 12)
            {
                fillRect(image, shaftX - 2, y, 5, 2, dimCyan);
            }
        }

        float depthFraction = cityPhysicalRetractionFraction;
        float targetFraction = Math.min(1.0F,
                cityTargetDepth / (float) Math.max(1, cityMaximumDepth));
        int deckY = surfaceY + 5
                + Math.round(depthFraction * (chamberY - surfaceY - 25));
        int targetY = surfaceY + 5
                + Math.round(targetFraction * (chamberY - surfaceY - 25));
        fillRect(image, 28, targetY, CITY_TEXTURE_WIDTH - 56, 2, amber);

        int[] towerHeight = {28, 48, 34, 60, 40, 52, 30, 65, 38, 55,
                31, 46, 58, 36};
        int[] towerWidth = {25, 30, 22, 34, 26, 29, 23, 35, 24, 31,
                22, 28, 33, 25};
        for (int index = 0; index < towerHeight.length; index++)
        {
            int x = 38 + index * 49;
            int width = towerWidth[index];
            int height = towerHeight[index];
            int top = Math.max(64, deckY - height);
            height = deckY - top;
            drawCityTower(image, x, top, width, height, cyan, dimCyan,
                    background);
        }
        fillRect(image, 25, deckY, CITY_TEXTURE_WIDTH - 50, 5, cyan);
        fillRect(image, 25, deckY + 5, CITY_TEXTURE_WIDTH - 50, 3,
                dimCyan);
        int stateColour = cityPhase.contains("FAULT")
                || cityPhase.contains("ABORT") ? red : amber;
        fillRect(image, 28, 44, 150, 5, stateColour);
        fillRect(image, CITY_TEXTURE_WIDTH - 178, 44, 150, 5,
                stateColour);

        if (cityTexture == null)
        {
            cityTexture = new DynamicTexture(image);
            minecraft.getTextureManager().register(
                    CITY_TEXTURE_ID, cityTexture);
        }
        else
        {
            NativeImage previous = cityTexture.getPixels();
            cityTexture.setPixels(image);
            if (previous != null)
            {
                previous.close();
            }
            cityTexture.upload();
        }
        cityTexture.setFilter(true, false);
        cityTextureDirty = false;
    }

    private static void drawCityTower(NativeImage image, int x, int y,
                                      int width, int height,
                                      int outline, int dim, int background)
    {
        fillRect(image, x + 3, y + 4, width, height, dim);
        fillRect(image, x, y, width, height, background);
        fillRect(image, x, y, width, 2, outline);
        fillRect(image, x, y, 2, height, outline);
        fillRect(image, x + width - 2, y, 2, height, outline);
        fillRect(image, x, y + height - 2, width, 2, outline);
        fillRect(image, x + 4, y + 5, width - 8, 2, dim);
        for (int floor = y + 12; floor < y + height - 4; floor += 9)
        {
            fillRect(image, x + 4, floor, width - 8, 1, dim);
        }
    }

    private static void drawMonitorText(NativeImage image, int x, int y,
                                        String text, int scale, int colour)
    {
        int cursor = x;
        for (int index = 0; index < text.length(); index++)
        {
            int[] rows = monitorGlyph(text.charAt(index));
            for (int row = 0; row < rows.length; row++)
            {
                for (int column = 0; column < 5; column++)
                {
                    if ((rows[row] & 1 << (4 - column)) != 0)
                    {
                        fillRect(image, cursor + column * scale,
                                y + row * scale, scale, scale, colour);
                    }
                }
            }
            cursor += 6 * scale;
        }
    }

    private static int[] monitorGlyph(char character)
    {
        return switch (character)
        {
            case 'A' -> new int[] {14, 17, 17, 31, 17, 17, 17};
            case 'C' -> new int[] {14, 17, 16, 16, 16, 17, 14};
            case 'E' -> new int[] {31, 16, 16, 30, 16, 16, 31};
            case 'I' -> new int[] {31, 4, 4, 4, 4, 4, 31};
            case 'M' -> new int[] {17, 27, 21, 21, 17, 17, 17};
            case 'N' -> new int[] {17, 25, 25, 21, 19, 19, 17};
            case 'O' -> new int[] {14, 17, 17, 17, 17, 17, 14};
            case 'R' -> new int[] {30, 17, 17, 30, 20, 18, 17};
            case 'T' -> new int[] {31, 4, 4, 4, 4, 4, 4};
            case 'Y' -> new int[] {17, 17, 10, 4, 4, 4, 4};
            default -> new int[] {0, 0, 0, 0, 0, 0, 0};
        };
    }

    private static void ensureStandbyTextures(Minecraft minecraft)
    {
        for (int variant = 0; variant < STANDBY_TEXTURES.length; variant++)
        {
            if (STANDBY_TEXTURES[variant] != null)
            {
                continue;
            }
            NativeImage image = new NativeImage(
                    ServerboundEvaVideoFramePacket.FRAME_WIDTH,
                    ServerboundEvaVideoFramePacket.FRAME_HEIGHT, false);
            paintStandby(image, variant);
            DynamicTexture texture = new DynamicTexture(image);
            texture.setFilter(true, false);
            STANDBY_TEXTURES[variant] = texture;
            minecraft.getTextureManager().register(
                    STANDBY_TEXTURE_IDS[variant], texture);
        }
    }

    private static void paintStandby(NativeImage image, int variant)
    {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] colour = UNIT_COLOURS[variant];
        int accent = rgba(colour[0], colour[1], colour[2], 255);
        int dim = rgba(colour[0] / 4, colour[1] / 4, colour[2] / 4, 255);
        int background = rgba(5, 9, 12, 255);
        for (int y = 0; y < height; y++)
        {
            for (int x = 0; x < width; x++)
            {
                boolean scan = y % 8 == 0;
                boolean grid = x % 20 == 0 || y % 20 == 0;
                image.setPixelRGBA(x, y, scan || grid ? dim : background);
            }
        }
        fillRect(image, 0, 0, width, 3, accent);
        fillRect(image, 0, height - 3, width, 3, accent);
        fillRect(image, 0, 0, 3, height, accent);
        fillRect(image, width - 3, 0, 3, height, accent);
        fillRect(image, 8, 8, 36, 4, accent);
        fillRect(image, width - 44, 8, 36, 4, accent);
        drawDigit(image, 58, 27, 0, accent);
        drawDigit(image, 82, 27, variant, accent);
        for (int bar = 0; bar < 7; bar++)
        {
            fillRect(image, 24 + bar * 17, 72, 11, 3,
                    bar < 2 ? accent : dim);
        }
    }

    private static void drawDigit(NativeImage image, int x, int y,
                                  int digit, int colour)
    {
        int mask = switch (digit)
        {
            case 1 -> 0b0000110;
            case 2 -> 0b1011011;
            default -> 0b0111111;
        };
        if ((mask & 0b0000001) != 0)
        {
            fillRect(image, x + 3, y, 13, 3, colour);
        }
        if ((mask & 0b0000010) != 0)
        {
            fillRect(image, x + 16, y + 3, 3, 12, colour);
        }
        if ((mask & 0b0000100) != 0)
        {
            fillRect(image, x + 16, y + 18, 3, 12, colour);
        }
        if ((mask & 0b0001000) != 0)
        {
            fillRect(image, x + 3, y + 30, 13, 3, colour);
        }
        if ((mask & 0b0010000) != 0)
        {
            fillRect(image, x, y + 18, 3, 12, colour);
        }
        if ((mask & 0b0100000) != 0)
        {
            fillRect(image, x, y + 3, 3, 12, colour);
        }
        if ((mask & 0b1000000) != 0)
        {
            fillRect(image, x + 3, y + 15, 13, 3, colour);
        }
    }

    private static void fillRect(NativeImage image, int x, int y,
                                 int width, int height, int colour)
    {
        for (int py = y; py < y + height; py++)
        {
            for (int px = x; px < x + width; px++)
            {
                image.setPixelRGBA(px, py, colour);
            }
        }
    }

    private static int rgba(int red, int green, int blue, int alpha)
    {
        return alpha << 24 | blue << 16 | green << 8 | red;
    }

    private static void renderScreen(PoseStack poseStack, Vec3 camera,
                                     Vec3 centre,
                                     ResourceLocation texture,
                                     Minecraft minecraft,
                                     float width, float height,
                                     float yaw, float pitch,
                                     float visibility)
    {
        renderScreen(poseStack, camera, centre, texture, minecraft, width, height, yaw, pitch, visibility, 0.0F, 1.0F);
    }

    /** As above, showing only the texture rows {@code top..bottom} (0 is the top edge). */
    private static void renderScreen(PoseStack poseStack, Vec3 camera,
                                     Vec3 centre,
                                     ResourceLocation texture,
                                     Minecraft minecraft,
                                     float width, float height,
                                     float yaw, float pitch,
                                     float visibility, float top, float bottom)
    {
        float eased = visibility * visibility
                * (3.0F - 2.0F * visibility);
        if (eased <= 0.003F)
        {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(centre.x - camera.x,
                centre.y - camera.y, centre.z - camera.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        // NERV-style power-on/off: luminance fades while the raster opens or
        // collapses vertically from its centre over roughly 0.4 seconds.
        poseStack.scale(1.0F, Math.max(0.015F, eased), 1.0F);
        MultiBufferSource.BufferSource buffers =
                minecraft.renderBuffers().bufferSource();
        RenderType renderType = com.projectseele.client.render.ModelRenderTypesR49.commandScreen(texture);
        VertexConsumer consumer = buffers.getBuffer(renderType);
        Matrix4f pose = poseStack.last().pose();
        Matrix3f normal = poseStack.last().normal();
        float halfWidth = width * 0.5F;
        float halfHeight = height * 0.5F;
        vertex(consumer, pose, normal,
                -halfWidth, -halfHeight, 0.0F, 0.0F, bottom, eased);
        vertex(consumer, pose, normal,
                halfWidth, -halfHeight, 0.0F, 1.0F, bottom, eased);
        vertex(consumer, pose, normal,
                halfWidth, halfHeight, 0.0F, 1.0F, top, eased);
        vertex(consumer, pose, normal,
                -halfWidth, halfHeight, 0.0F, 0.0F, top, eased);
        // entityTranslucent already draws both sides; keep a single raster.
        buffers.endBatch(renderType);
        poseStack.popPose();
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose,
                               Matrix3f normal, float x, float y, float z,
                               float u, float v, float alpha)
    {
        vertex(consumer, pose, normal, x, y, z, u, v, alpha, 1.0F);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose,
                               Matrix3f normal, float x, float y, float z,
                               float u, float v, float alpha, float normalZ)
    {
        consumer.vertex(pose, x, y, z)
                .color(255, 255, 255,
                        Math.max(0, Math.min(255,
                                Math.round(alpha * 255.0F))))
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(normal, 0.0F, 0.0F, normalZ)
                .endVertex();
    }
}
