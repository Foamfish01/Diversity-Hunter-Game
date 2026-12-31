package dhg;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import static dhg.Match.Team.WATCH;

/** Own one frame per occupied level, shared by the scoreboard feed and item compass. */
final class BearingFeed {
    private final Map<Level,TrackingFrame> frames = new IdentityHashMap<>();

    void refresh(Game game) {
        Map<Level,List<TrackingFrame.Point>> rosters = new IdentityHashMap<>();
        for (var player : game.players()) {
            var role = game.match.team(player.getUUID());
            if (role == WATCH || !player.isAlive() || player.isSpectator()) continue;
            rosters.computeIfAbsent(player.level(), k -> new ArrayList<>()).add(new TrackingFrame.Point(
                player.getUUID(), player.getScoreboardName(), role, player.getX(), player.getY(), player.getZ(),
                !game.hidden(player), game.crouch.revealed(player.getUUID())));
        }
        frames.keySet().retainAll(rosters.keySet());
        rosters.forEach((level, roster) -> frames.put(level, TrackingFrame.capture(
            frames.get(level), roster, game.match.running(), game.match.rules(), level.dimension().toString().hashCode())));
    }

    TrackingFrame.Sight sight(ServerPlayer player) {
        var frame = frames.get(player.level());
        return frame == null ? TrackingFrame.Sight.EMPTY : frame.sight(player.getUUID());
    }
}
