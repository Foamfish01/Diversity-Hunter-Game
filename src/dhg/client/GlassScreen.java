package dhg.client;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Logical canvas shared by lobby, rules and loadout screens. */
abstract class GlassScreen extends Screen {
    static final int W=416, H=252;
    static final int INK=0xff14233b, DIM=0xff394d66, DEEP=0xff00595b, RED=0xff7d3324, WHITE=0xffffffff;
    static final int LINE=0x38274b59;
    private record Skin(Identifier id,int width,int height,boolean rect){}
    private static final Map<String,Skin> TEXTURES=new HashMap<>();
    private static final Set<String> RECTANGLES=Set.of("liquid_dark","frost_light","row","knob","switch","searchbar","pane","coral","aqua",
        "rose","sea","white","frost","milk","ink","blue","red","chip","slot","focus","hot","well","shine","selection","solid","track");
    private static final int RADIUS=6; // Logical units, shared with tools/GlassArt.java
    private record Target(int x,int y,int width,int height,Runnable left,Runnable right) {
        boolean contains(double a,double b){ return a>=x && a<x+width && b>=y && b<y+height; }
    }
    private final List<Target> active=new ArrayList<>();
    private final List<EditBox> editors=new ArrayList<>();
    private record FieldLayout(EditBox box,int x,int y,int width,boolean centered){}
    private final List<FieldLayout> layouts=new ArrayList<>();
    private final List<EditBox> masked=new ArrayList<>();
    private int offsetX,offsetY,focus=-1;
    private float scale=1;
    GuiGraphicsExtractor graphics;
    private int mx,my;
    private String hoverText="";
    private String message="";
    private long messageUntil;
    private long copyUntil,pasteUntil;
    private boolean validPaste;
    private boolean settings,compassSettings,standalone;
    private HudLayoutEditor editor;
    void openPreferences(){standalone=settings=true;}
    private void startLayout(){
        releaseFocus();clearNotice();editor=new HudLayoutEditor(this);
    }
    void finishLayout(HudLayout result){
        if(result!=null){
            HudLayout old=HudStyle.layout;
            HudStyle.layout=result;
            if(!HudStyle.store()){HudStyle.layout=old;notifyUser("保存布局失败");}
        }
        editor=null;held=null;dragging=-1;channels.remove("compassSize");releaseFocus();
    }
    private void matchPanel(){
        if(minecraft.player==null || minecraft.getConnection()==null)return;
        // #if 2
        minecraft.gui.setScreen(null);
        // #else
        minecraft.setScreen(null);
        // #end
        minecraft.getConnection().sendCommand("dhg hud");
    }
    private long previous;
    private static final Deque<String> PENDING=new ArrayDeque<>();
    static {
        for(String k:List.of("pane","coral","aqua","white","frost","slot","row","well",
                "chip","milk","bubble","people","arrow","cube","settings","cog","close","cycle","eye")){
            PENDING.addLast((HudStyle.isDark()?"mist_":"")+k);
            PENDING.addLast((HudStyle.isDark()?"":"mist_")+k);
        }
        PENDING.addAll(List.of("liquid_dark","frost_light","shadow","mark","contact","alpine","mesa","veil","play","check","solid","ink","badge","focus","selection","swatch","ring"));
    }
    static boolean warmNext(){
        HudFont.warm();
        if(!PENDING.isEmpty())TEXTURES.computeIfAbsent(PENDING.removeFirst(),GlassScreen::loadSkin);
        return PENDING.isEmpty() && (HudFont.ready()||HudFont.failed());
    }
    private double dt;
    private final Map<String,Double> channels=new HashMap<>();
    private final Map<EditBox,Boolean> savedVisibility=new IdentityHashMap<>();
    private static double clamp(double x){return Math.max(0,Math.min(1,x));}
    private double follow(double v,double to,double rate){
        double n=to+(v-to)*Math.exp(-dt*rate);
        return !HudStyle.motion || Math.abs(n-to)<.0008?to:n;
    }
    double tween(String channel,boolean on){
        double value=follow(channels.getOrDefault(channel,0d),on?1:0,19);
        channels.put(channel,value);return value;
    }
    int ink(int color){
        if(color==DEEP)return 0xff000000|(HudStyle.isDark()?mix(HudStyle.accent(),0xffffff,.72):HudStyle.textAccent());
        if(!HudStyle.isDark())return color;
        return switch(color){
            case INK->0xFFF2F8FF;case DIM->0xFFC6DFEF;case DEEP->0xFFAEFFF3;
            case RED->0xFFFFD9CB;default->color;
        };
    }
    boolean settingsOpen(){return settings;}
    void settingsButton(){round(343,12,24,"cog","界面设置",this::toggleSettings);}
    private void toggleSettings(){
        if(standalone && settings){onClose();return;}
        setFocused(null);clearKeyboard();settings=!settings;messageUntil=0;
        if(settings){
            String notice=HudStyle.takeNotice();
            if(notice!=null)notifyUser(notice);
            savedVisibility.clear();
            for(var ed:editors){savedVisibility.put(ed,ed.isVisible());ed.setVisible(false);}
        }else for(var ed:editors)ed.setVisible(savedVisibility.getOrDefault(ed,true));
    }
    private void persist(){
        for(var ed:editors){ed.setTextColor(ink(INK));ed.setTextShadow(false);}
        if(!HudStyle.store())notifyUser("无法保存本机偏好");
    }
    protected void switchControl(int x,int y,boolean on){
        // Preserve the full-row hit area, with a compact 24 x 12 visual track.
        String channel="switch"+x+"."+y;
        channels.putIfAbsent(channel,on?1d:0d);
        double t=tween(channel,on);
        int base=mix(HudStyle.isDark()?0x5b687b:0x9caabc,HudStyle.accent(),t);
        color("solid",x,y,24,12,base,1);
        color("swatch",x+2+(int)Math.round(12*t),y+2,8,8,on && HudStyle.foreground()!=WHITE?0x192335:0xffffff,1);
    }
    private static final int[] PRESETS={0x2855bf,0x7349bb,0xc53772,0xd85439,0xef9921,0x16875c,0x137f83,0x303f56};
    private int activeColor;
    private final Map<Integer,Integer> sliders=new HashMap<>();
    private int dragging=-1;
    private static final int COMPASS_SCALE=4;
    private void adjustDrag(double x){
        adjustSlider(dragging,clamp((x-held.x-6)/(held.width-12)));
    }
    private void adjustSlider(int i,double t){
        if(i==COMPASS_SCALE)HudStyle.compassSize(HudStyle.MIN_COMPASS+(int)Math.round((HudStyle.MAX_COMPASS-HudStyle.MIN_COMPASS)*t));
        else if(i==3)HudStyle.opacity=72+(int)Math.round(28*t);
        else{
            int shift=16-8*i;
            int v=(int)Math.round(t*255);
            HudStyle.colors[activeColor]=(HudStyle.colors[activeColor]&~(255<<shift))|v<<shift;
        }
    }
    private void slider(int i,int x,int y,int w,int value,int col){
        boolean opacity=i==3;
        double f=i==COMPASS_SCALE?(double)(value-HudStyle.MIN_COMPASS)/(HudStyle.MAX_COMPASS-HudStyle.MIN_COMPASS)
                :opacity?(value-72)/28.0:value/255.0;
        int l=x+(int)Math.round(f*w);
        sliders.put(active.size(),i);
        boolean over=hit(x-6,y-9,w+12,18,()->{if(i==COMPASS_SCALE)HudStyle.compassSize(100);else adjustSlider(i,f>.98?0:f+.05);persist();});
        graphics.fill(x,y-1,x+w,y+1,HudStyle.isDark()?0x46c6d4ee:0x333a516b);
        if(l>x)graphics.fill(x,y-1,l,y+1,0xff000000|col);
        color("swatch",l-5,y-5,10,10,over||i==dragging?col:0x8191a5,.90);
        color("swatch",l-4,y-4,8,8,0xffffff,1);
    }
    private void nudge(int i,int delta){
        if(i==COMPASS_SCALE)HudStyle.compassSize(HudStyle.layout.size()+delta*5);
        else if(i==3)HudStyle.opacity=Math.clamp(HudStyle.opacity+delta,72,100);
        else{
            int shift=16-i*8,base=HudStyle.colors[activeColor];
            int channel=Math.clamp(((base>>shift)&255)+delta,0,255);
            HudStyle.colors[activeColor]=(base&~(255<<shift))|channel<<shift;
        }
        persist();
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(editor!=null)return editor.wheel(x,y,dy);
        if(settings && dy!=0){
            for(var s:sliders.entrySet()){
                var t=active.get(s.getKey());
                if(t.contains((x-offsetX)/scale,(y-offsetY)/scale)){
                    nudge(s.getValue(),dy>0?1:-1);return true;
                }
            }
        }
        return super.mouseScrolled(x,y,dx,dy);
    }
    private void resizeHud(int percent){
        HudStyle.size=Math.clamp(percent,HudStyle.MIN_SIZE,HudStyle.MAX_SIZE);
        layoutCanvas();persist();
    }
    private void preferences(){
        header(standalone?dhg.Brand.NAME:"界面设置",standalone?null:this::toggleSettings);
        int tabX=standalone?176:145;
        segment(tabX,13,362-tabX,new String[]{"外观","罗盘","编辑布局"},compassSettings?1:0,value->{
            if(value==2){startLayout();return;}
            compassSettings=value==1;clearKeyboard();
        });
        if(compassSettings){compassPreferences();return;}
        divider(190,48,147);
        segment(16,48,162,new String[]{"液态","磨砂","简约"},HudStyle.simple?2:HudStyle.frost?1:0,
                value->{
                    HudStyle.simple=value==2;
                    if(!HudStyle.simple)HudStyle.frost=value==1;
                    channels.clear();persist();
                });
        if(!HudStyle.simple){
            segment(16,76,162,new String[]{"浅色","深色"},HudStyle.dark?1:0,
                    value->{HudStyle.dark=value==1;channels.clear();persist();});
        }
        int sizeY=HudStyle.simple?85:105;
        text("界面大小",16,sizeY+7,INK);
        step(78,sizeY,100,HudStyle.size+"%",()->resizeHud(HudStyle.size-5),()->resizeHud(HudStyle.size+5));
        hit(100,sizeY,56,21,()->resizeHud(HudStyle.DEFAULT_SIZE));
        int alphaY=HudStyle.simple?124:141;
        text("不透明度",16,alphaY-4,INK);
        slider(3,80,alphaY,58,HudStyle.opacity,HudStyle.accent());
        right(HudStyle.opacity+"%",178,alphaY-4,DIM);
        for(int i=0;i<2;i++){
            boolean sound=i==0;
            int y=HudStyle.simple?141+29*i:153+23*i;
            boolean over=hit(14,y,166,22,()->{
                if(sound){HudStyle.sound=!HudStyle.sound;if(HudStyle.sound)clickSound();}
                else HudStyle.motion=!HudStyle.motion;
                persist();
            });
            if(over)surface("milk",14,y,166,22);
            text(sound?"点击音效":"过渡动效",16,y+7,INK);
            switchControl(154,y+5,sound?HudStyle.sound:HudStyle.motion);
        }
        segment(204,48,196,new String[]{"主题色","猎人","逃生者"},activeColor,value->activeColor=value);
        int c=HudStyle.colors[activeColor];
        for(int i=0;i<8;i++){
            int x=204+i*25,n=PRESETS[i];
            boolean over=hit(x-2,76,23,24,()->{HudStyle.colors[activeColor]=n;persist();});
            if(over || n==c)color("ring",x,78,19,19,ink(INK),1);
            color("swatch",x+3,81,13,13,n,1);
        }
        for(int i=0;i<3;i++){
            int y=113+22*i, v=c>>(16-i*8)&255;
            text(i==0?"红":i==1?"绿":"蓝",204,y-4,DIM);
            slider(i,227,y,144,v,i==0?0xd4534d:i==1?0x25956a:0x4275d2);
            right(""+v,400,y-4,INK);
        }
        Runnable copy=()->{
            minecraft.keyboardHandler.setClipboard("#"+HudStyle.hex(activeColor));
            copyUntil=System.currentTimeMillis()+1400;
        };
        Runnable paste=()->{
            String hex=minecraft.keyboardHandler.getClipboard().trim().replaceFirst("^#","");
            validPaste=hex.matches("(?i)[0-9a-f]{6}");
            pasteUntil=System.currentTimeMillis()+1400;
            if(!validPaste)return;
            HudStyle.colors[activeColor]=Integer.parseInt(hex,16);persist();
        };
        boolean code=hit(204,174,94,26,copy,paste);
        blend("well","hot",204,176,94,22,tween("hex",code));
        color("swatch",212,182,10,10,c,1);
        text("#"+HudStyle.hex(activeColor),228,183,INK);
        long now=System.currentTimeMillis();
        secondary(304,174,45,now<copyUntil?"已复制":"复制",copy);
        secondary(355,174,45,now>=pasteUntil?"粘贴":validPaste?"已粘贴":"无效",paste);
        line(16,204,384);
        secondary(16,213,72,"重置配色",()->{HudStyle.reset();persist();});
        if(!hasNotice()){
            secondary(96,213,82,"配置文件夹",this::openConfigFolder);
            if(standalone && minecraft.player!=null && minecraft.level!=null
                    && minecraft.level.getScoreboard().getPlayerTeam("dhg_bearings")!=null)
                secondary(186,213,100,"打开比赛面板",this::matchPanel);
        }
        action("完成",this::toggleSettings);
    }
    private void openConfigFolder(){
        if(!java.nio.file.Files.isDirectory(HudStyle.directory())){notifyUser("配置文件夹不可用");return;}
        // #if 3
        com.mojang.blaze3d.Blaze3D.openPath(HudStyle.directory());
        // #else
        net.minecraft.util.Util.getPlatform().openPath(HudStyle.directory());
        // #end
    }
    private void compassPreferences(){
        surface("frost",16,47,384,59);
        double size=HudStyle.layout.size();
        if(dragging!=COMPASS_SCALE)size=follow(channels.getOrDefault("compassSize",size),size,24);
        channels.put("compassSize",size);
        CompassHud.preview(this,(float)(size*.0075));
        text("罗盘大小",20,120,INK);
        slider(COMPASS_SCALE,87,124,191,HudStyle.layout.size(),HudStyle.accent());
        step(297,113,103,HudStyle.layout.size()+"%",()->nudge(COMPASS_SCALE,-1),()->nudge(COMPASS_SCALE,1));
        hit(319,113,59,21,()->{HudStyle.compassSize(100);persist();});
        String[] labels={"顶部罗盘","队友","对手","头像","昵称","距离"};
        for(int i=0;i<labels.length;i++){
            int k=i,x=i<3?16:216,y=141+21*(i%3);
            boolean hover=hit(x,y,184,21,()->{HudStyle.compass[k]=!HudStyle.compass[k];persist();});
            if(hover)surface("milk",x,y,184,21);
            text(labels[i],x+5,y+6,INK);
            switchControl(x+155,y+4,HudStyle.compass[i]);
        }
        line(16,207,384);
        secondary(16,213,72,"恢复默认",()->{Arrays.fill(HudStyle.compass,true);HudStyle.layout=HudLayout.DEFAULT;HudStyle.xaero=true;persist();});
        if(XaeroLink.available() && !hasNotice()){
            if(hit(115,213,179,25,()->{HudStyle.xaero=!HudStyle.xaero;persist();}))surface("milk",115,215,179,21);
            text("Xaero 地图对手",122,222,INK);
            switchControl(263,220,HudStyle.xaero);
        }
        action("完成",this::toggleSettings);
    }
    void segment(int x,int y,int width,String[] names,int selected,java.util.function.IntConsumer choose){
        surface("well",x,y,width,22);
        if(!HudStyle.simple)color("selection",x,y,width,22,ink(DIM),.24);
        String channel="segment"+x+"."+y+"."+width;
        double position=follow(channels.getOrDefault(channel,(double)selected),selected,25);
        channels.put(channel,position);
        var pose=graphics.pose();pose.pushMatrix();
        pose.translate((float)(position*width/names.length),0);
        surface("hot",x+2,y+2,width/names.length-4,18);
        pose.popMatrix();
        for(int i=0;i<names.length;i++){
            int k=i,left=x+i*width/names.length,right=x+(i+1)*width/names.length;
            boolean hover=hit(left,y-2,right-left,26,()->choose.accept(k));
            double t=tween(channel+"."+i,hover && selected!=i);
            if(t>.001)material("milk",left+2,y+2,right-left-4,18,t);
            center(names[i],(left+right)/2,y+7,selected==i?DEEP:DIM);
        }
    }
    void action(String label,Runnable click){
        int w=Math.max(80,measure(label)+32),x=400-w;
        boolean hover=hit(x,212,w,28,click);
        blend("ink","blue",x,215,w,22,tween("action",hover));
        center(label,x+w/2,222,HudStyle.foreground());
    }
    // Show the full button before hover, including when using keyboard navigation.
    void buttonFace(int x,int y,int w,int h,boolean hover){
        double t=tween("button"+x+"."+y,hover);
        boolean dark=HudStyle.isDark();
        int base=HudStyle.simple?0x30363f:dark?0x32445b:0xf9fcff;
        int edge=dark?0xc0d6ef:0x334f71;
        int accent=ink(DEEP);
        color("solid",x,y,w,h,mix(base,accent,t*.14),.78+.22*t);
        color("selection",x,y,w,h,mix(edge,accent,t),.34+.55*t);
    }
    void secondary(int x,int y,int width,String label,Runnable click){
        boolean hover=hit(x,y,width,26,click);
        buttonFace(x,y+2,width,22,hover);
        center(label,x+width/2,y+9,hover?DEEP:INK);
    }
    void clickSound(){
        if(HudStyle.sound)AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
    }
    GlassScreen(Component title){ super(title); }
    @Override public boolean isPauseScreen(){return false;}
    @Override protected void init(){
        HudStyle.initialize(minecraft.gameDirectory.toPath());
        TEXTURES.computeIfAbsent(HudStyle.isDark()?"mist_pane":"pane",GlassScreen::loadSkin);
        previous=System.nanoTime();held=null;dragging=-1;repeats.clear();sliders.clear();
        layoutCanvas();
        active.clear();editors.clear();layouts.clear();masked.clear();focus=-1;
        createEditors();
        if(settings){settings=false;toggleSettings();}
    }
    private void layoutCanvas(){
        float fit=Math.min((width-10f)/W,(height-10f)/H);
        float baseline=Math.min(width*.81f/W,height*.84f/H);
        scale=Math.max(.01f,Math.min(fit,baseline*HudStyle.size/100f));
        // Snap only near integer pixel sizes, so adjacent zoom steps stay distinct.
        int physical=minecraft.getWindow().getGuiScale();
        float snapped=Math.round(scale*physical)/(float)physical;
        if(snapped>0 && snapped<=fit && Math.abs(snapped-scale)<.012f)scale=snapped;
        offsetX=Math.round((width-W*scale)/2);offsetY=Math.round((height-H*scale)/2);
    }
    void createEditors(){}
    EditBox edit(int x,int y,int width,String caption,int limit,String initial){
        var field=new EditBox(font,x,y,width,12,Component.literal(caption));
        field.setMaxLength(limit);field.setBordered(false);field.setTextColor(ink(INK));field.setTextShadow(false);field.setCentered(caption.isEmpty());
        field.setValue(initial);
        editors.add(field);
        layouts.add(new FieldLayout(field,x,y,width,caption.isEmpty()));
        return addRenderableWidget(field);
    }
    abstract void content();
    private static Skin loadSkin(String key){
        // Fabric Loader alone does not mount mods as resource packs.
        var id=Identifier.fromNamespaceAndPath("diversityhunter","textures/hud/"+key+".png");
        try(var in=GlassScreen.class.getResourceAsStream("/assets/diversityhunter/"+id.getPath())){
            if(in==null)throw new java.io.IOException("Missing "+id);
            byte[] png=in.readAllBytes();
            // The PNG header holds the baked 4x dimensions, including the unscaled corners.
            var header=java.nio.ByteBuffer.wrap(png);
            var skin=new Skin(id,header.getInt(16)/4,header.getInt(20)/4,
                RECTANGLES.contains(key.startsWith("mist_")?key.substring(5):key));
            register(id,png);
            return skin;
        }catch(java.io.IOException failure){throw new java.io.UncheckedIOException(failure);}
    }
    static void register(Identifier id,byte[] png)throws java.io.IOException{
        var manager=net.minecraft.client.Minecraft.getInstance().getTextureManager();
        // Limit bilinear filtering to the mod's own GUI textures.
        // #if 3
        var linear=com.mojang.renderpearl.api.textures.FilterMode.LINEAR;
        // #else
        var linear=com.mojang.blaze3d.textures.FilterMode.LINEAR;
        // #end
        var filtering=com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(linear);
        // #if 4
        var bytes=java.util.Base64.getEncoder().encodeToString(png);
        manager.registerProvider(id,new net.minecraft.client.renderer.texture.Base64TextureProvider2d(bytes){
            @Override public net.minecraft.client.renderer.texture.TextureResources createTexture(
                    net.minecraft.client.renderer.texture.TextureContents state,Identifier name){
                var gpu=super.createTexture(state,name);
                return new net.minecraft.client.renderer.texture.TextureResources(gpu.texture(),gpu.textureView(),filtering);
            }
        });
        // #else
        var rgba=com.mojang.blaze3d.platform.NativeImage.read(new java.io.ByteArrayInputStream(png));
        manager.register(id,new net.minecraft.client.renderer.texture.DynamicTexture(id::toString,rgba){
            { sampler=filtering; }
        });
        // #end
    }
    private void raw(String name,int x,int y,int w,int h,double opacity){
        color(name,x,y,w,h,0xffffff,opacity);
    }
    private void border(int x,int y,int w,int h,int c){
        graphics.fill(x,y,x+w,y+1,c);graphics.fill(x,y+h-1,x+w,y+h,c);
        graphics.fill(x,y+1,x+1,y+h-1,c);graphics.fill(x+w-1,y+1,x+w,y+h-1,c);
    }
    private boolean plainRect(String name,int x,int y,int w,int h,int rgb,double a){
        if(name.equals("contact") || name.equals("shadow") || name.equals("shine"))return true;
        String k=name.startsWith("mist_")?name.substring(5):name;
        int edge=-1;
        switch(k){
            case "pane","liquid_dark","frost_light" -> {rgb=0x0e1115;edge=0x80868b;}
            case "white","frost","row","aqua","coral","rose","sea" -> {rgb=0x23272d;edge=0x3b4046;}
            case "milk","chip","orb","bubble" -> rgb=0x373c43;
            case "hot" -> {rgb=0x444b55;edge=0xcbd3dd;}
            case "well","searchbar","slot","knob" -> {rgb=0x101216;edge=0x505660;}
            case "selection","ring" -> {border(x,y,w,h,((int)(a*255)<<24)|(rgb&0xffffff));return true;}
            case "blue","ink","switch","swatch","solid","track","focus","badge" -> {}
            default -> {return false;}
        }
        int alpha=(int)(a*255)<<24;
        graphics.fill(x,y,x+w,y+h,alpha|(rgb&0xffffff));
        if(edge!=-1)border(x,y,w,h,alpha|edge);
        return true;
    }
    void color(String name,int x,int y,int w,int h,int rgb,double opacity){
        if(opacity<.002)return;
        if(HudStyle.simple && plainRect(name,x,y,w,h,rgb,opacity))return;
        if(HudStyle.simple && PixelSymbols.draw(graphics,name,x,y,w,h,((int)(opacity*255)<<24)|(rgb&0xffffff)))return;
        var skin=TEXTURES.computeIfAbsent(name,GlassScreen::loadSkin);
        var tex=skin.id();
        int tint=((int)(255*opacity)<<24)|(rgb&0xffffff);
        int sw=skin.width(),sh=skin.height();
        if(!skin.rect() || w==sw && h==sh){
            if(tint==-1)texture(tex,x,y,w,h);
            else patch(tex,x,y,w,h,0,0,sw,sh,sw,sh,tint);
            return;
        }
        // Nine-slice keeps corners circular at every aspect ratio, including hover overlays.
        int r=Math.min(RADIUS,Math.min(w,h)/2);
        for(int row=0;row<3;row++){
            int y0=row==0?0:row==1?r:h-r, v=row==0?0:row==1?RADIUS:sh-RADIUS;
            int dh=row==1?h-2*r:r, vh=row==1?sh-2*RADIUS:RADIUS;
            for(int col=0;col<3;col++){
                int x0=col==0?0:col==1?r:w-r, u=col==0?0:col==1?RADIUS:sw-RADIUS;
                int dw=col==1?w-2*r:r, uw=col==1?sw-2*RADIUS:RADIUS;
                if(dw>0 && dh>0)patch(tex,x+x0,y+y0,dw,dh,u,v,uw,vh,sw,sh,tint);
            }
        }
    }
    void patch(Identifier tex,int x,int y,int w,int h,int u,int v,int uw,int vh,int sw,int sh,int tint){
        // #if 4
        var pipeline=net.minecraft.client.gui.GuiPipeline.TEXTURED;
        // #else
        var pipeline=net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED;
        // #end
        graphics.blit(pipeline,tex,x,y,(float)u,(float)v,w,h,uw,vh,sw,sh,tint);
    }
    void surface(String name,int x,int y,int w,int h){
        material(name,x,y,w,h,1);
    }
    void pane(int x,int y,int w,int h,double fade){
        String name=HudStyle.frost?(HudStyle.dark?"mist_pane":"frost_light"):(HudStyle.dark?"liquid_dark":"pane");
        double opacity=HudStyle.opacity*.01;
        raw(name,x,y,w,h,fade*(HudStyle.simple?.65+.35*opacity:opacity));
    }
    private void material(String name,int x,int y,int w,int h,double a){
        int accent=HudStyle.accent();
        switch(name){
            case "ink","badge","switch" -> color(name,x,y,w,h,accent,a);
            case "blue" -> color("blue",x,y,w,h,mix(accent,HudStyle.foreground()==WHITE?0x00091a:0xffffff,.20),a);
            case "focus" -> {
                color("focus",x,y,w,h,HudStyle.colors[0],a*(HudStyle.isDark()?.49:.22));
                color("selection",x,y,w,h,HudStyle.isDark()?mix(accent,0xffffff,.52):HudStyle.textAccent(),a);
            }
            case "play","check","mark" -> color(name,x,y,w,h,HudStyle.foreground(),a);
            case "contact","shadow","shine" -> raw(name,x,y,w,h,a);
            case "pane" -> pane(x,y,w,h,a);
            default -> raw((HudStyle.isDark()?"mist_":"")+name,x,y,w,h,a);
        }
    }
    static int mix(int c,int dest,double p){
        int out=0;
        for(int n=0;n<24;n+=8)out|=((int)Math.round(((c>>n)&255)*(1-p)+((dest>>n)&255)*p))<<n;
        return out;
    }
    void panorama(int x,int y,int h,int team,double hover,boolean selected){
        int shade=HudStyle.colors[team+1];
        if(HudStyle.simple){
            int base=mix(0x11151b,shade,.12+.10*hover);
            graphics.fill(x,y,x+187,y+h,0xff000000|base);
            int edge=selected?shade:hover>.2?0xffffff:0x58616a;
            border(x,y,187,h,0xff000000|edge);
            graphics.fill(x,y,x+3,y+h,0xff000000|shade);
            stack(new ItemStack(team==0?net.minecraft.world.item.Items.IRON_SWORD:net.minecraft.world.item.Items.ENDER_PEARL),x+136,y+17,29);
            return;
        }
        color("solid",x,y,187,h,mix(shade,0xffffff,.08*hover),1);
        raw(team==0?"mesa":"alpine",x,y,187,h,1);
        raw("veil",x,y,187,h,1);
        if(selected || hover>0)color("selection",x,y,187,h,0xffffff,selected?1:.78*hover);
    }
    void highlight(String key,boolean selected,int x,int y,int w,int h){
        channels.putIfAbsent(key,selected?1d:0d);
        double visibility=tween(key,selected);
        if(visibility>.001)material("focus",x,y,w,h,visibility);
    }
    void blend(String normal,String hover,int x,int y,int w,int h,double amount){
        if(amount<.999)surface(normal,x,y,w,h);
        if(amount>.001)material(hover,x,y,w,h,amount);
    }
    void whiteIcon(String key,int x,int y,int size){
        color("mist_"+key,x,y,size,size,0xffffff,1);
    }
    void texture(Identifier tex,int x,int y,int w,int h){
        graphics.blit(tex,x,y,x+w,y+h,0f,1f,0f,1f);
    }
    void icon(String name,int x,int y,int size){
        if(!HudStyle.simple && !RECTANGLES.contains(name) && !name.equals("badge")){
            var glyph=TEXTURES.computeIfAbsent(name,GlassScreen::loadSkin);
            iconShadow(glyph.id(),x,y,size);
        }
        surface(name,x,y,size,size);
    }
    private void iconShadow(Identifier tex,int x,int y,int size){
        var p=graphics.pose();p.pushMatrix();p.translate(.45f,.85f);
        patch(tex,x,y,size,size,0,0,size,size,size,size,HudStyle.isDark()?0x4a000815:0x26122736);
        p.popMatrix();
    }
    void effectIcon(Identifier tex,int x,int y,int size){
        if(!HudStyle.simple)iconShadow(tex,x,y,size);texture(tex,x,y,size,size);
    }
    void stack(ItemStack item,int x,int y,int size){
        raw("contact",x-size/10,y+size*5/8,size+size/5,Math.max(5,size/2),HudStyle.isDark()?.95:.68);
        var pose=graphics.pose();pose.pushMatrix();
        pose.translate((float)x,(float)y);pose.scale(size/16f);
        graphics.item(item,0,0);
        pose.popMatrix();
    }
    void hero(net.minecraft.world.item.Item item,int x,int y,int size){
        stack(new ItemStack(item),x,y,size);
    }
    void separator(int x,int y,int w,int tint){graphics.fill(x,y,x+w,y+1,tint);}
    void divider(int x,int y,int h){graphics.fill(x,y,x+1,y+h,HudStyle.isDark()?0x40ffffff:0x23284054);}
    void line(int x,int y,int w){ graphics.fill(x,y,x+w,y+1,HudStyle.isDark()?0x48EAFFFF:LINE); }
    int measure(String value){
        if(HudStyle.simple)return font.width(value);
        int width=HudFont.width(value);
        return width<0?font.width(value):width;
    }
    private String fit(String value,int width){
        if(HudStyle.simple)return font.plainSubstrByWidth(value,width);
        String fit=HudFont.fit(value,width);
        return fit!=null?fit:font.plainSubstrByWidth(value,width);
    }
    String crop(String value,int width){
        return measure(value)<=width ? value : fit(value,Math.max(1,width-measure("…")))+"…";
    }
    void lettering(String s,int x,int y,int color){
        var font=net.minecraft.client.Minecraft.getInstance().font;
        if(s.isEmpty())return;
        if(HudStyle.simple){graphics.text(font,s,x,y,color,true);return;}
        boolean light=((color>>8)&255)>156;
        var pose=graphics.pose();pose.pushMatrix();pose.translate(.28f,.42f);
        int shade=light?0x50031324:0x10132A39;
        shade=(((shade>>>24)*(color>>>24)/255)<<24)|(shade&0xffffff);
        if(!HudFont.draw(this,s,x,y,shade))graphics.text(font,s,x,y,shade,false);
        pose.popMatrix();
        if(!HudFont.draw(this,s,x,y,color))graphics.text(font,s,x,y,color,false);
    }
    void text(String s,int x,int y,int color){lettering(s,x,y,ink(color));}
    void big(String s,int x,int y,float zoom,int color){
        var p=graphics.pose();p.pushMatrix();p.translate((float)x,(float)y);p.scale(zoom);
        lettering(s,0,0,ink(color));p.popMatrix();
    }
    void center(String s,int x,int y,int color){text(s,x-measure(s)/2,y,color);}
    void right(String s,int x,int y,int color){text(s,x-measure(s),y,color);}
    boolean over(int x,int y,int w,int h){return mx>=x && my>=y && mx<x+w && my<y+h;}
    boolean hit(int x,int y,int w,int h,Runnable click){return hit(x,y,w,h,click,null);}
    boolean hit(int x,int y,int w,int h,Runnable click,Runnable right){
        if(click==null)return false;
        boolean hovered=over(x,y,w,h) || active.size()==focus;
        active.add(new Target(x,y,w,h,click,right));
        return hovered;
    }
    void hint(String s){ hoverText=s; }
    void notifyUser(String s){ message=s; messageUntil=System.currentTimeMillis()+2900; }
    void pill(int x,int y,int w,int h,String label,Runnable click,boolean primary){
        boolean hover=hit(x,y,w,h,click);
        int inset=h>=25?3:1;
        if(primary)blend("ink","blue",x+2,y+inset,w-4,h-2*inset,tween("pill"+x+"."+y,hover));
        else buttonFace(x+2,y+inset,w-4,h-2*inset,hover);
        center(crop(label,w-8),x+w/2,y+(h-8)/2,primary?HudStyle.foreground():INK);
    }
    void round(int x,int y,int size,String symbol,String desc,Runnable click){
        if(symbol.equals("plus") || symbol.equals("minus"))repeats.add(active.size());
        boolean hover=hit(x,y,size,size,click);
        buttonFace(x,y,size,size,hover);
        int d=Math.max(3,(size-12)/2);icon(symbol,x+d,y+d,size-d*2);
    }
    private static final Identifier LOGO=Identifier.fromNamespaceAndPath("diversityhunter","textures/polaris.png");
    void header(String caption,Runnable back){
        if(back!=null)round(16,12,25,"back","返回",back);
        else effectIcon(LOGO,14,11,27);
        big(caption,46,19,1.31f,INK);
        round(376,12,24,"close","关闭",this::onClose);
    }
    void step(int x,int y,int w,String value,Runnable down,Runnable up){
        surface("well",x,y,w,21);
        round(x,y,21,"minus","减少",down);round(x+w-21,y,21,"plus","增加",up);
        center(value,x+w/2,y+7,INK);
    }
    boolean hasNotice(){return messageUntil>System.currentTimeMillis();}
    void escape(){onClose();}
    void onTop(){}
    void countLabel(int value,int right,int bottom){
        if(value<=1)return;
        String number=Integer.toString(value);
        float scale=HudStyle.simple?.84f:.70f;
        int width=(int)Math.ceil(measure(number)*scale);
        int x=right-width;
        if(HudStyle.simple)graphics.fill(x-2,bottom-9,right+1,bottom,0xc1101520);
        else color("solid",x-2,bottom-9,width+4,10,0x091323,.82);
        var pose=graphics.pose();pose.pushMatrix();
        pose.translate((float)x,bottom-7.5f);pose.scale(scale);
        text(number,0,0,WHITE);pose.popMatrix();
    }
    void clearKeyboard(){focus=-1;}
    void clearNotice(){messageUntil=0;hoverText="";}
    void releaseFocus(){setFocused(null);clearKeyboard();}
    private Target held;
    private int heldButton;
    private final Set<Integer> repeats=new HashSet<>();
    private boolean canRepeat,repeated,inside;
    private long nextRepeat;
    MouseButtonEvent local(MouseButtonEvent e){
        return new MouseButtonEvent((e.x()-offsetX)/scale,(e.y()-offsetY)/scale,e.buttonInfo());
    }
    private int startOfView(FieldLayout layout){
        var field=layout.box;
        if(!field.isFocused())return 0;
        String value=field.getValue();
        int cursor=Math.clamp(field.getCursorPosition(),0,value.length()),start=0;
        while(start<cursor && measure(value.substring(start,cursor))>layout.width-1)
            start=value.offsetByCodePoints(start,1);
        return start;
    }
    private int cursorAt(FieldLayout layout,double mouseX){
        String value=layout.box.getValue();
        int start=startOfView(layout);
        String visible=fit(value.substring(start),layout.width);
        int x=layout.x+(layout.centered?(layout.width-measure(visible))/2:0);
        int left=0;
        for(int i=0;i<visible.length();){
            int next=visible.offsetByCodePoints(i,1),right=measure(visible.substring(0,next));
            if(mouseX<x+(left+right)*.5)return start+i;
            left=right;i=next;
        }
        return start+visible.length();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(editor!=null)return editor.press(e);
        var ev=local(e);
        double x=ev.x(),y=ev.y();
        focus=-1;held=null;dragging=-1;
        for(var layout:layouts){
            var ed=layout.box;
            if(!ed.isVisible() || !ed.isMouseOver(x,y))continue;
            if(!ed.isFocused() && e.button()==0)clickSound();
            int cursor=cursorAt(layout,x);
            boolean consumed=super.mouseClicked(ev,twice);
            if(consumed && e.button()==0 && HudFont.ready()){
                if(twice){ed.moveCursorToStart(false);ed.moveCursorToEnd(true);}
                else ed.moveCursorTo(cursor,false);
            }
            return consumed;
        }
        setFocused(null);
        for(int i=active.size()-1;i>=0;i--){
            var t=active.get(i);
            if(!t.contains(x,y))continue;
            if((e.button()==0?t.left:e.button()==1?t.right:null)==null)return false;
            held=t;heldButton=e.button();inside=true;
            dragging=sliders.getOrDefault(i,-1);
            if(dragging>=0)adjustDrag(x);
            canRepeat=repeats.contains(i) && e.button()==0;
            repeated=false;nextRepeat=System.nanoTime()+360_000_000L;
            return true;
        }
        return false;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(editor!=null)return editor.release(e);
        var ev=local(e);
        var t=held;
        if(t==null || e.button()!=heldButton)return super.mouseReleased(ev);
        if(dragging>=0){
            adjustDrag(ev.x());held=null;dragging=-1;persist();clickSound();return true;
        }
        held=null;
        if(!repeated && t.contains(ev.x(),ev.y())){
            clickSound();(heldButton==0?t.left:t.right).run();
        }
        return true;
    }
    @Override public void tick(){
        super.tick();
        HudFont.warm();
        if(held!=null && canRepeat && inside && System.nanoTime()>=nextRepeat){
            if(!repeated)clickSound();
            repeated=true;held.left.run();nextRepeat=System.nanoTime()+75_000_000L;
        }
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(editor!=null)return editor.drag(e);
        if(dragging>=0){adjustDrag(local(e).x());return true;}
        if(held!=null){inside=held.contains(local(e).x(),local(e).y());return true;}
        if(e.button()==0 && HudFont.ready() && isDragging()){
            for(var layout:layouts)if(layout.box.isFocused() && layout.box.isVisible()){
                layout.box.moveCursorTo(cursorAt(layout,local(e).x()),true);
                return true;
            }
        }
        return super.mouseDragged(local(e),dx/scale,dy/scale);
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(editor!=null)return editor.key(key.key(),key.modifiers());
        if(key.key()==256){
            if(settings)toggleSettings();else escape();
            return true;
        }
        if(settings && focus>=0 && sliders.containsKey(focus) && (key.key()==263 || key.key()==262)){
            nudge(sliders.get(focus),key.key()==262?1:-1);return true;
        }
        if(key.key()==258 && !active.isEmpty()){
            setFocused(null);
            boolean backwards=(key.modifiers()&1)!=0;
            focus=backwards && focus<0?active.size()-1:Math.floorMod(focus+(backwards?-1:1),active.size());
            return true;
        }
        if(getFocused()==null){
            if(key.key()==72){onClose();return true;}
            if((key.key()==257 || key.key()==32) && focus>=0 && focus<active.size()){
                clickSound();active.get(focus).left.run();return true;
            }
        }
        return super.keyPressed(key);
    }
    private boolean editLayout(GuiGraphicsExtractor g,int mouseX,int mouseY){
        if(editor==null)return false;
        graphics=g;
        try{editor.render(g,mouseX,mouseY);}finally{graphics=null;}
        return true;
    }
    private void begin(GuiGraphicsExtractor g,int mouseX,int mouseY){
        long now=System.nanoTime();dt=Math.min(.08,(now-previous)/1e9);previous=now;
        mx=(int)Math.floor((mouseX-offsetX)/scale);
        my=(int)Math.floor((mouseY-offsetY)/scale);
        graphics=g;hoverText="";active.clear();sliders.clear();repeats.clear();
        g.pose().pushMatrix();g.pose().translate((float)offsetX,(float)offsetY);g.pose().scale(scale);
        surface("shadow",-20,-20,456,292);
        surface("pane",0,0,W,H);
        if(settings)preferences();else content();
        // EditBox owns keyboard input and selection. Draw its contents using the same face as labels.
        if(!settings && HudFont.ready()){
            for(var layout:layouts){
                var field=layout.box;
                if(!field.isVisible() || field.getValue().isEmpty() && !field.isFocused())continue;
                var value=field.getValue();
                int cursor=Math.clamp(field.getCursorPosition(),0,value.length());
                int start=startOfView(layout);
                String label=fit(value.substring(start),layout.width);
                int x=layout.x+(layout.centered?(layout.width-measure(label))/2:0);
                if(field.isFocused()){
                    int a=x+measure(value.substring(start,cursor));
                    String selected=field.getHighlighted();
                    if(!selected.isEmpty()){
                        int b=value.startsWith(selected,cursor)?a+measure(selected):a-measure(selected);
                        int left=Math.max(x,Math.min(a,b)),right=Math.min(layout.x+layout.width,Math.max(a,b));
                        if(right>left)graphics.fill(left,layout.y-2,right,layout.y+10,HudStyle.isDark()?0x6887bfff:0x4d3f78d5);
                    }
                    if((System.nanoTime()/500_000_000L&1)==0)graphics.fill(a,layout.y-2,a+1,layout.y+10,ink(INK));
                }
                text(label,x,layout.y,INK);
                field.setVisible(false);masked.add(field);
            }
        }
    }
    private void end(){
        for(var field:masked)field.setVisible(true);
        masked.clear();
        graphics.nextStratum();
        if(focus>=0 && focus<active.size()){
            var t=active.get(focus);
            color("selection",t.x,t.y,t.width,t.height,HudStyle.isDark()?0xe4f2ff:HudStyle.accent(),1);
        }
        if(held!=null && dragging<0 && inside){
            int inset=held.y==212 && held.height==28?3:held.height==26 && held.width>26?2:0;
            color("solid",held.x,held.y+inset,held.width,held.height-2*inset,
                HudStyle.isDark()?0xf1f8ff:0x0a1742,HudStyle.isDark()?.15:.14);
        }
        if(hasNotice()){
            if(settings)center(crop(message,182),200,222,INK);
            else center(crop(message,206),200,222,RED);
        }else if(!settings && !hoverText.isBlank()){
            text(crop(hoverText,265),16,222,DIM);
        }
        if(!settings)onTop();
        graphics.pose().popMatrix();graphics=null;
    }
    // #if 4
    @Override public void extractBackground(GuiGraphicsExtractor g){
        if(minecraft.level==null)super.extractBackground(g);
        else if(editor==null && !HudStyle.simple)extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g){
        if(editLayout(g,g.mouseX(),g.mouseY()))return;
        begin(g,g.mouseX(),g.mouseY());super.extractRenderState(g);end();
    }
    // #else
    @Override public void extractBackground(GuiGraphicsExtractor g,int mouseX,int mouseY,float delta){
        if(minecraft.level==null)super.extractBackground(g,mouseX,mouseY,delta);
        else if(editor==null && !HudStyle.simple)extractBlurredBackground(g);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float delta){
        if(editLayout(g,mouseX,mouseY))return;
        begin(g,mouseX,mouseY);super.extractRenderState(g,mx,my,delta);end();
    }
    // #end
}
