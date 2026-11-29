package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.entity.EvaUnit01Entity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Brief written command reports from committed combat and actual server state. */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class CombatCommandBriefR47
{
    private static final Map<EvaUnit01Entity, Pulse> PULSES = new WeakHashMap<>();
    private static final Map<LivingEntity, Boolean> DEATHS = new WeakHashMap<>();
    private static final class Pulse
    {
        long lineAfter;
        boolean observed, berserk;
    }

    private static Component radioUnit(EvaUnit01Entity eva)
    {
        int slot = TvSortiesR32.slot(eva);
        return switch (slot)
        {
            case 0, 1, 2 -> Component.translatable("radio.projectseele.unit." + slot);
            default -> Component.literal(TvSortiesR32.name(slot));
        };
    }

    private static void combat(ServerLevel level, EvaUnit01Entity eva, String key)
    {
        Component line = eva == null ? Component.translatable(key) : Component.translatable(key, radioUnit(eva));
        say(level, eva, StaffDialogueCatalogR24.speaker("葛城美里 · 作战通信"), line);
    }

    private static void monitor(ServerLevel level, EvaUnit01Entity eva, String key)
    {
        say(level, eva, Component.translatable("radio.projectseele.monitor.channel"),
                Component.translatable(key, radioUnit(eva)));
    }

    /** Who hears a unit's combat radio: its player pilot, its sortie commander and the mission's commanders. */
    static java.util.List<ServerPlayer> recipients(ServerLevel level, EvaUnit01Entity eva)
    {
        Set<UUID> ids = new HashSet<>();
        if (eva != null)
        {
            if (eva.getPilotEntity() instanceof ServerPlayer pilot) ids.add(pilot.getUUID());
            var tag = eva.getPersistentData();
            if (tag.hasUUID("R32SortieCommander")) ids.add(tag.getUUID("R32SortieCommander"));
        }
        var campaign = TvCampaignSavedData.peek(level);
        boolean assigned = campaign != null && (eva == null || campaign.sorties.values().stream()
                .anyMatch(sortie -> eva.getUUID().equals(sortie.eva)));
        if (assigned && !campaign.active.isEmpty())
        {
            if (campaign.owner != null) ids.add(campaign.owner);
            for (var sortie : campaign.sorties.values()) if (sortie.commander != null) ids.add(sortie.commander);
        }
        var players = new java.util.ArrayList<ServerPlayer>();
        for (var id : ids)
        {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null && player.level() == level) players.add(player);
        }
        return players;
    }

    private static void say(ServerLevel level, EvaUnit01Entity eva, Component speaker, Component line)
    {
        for (var player : recipients(level, eva)) NervStaffDialogue.say(player, speaker, line);
    }

    /**
     * Root calls this only after accepting the actual attack, including a shot that misses.
     * R66: blows no longer each get a "confirmed" line; CombatVoiceR66 speaks at turning points.
     */
    public static void attackCommitted(EvaUnit01Entity eva, String kind)
    {
        if (eva.level() instanceof ServerLevel && eva.isAlive()) CombatVoiceR66.attack(eva);
    }

    /** CombatVoiceR66 falls back to this when no unit is near the dead Angel to speak for itself. */
    static void targetDown(ServerLevel level, LivingEntity target)
    {
        var campaign = TvCampaignSavedData.peek(level);
        if (campaign == null || campaign.angel == null || !campaign.angel.equals(target.getUUID()) || DEATHS.put(target, true) != null) return;
        combat(level, null, "radio.projectseele.combat.target_down");
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 5 != 0) return;
        for (var level : event.getServer().getAllLevels())
            for (var entity : level.getAllEntities())
            {
                if (!(entity instanceof EvaUnit01Entity eva) || !eva.isAlive()) continue;
                var pulse = PULSES.computeIfAbsent(eva, key -> new Pulse());
                boolean berserk = eva.isBerserk();
                if ((!pulse.observed && berserk) || (pulse.observed && pulse.berserk != berserk))
                {
                    monitor(level, eva, berserk ? "radio.projectseele.monitor.autonomous" : "radio.projectseele.monitor.subsiding");
                    pulse.lineAfter = level.getGameTime() + 60;
                }
                pulse.berserk = berserk; pulse.observed = true;
            }
    }

    private CombatCommandBriefR47() {}
}
