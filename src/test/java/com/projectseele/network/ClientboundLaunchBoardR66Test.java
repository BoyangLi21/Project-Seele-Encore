package com.projectseele.network;

import java.util.List;

import com.projectseele.world.LaunchBoardR66;
import com.projectseele.world.LaunchBoardR66.Board;
import com.projectseele.world.LaunchBoardR66.Status;
import com.projectseele.world.LaunchBoardR66.Unit;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

/**
 * Run with AllChecks (R66): the launch board packet carries every word, place, flag and figure of the three Units
 * as they were, in a few bytes; at its most frequent (LaunchBoardR66.LEAST_TICKS) it is under fifty bytes a second.
 */
public final class ClientboundLaunchBoardR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static Board roundTrip(Board board, int[] size)
    {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try
        {
            new ClientboundLaunchBoardR66(board).encode(buffer);
            size[0] = buffer.writerIndex();
            Board decoded = new ClientboundLaunchBoardR66(buffer).board();
            check(buffer.readableBytes() == 0, "nothing left over");
            return decoded;
        }
        finally
        {
            buffer.release();
        }
    }

    public static void main(String[] args)
    {
        int[] size = {0};
        int most = 0;
        for (Status status : Status.values())
            for (int figure : new int[]{LaunchBoardR66.NO_FIGURE, 0, 37, 100, LaunchBoardR66.COUNTDOWN + 1, LaunchBoardR66.COUNTDOWN + 3})
            {
                Board board = new Board(List.of(
                        new Unit(status, 0, false, false, figure),
                        new Unit(status, LaunchBoardR66.PLACES, true, true, figure),
                        new Unit(Status.values()[(status.ordinal() + 5) % Status.values().length], LaunchBoardR66.STEPS + 17, false, true, LaunchBoardR66.NO_FIGURE)));
                Board back = roundTrip(board, size);
                check(back.equals(board), "the board survives the wire: " + board + " came back as " + back);
                most = Math.max(most, size[0]);
            }
        check(roundTrip(Board.NONE, size).equals(Board.NONE) && size[0] == 12, "the empty board is twelve bytes: " + size[0]);
        check(most <= 15, "the fullest board is fifteen bytes at most: " + most);
        double perSecond = most * 20.0 / LaunchBoardR66.LEAST_TICKS;
        check(perSecond < 50, "a pilot is sent under fifty bytes a second: " + perSecond);
        System.out.println("ClientboundLaunchBoardR66Test: " + checks + " checks passed; at most " + most + " bytes, " + perSecond + " B/s.");
    }
}
