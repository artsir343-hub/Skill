package dev.skillsmp;

import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranks: member, rich, ultra rich ... owner. Shown in chat and in the tab list.
 * Rich ranks are automatic (by money), staff / VIP ranks are given by admins. All defined in config.yml -> ranks.
 */
public final class Ranks {
    private final SkillSMP pl;
    private final Map<UUID, String> cache = new ConcurrentHashMap<>();
    private final Map<UUID, String> prefixCache = new ConcurrentHashMap<>();

    public Ranks(SkillSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L * 60, 20L * 60);
    }

    private ConfigurationSection list() { return pl.getConfig().getConfigurationSection("ranks.list"); }

    public List<String> ids() {
        ConfigurationSection s = list();
        return s == null ? new ArrayList<>() : new ArrayList<>(s.getKeys(false));
    }

    public String name(String id) {
        ConfigurationSection s = list();
        return s == null ? id : s.getString(id + ".name", id);
    }

    public String prefix(String id) {
        ConfigurationSection s = list();
        return s == null ? "" : s.getString(id + ".prefix", "");
    }

    public boolean exists(String id) {
        ConfigurationSection s = list();
        return s != null && s.contains(id);
    }

    /** Rank id of a player: given rank, owner/admin tag, or the best automatic (money) rank. */
    public String of(Player p) {
        ConfigurationSection s = list();
        if (s == null) return "member";
        String manual = pl.data.rank(p.getUniqueId());
        if (!manual.isEmpty() && s.contains(manual)) return manual;
        if (p.getScoreboardTags().contains("owner") && s.contains("owner")) return "owner";
        if (p.getScoreboardTags().contains("admin") && s.contains("admin")) return "admin";
        String best = s.contains("member") ? "member" : "";
        double money = pl.data.bal(p.getUniqueId());
        for (String r : s.getKeys(false)) {
            ConfigurationSection rs = s.getConfigurationSection(r);
            if (rs == null || rs.getBoolean("manual", false)) continue;
            if (money >= rs.getDouble("money", 0)) best = r;      // the list is ordered: the last one that fits wins
        }
        return best.isEmpty() ? "member" : best;
    }

    public String prefixOf(Player p) { return prefix(of(p)); }

    /** Safe to read from the chat thread. */
    public String cachedPrefix(UUID id) { return prefixCache.getOrDefault(id, ""); }

    public void refresh(Player p) {
        String r = of(p);
        String old = cache.put(p.getUniqueId(), r);
        String pre = prefix(r);
        prefixCache.put(p.getUniqueId(), pre);
        if (pl.getConfig().getBoolean("ranks.tab", true)) p.playerListName(Util.c(pre + " &f" + p.getName()));
        if (old != null && !old.equals(r) && pl.getConfig().getBoolean("ranks.notify", true)) {
            p.showTitle(Title.title(Util.c("&6&lRANK"), Util.c(pre + " " + name(r)),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(500))));
            p.playSound(p.getLocation(), "entity.player.levelup", 1f, 1f);
        }
    }

    public void forget(UUID id) {
        cache.remove(id);
        prefixCache.remove(id);
    }

    private void tick() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }
}
