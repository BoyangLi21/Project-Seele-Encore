package com.projectseele.client.map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.client.FacilityFrameClientR52;
import com.projectseele.client.render.ModelRenderTypesR49;
import com.projectseele.client.render.ShaderShadowPassR44;
import com.projectseele.world.MagiR66;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * R66: the MAGI screen in the two command rooms. Opposite the launch-route screen stands a tall one that always shows
 * what the three computers are voting on (MagiR66, told by MagiServerR66), in a thin frame. The main screen stays the
 * broadcast's (owner, 2026-12-07); with -Dprojectseele.magiMainScreen=true it carries the wide one for three seconds
 * when a launch is called or the Yashima gun is fired or refused.
 * <p>
 * This class only keeps the two apart and puts them in the room; MagiStageR66 times the votes, MagiFaceR66 draws. A
 * face is painted before the frame, when what it says changes, and up to 30 times a second while votes come in.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class MagiScreenR66
{
    public static final ResourceLocation ID = new ResourceLocation(ProjectSeele.MODID, "command_magi_r66"),
            MAIN_ID = new ResourceLocation(ProjectSeele.MODID, "command_magi_main_r66");
    private static final long ROOM_NANOS = 1_500_000_000L, PAINT_MILLIS = 33, MAIN_MOST = MagiR66.MAIN_TICKS * 50L, OPEN = 130;

    private static final boolean ON_MAIN = Boolean.getBoolean("projectseele.magiMainScreen");
    private static final ResourceLocation WHITE = new ResourceLocation("textures/misc/white.png");
    /** The frame round the tall screen, against its width: a line at the picture's edge and a steel band round that. */
    private static final float FRAME_LINE = .006F, FRAME = .024F;
    private static final int FRAME_LINE_COLOUR = 0xB98A3C, FRAME_COLOUR = 0x3A4246;

    /** One vote for both screens: the count and the result are the same on them at every moment. */
    private static final MagiStageR66 STAGE = new MagiStageR66();
    private static final MagiFaceR66 SIDE_FACE = new MagiFaceR66(false), MAIN_FACE = new MagiFaceR66(true);
    private static MagiPictureR66 sidePainted, mainPainted;
    private static long paintedAt, seen;
    /** The faces were painted for a shader pack. */
    private static boolean packed;
    /** The main screen's turn: told on by the server, since when, and since when it is closing (0: not). */
    private static boolean told;
    private static long opened, closing;

    private MagiScreenR66() {}

    public static void receive(MagiR66.State state, boolean main)
    {
        long now = Util.getMillis();
        // (first word after some time away: nothing comes in, it stands as it is)
        if (!inRoom())
        {
            STAGE.settle(state);
            opened = main ? now : 0;
            closing = 0;
        }
        else if (main && !told)
        {
            STAGE.play(state, now);
            opened = now;
            closing = 0;
        }
        else STAGE.receive(state, now);
        if (!main && told && opened != 0 && closing == 0) closing = now;
        told = main;
    }

    private static boolean inRoom()
    {
        return seen != 0 && Util.getNanos() - seen < ROOM_NANOS;
    }

    /** How much of the wide screen shows on the main screen, 0 to 1. */
    public static float main()
    {
        if (!ON_MAIN || opened == 0 || mainPainted == null) return 0;
        long now = Util.getMillis(), end = closing == 0 ? opened + MAIN_MOST : Math.min(closing + OPEN, opened + MAIN_MOST);
        return Mth.clamp(Math.min((now - opened) / (float) OPEN, (end - now) / (float) OPEN), 0, 1);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event)
    {
        STAGE.clear();
        sidePainted = mainPainted = null;
        told = false;
        opened = closing = seen = 0;
        SIDE_FACE.release();
        MAIN_FACE.release();
    }

    /** Before the frame, outside the world's passes. */
    @SubscribeEvent
    public static void beforeFrame(TickEvent.RenderTickEvent event)
    {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !inRoom() || STAGE.state() == null) return;
        long now = Util.getMillis();
        if (packed != ShaderShadowPassR44.enabled())
        {
            packed = !packed;
            sidePainted = mainPainted = null;
        }
        if (opened != 0 && (now >= opened + MAIN_MOST || closing != 0 && now > closing + OPEN))
        {
            opened = closing = 0;
            mainPainted = null;
        }
        boolean main = ON_MAIN && opened != 0;
        if (sidePainted != null && (!main || mainPainted != null) && now - paintedAt < PAINT_MILLIS) return;
        MagiPictureR66 picture = STAGE.picture(now);
        if (!picture.equals(sidePainted)) paint(mc, SIDE_FACE, ID, picture);
        if (main && !picture.equals(mainPainted)) paint(mc, MAIN_FACE, MAIN_ID, picture);
        sidePainted = picture;
        mainPainted = main ? picture : null;
        paintedAt = now;
    }

    private static void paint(Minecraft mc, MagiFaceR66 face, ResourceLocation id, MagiPictureR66 picture)
    {
        boolean first = !face.ready();
        face.paint(mc, picture, packed);
        if (first) mc.getTextureManager().register(id, face.texture());
    }

    /** With a room's screens (EvaCommandFeedClient): the tall screen where the room's frame puts it, and the main screen while it has its turn and is switched on. */
    public static void render(PoseStack poses, Vec3 camera, Minecraft mc, ClientLevel level, CommandRoomR66 room, boolean mainPowered)
    {
        seen = Util.getNanos();
        if (sidePainted != null && SIDE_FACE.ready()) screen(poses, camera, mc, level, room, room.magi, ID, 1, 0);
        float main = mainPowered ? main() : 0;
        if (main > 0 && MAIN_FACE.ready()) screen(poses, camera, mc, level, room, room.broadcast, MAIN_ID, main, .04F);
    }

    /** {@code off}: how far in front of its panel, so it covers what hangs there. */
    private static void screen(PoseStack poses, Vec3 camera, Minecraft mc, ClientLevel level, CommandRoomR66 room, CommandRoomR66.Panel at,
                               ResourceLocation id, float shown, float off)
    {
        Vec3 centre = new Vec3(at.x(), at.y(), at.z());
        if (room.headquarters) centre = FacilityFrameClientR52.headquarters(level, centre);
        poses.pushPose();
        poses.translate(centre.x - camera.x, centre.y - camera.y, centre.z - camera.z);
        poses.mulPose(Axis.YP.rotationDegrees(at.yaw()));
        poses.mulPose(Axis.XP.rotationDegrees(at.pitch()));
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = ModelRenderTypesR49.commandScreen(id);
        VertexConsumer consumer = buffers.getBuffer(type);
        Matrix4f pose = poses.last().pose();
        Matrix3f normal = poses.last().normal();
        float hw = at.width() / 2, hh = at.height() * shown / 2;
        float v0 = (1 - shown) / 2, v1 = 1 - v0;
        vertex(consumer, pose, normal, -hw, -hh, off, 0, v0);
        vertex(consumer, pose, normal, hw, -hh, off, 1, v0);
        vertex(consumer, pose, normal, hw, hh, off, 1, v1);
        vertex(consumer, pose, normal, -hw, hh, off, 0, v1);
        buffers.endBatch(type);
        if (at == room.magi)
        {
            type = ModelRenderTypesR49.commandScreen(WHITE);
            consumer = buffers.getBuffer(type);
            float line = at.width() * FRAME_LINE, band = at.width() * FRAME;
            frame(consumer, pose, normal, hw, hh, line, FRAME_LINE_COLOUR);
            frame(consumer, pose, normal, hw + line, hh + line, band - line, FRAME_COLOUR);
            buffers.endBatch(type);
        }
        poses.popPose();
    }

    /** Four strips of this width outside the box. */
    private static void frame(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, float hw, float hh, float w, int rgb)
    {
        strip(consumer, pose, normal, -hw - w, hh, hw + w, hh + w, rgb);
        strip(consumer, pose, normal, -hw - w, -hh - w, hw + w, -hh, rgb);
        strip(consumer, pose, normal, -hw - w, -hh, -hw, hh, rgb);
        strip(consumer, pose, normal, hw, -hh, hw + w, hh, rgb);
    }

    private static void strip(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, float x0, float y0, float x1, float y1, int rgb)
    {
        float[][] corners = {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
        for (float[] at : corners)
            consumer.vertex(pose, at[0], at[1], 0).color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, 255).uv(.5F, .5F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0, 0, 1).endVertex();
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, float x, float y, float z, float u, float v)
    {
        consumer.vertex(pose, x, y, z).color(255, 255, 255, 255).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT).normal(normal, 0, 0, 1).endVertex();
    }
}
