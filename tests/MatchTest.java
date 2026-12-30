package dhg;

import java.util.*;
import static dhg.Match.Team.*;
import static dhg.Match.Result.*;
import static dhg.Match.Goal.*;

public class MatchTest {
    private static final UUID h = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
    private static final Set<UUID> both = Set.of(h, a);
    static int assertions;
    static void check(boolean ok) {
        assertions++;
        if (!ok) throw new AssertionError("check " + assertions);
    }
    static void rejected(Runnable action) {
        try { action.run(); }
        catch (IllegalStateException | IllegalArgumentException expected) { check(true); return; }
        throw new AssertionError("action should have been rejected");
    }
    static Match lobby(Match.Goal goal) {
        var m = new Match();
        m.join(h, HUNTER); m.join(a, RUNNER); m.goal(goal);
        return m;
    }
    public static void main(String[] args) {
        var m = lobby(DRAGON);
        rejected(() -> m.start(Set.of(a)));
        m.join(h,HUNTER);
        m.start(both);
        rejected(() -> m.join(h, RUNNER));
        rejected(() -> m.goal(NETHER));
        rejected(() -> m.rules(Rules.DEFAULT));
        check(m.death(h) == null && m.team(h) == HUNTER);
        check(m.dragon(false) == null && m.dragon(true) == RUNNERS);
        m.finish();
        check(!m.running() && m.death(a) == null);
        m.start(both);
        check(m.death(a) == HUNTERS);
        m.finish();
        check(m.team(a) == RUNNER && m.lives(a) == 1);
        for (var goal : List.of(PORTAL,NETHER,END)) {
            var r = lobby(goal); r.start(both);
            check(r.travel(h,true,true,true) == null);
            check(r.travel(b,true,true,true) == null);
            check(r.travel(a,false,false,false) == null);
            check(r.travel(a,goal==PORTAL,goal==NETHER,goal==END) == RUNNERS);
        }
        var timed = lobby(END);
        var rules = new Rules(1,2,1,2,1,32,15,Rules.Tracking.HUNTERS,true);
        check(Rules.read(rules.properties()).equals(rules));
        check(rules.canTrack(HUNTER) && !rules.canTrack(RUNNER) && !rules.canTrack(WATCH));
        timed.rules(rules);
        rejected(() -> timed.start(both));
        timed.join(b, RUNNER);
        var three = Set.of(h,a,b);
        timed.start(three);
        check(timed.death(b) == null && timed.lives(b) == 1);
        check(timed.travel(a,false,false,true) == null);
        check(timed.travel(a,false,false,true) == null && timed.reached() == 1);
        check(timed.travel(b,false,false,true) == RUNNERS);
        timed.finish(); timed.start(three);
        check(timed.death(h) == RUNNERS);
        timed.finish(); timed.start(three);
        for(int i=0; i<19; i++) check(timed.advance(both) == null);
        check(timed.advance(three) == null);
        for(int i=0; i<19; i++) check(timed.advance(both) == null);
        check(timed.advance(both) == HUNTERS);
        timed.finish(); timed.start(three);
        for(int i=1; i<1200; i++) check(timed.advance(three) == null);
        check(timed.advance(three) == HUNTERS);
        var large = new Match();
        var ids = new LinkedHashSet<UUID>();
        for(int i=0;i<100;i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            large.join(id, i<90 ? HUNTER : RUNNER);
        }
        large.start(ids);
        check(large.count(HUNTER) == 90 && large.count(RUNNER) == 10);
        var runners = ids.stream().skip(90).toList();
        for(int i=0; i<9; i++) check(large.death(runners.get(i)) == null);
        check(large.death(runners.getLast()) == HUNTERS);
        rejected(() -> new Rules(-1,1,1,2,3,4,10,Rules.Tracking.ALL,false));
        rejected(() -> new Rules(1,1,1,2,3,4,0,Rules.Tracking.ALL,false));
        System.out.println("Match checks passed: " + assertions);
    }
}
