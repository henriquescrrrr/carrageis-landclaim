package pt.henrique.landclaim;

import pt.henrique.landclaim.api.LandClaimApi;
import pt.henrique.landclaim.api.LandClaimApiImpl;
import pt.henrique.landclaim.command.ClaimCommands;
import pt.henrique.landclaim.config.ConfigManager;
import pt.henrique.landclaim.config.LangManager;
import pt.henrique.landclaim.economy.EconomyManager;
import pt.henrique.landclaim.hook.PlayerSettingsHook;
import pt.henrique.landclaim.listener.BlockProtectionListener;
import pt.henrique.landclaim.listener.InteractionProtectionListener;
import pt.henrique.landclaim.listener.PlayerMoveListener;
import pt.henrique.landclaim.listener.ReservationNotifyListener;
import pt.henrique.landclaim.manager.ClaimManager;
import pt.henrique.landclaim.model.ChunkReservation;
import pt.henrique.landclaim.particles.ChunkBorderRenderer;
import pt.henrique.landclaim.storage.ClaimStorage;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LandClaim extends JavaPlugin {

    private static LandClaim instance;

    private ConfigManager configManager;
    private LangManager langManager;
    private EconomyManager economyManager;
    private ClaimStorage claimStorage;
    private ClaimManager claimManager;
    private ChunkBorderRenderer borderRenderer;
    private PlayerSettingsHook playerSettingsHook;

    @Override
    public void onEnable() {
        instance = this;

        // Initialize config
        configManager = new ConfigManager(this);
        configManager.load();
        getLogger().info("Configuration loaded (language: " + configManager.getLanguage() + ")");

        // Register permission nodes in code. paper-plugin.yml has no `permissions:` block
        // (the Paper loader ignores it), so declaring them here gives explicit op-only
        // defaults and makes them discoverable/grantable by permission plugins.
        registerPermissions();

        // Initialize lang
        langManager = new LangManager(this, configManager.getLanguage());
        getLogger().info("Language file loaded: " + configManager.getLanguage());

        // Initialize PlayerSettings hook (per-player language)
        playerSettingsHook = new PlayerSettingsHook();
        playerSettingsHook.init(getLogger());
        langManager.setPlayerSettingsHook(playerSettingsHook);

        // Initialize economy
        economyManager = new EconomyManager(this, configManager);
        economyManager.setup();

        if (economyManager.isAvailable()) {
            getLogger().info("Economy provider: " + economyManager.getProviderName());
        } else {
            getLogger().warning("No economy provider found! Claims will be free.");
        }

        // Initialize storage + claim manager
        claimStorage = new ClaimStorage(getDataFolder(), getLogger());
        claimStorage.initialize();

        claimManager = new ClaimManager(claimStorage, configManager, getLogger());
        claimManager.loadAll();

        // Initialize chunk border particle renderer
        borderRenderer = new ChunkBorderRenderer(this, configManager);

        // Wire plugin and renderer into claim manager for preview support
        claimManager.setPlugin(this, borderRenderer);

        // Register listeners
        getServer().getPluginManager().registerEvents(new BlockProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new InteractionProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerMoveListener(this), this);
        getServer().getPluginManager().registerEvents(new ReservationNotifyListener(this), this);

        // Register commands (Brigadier via LifecycleEvents)
        new ClaimCommands(this).register();

        // Register public API in ServicesManager (for ToolMods, Market, etc.)
        LandClaimApi api = new LandClaimApiImpl(claimManager, configManager);
        getServer().getServicesManager().register(LandClaimApi.class, api, this, ServicePriority.Normal);
        getLogger().info("LandClaim API registered in ServicesManager.");

        // Schedule periodic cleanup of expired reservations (every 5 minutes)
        if (configManager.isReservationEnabled()) {
            Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
                int cleaned = 0;
                List<ChunkReservation> expiredList = new ArrayList<>();
                for (ConcurrentHashMap<Long, ChunkReservation> worldMap : claimManager.getWorldReservations().values()) {
                    Iterator<Map.Entry<Long, ChunkReservation>> it = worldMap.entrySet().iterator();
                    while (it.hasNext()) {
                        ChunkReservation res = it.next().getValue();
                        if (res.isExpired()) {
                            it.remove();
                            expiredList.add(res);
                            cleaned++;
                        }
                    }
                }
                if (cleaned > 0) {
                    claimStorage.deleteExpiredReservations();
                    getLogger().info("Cleaned " + cleaned + " expired chunk reservations.");
                }
                // Notify online players about their expired reservations (must run on main thread)
                if (!expiredList.isEmpty()) {
                    Bukkit.getScheduler().runTask(this, () -> {
                        for (ChunkReservation res : expiredList) {
                            org.bukkit.entity.Player owner = Bukkit.getPlayer(res.getOwner());
                            if (owner != null && owner.isOnline()) {
                                owner.sendMessage(langManager.getMessage(owner, "reservation-expired-online",
                                        "x", String.valueOf(res.getChunkX()),
                                        "z", String.valueOf(res.getChunkZ()),
                                        "world", res.getWorld()));
                            }
                        }
                    });
                }
            }, 20L * 60 * 5, 20L * 60 * 5); // every 5 minutes
        }

        getLogger().info("LandClaim v" + getPluginMeta().getVersion() + " enabled!");
    }

    @Override
    public void onDisable() {
        // Unregister API from ServicesManager
        getServer().getServicesManager().unregisterAll(this);

        if (claimManager != null) {
            claimManager.cancelAllPreviews();
        }
        if (borderRenderer != null) {
            borderRenderer.cancelAll();
        }
        if (claimStorage != null) {
            claimStorage.close();
        }
        getLogger().info("LandClaim disabled.");
        instance = null;
    }

    /**
     * Registers LandClaim's permission nodes with explicit OP defaults, idempotently
     * (safe across /reload — an already-registered node is skipped). Both nodes are
     * privileged: {@code landclaim.admin} unlocks force-unclaim/bypass/reload, and
     * {@code landclaim.unlimited} bypasses the max-claims cap.
     */
    private void registerPermissions() {
        registerPermission(configManager.getAdminPermission(), org.bukkit.permissions.PermissionDefault.OP,
                "Access to LandClaim admin commands (force-unclaim, bypass, reload)");
        registerPermission("landclaim.unlimited", org.bukkit.permissions.PermissionDefault.OP,
                "Bypass the maximum-claims limit");
    }

    private void registerPermission(String node, org.bukkit.permissions.PermissionDefault def, String description) {
        if (node == null || node.isBlank()) return;
        if (getServer().getPluginManager().getPermission(node) != null) return; // already registered
        try {
            getServer().getPluginManager().addPermission(
                    new org.bukkit.permissions.Permission(node, description, def));
        } catch (IllegalArgumentException ignored) {
            // Raced/duplicate registration — harmless.
        }
    }

    public static LandClaim getInstance() {
        return instance;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public LangManager getLangManager() {
        return langManager;
    }

    public EconomyManager getEconomyManager() {
        return economyManager;
    }

    public ClaimStorage getClaimStorage() {
        return claimStorage;
    }

    public ClaimManager getClaimManager() {
        return claimManager;
    }

    public ChunkBorderRenderer getBorderRenderer() {
        return borderRenderer;
    }

    public PlayerSettingsHook getPlayerSettingsHook() {
        return playerSettingsHook;
    }
}
