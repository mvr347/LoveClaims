package me.lovelace.loveclaims.gui;

import me.lovelace.loveclaims.util.NpcTax;
import dev.lovelace.lovecore.api.LoveCore;
import dev.lovelace.lovecore.api.economy.LoveEconomy;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.util.GuiText;
import me.lovelace.loveclaims.manager.AnchorManager;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.model.ClaimTier;
import me.lovelace.loveclaims.util.CoinFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static me.lovelace.loveclaims.textures.HeadTextures.*;

/**
 * NPC menu for upgrading an anchor inside its tier (Обычный -> Модифицированный).
 * Grants +1 gem slot and +25% base radius.
 */
public class AnchorUpgradeGUI extends AbstractGUI {
    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final LoveClaims plugin;
    private final Player viewer;
    private final List<Claim> upgradeableClaims = new ArrayList<>();
    private int[] contentSlots = new int[0];
    private boolean hasHeldAnchorUpgrade = false;
    private int heldAnchorSlot = -1;

    private final boolean fromHub;

    public AnchorUpgradeGUI(LoveClaims plugin, Player viewer) {
        this(plugin, viewer, false);
    }

    /** {@code fromHub}: opened from the craftsman hub, so Back returns there. */
    public AnchorUpgradeGUI(LoveClaims plugin, Player viewer, boolean fromHub) {
        super(27, GuiText.name(plugin, "anchorUpgradeGUI.t1"));
        this.plugin = plugin;
        this.viewer = viewer;
        this.fromHub = fromHub;
        setMenuItems();
    }

    @Override
    protected void setMenuItems() {
        inventory.clear();
        upgradeableClaims.clear();
        hasHeldAnchorUpgrade = false;
        heldAnchorSlot = -1;

        inventory.setItem(0, createHead(HEAD_NPC,
                GuiText.name(plugin, "anchorUpgradeGUI.t1"),
                List.of(
                        GuiText.name(plugin, "anchorUpgradeGUI.t2"),
                        Component.empty(),
                        GuiText.name(plugin, "anchorUpgradeGUI.t3"),
                        GuiText.name(plugin, "anchorUpgradeGUI.t4")
                )));

        for (Claim c : plugin.getClaimManager().getClaimsByOwner(viewer.getUniqueId())) {
            if (c.isRentalPlot() || c.isClanTerritory()) continue;
            if (plugin.getAnchorManager().resolveClaimTier(c) != null) upgradeableClaims.add(c);
        }

        ItemStack inHand = viewer.getInventory().getItemInMainHand();
        var heldTierOpt = plugin.getAnchorManager().getTierFromItem(inHand)
                .filter(ClaimTier::canUpgradeAtNpc);
        hasHeldAnchorUpgrade = heldTierOpt.isPresent();

        int totalEntries = upgradeableClaims.size() + (hasHeldAnchorUpgrade ? 1 : 0);
        if (totalEntries == 0) {
            contentSlots = centeredRowSlots(1);
            inventory.setItem(contentSlots[0], createHead(HEAD_BARRIER,
                    GuiText.name(plugin, "anchorUpgradeGUI.t5"),
                    List.of(
                            GuiText.name(plugin, "anchorUpgradeGUI.t6"),
                            GuiText.name(plugin, "anchorUpgradeGUI.t7")
                    )));
        } else {
            contentSlots = centeredRowSlots(totalEntries);
            int idx = 0;
            for (int i = 0; i < upgradeableClaims.size() && idx < contentSlots.length; i++, idx++) {
                Claim claim = upgradeableClaims.get(i);
                ClaimTier current = plugin.getAnchorManager().resolveClaimTier(claim);
                String claimName = claim.getName() != null && !claim.getName().isBlank() ? GuiText.esc(claim.getName())
                        : plugin.getConfigManager().getString("anchorUpgradeGUI.card-default-name");
                var at = claim.getAnchorLocation();
                inventory.setItem(contentSlots[idx], buildCard(GuiText.name(plugin, "anchorUpgradeGUI.card-name",
                        "name", claimName, "x", String.valueOf(at.getBlockX()), "z", String.valueOf(at.getBlockZ())), current, claim));
            }
            if (hasHeldAnchorUpgrade && idx < contentSlots.length) {
                ClaimTier current = heldTierOpt.get();
                heldAnchorSlot = contentSlots[idx];
                inventory.setItem(heldAnchorSlot, buildCard(GuiText.name(plugin, "anchorUpgradeGUI.held-name"), current, null));
            }
        }

        // Back to the craftsman hub only when this menu was opened from it.
        setFooterButtons(null, fromHub ? createHead(HEAD_BACK, plugin.getConfigManager().getComponent("common.back"), null) : null,
                createHead(HEAD_BARRIER, plugin.getConfigManager().getComponent("common.close"), null));
        fillFrameGlass();
    }

