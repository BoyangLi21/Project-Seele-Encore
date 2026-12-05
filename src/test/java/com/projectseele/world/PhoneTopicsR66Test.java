package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.world.PhoneTopicsR66.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Run with AllChecks: every phone talk topic answers from the state it is given, so two different worlds never get
 * the same reply, and every row it can send is translated with as many %s as it has arguments.
 */
public final class PhoneTopicsR66Test
{
    private static final String KEY = "ops.projectseele.phone_topic.";
    private static int checks;
    private static final List<Line> SEEN = new ArrayList<>();

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static Place at(int metres, int bearing) { return new Place(10, 64, -20, metres, bearing); }

    private static Unit parked(int unit)
    {
        return new Unit(unit, "PARKED", true, Pilot.NONE, "", 100, false, 0, "", false, "standby", false, at(40, 2), at(300, 0));
    }

    private static Unit deployed(int unit, Pilot pilot, boolean cable, int seconds, boolean recovery)
    {
        return new Unit(unit, "DEPLOYED", true, pilot, "\u001e{\"text\":\"Shinji\"}", 72, cable, seconds,
                pilot == Pilot.NONE ? "" : "\u001e{\"text\":\"41.3%\"}", false, pilot == Pilot.NPC ? "field" : "none", recovery,
                null, at(120, 6));
    }

    private static Unit with(Unit u, String phase, Pilot pilot)
    {
        return new Unit(u.unit(), phase, u.loaded(), pilot, u.pilotName(), u.healthPercent(), u.cable(), u.powerSeconds(),
                u.sync(), u.berserk(), u.pilotState(), u.recovery(), u.plug(), u.port());
    }

    private static Unit unloaded(int unit)
    {
        return new Unit(unit, "PARKED", false, Pilot.NONE, "", -1, false, 0, "", false, "none", false, null, null);
    }

    private static Situation world(String mission, String phase, int focus, boolean command, String zone, String guide,
                                   float proficiency, Unit... units)
    {
        return new Situation(mission, phase, "", null, "", focus, command, command, command, -1, "", zone, guide,
                proficiency, List.of(units));
    }

    private static Situation idle(int focus, boolean command, Unit... units)
    {
        return world("", "idle", focus, command, "ops.projectseele.route.current_zone", "", 12.5F, units);
    }

    private static List<Line> ask(String topic, Situation s)
    {
        var rows = PhoneTopicsR66.answer(topic, s);
        SEEN.addAll(rows);
        return rows;
    }

    private static List<String> keys(List<Line> rows) { return rows.stream().map(Line::key).toList(); }

    private static boolean has(List<Line> rows, String key) { return keys(rows).contains(KEY + key); }

    private static Line row(List<Line> rows, String key)
    {
        return rows.stream().filter(l -> l.key().equals(KEY + key)).findFirst().orElseThrow(() -> new AssertionError("No row " + key + " in " + keys(rows)));
    }

    private static Object argKey(Object arg) { return arg instanceof Key k ? k.key() : arg instanceof Line l ? l.key() : arg; }

    public static void main(String[] args) throws Exception
    {
        status();
        directions();
        sync();
        plug();
        power();
        bearings();
        translated();
        System.out.println("PhoneTopicsR66Test: " + checks + " checks passed.");
    }

