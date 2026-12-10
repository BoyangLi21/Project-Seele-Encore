package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

public final class CombatVoiceR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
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
        Set<String> speakers = Set.of("pilot", "misato", "ritsuko", "maya", "hyuga", "aoba");
        int total = 0;
        for (var moment : CombatVoiceR66.Moment.values())
            for (String voice : new String[]{"player", "shinji", "rei", "asuka"})
            {
                var lines = CombatVoiceR66.lines(moment.id, voice);
                boolean player = voice.equals("player");
                if (player && moment == CombatVoiceR66.Moment.CORE_EXPOSED)
                {
                    // Misato's fire order already covers a player gunner.
                    check(lines.isEmpty(), "A player gunner gets only Misato's order at the exposed core");
                    continue;
                }
                long own = lines.stream().filter(line -> line.speaker().equals("pilot")).count();
                check(player ? own == 0 && lines.size() >= 5 : own >= 4,
                        moment.id + "/" + voice + " has too few lines: " + lines.size() + " (" + own + " own)");
                if (!player && moment != CombatVoiceR66.Moment.CORE_EXPOSED)
                    check(lines.size() - own >= 3, moment.id + "/" + voice + " needs the command room calling the pilot by name");
                for (var line : lines)
                {
                    check(speakers.contains(line.speaker()), "Unknown speaker " + line.speaker());
                    check(english.has(line.key()) && chinese.has(line.key()), "Untranslated combat line " + line.key());
                    int zh = placeholders(chinese.get(line.key()).getAsString()), en = placeholders(english.get(line.key()).getAsString());
                    check(zh == en && zh <= 1, "Placeholders differ in " + line.key());
                    total++;
                }
            }
        // Pilot tactic shouts are rotated variants: at least three per pilot and topic.
        var profiles = JsonParser.parseString(Files.readString(Path.of(
                "src/main/resources/data/projectseele/nerv_dialogue/profiles.json"))).getAsJsonObject().getAsJsonObject("profiles");
        for (String pilot : new String[]{"shinji", "rei", "asuka"})
            for (String topic : new String[]{"weapon_approach", "weapon_acquired", "enroute", "evade", "ranged", "close_in", "melee", "finale_spacing", "returning"})
                check(profiles.getAsJsonObject(pilot).getAsJsonArray(topic).size() >= 4, pilot + " " + topic + " needs four or more shouts");
        System.out.println("Combat voice: " + total + " lines over every moment, voice and speaker check out");
    }
}
