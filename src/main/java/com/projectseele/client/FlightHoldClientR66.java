package com.projectseele.client;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.projectseele.ProjectSeele;
import com.projectseele.compat.MtrFlightHoldR66;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66, the client's half of the mission's airliner hold (FlightHoldR66): MTR's client copies of the airliners stop
 * with the server's instead of running on at their last speed. Only in the dimension the server named; a dimension
 * change or a disconnect lets go here, and the server tells the new state on arrival.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class FlightHoldClientR66
{
    private static final int TRACE_TICKS = 100;
    private static ResourceLocation heldDimension;
    private static int traceTicks;
    private static final Map<Long, Double> LAST = new HashMap<>();

    private FlightHoldClientR66() {}

    public static void receive(ResourceLocation dimension, boolean held)
    {
        if (!MtrFlightHoldR66.ENABLED) return;
        if (held) heldDimension = dimension;
        else if (dimension.equals(heldDimension)) heldDimension = null;
        boolean before = MtrFlightHoldR66.clientHolds();
        apply(Minecraft.getInstance().level);
        if (before == MtrFlightHoldR66.clientHolds() && !held) return;
        ProjectSeele.LOGGER.info("R66 flight hold (client) {} for {}: holding here {}, held steps so far {}",
                held ? "ON" : "OFF", dimension, MtrFlightHoldR66.clientHolds(), MtrFlightHoldR66.heldSteps(true));
        if (MtrFlightHoldR66.TRACE) trace(held ? "at hold" : "at release");
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (heldDimension != null || MtrFlightHoldR66.clientHolds()) apply(level);
        if (!MtrFlightHoldR66.TRACE || level == null || ++traceTicks < TRACE_TICKS) return;
        traceTicks = 0;
        trace(MtrFlightHoldR66.clientHolds() ? "trace, held" : "trace, free");
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        heldDimension = null;
        LAST.clear();
        MtrFlightHoldR66.clientHold(false);
    }

    private static void apply(ClientLevel level)
    {
        MtrFlightHoldR66.clientHold(heldDimension != null && level != null && level.dimension().location().equals(heldDimension));
    }

    private static void trace(String label)
    {
        MtrFlightHoldR66.Snapshot look = MtrFlightHoldR66.describeClient(LAST);
        ProjectSeele.LOGGER.info("R66 flight hold {} (client): {} airliners, {} moved since the last look, largest step {} blocks, held steps {}{}",
                label, look.airliners(), look.moved(), String.format(Locale.ROOT, "%.3f", look.largestStep()),
                MtrFlightHoldR66.heldSteps(true), look.lines());
    }
}
