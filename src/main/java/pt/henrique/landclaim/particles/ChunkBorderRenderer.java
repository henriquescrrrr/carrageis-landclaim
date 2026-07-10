package pt.henrique.landclaim.particles;

import pt.henrique.landclaim.config.ConfigManager;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders chunk border particles when a player enters someone else's claim.
 * Also supports preview/selection particles with configurable colors.
 * Particles are client-side (spawnParticle per-player), so no server-wide load.
 */
public class ChunkBorderRenderer {

    private final JavaPlugin plugin;
    private final ConfigManager config;

    /** Tracks active particle tasks per player to prevent overlapping. */
    private final Map<UUID, BukkitTask> activeTasks = new ConcurrentHashMap<>();

    public ChunkBorderRenderer(JavaPlugin plugin, ConfigManager config) {
        this.plugin = plugin;
        this.config = config;
    }

    /**
     * Shows chunk border particles to a specific player for the configured duration.
     * Uses the default claim particle color from config (red by default — for other people's claims).
     */
    public void showBorder(Player player, int chunkX, int chunkZ) {
        Color color = Color.fromRGB(config.getDustColorR(), config.getDustColorG(), config.getDustColorB());
        showBorderWithColor(player, chunkX, chunkZ, color, config.getParticlesDurationSeconds() * 20, 5);
    }

