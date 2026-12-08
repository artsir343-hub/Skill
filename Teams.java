package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Teams: create, invite, home, team chat, friendly fire switch and a shared bank. Stored in data.yml (teams.*). */
public final class Teams {
    public static final class Team {
        public final String id;
        public String name;
        public UUID leader;
        public final List<UUID> members = new ArrayList<>();
        public Location home;
        public boolean ff;
        public double bank;
        public long created;

        Team(String id, String name, UUID leader) {
            this.id = id;
            this.name = name;
            this.leader = leader;
        }
    }

    private record Invite(String team, long expires) {}

    private final SkillSMP pl;
    private final Map<String, Team> teams = new LinkedHashMap<>();
    private final Map<UUID, String> byPlayer = new HashMap<>();
    private final Map<UUID, Invite> invites = new HashMap<>();
    private final Set<UUID> chatOn = new HashSet<>();

    public Teams(SkillSMP pl) {
        this.pl = pl;
        load();
    }

    private boolean enabled() { return pl.getConfig().getBoolean("teams.enabled", true); }

    /* ---------------- storage ---------------- */
    private void load() {
        teams.clear();
        byPlayer.clear();
        ConfigurationSection root = pl.data.raw().getConfigurationSection("teams");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s == null) continue;
            try {
                Team t = new Team(id, s.getString("name", id), UUID.fromString(s.getString("leader", "")));
                for (String m : s.getStringList("members")) t.members.add(UUID.fromString(m));
                t.ff = s.getBoolean("ff", false);
                t.bank = s.getDouble("bank", 0);
                t.created = s.getLong("created", 0L);
                t.home = pl.data.readLocation("teams." + id + ".home");
                if (!t.members.contains(t.leader)) t.members.add(0, t.leader);
                teams.put(id, t);
                for (UUID u : t.members) byPlayer.put(u, id);
            } catch (IllegalArgumentException ignored) {
                // broken entry: skip
            }
        }
    }

    private void save(Team t) {
        String b = "teams." + t.id;
        var y = pl.data.raw();
        y.set(b + ".name", t.name);
        y.set(b + ".leader", t.leader.toString());
        List<String> ms = new ArrayList<>();
        for (UUID u : t.members) ms.add(u.toString());
        y.set(b + ".members", ms);
        y.set(b + ".ff", t.ff);
        y.set(b + ".bank", t.bank);
        y.set(b + ".created", t.created);
        if (t.home != null) pl.data.writeLocation(b + ".home", t.home);
        pl.data.markDirty();
    }

    private void erase(Team t) {
        pl.data.raw().set("teams." + t.id, null);
        teams.remove(t.id);
        for (UUID u : t.members) {
            byPlayer.remove(u);
            chatOn.remove(u);
        }
        pl.data.save();
    }

    /* ---------------- lookups ---------------- */
    public Team of(UUID id) {
        String t = byPlayer.get(id);
        return t == null ? null : teams.get(t);
    }

    public Team get(String name) { return name == null ? null : teams.get(name.toLowerCase(Locale.ROOT)); }

    public Collection<Team> all() { return teams.values(); }

    public int max() { return Math.max(2, pl.getConfig().getInt("teams.max-members", 8)); }

    public boolean sameTeam(Player a, Player b) {
        Team t = of(a.getUniqueId());
        return t != null && t == of(b.getUniqueId());
    }

    public boolean friendlyFire(Player a) {
        Team t = of(a.getUniqueId());
        return t != null && t.ff;
    }

    public String nameOf(Player p) {
        Team t = of(p.getUniqueId());
        return t == null ? "-" : t.name;
    }

    public int kills(Team t) {
        int n = 0;
        for (UUID u : t.members) n += pl.data.kills(u);
        return n;
    }

    public String pendingInvite(UUID id) {
        Invite i = invites.get(id);
        if (i == null || i.expires() < System.currentTimeMillis() || !teams.containsKey(i.team())) return null;
        return teams.get(i.team()).name;
    }

    public void forget(UUID id) {
        chatOn.remove(id);
        invites.remove(id);
    }

    public void broadcast(Team t, String key, String... kv) {
        for (UUID u : t.members) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) pl.msg(p, key, kv);
        }
    }

    private Team mine(Player p) {
        Team t = of(p.getUniqueId());
        if (t == null) pl.msg(p, "team-not-in-team");
        return t;
    }

    private Team leaderOf(Player p) {
        Team t = mine(p);
        if (t == null) return null;
        if (!t.leader.equals(p.getUniqueId())) {
            pl.msg(p, "team-not-leader");
            return null;
        }
        return t;
    }

    /* ---------------- actions ---------------- */
    public void create(Player p, String raw) {
        if (!enabled()) {
            pl.msg(p, "team-disabled");
            return;
        }
        if (of(p.getUniqueId()) != null) {
            pl.msg(p, "team-in-team");
            return;
        }
        String clean = raw == null ? "" : raw.replaceAll("[^A-Za-z0-9_-]", "");
        String id = clean.toLowerCase(Locale.ROOT);
        if (id.length() < 3 || id.length() > 12) {
            pl.msg(p, "team-name-invalid");
            return;
        }
        if (teams.containsKey(id)) {
            pl.msg(p, "team-exists");
            return;
        }
        double cost = pl.getConfig().getDouble("teams.create-cost", 500);
        if (cost > 0 && !pl.data.take(p.getUniqueId(), cost)) {
            pl.msg(p, "not-enough-money", "%cost%", pl.cur(cost));
            return;
        }
        Team t = new Team(id, clean, p.getUniqueId());
        t.members.add(p.getUniqueId());
        t.created = System.currentTimeMillis();
        t.ff = pl.getConfig().getBoolean("teams.friendly-fire", false);
        teams.put(id, t);
        byPlayer.put(p.getUniqueId(), id);
        save(t);
        pl.data.save();
        pl.msg(p, "team-created", "%team%", t.name);
    }

    public void invite(Player p, Player target) {
        Team t = leaderOf(p);
        if (t == null) return;
        if (of(target.getUniqueId()) != null) {
            pl.msg(p, "team-target-in-team");
            return;
        }
        if (t.members.size() >= max()) {
            pl.msg(p, "team-full");
            return;
        }
        invites.put(target.getUniqueId(), new Invite(t.id, System.currentTimeMillis() + 60_000L));
        pl.msg(p, "team-invited", "%player%", target.getName());
        pl.msg(target, "team-invite-received", "%team%", t.name, "%player%", p.getName());
    }

    public void accept(Player p) {
        Invite i = invites.remove(p.getUniqueId());
        if (i == null || i.expires() < System.currentTimeMillis()) {
            pl.msg(p, "team-no-invite");
            return;
        }
        if (of(p.getUniqueId()) != null) {
            pl.msg(p, "team-in-team");
            return;
        }
        Team t = teams.get(i.team());
        if (t == null) {
            pl.msg(p, "team-no-invite");
            return;
        }
        if (t.members.size() >= max()) {
            pl.msg(p, "team-full");
            return;
        }
        t.members.add(p.getUniqueId());
        byPlayer.put(p.getUniqueId(), t.id);
        save(t);
        pl.data.save();
        broadcast(t, "team-member-joined", "%player%", p.getName());
    }

    public void deny(Player p) {
        if (invites.remove(p.getUniqueId()) == null) pl.msg(p, "team-no-invite"); else pl.msg(p, "prompt-cancelled");
    }

    public void leave(Player p) {
        Team t = mine(p);
        if (t == null) return;
        UUID id = p.getUniqueId();
        if (t.leader.equals(id)) {
            if (t.members.size() <= 1) {
                disband(p);
                return;
            }
            t.members.remove(id);
            t.leader = t.members.get(0);
            byPlayer.remove(id);
            chatOn.remove(id);
            save(t);
            pl.data.save();
            pl.msg(p, "team-left", "%team%", t.name);
            broadcast(t, "team-leader-changed", "%player%", pl.data.name(t.leader));
            return;
        }
        t.members.remove(id);
        byPlayer.remove(id);
        chatOn.remove(id);
        save(t);
        pl.data.save();
        pl.msg(p, "team-left", "%team%", t.name);
        broadcast(t, "team-member-left", "%player%", p.getName());
    }

    public void kick(Player p, UUID target) {
        Team t = leaderOf(p);
        if (t == null) return;
        if (target == null || target.equals(t.leader) || !t.members.contains(target)) {
            pl.msg(p, "team-not-member");
            return;
        }
        t.members.remove(target);
        byPlayer.remove(target);
        chatOn.remove(target);
        save(t);
        pl.data.save();
        pl.msg(p, "team-kicked", "%player%", pl.data.name(target));
        Player k = Bukkit.getPlayer(target);
        if (k != null) pl.msg(k, "team-kicked-notice", "%team%", t.name);
    }

    public void disband(Player p) {
        Team t = leaderOf(p);
        if (t == null) return;
        broadcast(t, "team-disbanded", "%team%", t.name);
        erase(t);
    }

    /** Admin: remove a team by id. */
    public void forceDisband(String id) {
        Team t = teams.get(id);
        if (t == null) return;
        broadcast(t, "team-disbanded", "%team%", t.name);
        erase(t);
    }

    public void setHome(Player p) {
        Team t = leaderOf(p);
        if (t == null) return;
        t.home = p.getLocation();
        save(t);
        pl.msg(p, "team-home-set");
    }

    public void home(Player p) {
        Team t = mine(p);
        if (t == null) return;
        if (t.home == null) {
            pl.msg(p, "team-no-home");
            return;
        }
        pl.tp.teleport(p, t.home);
    }

    public void toggleFf(Player p) {
        Team t = leaderOf(p);
        if (t == null) return;
        t.ff = !t.ff;
        save(t);
        broadcast(t, t.ff ? "team-ff-on" : "team-ff-off");
    }

    public void deposit(Player p, double amount) {
        Team t = mine(p);
        if (t == null) return;
        if (!pl.data.take(p.getUniqueId(), amount)) {
            pl.msg(p, "not-enough-money", "%cost%", pl.cur(amount));
            return;
        }
        t.bank += amount;
        save(t);
        pl.msg(p, "team-deposit", "%money%", pl.cur(amount), "%bank%", pl.cur(t.bank));
    }

    public void withdraw(Player p, double amount) {
        Team t = leaderOf(p);
        if (t == null) return;
        if (t.bank + 0.0001 < amount) {
            pl.msg(p, "team-bank-low", "%bank%", pl.cur(t.bank));
            return;
        }
        t.bank -= amount;
        pl.data.add(p.getUniqueId(), amount);
        save(t);
        pl.msg(p, "team-withdraw", "%money%", pl.cur(amount), "%bank%", pl.cur(t.bank));
    }

    /* ---------------- team chat ---------------- */
    public boolean chatting(UUID id) { return chatOn.contains(id); }

    public void toggleChat(Player p) {
        if (mine(p) == null) return;
        if (!chatOn.remove(p.getUniqueId())) {
            chatOn.add(p.getUniqueId());
            pl.msg(p, "team-chat-on");
        } else {
            pl.msg(p, "team-chat-off");
        }
    }

    public void chat(Player p, String text) {
        Team t = mine(p);
        if (t == null || text == null || text.isBlank()) return;
        String format = pl.getConfig().getString("teams.chat-format", "&8[&bTEAM&8] &f%player%&7: &f%message%");
        var msg = Util.c(Util.rep(format, "%player%", p.getName(), "%message%", text, "%team%", t.name));
        for (UUID u : t.members) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) m.sendMessage(msg);
        }
    }
}
