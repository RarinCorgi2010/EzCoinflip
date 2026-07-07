package com.ezcoinflip;

import com.ezcoinflip.command.CoinFlipCommand;
import com.ezcoinflip.listener.CoinFlipListener;
import com.ezcoinflip.manager.*;
import com.ezcoinflip.util.SchedulerUtil;
import com.ezcoinflip.util.VaultUtil;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * EzCoinFlip - Main plugin class.
 * Initializes all managers, loads configs, registers commands and listeners.
 */
public class EzCoinFlip extends JavaPlugin {

    // ─── Managers ─────────────────────────────────────────────────────────────
    private CoinFlipManager coinFlipManager;
    private GuiManager      guiManager;
    private SoundManager    soundManager;
    private MessageManager  messageManager;
    private AnimationManager animationManager;

    // ─── Custom Configs ───────────────────────────────────────────────────────
    private FileConfiguration messagesConfig;
    private FileConfiguration soundsConfig;
    private FileConfiguration animationConfig;
    private FileConfiguration mainConfig;

    @Override
    public void onEnable() {
        // Save default configs
        saveDefaultConfig();
        saveResource("sounds.yml",    false);
        saveResource("animation.yml", false);

        // Extract bundled language files into languages/ folder
        extractLanguageFile("en");
        extractLanguageFile("vi");
        extractLanguageFile("en_main");
        extractLanguageFile("vi_main");

        // Load all configs
        loadAllConfigs();

        // Hook Vault
        if (getConfig().getBoolean("money-provider.vault", true)) {
            if (!VaultUtil.setup()) {
                getLogger().warning("Vault not found or no economy plugin detected! Economy features disabled.");
            } else {
                getLogger().info("Vault hooked successfully.");
            }
        }

        // Init managers
        coinFlipManager  = new CoinFlipManager(this);
        guiManager       = new GuiManager(this);
        soundManager     = new SoundManager(this);
        messageManager   = new MessageManager(this);
        animationManager = new AnimationManager(this);

        // Register command
        CoinFlipCommand cmd = new CoinFlipCommand(this);
        getCommand("coinflip").setExecutor(cmd);
        getCommand("coinflip").setTabCompleter(cmd);

        // Register listener
        getServer().getPluginManager().registerEvents(new CoinFlipListener(this), this);

        getLogger().info("EzCoinFlip v" + getDescription().getVersion() + " enabled."
            + (SchedulerUtil.isFolia() ? " [Folia mode]" : " [Bukkit/Paper mode]"));
    }

    @Override
    public void onDisable() {
        // Cleanup fix: cancel all running animations and refund all pending bets
        if (animationManager != null) animationManager.cancelAll();
        if (coinFlipManager  != null) coinFlipManager.shutdown();
        getLogger().info("EzCoinFlip disabled.");
    }

    // ─── Config Loading ───────────────────────────────────────────────────────

    private void loadAllConfigs() {
        reloadConfig();
        messagesConfig  = loadLanguageConfig();
        mainConfig      = loadLanguageMainConfig();
        soundsConfig    = loadConfig("sounds.yml");
        animationConfig = loadConfig("animation.yml");
    }

    public void reloadAllConfigs() {
        loadAllConfigs();
    }

    private FileConfiguration loadConfig(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) saveResource(name, false);
        return YamlConfiguration.loadConfiguration(file);
    }

    /**
     * Loads the language file specified by config.yml → language.
     * Falls back to "en" if the configured file doesn't exist.
     */
    private FileConfiguration loadLanguageConfig() {
        String lang = getConfig().getString("language", "en").toLowerCase().trim();
        File langFile = new File(getDataFolder(), "languages/" + lang + ".yml");

        if (!langFile.exists()) {
            getLogger().warning("Language file 'languages/" + lang + ".yml' not found! Falling back to 'en'.");
            lang = "en";
            langFile = new File(getDataFolder(), "languages/en.yml");
            // Ensure en.yml is extracted
            extractLanguageFile("en");
        }

        getLogger().info("Loading language: " + lang);
        return YamlConfiguration.loadConfiguration(langFile);
    }

    private FileConfiguration loadLanguageMainConfig() {
        String lang = getConfig().getString("language", "en").toLowerCase().trim();
        File langFile = new File(getDataFolder(), "languages/" + lang + "_main.yml");

        if (!langFile.exists()) {
            getLogger().warning("Language main file 'languages/" + lang + "_main.yml' not found! Falling back to 'en'.");
            lang = "en";
            langFile = new File(getDataFolder(), "languages/en_main.yml");
            extractLanguageFile(lang + "_main");
        }

        getLogger().info("Loading language main config: " + lang);
        return YamlConfiguration.loadConfiguration(langFile);
    }

    /**
     * Extracts a bundled language file to plugins/EzCoinFlip/languages/<lang>.yml
     * only if it doesn't already exist on disk (preserves user edits).
     * Supports "en", "vi" or "en_main", "vi_main".
     */
    private void extractLanguageFile(String lang) {
        File dest = new File(getDataFolder(), "languages/" + lang + ".yml");
        if (dest.exists()) return;
        dest.getParentFile().mkdirs();

        String resource = "languages/" + lang + ".yml";
        InputStream in = getResource(resource);
        if (in == null) {
            getLogger().warning("Bundled language file not found in jar: " + resource);
            return;
        }
        try {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(
                new InputStreamReader(in, StandardCharsets.UTF_8));
            cfg.save(dest);
        } catch (Exception e) {
            getLogger().severe("Failed to extract language file '" + resource + "': " + e.getMessage());
        }
    }

    // ─── Getters ──────────────────────────────────────────────────────────────

    public CoinFlipManager   getCoinFlipManager()  { return coinFlipManager; }
    public GuiManager        getGuiManager()        { return guiManager; }
    public SoundManager      getSoundManager()      { return soundManager; }
    public MessageManager    getMessageManager()    { return messageManager; }
    public AnimationManager  getAnimationManager()  { return animationManager; }

    public FileConfiguration getMessagesConfig()   { return messagesConfig; }
    public FileConfiguration getSoundsConfig()     { return soundsConfig; }
    public FileConfiguration getAnimationConfig()  { return animationConfig; }
    public FileConfiguration getMainConfig()       { return mainConfig; }
}
