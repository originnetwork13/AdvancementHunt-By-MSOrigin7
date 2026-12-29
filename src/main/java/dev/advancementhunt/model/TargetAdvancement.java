package dev.advancementhunt.model;

import io.papermc.paper.advancement.AdvancementDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.inventory.ItemStack;

public record TargetAdvancement(
        NamespacedKey key,
        Advancement advancement,
        String fallbackName,
        String fallbackDescription,
        String hint,
        Difficulty difficulty
) {
    public Component titleComponent() {
        AdvancementDisplay display = advancement.getDisplay();
        if (display != null) {
            return display.title();
        }
        return Component.text(fallbackName);
    }

    public Component descriptionComponent() {
        AdvancementDisplay display = advancement.getDisplay();
        if (display != null) {
            return display.description();
        }
        return Component.text(fallbackDescription);
    }

    public ItemStack iconItem() {
        AdvancementDisplay display = advancement.getDisplay();
        if (display != null && display.icon() != null && !display.icon().getType().isAir()) {
            return display.icon().clone();
        }
        return new ItemStack(switch (difficulty) {
            case EASY -> Material.EMERALD;
            case MEDIUM -> Material.GOLD_INGOT;
            case HARD -> Material.NETHER_STAR;
            case ALL -> Material.BOOK;
        });
    }

    public NamedTextColor frameColor() {
        AdvancementDisplay display = advancement.getDisplay();
        if (display == null) {
            return difficulty.color();
        }
        return switch (display.frame()) {
            case CHALLENGE -> NamedTextColor.LIGHT_PURPLE;
            case GOAL -> NamedTextColor.AQUA;
            case TASK -> NamedTextColor.GREEN;
        };
    }

    public String frameLabel() {
        AdvancementDisplay display = advancement.getDisplay();
        if (display == null) {
            return "Task";
        }
        return switch (display.frame()) {
            case CHALLENGE -> "Challenge";
            case GOAL -> "Goal";
            case TASK -> "Task";
        };
    }

    public int totalCriteria() {
        return Math.max(1, advancement.getCriteria().size());
    }

    public boolean hasHint() {
        return hint != null && !hint.isBlank();
    }
}
