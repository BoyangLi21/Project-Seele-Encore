package com.projectseele.client.cockpit;

import com.projectseele.client.cockpit.PlugChatSourceR64.Kind;
import com.projectseele.client.cockpit.PlugChatSourceR64.Line;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * R66: the lines the plug's comms window holds (PilotChatPanelR64 feeds it, PlugDisplayR66 and the flat panel draw
 * it). Pure: lines and milliseconds in, PlugChatLogR66Test drives it without the game.
 * <p>
 * Owner 2026-12-05, "the upper right shows no line at all": the window took a line in only while the pilot looked out
 * of their own eyes, and emptied itself on every frame they did not. The command room speaks during the launch's and
 * the finale's views, which are not the pilot's eyes, so nothing it said reached the window; and what did was gone
 * eight to fourteen seconds later, so a glance at a quiet moment found the window standing by. Now the window keeps
 * what is said while the pilot sits in the plug, whatever the camera, and a line read stays up dimmed.
 */
public final class PlugChatLogR66
{
    /** Messages held at once. */
    public static final int MOST = 5;
    /** Read time: six seconds and a little for every character, between eight and fourteen; kept, dimmed, to 45 s. */
    static final long READ_LEAST = 8000, READ_MOST = 14000, KEPT = 45000;
    /** A line read goes down to this strength over DIMMING milliseconds and stays there. */
    static final float DIM = .42F;
    static final long DIMMING = 600;

    public static final class Entry
    {
        public final Kind kind;
        public final String tag, body;
        public final long born;
        long read, until;

        Entry(Line line, long born, long read, long until)
        {
            this.kind = line.kind(); this.tag = line.tag(); this.body = line.body(); this.born = born; this.read = read; this.until = until;
        }
    }

    private final ArrayDeque<Entry> lines = new ArrayDeque<>();

    /** Whether a line that reaches the chat is taken in: the pilot sits in the plug (the capsule, or a Unit they drive). */
    public static boolean takesIn(boolean seated, boolean firstPerson)
    {
        return seated;
    }

    /** Whether the window keeps what it holds this frame; when not (out of the plug), it is emptied. */
    public static boolean keeps(boolean seated, boolean firstPerson)
    {
        return seated;
    }

    public void add(Line line, long now)
    {
        if (line.body().isEmpty()) return;
        long read = Math.max(READ_LEAST, Math.min(READ_MOST, 6000L + line.body().length() * 80L));
        lines.removeIf(shown -> now >= shown.until);
        // The same words from the same mouth while they are still up: up again at full strength, not repeated.
        for (Entry shown : lines)
            if (shown.kind == line.kind() && shown.tag.equals(line.tag()) && shown.body.equals(line.body()))
            {
                shown.read = now + read;
                shown.until = now + KEPT;
                return;
            }
        lines.addLast(new Entry(line, now, now + read, now + KEPT));
        while (lines.size() > MOST) lines.removeFirst();
    }

    /** What is up now, the oldest first. */
    public List<Entry> current(long now)
    {
        lines.removeIf(shown -> now >= shown.until);
        return new ArrayList<>(lines);
    }

    public void clear()
    {
        lines.clear();
    }

    /** In over a sixth of a second, full while it is read, then dimmed; out over the last second. */
    public static float strength(Entry line, long now)
    {
        float read = now < line.read ? 1 : 1 - (1 - DIM) * clamp((now - line.read) / (float) DIMMING);
        return Math.min(read, Math.min(clamp((now - line.born) / 160F), clamp((line.until - now) / 1000F)));
    }

    /** The line is still being said: the window marks a voice (SOUND ONLY, the level) only then. */
    public static boolean speaking(Entry line, long now)
    {
        return now < line.read;
    }

    /** Its strength is still on the move (coming in, dimming, going): the window is painted again while it is. */
    public static boolean changing(Entry line, long now)
    {
        return now - line.born < 160 || now >= line.read && now - line.read < DIMMING || line.until - now < 1000;
    }

    private static float clamp(float value)
    {
        return Math.max(0, Math.min(1, value));
    }
}
