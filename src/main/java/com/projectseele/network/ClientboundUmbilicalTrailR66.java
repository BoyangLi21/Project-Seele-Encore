package com.projectseele.network;

import java.util.function.Supplier;

import com.projectseele.entity.UmbilicalTrailR66;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

/**
 * R66: where a Unit's umbilical cable lies (UMBILICAL_AUDIT_R66 4.3). Sent when the cable is plugged in, when a point
 * of its path comes or goes (at most twice a second), to a player who starts seeing the Unit, and once more when the
 * cable leaves the Unit, so clients keep it lying there. The socket travels with the path: the Unit's synchronized
 * socket is already empty when a cut arrives.
 *
 * <p>Points are half-block steps from the previous point (the first from the socket's ground point), as zigzag
 * varints: a point a few blocks on costs three bytes, so a full trail stays near 150 bytes and never passes 300.
 */
public final class ClientboundUmbilicalTrailR66
{
    /** What the cable is now: in the Unit, jettisoned or pulled out (lying whole), or cut at {@link #cut}. */
    public static final byte LIVE = 0, PURGED = 1, CUT = 2;
    public static final int MAX_POINTS = UmbilicalTrailR66.CAP - 1;

    public final int entity;
    public final byte kind;
    public final BlockPos socket;
    /** The points after the socket, as {@link UmbilicalTrailR66#pack()} gives them. */
    public final int[] points;
    /** Where a cut cable parted, in half blocks from the socket's ground point; null unless {@link #CUT}. */
    @Nullable
    public final int[] cut;

    public ClientboundUmbilicalTrailR66(int entity, byte kind, BlockPos socket, int[] points, @Nullable int[] cut)
    {
        if (points.length % 3 != 0 || points.length / 3 > MAX_POINTS)
            throw new IllegalArgumentException("umbilical trail with " + points.length + " values");
        this.entity = entity;
        this.kind = kind;
        this.socket = socket.immutable();
        this.points = points;
        this.cut = kind == CUT && cut != null ? cut : null;
    }

    public ClientboundUmbilicalTrailR66(FriendlyByteBuf buf)
    {
        this.entity = buf.readVarInt();
        byte read = buf.readByte();
        if (read < LIVE || read > CUT) throw new IllegalArgumentException("umbilical trail kind " + read);
        this.kind = read;
        this.socket = BlockPos.of(buf.readLong());
        int n = buf.readVarInt();
        if (n < 0 || n > MAX_POINTS) throw new IllegalArgumentException("umbilical trail with " + n + " points");
        this.points = new int[n * 3];
        int px = 0, py = 0, pz = 0;
        for (int i = 0; i < n; i++)
        {
            px += unzig(buf.readVarInt());
            py += unzig(buf.readVarInt());
            pz += unzig(buf.readVarInt());
            this.points[i * 3] = px;
            this.points[i * 3 + 1] = py;
            this.points[i * 3 + 2] = pz;
        }
        this.cut = this.kind == CUT && buf.readBoolean()
                ? new int[] {unzig(buf.readVarInt()), unzig(buf.readVarInt()), unzig(buf.readVarInt())} : null;
    }

    public void encode(FriendlyByteBuf buf)
    {
        buf.writeVarInt(this.entity);
        buf.writeByte(this.kind);
        buf.writeLong(this.socket.asLong());
        int n = this.points.length / 3;
        buf.writeVarInt(n);
        int px = 0, py = 0, pz = 0;
        for (int i = 0; i < n; i++)
        {
            buf.writeVarInt(zig(this.points[i * 3] - px));
            buf.writeVarInt(zig(this.points[i * 3 + 1] - py));
            buf.writeVarInt(zig(this.points[i * 3 + 2] - pz));
            px = this.points[i * 3];
            py = this.points[i * 3 + 1];
            pz = this.points[i * 3 + 2];
        }
        if (this.kind == CUT)
        {
            buf.writeBoolean(this.cut != null);
            if (this.cut != null) for (int v : this.cut) buf.writeVarInt(zig(v));
        }
    }

    private static int zig(int value) { return (value << 1) ^ (value >> 31); }
    private static int unzig(int value) { return (value >>> 1) ^ -(value & 1); }

    public void handle(Supplier<NetworkEvent.Context> context)
    {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.projectseele.client.render.EvaUmbilicalCableRenderer.accept(this));
        context.get().setPacketHandled(true);
    }
}
