package dhg;

import java.util.Properties;

public record Rules(int hunterLives, int runnerLives, int grace, int required, int minutes,
                    int radius, int restartSeconds, Tracking tracking, boolean gearOnRespawn) {
    public enum Tracking {
        ALL("双方追踪"), HUNTERS("仅猎人追踪"), OFF("关闭追踪");
        final String title;
        Tracking(String title) { this.title = title; }
    }
    public static final Rules DEFAULT = new Rules(0, 1, 90, 1, 0, 64, 15, Tracking.ALL, false);
    public Rules {
        range(hunterLives, 0, 100, "猎人生命");
        range(runnerLives, 0, 100, "逃生者生命");
        range(grace, 0, 3600, "掉线宽限");
        range(required, 1, 1000, "达标人数");
        range(minutes, 0, 1440, "比赛时长");
        range(radius, 1, 4096, "附近范围");
        range(restartSeconds, 5, 300, "重启倒计时");
        java.util.Objects.requireNonNull(tracking);
    }
    private static void range(int value, int min, int max, String name) {
        if (value < min || value > max) throw new IllegalArgumentException(name + "范围 " + min + " 至 " + max);
    }
    boolean canTrack(Match.Team t) {
        return t != Match.Team.WATCH && (tracking == Tracking.ALL || tracking == Tracking.HUNTERS && t == Match.Team.HUNTER);
    }
    Properties properties() {
        var p = new Properties();
        p.setProperty("hunterLives", "" + hunterLives);
        p.setProperty("runnerLives", "" + runnerLives);
        p.setProperty("grace", "" + grace);
        p.setProperty("required", "" + required);
        p.setProperty("minutes", "" + minutes);
        p.setProperty("radius", "" + radius);
        p.setProperty("restartSeconds", "" + restartSeconds);
        p.setProperty("tracking", tracking.name());
        p.setProperty("gearOnRespawn", "" + gearOnRespawn);
        return p;
    }
    static Rules read(Properties p) {
        var a = DEFAULT.properties();
        a.putAll(p);
        return new Rules(Integer.parseInt(a.getProperty("hunterLives")), Integer.parseInt(a.getProperty("runnerLives")),
            Integer.parseInt(a.getProperty("grace")), Integer.parseInt(a.getProperty("required")),
            Integer.parseInt(a.getProperty("minutes")), Integer.parseInt(a.getProperty("radius")),
            Integer.parseInt(a.getProperty("restartSeconds")), Tracking.valueOf(a.getProperty("tracking")), Boolean.parseBoolean(a.getProperty("gearOnRespawn")));
    }
}
