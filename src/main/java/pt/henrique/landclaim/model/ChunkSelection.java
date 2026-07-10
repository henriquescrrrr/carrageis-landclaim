package pt.henrique.landclaim.model;

/**
 * Represents a single chunk selected during a multi-chunk claim purchase.
 *
 * @param chunkX   chunk X coordinate
 * @param chunkZ   chunk Z coordinate
 * @param price    base price for this chunk (before discounts)
 * @param discount discount amount applied (adjacency/bulk discounts)
 */
public record ChunkSelection(int chunkX, int chunkZ, double price, double discount) {

    /**
     * Returns the final price after discount.
     */
    public double finalPrice() {
        return Math.max(0.0, price - discount);
    }
}

