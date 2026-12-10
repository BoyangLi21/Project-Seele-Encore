package com.projectseele.world;

import com.google.gson.JsonParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import java.nio.file.Files;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The selected battle site names its interception zone; older worlds keep their own site. Its requires_retracted_city
 * flag no longer holds a fight: the owner (2026-12-04) has combat run the same with the city raised, lowered or moving,
 * as the original's first chapter was fought with the city up.
 */
public final class CityBattlefieldR29
{
    private static final Map<ServerLevel, Boolean> REQUIRED = new WeakHashMap<>();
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

    public static boolean combatActive(ServerLevel level)
    {
        if (!required(level)) return false;
        var first = FirstBattleSavedData.get(level);
        var tv = TvCampaignSavedData.get(level);
        return first.active != null || first.missionAngel != null&&!SurfaceAngelPlanR52.handles(level,tv.active) || tv.phase.equals("combat");
    }
    private CityBattlefieldR29() {}
}
