package com.projectseele.combat;

import com.projectseele.combat.AtFieldCueRulesR66.Attack;
import com.projectseele.combat.AtFieldCueRulesR66.Blow;
import com.projectseele.combat.AtFieldCueRulesR66.Cue;
import com.projectseele.combat.AtFieldCueRulesR66.Heavy;
import com.projectseele.combat.AtFieldCueRulesR66.Ledger;
import com.projectseele.entity.EvaMoveTableR64;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * R66 (handoff R66_Launch_AT_Audio, owner 2026-11-30): which blows sound a field, which cue, and which contacts are
 * one hit. Damage never decides: the rows' own figures are read to show a heavy number does not make a blow heavy.
 */
public final class AtFieldCueRulesR66Test
{
    private static final int FISTS=com.projectseele.entity.EvaUnit01Entity.WEAPON_FISTS,KNIFE=com.projectseele.entity.EvaUnit01Entity.WEAPON_KNIFE;
    private static int checked;
    private static void that(boolean ok,String message){if(!ok)throw new AssertionError(message);checked++;}

    public static void main(String[] args) throws Exception
    {
        classification();
        cueChoice();
        switching();
        dedupe();
        ramielBeam();
        firstBattlePry();
        sources();
        System.out.println("R66 AT Field cues: classification, deploy/hit choice, switching, dedupe windows, Ramiel's beam ("+checked+" checks) passed");
    }

