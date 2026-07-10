package pt.henrique.landclaim.economy;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Economy provider backed by Vault.
 * Vault calls are synchronous, so they are wrapped in CompletableFuture
 * and executed on the main thread (Vault requires main-thread access for most implementations).
 */
public class VaultProvider implements EconomyProvider {

    private final JavaPlugin plugin;
    private Economy economy;

    public VaultProvider(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "Vault";
    }

    @Override
    public boolean isAvailable() {
        if (economy != null) return true;

        try {
            if (Bukkit.getPluginManager().getPlugin("Vault") == null) return false;

            RegisteredServiceProvider<Economy> rsp =
                    Bukkit.getServicesManager().getRegistration(Economy.class);
            if (rsp != null) {
                economy = rsp.getProvider();
                return true;
            }
        } catch (NoClassDefFoundError ignored) {
            // Vault not on classpath
        }
        return false;
    }

    @Override
    public CompletableFuture<Boolean> has(UUID playerId, double amount) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
                future.complete(economy.has(player, amount));
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Vault has() failed", ex);
                future.complete(false);
            }
        });
        return future;
    }

    @Override
    public CompletableFuture<Boolean> withdraw(UUID playerId, double amount, String reason) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
                EconomyResponse resp = economy.withdrawPlayer(player, amount);
                future.complete(resp.transactionSuccess());
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Vault withdraw() failed", ex);
                future.complete(false);
            }
        });
        return future;
    }

    @Override
    public CompletableFuture<Boolean> deposit(UUID playerId, double amount, String reason) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                OfflinePlayer player = Bukkit.getOfflinePlayer(playerId);
                EconomyResponse resp = economy.depositPlayer(player, amount);
                future.complete(resp.transactionSuccess());
            } catch (Exception ex) {
                plugin.getLogger().log(Level.WARNING, "Vault deposit() failed", ex);
                future.complete(false);
            }
        });
        return future;
    }

    @Override
    public String format(double amount) {
        if (economy != null) {
            return economy.format(amount);
        }
        return String.format("%,.2f", amount);
    }
}

