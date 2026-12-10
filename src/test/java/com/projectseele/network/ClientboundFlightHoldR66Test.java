package com.projectseele.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class ClientboundFlightHoldR66Test
{
    public static void main(String[] args)
    {
        for (boolean held : new boolean[] {true, false})
        {
            var packet = new ClientboundFlightHoldR66(new ResourceLocation("projectseele", "geofront"), held);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            packet.encode(buffer);
            var decoded = new ClientboundFlightHoldR66(buffer);
            boolean whole = packet.equals(decoded) && buffer.readableBytes() == 0;
            buffer.release();
            if (!whole) throw new AssertionError("flight hold packet (held " + held + ") did not round trip");
        }
        System.out.println("PASS flight hold packet: dimension and state round trip");
    }
}
