package com.projectseele.client.render;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** The R66 pylon clamp shoes: three on each of the six TV shoulder housings, each riding a housing that exists for
 * its Unit and side, wound outward, and, once its bite has let go, nowhere below the housing plate (which clears the
 * fixed supports on its way out; the housing's outboard travel begins at an opening of 0.23). Contact and clearance against the private EVA meshes are checked by fable-review/tools/fr_clamp_check.py. */
public final class PylonClampsR66Test
{
    private static int checks;
    private static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    private static JsonObject read(String path)throws Exception
    {
        try(InputStream in=PylonClampsR66Test.class.getClassLoader().getResourceAsStream(path))
        {
            check(in!=null,"Missing "+path);
            return JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
    public static void main(String[] args)throws Exception
    {
        var clamps=read("assets/projectseele/"+TvPylonClampsR66.SOURCE);
        var housings=read("assets/projectseele/mesh/tv_shoulder_shells_r44.json");
        check(clamps.get("stride").getAsInt()==6&&clamps.get("frame").getAsString().equals(housings.get("frame").getAsString()),"Clamps not in the housings' frame");
        Map<String,int[]> housing=new HashMap<>();
        for(var e:housings.getAsJsonArray("components"))
        {
            var c=e.getAsJsonObject();
            if(c.get("motion").getAsString().equals("translation_only_with_exact_facet_pad"))
                housing.put(c.get("part").getAsString(),new int[]{c.get("variant").getAsInt(),c.get("side").getAsInt()});
        }
        Map<String,Set<String>> kinds=new HashMap<>();
        var parts=clamps.getAsJsonObject("parts");
        for(var e:clamps.getAsJsonArray("components"))
        {
            var c=e.getAsJsonObject();
            String part=c.get("part").getAsString(),shell=c.get("shell").getAsString();
            int variant=c.get("variant").getAsInt(),side=c.get("side").getAsInt();
            var h=housing.get(shell);
            check(h!=null&&h[0]==variant&&h[1]==side,part+" rides no housing of its own Unit and side");
            var s=c.getAsJsonArray("stroke");
            double sx=s.get(0).getAsDouble(),sy=s.get(1).getAsDouble(),sz=s.get(2).getAsDouble();
            check(Math.abs(Math.sqrt(sx*sx+sy*sy+sz*sz)-1)<1e-6,part+" stroke not a unit vector");
            double metres=c.get("stroke_m").getAsDouble();
            var iv=c.getAsJsonArray("stroke_interval");
            check(metres>0&&metres<=1&&iv.get(0).getAsDouble()==0&&iv.get(1).getAsDouble()>0&&iv.get(1).getAsDouble()<=.23,part+" still bites when the housing starts outboard");
            kinds.computeIfAbsent(shell,k->new HashSet<>()).add(part.substring(part.lastIndexOf('_')+1));
            var a=parts.getAsJsonArray(part);
            check(a!=null&&a.size()>0&&a.size()%18==0,part+" is not whole RGB triangles");
            double volume=0,minY=Double.MAX_VALUE,maxAbsX=0,minAbsX=Double.MAX_VALUE;
            for(int i=0;i<a.size();i+=18)
            {
                double[][] p=new double[3][3];
                for(int k=0;k<3;k++)
                {
                    for(int j=0;j<3;j++)p[k][j]=a.get(i+k*6+j).getAsDouble();
                    for(int j=3;j<6;j++){int rgb=a.get(i+k*6+j).getAsInt();check(rgb>=0&&rgb<=255,part+" colour out of range");}
                    minY=Math.min(minY,p[k][1]);maxAbsX=Math.max(maxAbsX,Math.abs(p[k][0]));minAbsX=Math.min(minAbsX,Math.abs(p[k][0]));
                    check(Math.signum(p[k][0])==side,part+" crosses to the other shoulder");
                }
                volume+=(p[0][1]*p[1][2]-p[0][2]*p[1][1])*p[2][0]+(p[0][2]*p[1][0]-p[0][0]*p[1][2])*p[2][1]+(p[0][0]*p[1][1]-p[0][1]*p[1][0])*p[2][2];
            }
            check(volume/6>.05,part+" is not wound outward (it would be lit from inside)");
            // A shoe that bites downward (the front latch on the pylon's nose) sits lower while closed and is lifted by
            // its stroke before the housing moves outboard.
            check(minY-sy*metres>=53.05,part+" reaches below the housing plate and would strike the fixed supports");
            check(minAbsX>=5.0&&maxAbsX<=7.3,part+" leaves the gap between the head and the housing plate");
        }
        check(kinds.size()==6,"Not every housing has its shoes");
        for(var k:kinds.values())check(k.equals(Set.of("outer","back","front")),"A housing lacks a shoe: "+k);
        System.out.println("R66 pylon clamps PASS checks="+checks+"; contact against the Units: fr_clamp_check.py");
    }
}
