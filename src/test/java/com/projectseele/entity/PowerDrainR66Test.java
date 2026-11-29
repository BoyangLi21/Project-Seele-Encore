package com.projectseele.entity;

/** Run with AllChecks: the battery drains by what the Unit does, charges in five seconds, and boarding (R66). */
public final class PowerDrainR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static int drain(boolean sprint, boolean field, boolean melee, boolean gun)
    {
        return UmbilicalRulesR66.drain(false, sprint, field, melee, gun, UmbilicalRulesR66.FULL_COMBAT_DRAIN);
    }

    /** Seconds a full battery lasts when every tick costs the same. */
    private static double run(int capacity, int costPerTick)
    {
        int energy = capacity, ticks = 0;
        while (energy > 0 && ticks < 1_000_000)
        {
            energy -= costPerTick;
            ticks++;
        }
        return ticks / 20.0;
    }

    public static void main(String[] args)
    {
        int capacity = 6000;
        // Table 4.5.
        check(drain(false, false, false, false) == 1, "Economy (standing, walking) costs 1");
        check(drain(true, false, false, false) == 2, "Sprint or dash +1");
        check(drain(false, true, false, false) == 2, "A.T. Field up +1");
        check(drain(false, false, true, false) == 3, "Melee, knife or smash +2");
        check(drain(false, false, false, true) == 2, "Charging or firing a gun +1");
        check(drain(true, true, true, false) == 5, "Sprinting into a blow with the field up: 5");
        check(drain(true, true, true, true) == 5, "Everything at once is capped at 5 (it would be 6)");
        check(UmbilicalRulesR66.drain(false, true, true, true, true, 10) == 6, "A higher cap lets the weights add up");
        check(UmbilicalRulesR66.drain(false, true, true, true, true, 1) == 1, "A cap of 1 is the flat drain before R66");
        check(UmbilicalRulesR66.drain(true, true, true, true, true, 5) == 0, "Berserk, no pilot, the Dogma climb or the lance draw: no drain");

        check(run(capacity, drain(false, false, false, false)) == 300, "6000 at economy lasts 300 s");
        check(run(capacity, drain(true, true, true, true)) == 60, "6000 at full combat lasts 60 s");
        check(UmbilicalRulesR66.secondsLeft(capacity, 1) == 300, "The countdown at economy reads 5:00");
        check(UmbilicalRulesR66.secondsLeft(capacity, 5) == 60, "and at full combat 1:00");
        check(UmbilicalRulesR66.secondsLeft(capacity, 0) == 300, "A frozen drain never reads longer than economy");

        // The countdown follows a three-second average: it drops as the pilot goes all out, and recovers.
        var window = new UmbilicalRulesR66.DrainWindow();
        check(window.mean() == 1, "A fresh window reads economy");
        for (int t = 0; t < UmbilicalRulesR66.DRAIN_WINDOW; t++) window.add(5);
        check(window.mean() == 5, "Three seconds all out read 5 a tick");
        check(Math.abs(UmbilicalRulesR66.secondsLeft(3000, window.mean()) - 30) < 1e-4, "Half a battery all out: 30 s");
        for (int t = 0; t < UmbilicalRulesR66.DRAIN_WINDOW / 2; t++) window.add(1);
        check(window.mean() == 3, "Halfway back to economy after a second and a half");
        for (int t = 0; t < UmbilicalRulesR66.DRAIN_WINDOW; t++) window.add(1);
        check(window.mean() == 1 && window.sum() == UmbilicalRulesR66.DRAIN_WINDOW, "Three seconds later it is economy again");

        // Recharge: empty to full in five seconds on the cable or the rack.
        int perTick = UmbilicalRulesR66.rechargePerTick(capacity, UmbilicalRulesR66.RECHARGE_SECONDS);
        check(perTick == 60, "60 a tick");
        check(Math.ceil(capacity / (double) perTick) / 20 == 5, "Empty to full in 5 s");
        check(UmbilicalRulesR66.rechargePerTick(capacity, 20) == 15, "A 20-second recharge would be 15 a tick");
        check(UmbilicalRulesR66.rechargePerTick(200, 120) == 1, "Never less than 1 a tick");

        // Boarding: only a battery no cage, rack or earlier boarding has set starts full.
        check(UmbilicalRulesR66.boardingBattery(0, capacity, false) == capacity, "The cage zeroes it, boarding there fills it");
        check(UmbilicalRulesR66.boardingBattery(1234, capacity, true) == 1234, "Boarding again in the field keeps what is left");
        check(UmbilicalRulesR66.boardingBattery(0, capacity, true) == 0, "A Unit at 0 stays at 0");
        check(UmbilicalRulesR66.boardingBattery(9000, capacity, true) == capacity, "Never above the capacity");
        System.out.println("PowerDrainR66Test: " + checks + " checks passed.");
    }
}
