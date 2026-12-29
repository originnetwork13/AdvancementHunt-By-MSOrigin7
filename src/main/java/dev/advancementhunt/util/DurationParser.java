package dev.advancementhunt.util;

import java.util.Locale;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and formats hunt timer durations.
 * Supports:
 * - "off", "none", "disabled", "untimed", "0" -> 0 seconds (timer disabled)
 * - plain numbers like "10", "20", "30" -> treated as minutes
 * - suffixed durations like "10m", "20m", "30m", "90s", "1h", "1h15m", "12m30s"
 * - colon format like "15:00" or "1:05:30"
 */
public final class DurationParser {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("(\\d+)([hms])");
    private static final Pattern FULL_TOKEN_PATTERN = Pattern.compile("(?:\\d+[hms])+");

    private DurationParser() {
    }

    /**
     * Parses a duration string into total seconds.
     * Returns 0 when the timer is explicitly disabled ("off", "none", "0", etc.).
     * Returns empty if the input cannot be parsed.
     */
    public static OptionalLong parseSeconds(String raw) {
        if (raw == null || raw.isBlank()) {
            return OptionalLong.empty();
        }

        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (isDisabledKeyword(normalized)) {
            return OptionalLong.of(0L);
        }

        if (normalized.contains(":")) {
            return parseColonFormat(normalized);
        }

        if (normalized.matches("\\d+")) {
            try {
                long minutes = Long.parseLong(normalized);
                if (minutes < 0) {
                    return OptionalLong.empty();
                }
                return OptionalLong.of(minutes * 60L);
            } catch (NumberFormatException ex) {
                return OptionalLong.empty();
            }
        }

        if (!FULL_TOKEN_PATTERN.matcher(normalized).matches()) {
            return OptionalLong.empty();
        }

        Matcher matcher = TOKEN_PATTERN.matcher(normalized);
        long total = 0L;
        while (matcher.find()) {
            long value;
            try {
                value = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException ex) {
                return OptionalLong.empty();
            }
            long multiplier = switch (matcher.group(2)) {
                case "h" -> 3600L;
                case "m" -> 60L;
                case "s" -> 1L;
                default -> 0L;
            };
            total += value * multiplier;
        }
        return total >= 0L ? OptionalLong.of(total) : OptionalLong.empty();
    }

    public static boolean isDisabledKeyword(String raw) {
        if (raw == null) {
            return false;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "off", "none", "disabled", "untimed", "unlimited", "0", "0s", "0m", "0h" -> true;
            default -> false;
        };
    }

    private static OptionalLong parseColonFormat(String input) {
        String[] parts = input.split(":");
        if (parts.length < 2 || parts.length > 3) {
            return OptionalLong.empty();
        }
        try {
            long seconds = 0L;
            for (String part : parts) {
                long value = Long.parseLong(part);
                if (value < 0) {
                    return OptionalLong.empty();
                }
                seconds = seconds * 60L + value;
            }
            return OptionalLong.of(seconds);
        } catch (NumberFormatException ex) {
            return OptionalLong.empty();
        }
    }

    /**
     * Formats seconds into a digital clock string (MM:SS or H:MM:SS).
     */
    public static String formatClock(long totalSeconds) {
        long clamped = Math.max(0L, totalSeconds);
        long hours = clamped / 3600L;
        long minutes = (clamped % 3600L) / 60L;
        long seconds = clamped % 60L;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format("%02d:%02d", minutes, seconds);
    }

    /**
     * Formats seconds into a human-friendly short label (e.g. "No Timer", "10m", "12m 30s", "1h 5m").
     */
    public static String formatShort(long totalSeconds) {
        if (totalSeconds <= 0L) {
            return "No Timer";
        }
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        StringBuilder sb = new StringBuilder();
        if (hours > 0) {
            sb.append(hours).append("h");
        }
        if (minutes > 0) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(minutes).append("m");
        }
        if (seconds > 0) {
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(seconds).append("s");
        }
        return sb.toString();
    }
}
