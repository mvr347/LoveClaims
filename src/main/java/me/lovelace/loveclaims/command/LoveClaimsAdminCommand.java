package me.lovelace.loveclaims.command;

import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.model.UserData;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.StringUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Единая административная команда плагина: {@code /loveclaimsadmin <subcommand>}.
 * <p>
 * Раньше все admin-возможности LoveClaims (reload, выдача якорей, расширение клеймов,
 * бонусные слоты участников, очки расширения) были зарыты внутри {@code /claim admin ...}, что не
 * соответствует принятому в экосистеме Love* стилю единой родительской admin-команды с
 * подкомандами. Старый путь оставлен в {@link MainCommand} как редирект, чтобы команда не
 * «молчала» для тех, кто наберёт её по привычке. Admin-подкоманды {@code /rental admin ...} сюда
 * не переносились — это отдельный домен (администрирование аренды) со своим собственным
 * разрешением и уже единой подкомандой внутри {@code /rental}.
 */
public class LoveClaimsAdminCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("reload", "give", "givecore", "givemergeseal", "expand", "addmembers", "access", "gem", "spawnupgrader", "iacheck", "help");

    private final LoveClaims plugin;
    private final GemCommandHandler gemCommandHandler;

    public LoveClaimsAdminCommand(@NotNull LoveClaims plugin) {
        this.plugin = plugin;
        this.gemCommandHandler = new GemCommandHandler(plugin);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("gem")) {
            return gemCommandHandler.execute(sender, args);
        }
        // Silent on purpose: a command the sender cannot use is simply not theirs.
        if (!sender.hasPermission("loveclaims.admin")) {
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> handleReload(sender);
            case "give" -> handleGive(sender, args);
            case "givecore" -> handleGiveCore(sender, args);
            case "givemergeseal" -> {
                Player t = args.length >= 2 ? Bukkit.getPlayer(args[1]) : null;
                if (t == null) {
                    sender.sendMessage(plugin.getConfigManager().getMessage("admin-give-fail"));
                } else {
                    t.getInventory().addItem(me.lovelace.loveclaims.util.MergeSeal.create(plugin));
                    sender.sendMessage(plugin.getConfigManager().getMessage("admin-give-success", "player", t.getName()));
                }
            }
            // expand works on the claim the admin stands in, so it is the only player-only subcommand.
            case "expand" -> {
                if (sender instanceof Player player) {
                    handleExpand(player, args);
                } else {
                    sender.sendMessage(plugin.getConfigManager().getMessage("player-only"));
                }
            }
            case "addmembers" -> handleAddMembers(sender, args);
            case "iacheck" -> {
                // /loveclaimsadmin iacheck [id]: why ItemsAdder items or the confirm menu are not used
                String id = args.length >= 2 ? args[1] : plugin.getConfigManager().getGems().getString("gems.domain.itemsadder", "");
                sender.sendMessage(net.kyori.adventure.text.Component.text("--- Предмет гема ---"));
                me.lovelace.loveclaims.util.IaItems.diagnose(id)
                        .forEach(line -> sender.sendMessage(net.kyori.adventure.text.Component.text(line)));
                if (sender instanceof Player p) {
                    sender.sendMessage(net.kyori.adventure.text.Component.text("--- Confirm-окно ---"));
                    me.lovelace.loveclaims.gui.ConfirmMenuLayout.diagnose(p)
                            .forEach(line -> sender.sendMessage(net.kyori.adventure.text.Component.text(line)));
                }
            }
            case "access" -> handleAccess(sender, args);
            case "spawnupgrader" -> handleSpawnUpgrader(sender);
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleReload(@NotNull CommandSender player) {
        plugin.getConfigManager().loadAll();
        plugin.getAnchorManager().loadTiers();
        if (plugin.getGemRegistry() != null) {
            plugin.getGemRegistry().reload();
        }
        player.sendMessage(plugin.getConfigManager().getMessage("admin-reloaded"));
    }

    private void handleSpawnUpgrader(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("player-only"));
            return;
        }
        var providerOpt = plugin.getRentalManager().getNpcBridge().provider();
        if (providerOpt.isEmpty()) {
            player.sendMessage(plugin.getConfigManager().getMessage("rental-admin-npc-unavailable"));
            return;
        }
        try {
            var spec = dev.lovelace.lovecore.api.npc.NpcSpec.at(
                            net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize("<gold>Мастер Якорей</gold>"),
                            player.getLocation())
                    .withTags(java.util.Map.of(me.lovelace.loveclaims.integration.NpcTags.ROLE,
                            me.lovelace.loveclaims.integration.NpcTags.ROLE_ANCHOR_UPGRADER));
            providerOpt.get().create(spec);
            player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                    .deserialize("<green>NPC Мастер Якорей создан!</green>"));
        } catch (RuntimeException e) {
            player.sendMessage(Component.text("Ошибка создания NPC: " + e.getMessage()));
        }
    }

    private void handleAccess(CommandSender sender, String[] args) {
        Player target = args.length == 2 ? Bukkit.getPlayerExact(args[1]) : null;
        if (target == null) {
            sender.sendMessage(Component.text("Использование: /loveclaimsadmin access <игрок в сети>"));
            return;
        }
        var location = sender instanceof Player player ? player.getLocation() : target.getLocation();
        var claim = plugin.getClaimManager().getClaimAt(location);
        sender.sendMessage(Component.text("Игрок: " + target.getName()
                + "; обход защиты: " + me.lovelace.loveclaims.util.ClaimBypass.allowed(target)
                + "; admin: " + target.hasPermission("loveclaims.admin")
                + "; moderator: " + target.hasPermission("loveclaims.moderator")));
        if (claim.isEmpty()) {
            sender.sendMessage(Component.text("В проверяемой точке нет клейма."));
            return;
        }
        Claim c = claim.get();
        sender.sendMessage(Component.text("Клейм: " + c.getId() + "; владелец: " + c.getOwnerUuid()));
        sender.sendMessage(Component.text("Роль: " + c.getTrust(target.getUniqueId())
                + "; личные права: " + c.getPermissions(target.getUniqueId())
                + "; права посетителей: " + c.getDefaultPermissions()));
        sender.sendMessage(Component.text("BUILD в этом клейме: "
                + c.hasPermission(target.getUniqueId(), me.lovelace.loveclaims.model.ClaimPermission.BUILD)
                + "; ожидающее приглашение: " + plugin.getClaimManager().getInvite(target.getUniqueId())));
    }

    private void handleGive(@NotNull CommandSender player, @NotNull String[] args) {
        if (args.length < 3) {
            sendHelp(player);
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        ItemStack anchor = plugin.getAnchorManager().createAnchorItem(args[2]);
        if (target != null && anchor != null) {
            target.getInventory().addItem(anchor);
            player.sendMessage(plugin.getConfigManager().getMessage("admin-give-success", "player", target.getName()));
        } else {
            player.sendMessage(plugin.getConfigManager().getMessage("admin-give-fail"));
        }
    }

    /** /loveclaimsadmin givecore <player> <tier 1-3>: hands out an anchor core (repairs a cracked anchor). */
    private void handleGiveCore(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 3) {
            sendHelp(sender);
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        int tier;
        try {
            tier = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sendHelp(sender);
            return;
        }
        if (target == null || tier < 1 || tier > 3) {
            sender.sendMessage(plugin.getConfigManager().getMessage("admin-give-fail"));
            return;
        }
        target.getInventory().addItem(me.lovelace.loveclaims.gems.AnchorCores.create(plugin, tier));
        sender.sendMessage(plugin.getConfigManager().getMessage("admin-give-success", "player", target.getName()));
    }

    private void handleExpand(@NotNull Player player, @NotNull String[] args) {
        if (args.length < 3) {
            sendHelp(player);
            return;
        }
        Player owner = Bukkit.getPlayer(args[1]);
        if (owner == null) return;

        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sendHelp(player);
            return;
        }

        Optional<Claim> opt = plugin.getClaimManager().getClaimAt(player.getLocation());
        if (opt.isEmpty()) {
            player.sendMessage(plugin.getConfigManager().getMessage("admin-expand-fail"));
            return;
        }
        Claim claim = opt.get();
        // Админ-расширение работает над любыми клеймами, включая клановые, при необходимости.
        if (!claim.getOwnerUuid().equals(owner.getUniqueId())) {
            player.sendMessage(plugin.getConfigManager().getMessage("admin-expand-not-owner", "player", owner.getName()));
            return;
        }
        // Клонируем ДО expand(): BoundingBox#expand мутирует объект на месте и возвращает this,
        // а getBoundingBox() отдаёт internal-ссылку без копии - без clone() тут же затёрлись бы
        // и старые границы (нечем будет обновить чанковый кэш), и claim.boundingBox оказался бы
        // изменён ещё до setBoundingBox().
        org.bukkit.util.BoundingBox oldBox = claim.getBoundingBox().clone();
        claim.addAdminExpandBonus(amount);
        claim.setBoundingBox(oldBox.clone().expand(amount, amount, amount));
        plugin.getClaimManager().resizeClaimInCache(claim, oldBox);
        plugin.getStorage().saveClaimAsync(claim);
        player.sendMessage(plugin.getConfigManager().getMessage("admin-expand-success", "amount", String.valueOf(amount)));
        me.lovelace.loveclaims.task.BorderDisplayTask.showBorder(plugin, player, claim.getBoundingBox(), 100);
    }

    private void handleAddMembers(@NotNull CommandSender player, @NotNull String[] args) {
        if (args.length < 3) {
            sendHelp(player);
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) return;

        int amount;
        try {
            amount = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sendHelp(player);
            return;
        }

        UserData data = plugin.getUserManager().getUserData(target.getUniqueId());
        data.addBonusMemberLimit(amount);
        plugin.getStorage().saveUserDataAsync(data);
        player.sendMessage(plugin.getConfigManager().getMessage("admin-limit-success", "player", target.getName(), "amount", String.valueOf(amount)));
    }

    private void sendHelp(@NotNull CommandSender sender) {
        sender.sendMessage(plugin.getConfigManager().getComponent("admin-help-header"));
        for (Component line : plugin.getConfigManager().getHelpMessage("admin-help-body")) {
            sender.sendMessage(line);
        }
        sender.sendMessage(plugin.getConfigManager().getComponent("admin-help-footer"));
    }

    @Nullable
    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length >= 2 && args[0].equalsIgnoreCase("gem")) {
            return gemCommandHandler.tabComplete(sender, args);
        }
        if (!sender.hasPermission("loveclaims.admin")) return Collections.emptyList();

        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], SUBCOMMANDS, new ArrayList<>());
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        List<String> onlineNames = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) onlineNames.add(p.getName());

        if (args.length == 2 && (sub.equals("give") || sub.equals("givecore") || sub.equals("givemergeseal") || sub.equals("expand") || sub.equals("addmembers") || sub.equals("access"))) {
            return StringUtil.copyPartialMatches(args[1], onlineNames, new ArrayList<>());
        }
        if (args.length == 3 && sub.equals("give")) {
            List<String> tierIds = plugin.getAnchorManager().getAllTiers().stream()
                    .map(me.lovelace.loveclaims.model.ClaimTier::id)
                    .toList();
            return StringUtil.copyPartialMatches(args[2], tierIds, new ArrayList<>());
        }
        return Collections.emptyList();
    }
}
