package dhg.client;

import java.util.Properties;

/** Normalized travel, rather than window pixels, keeps an edge-aligned widget on that edge. */
record HudLayout(int size,Anchor compass,Anchor players,int playerSize) {
    static final int MIN=60, MAX=160;
    static final HudLayout DEFAULT=new HudLayout(100,null,null,100);
    static final float PAD=5;
    record Anchor(float x,float y){
        Anchor {
            if(!Float.isFinite(x)||!Float.isFinite(y))throw new IllegalArgumentException("HUD coordinate");
            x=Math.clamp(x,0f,1f);y=Math.clamp(y,0f,1f);
        }
        static Anchor load(String raw){
            if(raw==null)return null;
            try{
                String[] values=raw.split(",",2);
                if(values.length==2)return new Anchor(Float.parseFloat(values[0]),Float.parseFloat(values[1]));
            }catch(IllegalArgumentException ignored){}
            return null;
        }
        String encode(){return x+","+y;}
    }
    record Area(float x,float y,float width,float height){}
    record Box(float center,float top,float scale,int half,int rows){
        float width(){return 2*(half+5)*scale;}
        float height(){return rows*scale;}
        float left(){return center-width()/2;}
        float right(){return center+width()/2;}
        float bottom(){return top+height();}
        boolean contains(double x,double y){return x>=left()-2 && x<=right()+2 && y>=top()-1 && y<=bottom()+1;}
    }
    record Frame(Box strip,Box badges){
        Box get(boolean markers){return markers?badges:strip;}
    }
    HudLayout {
        size=clampSize(size);playerSize=players==null?size:clampSize(playerSize);
    }
    static int clampSize(int n){return Math.clamp(n,MIN,MAX);}
    boolean linked(){return players==null;}
    HudLayout link(Frame frame,int w,int h){
        var linked=new HudLayout(size,compass,null,size);
        return compass==null?linked:linked.move(false,frame,w,h,frame.strip().center(),frame.strip().top());
    }
    HudLayout resize(boolean markers,int n){
        return markers?new HudLayout(size,compass,players,n):new HudLayout(n,compass,players,playerSize);
    }
    HudLayout move(boolean markers,Frame frame,int w,int h,float cx,float top){
        // Use the destination box size. The automatic strip may be narrower beside a minimap.
        var b=position(new Anchor(.5f,0),markers?playerSize:size,w,h,markers,linked());
        float height=!markers && linked()?56*b.scale():b.height();
        float tx=Math.max(1,w-2*PAD-b.width()),ty=Math.max(1,h-2*PAD-height);
        var position=new Anchor(.5f+(cx-w*.5f)/tx,(top-PAD)/ty);
        if(!markers)return new HudLayout(size,position,players,playerSize);
        var detached=new HudLayout(size,compass,position,playerSize);
        // Detaching changes the height reserved for the strip. Keep it exactly in place.
        return linked() && compass!=null
                ?detached.move(false,frame,w,h,frame.strip().center(),frame.strip().top()):detached;
    }
    private static Box position(Anchor a,int percent,int w,int h,boolean markers,boolean linked){
        float available=Math.max(1,w-2*PAD);
        float s=Math.min(percent*.01f,available/302f);
        float x=w*.5f+(a.x()-.5f)*Math.max(0,available-302*s);
        int rows=markers?34:20;
        float travel=Math.max(0,h-2*PAD-(!markers && linked?56:rows)*s);
        return new Box(x,PAD+a.y()*travel,s,146,rows);
    }
    Frame resolve(int w,int h,boolean live,Area map){
        Box strip;
        if(compass!=null)strip=position(compass,size,w,h,false,linked());
        else{
            float scale=size*.01f,top=live?29:6,left=8,right=w-8;
            if(map!=null && map.y()<top+60*scale && map.y()+map.height()>top){
                float after=map.x()+map.width()+9,before=map.x()-9;
                if(after<w*.5f)left=Math.max(left,after);
                else if(before>w*.5f)right=Math.min(right,before);
                else top=map.y()+map.height()+18;
            }
            float available=Math.max(1,right-left);
            scale=Math.min(scale,available/202f);
            int half=Math.min(146,(int)(available*.5f/scale)-6);
            float radius=(half+5)*scale;
            float center=left+Math.clamp(w*.5f-left,radius,available-radius);
            top=Math.clamp(top,PAD,Math.max(PAD,h-PAD-(linked()?56:20)*scale));
            strip=new Box(center,top,scale,half,20);
        }
        Box badges=linked()?new Box(strip.center(),strip.top()+22*strip.scale(),strip.scale(),strip.half(),34)
                :position(players,playerSize,w,h,true,false);
        return new Frame(strip,badges);
    }
    private static int percent(Properties p,String key,int fallback){
        try{return Integer.parseInt(p.getProperty(key));}catch(NumberFormatException e){return fallback;}
    }
    static HudLayout read(Properties p){
        int size=percent(p,"compass.size",100);
        return new HudLayout(size,Anchor.load(p.getProperty("compass.position")),
                Anchor.load(p.getProperty("compass.players.position")),percent(p,"compass.players.size",size));
    }
    void write(Properties p){
        p.setProperty("compass.size",""+size);
        if(compass!=null)p.setProperty("compass.position",compass.encode());else p.remove("compass.position");
        if(players!=null){
            p.setProperty("compass.players.position",players.encode());
            p.setProperty("compass.players.size",""+playerSize);
        }else{p.remove("compass.players.position");p.remove("compass.players.size");}
    }
}
