package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Missions: finish the goal, claim the reward, and the mission comes back 24 hours after the claim
 * (separately for every player). Types: BREAK, KILL, PLAYER_KILL, FISH, PLAYTIME, EARN, CRATE (see missions.yml).
 */
public final class Missions implements Listener {
    public record Mission(String id, String name, Material icon, String type, String target, double amount,
                          ConfigurationSection rewards) {}

    private final SkillSMP pl;
    private final Map<String, Mission> missions = new LinkedHashMap<>();
    private final Set<String> types = new HashSet<>();
    private final Map<String, Set<Long>> placed = new HashMap<>();

    public Missions(SkillSMP pl) {
        this.pl = pl;
        load();
        Bukkit.getScheduler().runTaskTimer(pl, this::minute, 20L * 60, 20L * 60);
    }

    public void load() {
        missions.clear();
        types.clear();
        ConfigurationSection root = pl.missionsCfg.getConfigurationSection("missions");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            Mission m = new Mission(id, s.getString("name", id), Util.mat(s.getString("icon"), Material.PAPER),
                    s.getString("type", "BREAK").toUpperCase(Locale.ROOT), s.getString("target", "ANY").toUpperCase(Locale.ROOT),
                    Math.max(1, s.getDouble("amount", 1)), s.getConfigurationSection("rewards"));
            missions.put(id, m);
            types.add(m.type());
        }
    }

    public Map<String, Mission> all() { return missions; }

    private boolean enabled() { return pl.getConfig().getBoolean("missions.enabled", true); }

    private long cooldownMs() { return Math.max(1, pl.getConfig().getLong("missions.cooldown-hours", 24)) * 3600_000L; }

    /** A claimed mission starts again when the waiting time is over. */
    private void refresh(UUID id, Mission m) {
        long c = pl.data.missionClaimed(id, m.id());
        if (c > 0 && System.currentTimeMillis() >= c + cooldownMs()) pl.data.setMission(id, m.id(), 0, 0);
    }

    public double progress(UUID id, Mission m) {
        refresh(id, m);
        return pl.data.missionProgress(id, m.id());
    }

    public long waitLeft(UUID id, Mission m) {
        refresh(id, m);
        long c = pl.data.missionClaimed(id, m.id());
        return c <= 0 ? 0 : Math.max(0, c + cooldownMs() - System.currentTimeMillis());
    }

    public boolean complete(UUID id, Mission m) { return waitLeft(id, m) == 0 && progress(id, m) >= m.amount(); }

    public List<String> rewardLines(Mission m) {
        List<String> out = new ArrayList<>();
        ConfigurationSection r = m.rewards();
        if (r == null) return out;
        if (r.getDouble("money", 0) > 0) out.add("&7+ &6" + pl.cur(r.getDouble("money")));
        if (r.getLong("shards", 0) > 0) out.add("&7+ " + pl.shards.text(r.getLong("shards")));
        ConfigurationSection keys = r.getConfigurationSection("keys");
        if (keys != null) for (String c : keys.getKeys(false)) out.add("&7+ &e" + keys.getInt(c, 1) + "x " + c + " key");
        for (String spec : r.getStringList("items")) {
            ItemStack it = Util.parseItem(spec);
            if (it != null) out.add("&7+ &f" + it.getAmount() + "x " + Util.pretty(it.getType().name()));
        }
        return out;
    }

    /* ---------------- progress ---------------- */
    private boolean matches(Mission m, String t) {
        return m.target().equals(t) || (m.target().equals("ANY") && !t.startsWith("@"));
    }

    public void record(Player p, String type, String target, double amount) {
        if (!enabled() || amount <= 0 || !types.contains(type) || p.getGameMode() == GameMode.CREATIVE) return;
        UUID id = p.getUniqueId();
        for (Mission m : missions.values()) {
            if (!m.type().equals(type) || !matches(m, target)) continue;
            refresh(id, m);
            if (pl.data.missionClaimed(id, m.id()) > 0) continue;            // waiting for the next day
            double cur = pl.data.missionProgress(id, m.id());
            if (cur >= m.amount()) continue;
            double now = Math.min(m.amount(), cur + amount);
            pl.data.setMission(id, m.id(), now, 0);
            if (now >= m.amount()) {
                pl.msg(p, "mission-complete", "%mission%", m.name());
                p.playSound(p.getLocation(), "entity.player.levelup", 1f, 1.2f);
            }
        }
    }

    public void claim(Player p, String mid) {
        Mission m = missions.get(mid);
        if (m == null) return;
        UUID id = p.getUniqueId();
        long wait = waitLeft(id, m);
        if (wait > 0) {
            pl.msg(p, "mission-wait", "%time%", Util.duration(wait));
            return;
        }
        if (progress(id, m) < m.amount()) {
            pl.msg(p, "mission-incomplete");
            return;
        }
        ConfigurationSection r = m.rewards();
        if (r != null) {
            double money = r.getDouble("money", 0);
            if (money > 0) pl.data.add(id, money);
            long sh = r.getLong("shards", 0);
            if (sh > 0) pl.shards.give(p, sh, "mission");
            ConfigurationSection keys = r.getConfigurationSection("keys");
            if (keys != null) for (String c : keys.getKeys(false)) pl.data.addKeys(id, c, keys.getInt(c, 1));
            for (String spec : r.getStringList("items")) {
                ItemStack it = Util.parseItem(spec);
                if (it != null) pl.eco.give(p, it);
            }
        }
        pl.data.setMission(id, m.id(), 0, System.currentTimeMillis());
        pl.msg(p, "mission-claimed", "%mission%", m.name());
        p.playSound(p.getLocation(), "entity.experience_orb.pickup", 1f, 1f);
    }

    /* ---------------- events ---------------- */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!enabled() || !types.contains("BREAK")) return;
        Block b = e.getBlock();
        Set<Long> set = placed.get(b.getWorld().getName());
        if (set != null && set.remove(b.getBlockKey())) return;               // placed by a player: doesn't count
        String n = b.getType().name();
        Player p = e.getPlayer();
        record(p, "BREAK", n, 1);
        if (n.endsWith("_ORE") || n.equals("ANCIENT_DEBRIS")) record(p, "BREAK", "@ORE", 1);
        else if (n.endsWith("_LOG") || n.endsWith("_STEM")) record(p, "BREAK", "@LOG", 1);
        else if (b.getBlockData() instanceof Ageable a && a.getAge() >= a.getMaximumAge()) record(p, "BREAK", "@CROP", 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!enabled() || !types.contains("BREAK")) return;
        Block b = e.getBlockPlaced();
        if (b.getBlockData() instanceof Ageable) return;                       // crops are replanted all the time
        String n = b.getType().name();
        boolean ore = n.endsWith("_ORE") || n.equals("ANCIENT_DEBRIS");
        boolean log = n.endsWith("_LOG") || n.endsWith("_STEM");
        boolean tracked = false;
        for (Mission m : missions.values()) {
            if (!m.type().equals("BREAK")) continue;
            String t = m.target();
            if (t.equals(n) || t.equals("ANY") || (t.equals("@ORE") && ore) || (t.equals("@LOG") && log)) {
                tracked = true;
                break;
            }
        }
        if (!tracked) return;
        Set<Long> set = placed.computeIfAbsent(b.getWorld().getName(), k -> new HashSet<>());
        if (set.size() > 100_000) set.clear();
        set.add(b.getBlockKey());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(EntityDeathEvent e) {
        LivingEntity v = e.getEntity();
        Player p = v.getKiller();
        if (p == null || !enabled()) return;
        if (v instanceof Player) {
            record(p, "PLAYER_KILL", "ANY", 1);
            return;
        }
        if (pl.jobs.isSpawnerMob(v)) return;                                    // spawner mobs don't count
        record(p, "KILL", v.getType().name(), 1);
        if (v instanceof Monster) record(p, "KILL", "@HOSTILE", 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() == PlayerFishEvent.State.CAUGHT_FISH) record(e.getPlayer(), "FISH", "ANY", 1);
    }

    private void minute() {
        if (!enabled() || !types.contains("PLAYTIME") || Bukkit.getOnlinePlayers().isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!pl.shards.inAfk(p)) record(p, "PLAYTIME", "ANY", 1);          // AFK time doesn't count
        }
    }
}
