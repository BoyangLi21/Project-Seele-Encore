package com.projectseele.client.cinema;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

/**
 * A shot's free camera: no collision, nothing tied to the player. Three kinds:
 * <ul>
 * <li>path: key frames {t, pos, yaw, pitch, fov, roll} (or lookAt instead of yaw/pitch), eased by "ease":
 * catmull (Catmull-Rom with the keys' own times, steady at the ends), smooth (the same, at rest at the ends) or linear;</li>
 * <li>follow: an entity found by type near a point; offset in world axes or the target's ("offsetSpace":"target"),
 * looking at the target plus lookOffset; "smooth" is the lag in seconds (0 = rigid); "offsetKeys" [{t, offset}] moves
 * the offset over the shot (a crane move around a target that stands still);</li>
 * <li>orbit: around a point (or a target), radius, height, degPerSec, startDeg (0 = south of the centre).</li>
 * <li>sequence: "cuts" [{t, camera}], hard cuts between cameras of the kinds above within one run of the clock, each
 * camera on its own time from its cut (one long event, an operation say, seen from several places; the camera player
 * jumps too, so keep the cuts where the chunks are loaded).</li>
 * </ul>
 * Any kind takes "shake": {"pos": blocks, "rot": degrees, "freq": Hz}, a hand-held drift drawn from the shot's time,
 * so the same frame always shakes the same way. Shot time runs negative through the pre-roll: key-framed moves go on
 * back at their starting velocity, so the first filmed frame is already in motion.
 */
abstract class CinemaCamera
{
    private double shakePos, shakeRot, shakeFreq = .6;

    /** The camera at shot time t (seconds) for a frame drawn at the given partial tick; dt is the time since the last call. */
    abstract CinemaPose evaluate(Minecraft mc, double t, float partial, double dt);

    /** Where the player is sent before the shot, so the chunks and entities there load. */
    abstract Vec3 anchor();

    /** Whether the settle may fly the shot ahead of time to load what it passes. */
    boolean canPrewalk()
    {
        return true;
    }

    /** The followed entity's drawn position this frame, if any (logged per frame). */
    Vec3 subject()
    {
        return null;
    }

    void reset() {}

    final CinemaPose pose(Minecraft mc, double t, float partial, double dt)
    {
        CinemaPose p = evaluate(mc, t, partial, dt);
        if (shakePos <= 0 && shakeRot <= 0) return p;
        double w = Math.PI * 2 * shakeFreq * t;
        return new CinemaPose(p.x() + shakePos * noise(w, 0), p.y() + shakePos * noise(w, 1), p.z() + shakePos * noise(w, 2),
                (float) (p.yaw() + shakeRot * noise(w, 3)), (float) (p.pitch() + shakeRot * noise(w, 4)),
                (float) (p.roll() + shakeRot * .5 * noise(w, 5)), p.fov());
    }

    /** Three sines at unrelated rates per channel: never repeats within a shot, never jumps. */
    private static double noise(double w, int channel)
    {
        double a = 1.7 + channel * 2.31, b = 4.1 + channel * 1.13, c = .9 + channel * 3.7;
        return .55 * Math.sin(w + a) + .3 * Math.sin(w * 1.731 + b) + .15 * Math.sin(w * 2.913 + c);
    }

    static CinemaCamera parse(JsonObject o)
    {
        String mode = o.has("mode") ? o.get("mode").getAsString().toLowerCase(Locale.ROOT) : "path";
        CinemaCamera camera = switch (mode)
        {
            case "path" -> new Path(o);
            case "follow" -> new Follow(o);
            case "orbit" -> new Orbit(o);
            case "sequence" -> new Sequence(o);
            default -> throw new IllegalArgumentException("Unknown camera mode " + mode);
        };
        if (o.has("shake"))
        {
            JsonObject s = o.getAsJsonObject("shake");
            camera.shakePos = num(s, "pos", 0);
            camera.shakeRot = num(s, "rot", 0);
            camera.shakeFreq = num(s, "freq", .6);
        }
        return camera;
    }

    static double num(JsonObject o, String key, double fallback)
    {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : fallback;
    }

    static Vec3 vec(JsonElement e)
    {
        JsonArray a = e.getAsJsonArray();
        return new Vec3(a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble());
    }

    static Vec3 vec(JsonObject o, String key, Vec3 fallback)
    {
        return o.has(key) && o.get(key).isJsonArray() ? vec(o.get(key)) : fallback;
    }

    static Vec3 approach(Vec3 current, Vec3 wanted, double alpha)
    {
        return current == null || alpha >= 1 ? wanted : current.add(wanted.subtract(current).scale(alpha));
    }

