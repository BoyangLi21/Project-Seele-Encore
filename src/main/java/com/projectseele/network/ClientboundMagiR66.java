package com.projectseele.network;

import com.projectseele.world.MagiR66;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/** The command rooms' MAGI screen (R66): what it shows, and whether the main screen carries it now. */
public record ClientboundMagiR66(MagiR66.State state, boolean main)
{
    private static final int TEXT = 24;

    public ClientboundMagiR66(FriendlyByteBuf buffer)
    {
        this(read(buffer), buffer.readBoolean());
    }

    private static MagiR66.State read(FriendlyByteBuf buffer)
    {
        MagiR66.Motion motion = buffer.readEnum(MagiR66.Motion.class);
        int unit = buffer.readUnsignedByte(), done = buffer.readUnsignedByte();
        List<MagiR66.Computer> computers = new ArrayList<>();
        for (int i = 0; i < MagiR66.COMPUTERS.length; i++)
            computers.add(new MagiR66.Computer(buffer.readEnum(MagiR66.Vote.class), buffer.readUtf(TEXT), buffer.readUtf(TEXT)));
        List<MagiR66.Row> rows = new ArrayList<>();
        for (int i = buffer.readUnsignedByte(); i > 0; i--)
        {
            String name = buffer.readUtf(TEXT), value = buffer.readUtf(TEXT);
            rows.add(new MagiR66.Row(name, value, buffer.readEnum(MagiR66.Vote.class)));
        }
        return new MagiR66.State(motion, unit, done, computers, rows);
    }

    public void encode(FriendlyByteBuf buffer)
    {
        buffer.writeEnum(state.motion());
        buffer.writeByte(state.unit());
        buffer.writeByte(state.done());
        for (MagiR66.Computer c : state.computers())
        {
            buffer.writeEnum(c.vote());
            buffer.writeUtf(c.reads(), TEXT);
            buffer.writeUtf(c.value(), TEXT);
        }
        buffer.writeByte(state.rows().size());
        for (MagiR66.Row row : state.rows())
        {
            buffer.writeUtf(row.name(), TEXT);
            buffer.writeUtf(row.value(), TEXT);
            buffer.writeEnum(row.tone());
        }
        buffer.writeBoolean(main);
    }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.map.MagiScreenR66.receive(state, main));
        context.get().setPacketHandled(true);
    }
}
