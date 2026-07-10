package pt.henrique.landclaim.manager;

import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.model.ChunkReservation;
import pt.henrique.landclaim.model.ChunkSelection;
import pt.henrique.landclaim.model.ClaimPreview;
import pt.henrique.landclaim.model.ClaimedChunk;
import pt.henrique.landclaim.model.PlayerClaimData;
import pt.henrique.landclaim.particles.ChunkBorderRenderer;
import pt.henrique.landclaim.storage.ClaimStorage;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * In-memory cache of all claims, backed by SQLite storage.
 * All lookups are O(1) via ConcurrentHashMap — safe for hot protection events.
 * Also manages preview/selection state for the multi-chunk claim flow.
 */
public class ClaimManager {

    private final ClaimStorage storage;
    private final ConfigManager config;
    private final Logger logger;
    private JavaPlugin plugin;
    private ChunkBorderRenderer borderRenderer;

    /** world → chunkKey → ClaimedChunk */
    private final ConcurrentHashMap<String, ConcurrentHashMap<Long, ClaimedChunk>> worldClaims = new ConcurrentHashMap<>();

    /** world → chunkKey → ChunkReservation (active reservations only) */
    private final ConcurrentHashMap<String, ConcurrentHashMap<Long, ChunkReservation>> worldReservations = new ConcurrentHashMap<>();

    /** playerUUID → PlayerClaimData (lazy-loaded, cached) */
    private final ConcurrentHashMap<UUID, PlayerClaimData> playerDataCache = new ConcurrentHashMap<>();

    /** playerUUID → active ClaimPreview (preview/selection state) */
    private final ConcurrentHashMap<UUID, ClaimPreview> activePreviews = new ConcurrentHashMap<>();

    public ClaimManager(ClaimStorage storage, ConfigManager config, Logger logger) {
        this.storage = storage;
        this.config = config;
        this.logger = logger;
    }

    /**
     * Sets plugin and renderer references (called after construction in onEnable).
     */
    public void setPlugin(JavaPlugin plugin, ChunkBorderRenderer borderRenderer) {
        this.plugin = plugin;
        this.borderRenderer = borderRenderer;
    }

    // =========================================================================
    // Startup — load all claims into memory
    // =========================================================================

    /**
     * Loads all claims and reservations from the database into the in-memory cache.
     * Should be called once on plugin enable, blocking until complete.
     */
    public void loadAll() {
        // Load claims
        Map<String, Map<Long, ClaimedChunk>> loaded = storage.loadAllClaims().join();
        worldClaims.clear();
        for (Map.Entry<String, Map<Long, ClaimedChunk>> entry : loaded.entrySet()) {
            ConcurrentHashMap<Long, ClaimedChunk> chunkMap = new ConcurrentHashMap<>(entry.getValue());
            worldClaims.put(entry.getKey(), chunkMap);
        }
        int totalClaims = worldClaims.values().stream().mapToInt(ConcurrentHashMap::size).sum();
        logger.info("ClaimManager: " + totalClaims + " claims loaded into memory.");

        // Load reservations
        Map<String, Map<Long, ChunkReservation>> loadedRes = storage.loadAllReservations().join();
        worldReservations.clear();
        for (Map.Entry<String, Map<Long, ChunkReservation>> entry : loadedRes.entrySet()) {
            ConcurrentHashMap<Long, ChunkReservation> resMap = new ConcurrentHashMap<>(entry.getValue());
            worldReservations.put(entry.getKey(), resMap);
        }
        int totalRes = worldReservations.values().stream().mapToInt(ConcurrentHashMap::size).sum();
        logger.info("ClaimManager: " + totalRes + " active reservations loaded into memory.");
    }

    // =========================================================================
    // Claim Lookups — O(1), pure in-memory, safe for protection events
    // =========================================================================

    /**
     * Gets the claim at the specified chunk coordinates, or null if unclaimed.
     */
    public ClaimedChunk getClaim(String world, int chunkX, int chunkZ) {
        Map<Long, ClaimedChunk> chunks = worldClaims.get(world);
        if (chunks == null) return null;
        return chunks.get(ClaimedChunk.chunkKey(chunkX, chunkZ));
    }

    /**
     * Gets the claim at the specified location (extracts chunk coords automatically).
     */
    public ClaimedChunk getClaim(Location location) {
        return getClaim(
                location.getWorld().getName(),
                location.getBlockX() >> 4,
                location.getBlockZ() >> 4
        );
    }

    /**
     * Checks if a specific player owns the chunk at the given coordinates.
     */
    public boolean isOwner(UUID player, String world, int chunkX, int chunkZ) {
        ClaimedChunk claim = getClaim(world, chunkX, chunkZ);
        return claim != null && claim.getOwner().equals(player);
    }

