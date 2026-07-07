package com.ezcoinflip.manager;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.object.CoinFlipBet;
import com.ezcoinflip.util.VaultUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core manager: holds all active bets and handles bet logic.
 *
 * CF logic fix:
 *  - activeBets operations are synchronized to prevent race conditions
 *    (two players clicking the same bet simultaneously).
 *  - executeCoinFlip uses an atomic remove: if removeBet returns false
 *    the bet was already taken, so we abort and refund the joiner.
 */
public class CoinFlipManager {

    public record PlayerStats(long wins, long losses, double profit, double totalLosses, double totalGambled) {
        // Mutable update helpers
        public PlayerStats addWin(double betAmount) {
            return new PlayerStats(wins + 1, losses, profit + (betAmount * 1), totalLosses, totalGambled + betAmount);
        }
        public PlayerStats addLoss(double betAmount) {
            return new PlayerStats(wins, losses + 1, profit - betAmount, totalLosses + betAmount, totalGambled + betAmount);
        }
    }

    private final EzCoinFlip plugin;

    // UUID of bet owner → CoinFlipBet  (LinkedHashMap preserves insertion order for GUI)
    private final Map<UUID, CoinFlipBet> activeBets = Collections.synchronizedMap(new LinkedHashMap<>());

    // Players who toggled off broadcast
    private final Set<UUID> broadcastToggled = ConcurrentHashMap.newKeySet();

    // Player statistics tracking
    private final Map<UUID, PlayerStats> playerStats = new ConcurrentHashMap<>();

    private final SecureOutcomeService secureOutcomeService;

    public CoinFlipManager(EzCoinFlip plugin) {
        this.plugin = plugin;
        this.secureOutcomeService = new SecureOutcomeService();
    }

    public SecureOutcomeService getSecureOutcomeService() {
        return secureOutcomeService;
    }

    // ─── Bet Management ───────────────────────────────────────────────────────

    public boolean hasBet(UUID uuid) {
        return activeBets.containsKey(uuid);
    }

    public CoinFlipBet getBet(UUID uuid) {
        return activeBets.get(uuid);
    }

    public void addBet(CoinFlipBet bet) {
        activeBets.put(bet.getOwnerUUID(), bet);
    }

    public void removeBet(UUID uuid) {
        activeBets.remove(uuid);
    }

    /**
     * Atomically removes a bet only if it still exists.
     * @return the removed bet, or null if it was already taken
     */
    public synchronized CoinFlipBet takeAndRemoveBet(UUID ownerUUID) {
        return activeBets.remove(ownerUUID);
    }

    public Map<UUID, CoinFlipBet> getActiveBets() {
        return Collections.unmodifiableMap(activeBets);
    }

    public List<CoinFlipBet> getBetList() {
        synchronized (activeBets) {
            return new ArrayList<>(activeBets.values());
        }
    }

    /**
     * Refund all active bets — called on plugin disable (cleanup fix).
     * Uses OfflinePlayer so it works even if the server is shutting down mid-session.
     */
    public void shutdown() {
        synchronized (activeBets) {
            for (CoinFlipBet bet : activeBets.values()) {
                if (VaultUtil.isAvailable()) {
                    VaultUtil.depositOffline(
                        Bukkit.getOfflinePlayer(bet.getOwnerUUID()),
                        bet.getAmount()
                    );
                }
            }
            activeBets.clear();
        }
        broadcastToggled.clear();
        playerStats.clear();
    }

    // ─── Broadcast Toggle ─────────────────────────────────────────────────────

    public boolean hasBroadcastToggled(UUID uuid) {
        return broadcastToggled.contains(uuid);
    }

    /**
     * @return true if broadcasts are now disabled, false if now enabled
     */
    public boolean toggleBroadcast(UUID uuid) {
        if (broadcastToggled.contains(uuid)) {
            broadcastToggled.remove(uuid);
            return false;
        } else {
            broadcastToggled.add(uuid);
            return true;
        }
    }

