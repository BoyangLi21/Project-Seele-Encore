package com.projectseele.world;

import net.minecraft.server.level.ServerLevel;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * R66 (owner 12-05, "原作台词出现在了不合适的地方"): the scene a line may be said in. Profiles keep scene-bound
 * lines under "topic@context"; {@link StaffDialogueCatalogR24#pool} adds them only while the context holds.
 */
public final class DialogueContextR66
{
    /** Lunch 11:00-13:00 or dinner 17:30-19:30. */
    public static final String MEAL = "meal";
    /** 17:00-20:00, after school and the day shift. */
    public static final String EVENING = "evening";
    /** 20:00-05:00. */
    public static final String NIGHT = "night";
    /** An operation is under way and not yet over. */
    public static final String MISSION = "mission";
    /** The last operation ended with the target destroyed (kept after it is archived, until the next one starts). */
    public static final String AFTER_WIN = "after_win";

    private static final Set<String> OVER = Set.of("cancel", "failure", "combat_victory", "episode_archived");
    private static final Set<String> WON = Set.of("combat_victory", "episode_archived");

    /** {@code dayTime} is Level#getDayTime: 0 is 06:00, 6000 noon, 12000 18:00. */
    public static Set<String> contexts(long dayTime, String mission, String phase)
    {
        int time = (int) Math.floorMod(dayTime, 24000L);
        var result = new TreeSet<String>();
        if (time >= 5000 && time < 7000 || time >= 11500 && time < 13500) result.add(MEAL);
        if (time >= 11000 && time < 14000) result.add(EVENING);
        if (time >= 14000 && time < 23000) result.add(NIGHT);
        String state = phase == null ? "" : phase;
        if (mission != null && !mission.isEmpty() && !OVER.contains(state)) result.add(MISSION);
        if (WON.contains(state)) result.add(AFTER_WIN);
        return Collections.unmodifiableSet(result);
    }

    /** The overworld clock and the headquarters operation. */
    public static Set<String> of(ServerLevel level)
    {
        var missionLevel = level.getServer().getLevel(FacilitySchemaV2.DIMENSION);
        var campaign = missionLevel == null ? null : TvCampaignSavedData.peek(missionLevel);
        if (campaign == null) campaign = TvCampaignSavedData.peek(level);
        return contexts(level.getServer().overworld().getDayTime(), campaign == null ? "" : campaign.active, campaign == null ? "" : campaign.phase);
    }

    private DialogueContextR66() {}
}
