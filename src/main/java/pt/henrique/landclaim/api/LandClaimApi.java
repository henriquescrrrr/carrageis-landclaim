package pt.henrique.landclaim.api;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Public API for LandClaim plugin.
 * Other plugins can check claim ownership and build permissions.
 *
 * Obtain via Bukkit ServicesManager:
 * <pre>
 *   var reg = Bukkit.getServicesManager().getRegistration(LandClaimApi.class);
 *   if (reg != null) api = (LandClaimApi) reg.getProvider();
 * </pre>
 */
public interface LandClaimApi {

    /**
     * Check if a player can build/break at a specific block.
     * Returns true if:
     * - The chunk is not claimed
     * - The player is the owner
     * - The player is trusted (chunk trust or global trust)
     * - The player has admin bypass
     * - The block is below protection-min-y
     *
     * This is the method ToolMods (and other plugins) call before area-breaking.
     */
    boolean canBuild(Player player, Block block);

    /**
     * Check if a chunk is claimed.
     */
    boolean isClaimed(String world, int chunkX, int chunkZ);

    /**
     * Check if a chunk is reserved.
     */
    boolean isReserved(String world, int chunkX, int chunkZ);

    /**
     * Get the owner UUID of a claimed chunk. Returns null if unclaimed.
     */
    UUID getOwner(String world, int chunkX, int chunkZ);

    /**
     * Get the UUID of who reserved a chunk. Returns null if not reserved.
     */
    UUID getReserver(String world, int chunkX, int chunkZ);

    /**
     * Check if a player is trusted in a specific chunk (chunk trust or global trust).
     */
    boolean isTrusted(UUID player, String world, int chunkX, int chunkZ);

    /**
     * Check if a location is in a claimed chunk.
     */
    boolean isInClaim(Location location);
}

