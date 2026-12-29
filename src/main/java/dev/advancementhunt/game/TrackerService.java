package dev.advancementhunt.game;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/**
 * Manages the tagged opponent-tracking compass given to hunters when enabled.
 */
public final class TrackerService {

    private final NamespacedKey trackerKey;

    public TrackerService(JavaPlugin plugin) {
        this.trackerKey = new NamespacedKey(plugin, "tracker_compass");
    }

    public boolean isTrackerCompass(ItemStack stack) {
        if (stack == null || stack.getType() != Material.COMPASS) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(trackerKey, PersistentDataType.BYTE);
    }

    public ItemStack createTrackerCompass() {
        ItemStack compass = new ItemStack(Material.COMPASS);
        ItemMeta meta = compass.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Hunter Tracker", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Points toward your opponent.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Right-click to ping distance!", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.getPersistentDataContainer().set(trackerKey, PersistentDataType.BYTE, (byte) 1);
            compass.setItemMeta(meta);
        }
        return compass;
    }

    public void giveCompass(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isTrackerCompass(item)) {
                return;
            }
        }
        player.getInventory().addItem(createTrackerCompass());
    }

    public void removeCompasses(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (isTrackerCompass(item)) {
                player.getInventory().setItem(i, null);
            }
        }
    }

    public void updateCompass(Player hunter, Player opponent) {
        if (opponent == null || !opponent.isOnline()) {
            return;
        }
        boolean sameWorld = hunter.getWorld().equals(opponent.getWorld());
        if (sameWorld) {
            hunter.setCompassTarget(opponent.getLocation());
        }
        for (ItemStack item : hunter.getInventory().getContents()) {
            if (!isTrackerCompass(item)) {
                continue;
            }
            if (item.getItemMeta() instanceof CompassMeta meta) {
                if (sameWorld) {
                    meta.setLodestone(opponent.getLocation());
                    meta.setLodestoneTracked(false);
                }
                item.setItemMeta(meta);
            }
        }
    }

    public void sendPing(Player hunter, Player opponent) {
        if (opponent == null || !opponent.isOnline()) {
            hunter.sendActionBar(Component.text("Opponent is offline.", NamedTextColor.GRAY));
            return;
        }
        if (!hunter.getWorld().equals(opponent.getWorld())) {
            String env = switch (opponent.getWorld().getEnvironment()) {
                case NETHER -> "the Nether";
                case THE_END -> "the End";
                default -> "the Overworld";
            };
            hunter.sendActionBar(Component.text()
                    .append(Component.text(opponent.getName(), NamedTextColor.LIGHT_PURPLE))
                    .append(Component.text(" is currently in ", NamedTextColor.GRAY))
                    .append(Component.text(env, NamedTextColor.AQUA))
                    .build());
            return;
        }
        int dist = (int) Math.round(hunter.getLocation().distance(opponent.getLocation()));
        hunter.sendActionBar(Component.text()
                .append(Component.text("Tracking ", NamedTextColor.GRAY))
                .append(Component.text(opponent.getName(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                .append(Component.text(dist + "m away", NamedTextColor.YELLOW, TextDecoration.BOLD))
                .build());
    }
}