    /** Why the anchor cannot be upgraded now, or null when it can (the standard's "Недоступно: причина"). */
    private String upgradeBlocker(ClaimTier current) {
        if (current == null || !current.canUpgradeAtNpc() || plugin.getAnchorManager().getTier(current.upgradeTargetId()) == null)
            return "reason-modified";
        long cost = upgradeCost(current);
        if (cost > 0) {
            var eco = LoveCore.service(LoveEconomy.class);
            if (eco.isEmpty() || !eco.get().has(viewer, cost)) return "reason-no-money";
        }
        return null;
    }

    /** What this player pays for the upgrade, reputation tax included. */
    private long upgradeCost(ClaimTier tier) {
        return NpcTax.apply(viewer.getUniqueId(), tier.upgradeCost());
    }

    private String fuseBlocker(Claim claim) {
        if (claim.getPermanentGem() != null) return "reason-fused";
        if (claim.isAnchorBroken()) return "reason-broken";
        return null;
    }

    /**
     * A claim (or the anchor in hand) with its three actions in the lore: LMB upgrade, RMB modify a gem, Shift+LMB fuse
     * a gem. An action that is not possible now is greyed out and the reason follows as "Недоступно: ...".
     */
    private ItemStack buildCard(Component title, ClaimTier current, Claim claim) {
        String upgradeBlock = upgradeBlocker(current);
        String fuseBlock = claim == null ? null : fuseBlocker(claim);
        ClaimTier target = current == null ? null : plugin.getAnchorManager().getTier(current.upgradeTargetId());
        List<Component> lore = new ArrayList<>();
        lore.add(GuiText.name(plugin, "anchorUpgradeGUI.card-subtitle", "tier", String.valueOf(current == null ? 1 : current.anchorLevel())));
        lore.add(Component.empty());
        if (current != null && current.canUpgradeAtNpc() && target != null) {
            lore.add(GuiText.name(plugin, "anchorUpgradeGUI.card-section"));
            lore.add(GuiText.name(plugin, "anchorUpgradeGUI.card-slots", "from", String.valueOf(current.gemSlots()), "to", String.valueOf(target.gemSlots())));
            lore.add(GuiText.name(plugin, "anchorUpgradeGUI.card-radius", "from", String.valueOf(current.radiusX()), "to", String.valueOf(target.radiusX())));
            lore.add(upgradeCost(current) > 0
                    ? GuiText.name(plugin, "anchorUpgradeGUI.card-cost", "cost", CoinFormat.formatGlyphs(upgradeCost(current)))
                    : GuiText.name(plugin, "anchorUpgradeGUI.card-free"));
        }
        if (claim != null && claim.getPermanentGem() != null) {
            lore.add(GuiText.name(plugin, "anchorUpgradeGUI.card-fused", "gem", GuiText.esc(String.valueOf(claim.getPermanentGem().gemId()))));
        }
        // The owner's layout: info and price, a blank line, the blocked actions (status + "Недоступно: причина"), the
        // separator, then every click, the blocked ones greyed out with "(заблокировано)".
        List<Component> blocked = new ArrayList<>();
        if (upgradeBlock != null) addBlocked(blocked, "status-upgrade", upgradeBlock);
        if (claim != null && fuseBlock != null) addBlocked(blocked, "status-fuse", fuseBlock);
        if (!blocked.isEmpty()) {
            lore.add(Component.empty());
            lore.addAll(blocked);
        }
        lore.add(GuiText.name(plugin, "anchorUpgradeGUI.sep"));
        lore.add(GuiText.name(plugin, upgradeBlock == null ? "anchorUpgradeGUI.act-upgrade" : "anchorUpgradeGUI.act-upgrade-off"));
        lore.add(GuiText.name(plugin, "anchorUpgradeGUI.act-modify"));
        if (claim != null) lore.add(GuiText.name(plugin, fuseBlock == null ? "anchorUpgradeGUI.act-fuse" : "anchorUpgradeGUI.act-fuse-off"));
        return createHead(HEAD_PROMOTE, title, lore);
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        int slot = event.getSlot();
        if (slot == inventory.getSize() - 1) {
            plugin.getConfigManager().playSound(viewer, "gui-click");
            viewer.closeInventory();
            return;
        }
        if (fromHub && slot == inventory.getSize() - 2) {
            plugin.getConfigManager().playSound(viewer, "gui-click");
            backToHub();
            return;
        }

        Claim card = null;
        for (int i = 0; i < upgradeableClaims.size() && i < contentSlots.length; i++) {
            if (contentSlots[i] == slot) card = upgradeableClaims.get(i);
        }
        boolean held = hasHeldAnchorUpgrade && slot == heldAnchorSlot;
        if (card == null && !held) return;

        // A gem dragged onto the claim starts the fusing straight away.
        if (card != null && GemFuseGUI.fuseFromCursor(plugin, viewer, card, event)) return;

        if (event.getClick() == org.bukkit.event.inventory.ClickType.SHIFT_LEFT && card != null) {
            String blocker = fuseBlocker(card);
            if (blocker != null) { deny(blocker); return; }
            plugin.getConfigManager().playSound(viewer, "gui-click");
            viewer.openInventory(new GemFuseGUI(plugin, viewer, card).getInventory());
        } else if (event.isRightClick()) {
            plugin.getConfigManager().playSound(viewer, "gui-click");
            viewer.openInventory(new GemModifyGUI(plugin, viewer).getInventory());
        } else if (event.isLeftClick()) {
            ClaimTier tier = card != null ? plugin.getAnchorManager().resolveClaimTier(card)
                    : plugin.getAnchorManager().getTierFromItem(viewer.getInventory().getItemInMainHand()).orElse(null);
            String blocker = upgradeBlocker(tier);
            if (blocker != null) { deny(blocker); return; }
            if (card != null) upgradePlacedClaim(card); else upgradeHeldAnchor();
        }
    }

