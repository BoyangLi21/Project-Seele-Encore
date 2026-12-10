package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.ALERTS;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.COMMS;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.COUNT;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.EJECT;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.HIGH;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.MAP;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.POWER;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.SEQUENCE;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.UNIT;
import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.WIDE;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.projectseele.ProjectSeele;
import com.projectseele.client.AircraftRenderClockR21;
import com.projectseele.client.ClientAlarmState;
import com.projectseele.client.ClientForgeEvents;
import com.projectseele.client.FirstBattleClient;
import com.projectseele.client.Keybinds;
import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Place;
import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Throttle;
import com.projectseele.config.SeeleConfig;
import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.EvaAirTransportR31;
import com.projectseele.entity.EvaPrototypeEntity;
import com.projectseele.entity.EvaShutdownR30;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.UmbilicalRulesR66;
import com.projectseele.world.EvaPilotResolver;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * R66: the plug's display, in first person: the readouts are screens on consoles in the cabin, in its cage, not a
 * flat layer over the picture.
 * <p>
 * Up to R65 every readout of the plug (EvaPilotDisplayR45's power, Unit and weapon windows and its warnings, the
 * chat window, the eject question, the cabin sequence's line, the Angel alarm's red edges) was drawn on the screen
 * over the yokes. Here each is painted into a texture of its own (only when what it says changes, ten times a second
 * at most) and laid on its console's screen (PlugConsolesR66 has them: the Unit's state at the lower left, what is
 * said at the upper right, the map at the upper left, the power overhead, the warnings low in the middle), turning
 * with the plug and the seat,
 * lit by itself: NERV's amber and green on a dark ground, a scan line every other texel, a faint glow round its
 * edge, the LCL's colour over it as over everything in the plug. Figures that run every frame (the countdown's
 * hundredths, the synchronisation's two waves, a voice's level) are drawn as shapes on the window, not painted.
 * Around them stands the cage the display's panes are held in (PlugFrameMeshR66), which also builds the consoles'
 * casings and arms; at the picture's middle is a small open cross and nothing else (the scale that stood there is
 * gone: the owner, 2026-11-30).
 * <p>
 * Everything here is drawn in the cockpit's own pass (PilotCockpitR64.draw): after the world and whatever shader pack
 * has finished with it, with the cockpit's own projection, depth of its own, and only the game's own shaders
 * (position-colour and position-texture-colour), the same way the yokes have been drawn since R64. Off with
 * screen_effects.diegeticCockpitHud in the client config: the flat overlays come back, the frame goes.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class PlugDisplayR66
{
    private static final int AMBER = 0xFFE8A058, WHITE = 0xFFE2E7DF, MUTED = 0xFFBCC8C4, RED = 0xFFF16B51, GREEN = 0xFFA6C49A,
            ORANGE = 0xFFFF7A00, PALE = 0xFFE8D2B8, GREY = 0xFF8A8178, CYAN = 0xFF75D0DA, PLAIN = 0xFFC4CCC8;
    /** A window's dark ground, and writing on a block of colour. */
    private static final int GROUND = 0xC40A1012, INK = 0xFF0A1012;
    /** At most so many windows are painted in one frame; the rest wait for the next. */
    private static final int PAINTS_PER_FRAME = 2;

    /** What a window shows, written once for both its key (what changed) and its texture (what is drawn). */
    @FunctionalInterface
    private interface Painter { void paint(Canvas canvas); }

    private interface Canvas
    {
        void fill(int x0, int y0, int x1, int y1, int argb);
        void text(String text, int x, int y, int argb);
        int width(String text);
        /** The window's ground is this high: the scan lines run over it and not below. */
        default void ground(int high) {}
    }

    private static final TextureTarget[] TARGETS = new TextureTarget[COUNT];
    private static final Throttle[] THROTTLES = new Throttle[COUNT];
    private static final int[] ACCENT = new int[COUNT], GROUNDED = new int[COUNT];
    private static final float[] SHOWN = new float[COUNT], GUARD = new float[COUNT];
    private static final boolean[] WANT = new boolean[COUNT];
    private static final Painter[] PAINTERS = new Painter[COUNT];
    private static int scale;
    private static Place[] wall, visor;
    private static float laidAspect = -1;
    private static long lastFrame;

    private static final PlugFrameMeshR66 FRAME = new PlugFrameMeshR66();
    private static VertexBuffer frameSolid, frameGlow, frameBand;
    private static float[][] paneFills;

    /** What this frame shows, worked out by {@link #prepare}. */
    private static boolean frameShown, aimShown, useVisor;
    private static float aimAlpha, wallAlpha = 1, visorAlpha, jitterYaw, jitterElevation, blink = 1, damage;
    private static EvaUnit01Entity eva;
    private static float partialTick;
    /** The countdown's figures (minutes, seconds, hundredths; -1 dashes), whether they show, their colour. */
    private static int liveMinutes = -1, liveSeconds = -1, liveHundredths = -1, liveColour = AMBER;
    private static boolean liveFigures;
    private static float liveSynchro;
    private static long voiceBorn = -1;

    /** The line over the hotbar while the display has the plug: shown in the warnings window instead. */
    private static String notice = "";
    private static long noticeUntil;
    /** When the cable was last jettisoned or cut, for the warning. */
    private static byte lastCable = -1;
    private static long cableChangedAt = -100000;

    static
    {
        for (int i = 0; i < COUNT; i++) THROTTLES[i] = new Throttle(100, 125);
    }

    private PlugDisplayR66() {}

    public static boolean enabled()
    {
        return PilotCockpitR64.ON && SeeleConfig.DIEGETIC_COCKPIT_HUD.get();
    }

    /**
     * First person in the plug (a capsule, or a Unit the player pilots), the display on: the plug's readouts are its
     * windows, and the overlays that drew them on the screen stand aside.
     */
    public static boolean replacesOverlays(Minecraft mc)
    {
        if (!enabled() || mc.player == null || mc.level == null) return false;
        if (!mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player || FirstBattleClient.active()) return false;
        return mc.player.getVehicle() instanceof EntryPlugCarrierEntity || EvaPilotResolver.controlTarget(mc.player) != null;
    }

    /**
     * The map is on its console in the cabin (or the plug has not come up yet): the minimap over the picture is not
     * drawn (AreaMapMinimapMixin). Out of the plug, or in an outside view, it is back.
     */
    public static boolean mapInCabin()
    {
        return replacesOverlays(Minecraft.getInstance());
    }

    /** The frame of beams and panes is drawn this frame (PilotCockpitR64 leaves its old rings out then). */
    public static boolean frameShown()
    {
        return frameShown;
    }

    /** Something of the display is drawn this frame: the cockpit's pass must run. */
    static boolean anything()
    {
        if (frameShown || aimShown) return true;
        for (int i = 0; i < COUNT; i++) if (SHOWN[i] > .01F) return true;
        return false;
    }

    /** A line for the warnings window, a few seconds (the client's own hints that went over the hotbar). */
    public static void notice(Component message)
    {
        notice = message.getString();
        noticeUntil = Util.getMillis() + 3500;
    }

    /** What the server puts over the hotbar comes to the warnings window while the display has the plug. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void heard(ClientChatReceivedEvent.System event)
    {
        if (event.isOverlay() && !event.isCanceled() && replacesOverlays(Minecraft.getInstance())) notice(event.getMessage());
    }

    @SubscribeEvent
    public static void vanilla(RenderGuiOverlayEvent.Pre event)
    {
        if (event.getOverlay() == VanillaGuiOverlay.RECORD_OVERLAY.type() && replacesOverlays(Minecraft.getInstance())) event.setCanceled(true);
    }

    // ----- once a frame -----

    /** Not in the plug's first person (or the display is off): nothing of it is drawn, and it comes back faded in. */
    static void off()
    {
        frameShown = aimShown = false;
        aimAlpha = 0;
        java.util.Arrays.fill(SHOWN, 0);
        lastFrame = 0;
        eva = null;
    }

    /**
     * Once a frame, from the cockpit's overlay before its pass: what the display shows, and its windows painted as
     * they are due. Must run outside the cockpit's projection (it draws into the windows' own textures).
     *
     * @param wallOn the plug's wall carries the picture (the Unit is synchronised)
     * @param pitch  the plug's pitch against the view (the consoles are the cabin's), radians
     * @param yaw    the plug's yaw against the view, radians
     */
    static void prepare(Minecraft mc, LocalPlayer player, float partial, boolean wallOn, float pitch, float yaw)
    {
        long nanos = AircraftRenderClockR21.frameNanos();
        float dt = lastFrame == 0 ? 0 : Mth.clamp((nanos - lastFrame) / 1e9F, 0, .1F);
        lastFrame = nanos;
        long now = Util.getMillis();
        partialTick = partial;
        var window = mc.getWindow();
        int pixelsHigh = Math.max(1, window.getHeight());
        float aspect = window.getWidth() / (float) pixelsHigh;
        if (wall == null || Math.abs(aspect - laidAspect) > 1e-3F)
        {
            laidAspect = aspect;
            wall = PlugConsolesR66.places();
            int[] sight = PlugCannonSightR64.window(1000, 1000);
            visor = PlugDisplayLayoutR66.visor(PilotCockpitR64.FOV, aspect, (sight[3] - sight[1]) / 1000F);
        }
        int wanted = PlugDisplayLayoutR66.scale(pixelsHigh, PilotCockpitR64.FOV);
        if (wanted != scale)
        {
            scale = wanted;
            for (int i = 0; i < COUNT; i++)
            {
                if (TARGETS[i] != null) TARGETS[i].destroyBuffers();
                TARGETS[i] = null;
                THROTTLES[i].reset();
            }
        }

        eva = EvaPilotResolver.controlTarget(player);
        EntryPlugCarrierEntity plug = player.getVehicle() instanceof EntryPlugCarrierEntity carrier ? carrier : null;
        boolean booted = PlugDisplayBootR66.booted();
        boolean activation = eva != null && eva.isActivationCinematicActive();
        float down = PlugCannonSightR64.down();
        useVisor = down > PlugCannonSightR64.COVERING;
        wallAlpha = 1 - smooth(Mth.clamp(down / PlugCannonSightR64.COVERING, 0, 1));
        visorAlpha = smooth(Mth.clamp((down - PlugCannonSightR64.SETTLING) / (1 - PlugCannonSightR64.SETTLING), 0, 1));
        frameShown = PilotCockpitR64.interior() && (wallOn || !booted);
        boolean sighted = eva != null && ClientForgeEvents.isRifleSightActive(eva);
        aimShown = wallOn && booted && eva != null && !activation && !sighted && wallAlpha > .01F;
        aimAlpha += ((aimShown ? wallAlpha : 0) - aimAlpha) * ease(dt, .12F);
        aimShown |= aimAlpha > .01F;
        damage = ClientForgeEvents.damageFlash(partial);
        boolean berserk = eva != null && PilotBerserkViewR64.active(eva);
        if (berserk && eva.isBerserk() && (eva.berserkPhaseAge(partial) < 60 || (int) (eva.berserkPhaseAge(partial) / 2) % 49 < 2))
        {
            int frame = (int) (eva.berserkPhaseAge(partial) / 2);
            jitterYaw = (frame % 7 - 3) * .12F;
            jitterElevation = (frame % 5 - 2) * .08F;
        }
        else jitterYaw = jitterElevation = 0;

        // The cable's state turning to jettisoned or cut is a warning for a few seconds.
        if (eva != null)
        {
            byte cable = eva.umbilicalStateR66();
            if (lastCable >= 0 && cable != lastCable && (cable == UmbilicalRulesR66.CUT || cable == UmbilicalRulesR66.PURGED)) cableChangedAt = now;
            lastCable = cable;
        }
        else lastCable = -1;

        List<PlugChatLogR66.Entry> said = PilotChatPanelR64.current(now);
        List<String[]> alerts = alerts(eva, partial, now);
        boolean unitUp = eva != null && !activation && booted;
        WANT[POWER] = unitUp;
        WANT[UNIT] = unitUp && !useVisor;
        // (a console with nothing to say shows that it is on: its glass is never a black plate in the cabin)
        WANT[COMMS] = booted && (unitUp || !said.isEmpty());
        WANT[ALERTS] = booted && (unitUp || !alerts.isEmpty());
        WANT[EJECT] = PlugEjectConfirmR64.asking();
        WANT[MAP] = unitUp && !useVisor && mc.level != null;
        if (WANT[MAP]) PlugMapR66.prepare(mc.level, eva, partial);
        float sequence = PilotCockpitR64.sequence(player, partial);
        boolean sealed = plug != null && plug.getCabinStage() == EntryPlugCarrierEntity.CABIN_SEALED_DARK;
        boolean released = plug != null && PilotSequenceDisplayR64.leaving(plug) && PilotLclR64.fill() > 0;
        float sequenceFade = sequence > .80F ? Mth.clamp(1 - (sequence - .80F) / .20F, 0, 1) : 1;
        boolean leaving = plug != null && PilotSequenceDisplayR64.leaving(plug);
        WANT[SEQUENCE] = booted && sequence >= 0 && (sealed || released || !leaving && sequenceFade > .05F);

        PAINTERS[POWER] = eva == null ? null : c -> power(c, eva, partial);
        PAINTERS[UNIT] = eva == null ? null : c -> unit(c, eva, partial);
        PAINTERS[COMMS] = c -> comms(c, said, now);
        PAINTERS[ALERTS] = c -> alertsWindow(c, alerts);
        PAINTERS[EJECT] = PlugDisplayR66::eject;
        PAINTERS[SEQUENCE] = c -> sequence(c, plug, sequence, sealed, released, sequenceFade);
        PAINTERS[MAP] = eva == null || !PlugMapR66.ready() ? null : c -> map(c, eva);
        if (eva != null) live(eva, partial);
        voiceBorn = -1;
        for (PlugChatLogR66.Entry line : said)
            if ((line.kind == PlugChatSourceR64.Kind.PERSON || line.kind == PlugChatSourceR64.Kind.COMMAND) && PlugChatLogR66.speaking(line, now)) voiceBorn = line.born;
        boolean blinking = !alerts.isEmpty() && "1".equals(alerts.get(0)[2]);
        blink = blinking ? (now / 250 % 2 == 0 ? 1 : .45F) : 1;

        // R66: every window says whether it is due; the ones that waited longest are painted first. Taking them in
        // the order of the wall let the power and the Unit, whose figures move every frame, have both turns of
        // every frame at a launch's frame rate, and the comms window was never painted.
        boolean[] due = new boolean[COUNT];
        long[] last = new long[COUNT];
        int[] keyed = new int[COUNT];
        Keys[] canvases = new Keys[COUNT];
        for (int id = 0; id < COUNT; id++)
        {
            SHOWN[id] += ((WANT[id] ? 1 : 0) - SHOWN[id]) * ease(dt, id == EJECT || id == ALERTS ? .06F : .14F);
            if (SHOWN[id] < .01F || PAINTERS[id] == null) continue;
            Place place = wall[id];
            GUARD[id] += (PlugDisplayLayoutR66.guard(place, pitch, yaw) - GUARD[id]) * ease(dt, .10F);
            Keys keys = new Keys(mc.font);
            PAINTERS[id].paint(keys);
            keyed[id] = keys.key * 31 + scale;
            canvases[id] = keys;
            due[id] = THROTTLES[id].due(now, keyed[id], id == COMMS && fading(said, now));
            last[id] = THROTTLES[id].last();
        }
        for (int id : PlugDisplayLayoutR66.turns(due, last, PAINTS_PER_FRAME))
        {
            paint(mc, id, PAINTERS[id]);
            ACCENT[id] = canvases[id].accent;
            GROUNDED[id] = canvases[id].grounded;
            THROTTLES[id].painted(now, keyed[id]);
        }
    }

    private static boolean fading(List<PlugChatLogR66.Entry> said, long now)
    {
        for (PlugChatLogR66.Entry line : said) if (PlugChatLogR66.changing(line, now)) return true;
        return false;
    }

    private static float ease(float dt, float time)
    {
        return 1 - (float) Math.exp(-dt / time);
    }

    private static float smooth(float value)
    {
        return value * value * (3 - 2 * value);
    }

    // ----- painting a window's texture -----

    /** Records what a painter would draw: a key that changes with it, the edge colour, the ground's height. */
    private static final class Keys implements Canvas
    {
        final Font font;
        int key = 17, accent = AMBER, grounded;

        Keys(Font font) { this.font = font; }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb)
        {
            key = (((key * 31 + x0) * 31 + y0) * 31 + x1) * 31 + y1;
            key = key * 31 + argb;
            if (x0 == 0 && y0 == 0 && x1 == 1) accent = argb;
        }

        @Override public void text(String text, int x, int y, int argb)
        {
            key = ((key * 31 + text.hashCode()) * 31 + x) * 31 + y;
            key = key * 31 + argb;
        }

        @Override public int width(String text) { return font.width(text); }

        @Override public void ground(int high) { grounded = high; key = key * 31 + high; }
    }

    private static final class Draws implements Canvas
    {
        final GuiGraphics g;
        final Font font;
        int grounded;

        Draws(GuiGraphics g, Font font) { this.g = g; this.font = font; }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) { g.fill(x0, y0, x1, y1, argb); }

        @Override public void text(String text, int x, int y, int argb) { g.drawString(font, text, x, y, argb, false); }

        @Override public int width(String text) { return font.width(text); }

        @Override public void ground(int high) { grounded = high; }
    }

    private static TextureTarget target(int id)
    {
        if (TARGETS[id] == null)
        {
            TARGETS[id] = new TextureTarget(WIDE[id] * scale, HIGH[id] * scale, true, Minecraft.ON_OSX);
            TARGETS[id].setFilterMode(GL11.GL_LINEAR);
        }
        return TARGETS[id];
    }

    /** Paints one window into its texture, in interface units (the texture is so many texels to one). */
    private static void paint(Minecraft mc, int id, Painter painter)
    {
        TextureTarget target = target(id);
        target.setClearColor(0, 0, 0, 0);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);
        Matrix4f oldProjection = RenderSystem.getProjectionMatrix();
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, WIDE[id], HIGH[id], 0, 1000, 3000), VertexSorting.ORTHOGRAPHIC_Z);
        PoseStack view = RenderSystem.getModelViewStack();
        view.pushPose();
        view.setIdentity();
        view.translate(0, 0, -2000);
        RenderSystem.applyModelViewMatrix();
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        Draws draws = new Draws(g, mc.font);
        painter.paint(draws);
        g.flush();
        // The display's scan lines: every other row of texels a little darker, over the ground only.
        int texels = Math.min(HIGH[id], draws.grounded) * scale;
        if (texels > 0)
        {
            g.pose().pushPose();
            g.pose().scale(1F / scale, 1F / scale, 1);
            for (int y = 1; y < texels; y += 2) g.fill(0, y, WIDE[id] * scale, y + 1, 0x24000000);
            g.pose().popPose();
            g.flush();
        }
        view.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
        mc.getMainRenderTarget().bindWrite(true);
    }

    // ----- the windows' contents -----

    /** A window's ground: dark, a bright edge at its left, a notch at its top, a tick at its lower right. */
    private static void chrome(Canvas c, int w, int h, int accent)
    {
        c.ground(h);
        c.fill(0, 0, 1, h, accent);
        c.fill(1, 0, w, h, GROUND);
        c.fill(1, 0, Math.min(30, w), 1, accent);
        c.fill(w - 6, h - 1, w, h, accent & 0x00FFFFFF | 0x80000000);
    }

    private static void line(Canvas c, String text, int x, int y, int width, int colour)
    {
        c.text(PlugDisplayLayoutR66.fit(text, Math.max(0, width), sign -> c.width(String.valueOf((char) sign))), x, y, colour);
    }

    private static void right(Canvas c, String text, int right, int y, int colour)
    {
        c.text(text, right - c.width(text), y, colour);
    }

    private static void centred(Canvas c, String text, int w, int y, int colour)
    {
        String fitted = PlugDisplayLayoutR66.fit(text, w - 8, sign -> c.width(String.valueOf((char) sign)));
        c.text(fitted, (w - c.width(fitted)) / 2, y, colour);
    }

    /** A bar of ten cells. */
    private static void gauge(Canvas c, int x, int y, int width, float value, int colour)
    {
        int cells = 10, cell = Math.max(2, width / cells), lit = Math.round(Mth.clamp(value, 0, 1) * cells);
        for (int i = 0; i < cells; i++) c.fill(x + i * cell, y, x + i * cell + cell - 1, y + 4, i < lit ? colour : 0x38BCC8C4);
    }

    /** The battery's time left at the current drain, running on between ticks as EvaPilotDisplayR45 has it. */
    private static float powerLeft(EvaUnit01Entity eva, float partial)
    {
        int ticks = Math.max(0, eva.getPowerTicks());
        return Math.max(0, eva.powerSecondsLeft() - (ticks > 0 && eva.umbilicalR66().drainPerTick() >= .5F ? partial / 20F : 0));
    }

    /** The power: the original's countdown once the cable is gone; the charge and the cable on it. */
    private static void power(Canvas c, EvaUnit01Entity eva, float partial)
    {
        int w = WIDE[POWER];
        if (PilotBerserkViewR64.active(eva))
        {
            boolean running = eva.isBerserk();
            chrome(c, w, 40, running ? RED : AMBER);
            line(c, I18n.get(running ? "hud.projectseele.plug.internal" : "hud.projectseele.berserk.stopped"), 5, 4, w - 10, running ? RED : AMBER);
            if (!running) line(c, eva.synchronizationText(partial).getString(), 5, 16, w - 10, AMBER);
            c.fill(5, 31, w - 5, 34, running ? 0x60F16B51 : 0x38BCC8C4);
            return;
        }
        if (eva.isExperimentalUnit())
        {
            chrome(c, w, 50, GREEN);
            line(c, I18n.get("hud.projectseele.plug.reactor"), 5, 4, w - 10, GREEN);
            gauge(c, 5, 31, w - 10, 1, GREEN);
            String heading = String.format(Locale.ROOT, "%03d  %.0f km/h", Math.floorMod(Math.round(eva.getYRot()), 360), eva.getDeltaMovement().horizontalDistance() * 72);
            line(c, heading, 5, 38, w - 10, MUTED);
            return;
        }
        boolean stopped = EvaShutdownR30.disabled(eva) || !eva.isPoweredOn();
        boolean external = eva.isUmbilicalConnected(), rack = eva.isCarrierPowerConnected();
        byte cable = eva.umbilicalStateR66();
        int ticks = Math.max(0, eva.getPowerTicks());
        float charge = Mth.clamp(ticks / (float) Math.max(1, eva.getPowerCapacityTicks()), 0, 1);
        boolean low = !external && powerLeft(eva, partial) <= 60;
        int colour = stopped || low ? RED : external ? GREEN : AMBER;
        boolean fourth = !stopped && !rack;
        chrome(c, w, fourth ? 50 : 40, colour);
        String state = stopped ? I18n.get("hud.projectseele.cockpit.offline") : external ? I18n.get("hud.projectseele.cockpit.external")
                : cable == UmbilicalRulesR66.CUT ? I18n.get("hud.projectseele.cockpit.cut")
                : cable == UmbilicalRulesR66.PURGED ? I18n.get("hud.projectseele.cockpit.purged")
                : I18n.get("hud.projectseele.cockpit.internal");
        line(c, state, 5, 4, w - 8, colour);
        if (stopped) return;
        if (external)
        {
            line(c, charge < .995F ? I18n.get("hud.projectseele.cockpit.charging", Math.round(charge * 100))
                    : I18n.get("hud.projectseele.cockpit.umbilical"), 5, 16, w - 8, WHITE);
            gauge(c, 5, 31, w - 10, charge, GREEN);
            if (fourth)
            {
                float used = eva.umbilicalR66().cableUsed();
                int tone = used >= 1 ? RED : used >= UmbilicalRulesR66.WARN ? AMBER : MUTED;
                line(c, I18n.get("hud.projectseele.cockpit.cable", Math.round(used * 100)), 5, 38, 50, tone);
                gauge(c, 56, 41, w - 61, used, tone);
            }
            return;
        }
        gauge(c, 5, 31, w - 10, charge, colour);
        line(c, socketHint(eva), 5, 38, w - 8, eva.umbilicalR66().nearestSocketHint() == null ? MUTED : WHITE);
    }

    /** The countdown's figures and the synchronisation, worked out every frame: they are drawn as shapes, not painted. */
    private static void live(EvaUnit01Entity eva, float partial)
    {
        liveSynchro = eva.getSynchronizationRatio(partial);
        liveFigures = false;
        if (PilotBerserkViewR64.active(eva))
        {
            liveFigures = eva.isBerserk();
            liveMinutes = liveSeconds = liveHundredths = 0;
            liveColour = RED;
            return;
        }
        if (eva.isExperimentalUnit())
        {
            liveFigures = true;
            liveMinutes = liveSeconds = liveHundredths = -1;
            liveColour = GREEN;
            return;
        }
        boolean stopped = EvaShutdownR30.disabled(eva) || !eva.isPoweredOn();
        if (stopped) { liveFigures = true; liveMinutes = liveSeconds = liveHundredths = -1; liveColour = RED; return; }
        if (eva.isUmbilicalConnected()) return;
        int ticks = Math.max(0, eva.getPowerTicks());
        float left = powerLeft(eva, partial);
        int seconds = (int) left;
        liveFigures = true;
        liveMinutes = seconds / 60;
        liveSeconds = seconds % 60;
        liveHundredths = ticks <= 0 ? 0 : Mth.clamp((int) ((left - seconds) * 100), 0, 99);
        // The last ten seconds blink, as an alarm does.
        boolean lit = seconds > 10 || (net.minecraft.Util.getMillis() / 250 & 1) == 0;
        liveColour = !lit ? 0x40F16B51 : left <= 60 ? RED : AMBER;
    }

    /** R66: the nearest free socket the server names while unplugged: an arrow from the pilot's view and its distance. */
    private static String socketHint(EvaUnit01Entity eva)
    {
        var socket = eva.umbilicalR66().nearestSocketHint();
        var viewer = Minecraft.getInstance().player;
        if (socket == null || viewer == null) return I18n.get("hud.projectseele.cockpit.no_socket");
        int bearing = UmbilicalRulesR66.bearing(eva.getX(), eva.getZ(), socket.getX() + .5, socket.getZ() + .5);
        return I18n.get("hud.projectseele.cockpit.socket", UmbilicalRulesR66.arrow(bearing, viewer.getYRot()),
                Mth.floor(Math.sqrt(eva.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(socket)))));
    }

    /** The Unit: which, how well synchronised, its body and field, its weapon, whether it is held. */
    private static void unit(Canvas c, EvaUnit01Entity eva, float partial)
    {
        int w = WIDE[UNIT];
        float hull = Mth.clamp(eva.getHealth() / Math.max(1, eva.getMaxHealth()), 0, 1);
        boolean field = eva.isAtFieldOn();
        int accent = hull <= .34F ? RED : field ? GREEN : AMBER;
        chrome(c, w, HIGH[UNIT], accent);
        String name = eva instanceof EvaPrototypeEntity un ? com.projectseele.entity.Unit03SourceRigR53.displayName(un.getUNSerial())
                : String.format(Locale.ROOT, "EVA-%02d", eva.getUnitVariant());
        String ratio = eva.synchronizationText(partial).getString();
        // The Unit's name on a block of the console's colour, as a plate; a rule over the weapon's rows.
        int plate = Math.min(w - 16 - c.width(ratio), c.width(name) + 6);
        c.fill(3, 2, 3 + plate, 13, accent);
        line(c, name, 6, 4, plate - 4, INK);
        c.fill(5, 48, w - 5, 49, 0x50BCC8C4);
        right(c, ratio, w - 5, 4, eva.getSynchronizationRatio(partial) < 25 ? RED : WHITE);
        // The two waves of the synchronisation run at 5..127 x 15..24, drawn every frame.
        line(c, I18n.get("hud.projectseele.cockpit.hull", String.format(Locale.ROOT, "%03d", Math.round(hull * 100))), 5, 27, 52, hull <= .34F ? RED : MUTED);
        gauge(c, 58, 29, w - 63, hull, hull <= .34F ? RED : GREEN);
        line(c, String.format(Locale.ROOT, "AT %03d", Math.round(eva.getAtFieldEnergy())), 5, 37, 52, field ? GREEN : MUTED);
        gauge(c, 58, 39, w - 63, Mth.clamp(eva.getAtFieldEnergy() / Math.max(1, eva.getAtFieldCapacity()), 0, 1), field ? GREEN : AMBER);
        String ready = readiness(eva);
        line(c, Component.translatable(eva.getWeaponTranslationKey()).getString(), 5, 52, w - 14 - c.width(ready), WHITE);
        if (!ready.isEmpty()) right(c, ready, w - 5, 52, ready.equals(I18n.get("hud.projectseele.display.ready")) ? GREEN : AMBER);
        String held = restraint(eva);
        boolean locked = !held.isEmpty();
        String state = locked ? held : stance(eva);
        // (the radio's key is on the comms console, where the radio is)
        line(c, state, 5, 63, w - 10, locked ? RED : MUTED);
    }

    /** The weapon's state, where it has one: the cannon's charge or cooling, the UN unit's optic. */
    private static String readiness(EvaUnit01Entity eva)
    {
        if (eva instanceof EvaPrototypeEntity un)
            return un.isEyeLaserActive() ? I18n.get("hud.projectseele.display.charge", "--")
                    : un.eyeLaserCooldown() > 0 ? I18n.get("hud.projectseele.display.cooling", String.format(Locale.ROOT, "%.1f", un.eyeLaserCooldown() / 20F))
                    : I18n.get("hud.projectseele.display.ready");
        if (eva.getWeapon() != EvaUnit01Entity.WEAPON_CANNON) return "";
        if (eva.getCannonCooldown() > 0) return I18n.get("hud.projectseele.display.cooling", String.format(Locale.ROOT, "%.1f", eva.getCannonCooldown() / 20F));
        if (eva.getCannonCharge() > 0) return I18n.get("hud.projectseele.display.charge", Math.round(eva.chargeProgress() * 100) + "%");
        return I18n.get("hud.projectseele.display.ready");
    }

    /** What holds the Unit, or empty while nothing does. */
    private static String restraint(EvaUnit01Entity eva)
    {
        if (eva.isLaunchSequenceActive()) return I18n.get("hud.projectseele.display.restraint_launch");
        if (EvaAirTransportR31.active(eva)) return I18n.get("hud.projectseele.display.restraint_air");
        if (eva.isNervLogisticsLocked()) return I18n.get("hud.projectseele.display.restraint_locked");
        if (EvaShutdownR30.mode(eva) == EvaShutdownR30.POWER_LOCK) return I18n.get("hud.projectseele.display.restraint_pose");
        return "";
    }

    private static String stance(EvaUnit01Entity eva)
    {
        String body = eva.isShieldBraced() ? I18n.get("hud.projectseele.stance_shield") : eva.isPilotProne() ? I18n.get("hud.projectseele.cockpit.prone")
                : eva.isPilotCrouching() ? I18n.get("hud.projectseele.cockpit.crouch") : eva.isPilotSprinting() ? I18n.get("hud.projectseele.cockpit.sprint")
                : I18n.get("hud.projectseele.plug.drive");
        return I18n.get("hud.projectseele.display.restraint_free", body);
    }

    /** What is said to the pilot: who says it and what, the newest last, the oldest giving way when the rows run out. */
    private static void comms(Canvas c, List<PlugChatLogR66.Entry> said, long now)
    {
        int w = WIDE[COMMS], most = (HIGH[COMMS] - 13) / 10;
        List<PlugChatLogR66.Entry> shown = new ArrayList<>();
        List<List<String>> rows = new ArrayList<>();
        List<String> tags = new ArrayList<>();
        int total = 0;
        for (int i = said.size() - 1; i >= 0; i--)
        {
            PlugChatLogR66.Entry entry = said.get(i);
            String tag = "(" + PilotChatPanelR64.label(entry) + "):";
            List<String> parts = PlugChatRowsR64.split(entry.body, c.width(tag + " "), w - 10, Math.min(3, most), sign -> c.width(String.valueOf((char) sign)));
            if (total + parts.size() > most) break;
            total += parts.size();
            shown.add(0, entry); rows.add(0, parts); tags.add(0, tag);
        }
        if (shown.isEmpty())
        {
            // Nobody speaks: the console stands by, its channel open.
            chrome(c, w, 25, 0xFF6E7A78);
            c.text(I18n.get(PlugChatSourceR64.KEY_HEADER), 5, 3, 0xFF8E9A96);
            c.fill(5, 13, w - 5, 14, 0x40BCC8C4);
            // The key in brackets: a bare "O" before the words read as a count of nought.
            String radio = I18n.get("hud.projectseele.cockpit.comms_key", Keybinds.COMMAND_RADIO.getTranslatedKeyMessage().getString());
            line(c, I18n.get("hud.projectseele.cockpit.comms_idle"), 5, 15, w - 14 - c.width(radio), 0xFF6E7A78);
            right(c, radio, w - 5, 15, 0xFF8E9A96);
            return;
        }
        float strongest = 0;
        PlugChatLogR66.Entry voice = null;
        for (PlugChatLogR66.Entry entry : shown)
        {
            strongest = Math.max(strongest, PlugChatLogR66.strength(entry, now));
            if ((entry.kind == PlugChatSourceR64.Kind.PERSON || entry.kind == PlugChatSourceR64.Kind.COMMAND) && PlugChatLogR66.speaking(entry, now)) voice = entry;
        }
        int h = 13 + total * 10;
        chrome(c, w, h, ink(strongest, voice != null ? RED : AMBER));
        if (voice != null) c.text(I18n.get("hud.projectseele.chat.sound_only"), 5, 3, ink(PlugChatLogR66.strength(voice, now), RED));
        else c.text(I18n.get(PlugChatSourceR64.KEY_HEADER), 5, 3, ink(strongest, MUTED));
        int y = 13;
        for (int i = 0; i < shown.size(); i++)
        {
            PlugChatLogR66.Entry entry = shown.get(i);
            float strength = PlugChatLogR66.strength(entry, now);
            int who = switch (entry.kind) { case PLAYER -> WHITE; case PERSON -> CYAN; case COMMAND -> AMBER; case SYSTEM -> MUTED; };
            int what = entry.kind == PlugChatSourceR64.Kind.SYSTEM ? PLAIN : WHITE;
            List<String> parts = rows.get(i);
            for (int row = 0; row < parts.size(); row++)
            {
                if (row == 0)
                {
                    c.text(tags.get(i), 5, y, ink(strength, who));
                    if (!parts.get(0).isEmpty()) c.text(parts.get(0), 5 + c.width(tags.get(i) + " "), y, ink(strength, what));
                }
                else c.text(parts.get(row), 5, y, ink(strength, what));
                y += 10;
            }
        }
    }

    /** A colour at so much of its strength, in eighths (so that a fade repaints a few times, not every frame). */
    private static int ink(float strength, int colour)
    {
        float stepped = Math.round(Mth.clamp(strength, 0, 1) * 8) / 8F;
        return Math.max(4, Math.round(255 * .92F * stepped)) << 24 | colour & 0xFFFFFF;
    }

    /**
     * The warnings, the most pressing first: the launch, the Unit stopped, the emergency's own lines, the cable just
     * lost, the battery's last minute, the body's damage, the Angel alarm, a hit, the line over the hotbar. Each is
     * {text, colour, blinks ("1") or not}.
     */
    private static List<String[]> alerts(EvaUnit01Entity eva, float partial, long now)
    {
        List<String[]> lines = new ArrayList<>();
        if (eva != null && !eva.isActivationCinematicActive())
        {
            boolean stopped = EvaShutdownR30.disabled(eva) || !eva.isPoweredOn();
            float hull = eva.getHealth() / Math.max(1, eva.getMaxHealth());
            if (eva.isLaunchSequenceActive())
            {
                String key = switch (eva.getLaunchPhase())
                {
                    case EvaUnit01Entity.LAUNCH_LOCKED -> "hud.projectseele.launch_interlock";
                    case EvaUnit01Entity.LAUNCH_ASCENT -> "hud.projectseele.launch_ascent";
                    default -> "hud.projectseele.launch_surface_clear";
                };
                lines.add(new String[]{I18n.get(key), Integer.toString(RED), "0"});
            }
            if (PilotBerserkViewR64.active(eva))
            {
                String key = PilotBerserkViewR64.message(eva, partial);
                if (key != null) lines.add(new String[]{I18n.get(key), Integer.toString(RED), "1"});
            }
            else if (stopped)
                lines.add(new String[]{I18n.get(EvaShutdownR30.wreck(eva) ? "hud.projectseele.cockpit.await_recovery" : "hud.projectseele.cockpit.controls_offline"), Integer.toString(RED), "0"});
            if (now - cableChangedAt < 5000)
                lines.add(new String[]{I18n.get(eva.umbilicalStateR66() == UmbilicalRulesR66.CUT ? "hud.projectseele.cockpit.cut" : "hud.projectseele.cockpit.purged"), Integer.toString(RED), "1"});
            if (!stopped && !eva.isExperimentalUnit() && !eva.isUmbilicalConnected() && !PilotBerserkViewR64.active(eva) && powerLeft(eva, partial) <= 60)
                lines.add(new String[]{I18n.get("hud.projectseele.display.low_power"), Integer.toString(RED), "1"});
            if (hull <= .34F && !stopped) lines.add(new String[]{I18n.get("hud.projectseele.cockpit.damage"), Integer.toString(RED), "0"});
        }
        if (ClientAlarmState.isActive()) lines.add(new String[]{I18n.get("hud.projectseele.display.alarm"), Integer.toString(RED), "1"});
        if (eva != null && ClientForgeEvents.damageFlash(partial) > .05F) lines.add(new String[]{I18n.get("hud.projectseele.display.hit"), Integer.toString(AMBER), "0"});
        if (now < noticeUntil && !notice.isBlank()) lines.add(new String[]{notice, Integer.toString(PALE), "0"});
        return lines.size() > 2 ? new ArrayList<>(lines.subList(0, 2)) : lines;
    }

    private static void alertsWindow(Canvas c, List<String[]> alerts)
    {
        int w = WIDE[ALERTS], h = HIGH[ALERTS];
        if (alerts.isEmpty())
        {
            chrome(c, w, h, 0xFF5E8A66);
            centred(c, I18n.get("hud.projectseele.cockpit.alerts_idle"), w, 11, 0xFF7FA486);
            return;
        }
        int edge = Integer.parseInt(alerts.get(0)[1]);
        chrome(c, w, h, edge);
        if (alerts.size() == 1) centred(c, alerts.get(0)[0], w, 11, Integer.parseInt(alerts.get(0)[1]));
        else
        {
            centred(c, alerts.get(0)[0], w, 5, Integer.parseInt(alerts.get(0)[1]));
            centred(c, alerts.get(1)[0], w, 17, Integer.parseInt(alerts.get(1)[1]));
        }
    }

    /**
     * The map's window: the place's name (an area map's own, or just "map"), north, the dark the picture lies on
     * (PlugMapR66's, drawn over this window every frame), the Unit's coordinates under it.
     */
    private static void map(Canvas c, EvaUnit01Entity eva)
    {
        int w = WIDE[MAP], h = HIGH[MAP], under = PlugMapR66.TOP + PlugMapR66.SIDE;
        chrome(c, w, h, CYAN);
        String label = PlugMapR66.label();
        line(c, label.isEmpty() ? I18n.get("hud.projectseele.cockpit.map") : label, 5, 2, w - 22, AMBER);
        right(c, "N", w - 4, 2, MUTED);
        c.fill(PlugMapR66.LEFT, PlugMapR66.TOP, PlugMapR66.LEFT + PlugMapR66.SIDE, under, 0xFF05090B);
        centred(c, String.format(Locale.ROOT, "%d %d %d", eva.getBlockX(), eva.getBlockY(), eva.getBlockZ()), w, under + 2, PLAIN);
    }

    /** The eject question, as PlugEjectConfirmR64 put it on the screen: the same words, on the wall. */
    private static void eject(Canvas c)
    {
        int w = WIDE[EJECT];
        String title = I18n.get("hud.projectseele.eject.title");
        String[] cost = I18n.get("hud.projectseele.eject.cost").split("\n");
        String confirm = I18n.get("hud.projectseele.eject.confirm", Keybinds.EXIT_EVA.getTranslatedKeyMessage().getString());
        String cancel = I18n.get("hud.projectseele.eject.cancel", Keybinds.EJECT_CANCEL.getTranslatedKeyMessage().getString());
        int h = Math.min(HIGH[EJECT], 50 + 10 * Math.min(cost.length, 3));
        c.ground(h);
        c.fill(0, 0, w, h, 0xF00C1416);
        c.fill(0, 0, 1, h, RED);
        c.fill(w - 1, 0, w, h, RED);
        // Hazard bands above and below: runs of five red, five dark, slanting.
        for (int band = 0; band < 2; band++)
        {
            int top = band == 0 ? 0 : h - 5;
            for (int row = 0; row < 5; row++)
                for (int x = -row; x < w; x += 10) c.fill(Math.max(1, x + row), top + row, Math.min(w - 1, x + row + 5), top + row + 1, 0xD8F16B51);
        }
        boolean lit = (net.minecraft.Util.getMillis() / 250 & 1) == 0;
        centred(c, title, w, 8, lit ? 0xFFFF8A70 : RED);
        int y = 19;
        for (int i = 0; i < Math.min(cost.length, 3); i++) { centred(c, cost[i], w, y, MUTED); y += 10; }
        centred(c, confirm, w, y + 1, WHITE);
        centred(c, cancel, w, y + 11, AMBER);
        int run = Math.round((w - 20) * PlugEjectConfirmR64.remaining() / 2);
        c.fill(w / 2 - run, h - 7, w / 2 + run, h - 6, RED);
    }

    /** The cabin sequence: the step, a thin bar with the steps marked, the share done; sealed, or let go. */
    private static void sequence(Canvas c, EntryPlugCarrierEntity plug, float progress, boolean sealed, boolean released, float fade)
    {
        int w = WIDE[SEQUENCE];
        if (sealed)
        {
            chrome(c, w, 28, ORANGE);
            centred(c, I18n.get("hud.projectseele.plug_sealed"), w, 5, ORANGE);
            centred(c, I18n.get("hud.projectseele.await_prepare"), w, 16, GREY);
            return;
        }
        if (released)
        {
            chrome(c, w, 18, ORANGE);
            centred(c, I18n.get("hud.projectseele.plug_released"), w, 5, ORANGE);
            return;
        }
        int alpha = Mth.clamp(Math.round(255 * fade / 32F) * 32, 8, 255);
        chrome(c, w, HIGH[SEQUENCE], alpha << 24 | ORANGE & 0xFFFFFF);
        centred(c, I18n.get(PilotSequenceDisplayR64.stepKey(plug, progress)), w, 5, alpha << 24 | ORANGE & 0xFFFFFF);
        int bar = w - 30, x = 15, y = 17;
        c.fill(x, y, x + bar, y + 2, 0x6E202020);
        c.fill(x, y, x + Math.round(bar * Math.max(0, progress)), y + 2, alpha << 24 | ORANGE & 0xFFFFFF);
        for (float mark : new float[]{PilotCockpitR64.STEP_LCL, PilotCockpitR64.STEP_NERVE, PilotCockpitR64.STEP_SYNC})
            c.fill(x + Math.round(bar * mark), y - 1, x + Math.round(bar * mark) + 1, y + 3, alpha << 24 | PALE & 0xFFFFFF);
        centred(c, String.format(Locale.ROOT, "%03d%%", Math.round(Math.max(0, progress) * 100)), w, 24, alpha << 24 | PALE & 0xFFFFFF);
    }

    // ----- drawing in the cockpit's pass -----

    /** The frame's beams, plates and struts: opaque, with depth, before the yokes. */
    static void drawSolid(Matrix4f plug, Matrix4f projection)
    {
        // (Behind the cannon's sight nothing of the cabin is left in its window: the housing shuts the cabin out, and
        // a console's casing an arm's length from the eye stood across a quarter of the sight's picture.)
        if (!frameShown || useVisor || GameRenderer.getPositionColorShader() == null) return;
        built();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        frameSolid.bind();
        frameSolid.drawWithShader(plug, projection, GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
    }

    /**
     * What lies on the panes, after the yokes: the boot's covers and its own drawing (while it plays), the display's
     * light along the panes' edges, the rim's band.
     */
    static void drawFar(Matrix4f plug, Matrix4f projection, float partial)
    {
        if (!frameShown || useVisor || GameRenderer.getPositionColorShader() == null) return;
        built();
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        if (PlugDisplayBootR66.driven())
        {
            if (paneFills == null)
            {
                paneFills = new float[PlugFrameMeshR66.PANES.length][];
                for (int i = 0; i < paneFills.length; i++) paneFills[i] = PlugFrameMeshR66.paneFill(i, .05F);
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            buffer.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
            Vector3f at = new Vector3f();
            int count = 0;
            for (int pane = 0; pane < paneFills.length; pane++)
            {
                float cover = 1 - PlugDisplayBootR66.reveal(pane);
                if (cover <= .001F) continue;
                float[] fill = paneFills[pane];
                for (int i = 0; i < fill.length; i += 3)
                {
                    plug.transformPosition(at.set(fill[i], fill[i + 1], fill[i + 2]));
                    buffer.vertex(at.x, at.y, at.z).color(0, 0, 0, cover).endVertex();
                    count++;
                }
            }
            // An empty buffer is let go by the uploader without drawing.
            BufferUploader.drawWithShader(buffer.end());
            var painter = PlugDisplayBootR66.currentPainter();
            if (painter != null)
            {
                painter.paint(new Matrix4f(plug), new Matrix4f(projection), partial);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                RenderSystem.depthMask(false);
            }
        }
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        frameGlow.bind();
        frameGlow.drawWithShader(plug, projection, GameRenderer.getPositionColorShader());
        RenderSystem.defaultBlendFunc();
        // (The band of colours along the lower rim is not drawn at all, not even in the boot: the owner, 2026-11-30,
        // "你发我的这个图怎么又有彩虹了". The boot may still drive rim(); it shows nothing.)
        float rim = 0;
        if (rim > .01F)
        {
            RenderSystem.setShaderColor(1, 1, 1, rim);
            frameBand.bind();
            frameBand.drawWithShader(plug, projection, GameRenderer.getPositionColorShader());
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
    }

    /** The frame's vertices, uploaded once. */
    private static void built()
    {
        if (frameSolid != null) return;
        FRAME.build();
        frameSolid = upload(FRAME.solid, FRAME.solidCount);
        frameGlow = upload(FRAME.clear, FRAME.clearCount);
        frameBand = upload(FRAME.band, FRAME.bandCount);
    }

    private static VertexBuffer upload(float[] v, int count)
    {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int at = 0; at < count; at += 7) buffer.vertex(v[at], v[at + 1], v[at + 2]).color(v[at + 3], v[at + 4], v[at + 5], v[at + 6]).endVertex();
        VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
        vbo.bind();
        vbo.upload(buffer.end());
        VertexBuffer.unbind();
        return vbo;
    }

    /** The windows, their glow, and what runs on them every frame; after the panes' light, before the LCL. */
    static void drawWindows(Matrix4f plug)
    {
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        RenderSystem.enableBlend();
        RenderSystem.depthMask(true);
        long now = Util.getMillis();
        // The LCL's warmth over the display's own light; a hit reddens it for a moment.
        float r = 1, g = .95F - .25F * damage, b = .88F - .30F * damage;
        for (int pass = 0; pass < 2; pass++)
            for (int id = 0; id < COUNT; id++)
            {
                boolean onVisor = pass == 1;
                Place place = place(id, onVisor);
                float alpha = alpha(id, onVisor, now);
                if (place == null || alpha <= .01F || TARGETS[id] == null) continue;
                // The eject question is never hidden behind the sight's housing or the hands.
                if (id == EJECT) RenderSystem.disableDepthTest();
                RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                RenderSystem.setShaderTexture(0, TARGETS[id].getColorTextureId());
                buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                int columns = 1, rows = 1;
                Vector3f p = new Vector3f();
                for (int i = 0; i < columns; i++)
                    for (int k = 0; k < rows; k++)
                    {
                        float s0 = (float) i / columns, s1 = (float) (i + 1) / columns, t0 = (float) k / rows, t1 = (float) (k + 1) / rows;
                        float[][] corners = {{s0, t0}, {s0, t1}, {s1, t1}, {s1, t0}};
                        for (float[] st : corners)
                        {
                            point(place, plug, st[0], st[1], 0, p);
                            buffer.vertex(p.x, p.y, p.z).uv(st[0], 1 - st[1]).color(r * alpha, g * alpha, b * alpha, alpha).endVertex();
                        }
                    }
                BufferUploader.drawWithShader(buffer.end());
                if (id == EJECT) RenderSystem.enableDepthTest();
            }
        // The map's picture, on its window.
        float map = alpha(MAP, false, now);
        boolean mapShown = map > .01F && wall != null && TARGETS[MAP] != null && PlugMapR66.ready();
        if (mapShown)
        {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            PlugMapR66.bind();
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            float x0 = PlugMapR66.left(), y0 = PlugMapR66.top(), x1 = x0 + PlugMapR66.wide(), y1 = y0 + PlugMapR66.high();
            float[][] corners = {{x0, y0, PlugMapR66.u0(), PlugMapR66.v0()}, {x0, y1, PlugMapR66.u0(), PlugMapR66.v1()},
                    {x1, y1, PlugMapR66.u1(), PlugMapR66.v1()}, {x1, y0, PlugMapR66.u1(), PlugMapR66.v0()}};
            Vector3f p = new Vector3f();
            for (float[] corner : corners)
            {
                point(wall[MAP], plug, corner[0] / WIDE[MAP], corner[1] / HIGH[MAP], .002F, p);
                buffer.vertex(p.x, p.y, p.z).uv(corner[2], corner[3]).color(r * map, g * map, b * map, map).endVertex();
            }
            BufferUploader.drawWithShader(buffer.end());
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        // The glow round each window's edge: its accent, adding light, fading outwards.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int glows = 0;
        for (int pass = 0; pass < 2; pass++)
            for (int id = 0; id < COUNT; id++)
            {
                Place place = place(id, pass == 1);
                float alpha = alpha(id, pass == 1, now);
                if (place == null || alpha <= .01F || TARGETS[id] == null || id == EJECT) continue;
                glow(buffer, place, plug, id, ACCENT[id], alpha * .22F);
                glows++;
            }
        BufferUploader.drawWithShader(buffer.end());

        // What runs every frame: the countdown's figures, the synchronisation's waves, a voice's level.
        RenderSystem.defaultBlendFunc();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int shapes = 0;
        for (int pass = 0; pass < 2; pass++)
        {
            boolean onVisor = pass == 1;
            float power = alpha(POWER, onVisor, now);
            Place powerPlace = place(POWER, onVisor);
            if (liveFigures && powerPlace != null && power > .01F)
            {
                figures(buffer, powerPlace, plug, liveMinutes, liveSeconds, liveHundredths, liveColour, power);
                shapes++;
            }
            float voice = alpha(COMMS, onVisor, now);
            Place commsPlace = place(COMMS, onVisor);
            if (voiceBorn >= 0 && commsPlace != null && voice > .01F)
            {
                boolean speaking = now - voiceBorn < 3500;
                for (int i = 0; i < 7; i++)
                {
                    int level = speaking ? 2 + Math.round(3 * Math.abs(Mth.sin((now - voiceBorn) * .012F + i * 1.7F))) : 1;
                    rect(buffer, commsPlace, plug, WIDE[COMMS] - 8 - i * 3, 10 - level, WIDE[COMMS] - 6 - i * 3, 10, AMBER, voice);
                }
                shapes++;
            }
        }
        float unit = alpha(UNIT, false, now);
        if (unit > .01F && eva != null && wall != null)
        {
            harmonics(buffer, wall[UNIT], plug, 5, 15, WIDE[UNIT] - 10, 9, liveSynchro, eva.tickCount + partialTick, unit);
            shapes++;
        }
        if (mapShown) mapMarks(buffer, plug, map, now);
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.depthMask(true);
    }

    /** Where a window is drawn: on the wall, or on the sight's housing (only the power, the comms and the warnings go there). */
    private static Place place(int id, boolean onVisor)
    {
        if (wall == null) return null;
        if (!onVisor) return wall[id];
        return id == POWER || id == COMMS || id == ALERTS ? visor[id] : null;
    }

    /** How much of a window shows where it is drawn. */
    private static float alpha(int id, boolean onVisor, long now)
    {
        float alpha = SHOWN[id];
        if (id == EJECT || id == SEQUENCE) return onVisor ? 0 : alpha;
        if (onVisor) alpha *= visorAlpha;
        else alpha *= wallAlpha * GUARD[id];
        if (id == ALERTS) alpha *= blink;
        // The display's own faint flicker.
        return alpha * (.97F + .03F * Mth.sin(now * .011F + id * 1.3F));
    }

    /**
     * A point of a window: s across (0 its left, 1 its right), t down (0 its top, 1 its bottom), so far out of its
     * screen towards the pilot. On a console it is turned with the plug; on the housing it is in the view's space.
     */
    private static void point(Place place, Matrix4f plug, float s, float t, float nearer, Vector3f out)
    {
        if (place.flat())
        {
            float d = PlugDisplayLayoutR66.VISOR_DISTANCE - nearer;
            out.set(Mth.lerp(s, place.left(), place.right()) * d, Mth.lerp(t, place.top(), place.bottom()) * d, -d);
            return;
        }
        PlugConsolesR66.point(place.id(), s, t, nearer, out).add(jitterYaw * .012F, jitterElevation * .012F, 0);
        plug.transformPosition(out);
    }

    /** A rectangle on a window, in the window's interface units. */
    private static void rect(BufferBuilder buffer, Place place, Matrix4f plug, float x0, float y0, float x1, float y1, int argb, float alpha, int id)
    {
        float w = WIDE[id], h = HIGH[id];
        float a = (argb >>> 24) / 255F * alpha, r = (argb >> 16 & 255) / 255F, g = (argb >> 8 & 255) / 255F, b = (argb & 255) / 255F;
        Vector3f p = new Vector3f();
        float[][] corners = {{x0, y0}, {x0, y1}, {x1, y1}, {x1, y0}};
        for (float[] xy : corners)
        {
            point(place, plug, xy[0] / w, xy[1] / h, .004F, p);
            buffer.vertex(p.x, p.y, p.z).color(r, g, b, a).endVertex();
        }
    }

    private static void rect(BufferBuilder buffer, Place place, Matrix4f plug, float x0, float y0, float x1, float y1, int argb, float alpha)
    {
        rect(buffer, place, plug, x0, y0, x1, y1, argb, alpha, place.id());
    }

    private static void glow(BufferBuilder buffer, Place place, Matrix4f plug, int id, int argb, float alpha)
    {
        float r = (argb >> 16 & 255) / 255F, g = (argb >> 8 & 255) / 255F, b = (argb & 255) / 255F;
        // The edge, and a ring a little outside it, in the window's own units.
        float out = 5, w = WIDE[id], h = Math.max(1, Math.min(HIGH[id], GROUNDED[id] > 0 ? GROUNDED[id] : HIGH[id]));
        float[][] inner = {{0, 0}, {w, 0}, {w, h}, {0, h}}, outer = {{-out, -out}, {w + out, -out}, {w + out, h + out}, {-out, h + out}};
        Vector3f p = new Vector3f();
        for (int i = 0; i < 4; i++)
        {
            int j = (i + 1) % 4;
            float[][] quad = {inner[i], inner[j], outer[j], outer[i]};
            for (int k = 0; k < 4; k++)
            {
                point(place, plug, quad[k][0] / w, quad[k][1] / HIGH[id], .002F, p);
                buffer.vertex(p.x, p.y, p.z).color(r, g, b, k < 2 ? alpha : 0).endVertex();
            }
        }
    }

    /**
     * Over the map's picture: north's tick, the free socket (green), the other Units (blue), the Angels (red,
     * blinking; one beyond the picture is held at its edge, so that its bearing is still read), and the Unit's own
     * mark, pointing where the pilot looks.
     */
    private static void mapMarks(BufferBuilder buffer, Matrix4f plug, float alpha, long now)
    {
        Place place = wall[MAP];
        float left = PlugMapR66.left(), top = PlugMapR66.top(), right = left + PlugMapR66.wide(), bottom = top + PlugMapR66.high();
        rect(buffer, place, plug, (left + right) / 2 - 1, top, (left + right) / 2 + 1, top + 3, AMBER, alpha);
        for (double[] mark : PlugMapR66.marks())
        {
            float x = PlugMapR66.x(mark[0]), y = PlugMapR66.y(mark[1]);
            boolean beyond = x < left + 2 || x > right - 2 || y < top + 2 || y > bottom - 2;
            int kind = (int) mark[2];
            if (beyond && kind != PlugMapR66.ANGEL) continue;
            x = Mth.clamp(x, left + 2, right - 2);
            y = Mth.clamp(y, top + 2, bottom - 2);
            float half = kind == PlugMapR66.ANGEL ? (beyond ? 1.5F : 2.5F) : 1.8F;
            float lit = kind == PlugMapR66.ANGEL && now / 300 % 2 == 0 ? .55F : 1;
            int colour = kind == PlugMapR66.ANGEL ? RED : kind == PlugMapR66.UNIT ? CYAN : GREEN;
            rect(buffer, place, plug, x - half - .8F, y - half - .8F, x + half + .8F, y + half + .8F, INK, alpha);
            rect(buffer, place, plug, x - half, y - half, x + half, y + half, colour, alpha * lit);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (eva == null || player == null) return;
        float x = PlugMapR66.x(Mth.lerp(partialTick, eva.xo, eva.getX())), y = PlugMapR66.y(Mth.lerp(partialTick, eva.zo, eva.getZ()));
        if (x < left || x > right || y < top || y > bottom) return;
        float yaw = (float) Math.toRadians(player.getViewYRot(partialTick)), ax = -Mth.sin(yaw), ay = Mth.cos(yaw);
        for (int layer = 0; layer < 2; layer++)
        {
            float k = layer == 0 ? 1.45F : 1;
            float[][] head = {{x + ax * 5.5F * k, y + ay * 5.5F * k}, {x - ax * 3.5F * k - ay * 3.6F * k, y - ay * 3.5F * k + ax * 3.6F * k},
                    {x - ax * 1.4F * k, y - ay * 1.4F * k}, {x - ax * 3.5F * k + ay * 3.6F * k, y - ay * 3.5F * k - ax * 3.6F * k}};
            int argb = layer == 0 ? INK : WHITE;
            float a = (argb >>> 24) / 255F * alpha, cr = (argb >> 16 & 255) / 255F, cg = (argb >> 8 & 255) / 255F, cb = (argb & 255) / 255F;
            Vector3f p = new Vector3f();
            for (float[] xy : head)
            {
                point(place, plug, xy[0] / WIDE[MAP], xy[1] / HIGH[MAP], layer == 0 ? .004F : .005F, p);
                buffer.vertex(p.x, p.y, p.z).color(cr, cg, cb, a).endVertex();
            }
        }
    }

    private static final int[] SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    /** minutes : seconds : hundredths in seven-segment figures at the power window's (6, 15); negative values draw dashes. */
    private static void figures(BufferBuilder buffer, Place place, Matrix4f plug, int minutes, int seconds, int hundredths, int colour, float alpha)
    {
        float x = 6, y = 15;
        x = figure(buffer, place, plug, x, y, minutes < 0 ? -1 : minutes % 10, colour, alpha);
        x = colon(buffer, place, plug, x, y, colour, alpha);
        x = figure(buffer, place, plug, x, y, seconds < 0 ? -1 : seconds / 10, colour, alpha);
        x = figure(buffer, place, plug, x, y, seconds < 0 ? -1 : seconds % 10, colour, alpha);
        x = colon(buffer, place, plug, x, y, colour, alpha);
        x = figure(buffer, place, plug, x, y, hundredths < 0 ? -1 : hundredths / 10, colour, alpha);
        figure(buffer, place, plug, x, y, hundredths < 0 ? -1 : hundredths % 10, colour, alpha);
    }

    private static float figure(BufferBuilder buffer, Place place, Matrix4f plug, float x, float y, int digit, int colour, float alpha)
    {
        int lit = digit < 0 ? 0x40 : SEGMENTS[digit], ghost = colour & 0x00FFFFFF | 0x20000000;
        int w = 8, h = 13, t = 2, half = h / 2;
        int[][] bars = {{t, 0, w - t, t}, {w - t, t - 1, w, half}, {w - t, half + 1, w, h - t + 1}, {t, h - t, w - t, h},
                {0, half + 1, t, h - t + 1}, {0, t - 1, t, half}, {t, half - 1, w - t, half + 1}};
        for (int i = 0; i < 7; i++)
            rect(buffer, place, plug, x + bars[i][0], y + bars[i][1], x + bars[i][2], y + bars[i][3], (lit >> i & 1) != 0 ? colour : ghost, alpha);
        return x + w + 3;
    }

    private static float colon(BufferBuilder buffer, Place place, Matrix4f plug, float x, float y, int colour, float alpha)
    {
        rect(buffer, place, plug, x, y + 3, x + 2, y + 5, colour, alpha);
        rect(buffer, place, plug, x, y + 8, x + 2, y + 10, colour, alpha);
        return x + 5;
    }

    /** Two waves that fall into step as the synchronisation rises. */
    private static void harmonics(BufferBuilder buffer, Place place, Matrix4f plug, int x, int y, int width, int height, float synchro, float time, float alpha)
    {
        rect(buffer, place, plug, x, y + height / 2F, x + width, y + height / 2F + .6F, 0x40BCC8C4, alpha);
        float apart = (1 - Mth.clamp(synchro / 100F, 0, 1)) * Mth.PI, amplitude = (height - 1) * .5F;
        for (int i = 0; i < width; i += 2)
        {
            float at = i * .32F - time * .22F;
            float a = y + amplitude - Mth.sin(at) * amplitude, b = y + amplitude - Mth.sin(at + apart) * amplitude;
            rect(buffer, place, plug, x + i, b, x + i + 2, b + 1, 0xB0A6C49A, alpha);
            rect(buffer, place, plug, x + i, a, x + i + 2, a + 1, 0xFFE8A058, alpha);
        }
    }

    /**
     * The aim: a small open cross at the picture's middle, in the view's own space, never hidden by anything in the
     * plug. Four ticks, each half a degree long, a third of a degree from the middle.
     */
    static void drawAim(int pixelsHigh)
    {
        if (!aimShown || aimAlpha <= .01F) return;
        float pixel = 2 * (float) Math.tan(Math.toRadians(PilotCockpitR64.FOV / 2)) / Math.max(1, pixelsHigh);
        float gap = .0058F, reach = .0145F, half = Math.max(.0006F, pixel * .75F), alpha = aimAlpha * .80F;
        float r = (AMBER >> 16 & 255) / 255F, g = (AMBER >> 8 & 255) / 255F, b = (AMBER & 255) / 255F;
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder buffer = Tesselator.getInstance().getBuilder();
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[][] ticks = {{gap, -half, reach, half}, {-reach, -half, -gap, half}, {-half, gap, half, reach}, {-half, -reach, half, -gap}};
        for (float[] tick : ticks)
        {
            buffer.vertex(tick[0], tick[1], -1).color(r, g, b, alpha).endVertex();
            buffer.vertex(tick[0], tick[3], -1).color(r, g, b, alpha).endVertex();
            buffer.vertex(tick[2], tick[3], -1).color(r, g, b, alpha).endVertex();
            buffer.vertex(tick[2], tick[1], -1).color(r, g, b, alpha).endVertex();
        }
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.enableDepthTest();
    }

    /** The boot's wall colour and flash, on the screen: the colour under the cockpit's pass, the flash over everything. */
    static void wallColour(GuiGraphics g, int width, int height)
    {
        int colour = PlugDisplayBootR66.wallColour();
        if ((colour >>> 24) > 0) g.fill(0, 0, width, height, colour);
    }

    static void flash(GuiGraphics g, int width, int height)
    {
        float flash = PlugDisplayBootR66.flashAmount();
        if (flash > .004F) g.fill(0, 0, width, height, Math.round(flash * 255) << 24 | 0xFFF8EC);
    }
}
