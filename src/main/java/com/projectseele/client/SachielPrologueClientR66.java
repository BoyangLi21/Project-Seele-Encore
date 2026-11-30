package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.fx.BattleFinaleClientR29;
import com.projectseele.client.fx.ClientFxManager;
import com.projectseele.client.screen.StaffConversationScreen;
import com.projectseele.entity.FirstBattleClip;
import com.projectseele.network.ClientboundAtFieldRipplePacket;
import com.projectseele.network.ClientboundBattleFinalePacket;
import com.projectseele.network.ClientboundSachielPrologueR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundSachielPrologueSkipR66;
import com.projectseele.registry.ModSounds;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * R66 Sachiel UN prologue, client side: the directed camera and letterbox for mission participants near the path,
 * and for everyone near it the missiles, field flashes, the downed gunship and the N² blast, all from the shared
 * timeline (server particles cannot reach a commander deep below the city). Enter asks the server to skip.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class SachielPrologueClientR66
{
    private record Missile(Vec3 from, Vec3 to, int launched) {}

    private static boolean active, camera;
    private static long origin;
    private static int actorId = -1, processed = -1;
    private static Vec3 end = Vec3.ZERO, dir = new Vec3(0, 0, 1), blastActor, lastActor;
    private static CameraType savedCamera;
    private static ClientLevel world;
    private static final List<Missile> MISSILES = new ArrayList<>();
    private static final Random RANDOM = new Random();

    private SachielPrologueClientR66() {}

    public static void accept(ClientboundSachielPrologueR66 packet)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!packet.active()) { stop(); return; }
        if (!active || world != mc.level) { MISSILES.clear(); blastActor = null; lastActor = null; }
        world = mc.level;
        active = true;
        origin = mc.level.getGameTime() - packet.elapsed();
        processed = packet.elapsed() - 1;
        actorId = packet.actor();
        end = new Vec3(packet.endX(), packet.endY(), packet.endZ());
        dir = new Vec3(packet.dirX(), 0, packet.dirZ());
        if (packet.camera() && !camera)
        {
            camera = true;
            savedCamera = mc.options.getCameraType();
            if (mc.screen instanceof StaffConversationScreen) mc.setScreen(null);
        }
    }

    private static void stop()
    {
        var mc = Minecraft.getInstance();
        if (camera && savedCamera != null) mc.options.setCameraType(savedCamera);
        active = camera = false;
        savedCamera = null;
        actorId = -1;
        MISSILES.clear();
    }

    /** The directed view is on: the camera, letterbox and Enter belong to the prologue. */
    public static boolean directed()
    {
        return active && camera;
    }

    private static double elapsed(float partial)
    {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime() - origin + partial;
    }

    private static Vec3 actor(float partial)
    {
        var mc = Minecraft.getInstance();
        Entity e = mc.level == null || actorId < 0 ? null : mc.level.getEntity(actorId);
        if (e != null && e.isAlive()) return e.getPosition(partial);
        Vec3 point = pathPoint(end, dir, elapsed(partial));
        return new Vec3(point.x, lastActor != null ? lastActor.y : end.y, point.z);
    }

    private static double ground(Vec3 at, double fallback)
    {
        var level = Minecraft.getInstance().level;
        var pos = BlockPos.containing(at);
        return level != null && level.hasChunkAt(pos) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) : fallback;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || !active) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != world) { stop(); return; }
        int now = (int) (mc.level.getGameTime() - origin);
        // A lost stop packet must not leave the camera parked on the hills.
        if (now > DURATION + 40) { stop(); return; }
        if (camera) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        Vec3 a = actor(1);
        lastActor = a;
        for (int t = Math.max(processed + 1, now - 40); t <= now; t++) events(mc, t, a);
        processed = now;
        for (var it = MISSILES.iterator(); it.hasNext(); )
        {
            var missile = it.next();
            double k = (now - missile.launched()) / (double) MISSILE_FLIGHT;
            if (k >= 1) { impact(mc, missile); it.remove(); continue; }
            Vec3 p = missile.from().lerp(missile.to(), k);
            particle(mc, ParticleTypes.LARGE_SMOKE, p, 0);
            particle(mc, ParticleTypes.FLAME, p, 0);
        }
    }

    private static void events(Minecraft mc, int t, Vec3 a)
    {
        double groundY = ground(a, a.y);
        for (int i = 0; i < CRAFTS; i++)
        {
            if (!fires(i, t)) continue;
            Vec3 from = craftPosition(i, t, a, dir, groundY);
            if (from == null) continue;
            MISSILES.add(new Missile(from, fieldImpact(a, from), t));
            sound(mc, from, SoundEvents.FIREWORK_ROCKET_LAUNCH, 6, .7F);
        }
        if (t == BEAM)
        {
            Vec3 from = a.add(0, 50, 0).add(dir.scale(8));
            Vec3 to = craftStation(DOWNED, BEAM, a, dir);
            for (int s = 0; s <= 60; s++) particle(mc, ParticleTypes.END_ROD, from.lerp(to, s / 60D), 0);
            particle(mc, ParticleTypes.FLASH, to, 0);
            particle(mc, ParticleTypes.EXPLOSION_EMITTER, to, 0);
            sound(mc, a.add(0, 40, 0), ModSounds.BEAM_FIRE.get(), 8, 1.4F);
            sound(mc, to, SoundEvents.GENERIC_EXPLODE, 10, .8F);
        }
        if (t > BEAM && t < CRASH)
        {
            Vec3 falling = craftPosition(DOWNED, t, a, dir, ground(craftStation(DOWNED, BEAM, a, dir), groundY));
            if (falling != null) { particle(mc, ParticleTypes.LARGE_SMOKE, falling, .4); particle(mc, ParticleTypes.FLAME, falling, .4); }
        }
        if (t == CRASH)
        {
            Vec3 hit = craftStation(DOWNED, BEAM, a, dir).add(dir.scale(25));
            Vec3 down = new Vec3(hit.x, ground(hit, groundY) + 1, hit.z);
            particle(mc, ParticleTypes.EXPLOSION_EMITTER, down, 0);
            for (int s = 0; s < 12; s++) particle(mc, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, down, 4);
            sound(mc, down, SoundEvents.GENERIC_EXPLODE, 12, .6F);
        }
        if (t == N2_BLAST)
        {
            blastActor = a;
            BattleFinaleClientR29.accept(new ClientboundBattleFinalePacket(a.x, groundY, a.z));
            if (camera) CameraKickR58.kick(-2.4F, 1.2F, .1F, 14F);
        }
        if (t > N2_BLAST + 10 && t < SMOKE_UNTIL && t % 2 == 0)
            particle(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE, a.add(RANDOM.nextGaussian() * 6, 10 + RANDOM.nextDouble() * 45, RANDOM.nextGaussian() * 6), .5);
        if (t >= REGEN_FROM && t < REGEN_UNTIL && t % 3 == 0)
            particle(mc, ParticleTypes.ELECTRIC_SPARK, a.add(RANDOM.nextGaussian() * 5, 25 + RANDOM.nextDouble() * 20, RANDOM.nextGaussian() * 5), 0);
    }

    private static void impact(Minecraft mc, Missile missile)
    {
        Vec3 normal = missile.from().subtract(missile.to()).normalize();
        ClientFxManager.addAtFieldRipple(new ClientboundAtFieldRipplePacket(missile.to().x, missile.to().y, missile.to().z,
                (float) normal.x, (float) normal.y, (float) normal.z, 24));
        particle(mc, ParticleTypes.EXPLOSION, missile.to(), .5);
        sound(mc, missile.to(), SoundEvents.GENERIC_EXPLODE, 5, 1.3F);
        // R66: the UN's missiles are ordinary shots: the barrier shows, the field is not heard (AtFieldCueRulesR66).
    }

    private static void particle(Minecraft mc, ParticleOptions type, Vec3 at, double spread)
    {
        if (mc.level == null) return;
        mc.level.addAlwaysVisibleParticle(type, true, at.x + RANDOM.nextGaussian() * spread, at.y + RANDOM.nextGaussian() * spread,
                at.z + RANDOM.nextGaussian() * spread, 0, spread > 0 ? .05 : 0, 0);
    }

    private static void sound(Minecraft mc, Vec3 at, SoundEvent sound, float volume, float pitch)
    {
        if (mc.level != null) mc.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch, false);
    }

    /** CameraMixin asks this when no other directed scene owns the camera. */
    public static FirstBattleClip.CameraPose camera(Camera ignored, float partial)
    {
        if (!directed()) return null;
        double t = elapsed(partial);
        Vec3 a = actor(partial);
        var shot = shot(t, a, blastActor == null ? a : blastActor, dir);
        return new FirstBattleClip.CameraPose(clear(shot.target(), shot.position()), shot.target(), 70);
    }

    /** Keep the camera out of hills and buildings between it and what it looks at. */
    private static Vec3 clear(Vec3 target, Vec3 desired)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return desired;
        var hit = mc.level.clip(new ClipContext(target, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return desired;
        Vec3 raised = desired.add(0, 40, 0);
        if (mc.level.clip(new ClipContext(target, raised, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS)
            return raised;
        return hit.getLocation().subtract(desired.subtract(target).normalize().scale(2));
    }

    public static final IGuiOverlay OVERLAY = (gui, g, partial, width, height) ->
    {
        if (!directed()) return;
        double t = elapsed(partial);
        float k = letterbox(t);
        int bars = Math.round(height * .1F * k), alpha = Math.round(k * 235);
        g.fill(0, 0, width, bars, alpha << 24);
        g.fill(0, height - bars, width, height, alpha << 24);
        if (bars <= 14) return;
        var font = gui.getFont();
        String skip = I18n.get("hud.projectseele.prologue.skip");
        g.drawString(font, I18n.get("hud.projectseele.prologue.title"), 14, Math.max(4, bars - 15), 0xFFFF8250, false);
        g.drawString(font, skip, width - 14 - font.width(skip), Math.max(4, bars - 15), 0xFFB5BABE, false);
        var line = lineAt((int) t);
        if (line == null || t - line.tick() > 170) return;
        String text = I18n.get("hud.projectseele.prologue.subtitle", I18n.get(line.speaker()), I18n.get(line.key()));
        var rows = font.split(net.minecraft.network.chat.Component.literal(text), width - 60);
        int y = height - bars + Math.max(4, (bars - rows.size() * 10) / 2);
        for (var row : rows) { g.drawString(font, row, (width - font.width(row)) / 2, y, 0xFFFFFFFF, false); y += 10; }
    };

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void directedHud(RenderGuiOverlayEvent.Pre event)
    {
        // The letterbox carries the lines; the usual readouts return when the prologue ends.
        if (!directed() || Minecraft.getInstance().screen != null) return;
        String id = event.getOverlay().id().toString();
        if (!java.util.Set.of("projectseele:sachiel_prologue_r66", "projectseele:nuclear_flash", "minecraft:subtitles").contains(id)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event)
    {
        if (event.getKey() == GLFW.GLFW_KEY_ENTER && event.getAction() == GLFW.GLFW_PRESS && Minecraft.getInstance().screen == null && directed())
            SeeleNetwork.CHANNEL.sendToServer(new ServerboundSachielPrologueSkipR66());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event)
    {
        stop();
    }
}
