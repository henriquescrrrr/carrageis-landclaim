package pt.henrique.landclaim.api;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ClaimedChunk;
import pt.henrique.landclaim.model.PlayerClaimData;

import java.util.UUID;

/**
 * Implementation of the public LandClaim API.
 * Delegates to ClaimManager for all lookups.
 * <p>
 * The canBuild() logic mirrors BlockProtectionListener exactly:
 * admin bypass → unclaimed → below protection-min-y → owner → chunk trust → global trust.
 */
public class LandClaimApiImpl implements LandClaimApi {

    private final ClaimManager claimManager;
    private final ConfigManager config;

    public LandClaimApiImpl(ClaimManager claimManager, ConfigManager config) {
        this.claimManager = claimManager;
        this.config = config;
    }

    @Override
    public boolean canBuild(Player player, Block block) {
        // Admin bypass (runtime flag)
        PlayerClaimData playerData = claimManager.getPlayerData(player.getUniqueId());
        if (playerData.isAdminBypass()) return true;

        String world = block.getWorld().getName();
        int chunkX = block.getX() >> 4;
        int chunkZ = block.getZ() >> 4;

        ClaimedChunk claim = claimManager.getClaim(world, chunkX, chunkZ);
        if (claim == null) return true; // unclaimed — anyone can build

        // Below protection-min-y — free for everyone
        if (block.getY() < config.getProtectionMinY()) return true;

        // Owner can always build
        if (claim.getOwner().equals(player.getUniqueId())) return true;

        // Per-chunk trust
        if (claim.isTrusted(player.getUniqueId())) return true;

        // Global trust from the claim owner
        PlayerClaimData ownerData = claimManager.getPlayerData(claim.getOwner());
        if (ownerData.isGloballyTrusted(player.getUniqueId())) return true;

        return false;
    }

    @Override
    public boolean isClaimed(String world, int chunkX, int chunkZ) {
        return claimManager.getClaim(world, chunkX, chunkZ) != null;
    }

    @Override
    public boolean isReserved(String world, int chunkX, int chunkZ) {
        return claimManager.getReservation(world, chunkX, chunkZ) != null;
    }

    @Override
    public UUID getOwner(String world, int chunkX, int chunkZ) {
        ClaimedChunk claim = claimManager.getClaim(world, chunkX, chunkZ);
        return claim != null ? claim.getOwner() : null;
    }

    @Override
    public UUID getReserver(String world, int chunkX, int chunkZ) {
        var reservation = claimManager.getReservation(world, chunkX, chunkZ);
        return reservation != null ? reservation.getOwner() : null;
    }

    @Override
    public boolean isTrusted(UUID player, String world, int chunkX, int chunkZ) {
        ClaimedChunk claim = claimManager.getClaim(world, chunkX, chunkZ);
        if (claim == null) return false;
        if (claim.isTrusted(player)) return true;
        return claimManager.getPlayerData(claim.getOwner()).isGloballyTrusted(player);
    }

    @Override
    public boolean isInClaim(Location location) {
        return isClaimed(
                location.getWorld().getName(),
                location.getBlockX() >> 4,
                location.getBlockZ() >> 4
        );
    }
}

