package com.projectseele.client;

import com.projectseele.ProjectSeele;
import java.io.*;
import java.nio.FloatBuffer;
import java.util.zip.GZIPInputStream;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.BufferUtils;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.opengl.GL33C.*;

/** Reads the same 100 registered cargo frames as the mechanical lift. The DH database stays intact. */
@Mod.EventBusSubscriber(modid="projectseele",value=Dist.CLIENT)
public final class CitySkylineR66 {
    private static final int COUNT=100, STRIDE=16;
    private static final int MIN_X=-312, MIN_Z=0, WIDTH=608, HEIGHT=560;
    private static final short[] columnRoof=new short[WIDTH*HEIGHT];
    // R66 far towers (FarTowersR66): each footprint column's tower (+1) and surveyed roof, and what DH's data last
    // showed there (written on DH's threads).
    private static final short[] columnOwner=new short[WIDTH*HEIGHT], columnTop=new short[WIDTH*HEIGHT];
    private static final byte[] seen=new byte[WIDTH*HEIGHT];
    private static final int[][] tallColumns=new int[COUNT][];
    /** Each tower's footprint (min x, min z, max x, max z, inclusive) and the surveyed top cut out of DH above it. */
    private static final int[][] footprints=new int[COUNT][];
    private static int cityMinX=Integer.MAX_VALUE, cityMinZ=Integer.MAX_VALUE, cityMaxX=Integer.MIN_VALUE, cityMaxZ=Integer.MIN_VALUE;
    /** Towers DH draws itself; read on DH's threads. Until the first decision every tower is cut out (as before). */
    private static volatile boolean[] dhDraws=new boolean[COUNT];
    private static final long[] dhSince=new long[COUNT];
    /** When DH last read one of each tower's columns into its picture uncut (written on DH's threads). */
    private static final long[] lastUncut=new long[COUNT];
    private static boolean rebuildPending, refreshAsked;
    private static long lastRebuild;
    private static int lastFarState=-1;
    private static final int[][] specs=new int[COUNT][8];
    private static byte[] survey;
    private static volatile ClientLevel bound;
    private static volatile boolean unavailable;
    private static int program, vao, vbo, instances, sampler, colourFbo, colourTexture, screenW, screenH, composite, query;
    private static boolean captured, queryPending;
    private static long lastQuery = -1;
    private static final int[] firstQuad=new int[COUNT], quadCount=new int[COUNT];
    private static volatile long filtered;
    private static float lastReview=-5;
    private static final boolean REVIEW=Boolean.getBoolean("projectseele.citySkylineReviewR66");
    private static CityRoofBeaconsR66 beacons;
    private static boolean beaconFailed;
    private static int beaconProgram, beaconVao, beaconVbo;
    private static final int[] district=new int[COUNT];
    private static final float[] beaconLevels=new float[COUNT], windowLevels=new float[COUNT];
    private static int dark, lastDark;

