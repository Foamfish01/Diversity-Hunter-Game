package dhg.client;

import java.util.*;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.world.item.ItemStack;
import static dhg.client.GlassScreen.*;

/** A display only. None of the item slots are menu slots or have click handlers. */
final class TeammateHud {
    private record Member(String name,String health,float fraction,boolean available){}
    private record Effect(Identifier icon,String name,String level,String time){}
    private static final List<String> LEVELS=List.of("I","II","III","IV","V","VI","VII","VIII","IX","X");
    private final List<Effect> effects=new ArrayList<>();
    private int effectPage;
    private final Identifier first;
    private final Identifier poll;
    private final ItemStack[] slots=new ItemStack[41];
    private final List<Member> members=new ArrayList<>();
    private int selected,hand,ticks;
    private String pages;

    private static Identifier firstAction(MultiActionDialog page){
        return ((CustomAll)page.actions().getFirst().action().orElseThrow()).id();
    }
    TeammateHud(MultiActionDialog page){
        first=firstAction(page);
        String path=first.getPath();
        poll=Identifier.fromNamespaceAndPath(first.getNamespace(),path.substring(0,path.lastIndexOf('/')+1)+"sync");
        update(page);
    }
    void tick(ClientPacketListener connection){
        if(++ticks%20==0)connection.send(new ServerboundCustomClickActionPacket(poll,Optional.empty()));
    }
    void update(MultiActionDialog page){
        if(!first.equals(firstAction(page)))return;
        var body=page.common().body();
        members.clear();
        effects.clear();
        Arrays.fill(slots,ItemStack.EMPTY);
        selected=hand=-1;
        pages="";
        if(body.size()>7)return;
        String[] header=((PlainMessage)body.getFirst()).contents().getString().split(" ");
        if(header.length!=3)return;
        try{
            selected=Integer.parseInt(header[0]);
            hand=Integer.parseInt(header[1]);
            pages=header[2];
            for(int i=1;i<body.size()-1;i++){
                String[] row=((PlainMessage)body.get(i)).contents().getString().split("    ",2);
                if(row.length!=2 || i>page.actions().size())return;
                String[] hp=row[1].split(" ")[0].split("/");
                boolean available=hp.length==2;
                float ratio=available?Float.parseFloat(hp[0])/Math.max(1f,Float.parseFloat(hp[1])):0;
                members.add(new Member(row[0],row[1],Math.clamp(ratio,0f,1f),available));
            }
            if(selected<0 || selected>=members.size())return;
            for(Component entry:((PlainMessage)body.getLast()).contents().getSiblings()){
                if(entry.getStyle().getHoverEvent() instanceof HoverEvent.ShowText info){
                    String[] parts=info.value().getString().split(" ",3);
                    if(parts.length!=3)continue;
                    var id=Identifier.tryParse(parts[0]);
                    if(id==null)continue;
                    int level=Integer.parseInt(parts[1]);
                    var icon=Identifier.fromNamespaceAndPath(id.getNamespace(),"textures/mob_effect/"+id.getPath()+".png");
                    effects.add(new Effect(icon,entry.getString(),level>0 && level<=LEVELS.size()?LEVELS.get(level-1):parts[1],parts[2]));
                    continue;
                }
                if(!(entry.getStyle().getHoverEvent() instanceof HoverEvent.ShowItem item))continue;
                int index=Integer.parseInt(entry.getString());
                if(index>=0 && index<slots.length)slots[index]=item.item().create();
            }
            effects.sort(Comparator.comparing(Effect::icon));
        }catch(NumberFormatException invalid){
            members.clear();
            selected=-1;
        }
    }
    void draw(HunterHud ui){
        ui.header("队友",()->ui.route("返回比赛"));
        if(!pages.equals("1/1")){
            if(ui.has("上一页"))ui.round(96,13,22,"back","上一页",()->ui.route("上一页"));
            ui.center(pages,143,20,DIM);
            if(ui.has("下一页"))ui.round(168,13,22,"arrow","下一页",()->ui.route("下一页"));
        }
        for(int i=0;i<members.size();i++){
            var m=members.get(i);
            int y=47+i*32,k=i;
            boolean hot=m.available && ui.hit(16,y,132,29,()->ui.route(k));
            if(m.available)ui.buttonFace(16,y,132,29,hot);
            else ui.surface("well",16,y,132,29);
            if(i==selected)ui.surface("focus",16,y,132,29);
            ui.face(m.name,22,y+5,19);
            ui.text(ui.crop(m.name,94),47,y+4,i==selected?DEEP:INK);
            int w=Math.min(45,91-ui.measure(m.health));
            if(m.available && w>8){
                ui.color("solid",47,y+19,w,4,ui.ink(DIM),.22);
                ui.color("solid",47,y+19,Math.max(1,Math.round(w*m.fraction)),4,
                    m.fraction<=.3f?0xe44546:0x16aa78,1);
            }
            ui.right(ui.crop(m.health,94),141,y+17,m.available && m.fraction<=.3f?RED:INK);
        }
        if(selected<0 || selected>=members.size()){
            if(members.isEmpty())ui.center("暂无在线队友",208,122,DIM);
            else ui.center("队友暂不可用",277,122,DIM);
        }else{
            ui.surface("frost",154,47,246,158);
            ui.text("护甲",164,62,DIM);
            for(int i=0;i<4;i++)slot(ui,36+i,194+i*26,54);
            ui.divider(311,58,16);
            ui.text("副手",329,62,DIM);
            slot(ui,40,369,54);
            for(int i=0;i<27;i++)slot(ui,i+9,161+i%9*26,85+i/9*26);
            ui.line(162,167,230);
            for(int i=0;i<9;i++)slot(ui,i,161+i*26,174);
            drawEffects(ui);
        }
        ui.secondary(248,213,60,"刷新",()->ui.route("刷新"));
        ui.action("返回比赛",()->ui.route("返回比赛"));
    }
    private void drawEffects(HunterHud ui){
        boolean paged=effects.size()>3;
        int perPage=paged?2:3;
        int count=Math.max(1,Math.ceilDiv(effects.size(),perPage));
        effectPage=Math.min(effectPage,count-1);
        if(paged){
            ui.round(16,215,22,"back","上一组",()->effectPage=(effectPage+count-1)%count);
            ui.round(216,215,22,"arrow","下一组",()->effectPage=(effectPage+1)%count);
        }
        int width=paged?86:effects.size()==3?75:112;
        for(int i=0;i<perPage && effectPage*perPage+i<effects.size();i++){
            var effect=effects.get(effectPage*perPage+i);
            int x=(paged?43:18)+i*width;
            ui.effectIcon(effect.icon,x,217,18);
            String suffix=" "+effect.level;
            ui.text(ui.crop(effect.name,width-25-ui.measure(suffix))+suffix,x+22,215,INK);
            ui.text(effect.time,x+22,228,DIM);
        }
    }
    private void slot(HunterHud ui,int index,int x,int y){
        var item=slots[index];
        boolean hot=!item.isEmpty() && ui.over(x,y,24,24);
        ui.surface(hot?"hot":"slot",x,y,24,24);
        if(index==hand)ui.surface("focus",x,y,24,24);
        if(item.isEmpty())return;
        ui.stack(item,x+3,y+2,18);
        ui.countLabel(item.getCount(),x+23,y+22);
        if(item.isDamaged()){
            ui.color("solid",x+4,y+20,16,2,0x102438,.9);
            ui.color("solid",x+4,y+20,Math.max(1,Math.round(item.getBarWidth()*16f/13)),2,item.getBarColor(),1);
        }
    }
}
