package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Run with AllChecks: the surface hatch closing under the Unit after the rack took it, and opening again (R66, owner
 * 12-05, found with the rack's gate wait).
 *
 * The owner's log, both recoveries of 12-05 (Unit-01 to exit2): rack READY and "load transferred" at 15:57:51.37 and
 * 16:12:32.82, then a hatch cue (played only when the hatch starts opening from shut) at 15:57:55.33 and 16:12:36.78:
 * 79 ticks later each time, the tick the aircraft finished clearing the receiver and the ground route took the Unit.
 * The saved world gives the surface hatch a 120-tick opening and a 20-tick closing stroke and the four shaft gates
 * 120/180 (ROOT_MECHANICAL_OWNER.json, bank_2_*_lane_1). The retreat corridors carry no gates (ROOT_AIR_TRANSPORT.json),
 * so from its first retreat tick the flight leased none of these doors, the rack had handed them back at READY, and
 * the idle closer in NervAirTransportRuntimeR52.tick shut them until the ground lease.
 *
 * The model drives each door at most one step a tick. Progress is counted in 1/360 of a stroke so every stroke is
 * whole: opening 3 a tick (120 ticks), closing 18 (hatch, 20 ticks) or 2 (shaft gate, 180 ticks). The idle closer's
 * choice is the real AirshaftHoldR65.step, and the doors it leaves to a flight come from the real
 * RecoveryHandoverDoorsR66.holdsOpen, as the runtime asks them.
 */
public final class RecoveryHandoverDoorsR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    static final int FULL = 360, OPEN_STEP = 3;
    static final String HATCH = "bank_2_surface_lane_1";
    /** The first leg of unit1/recovery/2 (ROOT_RUNTIME_DIRECTORY.json), the leg the rack holds at READY. */
    static final List<String> LEG = List.of("bank_2_upper_lane_1", "bank_2_retained_1_lane_1", "bank_2_retained_2_lane_1", "bank_2_retained_3_lane_1", HATCH);
    /** Unit-00's doors of the same bank, for a launch beside the recovery. */
    static final List<String> OTHER_LANE = List.of("bank_2_upper_lane_0", "bank_2_retained_1_lane_0", "bank_2_retained_2_lane_0", "bank_2_retained_3_lane_0", "bank_2_surface_lane_0");
    /** The aircraft clears the receiver and the ground lease is taken this many ticks after READY (the owner's log). */
    static final int RETREAT_TICKS = 79;
    /** The tick a launch's route lets its doors go in the model, well after they are open. */
    static final int LAUNCH_RELEASE = 200;

    private static final class Doors
    {
        final Map<String, Integer> at = new HashMap<>();
        final Map<String, Long> movedAt = new HashMap<>();
        int hatchCues;
        long tick;
        Doors(List<String> ids, int start) { for (String id : ids) at.put(id, start); }
        boolean surface(String id) { return id.startsWith("bank_2_surface_"); }
        /** One step towards the end; true once there (NervAssemblyOwnerR52.gateLeafR54). */
        boolean drive(String id, boolean open)
        {
            int p = at.get(id), goal = open ? FULL : 0;
            if (p != goal && movedAt.getOrDefault(id, -1L) != tick)
            {
                if (open && p == 0 && surface(id)) hatchCues++;
                int step = open ? OPEN_STEP : surface(id) ? 18 : 2;
                p = open ? Math.min(FULL, p + step) : Math.max(0, p - step);
                at.put(id, p);
                movedAt.put(id, tick);
            }
            return p == goal;
        }
    }

    /** One flight as the idle closer reads it: its leased doors, its stage, its rack's stage. */
    private record Flight(Set<String> mechanisms, boolean delivery, String flightStage, String rackStage, List<String> rackLeg) {}

    /** The runtime's set of doors in use: every active flight's lease, plus (R66) its handover doors. */
    private static Set<String> used(List<Flight> flights, boolean r66)
    {
        var used = new HashSet<String>();
        for (var f : flights)
        {
            used.addAll(f.mechanisms());
            if (r66 && RecoveryHandoverDoorsR66.holdsOpen(f.delivery(), f.flightStage(), f.rackStage())) used.addAll(f.rackLeg());
        }
        return used;
    }

    /** The idle closer of NervAirTransportRuntimeR52.tick over the given doors. */
    private static void idleCloser(Doors doors, AirshaftHoldR65 hold, Set<String> used, Set<String> leasedElsewhere)
    {
        for (String id : doors.at.keySet())
        {
            var step = hold.step(id, false, used.contains(id), !leasedElsewhere.contains(id), doors.tick);
            if (step == AirshaftHoldR65.Step.CLOSE) doors.drive(id, false);
        }
    }

    private record Recovery(long groundWait, int lowestHatch, int hatchCues) {}

    /**
     * From READY: the aircraft retreats for RETREAT_TICKS (its first tick still holding the hatch, as unclamp saved
     * it), then the ground route leases the whole leg and drives its doors open together each tick
     * (prepareContinuousRouteR52). groundWait: ticks from the ground lease to every door open.
     */
    private static Recovery recovery(boolean r66, String stageWhileHeld)
    {
        var doors = new Doors(LEG, FULL);
        var hold = new AirshaftHoldR65();
        int lowest = FULL;
        for (long t = 0; t < 1000; t++)
        {
            doors.tick = t;
            boolean ground = t >= RETREAT_TICKS;
            if (ground)
            {
                boolean open = true;
                for (String id : LEG) if (!doors.drive(id, true)) open = false;
                if (open) return new Recovery(t - RETREAT_TICKS, lowest, doors.hatchCues);
            }
            var flight = ground
                    ? new Flight(Set.of(), false, "RETREAT", "READY", LEG)
                    : new Flight(t == 0 ? Set.of(HATCH) : Set.of(), false, stageWhileHeld, "READY", LEG);
            idleCloser(doors, hold, used(List.of(flight), r66), ground ? Set.copyOf(LEG) : Set.of());
            lowest = Math.min(lowest, doors.at.get(HATCH));
        }
        return new Recovery(-1, lowest, doors.hatchCues);
    }

    /**
     * A launch: the departure route holds its doors and opens them, the Unit leaves, the route lets them go at
     * LAUNCH_RELEASE, and the idle closer shuts them. The whole trace, tick by tick, with the given flights about.
     */
    private static List<Map<String, Integer>> launch(boolean r66, List<String> ids, List<Flight> flights)
    {
        var doors = new Doors(ids, 0);
        var hold = new AirshaftHoldR65();
        var trace = new ArrayList<Map<String, Integer>>();
        long release = LAUNCH_RELEASE;
        for (long t = 0; t < 500; t++)
        {
            doors.tick = t;
            boolean held = t < release;
            if (held) for (String id : ids) doors.drive(id, true);
            idleCloser(doors, hold, used(flights, r66), held ? Set.copyOf(ids) : Set.of());
            var tick = new HashMap<>(doors.at);
            tick.put("hatch cues", doors.hatchCues);
            trace.add(tick);
        }
        return trace;
    }

    /** Ticks from the launch letting its doors go to this one standing shut. */
    private static int ticksToShut(List<Map<String, Integer>> trace, int from, String id)
    {
        for (int t = from; t < trace.size(); t++) if (trace.get(t).get(id) == 0) return t - from + 1;
        return -1;
    }

    public static void main(String[] args)
    {
        // The rule: from the rack's READY to the ground hand-off, a rack receiver only.
        check(RecoveryHandoverDoorsR66.holdsOpen(false, "UNCLAMP", "READY"), "The clamps letting go over the ready rack");
        check(RecoveryHandoverDoorsR66.holdsOpen(false, "TRANSFER", "READY"), "The aircraft clearing the receiver");
        check(!RecoveryHandoverDoorsR66.holdsOpen(false, "UNCLAMP", "RAISE"), "A rack still coming up holds its gates by its own lease");
        check(!RecoveryHandoverDoorsR66.holdsOpen(false, "UNCLAMP", ""), "No rack yet");
        check(!RecoveryHandoverDoorsR66.holdsOpen(false, "RETREAT", "READY"), "After the ground lease the doors are the ground route's");
        check(!RecoveryHandoverDoorsR66.holdsOpen(false, "CANCEL", "READY"), "A cancelled flight lets them go");
        check(!RecoveryHandoverDoorsR66.holdsOpen(false, "OUTBOUND", "READY"), "Not on the way out");
        check(!RecoveryHandoverDoorsR66.holdsOpen(true, "TRANSFER", "READY"), "A drop has no rack");

        // Before: the hatch shuts under the Unit and opens again for the ground route, as the owner's log shows.
        var before = recovery(false, "TRANSFER");
        check(before.lowestHatch() == 0, "Before: the idle closer shut the hatch during the retreat");
        check(before.hatchCues() == 1, "Before: the hatch cue again when the ground route opened it (the log's second cue)");
        check(before.groundWait() == FULL / OPEN_STEP - 1, "Before: the ground route waits one whole opening stroke: " + before.groundWait());

        // R66: the doors stand open through the hand-off; the ground route finds them open.
        var after = recovery(true, "TRANSFER");
        check(after.lowestHatch() == FULL, "R66: the hatch never moves after READY");
        check(after.hatchCues() == 0, "R66: no second hatch cue");
        check(after.groundWait() == 0, "R66: the ground route goes on the tick it takes the lease: " + after.groundWait());
        // The same while the clamps still let go over the ready rack; a hold keeps either stage.
        check(recovery(true, "UNCLAMP").groundWait() == 0, "R66: also while the clamps let go");

        // A launch closes its hatch and gates exactly as before: with no flight about, beside a recovery still on its
        // way, beside a drop, and beside Unit-01's recovery mid-handover when Unit-00 launches from the next lane.
        var flightsAbout = List.of(
                List.<Flight>of(),
                List.of(new Flight(Set.of(), false, "OUTBOUND", "", LEG)),
                List.of(new Flight(Set.of(), false, "UNCLAMP", "RAISE", LEG)),
                List.of(new Flight(Set.of(), true, "TRANSFER", "READY", List.of())));
        for (var flights : flightsAbout)
        {
            var old = launch(false, LEG, flights);
            check(old.equals(launch(true, LEG, flights)), "A launch's doors move tick for tick as before with " + flights);
            check(ticksToShut(old, LAUNCH_RELEASE, HATCH) == 20 && ticksToShut(old, LAUNCH_RELEASE, "bank_2_upper_lane_1") == 180, "After a launch the hatch shuts in 20 ticks and a shaft gate in 180");
        }
        var beside = List.of(new Flight(Set.of(), false, "TRANSFER", "READY", LEG));
        check(launch(false, OTHER_LANE, beside).equals(launch(true, OTHER_LANE, beside)), "Another lane's launch is untouched by a recovery mid-handover");

        System.out.println("RecoveryHandoverDoorsR66Test: " + checks + " checks passed; ground route waits for the doors after the hand-off: before "
                + before.groundWait() + " ticks (hatch shut under the Unit, reopened with a second cue), after " + after.groundWait() + ".");
    }
}
