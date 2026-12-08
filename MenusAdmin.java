package dev.skillsmp;

import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;

/** The new admin panel: 6 categories, theme / server name / announcement studio / events / lag timer / config editor. */
public final class MenusAdmin {
    private record Btn(Material mat, String name, String[] lore, Consumer<Player> act) {}

    /** name, color code, gradient colors, menu glass */
    private static final String[][] THEMES = {
            {"Blue", "&9", "", "BLUE_STAINED_GLASS_PANE"},
            {"Purple", "&5", "", "PURPLE_STAINED_GLASS_PANE"},
            {"Green", "&a", "", "LIME_STAINED_GLASS_PANE"},
            {"Aqua", "&b", "", "CYAN_STAINED_GLASS_PANE"},
            {"Gold", "&6", "", "ORANGE_STAINED_GLASS_PANE"},
            {"Red", "&c", "", "RED_STAINED_GLASS_PANE"},
            {"Pink", "&d", "", "PINK_STAINED_GLASS_PANE"},
            {"Purple to Blue", "&9", "#9b5de5,#00bbf9", "PURPLE_STAINED_GLASS_PANE"},
            {"Green to Aqua", "&a", "#38ef7d,#00c6ff", "LIME_STAINED_GLASS_PANE"},
            {"Sunset", "&6", "#ff512f,#f09819,#dd2476", "ORANGE_STAINED_GLASS_PANE"},
            {"Fire", "&c", "#f12711,#f5af19", "RED_STAINED_GLASS_PANE"},
            {"Ocean", "&b", "#2193b0,#6dd5ed", "LIGHT_BLUE_STAINED_GLASS_PANE"},
            {"Royal", "&5", "#7f00ff,#e100ff", "MAGENTA_STAINED_GLASS_PANE"},
            {"Rainbow", "&d", "#ff0000,#ffa500,#ffff00,#00ff00,#00bfff,#8a2be2", "WHITE_STAINED_GLASS_PANE"}
    };

    private final SkillSMP pl;

    public MenusAdmin(SkillSMP pl) { this.pl = pl; }

    private Menus mm() { return pl.menus; }

    private static Btn b(Material m, String name, Consumer<Player> act, String... lore) { return new Btn(m, name, lore, act); }

    /* ======================================================= generic layout */
    private void grid(Player p, String ttl, List<Btn> btns, Runnable back) {
        Menu m = new Menu(Util.c(mm().title(ttl)), 3);
        m.guardMs = 350L;
        int first = Math.min(7, btns.size());
        place(m, btns.subList(0, first), 9);
        if (btns.size() > first) place(m, btns.subList(first, Math.min(btns.size(), first + 7)), 18);
        m.set(18, mm().btn(Material.ARROW, "&c\u2190 Back"), (w, t) -> back.run());
        m.fill(mm().filler());
        m.open(p);
    }

    private void place(Menu m, List<Btn> bs, int base) {
        int start = base + 1 + (7 - bs.size()) / 2;
        for (int i = 0; i < bs.size(); i++) {
            Btn x = bs.get(i);
            m.set(start + i, Util.item(x.mat(), x.name(), Arrays.asList(x.lore()), 1), (w, t) -> {
                if (mm().adm(w)) x.act().accept(w);
            });
        }
    }

    /* ======================================================= hubs */
    public void hub(Player p) {
        grid(p, "Admin Panel", List.of(
                b(Material.PLAYER_HEAD, "&b&lPlayers", this::playersHub, "&7Inventory, ender chest, ranks,", "&7tools, staff, teams"),
                b(Material.GOLD_INGOT, "&6&lEconomy", this::economyHub, "&7Money, shop, shards, jobs"),
                b(Material.CHEST, "&e&lContent", this::contentHub, "&7Kits, crates, warps, welcome"),
                b(Material.CLOCK, "&a&lServer", this::serverHub, "&7Events, announcements, lag timer,", "&7health, reload"),
                b(Material.PAINTING, "&d&lCustomize", this::customizeHub, "&7Server name, theme, menus,", "&7messages, every setting"),
                b(Material.IRON_SWORD, "&c&lPvP & Bosses", this::pvpHub, "&7Arena, PvP rules, boss fights")),
                () -> mm().main(p));
    }

