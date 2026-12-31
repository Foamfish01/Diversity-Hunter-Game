package dhg.client;

import java.nio.file.Path;
import java.util.Properties;

/** Preferences belong to this client instance, including when joining a remote game. */
public final class HudStyle {
    private static ClientConfig config;
    static boolean frost, dark, simple, sound=true, motion=true;
    static final int COMPASS=0, ALLIES=1, OPPONENTS=2, FACES=3, NAMES=4, DISTANCE=5;
    static final boolean[] compass={true,true,true,true,true,true};
    private static final String[] COMPASS_KEYS={"enabled","allies","opponents","faces","names","distance"};
    static final int MIN_COMPASS=HudLayout.MIN, MAX_COMPASS=HudLayout.MAX;
    static HudLayout layout=HudLayout.DEFAULT;
    static void compassSize(int percent){layout=layout.resize(false,percent);}
    static boolean xaero=true;
    static boolean isDark(){return simple || dark;}
    static final int MIN_SIZE=50, DEFAULT_SIZE=80, MAX_SIZE=120;
    static int size=DEFAULT_SIZE;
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
    private static boolean flag(Properties p,String key,boolean fallback){
        String v=p.getProperty(key);
        return "true".equalsIgnoreCase(v) || fallback && !"false".equalsIgnoreCase(v);
    }
    private static int number(Properties p,String key,int fallback,int min,int max){
        try{return Math.clamp(Integer.parseInt(p.getProperty(key)),min,max);}
        catch(NumberFormatException e){return fallback;}
    }
    public static void initialize(Path gameDir){
        if(config!=null)return;
        config=new ClientConfig(gameDir);
        var p=config.read();
        for(int i=0;i<KEYS.length;i++){
            String v=p.getProperty(KEYS[i],"");
            if(v.matches("(?i)[a-f0-9]{6}"))colors[i]=Integer.parseInt(v,16);
        }
        opacity=number(p,"opacity",89,72,100);
        frost="frost".equals(p.getProperty("style"));
        dark=flag(p,"dark",frost);
        simple=flag(p,"simple",false);
        size=number(p,"size",DEFAULT_SIZE,MIN_SIZE,MAX_SIZE);
        if(config.needsCreation() && !p.containsKey("dark")){
            if(colors[1]==0xD85439)colors[1]=DEFAULT[1];
            if(colors[2]==0x137F83)colors[2]=DEFAULT[2];
        }
        sound=flag(p,"sound",true);
        for(int i=0;i<compass.length;i++)compass[i]=flag(p,"compass."+COMPASS_KEYS[i],true);
        xaero=flag(p,"xaero.opponents",true);
        layout=HudLayout.read(p);
        motion=flag(p,"motion",true);
        if(config.needsCreation())store();
    }
    static Path directory(){return config.file.getParent();}
    static String takeNotice(){
        String message=config.notice;
        config.notice=null;
        return message;
    }
    static boolean store(){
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
        return config.write(p);
    }
}
