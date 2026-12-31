package dhg.client;

import java.util.*;
import java.io.IOException;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import static dhg.client.GlassScreen.*;

/** Registry-backed, local draft. No action is sent until save or explicit discard. */
final class GearPicker {
    private static final int COLS=8, PER=32;
    private static final String[] POPULAR={
        "stone_sword","iron_sword","diamond_sword","bow","crossbow","arrow","shield","trident",
        "stone_axe","iron_pickaxe","water_bucket","lava_bucket","flint_and_steel","ender_pearl","oak_log","cobblestone",
        "bread","cooked_beef","golden_apple","carrot","apple","melon_slice","baked_potato","mushroom_stew",
        "leather_helmet","iron_chestplate","iron_leggings","iron_boots","torch","crafting_table","white_bed","oak_boat"
    };
    private static final String[] BUFFS={"speed","haste","strength","regeneration","resistance","fire_resistance","jump_boost","night_vision","invisibility","water_breathing","slow_falling","health_boost","absorption","saturation","luck","conduit_power"};
    private record Choice(String id,String title,ItemStack stack,Identifier icon,int limit){}
    private static final class Entry {
        final Choice choice;
        int amount,seconds;
        Entry(Choice choice,int amount,int seconds){this.choice=choice;this.amount=amount;this.seconds=seconds;}
        String value(){return choice.id+"*"+amount+(choice.icon==null?"":"*"+seconds);}
    }
    private final HunterHud ui;
    private static final Map<String,Choice> items=new LinkedHashMap<>(),buffs=new LinkedHashMap<>();
    private static net.minecraft.locale.Language language;
    private static Iterator<Identifier> nextItem,nextBuff;
    private List<Entry> equipment=empty(24),effects=empty(12);
    private List<Choice> results=List.of();
    private EditBox search,amount,duration;
    private boolean effect,binding;
    private int page,selected;
    private String query="";