    /**
     * Returns the number of claims a player owns.
     */
    public int getClaimCount(UUID owner) {
        int count = 0;
        for (Map<Long, ClaimedChunk> chunks : worldClaims.values()) {
            for (ClaimedChunk claim : chunks.values()) {
                if (claim.getOwner().equals(owner)) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Returns all claims owned by a player.
     */
    public List<ClaimedChunk> getAllClaims(UUID owner) {
        List<ClaimedChunk> result = new ArrayList<>();
        for (Map<Long, ClaimedChunk> chunks : worldClaims.values()) {
            for (ClaimedChunk claim : chunks.values()) {
                if (claim.getOwner().equals(owner)) {
                    result.add(claim);
                }
            }
        }
        return result;
    }

    // =========================================================================
    // Permission Check — the SINGLE method used by all protection listeners
    // =========================================================================

    /**
     * Checks whether a player can build/interact in the given chunk.
     * Returns true if:
     *  - Chunk is unclaimed
     *  - Player is the owner
     *  - Player has per-chunk trust
     *  - Player has global trust from the owner
     *  - Player has admin bypass enabled
     */
    public boolean canBuild(UUID player, String world, int chunkX, int chunkZ) {
        ClaimedChunk claim = getClaim(world, chunkX, chunkZ);
        if (claim == null) return true;                             // unclaimed
        if (claim.getOwner().equals(player)) return true;           // owner

        // Admin bypass (runtime flag, not persisted)
        PlayerClaimData playerData = getPlayerData(player);
        if (playerData.isAdminBypass()) return true;

        // Per-chunk trust
        if (claim.isTrusted(player)) return true;

        // Global trust from the claim owner
        PlayerClaimData ownerData = getPlayerData(claim.getOwner());
        if (ownerData.isGloballyTrusted(player)) return true;

        return false;
    }

    // =========================================================================
    // Claim Creation / Removal — updates cache AND persists to DB
    // =========================================================================

    /**
     * Creates a new claim at the specified chunk. Updates cache immediately, persists async.
     */
    public ClaimedChunk createClaim(UUID owner, String world, int chunkX, int chunkZ) {
        ClaimedChunk claim = new ClaimedChunk(world, chunkX, chunkZ, owner, System.currentTimeMillis());

        worldClaims
                .computeIfAbsent(world, k -> new ConcurrentHashMap<>())
                .put(claim.chunkKey(), claim);

        storage.saveClaim(claim);
        return claim;
    }

    /**
     * Removes a claim at the specified chunk. Updates cache immediately, persists async.
     */
    public void removeClaim(String world, int chunkX, int chunkZ) {
        Map<Long, ClaimedChunk> chunks = worldClaims.get(world);
        if (chunks != null) {
            chunks.remove(ClaimedChunk.chunkKey(chunkX, chunkZ));
        }
        storage.deleteClaim(world, chunkX, chunkZ);
    }

    // =========================================================================
    // Trust Management — updates cache AND persists to DB
    // =========================================================================

    /**
     * Adds per-chunk trust for a player in a specific chunk.
     */
    public void addTrust(String world, int chunkX, int chunkZ, UUID trusted) {
        ClaimedChunk claim = getClaim(world, chunkX, chunkZ);
        if (claim != null) {
            claim.addTrust(trusted);
            storage.addChunkTrust(world, chunkX, chunkZ, trusted);
        }
    }

    /**
     * Removes per-chunk trust for a player in a specific chunk.
     */
    public void removeTrust(String world, int chunkX, int chunkZ, UUID trusted) {
        ClaimedChunk claim = getClaim(world, chunkX, chunkZ);
        if (claim != null) {
            claim.removeTrust(trusted);
            storage.removeChunkTrust(world, chunkX, chunkZ, trusted);
        }
    }

    /**
     * Adds global trust — trusted player can build in ALL of the owner's claims.
     */
    public void addGlobalTrust(UUID owner, UUID trusted) {
        PlayerClaimData data = getPlayerData(owner);
        data.addGlobalTrust(trusted);
        storage.addGlobalTrust(owner, trusted);
    }

    /**
     * Removes global trust for a player.
     */
    public void removeGlobalTrust(UUID owner, UUID trusted) {
        PlayerClaimData data = getPlayerData(owner);
        data.removeGlobalTrust(trusted);
        storage.removeGlobalTrust(owner, trusted);
    }

    // =========================================================================
    // Player Data — lazy-loaded from DB, cached in memory
    // =========================================================================

    /**
     * Gets player data from cache, loading from DB if not yet cached.
     * This method blocks briefly on first access for a player (DB read).
     * Subsequent calls are instant (in-memory).
     */
    public PlayerClaimData getPlayerData(UUID playerId) {
        return playerDataCache.computeIfAbsent(playerId, id ->
                storage.loadPlayerSettings(id).join()
        );
    }

    /**
     * Toggles particle visibility for a player and persists the setting.
     * @return the new particles enabled state
     */
    public boolean toggleParticles(UUID playerId) {
        PlayerClaimData data = getPlayerData(playerId);
        boolean newValue = !data.isParticlesEnabled();
        data.setParticlesEnabled(newValue);
        storage.saveParticlesSetting(playerId, newValue);
        return newValue;
    }

    /**
     * Toggles admin bypass for a player (runtime only, not persisted).
     */
    public boolean toggleAdminBypass(UUID playerId) {
        PlayerClaimData data = getPlayerData(playerId);
        boolean newValue = !data.isAdminBypass();
        data.setAdminBypass(newValue);
        return newValue;
    }

    // =========================================================================
    // Getters
    // =========================================================================

    public ClaimStorage getStorage() {
        return storage;
    }

    // =========================================================================
    // Reservations — in-memory cache backed by SQLite
    // =========================================================================

    /**
     * Gets the reservation for a specific chunk, or null if not reserved (or expired).
     * Lazily cleans up expired reservations from the cache.
     */
    public ChunkReservation getReservation(String world, int chunkX, int chunkZ) {
        Map<Long, ChunkReservation> worldMap = worldReservations.get(world);
        if (worldMap == null) return null;
        long key = ClaimedChunk.chunkKey(chunkX, chunkZ);
        ChunkReservation res = worldMap.get(key);
        if (res != null && res.isExpired()) {
            // Lazy cleanup of expired reservation
            worldMap.remove(key);
            storage.deleteReservation(world, chunkX, chunkZ);
            return null;
        }
        return res;
    }

    /**
     * Checks if a chunk is reserved by someone (non-expired).
     */
    public boolean isReserved(String world, int chunkX, int chunkZ) {
        return getReservation(world, chunkX, chunkZ) != null;
    }

    /**
     * Reserves a chunk for a player. Updates cache immediately, persists async.
     */
    public CompletableFuture<Void> reserveChunk(ChunkReservation reservation) {
        String world = reservation.getWorld();
        long key = ClaimedChunk.chunkKey(reservation.getChunkX(), reservation.getChunkZ());
        worldReservations.computeIfAbsent(world, k -> new ConcurrentHashMap<>()).put(key, reservation);
        return storage.saveReservation(reservation);
    }

    /**
     * Removes a reservation (cancelled, expired, or converted to claim).
     * Updates cache immediately, persists async.
     */
    public CompletableFuture<Void> removeReservation(String world, int chunkX, int chunkZ) {
        Map<Long, ChunkReservation> worldMap = worldReservations.get(world);
        if (worldMap != null) {
            worldMap.remove(ClaimedChunk.chunkKey(chunkX, chunkZ));
        }
        return storage.deleteReservation(world, chunkX, chunkZ);
    }

    /**
     * Gets all active (non-expired) reservations for a player.
     */
    public List<ChunkReservation> getReservationsByOwner(UUID owner) {
        List<ChunkReservation> result = new ArrayList<>();
        for (Map<Long, ChunkReservation> worldMap : worldReservations.values()) {
            for (ChunkReservation res : worldMap.values()) {
                if (res.getOwner().equals(owner) && !res.isExpired()) {
                    result.add(res);
                }
            }
        }
        return result;
    }

    /**
     * Counts active (non-expired) reservations for a player.
     */
    public int getReservationCount(UUID owner) {
        return getReservationsByOwner(owner).size();
    }

    /**
     * Returns the world reservations map (for periodic cleanup task).
     */
    public ConcurrentHashMap<String, ConcurrentHashMap<Long, ChunkReservation>> getWorldReservations() {
        return worldReservations;
    }

    // =========================================================================
    // Preview / Multi-Chunk Selection State Management
    // =========================================================================

    /**
     * Checks if a player currently has an active preview.
     */
    public boolean hasPreview(UUID playerId) {
        return activePreviews.containsKey(playerId);
    }

    /**
     * Gets the active preview for a player, or null if none.
     */
    public ClaimPreview getPreview(UUID playerId) {
        return activePreviews.get(playerId);
    }

    /**
     * Starts preview mode for a player. Shows green particles on the current chunk.
     * Particles follow the player as they move between chunks.
     * Uses a dynamic rendering callback that reads from ClaimPreview state,
     * so selected chunks automatically appear in yellow without restarting the task.
     */
    public void startPreview(Player player) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ClaimPreview preview = new ClaimPreview(uuid, world, cx, cz);
        activePreviews.put(uuid, preview);

        // Precompute colors
        Color previewColor = Color.fromRGB(
                config.getPreviewColorR(), config.getPreviewColorG(), config.getPreviewColorB());
        Color selectedColor = Color.fromRGB(
                config.getSelectedColorR(), config.getSelectedColorG(), config.getSelectedColorB());
        Color reservedColor = Color.fromRGB(255, 50, 50); // Red for chunks reserved by others

        // Start dynamic preview: callback reads live state from the ClaimPreview object
        BukkitTask particleTask = borderRenderer.startDynamicPreview(player, () -> {
            renderPreviewParticles(player, preview, previewColor, selectedColor, reservedColor);
        }, config.getPreviewParticleIntervalTicks());

        preview.setParticleTask(particleTask);

        // Schedule timeout
        int timeoutTicks = config.getPreviewTimeoutSeconds() * 20;
        BukkitTask timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            cancelPreview(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                // Timeout message can be sent from here if needed
            }
        }, timeoutTicks);
        preview.setTimeoutTask(timeoutTask);
    }

