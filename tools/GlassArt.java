import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static java.lang.Math.*;

/** Bake original UI surfaces and line symbols at 4 texels / GUI unit. No game assets are copied. */
public class GlassArt {
    static final File ROOT = new File("resources/assets/diversityhunter/textures/hud");
    static final int S=4, R=6;
    static int clamp8(double v){return (int)max(0,min(255,round(v)));}
    static double gaussian(double v){return exp(-v*v);}
    static double mix(double a,double b,double t){return a+(b-a)*t;}
    static void save(String n,BufferedImage img)throws Exception{
        ImageIO.write(img,"png",new File(ROOT,n+".png"));
    }
    static double distance(double dx,double dy,double w,double h,double r){
        double u=abs(dx)-w/2+r,v=abs(dy)-h/2+r;
        return hypot(max(0,u),max(0,v))+min(0,max(u,v))-r;
    }
    static void skin(String name,int w,int h,int top,int bottom,int alpha,int kind)throws Exception{
        boolean circle=name.equals("ring")||name.equals("bubble")||name.equals("orb")||name.equals("badge")||name.equals("swatch");
        double radius=circle?w/2.0:R;
        int W=w*S,H=h*S;
        var img=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
        for(int mode=0;mode<(name.equals("pane")?4:2);mode++){
            boolean mist=mode==1 || mode==2;
            boolean grain=mode==1 || mode==3;
            String n=mode==2?"liquid_dark":mode==3?"frost_light":mist?"mist_"+name:name;
            boolean primary=java.util.Set.of("ink","blue","switch","badge","focus","solid","swatch","track","selection","ring").contains(name);
            int base=primary?0xffffff:switch(name){
                case "pane"->mist?0x0F192B:0xEEF4FC;
                case "slot","knob","well"->mist?0x0A1321:0xC6D5E3;
                case "hot","orb"->mist?0x41546D:0xffffff;
                case "aqua","sea","coral","rose"->mist?0x304855:0xd3f1f3;
                case "searchbar"->mist?0x091321:0xFFFFFF;
                default->mist?0x243449:0xFFFFFF;
            };
            var random=new java.util.Random(360);
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                double u=(x+.5)/W,v=(y+.5)/H;
                double d=-distance((u-.5)*w,(v-.5)*h,w,h,radius);
                if(d<0){img.setRGB(x,y,base);continue;}
                double a=primary?255:switch(name){
                    case "pane"->252;
                    case "bubble"->mist?160:122;
                    case "hot","orb","searchbar"->mist?236:230;
                    case "white","frost","row"->mist?185:136;
                    case "slot","knob","well"->mist?163:123;
                    case "chip","milk"->mist?175:120;
                    case "shine"->30;
                    default->mist?225:208;
                };
                double rim=exp(-d*3.8);
                if(name.equals("selection")||name.equals("ring"))a=255*max(0,min(1,(1-d)*3));
                double edge=primary?0:rim*(mist?.28:.80);
                double light=mist&&!primary?(random.nextDouble()-.5)*5.3+5-10*v:0;
                if(name.equals("pane")){
                    if(grain){
                        light=(random.nextDouble()-.5)*9+4-8*v;
                        edge=rim*.32;
                        base=mist?0x111b2a:0xe7ebef;
                    }else{
                        light=7*(1-v)+9*gaussian((u+.38*v-.5)*6)-5*v;
                        edge=rim*.9;
                        base=mist?0x081526:0xe8f0fb;
                        a=232;
                    }
                }
                if(primary && (name.equals("ink")||name.equals("badge")))light=-3*v;
                int col=clamp8((a+(255-a)*edge)*min(1,d*S))<<24;
                for(int c=0;c<3;c++)col|=clamp8(mix(((base>>(8*c))&255)+light,255,edge))<<(c*8);
                img.setRGB(x,y,col);
            }
            save(n,img);
            if(name.equals("shine")||name.equals("red")||primary)break;
        }
    }
    static void contact()throws Exception{
        var img=new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<128;y++)for(int x=0;x<128;x++){
            double d=hypot((x-63.5)/64,(y-63.5)/64);
            img.setRGB(x,y,(clamp8(94*gaussian(d*2.4))<<24)|0x041325);
        }
        save("contact",img);
    }
    // The vista is a single original, layered landscape over the player's team colour.
    static void rect(Graphics2D g,int color,int x,int y,int w,int h){
        g.setColor(new Color(color,true));g.fillRect(x,y,w,h);
    }
    static void fir(Graphics2D g,int x,int y,int h,int col){
        int s=max(1,h/16);
        rect(g,col,x-s,y-h,s*2,h);
        for(int i=0;i<5;i++){
            int r=(i+2)*h/22;
            int top=y-h+h*i/7;
            rect(g,col,x-r,top,2*r,h/9+1);
            rect(g,col,x-r-h/19,top+h/10,2*(r+h/19),h/14);
        }
    }
    static void terrain(boolean sunset)throws Exception{
        // Double logical units for the stepped cliffs and canopy. Curves are antialiased.
        int w=374,h=192;
        var scene=new BufferedImage(w*2,h*2,BufferedImage.TYPE_INT_ARGB);
        var g=scene.createGraphics();g.scale(2,2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setClip(new RoundRectangle2D.Double(0,0,w,h,4*R,4*R));
        var rng=new java.util.Random(sunset?174:285);
        int sx=sunset?270:250,sy=sunset?53:42;
        g.setPaint(new RadialGradientPaint(sx,sy,138,new float[]{0,.38f,.76f,1},new Color[]{
            new Color(sunset?0xffffdfac:0xffe7fcff,true),new Color(sunset?0xafffcf69:0x8af6ffed,true),
            new Color(0x2af2e0bb,true),new Color(0x00ffffff,true)}));
        g.fillRect(0,0,w,h);
        rect(g,0x34ffffff,sx-22,sy-22,44,44);rect(g,0xfffefbe0,sx-16,sy-16,32,32);
        for(int i=0;i<13;i++){
            int x=95+rng.nextInt(279),y=12+rng.nextInt(52);
            rect(g,0x49fffbe7,x,y,12+rng.nextInt(52),1+rng.nextInt(5));
            rect(g,0x49fffbe7,x+7,y-4,11+rng.nextInt(21),4);
        }
        for(int i=0;i<3;i++){
            int col=(sunset?new int[]{0x669e4147,0x95642b4c,0xb43e1f42}:new int[]{0x66577aa1,0x99506182,0xb3234562})[i];
            for(int x=0;x<w;x+=4){
                double ridge=abs(x-sx)*.22+11*sin(.054*x+2*i)+8*cos(.092*x+i);
                int floor=4*(int)((91+18*i-ridge+rng.nextDouble()*3)/4);
                rect(g,col,x,floor,4,h-floor);
                if(!sunset && i==0 && floor<60)rect(g,0xa3e8fcff,x,floor,4,5+rng.nextInt(6));
            }
        }
        int ink=sunset?0xff321d38:0xff123345;
        if(sunset){
            // Crumbled arch on the ridge, blocks catching the last light.
            for(int i=0;i<13;i++){
                int x=286+i*7,y=74-rng.nextInt(5)*4;
                rect(g,0xff482037,x,y,7,122);rect(g,0xff974849,x,y,7,3);
            }
            rect(g,ink,297,20,14,64);rect(g,ink,340,20,14,64);rect(g,ink,297,16,57,13);
            rect(g,0xff9a4553,296,19,4,62);rect(g,0xff9a4553,336,30,4,47);
            rect(g,ink,310,26,6,9);rect(g,ink,335,26,6,9);
            rect(g,0xffde8354,297,15,58,2);
            rect(g,0xb3e0376c,311,30,28,39);
            for(int i=0;i<28;i++)rect(g,0xbbffbabc,312+rng.nextInt(26),31+rng.nextInt(31),2,2);
            for(int i=0;i<17;i++)rect(g,0xffe6a366,145+rng.nextInt(221),66+rng.nextInt(54),2,2);
        }else{
            rect(g,0xb0a1f6e6,168,95,170,51);
            for(int i=0;i<44;i++)rect(g,0x9091cacf,179+rng.nextInt(145),96+rng.nextInt(36),3+rng.nextInt(12),1);
            for(int i=0;i<7;i++)fir(g,276+i*16,99-rng.nextInt(15),28+rng.nextInt(33),0xe61f4952);
            for(int i=0;i<6;i++)fir(g,133+i*14,103-rng.nextInt(13),19+rng.nextInt(29),0xf120485b);
        }
        for(int x=0;x<w;x+=5){
            int y=(int)(128-.21*abs(x-sx)-8*sin(x*.055)+4*rng.nextDouble());
            if(sunset && x>280)y-=20;
            rect(g,ink,x,y,5,h-y);rect(g,sunset?0xff8a3c4b:0xff326166,x,y,5,3);
        }
        if(!sunset){fir(g,338,110,92,ink);fir(g,303,121,71,ink);fir(g,359,121,59,ink);}
        else {fir(g,167,113,72,ink);fir(g,194,124,48,ink);fir(g,364,102,54,ink);}
        g.setPaint(new GradientPaint(0,84,new Color(0x0009192a,true),0,137,new Color(0xe20b1625,true)));
        g.fillRect(0,70,w,h-70);g.dispose();
        for(int y=0;y<h*2;y++)for(int x=0;x<w*2;x++){
            int rgba=scene.getRGB(x,y);
            double t=max(0,min(1,(x*.5-75)/137));
            scene.setRGB(x,y,(rgba&0xffffff)|(clamp8((rgba>>>24)*t*t*(3-2*t))<<24));
        }
        save(sunset?"mesa":"alpine",scene);
    }
    static void veil()throws Exception{
        int w=187*S,h=96*S;
        var img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            double u=x/(double)w,v=y/(double)h;
            double d=-distance((u-.5)*187,(v-.5)*96,187,96,R);
            double bottom=min(1,max(0,(v-.45)/.25));
            double shade=max(.02+.59*min(1,max(0,(.77-u)/.54)),bottom*.73);
            img.setRGB(x,y,clamp8(255*shade*min(1,max(0,d*S)))<<24|0x08131f);
        }
        save("veil",img);
    }
    static void shade()throws Exception{
        int w=456,h=292;
        var img=new BufferedImage(w*2,h*2,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<2*h;y++)for(int x=0;x<2*w;x++){
            double d=distance(x*.5-w*.5,y*.5-h*.5-4,410,246,R);
            int a=clamp8(100*exp(-max(0,d)*.14));
            img.setRGB(x,y,(a<<24)|0x041C32);
        }
        save("shadow",img);
    }
    static void icon(String name,int color,String... strokes)throws Exception{
        var img=new BufferedImage(96,96,BufferedImage.TYPE_INT_ARGB);
        var g=img.createGraphics();g.scale(4,4);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(color));
        g.setStroke(new BasicStroke(1.62f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        if(name.equals("cog")){
            var rim=new Path2D.Double();
            for(int t=0;t<8;t++){
                for(int j=0;j<4;j++){
                    double rad=Math.toRadians(45*t+new int[]{-14,-9,9,14}[j]);
                    double r=j==0||j==3?7.6:10.0;
                    double x=12+Math.cos(rad)*r,y=12+Math.sin(rad)*r;
                    if(t==0 && j==0)rim.moveTo(x,y);else rim.lineTo(x,y);
                }
            }
            rim.closePath();g.draw(rim);
        }
        for(String v:strokes){
            String[] parts=v.split(" ");
            if(parts[0].equals("o")){
                double r=Double.parseDouble(parts[3]);g.draw(new Ellipse2D.Double(Double.parseDouble(parts[1])-r,Double.parseDouble(parts[2])-r,2*r,2*r));
            }else{
                var p=new Path2D.Double();p.moveTo(Double.parseDouble(parts[0]),Double.parseDouble(parts[1]));
                for(int i=2;i<parts.length;i+=2)p.lineTo(Double.parseDouble(parts[i]),Double.parseDouble(parts[i+1]));
                g.draw(p);
            }
        }
        g.dispose();
        // A narrow coverage filter suppresses stair-stepping at fractional GUI scales.
        int[] a=img.getRGB(0,0,96,96,null,0,96);
        for(int y=1;y<95;y++)for(int x=1;x<95;x++){
            int sum=0;
            for(int j=-1;j<=1;j++)for(int i=-1;i<=1;i++)
                sum+=(a[(y+j)*96+x+i]>>>24)*(j==0?2:1)*(i==0?2:1);
            img.setRGB(x,y,((sum+8)/16)<<24|color);
        }
        if(name.equals("cog")){
            // Keep the four quadrants identical even at antialiased edges.
            for(int y=0;y<48;y++)for(int x=0;x<48;x++){
                int alpha=((img.getRGB(x,y)>>>24)+(img.getRGB(95-x,y)>>>24)
                    +(img.getRGB(x,95-y)>>>24)+(img.getRGB(95-x,95-y)>>>24)+2)/4;
                int pixel=(alpha<<24)|color;
                img.setRGB(x,y,pixel);img.setRGB(95-x,y,pixel);
                img.setRGB(x,95-y,pixel);img.setRGB(95-x,95-y,pixel);
            }
        }
        save(name,img);
        if(color!=0xFFFFFF){
            for(int y=0;y<96;y++)for(int x=0;x<96;x++)
                img.setRGB(x,y,(img.getRGB(x,y)&0xFF000000)|(color==0x8F3634?0xFFAC9A:0xE6F5FF));
            save("mist_"+name,img);
        }
    }
    public static void main(String[] args)throws Exception{
        ROOT.mkdirs();shade();contact();terrain(true);terrain(false);veil();
        for(String name:new String[]{"slot","focus","hot","swatch","bubble","orb","badge","solid","ring","selection","track"})
            skin(name,26,26,0,0,0,0);
        for(String name:new String[]{"row","well","knob","searchbar","aqua","sea","coral","rose","white","frost","milk","ink","blue","chip","shine","switch"})
            skin(name,98,38,0,0,0,0);
        skin("pane",416,252,0,0,0,0);
        int dark=0x22304A,white=0xFFFFFF;
        icon("cog",dark,"o 12 12 3.2");
        icon("close",dark,"6 6 18 18","18 6 6 18");
        icon("check",white,"4 12 9 17 20 6");
        icon("arrow",dark,"9 5 16 12 9 19");icon("back",dark,"15 5 8 12 15 19");
        icon("play",white,"7 4 20 12 7 20 7 4");
        icon("plus",dark,"5 12 19 12","12 5 12 19");icon("minus",dark,"5 12 19 12");
        icon("search",dark,"o 10 10 6.5","15 15 21 21");
        icon("people",dark,"o 9 8 3.5","2 20 2 18 4 15 6 14 12 14 14 15 16 18 16 20","16 4 19 6 19 9 17 11","18 14 21 16 22 20");
        icon("eye",dark,"2 12 5 8 9 6 15 6 19 8 22 12 19 16 15 18 9 18 5 16 2 12","o 12 12 3");
        icon("settings",dark,"3 5 10 5","16 5 21 5","o 13 5 2.4","3 12 6 12","12 12 21 12","o 9 12 2.4","3 19 13 19","19 19 21 19","o 16 19 2.4");
        icon("cycle",dark,"3 10 5 6 9 4 14 4 19 7 21 10","21 4 21 10 15 10","21 14 19 18 15 20 10 20 5 17 3 14","3 20 3 14 9 14");
        icon("cube",dark,"3 7 12 2 21 7 21 17 12 22 3 17 3 7 12 12 21 7","12 12 12 22","8 5 16 10");
        icon("mark",white,"o 12 12 9","8 16 10.6 10.6 16 8 13.4 13.4 8 16");
        icon("trash",0x8F3634,"4 6 20 6","9 6 9 3 15 3 15 6","6 6 7 20 17 20 18 6","10 10 10 16","14 10 14 16");
    }
}
