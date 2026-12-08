package dev.skillsmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Menus for player settings, teams, shards, the arena and the matching admin tools. */
public final class MenusPlus {
    private static final String[][] PREFS = {
            {"tpa", "ENDER_PEARL", "Accept TPA requests", "Others can ask to teleport to you"},
            {"tpahere", "ENDER_EYE", "Accept TPAHERE requests", "Others can ask you to come to them"},
            {"coords", "FILLED_MAP", "Coordinates", "Show your XYZ above the hotbar"},
            {"sidebar", "OAK_SIGN", "Dashboard", "Show the dashboard on the right"},
            {"jobbar", "IRON_PICKAXE", "Job earnings", "Show money earned from jobs"},
            {"pay", "GOLD_NUGGET", "Accept payments", "Other players can /pay you"},
            {"fps", "REDSTONE_LAMP", "FPS Boost", "Lower render distance and hide the HUD for more FPS"}
    };

    private final SkillSMP pl;

    public MenusPlus(SkillSMP pl) { this.pl = pl; }

    private Menus mm() { return pl.menus; }

    /* ======================================================= player settings */
    public void settings(Player p) {
        UUID u = p.getUniqueId();
        Menu m = new Menu(Util.c(mm().title("My Settings")), 3);
        m.set(4, mm().btn(Material.REPEATER, "&b&lMy settings", "&7Switch things on or off.", "&7Everything is ON at the start."));
        int start = 9 + (9 - PREFS.length) / 2;
        for (int i = 0; i < PREFS.length; i++) {
            String key = PREFS[i][0];
            boolean on = pl.prefs.raw(u, key);
            boolean open = pl.prefs.available(key);
            List<String> lore = new ArrayList<>();
            lore.add("&7" + PREFS[i][3]);
            lore.add("");
            lore.add(open ? "&eClick to turn " + (on ? "OFF" : "ON") : "&cLocked by an admin");
            m.set(start + i, Util.item(Util.mat(PREFS[i][1], Material.PAPER),
                    (on ? "&a" : "&c") + PREFS[i][2] + " &8- " + (on ? "ON" : "OFF"), lore, 1), (w, t) -> {
                if (!pl.prefs.available(key)) return;
                pl.prefs.toggle(w, key);
                settings(w);
            });
        }
        m.set(18, mm().btn(Material.ARROW, "&cBack"), (w, t) -> mm().main(w));
        m.fill(mm().filler());
        m.open(p);
    }

    /* ======================================================= teams */
    public void teams(Player p) {
        Teams.Team t = pl.teams.of(p.getUniqueId());
        if (t == null) noTeam(p); else teamMenu(p, t.id);
    }

    private void noTeam(Player p) {
        double cost = pl.getConfig().getDouble("teams.create-cost", 500);
        String invite = pl.teams.pendingInvite(p.getUniqueId());
        Menu m = new Menu(Util.c(mm().title("Teams")), 3);
        m.set(4, mm().btn(Material.SHIELD, "&b&lTeams", "&7Play together: team chat, team home,", "&7shared bank and no friendly fire."));
        m.set(10, mm().btn(Material.EMERALD, "&a&lCreate a team", "&7Cost: &f" + pl.cur(cost), "&7Name: 3-12 letters or numbers"),
                (w, t) -> pl.ask(w, "Team name (3-12 letters or numbers)", s -> {
                    pl.teams.create(w, s);
                    teams(w);
                }));
        if (invite != null) {
            m.set(12, mm().btn(Material.LIME_CONCRETE, "&a&lAccept invite", "&7Join the team &f" + invite), (w, t) -> {
                pl.teams.accept(w);
                teams(w);
            });
            m.set(13, mm().btn(Material.RED_CONCRETE, "&c&lDeny invite"), (w, t) -> {
                pl.teams.deny(w);
                teams(w);
            });
        }
        m.set(16, mm().btn(Material.NETHER_STAR, "&6Top teams", "&7Teams with the most kills"), (w, t) -> topTeams(w));
        m.set(18, mm().btn(Material.ARROW, "&cBack"), (w, t) -> mm().main(w));
        m.fill(mm().filler());
        m.open(p);
    }

