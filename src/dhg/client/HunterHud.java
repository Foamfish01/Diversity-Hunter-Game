package dhg.client;

import java.util.*;
import java.util.regex.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.*;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.world.item.*;

/** A view over the existing one-use dialog routes, compatible with 0.1.0 servers. */
public final class HunterHud extends GlassScreen {
    private final MultiActionDialog page;
    final List<String> labels, lines;
    private final String name;
    private final boolean homePage;
    private final Map<String,EditBox> fields=new LinkedHashMap<>();
    private final GearPicker picker;
    private final TeammateHud teammates;
    private boolean sent;
    private int draftGoal=-1;
    private boolean percentage;
    private int byCount=1, byPercent=50;
    private long requestedAt;
    private static final String[] GOALS={"穿过任意传送门","进入下界","进入末地","击杀末影龙"};
    private static final Pattern DIGITS=Pattern.compile("[0-9]+");

    public static boolean warmAssets(){return warmNext() && GearPicker.prepare(64);}
    public static boolean accepts(MultiActionDialog page){
        return page.common().externalTitle().map(c->switch(c.getString()){
                case "dhg:hud","dhg:ready" -> true;
                case "dhg:team","dhg:team_sync" -> !page.actions().isEmpty() && page.common().body().size()>=2;
                default -> false;
            }).orElse(false)
            && page.actions().size()<=13 && page.common().body().size()<=12 && page.common().inputs().size()<=3
            && page.common().inputs().stream().allMatch(i->i.control() instanceof TextInput)
            && page.common().body().stream().allMatch(b->b instanceof PlainMessage)
            && page.actions().stream().allMatch(a->a.action().orElse(null) instanceof CustomAll c
                && c.id().getNamespace().equals("diversityhunter"));
    }
    /** A late reply must never reopen the panel or replace a different teammate's inventory. */
    public static boolean applyUpdate(net.minecraft.client.gui.screens.Screen current,MultiActionDialog page){
        if(!page.common().externalTitle().orElseThrow().getString().equals("dhg:team_sync"))return false;
        if(current instanceof HunterHud hud && !hud.sent && hud.teammates!=null)hud.teammates.update(page);
        return true;
    }
    public HunterHud(MultiActionDialog page){
        super(page.common().title());
        this.page=page;
        name=title.getString();
        // Older hosts still send the previous Chinese title for the lobby and live page.
        homePage=name.equals(dhg.Brand.NAME) || name.contains("猎人游戏");
        labels=page.actions().stream().map(a->a.button().label().getString()).toList();
        lines=page.common().body().stream().map(b->((PlainMessage)b).contents().getString()).toList();
        teammates=page.common().externalTitle().map(c->c.getString().equals("dhg:team")).orElse(false)
            ?new TeammateHud(page):null;
        picker=initial("items")!=null && initial("effects")!=null && has("保存配置") ?
            new GearPicker(this,initial("items"),initial("effects"),name.contains("猎人")):null;
        if(has("保存目标")){
            for(int i=0;i<4;i++)if(label(i).startsWith("✓"))draftGoal=i;
            String value=initial("quota");
            if(value!=null && value.matches("[0-9]{1,4}%?")){
                percentage=value.endsWith("%");
                if(percentage)byPercent=Integer.parseInt(value.replace("%",""));
                else byCount=Integer.parseInt(value);
            }
        }
        if(picker!=null && !lines.isEmpty() && !line(0).startsWith("物品*"))notifyUser(lines.getLast());
        else if(homePage && lines.size()>2 && !lines.getLast().startsWith("已选择")
                && !lines.getLast().startsWith("已准备 ") && !lines.getLast().startsWith("未准备 "))
            notifyUser(lines.getLast());
    }
    String initial(String key){
        for(var i:page.common().inputs()) if(i.key().equals(key))return ((TextInput)i.control()).initial();
        return null;
    }
    boolean has(String label){return labels.contains(label);}
    private String line(int n){return n<lines.size()?lines.get(n):"";}
    private String label(int n){return n<labels.size()?labels.get(n):"";}
    private static String count(String s){
        var found=DIGITS.matcher(s);return found.find()?found.group():"0";
    }
    private void send(int index,CompoundTag values){
        if(sent || index<0 || index>=labels.size() || minecraft.getConnection()==null)return;
        sent=true;
        var action=(CustomAll)page.actions().get(index).action().orElseThrow();
        minecraft.getConnection().send(new ServerboundCustomClickActionPacket(action.id(), Optional.of(values)));
        String intent=label(index);
        if(intent.equals("确认开始")||intent.equals("确认强制开始")||intent.equals("确认结束")||intent.endsWith("格")||intent.equals("自动追踪最近"))onClose();
        else requestedAt=System.nanoTime();
    }
    @Override public void tick(){
        super.tick();
        if(teammates!=null && !sent && !settingsOpen() && minecraft.getConnection()!=null)
            teammates.tick(minecraft.getConnection());
        if(requestedAt!=0 && System.nanoTime()-requestedAt>5_000_000_000L){
            requestedAt=0;notifyUser("响应超时，请按 H 重新打开");
        }
    }
    void route(int index){
        var tag=new CompoundTag();
        fields.forEach((key,box)->tag.putString(key,box.getValue()));
        send(index,tag);
    }
    void route(String label){route(labels.indexOf(label));}
    void save(String items,String effects){
        var tag=new CompoundTag();tag.putString("items",items);tag.putString("effects",effects);
        send(labels.indexOf("保存配置"),tag);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice){
        if(picker!=null && !settingsOpen() && event.button()==0 && picker.press(local(event))){
            releaseFocus();return true;
        }
        return super.mouseClicked(event,twice);
    }
    @Override public boolean mouseDragged(MouseButtonEvent event,double dx,double dy){
        if(picker!=null && picker.drag(local(event)))return true;
        return super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent event){
        if(picker!=null && picker.release(local(event)))return true;
        return super.mouseReleased(event);
    }
    @Override void onTop(){if(picker!=null)picker.ghost();}
    @Override void escape(){
        if(picker!=null && picker.escape())return;
        if(homePage || sent)onClose();else back();
    }
    private void back(){
        for(String key:List.of("返回比赛","返回大厅","返回规则","返回编辑"))if(has(key)){route(key);return;}
        onClose();
    }
    @Override void createEditors(){
        if(picker!=null){picker.createEditors();return;}
        var old=new HashMap<>(fields);
        fields.clear();
        int i=0;
        for(var input:page.common().inputs()){
            var t=(TextInput)input.control();
            int y=input.key().equals("delay")?142:63+i*44;
            String value=old.containsKey(input.key())?old.get(input.key()).getValue():t.initial();
            if("quota".equals(input.key())){
                if(!old.containsKey(input.key()))value=""+(percentage?byPercent:byCount);
                fields.put("quota",edit(310,173,47,"",4,value));continue;
            }
            var box=edit(309,y+7,48,"",t.maxLength(),value);
            fields.put(input.key(),box);i++;
        }
    }
    @Override void content(){
        settingsButton();
        if(teammates!=null){teammates.draw(this);return;}
        if(picker!=null){picker.draw();return;}
        if(homePage){
            if(label(0).contains("猎人"))lobby();else inGame();
        } else if(name.equals("胜利目标"))goals();
        else if(name.equals("比赛规则"))rules();
        else if(name.equals("赛后换图"))rotation();
        else if(name.endsWith("阵营预览"))preview();
        else if(!fields.isEmpty())numbers();
        else if(name.startsWith("在线名单"))roster();
        else if(name.startsWith("追踪目标"))tracker();
        else if(name.equals("确认开局") || name.equals("强制开始") || name.equals("结束比赛"))confirm();
        else fallback();
    }
    private Item goalItem(int i){
        return switch(i){case 0->Items.FLINT_AND_STEEL;case 1->Items.NETHERRACK;case 2->Items.ENDER_EYE;default->Items.DRAGON_HEAD;};
    }
    private int currentGoal(){
        for(int i=0;i<4;i++)if(line(1).contains(GOALS[i]))return i;
        return 3;
    }
    private void team(int i,int x){
        String who=i==0?"猎人":"逃生者";
        String action=who+"装备与效果";
        boolean chosen=label(i).startsWith("✓"),admin=has(action);
        boolean preview=chosen && has("本队装备与队友");
        boolean hover=hit(x,48,preview?108:187,admin||preview?65:96,()->route(i));
        double progress=tween("role"+i,hover);
        panorama(x,48,96,i,progress,chosen);
        big(who,x+14,63,1.62f,WHITE);
        if(chosen){
            int cx=x+21+Math.round(measure(who)*1.62f);
            color("swatch",cx,61,15,15,0x0a172a,.68);color("check",cx+1,62,13,13,0xffffff,1);
        }
        whiteIcon("people",x+13,85,12);
        text(count(label(i))+" 人",x+31,87,WHITE);
        if(preview && minecraft.getConnection()!=null){
            boolean heads=hit(x+108,48,79,65,()->route("本队装备与队友"));
            int shown=0;
            for(var info:minecraft.getConnection().getOnlinePlayers()){
                if(TeamNames.role(info.getProfile().name())!=i+1)continue;
                int xx=x+154-shown*19;
                surface(heads?"white":"milk",xx-2,80,19,19);
                PlayerFaceExtractor.extractRenderState(graphics,info.getSkin(),xx,82,15);
                if(++shown==3)break;
            }
        }
        boolean kit=admin||preview;
        boolean hot=kit?hit(x,113,187,31,()->route(admin?action:"本队装备与队友")):hover;
        double v=tween("kit"+i,hot);
        color("solid",x+7,115,173,22,0xffffff,.13+v*.15);
        color("selection",x+7,115,173,22,0xffffff,.34+v*.44);
        if(kit){
            whiteIcon("cube",x+13,120,12);text(admin?"装备与效果":"预览",x+31,122,WHITE);
            whiteIcon("arrow",x+161,120,12);
        }else{
            text(chosen?"已加入":"加入阵营",x+13,122,WHITE);
            if(!chosen)whiteIcon("arrow",x+159,119,14);
        }
    }
    private String[] readiness(){
        if (minecraft.level != null) {
            var team = minecraft.level.getScoreboard().getPlayerTeam("dhg_ready");
            if (team != null) {
                String value = team.getPlayerPrefix().getString();
                if (value.startsWith("已准备 ") && value.contains("\n")) return value.split("\n",2);
            }
        }
        return new String[]{line(2), line(3).startsWith("未准备 ") ? line(3).substring(4).trim() : ""};
    }
    private void lobby(){
        header(dhg.Brand.NAME,null);
        String status=line(0).split("/")[0].trim();
        boolean preparing=line(2).startsWith("已准备 ");
        if(preparing)status=readiness()[0];
        int x=46+Math.round(measure(dhg.Brand.NAME)*1.31f)+12;
        color("swatch",x,22,4,4,0x21a773,1);text(crop(status,232-x),x+10,20,DIM);
        boolean names=hit(247,12,84,24,()->route(3));
        buttonFace(247,12,84,24,names);
        icon("people",256,17,14);text("在线名单",276,20,INK);
        team(0,16);team(1,213);
        int goal=currentGoal();boolean admin=has("胜利目标");
        if(admin)buttonFace(16,155,174,42,hit(16,155,174,42,()->route("胜利目标")));
        else surface("white",16,155,248,42);
        stack(new ItemStack(goalItem(goal)),29,166,20);
        String req=line(1).contains("达成")?count(line(1))+(line(1).contains("%")?"%":" 人"):"";
        text("胜利目标",58,165,DIM);
        right(req,admin?161:248,165,DEEP);
        text(GOALS[goal],58,179,INK);
        if(admin)icon("arrow",168,170,12);
        utilityBar(admin?198:272,admin?97:128,"settings","比赛规则",()->route(admin?"比赛规则":"查看规则"));
        if(admin)utilityBar(303,97,"cycle","赛后换图",()->route("赛后换图"));
        boolean watching=label(2).startsWith("✓");
        boolean hoverEye=hit(16,212,72,28,()->route(2));
        if(watching)blend("ink","blue",16,215,72,22,tween("watching",hoverEye));
        else buttonFace(16,215,72,22,hoverEye);
        icon(watching?"check":"eye",24,220,12);
        text("观战 "+count(label(2)),40,222,watching?HudStyle.foreground():INK);
        if(preparing && (!admin || !hasNotice())){
            boolean prepared=has("取消准备");
            if(prepared || has("准备")){
                String choice=prepared?"取消准备":"准备";
                if(admin)pill(92,212,73,28,choice,()->route(choice),!prepared);
                else action(choice,()->route(choice));
            }
            if(has("强制开始"))secondary(230,213,72,"强制开始",()->route("强制开始"));
        }
        if(has("开始比赛")){
            boolean play=hit(310,212,90,28,()->route("开始比赛"));
            blend("ink","blue",310,215,90,22,tween("start",play));
            icon("play",325,221,10);text("开始比赛",341,222,HudStyle.foreground());
        }
    }
    private void utilityBar(int x,int w,String symbol,String label,Runnable run){
        boolean hover=hit(x,155,w,42,run);
        buttonFace(x,155,w,42,hover);
        int start=x+(w-measure(label)-21)/2;
        icon(symbol,start,169,14);text(label,start+21,172,INK);
    }
    private void utility(int x,int y,int w,String symbol,String label,Runnable run){
        boolean hover=hit(x,y,w,43,run);
        buttonFace(x,y,w,43,hover);
        int start=x+(w-measure(label)-24)/2;
        icon(symbol,start,y+12,18);text(label,start+24,y+18,INK);
    }
    private void inGame(){
        header("比赛中",null);
        text(crop(line(0).replace("比赛中","").trim(),213),117,21,DIM);
        surface("aqua",16,49,384,80);
        stack(new ItemStack(goalItem(currentGoal())),323,69,36);
        text("本局目标",33,66,DEEP);
        big(line(1).replaceFirst("^目标\\s*",""),33,88,1.5f,INK);
        int count=2+(has("追踪对手")?1:0)+(has("队友")?1:0);
        int x=16,w=(384-8*(count-1))/count;
        if(has("队友")){utility(x,142,w,"cube","队友",()->route("队友"));x+=w+8;}
        if(has("追踪对手")){utility(x,142,w,"mark","追踪对手",()->route("追踪对手"));x+=w+8;}
        utility(x,142,w,"people","比赛名单",()->route("比赛名单"));x+=w+8;
        utility(x,142,400-x,"settings","本局规则",()->route("本局规则"));
        if(has("结束比赛"))secondary(16,213,72,"结束比赛",()->route("结束比赛"));
        action("继续游戏",this::onClose);
    }
    private void switchQuota(boolean ratio){
        if(percentage==ratio)return;
        var box=fields.get("quota");
        try {
            int n=Integer.parseInt(box.getValue());
            if(percentage)byPercent=Math.clamp(n,1,100);else byCount=Math.clamp(n,1,1000);
        }catch(NumberFormatException ignored){}
        percentage=ratio;
        box.setValue(""+(ratio?byPercent:byCount));
        setFocused(null);
    }
    private void saveGoal(){
        int max=percentage?100:1000;
        String value=fields.get("quota").getValue();
        if(!value.matches("[0-9]{1,4}") || Integer.parseInt(value)<1 || Integer.parseInt(value)>max){
            notifyUser(percentage?"请输入 1–100%":"请输入 1–1000 人");return;
        }
        var data=new CompoundTag();
        data.putString("quota",value+(percentage?"%":""));
        data.putString("goal",""+draftGoal);
        send(labels.indexOf("保存目标"),data);
    }
    private void goals(){
        header("胜利目标",this::back);
        boolean editable=fields.containsKey("quota") && draftGoal>=0;
        surface("white",16,48,384,100);
        divider(208,57,82);
        line(28,98,168);line(220,98,168);
        for(int i=0;i<4;i++){
            int k=i,x=16+i%2*192,y=48+i/2*50;
            boolean selected=editable?draftGoal==i:label(i).startsWith("✓");
            boolean over=hit(x+2,y+2,188,46,()->{if(editable)draftGoal=k;else route(k);});
            double v=tween("win"+k,over);
            if(selected || v>0)color("solid",x+4,y+4,184,42,HudStyle.colors[0],selected?.20:.10*v);
            hero(goalItem(i),x+14,y+15,20);
            text(GOALS[i],x+46,y+21,INK);
            if(selected){icon("badge",x+161,y+18,14);icon("check",x+163,y+20,10);}
        }
        if(!editable)return;
        text("逃生者达标",16,173,INK);
        segment(92,166,131,new String[]{"人数","百分比"},percentage?1:0,i->switchQuota(i==1));
        var field=fields.get("quota");
        int limit=percentage?100:1000;
        step(282,166,102,"",()->change(field,-1,1,limit),()->change(field,1,1,limit));
        text(percentage?"%":"人",389,173,DIM);
        if(!hasNotice() && draftGoal==3)text("屠龙时在末地存活",16,222,DIM);
        action("保存目标",this::saveGoal);
    }
    private void metric(int x,int y,String label,String value){
        text(label,x,y,DIM);
        right(crop(value,103),x+158,y,INK);
    }
    private void rules(){
        header("比赛规则",this::back);
        String[] lives=line(0).replaceFirst("^生命\\s*","").split("/");
        String[] time=line(1).split("/"),tracking=line(2).split("/"),gear=line(3).split("/");
        surface("white",16,48,384,102);
        divider(208,60,78);
        for(int i=0;i<2;i++){
            int x=16+192*i;
            String key=i==0?"生命与重连":"时限与人数";
            boolean hover=hit(x+2,50,188,98,has(key)?()->route(key):null);
            if(hover)surface("milk",x+4,52,184,94);
            stack(new ItemStack(i==0?Items.GOLDEN_APPLE:Items.CLOCK),x+14,60,16);
            text(key,x+38,64,INK);
            if(has(key))icon("arrow",x+164,62,12);
        }
        metric(32,86,"猎人",part(lives,0).replace("猎人","").trim());
        metric(32,105,"逃生者",part(lives,1).replace("逃生者","").trim());
        metric(32,124,"掉线宽限",part(time,0).replace("掉线宽限","").trim());
        metric(224,86,"时限",part(time,1).split("，")[0]);
        metric(224,105,part(gear,1).contains("%")?"达标比例":"达标人数",part(gear,1).replace("非屠龙目标需","").trim());
        metric(224,124,"附近范围",part(tracking,1).replace("附近范围","").trim());
        String[] channels=line(4).split("/");
        String[] captions={"追踪阵营","重生补给","队内文字","队内语音"};
        for(int i=0;i<captions.length;i++){
            int x=16+i%2*192,y=159+i/2*38;
            String key="切换"+captions[i];
            boolean editable=has(key);
            boolean hover=hit(x,y,192,36,editable?()->route(key):null);
            if(hover)surface("milk",x,y,192,36);
            var item=switch(i){case 0->Items.COMPASS;case 1->Items.CHEST;case 2->Items.PAPER;default->Items.GOAT_HORN;};
            stack(new ItemStack(item),x+14,y+10,16);
            text(captions[i],x+38,y+14,INK);
            if(i==0){
                right(part(tracking,0),x+(editable?158:176),y+14,DEEP);
                if(editable)icon("cycle",x+164,y+12,12);
            }else{
                boolean enabled=(i==1?part(gear,0):part(channels,i-2)).endsWith("开");
                if(editable)switchControl(x+152,y+12,enabled);
                else right(enabled?"开启":"关闭",x+176,y+14,DIM);
            }
        }
        line(32,196,352);
    }
    private static String part(String[] parts,int n){return parts.length>n?parts[n].trim().replaceAll(" +"," "):"";}
    private void change(EditBox box,int delta,int min,int max){
        try{box.setValue(""+Math.clamp((long)Integer.parseInt(box.getValue())+delta,min,max));}
        catch(NumberFormatException e){box.setValue(""+min);}
    }
    private void numberRow(int y,String caption,String desc,EditBox box,int min,int max,int increment){
        text(caption,32,y+15,INK);
        if(!desc.isBlank())text(desc,151,y+15,DIM);
        surface("well",282,y+9,102,21);
        round(282,y+9,21,"minus","减少",()->change(box,-increment,min,max));
        round(363,y+9,21,"plus","增加",()->change(box,increment,min,max));
    }
    private void numbers(){
        header(name,this::back);
        surface("white",16,48,384,142);line(32,96,352);line(32,140,352);
        boolean lives=name.startsWith("生命");
        boolean percent=!lives && ((TextInput)page.common().inputs().get(1).control()).label().getString().contains("%");
        int[] max=lives?new int[]{100,100,3600}:new int[]{1440,percent?100:1000,4096};
        String[] sub=lives?new String[]{"0 为无限","0 为无限","超时出局"}:new String[]{"0 为不限时","",""};
        int i=0;
        for(var input:page.common().inputs()){
            var t=(TextInput)input.control();
            numberRow(55+i*44,t.label().getString(),sub[i],fields.get(input.key()),!lives&&i>0?1:0,max[i],1);i++;
        }
        action("保存规则",()->route("保存规则"));
    }
    private void rotation(){
        header("赛后换图",this::back);
        if(fields.isEmpty()){
            stack(new ItemStack(Items.GRASS_BLOCK),192,74,32);
            center(line(0),208,123,INK);
            center(line(1),208,142,DIM);
            action("返回大厅",this::back);
        }else{
            surface("white",16,49,384,70);
            stack(new ItemStack(Items.GRASS_BLOCK),30,65,36);
            text(line(0),82,64,INK);text(line(1),82,81,line(1).contains("ZIP")?INK:RED);text(line(2),82,97,DIM);
            String timer = line(2).contains("全员退出") ? "空服等待时间" : "重启倒计时";
            numberRow(134,timer,"5 至 300 秒",fields.get("delay"),5,300,5);
            if(has("关闭换图"))secondary(16,213,72,"关闭换图",()->route("关闭换图"));
            if(has("取消本次重启"))secondary(16,213,92,"取消本次重启",()->route("取消本次重启"));
            String action=has("保存倒计时")?"保存倒计时":"确认启用换图";
            action(action,()->route(action));
        }
    }
    void face(String player,int x,int y,int size){
        var info=minecraft.getConnection()==null?null:minecraft.getConnection().getPlayerInfo(player);
        if(info!=null)PlayerFaceExtractor.extractRenderState(graphics,info.getSkin(),x,y,size);
        else icon("people",x,y,size);
    }
    private void preview(){
        header(name,this::back);
        int members=1;
        while(members<lines.size()&&!line(members).startsWith("本队在线 "))members++;
        surface("white",16,48,215,156);
        surface("white",239,48,161,156);
        text(line(0).replace("    1/1",""),27,59,DEEP);
        text(line(members).replace("    1/1",""),249,59,DEEP);
        for(int i=1;i<members;i++){
            int y=78+(i-1)*25;
            String row=line(i);
            int split=row.lastIndexOf("    ");
            if(split<0){text(crop(row,180),27,y+4,DIM);continue;}
            String detail=row.substring(split+4);
            var message=((PlainMessage)page.common().body().get(i)).contents();
            if(message.getStyle().getHoverEvent() instanceof HoverEvent.ShowText hint){
                Identifier id=Identifier.tryParse(hint.value().getString());
                if(id!=null && detail.startsWith("×")){
                    if(BuiltInRegistries.ITEM.containsKey(id))stack(new ItemStack(BuiltInRegistries.ITEM.getValue(id)),26,y,17);
                }else if(id!=null)effectIcon(Identifier.fromNamespaceAndPath(id.getNamespace(),"textures/mob_effect/"+id.getPath()+".png"),26,y,17);
            }
            String label=row.substring(0,split);
            String shown=crop(label,166-measure(detail));
            text(shown,49,y+4,INK);
            right(detail,221,y+4,DEEP);
            if(!shown.equals(label)&&over(22,y-3,200,23))hint(label);
        }
        for(int i=members+1;i<lines.size();i++){
            String player=line(i).trim();
            int y=78+(i-members-1)*25;
            face(player,249,y,16);
            text(crop(player,115),272,y+4,INK);
        }
        for(String section:List.of("装备","队友")){
            int x=section.equals("装备")?16:239;
            String prev="上一页"+section,next="下一页"+section;
            if(has(prev))round(x,211,25,"back",prev,()->route(prev));
            if(has(next))round(x+31,211,25,"arrow",next,()->route(next));
        }
        action("返回大厅",this::back);
    }
    private void roster(){
        header(name,this::back);
        for(int i=0;i<lines.size();i++){
            int x=16+i%2*197,y=51+i/2*37;
            var parts=line(i).trim().split("\\s+",3);
            surface("white",x,y,187,31);
            String t=parts[0];
            surface(t.equals("猎人")?"coral":t.equals("逃生者")?"aqua":"chip",x+5,y+5,38,21);
            center(t,x+24,y+12,INK);
            int role=t.equals("猎人")?1:t.equals("逃生者")?2:0;
            face(part(parts,1),x+47,y+8,15);
            boolean state=parts.length==3 && (parts[2].equals("已准备") || parts[2].equals("未准备"));
            text(crop(part(parts,1),state?78:109),x+67,y+12,role==0?INK:TeamNames.label(role));
            if(state){
                var live=readiness();
                boolean waiting=live[0].startsWith("已准备 ")?Arrays.asList(live[1].split("、")).contains(parts[1]):parts[2].equals("未准备");
                right(waiting?"未准备":"已准备",x+180,y+12,waiting?RED:DEEP);
            }
        }
        pages();
    }
    private void pages(){
        if(has("上一页"))round(16,209,26,"back","上一页",()->route("上一页"));
        if(has("下一页"))round(50,209,26,"arrow","下一页",()->route("下一页"));
    }
    private void tracker(){
        header(name,this::back);
        text(line(0),18,53,DEEP);
        int row=0;
        for(int i=0;i<labels.size();i++)if(label(i).endsWith("格")){
            int k=i,x=16+row%2*197,y=72+row/2*42;row++;
            boolean hover=hit(x,y,187,36,()->route(k));
            surface(hover?"aqua":"white",x,y,187,36);
            var parts=label(i).split("\\s+",2);
            text(crop(part(parts,0),106),x+11,y+10,INK);right(part(parts,1),x+175,y+10,DEEP);
            int dist=Integer.parseInt(count(part(parts,1)));
            line(x+12,y+26,163);
            surface("badge",x+12+(int)(153.0*dist/(64.0+dist)),y+23,7,7);
        }
        if(row==0)center("当前维度没有对手",208,124,DIM);
        pages();action("自动追踪最近",()->route("自动追踪最近"));
    }
    private void confirm(){
        boolean force=has("确认强制开始"),start=has("确认开始")||force;
        header(name,this::back);
        stack(new ItemStack(start?Items.COMPASS:Items.BARRIER),192,62,32);
        for(int i=0;i<lines.size();i++)center(crop(line(i),360),208,115+i*18,line(i).contains("删除")||line(i).contains("跳过")?RED:i==0?INK:DIM);
        secondary(219,213,62,"取消",this::back);
        String choice=force?"确认强制开始":start?"确认开始":"确认结束";
        action(choice,()->route(choice));
    }
    private void fallback(){
        header(name,this::back);
        for(int i=0;i<labels.size();i++){
            int k=i;
            pill(16+i%2*197,53+i/2*36,187,29,label(i),()->route(k),false);
        }
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(!settingsOpen() && picker!=null && dy!=0){picker.page(dy>0?-1:1);return true;}
        return super.mouseScrolled(x,y,dx,dy);
    }
}
