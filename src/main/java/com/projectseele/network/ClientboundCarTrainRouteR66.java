package com.projectseele.network;

import com.projectseele.ProjectSeele;
import com.projectseele.world.CarTrainR66;
import com.projectseele.world.CarTrainRouteR66;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

/**
 * The car train route (R66), sent on login and after `/seele cartrain reset`: the client computes the deck pose from
 * the same polyline and distance the server uses. No route clears the client's copy.
 */
public class ClientboundCarTrainRouteR66
{
    private final ResourceLocation dimension;
    private final CarTrainRouteR66 route;

    public ClientboundCarTrainRouteR66(ResourceLocation dimension, CarTrainRouteR66 route)
    {
        this.dimension = dimension;
        this.route = route;
    }

    public static ClientboundCarTrainRouteR66 none()
    {
        return new ClientboundCarTrainRouteR66(null, null);
    }

    public ClientboundCarTrainRouteR66(FriendlyByteBuf buf)
    {
        ResourceLocation dim = null;
        CarTrainRouteR66 read = null;
        if (buf.readBoolean())
        {
            dim = buf.readResourceLocation();
            var deck = new CarTrainRouteR66.Deck(buf.readDouble(), buf.readDouble(), buf.readDouble());
            double speed = buf.readDouble();
            int n = buf.readVarInt();
            if (n < 2 || n > CarTrainRouteR66.MAX_POINTS) throw new IllegalArgumentException("car train route with " + n + " points");
            double[][] rail = new double[n][];
            for (int i = 0; i < n; i++) rail[i] = new double[] {buf.readDouble(), buf.readDouble(), buf.readDouble()};
            List<CarTrainRouteR66.Station> stations = new ArrayList<>();
            for (int i = 0; i < 2; i++) stations.add(new CarTrainRouteR66.Station(buf.readUtf(32), buf.readDouble(), buf.readInt(), buf.readInt(), buf.readInt()));
            try
            {
                read = CarTrainRouteR66.of(dim.toString(), rail, deck, speed, stations);
            }
            catch (IllegalArgumentException rejected)
            {
                ProjectSeele.LOGGER.error("R66 CAR TRAIN route from the server rejected", rejected);
                dim = null;
            }
        }
        this.dimension = dim;
        this.route = read;
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeBoolean(this.route != null);
        if (this.route == null) return;
        buf.writeResourceLocation(this.dimension);
        buf.writeDouble(this.route.deck().width());
        buf.writeDouble(this.route.deck().length());
        buf.writeDouble(this.route.deck().aboveRail());
        buf.writeDouble(this.route.speed());
        buf.writeVarInt(this.route.pointCount());
        for (int i = 0; i < this.route.pointCount(); i++)
            for (double v : this.route.railPoint(i)) buf.writeDouble(v);
        for (int i = 0; i < 2; i++)
        {
            var st = this.route.station(i);
            buf.writeUtf(st.name(), 32);
            buf.writeDouble(st.s());
            buf.writeInt(st.buttonX());
            buf.writeInt(st.buttonY());
            buf.writeInt(st.buttonZ());
        }
    }

    public void handle(Supplier<NetworkEvent.Context> ctx)
    {
        CarTrainR66.receive(this.dimension, this.route);
        ctx.get().setPacketHandled(true);
    }
}
