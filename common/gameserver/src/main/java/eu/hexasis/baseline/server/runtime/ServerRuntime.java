package eu.hexasis.baseline.server.runtime;

import eu.hexasis.baseline.client.chat.EventDisplayPolicy;
import eu.hexasis.baseline.client.chat.MessageHistory;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.image.UploadReceiver;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.server.config.GameServerConfig;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/** Owns platform-neutral Baseline lifecycle, relay, profile, and whitelist state for one game server. */
public class ServerRuntime<S> {
	private static final int STATUS_INTERVAL_TICKS = 200;
	private static final int LOGIN_CHECK_TIMEOUT_SECONDS = 10;
	private static volatile ServerRuntime<?> activeRuntime;

	private final MessageHistory messageHistory = new MessageHistory();
	private final Set<UUID> offlineWarnedPlayers = ConcurrentHashMap.newKeySet();
	private ServerRuntimeHost<S> host;
	private volatile RelayConnection connection;
	private UploadReceiver imageUploadReceiver;
	private volatile GameServerConfig config;
	private volatile Cache whitelistCache;
	private volatile Set<UUID> connectedWhitelistPlayers = Set.of();
	private volatile List<BaselineDiscordEmoji> discordEmojis = List.of();
	private volatile boolean connectedWhitelistLoaded;
	private final Object statusSnapshotLock = new Object();
	private List<BaselineServerStatus.Player> statusPlayers = List.of();
	private int statusMaxPlayers;
	private boolean startupEventPending;
	private long lastStatusTick = -STATUS_INTERVAL_TICKS;
	private volatile long lastServerTickAtNanos;
	private long serverStartedAtMillis;
	private long serverStartedAtNanos;

	/** Prepares platform-independent state before a server starts. */
	public void onServerStarting(S server, ServerRuntimeHost<S> runtimeHost) {
		activeRuntime = this;
		host = runtimeHost;
		config = null;
		whitelistCache = null;
		connectedWhitelistPlayers = Set.of();
		discordEmojis = List.of();
		connectedWhitelistLoaded = false;
		clearServerStatusSnapshot();
		lastServerTickAtNanos = 0;
		serverStartedAtMillis = 0;
		serverStartedAtNanos = 0;
		if (host.isBaselineEnabled(server)) {
			prepareWhitelist(server);
		}
	}

	/** Resets per-server state and starts the relay when it is enabled. */
	public void onServerStarted(S server, ServerRuntimeHost<S> runtimeHost) {
		activeRuntime = this;
		host = runtimeHost;
		messageHistory.clear();
		connection = null;
		discordEmojis = List.of();
		imageUploadReceiver = null;
		startupEventPending = false;
		serverStartedAtMillis = System.currentTimeMillis();
		serverStartedAtNanos = System.nanoTime();
		lastServerTickAtNanos = 0;
		clearServerStatusSnapshot();
		if (host.isBaselineEnabled(server)) {
			startBaseline(server);
		}
	}

	/** Performs shared connection startup, announcement, and periodic status work for one server tick. */
	public void onServerTick(S server, ServerRuntimeHost<S> runtimeHost, long serverTick) {
		lastServerTickAtNanos = System.nanoTime();
		host = runtimeHost;
		if (connection == null && host.isBaselineEnabled(server)) {
			startBaseline(server);
		}
		if (startupEventPending && connection != null
				&& connection.sendEvent(0x00FFFF, "server_started", null, null, null)
						== RelayConnection.SendResult.ACCEPTED) {
			startupEventPending = false;
		}
		if (connection != null && serverTick - lastStatusTick >= STATUS_INTERVAL_TICKS) {
			lastStatusTick = serverTick;
			refreshServerStatusSnapshot(server);
			publishServerStatusSnapshot();
		}
	}

