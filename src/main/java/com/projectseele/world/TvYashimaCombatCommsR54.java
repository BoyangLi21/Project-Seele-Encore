package com.projectseele.world;

import net.minecraft.network.chat.Component;
import com.projectseele.entity.RamielEntity;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.event.TvEncounterDirectorR45;
import com.projectseele.registry.ModSounds;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Reports real attack and cannon results without scheduling or advancing attacks. */
public final class TvYashimaCombatCommsR54
{
    private static final Map<RamielEntity, Pulse> PULSES = new WeakHashMap<>();

    public static void autoAtFieldR54(EvaUnit01Entity eva)
    {
        if(!(eva.level() instanceof ServerLevel level)||eva.getPilotEntity()==null||eva.isNervLogisticsLocked()
                ||eva.isLaunchSequenceActive()||eva.hasActiveCarrierMotion()||com.projectseele.entity.EvaAirTransportR31.active(eva))return;
        var data=TvCampaignSavedData.get(level);
        if(!data.active.equals("ramiel")||!java.util.Set.of("approach","combat").contains(data.phase)
                ||TvSortiesR32.assignedUnit(level,data,eva.getUnitVariant())!=eva)return;
        var tag=eva.getPersistentData();
        if(tag.getLong("R54AtDeployment") == data.generationR43&&!tag.getBoolean("R54YashimaAtRecharge"))return;
        if(eva.isAtFieldOn()||eva.raiseAtFieldR54())
        {tag.putLong("R54AtDeployment",data.generationR43);tag.remove("R54YashimaAtRecharge");}
    }

    private record FieldReport(String mission, long time) {}
    private static final java.util.Map<EvaUnit01Entity, FieldReport> FIELD_REPORTS = new java.util.WeakHashMap<>();

    /** Called only on a real off-to-on transition, shared by manual and NPC input. */
    public static void onAtFieldRaised(EvaUnit01Entity eva)
    {
        if(!(eva.level() instanceof ServerLevel level)||!eva.isAtFieldOn())return;
        var data=TvCampaignSavedData.get(level);var recipients=new LinkedHashSet<UUID>();
        if(eva.getPilotEntity() instanceof net.minecraft.server.level.ServerPlayer pilot)recipients.add(pilot.getUUID());
        if(TvSortiesR32.assignedUnit(level,data,eva.getUnitVariant())==eva)
        {
            if(data.owner!=null)recipients.add(data.owner);
            for(var sortie:data.sorties.values())
            {if(sortie.commander!=null)recipients.add(sortie.commander);if(!sortie.npc&&sortie.pilotR45!=null)recipients.add(sortie.pilotR45);}
        }
        int variant = eva.getUnitVariant();
        Component unit = variant >= 0 && variant <= 2
                ? Component.translatable("entity.projectseele.eva_unit0" + variant) : Component.literal("EVA");
        // R66: a unit-status report, so Maya gives it, and once per mission for each unit (an NPC raises and drops
        // its field over and over); outside a mission at most once a minute.
        String mission = data.active.isEmpty() ? "" : data.active + "#" + data.generationR43;
        long now = level.getGameTime();
        var last = FIELD_REPORTS.get(eva);
        boolean report = last == null || (mission.isEmpty() ? now - last.time() >= 1200 : !mission.equals(last.mission()));
        if (report) FIELD_REPORTS.put(eva, new FieldReport(mission, now));
        Component speaker = Component.translatable("hud.projectseele.chat.name.maya");
        for(var id:recipients)
        {
            var player=level.getServer().getPlayerList().getPlayer(id);if(player==null||player.level()!=level)continue;
            if(report)NervStaffDialogue.say(player,Component.translatable("radio.projectseele.yashima.combat_channel", speaker), Component.translatable("radio.projectseele.yashima.field_up", unit));
            if(player.getEyePosition().distanceToSqr(eva.position().add(0,eva.getBbHeight()*.55D,0))>40*40)
            {
                var ear=player.getEyePosition();player.connection.send(new ClientboundSoundPacket(
                        Holder.direct(ModSounds.EVA_AT_PRESSURE.get()),SoundSource.BLOCKS,ear.x,ear.y,ear.z,.45F,1F,level.getRandom().nextLong()));
            }
        }
    }

