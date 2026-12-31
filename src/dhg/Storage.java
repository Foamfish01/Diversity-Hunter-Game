package dhg;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;

final class Storage {
    private final Path world, config, recovery;
    private static final String TOKEN = System.getenv("DHG_ARENA_TOKEN");
    private static final String KEEP_TOKEN = System.getenv("DHG_KEEP_WORLD_TOKEN");
    private static final String RESET_TOKEN = System.getenv("DHG_RESET_WORLD_TOKEN");
    private final boolean dedicated;
    Kit hunters = Kit.HUNTER, runners = Kit.RUNNER;
    boolean rotate;
    final Map<UUID,GameType> modes = new HashMap<>();

    Storage(MinecraftServer server, Match match) {
        world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        dedicated = server.isDedicatedServer();
        config = (dedicated ? Path.of("config") : world).resolve("diversityhunter.properties");
        recovery = world.resolve("dhg-modes.properties");
        try {
            var p = read(config);
            var h = kit(p, "hunters", hunters);
            var r = kit(p, "runners", runners);
            match.rules(Rules.read(p));
            match.goal(Match.Goal.valueOf(p.getProperty("goal", "DRAGON")));
            hunters = h;
            runners = r;
            rotate = Boolean.parseBoolean(p.getProperty("rotate", "false"));
        } catch (Exception e) { System.err.println(Brand.LOG + "Invalid settings, using defaults: " + e); }
        try {
            read(recovery).forEach((id, mode) -> modes.put(UUID.fromString(id.toString()), GameType.valueOf(mode.toString())));
        } catch (Exception e) { System.err.println(Brand.LOG + "Cannot read recovery file: " + e); }
    }

    private static Kit kit(Properties p, String key, Kit def) {
        return new Kit(p.getProperty(key+".items", def.items()), p.getProperty(key+".effects", def.effects())).check();
    }
    private static Properties read(Path file) throws IOException {
        var p = new Properties();
        if (Files.isRegularFile(file)) try (var in = Files.newBufferedReader(file)) { p.load(in); }
        return p;
    }
    private static void write(Path file, Properties p) {
        try {
            Files.createDirectories(file.getParent());
            var temp = Files.createTempFile(file.getParent(), ".dhg", ".tmp");
            try (var out = Files.newBufferedWriter(temp)) { p.store(out, Brand.NAME); }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println(Brand.LOG + "Cannot write " + file + " " + e);
            throw new IllegalStateException("保存失败，请检查服务器目录权限");
        }
    }
    void configure(Match match, Match.Goal goal, Kit h, Kit r, boolean restart, Rules rules) {
        if (match.running()) throw new IllegalStateException("比赛中不能修改设置");
        var p = rules.properties();
        p.setProperty("goal", goal.name());
        p.setProperty("hunters.items", h.check().items());
        p.setProperty("hunters.effects", h.effects());
        p.setProperty("runners.items", r.check().items());
        p.setProperty("runners.effects", r.effects());
        p.setProperty("rotate", Boolean.toString(restart));
        write(config, p);
        match.goal(goal);
        match.rules(rules);
        hunters = h;
        runners = r;
        rotate = restart;
    }
    void saveModes() {
        var p = new Properties();
        modes.forEach((id, mode) -> p.setProperty(id.toString(), mode.name()));
        write(recovery, p);
    }
    boolean keepWorld() {
        return dedicated && TOKEN == null && RESET_TOKEN == null && KEEP_TOKEN != null && KEEP_TOKEN.matches("[a-f0-9]{32}");
    }
    boolean resetWorld() {
        return dedicated && TOKEN == null && KEEP_TOKEN == null && RESET_TOKEN != null
            && RESET_TOKEN.matches("[a-f0-9]{32}") && Path.of("").toAbsolutePath().normalize().equals(world.getParent())
            && !Files.isSymbolicLink(world) && !world.getFileName().toString().equalsIgnoreCase("backups");
    }
    boolean automatic() { return resetWorld() || keepWorld() || (rotate && managed()); }
    String unavailable() {
        if (!dedicated) return "单人和局域网世界不支持自动换图";
        if (TOKEN!=null || KEEP_TOKEN!=null || RESET_TOKEN!=null) return "世界路径或启动标记不匹配";
        return "未使用换图启动器";
    }
    boolean managed() {
        if (KEEP_TOKEN != null || RESET_TOKEN != null) return false;
        if (!dedicated || TOKEN == null || !TOKEN.matches("[a-f0-9]{32}")) return false;
        if (!world.equals(Path.of("dhg-arena-" + TOKEN).toAbsolutePath().normalize())) return false;
        try { return Files.readString(world.resolve(".dhg-owner")).trim().equals(TOKEN); }
        catch (IOException e) { return false; }
    }
    boolean requestRestart(long seed) {
        boolean keep = keepWorld();
        boolean reset = resetWorld();
        if (!keep && !reset && !(rotate && managed())) return false;
        try {
            if (reset) Files.writeString(Path.of(".dhg-reset-" + RESET_TOKEN),
                RESET_TOKEN + "\n" + seed + "\n" + world.getFileName(), StandardOpenOption.CREATE_NEW);
            else if (keep) Files.writeString(Path.of(".dhg-restart-" + KEEP_TOKEN), KEEP_TOKEN, StandardOpenOption.CREATE_NEW);
            else Files.writeString(world.resolve(".dhg-complete"), TOKEN, StandardOpenOption.CREATE_NEW);
            return true;
        } catch (IOException e) { System.err.println(Brand.LOG + "Restart cancelled " + e); return false; }
    }
}