	/** Returns whether the server tick callback has run within the supplied interval. */
	protected boolean hasRecentServerTick(long intervalMillis) {
		long lastTickAtNanos = lastServerTickAtNanos;
		return lastTickAtNanos != 0
				&& System.nanoTime() - lastTickAtNanos <= TimeUnit.MILLISECONDS.toNanos(intervalMillis);
	}

	/** Closes upload and relay resources and clears state for the next server lifecycle. */
	public void onServerStopping(S server, ServerRuntimeHost<S> runtimeHost) {
		host = runtimeHost;
		if (imageUploadReceiver != null) {
			imageUploadReceiver.close();
			imageUploadReceiver = null;
		}
		if (connection != null) {
			if (connection.sendEvent(0x555555, "server_closed", null, null, null)
					== RelayConnection.SendResult.ACCEPTED) {
				connection.stopAfterQueuedEvents();
			} else {
				connection.stop();
			}
			connection = null;
		}
		connectedWhitelistPlayers = Set.of();
		discordEmojis = List.of();
		connectedWhitelistLoaded = false;
		clearServerStatusSnapshot();
		lastServerTickAtNanos = 0;
		startupEventPending = false;
		config = null;
		whitelistCache = null;
		serverStartedAtMillis = 0;
		serverStartedAtNanos = 0;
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
		publishServerStatus(server, currentConnection);
	}

	/** Returns the latest complete Discord guild emoji snapshot received from Central. */
	public List<BaselineDiscordEmoji> discordEmojis() {
		return discordEmojis;
	}

	/** Captures the current server-owned status fields without publishing a relay frame. */
	public void refreshServerStatusSnapshot(S server) {
		ServerRuntimeHost<S> currentHost = host;
		if (currentHost == null) {
			return;
		}
		List<BaselineServerStatus.Player> players = List.copyOf(currentHost.players(server));
		int maxPlayers = currentHost.maxPlayers(server);
		synchronized (statusSnapshotLock) {
			statusPlayers = players;
			statusMaxPlayers = maxPlayers;
		}
	}

	/** Publishes the last captured server status snapshot without accessing live server state. */
	public void publishServerStatusSnapshot() {
		RelayConnection currentConnection = connection;
		if (currentConnection != null) {
			publishServerStatusSnapshot(currentConnection);
		}
	}

	/** Publishes a current player snapshot before routing a private message. */
	public RelayConnection.SendResult sendPrivateMessage(
			S server, UUID senderId, String recipientName, String message) {
		RelayConnection currentConnection = connection;
		if (currentConnection == null) {
			return RelayConnection.SendResult.NOT_CONNECTED;
		}
		RelayConnection.SendResult statusResult = publishServerStatus(server, currentConnection);
		if (statusResult != RelayConnection.SendResult.ACCEPTED) {
			return statusResult;
		}
		return currentConnection.sendPrivateMessage(senderId, recipientName, message);
	}

	/** Sends a mention prefix query through the relay and returns results to the requesting online player. */
	public void requestMentionSuggestions(S server, UUID playerId, UUID requestId, String prefix) {
		if (server == null || playerId == null || requestId == null) {
			throw new IllegalArgumentException("Mention query server and request identifiers must not be null");
		}
		RelayConnection currentConnection = connection;
		ServerRuntimeHost<S> currentHost = host;
		if (currentConnection == null || currentHost == null || !currentConnection.isConnected()) {
			return;
		}
		currentConnection.requestMentionSuggestions(prefix).whenComplete((result, failure) -> {
			if (failure != null || result == null) {
				return;
			}
			currentHost.execute(server, () -> {
				if (connection == currentConnection && currentHost.isBaselineEnabled(server)) {
					currentHost.deliverMentionSuggestions(server, playerId, requestId, result.suggestions());
				}
			});
		});
	}

	private RelayConnection.SendResult publishServerStatus(S server, RelayConnection currentConnection) {
		refreshServerStatusSnapshot(server);
		return publishServerStatusSnapshot(currentConnection);
	}

