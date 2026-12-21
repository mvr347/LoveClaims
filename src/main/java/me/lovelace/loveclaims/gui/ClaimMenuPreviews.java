package me.lovelace.loveclaims.gui;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.model.ClaimPermission;
import me.lovelace.loveclaims.model.PlotType;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/**
 * Menus offered to LoveCore's {@code /menutest}. Without states the viewer's own claim is shown; any state (or no claim)
 * shows a demo claim that exists only in memory and is never registered or saved. Openers only open a menu: LoveCore
 * shows a read-only copy, so buttons never act. Gem confirm menus (they need gem items) are not listed.
 */
public final class ClaimMenuPreviews {

    /** States understood by every claim menu here. */
    static final List<String> STATES = List.of("demo", "owner", "member", "stranger", "broken");

    private ClaimMenuPreviews() {
    }

    private interface Opener {
        AbstractGUI create(Player viewer, Claim claim, Claim plot);
    }

    public static Map<String, BiConsumer<Player, Set<String>>> previews(LoveClaims plugin) {
        Map<String, Opener> menus = new LinkedHashMap<>();
        menus.put("main", (p, c, r) -> new MainClaimGUI(plugin, p, c));
        menus.put("settings", (p, c, r) -> new SettingsGUI(plugin, p, c));
        menus.put("members", (p, c, r) -> new MembersGUI(plugin, p, c));
        menus.put("member", (p, c, r) -> new MemberActionGUI(plugin, p, c,
                c.getMembers().keySet().stream().findFirst().orElse(p.getUniqueId())));
        menus.put("leave", (p, c, r) -> new LeaveConfirmGUI(plugin, p, c));
        menus.put("delete", (p, c, r) -> new DeleteConfirmGUI(plugin, p, c));
        menus.put("picker", (p, c, r) -> new ClaimPickerGUI(plugin, p, List.of(c, demoClaim(p, Set.of()))));
        menus.put("home", (p, c, r) -> new ClaimPickerGUI(plugin, p, List.of(c, demoClaim(p, Set.of())), true));
        menus.put("gems", (p, c, r) -> new AnchorGemsGUI(plugin, p, c));
        menus.put("merge", (p, c, r) -> new MergeGUI(plugin, p, c));
        menus.put("mergeconfirm", (p, c, r) -> new MergeConfirmGUI(plugin, p, c, demoClaim(p, Set.of())));
        menus.put("upgrade", (p, c, r) -> new AnchorUpgradeGUI(plugin, p));
        menus.put("fuse", (p, c, r) -> new GemFuseGUI(plugin, p));
        menus.put("modify", (p, c, r) -> new GemModifyGUI(plugin, p));
        menus.put("taxer", (p, c, r) -> new TaxerGUI(plugin, p));
        menus.put("rentalplayer", (p, c, r) -> new RentalPlayerGUI(plugin, p, r));
        menus.put("rentalmembers", (p, c, r) -> new RentalMembersGUI(plugin, p, r));
        menus.put("rentalstranger", (p, c, r) -> new RentalStrangerGUI(plugin, r));
        menus.put("rentalabandon", (p, c, r) -> new RentalAbandonConfirmGUI(plugin, p, r));
        menus.put("rentalpayment", (p, c, r) -> new RentalPaymentGUI(plugin, r, p));
        menus.put("rentaledit", (p, c, r) -> new RentalEditGUI(plugin, r));
        menus.put("rentaladmin", (p, c, r) -> new RentalAdminListGUI(plugin));

        Map<String, BiConsumer<Player, Set<String>>> out = new LinkedHashMap<>();
        menus.forEach((id, opener) -> out.put(id, (player, states) -> {
            Claim real = plugin.getClaimManager().getClaimsByOwner(player.getUniqueId()).stream()
                    .filter(claim -> !claim.isRentalPlot()).findFirst().orElse(null);
            Claim claim = real != null && states.isEmpty() ? real : demoClaim(player, states);
            player.openInventory(opener.create(player, claim, demoPlot(player, claim, states)).getInventory());
        }));
        return out;
    }

    public static Map<String, List<String>> states(LoveClaims plugin) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String id : previews(plugin).keySet()) out.put(id, STATES);
        return out;
    }

    private static Claim demoClaim(Player viewer, Set<String> states) {
        boolean owner = !states.contains("member") && !states.contains("stranger");
        Claim claim = claim(viewer.getLocation(), owner ? viewer.getUniqueId() : UUID.randomUUID());
        claim.setName("Демо-клейм");
        claim.getMembers().put(UUID.randomUUID(), EnumSet.of(ClaimPermission.BUILD, ClaimPermission.INTERACT));
        if (states.contains("member")) {
            claim.getMembers().put(viewer.getUniqueId(), EnumSet.of(ClaimPermission.INTERACT));
        }
        claim.setAnchorBroken(states.contains("broken"));
        return claim;
    }

    private static Claim demoPlot(Player viewer, Claim parent, Set<String> states) {
        boolean owner = !states.contains("stranger");
        Claim plot = claim(viewer.getLocation(), owner ? viewer.getUniqueId() : UUID.randomUUID());
        plot.setName("Демо-участок");
        plot.setParentClaimId(parent.getId());
        plot.setPlotType(PlotType.values()[0]);
        plot.setRentalPrice(5_000L);
        plot.setRentalEndTime(System.currentTimeMillis() + 3L * 86_400_000L);
        return plot;
    }

    private static Claim claim(Location at, UUID owner) {
        Location anchor = at.getBlock().getLocation();
        BoundingBox box = BoundingBox.of(anchor, 8, 8, 8);
        return new Claim(UUID.randomUUID(), at.getWorld(), box, owner, anchor);
    }
}
