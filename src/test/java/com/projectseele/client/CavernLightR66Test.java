package com.projectseele.client;

/** Run with AllChecks: the shader pack's light for an open cavity block, as the far faces take it (R66, 12-04). */
public final class CavernLightR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean near(float value, double wanted)
    {
        return Math.abs(value - wanted) < 2e-3;
    }

    /** The pack's sum for one face, as geofront_dome_far has it. */
    private static float[] face(float[] light, float nx, float ny, float nz, boolean leaves)
    {
        return face(light, nx, ny, nz, leaves, 0F);
    }

    /** The same for a face of a block that gives light itself (lamp: its level, 0 to 1). */
    private static float[] face(float[] light, float nx, float ny, float nz, boolean leaves, float lamp)
    {
        float shade = (.75F + .25F * ny) * (1F - .1F * nx * nx) * (1F + .075F * Math.abs(nz));
        float facing = Math.max(nx * light[0] + ny * light[1] + nz * light[2] + .4F, 0F) * .714F * (1F + .75F * nx * nx);
        float[] out = new float[3];
        for (int c = 0; c < 3; c++)
        {
            float direct = leaves ? 0F : light[CavernLightR66.SUN + c] * facing;
            out[c] = (float) Math.sqrt(shade * shade * (direct * direct + CavernLightR66.block(light, lamp, c) + light[CavernLightR66.MINIMUM + c])
                    + light[CavernLightR66.BOUNCE + c] * (1F + CavernLightR66.BOUNCE_BY_BLOCK * lamp));
        }
        return out;
    }

    public static void main(String[] args)
    {
        // Noon, clear, the pack as the owner runs it (interior light 180, brightness 0.5, sun path -40).
        float[] noon = CavernLightR66.of(0F, 0F, .5F, -40F, 1, 180F, 1F);
        check(near(noon[0], 0) && near(noon[1], .766) && near(noon[2], .643), "At noon the sun stands 40 degrees off the zenith, to the south");
        check(near(noon[3], 1.33) && near(noon[4], 1.045) && near(noon[5], .76), "The noon sun has the pack's warm colour at full shadow time");
        check(near(noon[6], .5433) && near(noon[7], .5876) && near(noon[8], .6318), "Interior light 180 gives the bounce 0.632 of its tint");
        float[] top = face(noon, 0, 1, 0, false), under = face(noon, 0, -1, 0, false), leaves = face(noon, 0, 1, 0, true);
        check(near(top[0], 1.335) && near(top[1], 1.165) && near(top[2], 1.024), "Sunlit ground is a third brighter than its albedo and warm");
        check(near(under[0], .739) && near(under[1], .769) && near(under[2], .797), "The roof's underside has the bounce alone: 0.74 to 0.80, not the old 0.55");
        check(near(leaves[0], .745) && near(leaves[1], .775) && near(leaves[2], .805), "Treetops get no direct sun: about 0.77, not the old 1.0");
        // A block that gives light lights its own faces: level 15 is about 8.6 of red before the root, so a lamp
        // comes out near three times its texture, as the real one does, and level 0 adds nothing.
        check(near(noon[CavernLightR66.CURVE], 3.5) && near(noon[CavernLightR66.CURVE + 1], 2.1), "Brightness 0.5 gives the block light curve 3.5 and 2.1");
        check(CavernLightR66.block(noon, 0F, 0) == 0F, "A block without light adds none");
        check(Math.abs(CavernLightR66.block(noon, 1F, 0) - 8.563) < .01 && Math.abs(CavernLightR66.block(noon, 1F, 2) - 3.739) < .01,
                "Level 15 is the pack's warm block light");
        check(Math.abs(CavernLightR66.block(noon, 14F / 15F, 0) - 3.961) < .01, "Level 14 is under half of it: the curve is steep at the top");
        float[] lamp = face(noon, 0, 1, 0, false, 1F);
        check(near(lamp[0], 3.254) && near(lamp[1], 2.613) && near(lamp[2], 2.251), "A lamp's sunlit top is about three times its texture");
        // Midnight: the light is the moon's, from above, and faint beside the bounce.
        float[] night = CavernLightR66.of(.5F, 0F, .5F, -40F, 1, 180F, 1F);
        check(near(night[1], .766) && night[3] < .1F && near(night[CavernLightR66.BOUNCE], noon[CavernLightR66.BOUNCE]), "At midnight the moon lights from above and the bounce is unchanged");
        float[] nightTop = face(night, 0, 1, 0, false);
        check(nightTop[1] < .79F && nightTop[1] > under[1], "At night ground and roof are within three hundredths of each other");
        // The sun crossing the horizon casts nothing (shadow time 0), in either direction.
        boolean dusk = false;
        for (float sky = .2F; sky < .3F; sky += .0005F)
        {
            float[] at = CavernLightR66.of(sky, 0F, .5F, -40F, 1, 180F, 1F);
            if (at[3] < 1e-4F) dusk = true;
            // the pack's sunset red is stronger than noon's: up to 0.64^1.5 * 5 = 2.56
            check(at[3] >= 0F && at[3] < 2.6F, "The sun's colour stays in range through dusk");
        }
        check(dusk, "There is a moment at dusk with no direct light");
        // Rain: a third of the light, no longer warm.
        float[] rain = CavernLightR66.of(0F, 1F, .5F, -40F, 1, 180F, 1F);
        check(near(rain[3], .446) && near(rain[4], .39) && near(rain[5], .426), "A rainy noon's light is the pack's grey");
        float[] dry = CavernLightR66.of(0F, 1F, .5F, -40F, 0, 180F, 1F);
        check(near(dry[4], .39 - .075) && near(dry[5], .426 - .125), "A biome without rain leans it the pack's way");
        // The option scales the bounce; the camera's place scales the sun.
        check(near(CavernLightR66.of(0F, 0F, .5F, -40F, 1, 140F, 1F)[8], .4914), "Interior light 140 (the pack's default) gives 0.491");
        check(CavernLightR66.of(0F, 0F, .5F, -40F, 1, 180F, 0F)[3] == 0F, "Outside the cavity there is no cavern sun");
        check(CavernLightR66.cavity(103.3, -424, -63.5) == 1F, "A camera on the headquarters roofs is inside the cavity");
        check(CavernLightR66.cavity(103.3, -540, -63.5) == 0F && CavernLightR66.cavity(103.3, 60, -63.5) == 0F, "Below the floor and above the ground it is not");
        check(CavernLightR66.cavity(2100, -424, 320) == 0F, "Nor past the dome's radius");
        System.out.println("CavernLightR66Test: " + checks + " checks passed.");
    }
}
