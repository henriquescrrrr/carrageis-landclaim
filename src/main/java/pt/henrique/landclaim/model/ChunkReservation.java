package pt.henrique.landclaim.model;

import java.util.UUID;

/**
 * Represents a chunk reservation. A reserved chunk cannot be claimed by anyone
 * other than the player who reserved it, but it does NOT provide protection.
 * Reservations expire after a configurable duration.
 */
public class ChunkReservation {

    private final String world;
    private final int chunkX;
    private final int chunkZ;
    private final UUID owner;
    private final long reservedAt;    // epoch millis
    private final long expiresAt;     // epoch millis
    private final long pricePaid;     // in cents (raw economy amount × 100)

    public ChunkReservation(String world, int chunkX, int chunkZ, UUID owner,
                            long reservedAt, long expiresAt, long pricePaid) {
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.owner = owner;
        this.reservedAt = reservedAt;
        this.expiresAt = expiresAt;
        this.pricePaid = pricePaid;
    }

    /**
     * Returns true if this reservation has expired.
     */
    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAt;
    }

    /**
     * Returns the number of milliseconds until this reservation expires (0 if already expired).
     */
    public long getRemainingMillis() {
        return Math.max(0, expiresAt - System.currentTimeMillis());
    }

    /**
     * Returns a human-readable remaining time string (e.g. "3d 5h" or "2h 15m").
     */
    public String getRemainingFormatted() {
        long remaining = getRemainingMillis();
        long days = remaining / (1000L * 60 * 60 * 24);
        long hours = (remaining / (1000L * 60 * 60)) % 24;
        if (days > 0) return days + "d " + hours + "h";
        long minutes = (remaining / (1000L * 60)) % 60;
        return hours + "h " + minutes + "m";
    }

    // --- Getters ---

    public String getWorld() { return world; }
    public int getChunkX() { return chunkX; }
    public int getChunkZ() { return chunkZ; }
    public UUID getOwner() { return owner; }
    public long getReservedAt() { return reservedAt; }
    public long getExpiresAt() { return expiresAt; }
    public long getPricePaid() { return pricePaid; }
}

