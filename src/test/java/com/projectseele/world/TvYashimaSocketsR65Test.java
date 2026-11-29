package com.projectseele.world;

import net.minecraft.core.BlockPos;
import java.util.List;

/** Run with AllChecks: which sockets a unit at the Yashima position takes its power from (R65). */
public final class TvYashimaSocketsR65Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static List<BlockPos> cover0() { return List.of(new BlockPos(-1210, 187, -1420)); }

    public static void main(String[] args)
    {
        List<BlockPos> gun = List.of(new BlockPos(-1305, 187, -1374), new BlockPos(-1305, 187, -1369), new BlockPos(-1305, 187, -1364));
        List<BlockPos> cover = List.of(new BlockPos(-1210, 187, -1420));
        check(TvYashimaDirectorR50.socketsR65(0, gun, cover) == cover, "Unit-00 takes its own sockets where the site names any");
        check(TvYashimaDirectorR50.socketsR65(1, gun, cover) == gun, "The gunner stays on the gun's sockets");
        check(TvYashimaDirectorR50.socketsR65(2, gun, cover) == gun, "So does any other unit");
        check(TvYashimaDirectorR50.socketsR65(0, gun, List.of()) == gun, "A site that names none leaves Unit-00 on the gun's sockets, as before R65");

        // R66: the station plugs an arriving Unit into the nearest free socket of its own, one cable a socket.
        BlockPos gunner = new BlockPos(-1290, 187, -1369), shieldPost = new BlockPos(-1214, 187, -1416);
        BlockPos forGunner = TvYashimaDirectorR50.stationChoiceR66(TvYashimaDirectorR50.socketsR65(1, gun, cover0()), p -> true, p -> p.distSqr(gunner));
        check(gun.contains(forGunner), "Unit-01 is plugged into a gun socket");
        check(forGunner.equals(gun.get(1)), "the nearest of the three");
        BlockPos forShield = TvYashimaDirectorR50.stationChoiceR66(TvYashimaDirectorR50.socketsR65(0, gun, cover0()), p -> true, p -> p.distSqr(shieldPost));
        check(cover0().contains(forShield), "Unit-00 is plugged into its cover socket");
        BlockPos taken = TvYashimaDirectorR50.stationChoiceR66(TvYashimaDirectorR50.socketsR65(1, gun, cover0()), p -> !p.equals(gun.get(1)), p -> p.distSqr(gunner));
        check(taken != null && !taken.equals(gun.get(1)) && gun.contains(taken), "With the nearest taken, the next gun socket");
        check(TvYashimaDirectorR50.stationChoiceR66(TvYashimaDirectorR50.socketsR65(0, gun, cover0()), p -> false, p -> p.distSqr(shieldPost)) == null,
                "Unit-00 never hops to the gun's sockets when its own is taken");
        check(!TvYashimaDirectorR50.stationAutoPlugR66(1, false), "The gunner is plugged in once it takes the gun, not on the approach");
        check(TvYashimaDirectorR50.stationAutoPlugR66(1, true), "and then it is");
        check(TvYashimaDirectorR50.stationAutoPlugR66(0, false), "Unit-00 is plugged in at its role position");
        System.out.println("TvYashimaSocketsR65Test: " + checks + " checks passed");
    }
}
