package com.projectseele.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** R66 (owner 2026-12-02): a maintenance reset loads Units left unloaded far away, instead of answering "not loaded". */
public final class UnitWhereaboutsR66Test
{
    private static int checked;
    private static void that(boolean ok, String message) { if (!ok) throw new AssertionError(message); checked++; }

    public static void main(String[] args) throws Exception
    {
        // The refusals of NervAssemblyOwnerR52.resetOriginalMaintenanceR53 that loading can cure.
        that(UnitWhereaboutsR66.notLoaded("原机体或驾驶员未加载"), "Unit or pilot not loaded");
        that(UnitWhereaboutsR66.notLoaded("原运输机尚未加载，复位请求等待原机到位"), "transport not loaded");
        that(UnitWhereaboutsR66.notLoaded("原插入栓未加载且没有已销毁记录"), "plug not loaded");
        that(UnitWhereaboutsR66.notLoaded("原架体尚未加载"), "carrier frame not loaded");
        that(!UnitWhereaboutsR66.notLoaded("原编队正在加载，尚未执行复位"), "the formation still loading is the other queue's case");
        that(!UnitWhereaboutsR66.notLoaded("请先让驾驶员离栓，再维护复位。"), "a pilot aboard is no loading matter");
        that(!UnitWhereaboutsR66.notLoaded(null), "no refusal");

        var data = new UnitWhereaboutsR66();
        UUID unit = UUID.randomUUID(), plug = UUID.randomUUID();
        data.remember(unit, new BlockPos(-1210, 187, -1420));
        data.remember(plug, new BlockPos(-1208, 190, -1418));
        data.remember(unit, new BlockPos(-1212, 187, -1421));
        that(data.places().size() == 2 && data.places().get(unit).equals(new BlockPos(-1212, 187, -1421)), "the last save wins");
        data.forget(plug);
        that(!data.places().containsKey(plug), "a destroyed plug is forgotten");
        for (int i = 0; i < UnitWhereaboutsR66.MAX + 5; i++) data.remember(UUID.randomUUID(), new BlockPos(i, 80, i));
        that(data.places().size() == UnitWhereaboutsR66.MAX && !data.places().containsKey(unit), "the oldest place goes first past the cap");

        var round = UnitWhereaboutsR66.load(data.save(new CompoundTag()));
        that(round.places().equals(data.places()), "the places survive a save");

        String reset = Files.readString(Path.of("src/main/java/com/projectseele/world/EvaMaintenanceResetR53.java"), StandardCharsets.UTF_8);
        that(reset.contains("awaitLoad(source,level,variant,held.getMessage())"), "the reset waits for loading instead of failing");
        System.out.println("R66 unit whereabouts (" + checked + " checks) passed");
    }
}
