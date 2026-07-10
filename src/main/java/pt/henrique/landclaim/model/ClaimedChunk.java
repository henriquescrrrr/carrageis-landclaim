package pt.henrique.landclaim.model;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Represents a single claimed chunk.
 */
public class ClaimedChunk {

    private final String world;
    private final int chunkX;
    private final int chunkZ;
    private final UUID owner;
    private final Set<UUID> trustedPlayers;
    private final long claimedAt;

    public ClaimedChunk(String world, int chunkX, int chunkZ, UUID owner, long claimedAt) {
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.owner = owner;
        this.trustedPlayers = ConcurrentHashMap.newKeySet();
        this.claimedAt = claimedAt;
    }

    /**
     * Packs chunkX and chunkZ into a single long for fast map lookups.
     */
    public long chunkKey() {
        return chunkKey(chunkX, chunkZ);
    }

    /**
     * Static helper to compute a chunk key from coordinates.
     */
    public static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    /**
     * Checks if a player is trusted in this specific chunk (per-chunk trust only).
     */
    public boolean isTrusted(UUID player) {
        return trustedPlayers.contains(player);
    }

    public void addTrust(UUID player) {
        trustedPlayers.add(player);
    }

    public void removeTrust(UUID player) {
        trustedPlayers.remove(player);
    }

    // --- Getters ---

    public String getWorld() { return world; }
    public int getChunkX() { return chunkX; }
    public int getChunkZ() { return chunkZ; }
    public UUID getOwner() { return owner; }
    public Set<UUID> getTrustedPlayers() { return Collections.unmodifiableSet(trustedPlayers); }
    public long getClaimedAt() { return claimedAt; }
}

