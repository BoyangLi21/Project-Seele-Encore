package com.projectseele.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** R66: a mission participant pressed Enter during the Sachiel UN prologue. */
public record ServerboundSachielPrologueSkipR66()
{
    public ServerboundSachielPrologueSkipR66(FriendlyByteBuf b) { this(); }

    public void encode(FriendlyByteBuf b) {}

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        var sender = context.get().getSender();
        context.get().enqueueWork(() -> { if (sender != null) com.projectseele.world.SachielPrologueR66.requestSkip(sender, sender.serverLevel()); });
        context.get().setPacketHandled(true);
    }
}
