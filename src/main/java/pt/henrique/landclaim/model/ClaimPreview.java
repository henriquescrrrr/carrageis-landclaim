package pt.henrique.landclaim.model;

import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Represents a player's active claim preview/selection state.
 * Supports multi-chunk selection for batch purchases.
 */
public class ClaimPreview {

    private final UUID playerId;
    private final String world;

    /** Currently previewed chunk (always follows the player's position). */
    private int chunkX;
    private int chunkZ;

    /** Ordered list of chunks selected for batch purchase. */
    private final List<ChunkSelection> selectedChunks = new ArrayList<>();

    /** Repeating task for rendering preview particles. */
    private BukkitTask particleTask;

    /** Task that auto-cancels the preview after timeout. */
    private BukkitTask timeoutTask;

    /** Timestamp when preview was started. */
    private final long startedAt;

    /**
     * Set once when a purchase is confirmed. Because payment is async, this guards
     * against a second /claim confirm (or a macro double-tap) entering the purchase
     * flow again during the payment window, which would double-charge the player and
     * could bypass max-claims. Checked-and-set atomically via {@link #beginConfirm()}.
     */
    private final java.util.concurrent.atomic.AtomicBoolean confirming =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    public ClaimPreview(UUID playerId, String world, int chunkX, int chunkZ) {
        this.playerId = playerId;
        this.world = world;
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
        this.startedAt = System.currentTimeMillis();
    }

    // --- Selection management ---

    /**
     * Adds a chunk to the selection list.
     */
    public void addSelection(ChunkSelection selection) {
        selectedChunks.add(selection);
    }

    /**
     * Removes and returns the last selected chunk, or null if empty.
     */
    public ChunkSelection removeLastSelection() {
        if (selectedChunks.isEmpty()) return null;
        return selectedChunks.remove(selectedChunks.size() - 1);
    }

    /**
     * Returns true if at least one chunk has been selected.
     */
    public boolean hasSelections() {
        return !selectedChunks.isEmpty();
    }

    /**
     * Checks if a specific chunk is already in the selection list.
     */
    public boolean isChunkSelected(int chunkX, int chunkZ) {
        return selectedChunks.stream()
                .anyMatch(sel -> sel.chunkX() == chunkX && sel.chunkZ() == chunkZ);
    }

    /**
     * Returns an unmodifiable view of the selected chunks.
     */
    public List<ChunkSelection> getSelectedChunks() {
        return Collections.unmodifiableList(selectedChunks);
    }

    /**
     * Returns the total price of all selected chunks (sum of finalPrice).
     */
    public double getTotalPrice() {
        return selectedChunks.stream().mapToDouble(ChunkSelection::finalPrice).sum();
    }

    /**
     * Returns the number of selected chunks.
     */
    public int getSelectionCount() {
        return selectedChunks.size();
    }

    /**
     * Atomically marks this preview as "confirming". Returns true exactly once —
     * the first caller wins and may proceed with payment; any concurrent/subsequent
     * caller gets false and must abort. Prevents double-charge across the async
     * payment window.
     */
    public boolean beginConfirm() {
        return confirming.compareAndSet(false, true);
    }

    /**
     * Updates the previewed chunk (always follows the player in multi-select mode).
     */
    public void updateChunk(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    /**
     * Cancels all associated tasks (particles + timeout).
     */
    public void cancelTasks() {
        if (particleTask != null) {
            particleTask.cancel();
            particleTask = null;
        }
        if (timeoutTask != null) {
            timeoutTask.cancel();
            timeoutTask = null;
        }
    }

    // --- Getters & Setters ---

    public UUID getPlayerId() { return playerId; }
    public String getWorld() { return world; }

    public int getChunkX() { return chunkX; }
    public int getChunkZ() { return chunkZ; }

    public BukkitTask getParticleTask() { return particleTask; }
    public void setParticleTask(BukkitTask particleTask) { this.particleTask = particleTask; }

    public BukkitTask getTimeoutTask() { return timeoutTask; }
    public void setTimeoutTask(BukkitTask timeoutTask) { this.timeoutTask = timeoutTask; }

    public long getStartedAt() { return startedAt; }
}
