package com.projectseele.world;

import com.projectseele.world.NervAirTransportStateR52.Phase;
import com.projectseele.world.TransportReportR66.Moment;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Run with AllChecks: how many lines a flight puts in the chat (R66, owner 12-05 "运输机整体通知太多了").
 *
 * The trace is the owner's second recovery of 12-05 (client log 16:11:23-16:12:46, main 9f8d401f), one segment per
 * line it printed, at 20 ticks a second. The old rule told each new "phase · wait" once, at most every 1.5 s, and the
 * aircraft's arrival home as well; it gives the 14 lines the log shows. The hold just after take-off is not timed in the
 * log; it is given two seconds here (a chunk load).
 */
public final class TransportReportR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private record Segment(long at, Phase phase, boolean carrying, String waiting) {}

    private static final List<Segment> RECOVERY_1205 = List.of(
            new Segment(0, Phase.FERRY, false, ""),
            new Segment(64, Phase.HOLD, false, "等待沿途区块载入或航路腾空"),
            new Segment(104, Phase.FERRY, false, ""),
            new Segment(294, Phase.CLAMP, false, ""),
            new Segment(325, Phase.CLAMP, true, "机械夹具正在扶正机体并收拢武器"),
            new Segment(400, Phase.CRUISE, true, "姿态调整完成，继续运输"),
            new Segment(430, Phase.CRUISE, true, ""),
            new Segment(718, Phase.RELEASE, true, ""),
            new Segment(749, Phase.PREPARE, true, "舱门正在开启"),
            new Segment(839, Phase.RELEASE, true, "回收架等待沿途闸门开启"),
            new Segment(1315, Phase.RELEASE, true, "回收架正在就位，约10秒"),
            new Segment(1394, Phase.RELEASE, true, "等待回收架到位"),
            new Segment(1425, Phase.RETREAT, false, "原飞机退出中；原载荷保持承托和租约"),
            new Segment(1475, Phase.RETURN, false, ""),
            new Segment(1660, Phase.COMPLETE, false, ""));

    /** A drop at a coordinate, put together from the runtime's steps (no log of one): the same pickup, no rack. */
    private static final List<Segment> DELIVERY = List.of(
            new Segment(0, Phase.FERRY, false, ""),
            new Segment(300, Phase.CLAMP, false, ""),
            new Segment(330, Phase.CLAMP, true, "机械夹具正在扶正机体并收拢武器"),
            new Segment(400, Phase.CRUISE, true, "姿态调整完成，继续运输"),
            new Segment(401, Phase.CRUISE, true, ""),
            new Segment(900, Phase.RELEASE, true, ""),
            new Segment(940, Phase.RETREAT, false, ""),
            new Segment(990, Phase.RETURN, false, ""),
            new Segment(1200, Phase.COMPLETE, false, ""));

    /** The same flight with the rack fix: the rack starts up the tick the hatch is open (RecoveryRackGateWaitR66Test). */
    private static List<Segment> rackFixed(List<Segment> trace)
    {
        var fixed = new ArrayList<Segment>();
        long cut = 0;
        for (int i = 0; i < trace.size(); i++)
        {
            var s = trace.get(i);
            if (s.waiting().equals("回收架等待沿途闸门开启"))
            {
                cut = trace.get(i + 1).at() - s.at() - 1;
                fixed.add(s);
                continue;
            }
            fixed.add(new Segment(s.at() - cut, s.phase(), s.carrying(), s.waiting()));
        }
        return fixed;
    }

    private static Segment at(List<Segment> trace, long tick)
    {
        Segment current = trace.get(0);
        for (var s : trace) if (s.at() <= tick) current = s;
        return current;
    }

    /** The rule before R66, as NervAirTransportRuntimeR52 had it. */
    private static List<String> before(List<Segment> trace)
    {
        var lines = new ArrayList<String>();
        var seen = new HashSet<String>();
        long last = Long.MIN_VALUE / 2;
        long end = trace.get(trace.size() - 1).at();
        for (long t = 0; t <= end; t++)
        {
            var s = at(trace, t);
            String note = NervAirTransportRuntimeR52.phaseLabelR52(s.phase()) + " · " + NervAirTransportRuntimeR52.humanWaitingR52(s.waiting());
            if (seen.contains(note)) continue;
            boolean active = s.phase() != Phase.COMPLETE && s.phase() != Phase.CANCELLED;
            if (active && t - last < 30) continue;
            lines.add(note);
            seen.add(note);
            last = t;
        }
        return lines;
    }

    /** The R66 rule, driven tick by tick as the runtime drives it. */
    private static List<String> after(List<Segment> trace)
    {
        var lines = new ArrayList<String>();
        var memory = new TransportReportR66.Memory();
        var said = new HashSet<String>();
        Moment told = Moment.NONE;
        long end = trace.get(trace.size() - 1).at();
        for (long t = 0; t <= end; t++)
        {
            var s = at(trace, t);
            if (s.phase() == Phase.COMPLETE || s.phase() == Phase.CANCELLED) continue;
            var say = TransportReportR66.step(memory, t, s.phase(), s.carrying(), told,
                    NervAirTransportRuntimeR52.humanWaitingR52(s.waiting()), said::contains);
            if (say.moment() != Moment.NONE)
            {
                told = say.moment();
                lines.add(say.moment().name());
            }
            if (say.note() != null)
            {
                said.add(say.note());
                lines.add("wait: " + say.note());
            }
        }
        return lines;
    }

    public static void main(String[] args)
    {
        // Moments only go forward, each once.
        check(TransportReportR66.reached(Moment.NONE, Phase.PREPARE, false) == Moment.NONE, "Waiting on the stand says nothing");
        check(TransportReportR66.reached(Moment.NONE, Phase.FERRY, false) == Moment.DEPART, "Take-off is told");
        check(TransportReportR66.reached(Moment.DEPART, Phase.CLAMP, false) == Moment.NONE, "The pickup is part of the outbound leg");
        check(TransportReportR66.reached(Moment.DEPART, Phase.CLAMP, true) == Moment.NONE, "Righting the Unit under the clamps is no moment");
        check(TransportReportR66.reached(Moment.DEPART, Phase.CRUISE, true) == Moment.LIFTED, "The lift is told");
        check(TransportReportR66.reached(Moment.LIFTED, Phase.PREPARE, true) == Moment.NONE, "A hatch opening on the way says nothing");
        check(TransportReportR66.reached(Moment.LIFTED, Phase.RELEASE, true) == Moment.ARRIVED, "Arrival over the receiver is told");
        check(TransportReportR66.reached(Moment.ARRIVED, Phase.RELEASE, true) == Moment.NONE, "Arrival is told once");
        check(TransportReportR66.reached(Moment.ARRIVED, Phase.RETREAT, false) == Moment.HANDED, "The handover is told");
        check(TransportReportR66.reached(Moment.DEPART, Phase.RETURN, false) == Moment.NONE, "A cancelled pickup flying home is not a handover");
        check(TransportReportR66.reached(Moment.DEPART, Phase.RELEASE, false) == Moment.NONE, "Retracting an empty clamp is not an arrival");
        check(TransportReportR66.reached(Moment.HANDED, Phase.RETURN, false) == Moment.NONE, "The trip home is silent");
        check(TransportReportR66.reached(Moment.NONE, Phase.CRUISE, true) == Moment.LIFTED, "Joining mid-flight hears where the Unit is");

        // A wait goes over the hotbar at once and is put up again while it stands.
        var memory = new TransportReportR66.Memory();
        Set<String> said = new HashSet<>();
        var first = TransportReportR66.step(memory, 0, Phase.RELEASE, true, Moment.ARRIVED, "回收架正在就位，约10秒", said::contains);
        check("回收架正在就位，约10秒".equals(first.bar()) && first.note() == null && !first.chat(), "A short wait stays out of the chat");
        check(TransportReportR66.step(memory, 1, Phase.RELEASE, true, Moment.ARRIVED, "回收架正在就位，约10秒", said::contains).bar() == null, "The same line is not resent every tick");
        check("回收架正在就位，约10秒".equals(TransportReportR66.step(memory, 40, Phase.RELEASE, true, Moment.ARRIVED, "回收架正在就位，约10秒", said::contains).bar()), "It is put up again before it fades");

        // A hold reaches the chat after five seconds, through its ten-tick retries; once.
        memory = new TransportReportR66.Memory();
        String hold = "航路受阻，等待净空。";
        String note = null;
        long noted = -1;
        for (long t = 0; t < 200; t++)
        {
            boolean retrying = t % 10 == 9;
            var say = TransportReportR66.step(memory, t, retrying ? Phase.FERRY : Phase.HOLD, false, Moment.DEPART, retrying ? "" : hold, said::contains);
            if (say.note() != null && note == null)
            {
                note = say.note();
                noted = t;
                said.add(note);
            }
            else check(say.note() == null, "A hold is told once");
        }
        check(hold.equals(note) && noted == TransportReportR66.HOLD_TICKS, "A hold standing five seconds is told then, not before: " + noted);

        // Other waits need fifteen seconds in the same words; a countdown that changes stays over the hotbar.
        memory = new TransportReportR66.Memory();
        said.clear();
        for (long t = 0; t < 600; t++)
        {
            String countdown = "回收架正在就位，约" + (60 - t / 200 * 10) + "秒";
            check(TransportReportR66.step(memory, t, Phase.RELEASE, true, Moment.ARRIVED, countdown, said::contains).note() == null, "A counting wait is not put in the chat");
        }
        memory = new TransportReportR66.Memory();
        boolean told = false;
        for (long t = 0; t <= TransportReportR66.WAIT_TICKS; t++)
            told |= TransportReportR66.step(memory, t, Phase.RELEASE, true, Moment.ARRIVED, "回收架等待沿途闸门开启", said::contains).note() != null;
        check(told, "A wait in the same words for fifteen seconds is told");

        // A wait that asks something of the player is told at once.
        memory = new TransportReportR66.Memory();
        said.clear();
        String asks = "机体上方空间不足，无法起身。请移到开阔处等待吊装。";
        check(asks.equals(TransportReportR66.step(memory, 0, Phase.HOLD, false, Moment.NONE, asks, said::contains).note()), "A request to the player is told at once");

        // The owner's recovery of 12-05: 14 lines before, as his log shows.
        var before = before(RECOVERY_1205);
        check(before.size() == 14, "The old rule gives the log's 14 lines: " + before);
        var after = after(RECOVERY_1205);
        check(after.equals(List.of("DEPART", "LIFTED", "ARRIVED", "wait: 回收架等待沿途闸门开启", "HANDED")), "R66 rule on the old rack timing: " + after);
        var fixed = after(rackFixed(RECOVERY_1205));
        check(fixed.equals(List.of("DEPART", "LIFTED", "ARRIVED", "HANDED")), "R66 rule with the rack fix: " + fixed);
        var dropBefore = before(DELIVERY);
        var dropAfter = after(DELIVERY);
        check(dropBefore.size() == 9, "The old rule on a drop: " + dropBefore);
        check(dropAfter.equals(List.of("DEPART", "LIFTED", "ARRIVED", "HANDED")), "R66 rule on a drop: " + dropAfter);
        System.out.println("TransportReportR66Test: " + checks + " checks passed; one recovery before " + before.size()
                + " lines, after " + after.size() + " (old rack timing) / " + fixed.size() + " (rack fixed); one drop before "
                + dropBefore.size() + ", after " + dropAfter.size() + ".");
    }
}
