package com.projectseele.world;

import com.projectseele.ProjectSeele;
import com.projectseele.combat.AtFieldCueRulesR66;
import com.projectseele.combat.AtFieldCueRulesR66.Attack;
import com.projectseele.combat.AtFieldCueRulesR66.Cue;
import com.projectseele.combat.AtFieldCueRulesR66.Heavy;
import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.fx.AtFieldFX;
import com.projectseele.registry.ModSounds;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66: the only place an A.T. Field is heard (rules in AtFieldCueRulesR66). Server only: each cue is one
 * positional sound every listener hears once, pilots included; no client plays a field on its own.
 * Requests wait for the end of the server tick, so a deploy and a hit on one field in one tick play the hit alone.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AtFieldAudioR66
{
    private static final AtFieldCueRulesR66.Ledger LEDGER = new AtFieldCueRulesR66.Ledger();
    private static final Map<Entity, Pending> PENDING = new IdentityHashMap<>();
    /** Volume of the copy a mission's far listener hears at their own ear (the old raise replay's). */
    private static final float EAR_VOLUME = .45F;

    private static final class Pending
    {
        final ServerLevel level;
        Vec3 point;
        boolean deploy, hit;
        String why = "";
        final Set<UUID> ears = new LinkedHashSet<>();
        Pending(ServerLevel level, Vec3 point) { this.level = level; this.point = point; }
    }

    /** A body's field as an attack found it, taken just before the attack's damage is dealt. */
    public record Probe(Entity field, long touches, boolean shown) {}

    /** The body whose field this is (a giant's part answers for the whole). */
    public static Entity owner(Entity body)
    {
        return body instanceof net.minecraftforge.entity.PartEntity<?> part && part.getParent() != null ? part.getParent() : body;
    }

    /**
     * Is the field already deployed: a Unit's switched on, an Angel's still drawn from something it took within
     * the last SHOWN_TICKS (it is invisible until struck).
     */
    public static boolean shown(Entity body)
    {
        body = owner(body);
        if (body instanceof EvaUnit01Entity eva) return eva.isAtFieldOn() && eva.getAtFieldEnergy() > 0;
        long last = AtFieldFX.lastTouched(body);
        long now = body.level().getGameTime();
        return last != Long.MIN_VALUE && now >= last && now - last <= AtFieldCueRulesR66.SHOWN_TICKS;
    }

    public static Probe probe(Entity target)
    {
        Entity field = owner(target);
        return new Probe(field, AtFieldFX.touches(field), shown(field));
    }

    /** Did the field take something since the probe (the attack really met it, not the body or the air)? */
    public static boolean met(Probe probe)
    {
        return probe != null && AtFieldFX.touches(probe.field()) > probe.touches();
    }

    /**
     * After an attack's damage: if it is a heavy attack (attack not null) and its field took it, the field's cue.
     * True when the field took a heavy attack (heard now or already heard for this attack): the caller then plays
     * no contact sound of its own. An ordinary attack (null) is never heard on a field.
     */
    public static boolean heavyContact(Probe probe, Attack attack, Vec3 point)
    {
        if (attack == null || !met(probe)) return false;
        heavyContact(probe.field(), attack, point, probe.shown());
        return true;
    }

    /** A heavy attack that met this field without passing through its body's damage (Yashima's shield, beam burn-through). */
    public static void heavyContact(Entity body, Attack attack, Vec3 point, boolean shownBefore)
    {
        Entity field = owner(body);
        if (!(field.level() instanceof ServerLevel level)) return;
        if (!LEDGER.admit(field.getUUID(), attack, level.getGameTime())) return;
        Cue cue = AtFieldCueRulesR66.choose(shownBefore);
        var pending = request(level, field, point, true);
        if (cue == Cue.HIT) pending.hit = true; else pending.deploy = true;
        pending.why = attack.kind().name();
    }

    /** Ramiel's beam. It has no instance of its own: the contacts of one beam merge by the window, a later beam is new. */
    public static Attack ramielBeam(Entity ramiel)
    {
        return new Attack(ramiel.getUUID(), Heavy.RAMIEL_BEAM, 0);
    }

    /** A Unit's field was switched (by its pilot's key, its NPC pilot or the mission): on is the deploy, off is silent. */
    public static void switched(EvaUnit01Entity eva, boolean wasOn, boolean isOn)
    {
        if (!(eva.level() instanceof ServerLevel level) || AtFieldCueRulesR66.switched(wasOn, isOn) != Cue.DEPLOY) return;
        var pending = request(level, eva, fieldPoint(eva), false);
        pending.deploy = true;
        if (pending.why.isEmpty()) pending.why = "switched on";
    }

    /**
     * These players also hear this field's cue of this tick at their own ear when they are beyond its reach (a
     * mission's radio net). Within reach they hear the positional sound only.
     */
    public static void alsoAtEars(Entity body, Collection<UUID> players)
    {
        Entity field = owner(body);
        if (!(field.level() instanceof ServerLevel level) || players.isEmpty()) return;
        request(level, field, field instanceof EvaUnit01Entity eva ? fieldPoint(eva) : field.getBoundingBox().getCenter(), false).ears.addAll(players);
    }

    /** Where a Unit's own field stands: in front of its chest, as its raise draws it. */
    public static Vec3 fieldPoint(EvaUnit01Entity eva)
    {
        return eva.position().add(eva.getForward().scale(Math.max(7.5D, eva.getBbWidth()))).add(0.0D, eva.getBbHeight() * .55D, 0.0D);
    }

    /** contact: the point is where an attack met the field, which outranks the field's resting point. */
    private static Pending request(ServerLevel level, Entity field, Vec3 point, boolean contact)
    {
        var pending = PENDING.computeIfAbsent(field, f -> new Pending(level, point));
        if (contact) pending.point = point;
        return pending;
    }

    @SubscribeEvent
    public static void onServerStopping(net.minecraftforge.event.server.ServerStoppingEvent event)
    {
        PENDING.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) return;
        var due = new ArrayList<>(PENDING.entrySet());
        PENDING.clear();
        for (var entry : due)
        {
            var field = entry.getKey();
            var p = entry.getValue();
            Cue cue = AtFieldCueRulesR66.resolve(p.deploy, p.hit);
            if (cue == null) continue;
            var sound = cue == Cue.HIT ? ModSounds.AT_HEAVY_HIT.get() : ModSounds.AT_DEPLOY.get();
            int reach = cue == Cue.HIT ? AtFieldCueRulesR66.HIT_REACH : AtFieldCueRulesR66.DEPLOY_REACH;
            p.level.playSound(null, p.point.x, p.point.y, p.point.z, sound, SoundSource.HOSTILE, 1F, 1F);
            for (UUID id : p.ears)
            {
                var player = p.level.getServer().getPlayerList().getPlayer(id);
                if (player == null || player.level() != p.level) continue;
                if (player.getEyePosition().distanceToSqr(p.point) <= (double) reach * reach) continue;
                var ear = player.getEyePosition();
                player.connection.send(new ClientboundSoundPacket(Holder.direct(sound), SoundSource.HOSTILE,
                        ear.x, ear.y, ear.z, EAR_VOLUME, 1F, p.level.getRandom().nextLong()));
            }
            ProjectSeele.LOGGER.info("R66 AT cue: field={} {} cue={} by={}{}", field.getType().toShortString(), field.getId(), cue,
                    p.why, p.deploy && p.hit ? " (deploy folded into the hit)" : "");
        }
    }

    private AtFieldAudioR66() {}
}
