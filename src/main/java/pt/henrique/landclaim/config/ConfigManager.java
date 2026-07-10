package pt.henrique.landclaim.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public class ConfigManager {

    private final JavaPlugin plugin;

    // General
    private String language;
    private boolean debug;

    // Economy
    private String economyMode;
    private List<String> economyPriority;

    // Claims
    private double claimPrice;
    private String priceMode;
    private double priceMultiplier;
    private double unclaimRefund;
    private int maxClaims;
    private int maxSelection;
    private List<String> disabledWorlds;
    private int protectionMinY;

    // Preview
    private int previewTimeoutSeconds;
    private int previewMaxDistanceChunks;
    private int previewParticleIntervalTicks;
    private int previewColorR, previewColorG, previewColorB;
    private int selectedColorR, selectedColorG, selectedColorB;
    private int confirmedColorR, confirmedColorG, confirmedColorB;

    // Protection
    private boolean blockExplosions;
    private boolean blockFireSpread;
    private boolean blockLiquidFlow;
    private boolean blockIgnite;
    private boolean blockPistonGrief;
    private boolean blockEndermanGrief;
    private boolean allowDoorInteraction;
    private boolean allowRedstoneInteraction;
    private boolean allowMobSpawning;
    private boolean blockPvpInClaims;

    // Particles
    private boolean particlesEnabled;
    private int particlesDurationSeconds;
    private String particleType;
    private int dustColorR;
    private int dustColorG;
    private int dustColorB;
    private float dustSize;
    private double particleSpacing;
    private int particleYRange;

    // Factions
    private boolean factionsEnabled;
    private boolean factionsAutoTrustMembers;

    // Reservations
    private boolean reservationEnabled;
    private double reservationPrice;
    private int reservationExpiryDays;
    private int maxReservations;
    private boolean subtractReservationFromClaim;
    private double unreserveRefund;

    // Discounts
    private boolean adjacencyDiscountEnabled;
    private double adjacencyDiscountRate;
    private boolean bulkDiscountEnabled;
    private int bulkDiscountThreshold;
    private double bulkDiscountRate;
    private double maxDiscountRate;

    // Admin
    private String adminPermission;

    public ConfigManager(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration config = plugin.getConfig();

        // General
        language = config.getString("language", "pt_PT");
        debug = config.getBoolean("debug", false);

        // Economy
        economyMode = config.getString("economy.mode", "AUTO");
        economyPriority = config.getStringList("economy.priority");
        if (economyPriority.isEmpty()) {
            economyPriority = List.of("MULTIBANK", "VAULT");
        }

        // Claims
        claimPrice = config.getDouble("claims.price", 150000.0);
        priceMode = config.getString("claims.price-mode", "FLAT");
        priceMultiplier = config.getDouble("claims.price-multiplier", 0.1);
        unclaimRefund = config.getDouble("claims.unclaim-refund", 0.0);
        maxClaims = config.getInt("claims.max-claims", 5);
        maxSelection = config.getInt("claims.max-selection", 9);
        disabledWorlds = config.getStringList("claims.disabled-worlds");
        protectionMinY = config.getInt("claims.protection-min-y", -64);

        // Preview
        previewTimeoutSeconds = config.getInt("claims.preview.timeout-seconds", 60);
        previewMaxDistanceChunks = config.getInt("claims.preview.max-distance-chunks", 5);
        previewParticleIntervalTicks = config.getInt("claims.preview.particle-interval-ticks", 10);
        previewColorR = config.getInt("claims.preview-particles.preview-color.r", 0);
        previewColorG = config.getInt("claims.preview-particles.preview-color.g", 255);
        previewColorB = config.getInt("claims.preview-particles.preview-color.b", 0);
        selectedColorR = config.getInt("claims.preview-particles.selected-color.r", 255);
        selectedColorG = config.getInt("claims.preview-particles.selected-color.g", 255);
        selectedColorB = config.getInt("claims.preview-particles.selected-color.b", 0);
        confirmedColorR = config.getInt("claims.preview-particles.confirmed-color.r", 0);
        confirmedColorG = config.getInt("claims.preview-particles.confirmed-color.g", 255);
        confirmedColorB = config.getInt("claims.preview-particles.confirmed-color.b", 100);

        // Protection
        blockExplosions = config.getBoolean("protection.block-explosions", true);
        blockFireSpread = config.getBoolean("protection.block-fire-spread", true);
        blockLiquidFlow = config.getBoolean("protection.block-liquid-flow", true);
        blockIgnite = config.getBoolean("protection.block-ignite", true);
        blockPistonGrief = config.getBoolean("protection.block-piston-grief", true);
        blockEndermanGrief = config.getBoolean("protection.block-enderman-grief", true);
        allowDoorInteraction = config.getBoolean("protection.allow-door-interaction", true);
        allowRedstoneInteraction = config.getBoolean("protection.allow-redstone-interaction", true);
        allowMobSpawning = config.getBoolean("protection.allow-mob-spawning", true);
        blockPvpInClaims = config.getBoolean("protection.block-pvp-in-claims", false);

        // Particles
        particlesEnabled = config.getBoolean("particles.enabled", true);
        particlesDurationSeconds = config.getInt("particles.duration-seconds", 3);
        particleType = config.getString("particles.particle-type", "DUST");
        dustColorR = config.getInt("particles.dust-color.r", 255);
        dustColorG = config.getInt("particles.dust-color.g", 50);
        dustColorB = config.getInt("particles.dust-color.b", 50);
        dustSize = (float) config.getDouble("particles.dust-size", 1.0);
        particleSpacing = config.getDouble("particles.spacing", 0.5);
        particleYRange = config.getInt("particles.y-range", 2);

        // Factions
        factionsEnabled = config.getBoolean("factions.enabled", false);
        factionsAutoTrustMembers = config.getBoolean("factions.auto-trust-members", true);

        // Reservations
        reservationEnabled = config.getBoolean("claims.reservation.enabled", true);
        reservationPrice = config.getDouble("claims.reservation.price", 5000.0);
        reservationExpiryDays = config.getInt("claims.reservation.expiry-days", 7);
        maxReservations = config.getInt("claims.reservation.max-reservations", 9);
        subtractReservationFromClaim = config.getBoolean("claims.reservation.subtract-from-claim-price", true);
        unreserveRefund = config.getDouble("claims.reservation.unreserve-refund", 0.0);

        // Discounts
        adjacencyDiscountEnabled = config.getBoolean("claims.discounts.adjacency-enabled", true);
        adjacencyDiscountRate = config.getDouble("claims.discounts.adjacency-rate", 0.10);
        bulkDiscountEnabled = config.getBoolean("claims.discounts.bulk-enabled", true);
        bulkDiscountThreshold = config.getInt("claims.discounts.bulk-threshold", 4);
        bulkDiscountRate = config.getDouble("claims.discounts.bulk-rate", 0.05);
        maxDiscountRate = config.getDouble("claims.discounts.max-discount-rate", 0.25);

        // Admin
        adminPermission = config.getString("admin.permission", "landclaim.admin");
    }

    // --- Getters ---

    public String getLanguage() { return language; }
    public boolean isDebug() { return debug; }

    public String getEconomyMode() { return economyMode; }
    public List<String> getEconomyPriority() { return economyPriority; }

    public double getClaimPrice() { return claimPrice; }
    public String getPriceMode() { return priceMode; }
    public double getPriceMultiplier() { return priceMultiplier; }
    public double getUnclaimRefund() { return unclaimRefund; }
    public int getMaxClaims() { return maxClaims; }
    public int getMaxSelection() { return maxSelection; }
    public List<String> getDisabledWorlds() { return disabledWorlds; }
    public int getProtectionMinY() { return protectionMinY; }

    // Preview getters
    public int getPreviewTimeoutSeconds() { return previewTimeoutSeconds; }
    public int getPreviewMaxDistanceChunks() { return previewMaxDistanceChunks; }
    public int getPreviewParticleIntervalTicks() { return previewParticleIntervalTicks; }
    public int getPreviewColorR() { return previewColorR; }
    public int getPreviewColorG() { return previewColorG; }
    public int getPreviewColorB() { return previewColorB; }
    public int getSelectedColorR() { return selectedColorR; }
    public int getSelectedColorG() { return selectedColorG; }
    public int getSelectedColorB() { return selectedColorB; }
    public int getConfirmedColorR() { return confirmedColorR; }
    public int getConfirmedColorG() { return confirmedColorG; }
    public int getConfirmedColorB() { return confirmedColorB; }

    /**
     * Calculates the price for the next claim based on the configured pricing mode.
     * @param currentClaimCount the number of claims the player currently has
     * @return the price for the next claim
     */
    public double calculateClaimPrice(int currentClaimCount) {
        if (priceMode.equalsIgnoreCase("MULTIPLIER")) {
            return claimPrice * (1.0 + (currentClaimCount * priceMultiplier));
        }
        return claimPrice;
    }

    /**
     * Calculates the refund amount for unclaiming a chunk.
     * @param pricePaid the original price paid (or recalculated based on current claim count)
     * @return the refund amount
     */
    public double calculateRefund(double pricePaid) {
        return pricePaid * unclaimRefund;
    }

    public boolean isBlockExplosions() { return blockExplosions; }
    public boolean isBlockFireSpread() { return blockFireSpread; }
    public boolean isBlockLiquidFlow() { return blockLiquidFlow; }
    public boolean isBlockIgnite() { return blockIgnite; }
    public boolean isBlockPistonGrief() { return blockPistonGrief; }
    public boolean isBlockEndermanGrief() { return blockEndermanGrief; }
    public boolean isAllowDoorInteraction() { return allowDoorInteraction; }
    public boolean isAllowRedstoneInteraction() { return allowRedstoneInteraction; }
    public boolean isAllowMobSpawning() { return allowMobSpawning; }
    public boolean isBlockPvpInClaims() { return blockPvpInClaims; }

    public boolean isParticlesEnabled() { return particlesEnabled; }
    public int getParticlesDurationSeconds() { return particlesDurationSeconds; }
    public String getParticleType() { return particleType; }
    public int getDustColorR() { return dustColorR; }
    public int getDustColorG() { return dustColorG; }
    public int getDustColorB() { return dustColorB; }
    public float getDustSize() { return dustSize; }
    public double getParticleSpacing() { return particleSpacing; }
    public int getParticleYRange() { return particleYRange; }

    public boolean isFactionsEnabled() { return factionsEnabled; }
    public boolean isFactionsAutoTrustMembers() { return factionsAutoTrustMembers; }

    // Reservation getters
    public boolean isReservationEnabled() { return reservationEnabled; }
    public double getReservationPrice() { return reservationPrice; }
    public int getReservationExpiryDays() { return reservationExpiryDays; }
    public int getMaxReservations() { return maxReservations; }
    public boolean isSubtractReservationFromClaim() { return subtractReservationFromClaim; }
    public double getUnreserveRefund() { return unreserveRefund; }

    // Discount getters
    public boolean isAdjacencyDiscountEnabled() { return adjacencyDiscountEnabled; }
    public double getAdjacencyDiscountRate() { return adjacencyDiscountRate; }
    public boolean isBulkDiscountEnabled() { return bulkDiscountEnabled; }
    public int getBulkDiscountThreshold() { return bulkDiscountThreshold; }
    public double getBulkDiscountRate() { return bulkDiscountRate; }
    public double getMaxDiscountRate() { return maxDiscountRate; }

    /**
     * Calculates the discount rate for a chunk, capped at max-discount-rate.
     * @param adjacentToOwned true if chunk is adjacent to an existing claim or selected chunk
     * @param selectionCount total chunks in the current selection (for bulk discount)
     * @return discount rate (0.0 to maxDiscountRate)
     */
    public double calculateDiscountRate(boolean adjacentToOwned, int selectionCount) {
        double rate = 0.0;
        if (adjacencyDiscountEnabled && adjacentToOwned) {
            rate += adjacencyDiscountRate;
        }
        if (bulkDiscountEnabled && selectionCount >= bulkDiscountThreshold) {
            rate += bulkDiscountRate;
        }
        return Math.min(rate, maxDiscountRate);
    }

    public String getAdminPermission() { return adminPermission; }
}