    /**
     * Renders preview particles for the current state:
     *  - Green for the current preview chunk (unless it's already selected)
     *  - Red for the current preview chunk if reserved by someone else
     *  - Yellow for all selected chunks
     */
    private void renderPreviewParticles(Player player, ClaimPreview preview,
                                        Color previewColor, Color selectedColor, Color reservedColor) {
        int previewCx = preview.getChunkX();
        int previewCz = preview.getChunkZ();
        String world = preview.getWorld();

        // Render current preview chunk (only if not already selected)
        if (!preview.isChunkSelected(previewCx, previewCz)) {
            // Check reservation status to determine color
            ChunkReservation reservation = getReservation(world, previewCx, previewCz);
            if (reservation != null && !reservation.getOwner().equals(player.getUniqueId())) {
                // Reserved by someone else — show RED warning
                borderRenderer.renderChunkBorder(player, previewCx, previewCz, reservedColor);
            } else {
                // Not reserved, or reserved by the player — show GREEN (safe to claim)
                borderRenderer.renderChunkBorder(player, previewCx, previewCz, previewColor);
            }
        }

        // Render all selected chunks in yellow
        for (ChunkSelection sel : preview.getSelectedChunks()) {
            borderRenderer.renderChunkBorder(player, sel.chunkX(), sel.chunkZ(), selectedColor);
        }
    }

