package com.projectseele.entity;

/** Run with AllChecks: the battery lasts five minutes whatever the Unit does, charges in five seconds, and boarding (R66). */
public final class PowerDrainR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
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
        // Owner 2026-12-02: five minutes is five minutes; running, fighting and the A.T. Field cost nothing more.
        check(UmbilicalRulesR66.drain(false) == 1, "Every tick costs 1, whatever the Unit does");
        check(UmbilicalRulesR66.drain(true) == 0, "Berserk, no pilot, the Dogma climb or the lance draw: no drain");
        check(run(capacity, UmbilicalRulesR66.drain(false)) == 300, "6000 lasts 300 s");
        check(UmbilicalRulesR66.secondsLeft(capacity, 1) == 300, "The countdown reads 5:00");
        String unit = read("src/main/java/com/projectseele/entity/EvaUmbilicalR66.java");
        check(unit.contains("int cost = UmbilicalRulesR66.drain(frozen);"), "The Unit's drain asks only whether it is frozen");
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
    private static String read(String path)
    {
        try { return java.nio.file.Files.readString(java.nio.file.Path.of(path), java.nio.charset.StandardCharsets.UTF_8); }
        catch (java.io.IOException e) { throw new AssertionError(e); }
    }
}
