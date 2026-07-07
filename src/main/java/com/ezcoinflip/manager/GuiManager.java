package com.ezcoinflip.manager;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.object.CoinFlipBet;
import com.ezcoinflip.util.ColorUtil;
import com.ezcoinflip.util.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.profile.PlayerProfile;

import java.util.*;

/**
 * Builds and opens the main CoinFlip list GUI (languages/{lang}_main.yml).
 */
public class GuiManager {

    private final EzCoinFlip plugin;
    private final NamespacedKey betOwnerKey;
    private final NamespacedKey guiItemKey;

    // Track which page each player is on
    private final Map<UUID, Integer> playerPages = new HashMap<>();

    // BETS_PER_PAGE is derived from rows at runtime (rows - 1) * 9
    // so it always matches whatever rows value is set in languages/{lang}_main.yml

    public GuiManager(EzCoinFlip plugin) {
        this.plugin = plugin;
        this.betOwnerKey = new NamespacedKey(plugin, "bet_owner_uuid");
        this.guiItemKey = new NamespacedKey(plugin, "gui_item");
    }

    public NamespacedKey getBetOwnerKey() {
        return betOwnerKey;
    }

    public NamespacedKey getGuiItemKey() {
        return guiItemKey;
    }

    /** Returns how many bet slots fit on one page given the configured rows. */
    public int getBetsPerPage() {
        int rows = plugin.getMainConfig().getInt("rows", 4);
        // Last row is reserved for navigation buttons; remaining rows hold bets
        return Math.max(1, rows - 1) * 9;
    }

    public void openMainGui(Player player) {
        openMainGui(player, getPage(player));
    }

    public void openMainGui(Player player, int page) {
        FileConfiguration cfg = plugin.getMainConfig();

        int rows        = cfg.getInt("rows", 4);
        int betsPerPage = Math.max(1, rows - 1) * 9;
        String title    = ColorUtil.color(cfg.getString("title", "CoinFlip"));
        Inventory inv   = Bukkit.createInventory(null, rows * 9, title);

        List<CoinFlipBet> bets = plugin.getCoinFlipManager().getBetList();
        int totalPages = Math.max(1, (int) Math.ceil(bets.size() / (double) betsPerPage));
        if (page >= totalPages) page = totalPages - 1;
        if (page < 0) page = 0;
        playerPages.put(player.getUniqueId(), page);

        int start = page * betsPerPage;
        int end   = Math.min(start + betsPerPage, bets.size());

        // Fill bet heads starting at slot 0
        for (int i = start; i < end; i++) {
            inv.setItem(i - start, buildBetHead(bets.get(i), cfg));
        }

        // Navigation buttons sit in the last row
        inv.setItem(cfg.getInt("button-1.slot", 49), buildButton(cfg, "button-1")); // Refresh
        inv.setItem(cfg.getInt("button-2.slot", 53), buildButton(cfg, "button-2")); // Create
        inv.setItem(cfg.getInt("button-3.slot", 48), buildButton(cfg, "button-3")); // Cancel
        inv.setItem(cfg.getInt("button-4.slot", 50), buildButton(cfg, "button-4")); // Random

        // Stats button
        int statsSlot = cfg.getInt("stats.slot", 45);
        inv.setItem(statsSlot, buildStatsItem(player, cfg));

        player.openInventory(inv);
    }

    private ItemStack buildBetHead(CoinFlipBet bet, FileConfiguration cfg) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta == null) return skull;

        // Non-blocking PlayerProfile set
        Player onlinePlayer = Bukkit.getPlayer(bet.getOwnerUUID());
        if (onlinePlayer != null) {
            meta.setOwnerProfile(onlinePlayer.getPlayerProfile());
        } else {
            PlayerProfile profile = Bukkit.createPlayerProfile(bet.getOwnerUUID(), bet.getOwnerName());
            meta.setOwnerProfile(profile);
        }

        // Set PDC value to avoid OfflinePlayer calls during clicks
        meta.getPersistentDataContainer().set(betOwnerKey, PersistentDataType.STRING, bet.getOwnerUUID().toString());
        meta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);

        String name = ColorUtil.color(
            cfg.getString("active-coinflip.name", "&f%name%")
                .replace("%name%", bet.getOwnerName())
        );
        meta.setDisplayName(name);

        List<String> lore = cfg.getStringList("active-coinflip.lore");
        List<String> coloredLore = new ArrayList<>();
        String formatted = plugin.getCoinFlipManager().formatMoney(bet.getAmount());
        for (String line : lore) {
            coloredLore.add(ColorUtil.color(line.replace("%money%", formatted)));
        }
        meta.setLore(coloredLore);
        skull.setItemMeta(meta);
        return skull;
    }

    private ItemStack buildButton(FileConfiguration cfg, String key) {
        String typeName = cfg.getString(key + ".type", "STONE");
        Material mat;
        try { mat = Material.valueOf(typeName); }
        catch (IllegalArgumentException e) { mat = Material.STONE; }

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(ColorUtil.color(cfg.getString(key + ".name", "")));
        List<String> lore = cfg.getStringList(key + ".lore");
        List<String> coloredLore = new ArrayList<>();
        for (String line : lore) coloredLore.add(ColorUtil.color(line));
        meta.setLore(coloredLore);
        meta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack buildStatsItem(Player player, FileConfiguration cfg) {
        var stats = plugin.getCoinFlipManager().getStats(player.getUniqueId());
        long totalGames = stats.wins() + stats.losses();
        double winPct = totalGames == 0 ? 0.0 : (double) stats.wins() / totalGames * 100;
        String winPctStr = String.format("%.1f", winPct);

        String materialName = cfg.getString("stats.material", "BOOK");
        Material mat;
        try { mat = Material.valueOf(materialName); }
        catch (IllegalArgumentException e) { mat = Material.BOOK; }

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String name = cfg.getString("stats.display_name", "&6&l&nSTATISTICS");
        meta.setDisplayName(ColorUtil.color(name));

        List<String> lore = cfg.getStringList("stats.lore");
        List<String> coloredLore = new ArrayList<>();
        for (String line : lore) {
            line = line.replace("{PLAYER}", player.getName())
                       .replace("{WINS}", String.valueOf(stats.wins()))
                       .replace("{LOSSES}", String.valueOf(stats.losses()))
                       .replace("{PROFIT}", plugin.getCoinFlipManager().formatMoney(Math.abs(stats.profit())))
                       .replace("{TOTAL_LOSSES}", plugin.getCoinFlipManager().formatMoney(stats.totalLosses()))
                       .replace("{TOTAL_GAMBLED}", plugin.getCoinFlipManager().formatMoney(stats.totalGambled()))
                       .replace("{WIN_PERCENTAGE}", winPctStr);
            coloredLore.add(ColorUtil.color(line));
        }
        meta.setLore(coloredLore);
        meta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public void openStatsGui(Player player) {
        FileConfiguration cfg = plugin.getMainConfig();
        String title = ColorUtil.color(cfg.getString("stats.title", "&6&l&nSTATISTICS"));
        Inventory inv = Bukkit.createInventory(null, 27, title);
        inv.setItem(13, buildStatsItem(player, cfg)); // Center
        player.openInventory(inv);
    }

    public int getPage(Player player) {
        return playerPages.getOrDefault(player.getUniqueId(), 0);
    }

    public void removePlayer(UUID uuid) {
        playerPages.remove(uuid);
    }

    // ─── GUI title helpers for identification ─────────────────────────────────

    public String getMainTitle() {
        return ColorUtil.color(plugin.getMainConfig().getString("title", "CoinFlip"));
    }
}
