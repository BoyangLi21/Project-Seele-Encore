package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.Angel;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.world.PlugCommsQueueR66.Priority;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * R66 (owner 2026-12-05: after the preparation, at the launch, in the fight, on a drawn weapon and after the
 * execution the plug heard nothing): what the command room says to the plug at the real turning points of a sortie.
 * Nothing here is said on a timer or by chance: a watcher reads the state of every piloted Unit (its boot, the route
 * to the silo and up, its weapon, its field, the Angel in front of it, the mission's phase) and the finale calls
 * {@link #event} on its own beats. Lines come from data/projectseele/nerv_dialogue/plug_comms.json; the variant is
 * the one that fits the pilot and the mission best, in turn among equals.
 * <p>
 * Everything that reaches a listener goes through one queue per player (PlugCommsQueueR66): CombatVoiceR66's combat
 * radio as well ({@link #radio}), and every other system's line is counted ({@link #heard}), so the plug never gets
 * two lines on top of each other, the same words twice in a few minutes, or a flood in a fight.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID)
public final class PlugCommsR66
{
    record Beat(String speaker, String line, List<String> args) {}
    record Variant(List<String> voices, List<String> missions, String power, List<Beat> beats) {}
    record Event(String id, Priority priority, int cooldown, boolean flow, List<Variant> variants) {}
    /** {@code voice}: the line's own clip, or null (named characters are text only; MagiReportR66 has clips). */
    private record Said(Component name, Component text, SoundEvent voice)
    {
        Said(Component name, Component text) { this(name, text, null); }
    }

    static final Set<String> SPEAKERS = Set.of("pilot", "misato", "ritsuko", "maya", "hyuga", "aoba", "fuyutsuki", "gendo");
    static final Set<String> VOICES = Set.of("player", "shinji", "rei", "asuka");
    static final Set<String> ARGS = Set.of("unit", "sync", "seconds");
    /** The steps of one sortie in order: a step is not said after a later one of the same sortie. */
    static final List<String> FLOW = List.of("ready", "launch", "surface");
    /** The plug's boot: its own sequence, it does not cut the sortie's steps short. */
    static final Set<String> BOOT = Set.of("activation", "activated");
    /** Said to a pilot about another Unit too: an ally's field broken, the mission won. */
    static final Set<String> SHARED = Set.of("field_lost", "mission_won");
    /** Every event the code raises; the table may hold no other (PlugCommsR66Test). */
    static final Set<String> RAISED = Set.of("activation", "activated", "ready", "launch", "surface", "approach", "contact",
            "neutralize", "field_lost", "angel_wounded", "angel_critical", "angel_regen", "weapon_rifle", "weapon_knife",
            "weapon_cannon", "weapon_lance", "weapon_sword", "weapon_shield", "weapon_n2", "finale_start", "finale_pry",
            "finale_snap", "finale_end", "finale_after", "mission_won", "commander_aside", "status_report");

    private static final int WATCH_EVERY = 5, FLOW_WINDOW = 1200, FIGHT_OVER = 3600, HOT = 100;
    /** Each later line of an exchange may wait this much longer than the first: it comes after the quiet of each before it. */
    private static final int EXCHANGE_WAIT = 180;
    private static final double APPROACH = 300, CONTACT = 72, SEARCH = 160;
    /** The chatter waits this long after the Unit is out; a status report needs the radio quiet this long. */
    private static final int ASIDE = 400, QUIET_REPORT = 900, REGEN_WINDOW = 400, WEAPON_GAP = 300;

    private static final Map<String, Event> EVENTS = load();
    private static final Map<String, Integer> LENGTHS = lengths();
    private static final Map<UUID, PlugCommsQueueR66<Said>> QUEUES = new HashMap<>();
    private static final Map<EvaUnit01Entity, Watch> WATCHES = new WeakHashMap<>();
    private static final Map<ServerLevel, String> PHASES = new WeakHashMap<>();
    /** Set while the queue itself speaks, so its own line is not counted twice. */
    private static boolean speaking;
    private static boolean warned;

    private static final class Watch
    {
        boolean seen, booting;
        int launch, weapon, flowStep = -1;
        String route = "", mission = "";
        float field = -1, angelField = -1, lowest = 2;
        long surfaced = Long.MIN_VALUE / 4, flowAt = Long.MIN_VALUE / 4, lastFight, lowestAt, angelLook = Long.MIN_VALUE / 4;
        UUID angel;
        final Set<String> spent = new HashSet<>();
        final Map<String, Long> after = new HashMap<>();
        final Map<String, Integer> turns = new HashMap<>();
    }

    private static Map<String, Event> load()
    {
        try (var stream = PlugCommsR66.class.getResourceAsStream("/data/projectseele/nerv_dialogue/plug_comms.json"))
        {
            if (stream == null) return Map.of();
            var root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("events");
            var result = new LinkedHashMap<String, Event>();
            for (var entry : root.entrySet())
            {
                var row = entry.getValue().getAsJsonObject();
                var variants = new ArrayList<Variant>();
                for (var item : row.getAsJsonArray("variants"))
                {
                    var variant = item.getAsJsonObject();
                    var beats = new ArrayList<Beat>();
                    for (var raw : variant.getAsJsonArray("beats"))
                    {
                        var beat = raw.getAsJsonObject();
                        beats.add(new Beat(beat.get("speaker").getAsString(), beat.get("line").getAsString(), strings(beat, "args")));
                    }
                    String power = variant.has("power") ? variant.get("power").getAsString() : null;
                    if (power != null && !CombatVoiceR66.POWER_STATES.contains(power)) throw new IllegalArgumentException("Unknown power state " + power);
                    variants.add(new Variant(strings(variant, "voices"), strings(variant, "missions"), power, List.copyOf(beats)));
                }
                result.put(entry.getKey(), new Event(entry.getKey(), Priority.valueOf(row.get("priority").getAsString().toUpperCase(Locale.ROOT)),
                        row.get("cooldown").getAsInt(), row.get("flow").getAsBoolean(), List.copyOf(variants)));
            }
            return Collections.unmodifiableMap(result);
        }
        catch (Exception error) { throw new IllegalStateException("Plug comms lines rejected", error); }
    }

    private static List<String> strings(JsonObject row, String name)
    {
        if (!row.has(name)) return List.of();
        var out = new ArrayList<String>();
        for (var item : row.getAsJsonArray(name)) out.add(item.getAsString());
        return List.copyOf(out);
    }

    /** The Chinese length of every line, for the quiet after it. */
    private static Map<String, Integer> lengths()
    {
        try (var stream = PlugCommsR66.class.getResourceAsStream("/assets/projectseele/lang/zh_cn.json"))
        {
            if (stream == null) return Map.of();
            var result = new HashMap<String, Integer>();
            for (var entry : JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                if (entry.getKey().startsWith("radio.projectseele.") || entry.getKey().startsWith("combat.projectseele."))
                    result.put(entry.getKey(), entry.getValue().getAsString().length());
            return Map.copyOf(result);
        }
        catch (Exception error) { return Map.of(); }
    }

    /** The table; checks read it without a world. */
    static Map<String, Event> events()
    {
        return EVENTS;
    }

    /**
     * The variant said for this pilot in this mission: one whose filters all hold, the most particular first (a
     * mission named counts more than a voice), in turn among equals. A variant that names a synchronisation figure
     * is not said while the figure is out of range; a pilot's own line never goes to a player pilot.
     */
    static Variant choose(Event event, String voice, String mission, boolean external, boolean sync, int turn)
    {
        int best = -1;
        List<Variant> top = new ArrayList<>();
        for (var variant : event.variants())
        {
            int score = score(variant, voice, mission, external, sync);
            if (score < 0) continue;
            if (score > best) { best = score; top.clear(); }
            if (score == best) top.add(variant);
        }
        return top.isEmpty() ? null : top.get(Math.floorMod(turn, top.size()));
    }

    private static int score(Variant variant, String voice, String mission, boolean external, boolean sync)
    {
        int score = 0;
        if (!variant.voices().isEmpty())
        {
            if (!variant.voices().contains(voice)) return -1;
            score++;
        }
        boolean named = false, matched = false;
        for (String entry : variant.missions())
        {
            if (entry.startsWith("!")) { if (entry.substring(1).equals(mission)) return -1; }
            else { named = true; matched |= entry.equals(mission); }
        }
        if (named)
        {
            if (!matched) return -1;
            score += 2;
        }
        if (variant.power() != null && !variant.power().equals(external ? "external" : "internal")) return -1;
        for (var beat : variant.beats())
        {
            if (!sync && beat.args().contains("sync")) return -1;
            if (voice.equals("player") && beat.speaker().equals("pilot")) return -1;
        }
        return score;
    }

    /**
     * Raises one event for this Unit: its lines go to everyone who hears its radio. The finale's own beats call it
     * (FirstBattleDirector), and the launch's catapult (NervLaunchFeedbackR53); the rest come from the watcher.
     */
    public static boolean event(EvaUnit01Entity eva, String id)
    {
        try
        {
            return eva != null && eva.level() instanceof ServerLevel level && offer(level, eva, id, watch(eva));
        }
        catch (RuntimeException error)
        {
            warn(error);
            return false;
        }
    }

    private static boolean offer(ServerLevel level, EvaUnit01Entity eva, String id, Watch watch)
    {
        Event event = EVENTS.get(id);
        // A berserk Unit has its own radio (EvaUnit01Entity's berserk lines); only the finale speaks over it.
        if (event == null || eva.isBerserk() && !id.startsWith("finale")) return false;
        long now = level.getServer().getTickCount();
        int step = FLOW.indexOf(id);
        if (step >= 0 && step < watch.flowStep && now - watch.flowAt < FLOW_WINDOW) return false;
        if (event.cooldown() < 0 ? watch.spent.contains(id) : now < watch.after.getOrDefault(id, Long.MIN_VALUE)) return false;
        var recipients = CombatCommandBriefR47.recipients(level, eva);
        if (recipients.isEmpty()) return false;
        int turn = watch.turns.getOrDefault(id, 0);
        Variant variant = choose(event, CombatVoiceR66.voice(eva), mission(level), eva.isUmbilicalConnected(), !eva.synchronizationUnavailable(0), turn);
        if (variant == null) return false;
        watch.turns.put(id, turn + 1);
        if (event.cooldown() < 0) watch.spent.add(id); else watch.after.put(id, now + event.cooldown());
        if (step >= 0) { watch.flowStep = step; watch.flowAt = now; }
        int slot = TvSortiesR32.slot(eva);
        String group = !event.flow() ? null : (BOOT.contains(id) ? "boot@" : "flow@") + slot;
        for (var player : recipients)
        {
            // A pilot hears their own Unit's sortie; of the others only what concerns them all.
            var own = EvaPilotResolver.controlTarget(player);
            if (own != null && own != eva && !SHARED.contains(id)) continue;
            var queue = queue(player);
            for (int i = 0; i < variant.beats().size(); i++)
            {
                var beat = variant.beats().get(i);
                // The same words about the Angel from two Units are one report.
                String said = beat.args().contains("unit") ? beat.line() + "@" + slot : beat.line();
                queue.offer(said, group, group != null && i == 0, event.priority(),
                        new Said(speaker(beat.speaker(), eva), Component.translatable(beat.line(), args(beat, eva))),
                        length(beat.line()), now, event.priority().life + i * EXCHANGE_WAIT);
            }
        }
        return true;
    }

    /**
     * CombatVoiceR66's line for these listeners, through their queues. A critical one is never refused as a repeat:
     * its moment has its own cooldown, and a second cable cut must be heard.
     */
    static void radio(ServerLevel level, EvaUnit01Entity eva, List<ServerPlayer> recipients, Component name, Component text, String key, Priority priority)
    {
        long now = level.getServer().getTickCount();
        String said = key + "@" + TvSortiesR32.slot(eva) + (priority == Priority.CRITICAL ? "#" + now : "");
        for (var player : recipients)
        {
            var queue = queue(player);
            queue.keepHot(now + HOT);
            queue.offer(said, null, false, priority, new Said(name, text), length(key), now, 0);
        }
    }

    /** MagiReportR66: Ritsuko reports a MAGI vote to this player. {@code urgent}: the Yashima gun's, which cuts in. */
    static void magi(ServerPlayer player, String key, SoundEvent voice, boolean urgent, int life)
    {
        long now = player.getServer().getTickCount();
        queue(player).offer(key + "#" + now, null, false, urgent ? Priority.CRITICAL : Priority.HIGH,
                new Said(CombatVoiceR66.speaker("ritsuko", null), Component.translatable(key), voice), 24, now, life);
    }

    /** NervStaffDialogue.say: another system spoke to this player; the queue keeps its quiet after it. */
    public static void heard(ServerPlayer player, Component line)
    {
        if (speaking || player.getServer() == null) return;
        queue(player).heard(player.getServer().getTickCount(), line.getString().length());
    }

    private static PlugCommsQueueR66<Said> queue(ServerPlayer player)
    {
        return QUEUES.computeIfAbsent(player.getUUID(), id -> new PlugCommsQueueR66<>());
    }

    private static Watch watch(EvaUnit01Entity eva)
    {
        return WATCHES.computeIfAbsent(eva, key -> new Watch());
    }

    private static int length(String key)
    {
        return LENGTHS.getOrDefault(key, 20);
    }

    private static String mission(ServerLevel level)
    {
        var campaign = TvCampaignSavedData.peek(level);
        return campaign == null ? "" : campaign.active;
    }

    static Component speaker(String speaker, EvaUnit01Entity eva)
    {
        return switch (speaker)
        {
            case "fuyutsuki" -> StaffDialogueCatalogR24.speaker("冬月耕造 · 指挥通信");
            case "gendo" -> StaffDialogueCatalogR24.speaker("碇源堂 · 指挥通信");
            default -> CombatVoiceR66.speaker(speaker, eva);
        };
    }

    private static Object[] args(Beat beat, EvaUnit01Entity eva)
    {
        Object[] out = new Object[beat.args().size()];
        for (int i = 0; i < out.length; i++)
            out[i] = switch (beat.args().get(i))
            {
                case "sync" -> String.format(Locale.ROOT, "%.1f", eva.getSynchronizationRatio(0));
                case "seconds" -> Integer.toString(Math.max(0, Math.round(eva.powerSecondsLeft())));
                default -> CombatVoiceR66.unit(eva);
            };
        return out;
    }

    static String weaponEvent(int weapon, int variant)
    {
        return switch (weapon)
        {
            case EvaUnit01Entity.WEAPON_KNIFE -> "weapon_knife";
            case EvaUnit01Entity.WEAPON_CANNON -> "weapon_cannon";
            // Unit-02's slot for the Lance holds its double-bladed sword.
            case EvaUnit01Entity.WEAPON_LANCE -> variant == EvaUnit01Entity.UNIT_02 ? "weapon_sword" : "weapon_lance";
            case EvaUnit01Entity.WEAPON_RIFLE -> "weapon_rifle";
            case EvaUnit01Entity.WEAPON_N2 -> "weapon_n2";
            case EvaUnit01Entity.WEAPON_SWORD_R45 -> "weapon_sword";
            case EvaUnit01Entity.WEAPON_SHIELD_R45 -> "weapon_shield";
            default -> null;
        };
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        long now = server.getTickCount();
        if (now % WATCH_EVERY == 0)
        {
            try { watchAll(server); }
            catch (RuntimeException error) { warn(error); }
        }
        for (var iterator = QUEUES.entrySet().iterator(); iterator.hasNext(); )
        {
            var entry = iterator.next();
            var player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) { iterator.remove(); continue; }
            Said said = entry.getValue().poll(now);
            if (said == null) continue;
            speaking = true;
            try { NervStaffDialogue.say(player, said.name(), said.text()); }
            finally { speaking = false; }
            if (said.voice() != null) player.playNotifySound(said.voice(), SoundSource.VOICE, 1, 1);
        }
    }

    /** A fight is hot while blows land: the chatter waits for it to cool. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event)
    {
        if (event.isCanceled() || event.getAmount() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        EvaUnit01Entity eva = event.getEntity() instanceof EvaUnit01Entity hit ? hit
                : event.getEntity() instanceof Angel && event.getSource().getEntity() instanceof EvaUnit01Entity attacker ? attacker : null;
        if (eva == null || eva.getPilotEntity() == null) return;
        long now = level.getServer().getTickCount();
        for (var player : CombatCommandBriefR47.recipients(level, eva)) queue(player).keepHot(now + HOT);
    }

    private static void watchAll(MinecraftServer server)
    {
        Set<EvaUnit01Entity> units = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var player : server.getPlayerList().getPlayers())
        {
            var eva = EvaPilotResolver.controlTarget(player);
            if (eva != null && eva.getPilotEntity() == player) units.add(eva);
        }
        for (var level : server.getAllLevels())
        {
            var campaign = TvCampaignSavedData.peek(level);
            boolean active = campaign != null && !campaign.active.isEmpty();
            String phase = active ? campaign.phase : "idle", before = PHASES.put(level, phase);
            if (!active) continue;
            boolean won = phase.equals("combat_victory") && before != null && !before.equals(phase);
            for (var sortie : campaign.sorties.values())
            {
                var eva = TvSortiesR32.assignedUnit(level, sortie);
                if (eva == null || eva.getPilotEntity() == null) continue;
                units.add(eva);
                // One report for the formation, not one for each Unit.
                if (won && event(eva, "mission_won")) won = false;
            }
        }
        for (var eva : units)
        {
            try { if (eva.level() instanceof ServerLevel level) look(level, eva, server.getTickCount()); }
            catch (RuntimeException error) { warn(error); }
        }
    }

    private static void look(ServerLevel level, EvaUnit01Entity eva, long now)
    {
        // The finale and a berserk Unit speak for themselves.
        if (!eva.isAlive() || eva.getPilotEntity() == null || eva.isFirstBattleActive() || eva.isBerserk()) return;
        var watch = watch(eva);
        var campaign = TvCampaignSavedData.peek(level);
        String mission = campaign == null ? "" : campaign.active + "#" + AutoSortieR32.missionToken(level);
        if (!mission.equals(watch.mission) || now - watch.lastFight > FIGHT_OVER)
        {
            watch.mission = mission; watch.spent.clear(); watch.lastFight = now;
        }
        int slot = TvSortiesR32.slot(eva), launch = eva.getLaunchPhase(), weapon = eva.getWeapon();
        // The route of the slot's own airframe only: a second Unit of the same make has no silo of its own.
        var status = slot < 3 ? EvaLogisticsDirector.status(level, slot) : null;
        String route = status != null && eva.getUUID().equals(status.canonicalId()) ? status.phase() : "";
        boolean booting = eva.isActivationCinematicActive();
        float field = eva.isAtFieldOn() ? eva.getAtFieldEnergy() : -1;
        if (!watch.seen)
        {
            // What the Unit already was when first seen is not news; a boot already running is the boarding itself.
            watch.seen = true; watch.launch = launch; watch.route = route; watch.weapon = weapon; watch.field = field;
        }
        if (booting && !watch.booting) offer(level, eva, "activation", watch);
        else if (!booting && watch.booting && launch == EvaUnit01Entity.LAUNCH_IDLE && eva.getActivationTicks() == 0) offer(level, eva, "activated", watch);
        watch.booting = booting;
        if (route.equals("SILO_READY") && !watch.route.equals("SILO_READY")
                || launch == EvaUnit01Entity.LAUNCH_LOCKED && watch.launch == EvaUnit01Entity.LAUNCH_IDLE) offer(level, eva, "ready", watch);
        if (launch == EvaUnit01Entity.LAUNCH_ASCENT && watch.launch != EvaUnit01Entity.LAUNCH_ASCENT) offer(level, eva, "launch", watch);
        if ((route.equals("DEPLOYED") && watch.route.equals("SILO_READY")
                || launch == EvaUnit01Entity.LAUNCH_IDLE && (watch.launch == EvaUnit01Entity.LAUNCH_ASCENT || watch.launch == EvaUnit01Entity.LAUNCH_CLEAR)
                && !eva.isNervLogisticsLocked())
                && offer(level, eva, "surface", watch)) watch.surfaced = now;
        watch.route = route;
        watch.launch = launch;
        boolean free = TvSortiesR32.ready(eva);
        // Weapons swapped in a row: the first is reported, the next only after a short while.
        if (weapon != watch.weapon && free && now >= watch.after.getOrDefault("weapon", Long.MIN_VALUE))
        {
            String id = weaponEvent(weapon, eva.getUnitVariant());
            if (id != null && offer(level, eva, id, watch)) watch.after.put("weapon", now + WEAPON_GAP);
        }
        watch.weapon = weapon;
        if (watch.field > eva.getAtFieldCapacity() * .05F && field >= 0 && field <= .5F) offer(level, eva, "field_lost", watch);
        watch.field = field;
        if (!free) return;
        LivingEntity angel = angel(level, eva, watch, now);
        if (angel != null)
        {
            watch.lastFight = now;
            double distance = eva.distanceTo(angel);
            if (distance < APPROACH) offer(level, eva, "approach", watch);
            if (distance < CONTACT) offer(level, eva, "contact", watch);
            float angelField = ((Angel) angel).getAtField();
            watch.angelField = Math.max(watch.angelField, angelField);
            if (angelField > 0 && angelField < watch.angelField * .85F && distance < CONTACT) offer(level, eva, "neutralize", watch);
            float health = angel.getHealth() / Math.max(1, angel.getMaxHealth());
            if (health <= .2F) offer(level, eva, "angel_critical", watch);
            else if (health <= .55F) offer(level, eva, "angel_wounded", watch);
            if (health < watch.lowest || now - watch.lowestAt > REGEN_WINDOW) { watch.lowest = health; watch.lowestAt = now; }
            else if (health - watch.lowest >= .06F && offer(level, eva, "angel_regen", watch)) { watch.lowest = health; watch.lowestAt = now; }
        }
        if (now >= watch.surfaced + ASIDE && now < watch.surfaced + ASIDE + 200) offer(level, eva, "commander_aside", watch);
        boolean fighting = angel != null || campaign != null && !campaign.active.isEmpty() && Set.of("approach", "combat").contains(campaign.phase);
        if (fighting && now >= watch.surfaced + ASIDE)
        {
            var recipients = CombatCommandBriefR47.recipients(level, eva);
            if (!recipients.isEmpty() && queue(recipients.get(0)).quiet(now) >= QUIET_REPORT) offer(level, eva, "status_report", watch);
        }
    }

    /** The mission's own Angel, else the one this Unit already faces, else the nearest one now and then. */
    private static LivingEntity angel(ServerLevel level, EvaUnit01Entity eva, Watch watch, long now)
    {
        var campaign = TvCampaignSavedData.peek(level);
        if (campaign != null && !campaign.active.isEmpty() && campaign.angel != null
                && level.getEntity(campaign.angel) instanceof LivingEntity target && target instanceof Angel && target.isAlive())
            return track(watch, target);
        if (watch.angel != null && level.getEntity(watch.angel) instanceof LivingEntity known && known instanceof Angel
                && known.isAlive() && known.distanceTo(eva) < SEARCH * 1.25) return known;
        if (now - watch.angelLook < 20) return null;
        watch.angelLook = now;
        var near = level.getEntitiesOfClass(LivingEntity.class, eva.getBoundingBox().inflate(SEARCH), entity -> entity instanceof Angel && entity.isAlive())
                .stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(eva))).orElse(null);
        return near == null ? null : track(watch, near);
    }

    private static LivingEntity track(Watch watch, LivingEntity angel)
    {
        if (!angel.getUUID().equals(watch.angel))
        {
            watch.angel = angel.getUUID(); watch.angelField = -1; watch.lowest = 2;
        }
        return angel;
    }

    private static void warn(RuntimeException error)
    {
        if (warned) return;
        warned = true;
        ProjectSeele.LOGGER.warn("R66 plug comms skipped a step (further failures are not logged)", error);
    }

    private PlugCommsR66() {}
}
