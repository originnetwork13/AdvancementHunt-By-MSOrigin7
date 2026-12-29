package dev.advancementhunt.stats;

import dev.advancementhunt.model.HuntMode;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

public final class StatsManager {

    private static final int MAX_HISTORY = 20;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private final JavaPlugin plugin;
    private final File file;
    private YamlConfiguration yaml;

    public record PlayerStats(
            String name,
            int wins,
            int losses,
            int draws,
            int currentStreak,
            int bestStreak,
            int advancementsCompleted
    ) {
    }

    public record MatchRecord(
            String timestamp,
            String mode,
            String players,
            String targetSummary,
            String winner,
            long durationSeconds
    ) {
    }

    public StatsManager(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        this.yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    public void recordAdvancementCompletion(UUID playerId, String playerName, NamespacedKey key, long elapsedSeconds) {
        String base = "players." + playerId;
        yaml.set(base + ".name", playerName);
        yaml.set(base + ".advancements-completed", yaml.getInt(base + ".advancements-completed", 0) + 1);

        String pbPath = base + ".best-times." + key.asString().replace('.', '_').replace(':', '_');
        long currentBest = yaml.getLong(pbPath, Long.MAX_VALUE);
        if (elapsedSeconds >= 0 && elapsedSeconds < currentBest) {
            yaml.set(pbPath, elapsedSeconds);
        }
        save();
    }

    public OptionalLong getPersonalBest(UUID playerId, NamespacedKey key) {
        String pbPath = "players." + playerId + ".best-times." + key.asString().replace('.', '_').replace(':', '_');
        if (!yaml.contains(pbPath)) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(yaml.getLong(pbPath));
    }

    public void recordMatchWin(
            UUID winnerId,
            String winnerName,
            List<Map.Entry<UUID, String>> allPlayers,
            HuntMode mode,
            String targetSummary,
            long durationSeconds
    ) {
        String winnerBase = "players." + winnerId;
        int wins = yaml.getInt(winnerBase + ".wins", 0) + 1;
        int streak = yaml.getInt(winnerBase + ".current-streak", 0) + 1;
        int bestStreak = Math.max(yaml.getInt(winnerBase + ".best-streak", 0), streak);
        yaml.set(winnerBase + ".name", winnerName);
        yaml.set(winnerBase + ".wins", wins);
        yaml.set(winnerBase + ".current-streak", streak);
        yaml.set(winnerBase + ".best-streak", bestStreak);

        for (Map.Entry<UUID, String> entry : allPlayers) {
            if (entry.getKey().equals(winnerId)) {
                continue;
            }
            String loserBase = "players." + entry.getKey();
            yaml.set(loserBase + ".name", entry.getValue());
            yaml.set(loserBase + ".losses", yaml.getInt(loserBase + ".losses", 0) + 1);
            yaml.set(loserBase + ".current-streak", 0);
        }

        appendHistory(new MatchRecord(
                DATE_FORMAT.format(Instant.now()),
                mode.displayName(),
                formatPlayers(allPlayers),
                targetSummary,
                winnerName,
                durationSeconds
        ));
        save();
    }

    public void recordMatchDraw(
            List<Map.Entry<UUID, String>> allPlayers,
            HuntMode mode,
            String targetSummary,
            long durationSeconds
    ) {
        for (Map.Entry<UUID, String> entry : allPlayers) {
            String base = "players." + entry.getKey();
            yaml.set(base + ".name", entry.getValue());
            yaml.set(base + ".draws", yaml.getInt(base + ".draws", 0) + 1);
        }

        appendHistory(new MatchRecord(
                DATE_FORMAT.format(Instant.now()),
                mode.displayName(),
                formatPlayers(allPlayers),
                targetSummary,
                "Draw",
                durationSeconds
        ));
        save();
    }

    public PlayerStats getStats(UUID uuid, String fallbackName) {
        String base = "players." + uuid;
        if (!yaml.isConfigurationSection(base)) {
            return new PlayerStats(fallbackName, 0, 0, 0, 0, 0, 0);
        }
        return new PlayerStats(
                yaml.getString(base + ".name", fallbackName),
                yaml.getInt(base + ".wins", 0),
                yaml.getInt(base + ".losses", 0),
                yaml.getInt(base + ".draws", 0),
                yaml.getInt(base + ".current-streak", 0),
                yaml.getInt(base + ".best-streak", 0),
                yaml.getInt(base + ".advancements-completed", 0)
        );
    }

    public List<MatchRecord> getHistory() {
        List<MatchRecord> records = new ArrayList<>();
        ConfigurationSection section = yaml.getConfigurationSection("history");
        if (section == null) {
            return records;
        }
        for (String key : section.getKeys(false)) {
            String base = "history." + key;
            records.add(new MatchRecord(
                    yaml.getString(base + ".timestamp", "?"),
                    yaml.getString(base + ".mode", "?"),
                    yaml.getString(base + ".players", "?"),
                    yaml.getString(base + ".target", "?"),
                    yaml.getString(base + ".winner", "?"),
                    yaml.getLong(base + ".duration", 0L)
            ));
        }
        return records;
    }

    private void appendHistory(MatchRecord record) {
        List<MatchRecord> existing = getHistory();
        existing.add(0, record);
        if (existing.size() > MAX_HISTORY) {
            existing = new ArrayList<>(existing.subList(0, MAX_HISTORY));
        }
        yaml.set("history", null);
        for (int i = 0; i < existing.size(); i++) {
            MatchRecord rec = existing.get(i);
            String base = "history." + i;
            yaml.set(base + ".timestamp", rec.timestamp());
            yaml.set(base + ".mode", rec.mode());
            yaml.set(base + ".players", rec.players());
            yaml.set(base + ".target", rec.targetSummary());
            yaml.set(base + ".winner", rec.winner());
            yaml.set(base + ".duration", rec.durationSeconds());
        }
    }

    private String formatPlayers(List<Map.Entry<UUID, String>> players) {
        if (players.isEmpty()) return "None";
        if (players.size() == 1) return players.get(0).getValue();
        return players.get(0).getValue() + " vs " + players.get(1).getValue();
    }

    public void save() {
        try {
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Failed to save stats.yml: " + ex.getMessage());
        }
    }
}
