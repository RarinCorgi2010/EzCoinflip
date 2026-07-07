package com.ezcoinflip.manager;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.util.ColorUtil;
import com.ezcoinflip.util.SchedulerUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles the winner animation GUI (animation.yml).
 *
 * Fix: AtomicBoolean `finished` prevents finishAnimation from being called
 * twice (once from tickLogic when cycles complete, once from the fallback runLater).
 * This was the root cause of the "freeze/stutter" at the end of the animation.
 */
public class AnimationManager {

    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    private final EzCoinFlip plugin;
    private final NamespacedKey guiItemKey;

    private final Set<UUID> inAnimation = Collections.synchronizedSet(new HashSet<>());
    private final Map<UUID, SchedulerUtil.TaskHandle> activeTasks = Collections.synchronizedMap(new HashMap<>());
    private final Set<String> animationTitles = Collections.synchronizedSet(new HashSet<>());
    private int runningCount = 0;

    // 10 cycles × 4 ticks each = 40 ticks = 2 seconds
    private static final int DEFAULT_TOTAL_CYCLES  = 10;
    // Fixed interval: 4 ticks = 0.2s per frame switch
    private static final int DEFAULT_FRAME_TICKS   = 4;
    private static final int DEFAULT_MAX_CONCURRENT = 5;

    public AnimationManager(EzCoinFlip plugin) {
        this.plugin = plugin;
        this.guiItemKey = new NamespacedKey(plugin, "gui_item");
    }

    public boolean isInAnimation(UUID uuid) { return inAnimation.contains(uuid); }
    public void removeFromAnimation(UUID uuid) { inAnimation.remove(uuid); }
    public boolean isAnimationTitle(String title) { return animationTitles.contains(title); }

    public void cancelAll() {
        synchronized (activeTasks) {
            for (SchedulerUtil.TaskHandle h : activeTasks.values()) {
                try { h.cancel(); } catch (Exception ignored) {}
            }
            activeTasks.clear();
        }
        inAnimation.clear();
        animationTitles.clear();
        runningCount = 0;
    }

