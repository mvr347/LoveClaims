package me.lovelace.loveclaims.task;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.ClaimTier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Задача для предпросмотра зоны клейма перед созданием.
 * Использует Paper API sendMultiBlockChange для максимальной производительности.
 * Или 12 лучей BlockDisplay если use-glass-blocks: false.
 */
public class BlockPreviewTask {
    private final LoveClaims plugin;
    private final Player player;
    private final BoundingBox box;
    private final ClaimTier tier;
    private final Runnable onCancel;

    private final Map<Location, BlockData> originalBlocks = new HashMap<>();
    private final Map<Location, BlockData> fakeBlocks = new HashMap<>();
    private final List<BlockDisplay> displayedEntities = new ArrayList<>();
    private ScheduledTask task;

    public BlockPreviewTask(LoveClaims plugin, Player player, BoundingBox box, ClaimTier tier, Runnable onCancel) {
        this.plugin = plugin;
        this.player = player;
        this.box = box;
        this.tier = tier;
        this.onCancel = onCancel;

        prepareBlocks();
        showPreview();
        startChecking();
    }

    private void prepareBlocks() {
        int minX = (int) box.getMinX();
        int minY = (int) box.getMinY();
        int minZ = (int) box.getMinZ();
        int maxX = (int) box.getMaxX() - 1;
        int maxY = (int) box.getMaxY() - 1;
        int maxZ = (int) box.getMaxZ() - 1;

        boolean useGlassBlocks = plugin.getConfigManager().getConfig()
                .getBoolean("border.use-glass-blocks", false);

        if (useGlassBlocks) {
            // Используем обычные блоки стекла
            BlockData glassData = Material.GREEN_STAINED_GLASS.createBlockData();
            BlockData glowData = Material.VERDANT_FROGLIGHT.createBlockData();

            // 8 вершин параллелепипеда (светящиеся блоки)
            addBlock(minX, minY, minZ, glowData);
            addBlock(maxX, minY, minZ, glowData);
            addBlock(minX, maxY, minZ, glowData);
            addBlock(maxX, maxY, minZ, glowData);
            addBlock(minX, minY, maxZ, glowData);
            addBlock(maxX, minY, maxZ, glowData);
            addBlock(minX, maxY, maxZ, glowData);
            addBlock(maxX, maxY, maxZ, glowData);

            // 4 горизонтальных ребра по Y (нижние и верхние)
            for (int x = minX; x <= maxX; x++) {
                addBlock(x, minY, minZ, glassData);
                addBlock(x, minY, maxZ, glassData);
                addBlock(x, maxY, minZ, glassData);
                addBlock(x, maxY, maxZ, glassData);
            }
            // 4 вертикальных ребра по углам
            for (int y = minY; y <= maxY; y++) {
                addBlock(minX, y, minZ, glassData);
                addBlock(maxX, y, minZ, glassData);
                addBlock(minX, y, maxZ, glassData);
                addBlock(maxX, y, maxZ, glassData);
            }
            // 4 горизонтальных ребра по Z (передние и задние)
            for (int z = minZ; z <= maxZ; z++) {
                addBlock(minX, minY, z, glassData);
                addBlock(maxX, minY, z, glassData);
                addBlock(minX, maxY, z, glassData);
                addBlock(maxX, maxY, z, glassData);
            }
        } else {
            // 12 лучей-рёбер (BlockDisplay), видимых только игроку: цена не зависит от размера клейма.
            displayedEntities.addAll(BorderBeams.spawn(plugin, player, box, false));
        }
    }

    private void addBlock(int x, int y, int z, BlockData fakeData) {
        Location loc = new Location(player.getWorld(), x, y, z);
        if (!originalBlocks.containsKey(loc)) {
            originalBlocks.put(loc, loc.getBlock().getBlockData());
            fakeBlocks.put(loc, fakeData);
        }
    }

    private void showPreview() {
        boolean useGlassBlocks = plugin.getConfigManager().getConfig()
                .getBoolean("border.use-glass-blocks", false);

        if (useGlassBlocks) {
            // Отправляем фейковые блоки одним пакетом (самый быстрый способ в Paper)
            player.sendMultiBlockChange(fakeBlocks);
        }
        // Лучи BlockDisplay уже созданы в prepareBlocks()
    }

    public void revert() {
        boolean useGlassBlocks = plugin.getConfigManager().getConfig()
                .getBoolean("border.use-glass-blocks", false);

        if (useGlassBlocks) {
            if (player.isOnline()) {
                // Восстанавливаем оригинальные блоки
                player.sendMultiBlockChange(originalBlocks);
            }
        } else {
            // Удаляем лучи
            BorderBeams.remove(displayedEntities);
        }

        if (task != null) task.cancel();
        if (onCancel != null) onCancel.run();
    }

    private void startChecking() {
        // Regionized Scheduler: проверяем руку каждые 10 тиков (0.5 сек)
        task = player.getScheduler().runAtFixedRate(plugin, scheduledTask -> {
            if (!player.isOnline()) {
                revert();
                return;
            }

            ItemStack inHand = player.getInventory().getItemInMainHand();
            Optional<ClaimTier> tierOpt = plugin.getAnchorManager().getTierFromItem(inHand);

            if (tierOpt.isEmpty() || !tierOpt.get().id().equals(tier.id())) {
                revert();
                player.sendMessage(plugin.getConfigManager().getComponent("msg-anchor-cancel"));
            }
        }, null, 1L, 10L);
    }

    public BoundingBox getBox() {
        return this.box;
    }
}
