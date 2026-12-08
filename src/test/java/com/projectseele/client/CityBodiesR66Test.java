package com.projectseele.client;

/** A travelling tower's lights need a body (shell or contraption); a tower at rest keeps them. */
public final class CityBodiesR66Test
{
    public static void main(String[] args)
    {
        int[][] centres = {{10, 20}, {40, 20}};
        boolean[] present = new boolean[2];
        CityBodiesR66.mark(centres, present, 40.5, 20.5);
        check(!present[0] && present[1], "A contraption marks the tower whose centre column it stands on");
        CityBodiesR66.mark(centres, present, 25, 20);
        check(!present[0], "A contraption between two towers marks neither");
        check(CityBodiesR66.lights(0F, false, false) == 0F, "A tower at rest keeps its lights");
        check(CityBodiesR66.lights(30F, false, false) == -1F, "A travelling tower without a body has no lights");
        check(CityBodiesR66.lights(30F, true, false) == 30F && CityBodiesR66.lights(30F, false, true) == 30F,
                "A travelling tower with a shell or a contraption keeps its lights at its own height");
    }

    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
