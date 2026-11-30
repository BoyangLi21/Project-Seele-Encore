package com.projectseele.world;

import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.network.ClientboundLaunchSurfacingR66;
import com.projectseele.network.SeeleNetwork;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

/**
 * Tells clients when a committed ascent will stop at a street exit, so they can stage the surfacing
 * (LaunchSurfacingTimelineR66) on the same clock. Presentation only: nothing here moves or checks anything.
 */
public final class LaunchSurfacingR66
{
    /** Observers this close to the exit receive the surfacing; the pilot always does. */
    private static final double RANGE = 320;

    private LaunchSurfacingR66() {}

    /** Called after an ascent step was committed. Sends at the start, every ten ticks, and every other tick near the stop. */
    public static void afterLaunchStep(ServerLevel level, NervRouteDirectoryR52 directory, NervRouteDirectoryR52.Route route,
            UUID evaId, NervMechanicalTravelR52.ContinuousClock clock, boolean first, boolean braking, CompoundTag data, UUID task)
    {
        if (route.recovery() || braking || clock.complete()) return;
        var last = directory.leg(route.legs().get(route.legs().size() - 1));
        var exit = directory.centrePoint(last, 1);
        int index = LaunchSurfacingTimelineR66.streetExit(exit.x, exit.z);
        if (index < 0 || Math.abs(exit.y - LaunchSurfacingTimelineR66.STREET_EXITS[index][1]) > 2
                || Math.abs(clock.profile().toMetres() - directory.routeLength(route)) > 1e-6) return;
        long now = level.getGameTime();
        long arrival = LaunchSurfacingTimelineR66.arrivalTick(now, clock.profile().durationSeconds(), clock.ticks());
        long remaining = arrival - now;
        // The two guide rails begin to push up out of the road: their own cue (LaunchAudioR66), once for this launch,
        // heard where they are. Asked on every step from then on so that a held step cannot skip it.
        if (remaining <= -LaunchSurfacingTimelineR66.RAIL_START && !LaunchAudioR66.played(data, task, LaunchAudioR66.Cue.RAIL_EXTEND)
                && level.getEntity(evaId) instanceof EvaUnit01Entity rising)
            LaunchAudioR66.railExtend(level, rising, new net.minecraft.world.phys.Vec3(LaunchSurfacingTimelineR66.STREET_EXITS[index][0],
                    LaunchSurfacingTimelineR66.HATCH_Y + 1, LaunchSurfacingTimelineR66.STREET_EXITS[index][2]), data, task);
        if (!first && now % 10 != 0 && !(remaining <= 40 && now % 2 == 0)) return;
        if (!(level.getEntity(evaId) instanceof EvaUnit01Entity eva)) return;
        var packet = new ClientboundLaunchSurfacingR66(eva.getId(), index, first ? now : -1, arrival);
        var pilot = eva.getPilotEntity();
        double[] at = LaunchSurfacingTimelineR66.STREET_EXITS[index];
        for (ServerPlayer player : level.players())
        {
            double dx = player.getX() - at[0], dz = player.getZ() - at[2];
            if (player == pilot || dx * dx + dz * dz <= RANGE * RANGE)
                SeeleNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }
}
