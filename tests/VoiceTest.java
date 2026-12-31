package dhg;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.config.ConfigAccessor;
import de.maxhenkel.voicechat.api.events.*;
import dhg.voice.PolarisVoicePlugin;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.*;
import static dhg.Match.Team.*;

/** API-level tests without opening a socket or microphone. */
public class VoiceTest {
    static final Map<Class<?>,Consumer<Event>> events=new HashMap<>();
    static final Map<UUID,Group> members=new HashMap<>();
    static final Set<UUID> offline=new HashSet<>();
    static int writes,checks;
    static void check(boolean ok){if(!ok)throw new AssertionError("voice check "+checks);checks++;}
    static <T> T stub(Class<T> type,BiFunction<String,Object[],Object> call){
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},
                (self,method,args)->call.apply(method.getName(),args)));
    }
    static VoicechatConnection connection(UUID id){
        Group snapshot=members.get(id);
        return stub(VoicechatConnection.class,(key,args)->switch(key){
            case "getPlayer" -> stub(ServerPlayer.class,(method,p)->id);
            case "isInstalled","isConnected" -> !offline.contains(id);
            case "getGroup" -> snapshot;
            case "setGroup" -> {writes++;members.put(id,(Group)args[0]);yield null;}
            default -> throw new AssertionError(key);
        });
    }
    static Group.Builder builder(){
        var params=new HashMap<String,Object>();
        var self=new Group.Builder[1];
        self[0]=stub(Group.Builder.class,(key,args)->{
            if(!key.equals("build")){params.put(key,args[0]);return self[0];}
            check(params.get("setType")==Group.Type.ISOLATED && Boolean.TRUE.equals(params.get("setHidden")));
            check(Boolean.FALSE.equals(params.get("setPersistent")) && params.containsKey("setPassword"));
            var id=UUID.randomUUID();
            return stub(Group.class,(method,p)->method.equals("getId")?id:params.get(method.replace("get","set")));
        });
        return self[0];
    }
    static void start(boolean enabled){
        var api=stub(VoicechatServerApi.class,(key,args)->switch(key){
            case "groupBuilder" -> builder();
            case "getConnectionOf" -> connection((UUID)args[0]);
            case "getServerConfig" -> stub(ConfigAccessor.class,(a,b)->enabled);
            default -> throw new AssertionError(key);
        });
        events.get(VoicechatServerStartedEvent.class).accept(stub(VoicechatServerStartedEvent.class,(a,b)->api));
    }
    static boolean blocked(Class<? extends Event> type,VoicechatConnection sender,UUID recipient,String source){
        boolean[] cancelled={false};
        events.get(type).accept(stub(type,(name,args)->switch(name){
            case "getSenderConnection","getConnection" -> sender;
            case "getReceiverConnection" -> connection(recipient);
            case "getSource" -> source;
            case "getGroup" -> members.get(recipient);
            case "cancel" -> cancelled[0]=true;
            default -> throw new AssertionError(name);
        }));
        return cancelled[0];
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args){
        new PolarisVoicePlugin().registerEvents(stub(EventRegistration.class,(k,a)->{
            events.put((Class<?>)a[0],(Consumer<Event>)a[1]);return null;
        }));
        var a=UUID.randomUUID();var b=UUID.randomUUID();var c=UUID.randomUUID();var d=UUID.randomUUID();
        var teams=Map.of(a,HUNTER,b,HUNTER,c,RUNNER,d,WATCH);
        start(true);
        var link=TeamVoice.active;
        link.sync(teams);link.sync(teams);
        check(writes==4 && members.get(a)==members.get(b) && members.get(a)!=members.get(c));
        check(!blocked(StaticSoundPacketEvent.class,connection(a),b,"group"));
        check(blocked(StaticSoundPacketEvent.class,connection(a),c,"group"));
        check(blocked(EntitySoundPacketEvent.class,connection(c),a,"proximity"));
        check(blocked(LocationalSoundPacketEvent.class,connection(d),c,"spectator"));
        check(blocked(JoinGroupEvent.class,connection(a),c,""));
        check(blocked(JoinGroupEvent.class,connection(UUID.randomUUID()),a,""));
        var previous=connection(a);
        link.sync(Map.of(a,WATCH,b,HUNTER,c,RUNNER,d,WATCH));
        check(members.get(a)==members.get(d));
        check(blocked(MicrophonePacketEvent.class,previous,b,""));
        check(!blocked(MicrophonePacketEvent.class,connection(a),d,""));
        check(blocked(StaticSoundPacketEvent.class,previous,b,"group"));
        offline.add(b);members.remove(b);link.sync(teams);
        check(members.get(b)==null);
        offline.clear();link.sync(teams);
        check(members.get(b)==members.get(a));
        var outside=builderForOtherMod();
        members.put(c,outside);link.sync(Map.of());
        check(members.get(a)==null && members.get(c)==outside);
        check(!blocked(EntitySoundPacketEvent.class,connection(a),b,"proximity"));
        events.get(VoicechatServerStoppedEvent.class).accept(null);check(TeamVoice.active==null);
        start(false);TeamVoice.active.sync(teams);
        check(blocked(MicrophonePacketEvent.class,connection(a),b,""));
        System.out.println("Voice routing checks passed: "+checks);
    }
    static Group builderForOtherMod(){var uid=UUID.randomUUID();return stub(Group.class,(key,args)->uid);}
}