    private void teamMenu(Player p, String id) {
        Teams.Team tm = pl.teams.get(id);
        if (tm == null) {
            noTeam(p);
            return;
        }
        UUID u = p.getUniqueId();
        boolean leader = tm.leader.equals(u);
        Menu m = new Menu(Util.c(mm().title("Team &8\u00bb &b" + tm.name)), 4);
        m.set(4, Util.item(Material.SHIELD, "&b&l" + tm.name, List.of("&7Leader: &f" + pl.data.name(tm.leader),
                "&7Members: &f" + tm.members.size() + "&7/&f" + pl.teams.max(), "&7Kills: &c" + pl.teams.kills(tm),
                "&7Bank: &6" + pl.cur(tm.bank), "&7Friendly fire: " + (tm.ff ? "&cON" : "&aOFF")), 1));
        m.set(10, mm().btn(Material.PLAYER_HEAD, "&e&lMembers", "&7See everybody in the team"), (w, c) -> members(w, tm.id));
        m.set(11, mm().btn(Material.ENDER_PEARL, "&b&lTeam home", tm.home == null ? "&cNot set yet" : "&7Click to teleport"), (w, c) -> {
            w.closeInventory();
            pl.teams.home(w);
        });
        m.set(12, mm().btn(Material.RED_BED, "&aSet team home", leader ? "&7Sets it to where you stand" : "&8Leader only"), (w, c) -> {
            pl.teams.setHome(w);
            teamMenu(w, tm.id);
        });
        boolean chat = pl.teams.chatting(u);
        m.set(13, mm().btn(Material.WRITABLE_BOOK, "&bTeam chat: &f" + (chat ? "ON" : "OFF"),
                "&7When ON everything you type", "&7goes only to your team."), (w, c) -> {
            pl.teams.toggleChat(w);
            teamMenu(w, tm.id);
        });
        m.set(14, mm().btn(Material.IRON_SWORD, "&cFriendly fire: &f" + (tm.ff ? "ON" : "OFF"),
                leader ? "&7Click to switch" : "&8Leader only"), (w, c) -> {
            pl.teams.toggleFf(w);
            teamMenu(w, tm.id);
        });
        m.set(15, mm().btn(Material.NAME_TAG, "&a&lInvite a player", leader ? "&7Pick an online player" : "&8Leader only"), (w, c) -> {
            if (!tm.leader.equals(w.getUniqueId())) {
                pl.msg(w, "team-not-leader");
                return;
            }
            mm().pickPlayer(w, mm().title("Invite to your team"), target -> {
                pl.teams.invite(w, target);
                teamMenu(w, tm.id);
            }, () -> teamMenu(w, tm.id));
        });
        m.set(19, mm().btn(Material.GOLD_NUGGET, "&6Deposit money", "&7Add money to the team bank"), (w, c) ->
                mm().askNum(w, "Amount to deposit", d -> {
                    pl.teams.deposit(w, d);
                    teamMenu(w, tm.id);
                }));
        m.set(20, mm().btn(Material.GOLD_INGOT, "&6Withdraw money", leader ? "&7Take money from the bank" : "&8Leader only"), (w, c) ->
                mm().askNum(w, "Amount to withdraw", d -> {
                    pl.teams.withdraw(w, d);
                    teamMenu(w, tm.id);
                }));
        m.set(22, mm().btn(Material.NETHER_STAR, "&6Top teams"), (w, c) -> topTeams(w));
        m.set(24, mm().btn(Material.BARRIER, "&cLeave team"), (w, c) -> mm().confirm(w, "&cLeave " + tm.name + "?",
                mm().btn(Material.PAPER, "&f" + tm.name), () -> pl.teams.leave(w), () -> teamMenu(w, tm.id)));
        m.set(25, mm().btn(Material.TNT, "&4Disband team", leader ? "&7Deletes the team" : "&8Leader only"), (w, c) -> {
            if (!tm.leader.equals(w.getUniqueId())) {
                pl.msg(w, "team-not-leader");
                return;
            }
            mm().confirm(w, "&4Disband " + tm.name + "?", mm().btn(Material.PAPER, "&f" + tm.name),
                    () -> pl.teams.disband(w), () -> teamMenu(w, tm.id));
        });
        m.set(31, mm().btn(Material.ARROW, "&cBack"), (w, c) -> mm().main(w));
        m.fill(mm().filler());
        m.open(p);
    }