    private void playersHub(Player p) {
        grid(p, "Players", List.of(
                b(Material.PLAYER_HEAD, "&b&lPlayer tools", w -> mm().adminPlayers(w), "&7Heal, gamemode, fly, kick..."),
                b(Material.CHEST, "&e&lSee inventory", w -> invPick(w, false), "&7Open an online player's", "&7inventory (you can edit it)"),
                b(Material.ENDER_CHEST, "&5&lSee ender chest", w -> invPick(w, true), "&7Open an online player's", "&7ender chest (you can edit it)"),
                b(Material.NAME_TAG, "&6&lRanks", this::ranks, "&7Give a rank to a player"),
                b(Material.NETHERITE_HELMET, "&c&lStaff", w -> mm().adminStaff(w), "&7Add / remove admins"),
                b(Material.SHIELD, "&b&lTeams", w -> pl.plus.adminTeams(w), "&7See and disband teams"),
                b(Material.WRITABLE_BOOK, "&e&lReset missions", this::resetMissions, "&7Start a player's missions again")),
                () -> hub(p));
    }

    private void economyHub(Player p) {
        grid(p, "Economy", List.of(
                b(Material.GOLD_INGOT, "&6&lMoney", w -> mm().adminEconomy(w), "&7Give / take / set money"),
                b(Material.EMERALD, "&a&lShop editor", w -> mm().adminShop(w), "&7Categories and items"),
                b(Material.AMETHYST_SHARD, "&d&lShards", w -> pl.plus.adminShards(w), "&7Shard shop, give shards, AFK zone"),
                b(Material.IRON_PICKAXE, "&6&lJobs settings", w -> config(w, "jobs"), "&7Pay, levels, multiplier"),
                b(Material.PAPER, "&e&lEconomy settings", w -> config(w, "economy"), "&7Start money, tax, limits"),
                b(Material.SUNFLOWER, "&e&lDaily & bounty", w -> config(w, "daily"), "&7Daily reward settings")),
                () -> hub(p));
    }

    private void contentHub(Player p) {
        grid(p, "Content", List.of(
                b(Material.CHEST, "&e&lKits editor", w -> mm().adminKits(w), "&7Create kits (OP kits are ready)"),
                b(Material.ENDER_CHEST, "&d&lCrates editor", w -> mm().adminCrates(w), "&7Rewards, % chances, keys"),
                b(Material.FILLED_MAP, "&b&lWarps & spawn", w -> mm().adminWarps(w), "&7Create / delete warps"),
                b(Material.CAKE, "&a&lWelcome", w -> config(w, "welcome"), "&7First join, welcome back,", "&7join / quit messages"),
                b(Material.BOOK, "&e&lMissions", w -> config(w, "missions"), "&7Cooldown (rewards are in missions.yml)")),
                () -> hub(p));
    }

    private void serverHub(Player p) {
        grid(p, "Server", List.of(
                b(Material.COMPARATOR, "&b&lQuick settings", w -> mm().adminSettings(w), "&7The most used settings"),
                b(Material.FIREWORK_ROCKET, "&6&lEvents", this::eventsAdmin, "&7Start double pay, airdrop, boss"),
                b(Material.BELL, "&d&lAnnouncements", this::announceStudio, "&7Cool purple / blue / green text"),
                b(Material.HOPPER, "&c&lLag clear timer", this::lagMenu, "&7Every 5 to 30 minutes"),
                b(Material.CLOCK, "&a&lServer tools", w -> mm().adminServer(w), "&7Time, weather, sidebar"),
                b(Material.REPEATER, "&b&lPlayer settings", w -> pl.plus.adminPrefs(w), "&7Lock player toggles"),
                b(Material.EXPERIENCE_BOTTLE, "&a&lServer health", w -> {
                    w.closeInventory();
                    pl.optimizer.sendStats(w);
                }, "&7TPS, tick time, memory"),
                b(Material.REDSTONE, "&7&lReload files", w -> {
                    pl.reloadAll();
                    w.closeInventory();
                    pl.msg(w, "reloaded");
                }, "&7config, shop, kits, crates, jobs..."),
                b(Material.WRITABLE_BOOK, "&e&lBroadcast", w -> pl.ask(w, "Message to broadcast", s -> pl.extras.announce("chat", "purple", s)),
                        "&7Send a message to everyone")),
                () -> hub(p));
    }

