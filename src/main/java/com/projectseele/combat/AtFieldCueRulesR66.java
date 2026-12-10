package com.projectseele.combat;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * R66: when an A.T. Field is heard (handoff R66_Launch_AT_Audio, owner 2026-11-30). Pure rules, no game state.
 * <p>
 * A field sounds only for a heavy attack that meets it, or when it is switched on: switching it off, holding it
 * and ordinary blows and shots stay silent (their visual cue stays). The heavy attacks are named by the action
 * that made them, never by their damage: the N2 bomb, the knife's right-click strike, the right-click kick and
 * the slam after a jump, and Ramiel's beam on a Unit's field. A heavy attack on a field already showing is the
 * hit; one that makes it show is the deploy; deploy and hit in one tick play the hit alone. The callbacks of one
 * attack (the rays of one blast, the sweeps of one kick, the ticks of one beam) are one hit.
 */
public final class AtFieldCueRulesR66
{
    /** FIRST_BATTLE_PRY: Unit-01's hands driven into Sachiel's field in the scripted first battle (owner 2026-11-30: "算，要出声"). */
    public enum Heavy { N2, KNIFE_HEAVY, KICK, JUMP_SLAM, RAMIEL_BEAM, FIRST_BATTLE_PRY }
    public enum Cue { DEPLOY, HIT }
    /** A Unit's blow by the action that began it. */
    public enum Blow { PUNCH, FINISHER_SLAM, CROUCH_SMASH, KICK, STOMP, KNIFE_LIGHT, KNIFE_HEAVY, LANCE, SWORD, AIR_STRIKE, AIR_SLAM }

    /** Blocks the two field events reach: the server sends them no farther and sounds.json fades them out there. */
    public static final int DEPLOY_REACH=192,HIT_REACH=192;
    /** Ticks an Angel's barrier stays drawn after it last took something (AtFieldEffects.HOLD, 1.7 s). */
    public static final int SHOWN_TICKS=34;

    public static Heavy heavy(Blow blow)
    {
        if(blow==null)return null;
        return switch(blow){case KICK->Heavy.KICK;case KNIFE_HEAVY->Heavy.KNIFE_HEAVY;case AIR_SLAM->Heavy.JUMP_SLAM;default->null;};
    }

    /**
     * A row of the frames core (EvaMoveTableR64 kinds: 0 punch, 1 slam, 2 kick, 3 knife). The kick is only ever
     * reached by a heavy press; a knife row is the right-click strike when a heavy press began it (knife_slash is
     * the light opener on a Unit without the cuts and the heavy opener on one with them).
     */
    public static Blow row(int kind,boolean heavyPress)
    {
        return switch(kind){case 1->Blow.FINISHER_SLAM;case 2->Blow.KICK;case 3->heavyPress?Blow.KNIFE_HEAVY:Blow.KNIFE_LIGHT;default->Blow.PUNCH;};
    }

    /** The old core's knife clip: 1, the reverse grip, is what its right click starts; 0, 2 and 3 are left clicks. */
    public static Blow legacyKnife(int kind){return kind==1?Blow.KNIFE_HEAVY:Blow.KNIFE_LIGHT;}

    /** The aerial action of EvaCombatR31: 2 (AIR_SLAM) is the heavy press in the air, 1 the light one. */
    public static Blow aerial(int action){return action==2?Blow.AIR_SLAM:action==1?Blow.AIR_STRIKE:null;}

    public static Cue choose(boolean shownBefore){return shownBefore?Cue.HIT:Cue.DEPLOY;}

    /**
     * A field switched without an attack (owner, 2026-11-30: "手动开关力场当然出声音了", "关闭不出声"): on is its
     * deploy; off, and holding or refreshing it while it stays on, are silent.
     */
    public static Cue switched(boolean wasOn,boolean isOn){return !wasOn&&isOn?Cue.DEPLOY:null;}

    /** What one tick plays for one field. */
    public static Cue resolve(boolean deploy,boolean hit){return hit?Cue.HIT:deploy?Cue.DEPLOY:null;}

    /**
     * Ticks between two contacts of one attack on one field within which they are the same hit. The window slides
     * with each contact, so a beam held on a field for many ticks stays one hit.
     */
    public static int mergeTicks(Heavy kind)
    {
        return switch(kind){case N2,RAMIEL_BEAM,JUMP_SLAM->20;default->10;};
    }

    /**
     * One attack: who made it, which heavy attack it is and its instance (a blow's serial, a blast's tick; 0 when the
     * attacker has no instance to give, as Ramiel's beam: its contacts then merge by the window alone).
     */
    public record Attack(UUID attacker,Heavy kind,long instance)
    {
        public Attack{Objects.requireNonNull(attacker,"attacker");Objects.requireNonNull(kind,"kind");}
    }

    /** Which contacts are new hits. Server only, one per server. */
    public static final class Ledger
    {
        private record Key(UUID field,Attack attack){}
        private final Map<Key,Long> last=new HashMap<>();

        /** True when this contact is a new hit; false when it is part of one already heard. */
        public synchronized boolean admit(UUID field,Attack attack,long tick)
        {
            if(last.size()>256)prune(tick);
            var key=new Key(field,attack);
            Long before=last.put(key,tick);
            return before==null||tick<before||tick-before>mergeTicks(attack.kind());
        }

        private void prune(long tick)
        {
            for(Iterator<Map.Entry<Key,Long>> it=last.entrySet().iterator();it.hasNext();)
            {var e=it.next();if(tick<e.getValue()||tick-e.getValue()>mergeTicks(e.getKey().attack().kind()))it.remove();}
        }

        public synchronized int size(){return last.size();}
    }

    private AtFieldCueRulesR66(){}
}
