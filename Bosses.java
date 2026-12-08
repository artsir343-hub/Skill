package dev.skillsmp;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Wither;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Hard bosses: the Wither and the Ender Dragon get 20x health (config boss.health-multiplier), hit harder,
 * go through 4 phases (lightning, minions, healing, rage), show a boss bar and pay rewards to everyone who helped.
 */
public final class Bosses implements Listener {
    private static final class Boss {
        final BossBar bar;
        final double max;
        final Map<UUID, Double> dmg = new HashMap<>();
        final List<UUID> minions = new ArrayList<>();
        int phase = 0;
        long lastBolt = 0L;
        long lastSummon = 0L;
        long lastHeal = 0L;

        Boss(BossBar bar, double max) {
            this.bar = bar;
            this.max = max;
        }
    }

    private final SkillSMP pl;
    private final NamespacedKey buffedKey;
    private final NamespacedKey minionKey;
    private final Map<UUID, Boss> bosses = new HashMap<>();
    private final Random rnd = new Random();

    public Bosses(SkillSMP pl) {
        this.pl = pl;
        this.buffedKey = new NamespacedKey(pl, "boss_buffed");
        this.minionKey = new NamespacedKey(pl, "boss_minion");
        Bukkit.getScheduler().runTaskTimer(pl, this::scan, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 40L, 40L);
    }

    private boolean enabled() { return pl.getConfig().getBoolean("boss.enabled", true); }

    private Attribute maxHealthAttr() { return Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health")); }

    /* ---------------- finding and buffing bosses ---------------- */
    private void scan() {
        if (!enabled()) return;
        for (World w : Bukkit.getWorlds()) {
            if (w.getPlayers().isEmpty()) continue;
            for (Wither x : w.getEntitiesByClass(Wither.class)) adopt(x);
            if (w.getEnvironment() == World.Environment.THE_END) {
                for (EnderDragon d : w.getEntitiesByClass(EnderDragon.class)) adopt(d);
            }
        }
    }

    private void adopt(LivingEntity le) {
        if (le.getPersistentDataContainer().has(buffedKey, PersistentDataType.BYTE)) {
            if (!bosses.containsKey(le.getUniqueId())) track(le);
        } else {
            buff(le);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (enabled() && (e.getEntity() instanceof Wither || e.getEntity() instanceof EnderDragon)) buff(e.getEntity());
    }

    private void buff(LivingEntity le) {
        double mult = Math.max(1, pl.getConfig().getDouble("boss.health-multiplier", 20));
        Attribute a = maxHealthAttr();
        AttributeInstance ai = a == null ? null : le.getAttribute(a);
        if (ai == null) return;
        le.getPersistentDataContainer().set(buffedKey, PersistentDataType.BYTE, (byte) 1);
        ai.setBaseValue(ai.getBaseValue() * mult);
        try {
            le.setHealth(ai.getValue());
        } catch (IllegalArgumentException ignored) {
            // keep the old health
        }
        track(le);
        String n = le instanceof EnderDragon ? "The ENDER DRAGON" : "The WITHER";
        pl.extras.announce("chat", "purple", n + " has awakened with " + (int) ai.getValue() + " HP!");
    }

    private String title(LivingEntity le, double max) {
        String n = le instanceof EnderDragon ? "ENDER DRAGON" : "WITHER";
        return "&5&l" + n + " &8| &c" + (int) le.getHealth() + "&7/&c" + (int) max;
    }

    private void track(LivingEntity le) {
        Attribute a = maxHealthAttr();
        AttributeInstance ai = a == null ? null : le.getAttribute(a);
        double max = ai == null ? Math.max(1, le.getHealth()) : ai.getValue();
        BossBar bar = BossBar.bossBar(Util.c(title(le, max)), 1f, BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10);
        bosses.put(le.getUniqueId(), new Boss(bar, max));
    }

    /* ---------------- phases and abilities ---------------- */
    private void tick() {
        if (bosses.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Boss>> it = bosses.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Boss> en = it.next();
            Boss b = en.getValue();
            Entity ent = Bukkit.getEntity(en.getKey());
            if (!(ent instanceof LivingEntity le) || le.isDead() || !le.isValid()) {
                hide(b);
                it.remove();
                continue;
            }
            double frac = Math.max(0, Math.min(1, le.getHealth() / b.max));
            b.bar.progress((float) frac);
            b.bar.name(Util.c(title(le, b.max)));
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getWorld().equals(le.getWorld()) && p.getLocation().distanceSquared(le.getLocation()) <= 150.0 * 150.0) {
                    p.showBossBar(b.bar);
                } else {
                    p.hideBossBar(b.bar);
                }
            }
            int phase = frac <= 0.10 ? 4 : frac <= 0.25 ? 3 : frac <= 0.50 ? 2 : frac <= 0.75 ? 1 : 0;
            if (phase > b.phase) {
                b.phase = phase;
                phaseUp(le, b);
            }
            abilities(le, b, now);
        }
    }

    private void hide(Boss b) {
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(b.bar);
    }

