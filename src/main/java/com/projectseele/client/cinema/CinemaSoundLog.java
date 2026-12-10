package com.projectseele.client.cinema;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.world.phys.Vec3;

/**
 * Every sound the client starts during a shot, by frame: the event, the ogg it resolved to, where it was, how loud and
 * how high, and the frame it stopped. Sounds that move (tickable ones) are sampled every few frames. The capture plays
 * them at an inaudible master volume so the engine still starts and ends them; the film itself carries no audio.
 */
final class CinemaSoundLog
{
    private static final int TRACK_EVERY = 3;

    private static final class Entry
    {
        final SoundInstance sound;
        final int start;
        int end = -1;
        String event, file, source, attenuation;
        double x, y, z, distance;
        float volume, pitch;
        boolean relative, looping, tickable, streamed;
        final List<double[]> track = new ArrayList<>();

        Entry(SoundInstance sound, int start)
        {
            this.sound = sound;
            this.start = start;
        }
    }

    private final List<SoundInstance> heard = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private final Map<SoundInstance, Entry> playing = new IdentityHashMap<>();
    private int pendingFrame;

    /** From PlaySoundEvent: before the engine resolves it, so it is read at the end of the frame. */
    synchronized void heard(SoundInstance sound, int frame)
    {
        if (sound == null) return;
        heard.add(sound);
        pendingFrame = frame;
    }

    /** Main thread, after the frame is drawn. */
    synchronized void endFrame(Minecraft mc, int frame, Vec3 listener)
    {
        for (SoundInstance s : heard)
        {
            Entry e = new Entry(s, frame);
            e.event = s.getLocation().toString();
            Sound resolved = s.getSound();
            e.file = resolved == null ? null : resolved.getPath().toString();
            e.streamed = resolved != null && resolved.shouldStream();
            e.source = s.getSource().getName();
            e.attenuation = s.getAttenuation().name().toLowerCase(java.util.Locale.ROOT);
            e.relative = s.isRelative();
            e.looping = s.isLooping();
            e.tickable = s instanceof TickableSoundInstance;
            e.x = s.getX();
            e.y = s.getY();
            e.z = s.getZ();
            e.distance = e.relative ? 0 : listener.distanceTo(new Vec3(e.x, e.y, e.z));
            try
            {
                e.volume = s.getVolume();
                e.pitch = s.getPitch();
            }
            catch (RuntimeException unresolved)
            {
                e.volume = Float.NaN;
                e.pitch = Float.NaN;
            }
            entries.add(e);
            playing.put(s, e);
        }
        heard.clear();
        var manager = mc.getSoundManager();
        for (var it = playing.values().iterator(); it.hasNext(); )
        {
            Entry e = it.next();
            if (e.start == frame) continue;
            if (!manager.isActive(e.sound))
            {
                e.end = frame;
                it.remove();
            }
            else if (e.tickable && (frame - e.start) % TRACK_EVERY == 0)
                e.track.add(new double[] {frame, e.sound.getX(), e.sound.getY(), e.sound.getZ(), e.sound.getVolume(), e.sound.getPitch()});
        }
    }

    synchronized void write(Path file, String shot, int fps, int frames) throws IOException
    {
        JsonObject root = new JsonObject();
        root.addProperty("shot", shot);
        root.addProperty("fps", fps);
        root.addProperty("frames", frames);
        root.addProperty("note", "frame = film frame the sound started on (t = frame / fps); end = frame it was no longer playing,"
                + " -1 = still playing when the shot ended; file = the ogg under assets/<namespace>/sounds/");
        JsonArray list = new JsonArray();
        for (Entry e : entries)
        {
            JsonObject o = new JsonObject();
            o.addProperty("frame", e.start);
            o.addProperty("t", round(e.start / (double) fps, 4));
            o.addProperty("end", e.end);
            o.addProperty("event", e.event);
            if (e.file != null) o.addProperty("file", e.file);
            o.addProperty("source", e.source);
            o.addProperty("x", round(e.x, 3));
            o.addProperty("y", round(e.y, 3));
            o.addProperty("z", round(e.z, 3));
            o.addProperty("distance", round(e.distance, 2));
            o.addProperty("volume", e.volume);
            o.addProperty("pitch", e.pitch);
            o.addProperty("attenuation", e.attenuation);
            if (e.relative) o.addProperty("relative", true);
            if (e.looping) o.addProperty("looping", true);
            if (e.streamed) o.addProperty("stream", true);
            if (e.tickable)
            {
                o.addProperty("tickable", true);
                JsonArray track = new JsonArray();
                for (double[] p : e.track)
                {
                    JsonArray row = new JsonArray();
                    row.add((int) p[0]);
                    for (int i = 1; i < p.length; i++) row.add(round(p[i], 3));
                    track.add(row);
                }
                if (!track.isEmpty()) o.add("track_frame_x_y_z_volume_pitch", track);
            }
            list.add(o);
        }
        root.add("sounds", list);
        Files.writeString(file, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeSpecialFloatingPointValues().create().toJson(root), StandardCharsets.UTF_8);
    }

    private static double round(double v, int places)
    {
        if (!Double.isFinite(v)) return v;
        double scale = Math.pow(10, places);
        return Math.round(v * scale) / scale;
    }
}
