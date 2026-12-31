package dhg.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import static dhg.client.GlassScreen.*;

/** Edits a local snapshot. No preferences or game data change until Save. */
final class HudLayoutEditor {
    private static final int BAR=376;
    private final GlassScreen ui;
    private HudLayout draft=HudStyle.layout;
    private HudLayout.Frame frame;
    private boolean badges,topBar,dragging,resize,snapX,snapY;
    private float grabX,grabY,startX,barX,barY,zoom;
    private int w,h,initialSize,held=-1;
    HudLayoutEditor(GlassScreen ui){this.ui=ui;}
    private HudLayout.Box box(){return frame.get(badges);}
    private int size(){return badges?draft.playerSize():draft.size();}
    private void detach(){
        if(badges && draft.linked())draft=draft.move(true,frame,w,h,box().center(),box().top());
    }
    private void changeSize(int value){
        detach();draft=draft.resize(badges,value);
    }
    private void move(float center,float top,boolean snap){
        float vertical=top+box().height()/2;
        snapX=snap && Math.abs(center-w/2f)<4;
        snapY=snap && Math.abs(vertical-h/2f)<4;
        if(snapX)center=w/2f;
        if(snapY)top=(h-box().height())/2;
        draft=draft.move(badges,frame,w,h,center,top);
    }
    private void button(int index){
        switch(index){
            case 0 -> badges=false;
            case 1 -> badges=true;
            case 2 -> changeSize(size()-5);
            case 3 -> changeSize(100);
            case 4 -> changeSize(size()+5);
            case 5 -> {badges=true;if(draft.linked())detach();else draft=draft.link(frame,w,h);}
            case 6 -> {draft=HudLayout.DEFAULT;badges=false;topBar=false;}
            case 7 -> ui.finishLayout(null);
            case 8 -> ui.finishLayout(draft);
        }
    }
    private static final int[] EDGES={5,48,114,138,183,207,258,294,330,371};
    private int tool(double x,double y){
        if(y<barY+3*zoom || y>=barY+29*zoom)return -1;
        double p=(x-barX)/zoom;
        for(int i=0;i<EDGES.length-1;i++)if(p>=EDGES[i] && p<EDGES[i+1])return i;
        return -1;
    }
    private boolean grip(HudLayout.Box b,double x,double y){
        return Math.abs(x-b.right())<=6 && Math.abs(y-b.bottom())<=6;
    }
    private int target(double x,double y){
        if(box().contains(x,y) || grip(box(),x,y))return badges?1:0;
        if(frame.strip().contains(x,y))return 0;
        if(frame.badges().contains(x,y))return 1;
        return -1;
    }
    boolean press(MouseButtonEvent e){
        if(frame==null || e.button()!=0)return true;
        held=tool(e.x(),e.y());
        if(held>=0)return true;
        int index=target(e.x(),e.y());
        if(index<0)return true;
        badges=index==1;
        var b=box();resize=grip(b,e.x(),e.y());
        startX=(float)e.x();initialSize=size();
        grabX=startX-b.center();grabY=(float)e.y()-b.top();
        dragging=true;
        return true;
    }
    boolean drag(MouseButtonEvent e){
        if(!dragging || e.button()!=0)return true;
        if(resize)changeSize(initialSize+(int)Math.round((e.x()-startX)*200/302));
        else move((float)e.x()-grabX,(float)e.y()-grabY,(e.modifiers()&4)==0);
        return true;
    }
    boolean release(MouseButtonEvent e){
        if(e.button()!=0)return true;
        if(dragging){
            dragging=false;resize=snapX=snapY=false;ui.clickSound();
        }else if(held>=0 && held==tool(e.x(),e.y())){
            ui.clickSound();button(held);
        }
        held=-1;
        return true;
    }
    boolean wheel(double x,double y,double dy){
        if(frame==null || dy==0 || dragging)return true;
        int index=target(x,y);
        if(index>=0)badges=index==1;
        changeSize(size()+(dy>0?5:-5));return true;
    }
    boolean key(int key,int mods){
        if(key==256){ui.finishLayout(null);return true;}
        if(frame==null || dragging)return true;
        int d=(mods&1)==0?1:5;
        switch(key){
            case 258 -> badges=!badges;
            case 257,335 -> ui.finishLayout(draft);
            case 262,263,264,265 -> move(box().center()+(key==262?d:key==263?-d:0),
                    box().top()+(key==264?d:key==265?-d:0),false);
            case 61,334 -> changeSize(size()+5);
            case 45,333 -> changeSize(size()-5);
            case 268 -> button(6);
        }
        return true;
    }
    private void outline(HudLayout.Box b,boolean current,boolean hover){
        int x=Math.round(b.left()),y=Math.round(b.top()),r=Math.round(b.right()),bottom=Math.round(b.bottom());
        int c=current?HudStyle.accent():0xffffff;
        var g=ui.graphics;
        int line=((current?245:hover?210:125)<<24)|c;
        g.fill(x-2,y-2,r+2,y-1,line);g.fill(x-2,bottom+1,r+2,bottom+2,line);
        g.fill(x-2,y-1,x-1,bottom+1,line);g.fill(r+1,y-1,r+2,bottom+1,line);
        if(current){
            g.fill(r-4,bottom-4,r+4,bottom+4,0xff000000|c);
            g.fill(r-2,bottom-2,r+2,bottom+2,0xffffffff);
        }
    }
    void render(GuiGraphicsExtractor g,int mx,int my){
        w=g.guiWidth();h=g.guiHeight();
        g.fill(0,0,w,h,0x51061120);
        frame=CompassHud.editPreview(ui,draft);
        if(snapX)g.fill(w/2,0,w/2+1,h,0xb3ffffff);
        if(snapY)g.fill(0,h/2,w,h/2+1,0xb3ffffff);
        int over=target(mx,my);
        outline(frame.get(!badges),false,over==(badges?0:1));
        outline(box(),true,false);
        zoom=Math.min(1.4f,Math.min((w-12f)/BAR,h/298f));
        zoom=Math.max(.1f,zoom);
        float band=42*zoom;
        if(held<0){
            boolean low=frame.strip().bottom()>h-band || frame.badges().bottom()>h-band;
            boolean high=frame.strip().top()<band || frame.badges().top()<band;
            if(low && !high)topBar=true;
            if(high && !low)topBar=false;
        }
        barX=(w-BAR*zoom)/2;
        if(held<0)barY=topBar?7*zoom:h-39*zoom;
        if(dragging && Math.abs(my-(barY+16*zoom))<22*zoom)return;
        if(!dragging && held<0 && Math.min(frame.strip().top(),frame.badges().top())<band && Math.max(frame.strip().bottom(),frame.badges().bottom())>h-band)
            barY=(h-32*zoom)/2;
        var pose=g.pose();pose.pushMatrix();pose.translate(barX,barY);pose.scale(zoom);
        ui.pane(0,0,BAR,32,1);
        int hover=tool(mx,my);
        String[] labels={"罗盘","玩家标记","",size()+"%","",draft.linked()?"拆分":"跟随","重置","取消","保存"};
        for(int k=0;k<labels.length;k++){
            int l=EDGES[k],r=EDGES[k+1],c=(l+r)/2;
            boolean selected=k==(badges?1:0);
            if(k==8)ui.surface("ink",l+1,5,r-l-2,22);
            else if(selected || hover==k)ui.surface(selected?"hot":"milk",l+1,5,r-l-2,22);
            if(k==2 || k==4)ui.icon(k==2?"minus":"plus",c-6,10,12);
            else ui.center(labels[k],c,12,k==8?HudStyle.foreground():selected?DEEP:INK);
        }
        ui.divider(114,9,14);ui.divider(207,9,14);
        pose.popMatrix();
    }
}
