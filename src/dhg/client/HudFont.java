package dhg.client;

import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraft.resources.Identifier;

/** Rasterises the bundled, unmodified MiSans face off-thread. The render thread uploads each atlas. */
final class HudFont {
    private static final Identifier ID=Identifier.fromNamespaceAndPath("diversityhunter","generated/hud_labels");
    private static final int CELL=84, COLS=24, EM=72;
    private static final float SPACE=EM*.29f;
    private static final String CHARS="一三上下不与专世东两个中为主久书亡人仅他以件任会传伤位体余例保修倒值偏像先光入六关其内再写冷减几出击分切则初删判利到制前剑剩力加务动劳包北匹十升半单南即厅原参叉友双发取受叠可右号各合同名后向启吸员呼命和品响器回围图在地块型堆填增备复外多夜大失头套好始子字存安完定宝客害家容宽对将小少尚局属屠左已布常平并幸床应度开式弓弩弱归当录影径待心态急性恢恶意慢戏成我或战戟户所手打把抗护拆择拳拿持指按挖换捷掉排掘提搜摄改放效数整文斧新方无时明昵显晶暂暖暗暴更最有服木未末本机杀权束板极果查标栏格框桶梯检棍模樱橡此死每毒比水永没治法活流浅海消液深添清渡游源滑满火炬炸点烤焰然爆片牛物状独猎玩玻理璃瓜生用甲界留疗疲白百的皮盔盖盘目盾看瞬矢知石矿砂砧确碎磨示离种秒称移空穿窗立端符等简算管箭米粘素索累红约级线组结给继续维绿缓编缩缺罗置者肉背胜能腾自至色苹范荧药获营蓝藏虚虹补表装西要覆观规视计认记设话该误请读调负败贴资赛超跃距跟跳踪身载辑输达迅过运近返进连迫追退送逃选透逗通速部配重量金针钟钻铁锁锄错锤锭键锹镐长门闭间队阵阶附降限除随隐隔需非面革音页顶项须预题颜风食饥饼饿骨魔黑默龙"+"，。！？（）·、：…×✓–°"
        + java.util.stream.IntStream.rangeClosed(33,126).mapToObj(Character::toString).collect(java.util.stream.Collectors.joining());
    private record Page(Identifier id,int height){}
    private record Glyph(Page page,int slot,float advance){}
    private static final float[] advances=new float[65536];
    private static final int WIDTH=COLS*CELL;
    private static final Glyph[] glyphs=new Glyph[65536];
    private static final java.util.LinkedHashSet<Character> pending=new java.util.LinkedHashSet<>();
    private static final java.util.BitSet unsupported=new java.util.BitSet();
    private static final Page[] cache=new Page[16];
    private static int page;
    private static Font face;
    private static String building=CHARS;
    private static CompletableFuture<byte[]> task;
    private static boolean ready,failed;
    static void warm(){
        if(failed)return;
        if(task==null){
            if(ready){
                if(pending.isEmpty())return;
                var chars=new StringBuilder();
                for(var it=pending.iterator();it.hasNext()&&chars.length()<128;){chars.append(it.next());it.remove();}
                building=chars.toString();
            }
            final String chars=building;
            task=CompletableFuture.supplyAsync(()->raster(chars));return;
        }
        if(!task.isDone())return;
        try{
            byte[] data=task.join();
            if(data==null){failed=true;return;}
            var id=ready?Identifier.fromNamespaceAndPath("diversityhunter","generated/extra_"+page):ID;
            GlassScreen.register(id,data);
            var block=new Page(id,((building.length()+COLS-1)/COLS)*CELL);
            if(ready){
                var old=cache[page];
                if(old!=null)for(int i=0;i<glyphs.length;i++)
                    if(glyphs[i]!=null && glyphs[i].page==old)glyphs[i]=null;
                cache[page]=block;page=(page+1)%cache.length;
            }
            for(int j=0;j<building.length();j++){
                char c=building.charAt(j);
                if(face.canDisplay(c))glyphs[c]=new Glyph(block,j,advances[c]);else unsupported.set(c);
                pending.remove(c);
            }
            ready=true;
        }catch(Exception|LinkageError error){failed=true;}
        finally{task=null;}
    }
    static boolean ready(){return ready;}
    static boolean failed(){return failed;}
    private static byte[] raster(String chars){
        try{
            if(face==null){
                try(var ttf=HudFont.class.getResourceAsStream("/assets/diversityhunter/type/MiSans-Medium.ttf")){
                    if(ttf==null)return null;
                    face=Font.createFont(Font.TRUETYPE_FONT,ttf).deriveFont((float)EM);
                }
            }
            Font selected=face;
            int height=((chars.length()+COLS-1)/COLS)*CELL;
            var img=new BufferedImage(WIDTH,height,BufferedImage.TYPE_INT_ARGB);
            var g=img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setFont(selected);g.setColor(Color.WHITE);
            var context=g.getFontRenderContext();
            for(int i=0;i<chars.length();i++){
                char c=chars.charAt(i);
                if(!selected.canDisplay(c))continue;
                var gv=selected.createGlyphVector(context,String.valueOf(c));
                var bounds=gv.getVisualBounds();
                advances[c]="，。！？（）、：".indexOf(c)>=0?EM*.6f:gv.getGlyphMetrics(0).getAdvanceX();
                double sx=Math.min(1,(CELL-6.0)/Math.max(1,bounds.getWidth()));
                double sy=c<127?Math.min(1,16.0/Math.max(1,bounds.getMaxY())):Math.min(1,(CELL-6.0)/Math.max(1,bounds.getHeight()));
                var initial=g.getTransform();
                g.translate((i%COLS)*CELL+CELL/2,(i/COLS)*CELL+CELL/2+(c<127?24:0));
                g.scale(sx,sy);
                g.drawGlyphVector(gv,(float)-bounds.getCenterX(),c<127?0:(float)-bounds.getCenterY());
                g.setTransform(initial);
            }
            g.dispose();
            // Keep white RGB throughout the transparent fringe to avoid a dark bilinear halo.
            int[] pixels=((java.awt.image.DataBufferInt)img.getRaster().getDataBuffer()).getData();
            for(int i=0;i<pixels.length;i++)pixels[i]|=0xffffff;
            var png=new ByteArrayOutputStream();ImageIO.write(img,"png",png);return png.toByteArray();
        }catch(Exception|LinkageError|java.awt.AWTError ignored){return null;}
    }
    // Text layout and drawing share MiSans advances, including digits and punctuation.
    // Keep the glyphs square in atlas space. The baseline is independent of GUI scale.
    private static final float UNIT=11f/EM;
    static int width(String value){
        if(!ready)return -1;
        float advance=0;
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c==' '){advance+=SPACE;continue;}
            Glyph g=glyphs[c];if(g==null)return -1;
            advance+=g.advance;
        }
        return Math.round(advance*UNIT);
    }
    static String fit(String value,int max){
        float advance=0;
        for(int j=0;j<value.length();j++){
            char c=value.charAt(j);
            if(c==' ')advance+=SPACE;
            else {
                Glyph g=glyphs[c];if(g==null)return null;
                advance+=g.advance;
            }
            if(Math.round(advance*UNIT)>max)return value.substring(0,j);
        }
        return value;
    }
    static boolean draw(GlassScreen ui,String s,int x,int y,int color){
        if(!ready)return false;
        boolean missing=false;
        for(int j=0;j<s.length();j++){
            char c=s.charAt(j);
            if(c!=' ' && glyphs[c]==null){
                if(!unsupported.get(c) && !Character.isSurrogate(c) && pending.size()<256)pending.add(c);
                missing=true;
            }
        }
        if(missing)return false;
        var pose=ui.graphics.pose();
        pose.pushMatrix();
        pose.translate((float)x,y+4f);
        pose.scale(UNIT);
        float pen=0;
        for(int j=0;j<s.length();j++){
            char c=s.charAt(j);
            if(c==' '){pen+=SPACE;continue;}
            var glyph=glyphs[c];
            int left=Math.round(pen+glyph.advance*.5f)-CELL/2;
            ui.patch(glyph.page.id,left,-CELL/2,CELL,CELL,glyph.slot%COLS*CELL,glyph.slot/COLS*CELL,
                CELL,CELL,WIDTH,glyph.page.height,color);
            pen+=glyph.advance;
        }
        pose.popMatrix();
        return true;
    }
}