    enum ShotResult
    {
        UNCONFIRMED("radio.projectseele.yashima.shot.unconfirmed"),
        MISS("radio.projectseele.yashima.shot.miss"),
        CORE_CLOSED("radio.projectseele.yashima.shot.core_closed"),
        AT_BLOCKED("radio.projectseele.yashima.shot.at_blocked"),
        CORE_MISSED("radio.projectseele.yashima.shot.core_missed"),
        NO_DAMAGE("radio.projectseele.yashima.shot.no_damage"),
        CORE_HIT("radio.projectseele.yashima.shot.core_hit"),
        CORE_DESTROYED("radio.projectseele.yashima.shot.core_destroyed");

        final String line;
        ShotResult(String line){this.line=line;}
    }

    static ShotResult shotResult(boolean hitBoss,boolean exposed,boolean atField,boolean coreShot,
                                 boolean accepted,float healthBefore,float healthAfter)
    {
        if(!hitBoss)return ShotResult.MISS;
        if(!exposed)return atField?ShotResult.AT_BLOCKED:ShotResult.CORE_CLOSED;
        if(!coreShot)return ShotResult.CORE_MISSED;
        if(!accepted||!Float.isFinite(healthBefore)||!Float.isFinite(healthAfter)||healthBefore<=healthAfter)
            return ShotResult.NO_DAMAGE;
        return healthAfter<=0?ShotResult.CORE_DESTROYED:ShotResult.CORE_HIT;
    }

    /** Called once after the actual cannon ray and direct damage have resolved. */
    public static void onCannonShot(EvaUnit01Entity shooter,Entity hit,boolean exposed,boolean atField,
                                    boolean coreShot,boolean accepted,float healthBefore,float healthAfter,boolean traceComplete)
    {
        if(!(shooter.level() instanceof ServerLevel level))return;
        var data=TvCampaignSavedData.get(level);
        var state=TvYashimaSavedDataR50.get(level);
        if(!data.active.equals("ramiel")||data.angel==null||!state.matches(data)
                ||TvSortiesR32.assignedUnit(level,data,1)!=shooter
                ||!(level.getEntity(data.angel) instanceof RamielEntity boss)
                ||!TvEncounterDirectorR45.owned(boss,data))return;
        // The lethal shot can already have changed the mission to victory.
        // Keep its real result even though the boss is no longer alive.
        var result=!traceComplete?ShotResult.UNCONFIRMED:shotResult(hit==boss,exposed,atField,coreShot,accepted,healthBefore,healthAfter);
        report(boss,data,result==ShotResult.MISS||result==ShotResult.CORE_MISSED?Component.translatable("hud.projectseele.chat.name.misato"):Component.translatable("hud.projectseele.chat.name.ritsuko"),Component.translatable(result.line),false);
    }

    static final class Pulse
    {
        private int remaining;
        private boolean charging, fired, ended;

        boolean charge(int ticks)
        {
            if (charging || ticks <= 0) return false;
            remaining = ticks;
            charging = true;
            fired = ended = false;
            return true;
        }

        int countdown(int ticks)
        {
            if (!charging || ticks <= 0 || ticks >= remaining) return 0;
            int previous = remaining;
            remaining = ticks;
            // Crossing, rather than equality, also handles a delayed update.
            if (previous > 20 && ticks <= 20) return 1;
            if (previous > 60 && ticks <= 60) return 3;
            return 0;
        }

        boolean fire()
        {
            if (fired) return false;
            charging = false;
            fired = true;
            ended = false;
            return true;
        }

        boolean end()
        {
            if (!fired || ended) return false;
            ended = true;
            return true;
        }

        boolean cancel()
        {
            if (!charging || fired) return false;
            charging = false;
            return true;
        }
    }

    public static int chargeRemainingR54(RamielEntity boss)
    {var pulse=PULSES.get(boss);return pulse!=null&&pulse.charging?pulse.remaining:0;}

    private static TvCampaignSavedData mission(RamielEntity boss)
    {
        if (!(boss.level() instanceof ServerLevel level)) return null;
        var data = TvCampaignSavedData.get(level);
        if (!boss.isAlive() || !data.active.equals("ramiel") || !boss.getUUID().equals(data.angel)
                || data.targetDeathConfirmedR45 || data.phase.equals("cancel") || data.phase.equals("failure")
                || !TvEncounterDirectorR45.owned(boss, data))
        {
            PULSES.remove(boss);
            return null;
        }
        return data;
    }

