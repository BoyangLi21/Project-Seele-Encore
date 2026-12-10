package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static com.projectseele.world.SachielPrologueTimelineR66.*;

public final class SachielPrologueR66Test
{
    private static void check(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
    }

    private static double flat(Vec3 a, Vec3 b)
    {
        return Math.sqrt(a.subtract(b).horizontalDistanceSqr());
    }

    public static void main(String[] args) throws Exception
    {
        // Length: the owner asked for 60-90 seconds.
        check(DURATION >= 60 * 20 && DURATION <= 90 * 20, "Prologue length " + DURATION / 20 + " s");

        check(shouldPlay("sachiel", true), "Every Sachiel start plays the prologue (owner 2026-12-02)");
        check(!shouldPlay("shamshel", true) && !shouldPlay("ramiel", true), "Other chapters have no UN prologue");
        check(!shouldPlay("sachiel", false), "The legacy layout has no surface route to stage it on");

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
        check(en.get("radio.projectseele.prologue.0").getAsString().contains("Odawara") && zh.get("radio.projectseele.prologue.0").getAsString().contains("小田原"),
                "The first line says it comes from Odawara (owner 2026-12-02)");
        check(lineAt(-1) == null && lineAt(DURATION) == LINES.get(LINES.size() - 1), "Subtitle lookup");
        for (String key : new String[]{"hud.projectseele.prologue.title", "hud.projectseele.prologue.skip", "hud.projectseele.prologue.subtitle",
                "hud.projectseele.prologue.signal", "ops.projectseele.prologue.skipped", "ops.projectseele.prologue.not_running", "ops.projectseele.prologue.reset"})
            check(en.has(key) && zh.has(key), "Untranslated " + key);

        // Sounds: original, registered, subtitled; the meshes are there.
        JsonObject sounds = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/projectseele/sounds.json"))).getAsJsonObject();
        String registry = Files.readString(Path.of("src/main/java/com/projectseele/registry/ModSounds.java"));
        String assets = Files.readString(Path.of("docs/ASSETS.md"));
        for (String name : new String[]{"prologue_impact_1", "prologue_impact_2", "prologue_impact_3", "prologue_craft_explosion", "prologue_crash",
                "prologue_n2_blast", "prologue_missile_launch", "prologue_gun_burst", "prologue_jet_pass", "prologue_light_lance",
                "prologue_step", "prologue_n2_rumble"})
        {
            check(Files.isRegularFile(Path.of("src/main/resources/assets/projectseele/sounds/" + name + ".ogg")), "Missing sound " + name);
            check(sounds.has(name) && registry.contains("register(\"" + name + "\")"), "Unregistered sound " + name);
            String subtitle = sounds.getAsJsonObject(name).get("subtitle").getAsString();
            check(en.has(subtitle) && zh.has(subtitle), "Untranslated " + subtitle);
            check(assets.contains(name), "Sound not recorded in docs/ASSETS.md: " + name);
        }
        check(assets.contains("tools/build_prologue_audio_r66.py") && assets.contains("tools/build_prologue_un_r66.py"), "Generators recorded in docs/ASSETS.md");
        JsonObject mesh = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/projectseele/mesh/prologue_un_r66.json"))).getAsJsonObject();
        for (String part : new String[]{"gunship", "gunship_rotor", "fighter", "launcher_base", "launcher_pod", "gun_base", "gun_head", "n2_mine"})
            check(mesh.getAsJsonObject("parts").has(part), "Missing mesh part " + part);

        // Route: in the formal world the actor comes up the airfield valley from the Odawara side (east), and after the
        // cut walks the east boulevard inside the ring line toward the towers. Owner 2026-12-02: it walked through
        // bridges and buildings; both legs were checked block by block on a copy of the formal world (nothing solid in
        // the walking body's envelope), and the old leg B to the real spawn was not clear, so leg B stops short of it.
        Route route = Route.forSpawn(VALLEY_SPAWN, new Vec3(0, 0, 1));
        check(route.jumps(), "The valley route jumps the ravine and the ring viaduct at the cut");
        check(route.leg(0).get(0).x > route.leg(0).get(route.leg(0).size() - 1).x + 250, "Leg A runs west, from the Odawara side");
        for (var p : route.leg(0)) check(p.y == 73 && p.x >= 350 && p.x <= 700 && p.z > -185 && p.z < -20, "Leg A stays on the airfield: " + p);
        for (var p : route.leg(1)) check(p.y == 81 && p.x >= 140 && p.x <= 212 && p.z == 4, "Leg B stays on the measured lane of the east boulevard: " + p);
        check(actor(route, 0).distanceTo(route.leg(0).get(0)) < 1e-9, "The walk starts on leg A");
        check(actor(route, DURATION).distanceTo(route.end()) < 1e-6 && flat(route.end(), VALLEY_SPAWN) < 140, "The walk ends on the boulevard, short of the real spawn");
        check(forward(route, DURATION).x < -.99, "It walks west into the city");
        check(walked(route, RESUME) == walked(route, N2_BLAST) && walked(route, N2_BLAST + 100) == walked(route, N2_BLAST), "It stands in the blast");
        // Owner 2026-12-02: it walked too slowly (300 blocks in about 66 s); a little faster, still a giant's pace. It
        // slows to a halt as the mine falls and gets going again over RAMP ticks, so the walk eases into the guard.
        double previousStep = Double.NaN;
        for (int t = 0; t < DURATION; t++)
        {
            if (t + 1 == CUT) { previousStep = Double.NaN; continue; }
            double step = actor(route, t + 1).subtract(actor(route, t)).horizontalDistance();
            boolean halted = t >= N2_BLAST && t < RESUME;
            boolean slowing = t >= N2_BLAST - RAMP && t < N2_BLAST, starting = t >= RESUME && t < RESUME + RAMP;
            if (halted) check(step < 1e-9, "It stands at " + t);
            else if (slowing) check(step < previousStep + 1e-9 && step < .42, "It slows evenly at " + t + ": " + step);
            else if (starting) check((Double.isNaN(previousStep) || step > previousStep - 1e-9) && step < .42, "It gets going evenly at " + t + ": " + step);
            else check(step > .32 && step < .38, "Walking pace " + step + " at " + t);
            // The walk cycle reads its speed from pace(): it must be what the actor actually covers.
            check(Math.abs(pace(route, t + .5) - step) < .012, "pace() is the actor's speed at " + t + ": " + pace(route, t + .5) + " / " + step);
            previousStep = step;
        }
        check(Math.abs(speed(route, 0) - speed(route, 1)) < .02, "Both legs at one pace: " + speed(route, 0) + " / " + speed(route, 1));
        check(strideDistance(route, CUT) > strideDistance(route, CUT - 1) + 50, "The walk cycle's distance jumps on at the cut, never back");
        Route straight = Route.forSpawn(new Vec3(100.5, 70, 200.5), new Vec3(1, 0, 0));
        check(!straight.jumps() && actor(straight, DURATION).distanceTo(new Vec3(100.5, 70, 200.5)) < 1e-6, "Elsewhere: one straight approach to the spawn");
        check(Math.abs(speed(straight, 0) - speed(straight, 1)) < .02, "Elsewhere too, both legs at one pace");
        check(actor(straight, CUT - 1e-6).distanceTo(actor(straight, CUT)) < 1, "The straight approach does not jump at the cut");
        Route echo = Route.decode(route.encode());
        check(echo.end().distanceTo(route.end()) < 1e-9 && Math.abs(echo.length(0) - route.length(0)) < 1e-9, "The route survives the packet");

        // The blast (owner 2026-12-02: longer, and the smoke must hide the Angel for a while before it is seen again
        // regenerating). The smoke is solid round it the whole time it is not drawn, it is seen dark first, and it is
        // lit again before it walks out of the last of the smoke.
        check(shroud(N2_BLAST - 1) == 0 && shroud(HIDE_FROM) > .99, "The smoke closes over it");
        for (int t = HIDE_FROM; t < HIDE_UNTIL; t++) check(actorHidden(t) && shroud(t) > .99, "Hidden only inside solid smoke at " + t);
        check(!actorHidden(HIDE_FROM - 1) && !actorHidden(HIDE_UNTIL) && silhouette(HIDE_UNTIL) == 1, "Seen again as a dark shape");
        check(HIDE_UNTIL - N2_BLAST >= 240, "Unseen for at least twelve seconds: " + (HIDE_UNTIL - N2_BLAST));
        for (int t = HIDE_UNTIL; t < RESUME + 80; t++) check(shroud(t + 1) <= shroud(t) + 1e-9, "The smoke only thins at " + t);
        check(shroud(RESUME + 80) == 0 && silhouette(SILHOUETTE_UNTIL) == 0 && SILHOUETTE_UNTIL < CUT, "Clear and lit before the cut");
        check(shroud(HIDE_UNTIL + 40) > .8 && shroud(CUTS[10]) < .5 && HIDE_UNTIL + 180 <= RESUME && silhouette(CUTS[10]) > .8,
                "Still dark when the smoke is a veil, by the low shot: " + shroud(CUTS[10]));
        check(REGEN_FROM <= HIDE_UNTIL && REGEN_UNTIL >= RESUME, "It regenerates while it is seen again");

        // Owner 2026-12-02: the legs stuttered and the walk had no sound. The client walks the actor and its cycle from
        // one smoothed clock, the server no longer plays the gameplay foley for it, and the client plays the steps.
        String client = Files.readString(Path.of("src/main/java/com/projectseele/client/SachielPrologueClientR66.java"));
        check(client.contains("SachielTacticsR34.walkSource") && client.contains("PROLOGUE_STEP"), "The client drives the walk cycle and plays the steps");
        check(Files.readString(Path.of("src/main/java/com/projectseele/entity/SachielGameplayMotionR32.java")).contains("SachielTacticsR34.motion(e,partial)"),
                "The locomotion reads the motion through the walk source");
        check(Files.readString(Path.of("src/main/java/com/projectseele/world/SachielPrologueR66.java")).contains("recordMotion(actor, delta, false)"),
                "No gameplay foley from the prologue actor (the client plays its steps)");

        // NPC units wait for the prologue and the battle-stations line, in the Sachiel chapter only.
        check(holdsAutomaticSortie("sachiel", "alert", 0, true) && holdsAutomaticSortie("sachiel", "alert", 2, false), "Units wait through the prologue and the first alert lines");
        check(!holdsAutomaticSortie("sachiel", "alert", 3, false) && !holdsAutomaticSortie("sachiel", "approach", 0, false), "Units go once battle stations is called");
        check(holdsAutomaticSortie("sachiel", "approach", 5, true), "A running prologue always holds them");
        check(!holdsAutomaticSortie("shamshel", "alert", 0, false), "Other chapters are not held");

        // Footing: a deck narrower than a stride is stepped over, a slope is followed, unknown ground is skipped.
        java.util.function.DoubleUnaryOperator deck = d -> d >= 100 && d < 116 ? 94 : 81;
        for (double d = 80; d <= 140; d += 1) check(footing(deck, d) == 81, "Rides up onto a 16-block deck at " + d);
        java.util.function.DoubleUnaryOperator slope = d -> 120 - d * .3;
        check(Math.abs(footing(slope, 50) - slope.applyAsDouble(50)) < 1e-9, "Follows a slope");
        check(footing(d -> d < 0 ? Double.NaN : 81, 0) == 81 && Double.isNaN(footing(d -> Double.NaN, 0)), "Unknown ground");

        // Aircraft never clip into each other or into the Angel (owner 2026-12-02: they did).
        for (int t = 0; t < DURATION; t++)
        {
            Vec3 a = actor(route, t);
            List<Vec3> craft = new ArrayList<>();
            List<Double> size = new ArrayList<>();
            for (int i = 0; i < FIGHTERS; i++) { Vec3 f = fighter(route, i, t); if (f != null) { craft.add(f); size.add(9.0); } }
            for (int i = 0; i < GUNSHIPS; i++) { Vec3 g = gunship(route, i, t); if (g != null) { craft.add(g); size.add(14.0); } }
            for (int i = 0; i < craft.size(); i++)
            {
                Vec3 c = craft.get(i);
                check(flat(c, a) > 30 || c.y - a.y > 75, "An aircraft flies into the Angel at " + t + ": " + c);
                for (int j = i + 1; j < craft.size(); j++)
                    check(c.distanceTo(craft.get(j)) > size.get(i) + size.get(j) + 6, "Aircraft too close at " + t + ": " + c + " / " + craft.get(j));
            }
        }
        check(gunship(route, GUNSHIP_DOWNED, GUNSHIP_HIT - 1) != null && gunship(route, GUNSHIP_DOWNED, GUNSHIP_HIT) == null, "The gunship flies until the lance");
        check(fighter(route, FIGHTER_DOWNED, fighterHitTick() - 1) != null && fighter(route, FIGHTER_DOWNED, fighterHitTick()) == null, "The fighter flies until the lance");
        for (int i = 0; i < GUNSHIPS; i++) check(gunship(route, i, N2_BLAST - N2_FALL) == null, "Gunship " + i + " still there when the mine falls");
        for (var w : new Wreck[]{fighterWreck(route), gunshipWreck(route)})
        {
            int fall = wreckFall(w, (x, z, f) -> 73);
            check(fall > 15 && fall < 140 && w.hitTick() + fall < N2_BLAST, "A wreck falls for " + fall + " ticks and lands before the mine");
        }

        // Shots: every one stops on the field (never the body), fired only by something there, and they are many.
        int missiles = 0, tracers = 0;
        for (var shot : shots(route))
        {
            Vec3 at = actor(route, shot.launch() + shot.flight());
            Vec3 to = shotTarget(route, shot, Ground.ROUTE);
            check(Math.abs(to.distanceTo(at.add(0, FIELD_HEIGHT, 0)) - FIELD_RADIUS) < 1e-6, "A shot does not stop on the field: " + shot);
            switch (shot.source())
            {
                case SITE -> check(siteStanding(shot.index(), shot.launch()) && siteShown(shot.index(), shot.launch()), "A fallen site fires: " + shot);
                case FIGHTER -> check(fighter(route, shot.index(), shot.launch()) != null, "An absent fighter fires: " + shot);
                case GUNSHIP -> check(gunship(route, shot.index(), shot.launch()) != null, "An absent gunship fires: " + shot);
            }
            check(shot.launch() + shot.flight() < DURATION, "A shot lands after the end");
            if (shot.tracer()) tracers++; else missiles++;
        }
        check(missiles >= 70 && tracers >= 150, "Many defences fire on it (owner 2026-12-02): " + missiles + " missiles, " + tracers + " tracers");
        for (var lance : LANCES)
        {
            switch (lance.target())
            {
                case SITE -> check(siteStanding(lance.index(), lance.tick() - 1) && !siteStanding(lance.index(), lance.tick()), "The lance's battery");
                case FIGHTER -> check(lance.tick() == fighterHitTick(), "The lance's fighter");
                case GUNSHIP -> check(lance.tick() == GUNSHIP_HIT, "The lance's gunship");
            }
        }
        check(n2Mine(route, N2_BLAST - 1).distanceTo(actor(route, N2_BLAST)) < 40 && n2Mine(route, N2_BLAST - N2_FALL).y - actor(route, N2_BLAST).y > 300
                && n2Mine(route, N2_BLAST) == null, "The mine falls from high onto the Angel"); 

        // Camera: never inside the Angel, close enough that it renders at a 16-chunk render distance, inside the stage
        // window of its shot (at a 16-chunk view distance the window sends 18 chunks round its centre: the actor with
        // its surroundings and the camera stay inside); the blast shot holds still.
        Vec3 blast = actor(route, N2_BLAST);
        Vec3[] centres = new Vec3[CUTS.length];
        for (int i = 0; i < CUTS.length; i++) centres[i] = stageCentre(route, i);
        for (int t = 0; t < DURATION; t += 2)
        {
            Vec3 now = actor(route, t);
            var shot = camera(route, t, now, blast, Ground.ROUTE);
            double reach = flat(shot.position(), now);
            check(reach > 30 || shot.position().y - now.y > 70, "Camera inside the Angel at " + t);
            check(reach < 16 * 16 + 20, "Camera " + Math.round(reach) + " blocks out at " + t);
            Vec3 centre = centres[shotIndex(t)];
            check(flat(now, centre) < 18 * 16 - 32, "The actor leaves its shot's stage window at " + t);
            check(flat(shot.position(), centre) < 18 * 16, "The camera leaves its shot's stage window at " + t);
        }
        Vec3 end = actor(route, DURATION - 1);
        var last = camera(route, DURATION - 1, end, blast, Ground.ROUTE);
        check(last.target().subtract(end).dot(forward(route, DURATION)) > 100 && last.position().subtract(end).dot(forward(route, DURATION)) < 0,
                "The last shot looks over its shoulder into the city");
        var blastA = camera(route, N2_BLAST + 10, actor(route, N2_BLAST + 10), blast, Ground.ROUTE);
        var blastB = camera(route, N2_BLAST + 130, actor(route, N2_BLAST + 130), blast, Ground.ROUTE);
        check(blastA.position().distanceTo(blastB.position()) < 1e-6, "The blast shot holds still");
        check(flat(blastA.position(), blast) > 200, "The blast is seen from far enough for the whole cloud");
        check(letterbox(0) == 0 && letterbox(DURATION / 2) == 1 && letterbox(DURATION) == 0, "Letterbox fades in and out");
        check(signalLoss(CUT) == 1 && signalLoss(CUT - CUT_IN - 1) == 0 && signalLoss(CUT + CUT_OUT + 1) == 0, "Static covers the cut");
        check(n2Flash(N2_BLAST) == 1 && n2Flash(N2_BLAST - 1) == 0 && n2Flash(N2_BLAST + 40) > .05 && n2Flash(N2_BLAST + N2_FLASH + 1) == 0, "The mine's flash, and its glare lasting");

        // Owner 2026-12-01: the command room's broadcast follows the Angel through the prologue. The stage sends a viewer's
        // client the chunks and the actor by hand, so the broadcast takes a stage viewer as a client that can draw the shot.
        // 2026-12-02 smoke runs: a client chunk has no MOTION_BLOCKING_NO_LEAVES height map (it read as y -1344 and put the
        // camera under the world), the stage's "never refreshed" sentinel overflowed (no tickets, no chunks), and the
        // actor's id was looked up before its section was visible (-1 on every client).
        check(!Files.readString(Path.of("src/main/java/com/projectseele/client/SachielPrologueClientR66.java")).contains("MOTION_BLOCKING_NO_LEAVES"),
                "The client reads a height map clients actually receive");
        check(Files.readString(Path.of("src/main/java/com/projectseele/world/PrologueStageR66.java")).contains("ticketsRefreshed == Long.MIN_VALUE"),
                "The stage puts its chunk tickets down on the first tick");
        check(Files.readString(Path.of("src/main/java/com/projectseele/world/SachielPrologueR66.java")).contains("run.actorId = actor.getId()"),
                "The actor's network id is kept from its creation");
        String director = Files.readString(Path.of("src/main/java/com/projectseele/world/BattleMapDirectorR66.java"));
        check(director.contains("stage.holds(player, angelChunk) && stage.holds(player, cameraChunk)"), "A stage viewer can draw the broadcast");
        check(director.contains("holders.add(stage.cameraReach())"), "The broadcast camera stands over the stage's loaded ground");
        // 2026-12-04: started from the command room, the prologue's only viewer was asked to draw the broadcast for himself.
        check(director.contains("|| !prologue.watches(player))) viewers.add(player)"), "A prologue viewer is not the command room's audience");
        System.out.println("Sachiel UN prologue: " + LINES.size() + " lines over " + DURATION / 20 + " s, " + missiles + " missiles and "
                + tracers + " tracers, route " + Math.round(route.length(0)) + "+" + Math.round(route.length(1)) + " blocks");
    }
}