    /** Exactly the knife's right-click strike, the right-click kick and the slam after a jump among a Unit's blows. */
    private static void classification()
    {
        that(AtFieldCueRulesR66.heavy(Blow.KICK)==Heavy.KICK,"the right-click kick is heavy");
        that(AtFieldCueRulesR66.heavy(Blow.KNIFE_HEAVY)==Heavy.KNIFE_HEAVY,"the knife's right-click strike is heavy");
        that(AtFieldCueRulesR66.heavy(Blow.AIR_SLAM)==Heavy.JUMP_SLAM,"the slam after a jump is heavy");
        for(Blow ordinary:new Blow[]{Blow.PUNCH,Blow.FINISHER_SLAM,Blow.CROUCH_SMASH,Blow.STOMP,Blow.KNIFE_LIGHT,Blow.LANCE,Blow.SWORD,Blow.AIR_STRIKE})
            that(AtFieldCueRulesR66.heavy(ordinary)==null,ordinary+" is an ordinary attack");
        that(AtFieldCueRulesR66.heavy(null)==null,"no blow in hand is not heavy");

        // The frames core: the kick is reached only by a heavy press, from standing and from every row.
        for(var row:EvaMoveTableR64.rows())
        {
            that(!"kick".equals(row.light()),row.name()+": a light press never goes to the kick");
            var blow=AtFieldCueRulesR66.row(row.kind(),false);
            if(row.kind()==EvaMoveTableR64.KICK)that(AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(row.kind(),true))==Heavy.KICK&&blow==Blow.KICK,"the kick row is the kick");
            if(row.kind()==EvaMoveTableR64.PUNCH||row.kind()==EvaMoveTableR64.SLAM)
            {
                that(AtFieldCueRulesR66.heavy(blow)==null&&AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(row.kind(),true))==null,
                        row.name()+" (damage "+row.damage()+", level "+row.level()+") stays ordinary whatever it lands with");
            }
            if(row.kind()==EvaMoveTableR64.KNIFE)
            {
                that(AtFieldCueRulesR66.row(row.kind(),true)==Blow.KNIFE_HEAVY,row.name()+" begun by a right click is the knife's heavy strike");
                that(AtFieldCueRulesR66.row(row.kind(),false)==Blow.KNIFE_LIGHT,row.name()+" begun by a left click is an ordinary cut");
            }
        }
        // The rows by their press: the slam finisher (FINISHER, 35) is ordinary and the knife cut back (30) too, where
        // the knife's thrust begun by a right click (60) and the kick (50) are heavy; damage does not order them.
        var slam=EvaMoveTableR64.get("slam");var kick=EvaMoveTableR64.get("kick");
        that(slam.level()==EvaMoveTableR64.FINISHER&&AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(slam.kind(),false))==null,"the finisher slam lands hardest of the punches and stays ordinary");
        that(kick.level()<slam.level()&&AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(kick.kind(),true))==Heavy.KICK,"the kick lands at a lower level than the finisher and is heavy");
        for(boolean cuts:new boolean[]{false,true})for(boolean afterEvade:new boolean[]{false,true})
        {
            var heavyOpener=EvaMoveTableR64.opener(FISTS,true,afterEvade,cuts);
            that(heavyOpener.kind()==EvaMoveTableR64.KICK,"a right click from standing with bare hands is the kick");
            var lightOpener=EvaMoveTableR64.opener(FISTS,false,afterEvade,cuts);
            that(lightOpener.kind()!=EvaMoveTableR64.KICK,"a left click from standing is never the kick");
            var knifeHeavy=EvaMoveTableR64.opener(KNIFE,true,afterEvade,cuts);var knifeLight=EvaMoveTableR64.opener(KNIFE,false,afterEvade,cuts);
            that(knifeHeavy.kind()==EvaMoveTableR64.KNIFE&&AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(knifeHeavy.kind(),true))==Heavy.KNIFE_HEAVY,"a right click with the knife opens its heavy strike (cuts="+cuts+")");
            that(AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.row(knifeLight.kind(),false))==null,"a left click with the knife opens an ordinary cut (cuts="+cuts+", row "+knifeLight.name()+")");
        }
        // The same knife_slash row is the left-click opener without the cuts and the right-click opener with them.
        that(EvaMoveTableR64.opener(KNIFE,false,false,false).name().equals("knife_slash")&&EvaMoveTableR64.opener(KNIFE,true,false,true).name().equals("knife_slash"),
                "knife_slash is reached by either press: the press, not the row, decides");

        // The old core and the air.
        that(AtFieldCueRulesR66.legacyKnife(1)==Blow.KNIFE_HEAVY,"the old core's reverse grip is its right-click knife strike");
        for(int k:new int[]{0,2,3})that(AtFieldCueRulesR66.legacyKnife(k)==Blow.KNIFE_LIGHT,"old knife clip "+k+" is a left click");
        that(AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.aerial(2))==Heavy.JUMP_SLAM,"the heavy press in the air is the slam after a jump");
        that(AtFieldCueRulesR66.heavy(AtFieldCueRulesR66.aerial(1))==null,"the light press in the air is ordinary");
        that(AtFieldCueRulesR66.aerial(0)==null&&AtFieldCueRulesR66.aerial(6)==null,"no aerial blow, or the landing, is no blow");
    }

    private static void cueChoice()
    {
        that(AtFieldCueRulesR66.choose(false)==Cue.DEPLOY,"a heavy attack that makes the field show is the deploy");
        that(AtFieldCueRulesR66.choose(true)==Cue.HIT,"a heavy attack on a field already showing is the hit, absorbed or not");
        that(AtFieldCueRulesR66.resolve(true,true)==Cue.HIT,"deploy and hit in one tick play the hit only");
        that(AtFieldCueRulesR66.resolve(true,false)==Cue.DEPLOY,"a deploy alone plays");
        that(AtFieldCueRulesR66.resolve(false,true)==Cue.HIT,"a hit alone plays");
        that(AtFieldCueRulesR66.resolve(false,false)==null,"nothing requested plays nothing");
        // The field shows first and the attack lands later: two ticks, deploy then hit.
        Cue first=AtFieldCueRulesR66.resolve(true,false),second=AtFieldCueRulesR66.resolve(false,AtFieldCueRulesR66.choose(true)==Cue.HIT);
        that(first==Cue.DEPLOY&&second==Cue.HIT,"a deploy that comes before the hit plays deploy, then hit");
        that(AtFieldCueRulesR66.SHOWN_TICKS==34,"an Angel's barrier is drawn for 1.7 s after it last took something (AtFieldEffects.HOLD)");
    }

    /** The owner's correction of 2026-11-30: on by hand is heard, off is not, holding is not. */
    private static void switching()
    {
        that(AtFieldCueRulesR66.switched(false,true)==Cue.DEPLOY,"switching the field on by hand plays the deploy");
        that(AtFieldCueRulesR66.switched(true,false)==null,"switching the field off by hand is silent");
        that(AtFieldCueRulesR66.switched(true,true)==null,"holding or refreshing the field is silent");
        that(AtFieldCueRulesR66.switched(false,false)==null,"a field that stays off is silent");
        // Switched on and struck by a heavy attack in the same tick: the hit alone.
        that(AtFieldCueRulesR66.resolve(AtFieldCueRulesR66.switched(false,true)==Cue.DEPLOY,true)==Cue.HIT,"switched on as a heavy attack lands: the hit only");
        that(AtFieldCueRulesR66.resolve(AtFieldCueRulesR66.switched(false,true)==Cue.DEPLOY,false)==Cue.DEPLOY,"switched on with nothing landing: the deploy once");
    }

    private static void dedupe()
    {
        UUID unit=UUID.randomUUID(),angel=UUID.randomUUID(),other=UUID.randomUUID();
        var ledger=new Ledger();
        // One kick: the foot's sweep and the leg's length both meet the field in one tick, and the next tick again.
        var kick=new Attack(unit,Heavy.KICK,7);
        that(ledger.admit(angel,kick,100),"the kick's first contact is a hit");
        that(!ledger.admit(angel,kick,100),"its second sweep in the same tick is the same hit");
        that(!ledger.admit(angel,kick,101),"its contact on the next tick is the same hit");
        that(ledger.admit(other,kick,101),"the same kick meeting another field is that field's hit");
        // The next kick, however soon, is a new heavy attack.
        that(ledger.admit(angel,new Attack(unit,Heavy.KICK,8),103),"the next independent kick sounds again");
        // A knife strike: one instance, many sweeps over its live ticks.
        var knife=new Attack(unit,Heavy.KNIFE_HEAVY,4000);
        that(ledger.admit(angel,knife,200),"the knife's heavy strike meets the field");
        for(long t=200;t<=203;t++)that(!ledger.admit(angel,knife,t),"the knife's sweeps at "+t+" are its one hit");
        // One N2: many parts of one giant (folded to its field) in the blast's tick.
        var n2=new Attack(unit,Heavy.N2,5000);
        that(ledger.admit(angel,n2,5000),"the blast meets the field");
        for(int ray=0;ray<12;ray++)that(!ledger.admit(angel,n2,5000),"the blast's further rays and parts are its one hit");
        that(ledger.admit(other,n2,5000),"the same blast on a second field is that field's hit");
        that(ledger.admit(angel,new Attack(unit,Heavy.N2,5600),5600),"a second N2 sounds again");
        // One slam after a jump: its landing's contacts.
        var slam=new Attack(unit,Heavy.JUMP_SLAM,6000);
        that(ledger.admit(angel,slam,6020)&&!ledger.admit(angel,slam,6020)&&!ledger.admit(angel,slam,6021),"the slam's collision callbacks are one hit");
        // The window: within it one hit, past it a contact is new.
        var probe=new Attack(unit,Heavy.KICK,9);
        int w=AtFieldCueRulesR66.mergeTicks(Heavy.KICK);
        that(ledger.admit(angel,probe,7000)&&!ledger.admit(angel,probe,7000+w)&&ledger.admit(angel,probe,7000+w+w+1),"the window slides with each contact and closes after "+w+" quiet ticks");
        // A kick lasts 4 live ticks and its sweeps stop at the first contact; every window covers a whole attack.
        that(EvaMoveTableR64.get("kick").active()<AtFieldCueRulesR66.mergeTicks(Heavy.KICK),"the kick's live ticks fall in one window");
        for(String knifeRow:new String[]{"knife_slash","knife_reverse"})
            that(EvaMoveTableR64.get(knifeRow).active()<AtFieldCueRulesR66.mergeTicks(Heavy.KNIFE_HEAVY),knifeRow+"'s live ticks fall in one window");
        // Old entries go: a long fight does not grow the ledger without end.
        var big=new Ledger();
        for(int i=0;i<1000;i++)big.admit(UUID.randomUUID(),new Attack(unit,Heavy.KICK,i),i*50L);
        that(big.size()<=300,"the ledger forgets contacts long past ("+big.size()+")");
    }

    /** Ramiel's beam on Unit-00's raised field: the hit on its first contact, once per beam, again for the next beam. */
    private static void ramielBeam()
    {
        UUID ramiel=UUID.randomUUID(),unit00=UUID.randomUUID();
        var ledger=new Ledger();
        var beam=new Attack(ramiel,Heavy.RAMIEL_BEAM,0);
        // Unit-00's field is up (switched on earlier, or by the mission): the beam's first contact is the hit.
        that(AtFieldCueRulesR66.choose(true)==Cue.HIT,"the beam on a raised field is the hit");
        that(ledger.admit(unit00,beam,1000),"the beam's first effective contact sounds");
        int repeats=0;
        for(long t=1001;t<1060;t++)if(ledger.admit(unit00,beam,t))repeats++;
        that(repeats==0,"a beam held on the field for 59 more ticks does not sound again");
        // Ramiel's next beam comes at least its cooldown (90) and charge (50) later: a new hit.
        that(AtFieldCueRulesR66.mergeTicks(Heavy.RAMIEL_BEAM)<90,"the beam's window is shorter than Ramiel's cooldown");
        that(ledger.admit(unit00,beam,1059+90+50),"the next independent beam sounds again");
        // Raised by the mission in the very tick the beam lands: the hit only.
        that(AtFieldCueRulesR66.resolve(true,AtFieldCueRulesR66.choose(true)==Cue.HIT)==Cue.HIT,"deploy and beam in one tick: the hit");
        // Raised well before the beam (the field shows, then the beam lands): deploy, then hit.
        that(AtFieldCueRulesR66.switched(false,true)==Cue.DEPLOY&&AtFieldCueRulesR66.choose(true)==Cue.HIT,"raised before the beam: deploy, later hit");
    }

    /**
     * The sources: nothing plays the old field sound, the two cues go through the one field audio class, and the
     * hand switch-off no longer plays a sound.
     */
    /** Owner 2026-11-30 ("算，要出声"): the first battle's three shoves into Sachiel's field are heavy attacks. */
    private static void firstBattlePry() throws Exception
    {
        UUID unit=UUID.randomUUID(),angel=UUID.randomUUID();
        var ledger=new Ledger();
        for(int beat:new int[]{28,53,75})that(ledger.admit(angel,new Attack(unit,Heavy.FIRST_BATTLE_PRY,beat),1000+beat*3),"shove "+beat+" is its own heavy hit");
        that(AtFieldCueRulesR66.choose(false)==Cue.DEPLOY,"the first shove meets the field as it deploys");
        that(AtFieldCueRulesR66.choose(true)==Cue.HIT,"the next shoves hit the deployed field");
        String director=Files.readString(Path.of("src/main/java/com/projectseele/event/FirstBattleDirector.java"),StandardCharsets.UTF_8);
        that(director.contains("new int[]{28,53,75}")&&director.contains("Heavy.FIRST_BATTLE_PRY")&&director.contains("beat!=28"),"the first battle plays the three shoves through the rules");
    }

    private static void sources() throws Exception
    {
        Path root=Path.of("src/main/java");
        try(var files=Files.walk(root))
        {
            for(Path p:(Iterable<Path>)files.filter(f->f.toString().endsWith(".java"))::iterator)
            {
                String text=Files.readString(p,StandardCharsets.UTF_8);
                that(!text.contains("EVA_AT_PRESSURE.get()"),p+" plays the old field sound directly");
                if(!p.getFileName().toString().equals("AtFieldAudioR66.java"))
                    that(!text.contains("AT_DEPLOY.get()")&&!text.contains("AT_HEAVY_HIT.get()"),p+" plays a field cue outside AtFieldAudioR66");
            }
        }
        String eva=Files.readString(root.resolve("com/projectseele/entity/EvaUnit01Entity.java"),StandardCharsets.UTF_8);
        int toggle=eva.indexOf("public void toggleAtField(ServerPlayer pilot)");
        int end=eva.indexOf("public boolean raiseAtFieldR54()",toggle);
        that(toggle>0&&end>toggle,"toggleAtField is where it was: this check must follow");
        String body=eva.substring(toggle,end);
        that(!body.contains("playSound"),"switching the field off by hand plays no sound");
        that(body.contains("AtFieldAudioR66.switched(this,true,false)"),"switching off goes through the rules");
        int raise=eva.indexOf("public boolean raiseAtFieldR54()");
        that(eva.indexOf("AtFieldAudioR66.switched(this,false,true)",raise)>raise,"switching on plays the deploy through the rules");
    }
}