    /** Fraction of the way to close this frame for a lag of the given seconds. */
    static double catchUp(double lagSeconds, double dt)
    {
        return lagSeconds <= 0 ? 1 : 1 - Math.exp(-Math.max(0, dt) / lagSeconds);
    }

    static final class Path extends CinemaCamera
    {
        private static final int X = 0, Y = 1, Z = 2, YAW = 3, PITCH = 4, FOV = 5, ROLL = 6;
        private final Track track;
        private final Vec3 lookAt;

        Path(JsonObject o)
        {
            JsonArray keys = o.getAsJsonArray("keys");
            if (keys == null || keys.isEmpty()) throw new IllegalArgumentException("A path needs keys");
            lookAt = o.has("lookAt") && o.get("lookAt").isJsonArray() ? vec(o.get("lookAt")) : null;
            List<JsonObject> sorted = new ArrayList<>();
            for (JsonElement k : keys) sorted.add(k.getAsJsonObject());
            sorted.sort((a, b) -> Double.compare(num(a, "t", 0), num(b, "t", 0)));
            int n = sorted.size();
            double[] times = new double[n];
            double[][] channels = new double[7][n];
            double yaw = 0, pitch = 0, fov = 70, roll = 0;
            for (int i = 0; i < n; i++)
            {
                JsonObject k = sorted.get(i);
                times[i] = num(k, "t", 0);
                if (i > 0 && times[i] <= times[i - 1]) throw new IllegalArgumentException("Path keys need increasing t");
                Vec3 p = vec(k.get("pos"));
                yaw = num(k, "yaw", yaw);
                pitch = num(k, "pitch", pitch);
                Vec3 aim = k.has("lookAt") && k.get("lookAt").isJsonArray() ? vec(k.get("lookAt")) : lookAt;
                if (aim != null)
                {
                    float[] look = CinemaPose.look(p, aim);
                    yaw = look[0];
                    pitch = look[1];
                }
                fov = num(k, "fov", fov);
                roll = num(k, "roll", roll);
                // Yaw takes the short way round from the key before.
                if (i > 0) yaw = channels[YAW][i - 1] + Mth.wrapDegrees(yaw - channels[YAW][i - 1]);
                channels[X][i] = p.x;
                channels[Y][i] = p.y;
                channels[Z][i] = p.z;
                channels[YAW][i] = yaw;
                channels[PITCH][i] = pitch;
                channels[FOV][i] = fov;
                channels[ROLL][i] = roll;
            }
            track = new Track(times, channels, o.has("ease") ? o.get("ease").getAsString() : "catmull");
        }

        @Override CinemaPose evaluate(Minecraft mc, double t, float partial, double dt)
        {
            double x = track.sample(X, t), y = track.sample(Y, t), z = track.sample(Z, t);
            float yaw = (float) track.sample(YAW, t), pitch = (float) track.sample(PITCH, t);
            if (lookAt != null)
            {
                float[] look = CinemaPose.look(new Vec3(x, y, z), lookAt);
                yaw = look[0];
                pitch = look[1];
            }
            return new CinemaPose(x, y, z, yaw, pitch, (float) track.sample(ROLL, t), (float) track.sample(FOV, t));
        }

        @Override Vec3 anchor()
        {
            return new Vec3(track.values[X][0], track.values[Y][0], track.values[Z][0]);
        }
    }

    /** Key-framed channels: Catmull-Rom on the keys' own times ("catmull", steady at the ends), the same at rest at the ends ("smooth"), or "linear". */
    static final class Track
    {
        final double[] times;
        final double[][] values;
        private final String ease;

        Track(double[] times, double[][] values, String ease)
        {
            this.times = times;
            this.values = values;
            this.ease = ease.toLowerCase(Locale.ROOT);
        }

        /** Keys {t, field: [x, y, z]} as three channels. */
        static Track ofVectors(JsonArray keys, String field, String ease)
        {
            List<JsonObject> sorted = new ArrayList<>();
            for (JsonElement k : keys) sorted.add(k.getAsJsonObject());
            sorted.sort((a, b) -> Double.compare(num(a, "t", 0), num(b, "t", 0)));
            int n = sorted.size();
            if (n == 0) throw new IllegalArgumentException("No keys for " + field);
            double[] times = new double[n];
            double[][] values = new double[3][n];
            for (int i = 0; i < n; i++)
            {
                times[i] = num(sorted.get(i), "t", 0);
                if (i > 0 && times[i] <= times[i - 1]) throw new IllegalArgumentException("Keys need increasing t");
                Vec3 v = vec(sorted.get(i).get(field));
                values[0][i] = v.x;
                values[1][i] = v.y;
                values[2][i] = v.z;
            }
            return new Track(times, values, ease);
        }

