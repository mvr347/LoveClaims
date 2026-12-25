package me.lovelace.loveclaims.util;

import dev.lovelace.lovecore.api.LoveCore;
import dev.lovelace.lovecore.api.economy.Denomination;
import dev.lovelace.lovecore.api.economy.LoveEconomy;
import org.bukkit.Bukkit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Единый стандарт форматирования денег в виде глифов монет ItemsAdder (как в BankerGui LoveShops).
 * Любая сумма разбивается по номиналам LoveEconomy:
 * %img_diamond_coin% x2  %img_gold_coin% x1  %img_iron_coin% x3
 */
public final class CoinFormat {

    private CoinFormat() {}

    public static Optional<LoveEconomy> getEconomy() {
        if (!Bukkit.getPluginManager().isPluginEnabled("LoveCore")) return Optional.empty();
        try {
            return LoveCore.service(LoveEconomy.class);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static String getCoinGlyph(Denomination den) {
        if (den == null || den.itemId() == null) return "<white>%img_copper_coin%</white>";
        String id = den.itemId();
        int colon = id.indexOf(':');
        String tag = colon >= 0 ? id.substring(colon + 1) : id;
        return "<white>%img_" + tag + "%</white>";
    }

    public static String formatGlyphs(LoveEconomy eco, long amount) {
        if (eco == null) {
            return "<white>%img_copper_coin%</white> <white>x" + Math.max(0, amount) + "</white>";
        }
        List<Denomination> dens = new ArrayList<>(eco.denominations());
        dens.sort(Comparator.comparingLong(Denomination::value).reversed());

        if (amount <= 0) {
            Denomination smallest = dens.isEmpty() ? null : dens.get(dens.size() - 1);
            return (smallest != null ? getCoinGlyph(smallest) : "<white>%img_copper_coin%</white>") + " <white>x0</white>";
        }

        StringBuilder sb = new StringBuilder();
        long remaining = amount;
        for (Denomination den : dens) {
            if (den.value() <= 0) continue;
            long count = remaining / den.value();
            if (count > 0) {
                if (sb.length() > 0) sb.append("  ");
                sb.append(getCoinGlyph(den)).append(" <white>x").append(count).append("</white>");
                remaining %= den.value();
            }
        }

        if (sb.length() == 0) {
            Denomination smallest = dens.isEmpty() ? null : dens.get(dens.size() - 1);
            return (smallest != null ? getCoinGlyph(smallest) : "<white>%img_copper_coin%</white>") + " <white>x0</white>";
        }

        return sb.toString();
    }

    public static String formatGlyphs(long amount) {
        return resolveGlyphs(formatGlyphs(getEconomy().orElse(null), amount));
    }

    /**
     * Turns the ItemsAdder font image placeholders (%img_gold_coin%) into the real glyph characters. A lore line is
     * shown as it is, nobody replaces the placeholder afterwards, so the coin used to appear as raw text. Without
     * PlaceholderAPI (or when it cannot resolve the name) the text is returned unchanged.
     */
    public static String resolveGlyphs(String text) {
        text = OwnContent.glyphs(text); // no PlaceholderAPI needed
        if (text == null || !text.contains("%img_") || !Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return text;
        try {
            return me.clip.placeholderapi.PlaceholderAPI.setPlaceholders((org.bukkit.OfflinePlayer) null, text);
        } catch (Throwable ignored) {
            return text;
        }
    }

    /** Typed amount: a plain number (copper units) or "3i 50c" text; throws IllegalArgumentException when unreadable. */
    public static long parseAmount(String input) {
        String text = input == null ? "" : input.trim();
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ignored) {
            // not a plain number: try the denomination syntax
        }
        List<Denomination> dens = getEconomy().map(LoveEconomy::allDenominations).orElse(null);
        return dev.lovelace.lovecore.api.economy.MoneyParser.parse(text, dens);
    }

    public static String formatGlyphs(double amount) {
        return formatGlyphs(Math.round(amount));
    }
}
