package pt.henrique.landclaim.hook;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflection-based hook into the PlayerSettings plugin for per-player language.
 * Uses reflection so that PlayerSettings is not a compile-time dependency.
 */
public class PlayerSettingsHook {

    private Object settingsProvider;
    private Method getLanguageMethod;
    private boolean available;

    public void init(Logger logger) {
        try {
            if (Bukkit.getPluginManager().getPlugin("PlayerSettings") == null) {
                available = false;
                return;
            }
            Class<?> apiClass = Class.forName("pt.henrique.playersettings.api.PlayerSettingsApi");
            var reg = Bukkit.getServicesManager().getRegistration(apiClass);
            if (reg != null && reg.getProvider() != null) {
                settingsProvider = reg.getProvider();
                getLanguageMethod = settingsProvider.getClass().getMethod("getLanguage", UUID.class);
                available = true;
                logger.info("PlayerSettings hook enabled — per-player language active.");
            } else {
                available = false;
            }
        } catch (Exception e) {
            available = false;
        }
    }

    /**
     * Returns the player's preferred language locale, or null if unavailable.
     */
    public String getLanguage(Player player) {
        if (!available) return null;
        try {
            return (String) getLanguageMethod.invoke(settingsProvider, player.getUniqueId());
        } catch (Exception e) {
            return null;
        }
    }

    public boolean isAvailable() {
        return available;
    }
}

