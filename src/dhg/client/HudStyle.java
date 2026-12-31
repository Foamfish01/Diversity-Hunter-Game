package dhg.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Preferences belong to this client instance, including when joining a remote game. */
final class HudStyle {
    private static final Path PATH=Minecraft.getInstance().gameDirectory.toPath().resolve("config/diversityhunter-hud.properties");
    static boolean frost, dark, simple, sound=true, motion=true;
    static final int COMPASS=0, ALLIES=1, OPPONENTS=2, FACES=3, NAMES=4, DISTANCE=5;
    static final boolean[] compass={true,true,true,true,true,true};
    private static final String[] COMPASS_KEYS={"enabled","allies","opponents","faces","names","distance"};
    static final int MIN_COMPASS=HudLayout.MIN, MAX_COMPASS=HudLayout.MAX;
    static HudLayout layout=HudLayout.DEFAULT;
    static void compassSize(int percent){layout=layout.resize(false,percent);}
    static boolean xaero=true;
    static boolean isDark(){return simple || dark;}
    static int size=100;
    static final int MIN_SIZE=65, MAX_SIZE=120;
    static final int[] DEFAULT={0x2855BF,0xFF5555,0x5555FF};
    static final int[] colors=DEFAULT.clone();
    private static final String[] KEYS={"accent","hunter","runner"};
    static int opacity=89;
    static String hex(int i){return String.format(java.util.Locale.ROOT,"%06X",colors[i]);}
    static void reset(){System.arraycopy(DEFAULT,0,colors,0,3);opacity=89;}
    static int accent(){return colors[0];}
    static int foreground(){
        int c=accent();
        return linear(c>>16)*.2126+linear(c>>8&255)*.7152+linear(c&255)*.0722>.179?0xff000000:0xffffffff;
    }
    static int textAccent(){return textAccent(colors[0]);}
    static int textAccent(int c){
        // On glass, keep the text legible even for white, yellow or pastel themes.
        int r=c>>16,g=c>>8&255,b=c&255;
        for(;linear(r)*.2126+linear(g)*.7152+linear(b)*.0722>.12;){
            r=r*96/100;g=g*96/100;b=b*96/100;
        }
        return r<<16|g<<8|b;
    }
    private static double linear(int n){return n<=10?n/3294.6:Math.pow((n/255.0+.055)/1.055,2.4);}
    static {
        if(Files.isRegularFile(PATH)){
            try(var stream=Files.newBufferedReader(PATH)){
                var p=new Properties();p.load(stream);
                for(int i=0;i<KEYS.length;i++){
                    String v=p.getProperty(KEYS[i],"");
                    if(v.matches("(?i)[a-f0-9]{6}"))colors[i]=Integer.parseInt(v,16);
                }
                String alpha=p.getProperty("opacity","");
                if(alpha.matches("[0-9]{1,3}"))opacity=Math.clamp(Integer.parseInt(alpha),72,100);
                frost="frost".equals(p.getProperty("style"));
                dark=Boolean.parseBoolean(p.getProperty("dark",String.valueOf(frost)));
                simple=Boolean.parseBoolean(p.getProperty("simple","false"));
                String zoom=p.getProperty("size","");
                if(zoom.matches("[0-9]{1,3}"))size=Math.clamp(Integer.parseInt(zoom),MIN_SIZE,MAX_SIZE);
                if(!p.containsKey("dark")){
                    if(colors[1]==0xD85439)colors[1]=DEFAULT[1];
                    if(colors[2]==0x137F83)colors[2]=DEFAULT[2];
                }
                sound=Boolean.parseBoolean(p.getProperty("sound","true"));
                for(int i=0;i<compass.length;i++)compass[i]=Boolean.parseBoolean(p.getProperty("compass."+COMPASS_KEYS[i],"true"));
                xaero=Boolean.parseBoolean(p.getProperty("xaero.opponents","true"));
                layout=HudLayout.read(p);
                motion=Boolean.parseBoolean(p.getProperty("motion","true"));
            }catch(IOException | IllegalArgumentException ignored){}
        }
    }
    static boolean store(){
        try{
            Files.createDirectories(PATH.getParent());
            var p=new Properties();
            for(int i=0;i<KEYS.length;i++)p.setProperty(KEYS[i],hex(i));
            p.setProperty("opacity",String.valueOf(opacity));
            p.setProperty("style",frost?"frost":"liquid");
            p.setProperty("simple",String.valueOf(simple));
            p.setProperty("dark",String.valueOf(dark));
            p.setProperty("size",String.valueOf(size));
            p.setProperty("sound",Boolean.toString(sound));
            for(int i=0;i<compass.length;i++)p.setProperty("compass."+COMPASS_KEYS[i],Boolean.toString(compass[i]));
            p.setProperty("xaero.opponents",String.valueOf(xaero));
            layout.write(p);
            p.setProperty("motion",Boolean.toString(motion));
            try(var stream=Files.newBufferedWriter(PATH)){p.store(stream,dhg.Brand.NAME+" HUD");}
            return true;
        }catch(IOException e){return false;}
    }
}
