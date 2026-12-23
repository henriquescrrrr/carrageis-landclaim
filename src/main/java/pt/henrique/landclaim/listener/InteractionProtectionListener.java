package pt.henrique.landclaim.listener;

import pt.henrique.landclaim.LandClaim;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ClaimedChunk;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import io.papermc.paper.event.entity.EntityBreakByEntityEvent;
import io.papermc.paper.event.entity.EntityBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.potion.PotionEffectType;

import org.bukkit.Location;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles interaction-level protection in claimed chunks:
 * containers, doors, redstone, entity interactions, PvP, paintings/item frames.
 */
public class InteractionProtectionListener implements Listener {

    private final ClaimManager claimManager;
    private final ConfigManager config;
    private final LangManager lang;

    private final Map<UUID, Long> messageCooldowns = new ConcurrentHashMap<>();
    private static final long COOLDOWN_MS = 2000;

    /** Materials considered containers. */
    private static final Set<Material> CONTAINERS = Set.of(
            Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL,
            Material.FURNACE, Material.BLAST_FURNACE, Material.SMOKER,
            Material.HOPPER, Material.DROPPER, Material.DISPENSER,
            Material.BREWING_STAND, Material.BEACON,
            Material.DECORATED_POT, Material.CRAFTER, Material.CHISELED_BOOKSHELF
    );

    public InteractionProtectionListener(LandClaim plugin) {
        this.claimManager = plugin.getClaimManager();
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLangManager();
    }

    // =========================================================================
    // Player Interact (blocks)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;

        Block block = event.getClickedBlock();
        if (block == null) return;
        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone

        Player player = event.getPlayer();
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        Material type = block.getType();

