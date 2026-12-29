package dev.advancementhunt.config;

import dev.advancementhunt.model.Difficulty;
import dev.advancementhunt.model.HuntMode;
import dev.advancementhunt.model.MatchRules;
import dev.advancementhunt.model.TargetAdvancement;
import dev.advancementhunt.util.DurationParser;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class HuntConfig {

    private final JavaPlugin plugin;

    private long defaultTimerSeconds;
    private List<String> timerPresets;
    private Difficulty defaultDifficulty;
    private HuntMode defaultMode;
    private int countdownSeconds;
    private boolean spectatorsSeeHud;
    private boolean showBossBarWhenUntimed;
    private Set<Long> warningSeconds;
    private boolean skipAlreadyCompleted;
    private boolean healAndFeedOnStart;
    private boolean celebrationFireworks;
    private int disconnectGraceSeconds;
    private boolean requireTwoPlayers;
    private int trackerPingIntervalSeconds;
    private boolean defaultPvpEnabled;
    private boolean defaultKeepInventory;
    private boolean defaultRevokeTargetOnStart;
    private int defaultHeadstartGraceSeconds;
    private boolean defaultTrackerCompass;
    private boolean defaultHintsEnabled;
    private boolean defaultSyncSpawnOnStart;
    private int defaultSpawnSpreadRadius;
    private boolean defaultRematchNewWorld;
    private boolean discordEnabled;
    private String discordWebhookUrl;

    private final Map<Difficulty, Integer> difficultyPoints = new EnumMap<>(Difficulty.class);
    private final Map<Difficulty, List<TargetAdvancement>> pools = new EnumMap<>(Difficulty.class);
    private final List<TargetAdvancement> allAdvancements = new ArrayList<>();

    public HuntConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        String rawTimer = cfg.getString("default-timer", "20m");
        this.defaultTimerSeconds = DurationParser.parseSeconds(rawTimer).orElse(20L * 60L);

        List<String> presets = cfg.getStringList("timer-presets");
        this.timerPresets = presets.isEmpty() ? List.of("10m", "20m", "30m") : List.copyOf(presets);

        this.defaultDifficulty = Difficulty.fromString(cfg.getString("default-difficulty", "ALL"))
                .orElse(Difficulty.ALL);
        this.defaultMode = HuntMode.fromString(cfg.getString("default-mode", "SINGLE"))
                .orElse(HuntMode.SINGLE);

        this.countdownSeconds = Math.max(0, cfg.getInt("countdown-seconds", 3));
        this.spectatorsSeeHud = cfg.getBoolean("spectators-see-hud", true);
        this.showBossBarWhenUntimed = cfg.getBoolean("bossbar.show-when-untimed", true);

        Set<Long> warnings = new HashSet<>();
        for (int s : cfg.getIntegerList("bossbar.warning-seconds")) {
            if (s > 0) {
                warnings.add((long) s);
            }
        }
        this.warningSeconds = Set.copyOf(warnings);

        this.skipAlreadyCompleted = cfg.getBoolean("match.skip-already-completed", true);
        this.healAndFeedOnStart = cfg.getBoolean("match.heal-and-feed-on-start", true);
        this.celebrationFireworks = cfg.getBoolean("match.celebration-fireworks", true);
        this.disconnectGraceSeconds = Math.max(0, cfg.getInt("match.disconnect-grace-seconds", 0));
        this.requireTwoPlayers = cfg.getBoolean("match.require-two-players", true);
        this.trackerPingIntervalSeconds = Math.max(0, cfg.getInt("match.tracker-ping-interval-seconds", 120));

        this.defaultPvpEnabled = cfg.getBoolean("match.pvp-enabled", true);
        this.defaultKeepInventory = cfg.getBoolean("match.keep-inventory", false);
        this.defaultRevokeTargetOnStart = cfg.getBoolean("match.revoke-target-on-start", false);
        this.defaultHeadstartGraceSeconds = Math.max(0, cfg.getInt("match.headstart-grace-seconds", 60));
        this.defaultTrackerCompass = cfg.getBoolean("match.tracker-compass", false);
        this.defaultHintsEnabled = cfg.getBoolean("match.hints-enabled", true);
        this.defaultSyncSpawnOnStart = cfg.getBoolean("match.sync-spawn-on-start", false);
        this.defaultSpawnSpreadRadius = Math.max(0, cfg.getInt("match.spawn-spread-radius", 12));
        this.defaultRematchNewWorld = cfg.getBoolean("match.rematch-new-world", false);

        this.difficultyPoints.put(Difficulty.EASY, Math.max(1, cfg.getInt("points.EASY", 1)));
        this.difficultyPoints.put(Difficulty.MEDIUM, Math.max(1, cfg.getInt("points.MEDIUM", 2)));
        this.difficultyPoints.put(Difficulty.HARD, Math.max(1, cfg.getInt("points.HARD", 3)));
        this.difficultyPoints.put(Difficulty.ALL, 1);

        this.discordEnabled = cfg.getBoolean("discord.enabled", false);
        this.discordWebhookUrl = cfg.getString("discord.webhook-url", "").trim();

        loadAdvancements(cfg);
    }

    public MatchRules createDefaultRules() {
        return new MatchRules(
                defaultMode,
                defaultPvpEnabled,
                defaultKeepInventory,
                defaultRevokeTargetOnStart,
                defaultHeadstartGraceSeconds,
                defaultTrackerCompass,
                defaultHintsEnabled,
                defaultSyncSpawnOnStart,
                defaultSpawnSpreadRadius,
                defaultRematchNewWorld
        );
    }

    private void loadAdvancements(FileConfiguration cfg) {
        pools.clear();
        allAdvancements.clear();

        for (Difficulty diff : new Difficulty[]{Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD}) {
            pools.put(diff, new ArrayList<>());
        }

        ConfigurationSection section = cfg.getConfigurationSection("advancements");
        if (section == null) {
            plugin.getLogger().warning("No 'advancements' section found in config.yml.");
            return;
        }

        int missingCount = 0;
        for (Difficulty diff : new Difficulty[]{Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD}) {
            List<Map<?, ?>> entries = section.getMapList(diff.name());
            List<TargetAdvancement> targetList = pools.get(diff);

            for (Map<?, ?> entry : entries) {
                Object rawKey = entry.get("key");
                if (!(rawKey instanceof String keyStr) || keyStr.isBlank()) {
                    continue;
                }
                NamespacedKey key = NamespacedKey.fromString(keyStr.trim());
                if (key == null) {
                    plugin.getLogger().warning("Invalid advancement key in config.yml: " + keyStr);
                    missingCount++;
                    continue;
                }

                Advancement advancement = Bukkit.getAdvancement(key);
                if (advancement == null) {
                    plugin.getLogger().warning("Advancement not found on server (skipping): " + key);
                    missingCount++;
                    continue;
                }

                String fallbackName = entry.get("name") instanceof String n && !n.isBlank() ? n : key.getKey();
                String fallbackDesc = entry.get("description") instanceof String d ? d : "";
                String hint = entry.get("hint") instanceof String h ? h : "";

                TargetAdvancement target = new TargetAdvancement(key, advancement, fallbackName, fallbackDesc, hint, diff);
                targetList.add(target);
                allAdvancements.add(target);
            }
        }

        plugin.getLogger().info("Loaded " + allAdvancements.size() + " valid advancements"
                + (missingCount > 0 ? " (" + missingCount + " skipped)." : "."));
    }

    public List<TargetAdvancement> getPool(Difficulty difficulty) {
        if (difficulty == Difficulty.ALL) {
            return List.copyOf(allAdvancements);
        }
        return List.copyOf(pools.getOrDefault(difficulty, List.of()));
    }

    public Optional<TargetAdvancement> resolveAdvancement(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawKey.trim();
        NamespacedKey key = trimmed.contains(":")
                ? NamespacedKey.fromString(trimmed)
                : NamespacedKey.minecraft(trimmed);
        if (key == null) {
            return Optional.empty();
        }

        for (TargetAdvancement configured : allAdvancements) {
            if (configured.key().equals(key)) {
                return Optional.of(configured);
            }
        }

        Advancement adv = Bukkit.getAdvancement(key);
        if (adv == null) {
            return Optional.empty();
        }
        return Optional.of(new TargetAdvancement(key, adv, key.getKey(), "", "", Difficulty.ALL));
    }

    public int pointsFor(Difficulty difficulty) {
        return difficultyPoints.getOrDefault(difficulty, 1);
    }

    public long defaultTimerSeconds() {
        return defaultTimerSeconds;
    }

    public List<String> timerPresets() {
        return timerPresets;
    }

    public Difficulty defaultDifficulty() {
        return defaultDifficulty;
    }

    public HuntMode defaultMode() {
        return defaultMode;
    }

    public int countdownSeconds() {
        return countdownSeconds;
    }

    public boolean spectatorsSeeHud() {
        return spectatorsSeeHud;
    }

    public boolean showBossBarWhenUntimed() {
        return showBossBarWhenUntimed;
    }

    public Set<Long> warningSeconds() {
        return warningSeconds;
    }

    public boolean skipAlreadyCompleted() {
        return skipAlreadyCompleted;
    }

    public boolean healAndFeedOnStart() {
        return healAndFeedOnStart;
    }

    public boolean celebrationFireworks() {
        return celebrationFireworks;
    }

    public int disconnectGraceSeconds() {
        return disconnectGraceSeconds;
    }

    public boolean requireTwoPlayers() {
        return requireTwoPlayers;
    }

    public int trackerPingIntervalSeconds() {
        return trackerPingIntervalSeconds;
    }

    public boolean discordEnabled() {
        return discordEnabled && !discordWebhookUrl.isBlank();
    }

    public String discordWebhookUrl() {
        return discordWebhookUrl;
    }
}
