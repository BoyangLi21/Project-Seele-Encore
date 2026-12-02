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
 *                "setup": ["/gamerule doDaylightCycle false"], "events": [{"t": 2.5, "cmd": "/..."}],
 *                "anchor": [x, y, z],                              // where the player waits, default the camera's start
 *                "camera": { "mode": "path" | "follow" | "orbit", ... } } ] }
 * </pre>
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
        final double seconds, settle, settleMax, preroll;
        final Long time;
        final List<String> setup = new ArrayList<>();
        final List<Event> events = new ArrayList<>();
        final CinemaCamera camera;
        final net.minecraft.world.phys.Vec3 anchor;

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
            if (o.has("setup")) for (JsonElement e : o.getAsJsonArray("setup")) setup.add(e.getAsString());
            if (o.has("events"))
                for (JsonElement e : o.getAsJsonArray("events"))
                {
                    JsonObject event = e.getAsJsonObject();
                    events.add(new Event(event.get("t").getAsDouble(), event.get("cmd").getAsString()));
                }
            camera = CinemaCamera.parse(o.getAsJsonObject("camera"));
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
