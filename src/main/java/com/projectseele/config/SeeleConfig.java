package com.projectseele.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * All balance numbers live here so tuning never needs a rebuild. Defaults
 * mirror the Phase-1 table in CLAUDE.md; change them in
 * config/projectseele-common.toml (numbers) or -client.toml (visual toggles).
 */
public final class SeeleConfig
{
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final ForgeConfigSpec.BooleanValue GEOFRONT_FAR_VIEW;
    public static final ForgeConfigSpec.DoubleValue GEOFRONT_FAR_LIGHT;
    // ----- R66 command room battle screens -----
    public static final ForgeConfigSpec.BooleanValue BATTLE_SCREENS;
    public static final ForgeConfigSpec.BooleanValue BATTLE_BROADCAST;
    public static final ForgeConfigSpec.BooleanValue STAFF_CONSOLES;
    public static final ForgeConfigSpec.BooleanValue RESERVE_CREW;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_RENDER;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_WITH_SHADERS;
    public static final ForgeConfigSpec.IntValue BROADCAST_FPS;
    public static final ForgeConfigSpec.IntValue BROADCAST_WIDTH;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_WINDOW_SIZE;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_SHADOWS;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_ASYNC_READBACK;
    public static final ForgeConfigSpec.BooleanValue BROADCAST_ONLY_IN_VIEW;
    public static final ForgeConfigSpec.BooleanValue COMMAND_LAUNCH_TRACK;
    public static final ForgeConfigSpec.IntValue BATTLE_MAP_FPS;
    public static final ForgeConfigSpec.ConfigValue<String> LANCE_FORK_SHARE;

    // ----- common: performance rescue -----
    public static final ForgeConfigSpec.BooleanValue RESCUE_MODE;
    public static final ForgeConfigSpec.BooleanValue LIVE_COCKPIT_VIDEO;
    public static final ForgeConfigSpec.BooleanValue DUMMY_PILOT_VIDEO;
    public static final ForgeConfigSpec.BooleanValue VIDEO_FRAME_RELAY;
    public static final ForgeConfigSpec.BooleanValue DYNAMIC_TOKYO3_RETRACTION;
    public static final ForgeConfigSpec.BooleanValue DYNAMIC_LCL_BLOCKS;
    public static final ForgeConfigSpec.BooleanValue DYNAMIC_BRIDGE_BLOCKS;
    public static final ForgeConfigSpec.BooleanValue RUNTIME_WORLD_REPAIR;
    public static final ForgeConfigSpec.BooleanValue TRANSPARENT_GEOFRONT_SHELL;

    // ----- common: Ramiel -----
    public static final ForgeConfigSpec.DoubleValue RAMIEL_MAX_HEALTH;
    public static final ForgeConfigSpec.DoubleValue RAMIEL_ARMOR;
    public static final ForgeConfigSpec.DoubleValue RAMIEL_AT_FIELD_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue BEAM_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue BEAM_EXPLOSION_RADIUS;
    public static final ForgeConfigSpec.IntValue BEAM_CHARGE_TICKS;
    public static final ForgeConfigSpec.IntValue BEAM_CHARGE_TICKS_ENRAGED;
    public static final ForgeConfigSpec.IntValue BEAM_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue YASHIMA_BEAM_CHARGE_TICKS;
    public static final ForgeConfigSpec.IntValue YASHIMA_BEAM_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue BEAM_RANGE;
    public static final ForgeConfigSpec.DoubleValue DRILL_DAMAGE;
    public static final ForgeConfigSpec.IntValue DRILL_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.BooleanValue ALARM_ENABLED;

    // ----- common: positron rifle -----
    public static final ForgeConfigSpec.DoubleValue RIFLE_DAMAGE;
    public static final ForgeConfigSpec.IntValue RIFLE_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.DoubleValue RIFLE_RANGE;

    // ----- common: EVA Unit-01 -----
    public static final ForgeConfigSpec.DoubleValue EVA_MAX_HEALTH;
    // ----- common: EVA gait (R64) -----
    public static final ForgeConfigSpec.DoubleValue EVA_WALK_SPEED_SCALE;
    public static final ForgeConfigSpec.DoubleValue EVA_WALK_CADENCE_SCALE;
    public static final ForgeConfigSpec.DoubleValue EVA_RUN_SPEED_SCALE;
    public static final ForgeConfigSpec.DoubleValue EVA_RUN_CADENCE_SCALE;
    public static final ForgeConfigSpec.DoubleValue EVA_SPRINT_CADENCE_SCALE;
    // ----- common: EVA movement model (R64, M1) -----
    public static final ForgeConfigSpec.ConfigValue<String> EVA_MOTION_MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> EVA_GAIT_TIER;
    public static final ForgeConfigSpec.DoubleValue EVA_JUMP_HEIGHT;
    public static final ForgeConfigSpec.ConfigValue<String> EVA_COMBAT_MODEL;
    public static final ForgeConfigSpec.ConfigValue<String> EVA_HIT_STOP;
    public static final ForgeConfigSpec.ConfigValue<String> EVA_COMBAT_FLOW;
    public static final ForgeConfigSpec.BooleanValue EVA_COMBAT_EVADE_STRING;
    public static final ForgeConfigSpec.BooleanValue EVA_COMBAT_RUN_CHARGE;
    public static final ForgeConfigSpec.DoubleValue EVA_SWORD_LIGHT_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue EVA_SWORD_HEAVY_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue EVA_RIFLE_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue EVA_RIFLE_RANGE;
    public static final ForgeConfigSpec.IntValue EVA_RIFLE_INTERVAL_TICKS;

    // ----- common: positron sniper cannon (EVA weapon) -----
    public static final ForgeConfigSpec.IntValue CANNON_CHARGE_TICKS;
    public static final ForgeConfigSpec.DoubleValue CANNON_RANGE;
    public static final ForgeConfigSpec.IntValue CANNON_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue ARMAMENT_TOWER_LOCK_TICKS;
    public static final ForgeConfigSpec.IntValue ARMAMENT_TOWER_DOOR_TICKS;
    public static final ForgeConfigSpec.IntValue ARMAMENT_TOWER_IDLE_RECALL_SECONDS;
    public static final ForgeConfigSpec.DoubleValue CANNON_MOB_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue CANNON_CORE_DAMAGE;
    public static final ForgeConfigSpec.DoubleValue CANNON_EXPLOSION_RADIUS;
    public static final ForgeConfigSpec.DoubleValue CANNON_BLAST_DAMAGE;
    public static final ForgeConfigSpec.IntValue CANNON_TERRAIN_RADIUS;
    public static final ForgeConfigSpec.IntValue CANNON_CRATER_DEPTH;

