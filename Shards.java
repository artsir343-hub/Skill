package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Shards: a second currency earned in the AFK zone, by playing, by kills and daily. Spent in the shard shop. */
public final class Shards {
    private final SkillSMP pl;
    private final Map<UUID, Integer> minutes = new HashMap<>();

    public Shards(SkillSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L * 60, 20L * 60);
    }

    public boolean enabled() { return pl.getConfig().getBoolean("shards.enabled", true); }

    public String name() { return pl.getConfig().getString("shards.name", "Shards"); }

    /** Colored text like "&b◆ 120". */
    public String text(long n) {
        return pl.getConfig().getString("shards.symbol", "&b\u25c6") + " &f" + Util.money(n);
    }

    public boolean inAfk(Player p) {
        Location a = pl.data.afk();
        if (a == null || !a.getWorld().equals(p.getWorld())) return false;
        double r = pl.getConfig().getDouble("shards.afk.radius", 12);
        return a.distanceSquared(p.getLocation()) <= r * r;
    }

    /** Runs once a minute: AFK zone players and active players earn shards. */
    private void tick() {
        if (!enabled() || Bukkit.getOnlinePlayers().isEmpty()) return;
        int afk = pl.getConfig().getInt("shards.afk.amount", 2);
        int online = pl.getConfig().getInt("shards.online-amount", 1);
        int every = Math.max(1, pl.getConfig().getInt("shards.online-interval-minutes", 10));
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            if (inAfk(p)) {
                if (afk > 0) give(p, afk, "AFK zone");
                continue;
            }
            if (online <= 0) continue;
            int m = minutes.merge(id, 1, Integer::sum);
            if (m >= every) {
                minutes.put(id, 0);
                give(p, online, "playing");
            }
        }
    }

    public void forget(UUID id) { minutes.remove(id); }

    public void afkTeleport(Player p) {
        Location a = pl.data.afk();
        if (a == null) {
            pl.msg(p, "afk-missing");
            return;
        }
        pl.tp.teleport(p, a);
    }

    public void give(Player p, long amount, String reason) {
        if (amount <= 0 || !enabled()) return;
        amount = Math.round(amount * pl.events.shardsMult());
        pl.data.addShards(p.getUniqueId(), amount);
        p.sendActionBar(Util.c("&b+" + amount + " " + name() + " &7(" + reason + ")"));
    }

    /* ---------------- shard shop (shards.yml) ---------------- */
    public ConfigurationSection items() { return pl.shardsCfg.getConfigurationSection("items"); }

    public ItemStack spawner(String entity) {
        ItemStack it = new ItemStack(Material.SPAWNER);
        if (it.getItemMeta() instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof CreatureSpawner cs) {
            EntityType t = Registry.ENTITY_TYPE.get(NamespacedKey.minecraft(entity.toLowerCase(Locale.ROOT)));
            if (t != null) cs.setSpawnedType(t);
            bsm.setBlockState(cs);
            bsm.displayName(Util.c("&e" + Util.pretty(entity) + " Spawner"));
            it.setItemMeta(bsm);
        }
        return it;
    }

    /** Item shown in the shard shop for one entry. */
    public ItemStack icon(ConfigurationSection s) {
        String type = s.getString("type", "item").toLowerCase(Locale.ROOT);
        ItemStack it;
        switch (type) {
            case "stack" -> {
                ItemStack st = s.getItemStack("stack");
                it = st == null ? new ItemStack(Material.BARRIER) : st.clone();
            }
            case "spawner" -> it = spawner(s.getString("entity", "ZOMBIE"));
            case "gear" -> {
                ItemStack g = Util.parseItem(s.getString("item", "STONE"));
                it = g == null ? new ItemStack(Material.BARRIER) : g;
            }
            case "keys" -> it = new ItemStack(Util.mat(s.getString("icon"), Material.TRIPWIRE_HOOK));
            case "money" -> it = new ItemStack(Util.mat(s.getString("icon"), Material.GOLD_INGOT));
            case "command" -> it = new ItemStack(Util.mat(s.getString("icon"), Material.NETHER_STAR));
            default -> it = new ItemStack(Util.mat(s.getString("material"), Material.STONE),
                    Math.max(1, Math.min(64, s.getInt("amount", 1))));
        }
        String name = s.getString("name");
        if (name != null) {
            var meta = it.getItemMeta();
            if (meta != null) {
                meta.displayName(Util.c(name));
                it.setItemMeta(meta);
            }
        }
        return it;
    }

    public String label(ConfigurationSection s) {
        String n = s.getString("name");
        if (n != null) return n;
        return Util.pretty(s.getString("material", s.getString("type", "item")));
    }

    public void buy(Player p, String id) {
        ConfigurationSection s = pl.shardsCfg.getConfigurationSection("items." + id);
        if (s == null) return;
        long price = Math.max(0, s.getLong("price", 0));
        if (!pl.data.takeShards(p.getUniqueId(), price)) {
            pl.msg(p, "shards-not-enough", "%cost%", text(price));
            return;
        }
        String type = s.getString("type", "item").toLowerCase(Locale.ROOT);
        switch (type) {
            case "stack" -> {
                ItemStack st = s.getItemStack("stack");
                if (st != null) pl.eco.give(p, st.clone());
            }
            case "spawner" -> pl.eco.give(p, spawner(s.getString("entity", "ZOMBIE")));
            case "gear" -> {
                ItemStack g = Util.parseItem(s.getString("item", ""));
                if (g != null) pl.eco.give(p, g);
            }
            case "keys" -> pl.data.addKeys(p.getUniqueId(), s.getString("crate", ""), s.getInt("amount", 1));
            case "money" -> pl.data.add(p.getUniqueId(), s.getDouble("amount"));
            case "command" -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    s.getString("command", "").replace("%player%", p.getName()));
            default -> pl.eco.give(p, new ItemStack(Util.mat(s.getString("material"), Material.STONE),
                    Math.max(1, s.getInt("amount", 1))));
        }
        pl.msg(p, "shards-bought", "%item%", label(s), "%cost%", text(price));
    }

    public List<String> ids() {
        ConfigurationSection it = items();
        return it == null ? List.of() : List.copyOf(it.getKeys(false));
    }
}
