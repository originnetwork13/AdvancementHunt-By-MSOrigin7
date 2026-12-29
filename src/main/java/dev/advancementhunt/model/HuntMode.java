package dev.advancementhunt.model;

import java.util.Locale;
import java.util.Optional;

public enum HuntMode {
    SINGLE("Single", "First to get 1 target advancement", 1),
    BEST_OF_3("Best of 3", "First to win 2 rounds", 3),
    BEST_OF_5("Best of 5", "First to win 3 rounds", 5),
    POINTS("Points Race", "Score points before time ends (Easy=1, Med=2, Hard=3)", 0),
    LOCKOUT_5("Lockout 5", "5 shared goals — completing locks out opponent", 5),
    LOCKOUT_9("Lockout 9", "9 shared goals — bingo-style race", 9);

    private final String displayName;
    private final String description;
    private final int count;

    HuntMode(String displayName, String description, int count) {
        this.displayName = displayName;
        this.description = description;
        this.count = count;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    public int count() {
        return count;
    }

    public boolean isBestOf() {
        return this == BEST_OF_3 || this == BEST_OF_5;
    }

    public boolean isLockout() {
        return this == LOCKOUT_5 || this == LOCKOUT_9;
    }

    public int roundsToWin() {
        return switch (this) {
            case BEST_OF_3 -> 2;
            case BEST_OF_5 -> 3;
            default -> 1;
        };
    }

    public HuntMode next() {
        HuntMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static Optional<HuntMode> fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT).replace("-", "_")) {
            case "SINGLE", "1", "CLASSIC", "NORMAL" -> Optional.of(SINGLE);
            case "BO3", "BEST_OF_3", "BESTOF3" -> Optional.of(BEST_OF_3);
            case "BO5", "BEST_OF_5", "BESTOF5" -> Optional.of(BEST_OF_5);
            case "POINTS", "POINT", "SCORE", "TIMED_POINTS" -> Optional.of(POINTS);
            case "LOCKOUT", "LOCKOUT5", "LOCKOUT_5", "BINGO5", "BINGO" -> Optional.of(LOCKOUT_5);
            case "LOCKOUT9", "LOCKOUT_9", "BINGO9" -> Optional.of(LOCKOUT_9);
            default -> Optional.empty();
        };
    }
}
