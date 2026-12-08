package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** PvP rules: combat tag, spawn protection, global PvP switch, combat-log punishment, kill streaks. */
public final class Pvp implements Listener {
    private final SkillSMP pl;
    private final Map<UUID, Long> tagged = new HashMap<>();

    public Pvp(SkillSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 20L);
    }

    private void tick() {
        if (tagged.isEmpty()) return;
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = tagged.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> en = it.next();
            if (en.getValue() <= now) {
                it.remove();
                Player p = Bukkit.getPlayer(en.getKey());
                if (p != null) pl.msg(p, "pvp-untagged");
            }
        }
    }

    public boolean inCombat(Player p) {
        Long t = tagged.get(p.getUniqueId());
        return t != null && t > System.currentTimeMillis();
    }

    public void clearTag(UUID id) { tagged.remove(id); }

    /** Used by every teleport: no teleporting in combat or inside the arena. */
    public boolean canTeleport(Player p) {
        if (pl.arena.isIn(p) && !pl.isAdmin(p)) {
            pl.msg(p, "arena-no-tp");
            return false;
        }
        if (pl.getConfig().getBoolean("pvp.block-teleport-in-combat", true) && inCombat(p)) {
            pl.msg(p, "pvp-in-combat");
            return false;
        }
        return true;
    }

    private void tag(Player p) {
        int sec = pl.getConfig().getInt("pvp.combat-seconds", 15);
        if (sec <= 0) return;
        boolean was = inCombat(p);
        tagged.put(p.getUniqueId(), System.currentTimeMillis() + sec * 1000L);
        if (!was) pl.msg(p, "pvp-tagged", "%seconds%", String.valueOf(sec));
    }

    private Player shooter(Entity d) {
        if (d instanceof Player p) return p;
        if (d instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    private boolean protectedSpot(Location l) {
        double r = pl.getConfig().getDouble("pvp.spawn-protect-radius", 30);
        if (r <= 0) return false;
        Location s = pl.data.spawn();
        if (s == null) s = Bukkit.getWorlds().get(0).getSpawnLocation();
        return s.getWorld().equals(l.getWorld()) && s.distanceSquared(l) <= r * r;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        Player attacker = shooter(e.getDamager());
        if (attacker == null || attacker.equals(victim)) return;
        boolean a1 = pl.arena.isIn(attacker);
        boolean a2 = pl.arena.isIn(victim);
        if (a1 != a2) {                                   // arena players and outsiders can't hurt each other
            e.setCancelled(true);
            return;
        }
        boolean sameTeam = pl.teams.sameTeam(attacker, victim) && !pl.teams.friendlyFire(attacker);
        if (sameTeam) {
            e.setCancelled(true);
            return;
        }
        if (a1) return;                                   // inside the arena: always PvP
        if (!pl.getConfig().getBoolean("pvp.enabled", true)) {
            e.setCancelled(true);
            pl.msg(attacker, "pvp-disabled");
            return;
        }
        if (protectedSpot(victim.getLocation()) || protectedSpot(attacker.getLocation())) {
            e.setCancelled(true);
            pl.msg(attacker, "pvp-protected");
            return;
        }
        tag(attacker);
        tag(victim);
    }

    /** Called when a player leaves the server. Logging out in combat = death. */
    public void onQuit(Player p) {
        if (inCombat(p) && !pl.arena.isIn(p) && pl.getConfig().getBoolean("pvp.combat-log-kill", true)) {
            tagged.remove(p.getUniqueId());
            pl.broadcast("pvp-combat-log", "%player%", p.getName());
            p.setHealth(0.0);
        }
        tagged.remove(p.getUniqueId());
    }

    /** Called for every player-vs-player kill outside the arena. */
    public void onKill(Player killer, Player victim) {
        UUID k = killer.getUniqueId();
        int streak = pl.data.inc(k, "streak");
        if (streak > pl.data.num(k, "best-streak")) pl.data.setNum(k, "best-streak", streak);
        int every = pl.getConfig().getInt("pvp.streak-broadcast", 5);
        if (every > 0 && streak % every == 0) {
            pl.broadcast("pvp-streak", "%player%", killer.getName(), "%streak%", String.valueOf(streak));
        }
        pl.shards.give(killer, pl.getConfig().getLong("shards.kill-reward", 1), "kill");
    }

    /** Called when a player dies (any reason): streak and combat tag are reset. */
    public void onDeath(Player victim) {
        pl.data.setNum(victim.getUniqueId(), "streak", 0);
        tagged.remove(victim.getUniqueId());
    }
}
