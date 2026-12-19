package me.lovelace.loveclaims.task;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.Claim;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Задача для отображения границ клейма.
 * По умолчанию рисует каркас из 12 лучей ({@link BorderBeams}) — цена не зависит от размера клейма.
 * Запасной вариант при {@code border.use-entity-blocks: false} — sendMultiBlockChange (поддельные блоки).
 */
public class BorderDisplayTask {
    private static final Map<UUID, BorderSession> activeBorders = new ConcurrentHashMap<>();

    record BorderSession(Map<Location, BlockData> originalBlocks,
                         List<? extends Entity> entities,
                         ScheduledTask endTask,
                         ScheduledTask refreshTask) {}

    /** Показаны ли сейчас границы этому игроку. */
    public static boolean isShown(Player player) {
        return activeBorders.containsKey(player.getUniqueId());
    }

    /** Длительность показа из config.yml (border.show-duration-seconds, по умолчанию 10 с), в тиках. */
    public static long defaultDurationTicks(LoveClaims plugin) {
        int seconds = plugin.getConfigManager().getConfig().getInt("border.show-duration-seconds", 10);
        return Math.max(1, Math.min(300, seconds)) * 20L;
    }

    public static void hideBorder(Player player) {
        BorderSession session = activeBorders.remove(player.getUniqueId());
        if (session != null) {
            if (session.endTask() != null && !session.endTask().isCancelled()) {
                session.endTask().cancel();
            }
            if (session.refreshTask() != null && !session.refreshTask().isCancelled()) {
                session.refreshTask().cancel();
            }
            BorderBeams.remove(session.entities());
            if (session.originalBlocks() != null && !session.originalBlocks().isEmpty() && player.isOnline()) {
                player.sendMultiBlockChange(session.originalBlocks());
            }
        }
    }

    /** Removes every active border (entities and fake blocks); used on plugin disable. */
    public static void hideAll() {
        for (UUID id : new java.util.ArrayList<>(activeBorders.keySet())) {
            Player p = org.bukkit.Bukkit.getPlayer(id);
            if (p != null) {
                hideBorder(p);
                continue;
            }
            BorderSession session = activeBorders.remove(id);
            if (session == null) continue;
            if (session.endTask() != null) session.endTask().cancel();
            if (session.refreshTask() != null) session.refreshTask().cancel();
            BorderBeams.remove(session.entities());
        }
    }

    public static void showBorder(LoveClaims plugin, Player player, BoundingBox box, long durationTicks) {
        showBorder(plugin, player, box, durationTicks, null);
    }

    public static void showBorder(LoveClaims plugin, Player player, BoundingBox box, long durationTicks, UUID claimId) {
        hideBorder(player);

        boolean useEntity = plugin.getConfigManager().isUseEntityBlocks();

        final boolean isClan = claimId != null && plugin.getClaimManager().getClaimById(claimId)
                .map(Claim::isClanTerritory)
                .orElse(false);

        Map<Location, BlockData> originalBlocks = new HashMap<>();
        Map<Location, BlockData> fakeBlocks = new HashMap<>();
        List<Entity> entities = new ArrayList<>();

        if (useEntity) {
            entities.addAll(BorderBeams.spawn(plugin, player, box, isClan));
        } else {
            collectFakeBlocks(plugin, player, box, isClan, originalBlocks, fakeBlocks);
        }

        ScheduledTask refreshTask = null;
        if (!useEntity) {
            player.sendMultiBlockChange(fakeBlocks);
            refreshTask = player.getScheduler().runAtFixedRate(plugin, task -> {
                if (player.isOnline() && activeBorders.containsKey(player.getUniqueId())) {
                    player.sendMultiBlockChange(fakeBlocks);
                } else {
                    task.cancel();
                }
            }, null, 20L, 20L);
        }

        ScheduledTask endTask = player.getScheduler().runDelayed(plugin, task -> {
            hideBorder(player);
        }, null, durationTicks);

        activeBorders.put(player.getUniqueId(), new BorderSession(originalBlocks, entities, endTask, refreshTask));
    }

    /** Запасной вариант: рёбра из поддельных блоков (ограничено border.max-blocks). */
    private static void collectFakeBlocks(LoveClaims plugin, Player player, BoundingBox box, boolean isClan,
                                          Map<Location, BlockData> originalBlocks, Map<Location, BlockData> fakeBlocks) {
        int minX = (int) Math.floor(box.getMinX());
        int minY = (int) Math.floor(box.getMinY());
        int minZ = (int) Math.floor(box.getMinZ());
        int maxX = (int) Math.floor(box.getMaxX()) - 1;
        int maxY = (int) Math.floor(box.getMaxY()) - 1;
        int maxZ = (int) Math.floor(box.getMaxZ()) - 1;

        int maxBlocks = plugin.getConfigManager().getConfig().getInt("border.max-blocks", 5000);
        Set<Location> borderLocations = new LinkedHashSet<>();

        // Нижняя и верхняя грань (по оси X)
        for (int x = minX; x <= maxX; x++) {
            borderLocations.add(new Location(player.getWorld(), x + 0.5, minY, minZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), x + 0.5, minY, maxZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), x + 0.5, maxY, minZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), x + 0.5, maxY, maxZ + 0.5));
        }
        // Нижняя и верхняя грань (по оси Z)
        for (int z = minZ + 1; z < maxZ; z++) {
            borderLocations.add(new Location(player.getWorld(), minX + 0.5, minY, z + 0.5));
            borderLocations.add(new Location(player.getWorld(), maxX + 0.5, minY, z + 0.5));
            borderLocations.add(new Location(player.getWorld(), minX + 0.5, maxY, z + 0.5));
            borderLocations.add(new Location(player.getWorld(), maxX + 0.5, maxY, z + 0.5));
        }
        // Вертикальные углы (по оси Y)
        for (int y = minY + 1; y < maxY; y++) {
            borderLocations.add(new Location(player.getWorld(), minX + 0.5, y, minZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), maxX + 0.5, y, minZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), minX + 0.5, y, maxZ + 0.5));
            borderLocations.add(new Location(player.getWorld(), maxX + 0.5, y, maxZ + 0.5));
        }

        int count = 0;
        BlockData fakeBorderData = isClan
                ? Material.RED_STAINED_GLASS.createBlockData()
                : plugin.getConfigManager().getBorderMaterial().createBlockData();

        for (Location loc : borderLocations) {
            if (count++ >= maxBlocks) break;
            Location blockLoc = loc.clone().subtract(0.5, 0, 0.5);
            if (!originalBlocks.containsKey(blockLoc)) {
                originalBlocks.put(blockLoc, blockLoc.getBlock().getBlockData());
                fakeBlocks.put(blockLoc, fakeBorderData);
            }
        }
    }
}