    /** Called on the game thread, only for a server-authorised saved city. */
    static void bind(ClientLevel level, boolean enabled) {
        if ((!enabled && bound==null) || enabled && bound==level || unavailable) return;
        try {
            if(enabled && survey==null) {
                if(CitySkylineR66.class.getResource("/assets/projectseele/city/city_shells_r66.bin.gz")==null) {
                    unavailable=true;
                    return;
                }
                loadSurvey();
            }
            lastDh=null; lastWorld=null;
            bound=enabled?level:null;
            dhDraws=new boolean[COUNT]; rebuildPending=false; refreshAsked=false; java.util.Arrays.fill(settled,false); lastFarState=-1; java.util.Arrays.fill(seen,FarTowersR66.UNSEEN);
            // Old rendered sections may predate the authoritative login snapshot.
            if (level!=null) {lastRebuild=net.minecraft.Util.getMillis();YashimaBlackoutR64.rebuildFarView();}
        } catch(IOException failure) {
            unavailable=true; bound=null; ProjectSeele.LOGGER.warn("Cannot load surveyed Tokyo-3 skyline",failure);
        }
    }
    private static void loadSurvey() throws IOException {
        try (var raw=CitySkylineR66.class.getResourceAsStream("/assets/projectseele/city/city_shells_r66.bin.gz")) {
            if(raw==null)throw new IOException("Missing Tokyo-3 surveyed shell");
            try(var zip=new GZIPInputStream(raw)){ survey=zip.readAllBytes(); }
        }
        try(var in=new DataInputStream(new ByteArrayInputStream(survey))) {
            if(in.readInt()!=0x54333636 || in.readUnsignedShort()!=COUNT)throw new IOException("Skyline header");
            for(int i=0;i<COUNT;i++){
                int[] s=specs[i];for(int k=0;k<8;k++)s[k]=in.readShort();
                int n=in.readInt();if(n<=0||n>100000)throw new IOException("Invalid skyline surface count");
                firstQuad[i]=instances;quadCount[i]=n;instances+=n;int roof=0;
                java.util.List<int[]> roofs=new java.util.ArrayList<>();
                for(int q=0;q<n;q++){
                    int face=in.readUnsignedByte(),plane=in.readShort(),u=in.readShort(),w=in.readShort(),length=in.readUnsignedByte(),height=in.readUnsignedByte();
                    in.skipNBytes(4);
                    if(face==4){roof=Math.max(roof,plane);roofs.add(new int[]{plane,u,w,length,height});}
                }
                for(int x=s[0]+s[4];x<=s[0]+s[5];x++)for(int z=s[2]+s[6];z<=s[2]+s[7];z++){
                    int k=(z-MIN_Z)*WIDTH+x-MIN_X;
                    if(x<MIN_X||z<MIN_Z||x>=MIN_X+WIDTH||z>=MIN_Z+HEIGHT||columnRoof[k]!=0)throw new IOException("Unexpected skyline footprint");
                    columnRoof[k]=(short)(s[1]+roof);
                    columnOwner[k]=(short)(i+1);
                }
                for(int[] r:roofs)for(int a=0;a<r[3];a++)for(int b=0;b<r[4];b++){
                    int x=s[0]+r[1]+a,z=s[2]+r[2]+b;
                    if(x<MIN_X||z<MIN_Z||x>=MIN_X+WIDTH||z>=MIN_Z+HEIGHT)continue;
                    int k=(z-MIN_Z)*WIDTH+x-MIN_X;
                    if(columnOwner[k]==i+1)columnTop[k]=(short)Math.max(columnTop[k],s[1]+r[0]);
                }
                java.util.List<Integer> tall=new java.util.ArrayList<>();
                for(int x=s[0]+s[4];x<=s[0]+s[5];x++)for(int z=s[2]+s[6];z<=s[2]+s[7];z++){
                    int k=(z-MIN_Z)*WIDTH+x-MIN_X;
                    if(columnTop[k]-FarTowersR66.STREET>=FarTowersR66.TALL)tall.add(k);
                }
                tallColumns[i]=tall.stream().mapToInt(Integer::intValue).toArray();
                footprints[i]=new int[]{s[0]+s[4],s[2]+s[6],s[0]+s[5],s[2]+s[7],s[1]+roof};
                cityMinX=Math.min(cityMinX,s[0]+s[4]);cityMinZ=Math.min(cityMinZ,s[2]+s[6]);
                cityMaxX=Math.max(cityMaxX,s[0]+s[5]);cityMaxZ=Math.max(cityMaxZ,s[2]+s[7]);
            }
            if(in.read()!=-1 || instances>1000000)throw new IOException("Invalid skyline survey length");
        }
        for(int i=0;i<COUNT;i++)district[i]=CityLightWavesR65.district(specs[i][0],specs[i][2]);
        try {
            beacons=CityRoofBeaconsR66.plan(survey);
            int towers=0;for(int i=0;i<COUNT;i++)if(beacons.lit[i])towers++;
            ProjectSeele.LOGGER.info("Tokyo-3 roof beacons R66: {} lights on {} towers",beacons.count,towers);
        } catch(IOException | RuntimeException failure) {
            beaconFailed=true;ProjectSeele.LOGGER.warn("Cannot place Tokyo-3 roof beacons",failure);
        }
    }
    static boolean beaconsShown(ClientLevel level){return level!=null && level==bound && beacons!=null && !beaconFailed && !unavailable;}
    @SubscribeEvent public static void alert(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        lastDark=dark;dark=CityRoofBeaconsR66.stepDark(dark,ClientAlarmState.isActive());
        if(dark!=lastDark && (dark==CityRoofBeaconsR66.DARK_STEPS || dark==0))
            ProjectSeele.LOGGER.info(dark==0?"Tokyo-3 windows lit again after the alert":"Tokyo-3 windows dark for the Angel alert");
        decideFarTowers();findBodies();
        CityShellsDhR66.tick(unavailable?null:bound,survey,COUNT);
    }
    private static long renderFrames;
    private static final float[] dhWindowLevels=new float[COUNT];
    /** Distant Horizons is about to draw the shells (CityShellsDhR66): each tower's place and lights this frame. */
    /** Where a tower's shell is wanted: DH's shells by FarTowersR66.pastNative, the flat ones by the old square. */
    private static boolean shellRange(int[] s,double x,double z,boolean dhShells,int chunks){
        if(dhShells)return FarTowersR66.pastNative(x,z,s[0]+s[4],s[2]+s[6],s[0]+s[5]+1,s[2]+s[7]+1,chunks*16D);
        return Math.max(Math.abs(s[0]-x),Math.abs(s[2]-z))>=Math.max(32,(chunks-2)*16);
    }
    private static final boolean[] contraptions=new boolean[COUNT];
    private static final float[] lightOffsets=new float[COUNT];
    private static final int[][] centres=new int[COUNT][];
    /** Once a client tick while towers travel: which of them have their contraption here (CityBodiesR66). */
    private static void findBodies(){
        ClientLevel world=bound;
        if(world==null||survey==null||world!=Minecraft.getInstance().level)return;
        float[] shown=CityNightLightsR65.skylineOffsets(world,world.getGameTime());
        boolean travelling=false;
        if(shown!=null)for(float f:shown)travelling|=f>0F&&f<.9999F;
        if(!travelling)return;
        for(int i=0;i<COUNT;i++)if(centres[i]==null)centres[i]=new int[]{specs[i][0],specs[i][2]};
        CityBodiesR66.find(world,centres,contraptions);
    }
    /** The towers' offsets for their window points and beacons: a travelling tower without a body shows no light. */
    static float[] lightOffsets(float[] shown,double x,double z){
        if(survey==null||bound==null)return shown;
        boolean dhShells=CityShellsDhR66.drawing();
        int chunks=Minecraft.getInstance().options.getEffectiveRenderDistance();
        for(int i=0;i<COUNT;i++)lightOffsets[i]=CityBodiesR66.lights(shown[i],shellRange(specs[i],x,z,dhShells,chunks),contraptions[i]);
        return lightOffsets;
    }
    /** A tower's street-level middle (CityLiftSoundR66), or null before the survey is read. */
    static double[] towerMiddle(int i){
        int[] s=specs[i];
        return survey==null?null:new double[]{s[0]+(s[4]+s[5]+1)*.5,FarTowersR66.STREET,s[2]+(s[6]+s[7]+1)*.5};
    }
    static void dhShellFrame(){
        if(!CityShellsDhR66.newFrame(renderFrames))return;
        var mc=Minecraft.getInstance();ClientLevel world=bound;
        float[] offsets=world==null||mc.level!=world||survey==null?null:CityNightLightsR65.skylineOffsets(world,world.getGameTime()+mc.getFrameTime());
        var eye=mc.gameRenderer.getMainCamera().getPosition();
        if(offsets==null||eye.y<58||Math.abs(eye.x-30)>4000||Math.abs(eye.z-220)>4000){CityShellsDhR66.hideAll();return;}
        float partial=mc.getFrameTime();
        int chunks=mc.options.getEffectiveRenderDistance();
        float night=windowNight(world,partial);
        float[] power=CityLightWavesR65.lightLevels();
        CityRoofBeaconsR66.windowLevels(dhWindowLevels,alertDark(partial));
        boolean[] dh=dhDraws;long now=net.minecraft.Util.getMillis();
        for(int i=0;i<COUNT;i++){
            int[] s=specs[i];float f=offsets[i];
            boolean active=f>=0 && f<.9999F && shellRange(s,eye.x,eye.z,true,chunks) && shellWanted(dh,i,now);
            CityShellsDhR66.apply(i,active,s[1]+(s[3]-s[1])*(double)Math.max(0F,f),night*power[district[i]]*dhWindowLevels[i]>.5F);
        }
    }
    private static boolean farTowersFromDh(){
        try{return com.projectseele.config.SeeleConfig.FAR_TOWERS_FROM_DH.get();}catch(IllegalStateException notLoaded){return true;}
    }
    /**
     * Owner 2026-12-02: far city towers far off the colour of the near ones. A shell is drawn over the finished
     * picture in a flat palette, past the shader pack's light; DH draws a tower with the pack's light like the near
     * ones. So at rest DH draws every tower it holds standing, and shells stand in only for the special states and
     * for towers DH lacks (FarTowersR66). Each change has DH build its far sections again, at most every 3 s.
     */
    private static void decideFarTowers(){
        ClientLevel world=bound;
        if(world==null||survey==null||unavailable)return;
        long now=net.minecraft.Util.getMillis();
        float[] shown=CityNightLightsR65.skylineOffsets(world,world.getGameTime());
        // 12-09: the alert darkens the far windows, which are lit only from dusk on. By day DH keeps drawing the
        // standing towers through an alert, in the shader pack's light like the near ones.
        boolean alert=(ClientAlarmState.isActive()||dark!=0) && windowNight(world,1F)>0F;
        boolean special=alert||TvYashimaNightClientR54.night(world)||CityLightWavesR65.restoring(world);
        boolean leaving=CityNightLightsR65.leaving();
        boolean rest=FarTowersR66.atRest(shown,special||leaving), enabled=farTowersFromDh();
        boolean[] current=dhDraws, next=new boolean[COUNT];
        boolean changed=false;int drawn=0;StringBuilder lacking=new StringBuilder();
        for(int i=0;i<COUNT;i++){
            boolean absent=tallColumns[i]!=null && FarTowersR66.absent(seen,tallColumns[i]);
            if(absent && lacking.length()<120)lacking.append(lacking.length()==0?"":",").append(i);
            next[i]=FarTowersR66.dhDraws(enabled,rest,absent);
            if(next[i])drawn++;
            if(next[i]!=current[i]){changed=true;if(next[i])dhSince[i]=now;}
        }
        // Towers near the eye have no shell drawn, so their take-back is followed here too.
        for(int i=0;i<COUNT;i++)shellWanted(dhDraws,i,now);
        // 12-09: in a single-player world DH is handed the server's standing towers instead of waiting for a visit.
        if(!rest)refreshAsked=false;
        else if(enabled && !refreshAsked){
            java.util.List<int[]> lack=new java.util.ArrayList<>();
            for(int i=0;i<COUNT;i++)if(tallColumns[i]!=null && FarTowersR66.absent(seen,tallColumns[i])){int[] s=specs[i];lack.add(new int[]{s[0]+s[4],s[2]+s[6],s[0]+s[5],s[2]+s[7]});}
            if(!lack.isEmpty())refreshAsked=true;
            if(!lack.isEmpty() && !CityDhRefreshR66.request(world,lack.toArray(new int[0][])))ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: no server chunks to hand to Distant Horizons; shells stand in until the city is near");
        }
        int state=(rest?1:0)|(enabled?2:0);
        if(changed || state!=lastFarState){
            if(changed){dhDraws=next;rebuildPending=true;}
            lastFarState=state;
            ProjectSeele.LOGGER.info("Tokyo-3 far towers R66: Distant Horizons draws {} of {}, shells {} (switch {}, city at rest {}{}, DH lacks the standing tower: [{}])",
                    drawn,COUNT,COUNT-drawn,enabled?"on":"off",rest,rest?"":" - "+(shown==null?"no city state":special?"alert/Yashima":leaving?"about to lower":"towers moving"),lacking);
        }
        // After a rise DH reads the standing towers back over minutes, a few at a time. Their shells stand meanwhile,
        // so those rebuilds wait for each other; a city that starts to move is cut out at once.
        if(rebuildPending && now-lastRebuild>=(rest && drawn<COUNT?FarTowersR66.TAKE_BACK_MILLIS:3000)){rebuildPending=false;lastRebuild=now;YashimaBlackoutR64.rebuildFarView(MIN_X,MIN_Z,MIN_X+WIDTH,MIN_Z+HEIGHT);}
    }
    /** How far the far towers' windows are lit by the time of day, 0 by day to 1 at night (the Yashima night is night). */
    private static float windowNight(ClientLevel world,float partial){
        float day=TvYashimaNightClientR54.night(world)?0:world.getSkyDarken(partial);
        float t=Math.max(0F,Math.min(1F,(day-.02F)/.88F));
        return 1F-t*t*(3F-2F*t);
    }
    /** Towers DH has taken back for good since it last began to draw them; no shell again until DH stops. */
    private static final boolean[] settled=new boolean[COUNT];
    private static boolean shellWanted(boolean[] dh,int i,long now){
        boolean shell=FarTowersR66.shell(dh[i],settled[i],dhSince[i],lastRebuild,lastUncut[i],now);
        settled[i]=dh[i]&&!shell;
        return shell;
    }
    /** The alert's window darkness this frame, 0 lit to 1 out (also for CityNightLightsR65's far window points). */
    static float alertDark(float partial){return (lastDark+(dark-lastDark)*partial)/CityRoofBeaconsR66.DARK_STEPS;}
    /** A transient DH meshing input for an authored shaft. No geometry or database outside it changes. */
    public static LongArrayList surveyColumn(Object dhLevel,Object idMap,int x,int z,LongArrayList original) {
        ClientLevel world=bound;
        if(world==null || original==null) return original;
        boolean inGrid=x>=MIN_X && z>=MIN_Z && x<MIN_X+WIDTH && z<MIN_Z+HEIGHT;
        int k=inGrid?(z-MIN_Z)*WIDTH+x-MIN_X:-1;
        // Owner 12-10: rows of white bars over the lowered city in the far view, gone up close. Past DH's nearest ring
        // a column stands for width x width blocks from (x, z), merged keeping any block over air, so a column whose
        // corner lay just west or north of a footprint still held that tower's facade at full height. Every tower a
        // column touches counts now, not only the one under its corner.
        int width=x<=cityMaxX && z<=cityMaxZ && x>cityMinX-FarTowersR66.WIDEST && z>cityMinZ-FarTowersR66.WIDEST?columnWidth(idMap):1;
        boolean tower=width==1?k>=0 && columnRoof[k]!=0:touchesTower(x,z,width);
        if(!tower)
            return !inGrid && FarLidsR66.near(x,z) && dimensionMatches(dhLevel,world)?FarLidsR66.cover(idMap,x,z,original,world.getMinBuildHeight()):original;
        if(!dimensionMatches(dhLevel,world))return original;
        int min=world.getMinBuildHeight();
        if(k>=0 && columnTop[k]-FarTowersR66.STREET>=FarTowersR66.TALL)
            seen[k]=FarTowersR66.observe(FarTowersR66.solidTop(original,world.getMaxBuildHeight()-min),columnTop[k]-min);
        boolean[] dh=dhDraws;long now=net.minecraft.Util.getMillis();int top=0;
        if(width==1){
            int owner=columnOwner[k]-1;
            if(owner>=0 && dh[owner]){lastUncut[owner]=now;return original;}
            top=columnRoof[k];
        } else for(int i=0;i<COUNT;i++){
            int[] f=footprints[i];
            if(f==null || !FarTowersR66.touches(x,z,width,f[0],f[1],f[2],f[3]))continue;
            if(dh[i])lastUncut[i]=now; else top=Math.max(top,f[4]);
        }
        if(top==0)return original;
        int low=FarTowersR66.STREET-min, high=top-min;
        LongArrayList visible=null;
        // DH 2.3.4 FullDataPointUtil: [ID:32 | height:12 | relative bottom:12 | light:8].
        for(int i=0;i<original.size();i++){
            long p=original.getLong(i);int bottom=(int)(p>>>44)&4095, end=bottom+((int)(p>>>32)&4095);
            if(end<=low || bottom>=high){if(visible!=null)visible.add(p);continue;}
            if(visible==null){visible=new LongArrayList(original.size()+1);for(int j=0;j<i;j++)visible.add(original.getLong(j));}
            if(end>high) visible.add(segment(p,high,end-high));
            if(bottom<low) visible.add(segment(p,bottom,low-bottom));
        }
        if(visible==null)return original;
        if(REVIEW)filtered++;
        return visible;
    }
    private static boolean touchesTower(int x,int z,int width){
        if(!FarTowersR66.touches(x,z,width,cityMinX,cityMinZ,cityMaxX,cityMaxZ))return false;
        for(int[] f:footprints)if(f!=null && FarTowersR66.touches(x,z,width,f[0],f[1],f[2],f[3]))return true;
        return false;
    }
    private static volatile Class<?> idMapType;
    private static volatile java.lang.reflect.Method idMapPos;
    private static boolean widthUnreadable;
    /** How many blocks across the DH column being meshed stands for, from its id map's section (FullDataPointIdMap.getPos). */
    private static int columnWidth(Object idMap){
        if(idMap==null || widthUnreadable)return 1;
        try{
            java.lang.reflect.Method pos=idMapPos;
            if(pos==null || idMapType!=idMap.getClass()){pos=idMap.getClass().getMethod("getPos");idMapPos=pos;idMapType=idMap.getClass();}
            return FarTowersR66.columnWidth(((Number)pos.invoke(idMap)).longValue());
        }catch(ReflectiveOperationException | RuntimeException failure){
            widthUnreadable=true;
            ProjectSeele.LOGGER.warn("Tokyo-3 far towers R66: cannot read the detail of Distant Horizons' columns; coarse columns keep the tower edges",failure);
            return 1;
        }
    }
    private static long segment(long p,int bottom,int height){return (p & 0xff000000ffffffffL)|((long)height<<32)|((long)bottom<<44);}
    private static volatile Object lastDh,lastWorld;
    private static boolean dimensionMatches(Object dh,ClientLevel world){
        if(dh==lastDh && world==lastWorld)return true;
        try{
            Object wrapper=dh.getClass().getMethod("getLevelWrapper").invoke(dh);
            Object nativeLevel=wrapper.getClass().getMethod("getWrappedMcObject").invoke(wrapper);
            // In an integrated world DH's combined server/client level returns the
            // ServerLevel for each dimension. Its client wrapper aliases the current view
            // even for the Nether, so qualify the actual source's dimension here.
            if(nativeLevel!=world && !(nativeLevel instanceof net.minecraft.server.level.ServerLevel server
                    && server.dimension().equals(world.dimension())))return false;
            lastDh=dh;lastWorld=world;return true;
        }catch(ReflectiveOperationException e){return false;}
    }
    private static void initialize() throws IOException {
        FloatBuffer values=BufferUtils.createFloatBuffer(Math.multiplyExact(instances,STRIDE));
        try(var in=new DataInputStream(new ByteArrayInputStream(survey))) {
            in.skipNBytes(6);
            for(int i=0;i<COUNT;i++) {
                int[] s=specs[i];in.skipNBytes(16);int n=in.readInt();
                for(int j=0;j<n;j++){
                    int face=in.readUnsignedByte(),plane=in.readShort(),u=in.readShort(),w=in.readShort(),length=in.readUnsignedByte(),height=in.readUnsignedByte();
                    values.put(s[0]).put(s[1]).put(s[2]).put(s[3]-s[1]);
                    values.put(face).put(plane).put(u).put(w);
                    values.put(length).put(height).put(i).put(CityLightWavesR65.district(s[0],s[2]));
                    values.put(in.readUnsignedByte()/255F).put(in.readUnsignedByte()/255F).put(in.readUnsignedByte()/255F).put(in.readUnsignedByte());
                }
            }
        }
        program=CityNightLightsR65.link("city_skyline_r66.vsh","city_skyline_r66.fsh");
        vao=glGenVertexArrays();glBindVertexArray(vao);vbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,vbo);
        glBufferData(GL_ARRAY_BUFFER,values.flip(),GL_STATIC_DRAW);
        for(int i=0;i<4;i++){glEnableVertexAttribArray(i);glVertexAttribPointer(i,4,GL_FLOAT,false,STRIDE*4,16L*i);glVertexAttribDivisor(i,1);}
        sampler=glGenSamplers();glSamplerParameteri(sampler,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glSamplerParameteri(sampler,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
    }
    private static int uniform(String name){return glGetUniformLocation(program,name);}
    private static int shellDepth, nativeCopy;

    /** City shells need a writable depth buffer of their own. Native and DH depths are read-only inputs. */
    private static boolean beginColour(int[] box) {
        int source=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        if(box[0]!=0 || box[1]!=0 || source==0)return false;
        int type=glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if(type!=GL_TEXTURE && type!=GL_RENDERBUFFER)return false;
        int attachment=glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);
        if(colourFbo==0)colourFbo=glGenFramebuffers();
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,colourFbo);
        if(screenW!=box[2]||screenH!=box[3]) {
            if(colourTexture!=0)glDeleteTextures(colourTexture);
            colourTexture=glGenTextures();glActiveTexture(GL_TEXTURE8);glBindTexture(GL_TEXTURE_2D,colourTexture);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,box[2],box[3],0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,colourTexture,0);glDrawBuffer(GL_COLOR_ATTACHMENT0);
            int previous=glGetInteger(GL_RENDERBUFFER_BINDING);
            if(shellDepth==0)shellDepth=glGenRenderbuffers();
            glBindRenderbuffer(GL_RENDERBUFFER,shellDepth);
            glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT32F,box[2],box[3]);
            glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,shellDepth);
            glBindRenderbuffer(GL_RENDERBUFFER,previous);
            if(nativeCopy!=0){glDeleteTextures(nativeCopy);nativeCopy=0;}
            screenW=box[2];screenH=box[3];
        }
        if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)return false;
        glActiveTexture(GL_TEXTURE9);
        if(type==GL_TEXTURE)glBindTexture(GL_TEXTURE_2D,attachment);
        else {
            if(nativeCopy==0) {
                nativeCopy=glGenTextures();glBindTexture(GL_TEXTURE_2D,nativeCopy);
                glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT32F,screenW,screenH,0,GL_DEPTH_COMPONENT,GL_FLOAT,0L);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAX_LEVEL,0);
            } else glBindTexture(GL_TEXTURE_2D,nativeCopy);
            int previous=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,source);
            glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,screenW,screenH);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,previous);
        }
        glBindSampler(9,sampler);glUniform1i(uniform("nativeDepth"),9);
        glDisable(GL_SCISSOR_TEST);glDisable(GL_STENCIL_TEST);glColorMaski(0,true,true,true,true);glDepthMask(true);
        glClearBufferfv(GL_COLOR,0,new float[]{0,0,0,0});glClearBufferfv(GL_DEPTH,0,new float[]{1});
        return true;
    }
    @SubscribeEvent public static void frame(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if(event.phase==net.minecraftforge.event.TickEvent.Phase.START){captured=false;renderFrames++;}
    }
    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void compose(net.minecraftforge.client.event.RenderGuiEvent.Pre event) {
        afterLevel();
    }
    /** Resolve after postprocessing and before the hand, also when the HUD is hidden. */
    public static void afterLevel() {
        if(!captured||unavailable)return;
        captured=false;
        try(var state=new CityNightLightsR65.RenderState()) {
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,Minecraft.getInstance().getMainRenderTarget().frameBufferId);
            if(composite==0){composite=CityNightLightsR65.link("city_composite.vsh","city_skyline_composite_r66.fsh");
                glUseProgram(composite);glUniform1i(glGetUniformLocation(composite,"skyline"),8);}
            glUseProgram(composite);glBindVertexArray(vao);glActiveTexture(GL_TEXTURE8);glBindTexture(GL_TEXTURE_2D,colourTexture);glBindSampler(8,sampler);
            glDisable(GL_SCISSOR_TEST);glDisable(GL_STENCIL_TEST);glDisable(GL_DEPTH_TEST);glDisable(GL_CULL_FACE);glDepthMask(false);
            glColorMaski(0,true,true,true,true);glEnablei(GL_BLEND,0);
            // Premultiplied: shells are opaque or empty, beacons add with zero alpha.
            CityNightLightsR65.blend(GL_FUNC_ADD,GL_FUNC_ADD,GL_ONE,GL_ONE_MINUS_SRC_ALPHA,GL_ZERO,GL_ONE);
            glDrawArrays(GL_TRIANGLES,0,3);
        }catch(IOException | RuntimeException | LinkageError ex){unavailable=true;bound=null;YashimaBlackoutR64.rebuildFarView();ProjectSeele.LOGGER.warn("Cannot composite Tokyo-3 skyline",ex);}
    }
    private static void quadRange(int i){
        for(int a=0;a<4;a++)glVertexAttribPointer(a,4,GL_FLOAT,false,STRIDE*4,(long)firstQuad[i]*STRIDE*4+a*16L);
        glDrawArraysInstanced(GL_TRIANGLES,0,6,quadCount[i]);
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || unavailable || bound==null
                || com.projectseele.client.render.ShaderShadowPassR44.active())return;
        var mc=Minecraft.getInstance();var world=mc.level;
        if(world==null||world!=bound)return;
        var eye=event.getCamera().getPosition();if(eye.y<58||Math.abs(eye.x-30)>4000||Math.abs(eye.z-220)>4000)return;
        float[] offsets=CityNightLightsR65.skylineOffsets(world,world.getGameTime()+event.getPartialTick());if(offsets==null)return;
        try(var state=new CityNightLightsR65.RenderState();var mem=MemoryStack.stackPush()){
            glActiveTexture(GL_TEXTURE9);
            int oldTexture=glGetInteger(GL_TEXTURE_BINDING_2D), oldSampler=glGetIntegeri(GL_SAMPLER_BINDING,9);
            try {
            if(program==0)initialize();
            glUseProgram(program);glBindVertexArray(vao);
            glUniformMatrix4fv(uniform("pose"),false,event.getPoseStack().last().pose().get(mem.mallocFloat(16)));
            glUniformMatrix4fv(uniform("projection"),false,event.getProjectionMatrix().get(mem.mallocFloat(16)));
            glUniform3f(uniform("eye"),(float)eye.x,(float)eye.y,(float)eye.z);
            glUniform1fv(uniform("retraction"),offsets);
            // The range is decided per tower below (shellRange).
            glUniform1f(uniform("nativeRange"),0F);
            float day=TvYashimaNightClientR54.night(world)?0:world.getSkyDarken(event.getPartialTick());
            glUniform1f(uniform("daylight"),day);
            glUniform1fv(uniform("power"),CityLightWavesR65.lightLevels());
            CityRoofBeaconsR66.windowLevels(windowLevels,alertDark(event.getPartialTick()));
            glUniform1fv(uniform("windows"),windowLevels);
            var fog=com.mojang.blaze3d.systems.RenderSystem.getShaderFogColor();glUniform3f(uniform("fogTint"),fog[0],fog[1],fog[2]);
            var depth=RamielTerrainDepthR64.sample(event.getProjectionMatrix());
            if(depth!=null && glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=0 && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE)==GL_TEXTURE
                && glGetFramebufferAttachmentParameteri(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME)==depth.texture())depth=null;
            int[] box=new int[4];glGetIntegerv(GL_VIEWPORT,box);if(!beginColour(box))return;glUniform4f(uniform("viewport"),box[0],box[1],box[2],box[3]);
            glActiveTexture(GL_TEXTURE8);glBindSampler(8,sampler);glBindTexture(GL_TEXTURE_2D,depth==null?0:depth.texture());
            glUniform1i(uniform("lod"),8);glUniform1i(uniform("haveLod"),depth==null?0:1);
            if(depth!=null)glUniform2f(uniform("lodTransform"),depth.scale(),depth.offset());
            glDisable(GL_CULL_FACE);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LESS);glDepthMask(true);glDisablei(GL_BLEND,0);
            glBindBuffer(GL_ARRAY_BUFFER,vbo);
            if(REVIEW && queryPending && glGetQueryObjecti(query,GL_QUERY_RESULT_AVAILABLE)!=0){
                int count=glGetQueryObjecti(query,GL_QUERY_RESULT);queryPending=false;
                ProjectSeele.LOGGER.info("R66 surveyed facade pixels before composition={} phase37={}",count,offsets[37]);
            }
            boolean sample=REVIEW && !queryPending && world.getGameTime()-lastQuery>=40;
            if(sample){if(query==0)query=glGenQueries();glBeginQuery(GL_SAMPLES_PASSED,query);lastQuery=world.getGameTime();}
            // Where Distant Horizons draws the shells, they go into this target's depth only: the roof beacons behind
            // them stay hidden, and nothing flat is laid over the picture.
            boolean dhShells=CityShellsDhR66.drawing();
            if(dhShells)glColorMaski(0,false,false,false,false);
            try {
                int chunks=mc.options.getEffectiveRenderDistance();
                boolean[] dh=dhDraws;long now=net.minecraft.Util.getMillis();
                for(int i=0;i<COUNT;i++){int[] t=specs[i];if(offsets[i]<0 || !shellRange(t,eye.x,eye.z,dhShells,chunks) || offsets[i]>=.9999F)continue;
                    if(!shellWanted(dh,i,now))continue;
                    quadRange(i);}
            }finally{if(sample){glEndQuery(GL_SAMPLES_PASSED);queryPending=true;}if(dhShells)glColorMaski(0,true,true,true,true);}
            if(beacons!=null && !beaconFailed)drawBeacons(event,world,eye,offsets,day,mem,box,depth==null?null:new float[]{depth.scale(),depth.offset()});
            captured=true;
            if(REVIEW && Math.abs(lastReview-offsets[37])>.025F){lastReview=offsets[37];ProjectSeele.LOGGER.info("R66 fixed observer eye {} tower37={} cargoQuads={} clippedDhColumns={}",event.getCamera().getBlockPosition(),lastReview,instances,filtered);}
            } finally {
                glActiveTexture(GL_TEXTURE9);glBindTexture(GL_TEXTURE_2D,oldTexture);glBindSampler(9,oldSampler);
            }
        }catch(IOException | RuntimeException | LinkageError ex){unavailable=true;bound=null;YashimaBlackoutR64.rebuildFarView();ProjectSeele.LOGGER.warn("Tokyo-3 skyline renderer unavailable",ex);}
    }
    /** All roof beacons in one point draw, into the shell target: its depth hides lamps behind nearer far towers. */
    private static void drawBeacons(RenderLevelStageEvent event,ClientLevel world,net.minecraft.world.phys.Vec3 eye,float[] offsets,float day,MemoryStack mem,int[] box,float[] lodTransform) {
        float night=CityRoofBeaconsR66.night(day);
        if(night<=0)return;
        double cycles=(world.getGameTime()%CityRoofBeaconsR66.PERIOD_TICKS+event.getPartialTick())/(double)CityRoofBeaconsR66.PERIOD_TICKS;
        beacons.levels(beaconLevels,lightOffsets(offsets,eye.x,eye.z),cycles,night,CityLightWavesR65.lightLevels(),district);
        try {
            if(beaconProgram==0)initializeBeacons();
            glUseProgram(beaconProgram);glBindVertexArray(beaconVao);
            glUniformMatrix4fv(beaconUniform("pose"),false,event.getPoseStack().last().pose().get(mem.mallocFloat(16)));
            glUniformMatrix4fv(beaconUniform("projection"),false,event.getProjectionMatrix().get(mem.mallocFloat(16)));
            glUniform3f(beaconUniform("eye"),(float)eye.x,(float)eye.y,(float)eye.z);
            glUniform4f(beaconUniform("viewport"),box[0],box[1],box[2],box[3]);
            glUniform1fv(beaconUniform("retraction"),offsets);
            glUniform1fv(beaconUniform("level"),beaconLevels);
            glUniform1i(beaconUniform("haveLod"),lodTransform==null?0:1);
            if(lodTransform!=null)glUniform2f(beaconUniform("lodTransform"),lodTransform[0],lodTransform[1]);
            glEnable(GL_PROGRAM_POINT_SIZE);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDepthMask(false);glEnablei(GL_BLEND,0);
            CityNightLightsR65.blend(GL_FUNC_ADD,GL_FUNC_ADD,GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
            glDrawArrays(GL_POINTS,0,beacons.count);
        } catch(IOException | RuntimeException | LinkageError ex) {
            beaconFailed=true;ProjectSeele.LOGGER.warn("Tokyo-3 roof beacons unavailable",ex);
        }
    }
    private static void initializeBeacons() throws IOException {
        beaconProgram=CityNightLightsR65.link("city_beacons_r66.vsh","city_beacons_r66.fsh");
        glUseProgram(beaconProgram);glUniform1i(beaconUniform("nativeDepth"),9);glUniform1i(beaconUniform("lod"),8);
        beaconVao=glGenVertexArrays();glBindVertexArray(beaconVao);beaconVbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,beaconVbo);
        glBufferData(GL_ARRAY_BUFFER,beacons.points,GL_STATIC_DRAW);
        int stride=CityRoofBeaconsR66.STRIDE*4;
        glEnableVertexAttribArray(0);glVertexAttribPointer(0,4,GL_FLOAT,false,stride,0L);
        glEnableVertexAttribArray(1);glVertexAttribPointer(1,1,GL_FLOAT,false,stride,16L);
    }
    private static int beaconUniform(String name){return glGetUniformLocation(beaconProgram,name);}
    private CitySkylineR66() {}
}