    private void customizeHub(Player p) {
        grid(p, "Customize", List.of(
                b(Material.NAME_TAG, "&a&lServer name", w -> pl.ask(w, "Type your new server name", s -> setServerName(w, s)),
                        "&7Current: &f" + pl.getConfig().getString("server.name", "SKILL SMP"), "&7Changes menus, dashboard, chat"),
                b(Material.PAINTING, "&d&lTheme & colors", this::theme, "&7Blue, purple, green, gradients..."),
                b(Material.ITEM_FRAME, "&b&lMenu editor", this::menuEditor, "&7Rename buttons, change icons"),
                b(Material.WRITABLE_BOOK, "&e&lMessages", w -> config(w, "messages"), "&7Edit every message"),
                b(Material.COMMAND_BLOCK, "&c&lEvery setting", w -> config(w, ""), "&7Browse and edit config.yml"),
                b(Material.SPYGLASS, "&d&lVisual FX", w -> config(w, "visuals"), "&7Stars, aurora, black hole"),
                b(Material.PAINTING, "&6&lTexture pack", w -> config(w, "resourcepack"), "&7Pack link, auto send"),
                b(Material.NAME_TAG, "&6&lRanks setup", w -> config(w, "ranks"), "&7Names, prefixes, money limits")),
                () -> hub(p));
    }

    private void pvpHub(Player p) {
        grid(p, "PvP & Bosses", List.of(
                b(Material.IRON_SWORD, "&6&lArena", w -> pl.plus.adminArena(w), "&7Spawn points, kit, rewards"),
                b(Material.DIAMOND_SWORD, "&c&lPvP rules", w -> config(w, "pvp"), "&7Combat tag, protection, streaks"),
                b(Material.WITHER_SKELETON_SKULL, "&5&lBoss fights", w -> config(w, "boss"), "&7Health x, damage x, rewards")),
                () -> hub(p));
    }

    /* ======================================================= inventories */
    private void invPick(Player p, boolean ender) {
        mm().pickPlayer(p, mm().title(ender ? "Ender chest of..." : "Inventory of..."), t -> {
            if (!t.isOnline()) return;
            p.closeInventory();
            p.openInventory(ender ? t.getEnderChest() : t.getInventory());
        }, () -> playersHub(p));
    }

    /** Read-only view of a player who is offline (saved when he logged out). */
    public void snapshotView(Player p, UUID id, boolean ender) {
        ItemStack[] items = pl.extras.snapshot(id, ender ? "ender" : "inv");
        Menu m = new Menu(Util.c(mm().title((ender ? "Ender chest" : "Inventory") + " &8\u00bb &b" + pl.data.name(id) + " &8(offline)")), 6);
        for (int i = 0; i < items.length && i < 45; i++) if (items[i] != null) m.set(i, items[i].clone());
        for (int i = 45; i < 54; i++) m.set(i, mm().filler());
        m.set(49, mm().btn(Material.BARRIER, "&cClose"), (w, t) -> w.closeInventory());
        m.open(p);
    }

    private void resetMissions(Player p) {
        mm().pickPlayer(p, mm().title("Reset missions of..."), t -> {
            pl.data.resetMissions(t.getUniqueId());
            pl.msg(p, "saved");
            playersHub(p);
        }, () -> playersHub(p));
    }

    /* ======================================================= ranks */
    private void ranks(Player p) {
        mm().pickPlayer(p, mm().title("Rank &8\u00bb &7pick a player"), t -> {
            List<Menus.Entry> list = new ArrayList<>();
            list.add(new Menus.Entry("-", mm().btn(Material.BARRIER, "&7Automatic rank", "&7Follows money and tags")));
            for (String id : pl.ranks.ids()) {
                list.add(new Menus.Entry(id, Util.item(Material.NAME_TAG, pl.ranks.prefix(id) + " &f" + pl.ranks.name(id),
                        List.of("&7Click to give this rank"), 1)));
            }
            mm().pick(p, mm().title("Rank for " + t.getName()), list, 0, e -> {
                pl.data.setRank(t.getUniqueId(), e.id().equals("-") ? "" : e.id());
                pl.ranks.refresh(t);
                pl.msg(p, "saved");
                playersHub(p);
            }, () -> playersHub(p), null);
        }, () -> playersHub(p));
    }

    /* ======================================================= server name + theme */
    public void setServerName(CommandSender s, String raw) {
        String name = raw == null ? "" : raw.replace("&", "").trim();
        if (name.isEmpty()) {
            pl.msg(s, "invalid-name");
            return;
        }
        if (name.length() > 24) name = name.substring(0, 24);
        pl.getConfig().set("server.name", name);
        pl.saveConfig();
        pl.refresh();
        pl.msg(s, "server-renamed", "%name%", name);
    }

