package dev.advancementhunt.game;

import dev.advancementhunt.config.HuntConfig;
import dev.advancementhunt.discord.DiscordNotifier;
import dev.advancementhunt.model.Difficulty;
import dev.advancementhunt.model.HuntMode;
import dev.advancementhunt.model.HuntState;
import dev.advancementhunt.model.MatchRules;
import dev.advancementhunt.model.TargetAdvancement;
import dev.advancementhunt.stats.StatsManager;
import dev.advancementhunt.util.DurationParser;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class HuntManager {

    public static final int MAX_HUNTERS = 2;
    public static final Component PREFIX = Component.text()
            .append(Component.text("[", NamedTextColor.DARK_GRAY))
            .append(Component.text("AdvancementHunt", NamedTextColor.GOLD, TextDecoration.BOLD))
            .append(Component.text("] ", NamedTextColor.DARK_GRAY))
            .build();

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    private final JavaPlugin plugin;
    private final HuntConfig config;
    private final StatsManager stats;
    private final DiscordNotifier discord;
    private final ArenaWorldManager worldManager;
    private final TrackerService trackerService;
    private final NamespacedKey celebrationFireworkKey;

    private final Set<UUID> hunters = new LinkedHashSet<>();
    private final Map<UUID, BukkitTask> disconnectTasks = new HashMap<>();
    private final Map<UUID, Integer> scores = new LinkedHashMap<>();
    private final Map<UUID, String> hunterNames = new LinkedHashMap<>();
    private final Set<UUID> skipVotes = new HashSet<>();
    private final Set<NamespacedKey> usedThisMatch = new HashSet<>();

    // Lockout mode board: advancement key -> owner UUID (null if unclaimed)
    private final List<TargetAdvancement> lockoutGoals = new ArrayList<>();
    private final Map<NamespacedKey, UUID> lockoutClaims = new HashMap<>();

    private final MatchRules rules;
    private HuntState state = HuntState.IDLE;
    private Difficulty selectedDifficulty;
    private long selectedTimerSeconds;
    private TargetAdvancement explicitNextTarget;
    private TargetAdvancement currentTarget;

    // Rematch memory
    private HuntMode lastMode;
    private Difficulty lastDifficulty;
    private long lastTimerSeconds;

    private long totalDurationSeconds;
    private long remainingSeconds;
    private long elapsedSeconds;
    private long roundStartedElapsed;
    private boolean halfwayHintSent;
    private int currentRound = 1;

    private BossBar bossBar;
    private BukkitTask activeTask;

    public HuntManager(
            JavaPlugin plugin,
            HuntConfig config,
            StatsManager stats,
            DiscordNotifier discord,
            ArenaWorldManager worldManager,
            TrackerService trackerService
    ) {
        this.plugin = plugin;
        this.config = config;
        this.stats = stats;
        this.discord = discord;
        this.worldManager = worldManager;
        this.trackerService = trackerService;
        this.celebrationFireworkKey = new NamespacedKey(plugin, "celebration_firework");
        this.rules = config.createDefaultRules();
        this.selectedDifficulty = config.defaultDifficulty();
        this.selectedTimerSeconds = config.defaultTimerSeconds();
    }

    public NamespacedKey celebrationFireworkKey() {
        return celebrationFireworkKey;
    }

    public TrackerService trackerService() {
        return trackerService;
    }

    public StatsManager stats() {
        return stats;
    }

    public MatchRules rules() {
        return rules;
    }

    public HuntState state() {
        return state;
    }

    public Difficulty selectedDifficulty() {
        return selectedDifficulty;
    }

    public void setSelectedDifficulty(Difficulty difficulty) {
        this.selectedDifficulty = difficulty;
    }

    public long selectedTimerSeconds() {
        return selectedTimerSeconds;
    }

    public void setSelectedTimerSeconds(long seconds) {
        long safe = Math.max(0L, seconds);
        this.selectedTimerSeconds = safe;
        if (state == HuntState.ACTIVE) {
            this.totalDurationSeconds = safe;
            this.remainingSeconds = safe;
            updateBossBar();
        }
    }

    public TargetAdvancement explicitNextTarget() {
        return explicitNextTarget;
    }

    public void setExplicitNextTarget(TargetAdvancement target) {
        this.explicitNextTarget = target;
    }

    public TargetAdvancement currentTarget() {
        return currentTarget;
    }

    public List<TargetAdvancement> lockoutGoals() {
        return Collections.unmodifiableList(lockoutGoals);
    }

    public Map<NamespacedKey, UUID> lockoutClaims() {
        return Collections.unmodifiableMap(lockoutClaims);
    }

    public long remainingSeconds() {
        return remainingSeconds;
    }

    public long elapsedSeconds() {
        return elapsedSeconds;
    }

    public Set<UUID> hunterIds() {
        return Collections.unmodifiableSet(hunters);
    }

    public boolean isHunter(UUID uuid) {
        return hunters.contains(uuid);
    }

    public boolean shouldKeepInventory(Player player) {
        return state == HuntState.ACTIVE && rules.keepInventory() && hunters.contains(player.getUniqueId());
    }

    public boolean isPvpAllowed(Player victim, Player attacker) {
        if (state != HuntState.ACTIVE) {
            return true;
        }
        if (!hunters.contains(victim.getUniqueId()) || !hunters.contains(attacker.getUniqueId())) {
            return true;
        }
        if (!rules.pvpEnabled()) {
            attacker.sendActionBar(Component.text("PvP is disabled for this hunt.", NamedTextColor.RED));
            return false;
        }
        long graceLeft = rules.headstartGraceSeconds() - elapsedSeconds;
        if (graceLeft > 0) {
            attacker.sendActionBar(Component.text("Grace period active! PvP unlocks in " + graceLeft + "s.", NamedTextColor.YELLOW));
            return false;
        }
        return true;
    }

    public List<Player> onlineHunters() {
        List<Player> list = new ArrayList<>();
        for (UUID uuid : hunters) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                list.add(player);
            }
        }
        return list;
    }

    public Player opponentOf(Player player) {
        for (UUID uuid : hunters) {
            if (!uuid.equals(player.getUniqueId())) {
                return Bukkit.getPlayer(uuid);
            }
        }
        return null;
    }

    public boolean join(Player player) {
        if (state != HuntState.IDLE) {
            player.sendMessage(PREFIX.append(Component.text("A hunt is already in progress.", NamedTextColor.RED)));
            return false;
        }
        if (hunters.contains(player.getUniqueId())) {
            player.sendMessage(PREFIX.append(Component.text("You are already queued for the hunt.", NamedTextColor.YELLOW)));
            return false;
        }
        if (hunters.size() >= MAX_HUNTERS) {
            player.sendMessage(PREFIX.append(Component.text("The hunt is full (2/2 players). Wait for a slot or use /hunt players.", NamedTextColor.RED)));
            return false;
        }
        hunters.add(player.getUniqueId());
        hunterNames.put(player.getUniqueId(), player.getName());
        broadcast(Component.text(player.getName(), NamedTextColor.AQUA)
                .append(Component.text(" joined the hunt! (", NamedTextColor.GRAY))
                .append(Component.text(hunters.size() + "/" + MAX_HUNTERS, NamedTextColor.GOLD))
                .append(Component.text(")", NamedTextColor.GRAY)));
        return true;
    }

    public boolean leave(Player player) {
        if (state != HuntState.IDLE) {
            player.sendMessage(PREFIX.append(Component.text("Cannot leave while a hunt is running. Use /hunt stop.", NamedTextColor.RED)));
            return false;
        }
        if (!hunters.remove(player.getUniqueId())) {
            player.sendMessage(PREFIX.append(Component.text("You are not currently queued for the hunt.", NamedTextColor.YELLOW)));
            return false;
        }
        broadcast(Component.text(player.getName(), NamedTextColor.AQUA)
                .append(Component.text(" left the hunt. (", NamedTextColor.GRAY))
                .append(Component.text(hunters.size() + "/" + MAX_HUNTERS, NamedTextColor.GOLD))
                .append(Component.text(")", NamedTextColor.GRAY)));
        return true;
    }

    public void setHunters(Player first, Player second) {
        if (state != HuntState.IDLE) {
            throw new IllegalStateException("Cannot change hunters while a hunt is active.");
        }
        hunters.clear();
        hunters.add(first.getUniqueId());
        hunters.add(second.getUniqueId());
        hunterNames.put(first.getUniqueId(), first.getName());
        hunterNames.put(second.getUniqueId(), second.getName());
        broadcast(Component.text("Hunters set to ", NamedTextColor.GRAY)
                .append(Component.text(first.getName(), NamedTextColor.AQUA))
                .append(Component.text(" vs ", NamedTextColor.DARK_GRAY))
                .append(Component.text(second.getName(), NamedTextColor.LIGHT_PURPLE))
                .append(Component.text("!", NamedTextColor.GRAY)));
    }

    public boolean rematch(CommandSender initiator, boolean forceNewWorld) {
        if (state != HuntState.IDLE) {
            initiator.sendMessage(PREFIX.append(Component.text("Stop the active hunt before starting a rematch.", NamedTextColor.RED)));
            return false;
        }
        if (lastMode != null) {
            rules.setMode(lastMode);
        }
        Difficulty diff = lastDifficulty != null ? lastDifficulty : selectedDifficulty;
        long timer = lastTimerSeconds >= 0 && lastMode != null ? lastTimerSeconds : selectedTimerSeconds;
        return startHuntInternal(initiator, timer, diff, null, forceNewWorld || rules.rematchNewWorld());
    }

    public boolean startHunt(
            CommandSender initiator,
            Long overrideTimerSeconds,
            Difficulty overrideDifficulty,
            TargetAdvancement explicitTarget
    ) {
        return startHuntInternal(initiator, overrideTimerSeconds, overrideDifficulty, explicitTarget, false);
    }

    private boolean startHuntInternal(
            CommandSender initiator,
            Long overrideTimerSeconds,
            Difficulty overrideDifficulty,
            TargetAdvancement explicitTarget,
            boolean createNewWorld
    ) {
        if (state != HuntState.IDLE) {
            initiator.sendMessage(PREFIX.append(Component.text("A hunt is already running! Use /hunt stop first.", NamedTextColor.RED)));
            return false;
        }

        if (hunters.isEmpty()) {
            List<? extends Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
            if (config.requireTwoPlayers() && online.size() == 2) {
                hunters.add(online.get(0).getUniqueId());
                hunters.add(online.get(1).getUniqueId());
            } else if (!config.requireTwoPlayers() && !online.isEmpty()) {
                for (int i = 0; i < Math.min(MAX_HUNTERS, online.size()); i++) {
                    hunters.add(online.get(i).getUniqueId());
                }
            }
        }

        List<Player> activePlayers = onlineHunters();
        int required = config.requireTwoPlayers() ? MAX_HUNTERS : 1;
        if (activePlayers.size() < required) {
            initiator.sendMessage(PREFIX.append(Component.text(
                    "Need " + required + " online hunter(s) to start (currently " + activePlayers.size() + "). "
                            + "Use /hunt join or /hunt players <p1> <p2>.",
                    NamedTextColor.RED)));
            return false;
        }

        Difficulty difficulty = overrideDifficulty != null ? overrideDifficulty : selectedDifficulty;
        long timerSeconds = overrideTimerSeconds != null ? Math.max(0L, overrideTimerSeconds) : selectedTimerSeconds;
        HuntMode mode = rules.mode();

        // Points mode requires a timer so the match can finish meaningfully
        if (mode == HuntMode.POINTS && timerSeconds <= 0) {
            timerSeconds = 20L * 60L;
            initiator.sendMessage(PREFIX.append(Component.text("Points Race requires a timer — defaulting to 20m.", NamedTextColor.YELLOW)));
        }

        TargetAdvancement resolvedExplicit = explicitTarget != null ? explicitTarget : explicitNextTarget;
        this.explicitNextTarget = null;

        this.scores.clear();
        this.hunterNames.clear();
        this.skipVotes.clear();
        this.usedThisMatch.clear();
        this.lockoutGoals.clear();
        this.lockoutClaims.clear();
        this.currentRound = 1;
        this.halfwayHintSent = false;

        for (Player player : activePlayers) {
            scores.put(player.getUniqueId(), 0);
            hunterNames.put(player.getUniqueId(), player.getName());
        }

        if (mode.isLockout()) {
            List<TargetAdvancement> goals = pickMultipleTargets(difficulty, activePlayers, mode.count());
            if (goals.isEmpty()) {
                initiator.sendMessage(PREFIX.append(Component.text("No valid advancements available for Lockout mode.", NamedTextColor.RED)));
                return false;
            }
            lockoutGoals.addAll(goals);
            this.currentTarget = goals.get(0);
            if (rules.revokeTargetOnStart()) {
                for (Player player : activePlayers) {
                    for (TargetAdvancement goal : goals) {
                        revokeAdvancement(player, goal.advancement());
                    }
                }
            }
        } else {
            TargetAdvancement target = resolvedExplicit != null
                    ? resolvedExplicit
                    : pickRandomTarget(difficulty, activePlayers, null).orElse(null);
            if (target == null) {
                initiator.sendMessage(PREFIX.append(Component.text(
                        "No valid advancements found for difficulty " + difficulty.displayName() + ". Check config.yml.",
                        NamedTextColor.RED)));
                return false;
            }
            this.currentTarget = target;
            this.usedThisMatch.add(target.key());
            if (rules.revokeTargetOnStart()) {
                for (Player player : activePlayers) {
                    revokeAdvancement(player, target.advancement());
                }
            }
        }

        this.selectedDifficulty = difficulty;
        this.selectedTimerSeconds = timerSeconds;
        this.totalDurationSeconds = timerSeconds;
        this.remainingSeconds = timerSeconds;
        this.elapsedSeconds = 0L;
        this.roundStartedElapsed = 0L;

        this.lastMode = mode;
        this.lastDifficulty = difficulty;
        this.lastTimerSeconds = timerSeconds;

        // Optional fresh arena world & fair spawn sync
        World arenaWorld = null;
        if (createNewWorld) {
            broadcast(Component.text("Generating a fresh random-seed world for the hunt...", NamedTextColor.AQUA));
            arenaWorld = worldManager.createFreshArenaWorld();
        }
        if (arenaWorld != null || rules.syncSpawnOnStart()) {
            worldManager.syncHuntersSpawn(activePlayers, arenaWorld, rules.spawnSpreadRadius());
        }

        for (Player player : activePlayers) {
            if (config.healAndFeedOnStart()) {
                AttributeInstance maxHealthAttr = player.getAttribute(Attribute.MAX_HEALTH);
                double maxHealth = maxHealthAttr != null ? maxHealthAttr.getValue() : 20.0;
                player.setHealth(maxHealth);
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
                player.setFireTicks(0);
            }
            if (rules.trackerCompass()) {
                trackerService.giveCompass(player);
            }
        }

        int countdown = config.countdownSeconds();
        if (countdown > 0) {
            startCountdown(countdown);
        } else {
            beginActiveHunt();
        }
        return true;
    }

    private void startCountdown(int seconds) {
        this.state = HuntState.COUNTDOWN;
        cancelActiveTask();

        final int[] counter = {seconds};
        this.activeTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            int current = counter[0];
            if (current <= 0) {
                cancelActiveTask();
                beginActiveHunt();
                return;
            }

            NamedTextColor color = switch (current) {
                case 3 -> NamedTextColor.YELLOW;
                case 2 -> NamedTextColor.GOLD;
                default -> NamedTextColor.RED;
            };

            Title title = Title.title(
                    Component.text(String.valueOf(current), color, TextDecoration.BOLD),
                    Component.text(rules.mode().displayName() + " starting...", NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ofMillis(150))
            );
            for (Player viewer : hudViewers()) {
                viewer.showTitle(title);
                viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f + (3 - Math.min(3, current)) * 0.25f);
            }
            counter[0]--;
        }, 0L, 20L);
    }

    private void beginActiveHunt() {
        this.state = HuntState.ACTIVE;
        this.elapsedSeconds = 0L;
        this.roundStartedElapsed = 0L;
        this.remainingSeconds = this.totalDurationSeconds;

        if (rules.mode().isLockout()) {
            announceLockoutStart();
        } else {
            announceTargetOnTitle(currentTarget, true);
        }
        setupBossBar();
        startTimerLoop();

        String targetDesc = rules.mode().isLockout()
                ? lockoutGoals.size() + " shared goals"
                : plainTitle(currentTarget);
        discord.sendEmbed(
                "Advancement Hunt Started (" + rules.mode().displayName() + ")",
                "**Hunters:** " + plainHunters()
                        + "\n**Target:** " + targetDesc
                        + "\n**Timer:** " + DurationParser.formatShort(totalDurationSeconds)
                        + "\n**Difficulty:** " + selectedDifficulty.displayName(),
                0x2ECC71
        );
    }

    public boolean voteSkip(Player player) {
        if (state != HuntState.ACTIVE) {
            player.sendMessage(PREFIX.append(Component.text("There is no active hunt to skip.", NamedTextColor.RED)));
            return false;
        }
        if (!hunters.contains(player.getUniqueId())) {
            player.sendMessage(PREFIX.append(Component.text("Only active hunters can vote to skip.", NamedTextColor.RED)));
            return false;
        }
        if (!skipVotes.add(player.getUniqueId())) {
            player.sendMessage(PREFIX.append(Component.text("You already voted to skip.", NamedTextColor.YELLOW)));
            return false;
        }

        int needed = Math.max(1, onlineHunters().size());
        if (skipVotes.size() >= needed) {
            skipVotes.clear();
            broadcast(Component.text("Skip vote passed! Rerolling...", NamedTextColor.AQUA, TextDecoration.BOLD));
            rerollInternal("Vote Skip");
        } else {
            broadcast(Component.text(player.getName(), NamedTextColor.AQUA)
                    .append(Component.text(" voted to skip! (" + skipVotes.size() + "/" + needed + ") ", NamedTextColor.GRAY))
                    .append(Component.text("Type /hunt skip to agree.", NamedTextColor.YELLOW)));
        }
        return true;
    }

    public boolean rerollTarget(CommandSender initiator) {
        if (state != HuntState.ACTIVE) {
            initiator.sendMessage(PREFIX.append(Component.text("There is no active hunt to reroll.", NamedTextColor.RED)));
            return false;
        }
        skipVotes.clear();
        return rerollInternal(initiator.getName());
    }

    private boolean rerollInternal(String reason) {
        List<Player> activePlayers = onlineHunters();
        if (rules.mode().isLockout()) {
            // Replace one unclaimed goal
            int replaceIdx = -1;
            for (int i = 0; i < lockoutGoals.size(); i++) {
                if (!lockoutClaims.containsKey(lockoutGoals.get(i).key())) {
                    replaceIdx = i;
                    break;
                }
            }
            if (replaceIdx == -1) {
                return false;
            }
            TargetAdvancement oldGoal = lockoutGoals.get(replaceIdx);
            Optional<TargetAdvancement> replacement = pickRandomTarget(selectedDifficulty, activePlayers, oldGoal);
            if (replacement.isEmpty()) {
                return false;
            }
            lockoutGoals.set(replaceIdx, replacement.get());
            usedThisMatch.add(replacement.get().key());
            broadcast(Component.text("Lockout goal swapped (" + reason + "): ", NamedTextColor.GRAY)
                    .append(oldGoal.titleComponent().color(NamedTextColor.RED))
                    .append(Component.text(" → ", NamedTextColor.DARK_GRAY))
                    .append(replacement.get().titleComponent().color(replacement.get().frameColor())));
            return true;
        }

        TargetAdvancement previous = currentTarget;
        Optional<TargetAdvancement> next = pickRandomTarget(selectedDifficulty, activePlayers, previous);
        if (next.isEmpty()) {
            return false;
        }
        this.currentTarget = next.get();
        this.usedThisMatch.add(currentTarget.key());
        this.roundStartedElapsed = elapsedSeconds;
        this.halfwayHintSent = false;

        if (rules.revokeTargetOnStart()) {
            for (Player player : activePlayers) {
                revokeAdvancement(player, currentTarget.advancement());
            }
        }
        updateBossBar();
        announceTargetOnTitle(currentTarget, false);
        broadcast(Component.text("Target rerolled (" + reason + ") → ", NamedTextColor.GRAY)
                .append(currentTarget.titleComponent().color(currentTarget.frameColor())));
        return true;
    }

    public void sendHint(CommandSender sender) {
        if (state != HuntState.ACTIVE || currentTarget == null) {
            sender.sendMessage(PREFIX.append(Component.text("No active hunt right now.", NamedTextColor.YELLOW)));
            return;
        }
        if (!rules.hintsEnabled()) {
            sender.sendMessage(PREFIX.append(Component.text("Hints are disabled for this match.", NamedTextColor.RED)));
            return;
        }
        if (rules.mode().isLockout()) {
            sender.sendMessage(PREFIX.append(Component.text("Lockout Goals & Hints:", NamedTextColor.GOLD)));
            for (TargetAdvancement goal : lockoutGoals) {
                if (lockoutClaims.containsKey(goal.key())) {
                    continue;
                }
                String h = goal.hasHint() ? goal.hint() : "Check your advancement tree (L).";
                sender.sendMessage(Component.text(" • ", NamedTextColor.DARK_GRAY)
                        .append(goal.titleComponent().color(goal.frameColor()))
                        .append(Component.text(": " + h, NamedTextColor.GRAY)));
            }
            return;
        }
        String hintText = currentTarget.hasHint()
                ? currentTarget.hint()
                : "No custom hint set — check the advancement description!";
        sender.sendMessage(PREFIX.append(Component.text("Hint for ", NamedTextColor.GOLD))
                .append(currentTarget.titleComponent().color(currentTarget.frameColor()))
                .append(Component.text(": ", NamedTextColor.GRAY))
                .append(Component.text(hintText, NamedTextColor.WHITE)));
    }

    private void announceLockoutStart() {
        Title title = Title.title(
                Component.text(rules.mode().displayName().toUpperCase(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD),
                Component.text("Complete shared goals to lock out your opponent!", NamedTextColor.WHITE),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(800))
        );
        for (Player viewer : hudViewers()) {
            viewer.showTitle(title);
            viewer.playSound(viewer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.0f);
            viewer.sendMessage(Component.empty());
            viewer.sendMessage(PREFIX.append(Component.text(rules.mode().displayName() + " Started!", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)));
            viewer.sendMessage(PREFIX.append(Component.text("Goals (use /hunt goals or /hunt hint):", NamedTextColor.GRAY)));
            for (TargetAdvancement goal : lockoutGoals) {
                viewer.sendMessage(Component.text(" • ", NamedTextColor.DARK_GRAY)
                        .append(goal.titleComponent().color(goal.frameColor()).decorate(TextDecoration.BOLD))
                        .append(Component.text(" — ", NamedTextColor.DARK_GRAY))
                        .append(goal.descriptionComponent().color(NamedTextColor.WHITE)));
            }
            viewer.sendMessage(Component.empty());
        }
    }

    private void announceTargetOnTitle(TargetAdvancement target, boolean isGameStart) {
        Component titleText = target.titleComponent()
                .color(target.frameColor())
                .decorate(TextDecoration.BOLD);

        Component subtitleText = Component.text()
                .append(Component.text("Hunt: ", NamedTextColor.GRAY))
                .append(target.descriptionComponent().color(NamedTextColor.WHITE))
                .build();

        Title title = Title.title(
                titleText,
                subtitleText,
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(800))
        );

        String timerText = totalDurationSeconds > 0
                ? DurationParser.formatShort(totalDurationSeconds)
                : "No Timer";

        String roundBadge = rules.mode().isBestOf() ? " • Round " + currentRound : "";
        Component header = isGameStart
                ? Component.text("GO! " + rules.mode().displayName() + " Hunt has begun!" + roundBadge, NamedTextColor.GREEN, TextDecoration.BOLD)
                : Component.text("NEXT TARGET ADVANCEMENT!" + roundBadge, NamedTextColor.AQUA, TextDecoration.BOLD);

        Component targetLine = Component.text()
                .append(Component.text("Target: ", NamedTextColor.GRAY))
                .append(target.titleComponent().color(target.frameColor()).decorate(TextDecoration.BOLD))
                .append(Component.text(" (" + target.frameLabel() + " • " + target.difficulty().displayName() + ")", NamedTextColor.DARK_GRAY))
                .build();

        Component descLine = Component.text()
                .append(Component.text("Goal: ", NamedTextColor.GRAY))
                .append(target.descriptionComponent().color(NamedTextColor.WHITE))
                .build();

        Component infoLine = Component.text()
                .append(Component.text("Timer: ", NamedTextColor.GRAY))
                .append(Component.text(timerText, totalDurationSeconds > 0 ? NamedTextColor.YELLOW : NamedTextColor.AQUA))
                .append(Component.text("  |  PvP: ", NamedTextColor.GRAY))
                .append(Component.text(rules.pvpEnabled() ? "ON" : "OFF", rules.pvpEnabled() ? NamedTextColor.RED : NamedTextColor.GREEN))
                .append(Component.text("  |  Hunters: ", NamedTextColor.GRAY))
                .append(formatHunterNames())
                .build();

        for (Player viewer : hudViewers()) {
            viewer.showTitle(title);
            viewer.playSound(
                    viewer.getLocation(),
                    isGameStart ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_EXPERIENCE_ORB_PICKUP,
                    0.9f,
                    1.0f
            );
            viewer.sendMessage(Component.empty());
            viewer.sendMessage(PREFIX.append(header));
            viewer.sendMessage(PREFIX.append(targetLine));
            viewer.sendMessage(PREFIX.append(descLine));
            viewer.sendMessage(PREFIX.append(infoLine));
            viewer.sendMessage(Component.empty());
        }
    }

    private void setupBossBar() {
        hideBossBar();
        if (totalDurationSeconds <= 0 && !config.showBossBarWhenUntimed()) {
            return;
        }
        this.bossBar = BossBar.bossBar(
                buildBossBarTitle(),
                calculateBossBarProgress(),
                calculateBossBarColor(),
                BossBar.Overlay.PROGRESS
        );
        for (Player viewer : hudViewers()) {
            viewer.showBossBar(bossBar);
        }
    }

    private void updateBossBar() {
        if (currentTarget == null && !rules.mode().isLockout()) {
            hideBossBar();
            return;
        }
        if (totalDurationSeconds <= 0 && !config.showBossBarWhenUntimed()) {
            hideBossBar();
            return;
        }
        if (bossBar == null) {
            setupBossBar();
            return;
        }
        bossBar.name(buildBossBarTitle());
        bossBar.progress(calculateBossBarProgress());
        bossBar.color(calculateBossBarColor());
    }

    private Component buildBossBarTitle() {
        Component base;
        if (rules.mode().isLockout()) {
            int claimed = lockoutClaims.size();
            base = Component.text()
                    .append(Component.text(rules.mode().displayName() + ": ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                    .append(Component.text(claimed + "/" + lockoutGoals.size() + " Claimed", NamedTextColor.WHITE))
                    .build();
        } else {
            base = Component.text()
                    .append(Component.text("Target: ", NamedTextColor.GRAY))
                    .append(currentTarget.titleComponent().color(currentTarget.frameColor()).decorate(TextDecoration.BOLD))
                    .build();
        }

        if (totalDurationSeconds <= 0) {
            return Component.text()
                    .append(base)
                    .append(Component.text("  •  ", NamedTextColor.DARK_GRAY))
                    .append(Component.text("No Timer", NamedTextColor.AQUA))
                    .build();
        }

        NamedTextColor timeColor = remainingSeconds <= 30
                ? NamedTextColor.RED
                : remainingSeconds <= 60 ? NamedTextColor.YELLOW : NamedTextColor.WHITE;

        return Component.text()
                .append(base)
                .append(Component.text("  •  ", NamedTextColor.DARK_GRAY))
                .append(Component.text(DurationParser.formatClock(remainingSeconds), timeColor, TextDecoration.BOLD))
                .build();
    }

    private float calculateBossBarProgress() {
        if (totalDurationSeconds <= 0) {
            return 1.0f;
        }
        float ratio = (float) remainingSeconds / (float) totalDurationSeconds;
        return Math.max(0.0f, Math.min(1.0f, ratio));
    }

    private BossBar.Color calculateBossBarColor() {
        if (totalDurationSeconds <= 0) {
            return BossBar.Color.BLUE;
        }
        float progress = calculateBossBarProgress();
        if (progress > 0.5f) {
            return BossBar.Color.GREEN;
        }
        if (progress > 0.2f) {
            return BossBar.Color.YELLOW;
        }
        return BossBar.Color.RED;
    }

    private void startTimerLoop() {
        cancelActiveTask();
        this.activeTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (state != HuntState.ACTIVE) {
                cancelActiveTask();
                return;
            }

            elapsedSeconds++;

            // Announce PvP grace period end
            if (rules.pvpEnabled() && rules.headstartGraceSeconds() > 0 && elapsedSeconds == rules.headstartGraceSeconds()) {
                broadcast(Component.text("Grace period is over! PvP is now enabled.", NamedTextColor.RED, TextDecoration.BOLD));
                for (Player viewer : hudViewers()) {
                    viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.7f);
                }
            }

            // Update opponent tracker compass every second
            if (rules.trackerCompass()) {
                int pingInterval = config.trackerPingIntervalSeconds();
                boolean shouldPing = pingInterval > 0 && elapsedSeconds % pingInterval == 0;
                for (Player hunter : onlineHunters()) {
                    Player opponent = opponentOf(hunter);
                    trackerService.updateCompass(hunter, opponent);
                    if (shouldPing) {
                        trackerService.sendPing(hunter, opponent);
                    }
                }
            }

            if (totalDurationSeconds > 0) {
                remainingSeconds--;
                updateBossBar();

                // Automatic halfway hint
                if (rules.hintsEnabled() && !halfwayHintSent && remainingSeconds == totalDurationSeconds / 2 && totalDurationSeconds >= 60) {
                    halfwayHintSent = true;
                    if (!rules.mode().isLockout() && currentTarget != null && currentTarget.hasHint()) {
                        broadcast(Component.text("Halfway Hint: ", NamedTextColor.GOLD, TextDecoration.BOLD)
                                .append(Component.text(currentTarget.hint(), NamedTextColor.WHITE)));
                    }
                }

                if (config.warningSeconds().contains(remainingSeconds)) {
                    broadcastTimerWarning(remainingSeconds);
                }

                if (remainingSeconds <= 0) {
                    handleTimeout();
                    return;
                }
            }
        }, 20L, 20L);
    }

    private void broadcastTimerWarning(long secondsLeft) {
        String label = secondsLeft >= 60 ? DurationParser.formatShort(secondsLeft) : secondsLeft + "s";
        NamedTextColor color = secondsLeft <= 10 ? NamedTextColor.RED : NamedTextColor.YELLOW;
        Component msg = Component.text()
                .append(Component.text("Time remaining: ", NamedTextColor.GRAY))
                .append(Component.text(label, color, TextDecoration.BOLD))
                .build();

        float pitch = secondsLeft <= 5 ? 1.5f : 1.0f;
        for (Player viewer : hudViewers()) {
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, pitch);
            if (secondsLeft >= 10) {
                viewer.sendMessage(PREFIX.append(msg));
            } else {
                viewer.sendActionBar(msg);
            }
        }
    }

    public void handleCriterionGranted(Player player, Advancement advancement) {
        if (state != HuntState.ACTIVE || !hunters.contains(player.getUniqueId())) {
            return;
        }
        TargetAdvancement relevant = null;
        if (rules.mode().isLockout()) {
            for (TargetAdvancement goal : lockoutGoals) {
                if (goal.key().equals(advancement.getKey()) && !lockoutClaims.containsKey(goal.key())) {
                    relevant = goal;
                    break;
                }
            }
        } else if (currentTarget != null && currentTarget.key().equals(advancement.getKey())) {
            relevant = currentTarget;
        }
        if (relevant == null || relevant.totalCriteria() <= 1) {
            return;
        }

        AdvancementProgress progress = player.getAdvancementProgress(advancement);
        int done = progress.getAwardedCriteria().size();
        int total = relevant.totalCriteria();
        player.sendActionBar(Component.text()
                .append(relevant.titleComponent().color(relevant.frameColor()))
                .append(Component.text(" Progress: ", NamedTextColor.GRAY))
                .append(Component.text(done + "/" + total, NamedTextColor.AQUA, TextDecoration.BOLD))
                .build());
    }

    public void handleAdvancementCompleted(Player player, Advancement advancement) {
        if (state != HuntState.ACTIVE || !hunters.contains(player.getUniqueId())) {
            return;
        }

        if (rules.mode().isLockout()) {
            handleLockoutCompletion(player, advancement);
            return;
        }

        if (currentTarget == null || !advancement.getKey().equals(currentTarget.key())) {
            return;
        }

        TargetAdvancement completed = currentTarget;
        long roundTime = Math.max(0L, elapsedSeconds - roundStartedElapsed);
        stats.recordAdvancementCompletion(player.getUniqueId(), player.getName(), completed.key(), roundTime);

        switch (rules.mode()) {
            case SINGLE -> endMatchVictory(player, plainTitle(completed));
            case BEST_OF_3, BEST_OF_5 -> {
                int newScore = scores.getOrDefault(player.getUniqueId(), 0) + 1;
                scores.put(player.getUniqueId(), newScore);
                int targetWins = rules.mode().roundsToWin();

                if (newScore >= targetWins) {
                    endMatchVictory(player, rules.mode().displayName() + " (" + newScore + " rounds)");
                } else {
                    broadcast(Component.text(player.getName(), NamedTextColor.GOLD, TextDecoration.BOLD)
                            .append(Component.text(" won Round " + currentRound + " (" + newScore + "/" + targetWins + ")!", NamedTextColor.GREEN)));
                    discord.sendEmbed(
                            "Round " + currentRound + " Won!",
                            "**" + player.getName() + "** completed **" + plainTitle(completed) + "** in "
                                    + DurationParser.formatClock(roundTime) + " (" + newScore + "/" + targetWins + ").",
                            0xF1C40F
                    );
                    currentRound++;
                    if (config.celebrationFireworks()) {
                        launchCelebrationFireworks(player);
                    }
                    rerollInternal("Next Round");
                }
            }
            case POINTS -> {
                int pts = config.pointsFor(completed.difficulty());
                int newScore = scores.getOrDefault(player.getUniqueId(), 0) + pts;
                scores.put(player.getUniqueId(), newScore);
                broadcast(Component.text(player.getName(), NamedTextColor.GOLD, TextDecoration.BOLD)
                        .append(Component.text(" +" + pts + " pt(s) for ", NamedTextColor.GREEN))
                        .append(completed.titleComponent().color(completed.frameColor()))
                        .append(Component.text(" (Total: " + newScore + ")", NamedTextColor.AQUA)));
                if (config.celebrationFireworks()) {
                    launchCelebrationFireworks(player);
                }
                rerollInternal("Scored!");
            }
            default -> {
            }
        }
    }

    private void handleLockoutCompletion(Player player, Advancement advancement) {
        TargetAdvancement matched = null;
        for (TargetAdvancement goal : lockoutGoals) {
            if (goal.key().equals(advancement.getKey())) {
                matched = goal;
                break;
            }
        }
        if (matched == null || lockoutClaims.containsKey(matched.key())) {
            return;
        }

        lockoutClaims.put(matched.key(), player.getUniqueId());
        int newScore = scores.getOrDefault(player.getUniqueId(), 0) + 1;
        scores.put(player.getUniqueId(), newScore);
        stats.recordAdvancementCompletion(player.getUniqueId(), player.getName(), matched.key(), elapsedSeconds);

        broadcast(Component.text(player.getName(), NamedTextColor.GOLD, TextDecoration.BOLD)
                .append(Component.text(" LOCKED OUT ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(matched.titleComponent().color(matched.frameColor()))
                .append(Component.text(" (" + newScore + " goals)", NamedTextColor.AQUA)));

        for (Player viewer : hudViewers()) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        }
        if (config.celebrationFireworks()) {
            launchCelebrationFireworks(player);
        }

        int majority = (lockoutGoals.size() / 2) + 1;
        updateBossBar();

        if (newScore >= majority || lockoutClaims.size() >= lockoutGoals.size()) {
            endMatchVictory(player, rules.mode().displayName() + " (" + newScore + "/" + lockoutGoals.size() + " goals)");
        }
    }

    private void handleTimeout() {
        if (rules.mode() == HuntMode.POINTS || rules.mode().isLockout()) {
            UUID leader = null;
            int best = -1;
            boolean tie = false;
            for (UUID uuid : hunters) {
                int s = scores.getOrDefault(uuid, 0);
                if (s > best) {
                    best = s;
                    leader = uuid;
                    tie = false;
                } else if (s == best) {
                    tie = true;
                }
            }
            if (!tie && leader != null) {
                Player online = Bukkit.getPlayer(leader);
                String name = displayNameFor(leader);
                endMatchVictoryById(leader, name, online, rules.mode().displayName() + " (" + best + (rules.mode() == HuntMode.POINTS ? " pts)" : " goals)"));
                return;
            }
        }
        endTimeoutDraw();
    }

    private void endMatchVictory(Player winner, String targetSummary) {
        endMatchVictoryById(winner.getUniqueId(), winner.getName(), winner, targetSummary);
    }

    private void endMatchVictoryById(UUID winnerId, String winnerName, Player onlineWinner, String targetSummary) {
        HuntMode mode = rules.mode();
        long elapsed = elapsedSeconds;
        List<Map.Entry<UUID, String>> participantList = snapshotParticipants();

        stats.recordMatchWin(winnerId, winnerName, participantList, mode, targetSummary, elapsed);
        resetRuntimeState(true);

        Title winTitle = Title.title(
                Component.text(winnerName + " Wins!", NamedTextColor.GOLD, TextDecoration.BOLD),
                Component.text(targetSummary + " • " + DurationParser.formatClock(elapsed), NamedTextColor.WHITE),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(5), Duration.ofSeconds(1))
        );

        for (Player viewer : hudViewers()) {
            viewer.showTitle(winTitle);
            viewer.playSound(viewer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }

        if (config.celebrationFireworks() && onlineWinner != null && onlineWinner.isOnline()) {
            launchCelebrationFireworks(onlineWinner);
        }

        broadcast(Component.empty());
        broadcast(Component.text("🏆 ", NamedTextColor.GOLD)
                .append(Component.text(winnerName, NamedTextColor.GOLD, TextDecoration.BOLD))
                .append(Component.text(" won the " + mode.displayName() + " Hunt!", NamedTextColor.GREEN)));
        broadcast(Component.text("Result: ", NamedTextColor.GRAY)
                .append(Component.text(targetSummary, NamedTextColor.AQUA))
                .append(Component.text("  •  Time: ", NamedTextColor.DARK_GRAY))
                .append(Component.text(DurationParser.formatClock(elapsed), NamedTextColor.YELLOW)));
        broadcast(Component.text("Run ", NamedTextColor.GRAY)
                .append(Component.text("/hunt rematch", NamedTextColor.YELLOW))
                .append(Component.text(" or ", NamedTextColor.GRAY))
                .append(Component.text("/hunt setup", NamedTextColor.YELLOW))
                .append(Component.text(" to play again!", NamedTextColor.GRAY)));
        broadcast(Component.empty());

        discord.sendEmbed(
                "Victory: " + winnerName + "!",
                "**Mode:** " + mode.displayName()
                        + "\n**Result:** " + targetSummary
                        + "\n**Time:** " + DurationParser.formatClock(elapsed),
                0xF1C40F
        );
    }

    private void endTimeoutDraw() {
        HuntMode mode = rules.mode();
        long total = totalDurationSeconds;
        String summary = currentTarget != null && !mode.isLockout() ? plainTitle(currentTarget) : mode.displayName();
        stats.recordMatchDraw(snapshotParticipants(), mode, summary, total);
        resetRuntimeState(true);

        Title timeoutTitle = Title.title(
                Component.text("TIME'S UP!", NamedTextColor.RED, TextDecoration.BOLD),
                Component.text("Match ended in a draw!", NamedTextColor.GRAY),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(5), Duration.ofSeconds(1))
        );

        for (Player viewer : hudViewers()) {
            viewer.showTitle(timeoutTitle);
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.2f);
        }

        broadcast(Component.empty());
        broadcast(Component.text("Time's up! ", NamedTextColor.RED, TextDecoration.BOLD)
                .append(Component.text("It's a draw after " + DurationParser.formatShort(total) + ".", NamedTextColor.GRAY)));
        broadcast(Component.text("Run ", NamedTextColor.GRAY)
                .append(Component.text("/hunt rematch", NamedTextColor.YELLOW))
                .append(Component.text(" to play again!", NamedTextColor.GRAY)));
        broadcast(Component.empty());

        discord.sendEmbed(
                "Time's Up — Draw!",
                "**Mode:** " + mode.displayName()
                        + "\n**Target:** " + summary
                        + "\n**Duration:** " + DurationParser.formatShort(total),
                0xE74C3C
        );
    }

    public boolean stopHunt(CommandSender initiator) {
        if (state == HuntState.IDLE) {
            initiator.sendMessage(PREFIX.append(Component.text("No hunt is currently running.", NamedTextColor.YELLOW)));
            return false;
        }
        resetRuntimeState(true);
        broadcast(Component.text("The Advancement Hunt was stopped by ", NamedTextColor.RED)
                .append(Component.text(initiator.getName(), NamedTextColor.GOLD))
                .append(Component.text(".", NamedTextColor.RED)));
        return true;
    }

    public void handlePlayerJoin(Player player) {
        BukkitTask pendingCancel = disconnectTasks.remove(player.getUniqueId());
        if (pendingCancel != null) {
            pendingCancel.cancel();
        }
        if (state == HuntState.ACTIVE && shouldSeeHud(player)) {
            if (bossBar != null) {
                player.showBossBar(bossBar);
            }
            if (hunters.contains(player.getUniqueId())) {
                if (rules.trackerCompass()) {
                    trackerService.giveCompass(player);
                }
                if (currentTarget != null && !rules.mode().isLockout()) {
                    player.sendMessage(PREFIX.append(Component.text("Welcome back! Target: ", NamedTextColor.GRAY))
                            .append(currentTarget.titleComponent().color(currentTarget.frameColor()).decorate(TextDecoration.BOLD))
                            .append(Component.text(" — ", NamedTextColor.DARK_GRAY))
                            .append(currentTarget.descriptionComponent().color(NamedTextColor.WHITE)));
                }
            }
        }
    }

    public void handlePlayerQuit(Player player) {
        if (bossBar != null) {
            player.hideBossBar(bossBar);
        }
        if (state == HuntState.ACTIVE && hunters.contains(player.getUniqueId())) {
            int grace = config.disconnectGraceSeconds();
            if (grace > 0) {
                broadcast(Component.text(player.getName(), NamedTextColor.AQUA)
                        .append(Component.text(" disconnected! Hunt will stop in " + grace + "s unless they rejoin.", NamedTextColor.YELLOW)));
                BukkitTask task = Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    disconnectTasks.remove(player.getUniqueId());
                    if (state == HuntState.ACTIVE) {
                        resetRuntimeState(true);
                        broadcast(Component.text("Hunt stopped because " + player.getName() + " did not reconnect in time.", NamedTextColor.RED));
                    }
                }, grace * 20L);
                disconnectTasks.put(player.getUniqueId(), task);
            }
        }
    }

    public void cleanup() {
        resetRuntimeState(false);
        worldManager.cleanup();
        hunters.clear();
    }

    private void resetRuntimeState(boolean removeTrackerCompasses) {
        cancelActiveTask();
        for (BukkitTask task : disconnectTasks.values()) {
            task.cancel();
        }
        disconnectTasks.clear();
        hideBossBar();
        if (removeTrackerCompasses) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                trackerService.removeCompasses(player);
            }
        }
        this.state = HuntState.IDLE;
        this.currentTarget = null;
        this.skipVotes.clear();
        this.elapsedSeconds = 0L;
        this.remainingSeconds = 0L;
        this.halfwayHintSent = false;
    }

    private void cancelActiveTask() {
        if (activeTask != null) {
            activeTask.cancel();
            activeTask = null;
        }
    }

    private void hideBossBar() {
        if (bossBar == null) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.hideBossBar(bossBar);
        }
        bossBar = null;
    }

    private Collection<Player> hudViewers() {
        List<Player> viewers = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (shouldSeeHud(player)) {
                viewers.add(player);
            }
        }
        return viewers;
    }

    private boolean shouldSeeHud(Player player) {
        return config.spectatorsSeeHud() || hunters.contains(player.getUniqueId());
    }

    private List<TargetAdvancement> pickMultipleTargets(Difficulty difficulty, List<Player> activePlayers, int count) {
        List<TargetAdvancement> pool = new ArrayList<>(filterPool(difficulty, activePlayers));
        Collections.shuffle(pool, ThreadLocalRandom.current());
        return pool.subList(0, Math.min(count, pool.size()));
    }

    private Optional<TargetAdvancement> pickRandomTarget(
            Difficulty difficulty,
            List<Player> activePlayers,
            TargetAdvancement exclude
    ) {
        List<TargetAdvancement> pool = new ArrayList<>(filterPool(difficulty, activePlayers));
        if (pool.isEmpty()) {
            return Optional.empty();
        }
        if (exclude != null && pool.size() > 1) {
            pool.removeIf(t -> t.key().equals(exclude.key()));
        }
        List<TargetAdvancement> fresh = new ArrayList<>();
        for (TargetAdvancement candidate : pool) {
            if (!usedThisMatch.contains(candidate.key())) {
                fresh.add(candidate);
            }
        }
        if (!fresh.isEmpty()) {
            pool = fresh;
        }
        return Optional.of(pool.get(ThreadLocalRandom.current().nextInt(pool.size())));
    }

    private List<TargetAdvancement> filterPool(Difficulty difficulty, List<Player> activePlayers) {
        List<TargetAdvancement> pool = new ArrayList<>(config.getPool(difficulty));
        if (pool.isEmpty()) {
            return pool;
        }
        if (config.skipAlreadyCompleted()) {
            List<TargetAdvancement> uncompleted = new ArrayList<>();
            for (TargetAdvancement candidate : pool) {
                boolean anyCompleted = false;
                for (Player player : activePlayers) {
                    if (player.getAdvancementProgress(candidate.advancement()).isDone()) {
                        anyCompleted = true;
                        break;
                    }
                }
                if (!anyCompleted) {
                    uncompleted.add(candidate);
                }
            }
            if (!uncompleted.isEmpty()) {
                return uncompleted;
            }
        }
        return pool;
    }

    private void revokeAdvancement(Player player, Advancement advancement) {
        AdvancementProgress progress = player.getAdvancementProgress(advancement);
        for (String criteria : new ArrayList<>(progress.getAwardedCriteria())) {
            progress.revokeCriteria(criteria);
        }
    }

    private void launchCelebrationFireworks(Player winner) {
        Firework firework = (Firework) winner.getWorld().spawnEntity(winner.getLocation().add(0, 1.0, 0), EntityType.FIREWORK_ROCKET);
        firework.getPersistentDataContainer().set(celebrationFireworkKey, PersistentDataType.BYTE, (byte) 1);
        FireworkMeta meta = firework.getFireworkMeta();
        meta.addEffect(FireworkEffect.builder()
                .with(FireworkEffect.Type.BALL_LARGE)
                .withColor(Color.YELLOW, Color.AQUA, Color.LIME)
                .withFade(Color.WHITE)
                .flicker(true)
                .trail(true)
                .build());
        meta.setPower(1);
        firework.setFireworkMeta(meta);
    }

    public String displayNameFor(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        String cached = hunterNames.get(uuid);
        if (cached != null) {
            return cached;
        }
        String offlineName = Bukkit.getOfflinePlayer(uuid).getName();
        return offlineName != null ? offlineName : uuid.toString().substring(0, 8);
    }

    private List<Map.Entry<UUID, String>> snapshotParticipants() {
        List<Map.Entry<UUID, String>> list = new ArrayList<>();
        for (UUID uuid : hunters) {
            list.add(Map.entry(uuid, displayNameFor(uuid)));
        }
        return list;
    }

    private String plainTitle(TargetAdvancement target) {
        return PLAIN.serialize(target.titleComponent());
    }

    private String plainHunters() {
        List<String> names = new ArrayList<>();
        for (UUID uuid : hunters) {
            names.add(displayNameFor(uuid));
        }
        return String.join(" vs ", names);
    }

    public Component formatHunterNames() {
        List<String> names = new ArrayList<>();
        for (UUID uuid : hunters) {
            names.add(displayNameFor(uuid));
        }
        if (names.isEmpty()) {
            return Component.text("None", NamedTextColor.DARK_GRAY);
        }
        if (names.size() == 1) {
            return Component.text(names.get(0), NamedTextColor.AQUA);
        }
        return Component.text(names.get(0), NamedTextColor.AQUA)
                .append(Component.text(" vs ", NamedTextColor.DARK_GRAY))
                .append(Component.text(names.get(1), NamedTextColor.LIGHT_PURPLE));
    }

    public void broadcast(Component message) {
        Component full = message.equals(Component.empty()) ? message : PREFIX.append(message);
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(full);
        }
    }
}
