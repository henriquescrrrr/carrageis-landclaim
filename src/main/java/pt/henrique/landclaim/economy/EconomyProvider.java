package pt.henrique.landclaim.economy;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Common interface for economy providers (MultiBank, Vault).
 */
public interface EconomyProvider {

    /**
     * @return the name of this economy provider
     */
    String getName();

    /**
     * Checks if this provider is available and ready to use.
     */
    boolean isAvailable();

    /**
     * Checks if the player has at least the specified amount.
     */
    CompletableFuture<Boolean> has(UUID playerId, double amount);

    /**
     * Withdraws the specified amount from the player's account.
     * @return true if the withdrawal was successful
     */
    CompletableFuture<Boolean> withdraw(UUID playerId, double amount, String reason);

    /**
     * Deposits the specified amount into the player's account.
     * @return true if the deposit was successful
     */
    CompletableFuture<Boolean> deposit(UUID playerId, double amount, String reason);

    /**
     * Formats the amount as a human-readable currency string.
     */
    String format(double amount);
}

