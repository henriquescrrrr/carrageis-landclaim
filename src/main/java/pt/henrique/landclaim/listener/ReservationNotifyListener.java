package pt.henrique.landclaim.listener;

import pt.henrique.landclaim.LandClaim;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.storage.ClaimStorage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.UUID;

/**
 * Notifies players about recently expired chunk reservations when they log in.
 * Checks reservations that expired within the last 7 days.
 */
public class ReservationNotifyListener implements Listener {

    private static final long NOTIFICATION_WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000; // 7 days

    private final LandClaim plugin;
    private final ClaimStorage claimStorage;
    private final LangManager lang;

    public ReservationNotifyListener(LandClaim plugin) {
        this.plugin = plugin;
        this.claimStorage = plugin.getClaimStorage();
        this.lang = plugin.getLangManager();
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!plugin.getConfigManager().isReservationEnabled()) return;

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // Delay the check to let the player fully load in
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;

            claimStorage.getRecentlyExpiredReservations(uuid, NOTIFICATION_WINDOW_MILLIS)
                    .thenAccept(expired -> {
                        if (expired.isEmpty()) return;

                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!player.isOnline()) return;
                            player.sendMessage(lang.getMessage(player, "reservation-expired-notification",
                                    "count", String.valueOf(expired.size())));
                        });
                    });
        }, 40L); // 2 seconds after join
    }
}


