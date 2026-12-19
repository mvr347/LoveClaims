package me.lovelace.loveclaims.gui;

import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.util.GuiText;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static me.lovelace.loveclaims.textures.HeadTextures.*;

/**
 * Root menu of a claim (27 slots): members, core (gems), settings. Header holds the menu-control buttons (gui_gen
 * RULE 4): "show borders" (always) and merge (only for the owner of a claim that has a neighbour to merge with).
 * Root menu: no Back button.
 */
public class MainClaimGUI extends AbstractGUI {
    private static final int SLOT_MEMBERS = 11;
    private static final int SLOT_CORE = 13;
    private static final int SLOT_SETTINGS = 15;

    // Пауза между показами границ из меню (защита от спама кликами)
    private static final Map<UUID, Long> borderCooldown = new ConcurrentHashMap<>();

    private final LoveClaims plugin;
    private final Player viewer;
    private final Claim claim;
    private final boolean showMerge;

    public MainClaimGUI(LoveClaims plugin, Player viewer, Claim claim) {
        super(27, plugin.getConfigManager().getComponent("main.title"));
        this.plugin = plugin;
        this.viewer = viewer;
        this.claim = claim;
        this.showMerge = claim.isOwner(viewer.getUniqueId()) && !claim.isRentalPlot() && !claim.isClanTerritory()
                && plugin.getClaimMerger() != null && MergeGUI.hasNeighbour(plugin, claim);
        setMenuItems();
    }

    @Override
    protected void setMenuItems() {
        inventory.clear();
        int currentSize = (int) Math.round(claim.getBoundingBox().getMaxX() - claim.getBoundingBox().getMinX());
        String ownerName = Bukkit.getOfflinePlayer(claim.getOwnerUuid()).getName();
        if (ownerName == null) ownerName = "???";

        // gui_gen RULE 3: slot 0 is the menu's own icon (claim info). It carries no action.
        inventory.setItem(0, createHead(HEAD_INFO, GuiText.name(plugin, "main.info-name"),
                GuiText.lore(plugin, "main.info-lore", "owner", GuiText.esc(ownerName), "size", String.valueOf(currentSize))));

        var tier = plugin.getAnchorManager().resolveClaimTier(claim);
        int maxSlots = tier != null ? tier.gemSlots() : 3;
        int usedSlots = claim.getModifiers().usedSlots();
        int maxMembers = plugin.getClaimManager().getMemberLimit(claim);

        // Work zone: members, core, settings (centred 11, 13, 15)
        inventory.setItem(SLOT_MEMBERS, createHead(HEAD_MEMBERS, GuiText.name(plugin, "main.members-name"),
                GuiText.lore(plugin, "main.members-lore", "count", String.valueOf(claim.getMembers().size()),
                        "max", String.valueOf(maxMembers))));
        if (claim.canManageCore(viewer.getUniqueId())) {
            inventory.setItem(SLOT_CORE, createHead(HEAD_INFO, GuiText.name(plugin, "main.gems-name"),
                    GuiText.lore(plugin, "main.gems-lore", "used", String.valueOf(usedSlots), "max", String.valueOf(maxSlots))));
        } else {
            inventory.setItem(SLOT_CORE, createHead(HEAD_BARRIER, GuiText.name(plugin, "main.gems-blocked-name"),
                    GuiText.lore(plugin, "main.gems-blocked-lore")));
        }
        inventory.setItem(SLOT_SETTINGS, createHead(HEAD_SETTINGS, GuiText.name(plugin, "main.settings-name"),
                GuiText.lore(plugin, "main.settings-lore")));

        // Header control buttons (gui_gen RULE 4): borders first, merge second; slots depend on the count
        int[] controls = headerControlSlots(showMerge ? 2 : 1);
        inventory.setItem(controls[0], borderButton());
        if (showMerge) {
            inventory.setItem(controls[1], createHead(HEAD_PROMOTE, GuiText.name(plugin, "main.merge-name"),
                    GuiText.lore(plugin, "main.merge-lore")));
        }

        // Footer: standalone menu (opened straight from the anchor) — no Back, only Close.
        setFooterButtons(null, null, createHead(HEAD_BARRIER, plugin.getConfigManager().getComponent("common.close"), null));
        fillFrameGlass();
    }

