package me.lovelace.loveclaims.gui;

import me.lovelace.loveclaims.LoveClaims;
import static me.lovelace.loveclaims.textures.HeadTextures.*;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.util.CoinFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.util.ArrayList;
import java.util.List;

public class RentalPaymentGUI extends AbstractGUI {
    // gui-gen-5 Исключение 1 (hopper-confirm, 9 слотов): [С][✓][С][П][П][П][С][✗][С]
    // По сути это подтверждение/отмена оплаты аренды — тот же класс диалогов, что и
    // DeleteConfirmGUI/RentalAbandonConfirmGUI, поэтому используется тот же шаблон
    // (доп. "info"-голова, ранее занимавшая слот 2, свёрнута в lore кнопки подтверждения).
    private static final int CONFIRM_SLOT = 1;
    private static final int CANCEL_SLOT = 7;

    private final LoveClaims plugin;
    private final Claim plot;
    private boolean processing = false;

    public RentalPaymentGUI(LoveClaims plugin, Claim plot) {
        this(plugin, plot, null);
    }

    public RentalPaymentGUI(LoveClaims plugin, Claim plot, Player viewer) {
        super(viewer != null && ConfirmMenuLayout.available(viewer) ? ConfirmMenuLayout.SIZE : 9,
                viewer != null && ConfirmMenuLayout.available(viewer) ? ConfirmMenuLayout.title(viewer)
                        : plugin.getConfigManager().getComponent("rental-payment.title", "name", plot.getName()));
        this.plugin = plugin;
        this.plot = plot;
        setMenuItems();
    }

    @Override
    protected void setMenuItems() {
        String priceFormatted = CoinFormat.formatGlyphs(plot.getRentalPrice());
        List<Component> confirmLore = new ArrayList<>();
        confirmLore.addAll(plugin.getConfigManager().getHelpMessage("rental-payment.info-lore", "name", plot.getName(), "price", priceFormatted));
        confirmLore.add(Component.empty());
        confirmLore.addAll(plugin.getConfigManager().getHelpMessage("rental-payment.confirm-lore", "price", priceFormatted));

        if (inventory.getSize() == ConfirmMenuLayout.SIZE) {
            var yes = ConfirmMenuLayout.button(plugin.getConfigManager().getComponent("rental-payment.confirm-name"), confirmLore);
            var no = ConfirmMenuLayout.button(plugin.getConfigManager().getComponent("common.cancel"),
                    plugin.getConfigManager().getHelpMessage("common.cancel-lore"));
            if (yes != null && no != null) { ConfirmMenuLayout.fill(inventory, yes, no); return; }
        }

        inventory.setItem(CONFIRM_SLOT, createHead(HEAD_DELETE_YES,
                plugin.getConfigManager().getComponent("rental-payment.confirm-name"),
                confirmLore));

        inventory.setItem(CANCEL_SLOT, createHead(HEAD_DELETE_NO,
                plugin.getConfigManager().getComponent("common.cancel"),
                plugin.getConfigManager().getHelpMessage("common.cancel-lore")));

        setGlass(0, 2, 6, 8);
        // Слоты 3,4,5 остаются пустыми (AIR) — визуальный разделитель по шаблону.
    }

    @Override
    public void handleClick(InventoryClickEvent event) {
        event.setCancelled(true);
        Player player = (Player) event.getWhoClicked();

        if (inventory.getSize() == ConfirmMenuLayout.SIZE ? ConfirmMenuLayout.isCancel(event.getSlot()) : event.getSlot() == CANCEL_SLOT) {
            player.closeInventory();
            plugin.getConfigManager().playSound(player, "gui-click");
        } else if (inventory.getSize() == ConfirmMenuLayout.SIZE ? ConfirmMenuLayout.isConfirm(event.getSlot()) : event.getSlot() == CONFIRM_SLOT) {
            if (processing) return;
            processing = true;

            if (plot.getRentalEndTime() > System.currentTimeMillis()
                    && plot.getOwnerUuid() != null
                    && !plot.getOwnerUuid().equals(player.getUniqueId())
                    && !plot.getOwnerUuid().equals(plot.getParentClaimId())) {
                player.sendMessage(plugin.getConfigManager().getMessage("rental-already-taken"));
                plugin.getConfigManager().playSound(player, "anchor-error");
                player.closeInventory();
                return;
            }

            long ownedCount = plugin.getClaimManager().getAllClaims().stream()
                    .filter(Claim::isRentalPlot)
                    .filter(c -> c.getOwnerUuid() != null && c.getOwnerUuid().equals(player.getUniqueId()))
                    .filter(c -> c.getRentalEndTime() > System.currentTimeMillis())
                    .count();

            boolean bypass = dev.lovelace.lovecore.api.LoveCore.bypassing(player);
            if (ownedCount >= 1 && !player.hasPermission("loveclaims.rental.bypasslimit") && !bypass) {
                player.sendMessage(plugin.getConfigManager().getMessage("rental-limit-reached"));
                plugin.getConfigManager().playSound(player, "anchor-error");
                player.closeInventory();
                return;
            }

            long price = plot.getRentalPrice();
            if (price < 0) {
                player.closeInventory();
                return;
            }

            var rentals = plugin.getRentalManager();
            var denied = rentals.checkRentAllowed(player, plot);
            if (denied.isPresent()) {
                player.sendMessage(denied.get());
                plugin.getConfigManager().playSound(player, "anchor-error");
                player.closeInventory();
                return;
            }

            if (bypass) {
                // /lea bypass lifts the rental price: no economy needed, the plot is assigned for free.
                rentals.assign(plot, player.getUniqueId(), System.currentTimeMillis() + rentals.getPeriodMillis(plot));
                player.closeInventory();
                player.sendMessage(plugin.getConfigManager().getMessage("rental-buy-success", "name", plot.getName()));
                plugin.getConfigManager().playSound(player, "tax-paid");
                return;
            }

            if (!rentals.paymentsAvailable()) {
                processing = false;
                player.sendMessage(plugin.getConfigManager().getMessage("rental-no-economy"));
                plugin.getConfigManager().playSound(player, "anchor-error");
                return;
            }

            if (rentals.hasFunds(player, plot, price)) {
                if (rentals.charge(player, plot, price)) {
                    rentals.assign(plot, player.getUniqueId(), System.currentTimeMillis() + rentals.getPeriodMillis(plot));
                    player.closeInventory();
                    player.sendMessage(plugin.getConfigManager().getMessage("rental-buy-success", "name", plot.getName()));
                    plugin.getConfigManager().playSound(player, "tax-paid");
                } else {
                    processing = false;
                    player.sendMessage(plugin.getConfigManager().getMessage("rental-insufficient-funds", "price", CoinFormat.formatGlyphs(price)));
                    plugin.getConfigManager().playSound(player, "anchor-error");
                }
            } else {
                processing = false;
                player.sendMessage(plugin.getConfigManager().getMessage("rental-paytax-needed", "needed", rentals.describeAmount(plot, price)));
                plugin.getConfigManager().playSound(player, "anchor-error");
                player.closeInventory();
            }
        }
    }

    public Claim getClaim() {
        return this.plot;
    }
}
