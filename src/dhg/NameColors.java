package dhg;

import java.util.*;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import static net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket.*;
import static dhg.Match.Team.*;

/** A connection-local view only. No persistent /team membership or combat rules are changed. */
final class NameColors {
    final BearingFeed feed = new BearingFeed();
    private final Scoreboard view=new Scoreboard();
    private final PlayerTeam hunters=team("dhg_hunters",true), runners=team("dhg_runners",false);
    private final PlayerTeam spectators=watchers(false),eliminated=watchers(true);
    // This team has no members. Its prefix carries a private, per-viewer bearing feed.
    private final PlayerTeam bearings=view.addPlayerTeam("dhg_bearings");
    // No members. The open lobby can read progress without re-opening a dismissed dialog.
    private final PlayerTeam readiness=view.addPlayerTeam("dhg_ready");
    private String lastReady = "";
    private final Map<ServerGamePacketListenerImpl,String> lastFeed=new HashMap<>();
    private final Set<ServerGamePacketListenerImpl> viewers=new HashSet<>();
    private final Map<String,PlayerTeam> previous=new HashMap<>();
    private PlayerTeam team(String key,boolean hunter){
        var team=view.addPlayerTeam(key);
        // #if 2
        team.setColor(Optional.of(hunter?net.minecraft.world.scores.TeamColor.RED:net.minecraft.world.scores.TeamColor.BLUE));
        // #else
        team.setColor(hunter?net.minecraft.ChatFormatting.RED:net.minecraft.ChatFormatting.BLUE);
        // #end
        team.setSeeFriendlyInvisibles(false);
        return team;
    }
    private PlayerTeam watchers(boolean out){
        var team=view.addPlayerTeam(out?"dhg_out":"dhg_watch");
        // #if 2
        team.setColor(Optional.of(net.minecraft.world.scores.TeamColor.WHITE));
        // #else
        team.setColor(net.minecraft.ChatFormatting.WHITE);
        // #end
        team.setSeeFriendlyInvisibles(false);
        if(out)team.setPlayerSuffix(net.minecraft.network.chat.Component.literal(" ✖").withColor(0xff4545));
        return team;
    }
    private void send(ClientboundSetPlayerTeamPacket packet){
        for(var connection:viewers)connection.send(packet);
    }
    void sync(Game game){
        var current=new HashSet<ServerGamePacketListenerImpl>();
        var next=new HashMap<String,PlayerTeam>();
        var board=game.server.getScoreboard();
        for(var player:game.players()){
            current.add(player.connection);
            var role=game.match.team(player.getUUID());
            if(role==WATCH && !game.match.running() && !game.match.selected(player.getUUID()))continue;
            String name=player.getScoreboardName();
            // An alias leaves an existing vanilla team's prefix, visibility and collision settings intact.
            if(board.getPlayersTeam(name)!=null)name="#dhg:"+name;
            next.put(name,role==HUNTER?hunters:role==RUNNER?runners:
                    game.match.eliminated(player.getUUID())?eliminated:spectators);
        }
        viewers.retainAll(current);
        lastFeed.keySet().retainAll(current);
        previous.forEach((name,team)->{
            if(next.containsKey(name))return;
            view.removePlayerFromTeam(name);
            if(board.getPlayersTeam(name)==null)send(createPlayerPacket(team,name,Action.REMOVE));
        });
        next.forEach((name,team)->{
            if(previous.get(name)==team)return;
            view.addPlayerToTeam(name,team);
            send(createPlayerPacket(team,name,Action.ADD));
        });
        previous.clear();
        previous.putAll(next);
        String progress = game.match.running() || game.restartPending() ? "" : game.readiness();
        if (!progress.equals(lastReady)) {
            lastReady = progress;
            readiness.setPlayerPrefix(net.minecraft.network.chat.Component.literal(progress));
            send(createAddOrModifyPacket(readiness, false));
            if (!progress.isEmpty() && !game.match.countingDown()) {
                var counts = net.minecraft.network.chat.Component.literal(progress.substring(0, progress.indexOf('\n'))).withColor(0x73F1D2);
                for (var p : game.players()) p.sendSystemMessage(counts, true);
            }
        }
        for(var connection:current)if(viewers.add(connection)){
            connection.send(createAddOrModifyPacket(hunters,true));
            connection.send(createAddOrModifyPacket(runners,true));
            connection.send(createAddOrModifyPacket(spectators,true));
            connection.send(createAddOrModifyPacket(eliminated,true));
            connection.send(createAddOrModifyPacket(readiness,true));
        }
        feed.refresh(game);
        for(var viewer:game.players()){
            String feed=this.feed.sight(viewer).feed();
            String old=lastFeed.put(viewer.connection,feed);
            if(feed.equals(old))continue;
            bearings.setPlayerPrefix(net.minecraft.network.chat.Component.literal(feed));
            viewer.connection.send(createAddOrModifyPacket(bearings,old==null));
        }
    }
}