    private static void report(RamielEntity boss, TvCampaignSavedData data, Component speaker, Component line, boolean alarm)
    {
        var level = (ServerLevel) boss.level();
        var recipients = new LinkedHashSet<UUID>();
        if (data.owner != null) recipients.add(data.owner);
        for (var sortie : data.sorties.values())
        {
            if (sortie.commander != null) recipients.add(sortie.commander);
            if (!sortie.npc && sortie.pilotR45 != null) recipients.add(sortie.pilotR45);
        }
        var cannon = alarm ? TvYashimaStationR52.operatorPositionR52(level) : null;
        for (var id : recipients)
        {
            var player = level.getServer().getPlayerList().getPlayer(id);
            if (player == null || player.level() != level) continue;
            NervStaffDialogue.say(player, Component.translatable("radio.projectseele.yashima.command_channel", speaker), line);
            // Deliver the emplacement warning into each nearby participant's
            // headset; an EVA cockpit sits beyond a ground sound's audible radius.
            if (cannon != null && player.position().distanceToSqr(cannon) <= 128 * 128)
            {
                var ear = player.getEyePosition();
                player.connection.send(new ClientboundSoundPacket(
                        Holder.direct(ModSounds.FACILITY.get("facility_siren").get()), SoundSource.BLOCKS,
                        ear.x, ear.y, ear.z, .55F, 1, level.getRandom().nextLong()));
            }
        }
    }

    /** Call after the attack goal actually starts charging, using its chosen duration. */
    public static void onCharge(RamielEntity boss, int totalTicks)
    {
        var data = mission(boss);
        if (data == null || !PULSES.computeIfAbsent(boss, key -> new Pulse()).charge(totalTicks)) return;
        report(boss, data, Component.translatable("hud.projectseele.chat.name.maya"), Component.translatable("radio.projectseele.yashima.charge", seconds(totalTicks)), true);
    }

    /** Pass the effective remaining charge, including any real-time minimum. */
    public static void onChargeTick(RamielEntity boss, int remainingTicks)
    {
        var pulse = PULSES.get(boss);
        if (pulse == null) return;
        int cue = pulse.countdown(remainingTicks);
        if (cue == 0) return;
        var data = mission(boss);
        if (data == null) return;
        report(boss, data, Component.translatable("hud.projectseele.chat.name.misato"), cue == 3
                ? Component.translatable("radio.projectseele.yashima.three_seconds")
                : Component.translatable("radio.projectseele.yashima.one_second"), false);
    }

    /** Call only after the actual beam state has been committed. */
    public static void onFire(RamielEntity boss)
    {
        var data = mission(boss);
        if (data == null || boss.getBeamTicks() <= 0
                || !PULSES.computeIfAbsent(boss, key -> new Pulse()).fire()) return;
        report(boss, data, Component.translatable("hud.projectseele.chat.name.misato"), Component.translatable("radio.projectseele.yashima.fire", seconds(boss.getBeamDurationR54())), false);
        // R66: an NPC gunner answers the order in its own voice; the shield and support units sometimes too.
        var level = (ServerLevel) boss.level();
        for (int slot : new int[]{1, 0, 2}) CombatVoiceR66.coreExposed(TvSortiesR32.assignedUnit(level, data, slot), slot == 1);
    }

    /** Call when the actual beam changes from one remaining tick to zero. */
    public static void onBeamEnded(RamielEntity boss, int cooldownTicks)
    {
        var pulse = PULSES.get(boss);
        if (pulse == null || boss.getBeamTicks() != 0) return;
        var data = mission(boss);
        if (data == null || !pulse.end()) return;
        Component line = cooldownTicks > 0
                ? Component.translatable("radio.projectseele.yashima.recovering", seconds(cooldownTicks))
                : Component.translatable("radio.projectseele.yashima.closed");
        report(boss, data, Component.translatable("hud.projectseele.chat.name.ritsuko"), line, false);
    }

    /** A stopped goal without a committed shot must not announce firing or cooling. */
    public static void onChargeCancelled(RamielEntity boss)
    {
        var pulse = PULSES.get(boss);
        if (pulse == null) return;
        var data = mission(boss);
        if (data == null || !pulse.cancel()) return;
        report(boss, data, Component.translatable("hud.projectseele.chat.name.maya"), Component.translatable("radio.projectseele.yashima.cancel"), false);
    }

    private static int seconds(int ticks) { return Math.max(1, (int) Math.ceil(ticks / 20.0)); }
    private TvYashimaCombatCommsR54() {}
}
