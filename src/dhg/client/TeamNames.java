package dhg.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.entity.player.Player;
import dhg.Visibility;
import java.util.*;

/** Client colors also work for players who already belong to a world scoreboard team. */
public final class TeamNames {
    private TeamNames(){}
    private static Component lastFeed;
    private static int lastDimension;
    private static final Set<UUID> revealed=new HashSet<>();
    public static boolean hidden(Player player){
        var level=Minecraft.getInstance().level;
        if(level==null || !Visibility.crouching(player))return Visibility.hidden(player,false);
        var channel=level.getScoreboard().getPlayerTeam("dhg_bearings");
        if(channel==null)return true;
        var feed=channel.getPlayerPrefix();
        int dim=level.dimension().toString().hashCode();
        if(feed!=lastFeed || dim!=lastDimension){
            lastFeed=feed;
            lastDimension=dim;
            revealed.clear();
            String payload=feed.getString();
            if(payload.length()<=131072 && payload.startsWith("1:"+dim+",") && payload.contains(",!")){
                for(String entry:payload.split(",",2050)){
                    if(entry.length()!=37 || entry.charAt(0)!='!')continue;
                    try{revealed.add(UUID.fromString(entry.substring(1)));}
                    catch(IllegalArgumentException ignored){}
                }
            }
        }
        return Visibility.hidden(player,revealed.contains(player.getUUID()));
    }
    private static int role(PlayerTeam team){
        if(team==null)return 0;
        return switch(team.getName()){
            case "dhg_hunters" -> 1;
            case "dhg_runners" -> 2;
            case "dhg_watch" -> 3;
            case "dhg_out" -> 4;
            default -> 0;
        };
    }
    public static int role(String name){
        int id=displayRole(name);
        return id>2?0:id;
    }
    public static int displayRole(String name){
        var level=Minecraft.getInstance().level;
        if(level==null)return 0;
        var board=level.getScoreboard();
        int id=role(board.getPlayersTeam(name));
        return id==0?role(board.getPlayersTeam("#dhg:"+name)):id;
    }
    public static Component tint(Component value,int id){
        if(id<=2)return value.copy().withColor(HudStyle.colors[id]);
        var clean=value.copy().withColor(0xffffff);
        if(id==4 && !value.getString().endsWith(" ✖"))
            clean.append(Component.literal(" ✖").withColor(0xff4545));
        return clean;
    }
    static int label(int id){
        int rgb=HudStyle.colors[id];
        return 0xff000000|(HudStyle.isDark()?GlassScreen.mix(rgb,0xffffff,.35):HudStyle.textAccent(rgb));
    }
}