    // ----- common: strategic explosions -----
    public static final ForgeConfigSpec.IntValue N2_ARM_TICKS;
    public static final ForgeConfigSpec.IntValue STRATEGIC_BLOCKS_PER_TICK;
    public static final ForgeConfigSpec.BooleanValue STRATEGIC_CRATERS;
    // ----- common: LCL -----
    public static final ForgeConfigSpec.DoubleValue LCL_HEAL_AMOUNT;
    public static final ForgeConfigSpec.IntValue LCL_HEAL_INTERVAL_TICKS;
    public static final ForgeConfigSpec.BooleanValue LCL_ITEMS_PERSIST;

    // ----- common: EVA power -----
    public static final ForgeConfigSpec.IntValue EVA_POWER_CAPACITY_TICKS;
    public static final ForgeConfigSpec.IntValue UMBILICAL_CABLE_LENGTH;
    public static final ForgeConfigSpec.IntValue UMBILICAL_PLUG_REACH;
    public static final ForgeConfigSpec.BooleanValue UMBILICAL_AUTO_PLUG;
    public static final ForgeConfigSpec.IntValue EVA_POWER_RECHARGE_SECONDS;
    public static final ForgeConfigSpec.DoubleValue UMBILICAL_SEVER_HIT_FRACTION;
    public static final ForgeConfigSpec.DoubleValue UMBILICAL_SEVER_REAR_HIT_FRACTION;
    public static final ForgeConfigSpec.DoubleValue UMBILICAL_REPAIR_PER_SECOND;

    // ----- common: EVA pilot synchronization -----
    public static final ForgeConfigSpec.BooleanValue EVA_STORY_DISPLAY;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_INITIAL;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_MAX;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_DRIVE_GAIN_PER_MINUTE;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_ANGEL_KILL_GAIN;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_MAX_MOBILITY_BONUS;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_MAX_ATTACK_SPEED_BONUS;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_FEEDBACK_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue EVA_SYNC_MAX_FEEDBACK_FRACTION;

    // ----- common: EVA Unit-01 berserk -----
    public static final ForgeConfigSpec.IntValue EVA_BERSERK_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue EVA_BERSERK_RECOVERY_TICKS;
    public static final ForgeConfigSpec.DoubleValue EVA_BERSERK_HEALTH_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue EVA_BERSERK_SYNC_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue EVA_BERSERK_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.IntValue EVA_BERSERK_TARGET_RANGE;

    public static final ForgeConfigSpec.DoubleValue PLUG_SOCKET_HEIGHT;
    public static final ForgeConfigSpec.DoubleValue PLUG_SOCKET_REAR_OFFSET;
    public static final ForgeConfigSpec.DoubleValue PLUG_APPROACH_CLEARANCE;
    public static final ForgeConfigSpec.DoubleValue PLUG_APPROACH_HEIGHT;
    public static final ForgeConfigSpec.BooleanValue PLUG_MECHANICAL_ARM;
    public static final ForgeConfigSpec.BooleanValue ALL_PLAYERS_AUTHORIZED;

    // ----- client -----
    public static final ForgeConfigSpec.BooleanValue ALARM_VIGNETTE;
    public static final ForgeConfigSpec.DoubleValue FX_INTENSITY;
    public static final ForgeConfigSpec.IntValue SMALL_ENTITY_SHADOW_DISTANCE;
    public static final ForgeConfigSpec.IntValue MEDIUM_ENTITY_SHADOW_DISTANCE;
    public static final ForgeConfigSpec.IntValue VIDEO_TARGET_FPS;
    public static final ForgeConfigSpec.IntValue VIDEO_CAPTURE_WIDTH;
    public static final ForgeConfigSpec.DoubleValue VIDEO_JPEG_QUALITY;
    public static final ForgeConfigSpec.IntValue VIDEO_FRAME_BUDGET_KIB;
    public static final ForgeConfigSpec.BooleanValue COCKPIT_INTERIOR;
    public static final ForgeConfigSpec.DoubleValue COCKPIT_STEADY_VIEW;
    public static final ForgeConfigSpec.BooleanValue COCKPIT_LCL;
    public static final ForgeConfigSpec.DoubleValue COCKPIT_LCL_TINT;
    public static final ForgeConfigSpec.BooleanValue COCKPIT_CHAT_PANEL;
    public static final ForgeConfigSpec.BooleanValue COCKPIT_CANNON_SIGHT;
    public static final ForgeConfigSpec.BooleanValue COCKPIT_LAUNCH_BOARD;
    public static final ForgeConfigSpec.BooleanValue YASHIMA_BLACKOUT;
    public static final ForgeConfigSpec.BooleanValue SURFACE_DAY_NIGHT;
    public static final ForgeConfigSpec.BooleanValue FAR_TOWERS_FROM_DH;
    public static final ForgeConfigSpec.BooleanValue CITY_SHELLS_THROUGH_DH;
    public static final ForgeConfigSpec.BooleanValue MOVING_CONTRAPTION_SHADER_TERRAIN;
    public static final ForgeConfigSpec.BooleanValue DIEGETIC_COCKPIT_HUD;
    public static final ForgeConfigSpec.DoubleValue HANGAR_LCL_DENSITY;

