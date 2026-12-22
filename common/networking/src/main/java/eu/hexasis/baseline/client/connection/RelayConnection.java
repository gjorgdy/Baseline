package eu.hexasis.baseline.client.connection;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.config.ClientConfig;
import eu.hexasis.baseline.client.image.UploadAssembler;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.client.whitelist.SnapshotAssembler;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineImageUploadCodec;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselinePlatform;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginRequest;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerPresence;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageRequest;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineSnapshotChunkAssembler;
import eu.hexasis.baseline.protocol.BaselineSyncChunk;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineUserSubscription;
import eu.hexasis.baseline.protocol.BaselineUserUpdate;
import eu.hexasis.baseline.protocol.BaselineWhitelistSnapshot;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class RelayConnection {
	private static final int RECONNECT_DELAY_SECONDS = 5;
	private static final int MENTION_QUERY_TIMEOUT_SECONDS = 5;
	private static final int MAX_CACHED_MENTION_COLORS = 256;
	private static final int OUTBOUND_QUEUE_CAPACITY = 256;
	private static final int OUTBOUND_IMAGE_QUEUE_CAPACITY = 1;
	private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(5))
			.build();

	public enum SendResult {
		ACCEPTED,
		NOT_CONNECTED,
		QUEUE_FULL
	}

	private final ClientConfig config;
	private final Logger logger;
	private final Consumer<BaselineChatMessage> chatHandler;
	private final Consumer<BaselineEvent> eventHandler;
	private final Consumer<UUID> nicknameUpdateHandler;
	private final Cache whitelistCache;
	private final Consumer<BaselinePrivateMessage> privateMessageHandler;
	private final Consumer<BaselinePrivateMessageResult> privateMessageResultHandler;
	private final Consumer<Set<UUID>> whitelistUpdatedHandler;
	private final Consumer<Optional<Set<UUID>>> whitelistSnapshotHandler;
	private final Consumer<List<BaselineDiscordEmoji>> discordEmojiSnapshotHandler;
	private final Map<String, BaselineOnlinePlayer> onlinePlayers = new ConcurrentHashMap<>();
	private final Set<UUID> pendingLocalPlayerLogins = ConcurrentHashMap.newKeySet();
	private volatile Set<UUID> localPlayerIds = Set.of();
	private BaselineServerStatus latestServerStatus;
	private final Map<UUID, CompletableFuture<BaselinePlayerLoginResult>> pendingPlayerLoginChecks =
			new ConcurrentHashMap<>();
	private final Map<UUID, CompletableFuture<BaselineMentionSuggestions>> pendingMentionQueries =
			new ConcurrentHashMap<>();
	private final Map<String, String> mentionColors = new ConcurrentHashMap<>();
	private final SnapshotAssembler whitelistSnapshotAssembler = new SnapshotAssembler();
	private final LinkedBlockingQueue<String> outbound = new LinkedBlockingQueue<>(OUTBOUND_QUEUE_CAPACITY);
	private final LinkedBlockingQueue<BaselineImageUpload> outboundImages =
			new LinkedBlockingQueue<>(OUTBOUND_IMAGE_QUEUE_CAPACITY);
	private final UploadAssembler inboundImageAssembler = new UploadAssembler();
	private final Set<BaselineUserSubscription> pendingUserSubscriptions =
			java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final Set<BaselineUserSubscription> requestedUserSubscriptions =
			java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final BaselineSnapshotChunkAssembler<BaselineOnlinePlayer> syncSnapshotAssembler =
			new BaselineSnapshotChunkAssembler<>(BaselineProtocol.MAX_SYNC_CHUNKS,
					BaselineProtocol.SYNC_CHUNK_SIZE, false);
	private final BaselineSnapshotChunkAssembler<BaselineDiscordEmoji> discordEmojiSnapshotAssembler =
			new BaselineSnapshotChunkAssembler<>(BaselineProtocol.MAX_DISCORD_EMOJI_CHUNKS,
					BaselineProtocol.DISCORD_EMOJI_SNAPSHOT_CHUNK_SIZE, false);
	private final Map<String, BaselinePlayerPresence> pendingPresenceUpdates = new LinkedHashMap<>();
	private final Object connectionLock = new Object();
	private final CountDownLatch gracefulStopComplete = new CountDownLatch(1);
	private volatile boolean running = true;
	private volatile boolean gracefulStop;
	private boolean connected;
	private volatile WebSocket activeSocket;
	private volatile String networkScope = "baseline";
	private volatile String serverScope;
	private volatile String generalChannelName = "general";
	private boolean awaitingInitialSync;

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler) {
		this(config, logger, chatHandler, ignored -> { }, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler, null);
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			Cache whitelistCache) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler,
				whitelistCache, ignored -> { }, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			Cache whitelistCache,
			Consumer<BaselinePrivateMessage> privateMessageHandler,
			Consumer<BaselinePrivateMessageResult> privateMessageResultHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler, whitelistCache,
				privateMessageHandler, privateMessageResultHandler, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			Cache whitelistCache,
			Consumer<BaselinePrivateMessage> privateMessageHandler,
			Consumer<BaselinePrivateMessageResult> privateMessageResultHandler,
			Consumer<Set<UUID>> whitelistUpdatedHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler, whitelistCache,
				privateMessageHandler, privateMessageResultHandler, whitelistUpdatedHandler, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			Cache whitelistCache,
			Consumer<BaselinePrivateMessage> privateMessageHandler,
			Consumer<BaselinePrivateMessageResult> privateMessageResultHandler,
			Consumer<Set<UUID>> whitelistUpdatedHandler,
			Consumer<Optional<Set<UUID>>> whitelistSnapshotHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler, whitelistCache,
				privateMessageHandler, privateMessageResultHandler, whitelistUpdatedHandler,
				whitelistSnapshotHandler, ignored -> { });
	}

	public RelayConnection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			Cache whitelistCache,
			Consumer<BaselinePrivateMessage> privateMessageHandler,
			Consumer<BaselinePrivateMessageResult> privateMessageResultHandler,
			Consumer<Set<UUID>> whitelistUpdatedHandler,
			Consumer<Optional<Set<UUID>>> whitelistSnapshotHandler,
			Consumer<List<BaselineDiscordEmoji>> discordEmojiSnapshotHandler) {
		this.config = config;
		this.logger = logger;
		this.chatHandler = chatHandler;
		this.nicknameUpdateHandler = nicknameUpdateHandler;
		this.eventHandler = eventHandler;
		this.whitelistCache = whitelistCache;
		this.privateMessageHandler = privateMessageHandler;
		this.privateMessageResultHandler = privateMessageResultHandler;
		this.whitelistUpdatedHandler = whitelistUpdatedHandler;
		this.whitelistSnapshotHandler = whitelistSnapshotHandler;
		this.discordEmojiSnapshotHandler = discordEmojiSnapshotHandler;
		this.serverScope = serverId(config);
	}

	public void start() {
		Thread thread = new Thread(this::connectLoop, "baseline-connection");
		thread.setDaemon(true);
		thread.start();
	}

	public SendResult sendChat(UUID playerUuid, String playerName, String text) {
		String originalUsername = Registry.originalUsernameFor(playerUuid, playerName);
		String displayName = Registry.displayNameFor(playerUuid, playerName);
		boolean global = text.startsWith("!");
		String message = normalizeMessage(text);
		if (message.isBlank()) {
			return SendResult.ACCEPTED;
		}

		String channel = global ? globalChannel() : localChatChannel();
		BaselineUser user = gameUser(config, playerUuid, displayName);
		synchronized (connectionLock) {
			if (!connected) {
				chatHandler.accept(offlineChatMessage(config, playerUuid, originalUsername, text, serverScope)
						.withMentionColors(Map.copyOf(mentionColors)));
				return SendResult.NOT_CONNECTED;
			}
			JsonObject data = new JsonObject();
			data.addProperty("channel", channel);
			data.add("user", BaselineProtocol.encodeUser(user));
			data.addProperty("message", message);
			data.addProperty("source_username", originalUsername);
			String frame = BaselineProtocol.frame("MESSAGE", data);
			if (!outbound.offer(frame)) {
				return SendResult.QUEUE_FULL;
			}
		}
		chatHandler.accept(new BaselineChatMessage(
				serverScope, serverName(config), channel, user, message,
				BaselinePlatform.fromId(config.platformId()).displayName(), originalUsername)
					.withMentionColors(Map.copyOf(mentionColors)));
		return SendResult.ACCEPTED;
	}

	public SendResult sendImageUpload(BaselineImageUpload upload) {
		synchronized (connectionLock) {
			if (!connected) {
				return SendResult.NOT_CONNECTED;
			}
			return outboundImages.offer(upload) ? SendResult.ACCEPTED : SendResult.QUEUE_FULL;
		}
	}

	public SendResult sendPrivateMessage(UUID senderId, String recipientName, String message) {
		String frame = BaselineProtocol.encodePrivateMessageRequest(
				new BaselinePrivateMessageRequest(senderId, recipientName, message));
		synchronized (connectionLock) {
			if (!connected) {
				return SendResult.NOT_CONNECTED;
			}
			return outbound.offer(frame) ? SendResult.ACCEPTED : SendResult.QUEUE_FULL;
		}
	}

	public List<BaselineOnlinePlayer> onlinePlayers() {
		return onlinePlayers.values().stream()
				.sorted(Comparator.comparing(BaselineOnlinePlayer::username, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(BaselineOnlinePlayer::serverId))
				.toList();
	}

	public List<String> onlinePlayerSuggestions(String query) {
		String prefix = query == null ? "" : query.toLowerCase(Locale.ROOT);
		List<BaselineOnlinePlayer> players = onlinePlayers();
		Map<String, Long> nameCounts = players.stream().collect(Collectors.groupingBy(
				player -> player.username().toLowerCase(Locale.ROOT), Collectors.counting()));
		return players.stream()
				.map(player -> nameCounts.get(player.username().toLowerCase(Locale.ROOT)) > 1
						? player.username() + "@" + player.serverId() : player.username())
				.filter(suggestion -> suggestion.toLowerCase(Locale.ROOT).startsWith(prefix))
				.distinct()
				.sorted(String.CASE_INSENSITIVE_ORDER)
				.toList();
	}

	public Optional<BaselineImageUpload> acceptImageUploadChunk(
			UUID playerUuid, String playerName, BaselineImageUploadChunk chunk) {
		return acceptImageUploadChunk(playerUuid, playerName, chunk, false);
	}

	public Optional<BaselineImageUpload> acceptImageUploadChunk(
			UUID playerUuid, String playerName, BaselineImageUploadChunk chunk, boolean globalChannel) {
		BaselineUser user = gameUser(config, playerUuid,
				Registry.displayNameFor(playerUuid, playerName));
		String channel = globalChannel ? globalChannel() : localChatChannel();
		return inboundImageAssembler.accept(playerUuid, user, channel, chunk);
	}

	public void removeIncompleteImageUpload(UUID playerUuid) {
		inboundImageAssembler.removeForPlayer(playerUuid);
	}

	public void clearIncompleteImageUploads() {
		inboundImageAssembler.clear();
	}

	public void cleanupIncompleteImageUploads() {
		inboundImageAssembler.cleanupExpired();
	}

	public boolean isConnected() {
		synchronized (connectionLock) {
			return connected;
		}
	}

	/** Requests the latest user profile and server-scoped whitelist decision for a login attempt. */
	public CompletableFuture<BaselinePlayerLoginResult> requestPlayerLoginCheck(UUID playerId, String username) {
		UUID requestId = UUID.randomUUID();
		CompletableFuture<BaselinePlayerLoginResult> result = new CompletableFuture<>();
		result.whenComplete((ignored, failure) -> pendingPlayerLoginChecks.remove(requestId, result));
		String frame;
		try {
			frame = BaselineProtocol.encodePlayerLoginRequest(
					new BaselinePlayerLoginRequest(requestId, playerId, username, config.platformId()));
		} catch (IllegalArgumentException e) {
			return CompletableFuture.failedFuture(e);
		}
		pendingPlayerLoginChecks.put(requestId, result);
		synchronized (connectionLock) {
			if (!connected) {
				result.completeExceptionally(new IllegalStateException("Relay is not connected"));
			} else if (!outbound.offer(frame)) {
				result.completeExceptionally(new IllegalStateException("Outbound queue is full"));
			}
		}
		return result;
	}

	/** Requests bounded linked-user mention suggestions asynchronously through the relay. */
	public CompletableFuture<BaselineMentionSuggestions> requestMentionSuggestions(String prefix) {
		UUID requestId = UUID.randomUUID();
		String frame;
		try {
			frame = BaselineProtocol.encodeMentionQuery(new BaselineMentionQuery(requestId, prefix));
		} catch (IllegalArgumentException e) {
			return CompletableFuture.failedFuture(e);
		}
		CompletableFuture<BaselineMentionSuggestions> result = new CompletableFuture<>();
		result.orTimeout(MENTION_QUERY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		result.whenComplete((ignored, failure) -> pendingMentionQueries.remove(requestId, result));
		pendingMentionQueries.put(requestId, result);
		synchronized (connectionLock) {
			if (!connected) {
				result.completeExceptionally(new IllegalStateException("Relay is not connected"));
			} else if (!outbound.offer(frame)) {
				result.completeExceptionally(new IllegalStateException("Outbound queue is full"));
			}
		}
		return result;
	}

	public SendResult sendEvent(int color, String title, String icon, String image, String content) {
		return sendEvent(color, title, icon, image, content, null);
	}

	public SendResult sendEvent(
			int color, String title, String icon, String image, String content, String author) {
		return sendEvent(color, title, icon, image, content, author, null);
	}

	public SendResult sendEvent(
			int color, String title, String icon, String image, String content, String author, Integer authorColor) {
		BaselineEvent event = new BaselineEvent(
				serverScope, serverName(config),
				localChatChannel(),
				color, title, icon, image, content, author, authorColor);
		BaselineProtocol.validateEvent(event);
		synchronized (connectionLock) {
			if (!connected) {
				return SendResult.NOT_CONNECTED;
			}
			if (!outbound.offer(BaselineProtocol.encodeEvent(event))) {
				return SendResult.QUEUE_FULL;
			}
		}
		eventHandler.accept(event);
		return SendResult.ACCEPTED;
	}

	public SendResult sendStatus(long uptimeSeconds, int maxPlayers, List<BaselineServerStatus.Player> players) {
		BaselineServerStatus status = new BaselineServerStatus(
				serverScope, serverName(config), uptimeSeconds, maxPlayers, players, config.platformId());
		return sendStatus(status, players);
	}

	public SendResult sendStatus(long uptimeSeconds, long serverStartedAtMillis,
			int maxPlayers, List<BaselineServerStatus.Player> players) {
		BaselineServerStatus status = new BaselineServerStatus(
				serverScope, serverName(config), uptimeSeconds, serverStartedAtMillis,
				maxPlayers, players, config.platformId());
		return sendStatus(status, players);
	}

	private SendResult sendStatus(BaselineServerStatus status, List<BaselineServerStatus.Player> players) {
		Set<UUID> currentLocalPlayerIds = new HashSet<>();
		for (BaselineServerStatus.Player player : players) {
			currentLocalPlayerIds.add(player.id());
		}
		localPlayerIds = Set.copyOf(currentLocalPlayerIds);
		pendingLocalPlayerLogins.removeAll(currentLocalPlayerIds);
		String frame = BaselineProtocol.encodeServerStatus(status);
		synchronized (connectionLock) {
			latestServerStatus = status;
			if (!connected) {
				return SendResult.NOT_CONNECTED;
			}
			return outbound.offer(frame) ? SendResult.ACCEPTED : SendResult.QUEUE_FULL;
		}
	}

	/** Keeps a local player's profile while its login is being resolved and admitted. */
	public void beginLocalPlayerLogin(UUID playerId) {
		if (playerId != null) {
			pendingLocalPlayerLogins.add(playerId);
		}
	}

	/** Stops preserving a local player's profile when its login is denied or otherwise fails. */
	public void cancelLocalPlayerLogin(UUID playerId) {
		if (playerId != null) {
			pendingLocalPlayerLogins.remove(playerId);
		}
	}

	public String localChatChannel() {
		return BaselineProtocol.channelForScope(serverScope, generalChannelName);
	}

	public String serverScope() {
		return serverScope;
	}

	public String globalChannel() {
		return BaselineProtocol.channelForScope(networkScope, generalChannelName);
	}

	public String networkScope() {
		return networkScope;
	}

	public String generalChannelName() {
		return generalChannelName;
	}

	void setActiveSocket(WebSocket socket) {
		activeSocket = socket;
	}

	void updateScopes(String networkScope, String serverScope, String generalChannelName) {
		this.networkScope = networkScope;
		this.serverScope = serverScope;
		this.generalChannelName = generalChannelName;
	}

	void beginInitialSync() {
		awaitingInitialSync = true;
		syncSnapshotAssembler.reset();
		pendingPresenceUpdates.clear();
	}

	synchronized boolean handleSyncSnapshot(Frame frame) {
		BaselineSyncChunk chunk = BaselineProtocol.decodeSyncChunk(frame);
		List<BaselineOnlinePlayer> syncedPlayers = syncSnapshotAssembler.accept(
				chunk.snapshotId(), chunk.chunkIndex(), chunk.chunkCount(), chunk.onlinePlayers());
		if (syncedPlayers == null) {
			return false;
		}
		Set<UUID> onlinePlayerIds = new HashSet<>();
		onlinePlayers.clear();
		for (BaselineOnlinePlayer player : syncedPlayers) {
			if (player.platform().equals(config.platformId())) {
				onlinePlayers.put(player.serverId() + ":" + player.playerId(), player);
			}
		}
		requestedUserSubscriptions.clear();
		pendingUserSubscriptions.clear();
		List<BaselinePlayerPresence> presenceUpdates = List.copyOf(pendingPresenceUpdates.values());
		pendingPresenceUpdates.clear();
		awaitingInitialSync = false;
		presenceUpdates.forEach(this::applyPlayerPresence);
		for (BaselineOnlinePlayer player : onlinePlayers.values()) {
			onlinePlayerIds.add(player.playerId());
		}
		Set<UUID> retainedPlayerIds = new HashSet<>(onlinePlayerIds);
		retainedPlayerIds.addAll(localPlayerIds);
		retainedPlayerIds.addAll(pendingLocalPlayerLogins);
		Registry.retainOnlinePlayers(retainedPlayerIds).forEach(nicknameUpdateHandler);
		for (UUID playerId : onlinePlayerIds) {
			requestUserSubscription(config.platformId(), playerId);
		}
		return true;
	}

	public static BaselineChatMessage offlineChatMessage(
			ClientConfig config, UUID playerUuid, String playerName, String text) {
		return offlineChatMessage(config, playerUuid, playerName, text, serverId(config));
	}

	private static BaselineChatMessage offlineChatMessage(
			ClientConfig config, UUID playerUuid, String playerName, String text, String serverId) {
		String message = normalizeMessage(text);
		String originalUsername = Registry.originalUsernameFor(playerUuid, playerName);
		return new BaselineChatMessage(serverId, serverName(config),
				BaselineProtocol.offlineChannelForServer(serverId),
				gameUser(config, playerUuid, Registry.displayNameFor(playerUuid, playerName)), message,
				BaselinePlatform.fromId(config.platformId()).displayName(), originalUsername);
	}

	private static BaselineUser gameUser(ClientConfig config, UUID playerUuid, String nickname) {
		return new BaselineUser(playerUuid, nickname, Map.of(config.platformId(), playerUuid.toString()),
				Registry.roleColorFor(playerUuid));
	}

	private static String serverId(ClientConfig config) {
		return config.category("this_server").requireString("id");
	}

	private static String serverName(ClientConfig config) {
		return config.category("this_server").requireString("display_name");
	}

	public static String normalizeMessage(String text) {
		return text.startsWith("!") ? text.substring(1).stripLeading() : text;
	}

	public void stop() {
		running = false;
		gracefulStop = false;
		gracefulStopComplete.countDown();
		synchronized (connectionLock) {
			connected = false;
			outbound.clear();
			outboundImages.clear();
		}
		failPendingPlayerLoginChecks(new IllegalStateException("Relay connection stopped"));
		failPendingMentionQueries(new IllegalStateException("Relay connection stopped"));
		WebSocket socket = activeSocket;
		if (socket != null) {
			socket.abort();
		}
	}

	/** Stops after the currently queued frames have been sent. */
	public void stopAfterQueuedEvents() {
		synchronized (connectionLock) {
			if (!connected) {
				stop();
				return;
			}
			running = false;
			gracefulStop = true;
			connected = false;
		}
		try {
			if (!gracefulStopComplete.await(3, TimeUnit.SECONDS)) {
				logger.warn("Timed out while sending the final server event.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			logger.warn("Interrupted while sending the final server event.");
		}
	}

	private void connectLoop() {
		boolean failureWarningLogged = false;
		while (running) {
			RelaySocketListener listener = new RelaySocketListener(this, config);
			try {
				WebSocket socket = HTTP_CLIENT.newWebSocketBuilder()
						.connectTimeout(Duration.ofSeconds(5))
						.buildAsync(config.endpoint(), listener)
						.get(10, TimeUnit.SECONDS);
				activeSocket = socket;
				listener.registration().get(10, TimeUnit.SECONDS);

				synchronized (connectionLock) {
					connected = true;
					if (latestServerStatus != null) {
						BaselineServerStatus status = new BaselineServerStatus(
								serverScope, latestServerStatus.serverName(), latestServerStatus.uptimeSeconds(),
								latestServerStatus.serverStartedAtMillis(), latestServerStatus.maxPlayers(),
								latestServerStatus.players(), latestServerStatus.platform());
						if (!outbound.offer(BaselineProtocol.encodeServerStatus(status))) {
							logger.warn("Could not queue the latest server status after connecting to the relay.");
						}
					}
					enqueuePendingUserSubscriptions();
				}
				failureWarningLogged = false;
				logger.info("Connected to the relay at " + config.endpoint()
						+ " as " + serverScope + ".");
				Thread writerThread = startWriter(socket);
				try {
					listener.closed().get();
				} finally {
					synchronized (connectionLock) {
						connected = false;
						outbound.clear();
						outboundImages.clear();
						pendingUserSubscriptions.clear();
						requestedUserSubscriptions.clear();
					}
					failPendingPlayerLoginChecks(new IllegalStateException("Relay connection closed"));
					failPendingMentionQueries(new IllegalStateException("Relay connection closed"));
					socket.abort();
					writerThread.interrupt();
					writerThread.join(1000);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			} catch (ExecutionException | TimeoutException e) {
				listener.abort();
				if (running && !failureWarningLogged) {
					logger.warn("Relay connection failed: " + e.getMessage());
					failureWarningLogged = true;
				}
			} finally {
				whitelistSnapshotHandler.accept(Optional.empty());
				failPendingPlayerLoginChecks(new IllegalStateException("Relay connection unavailable"));
				failPendingMentionQueries(new IllegalStateException("Relay connection unavailable"));
				activeSocket = null;
				onlinePlayers.clear();
				Set<UUID> retainedPlayerIds = new HashSet<>();
				if (running) {
					retainedPlayerIds.addAll(localPlayerIds);
					retainedPlayerIds.addAll(pendingLocalPlayerLogins);
				} else {
					localPlayerIds = Set.of();
					pendingLocalPlayerLogins.clear();
				}
				Registry.retainOnlinePlayers(retainedPlayerIds).forEach(nicknameUpdateHandler);
			}

			if (running) {
				try {
					TimeUnit.SECONDS.sleep(RECONNECT_DELAY_SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return;
				}
			}
		}
	}

	private Thread startWriter(WebSocket socket) {
		Thread thread = new Thread(() -> {
			try {
				boolean preferImage = false;
				while ((running || gracefulStop) && !socket.isOutputClosed()) {
					BaselineImageUpload upload = preferImage ? outboundImages.poll() : null;
					if (upload != null) {
						socket.sendBinary(BaselineImageUploadCodec.encode(upload), true).join();
						preferImage = false;
						continue;
					}
					String frame = outbound.poll(100, TimeUnit.MILLISECONDS);
					if (frame != null) {
						socket.sendText(frame, true).join();
						synchronized (connectionLock) {
							enqueuePendingUserSubscriptions();
						}
						preferImage = true;
						continue;
					}
					upload = outboundImages.poll();
					if (upload != null) {
						socket.sendBinary(BaselineImageUploadCodec.encode(upload), true).join();
						preferImage = false;
					} else if (gracefulStop) {
						gracefulStopComplete.countDown();
						socket.sendClose(WebSocket.NORMAL_CLOSURE, "Minecraft server stopping").join();
						return;
					}
				}
			} catch (RuntimeException | InterruptedException e) {
				if (running && !socket.isOutputClosed()) {
					logger.warn("Failed to send queued message to the relay: " + e.getMessage());
				}
				socket.abort();
				if (e instanceof InterruptedException) {
					Thread.currentThread().interrupt();
				}
			} finally {
				if (gracefulStop) {
					gracefulStopComplete.countDown();
				}
			}
		}, "baseline-writer");
		thread.setDaemon(true);
		thread.start();
		return thread;
	}

	void handleServerFrame(Frame frame) {
		JsonObject data = frame.data();
		switch (frame.type()) {
			case "CHAT" -> {
				try {
					BaselineChatMessage received = BaselineProtocol.decodeChat(frame);
					BaselineUser user = received.user();
					if (serverScope.equals(received.sourceServerId())) {
						return;
					}
					chatHandler.accept(new BaselineChatMessage(
							received.sourceServerId(), received.sourceServerName(), received.channel(),
							user, received.message(), received.sourcePlatform(), received.sourceUsername(),
							received.replyToNickname(), received.replyToMessage(), received.mentionColors()));
				} catch (IllegalArgumentException e) {
					logger.warn("Ignoring malformed chat from the relay.", e);
				}
			}
			case "EVENT" -> {
				try {
					BaselineEvent received = BaselineProtocol.decodeEvent(frame);
					if (!serverScope.equals(received.sourceServerId())) {
						eventHandler.accept(received);
					}
				} catch (IllegalArgumentException e) {
					logger.warn("Ignoring malformed event from the relay.", e);
				}
			}
			case "ERROR" -> logger.warn("Relay: " + BaselineProtocol.requireString(data, "message"));
			case "WHITELIST_SYNC" -> handleWhitelistSnapshot(frame);
			case "PLAYER_LOGIN_RESULT" -> handlePlayerLoginResult(frame);
			case "MENTION_SUGGESTIONS" -> handleMentionSuggestions(frame);
			case "DISCORD_EMOJI_SNAPSHOT" -> handleDiscordEmojiSnapshot(frame);
			case "PLAYER_PRESENCE" -> handlePlayerPresence(frame);
			case "USER_UPDATE" -> handleUserUpdate(frame);
			case "PRIVATE_MESSAGE_DELIVER" -> handlePrivateMessage(frame);
			case "PRIVATE_MESSAGE_RESULT" -> handlePrivateMessageResult(frame);
			default -> {
			}
		}
	}

	private void handlePlayerPresence(Frame frame) {
		try {
			BaselinePlayerPresence presence = BaselineProtocol.decodePlayerPresence(frame);
			BaselineOnlinePlayer player = presence.player();
			String key = player.serverId() + ":" + player.playerId();
			if (awaitingInitialSync || syncSnapshotAssembler.isAssembling()) {
				pendingPresenceUpdates.put(key, presence);
				return;
			}
			applyPlayerPresence(presence);
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed player presence from the relay.", e);
		}
	}

	private void applyPlayerPresence(BaselinePlayerPresence presence) {
		BaselineOnlinePlayer player = presence.player();
		if (!player.platform().equals(config.platformId())) {
			return;
		}
		String key = player.serverId() + ":" + player.playerId();
		if (presence.online()) {
			onlinePlayers.put(key, player);
			requestUserSubscription(player.platform(), player.playerId());
		} else {
			onlinePlayers.remove(key);
			if (isOnline(player.platform(), player.playerId())) {
				return;
			}
			unsubscribeFromUser(player.platform(), player.playerId());
			if (isLocallyOnlineOrJoining(player.playerId())) {
				return;
			}
			if (Registry.remove(player.playerId())) {
				nicknameUpdateHandler.accept(player.playerId());
			}
		}
	}

	private void handleUserUpdate(Frame frame) {
		try {
			BaselineUserUpdate update = BaselineProtocol.decodeUserUpdate(frame);
			BaselineUserSubscription subscription = new BaselineUserSubscription(update.platform(), update.playerId());
			if (!update.platform().equals(config.platformId()) || !isOnline(update.platform(), update.playerId())
					|| !requestedUserSubscriptions.contains(subscription)) {
				return;
			}
			boolean changed = Registry.setNickname(
					update.playerId(), update.nickname() == null ? "" : update.nickname());
			changed |= Registry.setRoleColor(update.playerId(), update.roleColor());
			changed |= Registry.setOriginalUsername(update.playerId(), update.username());
			changed |= Registry.setRoles(update.playerId(), update.roles());
			if (changed) {
				nicknameUpdateHandler.accept(update.playerId());
			}
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed user update from the relay.", e);
		}
	}

	private boolean isOnline(String platform, UUID playerId) {
		return onlinePlayers.values().stream().anyMatch(
				player -> player.platform().equals(platform) && player.playerId().equals(playerId));
	}

	private boolean isLocallyOnlineOrJoining(UUID playerId) {
		return localPlayerIds.contains(playerId) || pendingLocalPlayerLogins.contains(playerId);
	}

	private void requestUserSubscription(String platform, UUID playerId) {
		BaselineUserSubscription subscription = new BaselineUserSubscription(platform, playerId);
		if (requestedUserSubscriptions.add(subscription)) {
			pendingUserSubscriptions.add(subscription);
		}
		synchronized (connectionLock) {
			enqueuePendingUserSubscriptions();
		}
	}

	private void unsubscribeFromUser(String platform, UUID playerId) {
		BaselineUserSubscription subscription = new BaselineUserSubscription(platform, playerId);
		pendingUserSubscriptions.remove(subscription);
		boolean wasRequested = requestedUserSubscriptions.remove(subscription);
		if (!wasRequested) {
			return;
		}
		synchronized (connectionLock) {
			if (connected) {
				outbound.offer(BaselineProtocol.encodeUserSubscription("USER_UNSUBSCRIBE", playerId, platform));
			}
		}
	}

	private void handlePrivateMessage(Frame frame) {
		try {
			privateMessageHandler.accept(BaselineProtocol.decodePrivateMessage(frame));
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed private message from the relay.", e);
		}
	}

	private void handlePrivateMessageResult(Frame frame) {
		try {
			privateMessageResultHandler.accept(BaselineProtocol.decodePrivateMessageResult(frame));
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed private message result from the relay.", e);
		}
	}

	private void handlePlayerLoginResult(Frame frame) {
		try {
			BaselinePlayerLoginResult result = BaselineProtocol.decodePlayerLoginResult(frame);
			if (!config.platformId().equals(result.platform())) {
				throw new IllegalArgumentException("Player login result platform does not match this connection");
			}
			CompletableFuture<BaselinePlayerLoginResult> pending = pendingPlayerLoginChecks.remove(result.requestId());
			boolean changed = Registry.setNickname(result.playerId(), result.nickname() == null ? "" : result.nickname());
			changed |= Registry.setRoleColor(result.playerId(), result.colour());
			changed |= Registry.setOriginalUsername(result.playerId(), result.username());
			changed |= Registry.setRoles(result.playerId(), result.roles());
			if (whitelistCache != null) {
				try {
					whitelistCache.updatePlayer(
							new BaselinePlayerProfile(result.playerId(), result.nickname(), result.colour()),
							result.whitelisted());
				} catch (IOException e) {
					logger.warn("Could not persist the latest player profile: " + e.getMessage());
				}
			}
			if (changed) {
				nicknameUpdateHandler.accept(result.playerId());
			}
			if (pending != null) {
				pending.complete(result);
			}
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed player login result from the relay.", e);
		}
	}

	private void handleMentionSuggestions(Frame frame) {
		try {
			BaselineMentionSuggestions result = BaselineProtocol.decodeMentionSuggestions(frame);
			CompletableFuture<BaselineMentionSuggestions> pending =
					pendingMentionQueries.remove(result.requestId());
			if (pending != null) {
				cacheMentionColors(result);
				pending.complete(result);
			}
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed mention suggestions from the relay.", e);
		}
	}

	private void handleDiscordEmojiSnapshot(Frame frame) {
		try {
			var snapshot = BaselineProtocol.decodeDiscordEmojiSnapshotChunk(frame);
			List<BaselineDiscordEmoji> completeSnapshot = discordEmojiSnapshotAssembler.accept(
					snapshot.snapshotId(), snapshot.chunkIndex(), snapshot.chunkCount(), snapshot.emojis());
			if (completeSnapshot != null) {
				if (completeSnapshot.size() > BaselineProtocol.MAX_DISCORD_EMOJI_COUNT) {
					throw new IllegalArgumentException("Discord emoji snapshot exceeds the supported size");
				}
				discordEmojiSnapshotHandler.accept(completeSnapshot);
			}
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed Discord emoji snapshot from the relay.", e);
		}
	}

	private void cacheMentionColors(BaselineMentionSuggestions suggestions) {
		if (mentionColors.size() + suggestions.suggestions().size() > MAX_CACHED_MENTION_COLORS) {
			mentionColors.clear();
		}
		for (var suggestion : suggestions.suggestions()) {
			mentionColors.put(suggestion.displayName(), suggestion.roleColor());
		}
	}

	private void enqueuePendingUserSubscriptions() {
		if (!connected) {
			return;
		}
		for (BaselineUserSubscription subscription : pendingUserSubscriptions) {
			String request = BaselineProtocol.encodeUserSubscription(
					"USER_SUBSCRIBE", subscription.playerId(), subscription.platform());
			if (!outbound.offer(request)) {
				return;
			}
			pendingUserSubscriptions.remove(subscription);
		}
	}

	private void handleWhitelistSnapshot(Frame frame) {
		if (whitelistCache == null) {
			return;
		}
		try {
			BaselineWhitelistSnapshot snapshot = BaselineProtocol.decodeWhitelistSnapshot(frame);
			if (config.serverToken() == null || !serverScope.equals(snapshot.serverId())
					|| !config.platformId().equals(snapshot.platform())) {
				throw new IllegalArgumentException("Whitelist snapshot is not for this authenticated server");
			}
			List<BaselinePlayerProfile> completeSnapshot = whitelistSnapshotAssembler.accept(
					snapshot.snapshotId(), snapshot.chunkIndex(), snapshot.chunkCount(), snapshot.players());
			if (completeSnapshot == null) {
				return;
			}
			Set<UUID> revokedPlayers = new HashSet<>(whitelistCache.allowedPlayers());
			try {
				whitelistCache.replacePlayers(completeSnapshot);
			} catch (IOException e) {
				logger.warn("Could not persist the latest player cache: " + e.getMessage());
			}
			revokedPlayers.removeAll(whitelistCache.allowedPlayers());
			if (!revokedPlayers.isEmpty()) {
				whitelistUpdatedHandler.accept(Set.copyOf(revokedPlayers));
			}
			whitelistSnapshotHandler.accept(Optional.of(whitelistCache.allowedPlayers()));
		} catch (IllegalArgumentException e) {
			logger.warn("Ignoring malformed whitelist snapshot from the relay.", e);
		}
	}

	private void failPendingPlayerLoginChecks(Throwable failure) {
		pendingPlayerLoginChecks.values().forEach(pending -> pending.completeExceptionally(failure));
		pendingPlayerLoginChecks.clear();
	}

	private void failPendingMentionQueries(Throwable failure) {
		pendingMentionQueries.values().forEach(pending -> pending.completeExceptionally(failure));
		pendingMentionQueries.clear();
	}

}