    public void theme(Player p) {
        String name = pl.getConfig().getString("server.name", "SKILL SMP");
        List<Menus.Entry> list = new ArrayList<>();
        for (String[] t : THEMES) {
            Material dye = Material.matchMaterial(t[3].replace("STAINED_GLASS_PANE", "DYE"));
            String preview = t[2].isEmpty() ? t[1] + "&l" + name : Util.gradient(name, Arrays.asList(t[2].split(",")), true);
            list.add(new Menus.Entry(t[0], Util.item(dye == null ? Material.PAPER : dye, preview,
                    List.of("&7" + t[0], "", "&eClick to apply"), 1)));
        }
        mm().pick(p, mm().title("Theme"), list, 0, e -> {
            for (String[] t : THEMES) {
                if (!t[0].equals(e.id())) continue;
                pl.getConfig().set("theme.color", t[1]);
                pl.getConfig().set("theme.gradient", t[2].isEmpty() ? new ArrayList<String>() : Arrays.asList(t[2].split(",")));
                pl.getConfig().set("theme.filler", t[3]);
            }
            pl.saveConfig();
            pl.refresh();
            theme(p);
        }, () -> customizeHub(p), m -> {
            int nav = m.size() - 9;
            m.set(nav + 2, mm().btn(Material.PAPER, "&bBold name: &f" + (pl.getConfig().getBoolean("theme.bold", true) ? "ON" : "OFF"),
                    "&7Click to switch"), (w, c) -> {
                pl.getConfig().set("theme.bold", !pl.getConfig().getBoolean("theme.bold", true));
                pl.saveConfig();
                pl.refresh();
                theme(w);
            });
            m.set(nav + 4, mm().btn(Material.WRITABLE_BOOK, "&dCustom gradient", "&7Type 2-6 hex colors", "&7example #9b5de5,#00bbf9"), (w, c) ->
                    pl.ask(w, "Type 2-6 hex colors separated by commas (example #9b5de5,#00bbf9)", s -> {
                        List<String> cols = new ArrayList<>();
                        for (String x : s.split(",")) {
                            x = x.trim();
                            if (x.matches("#?[0-9a-fA-F]{6}")) cols.add(x.startsWith("#") ? x : "#" + x);
                        }
                        if (cols.size() < 2) {
                            pl.msg(w, "invalid-value");
                            return;
                        }
                        pl.getConfig().set("theme.gradient", cols);
                        pl.saveConfig();
                        pl.refresh();
                        theme(w);
                    }));
            m.set(nav + 6, mm().btn(Material.GLASS_PANE, "&bMenu glass", "&7Hold a glass pane, then click"), (w, c) -> {
                Material held = w.getInventory().getItemInMainHand().getType();
                if (!held.name().endsWith("GLASS_PANE")) {
                    pl.msg(w, "hold-item");
                    return;
                }
                pl.getConfig().set("theme.filler", held.name());
                pl.saveConfig();
                theme(w);
            });
        });
    }

    /* ======================================================= announcement studio */
    public void announceStudio(Player p) {
        grid(p, "Announcements", List.of(
                b(Material.PAPER, "&a&lChat message", w -> announceStyle(w, "chat"), "&7A framed, colored message"),
                b(Material.NAME_TAG, "&d&lBig title", w -> announceStyle(w, "title"), "&7Title | Subtitle on every screen"),
                b(Material.OAK_SIGN, "&b&lAction bar", w -> announceStyle(w, "bar"), "&7Text above the hotbar"),
                b(Material.DRAGON_HEAD, "&c&lBoss bar", w -> announceStyle(w, "boss"), "&7A bar at the top of the screen")),
                () -> serverHub(p));
    }

    private Material styleIcon(String st) {
        return switch (st) {
            case "purple", "royal" -> Material.PURPLE_DYE;
            case "blue" -> Material.BLUE_DYE;
            case "green" -> Material.LIME_DYE;
            case "fire" -> Material.RED_DYE;
            case "gold" -> Material.YELLOW_DYE;
            case "ocean" -> Material.LIGHT_BLUE_DYE;
            case "sunset" -> Material.ORANGE_DYE;
            default -> Material.WHITE_DYE;
        };
    }

