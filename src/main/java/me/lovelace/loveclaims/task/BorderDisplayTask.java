package me.lovelace.loveclaims.task;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.textures.HeadTextures;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Задача для отображения границ клейма.
 * Использует ItemDisplay entities (голова зеленого стекла, точно как при создании клейма в BlockPreviewTask),
 * либо sendMultiBlockChange как запасной вариант при выключенном use-entity-blocks.
 */
public class BorderDisplayTask {
    private static final String BORDER_VISUAL_KEY = "border_visual";
    private static final String LEGACY_BORDER_HEAD_NAME = "Border";
    private static final Map<UUID, BorderSession> activeBorders = new ConcurrentHashMap<>();
    private static final Set<UUID> activeVisualIds = ConcurrentHashMap.newKeySet();

    record BorderSession(Map<Location, BlockData> originalBlocks,
                         List<ItemDisplay> entities,
                         ScheduledTask endTask,
                         ScheduledTask refreshTask) {}

    public static void hideBorder(Player player) {
        BorderSession session = activeBorders.remove(player.getUniqueId());
        if (session != null) {
            if (session.endTask() != null && !session.endTask().isCancelled()) {
                session.endTask().cancel();
            }
            if (session.refreshTask() != null && !session.refreshTask().isCancelled()) {
                session.refreshTask().cancel();
            }
            if (session.entities() != null) {
                for (ItemDisplay entity : session.entities()) {
                    untrackVisual(entity);
                    if (entity != null && entity.isValid() && !entity.isDead()) {
                        entity.remove();
                    }
                }
            }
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
            if (session.entities() != null) {
                for (ItemDisplay e : session.entities()) {
                    untrackVisual(e);
                    if (e != null && e.isValid()) e.remove();
                }
            }
        }
    }

    public static void showBorder(LoveClaims plugin, Player player, BoundingBox box, long durationTicks) {
        showBorder(plugin, player, box, durationTicks, null);
    }

    public static void showBorder(LoveClaims plugin, Player player, BoundingBox box, long durationTicks, UUID claimId) {
        hideBorder(player);

        boolean useEntity = plugin.getConfigManager().isUseEntityBlocks();
        boolean glowing = plugin.getConfigManager().isBorderGlowing();

        final boolean isClan = claimId != null && plugin.getClaimManager().getClaimById(claimId)
                .map(Claim::isClanTerritory)
                .orElse(false);

        int minX = (int) Math.floor(box.getMinX());
        int minY = (int) Math.floor(box.getMinY());
        int minZ = (int) Math.floor(box.getMinZ());
        int maxX = (int) Math.floor(box.getMaxX()) - 1;
        int maxY = (int) Math.floor(box.getMaxY()) - 1;
        int maxZ = (int) Math.floor(box.getMaxZ()) - 1;

        Map<Location, BlockData> originalBlocks = new HashMap<>();
        Map<Location, BlockData> fakeBlocks = new HashMap<>();
        List<ItemDisplay> entities = new ArrayList<>();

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

            if (!useEntity) {
                Location blockLoc = loc.clone().subtract(0.5, 0, 0.5);
                if (!originalBlocks.containsKey(blockLoc)) {
                    originalBlocks.put(blockLoc, blockLoc.getBlock().getBlockData());
                    fakeBlocks.put(blockLoc, fakeBorderData);
                }
            } else {
                ItemDisplay display = player.getWorld().spawn(loc, ItemDisplay.class, entity -> {
                    // Never persist border entities: a crash/restart would leave them in the chunk forever.
                    entity.setPersistent(false);
                    markVisual(plugin, entity);
                    entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.HEAD);
                    if (isClan) {
                        entity.setItemStack(new ItemStack(Material.RED_STAINED_GLASS));
                    } else {
                        setHeadTexture(entity, HeadTextures.PREVIEW_GLASS_GREEN);
                    }
                    entity.setBillboard(Display.Billboard.FIXED);

                    Transformation transform = entity.getTransformation();
                    transform.getLeftRotation().set(0, 0, 0, 1);
                    transform.getRightRotation().set(0, 0, 0, 1);
                    transform.getScale().set(0.8f, 0.8f, 0.8f);
                    entity.setTransformation(transform);

                    if (glowing) {
                        entity.setGlowing(true);
                        entity.setBrightness(new Display.Brightness(15, 15));
                    }

                    entity.setInterpolationDuration(1);
                    entity.setTeleportDuration(1);

                    entity.setVisibleByDefault(false);
                    player.showEntity(plugin, entity);
                });
                entities.add(display);
            }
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

