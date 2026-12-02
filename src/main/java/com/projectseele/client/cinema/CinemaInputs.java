package com.projectseele.client.cinema;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.projectseele.ProjectSeele;
import com.projectseele.client.Keybinds;
import com.projectseele.network.SeeleNetwork;
import com.projectseele.network.ServerboundEvaControlPacket;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * A shot's "input": what the pilot does, on the shot's clock (seconds, negative in the pre-roll and the lead).
 * <pre>
 * "input": [ { "t": 1, "hold": ["forward", "sprint"], "for": 4 },   // keys held down
 *            { "t": 6, "tap": "atfield" },                          // one press of a key read as a click
 *            { "t": 8, "action": "TOGGLE_PRONE", "arg": -1 },       // a pilot control packet by name
 *            { "t": 9, "look": [30, -5], "over": 1.5 } ]            // turn the view by [yaw, pitch] degrees
 * </pre>
 * Keys: forward back left right jump sprint sneak attack use dash umbilical weapon atfield prone exit radio evade,
 * or any key binding's name (key.projectseele.eva_dash ...). Crouching is read from the keyboard itself: use the
 * actions CROUCH_START / CROUCH_STOP. Actions are ServerboundEvaControlPacket's ACTION_ names without the prefix
 * (a revision suffix such as _R66 may be left off).
 */
final class CinemaInputs
{
    private record Input(double t, double until, String kind, String name, int arg, double yaw, double pitch) {}

    private final List<Input> inputs = new ArrayList<>();
    private final boolean[] fired;
    private final Set<KeyMapping> held = new HashSet<>();
    private double turnedYaw, turnedPitch;

    CinemaInputs(JsonArray list)
    {
        for (JsonElement e : list)
        {
            JsonObject o = e.getAsJsonObject();
            double t = o.get("t").getAsDouble();
            if (o.has("hold"))
            {
                double until = t + CinemaCamera.num(o, "for", .25);
                for (String name : names(o.get("hold"))) inputs.add(new Input(t, until, "hold", key(name), 0, 0, 0));
            }
            else if (o.has("tap")) inputs.add(new Input(t, t + .1, "tap", key(o.get("tap").getAsString()), 0, 0, 0));
            else if (o.has("action"))
                inputs.add(new Input(t, t, "action", o.get("action").getAsString(), (int) CinemaCamera.num(o, "arg", -1), 0, 0));
            else if (o.has("look"))
            {
                JsonArray a = o.getAsJsonArray("look");
                inputs.add(new Input(t, t + Math.max(1e-3, CinemaCamera.num(o, "over", .5)), "look", "", 0,
                        a.get(0).getAsDouble(), a.size() > 1 ? a.get(1).getAsDouble() : 0));
            }
            else throw new IllegalArgumentException("input needs hold, tap, action or look: " + o);
        }
        for (Input in : inputs) if (in.kind.equals("action")) action(in.name);
        fired = new boolean[inputs.size()];
    }

    private static List<String> names(JsonElement e)
    {
        List<String> out = new ArrayList<>();
        if (e.isJsonArray()) for (JsonElement n : e.getAsJsonArray()) out.add(n.getAsString());
        else out.add(e.getAsString());
        return out;
    }

    /** Checks the name now; the mapping itself is looked up when the shot runs. */
    private static String key(String name)
    {
        String n = name.toLowerCase(Locale.ROOT);
        if (!n.startsWith("key.") && mapping(n) == null && !Set.of("forward", "back", "left", "right", "jump", "sprint", "sneak",
                "attack", "use", "dash", "umbilical", "weapon", "atfield", "prone", "exit", "radio", "evade").contains(n))
            throw new IllegalArgumentException("unknown key " + name);
        return n;
    }