    static
    {
        ForgeConfigSpec.Builder common = new ForgeConfigSpec.Builder();

        common.push("performance");
        RESCUE_MODE = common
                .comment("Master safety switch for legacy Project SEELE worlds.",
                        "When true, all expensive runtime features below stay off even if an old config enables them.")
                .define("rescueMode", false);
        LIVE_COCKPIT_VIDEO = common
                .comment("Allow a real pilot client to read back and upload cockpit frames.",
                        "Ignored while rescueMode is true.")
                .define("liveCockpitVideo", true);
        DUMMY_PILOT_VIDEO = common
                .comment("Allow the server to raycast and encode synthetic pilot frames.",
                        "Ignored while rescueMode is true.")
                .define("dummyPilotVideo", true);
        VIDEO_FRAME_RELAY = common
                .comment("Allow the server to relay cockpit PNG frames to command-room viewers.",
                        "Ignored while rescueMode is true.")
                .define("videoFrameRelay", true);
        DYNAMIC_TOKYO3_RETRACTION = common
                .comment("Allow Tokyo-3 towers to rewrite world blocks while moving.",
                        "Ignored while rescueMode is true.")
                .define("dynamicTokyo3Retraction", true);
        DYNAMIC_LCL_BLOCKS = common
                .comment("Allow cage LCL levels to be animated with block writes.",
                        "Ignored while rescueMode is true.")
                .define("dynamicLclBlocks", true);
        DYNAMIC_BRIDGE_BLOCKS = common
                .comment("Allow boarding bridges and EVA carriers to animate with block writes.",
                        "Ignored while rescueMode is true.")
                .define("dynamicBridgeBlocks", true);
        RUNTIME_WORLD_REPAIR = common
                .comment("Allow gameplay paths to repair or rebuild facility geometry.",
                        "Keep false; explicit administrator setup commands own generation.")
                .define("runtimeWorldRepair", false);
        TRANSPARENT_GEOFRONT_SHELL = common
                .comment("Build the non-ticking transparent GeoFront skyweave sphere.",
                        "This uses Project SEELE's static weave, not Ars Nouveau's per-block tile entity.")
                .define("transparentGeoFrontShell", true);
        common.pop();

        common.push("ramiel");
        RAMIEL_MAX_HEALTH = common
                .comment("Ramiel max health.")
                .defineInRange("maxHealth", 350.0D, 1.0D, 10000.0D);
        RAMIEL_ARMOR = common
                .comment("Ramiel armor points.")
                .defineInRange("armor", 6.0D, 0.0D, 30.0D);
        RAMIEL_AT_FIELD_MULTIPLIER = common
                .comment("Ramiel A.T. Field durability as a multiple of its real health.",
                        "Only EVA melee can damage this pool while the core is sealed.")
                .defineInRange("atFieldHealthMultiplier", 5.0D, 0.0D, 20.0D);
        BEAM_DAMAGE = common
                .comment("Positron beam damage per hit. Nuke-grade: two hits cripple an EVA.")
                .defineInRange("beamDamage", 120.0D, 0.0D, 1000.0D);
        BEAM_EXPLOSION_RADIUS = common
                .comment("Explosion radius at the beam impact point.")
                .defineInRange("beamExplosionRadius", 28.0D, 1.0D, 48.0D);
        BEAM_CHARGE_TICKS = common
                .comment("Beam charge-up time in ticks (phase one).")
                .defineInRange("beamChargeTicks", 50, 5, 400);
        BEAM_CHARGE_TICKS_ENRAGED = common
                .comment("Beam charge-up time in ticks while below 40% health.")
                .defineInRange("beamChargeTicksEnraged", 30, 5, 400);
        BEAM_COOLDOWN_TICKS = common
                .comment("Cooldown between beam shots in ticks.")
                .defineInRange("beamCooldownTicks", 90, 10, 2000);
        YASHIMA_BEAM_CHARGE_TICKS = common
                .comment("Operation Yashima warning and charge duration, including phase two. 20 ticks per second.")
                .defineInRange("yashimaBeamChargeTicks", 160, 20, 1200);
        YASHIMA_BEAM_COOLDOWN_TICKS = common
                .comment("Operation Yashima recovery time after each beam. 20 ticks per second.")
                .defineInRange("yashimaBeamCooldownTicks", 600, 20, 2400);
        BEAM_RANGE = common
                .comment("Beam sniping range in blocks.")
                .defineInRange("beamRange", 64.0D, 8.0D, 256.0D);
        DRILL_DAMAGE = common
                .comment("Drill damage per hit (one hit every 10 ticks inside the column).")
                .defineInRange("drillDamage", 4.0D, 0.0D, 1000.0D);
        DRILL_COOLDOWN_TICKS = common
                .comment("Cooldown between drill descents in ticks.")
                .defineInRange("drillCooldownTicks", 300, 20, 6000);
        ALARM_ENABLED = common
                .comment("Whether Angels acquiring a player target raises the server-wide alarm.")
                .define("alarmEnabled", true);
        common.pop();

        common.push("positron_rifle");
        RIFLE_DAMAGE = common
                .comment("Positron rifle damage per shot.")
                .defineInRange("damage", 16.0D, 0.0D, 1000.0D);
        RIFLE_COOLDOWN_TICKS = common
                .comment("Positron rifle cooldown in ticks.")
                .defineInRange("cooldownTicks", 25, 1, 1200);
        RIFLE_RANGE = common
                .comment("Positron rifle hitscan range in blocks.")
                .defineInRange("range", 96.0D, 8.0D, 256.0D);
        common.pop();

        common.push("eva_unit01");
        EVA_MAX_HEALTH = common
                .comment("EVA Unit-01 max health. Tuned to survive two nuke beams and die to the third.")
                .defineInRange("maxHealth", 300.0D, 1.0D, 10000.0D);
        common.pop();

        common.push("eva_gait");
        EVA_WALK_SPEED_SCALE = common
                .comment("Walking speed of a piloted EVA, times the built-in one (Unit-00 19.4, Unit-01 22.6, Unit-02 25.7 blocks a second).",
                        "A foot on the ground slides backward unless speed and cadence fit the stride of the gait.",
                        "What is left of the slide, as a share of what the body covers: about 2.4 * walkCadenceScale / walkSpeedScale - 1",
                        "(1.4 with both at 1; 0 when the speed scale is 2.4 times the cadence scale).",
                        "A first pair to try: walkSpeedScale 1.4 with walkCadenceScale 0.75 (about 0.3 left).")
                .defineInRange("walkSpeedScale", 1.0D, 0.25D, 4.0D);
        EVA_WALK_CADENCE_SCALE = common
                .comment("Steps a second at a walk, times the built-in cadence (Unit-01: 1.9 steps a second).")
                .defineInRange("walkCadenceScale", 1.0D, 0.2D, 2.0D);
        EVA_RUN_SPEED_SCALE = common
                .comment("Running speed, times the built-in one (Unit-00 34.6, Unit-01 41.9, Unit-02 47.8 blocks a second). The fast run is a multiple of it.",
                        "What is left of the slide: about 2.7 * runCadenceScale / runSpeedScale - 1 (1.7 with both at 1).",
                        "A first pair to try: runSpeedScale 1.4 with runCadenceScale 0.75 (about 0.45 left).")
                .defineInRange("runSpeedScale", 1.0D, 0.25D, 4.0D);
        EVA_RUN_CADENCE_SCALE = common
                .comment("Steps a second at a run, times the built-in cadence (Unit-01: 2.8 steps a second).")
                .defineInRange("runCadenceScale", 1.0D, 0.2D, 2.0D);
        EVA_SPRINT_CADENCE_SCALE = common
                .comment("Steps a second at the fast run (dash held), times the cadence it had through R63 (Unit-01: 5.6 steps a second at full speed).",
                        "Its speed does not change with this. 0.7 since R64, where a foot on the ground stands about still; 1 is the old cadence.")
                .defineInRange("sprintCadenceScale", 0.7D, 0.2D, 1.5D);
        common.pop();

        common.push("eva_motion");
        EVA_MOTION_MODEL = common
                .comment("How a piloted EVA moves. legacy: as up to R63. planted: a foot on the ground stays where it was set down,",
                        "the body is carried by its feet, and it gathers way, brakes and turns with weight (Unit-01 only for now;",
                        "the other Units keep the old model). The server's value goes for everyone on it. In game: /seele motion.")
                .defineInList("model", "planted", java.util.List.of("legacy", "planted"));
        EVA_GAIT_TIER = common
                .comment("The planted model's gait, Unit-01's speed in blocks a second and its steps a second:",
                        "A: walk 32 at 1.35, run 66 at 2.0 (steps of 0.8 leg).",
                        "B: walk 43 at 1.78, run 88 at 2.68 (the cadence up to R63, so nearly twice its speed).",
                        "C: walk 22.6 at 1.25, run 41.9 at 1.75 (the speeds up to R63, in small steps).",
                        "The fast run is 189 at 3.8 in all three. Up to R63: walk 22.6 at 1.78, run 41.9 at 2.68, the feet sliding.")
                .defineInList("gaitTier", "A", java.util.List.of("A", "B", "C"));
        EVA_JUMP_HEIGHT = common
                .comment("How high a Unit of the planted model jumps: blocks from the ground to the top of its jump (a Unit stands 60",
                        "tall). 90 since R64, one and a half times its height. 0 keeps the jump as up to R63 (26 blocks). The",
                        "server's value goes for everyone on it. In game: /seele motion jump <blocks>.")
                .defineInRange("jumpHeight", 90D, 0D, 120D);
        common.pop();

        common.push("eva_combat");
        EVA_COMBAT_MODEL = common
                .comment("How a piloted EVA fights. legacy: as up to R63. frames: every blow is a row of frame data (start-up,",
                        "active, recovery, what it cancels into) read by one machine, with the pilot's presses buffered (Unit-01",
                        "with bare hands or the knife for now; the rest keeps the old core). The server's value goes for",
                        "everyone on it. In game: /seele combat. The Angels follow it: under frames Sachiel walks at the Unit, stands",
                        "and regards it, then strikes with the lance and the palm and seizes a blow that misses; Ramiel gathers",
                        "light where it faces its target before it fires; a body driven into a wall or the ground raises dust.")
                .defineInList("model", "frames", java.util.List.of("legacy", "frames"));
        EVA_HIT_STOP = common
                .comment("Under the frames core, the pause at a hit. tiered: by how hard the blow is (light 2 to 3 ticks, heavy 4",
                        "to 6, a finisher 8), both bodies held. flat: as up to R63. In game: /seele combat hitstop.")
                .defineInList("hitStop", "tiered", java.util.List.of("tiered", "flat"));
        EVA_COMBAT_FLOW = common
                .comment("Under the frames core, how a blow is timed and drawn. off: as first built (the server sends the clip's",
                        "place every tick and a client chases it; a hit freezes the pose). on: the parts below but kick. Or any of",
                        "them by name, with commas: clock (a client plays the blow by its own frame time: no late start, an even",
                        "pace at any frame rate), stop (a hit slows the blow for a moment and drops none of it; both bodies are",
                        "held 1 tick for a light blow, 2 medium, 3 heavy, 4 a finisher, where tiered holds 2 to 8), curve (the",
                        "pace does not break between wind-up, blow and recovery; no recovery faster than 1.15 times as captured),",
                        "fade (a blow begun out of another takes its place over a few ticks), stand (with an Angel near the",
                        "Unit takes no guard: it stands as it always stands, a blow comes out of that and goes back into it,",
                        "and a blow left for a step or an evade gives way over six ticks), step (the kick is the hard kick the",
                        "Unit has always had, played at an even pace from the stand and back to it: it changes feet, drives",
                        "forward over the standing foot, which stays where it is set down, and lands on the kicking foot; with",
                        "a mark far off it steps in first, up to 15 blocks, with up to three ticks more start-up; a foot",
                        "leaving the ground in a blow is eased out of its place; the pilot's own client moves the body by the",
                        "row's clock a tick ahead, in time with the pose; with curve and clock), kick (not part of on: in place",
                        "of the hard kick, the front kick written for R64: one motion from a stand and back, the standing foot",
                        "never moving, and with step a stride of ten blocks before it; with curve), body (bare hands are the",
                        "Unit's own blows in place of a boxer's: the light press is a pounce, then a knee, then the two-fisted",
                        "slam; out of a run it is a charge with the shoulder; a held Angel is beaten on with the light press",
                        "and thrown with the heavy one; with stand, curve, clock and step).",
                        "In game: /seele combat flow.")
                .define("flow", "on", value -> value instanceof String);
        // Owner 2026-11-22: the pounce, knee and slam put the arms inside the chest and are not a normal attack.
        EVA_COMBAT_EVADE_STRING = common
                .comment("With the body flow, a light press just after an evade starts the pounce, knee, two-fisted slam string.",
                        "Off by default: the press after an evade is a punch.")
                .define("evadeString", false);
        EVA_COMBAT_RUN_CHARGE = common
                .comment("With the body flow, a light press out of a run is the shoulder charge.",
                        "Off by default: the press out of a run is a punch.")
                .define("runCharge", false);
        // Owner 2026-12-01: the sword should hurt more than the knife (it used the knife's 60 / 80).
        EVA_SWORD_LIGHT_DAMAGE = common
                .comment("Damage of a light sword cut, before the Unit's own melee multiplier (Unit-02 x1.2, Unit-00 x0.85).",
                        "The knife's light cut is 60.")
                .defineInRange("swordLightDamage", 90.0D, 1.0D, 10000.0D);
        EVA_SWORD_HEAVY_DAMAGE = common
                .comment("Damage of a heavy sword cut, before the Unit's own melee multiplier. The knife's heavy cut is 80.")
                .defineInRange("swordHeavyDamage", 120.0D, 1.0D, 10000.0D);
        common.pop();

        common.push("eva_pallet_smg");
        EVA_RIFLE_DAMAGE = common
                .comment("Damage per EVA pallet-SMG pulse. Angel A.T. Fields still block it completely.")
                .defineInRange("damage", 22.0D, 0.0D, 10000.0D);
        EVA_RIFLE_RANGE = common
                .comment("Pallet-SMG hitscan range in blocks.")
                .defineInRange("range", 192.0D, 16.0D, 1024.0D);
        EVA_RIFLE_INTERVAL_TICKS = common
                .comment("Minimum ticks between automatic pallet-SMG pulses.")
                .defineInRange("intervalTicks", 2, 1, 40);
        common.pop();

        common.push("positron_cannon");
        CANNON_CHARGE_TICKS = common
                .comment("Hold-to-charge time in ticks before the sniper cannon can fire.")
                .defineInRange("chargeTicks", 60, 5, 400);
        CANNON_RANGE = common
                .comment("Sniper cannon hitscan range in blocks.")
                .defineInRange("range", 512.0D, 32.0D, 1024.0D);
        CANNON_COOLDOWN_TICKS = common
                .comment("Cooldown after a shot in ticks.")
                .defineInRange("cooldownTicks", 200, 1, 6000);
        CANNON_MOB_DAMAGE = common
                .comment("Damage against ordinary targets.")
                .defineInRange("mobDamage", 40.0D, 0.0D, 1000.0D);
        CANNON_CORE_DAMAGE = common
                .comment("Damage when striking an exposed Angel core. Default kills Ramiel in two core",
                        "hits with margin left for its armor reduction.")
                .defineInRange("coreDamage", 210.0D, 0.0D, 100000.0D);
        CANNON_EXPLOSION_RADIUS = common
                .comment("Immediate living-target blast radius at the cannon impact point.")
                .defineInRange("explosionRadius", 36.0D, 0.0D, 96.0D);
        CANNON_BLAST_DAMAGE = common
                .comment("Maximum immediate blast damage at ground zero (separate from the core ray).")
                .defineInRange("blastDamage", 160.0D, 0.0D, 100000.0D);
        CANNON_TERRAIN_RADIUS = common
                .comment("Radius of the staged mountain-carving crater. N2 uses exactly three times this radius.")
                .defineInRange("terrainRadius", 64, 8, 192);
        CANNON_CRATER_DEPTH = common
                .comment("Depth of the staged cannon crater. N2 uses exactly three times this depth.")
                .defineInRange("craterDepth", 32, 4, 128);
        common.pop();

        common.push("armament_tower");
        ARMAMENT_TOWER_LOCK_TICKS = common
                .comment("Spare-weapon towers of Tokyo-3, city raised: ticks the roof locks take to lift, and to drop again.")
                .defineInRange("raisedLockTicks", 24, 1, 400);
        ARMAMENT_TOWER_DOOR_TICKS = common
                .comment("Spare-weapon towers, city raised: ticks the door takes to go up, and to come down.")
                .defineInRange("raisedDoorTicks", 30, 1, 400);
        ARMAMENT_TOWER_IDLE_RECALL_SECONDS = common
                .comment("Seconds a tower stands ready with nobody taking the weapon before it comes in by itself.",
                        "The count does not run during combat and starts again when combat ends. 0: never.")
                .defineInRange("idleRecallSeconds", 180, 0, 3600);
        common.pop();

        common.push("strategic_explosions");
        N2_ARM_TICKS = common
                .comment("Continuous use-key hold required to arm the EVA-carried N2 self-destruct.")
                .defineInRange("n2ArmTicks", 100, 20, 400);
        STRATEGIC_BLOCKS_PER_TICK = common
                .comment("Global terrain-edit budget for staged cannon/N2 craters. Lower values reduce tick spikes.")
                .defineInRange("blocksPerTick", 2048, 128, 20000);
        STRATEGIC_CRATERS = common
                .comment("Whether the positron cannon and the N2 carve craters into the terrain. Off since 2026-12-03 (owner):",
                        "like the Angels' blasts since 12-01 they hurt what they hit and leave the map as it is.")
                .define("carveCraters", false);
        common.pop();

        common.push("lcl");
        LCL_HEAL_AMOUNT = common
                .comment("Health restored to players on each LCL recovery pulse. Set to zero to disable healing.")
                .defineInRange("healAmount", 1.0D, 0.0D, 20.0D);
        LCL_HEAL_INTERVAL_TICKS = common
                .comment("Ticks between LCL recovery pulses. Default 40 ticks is one health point every two seconds.")
                .defineInRange("healIntervalTicks", 40, 1, 1200);
        LCL_ITEMS_PERSIST = common
                .comment("Prevent dropped items submerged in LCL from expiring while they remain in the fluid.")
                .define("itemsPersist", true);
        common.pop();

        common.push("eva_power");
        EVA_POWER_CAPACITY_TICKS = common
                .comment("Internal EVA battery energy. One unit is spent every tick whatever the EVA does (owner 2026-12-02: the battery feeds the restraint armour; running, fighting and the A.T. Field cost nothing more), so 6000 is five minutes.")
                .defineInRange("capacityTicks", 6000, 200, 72000);
        // R66: umbilicalRange (a straight line to any loaded pylon) is retired for the cable below.
        UMBILICAL_CABLE_LENGTH = common
                .comment("Umbilical cable length in blocks, measured along the path the EVA walked from its socket. Past it the plug pulls out; a warning comes at 85%.")
                .defineInRange("cableLength", 256, 64, 1024);
        UMBILICAL_PLUG_REACH = common
                .comment("Horizontal blocks from the EVA within which the pilot's plug key (U) takes a free socket it can see.")
                .defineInRange("plugReach", 24, 4, 64);
        UMBILICAL_AUTO_PLUG = common
                .comment("An unplugged EVA that walks up to (or stands by) a free socket in sight for 1 s plugs itself in; a run past does not. It reaches 40 blocks (the launch exit's), or plugReach if that is longer.",
                        "Not for 30 s after the pilot jettisons with the plug key; never while carried, launching, on the rack, in custody, or in the Dogma climb or lance draw.")
                .define("autoPlug", true);
        EVA_POWER_RECHARGE_SECONDS = common
                .comment("Seconds on the cable or the rack to charge the battery from empty to full.")
                .defineInRange("rechargeSeconds", 5, 1, 120);
        UMBILICAL_SEVER_HIT_FRACTION = common
                .comment("One hull hit of this share of the EVA's maximum health cuts the cable.")
                .defineInRange("severHitFraction", 0.25D, 0.01D, 1.0D);
        UMBILICAL_SEVER_REAR_HIT_FRACTION = common
                .comment("A hull hit of this share of maximum health cuts the cable when it lands within 8 blocks of the plug from behind (120 degrees).")
                .defineInRange("severRearHitFraction", 0.08D, 0.01D, 1.0D);
        UMBILICAL_REPAIR_PER_SECOND = common
                .comment("Hull health restored each second while connected to an umbilical pylon.")
                .defineInRange("repairPerSecond", 1.0D, 0.0D, 20.0D);
        common.pop();

        common.push("eva_synchronization");
        EVA_STORY_DISPLAY = common.comment("Use story synchronization for cockpit and command-room instruments.").define("storyDisplay", true);
        EVA_SYNC_INITIAL = common
                .comment("Initial pilot synchronization percentage and the no-bonus response baseline.")
                .defineInRange("initial", 40.0D, 0.0D, 100.0D);
        EVA_SYNC_MAX = common
                .comment("Maximum persistent pilot synchronization percentage.")
                .defineInRange("maximum", 100.0D, 1.0D, 100.0D);
        EVA_SYNC_DRIVE_GAIN_PER_MINUTE = common
                .comment("Synchronization gained for each active minute in an entry plug.")
                .defineInRange("driveGainPerMinute", 0.25D, 0.0D, 10.0D);
        EVA_SYNC_ANGEL_KILL_GAIN = common
                .comment("Synchronization gained when the pilot deals the killing blow to an Angel.")
                .defineInRange("angelKillGain", 2.5D, 0.0D, 25.0D);
        EVA_SYNC_MAX_MOBILITY_BONUS = common
                .comment("Fractional EVA movement-speed bonus at maximum synchronization. 0.25 is +25 percent.")
                .defineInRange("maxMobilityBonus", 0.25D, 0.0D, 1.0D);
        EVA_SYNC_MAX_ATTACK_SPEED_BONUS = common
                .comment("Fractional melee and pallet-rifle response bonus at maximum synchronization.")
                .defineInRange("maxAttackSpeedBonus", 0.25D, 0.0D, 1.0D);
        EVA_SYNC_FEEDBACK_THRESHOLD = common
                .comment("Synchronization percentage above which real hull damage feeds back into the pilot.")
                .defineInRange("feedbackThreshold", 60.0D, 0.0D, 100.0D);
        EVA_SYNC_MAX_FEEDBACK_FRACTION = common
                .comment("Fraction of actual hull damage transferred to the pilot at maximum synchronization.")
                .defineInRange("maxFeedbackFraction", 0.35D, 0.0D, 1.0D);
        common.pop();

        common.push("eva_berserk");
        EVA_BERSERK_DURATION_TICKS = common
                .comment("Autonomous Unit-01 berserk duration. 900 ticks is 45 seconds.")
                .defineInRange("durationTicks", 900, 20, 7200);
        EVA_BERSERK_RECOVERY_TICKS = common
                .comment("Forced shutdown after berserk. 6000 ticks is five minutes.")
                .defineInRange("recoveryTicks", 6000, 20, 72000);
        EVA_BERSERK_HEALTH_THRESHOLD = common
                .comment("Hull fraction below which a depleted Unit-01 may enter berserk.")
                .defineInRange("healthThreshold", 0.15D, 0.01D, 1.0D);
        EVA_BERSERK_SYNC_THRESHOLD = common
                .comment("Persistent pilot synchronization required to trigger berserk.")
                .defineInRange("syncThreshold", 60.0D, 0.0D, 100.0D);
        EVA_BERSERK_DAMAGE_MULTIPLIER = common
                .comment("Autonomous claw damage multiplier during berserk.")
                .defineInRange("damageMultiplier", 2.5D, 0.1D, 20.0D);
        EVA_BERSERK_TARGET_RANGE = common
                .comment("Maximum Angel acquisition range for berserk Unit-01.")
                .defineInRange("targetRange", 128, 16, 512);
        common.pop();

        // Where the capsule visibly sits and travels. The mesh is authored in the
        // airframe's own space, so these are the numbers to tune by eye in game
        // rather than in code; they take effect on the next world load.
        common.push("entry_plug");
        PLUG_SOCKET_HEIGHT = common
                .comment("Legacy 30-block authoring height of the dorsal entry-plug socket.",
                        "Runtime multiplies this by the shared 2.0 EVA world scale.")
                .defineInRange("socketHeight", 21.5D, 0.0D, 64.0D);
        PLUG_SOCKET_REAR_OFFSET = common
                .comment("Legacy authoring offset behind the EVA centre.",
                        "Runtime multiplies this by the shared 2.0 EVA world scale.")
                .defineInRange("socketRearOffset", 2.0D, 0.0D, 32.0D);
        PLUG_APPROACH_CLEARANCE = common
                .comment("Clear space the crane holds behind the socket before it drives the plug in.")
                .defineInRange("approachClearance", 7.0D, 0.0D, 32.0D);
        PLUG_APPROACH_HEIGHT = common
                .comment("How far above the socket the crane carries the plug before lowering it in.",
                        "Zero drives it in flat; larger values arrive from overhead like a gantry hoist.")
                .defineInRange("approachHeight", 6.0D, 0.0D, 32.0D);
        PLUG_MECHANICAL_ARM = common
                .comment("Draw the physical crane arm and cables that carry the plug.")
                .define("mechanicalArm", true);
        common.pop();

        common.push("command_room");
        BATTLE_SCREENS = common
                .comment("The NERV command room's main screen shows the wireframe battle map (every Angel and Unit, live) and the",
                        "live broadcast of the Angel, in place of the three pilots' first-person feeds. Off: the three pilot feeds as before.")
                .define("battleScreens", true);
        BATTLE_BROADCAST = common
                .comment("Ask one client that has the battle loaded (an operator whose view reaches it, anyone near it, a pilot last)",
                        "to draw the Angel from a news camera 150-300 blocks away and send it to the command room. Off, or with nobody",
                        "near the battle, that screen shows a plan of the battle map.")
                .define("broadcast", true);
        STAFF_CONSOLES = common
                .comment("The command room's staff work their consoles during launches, recoveries and operations: they press a key as",
                        "each phase begins, type, watch the screen and report. For show only: no press does anything, nothing waits for one.")
                .define("staffConsoles", true);
        RESERVE_CREW = common
                .comment("Four extra operators stand at the reserve hall's keyless desks while a player is near it (nobody is posted",
                        "there). They are never saved with the world. Needs staffConsoles.")
                .define("reserveCrew", false);
        common.pop();

        common.push("multiplayer");
        ALL_PLAYERS_AUTHORIZED = common
                .comment("Treat every non-spectator player as NERV staff (doors, formation, equipment, launch).",
                        "Off: only operators or holders of a NERV card are authorized.")
                .define("allPlayersAuthorized", true);
        common.pop();

        COMMON_SPEC = common.build();

        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        client.push("screen_effects");
        ALARM_VIGNETTE = client
                .comment("Show the pulsing red vignette while the Angel alarm is active.")
                .define("alarmVignette", true);
        FX_INTENSITY = client
                .comment("Global brightness/opacity multiplier for beam and explosion effects (0 disables cross explosions).")
                .defineInRange("fxIntensity", 1.0D, 0.0D, 1.0D);
        YASHIMA_BLACKOUT = client
                .comment("The Yashima operation's night is a blackout: for as long as it lasts the surface is drawn without any block's light (lamps, lit windows), except round the gun's own position. Only this client's picture; the world is not changed.")
                .define("yashimaBlackout", true);
        SURFACE_DAY_NIGHT = client
                .comment("The surface of the GeoFront dimension (Tokyo-3 and Hakone, the camera at y -128 or higher) follows the world's clock: dusk, a dark night with the city's lights and roof beacons, dawn. Off: fixed noon there as before. The GeoFront cavern keeps its fixed light either way. Only this client's picture; the world and its time are not changed.")
                .define("surfaceDayNight", true);
        FAR_TOWERS_FROM_DH = client
                .comment("Tokyo-3's surveyed towers beyond the render distance are drawn by Distant Horizons from its own data, with the shader pack's light like the near towers, whenever the city is at rest. The flat-coloured skyline shells stand in only while towers move or are down, during an Angel alert, the Yashima night and its restore, and for a tower Distant Horizons last saw down. Off: the shells always stand in (R66 before 12-02).")
                .define("farTowersFromDistantHorizons", true);
        CITY_SHELLS_THROUGH_DH = client
                .comment("Where a far Tokyo-3 tower is a stand-in shell (while towers move or are down, during an Angel alert, the Yashima night and its restore), Distant Horizons draws the shell as solid boxes in its own pass: lit, fogged and graded by the shader pack like DH's far buildings, hidden by the far terrain, sinking into its shaft. Off: the shells are drawn flat over the finished picture (R66 before 12-03). Needs Distant Horizons with generic rendering on; without it the flat shells stay.")
                .define("cityShellsThroughDistantHorizons", true);
        MOVING_CONTRAPTION_SHADER_TERRAIN = client
                .comment("With a shader pack, a moving Create contraption (a Tokyo-3 tower while it sinks or rises) is drawn by the pack's own terrain programs, with its glass, the pack's block ids and the light inside the tower, like the same tower at rest. Off: Create's fallback for shader packs, which draws the whole tower as one moving block (cream walls, no glass, flat light). Only this client's picture.")
                .define("movingContraptionsShaderTerrain", true);
        DIEGETIC_COCKPIT_HUD = client
                .comment("First person in the entry plug: the readouts (power, the Unit, comms, warnings, the eject question, the cabin sequence) are windows on the plug's display, in its frame of beams and irregular panes, with the aim drawn on the forward pane. Off: the flat overlays of R64/R65 on the screen, no frame.")
                .define("diegeticCockpitHud", true);
        HANGAR_LCL_DENSITY = client
                .comment("How thick the LCL in the EVA cages looks: the higher, the deeper its orange and the sooner a submerged Unit is lost in it.",
                        "Same unit as the LCL depth fog of the SEELE shader pack (tools/shader_lcl_water_r66.py --density): d blocks under the surface, 1 - 0.75 * exp(-0.075 * density * d) of the armour is hidden.",
                        "Without a shader pack this sets both the colour and that depth law; with one, the colour, while the depth fog is the pack's own.",
                        "5 = light, 8 = medium, 12 = thick. Only this client's picture.")
                .defineInRange("hangarLclDensity", 8.0D, 1.0D, 24.0D);
        client.pop();
        client.push("shadows");
        SMALL_ENTITY_SHADOW_DISTANCE = client
                .comment("With a shader pack: entities under 4 blocks across cast no shadow beyond this many blocks from the camera.",
                        "Evangelions, Angels and this mod's own entities always cast one. 0 keeps every shadow.")
                .defineInRange("smallEntityShadowDistance", 64, 0, 512);
        MEDIUM_ENTITY_SHADOW_DISTANCE = client
                .comment("The same for entities from 4 to under 12 blocks across, such as vehicles. 0 keeps every shadow.")
                .defineInRange("mediumEntityShadowDistance", 128, 0, 512);
        client.pop();
        client.push("cockpit_video");
        VIDEO_TARGET_FPS=client.comment("Target optical-feed frame rate; stale work is dropped instead of queued.")
                .defineInRange("targetFps",15,5,20);
        VIDEO_CAPTURE_WIDTH=client.comment("Optical capture width, rounded to 16 pixels; height is 16:9.")
                .defineInRange("captureWidth",1280,640,1920);
        VIDEO_JPEG_QUALITY=client.comment("Preferred JPEG quality. Compression adapts if a frame exceeds its byte budget.")
                .defineInRange("quality",.86D,.35D,.94D);
        VIDEO_FRAME_BUDGET_KIB=client.comment("Per-frame budget below the transport ceiling. High-detail frames reduce quality or resolution to fit.")
                .defineInRange("frameBudgetKiB",384,64,768);
        client.pop();
        client.push("cockpit");
        COCKPIT_INTERIOR = client
                .comment("First person while piloting: draw the plug's inside (the seat's front, the two control yokes and the pilot's hands).")
                .define("interior", true);
        COCKPIT_STEADY_VIEW = client
                .comment("First person while piloting: how much steadier the view is than the Unit's head (0 rides the head as before, 1 as designed).")
                .defineInRange("steadyView", 1.0D, 0.0D, 1.0D);
        COCKPIT_LCL = client
                .comment("Show the LCL filling the plug on boarding, its trace while piloting, and its running out on leaving.")
                .define("lcl", true);
        COCKPIT_LCL_TINT = client
                .comment("How strongly the settled LCL colours the view while piloting (1 as designed, 0 none).")
                .defineInRange("lclTint", 1.0D, 0.0D, 2.0D);
        COCKPIT_CHAT_PANEL = client
                .comment("First person in the plug: show the chat as a small window in the upper right corner, each line tagged with its source, instead of the game's chat (which stays as it is with the chat opened, outside the plug and in third person).")
                .define("chatPanel", true);
        COCKPIT_CANNON_SIGHT = client
                .comment("First person in the plug: the positron cannon is aimed through the sight that comes down over the pilot (marks for the barrel, the charge and the target's core, the shot's figures, the gun's service). Off: the scope of R63.")
                .define("cannonSight", true);
        COCKPIT_LAUNCH_BOARD = client
                .comment("First person in the plug: the launch board, an upright console at the right under the comms console: the three Units as points of their colours on their lines from the cage through the transfer to the launch shaft, and their states, while a Unit is launching or being recovered. Its key (I unless rebound) shows and hides it, and sets this.")
                .define("launchBoard", true);
        client.pop();

        client.push("command_room");
        BROADCAST_RENDER = client
                .comment("When the server asks, this client draws the command room's live broadcast: one more view of the world",
                        "from the news camera, a few times a second, at low resolution. Needs Embeddium; off, the server asks someone else.")
                .define("broadcastRender", true);
        BROADCAST_WITH_SHADERS = client
                .comment("Also draw the broadcast while a shader pack is in use. Each broadcast frame then runs the whole shader pipeline",
                        "(composites, and the shadow map with broadcastShadows) once more: with broadcastWindowSize on and broadcastShadows off",
                        "a frame with a broadcast pass took about 17 ms longer than the others at 1920x1080 (R66 review rig, 2026-12-06).")
                .define("broadcastWithShaders", true);
        BROADCAST_FPS = client
                .comment("Broadcast frames drawn per second when this client is the camera.")
                .defineInRange("broadcastFps", 2, 1, 6);
        BROADCAST_WIDTH = client
                .comment("Broadcast frame width in pixels, rounded to 16; height is 16:9.")
                .defineInRange("broadcastWidth", 640, 320, 960);
        BROADCAST_WINDOW_SIZE = client
                .comment("With a shader pack: draw each broadcast frame at the size of the game window and shrink it to broadcastWidth on the graphics card.",
                        "A shader pack keeps one set of buffers at the window's size; a frame of any other size makes it resize all of",
                        "them, and back again for the next frame (about 20 ms at 1920x1080). A window that is not 16:9 gives its middle 16:9.")
                .define("broadcastWindowSize", true);
        BROADCAST_SHADOWS = client
                .comment("With a shader pack: also draw the pack's shadow map for each broadcast frame. Off, broadcast frames skip that pass",
                        "and show no cast shadows (everything sunlit); the frames you play in keep theirs. Needs OpenGL 4.4, else ignored.",
                        "These broadcast switches take effect when this file is saved, without a restart.")
                .define("broadcastShadows", false);
        BROADCAST_ASYNC_READBACK = client
                .comment("Collect each broadcast frame from the graphics card one frame later instead of waiting for the card to finish it.")
                .define("broadcastAsyncReadback", false);
        BROADCAST_ONLY_IN_VIEW = client
                .comment("Single player only: draw broadcast frames while the main screen is in view; out of view, one frame every",
                        "four seconds keeps the broadcast with this client. On a server or a world opened to LAN every frame is drawn,",
                        "since another player may be watching.")
                .define("broadcastOnlyInView", true);
        COMMAND_LAUNCH_TRACK = client
                .comment("The launch-track screen beside the hologram table: the three Units as points on their real launch routes, seen",
                        "from the side, with their states under them. In the room, the cockpit board's key (I unless rebound) shows and",
                        "hides it, for this client only.")
                .define("launchTrack", true);
        BATTLE_MAP_FPS = client
                .comment("How often the command room's wireframe battle map is redrawn (on a background thread) while it is on screen.")
                .defineInRange("mapFps", 4, 1, 10);
        client.pop();

        client.push("lance");
        LANCE_FORK_SHARE = client
                .comment("Share of the Lance of Longinus taken by its two-pronged head, held and in Lilith (owner's choice, R66):",
                        "original (the model's own, 34%), 25 (the owner's pick, 2026-11-30), 20 or 15. The point, the butt and the length (68 blocks) stay; only the",
                        "fork is shorter and the shaft longer. Changes show at once; a variant missing from the private pack falls back.")
                .defineInList("forkShare", "25", java.util.List.of("original", "25", "20", "15"));
        client.pop();

        client.push("geofront_far_view");
        GEOFRONT_FAR_VIEW = client
                .comment("Inside the GeoFront cavity: draw the baked silhouette of the dome, the hanging city and the floor beyond",
                        "the render distance, in place of the Distant Horizons far view (which cannot hold the cavity and draws the",
                        "unlit hanging towers black). Off: Distant Horizons as before.")
                .define("enabled", true);
        GEOFRONT_FAR_LIGHT = client
                .comment("Brightness of the baked silhouette (1 as baked; the cavity's own ambient light).")
                .defineInRange("light", 1.0D, 0.2D, 2.0D);
        client.pop();
        CLIENT_SPEC = client.build();
    }

    public static boolean rescueMode()
    {
        return RESCUE_MODE.get();
    }

    public static boolean liveCockpitVideoEnabled()
    {
        return !rescueMode() && LIVE_COCKPIT_VIDEO.get();
    }

    public static boolean dummyPilotVideoEnabled()
    {
        return !rescueMode() && DUMMY_PILOT_VIDEO.get();
    }

    public static boolean videoFrameRelayEnabled()
    {
        return !rescueMode() && VIDEO_FRAME_RELAY.get();
    }

    public static boolean battleScreensEnabled()
    {
        return !rescueMode() && BATTLE_SCREENS.get();
    }

    public static boolean dynamicTokyo3RetractionEnabled()
    {
        return !rescueMode() && DYNAMIC_TOKYO3_RETRACTION.get();
    }

    public static boolean dynamicEvaFacilityBlocksEnabled()
    {
        return !rescueMode() && DYNAMIC_LCL_BLOCKS.get()
                && DYNAMIC_BRIDGE_BLOCKS.get();
    }

    public static boolean runtimeWorldRepairEnabled()
    {
        return !rescueMode() && RUNTIME_WORLD_REPAIR.get();
    }

    private SeeleConfig() {}
}
