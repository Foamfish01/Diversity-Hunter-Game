package dhg;

import java.util.*;

/** Server-thread state. No Minecraft classes are needed to exercise the rules. */
public final class Match {
    public enum Team {
        HUNTER("猎人"), RUNNER("逃生者"), WATCH("观战");
        public final String title;
        Team(String title) { this.title = title; }
    }
    public enum Goal {
        PORTAL("穿过任意传送门"), NETHER("进入下界"), END("进入末地"), DRAGON("击杀末影龙");
        public final String title;
        Goal(String title) { this.title = title; }
    }
    public enum Result { HUNTERS, RUNNERS, CANCELLED }
    private Rules rules = Rules.DEFAULT;
    private final Map<UUID,Integer> deaths = new HashMap<>();
    private final Set<UUID> reached = new HashSet<>();
    public Rules rules() { return rules; }
    public void rules(Rules r) { lobby(); rules = Objects.requireNonNull(r); }
    public int reached() { return reached.size(); }
    public int lives(UUID id) {
        int total = team(id) == Team.HUNTER ? rules.hunterLives() : rules.runnerLives();
        return total == 0 ? -1 : total - deaths.getOrDefault(id, 0);
    }
    private final Map<UUID, Team> teams = new HashMap<>();
    private final Map<UUID, Integer> absent = new HashMap<>();
    private final Set<UUID> out = new HashSet<>();
    private boolean running;
    private Goal goal = Goal.DRAGON;
    private int initialRunners;
    private long ticks;

    public boolean running() { return running; }
    public long seconds() { return ticks / 20; }
    public Goal goal() { return goal; }
    public void goal(Goal value) { lobby(); goal = Objects.requireNonNull(value); }
    public Team team(UUID id) { return out.contains(id) ? Team.WATCH : teams.getOrDefault(id, Team.WATCH); }
    public boolean selected(UUID id) { return teams.containsKey(id); }
    public int count(Team team) { return (int)teams.keySet().stream().filter(id -> team(id) == team).count(); }
    public float progress() { return (float)count(Team.RUNNER) / Math.max(1, initialRunners); }
    public void join(UUID player, Team team) { lobby(); teams.put(player, team); }
    private void lobby() { if (running) throw new IllegalStateException("比赛已开始，阵营和规则已锁定"); }

    public void start(Set<UUID> online) {
        lobby();
        teams.keySet().retainAll(online);
        if (count(Team.RUNNER) == 0 || count(Team.HUNTER) == 0)
            throw new IllegalStateException("两队至少各需一名在线玩家");
        if (goal != Goal.DRAGON && rules.required() > count(Team.RUNNER))
            throw new IllegalStateException("所需人数超过在线逃生者数");
        initialRunners = count(Team.RUNNER);
        ticks = 0;
        running = true;
    }

    public Result advance(Set<UUID> online) {
        if (!running) return null;
        ticks++;
        for (var id : teams.keySet()) {
            if (online.contains(id)) absent.remove(id);
            else if (team(id) != Team.WATCH && absent.merge(id, 1, Integer::sum) >= rules.grace() * 20) out.add(id);
        }
        return check();
    }
    private Result check() {
        if (rules.minutes() > 0 && seconds() >= rules.minutes() * 60L) return Result.HUNTERS;
        if (count(Team.RUNNER) == 0) return Result.HUNTERS;
        if (goal != Goal.DRAGON && count(Team.RUNNER) + reached.stream().filter(out::contains).count() < rules.required())
            return Result.HUNTERS;
        if (count(Team.HUNTER) == 0) return Result.RUNNERS;
        return null;
    }
    public Result death(UUID id) {
        if (!running || team(id) == Team.WATCH) return null;
        deaths.merge(id, 1, Integer::sum);
        if (lives(id) == 0) out.add(id);
        return check();
    }
    public Result travel(UUID id, boolean viaPortal, boolean nether, boolean end) {
        if (!running || team(id) != Team.RUNNER) return null;
        boolean won = switch (goal) {
            case PORTAL -> viaPortal;
            case NETHER -> nether;
            case END -> end;
            case DRAGON -> false;
        };
        if (won) reached.add(id);
        return reached.size() >= rules.required() ? Result.RUNNERS : null;
    }
    public Result dragon(boolean runnerPresent) {
        return running && goal == Goal.DRAGON && runnerPresent ? Result.RUNNERS : null;
    }
    public void finish() {
        running = false;
        ticks = 0;
        absent.clear();
        out.clear();
        deaths.clear();
        reached.clear();
    }
}
