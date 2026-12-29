package dev.advancementhunt.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Handles fair spawn synchronization and optional fresh random-seed arena worlds
 * for /hunt rematch.
 */
public final class ArenaWorldManager {

    private final JavaPlugin plugin;
    private World activeArenaWorld;
    private Location fallbackSpawn;

    public ArenaWorldManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public World createFreshArenaWorld() {
        String name = "advancementhunt_" + System.currentTimeMillis();
        long seed = ThreadLocalRandom.current().nextLong();
        WorldCreator creator = new WorldCreator(name)
                .environment(World.Environment.NORMAL)
                .seed(seed);

        World world = creator.createWorld();
        if (world != null) {
            if (fallbackSpawn == null && !Bukkit.getWorlds().isEmpty()) {
                fallbackSpawn = Bukkit.getWorlds().get(0).getSpawnLocation();
            }
            unloadPreviousIfEmpty(world);
            this.activeArenaWorld = world;
            plugin.getLogger().info("Created fresh arena world '" + name + "' with seed " + seed + ".");
        }
        return world;
    }

    public void syncHuntersSpawn(List<Player> players, World preferredWorld, int spreadRadius) {
        if (players.isEmpty()) {
            return;
        }
        World targetWorld = preferredWorld != null ? preferredWorld : players.get(0).getWorld();
        Location base = targetWorld.getSpawnLocation();

        for (int i = 0; i < players.size(); i++) {
            Player player = players.get(i);
            Location dest;
            if (spreadRadius > 0 && players.size() > 1) {
                double angle = (2.0 * Math.PI * i) / players.size();
                int dx = (int) Math.round(Math.cos(angle) * spreadRadius);
                int dz = (int) Math.round(Math.sin(angle) * spreadRadius);
                int x = base.getBlockX() + dx;
                int z = base.getBlockZ() + dz;
                int y = targetWorld.getHighestBlockYAt(x, z) + 1;
                dest = new Location(targetWorld, x + 0.5, y, z + 0.5, base.getYaw(), base.getPitch());
            } else {
                dest = base.clone().add(0.5, 0.5, 0.5);
            }
            player.teleport(dest);
            player.setRespawnLocation(dest, true);
        }
    }

    public World activeArenaWorld() {
        return activeArenaWorld;
    }

    public void returnPlayersFromArena(List<Player> players) {
        if (activeArenaWorld == null) {
            return;
        }
        Location returnLoc = fallbackSpawn != null
                ? fallbackSpawn
                : (!Bukkit.getWorlds().isEmpty() ? Bukkit.getWorlds().get(0).getSpawnLocation() : null);
        if (returnLoc != null) {
            for (Player player : players) {
                if (player.getWorld().equals(activeArenaWorld)) {
                    player.teleport(returnLoc);
                }
            }
        }
    }

    public void cleanup() {
        if (activeArenaWorld != null && activeArenaWorld.getPlayers().isEmpty()) {
            Bukkit.unloadWorld(activeArenaWorld, false);
            activeArenaWorld = null;
        }
    }

    private void unloadPreviousIfEmpty(World keepWorld) {
        if (activeArenaWorld != null && !activeArenaWorld.equals(keepWorld) && activeArenaWorld.getPlayers().isEmpty()) {
            Bukkit.unloadWorld(activeArenaWorld, false);
        }
    }
}