    private final GearPresets presets;
    private final String team;
    private boolean presetsOpen,valid;
    private EditBox presetName;
    private String pending="",feedback="";
    private List<GearPresets.Saved> saved=List.of();
    private List<Entry> previewItems,previewEffects;
    private int presetIndex;
    GearPicker(HunterHud ui,String itemText,String effectText,boolean hunter){
        this.ui=ui;
        team=hunter?"猎人":"逃生者";
        presets=new GearPresets(Minecraft.getInstance().gameDirectory.toPath().resolve("config"),hunter);
        prepare(Integer.MAX_VALUE);
        readGrid(equipment,items,itemText);
        readGrid(effects,buffs,effectText);
        selected=first(equipment,0);
        filter("");
    }
    // Client thread only. Index a few names each tick, then reuse until resources change.
    static boolean prepare(int budget){
        var currentLanguage=net.minecraft.locale.Language.getInstance();
        if(currentLanguage!=language || nextItem==null){
            items.clear();buffs.clear();
            nextItem=ordered(false);nextBuff=ordered(true);language=currentLanguage;
        }
        populate(false,nextItem,budget);populate(true,nextBuff,budget);
        return !nextItem.hasNext() && !nextBuff.hasNext();
    }
    private static Iterator<Identifier> ordered(boolean effect){
        var order=new LinkedHashSet<Identifier>();
        for(String name:effect?BUFFS:POPULAR)order.add(Identifier.parse(name));
        var all=effect?BuiltInRegistries.MOB_EFFECT.keySet():BuiltInRegistries.ITEM.keySet();
        all.stream().sorted(Comparator.comparing(Identifier::toString)).forEach(order::add);
        order.retainAll(all);
        return order.iterator();
    }
    private static void populate(boolean effect,Iterator<Identifier> entries,int budget){
        while(budget-->0 && entries.hasNext()){
            var id=entries.next();
            String key=id.getNamespace().equals("minecraft")?id.getPath():id.toString();
            if(effect){
                var mob=BuiltInRegistries.MOB_EFFECT.getValue(id);
                var icon=Identifier.fromNamespaceAndPath(id.getNamespace(),"textures/mob_effect/"+id.getPath()+".png");
                buffs.put(key,new Choice(key,mob.getDisplayName().getString(),ItemStack.EMPTY,icon,255));
            }else{
                var stack=new ItemStack(BuiltInRegistries.ITEM.getValue(id));
                if(!stack.isEmpty())items.put(key,new Choice(key,stack.getHoverName().getString(),stack,null,stack.getMaxStackSize()));
            }
        }
    }
    private static List<Entry> empty(int size){return new ArrayList<>(Collections.nCopies(size,null));}
    private static int used(List<Entry> list){int n=0;for(var e:list)if(e!=null)n++;return n;}
    private static int first(List<Entry> list,int start){
        for(int i=start;i<Math.min(start+10,list.size());i++)if(list.get(i)!=null)return i;
        return start;
    }
    private static boolean readGrid(List<Entry> list,Map<String,Choice> choices,String value){
        if(value.isBlank())return true;
        String[] tokens=value.replace('，',',').split(",",-1);
        if(tokens.length>list.size())return false;
        for(int i=0;i<tokens.length;i++){
            if(tokens[i].isBlank())continue;
            String[] parts=tokens[i].trim().replace('×','*').split("\\*",-1);
            var c=choices.get(parts[0].replaceFirst("^minecraft:",""));
            if(c==null || parts.length>(c.icon==null?2:3))return false;
            try{
                int amount=parts.length>1?Integer.parseInt(parts[1].trim()):1;
                int seconds=parts.length>2?Integer.parseInt(parts[2].trim()):60;
                if(amount<1 || amount>c.limit || seconds<1 || seconds>432000)return false;
                list.set(i,new Entry(c,amount,seconds));
            }catch(NumberFormatException e){return false;}
        }
        return true;
    }
    private static String pack(List<Entry> list){
        int end=list.size();
        while(end>0 && list.get(end-1)==null)end--;
        var value=new StringJoiner(",");
        for(int i=0;i<end;i++)value.add(list.get(i)==null?"":list.get(i).value());
        return value.toString();
    }
    private List<Entry> draft(){return effect?effects:equipment;}
    private Entry current(){return draft().get(selected);}
    private void filter(String keyword){
        query=keyword;
        var key=keyword.trim().toLowerCase(Locale.ROOT).replaceFirst("^minecraft:","");
        results=(effect?buffs:items).values().stream().filter(c->key.isBlank() ||
            c.id.contains(key) || c.title.toLowerCase(Locale.ROOT).contains(key)).toList();
        page=0;
    }
    private int pages(){return Math.max(1,(results.size()+PER-1)/PER);}
    void page(int direction){
        if(presetsOpen){browse(direction);return;}
        if(ui.over(248,48,152,162)){turnTray(direction);return;}
        if(pages()==1 || hand!=null)return;
        page=Math.floorMod(page+direction,pages());ui.clearKeyboard();
    }
    void createEditors(){
        hand=null;
        String name=presetName==null?"":presetName.getValue();
        search=ui.edit(40,56,177,"名称或 ID",64,query);
        search.setResponder(this::filter);
        amount=ui.edit(319,157,44,"",3,"");
        duration=ui.edit(319,182,44,"",6,"");
        amount.setResponder(s->adjust(s,false));duration.setResponder(s->adjust(s,true));
        presetName=ui.edit(25,222,141,"预设名称",20,name);
        presetName.setResponder(value->{pending="";feedback="";});
        showEditors();
    }
    private void showEditors(){
        settleSlot=-1;
        search.setVisible(!presetsOpen);
        presetName.setVisible(presetsOpen);
        select(selected);
    }
    private void adjust(String value,boolean seconds){
        var e=current();
        if(binding || e==null || !value.matches("[0-9]+"))return;
        int n=Integer.parseInt(value);
        if(seconds)e.seconds=Math.clamp(n,1,432000);else e.amount=Math.clamp(n,1,e.choice.limit);
    }
    private void select(int index){
        selected=Math.clamp(index,0,draft().size()-1);
        var e=current();
        binding=true;
        amount.setVisible(!presetsOpen && e!=null && (effect || e.choice.limit>1));
        duration.setVisible(!presetsOpen && effect && e!=null);
        amount.setValue(e==null?"":""+e.amount);
        duration.setValue(e==null?"":""+e.seconds);
        binding=false;
    }
    private void tab(boolean value){
        if(value==effect)return;
        effect=value;search.setValue("");filter("");select(first(draft(),0));ui.releaseFocus();ui.clearNotice();
    }
    private void turnTray(int direction){
        int next=Math.floorMod(selected/10+direction,(draft().size()+9)/10);
        select(first(draft(),next*10));ui.clearKeyboard();
    }
    private void remove(int index){
        draft().set(index,null);
        select(index==selected?first(draft(),index/10*10):selected);
    }
    private int available(){
        var list=draft();
        int start=selected/10*10;
        for(int i=start;i<Math.min(start+10,list.size());i++)if(list.get(i)==null)return i;
        return list.indexOf(null);
    }
    private int existing(Choice c){
        var list=draft();
        for(int i=0;i<list.size();i++){
            var e=list.get(i);
            if(e!=null && e.choice==c && (effect || e.amount<c.limit))return i;
        }
        return -1;
    }
    // A click fills a compatible stack. Shift takes exactly one real stack, even with a partial one present.
    private boolean put(Choice c,int count,int slot){
        var list=draft();
        int same=existing(c);
        if(effect && same>=0){
            var entry=list.get(same);
            if(slot>=0 && slot!=same){Collections.swap(list,same,slot);select(slot);}
            else {entry.amount=Math.min(c.limit,entry.amount+1);select(same);}
            return true;
        }
        if(slot<0)slot=count==1 && same>=0?same:available();
        if(slot<0){ui.notifyUser(effect?"效果栏已满":"物品栏已满");return false;}
        Entry old=list.get(slot);
        if(old==null)list.set(slot,new Entry(c,count,60));
        else if(old.choice==c && old.amount<c.limit){
            int overflow=old.amount+count-c.limit;
            if(overflow>0){
                int free=available();
                if(free<0){ui.notifyUser("没有空格放下整组");return false;}
                list.set(free,new Entry(c,overflow,60));
            }
            old.amount=Math.min(c.limit,old.amount+count);
        }else{
            int free=available();
            if(free<0){ui.notifyUser("没有空格");return false;}
            list.set(free,old);
            list.set(slot,new Entry(c,count,60));
        }
        select(slot);return true;
    }
    private void move(int from,int to){
        var list=draft();Entry a=list.get(from),b=list.get(to);
        if(from==to || a==null)return;
        if(!effect && b!=null && b.choice==a.choice && b.amount<a.choice.limit){
            int count=Math.min(a.amount,a.choice.limit-b.amount);
            b.amount+=count;a.amount-=count;
            if(a.amount==0)list.set(from,null);
        }else Collections.swap(list,from,to);
        select(to);
    }
    private static final int LEFT=16,TOP=79,RIGHT=258;
    private static int grid(double x,double y,int origin,int cols,int stepX,int stepY,int size,int rows){
        if(x<origin || y<TOP)return -1;
        int dx=(int)(x-origin),dy=(int)(y-TOP);
        if(dx>=cols*stepX || dy>=rows*stepY || dx%stepX>=size || dy%stepY>=size)return -1;
        return dy/stepY*cols+dx/stepX;
    }
    private int libraryAt(double x,double y){
        int slot=grid(x,y,LEFT,COLS,28,28,26,PER/COLS);
        if(slot<0 || page*PER+slot>=results.size())return -1;
        return page*PER+slot;
    }
    private int trayAt(double x,double y){
        int slot=grid(x,y,RIGHT,5,27,26,24,2);
        if(slot<0)return -1;
        int index=selected/10*10+slot;
        return index<draft().size()?index:-1;
    }
    private record Pick(Choice choice,int library,int source,int count,double x,double y){}
    private Pick hand;
    private boolean moving;
    private int settleSlot=-1;
    private long settleTime;
    private double settleX,settleY;
    private double dragX,dragY;
    boolean press(MouseButtonEvent event){
        if(presetsOpen)return false;
        int lib=libraryAt(event.x(),event.y()),index=trayAt(event.x(),event.y());
        if(lib<0 && (index<0 || draft().get(index)==null))return false;
        Choice choice=lib>=0?results.get(lib):draft().get(index).choice;
        boolean shift=(event.modifiers()&1)!=0;
        int count=lib<0?draft().get(index).amount:!effect && shift?choice.limit:1;
        hand=new Pick(choice,lib,index,count,event.x(),event.y());
        moving=false;settleSlot=-1;ui.clearNotice();return true;
    }
    boolean drag(MouseButtonEvent e){
        if(hand==null || e.button()!=0)return false;
        dragX=e.x();dragY=e.y();
        if(Math.hypot(dragX-hand.x,dragY-hand.y)>=3)moving=true;
        return true;
    }
    boolean release(MouseButtonEvent e){
        if(hand==null || e.button()!=0)return false;
        var pick=hand;hand=null;
        int to=trayAt(e.x(),e.y());
        if(to>=0){
            boolean changed=true;
            if(pick.source<0)changed=put(pick.choice,pick.count,to);
            else if(to==pick.source)select(to);
            else move(pick.source,to);
            if(changed){
                ui.clickSound();
                if(moving && HudStyle.motion){
                    settleSlot=to;settleTime=System.nanoTime();settleX=e.x();settleY=e.y();
                }
            }
        }else if(!moving && pick.library>=0 && libraryAt(e.x(),e.y())==pick.library){
            if(put(pick.choice,pick.count,-1))ui.clickSound();
        }
        moving=false;return true;
    }
    void ghost(){
        if(hand==null || !moving)return;
        int x=(int)Math.round(dragX),y=(int)Math.round(dragY);
        ui.graphics.nextStratum();
        drawChoice(hand.choice,x,y,18);
        ui.countLabel(hand.count,x+11,y+11);
    }
    private void change(int delta,boolean seconds){
        var e=current();if(e==null)return;
        if(seconds)e.seconds=Math.clamp(e.seconds+delta,1,432000);
        else e.amount=Math.clamp(e.amount+delta,1,e.choice.limit);
        select(selected);
    }
    private void sync(){
        var e=current();
        if(e==null)return;
        if(!amount.isFocused() && !amount.getValue().equals(""+e.amount))amount.setValue(""+e.amount);
        if(!duration.isFocused() && !duration.getValue().equals(""+e.seconds))duration.setValue(""+e.seconds);
    }
    private void save(){
        var a=pack(equipment);var b=pack(effects);
        if(a.length()>400 || b.length()>400){ui.notifyUser("配置超过 400 字符");return;}
        ui.save(a,b);
    }
    private void drawChoice(Choice choice,int cx,int cy,int size){
        int x=cx-size/2,y=cy-size/2;
        if(choice.icon!=null)ui.effectIcon(choice.icon,x,y,size);
        else ui.stack(choice.stack,x,y,size);
    }
    private void library(){
        String caption="";
        ui.surface("searchbar",16,48,223,24);
        ui.icon("search",22,53,14);
        if(query.isEmpty() && !search.isFocused())ui.text("名称或 ID",40,56,DIM);
        if(!query.isEmpty())ui.hit(218,48,21,24,()->search.setValue(""));
        if(!query.isEmpty())ui.icon("close",221,53,14);
        int start=page*PER;
        for(int i=0;i<PER && i+start<results.size();i++){
            var c=results.get(start+i);
            int x=16+i%COLS*28,y=79+i/COLS*28;
            boolean over=ui.hit(x,y,26,26,()->put(c,1,-1));
            boolean chosen=draft().stream().anyMatch(e->e!=null && e.choice==c);
            double hover=ui.tween("slot"+i,over);
            ui.blend("slot","hot",x,y,26,26,hover);
            ui.highlight("library"+i,chosen,x,y,26,26);
            drawChoice(c,x+13,y+13,18);
            if(over)caption=ui.crop(c.title,168);
        }
        if(results.isEmpty())ui.center("没有匹配项",126,131,DIM);
        ui.round(16,194,19,"back","上一页",()->page(-1));
        ui.round(218,194,19,"arrow","下一页",()->page(1));
        if(caption.isBlank())ui.center((page+1)+" / "+pages(),127,200,DIM);
        else ui.center(caption,127,200,INK);
    }
    private void quantity(int y,boolean seconds){
        ui.text(seconds?"秒数":effect?"等级":"数量",260,y+7,DIM);
        ui.surface("well",293,y,96,21);
        ui.round(293,y,21,"minus","减少",()->change(-1,seconds));
        ui.round(368,y,21,"plus","增加",()->change(1,seconds));
    }
    private void tray(){
        ui.surface("frost",248,48,152,162);
        var list=draft();
        int start=selected/10*10;
        ui.text((effect?"效果  ":"物品  ")+used(list)+"/"+list.size(),260,56,INK);
        ui.round(336,52,17,"back","上一组",()->turnTray(-1));
        ui.center(""+(start/10+1),362,56,DIM);
        ui.round(372,52,17,"arrow","下一组",()->turnTray(1));
        int target=hand!=null && moving?trayAt(dragX,dragY):-1;
        for(int i=0;i<10 && start+i<list.size();i++){
            int x=258+i%5*27,y=79+i/5*26,index=start+i;
            var e=list.get(index);
            boolean over=e!=null && ui.hit(x,y,24,24,()->select(index),()->remove(index));
            ui.blend("slot","hot",x,y,24,24,ui.tween("tray"+i,over || index==target));
            ui.highlight("selected"+i,index==target || (e!=null && index==selected && target<0),x,y,24,24);
            if(e==null || (hand!=null && moving && hand.source==index))continue;
            var pose=ui.graphics.pose();pose.pushMatrix();
            if(settleSlot==index){
                double t=Math.clamp((System.nanoTime()-settleTime)/105_000_000.,0,1);
                double remaining=(1-t)*(1-t)*(1-t);
                pose.translate((float)((settleX-x-12)*remaining),(float)((settleY-y-12)*remaining));
                if(t>=1)settleSlot=-1;
            }
            drawChoice(e.choice,x+12,y+12,18);
            ui.countLabel(e.amount,x+22,y+22);
            pose.popMatrix();
        }
        var e=current();
        if(e==null)return;
        ui.text(ui.crop(e.choice.title,101),260,135,INK);
        ui.round(368,129,20,"trash","移除",()->remove(selected));
        if(effect || e.choice.limit>1)quantity(150,false);
        if(effect)quantity(175,true);
    }
    boolean escape(){
        if(hand!=null){hand=null;moving=false;return true;}
        if(!presetsOpen)return false;
        closePresets();return true;
    }
    private void closePresets(){
        presetsOpen=false;ui.releaseFocus();ui.clearNotice();showEditors();
    }
    private void openPresets(){
        presetsOpen=true;ui.releaseFocus();ui.clearNotice();showEditors();
        refresh(null);
    }
    private void refresh(String name){
        try{
            saved=presets.list();
            if(name!=null)for(int i=0;i<saved.size();i++)if(saved.get(i).name().equals(name))presetIndex=i;
            pick(presetIndex);
        }catch(IOException e){saved=List.of();pick(0);feedback="无法读取预设文件";}
    }
    private void pick(int index){
        pending=feedback="";
        if(saved.isEmpty()){
            presetIndex=0;previewItems=equipment;previewEffects=effects;valid=true;return;
        }
        presetIndex=Math.clamp(index,0,saved.size()-1);
        var chosen=saved.get(presetIndex);
        previewItems=empty(24);previewEffects=empty(12);
        valid=readGrid(previewItems,items,chosen.items()) && readGrid(previewEffects,buffs,chosen.effects());
        if(!valid)feedback="预设格式错误或缺少对应物品、效果";
    }
    private static final int ROWS=5;
    private void browse(int direction){
        int pages=(saved.size()+ROWS-1)/ROWS;
        if(pages>1)pick(Math.floorMod(presetIndex/ROWS+direction,pages)*ROWS);
    }
    private void storePreset(){
        String name=presetName.getValue().strip();
        if(name.isBlank()){feedback="请输入名称";ui.setFocused(presetName);return;}
        try{
            presets.save(new GearPresets.Saved(name,pack(equipment),pack(effects)),pending.equals("replace"));
            refresh(name);presetName.setValue("");feedback="已保存  "+name;
        }catch(java.nio.file.FileAlreadyExistsException e){pending="replace";feedback="已有同名预设";}
        catch(IOException e){feedback="无法写入预设文件";}
        catch(IllegalArgumentException e){feedback="配置过长或无效";}
    }
    private void deletePreset(){
        if(saved.isEmpty())return;
        if(!pending.equals("remove")){pending="remove";feedback="";return;}
        try{presets.remove(saved.get(presetIndex).name());refresh(null);}
        catch(IOException e){feedback="删除失败";}
    }
    private void loadPreset(){
        if(!valid || saved.isEmpty())return;
        equipment=previewItems;effects=previewEffects;
        selected=first(draft(),0);
        closePresets();ui.notifyUser("已载入  "+saved.get(presetIndex).name());
    }
    private String preview(List<Entry> list,int y){
        String hint="";int i=0;
        for(var entry:list){
            if(entry==null)continue;
            int x=202+i%9*21,top=y+i/9*21;
            ui.surface("slot",x,top,20,20);
            drawChoice(entry.choice,x+10,top+10,16);
            ui.countLabel(entry.amount,x+19,top+19);
            if(ui.over(x,top,20,20))hint=entry.choice.title+(entry.choice.icon==null?" × "+entry.amount:
                    "  "+entry.amount+" 级  "+entry.seconds+" 秒");
            i++;
        }
        return hint;
    }
    private void drawPresets(){
        ui.header(team+"预设",this::closePresets);
        ui.surface("frost",190,47,210,148);
        int start=presetIndex/ROWS*ROWS;
        if(saved.isEmpty())ui.center("暂无预设",96,105,DIM);
        for(int i=start;i<Math.min(start+ROWS,saved.size());i++){
            int y=47+(i-start)*24,index=i;
            boolean over=ui.hit(16,y,162,23,()->pick(index));
            ui.blend("milk","hot",16,y,162,23,ui.tween("preset"+(i-start),over || index==presetIndex));
            ui.highlight("presetFocus"+(i-start),i==presetIndex,16,y,162,23);
            ui.text(ui.crop(saved.get(i).name(),142),25,y+7,i==presetIndex?DEEP:INK);
        }
        if(saved.size()>ROWS){
            ui.round(16,172,18,"back","上一页",()->browse(-1));
            ui.center((1+start/ROWS)+" / "+((saved.size()+ROWS-1)/ROWS),97,177,DIM);
            ui.round(159,172,18,"arrow","下一页",()->browse(1));
        }
        ui.text(saved.isEmpty()?"当前装备":"物品  "+used(previewItems),202,55,INK);
        if(!saved.isEmpty())ui.secondary(321,46,68,pending.equals("remove")?"确认删除":"删除",this::deletePreset);
        String hint=preview(previewItems,71);
        ui.text("效果  "+used(previewEffects),202,136,INK);
        String info=preview(previewEffects,150);
        ui.text(ui.crop(info.isEmpty()?hint.isEmpty()?feedback:hint:info,375),16,199,DIM);
        ui.surface("searchbar",16,214,162,24);
        if(presetName.getValue().isEmpty() && !presetName.isFocused())ui.text("预设名称",25,222,DIM);
        ui.secondary(186,213,95,pending.equals("replace")?"确认覆盖":"保存当前配置",this::storePreset);
        if(valid && !saved.isEmpty())ui.action("载入预设",this::loadPreset);
    }
    void draw(){
        if(presetsOpen){drawPresets();return;}
        sync();
        ui.header(team+"装备",()->ui.route("返回大厅"));
        ui.segment(170,13,152,new String[]{"物品","效果"},effect?1:0,i->tab(i==1));
        library();tray();
        ui.secondary(16,213,72,"我的预设",this::openPresets);
        ui.action("保存配置",this::save);
    }
}
