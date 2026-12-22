package eu.hexasis.baseline.central;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadValidator;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselineRole;
import eu.hexasis.baseline.protocol.BaselineSyncChunk;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageRequest;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.BaselineUserUpdate;
import eu.hexasis.baseline.protocol.BaselineUserSubscription;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class RelaySocketServer extends WebSocketServer {
	static final int REGISTRATION_TIMEOUT_CLOSE_CODE = 1008;
	private static final int MAX_RELAY_CONNECTIONS = 100;
	private static final Duration REGISTRATION_TIMEOUT = Duration.ofSeconds(10);
	private static final int CONNECTION_LIMIT_CLOSE_CODE = 1013;

	final Map<String, RelayClientConnection> clients = new ConcurrentHashMap<>();
	final Map<WebSocket, RelayClientConnection> connections = new ConcurrentHashMap<>();

	private final ServerHeartbeatMonitor serverHeartbeats = new ServerHeartbeatMonitor();
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Consumer<String> roleAssignmentChangeListener = this::refreshWhitelistsForRoleScope;
	private final Consumer<UUID> accountChangeListener = this::refreshSubscribedUsers;
	private final Supplier<Integration> discordModule;
	private final Consumer<List<String>> playerIpAddressListener;
	private final Consumer<String> logicMessageLogger;
	private final RelayPerformanceMetrics performanceMetrics = new RelayPerformanceMetrics();
	private final RelayTrafficMonitor trafficMonitor = new RelayTrafficMonitor();
	private final OverviewActivityTracker overviewActivity = new OverviewActivityTracker();
	private final CountDownLatch started = new CountDownLatch(1);
	private final Semaphore connectionPermits;
	private final ScheduledExecutorService registrationTimeoutExecutor;
	private final Object userSubscriptionLock = new Object();
	private final String websocketPath;
	private final String centralServerId;
	private final Map<BaselineUserSubscription, Set<RelayClientConnection>> userSubscribers = new HashMap<>();
	private final Map<BaselineUserSubscription, UUID> subscribedAccountIds = new HashMap<>();
	private final Map<BaselineUserSubscription, BaselineUserUpdate> lastUserUpdates = new HashMap<>();
	private final ThreadPoolExecutor imageUploadExecutor = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(2), runnable -> {
				Thread thread = new Thread(runnable, "baseline-image-upload");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	private final int maxConnections;
	private final Duration registrationTimeout;
	private volatile boolean shuttingDown;
	private long lastReportedMessageSamples;
	private long lastReportedRelaySamples;

	RelaySocketServer(InetSocketAddress address, ChatScopeConfiguration chatScopes,
			AccountService accountService, Supplier<Integration> discordModule) {
		this(address, MAX_RELAY_CONNECTIONS, REGISTRATION_TIMEOUT,
				chatScopes, accountService, discordModule, CentralConsole::printLogicMessage, ignored -> { });
	}

	RelaySocketServer(InetSocketAddress address, ChatScopeConfiguration chatScopes,
			AccountService accountService, Supplier<Integration> discordModule,
			Consumer<List<String>> playerIpAddressListener) {
		this(address, MAX_RELAY_CONNECTIONS, REGISTRATION_TIMEOUT,
				chatScopes, accountService, discordModule, CentralConsole::printLogicMessage, playerIpAddressListener);
	}

	RelaySocketServer(InetSocketAddress address, int maxConnections, Duration registrationTimeout,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule) {
		this(address, maxConnections, registrationTimeout, chatScopes, accountService,
				discordModule, CentralConsole::printLogicMessage, ignored -> { });
	}

	RelaySocketServer(InetSocketAddress address, int maxConnections, Duration registrationTimeout,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule, Consumer<String> logicMessageLogger) {
		this(address, maxConnections, registrationTimeout, chatScopes, accountService, discordModule,
				logicMessageLogger, ignored -> { });
	}

	RelaySocketServer(InetSocketAddress address, int maxConnections, Duration registrationTimeout,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule, Consumer<String> logicMessageLogger,
			Consumer<List<String>> playerIpAddressListener) {
		this(address, WebSocketPath.DEFAULT_PATH, CentralSettings.DEFAULT_SERVER_ID, maxConnections, registrationTimeout,
				chatScopes, accountService, discordModule, logicMessageLogger, playerIpAddressListener);
	}

	RelaySocketServer(InetSocketAddress address, String websocketPath,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule, Consumer<List<String>> playerIpAddressListener) {
		this(address, websocketPath, CentralSettings.DEFAULT_SERVER_ID, chatScopes, accountService,
				discordModule, playerIpAddressListener);
	}

	RelaySocketServer(InetSocketAddress address, String websocketPath, String centralServerId,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule, Consumer<List<String>> playerIpAddressListener) {
		this(address, websocketPath, centralServerId, MAX_RELAY_CONNECTIONS, REGISTRATION_TIMEOUT,
				chatScopes, accountService, discordModule, CentralConsole::printLogicMessage, playerIpAddressListener);
	}

	private RelaySocketServer(InetSocketAddress address, String websocketPath, String centralServerId,
			int maxConnections, Duration registrationTimeout,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule, Consumer<String> logicMessageLogger,
			Consumer<List<String>> playerIpAddressListener) {
		super(address, List.of(new Draft_6455(List.of(), BaselineImageUploadValidator.MAX_FRAME_BYTES)));
		this.websocketPath = WebSocketPath.normalize(websocketPath);
		this.centralServerId = java.util.Objects.requireNonNull(centralServerId);
		if (maxConnections < 1) {
			throw new IllegalArgumentException("Maximum relay connections must be positive");
		}
		if (registrationTimeout == null || registrationTimeout.isZero() || registrationTimeout.isNegative()) {
			throw new IllegalArgumentException("Registration timeout must be positive");
		}
		this.maxConnections = maxConnections;
		this.registrationTimeout = registrationTimeout;
		this.chatScopes = chatScopes;
		this.accountService = accountService;
		this.discordModule = discordModule;
		this.logicMessageLogger = java.util.Objects.requireNonNull(logicMessageLogger);
		this.playerIpAddressListener = java.util.Objects.requireNonNull(playerIpAddressListener);
		connectionPermits = new Semaphore(maxConnections);
		registrationTimeoutExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "baseline-registration-timeout");
			thread.setDaemon(true);
			return thread;
		});
		registrationTimeoutExecutor.scheduleAtFixedRate(this::reportRelayPerformance,
				1, 1, TimeUnit.MINUTES);
		registrationTimeoutExecutor.scheduleAtFixedRate(this::sampleOverviewActivity,
				1, 1, TimeUnit.MINUTES);
		registrationTimeoutExecutor.scheduleAtFixedRate(this::checkStaleServerHeartbeats,
				10, 10, TimeUnit.SECONDS);
		if (accountService != null) {
			accountService.addRoleAssignmentChangeListener(roleAssignmentChangeListener);
			accountService.addAccountChangeListener(accountChangeListener);
		}
	}

	Map<String, String> connectedServerNames() {
		Map<String, String> connected = new java.util.LinkedHashMap<>();
		clients.forEach((serverId, client) -> connected.put(serverId, client.name));
		return Map.copyOf(connected);
	}

	boolean isCentralServerId(String serverId) {
		return centralServerId.equals(serverId);
	}

	BaselineServerStatus connectedServerStatus(String serverId) {
		RelayClientConnection client = clients.get(serverId);
		return client == null ? null : client.latestStatus;
	}

	Long lastHeartbeatAtMillis(String serverId) {
		return serverHeartbeats.lastHeartbeatAtMillis(serverId);
	}

	void recordHeartbeat(String serverId, String serverName, long heartbeatAtMillis) {
		serverHeartbeats.recordHeartbeat(serverId, serverName, heartbeatAtMillis);
	}

	void recordServerRegistration(String serverId, String serverName, long registeredAtMillis) {
		serverHeartbeats.recordServerRegistration(serverId, serverName, registeredAtMillis);
	}

	private void checkStaleServerHeartbeats() {
		Integration discord = discordModule.get();
		if (discord == null || !discord.isConnected()) {
			return;
		}
		for (Map.Entry<String, String> server : serverHeartbeats.claimOfflineServers(System.currentTimeMillis())) {
			discord.markServerOffline(server.getKey(), server.getValue(),
					serverHeartbeats.lastHeartbeatAtMillis(server.getKey()));
			discord.notifyAdminsServerOffline(server.getKey(), server.getValue());
			logLogicMessage("Server stopped sending status packets for one minute: "
					+ server.getValue() + " (" + server.getKey() + ")");
		}
	}

	void refreshWhitelists() throws IOException {
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			client.refreshWhitelistSnapshot();
		}
	}

	void refreshDiscordEmojiSnapshots(List<BaselineDiscordEmoji> emojis) {
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			client.sendDiscordEmojiSnapshot(emojis);
		}
	}

	void sendDiscordEmojiSnapshot(RelayClientConnection client) {
		Integration discord = discordModule.get();
		if (discord != null) {
			client.sendDiscordEmojiSnapshot(discord.discordEmojis());
		}
	}

	void logLogicMessage(String message) {
		logicMessageLogger.accept(message);
	}

	void addTrafficListener(Consumer<JsonObject> listener) {
		trafficMonitor.addListener(listener);
	}

	void removeTrafficListener(Consumer<JsonObject> listener) {
		trafficMonitor.removeListener(listener);
	}

	JsonObject trafficStatistics() {
		return trafficMonitor.statistics();
	}

	JsonObject overviewActivity() {
		return overviewActivity.snapshot();
	}

	void recordTraffic(RelayClientConnection client, String direction, String frameJson) {
		trafficMonitor.record(direction, trafficSource(client), frameJson);
	}

	void recordTraffic(RelayClientConnection client, String direction, String type, JsonElement data) {
		trafficMonitor.record(direction, trafficSource(client), type, data);
	}

	private static String trafficSource(RelayClientConnection client) {
		if (client.name == null) {
			return String.valueOf(client.socket.getRemoteSocketAddress());
		}
		return client.name + (client.id == null ? " (unregistered)" : " (" + client.id + ")");
	}

	private void refreshWhitelistsForRoleScope(String serverId) {
		List<RelayClientConnection> affectedClients;
		if (serverId == null) {
			affectedClients = List.copyOf(clients.values());
		} else {
			affectedClients = clients.values().stream()
					.filter(client -> client.usesWhitelistRoleInScope(serverId))
					.toList();
		}
		for (RelayClientConnection client : affectedClients) {
			try {
				client.refreshWhitelistSnapshot();
			} catch (IOException e) {
				logLogicMessage("Could not refresh whitelist for " + client.id + ": " + e.getMessage());
				client.socket.close();
			}
		}
	}

	boolean awaitStarted() throws InterruptedException {
		return started.await(10, TimeUnit.SECONDS);
	}

	@Override
	public void onOpen(WebSocket socket, ClientHandshake handshake) {
		if (shuttingDown) {
			socket.close(1001, "Central server is shutting down");
			return;
		}
		if (!WebSocketPath.matches(websocketPath, handshake.getResourceDescriptor())) {
			logLogicMessage("Rejected WebSocket connection with an unexpected resource path");
			socket.close(REGISTRATION_TIMEOUT_CLOSE_CODE, "Unexpected WebSocket path");
			return;
		}
		if (!connectionPermits.tryAcquire()) {
			logLogicMessage(String.format("Rejected WebSocket connection from %s: maximum of %d reached",
					socket.getRemoteSocketAddress(), maxConnections));
			socket.close(CONNECTION_LIMIT_CLOSE_CODE, "Relay connection limit reached");
			return;
		}

		RelayClientConnection client = new RelayClientConnection(
				socket, this, chatScopes, accountService, discordModule);
		connections.put(socket, client);
		try {
			ScheduledFuture<?> deadline = registrationTimeoutExecutor.schedule(
					client::expireRegistration, registrationTimeout.toMillis(), TimeUnit.MILLISECONDS);
			client.setRegistrationDeadline(deadline);
		} catch (RejectedExecutionException e) {
			if (connections.remove(socket, client)) {
				connectionPermits.release();
			}
			logLogicMessage("Could not schedule relay registration timeout: " + e.getMessage());
			socket.close();
		}
	}

	@Override
	public void onClose(WebSocket socket, int code, String reason, boolean remote) {
		RelayClientConnection client = connections.remove(socket);
		if (client != null) {
			client.cancelRegistrationDeadline();
			connectionPermits.release();
			if (client.id != null) {
				removeUserSubscriptions(client);
				if (clients.remove(client.id, client)) {
					closePlayerSessions(client.id, System.currentTimeMillis());
					publishOfflinePlayers(client);
					sampleOverviewActivity();
					Integration discord = discordModule.get();
					if (discord != null) {
						discord.markServerOffline(client.id, client.name,
								serverHeartbeats.lastHeartbeatAtMillis(client.id));
					}
				}
				logLogicMessage("Server disconnected: " + client.name + " (" + client.id + ")");
			}
		}
	}

	@Override
	public void onMessage(WebSocket socket, String json) {
		long receivedAtNanos = System.nanoTime();
		if (shuttingDown) {
			socket.close(1001, "Central server is shutting down");
			return;
		}
		RelayClientConnection client = connections.get(socket);
		if (client == null) {
			socket.close();
			return;
		}
		if (json.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
			client.sendError("Protocol frame is too long");
			socket.close();
			return;
		}
		try {
			Frame frame = BaselineProtocol.parseFrame(json);
			recordTraffic(client, "inbound", frame.type(), frame.data());
			if (client.id == null) {
				if (!frame.type().equals("HELLO")) {
					client.sendError("Expected HELLO before other frames");
					socket.close();
				} else if (client.beginRegistration()) {
					client.register(frame);
				}
			} else {
				if (frame.type().equals("MESSAGE")) {
					performanceMetrics.beginMessageProcessing(receivedAtNanos);
					try {
						client.handleFrame(frame);
					} finally {
						performanceMetrics.finishMessageProcessing();
					}
				} else {
					client.handleFrame(frame);
				}
			}
		} catch (IllegalArgumentException e) {
			client.sendError(e.getMessage());
			if (client.id == null) {
				socket.close();
			}
		} catch (IOException e) {
			logLogicMessage("Relay request failed: " + e.getMessage());
			socket.close();
		}
	}

	@Override
	public void onMessage(WebSocket socket, ByteBuffer binaryMessage) {
		if (shuttingDown) {
			socket.close(1001, "Central server is shutting down");
			return;
		}
		RelayClientConnection client = connections.get(socket);
		if (client == null) {
			socket.close();
			return;
		}
		if (client.id == null) {
			client.sendError("Expected HELLO before image uploads");
			socket.close();
			return;
		}
		if (!BaselineImageUploadValidator.isWithinMaximumFrameSize(binaryMessage.remaining())) {
			client.sendError("Image upload frame is too large");
			return;
		}
		ByteBuffer uploadFrame = ByteBuffer.allocate(binaryMessage.remaining());
		uploadFrame.put(binaryMessage.slice()).flip();
		try {
			imageUploadExecutor.execute(() -> client.handleImageUpload(uploadFrame));
		} catch (RejectedExecutionException e) {
			client.sendError("Image upload queue is full");
		}
	}

	@Override
	public void onError(WebSocket socket, Exception error) {
		if (error == null) {
			logLogicMessage("WebSocket error: no exception details provided");
			return;
		}
		StringWriter details = new StringWriter();
		try (PrintWriter writer = new PrintWriter(details)) {
			error.printStackTrace(writer);
		}
		logLogicMessage("WebSocket error: " + details);
	}

	@Override
	public void onStart() {
		started.countDown();
	}

	@Override
	public void stop(int timeout) throws InterruptedException {
		try {
			super.stop(timeout);
		} finally {
			removeAccountListeners();
			registrationTimeoutExecutor.shutdownNow();
			shutdownImageUploads();
		}
	}

	void shutdownGracefully(Duration timeout) throws InterruptedException {
		if (timeout == null || timeout.isNegative() || timeout.isZero()) {
			throw new IllegalArgumentException("Shutdown timeout must be positive");
		}
		shuttingDown = true;
		registrationTimeoutExecutor.shutdownNow();
		InterruptedException shutdownInterruption = null;
		try {
			imageUploadExecutor.shutdown();
			try {
				if (!imageUploadExecutor.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
					int abandonedUploads = imageUploadExecutor.shutdownNow().size();
					logLogicMessage("Shutdown timed out while draining image uploads; cancelled "
							+ abandonedUploads + " pending uploads");
				}
			} catch (InterruptedException exception) {
				shutdownInterruption = exception;
				int abandonedUploads = imageUploadExecutor.shutdownNow().size();
				logLogicMessage("Shutdown was interrupted while draining image uploads; cancelled "
						+ abandonedUploads + " pending uploads");
			}
			connections.keySet().forEach(socket -> socket.close(1001, "Central server is shutting down"));
			long deadline = System.nanoTime() + timeout.toNanos();
			try {
				while (!connections.isEmpty() && System.nanoTime() < deadline) {
					TimeUnit.MILLISECONDS.sleep(10);
				}
			} catch (InterruptedException exception) {
				if (shutdownInterruption == null) shutdownInterruption = exception;
			}
			if (!connections.isEmpty()) {
				logLogicMessage("Shutdown timed out while waiting for " + connections.size()
						+ " relay connections to close");
			}
		} finally {
			try {
				super.stop(Math.toIntExact(Math.min(timeout.toMillis(), Integer.MAX_VALUE)));
			} catch (InterruptedException exception) {
				if (shutdownInterruption == null) shutdownInterruption = exception;
			} finally {
				removeAccountListeners();
				registrationTimeoutExecutor.shutdownNow();
				imageUploadExecutor.shutdownNow();
			}
		}
		if (shutdownInterruption != null) {
			throw shutdownInterruption;
		}
	}

	private void removeAccountListeners() {
		if (accountService != null) {
			accountService.removeRoleAssignmentChangeListener(roleAssignmentChangeListener);
			accountService.removeAccountChangeListener(accountChangeListener);
		}
	}

	void shutdownImageUploads() {
		imageUploadExecutor.shutdown();
		try {
			if (!imageUploadExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
				imageUploadExecutor.shutdownNow();
			}
		} catch (InterruptedException exception) {
			imageUploadExecutor.shutdownNow();
			Thread.currentThread().interrupt();
		}
	}

	void broadcastFrame(String json) {
		Frame frame = BaselineProtocol.parseFrame(json);
		if (frame.type().equals("CHAT")) {
			broadcastChat(BaselineProtocol.decodeChat(frame), true);
			return;
		}
		if (frame.type().equals("EVENT")) {
			broadcastEvent(BaselineProtocol.decodeEvent(frame));
			return;
		}
		ArrayList<RelayClientConnection> recipients;
		synchronized (clients) {
			recipients = new ArrayList<>(clients.values());
		}
		for (RelayClientConnection client : recipients) {
			try {
				client.send(json);
			} catch (RuntimeException e) {
				client.socket.close();
			}
		}
	}

	void broadcastChat(BaselineChatMessage message, boolean publishToDiscord) {
		long fanoutStartedAt = System.nanoTime();
		try {
			BaselineChatMessage relayedMessage;
			try {
				relayedMessage = message.withMentionColors(accountService.mentionColors(message.message()));
			} catch (SQLException e) {
				logLogicMessage("Could not resolve chat mention colors: " + e.getMessage());
				relayedMessage = message.withMentionColors(Map.of());
			}
			String json = BaselineProtocol.encodeChat(relayedMessage);
			int fanoutFailures = 0;
			ArrayList<RelayClientConnection> recipients;
			synchronized (clients) {
				recipients = new ArrayList<>(clients.values());
			}
			for (RelayClientConnection client : recipients) {
				if (!chatScopes.canReceive(client.id, message.channel())) {
					continue;
				}
				try {
					client.send(json);
				} catch (RuntimeException e) {
					fanoutFailures++;
					client.socket.close();
				}
			}
			recordChatRelayVolume(message, fanoutFailures);
		} finally {
			performanceMetrics.recordRelayFanout(System.nanoTime() - fanoutStartedAt);
		}
		Integration discord = discordModule.get();
		if (publishToDiscord && discord != null) {
			discord.publishChat(message);
		}
	}

	RelayPerformanceMetrics.Snapshot performanceSnapshot() {
		return performanceMetrics.snapshot();
	}

	private synchronized void reportRelayPerformance() {
		RelayPerformanceMetrics.Snapshot snapshot = performanceMetrics.snapshot();
		long messageSamples = snapshot.messageProcessing().totalSamples();
		long relaySamples = snapshot.relayFanout().totalSamples();
		if (messageSamples == lastReportedMessageSamples && relaySamples == lastReportedRelaySamples) {
			return;
		}
		lastReportedMessageSamples = messageSamples;
		lastReportedRelaySamples = relaySamples;
		logLogicMessage("Relay performance over the latest sample window: " + snapshot.summary());
	}

	private void broadcastEvent(BaselineEvent event) {
		String json = BaselineProtocol.encodeEvent(event);
		ArrayList<RelayClientConnection> recipients;
		synchronized (clients) {
			recipients = new ArrayList<>(clients.values());
		}
		for (RelayClientConnection client : recipients) {
			if (!chatScopes.canReceive(client.id, event.channel())) {
				continue;
			}
			try {
				client.send(json);
			} catch (RuntimeException e) {
				client.socket.close();
			}
		}
		Integration discord = discordModule.get();
		if (discord != null) {
			discord.publishEvent(event);
		}
	}

	boolean hasChatAudience(String channel) {
		if (chatScopes.isNetworkChannel(channel)) {
			return true;
		}
		return clients.values().stream().anyMatch(client -> chatScopes.canReceive(client.id, channel));
	}

	void broadcastDiscordMessage(String json) {
		Frame frame = BaselineProtocol.parseFrame(json);
		if (!frame.type().equals("CHAT")) {
			throw new IllegalArgumentException("Discord can only publish chat frames");
		}
		BaselineChatMessage message = BaselineProtocol.decodeChat(frame);
		if (!message.sourceServerId().equals("discord")) {
			throw new IllegalArgumentException("Discord chat must use the discord source ID");
		}
		if (!hasChatAudience(message.channel())) {
			throw new IllegalArgumentException("Discord chat channel has no network or connected server audience");
		}
		broadcastFrame(json);
	}

	void syncInitialState(RelayClientConnection destination) throws IOException {
		List<BaselineOnlinePlayer> onlinePlayers = onlinePlayers();
		int chunkSize = BaselineProtocol.SYNC_CHUNK_SIZE;
		int chunkCount = Math.max(1, (onlinePlayers.size() + chunkSize - 1) / chunkSize);
		if (chunkCount > BaselineProtocol.MAX_SYNC_CHUNKS) {
			throw new IOException("Initial state exceeds the supported snapshot size");
		}
		String snapshotId = UUID.randomUUID().toString();
		for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
			int fromIndex = chunkIndex * chunkSize;
			BaselineSyncChunk chunk = new BaselineSyncChunk(
					snapshotId,
					chunkIndex,
					chunkCount,
					slice(onlinePlayers, fromIndex, chunkSize));
			String frame = BaselineProtocol.encodeSyncChunk(chunk);
			if (frame.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
				throw new IOException("Initial state chunk exceeds the maximum frame length");
			}
			destination.send(frame);
		}
		logLogicMessage("Initial sync sent to " + destination.name + " (" + onlinePlayers.size()
				+ " online players, " + chunkCount + " chunks)");
	}

	private static <T> List<T> slice(List<T> values, int start, int size) {
		return start >= values.size() ? List.of() : values.subList(start, Math.min(start + size, values.size()));
	}

	void subscribeUser(RelayClientConnection subscriber, BaselineUserSubscription subscription) throws IOException {
		BaselineOnlinePlayer onlinePlayer = onlinePlayer(subscription.platform(), subscription.playerId());
		if (onlinePlayer == null || !subscriber.platform().equals(subscription.platform())
				|| clients.get(subscriber.id) != subscriber) {
			return;
		}
		boolean added;
		synchronized (userSubscriptionLock) {
			added = userSubscribers.computeIfAbsent(subscription, ignored -> new HashSet<>()).add(subscriber);
		}
		if (added) {
			logLogicMessage("Server " + subscriber.name + " subscribed to online user " + subscription.playerId());
			sendUserUpdate(onlinePlayer, subscriber);
		}
	}

	void unsubscribeUser(RelayClientConnection subscriber, BaselineUserSubscription subscription) {
		synchronized (userSubscriptionLock) {
			Set<RelayClientConnection> subscribers = userSubscribers.get(subscription);
			if (subscribers == null || !subscribers.remove(subscriber)) {
				return;
			}
			logLogicMessage("Server " + subscriber.name + " unsubscribed from online user " + subscription.playerId());
			if (subscribers.isEmpty()) {
				userSubscribers.remove(subscription);
				subscribedAccountIds.remove(subscription);
				lastUserUpdates.remove(subscription);
			}
		}
	}

	private void removeUserSubscriptions(RelayClientConnection subscriber) {
		synchronized (userSubscriptionLock) {
			for (BaselineUserSubscription subscription : List.copyOf(userSubscribers.keySet())) {
				Set<RelayClientConnection> subscribers = userSubscribers.get(subscription);
				subscribers.remove(subscriber);
				if (subscribers.isEmpty()) {
					userSubscribers.remove(subscription);
					subscribedAccountIds.remove(subscription);
					lastUserUpdates.remove(subscription);
				}
			}
		}
	}

	private void refreshSubscribedUsers(UUID accountId) {
		Set<BaselineUserSubscription> affectedPlayers = new HashSet<>();
		synchronized (userSubscriptionLock) {
			subscribedAccountIds.forEach((subscription, subscribedAccountId) -> {
				if (subscribedAccountId.equals(accountId)) {
					affectedPlayers.add(subscription);
				}
			});
		}
		try {
			Account account = accountService.find(accountId);
			if (account != null) {
				account.links().stream()
						.filter(link -> link.platform().equals("minecraft") || link.platform().equals("hytale"))
						.map(link -> new BaselineUserSubscription(
								link.platform(), UUID.fromString(link.externalId())))
						.filter(this::hasSubscribers)
						.forEach(affectedPlayers::add);
			}
		} catch (SQLException | IllegalArgumentException e) {
			logLogicMessage("Could not find subscribed game identities for account " + accountId + ": "
					+ e.getMessage());
			return;
		}
		for (BaselineUserSubscription subscription : affectedPlayers) {
			BaselineOnlinePlayer player = onlinePlayer(subscription.platform(), subscription.playerId());
			if (player != null) {
				sendUserUpdate(player, null);
			}
		}
	}

	private boolean hasSubscribers(BaselineUserSubscription subscription) {
		synchronized (userSubscriptionLock) {
			return userSubscribers.containsKey(subscription);
		}
	}

	private void sendUserUpdate(BaselineOnlinePlayer player, RelayClientConnection newlySubscribed) {
		BaselineUserSubscription subscription = new BaselineUserSubscription(player.platform(), player.playerId());
		BaselineUserUpdate update;
		List<RelayClientConnection> recipients = List.of();
		boolean profileChanged = false;
		int notifiedSubscribers = 0;
		synchronized (accountService) {
			UUID accountId;
			try {
				String nickname = accountService.nicknameForPlatform(player.platform(), player.playerId(), "");
				String roleColor = accountService.roleColorForPlatform(player.platform(), player.playerId());
				Account account = accountService.find(player.platform(), player.playerId().toString());
				accountId = account == null ? null : account.id();
				List<BaselineRole> roles = account == null ? List.of() : account.roles().stream()
						.map(role -> new BaselineRole(role.serverId(), role.roleId()))
						.toList();
				update = new BaselineUserUpdate(player.playerId(), player.username(), nickname,
						roleColor == null ? "#FFFFFF" : roleColor, roles, player.platform());
			} catch (SQLException e) {
				logLogicMessage("Could not resolve subscribed user " + player.playerId() + ": " + e.getMessage());
				return;
			}
			synchronized (userSubscriptionLock) {
				Set<RelayClientConnection> subscribers = userSubscribers.get(subscription);
				if (subscribers == null || subscribers.isEmpty()) {
					return;
				}
				BaselineUserUpdate previous = lastUserUpdates.put(subscription, update);
				profileChanged = !update.equals(previous);
				if (accountId == null) {
					subscribedAccountIds.remove(subscription);
				} else {
					subscribedAccountIds.put(subscription, accountId);
				}
				if (update.equals(previous)) {
					recipients = newlySubscribed == null ? List.of() : List.of(newlySubscribed);
				} else {
					recipients = List.copyOf(subscribers);
				}
			}
			String frame = BaselineProtocol.encodeUserUpdate(update);
			for (RelayClientConnection recipient : recipients) {
				if (clients.get(recipient.id) == recipient && hasSubscriber(subscription, recipient)) {
					recipient.send(frame);
					notifiedSubscribers++;
				}
			}
		}
		if (profileChanged && notifiedSubscribers > 0) {
			logLogicMessage("Online profile updated for " + player.playerId() + " (notified "
					+ notifiedSubscribers + " server" + (notifiedSubscribers == 1 ? "" : "s") + ")");
		}
	}

	private boolean hasSubscriber(BaselineUserSubscription subscription, RelayClientConnection subscriber) {
		synchronized (userSubscriptionLock) {
			Set<RelayClientConnection> subscribers = userSubscribers.get(subscription);
			return subscribers != null && subscribers.contains(subscriber);
		}
	}

	private BaselineOnlinePlayer onlinePlayer(String platform, UUID playerId) {
		return onlinePlayers().stream()
				.filter(player -> player.platform().equals(platform) && player.playerId().equals(playerId))
				.findFirst().orElse(null);
	}

	void updateOnlinePlayers(
			RelayClientConnection source,
			BaselineServerStatus previousStatus,
			BaselineServerStatus currentStatus) {
		if (accountService != null) {
			try {
				Map<UUID, String> playerIpAddresses = new HashMap<>();
				currentStatus.players().forEach(player -> playerIpAddresses.put(player.id(), player.ipAddress()));
				List<String> linkedPlayerIpAddresses = accountService.updatePlayerSessions(
						currentStatus.platform(), currentStatus.serverId(), playerIpAddresses, System.currentTimeMillis());
				playerIpAddressListener.accept(linkedPlayerIpAddresses);
			} catch (SQLException exception) {
				logLogicMessage("Could not record player sessions for " + currentStatus.serverId()
						+ ": " + exception.getMessage());
			}
		}
		Map<UUID, BaselineServerStatus.Player> previousPlayers = playersById(previousStatus);
		Map<UUID, BaselineServerStatus.Player> currentPlayers = playersById(currentStatus);
		for (BaselineServerStatus.Player previousPlayer : previousPlayers.values()) {
			BaselineServerStatus.Player currentPlayer = currentPlayers.get(previousPlayer.id());
			if (currentPlayer == null || !currentPlayer.username().equals(previousPlayer.username())) {
				BaselineOnlinePlayer player = new BaselineOnlinePlayer(
						source.id, previousPlayer.id(), previousPlayer.username(), previousStatus.platform());
				publishPlayerPresence(player, false);
				if (currentPlayer == null) {
					overviewActivity.recordPlayerPresence(player, previousStatus.serverName(), false);
				}
			}
		}
		for (BaselineServerStatus.Player currentPlayer : currentPlayers.values()) {
			BaselineServerStatus.Player previousPlayer = previousPlayers.get(currentPlayer.id());
			if (previousPlayer == null || !previousPlayer.username().equals(currentPlayer.username())) {
				BaselineOnlinePlayer player = new BaselineOnlinePlayer(
						currentStatus.serverId(), currentPlayer.id(), currentPlayer.username(), currentStatus.platform());
				publishPlayerPresence(player, true);
				if (previousPlayer == null) {
					overviewActivity.recordPlayerPresence(player, currentStatus.serverName(), true);
				}
			}
		}
		sampleOverviewActivity();
	}

	void routePrivateMessage(RelayClientConnection source, BaselinePrivateMessageRequest request) {
		if (source.id == null || clients.get(source.id) != source) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "invalid_sender",
					"The sending server is no longer connected.");
			return;
		}
		BaselineServerStatus sourceStatus = source.latestStatus;
		BaselineServerStatus.Player sender = sourceStatus == null ? null : sourceStatus.players().stream()
				.filter(player -> player.id().equals(request.senderId()))
				.findFirst().orElse(null);
		if (sender == null) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "invalid_sender",
					"Your player identity is not currently online on this server.");
			return;
		}
		if (!BaselineProtocol.isValidPrivateMessageTarget(request.recipientName())) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "invalid_target",
					"Enter one valid player name, optionally followed by @server.");
			return;
		}

		List<BaselineOnlinePlayer> recipients = onlinePlayers().stream()
				.filter(player -> player.platform().equals("minecraft"))
				.filter(player -> matchesRecipient(request.recipientName(), player))
				.toList();
		if (recipients.isEmpty()) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "unavailable",
					"That player is not online on a connected server.");
			return;
		}
		if (recipients.size() > 1) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "ambiguous",
					"That name matches multiple online players; use player@server.");
			return;
		}

		BaselineOnlinePlayer recipient = recipients.getFirst();
		RelayClientConnection recipientServer = clients.get(recipient.serverId());
		if (recipientServer == null || !isPlayerOnline(recipientServer, recipient)) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "unavailable",
					"That player is no longer online.");
			return;
		}
		try {
			recipientServer.send(BaselineProtocol.encodePrivateMessage(new BaselinePrivateMessage(
					request.senderId(), sender.username(), recipient.playerId(), recipient.username(),
					request.message(), sourceStatus.serverName())));
		} catch (RuntimeException e) {
			sendPrivateMessageResult(source, request.senderId(), request.recipientName(), "unavailable",
					"That player is no longer online.");
			return;
		}
		sendPrivateMessageResult(source, request.senderId(), recipient.username(), "sent",
				"Message sent.", recipient.playerId(), request.message());
	}

	List<BaselineOnlinePlayer> onlinePlayers() {
		ArrayList<BaselineOnlinePlayer> onlinePlayers = new ArrayList<>();
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			BaselineServerStatus status = client.latestStatus;
			if (status == null || clients.get(client.id) != client) {
				continue;
			}
			for (BaselineServerStatus.Player player : status.players()) {
				onlinePlayers.add(new BaselineOnlinePlayer(
						status.serverId(), player.id(), player.username(), status.platform()));
			}
		}
		return List.copyOf(onlinePlayers);
	}

	private void publishOfflinePlayers(RelayClientConnection client) {
		BaselineServerStatus status = client.latestStatus;
		if (status == null) {
			return;
		}
		for (BaselineServerStatus.Player player : status.players()) {
			BaselineOnlinePlayer onlinePlayer = new BaselineOnlinePlayer(
					status.serverId(), player.id(), player.username(), status.platform());
			publishPlayerPresence(onlinePlayer, false);
			overviewActivity.recordPlayerPresence(onlinePlayer, status.serverName(), false);
		}
	}

	private void sampleOverviewActivity() {
		long uniqueOnlinePlayers = onlinePlayers().stream()
				.map(player -> player.platform() + ":" + player.playerId())
				.distinct()
				.count();
		overviewActivity.sampleOnlinePlayerCount(Math.toIntExact(uniqueOnlinePlayers));
	}

	private void closePlayerSessions(String serverId, long endedAtMillis) {
		if (accountService == null) {
			return;
		}
		try {
			accountService.closePlayerSessions(serverId, endedAtMillis);
		} catch (SQLException exception) {
			logLogicMessage("Could not close player sessions for " + serverId + ": " + exception.getMessage());
		}
	}

	private void recordChatRelayVolume(BaselineChatMessage message, int fanoutFailures) {
		if (accountService == null) {
			return;
		}
		try {
			accountService.recordChatRelayVolume(
					message.sourceServerId(), message.sourcePlatform(), System.currentTimeMillis(), 1, fanoutFailures);
		} catch (IllegalArgumentException | SQLException exception) {
			logLogicMessage("Could not record relay chat volume: " + exception.getMessage());
		}
	}

	private void publishPlayerPresence(BaselineOnlinePlayer player, boolean online) {
		String frame = BaselineProtocol.encodePlayerPresence(player, online);
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			sendPlayerPresence(client, frame);
		}
		BaselineUserSubscription subscription = new BaselineUserSubscription(player.platform(), player.playerId());
		if (!online && onlinePlayer(player.platform(), player.playerId()) == null) {
			synchronized (userSubscriptionLock) {
				userSubscribers.remove(subscription);
				subscribedAccountIds.remove(subscription);
				lastUserUpdates.remove(subscription);
			}
		}
	}

	private void sendPlayerPresence(RelayClientConnection client, BaselineOnlinePlayer player, boolean online) {
		sendPlayerPresence(client, BaselineProtocol.encodePlayerPresence(player, online));
	}

	private void sendPlayerPresence(RelayClientConnection client, String frame) {
		try {
			client.send(frame);
		} catch (RuntimeException e) {
			client.socket.close();
		}
	}

	private void sendPrivateMessageResult(
			RelayClientConnection source,
			UUID senderId,
			String recipientName,
			String status,
			String message) {
		sendPrivateMessageResult(source, senderId, recipientName, status, message, null, null);
	}

	private void sendPrivateMessageResult(
			RelayClientConnection source,
			UUID senderId,
			String recipientName,
			String status,
			String message,
			UUID recipientId,
			String privateMessage) {
		String safeRecipientName = recipientName != null && recipientName.length() <= 128
				&& recipientName.chars().noneMatch(Character::isISOControl) ? recipientName : null;
		source.send(BaselineProtocol.encodePrivateMessageResult(new BaselinePrivateMessageResult(
				senderId, recipientId, safeRecipientName, privateMessage,
				source.latestStatus == null ? null : source.latestStatus.serverName(), status, message)));
	}

	private static Map<UUID, BaselineServerStatus.Player> playersById(BaselineServerStatus status) {
		Map<UUID, BaselineServerStatus.Player> players = new HashMap<>();
		if (status != null) {
			for (BaselineServerStatus.Player player : status.players()) {
				players.put(player.id(), player);
			}
		}
		return players;
	}

	private static boolean matchesRecipient(String target, BaselineOnlinePlayer player) {
		return target.equalsIgnoreCase(player.username())
				|| target.equalsIgnoreCase(player.username() + "@" + player.serverId());
	}

	private static boolean isPlayerOnline(RelayClientConnection server, BaselineOnlinePlayer player) {
		BaselineServerStatus status = server.latestStatus;
		return status != null && status.serverId().equals(player.serverId())
				&& status.players().stream().anyMatch(currentPlayer -> currentPlayer.id().equals(player.playerId())
						&& currentPlayer.username().equals(player.username()));
	}

	void publishConnectedStatuses() throws IOException {
		ArrayList<RelayClientConnection> connectedClients;
		synchronized (clients) {
			connectedClients = new ArrayList<>(clients.values());
		}
		for (RelayClientConnection client : connectedClients) {
			if (client.latestStatus == null) {
				Integration discord = discordModule.get();
				if (discord != null) {
					discord.markServerOnline(client.id, client.name);
				}
			} else {
				client.publishLastStatus();
			}
		}
	}
}