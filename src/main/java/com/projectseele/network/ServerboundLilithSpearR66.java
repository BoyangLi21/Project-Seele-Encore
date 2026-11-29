package com.projectseele.network;

import java.util.function.Supplier;

import com.projectseele.entity.LilithEntity;
import com.projectseele.entity.LilithSpearR66;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Extended right-click on Lilith's sealing spear, which reaches far outside her 1x1 hitbox. */
public class ServerboundLilithSpearR66
{
    private final int entityId;

    public ServerboundLilithSpearR66(int entityId)
    {
        this.entityId = entityId;
    }

    public ServerboundLilithSpearR66(FriendlyByteBuf buf)
    {
        this(buf.readVarInt());
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeVarInt(this.entityId);
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        NetworkEvent.Context context = ctx.get();
        ServerPlayer sender = context.getSender();
        context.enqueueWork(() ->
        {
            // The server repeats the ray and the wall check with its own copy of the view.
            if (sender != null && !sender.isPassenger()
                    && sender.serverLevel().getEntity(this.entityId) instanceof LilithEntity lilith
                    && lilith.spearHitDistance(sender, LilithSpearR66.PLAYER_REACH, LilithSpearR66.SERVER_SLACK) >= 0)
            {
                lilith.drawSpear(sender);
            }
        });
        context.setPacketHandled(true);
    }
}
