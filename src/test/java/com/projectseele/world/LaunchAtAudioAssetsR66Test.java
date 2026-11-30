package com.projectseele.world;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.projectseele.combat.AtFieldCueRulesR66;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * R66: the eight owner-selected cues are in the jar as handed over (the handoff manifest's SHA-256), each with its
 * sound event, a reach the server and the client agree on, a level no louder than the master and a subtitle in both
 * languages; and the launch and field code play them through their one entry each.
 */
public final class LaunchAtAudioAssetsR66Test
{
    private static int checked;
    private static void that(boolean ok,String message){if(!ok)throw new AssertionError(message);checked++;}

    /** Event, file and SHA-256 from R66_Launch_AT_Audio_Claude_20261130/manifest.json. */
    private static final Map<String,String[]> FILES=new LinkedHashMap<>();
    static
    {
        FILES.put("launch_catapult",new String[]{"launch/launch_catapult_b","9334a0b8b345aed6f27b772a96cafa858be71a3b226f8686828e482d19b5326e"});
        FILES.put("launch_hatch_slide",new String[]{"launch/launch_hatch_slide_c","662ae465d823efd365b996b5ecbea7dd28a1079c6521635bfa590cdbd3e85c3d"});
        FILES.put("launch_rail_extend",new String[]{"launch/launch_rail_extend_c","d3eef3226d24157a2cb0287cdd3f81bb0c23dd6c317ff1ed571c7f30fdd88ee6"});
        FILES.put("launch_rush",new String[]{"launch/launch_rush_b","40f811c3f6364f502e45cb123e3ca38fd2f717850dcfb7ddf3b97ae81ef60d8b"});
        FILES.put("launch_stop",new String[]{"launch/launch_stop_b","89f020ddc44924cb2235213f11471d7570899df35b4667ab7846beaa60453dd1"});
        FILES.put("launch_restraint_release",new String[]{"launch/launch_restraint_release_b","dc42cdac6799e40b8b3b90ce05cd570efdea493ac2d729129b509c51b24dc4c7"});
        FILES.put("at_deploy",new String[]{"at/eva_at_pressure_v5_c","2185fc603d5b971d8609277e7e291f3b3cc551ee43538746336106dc251f0217"});
        FILES.put("at_heavy_hit",new String[]{"at/eva_at_pressure_v5_b","c0dc044137b4f37821b61385f392232ecd5477ae24f248a73a28b38c665848c4"});
    }

    public static void main(String[] args) throws Exception
    {
        Path assets=Path.of("src/main/resources/assets/projectseele");
        JsonObject sounds=JsonParser.parseString(Files.readString(assets.resolve("sounds.json"),StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject en=JsonParser.parseString(Files.readString(assets.resolve("lang/en_us.json"),StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject zh=JsonParser.parseString(Files.readString(assets.resolve("lang/zh_cn.json"),StandardCharsets.UTF_8)).getAsJsonObject();
        var reach=new LinkedHashMap<String,Integer>();
        for(var cue:LaunchAudioR66.Cue.values())reach.put(cue.event,cue.reach);
        reach.put("at_deploy",AtFieldCueRulesR66.DEPLOY_REACH);
        reach.put("at_heavy_hit",AtFieldCueRulesR66.HIT_REACH);
        that(reach.keySet().equals(FILES.keySet()),"the six launch events and the two field events, by the handoff's names: "+reach.keySet());
        for(var e:FILES.entrySet())
        {
            String event=e.getKey(),file=e.getValue()[0],sha=e.getValue()[1];
            that(sounds.has(event),event+" is in sounds.json");
            var entry=sounds.getAsJsonObject(event);
            var list=entry.getAsJsonArray("sounds");
            that(list.size()==1,event+" plays its one chosen file");
            var sound=list.get(0).getAsJsonObject();
            that(sound.get("name").getAsString().equals("projectseele:"+file),event+" plays "+file);
            that(sound.get("attenuation_distance").getAsInt()==reach.get(event),event+": the server sends it as far as the client hears it ("+reach.get(event)+")");
            float volume=sound.has("volume")?sound.get("volume").getAsFloat():1F;
            that(volume>0&&volume<=1,event+": its level comes from the event volume, never above the master");
            that(!sound.has("pitch"),event+": the master's pitch is kept");
            String subtitle=entry.get("subtitle").getAsString();
            that(subtitle.equals("subtitles.projectseele."+event),event+" has its own subtitle");
            that(en.has(subtitle)&&zh.has(subtitle),event+"'s subtitle is in both languages");
            Path ogg=assets.resolve("sounds/"+file+".ogg");
            that(Files.isRegularFile(ogg),ogg+" exists");
            String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(ogg)));
            that(actual.equals(sha),ogg+" is the handed-over master, unchanged ("+actual+")");
        }
        String assetsDoc=Files.readString(Path.of("docs/ASSETS.md"),StandardCharsets.UTF_8);
        for(var e:FILES.values())that(assetsDoc.contains(e[1]),"docs/ASSETS.md registers "+e[0]+" by its SHA-256");

        // Each cue has one entry point: the launch's in LaunchAudioR66, the field's in AtFieldAudioR66.
        Path root=Path.of("src/main/java");
        try(var files=Files.walk(root))
        {
            for(Path p:(Iterable<Path>)files.filter(f->f.toString().endsWith(".java"))::iterator)
            {
                String text=Files.readString(p,StandardCharsets.UTF_8);
                if(!p.getFileName().toString().equals("LaunchAudioR66.java"))
                    that(!text.contains("ModSounds.LAUNCH.get("),p+" plays a launch cue outside LaunchAudioR66");
                // The old catapult layers are gone from the launch start.
                if(p.getFileName().toString().equals("NervLaunchFeedbackR53.java")||p.getFileName().toString().equals("FacilityAudioR21.java"))
                    that(!text.contains("\"facility_catapult\"")&&!text.contains("\"facility_hydraulic_launch\"")&&!text.contains("LAUNCH_ELECTRIC_BURST_R53"),p+" still layers the old catapult");
            }
        }
        String feedback=Files.readString(root.resolve("com/projectseele/world/NervLaunchFeedbackR53.java"),StandardCharsets.UTF_8);
        that(feedback.contains("LaunchAudioR66.Cue.CATAPULT"),"the rack launch's first committed step plays the catapult cue");
        String runtime=Files.readString(root.resolve("com/projectseele/world/NervRouteRuntimeR52.java"),StandardCharsets.UTF_8);
        that(runtime.contains("LaunchAudioR66.ascent("),"the rack launch's steps give the rush and the stop");
        String owner=Files.readString(root.resolve("com/projectseele/world/NervAssemblyOwnerR52.java"),StandardCharsets.UTF_8);
        that(owner.contains("LaunchAudioR66.Cue.HATCH_SLIDE")&&owner.contains("LaunchAudioR66.Cue.RESTRAINT_RELEASE"),"the outlet hatch and the shoulder jaws give their cues");
        that(LaunchAudioR66.MOUTH_BELOW_STOP>0&&LaunchAudioR66.MOUTH_BELOW_STOP<8,"the rush begins as the head reaches the road, just under the stopped feet");
        System.out.println("R66 launch and field audio assets: eight masters unchanged, events, reach, levels, subtitles, entry points ("+checked+" checks) passed");
    }
}
