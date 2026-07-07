package com.ezcoinflip.command;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.object.CoinFlipBet;
import com.ezcoinflip.util.VaultUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

/**
 * Handles /coinflip and /cf commands.
 *
 * Subcommands:
 *   /cf                → open GUI
 *   /cf <amount>       → create a bet
 *   /cf random         → join a random affordable bet
 *   /cf cancel         → cancel own bet
 *   /cf toggle         → toggle broadcast
 *   /cf reload         → reload configs (op only)
 */
public class CoinFlipCommand implements CommandExecutor, TabCompleter {

    private final EzCoinFlip plugin;

    public CoinFlipCommand(EzCoinFlip plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("This command can only be used by players.");
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("ezcoinflip.use")) {
            player.sendMessage("§cYou don't have permission to use this command.");
            return true;
        }

        // No args → open GUI
        if (args.length == 0) {
            plugin.getGuiManager().openMainGui(player);
            plugin.getSoundManager().play(player, "ui_click");
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "cancel":
                handleCancel(player);
                break;

            case "toggle":
                handleToggle(player);
                break;

            case "reload":
                handleReload(player);
                break;

            case "random":
                handleRandom(player);
                break;

            default:
                handleCreateBet(player, args[0]);
                break;
        }

        return true;
    }

    // ─── /cf cancel ───────────────────────────────────────────────────────────

    private void handleCancel(Player player) {
        if (!plugin.getCoinFlipManager().hasBet(player.getUniqueId())) {
            plugin.getMessageManager().send(player, "notinbet", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        CoinFlipBet bet = plugin.getCoinFlipManager().getBet(player.getUniqueId());
        // Refund
        VaultUtil.deposit(player, bet.getAmount());
        plugin.getCoinFlipManager().removeBet(player.getUniqueId());

        plugin.getMessageManager().send(player, "canceled", new HashMap<>());
        plugin.getSoundManager().play(player, "ui_click");
    }

    // ─── /cf toggle ───────────────────────────────────────────────────────────

    private void handleToggle(Player player) {
        boolean nowDisabled = plugin.getCoinFlipManager().toggleBroadcast(player.getUniqueId());
        // toggle-on = broadcasts disabled, toggle-off = broadcasts enabled
        String key = nowDisabled ? "toggle-on" : "toggle-off";
        plugin.getMessageManager().send(player, key, new HashMap<>());
        plugin.getSoundManager().play(player, "ui_click");
    }

    // ─── /cf reload ───────────────────────────────────────────────────────────

    private void handleReload(Player player) {
        if (!player.hasPermission("ezcoinflip.reload")) {
            player.sendMessage("§cYou don't have permission to reload.");
            return;
        }
        plugin.reloadAllConfigs();
        plugin.getMessageManager().send(player, "reloadsuccess", new HashMap<>());
        plugin.getSoundManager().play(player, "ui_click");
    }

    // ─── /cf random ───────────────────────────────────────────────────────────

    /**
     * Joins a random bet whose amount is <= the player's current balance.
     * The player must NOT be the owner of the selected bet.
     */
    private void handleRandom(Player player) {
        double balance = VaultUtil.getBalance(player);

        com.ezcoinflip.object.CoinFlipBet randomBet =
                plugin.getCoinFlipManager().getRandomAffordableBet(player.getUniqueId(), balance);

        if (randomBet == null) {
            // Distinguish: no bets at all vs. no affordable bets
            boolean anyBets = plugin.getCoinFlipManager().getBetList().stream()
                    .anyMatch(b -> !b.getOwnerUUID().equals(player.getUniqueId()));
            String key = anyBets ? "randomnoaffordable" : "randomnobets";
            plugin.getMessageManager().send(player, key, new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Broadcast fight announcement before executing
        Map<String, String> fightPh = new HashMap<>();
        fightPh.put("%player1%", randomBet.getOwnerName());
        fightPh.put("%player2%", player.getName());
        plugin.getMessageManager().broadcast("fight", fightPh);

        plugin.getCoinFlipManager().executeCoinFlip(player, randomBet.getOwnerUUID());
        plugin.getSoundManager().play(player, "ui_click");
    }

    // ─── /cf <amount> ─────────────────────────────────────────────────────────

    private void handleCreateBet(Player player, String amountStr) {
        double amount;
        try {
            amount = parseMoney(amountStr);
        } catch (NumberFormatException e) {
            plugin.getMessageManager().send(player, "usage", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Reject non-positive or non-finite values
        if (!Double.isFinite(amount) || amount <= 0) {
            plugin.getMessageManager().send(player, "usage", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        double min = plugin.getConfig().getDouble("settings.minamount", 1);
        // Use getLong for maxamount to avoid double precision loss on large values
        double max = plugin.getConfig().getLong("settings.maxamount", Long.MAX_VALUE);

        // Min check
        if (amount < min) {
            Map<String, String> ph = new HashMap<>();
            ph.put("%min-amount%", plugin.getCoinFlipManager().formatMoney(min));
            plugin.getMessageManager().send(player, "notenoughentermoney", ph);
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Max check
        if (amount > max) {
            Map<String, String> ph = new HashMap<>();
            ph.put("%max-amount%", plugin.getCoinFlipManager().formatMoney(max));
            plugin.getMessageManager().send(player, "toomuchentermoney", ph);
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Already in bet
        if (plugin.getCoinFlipManager().hasBet(player.getUniqueId())) {
            plugin.getMessageManager().send(player, "alreadyinbet", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Balance check
        if (!VaultUtil.has(player, amount)) {
            plugin.getMessageManager().send(player, "notenoughmoney", new HashMap<>());
            plugin.getSoundManager().play(player, "error");
            return;
        }

        // Deduct and create bet
        VaultUtil.withdraw(player, amount);
        CoinFlipBet bet = new CoinFlipBet(player.getUniqueId(), player.getName(), amount);
        plugin.getCoinFlipManager().addBet(bet);

        // Confirm to player
        Map<String, String> ph = new HashMap<>();
        ph.put("%amount%", plugin.getCoinFlipManager().formatMoney(amount));
        plugin.getMessageManager().send(player, "entered", ph);
        plugin.getSoundManager().play(player, "ui_click");

        // Broadcast to all
        Map<String, String> bph = new HashMap<>();
        bph.put("%player%", player.getName());
        bph.put("%amount%", plugin.getCoinFlipManager().formatMoney(amount));
        plugin.getMessageManager().broadcast("broadcast", bph);
    }

    // ─── Tab Completion ───────────────────────────────────────────────────────

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(Arrays.asList("cancel", "toggle", "reload", "random"));
            List<String> result = new ArrayList<>();
            for (String opt : options) {
                if (opt.startsWith(args[0].toLowerCase())) result.add(opt);
            }
            return result;
        }
        return Collections.emptyList();
    }

    // ─── Money Parser ─────────────────────────────────────────────────────────

    /**
     * Parses shorthand money strings like 100k, 1.5m, 2b, 3t.
     * Suffixes are read from config to match formatMoney output.
     * Throws NumberFormatException if the input is invalid.
     */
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
}
