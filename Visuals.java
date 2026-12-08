package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.WeatherType;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Visual FX (a light "shader" made with particles + per-player time / weather): twinkling stars, aurora at night,
 * End sparkles with an accretion-disk black hole, golden sunset / sunrise / midnight sky and full brightness.
 * Opt-in per player, small packets, switches itself off when the server TPS is low. Works for Java and Bedrock.
 */
public final class Visuals {
    public static final String[] MOODS = {"Default", "Sunrise", "Sunset", "Midnight", "Noon"};
    public static final String[] WEATHER = {"Default", "Always clear", "Soft rain"};
    public static final String[] LEVELS = {"OFF", "LITE", "BALANCED", "ULTRA"};
    private static final long[] MOOD_TIME = {-1L, 23000L, 12500L, 18000L, 6000L};

    private final SkillSMP pl;
    private final Random rnd = new Random();
    private final Set<UUID> bright = new HashSet<>();
    private int ticks = 0;
    private boolean lowTps = false;

    public Visuals(SkillSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 10L);
    }

    public boolean enabled() { return pl.getConfig().getBoolean("visuals.enabled", true); }

    /* ---------------- player settings ---------------- */
    public int level(UUID id) {
        int v = pl.data.num(id, "fx-level");
        return v == 0 ? Math.max(0, Math.min(3, pl.getConfig().getInt("visuals.default-level", 0))) : v - 1;
    }

    public void setLevel(UUID id, int level) { pl.data.setNum(id, "fx-level", Math.max(0, Math.min(3, level)) + 1); }

    public boolean on(UUID id, String key) {
        Boolean b = pl.data.pref(id, "fx-" + key);
        return b != null ? b : !key.equals("bright");
    }

    public void toggle(UUID id, String key) { pl.data.setPref(id, "fx-" + key, !on(id, key)); }

    public int mood(UUID id) { return Math.max(0, Math.min(MOODS.length - 1, pl.data.num(id, "fx-mood"))); }

    public void setMood(UUID id, int m) { pl.data.setNum(id, "fx-mood", m % MOODS.length); }

    public int weather(UUID id) { return Math.max(0, Math.min(WEATHER.length - 1, pl.data.num(id, "fx-weather"))); }

    public void setWeather(UUID id, int w) { pl.data.setNum(id, "fx-weather", w % WEATHER.length); }

    /** Applies sky mood, weather and brightness (called on join, world change and when a setting changes). */
    public void apply(Player p) {
        UUID id = p.getUniqueId();
        boolean fx = enabled() && !pl.prefs.raw(id, "fps") && !pl.arena.isIn(p);
        int mood = fx ? mood(id) : 0;
        if (mood > 0) p.setPlayerTime(MOOD_TIME[mood], false); else p.resetPlayerTime();
        int w = fx ? weather(id) : 0;
        if (w == 1) p.setPlayerWeather(WeatherType.CLEAR);
        else if (w == 2) p.setPlayerWeather(WeatherType.DOWNFALL);
        else p.resetPlayerWeather();
        if (fx && on(id, "bright")) {
            bright.add(id);
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, PotionEffect.INFINITE_DURATION, 0, false, false, false));
        } else if (bright.remove(id)) {
            p.removePotionEffect(PotionEffectType.NIGHT_VISION);
        }
    }

    public void forget(UUID id) { bright.remove(id); }

    /* ---------------- resource pack ---------------- */
    public boolean sendPack(Player p) {
        String url = pl.getConfig().getString("resourcepack.url", "");
        if (url.isBlank()) return false;
        String sha = pl.getConfig().getString("resourcepack.sha1", "").trim();
        try {
            byte[] hash = null;
            if (sha.length() == 40) {
                hash = new byte[20];
                for (int i = 0; i < 20; i++) hash[i] = (byte) Integer.parseInt(sha.substring(i * 2, i * 2 + 2), 16);
            }
            if (hash == null) {
                p.setResourcePack(url);
            } else {
                p.setResourcePack(url, hash, Util.c(pl.getConfig().getString("resourcepack.prompt", "")),
                        pl.getConfig().getBoolean("resourcepack.force", false));
            }
            return true;
        } catch (Exception e) {
            pl.getLogger().warning("Could not send the resource pack: " + e.getMessage());
            return false;
        }
    }

    /* ---------------- the effects ---------------- */
    private void tick() {
        if (!enabled() || Bukkit.getOnlinePlayers().isEmpty()) return;
        if (++ticks % 20 == 0) lowTps = Bukkit.getTPS()[0] < pl.getConfig().getDouble("visuals.min-tps", 18.0);
        if (lowTps) return;                                    // the server is busy: no effects
        int budget = Math.max(5, pl.getConfig().getInt("visuals.max-players", 30));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (budget <= 0) break;
            UUID id = p.getUniqueId();
            int lvl = level(id);
            if (lvl <= 0 || pl.prefs.raw(id, "fps") || pl.arena.isIn(p)) continue;
            budget--;
            World w = p.getWorld();
            switch (w.getEnvironment()) {
                case NORMAL -> overworld(p, lvl, w);
                case THE_END -> end(p, lvl);
                default -> { }
            }
        }
    }

    private boolean night(Player p, World w) {
        int mood = mood(p.getUniqueId());
        if (mood == 3) return true;
        if (mood != 0) return false;
        if (weather(p.getUniqueId()) == 2 || w.hasStorm()) return false;
        long t = w.getTime();
        return t >= 13000 && t <= 23000;
    }

    private Location sky(Location eye, double az, double el, double dist) {
        double a = Math.toRadians(az);
        double e = Math.toRadians(el);
        return new Location(eye.getWorld(), eye.getX() + dist * Math.cos(e) * Math.sin(a),
                eye.getY() + dist * Math.sin(e), eye.getZ() - dist * Math.cos(e) * Math.cos(a));
    }

    private void overworld(Player p, int lvl, World w) {
        if (!night(p, w)) return;
        UUID id = p.getUniqueId();
        if (on(id, "stars")) stars(p, new int[]{0, 3, 6, 10}[lvl]);
        if (on(id, "aurora")) aurora(p, new int[]{0, 8, 14, 22}[lvl]);
    }

    private void stars(Player p, int n) {
        Location eye = p.getEyeLocation();
        for (int i = 0; i < n; i++) {
            Location l = sky(eye, rnd.nextDouble() * 360, 20 + rnd.nextDouble() * 60, 14 + rnd.nextDouble() * 10);
            p.spawnParticle(Particle.END_ROD, l, 1, 0, 0, 0, 0);
        }
    }

    private void aurora(Player p, int pts) {
        Location eye = p.getEyeLocation();
        double phase = (System.currentTimeMillis() % 120000L) / 1000.0;
        List<String> colors = pl.getConfig().getStringList("visuals.aurora-colors");
        if (colors.size() < 2) colors = List.of("#3cff9e", "#00e5ff", "#a855f7");
        for (int i = 0; i < pts; i++) {
            double u = pts == 1 ? 0 : (2.0 * i / (pts - 1)) - 1.0;
            double az = 340 + u * 75;
            double el = 18 + 7 * Math.sin(phase * 0.6 + u * 4) + 12 * (1 - Math.abs(u));
            Location l = sky(eye, az, el, 24);
            int rgb = Util.rgb(colors, ((u + 1) / 2 + phase * 0.03) % 1.0);
            p.spawnParticle(Particle.DUST, l, 3, 0.7, 1.8, 0.7, 0, new Particle.DustOptions(Color.fromRGB(rgb), 1.8f));
        }
    }

    private void end(Player p, int lvl) {
        UUID id = p.getUniqueId();
        if (!on(id, "end")) return;
        Location eye = p.getEyeLocation();
        int sparkle = new int[]{0, 4, 8, 14}[lvl];
        for (int i = 0; i < sparkle; i++) {
            Location l = sky(eye, rnd.nextDouble() * 360, 15 + rnd.nextDouble() * 65, 12 + rnd.nextDouble() * 12);
            p.spawnParticle(Particle.END_ROD, l, 1, 0, 0, 0, 0);
            if (i % 2 == 0) {
                p.spawnParticle(Particle.DUST, l, 1, 0.3, 0.3, 0.3, 0,
                        new Particle.DustOptions(Color.fromRGB(rnd.nextBoolean() ? 0x9b5de5 : 0x00bbf9), 1.2f));
            }
        }
        hole(p, new int[]{0, 24, 44, 70}[lvl]);
    }

    /** A black hole in the sky: bright accretion disk + thin photon ring around a dark center. */
    private void hole(Player p, int pts) {
        Location eye = p.getEyeLocation();
        Location c = sky(eye, pl.getConfig().getDouble("visuals.hole-azimuth", 40),
                pl.getConfig().getDouble("visuals.hole-elevation", 30), 24);
        double size = Math.max(3, pl.getConfig().getDouble("visuals.hole-size", 8));
        double spin = (System.currentTimeMillis() % 20000L) / 20000.0 * Math.PI * 2;
        List<String> heat = List.of("#ff6a00", "#ffb347", "#fff2cc");
        for (int i = 0; i < pts; i++) {
            double th = spin + i * (Math.PI * 2 / pts);
            double r = size * (0.85 + 0.25 * ((i * 7) % 5) / 5.0);
            Location l = c.clone().add(r * Math.cos(th), r * Math.sin(th) * 0.12, r * Math.sin(th) * 0.35);
            int rgb = Util.rgb(heat, 0.5 + 0.5 * Math.cos(th));
            p.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(rgb), 1.6f));
        }
        int ring = Math.max(8, pts / 2);
        for (int i = 0; i < ring; i++) {
            double th = i * (Math.PI * 2 / ring);
            Location l = c.clone().add(size * 0.42 * Math.cos(th), size * 0.42 * Math.sin(th), 0.0);
            p.spawnParticle(Particle.DUST, l, 1, 0, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(0xFFF4D6), 1.0f));
        }
    }
}
