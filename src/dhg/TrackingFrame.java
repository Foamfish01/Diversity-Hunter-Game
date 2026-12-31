package dhg;

import java.util.*;
import static dhg.Match.Team.*;

/** One immutable view of a dimension. Never retain live players or connections between ticks. */
final class TrackingFrame {
    record Point(UUID id, String name, Match.Team team, double x, double y, double z, boolean visible, boolean revealed) {
        private String location() {
            return ",@" + id + ':' + (int)Math.floor(x) + ':' + (int)Math.floor(y) + ':' + (int)Math.floor(z);
        }
    }
    record Sight(String feed, UUID nearest, int nearby) {
        static final Sight EMPTY = new Sight("", null, 0);
    }

    private final List<Point> points;
    private final boolean live;
    private final Rules rules;
    private final int dimension;
    private final Map<UUID,Sight> sights = new HashMap<>();

    static TrackingFrame capture(TrackingFrame last, List<Point> points, boolean live, Rules rules, int dimension) {
        // A hidden viewer can still move and see others. Its own position must participate in equality.
        if (last != null && last.live == live && last.dimension == dimension &&
                last.rules.equals(rules) && last.points.equals(points)) return last;
        return new TrackingFrame(points, live, rules, dimension);
    }

    private TrackingFrame(List<Point> roster, boolean live, Rules rules, int dimension) {
        this.points = List.copyOf(roster);
        this.live = live;
        this.rules = rules;
        this.dimension = dimension;
        String header = (live ? "1:" : "0:") + dimension;
        String[] locations = new String[points.size()];
        for (int i = 0; i < points.size(); i++) {
            Point p = points.get(i);
            if (live && p.visible && p.team != WATCH && rules.canTrack(p.team == HUNTER ? RUNNER : HUNTER))
                locations[i] = p.location();
        }
        for (Point viewer : points) {
            if (viewer.team == WATCH) continue;
            boolean opponents = live && rules.canTrack(viewer.team);
            var feed = new StringBuilder(header);
            double best = Double.POSITIVE_INFINITY;
            UUID nearest = null;
            int nearby = 0;
            for (int i = 0; i < points.size(); i++) {
                Point target = points.get(i);
                if (target == viewer || !target.visible || target.team == WATCH) continue;
                boolean enemy = viewer.team != target.team;
                if (enemy && !opponents) continue;
                double dx = target.x - viewer.x, dy = target.y - viewer.y, dz = target.z - viewer.z;
                double squared = dx * dx + dy * dy + dz * dz;
                float distance = (float)Math.sqrt(squared);
                if (enemy) {
                    // Strict comparison preserves the old stable ordering for equidistant targets.
                    if (squared < best) { best = squared; nearest = target.id; }
                    if (distance <= rules.radius()) nearby++;
                }
                if (target.name.indexOf(':') >= 0 || target.name.indexOf(',') >= 0) continue;
                long angle = Math.round(Math.toDegrees(Math.atan2(dx, -dz)) * 10);
                feed.append(',').append(target.name).append(':').append(angle).append(':').append(Math.round(distance));
                if (enemy) feed.append(locations[i]);
                // Only authorized viewers may override local crouch filtering during this pulse.
                if (live && target.revealed) feed.append(",!").append(target.id);
            }
            sights.put(viewer.id, new Sight(feed.toString(), nearest, nearby));
        }
    }

    Sight sight(UUID id) { return sights.getOrDefault(id, Sight.EMPTY); }
}
