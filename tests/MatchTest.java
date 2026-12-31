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
        var pregame = lobby(DRAGON);
        var online = Set.of(h, a, b);
        pregame.join(b, WATCH);
        rejected(() -> pregame.prepare(b));
        rejected(() -> pregame.prepare(UUID.randomUUID()));
        rejected(() -> pregame.beginCountdown(Set.of(h, b), true));
        pregame.prepare(h);
        rejected(() -> pregame.beginCountdown(online, false));
        pregame.prepare(a);
        pregame.toggle(a, HUNTER);
        check(!pregame.ready(a));
        pregame.toggle(a, RUNNER);
        pregame.prepare(a);
        pregame.beginCountdown(online, false);
        rejected(() -> pregame.beginCountdown(online, true));
        rejected(() -> pregame.toggle(h, WATCH));
        check(pregame.countdownTick() == 5);
        pregame.unprepare(a);
        pregame.cancelCountdown();
        check(!pregame.countingDown() && pregame.countdownTick() == -1);
        rejected(() -> pregame.beginCountdown(online, false));
        pregame.beginCountdown(online, true);
        for (int tick=0; tick<100; tick++) {
            check(pregame.countdownTick() == (tick % 20 == 0 ? 5 - tick/20 : -1));
            check(!pregame.running() && pregame.seconds()==0 && pregame.death(a)==null);
        }
        check(pregame.countdownTick()==0 && !pregame.countingDown());
        pregame.start(online);
        check(pregame.running() && !pregame.ready(h) && !pregame.ready(a));
        pregame.finish();
        rejected(() -> pregame.beginCountdown(online, false));
        pregame.rules(Rules.DEFAULT.withQuota("2"));
        rejected(() -> pregame.beginCountdown(online, true));

        var channels = lobby(DRAGON);
        check(channels.channel(h)==HUNTER && channels.channel(a)==RUNNER && channels.channel(b)==null);
        channels.toggle(b,WATCH); check(channels.channel(b)==WATCH);
        channels.toggle(b,WATCH); check(channels.channel(b)==null);
        channels.toggle(b,HUNTER); check(channels.channel(b)==HUNTER);
        channels.toggle(b,RUNNER); check(channels.channel(b)==RUNNER);
        check(!channels.canViewInventory(a,b));
        channels.beginCountdown(Set.of(a,b,h),true);
        check(!channels.canViewTeammates(a));
        channels.cancelCountdown();
        channels.start(Set.of(a,b,h));
        check(channels.canViewInventory(a,b) && channels.canViewInventory(b,a));
        check(!channels.canViewInventory(a,a) && !channels.canViewInventory(a,h));
        check(!channels.canViewInventory(h,a) && !channels.canViewInventory(UUID.randomUUID(),a));
        check(!channels.canViewInventory(a,UUID.randomUUID()));
        check(channels.channel(UUID.randomUUID())==WATCH);
        check(channels.death(a)==null && channels.channel(a)==WATCH && channels.channel(b)==RUNNER);
        check(!channels.canViewInventory(a,b) && !channels.canViewInventory(b,a));
        channels.finish(); check(channels.channel(a)==RUNNER);
        check(!channels.canViewTeammates(b) && !channels.canViewInventory(a,b));
        var squad = lobby(DRAGON);
        var observer = UUID.randomUUID();
        squad.join(b,HUNTER);
        squad.join(observer,WATCH);
        check(!squad.canViewInventory(h,b));
        squad.start(Set.of(h,a,b,observer));
        check(squad.canViewInventory(h,b) && squad.canViewInventory(b,h));
        check(!squad.canViewInventory(h,h) && !squad.canViewInventory(h,a) && !squad.canViewInventory(a,h));
        check(!squad.canViewInventory(observer,h) && !squad.canViewInventory(h,observer));
        check(!squad.canViewInventory(observer,UUID.randomUUID()));
        squad.finish();
        check(!squad.canViewTeammates(h));
        var crowd=new Match();
        var playersInChat=new ArrayList<UUID>();
        for(int i=0;i<100;i++){
            UUID id=UUID.randomUUID();playersInChat.add(id);
            crowd.join(id, i<60?HUNTER:i<95?RUNNER:WATCH);
        }
        crowd.start(Set.copyOf(playersInChat));
        for(int i=0;i<100;i++)for(int j=0;j<100;j++)
            check(crowd.receivesChat(playersInChat.get(i),playersInChat.get(j))==((i<60)==(j<60) && (i<95)==(j<95)));
        crowd.death(playersInChat.get(60));
        check(!crowd.receivesChat(playersInChat.get(60),playersInChat.get(61)) && crowd.receivesChat(playersInChat.get(60),playersInChat.get(98)));
        crowd.finish();
        crowd.rules(crowd.rules().withChannels(false,true));
        check(crowd.receivesChat(playersInChat.get(1),playersInChat.get(65)));
        var legacy=Rules.read(new Properties());
        check(legacy.teamChat() && legacy.teamVoice());
        for(boolean chat:new boolean[]{true,false})for(boolean voice:new boolean[]{true,false}){
            var saved=legacy.withChannels(chat,voice).withQuota("30%");
            var loaded=Rules.read(saved.properties());
            check(saved.equals(loaded) && loaded.teamChat()==chat && loaded.teamVoice()==voice);
        }
        var m = lobby(DRAGON);
        rejected(() -> m.start(Set.of(a)));
        m.join(h,HUNTER);
        m.start(both);
        rejected(() -> m.join(h, RUNNER));
        rejected(() -> m.goal(NETHER));
        rejected(() -> m.rules(Rules.DEFAULT));
        check(m.death(h) == null && m.team(h) == HUNTER);
        check(m.dragon(0) == null && m.dragon(1) == RUNNERS);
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
        var expired = lobby(END);
        expired.join(b,RUNNER);
        expired.rules(new Rules(0,1,0,1,0,64,15,Rules.Tracking.ALL,false));
        expired.start(three);
        check(expired.advance(both)==null && expired.eliminated(b));
        check(expired.advance(three)==null && expired.eliminated(b));
        expired.finish();
        expired.start(three);
        check(!expired.eliminated(b) && expired.advance(Set.of(a,b))==RUNNERS);
        expired.finish();
        expired.rules(new Rules(0,1,1,2,0,64,15,Rules.Tracking.ALL,false));
        expired.start(three);
        check(expired.travel(b,false,false,true)==null);
        for(int i=0;i<20;i++) check(expired.advance(both)==null);
        check(expired.eliminated(b) && expired.travel(a,false,false,true)==RUNNERS);
        var join = new Match();
        for(var team:Match.Team.values()){
            join.toggle(a,team);check(join.selected(a) && join.team(a)==team);
            join.toggle(a,team);check(!join.selected(a) && join.count(team)==0);
        }
        var ratio=Rules.DEFAULT.withQuota("50%");
        check(ratio.threshold(3)==2 && ratio.threshold(4)==2 && ratio.threshold(1)==1);
        check(Rules.read(ratio.properties()).equals(ratio));
        check(!Rules.read(new Properties()).percent());
        rejected(()->ratio.withQuota("0%"));rejected(()->ratio.withQuota("101%"));
        rejected(()->ratio.withQuota("0"));rejected(()->ratio.withQuota("1001"));
        var c=UUID.randomUUID();var four=Set.of(h,a,b,c);
        var quota=lobby(END);quota.join(b,RUNNER);quota.join(c,RUNNER);
        quota.rules(ratio);quota.start(four);
        rejected(()->quota.toggle(a,WATCH));
        check(quota.death(c)==null && quota.threshold()==2);
        check(quota.travel(a,false,false,true)==null && quota.travel(a,false,false,true)==null);
        check(quota.death(a)==null && quota.travel(b,false,false,true)==RUNNERS);
        quota.finish();quota.goal(DRAGON);quota.start(four);
        check(quota.dragon(1)==null && quota.dragon(2)==RUNNERS);
        quota.finish();quota.rules(ratio.withQuota("3"));quota.start(four);
        check(quota.death(a)==HUNTERS);
        var watch=UUID.randomUUID();
        var elimination=lobby(END);
        elimination.join(watch,WATCH);elimination.join(b,RUNNER);
        elimination.rules(new Rules(0,2,60,1,0,32,15,Rules.Tracking.HUNTERS,true));
        elimination.start(Set.of(h,a,b,watch));
        check(!elimination.eliminated(watch) && elimination.team(watch)==WATCH);
        check(elimination.death(a)==null && !elimination.eliminated(a) && elimination.lives(a)==1);
        check(elimination.death(a)==null && elimination.eliminated(a) && elimination.lives(a)==0);
        check(elimination.team(a)==WATCH && elimination.death(a)==null);
        elimination.finish();
        check(!elimination.eliminated(a) && elimination.team(a)==RUNNER && elimination.lives(a)==2);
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
