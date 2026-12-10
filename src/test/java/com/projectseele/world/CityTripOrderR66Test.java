package com.projectseele.world;

/** A city order during a trip: only the other endpoint is a reversal; the trip's own endpoint changes nothing. */
public final class CityTripOrderR66Test
{
    private static int checks;
    private static void check(boolean condition,String why){checks++;if(!condition)throw new AssertionError(why);}
    public static void main(String[] args)
    {
        int raised=0,lowered=312,none=-1;
        // Owner's log 12-04: Fuyutsuki ordered city_lower every 10 s while the city lowered.
        check(CityCreateDistrictR45.queueDuringTrip(lowered,none,lowered)==CityCreateDistrictR45.UNCHANGED,"A repeated lower while lowering is no reversal");
        check(CityCreateDistrictR45.queueDuringTrip(lowered,lowered,lowered)==CityCreateDistrictR45.UNCHANGED,"A stale queued lower from an older save stays unchanged");
        check(CityCreateDistrictR45.queueDuringTrip(lowered,none,raised)==raised,"A raise while lowering queues the reversal");
        check(CityCreateDistrictR45.queueDuringTrip(lowered,raised,lowered)==-1,"A lower after a queued raise cancels it");
        check(CityCreateDistrictR45.queueDuringTrip(raised,none,raised)==CityCreateDistrictR45.UNCHANGED,"A repeated raise while rising is no reversal");
        check(CityCreateDistrictR45.queueDuringTrip(raised,none,lowered)==lowered,"A rollback to the raised city still takes a lower order");
        System.out.println("City trip order PASS checks="+checks);
    }
}
