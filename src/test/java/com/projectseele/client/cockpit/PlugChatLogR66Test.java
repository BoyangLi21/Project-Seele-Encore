package com.projectseele.client.cockpit;

import com.projectseele.client.cockpit.PlugChatSourceR64.Kind;
import com.projectseele.client.cockpit.PlugChatSourceR64.Line;
import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Throttle;

import java.util.List;

/**
 * Run with AllChecks (R66, owner 2026-12-05: "the upper right of the first person is broken, it shows no line at
 * all"). The plug's comms window as the owner met it, step by step:
 * <ul>
 * <li>a line said while the pilot looks from outside (third person, the launch's or the finale's camera) is still
 *     on the window when they look out of their own eyes again; leaving the plug empties it;</li>
 * <li>a line stays readable (dimmed) after its read time, so a glance at a quiet moment does not find the window
 *     standing by; only a line still being said marks a voice;</li>
 * <li>the comms window is painted even when the power and Unit windows (ahead of it) change every frame, at the low
 *     frame rates of a launch into the city: two windows a frame, the one that waited longest first.</li>
 * </ul>
 */
public final class PlugChatLogR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        Line misato = new Line(Kind.PERSON, "葛城美里", "目标确认消失。原地待命，检查电源和机体状态，我们马上去接你。");
        Line maya = new Line(Kind.PERSON, "伊吹摩耶", "电缆余量不多！再走插头会被拉脱！");

        // A line said while the pilot, seated, looks from outside; then they look out of their own eyes.
        PlugChatLogR66 log = new PlugChatLogR66();
        long t = 1_000_000;
        if (PlugChatLogR66.takesIn(true, false)) log.add(maya, t);
        if (!PlugChatLogR66.keeps(true, false)) log.clear();
        t += 2000;
        if (!PlugChatLogR66.keeps(true, true)) log.clear();
        check(log.current(t).size() == 1, "a line said while the seated pilot looked from outside is on the window once they look out of their own eyes");
        if (!PlugChatLogR66.keeps(false, false)) log.clear();
        check(log.current(t).isEmpty(), "out of the plug the window keeps nothing");
        check(!PlugChatLogR66.takesIn(false, true), "nothing is taken in out of the plug");

        // A line read and left alone: still there, dimmed, twenty seconds on; gone at the end; a voice only while said.
        log = new PlugChatLogR66();
        t = 5_000_000;
        log.add(misato, t);
        var entry = log.current(t).get(0);
        check(PlugChatLogR66.speaking(entry, t + 1000), "a fresh line is being said");
        check(PlugChatLogR66.strength(entry, t + 4000) > .99F, "a line is at full strength while it is read");
        List<PlugChatLogR66.Entry> later = log.current(t + 20_000);
        check(later.size() == 1, "twenty seconds on the line is still on the window");
        float dim = PlugChatLogR66.strength(later.get(0), t + 20_000);
        check(dim > .3F && dim < .6F, "a line read stays dimmed (" + dim + ")");
        check(!PlugChatLogR66.speaking(later.get(0), t + 20_000), "a line read no longer marks a voice");
        check(!PlugChatLogR66.changing(later.get(0), t + 20_000), "a dimmed line does not keep the window repainting");
        check(log.current(t + PlugChatLogR66.KEPT + 1).isEmpty(), "a line leaves at the end of its keeping");
        // Said again while up: up again at full strength, not twice.
        log.add(misato, t + 25_000);
        var again = log.current(t + 26_000);
        check(again.size() == 1 && PlugChatLogR66.strength(again.get(0), t + 26_000) > .99F, "the same words again lift the line, once");
        for (int i = 0; i < 9; i++) log.add(new Line(Kind.COMMAND, "指挥", "第" + i + "行"), t + 30_000 + i);
        check(log.current(t + 31_000).size() == PlugChatLogR66.MOST, "the window holds at most " + PlugChatLogR66.MOST + " lines");

        // The painting: the power and the Unit change every frame (the synchronisation's figure, the cable paid out).
        for (long frame : new long[]{40, 80, 125, 200, 330})
        {
            Throttle[] throttles = new Throttle[PlugDisplayLayoutR66.COUNT];
            int[] keys = new int[PlugDisplayLayoutR66.COUNT];
            for (int i = 0; i < throttles.length; i++) throttles[i] = new Throttle(100, 125);
            long now = 10_000;
            int saidAt = -1, paintedAt = -1;
            for (int f = 0; f < 60 && paintedAt < 0; f++, now += frame)
            {
                keys[PlugDisplayLayoutR66.POWER]++;
                keys[PlugDisplayLayoutR66.UNIT]++;
                if (f == 12) { keys[PlugDisplayLayoutR66.COMMS]++; saidAt = f; }
                boolean[] due = new boolean[keys.length];
                long[] last = new long[keys.length];
                for (int id = 0; id < keys.length; id++)
                {
                    due[id] = throttles[id].due(now, keys[id], false);
                    last[id] = throttles[id].last();
                }
                for (int id : PlugDisplayLayoutR66.turns(due, last, 2))
                {
                    throttles[id].painted(now, keys[id]);
                    if (id == PlugDisplayLayoutR66.COMMS && saidAt >= 0) paintedAt = f;
                }
            }
            check(paintedAt >= 0 && paintedAt - saidAt <= 2,
                    "at a frame every " + frame + " ms a new line is painted on the comms window within two frames (it was " + (paintedAt < 0 ? "never" : paintedAt - saidAt + " frames") + ")");
        }
        System.out.println("Plug comms log: " + checks + " checks");
    }
}
