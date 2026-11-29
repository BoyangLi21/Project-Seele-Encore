package com.projectseele.world;

/** Run with AllChecks: the empty rack's early run and the wait text (R66). */
public final class EmptyCarrierPrestageR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        // Early running covers every leg but the final approach.
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(0, 0), "A rack already at the port does not start early");
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(0, 1), "A one-leg path is the final approach itself");
        check(NervEmptyCarrierTransferR52.prestageAllowedR66(0, 2), "The first of two legs runs early");
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(1, 2), "It stops at the start of the last leg");
        check(NervEmptyCarrierTransferR52.prestageAllowedR66(5, 7), "Middle legs run early");
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(6, 7), "The last of seven waits for the aircraft");
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(7, 7), "A finished path is left alone");
        check(!NervEmptyCarrierTransferR52.prestageAllowedR66(-1, 7), "A damaged index is left alone");

        // The wait text: ten-second steps, never below ten, the old line when unknown.
        check(NervEmptyCarrierTransferR52.progressTextR66(-1).equals("等待回收架到位"), "Unknown time keeps the old line");
        check(NervEmptyCarrierTransferR52.progressTextR66(Long.MAX_VALUE / 8).equals("等待回收架到位"), "No path keeps the old line");
        check(NervEmptyCarrierTransferR52.progressTextR66(1).equals("回收架正在就位，约10秒"), "A last tick reads ten seconds");
        check(NervEmptyCarrierTransferR52.progressTextR66(53 * 20).equals("回收架正在就位，约60秒"), "53 s rounds up to 60");
        check(NervEmptyCarrierTransferR52.progressTextR66(40 * 20).equals("回收架正在就位，约40秒"), "A whole step stays");
        check(NervEmptyCarrierTransferR52.progressTextR66(40 * 20 + 1).equals("回收架正在就位，约50秒"), "Just past a step rounds up");
        for (long t : new long[] {1, 200, 1060, 2000})
        {
            String text = NervEmptyCarrierTransferR52.progressTextR66(t);
            check(NervAirTransportRuntimeR52.humanWaitingR52(text).equals(text), "The player reads the line as written: " + text);
        }
        for (String text : new String[] {"回收架等待沿途闸门开启", "回收架等待沿途设备让出通道", "回收架路径受阻，等待净空"})
            check(NervAirTransportRuntimeR52.humanWaitingR52(text).equals(text), "Plain wait reasons pass unchanged: " + text);
        System.out.println("EmptyCarrierPrestageR66Test: " + checks + " checks passed.");
    }
}