    private static void status()
    {
        var calm = ask("status", idle(-1, false, parked(0), parked(1), parked(2)));
        check(keys(calm).get(0).equals(KEY + "status.idle"), "No operation reads as idle");
        check(keys(calm).stream().filter(k -> k.equals(KEY + "status.unit")).count() == 3, "Idle status lists all three units");
        check(argKey(row(calm, "status.unit").args().get(2)).equals(KEY + "pilot.none"), "A parked empty unit has no pilot");
        check(argKey(row(calm, "status.unit").args().get(3)).equals(KEY + "condition.hangar"), "A parked unit is on hangar power");

        var won = ask("status", world("", "episode_archived", -1, false, "", "", -1, parked(0)));
        check(keys(won).get(0).equals(KEY + "status.idle_won"), "After an archived win the status says the last operation is done");

        var battle = new Situation("sachiel", "combat", "\u001e{\"text\":\"Sachiel\"}", at(850, 3), "\u001e{\"text\":\"raised\"}", 1,
                false, false, false, 1, "ops.projectseele.staff.order.launch", "", "", 3F,
                List.of(parked(0), deployed(1, Pilot.PLAYER, false, 240, false), unloaded(2)));
        var fight = ask("status", battle);
        var head = row(fight, "status.mission");
        check(argKey(head.args().get(0)).equals("mission.projectseele.sachiel.title"), "The status names the operation");
        check(argKey(head.args().get(1)).equals("ops.projectseele.briefing.phase.combat"), "The status gives the operation phase");
        var target = row(fight, "status.target");
        check(target.args().get(1).equals(850) && argKey(target.args().get(2)).equals(KEY + "bearing.3"), "The target's distance and bearing come from the world");
        check(has(fight, "status.city"), "The city state is reported when known");
        check(has(fight, "status.unit_unloaded"), "An unloaded unit says its data will follow");
        check(has(fight, "status.order"), "The caller's own order is listed");
        var out = fight.stream().filter(l -> l.key().equals(KEY + "status.unit") && ((UnitRef) l.args().get(0)).unit() == 1).findFirst().orElseThrow();
        check(argKey(out.args().get(2)).equals(KEY + "pilot.aboard"), "A piloted unit names its pilot");
        check(argKey(out.args().get(3)).equals(KEY + "condition.internal"), "A deployed unit off the cable reports internal power");
        var far = new Situation("sachiel", "approach", "\u001e{\"text\":\"Sachiel\"}", null, "", -1, false, false, false, -1, "", "", "", -1, List.of());
        check(has(ask("status", far), "status.target_far"), "A target on another level reads as outside the area");
        check(!keys(calm).equals(keys(fight)), "Calm and battle give different status replies");
    }

    private static void directions()
    {
        var plain = ask("directions", idle(-1, false, parked(0), parked(1), parked(2)));
        check(keys(plain).equals(List.of(KEY + "directions.zone")), "Without guidance or a unit, directions give the zone (which asks for a destination)");
        var guided = ask("directions", world("", "idle", -1, false, "ops.projectseele.route.current_zone", "\u001e{\"text\":\"Cage · left\"}", -1, parked(1)));
        check(has(guided, "directions.guiding"), "Active walking guidance is reported");
        var nowhere = ask("directions", world("", "idle", -1, false, "", "", -1, parked(1)));
        check(keys(nowhere).equals(List.of(KEY + "directions.pick")), "No zone falls back to the pick hint");
        var boarding = ask("directions", idle(1, false, parked(0), parked(1), parked(2)));
        var plug = row(boarding, "directions.plug");
        check(plug.args().get(2).equals(40) && argKey(plug.args().get(3)).equals(KEY + "bearing.2"), "An empty parked focus unit points to its entry plug");
        var out = ask("directions", world("sachiel", "combat", 1, false, "", "", -1, parked(0), deployed(1, Pilot.PLAYER, false, 200, false)));
        var port = row(out, "directions.port");
        check(port.args().get(2).equals(120) && argKey(port.args().get(3)).equals(KEY + "bearing.6"), "A deployed focus unit points to its recovery port");
        check(!has(out, "directions.plug"), "A deployed unit gets no boarding hint");
    }

    private static void sync()
    {
        var npcPilot = deployed(0, Pilot.NPC, true, 0, false);
        var rows = ask("sync", world("sachiel", "combat", 1, false, "", "", 18.25F, npcPilot, deployed(1, Pilot.PLAYER, false, 100, false), parked(2)));
        check(has(rows, "sync.npc") && has(rows, "sync.player") && has(rows, "sync.empty"), "Each unit says who is aboard");
        check(row(rows, "sync.npc").args().get(2) instanceof Encoded e && e.value().contains("41.3%"), "The ratio is the unit's live synch text");
        check(argKey(row(rows, "sync.empty").args().get(1)).equals(KEY + "pilot_state.standby"), "An empty unit says where its pilot is");
        check(row(rows, "sync.self").args().get(0).equals("18.3") || row(rows, "sync.self").args().get(0).equals("18.2"), "The caller's proficiency is reported to one decimal");
        var berserk = new Unit(1, "DEPLOYED", true, Pilot.PLAYER, "", 10, false, 0, "", true, "none", false, null, null);
        check(argKey(row(ask("sync", world("", "idle", -1, false, "", "", -1, berserk)), "sync.player").args().get(2)).equals("hud.projectseele.sync.range"),
                "A berserk unit's ratio cannot be measured");
        var noData = new Unit(1, "DEPLOYED", true, Pilot.NPC, "", 10, false, 0, "", false, "field", false, null, null);
        check(argKey(row(ask("sync", world("", "idle", -1, false, "", "", -1, noData)), "sync.npc").args().get(2)).equals("hud.projectseele.sync.absent"),
                "No synch text reads as absent");
        check(!has(ask("sync", world("", "idle", -1, false, "", "", -1, parked(0))), "sync.self"), "No pilot data, no proficiency row");
        var walking = new Unit(0, "PARKED", true, Pilot.NONE, "", 100, false, 0, "", false, "boarding", false, null, null);
        check(argKey(row(ask("sync", world("", "idle", -1, false, "", "", -1, walking)), "sync.empty").args().get(1)).equals(KEY + "pilot_state.boarding"),
                "A pilot on the way says so");
    }