    /** Reopens the craftsman hub (LoveTweaks) through its command, which accepts the call only for a moment. */
    private void backToHub() {
        // One tick later (not inside this click) and without removing the window right after the call: a core that
        // queues commands would run it without the window; the timestamp already ends the window by itself.
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            if (!viewer.isOnline()) return;
            viewer.closeInventory();
            viewer.setMetadata("craftsman_back_until", new org.bukkit.metadata.FixedMetadataValue(plugin, System.currentTimeMillis() + 3_000L));
            viewer.performCommand("craftsmanhub");
            org.bukkit.Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (viewer.getMetadata("craftsman_back_until").stream().noneMatch(v -> v.asLong() > System.currentTimeMillis()))
                    viewer.removeMetadata("craftsman_back_until", plugin);
            }, 80L);
        });
    }

    private String reasonText(String key) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(plugin.getConfigManager().getComponent("anchorUpgradeGUI." + key));
    }

    private void addBlocked(List<Component> lore, String statusKey, String reasonKey) {
        lore.add(GuiText.name(plugin, "anchorUpgradeGUI." + statusKey));
        lore.add(GuiText.name(plugin, "anchorUpgradeGUI.unavailable", "reason", reasonText(reasonKey)));
    }

    /** A blocked action: error sound and the reason in the chat, like the lore says. */
    private void deny(String reasonKey) {
        plugin.getConfigManager().playSound(viewer, "gui-error");
        viewer.sendMessage(GuiText.name(plugin, "anchorUpgradeGUI.unavailable",
                "reason", reasonText(reasonKey)));
    }

    private void upgradePlacedClaim(Claim claim) {
        if (plugin.getClaimManager().getClaimById(claim.getId()).orElse(null) != claim
                || !claim.isOwner(viewer.getUniqueId())) {
            setMenuItems();
            return;
        }
        ClaimTier current = plugin.getAnchorManager().resolveClaimTier(claim);
        if (current == null || !current.canUpgradeAtNpc()) {
            setMenuItems();
            return;
        }
        long cost = upgradeCost(current);
        if (!checkAndCharge(cost)) return;

        AnchorManager.UpgradeOutcome outcome = plugin.getAnchorManager().upgradeClaimAnchor(claim);
        if (outcome == AnchorManager.UpgradeOutcome.OVERLAP) {
            refundIfCharged(cost);
            plugin.getConfigManager().playSound(viewer, "gui-error");
            viewer.sendMessage(plugin.getConfigManager().getMessage("claim-overlap"));
            return;
        }
        if (outcome != AnchorManager.UpgradeOutcome.SUCCESS) {
            refundIfCharged(cost);
            plugin.getConfigManager().playSound(viewer, "gui-error");
            setMenuItems();
            return;
        }

        plugin.getEffects().playFor(viewer, claim.getAnchorLocation(), "anchor-upgrade");
        viewer.sendMessage(GuiText.name(plugin, "anchorUpgradeGUI.t14"));
        setMenuItems();
    }

    private void upgradeHeldAnchor() {
        ItemStack inHand = viewer.getInventory().getItemInMainHand();
        var tierOpt = plugin.getAnchorManager().getTierFromItem(inHand).filter(ClaimTier::canUpgradeAtNpc);
        if (tierOpt.isEmpty()) {
            setMenuItems();
            return;
        }
        ClaimTier current = tierOpt.get();
        ClaimTier target = plugin.getAnchorManager().getTier(current.upgradeTargetId());
        if (target == null) return;

        long cost = upgradeCost(current);
        if (!checkAndCharge(cost)) return;

        ItemStack upgraded = plugin.getAnchorManager().createAnchorItem(target.id(), viewer.getUniqueId(),
                plugin.getAnchorManager().readFusedGem(inHand).orElse(null),
                plugin.getAnchorManager().readBroken(inHand));
        if (upgraded == null) {
            refundIfCharged(cost);
            return;
        }

        if (inHand.getAmount() > 1) {
            inHand.setAmount(inHand.getAmount() - 1);
            viewer.getInventory().addItem(upgraded).values()
                    .forEach(left -> viewer.getWorld().dropItemNaturally(viewer.getLocation(), left));
        } else {
            viewer.getInventory().setItemInMainHand(upgraded);
        }

        plugin.getEffects().playFor(viewer, viewer.getLocation(), "anchor-upgrade");
        viewer.sendMessage(GuiText.name(plugin, "anchorUpgradeGUI.t15"));
        setMenuItems();
    }

    private boolean checkAndCharge(long cost) {
        if (cost <= 0) return true;
        var ecoOpt = LoveCore.service(LoveEconomy.class);
        if (ecoOpt.isEmpty()) {
            plugin.getConfigManager().playSound(viewer, "anchor-error");
            viewer.sendMessage(plugin.getConfigManager().getMessage("rental-no-economy"));
            return false;
        }
        LoveEconomy eco = ecoOpt.get();
        if (!eco.has(viewer, cost) || !eco.charge(viewer, cost)) {
            plugin.getConfigManager().playSound(viewer, "anchor-error");
            viewer.sendMessage(plugin.getConfigManager().getMessage("rental-insufficient-funds",
                    "price", CoinFormat.formatGlyphs(cost)));
            return false;
        }
        return true;
    }

    private void refundIfCharged(long cost) {
        if (cost <= 0) return;
        LoveCore.service(LoveEconomy.class).ifPresent(eco -> eco.give(viewer, cost));
    }

    private static Component noItalic(Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }

    /**
     * The player may move items in their own inventory with the mouse in this menu (2026-11-30): a gem is picked up onto the
     * cursor there and dropped on a claim card, which starts the fusing ({@link GemFuseGUI#fuseFromCursor}). Without this
     * every click on the player's inventory was cancelled and that drop could never happen.
     */
    @Override
    protected boolean bottomRearrangeAllowed() {
        return true;
    }

    /** No click on the player's own inventory is a menu action here: all of them are plain item moving. */
    @Override
    protected boolean isBottomAction(InventoryClickEvent event) {
        return false;
    }
}
