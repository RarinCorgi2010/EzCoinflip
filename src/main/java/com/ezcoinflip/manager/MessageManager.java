package com.ezcoinflip.manager;

import com.ezcoinflip.EzCoinFlip;
import com.ezcoinflip.util.ColorUtil;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

/**
 * Handles sending messages from messages.yml with placeholder support.
 */
public class MessageManager {

    private final EzCoinFlip plugin;

    public MessageManager(EzCoinFlip plugin) {
        this.plugin = plugin;
    }

    /**
     * Send a message key to a single player with placeholder replacements.
     */
    public void send(Player player, String key, Map<String, String> placeholders) {
        FileConfiguration cfg = plugin.getMessagesConfig();
        String base = "messages." + key + ".module";

        // Chat
        if (cfg.getBoolean(base + ".chat.enabled", false)) {
            List<String> lines = cfg.getStringList(base + ".chat.message");
            for (String line : lines) {
                player.sendMessage(ColorUtil.color(applyPlaceholders(line, placeholders)));
            }
        }

        // ActionBar
        if (cfg.getBoolean(base + ".actionbar.enabled", false)) {
            List<String> lines = cfg.getStringList(base + ".actionbar.message");
            if (!lines.isEmpty()) {
                String msg = ColorUtil.color(applyPlaceholders(lines.get(0), placeholders));
                player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(msg));
            }
        }

        // Title + Subtitle
        boolean titleEnabled    = cfg.getBoolean(base + ".title.enabled", false);
        boolean subtitleEnabled = cfg.getBoolean(base + ".subtitle.enabled", false);
        if (titleEnabled || subtitleEnabled) {
            String title    = "";
            String subtitle = "";
            if (titleEnabled) {
                List<String> tLines = cfg.getStringList(base + ".title.message");
                if (!tLines.isEmpty()) title = ColorUtil.color(applyPlaceholders(tLines.get(0), placeholders));
            }
            if (subtitleEnabled) {
                List<String> sLines = cfg.getStringList(base + ".subtitle.message");
                if (!sLines.isEmpty()) subtitle = ColorUtil.color(applyPlaceholders(sLines.get(0), placeholders));
            }
            player.sendTitle(title, subtitle, 10, 70, 20);
        }
    }

    /**
     * Broadcast a message key to all players (respects toggle).
     */
    public void broadcast(String key, Map<String, String> placeholders) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            // Skip players who toggled off broadcasts
            if (plugin.getCoinFlipManager().hasBroadcastToggled(p.getUniqueId())) continue;
            send(p, key, placeholders);
        }
    }

    private String applyPlaceholders(String text, Map<String, String> placeholders) {
        if (text == null) return "";
        // Inject prefix first so other placeholders can reference it if needed
        String prefix = ColorUtil.color(plugin.getConfig().getString("prefix", "&#00f986&lCOINFLIP &7»"));
        text = text.replace("%prefix%", prefix);
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                text = text.replace(entry.getKey(), entry.getValue());
            }
        }
        return text;
    }
}
