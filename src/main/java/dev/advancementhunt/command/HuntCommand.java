package dev.advancementhunt.command;

import dev.advancementhunt.config.HuntConfig;
import dev.advancementhunt.game.HuntManager;
import dev.advancementhunt.gui.AdvancementPickerMenu;
import dev.advancementhunt.gui.SetupMenu;
import dev.advancementhunt.model.Difficulty;
import dev.advancementhunt.model.HuntMode;
import dev.advancementhunt.model.HuntState;
import dev.advancementhunt.model.TargetAdvancement;
import dev.advancementhunt.stats.StatsManager;
import dev.advancementhunt.util.DurationParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

public final class HuntCommand implements CommandExecutor, TabCompleter {

    private static final String ADMIN_PERM = "advancementhunt.admin";
    private static final List<String> PLAYER_SUBS = List.of(
            "join", "leave", "skip", "hint", "goals", "status", "list", "stats", "history"
    );
    private static final List<String> ALL_SUBS = List.of(
            "start", "rematch", "stop", "setup", "pick", "mode", "join", "leave",
            "players", "timer", "reroll", "skip", "hint", "goals", "status", "list",
            "stats", "history", "reload"
    );

    private final HuntConfig config;
    private final HuntManager manager;

    public HuntCommand(HuntConfig config, HuntManager manager) {
        this.config = config;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> handleJoin(sender);
            case "leave" -> handleLeave(sender);
            case "skip" -> handleSkip(sender);
            case "hint" -> manager.sendHint(sender);
            case "goals" -> handleGoals(sender);
            case "status" -> handleStatus(sender);
            case "list" -> handleList(sender, args);
            case "stats" -> handleStats(sender, args);
            case "history" -> handleHistory(sender);
            case "start" -> {
                if (!requireAdmin(sender)) return true;
                handleStart(sender, args);
            }
            case "rematch" -> {
                if (!requireAdmin(sender)) return true;
                boolean newWorld = args.length >= 2 && args[1].equalsIgnoreCase("newworld");
                manager.rematch(sender, newWorld);
            }
            case "stop" -> {
                if (!requireAdmin(sender)) return true;
                manager.stopHunt(sender);
            }
            case "setup" -> {
                if (!requireAdmin(sender)) return true;
                handleSetup(sender);
            }
            case "pick" -> {
                if (!requireAdmin(sender)) return true;
                handlePick(sender);
            }
            case "mode" -> {
                if (!requireAdmin(sender)) return true;
                handleMode(sender, args);
            }
            case "players" -> {
                if (!requireAdmin(sender)) return true;
                handlePlayers(sender, args);
            }
            case "timer" -> {
                if (!requireAdmin(sender)) return true;
                handleTimer(sender, args);
            }
            case "reroll" -> {
                if (!requireAdmin(sender)) return true;
                manager.rerollTarget(sender);
            }
            case "reload" -> {
                if (!requireAdmin(sender)) return true;
                config.reload();
                sender.sendMessage(HuntManager.PREFIX.append(Component.text("Configuration reloaded!", NamedTextColor.GREEN)));
            }
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleJoin(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Only players can join a hunt.", NamedTextColor.RED)));
            return;
        }
        manager.join(player);
    }

