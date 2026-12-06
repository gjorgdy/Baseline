package eu.hexasis.baseline.client.connection;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.client.config.ClientConfig;
import eu.hexasis.baseline.client.image.ImageUploadAssembler;
import eu.hexasis.baseline.client.logging.Logger;
import eu.hexasis.baseline.client.nickname.NicknameRegistry;
import eu.hexasis.baseline.client.whitelist.WhitelistCache;
import eu.hexasis.baseline.client.whitelist.WhitelistSnapshotAssembler;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineImageUploadCodec;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public final class Connection {
	private static final int RECONNECT_DELAY_SECONDS = 5;
	private static final int OUTBOUND_QUEUE_CAPACITY = 256;
	private static final int OUTBOUND_IMAGE_QUEUE_CAPACITY = 1;
	private static final Pattern CHANNEL_NAME_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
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
	private final WhitelistCache whitelistCache;
	private final WhitelistSnapshotAssembler whitelistSnapshotAssembler = new WhitelistSnapshotAssembler();
	private final LinkedBlockingQueue<String> outbound = new LinkedBlockingQueue<>(OUTBOUND_QUEUE_CAPACITY);
	private final LinkedBlockingQueue<BaselineImageUpload> outboundImages =
			new LinkedBlockingQueue<>(OUTBOUND_IMAGE_QUEUE_CAPACITY);
	private final ImageUploadAssembler inboundImageAssembler = new ImageUploadAssembler();
	private final Set<UUID> pendingNicknameLookups = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private final Object connectionLock = new Object();
	private final CountDownLatch gracefulStopComplete = new CountDownLatch(1);
	private volatile boolean running = true;
	private volatile boolean gracefulStop;
	private boolean connected;
	private volatile WebSocket activeSocket;
	private volatile String channelPrefix = "baseline";
	private volatile String globalChannelName = "global";

	public Connection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler) {
		this(config, logger, chatHandler, ignored -> { }, ignored -> { });
	}

	public Connection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, ignored -> { });
	}

	public Connection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler) {
		this(config, logger, chatHandler, nicknameUpdateHandler, eventHandler, null);
	}

	public Connection(
			ClientConfig config,
			Logger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler,
			Consumer<BaselineEvent> eventHandler,
			WhitelistCache whitelistCache) {
		this.config = config;
		this.logger = logger;
		this.chatHandler = chatHandler;
		this.nicknameUpdateHandler = nicknameUpdateHandler;
		this.eventHandler = eventHandler;
		this.whitelistCache = whitelistCache;
	}

	public void start() {
		Thread thread = new Thread(this::connectLoop, "baseline-connection");
		thread.setDaemon(true);
		thread.start();
	}

	public SendResult sendChat(UUID playerUuid, String playerName, String text) {
		String originalUsername = NicknameRegistry.originalUsernameFor(playerUuid, playerName);
		String displayName = NicknameRegistry.displayNameFor(playerUuid, playerName);
		boolean global = text.startsWith("!");
		String message = normalizeMessage(text);
		if (message.isBlank()) {
			return SendResult.ACCEPTED;
		}

		String channel = global ? globalChannel()
				: channelForServer(config.serverId());
		BaselineUser user = minecraftUser(playerUuid, displayName);
		synchronized (connectionLock) {
			if (!connected) {
				chatHandler.accept(offlineChatMessage(config, playerUuid, originalUsername, text));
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
				config.serverId(), config.serverName(), channel, user, message, "Minecraft", originalUsername));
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

	public Optional<BaselineImageUpload> acceptImageUploadChunk(
			UUID playerUuid, String playerName, BaselineImageUploadChunk chunk) {
		return acceptImageUploadChunk(playerUuid, playerName, chunk, false);
	}

	public Optional<BaselineImageUpload> acceptImageUploadChunk(
			UUID playerUuid, String playerName, BaselineImageUploadChunk chunk, boolean globalChannel) {
		BaselineUser user = minecraftUser(playerUuid,
				NicknameRegistry.displayNameFor(playerUuid, playerName));
		String channel = globalChannel ? globalChannel() : channelForServer(config.serverId());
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
				config.serverId(), config.serverName(),
				channelForServer(config.serverId()),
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
				config.serverId(), config.serverName(), uptimeSeconds, maxPlayers, players);
		String frame = BaselineProtocol.encodeServerStatus(status);
		synchronized (connectionLock) {
			if (!connected) {
				return SendResult.NOT_CONNECTED;
			}
			return outbound.offer(frame) ? SendResult.ACCEPTED : SendResult.QUEUE_FULL;
		}
	}

	public void requestNickname(UUID playerUuid) {
		pendingNicknameLookups.add(playerUuid);
		synchronized (connectionLock) {
			enqueuePendingNicknameLookups();
		}
	}

	public String channelForServer(String serverId) {
		return BaselineProtocol.channelForServer(channelPrefix, serverId);
	}

	public String globalChannel() {
		return channelForServer(globalChannelName);
	}

	public String channelPrefix() {
		return channelPrefix;
	}

	public String globalChannelName() {
		return globalChannelName;
	}

	public static BaselineChatMessage offlineChatMessage(
			ClientConfig config, UUID playerUuid, String playerName, String text) {
		String originalUsername = NicknameRegistry.originalUsernameFor(playerUuid, playerName);
		String message = normalizeMessage(text);
		return new BaselineChatMessage(config.serverId(), config.serverName(),
				BaselineProtocol.offlineChannelForServer(config.serverId()),
				minecraftUser(playerUuid, NicknameRegistry.displayNameFor(playerUuid, playerName)), message,
				"Minecraft", originalUsername);
	}

	private static BaselineUser minecraftUser(UUID playerUuid, String nickname) {
		return new BaselineUser(playerUuid, nickname, Map.of("minecraft", playerUuid.toString()),
				NicknameRegistry.roleColorFor(playerUuid));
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
				logger.warn("Timed out while sending the final Baseline server event.");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			logger.warn("Interrupted while sending the final Baseline server event.");
		}
	}

	private void connectLoop() {
		boolean failureWarningLogged = false;
		while (running) {
			SocketListener listener = new SocketListener();
			try {
				WebSocket socket = HTTP_CLIENT.newWebSocketBuilder()
						.connectTimeout(Duration.ofSeconds(5))
						.buildAsync(config.endpoint(), listener)
						.get(10, TimeUnit.SECONDS);
				activeSocket = socket;
				listener.registration.get(10, TimeUnit.SECONDS);

				synchronized (connectionLock) {
					connected = true;
					enqueuePendingNicknameLookups();
				}
				failureWarningLogged = false;
				logger.info("Connected to Baseline at " + config.endpoint()
						+ " as " + config.serverId() + ".");
				Thread writerThread = startWriter(socket);
				try {
					listener.closed.get();
				} finally {
					synchronized (connectionLock) {
						connected = false;
						outbound.clear();
						outboundImages.clear();
					}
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
					logger.warn("Baseline connection failed: " + e.getMessage());
					failureWarningLogged = true;
				}
			} finally {
				activeSocket = null;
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
				long nextWhitelistRefresh = System.nanoTime() + Duration.ofSeconds(30).toNanos();
				while ((running || gracefulStop) && !socket.isOutputClosed()) {
					if (config.serverToken() != null && System.nanoTime() >= nextWhitelistRefresh) {
						socket.sendText(BaselineProtocol.frame("WHITELIST_REQUEST", Map.of()), true).join();
						nextWhitelistRefresh = System.nanoTime() + Duration.ofSeconds(30).toNanos();
					}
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
							enqueuePendingNicknameLookups();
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
					logger.warn("Failed to send queued message to Baseline: " + e.getMessage());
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

	private void handleServerFrame(Frame frame) {
		JsonObject data = frame.data();
		switch (frame.type()) {
			case "CHAT" -> {
				try {
					BaselineChatMessage received = BaselineProtocol.decodeChat(frame);
					BaselineUser user = received.user();
					UUID playerUuid = user.minecraftUuid();
					if (playerUuid != null) {
						String nickname = user.nickname() == null ? "" : user.nickname();
						boolean changed = NicknameRegistry.setNickname(playerUuid, nickname);
						if (user.roleColor() != null) {
							changed |= NicknameRegistry.setRoleColor(playerUuid, user.roleColor());
						}
						if (changed) {
							nicknameUpdateHandler.accept(playerUuid);
						}
						pendingNicknameLookups.remove(playerUuid);
					}
					if (config.serverId().equals(received.sourceServerId())) {
						return;
					}
					chatHandler.accept(new BaselineChatMessage(
							received.sourceServerId(), received.sourceServerName(), received.channel(),
							user, received.message(), received.sourcePlatform(), received.sourceUsername()));
				} catch (IllegalArgumentException e) {
					logger.warn("Ignoring malformed chat from Baseline.", e);
				}
			}
			case "EVENT" -> {
				try {
					BaselineEvent received = BaselineProtocol.decodeEvent(frame);
					if (!config.serverId().equals(received.sourceServerId())) {
						eventHandler.accept(received);
					}
				} catch (IllegalArgumentException e) {
					logger.warn("Ignoring malformed event from Baseline.", e);
				}
			}
			case "ERROR" -> logger.warn("Baseline: " + BaselineProtocol.requireString(data, "message"));
			case "WHITELIST_SYNC" -> handleWhitelistSnapshot(data);
			case "NICK" -> {
				try {
					UUID playerId = UUID.fromString(BaselineProtocol.requireString(data, "player_uuid"));
					String nickname = BaselineProtocol.requireString(data, "nickname");
					String roleColor = data.has("role_color") && !data.get("role_color").isJsonNull()
							? BaselineProtocol.requireString(data, "role_color") : "#FFFFFF";
					boolean changed = NicknameRegistry.setNickname(playerId, nickname);
					changed |= NicknameRegistry.setRoleColor(playerId, roleColor);
					if (changed) {
						nicknameUpdateHandler.accept(playerId);
					}
					pendingNicknameLookups.remove(playerId);
				} catch (IllegalArgumentException e) {
					logger.warn("Ignoring malformed nickname from Baseline.", e);
				}
			}
			default -> {
			}
		}
	}

	private void enqueuePendingNicknameLookups() {
		if (!connected) {
			return;
		}
		for (UUID playerId : pendingNicknameLookups) {
			String request = BaselineProtocol.frame("NICK_REQUEST", Map.of("player_uuid", playerId.toString()));
			if (!outbound.offer(request)) {
				return;
			}
			pendingNicknameLookups.remove(playerId);
		}
	}

	private void handleWhitelistSnapshot(JsonObject data) {
		if (whitelistCache == null) {
			return;
		}
		if (config.serverToken() == null
				|| !config.serverId().equals(BaselineProtocol.requireString(data, "server_id"))) {
			throw new IllegalArgumentException("Whitelist snapshot is not for this authenticated server");
		}
		String snapshotId = BaselineProtocol.requireString(data, "snapshot_id");
		try {
			UUID parsedSnapshotId = UUID.fromString(snapshotId);
			if (!parsedSnapshotId.toString().equalsIgnoreCase(snapshotId)) {
				throw new IllegalArgumentException("Whitelist snapshot ID must be canonical");
			}
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Whitelist snapshot ID must be a UUID", e);
		}
		int chunkIndex = requireInteger(data, "chunk_index");
		int chunkCount = requireInteger(data, "chunk_count");
		JsonElement playersElement = data.get("player_uuids");
		if (playersElement == null || !playersElement.isJsonArray()) {
			throw new IllegalArgumentException("Whitelist snapshot player_uuids must be an array");
		}
		List<UUID> playerIds = new ArrayList<>();
		for (JsonElement element : playersElement.getAsJsonArray()) {
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Whitelist snapshot UUIDs must be strings");
			}
			String value = element.getAsString();
			UUID playerId;
			try {
				playerId = UUID.fromString(value);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Whitelist snapshot contains an invalid player UUID", e);
			}
			if (!playerId.toString().equalsIgnoreCase(value)) {
				throw new IllegalArgumentException("Whitelist snapshot contains a non-canonical player UUID");
			}
			playerIds.add(playerId);
		}
		Set<UUID> completeSnapshot = whitelistSnapshotAssembler.accept(
				snapshotId, chunkIndex, chunkCount, playerIds);
		if (completeSnapshot != null) {
			try {
				whitelistCache.replaceAllowlist(completeSnapshot);
			} catch (IOException e) {
				logger.warn("Could not persist the latest Baseline whitelist snapshot: " + e.getMessage());
			}
		}
	}

	private static int requireInteger(JsonObject data, String key) {
		JsonElement value = data.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			throw new IllegalArgumentException("Whitelist snapshot field '" + key + "' must be an integer");
		}
		try {
			return value.getAsInt();
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException("Whitelist snapshot field '" + key + "' must be an integer", e);
		}
	}

	private final class SocketListener implements WebSocket.Listener {
		private final CompletableFuture<Void> registration = new CompletableFuture<>();
		private final CompletableFuture<Void> closed = new CompletableFuture<>();
		private final StringBuilder text = new StringBuilder();
		private volatile boolean welcomed;
		private volatile WebSocket socket;
		private volatile boolean cancelled;

		@Override
		public void onOpen(WebSocket webSocket) {
			socket = webSocket;
			activeSocket = webSocket;
			if (cancelled) {
				webSocket.abort();
				return;
			}
			JsonObject registration = new JsonObject();
			registration.addProperty("server_id", config.serverId());
			registration.addProperty("server_name", config.serverName());
			registration.addProperty("profile_picture_url", config.profilePictureUrl());
			registration.addProperty("server_token", config.serverToken());
			String hello = BaselineProtocol.frame("HELLO", registration);
			webSocket.sendText(hello, true).whenComplete((ignored, error) -> {
				if (error != null) {
					fail(new IOException("Could not send Baseline registration", error));
				}
			});
			webSocket.request(1);
		}

		@Override
		public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
			text.append(data);
			if (text.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
				fail(new IOException("Baseline frame is too long"));
				webSocket.abort();
				return CompletableFuture.completedFuture(null);
			}
			if (last) {
				String json = text.toString();
				text.setLength(0);
				try {
					Frame frame = BaselineProtocol.parseFrame(json);
					if (!welcomed) {
						if (frame.type().equals("WELCOME")) {
							channelPrefix = optionalChannelName(frame.data(), "channel_prefix", "baseline");
							globalChannelName = optionalChannelName(
									frame.data(), "global_channel_name", "global");
							welcomed = true;
						} else if (frame.type().equals("ERROR")) {
							throw new IOException(BaselineProtocol.requireString(frame.data(), "message"));
						} else {
							throw new IOException("Expected WELCOME from Baseline");
						}
					} else if (frame.type().equals("NICK_SYNC")) {
						handleNicknameSnapshot(frame.data());
						registration.complete(null);
					} else {
						handleServerFrame(frame);
					}
				} catch (IllegalArgumentException | IOException e) {
					fail(e instanceof IOException io ? io : new IOException("Malformed frame from Baseline", e));
					webSocket.abort();
				}
			}
			webSocket.request(1);
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
			fail(new IOException("Baseline closed the connection: " + reason));
			closed.complete(null);
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public void onError(WebSocket webSocket, Throwable error) {
			fail(new IOException("Baseline WebSocket error", error));
			closed.complete(null);
		}

		private void fail(IOException error) {
			registration.completeExceptionally(error);
			closed.complete(null);
			abort();
		}

		private void handleNicknameSnapshot(JsonObject data) {
			var value = data.get("nicknames");
			if (value == null || !value.isJsonObject()) {
				throw new IllegalArgumentException("Frame field 'nicknames' must be an object");
			}
			Set<UUID> previousRoleColorIds = NicknameRegistry.roleColorSnapshot().keySet();
			Set<UUID> changedPlayers = new java.util.HashSet<>(previousRoleColorIds);
			changedPlayers.addAll(NicknameRegistry.snapshot().keySet());
			NicknameRegistry.clear();
			for (var entry : value.getAsJsonObject().entrySet()) {
				UUID playerId;
				if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString()) {
					throw new IllegalArgumentException("Nickname snapshot values must be strings");
				}
				try {
					playerId = UUID.fromString(entry.getKey());
				} catch (IllegalArgumentException e) {
					throw new IllegalArgumentException("Nickname snapshot contains an invalid player UUID", e);
				}
				if (!playerId.toString().equalsIgnoreCase(entry.getKey())) {
					throw new IllegalArgumentException("Nickname snapshot contains a non-canonical player UUID");
				}
				String nickname = entry.getValue().getAsString();
				if (NicknameRegistry.setNickname(playerId, nickname)) {
					changedPlayers.add(playerId);
				}
			}
			var roleColors = data.get("role_colors");
			if (roleColors != null && !roleColors.isJsonObject()) {
				throw new IllegalArgumentException("Frame field 'role_colors' must be an object");
			}
			if (roleColors != null) {
				for (var entry : roleColors.getAsJsonObject().entrySet()) {
					UUID playerId;
					try {
						playerId = UUID.fromString(entry.getKey());
					} catch (IllegalArgumentException e) {
						throw new IllegalArgumentException("Role color snapshot contains an invalid player UUID", e);
					}
					if (!playerId.toString().equalsIgnoreCase(entry.getKey())
							|| !entry.getValue().isJsonPrimitive()
							|| !entry.getValue().getAsJsonPrimitive().isString()) {
						throw new IllegalArgumentException("Role color snapshot contains invalid data");
					}
					if (NicknameRegistry.setRoleColor(playerId, entry.getValue().getAsString())) {
						changedPlayers.add(playerId);
					}
				}
			}
			changedPlayers.forEach(nicknameUpdateHandler);
		}

		private String optionalChannelName(JsonObject data, String key, String fallback) {
			var value = data.get(key);
			if (value == null || value.isJsonNull()) {
				return fallback;
			}
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Frame field '" + key + "' must be a string");
			}
			String name = value.getAsString();
			if (name.length() > 128 || !CHANNEL_NAME_PATTERN.matcher(name).matches()) {
				throw new IllegalArgumentException(
						"Frame field '" + key + "' must be 1-128 characters of lowercase kebab case");
			}
			return name;
		}

		private void abort() {
			cancelled = true;
			WebSocket current = socket;
			if (current != null) {
				current.abort();
			}
		}
	}
}
