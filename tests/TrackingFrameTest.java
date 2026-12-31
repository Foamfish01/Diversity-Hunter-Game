package dhg;

import java.util.*;
import static dhg.Match.Team.*;
import dhg.TrackingFrame.Point;

/** Compare the shared feed and item tracking results with independent per-viewer calculations. */
public final class TrackingFrameTest {
    private static int checks;
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Tracking check " + checks);
        checks++;
    }
    private static Point point(int n, Match.Team role, boolean visible, double x, double y, double z) {
        return new Point(new UUID(0,n), "Player" + n, role, x, y, z, visible, false);
    }
    private static double squared(Point a, Point b) {
        double x = a.x()-b.x(), y = a.y()-b.y(), z = a.z()-b.z();
        return x*x+y*y+z*z;
    }
    private static void verify(List<Point> players, boolean live, Rules rules, int dimension) {
        var frame = TrackingFrame.capture(null, players, live, rules, dimension);
        check(TrackingFrame.capture(frame, new ArrayList<>(players), live, rules, dimension) == frame);
        for (Point viewer : players) {
            var result = frame.sight(viewer.id());
            if (viewer.team() == WATCH) {
                check(result.equals(TrackingFrame.Sight.EMPTY));
                continue;
            }
            boolean track = live && rules.canTrack(viewer.team());
            var sorted = players.stream().filter(p -> track && p.team()!=WATCH && p.team()!=viewer.team() && p.visible())
                .sorted(Comparator.comparingDouble(p -> squared(p,viewer))).toList();
            check(Objects.equals(result.nearest(), sorted.isEmpty() ? null : sorted.getFirst().id()));
            check(result.nearby() == sorted.stream().filter(p -> Math.sqrt(squared(p,viewer)) <= rules.radius()).count());
            var expected = new StringBuilder(live ? "1:" : "0:").append(dimension);
            for (var player : players) {
                if (player == viewer || !player.visible() || player.team() == WATCH) continue;
                if (player.team() != viewer.team() && !track) continue;
                long angle = Math.round(Math.toDegrees(Math.atan2(player.x()-viewer.x(), -(player.z()-viewer.z()))) * 10);
                expected.append(',').append(player.name()).append(':').append(angle)
                    .append(':').append(Math.round((float)Math.sqrt(squared(player,viewer))));
                if (player.team() != viewer.team()) {
                    expected.append(",@").append(player.id()).append(':').append((int)Math.floor(player.x()))
                        .append(':').append((int)Math.floor(player.y())).append(':').append((int)Math.floor(player.z()));
                }
            }
            check(expected.toString().equals(result.feed()));
        }
    }
    public static void main(String[] args) {
        var h = point(1,HUNTER,true,0,65,0);
        var r = point(2,RUNNER,true,-64,65,0);
        var t = point(3,RUNNER,true,64,65,0);
        var pair = List.of(h,r,t);
        verify(pair,true,Rules.DEFAULT,7);
        var frame = TrackingFrame.capture(null,pair,true,Rules.DEFAULT,7);
        check(frame.sight(h.id()).nearest().equals(r.id()) && frame.sight(h.id()).nearby()==2);
        var hidden = point(2,RUNNER,false,-64,65,0);
        var quiet = TrackingFrame.capture(frame,List.of(h,hidden,t),true,Rules.DEFAULT,7);
        check(quiet != frame && quiet.sight(h.id()).nearest().equals(t.id()));
        check(!quiet.sight(h.id()).feed().contains(r.name()) && !quiet.sight(h.id()).feed().contains(r.id().toString()));
        check(quiet.sight(hidden.id()).feed().contains(h.name()));
        var lobby = TrackingFrame.capture(frame,pair,false,Rules.DEFAULT,7);
        check(lobby.sight(h.id()).feed().equals("0:7"));
        check(TrackingFrame.capture(frame,pair,true,Rules.DEFAULT,8).sight(h.id()).feed().startsWith("1:8,"));
        check(TrackingFrame.capture(frame,List.of(h),true,Rules.DEFAULT,7).sight(h.id()).nearest()==null);
        var moved = point(2,RUNNER,true,-64.25,66.2,-0.1);
        var next = TrackingFrame.capture(quiet,List.of(h,moved),true,Rules.DEFAULT,7);
        check(next.sight(h.id()).nearby()==0 && next.sight(h.id()).feed().endsWith(":-65:66:-1"));
        var off = new Rules(0,1,90,1,0,64,15,Rules.Tracking.OFF,false);
        check(TrackingFrame.capture(frame,pair,true,off,7).sight(h.id()).feed().equals("1:7"));
        var timer=new CrouchTimer();
        for(int i=0;i<1300;i++){
            timer.sample(r.id(),true,30+i);
            timer.sample(t.id(),i>=5,30+i);
            check(timer.revealed(r.id())==(i>=600 && i<660 || i>=1200 && i<1260));
            check(timer.revealed(t.id())==(i>=605 && i<665 || i>=1205 && i<1265));
        }
        timer.sample(r.id(),false,1330);
        timer.sample(r.id(),true,1331);
        check(!timer.sample(r.id(),true,1930) && !timer.revealed(r.id()));
        check(timer.sample(r.id(),true,1931) && timer.revealed(r.id()));
        check(timer.forget(r.id()) && !timer.revealed(r.id()));
        timer.clear();
        timer.sample(t.id(),true,1835);
        check(!timer.revealed(t.id()));
        var pulse=new Point(r.id(),r.name(),RUNNER,-64,65,0,true,true);
        var broadcast=List.of(h,pulse,t);
        var pulseFrame=TrackingFrame.capture(frame,broadcast,true,Rules.DEFAULT,7);
        check(pulseFrame.sight(h.id()).feed().contains(",@"+r.id()+":-64:65:0,!"+r.id()));
        check(pulseFrame.sight(t.id()).feed().contains(",!"+r.id()) && !pulseFrame.sight(t.id()).feed().contains(",@"+r.id()));
        check(!pulseFrame.sight(r.id()).feed().contains(",!"+r.id()));
        check(TrackingFrame.capture(pulseFrame,broadcast,true,off,7).sight(h.id()).feed().equals("1:7"));
        check(!TrackingFrame.capture(pulseFrame,broadcast,false,off,7).sight(t.id()).feed().contains(",!"));
        var invisible=new Point(r.id(),r.name(),RUNNER,-64,65,0,false,true);
        check(TrackingFrame.capture(pulseFrame,List.of(h,invisible),true,Rules.DEFAULT,7).sight(h.id()).feed().equals("1:7"));
        var random = new Random(31);
        var crowd = new ArrayList<Point>();
        for (int i=0; i<100; i++)
            crowd.add(point(i, i<60 ? HUNTER : i<95 ? RUNNER : WATCH, i%8!=0,
                random.nextDouble()*200-100,random.nextDouble()*80,random.nextDouble()*200-100));
        for (var mode : Rules.Tracking.values()) for (boolean live : new boolean[]{false,true})
            verify(crowd,live,new Rules(0,1,90,1,0,64,15,mode,false),-21);
        System.out.println("Tracking checks passed: " + checks);
    }
}
