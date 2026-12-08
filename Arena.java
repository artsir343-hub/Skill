package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * PvP arena: free-for-all with a fixed kit. Your own inventory is saved to disk when you join and given back
 * when you leave (also after a crash), so nobody can lose items.
 */
public final class Arena implements Listener {
    private final SkillSMP pl;
    private final Set<UUID> inside = new HashSet<>();
    private final File dir;
    private final Random rnd = new Random();

    public Arena(SkillSMP pl) {
        this.pl = pl;
        this.dir = new File(pl.getDataFolder(), "arena");
        dir.mkdirs();
    }

    public boolean isIn(Player p) { return inside.contains(p.getUniqueId()); }

    public int count() { return inside.size(); }

    private File file(UUID id) { return new File(dir, id + ".yml"); }

    public boolean hasSavedState(UUID id) { return file(id).exists(); }

    public Location randomSpawn() {
        List<Location> l = pl.data.arenaSpawns();
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    private ConfigurationSection kit() {
        return pl.kits.getConfigurationSection("kits." + pl.getConfig().getString("arena.kit", "warrior"));
    }

    /* ---------------- join / leave ---------------- */
    public void join(Player p) {
        if (!pl.getConfig().getBoolean("arena.enabled", true)) {
            pl.msg(p, "arena-disabled");
            return;
        }
        if (isIn(p)) {
            pl.msg(p, "arena-already");
            return;
        }
        if (pl.pvp.inCombat(p)) {
            pl.msg(p, "pvp-in-combat");
            return;
        }
        Location spawn = randomSpawn();
        if (spawn == null) {
            pl.msg(p, "arena-no-spawn");
            return;
        }
        if (kit() == null) {
            pl.msg(p, "arena-no-kit");
            return;
        }
        if (!saveState(p)) {
            pl.msg(p, "arena-error");
            return;
        }
        inside.add(p.getUniqueId());
        p.getInventory().clear();
        p.setGameMode(GameMode.SURVIVAL);
        giveKit(p);
        p.teleportAsync(spawn);
        pl.msg(p, "arena-joined");
    }

    /** Gives the arena kit and refills health/food. */
    public void giveKit(Player p) {
        ConfigurationSection k = kit();
        if (k != null) pl.rewards.giveKit(p, k);
        vitals(p, 20.0, 20);
        for (PotionEffect ef : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(ef.getType());
    }

    private void vitals(Player p, double health, int food) {
        try {
            p.setHealth(Math.max(1.0, Math.min(20.0, health)));
        } catch (IllegalArgumentException ignored) {
            // max health below 20
        }
        p.setFoodLevel(food);
        p.setSaturation(20f);
        p.setFireTicks(0);
    }

    private boolean saveState(Player p) {
        YamlConfiguration y = new YamlConfiguration();
        y.set("contents", Arrays.asList(p.getInventory().getContents()));
        y.set("level", p.getLevel());
        y.set("exp", (double) p.getExp());
        y.set("health", p.getHealth());
        y.set("food", p.getFoodLevel());
        y.set("gamemode", p.getGameMode().name());
        Location l = p.getLocation();
        y.set("loc.world", l.getWorld().getName());
        y.set("loc.x", l.getX());
        y.set("loc.y", l.getY());
        y.set("loc.z", l.getZ());
        y.set("loc.yaw", l.getYaw());
        y.set("loc.pitch", l.getPitch());
        try {
            y.save(file(p.getUniqueId()));
            return true;
        } catch (IOException e) {
            pl.getLogger().warning("Could not save arena state: " + e.getMessage());
            return false;
        }
    }

    /** Gives the player's own items back and sends them where they came from. */
    public void leave(Player p, boolean quitting) {
        UUID id = p.getUniqueId();
        boolean was = inside.remove(id);
        File f = file(id);
        if (!f.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ItemStack[] items = new ItemStack[p.getInventory().getContents().length];
        List<?> list = y.getList("contents");
        if (list != null) {
            for (int i = 0; i < items.length && i < list.size(); i++) {
                if (list.get(i) instanceof ItemStack it) items[i] = it;
            }
        }
        p.getInventory().clear();
        p.getInventory().setContents(items);
        p.setLevel(y.getInt("level", 0));
        p.setExp((float) y.getDouble("exp", 0));
        for (PotionEffect ef : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(ef.getType());
        vitals(p, y.getDouble("health", 20), y.getInt("food", 20));
        try {
            p.setGameMode(GameMode.valueOf(y.getString("gamemode", "SURVIVAL")));
        } catch (IllegalArgumentException ignored) {
            p.setGameMode(GameMode.SURVIVAL);
        }
        World w = Bukkit.getWorld(y.getString("loc.world", ""));
        Location back = w == null ? null : new Location(w, y.getDouble("loc.x"), y.getDouble("loc.y"), y.getDouble("loc.z"),
                (float) y.getDouble("loc.yaw"), (float) y.getDouble("loc.pitch"));
        if (!f.delete()) pl.getLogger().warning("Could not delete " + f.getName());
        if (back == null) back = Bukkit.getWorlds().get(0).getSpawnLocation();
        if (quitting) p.teleport(back); else p.teleportAsync(back);
        if (!quitting) pl.msg(p, was ? "arena-left" : "arena-restored");
    }

    public void onQuit(Player p) {
        if (inside.contains(p.getUniqueId())) leave(p, true);
    }

    public void evacuate() {
        for (UUID id : new ArrayList<>(inside)) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) leave(p, true);
        }
        inside.clear();
    }

    /* ---------------- death / respawn ---------------- */
    /** Called from the death listener for a player who dies inside the arena. */
    public void onDeath(PlayerDeathEvent e, Player victim, Player killer) {
        e.getDrops().clear();
        e.setDroppedExp(0);
        e.setKeepInventory(false);
        pl.data.inc(victim.getUniqueId(), "arena-deaths");
        if (killer != null && !killer.equals(victim) && isIn(killer)) {
            pl.data.inc(killer.getUniqueId(), "arena-kills");
            double money = pl.getConfig().getDouble("arena.kill-reward", 250);
            if (money > 0) pl.data.add(killer.getUniqueId(), money);
            pl.shards.give(killer, pl.getConfig().getLong("arena.shard-reward", 2), "arena kill");
            pl.msg(killer, "arena-kill", "%player%", victim.getName(), "%money%", pl.cur(money));
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (victim.isOnline() && victim.isDead()) victim.spigot().respawn();    // instant respawn, no death screen
        }, 2L);
    }

    public void onRespawn(Player p, org.bukkit.event.player.PlayerRespawnEvent e) {
        Location s = randomSpawn();
        if (s == null) {
            Bukkit.getScheduler().runTaskLater(pl, () -> leave(p, false), 2L);
            return;
        }
        e.setRespawnLocation(s);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline() && isIn(p)) {
                p.getInventory().clear();
                giveKit(p);
            }
        }, 2L);
    }

    /* ---------------- rules inside the arena ---------------- */
    @EventHandler(ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!isIn(p) || pl.isAdmin(p)) return;
        String cmd = e.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (pl.getConfig().getStringList("arena.allowed-commands").contains(cmd)) return;
        e.setCancelled(true);
        pl.msg(p, "arena-command-blocked");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isIn(e.getPlayer()) && !pl.isAdmin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isIn(e.getPlayer()) && !pl.isAdmin(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent e) {
        if (isIn(e.getPlayer())) e.setCancelled(true);
    }
}
