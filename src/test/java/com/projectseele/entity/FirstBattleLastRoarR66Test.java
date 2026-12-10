package com.projectseele.entity;

/** Run with AllChecks: Unit-01's last roar lies between the blast and the pilot getting the Unit back (R66). */
public final class FirstBattleLastRoarR66Test
{
    private static void check(boolean value, String why)
    {
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        // Reading a beat loads the shipped clip, which throws unless its length is DURATION_TICKS.
        float from = FirstBattleClip.beat("last_roar"), to = FirstBattleClip.beat("last_roar_end");
        float back = FirstBattleClip.RETURN_TICK / 20F;
        check(FirstBattleClip.beatTick("death") == FirstBattleClip.DEATH_TICK, "The Angel dies when it did");
        // 22.8 s: the right foot is down and Unit-01 stands.
        check(from > 22.8F && to > from + 1 && to < back, "Standing, it roars for over a second before the return: " + from + " to " + to + ", return " + back);
        check(FirstBattleClip.lastRoar(14.6F) == 0 && FirstBattleClip.lastRoar(22.8F) == 0, "The jaw's other beats are left alone");
        check(FirstBattleClip.lastRoar(from + .15F) == 1 && FirstBattleClip.lastRoar(to) == 1, "The jaw is wide open through the roar");
        check(FirstBattleClip.lastRoar(to + .36F) == 0 && FirstBattleClip.lastRoar(FirstBattleClip.DURATION_TICKS / 20F) == 0, "And closed after it");
        check(FirstBattleClip.roarJaw(5, -1, -1) == 0, "A clip without the beat has no last roar");
        System.out.println("FirstBattleLastRoarR66Test: last roar " + from + " to " + to + " s, return " + back + " s");
    }
}
