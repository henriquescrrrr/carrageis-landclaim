package pt.henrique.landclaim.economy;

import pt.henrique.landclaim.config.ConfigManager;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Dual economy provider manager.
 * Tries MultiBank first, then Vault, based on config priority.
 * If neither is available, economy features are disabled (claims are free).
 *
 * Currency formatting always uses Vault's Economy.format() when available,
 * even if MultiBank is the active transaction provider — because MultiBank
 * registers a Vault bridge with correct currency settings.
 */
public class EconomyManager {

    private final JavaPlugin plugin;
    private final ConfigManager configManager;
    private EconomyProvider activeProvider;

    /** Vault Economy reference used exclusively for formatting. Always loaded if Vault is present. */
    private Economy vaultEconomyForFormat;

    public EconomyManager(JavaPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    /**
     * Attempts to set up an economy provider based on config settings.
     */
    public void setup() {
        String mode = configManager.getEconomyMode().toUpperCase();

        if (mode.equals("MULTIBANK")) {
            tryMultiBank();
        } else if (mode.equals("VAULT")) {
            tryVault();
        } else {
            // AUTO mode — try providers in configured priority order
            List<String> priority = configManager.getEconomyPriority();
            for (String provider : priority) {
                if (activeProvider != null) break;

                switch (provider.toUpperCase()) {
                    case "MULTIBANK" -> tryMultiBank();
                    case "VAULT" -> tryVault();
                    default -> plugin.getLogger().warning("Unknown economy provider in config: " + provider);
                }
            }
        }

        // Always try to grab Vault's Economy service for formatting,
        // even if MultiBank is the active transaction provider.
        // MultiBank registers a Vault bridge that implements format() with correct currency settings.
        loadVaultForFormatting();

        if (activeProvider == null) {
            plugin.getLogger().warning("No economy provider available. Economy features disabled — claims will be free.");
        }
    }

    private void tryMultiBank() {
        if (activeProvider != null) return;
        try {
            MultiBankProvider provider = new MultiBankProvider(plugin);
            if (provider.isAvailable()) {
                activeProvider = provider;
                plugin.getLogger().info("Economy provider found: MultiBank");
            }
        } catch (NoClassDefFoundError e) {
            plugin.getLogger().fine("MultiBank not available on classpath.");
        }
    }

    private void tryVault() {
        if (activeProvider != null) return;
        try {
            VaultProvider provider = new VaultProvider(plugin);
            if (provider.isAvailable()) {
                activeProvider = provider;
                plugin.getLogger().info("Economy provider found: Vault");
            }
        } catch (NoClassDefFoundError e) {
            plugin.getLogger().fine("Vault not available on classpath.");
        }
    }

    /**
     * Loads the Vault Economy service specifically for currency formatting.
     * This is separate from the active transaction provider — we use Vault's format()
     * because MultiBank's Vault bridge implements it with the correct currency symbol,
     * separator, and position settings from MultiBank's config.
     */
    private void loadVaultForFormatting() {
        try {
            if (Bukkit.getPluginManager().getPlugin("Vault") == null) return;
            RegisteredServiceProvider<Economy> rsp =
                    Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                vaultEconomyForFormat = rsp.getProvider();
                plugin.getLogger().info("Vault Economy loaded for currency formatting.");
            }
        } catch (NoClassDefFoundError ignored) {
            // Vault not on classpath
        }
    }

    // --- Delegated methods ---

    public boolean isAvailable() {
        return activeProvider != null;
    }

    public String getProviderName() {
        return activeProvider != null ? activeProvider.getName() : "None";
    }

    public CompletableFuture<Boolean> has(UUID playerId, double amount) {
        if (activeProvider == null) return CompletableFuture.completedFuture(true);
        return activeProvider.has(playerId, amount);
    }

    public CompletableFuture<Boolean> withdraw(UUID playerId, double amount, String reason) {
        if (activeProvider == null) return CompletableFuture.completedFuture(true);
        return activeProvider.withdraw(playerId, amount, reason);
    }

    public CompletableFuture<Boolean> deposit(UUID playerId, double amount, String reason) {
        if (activeProvider == null) return CompletableFuture.completedFuture(true);
        return activeProvider.deposit(playerId, amount, reason);
    }

    /**
     * Formats a currency amount using Vault's Economy.format() when available.
     * This ensures correct currency symbol, decimal separator, and thousands separator
     * regardless of which provider handles transactions.
     * Falls back to the active provider's format(), then to a plain numeric format.
     */
    public String format(double amount) {
        // Prefer Vault's format() — it uses the currency settings from whichever
        // economy plugin registered with Vault (including MultiBank's bridge)
        if (vaultEconomyForFormat != null) {
            return vaultEconomyForFormat.format(amount);
        }
        // Fallback to active provider's own format
        if (activeProvider != null) {
            return activeProvider.format(amount);
        }
        return String.format("%,.2f", amount);
    }
}

