package dev.advancementhunt.gui;

import dev.advancementhunt.config.HuntConfig;
import dev.advancementhunt.game.HuntManager;
import dev.advancementhunt.model.Difficulty;
import dev.advancementhunt.model.TargetAdvancement;
import dev.advancementhunt.stats.StatsManager;
import dev.advancementhunt.util.DurationParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Consumer;

/**
 * Paginated in-game advancement browser displaying each advancement's actual icon,
 * description, hint, difficulty, and personal best completion time.
 */
public final class AdvancementPickerMenu implements InventoryHolder {

    private static final int PAGE_SIZE = 45;

    private final HuntConfig config;
    private final HuntManager manager;
    private final StatsManager stats;
    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> slotActions = new HashMap<>();

    private Difficulty filter;
    private int page = 0;

    public AdvancementPickerMenu(HuntConfig config, HuntManager manager, StatsManager stats, Difficulty initialFilter) {
        this.config = config;
        this.manager = manager;
        this.stats = stats;
        this.filter = initialFilter != null ? initialFilter : Difficulty.ALL;
        this.inventory = Bukkit.createInventory(
                this,
                54,
                Component.text("Pick Target Advancement", NamedTextColor.DARK_GRAY, TextDecoration.BOLD)
        );
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void open(Player player) {
        render(player);
        player.openInventory(inventory);
    }

    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= inventory.getSize()) {
            return;
        }
        Consumer<InventoryClickEvent> action = slotActions.get(slot);
        if (action == null) {
            return;
        }
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
        action.accept(event);
    }

    private void render(Player player) {
        inventory.clear();
        slotActions.clear();

        List<TargetAdvancement> pool = config.getPool(filter);
        int totalPages = Math.max(1, (pool.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page >= totalPages) {
            page = totalPages - 1;
        }
        if (page < 0) {
            page = 0;
        }

        int start = page * PAGE_SIZE;
        int end = Math.min(pool.size(), start + PAGE_SIZE);

        TargetAdvancement selected = manager.explicitNextTarget();
        for (int i = start; i < end; i++) {
            TargetAdvancement adv = pool.get(i);
            int slot = i - start;
            boolean isSelected = selected != null && selected.key().equals(adv.key());

            ItemStack icon = adv.iconItem();
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                Component title = adv.titleComponent()
                        .color(adv.frameColor())
                        .decorate(TextDecoration.BOLD)
                        .decoration(TextDecoration.ITALIC, false);
                meta.displayName(isSelected
                        ? Component.text("✔ ", NamedTextColor.GREEN).append(title).decoration(TextDecoration.ITALIC, false)
                        : title);

                List<Component> lore = new ArrayList<>();
                lore.add(adv.descriptionComponent().color(NamedTextColor.WHITE).decoration(TextDecoration.ITALIC, false));
                if (adv.hasHint()) {
                    lore.add(Component.text("Hint: " + adv.hint(), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
                }
                lore.add(Component.empty());
                lore.add(Component.text("Difficulty: " + adv.difficulty().displayName() + " • " + adv.frameLabel(), adv.difficulty().color())
                        .decoration(TextDecoration.ITALIC, false));
                OptionalLong pb = stats.getPersonalBest(player.getUniqueId(), adv.key());
                if (pb.isPresent()) {
                    lore.add(Component.text("Your PB: " + DurationParser.formatClock(pb.getAsLong()), NamedTextColor.AQUA)
                            .decoration(TextDecoration.ITALIC, false));
                }
                lore.add(Component.empty());
                lore.add(Component.text("Left-click: Select for next hunt", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Shift-click: Select & start now", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
                meta.lore(lore);
                icon.setItemMeta(meta);
            }

            inventory.setItem(slot, icon);
            slotActions.put(slot, e -> {
                manager.setExplicitNextTarget(adv);
                if (e.isShiftClick()) {
                    player.closeInventory();
                    manager.startHunt(player, manager.selectedTimerSeconds(), manager.selectedDifficulty(), adv);
                } else {
                    player.sendMessage(HuntManager.PREFIX.append(Component.text("Selected next target: ", NamedTextColor.GRAY))
                            .append(adv.titleComponent().color(adv.frameColor()).decorate(TextDecoration.BOLD)));
                    render(player);
                }
            });
        }

        // Bottom control bar
        ItemStack filler = simpleItem(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int s = 45; s < 54; s++) {
            inventory.setItem(s, filler);
        }

        // Previous page
        if (page > 0) {
            inventory.setItem(45, simpleItem(
                    Material.ARROW,
                    Component.text("← Previous Page", NamedTextColor.YELLOW, TextDecoration.BOLD),
                    List.of(Component.text("Page " + page + "/" + totalPages, NamedTextColor.GRAY))
            ));
            slotActions.put(45, e -> {
                page--;
                render(player);
            });
        }

        // Back to setup
        inventory.setItem(47, simpleItem(
                Material.OAK_DOOR,
                Component.text("Back to Setup", NamedTextColor.AQUA, TextDecoration.BOLD),
                List.of(Component.text("Return to /hunt setup menu", NamedTextColor.GRAY))
        ));
        slotActions.put(47, e -> new SetupMenu(config, manager).open(player));

        // Difficulty filter
        inventory.setItem(49, simpleItem(
                Material.HOPPER,
                Component.text("Filter: " + filter.displayName(), filter.color(), TextDecoration.BOLD),
                List.of(
                        Component.text("Showing " + pool.size() + " advancements", NamedTextColor.GRAY),
                        Component.text("Click to cycle ALL → EASY → MEDIUM → HARD", NamedTextColor.YELLOW)
                )
        ));
        slotActions.put(49, e -> {
            filter = switch (filter) {
                case ALL -> Difficulty.EASY;
                case EASY -> Difficulty.MEDIUM;
                case MEDIUM -> Difficulty.HARD;
                case HARD -> Difficulty.ALL;
            };
            page = 0;
            render(player);
        });

        // Clear explicit target
        inventory.setItem(51, simpleItem(
                Material.BARRIER,
                Component.text("Clear Selection (Random)", NamedTextColor.RED, TextDecoration.BOLD),
                List.of(Component.text("Use random advancement pool instead", NamedTextColor.GRAY))
        ));
        slotActions.put(51, e -> {
            manager.setExplicitNextTarget(null);
            player.sendMessage(HuntManager.PREFIX.append(Component.text("Target selection cleared (random mode).", NamedTextColor.GRAY)));
            render(player);
        });

        // Next page
        if (page + 1 < totalPages) {
            inventory.setItem(53, simpleItem(
                    Material.ARROW,
                    Component.text("Next Page →", NamedTextColor.YELLOW, TextDecoration.BOLD),
                    List.of(Component.text("Page " + (page + 2) + "/" + totalPages, NamedTextColor.GRAY))
            ));
            slotActions.put(53, e -> {
                page++;
                render(player);
            });
        }
    }

    private ItemStack simpleItem(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            List<Component> clean = new ArrayList<>(lore.size());
            for (Component c : lore) {
                clean.add(c.decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(clean);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