    private void members(Player p, String id) {
        Teams.Team tm = pl.teams.get(id);
        if (tm == null) {
            noTeam(p);
            return;
        }
        boolean leader = tm.leader.equals(p.getUniqueId());
        List<Menus.Entry> list = new ArrayList<>();
        for (UUID u : tm.members) {
            boolean isLeader = u.equals(tm.leader);
            boolean online = Bukkit.getPlayer(u) != null;
            list.add(new Menus.Entry(u.toString(), mm().head(Bukkit.getOfflinePlayer(u), "&b" + pl.data.name(u),
                    isLeader ? "&6Leader" : "&7Member", online ? "&aOnline" : "&8Offline",
                    "&7Kills: &c" + pl.data.kills(u),
                    leader && !isLeader ? "&cClick to kick" : "")));
        }
        mm().pick(p, mm().title("Members"), list, 0, e -> {
            UUID target = UUID.fromString(e.id());
            if (!leader || target.equals(tm.leader)) return;
            mm().confirm(p, "&cKick " + pl.data.name(target) + "?", e.icon(), () -> {
                pl.teams.kick(p, target);
                members(p, tm.id);
            }, () -> members(p, tm.id));
        }, () -> teamMenu(p, tm.id), null);
    }

    private void topTeams(Player p) {
        List<Teams.Team> sorted = new ArrayList<>(pl.teams.all());
        sorted.sort((a, b) -> Integer.compare(pl.teams.kills(b), pl.teams.kills(a)));
        List<Menus.Entry> list = new ArrayList<>();
        int rank = 1;
        for (Teams.Team t : sorted) {
            list.add(new Menus.Entry(t.id, Util.item(Material.SHIELD, "&e#" + rank + " &b" + t.name,
                    List.of("&7Leader: &f" + pl.data.name(t.leader), "&7Members: &f" + t.members.size(),
                            "&7Kills: &c" + pl.teams.kills(t), "&7Bank: &6" + pl.cur(t.bank)), 1)));
            rank++;
        }
        mm().pick(p, mm().title("Top teams"), list, 0, e -> { }, () -> teams(p), null);
    }

    /* ======================================================= shard shop */
    public void shards(Player p) {
        List<Menus.Entry> list = new ArrayList<>();
        ConfigurationSection items = pl.shards.items();
        if (items != null) {
            for (String id : items.getKeys(false)) {
                ConfigurationSection s = items.getConfigurationSection(id);
                if (s == null) continue;
                ItemStack icon = pl.shards.icon(s);
                Util.addLore(icon, "", "&7Price: " + pl.shards.text(s.getLong("price", 0)), "", "&eClick to buy");
                list.add(new Menus.Entry(id, icon));
            }
        }
        long have = pl.data.shards(p.getUniqueId());
        mm().pick(p, mm().title("Shard Shop &8- " + pl.shards.text(have)), list, 0, e -> {
            ConfigurationSection s = pl.shardsCfg.getConfigurationSection("items." + e.id());
            if (s == null) return;
            mm().confirm(p, "&bBuy for " + Util.money(s.getLong("price", 0)) + " shards?", e.icon(), () -> {
                pl.shards.buy(p, e.id());
                shards(p);
            }, () -> shards(p));
        }, () -> mm().main(p), m -> {
            int nav = m.size() - 9;
            m.set(nav + 2, mm().btn(Material.AMETHYST_SHARD, "&b&lYour shards", "&7You have: " + pl.shards.text(have)));
            m.set(nav + 4, mm().btn(Material.BEACON, "&aAFK zone", "&7Stand in the AFK zone and earn", "&7" + pl.getConfig().getInt("shards.afk.amount", 2)
                    + " shards every minute", "", "&eClick to teleport"), (w, c) -> {
                w.closeInventory();
                pl.shards.afkTeleport(w);
            });
            m.set(nav + 6, mm().btn(Material.BOOK, "&eHow to earn shards", "&7AFK zone, playing, kills,", "&7arena kills, daily reward and", "&7job level ups."));
        });
    }

