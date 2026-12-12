package eu.hexasis.baseline.minecraft.runtime;

import eu.hexasis.baseline.client.chat.MessageHistory;
import eu.hexasis.baseline.client.chat.EventDisplayPolicy;
import eu.hexasis.baseline.client.config.Config;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.image.UploadReceiver;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Owns platform-neutral Baseline server lifecycle state for a Minecraft loader adapter. */
public final class MinecraftServerRuntime<S> {
	private static final int STATUS_INTERVAL_TICKS = 200;
	private static final int PLAYER_LOGIN_CHECK_TIMEOUT_SECONDS = 5;
	private static volatile MinecraftServerRuntime<?> activeRuntime;

	private final MessageHistory messageHistory = new MessageHistory();
	private final Set<UUID> offlineWarnedPlayers = ConcurrentHashMap.newKeySet();
	private MinecraftServerRuntimeHost<S> host;
	private volatile RelayConnection connection;
	private UploadReceiver imageUploadReceiver;
	private volatile Config config;
	private volatile Cache whitelistCache;
	private volatile Set<UUID> connectedWhitelistPlayers = Set.of();
	private volatile boolean connectedWhitelistLoaded;
	private boolean startupEventPending;
	private long lastStatusTick = -STATUS_INTERVAL_TICKS;
	private long serverStartedAtNanos;

	/** Prepares loader-independent state before a server starts. */
	public void onServerStarting(S server, MinecraftServerRuntimeHost<S> runtimeHost) {
		activeRuntime = this;
		host = runtimeHost;
		config = null;
		whitelistCache = null;
		connectedWhitelistPlayers = Set.of();
		connectedWhitelistLoaded = false;
		if (host.isBaselineEnabled(server)) {
			prepareWhitelist(server);
		}
	}

	/** Resets per-server state and starts the relay when it is enabled. */
	public void onServerStarted(S server, MinecraftServerRuntimeHost<S> runtimeHost) {
		activeRuntime = this;
		host = runtimeHost;
		messageHistory.clear();
		connection = null;
		imageUploadReceiver = null;
		startupEventPending = false;
		if (host.isBaselineEnabled(server)) {
			startBaseline(server);
		}
	}

	/** Performs shared connection startup, announcement, and periodic status work for one server tick. */
	public void onServerTick(S server, MinecraftServerRuntimeHost<S> runtimeHost, long serverTick) {
		host = runtimeHost;
		if (connection == null && host.isBaselineEnabled(server)) {
			startBaseline(server);
		}
		if (startupEventPending && connection != null
				&& connection.sendEvent(0x55AA55, "server_started", null, null, null)
						== RelayConnection.SendResult.ACCEPTED) {
			startupEventPending = false;
		}
		if (connection != null && serverTick - lastStatusTick >= STATUS_INTERVAL_TICKS) {
			lastStatusTick = serverTick;
			publishServerStatus(server);
		}
	}

	/** Closes upload and relay resources and clears state for the next server lifecycle. */
	public void onServerStopping(S server, MinecraftServerRuntimeHost<S> runtimeHost) {
		host = runtimeHost;
		if (imageUploadReceiver != null) {
			imageUploadReceiver.close();
			imageUploadReceiver = null;
		}
		if (connection != null) {
			if (connection.sendEvent(0xFF5555, "server_closed", null, null, null)
					== RelayConnection.SendResult.ACCEPTED) {
				connection.stopAfterQueuedEvents();
			} else {
				connection.stop();
			}
			connection = null;
		}
		connectedWhitelistPlayers = Set.of();
		connectedWhitelistLoaded = false;
		startupEventPending = false;
		config = null;
		whitelistCache = null;
		if (activeRuntime == this) {
			activeRuntime = null;
		}
	}

	/** Publishes a current player snapshot if the relay connection is available. */
	public void publishServerStatus(S server) {
		RelayConnection currentConnection = connection;
		if (currentConnection == null) {
			return;
		}
		var players = host.players(server);
		RelayConnection.SendResult result = currentConnection.sendStatus(
				(System.nanoTime() - serverStartedAtNanos) / 1_000_000_000L,
				host.maxPlayers(server), players);
		if (result == RelayConnection.SendResult.QUEUE_FULL) {
			host.warn("Could not send Baseline server status because the outbound queue is full.");
		}
	}

	/** Returns the relay connection currently owned by this runtime, if any. */
	public RelayConnection connection() {
		return connection;
	}

	/** Returns the image upload receiver currently owned by this runtime, if any. */
	public UploadReceiver imageUploadReceiver() {
		return imageUploadReceiver;
	}

	/** Returns the active configuration, or {@code null} before preparation or after shutdown. */
	public Config config() {
		return config;
	}

	/** Returns the active whitelist cache, or {@code null} before preparation or after shutdown. */
	public Cache whitelistCache() {
		return whitelistCache;
	}

	/** Returns the bounded history shared by relay callbacks and message replay. */
	public MessageHistory messageHistory() {
		return messageHistory;
	}

	/** Returns whether the supplied player has already received an offline-relay warning. */
	public boolean markOfflineWarning(UUID playerId) {
		return offlineWarnedPlayers.add(playerId);
	}

