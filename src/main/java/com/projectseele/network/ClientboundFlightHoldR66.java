package com.projectseele.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** R66: whether a dimension's airliners stand held for a mission (FlightHoldR66), so the client's copies stop with them. */
public record ClientboundFlightHoldR66(ResourceLocation dimension, boolean held)
{
    public ClientboundFlightHoldR66(FriendlyByteBuf b)
    {
        this(b.readResourceLocation(), b.readBoolean());
    }

    public void encode(FriendlyByteBuf b)
    {
        b.writeResourceLocation(dimension);
        b.writeBoolean(held);
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                com.projectseele.client.FlightHoldClientR66.receive(dimension, held));
        context.get().setPacketHandled(true);
    }
}
