package com.projectseele.client.map;

import com.projectseele.client.map.MagiPictureR66.Sector;
import com.projectseele.client.map.MagiPictureR66.Tone;
import com.projectseele.world.MagiR66;
import java.util.ArrayList;
import java.util.List;

/**
 * R66: how the MAGI screen's votes come in over time. A new motion clears the ring; the computers then flash and stamp
 * their votes one after another, the count following; with the last one in, an approval lights the ring up together and
 * a refusal turns the screen red three times. A single vote that changes later is stamped alone. Readings that change
 * without changing a vote are simply shown.
 * <p>
 * No flashes come faster than 2.5 a second: stamps stand GAP apart whatever the state does, and the red ones RED.
 * Times are milliseconds. Pure: MagiR66Test runs it.
 */
public final class MagiStageR66
{
    public static final long FIRST = 150, GAP = 400, STAMP = 140, FLASH = 320, DECIDE = 300, LIT = 800, RED = 400;
    public static final int RED_FLASHES = 3;

    private MagiR66.State state;
    private final long[] stampAt = new long[MagiR66.COMPUTERS.length];
    /** What each sector shows until its stamp (null: not voted yet on this motion). */
    private final MagiR66.Vote[] before = new MagiR66.Vote[MagiR66.COMPUTERS.length];
    /** When the result is shown, and the one shown until then (null: none on this motion). */
    private long decideAt;
    private MagiR66.Result resultBefore;
    private boolean staged;

    public MagiR66.State state()
    {
        return state;
    }

    public void clear()
    {
        state = null;
    }

    /** The state as it stands, nothing coming in: for someone who has just walked in. */
    public void settle(MagiR66.State value)
    {
        state = value;
        java.util.Arrays.fill(stampAt, Long.MIN_VALUE / 2);
        decideAt = Long.MIN_VALUE / 2;
        staged = false;
    }

    /** The whole vote from an empty ring. */
    public void play(MagiR66.State value, long now)
    {
        state = null;
        receive(value, now, true);
    }

    public void receive(MagiR66.State value, long now)
    {
        if (state == null) settle(value);
        else receive(value, now, !value.same(state));
    }

    private void receive(MagiR66.State value, long now, boolean fresh)
    {
        MagiR66.Result shown = fresh ? null : now >= decideAt ? state.result() : resultBefore;
        // Votes still to come keep their turn, and a new one waits for them.
        long next = now + FIRST;
        for (int i = 0; i < stampAt.length; i++) next = Math.max(next, stampAt[i] + GAP);
        boolean changed = false;
        for (int i = 0; i < stampAt.length; i++)
        {
            MagiR66.Vote vote = value.computers().get(i).vote();
            if (!fresh && vote == state.computers().get(i).vote()) continue;
            if (fresh || now >= stampAt[i])
            {
                before[i] = fresh ? null : state.computers().get(i).vote();
                stampAt[i] = next;
                next += GAP;
            }
            changed = true;
        }
        if (changed)
        {
            long last = now;
            for (long at : stampAt) last = Math.max(last, at);
            resultBefore = shown;
            decideAt = last + DECIDE;
            staged = true;
        }
        state = value;
    }

    /** Something is still coming in or fading: the picture changes by itself. */
    public boolean moving(long now)
    {
        return state != null && staged && now < decideAt + Math.max(LIT, RED * RED_FLASHES) + 50;
    }

    public MagiPictureR66 picture(long now)
    {
        List<Sector> sectors = new ArrayList<>();
        int votes = 0;
        for (int i = 0; i < stampAt.length; i++)
        {
            MagiR66.Computer c = state.computers().get(i);
            long age = now - stampAt[i];
            MagiR66.Vote vote = age >= 0 ? c.vote() : before[i];
            if (vote == MagiR66.Vote.OK) votes++;
            sectors.add(new Sector(MagiR66.COMPUTERS[i], vote == null ? Tone.WAIT : Tone.of(vote), vote == null ? "" : word(vote),
                    c.reads() + " " + c.value(), fade(age, STAMP), fade(age, FLASH)));
        }
        long decided = now - decideAt;
        MagiR66.Result result = decided >= 0 ? state.result() : resultBefore == null ? MagiR66.Result.WAIT : resultBefore;
        boolean news = staged && decided >= 0 && result != resultBefore;
        boolean refused = result == MagiR66.Result.REFUSED;
        boolean alarm = news && refused && decided < RED * RED_FLASHES && decided % RED < RED / 2;
        float lit = news && (result == MagiR66.Result.GO || result == MagiR66.Result.NORMAL || result == MagiR66.Result.ANGEL) ? fade(decided, LIT) : 0;
        return new MagiPictureR66(state.title(), state.headline(), state.done() / (float) MagiR66.TICKS, tone(result), List.copyOf(sectors), votes,
                word(result), english(result), state.rows(), lit, alarm);
    }

    /** 1 at age 0, falling to 0 at {@code length}; 0 before and after. */
    private static float fade(long age, long length)
    {
        return age < 0 || age >= length ? 0 : 1 - age / (float) length;
    }

    static Tone tone(MagiR66.Result result)
    {
        return switch (result)
        {
            case NORMAL, GO -> Tone.OK;
            case ANGEL, REFUSED -> Tone.NO;
            case ALERT, WAIT -> Tone.WAIT;
        };
    }

    static String word(MagiR66.Vote vote)
    {
        return vote == MagiR66.Vote.OK ? "承認" : vote == MagiR66.Vote.NO ? "否定" : "審議";
    }

    static String word(MagiR66.Result result)
    {
        return switch (result)
        {
            case NORMAL -> "正常";
            case ALERT -> "警戒";
            case ANGEL -> "使徒";
            case GO -> "可決";
            case WAIT -> "審議中";
            case REFUSED -> "否決";
        };
    }

    static String english(MagiR66.Result result)
    {
        return switch (result)
        {
            case NORMAL -> "NORMAL";
            case ALERT -> "ALERT";
            case ANGEL -> "ANGEL";
            case GO -> "GO";
            case WAIT, REFUSED -> "HOLD";
        };
    }
}
