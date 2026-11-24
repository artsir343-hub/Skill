package com.skillsmp.plugin;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.NamespacedKey;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * SKILL SMP - server-side Paper plugin. Geyser-connected Bedrock players use
 * the same commands, inventory menus and persistent data as Java players.
 */
public final class SkillSMP extends org.bukkit.plugin.java.JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private static final String BLUE = "&9&lSKILL SMP";
    private static final String PREFIX_FALLBACK = "&9&lSKILL SMP &8» &r";
    private static final Random RANDOM = new Random();
    private static final Set<Material> UNSAFE_RTP_FLOOR = Set.of(
            Material.CACTUS, Material.MAGMA_BLOCK, Material.CAMPFIRE, Material.SOUL_CAMPFIRE,
            Material.FIRE, Material.SOUL_FIRE, Material.SWEET_BERRY_BUSH,
            Material.POWDER_SNOW, Material.POINTED_DRIPSTONE
    );

    private File dataFile;
    private YamlConfiguration data;
    private NamespacedKey compassKey;
    private NamespacedKey crateKey;
    private NamespacedKey actionKey;
    private NamespacedKey targetKey;
    private NamespacedKey auctionKey;
    private final Map<UUID, UUID> tpaRequests = new HashMap<>(); // target -> requester
    private final Map<UUID, Long> rtpCooldowns = new HashMap<>();
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final Map<UUID, Long> menuActionDebounce = new HashMap<>();
    private final Map<UUID, Long> jobRewardCooldowns = new HashMap<>();
    private final Set<UUID> rtpInProgress = new java.util.HashSet<>();
    private final Map<UUID, UUID> teamInvites = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            try {
                getDataFolder().mkdirs();
                dataFile.createNewFile();
            } catch (IOException exception) {
                getLogger().severe("Could not create data.yml: " + exception.getMessage());
            }
        }
        data = YamlConfiguration.loadConfiguration(dataFile);
        compassKey = new NamespacedKey(this, "skill_menu_compass");
        crateKey = new NamespacedKey(this, "skill_crate_key");
        actionKey = new NamespacedKey(this, "menu_action");
        targetKey = new NamespacedKey(this, "menu_target");
        auctionKey = new NamespacedKey(this, "auction_id");

        String[] commands = {"skill", "tpa", "tpaccept", "tpdeny", "sethome", "home", "homes", "delhome",
                "kits", "kit", "crates", "rtp", "pay", "bal", "money", "shop", "sell", "ah", "tag",
                "skadmin", "leaderboard", "jobs", "shards", "team", "enderchest", "shardshop"};
        for (String name : commands) {
            if (getCommand(name) != null) {
                getCommand(name).setExecutor(this);
                getCommand(name).setTabCompleter(this);
            }
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        long refreshTicks = Math.max(20L, getConfig().getLong("server.scoreboard-refresh-ticks", 40L));
        Bukkit.getScheduler().runTaskTimer(this, this::refreshAllScoreboards, refreshTicks, refreshTicks);
        for (Player player : Bukkit.getOnlinePlayers()) {
            ensurePlayerRecord(player);
            giveMenuCompass(player);
            updateScoreboard(player);
        }
        getLogger().info("SKILL SMP enabled. Geyser/Floodgate are optional; all menus are server-side.");
    }

    @Override
    public void onDisable() {
        saveData();
    }

    private void saveData() {
        if (data == null || dataFile == null) return;
        try {
            data.save(dataFile);
        } catch (IOException exception) {
            getLogger().severe("Could not save data.yml: " + exception.getMessage());
        }
    }

    private String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    private String prefix() {
        return color(getConfig().getString("messages.prefix", PREFIX_FALLBACK));
    }

    private void msg(CommandSender sender, String message) {
        sender.sendMessage(prefix() + color(message));
    }

    private void ensurePlayerRecord(Player player) {
        String path = "players." + player.getUniqueId();
        if (!data.contains(path + ".balance")) {
            data.set(path + ".balance", getConfig().getDouble("server.starting-balance", 500.0));
        }
        data.set(path + ".name", player.getName());
        saveData();
    }

    private double balance(UUID uuid) {
        String path = "players." + uuid + ".balance";
        if (!data.contains(path)) {
            data.set(path, getConfig().getDouble("server.starting-balance", 500.0));
            saveData();
        }
        return data.getDouble(path);
    }

    private void setBalance(UUID uuid, double amount) {
        data.set("players." + uuid + ".balance", Math.max(0.0, amount));
        saveData();
    }

    private int stat(UUID uuid, String stat) {
        return data.getInt("players." + uuid + "." + stat, 0);
    }

    private String playerName(UUID uuid) {
        String name = data.getString("players." + uuid + ".name");
        if (name != null) return name;
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        return offline.getName() == null ? uuid.toString().substring(0, 8) : offline.getName();
    }

    private String money(double amount) {
        String symbol = getConfig().getString("server.money-symbol", "$");
        return symbol + String.format(Locale.US, "%,.2f", amount);
    }

    private boolean isOwner(Player player) {
        List<String> owners = getConfig().getStringList("owners");
        return player.isOp() || player.hasPermission("skillsmp.owner") || owners.contains(player.getUniqueId().toString());
    }

    private boolean isAdmin(Player player) {
        return isOwner(player) || player.hasPermission("skillsmp.admin") || data.getStringList("admins").contains(player.getUniqueId().toString());
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender instanceof Player player && !isAdmin(player)) {
            msg(sender, getConfig().getString("messages.no-permission", "&cYou do not have permission to do that."));
            return false;
        }
        return true;
    }

    private boolean requireOwner(CommandSender sender) {
        if (sender instanceof Player player && !isOwner(player)) {
            msg(sender, "&cOnly the server owner can do that.");
            return false;
        }
        return true;
    }

    // ---------------------------------------------------------------------
    // Persistent menu compass and cross-play inventory menus
    // ---------------------------------------------------------------------

    private ItemStack createMenuCompass() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color("&9&lSKILL SMP &8| &bServer Menu"));
        meta.setLore(List.of(color("&7Right-click to open the server menu"), color("&8Cannot be dropped or lost")));
        meta.getPersistentDataContainer().set(compassKey, PersistentDataType.BYTE, (byte) 1);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isMenuCompass(ItemStack item) {
        if (item == null || item.getType() != Material.COMPASS || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(compassKey, PersistentDataType.BYTE);
    }

    private void giveMenuCompass(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (ItemStack item : inventory.getContents()) {
            if (isMenuCompass(item)) return;
        }
        int slot = Math.max(0, Math.min(8, getConfig().getInt("server.compass-slot", 8)));
        ItemStack existing = inventory.getItem(slot);
        if (existing == null || existing.getType().isAir()) {
            inventory.setItem(slot, createMenuCompass());
        } else {
            // If the inventory is full, wait for a free slot instead of dropping the protected item.
            inventory.addItem(createMenuCompass());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        boolean firstJoin = !data.contains("players." + player.getUniqueId() + ".joins");
        ensurePlayerRecord(player);
        data.set("players." + player.getUniqueId() + ".joins", data.getInt("players." + player.getUniqueId() + ".joins", 0) + 1);
        saveData();
        String welcomePath = firstJoin ? "messages.first-join" : "messages.join";
        String welcome = getConfig().getString(welcomePath, firstJoin ? "&bWelcome %player% to SKILL SMP!" : "&bWelcome back %player%!");
        Bukkit.broadcastMessage(color(welcome.replace("%player%", player.getName())));
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) {
                giveMenuCompass(player);
                updateScoreboard(player);
            }
        }, 2L);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> giveMenuCompass(player), 2L);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        event.getDrops().removeIf(this::isMenuCompass);
        String victimPath = "players." + victim.getUniqueId();
        data.set(victimPath + ".deaths", stat(victim.getUniqueId(), "deaths") + 1);
        Player killer = victim.getKiller();
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            String killerPath = "players." + killer.getUniqueId();
            data.set(killerPath + ".kills", stat(killer.getUniqueId(), "kills") + 1);
        }
        saveData();
        Bukkit.getScheduler().runTaskLater(this, () -> giveMenuCompass(victim), 2L);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (isMenuCompass(item)) {
            event.setCancelled(true);
            openMainMenu(event.getPlayer());
            return;
        }
        String crateType = getCrateType(item);
        if (crateType != null) {
            event.setCancelled(true);
            openCrateRewards(event.getPlayer(), crateType);
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isMenuCompass(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (isMenuCompass(event.getMainHandItem()) || isMenuCompass(event.getOffHandItem())) event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof SkillMenuHolder
                || isMenuCompass(event.getOldCursor())) {
            event.setCancelled(true);
        }
    }

    private SkillMenuHolder createMenu(String kind, int size, String title) {
        SkillMenuHolder holder = new SkillMenuHolder(kind);
        Inventory inventory = Bukkit.createInventory(holder, size, color(title));
        holder.setInventory(inventory);
        return holder;
    }

    private ItemStack button(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        List<String> coloredLore = new ArrayList<>();
        for (String line : lore) coloredLore.add(color(line));
        if (!coloredLore.isEmpty()) meta.setLore(coloredLore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack tagAction(ItemStack item, String action) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack tagTarget(ItemStack item, String target) {
        ItemMeta meta = item.getItemMeta();
        meta.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING, target);
        item.setItemMeta(meta);
        return item;
    }

    private String action(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    private String target(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
    }

    private void fill(Inventory inventory) {
        ItemStack pane = button(Material.BLACK_STAINED_GLASS_PANE, "&0.");
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, pane);
    }

    private void openMainMenu(Player player) {
        String title = getConfig().getString("ui.main-title", "&9&lSKILL SMP &8| &fServer Menu");
        SkillMenuHolder holder = createMenu("main", 54, title);
        Inventory inv = holder.getInventory();
        fill(inv);

        ItemStack profile = button(Material.PLAYER_HEAD, "&b&lYOUR DASHBOARD",
                "&7Name: &f" + player.getName(),
                "&7Kills: &a" + stat(player.getUniqueId(), "kills"),
                "&7Deaths: &c" + stat(player.getUniqueId(), "deaths"),
                "&7Money: &e" + money(balance(player.getUniqueId())),
                "&8Your stats update automatically.");
        if (profile.getItemMeta() instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(player);
            profile.setItemMeta(skullMeta);
        }
        inv.setItem(4, profile);
        inv.setItem(10, tagAction(button(Material.ENDER_PEARL, "&b&lTELEPORT REQUESTS", "&7Send a TPA request to a player", "&eClick to browse online players"), "tpa"));
        inv.setItem(12, tagAction(button(Material.OAK_DOOR, "&a&lHOMES", "&7Save and visit your homes", "&eClick to open homes"), "homes"));
        inv.setItem(14, tagAction(button(Material.EMERALD, "&a&lSERVER SHOP", "&7Buy useful items with server money", "&eClick to open shop"), "shop"));
        inv.setItem(16, tagAction(button(Material.CHEST, "&6&lCRATES", "&7Use keys and choose a guaranteed reward", "&eClick to view crates"), "crates"));
        inv.setItem(28, tagAction(button(Material.COMPASS, "&d&lRANDOM TELEPORT", "&7Explore a random safe location", "&eClick to teleport"), "rtp"));
        inv.setItem(30, tagAction(button(Material.GOLD_INGOT, "&e&lWALLET & ECONOMY", "&7Balance: &f" + money(balance(player.getUniqueId())), "&7Pay players and view your money", "&eClick for wallet info"), "wallet"));
        inv.setItem(32, tagAction(button(Material.PAPER, "&6&lAUCTION HOUSE", "&7Player listings and item trading", "&eClick to browse"), "ah"));
        inv.setItem(34, tagAction(button(Material.BUNDLE, "&b&lKITS", "&7Claim starter and utility kits", "&eClick to view kits"), "kits"));
        inv.setItem(40, tagAction(button(Material.NETHER_STAR, "&d&lLEADERBOARDS", "&7Richest players and top killers", "&eClick to view rankings"), "leaderboards"));
        inv.setItem(21, tagAction(button(Material.IRON_PICKAXE, "&b&lJOBS", "&7Choose a job and earn rewards"), "jobs"));
        inv.setItem(23, tagAction(button(Material.AMETHYST_SHARD, "&d&lSHARDS", "&7Your shards: &f"+shards(player.getUniqueId()), "&7Earn shards through jobs"), "shards"));
        inv.setItem(31, tagAction(button(Material.SHIELD, "&a&lTEAMS", "&7Create and manage your team"), "teams"));
        if (isAdmin(player)) {
            inv.setItem(49, tagAction(button(Material.COMMAND_BLOCK, "&c&lADMIN PANEL", "&7Manage server settings and players", "&eAdmin access detected"), "admin"));
        } else {
            inv.setItem(49, button(Material.BLUE_STAINED_GLASS_PANE, "&9&lSKILL SMP", "&7Survive. Build. Become a legend."));
        }
        player.openInventory(inv);
    }

    private void openTpaMenu(Player player) {
        SkillMenuHolder holder = createMenu("tpa", 54, getConfig().getString("ui.tpa-title", "&9&lSKILL SMP &8| &fTeleport to Player"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.ENDER_PEARL, "&b&lSELECT A PLAYER", "&7Click a player head to send a request."));
        int slot = 10;
        for (Player targetPlayer : Bukkit.getOnlinePlayers()) {
            if (targetPlayer.equals(player)) continue;
            if (slot > 43) break;
            ItemStack head = button(Material.PLAYER_HEAD, "&b" + targetPlayer.getName(), "&7Click to request teleportation");
            if (head.getItemMeta() instanceof SkullMeta meta) {
                meta.setOwningPlayer(targetPlayer);
                head.setItemMeta(meta);
            }
            head = tagTarget(head, targetPlayer.getUniqueId().toString());
            inv.setItem(slot++, head);
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openHomesMenu(Player player) {
        SkillMenuHolder holder = createMenu("homes", 54, getConfig().getString("ui.homes-title", "&9&lSKILL SMP &8| &fYour Homes"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.OAK_SIGN, "&a&lYOUR HOMES", "&7Click a home to teleport.", "&7Set one with &f/sethome <name>"));
        ConfigurationSection section = data.getConfigurationSection("homes." + player.getUniqueId());
        int slot = 10;
        if (section != null) {
            for (String home : section.getKeys(false)) {
                if (slot > 43) break;
                inv.setItem(slot++, tagTarget(button(Material.LODESTONE, "&a" + home, "&7Click to teleport to this home", "&8Use /delhome " + home + " to delete"), home));
            }
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openShopMenu(Player player) {
        SkillMenuHolder holder = createMenu("shop", 54, getConfig().getString("ui.shop-title", "&9&lSKILL SMP &8| &fServer Shop"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.EMERALD, "&a&lSERVER SHOP", "&7Click an item to buy one.", "&7Use /sell to sell supported items."));
        ConfigurationSection shop = getConfig().getConfigurationSection("shop.items");
        int slot = 10;
        if (shop != null) {
            for (String key : shop.getKeys(false)) {
                if (slot > 43) break;
                Material material = Material.matchMaterial(key);
                if (material == null || material.isAir() || isCombatItem(material)) continue;
                double price = shop.getDouble(key);
                ItemStack item = button(material, "&f" + pretty(key), "&7Price: &e" + money(price), "&aClick to purchase x1");
                inv.setItem(slot++, tagAction(item, "buy:" + key));
            }
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openKitsMenu(Player player) {
        SkillMenuHolder holder = createMenu("kits", 54, getConfig().getString("ui.kits-title", "&9&lSKILL SMP &8| &fKits"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.BUNDLE, "&b&lAVAILABLE KITS", "&7Click a kit to claim it when ready.", "&7Cooldowns are shown in each kit."));
        ConfigurationSection kits = getConfig().getConfigurationSection("kits");
        int slot = 10;
        if (kits != null) {
            for (String kit : kits.getKeys(false)) {
                if (slot > 43) break;
                String display = getConfig().getString("kits." + kit + ".display-name", kit);
                long cooldown = getConfig().getLong("kits." + kit + ".cooldown-seconds", 0);
                long last = data.getLong("kit-cooldowns." + player.getUniqueId() + "." + kit, 0);
                long left = Math.max(0, cooldown - (System.currentTimeMillis() / 1000L - last));
                String status = left == 0 ? "&aREADY" : "&c" + formatDuration(left);
                inv.setItem(slot++, tagAction(button(Material.CHEST_MINECART, display, "&7Cooldown: &f" + formatDuration(cooldown), "&7Status: " + status, "&eClick to claim"), "kit:" + kit));
            }
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openCratesMenu(Player player) {
        SkillMenuHolder holder = createMenu("crates", 54, getConfig().getString("ui.crates-title", "&9&lSKILL SMP &8| &fCrates"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.CHEST, "&6&lCRATE VAULT", "&7Crates contain selectable, guaranteed rewards.", "&7No paid keys or random odds."));
        ConfigurationSection crates = getConfig().getConfigurationSection("crates");
        int slot = 10;
        if (crates != null) {
            for (String crate : crates.getKeys(false)) {
                if (slot > 43) break;
                int count = countCrateKeys(player, crate);
                String display = getConfig().getString("crates." + crate + ".display-name", crate);
                inv.setItem(slot++, tagAction(button(Material.CHEST, display, "&7Keys in inventory: &e" + count, "&7Click to choose a guaranteed reward"), "crate:" + crate));
            }
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openCrateRewards(Player player, String crateType) {
        List<String> rewards = getConfig().getStringList("crates." + crateType + ".rewards");
        if (rewards.isEmpty()) { msg(player, "&cThis crate has no rewards configured."); return; }
        SkillMenuHolder holder = createMenu("crate-rewards:" + crateType, 54, getConfig().getString("ui.crate-rewards-title", "&9&lSKILL SMP &8| &fCrate Preview"));
        Inventory inv = holder.getInventory(); fill(inv);
        inv.setItem(4, button(Material.CHEST, getConfig().getString("crates." + crateType + ".display-name", crateType),
                "&7Rewards are rolled randomly using configured weights.", "&7A key is consumed when you open the crate."));
        double totalWeight = 0.0;
        for (String reward : rewards) {
            String[] parts=reward.split(":"); if(parts.length<2) continue;
            Material candidate=Material.matchMaterial(parts[0]);
            try { int count=Integer.parseInt(parts[1]); double weight=parts.length>=3?Double.parseDouble(parts[2]):1.0;
                if(candidate!=null && candidate.isItem() && !candidate.isAir() && count>0 && count<=candidate.getMaxStackSize() && weight>0 && Double.isFinite(weight) && !isCombatItem(candidate)) totalWeight+=weight;
            } catch(NumberFormatException ignored) {}
        }
        int slot=10;
        for (String reward : rewards) {
            if(slot>43) break;
            String[] parts=reward.split(":"); if(parts.length<2) continue;
            Material material=Material.matchMaterial(parts[0]); int amount; double weight=1.0;
            try { amount=Integer.parseInt(parts[1]); if(parts.length>=3) weight=Double.parseDouble(parts[2]); } catch(NumberFormatException ex) { continue; }
            if(material==null || material.isAir() || amount<1 || amount>material.getMaxStackSize() || weight<=0 || !Double.isFinite(weight) || isCombatItem(material)) continue;
            double chance=totalWeight>0 ? weight/totalWeight*100.0 : 0.0;
            inv.setItem(slot++,button(material,"&a"+amount+"x "+pretty(parts[0]),"&7Chance: &e"+String.format(Locale.US,"%.2f",chance)+"%"));
        }
        inv.setItem(49, tagAction(button(Material.TRIPWIRE_HOOK,"&6&lOPEN CRATE","&7Keys: &e"+countCrateKeys(player,crateType),"&eClick to roll a random reward"),"crate-roll:"+crateType));
        inv.setItem(53, tagAction(button(Material.ARROW,"&cBack"),"crates"));
        player.openInventory(inv);
    }

    private void rollCrate(Player player,String crateType) {
        if(!getConfig().isConfigurationSection("crates."+crateType)) { msg(player,"&cUnknown crate."); return; }
        if(!consumeCrateKey(player,crateType)) { msg(player,"&cYou need a "+crateType+" crate key."); openCratesMenu(player); return; }
        List<String> rewards=getConfig().getStringList("crates."+crateType+".rewards");
        List<String> valid=new ArrayList<>(); double total=0.0;
        for(String reward:rewards) {
            String[] parts=reward.split(":"); if(parts.length<2) continue;
            Material mat=Material.matchMaterial(parts[0]);
            try { int amount=Integer.parseInt(parts[1]); double weight=parts.length>=3?Double.parseDouble(parts[2]):1.0;
                if(mat!=null && mat.isItem() && !mat.isAir() && amount>0 && amount<=mat.getMaxStackSize() && weight>0 && Double.isFinite(weight) && !isCombatItem(mat)) { valid.add(reward); total+=weight; }
            } catch(NumberFormatException ignored) {}
        }
        if(valid.isEmpty() || total<=0) { msg(player,"&cThis crate has no valid rewards. Your key was returned."); Map<Integer,ItemStack> leftovers=player.getInventory().addItem(createCrateKey(crateType)); leftovers.values().forEach(st->player.getWorld().dropItemNaturally(player.getLocation(),st)); return; }
        double roll=RANDOM.nextDouble()*total; String chosen=valid.get(valid.size()-1);
        for(String reward:valid) { String[] parts=reward.split(":"); double weight=parts.length>=3?Double.parseDouble(parts[2]):1.0; roll-=weight; if(roll<0) { chosen=reward; break; } }
        String[] parts=chosen.split(":"); Material material=Material.matchMaterial(parts[0]); int amount=Integer.parseInt(parts[1]);
        Map<Integer,ItemStack> leftovers=player.getInventory().addItem(new ItemStack(material,amount)); leftovers.values().forEach(st->player.getWorld().dropItemNaturally(player.getLocation(),st));
        msg(player,"&6Crate opened! &aYou received &f"+amount+"x "+pretty(material.name())+"&a."); player.closeInventory();
    }

    private void openWalletMenu(Player player) {
        SkillMenuHolder holder = createMenu("wallet", 27, getConfig().getString("ui.wallet-title", "&9&lSKILL SMP &8| &fWallet"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(11, button(Material.GOLD_INGOT, "&e&lYOUR BALANCE", "&7" + money(balance(player.getUniqueId()))));
        inv.setItem(13, button(Material.EMERALD, "&a&lPAY A PLAYER", "&7Use: &f/pay <player> <amount>"));
        inv.setItem(15, button(Material.PAPER, "&b&lECONOMY COMMANDS", "&f/bal &7- check balance", "&f/pay &7- send money", "&f/shop &7- buy items", "&f/sell &7- sell items", "&f/ah &7- auction house"));
        inv.setItem(22, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openLeaderboardMenu(Player player) {
        SkillMenuHolder holder = createMenu("leaderboards", 54, getConfig().getString("ui.leaderboard-title", "&9&lSKILL SMP &8| &fLeaderboards"));
        Inventory inv = holder.getInventory();
        fill(inv);
        List<Map.Entry<String, Double>> richest = getKnownPlayers().stream()
                .map(id -> Map.entry(id, balance(UUID.fromString(id))))
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).limit(5).collect(Collectors.toList());
        List<Map.Entry<String, Integer>> killers = getKnownPlayers().stream()
                .map(id -> Map.entry(id, stat(UUID.fromString(id), "kills")))
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(5).collect(Collectors.toList());
        List<String> richLore = new ArrayList<>();
        for (int i = 0; i < richest.size(); i++) richLore.add("&e#" + (i + 1) + " &f" + playerName(UUID.fromString(richest.get(i).getKey())) + " &7- &a" + money(richest.get(i).getValue()));
        List<String> killLore = new ArrayList<>();
        for (int i = 0; i < killers.size(); i++) killLore.add("&e#" + (i + 1) + " &f" + playerName(UUID.fromString(killers.get(i).getKey())) + " &7- &c" + killers.get(i).getValue() + " kills");
        inv.setItem(20, button(Material.GOLD_INGOT, "&6&lRICHEST PLAYERS", richLore.toArray(String[]::new)));
        inv.setItem(24, button(Material.PLAYER_HEAD, "&c&lTOP KILLS", killLore.toArray(String[]::new)));
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openAuctionMenu(Player player) {
        SkillMenuHolder holder = createMenu("ah", 54, getConfig().getString("ui.auction-title", "&9&lSKILL SMP &8| &fAuction House"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.PAPER, "&6&lAUCTION HOUSE", "&7Buy listed items from other players.", "&7List an item with &f/ah sell <price>"));
        ConfigurationSection auctions = data.getConfigurationSection("auctions");
        int slot = 10;
        if (auctions != null) {
            for (String id : auctions.getKeys(false)) {
                if (slot > 43) break;
                String owner = auctions.getString(id + ".owner", "?");
                double price = auctions.getDouble(id + ".price", 0);
                ItemStack listed = deserializeItem(auctions.getString(id + ".item", ""));
                if (listed == null || isCombatItem(listed.getType())) continue;
                ItemStack display = listed.clone();
                ItemMeta meta = display.getItemMeta();
                List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
                lore.add(color("&7Seller: &f" + owner));
                lore.add(color("&7Price: &e" + money(price)));
                lore.add(color(owner.equalsIgnoreCase(player.getName()) ? "&cClick to cancel your listing" : "&aClick to buy"));
                meta.setLore(lore);
                meta.getPersistentDataContainer().set(auctionKey, PersistentDataType.STRING, id);
                display.setItemMeta(meta);
                inv.setItem(slot++, display);
            }
        }
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    private void openAdminMenu(Player player) {
        if (!isAdmin(player)) {
            msg(player, "&cYou do not have admin access.");
            return;
        }
        SkillMenuHolder holder = createMenu("admin", 54, getConfig().getString("ui.admin-title", "&9&lSKILL SMP &8| &cAdmin Panel"));
        Inventory inv = holder.getInventory();
        fill(inv);
        inv.setItem(4, button(Material.COMMAND_BLOCK, "&9&lSKILL SMP &cADMIN PANEL", "&7Manage the server from this control centre.", "&7Only trusted admins and the owner can open it."));
        inv.setItem(10, tagAction(button(Material.REDSTONE, "&e&lRELOAD CONFIG", "&7Reload menus, shop, kits and crate settings"), "admin:reload"));
        inv.setItem(12, button(Material.EMERALD, "&a&lSHOP EDITOR", "&7Add: &f/skadmin shop add <MATERIAL> <price>", "&7Remove: &f/skadmin shop remove <MATERIAL>"));
        inv.setItem(14, button(Material.CHEST, "&6&lCRATE KEYS", "&7Give: &f/crates give <player> <crate> [amount]", "&7Rewards are selected, not random."));
        inv.setItem(16, button(Material.GOLD_INGOT, "&e&lECONOMY TOOLS", "&7Set: &f/skadmin balance <player> <amount>", "&7Paying players: &f/pay <player> <amount>"));
        inv.setItem(28, button(Material.BOOK, "&b&lKIT CUSTOMIZATION", "&7Create/remove: &f/skadmin kit create|remove <name>", "&7Edit rewards: &f/skadmin kit add|remove <name> <MATERIAL:amount>", "&7Then click Reload Config."));
        inv.setItem(30, button(Material.PAPER, "&d&lCRATE EDITOR", "&7Add crate: &f/skadmin crate create <name>", "&7Remove crate: &f/skadmin crate remove <name>", "&7Reward: &f/skadmin crate add|remove <name> <MATERIAL:amount>"));
        inv.setItem(32, tagAction(button(Material.BEACON, "&c&lGIVE YOURSELF MENU ITEM", "&7Restore your protected compass"), "admin:compass"));
        inv.setItem(34, button(Material.BELL, "&6&lSERVER BROADCAST", "&7Use: &f/skadmin broadcast <message>"));
        inv.setItem(36, button(Material.HOPPER, "&e&lSELL PRICE EDITOR", "&7Add: &f/skadmin sell add <MATERIAL> <price>", "&7Remove: &f/skadmin sell remove <MATERIAL>"));
        inv.setItem(38, button(Material.REPEATER, "&b&lSERVER SETTINGS", "&7Use: &f/skadmin setting <key> <value>", "&7Keys: starting-balance, max-homes, rtp-radius,", "&7rtp-cooldown, money-symbol"));
        inv.setItem(40, button(Material.AMETHYST_SHARD, "&d&lSHARD ADMIN", "&7Use: &f/skadmin shards <player> <amount>"));
        inv.setItem(41, button(Material.IRON_PICKAXE, "&b&lJOBS CONFIG", "&7Edit jobs.rewards in config.yml"));
        if (isOwner(player)) inv.setItem(42, button(Material.NAME_TAG, "&c&lOWNER ROLE CONTROL", "&7Promote: &f/tag <player> add admin", "&7Remove: &f/tag <player> remove admin"));
        inv.setItem(49, tagAction(button(Material.ARROW, "&cBack", "&7Return to the main menu"), "main"));
        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof SkillMenuHolder holder)) {
            boolean hotbarCompass = false;
            if (event.getWhoClicked() instanceof Player clicker && event.getHotbarButton() >= 0) {
                hotbarCompass = isMenuCompass(clicker.getInventory().getItem(event.getHotbarButton()));
            }
            if (isMenuCompass(event.getCurrentItem()) || isMenuCompass(event.getCursor()) || hotbarCompass) event.setCancelled(true);
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) return;
        String clickAction = action(clicked);
        String clickTarget = target(clicked);
        String kind = holder.getKind();
        long clickNow = System.currentTimeMillis();
        long lastClick = menuActionDebounce.getOrDefault(player.getUniqueId(), 0L);
        if (clickNow - lastClick < 300L) return;
        menuActionDebounce.put(player.getUniqueId(), clickNow);

        if (kind.equals("main")) {
            if (clickAction == null) return;
            switch (clickAction) {
                case "tpa" -> openTpaMenu(player);
                case "homes" -> openHomesMenu(player);
                case "shop" -> openShopMenu(player);
                case "crates" -> openCratesMenu(player);
                case "rtp" -> randomTeleport(player);
                case "wallet" -> openWalletMenu(player);
                case "ah" -> openAuctionMenu(player);
                case "kits" -> openKitsMenu(player);
                case "leaderboards" -> openLeaderboardMenu(player);
                case "jobs" -> openJobsMenu(player);
                case "teams" -> openTeamsMenu(player);
                case "shards" -> openShardShop(player);
                case "admin" -> openAdminMenu(player);
            }
            return;
        }
        if (kind.equals("tpa")) {
            if (clickTarget != null) {
                try {
                    Player targetPlayer = Bukkit.getPlayer(UUID.fromString(clickTarget));
                    if (targetPlayer != null) sendTpa(player, targetPlayer);
                    else msg(player, "&cThat player is no longer online.");
                } catch (IllegalArgumentException ignored) { }
            } else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.equals("homes")) {
            if (clickTarget != null) teleportHome(player, clickTarget);
            else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.equals("shop")) {
            if (clickAction != null && clickAction.startsWith("buy:")) buyItem(player, clickAction.substring(4));
            else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.equals("kits")) {
            if (clickAction != null && clickAction.startsWith("kit:")) claimKit(player, clickAction.substring(4));
            else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.equals("crates")) {
            if (clickAction != null && clickAction.startsWith("crate:")) openCrateRewards(player, clickAction.substring(6));
            else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.startsWith("crate-rewards:")) {
            if (clickAction != null && clickAction.startsWith("crate-roll:")) rollCrate(player, clickAction.substring(11));
            else if ("crates".equals(clickAction)) openCratesMenu(player);
            return;
        }
        if (kind.equals("wallet") || kind.equals("leaderboards") || kind.equals("ah")) {
            if ("main".equals(clickAction)) openMainMenu(player);
            if (kind.equals("ah") && clicked.hasItemMeta()) {
                String auctionId = clicked.getItemMeta().getPersistentDataContainer().get(auctionKey, PersistentDataType.STRING);
                if (auctionId != null) handleAuctionClick(player, auctionId);
            }
            return;
        }
        if (kind.equals("jobs")) {
            if (clickAction != null && clickAction.startsWith("job:")) handleJobs(player,new String[]{clickAction.substring(4)});
            else if ("main".equals(clickAction)) openMainMenu(player);
            return;
        }
        if (kind.equals("teams")) { if ("main".equals(clickAction)) openMainMenu(player); return; }
        if (kind.equals("shardshop")) { if(clickAction!=null && clickAction.startsWith("shard-buy:")) buyShardOffer(player,clickAction.substring(10)); else if("main".equals(clickAction)) openMainMenu(player); return; }
        if (kind.equals("admin")) {
            if (clickAction == null) return;
            switch (clickAction) {
                case "main" -> openMainMenu(player);
                case "admin:reload" -> {
                    if (isAdmin(player)) {
                        reloadConfig();
                        msg(player, "&aConfiguration reloaded.");
                        openAdminMenu(player);
                    }
                }
                case "admin:compass" -> {
                    giveMenuCompass(player);
                    msg(player, "&aYour protected menu compass has been restored.");
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Jobs, shards, teams and Ender Chest (Geyser-compatible server menus)
    // ---------------------------------------------------------------------

    private int shards(UUID uuid) { return data.getInt("players." + uuid + ".shards", 0); }
    private void addShards(UUID uuid, int amount) {
        if (amount <= 0) return;
        data.set("players." + uuid + ".shards", Math.min(2_000_000_000L, (long) shards(uuid) + amount));
        saveData();
    }
    private void openJobsMenu(Player player) {
        SkillMenuHolder holder = createMenu("jobs", 54, "&9&lSKILL SMP &8| &fJobs");
        Inventory inv = holder.getInventory(); fill(inv);
        String[] jobs = {"miner", "farmer", "hunter", "builder"};
        Material[] icons = {Material.IRON_PICKAXE, Material.WHEAT, Material.BOW, Material.BRICKS};
        for (int i=0;i<jobs.length;i++) {
            String job=jobs[i]; String active=data.getString("players."+player.getUniqueId()+".job", "none");
            inv.setItem(20+i*2, tagAction(button(icons[i], "&b&l"+pretty(job), "&7Earn money and shards by working", "&7Status: "+(active.equals(job)?"&aACTIVE":"&eClick to select")), "job:"+job));
        }
        inv.setItem(4, button(Material.EXPERIENCE_BOTTLE,"&b&lJOB BOARD","&7Choose one active job at a time.","&7Earn rewards by mining, farming and hunting."));
        inv.setItem(49, tagAction(button(Material.ARROW,"&cBack"),"main")); player.openInventory(inv);
    }
    private void openShardShop(Player player) {
        SkillMenuHolder holder=createMenu("shardshop",54,"&9&lSKILL SMP &8| &dShard Shop"); Inventory inv=holder.getInventory(); fill(inv);
        inv.setItem(4,button(Material.AMETHYST_SHARD,"&d&lSHARD EXCHANGE","&7Your shards: &f"+shards(player.getUniqueId()),"&7Spend shards on configured rewards."));
        ConfigurationSection offers=getConfig().getConfigurationSection("shard-shop.items"); int slot=10;
        if(offers!=null) for(String key:offers.getKeys(false)) { if(slot>43) break; Material mat=Material.matchMaterial(key); int cost=offers.getInt(key+".cost",-1); int amount=offers.getInt(key+".amount",1); if(mat==null || mat.isAir() || cost<=0 || amount<1) continue; inv.setItem(slot++,tagAction(button(mat,"&d"+pretty(key),"&7Cost: &f"+cost+" shards","&7Amount: &f"+amount,"&eClick to purchase"),"shard-buy:"+key)); }
        inv.setItem(49,tagAction(button(Material.ARROW,"&cBack"),"main")); player.openInventory(inv);
    }
    private void buyShardOffer(Player player,String key) {
        String path="shard-shop.items."+key; Material mat=Material.matchMaterial(key); int cost=getConfig().getInt(path+".cost",-1), amount=getConfig().getInt(path+".amount",1);
        if(mat==null || mat.isAir() || cost<=0 || amount<1) { msg(player,"&cThis offer is unavailable."); return; }
        if(shards(player.getUniqueId())<cost) { msg(player,"&cNot enough shards. You need "+cost+"."); return; }
        data.set("players."+player.getUniqueId()+".shards",shards(player.getUniqueId())-cost); saveData();
        Map<Integer,ItemStack> leftovers=player.getInventory().addItem(new ItemStack(mat,amount)); leftovers.values().forEach(st->player.getWorld().dropItemNaturally(player.getLocation(),st));
        msg(player,"&aPurchased &f"+amount+"x "+pretty(key)+" &afor &d"+cost+" shards."); openShardShop(player);
    }

    private void openTeamsMenu(Player player) {
        String team=data.getString("teams.members."+player.getUniqueId());
        SkillMenuHolder holder=createMenu("teams",27,"&9&lSKILL SMP &8| &fTeams"); Inventory inv=holder.getInventory(); fill(inv);
        inv.setItem(11,button(Material.NAME_TAG,"&b&lYOUR TEAM",team==null?"&7You are not in a team.":"&7Team: &f"+team));
        inv.setItem(13,button(Material.WRITABLE_BOOK,"&e&lTEAM COMMANDS","&f/team create <name>","&f/team invite <player>","&f/team accept","&f/team leave","&f/team info"));
        inv.setItem(15,button(Material.PLAYER_HEAD,"&a&lTEAM INVITE","&7Use /team invite <player>"));
        inv.setItem(22,tagAction(button(Material.ARROW,"&cBack"),"main")); player.openInventory(inv);
    }
    private void handleJobs(CommandSender sender, String[] args) {
        if (!(sender instanceof Player p)) { consoleOnlyPlayer(sender); return; }
        if (args.length==0) { openJobsMenu(p); return; }
        String job=args[0].toLowerCase(Locale.ROOT);
        if (!Set.of("miner","farmer","hunter","builder").contains(job)) { msg(p,"&cJobs: miner, farmer, hunter, builder. Use /jobs <name>."); return; }
        data.set("players."+p.getUniqueId()+".job",job); saveData(); msg(p,"&aYour active job is now &b"+pretty(job)+"&a.");
    }
    private void handleTeam(CommandSender sender,String[] args) {
        if (!(sender instanceof Player p)) { consoleOnlyPlayer(sender); return; }
        if (args.length==0) { openTeamsMenu(p); return; }
        String sub=args[0].toLowerCase(Locale.ROOT), base="teams.";
        String team=data.getString(base+"members."+p.getUniqueId());
        switch(sub) {
            case "create" -> {
                if(args.length!=2 || !args[1].matches("[A-Za-z0-9_]{3,16}")) { msg(p,"&cUsage: /team create <3-16 character name>"); return; }
                if(team!=null) { msg(p,"&cLeave your current team first."); return; }
                String name=args[1].toLowerCase(Locale.ROOT);
                if(data.contains(base+"data."+name)) { msg(p,"&cThat team already exists."); return; }
                data.set(base+"data."+name+".owner",p.getUniqueId().toString()); data.set(base+"data."+name+".members",List.of(p.getUniqueId().toString())); data.set(base+"members."+p.getUniqueId(),name); saveData(); msg(p,"&aCreated team &b"+name+"&a.");
            }
            case "invite" -> {
                if(args.length!=2 || team==null) { msg(p,"&cUsage: /team invite <player> (you must be in a team)"); return; }
                if(!data.getString(base+"data."+team+".owner","").equals(p.getUniqueId().toString())) { msg(p,"&cOnly the team owner can invite."); return; }
                Player target=Bukkit.getPlayerExact(args[1]); if(target==null || target.equals(p)) { msg(p,"&cPlayer must be online and cannot be you."); return; }
                if(data.contains(base+"members."+target.getUniqueId())) { msg(p,"&cThat player is already in a team."); return; }
                teamInvites.put(target.getUniqueId(),p.getUniqueId()); msg(p,"&aInvite sent to "+target.getName()+"."); msg(target,"&b"+p.getName()+" &7invited you to team &f"+team+"&7. Type &f/team accept&7.");
            }
            case "accept" -> {
                UUID owner=teamInvites.remove(p.getUniqueId()); if(owner==null) { msg(p,"&cNo pending team invite."); return; }
                String invitedTeam=data.getString(base+"members."+owner); if(invitedTeam==null) { msg(p,"&cThat team no longer exists."); return; }
                data.set(base+"members."+p.getUniqueId(),invitedTeam); List<String> members=data.getStringList(base+"data."+invitedTeam+".members"); members.add(p.getUniqueId().toString()); data.set(base+"data."+invitedTeam+".members",members); saveData(); msg(p,"&aYou joined team &b"+invitedTeam+"&a.");
            }
            case "leave" -> {
                if(team==null) { msg(p,"&cYou are not in a team."); return; }
                if(data.getString(base+"data."+team+".owner","").equals(p.getUniqueId().toString())) { msg(p,"&cTeam owner cannot leave. Disbanding is not available yet."); return; }
                List<String> members=data.getStringList(base+"data."+team+".members"); members.remove(p.getUniqueId().toString()); data.set(base+"data."+team+".members",members); data.set(base+"members."+p.getUniqueId(),null); saveData(); msg(p,"&aYou left team &f"+team+"&a.");
            }
            case "info" -> { if(team==null) msg(p,"&7You are not in a team."); else msg(p,"&bTeam: &f"+team+" &7Members: &f"+data.getStringList(base+"data."+team+".members").size()); }
            default -> msg(p,"&c/team <create|invite|accept|leave|info>");
        }
    }
    private void jobReward(Player p,String category) {
        UUID id=p.getUniqueId();
        String active=data.getString("players."+id+".job","none");
        long now=System.currentTimeMillis();
        long cooldown=Math.max(0L,getConfig().getLong("jobs.reward-cooldown-millis",750L));
        if(active.equals(category) && now-jobRewardCooldowns.getOrDefault(id,0L)>=cooldown) {
            double reward=getConfig().getDouble("jobs.rewards."+category+".money",1.0);
            int shardReward=getConfig().getInt("jobs.rewards."+category+".shards",1);
            data.set("players."+id+".balance",balance(id)+Math.max(0.0,reward));
            data.set("players."+id+".shards",Math.min(2_000_000_000L,(long)shards(id)+Math.max(0,shardReward)));
            jobRewardCooldowns.put(id,now); saveData();
        }
    }
    @EventHandler(ignoreCancelled = true) public void onJobBlockBreak(BlockBreakEvent event) {
        Material type=event.getBlock().getType();
        if(type.name().endsWith("ORE") || type==Material.STONE || type==Material.DEEPSLATE || type==Material.COBBLESTONE) jobReward(event.getPlayer(),"miner");
        if(type==Material.WHEAT || type==Material.CARROTS || type==Material.POTATOES || type==Material.BEETROOTS || type==Material.MELON || type==Material.PUMPKIN) jobReward(event.getPlayer(),"farmer");
        if(type.name().contains("LOG") || type.name().contains("PLANKS") || type==Material.BRICKS) jobReward(event.getPlayer(),"builder");
    }
    @EventHandler public void onJobMobKill(EntityDeathEvent event) {
        Player killer=event.getEntity().getKiller(); if(killer!=null && event.getEntity() instanceof org.bukkit.entity.Monster) jobReward(killer,"hunter");
    }

    // ---------------------------------------------------------------------
    // Commands
    // ---------------------------------------------------------------------

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        switch (name) {
            case "skill" -> {
                if (sender instanceof Player player) openMainMenu(player);
                else msg(sender, "&7Use this command in-game.");
            }
            case "tpa" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                if (args.length != 1) { msg(player, "&cUsage: /tpa <player>"); return true; }
                Player targetPlayer = Bukkit.getPlayerExact(args[0]);
                if (targetPlayer == null) { msg(player, "&cThat player is not online."); return true; }
                sendTpa(player, targetPlayer);
            }
            case "tpaccept" -> acceptTpa(sender);
            case "tpdeny" -> denyTpa(sender);
            case "sethome" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                setHome(player, args.length == 0 ? "home" : args[0]);
            }
            case "home" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                if (args.length == 0) openHomesMenu(player); else teleportHome(player, args[0]);
            }
            case "homes" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                openHomesMenu(player);
            }
            case "delhome" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                if (args.length != 1) { msg(player, "&cUsage: /delhome <name>"); return true; }
                String homeName = safeName(args[0]);
                if (homeName == null) { msg(player, "&cInvalid home name."); return true; }
                String path = "homes." + player.getUniqueId() + "." + homeName;
                if (!data.contains(path)) msg(player, "&cHome not found.");
                else { data.set(path, null); saveData(); msg(player, "&aHome deleted."); }
            }
            case "kits" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                openKitsMenu(player);
            }
            case "kit" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                if (args.length == 0) openKitsMenu(player); else claimKit(player, args[0]);
            }
            case "crates" -> handleCratesCommand(sender, args);
            case "rtp" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                randomTeleport(player);
            }
            case "pay" -> handlePay(sender, args);
            case "bal", "money" -> handleBalance(sender, args);
            case "shop" -> {
                if (!(sender instanceof Player player)) return consoleOnlyPlayer(sender);
                openShopMenu(player);
            }
            case "sell" -> handleSell(sender, args);
            case "ah" -> handleAuctionCommand(sender, args);
            case "tag" -> handleTag(sender, args);
            case "skadmin" -> handleAdminCommand(sender, args);
            case "jobs" -> handleJobs(sender,args);
            case "shards" -> { if (sender instanceof Player p) msg(p,"&dYour shards: &f"+shards(p.getUniqueId())); else msg(sender,"&7Shards are player-only."); }
            case "shardshop" -> { if(sender instanceof Player p) openShardShop(p); else msg(sender,"&7Player-only command."); }
            case "team" -> handleTeam(sender,args);
            case "enderchest" -> { if (!(sender instanceof Player p)) return consoleOnlyPlayer(sender); p.openInventory(p.getEnderChest()); }
            case "leaderboard" -> {
                if (args.length == 0 || !(args[0].equalsIgnoreCase("money") || args[0].equalsIgnoreCase("kills"))) {
                    msg(sender, "&cUsage: /leaderboard <money|kills>"); return true;
                }
                if (sender instanceof Player player) openLeaderboardMenu(player);
                else printLeaderboard(sender, args[0]);
            }
            default -> { return false; }
        }
        return true;
    }

    private boolean consoleOnlyPlayer(CommandSender sender) {
        msg(sender, "&cThis command can only be used in-game.");
        return true;
    }

    private void sendTpa(Player requester, Player targetPlayer) {
        if (requester.equals(targetPlayer)) { msg(requester, "&cYou cannot send a request to yourself."); return; }
        tpaRequests.put(targetPlayer.getUniqueId(), requester.getUniqueId());
        msg(requester, "&aTeleport request sent to &f" + targetPlayer.getName() + "&a.");
        msg(targetPlayer, "&b" + requester.getName() + " &7wants to teleport to you. Use &f/tpaccept &7or &f/tpdeny&7.");
        long expiry = Math.max(10L, getConfig().getLong("server.tpa-expiry-seconds", 60L));
        Bukkit.getScheduler().runTaskLater(this, () -> {
            UUID current = tpaRequests.get(targetPlayer.getUniqueId());
            if (requester.getUniqueId().equals(current)) {
                tpaRequests.remove(targetPlayer.getUniqueId());
                if (requester.isOnline()) msg(requester, "&cYour TPA request expired.");
                if (targetPlayer.isOnline()) msg(targetPlayer, "&7The teleport request expired.");
            }
        }, expiry * 20L);
    }

    private void acceptTpa(CommandSender sender) {
        if (!(sender instanceof Player targetPlayer)) { consoleOnlyPlayer(sender); return; }
        UUID requesterId = tpaRequests.remove(targetPlayer.getUniqueId());
        if (requesterId == null) { msg(targetPlayer, "&cYou have no pending teleport requests."); return; }
        Player requester = Bukkit.getPlayer(requesterId);
        if (requester == null) { msg(targetPlayer, "&cThat player is no longer online."); return; }
        requester.teleport(targetPlayer.getLocation());
        msg(requester, "&aTeleport request accepted.");
        msg(targetPlayer, "&aYou accepted " + requester.getName() + "'s request.");
    }

    private void denyTpa(CommandSender sender) {
        if (!(sender instanceof Player targetPlayer)) { consoleOnlyPlayer(sender); return; }
        UUID requesterId = tpaRequests.remove(targetPlayer.getUniqueId());
        if (requesterId == null) { msg(targetPlayer, "&cYou have no pending teleport requests."); return; }
        Player requester = Bukkit.getPlayer(requesterId);
        msg(targetPlayer, "&7Teleport request denied.");
        if (requester != null) msg(requester, "&cYour teleport request was denied.");
    }

    private String safeName(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,16}")) return null;
        return value.toLowerCase(Locale.ROOT);
    }

    private void setHome(Player player, String requestedName) {
        if (requestedName == null || !requestedName.matches("[A-Za-z0-9_-]{1,16}")) {
            msg(player, "&cHome names must be 1-16 letters, numbers, _ or -."); return;
        }
        String name = safeName(requestedName);
        if (name == null) { msg(player, "&cInvalid home name."); return; }
        String base = "homes." + player.getUniqueId();
        ConfigurationSection homes = data.getConfigurationSection(base);
        int count = homes == null ? 0 : homes.getKeys(false).size();
        int max = Math.max(1, getConfig().getInt("server.max-homes", 5));
        if (!data.contains(base + "." + name) && count >= max) {
            msg(player, "&cYou have reached your home limit (&f" + max + "&c)."); return;
        }
        Location loc = player.getLocation();
        String path = base + "." + name;
        data.set(path + ".world", loc.getWorld().getName());
        data.set(path + ".x", loc.getX());
        data.set(path + ".y", loc.getY());
        data.set(path + ".z", loc.getZ());
        data.set(path + ".yaw", loc.getYaw());
        data.set(path + ".pitch", loc.getPitch());
        saveData();
        msg(player, "&aHome &f" + name + " &asaved.");
    }

    private void teleportHome(Player player, String requestedName) {
        String name = safeName(requestedName);
        if (name == null) { msg(player, "&cInvalid home name."); return; }
        String path = "homes." + player.getUniqueId() + "." + name;
        if (!data.contains(path + ".world")) { msg(player, "&cHome not found. Use /homes to see your homes."); return; }
        World world = Bukkit.getWorld(data.getString(path + ".world", "world"));
        if (world == null) { msg(player, "&cThe home world is not loaded."); return; }
        Location loc = new Location(world, data.getDouble(path + ".x"), data.getDouble(path + ".y"), data.getDouble(path + ".z"),
                (float) data.getDouble(path + ".yaw"), (float) data.getDouble(path + ".pitch"));
        if (player.teleport(loc)) msg(player, "&aTeleported to home &f" + name + "&a.");
        else msg(player, "&cTeleport was cancelled by another plugin.");
    }

    private void randomTeleport(Player player) {
        if (!rtpInProgress.add(player.getUniqueId())) { msg(player, "&cRTP is already processing. Please wait."); return; }
        long now = System.currentTimeMillis() / 1000L;
        long cooldown = getConfig().getLong("server.rtp.cooldown-seconds", 300L);
        long last = rtpCooldowns.getOrDefault(player.getUniqueId(), 0L);
        long left = cooldown - (now - last);
        if (left > 0 && !player.hasPermission("skillsmp.bypass.rtp")) {
            msg(player, "&cRTP cooldown: &f" + formatDuration(left)); rtpInProgress.remove(player.getUniqueId()); return;
        }
        World world = player.getWorld();
        int radius = Math.max(100, getConfig().getInt("server.rtp.radius", 5000));
        int minRadius = Math.max(0, Math.min(radius - 1, getConfig().getInt("server.rtp.min-radius", 300)));
        for (int attempt = 0; attempt < 45; attempt++) {
            int x = RANDOM.nextInt(radius * 2 + 1) - radius;
            int z = RANDOM.nextInt(radius * 2 + 1) - radius;
            if (Math.abs(x) < minRadius && Math.abs(z) < minRadius) continue;
            int worldX = world.getSpawnLocation().getBlockX() + x;
            int worldZ = world.getSpawnLocation().getBlockZ() + z;
            int y = world.getHighestBlockYAt(worldX, worldZ);
            if (y < world.getMinHeight() + 1 || y >= world.getMaxHeight() - 2) continue;
            Block floor = world.getBlockAt(worldX, y, worldZ);
            Block feet = world.getBlockAt(worldX, y + 1, worldZ);
            Block head = world.getBlockAt(worldX, y + 2, worldZ);
            if (!floor.getType().isSolid() || floor.isLiquid() || UNSAFE_RTP_FLOOR.contains(floor.getType())
                    || feet.getType().isSolid() || head.getType().isSolid() || feet.isLiquid() || head.isLiquid()) continue;
            String previousWorld = data.getString("players." + player.getUniqueId() + ".last-rtp.world", "");
            double previousX = data.getDouble("players." + player.getUniqueId() + ".last-rtp.x", Double.NaN);
            double previousZ = data.getDouble("players." + player.getUniqueId() + ".last-rtp.z", Double.NaN);
            if (world.getName().equals(previousWorld) && Double.isFinite(previousX) && Double.isFinite(previousZ)
                    && Math.pow(worldX + 0.5 - previousX, 2) + Math.pow(worldZ + 0.5 - previousZ, 2) < 10000.0) continue;
            Location destination = new Location(world, worldX + 0.5, y + 1.05, worldZ + 0.5);
            boolean moved = player.teleport(destination);
            if (moved) {
                rtpCooldowns.put(player.getUniqueId(), now);
                String rtpPath = "players." + player.getUniqueId() + ".last-rtp";
                data.set(rtpPath + ".world", world.getName()); data.set(rtpPath + ".x", destination.getX()); data.set(rtpPath + ".z", destination.getZ()); saveData();
                msg(player, "&aYou were teleported to a random safe location.");
            } else msg(player, "&cTeleport was cancelled. Please try again.");
            rtpInProgress.remove(player.getUniqueId());
            return;
        }
        rtpInProgress.remove(player.getUniqueId());
        msg(player, "&cCould not find a safe location. Try again.");
    }

    private void handlePay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { consoleOnlyPlayer(sender); return; }
        if (args.length != 2) { msg(player, "&cUsage: /pay <player> <amount>"); return; }
        Player recipient = Bukkit.getPlayerExact(args[0]);
        if (recipient == null) { msg(player, "&cThat player is not online."); return; }
        if (recipient.equals(player)) { msg(player, "&cYou cannot pay yourself."); return; }
        double amount;
        try { amount = Double.parseDouble(args[1]); } catch (NumberFormatException ex) { msg(player, "&cEnter a valid amount."); return; }
        if (!Double.isFinite(amount) || amount <= 0 || amount > 1_000_000_000) { msg(player, "&cAmount must be greater than zero."); return; }
        if (balance(player.getUniqueId()) < amount) { msg(player, "&cYou do not have enough money."); return; }
        data.set("players." + player.getUniqueId() + ".balance", balance(player.getUniqueId()) - amount);
        data.set("players." + recipient.getUniqueId() + ".balance", balance(recipient.getUniqueId()) + amount);
        saveData();
        msg(player, "&aYou paid &f" + recipient.getName() + " &a" + money(amount) + ".");
        msg(recipient, "&aYou received &f" + money(amount) + " &afrom &f" + player.getName() + "&a.");
    }

    private void handleBalance(CommandSender sender, String[] args) {
        if (args.length > 0 && sender instanceof Player player && !isAdmin(player)) {
            Player targetPlayer = Bukkit.getPlayerExact(args[0]);
            if (targetPlayer == null) { msg(sender, "&cThat player is not online."); return; }
            msg(sender, "&f" + targetPlayer.getName() + "&7's balance: &e" + money(balance(targetPlayer.getUniqueId())));
            return;
        }
        if (args.length > 0 && !(sender instanceof Player)) {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(args[0]);
            msg(sender, "&f" + (offline.getName() == null ? args[0] : offline.getName()) + "&7's balance: &e" + money(balance(offline.getUniqueId())));
            return;
        }
        if (sender instanceof Player player) msg(sender, "&7Your balance: &e" + money(balance(player.getUniqueId())));
        else msg(sender, "&7Usage: /bal <player>");
    }

    private void buyItem(Player player, String materialName) {
        Material material = Material.matchMaterial(materialName);
        if (material == null || material.isAir() || isCombatItem(material)) { msg(player, "&cThat shop item is invalid."); return; }
        String path = "shop.items." + material.name();
        if (!getConfig().contains(path)) { msg(player, "&cThat item is no longer available."); return; }
        double price = getConfig().getDouble(path);
        if (balance(player.getUniqueId()) < price) { msg(player, "&cNot enough money. Cost: &e" + money(price)); return; }
        setBalance(player.getUniqueId(), balance(player.getUniqueId()) - price);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(new ItemStack(material, 1));
        if (!leftovers.isEmpty()) {
            setBalance(player.getUniqueId(), balance(player.getUniqueId()) + price);
            msg(player, "&cYour inventory is full. Purchase cancelled.");
            return;
        }
        msg(player, "&aPurchased &f" + pretty(material.name()) + " &afor &e" + money(price) + "&a.");
    }

    private void handleSell(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { consoleOnlyPlayer(sender); return; }
        boolean all = args.length > 0 && args[0].equalsIgnoreCase("all");
        double total = 0;
        int sold = 0;
        if (all) {
            for (int slot = 0; slot < player.getInventory().getStorageContents().length; slot++) {
                ItemStack item = player.getInventory().getItem(slot);
                if (item == null || item.getType().isAir() || isCombatItem(item.getType())) continue;
                double unit = getConfig().getDouble("sell-prices." + item.getType().name(), -1);
                if (unit <= 0) continue;
                int amount = item.getAmount();
                total += unit * amount;
                sold += amount;
                player.getInventory().setItem(slot, null);
            }
        } else {
            ItemStack item = player.getInventory().getItemInMainHand();
            if (item.getType().isAir() || isCombatItem(item.getType())) { msg(player, "&cHold a supported trade item to sell it, or use /sell all."); return; }
            double unit = getConfig().getDouble("sell-prices." + item.getType().name(), -1);
            if (unit <= 0) { msg(player, "&cThe item in your hand cannot be sold."); return; }
            sold = item.getAmount();
            total = unit * sold;
            player.getInventory().setItemInMainHand(null);
        }
        if (sold == 0 || total <= 0) { msg(player, "&cNo supported sellable items found."); return; }
        setBalance(player.getUniqueId(), balance(player.getUniqueId()) + total);
        msg(player, "&aSold &f" + sold + " &aitems for &e" + money(total) + "&a.");
    }

    private void claimKit(Player player, String kit) {
        if (kit == null || !kit.matches("[A-Za-z0-9_-]{1,20}")) { msg(player, "&cInvalid kit name."); return; }
        kit = kit.toLowerCase(Locale.ROOT);
        String path = "kits." + kit;
        ConfigurationSection section = getConfig().getConfigurationSection(path);
        if (section == null) { msg(player, "&cUnknown kit. Use /kits to see available kits."); return; }
        long cooldown = Math.max(0, getConfig().getLong(path + ".cooldown-seconds", 0));
        String cooldownPath = "kit-cooldowns." + player.getUniqueId() + "." + kit;
        long now = System.currentTimeMillis() / 1000L;
        long left = cooldown - (now - data.getLong(cooldownPath, 0));
        if (left > 0) { msg(player, "&cThis kit is on cooldown for &f" + formatDuration(left) + "&c."); return; }
        List<String> entries = getConfig().getStringList(path + ".items");
        if (entries.isEmpty()) { msg(player, "&cThis kit has no items configured."); return; }
        List<ItemStack> reward = new ArrayList<>();
        for (String entry : entries) {
            String[] parts = entry.split(":");
            Material material = Material.matchMaterial(parts[0]);
            if (material == null || material.isAir() || isCombatItem(material)) continue;
            int amount = 1;
            if (parts.length > 1) {
                try { amount = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) { amount = 1; }
            }
            if (amount > 0) reward.add(new ItemStack(material, Math.min(amount, material.getMaxStackSize())));
        }
        if (reward.isEmpty()) { msg(player, "&cNo valid items are configured for this kit."); return; }
        for (ItemStack item : reward) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
            leftover.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
        }
        data.set(cooldownPath, now);
        saveData();
        msg(player, "&aKit claimed: &f" + getConfig().getString(path + ".display-name", kit));
    }

    private ItemStack createCrateKey(String crate) {
        ItemStack key = new ItemStack(Material.TRIPWIRE_HOOK);
        ItemMeta meta = key.getItemMeta();
        meta.setDisplayName(color("&9&lSKILL SMP &8| &b" + getConfig().getString("crates." + crate + ".display-name", crate) + " Key"));
        meta.setLore(List.of(color("&7Right-click to choose a guaranteed reward."), color("&8Crate: " + crate)));
        meta.getPersistentDataContainer().set(crateKey, PersistentDataType.STRING, crate);
        key.setItemMeta(meta);
        return key;
    }

    private String getCrateType(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(crateKey, PersistentDataType.STRING);
    }

    private int countCrateKeys(Player player, String crate) {
        int count = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (crate.equals(getCrateType(item))) count += item.getAmount();
        }
        return count;
    }

    private boolean consumeCrateKey(Player player, String crate) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (crate.equals(getCrateType(item))) {
                if (item.getAmount() <= 1) player.getInventory().setItem(slot, null);
                else item.setAmount(item.getAmount() - 1);
                return true;
            }
        }
        return false;
    }

    private void claimCrateReward(Player player, String crate, String materialName, String amountText) {
        List<String> rewards = getConfig().getStringList("crates." + crate + ".rewards");
        String expected = materialName + ":" + amountText;
        boolean allowed = rewards.stream().anyMatch(line -> line.equalsIgnoreCase(expected));
        if (!allowed) { msg(player, "&cThat reward is no longer configured."); return; }
        Material material = Material.matchMaterial(materialName);
        int amount;
        try { amount = Integer.parseInt(amountText); } catch (NumberFormatException ex) { return; }
        if (material == null || material.isAir() || amount < 1 || isCombatItem(material)) return;
        if (!consumeCrateKey(player, crate)) { msg(player, "&cYou need a " + crate + " crate key."); openCratesMenu(player); return; }
        ItemStack reward = new ItemStack(material, amount);
        Map<Integer, ItemStack> leftovers = player.getInventory().addItem(reward);
        leftovers.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
        msg(player, "&aCrate reward claimed: &f" + amount + "x " + pretty(material.name()) + "&a.");
        player.closeInventory();
    }

    private void handleCratesCommand(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("give")) {
            if (!requireAdmin(sender)) return;
            if (args.length < 3) { msg(sender, "&cUsage: /crates give <player> <crate> [amount]"); return; }
            Player targetPlayer = Bukkit.getPlayerExact(args[1]);
            if (targetPlayer == null) { msg(sender, "&cThat player is not online."); return; }
            String crate = args[2].toLowerCase(Locale.ROOT);
            if (!crate.matches("[a-z0-9_-]{1,20}") || !getConfig().isConfigurationSection("crates." + crate)) { msg(sender, "&cUnknown crate type."); return; }
            int amount = 1;
            if (args.length > 3) {
                try { amount = Math.max(1, Math.min(64, Integer.parseInt(args[3]))); }
                catch (NumberFormatException ex) { msg(sender, "&cAmount must be a whole number."); return; }
            }
            ItemStack keys = createCrateKey(crate);
            keys.setAmount(amount);
            Map<Integer, ItemStack> leftovers = targetPlayer.getInventory().addItem(keys);
            leftovers.values().forEach(stack -> targetPlayer.getWorld().dropItemNaturally(targetPlayer.getLocation(), stack));
            msg(sender, "&aGave &f" + amount + " &a" + crate + " key(s) to &f" + targetPlayer.getName() + "&a.");
            msg(targetPlayer, "&aYou received &f" + amount + " &a" + crate + " crate key(s).");
            return;
        }
        if (sender instanceof Player player) openCratesMenu(player);
        else msg(sender, "&7Usage: /crates give <player> <crate> [amount]");
    }

    // ---------------------------------------------------------------------
    // Auction house (local server economy; no external gambling/payment)
    // ---------------------------------------------------------------------

    private String serializeItem(ItemStack item) {
        try {
            YamlConfiguration wrapper = new YamlConfiguration();
            wrapper.set("item", item);
            return java.util.Base64.getEncoder().encodeToString(wrapper.saveToString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            getLogger().warning("Could not serialize auction item: " + exception.getMessage());
            return "";
        }
    }

    private ItemStack deserializeItem(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            byte[] bytes = java.util.Base64.getDecoder().decode(value);
            YamlConfiguration wrapper = new YamlConfiguration();
            wrapper.loadFromString(new String(bytes, StandardCharsets.UTF_8));
            Object item = wrapper.get("item");
            return item instanceof ItemStack stack ? stack : null;
        } catch (Exception exception) {
            return null;
        }
    }

    private void handleAuctionCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) { consoleOnlyPlayer(sender); return; }
        if (args.length == 0) { openAuctionMenu(player); return; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "sell" -> {
                if (args.length != 2) { msg(player, "&cUsage: /ah sell <price>"); return; }
                double price;
                try { price = Double.parseDouble(args[1]); } catch (NumberFormatException ex) { msg(player, "&cEnter a valid price."); return; }
                if (!Double.isFinite(price) || price <= 0 || price > 1_000_000_000) { msg(player, "&cPrice must be greater than zero."); return; }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir() || isMenuCompass(hand) || getCrateType(hand) != null || isCombatItem(hand.getType())) { msg(player, "&cHold a supported trade item to list it."); return; }
                String id = UUID.randomUUID().toString().substring(0, 8);
                data.set("auctions." + id + ".owner", player.getName());
                data.set("auctions." + id + ".owner-uuid", player.getUniqueId().toString());
                data.set("auctions." + id + ".price", price);
                data.set("auctions." + id + ".item", serializeItem(hand.clone()));
                player.getInventory().setItemInMainHand(null);
                saveData();
                msg(player, "&aListed your item as &f#" + id + " &afor &e" + money(price) + "&a.");
            }
            case "buy" -> {
                if (args.length != 2 || !args[1].matches("[A-Za-z0-9_-]{1,32}")) { msg(player, "&cUsage: /ah buy <id>"); return; }
                handleAuctionClick(player, args[1]);
            }
            case "cancel" -> {
                if (args.length != 2 || !args[1].matches("[A-Za-z0-9_-]{1,32}")) { msg(player, "&cUsage: /ah cancel <id>"); return; }
                String path = "auctions." + args[1];
                if (!player.getUniqueId().toString().equals(data.getString(path + ".owner-uuid"))) { msg(player, "&cThat is not your listing."); return; }
                ItemStack item = deserializeItem(data.getString(path + ".item", ""));
                if (item != null) {
                    Map<Integer, ItemStack> leftovers = player.getInventory().addItem(item);
                    leftovers.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
                }
                data.set(path, null); saveData(); msg(player, "&aAuction listing cancelled.");
            }
            default -> msg(player, "&cUse /ah, /ah sell <price>, /ah buy <id> or /ah cancel <id>.");
        }
    }

    private void handleAuctionClick(Player buyer, String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,32}")) { msg(buyer, "&cInvalid auction ID."); return; }
        String path = "auctions." + id;
        if (!data.contains(path + ".owner-uuid")) { msg(buyer, "&cThat listing is no longer available."); openAuctionMenu(buyer); return; }
        String ownerUuid = data.getString(path + ".owner-uuid", "");
        if (buyer.getUniqueId().toString().equals(ownerUuid)) { msg(buyer, "&cYou cannot buy your own listing. Use /ah cancel " + id + " to cancel it."); return; }
        double price = data.getDouble(path + ".price", 0);
        if (price <= 0 || balance(buyer.getUniqueId()) < price) { msg(buyer, "&cYou do not have enough money."); return; }
        ItemStack item = deserializeItem(data.getString(path + ".item", ""));
        if (item == null || isCombatItem(item.getType())) { msg(buyer, "&cThis listing contains an unsupported item."); return; }
        UUID ownerId;
        try { ownerId = UUID.fromString(ownerUuid); } catch (IllegalArgumentException ex) { msg(buyer, "&cThis listing has invalid seller data."); return; }
        ItemStack[] inventorySnapshot = buyer.getInventory().getStorageContents();
        Map<Integer, ItemStack> leftovers = buyer.getInventory().addItem(item.clone());
        if (!leftovers.isEmpty()) {
            buyer.getInventory().setStorageContents(inventorySnapshot);
            msg(buyer, "&cYour inventory is full. Purchase cancelled.");
            return;
        }
        data.set("players." + buyer.getUniqueId() + ".balance", balance(buyer.getUniqueId()) - price);
        data.set("players." + ownerId + ".balance", balance(ownerId) + price);
        data.set(path, null);
        saveData();
        msg(buyer, "&aPurchased auction &f#" + id + " &afor &e" + money(price) + "&a.");
        Player owner = Bukkit.getPlayer(ownerId);
        if (owner != null) msg(owner, "&aYour auction &f#" + id + " &awas sold for &e" + money(price) + "&a.");
        buyer.closeInventory();
    }

    // ---------------------------------------------------------------------
    // Owner/admin management
    // ---------------------------------------------------------------------

    private boolean isCombatItem(Material material) {
        if (material == null) return false;
        String name = material.name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE")
                || name.equals("BOW") || name.equals("CROSSBOW") || name.equals("TRIDENT")
                || name.equals("MACE") || name.equals("SHIELD")
                || name.equals("ARROW") || name.equals("SPECTRAL_ARROW") || name.equals("TIPPED_ARROW");
    }

    private String normalizeItemSpec(String input) {
        if (input == null) return null;
        String[] parts = input.split(":");
        if (parts.length > 2) return null;
        Material material = Material.matchMaterial(parts[0]);
        if (material == null || material.isAir() || !material.isItem() || isCombatItem(material)) return null;
        int amount = 1;
        if (parts.length == 2) {
            try { amount = Integer.parseInt(parts[1]); } catch (NumberFormatException ex) { return null; }
        }
        if (amount < 1 || amount > 64) return null;
        return material.name() + ":" + amount;
    }

    private void handleTag(CommandSender sender, String[] args) {
        if (!requireOwner(sender)) return;
        if (args.length != 3 || !(args[1].equalsIgnoreCase("add") || args[1].equalsIgnoreCase("remove")) || !args[2].equalsIgnoreCase("admin")) {
            msg(sender, "&cUsage: /tag <player> <add|remove> admin"); return;
        }
        OfflinePlayer targetPlayer = Bukkit.getOfflinePlayer(args[0]);
        if (!targetPlayer.hasPlayedBefore() && !targetPlayer.isOnline()) { msg(sender, "&cThat player has not joined this server before."); return; }
        List<String> admins = new ArrayList<>(data.getStringList("admins"));
        String uuid = targetPlayer.getUniqueId().toString();
        if (args[1].equalsIgnoreCase("add")) {
            if (!admins.contains(uuid)) admins.add(uuid);
            data.set("admins", admins); saveData();
            msg(sender, "&aAdmin access granted to &f" + (targetPlayer.getName() == null ? args[0] : targetPlayer.getName()) + "&a.");
            if (targetPlayer.getPlayer() != null) msg(targetPlayer.getPlayer(), "&aYou have been granted SKILL SMP admin access.");
        } else {
            admins.remove(uuid); data.set("admins", admins); saveData();
            msg(sender, "&eAdmin access removed from &f" + (targetPlayer.getName() == null ? args[0] : targetPlayer.getName()) + "&e.");
            if (targetPlayer.getPlayer() != null) msg(targetPlayer.getPlayer(), "&cYour SKILL SMP admin access was removed.");
        }
    }

    private void handleAdminCommand(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) return;
        if (args.length == 0) {
            if (sender instanceof Player player) openAdminMenu(player);
            else msg(sender, "&7Usage: /skadmin <reload|balance|shop|kit|crate|broadcast>");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                reloadConfig();
                msg(sender, "&aSKILL SMP config reloaded.");
            }
            case "shards" -> {
                if (args.length != 3) { msg(sender, "&cUsage: /skadmin shards <player> <amount>"); return; }
                OfflinePlayer target=Bukkit.getOfflinePlayer(args[1]); int amount;
                try { amount=Integer.parseInt(args[2]); } catch(NumberFormatException ex) { msg(sender,"&cAmount must be a whole number."); return; }
                if(amount<0 || amount>2_000_000_000) { msg(sender,"&cAmount out of range."); return; }
                data.set("players."+target.getUniqueId()+".shards",amount); if(target.getName()!=null) data.set("players."+target.getUniqueId()+".name",target.getName()); saveData(); msg(sender,"&aSet shards for &f"+args[1]+" &ato &d"+amount+"&a.");
            }
            case "balance" -> {
                if (args.length != 3) { msg(sender, "&cUsage: /skadmin balance <player> <amount>"); return; }
                OfflinePlayer targetPlayer = Bukkit.getOfflinePlayer(args[1]);
                double amount;
                try { amount = Double.parseDouble(args[2]); } catch (NumberFormatException ex) { msg(sender, "&cEnter a valid amount."); return; }
                if (!Double.isFinite(amount) || amount < 0 || amount > 1_000_000_000) { msg(sender, "&cAmount must be between 0 and 1,000,000,000."); return; }
                setBalance(targetPlayer.getUniqueId(), amount);
                msg(sender, "&aBalance for &f" + args[1] + " &aset to &e" + money(amount) + "&a.");
                if (targetPlayer.getPlayer() != null) msg(targetPlayer.getPlayer(), "&aYour balance was set to &e" + money(amount) + "&a by an admin.");
            }
            case "shop" -> {
                if (args.length < 3) { msg(sender, "&cUsage: /skadmin shop <add|remove> <MATERIAL> [price]"); return; }
                String operation = args[1].toLowerCase(Locale.ROOT);
                Material material = Material.matchMaterial(args[2]);
                if (material == null || material.isAir() || !material.isItem()) { msg(sender, "&cInvalid item material."); return; }
                if (!operation.equals("remove") && isCombatItem(material)) { msg(sender, "&cThat item is not supported in the SKILL SMP economy."); return; }
                String path = "shop.items." + material.name();
                if (operation.equals("remove")) {
                    getConfig().set(path, null);
                    saveConfig();
                    msg(sender, "&aRemoved &f" + material.name() + " &afrom the shop.");
                } else if (operation.equals("add")) {
                    if (args.length != 4) { msg(sender, "&cUsage: /skadmin shop add <MATERIAL> <price>"); return; }
                    double price;
                    try { price = Double.parseDouble(args[3]); } catch (NumberFormatException ex) { msg(sender, "&cEnter a valid price."); return; }
                    if (!Double.isFinite(price) || price <= 0 || price > 1_000_000_000) { msg(sender, "&cPrice must be greater than zero."); return; }
                    getConfig().set(path, price); saveConfig();
                    msg(sender, "&aAdded &f" + material.name() + " &ato the shop for &e" + money(price) + "&a.");
                } else msg(sender, "&cUse add or remove.");
            }
            case "sell" -> {
                if (args.length < 3) { msg(sender, "&cUsage: /skadmin sell <add|remove> <MATERIAL> [price]"); return; }
                String operation = args[1].toLowerCase(Locale.ROOT);
                Material material = Material.matchMaterial(args[2]);
                if (material == null || material.isAir() || !material.isItem()) { msg(sender, "&cInvalid item material."); return; }
                if (!operation.equals("remove") && isCombatItem(material)) { msg(sender, "&cThat item is not supported in the SKILL SMP economy."); return; }
                String path = "sell-prices." + material.name();
                if (operation.equals("remove")) {
                    getConfig().set(path, null); saveConfig();
                    msg(sender, "&aRemoved &f" + material.name() + " &afrom sell prices.");
                } else if (operation.equals("add")) {
                    if (args.length != 4) { msg(sender, "&cUsage: /skadmin sell add <MATERIAL> <price>"); return; }
                    double price;
                    try { price = Double.parseDouble(args[3]); } catch (NumberFormatException ex) { msg(sender, "&cEnter a valid price."); return; }
                    if (!Double.isFinite(price) || price <= 0 || price > 1_000_000_000) { msg(sender, "&cPrice must be greater than zero."); return; }
                    getConfig().set(path, price); saveConfig();
                    msg(sender, "&aSet sell price for &f" + material.name() + " &ato &e" + money(price) + " &aper item.");
                } else msg(sender, "&cUse add or remove.");
            }
            case "setting" -> {
                if (args.length != 3) { msg(sender, "&cUsage: /skadmin setting <key> <value>"); return; }
                String key = args[1].toLowerCase(Locale.ROOT);
                String path = switch (key) {
                    case "starting-balance" -> "server.starting-balance";
                    case "max-homes" -> "server.max-homes";
                    case "rtp-radius" -> "server.rtp.radius";
                    case "rtp-cooldown" -> "server.rtp.cooldown-seconds";
                    case "money-symbol" -> "server.money-symbol";
                    default -> null;
                };
                if (path == null) { msg(sender, "&cUnknown setting. Check the admin panel for supported keys."); return; }
                if (key.equals("money-symbol")) {
                    if (args[2].length() > 4) { msg(sender, "&cMoney symbol must be 1-4 characters."); return; }
                    getConfig().set(path, args[2]);
                } else {
                    double value;
                    try { value = Double.parseDouble(args[2]); } catch (NumberFormatException ex) { msg(sender, "&cEnter a valid number."); return; }
                    if (!Double.isFinite(value) || value < 0 || value > 1_000_000_000) { msg(sender, "&cValue must be between 0 and 1,000,000,000."); return; }
                    if (key.equals("max-homes") && value < 1) { msg(sender, "&cMaximum homes must be at least 1."); return; }
                    if ((key.equals("rtp-radius") || key.equals("rtp-cooldown")) && value < 1) { msg(sender, "&cThat setting must be at least 1."); return; }
                    if (key.equals("rtp-radius") && value > 25_000_000) { msg(sender, "&cRTP radius cannot exceed 25,000,000 blocks."); return; }
                    getConfig().set(path, value);
                }
                saveConfig();
                msg(sender, "&aUpdated setting &f" + key + "&a. The new value will be used immediately.");
            }
            case "kit" -> {
                if (args.length < 3) {
                    msg(sender, "&cUsage: /skadmin kit <create|remove|add|removeitem> <kit> [MATERIAL:amount]");
                    return;
                }
                String operation = args[1].toLowerCase(Locale.ROOT);
                String kit = args[2].toLowerCase(Locale.ROOT);
                if (!kit.matches("[a-z0-9_-]{1,20}")) { msg(sender, "&cKit names may use letters, numbers, _ and - only."); return; }
                String path = "kits." + kit;
                if (operation.equals("create")) {
                    if (getConfig().contains(path)) { msg(sender, "&cThat kit already exists."); return; }
                    getConfig().set(path + ".display-name", "&b" + pretty(kit));
                    getConfig().set(path + ".cooldown-seconds", 86400);
                    getConfig().set(path + ".items", new ArrayList<String>());
                    saveConfig(); msg(sender, "&aCreated kit &f" + kit + "&a.");
                } else if (operation.equals("remove")) {
                    if (!getConfig().contains(path)) { msg(sender, "&cThat kit does not exist."); return; }
                    getConfig().set(path, null); saveConfig(); msg(sender, "&aRemoved kit &f" + kit + "&a.");
                } else if (operation.equals("add") || operation.equals("removeitem")) {
                    if (args.length != 4 || !getConfig().isConfigurationSection(path)) { msg(sender, "&cUsage: /skadmin kit <add|removeitem> <kit> <MATERIAL:amount>"); return; }
                    String spec = normalizeItemSpec(args[3]);
                    if (spec == null) { msg(sender, "&cUse a valid item such as IRON_INGOT:8."); return; }
                    List<String> items = new ArrayList<>(getConfig().getStringList(path + ".items"));
                    if (operation.equals("add")) {
                        items.add(spec); getConfig().set(path + ".items", items); saveConfig();
                        msg(sender, "&aAdded &f" + spec + " &ato kit &f" + kit + "&a.");
                    } else {
                        String materialPart = spec.split(":")[0];
                        boolean removed = items.removeIf(entry -> entry.split(":")[0].equalsIgnoreCase(materialPart));
                        getConfig().set(path + ".items", items); saveConfig();
                        msg(sender, removed ? "&aRemoved " + materialPart + " from kit " + kit + "." : "&cThat item was not in the kit.");
                    }
                } else msg(sender, "&cUse create, remove, add or removeitem.");
            }
            case "crate" -> {
                if (args.length < 3) {
                    msg(sender, "&cUsage: /skadmin crate <create|remove|add|removeitem> <crate> [MATERIAL:amount]");
                    return;
                }
                String operation = args[1].toLowerCase(Locale.ROOT);
                String crate = args[2].toLowerCase(Locale.ROOT);
                if (!crate.matches("[a-z0-9_-]{1,20}")) { msg(sender, "&cCrate names may use letters, numbers, _ and - only."); return; }
                String path = "crates." + crate;
                if (operation.equals("create")) {
                    if (getConfig().contains(path)) { msg(sender, "&cThat crate already exists."); return; }
                    getConfig().set(path + ".display-name", "&b" + pretty(crate));
                    getConfig().set(path + ".rewards", new ArrayList<String>());
                    saveConfig(); msg(sender, "&aCreated crate &f" + crate + "&a.");
                } else if (operation.equals("remove")) {
                    if (!getConfig().contains(path)) { msg(sender, "&cThat crate does not exist."); return; }
                    getConfig().set(path, null); saveConfig(); msg(sender, "&aRemoved crate &f" + crate + "&a.");
                } else if (operation.equals("add") || operation.equals("removeitem")) {
                    if (args.length != 4 || !getConfig().isConfigurationSection(path)) { msg(sender, "&cUsage: /skadmin crate <add|removeitem> <crate> <MATERIAL:amount>"); return; }
                    String spec = normalizeItemSpec(args[3]);
                    if (spec == null) { msg(sender, "&cUse a valid item such as DIAMOND:2."); return; }
                    List<String> rewards = new ArrayList<>(getConfig().getStringList(path + ".rewards"));
                    if (operation.equals("add")) {
                        if (!rewards.contains(spec)) rewards.add(spec);
                        getConfig().set(path + ".rewards", rewards); saveConfig();
                        msg(sender, "&aAdded guaranteed reward &f" + spec + " &ato crate &f" + crate + "&a.");
                    } else {
                        String materialPart = spec.split(":")[0];
                        boolean removed = rewards.removeIf(entry -> entry.split(":")[0].equalsIgnoreCase(materialPart));
                        getConfig().set(path + ".rewards", rewards); saveConfig();
                        msg(sender, removed ? "&aRemoved reward " + materialPart + " from crate " + crate + "." : "&cThat reward was not in the crate.");
                    }
                } else msg(sender, "&cUse create, remove, add or removeitem.");
            }
            case "broadcast" -> {
                if (args.length < 2) { msg(sender, "&cUsage: /skadmin broadcast <message>"); return; }
                String text = String.join(" ", args).substring(args[0].length()).trim();
                Bukkit.broadcastMessage(prefix() + color(text));
            }
            default -> msg(sender, "&cCommands: /skadmin reload, balance, shop, sell, kit, crate, setting, broadcast");
        }
    }

    // ---------------------------------------------------------------------
    // Dashboard, leaderboard and utilities
    // ---------------------------------------------------------------------

    private List<String> getKnownPlayers() {
        ConfigurationSection section = data.getConfigurationSection("players");
        if (section == null) return new ArrayList<>();
        return new ArrayList<>(section.getKeys(false));
    }

    private void printLeaderboard(CommandSender sender, String type) {
        boolean byKills = type.equalsIgnoreCase("kills");
        msg(sender, byKills ? "&c&lTOP KILLS" : "&6&lRICHEST PLAYERS");
        List<String> ids = getKnownPlayers();
        ids.sort(byKills
                ? Comparator.comparingInt((String id) -> stat(UUID.fromString(id), "kills")).reversed()
                : Comparator.comparingDouble((String id) -> balance(UUID.fromString(id))).reversed());
        for (int i = 0; i < Math.min(10, ids.size()); i++) {
            UUID uuid = UUID.fromString(ids.get(i));
            msg(sender, "&e#" + (i + 1) + " &f" + playerName(uuid) + " &7- " + (byKills ? "&c" + stat(uuid, "kills") + " kills" : "&a" + money(balance(uuid))));
        }
    }

    private void refreshAllScoreboards() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            giveMenuCompass(player);
            updateScoreboard(player);
        }
    }

    private void updateScoreboard(Player player) {
        ScoreboardManager manager = Bukkit.getScoreboardManager();
        if (manager == null) return;
        Scoreboard scoreboard = manager.getNewScoreboard();
        Objective objective = scoreboard.registerNewObjective("skillsmp", "dummy", color(BLUE));
        objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        objective.getScore(color("&8&m-----------")).setScore(7);
        objective.getScore(color("&7" + player.getName())).setScore(6);
        objective.getScore(color("&aK: &f" + stat(player.getUniqueId(), "kills") + " &cD: &f" + stat(player.getUniqueId(), "deaths"))).setScore(5);
        objective.getScore(color("&e$ " + String.format(Locale.US, "%.0f", balance(player.getUniqueId())))).setScore(4);
        objective.getScore(color("&bShards: &f" + data.getInt("players." + player.getUniqueId() + ".shards", 0))).setScore(3);
        objective.getScore(color("&8Online: &f" + Bukkit.getOnlinePlayers().size())).setScore(2);
        player.setScoreboard(scoreboard);
        scoreboards.put(player.getUniqueId(), scoreboard);
    }

    private String pretty(String materialName) {
        String lower = materialName.toLowerCase(Locale.ROOT).replace('_', ' ');
        StringBuilder result = new StringBuilder();
        for (String word : lower.split(" ")) {
            if (word.isEmpty()) continue;
            if (!result.isEmpty()) result.append(' ');
            result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return result.toString();
    }

    private String formatDuration(long seconds) {
        if (seconds <= 0) return "Ready";
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long secs = seconds % 60;
        if (hours > 0) return hours + "h " + minutes + "m";
        if (minutes > 0) return minutes + "m " + secs + "s";
        return secs + "s";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("jobs") && args.length == 1) return filter(List.of("miner", "farmer", "hunter", "builder"), args[0]);
        if (name.equals("team") && args.length == 1) return filter(List.of("create", "invite", "accept", "leave", "info"), args[0]);
        if (name.equals("tag") && args.length == 2) return filter(List.of("add", "remove"), args[1]);
        if (name.equals("tag") && args.length == 3) return filter(List.of("admin"), args[2]);
        if (name.equals("skadmin") && args.length == 1) return filter(List.of("reload", "balance", "shards", "shop", "sell", "kit", "crate", "setting", "broadcast"), args[0]);
        if (name.equals("skadmin") && args.length == 2 && (args[0].equalsIgnoreCase("shop") || args[0].equalsIgnoreCase("sell"))) return filter(List.of("add", "remove"), args[1]);
        if (name.equals("skadmin") && args.length == 2 && args[0].equalsIgnoreCase("setting")) return filter(List.of("starting-balance", "max-homes", "rtp-radius", "rtp-cooldown", "money-symbol"), args[1]);
        if (name.equals("skadmin") && args.length == 2 && (args[0].equalsIgnoreCase("kit") || args[0].equalsIgnoreCase("crate"))) return filter(List.of("create", "remove", "add", "removeitem"), args[1]);
        if (name.equals("skadmin") && args.length == 3 && args[0].equalsIgnoreCase("kit")) {
            ConfigurationSection kits = getConfig().getConfigurationSection("kits");
            if (kits != null) return filter(new ArrayList<>(kits.getKeys(false)), args[2]);
        }
        if (name.equals("skadmin") && args.length == 3 && args[0].equalsIgnoreCase("crate")) {
            ConfigurationSection crates = getConfig().getConfigurationSection("crates");
            if (crates != null) return filter(new ArrayList<>(crates.getKeys(false)), args[2]);
        }
        if (name.equals("crates") && args.length == 1 && (!(sender instanceof Player player) || isAdmin(player))) return filter(List.of("give"), args[0]);
        if (name.equals("ah") && args.length == 1) return filter(List.of("sell", "buy", "cancel"), args[0]);
        if (name.equals("leaderboard") && args.length == 1) return filter(List.of("money", "kills"), args[0]);
        if (name.equals("home") && args.length == 1 && sender instanceof Player player) {
            ConfigurationSection homes = data.getConfigurationSection("homes." + player.getUniqueId());
            if (homes != null) return filter(new ArrayList<>(homes.getKeys(false)), args[0]);
        }
        if (name.equals("kit") && args.length == 1) {
            ConfigurationSection kits = getConfig().getConfigurationSection("kits");
            if (kits != null) return filter(new ArrayList<>(kits.getKeys(false)), args[0]);
        }
        if (name.equals("crates") && args.length == 3 && args[0].equalsIgnoreCase("give")) {
            ConfigurationSection crates = getConfig().getConfigurationSection("crates");
            if (crates != null) return filter(new ArrayList<>(crates.getKeys(false)), args[2]);
        }
        if ((name.equals("tpa") || name.equals("pay")) && args.length == 1) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).collect(Collectors.toList()), args[0]);
        }
        return new ArrayList<>();
    }

    private List<String> filter(List<String> options, String input) {
        String lower = input.toLowerCase(Locale.ROOT);
        return options.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(lower)).collect(Collectors.toList());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID leaving = event.getPlayer().getUniqueId();
        tpaRequests.remove(leaving);
        tpaRequests.values().removeIf(id -> id.equals(leaving));
        teamInvites.remove(leaving);
        rtpInProgress.remove(leaving);
        menuActionDebounce.remove(leaving);
        jobRewardCooldowns.remove(leaving);
        scoreboards.remove(leaving);
    }

    private static final class SkillMenuHolder implements InventoryHolder {
        private final String kind;
        private Inventory inventory;

        private SkillMenuHolder(String kind) { this.kind = kind; }
        private String getKind() { return kind; }
        private void setInventory(Inventory inventory) { this.inventory = inventory; }
        @Override public Inventory getInventory() { return inventory; }
    }
}
