package com.projectseele.entity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Run with AllChecks: no Angel breaks the map (owner 2026-12-01, after a Sachiel battle cratered the city: "别让他毁坏
 * 地形了"). Read from the sources: every Angel class, the classes named after an Angel, the Angels' surface assault and
 * the blast effects they call carry no block write, no griefing explosion, no fire and no crater director. Their
 * blasts stay, as explosions that keep the blocks. The siege beacon a failed defence loses is the mission's own block,
 * not terrain, and is the one write allowed.
 */
public final class AngelsKeepTerrainR66Test
{
    private static final Path JAVA = Path.of("src/main/java/com/projectseele");
    private static final Pattern ANGEL = Pattern.compile("class\\s+(\\w+)\\s+extends\\s+[\\w.]+\\s+implements\\s+[^{]*\\bAngel\\b");
    private static final Pattern NAMED = Pattern.compile("(Angel|Sachiel|Ramiel|Shamshel|Zeruel|Gaghiel|Israfel)\\w*\\.java");
    /** What breaks, burns or replaces a block, or opens a crater, in the server's hands. */
    private static final String[] FORBIDDEN = {
            "ExplosionInteraction.MOB", "ExplosionInteraction.TNT", "ExplosionInteraction.BLOCK",
            "BlockInteraction.DESTROY", "destroyBlock(", "removeBlock(", "setBlock(", "setBlockAndUpdate(",
            "destroyBlockProgress(", "StrategicExplosionDirector", "Blocks.FIRE", "BaseFireBlock", "FireBlock",
            "PrimedTnt", "LargeFireball", "SmallFireball", "WitherSkull", "FallingBlockEntity", "RULE_MOBGRIEFING"};
    private static final Pattern EXPLODE = Pattern.compile("\\.explode\\(([^;]*);", Pattern.DOTALL);

    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static String read(Path file) throws Exception
    {
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** Line comments and block comments out, so a remark about what was removed is no hit. */
    private static String code(String source)
    {
        return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
    }

    public static void main(String[] args) throws Exception
    {
        List<Path> scanned = new ArrayList<>();
        int angels = 0;
        try (var files = Files.list(JAVA.resolve("entity")))
        {
            for (Path file : files.sorted().toList())
            {
                String source = read(file);
                boolean angel = ANGEL.matcher(source).find();
                if (angel) angels++;
                if (angel || NAMED.matcher(file.getFileName().toString()).matches()) scanned.add(file);
            }
        }
        check(angels >= 6, "every Angel class was found: " + angels);
        try (var files = Files.list(JAVA.resolve("world")))
        {
            for (Path file : files.sorted().toList())
            {
                String name = file.getFileName().toString();
                if (name.startsWith("SurfaceAngel") || name.startsWith("SachielPrologue")) scanned.add(file);
            }
        }
        scanned.add(JAVA.resolve("fx/CrossExplosionFX.java"));
        scanned.add(JAVA.resolve("fx/AtFieldFX.java"));
        for (String must : new String[] {"RamielEntity.java", "SachielEntity.java", "ShamshelEntity.java", "ZeruelEntity.java",
                "GaghielEntity.java", "IsrafelEntity.java", "SachielStrike.java", "SachielArmorBeamR52.java",
                "AngelCableCutsR66.java", "SurfaceAngelAssaultR52.java"})
            check(scanned.stream().anyMatch(p -> p.getFileName().toString().equals(must)), "scanned " + must);

        int blasts = 0;
        for (Path file : scanned)
        {
            String source = code(read(file));
            for (String forbidden : FORBIDDEN)
                check(!source.contains(forbidden), file.getFileName() + " breaks blocks: " + forbidden);
            Matcher explode = EXPLODE.matcher(source);
            while (explode.find())
            {
                blasts++;
                check(explode.group(1).contains("ExplosionInteraction.NONE"),
                        file.getFileName() + ": an Angel's explosion keeps the blocks (ExplosionInteraction.NONE): " + explode.group(1).trim());
            }
        }
        // The three blasts stay: they are the damage, the knockback and the large client explosion.
        check(blasts == 3, "Ramiel's beam blast, Sachiel's self-destruct and Zeruel's eye beam blast are still there: " + blasts);
        String ramiel = code(read(JAVA.resolve("entity/RamielEntity.java")));
        check(ramiel.contains("SeeleConfig.BEAM_EXPLOSION_RADIUS.get().floatValue(), Level.ExplosionInteraction.NONE)"), "Ramiel's beam blast");
        check(!ramiel.contains("carveLayer") && ramiel.contains("this.grindDust(serverLevel, floorY);"),
                "Ramiel's drill throws dust and carves nothing");
        check(code(read(JAVA.resolve("entity/SachielEntity.java"))).contains("16.0F, ExplosionInteraction.NONE)"), "Sachiel's self-destruct");
        check(code(read(JAVA.resolve("entity/ZeruelEntity.java"))).contains("EYE_BLAST, ExplosionInteraction.NONE)"), "Zeruel's eye beam blast");

        // The siege: its only block writes take the beacon the player set up away when the defence fails.
        String siege = code(read(JAVA.resolve("event/AngelSiegeDirector.java")));
        int fail = siege.indexOf("private static void fail(");
        check(fail >= 0, "found the siege's fail()");
        String rest = siege.substring(0, fail) + siege.substring(siege.indexOf("\n    }\n", fail));
        for (String forbidden : FORBIDDEN) check(!rest.contains(forbidden), "AngelSiegeDirector breaks blocks outside the beacon: " + forbidden);
        check(!siege.contains(".explode("), "the siege sets off nothing");

        System.out.println("AngelsKeepTerrainR66Test: " + checks + " checks passed (" + scanned.size() + " files).");
    }
}
