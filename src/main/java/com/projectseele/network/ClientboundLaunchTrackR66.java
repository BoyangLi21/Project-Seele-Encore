package com.projectseele.network;

import java.util.function.Supplier;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchTrackR66;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * The command room's launch-track screen (R66): the launch board as the cockpit has it (ClientboundLaunchBoardR66's
 * bytes), each Unit's route (its bank, and whether it is a recovery), and, the first time a player is told and after the
 * directory changes, the routes themselves (LaunchTrackR66.Routes: in the R53 save the nine departures keep 83 points,
 * about a kilobyte).
 */
public record ClientboundLaunchTrackR66(LaunchBoardR66.Board board, int[] choices, LaunchTrackR66.Routes routes)
{
    public ClientboundLaunchTrackR66
    {
        if (choices.length != LaunchBoardR66.UNITS) throw new IllegalArgumentException("a route for each of three Units");
        choices = choices.clone();
    }

    public ClientboundLaunchTrackR66(FriendlyByteBuf buffer)
    {
        this(new ClientboundLaunchBoardR66(buffer).board(), readChoices(buffer), buffer.readBoolean() ? readRoutes(buffer) : null);
    }

    private static int[] readChoices(FriendlyByteBuf buffer)
    {
        int[] choices = new int[LaunchBoardR66.UNITS];
        for (int i = 0; i < choices.length; i++) choices[i] = buffer.readUnsignedByte();
        return choices;
    }

    private static LaunchTrackR66.Routes readRoutes(FriendlyByteBuf buffer)
    {
        int key = buffer.readInt();
        LaunchTrackR66.Profile[] profiles = new LaunchTrackR66.Profile[LaunchBoardR66.UNITS * LaunchTrackR66.BANKS];
        for (int i = 0; i < profiles.length; i++)
        {
            if (!buffer.readBoolean()) continue;
            float ready = buffer.readFloat(), total = buffer.readFloat();
            int n = buffer.readVarInt();
            if (n < 2 || n > LaunchTrackR66.MOST_POINTS) throw new IllegalArgumentException("profile of " + n + " points");
            float[] h = new float[n], y = new float[n], d = new float[n];
            for (int j = 0; j < n; j++)
            {
                h[j] = buffer.readFloat();
                y[j] = buffer.readFloat();
                d[j] = buffer.readFloat();
            }
            profiles[i] = new LaunchTrackR66.Profile(h, y, d, ready, total);
        }
        return new LaunchTrackR66.Routes(key, profiles);
    }

    public void encode(FriendlyByteBuf buffer)
    {
        new ClientboundLaunchBoardR66(board).encode(buffer);
        for (int choice : choices) buffer.writeByte(choice);
        buffer.writeBoolean(routes != null);
        if (routes == null) return;
        buffer.writeInt(routes.key());
        for (LaunchTrackR66.Profile p : routes.profiles())
        {
            buffer.writeBoolean(p != null);
            if (p == null) continue;
            buffer.writeFloat(p.ready());
            buffer.writeFloat(p.total());
            buffer.writeVarInt(p.h().length);
            for (int j = 0; j < p.h().length; j++)
            {
                buffer.writeFloat(p.h()[j]);
                buffer.writeFloat(p.y()[j]);
                buffer.writeFloat(p.d()[j]);
            }
        }
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.map.CommandLaunchTrackClientR66.receive(board, choices, routes));
        context.get().setPacketHandled(true);
    }

    @Override
    public boolean equals(Object other)
    {
        return other instanceof ClientboundLaunchTrackR66 t && board.equals(t.board) && java.util.Arrays.equals(choices, t.choices)
                && java.util.Objects.equals(routes, t.routes);
    }

    @Override
    public int hashCode()
    {
        return (board.hashCode() * 31 + java.util.Arrays.hashCode(choices)) * 31 + java.util.Objects.hashCode(routes);
    }
}