    /* ======================================================= arena */
    public void arena(Player p) {
        UUID u = p.getUniqueId();
        boolean in = pl.arena.isIn(p);
        Menu m = new Menu(Util.c(mm().title("PvP Arena")), 3);
        m.set(4, mm().btn(Material.IRON_SWORD, "&6&lPvP Arena", "&7Players inside: &f" + pl.arena.count(),
                "&7Your arena kills: &c" + pl.data.num(u, "arena-kills"), "&7Your arena deaths: &f" + pl.data.num(u, "arena-deaths"),
                "&7Kill streak: &e" + pl.data.num(u, "streak") + " &8(best " + pl.data.num(u, "best-streak") + ")"));
        m.set(11, in ? mm().btn(Material.RED_CONCRETE, "&c&lLEAVE ARENA", "&7You get your own items back")
                : mm().btn(Material.LIME_CONCRETE, "&a&lJOIN ARENA", "&7Your items are saved safely", "&7You fight with the arena kit"), (w, c) -> {
            w.closeInventory();
            if (pl.arena.isIn(w)) pl.arena.leave(w, false); else pl.arena.join(w);
        });
        m.set(13, mm().btn(Material.NETHER_STAR, "&6Arena leaderboard", "&7Top arena fighters"), (w, c) -> mm().topList(w, "arena-kills"));
        m.set(15, mm().btn(Material.BOOK, "&eRules", "&7No block breaking, no item drops.", "&7You keep nothing from the arena:", "&7your own items come back when you leave.",
                "&7Rewards: &6" + pl.cur(pl.getConfig().getDouble("arena.kill-reward", 250)) + " &7+ &b"
                        + pl.getConfig().getLong("arena.shard-reward", 2) + " shards &7per kill"));
        m.set(18, mm().btn(Material.ARROW, "&cBack"), (w, c) -> mm().main(w));
        m.fill(mm().filler());
        m.open(p);
    }

    /* ======================================================= admin: shards */
    private List<Menus.Entry> shardEntries() {
        List<Menus.Entry> list = new ArrayList<>();
        ConfigurationSection items = pl.shards.items();
        if (items == null) return list;
        for (String id : items.getKeys(false)) {
            ConfigurationSection s = items.getConfigurationSection(id);
            if (s == null) continue;
            ItemStack icon = pl.shards.icon(s);
            Util.addLore(icon, "", "&7Price: " + pl.shards.text(s.getLong("price", 0)), "&8id: " + id);
            list.add(new Menus.Entry(id, icon));
        }
        return list;
    }

