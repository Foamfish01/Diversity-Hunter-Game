package dhg.client;

import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Optional Xaero player trackers. No map classes are linked on a vanilla client or server. */
public final class XaeroLink {
    private XaeroLink(){}
    private static final System.Logger LOG=System.getLogger(dhg.Brand.NAME);
    private static final Adapter MINI=new Adapter("xaero.common.HudMod",
            "xaero.hud.minimap.player.tracker.system.IRenderedPlayerTracker",true);
    private static final Adapter WORLD=new Adapter("xaero.map.WorldMap",
            "xaero.map.radar.tracker.system.IPlayerTrackerSystem",false);
    public static void init(){
        MINI.install();WORLD.install();
    }
    static boolean available(){
        return MINI.registered || WORLD.registered ||
            Minecraft.getInstance().level==null && (MINI.present() || WORLD.present());
    }

    record Bounds(int x,int y,int width,int height){}
    private static Object module;
    private static Method session,active,x,y,width,height;
    private static long queryAfter;
    private static Bounds bounds;
    private static int windowW,windowH;
    // Use Xaero's own scaled layout. Failure here must not disable either player tracker.
    static Bounds minimapBounds(int w,int h){
        if(!MINI.registered)return null;
        long now=System.nanoTime();
        if(now<queryAfter && windowW==w && windowH==h)return bounds;
        windowW=w;windowH=h;queryAfter=now+200_000_000L;
        try{
            if(module==null){
                var loader=XaeroLink.class.getClassLoader();
                module=Class.forName("xaero.hud.minimap.BuiltInHudModules",false,loader).getField("MINIMAP").get(null);
                if(module==null)return null;
                session=module.getClass().getMethod("getCurrentSession");
                var type=Class.forName("xaero.hud.module.ModuleSession",false,loader);
                active=type.getMethod("isActive");
                x=type.getMethod("getEffectiveX",int.class,double.class);
                y=type.getMethod("getEffectiveY",int.class,double.class);
                width=type.getMethod("getWidth",double.class);
                height=type.getMethod("getHeight",double.class);
            }
            Object s=session.invoke(module);
            double scale=Minecraft.getInstance().getWindow().getGuiScale();
            bounds=s==null || !(boolean)active.invoke(s)?null:
                new Bounds((int)x.invoke(s,w,scale),(int)y.invoke(s,h,scale),(int)width.invoke(s,scale),(int)height.invoke(s,scale));
        }catch(ReflectiveOperationException | RuntimeException | LinkageError incompatible){
            bounds=null;queryAfter=Long.MAX_VALUE;
            LOG.log(System.Logger.Level.DEBUG,"Xaero layout information unavailable",incompatible);
        }
        return bounds;
    }

