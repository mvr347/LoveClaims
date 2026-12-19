package me.lovelace.loveclaims.listener;

import io.papermc.paper.event.packet.PlayerChunkLoadEvent;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.task.BorderDisplayTask;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.WorldLoadEvent;

/**
 * Loads the claims of a world that came up after LoveClaims started (a world plugin that creates worlds late).
 * Their rows are skipped by the start-up load; without this the trade points, rental plots and claims of such a
 * world are missing until the next restart, and LoveShops shows its points without names and prices (2026-11-07).
 * Also sweeps orphan border/preview ItemDisplay entities when worlds or chunks load (including PlayerChunkLoadEvent
 * for cores like Soulshale/OpenBukkit that deliver chunk sends without ChunkLoadEvent).
 */
public final class WorldClaimsListener implements Listener {
    private final LoveClaims plugin;

    public WorldClaimsListener(LoveClaims plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        var world = event.getWorld();
        BorderDisplayTask.sweepWorld(plugin, world);
        plugin.getStorage().loadAllClaims().thenAccept(claims -> Bukkit.getScheduler().runTask(plugin, () -> {
            int added = 0;
            for (var claim : claims) {
                if (!world.equals(claim.getWorld()) || plugin.getClaimManager().getClaimById(claim.getId()).isPresent()) continue;
                plugin.getClaimManager().addClaimToCache(claim);
                if (claim.isRentalPlot() && claim.getName() != null) {
                    plugin.getRentalManager().registerPlotName(claim.getName(), claim.getId());
                }
                added++;
            }
            if (added > 0) plugin.getLogger().info("Loaded " + added + " claims of the world " + world.getName() + ".");
        })).exceptionally(error -> {
            plugin.getLogger().warning("Could not load the claims of " + world.getName() + ": " + error.getMessage());
            return null;
        });
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        logCleaned(event.getWorld(), event.getChunk(), BorderDisplayTask.sweepOrphanVisuals(plugin, event.getChunk()));
    }

    @EventHandler
    public void onPlayerChunkLoad(PlayerChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        World world = event.getWorld();
        Bukkit.getRegionScheduler().execute(plugin, world, chunk.getX(), chunk.getZ(),
                () -> logCleaned(world, chunk, BorderDisplayTask.sweepOrphanVisuals(plugin, chunk)));
    }

    @EventHandler
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        BorderDisplayTask.sweepWorld(plugin, event.getPlayer().getWorld());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        BorderDisplayTask.sweepWorld(plugin, event.getPlayer().getWorld());
    }

    private void logCleaned(World world, Chunk chunk, int removed) {
        if (removed > 0) {
            plugin.getLogger().info("Cleaned up " + removed + " orphan border display(s) in " + world.getName()
                    + " chunk [" + chunk.getX() + ", " + chunk.getZ() + "].");
        }
    }
}