	/**
	 * Checks current Baseline access and refreshes the player's profile before allowing a login.
	 * The local player cache is consulted only while the relay is disconnected.
	 */
	public boolean isPlayerAllowedToJoin(String username, UUID playerId) {
		Config currentConfig = config;
		if (currentConfig == null) {
			return true;
		}
		Registry.setOriginalUsername(playerId, username);
		boolean whitelistEnabled = currentConfig.whitelistEnabled();
		RelayConnection currentConnection = connection;
		if (currentConnection != null && currentConnection.isConnected()) {
			var loginCheck = currentConnection.requestPlayerLoginCheck(playerId, username);
			try {
				var result = loginCheck.get(PLAYER_LOGIN_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS);
				return !whitelistEnabled || result.whitelisted();
			} catch (InterruptedException e) {
				loginCheck.cancel(false);
				Thread.currentThread().interrupt();
				if (whitelistEnabled) {
					host.warn("Interrupted while verifying the Baseline whitelist for " + username + ".");
				}
				return !whitelistEnabled;
			} catch (TimeoutException e) {
				loginCheck.cancel(false);
				if (currentConnection.isConnected()) {
					if (whitelistEnabled) {
						host.warn("Could not verify the Baseline whitelist for " + username + ".");
					}
					return !whitelistEnabled;
				}
			} catch (ExecutionException e) {
				if (currentConnection.isConnected()) {
					if (whitelistEnabled) {
						host.warn("Could not verify the Baseline whitelist for " + username + ".");
					}
					return !whitelistEnabled;
				}
			}
		}
		if (!whitelistEnabled) {
			updateCachedProfile(playerId);
			return true;
		}
		return isPlayerAllowedFromCache(username, playerId);
	}

	/** Checks the active server's current whitelist policy without querying or using the offline cache live. */
	public static boolean canJoin(UUID playerId) {
		if (playerId == null) {
			return false;
		}
		MinecraftServerRuntime<?> runtime = activeRuntime;
		return runtime == null || runtime.isPlayerAllowedByCurrentState(playerId);
	}

	private void startBaseline(S server) {
		prepareWhitelist(server);
		connectedWhitelistPlayers = Set.of();
		connectedWhitelistLoaded = false;
		connection = createConnection(server);
		imageUploadReceiver = new UploadReceiver(connection, config.language());
		startupEventPending = true;
		lastStatusTick = -STATUS_INTERVAL_TICKS;
		serverStartedAtNanos = System.nanoTime();
		connection.start();
	}

	private RelayConnection createConnection(S server) {
		Config currentConfig = config;
		return new RelayConnection(currentConfig, host.createLogger(),
				message -> host.execute(server, () -> {
					messageHistory.add(message);
					host.displayMessage(server, currentConfig, message);
				}),
				playerId -> host.execute(server, () -> host.refreshNickname(server, playerId)),
				event -> host.execute(server, () -> {
					RelayConnection currentConnection = connection;
					String currentServerId = currentConnection == null
							? currentConfig.serverId() : currentConnection.serverScope();
					if (EventDisplayPolicy.isLocallyPublishedJoin(event, currentServerId)) {
						return;
					}
					messageHistory.add(event);
					if (EventDisplayPolicy.shouldDisplayLive(event, currentServerId)) {
						host.displayEvent(server, currentConfig, event);
					}
				}), whitelistCache,
				frame -> host.execute(server, () -> host.syncMentionDirectory(server, frame)),
				message -> host.execute(server, () -> host.deliverPrivateMessage(server, message)),
				result -> host.execute(server, () -> host.displayPrivateMessageResult(server, result)),
				revokedPlayerIds -> host.execute(server, () -> revokedPlayerIds.forEach(
						playerId -> host.kickPlayer(server, playerId, currentConfig.language().whitelistAccessRevoked()))),
			this::updateConnectedWhitelist);
	}

	private boolean isPlayerAllowedByCurrentState(UUID playerId) {
		Config currentConfig = config;
		if (currentConfig == null || !currentConfig.whitelistEnabled()) {
			return true;
		}
		RelayConnection currentConnection = connection;
		if (currentConnection != null && currentConnection.isConnected()) {
			return connectedWhitelistLoaded && connectedWhitelistPlayers.contains(playerId);
		}
		Cache currentCache = whitelistCache;
		return currentCache != null && currentCache.allows(playerId);
	}

	private void updateConnectedWhitelist(Optional<Set<UUID>> allowedPlayers) {
		if (allowedPlayers.isEmpty()) {
			connectedWhitelistPlayers = Set.of();
			connectedWhitelistLoaded = false;
		} else {
			connectedWhitelistPlayers = Set.copyOf(allowedPlayers.orElseThrow());
			connectedWhitelistLoaded = true;
		}
	}

	private boolean isPlayerAllowedFromCache(String username, UUID playerId) {
		Cache currentCache = whitelistCache;
		if (currentCache == null) {
			return false;
		}
		BaselinePlayerProfile cachedProfile = currentCache.whitelistedPlayer(playerId);
		if (cachedProfile == null) {
			return false;
		}
		applyCachedProfile(playerId, cachedProfile);
		Registry.setOriginalUsername(playerId, username);
		return true;
	}

	private void updateCachedProfile(UUID playerId) {
		Cache currentCache = whitelistCache;
		BaselinePlayerProfile cachedProfile = currentCache == null ? null : currentCache.player(playerId);
		if (cachedProfile != null) {
			applyCachedProfile(playerId, cachedProfile);
		}
	}

	private static void applyCachedProfile(UUID playerId, BaselinePlayerProfile cachedProfile) {
		Registry.setNickname(playerId, cachedProfile.nickname() == null ? "" : cachedProfile.nickname());
		Registry.setRoleColor(playerId, cachedProfile.colour());
	}

	private void prepareWhitelist(S server) {
		if (config == null) {
			config = host.createConfig(server);
		}
		if (whitelistCache == null) {
			whitelistCache = host.createWhitelistCache(server, config);
		}
	}
}