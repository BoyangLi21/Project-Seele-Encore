package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Run with AllChecks: lines that belong to one scene of the series (owner 12-05: the ramen order, the cello, the beer)
 * are said only while that scene holds, and every dialogue key is translated.
 */
public final class DialogueContextR66Test
{
    private static final String D = "dialogue.projectseele.";
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** Game ticks for a clock hour: 0 is 06:00. */
    private static long at(double hour) { return Math.round((hour - 6) * 1000 + 24000) % 24000; }

    private static Set<String> scene(double hour, String mission, String phase) { return DialogueContextR66.contexts(at(hour), mission, phase); }

    public static void main(String[] args) throws Exception
    {
        check(scene(12, "", "idle").equals(Set.of(DialogueContextR66.MEAL)), "Noon is a meal");
        check(scene(9, "", "idle").isEmpty(), "Mid-morning is no scene");
        check(scene(18, "", "idle").equals(Set.of(DialogueContextR66.MEAL, DialogueContextR66.EVENING)), "18:00 is dinner and evening");
        check(scene(19.8, "", "idle").equals(Set.of(DialogueContextR66.EVENING)), "19:48 is evening after dinner");
        check(scene(22, "", "idle").equals(Set.of(DialogueContextR66.NIGHT)), "22:00 is night");
        check(scene(3, "", "idle").equals(Set.of(DialogueContextR66.NIGHT)), "03:00 is night");
        check(scene(5.5, "", "idle").isEmpty(), "05:30 is no scene");
        check(scene(9, "sachiel", "combat").equals(Set.of(DialogueContextR66.MISSION)), "A running operation is a mission");
        check(scene(9, "sachiel", "alert").contains(DialogueContextR66.MISSION), "An alert is a mission");
        check(scene(9, "sachiel", "combat_victory").equals(Set.of(DialogueContextR66.AFTER_WIN)), "A won fight is after the win, not a mission");
        check(scene(9, "", "episode_archived").equals(Set.of(DialogueContextR66.AFTER_WIN)), "The archived win stays until the next operation");
        check(scene(9, "sachiel", "failure").isEmpty(), "A failed operation is neither");
        check(scene(9, "sachiel", "cancel").isEmpty(), "A cancelled operation is neither");
        check(DialogueContextR66.contexts(at(12) + 24000L * 5, "", "idle").equals(Set.of(DialogueContextR66.MEAL)), "The clock wraps by day");

        var profiles = new LinkedHashMap<String, Map<String, List<String>>>();
        var root = JsonParser.parseString(Files.readString(Path.of("src/main/resources/data/projectseele/nerv_dialogue/profiles.json"))).getAsJsonObject();
        StaffDialogueCatalogR24.addProfiles(root, profiles);

        // Every topic@context names a context the game can be in, and the scene-bound lines sit only there.
        Set<String> known = Set.of(DialogueContextR66.MEAL, DialogueContextR66.EVENING, DialogueContextR66.NIGHT, DialogueContextR66.MISSION, DialogueContextR66.AFTER_WIN);
        Map<String, String> bound = Map.of(
                D + "rei.chat_idle.3", "rei/chat_idle@meal",
                D + "shinji.chat_idle.1", "shinji/chat_idle@evening",
                D + "shinji.chat_idle.2", "shinji/chat_idle@evening",
                D + "misato.chat_idle.1", "misato/chat_idle@meal",
                D + "misato.chat_idle.2", "misato/chat_idle@night",
                D + "shinji.chat_return.0", "shinji/chat_return@after_win",
                D + "shinji.standby.1", "shinji/standby@mission",
                D + "shinji.standby.2", "shinji/standby@mission");
        Map<String, List<String>> where = new HashMap<>();
        for (var person : profiles.entrySet())
            for (var topic : person.getValue().entrySet())
            {
                int at = topic.getKey().indexOf('@');
                if (at >= 0) check(known.contains(topic.getKey().substring(at + 1)), "Unknown dialogue context " + person.getKey() + "/" + topic.getKey());
                for (String line : topic.getValue()) where.computeIfAbsent(line, k -> new ArrayList<>()).add(person.getKey() + "/" + topic.getKey());
            }
        for (var entry : bound.entrySet())
            check(where.getOrDefault(entry.getKey(), List.of()).equals(List.of(entry.getValue())), entry.getKey() + " belongs only to " + entry.getValue() + ", found " + where.get(entry.getKey()));

        // The catalog adds them only while the scene holds.
        check(pool(profiles, "rei", "chat_idle", scene(12, "", "idle")).contains(D + "rei.chat_idle.3"), "Rei orders ramen at lunch");
        check(!pool(profiles, "rei", "chat_idle", scene(9, "", "idle")).contains(D + "rei.chat_idle.3"), "Rei does not order ramen mid-morning");
        check(pool(profiles, "shinji", "chat_idle", scene(19, "", "idle")).contains(D + "shinji.chat_idle.1"), "Shinji mentions cello practice in the evening");
        check(!pool(profiles, "shinji", "chat_idle", scene(10, "", "idle")).contains(D + "shinji.chat_idle.1"), "No cello practice talk in the morning");
        check(!pool(profiles, "shinji", "chat_idle", scene(10, "", "idle")).contains(D + "shinji.chat_idle.2"), "No dinner talk in the morning");
        check(pool(profiles, "misato", "chat_idle", scene(22, "", "idle")).contains(D + "misato.chat_idle.2"), "Misato's beer comes at night");
        check(!pool(profiles, "misato", "chat_idle", scene(12, "", "idle")).contains(D + "misato.chat_idle.2"), "No beer at noon");
        check(pool(profiles, "shinji", "chat_return", scene(10, "", "episode_archived")).contains(D + "shinji.chat_return.0"), "Praise from Father only after a win");
        check(!pool(profiles, "shinji", "chat_return", scene(10, "sachiel", "failure")).contains(D + "shinji.chat_return.0"), "No praise after a failure");
        check(pool(profiles, "shinji", "standby", scene(10, "sachiel", "alert")).contains(D + "shinji.standby.1"), "Shinji volunteers only while an operation runs");
        check(!pool(profiles, "shinji", "standby", scene(10, "", "idle")).contains(D + "shinji.standby.2"), "No reluctant boarding line with no operation");
        check(!pool(profiles, "shinji", "standby", scene(10, "", "idle")).isEmpty(), "Shinji still answers on standby without an operation");
        check(!pool(profiles, "rei", "chat_idle", scene(9, "", "idle")).isEmpty(), "Every chat pool keeps everyday lines outside any scene");
        check(StaffDialogueCatalogR24.pool(profiles, "nobody", "technician", "greeting", Set.of()).equals(
                StaffDialogueCatalogR24.pool(profiles, "technician", "technician", "greeting", Set.of())), "Unknown skins still fall back to the technician");

        // Every key a profile can say is translated, and the lines the owner flagged no longer read as their old scene.
        Path lang = Path.of("src/main/resources/assets/projectseele/lang");
        JsonObject en = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).getAsJsonObject();
        for (String line : where.keySet())
            if (line.startsWith("dialogue.projectseele.") || line.startsWith("ops.projectseele."))
                check(en.has(line) && zh.has(line), "Untranslated dialogue " + line);
        check(!zh.get(D + "ritsuko.greeting.0").getAsString().equals("请多指教了"), "Ritsuko no longer greets the commander like a newcomer");
        check(!zh.get(D + "fuyutsuki.greeting.0").getAsString().equals("我知道了"), "Fuyutsuki's greeting answers a call");
        check(!zh.get(D + "asuka.evade.2").getAsString().contains("别过来"), "Asuka's dodge shout is not her mind-attack scream");
        check(zh.get(D + "rei.chat_idle.3").getAsString().startsWith("吃饭"), "The ramen line says it is about food");
        System.out.println("DialogueContextR66Test: " + checks + " checks passed.");
    }

    private static List<String> pool(Map<String, Map<String, List<String>>> profiles, String skin, String topic, Set<String> scene)
    {
        return StaffDialogueCatalogR24.pool(profiles, skin, "technician", topic, scene);
    }
}