    public PlayerStats getStats(UUID uuid) {
        return playerStats.computeIfAbsent(uuid, k -> new PlayerStats(0, 0, 0.0, 0.0, 0.0));
    }

    // ─── Money Formatting ─────────────────────────────────────────────────────

    public String formatMoney(double amount) {
        if (amount < 0) return "-" + formatMoney(-amount);

        String k      = plugin.getConfig().getString("format-money.k", "K");
        String m      = plugin.getConfig().getString("format-money.m", "M");
        String b      = plugin.getConfig().getString("format-money.b", "B");
        String t      = plugin.getConfig().getString("format-money.t", "T");
        boolean show2 = plugin.getConfig().getBoolean("format-money.show-2-0", false);

        if (amount >= 1_000_000_000_000.0) return fmt(amount / 1_000_000_000_000.0, t, show2);
        if (amount >= 1_000_000_000.0)     return fmt(amount / 1_000_000_000.0,     b, show2);
        if (amount >= 1_000_000.0)         return fmt(amount / 1_000_000.0,         m, show2);
        if (amount >= 1_000.0)             return fmt(amount / 1_000.0,             k, show2);

        // Sub-1000: show decimals only if show-2-0 is true and value has them
        if (show2) return String.format("%.2f", amount);
        // Strip trailing .0 for whole numbers
        long lv = (long) amount;
        return (amount == lv) ? String.valueOf(lv) : String.format("%.2f", amount);
    }

    private String fmt(double value, String suffix, boolean show2) {
        if (show2) return String.format("%.2f", value) + suffix;
        long lv = (long) value;
        // Show one decimal if the truncated value would lose significant info
        double remainder = value - lv;
        if (remainder >= 0.1) return String.format("%.1f", value) + suffix;
        return lv + suffix;
    }

    // ─── Execute CoinFlip ─────────────────────────────────────────────────────

    /**
     * Called when a joiner clicks on a bet in the GUI.
     *
     * CF logic fix: uses takeAndRemoveBet() so only one joiner can ever
     * claim a bet — if two players click simultaneously, the second gets
     * a "betnotfound" message and is never charged.
     */
    public void executeCoinFlip(Player joiner, UUID betOwnerUUID) {
        // Atomically claim the bet — returns null if already taken
        CoinFlipBet bet = takeAndRemoveBet(betOwnerUUID);
        if (bet == null) {
            plugin.getMessageManager().send(joiner, "betnotfound", new HashMap<>());
            plugin.getSoundManager().play(joiner, "error");
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Player owner = Bukkit.getPlayer(bet.getOwnerUUID());

            // Owner must still be online
            if (owner == null || !owner.isOnline()) {
                // Refund the owner's bet amount via Vault offline player support
                if (VaultUtil.isAvailable()) {
                    VaultUtil.depositOffline(Bukkit.getOfflinePlayer(bet.getOwnerUUID()), bet.getAmount());
                }
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.getMessageManager().send(joiner, "playeroffline", new HashMap<>());
                    plugin.getSoundManager().play(joiner, "error");
                });
                return;
            }

            double amount = bet.getAmount();
            double multi  = plugin.getConfig().getDouble("settings.multi", 1.0);

