package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class Commands implements CommandExecutor, TabCompleter {
    private static final Set<String> CONSOLE_OK = Set.of("economy", "skillsmp", "crates", "money", "broadcast", "lagclear", "shards", "lag", "servername", "announce", "rank", "event");

    private final SkillSMP pl;

    public Commands(SkillSMP pl) { this.pl = pl; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String n = c.getName().toLowerCase(Locale.ROOT);
        Player p = s instanceof Player pp ? pp : null;
        if (p == null && !CONSOLE_OK.contains(n)) {
            pl.msg(s, "players-only");
            return true;
        }
        switch (n) {
            case "menu" -> pl.menus.main(p);
            case "tpa", "tpahere" -> {
                boolean here = n.equals("tpahere");
                if (a.length == 0) {
                    pl.menus.tpaPicker(p, here);
                    return true;
                }
                Player t = Bukkit.getPlayer(a[0]);
                if (t == null) pl.msg(p, "player-not-found"); else pl.tp.request(p, t, here);
            }
            case "tpaccept" -> pl.tp.accept(p);
            case "tpdeny" -> pl.tp.deny(p);
            case "tpcancel" -> pl.tp.cancel(p);
            case "sethome" -> pl.tp.setHome(p, a.length > 0 ? a[0] : "home");
            case "home" -> {
                if (a.length == 0) pl.menus.homes(p, false); else pl.tp.toHome(p, a[0]);
            }
            case "homes" -> pl.menus.homes(p, false);
            case "delhome" -> delHome(p, a);
            case "kits" -> pl.menus.kits(p);
            case "kit" -> {
                if (a.length == 0) pl.menus.kits(p); else pl.rewards.claimKit(p, a[0].toLowerCase(Locale.ROOT));
            }
            case "crates" -> crates(s, p, a);
            case "rtp" -> pl.tp.rtp(p);
            case "money" -> money(s, p, a);
            case "pay" -> pay(p, a);
            case "shop" -> pl.menus.shop(p);
            case "sell" -> sell(p, a);
            case "ah" -> ah(p, a);
            case "top" -> pl.menus.top(p);
            case "economy" -> economy(s, a);
            case "adminpanel" -> pl.menus.admin(p);
            case "skillsmp" -> plugin(s, a);
            case "warp" -> {
                if (a.length == 0) pl.menus.warps(p); else pl.tp.toWarp(p, a[0].toLowerCase(Locale.ROOT));
            }
            case "spawn" -> pl.tp.toSpawn(p);
            case "setspawn" -> {
                if (!pl.isAdmin(s)) {
                    pl.msg(s, "no-permission");
                } else {
                    pl.data.setSpawn(p.getLocation());
                    pl.msg(p, "saved");
                }
            }
            case "setwarp" -> setWarp(p, a);
            case "delwarp" -> delWarp(p, a);
            case "back" -> pl.tp.back(p);
            case "bounty" -> bounty(p, a);
            case "daily" -> pl.extras.daily(p);
            case "broadcast" -> broadcast(s, a);
            case "jobs" -> jobs(p, a);
            case "team" -> team(p, a);
            case "tc" -> {
                if (a.length == 0) pl.msg(p, "usage", "%usage%", "/tc <message>");
                else pl.teams.chat(p, String.join(" ", a));
            }
            case "shards" -> shards(s, p, a);
            case "afk" -> pl.shards.afkTeleport(p);
            case "setafk" -> {
                if (!pl.isAdmin(s)) {
                    pl.msg(s, "no-permission");
                } else {
                    pl.data.setAfk(p.getLocation());
                    pl.msg(p, "afk-set");
                }
            }
            case "arena" -> arena(p, a);
            case "enderchest" -> enderchest(p, a);
            case "settings" -> pl.plus.settings(p);
            case "lag" -> pl.optimizer.sendStats(s);
            case "servername" -> {
                if (!pl.isOwner(s)) pl.msg(s, "owner-only");
                else if (a.length == 0) pl.msg(s, "usage", "%usage%", "/servername <new name>");
                else pl.admin.setServerName(s, String.join(" ", a));
            }
            case "theme" -> {
                if (pl.isAdmin(s)) pl.admin.theme(p); else pl.msg(s, "no-permission");
            }
            case "announce" -> announce(s, a);
            case "rank" -> rank(s, p, a);
            case "enchant" -> enchant(p, a);
            case "event" -> event(s, a);
            case "invsee", "ecsee" -> invsee(p, a, n.equals("ecsee"));
            case "missions" -> pl.plus.missions(p);
            case "visuals" -> pl.plus.visuals(p);
            case "pack" -> {
                if (!pl.visuals.sendPack(p)) pl.msg(p, "pack-missing");
            }
            case "lagclear" -> {
                if (pl.isAdmin(s)) pl.extras.clearLag(); else pl.msg(s, "no-permission");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void announce(CommandSender s, String[] a) {
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        String usage = "/announce [title|bar|boss] <style> <text...>   styles: " + String.join(", ", pl.extras.styleNames());
        if (a.length < 2) {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        int i = 0;
        String mode = "chat";
        if (List.of("chat", "title", "bar", "boss").contains(a[0].toLowerCase(Locale.ROOT))) {
            mode = a[0].toLowerCase(Locale.ROOT);
            i = 1;
        }
        if (a.length - i < 2) {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        pl.extras.announce(mode, a[i].toLowerCase(Locale.ROOT), String.join(" ", Arrays.copyOfRange(a, i + 1, a.length)));
    }

    private void rank(CommandSender s, Player p, String[] a) {
        if (a.length == 0) {
            if (p == null) pl.msg(s, "players-only");
            else pl.msg(p, "rank-self", "%rank%", pl.ranks.prefixOf(p) + " &f" + pl.ranks.name(pl.ranks.of(p)));
            return;
        }
        if (a[0].equalsIgnoreCase("list")) {
            pl.msg(s, "rank-list", "%ranks%", String.join(", ", pl.ranks.ids()));
            return;
        }
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        String usage = "/rank <set|clear> <player> [rank]";
        UUID id = a.length > 1 ? pl.resolve(a[1]) : null;
        if (a.length < 2 || id == null) {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        if (a[0].equalsIgnoreCase("clear")) {
            pl.data.setRank(id, "");
        } else if (a[0].equalsIgnoreCase("set")) {
            if (a.length < 3 || !pl.ranks.exists(a[2].toLowerCase(Locale.ROOT))) {
                pl.msg(s, "rank-missing", "%ranks%", String.join(", ", pl.ranks.ids()));
                return;
            }
            pl.data.setRank(id, a[2].toLowerCase(Locale.ROOT));
        } else {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        Player t = Bukkit.getPlayer(id);
        if (t != null) pl.ranks.refresh(t);
        pl.msg(s, "saved");
    }

    /** /enchant <name|all|clear> [level]  : owners / operators only. Levels up to 255, any item, conflicts allowed. */
    private void enchant(Player p, String[] a) {
        if (!pl.isOwner(p)) {
            pl.msg(p, "owner-only");
            return;
        }
        ItemStack it = p.getInventory().getItemInMainHand();
        if (it.getType().isAir()) {
            pl.msg(p, "hold-item");
            return;
        }
        if (a.length == 0) {
            pl.msg(p, "usage", "%usage%", "/enchant <enchantment|all|clear> [level 1-255]   example: /enchant efficiency 255");
            return;
        }
        int lvl = 255;
        if (a.length > 1) {
            try {
                lvl = Integer.parseInt(a[1]);
            } catch (NumberFormatException e) {
                pl.msg(p, "invalid-number");
                return;
            }
        }
        lvl = Math.max(1, Math.min(255, lvl));
        String sub = a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("clear")) {
            for (Enchantment e : new ArrayList<>(it.getEnchantments().keySet())) it.removeEnchantment(e);
            p.getInventory().setItemInMainHand(it);
            pl.msg(p, "ench-cleared");
            return;
        }
        if (sub.equals("all")) {
            int n = 0;
            for (Enchantment e : Registry.ENCHANTMENT) {
                if (e.getKey().getKey().contains("curse")) continue;
                it.addUnsafeEnchantment(e, lvl);
                n++;
            }
            p.getInventory().setItemInMainHand(it);
            pl.msg(p, "ench-all", "%count%", String.valueOf(n), "%level%", String.valueOf(lvl));
            return;
        }
        Enchantment e = Util.ench(sub);
        if (e == null) {
            pl.msg(p, "ench-unknown");
            return;
        }
        it.addUnsafeEnchantment(e, lvl);
        p.getInventory().setItemInMainHand(it);
        pl.msg(p, "ench-added", "%enchant%", Util.pretty(e.getKey().getKey()), "%level%", String.valueOf(lvl));
    }

    private void event(CommandSender s, String[] a) {
        if (a.length == 0) {
            String act = pl.events.active();
            pl.msg(s, "event-status", "%event%", act.isEmpty() ? "none" : Util.pretty(act), "%time%", Util.duration(pl.events.left()));
            return;
        }
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        if (a[0].equalsIgnoreCase("stop")) {
            pl.events.stop();
        } else if (a[0].equalsIgnoreCase("start") && a.length > 1) {
            if (!pl.events.start(a[1])) pl.msg(s, "event-unknown", "%events%", String.join(", ", Events.IDS));
        } else {
            pl.msg(s, "usage", "%usage%", "/event [start <id>|stop]   ids: " + String.join(", ", Events.IDS));
        }
    }

    private void invsee(Player p, String[] a, boolean ender) {
        if (!pl.isAdmin(p)) {
            pl.msg(p, "no-permission");
            return;
        }
        if (a.length == 0) {
            pl.msg(p, "usage", "%usage%", ender ? "/ecsee <player>" : "/invsee <player>");
            return;
        }
        Player t = Bukkit.getPlayerExact(a[0]);
        if (t != null) {
            p.openInventory(ender ? t.getEnderChest() : t.getInventory());
            return;
        }
        UUID id = pl.resolve(a[0]);
        if (id == null || !pl.extras.hasSnapshot(id)) {
            pl.msg(p, "player-not-found");
            return;
        }
        pl.admin.snapshotView(p, id, ender);
    }

    private void team(Player p, String[] a) {
        if (a.length == 0) {
            pl.plus.teams(p);
            return;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "create" -> pl.teams.create(p, a.length > 1 ? a[1] : "");
            case "invite" -> {
                Player t = a.length > 1 ? Bukkit.getPlayer(a[1]) : null;
                if (t == null) pl.msg(p, "player-not-found"); else pl.teams.invite(p, t);
            }
            case "accept" -> pl.teams.accept(p);
            case "deny" -> pl.teams.deny(p);
            case "leave" -> pl.teams.leave(p);
            case "kick" -> pl.teams.kick(p, a.length > 1 ? pl.resolve(a[1]) : null);
            case "disband" -> pl.teams.disband(p);
            case "sethome" -> pl.teams.setHome(p);
            case "home" -> pl.teams.home(p);
            case "chat" -> pl.teams.toggleChat(p);
            case "ff" -> pl.teams.toggleFf(p);
            case "deposit", "withdraw" -> {
                Double d = a.length > 1 ? Util.num(a[1]) : null;
                if (d == null || d <= 0) pl.msg(p, "invalid-number");
                else if (a[0].equalsIgnoreCase("deposit")) pl.teams.deposit(p, d);
                else pl.teams.withdraw(p, d);
            }
            default -> pl.plus.teams(p);
        }
    }

    private void shards(CommandSender s, Player p, String[] a) {
        if (a.length == 0) {
            if (p == null) {
                pl.msg(s, "players-only");
                return;
            }
            pl.msg(p, "shards-balance", "%shards%", pl.shards.text(pl.data.shards(p.getUniqueId())));
            return;
        }
        if (a[0].equalsIgnoreCase("shop")) {
            if (p == null) pl.msg(s, "players-only"); else pl.plus.shards(p);
            return;
        }
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        String usage = "/shards <give|take|set> <player> <amount>";
        if (a.length < 3) {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        UUID id = pl.resolve(a[1]);
        Double d = Util.num(a[2]);
        if (id == null) {
            pl.msg(s, "player-not-found");
            return;
        }
        if (d == null) {
            pl.msg(s, "invalid-number");
            return;
        }
        long n = Math.round(d);
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "give" -> pl.data.addShards(id, n);
            case "take" -> pl.data.setShards(id, Math.max(0, pl.data.shards(id) - n));
            case "set" -> pl.data.setShards(id, n);
            default -> {
                pl.msg(s, "usage", "%usage%", usage);
                return;
            }
        }
        pl.msg(s, "shards-balance-other", "%player%", pl.data.name(id), "%shards%", pl.shards.text(pl.data.shards(id)));
    }

    private void arena(Player p, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("join")) {
            pl.arena.join(p);
        } else if (a.length > 0 && a[0].equalsIgnoreCase("leave")) {
            if (pl.arena.isIn(p)) pl.arena.leave(p, false); else pl.msg(p, "arena-not-in");
        } else {
            pl.plus.arena(p);
        }
    }

    private void enderchest(Player p, String[] a) {
        Player t = null;
        if (a.length > 0 && pl.isAdmin(p)) {
            t = Bukkit.getPlayer(a[0]);
            if (t == null) {
                pl.msg(p, "player-not-found");
                return;
            }
        }
        pl.openEnderChest(p, t);
    }

    private void jobs(Player p, String[] a) {
        if (a.length >= 2 && a[0].equalsIgnoreCase("join")) pl.jobs.join(p, a[1]);
        else if (a.length >= 2 && a[0].equalsIgnoreCase("leave")) pl.jobs.leave(p, a[1]);
        else pl.menus.jobs(p);
    }

    private void setWarp(Player p, String[] a) {
        if (!pl.isAdmin(p)) {
            pl.msg(p, "no-permission");
            return;
        }
        String id = a.length > 0 ? Util.id(a[0]) : null;
        if (id == null) {
            pl.msg(p, "usage", "%usage%", "/setwarp <name>");
            return;
        }
        Material held = p.getInventory().getItemInMainHand().getType();
        pl.data.setWarp(id, p.getLocation(), held.isAir() ? "ENDER_PEARL" : held.name());
        pl.msg(p, "warp-set", "%name%", id);
    }

    private void delWarp(Player p, String[] a) {
        if (!pl.isAdmin(p)) {
            pl.msg(p, "no-permission");
            return;
        }
        String id = a.length > 0 ? Util.id(a[0]) : null;
        if (id == null) {
            pl.msg(p, "usage", "%usage%", "/delwarp <name>");
            return;
        }
        if (pl.data.delWarp(id)) pl.msg(p, "warp-deleted", "%name%", id); else pl.msg(p, "warp-missing");
    }

    private void bounty(Player p, String[] a) {
        if (a.length < 2) {
            pl.menus.bounties(p);
            return;
        }
        UUID id = pl.resolve(a[0]);
        Double amt = Util.num(a[1]);
        if (id == null) {
            pl.msg(p, "player-not-found");
            return;
        }
        if (amt == null || amt <= 0) {
            pl.msg(p, "invalid-number");
            return;
        }
        pl.extras.placeBounty(p, id, amt);
    }

    private void broadcast(CommandSender s, String[] a) {
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        if (a.length == 0) {
            pl.msg(s, "usage", "%usage%", "/broadcast <message>");
            return;
        }
        String prefix = pl.getConfig().getString("messages.prefix", "").replace("%server%", pl.serverName());
        Bukkit.broadcast(Util.c(prefix + "&f" + String.join(" ", a)));
    }

    private void delHome(Player p, String[] a) {
        String h = a.length > 0 ? Util.id(a[0]) : null;
        if (h == null) pl.msg(p, "usage", "%usage%", "/delhome <name>");
        else if (pl.data.delHome(p.getUniqueId(), h)) pl.msg(p, "home-deleted", "%name%", h);
        else pl.msg(p, "home-missing", "%name%", h);
    }

    private void crates(CommandSender s, Player p, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("givekey")) {
            if (!pl.isAdmin(s)) {
                pl.msg(s, "no-permission");
                return;
            }
            if (a.length < 4) {
                pl.msg(s, "usage", "%usage%", "/crates givekey <player> <crate> <amount>");
                return;
            }
            UUID id = pl.resolve(a[1]);
            String crate = a[2].toLowerCase(Locale.ROOT);
            Double amt = Util.num(a[3]);
            if (id == null) {
                pl.msg(s, "player-not-found");
                return;
            }
            if (pl.crates.getConfigurationSection("crates." + crate) == null) {
                pl.msg(s, "crate-missing");
                return;
            }
            if (amt == null) {
                pl.msg(s, "invalid-number");
                return;
            }
            pl.data.addKeys(id, crate, (int) Math.round(amt));
            pl.msg(s, "keys-given", "%amount%", String.valueOf(Math.round(amt)), "%crate%", crate, "%player%", pl.data.name(id));
            return;
        }
        if (p == null) {
            pl.msg(s, "players-only");
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("keys")) {
            ConfigurationSection cs = pl.crates.getConfigurationSection("crates");
            if (cs != null) {
                for (String id : cs.getKeys(false)) {
                    pl.msg(p, "keys-line", "%crate%", id, "%amount%", String.valueOf(pl.data.keys(p.getUniqueId(), id)));
                }
            }
            return;
        }
        pl.menus.crates(p);
    }

    private void money(CommandSender s, Player p, String[] a) {
        if (a.length == 0) {
            if (p == null) {
                pl.msg(s, "players-only");
                return;
            }
            pl.msg(p, "balance", "%money%", pl.cur(pl.data.bal(p.getUniqueId())));
            return;
        }
        UUID id = pl.resolve(a[0]);
        if (id == null) {
            pl.msg(s, "player-not-found");
            return;
        }
        pl.msg(s, "balance-other", "%player%", pl.data.name(id), "%money%", pl.cur(pl.data.bal(id)));
    }

    private void pay(Player p, String[] a) {
        if (a.length < 2) {
            pl.msg(p, "usage", "%usage%", "/pay <player> <amount>");
            return;
        }
        Player t = Bukkit.getPlayer(a[0]);
        if (t == null) {
            pl.msg(p, "player-not-found");
            return;
        }
        if (t.equals(p)) {
            pl.msg(p, "pay-self");
            return;
        }
        if (!pl.prefs.on(t, "pay")) {
            pl.msg(p, "pay-disabled", "%player%", t.getName());
            return;
        }
        Double d = Util.num(a[1]);
        if (d == null || d <= 0) {
            pl.msg(p, "invalid-number");
            return;
        }
        double min = pl.getConfig().getDouble("economy.pay-min", 1);
        if (d < min) {
            pl.msg(p, "pay-min", "%min%", pl.cur(min));
            return;
        }
        if (!pl.data.take(p.getUniqueId(), d)) {
            pl.msg(p, "not-enough-money", "%cost%", pl.cur(d));
            return;
        }
        pl.data.add(t.getUniqueId(), d);
        pl.msg(p, "pay-sent", "%player%", t.getName(), "%money%", pl.cur(d));
        pl.msg(t, "pay-received", "%player%", p.getName(), "%money%", pl.cur(d));
    }

    private void sell(Player p, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("hand")) pl.eco.sellHand(p);
        else if (a.length > 0 && a[0].equalsIgnoreCase("all")) pl.eco.sellAll(p);
        else pl.menus.sellMenu(p);
    }

    private void ah(Player p, String[] a) {
        if (a.length >= 2 && a[0].equalsIgnoreCase("sell")) {
            Double d = Util.num(a[1]);
            if (d == null || d <= 0) pl.msg(p, "invalid-number"); else pl.eco.listItem(p, d);
        } else {
            pl.menus.auction(p);
        }
    }

    private void economy(CommandSender s, String[] a) {
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        String usage = "/economy <give|take|set|reset> <player> [amount]";
        if (a.length < 2) {
            pl.msg(s, "usage", "%usage%", usage);
            return;
        }
        UUID id = pl.resolve(a[1]);
        if (id == null) {
            pl.msg(s, "player-not-found");
            return;
        }
        String op = a[0].toLowerCase(Locale.ROOT);
        if (op.equals("reset")) {
            pl.data.setBal(id, pl.getConfig().getDouble("economy.starting-balance", 100));
        } else {
            Double d = a.length >= 3 ? Util.num(a[2]) : null;
            if (d == null) {
                pl.msg(s, "usage", "%usage%", usage);
                return;
            }
            switch (op) {
                case "give" -> pl.data.add(id, d);
                case "take" -> pl.data.setBal(id, pl.data.bal(id) - d);
                case "set" -> pl.data.setBal(id, d);
                default -> {
                    pl.msg(s, "usage", "%usage%", usage);
                    return;
                }
            }
        }
        pl.msg(s, "eco-changed", "%player%", pl.data.name(id), "%money%", pl.cur(pl.data.bal(id)));
    }

    private void plugin(CommandSender s, String[] a) {
        if (!pl.isAdmin(s)) {
            pl.msg(s, "no-permission");
            return;
        }
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            pl.reloadAll();
            pl.msg(s, "reloaded");
        } else if (a.length > 1 && a[0].equalsIgnoreCase("compass")) {
            Player t = Bukkit.getPlayer(a[1]);
            if (t == null) pl.msg(s, "player-not-found"); else pl.ensureCompass(t);
        } else {
            pl.msg(s, "usage", "%usage%", "/skillsmp <reload | compass <player>>");
        }
    }

    /* ---------------- tab completion ---------------- */
    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        String n = c.getName().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            switch (n) {
                case "tpa", "tpahere", "pay", "money" -> players(out);
                case "home", "delhome" -> {
                    if (s instanceof Player p) out.addAll(pl.data.homes(p.getUniqueId()).keySet());
                }
                case "kit" -> {
                    ConfigurationSection k = pl.kits.getConfigurationSection("kits");
                    if (k != null) out.addAll(k.getKeys(false));
                }
                case "economy" -> out.addAll(List.of("give", "take", "set", "reset"));
                case "sell" -> out.addAll(List.of("hand", "all"));
                case "ah" -> out.add("sell");
                case "crates" -> out.addAll(List.of("givekey", "keys"));
                case "warp" -> out.addAll(pl.data.warps().keySet());
                case "delwarp" -> out.addAll(pl.data.warps().keySet());
                case "bounty" -> players(out);
                case "jobs" -> out.addAll(List.of("join", "leave"));
                case "team" -> out.addAll(List.of("create", "invite", "accept", "deny", "leave", "kick", "disband",
                        "sethome", "home", "chat", "ff", "deposit", "withdraw"));
                case "shards" -> out.addAll(List.of("shop", "give", "take", "set"));
                case "arena" -> out.addAll(List.of("join", "leave"));
                case "enderchest" -> players(out);
                case "invsee", "ecsee" -> players(out);
                case "enchant" -> {
                    out.add("all");
                    out.add("clear");
                    for (Enchantment e : Registry.ENCHANTMENT) out.add(e.getKey().getKey());
                }
                case "event" -> out.addAll(List.of("start", "stop"));
                case "rank" -> out.addAll(List.of("list", "set", "clear"));
                case "announce" -> out.addAll(List.of("chat", "title", "bar", "boss"));
                case "skillsmp" -> out.addAll(List.of("reload", "compass"));
                default -> { }
            }
        } else if (a.length == 2 && (n.equals("economy") || n.equals("crates") || n.equals("skillsmp") || n.equals("shards")
                || (n.equals("team") && (a[0].equalsIgnoreCase("invite") || a[0].equalsIgnoreCase("kick"))))) {
            players(out);
        } else if (a.length == 2 && n.equals("jobs")) {
            out.addAll(pl.jobs.all().keySet());
        } else if (a.length == 2 && n.equals("event")) {
            out.addAll(Events.IDS);
        } else if (a.length == 2 && n.equals("rank")) {
            players(out);
        } else if (a.length == 2 && n.equals("announce")) {
            out.addAll(pl.extras.styleNames());
        } else if (a.length == 3 && n.equals("rank")) {
            out.addAll(pl.ranks.ids());
        } else if (a.length == 3 && n.equals("crates")) {
            ConfigurationSection cs = pl.crates.getConfigurationSection("crates");
            if (cs != null) out.addAll(cs.getKeys(false));
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(x -> !x.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }

    private void players(List<String> out) {
        for (Player o : Bukkit.getOnlinePlayers()) out.add(o.getName());
    }
}
