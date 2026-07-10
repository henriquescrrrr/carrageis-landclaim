package pt.henrique.landclaim.config;

import pt.henrique.landclaim.hook.PlayerSettingsHook;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class LangManager {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final JavaPlugin plugin;
    private final String defaultLocale;

    /** All loaded locale configs: locale → YamlConfiguration */
    private final Map<String, YamlConfiguration> langConfigs = new HashMap<>();
    /** Cached prefix per locale */
    private final Map<String, String> prefixes = new HashMap<>();

    private PlayerSettingsHook playerSettingsHook;

    public LangManager(JavaPlugin plugin, String defaultLocale) {
        this.plugin = plugin;
        this.defaultLocale = defaultLocale;
        load();
    }

    public void setPlayerSettingsHook(PlayerSettingsHook hook) {
        this.playerSettingsHook = hook;
    }

    public void load() {
        langConfigs.clear();
        prefixes.clear();

        // Save default lang files if they don't exist
        saveDefaultLang("en_US");
        saveDefaultLang("pt_PT");
        saveDefaultLang("fr_FR");

        // Load en_US defaults from jar for fallback
        YamlConfiguration jarDefaults = null;
        InputStream defaultStream = plugin.getResource("lang/en_US.yml");
        if (defaultStream != null) {
            jarDefaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(defaultStream, StandardCharsets.UTF_8));
        }

        // Load ALL .yml files from the lang/ directory
        File langDir = new File(plugin.getDataFolder(), "lang");
        if (langDir.isDirectory()) {
            File[] files = langDir.listFiles((dir, name) -> name.endsWith(".yml"));
            if (files != null) {
                for (File file : files) {
                    String locale = file.getName().replace(".yml", "");
                    YamlConfiguration config = YamlConfiguration.loadConfiguration(file);

                    // Set en_US jar defaults as fallback for missing keys
                    if (jarDefaults != null) {
                        config.setDefaults(jarDefaults);
                    }

                    langConfigs.put(locale, config);
                    prefixes.put(locale, config.getString("prefix",
                            "<dark_gray>[<green>LandClaim</green>]</dark_gray>"));
                }
            }
        }

        // Ensure default locale is present (fallback to en_US)
        if (!langConfigs.containsKey(defaultLocale)) {
            plugin.getLogger().warning("Language file '" + defaultLocale + ".yml' not found, falling back to en_US.");
        }

        plugin.getLogger().info("Loaded " + langConfigs.size() + " language file(s): " + langConfigs.keySet());
    }

    private void saveDefaultLang(String lang) {
        File langFile = new File(plugin.getDataFolder(), "lang/" + lang + ".yml");
        if (!langFile.exists()) {
            plugin.saveResource("lang/" + lang + ".yml", false);
        }
    }

    // =========================================================================
    // Locale Resolution
    // =========================================================================

    /**
     * Resolves the locale for a player: PlayerSettings hook → default config locale.
     */
    public String getPlayerLocale(Player player) {
        if (playerSettingsHook != null && playerSettingsHook.isAvailable()) {
            String lang = playerSettingsHook.getLanguage(player);
            if (lang != null && langConfigs.containsKey(lang)) {
                return lang;
            }
        }
        return defaultLocale;
    }

    // =========================================================================
    // getMessage — Player-aware (per-player locale)
    // =========================================================================

    /**
     * Gets a parsed Component message using the player's preferred locale.
     */
    public Component getMessage(Player player, String key, String... placeholders) {
        return getMessageForLocale(getPlayerLocale(player), key, placeholders);
    }

    /**
     * Gets a parsed Component message using the player's preferred locale with a map of placeholders.
     */
    public Component getMessage(Player player, String key, Map<String, String> placeholders) {
        return getMessageForLocale(getPlayerLocale(player), key, placeholders);
    }

    // =========================================================================
    // getMessage — CommandSender-aware (Player → per-player, else default)
    // =========================================================================

    /**
     * Gets a parsed Component message. Uses per-player locale if sender is a Player.
     */
    public Component getMessage(CommandSender sender, String key, String... placeholders) {
        if (sender instanceof Player player) {
            return getMessage(player, key, placeholders);
        }
        return getMessageForLocale(defaultLocale, key, placeholders);
    }

    // =========================================================================
    // getMessage — Default locale (backwards compat / non-player contexts)
    // =========================================================================

    /**
     * Gets a parsed Component message using the default locale.
     */
    public Component getMessage(String key, String... placeholders) {
        return getMessageForLocale(defaultLocale, key, placeholders);
    }

    /**
     * Gets a parsed Component message with a map of placeholders using the default locale.
     */
    public Component getMessage(String key, Map<String, String> placeholders) {
        return getMessageForLocale(defaultLocale, key, placeholders);
    }

    // =========================================================================
    // getRaw — Player-aware and default
    // =========================================================================

    /**
     * Gets a raw message string using the player's preferred locale.
     */
    public String getRaw(Player player, String key) {
        return getRawForLocale(getPlayerLocale(player), key);
    }

    /**
     * Gets a raw message string using the default locale.
     */
    public String getRaw(String key) {
        return getRawForLocale(defaultLocale, key);
    }

    // =========================================================================
    // Internal — locale-specific message resolution
    // =========================================================================

    private Component getMessageForLocale(String locale, String key, String... placeholders) {
        String raw = getRawForLocale(locale, key);
        if (placeholders.length >= 2) {
            for (int i = 0; i < placeholders.length - 1; i += 2) {
                raw = raw.replace("{" + placeholders[i] + "}", placeholders[i + 1]);
            }
        }
        return MINI_MESSAGE.deserialize(raw);
    }

    private Component getMessageForLocale(String locale, String key, Map<String, String> placeholders) {
        String raw = getRawForLocale(locale, key);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return MINI_MESSAGE.deserialize(raw);
    }

    private String getRawForLocale(String locale, String key) {
        YamlConfiguration config = langConfigs.get(locale);
        if (config == null) {
            config = langConfigs.get(defaultLocale);
        }
        if (config == null) {
            config = langConfigs.get("en_US");
        }
        if (config == null) {
            return "<red>Missing message: " + key + "</red>";
        }

        String prefix = prefixes.getOrDefault(locale,
                prefixes.getOrDefault(defaultLocale, ""));
        String message = config.getString(key, "<red>Missing message: " + key + "</red>");
        return message.replace("{prefix}", prefix);
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    /**
     * Parses a raw MiniMessage string into a Component.
     */
    public Component parse(String miniMessage) {
        return MINI_MESSAGE.deserialize(miniMessage);
    }

    public String getPrefix() {
        return prefixes.getOrDefault(defaultLocale, "");
    }

    public String getLocale() {
        return defaultLocale;
    }
}