            // Check joiner balance before charging
            if (!VaultUtil.has(joiner, amount)) {
                // Bet was already removed — put it back so it stays available
                activeBets.put(bet.getOwnerUUID(), bet);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.getMessageManager().send(joiner, "notenoughmoney", new HashMap<>());
                    plugin.getSoundManager().play(joiner, "error");
                });
                return;
            }

            // Charge joiner
            VaultUtil.withdraw(joiner, amount);

            Bukkit.getScheduler().runTask(plugin, () -> {
                // Pick winner using SecureOutcomeService with HMAC-SHA-256
                UUID gameId = UUID.randomUUID();
                long nonce = secureOutcomeService.getNextNonce();
                CoinFlipRandomContext context = new CoinFlipRandomContext(
                    gameId,
                    bet.getOwnerUUID(),
                    joiner.getUniqueId(),
                    amount,
                    nonce
                );
                CoinFlipOutcome outcome = secureOutcomeService.generateOutcome(context);
                boolean ownerWins = outcome.winnerUUID().equals(bet.getOwnerUUID());
                Player winner = ownerWins ? owner  : joiner;
                Player loser  = ownerWins ? joiner : owner;

                plugin.getLogger().info("[CoinFlip] Game executed: " +
                    "Game ID: " + gameId + ", " +
                    "Owner: " + owner.getName() + " (" + bet.getOwnerUUID() + "), " +
                    "Joiner: " + joiner.getName() + " (" + joiner.getUniqueId() + "), " +
                    "Amount: " + amount + ", " +
                    "Nonce: " + nonce + ", " +
                    "Winner: " + winner.getName() + " (Owner wins: " + ownerWins + ")");

                // Prize = full pool (both sides) × multi multiplier
                double prize = amount * 2.0 * multi;

                // Capture UUIDs and names before the async gap
                UUID winnerUUID = winner.getUniqueId();
                UUID loserUUID  = loser.getUniqueId();
                String winnerName = winner.getName();
                String loserName  = loser.getName();

                // Start animation; payout happens in the callback after animation ends
                plugin.getAnimationManager().startAnimation(owner, joiner, winner, prize, () -> {
                    Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                        // Offline fix: use OfflinePlayer for deposit so it works even if they disconnected
                        if (VaultUtil.isAvailable()) {
                            OfflinePlayer offlineWinner = Bukkit.getOfflinePlayer(winnerUUID);
                            VaultUtil.depositOffline(offlineWinner, prize);
                        }

                        Bukkit.getScheduler().runTask(plugin, () -> {
                            String formattedPrize = formatMoney(prize);
                            String formattedAmt   = formatMoney(amount);

                            Player onlineWinner = Bukkit.getPlayer(winnerUUID);
                            Player onlineLoser  = Bukkit.getPlayer(loserUUID);

                            // Update statistics
                            playerStats.put(winnerUUID, getStats(winnerUUID).addWin(amount));
                            playerStats.put(loserUUID,  getStats(loserUUID).addLoss(amount));

                            if (onlineWinner != null) {
                                Map<String, String> receivePh = new HashMap<>();
                                receivePh.put("%amount%", formattedPrize);
                                plugin.getMessageManager().send(onlineWinner, "receivedmoney", receivePh);
                            }

                            if (onlineLoser != null) {
                                Map<String, String> losePh = new HashMap<>();
                                losePh.put("%amount%", formattedAmt);
                                plugin.getMessageManager().send(onlineLoser, "lostmoney", losePh);
                            }
                        });
                    });
                });
            });
        });
    }

    // ─── Random Bet Selection ─────────────────────────────────────────────────

    /**
     * Finds a random active bet that:
     *  - is NOT owned by the given player (joinerUUID)
     *  - has an amount the joiner can afford (amount <= balance)
     *
     * @param joinerUUID UUID of the player wanting to join a random bet
     * @param balance    current balance of the joiner
     * @return a qualifying CoinFlipBet, or null if none found
     */
    public CoinFlipBet getRandomAffordableBet(UUID joinerUUID, double balance) {
        List<CoinFlipBet> eligible;
        synchronized (activeBets) {
            eligible = new ArrayList<>();
            for (CoinFlipBet bet : activeBets.values()) {
                if (!bet.getOwnerUUID().equals(joinerUUID) && bet.getAmount() <= balance) {
                    eligible.add(bet);
                }
            }
        }
        if (eligible.isEmpty()) return null;
        return eligible.get(new java.security.SecureRandom().nextInt(eligible.size()));
    }
}
