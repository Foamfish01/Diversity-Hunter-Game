package dhg.voice;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.*;
import dhg.TeamVoice;
import dhg.Match.Team;
import java.util.*;

/** Loaded only through Simple Voice Chat's Fabric entrypoint or Forge/NeoForge annotation scan. */
@ForgeVoicechatPlugin
public final class PolarisVoicePlugin implements VoicechatPlugin {
    private static final System.Logger LOG = System.getLogger("PolarisManhunt");
    private volatile Session session;

    @Override public String getPluginId() { return "diversityhunter"; }

    @Override public void registerEvents(EventRegistration events) {
        events.registerEvent(VoicechatServerStartedEvent.class, event -> {
            var api=event.getVoicechat();
            var next=new Session(api);
            session=next;
            TeamVoice.active=next;
            if(next.groupsEnabled())LOG.log(System.Logger.Level.INFO,"Polaris Manhunt team voice ready");
            else LOG.log(System.Logger.Level.WARNING,"Voice groups disabled. Blocking proximity fallback for team members.");
        });
        events.registerEvent(VoicechatServerStoppedEvent.class, event -> {
            if(TeamVoice.active==session)TeamVoice.active=null;
            session=null;
        });
        events.registerEvent(JoinGroupEvent.class, event -> {
            var current=session;
            if(current!=null && !current.allowed(event.getConnection(),event.getGroup()))event.cancel();
        });
        // Voice packets originate on a different thread. Never access the mutable match or world here.
        events.registerEvent(MicrophonePacketEvent.class, event -> {
            var current=session;
            var sender=event.getSenderConnection();
            if(current!=null && sender!=null && !current.allowed(sender,sender.getGroup()))event.cancel();
        });
        events.registerEvent(StaticSoundPacketEvent.class,this::filter);
        events.registerEvent(EntitySoundPacketEvent.class,this::filter);
        events.registerEvent(LocationalSoundPacketEvent.class,this::filter);
    }

    private void filter(SoundPacketEvent<?> event) {
        var current=session;
        var from=event.getSenderConnection();
        var to=event.getReceiverConnection();
        if(current==null || from==null || to==null)return;
        var channels=current.channels;
        var a=channels.get(from.getPlayer().getUuid());
        var b=channels.get(to.getPlayer().getUuid());
        if(a!=b || (a!=null && !SoundPacketEvent.SOURCE_GROUP.equals(event.getSource())))event.cancel();
    }

    private static final class Session extends TeamVoice {
        private final VoicechatServerApi api;
        private final Map<Team,Group> groups=new EnumMap<>(Team.class);
        private final Set<UUID> managed=new HashSet<>();
        private volatile Map<UUID,Team> channels=Map.of();
        private boolean warned;
        private final boolean enabled;
        @Override public boolean groupsEnabled(){return enabled;}

        Session(VoicechatServerApi api) {
            this.api=api;
            enabled=api.getServerConfig().getBoolean("enable_groups",true);
            if(!enabled)return;
            // Non-persistent groups are registered on first use and disappear when empty.
            for(var team:Team.values()){
                String name=switch(team){case HUNTER->"PM Hunters";case RUNNER->"PM Runners";case WATCH->"PM Spectators";};
                groups.put(team,api.groupBuilder().setName(name).setHidden(true).setPersistent(false)
                    .setPassword(UUID.randomUUID().toString()).setType(Group.Type.ISOLATED).build());
            }
        }

        private boolean owns(Group group){
            if(group!=null)for(var g:groups.values())if(g.getId().equals(group.getId()))return true;
            return false;
        }

        boolean allowed(VoicechatConnection connection,Group group){
            Team team=channels.get(connection.getPlayer().getUuid());
            if(team==null)return !owns(group);
            return enabled && group!=null && groups.get(team).getId().equals(group.getId());
        }

        @Override public void sync(Map<UUID,Team> next) {
            // Publish before changing membership so neither a stale group nor proximity can carry speech.
            if(!next.equals(channels))channels=Map.copyOf(next);
            if(!enabled)return;
            managed.addAll(next.keySet());
            for(var it=managed.iterator();it.hasNext();){
                UUID id=it.next();
                Team team=next.get(id);
                try {
                    var c=api.getConnectionOf(id);
                    if(team==null){
                        if(c!=null && owns(c.getGroup()))c.setGroup(null);
                        it.remove();
                    }else if(c!=null && c.isConnected() && c.isInstalled() && !allowed(c,c.getGroup())){
                        // Never unmute a client or change microphone activation settings.
                        c.setGroup(groups.get(team));
                    }
                }catch(RuntimeException ex){
                    if(!warned)LOG.log(System.Logger.Level.WARNING,"Unable to synchronize a team voice group",ex);
                    warned=true;
                }
            }
        }
    }
}
