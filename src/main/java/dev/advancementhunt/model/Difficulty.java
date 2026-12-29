package dev.advancementhunt.model;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.Locale;
import java.util.Optional;

public enum Difficulty {
    EASY("Easy", NamedTextColor.GREEN),
    MEDIUM("Medium", NamedTextColor.YELLOW),
    HARD("Hard", NamedTextColor.RED),
    ALL("All", NamedTextColor.AQUA);

    private final String displayName;
    private final NamedTextColor color;

    Difficulty(String displayName, NamedTextColor color) {
        this.displayName = displayName;
        this.color = color;
    }

    public String displayName() {
        return displayName;
    }

    public NamedTextColor color() {
        return color;
    }

    public static Optional<Difficulty> fromString(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        return switch (input.trim().toUpperCase(Locale.ROOT)) {
            case "EASY", "SIMPLE", "E" -> Optional.of(EASY);
            case "MEDIUM", "NORMAL", "MED", "M" -> Optional.of(MEDIUM);
            case "HARD", "CHALLENGING", "H" -> Optional.of(HARD);
            case "ALL", "ANY", "RANDOM", "MIXED" -> Optional.of(ALL);
            default -> Optional.empty();
        };
    }
}
