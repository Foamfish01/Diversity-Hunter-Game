package dhg.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import static dhg.client.HudStyle.*;

/** The compass shares the atlas and glass renderer. It is never installed as a screen. */
public final class CompassHud extends GlassScreen {
    private static final String[] WIND={"北","东北","东","东南","南","西南","西","西北"};
    private static CompassHud instance;
    private final List<Mark> marks=new ArrayList<>();
    private final Map<String,Mark> index=new HashMap<>();
    private java.lang.ref.WeakReference<Object> world=new java.lang.ref.WeakReference<>(null);
    private String last;
    private long previous;
    private boolean live;
    private double alpha;
    private int home;
    private static final class Mark {
        final String name;
        int side,meters,lane=-1;
        UUID id;
        Identifier fallback;
        double angle,target,opacity;
        boolean present;
        Mark(String name,double angle){this.name=name;this.angle=angle;}
    }
    private CompassHud(){super(Component.empty());}
    @Override void content(){}
    private static double wrap(double angle){return angle-360*Math.floor((angle+180)/360);}
    private static double heading(Minecraft mc){
        // #if 2
        return mc.gameRenderer.mainCamera().yRot()+180;
        // #else
        return mc.gameRenderer.getMainCamera().yRot()+180;
        // #end
    }
    public static void draw(GuiGraphicsExtractor g){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null || mc.getConnection()==null)return;
        // #if 2
        if(mc.gui.hud.isHidden() || mc.gui.screen()!=null)return;
        // #else
        if(mc.options.hideGui || mc.screen!=null)return;
        // #end
        if(mc.options.keyPlayerList.isDown())return;
        int role=TeamNames.role(mc.player.getScoreboardName());
        if(!compass[COMPASS] || role==0 || mc.player.isSpectator() || !mc.player.isAlive()){
            if(instance!=null)instance.reset();
            return;
        }
        if(instance==null)instance=new CompassHud();
        var hud=instance;
        if(hud.world.get()!=mc.level || role!=hud.home){
            hud.reset();hud.world=new java.lang.ref.WeakReference<>(mc.level);hud.home=role;
        }
        hud.graphics=g;
        try{hud.frame(mc);}
        finally{hud.graphics=null;}
    }
    private void reset(){
        marks.clear();index.clear();last=null;previous=0;alpha=0;live=false;
    }
    private void accept(Minecraft mc,String payload){
        if(payload.equals(last))return;
        last=payload;
        for(var mark:marks)mark.present=false;
        live=false;
        if(payload.isEmpty() || payload.length()>131072)return;
        String[] rows=payload.split(",",2050);
        String dimension=":"+mc.level.dimension().toString().hashCode();
        live=rows[0].equals("1"+dimension);
        if(!live && !rows[0].equals("0"+dimension))return;
        for(int i=1;i<rows.length;i++){
            if(rows[i].startsWith("@") || rows[i].startsWith("!"))continue;
            var parts=rows[i].split(":",3);
            if(parts.length!=3 || parts[0].length()>32)continue;
            String name=parts[0];
            int side=TeamNames.role(name);
            if(side==0 || (!live && side!=home))continue;
            try{
                double angle=Integer.parseInt(parts[1])*.1;
                int distance=Integer.parseInt(parts[2]);
                if(distance<0 || Math.abs(angle)>180)continue;
                Mark mark=index.get(name);
                if(mark==null){mark=new Mark(name,angle);index.put(name,mark);marks.add(mark);}
                if(mark.id==null){
                    var info=mc.getConnection().getPlayerInfo(name);
                    if(info!=null)mark.id=info.getProfile().id();
                    else if(mark.fallback==null)mark.fallback=DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(
                            ("OfflinePlayer:"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8))).body().texturePath();
                }
                mark.present=true;mark.side=side;mark.target=angle;mark.meters=distance;
            }catch(NumberFormatException ignored){}
        }
        marks.sort(Comparator.comparingInt((Mark m)->m.meters).thenComparing(m->m.name));
    }
    private static int tint(int rgb,double a){return ((int)Math.round(Math.clamp(a,0,1)*255)<<24)|(rgb&0xffffff);}
    private static int width(Minecraft mc,String s){
        if(!simple){
            int n=HudFont.width(s);
            if(n>=0)return n;
        }
        return mc.font.width(s);
    }
    private static void label(GlassScreen ui,String text,int x,int y,int rgb,double opacity){
        if(opacity<.03)return;
        ui.lettering(text,x,y,tint(rgb,opacity));
    }
    private static void strip(GlassScreen ui,Minecraft mc,int cx,int y,int half,double heading,double a){
        var g=ui.graphics;
        int ink=ui.ink(INK);
        int accent=ui.ink(DEEP);
        ui.pane(cx-half-5,y,half*2+10,18,a);
        int degrees=Math.floorMod((int)Math.round(heading),360);
        int facing=((degrees+22)/45)%8;
        String text=WIND[facing]+" "+degrees+"°";
        int gap=width(mc,text)/2+4;
        int first=(int)Math.floor(heading/5)*5;
        for(int angle=first-90;angle<=first+90;angle+=5){
            // The center already labels the nearest heading. Don't print it twice at 20–22°.
            if(angle%45==0 && Math.floorMod(angle/45,8)==facing)continue;
            double dx=(angle-heading)*half/90.;
            int margin=angle%45==0?width(mc,WIND[Math.floorMod(angle/45,8)])/2:0;
            double strength=a*Math.clamp((half-Math.abs(dx)-margin)/12.,0,1)
                    *Math.clamp((Math.abs(dx)-gap-margin)/9.,0,1);
            if(strength<.025)continue;
            var pose=g.pose();pose.pushMatrix();pose.translate((float)(cx+dx),(float)y);
            if(angle%45==0){
                String dir=WIND[Math.floorMod(angle/45,8)];
                label(ui,dir,-width(mc,dir)/2,4,ink,strength);
                g.fill(0,14,1,17,tint(ink,strength));
            }else{
                boolean major=angle%15==0;
                int nearest=Math.floorDiv(angle+22,45);
                int labelIndex=Math.floorMod(nearest,8);
                boolean belowText=labelIndex!=facing && Math.abs(angle-nearest*45)*half/90f<width(mc,WIND[labelIndex])/2f+2;
                g.fill(0,belowText?14:major?7:11,1,16,tint(ink,strength*(major?.77:.39)));
            }
            pose.popMatrix();
        }
        label(ui,text,cx-width(mc,text)/2,y+4,ink,a);
        g.fill(cx-3,y+14,cx+4,y+15,tint(accent,a));
        g.fill(cx-2,y+15,cx+3,y+16,tint(accent,a));
        g.fill(cx-1,y+16,cx+2,y+17,tint(accent,a));
    }
    private static String caption(Mark m){
        String s=compass[NAMES]?m.name:"";
        return compass[DISTANCE]?s+(s.isEmpty()?"":"  ")+m.meters+"m":s;
    }
    private static int badgeWidth(Minecraft mc,String text){
        return 8+(compass[FACES]?text.isEmpty()?10:14:0)+width(mc,text);
    }
    private static void badge(GlassScreen ui,Minecraft mc,Mark mark,String text,Identifier skin,
                              double center,int y,int w,double a,int edge){
        if(a<.03)return;
        var g=ui.graphics;var pose=g.pose();
        pose.pushMatrix();pose.translate((float)center,(float)y);
        int start=-w/2;
        int rgb=colors[mark.side];
        ui.pane(start,0,w,16,a);
        int x=start+4;
        if(compass[FACES]){
            PlayerFaceExtractor.extractRenderState(g,skin,x,3,10,true,false,tint(0xffffff,a));
            x+=14;
        }
        if(!text.isEmpty())label(ui,text,x,4,ui.ink(INK),a);
        int color=tint(rgb,a);
        g.fill(start+3,15,start+w-3,16,color);
        if(edge!=0){
            int tip=edge<0?start-2:start+w+1;
            for(int j=0;j<3;j++)g.fill(tip-edge*j,7-j,tip-edge*j+1,9+j,color);
        }
        pose.popMatrix();
    }
    private void frame(Minecraft mc){
        var channel=mc.level.getScoreboard().getPlayerTeam("dhg_bearings");
        accept(mc,channel==null?"":channel.getPlayerPrefix().getString());
        long now=System.nanoTime();
        double dt=previous==0?.016:Math.clamp((now-previous)*1e-9,0,.1);
        previous=now;
        double blend=motion?1-Math.exp(-dt*16):1;
        alpha+=(1-alpha)*blend;
        var frame=resolve(graphics,HudStyle.layout,live);
        double yaw=heading(mc);
        drawStrip(this,mc,frame.strip(),yaw,alpha);
        drawMarkers(mc,frame,blend,dt,yaw);
    }
    static HudLayout.Frame resolve(GuiGraphicsExtractor g,HudLayout layout,boolean live){
        int w=g.guiWidth(),h=g.guiHeight();
        var map=layout.compass()==null && Minecraft.getInstance().level!=null?XaeroLink.minimapBounds(w,h):null;
        return layout.resolve(w,h,live,map==null?null:new HudLayout.Area(map.x(),map.y(),map.width(),map.height()));
    }
    private static void beginBox(GlassScreen ui,HudLayout.Box box){
        var pose=ui.graphics.pose();pose.pushMatrix();
        pose.translate(box.center(),box.top());pose.scale(box.scale());
    }
    private static void drawStrip(GlassScreen ui,Minecraft mc,HudLayout.Box box,double yaw,double opacity){
        beginBox(ui,box);
        strip(ui,mc,0,0,box.half(),yaw,opacity);
        ui.graphics.pose().popMatrix();
    }
    private static void point(GlassScreen ui,HudLayout.Box box,double direction,int rgb,double opacity){
        beginBox(ui,box);
        int at=(int)Math.round(direction*box.half());
        ui.graphics.fill(at-1,17,at+2,20,tint(rgb,opacity));
        ui.graphics.pose().popMatrix();
    }
    private void drawMarkers(Minecraft mc,HudLayout.Frame frame,double blend,double dt,double yaw){
        int half=frame.badges().half();
        var lanes=new ArrayList<List<Span>>(2);
        lanes.add(new ArrayList<>());lanes.add(new ArrayList<>());
        int shown=0;
        for(var it=marks.iterator();it.hasNext();){
            var mark=it.next();
            // Removed entries may be sneaking remotely. Never fade a last known position.
            if(!mark.present){it.remove();index.remove(mark.name);continue;}
            boolean visible=(mark.side==home?compass[ALLIES]:compass[OPPONENTS]);
            double target=mark.target;
            var info=mark.id==null?null:mc.getConnection().getPlayerInfo(mark.id);
            if(visible && info!=null){
                var player=mc.level.getPlayerByUUID(info.getProfile().id());
                if(player!=null){
                    if(TeamNames.hidden(player)){mark.opacity=0;continue;}
                    double dx=player.getX()-mc.player.getX(),dz=player.getZ()-mc.player.getZ();
                    if(dx*dx+dz*dz>.01)target=Math.toDegrees(Math.atan2(dx,-dz));
                }
            }
            mark.angle=wrap(mark.angle+wrap(target-mark.angle)*blend);
            double diff=wrap(mark.angle-yaw);
            double edgeFade=motion?Math.clamp((180-Math.abs(diff))/10.,0,1):1;
            int edge=diff < -90?-1:diff>90?1:0;
            double direction=Math.clamp(diff/90.,-1,1),x=direction*half;
            int rgb=colors[mark.side];
            if(visible)point(this,frame.strip(),direction,rgb,alpha*edgeFade);
            if(!visible && mark.opacity<.02)continue;
            if(shown>=10 && mark.opacity<.02)continue;
            String text=caption(mark);
            int w=badgeWidth(mc,text);
            if(w>2*half)continue;
            double center=Math.clamp(x,-half+w/2.,half-w/2.);
            int preferred=Math.max(0,mark.lane), lane=-1;
            if(visible && shown<10 && (!text.isEmpty() || compass[FACES])){
                for(int n=0;n<2;n++){
                    int k=preferred^n;
                    if(room(lanes.get(k),center,w)){
                        lane=k;lanes.get(k).add(new Span(center,w));shown++;break;
                    }
                }
            }
            double fade=motion?1-Math.exp(-dt*(lane<0?23:14)):1;
            mark.opacity+=((lane<0?0:1)-mark.opacity)*fade;
            if(!mark.present && mark.opacity<.02){it.remove();index.remove(mark.name);continue;}
            if(lane>=0 && lane!=mark.lane){
                if(mark.lane>=0 && motion)mark.opacity=0;
                mark.lane=lane;
            }
            if(mark.opacity<.03 || mark.lane<0 || lane<0 && !room(lanes.get(mark.lane),center,w))continue;
            if(lane<0)lanes.get(mark.lane).add(new Span(center,w));
            if(info==null && mark.fallback==null)continue;
            Identifier skin=info!=null?info.getSkin().body().texturePath():mark.fallback;
            beginBox(this,frame.badges());
            badge(this,mc,mark,text,skin,center,mark.lane*18,w,alpha*mark.opacity*edgeFade,edge);
            graphics.pose().popMatrix();
        }
    }
    private record Span(double center,int width){}
    private static boolean room(List<Span> spans,double center,int width){
        for(var span:spans)if(Math.abs(center-span.center)<(width+span.width)*.5+5)return false;
        return true;
    }
    static HudLayout.Frame editPreview(GlassScreen ui,HudLayout draft){
        var mc=Minecraft.getInstance();
        var feed=mc.level==null?null:mc.level.getScoreboard().getPlayerTeam("dhg_bearings");
        var frame=resolve(ui.graphics,draft,feed!=null && feed.getPlayerPrefix().getString().startsWith("1:"));
        drawStrip(ui,mc,frame.strip(),mc.player==null?315:heading(mc),1);
        boolean allies=compass[ALLIES],opponents=compass[OPPONENTS];
        if(!allies && !opponents)allies=true;
        int self=mc.player==null?0:TeamNames.role(mc.player.getScoreboardName());
        if(self==0)self=1;
        if(allies)sample(ui,mc,frame,"Echo",self,-.54,0,24);
        if(opponents)sample(ui,mc,frame,"Maple",3-self,.32,0,58);
        sample(ui,mc,frame,"Axel",opponents?3-self:self,.06,1,36);
        return frame;
    }
    private static void sample(GlassScreen ui,Minecraft mc,HudLayout.Frame frame,String name,int side,double dir,int lane,int distance){
        var mark=new Mark(name,0);mark.side=side;mark.meters=distance;
        String s=caption(mark);
        if(s.isEmpty() && !compass[FACES])s=name;
        int width=badgeWidth(mc,s),half=frame.badges().half();
        double center=Math.clamp(dir*half,-half+width*.5,half-width*.5);
        point(ui,frame.strip(),dir,colors[side],1);
        beginBox(ui,frame.badges());
        var skin=DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        badge(ui,mc,mark,s,skin.body().texturePath(),center,lane*18,width,1,0);
        ui.graphics.pose().popMatrix();
    }
    static void preview(GlassScreen ui,float scale){
        var mc=Minecraft.getInstance();
        var pose=ui.graphics.pose();pose.pushMatrix();
        try{
            pose.translate(208f,76.5f);pose.scale(scale);
            strip(ui,mc,0,-19,146,mc.player==null?315:heading(mc),compass[COMPASS]?1:.42);
            previewPlayer(ui,mc);
        }finally{pose.popMatrix();}
    }
    private static void previewPlayer(GlassScreen ui,Minecraft mc){
        if(!compass[COMPASS] || (!compass[ALLIES] && !compass[OPPONENTS]))return;
        int role=mc.player==null?0:TeamNames.role(mc.player.getScoreboardName());
        var sample=new Mark(mc.player==null?"Hunter":mc.player.getScoreboardName(),0);
        sample.side=role==0?1:role;
        if(!compass[ALLIES])sample.side=3-sample.side;
        sample.meters=24;
        var text=caption(sample);
        int c=colors[sample.side];
        ui.graphics.fill(-1,-2,2,1,tint(c,1));
        if(!text.isEmpty() || compass[FACES]){
            badge(ui,mc,sample,text,(mc.player==null?DefaultPlayerSkin.getDefaultSkin():mc.player.getSkin()).body().texturePath(),0,3,badgeWidth(mc,text),1,0);
        }
    }
}