    private static KeyMapping mapping(String name)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return null;
        var o = mc.options;
        KeyMapping k = switch (name)
        {
            case "forward" -> o.keyUp;
            case "back" -> o.keyDown;
            case "left" -> o.keyLeft;
            case "right" -> o.keyRight;
            case "jump" -> o.keyJump;
            case "sprint" -> o.keySprint;
            case "sneak" -> o.keyShift;
            case "attack" -> o.keyAttack;
            case "use" -> o.keyUse;
            case "dash" -> Keybinds.EVA_DASH;
            case "umbilical" -> Keybinds.UMBILICAL;
            case "weapon" -> Keybinds.CYCLE_WEAPON;
            case "atfield" -> Keybinds.TOGGLE_AT_FIELD;
            case "prone" -> Keybinds.TOGGLE_PRONE;
            case "exit" -> Keybinds.EXIT_EVA;
            case "radio" -> Keybinds.COMMAND_RADIO;
            case "evade" -> Keybinds.CANCEL_LAUNCH;
            default -> null;
        };
        if (k != null) return k;
        for (KeyMapping m : o.keyMappings) if (m.getName().equalsIgnoreCase(name)) return m;
        return null;
    }

    private static int action(String name)
    {
        String n = "ACTION_" + name.toUpperCase(Locale.ROOT);
        Field match = null;
        for (Field f : ServerboundEvaControlPacket.class.getFields())
        {
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
            if (f.getName().equals(n)) { match = f; break; }
            if (f.getName().startsWith(n + "_R")) match = f;
        }
        if (match == null) throw new IllegalArgumentException("unknown pilot action " + name);
        try
        {
            return match.getInt(null);
        }
        catch (IllegalAccessException problem)
        {
            throw new IllegalArgumentException("pilot action " + name, problem);
        }
    }

    /** Head of every client tick of the shot: keys down or up, clicks and packets due by shot time t. */
    void tick(Minecraft mc, double t)
    {
        Set<KeyMapping> down = new LinkedHashSet<>();
        for (int i = 0; i < inputs.size(); i++)
        {
            Input in = inputs.get(i);
            switch (in.kind)
            {
                case "hold" ->
                {
                    if (t >= in.t && t < in.until) down.add(mapping(in.name));
                }
                case "tap" ->
                {
                    KeyMapping k = mapping(in.name);
                    if (t >= in.t && !fired[i])
                    {
                        fired[i] = true;
                        KeyMapping.click(k.getKey());
                    }
                    if (t >= in.t && t < in.until) down.add(k);
                }
                case "action" ->
                {
                    if (t >= in.t && !fired[i])
                    {
                        fired[i] = true;
                        if (mc.player != null) SeeleNetwork.CHANNEL.sendToServer(new ServerboundEvaControlPacket(action(in.name), in.arg));
                    }
                }
                default -> { }
            }
        }
        down.remove(null);
        for (KeyMapping k : held) if (!down.contains(k)) k.setDown(false);
        for (KeyMapping k : down) k.setDown(true);
        held.clear();
        held.addAll(down);
    }

    /** Every frame of the shot: the view turned as far as the look inputs have reached by shot time t. */
    void look(Minecraft mc, double t)
    {
        double yaw = 0, pitch = 0;
        for (Input in : inputs)
        {
            if (!in.kind.equals("look") || t <= in.t) continue;
            double p = Math.min(1, (t - in.t) / (in.until - in.t));
            p = p * p * (3 - 2 * p);
            yaw += in.yaw * p;
            pitch += in.pitch * p;
        }
        double dy = yaw - turnedYaw, dp = pitch - turnedPitch;
        turnedYaw = yaw;
        turnedPitch = pitch;
        if (mc.player != null && (dy != 0 || dp != 0)) mc.player.turn(dy / .15, dp / .15);
    }

    /** Every key let go; the timeline can run again. */
    void reset()
    {
        for (KeyMapping k : held) k.setDown(false);
        held.clear();
        java.util.Arrays.fill(fired, false);
        turnedYaw = turnedPitch = 0;
        ProjectSeele.LOGGER.debug("CINEMA inputs reset");
    }
}