    public boolean startAnimation(Player owner, Player joiner, Player winner, double prize, Runnable onFinish) {
        FileConfiguration cfg = plugin.getAnimationConfig();

        int maxConcurrent = cfg.getInt("max-concurrent", DEFAULT_MAX_CONCURRENT);
        if (runningCount >= maxConcurrent) {
            plugin.getLogger().info("[AnimationManager] Max concurrent animations reached, skipping.");
            SchedulerUtil.runGlobalSync(plugin, onFinish::run);
            return false;
        }

        int rows        = cfg.getInt("rows", 3);
        String title    = ColorUtil.color(cfg.getString("title", "ᴛʜᴇ ᴡɪɴɴᴇʀ ɪs..."));
        // Register this title for event tracking
        animationTitles.add(title);
        // Fixed interval: 4 ticks = 0.2s per frame (config key kept for backward compat but ignored)
        int frameTicks  = DEFAULT_FRAME_TICKS;
        // 10 cycles × 4 ticks = 40 ticks = exactly 2 seconds
        int totalCycles = cfg.getInt("speed.total-cycles", DEFAULT_TOTAL_CYCLES);
        int invSize     = rows * 9;
        int centerSlot  = Math.min(cfg.getInt("animationitem.slot", 13), invSize - 1);

        Player loser    = winner.getUniqueId().equals(owner.getUniqueId()) ? joiner : owner;
        UUID winnerUUID = winner.getUniqueId();
        UUID loserUUID  = loser.getUniqueId();

        // Pre-build frames once using Owner and Joiner to decouple visual starting frame from outcome
        ItemStack filler1    = buildFiller(cfg, "switch-player1");
        ItemStack filler2    = buildFiller(cfg, "switch-player2");
        ItemStack headOwner  = buildAnimHead(cfg, owner);
        ItemStack headJoiner = buildAnimHead(cfg, joiner);
        
        boolean ownerFirst   = RANDOM.nextBoolean();
        ItemStack[] frame1   = buildFrame(invSize, centerSlot, filler1, ownerFirst ? headOwner : headJoiner);
        ItemStack[] frame2   = buildFrame(invSize, centerSlot, filler2, ownerFirst ? headJoiner : headOwner);

        Inventory inv = Bukkit.createInventory(null, invSize, title);

        runningCount++;

        // AtomicBoolean prevents finishAnimation from running more than once
        AtomicBoolean finished = new AtomicBoolean(false);

        SchedulerUtil.runGlobalSync(plugin, () -> {
            boolean winnerOpened = false;
            boolean loserOpened = false;
            
            if (winner.isOnline()) { 
                winner.openInventory(inv); 
                inAnimation.add(winnerUUID);
                winnerOpened = true;
                plugin.getLogger().info("[AnimationManager] Opened animation GUI for winner: " + winner.getName());
            }
            if (loser.isOnline())  { 
                loser.openInventory(inv);  
                inAnimation.add(loserUUID);
                loserOpened = true;
                plugin.getLogger().info("[AnimationManager] Opened animation GUI for loser: " + loser.getName());
            }
            
            if (!winnerOpened && !loserOpened) {
                plugin.getLogger().warning("[AnimationManager] Both players offline, skipping animation");
                // Run finish immediately if both offline
                if (!finished.getAndSet(true)) {
                    runningCount = Math.max(0, runningCount - 1);
                    onFinish.run();
                }
            }
        });

        final int[] cycle = {0};

        Runnable[] tickLogic = new Runnable[1];
        tickLogic[0] = () -> {
            // Both offline — abort cleanly
            if (!winner.isOnline() && !loser.isOnline()) {
                if (!finished.getAndSet(true)) {
                    plugin.getLogger().info("[AnimationManager] Both players went offline during animation");
                    inAnimation.remove(winnerUUID);
                    inAnimation.remove(loserUUID);
                    runningCount = Math.max(0, runningCount - 1);
                    // Still run the payout callback even if animation was interrupted
                    onFinish.run();
                }
                return;
            }

            // Alternate frames: even cycles → player1 filler + winner head, odd → player2 filler + loser head
            ItemStack[] frame = (cycle[0] % 2 == 0) ? frame1 : frame2;
            for (int i = 0; i < invSize; i++) inv.setItem(i, frame[i]);

            if (winner.isOnline()) plugin.getSoundManager().play(winner, "spin");
            if (loser.isOnline())  plugin.getSoundManager().play(loser,  "spin");

            cycle[0]++;

            if (cycle[0] < totalCycles) {
                // Fixed 0.2s (4 ticks) per frame — smooth and predictable
                SchedulerUtil.runLater(plugin, tickLogic[0], frameTicks);
            } else {
                // All cycles done — reveal winner immediately (guarded by AtomicBoolean)
                if (!finished.getAndSet(true)) {
                    plugin.getLogger().info("[AnimationManager] Animation cycles completed, showing winner");
                    // Show winner result immediately without delay
                    showWinnerResultAndFinish(inv, cfg, winner, loser, invSize, centerSlot,
                        winnerUUID, loserUUID, onFinish);
                }
            }
        };

        // Start first frame immediately (1 tick delay to let inventory open)
        SchedulerUtil.runLater(plugin, tickLogic[0], 1L);

        // Fallback safety net: totalCycles × 4 ticks + generous buffer
        long maxDuration = (long) totalCycles * frameTicks + 60L;
        SchedulerUtil.runLater(plugin, () -> {
            if (!finished.getAndSet(true)) {
                plugin.getLogger().warning("[AnimationManager] Fallback finish triggered for " + winner.getName());
                showWinnerResultAndFinish(inv, cfg, winner, loser, invSize, centerSlot,
                    winnerUUID, loserUUID, onFinish);
            }
        }, maxDuration);

        return true;
    }

