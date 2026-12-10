package com.projectseele.registry;

import com.projectseele.ProjectSeele;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Sound events; individual asset provenance is recorded in docs/ASSETS.md. */
public class ModSounds
{
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ProjectSeele.MODID);

    public static final RegistryObject<SoundEvent> ALARM = register("alarm");
    /** The same alarm loop as heard in the open city (far horns all over Tokyo-3); AlarmSoundInstance crossfades the two. */
    public static final RegistryObject<SoundEvent> ALARM_CITY = register("alarm_city");
    // Fixed at the 96 blocks where RamielBattleSoundR54 takes over for distant observers.
    public static final RegistryObject<SoundEvent> BEAM_CHARGE = registerFixed("beam_charge",384);
    public static final RegistryObject<SoundEvent> BEAM_FIRE = registerFixed("beam_fire",1280);
    public static final RegistryObject<SoundEvent> CROSS_EXPLOSION = registerFixed("cross_explosion",1280);
    public static final RegistryObject<SoundEvent> CRYSTAL_HIT = register("crystal_hit");
    public static final RegistryObject<SoundEvent> CRYSTAL_BREAK = register("crystal_break");
    public static final RegistryObject<SoundEvent> DRILL = registerFixed("drill",160);
    public static final RegistryObject<SoundEvent> ROPEWAY_RIDE = register("ropeway_ride");
    public static final RegistryObject<SoundEvent> ELEVATOR_MOTOR = register("elevator_motor");
    public static final RegistryObject<SoundEvent> RAMIEL_HUM = register("ramiel_hum");
    public static final RegistryObject<SoundEvent> RIFLE_FIRE = register("rifle_fire");
    public static final RegistryObject<SoundEvent> EVA_FOOT_CONCRETE=register("eva_foot_concrete");
    public static final RegistryObject<SoundEvent> EVA_FOOT_SOIL=register("eva_foot_soil");
    public static final RegistryObject<SoundEvent> EVA_LAND=register("eva_land");
    public static final RegistryObject<SoundEvent> EVA_SERVO=register("eva_servo");
    public static final RegistryObject<SoundEvent> EVA_SWING=register("eva_swing");
    public static final RegistryObject<SoundEvent> EVA_IMPACT=register("eva_impact");
    public static final RegistryObject<SoundEvent> EVA_IMPACT_HEAVY=register("eva_impact_heavy");
    public static final RegistryObject<SoundEvent> EVA_JOINT_LOAD=register("eva_joint_load");
    public static final RegistryObject<SoundEvent> SACHIEL_FOOT=register("sachiel_foot");
    public static final RegistryObject<SoundEvent> SACHIEL_SWING=register("sachiel_swing");
    public static final RegistryObject<SoundEvent> EVA_ARMOR_IMPACT=register("eva_armor_impact");
    public static final RegistryObject<SoundEvent> EVA_KNIFE_CUT=register("eva_knife_cut");
    public static final RegistryObject<SoundEvent> EVA_CORE_BREAK=register("eva_core_break");
    /** R66, the first battle redone: Sachiel's forearm breaking, and a sixty-metre body hitting the ground. */
    public static final RegistryObject<SoundEvent> FIRST_BATTLE_SNAP=registerFixed("first_battle_snap",256);
    public static final RegistryObject<SoundEvent> FIRST_BATTLE_SLAM=registerFixed("first_battle_slam",256);
    /** R66: Sachiel's self-destruction under the cross (played by the client where the finale packet puts it). */
    public static final RegistryObject<SoundEvent> SACHIEL_CORE_SURGE=registerFixed("sachiel_core_surge",384);
    public static final RegistryObject<SoundEvent> SACHIEL_CROSS_FINALE=registerFixed("sachiel_cross_finale",1280);
    /** Played by nothing since R66: a field is heard only through AtFieldAudioR66 (AT_DEPLOY, AT_HEAVY_HIT). */
    public static final RegistryObject<SoundEvent> EVA_AT_TEAR=register("eva_at_tear");
    public static final RegistryObject<SoundEvent> EVA_BERSERK_ROAR=register("eva_berserk_roar");
    public static final RegistryObject<SoundEvent> EVA_ATTACK_ROAR=register("eva_attack_roar");
    /** R66: Unit-01's last roar, after Sachiel's execution. */
    public static final RegistryObject<SoundEvent> EVA_LAST_ROAR=register("eva_last_roar");
    public static final RegistryObject<SoundEvent> TRANSPORT_ENGINE=register("transport_engine");
    /** R66 command bridge: a key going down, the cancel key's guard, the armament lever. */
    public static final RegistryObject<SoundEvent> DECK_KEY=register("deck_key");
    public static final RegistryObject<SoundEvent> DECK_GUARD=register("deck_guard");
    public static final RegistryObject<SoundEvent> DECK_LEVER=register("deck_lever");
    public static final RegistryObject<SoundEvent> CITY_LIFT_LOOP=register("city_lift_loop");
    public static final RegistryObject<SoundEvent> CITY_LIFT_UNLOCK=register("city_lift_unlock");
    public static final RegistryObject<SoundEvent> CITY_LIFT_LOCK=register("city_lift_lock");
    public static final RegistryObject<SoundEvent> PERSONNEL_DOOR_OPEN=register("personnel_door_open");
    public static final RegistryObject<SoundEvent> PERSONNEL_DOOR_CLOSE=register("personnel_door_close");
    public static final RegistryObject<SoundEvent> PRESSURE_DOOR_MOTION=register("pressure_door_motion");
    public static final RegistryObject<SoundEvent> SURFACE_BULKHEAD_MOTION_R48=registerFixed("surface_bulkhead_motion_r48",80);
    public static final RegistryObject<SoundEvent> SURFACE_BULKHEAD_STOP_R48=registerFixed("surface_bulkhead_stop_r48",64);
    public static final RegistryObject<SoundEvent> EVA_COCKPIT_CONFIRM=register("eva_cockpit_confirm");
    public static final RegistryObject<SoundEvent> EVA_COCKPIT_WARNING=register("eva_cockpit_warning");
    // R64: the positron cannon's sight, heard in the pilot's own ears (tools/build_cannon_sight_audio_r64.py).
    public static final RegistryObject<SoundEvent> CANNON_VISOR=register("cannon_visor");
    public static final RegistryObject<SoundEvent> CANNON_SIGHT_TICK=register("cannon_sight_tick");
    public static final RegistryObject<SoundEvent> CANNON_SIGHT_LOCK=register("cannon_sight_lock");
    public static final RegistryObject<SoundEvent> CANNON_VENT=register("cannon_vent");
    public static final RegistryObject<SoundEvent> CANNON_FUSE=register("cannon_fuse");
    // R66: the cannon's own charge (tools/build_cannon_charge_r66.py), no longer Ramiel's beam_charge. Same reach the
    // cannon had on beam_charge, so who hears it does not change.
    public static final RegistryObject<SoundEvent> CANNON_CHARGE=registerFixed("cannon_charge",384);
    // R66: the Sachiel UN prologue's battle and N2 mine (tools/build_prologue_audio_r66.py). Variable range: the
    // prologue client stretches the volume so a far directed camera still hears them.
    public static final RegistryObject<SoundEvent> PROLOGUE_IMPACT_1=register("prologue_impact_1");
    public static final RegistryObject<SoundEvent> PROLOGUE_IMPACT_2=register("prologue_impact_2");
    public static final RegistryObject<SoundEvent> PROLOGUE_IMPACT_3=register("prologue_impact_3");
    public static final RegistryObject<SoundEvent> PROLOGUE_CRAFT_EXPLOSION=register("prologue_craft_explosion");
    public static final RegistryObject<SoundEvent> PROLOGUE_CRASH=register("prologue_crash");
    public static final RegistryObject<SoundEvent> PROLOGUE_N2_BLAST=register("prologue_n2_blast");
    public static final RegistryObject<SoundEvent> PROLOGUE_MISSILE_LAUNCH=register("prologue_missile_launch");
    public static final RegistryObject<SoundEvent> PROLOGUE_GUN_BURST=register("prologue_gun_burst");
    public static final RegistryObject<SoundEvent> PROLOGUE_JET_PASS=register("prologue_jet_pass");
    public static final RegistryObject<SoundEvent> PROLOGUE_LIGHT_LANCE=register("prologue_light_lance");
    // R66: the prologue actor's tread, and the blast's long rumble played with its roar when the shock front arrives.
    public static final RegistryObject<SoundEvent> PROLOGUE_STEP=register("prologue_step");
    public static final RegistryObject<SoundEvent> PROLOGUE_N2_RUMBLE=register("prologue_n2_rumble");
    public static final RegistryObject<SoundEvent> EVA_DRIVE_LOOP=register("eva_drive_loop");
    public static final RegistryObject<SoundEvent> EVA_RIFLE_FIRE=register("eva_rifle_fire");
    public static final RegistryObject<SoundEvent> SHAMSHEL_WHIP_CHARGE=register("shamshel_whip_charge");
    public static final RegistryObject<SoundEvent> SHAMSHEL_WHIP_CRACK=register("shamshel_whip_crack");
    public static final RegistryObject<SoundEvent> PERIOD_PHONE_BUSY=register("period_phone_busy");
    public static final RegistryObject<SoundEvent> STAFF_RADIO_CONNECT=register("staff_radio_connect");
    public static final RegistryObject<SoundEvent> STAFF_RADIO_ACK=register("staff_radio_ack");
    public static final RegistryObject<SoundEvent> LAUNCH_ELECTRIC_BURST_R53=registerFixed("launch_electric_burst_r53",192);
    public static final RegistryObject<SoundEvent> LAUNCH_RAIL_FRICTION_R53=registerFixed("launch_rail_friction_r53",128);
    // R66, owner-selected 2026-11-30 (Codex original synthesis): the six surfacing cues (LaunchAudioR66) and the
    // A.T. Field's deploy and heavy hit (AtFieldAudioR66), the only two field sounds. Level, reach and subtitle are
    // set in sounds.json; the files are the masters, never re-encoded.
    public static final java.util.Map<com.projectseele.world.LaunchAudioR66.Cue,RegistryObject<SoundEvent>> LAUNCH=launchCues();
    private static java.util.Map<com.projectseele.world.LaunchAudioR66.Cue,RegistryObject<SoundEvent>> launchCues()
    {
        var result=new java.util.EnumMap<com.projectseele.world.LaunchAudioR66.Cue,RegistryObject<SoundEvent>>(com.projectseele.world.LaunchAudioR66.Cue.class);
        for(var cue:com.projectseele.world.LaunchAudioR66.Cue.values())result.put(cue,registerFixed(cue.event,cue.reach));
        return java.util.Collections.unmodifiableMap(result);
    }
    public static final RegistryObject<SoundEvent> AT_DEPLOY=registerFixed("at_deploy",com.projectseele.combat.AtFieldCueRulesR66.DEPLOY_REACH);
    public static final RegistryObject<SoundEvent> AT_HEAVY_HIT=registerFixed("at_heavy_hit",com.projectseele.combat.AtFieldCueRulesR66.HIT_REACH);

    public static final java.util.Map<String,RegistryObject<SoundEvent>> FACILITY=facilitySounds();
    private static java.util.Map<String,RegistryObject<SoundEvent>> facilitySounds()
    {
        var result=new java.util.LinkedHashMap<String,RegistryObject<SoundEvent>>();
        for(String name:new String[]{"facility_rail_motion","facility_hydraulic","facility_hydraulic_charge_r48","facility_hydraulic_launch","facility_lock","facility_catapult","facility_siren",
                "pa_prepare","pa_insert","pa_lock","pa_drain","pa_transfer","pa_ready","pa_recover","pa_return","pa_fill","pa_standby","pa_fault","pa_3","pa_2","pa_1","pa_launch","pa_door_open","pa_door_close",
                "pa_signal_r30","pa_blue_r30","pa_alert_r30","pa_combat_r31"})
        {
            float range=switch(name)
            {case "facility_hydraulic_charge_r48" -> 96;case "facility_hydraulic_launch","facility_catapult" -> 128;default -> 220;};
            result.put(name,registerFixed(name,range));
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    /** Ritsuko's reports of the MAGI vote (MagiReportR66), by line. */
    public static final java.util.Map<String,RegistryObject<SoundEvent>> MAGI_REPORTS=magiReports();
    private static java.util.Map<String,RegistryObject<SoundEvent>> magiReports()
    {
        var result=new java.util.LinkedHashMap<String,RegistryObject<SoundEvent>>();
        for(String line:new String[]{"angel","launch_0","launch_1","launch_2","launch_no","shot","shot_wait","shot_no","city_down","city_up"})
            result.put(line,registerFixed("magi_report_"+line,160));
        return java.util.Collections.unmodifiableMap(result);
    }

    /** Dedicated positional room recordings; ordinary facility and phone events stay dry. */
    public static final java.util.Map<String,RegistryObject<SoundEvent>> HANGAR_PA=hangarPa();
    private static java.util.Map<String,RegistryObject<SoundEvent>> hangarPa()
    {
        var result=new java.util.LinkedHashMap<String,RegistryObject<SoundEvent>>();
        for(String original:new String[]{"pa_prepare", "pa_insert", "pa_lock", "pa_drain", "pa_transfer", "pa_ready", "pa_recover", "pa_return", "pa_fill", "pa_standby", "pa_fault", "pa_door_open", "pa_door_close", "pa_3", "pa_2", "pa_1", "pa_launch", "pa_combat_r31"})
        {
            String name="hangar_"+original+"_r46";
            result.put(original,SOUNDS.register(name,()->SoundEvent.createFixedRangeEvent(
                    new ResourceLocation(ProjectSeele.MODID,name),220)));
        }
        return java.util.Collections.unmodifiableMap(result);
    }

    private static RegistryObject<SoundEvent> register(String name)
    {
        return SOUNDS.register(name,
                () -> (name.startsWith("eva_")&&!name.startsWith("eva_cockpit")&&!name.equals("eva_drive_loop"))||name.startsWith("shamshel_")
                        ? SoundEvent.createFixedRangeEvent(new ResourceLocation(ProjectSeele.MODID,name),192)
                        : SoundEvent.createVariableRangeEvent(new ResourceLocation(ProjectSeele.MODID, name)));
    }
    private static RegistryObject<SoundEvent> registerFixed(String name,float range)
    {return SOUNDS.register(name,()->SoundEvent.createFixedRangeEvent(new ResourceLocation(ProjectSeele.MODID,name),range));}
}
