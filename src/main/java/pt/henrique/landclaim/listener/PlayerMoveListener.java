package pt.henrique.landclaim.listener;

import pt.henrique.landclaim.LandClaim;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ChunkReservation;
import pt.henrique.landclaim.model.ClaimPreview;
import pt.henrique.landclaim.model.ClaimedChunk;
import pt.henrique.landclaim.model.PlayerClaimData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;

import java.util.UUID;

/**
 * Detects when a player crosses chunk boundaries and:
 *  - Sends enter/leave action bar messages
 *  - Triggers chunk border particle display for other players' claims
 *  - Updates preview state (live preview always follows player in multi-select mode)
 */
public class PlayerMoveListener implements Listener {

    private final LandClaim plugin;
    private final ClaimManager claimManager;
    private final ConfigManager config;
    private final LangManager lang;

    public PlayerMoveListener(LandClaim plugin) {
        this.plugin = plugin;
        this.claimManager = plugin.getClaimManager();
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLangManager();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        // Only react if the player actually changed blocks (optimization)
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()) {
            return;
        }

        // Check for chunk change
        int fromCx = event.getFrom().getBlockX() >> 4;
        int fromCz = event.getFrom().getBlockZ() >> 4;
        int toCx = event.getTo().getBlockX() >> 4;
        int toCz = event.getTo().getBlockZ() >> 4;
        String fromWorld = event.getFrom().getWorld().getName();
        String toWorld = event.getTo().getWorld().getName();

        if (fromCx == toCx && fromCz == toCz && fromWorld.equals(toWorld)) {
            return; // Same chunk, no change
        }

        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();

        // --- Preview mode handling ---
        ClaimPreview preview = claimManager.getPreview(playerId);
        if (preview != null) {
            // In multi-select mode, the preview always follows the player's chunk.
            // The dynamic rendering task reads from the preview state, so selected
            // chunks stay yellow while the current chunk shows green.
            claimManager.updatePreviewChunk(playerId, toCx, toCz);

            // Show reservation hint when entering a reserved chunk during preview
            if (config.isReservationEnabled()) {
                ChunkReservation reservation = claimManager.getReservation(toWorld, toCx, toCz);
                if (reservation != null) {
                    if (reservation.getOwner().equals(playerId)) {
                        player.sendMessage(lang.getMessage(player, "preview-reserved-self"));
                    } else {
                        String reserverName = Bukkit.getOfflinePlayer(reservation.getOwner()).getName();
                        if (reserverName == null) reserverName = reservation.getOwner().toString().substring(0, 8);
                        player.sendMessage(lang.getMessage(player, "preview-reserved-other", "player", reserverName));
                    }
                }
            }
        }

        // --- Normal claim enter/leave messages ---
        ClaimedChunk fromClaim = claimManager.getClaim(fromWorld, fromCx, fromCz);
        ClaimedChunk toClaim = claimManager.getClaim(toWorld, toCx, toCz);

        boolean wasInClaim = fromClaim != null;
        boolean nowInClaim = toClaim != null;

        if (!wasInClaim && nowInClaim) {
            sendEnterMessage(player, toClaim);
            triggerParticles(player, toClaim, toCx, toCz);
        } else if (wasInClaim && !nowInClaim) {
            player.sendActionBar(lang.getMessage(player, "leave-claim"));
        } else if (wasInClaim && nowInClaim) {
            if (!fromClaim.getOwner().equals(toClaim.getOwner())) {
                sendEnterMessage(player, toClaim);
                triggerParticles(player, toClaim, toCx, toCz);
            }
        }
    }

    /**
     * Cancel preview on disconnect.
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        claimManager.cancelPreview(event.getPlayer().getUniqueId());
    }

    /**
     * Cancel preview on world change.
     */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        if (claimManager.hasPreview(uuid)) {
            claimManager.cancelPreview(uuid);
            event.getPlayer().sendMessage(lang.getMessage(event.getPlayer(), "claim-cancelled"));
        }
    }

    private void sendEnterMessage(Player player, ClaimedChunk claim) {
        if (claim.getOwner().equals(player.getUniqueId())) {
            player.sendActionBar(lang.getMessage(player, "enter-own-claim"));
        } else {
            String ownerName = Bukkit.getOfflinePlayer(claim.getOwner()).getName();
            player.sendActionBar(lang.getMessage(player, "enter-claim", "owner", ownerName));
        }
    }

    private void triggerParticles(Player player, ClaimedChunk claim, int chunkX, int chunkZ) {
        if (claim.getOwner().equals(player.getUniqueId())) return;
        if (!config.isParticlesEnabled()) return;

        PlayerClaimData data = claimManager.getPlayerData(player.getUniqueId());
        if (!data.isParticlesEnabled()) return;

        // Don't show red claim border if player is in preview mode (green/yellow particles already active)
        if (claimManager.hasPreview(player.getUniqueId())) return;

        plugin.getBorderRenderer().showBorder(player, chunkX, chunkZ);
    }
}

