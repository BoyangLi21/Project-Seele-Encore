package com.projectseele.client;

/** Run with AllChecks: where the real chunk renderer draws, which is where a far view gives way (R66, 12-04). */
public final class NativeSectionsR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args)
    {
        float range = 18 * 16F;
        // Along an axis the real chunks reach the render distance: the section whose near face is 287.5 away is drawn.
        check(NativeSectionsR66.draws(17, 0, 0, .5, 8, .5, range, 0F), "A section 271.5 blocks out along x is drawn");
        check(NativeSectionsR66.draws(18, 0, 0, .5, 8, .5, range, 0F), "A section 287.5 blocks out along x is drawn");
        check(!NativeSectionsR66.draws(19, 0, 0, .5, 8, .5, range, 0F), "A section 303.5 blocks out along x is not drawn");
        // On the diagonal they stop at the same distance, well inside the 256-block box the far faces used to leave
        // empty: the block at (215, 215) had neither.
        check(NativeSectionsR66.draws(12, 0, 12, .5, 8, .5, range, 0F), "The diagonal section 270.8 blocks out is drawn");
        check(!NativeSectionsR66.draws(13, 0, 13, .5, 8, .5, range, 0F), "The diagonal section 293.4 blocks out is not drawn");
        check(215 >> 4 == 13 && 215 < range - 32F, "That section lies inside the old box");
        check(!NativeSectionsR66.draws(16, 0, 9, .5, 8, .5, range, 0F) && NativeSectionsR66.draws(16, 0, 8, .5, 8, .5, range, 0F),
                "Between axis and diagonal the edge follows the circle");
        // The camera's whole block is taken toward zero, as Embeddium takes it: at -0.5 the section under it is 0.5 away.
        check(NativeSectionsR66.draws(-19, 0, 0, -.5, 8, .5, range, 0F), "West of a camera at -0.5 the section ending at -288 is drawn (287.5 away)");
        check(!NativeSectionsR66.draws(-20, 0, 0, -.5, 8, .5, range, 0F), "The next one west is not");
        // Height: within the render distance either way; above it only under the cavity rule, and never below.
        check(NativeSectionsR66.draws(0, -8, 0, .5, -400, .5, range, 0F), "A section 272 blocks above the camera is drawn");
        check(!NativeSectionsR66.draws(0, -6, 0, .5, -400, .5, range, 0F), "A section 304 blocks above is not, without the cavity rule");
        check(NativeSectionsR66.draws(0, -6, 0, .5, -400, .5, range, 640F), "With the cavity rule it is");
        check(NativeSectionsR66.draws(0, 14, 0, .5, -400, .5, range, 640F) && !NativeSectionsR66.draws(0, 15, 0, .5, -400, .5, range, 640F),
                "The cavity rule ends 640 blocks up");
        check(!NativeSectionsR66.draws(0, -45, 0, .5, -400, .5, range, 640F), "Nothing is kept past the render distance below");
        check(!NativeSectionsR66.draws(13, -6, 13, .5, -400, .5, range, 640F), "The cavity rule does not widen the circle");
        // The mask's window.
        check(NativeSectionsR66.index(0, 0, 0, 41, 104) == 0 && NativeSectionsR66.index(40, 103, 40, 41, 104) == 41 * 104 * 41 - 1,
                "The window's corners are its first and last texel");
        check(NativeSectionsR66.index(3, 2, 1, 41, 104) == 3 + 41 * (2 + 104), "Width, then height, then depth");
        check(NativeSectionsR66.index(41, 0, 0, 41, 104) < 0 && NativeSectionsR66.index(0, 104, 0, 41, 104) < 0
                && NativeSectionsR66.index(0, 0, -1, 41, 104) < 0, "Outside the window there is no texel");
        // The texture is normalised and the shader asks for more than a half: a texel of 1 would read as 1/255.
        check((NativeSectionsR66.THERE & 0xFF) / 255F > .5F, "A section that is there reads as there in the shader");
        System.out.println("NativeSectionsR66Test: " + checks + " checks passed.");
    }
}
