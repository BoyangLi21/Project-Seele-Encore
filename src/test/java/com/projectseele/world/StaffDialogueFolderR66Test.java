package com.projectseele.world;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Run with AllChecks: every file in data/projectseele/nerv_dialogue goes through the staff dialogue loader the way a
 * datapack reload sends it (R66: combat_voice.json in that folder stopped every world from loading).
 */
public final class StaffDialogueFolderR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception
    {
        Path folder = Path.of("src/main/resources/data/projectseele/nerv_dialogue");
        Map<String, Map<String, List<String>>> profiles = new LinkedHashMap<>();
        List<Path> files;
        try (var listing = Files.list(folder)) { files = listing.filter(p -> p.toString().endsWith(".json")).sorted().toList(); }
        check(!files.isEmpty(), "The dialogue folder has files");
        for (Path file : files)
        {
            var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            StaffDialogueCatalogR24.addProfiles(root, profiles);
            check(true, "Loaded " + file.getFileName());
        }
        check(files.stream().anyMatch(p -> p.getFileName().toString().equals("combat_voice.json")), "combat_voice.json is in the folder and loads");
        check(profiles.containsKey("technician"), "Staff profiles still load (the technician fallback is there)");
        check(!profiles.containsKey("moments"), "The combat voice file adds no staff profile");
        System.out.println("StaffDialogueFolderR66Test: " + checks + " checks passed.");
    }
}