        Vec3 vector(double t)
        {
            return new Vec3(sample(0, t), sample(1, t), sample(2, t));
        }

        double sample(int channel, double t)
        {
            double[] v = values[channel];
            int n = times.length;
            if (n == 1) return v[0];
            // Before the first key (a shot's pre-roll) the move keeps its starting velocity, none for "smooth".
            if (t <= times[0]) return v[0] + tangent(v, 0) * (t - times[0]);
            if (t >= times[n - 1]) return v[n - 1];
            int i = 0;
            while (i < n - 2 && t >= times[i + 1]) i++;
            double h = times[i + 1] - times[i], u = (t - times[i]) / h;
            if ("linear".equals(ease)) return v[i] + (v[i + 1] - v[i]) * u;
            double m0 = tangent(v, i) * h, m1 = tangent(v, i + 1) * h;
            double u2 = u * u, u3 = u2 * u;
            return (2 * u3 - 3 * u2 + 1) * v[i] + (u3 - 2 * u2 + u) * m0 + (-2 * u3 + 3 * u2) * v[i + 1] + (u3 - u2) * m1;
        }

        private double tangent(double[] v, int k)
        {
            int n = times.length;
            if (k == 0 || k == n - 1)
            {
                if ("smooth".equals(ease)) return 0;
                return k == 0 ? (v[1] - v[0]) / (times[1] - times[0]) : (v[n - 1] - v[n - 2]) / (times[n - 1] - times[n - 2]);
            }
            return (v[k + 1] - v[k - 1]) / (times[k + 1] - times[k - 1]);
        }
    }

    /** An entity of a type, nearest to a point; found again if it goes (a dimension change, a respawn). */
    static final class Target
    {
        private final String type, uuid;
        private final Vec3 near;
        private final double radius;
        private Entity entity;

        Target(JsonObject o)
        {
            type = o.has("type") ? o.get("type").getAsString() : null;
            uuid = o.has("uuid") ? o.get("uuid").getAsString() : null;
            near = vec(o, "near", Vec3.ZERO);
            radius = num(o, "radius", 192);
        }

        Entity resolve(Minecraft mc)
        {
            if (entity != null && !entity.isRemoved() && entity.level() == mc.level) return entity;
            entity = null;
            if (mc.level == null) return null;
            double best = radius * radius;
            for (Entity e : mc.level.entitiesForRendering())
            {
                if (uuid != null && !e.getStringUUID().startsWith(uuid)) continue;
                if (type != null && !type.equals(EntityType.getKey(e.getType()).toString())) continue;
                double d = e.position().distanceToSqr(near);
                if (d <= best)
                {
                    best = d;
                    entity = e;
                }
            }
            return entity;
        }

        Vec3 near()
        {
            return near;
        }
    }

    static final class Follow extends CinemaCamera
    {
        private final Target target;
        private final Vec3 offset, lookOffset, lookPoint;
        private final Track offsetKeys;
        private final boolean targetSpace;
        private final double smooth;
        private final float fov, roll;
        private Vec3 position, look, subject;

        Follow(JsonObject o)
        {
            target = new Target(o.getAsJsonObject("target"));
            offset = vec(o, "offset", new Vec3(-30, 20, 40));
            offsetKeys = o.has("offsetKeys") ? Track.ofVectors(o.getAsJsonArray("offsetKeys"), "offset",
                    o.has("ease") ? o.get("ease").getAsString() : "smooth") : null;
            lookOffset = vec(o, "lookOffset", Vec3.ZERO);
            lookPoint = o.has("lookAt") && o.get("lookAt").isJsonArray() ? vec(o.get("lookAt")) : null;
            targetSpace = o.has("offsetSpace") && "target".equalsIgnoreCase(o.get("offsetSpace").getAsString());
            smooth = num(o, "smooth", .15);
            fov = (float) num(o, "fov", 60);
            roll = (float) num(o, "roll", 0);
        }