    private static void plug()
    {
        var own = ask("plug", idle(1, true, parked(0), parked(1), parked(2)));
        check(own.size() == 1 && keys(own).get(0).equals(KEY + "plug.board"), "With a unit of one's own, only that unit is explained");
        check(argKey(own.get(0).args().get(4)).equals(KEY + "plug.prepare_here"), "A contact who may prepare says where to press");
        var asked = ask("plug", idle(1, false, parked(0), parked(1), parked(2)));
        check(argKey(asked.get(0).args().get(4)).equals(KEY + "plug.prepare_contact"), "A contact who may not prepare says whom to ask");
        check(ask("plug", idle(-1, false, parked(0), parked(1), parked(2))).size() == 3, "Without a unit of one's own every unit is explained");
        var seated = ask("plug", idle(1, true, with(parked(1), "PARKED", Pilot.PLAYER)));
        check(has(seated, "plug.seated"), "A seated pilot is told to prepare");
        var silo = ask("plug", idle(1, true, with(parked(1), "SILO_READY", Pilot.PLAYER)));
        check(argKey(row(silo, "plug.silo").args().get(1)).equals(KEY + "plug.launch_here"), "On the pad a launch officer points at the launch button");
        var siloAsk = ask("plug", idle(1, false, with(parked(1), "SILO_READY", Pilot.PLAYER)));
        check(argKey(row(siloAsk, "plug.silo").args().get(1)).equals(KEY + "plug.launch_contact"), "Without launch rights the contact names who launches");
        check(has(ask("plug", idle(1, true, with(parked(1), "PLUG_INSERTING", Pilot.PLAYER))), "plug.inserting"), "Insertion is reported");
        check(has(ask("plug", idle(1, true, with(parked(1), "TO_SILO", Pilot.PLAYER))), "plug.transfer"), "The transfer is reported");
        check(has(ask("plug", idle(1, true, with(parked(1), "DEPLOYED", Pilot.PLAYER))), "plug.deployed"), "A deployed unit says to recover first");
        check(has(ask("plug", idle(1, true, with(parked(1), "PLUG_FAULT", Pilot.PLAYER))), "plug.fault"), "A plug fault says what to do");
        check(has(ask("plug", idle(1, true, with(parked(1), "SERVICE_HOLD", Pilot.PLAYER))), "plug.service_hold"), "A service hold says to order a recovery");
        check(has(ask("plug", idle(1, true, with(parked(1), "FILLING", Pilot.PLAYER))), "plug.returning"), "A returning unit says the bridge comes back");
        check(has(ask("plug", idle(2, true, unloaded(2))), "plug.unloaded"), "An unloaded unit asks to try again");
        var noPlug = new Unit(1, "PARKED", true, Pilot.NONE, "", 100, false, 0, "", false, "standby", false, null, null);
        check(has(ask("plug", idle(1, true, noPlug)), "plug.board_unknown"), "Without a plug position the boarding hint stays general");
    }