    /** Секунд до следующего показа границ из меню; 0 — можно показывать. */
    private int borderWaitSeconds() {
        long cooldownMs = Math.max(0, plugin.getConfigManager().getConfig().getInt("border.cooldown-seconds", 3)) * 1000L;
        long left = cooldownMs - (System.currentTimeMillis() - borderCooldown.getOrDefault(viewer.getUniqueId(), 0L));
        return left <= 0 ? 0 : (int) ((left + 999) / 1000);
    }

    /** Кнопка «Границы»: показать / скрыть / недоступно (перезарядка) — по gui_gen RULE 10. */
    private org.bukkit.inventory.ItemStack borderButton() {
        String seconds = String.valueOf(plugin.getConfigManager().getConfig().getInt("border.show-duration-seconds", 10));
        if (me.lovelace.loveclaims.task.BorderDisplayTask.isShown(viewer)) {
            return createHead(HEAD_BORDER, GuiText.name(plugin, "main.border-hide-name"),
                    GuiText.lore(plugin, "main.border-hide-lore"));
        }
        int wait = borderWaitSeconds();
        if (wait > 0) {
            return createHead(HEAD_BORDER, GuiText.name(plugin, "main.border-wait-name"),
                    GuiText.lore(plugin, "main.border-wait-lore", "seconds", String.valueOf(wait)));
        }
        return createHead(HEAD_BORDER, GuiText.name(plugin, "main.border-name"),
                GuiText.lore(plugin, "main.border-lore", "seconds", seconds));
    }

    /** Любой клик по кнопке «Границы»: скрыть, если уже показаны; иначе показать (с паузой между показами). */
    private void handleBorderClick() {
        var cfg = plugin.getConfigManager();
        if (me.lovelace.loveclaims.task.BorderDisplayTask.isShown(viewer)) {
            cfg.playSound(viewer, "gui-click");
            me.lovelace.loveclaims.task.BorderDisplayTask.hideBorder(viewer);
            viewer.closeInventory();
            viewer.sendMessage(cfg.getMessage("border-hidden"));
            return;
        }
        int wait = borderWaitSeconds();
        if (wait > 0) {
            cfg.playSound(viewer, "gui-error");
            viewer.sendMessage(cfg.getMessage("border-cooldown", "seconds", String.valueOf(wait)));
            return;
        }
        cfg.playSound(viewer, "gui-click");
        viewer.closeInventory();
        long ticks = me.lovelace.loveclaims.task.BorderDisplayTask.defaultDurationTicks(plugin);
        me.lovelace.loveclaims.task.BorderDisplayTask.showBorder(plugin, viewer, claim.getBoundingBox(), ticks, claim.getId());
        borderCooldown.put(viewer.getUniqueId(), System.currentTimeMillis());
        viewer.sendMessage(cfg.getMessage("border-shown", "seconds", String.valueOf(ticks / 20)));
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        if (slot == 0) {
            // Slot 0 is only the menu icon: no action (and never a teleport — use /claim home).
            return;
        }
        int[] controls = headerControlSlots(showMerge ? 2 : 1);
        if (slot == controls[0]) {
            handleBorderClick();
            return;
        }
        if (showMerge && slot == controls[1]) {
            plugin.getConfigManager().playSound(viewer, "gui-click");
            viewer.openInventory(new MergeGUI(plugin, viewer, claim).getInventory());
            return;
        }
        switch (slot) {
            case SLOT_MEMBERS -> {
                plugin.getConfigManager().playSound(viewer, "gui-click");
                viewer.openInventory(new MembersGUI(plugin, viewer, claim).getInventory());
            }
            case SLOT_CORE -> {
                if (!claim.canManageCore(viewer.getUniqueId())) {
                    plugin.getConfigManager().playSound(viewer, "gui-error");
                    return;
                }
                plugin.getConfigManager().playSound(viewer, "gui-click");
                viewer.openInventory(new AnchorGemsGUI(plugin, viewer, claim).getInventory());
            }
            case SLOT_SETTINGS -> {
                plugin.getConfigManager().playSound(viewer, "gui-click");
                viewer.openInventory(new SettingsGUI(plugin, viewer, claim).getInventory());
            }
            case 26 -> {
                plugin.getConfigManager().playSound(viewer, "gui-click");
                viewer.closeInventory();
            }
            default -> {
            }
        }
    }

    // Добавлено для устранения утечек памяти
    public static void removeCooldown(UUID uuid) {
        borderCooldown.remove(uuid);
    }
}
