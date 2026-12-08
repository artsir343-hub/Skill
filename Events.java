package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Server events: double job pay, double shards, airdrop chest, boss. Random every N minutes or started by an admin. */
public final class Events {
    public static final List<String> IDS = List.of("double_jobs", "double_shards", "airdrop", "boss");

    private final SkillSMP pl;
    private final Random rnd = new Random();
    private double jobsMult = 1.0;
    private double shardsMult = 1.0;
    private String active = "";
    private long endsAt = 0L;
    private long nextAt = Long.MAX_VALUE;
    private BukkitTask endTask;

    public Events(SkillSMP pl) {
        this.pl = pl;
        scheduleNext();
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L * 60, 20L * 60);
    }

    public double jobsMult() { return jobsMult; }

    public double shardsMult() { return shardsMult; }

    public String active() { return active; }

    public long left() { return active.isEmpty() ? 0 : Math.max(0, endsAt - System.currentTimeMillis()); }

    public void scheduleNext() {
        int m = pl.getConfig().getInt("events.interval-minutes", 60);
        nextAt = m <= 0 ? Long.MAX_VALUE : System.currentTimeMillis() + m * 60_000L;
    }

    private void tick() {
        if (!pl.getConfig().getBoolean("events.enabled", true)) return;
        long now = System.currentTimeMillis();
        if (!active.isEmpty() && now >= endsAt) stop();
        if (nextAt != Long.MAX_VALUE && now >= nextAt) {
            scheduleNext();
            if (active.isEmpty() && !Bukkit.getOnlinePlayers().isEmpty()) {
                List<String> pool = new ArrayList<>();
                for (String s : pl.getConfig().getStringList("events.random")) if (IDS.contains(s)) pool.add(s);
                if (!pool.isEmpty()) start(pool.get(rnd.nextInt(pool.size())));
            }
        }
    }

    private String text(String id, int minutes) {
        String def = switch (id) {
            case "double_jobs" -> "DOUBLE JOB PAY for %minutes% minutes!";
            case "double_shards" -> "DOUBLE SHARDS for %minutes% minutes!";
            case "airdrop" -> "AIRDROP! A loot chest landed - find it first!";
            default -> "BOSS EVENT! A powerful Wither appeared near spawn!";
        };
        return pl.getConfig().getString("events.messages." + id, def).replace("%minutes%", String.valueOf(minutes));
    }

    private void say(String id, int minutes) {
        pl.extras.announce("title", pl.getConfig().getString("events.style", "purple"), "EVENT|" + text(id, minutes));
        pl.extras.announce("chat", pl.getConfig().getString("events.style", "purple"), text(id, minutes));
    }

    public boolean start(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (!IDS.contains(id)) return false;
        int minutes = Math.max(1, pl.getConfig().getInt("events.duration-minutes", 10));
        switch (id) {
            case "double_jobs", "double_shards" -> {
                stop();
                if (id.equals("double_jobs")) jobsMult = 2.0; else shardsMult = 2.0;
                active = id;
                endsAt = System.currentTimeMillis() + minutes * 60_000L;
                endTask = Bukkit.getScheduler().runTaskLater(pl, this::stop, minutes * 1200L);
                say(id, minutes);
            }
            case "airdrop" -> airdrop(minutes);
            default -> boss();
        }
        return true;
    }

    public void stop() {
        if (endTask != null) {
            endTask.cancel();
            endTask = null;
        }
        boolean was = !active.isEmpty();
        jobsMult = 1.0;
        shardsMult = 1.0;
        active = "";
        endsAt = 0L;
        if (was) pl.extras.announce("chat", "blue", "The event is over. Thanks for playing!");
    }

    private Location base() {
        Location s = pl.data.spawn();
        if (s != null) return s;
        World w = Bukkit.getWorld(pl.getConfig().getString("rtp.world", "world"));
        return (w == null ? Bukkit.getWorlds().get(0) : w).getSpawnLocation();
    }

    private void airdrop(int minutes) {
        Location b = base();
        World w = b.getWorld();
        int r = Math.max(30, pl.getConfig().getInt("events.airdrop.radius", 300));
        int x = b.getBlockX() + rnd.nextInt(-r, r + 1);
        int z = b.getBlockZ() + rnd.nextInt(-r, r + 1);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(ch -> Bukkit.getScheduler().runTask(pl, () -> {
            Block top = w.getHighestBlockAt(x, z);
            Block chest = top.getRelative(0, 1, 0);
            chest.setType(Material.CHEST);
            if (chest.getState() instanceof Chest c) {
                for (String spec : pl.getConfig().getStringList("events.airdrop.loot")) {
                    ItemStack it = Util.parseItem(spec);
                    if (it != null) c.getBlockInventory().addItem(it);
                }
            }
            say("airdrop", minutes);
            pl.extras.announce("chat", pl.getConfig().getString("events.style", "purple"),
                    "Airdrop at X " + chest.getX() + "  Y " + chest.getY() + "  Z " + chest.getZ());
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (chest.getType() == Material.CHEST && chest.getState() instanceof Chest c2) {
                    c2.getBlockInventory().clear();
                    chest.setType(Material.AIR);
                }
            }, minutes * 1200L);
        }));
    }

    private void boss() {
        Location b = base();
        World w = b.getWorld();
        int x = b.getBlockX() + rnd.nextInt(-25, 26);
        int z = b.getBlockZ() + rnd.nextInt(-25, 26);
        w.getChunkAtAsync(x >> 4, z >> 4).thenAccept(ch -> Bukkit.getScheduler().runTask(pl, () -> {
            int y = w.getHighestBlockYAt(x, z) + 8;
            w.spawnEntity(new Location(w, x + 0.5, y, z + 0.5), EntityType.WITHER);
            say("boss", 0);
        }));
    }
}
