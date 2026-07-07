package com.ezcoinflip.util;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * Vault economy hook.
 */
public class VaultUtil {

    private static Economy economy = null;

    /**
     * Attempts to hook into Vault's Economy service.
     * @return true if successful
     */
    public static boolean setup() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return false;
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        economy = rsp.getProvider();
        return economy != null;
    }

    public static boolean isAvailable() {
        return economy != null;
    }

    public static double getBalance(Player player) {
        return economy.getBalance(player);
    }

    public static void deposit(Player player, double amount) {
        economy.depositPlayer(player, amount);
    }

    /** Deposit to an offline player — Vault supports this via OfflinePlayer. */
    public static void depositOffline(OfflinePlayer player, double amount) {
        economy.depositPlayer(player, amount);
    }

    public static void withdraw(Player player, double amount) {
        economy.withdrawPlayer(player, amount);
    }

    public static boolean has(Player player, double amount) {
        return economy.has(player, amount);
    }
}
