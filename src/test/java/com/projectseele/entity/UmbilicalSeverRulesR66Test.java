package com.projectseele.entity;

/** Run with AllChecks: which hits cut the umbilical (R66). */
public final class UmbilicalSeverRulesR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean cut(float damage, boolean attacker, double toPlug, double rearAngle)
    {
        return UmbilicalRulesR66.severs(300, damage, attacker, toPlug, rearAngle, UmbilicalRulesR66.SEVER_HIT, UmbilicalRulesR66.SEVER_REAR_HIT);
    }

    public static void main(String[] args)
    {
        double far = Double.MAX_VALUE;
        // Damage nobody dealt: a fall, drowning, a wall at the head, cramming. However large, it never cuts.
        for (float damage : new float[] {1, 30, 80, 299})
        {
            check(!cut(damage, false, far, 180), "Unattributed damage " + damage + " never cuts");
            check(!cut(damage, false, 1, 0), "Not even right at the plug: " + damage);
        }
        // A hit the A.T. Field took whole leaves nothing on the hull.
        check(!cut(0, true, 1, 0), "A hit the field absorbed never cuts");
        // One heavy hit: a quarter of 300 is 75.
        check(cut(75, true, far, 180), "A 25 % hit cuts from the front");
        check(cut(120, true, far, 180), "Ramiel-class 120 cuts");
        check(!cut(74, true, far, 180), "Just under 25 % from the front does not");
        check(!cut(20, true, far, 180), "A mob's 20 from the front does not (it did before R66)");
        // A rear hit near the plug: 8 % of 300 is 24.
        check(cut(24, true, 5, 30), "8 % landing near the plug from behind cuts");
        check(cut(24, true, 8, 60), "At the edge of the rear cone and range it still cuts");
        check(!cut(24, true, 5, 150), "The same hit from the front does not");
        check(!cut(24, true, 5, 61), "Just outside the 120 deg rear cone does not");
        check(!cut(24, true, 9, 30), "Behind but nine blocks from the plug does not");
        check(!cut(23, true, 2, 0), "Under 8 % does not, even on the plug");
        check(!cut(1, true, 0, 0), "A scratch on the plug does not");
        System.out.println("UmbilicalSeverRulesR66Test: " + checks + " checks passed.");
    }
}
