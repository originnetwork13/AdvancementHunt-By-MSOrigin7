package dev.advancementhunt;

import dev.advancementhunt.command.HuntCommand;
import dev.advancementhunt.config.HuntConfig;
import dev.advancementhunt.discord.DiscordNotifier;
import dev.advancementhunt.game.ArenaWorldManager;
import dev.advancementhunt.game.HuntManager;
import dev.advancementhunt.game.TrackerService;
import dev.advancementhunt.listener.HuntListener;
import dev.advancementhunt.stats.StatsManager;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class AdvancementHuntPlugin extends JavaPlugin {

    private HuntManager huntManager;

    @Override
    public void onEnable() {
        HuntConfig huntConfig = new HuntConfig(this);
        StatsManager statsManager = new StatsManager(this);
        DiscordNotifier discordNotifier = new DiscordNotifier(this, huntConfig);
        ArenaWorldManager worldManager = new ArenaWorldManager(this);
        TrackerService trackerService = new TrackerService(this);

        this.huntManager = new HuntManager(
                this,
                huntConfig,
                statsManager,
                discordNotifier,
                worldManager,
                trackerService
        );

        HuntCommand commandHandler = new HuntCommand(huntConfig, huntManager);
        PluginCommand huntCommand = getCommand("hunt");
        if (huntCommand != null) {
            huntCommand.setExecutor(commandHandler);
            huntCommand.setTabCompleter(commandHandler);
        } else {
            getLogger().severe("Could not register /hunt command — check plugin.yml.");
        }

        getServer().getPluginManager().registerEvents(new HuntListener(huntManager), this);
        getLogger().info("AdvancementHunt enabled for Paper 26.1.2!");
    }

    @Override
    public void onDisable() {
        if (huntManager != null) {
            huntManager.cleanup();
        }
        getLogger().info("AdvancementHunt disabled.");
    }
}
