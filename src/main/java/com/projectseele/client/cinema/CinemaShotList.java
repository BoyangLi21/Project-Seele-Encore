package com.projectseele.client.cinema;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The shot list named by -Dprojectseele.cinema. Comments are allowed (the file is read leniently).
 *
 * <pre>
 * { "world": "PROMO", "width": 1920, "height": 1080, "fps": 60,
 *   "out": "D:/eva-promo/footage", "ffmpeg": "D:/eva-promo/bin/ffmpeg.exe",
 *   "codec": "h264_nvenc", "preset": "p7", "cq": 15, "gop": 60,   // or "encoder": [ffmpeg output arguments]
 *   "renderDistance": 24, "bootSettle": 10, "quit": true,
 *   "shots": [ { "id": "city_flyover", "seconds": 10, "dimension": "minecraft:overworld",
 *                "time": 1000, "weather": "clear", "settle": 8, "settleMax": 90,
 *                "preroll": 0.5,     // seconds drawn on the locked clock before the first filmed frame, not filmed
 *                                    // (temporal shader effects and follow lag are steady by frame 0); default 0.5
 *                "lead": 95, "leadStep": 0.25,  // game seconds run on the locked clock before the pre-roll, leadStep per
 *                                    // drawn frame (a fast-forward, camera held at its start); events may have t down to
 *                                    // -(lead + preroll), so a long operation can start well before the filmed part
 *                "setup": ["/gamerule doDaylightCycle false"], "events": [{"t": 2.5, "cmd": "/..."}],
 *                "anchor": [x, y, z],                              // where the player waits, default the camera's start
 *                "camera": { "mode": "path" | "follow" | "orbit" | "sequence", ... },
 *                "pilot": { "unit": "unit01", "at": [x, y, z], ... },   // the player boards a unit first (CinemaPilot)
 *                "view": "camera" | "cockpit" | "game",  // cockpit: the pilot's own view, the default without a camera;
 *                                    // game: whatever the game's camera shows once filming starts (a mission's directed
 *                                    // camera such as the Sachiel prologue's), the shot camera only through the settle
 *                "hud": true, "chat": false,       // the game's HUD in the film (default: on in the cockpit view)
 *                "overlays": ["projectseele:sachiel_prologue_r66"],  // only these HUD overlays drawn (implies hud)
 *                "screens": true,                  // a screen opened while filming stays open (a phone call's)
 *                "input": [ { "t": 1, "hold": "forward", "for": 3 }, ... ] } ] }   // the pilot's keys (CinemaInputs)
 * </pre>
 * A shot that sets "time" holds the day still through its settle, so the sky (and the shader's exposure) is the
 * shot's own by its first frame; the day runs on once the clock locks.
 *
 * -Dprojectseele.cinema.only=id,id records only those shots.
 */
final class CinemaShotList
{
    final String world;
    final int width, height, fps;
    final Path out, ffmpeg;
    final String codec, preset;
    final int cq, gop;
    final List<String> encoder;
    final int renderDistance;
    final double bootSettle;
    final boolean quit;
    final List<Shot> shots = new ArrayList<>();

    static final class Shot
    {
        final String id, dimension, weather;
        final double seconds, settle, settleMax, preroll, lead, leadStep;
        final Long time;
        final List<String> setup = new ArrayList<>();
        final List<Event> events = new ArrayList<>();
        final CinemaCamera camera;
        final net.minecraft.world.phys.Vec3 anchor;
        final CinemaPilot pilot;
        final CinemaInputs inputs;
        /** cockpit: the pilot's own view instead of the shot camera; game: the game's camera; hud: the game's HUD drawn; chat: its chat lines too. */
        final boolean cockpit, game, hud, chat, screens;
        /** When set, the only HUD overlays drawn (ids such as minecraft:hotbar or projectseele:sachiel_prologue_r66). */
        final Set<String> overlays;

        Shot(JsonObject o, String defaultDimension, double defaultSettle, double defaultPreroll)
        {
            id = o.get("id").getAsString().replaceAll("[^A-Za-z0-9_.-]", "_");
            seconds = o.get("seconds").getAsDouble();
            if (seconds <= 0) throw new IllegalArgumentException("Shot " + id + " needs seconds > 0");
            dimension = o.has("dimension") ? o.get("dimension").getAsString() : defaultDimension;
            weather = o.has("weather") ? o.get("weather").getAsString() : null;
            time = o.has("time") ? o.get("time").getAsLong() : null;
            settle = CinemaCamera.num(o, "settle", defaultSettle);
            settleMax = CinemaCamera.num(o, "settleMax", settle + 90);
            preroll = Math.max(0, CinemaCamera.num(o, "preroll", defaultPreroll));
            lead = Math.max(0, CinemaCamera.num(o, "lead", 0));
            // More than 2 s per frame and the server would skip ticks ("Can't keep up").
            leadStep = Math.min(1, Math.max(1.0 / 20, CinemaCamera.num(o, "leadStep", .25)));
            if (o.has("setup")) for (JsonElement e : o.getAsJsonArray("setup")) setup.add(e.getAsString());
            if (o.has("events"))
                for (JsonElement e : o.getAsJsonArray("events"))
                {
                    JsonObject event = e.getAsJsonObject();
                    double t = event.get("t").getAsDouble();
                    if (t < -(lead + preroll))
                        throw new IllegalArgumentException("Shot " + id + ": event at " + t + " s is before its lead (" + lead + " s)");
                    events.add(new Event(t, event.get("cmd").getAsString()));
                }
            pilot = o.has("pilot") ? new CinemaPilot(o.getAsJsonObject("pilot")) : null;
            inputs = o.has("input") ? new CinemaInputs(o.getAsJsonArray("input")) : null;
            String view = o.has("view") ? o.get("view").getAsString().toLowerCase(Locale.ROOT) : (o.has("camera") ? "camera" : "cockpit");
            if (!Set.of("camera", "cockpit", "game").contains(view)) throw new IllegalArgumentException("Shot " + id + ": view is camera, cockpit or game");
            cockpit = view.equals("cockpit");
            game = view.equals("game");
            if (cockpit && pilot == null) throw new IllegalArgumentException("Shot " + id + ": the cockpit view needs a pilot");
            if (o.has("overlays"))
            {
                Set<String> ids = new java.util.HashSet<>();
                for (JsonElement e : o.getAsJsonArray("overlays")) ids.add(e.getAsString().toLowerCase(Locale.ROOT));
                overlays = Set.copyOf(ids);
            }
            else overlays = null;
            hud = o.has("hud") ? o.get("hud").getAsBoolean() : cockpit || overlays != null;
            chat = o.has("chat") && o.get("chat").getAsBoolean();
            screens = o.has("screens") && o.get("screens").getAsBoolean();
            if (o.has("camera")) camera = CinemaCamera.parse(o.getAsJsonObject("camera"));
            else if (pilot == null) throw new IllegalArgumentException("Shot " + id + " needs a camera (it stands in through the settle)");
            else
            {
                // Only a cockpit shot may leave the camera out: a fixed one above the unit stands in (settle and logs).
                JsonObject still = JsonParser.parseString(String.format(Locale.ROOT,
                        "{\"mode\":\"path\",\"keys\":[{\"t\":0,\"pos\":[%f,%f,%f],\"yaw\":%f,\"pitch\":20},{\"t\":1,\"pos\":[%f,%f,%f],\"yaw\":%f,\"pitch\":20}]}",
                        pilot.at.x, pilot.at.y + 40, pilot.at.z, pilot.yaw, pilot.at.x, pilot.at.y + 40, pilot.at.z, pilot.yaw)).getAsJsonObject();
                camera = CinemaCamera.parse(still);
            }
            anchor = CinemaCamera.vec(o, "anchor", camera.anchor());
        }

        int frames(int fps)
        {
            return (int) Math.max(1, Math.round(seconds * fps));
        }
    }

    record Event(double t, String command) {}

    private CinemaShotList(JsonObject o)
    {
        world = o.has("world") ? o.get("world").getAsString() : "";
        width = (int) CinemaCamera.num(o, "width", 1920);
        height = (int) CinemaCamera.num(o, "height", 1080);
        fps = (int) CinemaCamera.num(o, "fps", 60);
        if (fps <= 0 || width <= 0 || height <= 0 || (width & 1) != 0 || (height & 1) != 0)
            throw new IllegalArgumentException("fps > 0 and an even width and height are needed");
        out = Path.of(o.has("out") ? o.get("out").getAsString() : "D:/eva-promo/footage");
        ffmpeg = Path.of(o.has("ffmpeg") ? o.get("ffmpeg").getAsString() : "D:/eva-promo/bin/ffmpeg.exe");
        codec = o.has("codec") ? o.get("codec").getAsString() : "h264_nvenc";
        preset = o.has("preset") ? o.get("preset").getAsString() : "p7";
        cq = (int) CinemaCamera.num(o, "cq", 15);
        gop = (int) CinemaCamera.num(o, "gop", fps);
        List<String> args = new ArrayList<>();
        if (o.has("encoder")) for (JsonElement e : o.getAsJsonArray("encoder")) args.add(e.getAsString());
        encoder = args;
        renderDistance = (int) CinemaCamera.num(o, "renderDistance", 0);
        bootSettle = CinemaCamera.num(o, "bootSettle", 10);
        quit = !o.has("quit") || o.get("quit").getAsBoolean();
        String dimension = o.has("dimension") ? o.get("dimension").getAsString() : "minecraft:overworld";
        double settle = CinemaCamera.num(o, "settle", 8);
        double preroll = CinemaCamera.num(o, "preroll", .5);
        Set<String> only = Arrays.stream(System.getProperty("projectseele.cinema.only", "").split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        JsonArray list = o.getAsJsonArray("shots");
        if (list == null || list.isEmpty()) throw new IllegalArgumentException("The shot list has no shots");
        for (JsonElement e : list)
        {
            Shot shot = new Shot(e.getAsJsonObject(), dimension, settle, preroll);
            if (only.isEmpty() || only.contains(shot.id)) shots.add(shot);
        }
        if (shots.isEmpty()) throw new IllegalArgumentException("No shot left after projectseele.cinema.only=" + only);
    }

    static CinemaShotList load(Path file) throws IOException
    {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
        {
            JsonReader json = new JsonReader(reader);
            json.setLenient(true);
            return new CinemaShotList(JsonParser.parseReader(json).getAsJsonObject());
        }
    }

    /** ffmpeg's output arguments: the list's own, or a high-quality constant-quality encode. */
    List<String> encoderArgs()
    {
        if (!encoder.isEmpty()) return encoder;
        String c = codec.toLowerCase(Locale.ROOT);
        if (c.contains("nvenc"))
            return List.of("-c:v", codec, "-preset", preset, "-tune", "hq", "-rc", "vbr", "-cq", Integer.toString(cq), "-b:v", "0",
                    "-spatial-aq", "1", "-temporal-aq", "1", "-bf", "2", "-g", Integer.toString(gop),
                    "-profile:v", c.startsWith("hevc") ? "main" : "high");
        return List.of("-c:v", codec, "-preset", preset, "-crf", Integer.toString(cq), "-g", Integer.toString(gop));
    }
}
