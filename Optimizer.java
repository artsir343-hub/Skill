package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.WaterMob;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Server optimizer: keeps the number of animals/monsters per chunk under a limit (only near players, only
 * unnamed, untamed, unleashed mobs). Nothing runs while the server is empty. Also the /lag report.
 */
public final class Optimizer {
    private final SkillSMP pl;
    private BukkitTask task;

    public Optimizer(SkillSMP pl) {
        this.pl = pl;
        start();
    }

    public void start() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (!pl.getConfig().getBoolean("optimizer.mob-limit.enabled", true)) return;
        long ticks = Math.max(10, pl.getConfig().getInt("optimizer.mob-limit.interval", 30)) * 20L;
        task = Bukkit.getScheduler().runTaskTimer(pl, this::sweep, ticks, ticks);
    }

    private void sweep() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        int limit = Math.max(5, pl.getConfig().getInt("optimizer.mob-limit.per-chunk", 40));
        int radius = Math.max(1, Math.min(8, pl.getConfig().getInt("optimizer.mob-limit.check-radius", 4)));
        Set<String> done = new HashSet<>();
        int removed = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            World w = p.getWorld();
            int cx = p.getLocation().getBlockX() >> 4;
            int cz = p.getLocation().getBlockZ() >> 4;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    int x = cx + dx;
                    int z = cz + dz;
                    if (!w.isChunkLoaded(x, z)) continue;
                    if (!done.add(w.getName() + ":" + x + ":" + z)) continue;
                    removed += trim(w.getChunkAt(x, z), limit);
                }
            }
        }
        if (removed > 0) pl.getLogger().info("Optimizer removed " + removed + " extra mobs.");
    }

    private int trim(Chunk c, int limit) {
        Map<String, List<LivingEntity>> byType = new HashMap<>();
        for (Entity e : c.getEntities()) {
            if (!(e instanceof LivingEntity le) || e instanceof Player) continue;
            if (!(e instanceof Animals || e instanceof Monster || e instanceof WaterMob)) continue;
            if (le.customName() != null || le.isLeashed()) continue;
            if (e instanceof Tameable t && t.isTamed()) continue;
            byType.computeIfAbsent(e.getType().name(), k -> new ArrayList<>()).add(le);
        }
        int n = 0;
        for (List<LivingEntity> list : byType.values()) {
            for (int i = limit; i < list.size(); i++) {
                list.get(i).remove();
                n++;
            }
        }
        return n;
    }

    /** /lag : TPS, tick time, memory, players, loaded chunks. */
    public void sendStats(CommandSender to) {
        double[] tps = Bukkit.getTPS();
        double mspt = Bukkit.getAverageTickTime();
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / 1048576L;
        long max = rt.maxMemory() / 1048576L;
        int chunks = 0;
        for (World w : Bukkit.getWorlds()) chunks += w.getLoadedChunks().length;
        to.sendMessage(Util.c("&8&m                              "));
        to.sendMessage(Util.c(pl.serverName() + " &7server health"));
        to.sendMessage(Util.c("&7TPS (1m/5m/15m): " + color(tps[0]) + String.format(Locale.US, "%.1f", Math.min(20, tps[0]))
                + "&7/" + String.format(Locale.US, "%.1f", Math.min(20, tps[1]))
                + "&7/" + String.format(Locale.US, "%.1f", Math.min(20, tps[2]))));
        to.sendMessage(Util.c("&7Tick time: &f" + String.format(Locale.US, "%.1f", mspt) + " ms &8(under 50 is good)"));
        to.sendMessage(Util.c("&7Memory: &f" + used + " / " + max + " MB"));
        to.sendMessage(Util.c("&7Players: &f" + Bukkit.getOnlinePlayers().size() + "  &7Loaded chunks: &f" + chunks));
        to.sendMessage(Util.c("&8&m                              "));
    }

    private String color(double tps) { return tps >= 19 ? "&a" : tps >= 17 ? "&e" : "&c"; }
}
