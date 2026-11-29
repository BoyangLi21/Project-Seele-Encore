package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

public final class SachielPrologueR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception
    {
        // Length: the owner asked for 60-90 seconds.
        check(DURATION >= 60 * 20 && DURATION <= 90 * 20, "Prologue length " + DURATION / 20 + " s");

        // Plays once, only for Sachiel on the surface route.
        check(shouldPlay("sachiel", true, false), "First Sachiel start plays the prologue");
        check(!shouldPlay("sachiel", true, true), "A restart or continue does not repeat it");
        check(!shouldPlay("shamshel", true, false) && !shouldPlay("ramiel", true, false), "Other chapters have no UN prologue");
        check(!shouldPlay("sachiel", false, false), "The legacy layout has no surface route to stage it on");

        // Ending or skipping hands the chapter's alert back; past "pattern blue" its first two lines are not repeated.
        check(alertLineAfter(0) == 0 && alertLineAfter(PATTERN_BLUE - 1) == 0, "Skipped early: the alert starts from its first line");
        check(alertLineAfter(PATTERN_BLUE) == 2 && alertLineAfter(DURATION) == 2, "Seen to the end: the alert resumes at the battle stations line");

        // Lines: in order, readable, inside the prologue, translated, and one says "pattern blue" at PATTERN_BLUE.
        Path lang = Path.of("src/main/resources/assets/projectseele/lang");
        JsonObject en = JsonParser.parseString(Files.readString(lang.resolve("en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(lang.resolve("zh_cn.json"))).getAsJsonObject();
        int previous = -1000;
        boolean blue = false;
        for (var line : LINES)
        {
            check(line.tick() - previous >= 60, "Lines too close at " + line.tick());
            check(line.tick() < DURATION - 40, "Line after the end at " + line.tick());
            for (String key : new String[]{line.speaker(), line.channel(), line.key()})
                check(en.has(key) && zh.has(key), "Untranslated " + key);
            blue |= line.tick() == PATTERN_BLUE;
            previous = line.tick();
        }
        check(blue, "The pattern blue line is where the alert hand-back assumes it");
        check(lineAt(-1) == null && lineAt(DURATION) == LINES.get(LINES.size() - 1), "Subtitle lookup");
        for (String key : new String[]{"hud.projectseele.prologue.title", "hud.projectseele.prologue.skip", "hud.projectseele.prologue.subtitle",
                "ops.projectseele.prologue.skipped", "ops.projectseele.prologue.not_running", "ops.projectseele.prologue.reset"})
            check(en.has(key) && zh.has(key), "Untranslated " + key);

        // The actor walks to the real spawn, standing still through the blast.
        Vec3 end = new Vec3(10.5, 81, -.5), dir = new Vec3(0, 0, 1);
        check(pathPoint(end, dir, 0).distanceTo(end.subtract(dir.scale(PATH))) < 1e-6, "The walk starts PATH blocks up the route");
        check(pathPoint(end, dir, DURATION).distanceTo(end) < 1e-6, "The walk ends on the real Sachiel's spawn");
        check(walked(HALT) == walked(RESUME), "The actor stands through the N2 blast");
        check(walked(N2_BLAST) == walked(HALT), "Standing at the blast");

        // Gunships: fire only while on station, the downed one never fires after the beam, all gone before the blast.
        Vec3 actor = end.subtract(dir.scale(200));
        for (int i = 0; i < CRAFTS; i++)
            for (int t = 0; t < DURATION; t++)
            {
                if (fires(i, t))
                {
                    check(t >= CRAFT_ON_STATION && t < CRAFT_DEPART, "Gunship " + i + " fires off station at " + t);
                    check(i != DOWNED || t < BEAM, "The downed gunship fires after the beam at " + t);
                    check(craftPosition(i, t, actor, dir, 81) != null, "Gunship " + i + " fires while absent at " + t);
                }
                if (t >= N2_BLAST) check(craftPosition(i, t, actor, dir, 81) == null, "Gunship " + i + " still there at the blast");
            }
        check(craftPosition(DOWNED, CRASH - 1, actor, dir, 81).y < craftStation(DOWNED, BEAM, actor, dir).y - 20, "The downed gunship falls");
        Vec3 impact = fieldImpact(actor, craftStation(0, 300, actor, dir));
        check(Math.abs(impact.distanceTo(actor.add(0, 32, 0)) - 28) < 1e-6, "Missiles stop on the field, not the body");

        // Camera: always defined, never inside the Angel (18 blocks wide, about 60 tall), and the blast shot holds still.
        for (int t = 0; t < DURATION; t += 5)
        {
            Vec3 now = pathPoint(end, dir, t);
            var shot = shot(t, now, pathPoint(end, dir, N2_BLAST), dir);
            check(shot.position().subtract(now).horizontalDistanceSqr() > 40 * 40, "Camera inside the Angel at " + t);
        }
        var blastA = shot(N2_BLAST + 10, pathPoint(end, dir, N2_BLAST + 10), pathPoint(end, dir, N2_BLAST), dir);
        var blastB = shot(N2_BLAST + 150, pathPoint(end, dir, N2_BLAST + 150), pathPoint(end, dir, N2_BLAST), dir);
        check(blastA.position().distanceTo(blastB.position()) < 1e-6, "The blast shot holds still");
        check(letterbox(0) == 0 && letterbox(DURATION / 2) == 1 && letterbox(DURATION) == 0, "Letterbox fades in and out");
        System.out.println("Sachiel UN prologue: " + LINES.size() + " lines over " + DURATION / 20 + " s, plays once, hands the alert back");
    }
}
