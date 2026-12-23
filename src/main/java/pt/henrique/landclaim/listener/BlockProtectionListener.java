package pt.henrique.landclaim.listener;

import pt.henrique.landclaim.LandClaim;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ClaimedChunk;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.util.BoundingBox;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles block-level protection in claimed chunks:
 * break, place, buckets, explosions, fire, pistons, enderman, brittle ice.
 */
public class BlockProtectionListener implements Listener {

    private final ClaimManager claimManager;
    private final ConfigManager config;
    private final LangManager lang;

    /** Per-player cooldown to avoid spamming protection messages (actionbar). */
    private final Map<UUID, Long> messageCooldowns = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 2000;

    public BlockProtectionListener(LandClaim plugin) {
        this.claimManager = plugin.getClaimManager();
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLangManager();
    }

    // =========================================================================
    // Block Break
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-break", world, cx, cz);
        }
    }

    // =========================================================================
    // Block Place
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-build", world, cx, cz);
        }
    }

    // =========================================================================
    // Buckets
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-interact", world, cx, cz);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketEmpty(PlayerBucketEmptyEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-interact", world, cx, cz);
        }
    }

    // =========================================================================
    // Explosions — remove protected blocks from the list
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!config.isBlockExplosions()) return;
        removeProtectedBlocks(event.blockList().iterator());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!config.isBlockExplosions()) return;
        removeProtectedBlocks(event.blockList().iterator());
    }

    private void removeProtectedBlocks(Iterator<Block> blocks) {
        int minY = config.getProtectionMinY();
        while (blocks.hasNext()) {
            Block block = blocks.next();
            if (block.getY() < minY) continue; // Below protection threshold — not protected
            String world = block.getWorld().getName();
            int cx = block.getX() >> 4, cz = block.getZ() >> 4;
            if (claimManager.getClaim(world, cx, cz) != null) {
                blocks.remove();
            }
        }
    }

    // =========================================================================
    // Fire Spread & Burn
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        if (!config.isBlockFireSpread()) return;
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        if (claimManager.getClaim(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSpread(BlockSpreadEvent event) {
        if (!config.isBlockFireSpread()) return;
        // Only block fire spread, not other block spreads (e.g. mushroom, vine)
        if (event.getNewState().getType().name().contains("FIRE")) {
            Block block = event.getBlock();
            if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
            if (claimManager.getClaim(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4) != null) {
                event.setCancelled(true);
            }
        }
    }

    // =========================================================================
    // Liquid flow — stop water/lava flowing from outside INTO a claim (or from
    // another owner's claim). A source placed just outside the border can burn
    // items/mobs and wash away crops without ever triggering the bucket check.
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLiquidFlow(BlockFromToEvent event) {
        if (!config.isBlockLiquidFlow()) return;
        Block to = event.getToBlock();
        if (to.getY() < config.getProtectionMinY()) return; // Underground — free zone
        ClaimedChunk destClaim = claimManager.getClaim(
                to.getWorld().getName(), to.getX() >> 4, to.getZ() >> 4);
        if (destClaim == null) return; // flowing into free land — allowed

        Block from = event.getBlock();
        ClaimedChunk srcClaim = claimManager.getClaim(
                from.getWorld().getName(), from.getX() >> 4, from.getZ() >> 4);
        // Internal flow within the same owner's claim is fine.
        if (srcClaim != null && srcClaim.getOwner().equals(destClaim.getOwner())) return;

        event.setCancelled(true); // from outside (or another owner) into the claim
    }

    // =========================================================================
    // Ignition by player — flint & steel / fire charge lighting blocks or TNT in
    // a claim. The initial ignite isn't a right-click on a container/door, so the
    // interaction listener never sees it; catch it here.
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockIgnite(BlockIgniteEvent event) {
        if (!config.isBlockIgnite()) return;
        Player igniter = event.getPlayer();
        if (igniter == null) return; // lava/spread/lightning handled by other rules
        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        if (!claimManager.canBuild(igniter.getUniqueId(),
                block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4)) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // Piston — block pushing/pulling INTO a claimed chunk from outside
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!config.isBlockPistonGrief()) return;
        handlePiston(event.getBlock(), event.getDirection(), event.getBlocks(), event);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!config.isBlockPistonGrief()) return;
        handlePiston(event.getBlock(), event.getDirection(), event.getBlocks(), event);
    }

    private void handlePiston(Block piston, BlockFace direction, java.util.List<Block> movedBlocks, BlockEvent event) {
        String pistonWorld = piston.getWorld().getName();
        int pistonCx = piston.getX() >> 4, pistonCz = piston.getZ() >> 4;
        ClaimedChunk pistonClaim = claimManager.getClaim(pistonWorld, pistonCx, pistonCz);
        UUID pistonOwner = pistonClaim != null ? pistonClaim.getOwner() : null;
        int minY = config.getProtectionMinY();

        for (Block block : movedBlocks) {
            // Source protection: the block currently sits inside a claim.
            // Prevents a sticky piston placed OUTSIDE from pulling a claim's blocks out.
            if (block.getY() >= minY) {
                ClaimedChunk srcClaim = claimManager.getClaim(
                        block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4);
                if (srcClaim != null && (pistonOwner == null || !pistonOwner.equals(srcClaim.getOwner()))) {
                    cancelPiston(event);
                    return;
                }
            }

            // Destination protection: the block will end up inside a claim.
            // Prevents pushing blocks INTO a claim from outside.
            Block destination = block.getRelative(direction);
            // Only protect if destination is at or above the protection Y level
            if (destination.getY() < minY) continue;
            String destWorld = destination.getWorld().getName();
            int destCx = destination.getX() >> 4, destCz = destination.getZ() >> 4;

            ClaimedChunk destClaim = claimManager.getClaim(destWorld, destCx, destCz);
            if (destClaim != null) {
                // Destination is claimed — only allow if same owner as piston's chunk
                if (pistonOwner == null || !pistonOwner.equals(destClaim.getOwner())) {
                    cancelPiston(event);
                    return;
                }
            }
        }
    }

    private void cancelPiston(BlockEvent event) {
        if (event instanceof BlockPistonExtendEvent extend) {
            extend.setCancelled(true);
        } else if (event instanceof BlockPistonRetractEvent retract) {
            retract.setCancelled(true);
        }
    }

    // =========================================================================
    // Enderman Grief
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (!config.isBlockEndermanGrief()) return;
        // Mob griefing that alters blocks: enderman (pick up), ravager (crop trample),
        // wither (block break), silverfish, zombies breaking doors, etc. Players are
        // handled by break/place; only mobs are cancelled here.
        if (event.getEntity() instanceof Player) return;
        if (!(event.getEntity() instanceof org.bukkit.entity.Mob)) return;

        Block block = event.getBlock();
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone
        if (claimManager.getClaim(block.getWorld().getName(), block.getX() >> 4, block.getZ() >> 4) != null) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // Brittle Ice (from 26.4)
    // =========================================================================

    /**
     * Brittle ice cracks under whoever walks on it and breaks on the fourth crack, with
     * no BlockBreakEvent. The first three cracks name the walker and arrive here.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBrittleIceCrack(EntityChangeBlockEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.BRITTLE_ICE) return;
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone

        Player player = resolveWalker(event.getEntity());
        if (player == null) return; // mobs are handled by onEntityChangeBlock

        if (!claimManager.canBuild(player.getUniqueId(), block.getWorld().getName(),
                block.getX() >> 4, block.getZ() >> 4)) {
            event.setCancelled(true);
        }
    }

    /**
     * The break itself, and the crack it passes on to the six neighbouring blocks, only
     * fire a BlockFadeEvent with no entity. The walker is still there when it fires, on
     * this block or on the one next to it (which may be outside the claim), so the
     * entities around the block decide. Any living entity cracks it, armour stands
     * included, while the game rule mobGriefing is on. With nobody near, the ice is
     * melting from light.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBrittleIceBreak(BlockFadeEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.BRITTLE_ICE) return;
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone

        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;
        if (claimManager.getClaim(world, cx, cz) == null) return;

        boolean memberNear = false;
        boolean creatureNear = false;
        BoundingBox reach = BoundingBox.of(block).expand(1, 0, 1, 1, 1.5, 1);
        for (Entity entity : block.getWorld().getNearbyEntities(reach)) {
            Player player = resolveWalker(entity);
            if (player == null) {
                creatureNear |= entity instanceof LivingEntity;
            } else if (claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
                memberNear = true;
            } else {
                event.setCancelled(true);
                return;
            }
        }
        if (creatureNear && !memberNear && config.isBlockEndermanGrief()) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /**
     * The player whose weight is on the ice: the entity itself, or the rider of a mount.
     */
    private Player resolveWalker(Entity entity) {
        if (entity instanceof Player player) return player;
        for (Entity passenger : entity.getPassengers()) {
            if (passenger instanceof Player player) return player;
        }
        return null;
    }

    /**
     * Sends a protection action bar message with per-player cooldown to avoid spam.
     */
    private void sendProtectionMessage(Player player, String langKey, String world, int chunkX, int chunkZ) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = messageCooldowns.get(uuid);
        if (last != null && (now - last) < COOLDOWN_MS) return;
        messageCooldowns.put(uuid, now);

        ClaimedChunk claim = claimManager.getClaim(world, chunkX, chunkZ);
        if (claim == null) return;

        String ownerName = resolvePlayerName(claim.getOwner());
        Component message = lang.getMessage(player, langKey, "owner", ownerName);
        player.sendActionBar(message);
    }

    /**
     * Resolves a UUID to a player name (uses cached OfflinePlayer).
     */
    private String resolvePlayerName(UUID uuid) {
        return Bukkit.getOfflinePlayer(uuid).getName();
    }
}