    public void adminShards(Player p) {
        if (!mm().adm(p)) return;
        Menu m = new Menu(Util.c(mm().title("Shards")), 3);
        m.set(10, mm().btn(Material.CHEST, "&aAdd item (in hand)", "&7Hold the item first"), (w, t) -> {
            ItemStack hand = w.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                pl.msg(w, "hold-item");
                return;
            }
            ItemStack copy = hand.clone();
            mm().askNum(w, "Price in shards", price -> {
                String b = "items.i" + System.currentTimeMillis();
                pl.shardsCfg.set(b + ".type", "stack");
                pl.shardsCfg.set(b + ".stack", copy);
                pl.shardsCfg.set(b + ".price", Math.round(price));
                pl.saveShards();
                pl.msg(w, "saved");
                adminShards(w);
            });
        });
        m.set(11, mm().btn(Material.SPAWNER, "&aAdd spawner", "&7Type the mob name, example ZOMBIE"), (w, t) ->
                pl.ask(w, "Mob type for the spawner (example ZOMBIE, IRON_GOLEM)", mob -> mm().askNum(w, "Price in shards", price -> {
                    String type = mob.toUpperCase(Locale.ROOT).replace(' ', '_');
                    String b = "items.spawner_" + type.toLowerCase(Locale.ROOT);
                    pl.shardsCfg.set(b + ".type", "spawner");
                    pl.shardsCfg.set(b + ".entity", type);
                    pl.shardsCfg.set(b + ".price", Math.round(price));
                    pl.saveShards();
                    pl.msg(w, "saved");
                    adminShards(w);
                })));
        m.set(12, mm().btn(Material.TRIPWIRE_HOOK, "&aAdd crate key", "&7Pick a crate, amount and price"), (w, t) ->
                mm().pickCrate(w, crate -> mm().askNum(w, "How many keys?", amount -> mm().askNum(w, "Price in shards", price -> {
                    int n = Math.max(1, (int) Math.round(amount));
                    String b = "items.key_" + crate + "_" + n;
                    pl.shardsCfg.set(b + ".type", "keys");
                    pl.shardsCfg.set(b + ".crate", crate);
                    pl.shardsCfg.set(b + ".amount", n);
                    pl.shardsCfg.set(b + ".price", Math.round(price));
                    pl.shardsCfg.set(b + ".icon", "TRIPWIRE_HOOK");
                    pl.shardsCfg.set(b + ".name", "&e" + n + "x " + crate + " key");
                    pl.saveShards();
                    pl.msg(w, "saved");
                    adminShards(w);
                })), () -> adminShards(w)));
        m.set(13, mm().btn(Material.GOLD_INGOT, "&aAdd money pack", "&7Shards for money"), (w, t) ->
                mm().askNum(w, "Money amount", amount -> mm().askNum(w, "Price in shards", price -> {
                    String b = "items.money_" + Math.round(amount);
                    pl.shardsCfg.set(b + ".type", "money");
                    pl.shardsCfg.set(b + ".amount", amount);
                    pl.shardsCfg.set(b + ".price", Math.round(price));
                    pl.shardsCfg.set(b + ".icon", "GOLD_INGOT");
                    pl.shardsCfg.set(b + ".name", "&6" + pl.cur(amount));
                    pl.saveShards();
                    pl.msg(w, "saved");
                    adminShards(w);
                })));
        m.set(14, mm().btn(Material.COMPARATOR, "&eEdit price", "&7Pick an item, set a new price"), (w, t) ->
                mm().pick(w, mm().title("Edit price"), shardEntries(), 0, e -> mm().askNum(w, "New price in shards", price -> {
                    pl.shardsCfg.set("items." + e.id() + ".price", Math.round(price));
                    pl.saveShards();
                    pl.msg(w, "saved");
                    adminShards(w);
                }), () -> adminShards(w), null));
        m.set(15, mm().btn(Material.REDSTONE, "&cRemove item"), (w, t) ->
                mm().pick(w, mm().title("Remove item"), shardEntries(), 0, e -> mm().confirm(w, "&cRemove this item?", e.icon(), () -> {
                    pl.shardsCfg.set("items." + e.id(), null);
                    pl.saveShards();
                    pl.msg(w, "saved");
                    adminShards(w);
                }, () -> adminShards(w)), () -> adminShards(w), null));
        m.set(16, mm().btn(Material.AMETHYST_SHARD, "&bGive shards", "&7Pick a player and an amount"), (w, t) ->
                mm().pickPlayer(w, mm().title("Give shards to..."), target -> mm().askNum(w, "How many shards for " + target.getName() + "?", amount -> {
                    pl.data.addShards(target.getUniqueId(), Math.round(amount));
                    pl.msg(w, "shards-given", "%amount%", String.valueOf(Math.round(amount)), "%player%", target.getName());
                    adminShards(w);
                }), () -> adminShards(w)));
        m.set(19, mm().btn(Material.BARRIER, "&cTake shards", "&7Pick a player and an amount"), (w, t) ->
                mm().pickPlayer(w, mm().title("Take shards from..."), target -> mm().askNum(w, "How many shards to take from " + target.getName() + "?", amount -> {
                    pl.data.setShards(target.getUniqueId(), Math.max(0, pl.data.shards(target.getUniqueId()) - Math.round(amount)));
                    pl.msg(w, "saved");
                    adminShards(w);
                }), () -> adminShards(w)));
        m.set(20, mm().btn(Material.BEACON, "&aSet AFK zone here", "&7Players standing near here", "&7earn shards every minute"), (w, t) -> {
            if (!mm().adm(w)) return;
            pl.data.setAfk(w.getLocation());
            pl.msg(w, "afk-set");
        });
        m.set(22, mm().btn(Material.ARROW, "&cBack"), (w, t) -> mm().admin(w));
        m.fill(mm().filler());
        m.open(p);
    }

    /* ======================================================= admin: arena */
    public void adminArena(Player p) {
        if (!mm().adm(p)) return;
        int spawns = pl.data.arenaSpawns().size();
        Menu m = new Menu(Util.c(mm().title("PvP Arena")), 3);
        m.set(4, mm().btn(Material.IRON_SWORD, "&6&lArena", "&7Enabled: &f" + pl.getConfig().getBoolean("arena.enabled", true),
                "&7Spawn points: &f" + spawns, "&7Kit: &f" + pl.getConfig().getString("arena.kit", "warrior"),
                "&7Players inside: &f" + pl.arena.count()));
        m.set(10, mm().btn(Material.LIME_DYE, "&aAdd spawn point here", "&7Players spawn at a random point"), (w, t) -> {
            if (!mm().adm(w)) return;
            pl.data.addArenaSpawn(w.getLocation());
            pl.msg(w, "arena-spawn-added", "%count%", String.valueOf(pl.data.arenaSpawns().size()));
            adminArena(w);
        });
        m.set(11, mm().btn(Material.TNT, "&cClear spawn points"), (w, t) -> mm().confirm(w, "&cDelete all arena spawn points?",
                mm().btn(Material.PAPER, "&f" + spawns + " spawn points"), () -> {
                    pl.data.clearArenaSpawns();
                    pl.msg(w, "arena-spawns-cleared");
                    adminArena(w);
                }, () -> adminArena(w)));
        m.set(12, mm().btn(Material.CHEST, "&eSet arena kit", "&7Pick a kit from kits.yml"), (w, t) ->
                mm().pickKit(w, id -> {
                    pl.getConfig().set("arena.kit", id);
                    pl.saveConfig();
                    pl.msg(w, "saved");
                    adminArena(w);
                }, () -> adminArena(w)));
        m.set(13, mm().btn(Material.REPEATER, "&bArena: &f" + (pl.getConfig().getBoolean("arena.enabled", true) ? "ON" : "OFF"),
                "&7Click to toggle"), (w, t) -> {
            if (!mm().adm(w)) return;
            pl.getConfig().set("arena.enabled", !pl.getConfig().getBoolean("arena.enabled", true));
            pl.saveConfig();
            adminArena(w);
        });
        m.set(14, mm().btn(Material.BARRIER, "&cSend everybody out", "&7Everyone gets their items back"), (w, t) -> {
            if (!mm().adm(w)) return;
            pl.arena.evacuate();
            adminArena(w);
        });
        m.set(22, mm().btn(Material.ARROW, "&cBack"), (w, t) -> mm().admin(w));
        m.fill(mm().filler());
        m.open(p);
    }

    /* ======================================================= admin: player settings */
    public void adminPrefs(Player p) {
        if (!mm().adm(p)) return;
        Menu m = new Menu(Util.c(mm().title("Player settings control")), 4);
        m.set(4, mm().btn(Material.REPEATER, "&b&lPlayer settings", "&7Top row: can players change it?", "&7Bottom row: value at the start"));
        int start = 9 + (9 - PREFS.length) / 2;
        for (int i = 0; i < PREFS.length; i++) {
            String key = PREFS[i][0];
            boolean open = pl.prefs.available(key);
            boolean def = pl.prefs.def(key);
            m.set(start + i, mm().btn(open ? Material.LIME_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE,
                    (open ? "&a" : "&c") + PREFS[i][2], "&7Players can change it: " + (open ? "&aYES" : "&cNO (locked)"), "&eClick to switch"), (w, t) -> {
                if (!mm().adm(w)) return;
                pl.getConfig().set("player-settings." + key + ".available", !pl.prefs.available(key));
                pl.saveConfig();
                applyAll();
                adminPrefs(w);
            });
            m.set(start + 9 + i, mm().btn(def ? Material.LIME_DYE : Material.GRAY_DYE,
                    (def ? "&a" : "&7") + PREFS[i][2] + " &8- start " + (def ? "ON" : "OFF"), "&eClick to switch the start value"), (w, t) -> {
                if (!mm().adm(w)) return;
                pl.getConfig().set("player-settings." + key + ".default", !pl.prefs.def(key));
                pl.saveConfig();
                applyAll();
                adminPrefs(w);
            });
        }
        m.set(31, mm().btn(Material.ARROW, "&cBack"), (w, t) -> mm().admin(w));
        m.fill(mm().filler());
        m.open(p);
    }

    private void applyAll() {
        for (Player o : Bukkit.getOnlinePlayers()) pl.prefs.apply(o);
    }

    /* ======================================================= admin: teams */
    public void adminTeams(Player p) {
        if (!mm().adm(p)) return;
        List<Menus.Entry> list = new ArrayList<>();
        for (Teams.Team t : pl.teams.all()) {
            list.add(new Menus.Entry(t.id, Util.item(Material.SHIELD, "&b" + t.name, List.of("&7Leader: &f" + pl.data.name(t.leader),
                    "&7Members: &f" + t.members.size(), "&7Kills: &c" + pl.teams.kills(t), "", "&cClick to disband"), 1)));
        }
        mm().pick(p, mm().title("Teams"), list, 0, e -> mm().confirm(p, "&cDisband team " + e.id() + "?",
                e.icon(), () -> {
                    pl.teams.forceDisband(e.id());
                    adminTeams(p);
                }, () -> adminTeams(p)), () -> mm().admin(p), null);
    }

    /* ======================================================= daily missions */
    public void missions(Player p) {
        UUID u = p.getUniqueId();
        List<Menus.Entry> list = new ArrayList<>();
        for (Missions.Mission m : pl.missions.all().values()) {
            double prog = pl.missions.progress(u, m);
            long wait = pl.missions.waitLeft(u, m);
            boolean done = wait == 0 && prog >= m.amount();
            List<String> lore = new ArrayList<>();
            lore.add("&7Goal: &f" + (long) m.amount());
            if (wait > 0) {
                lore.add("&a\u2714 Claimed");
                lore.add("&7Back in &f" + Util.duration(wait));
            } else {
                lore.add(Util.bar(prog / m.amount(), 12) + " &8" + (long) prog + "/" + (long) m.amount());
                lore.add(done ? "&a&lREADY! &eClick to claim" : "&7Keep going...");
            }
            lore.add("");
            lore.add("&7Rewards:");
            lore.addAll(pl.missions.rewardLines(m));
            list.add(new Menus.Entry(m.id(), Util.item(m.icon(), m.name(), lore, 1)));
        }
        mm().pick(p, mm().title("Daily Missions"), list, 0, e -> {
            pl.missions.claim(p, e.id());
            missions(p);
        }, () -> mm().hub(p, "rewards"), null);
    }

    /* ======================================================= events */
    public void events(Player p) {
        String act = pl.events.active();
        Menu m = new Menu(Util.c(mm().title("Events")), 3);
        m.set(13, mm().btn(Material.FIREWORK_ROCKET, act.isEmpty() ? "&7No event right now" : "&6&lEVENT: &f" + Util.pretty(act),
                act.isEmpty() ? "&7Events start by themselves," : "&7Time left: &f" + Util.duration(pl.events.left()),
                act.isEmpty() ? "&7keep an eye on the chat!" : "&7Job pay: &ax" + pl.events.jobsMult() + "  &7Shards: &bx" + pl.events.shardsMult()));
        m.set(18, mm().btn(Material.ARROW, "&c\u2190 Back"), (w, t) -> mm().hub(w, "rewards"));
        m.fill(mm().filler());
        m.open(p);
    }

    /* ======================================================= ranks */
    public void rank(Player p) {
        String mine = pl.ranks.of(p);
        List<Menus.Entry> list = new ArrayList<>();
        for (String id : pl.ranks.ids()) {
            var s = pl.getConfig().getConfigurationSection("ranks.list." + id);
            boolean manual = s != null && s.getBoolean("manual", false);
            list.add(new Menus.Entry(id, Util.item(Material.NAME_TAG, pl.ranks.prefix(id) + " &f" + pl.ranks.name(id),
                    List.of(id.equals(mine) ? "&a\u2714 Your rank" : manual ? "&7Given by the staff"
                            : "&7Needs &6" + pl.cur(s == null ? 0 : s.getDouble("money", 0)), ""), 1)));
        }
        mm().pick(p, mm().title("Ranks"), list, 0, e -> { }, () -> mm().hub(p, "profile"), null);
    }

    /* ======================================================= visual fx */
    private void fxToggle(Menu m, Player p, int slot, String key, Material icon, String title, String... desc) {
        UUID u = p.getUniqueId();
        boolean on = pl.visuals.on(u, key);
        List<String> lore = new ArrayList<>(List.of(desc));
        lore.add("");
        lore.add("&eClick to turn " + (on ? "OFF" : "ON"));
        m.set(slot, Util.item(icon, (on ? "&a" : "&c") + title + " &8- " + (on ? "ON" : "OFF"), lore, 1), (w, c) -> {
            pl.visuals.toggle(u, key);
            pl.visuals.apply(w);
            visuals(w);
        });
    }

    public void visuals(Player p) {
        UUID u = p.getUniqueId();
        Visuals v = pl.visuals;
        int lvl = v.level(u);
        Menu m = new Menu(Util.c(mm().title("Visual FX")), 3);
        m.set(4, mm().btn(Material.SPYGLASS, "&d&lVisual FX", "&7A light, phone-friendly look:", "&7stars, aurora, golden sky, End magic.",
                "&8Turns itself off when the server lags."));
        Material[] icons = {Material.BARRIER, Material.GLOWSTONE_DUST, Material.GLOWSTONE, Material.BEACON};
        m.set(10, mm().btn(icons[lvl], "&b&lQuality: &f" + Visuals.LEVELS[lvl], "&7OFF - LITE - BALANCED - ULTRA",
                "&7LITE is best for phones", "", "&eClick to change"), (w, c) -> {
            v.setLevel(u, (v.level(u) + 1) % 4);
            v.apply(w);
            visuals(w);
        });
        fxToggle(m, p, 11, "stars", Material.NETHER_STAR, "Twinkling stars", "&7Night sky sparkles");
        fxToggle(m, p, 12, "aurora", Material.EMERALD, "Aurora", "&7Green and purple lights at night");
        m.set(13, mm().btn(Material.CLOCK, "&e&lSky mood: &f" + Visuals.MOODS[v.mood(u)], "&7Default - Sunrise - Sunset -", "&7Midnight - Noon", "", "&eClick to change"), (w, c) -> {
            v.setMood(u, v.mood(u) + 1);
            v.apply(w);
            visuals(w);
        });
        m.set(14, mm().btn(Material.WATER_BUCKET, "&b&lWeather: &f" + Visuals.WEATHER[v.weather(u)], "&7Default - Always clear - Soft rain", "", "&eClick to change"), (w, c) -> {
            v.setWeather(u, v.weather(u) + 1);
            v.apply(w);
            visuals(w);
        });
        fxToggle(m, p, 15, "bright", Material.LANTERN, "Brightness", "&7See everything clearly, caves and Nether");
        fxToggle(m, p, 16, "end", Material.ENDER_EYE, "End magic", "&7End sparkles + the black hole");
        m.set(19, mm().btn(Material.PAINTING, "&6&lTexture pack", "&7Custom sun, moon, clouds, rain", "", "&eClick to get it"), (w, c) -> {
            w.closeInventory();
            if (!pl.visuals.sendPack(w)) pl.msg(w, "pack-missing");
        });
        m.set(18, mm().btn(Material.ARROW, "&c\u2190 Back"), (w, c) -> mm().hub(w, "profile"));
        m.fill(mm().filler());
        m.open(p);
    }
}