    private void effect(LivingEntity le, String key, int amp) {
        PotionEffectType t = Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft(key));
        if (t != null) le.addPotionEffect(new PotionEffect(t, 20 * 90, amp));
    }

    private void phaseUp(LivingEntity le, Boss b) {
        String[] lines = {"", "Phase 2: lightning storm!", "Phase 3: minions arrive!", "Phase 4: ENRAGED!", "LAST STAND!"};
        pl.extras.announce("bar", "fire", (le instanceof EnderDragon ? "Ender Dragon" : "Wither") + " - " + lines[Math.min(4, b.phase)]);
        if (b.phase >= 3) {
            b.bar.color(BossBar.Color.RED);
            effect(le, "strength", 1);
            effect(le, "speed", 1);
        }
        if (b.phase == 4) heal(le, 0.05 * b.max);
    }

    private void heal(LivingEntity le, double amount) {
        Attribute a = maxHealthAttr();
        AttributeInstance ai = a == null ? null : le.getAttribute(a);
        if (ai == null) return;
        try {
            le.setHealth(Math.min(ai.getValue(), le.getHealth() + amount));
        } catch (IllegalArgumentException ignored) {
            // ignore
        }
    }

    private void abilities(LivingEntity le, Boss b, long now) {
        if (b.phase >= 1 && now - b.lastBolt > (b.phase >= 4 ? 4000L : 10000L)) {
            b.lastBolt = now;
            bolt(le);
        }
        if (b.phase >= 2 && now - b.lastSummon > 20000L) {
            b.lastSummon = now;
            summon(le, b, b.phase >= 3 ? 4 : 2);
        }
        if (b.phase >= 3 && now - b.lastHeal > 15000L) {
            b.lastHeal = now;
            heal(le, 0.01 * b.max);
        }
    }

    private void bolt(LivingEntity le) {
        List<Player> near = new ArrayList<>();
        for (Player p : le.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(le.getLocation()) <= 40.0 * 40.0) near.add(p);
        }
        if (near.isEmpty()) return;
        Player t = near.get(rnd.nextInt(near.size()));
        t.getWorld().strikeLightningEffect(t.getLocation());
        t.damage(Math.max(1, pl.getConfig().getDouble("boss.bolt-damage", 8)), le);
    }

    private void summon(LivingEntity le, Boss b, int n) {
        b.minions.removeIf(id -> {
            Entity e = Bukkit.getEntity(id);
            return e == null || e.isDead();
        });
        for (int i = 0; i < n && b.minions.size() < 10; i++) {
            var loc = le.getLocation().add(rnd.nextInt(-6, 7), 1, rnd.nextInt(-6, 7));
            Entity m = le.getWorld().spawnEntity(loc, EntityType.WITHER_SKELETON);
            m.getPersistentDataContainer().set(minionKey, PersistentDataType.BYTE, (byte) 1);
            b.minions.add(m.getUniqueId());
        }
    }

    /* ---------------- damage and rewards ---------------- */
    private Entity source(Entity d) {
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) return sh;
        return d;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBossHits(EntityDamageByEntityEvent e) {
        Entity src = source(e.getDamager());
        if (src.getPersistentDataContainer().has(buffedKey, PersistentDataType.BYTE)) {
            e.setDamage(e.getDamage() * Math.max(1, pl.getConfig().getDouble("boss.damage-multiplier", 4)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBossHurt(EntityDamageByEntityEvent e) {
        Boss b = bosses.get(e.getEntity().getUniqueId());
        if (b == null) return;
        if (source(e.getDamager()) instanceof Player p) b.dmg.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        LivingEntity le = e.getEntity();
        if (le.getPersistentDataContainer().has(minionKey, PersistentDataType.BYTE)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            return;
        }
        Boss b = bosses.remove(le.getUniqueId());
        if (b == null) return;
        hide(b);
        for (UUID id : b.minions) {
            Entity m = Bukkit.getEntity(id);
            if (m != null) m.remove();
        }
        double money = pl.getConfig().getDouble("boss.rewards.money", 20000);
        long shards = pl.getConfig().getLong("boss.rewards.shards", 25);
        String key = pl.getConfig().getString("boss.rewards.top-key", "legendary");
        List<Map.Entry<UUID, Double>> list = new ArrayList<>(b.dmg.entrySet());
        list.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
        StringBuilder top = new StringBuilder();
        int rank = 0;
        for (Map.Entry<UUID, Double> en : list) {
            if (en.getValue() < b.max * 0.01) continue;
            rank++;
            if (rank <= 3) {
                if (top.length() > 0) top.append(", ");
                top.append("#").append(rank).append(" ").append(pl.data.name(en.getKey()));
            }
            Player p = Bukkit.getPlayer(en.getKey());
            if (p == null) continue;
            pl.data.add(p.getUniqueId(), money);
            pl.shards.give(p, shards, "boss kill");
            if (rank == 1 && !key.isEmpty()) pl.data.addKeys(p.getUniqueId(), key, 1);
        }
        String n = le instanceof EnderDragon ? "The ENDER DRAGON" : "The WITHER";
        pl.extras.announce("chat", "green", n + " was defeated!  Top fighters: " + (top.length() == 0 ? "-" : top));
    }
}
