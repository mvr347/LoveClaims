package me.lovelace.loveclaims.task;

import me.lovelace.loveclaims.LoveClaims;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Каркас границы клейма из 12 тонких лучей (BlockDisplay), по одному на ребро параллелепипеда.
 * <p>
 * Раньше на каждый блок ребра создавался отдельный ItemDisplay с новым профилем головы: для клейма 100x100x100
 * это больше тысячи сущностей за один тик и «остановка всех миров» на десятки миллисекунд. Луч растягивается
 * трансформацией, поэтому цена не зависит от размера клейма. Сущности видит только владелец показа
 * (visibleByDefault = false), остальным игрокам пакеты не отправляются.
 */
final class BorderBeams {
    private static final Color GLOW_GREEN = Color.fromRGB(85, 255, 85);
    private static final Color GLOW_RED = Color.fromRGB(255, 60, 60);

    private BorderBeams() {
    }

    /** Материал луча: клановый — красное стекло, остальные — материал из config.yml (барьер не рисуется, нужен блок). */
    static BlockData blockData(LoveClaims plugin, boolean clan) {
        if (clan) return Material.RED_STAINED_GLASS.createBlockData();
        Material material = plugin.getConfigManager().getBorderMaterial();
        if (!material.isBlock() || material == Material.BARRIER || material == Material.AIR) {
            material = Material.GREEN_STAINED_GLASS;
        }
        return material.createBlockData();
    }

    /** Создаёт 12 лучей и показывает их только {@code viewer}. Вызывать в потоке игрока. */
    static List<BlockDisplay> spawn(LoveClaims plugin, Player viewer, BoundingBox box, boolean clan) {
        World world = viewer.getWorld();
        var cfg = plugin.getConfigManager().getConfig();
        float t = (float) Math.max(0.03, Math.min(0.5, cfg.getDouble("border.beam-thickness", 0.12)));
        float viewRange = (float) Math.max(1.0, Math.min(8.0, cfg.getDouble("border.view-range", 3.0)));
        boolean glowing = plugin.getConfigManager().isBorderGlowing();
        BlockData data = blockData(plugin, clan);
        Color glow = clan ? GLOW_RED : GLOW_GREEN;

        double x0 = box.getMinX(), x1 = box.getMaxX();
        double y0 = box.getMinY(), y1 = box.getMaxY();
        double z0 = box.getMinZ(), z1 = box.getMaxZ();
        double cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, cz = (z0 + z1) / 2;
        float lx = (float) (x1 - x0) + t, ly = (float) (y1 - y0) + t, lz = (float) (z1 - z0) + t;

        List<BlockDisplay> beams = new ArrayList<>(12);
        // 4 ребра вдоль X
        for (double y : new double[]{y0, y1})
            for (double z : new double[]{z0, z1})
                beams.add(beam(plugin, viewer, world, cx, y, z, lx, t, t, data, glowing, glow, viewRange));
        // 4 ребра вдоль Y
        for (double x : new double[]{x0, x1})
            for (double z : new double[]{z0, z1})
                beams.add(beam(plugin, viewer, world, x, cy, z, t, ly, t, data, glowing, glow, viewRange));
        // 4 ребра вдоль Z
        for (double x : new double[]{x0, x1})
            for (double y : new double[]{y0, y1})
                beams.add(beam(plugin, viewer, world, x, y, cz, t, t, lz, data, glowing, glow, viewRange));
        return beams;
    }

    /** Луч с центром в (cx, cy, cz) и размерами (sx, sy, sz). Позиция сущности — центр ребра, чтобы её видно издалека. */
    private static BlockDisplay beam(LoveClaims plugin, Player viewer, World world,
                                     double cx, double cy, double cz, float sx, float sy, float sz,
                                     BlockData data, boolean glowing, Color glow, float viewRange) {
        BlockDisplay display = world.spawn(new Location(world, cx, cy, cz), BlockDisplay.class, entity -> {
            // Не сохранять в чанке: после падения сервера луч остался бы в мире навсегда.
            entity.setPersistent(false);
            BorderDisplayTask.markVisual(plugin, entity);
            entity.setVisibleByDefault(false);
            entity.setBlock(data);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setTransformation(new Transformation(
                    new Vector3f(-sx / 2f, -sy / 2f, -sz / 2f), new Quaternionf(),
                    new Vector3f(sx, sy, sz), new Quaternionf()));
            entity.setViewRange(viewRange);
            entity.setShadowRadius(0f);
            entity.setBrightness(new Display.Brightness(15, 15));
            if (glowing) {
                entity.setGlowing(true);
                entity.setGlowColorOverride(glow);
            }
        });
        // showEntity — после spawn: сущность уже добавлена в мир и отслеживается.
        viewer.showEntity(plugin, display);
        return display;
    }

    static void remove(List<? extends Entity> entities) {
        if (entities == null) return;
        for (Entity entity : entities) {
            BorderDisplayTask.untrackVisual(entity);
            if (entity != null && entity.isValid() && !entity.isDead()) entity.remove();
        }
        entities.clear();
    }
}