        // Containers
        if (isContainer(type) || block.getState() instanceof InventoryHolder) {
            if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
                event.setCancelled(true);
                sendProtectionMessage(player, "protection-container", world, cx, cz);
                return;
            }
        }

        // Shulker boxes (all colors)
        if (type.name().contains("SHULKER_BOX")) {
            if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
                event.setCancelled(true);
                sendProtectionMessage(player, "protection-container", world, cx, cz);
                return;
            }
        }

        // Doors, trapdoors, fence gates
        if (isDoor(type)) {
            if (!config.isAllowDoorInteraction()) {
                if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
                    event.setCancelled(true);
                    sendProtectionMessage(player, "protection-interact", world, cx, cz);
                    return;
                }
            }
        }

        // Buttons, levers
        if (isRedstone(type)) {
            if (!config.isAllowRedstoneInteraction()) {
                if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
                    event.setCancelled(true);
                    sendProtectionMessage(player, "protection-interact", world, cx, cz);
                    return;
                }
            }
        }
    }

    // =========================================================================
    // Hopper / hopper-minecart theft — items moving OUT of a claimed container
    // into a container that isn't owned by the same claim owner. Covers the
    // classic "place a hopper under/next to someone's chest and drain it" (and
    // hopper-minecart) bypass, which no interaction check can catch because no
    // player right-clicks. Fires very often, so it fast-exits before any work.
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        // Only care about transfers leaving a protected source. If the source
        // container sits in a claim and the destination is not the same owner's,
        // this is a drain — cancel it.
        Location src = holderLocation(event.getSource());
        if (src == null || src.getBlockY() < config.getProtectionMinY()) return;

        ClaimedChunk srcClaim = claimManager.getClaim(
                src.getWorld().getName(), src.getBlockX() >> 4, src.getBlockZ() >> 4);
        if (srcClaim == null) return; // source not protected — nothing to steal

        Location dst = holderLocation(event.getDestination());
        if (dst != null) {
            ClaimedChunk dstClaim = claimManager.getClaim(
                    dst.getWorld().getName(), dst.getBlockX() >> 4, dst.getBlockZ() >> 4);
            // Same-owner transfer (owner's own hopper line inside their claim) is fine.
            if (dstClaim != null && dstClaim.getOwner().equals(srcClaim.getOwner())) return;
        }

        // Destination is unclaimed or owned by someone else → drain out of the claim.
        event.setCancelled(true);
    }

    /**
     * Resolves the world location of an inventory's holder (block container or a
     * vehicle such as a hopper-minecart). Returns null if it has no location.
     */
    private Location holderLocation(Inventory inventory) {
        InventoryHolder holder = inventory.getHolder();
        if (holder instanceof org.bukkit.block.BlockState state) {
            return state.getLocation();
        }
        if (holder instanceof org.bukkit.entity.Entity entity) {
            return entity.getLocation();
        }
        Location loc = inventory.getLocation();
        return loc;
    }

    // =========================================================================
    // Farmland trample (crop protection)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFarmlandTrample(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.PHYSICAL) return;

        Block block = event.getClickedBlock();
        if (block == null) return;

        Material type = block.getType();

        // Farmland/turtle-egg trampling is always grief. Pressure plates and tripwire
        // are redstone triggers fired via PHYSICAL (never RIGHT_CLICK), so honour the
        // same allow-redstone-interaction toggle the config comment promises for them.
        boolean trample = (type == Material.FARMLAND || type == Material.TURTLE_EGG);
        boolean redstonePhysical = !config.isAllowRedstoneInteraction()
                && (Tag.PRESSURE_PLATES.isTagged(type) || type == Material.TRIPWIRE);
        if (!trample && !redstonePhysical) return;

        if (block.getY() < config.getProtectionMinY()) return; // Underground — free zone

        Player player = event.getPlayer();
        String world = block.getWorld().getName();
        int cx = block.getX() >> 4, cz = block.getZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
        }
    }

    // =========================================================================
    // Entity Interaction (armor stands, item frames, cushions)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Entity entity = event.getRightClicked();
        // Sitting on a cushion is a right-click on the cushion entity.
        if (!(entity instanceof ArmorStand) && !(entity instanceof ItemFrame)
                && !(entity instanceof Cushion)) return;

        if (entity.getLocation().getBlockY() < config.getProtectionMinY()) return; // Underground — free zone

        Player player = event.getPlayer();
        String world = entity.getWorld().getName();
        int cx = entity.getLocation().getBlockX() >> 4;
        int cz = entity.getLocation().getBlockZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-interact", world, cx, cz);
        }
    }

    // =========================================================================
    // PvP in claims
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!config.isBlockPvpInClaims()) return;

        // Resolve attacker — could be direct hit or projectile
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;

        // Victim must be a player
        if (!(event.getEntity() instanceof Player victim)) return;

        if (isPvpBlocked(attacker, victim)) {
            event.setCancelled(true);
            sendCooldownActionBar(attacker, lang.getMessage(attacker, "protection-pvp"));
        }
    }

    /**
     * Freezing (26.4) is the only brewable effect that kills over time, and its damage has
     * no attacker, so onEntityDamageByEntity never sees it. The potion is stopped instead,
     * when a splash, a lingering cloud or a tipped arrow would apply it.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFreezingApplied(EntityPotionEffectEvent event) {
        if (!config.isBlockPvpInClaims()) return;
        if (event.getNewEffect() == null || !event.getModifiedType().equals(PotionEffectType.FREEZING)) return;
        if (!(event.getEntity() instanceof Player victim)) return;

        Player attacker = switch (event.getCause()) {
            case POTION_SPLASH, ARROW -> event.getSource() instanceof Player p ? p : null;
            case AREA_EFFECT_CLOUD -> event.getSource() instanceof AreaEffectCloud cloud
                    && cloud.getSource() instanceof Player p ? p : null;
            default -> null;
        };
        if (attacker == null || attacker.equals(victim)) return;

        if (isPvpBlocked(attacker, victim)) {
            event.setCancelled(true);
            sendCooldownActionBar(attacker, lang.getMessage(attacker, "protection-pvp"));
        }
    }

    /**
     * True if either player is in a claimed chunk.
     */
    private boolean isPvpBlocked(Player attacker, Player victim) {
        String attackerWorld = attacker.getWorld().getName();
        int aCx = attacker.getLocation().getBlockX() >> 4;
        int aCz = attacker.getLocation().getBlockZ() >> 4;

        String victimWorld = victim.getWorld().getName();
        int vCx = victim.getLocation().getBlockX() >> 4;
        int vCz = victim.getLocation().getBlockZ() >> 4;

        boolean attackerInClaim = claimManager.getClaim(attackerWorld, aCx, aCz) != null;
        boolean victimInClaim = claimManager.getClaim(victimWorld, vCx, vCz) != null;

        return attackerInClaim || victimInClaim;
    }

    // =========================================================================
    // Entity grief / theft protection (armor stands, item frames, vehicles)
    // Covers destruction that is NOT a "hanging break" — e.g. punching an armor
    // stand to drop its gear, shooting an item frame to pop out its item, or
    // breaking a (chest) minecart/boat to steal its contents. Independent of the
    // PvP toggle.
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityGriefProtect(EntityDamageByEntityEvent event) {
        Entity victim = event.getEntity();
        if (victim instanceof Player) return; // player victims are handled by the PvP logic above
        if (!isProtectedProperty(victim)) return;

        if (victim.getLocation().getBlockY() < config.getProtectionMinY()) return; // Underground — free zone

        String world = victim.getWorld().getName();
        int cx = victim.getLocation().getBlockX() >> 4;
        int cz = victim.getLocation().getBlockZ() >> 4;
        boolean inClaim = claimManager.getClaim(world, cx, cz) != null;

        // Explosions (TNT, creeper, end crystal, …) pop item frames / destroy armor
        // stands and drop their contents with no player as the direct damager. If the
        // property is in a claim and explosion protection is on, block it outright.
        if (isExplosionDamage(event)) {
            if (inClaim && config.isBlockExplosions()) {
                event.setCancelled(true);
            }
            return;
        }

        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null) return;

        if (!inClaim) return;
        if (!claimManager.canBuild(attacker.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(attacker, "protection-break", world, cx, cz);
        }
    }

    /**
     * True if this damage came from an explosion.
     * <p>
     * The damage cause is checked first because explosion sources can no longer be
     * enumerated by type: 26.2 added the EXPLOSIVE sulfur cube archetype, a mob that
     * detonates with power 3 on a 120-tick fuse and is neither {@link Explosive} nor
     * {@link Creeper}, so a type whitelist would let it pop item frames and armour
     * stands inside a claim that a creeper cannot touch. Blocks are already covered,
     * because {@code BlockProtectionListener.onEntityExplode} filters
     * {@code EntityExplodeEvent} without an entity-type test, but entity damage
     * arrives here instead.
     * <p>
     * The type test is kept for the direct (non-explosion) hit of an explosive
     * projectile, which carries its own damage cause.
     */
    private boolean isExplosionDamage(EntityDamageByEntityEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION
                || cause == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION) {
            return true;
        }
        Entity damager = event.getDamager();
        return damager instanceof Explosive
                || damager instanceof Creeper
                || damager instanceof org.bukkit.entity.minecart.ExplosiveMinecart;
    }

    /**
     * Entities that represent player-placed property and must be protected from
     * destruction/theft inside claims.
     */
    private boolean isProtectedProperty(Entity entity) {
        return entity instanceof ArmorStand
                || entity instanceof ItemFrame
                || entity instanceof Painting
                || entity instanceof Minecart
                || entity instanceof Boat
                || entity instanceof Cushion;
    }

    // =========================================================================
    // Placed entities (armor stands, boats, minecarts, end crystals, cushions)
    // =========================================================================

    /**
     * Placing an entity from an item is building. Without this an outsider could fill
     * a claim with cushions or armor stands, or set an end crystal inside it.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;

        Location loc = event.getEntity().getLocation();
        if (loc.getBlockY() < config.getProtectionMinY()) return; // Underground — free zone

        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-build", world, cx, cz);
        }
    }

    // =========================================================================
    // Block-attached entities that are not hanging (cushions, from 26.3)
    // =========================================================================

    /**
     * Cushions break on any hit, projectiles included, and Paper reports that through
     * {@link EntityBreakEvent} rather than the hanging-break events, which only cover
     * paintings and item frames. {@link EntityBreakByEntityEvent} shares this handler list.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityBreak(EntityBreakEvent event) {
        Entity entity = event.getEntity();
        Location loc = entity.getLocation();
        if (loc.getBlockY() < config.getProtectionMinY()) return; // Underground — free zone

        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4, cz = loc.getBlockZ() >> 4;
        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null) return;

        if (event.getCause() == EntityBreakEvent.RemoveCause.EXPLOSION) {
            if (config.isBlockExplosions()) event.setCancelled(true);
            return;
        }

        if (!(event instanceof EntityBreakByEntityEvent byEntity)) return;
        Player player = resolveAttacker(byEntity.getRemover());
        if (player == null) return;
        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-break", world, cx, cz);
        }
    }

    // =========================================================================
    // Hanging entities (paintings, item frames broken by players)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        Player player = resolveAttacker(event.getRemover());
        if (player == null) return;

        Entity hanging = event.getEntity();
        if (hanging.getLocation().getBlockY() < config.getProtectionMinY()) return; // Underground — free zone

        String world = hanging.getWorld().getName();
        int cx = hanging.getLocation().getBlockX() >> 4;
        int cz = hanging.getLocation().getBlockZ() >> 4;

        if (!claimManager.canBuild(player.getUniqueId(), world, cx, cz)) {
            event.setCancelled(true);
            sendProtectionMessage(player, "protection-break", world, cx, cz);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private boolean isContainer(Material type) {
        return CONTAINERS.contains(type);
    }

    private boolean isDoor(Material type) {
        return Tag.DOORS.isTagged(type)
                || Tag.TRAPDOORS.isTagged(type)
                || Tag.FENCE_GATES.isTagged(type);
    }

    private boolean isRedstone(Material type) {
        return Tag.BUTTONS.isTagged(type)
                || type == Material.LEVER;
    }

    /**
     * Resolves the attacking player from a damager entity (handles projectiles).
     */
    private Player resolveAttacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    private void sendProtectionMessage(Player player, String langKey, String world, int chunkX, int chunkZ) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = messageCooldowns.get(uuid);
        if (last != null && (now - last) < COOLDOWN_MS) return;
        messageCooldowns.put(uuid, now);

        ClaimedChunk claim = claimManager.getClaim(world, chunkX, chunkZ);
        if (claim == null) return;

        String ownerName = Bukkit.getOfflinePlayer(claim.getOwner()).getName();
        player.sendActionBar(lang.getMessage(player, langKey, "owner", ownerName));
    }

    private void sendCooldownActionBar(Player player, Component message) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = messageCooldowns.get(uuid);
        if (last != null && (now - last) < COOLDOWN_MS) return;
        messageCooldowns.put(uuid, now);
        player.sendActionBar(message);
    }
}

