package com.projectseele.world;

import com.projectseele.world.PlugCommsQueueR66.Priority;

import java.util.ArrayList;
import java.util.List;

/**
 * Run with AllChecks (R66): the order the plug's radio speaks in. The most urgent first and an exchange in its own
 * order; a quiet long enough to read after every line, also after another system's; a critical line cuts in; stale
 * lines are dropped, not said late; the same words not twice in a few minutes; a later launch step drops what is left
 * of the step before; and a fight that offers a line on every blow says a handful, not a flood.
 */
public final class PlugCommsQueueR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** Runs the queue from {@code from} to {@code to}, collecting what is said and when. */
    private static List<String> run(PlugCommsQueueR66<String> queue, long from, long to, List<Long> when)
    {
        List<String> said = new ArrayList<>();
        for (long t = from; t <= to; t++)
        {
            String line = queue.poll(t);
            if (line != null) { said.add(line); if (when != null) when.add(t); }
        }
        return said;
    }

    public static void main(String[] args)
    {
        // An exchange keeps its order; a more urgent line goes ahead of it.
        var queue = new PlugCommsQueueR66<String>();
        queue.offer("a", null, false, Priority.NORMAL, "a", 10, 0, 0);
        queue.offer("b", null, false, Priority.NORMAL, "b", 10, 0, 400);
        queue.offer("c", null, false, Priority.HIGH, "c", 10, 0, 0);
        List<Long> when = new ArrayList<>();
        var said = run(queue, 0, 600, when);
        check(said.equals(List.of("c", "a", "b")), "the urgent line first, then the exchange in order: " + said);
        for (int i = 1; i < when.size(); i++)
            check(when.get(i) - when.get(i - 1) >= PlugCommsQueueR66.GAP_LEAST, "a quiet to read every line in (" + when + ")");

        // Another system's line keeps the quiet too; a critical line cuts in sooner.
        queue = new PlugCommsQueueR66<>();
        queue.heard(100, 30);
        queue.offer("n", null, false, Priority.NORMAL, "n", 10, 100, 0);
        queue.offer("x", null, false, Priority.CRITICAL, "x", 10, 100, 0);
        when.clear();
        said = run(queue, 100, 400, when);
        check(said.get(0).equals("x") && when.get(0) - 100 == PlugCommsQueueR66.CUT_IN, "a critical line cuts in after " + PlugCommsQueueR66.CUT_IN + " ticks: " + when);
        check(said.get(1).equals("n") && when.get(1) - 100 >= PlugCommsQueueR66.GAP_LEAST, "the rest waits the quiet after another system's line");

        // A line nobody got to in time is dropped.
        queue = new PlugCommsQueueR66<>();
        queue.heard(0, 200);
        queue.offer("late", null, false, Priority.LOW, "late", 10, 0, 40);
        check(run(queue, 0, 400, null).isEmpty(), "a line past its life is dropped, not said late");

        // The same words are not said twice within REPEAT.
        queue = new PlugCommsQueueR66<>();
        queue.offer("same", null, false, Priority.NORMAL, "same", 10, 0, 0);
        run(queue, 0, 200, null);
        check(!queue.offer("same", null, false, Priority.NORMAL, "same", 10, 300, 0), "the same words are refused within a few minutes");
        check(queue.offer("same", null, false, Priority.NORMAL, "same", 10, PlugCommsQueueR66.REPEAT + 10, 0), "and taken again after them");

        // A later step of a sequence drops what is left of the earlier one (the launch over "ready").
        queue = new PlugCommsQueueR66<>();
        queue.heard(0, 200);
        queue.offer("ready.0", "flow@1", true, Priority.NORMAL, "ready.0", 10, 0, 0);
        queue.offer("ready.1", "flow@1", true, Priority.NORMAL, "ready.1", 10, 0, 0);
        queue.offer("launch.0", "flow@1", true, Priority.HIGH, "launch.0", 10, 5, 0);
        said = run(queue, 5, 400, null);
        check(said.equals(List.of("launch.0")), "the launch drops what the ready step had left: " + said);

        // A hot fight: no chatter, and a line offered on every blow says a handful in thirty seconds.
        queue = new PlugCommsQueueR66<>();
        queue.keepHot(1000);
        check(!queue.offer("chat", null, false, Priority.LOW, "chat", 10, 0, 0), "no chatter in a hot fight");
        said = new ArrayList<>();
        for (long t = 0; t < 600; t++)
        {
            if (t % 10 == 0) queue.offer("blow" + t, null, false, Priority.NORMAL, "blow" + t, 16, t, 0);
            String line = queue.poll(t);
            if (line != null) said.add(line);
        }
        check(said.size() <= 8, "a blow every half second says " + said.size() + " lines in thirty seconds, not a flood");
        check(!said.isEmpty(), "but the fight is not silent");

        // Never more than MOST waiting: the least urgent, oldest go first.
        queue = new PlugCommsQueueR66<>();
        queue.heard(0, 200);
        queue.offer("keep", null, false, Priority.HIGH, "keep", 10, 0, 0);
        for (int i = 0; i < 12; i++) queue.offer("n" + i, null, false, Priority.NORMAL, "n" + i, 10, 0, 2000);
        said = run(queue, 0, 3000, null);
        check(said.size() == PlugCommsQueueR66.MOST && said.get(0).equals("keep"), "the queue holds at most " + PlugCommsQueueR66.MOST + ", the urgent kept: " + said);
        check(said.get(1).equals("n" + (12 - PlugCommsQueueR66.MOST + 1)), "the oldest of the same urgency went first: " + said);
        System.out.println("Plug comms queue: " + checks + " checks");
    }
}
