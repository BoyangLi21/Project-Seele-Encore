package com.projectseele.network;

import java.util.List;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchBoardR66.Board;
import com.projectseele.world.LaunchBoardR66.Status;
import com.projectseele.world.LaunchBoardR66.Unit;
import com.projectseele.world.LaunchTrackR66;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Run with AllChecks (R66): the command room's launch-track packet carries the board, each Unit's route and, when
 * they go, the routes exactly as they were; without the routes it is the board's bytes and four more, so the room is
 * told at the cockpit's rate for a few bytes more; a broken profile on the wire is refused.
 */
public final class ClientboundLaunchTrackR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static ClientboundLaunchTrackR66 roundTrip(ClientboundLaunchTrackR66 packet, int[] size)
    {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try
        {
            packet.encode(buffer);
            size[0] = buffer.writerIndex();
            ClientboundLaunchTrackR66 decoded = new ClientboundLaunchTrackR66(buffer);
            check(buffer.readableBytes() == 0, "nothing left over");
            return decoded;
        }
        finally
        {
            buffer.release();
        }
    }

    private static LaunchTrackR66.Profile profile(int points, float rise)
    {
        float[] h = new float[points], y = new float[points], d = new float[points];
        for (int i = 0; i < points; i++)
        {
            h[i] = i * 3.5F;
            y[i] = -1062 + rise * i / (points - 1);
            d[i] = i == 0 ? 0 : d[i - 1] + (float) Math.hypot(3.5F, rise / (points - 1));
        }
        return new LaunchTrackR66.Profile(h, y, d, d[points / 3], d[points - 1]);
    }

    public static void main(String[] args)
    {
        Board board = new Board(List.of(
                new Unit(Status.GATES, 30, false, false, LaunchBoardR66.NO_FIGURE),
                new Unit(Status.TRANSFER, LaunchBoardR66.STEPS + 37, false, true, 58),
                new Unit(Status.LAUNCHING, 2 * LaunchBoardR66.STEPS + 26, false, false, LaunchBoardR66.COUNTDOWN + 2)));
        int[] choices = {LaunchTrackR66.choice(2, false), LaunchTrackR66.choice(2, false), LaunchTrackR66.choice(3, true)};
        LaunchTrackR66.Profile[] profiles = new LaunchTrackR66.Profile[LaunchBoardR66.UNITS * LaunchTrackR66.BANKS];
        for (int i = 0; i < profiles.length; i++) if (i != 4) profiles[i] = profile(20 + i * 7, 500 + i * 100);
        LaunchTrackR66.Routes routes = new LaunchTrackR66.Routes(0x5EE1E, profiles);
        int[] size = {0}, boardSize = {0};

        FriendlyByteBuf alone = new FriendlyByteBuf(Unpooled.buffer());
        new ClientboundLaunchBoardR66(board).encode(alone);
        boardSize[0] = alone.writerIndex();
        alone.release();

        ClientboundLaunchTrackR66 plain = new ClientboundLaunchTrackR66(board, choices, null);
        ClientboundLaunchTrackR66 back = roundTrip(plain, size);
        check(back.equals(plain) && back.routes() == null, "the board and the routes chosen survive the wire");
        check(size[0] == boardSize[0] + 4, "without the routes: the board's bytes and four more, " + size[0]);

        ClientboundLaunchTrackR66 full = new ClientboundLaunchTrackR66(board, choices, routes);
        back = roundTrip(full, size);
        check(back.equals(full) && back.routes().equals(routes), "the routes survive the wire, point for point");
        check(back.routes().profile(1, 2) == null && back.routes().profile(0, 1) != null, "a missing route stays missing");
        int points = 0;
        for (LaunchTrackR66.Profile p : profiles) if (p != null) points += p.h().length;
        check(size[0] <= boardSize[0] + 4 + 4 + 9 + 8 * (8 + 2) + points * 12, "the routes are their points and little more: " + size[0]);

        choices[2] = 0;
        check(!new ClientboundLaunchTrackR66(board, choices, null).equals(plain), "the packet holds its own copy of the routes chosen");

        FriendlyByteBuf broken = new FriendlyByteBuf(Unpooled.buffer());
        try
        {
            new ClientboundLaunchBoardR66(board).encode(broken);
            for (int i = 0; i < 3; i++) broken.writeByte(0);
            broken.writeBoolean(true);
            broken.writeInt(1);
            broken.writeBoolean(true);
            broken.writeFloat(0);
            broken.writeFloat(10);
            broken.writeVarInt(LaunchTrackR66.MOST_POINTS + 1);
            boolean refused = false;
            try { new ClientboundLaunchTrackR66(broken); } catch (IllegalArgumentException expected) { refused = true; }
            check(refused, "a profile longer than MOST_POINTS is refused before it is read");
        }
        finally
        {
            broken.release();
        }
        System.out.println("ClientboundLaunchTrackR66Test: " + checks + " checks passed (board " + boardSize[0] + " bytes, with routes "
                + size[0] + " bytes for " + points + " points)");
    }
}