    /**
     * Updates the preview chunk when the player moves.
     * In multi-select mode, the preview always follows the player.
     */
    public void updatePreviewChunk(UUID playerId, int newChunkX, int newChunkZ) {
        ClaimPreview preview = activePreviews.get(playerId);
        if (preview != null) {
            preview.updateChunk(newChunkX, newChunkZ);
        }
    }

    /**
     * Shows a brief confirmed flash on all selected chunks, then ends the preview.
     */
    public void showConfirmedFlash(Player player) {
        UUID uuid = player.getUniqueId();
        ClaimPreview preview = activePreviews.get(uuid);
        if (preview == null) return;

        List<ChunkSelection> chunks = preview.getSelectedChunks();

        // Cancel existing particles
        borderRenderer.cancelForPlayer(uuid);
        preview.cancelTasks();
        activePreviews.remove(uuid);

        // Flash confirmed color on all selected chunks for 1 second
        if (!chunks.isEmpty()) {
            Color confirmedColor = Color.fromRGB(
                    config.getConfirmedColorR(), config.getConfirmedColorG(), config.getConfirmedColorB());
            List<int[]> chunkCoords = chunks.stream()
                    .map(sel -> new int[]{sel.chunkX(), sel.chunkZ()})
                    .toList();
            borderRenderer.showMultiChunkFlash(player, chunkCoords, confirmedColor, 20, 5);
        }
    }

    /**
     * Cancels the preview for a player, stopping all particles and tasks.
     */
    public void cancelPreview(UUID playerId) {
        ClaimPreview preview = activePreviews.remove(playerId);
        if (preview != null) {
            preview.cancelTasks();
            borderRenderer.cancelForPlayer(playerId);
        }
    }

    /**
     * Cancels all active previews (called on plugin disable).
     */
    public void cancelAllPreviews() {
        for (Map.Entry<UUID, ClaimPreview> entry : activePreviews.entrySet()) {
            entry.getValue().cancelTasks();
            borderRenderer.cancelForPlayer(entry.getKey());
        }
        activePreviews.clear();
    }
}