    public static NamespacedKey visualKey(LoveClaims plugin) {
        return new NamespacedKey(plugin, BORDER_VISUAL_KEY);
    }

    public static void markVisual(LoveClaims plugin, ItemDisplay entity) {
        if (entity == null) return;
        activeVisualIds.add(entity.getUniqueId());
        entity.getPersistentDataContainer().set(visualKey(plugin), PersistentDataType.BYTE, (byte) 1);
    }

    public static void untrackVisual(ItemDisplay entity) {
        if (entity != null) {
            activeVisualIds.remove(entity.getUniqueId());
        }
    }

    /** Sweeps all loaded chunks of a world on its owning region/world thread. */
    public static void sweepWorld(LoveClaims plugin, World world) {
        if (plugin == null || world == null) return;
        Bukkit.getRegionScheduler().execute(plugin, world.getSpawnLocation(), () -> {
            int removed = 0;
            for (Chunk chunk : world.getLoadedChunks()) {
                removed += sweepOrphanVisuals(plugin, chunk);
            }
            if (removed > 0) {
                plugin.getLogger().info("Cleaned up " + removed + " orphan border display(s) in world " + world.getName() + ".");
            }
        });
    }

    /**
     * Removes stray border/preview ItemDisplay entities left in a chunk after a crash, restart, or failed cleanup.
     * Caller must be on the owning thread of the chunk.
     */
    public static int sweepOrphanVisuals(LoveClaims plugin, Chunk chunk) {
        if (plugin == null || chunk == null) return 0;
        NamespacedKey key = visualKey(plugin);
        int removed = 0;
        for (Entity entity : chunk.getEntities()) {
            if (!(entity instanceof ItemDisplay display) || !display.isValid() || display.isDead()) {
                continue;
            }
            if (activeVisualIds.contains(display.getUniqueId())) {
                continue;
            }
            if (isOrphanBorderVisual(key, display)) {
                display.remove();
                removed++;
            }
        }
        return removed;
    }

    private static boolean isOrphanBorderVisual(NamespacedKey key, ItemDisplay display) {
        if (display.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
            return true;
        }
        if (display.getItemDisplayTransform() != ItemDisplay.ItemDisplayTransform.HEAD
                || display.getBillboard() != Display.Billboard.FIXED) {
            return false;
        }
        return isLegacyBorderHead(display.getItemStack());
    }

    private static boolean isLegacyBorderHead(ItemStack item) {
        if (item == null || item.getType() != Material.PLAYER_HEAD) {
            return false;
        }
        if (!(item.getItemMeta() instanceof SkullMeta skull)) {
            return false;
        }
        try {
            com.destroystokyo.paper.profile.PlayerProfile paperProfile = skull.getPlayerProfile();
            if (paperProfile != null) {
                if (LEGACY_BORDER_HEAD_NAME.equals(paperProfile.getName())) {
                    return true;
                }
                for (var prop : paperProfile.getProperties()) {
                    if ("textures".equals(prop.getName()) && HeadTextures.PREVIEW_GLASS_GREEN.equals(prop.getValue())) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            var bukkitProfile = skull.getOwnerProfile();
            return bukkitProfile != null && LEGACY_BORDER_HEAD_NAME.equals(bukkitProfile.getName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void setHeadTexture(ItemDisplay display, String textureBase64) {
        try {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                UUID uuid = UUID.randomUUID();
                com.destroystokyo.paper.profile.PlayerProfile profile = Bukkit.createProfile(uuid, "Border");
                com.destroystokyo.paper.profile.ProfileProperty textureProperty =
                        new com.destroystokyo.paper.profile.ProfileProperty("textures", textureBase64);
                profile.setProperty(textureProperty);
                meta.setOwnerProfile(profile);
                head.setItemMeta(meta);
                display.setItemStack(head);
            }
        } catch (NoClassDefFoundError | Exception e) {
            display.setItemStack(new ItemStack(Material.LIME_STAINED_GLASS));
        }
    }
}