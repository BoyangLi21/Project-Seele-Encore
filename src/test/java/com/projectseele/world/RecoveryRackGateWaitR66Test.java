package com.projectseele.world;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Run with AllChecks: why the recovery rack waited after the hatch had opened (R66, owner 12-05 "我肉眼可见闸门一下子就开了，
 * 回收架还有很久才能上来").
 *
 * Unit-01's rack waits under the exit2 surface hatch. Before it rises it opens every gate of the leg it will next take,
 * the incline down to bank 2: the surface hatch and four shaft gates far below it (upper, retained 1-3, y -949 to -52).
 * The saved world gives each a 120-tick opening stroke (ROOT_MECHANICAL_OWNER.json, bank_2_*_lane_1); a gate advances
 * once per tick. The aircraft opens the surface hatch itself on arrival; the rack only started on its gates once that
 * hatch was open, and it drove them one at a time. The owner's log of 12-05 shows the result: the hatch cue at
 * 16:11:59.03, the rack's first wait at 16:12:05.01 and its rise starting at 16:12:28.78 (stage MOVE logged 80 ticks
 * later at 16:12:32.78): about 475 ticks after the hatch was open.
 */
public final class RecoveryRackGateWaitR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    static final int STROKE = 120;
    static final String HATCH = "bank_2_surface_lane_1";
    static final List<String> LEG = List.of("bank_2_upper_lane_1", "bank_2_retained_1_lane_1", "bank_2_retained_2_lane_1", "bank_2_retained_3_lane_1", HATCH);

    /** Each gate steps once per tick at most, however many callers drive it (NervAssemblyOwnerR52.gateLeafR54). */
    private static final class Gates
    {
        final Map<String, Integer> step = new HashMap<>();
        final Map<String, Long> movedAt = new HashMap<>();
        final Set<String> blocked;
        long tick;
        Gates(Set<String> blocked) { this.blocked = blocked; }
        boolean drive(String id)
        {
            int at = step.getOrDefault(id, 0);
            if (at < STROKE && !blocked.contains(id) && movedAt.getOrDefault(id, -1L) != tick)
            {
                step.put(id, ++at);
                movedAt.put(id, tick);
            }
            return at >= STROKE;
        }
    }

    /** The gate loop before R66: it returned at the first gate not yet open. */
    private static boolean oneAtATime(List<String> ids, Predicate<String> gate)
    {
        for (String id : ids) if (!gate.test(id)) return false;
        return true;
    }

    private enum Flow { BEFORE, TOGETHER, AHEAD }

    /**
     * Ticks from the hatch standing open to the rack starting up, with unclamp's order on each tick: the aircraft drives
     * its receiver hatch; while that is not open the R66 flow drives the rack's gates too (gates only, no motion);
     * once it is, the rack drives its gates and rises when all are open. -1: never within the limit.
     */
    private static long wait(Flow flow, Set<String> blocked)
    {
        var gates = new Gates(blocked);
        long hatchOpen = -1;
        for (long t = 0; t < 5000; t++)
        {
            gates.tick = t;
            boolean hatch = NervEmptyCarrierTransferR52.driveAllR66(List.of(HATCH), gates::drive);
            if (!hatch)
            {
                if (flow == Flow.AHEAD) NervEmptyCarrierTransferR52.driveAllR66(LEG, gates::drive);
                continue;
            }
            if (hatchOpen < 0) hatchOpen = t;
            boolean rackGates = flow == Flow.BEFORE ? oneAtATime(LEG, gates::drive) : NervEmptyCarrierTransferR52.driveAllR66(LEG, gates::drive);
            if (rackGates) return t - hatchOpen;
        }
        return -1;
    }

    public static void main(String[] args)
    {
        long before = wait(Flow.BEFORE, Set.of());
        long together = wait(Flow.TOGETHER, Set.of());
        long ahead = wait(Flow.AHEAD, Set.of());
        // Each next gate starts on the tick the one before it finishes.
        check(before == 4 * (STROKE - 1), "Before: four hidden gates one after another after the hatch: " + before);
        check(Math.abs(before - 475) <= 10, "The model agrees with the owner's log (about 475 ticks): " + before);
        check(together == STROKE - 1, "Driving them together alone still leaves one stroke after the hatch: " + together);
        check(ahead == 0, "R66: the rack starts up on the tick the hatch is open: " + ahead);

        // Safety: the rack still waits for every gate actually open. A gate that cannot move holds it, and the others
        // are still driven (driveAllR66 does not stop at the first).
        check(wait(Flow.AHEAD, Set.of("bank_2_retained_2_lane_1")) == -1, "A blocked shaft gate still holds the rack");
        var gates = new Gates(Set.of("bank_2_upper_lane_1"));
        for (long t = 0; t < STROKE; t++)
        {
            gates.tick = t;
            check(!NervEmptyCarrierTransferR52.driveAllR66(LEG, gates::drive), "Not ready while one gate is shut");
        }
        var open = new ArrayList<String>();
        for (String id : LEG) if (gates.step.getOrDefault(id, 0) == STROKE) open.add(id);
        check(open.size() == 4 && !open.contains("bank_2_upper_lane_1"), "The other four opened meanwhile: " + open);
        System.out.println("RecoveryRackGateWaitR66Test: " + checks + " checks passed; rack wait after the hatch opened: before "
                + before + " ticks, gates together " + together + ", gates with the hatch " + ahead + ".");
    }
}
