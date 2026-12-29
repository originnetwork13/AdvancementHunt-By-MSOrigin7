package dev.advancementhunt.gui;

import dev.advancementhunt.config.HuntConfig;
import dev.advancementhunt.game.HuntManager;
import dev.advancementhunt.model.Difficulty;
import dev.advancementhunt.model.HuntMode;
import dev.advancementhunt.model.MatchRules;
import dev.advancementhunt.model.TargetAdvancement;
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
import java.util.function.Consumer;

/**
 * Full 54-slot AdvancementHunt Setup GUI with timers, modes, difficulties,
 * match rule toggles, and a link to the paginated Advancement Picker.
 */
public final class SetupMenu implements InventoryHolder {

    private final HuntConfig config;
    private final HuntManager manager;
    private final Inventory inventory;
    private final Map<Integer, Consumer<Player>> slotActions = new HashMap<>();

    public SetupMenu(HuntConfig config, HuntManager manager) {
        this.config = config;
        this.manager = manager;
        this.inventory = Bukkit.createInventory(
                this,
                54,
                Component.text("AdvancementHunt Setup", NamedTextColor.DARK_GRAY, TextDecoration.BOLD)
        );
        render();
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void open(Player player) {
        render();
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

        Consumer<Player> action = slotActions.get(slot);
        if (action == null) {
            return;
        }
        action.accept(player);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.15f);
        if (slot != 40 && slot != 38) {
            render();
        }
    }

    private void render() {
        inventory.clear();
        slotActions.clear();

        ItemStack filler = makeItem(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), List.of());
        for (int i = 0; i < inventory.getSize(); i++) {
            inventory.setItem(i, filler);
        }

        MatchRules rules = manager.rules();

