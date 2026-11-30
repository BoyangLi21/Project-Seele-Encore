package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.NervCarrierPlatformEntity;
import com.projectseele.entity.NervSiloDoorEntity;
import com.projectseele.network.ClientboundLaunchSurfacingR66;
import com.projectseele.world.EvaPilotResolver;
import com.projectseele.world.LaunchSurfacingTimelineR66;
import com.projectseele.world.NervOriginalCarrierR52;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client side of the street-exit surfacing (storyboard EP01_SURFACING_STORYBOARD): the dust and steam burst at
 * the stop, view shake for the pilot and people nearby, the Unit's settle and the guide rail clock read by
 * LaunchStreetExitRendererR66. Times come from the server's predicted stop (ClientboundLaunchSurfacingR66).
 * Nothing is heard from here: the six cues are the server's (LaunchAudioR66), each at its own mechanism's move.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class LaunchSurfacingClientR66
{
    /** Rail centres across the exit (x) and in front of the rack (z), from the hatch centre. */
    public static final double RAIL_X = 14.1, RAIL_Z = -1.4;
    private static final AABB EXITS = new AABB(-40, 60, -70, 100, 100, -5);

    private static final class Surfacing
    {
        final int eva, exit;
        long launchTick = -1, arrival, releasedAt = Long.MIN_VALUE;
        boolean stop;
        /** The client tick the Unit was seen to have stopped at the exit: the stop's dust, jolt and settle go by it. */
        long stopped = Long.MIN_VALUE;
        Surfacing(int eva, int exit) { this.eva = eva; this.exit = exit; }
    }
    private static final Surfacing[] BY_EXIT = new Surfacing[LaunchSurfacingTimelineR66.STREET_EXITS.length];
    private static final Map<Integer, Float> RACKS = new HashMap<>();
    private static List<NervSiloDoorEntity> doors = List.of();
    private static List<NervCarrierPlatformEntity> racks = List.of();
    private static ClientLevel level;

    static
    {
        // The Unit's own pose takes the stop (EvaBodyPose.sunkR66): the knees give and recover.
        com.projectseele.entity.EvaBodyPose.rackSettleR66 = LaunchSurfacingClientR66::settle;
    }

    private LaunchSurfacingClientR66() {}

    private static boolean sameLevel(Minecraft mc)
    {
        if (mc.level == null) return false;
        if (mc.level != level)
        {
            level = mc.level;
            java.util.Arrays.fill(BY_EXIT, null);
            RACKS.clear(); doors = List.of(); racks = List.of();
        }
        return true;
    }

    public static void receive(ClientboundLaunchSurfacingR66 packet)
    {
        var mc = Minecraft.getInstance();
        if (!sameLevel(mc) || packet.exit() < 0 || packet.exit() >= BY_EXIT.length) return;
        long now = mc.level.getGameTime();
        var s = BY_EXIT[packet.exit()];
        boolean fresh = s == null || s.eva != packet.eva() || now > s.arrival + LaunchSurfacingTimelineR66.EXPIRE_AFTER
                || packet.launchTick() >= 0 && s.launchTick >= 0 && packet.launchTick() != s.launchTick
                || s.stop && packet.arrivalTick() > s.arrival + 40;
        if (fresh) { s = new Surfacing(packet.eva(), packet.exit()); BY_EXIT[packet.exit()] = s; }
        // Later packets refine the stop: a held step moves it on.
        if (!s.stop) s.arrival = packet.arrivalTick();
        if (packet.launchTick() >= 0 && s.launchTick < 0) s.launchTick = packet.launchTick();
    }

    private static Vec3 exit(int index, double y)
    {
        double[] at = LaunchSurfacingTimelineR66.STREET_EXITS[index];
        return new Vec3(at[0], y, at[2]);
    }

    private static boolean piloting(Surfacing s)
    {
        var player = Minecraft.getInstance().player;
        var eva = player == null ? null : EvaPilotResolver.controlTarget(player);
        return eva != null && eva.getId() == s.eva;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (!sameLevel(mc) || mc.isPaused()) return;
        long now = mc.level.getGameTime();
        if (now % 20 == 0 || doors.isEmpty() && now % 5 == 0)
        {
            doors = mc.level.getEntitiesOfClass(NervSiloDoorEntity.class, EXITS,
                    d -> d.declaredSpecR52() != null && LaunchSurfacingTimelineR66.streetHatch(d.getX(), d.getY(), d.getZ()));
            racks = mc.level.getEntitiesOfClass(NervCarrierPlatformEntity.class, EXITS, NervOriginalCarrierR52::declared);
        }
        for (var rack : racks) restraints(rack, now);
        for (var s : BY_EXIT) if (s != null) beats(s, now);
        for (int i = 0; i < BY_EXIT.length; i++)
            if (BY_EXIT[i] != null && now > BY_EXIT[i].arrival + LaunchSurfacingTimelineR66.EXPIRE_AFTER) BY_EXIT[i] = null;
    }

    private static void restraints(NervCarrierPlatformEntity rack, long now)
    {
        if (!rack.isAlive() || !NervOriginalCarrierR52.declared(rack)) return;
        var root = NervOriginalCarrierR52.actualRoot(rack, 1).translation();
        int index = LaunchSurfacingTimelineR66.streetExit(root.x, root.z);
        float rise = NervOriginalCarrierR52.progress(rack, 1);
        if (index < 0 || Math.abs(root.y - LaunchSurfacingTimelineR66.STREET_EXITS[index][1]) > 1.5 || !Float.isFinite(rise))
        {
            RACKS.remove(rack.getId());
            return;
        }
        Float before = RACKS.put(rack.getId(), rise);
        // At the outlet the rack's clock first opens both jaw axes (rise 1 to .5), then lowers the deck.
        if (before != null && before >= .999F && rise < .999F)
        {
            var s = BY_EXIT[index];
            if (s != null && s.stop && s.releasedAt == Long.MIN_VALUE) s.releasedAt = now;
        }
    }

    private static void beats(Surfacing s, long now)
    {
        long t = now - s.arrival;
        // The stop itself is taken from the Unit as this client has it, not from the predicted tick: the picture
        // runs some ticks behind the server's clock (in the first sortie tried the knees gave eight to ten ticks
        // before the Unit had stopped rising). At the exit's height and no longer moving, or, failing that (the
        // Unit not tracked here), a second after the predicted tick.
        if (!s.stop && t >= -20)
        {
            var unit = level == null ? null : level.getEntity(s.eva);
            boolean there = unit != null && Math.abs(unit.getY() - LaunchSurfacingTimelineR66.STREET_EXITS[s.exit][1]) < .05
                    && Math.abs(unit.getY() - unit.yo) < 1e-3;
            if (there || t >= 20)
            {
                s.stop = true;
                s.stopped = now;
                if (t < 30) burst(s.exit);
            }
        }
        if (s.stop && s.releasedAt == Long.MIN_VALUE)
        {
            boolean hatchClosing = false;
            for (var door : doors)
                if (LaunchSurfacingTimelineR66.streetExit(door.getX(), door.getZ()) == s.exit && door.actualOpenProgressR52() < .95F)
                    hatchClosing = true;
            if (hatchClosing || t > LaunchSurfacingTimelineR66.RAIL_HOLD_TICKS) s.releasedAt = now;
        }
    }

    /** Dust thrown off the street around the opening and steam venting from the shaft as the rack stops. */
    private static void burst(int index)
    {
        var mc = Minecraft.getInstance();
        double fx = com.projectseele.config.SeeleConfig.FX_INTENSITY.get();
        if (fx <= 0 || mc.level == null) return;
        var centre = exit(index, 81.2);
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(centre) > 256 * 256) return;
        var random = mc.level.random;
        double half = LaunchSurfacingTimelineR66.HALF_OPENING + 1;
        int perEdge = (int) Math.round(14 * fx);
        for (int edge = 0; edge < 4; edge++)
        {
            for (int i = 0; i < perEdge; i++)
            {
                double along = (random.nextDouble() * 2 - 1) * half;
                double nx = edge == 0 ? 1 : edge == 1 ? -1 : 0, nz = edge == 2 ? 1 : edge == 3 ? -1 : 0;
                double x = centre.x + (nx != 0 ? nx * half : along), z = centre.z + (nz != 0 ? nz * half : along);
                double speed = .45 + random.nextDouble() * .6;
                var dust = mc.particleEngine.createParticle(ParticleTypes.CLOUD, x, centre.y, z,
                        nx * speed, .08 + random.nextDouble() * .12, nz * speed);
                // (Low grey-brown puffs along the rims: at forty to seventy times a particle they stood over the street as white slabs.)
                if (dust != null) { dust.scale(14F + random.nextFloat() * 12F); dust.setColor(.62F, .59F, .54F); dust.setLifetime(35 + random.nextInt(20)); }
            }
        }
        int vents = (int) Math.round(18 * fx);
        for (int i = 0; i < vents; i++)
        {
            double x = centre.x + (random.nextDouble() * 2 - 1) * (half - 2), z = centre.z + (random.nextDouble() * 2 - 1) * (half - 2);
            var steam = mc.particleEngine.createParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, centre.y - 1, z,
                    (random.nextDouble() - .5) * .05, .14 + random.nextDouble() * .1, (random.nextDouble() - .5) * .05);
            if (steam != null) { steam.scale(7F); steam.setColor(.93F, .95F, .97F); }
        }
        for (int i = 0; i < (int) Math.round(30 * fx); i++)
        {
            var puff = mc.particleEngine.createParticle(ParticleTypes.POOF, centre.x + (random.nextDouble() - .5) * 26, centre.y + 3,
                    centre.z + (random.nextDouble() - .5) * 26, (random.nextDouble() - .5) * .5, .05, (random.nextDouble() - .5) * .5);
            if (puff != null) puff.scale(6F);
        }
    }

    /** Guide rail extension at this street exit, 0 (down) to about 1 (at the Unit's head). */
    public static double railExtension(int exit, float partial)
    {
        var mc = Minecraft.getInstance();
        if (exit < 0 || exit >= BY_EXIT.length || mc.level == null || mc.level != level) return 0;
        var s = BY_EXIT[exit];
        if (s == null) return 0;
        double now = mc.level.getGameTime() + partial;
        double up = LaunchSurfacingTimelineR66.railExtension(now - s.arrival);
        return s.releasedAt == Long.MIN_VALUE ? up : up * LaunchSurfacingTimelineR66.railRetraction(now - s.releasedAt);
    }

    /** True while a surfacing at this exit is between the hatch and the rack's departure: the shaft glows at full strength. */
    public static boolean active(int exit)
    {
        return exit >= 0 && exit < BY_EXIT.length && BY_EXIT[exit] != null && BY_EXIT[exit].releasedAt == Long.MIN_VALUE;
    }

    /** How far the rack's stop sinks this Unit just now, as a share of its height: the knees give and recover. */
    public static double settle(EvaUnit01Entity eva, float partial)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != level || eva.level() != level) return 0;
        for (var s : BY_EXIT)
        {
            if (s == null || s.eva != eva.getId()) continue;
            return s.stopped == Long.MIN_VALUE ? 0 : LaunchSurfacingTimelineR66.settle(mc.level.getGameTime() + partial - s.stopped);
        }
        return 0;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event)
    {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != level || mc.player == null) return;
        double fx = com.projectseele.config.SeeleConfig.FX_INTENSITY.get();
        if (fx <= 0) return;
        double now = mc.level.getGameTime() + event.getPartialTick();
        var camera = event.getCamera().getPosition();
        double pitch = 0, jitter = 0;
        for (var s : BY_EXIT)
        {
            if (s == null) continue;
            boolean pilot = piloting(s);
            if (pilot && s.launchTick >= 0)
            {
                double push = LaunchSurfacingTimelineR66.launchShake(now - s.launchTick);
                pitch += 2.2 * push;       // pressed down into the seat
                jitter += .7 * push;
            }
            double env = s.stopped == Long.MIN_VALUE ? 0 : LaunchSurfacingTimelineR66.stopShake(now - s.stopped);
            if (env <= 0) continue;
            double t = now - s.stopped;
            if (pilot)
            {
                pitch += 2.8 * env * Math.cos(t * 1.4);
                jitter += 1.3 * env;
            }
            else jitter += 1.0 * env * LaunchSurfacingTimelineR66.shakeFalloff(Math.sqrt(camera.distanceToSqr(exit(s.exit, 84))));
        }
        if (pitch == 0 && jitter == 0) return;
        double shakePitch = jitter * (Math.sin(now * 3.7) * .6 + Math.sin(now * 7.9 + 1.3) * .4);
        double shakeRoll = jitter * .7 * Math.sin(now * 5.3 + .7);
        event.setPitch(event.getPitch() + (float) ((pitch + shakePitch) * fx));
        event.setRoll(event.getRoll() + (float) (shakeRoll * fx));
    }
}
