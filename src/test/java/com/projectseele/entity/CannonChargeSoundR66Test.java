package com.projectseele.entity;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * R66: the positron cannon charges on its own sound (cannon_charge), no longer on Ramiel's beam_charge, and every
 * other user of beam_charge (Ramiel, the distant battle cue, Sachiel's self-destruct and armour beam, the prototype)
 * keeps it.
 */
public final class CannonChargeSoundR66Test
{
    private static final Path JAVA=Path.of("src/main/java/com/projectseele");
    private static final Path ASSETS=Path.of("src/main/resources/assets/projectseele");
    private static int checked;
    private static void that(boolean ok,String message){if(!ok)throw new AssertionError(message);checked++;}
    private static String read(Path p)throws Exception{return Files.readString(p,StandardCharsets.UTF_8).replace("\r\n","\n");}

    public static void main(String[] args)throws Exception
    {
        String foley=read(JAVA.resolve("entity/EvaActionFoleyR61.java"));
        int at=foley.indexOf("static void cannonCharge(");
        that(at>=0,"EvaActionFoleyR61.cannonCharge exists");
        String cannon=foley.substring(at,foley.indexOf("\n    }\n",at));
        that(cannon.contains("ModSounds.CANNON_CHARGE.get()"),"the cannon charge plays cannon_charge");
        that(cannon.contains("ClientboundStopSoundPacket(ModSounds.CANNON_CHARGE.getId()"),"letting go early stops cannon_charge by its own id");
        that(cannon.contains("CHARGE_CLIP_TICKS/full"),"the charge sound is still fitted to the cannon's charge length");
        that(!foley.contains("BEAM_CHARGE"),"the pilot foley no longer touches beam_charge");

        // The Yashima fixed cannon charges through the same Unit-01 clock: no other cannon path plays a charge.
        String eva=read(JAVA.resolve("entity/EvaUnit01Entity.java"));
        that(eva.contains("EvaActionFoleyR61.cannonCharge(this)"),"Unit-01's charge tick drives the cannon charge sound");
        for(String file:new String[]{"entity/YashimaCannonEntityR52.java","world/PositronAudioR45.java","world/TvYashimaStationR52.java",
                "world/FixedCannonCradleR52.java","item/PositronRifleItem.java"})
        {
            Path p=JAVA.resolve(file);
            if(Files.exists(p))that(!read(p).contains("BEAM_CHARGE"),file+" plays no beam_charge");
        }

        // Ramiel, its distant cue, Sachiel's self-destruct and armour beam, and the prototype keep beam_charge.
        that(read(JAVA.resolve("entity/RamielEntity.java")).contains("ModSounds.BEAM_CHARGE.get()"),"Ramiel's beam charges on beam_charge");
        that(read(JAVA.resolve("client/RamielBattleSoundR54.java")).contains("ModSounds.BEAM_CHARGE.get()"),"the distant Ramiel cue keeps beam_charge");
        String combat=read(JAVA.resolve("entity/CombatFoleyR36.java"));
        int sd=combat.indexOf("selfDestructWarning(");
        that(sd>=0&&combat.substring(sd,combat.indexOf('}',sd)).contains("ModSounds.BEAM_CHARGE.get()"),"the self-destruct countdown keeps beam_charge");
        that(read(JAVA.resolve("entity/SachielEntity.java")).contains("ModSounds.BEAM_CHARGE.get()"),"Sachiel's armour beam keeps beam_charge");
        that(read(JAVA.resolve("entity/EvaPrototypeEntity.java")).contains("ModSounds.BEAM_CHARGE.get()"),"the prototype keeps beam_charge");

        String sounds=read(JAVA.resolve("registry/ModSounds.java"));
        that(sounds.contains("CANNON_CHARGE=registerFixed(\"cannon_charge\""),"cannon_charge is registered");
        that(sounds.contains("BEAM_CHARGE = registerFixed(\"beam_charge\""),"beam_charge stays registered");
        String table=read(ASSETS.resolve("sounds.json"));
        that(table.contains("\"cannon_charge\": {")&&table.contains("\"name\": \"projectseele:cannon_charge\""),"sounds.json has the cannon_charge event");
        that(table.contains("\"subtitle\": \"subtitles.projectseele.cannon_charge\""),"cannon_charge has a subtitle");
        for(String language:new String[]{"en_us","zh_cn"})
            that(read(ASSETS.resolve("lang/"+language+".json")).contains("\"subtitles.projectseele.cannon_charge\""),language+" names the cannon charge subtitle");

        // The clip length the pitch fit assumes is the file's real length.
        var m=Pattern.compile("CHARGE_CLIP_TICKS=(\\d+(?:\\.\\d+)?)").matcher(foley);
        that(m.find(),"CHARGE_CLIP_TICKS is declared");
        float clip=Float.parseFloat(m.group(1));
        Path ogg=ASSETS.resolve("sounds/cannon_charge.ogg");
        that(Files.exists(ogg),"cannon_charge.ogg is installed");
        that(!java.util.Arrays.equals(Files.readAllBytes(ogg),Files.readAllBytes(ASSETS.resolve("sounds/beam_charge.ogg"))),"cannon_charge.ogg is not beam_charge.ogg");
        double seconds=oggSeconds(Files.readAllBytes(ogg));
        that(Math.abs(seconds*20-clip)<=1,"cannon_charge.ogg lasts "+seconds+" s, CHARGE_CLIP_TICKS says "+clip/20+" s");
        System.out.println("R66 cannon charge sound: cannon paths on cannon_charge, Ramiel/self-destruct/prototype on beam_charge ("+checked+" checks) passed");
    }

    /** Length from the last Ogg page's granule position and the Vorbis identification header's sample rate. */
    private static double oggSeconds(byte[] data)
    {
        int last=-1;
        for(int i=0;i+27<data.length;i++)if(data[i]=='O'&&data[i+1]=='g'&&data[i+2]=='g'&&data[i+3]=='S')last=i;
        that(last>=0,"cannon_charge.ogg is an Ogg stream");
        long granule=ByteBuffer.wrap(data,last+6,8).order(ByteOrder.LITTLE_ENDIAN).getLong();
        int id=-1;
        for(int i=0;i+16<data.length;i++)if(data[i]==1&&data[i+1]=='v'&&data[i+2]=='o'&&data[i+3]=='r'&&data[i+4]=='b'&&data[i+5]=='i'&&data[i+6]=='s'){id=i;break;}
        that(id>=0,"cannon_charge.ogg is Vorbis");
        int rate=ByteBuffer.wrap(data,id+12,4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        that(rate==48000,"cannon_charge.ogg is 48 kHz");
        return granule/(double)rate;
    }
}
