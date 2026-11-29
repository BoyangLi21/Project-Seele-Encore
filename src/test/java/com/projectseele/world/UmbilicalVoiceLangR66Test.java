package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Run with AllChecks: the umbilical's radio moments, their power filter and every new text in both languages (R66). */
public final class UmbilicalVoiceLangR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static int placeholders(String text)
    {
        return text.split("%s", -1).length - 1;
    }

    public static void main(String[] args) throws Exception
    {
        Path lang = Path.of("src/main/resources/assets/projectseele/lang");
        JsonObject english = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
        JsonObject chinese = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).getAsJsonObject();
        JsonObject moments = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/data/projectseele/nerv_dialogue/combat_voice.json"))).getAsJsonObject().getAsJsonObject("moments");

        // Every row's optional power field names a state the filter knows.
        int tagged = 0;
        for (var moment : moments.entrySet())
            for (var voice : moment.getValue().getAsJsonObject().entrySet())
                for (var item : voice.getValue().getAsJsonArray())
                {
                    var row = item.getAsJsonObject();
                    if (!row.has("power")) continue;
                    tagged++;
                    check(CombatVoiceR66.POWER_STATES.contains(row.get("power").getAsString()), "Unknown power state in " + row);
                }
        check(tagged > 100, "The umbilical moments and the cable-intact lines carry a power state: " + tagged);

        // The four new moments, with the state they are said in.
        Map<CombatVoiceR66.Moment, String> said = Map.of(CombatVoiceR66.Moment.CABLE_CUT, "internal", CombatVoiceR66.Moment.CABLE_PURGED, "internal",
                CombatVoiceR66.Moment.POWER_RESTORED, "external", CombatVoiceR66.Moment.CABLE_LIMIT, "external");
        for (var entry : said.entrySet())
            for (String voice : new String[] {"player", "shinji", "rei", "asuka"})
            {
                var lines = CombatVoiceR66.lines(entry.getKey().id, voice);
                check(!lines.isEmpty(), entry.getKey() + " has lines for " + voice);
                for (var line : lines)
                    check(entry.getValue().equals(line.power()), line.key() + " is said " + entry.getValue());
                boolean external = entry.getValue().equals("external");
                check(CombatVoiceR66.forPower(lines, external).size() == lines.size(), "All of them pass in their own state");
                check(CombatVoiceR66.forPower(lines, !external).isEmpty(), "None of them in the other");
            }

        // "The cable is intact" can no longer be said on the battery (audit L10).
        for (String key : List.of("combat.projectseele.hit_taken.player.6", "combat.projectseele.field_broken.player.5",
                "combat.projectseele.engage.rei.9", "combat.projectseele.field_broken.rei.8", "combat.projectseele.hit_taken.rei.8",
                "combat.projectseele.core_exposed.rei.8"))
        {
            String[] parts = key.split("\\.");
            var pool = CombatVoiceR66.lines(parts[2], parts[3]);
            check(pool.stream().anyMatch(line -> line.key().equals(key)), key + " is in its pool");
            check(CombatVoiceR66.forPower(pool, false).stream().noneMatch(line -> line.key().equals(key)), key + " is not said on the battery");
            check(CombatVoiceR66.forPower(pool, true).stream().anyMatch(line -> line.key().equals(key)), key + " is said on the cable");
            check(!CombatVoiceR66.forPower(pool, false).isEmpty(), parts[2] + "/" + parts[3] + " still has lines on the battery");
        }
        var hits = CombatVoiceR66.lines("hit_taken", "player");
        check(CombatVoiceR66.forPower(hits, false).size() == hits.size() - 1, "Only the cable-intact hit line drops out on the battery");

        // Tokyo-3's power buildings have no sockets yet: no line sends the pilot to one.
        for (var key : chinese.keySet())
            if (key.startsWith("combat.projectseele.power_low."))
                check(!chinese.get(key).getAsString().contains("电源大楼") && !english.get(key).getAsString().contains("power building"),
                        key + " sends the pilot to a power building");

        // Every new text in both languages, with the same placeholders.
        Set<String> keys = new java.util.TreeSet<>(List.of("key.projectseele.umbilical",
                "msg.projectseele.power_connected", "msg.projectseele.power_cable_severed", "msg.projectseele.umbilical.purged",
                "msg.projectseele.umbilical.limit_pulled", "msg.projectseele.umbilical.limit_warning", "msg.projectseele.umbilical.socket_lost",
                "msg.projectseele.umbilical.already", "msg.projectseele.umbilical.none_in_reach", "msg.projectseele.umbilical.none_known",
                "msg.projectseele.umbilical.unavailable", "hud.projectseele.cockpit.purged", "hud.projectseele.cockpit.cut",
                "hud.projectseele.cockpit.purged_alt", "hud.projectseele.cockpit.cut_alt", "hud.projectseele.cockpit.charging",
                "hud.projectseele.cockpit.cable", "hud.projectseele.cockpit.socket", "hud.projectseele.cockpit.no_socket",
                "hud.projectseele.power_battery_purged", "hud.projectseele.power_battery_cut", "hud.projectseele.combat.power_external_cable",
                "hud.projectseele.combat.power_purged", "hud.projectseele.combat.power_cut", "ops.projectseele.telemetry.purged",
                "ops.projectseele.telemetry.cut", "ops.projectseele.telemetry_report.power_time_r66"));
        for (var moment : said.keySet())
            for (String voice : new String[] {"player", "shinji", "rei", "asuka"})
                for (var line : CombatVoiceR66.lines(moment.id, voice)) keys.add(line.key());
        for (String key : keys)
        {
            check(chinese.has(key) && english.has(key), "Untranslated " + key);
            check(placeholders(chinese.get(key).getAsString()) == placeholders(english.get(key).getAsString()), "Placeholders differ in " + key);
        }
        check(keys.size() > 120, "All the new texts were looked at: " + keys.size());
        System.out.println("UmbilicalVoiceLangR66Test: " + checks + " checks passed.");
    }
}
