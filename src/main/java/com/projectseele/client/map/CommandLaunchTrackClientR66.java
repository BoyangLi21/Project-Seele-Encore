package com.projectseele.client.map;

import static com.projectseele.client.map.CommandLaunchTrackLayoutR66.*;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.client.FacilityFrameClientR52;
import com.projectseele.client.Keybinds;
import com.projectseele.client.cockpit.PlugDisplayR66;
import com.projectseele.client.render.ModelRenderTypesR49;
import com.projectseele.config.SeeleConfig;
import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchTrackR66;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * R66: the command room's launch-track screen (the owner, 2026-12-06: beside the hologram, an upright screen with the
 * three Units as three coloured points on the three real launch routes, from the cage through the transfer to the
 * launch area, their real states under them, on and off with a key).
 * <p>
 * The board and each Unit's route are the server's (LaunchBoardServerR66 sends ClientboundLaunchTrackR66 to the
 * players in the command room), the routes' shape the save's R52 directory, seen from the side
 * (LaunchTrackR66, CommandLaunchTrackLayoutR66). The face is painted into a texture of its own before the frame, when
 * what it says changes and at most twenty times a second while a point glides; the room draws it as one more
 * screen (EvaCommandFeedClient calls render). The cockpit board's key (I unless rebound) shows and hides it while
 * this client is in the room and not in a plug; the choice is the client config's command_room.launchTrack and is
 * kept. Nobody else's screen changes.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class CommandLaunchTrackClientR66
{
    public static final ResourceLocation ID = new ResourceLocation(ProjectSeele.MODID, "command_launch_track_r66");
    /*
     * In the S20 frame before the headquarters offset: upright, facing the HQ camera and the operators' seats as the
     * main screen does, right of the hologram table as they see it, over the hologram's Units caption (x 7.5..18.5,
     * top y -421 at z 324) and under the main screen's foot from every seat. Checked on the rig's copy of the world:
     * no block in it or in the sight lines from the HQ camera, the HQ spot and the three seats, and from them it covers
     * neither the hologram nor its captions.
     */
    public static final double X = 13.9D, Y = -416.6D, Z = 328.0D;
    public static final float WIDTH = 5.4F, HEIGHT = 8.0F;
    /** Texels per unit of the face (CommandLaunchTrackLayoutR66.W by H units). */
    private static final int SCALE = 4;
    private static final long ROOM_NANOS = 1_500_000_000L, GLIDE_MILLIS = 50;
    private static final int AMBER = 0xFFE8A058, MUTED = 0xFFBCC8C4, GREY = 0xFF8A8178, RED = 0xFFF16B51, GREEN = 0xFFA6C49A,
            ORANGE = 0xFFFF7A00, GROUND = 0xF00A1012, INK = 0xFF080C0E, RULE = 0xFF465050, LEGEND = 0xFF787870,
            SUBTITLE = 0xFF967850, HINT = 0xFF6E7A78, NETWORK_WIDE = 0xFF3A4242, NETWORK = 0xFF5C6462, BREAK = 0xFFC8C4B4,
            LENGTH = 0xFFA09C8C, HEIGHT_TEXT = 0xFF787468, BANK = 0xFF969284, HATCH = 0xFF968C78, HATCH_TICK = 0xFF6E685C,
            STEP_EDGE = 0xFF3C4242, SECOND = 0xFF969284;
    /** The Units' colours: 00 orange, 01 purple, 02 red, as the cockpit's board and the room's feeds have them. */
    private static final int[] UNIT = {0xFFE88F26, 0xFF903ECD, 0xFFD22D34};
    private static final int LEFT = 0, CENTRE = 1, RIGHT = 2;

    private static LaunchBoardR66.Board board;
    private static final int[] CHOICES = new int[LaunchBoardR66.UNITS];
    private static LaunchTrackR66.Routes routes;
    private static CommandLaunchTrackLayoutR66 layout;
    private static String layoutLanguage = "";
    private static final float[] SHOWN_AT = new float[LaunchBoardR66.UNITS];
    private static boolean placed;
    /** How much of the screen shows (it fades in and out with its key). */
    private static float shown;
    private static long seen, lastFrame, painted;
    private static int paintedKey;
    private static TextureTarget target;

    private CommandLaunchTrackClientR66() {}

    /** The board, each Unit's route (LaunchTrackR66.choice) and, when they came, the routes, as the server last told them. */
    public static void receive(LaunchBoardR66.Board value, int[] choices, LaunchTrackR66.Routes sent)
    {
        board = value;
        System.arraycopy(choices, 0, CHOICES, 0, CHOICES.length);
        if (sent != null && !sent.equals(routes))
        {
            routes = sent;
            layout = null;
        }
    }

    public static boolean on()
    {
        return SeeleConfig.COMMAND_LAUNCH_TRACK.get();
    }

    /** The S20 room drew its screens for this client a moment ago. */
    private static boolean inRoom()
    {
        return seen != 0 && Util.getNanos() - seen < ROOM_NANOS;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event)
    {
        board = null;
        routes = null;
        layout = null;
        Arrays.fill(CHOICES, 0);
        placed = false;
        seen = painted = 0;
    }

    /**
     * Before the cockpit board's handler, which takes every click of the key it sees: in a plug the key is that board's,
     * so a click is taken here only in the room and out of a plug.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void keys(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !inRoom() || PlugDisplayR66.replacesOverlays(mc)) return;
        while (Keybinds.LAUNCH_BOARD.consumeClick())
        {
            boolean next = !on();
            SeeleConfig.COMMAND_LAUNCH_TRACK.set(next);
            SeeleConfig.COMMAND_LAUNCH_TRACK.save();
            mc.gui.setOverlayMessage(next ? Component.translatable("hud.projectseele.launch_track.on")
                    : Component.translatable("hud.projectseele.launch_track.off", Keybinds.LAUNCH_BOARD.getTranslatedKeyMessage()), false);
        }
    }

    /** Before the frame, outside the world's passes: the fade, the points' glide, and the face painted when it is due. */
    @SubscribeEvent
    public static void beforeFrame(TickEvent.RenderTickEvent event)
    {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        long nanos = Util.getNanos();
        float dt = lastFrame == 0 ? 0 : Mth.clamp((nanos - lastFrame) / 1e9F, 0, .1F);
        lastFrame = nanos;
        if (mc.level == null || mc.player == null || !inRoom())
        {
            // Out of the room: back in, the screen stands as its key left it and the points where the board says.
            shown = on() ? 1 : 0;
            placed = false;
            return;
        }
        shown += ((on() ? 1 : 0) - shown) * ease(dt, .14F);
        if (board != null)
        {
            for (int i = 0; i < LaunchBoardR66.UNITS; i++)
            {
                float to = board.unit(i).position();
                SHOWN_AT[i] = placed ? SHOWN_AT[i] + (to - SHOWN_AT[i]) * ease(dt, .25F) : to;
            }
            placed = true;
        }
        if (shown < .01F) return;
        if (target == null)
        {
            target = new TextureTarget(W * SCALE, H * SCALE, true, Minecraft.ON_OSX);
            target.setFilterMode(GL11.GL_LINEAR);
            mc.getTextureManager().register(ID, new Face());
        }
        String language = mc.options.languageCode;
        if (layout == null || !language.equals(layoutLanguage))
        {
            Font font = mc.font;
            layout = CommandLaunchTrackLayoutR66.of(routes, new String[]{I18n.get("hud.projectseele.launch_track.exit.1"),
                    I18n.get("hud.projectseele.launch_track.exit.2"), I18n.get("hud.projectseele.launch_track.exit.3")},
                    (text, size) -> font.width(text) * size / 8F);
            layoutLanguage = language;
            ProjectSeele.LOGGER.info("R66 launch track screen: layout for {} (routes {})", language,
                    layout.empty() ? "none" : "network of EVA-0" + layout.reference);
        }
        long now = Util.getMillis();
        int key = Objects.hash(board, Arrays.hashCode(CHOICES), layout, language, Keybinds.LAUNCH_BOARD.getTranslatedKeyMessage().getString(),
                blinking() && now / 250 % 2 == 0);
        for (float at : SHOWN_AT) key = key * 31 + Math.round(at * 400);
        if (painted != 0 && (key == paintedKey || now - painted < GLIDE_MILLIS)) return;
        paint(mc, now);
        paintedKey = key;
        painted = now;
    }

    private static boolean blinking()
    {
        if (board == null) return false;
        for (LaunchBoardR66.Unit unit : board.units()) if (unit.held()) return true;
        return false;
    }

    private static float ease(float dt, float time)
    {
        return 1 - (float) Math.exp(-dt / time);
    }

    // ----- in the room -----

    /** With the room's screens (EvaCommandFeedClient, the S20 room, before the translucent chunk layer). */
    public static void render(PoseStack poses, Vec3 camera, Minecraft mc, ClientLevel level)
    {
        seen = Util.getNanos();
        float eased = shown * shown * (3 - 2 * shown);
        if (eased <= .003F || target == null || painted == 0) return;
        Vec3 centre = FacilityFrameClientR52.headquarters(level, new Vec3(X, Y, Z));
        poses.pushPose();
        poses.translate(centre.x - camera.x, centre.y - camera.y, centre.z - camera.z);
        poses.mulPose(Axis.YP.rotationDegrees(180));
        // Power on and off as the room's other screens: the raster opens and collapses from its middle.
        poses.scale(1, Math.max(.015F, eased), 1);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType type = ModelRenderTypesR49.commandScreen(ID);
        VertexConsumer consumer = buffers.getBuffer(type);
        Matrix4f pose = poses.last().pose();
        Matrix3f normal = poses.last().normal();
        float hw = WIDTH / 2, hh = HEIGHT / 2;
        // The painted texture's rows run from its foot up.
        vertex(consumer, pose, normal, -hw, -hh, 0, 0, eased);
        vertex(consumer, pose, normal, hw, -hh, 1, 0, eased);
        vertex(consumer, pose, normal, hw, hh, 1, 1, eased);
        vertex(consumer, pose, normal, -hw, hh, 0, 1, eased);
        buffers.endBatch(type);
        poses.popPose();
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, Matrix3f normal, float x, float y, float u, float v, float alpha)
    {
        consumer.vertex(pose, x, y, 0).color(255, 255, 255, Mth.clamp(Math.round(alpha * 255), 0, 255)).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normal, 0, 0, 1).endVertex();
    }

    /** The painted face as a texture the room's screen type can bind; it is the target's own, never released here. */
    private static final class Face extends AbstractTexture
    {
        @Override
        public int getId()
        {
            return target.getColorTextureId();
        }

        @Override
        public void releaseId() {}

        @Override
        public void load(ResourceManager manager) {}
    }

    // ----- the face -----

    private static void paint(Minecraft mc, long now)
    {
        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Matrix4f oldProjection = RenderSystem.getProjectionMatrix();
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, W, H, 0, 1000, 3000), VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        view.translate(0, 0, -2000);
        RenderSystem.applyModelViewMatrix();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        GuiGraphics g = new GuiGraphics(mc, buffers);
        new Painter(g, mc.font, buffers).face(now);
        g.flush();
        // The display's scan lines: every other row of texels a little darker.
        g.pose().pushPose();
        g.pose().scale(1F / SCALE, 1F / SCALE, 1);
        for (int y = 1; y < H * SCALE; y += 2) g.fill(0, y, W * SCALE, y + 1, 0x1C000000);
        g.pose().popPose();
        g.flush();
        view.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
        mc.getMainRenderTarget().bindWrite(true);
    }

    static int tone(LaunchBoardR66.Tone tone)
    {
        return switch (tone)
        {
            case CALM -> GREEN;
            case WORK -> AMBER;
            case READY -> ORANGE;
            case ALERT -> RED;
            case OFF -> GREY;
        };
    }

    private static int dim(int argb)
    {
        int r = (argb >> 16 & 255) * 42 / 100 + 10, g = (argb >> 8 & 255) * 42 / 100 + 10, b = (argb & 255) * 42 / 100 + 10;
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Draws in the face's units: quads at any position and width, and text at any size. */
    private record Painter(GuiGraphics g, Font font, MultiBufferSource.BufferSource buffers)
    {
        void face(long now)
        {
            CommandLaunchTrackLayoutR66 l = layout;
            fill(0, 0, W, H, GROUND);
            fill(0, 0, 1, H, AMBER);
            fill(1, 0, 30, 1, AMBER);
            String hint = "[" + Keybinds.LAUNCH_BOARD.getTranslatedKeyMessage().getString() + "]";
            String title = I18n.get("hud.projectseele.launch_track.title"), subtitle = I18n.get("hud.projectseele.launch_track.subtitle");
            text(title, 5, 2.2F, AMBER, 8.5F, LEFT);
            float after = 5 + width(title, 8.5F) + 2;
            if (after + width(subtitle, 5) < W - 6 - width(hint, 5.5F)) text(subtitle, after, 3.4F, SUBTITLE, 5, LEFT);
            text(hint, W - 3, 3, HINT, 5.5F, RIGHT);
            fill(5, 12.9F, W - 5, 13.15F, RULE);
            text(I18n.get("hud.projectseele.launch_track.legend"), 6, 15, LEGEND, 4.2F, LEFT);

            if (l == null || l.empty()) text(I18n.get("hud.projectseele.launch_track.no_routes"), W / 2F, 55, GREY, 5, CENTRE);
            else network(l);
            if (l != null && !l.empty()) units(l, now);
            if (l != null) for (CommandLaunchTrackLayoutR66.Label label : l.labels)
                if (label.backed())
                {
                    fill(label.x() - .5F, label.y() - .2F, label.x() + label.width() + .5F, label.y() + label.size() + .8F, GROUND | 0xFF000000);
                    text(label.text(), label.x(), label.y(), LENGTH, label.size(), LEFT);
                }

            fill(5, ROWS_Y - 3.1F, W - 5, ROWS_Y - 2.85F, RULE);
            for (int i = 0; i < LaunchBoardR66.UNITS; i++) row(i, now);
        }

        static final float ROWS_Y = 104, ROW_HIGH = 18.5F;

        void network(CommandLaunchTrackLayoutR66 l)
        {
            for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++) line(l.network(bank), 0, Double.MAX_VALUE, 3.2F, NETWORK_WIDE);
            for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++) line(l.network(bank), 0, Double.MAX_VALUE, .9F, NETWORK);
            for (float[] b : l.breaks) segment(b[0], b[1], b[2], b[3], .5F, BREAK);
            for (float[] e : l.exits)
            {
                if (e == null) continue;
                segment(e[0] - 5, e[1], e[0] + 5, e[1], .6F, HATCH);
                for (int k = -5; k < 5; k += 2) segment(e[0] + k, e[1], e[0] + k - 1.5F, e[1] - 1.5F, .35F, HATCH_TICK);
            }
            float[] c = l.cage;
            outline(c[0] - 3.5F, c[1] - 4.8F, c[0] + 1.2F, c[1] + 2.6F, .5F, MUTED);
            text(I18n.get("hud.projectseele.launch_board.stretch.cage"), c[0] - 1.2F, c[1] + 3.6F, MUTED, STRETCH_SIZE, CENTRE);
            for (int bank = 1; bank <= LaunchTrackR66.BANKS; bank++)
            {
                float[] b = l.banks[bank - 1];
                if (b == null) continue;
                segment(b[0], b[1] - 2.6F, b[0], b[1] + 2.6F, .5F, MUTED);
                text("B" + bank, b[0], b[1] + 3.4F, BANK, BANK_SIZE, CENTRE);
            }
            text(I18n.get("hud.projectseele.launch_board.stretch.transfer"), l.transfer[0], l.transfer[1], MUTED, STRETCH_SIZE, CENTRE);
            for (CommandLaunchTrackLayoutR66.Label label : l.labels)
                if (!label.backed())
                    text(label.text(), label.x(), label.y(), label.size() == EXIT_SIZE ? MUTED : HEIGHT_TEXT, label.size(), LEFT);
        }

        /** Each Unit's line, bright as far as it has come, its point, and its steps in the cage while it is there. */
        void units(CommandLaunchTrackLayoutR66 l, long now)
        {
            float[][] at = new float[LaunchBoardR66.UNITS][];
            for (int i = 0; i < LaunchBoardR66.UNITS; i++)
            {
                int bank = l.bank(i, CHOICES[i]);
                if (bank == 0) continue;
                CommandLaunchTrackLayoutR66.Line line = l.shifted[i * LaunchTrackR66.BANKS + bank - 1];
                LaunchTrackR66.Profile p = l.profiles[i * LaunchTrackR66.BANKS + bank - 1];
                LaunchBoardR66.Unit unit = board == null ? null : board.unit(i);
                boolean none = unit == null || unit.status() == LaunchBoardR66.Status.NONE;
                boolean job = LaunchTrackR66.bank(CHOICES[i]) != 0;
                double distance = none ? 0 : unit.surface() ? p.total() : LaunchTrackR66.distance(SHOWN_AT[i], p);
                line(line, distance, Double.MAX_VALUE, 1.1F, none ? dim(dim(UNIT[i])) : dim(UNIT[i]));
                if (!none && job && distance > 0) line(line, 0, distance, 1.3F, UNIT[i]);
                if (none) continue;
                at[i] = line.at(distance);
                if (unit.surface()) at[i] = new float[]{at[i][0], at[i][1] - 3.2F};
            }
            float[] c = l.cage;
            for (int i = 0; i < LaunchBoardR66.UNITS; i++)
            {
                if (at[i] == null) continue;
                LaunchBoardR66.Unit unit = board.unit(i);
                float lit = unit.held() && now / 250 % 2 == 0 ? .35F : 1;
                disc(at[i][0], at[i][1], 3.0F, INK);
                disc(at[i][0], at[i][1], 2.3F, fade(UNIT[i], lit));
                if (!unit.surface() && SHOWN_AT[i] < LaunchBoardR66.TRANSFER)
                {
                    float x = c[0] + 2.6F + i * 1.6F, top = c[1] - 4.6F, foot = c[1] + 2.4F;
                    outline(x, top, x + .9F, foot, .25F, STEP_EDGE);
                    fill(x, foot - 7 * Mth.clamp(SHOWN_AT[i], 0, 1), x + .9F, foot, fade(UNIT[i], lit));
                }
            }
        }

        void row(int i, long now)
        {
            float y = ROWS_Y + i * ROW_HIGH;
            int colour = UNIT[i];
            fill(4, y + 1.2F, 8.6F, y + 5.8F, colour);
            text(String.format(Locale.ROOT, "%02d", i), 10.5F, y - .4F, colour, 6.6F, LEFT);
            LaunchBoardR66.Unit unit = board == null ? null : board.unit(i);
            if (unit == null)
            {
                text("--", 22, y - 1.2F, GREY, 7.4F, LEFT);
                return;
            }
            String figure = "";
            int figureColour = MUTED;
            if (unit.held())
            {
                figure = I18n.get("hud.projectseele.launch_board.held");
                figureColour = now / 500 % 2 == 0 ? AMBER : 0xFF6E5A3C;
            }
            else if (unit.countdown())
            {
                figure = I18n.get("hud.projectseele.launch_board.countdown", unit.figure() - LaunchBoardR66.COUNTDOWN);
                figureColour = ORANGE;
            }
            else if (unit.percent()) figure = unit.figure() + "%";
            float figureLeft = W - 4 - width(figure, 6.6F);
            text(fit(I18n.get(unit.status().key()), figureLeft - 24, 7.4F), 22, y - 1.2F, tone(unit.status().tone), 7.4F, LEFT);
            if (!figure.isEmpty()) text(figure, W - 4, y - .4F, figureColour, 6.6F, RIGHT);
            if (unit.status() == LaunchBoardR66.Status.NONE) return;
            float position = unit.position();
            String stretch = I18n.get(unit.surface() ? "hud.projectseele.launch_board.stretch.surface"
                    : position < LaunchBoardR66.TRANSFER ? "hud.projectseele.launch_board.stretch.cage"
                    : position < LaunchBoardR66.BANK ? "hud.projectseele.launch_board.stretch.transfer"
                    : "hud.projectseele.launch_board.stretch.shaft");
            int bank = LaunchTrackR66.bank(CHOICES[i]);
            String second = stretch;
            if (bank != 0 && !unit.surface())
                second += (LaunchTrackR66.recovery(CHOICES[i]) ? "  ←  " : "  →  ") + I18n.get("hud.projectseele.launch_track.exit." + bank);
            else if (bank != 0) second += "  " + I18n.get("hud.projectseele.launch_track.exit." + bank);
            text(fit(second, W - 14, 4.6F), 10.5F, y + 8.2F, SECOND, 4.6F, LEFT);
        }

        // ----- drawing -----

        private VertexConsumer quads()
        {
            return buffers.getBuffer(RenderType.gui());
        }

        void fill(float x0, float y0, float x1, float y1, int argb)
        {
            quad(x0, y0, x0, y1, x1, y1, x1, y0, argb);
        }

        void outline(float x0, float y0, float x1, float y1, float w, int argb)
        {
            fill(x0 - w / 2, y0 - w / 2, x1 + w / 2, y0 + w / 2, argb);
            fill(x0 - w / 2, y1 - w / 2, x1 + w / 2, y1 + w / 2, argb);
            fill(x0 - w / 2, y0 + w / 2, x0 + w / 2, y1 - w / 2, argb);
            fill(x1 - w / 2, y0 + w / 2, x1 + w / 2, y1 - w / 2, argb);
        }

        /** The interface's quads are culled when wound the other way from fill's (down the left, then up the right): turned round here. */
        void quad(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int argb)
        {
            Matrix4f pose = g.pose().last().pose();
            VertexConsumer c = quads();
            float area = ax * by - bx * ay + bx * cy - cx * by + cx * dy - dx * cy + dx * ay - ax * dy;
            if (area > 0)
            {
                float x = bx, y = by;
                bx = dx;
                by = dy;
                dx = x;
                dy = y;
            }
            c.vertex(pose, ax, ay, 0).color(argb).endVertex();
            c.vertex(pose, bx, by, 0).color(argb).endVertex();
            c.vertex(pose, cx, cy, 0).color(argb).endVertex();
            c.vertex(pose, dx, dy, 0).color(argb).endVertex();
        }

        void segment(float x0, float y0, float x1, float y1, float w, int argb)
        {
            float dx = x1 - x0, dy = y1 - y0, n = (float) Math.hypot(dx, dy);
            if (n < 1e-5F) return;
            float nx = -dy / n * w / 2, ny = dx / n * w / 2;
            quad(x0 + nx, y0 + ny, x0 - nx, y0 - ny, x1 - nx, y1 - ny, x1 + nx, y1 + ny, argb);
        }

        void disc(float x, float y, float r, int argb)
        {
            int sides = 16;
            for (int k = 0; k < sides; k += 2)
            {
                double a0 = Math.PI * 2 * k / sides, a1 = Math.PI * 2 * (k + 1) / sides, a2 = Math.PI * 2 * (k + 2) / sides;
                quad(x, y, x + r * (float) Math.cos(a0), y + r * (float) Math.sin(a0), x + r * (float) Math.cos(a1), y + r * (float) Math.sin(a1),
                        x + r * (float) Math.cos(a2), y + r * (float) Math.sin(a2), argb);
            }
        }

        /** The part of a line between two distances along its route, as joined segments of one width. */
        void line(CommandLaunchTrackLayoutR66.Line line, double from, double to, float w, int argb)
        {
            if (line == null || to <= from) return;
            float[] last = line.at(from);
            disc(last[0], last[1], w / 2, argb);
            for (int j = 1; j < line.size(); j++)
            {
                if (line.d()[j] <= from) continue;
                float[] next = line.d()[j] >= to ? line.at(to) : new float[]{line.x()[j], line.y()[j]};
                segment(last[0], last[1], next[0], next[1], w, argb);
                disc(next[0], next[1], w / 2, argb);
                last = next;
                if (line.d()[j] >= to) break;
            }
        }

        float width(String text, float size)
        {
            return font.width(text) * size / 8F;
        }

        String fit(String text, float room, float size)
        {
            if (width(text, size) <= room) return text;
            String out = text;
            while (!out.isEmpty() && width(out + "…", size) > room) out = out.substring(0, out.length() - 1);
            return out + "…";
        }

        /** A text from its top, at a size in units (the font's own line is 8 of them at size 8). */
        void text(String text, float x, float y, int colour, float size, int align)
        {
            if (text.isEmpty()) return;
            float k = size / 8F, w = font.width(text) * k;
            float left = align == LEFT ? x : align == CENTRE ? x - w / 2 : x - w;
            g.pose().pushPose();
            g.pose().translate(left, y, 0);
            g.pose().scale(k, k, 1);
            g.drawString(font, text, 0, 0, colour, false);
            g.pose().popPose();
        }

        private static int fade(int argb, float lit)
        {
            return Math.round((argb >>> 24) * lit) << 24 | argb & 0xFFFFFF;
        }
    }
}
