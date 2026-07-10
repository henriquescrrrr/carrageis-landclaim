package pt.henrique.landclaim.economy;

import org.bukkit.Bukkit;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import pt.henrique.multibank.api.MultiBankApi;
import pt.henrique.multibank.economy.TransactionResult;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Economy provider backed by MultiBank.
 * Uses direct imports — requires MultiBank to be on the classpath (join-classpath: true in paper-plugin.yml).
 */
public class MultiBankProvider implements EconomyProvider {

    private static final UUID SERVER_ACTOR = new UUID(0, 0);

    private final JavaPlugin plugin;
    private MultiBankApi api;

    public MultiBankProvider(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getName() {
        return "MultiBank";
    }

    @Override
    public boolean isAvailable() {
        if (api != null) return true;

        try {
            RegisteredServiceProvider<MultiBankApi> rsp =
                    Bukkit.getServicesManager().getRegistration(MultiBankApi.class);
            if (rsp != null) {
                api = rsp.getProvider();
                return true;
            }
        } catch (NoClassDefFoundError ignored) {
            // MultiBank is not on the classpath
        }
        return false;
    }

    @Override
    public CompletableFuture<Boolean> has(UUID playerId, double amount) {
        long cents = toCents(amount);
        return api.getPrimaryAccount(playerId).thenApply(account -> {
            if (account == null) return false;
            return account.getBalanceCents() >= cents;
        }).exceptionally(ex -> {
            plugin.getLogger().log(Level.WARNING, "MultiBank has() failed", ex);
            return false;
        });
    }

    @Override
    public CompletableFuture<Boolean> withdraw(UUID playerId, double amount, String reason) {
        long cents = toCents(amount);
        return api.getPrimaryAccount(playerId).thenCompose(account -> {
            if (account == null) {
                return CompletableFuture.completedFuture(false);
            }
            return api.withdraw(account.getAccountId(), cents, reason, SERVER_ACTOR)
                    .thenApply(TransactionResult::isSuccess);
        }).exceptionally(ex -> {
            plugin.getLogger().log(Level.WARNING, "MultiBank withdraw() failed", ex);
            return false;
        });
    }

    @Override
    public CompletableFuture<Boolean> deposit(UUID playerId, double amount, String reason) {
        long cents = toCents(amount);
        return api.getPrimaryAccount(playerId).thenCompose(account -> {
            if (account == null) {
                return CompletableFuture.completedFuture(false);
            }
            return api.deposit(account.getAccountId(), cents, reason, SERVER_ACTOR)
                    .thenApply(TransactionResult::isSuccess);
        }).exceptionally(ex -> {
            plugin.getLogger().log(Level.WARNING, "MultiBank deposit() failed", ex);
            return false;
        });
    }

    @Override
    public String format(double amount) {
        return String.format("%,.2f", amount);
    }

    private long toCents(double amount) {
        return Math.round(amount * 100);
    }
}

