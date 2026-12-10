package com.projectseele.world;

import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EvaShutdownR30;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.TrainingPilotEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * R66: combat radio speaks at turning points, not on every blow, in the voice of whoever is in the plug.
 * A player pilot hears the command room; an NPC pilot speaks for itself or is called by name. Lines come
 * from data/projectseele/nerv_dialogue/combat_voice.json; each moment has its own cooldown or once-per-fight
 * rule, a unit never speaks twice within a few seconds, and the same line is not picked twice running.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class CombatVoiceR66
{
    public enum Moment
    {
        ENGAGE("engage", -1, 1F, true), FIRST_HIT("first_hit", -1, 1F, false), FIELD_BROKEN("field_broken", 800, 1F, false),
        HIT_TAKEN("hit_taken", 600, .5F, false), HEAVY_DAMAGE("heavy_damage", -1, 1F, true), POWER_LOW("power_low", -1, 1F, true),
        CORE_EXPOSED("core_exposed", 600, 1F, true), TARGET_DOWN("target_down", -1, 1F, true), RETREAT("retreat", -1, 1F, true),
        ALLY_DOWN("ally_down", -1, 1F, true),
        // R66 umbilical (EvaUmbilicalR66): a cut, a jettison or pull-out, a plug after internal power, 85 % of the cable.
        CABLE_CUT("cable_cut", 100, 1F, true), CABLE_PURGED("cable_purged", 200, 1F, true),
        POWER_RESTORED("power_restored", 200, 1F, false), CABLE_LIMIT("cable_limit", 400, 1F, true);

        final String id;
        /** Ticks before the moment may speak again; -1 means once per fight (or until re-armed). */
        final int cooldown;
        final float chance;
        /** Urgent moments do not wait for the unit's short gap after its previous line. */
        final boolean urgent;
        Moment(String id, int cooldown, float chance, boolean urgent)
        { this.id = id; this.cooldown = cooldown; this.chance = chance; this.urgent = urgent; }
    }

    /** {@code power}: null for any power state, else "external" or "internal" (a "cable intact" line is external). */
    record Line(String speaker, String key, String power) {}

    static final Set<String> POWER_STATES = Set.of("external", "internal");

    private static final int GAP = 120, FIGHT_OVER = 3600, TACTIC_COOLDOWN = 500;
    private static final float TACTIC_CHANCE = .4F;
    private static final Set<String> ONCE_TACTICS = Set.of("weapon_approach", "weapon_acquired", "enroute", "returning");
    private static final Map<String, Map<String, List<Line>>> LINES = load();
    private static final Map<EvaUnit01Entity, State> STATES = new WeakHashMap<>();
    private static final Map<ServerLevel, String> PHASES = new WeakHashMap<>();
    private static final Random RANDOM = new Random();

    private static final class State
    {
        String mission = "";
        long next, lastCombat = Long.MIN_VALUE / 2;
        boolean heavyArmed = true, powerArmed = true, down, seen;
        final Set<String> spent = new HashSet<>();
        final Map<String, Long> after = new HashMap<>();
        final Map<String, String> last = new HashMap<>();
    }

    private static Map<String, Map<String, List<Line>>> load()
    {
        try (var stream = CombatVoiceR66.class.getResourceAsStream("/data/projectseele/nerv_dialogue/combat_voice.json"))
        {
            if (stream == null) return Map.of();
            var root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("moments");
            var result = new HashMap<String, Map<String, List<Line>>>();
            for (var moment : root.entrySet())
            {
                var voices = new HashMap<String, List<Line>>();
                for (var voice : moment.getValue().getAsJsonObject().entrySet())
                {
                    var lines = new ArrayList<Line>();
                    for (var item : voice.getValue().getAsJsonArray())
                    {
                        var row = item.getAsJsonObject();
                        String power = row.has("power") ? row.get("power").getAsString() : null;
                        if (power != null && !POWER_STATES.contains(power)) throw new IllegalArgumentException("Unknown power state " + power);
                        lines.add(new Line(row.get("speaker").getAsString(), row.get("line").getAsString(), power));
                    }
                    voices.put(voice.getKey(), List.copyOf(lines));
                }
                result.put(moment.getKey(), Map.copyOf(voices));
            }
            return Map.copyOf(result);
        }
        catch (Exception error) { throw new IllegalStateException("Combat voice lines rejected", error); }
    }

    /** Every line of one moment and voice; checks read the table without a world. */
    static List<Line> lines(String moment, String voice)
    {
        return LINES.getOrDefault(moment, Map.of()).getOrDefault(voice, List.of());
    }

    /** The lines of a pool that may be said in this power state. */
    static List<Line> forPower(List<Line> pool, boolean external)
    {
        String state = external ? "external" : "internal";
        return pool.stream().filter(line -> line.power() == null || line.power().equals(state)).toList();
    }

    static String voice(EvaUnit01Entity eva)
    {
        return eva.getPilotEntity() instanceof TrainingPilotEntity pilot ? PilotRadioR28.profile(pilot.getAssignedVariant()) : "player";
    }

    static Component speaker(String speaker, EvaUnit01Entity eva)
    {
        return StaffDialogueCatalogR24.speaker(switch (speaker)
        {
            case "pilot" -> (eva.getPilotEntity() instanceof TrainingPilotEntity pilot
                    ? TrainingPilotEntity.pilotName(pilot.getAssignedVariant()) : "驾驶员") + " · 驾驶员通信";
            case "ritsuko" -> "赤木律子 · 机体监视";
            case "maya" -> "伊吹摩耶 · 指挥通信";
            case "hyuga" -> "日向诚 · 作战通信";
            case "aoba" -> "青叶茂 · 指挥通信";
            default -> "葛城美里 · 作战通信";
        });
    }

    private static State state(ServerLevel level, EvaUnit01Entity eva)
    {
        var state = STATES.computeIfAbsent(eva, key -> new State());
        var campaign = TvCampaignSavedData.peek(level);
        String mission = campaign == null ? "" : campaign.active + "#" + AutoSortieR32.missionToken(level);
        long now = level.getGameTime();
        // A new mission, or a long quiet spell in free play, is a new fight.
        if (!mission.equals(state.mission) || now - state.lastCombat > FIGHT_OVER)
        {
            state.mission = mission; state.spent.clear(); state.after.clear();
            state.heavyArmed = eva.getHealth() > eva.getMaxHealth() * .35F;
        }
        return state;
    }

    static boolean speak(EvaUnit01Entity eva, Moment moment, Component argument)
    {
        if (!(eva.level() instanceof ServerLevel level) || !eva.isAlive() && moment != Moment.HEAVY_DAMAGE) return false;
        // A berserk unit has its own radio (CombatCommandBriefR47 monitor, EvaUnit01Entity berserk lines).
        if (eva.isBerserk()) return false;
        var state = state(level, eva);
        long now = level.getGameTime();
        state.lastCombat = now;
        if (!moment.urgent && now < state.next) return false;
        if (moment.cooldown < 0 ? state.spent.contains(moment.id) : now < state.after.getOrDefault(moment.id, Long.MIN_VALUE)) return false;
        if (moment.chance < 1 && RANDOM.nextFloat() >= moment.chance) { state.after.put(moment.id, now + moment.cooldown / 2); return false; }
        var pool = forPower(lines(moment.id, voice(eva)), eva.isUmbilicalConnected());
        if (pool.isEmpty()) return false;
        var recipients = CombatCommandBriefR47.recipients(level, eva);
        if (recipients.isEmpty()) return false;
        var line = pick(pool, state.last.get(moment.id));
        state.last.put(moment.id, line.key());
        if (moment.cooldown < 0) state.spent.add(moment.id); else state.after.put(moment.id, now + moment.cooldown);
        state.next = now + GAP;
        var text = Component.translatable(line.key(), argument);
        var name = speaker(line.speaker(), eva);
        // R66: through each listener's plug queue, in turn with the command room's other lines.
        PlugCommsR66.radio(level, eva, recipients, name, text, line.key(), priority(moment));
        return true;
    }

    /** How urgent a moment's line is in the plug's queue: a body or a cable lost cuts in, the rest waits its turn. */
    static PlugCommsQueueR66.Priority priority(Moment moment)
    {
        return switch (moment)
        {
            case HEAVY_DAMAGE, POWER_LOW, CABLE_CUT, ALLY_DOWN, RETREAT -> PlugCommsQueueR66.Priority.CRITICAL;
            case ENGAGE, CORE_EXPOSED, TARGET_DOWN, CABLE_PURGED, CABLE_LIMIT -> PlugCommsQueueR66.Priority.HIGH;
            default -> PlugCommsQueueR66.Priority.NORMAL;
        };
    }

    private static Line pick(List<Line> pool, String previous)
    {
        if (pool.size() == 1) return pool.get(0);
        Line line;
        do line = pool.get(RANDOM.nextInt(pool.size())); while (line.key().equals(previous));
        return line;
    }

    static Component unit(EvaUnit01Entity eva)
    {
        int slot = TvSortiesR32.slot(eva);
        return slot >= 0 && slot <= 2 ? Component.translatable("radio.projectseele.unit." + slot) : Component.literal(TvSortiesR32.name(slot));
    }

    private static boolean angelNear(EvaUnit01Entity eva, double range)
    {
        return !eva.level().getEntitiesOfClass(LivingEntity.class, eva.getBoundingBox().inflate(range),
                entity -> entity instanceof Angel && entity.isAlive()).isEmpty();
    }

    private static EvaUnit01Entity nearestEva(Entity around, double range)
    {
        return around.level().getEntitiesOfClass(EvaUnit01Entity.class, around.getBoundingBox().inflate(range),
                        eva -> eva.isAlive() && eva.getPilotEntity() != null).stream()
                .min(Comparator.comparingDouble(eva -> eva.distanceToSqr(around))).orElse(null);
    }

    /** CombatCommandBriefR47 calls this for every committed attack; only the first one in a fight speaks. */
    public static void attack(EvaUnit01Entity eva)
    {
        if (eva.level() instanceof ServerLevel && angelNear(eva, 96)) speak(eva, Moment.ENGAGE, unit(eva));
    }

    /** CombatFoleyR36 calls this when an Angel's field pool first reaches empty. */
    public static void fieldBroken(LivingEntity angel)
    {
        if (!(angel.level() instanceof ServerLevel)) return;
        var eva = nearestEva(angel, 96);
        if (eva != null) speak(eva, Moment.FIELD_BROKEN, unit(eva));
    }

    /**
     * TvYashimaCombatCommsR54 calls this when Ramiel opens its core to fire: an NPC gunner always answers,
     * the shield and support units now and then, so three voices do not pile onto Misato's order.
     */
    public static void coreExposed(EvaUnit01Entity unit, boolean gunner)
    {
        if (unit == null || !(unit.getPilotEntity() instanceof TrainingPilotEntity)) return;
        if (gunner || RANDOM.nextFloat() < .4F) speak(unit, Moment.CORE_EXPOSED, unit(unit));
    }

    private static final Map<Integer, String> LAST_RETREAT = new HashMap<>();

    /**
     * PilotReturnR39 asks this when an NPC pilot is called back from a fight that was not won: the pilot answers in
     * its own voice ("撤退？我还没输！") instead of the plain return acknowledgement. False when no line exists.
     */
    public static boolean pilotRetreat(ServerLevel level, UUID commander, int variant)
    {
        var owner = commander == null ? null : level.getServer().getPlayerList().getPlayer(commander);
        if (owner == null) return false;
        var pool = lines(Moment.RETREAT.id, PilotRadioR28.profile(variant)).stream().filter(line -> line.speaker().equals("pilot")).toList();
        if (pool.isEmpty()) return false;
        var line = pick(pool, LAST_RETREAT.get(variant));
        LAST_RETREAT.put(variant, line.key());
        NervStaffDialogue.say(owner, StaffDialogueCatalogR24.speaker(TrainingPilotEntity.pilotName(variant) + " · 驾驶员通信"),
                Component.translatable(line.key(), Component.translatable("radio.projectseele.unit." + variant)));
        return true;
    }

    /** An NPC pilot's tactic shout: the first approach and pick-up once, combat shouts now and then. */
    public static boolean tacticAllowed(EvaUnit01Entity eva, String topic)
    {
        if (eva == null || !(eva.level() instanceof ServerLevel level)) return false;
        var state = state(level, eva);
        long now = level.getGameTime();
        if (now < state.next) return false;
        String key = "tactic:" + topic;
        if (ONCE_TACTICS.contains(topic))
        {
            if (!state.spent.add(key)) return false;
        }
        else
        {
            state.lastCombat = now;
            if (now < state.after.getOrDefault("tactic", Long.MIN_VALUE)) return false;
            state.after.put("tactic", now + TACTIC_COOLDOWN / 2);
            if (RANDOM.nextFloat() >= TACTIC_CHANCE) return false;
            state.after.put("tactic", now + TACTIC_COOLDOWN);
        }
        state.next = now + GAP;
        return true;
    }

    /** EvaUmbilicalR66: the cable was cut. */
    public static void cableCut(EvaUnit01Entity eva) { speak(eva, Moment.CABLE_CUT, unit(eva)); }

    /** EvaUmbilicalR66: the plug was jettisoned or pulled out at the end of the cable; a technician confirms. */
    public static void cablePurged(EvaUnit01Entity eva) { speak(eva, Moment.CABLE_PURGED, unit(eva)); }

    /** EvaUmbilicalR66: plugged in again after running on the battery. */
    public static void powerRestored(EvaUnit01Entity eva) { speak(eva, Moment.POWER_RESTORED, unit(eva)); }

    /** EvaUmbilicalR66: 85 % of the cable is paid out. */
    public static void cableLimit(EvaUnit01Entity eva) { speak(eva, Moment.CABLE_LIMIT, unit(eva)); }

    /** True when someone hears this unit's combat radio, so the generic pilot radio leaves hits and power to us. */
    public static boolean covers(EvaUnit01Entity eva)
    {
        return eva != null && eva.level() instanceof ServerLevel level && !CombatCommandBriefR47.recipients(level, eva).isEmpty();
    }

    /** True while this unit's fight is live; the idle pilot radio stays quiet meanwhile. */
    public static boolean inCombat(EvaUnit01Entity eva)
    {
        var state = STATES.get(eva);
        return state != null && eva.level().getGameTime() - state.lastCombat < 600;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event)
    {
        if (event.isCanceled() || event.getAmount() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        if (event.getEntity() instanceof EvaUnit01Entity eva)
        {
            var state = state(level, eva);
            float after = eva.getHealth() - event.getAmount(), max = eva.getMaxHealth();
            // A hit that cuts the cable is reported as the cut (CABLE_CUT), never as "the cable held".
            boolean cuts = eva.umbilicalR66().wouldCut(event.getSource(), event.getAmount());
            if (after <= max * .35F && state.heavyArmed)
            { state.heavyArmed = false; speak(eva, Moment.HEAVY_DAMAGE, unit(eva)); }
            else if (event.getAmount() >= max * .12F && after > 0 && !cuts) speak(eva, Moment.HIT_TAKEN, unit(eva));
        }
        else if (event.getEntity() instanceof Angel && event.getSource().getEntity() instanceof EvaUnit01Entity eva)
            speak(eva, Moment.FIRST_HIT, unit(eva));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event)
    {
        if (event.isCanceled() || !(event.getEntity() instanceof Angel) || !(event.getEntity().level() instanceof ServerLevel level)) return;
        // A chapter's own target is reported by its script (TvCampaignDirector.complete, Ritsuko's Yashima shot report)
        // and every NPC pilot answers the return order; a line here would be the third in the same second.
        var campaign = TvCampaignSavedData.peek(level);
        if (campaign != null && !campaign.active.isEmpty() && event.getEntity().getUUID().equals(campaign.angel)) return;
        var eva = event.getSource().getEntity() instanceof EvaUnit01Entity killer ? killer : nearestEva(event.getEntity(), 160);
        if (eva != null) speak(eva, Moment.TARGET_DOWN, unit(eva));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % 10 != 0) return;
        for (var level : event.getServer().getAllLevels())
        {
            var campaign = TvCampaignSavedData.peek(level);
            String phase = campaign == null ? "idle" : campaign.phase, previous = PHASES.put(level, phase);
            boolean retreat = previous != null && !previous.equals(phase)
                    && Set.of("cancel", "failure").contains(phase) && !Set.of("cancel", "failure").contains(previous);
            // A teammate can only fall while the formation is out fighting.
            boolean active = campaign != null && !campaign.active.isEmpty() && Set.of("approach", "combat").contains(phase);
            List<EvaUnit01Entity> fallen = new ArrayList<>();
            List<EvaUnit01Entity> assigned = new ArrayList<>();
            for (var entity : level.getAllEntities())
            {
                if (!(entity instanceof EvaUnit01Entity eva)) continue;
                var state = STATES.get(eva);
                boolean sortie = campaign != null && campaign.sorties.values().stream().anyMatch(s -> eva.getUUID().equals(s.eva));
                if (sortie) assigned.add(eva);
                if (state == null && !sortie) continue;
                if (state == null) state = state(level, eva);
                // Out of power in the field, or wrecked; a pilot leaving a parked unit (EMPTY) is not a fall.
                int mode = EvaShutdownR30.mode(eva);
                boolean down = !eva.isAlive() || mode == EvaShutdownR30.POWER_LOCK || mode == EvaShutdownR30.WRECK;
                if (state.seen && down && !state.down && sortie && active) fallen.add(eva);
                state.down = down; state.seen = true;
                if (down) continue;
                if (eva.getHealth() > eva.getMaxHealth() * .6F) state.heavyArmed = true;
                // R66: under a minute at the current drain (the countdown's own figure), re-armed past two minutes.
                float left = eva.powerSecondsLeft();
                if (eva.isUmbilicalConnected() || left > 120) state.powerArmed = true;
                else if (state.powerArmed && eva.getPowerTicks() > 0 && left < 60 && eva.getPilotEntity() != null)
                { state.powerArmed = false; speak(eva, Moment.POWER_LOW, unit(eva)); }
                // An NPC pilot's answer to the withdrawal comes through PilotReturnR39 (pilotRetreat): one line, not two.
                if (retreat && sortie && !(eva.getPilotEntity() instanceof TrainingPilotEntity)) speak(eva, Moment.RETREAT, unit(eva));
            }
            for (var downed : fallen)
            {
                var witnesses = assigned.stream().filter(eva -> eva != downed && eva.isAlive() && !EvaShutdownR30.disabled(eva)
                        && eva.getPilotEntity() != null).toList();
                if (!witnesses.isEmpty()) speak(witnesses.get(RANDOM.nextInt(witnesses.size())), Moment.ALLY_DOWN, unit(downed));
            }
        }
    }

    private CombatVoiceR66() {}
}
