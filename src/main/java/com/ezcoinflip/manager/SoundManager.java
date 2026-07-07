package com.ezcoinflip.manager;

import com.ezcoinflip.EzCoinFlip;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/**
 * Plays sounds defined in sounds.yml.
 */
public class SoundManager {

    private final EzCoinFlip plugin;

    public SoundManager(EzCoinFlip plugin) {
        this.plugin = plugin;
    }

    public void play(Player player, String key) {
        FileConfiguration cfg = plugin.getSoundsConfig();
        String path = "sounds." + key;
        if (!cfg.getBoolean(path + ".enabled", false)) return;
        String soundName = cfg.getString(path + ".sound", "");
        float volume = (float) cfg.getDouble(path + ".volume", 1.0);
        float pitch  = (float) cfg.getDouble(path + ".pitch", 1.0);
        try {
            Sound sound = Sound.valueOf(soundName);
            player.playSound(player.getLocation(), sound, volume, pitch);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid sound '" + soundName + "' for key: " + key);
        }
    }
}