    private void announceStyle(Player p, String mode) {
        List<Menus.Entry> list = new ArrayList<>();
        for (String st : pl.extras.styleNames()) {
            list.add(new Menus.Entry(st, Util.item(styleIcon(st), pl.extras.styled(st, Util.pretty(st) + " style"),
                    List.of("&7Click, then type the text"), 1)));
        }
        mm().pick(p, mm().title("Pick a style"), list, 0, e ->
                pl.ask(p, mode.equals("title") ? "Text (use Title|Subtitle)" : "Your announcement text", text -> {
                    pl.extras.announce(mode, e.id(), text);
                    announceStudio(p);
                }), () -> announceStudio(p), null);
    }

    /* ======================================================= events + lag timer */
    public void eventsAdmin(Player p) {
        String act = pl.events.active();
        grid(p, "Events", List.of(
                b(Material.GOLD_BLOCK, "&6&lDouble job pay", w -> {
                    pl.events.start("double_jobs");
                    eventsAdmin(w);
                }, "&7Every job pays x2"),
                b(Material.AMETHYST_SHARD, "&b&lDouble shards", w -> {
                    pl.events.start("double_shards");
                    eventsAdmin(w);
                }, "&7Every shard reward x2"),
                b(Material.CHEST, "&e&lAirdrop", w -> {
                    pl.events.start("airdrop");
                    eventsAdmin(w);
                }, "&7A loot chest lands near spawn"),
                b(Material.WITHER_SKELETON_SKULL, "&5&lBoss", w -> {
                    pl.events.start("boss");
                    eventsAdmin(w);
                }, "&7A strong Wither appears near spawn"),
                b(Material.BARRIER, "&c&lStop event", w -> {
                    pl.events.stop();
                    eventsAdmin(w);
                }, act.isEmpty() ? "&7No event is running" : "&7Running: &f" + Util.pretty(act))),
                () -> serverHub(p));
    }

    public void lagMenu(Player p) {
        int cur = pl.extras.lagSeconds() / 60;
        boolean on = pl.getConfig().getBoolean("lag.enabled", true);
        List<Btn> list = new ArrayList<>();
        for (int min : new int[]{5, 10, 15, 20, 30}) {
            boolean sel = on && cur == min;
            list.add(b(sel ? Material.LIME_DYE : Material.GRAY_DYE, (sel ? "&a" : "&7") + min + " minutes", w -> {
                pl.getConfig().set("lag.interval", min * 60);
                pl.getConfig().set("lag.enabled", true);
                pl.saveConfig();
                pl.extras.startLagClear();
                lagMenu(w);
            }, "&7Clears dropped items and XP orbs", "&7every " + min + " minutes", "", "&eClick to select"));
        }
        list.add(b(Material.HOPPER, "&c&lClear now", w -> pl.extras.clearLag(), "&7Remove them right now"));
        list.add(b(on ? Material.REDSTONE_TORCH : Material.LEVER, "&bAuto clear: &f" + (on ? "ON" : "OFF"), w -> {
            pl.getConfig().set("lag.enabled", !pl.getConfig().getBoolean("lag.enabled", true));
            pl.saveConfig();
            pl.extras.startLagClear();
            lagMenu(w);
        }, "&7Click to switch"));
        grid(p, "Lag clear timer", list, () -> serverHub(p));
    }

    /* ======================================================= menu editor */
    public void menuEditor(Player p) {
        List<Menus.Entry> list = new ArrayList<>();
        ConfigurationSection cats = pl.getConfig().getConfigurationSection("menus.main.categories");
        if (cats != null) {
            for (String k : cats.getKeys(false)) {
                list.add(new Menus.Entry("menus.main.categories." + k, Util.item(Util.mat(cats.getString(k + ".material"), Material.PAPER),
                        "&e[Main menu] &f" + k, List.of("&7Click to edit"), 1)));
            }
        }
        ConfigurationSection btns = pl.getConfig().getConfigurationSection("menus.buttons");
        if (btns != null) {
            for (String k : btns.getKeys(false)) {
                list.add(new Menus.Entry("menus.buttons." + k, Util.item(Util.mat(btns.getString(k + ".material"), Material.PAPER),
                        "&b" + k, List.of("&7Click to edit"), 1)));
            }
        }
        mm().pick(p, mm().title("Menu editor"), list, 0, e -> buttonOptions(p, e.id()), () -> customizeHub(p), null);
    }

