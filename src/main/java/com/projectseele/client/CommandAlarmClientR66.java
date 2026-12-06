package com.projectseele.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.client.map.CommandAlarmR66;
import com.projectseele.client.map.CommandRoomR66;
import com.projectseele.client.render.BatchOrderR66;
import com.projectseele.client.render.ModelRenderTypesR49;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Draws a command room's Angel alert (CommandAlarmR66) on the same signal as the siren (ClientAlarmState), where its
 * frame (CommandRoomR66) puts the panels, the broadcast's frame, the light bands and the beacons. Called by
 * EvaCommandFeedClient with the room's screens, before the translucent chunk layer.
 *
 * <p>Two layers: what is lit like the screens (panel faces, band filters, the beacons' steel and glass) goes in the
 * screens' translucent type; what glows goes in an additive type that Oculus hands to the pack's emissive program
 * (gbuffers_spidereyes, unlit and bloomed). Black in the glow layer adds nothing, so the glow carries its own
 * falloff in the texture and its brightness in the vertex colour, with alpha always full: the pack blends that layer
 * SRC_ALPHA ONE, vanilla ONE ONE. Both types share one sheet. The glow must be drawn after the lit layer it lies on,
 * which Oculus's batched buffers keep only inside a group (BatchOrderR66): without one the glow came out first and
 * the band filters (alpha 235) and panel faces covered it.</p>
 */
final class CommandAlarmClientR66
{
    static final ResourceLocation TEXTURE = new ResourceLocation(ProjectSeele.MODID, "textures/entity/command_alarm_r66.png");
    // Sheet regions (tools/gen_command_alarm_texture_r66.py) as {u0, v0, u1, v1}; uniform ones are sampled inside.
    private static final float[] PANEL_BACK = region(0, 0, 216, 810), PANEL_GLOW = region(256, 0, 216, 810),
            WHITE = region(4, 852, 8, 8), HOUSING = region(26, 850, 28, 28), LENS_BACK = region(66, 850, 28, 28),
            BAND_COVER = region(108, 848, 8, 64), BAND_GLOW = region(132, 848, 8, 64), LENS_GLOW = region(156, 848, 24, 32),
            HALO = region(192, 848, 64, 64), BEAM = region(264, 849, 128, 30);
    private static final int GLOW_R = 255, GLOW_G = 40, GLOW_B = 28;
    private static final float BEAM_STRENGTH = 0.6F, FLARE_SIZE = 2.6F;
    private static final long BAND_RESCAN_NANOS = 2_000_000_000L;

    private static float level;
    private static long lastNanos;
    /** The S20 room's light band runs, found in its walls (the S20 frame). */
    private static final List<CommandRoomR66.Band> BANDS = new ArrayList<>();
    private static ClientLevel bandLevel;
    private static long nextBandScan;
    private static boolean loggedBands;

    private CommandAlarmClientR66() {}

    /**
     * @param mainScreen power of the main screen this frame (0 when it is not drawn), for the red frame round it
     */
    static void render(PoseStack poses, Camera camera, Minecraft minecraft, ClientLevel world, float mainScreen,
                       CommandRoomR66 room)
    {
        long now = net.minecraft.Util.getNanos();
        float seconds = lastNanos == 0L ? 0.0F : Math.min(0.25F, (now - lastNanos) / 1e9F);
        lastNanos = now;
        level = CommandAlarmR66.ease(level, ClientAlarmState.isActive(), seconds);
        List<CommandRoomR66.Band> bands = room.bands;
        if (bands == null)
        {
            scanBands(world, now);
            bands = BANDS;
        }
        long millis = net.minecraft.Util.getMillis();
        float blink = CommandAlarmR66.blink(millis);
        Vec3 eye = camera.getPosition();
        Vec3 offset = room.headquarters ? FacilityFrameClientR52.headquarters(world, Vec3.ZERO) : Vec3.ZERO;
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        boolean group = BatchOrderR66.begin(buffers);
        try
        {
            RenderType litType = ModelRenderTypesR49.commandScreen(TEXTURE);
            VertexConsumer lit = buffers.getBuffer(litType);
            for (CommandRoomR66.Beacon beacon : room.beacons) beaconBody(lit, poses, eye, offset, world, beacon, room.beaconBaseY);
            float shown = ease(level);
            if (level > 0.003F)
            {
                int cover = grey(CommandAlarmR66.shade(CommandAlarmR66.BAND_COVER_LOW, blink));
                for (CommandRoomR66.Band band : bands) band(lit, poses, eye, offset, band, BAND_COVER, 0.02F, cover, cover, cover, Math.round(235 * level));
                for (CommandRoomR66.Panel panel : room.alerts) panel(lit, poses, eye, offset, panel, PANEL_BACK, 0.0F, 255, 255, 255, Math.round(255 * level), shown);
            }
            buffers.endBatch(litType);
            if (level <= 0.003F) return;

            RenderType glowType = ModelRenderTypesR49.commandGlow(TEXTURE);
            VertexConsumer glow = buffers.getBuffer(glowType);
            float band = level * CommandAlarmR66.shade(CommandAlarmR66.BAND_LOW, blink);
            for (CommandRoomR66.Band run : bands) band(glow, poses, eye, offset, run, BAND_GLOW, 0.04F, grey(band), grey(band), grey(band), 255);
            float sign = level * CommandAlarmR66.shade(CommandAlarmR66.PANEL_LOW, blink);
            for (CommandRoomR66.Panel panel : room.alerts) panel(glow, poses, eye, offset, panel, PANEL_GLOW, 0.03F, grey(sign), grey(sign), grey(sign), 255, shown);
            if (mainScreen > 0.003F) border(glow, poses, eye, offset, room, sign * mainScreen);
            for (int i = 0; i < room.beacons.size(); i++)
                beaconLight(glow, poses, camera, eye, offset, room.beacons.get(i), room.beaconBaseY, i, millis);
            buffers.endBatch(glowType);
        }
        finally
        {
            BatchOrderR66.end(buffers, group);
        }
    }

    private static float ease(float x)
    {
        return x * x * (3.0F - 2.0F * x);
    }

    private static int grey(float k)
    {
        return Math.max(0, Math.min(255, Math.round(255 * k)));
    }

    /** Finds the glass bands in both side walls, every couple of seconds (chunks arrive late at short render distance). */
    private static void scanBands(ClientLevel world, long now)
    {
        if (world == bandLevel && now < nextBandScan) return;
        bandLevel = world;
        nextBandScan = now + BAND_RESCAN_NANOS;
        BANDS.clear();
        int found = 0;
        for (int wall : new int[] {CommandAlarmR66.BAND_WEST_WALL, CommandAlarmR66.BAND_EAST_WALL})
        {
            int inside = wall == CommandAlarmR66.BAND_WEST_WALL ? wall + 1 : wall - 1;
            int start = Integer.MIN_VALUE;
            for (int z = CommandAlarmR66.BAND_Z0; z <= CommandAlarmR66.BAND_Z1 + 1; z++)
            {
                boolean glass = z <= CommandAlarmR66.BAND_Z1
                        && world.getBlockState(FacilityFrameClientR52.headquarters(world,
                        new BlockPos(wall, CommandAlarmR66.BAND_PROBE_Y, z))).is(Blocks.LIGHT_GRAY_STAINED_GLASS)
                        && world.getBlockState(FacilityFrameClientR52.headquarters(world,
                        new BlockPos(inside, CommandAlarmR66.BAND_PROBE_Y, z))).isAir();
                if (glass && start == Integer.MIN_VALUE) start = z;
                if (!glass && start != Integer.MIN_VALUE)
                {
                    boolean west = wall == CommandAlarmR66.BAND_WEST_WALL;
                    BANDS.add(new CommandRoomR66.Band(false, west ? wall + 1 : wall, west ? 1 : -1, start, z,
                            CommandAlarmR66.BAND_BOTTOM, CommandAlarmR66.BAND_TOP + 1));
                    found += z - start;
                    start = Integer.MIN_VALUE;
                }
            }
        }
        if (!loggedBands && found > 0)
        {
            loggedBands = true;
            ProjectSeele.LOGGER.info("Command room alert: {} light band runs, {} blocks long", BANDS.size(), found);
        }
    }

    /** One band run's quad on the wall face, {@code lift} out from it. */
    private static void band(VertexConsumer out, PoseStack poses, Vec3 eye, Vec3 offset, CommandRoomR66.Band run, float[] uv,
                             float lift, int r, int g, int b, int a)
    {
        double face = run.face() + run.normal() * lift;
        double y0 = run.bottom() + offset.y - eye.y, y1 = run.top() + offset.y - eye.y;
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        float um = (uv[0] + uv[2]) / 2;
        int light = LightTexture.FULL_BRIGHT;
        if (run.alongX())
        {
            double z = face + offset.z - eye.z, x0 = run.from() + offset.x - eye.x, x1 = run.to() + offset.x - eye.x;
            float nz = run.normal();
            vertex(out, m, n, x0, y1, z, um, uv[1], r, g, b, a, light, 0, 0, nz);
            vertex(out, m, n, x1, y1, z, um, uv[1], r, g, b, a, light, 0, 0, nz);
            vertex(out, m, n, x1, y0, z, um, uv[3], r, g, b, a, light, 0, 0, nz);
            vertex(out, m, n, x0, y0, z, um, uv[3], r, g, b, a, light, 0, 0, nz);
            return;
        }
        double x = face + offset.x - eye.x, z0 = run.from() + offset.z - eye.z, z1 = run.to() + offset.z - eye.z;
        float nx = run.normal();
        vertex(out, m, n, x, y1, z0, um, uv[1], r, g, b, a, light, nx, 0, 0);
        vertex(out, m, n, x, y1, z1, um, uv[1], r, g, b, a, light, nx, 0, 0);
        vertex(out, m, n, x, y0, z1, um, uv[3], r, g, b, a, light, nx, 0, 0);
        vertex(out, m, n, x, y0, z0, um, uv[3], r, g, b, a, light, nx, 0, 0);
    }

    /** An alert panel beside the main screen, in its plane; it opens and closes from its middle like the screens beside it. */
    private static void panel(VertexConsumer out, PoseStack poses, Vec3 eye, Vec3 offset, CommandRoomR66.Panel at, float[] uv,
                              float lift, int r, int g, int b, int a, float open)
    {
        poses.pushPose();
        poses.translate(at.x() + offset.x - eye.x, at.y() + offset.y - eye.y, at.z() + offset.z - eye.z);
        poses.mulPose(Axis.YP.rotationDegrees(at.yaw()));
        poses.mulPose(Axis.XP.rotationDegrees(at.pitch()));
        poses.scale(1.0F, Math.max(0.015F, open), 1.0F);
        float hw = at.width() / 2, hh = at.height() / 2;
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        vertex(out, m, n, -hw, -hh, lift, uv[0], uv[3], r, g, b, a, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, hw, -hh, lift, uv[2], uv[3], r, g, b, a, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, hw, hh, lift, uv[2], uv[1], r, g, b, a, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, -hw, hh, lift, uv[0], uv[1], r, g, b, a, LightTexture.FULL_BRIGHT, 0, 0, 1);
        poses.popPose();
    }

    /** A thin red frame just outside the main screen's edge, flashing with the panels. */
    private static void border(VertexConsumer out, PoseStack poses, Vec3 eye, Vec3 offset, CommandRoomR66 room, float k)
    {
        CommandRoomR66.Panel screen = room.broadcast;
        poses.pushPose();
        poses.translate(screen.x() + offset.x - eye.x, screen.y() + offset.y - eye.y, screen.z() + offset.z - eye.z);
        poses.mulPose(Axis.YP.rotationDegrees(screen.yaw()));
        poses.mulPose(Axis.XP.rotationDegrees(screen.pitch()));
        float hw = screen.width() / 2 + room.frameGap, hh = screen.height() / 2 + room.frameGap;
        float w = room.frameWidth;
        int r = Math.round(GLOW_R * k), g = Math.round(GLOW_G * k), b = Math.round(GLOW_B * k);
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        flat(out, m, n, -hw - w, hh, hw + w, hh + w, r, g, b);
        flat(out, m, n, -hw - w, -hh - w, hw + w, -hh, r, g, b);
        flat(out, m, n, -hw - w, -hh, -hw, hh, r, g, b);
        flat(out, m, n, hw, -hh, hw + w, hh, r, g, b);
        poses.popPose();
    }

    private static void flat(VertexConsumer out, Matrix4f m, Matrix3f n, float x0, float y0, float x1, float y1, int r, int g, int b)
    {
        float u = (WHITE[0] + WHITE[2]) / 2, v = (WHITE[1] + WHITE[3]) / 2;
        vertex(out, m, n, x0, y0, 0.02F, u, v, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, x1, y0, 0.02F, u, v, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, x1, y1, 0.02F, u, v, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 0, 1);
        vertex(out, m, n, x0, y1, 0.02F, u, v, r, g, b, 255, LightTexture.FULL_BRIGHT, 0, 0, 1);
    }

    /**
     * A beacon in its own frame: x out of the wall, y up, z along it (CommandRoomR66.Beacon's turn). Origin at the
     * dome's axis on top of the bracket.
     */
    private static void beaconFrame(PoseStack poses, Vec3 eye, Vec3 offset, CommandRoomR66.Beacon at, double baseY)
    {
        poses.translate(at.x() + offset.x - eye.x, baseY + offset.y - eye.y, at.z() + offset.z - eye.z);
        poses.mulPose(Axis.YP.rotationDegrees(at.yaw()));
    }

    /** The steel bracket and base, and the dome glass, lit by the room. */
    private static void beaconBody(VertexConsumer out, PoseStack poses, Vec3 eye, Vec3 offset, ClientLevel world,
                                   CommandRoomR66.Beacon at, double baseY)
    {
        int light = LevelRenderer.getLightColor(world, BlockPos.containing(at.x() + offset.x, baseY + 0.3D + offset.y,
                at.z() + offset.z));
        poses.pushPose();
        beaconFrame(poses, eye, offset, at, baseY);
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        float reach = (float) CommandAlarmR66.BEACON_REACH;
        box(out, m, n, -reach, -0.62F, -0.36F, -reach + 0.12F, 0.06F, 0.36F, HOUSING, light);
        box(out, m, n, -reach + 0.12F, -0.2F, -0.11F, 0.0F, -0.04F, 0.11F, HOUSING, light);
        prism(out, m, n, 0.5F, -0.22F, 0.0F, HOUSING, light, 255, 255, 255, 255, null);
        prism(out, m, n, CommandAlarmR66.DOME_RADIUS, 0.0F, CommandAlarmR66.DOME_HEIGHT, LENS_BACK, light, 255, 255, 255, 230, null);
        prism(out, m, n, 0.26F, CommandAlarmR66.DOME_HEIGHT, CommandAlarmR66.DOME_HEIGHT + 0.07F, HOUSING, light, 255, 255, 255, 255, null);
        poses.popPose();
    }

    /** The dome lit from inside by the turning reflector, its two beams, and the flare when a beam faces the viewer. */
    private static void beaconLight(VertexConsumer out, PoseStack poses, Camera camera, Vec3 eye, Vec3 offset,
                                    CommandRoomR66.Beacon at, double baseY, int index, long millis)
    {
        double heading = CommandAlarmR66.beaconAngle(millis, index);
        poses.pushPose();
        beaconFrame(poses, eye, offset, at, baseY);
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        float[] faces = new float[8];
        for (int f = 0; f < 8; f++) faces[f] = level * CommandAlarmR66.domeFace((f + 0.5D) * Math.PI / 4, heading);
        prism(out, m, n, CommandAlarmR66.DOME_RADIUS + 0.012F, 0.0F, CommandAlarmR66.DOME_HEIGHT, LENS_GLOW,
                LightTexture.FULL_BRIGHT, GLOW_R, GLOW_G, GLOW_B, 255, faces);
        float cy = CommandAlarmR66.DOME_HEIGHT * 0.55F;
        Vec3 centre = new Vec3(at.x(), baseY + cy, at.z()).add(offset);
        // Across the horizontal only: the reflector spreads the beam up and down, so a viewer on the floor far below
        // still catches the flash as it sweeps past his bearing.
        Vec3 toEye = new Vec3(eye.x - centre.x, 0.0D, eye.z - centre.z).normalize();
        double facing = 0.0D;
        for (int side = 0; side < 2; side++)
        {
            double a = heading + side * Math.PI;
            float dx = (float) Math.cos(a), dz = (float) Math.sin(a);
            float shown = CommandAlarmR66.beamShown(dx, 1.0D);
            if (shown <= 0.01F) continue;
            float k = level * shown * BEAM_STRENGTH;
            beam(out, m, n, cy, dx, dz, Math.round(GLOW_R * k), Math.round(GLOW_G * k), Math.round(GLOW_B * k));
            double[] world = at.world(dx, dz);
            facing = Math.max(facing, shown * (toEye.x * world[0] + toEye.z * world[1]));
        }
        poses.popPose();
        float k = level * CommandAlarmR66.flare(facing);
        flare(out, poses, camera, centre.subtract(eye), Math.round(GLOW_R * k), Math.round(GLOW_G * k), Math.round(GLOW_B * k),
                FLARE_SIZE * (0.6F + 0.4F * (float) facing));
    }

    /** Two crossed fans from the dome along (dx, 0, dz), bright at the lamp and gone at the end. */
    private static void beam(VertexConsumer out, Matrix4f m, Matrix3f n, float cy, float dx, float dz, int r, int g, int b)
    {
        float len = CommandAlarmR66.BEAM_LENGTH, s = CommandAlarmR66.BEAM_START, e = CommandAlarmR66.BEAM_END;
        float px = -dz, pz = dx;
        float ex = dx * len, ez = dz * len;
        int light = LightTexture.FULL_BRIGHT;
        vertex(out, m, n, px * s, cy, pz * s, BEAM[0], BEAM[1], r, g, b, 255, light, 0, 1, 0);
        vertex(out, m, n, ex + px * e, cy, ez + pz * e, BEAM[2], BEAM[1], r, g, b, 255, light, 0, 1, 0);
        vertex(out, m, n, ex - px * e, cy, ez - pz * e, BEAM[2], BEAM[3], r, g, b, 255, light, 0, 1, 0);
        vertex(out, m, n, -px * s, cy, -pz * s, BEAM[0], BEAM[3], r, g, b, 255, light, 0, 1, 0);
        float up = e * 0.6F;
        vertex(out, m, n, 0, cy + s, 0, BEAM[0], BEAM[1], r, g, b, 255, light, px, 0, pz);
        vertex(out, m, n, ex, cy + up, ez, BEAM[2], BEAM[1], r, g, b, 255, light, px, 0, pz);
        vertex(out, m, n, ex, cy - up, ez, BEAM[2], BEAM[3], r, g, b, 255, light, px, 0, pz);
        vertex(out, m, n, 0, cy - s, 0, BEAM[0], BEAM[3], r, g, b, 255, light, px, 0, pz);
    }

    private static void flare(VertexConsumer out, PoseStack poses, Camera camera, Vec3 at, int r, int g, int b, float size)
    {
        Vector3f left = new Vector3f(camera.getLeftVector()).mul(size / 2), up = new Vector3f(camera.getUpVector()).mul(size / 2);
        Matrix4f m = poses.last().pose();
        Matrix3f n = poses.last().normal();
        float x = (float) at.x, y = (float) at.y, z = (float) at.z;
        int light = LightTexture.FULL_BRIGHT;
        vertex(out, m, n, x + left.x + up.x, y + left.y + up.y, z + left.z + up.z, HALO[0], HALO[1], r, g, b, 255, light, 0, 0, 1);
        vertex(out, m, n, x - left.x + up.x, y - left.y + up.y, z - left.z + up.z, HALO[2], HALO[1], r, g, b, 255, light, 0, 0, 1);
        vertex(out, m, n, x - left.x - up.x, y - left.y - up.y, z - left.z - up.z, HALO[2], HALO[3], r, g, b, 255, light, 0, 0, 1);
        vertex(out, m, n, x + left.x - up.x, y + left.y - up.y, z + left.z - up.z, HALO[0], HALO[3], r, g, b, 255, light, 0, 0, 1);
    }

    /** An eight-sided upright prism with its top; {@code faces} scales each side's colour (null: all full). */
    private static void prism(VertexConsumer out, Matrix4f m, Matrix3f n, float radius, float y0, float y1, float[] uv, int light,
                              int r, int g, int b, int a, float[] faces)
    {
        for (int f = 0; f < 8; f++)
        {
            double a0 = f * Math.PI / 4, a1 = (f + 1) * Math.PI / 4, mid = (f + 0.5D) * Math.PI / 4;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            float nx = (float) Math.cos(mid), nz = (float) Math.sin(mid);
            float k = faces == null ? 1.0F : faces[f];
            int fr = Math.round(r * k), fg = Math.round(g * k), fb = Math.round(b * k);
            vertex(out, m, n, x0, y1, z0, uv[0], uv[1], fr, fg, fb, a, light, nx, 0, nz);
            vertex(out, m, n, x1, y1, z1, uv[2], uv[1], fr, fg, fb, a, light, nx, 0, nz);
            vertex(out, m, n, x1, y0, z1, uv[2], uv[3], fr, fg, fb, a, light, nx, 0, nz);
            vertex(out, m, n, x0, y0, z0, uv[0], uv[3], fr, fg, fb, a, light, nx, 0, nz);
        }
        if (faces != null) return;
        float um = (uv[0] + uv[2]) / 2, vm = (uv[1] + uv[3]) / 2;
        for (int f = 0; f < 8; f += 2)
        {
            double a0 = f * Math.PI / 4, a1 = (f + 1) * Math.PI / 4, a2 = (f + 2) * Math.PI / 4;
            vertex(out, m, n, 0, y1, 0, um, vm, r, g, b, a, light, 0, 1, 0);
            vertex(out, m, n, (float) Math.cos(a0) * radius, y1, (float) Math.sin(a0) * radius, uv[0], uv[1], r, g, b, a, light, 0, 1, 0);
            vertex(out, m, n, (float) Math.cos(a1) * radius, y1, (float) Math.sin(a1) * radius, uv[2], uv[1], r, g, b, a, light, 0, 1, 0);
            vertex(out, m, n, (float) Math.cos(a2) * radius, y1, (float) Math.sin(a2) * radius, uv[2], uv[3], r, g, b, a, light, 0, 1, 0);
        }
    }

    private static void box(VertexConsumer out, Matrix4f m, Matrix3f n, float x0, float y0, float z0, float x1, float y1, float z1,
                            float[] uv, int light)
    {
        float u0 = uv[0], v0 = uv[1], u1 = uv[2], v1 = uv[3];
        int w = 255;
        // +x, -x, +y, -y, +z, -z
        quad(out, m, n, x1, y1, z0, x1, y1, z1, x1, y0, z1, x1, y0, z0, u0, v0, u1, v1, w, light, 1, 0, 0);
        quad(out, m, n, x0, y1, z1, x0, y1, z0, x0, y0, z0, x0, y0, z1, u0, v0, u1, v1, w, light, -1, 0, 0);
        quad(out, m, n, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, w, light, 0, 1, 0);
        quad(out, m, n, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, w, light, 0, -1, 0);
        quad(out, m, n, x1, y1, z1, x0, y1, z1, x0, y0, z1, x1, y0, z1, u0, v0, u1, v1, w, light, 0, 0, 1);
        quad(out, m, n, x0, y1, z0, x1, y1, z0, x1, y0, z0, x0, y0, z0, u0, v0, u1, v1, w, light, 0, 0, -1);
    }

    private static void quad(VertexConsumer out, Matrix4f m, Matrix3f n,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1, int w, int light, float nx, float ny, float nz)
    {
        vertex(out, m, n, ax, ay, az, u0, v0, w, w, w, 255, light, nx, ny, nz);
        vertex(out, m, n, bx, by, bz, u1, v0, w, w, w, 255, light, nx, ny, nz);
        vertex(out, m, n, cx, cy, cz, u1, v1, w, w, w, 255, light, nx, ny, nz);
        vertex(out, m, n, dx, dy, dz, u0, v1, w, w, w, 255, light, nx, ny, nz);
    }

    private static void vertex(VertexConsumer out, Matrix4f m, Matrix3f n, double x, double y, double z, float u, float v,
                               int r, int g, int b, int a, int light, float nx, float ny, float nz)
    {
        out.vertex(m, (float) x, (float) y, (float) z).color(r, g, b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    private static float[] region(int x, int y, int w, int h)
    {
        return new float[] {x / 512F, y / 1024F, (x + w) / 512F, (y + h) / 1024F};
    }

    /** Disconnect: the next connection starts dark and looks for the bands again. */
    static void reset()
    {
        level = 0.0F;
        lastNanos = 0L;
        bandLevel = null;
        BANDS.clear();
    }
}
