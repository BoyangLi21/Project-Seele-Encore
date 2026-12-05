package com.projectseele.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** R66: a viewer's client holds the Sachiel UN prologue's first shot whole (or cannot tell): the show may begin. */
public record ServerboundSachielPrologueReadyR66()
{
    public ServerboundSachielPrologueReadyR66(FriendlyByteBuf b) { this(); }

    public void encode(FriendlyByteBuf b) {}

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        var sender = context.get().getSender();
        context.get().enqueueWork(() -> { if (sender != null) com.projectseele.world.SachielPrologueR66.ready(sender); });
        context.get().setPacketHandled(true);
    }
}