        // Row 0: Timer presets (10m, 20m, 30m), No Timer, and Game Mode cycle
        int[] presetSlots = {1, 2, 3};
        List<String> presets = config.timerPresets();
        for (int i = 0; i < Math.min(presetSlots.length, presets.size()); i++) {
            String preset = presets.get(i);
            long seconds = DurationParser.parseSeconds(preset).orElse(0L);
            boolean selected = manager.selectedTimerSeconds() == seconds;
            int slot = presetSlots[i];
            inventory.setItem(slot, makeItem(
                    selected ? Material.CLOCK : Material.RECOVERY_COMPASS,
                    Component.text("Timer: " + preset, selected ? NamedTextColor.GREEN : NamedTextColor.YELLOW, TextDecoration.BOLD),
                    List.of(
                            Component.text(selected ? "✔ Selected" : "Click to select", selected ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                            Component.text("Boss bar: " + DurationParser.formatShort(seconds), NamedTextColor.DARK_GRAY)
                    )
            ));
            slotActions.put(slot, p -> manager.setSelectedTimerSeconds(seconds));
        }

        boolean untimedSelected = manager.selectedTimerSeconds() == 0L;
        inventory.setItem(4, makeItem(
                untimedSelected ? Material.BARRIER : Material.STRUCTURE_VOID,
                Component.text("No Timer (Optional)", untimedSelected ? NamedTextColor.AQUA : NamedTextColor.WHITE, TextDecoration.BOLD),
                List.of(
                        Component.text(untimedSelected ? "✔ Selected" : "Click to disable timer", untimedSelected ? NamedTextColor.GREEN : NamedTextColor.GRAY),
                        Component.text("Hunt until someone wins!", NamedTextColor.DARK_GRAY)
                )
        ));
        slotActions.put(4, p -> manager.setSelectedTimerSeconds(0L));

        HuntMode mode = rules.mode();
        inventory.setItem(7, makeItem(
                Material.NETHER_STAR,
                Component.text("Mode: " + mode.displayName(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
                List.of(
                        Component.text(mode.description(), NamedTextColor.GRAY),
                        Component.text("Click to cycle modes", NamedTextColor.YELLOW)
                )
        ));
        slotActions.put(7, p -> rules.setMode(rules.mode().next()));

        // Row 1: Difficulties
        addDifficultyButton(10, Difficulty.EASY, Material.LIME_DYE, "Simple survival & farming tasks");
        addDifficultyButton(12, Difficulty.MEDIUM, Material.YELLOW_DYE, "Nether, diamonds & mid-game goals");
        addDifficultyButton(14, Difficulty.HARD, Material.RED_DYE, "Challenging combat & endgame feats");
        addDifficultyButton(16, Difficulty.ALL, Material.AMETHYST_SHARD, "Mix of simple and challenging goals");

        // Row 2: Match Rules Toggles
        addToggleButton(19, "PvP", rules.pvpEnabled(), Material.IRON_SWORD,
                "Allow combat between hunters", p -> rules.togglePvp());
        addToggleButton(20, "Keep Inventory", rules.keepInventory(), Material.CHEST,
                "Keep gear on death during match", p -> rules.toggleKeepInventory());
        addToggleButton(21, "Revoke Target", rules.revokeTargetOnStart(), Material.MILK_BUCKET,
                "Reset target advancement progress on start", p -> rules.toggleRevokeTargetOnStart());

        inventory.setItem(22, makeItem(
                Material.SHIELD,
                Component.text("Headstart Grace: " + rules.headstartGraceSeconds() + "s",
                        rules.headstartGraceSeconds() > 0 ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD),
                List.of(
                        Component.text("No-PvP grace period at start", NamedTextColor.GRAY),
                        Component.text("Click to cycle 0s / 30s / 60s / 120s", NamedTextColor.YELLOW)
                )
        ));
        slotActions.put(22, p -> rules.cycleHeadstartGraceSeconds());

        addToggleButton(23, "Tracker Compass", rules.trackerCompass(), Material.COMPASS,
                "Give hunters an opponent-tracking compass", p -> rules.toggleTrackerCompass());
        addToggleButton(24, "Hints", rules.hintsEnabled(), Material.GLOWSTONE_DUST,
                "Halfway hints & /hunt hint", p -> rules.toggleHintsEnabled());
        addToggleButton(25, "Fair Spawn Sync", rules.syncSpawnOnStart(), Material.ENDER_PEARL,
                "Teleport both hunters to same start point", p -> rules.toggleSyncSpawnOnStart());

        addToggleButton(31, "Rematch New World", rules.rematchNewWorld(), Material.GRASS_BLOCK,
                "Generate a fresh random seed on /hunt rematch", p -> rules.toggleRematchNewWorld());

        // Row 4: Picker, Start, Clear Target
        TargetAdvancement explicit = manager.explicitNextTarget();
        inventory.setItem(38, makeItem(
                explicit != null ? explicit.iconItem().getType() : Material.BOOK,
                Component.text("Pick Advancement", NamedTextColor.AQUA, TextDecoration.BOLD),
                List.of(
                        explicit != null
                                ? Component.text("Selected: ", NamedTextColor.GRAY).append(explicit.titleComponent().color(explicit.frameColor()))
                                : Component.text("Selected: Random from pool", NamedTextColor.GRAY),
                        Component.text("Click to open visual picker!", NamedTextColor.YELLOW)
                )
        ));
        slotActions.put(38, player -> new AdvancementPickerMenu(config, manager, manager.stats(), manager.selectedDifficulty()).open(player));

        inventory.setItem(40, makeItem(
                Material.EMERALD_BLOCK,
                Component.text("START HUNT", NamedTextColor.GREEN, TextDecoration.BOLD),
                List.of(
                        Component.text("Mode: " + mode.displayName(), NamedTextColor.LIGHT_PURPLE),
                        Component.text("Hunters: ", NamedTextColor.GRAY).append(manager.formatHunterNames()),
                        Component.text("Difficulty: " + manager.selectedDifficulty().displayName(), manager.selectedDifficulty().color()),
                        Component.text("Timer: " + DurationParser.formatShort(manager.selectedTimerSeconds()), NamedTextColor.YELLOW),
                        Component.text("Target: ", NamedTextColor.GRAY).append(explicit != null
                                ? explicit.titleComponent().color(explicit.frameColor())
                                : Component.text("Random", NamedTextColor.AQUA)),
                        Component.empty(),
                        Component.text("Click to reveal & begin!", NamedTextColor.GREEN)
                )
        ));
        slotActions.put(40, player -> {
            player.closeInventory();
            manager.startHunt(player, manager.selectedTimerSeconds(), manager.selectedDifficulty(), null);
        });

        inventory.setItem(42, makeItem(
                Material.PAPER,
                Component.text("Custom Timer Tip", NamedTextColor.GOLD, TextDecoration.BOLD),
                List.of(
                        Component.text("Current: " + DurationParser.formatShort(manager.selectedTimerSeconds()), NamedTextColor.AQUA),
                        Component.text("Use /hunt timer <duration>", NamedTextColor.GRAY),
                        Component.text("Examples: 5m, 15m, 45m, 1h, 90s", NamedTextColor.DARK_GRAY)
                )
        ));
    }

    private void addDifficultyButton(int slot, Difficulty difficulty, Material material, String description) {
        boolean selected = manager.selectedDifficulty() == difficulty;
        inventory.setItem(slot, makeItem(
                material,
                Component.text("Difficulty: " + difficulty.displayName(), difficulty.color(), TextDecoration.BOLD),
                List.of(
                        Component.text(description, NamedTextColor.GRAY),
                        Component.text(selected ? "✔ Selected" : "Click to select", selected ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY)
                )
        ));
        slotActions.put(slot, p -> manager.setSelectedDifficulty(difficulty));
    }

    private void addToggleButton(int slot, String label, boolean enabled, Material material, String desc, Consumer<Player> toggle) {
        inventory.setItem(slot, makeItem(
                material,
                Component.text(label + ": " + (enabled ? "ON" : "OFF"),
                        enabled ? NamedTextColor.GREEN : NamedTextColor.RED, TextDecoration.BOLD),
                List.of(
                        Component.text(desc, NamedTextColor.GRAY),
                        Component.text("Click to toggle", NamedTextColor.YELLOW)
                )
        ));
        slotActions.put(slot, toggle);
    }

    private ItemStack makeItem(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            List<Component> cleanedLore = new ArrayList<>(lore.size());
            for (Component line : lore) {
                cleanedLore.add(line.decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(cleanedLore);
            stack.setItemMeta(meta);
        }
        return stack;
    }
}