    private static void power()
    {
        var home = ask("power", idle(-1, false, parked(0), parked(1), parked(2)));
        check(keys(home).stream().filter(k -> k.equals(KEY + "power.hangar")).count() == 3 && has(home, "power.none_out"),
                "With every unit home, power says so and how it will report");
        var silo = ask("power", idle(-1, false, with(parked(0), "SILO_READY", Pilot.PLAYER)));
        check(has(silo, "power.silo") && has(silo, "power.none_out"), "A unit in the shaft is on external power and not out");
        var lots = ask("power", world("sachiel", "combat", 1, true, "", "", -1, deployed(1, Pilot.PLAYER, false, 240, false)));
        check(row(lots, "power.internal").args().get(1).equals(240), "Internal power gives the seconds left");
        check(has(lots, "power.recover_here") && has(lots, "power.port") && !has(lots, "power.none_out"), "A recovery officer explains recovery and the port");
        var low = ask("power", world("sachiel", "combat", 1, false, "", "", -1, deployed(1, Pilot.PLAYER, false, 25, false)));
        check(has(low, "power.internal_low") && has(low, "power.recover_contact"), "Under a minute is a warning; without rights the contact names who recovers");
        var cable = ask("power", world("sachiel", "combat", 1, false, "", "", -1, deployed(1, Pilot.PLAYER, true, 0, false)));
        check(has(cable, "power.cable"), "A unit on the cable says so");
        var coming = ask("power", world("sachiel", "combat", 1, true, "", "", -1, deployed(1, Pilot.NPC, false, 300, true)));
        check(has(coming, "power.recovering") && !has(coming, "power.recover_here"), "A recovery under way is not offered again");
        var other = ask("power", world("sachiel", "combat", 0, true, "", "", -1, parked(0), deployed(1, Pilot.NPC, false, 300, false)));
        check(!has(other, "power.port"), "The port is given for one's own unit when one has one");
        var berserk = new Unit(1, "DEPLOYED", true, Pilot.PLAYER, "", 10, false, 0, "", true, "none", false, null, null);
        check(has(ask("power", world("", "idle", -1, false, "", "", -1, berserk)), "power.berserk"), "A berserk unit's power reading is void");
        var noData = new Unit(1, "DEPLOYED", true, Pilot.NONE, "", -1, false, 0, "", false, "none", false, null, null);
        check(has(ask("power", world("", "idle", -1, false, "", "", -1, noData)), "power.unknown"), "A deployed unit out of range has no power data");
        check(has(ask("power", world("", "idle", -1, false, "", "", -1, unloaded(1))), "power.unloaded"), "An unloaded unit has no data yet");
    }

    private static void bearings()
    {
        check(PhoneTopicsR66.bearing(0, -10) == 0, "-Z is north");
        check(PhoneTopicsR66.bearing(10, -10) == 1, "+X-Z is north-east");
        check(PhoneTopicsR66.bearing(10, 0) == 2, "+X is east");
        check(PhoneTopicsR66.bearing(0, 10) == 4, "+Z is south");
        check(PhoneTopicsR66.bearing(-10, 0) == 6, "-X is west");
        check(PhoneTopicsR66.bearing(-10, -10) == 7, "-X-Z is north-west");
        check(PhoneTopicsR66.pilotStateKey("ready").equals(KEY + "pilot_state.ready"), "A known pilot state keeps its key");
        check(PhoneTopicsR66.pilotStateKey("hit").equals(KEY + "pilot_state.none"), "An unknown pilot state reads as out of range");
    }

    private static void translated() throws Exception
    {
        Path lang = Path.of("src/main/resources/assets/projectseele/lang");
        JsonObject en = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).getAsJsonObject();
        List<Object> pending = new ArrayList<>(SEEN);
        while (!pending.isEmpty())
        {
            Object item = pending.remove(pending.size() - 1);
            String key = item instanceof Line l ? l.key() : item instanceof Key k ? k.key() : null;
            if (key == null) continue;
            check(en.has(key) && zh.has(key), "Untranslated phone row " + key);
            int args = item instanceof Line l ? l.args().size() : 0;
            check(placeholders(en.get(key).getAsString()) == args && placeholders(zh.get(key).getAsString()) == args,
                    key + " needs " + args + " placeholders in both languages");
            if (item instanceof Line l) pending.addAll(l.args());
        }
        for (String topic : List.of("status", "directions", "sync", "plug", "power", "chat"))
            check(en.has("screen.projectseele.phone.topic_hint." + topic) && zh.has("screen.projectseele.phone.topic_hint." + topic), "Topic " + topic + " has a hint");
    }

    private static int placeholders(String text) { return text.split("%s", -1).length - 1; }
}
