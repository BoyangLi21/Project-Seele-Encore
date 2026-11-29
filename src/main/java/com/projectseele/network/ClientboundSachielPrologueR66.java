package com.projectseele.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * R66 Sachiel UN prologue: start (with the camera for mission participants in range, effects only for others)
 * or stop. The client runs SachielPrologueTimelineR66 from {@code elapsed}; {@code actor} is the walking actor's
 * entity id, {@code end} the real Sachiel's spawn and {@code dir} the walk direction toward the city.
 */
public record ClientboundSachielPrologueR66(boolean active, boolean camera, int elapsed, int actor,
                                            double endX, double endY, double endZ, float dirX, float dirZ)
{
    public static ClientboundSachielPrologueR66 stop()
    {
        return new ClientboundSachielPrologueR66(false, false, 0, -1, 0, 0, 0, 0, 1);
    }

    public ClientboundSachielPrologueR66(FriendlyByteBuf b)
    {
        this(b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readFloat());
    }

    public void encode(FriendlyByteBuf b)
    {
        b.writeBoolean(active); b.writeBoolean(camera); b.writeVarInt(elapsed); b.writeVarInt(actor);
        b.writeDouble(endX); b.writeDouble(endY); b.writeDouble(endZ); b.writeFloat(dirX); b.writeFloat(dirZ);
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.SachielPrologueClientR66.accept(this));
        context.get().setPacketHandled(true);
    }
}
