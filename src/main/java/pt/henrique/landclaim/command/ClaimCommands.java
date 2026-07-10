package pt.henrique.landclaim.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import pt.henrique.landclaim.LandClaim;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.economy.EconomyManager;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ChunkReservation;
import pt.henrique.landclaim.model.ChunkSelection;
import pt.henrique.landclaim.model.ClaimPreview;
import pt.henrique.landclaim.model.ClaimedChunk;
import pt.henrique.landclaim.model.PlayerClaimData;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Registers all LandClaim commands via Brigadier (Paper LifecycleEvents.COMMANDS).
 */
@SuppressWarnings("UnstableApiUsage")
public class ClaimCommands {

    private final LandClaim plugin;
    private final ClaimManager claimManager;
    private final ConfigManager config;
    private final LangManager lang;
    private final EconomyManager economy;

    public ClaimCommands(LandClaim plugin) {
        this.plugin = plugin;
        this.claimManager = plugin.getClaimManager();
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLangManager();
        this.economy = plugin.getEconomyManager();
    }

    /**
     * Registers all commands via the Paper lifecycle event system.
     */
    public void register() {
        LifecycleEventManager<Plugin> lifecycleManager = plugin.getLifecycleManager();
        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            final Commands commands = event.registrar();

            // /claim — claim chunk or toggle particles
            commands.register(
                    buildClaimCommand(),
                    "Claim the chunk you're standing in",
                    List.of("lc")
            );

            // /unclaim
            commands.register(
                    buildUnclaimCommand(),
                    "Unclaim the chunk you're standing in"
            );

            // /claims
            commands.register(
                    buildClaimsListCommand(),
                    "List all your claimed chunks"
            );

            // /claiminfo
            commands.register(
                    buildClaimInfoCommand(),
                    "Show info about the current chunk"
            );

            // /trust <player>
            commands.register(
                    buildTrustCommand(),
                    "Trust a player in the current chunk"
            );

            // /untrust <player>
            commands.register(
                    buildUntrustCommand(),
                    "Remove trust from a player in the current chunk"
            );

            // /trustall <player>
            commands.register(
                    buildTrustAllCommand(),
                    "Trust a player in all your chunks"
            );

            // /untrustall <player>
            commands.register(
                    buildUntrustAllCommand(),
                    "Remove global trust from a player"
            );

            // /trustlist
            commands.register(
                    buildTrustListCommand(),
                    "List trusted players in the current chunk"
            );

            // /claimadmin
            commands.register(
                    buildClaimAdminCommand(),
                    "Admin commands for LandClaim"
            );
        });
    }

    // =========================================================================
    // /claim [particles|select|confirm|cancel|remove]
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildClaimCommand() {
        return Commands.literal("claim")
                .then(Commands.literal("particles")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            boolean nowEnabled = claimManager.toggleParticles(player.getUniqueId());
                            player.sendMessage(lang.getMessage(player, nowEnabled ? "particles-on" : "particles-off"));
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("select")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimSelect(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("confirm")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimConfirm(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("cancel")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimCancel(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("remove")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimRemove(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("reserve")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimReserve(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("unreserve")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimUnreserve(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .then(Commands.literal("reservations")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            handleClaimReservations(player);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                        return 0;
                    }
                    handleClaimPreview(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    /**
     * /claim — enters preview mode. Particles follow the player's chunk.
     */
    private void handleClaimPreview(Player player) {
        UUID uuid = player.getUniqueId();

        // Already previewing?
        if (claimManager.hasPreview(uuid)) {
            player.sendMessage(lang.getMessage(player, "claim-already-previewing"));
            return;
        }

        // Start preview
        claimManager.startPreview(player);
        player.sendMessage(lang.getMessage(player, "claim-preview-start"));
        player.sendMessage(lang.getMessage(player, "claim-preview-instructions"));
    }

    /**
     * /claim select — adds the current chunk to the selection list.
     */
    private void handleClaimSelect(Player player) {
        UUID uuid = player.getUniqueId();
        ClaimPreview preview = claimManager.getPreview(uuid);
        if (preview == null) {
            player.sendMessage(lang.getMessage(player, "claim-not-previewing"));
            return;
        }

        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        // Validate: disabled world
        if (config.getDisabledWorlds().contains(world)) {
            player.sendMessage(lang.getMessage(player, "claim-disabled-world"));
            return;
        }

        // Validate: already claimed by someone
        ClaimedChunk existing = claimManager.getClaim(world, cx, cz);
        if (existing != null) {
            String ownerName = resolvePlayerName(existing.getOwner());
            player.sendMessage(lang.getMessage(player, "claim-already-claimed", "owner", ownerName));
            return;
        }

        // Validate: reserved by someone else
        ChunkReservation reservation = claimManager.getReservation(world, cx, cz);
        if (reservation != null && !reservation.getOwner().equals(uuid)) {
            String reserverName = resolvePlayerName(reservation.getOwner());
            player.sendMessage(lang.getMessage(player, "claim-reserved-by-other", "player", reserverName));
            return;
        }

        // Validate: already in current selection
        if (preview.isChunkSelected(cx, cz)) {
            player.sendMessage(lang.getMessage(player, "claim-already-selected"));
            return;
        }

        // Validate: max selection limit
        int maxSelection = config.getMaxSelection();
        if (preview.getSelectionCount() >= maxSelection) {
            player.sendMessage(lang.getMessage(player, "claim-max-selection",
                    "max", String.valueOf(maxSelection)));
            return;
        }

        // Validate: max total claims (existing + pending selections)
        int currentCount = claimManager.getClaimCount(uuid);
        int pendingCount = preview.getSelectionCount();
        int maxClaims = config.getMaxClaims();
        if (maxClaims > 0 && (currentCount + pendingCount) >= maxClaims && !player.hasPermission("landclaim.unlimited")) {
            player.sendMessage(lang.getMessage(player, "claim-max-reached", "max", String.valueOf(maxClaims)));
            return;
        }

        // Calculate price for this chunk (based on existing + pending claims)
        double price = config.calculateClaimPrice(currentCount + pendingCount);

        // Calculate adjacency discount: check if chunk borders an existing claim or another selected chunk
        boolean adjacentToOwned = isAdjacentToOwnedOrSelected(uuid, world, cx, cz, preview);
        int selectionCountForDiscount = preview.getSelectionCount() + 1; // +1 including this one
        double discountRate = config.calculateDiscountRate(adjacentToOwned, selectionCountForDiscount);
        double discount = price * discountRate;

        // Add to selection
        ChunkSelection selection = new ChunkSelection(cx, cz, price, discount);
        preview.addSelection(selection);

        // Send summary messages
        double totalPrice = preview.getTotalPrice();
        int count = preview.getSelectionCount();

        player.sendMessage(lang.getMessage(player, "claim-selected",
                "x", String.valueOf(cx),
                "z", String.valueOf(cz)));

        // Show discount info if applicable
        if (discount > 0) {
            player.sendMessage(lang.getMessage(player, "claim-discount-applied",
                    "discount", economy.format(discount),
                    "rate", String.format("%.0f%%", discountRate * 100)));
        }

        player.sendMessage(lang.getMessage(player, "claim-selection-summary",
                "price", economy.format(selection.finalPrice()),
                "total", economy.format(totalPrice),
                "count", String.valueOf(count),
                "max", String.valueOf(maxSelection)));
        player.sendMessage(lang.getMessage(player, "claim-selection-instructions"));
    }

    /**
     * /claim confirm — purchases all selected chunks at once.
     * Handles reservation discounts: if the player reserved a chunk, they pay only the difference.
     */
    private void handleClaimConfirm(Player player) {
        UUID uuid = player.getUniqueId();
        ClaimPreview preview = claimManager.getPreview(uuid);
        if (preview == null) {
            player.sendMessage(lang.getMessage(player, "claim-not-previewing"));
            return;
        }
        if (!preview.hasSelections()) {
            player.sendMessage(lang.getMessage(player, "claim-not-selected"));
            return;
        }

        // Idempotency guard: payment is async, so a second /claim confirm (or a macro
        // double-tap) could otherwise re-enter this flow during the payment window and
        // double-charge the player / bypass max-claims. The first caller wins; the rest bail.
        if (!preview.beginConfirm()) {
            return;
        }

        String world = preview.getWorld();
        // Snapshot the selection NOW. getSelectedChunks() returns a live view over the
        // preview's internal list, and the payment below is async — without this copy a
        // player could `/claim select` more chunks during the payment window and have them
        // claimed for free by finalizeMultiClaim (which runs later in the async callback).
        List<ChunkSelection> selections = new ArrayList<>(preview.getSelectedChunks());

        // Re-validate all selected chunks (someone might have claimed or reserved them during selection)
        for (ChunkSelection sel : selections) {
            ClaimedChunk existing = claimManager.getClaim(world, sel.chunkX(), sel.chunkZ());
            if (existing != null) {
                String ownerName = resolvePlayerName(existing.getOwner());
                player.sendMessage(lang.getMessage(player, "claim-already-claimed", "owner", ownerName));
                claimManager.cancelPreview(uuid);
                return;
            }

            // Check if reserved by someone else
            ChunkReservation reservation = claimManager.getReservation(world, sel.chunkX(), sel.chunkZ());
            if (reservation != null && !reservation.getOwner().equals(uuid)) {
                String reserverName = resolvePlayerName(reservation.getOwner());
                player.sendMessage(lang.getMessage(player, "claim-reserved-by-other", "player", reserverName));
                claimManager.cancelPreview(uuid);
                return;
            }
        }

        // Calculate total price, applying reservation discounts where applicable
        double totalPrice = 0;
        double totalReservationDiscount = 0;
        boolean subtractReservation = config.isSubtractReservationFromClaim();

        for (ChunkSelection sel : selections) {
            double chunkPrice = sel.finalPrice();
            if (subtractReservation) {
                ChunkReservation reservation = claimManager.getReservation(world, sel.chunkX(), sel.chunkZ());
                if (reservation != null && reservation.getOwner().equals(uuid)) {
                    double reservationPaid = reservation.getPricePaid() / 100.0; // cents → currency
                    double discount = Math.min(reservationPaid, chunkPrice);
                    chunkPrice -= discount;
                    totalReservationDiscount += discount;
                }
            }
            totalPrice += chunkPrice;
        }

        final double finalTotalPrice = totalPrice;
        final double finalDiscount = totalReservationDiscount;
        int count = selections.size();

        // Enforce max-claims for the whole batch up-front (select only checks incrementally,
        // so a fast selection could otherwise slip past the cap). No charge happens on failure.
        int maxClaims = config.getMaxClaims();
        if (maxClaims > 0 && !player.hasPermission("landclaim.unlimited")
                && (claimManager.getClaimCount(uuid) + count) > maxClaims) {
            player.sendMessage(lang.getMessage(player, "claim-max-reached", "max", String.valueOf(maxClaims)));
            claimManager.cancelPreview(uuid);
            return;
        }

        if (economy.isAvailable()) {
            String description = "LandClaim: Purchase " + count + " chunk(s) in " + world;
            economy.withdraw(uuid, finalTotalPrice, description)
                    .thenAccept(success -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!success) {
                            player.sendMessage(lang.getMessage(player, "claim-not-enough-money",
                                    "price", economy.format(finalTotalPrice),
                                    "balance", "insufficient"));
                            return;
                        }
                        // Re-validate after the async payment: a chunk in the batch may have been
                        // claimed by someone else in the meantime, or the player's claim count may
                        // have grown. If anything is now invalid, refund and claim nothing (atomic).
                        String invalidOwner = firstInvalidSelection(uuid, world, selections);
                        if (invalidOwner != null
                                || (maxClaims > 0 && !player.hasPermission("landclaim.unlimited")
                                    && (claimManager.getClaimCount(uuid) + count) > maxClaims)) {
                            economy.deposit(uuid, finalTotalPrice,
                                    "LandClaim: Refund (purchase no longer valid)");
                            player.sendMessage(invalidOwner != null
                                    ? lang.getMessage(player, "claim-already-claimed", "owner", invalidOwner)
                                    : lang.getMessage(player, "claim-max-reached", "max", String.valueOf(maxClaims)));
                            claimManager.cancelPreview(uuid);
                            return;
                        }
                        finalizeMultiClaim(player, uuid, world, selections, finalTotalPrice);

                        // Show reservation discount message if applicable
                        if (finalDiscount > 0) {
                            double fullPrice = preview.getTotalPrice();
                            player.sendMessage(lang.getMessage(player, "claim-reserved-discount",
                                    "price", economy.format(finalTotalPrice),
                                    "full_price", economy.format(fullPrice)));
                        }

                        // Remove reservations that were converted to claims
                        for (ChunkSelection sel : selections) {
                            ChunkReservation reservation = claimManager.getReservation(world, sel.chunkX(), sel.chunkZ());
                            if (reservation != null && reservation.getOwner().equals(uuid)) {
                                claimManager.removeReservation(world, sel.chunkX(), sel.chunkZ());
                            }
                        }

                        claimManager.showConfirmedFlash(player);
                    }));
        } else {
            // No economy — claims are free
            finalizeMultiClaim(player, uuid, world, selections, 0);

            // Still remove reservations
            for (ChunkSelection sel : selections) {
                ChunkReservation reservation = claimManager.getReservation(world, sel.chunkX(), sel.chunkZ());
                if (reservation != null && reservation.getOwner().equals(uuid)) {
                    claimManager.removeReservation(world, sel.chunkX(), sel.chunkZ());
                }
            }

            claimManager.showConfirmedFlash(player);
        }
    }

    /**
     * /claim cancel — cancels preview/selection mode.
     */
    private void handleClaimCancel(Player player) {
        UUID uuid = player.getUniqueId();
        if (!claimManager.hasPreview(uuid)) {
            player.sendMessage(lang.getMessage(player, "claim-not-previewing"));
            return;
        }
        claimManager.cancelPreview(uuid);
        player.sendMessage(lang.getMessage(player, "claim-cancelled"));
    }

    /**
     * /claim remove — removes the last selected chunk from the selection.
     */
    private void handleClaimRemove(Player player) {
        UUID uuid = player.getUniqueId();
        ClaimPreview preview = claimManager.getPreview(uuid);
        if (preview == null) {
            player.sendMessage(lang.getMessage(player, "claim-not-previewing"));
            return;
        }

        ChunkSelection removed = preview.removeLastSelection();
        if (removed == null) {
            player.sendMessage(lang.getMessage(player, "claim-nothing-to-remove"));
            return;
        }

        player.sendMessage(lang.getMessage(player, "claim-selection-removed",
                "x", String.valueOf(removed.chunkX()),
                "z", String.valueOf(removed.chunkZ())));

        // Show updated total if there are remaining selections
        if (preview.hasSelections()) {
            player.sendMessage(lang.getMessage(player, "claim-selection-summary",
                    "price", economy.format(removed.finalPrice()),
                    "total", economy.format(preview.getTotalPrice()),
                    "count", String.valueOf(preview.getSelectionCount()),
                    "max", String.valueOf(config.getMaxSelection())));
        }
    }

    /**
     * Re-checks that every selected chunk is still free to claim by {@code uuid}
     * (not already claimed, and not reserved by someone else). Returns the owner
     * name of the first now-conflicting chunk, or null if all are still valid.
     * Used post-payment to abort+refund instead of stealing/overwriting a claim.
     */
    private String firstInvalidSelection(UUID uuid, String world, List<ChunkSelection> selections) {
        for (ChunkSelection sel : selections) {
            ClaimedChunk existing = claimManager.getClaim(world, sel.chunkX(), sel.chunkZ());
            if (existing != null) {
                return resolvePlayerName(existing.getOwner());
            }
            ChunkReservation reservation = claimManager.getReservation(world, sel.chunkX(), sel.chunkZ());
            if (reservation != null && !reservation.getOwner().equals(uuid)) {
                return resolvePlayerName(reservation.getOwner());
            }
        }
        return null;
    }

    private void finalizeMultiClaim(Player player, UUID uuid, String world,
                                    List<ChunkSelection> selections, double totalPrice) {
        for (ChunkSelection sel : selections) {
            claimManager.createClaim(uuid, world, sel.chunkX(), sel.chunkZ());
        }

        if (selections.size() == 1) {
            // Single chunk — use the original confirmed message
            ChunkSelection sel = selections.get(0);
            player.sendMessage(lang.getMessage(player, "claim-confirmed",
                    "x", String.valueOf(sel.chunkX()),
                    "z", String.valueOf(sel.chunkZ()),
                    "world", world));
        } else {
            // Multi-chunk — use the bulk confirmed message
            player.sendMessage(lang.getMessage(player, "claim-confirmed-multi",
                    "count", String.valueOf(selections.size()),
                    "total", economy.format(totalPrice)));
        }
    }

    // =========================================================================
    // /unclaim
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildUnclaimCommand() {
        return Commands.literal("unclaim")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                        return 0;
                    }
                    handleUnclaim(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private void handleUnclaim(Player player) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null) {
            player.sendMessage(lang.getMessage(player, "unclaim-not-claimed"));
            return;
        }

        if (!claim.getOwner().equals(uuid) && !player.hasPermission(config.getAdminPermission())) {
            player.sendMessage(lang.getMessage(player, "unclaim-not-owner"));
            return;
        }

        claimManager.removeClaim(world, cx, cz);

        // Handle refund
        double refundRate = config.getUnclaimRefund();
        if (refundRate > 0 && economy.isAvailable()) {
            int claimCount = claimManager.getClaimCount(uuid);
            double pricePaid = config.calculateClaimPrice(claimCount); // approximate
            double refundAmount = config.calculateRefund(pricePaid);

            economy.deposit(uuid, refundAmount, "LandClaim: Unclaim refund (" + cx + ", " + cz + ")")
                    .thenAccept(success -> Bukkit.getScheduler().runTask(plugin, () -> {
                        String refundText = lang.getRaw(player, "unclaim-refund")
                                .replace("{amount}", economy.format(refundAmount));
                        player.sendMessage(lang.getMessage(player, "unclaim-success", "refund", refundText));
                    }));
        } else {
            String noRefund = lang.getRaw(player, "unclaim-no-refund");
            player.sendMessage(lang.getMessage(player, "unclaim-success", "refund", noRefund));
        }
    }

    // =========================================================================
    // /claims
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildClaimsListCommand() {
        return Commands.literal("claims")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                        return 0;
                    }
                    handleClaimsList(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private void handleClaimsList(Player player) {
        UUID uuid = player.getUniqueId();
        List<ClaimedChunk> claims = claimManager.getAllClaims(uuid);
        int maxClaims = config.getMaxClaims();
        String maxStr = maxClaims > 0 ? String.valueOf(maxClaims) : "∞";

        if (claims.isEmpty()) {
            player.sendMessage(lang.getMessage(player, "claims-list-empty"));
            return;
        }

        player.sendMessage(lang.getMessage(player, "claims-list-header",
                "count", String.valueOf(claims.size()),
                "max", maxStr));

        for (ClaimedChunk claim : claims) {
            player.sendMessage(lang.getMessage(player, "claims-list-entry",
                    "world", claim.getWorld(),
                    "x", String.valueOf(claim.getChunkX()),
                    "z", String.valueOf(claim.getChunkZ())));
        }
    }

    // =========================================================================
    // /claiminfo
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildClaimInfoCommand() {
        return Commands.literal("claiminfo")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                        return 0;
                    }
                    handleClaimInfo(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private void handleClaimInfo(Player player) {
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null) {
            // Not claimed — check if it's reserved
            ChunkReservation reservation = claimManager.getReservation(world, cx, cz);
            if (reservation != null) {
                String reserverName = resolvePlayerName(reservation.getOwner());
                player.sendMessage(lang.getMessage(player, "claim-info-unclaimed"));
                player.sendMessage(lang.getMessage(player, "claim-info-reserved",
                        "owner", reserverName,
                        "time", reservation.getRemainingFormatted()));
            } else {
                player.sendMessage(lang.getMessage(player, "claim-info-unclaimed"));
            }
            return;
        }

        String ownerName = resolvePlayerName(claim.getOwner());
        int trustedCount = claim.getTrustedPlayers().size();

        // Also count global trust from the owner
        PlayerClaimData ownerData = claimManager.getPlayerData(claim.getOwner());
        int globalTrustCount = ownerData.getGlobalTrust().size();

        player.sendMessage(lang.getMessage(player, "claim-info-header"));
        player.sendMessage(lang.getMessage(player, "claim-info-owner", "owner", ownerName));
        player.sendMessage(lang.getMessage(player, "claim-info-coords",
                "x", String.valueOf(cx),
                "z", String.valueOf(cz),
                "world", world));
        player.sendMessage(lang.getMessage(player, "claim-info-trusted",
                "count", String.valueOf(trustedCount + globalTrustCount)));
    }

    // =========================================================================
    // /trust <player>
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildTrustCommand() {
        return Commands.literal("trust")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                String input = builder.getRemainingLowerCase();
                                Bukkit.getOnlinePlayers().stream()
                                        .filter(p -> !p.getUniqueId().equals(player.getUniqueId()))
                                        .map(Player::getName)
                                        .filter(name -> name.toLowerCase().startsWith(input))
                                        .forEach(builder::suggest);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            String targetName = StringArgumentType.getString(ctx, "player");
                            handleTrust(player, targetName);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }

    private void handleTrust(Player player, String targetName) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        // Must be in own claim
        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null || !claim.getOwner().equals(uuid)) {
            player.sendMessage(lang.getMessage(player, "trust-not-in-own-claim"));
            return;
        }

        // Resolve target player
        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            player.sendMessage(lang.getMessage(player, "player-not-found"));
            return;
        }

        UUID targetUUID = target.getUniqueId();
        if (claim.isTrusted(targetUUID)) {
            player.sendMessage(lang.getMessage(player, "trust-already-trusted", "player", targetName));
            return;
        }

        claimManager.addTrust(world, cx, cz, targetUUID);
        player.sendMessage(lang.getMessage(player, "trust-added", "player", targetName));
    }

    // =========================================================================
    // /untrust <player>
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildUntrustCommand() {
        return Commands.literal("untrust")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                Location loc = player.getLocation();
                                ClaimedChunk claim = claimManager.getClaim(
                                        loc.getWorld().getName(),
                                        loc.getBlockX() >> 4,
                                        loc.getBlockZ() >> 4);
                                if (claim != null && claim.getOwner().equals(player.getUniqueId())) {
                                    String input = builder.getRemainingLowerCase();
                                    claim.getTrustedPlayers().stream()
                                            .map(u -> Bukkit.getOfflinePlayer(u).getName())
                                            .filter(name -> name != null && name.toLowerCase().startsWith(input))
                                            .forEach(builder::suggest);
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            String targetName = StringArgumentType.getString(ctx, "player");
                            handleUntrust(player, targetName);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }

    private void handleUntrust(Player player, String targetName) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null || !claim.getOwner().equals(uuid)) {
            player.sendMessage(lang.getMessage(player, "trust-not-in-own-claim"));
            return;
        }

        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            player.sendMessage(lang.getMessage(player, "player-not-found"));
            return;
        }

        UUID targetUUID = target.getUniqueId();
        if (!claim.isTrusted(targetUUID)) {
            player.sendMessage(lang.getMessage(player, "trust-not-trusted", "player", targetName));
            return;
        }

        claimManager.removeTrust(world, cx, cz, targetUUID);
        player.sendMessage(lang.getMessage(player, "trust-removed", "player", targetName));
    }

    // =========================================================================
    // /trustall <player>
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildTrustAllCommand() {
        return Commands.literal("trustall")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                String input = builder.getRemainingLowerCase();
                                Bukkit.getOnlinePlayers().stream()
                                        .filter(p -> !p.getUniqueId().equals(player.getUniqueId()))
                                        .map(Player::getName)
                                        .filter(name -> name.toLowerCase().startsWith(input))
                                        .forEach(builder::suggest);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            String targetName = StringArgumentType.getString(ctx, "player");
                            handleTrustAll(player, targetName);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }

    private void handleTrustAll(Player player, String targetName) {
        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            player.sendMessage(lang.getMessage(player, "player-not-found"));
            return;
        }

        UUID uuid = player.getUniqueId();
        UUID targetUUID = target.getUniqueId();

        PlayerClaimData data = claimManager.getPlayerData(uuid);
        if (data.isGloballyTrusted(targetUUID)) {
            player.sendMessage(lang.getMessage(player, "trust-already-trusted", "player", targetName));
            return;
        }

        claimManager.addGlobalTrust(uuid, targetUUID);
        player.sendMessage(lang.getMessage(player, "trustall-added", "player", targetName));
    }

    // =========================================================================
    // /untrustall <player>
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildUntrustAllCommand() {
        return Commands.literal("untrustall")
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests((ctx, builder) -> {
                            if (ctx.getSource().getSender() instanceof Player player) {
                                String input = builder.getRemainingLowerCase();
                                PlayerClaimData data = claimManager.getPlayerData(player.getUniqueId());
                                data.getGlobalTrust().stream()
                                        .map(u -> Bukkit.getOfflinePlayer(u).getName())
                                        .filter(name -> name != null && name.toLowerCase().startsWith(input))
                                        .forEach(builder::suggest);
                            }
                            return builder.buildFuture();
                        })
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            String targetName = StringArgumentType.getString(ctx, "player");
                            handleUntrustAll(player, targetName);
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }

    private void handleUntrustAll(Player player, String targetName) {
        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            player.sendMessage(lang.getMessage(player, "player-not-found"));
            return;
        }

        UUID uuid = player.getUniqueId();
        UUID targetUUID = target.getUniqueId();

        PlayerClaimData data = claimManager.getPlayerData(uuid);
        if (!data.isGloballyTrusted(targetUUID)) {
            player.sendMessage(lang.getMessage(player, "trust-not-trusted", "player", targetName));
            return;
        }

        claimManager.removeGlobalTrust(uuid, targetUUID);
        player.sendMessage(lang.getMessage(player, "trustall-removed", "player", targetName));
    }

    // =========================================================================
    // /trustlist
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildTrustListCommand() {
        return Commands.literal("trustlist")
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                        return 0;
                    }
                    handleTrustList(player);
                    return Command.SINGLE_SUCCESS;
                })
                .build();
    }

    private void handleTrustList(Player player) {
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ClaimedChunk claim = claimManager.getClaim(world, cx, cz);
        if (claim == null || !claim.getOwner().equals(player.getUniqueId())) {
            player.sendMessage(lang.getMessage(player, "trust-not-in-own-claim"));
            return;
        }

        Set<UUID> chunkTrusted = claim.getTrustedPlayers();
        PlayerClaimData ownerData = claimManager.getPlayerData(player.getUniqueId());
        Set<UUID> globalTrusted = ownerData.getGlobalTrust();

        if (chunkTrusted.isEmpty() && globalTrusted.isEmpty()) {
            player.sendMessage(lang.getMessage(player, "trust-list-empty"));
            return;
        }

        player.sendMessage(lang.getMessage(player, "trust-list-header"));

        // Show global trust entries first (marked with ★)
        for (UUID trusted : globalTrusted) {
            String name = resolvePlayerName(trusted);
            player.sendMessage(lang.getMessage(player, "trust-list-global", "player", name));
        }

        // Show per-chunk trust entries (exclude those already shown as global)
        for (UUID trusted : chunkTrusted) {
            if (globalTrusted.contains(trusted)) continue; // already shown
            String name = resolvePlayerName(trusted);
            player.sendMessage(lang.getMessage(player, "trust-list-entry", "player", name));
        }
    }

    // =========================================================================
    // /claimadmin <unclaim|info|bypass|reload>
    // =========================================================================

    private LiteralCommandNode<CommandSourceStack> buildClaimAdminCommand() {
        return Commands.literal("claimadmin")
                .requires(src -> src.getSender().hasPermission(config.getAdminPermission()))
                // /claimadmin unclaim <x> <z> [world]
                .then(Commands.literal("unclaim")
                        .then(Commands.argument("x", IntegerArgumentType.integer())
                                .then(Commands.argument("z", IntegerArgumentType.integer())
                                        // With optional world argument
                                        .then(Commands.argument("world", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    String input = builder.getRemainingLowerCase();
                                                    Bukkit.getWorlds().stream()
                                                            .map(w -> w.getName())
                                                            .filter(name -> name.toLowerCase().startsWith(input))
                                                            .forEach(builder::suggest);
                                                    return builder.buildFuture();
                                                })
                                                .executes(ctx -> {
                                                    int x = IntegerArgumentType.getInteger(ctx, "x");
                                                    int z = IntegerArgumentType.getInteger(ctx, "z");
                                                    String world = StringArgumentType.getString(ctx, "world");
                                                    handleAdminUnclaim(ctx.getSource().getSender(), x, z, world);
                                                    return Command.SINGLE_SUCCESS;
                                                })
                                        )
                                        // Without world — use sender's world
                                        .executes(ctx -> {
                                            int x = IntegerArgumentType.getInteger(ctx, "x");
                                            int z = IntegerArgumentType.getInteger(ctx, "z");
                                            String world = ctx.getSource().getSender() instanceof Player p
                                                    ? p.getWorld().getName() : "world";
                                            handleAdminUnclaim(ctx.getSource().getSender(), x, z, world);
                                            return Command.SINGLE_SUCCESS;
                                        })
                                )
                        )
                )
                // /claimadmin info <player>
                .then(Commands.literal("info")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests((ctx, builder) -> {
                                    String input = builder.getRemainingLowerCase();
                                    Bukkit.getOnlinePlayers().stream()
                                            .map(Player::getName)
                                            .filter(name -> name.toLowerCase().startsWith(input))
                                            .forEach(builder::suggest);
                                    return builder.buildFuture();
                                })
                                .executes(ctx -> {
                                    String targetName = StringArgumentType.getString(ctx, "player");
                                    handleAdminInfo(ctx.getSource().getSender(), targetName);
                                    return Command.SINGLE_SUCCESS;
                                })
                        )
                )
                // /claimadmin bypass
                .then(Commands.literal("bypass")
                        .executes(ctx -> {
                            if (!(ctx.getSource().getSender() instanceof Player player)) {
                                ctx.getSource().getSender().sendMessage(lang.getMessage("player-only"));
                                return 0;
                            }
                            boolean nowOn = claimManager.toggleAdminBypass(player.getUniqueId());
                            player.sendMessage(lang.getMessage(player, nowOn ? "admin-bypass-on" : "admin-bypass-off"));
                            return Command.SINGLE_SUCCESS;
                        })
                )
                // /claimadmin reload
                .then(Commands.literal("reload")
                        .executes(ctx -> {
                            config.load();
                            lang.load();
                            ctx.getSource().getSender().sendMessage(
                                    lang.getMessage(ctx.getSource().getSender(), "admin-reload-success"));
                            return Command.SINGLE_SUCCESS;
                        })
                )
                .build();
    }

    private void handleAdminUnclaim(org.bukkit.command.CommandSender sender, int x, int z, String world) {
        ClaimedChunk claim = claimManager.getClaim(world, x, z);
        if (claim == null) {
            sender.sendMessage(lang.getMessage(sender, "unclaim-not-claimed"));
            return;
        }

        String ownerName = resolvePlayerName(claim.getOwner());
        claimManager.removeClaim(world, x, z);
        sender.sendMessage(lang.getMessage(sender, "admin-unclaim-success",
                "x", String.valueOf(x),
                "z", String.valueOf(z),
                "owner", ownerName));
    }

    private void handleAdminInfo(org.bukkit.command.CommandSender sender, String targetName) {
        OfflinePlayer target = resolveOfflinePlayer(targetName);
        if (target == null) {
            sender.sendMessage(lang.getMessage(sender, "player-not-found"));
            return;
        }

        UUID targetUUID = target.getUniqueId();
        List<ClaimedChunk> claims = claimManager.getAllClaims(targetUUID);
        int maxClaims = config.getMaxClaims();
        String maxStr = maxClaims > 0 ? String.valueOf(maxClaims) : "∞";

        if (claims.isEmpty()) {
            sender.sendMessage(lang.getMessage(sender, "claims-list-empty"));
            return;
        }

        sender.sendMessage(lang.getMessage(sender, "claims-list-header",
                "count", String.valueOf(claims.size()),
                "max", maxStr));

        for (ClaimedChunk claim : claims) {
            sender.sendMessage(lang.getMessage(sender, "claims-list-entry",
                    "world", claim.getWorld(),
                    "x", String.valueOf(claim.getChunkX()),
                    "z", String.valueOf(claim.getChunkZ())));
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /**
     * Resolves an offline player by name. Returns null if never played.
     */
    @SuppressWarnings("deprecation")
    private OfflinePlayer resolveOfflinePlayer(String name) {
        // Try online first
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;

        // Fall back to offline lookup
        OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
        if (offline.hasPlayedBefore() || offline.isOnline()) {
            return offline;
        }
        return null;
    }

    private String resolvePlayerName(UUID uuid) {
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString().substring(0, 8);
    }

    // =========================================================================
    // Adjacency check — used for discount calculation
    // =========================================================================

    /**
     * Checks if a chunk at (cx, cz) is adjacent (4-directional) to:
     *  - An existing claim owned by the player, OR
     *  - Another chunk already in the preview selection.
     */
    private boolean isAdjacentToOwnedOrSelected(UUID owner, String world, int cx, int cz, ClaimPreview preview) {
        int[][] neighbors = {{cx - 1, cz}, {cx + 1, cz}, {cx, cz - 1}, {cx, cz + 1}};
        for (int[] n : neighbors) {
            // Check existing claims
            if (claimManager.isOwner(owner, world, n[0], n[1])) return true;
            // Check already-selected chunks in this session
            if (preview.isChunkSelected(n[0], n[1])) return true;
        }
        return false;
    }

    // =========================================================================
    // Reservation Commands: /claim reserve, /claim unreserve, /claim reservations
    // =========================================================================

    /**
     * /claim reserve — reserves the current chunk for a small fee.
     */
    private void handleClaimReserve(Player player) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        // Check if reservations are enabled
        if (!config.isReservationEnabled()) {
            player.sendMessage(lang.getMessage(player, "reserve-disabled"));
            return;
        }

        // Disabled world
        if (config.getDisabledWorlds().contains(world)) {
            player.sendMessage(lang.getMessage(player, "claim-disabled-world"));
            return;
        }

        // Already claimed
        ClaimedChunk existing = claimManager.getClaim(world, cx, cz);
        if (existing != null) {
            player.sendMessage(lang.getMessage(player, "reserve-already-claimed"));
            return;
        }

        // Already reserved by someone
        ChunkReservation existingRes = claimManager.getReservation(world, cx, cz);
        if (existingRes != null) {
            if (existingRes.getOwner().equals(uuid)) {
                player.sendMessage(lang.getMessage(player, "reserve-already-reserved-self"));
            } else {
                String reserverName = resolvePlayerName(existingRes.getOwner());
                player.sendMessage(lang.getMessage(player, "claim-reserved-by-other", "player", reserverName));
            }
            return;
        }

        // Max reservations check
        int currentReservations = claimManager.getReservationCount(uuid);
        int maxReservations = config.getMaxReservations();
        if (maxReservations > 0 && currentReservations >= maxReservations) {
            player.sendMessage(lang.getMessage(player, "reserve-max-reached", "max", String.valueOf(maxReservations)));
            return;
        }

        // Charge the player
        double price = config.getReservationPrice();
        long priceCents = Math.round(price * 100);
        long expiresAt = System.currentTimeMillis() + ((long) config.getReservationExpiryDays() * 24 * 60 * 60 * 1000);

        if (economy.isAvailable() && price > 0) {
            String description = "LandClaim: Reserve chunk (" + cx + ", " + cz + ") in " + world;
            economy.withdraw(uuid, price, description)
                    .thenAccept(success -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (!success) {
                            player.sendMessage(lang.getMessage(player, "claim-not-enough-money",
                                    "price", economy.format(price),
                                    "balance", "insufficient"));
                            return;
                        }
                        ChunkReservation reservation = new ChunkReservation(
                                world, cx, cz, uuid, System.currentTimeMillis(), expiresAt, priceCents);
                        claimManager.reserveChunk(reservation);
                        player.sendMessage(lang.getMessage(player, "reserve-success",
                                "x", String.valueOf(cx),
                                "z", String.valueOf(cz),
                                "price", economy.format(price),
                                "expires", reservation.getRemainingFormatted()));
                    }));
        } else {
            // Free reservation (no economy or price is 0)
            ChunkReservation reservation = new ChunkReservation(
                    world, cx, cz, uuid, System.currentTimeMillis(), expiresAt, priceCents);
            claimManager.reserveChunk(reservation);
            player.sendMessage(lang.getMessage(player, "reserve-success",
                    "x", String.valueOf(cx),
                    "z", String.valueOf(cz),
                    "price", economy.format(0),
                    "expires", reservation.getRemainingFormatted()));
        }
    }

    /**
     * /claim unreserve — cancels reservation on the current chunk with optional refund.
     */
    private void handleClaimUnreserve(Player player) {
        UUID uuid = player.getUniqueId();
        Location loc = player.getLocation();
        String world = loc.getWorld().getName();
        int cx = loc.getBlockX() >> 4;
        int cz = loc.getBlockZ() >> 4;

        ChunkReservation reservation = claimManager.getReservation(world, cx, cz);
        if (reservation == null || !reservation.getOwner().equals(uuid)) {
            player.sendMessage(lang.getMessage(player, "unreserve-not-reserved"));
            return;
        }

        claimManager.removeReservation(world, cx, cz);

        // Handle refund
        double refundRate = config.getUnreserveRefund();
        if (refundRate > 0 && economy.isAvailable()) {
            double pricePaid = reservation.getPricePaid() / 100.0; // cents → currency
            double refundAmount = pricePaid * refundRate;
            economy.deposit(uuid, refundAmount, "LandClaim: Unreserve refund (" + cx + ", " + cz + ")")
                    .thenAccept(success -> Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(lang.getMessage(player, "unreserve-success",
                                "x", String.valueOf(cx),
                                "z", String.valueOf(cz),
                                "refund", economy.format(refundAmount)));
                    }));
        } else {
            player.sendMessage(lang.getMessage(player, "unreserve-success",
                    "x", String.valueOf(cx),
                    "z", String.valueOf(cz),
                    "refund", economy.format(0)));
        }
    }

    /**
     * /claim reservations — lists all active reservations for the player.
     */
    private void handleClaimReservations(Player player) {
        UUID uuid = player.getUniqueId();
        List<ChunkReservation> reservations = claimManager.getReservationsByOwner(uuid);
        int maxReservations = config.getMaxReservations();
        String maxStr = maxReservations > 0 ? String.valueOf(maxReservations) : "∞";

        if (reservations.isEmpty()) {
            player.sendMessage(lang.getMessage(player, "reservations-list-empty"));
            return;
        }

        player.sendMessage(lang.getMessage(player, "reservations-list-header",
                "count", String.valueOf(reservations.size()),
                "max", maxStr));

        for (ChunkReservation res : reservations) {
            player.sendMessage(lang.getMessage(player, "reservations-list-entry",
                    "world", res.getWorld(),
                    "x", String.valueOf(res.getChunkX()),
                    "z", String.valueOf(res.getChunkZ()),
                    "remaining", res.getRemainingFormatted()));
        }
    }
}

