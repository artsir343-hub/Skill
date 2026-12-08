package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Player settings: every player can switch tpa, tpahere, coordinates, dashboard, job bar, payments and FPS boost
 * on/off. Everything is ON at the start (FPS boost is off). Admins can lock a setting or change its default.
 */
public final class Prefs {
    public static final String[] KEYS = {"tpa", "tpahere", "coords", "sidebar", "jobbar", "pay", "fps"};

    private final SkillSMP pl;

    public Prefs(SkillSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::hud, 40L, 40L);
    }

    /** false = an admin locked this setting, players can't change it (the default value is used). */
    public boolean available(String key) { return pl.getConfig().getBoolean("player-settings." + key + ".available", true); }

    public boolean def(String key) { return pl.getConfig().getBoolean("player-settings." + key + ".default", !key.equals("fps")); }

    /** What the player chose (or the default). */
    public boolean raw(UUID id, String key) {
        if (!available(key)) return def(key);
        Boolean v = pl.data.pref(id, key);
        return v != null ? v : def(key);
    }

    /** The value that is really used: FPS boost switches the dashboard, coordinates and job bar off. */
    public boolean on(UUID id, String key) {
        if ((key.equals("sidebar") || key.equals("coords") || key.equals("jobbar")) && raw(id, "fps")) return false;
        return raw(id, key);
    }

    public boolean on(Player p, String key) { return on(p.getUniqueId(), key); }

    public void toggle(Player p, String key) {
        if (!available(key)) return;
        pl.data.setPref(p.getUniqueId(), key, !raw(p.getUniqueId(), key));
        apply(p);
    }

    /** Applies everything that has an immediate effect: FPS boost distances and the sidebar. */
    public void apply(Player p) {
        applyFps(p);
        pl.sidebar.show(p);
    }

    private void applyFps(Player p) {
        try {
            if (raw(p.getUniqueId(), "fps")) {
                p.setViewDistance(Math.max(2, pl.getConfig().getInt("fps.view-distance", 6)));
                p.setSimulationDistance(Math.max(2, pl.getConfig().getInt("fps.simulation-distance", 4)));
            } else {
                p.setViewDistance(p.getWorld().getViewDistance());
                p.setSimulationDistance(p.getWorld().getSimulationDistance());
            }
        } catch (IllegalArgumentException ignored) {
            // distance not allowed on this server: keep the default
        }
    }

    /* ---------------- coordinates above the hotbar ---------------- */
    private void hud() {
        if (Bukkit.getOnlinePlayers().isEmpty()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!on(p, "coords") || pl.jobs.recentBar(p.getUniqueId())) continue;
            Location l = p.getLocation();
            p.sendActionBar(Util.c("&9XYZ &f" + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ()
                    + " &8| &9" + dir(l.getYaw())));
        }
    }

    private String dir(float yaw) {
        String[] d = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        float y = ((yaw % 360) + 360) % 360;
        return d[Math.round(y / 45f) % 8];
    }
}