    private void handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Only players can leave a hunt.", NamedTextColor.RED)));
            return;
        }
        manager.leave(player);
    }

    private void handleSkip(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Use /hunt reroll from console.", NamedTextColor.YELLOW)));
            return;
        }
        manager.voteSkip(player);
    }

    private void handleGoals(CommandSender sender) {
        if (manager.state() != HuntState.ACTIVE) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("No active hunt right now.", NamedTextColor.YELLOW)));
            return;
        }
        if (!manager.rules().mode().isLockout()) {
            TargetAdvancement target = manager.currentTarget();
            if (target != null) {
                sender.sendMessage(HuntManager.PREFIX.append(Component.text("Current Target: ", NamedTextColor.GRAY))
                        .append(target.titleComponent().color(target.frameColor()).decorate(TextDecoration.BOLD))
                        .append(Component.text(" — ", NamedTextColor.DARK_GRAY))
                        .append(target.descriptionComponent().color(NamedTextColor.WHITE)));
            }
            return;
        }

        sender.sendMessage(HuntManager.PREFIX.append(Component.text(manager.rules().mode().displayName() + " Board:", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)));
        Map<org.bukkit.NamespacedKey, UUID> claims = manager.lockoutClaims();
        for (TargetAdvancement goal : manager.lockoutGoals()) {
            UUID owner = claims.get(goal.key());
            Component status = owner == null
                    ? Component.text("[OPEN]", NamedTextColor.GREEN)
                    : Component.text("[" + manager.displayNameFor(owner) + "]", NamedTextColor.RED);
            sender.sendMessage(Component.text(" ")
                    .append(status)
                    .append(Component.text(" "))
                    .append(goal.titleComponent().color(owner == null ? goal.frameColor() : NamedTextColor.DARK_GRAY))
                    .hoverEvent(HoverEvent.showText(goal.descriptionComponent().color(NamedTextColor.WHITE))));
        }
    }

    private void handleSetup(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("The setup GUI can only be opened in-game.", NamedTextColor.RED)));
            return;
        }
        if (manager.state() != HuntState.IDLE) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Stop the active hunt before opening setup.", NamedTextColor.RED)));
            return;
        }
        new SetupMenu(config, manager).open(player);
    }

    private void handlePick(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("The advancement picker can only be opened in-game.", NamedTextColor.RED)));
            return;
        }
        if (manager.state() != HuntState.IDLE) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Stop the active hunt before picking a target.", NamedTextColor.RED)));
            return;
        }
        new AdvancementPickerMenu(config, manager, manager.stats(), manager.selectedDifficulty()).open(player);
    }

    private void handleMode(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                    "Current mode: " + manager.rules().mode().displayName()
                            + ". Options: single, bo3, bo5, points, lockout5, lockout9.",
                    NamedTextColor.GRAY)));
            return;
        }
        Optional<HuntMode> parsed = HuntMode.fromString(args[1]);
        if (parsed.isEmpty()) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                    "Unknown mode '" + args[1] + "'. Options: single, bo3, bo5, points, lockout5, lockout9.",
                    NamedTextColor.RED)));
            return;
        }
        manager.rules().setMode(parsed.get());
        manager.broadcast(Component.text("Game mode set to ", NamedTextColor.GRAY)
                .append(Component.text(parsed.get().displayName(), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text(" — " + parsed.get().description(), NamedTextColor.GRAY)));
    }

    private void handlePlayers(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Usage: /hunt players <player1> <player2>", NamedTextColor.RED)));
            return;
        }
        if (manager.state() != HuntState.IDLE) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Cannot change hunters during an active hunt.", NamedTextColor.RED)));
            return;
        }
        Player first = Bukkit.getPlayerExact(args[1]);
        Player second = Bukkit.getPlayerExact(args[2]);
        if (first == null || second == null) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Both players must be online.", NamedTextColor.RED)));
            return;
        }
        if (first.getUniqueId().equals(second.getUniqueId())) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Please select two different players.", NamedTextColor.RED)));
            return;
        }
        manager.setHunters(first, second);
    }

    private void handleTimer(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                    "Current timer: " + DurationParser.formatShort(manager.selectedTimerSeconds())
                            + ". Usage: /hunt timer <10m|20m|30m|off|custom>",
                    NamedTextColor.GRAY)));
            return;
        }
        OptionalLong parsed = DurationParser.parseSeconds(args[1]);
        if (parsed.isEmpty()) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                    "Invalid duration '" + args[1] + "'. Try 10m, 20m, 30m, 15m30s, 1h, 90s, or off.",
                    NamedTextColor.RED)));
            return;
        }
        long seconds = parsed.getAsLong();
        manager.setSelectedTimerSeconds(seconds);
        manager.broadcast(Component.text("Hunt timer updated to ", NamedTextColor.GRAY)
                .append(Component.text(DurationParser.formatShort(seconds), seconds > 0 ? NamedTextColor.YELLOW : NamedTextColor.AQUA))
                .append(Component.text(".", NamedTextColor.GRAY)));
    }

    private void handleStart(CommandSender sender, String[] args) {
        Long timerOverride = null;
        Difficulty difficultyOverride = null;
        TargetAdvancement targetOverride = null;

        for (int i = 1; i < args.length; i++) {
            String token = args[i];

            OptionalLong maybeTimer = DurationParser.parseSeconds(token);
            if (maybeTimer.isPresent()) {
                timerOverride = maybeTimer.getAsLong();
                continue;
            }

            Optional<HuntMode> maybeMode = HuntMode.fromString(token);
            if (maybeMode.isPresent()) {
                manager.rules().setMode(maybeMode.get());
                continue;
            }

            Optional<Difficulty> maybeDiff = Difficulty.fromString(token);
            if (maybeDiff.isPresent()) {
                difficultyOverride = maybeDiff.get();
                continue;
            }

            Optional<TargetAdvancement> maybeAdv = config.resolveAdvancement(token);
            if (maybeAdv.isPresent()) {
                targetOverride = maybeAdv.get();
                continue;
            }

            sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                    "Unrecognized argument '" + token + "'. Expected a timer, mode, difficulty, or advancement key.",
                    NamedTextColor.RED)));
            return;
        }

        manager.startHunt(sender, timerOverride, difficultyOverride, targetOverride);
    }

    private void handleStatus(CommandSender sender) {
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Status: ", NamedTextColor.GRAY))
                .append(Component.text(manager.state().name(), switch (manager.state()) {
                    case IDLE -> NamedTextColor.YELLOW;
                    case COUNTDOWN -> NamedTextColor.GOLD;
                    case ACTIVE -> NamedTextColor.GREEN;
                }))
                .append(Component.text("  |  Mode: ", NamedTextColor.DARK_GRAY))
                .append(Component.text(manager.rules().mode().displayName(), NamedTextColor.LIGHT_PURPLE)));
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Hunters: ", NamedTextColor.GRAY))
                .append(manager.formatHunterNames()));
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Difficulty: ", NamedTextColor.GRAY))
                .append(Component.text(manager.selectedDifficulty().displayName(), manager.selectedDifficulty().color())));

        if (manager.state() == HuntState.ACTIVE) {
            if (manager.rules().mode().isLockout()) {
                sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                        "Goals claimed: " + manager.lockoutClaims().size() + "/" + manager.lockoutGoals().size()
                                + " (run /hunt goals)",
                        NamedTextColor.AQUA)));
            } else if (manager.currentTarget() != null) {
                TargetAdvancement target = manager.currentTarget();
                sender.sendMessage(HuntManager.PREFIX.append(Component.text("Target: ", NamedTextColor.GRAY))
                        .append(target.titleComponent().color(target.frameColor()).decorate(TextDecoration.BOLD)));
            }
            String timeText = manager.selectedTimerSeconds() > 0
                    ? DurationParser.formatClock(manager.remainingSeconds()) + " left"
                    : "No Timer (" + DurationParser.formatClock(manager.elapsedSeconds()) + " elapsed)";
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Timer: ", NamedTextColor.GRAY))
                    .append(Component.text(timeText, NamedTextColor.AQUA)));
        } else {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Timer: ", NamedTextColor.GRAY))
                    .append(Component.text(DurationParser.formatShort(manager.selectedTimerSeconds()), NamedTextColor.YELLOW)));
        }
    }

    private void handleStats(CommandSender sender, String[] args) {
        UUID targetId;
        String targetName;
        if (args.length >= 2) {
            Player online = Bukkit.getPlayerExact(args[1]);
            if (online != null) {
                targetId = online.getUniqueId();
                targetName = online.getName();
            } else {
                OfflinePlayer offline = Bukkit.getOfflinePlayer(args[1]);
                targetId = offline.getUniqueId();
                targetName = offline.getName() != null ? offline.getName() : args[1];
            }
        } else if (sender instanceof Player player) {
            targetId = player.getUniqueId();
            targetName = player.getName();
        } else {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("Usage: /hunt stats <player>", NamedTextColor.RED)));
            return;
        }

        StatsManager.PlayerStats s = manager.stats().getStats(targetId, targetName);
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Stats for ", NamedTextColor.GOLD))
                .append(Component.text(s.name(), NamedTextColor.AQUA, TextDecoration.BOLD)));
        sender.sendMessage(Component.text(" W/L/D: ", NamedTextColor.GRAY)
                .append(Component.text(s.wins(), NamedTextColor.GREEN))
                .append(Component.text("/", NamedTextColor.DARK_GRAY))
                .append(Component.text(s.losses(), NamedTextColor.RED))
                .append(Component.text("/", NamedTextColor.DARK_GRAY))
                .append(Component.text(s.draws(), NamedTextColor.YELLOW)));
        sender.sendMessage(Component.text(" Streak: ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(s.currentStreak()), NamedTextColor.GOLD))
                .append(Component.text(" (Best: " + s.bestStreak() + ")", NamedTextColor.DARK_GRAY)));
        sender.sendMessage(Component.text(" Advancements Completed: ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(s.advancementsCompleted()), NamedTextColor.AQUA)));
    }

    private void handleHistory(CommandSender sender) {
        List<StatsManager.MatchRecord> history = manager.stats().getHistory();
        if (history.isEmpty()) {
            sender.sendMessage(HuntManager.PREFIX.append(Component.text("No matches recorded yet.", NamedTextColor.GRAY)));
            return;
        }
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Recent Matches:", NamedTextColor.GOLD, TextDecoration.BOLD)));
        int limit = Math.min(8, history.size());
        for (int i = 0; i < limit; i++) {
            StatsManager.MatchRecord rec = history.get(i);
            sender.sendMessage(Component.text(" • ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(rec.winner(), rec.winner().equals("Draw") ? NamedTextColor.YELLOW : NamedTextColor.GREEN))
                    .append(Component.text(" [" + rec.mode() + "] ", NamedTextColor.LIGHT_PURPLE))
                    .append(Component.text(rec.players() + " — " + rec.targetSummary()
                            + " (" + DurationParser.formatClock(rec.durationSeconds()) + ")", NamedTextColor.GRAY)));
        }
    }

    private void handleList(CommandSender sender, String[] args) {
        Difficulty filter = args.length >= 2
                ? Difficulty.fromString(args[1]).orElse(Difficulty.ALL)
                : Difficulty.ALL;
        List<TargetAdvancement> pool = config.getPool(filter);
        sender.sendMessage(HuntManager.PREFIX.append(Component.text(
                "Advancements [" + filter.displayName() + "] (" + pool.size() + "):",
                filter.color()
        )));
        for (TargetAdvancement target : pool) {
            Component hover = Component.text()
                    .append(target.descriptionComponent().color(NamedTextColor.WHITE))
                    .append(target.hasHint() ? Component.newline().append(Component.text("Hint: " + target.hint(), NamedTextColor.GRAY)) : Component.empty())
                    .append(Component.newline())
                    .append(Component.text(target.key().asString(), NamedTextColor.DARK_GRAY))
                    .append(Component.newline())
                    .append(Component.text("Click to fill start command", NamedTextColor.YELLOW))
                    .build();
            Component entry = Component.text()
                    .append(Component.text(" • ", NamedTextColor.DARK_GRAY))
                    .append(target.titleComponent().color(target.frameColor()))
                    .append(Component.text(" [" + target.difficulty().displayName() + "] ", NamedTextColor.DARK_GRAY))
                    .hoverEvent(HoverEvent.showText(hover))
                    .clickEvent(ClickEvent.suggestCommand("/hunt start "
                            + (manager.selectedTimerSeconds() > 0 ? DurationParser.formatShort(manager.selectedTimerSeconds()).replace(" ", "") : "off")
                            + " " + target.key().asString()))
                    .build();
            sender.sendMessage(entry);
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("Commands:", NamedTextColor.GOLD)));
        sender.sendMessage(Component.text(" /hunt join | leave", NamedTextColor.YELLOW)
                .append(Component.text(" — Queue as one of the 2 hunters", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text(" /hunt skip", NamedTextColor.YELLOW)
                .append(Component.text(" — Vote to reroll target (2/2 required)", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text(" /hunt hint | goals | status", NamedTextColor.YELLOW)
                .append(Component.text(" — View hints, lockout board, or match info", NamedTextColor.GRAY)));
        sender.sendMessage(Component.text(" /hunt list | stats | history", NamedTextColor.YELLOW)
                .append(Component.text(" — Browse advancements and match stats", NamedTextColor.GRAY)));
        if (sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(Component.text(" /hunt setup | pick", NamedTextColor.GOLD)
                    .append(Component.text(" — Visual setup dashboard & advancement picker", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt mode <single|bo3|bo5|points|lockout5|lockout9>", NamedTextColor.GOLD)
                    .append(Component.text(" — Set match mode", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt players <p1> <p2>", NamedTextColor.GOLD)
                    .append(Component.text(" — Set the two hunters", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt start [timer] [mode] [diff|adv]", NamedTextColor.GOLD)
                    .append(Component.text(" — Start hunt", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt rematch [newworld]", NamedTextColor.GOLD)
                    .append(Component.text(" — Replay previous setup (optional fresh seed)", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt timer <10m|20m|30m|off|custom>", NamedTextColor.GOLD)
                    .append(Component.text(" — Customize or disable boss bar timer", NamedTextColor.GRAY)));
            sender.sendMessage(Component.text(" /hunt reroll | stop | reload", NamedTextColor.GOLD)
                    .append(Component.text(" — Admin controls", NamedTextColor.GRAY)));
        }
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(ADMIN_PERM)) {
            return true;
        }
        sender.sendMessage(HuntManager.PREFIX.append(Component.text("You don't have permission for that command.", NamedTextColor.RED)));
        return false;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> suggestions = new ArrayList<>();
        if (args.length == 1) {
            suggestions.addAll(sender.hasPermission(ADMIN_PERM) ? ALL_SUBS : PLAYER_SUBS);
            return filterPrefix(suggestions, args[0]);
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "timer" -> args.length == 2 ? filterPrefix(timerSuggestions(), args[1]) : List.of();
            case "mode" -> args.length == 2 ? filterPrefix(modeSuggestions(), args[1]) : List.of();
            case "rematch" -> args.length == 2 ? filterPrefix(List.of("newworld"), args[1]) : List.of();
            case "list" -> args.length == 2 ? filterPrefix(List.of("easy", "medium", "hard", "all"), args[1]) : List.of();
            case "stats" -> args.length == 2 ? filterPrefix(onlinePlayerNames(), args[1]) : List.of();
            case "players" -> (args.length == 2 || args.length == 3)
                    ? filterPrefix(onlinePlayerNames(), args[args.length - 1])
                    : List.of();
            case "start" -> {
                if (args.length >= 2 && args.length <= 4) {
                    suggestions.addAll(timerSuggestions());
                    suggestions.addAll(modeSuggestions());
                    suggestions.addAll(List.of("easy", "medium", "hard", "all"));
                    for (TargetAdvancement adv : config.getPool(Difficulty.ALL)) {
                        suggestions.add(adv.key().getKey());
                    }
                    yield filterPrefix(suggestions, args[args.length - 1]);
                }
                yield List.of();
            }
            default -> List.of();
        };
    }

    private List<String> timerSuggestions() {
        List<String> list = new ArrayList<>(config.timerPresets());
        list.addAll(List.of("off", "15m", "45m", "1h"));
        return list;
    }

    private List<String> modeSuggestions() {
        return List.of("single", "bo3", "bo5", "points", "lockout5", "lockout9");
    }

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            names.add(p.getName());
        }
        return names;
    }

    private List<String> filterPrefix(List<String> candidates, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String c : candidates) {
            if (c.toLowerCase(Locale.ROOT).startsWith(lower)) {
                out.add(c);
            }
        }
        return out;
    }
}
