package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.client.fx.ClientFxManager;
import com.projectseele.client.fx.SachielPrologueFxR66;
import com.projectseele.client.screen.StaffConversationScreen;
import com.projectseele.entity.FirstBattleClip;
import com.projectseele.entity.SachielGameplayMotionR32;
import com.projectseele.network.ClientboundAtFieldRipplePacket;
import com.projectseele.network.ClientboundCrossExplosionPacket;
import com.projectseele.network.ClientboundSachielPrologueR66;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundSachielPrologueSkipR66;
import com.projectseele.registry.ModSounds;
import com.projectseele.world.SachielPrologueTimelineR66;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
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
import java.util.function.Supplier;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

/**
 * R66 Sachiel UN prologue, client side: the directed camera and letterbox for mission participants wherever they are
 * (the server moves their chunk window onto the stage and sends the actor), and for everyone near the route the whole
 * UN battle from the shared timeline: the client turns its shots, lances, kills and the N² mine into effects and sounds
 * (SachielPrologueFxR66 draws them; server particles and sounds cannot reach a commander deep below the city). Enter
 * asks the server to skip.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class SachielPrologueClientR66
{
    private static boolean active, camera;
    private static long origin;
    private static int actorId = -1, processed = -1, steps = -1;
    private static Route route;
    private static Vec3 blast, lastActor;
    private static CameraType savedCamera;
    private static ClientLevel world;
    private static final Random RANDOM = new Random();
    /** Sounds waiting for the distance between their source and the camera (the N² roar, far explosions). */
    private record Delayed(int tick, Vec3 at, Supplier<SoundEvent> sound, float gain, float pitch) {}
    private static final List<Delayed> DELAYED = new ArrayList<>();

    private SachielPrologueClientR66() {}

    public static void accept(ClientboundSachielPrologueR66 packet)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!packet.active()) { stop(); return; }
        Route next;
        try { next = Route.decode(packet.route()); }
        catch (RuntimeException bad) { ProjectSeele.LOGGER.warn("R66 prologue route rejected", bad); return; }
        if (!active || world != mc.level) { blast = null; lastActor = null; steps = -1; DELAYED.clear(); SachielPrologueFxR66.clear(); }
        world = mc.level;
        active = true;
        route = next;
        origin = mc.level.getGameTime() - packet.elapsed();
        processed = packet.elapsed() - 1;
        actorId = packet.actor();
        if (blast == null && packet.elapsed() > N2_BLAST)
        {
            // Joined after the mine went off: the cloud still stands where the actor stood.
            Vec3 at = SachielPrologueTimelineR66.actor(route, N2_BLAST);
            blast = new Vec3(at.x, ground().y(at.x, at.z, at.y), at.z);
        }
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
        route = null;
        DELAYED.clear();
    }

    /** The directed view is on: the camera, letterbox and Enter belong to the prologue. */
    public static boolean directed()
    {
        return active && camera;
    }

    /** The prologue's scene is being drawn here (with or without the camera). */
    public static boolean running()
    {
        return active && route != null;
    }

    public static Route route()
    {
        return active ? route : null;
    }

    public static double elapsed(float partial)
    {
        var level = Minecraft.getInstance().level;
        return level == null ? 0 : level.getGameTime() - origin + partial;
    }

    /** Where the mine went off (the actor's feet then), once it has. */
    public static Vec3 blast()
    {
        return blast;
    }

    /** The actor's feet: the entity when this client has it, else the timeline on the last known ground. */
    public static Vec3 actorAt(float partial)
    {
        var mc = Minecraft.getInstance();
        Entity e = mc.level == null || actorId < 0 ? null : mc.level.getEntity(actorId);
        if (e != null && e.isAlive()) return e.getPosition(partial);
        if (route == null) return Vec3.ZERO;
        Vec3 point = SachielPrologueTimelineR66.actor(route, elapsed(partial));
        return new Vec3(point.x, ground().y(point.x, point.z, lastActor != null && leg(elapsed(partial)) == 0 ? lastActor.y : point.y), point.z);
    }

    /** The real ground where this client holds the chunk, else the route's own height. */
    public static Ground ground()
    {
        return (x, z, fallback) ->
        {
            var level = Minecraft.getInstance().level;
            var pos = BlockPos.containing(x, 0, z);
            if (level == null || !level.hasChunkAt(pos)) return fallback;
            // A client chunk carries only the MOTION_BLOCKING and WORLD_SURFACE height maps (the others read as the
            // bottom of the world); a chunk still empty reads as the bottom too.
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());
            return y <= level.getMinBuildHeight() ? fallback : y;
        };
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.level != null && !mc.isPaused()) SachielPrologueFxR66.tick(mc.level);
        if (!active) return;
        if (mc.level == null || mc.level != world) { stop(); return; }
        int now = (int) (mc.level.getGameTime() - origin);
        // A lost stop packet must not leave the camera parked on the hills.
        if (now > DURATION + 40) { stop(); return; }
        if (camera) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        Vec3 a = actorAt(1);
        lastActor = a;
        for (int t = Math.max(processed + 1, now - 40); t <= now; t++) events(mc, t, a);
        processed = now;
        if (now % 400 == 210)
        {
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            ProjectSeele.LOGGER.info("R66 Sachiel UN prologue client t={} player={} actor={} entity={} actor chunk={} camera={} camera chunk={} loaded chunks={}", now, mc.player == null ? null : mc.player.position(), a,
                    actorId >= 0 && mc.level.getEntity(actorId) != null, mc.level.hasChunkAt(BlockPos.containing(a)), cam,
                    mc.level.hasChunkAt(BlockPos.containing(cam)), mc.level.getChunkSource().getLoadedChunksCount());
        }
        continuous(mc, now, a);
        footsteps(mc, now, a);
        for (var it = DELAYED.iterator(); it.hasNext(); )
        {
            var d = it.next();
            if (d.tick() > now) continue;
            play(mc, d.at(), d.sound().get(), d.gain(), d.pitch());
            it.remove();
        }
    }

    /** The Angel's tread for a viewer too far away to get the server's footstep sounds. */
    private static void footsteps(Minecraft mc, int now, Vec3 a)
    {
        double total = walked(route, now) + (leg(now) == 1 ? route.length(0) + 100 : 0);
        int n = (int) Math.floor(total / (SachielGameplayMotionR32.stride() * .5));
        boolean far = mc.player != null && mc.player.position().distanceTo(a) > 384;
        if (camera && far && steps >= 0 && n > steps && n - steps < 3)
            play(mc, a, ModSounds.SACHIEL_FOOT.get(), .9F, .96F + .08F * RANDOM.nextFloat());
        steps = n;
    }

    /** Per-tick spawns: smoke trails, burning wrecks and sites, the regeneration, the falling mine's trail. */
    private static void continuous(Minecraft mc, int t, Vec3 a)
    {
        var g = ground();
        for (var shot : shots(route))
        {
            if (shot.launch() > t) break;
            if (shot.tracer() || t >= shot.launch() + shot.flight()) continue;
            double k = (t - shot.launch()) / (double) shot.flight();
            Vec3 p = shotPoint(shotOrigin(route, shot, g), shotTarget(route, shot, g), k, shot);
            SachielPrologueFxR66.trail(p, shot.source() == Source.SITE ? 1.7F : 1.3F, false);
        }
        if (t < CUT)
        {
            var fw = fighterWreck(route);
            int fFall = wreckFall(fw, g);
            double since = t - fw.hitTick();
            if (since >= 0 && since < fFall) SachielPrologueFxR66.trail(wreckAt(fw, since), 3.2F, true);
            else if (since >= fFall && t % 2 == 0 && t < N2_BLAST) SachielPrologueFxR66.trail(wreckLanding(fw, g).add(0, 2, 0), 5, true);
            var gw = gunshipWreck(route);
            int gFall = wreckFall(gw, g);
            double gs = t - gw.hitTick();
            if (gs >= 0 && gs < gFall) SachielPrologueFxR66.trail(wreckAt(gw, gs), 4, true);
            else if (gs >= gFall && t % 2 == 0 && t < N2_BLAST) SachielPrologueFxR66.trail(wreckLanding(gw, g).add(0, 3, 0), 6, true);
            for (int i = 0; i < SITES.size(); i++)
                if (siteShown(i, t) && !siteStanding(i, t) && t % 3 == i % 3)
                    SachielPrologueFxR66.trail(sitePosition(route, i, g).add(0, 3, 0), i == SITE_DOWNED && t < N2_BLAST ? 4.5F : 3.5F, true);
        }
        Vec3 mine = n2Mine(route, t);
        if (mine != null) SachielPrologueFxR66.trail(mine.add(0, 4, 0), 2.2F, false);
        if (t >= REGEN_FROM && t < REGEN_UNTIL && t % 2 == 0) SachielPrologueFxR66.regen(a);
    }

    private static void events(Minecraft mc, int t, Vec3 a)
    {
        var g = ground();
        for (var shot : shots(route))
        {
            if (shot.launch() > t) break;
            Vec3 from = null;
            if (shot.launch() == t)
            {
                from = shotOrigin(route, shot, g);
                Vec3 dir = shotTarget(route, shot, g).subtract(from).normalize();
                if (shot.tracer())
                {
                    if (shot.slot() == 0) play(mc, from, ModSounds.PROLOGUE_GUN_BURST.get(), .75F, .95F + .1F * RANDOM.nextFloat());
                }
                else
                {
                    SachielPrologueFxR66.muzzle(from, dir, shot.source() == Source.SITE ? 1.6F : 1);
                    if (shot.slot() % 2 == 0)
                        play(mc, from, ModSounds.PROLOGUE_MISSILE_LAUNCH.get(), shot.source() == Source.SITE ? .7F : .5F, .9F + .2F * RANDOM.nextFloat());
                }
            }
            if (shot.launch() + shot.flight() == t)
            {
                if (from == null) from = shotOrigin(route, shot, g);
                Vec3 to = shotTarget(route, shot, g);
                Vec3 normal = to.subtract(a.add(0, FIELD_HEIGHT, 0)).normalize();
                if (shot.tracer())
                {
                    if (shot.slot() % 3 == 0)
                        ClientFxManager.addAtFieldRipple(new ClientboundAtFieldRipplePacket(to.x, to.y, to.z, (float) normal.x, (float) normal.y, (float) normal.z, 6));
                    SachielPrologueFxR66.impact(to, normal, .45F);
                }
                else
                {
                    // R66: the UN's missiles are ordinary shots: the barrier shows (AtFieldCueRulesR66), the burst is heard.
                    ClientFxManager.addAtFieldRipple(new ClientboundAtFieldRipplePacket(to.x, to.y, to.z, (float) normal.x, (float) normal.y, (float) normal.z, 18));
                    SachielPrologueFxR66.impact(to, normal, shot.source() == Source.SITE ? 2.6F : 2.0F);
                    play(mc, to, impactSound(), .8F, .9F + .2F * RANDOM.nextFloat());
                }
            }
        }
        for (var lance : LANCES)
        {
            if (lance.tick() == t)
            {
                Vec3 face = face(a, forward(route, t));
                play(mc, face, ModSounds.PROLOGUE_LIGHT_LANCE.get(), 1, 1);
            }
            if (lance.tick() + LANCE_TRAVEL == t)
            {
                Vec3 target = lanceTarget(route, lance, g);
                boolean craft = lance.target() != Target.SITE;
                SachielPrologueFxR66.explosion(target, craft ? 4.5F : 3.8F, craft ? (lance.target() == Target.FIGHTER ? fighterWreck(route).velocity().scale(.5) : Vec3.ZERO) : Vec3.ZERO);
                ClientFxManager.addDirectedBattleCross(new ClientboundCrossExplosionPacket(target.x, target.y, target.z, .32F));
                later(mc, t, target, ModSounds.PROLOGUE_CRAFT_EXPLOSION::get, 1, .95F + .1F * RANDOM.nextFloat());
                if (camera && mc.gameRenderer.getMainCamera().getPosition().distanceTo(target) < 90) CameraKickR58.kick(-1.4F, .9F, .06F, 9F);
            }
        }
        if (t < CUT)
        {
            for (var w : new Wreck[] {fighterWreck(route), gunshipWreck(route)})
                if (t == w.hitTick() + wreckFall(w, g))
                {
                    Vec3 at = wreckLanding(w, g);
                    SachielPrologueFxR66.groundBlast(at, w.spin() ? 5.5F : 4.5F);
                    later(mc, t, at, ModSounds.PROLOGUE_CRASH::get, 1, .9F + .15F * RANDOM.nextFloat());
                }
        }
        if (t == FIGHTER_FROM + 30)
        {
            // The strike's roar follows the formation past the camera.
            mc.getSoundManager().play(new Following(ModSounds.PROLOGUE_JET_PASS.get(), () ->
            {
                double now = elapsed(mc.getFrameTime());
                Vec3 lead = fighter(route, 0, now);
                return lead != null ? lead : fighter(route, 1, now);
            }));
        }
        if (t == N2_BLAST)
        {
            blast = a;
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double distance = cam.distanceTo(a);
            // Light first, the roar when the shock front reaches the camera (about 20 blocks a tick, a little fast).
            DELAYED.add(new Delayed(t + (int) Math.min(40, distance / 20), a.add(0, 40, 0), ModSounds.PROLOGUE_N2_BLAST::get, 1, 1));
            SachielPrologueFxR66.groundBlast(a.add(0, 2, 0), 9);
        }
        if (blast != null && camera && t > N2_BLAST)
        {
            double since = t - N2_BLAST;
            double distance = Math.sqrt(mc.gameRenderer.getMainCamera().getPosition().subtract(blast).horizontalDistanceSqr());
            if (SachielPrologueFxR66.shockRadius(since - 1) < distance && SachielPrologueFxR66.shockRadius(since) >= distance)
                CameraKickR58.kick(-3.2F, 2.0F, .14F, 16F);
        }
    }

    private static SoundEvent impactSound()
    {
        return switch (RANDOM.nextInt(3)) { case 0 -> ModSounds.PROLOGUE_IMPACT_1.get(); case 1 -> ModSounds.PROLOGUE_IMPACT_2.get(); default -> ModSounds.PROLOGUE_IMPACT_3.get(); };
    }

    /** Plays when the sound would reach the camera: big blasts far off are heard after they are seen. */
    private static void later(Minecraft mc, int t, Vec3 at, Supplier<SoundEvent> sound, float gain, float pitch)
    {
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        int delay = (int) Math.min(20, distance / 24);
        if (delay <= 0) play(mc, at, sound.get(), gain, pitch);
        else DELAYED.add(new Delayed(t + delay, at, sound, gain, pitch));
    }

    /**
     * Positional, loud near and quieter far but never lost: a sound's reach is its volume times the attenuation
     * distance in sounds.json (64 for the prologue's), so the volume is stretched until the camera hears the source at
     * {@code gain} times a distance curve.
     */
    private static void play(Minecraft mc, Vec3 at, SoundEvent sound, float gain, float pitch)
    {
        if (mc.level == null) return;
        double distance = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        double heard = Math.min(.92, gain * (.38 + .62 * Math.exp(-distance / 200)));
        double reach = Math.max(64, distance / (1 - heard));
        mc.level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.HOSTILE, (float) (reach / 64), pitch, false);
    }

    /** A sound that follows a moving source (the fighters' roar). */
    private static final class Following extends AbstractTickableSoundInstance
    {
        private final Supplier<Vec3> source;

        Following(SoundEvent sound, Supplier<Vec3> source)
        {
            super(sound, SoundSource.HOSTILE, RandomSource.create());
            this.source = source;
            this.attenuation = SoundInstance.Attenuation.LINEAR;
            this.volume = 6;
            Vec3 at = source.get();
            if (at != null) { x = at.x; y = at.y; z = at.z; }
        }

        @Override
        public void tick()
        {
            Vec3 at = active ? source.get() : null;
            if (at == null) { stop(); return; }
            x = at.x; y = at.y; z = at.z;
        }
    }

    /** CameraMixin asks this when no other directed scene owns the camera. */
    public static FirstBattleClip.CameraPose camera(Camera ignored, float partial)
    {
        if (!directed() || route == null) return null;
        double t = elapsed(partial);
        Vec3 a = actorAt(partial);
        var shot = SachielPrologueTimelineR66.camera(route, t, a, blast == null ? a : blast, ground());
        // The Angel must stay in view; what the shot looks at may lie past it among the towers.
        return new FirstBattleClip.CameraPose(clear(a.add(0, 34, 0), lift(shot.position(), shotIndex(t))), shot.target(), shot.fov());
    }

    private static int liftShot = -1;
    private static double liftNow;

    /**
     * Never under the ground: at least four blocks over the highest point within three blocks of the camera. Within a
     * shot the lift eases toward that, so a tree or roof sliding under a moving camera does not jolt the picture.
     */
    private static Vec3 lift(Vec3 at, int shot)
    {
        var g = ground();
        double top = at.y - 100;
        for (int dx = -3; dx <= 3; dx += 3)
            for (int dz = -3; dz <= 3; dz += 3) top = Math.max(top, g.y(at.x + dx, at.z + dz, at.y - 100));
        double need = Math.max(0, top + 4 - at.y);
        if (shot != liftShot) { liftShot = shot; liftNow = need; }
        else liftNow += (need - liftNow) * (need > liftNow ? .25 : .04);
        return at.add(0, Math.max(liftNow, Math.max(0, g.y(at.x, at.z, at.y - 100) + 2 - at.y)), 0);
    }

    /** Keep hills and buildings out from between the camera and the Angel: lift it, else bring it in. */
    private static Vec3 clear(Vec3 target, Vec3 desired)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return desired;
        var hit = mc.level.clip(new ClipContext(target, desired, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return desired;
        for (int lift = 15; lift <= 75; lift += 15)
        {
            Vec3 raised = desired.add(0, lift, 0);
            if (mc.level.clip(new ClipContext(target, raised, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS)
                return raised;
        }
        // Never pulled in against the obstacle (that put the camera in a tree looking up): a partly hidden Angel is better.
        return desired;
    }

    public static final IGuiOverlay OVERLAY = (gui, g, partial, width, height) ->
    {
        if (!directed() || route == null) return;
        double t = elapsed(partial);
        float flash = n2Flash(t);
        if (flash > 0) g.fill(0, 0, width, height, (Math.round(flash * 255) << 24) | 0xFFF8EC);
        float noise = signalLoss(t);
        if (noise > 0) staticScreen(gui, g, width, height, noise, t);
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

    /** The picture breaking up over the cut: grey snow, rolling bars and the feed's lost-signal caption. */
    private static void staticScreen(net.minecraftforge.client.gui.overlay.ForgeGui gui, net.minecraft.client.gui.GuiGraphics g, int width, int height, float k, double t)
    {
        int a = Math.round(k * 255);
        g.fill(0, 0, width, height, (Math.min(255, a) << 24) | 0x101214);
        var rng = new Random((long) Math.floor(t * 3));
        int cell = Math.max(3, width / 160);
        for (int i = 0, n = Math.min(4000, width * height / (cell * cell * 6)); i < n; i++)
        {
            int x = rng.nextInt(width), y = rng.nextInt(height), v = 60 + rng.nextInt(170);
            g.fill(x, y, x + cell, y + cell, (Math.round(k * 230) << 24) | v << 16 | v << 8 | v);
        }
        int band = (int) ((t * 37) % height);
        g.fill(0, band, width, band + height / 9, (Math.round(k * 90) << 24) | 0xD0D4D8);
        if (k > .6F)
        {
            String text = I18n.get("hud.projectseele.prologue.signal");
            var font = gui.getFont();
            g.drawString(font, text, (width - font.width(text)) / 2, height / 2 - 4, 0xFFE8ECEE, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void directedHud(RenderGuiOverlayEvent.Pre event)
    {
        // The letterbox carries the lines; the usual readouts return when the prologue ends.
        if (!directed() || Minecraft.getInstance().screen != null) return;
        String id = event.getOverlay().id().toString();
        if (!java.util.Set.of("projectseele:sachiel_prologue_r66", "projectseele:nuclear_flash", "minecraft:subtitles").contains(id)) event.setCanceled(true);
    }

    /** The player stays put while the camera is away (a seated commander must not stand up blind). */
    @SubscribeEvent
    public static void hold(MovementInputUpdateEvent event)
    {
        if (!directed()) return;
        var in = event.getInput();
        in.forwardImpulse = in.leftImpulse = 0;
        in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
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
        SachielPrologueFxR66.clear();
    }
}
