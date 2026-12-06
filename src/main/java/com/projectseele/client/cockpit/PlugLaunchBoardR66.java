package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugLaunchBoardLayoutR66.*;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.projectseele.ProjectSeele;
import com.projectseele.client.ClientForgeEvents;
import com.projectseele.client.Keybinds;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.world.EvaPilotResolver;
import com.projectseele.world.LaunchBoardR66;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * R66: the launch board, a console of its own in the plug's cabin (the owner, 2026-12-05: three Units as three
 * coloured points on three lines, from the cage through the transfer to the launch area, on an upright screen at the
 * side, their real states under them, on and off with a key).
 * <p>
 * The board is the server's (LaunchBoardServerR66 reads the logistics' records; ClientboundLaunchBoardR66 brings it):
 * every pilot sees the same three Units. Its screen is painted into a texture of its own only when what it says
 * changes; the Units' points are drawn on it every frame and glide to where the server last put them, so that a Unit
 * moving up its line moves smoothly between the server's words. It stands in the cabin as the other consoles do
 * (PlugDisplayR66), in a casing on two arms, lit by itself under the LCL's colour, fading where it comes over the
 * aim and behind the cannon's sight. Its key (I unless rebound) shows and hides it; the choice is the client config's
 * cockpit.launchBoard and is kept.
 * <p>
 * It comes up only while a Unit is launching or being recovered (the owner, 2026-12-06: "仅仅在发射以及回收时候出现";
 * LaunchBoardR66.Board.underWay), and stays LINGER_MS after the last of it, so that the end of a launch is seen.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class PlugLaunchBoardR66
{
    private static final ResourceLocation COCKPIT_OVERLAY = new ResourceLocation(ProjectSeele.MODID, "eva_plug_interior_r64");
    private static final int AMBER = 0xFFE8A058, WHITE = 0xFFE2E7DF, MUTED = 0xFFBCC8C4, RED = 0xFFF16B51, GREEN = 0xFFA6C49A,
            ORANGE = 0xFFFF7A00, GREY = 0xFF8A8178, GROUND = 0xC40A1012, INK = 0xFF0A1012;
    /** The Units' own colours, as the command room's feed and the pilots' boarding marks have them. */
    public static final int[] UNIT_COLOURS = {0xFFE88F26, 0xFF903ECD, 0xFFD22D34};
    /** The casing as the other consoles' (PlugFrameMeshR66): its sides, its bezel, the dark glass, the arms. */
    private static final float[] CASE = {.16F, .17F, .19F}, BEZEL = {.31F, .325F, .355F}, GLASS = {.015F, .022F, .026F},
            ARM = {.25F, .265F, .29F};
    private static final Vector3f SUN = new Vector3f(.25F, .8F, -.55F).normalize();

    private static LaunchBoardR66.Board board;
    private static final float[] SHOWN_AT = new float[LaunchBoardR66.UNITS];
    private static boolean placed;
    /** How much of the board shows (it fades in and out), how much of it the aim's guard leaves. */
    private static float shown, guard = 1;
    private static long lastFrame, lastDraw;
    private static int own = -1;
    private static TextureTarget target;
    private static int scale;
    private static final PlugDisplayLayoutR66.Throttle THROTTLE = new PlugDisplayLayoutR66.Throttle(100, 250);
    private static PlugDisplayLayoutR66.Place where;
    /** How long the board stays up after the last launch or recovery ends, and until when it is up now. */
    private static final long LINGER_MS = 5000;
    private static long upUntil;

    private PlugLaunchBoardR66() {}

    /** The board as the server last told it. */
    public static void receive(LaunchBoardR66.Board value)
    {
        board = value;
    }

    public static boolean on()
    {
        return SeeleConfig.COCKPIT_LAUNCH_BOARD.get();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event)
    {
        board = null;
        placed = false;
        upUntil = 0;
    }

    @SubscribeEvent
    public static void keys(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (Keybinds.LAUNCH_BOARD.consumeClick())
        {
            // Only in the plug, where the board is: elsewhere the key does nothing to it.
            if (!PlugDisplayR66.replacesOverlays(mc)) continue;
            boolean next = !on();
            SeeleConfig.COCKPIT_LAUNCH_BOARD.set(next);
            SeeleConfig.COCKPIT_LAUNCH_BOARD.save();
            PlugDisplayR66.notice(next ? Component.translatable("hud.projectseele.launch_board.on")
                    : Component.translatable("hud.projectseele.launch_board.off", Keybinds.LAUNCH_BOARD.getTranslatedKeyMessage()));
        }
    }

    /**
     * Before the cockpit's overlay (the same moment PlugDisplayR66 paints its windows, outside the cockpit's own
     * projection): the fade, the points' glide, and the screen painted when it is due.
     */
    @SubscribeEvent
    public static void beforeCockpit(RenderGuiOverlayEvent.Pre event)
    {
        if (!COCKPIT_OVERLAY.equals(event.getOverlay().id())) return;
        Minecraft mc = Minecraft.getInstance();
        long nanos = Util.getNanos();
        float dt = lastFrame == 0 ? 0 : Mth.clamp((nanos - lastFrame) / 1e9F, 0, .1F);
        lastFrame = nanos;
        if (mc.player == null || !PlugDisplayR66.replacesOverlays(mc))
        {
            shown = 0;
            lastFrame = 0;
            // Out of the plug the points stop gliding: back in, they stand where the board says at once.
            placed = false;
            return;
        }
        EvaUnit01Entity eva = EvaPilotResolver.controlTarget(mc.player);
        own = eva != null ? eva.getUnitVariant() : mc.player.getVehicle() instanceof EntryPlugCarrierEntity plug ? plug.getAssignedVariant() : -1;
        if (board != null && board.underWay()) upUntil = Util.getMillis() + LINGER_MS;
        boolean want = on() && Util.getMillis() < upUntil && PlugDisplayBootR66.booted()
                && PlugCannonSightR64.down() <= PlugCannonSightR64.COVERING;
        shown += ((want ? 1 : 0) - shown) * ease(dt, .14F);
        if (board != null)
        {
            for (int i = 0; i < LaunchBoardR66.UNITS; i++)
            {
                LaunchBoardR66.Unit unit = board.unit(i);
                float to = unit.surface() ? SURFACE : unit.position();
                SHOWN_AT[i] = placed ? SHOWN_AT[i] + (to - SHOWN_AT[i]) * ease(dt, .25F) : to;
            }
            placed = true;
        }
        if (shown < .01F) return;
        int wanted = PlugDisplayLayoutR66.scale(Math.max(1, mc.getWindow().getHeight()), PilotCockpitR64.FOV);
        if (wanted != scale || target == null)
        {
            if (target != null) target.destroyBuffers();
            scale = wanted;
            target = new TextureTarget(WIDE * scale, HIGH * scale, true, Minecraft.ON_OSX);
            target.setFilterMode(GL11.GL_LINEAR);
            THROTTLE.reset();
        }
        long now = Util.getMillis();
        boolean blink = now / 500 % 2 == 0;
        String keyName = Keybinds.LAUNCH_BOARD.getTranslatedKeyMessage().getString();
        int key = (((java.util.Objects.hashCode(board) * 31 + own) * 31 + (held() && blink ? 1 : 0)) * 31 + keyName.hashCode()) * 31 + scale;
        if (!THROTTLE.due(now, key, false)) return;
        event.getGuiGraphics().flush();
        paint(mc, blink, keyName);
        THROTTLE.painted(now, key);
    }

    private static boolean held()
    {
        if (board == null) return false;
        for (LaunchBoardR66.Unit unit : board.units()) if (unit.held()) return true;
        return false;
    }

    private static float ease(float dt, float time)
    {
        return 1 - (float) Math.exp(-dt / time);
    }

    // ----- the screen -----

    private static void paint(Minecraft mc, boolean blink, String keyName)
    {
        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Matrix4f oldProjection = RenderSystem.getProjectionMatrix();
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, WIDE, HIGH, 0, 1000, 3000), VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        view.translate(0, 0, -2000);
        RenderSystem.applyModelViewMatrix();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        screen(g, mc.font, blink, keyName);
        g.flush();
        // The display's scan lines, as on the other consoles: every other row of texels a little darker.
        g.pose().pushPose();
        g.pose().scale(1F / scale, 1F / scale, 1);
        for (int y = 1; y < HIGH * scale; y += 2) g.fill(0, y, WIDE * scale, y + 1, 0x24000000);
        g.pose().popPose();
        g.flush();
        view.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
        mc.getMainRenderTarget().bindWrite(true);
    }

    /** What the screen shows, but the Units' points (drawn every frame over it). */
    private static void screen(GuiGraphics g, Font font, boolean blink, String keyName)
    {
        // The ground and edge of the other consoles' windows.
        g.fill(0, 0, 1, HIGH, AMBER);
        g.fill(1, 0, WIDE, HIGH, GROUND);
        g.fill(1, 0, 30, 1, AMBER);
        g.fill(WIDE - 6, HIGH - 1, WIDE, HIGH, AMBER & 0x00FFFFFF | 0x80000000);
        String hint = "[" + keyName + "]";
        text(g, font, I18n.get("hud.projectseele.launch_board.title"), 5, TITLE_Y, WIDE - 12 - font.width(hint), AMBER);
        g.drawString(font, hint, WIDE - 4 - font.width(hint), TITLE_Y, 0xFF6E7A78, false);
        g.fill(5, TITLE_RULE_Y, WIDE - 5, TITLE_RULE_Y + 1, 0x50BCC8C4);

        // The surface, the stretches' names, the nodes, the lines.
        for (int x = 5; x < LABEL_X - 4; x += 4) g.fill(x, GROUND_Y, x + 2, GROUND_Y + 1, GREY);
        label(g, font, "hud.projectseele.launch_board.stretch.surface", (SURFACE_DOT_Y + GROUND_Y) / 2);
        label(g, font, "hud.projectseele.launch_board.stretch.shaft", (OUTLET_Y + BANK_Y) / 2);
        label(g, font, "hud.projectseele.launch_board.stretch.transfer", (BANK_Y + TRANSFER_Y) / 2);
        label(g, font, "hud.projectseele.launch_board.stretch.cage", (TRANSFER_Y + CAGE_Y) / 2);
        for (int node : new int[]{OUTLET_Y, BANK_Y, TRANSFER_Y, CAGE_Y}) g.fill(5, node, LABEL_X - 4, node + 1, 0x30BCC8C4);
        for (int i = 0; i < LaunchBoardR66.UNITS; i++)
        {
            int x = LINE_X[i], colour = UNIT_COLOURS[i];
            boolean none = board == null || board.unit(i).status() == LaunchBoardR66.Status.NONE;
            int strength = none ? 0x30 : i == own ? 0xC0 : 0x70;
            g.fill(x, OUTLET_Y, x + 1, CAGE_Y + 1, strength << 24 | colour & 0xFFFFFF);
            for (int node : new int[]{OUTLET_Y, BANK_Y, TRANSFER_Y, CAGE_Y}) g.fill(x - 2, node, x + 3, node + 1, none ? 0x50BCC8C4 : MUTED);
            // The cage at the line's foot.
            g.fill(x - 3, CAGE_Y + 1, x + 4, CAGE_Y + 2, none ? 0x50BCC8C4 : MUTED);
        }

        // The states.
        g.fill(5, ROWS_RULE_Y, WIDE - 5, ROWS_RULE_Y + 1, 0x50BCC8C4);
        for (int i = 0; i < LaunchBoardR66.UNITS; i++)
        {
            int y = ROW_Y + i * ROW_HIGH, colour = UNIT_COLOURS[i];
            if (i == own) g.fill(2, y - 1, WIDE - 2, y + ROW_HIGH - 1, 0x30000000 | colour & 0xFFFFFF);
            g.fill(4, y + 1, 9, y + 6, colour);
            g.drawString(font, String.format(Locale.ROOT, "%02d", i), 11, y, colour, false);
            LaunchBoardR66.Unit unit = board == null ? null : board.unit(i);
            if (unit == null)
            {
                g.drawString(font, "--", 26, y, GREY, false);
                continue;
            }
            String figure = "";
            int figureColour = MUTED;
            if (unit.held())
            {
                figure = I18n.get("hud.projectseele.launch_board.held");
                figureColour = blink ? AMBER : 0xFF6E5A3C;
            }
            else if (unit.countdown())
            {
                figure = I18n.get("hud.projectseele.launch_board.countdown", unit.figure() - LaunchBoardR66.COUNTDOWN);
                figureColour = ORANGE;
            }
            else if (unit.percent()) figure = unit.figure() + "%";
            int figureLeft = WIDE - 3 - font.width(figure);
            text(g, font, I18n.get(unit.status().key()), 26, y, figureLeft - 28, tone(unit.status().tone));
            if (!figure.isEmpty()) g.drawString(font, figure, figureLeft, y, figureColour, false);
        }
    }

    private static void label(GuiGraphics g, Font font, String key, int middle)
    {
        text(g, font, I18n.get(key), LABEL_X, middle - 4, WIDE - 2 - LABEL_X, 0xFFA89A88);
    }

    private static void text(GuiGraphics g, Font font, String text, int x, int y, int width, int colour)
    {
        g.drawString(font, PlugDisplayLayoutR66.fit(text, Math.max(0, width), sign -> font.width(String.valueOf((char) sign))), x, y, colour, false);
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

    // ----- in the cabin -----

    /**
     * The board's casing, its screen, the screen's glow and the Units' points, in the cockpit's pass after the other
     * windows (PilotCockpitR64.draw), with the plug's frame and its pitch and yaw against the view.
     */
    public static void draw(Matrix4f plug, float pitch, float yaw)
    {
        long nanos = Util.getNanos();
        float dt = lastDraw == 0 ? 0 : Mth.clamp((nanos - lastDraw) / 1e9F, 0, .1F);
        lastDraw = nanos;
        if (shown < .01F || target == null || !PlugDisplayR66.frameShown() || GameRenderer.getPositionColorShader() == null) return;
        float down = PlugCannonSightR64.down();
        if (down > PlugCannonSightR64.COVERING) return;
        if (where == null) where = place();
        guard += (PlugDisplayLayoutR66.guard(where, pitch, yaw) - guard) * (dt == 0 ? 1 : ease(dt, .10F));
        float wall = 1 - smooth(Mth.clamp(down / PlugCannonSightR64.COVERING, 0, 1));
        long now = Util.getMillis();
        float alpha = shown * wall * guard * (.97F + .03F * Mth.sin(now * .011F + 9.1F));
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        Vector3f p = new Vector3f();

        // The casing: solid, in the cabin's depth, so that the yokes stand in front of it.
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        casing(buffer, plug);
        BufferUploader.drawWithShader(buffer.end());

        // The screen, under the LCL's warmth; a hit reddens it for a moment, as the other windows.
        float damage = ClientForgeEvents.damageFlash(0);
        float r = 1, gr = .95F - .25F * damage, b = .88F - .30F * damage;
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float[][] corners = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};
        for (float[] st : corners)
        {
            point(st[0], st[1], 0, p);
            plug.transformPosition(p);
            buffer.vertex(p.x, p.y, p.z).uv(st[0], 1 - st[1]).color(r * alpha, gr * alpha, b * alpha, alpha).endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());

        // The glow round its edge, adding light.
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        glow(buffer, plug, AMBER, alpha * .22F);
        BufferUploader.drawWithShader(buffer.end());

        // The Units' points, where they glide to.
        RenderSystem.defaultBlendFunc();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        if (board != null && placed)
            for (int i = 0; i < LaunchBoardR66.UNITS; i++)
            {
                LaunchBoardR66.Unit unit = board.unit(i);
                if (unit.status() == LaunchBoardR66.Status.NONE) continue;
                float lit = unit.held() && now / 250 % 2 == 0 ? .35F : 1;
                float x = LINE_X[i] + .5F, y = lineY(SHOWN_AT[i]), half = i == own ? 3.2F : 2.4F;
                rect(buffer, plug, x - half - .9F, y - half - .9F, x + half + .9F, y + half + .9F, INK, alpha);
                rect(buffer, plug, x - half, y - half, x + half, y + half, UNIT_COLOURS[i], alpha * lit);
                if (i == own) rect(buffer, plug, x - 1, y - 1, x + 1, y + 1, WHITE, alpha * lit);
            }
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.depthMask(true);
    }

    private static float smooth(float value)
    {
        return value * value * (3 - 2 * value);
    }

    /** A rectangle on the screen, in its interface units, a little out towards the pilot. */
    private static void rect(BufferBuilder buffer, Matrix4f plug, float x0, float y0, float x1, float y1, int argb, float alpha)
    {
        float a = (argb >>> 24) / 255F * alpha, r = (argb >> 16 & 255) / 255F, g = (argb >> 8 & 255) / 255F, b = (argb & 255) / 255F;
        Vector3f p = new Vector3f();
        float[][] corners = {{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (float[] xy : corners)
        {
            point(xy[0] / WIDE, xy[1] / HIGH, .004F, p);
            plug.transformPosition(p);
            buffer.vertex(p.x, p.y, p.z).color(r, g, b, a).endVertex();
        }
    }

    private static void glow(BufferBuilder buffer, Matrix4f plug, int argb, float alpha)
    {
        float r = (argb >> 16 & 255) / 255F, g = (argb >> 8 & 255) / 255F, b = (argb & 255) / 255F, out = 5;
        float[][] inner = {{0, 0}, {WIDE, 0}, {WIDE, HIGH}, {0, HIGH}}, outer = {{-out, -out}, {WIDE + out, -out}, {WIDE + out, HIGH + out}, {-out, HIGH + out}};
        Vector3f p = new Vector3f();
        for (int i = 0; i < 4; i++)
        {
            int j = (i + 1) % 4;
            float[][] quad = {inner[i], inner[j], outer[j], outer[i]};
            for (int k = 0; k < 4; k++)
            {
                point(quad[k][0] / WIDE, quad[k][1] / HIGH, .002F, p);
                plug.transformPosition(p);
                buffer.vertex(p.x, p.y, p.z).color(r, g, b, k < 2 ? alpha : 0).endVertex();
            }
        }
    }

    /** The casing round the screen, as PlugFrameMeshR66 builds the other consoles', and its two arms to the cage. */
    private static void casing(BufferBuilder buffer, Matrix4f plug)
    {
        float hw = WIDTH / 2, hh = HEIGHT / 2, bezel = .016F, lip = .008F, deep = .05F;
        float[][] inner = {{-hw, hh}, {hw, hh}, {hw, -hh}, {-hw, -hh}};
        float[][] outer = {{-hw - bezel, hh + bezel}, {hw + bezel, hh + bezel}, {hw + bezel, -hh - bezel}, {-hw - bezel, -hh - bezel}};
        Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f();
        casingPoint(inner[0][0], inner[0][1], -.002F, a); casingPoint(inner[1][0], inner[1][1], -.002F, b);
        casingPoint(inner[2][0], inner[2][1], -.002F, c); casingPoint(inner[3][0], inner[3][1], -.002F, d);
        quad(buffer, plug, a, b, c, d, GLASS, 1);
        for (int i = 0; i < 4; i++)
        {
            int j = (i + 1) % 4;
            casingPoint(inner[i][0], inner[i][1], 0, a); casingPoint(inner[j][0], inner[j][1], 0, b); casingPoint(outer[j][0], outer[j][1], lip, c); casingPoint(outer[i][0], outer[i][1], lip, d);
            quad(buffer, plug, a, b, c, d, BEZEL, shade(a, b, c, d, false));
            casingPoint(outer[i][0], outer[i][1], lip, a); casingPoint(outer[j][0], outer[j][1], lip, b); casingPoint(outer[j][0], outer[j][1], -deep, c); casingPoint(outer[i][0], outer[i][1], -deep, d);
            quad(buffer, plug, a, b, c, d, CASE, shade(a, b, c, d, true));
        }
        casingPoint(outer[0][0], outer[0][1], -deep, a); casingPoint(outer[1][0], outer[1][1], -deep, b); casingPoint(outer[2][0], outer[2][1], -deep, c); casingPoint(outer[3][0], outer[3][1], -deep, d);
        quad(buffer, plug, a, b, c, d, CASE, shade(a, b, c, d, true));
        // Two arms from its back to the cage's second ring, at its right and lower right corners.
        strut(buffer, plug, casingPoint(hw * .6F, hh * .4F, -deep, new Vector3f()), PlugFrameMeshR66.NODES[PlugFrameMeshR66.node(1, 2)], .016F);
        strut(buffer, plug, casingPoint(hw * .6F, -hh * .5F, -deep, new Vector3f()), PlugFrameMeshR66.NODES[PlugFrameMeshR66.node(1, 3)], .013F);
    }

    private static void strut(BufferBuilder buffer, Matrix4f plug, Vector3f from, Vector3f to, float half)
    {
        Vector3f along = new Vector3f(to).sub(from).normalize();
        Vector3f base = Math.abs(along.y) < .9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
        Vector3f u = base.fma(-base.dot(along), along).normalize();
        Vector3f v = new Vector3f(along).cross(u).normalize();
        Vector3f[][] sides = {{u, v}, {v, new Vector3f(u).negate()}, {new Vector3f(u).negate(), new Vector3f(v).negate()}, {new Vector3f(v).negate(), u}};
        Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f();
        for (Vector3f[] side : sides)
        {
            a.set(from).fma(half, side[0]).fma(half, side[1]);
            b.set(to).fma(half, side[0]).fma(half, side[1]);
            c.set(to).fma(half, side[0]).fma(-half, side[1]);
            d.set(from).fma(half, side[0]).fma(-half, side[1]);
            quad(buffer, plug, a, b, c, d, ARM, shade(a, b, c, d, false));
        }
    }

    /** The picture's light on a face seen from the eye, as PlugFrameMeshR66 shades the cage (less its bevels' glint). */
    private static float shade(Vector3f a, Vector3f b, Vector3f c, Vector3f d, boolean side)
    {
        Vector3f n = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a));
        if (n.lengthSquared() < 1e-12F) n.set(c).sub(b).cross(new Vector3f(a).sub(b));
        n.normalize();
        Vector3f middle = new Vector3f(a).add(b).add(c).add(d).mul(.25F);
        if (n.dot(middle) > 0) n.negate();
        float lit = Math.max(0, n.dot(SUN)), sky = .5F + .5F * n.y;
        float shade = (.50F + .28F * sky + .55F * lit) * (.80F - .116F * Math.max(-2.8F, Math.min(0, middle.z)));
        return side ? shade * .70F : shade;
    }

    private static void quad(BufferBuilder buffer, Matrix4f plug, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float[] colour, float shade)
    {
        float r = Math.min(1, colour[0] * shade), g = Math.min(1, colour[1] * shade), bl = Math.min(1, colour[2] * shade);
        Vector3f p = new Vector3f();
        for (Vector3f corner : new Vector3f[]{a, b, c, d})
        {
            plug.transformPosition(p.set(corner));
            buffer.vertex(p.x, p.y, p.z).color(r, g, bl, 1).endVertex();
        }
    }
}
