package com.projectseele.entity;

import com.projectseele.world.TvCampaignCatalog;

/**
 * Story synchronization: Unit-00, Unit-01 and EVA-02 read a measured cockpit baseline in every campaign chapter,
 * including chapters before their pilot's canon debut, so no boarded unit shows the absent dash.
 */
public final class StorySynchronizationR64Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static void is(String chapter, int variant, float expected)
    {
        float value = StorySynchronizationR64.baseline(chapter, variant);
        check(Math.abs(value - expected) < 1.0e-4F, chapter + " unit variant " + variant + " reads " + value + ", not " + expected);
    }

    public static void main(String[] args)
    {
        int chapters = 0;
        for (var chapter : TvCampaignCatalog.CHAPTERS)
        {
            chapters++;
            for (int variant = EvaUnit01Entity.UNIT_00; variant <= EvaUnit01Entity.UNIT_02; variant++)
            {
                float value = StorySynchronizationR64.baseline(chapter.id(), variant);
                check(value >= 0 && value <= 100, chapter.id() + " unit variant " + variant + " has no measured baseline (" + value + ")");
            }
        }
        check(chapters >= 20, "the campaign's chapters were read");
        for (String odd : new String[]{"", "no_such_chapter"})
            for (int variant = EvaUnit01Entity.UNIT_00; variant <= EvaUnit01Entity.UNIT_02; variant++)
                check(StorySynchronizationR64.baseline(odd, variant) >= 0, "'" + odd + "' unit variant " + variant + " has a baseline");

        // Authored readings are kept where the table has them.
        is("sachiel", EvaUnit01Entity.UNIT_01, 41.3F);
        is("ramiel", EvaUnit01Entity.UNIT_00, 38);
        is("gaghiel", EvaUnit01Entity.UNIT_02, 72);
        is("tabris", EvaUnit01Entity.UNIT_02, 0);
        // Before a pilot's debut the unit reads that pilot's first authored value; in a later gap, the last one.
        is("sachiel", EvaUnit01Entity.UNIT_00, 36);
        is("sachiel", EvaUnit01Entity.UNIT_02, 72);
        is("jet_alone", EvaUnit01Entity.UNIT_02, 72);
        is("recovery", EvaUnit01Entity.UNIT_01, 80);
        check(StorySynchronizationR64.baseline("sachiel", 3) == StorySynchronizationR64.UNAVAILABLE, "an unknown unit has no baseline");
        System.out.println("StorySynchronizationR64Test: " + chapters + " chapters, three units each, all with a measured baseline");
    }

    private StorySynchronizationR64Test() {}
}
