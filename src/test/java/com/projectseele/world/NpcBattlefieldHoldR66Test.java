package com.projectseele.world;

/** R29 field interlock: the city and the running cover hold NPC sorties; cells the cover skipped do not. */
public final class NpcBattlefieldHoldR66Test
{
    private static int checks;
    private static void check(boolean condition,String why){checks++;if(!condition)throw new AssertionError(why);}
    public static void main(String[] args)
    {
        String lower="请联系冬月降下城市，等待迎击区展开",clear="正在清理地表设施，等待迎击区就绪";
        check(CityBattlefieldR29.fieldBlocker(false,true,true).equals(lower),"A raised or moving city holds the field");
        check(CityBattlefieldR29.fieldBlocker(false,false,false).equals(lower),"The city is reported before the cover");
        check(CityBattlefieldR29.fieldBlocker(true,false,true).equals(clear),"An uncovered field holds");
        check(CityBattlefieldR29.fieldBlocker(true,true,false).equals(clear),"A running cover, restore or recount holds");
        // Formal world 11-29: lowered city, Hidden=1, Job="", Conflicts=2 -> NPCs must be released.
        check(CityBattlefieldR29.fieldBlocker(true,true,true).isEmpty(),"Lowered city and finished cover release the field");
        System.out.println("NPC battlefield hold PASS checks="+checks);
    }
}
