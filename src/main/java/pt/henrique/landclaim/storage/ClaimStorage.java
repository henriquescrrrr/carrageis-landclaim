package pt.henrique.landclaim.storage;

import pt.henrique.landclaim.model.ChunkReservation;
import pt.henrique.landclaim.model.ClaimedChunk;
import pt.henrique.landclaim.model.PlayerClaimData;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * SQLite-backed persistent storage for claims, trust, and player settings.
 * All public methods return CompletableFuture to avoid blocking the main thread.
 */
public class ClaimStorage {

    private final Logger logger;
    private Connection connection;
    private final String dbPath;

    /**
     * Single-threaded executor for ALL database work. A SQLite JDBC Connection is
     * not safe for concurrent use by multiple threads, so every read/write is
     * serialized onto this one thread instead of the shared ForkJoinPool.
     */
    private final ExecutorService dbExecutor =
            Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "LandClaim-DB");
                t.setDaemon(true);
                return t;
            });

    public ClaimStorage(File dataFolder, Logger logger) {
        this.logger = logger;
        this.dbPath = new File(dataFolder, "claims.db").getAbsolutePath();
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    public void initialize() {
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
            connection.setAutoCommit(true);

            // Enable WAL mode for better concurrent read performance
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL");
                stmt.execute("PRAGMA foreign_keys=ON");
            }

            createTables();
            logger.info("SQLite database initialized: " + dbPath);
        } catch (Exception e) {
            logger.log(Level.SEVERE, "Failed to initialize SQLite database", e);
        }
    }

    private void createTables() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS claims (
                    world       TEXT    NOT NULL,
                    chunk_x     INTEGER NOT NULL,
                    chunk_z     INTEGER NOT NULL,
                    owner_uuid  TEXT    NOT NULL,
                    claimed_at  BIGINT  NOT NULL,
                    PRIMARY KEY (world, chunk_x, chunk_z)
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS chunk_trust (
                    world         TEXT NOT NULL,
                    chunk_x       INTEGER NOT NULL,
                    chunk_z       INTEGER NOT NULL,
                    trusted_uuid  TEXT NOT NULL,
                    PRIMARY KEY (world, chunk_x, chunk_z, trusted_uuid)
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS global_trust (
                    owner_uuid    TEXT NOT NULL,
                    trusted_uuid  TEXT NOT NULL,
                    PRIMARY KEY (owner_uuid, trusted_uuid)
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS player_settings (
                    uuid              TEXT PRIMARY KEY,
                    particles_enabled BOOLEAN NOT NULL DEFAULT 1
                )
            """);

            stmt.execute("""
                CREATE TABLE IF NOT EXISTS chunk_reservations (
                    world       TEXT    NOT NULL,
                    chunk_x     INTEGER NOT NULL,
                    chunk_z     INTEGER NOT NULL,
                    owner_uuid  TEXT    NOT NULL,
                    reserved_at BIGINT  NOT NULL,
                    expires_at  BIGINT  NOT NULL,
                    price_paid  BIGINT  NOT NULL,
                    PRIMARY KEY (world, chunk_x, chunk_z)
                )
            """);

            // Indexes for fast lookups
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_claims_owner ON claims(owner_uuid)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_chunk_trust_chunk ON chunk_trust(world, chunk_x, chunk_z)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_global_trust_owner ON global_trust(owner_uuid)");
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_reservations_owner ON chunk_reservations(owner_uuid)");
        }
    }

    public void close() {
        // Stop accepting new DB tasks and let queued writes finish before closing.
        dbExecutor.shutdown();
        try {
            if (!dbExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                dbExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                logger.info("SQLite database connection closed.");
            }
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Error closing SQLite connection", e);
        }
    }

    // =========================================================================
    // Async helpers — route ALL DB work through the single dbExecutor thread
    // =========================================================================

    private CompletableFuture<Void> runAsync(Runnable task) {
        return CompletableFuture.runAsync(task, dbExecutor);
    }

    private <T> CompletableFuture<T> supplyAsync(java.util.function.Supplier<T> task) {
        return CompletableFuture.supplyAsync(task, dbExecutor);
    }

    // =========================================================================
    // Claims
    // =========================================================================

    /**
     * Loads all claims from the database into memory.
     * Returns: world → chunkKey → ClaimedChunk
     */
    public CompletableFuture<Map<String, Map<Long, ClaimedChunk>>> loadAllClaims() {
        return supplyAsync(() -> {
            Map<String, Map<Long, ClaimedChunk>> worldClaims = new ConcurrentHashMap<>();

            try {
                // Load claims
                try (PreparedStatement ps = connection.prepareStatement("SELECT world, chunk_x, chunk_z, owner_uuid, claimed_at FROM claims");
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String world = rs.getString("world");
                        int chunkX = rs.getInt("chunk_x");
                        int chunkZ = rs.getInt("chunk_z");
                        UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                        long claimedAt = rs.getLong("claimed_at");

                        ClaimedChunk claim = new ClaimedChunk(world, chunkX, chunkZ, owner, claimedAt);
                        worldClaims
                                .computeIfAbsent(world, k -> new ConcurrentHashMap<>())
                                .put(claim.chunkKey(), claim);
                    }
                }

                // Load per-chunk trust
                try (PreparedStatement ps = connection.prepareStatement("SELECT world, chunk_x, chunk_z, trusted_uuid FROM chunk_trust");
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String world = rs.getString("world");
                        int chunkX = rs.getInt("chunk_x");
                        int chunkZ = rs.getInt("chunk_z");
                        UUID trusted = UUID.fromString(rs.getString("trusted_uuid"));

                        long key = ClaimedChunk.chunkKey(chunkX, chunkZ);
                        Map<Long, ClaimedChunk> chunks = worldClaims.get(world);
                        if (chunks != null) {
                            ClaimedChunk claim = chunks.get(key);
                            if (claim != null) {
                                claim.addTrust(trusted);
                            }
                        }
                    }
                }

                int totalClaims = worldClaims.values().stream().mapToInt(Map::size).sum();
                logger.info("Loaded " + totalClaims + " claims from database.");
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load claims from database", e);
            }

            return worldClaims;
        });
    }

    public CompletableFuture<Void> saveClaim(ClaimedChunk claim) {
        return runAsync(() -> {
            String sql = "INSERT OR REPLACE INTO claims (world, chunk_x, chunk_z, owner_uuid, claimed_at) VALUES (?, ?, ?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, claim.getWorld());
                ps.setInt(2, claim.getChunkX());
                ps.setInt(3, claim.getChunkZ());
                ps.setString(4, claim.getOwner().toString());
                ps.setLong(5, claim.getClaimedAt());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to save claim", e);
            }
        });
    }

    public CompletableFuture<Void> deleteClaim(String world, int chunkX, int chunkZ) {
        return runAsync(() -> {
            try {
                // Delete trust entries for this chunk
                try (PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM chunk_trust WHERE world = ? AND chunk_x = ? AND chunk_z = ?")) {
                    ps.setString(1, world);
                    ps.setInt(2, chunkX);
                    ps.setInt(3, chunkZ);
                    ps.executeUpdate();
                }

                // Delete the claim
                try (PreparedStatement ps = connection.prepareStatement(
                        "DELETE FROM claims WHERE world = ? AND chunk_x = ? AND chunk_z = ?")) {
                    ps.setString(1, world);
                    ps.setInt(2, chunkX);
                    ps.setInt(3, chunkZ);
                    ps.executeUpdate();
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to delete claim", e);
            }
        });
    }

    // =========================================================================
    // Per-Chunk Trust
    // =========================================================================

    public CompletableFuture<Void> addChunkTrust(String world, int chunkX, int chunkZ, UUID trusted) {
        return runAsync(() -> {
            String sql = "INSERT OR IGNORE INTO chunk_trust (world, chunk_x, chunk_z, trusted_uuid) VALUES (?, ?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, world);
                ps.setInt(2, chunkX);
                ps.setInt(3, chunkZ);
                ps.setString(4, trusted.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to add chunk trust", e);
            }
        });
    }

    public CompletableFuture<Void> removeChunkTrust(String world, int chunkX, int chunkZ, UUID trusted) {
        return runAsync(() -> {
            String sql = "DELETE FROM chunk_trust WHERE world = ? AND chunk_x = ? AND chunk_z = ? AND trusted_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, world);
                ps.setInt(2, chunkX);
                ps.setInt(3, chunkZ);
                ps.setString(4, trusted.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to remove chunk trust", e);
            }
        });
    }

    // =========================================================================
    // Global Trust
    // =========================================================================

    public CompletableFuture<Void> addGlobalTrust(UUID owner, UUID trusted) {
        return runAsync(() -> {
            String sql = "INSERT OR IGNORE INTO global_trust (owner_uuid, trusted_uuid) VALUES (?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, owner.toString());
                ps.setString(2, trusted.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to add global trust", e);
            }
        });
    }

    public CompletableFuture<Void> removeGlobalTrust(UUID owner, UUID trusted) {
        return runAsync(() -> {
            String sql = "DELETE FROM global_trust WHERE owner_uuid = ? AND trusted_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, owner.toString());
                ps.setString(2, trusted.toString());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to remove global trust", e);
            }
        });
    }

    public CompletableFuture<Set<UUID>> loadGlobalTrust(UUID owner) {
        return supplyAsync(() -> {
            Set<UUID> trusted = ConcurrentHashMap.newKeySet();
            String sql = "SELECT trusted_uuid FROM global_trust WHERE owner_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        trusted.add(UUID.fromString(rs.getString("trusted_uuid")));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load global trust", e);
            }
            return trusted;
        });
    }

    // =========================================================================
    // Player Settings
    // =========================================================================

    public CompletableFuture<PlayerClaimData> loadPlayerSettings(UUID playerId) {
        return supplyAsync(() -> {
            PlayerClaimData data = new PlayerClaimData(playerId);

            // Load particle setting
            String sql = "SELECT particles_enabled FROM player_settings WHERE uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        data.setParticlesEnabled(rs.getBoolean("particles_enabled"));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load player settings", e);
            }

            // Load global trust into the PlayerClaimData
            String trustSql = "SELECT trusted_uuid FROM global_trust WHERE owner_uuid = ?";
            try (PreparedStatement ps = connection.prepareStatement(trustSql)) {
                ps.setString(1, playerId.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        data.addGlobalTrust(UUID.fromString(rs.getString("trusted_uuid")));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load player global trust", e);
            }

            return data;
        });
    }

    public CompletableFuture<Void> saveParticlesSetting(UUID playerId, boolean enabled) {
        return runAsync(() -> {
            String sql = "INSERT INTO player_settings (uuid, particles_enabled) VALUES (?, ?) " +
                         "ON CONFLICT(uuid) DO UPDATE SET particles_enabled = excluded.particles_enabled";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerId.toString());
                ps.setBoolean(2, enabled);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to save particle setting", e);
            }
        });
    }

    // =========================================================================
    // Chunk Reservations
    // =========================================================================

    /**
     * Loads all non-expired reservations from the database.
     * Returns: world → chunkKey → ChunkReservation
     */
    public CompletableFuture<Map<String, Map<Long, ChunkReservation>>> loadAllReservations() {
        return supplyAsync(() -> {
            Map<String, Map<Long, ChunkReservation>> worldReservations = new ConcurrentHashMap<>();

            String sql = "SELECT world, chunk_x, chunk_z, owner_uuid, reserved_at, expires_at, price_paid " +
                         "FROM chunk_reservations WHERE expires_at > ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, System.currentTimeMillis());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String world = rs.getString("world");
                        int chunkX = rs.getInt("chunk_x");
                        int chunkZ = rs.getInt("chunk_z");
                        UUID owner = UUID.fromString(rs.getString("owner_uuid"));
                        long reservedAt = rs.getLong("reserved_at");
                        long expiresAt = rs.getLong("expires_at");
                        long pricePaid = rs.getLong("price_paid");

                        ChunkReservation reservation = new ChunkReservation(
                                world, chunkX, chunkZ, owner, reservedAt, expiresAt, pricePaid);
                        long key = ClaimedChunk.chunkKey(chunkX, chunkZ);
                        worldReservations
                                .computeIfAbsent(world, k -> new ConcurrentHashMap<>())
                                .put(key, reservation);
                    }
                }

                int total = worldReservations.values().stream().mapToInt(Map::size).sum();
                logger.info("Loaded " + total + " active reservations from database.");
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load reservations from database", e);
            }

            return worldReservations;
        });
    }

    /**
     * Saves a reservation to the database (insert or replace).
     */
    public CompletableFuture<Void> saveReservation(ChunkReservation reservation) {
        return runAsync(() -> {
            String sql = "INSERT OR REPLACE INTO chunk_reservations " +
                         "(world, chunk_x, chunk_z, owner_uuid, reserved_at, expires_at, price_paid) " +
                         "VALUES (?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, reservation.getWorld());
                ps.setInt(2, reservation.getChunkX());
                ps.setInt(3, reservation.getChunkZ());
                ps.setString(4, reservation.getOwner().toString());
                ps.setLong(5, reservation.getReservedAt());
                ps.setLong(6, reservation.getExpiresAt());
                ps.setLong(7, reservation.getPricePaid());
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to save reservation", e);
            }
        });
    }

    /**
     * Deletes a specific reservation (expired, cancelled, or converted to claim).
     */
    public CompletableFuture<Void> deleteReservation(String world, int chunkX, int chunkZ) {
        return runAsync(() -> {
            String sql = "DELETE FROM chunk_reservations WHERE world = ? AND chunk_x = ? AND chunk_z = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, world);
                ps.setInt(2, chunkX);
                ps.setInt(3, chunkZ);
                ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to delete reservation", e);
            }
        });
    }

    /**
     * Deletes all expired reservations from the database.
     * Returns the number of rows deleted.
     */
    public CompletableFuture<Integer> deleteExpiredReservations() {
        return supplyAsync(() -> {
            String sql = "DELETE FROM chunk_reservations WHERE expires_at <= ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setLong(1, System.currentTimeMillis());
                return ps.executeUpdate();
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to delete expired reservations", e);
                return 0;
            }
        });
    }

    /**
     * Gets all reservations for a specific owner (including expired — caller should filter).
     */
    public CompletableFuture<List<ChunkReservation>> getReservationsByOwner(UUID owner) {
        return supplyAsync(() -> {
            List<ChunkReservation> reservations = new ArrayList<>();
            String sql = "SELECT world, chunk_x, chunk_z, owner_uuid, reserved_at, expires_at, price_paid " +
                         "FROM chunk_reservations WHERE owner_uuid = ? AND expires_at > ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, owner.toString());
                ps.setLong(2, System.currentTimeMillis());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        reservations.add(new ChunkReservation(
                                rs.getString("world"),
                                rs.getInt("chunk_x"),
                                rs.getInt("chunk_z"),
                                UUID.fromString(rs.getString("owner_uuid")),
                                rs.getLong("reserved_at"),
                                rs.getLong("expires_at"),
                                rs.getLong("price_paid")
                        ));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load reservations by owner", e);
            }
            return reservations;
        });
    }

    /**
     * Gets recently expired reservations for a player (within the last N days).
     * Used for login notifications.
     */
    public CompletableFuture<List<ChunkReservation>> getRecentlyExpiredReservations(UUID owner, long withinMillis) {
        return supplyAsync(() -> {
            List<ChunkReservation> reservations = new ArrayList<>();
            long now = System.currentTimeMillis();
            long cutoff = now - withinMillis;
            String sql = "SELECT world, chunk_x, chunk_z, owner_uuid, reserved_at, expires_at, price_paid " +
                         "FROM chunk_reservations WHERE owner_uuid = ? AND expires_at <= ? AND expires_at > ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, owner.toString());
                ps.setLong(2, now);
                ps.setLong(3, cutoff);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        reservations.add(new ChunkReservation(
                                rs.getString("world"),
                                rs.getInt("chunk_x"),
                                rs.getInt("chunk_z"),
                                UUID.fromString(rs.getString("owner_uuid")),
                                rs.getLong("reserved_at"),
                                rs.getLong("expires_at"),
                                rs.getLong("price_paid")
                        ));
                    }
                }
            } catch (SQLException e) {
                logger.log(Level.SEVERE, "Failed to load recently expired reservations", e);
            }
            return reservations;
        });
    }
}

