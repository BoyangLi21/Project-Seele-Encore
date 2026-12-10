package com.projectseele.network;

import com.projectseele.world.LiftFloorPanelR66;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Floor picked on the full floor list; the server re-reads the display at that position. */
public record ServerboundLiftFloorSelectR66(BlockPos display, int targetY)
{
    public ServerboundLiftFloorSelectR66(FriendlyByteBuf buffer)
    {
        this(buffer.readBlockPos(), buffer.readVarInt());
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeBlockPos(display);
        buffer.writeVarInt(targetY);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier)
    {
        var context = supplier.get();
        var player = context.getSender();
        context.enqueueWork(() ->
        {
            if (player != null)
            {
                LiftFloorPanelR66.select(player, display, targetY);
            }
        });
        context.setPacketHandled(true);
    }
}
