package dev.skillsmp;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class Listeners implements Listener {
    private final SkillSMP pl;
    private final Map<UUID, Long> lastOpen = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();

    public Listeners(SkillSMP pl) { this.pl = pl; }

    /* ---------------- join / quit / respawn ---------------- */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        String jm = pl.getConfig().getString("welcome.join-message", "default");
        if (!jm.equalsIgnoreCase("default")) e.joinMessage(jm.isEmpty() ? null : Util.c(pl.ph(jm, p)));
        pl.onJoin(p, true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        String qm = pl.getConfig().getString("welcome.quit-message", "default");
        if (!qm.equalsIgnoreCase("default")) e.quitMessage(qm.isEmpty() ? null : Util.c(pl.ph(qm, p)));
        pl.pvp.onQuit(p);                  // logging out in combat = death
        pl.arena.onQuit(p);                // arena players get their own items back
        pl.extras.saveSnapshot(p);         // admins can look at offline players
        pl.ranks.forget(p.getUniqueId());
        pl.visuals.forget(p.getUniqueId());
        pl.extras.sessionEnd(p);
        pl.jobs.forget(p.getUniqueId());
        pl.teams.forget(p.getUniqueId());
        pl.shards.forget(p.getUniqueId());
        pl.sidebar.remove(p);
        pl.tp.forget(p.getUniqueId());
        pl.clearPrompt(p.getUniqueId());
        lastOpen.remove(p.getUniqueId());
        lastClick.remove(p.getUniqueId());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        if (pl.arena.isIn(p)) {
            pl.arena.onRespawn(p, e);
            return;
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline() && pl.getConfig().getBoolean("compass.enabled", true)) pl.ensureCompass(p);
        }, 2L);
    }

    /* ---------------- kills / deaths / compass never drops ---------------- */
    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (pl.arena.isIn(victim)) {                       // arena deaths have their own rules and rewards
            pl.arena.onDeath(e, victim, killer);
            return;
        }
        e.getDrops().removeIf(pl::isCompass);
        pl.data.addDeath(victim.getUniqueId());
        pl.tp.setBack(victim.getUniqueId(), victim.getLocation());
        pl.pvp.onDeath(victim);
        if (killer != null && !killer.equals(victim)) {
            pl.data.addKill(killer.getUniqueId());
            pl.pvp.onKill(killer, victim);
            pl.extras.claimBounty(killer, victim);
            double reward = pl.getConfig().getDouble("economy.kill-reward", 0);
            if (reward > 0) {
                pl.data.add(killer.getUniqueId(), reward);
                pl.msg(killer, "kill-reward", "%amount%", pl.cur(reward));
            }
        }
    }

    /* ---------------- compass: open the menu ---------------- */
    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (!e.getAction().isRightClick()) return;
        if (!pl.isCompass(e.getItem())) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (now - lastOpen.getOrDefault(p.getUniqueId(), 0L) < 600) return;   // Bedrock can fire it twice
        lastOpen.put(p.getUniqueId(), now);
        pl.menus.main(p);
    }

    private void interactEntity(Player p, EquipmentSlot hand, org.bukkit.event.Cancellable e) {
        if (hand == null) return;
        if (!pl.isCompass(p.getInventory().getItem(hand))) return;
        e.setCancelled(true);   // stops the compass from being put into item frames / armor stands
        long now = System.currentTimeMillis();
        if (now - lastOpen.getOrDefault(p.getUniqueId(), 0L) < 600) return;
        lastOpen.put(p.getUniqueId(), now);
        pl.menus.main(p);
    }

    @EventHandler
    public void onInteractEntity(PlayerInteractEntityEvent e) { interactEntity(e.getPlayer(), e.getHand(), e); }

    @EventHandler
    public void onInteractAt(PlayerInteractAtEntityEvent e) { interactEntity(e.getPlayer(), e.getHand(), e); }

    /* ---------------- compass can't be dropped, moved or crafted ---------------- */
    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (pl.isCompass(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (pl.isCompass(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onCraft(CraftItemEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (pl.isCompass(it)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    /* ---------------- menus + compass protection ---------------- */
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();

        if (top.getHolder(false) instanceof Menu m && m.locked) {
            e.setCancelled(true);
            if (e.getClickedInventory() == top) {
                long now = System.currentTimeMillis();
                // the finger that tapped the compass is still on the screen when the menu opens:
                // on mobile that tap lands on a button (this was the "random teleport"). Ignore it.
                if (now - m.openedAt < m.guardMs) return;
                Long lc = lastClick.get(p.getUniqueId());
                if (lc != null && now - lc < 200) return;            // double tap
                lastClick.put(p.getUniqueId(), now);
                int slot = e.getRawSlot();
                ClickType type = e.getClick();
                // run next tick: opening another menu inside the click event is flaky (especially with Geyser)
                Bukkit.getScheduler().runTask(pl, () -> m.handle(p, slot, type));
            }
            return;
        }

        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        boolean involves = pl.isCompass(cur) || pl.isCompass(cursor);
        if (!involves && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
            involves = pl.isCompass(p.getInventory().getItem(e.getHotbarButton()));
        }
        if (!involves) return;
        boolean ownInventory = e.getClickedInventory() instanceof PlayerInventory;
        if (!ownInventory || e.isShiftClick()) e.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder(false) instanceof Menu m && m.locked) {
            e.setCancelled(true);
            return;
        }
        if (pl.isCompass(e.getOldCursor())) {
            for (int slot : e.getRawSlots()) {
                if (slot < top.getSize()) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getInventory().getHolder(false) instanceof Menu m && m.onClose != null
                && e.getPlayer() instanceof Player p) {
            m.onClose.accept(p);
        }
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { pl.visuals.apply(e.getPlayer()); }

    /** Rank prefix in chat: [Rich] Name: message */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChatFormat(AsyncChatEvent e) {
        if (!pl.getConfig().getBoolean("ranks.chat.enabled", true)) return;
        Player p = e.getPlayer();
        String fmt = pl.getConfig().getString("ranks.chat.format", "%prefix% &f%player%&8: &7");
        var head = Util.c(fmt.replace("%prefix%", pl.ranks.cachedPrefix(p.getUniqueId())).replace("%player%", p.getName()));
        e.renderer(ChatRenderer.viewerUnaware((src, name, msg) -> head.append(msg)));
    }

    /* ---------------- chat prompts (admin panel, set home, auction price ...) ---------------- */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent e) {
        Consumer<String> handler = pl.takePrompt(e.getPlayer().getUniqueId());
        if (handler == null) {
            if (pl.teams.chatting(e.getPlayer().getUniqueId())) {       // team chat is switched on
                e.setCancelled(true);
                Player speaker = e.getPlayer();
                String said = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
                Bukkit.getScheduler().runTask(pl, () -> pl.teams.chat(speaker, said));
            }
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(pl, () -> {
            if (text.equalsIgnoreCase("cancel")) {
                pl.msg(p, "prompt-cancelled");
                return;
            }
            handler.accept(text);
        });
    }
}
