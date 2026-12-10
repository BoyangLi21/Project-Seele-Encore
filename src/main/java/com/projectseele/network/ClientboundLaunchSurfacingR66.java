package com.projectseele.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** An ascent to a street exit and the game tick it stops there; launchTick is set only on the catapult release. */
public record ClientboundLaunchSurfacingR66(int eva, int exit, long launchTick, long arrivalTick)
{
    public ClientboundLaunchSurfacingR66(FriendlyByteBuf buf)
    {
        this(buf.readVarInt(), buf.readByte(), buf.readLong(), buf.readLong());
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeVarInt(eva);
        buf.writeByte(exit);
        buf.writeLong(launchTick);
        buf.writeLong(arrivalTick);
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.LaunchSurfacingClientR66.receive(this));
        context.get().setPacketHandled(true);
    }
}
