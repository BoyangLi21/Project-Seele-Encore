package com.projectseele.world;

import com.projectseele.entity.EntryPlugCarrierEntity;
import com.projectseele.entity.NervStaffEntity;
import com.projectseele.entity.TrainingPilotEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * R66 (owner 12-05, "好多的电话选线都是完全无效的"): the phone's talk topics answer from the live world. A
 * {@link Situation} is read once per click by {@link #observe}; the answers are plain functions of it, so a test
 * can hand them any state.
 */
public final class PhoneTopicsR66
{
    public static final List<String> TOPICS = List.of("status", "directions", "sync", "plug", "power");
    private static final String KEY = "ops.projectseele.phone_topic.";
    private static final Set<String> HANGAR = Set.of("PARKED", "BRIDGE_RETRACTING", "PLUG_INSERTING", "PLUG_LOCKING",
            "PLUG_ABORT_RETURNING", "PLUG_ABORT_DOCKED", "PLUG_FAULT", "DESCENDING", "TO_HANGAR", "FILLING", "SERVICE_HOLD");
    private static final Set<String> SILO = Set.of("DRAINING", "TO_SILO", "SILO_READY");
    private static final Set<String> PHASES = Set.of("PARKED", "BRIDGE_RETRACTING", "PLUG_INSERTING", "PLUG_ABORT_RETURNING",
            "PLUG_ABORT_DOCKED", "PLUG_FAULT", "PLUG_LOCKING", "DRAINING", "TO_SILO", "SILO_READY", "DEPLOYED", "DESCENDING",
            "TO_HANGAR", "FILLING", "CANCELLED", "SERVICE_HOLD");
    private static final Set<String> MISSION_PHASES = Set.of("alert", "approach", "combat", "combat_victory", "episode_archived", "cancel", "failure");
    private static final Set<String> PILOT_STATES = Set.of("standby", "boarding", "disembark", "plug", "link", "transfer", "ready",
            "launch", "field", "return", "returning", "fault", "route_blocked", "air_transport", "silent");

    public enum Pilot { NONE, NPC, PLAYER }

    /** A spot relative to the caller: metres on the ground and one of eight bearings, or -1 when on another level. */
    public record Place(int x, int y, int z, int metres, int bearing)
    {
        String coordinates() { return x + " " + y + " " + z; }
    }

    /**
     * One Evangelion. {@code pilotName} and {@code sync} are OperationText values; {@code healthPercent} is -1 when the
     * unit's entity is not loaded; {@code pilotState} is the topic PilotRadioR28 gives its NPC pilot, or "none".
     */
    public record Unit(int unit, String phase, boolean loaded, Pilot pilot, String pilotName, int healthPercent,
                       boolean cable, int powerSeconds, String sync, boolean berserk, String pilotState, boolean recovery,
                       Place plug, Place port) {}

    /**
     * {@code focus} is the unit the caller pilots, sits in or is assigned to, else -1. {@code target}, {@code city},
     * {@code order}, {@code zone} and {@code guide} are OperationText values, empty when unknown.
     */
    public record Situation(String mission, String phase, String target, Place targetPlace, String city, int focus,
                            boolean canPrepare, boolean canLaunch, boolean canRecover, int orderUnit, String order,
                            String zone, String guide, float proficiency, List<Unit> units) {}

    /** One reply row: a translation key and its arguments (UnitRef, Key, Encoded, Line, String or number). */
    public record Line(String key, List<Object> args)
    {
        static Line of(String key, Object... args) { return new Line(KEY + key, List.of(args)); }
    }
    public record UnitRef(int unit) {}
    public record Key(String key) {}
    public record Encoded(String value) {}

    public static List<Line> answer(String topic, Situation s)
    {
        return switch (topic)
        {
            case "status" -> status(s);
            case "directions" -> directions(s);
            case "sync" -> sync(s);
            case "plug" -> plug(s);
            case "power" -> power(s);
            default -> List.of();
        };
    }

    // ---- 当前状态 ----
    public static List<Line> status(Situation s)
    {
        List<Line> rows = new ArrayList<>();
        if (s.mission().isEmpty())
            rows.add(Line.of(s.phase().equals("episode_archived") ? "status.idle_won" : "status.idle"));
        else
            rows.add(Line.of("status.mission", new Key("mission.projectseele." + s.mission() + ".title"),
                    new Key("ops.projectseele.briefing.phase." + (MISSION_PHASES.contains(s.phase()) ? s.phase() : "waiting"))));
        if (!s.target().isEmpty())
            rows.add(s.targetPlace() == null || s.targetPlace().metres() < 0
                    ? Line.of("status.target_far", new Encoded(s.target()))
                    : Line.of("status.target", new Encoded(s.target()), s.targetPlace().metres(), bearing(s.targetPlace())));
        if (!s.city().isEmpty()) rows.add(Line.of("status.city", new Encoded(s.city())));
        for (var unit : s.units())
        {
            if (!unit.loaded())
            {
                rows.add(Line.of("status.unit_unloaded", new UnitRef(unit.unit()), phase(unit.phase())));
                continue;
            }
            Object pilot = unit.pilot() == Pilot.NONE ? new Key(KEY + "pilot.none") : Line.of("pilot.aboard", new Encoded(unit.pilotName()));
            rows.add(Line.of("status.unit", new UnitRef(unit.unit()), phase(unit.phase()), pilot, condition(unit)));
        }
        if (!s.order().isEmpty() && s.orderUnit() >= 0)
            rows.add(Line.of("status.order", new UnitRef(s.orderUnit()), new Encoded(s.order())));
        return rows;
    }

    private static Object condition(Unit unit)
    {
        if (unit.healthPercent() < 0) return new Key(KEY + "condition.unknown");
        if (unit.berserk()) return new Key(KEY + "condition.berserk");
        if (HANGAR.contains(unit.phase()) || SILO.contains(unit.phase())) return Line.of("condition.hangar", unit.healthPercent());
        if (unit.cable()) return Line.of("condition.cable", unit.healthPercent());
        return Line.of("condition.internal", unit.healthPercent(), unit.powerSeconds());
    }

    // ---- 道路指引 ----
    public static List<Line> directions(Situation s)
    {
        List<Line> rows = new ArrayList<>();
        // The zone text already asks for a destination; "pick" stands in only when there is no zone.
        if (!s.zone().isEmpty()) rows.add(Line.of("directions.zone", new Encoded(s.zone())));
        if (!s.guide().isEmpty()) rows.add(Line.of("directions.guiding", new Encoded(s.guide())));
        else if (s.zone().isEmpty()) rows.add(Line.of("directions.pick"));
        var focus = focus(s);
        if (focus != null && focus.port() != null && (focus.phase().equals("DEPLOYED") || focus.phase().equals("CANCELLED")))
            rows.add(Line.of("directions.port", new UnitRef(focus.unit()), focus.port().coordinates(), focus.port().metres(), bearing(focus.port())));
        else if (focus != null && focus.plug() != null && focus.phase().equals("PARKED") && focus.pilot() == Pilot.NONE)
            rows.add(Line.of("directions.plug", new UnitRef(focus.unit()), focus.plug().coordinates(), focus.plug().metres(), bearing(focus.plug())));
        return rows;
    }

    // ---- 同步与驾驶 ----
    public static List<Line> sync(Situation s)
    {
        List<Line> rows = new ArrayList<>();
        for (var unit : s.units())
        {
            if (unit.pilot() == Pilot.NONE)
            {
                rows.add(Line.of("sync.empty", new UnitRef(unit.unit()), new Key(pilotStateKey(unit.pilotState()))));
                continue;
            }
            Object ratio = unit.berserk() ? new Key("hud.projectseele.sync.range")
                    : unit.sync().isEmpty() ? new Key("hud.projectseele.sync.absent") : new Encoded(unit.sync());
            rows.add(Line.of(unit.pilot() == Pilot.PLAYER ? "sync.player" : "sync.npc", new UnitRef(unit.unit()),
                    new Encoded(unit.pilotName()), ratio));
        }
        if (s.proficiency() >= 0)
            rows.add(Line.of("sync.self", String.format(Locale.ROOT, "%.1f", s.proficiency())));
        return rows;
    }

    // ---- 插入栓接入 ----
    public static List<Line> plug(Situation s)
    {
        List<Line> rows = new ArrayList<>();
        var focus = focus(s);
        for (var unit : s.units()) if (focus == null || unit == focus) rows.add(plug(s, unit));
        return rows;
    }

    private static Line plug(Situation s, Unit unit)
    {
        var ref = new UnitRef(unit.unit());
        if (!unit.loaded()) return Line.of("plug.unloaded", ref);
        Key prepare = new Key(KEY + (s.canPrepare() ? "plug.prepare_here" : "plug.prepare_contact"));
        return switch (unit.phase())
        {
            case "PARKED" -> unit.pilot() != Pilot.NONE ? Line.of("plug.seated", ref, prepare)
                    : unit.plug() == null ? Line.of("plug.board_unknown", ref, prepare)
                    : Line.of("plug.board", ref, unit.plug().coordinates(), unit.plug().metres(), bearing(unit.plug()), prepare);
            case "BRIDGE_RETRACTING", "PLUG_INSERTING", "PLUG_LOCKING" -> Line.of("plug.inserting", ref, phase(unit.phase()));
            case "DRAINING", "TO_SILO" -> Line.of("plug.transfer", ref);
            case "SILO_READY" -> Line.of("plug.silo", ref, new Key(KEY + (s.canLaunch() ? "plug.launch_here" : "plug.launch_contact")));
            case "DEPLOYED" -> Line.of("plug.deployed", ref);
            case "DESCENDING", "TO_HANGAR", "FILLING" -> Line.of("plug.returning", ref);
            case "PLUG_FAULT", "PLUG_ABORT_RETURNING", "PLUG_ABORT_DOCKED" -> Line.of("plug.fault", ref);
            case "SERVICE_HOLD" -> Line.of("plug.service_hold", ref);
            default -> Line.of("plug.wait", ref, phase(unit.phase()));
        };
    }

    // ---- 供电与回收 ----
    public static List<Line> power(Situation s)
    {
        List<Line> rows = new ArrayList<>();
        boolean out = false;
        var focus = focus(s);
        for (var unit : s.units())
        {
            var ref = new UnitRef(unit.unit());
            if (!unit.loaded()) { rows.add(Line.of("power.unloaded", ref)); continue; }
            if (HANGAR.contains(unit.phase())) { rows.add(Line.of("power.hangar", ref)); continue; }
            if (SILO.contains(unit.phase())) { rows.add(Line.of("power.silo", ref)); continue; }
            out = true;
            if (unit.healthPercent() < 0) rows.add(Line.of("power.unknown", ref));
            else if (unit.berserk()) rows.add(Line.of("power.berserk", ref));
            else if (unit.cable()) rows.add(Line.of("power.cable", ref));
            else rows.add(Line.of(unit.powerSeconds() < 60 ? "power.internal_low" : "power.internal", ref, unit.powerSeconds()));
            if (unit.recovery()) rows.add(Line.of("power.recovering", ref));
            else rows.add(Line.of(s.canRecover() ? "power.recover_here" : "power.recover_contact", ref));
            if (unit.port() != null && (focus == null || focus == unit))
                rows.add(Line.of("power.port", ref, unit.port().coordinates(), unit.port().metres(), bearing(unit.port())));
        }
        if (!out) rows.add(Line.of("power.none_out"));
        return rows;
    }

    /** Where an NPC pilot is, from the topic PilotRadioR28 gives it. */
    public static String pilotStateKey(String state)
    {
        return KEY + "pilot_state." + (PILOT_STATES.contains(state) ? state : "none");
    }

    private static Unit focus(Situation s)
    {
        for (var unit : s.units()) if (unit.unit() == s.focus()) return unit;
        return null;
    }

    private static Key phase(String phase)
    {
        return new Key("hud.projectseele.phase." + (PHASES.contains(phase) ? phase.toLowerCase(Locale.ROOT) : "unknown"));
    }

    private static Key bearing(Place place)
    {
        return new Key(KEY + "bearing." + Math.floorMod(place.bearing(), 8));
    }

    /** Eight bearings from the caller's x/z to the target's, 0 north (-Z), clockwise. */
    public static int bearing(double dx, double dz)
    {
        double degrees = Math.toDegrees(Math.atan2(dx, -dz));
        return Math.floorMod((int) Math.round(degrees / 45.0), 8);
    }

    // ---- rendering ----
    public static Component render(List<Line> rows)
    {
        MutableComponent all = Component.empty();
        for (int i = 0; i < rows.size(); i++)
        {
            if (i > 0) all.append("\n");
            all.append(render(rows.get(i)));
        }
        return all;
    }

    static Component render(Line line)
    {
        Object[] args = new Object[line.args().size()];
        for (int i = 0; i < args.length; i++) args[i] = renderArg(line.args().get(i));
        return Component.translatable(line.key(), args);
    }

    private static Object renderArg(Object arg)
    {
        if (arg instanceof UnitRef unit) return OperationText.unit(unit.unit());
        if (arg instanceof Key key) return Component.translatable(key.key());
        if (arg instanceof Encoded encoded) return OperationText.read(encoded.value());
        if (arg instanceof Line line) return render(line);
        return arg;
    }

    // ---- reading the world ----
    public static Situation observe(ServerPlayer player, NervStaffEntity npc)
    {
        var level = player.serverLevel();
        var missionLevel = com.projectseele.event.TvCampaignDirector.level(player);
        var campaign = missionLevel == null ? null : TvCampaignSavedData.peek(missionLevel);
        String target = "";
        Place targetPlace = null;
        if (campaign != null && campaign.angel != null && missionLevel.getEntity(campaign.angel) instanceof LivingEntity angel && angel.isAlive())
        {
            target = OperationText.encode(angel.getName());
            targetPlace = angel.level() == player.level() ? place(player, angel.blockPosition()) : null;
        }
        String city = "";
        try
        {
            if (level.dimension().equals(FacilitySchemaV2.DIMENSION))
                city = Tokyo3RetractionDirector.status(level, IntegratedNervMapBuilder.tokyo3Origin(level)).motionReport();
        }
        catch (RuntimeException unavailable) { city = ""; }
        int focus = -1;
        var controlled = EvaPilotResolver.controlTarget(player);
        if (controlled != null) focus = controlled.getUnitVariant();
        else if (player.getVehicle() instanceof EntryPlugCarrierEntity seat && seat.getAssignedVariant() >= 0 && seat.getAssignedVariant() < 3)
            focus = seat.getAssignedVariant();
        else if (campaign != null)
            for (var sortie : campaign.sorties.values())
                if (!sortie.npc && sortie.unit < 3 && player.getUUID().equals(sortie.pilotR45)) { focus = sortie.unit; break; }
        List<Unit> units = new ArrayList<>();
        for (int variant = 0; variant < 3; variant++) units.add(unit(player, level, variant));
        var job = StaffCommandBookR24.order(npc);
        String zone = "", guide = "";
        if (!npc.staffRole().startsWith("un_"))
        {
            zone = NervWayfindingR24.describe(player);
            guide = NervWayfindingR24.activeGuidance(player);
        }
        float proficiency = player.getCapability(com.projectseele.capability.EvaPilotCapability.DATA)
                .map(com.projectseele.capability.EvaPilotData::synchronization).orElse(-1F);
        return new Situation(campaign == null ? "" : campaign.active, campaign == null ? "idle" : campaign.phase, target, targetPlace,
                city, focus, StaffAuthorityR25.allows(npc, "prepare"), StaffAuthorityR25.allows(npc, "launch"),
                StaffAuthorityR25.allows(npc, "recover"), job == null ? -1 : job.unit, job == null ? "" : job.message,
                zone, guide, proficiency, List.copyOf(units));
    }

    private static Unit unit(ServerPlayer player, ServerLevel level, int variant)
    {
        var status = EvaLogisticsDirector.status(level, variant);
        var eva = status.loaded() ? EvaLogisticsDirector.canonicalUnit(level, variant) : null;
        var plug = EntryPlugDirector.canonical(level, variant);
        LivingEntity occupant = eva == null ? null : eva.getPilotEntity();
        if (occupant == null && plug != null && plug.getFirstPassenger() instanceof LivingEntity seated) occupant = seated;
        Pilot pilot = occupant instanceof ServerPlayer ? Pilot.PLAYER : occupant instanceof TrainingPilotEntity ? Pilot.NPC : Pilot.NONE;
        String name = occupant instanceof ServerPlayer person ? OperationText.encode(person.getName())
                : OperationText.encode(StaffDialogueCatalogR24.pilotName(variant));
        var npcPilot = TrainingPilotDirector.existingPilotR45(level, variant);
        Place port = null;
        try { port = place(player, IntegratedNervMapBuilder.surfaceLiftBed(level, variant)); }
        catch (RuntimeException unmapped) { port = null; }
        return new Unit(variant, status.phase(), status.loaded(), pilot, name,
                eva == null ? -1 : Math.round(100 * eva.getHealth() / Math.max(1, eva.getMaxHealth())),
                eva != null && eva.isUmbilicalConnected(), eva == null ? 0 : (int) eva.powerSecondsLeft(),
                eva == null || pilot == Pilot.NONE ? "" : OperationText.encode(eva.synchronizationText(0)),
                eva != null && eva.isBerserk(), npcPilot == null ? "none" : PilotRadioR28.topic(npcPilot),
                StaffRecoveryR47.pending(level, variant) || PilotReturnR39.pending(level, variant),
                plug == null || plug.level() != player.level() ? null : place(player, plug.blockPosition()), port);
    }

    static Place place(ServerPlayer player, BlockPos at)
    {
        double dx = at.getX() + .5 - player.getX(), dz = at.getZ() + .5 - player.getZ();
        return new Place(at.getX(), at.getY(), at.getZ(), (int) Math.round(Math.sqrt(dx * dx + dz * dz)), bearing(dx, dz));
    }

    private PhoneTopicsR66() {}
}