    private void showWinnerResultAndFinish(Inventory inv, FileConfiguration cfg,
                                            Player winner, Player loser,
                                            int invSize, int centerSlot,
                                            UUID winnerUUID, UUID loserUUID,
                                            Runnable onFinish) {
        plugin.getLogger().info("[AnimationManager] Showing winner result for: " + winner.getName());
        
        // Build winner-result title
        String winnerResultTitle = ColorUtil.color(
            cfg.getString("winneritem.name", "&a&lWINNER: %name%").replace("%name%", winner.getName())
        );
        
        animationTitles.add(winnerResultTitle);

        // Create winner result inventory
        Inventory resultInv = Bukkit.createInventory(null, invSize, winnerResultTitle);
        showWinnerResult(resultInv, cfg, winner, invSize, centerSlot);

        if (winner.isOnline()) {
            winner.openInventory(resultInv);
            plugin.getSoundManager().play(winner, "final");
        }
        if (loser.isOnline()) {
            loser.openInventory(resultInv);
            plugin.getSoundManager().play(loser, "final");
        }

        // Close after 0.5s and run payout
        SchedulerUtil.runLater(plugin, () -> {
            if (winner.isOnline()) {
                winner.closeInventory();
                inAnimation.remove(winnerUUID);
            }
            if (loser.isOnline()) {
                loser.closeInventory();
                inAnimation.remove(loserUUID);
            }
            animationTitles.remove(winnerResultTitle);
            runningCount = Math.max(0, runningCount - 1);
            plugin.getLogger().info("[AnimationManager] Animation completed, running payout");
            onFinish.run();
        }, 10L);
    }

    private void finishAnimation(Inventory inv, FileConfiguration cfg,
                                  Player winner, Player loser,
                                  int invSize, int centerSlot,
                                  UUID winnerUUID, UUID loserUUID,
                                  Runnable onFinish) {
        // Legacy method - redirects to new implementation
        showWinnerResultAndFinish(inv, cfg, winner, loser, invSize, centerSlot,
            winnerUUID, loserUUID, onFinish);
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private ItemStack[] buildFrame(int invSize, int centerSlot, ItemStack filler, ItemStack head) {
        ItemStack[] frame = new ItemStack[invSize];
        for (int i = 0; i < invSize; i++) {
            frame[i] = (i == centerSlot) ? head.clone() : filler.clone();
        }
        return frame;
    }

    private void closeIfInAnimation(Player player) {
        if (!player.isOnline()) { inAnimation.remove(player.getUniqueId()); return; }
        if (inAnimation.remove(player.getUniqueId())) player.closeInventory();
    }

    private void showWinnerResult(Inventory inv, FileConfiguration cfg,
                                   Player winner, int invSize, int centerSlot) {
        // Fill background with lime green glass (winner color)
        String fillerTypeName = cfg.getString("winneritem.type", "LIME_STAINED_GLASS_PANE");
        Material fillerMat;
        try { fillerMat = Material.valueOf(fillerTypeName); }
        catch (IllegalArgumentException e) { fillerMat = Material.LIME_STAINED_GLASS_PANE; }

        ItemStack winFiller = new ItemStack(fillerMat);
        ItemMeta fillerMeta = winFiller.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.setDisplayName(" ");
            fillerMeta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
            winFiller.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < invSize; i++) {
            if (i != centerSlot) inv.setItem(i, winFiller.clone());
        }

        // Center slot: winner's skull with name
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta skullMeta = (SkullMeta) skull.getItemMeta();
        if (skullMeta != null) {
            skullMeta.setOwningPlayer(Bukkit.getOfflinePlayer(winner.getUniqueId()));
            String headName = cfg.getString("winneritem.name", "&a&lWINNER: %name%")
                .replace("%name%", winner.getName());
            skullMeta.setDisplayName(ColorUtil.color(headName));
            skullMeta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
            skull.setItemMeta(skullMeta);
        }
        inv.setItem(centerSlot, skull);
    }

    private ItemStack buildAnimHead(FileConfiguration cfg, Player player) {
        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta == null) return skull;
        meta.setOwningPlayer(Bukkit.getOfflinePlayer(player.getUniqueId()));
        meta.setDisplayName(ColorUtil.color(
            cfg.getString("animationitem.name", "&f%name%").replace("%name%", player.getName())
        ));
        meta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
        skull.setItemMeta(meta);
        return skull;
    }

    private ItemStack buildFiller(FileConfiguration cfg, String key) {
        String typeName = cfg.getString(key + ".filler.type", "GRAY_STAINED_GLASS_PANE");
        String name     = cfg.getString(key + ".filler.name", " ");

        Material mat;
        try { mat = Material.valueOf(typeName); }
        catch (IllegalArgumentException e) { mat = Material.GRAY_STAINED_GLASS_PANE; }

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtil.color(name.isEmpty() ? " " : name));
            meta.getPersistentDataContainer().set(guiItemKey, PersistentDataType.BYTE, (byte) 1);
            item.setItemMeta(meta);
        }
        return item;
    }
}