        @Override CinemaPose evaluate(Minecraft mc, double t, float partial, double dt)
        {
            Entity e = target.resolve(mc);
            Vec3 base = e == null ? target.near() : e.getPosition(partial);
            subject = e == null ? null : base;
            Vec3 at = offsetKeys == null ? offset : offsetKeys.vector(t);
            Vec3 shift = targetSpace && e != null ? at.yRot((float) Math.toRadians(-Mth.rotLerp(partial, e.yRotO, e.getYRot()))) : at;
            double alpha = catchUp(smooth, dt);
            position = approach(position, base.add(shift), alpha);
            look = approach(look, lookPoint != null ? lookPoint : base.add(lookOffset), alpha);
            float[] aim = CinemaPose.look(position, look);
            return new CinemaPose(position.x, position.y, position.z, aim[0], aim[1], roll, fov);
        }

        @Override Vec3 anchor()
        {
            return target.near().add(offsetKeys == null ? offset : offsetKeys.vector(0));
        }

        @Override boolean canPrewalk()
        {
            return false;
        }

        @Override Vec3 subject()
        {
            return subject;
        }

        @Override void reset()
        {
            position = look = subject = null;
        }
    }

    static final class Orbit extends CinemaCamera
    {
        private final Vec3 centre, lookOffset;
        private final Target target;
        private final double radius, height, degPerSec, startDeg, smooth;
        private final float fov, roll;
        private Vec3 followed, subject;

        Orbit(JsonObject o)
        {
            centre = vec(o, "center", vec(o, "centre", Vec3.ZERO));
            target = o.has("target") ? new Target(o.getAsJsonObject("target")) : null;
            radius = num(o, "radius", 100);
            height = num(o, "height", 30);
            degPerSec = num(o, "degPerSec", 6);
            startDeg = num(o, "startDeg", 0);
            lookOffset = vec(o, "lookOffset", Vec3.ZERO);
            smooth = num(o, "smooth", .3);
            fov = (float) num(o, "fov", 60);
            roll = (float) num(o, "roll", 0);
        }

        @Override CinemaPose evaluate(Minecraft mc, double t, float partial, double dt)
        {
            Vec3 c = centre;
            subject = null;
            if (target != null)
            {
                Entity e = target.resolve(mc);
                Vec3 at = e == null ? target.near() : e.getPosition(partial);
                subject = e == null ? null : at;
                followed = approach(followed, at, catchUp(smooth, dt));
                c = followed;
            }
            double a = Math.toRadians(startDeg + degPerSec * t);
            Vec3 p = c.add(Math.sin(a) * radius, height, Math.cos(a) * radius);
            float[] aim = CinemaPose.look(p, c.add(lookOffset));
            return new CinemaPose(p.x, p.y, p.z, aim[0], aim[1], roll, fov);
        }

        @Override Vec3 anchor()
        {
            Vec3 c = target != null ? target.near() : centre;
            double a = Math.toRadians(startDeg);
            return c.add(Math.sin(a) * radius, height, Math.cos(a) * radius);
        }

        @Override boolean canPrewalk()
        {
            return target == null;
        }

        @Override Vec3 subject()
        {
            return subject;
        }

        @Override void reset()
        {
            followed = subject = null;
        }
    }
    static final class Sequence extends CinemaCamera
    {
        private final double[] starts;
        private final CinemaCamera[] cameras;
        private int current = -1;

        Sequence(JsonObject o)
        {
            List<JsonObject> cuts = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("cuts")) cuts.add(e.getAsJsonObject());
            if (cuts.isEmpty()) throw new IllegalArgumentException("A sequence needs cuts");
            cuts.sort((a, b) -> Double.compare(num(a, "t", 0), num(b, "t", 0)));
            starts = new double[cuts.size()];
            cameras = new CinemaCamera[cuts.size()];
            for (int i = 0; i < cuts.size(); i++)
            {
                starts[i] = num(cuts.get(i), "t", 0);
                cameras[i] = parse(cuts.get(i).getAsJsonObject("camera"));
            }
        }

        private int at(double t)
        {
            int i = 0;
            while (i < starts.length - 1 && t >= starts[i + 1]) i++;
            return i;
        }

        @Override CinemaPose evaluate(Minecraft mc, double t, float partial, double dt)
        {
            int i = at(t);
            if (i != current)
            {
                // A cut: the new camera starts from its own pose, without the last one's lag.
                cameras[i].reset();
                current = i;
                dt = 0;
            }
            return cameras[i].pose(mc, t - starts[i], partial, dt);
        }

        @Override Vec3 anchor()
        {
            return cameras[0].anchor();
        }

        @Override boolean canPrewalk()
        {
            return false;
        }

        @Override Vec3 subject()
        {
            return current < 0 ? null : cameras[current].subject();
        }

        @Override void reset()
        {
            current = -1;
            for (CinemaCamera c : cameras) c.reset();
        }
    }
}
