package com.projectseele.world;

import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.Files;
import java.util.Map;
import java.util.WeakHashMap;

/** The selected battle site carries its city interlock; older worlds keep their own site. */
public final class CityBattlefieldR29
{
    private static final Map<ServerLevel, Boolean> REQUIRED = new WeakHashMap<>();
    private static final Map<ServerLevel, Integer> REPORTED_SKIPS = new WeakHashMap<>();
    public static boolean required(ServerLevel level)
    {
        return REQUIRED.computeIfAbsent(level, key ->
        {
            var file = level.getServer().getWorldPath(LevelResource.ROOT).resolve("first_battle_site_r10.json");
            if (!Files.isRegularFile(file)) return false;
            try
            {
                var data = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                return data.has("requires_retracted_city") && data.get("requires_retracted_city").getAsBoolean()
                        && data.get("dimension").getAsString().equals(level.dimension().location().toString());
            }
            catch (Exception error) { throw new IllegalStateException("Invalid battle site", error); }
        });
    }
    public static String name(ServerLevel level)
    { return required(level) ? "城市中心迎击区" : "东北迎击大道"; }

    public static String obstruction(ServerLevel level)
    {
        if (!required(level)) return "";
        var origin = IntegratedNervMapBuilder.tokyo3Origin(level);
        var district = Tokyo3RetractionSavedData.get(level).get(origin).orElse(null);
        boolean lowered = district != null && district.depth() == ThirdTokyoSurfaceBuilder.maximumRetractionDepth(origin)
                && district.targetDepth() == district.depth() && district.cursor() == 0 && district.voxelCursor() == 0;
        var floor = BattlefieldR21.state(level);
        String blocker = fieldBlocker(lowered, floor.hidden, floor.job.isEmpty());
        if (blocker.isEmpty()) reportSkippedCells(level, floor.conflicts);
        return blocker;
    }
    /**
     * Cells the cover skipped (in neither recorded state) do not hold the field. The count is only refreshed when the
     * city moves, so two kerb wall posts that a later terrain write reconnected (11-28) held every NPC surface sortie
     * at its launch exit while the player's mission ran.
     */
    static String fieldBlocker(boolean cityLowered, boolean coverHidden, boolean coverIdle)
    {
        if (!cityLowered) return "请联系冬月降下城市，等待迎击区展开";
        if (!coverHidden || !coverIdle) return "正在清理地表设施，等待迎击区就绪";
        return "";
    }
    private static void reportSkippedCells(ServerLevel level, int skipped)
    {
        Integer previous = REPORTED_SKIPS.put(level, skipped);
        if (skipped > 0 && (previous == null || previous != skipped))
            ProjectSeele.LOGGER.warn("R29 battlefield ready with {} street-fixture cells the cover skipped", skipped);
    }
    public static boolean combatActive(ServerLevel level)
    {
        if (!required(level)) return false;
        var first = FirstBattleSavedData.get(level);
        var tv = TvCampaignSavedData.get(level);
        return first.active != null || first.missionAngel != null&&!SurfaceAngelPlanR52.handles(level,tv.active) || tv.phase.equals("combat");
    }
    public static boolean loweringRequested(ServerLevel level)
    {
        var origin=IntegratedNervMapBuilder.tokyo3Origin(level);
        return Tokyo3RetractionSavedData.get(level).get(origin)
                .map(d->d.targetDepth()==ThirdTokyoSurfaceBuilder.maximumRetractionDepth(origin)).orElse(false);
    }
    private CityBattlefieldR29() {}
}