	private RelayConnection.SendResult publishServerStatusSnapshot(RelayConnection currentConnection) {
		List<BaselineServerStatus.Player> players;
		int maxPlayers;
		synchronized (statusSnapshotLock) {
			players = statusPlayers;
			maxPlayers = statusMaxPlayers;
		}
		RelayConnection.SendResult result = currentConnection.sendStatus(
				(System.nanoTime() - serverStartedAtNanos) / 1_000_000_000L,
				serverStartedAtMillis,
				maxPlayers, players);
		if (result == RelayConnection.SendResult.QUEUE_FULL) {
			ServerRuntimeHost<S> currentHost = host;
			if (currentHost != null) {
				currentHost.warn("Could not send server status because the outbound queue is full.");
			}
		}
		return result;
	}

	private void clearServerStatusSnapshot() {
		synchronized (statusSnapshotLock) {
			statusPlayers = List.of();
			statusMaxPlayers = 0;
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
	public GameServerConfig config() {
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

	/** Checks current access and obtains the player's profile before allowing a login. */
	public boolean isPlayerAllowedToJoin(String username, UUID playerId) {
		GameServerConfig currentConfig = config;
		if (currentConfig == null) {
			return true;
		}
		boolean whitelistEnabled = currentConfig.whitelist().booleanValue("enabled", true);
		RelayConnection currentConnection = connection;
		if (currentConnection != null) {
			currentConnection.beginLocalPlayerLogin(playerId);
		}
		boolean loginAllowed = false;
		try {
			if (currentConnection != null && currentConnection.isConnected()) {
				var loginCheck = currentConnection.requestPlayerLoginCheck(playerId, username);
				try {
					var result = PlayerLoginProfileResolver.awaitCentralResult(loginCheck);
					if (whitelistEnabled && !result.whitelisted()) {
						return false;
					}
					PlayerLoginProfileResolver.applyCentralProfile(result);
					loginAllowed = true;
					return true;
				} catch (InterruptedException e) {
					loginCheck.cancel(false);
					Thread.currentThread().interrupt();
					if (whitelistEnabled && currentConnection.isConnected()) {
						host.warn("Interrupted while verifying the whitelist for " + username + ".");
						return false;
					}
				} catch (ExecutionException e) {
					if (whitelistEnabled && currentConnection.isConnected()) {
						host.warn("Could not verify the whitelist for " + username + ".");
						return false;
					}
				}
			}
			var cachedProfile = PlayerLoginProfileResolver.cachedProfile(
					whitelistCache, playerId, whitelistEnabled);
			if (cachedProfile == null) {
				return false;
			}
			PlayerLoginProfileResolver.applyCachedProfile(cachedProfile, playerId, username);
			loginAllowed = true;
			return true;
		} finally {
			if (!loginAllowed && currentConnection != null) {
				currentConnection.cancelLocalPlayerLogin(playerId);
			}
		}
	}

	/** Checks admission asynchronously for platforms whose native access hooks are asynchronous. */
	public CompletableFuture<Boolean> isPlayerAllowedToJoinAsync(String username, UUID playerId) {
		if (username == null || username.isBlank() || playerId == null) {
			return CompletableFuture.failedFuture(
					new IllegalArgumentException("Login username and player UUID must be provided"));
		}
		GameServerConfig currentConfig = config;
		if (currentConfig == null) {
			return CompletableFuture.completedFuture(true);
		}
		RelayConnection currentConnection = connection;
		if (currentConnection != null) {
			currentConnection.beginLocalPlayerLogin(playerId);
		}
		CompletableFuture<Boolean> decision;
		if (currentConnection != null && currentConnection.isConnected()) {
			decision = currentConnection.requestPlayerLoginCheck(playerId, username)
					.orTimeout(LOGIN_CHECK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
					.handle((result, failure) -> {
						if (failure == null) {
							if (currentConfig.whitelist().booleanValue("enabled", true) && !result.whitelisted()) {
								return false;
							}
							PlayerLoginProfileResolver.applyCentralProfile(result);
							return true;
						}
						if (currentConfig.whitelist().booleanValue("enabled", true) && currentConnection.isConnected()) {
							return false;
						}
						return applyCachedLoginProfile(currentConfig, playerId, username);
					});
		} else {
			decision = CompletableFuture.completedFuture(
					applyCachedLoginProfile(currentConfig, playerId, username));
		}
		return decision.whenComplete((allowed, failure) -> {
			if (failure != null || !Boolean.TRUE.equals(allowed)) {
				if (currentConnection != null) {
					currentConnection.cancelLocalPlayerLogin(playerId);
				}
			}
		});
	}

	/** Updates the original username after the game provides it following an asynchronous admission check. */
	public void updateConnectedPlayerUsername(S server, UUID playerId, String username) {
		if (playerId == null || username == null || username.isBlank()) {
			return;
		}
		if (Registry.setOriginalUsername(playerId, username)) {
			ServerRuntimeHost<S> currentHost = host;
			if (currentHost != null) {
				currentHost.refreshNickname(server, playerId);
			}
		}
	}

	/** Checks the active server's current whitelist policy without querying or using the offline cache live. */
	public static boolean canJoin(UUID playerId) {
		if (playerId == null) {
			return false;
		}
		ServerRuntime<?> runtime = activeRuntime;
		return runtime == null || runtime.isPlayerAllowedByCurrentState(playerId);
	}

	private void startBaseline(S server) {
		prepareWhitelist(server);
		connectedWhitelistPlayers = Set.of();
		discordEmojis = List.of();
		connectedWhitelistLoaded = false;
		connection = createConnection(server);
		if (host.supportsImageUploads(server)) {
			imageUploadReceiver = new UploadReceiver(connection, config.language());
		}
		startupEventPending = true;
		lastStatusTick = -STATUS_INTERVAL_TICKS;
		if (serverStartedAtMillis == 0 || serverStartedAtNanos == 0) {
			serverStartedAtMillis = System.currentTimeMillis();
			serverStartedAtNanos = System.nanoTime();
		}
		connection.start();
	}

	private RelayConnection createConnection(S server) {
		GameServerConfig currentConfig = config;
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
				message -> host.execute(server, () -> host.deliverPrivateMessage(server, message)),
				result -> host.execute(server, () -> host.displayPrivateMessageResult(server, result)),
				revokedPlayerIds -> host.execute(server, () -> revokedPlayerIds.forEach(
						playerId -> host.kickPlayer(server, playerId, currentConfig.language().whitelistAccessRevoked()))),
				this::updateConnectedWhitelist,
				emojis -> host.execute(server, () -> {
					if (!host.isBaselineEnabled(server)) {
						return;
					}
					discordEmojis = List.copyOf(emojis);
					host.deliverDiscordEmojiSnapshot(server, discordEmojis);
				}));
	}

	private boolean applyCachedLoginProfile(GameServerConfig currentConfig, UUID playerId, String username) {
		var cachedProfile = PlayerLoginProfileResolver.cachedProfile(
				whitelistCache, playerId, currentConfig.whitelist().booleanValue("enabled", true));
		if (cachedProfile == null) {
			return !currentConfig.whitelist().booleanValue("enabled", true);
		}
		PlayerLoginProfileResolver.applyCachedProfile(cachedProfile, playerId, username);
		return true;
	}

	private boolean isPlayerAllowedByCurrentState(UUID playerId) {
		GameServerConfig currentConfig = config;
		if (currentConfig == null || !currentConfig.whitelist().booleanValue("enabled", true)) {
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

	private void prepareWhitelist(S server) {
		if (config == null) {
			config = host.createConfig(server);
		}
		if (whitelistCache == null) {
			whitelistCache = host.createWhitelistCache(server, config);
		}
	}
}