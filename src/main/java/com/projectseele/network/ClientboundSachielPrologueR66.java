package com.projectseele.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * R66 Sachiel UN prologue: start (with the camera for mission participants, effects only for others) or stop. The
 * client runs SachielPrologueTimelineR66 from {@code elapsed} on {@code route} (SachielPrologueTimelineR66.Route.encode:
 * leg A's point count, then x, y, z of both legs' points); {@code actor} is the walking actor's entity id.
 * {@code elapsed} -1: the show waits on its first frame while the stage reaches the viewers (SachielPrologueR66).
 */
public record ClientboundSachielPrologueR66(boolean active, boolean camera, int elapsed, int actor, double[] route)
{
    private static final int MAX_POINTS = 64;

    public static ClientboundSachielPrologueR66 stop()
    {
        return new ClientboundSachielPrologueR66(false, false, 0, -1, new double[0]);
    }

    public ClientboundSachielPrologueR66(FriendlyByteBuf b)
    {
        this(b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), readRoute(b));
    }

    private static double[] readRoute(FriendlyByteBuf b)
    {
        int n = b.readVarInt();
        if (n < 0 || n > 1 + 3 * MAX_POINTS) throw new IllegalArgumentException("Prologue route too long: " + n);
        double[] out = new double[n];
        for (int i = 0; i < n; i++) out[i] = b.readDouble();
        return out;
    }

    public void encode(FriendlyByteBuf b)
    {
        b.writeBoolean(active); b.writeBoolean(camera); b.writeVarInt(elapsed); b.writeVarInt(actor);
        b.writeVarInt(route.length);
        for (double v : route) b.writeDouble(v);
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.SachielPrologueClientR66.accept(this));
        context.get().setPacketHandled(true);
    }
}
