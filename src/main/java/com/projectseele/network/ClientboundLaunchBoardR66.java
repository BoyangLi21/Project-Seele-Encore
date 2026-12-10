package com.projectseele.network;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import com.projectseele.world.LaunchBoardR66;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The cockpit's launch board (R66): the three Units' words, places, flags and figures, four or five bytes each. */
public record ClientboundLaunchBoardR66(LaunchBoardR66.Board board)
{
    private static final int SURFACE = 1, HELD = 2;

    public ClientboundLaunchBoardR66(FriendlyByteBuf buffer)
    {
        this(read(buffer));
    }

    private static LaunchBoardR66.Board read(FriendlyByteBuf buffer)
    {
        List<LaunchBoardR66.Unit> units = new ArrayList<>(LaunchBoardR66.UNITS);
        for (int i = 0; i < LaunchBoardR66.UNITS; i++)
        {
            LaunchBoardR66.Status status = LaunchBoardR66.Status.of(buffer.readUnsignedByte());
            int place = buffer.readUnsignedByte();
            int flags = buffer.readUnsignedByte();
            int figure = buffer.readVarInt() - 1;
            units.add(new LaunchBoardR66.Unit(status, place, (flags & SURFACE) != 0, (flags & HELD) != 0, figure));
        }
        return new LaunchBoardR66.Board(units);
    }

    public void encode(FriendlyByteBuf buffer)
    {
        for (LaunchBoardR66.Unit unit : board.units())
        {
            buffer.writeByte(unit.status().ordinal());
            buffer.writeByte(unit.place());
            buffer.writeByte((unit.surface() ? SURFACE : 0) | (unit.held() ? HELD : 0));
            buffer.writeVarInt(Math.max(0, unit.figure() + 1));
        }
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.cockpit.PlugLaunchBoardR66.receive(board));
        context.get().setPacketHandled(true);
    }
}
