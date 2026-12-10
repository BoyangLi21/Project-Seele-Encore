package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.entity.EvaUnit01Entity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Run with AllChecks (R66): the command room's lines at the turning points of a sortie (PlugCommsR66). Every line is
 * written in both languages with the same blanks, filled by what the code gives; every speaker, voice and figure is
 * one the code knows; a pilot's own line never goes to a player pilot; every step of a sortie and every beat of the
 * finale has something to say whoever flies; the mission's own lines win over the general ones and stay out of the
 * other missions; the general ones take turns.
 */
public final class PlugCommsR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static int blanks(String text)
    {
        return text.replace("%%", "").split("%s", -1).length - 1;
    }

    public static void main(String[] args) throws Exception
    {
        Path lang = Path.of("src/main/resources/assets/projectseele/lang");
        JsonObject english = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
        JsonObject chinese = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).getAsJsonObject();
        var events = PlugCommsR66.events();
        check(events.keySet().equals(PlugCommsR66.RAISED), "the table holds exactly the events the code raises: " + events.keySet());

        Set<String> keys = new HashSet<>();
        for (var event : events.values())
        {
            check(!event.variants().isEmpty(), event.id() + " has no variant");
            check(event.cooldown() == -1 || event.cooldown() >= 600, event.id() + " would come back within half a minute");
            for (var variant : event.variants())
            {
                check(!variant.beats().isEmpty(), event.id() + " has an empty variant");
                check(PlugCommsR66.VOICES.containsAll(variant.voices()), event.id() + " names an unknown voice " + variant.voices());
                for (String mission : variant.missions()) check(mission.matches("!?[a-z]+"), event.id() + " names a mission oddly: " + mission);
                boolean npcOnly = !variant.voices().isEmpty() && !variant.voices().contains("player");
                Set<String> inVariant = new HashSet<>();
                for (var beat : variant.beats())
                {
                    check(PlugCommsR66.SPEAKERS.contains(beat.speaker()), event.id() + ": unknown speaker " + beat.speaker());
                    check(!beat.speaker().equals("pilot") || npcOnly, event.id() + ": a pilot's own line in a variant a player pilot could get");
                    check(PlugCommsR66.ARGS.containsAll(beat.args()), event.id() + ": unknown figure in " + beat.args());
                    check(inVariant.add(beat.line()), event.id() + " says " + beat.line() + " twice in one exchange");
                    check(beat.line().startsWith("radio.projectseele.comms." + event.id() + "."), beat.line() + " is not one of " + event.id() + "'s lines");
                    check(chinese.has(beat.line()) && english.has(beat.line()), "untranslated " + beat.line());
                    String zh = chinese.get(beat.line()).getAsString(), en = english.get(beat.line()).getAsString();
                    check(blanks(zh) == beat.args().size() && blanks(en) == beat.args().size(),
                            beat.line() + " has " + blanks(zh) + "/" + blanks(en) + " blanks for " + beat.args().size() + " figures");
                    check(zh.length() <= 32, beat.line() + " is too long for the plug's window (" + zh.length() + ")");
                    keys.add(beat.line());
                }
            }
        }
        // Every line written is said somewhere: no orphan text.
        for (String key : chinese.keySet())
            if (key.startsWith("radio.projectseele.comms.")) check(keys.contains(key), key + " is written but never said");
        for (String key : english.keySet())
            if (key.startsWith("radio.projectseele.comms.")) check(keys.contains(key), key + " is written in English but never said");

        // Every step of a sortie, every beat of the finale and every weapon has a line whoever flies, in any mission.
        List<String> always = List.of("activation", "activated", "ready", "launch", "surface", "field_lost", "angel_wounded",
                "angel_critical", "weapon_rifle", "weapon_knife", "weapon_lance", "weapon_sword", "weapon_shield", "weapon_n2",
                "mission_won", "commander_aside", "status_report", "finale_start", "finale_pry", "finale_snap", "finale_end", "finale_after");
        for (String id : always)
            for (String voice : PlugCommsR66.VOICES)
                for (String mission : new String[]{"", "sachiel", "shamshel", "sahaquiel", "gaghiel"})
                    for (boolean external : new boolean[]{true, false})
                        check(PlugCommsR66.choose(events.get(id), voice, mission, external, true, 0) != null,
                                id + " says nothing to " + voice + " in '" + mission + "' (" + (external ? "external" : "internal") + ")");
        // ...also while the synchronisation figure is out of range.
        for (String voice : PlugCommsR66.VOICES)
        {
            var activated = PlugCommsR66.choose(events.get("activated"), voice, "", true, false, 0);
            check(activated == null || activated.beats().stream().noneMatch(beat -> beat.args().contains("sync")), "no figure is read out while there is none");
            check(PlugCommsR66.choose(events.get("status_report"), voice, "", true, false, 0) != null, "a status report without the figure");
        }

        // The mission's own lines first; a player pilot never answers in someone else's voice.
        var ready = PlugCommsR66.choose(events.get("ready"), "player", "sachiel", true, true, 0);
        check(ready.missions().contains("sachiel"), "the first battle's own exchange before the launch");
        check(ready.beats().stream().anyMatch(beat -> beat.speaker().equals("gendo")), "the commander answers before the first launch");
        var asuka = PlugCommsR66.choose(events.get("ready"), "asuka", "", true, true, 0);
        check(asuka.voices().contains("asuka") && asuka.beats().stream().anyMatch(beat -> beat.speaker().equals("pilot")), "Asuka answers Misato herself");
        // The Yashima operation has its own combat radio (TvYashimaCombatCommsR54); the first battle its own approach line.
        for (String id : new String[]{"approach", "contact", "neutralize", "angel_wounded", "angel_critical", "weapon_cannon"})
            check(PlugCommsR66.choose(events.get(id), "player", "ramiel", true, true, 0) == null, id + " is not said over the Yashima radio");
        for (String id : new String[]{"approach", "contact"})
        {
            check(PlugCommsR66.choose(events.get(id), "player", "sachiel", true, true, 0) == null, id + " is not said over Misato's own approach line");
            check(PlugCommsR66.choose(events.get(id), "player", "shamshel", true, true, 0) != null, id + " is said in the other missions");
        }
        // Among equals they take turns, and the same one comes back only after the others.
        var first = PlugCommsR66.choose(events.get("surface"), "player", "", true, true, 0);
        var second = PlugCommsR66.choose(events.get("surface"), "player", "", true, true, 1);
        check(first != second, "the general lines take turns");
        check(PlugCommsR66.choose(events.get("surface"), "player", "", true, true, 2) == first, "and come round again");
        // The power report follows the cable.
        var internal = PlugCommsR66.choose(events.get("status_report"), "player", "", false, true, 1);
        check(internal.power() == null || internal.power().equals("internal"), "no 'external power stable' on the battery");

        // Every weapon but the fists has its event; Unit-02's slot for the Lance is its sword.
        for (int weapon : new int[]{EvaUnit01Entity.WEAPON_KNIFE, EvaUnit01Entity.WEAPON_CANNON, EvaUnit01Entity.WEAPON_LANCE, EvaUnit01Entity.WEAPON_RIFLE,
                EvaUnit01Entity.WEAPON_N2, EvaUnit01Entity.WEAPON_SWORD_R45, EvaUnit01Entity.WEAPON_SHIELD_R45})
        {
            String id = PlugCommsR66.weaponEvent(weapon, EvaUnit01Entity.UNIT_01);
            check(id != null && events.containsKey(id), "weapon " + weapon + " has no event");
        }
        check(PlugCommsR66.weaponEvent(EvaUnit01Entity.WEAPON_FISTS, EvaUnit01Entity.UNIT_01) == null, "bare hands are not a weapon drawn");
        check("weapon_sword".equals(PlugCommsR66.weaponEvent(EvaUnit01Entity.WEAPON_LANCE, EvaUnit01Entity.UNIT_02)), "Unit-02's double blade is its sword");
        System.out.println("Plug comms: " + events.size() + " events, " + keys.size() + " lines, " + checks + " checks");
    }
}