    private static final class Adapter {
        private final String owner,api;
        private final boolean minimap;
        private boolean done,registered;
        private int attempts;
        Adapter(String owner,String api,boolean minimap){this.owner=owner;this.api=api;this.minimap=minimap;}
        private Boolean installed;
        boolean present(){
            if(installed==null){
                try{Class.forName(api,false,XaeroLink.class.getClassLoader());installed=true;}
                catch(ClassNotFoundException | LinkageError ignored){installed=false;}
            }
            return installed;
        }
        void install(){
            if(done || attempts++%20!=0)return;
            try{
                ClassLoader loader=XaeroLink.class.getClassLoader();
                Class<?> mod=Class.forName(owner,false,loader);
                Class<?> tracker=Class.forName(api,false,loader);
                Object manager;
                if(minimap){
                    Object instance=mod.getField("INSTANCE").get(null);
                    if(instance==null)return;
                    manager=mod.getMethod("getRenderedPlayerTrackerManager").invoke(instance);
                }else manager=mod.getField("playerTrackerSystemManager").get(null);
                if(manager==null)return;
                Class<?> reader=tracker.getMethod("getReader").getReturnType();
                Object access=Proxy.newProxyInstance(reader.getClassLoader(),new Class<?>[]{reader},XaeroLink::read);
                Object system=Proxy.newProxyInstance(tracker.getClassLoader(),new Class<?>[]{tracker},(proxy,method,args)->
                    switch(method.getName()){
                        case "getReader" -> access;
                        case "getTrackedPlayerIterator" -> points().iterator();
                        default -> objectMethod(proxy,method,args);
                    });
                manager.getClass().getMethod("register",String.class,tracker).invoke(manager,"diversityhunter",system);
                registered=done=true;
                LOG.log(System.Logger.Level.INFO,"Registered Polaris Manhunt player tracker with "+owner);
            }catch(ClassNotFoundException absent){done=true;}
            catch(ReflectiveOperationException | RuntimeException | LinkageError incompatible){
                done=true;
                LOG.log(System.Logger.Level.WARNING,"Cannot attach Polaris Manhunt player tracker to "+owner,incompatible);
            }
        }
    }
    private static Object objectMethod(Object proxy,Method m,Object[] args){
        return switch(m.getName()){
            case "toString" -> "PolarisManhuntTracker";
            case "equals" -> proxy==args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> throw new UnsupportedOperationException(m.getName());
        };
    }
    private static Object read(Object proxy,Method m,Object[] args){
        if(m.getDeclaringClass()==Object.class)return objectMethod(proxy,m,args);
        var point=(Point)args[0];
        return switch(m.getName()){
            case "getId" -> point.id;
            case "getDimension" -> point.dimension;
            case "getX" -> point.x;
            case "getY" -> point.y;
            case "getZ" -> point.z;
            default -> throw new UnsupportedOperationException(m.getName());
        };
    }
    private record Point(UUID id,double x,double y,double z,ResourceKey<Level> dimension){}
    private static Component cachedFeed;
    private static ResourceKey<Level> dimension;
    private static List<Point> cached=List.of();
    // Xaero queries this while its full-screen map is open too, independent of HUD extraction.
    private static List<Point> points(){
        var mc=Minecraft.getInstance();
        if(!HudStyle.xaero || mc.player==null || mc.level==null || mc.getConnection()==null
                || mc.player.isSpectator() || !mc.player.isAlive())return List.of();
        int own=TeamNames.role(mc.player.getScoreboardName());
        if(own==0)return List.of();
        var channel=mc.level.getScoreboard().getPlayerTeam("dhg_bearings");
        if(channel==null)return List.of();
        var feed=channel.getPlayerPrefix();
        if(feed!=cachedFeed || dimension!=mc.level.dimension()){
            dimension=mc.level.dimension();
            cachedFeed=feed;
            cached=parse(feed.getString(),dimension);
        }
        if(cached.isEmpty())return cached;
        var visible=new ArrayList<Point>(cached.size());
        for(var point:cached){
            var info=mc.getConnection().getPlayerInfo(point.id);
            if(info==null || TeamNames.role(info.getProfile().name())!=3-own)continue;
            var entity=mc.level.getPlayerByUUID(point.id);
            if(entity!=null && dhg.Visibility.hidden(entity))continue;
            visible.add(point);
        }
        return visible;
    }
    private static List<Point> parse(String feed,ResourceKey<Level> dim){
        if(feed.length()>131072 || !feed.startsWith("1:"+dim.toString().hashCode()+","))return List.of();
        var points=new ArrayList<Point>();
        for(String entry:feed.split(",",2050)){
            if(!entry.startsWith("@"))continue;
            var fields=entry.substring(1).split(":",4);
            if(fields.length!=4 || fields[0].length()!=36)continue;
            try{
                var id=UUID.fromString(fields[0]);
                int x=Integer.parseInt(fields[1]),y=Integer.parseInt(fields[2]),z=Integer.parseInt(fields[3]);
                if(x < -30000000 || x>30000000 || z < -30000000 || z>30000000 || y < -2032 || y>2031)continue;
                points.add(new Point(id,x+.5,y,z+.5,dim));
            }catch(IllegalArgumentException ignored){}
        }
        return List.copyOf(points);
    }
}