    private void buttonOptions(Player p, String path) {
        List<Btn> list = new ArrayList<>();
        list.add(b(Material.NAME_TAG, "&a&lRename", w -> pl.ask(w, "New name (colors ok, example &b&lTravel)", s -> {
            pl.getConfig().set(path + ".name", s);
            pl.saveConfig();
            pl.msg(w, "saved");
            menuEditor(w);
        }), "&7Colors and gradients allowed"));
        list.add(b(Material.ITEM_FRAME, "&b&lSet icon", w -> {
            Material held = w.getInventory().getItemInMainHand().getType();
            if (held.isAir()) {
                pl.msg(w, "hold-item");
                return;
            }
            pl.getConfig().set(path + ".material", held.name());
            pl.saveConfig();
            pl.msg(w, "saved");
            buttonOptions(w, path);
        }, "&7Hold an item, then click"));
        list.add(b(Material.WRITABLE_BOOK, "&e&lDescription", w -> pl.ask(w, "New description line", s -> {
            pl.getConfig().set(path + ".lore", List.of(s));
            pl.saveConfig();
            pl.msg(w, "saved");
            menuEditor(w);
        }), "&7Replaces the lore with one line"));
        if (path.startsWith("menus.main.categories.")) {
            list.add(b(Material.COMPASS, "&d&lMove", w -> mm().askNum(w, "New slot number (0-26)", d -> {
                pl.getConfig().set(path + ".slot", (int) Math.round(d));
                pl.saveConfig();
                pl.msg(w, "saved");
                menuEditor(w);
            }), "&7Slot 0 = top left, 26 = bottom right"));
        }
        grid(p, "Edit button", list, () -> menuEditor(p));
    }

    /* ======================================================= config editor (every setting) */
    private Object parseLike(Object old, String v) {
        if (old instanceof Boolean) {
            String x = v.toLowerCase(Locale.ROOT);
            if (x.equals("true") || x.equals("on") || x.equals("yes")) return Boolean.TRUE;
            if (x.equals("false") || x.equals("off") || x.equals("no")) return Boolean.FALSE;
            return null;
        }
        if (old instanceof Number) {
            Double d = Util.num(v);
            if (d == null) return null;
            return old instanceof Integer ? (Object) (int) Math.round(d) : (Object) d;
        }
        return v.equalsIgnoreCase("none") ? "" : v;
    }

    public void config(Player p, String path) {
        ConfigurationSection sec = path.isEmpty() ? pl.getConfig() : pl.getConfig().getConfigurationSection(path);
        if (sec == null) {
            customizeHub(p);
            return;
        }
        List<Menus.Entry> list = new ArrayList<>();
        for (String k : sec.getKeys(false)) {
            String full = path.isEmpty() ? k : path + "." + k;
            Object val = pl.getConfig().get(full);
            if (val instanceof ConfigurationSection) {
                list.add(new Menus.Entry(full, Util.item(Material.CHEST, "&e" + k + " &8(open)", List.of("&7Click to open"), 1)));
            } else if (val instanceof List<?> l) {
                list.add(new Menus.Entry(full, Util.item(Material.BOOK, "&b" + k, List.of("&7A list with " + l.size() + " entries",
                        "&8Edit lists in config.yml"), 1)));
            } else {
                list.add(new Menus.Entry(full, Util.item(Material.PAPER, "&b" + k, List.of("&7Value: &f" + val, "", "&eClick to change"), 1)));
            }
        }
        String parent = path.contains(".") ? path.substring(0, path.lastIndexOf('.')) : "";
        mm().pick(p, mm().title("Config &8\u00bb &7" + (path.isEmpty() ? "all" : path)), list, 0, e -> {
            Object cur = pl.getConfig().get(e.id());
            if (cur instanceof ConfigurationSection) {
                config(p, e.id());
                return;
            }
            if (cur instanceof List) return;
            pl.ask(p, "New value for " + e.id() + " (none = empty)", s -> {
                Object val = parseLike(cur, s);
                if (val == null) {
                    pl.msg(p, "invalid-value");
                    return;
                }
                pl.getConfig().set(e.id(), val);
                pl.saveConfig();
                pl.refresh();
                pl.msg(p, "saved");
                config(p, path);
            });
        }, () -> {
            if (path.isEmpty()) customizeHub(p); else config(p, parent);
        }, null);
    }
}
