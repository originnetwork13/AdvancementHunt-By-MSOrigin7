package dev.advancementhunt.listener;

import com.destroystokyo.paper.event.player.PlayerAdvancementCriterionGrantEvent;
import dev.advancementhunt.game.HuntManager;
import dev.advancementhunt.gui.AdvancementPickerMenu;
import dev.advancementhunt.gui.SetupMenu;
import dev.advancementhunt.model.HuntState;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.persistence.PersistentDataType;

public final class HuntListener implements Listener {

    private final HuntManager manager;

    public HuntListener(HuntManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAdvancementDone(PlayerAdvancementDoneEvent event) {
        manager.handleAdvancementCompleted(event.getPlayer(), event.getAdvancement());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCriterionGrant(PlayerAdvancementCriterionGrantEvent event) {
        manager.handleCriterionGranted(event.getPlayer(), event.getAdvancement());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        manager.handlePlayerJoin(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        manager.handlePlayerQuit(event.getPlayer());
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getInventory().getHolder() instanceof SetupMenu setupMenu) {
            setupMenu.handleClick(event);
        } else if (event.getInventory().getHolder() instanceof AdvancementPickerMenu pickerMenu) {
            pickerMenu.handleClick(event);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Firework firework
                && firework.getPersistentDataContainer().has(manager.celebrationFireworkKey(), PersistentDataType.BYTE)) {
            event.setCancelled(true);
            return;
        }

        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player shooter) {
            attacker = shooter;
        }
        if (attacker != null && !attacker.equals(victim) && !manager.isPvpAllowed(victim, attacker)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (manager.shouldKeepInventory(player)) {
            event.setKeepInventory(true);
            event.setKeepLevel(true);
            event.getDrops().clear();
            event.setDroppedExp(0);
        } else {
            event.getDrops().removeIf(manager.trackerService()::isTrackerCompass);
        }
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (manager.state() == HuntState.ACTIVE
                && manager.isHunter(player.getUniqueId())
                && manager.rules().trackerCompass()) {
            manager.trackerService().giveCompass(player);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (!manager.trackerService().isTrackerCompass(event.getItem())) {
            return;
        }
        Player player = event.getPlayer();
        if (manager.state() != HuntState.ACTIVE || !manager.isHunter(player.getUniqueId())) {
            return;
        }
        Player opponent = manager.opponentOf(player);
        manager.trackerService().updateCompass(player, opponent);
        manager.trackerService().sendPing(player, opponent);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (manager.trackerService().isTrackerCompass(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }
}
