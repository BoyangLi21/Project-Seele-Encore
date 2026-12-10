package com.projectseele.world;

/**
 * R66: the doors of a recovery's handover stay open until the ground runtime takes the Unit down.
 *
 * Owner 12-05: after the rack took the Unit, the surface hatch closed under it and opened again. At READY the rack
 * hands back the gates of its leg (the hatch and the shaft gates under it), and on its first tick of retreat the
 * aircraft hands back the hatch; the ground runtime leases them only when the aircraft has cleared the receiver, about
 * 80 ticks later. In between nobody held them, so the idle closing stroke shut the hatch (20 ticks) and started on the
 * shaft gates, and the ground route then opened all of them again (120 ticks) before the Unit could go down.
 *
 * From the rack standing ready under the Unit until the ground lease, those doors count as the flight's own, so the
 * idle closer leaves them as they stand. The flight's stage says where it is: UNCLAMP while the clamps let go, TRANSFER
 * while the aircraft clears the receiver (a hold keeps the stage). The ground hand-off sets RETREAT and a cancel sets
 * CANCEL; either way the doors go back to the idle closer at once. A drop at a coordinate has no rack and holds none.
 */
final class RecoveryHandoverDoorsR66
{
    private RecoveryHandoverDoorsR66() {}

    /**
     * @param delivery    the receiver is a drop point, not a rack
     * @param flightStage the flight's FlightStage
     * @param rackStage   the Stage of the flight's empty rack transfer (READY once the rack stands under the Unit)
     */
    static boolean holdsOpen(boolean delivery, String flightStage, String rackStage)
    {
        return !delivery && "READY".equals(rackStage) && ("UNCLAMP".equals(flightStage) || "TRANSFER".equals(flightStage));
    }
}