    /**
     * Shows chunk border particles with a specific color, duration, and interval.
     * Used for confirmed flash and entering other players' claims.
     */
    public BukkitTask showBorderWithColor(Player player, int chunkX, int chunkZ,
                                          Color color, int durationTicks, int intervalTicks) {
        UUID uuid = player.getUniqueId();

        BukkitTask existing = activeTasks.remove(uuid);
        if (existing != null) {
            existing.cancel();
        }

        double spacing = config.getParticleSpacing();
        int yRange = config.getParticleYRange();
        float dustSize = config.getDustSize();

        Particle.DustOptions dustOptions = new Particle.DustOptions(color, dustSize);

        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticksElapsed = 0;

            @Override
            public void run() {
                ticksElapsed += intervalTicks;

                if (ticksElapsed > durationTicks || !player.isOnline()) {
                    BukkitTask t = activeTasks.remove(uuid);
                    if (t != null) t.cancel();
                    return;
                }

                renderBorders(player, baseX, baseZ, spacing, yRange, dustOptions);
            }
        }, 0L, intervalTicks);

        activeTasks.put(uuid, task);
        return task;
    }

    /**
     * Renders a single chunk border once for a player with the given color.
     * This is a one-shot render (no repeating task).
     */
    public void renderChunkBorder(Player player, int chunkX, int chunkZ, Color color) {
        double spacing = config.getParticleSpacing();
        int yRange = config.getParticleYRange();
        float dustSize = config.getDustSize();
        Particle.DustOptions dustOptions = new Particle.DustOptions(color, dustSize);
        int baseX = chunkX << 4;
        int baseZ = chunkZ << 4;
        renderBorders(player, baseX, baseZ, spacing, yRange, dustOptions);
    }

    /**
     * Starts a dynamic preview that runs a callback every interval.
     * The callback is responsible for calling renderChunkBorder with the appropriate chunks/colors.
     * This is used by ClaimManager for multi-chunk preview rendering.
     *
     * @param player       the player
     * @param renderCallback runs every interval to render particles
     * @param intervalTicks ticks between renders
     * @return the repeating BukkitTask
     */
    public BukkitTask startDynamicPreview(Player player, Runnable renderCallback, int intervalTicks) {
        UUID uuid = player.getUniqueId();

        BukkitTask existing = activeTasks.remove(uuid);
        if (existing != null) {
            existing.cancel();
        }

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline()) {
                BukkitTask t = activeTasks.remove(uuid);
                if (t != null) t.cancel();
                return;
            }
            renderCallback.run();
        }, 0L, intervalTicks);

        activeTasks.put(uuid, task);
        return task;
    }

    /**
     * Shows a brief confirmed flash on multiple chunks simultaneously.
     * Used after multi-chunk purchase to flash all purchased chunks.
     *
     * @param player        the player
     * @param chunkCoords   list of [chunkX, chunkZ] pairs
     * @param color         the flash color
     * @param durationTicks total duration of the flash
     * @param intervalTicks ticks between each render
     */
    public void showMultiChunkFlash(Player player, List<int[]> chunkCoords,
                                    Color color, int durationTicks, int intervalTicks) {
        UUID uuid = player.getUniqueId();

        BukkitTask existing = activeTasks.remove(uuid);
        if (existing != null) {
            existing.cancel();
        }

        BukkitTask task = plugin.getServer().getScheduler().runTaskTimer(plugin, new Runnable() {
            int ticksElapsed = 0;

            @Override
            public void run() {
                ticksElapsed += intervalTicks;

                if (ticksElapsed > durationTicks || !player.isOnline()) {
                    BukkitTask t = activeTasks.remove(uuid);
                    if (t != null) t.cancel();
                    return;
                }

                for (int[] coords : chunkCoords) {
                    renderChunkBorder(player, coords[0], coords[1], color);
                }
            }
        }, 0L, intervalTicks);

        activeTasks.put(uuid, task);
    }

    /**
     * Cancels any active particle task for a specific player.
     */
    public void cancelForPlayer(UUID uuid) {
        BukkitTask task = activeTasks.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    /**
     * Renders particle lines along the 4 edges of the chunk at the player's Y level.
     * Only renders edges that are within 32 blocks of the player to reduce packets.
     */
    private void renderBorders(Player player, int baseX, int baseZ, double spacing,
                               int yRange, Particle.DustOptions dustOptions) {
        Location playerLoc = player.getLocation();
        World world = player.getWorld();
        double playerY = playerLoc.getY();
        double px = playerLoc.getX();
        double pz = playerLoc.getZ();

        for (int dy = -yRange; dy <= yRange; dy++) {
            double y = playerY + dy;

            // West edge (x = baseX)
            if (Math.abs(px - baseX) <= 32) {
                renderLine(player, world, baseX, y, baseZ, baseX, y, baseZ + 16, spacing, dustOptions);
            }

            // East edge (x = baseX + 16)
            if (Math.abs(px - (baseX + 16)) <= 32) {
                renderLine(player, world, baseX + 16, y, baseZ, baseX + 16, y, baseZ + 16, spacing, dustOptions);
            }

            // North edge (z = baseZ)
            if (Math.abs(pz - baseZ) <= 32) {
                renderLine(player, world, baseX, y, baseZ, baseX + 16, y, baseZ, spacing, dustOptions);
            }

            // South edge (z = baseZ + 16)
            if (Math.abs(pz - (baseZ + 16)) <= 32) {
                renderLine(player, world, baseX, y, baseZ + 16, baseX + 16, y, baseZ + 16, spacing, dustOptions);
            }
        }
    }

    /**
     * Renders a particle line between two points with the given spacing.
     */
    private void renderLine(Player player, World world,
                            double x1, double y1, double z1,
                            double x2, double y2, double z2,
                            double spacing, Particle.DustOptions dustOptions) {
        double dx = x2 - x1;
        double dz = z2 - z1;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length == 0) return;

        // Guard against a misconfigured spacing (<=0 → runaway loop; length<spacing → /0 → NaN).
        int steps = Math.max(1, (int) (length / Math.max(0.05, spacing)));
        double stepX = dx / steps;
        double stepZ = dz / steps;

        for (int i = 0; i <= steps; i++) {
            double x = x1 + stepX * i;
            double z = z1 + stepZ * i;
            Location loc = new Location(world, x, y1, z);
            player.spawnParticle(Particle.DUST, loc, 1, 0, 0, 0, 0, dustOptions);
        }
    }

    /**
     * Cancels all active particle tasks (called on plugin disable).
     */
    public void cancelAll() {
        for (BukkitTask task : activeTasks.values()) {
            task.cancel();
        }
        activeTasks.clear();
    }
}

