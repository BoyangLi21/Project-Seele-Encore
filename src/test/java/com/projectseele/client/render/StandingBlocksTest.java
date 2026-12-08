package com.projectseele.client.render;

/** Who draws a tower that rests where its blocks may stand: the blocks or the contraption. */
public final class StandingBlocksTest
{
    public static void main(String[] args)
    {
        StandingBlocks leaving = new StandingBlocks();
        check(!leaving.stand(), "Nothing seen yet: the contraption is drawn");
        leaving.look(100, 2, () -> true);
        check(leaving.stand(), "A new contraption inside a standing tower leaves the picture to the blocks");
        leaving.look(100, 2, () -> false);
        check(leaving.stand(), "One look a tick");
        leaving.look(101, 3, () -> false);
        check(!leaving.stand(), "The first missing block brings the contraption in at once");

        leaving.look(500, 400, () -> true);
        leaving.look(500 + StandingBlocks.SETTLE - 1, 419, () -> true);
        check(!leaving.stand(), "Arrived: the new blocks' chunk meshes are still being built");
        leaving.look(500 + StandingBlocks.SETTLE, 420, () -> true);
        check(leaving.stand(), "Then the blocks take over");

        StandingBlocks late = new StandingBlocks();
        late.look(10, 900, () -> true);
        check(!late.stand(), "An old contraption seen for the first time waits as after an arrival");
    }

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
