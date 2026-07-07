package com.ezcoinflip.listener;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.object.CoinFlipBet;
import com.ezcoinflip.util.ColorUtil;
import com.ezcoinflip.util.VaultUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.SignSide;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles all GUI interactions for the CoinFlip plugin.
 */
public class CoinFlipListener implements Listener {

    private final EzCoinFlip plugin;
    private final Set<UUID> awaitingSignInput = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Location> tempSignLocations = new ConcurrentHashMap<>();

    public CoinFlipListener(EzCoinFlip plugin) {
        this.plugin = plugin;
    }

    // ─── Inventory Click ──────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        // Firewall scan immediately on click
        scanAndDestroyGuiItems(player);

        String title     = event.getView().getTitle();
        String mainTitle = plugin.getGuiManager().getMainTitle();

        // Block all clicks inside any animation GUI (including winner result screen)
        if (plugin.getAnimationManager().isAnimationTitle(title)) {
            event.setCancelled(true);
            return;
        }

        if (title.equals(mainTitle)) {
            event.setCancelled(true);
            handleMainGuiClick(player, event);
        }
    }

    private void handleMainGuiClick(Player player, InventoryClickEvent event) {
        if (event.getCurrentItem() == null) return;
        ItemStack clicked = event.getCurrentItem();
        int slot = event.getRawSlot();

        FileConfiguration cfg = plugin.getMainConfig();
        int refreshSlot = cfg.getInt("button-1.slot", 49);
        int createSlot  = cfg.getInt("button-2.slot", 53);
        int cancelSlot  = cfg.getInt("button-3.slot", 48);
        int randomSlot  = cfg.getInt("button-4.slot", 50);

        plugin.getSoundManager().play(player, "ui_click");

        if (slot == refreshSlot) {
            plugin.getGuiManager().openMainGui(player, plugin.getGuiManager().getPage(player));
            return;
        }

        if (slot == createSlot) {
            player.closeInventory();
            awaitingSignInput.add(player.getUniqueId());
            openSignEditor(player);
            return;
        }

        if (slot == cancelSlot) {
            player.closeInventory();
            if (!plugin.getCoinFlipManager().hasBet(player.getUniqueId())) {
                plugin.getMessageManager().send(player, "notinbet", new HashMap<>());
                plugin.getSoundManager().play(player, "error");
                return;
            }
            CoinFlipBet bet = plugin.getCoinFlipManager().takeAndRemoveBet(player.getUniqueId());
            if (bet != null) {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    VaultUtil.deposit(player, bet.getAmount());
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getMessageManager().send(player, "canceled", new HashMap<>());
                        plugin.getSoundManager().play(player, "ui_click");
                    });
                });
            }
            return;
        }

        if (slot == randomSlot) {
            player.closeInventory();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                double balance = VaultUtil.getBalance(player);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    CoinFlipBet randomBet = plugin.getCoinFlipManager().getRandomAffordableBet(player.getUniqueId(), balance);
                    
                    if (randomBet == null) {
                        boolean anyBets = !plugin.getCoinFlipManager().getBetList().isEmpty();
                        plugin.getMessageManager().send(player, anyBets ? "randomnoaffordable" : "randomnobets", new HashMap<>());
                        plugin.getSoundManager().play(player, "error");
                        return;
                    }
                    
                    Map<String, String> fightPh = new HashMap<>();
                    fightPh.put("%player1%", randomBet.getOwnerName());
                    fightPh.put("%player2%", player.getName());
                    plugin.getMessageManager().broadcast("fight", fightPh);
                    plugin.getCoinFlipManager().executeCoinFlip(player, randomBet.getOwnerUUID());
                    plugin.getSoundManager().play(player, "ui_click");
                });
            });
            return;
        }

        // Stats button
        int statsSlot = cfg.getInt("stats.slot", 45);
        if (slot == statsSlot) {
            plugin.getGuiManager().openStatsGui(player);
            plugin.getSoundManager().play(player, "ui_click");
            return;
        }

        // Clicked a player head → join that bet
        if (clicked.getType() == Material.PLAYER_HEAD) {
            if (!clicked.hasItemMeta()) return;
            ItemMeta meta = clicked.getItemMeta();
            NamespacedKey betOwnerKey = plugin.getGuiManager().getBetOwnerKey();
            String uuidStr = meta.getPersistentDataContainer().get(betOwnerKey, PersistentDataType.STRING);
            if (uuidStr == null) return;

            UUID ownerUUID = UUID.fromString(uuidStr);
            CoinFlipBet bet = plugin.getCoinFlipManager().getBet(ownerUUID);

            if (bet == null) {
                plugin.getMessageManager().send(player, "betnotfound", new HashMap<>());
                plugin.getSoundManager().play(player, "error");
                plugin.getGuiManager().openMainGui(player, plugin.getGuiManager().getPage(player));
                return;
            }

            // Cannot accept own bet
            if (ownerUUID.equals(player.getUniqueId())) {
                plugin.getMessageManager().send(player, "cantenterselfbet", new HashMap<>());
                plugin.getSoundManager().play(player, "error");
                return;
            }

            // Broadcast fight announcement immediately when the head is clicked
            Map<String, String> fightPh = new HashMap<>();
            fightPh.put("%player1%", bet.getOwnerName());
            fightPh.put("%player2%", player.getName());
            plugin.getMessageManager().broadcast("fight", fightPh);

            // Close GUI first, then execute (passes ownerUUID for atomic claim)
            player.closeInventory();
            plugin.getCoinFlipManager().executeCoinFlip(player, ownerUUID);
        }
    }

    // ─── Inventory Close ──────────────────────────────────────────────────────

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();

        String title = event.getView().getTitle();
        String mainTitle = plugin.getGuiManager().getMainTitle();
        String statsTitle = ColorUtil.color(plugin.getMainConfig().getString("stats.title", "&6&l&nSTATISTICS"));

        boolean isOurGui = title.equals(mainTitle) || title.equals(statsTitle) || plugin.getAnimationManager().isAnimationTitle(title);

        if (isOurGui) {
            scanAndDestroyGuiItems(player);
        }

        // If the player manually closes any animation GUI (including winner result), deregister them
        // so AnimationManager doesn't try to close it again (GUI close fix).
        if (plugin.getAnimationManager().isAnimationTitle(title)) {
            plugin.getAnimationManager().removeFromAnimation(player.getUniqueId());
        }
    }

    // ─── Player Quit ──────────────────────────────────────────────────────────

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        // Safety scan on quit
        scanAndDestroyGuiItems(player);

        // Refund and remove their pending bet on disconnect
        CoinFlipBet bet = plugin.getCoinFlipManager().takeAndRemoveBet(player.getUniqueId());
        if (bet != null) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                if (VaultUtil.isAvailable()) VaultUtil.depositOffline(Bukkit.getOfflinePlayer(player.getUniqueId()), bet.getAmount());
            });
        }

        // Clean up animation tracking
        plugin.getAnimationManager().removeFromAnimation(player.getUniqueId());
        plugin.getGuiManager().removePlayer(player.getUniqueId());
        awaitingSignInput.remove(player.getUniqueId());
        
        // Clean up temp sign
        Location signLoc = tempSignLocations.remove(player.getUniqueId());
        if (signLoc != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                Block block = signLoc.getBlock();
                if (block.getState() instanceof Sign) {
                    block.setType(Material.AIR);
                }
            });
        }
    }

    // ─── Sign Editor (1.20+) ──────────────────────────────────────────────────

    private void openSignEditor(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            // Place sign at player's eye level + 2 blocks up (visible and editable)
            Location loc = player.getEyeLocation().clone().add(0, 2, 0);
            loc.setYaw(0);
            loc.setPitch(0);
            Block block = loc.getBlock();
            
            // Set sign type
            block.setType(Material.OAK_SIGN);
            
            // Get sign state and configure
            Sign sign = (Sign) block.getState();
            sign.setWaxed(false); // Critical for 1.20+: allow editing
            
            SignSide side = sign.getSide(org.bukkit.block.sign.Side.FRONT);
            
            // Load sign text from config
            FileConfiguration mainCfg = plugin.getMainConfig();
            side.setLine(0, mainCfg.getString("sign-input.line-1", ""));
            side.setLine(1, mainCfg.getString("sign-input.line-2", "§eNhập số tiền"));
            side.setLine(2, mainCfg.getString("sign-input.line-3", "§7vào dòng đầu"));
            side.setLine(3, mainCfg.getString("sign-input.line-4", ""));
            
            // Update sign to world BEFORE opening editor
            sign.update(true, false);
            
            // Store location (without yaw/pitch for comparison)
            tempSignLocations.put(player.getUniqueId(), block.getLocation());
            
            // Delay opening to ensure sign is fully placed
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                player.openSign(sign, org.bukkit.block.sign.Side.FRONT);
            }, 2L);
        });
    }

    // ─── Sign Change Handler ──────────────────────────────────────────────────

    @EventHandler
    public void onSignChange(SignChangeEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        
        if (!awaitingSignInput.contains(uuid)) return;
        
        Location signLoc = tempSignLocations.get(uuid);
        Location eventLoc = event.getBlock().getLocation();
        
        // Compare block coordinates only (ignore yaw/pitch/world differences)
        if (signLoc == null || 
            signLoc.getBlockX() != eventLoc.getBlockX() ||
            signLoc.getBlockY() != eventLoc.getBlockY() ||
            signLoc.getBlockZ() != eventLoc.getBlockZ()) {
            return;
        }
        
        awaitingSignInput.remove(uuid);
        tempSignLocations.remove(uuid);
        
        // Get input directly from event (data player just entered)
        String input = event.getLine(0);
        
        // Remove temp sign immediately
        Bukkit.getScheduler().runTask(plugin, () -> {
            event.getBlock().setType(Material.AIR);
        });
        
        if (input == null || input.trim().isEmpty()) {
            plugin.getMessageManager().send(player, "usage", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        handleBetCreation(player, input.trim());
    }

    private void handleBetCreation(Player player, String input) {
        UUID uuid = player.getUniqueId();
        
        // Parse amount
        double amount;
        try {
            amount = parseMoney(input);
        } catch (NumberFormatException e) {
            plugin.getMessageManager().send(player, "usage", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        if (!Double.isFinite(amount) || amount <= 0) {
            plugin.getMessageManager().send(player, "usage", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        double min = plugin.getConfig().getDouble("settings.minamount", 1);
        double max = plugin.getConfig().getLong("settings.maxamount", Long.MAX_VALUE);
        
        if (amount < min) {
            Map<String, String> ph = new HashMap<>();
            ph.put("%min-amount%", plugin.getCoinFlipManager().formatMoney(min));
            plugin.getMessageManager().send(player, "notenoughentermoney", ph);
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        if (amount > max) {
            Map<String, String> ph = new HashMap<>();
            ph.put("%max-amount%", plugin.getCoinFlipManager().formatMoney(max));
            plugin.getMessageManager().send(player, "toomuchentermoney", ph);
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        if (plugin.getCoinFlipManager().hasBet(uuid)) {
            plugin.getMessageManager().send(player, "alreadyinbet", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }
        
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!VaultUtil.has(player, amount)) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.getMessageManager().send(player, "notenoughmoney", new HashMap<>());
                    plugin.getSoundManager().play(player, "error");
                });
                return;
            }
            
            // Create bet
            VaultUtil.withdraw(player, amount);
            
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.getCoinFlipManager().hasBet(uuid)) {
                    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> VaultUtil.deposit(player, amount));
                    plugin.getMessageManager().send(player, "alreadyinbet", new HashMap<>());
                    plugin.getSoundManager().play(player, "error");
                    return;
                }
                CoinFlipBet bet = new CoinFlipBet(uuid, player.getName(), amount);
                plugin.getCoinFlipManager().addBet(bet);
                
                Map<String, String> ph = new HashMap<>();
                ph.put("%amount%", plugin.getCoinFlipManager().formatMoney(amount));
                plugin.getMessageManager().send(player, "entered", ph);
                plugin.getSoundManager().play(player, "ui_click");
                
                Map<String, String> bph = new HashMap<>();
                bph.put("%player%", player.getName());
                bph.put("%amount%", plugin.getCoinFlipManager().formatMoney(amount));
                plugin.getMessageManager().broadcast("broadcast", bph);
            });
        });
    }
    
    private double parseMoney(String input) {
        if (input == null || input.isEmpty()) throw new NumberFormatException("empty");

        String lower = input.toLowerCase().trim();

        String k = plugin.getConfig().getString("format-money.k", "K").toLowerCase();
        String m = plugin.getConfig().getString("format-money.m", "M").toLowerCase();
        String b = plugin.getConfig().getString("format-money.b", "B").toLowerCase();
        String t = plugin.getConfig().getString("format-money.t", "T").toLowerCase();

        double multiplier = 1.0;
        String numeric = lower;

        if (lower.endsWith(t))      { multiplier = 1_000_000_000_000.0; numeric = lower.substring(0, lower.length() - t.length()); }
        else if (lower.endsWith(b)) { multiplier = 1_000_000_000.0;     numeric = lower.substring(0, lower.length() - b.length()); }
        else if (lower.endsWith(m)) { multiplier = 1_000_000.0;         numeric = lower.substring(0, lower.length() - m.length()); }
        else if (lower.endsWith(k)) { multiplier = 1_000.0;             numeric = lower.substring(0, lower.length() - k.length()); }

        return Double.parseDouble(numeric) * multiplier;
    }

    // ─── Firewall Anti-Dupe Scanner ───────────────────────────────────────────

    private void scanAndDestroyGuiItems(Player player) {
        boolean found = false;
        NamespacedKey key = new NamespacedKey(plugin, "gui_item");

        // Scan player's main inventory slots 0 to 35
        for (int i = 0; i <= 35; i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (item != null && item.getType() != Material.AIR) {
                if (item.hasItemMeta()) {
                    ItemMeta meta = item.getItemMeta();
                    if (meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                        player.getInventory().setItem(i, null);
                        found = true;
                    }
                }
            }
        }

        // Scan player's cursor item
        ItemStack cursorItem = player.getItemOnCursor();
        if (cursorItem != null && cursorItem.getType() != Material.AIR) {
            if (cursorItem.hasItemMeta()) {
                ItemMeta meta = cursorItem.getItemMeta();
                if (meta.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                    player.setItemOnCursor(null);
                    found = true;
                }
            }
        }

        if (found) {
            player.updateInventory();
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        scanAndDestroyGuiItems(event.getPlayer());
    }

    @EventHandler
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        ItemStack item = event.getItemDrop().getItemStack();
        NamespacedKey key = new NamespacedKey(plugin, "gui_item");
        if (item != null && item.getType() != Material.AIR) {
            if (item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                event.getItemDrop().remove();
                event.setCancelled(true);
                scanAndDestroyGuiItems(event.getPlayer());
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        scanAndDestroyGuiItems(player);

        ItemStack oldCursor = event.getOldCursor();
        NamespacedKey key = new NamespacedKey(plugin, "gui_item");
        if (oldCursor != null && oldCursor.getType() != Material.AIR) {
            if (oldCursor.hasItemMeta() && oldCursor.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                event.setCancelled(true);
                scanAndDestroyGuiItems(player);
            }
        }
    }
}
