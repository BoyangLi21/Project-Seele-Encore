package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * R66: the order in which the radio speaks to one player (PlugCommsR66 keeps one per listener). Lines wait their
 * turn: the most urgent first, in the order offered within the same urgency (so the lines of one exchange keep their
 * order); after any line the radio is quiet long enough to read it, whoever spoke (another system's line counts:
 * {@link #heard}); a critical line cuts in sooner. A line nobody got to in time is dropped, not said late; the same
 * words are not said again within a few minutes; a new step of a sequence drops what is left of the step before
 * (its group); in a hot fight the chatter is not taken at all and the rest waits longer.
 * <p>
 * Pure: ticks in, payloads out (PlugCommsQueueR66Test).
 */
public final class PlugCommsQueueR66<T>
{
    public enum Priority
    {
        LOW(200), NORMAL(160), HIGH(150), CRITICAL(100);

        /** Ticks a line of this urgency may wait before it is no longer worth saying. */
        public final int life;
        Priority(int life) { this.life = life; }
    }

    /** The quiet after a line: so many ticks and a few for every character, within LEAST..MOST. */
    static final int GAP_LEAST = 50, GAP_MOST = 120, GAP_PER_SIGN = 3;
    /** How soon after the last line a critical one may cut in. */
    static final int CUT_IN = 24;
    /** The same words are not said again within three minutes. */
    static final int REPEAT = 3600;
    /** Lines waiting at once; past it the least urgent, oldest go. */
    static final int MOST = 6;

    private record Entry<T>(String key, String group, Priority priority, T payload, int length, long born, long expires, long order) {}

    private final List<Entry<T>> waiting = new ArrayList<>();
    private final Map<String, Long> said = new HashMap<>();
    private long lastSpoke = Long.MIN_VALUE / 4, hotUntil = Long.MIN_VALUE / 4, order;
    private int lastLength;

    /**
     * Offers a line.
     *
     * @param key       the words (with whom they concern): the same key is not said twice within REPEAT
     * @param group     the sequence step it belongs to, or null
     * @param supersede drop what still waits of this group (the first line of a later step of the same sequence)
     * @param length    its length in characters, for the quiet after it
     * @param life      ticks it may wait; 0 for its urgency's own
     * @return whether it waits now
     */
    public boolean offer(String key, String group, boolean supersede, Priority priority, T payload, int length, long now, int life)
    {
        if (supersede && group != null) waiting.removeIf(entry -> group.equals(entry.group));
        Long before = said.get(key);
        if (before != null && now - before < REPEAT) return false;
        for (Entry<T> entry : waiting) if (entry.key.equals(key)) return false;
        if (priority == Priority.LOW && hot(now)) return false;
        waiting.add(new Entry<>(key, group, priority, payload, Math.max(0, length), now, now + (life > 0 ? life : priority.life), order++));
        while (waiting.size() > MOST)
        {
            Entry<T> least = waiting.get(0);
            for (Entry<T> entry : waiting)
                if (entry.priority.ordinal() < least.priority.ordinal() || entry.priority == least.priority && entry.order < least.order) least = entry;
            waiting.remove(least);
        }
        return waiting.stream().anyMatch(entry -> entry.key.equals(key));
    }

    /** The next line to say now, or null while the radio is to stay quiet or nothing waits. */
    public T poll(long now)
    {
        waiting.removeIf(entry -> now > entry.expires);
        if (waiting.isEmpty()) return null;
        Entry<T> best = waiting.get(0);
        for (Entry<T> entry : waiting)
            if (entry.priority.ordinal() > best.priority.ordinal() || entry.priority == best.priority && entry.order < best.order) best = entry;
        long quiet = now - lastSpoke;
        int gap = gap(lastLength);
        if (hot(now) && best.priority.ordinal() <= Priority.NORMAL.ordinal()) gap = gap * 3 / 2;
        if (quiet < (best.priority == Priority.CRITICAL ? Math.min(CUT_IN, gap) : gap)) return null;
        waiting.remove(best);
        said.put(best.key, now);
        lastSpoke = now;
        lastLength = best.length;
        if (said.size() > 256) said.values().removeIf(at -> now - at >= REPEAT);
        return best.payload;
    }

    /** Somebody else spoke to this player just now (another system's line): the queue keeps its quiet after it. */
    public void heard(long now, int length)
    {
        if (now >= lastSpoke) { lastSpoke = now; lastLength = Math.max(0, length); }
    }

    /** The fight is hot until then: no chatter is taken, and the rest waits half as long again. */
    public void keepHot(long until)
    {
        hotUntil = Math.max(hotUntil, until);
    }

    public boolean hot(long now)
    {
        return now < hotUntil;
    }

    public boolean idle()
    {
        return waiting.isEmpty();
    }

    /** Ticks since anything was said to this player. */
    public long quiet(long now)
    {
        return now - lastSpoke;
    }

    static int gap(int length)
    {
        return Math.max(GAP_LEAST, Math.min(GAP_MOST, 30 + length * GAP_PER_SIGN));
    }
}
