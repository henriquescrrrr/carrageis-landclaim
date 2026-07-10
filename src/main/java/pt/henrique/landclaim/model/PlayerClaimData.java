package pt.henrique.landclaim.model;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player claim data: global trust list and personal settings.
 */
public class PlayerClaimData {

    private final UUID playerId;
    private final Set<UUID> globalTrust;
    private boolean particlesEnabled;
    /** Runtime only — not persisted to database. */
    private boolean adminBypass;

    public PlayerClaimData(UUID playerId) {
        this.playerId = playerId;
        this.globalTrust = ConcurrentHashMap.newKeySet();
        this.particlesEnabled = true;
        this.adminBypass = false;
    }

    public UUID getPlayerId() { return playerId; }

    // --- Global Trust ---

    public Set<UUID> getGlobalTrust() { return Collections.unmodifiableSet(globalTrust); }

    public boolean isGloballyTrusted(UUID player) {
        return globalTrust.contains(player);
    }

    public void addGlobalTrust(UUID player) {
        globalTrust.add(player);
    }

    public void removeGlobalTrust(UUID player) {
        globalTrust.remove(player);
    }

    // --- Settings ---

    public boolean isParticlesEnabled() { return particlesEnabled; }
    public void setParticlesEnabled(boolean particlesEnabled) { this.particlesEnabled = particlesEnabled; }

    public boolean isAdminBypass() { return adminBypass; }
    public void setAdminBypass(boolean adminBypass) { this.adminBypass = adminBypass; }
}

