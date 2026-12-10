package com.projectseele.network;

import java.util.Arrays;

import com.projectseele.entity.UmbilicalTrailR66;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Run with AllChecks: the umbilical path packet round-trips and stays small (R66 phase D). */
public final class ClientboundUmbilicalTrailR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static ClientboundUmbilicalTrailR66 roundTrip(ClientboundUmbilicalTrailR66 packet, int[] size)
    {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try
        {
            packet.encode(buffer);
            size[0] = buffer.writerIndex();
            var decoded = new ClientboundUmbilicalTrailR66(buffer);
            check(buffer.readableBytes() == 0, "Nothing left over");
            return decoded;
        }
        finally
        {
            buffer.release();
        }
    }

    public static void main(String[] args)
    {
        BlockPos socket = new BlockPos(-1268, 64, 2410);
        double sx = socket.getX() + .5, sy = socket.getY(), sz = socket.getZ() + .5;
        int[] size = {0};

        // A walk of a full cable: 48 points, six to eight blocks apart, over ground that rises and falls.
        var trail = new UmbilicalTrailR66();
        trail.reset(sx, sy, sz);
        double x = sx, z = sz;
        for (int i = 1; trail.size() < UmbilicalTrailR66.CAP; i++)
        {
            x += 6 + i % 3;
            z += i % 2 == 0 ? 2.5 : -2;
            trail.offer(x, sy + (i % 5) - 2, z);
        }
        var live = roundTrip(new ClientboundUmbilicalTrailR66(4711, ClientboundUmbilicalTrailR66.LIVE, socket, trail.pack(), null), size);
        check(live.entity == 4711 && live.kind == ClientboundUmbilicalTrailR66.LIVE && live.socket.equals(socket) && live.cut == null,
                "Entity, kind and socket survive");
        check(Arrays.equals(live.points, trail.pack()), "Every point survives");
        var copy = new UmbilicalTrailR66();
        copy.unpack(sx, sy, sz, live.points);
        check(copy.size() == trail.size() && Math.abs(copy.length(x, sy, z) - trail.length(x, sy, z)) < 1, "The client's trail is the server's");
        check(size[0] <= 160, "A full walked trail is about 150 bytes: " + size[0]);
        System.out.println("ClientboundUmbilicalTrailR66Test: full walked trail " + size[0] + " bytes");

        // Worse than any 256-block cable can be: 47 points, every step two bytes on every axis.
        int[] wide = new int[ClientboundUmbilicalTrailR66.MAX_POINTS * 3];
        for (int i = 0; i < ClientboundUmbilicalTrailR66.MAX_POINTS; i++)
        {
            int sign = i % 2 == 0 ? 1 : -1;
            wide[i * 3] = sign * 4000;
            wide[i * 3 + 1] = -sign * 4000;
            wide[i * 3 + 2] = sign * 4000;
        }
        var worst = roundTrip(new ClientboundUmbilicalTrailR66(4711, ClientboundUmbilicalTrailR66.LIVE, socket, wide, null), size);
        check(Arrays.equals(worst.points, wide), "Long jumps survive");
        check(size[0] <= 300, "Never more than 300 bytes: " + size[0]);

        // A cut carries where the cable parted; a purge does not.
        var cut = roundTrip(new ClientboundUmbilicalTrailR66(7, ClientboundUmbilicalTrailR66.CUT, socket, trail.pack(), new int[] {41, -3, -17}), size);
        check(cut.kind == ClientboundUmbilicalTrailR66.CUT && Arrays.equals(cut.cut, new int[] {41, -3, -17}), "The cut point survives");
        var purged = roundTrip(new ClientboundUmbilicalTrailR66(7, ClientboundUmbilicalTrailR66.PURGED, socket, trail.pack(), new int[] {1, 2, 3}), size);
        check(purged.kind == ClientboundUmbilicalTrailR66.PURGED && purged.cut == null, "A purge has no cut point");

        // Just plugged in: the socket alone.
        var plugged = roundTrip(new ClientboundUmbilicalTrailR66(1, ClientboundUmbilicalTrailR66.LIVE, BlockPos.ZERO, new int[0], null), size);
        check(plugged.points.length == 0 && size[0] <= 12, "A fresh cable is a dozen bytes: " + size[0]);

        // Forged input is refused before anything is allocated.
        boolean refused = false;
        FriendlyByteBuf forged = new FriendlyByteBuf(Unpooled.buffer());
        forged.writeVarInt(1);
        forged.writeByte(ClientboundUmbilicalTrailR66.LIVE);
        forged.writeLong(0);
        forged.writeVarInt(ClientboundUmbilicalTrailR66.MAX_POINTS + 1);
        try
        {
            new ClientboundUmbilicalTrailR66(forged);
        }
        catch (IllegalArgumentException expected)
        {
            refused = true;
        }
        finally
        {
            forged.release();
        }
        check(refused, "More than 47 points is refused");
        refused = false;
        FriendlyByteBuf badKind = new FriendlyByteBuf(Unpooled.buffer());
        badKind.writeVarInt(1);
        badKind.writeByte(9);
        try
        {
            new ClientboundUmbilicalTrailR66(badKind);
        }
        catch (IllegalArgumentException expected)
        {
            refused = true;
        }
        finally
        {
            badKind.release();
        }
        check(refused, "An unknown kind is refused");
        System.out.println("ClientboundUmbilicalTrailR66Test: " + checks + " checks passed.");
    }
}
