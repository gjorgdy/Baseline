package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import java.util.function.Predicate;

final class BaselineServer {
	private static final int MAX_RELAY_CONNECTIONS = 100;
	private static final Duration REGISTRATION_TIMEOUT = Duration.ofSeconds(10);
	private static final int CONNECTION_LIMIT_CLOSE_CODE = 1013;
	static final int REGISTRATION_TIMEOUT_CLOSE_CODE = 1008;

	private final String host;
	private final int port;
	private final int adminPort;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Configuration discordConfiguration;
	private final CentralConsole console;
	private final ThreadPoolExecutor imageUploadExecutor = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(2), runnable -> {
				Thread thread = new Thread(runnable, "baseline-image-upload");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	private RelaySocketServer relay;
	private volatile Integration discordModule;
	private AdminPanel adminPanel;

	BaselineServer(
			String host, int port, int adminPort, ChatScopeConfiguration chatScopes, AccountService accountService,
			Configuration discordConfiguration) {
		this.host = host;
		this.port = port;
		this.adminPort = adminPort;
		this.chatScopes = chatScopes;
		this.accountService = accountService;
		this.discordConfiguration = discordConfiguration;
		console = new CentralConsole(accountService, chatScopes, this::broadcastConsoleFrame,
				this::connectedServerNames, channel -> relay != null && relay.hasChatAudience(channel));
	}

	private void broadcastConsoleFrame(String frame) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		relay.broadcastFrame(frame);
	}

	static void validateChannelNames(String prefix, String generalName) {
		new ChatScopeConfiguration(prefix, generalName);
	}

	private String serverChannel(String serverId) {
		return chatScopes.serverChannel(serverId);
	}

	private String globalChannel() {
		return chatScopes.globalChannel();
	}

	String adminGlobalChannel() {
		return globalChannel();
	}

	static boolean isAllowedImageUploadChannel(
			String channel, ChatScopeConfiguration scopes, String serverId) {
		return scopes.canPublish(serverId, channel);
	}

	static BaselineChatMessage imageShareMessage(
			String sourceServerId, String sourceServerName, BaselineImageUploadMetadata metadata) {
		String imageLabel = "[Shared image: " + metadata.fileName() + "]";
		String caption = metadata.caption() == null || metadata.caption().isBlank()
				? null : BaselineProtocol.normalizeEscapedNewlines(metadata.caption());
		int captionLength = BaselineProtocol.MAX_MESSAGE_LENGTH - imageLabel.length() - 1;
		if (caption != null && caption.length() > captionLength) {
			caption = caption.substring(0, captionLength);
		}
		String message = caption == null
				? "Shared an image: " + metadata.fileName()
				: caption + " " + imageLabel;
		return new BaselineChatMessage(
				sourceServerId + "-image-share", sourceServerName, metadata.channel(), metadata.user(), message,
				"Minecraft", metadata.user().displayName());
	}

	void run() throws IOException, InterruptedException {
		relay = new RelaySocketServer(new InetSocketAddress(host, port));
		relay.start();
		if (!relay.awaitStarted()) {
			relay.stop(1000);
			throw new IOException("Timed out starting Baseline WebSocket server");
		}
		try {
			System.out.printf("Baseline WebSocket server listening on %s:%d%n", host, port);
			if (discordConfiguration.enabled()) {
				discordModule = new Integration(
						discordConfiguration, new AccountServiceDiscordAdapter(accountService),
						globalChannel(), relay::broadcastDiscordMessage);
				discordModule.start();
				relay.publishConnectedStatuses();
			} else {
				System.out.println("Discord integration is disabled (set DISCORD_ENABLED=true to enable).");
			}
			adminPanel = new AdminPanel(new InetSocketAddress("127.0.0.1", adminPort),
					new CentralAdminPanelService(accountService, this, () -> discordModule));
			adminPanel.start();
			System.out.printf("Baseline admin panel listening on http://127.0.0.1:%d%n", adminPanel.port());
			System.out.println("Type /help to see available console commands.");
			console.start();
			new CountDownLatch(1).await();
		} finally {
			if (adminPanel != null) {
				adminPanel.close();
			}
			imageUploadExecutor.shutdownNow();
			if (discordModule != null) {
				discordModule.close();
			}
			relay.stop(1000);
		}
	}

	static BaselineEvent consoleEvent(String type, String channel, String details) {
		return CentralConsole.consoleEvent(type, channel, details);
	}

	static String resolveAdminChannel(String channelOrServer, ChatScopeConfiguration chatScopes,
			Map<String, String> connectedServers, Predicate<String> hasChatAudience) {
		return CentralConsole.resolveAdminChannel(channelOrServer, chatScopes, connectedServers, hasChatAudience);
	}

	static String resolveConnectedServerId(String destination, Map<String, String> connectedServers) {
		return CentralConsole.resolveConnectedServerId(destination, connectedServers);
	}

	static String consoleText(String text) {
		return CentralConsole.consoleText(text);
	}

	String executeAdminSay(String channelName, String message) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		return console.executeAdminSay(channelName, message);
	}

	String executeAdminEvent(String type, String channelOrServer, String details) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		return console.executeAdminEvent(type, channelOrServer, details);
	}

	Map<String, String> connectedServerNames() {
		return relay == null ? Map.of() : relay.connectedServerNames();
	}

	final class RelaySocketServer extends WebSocketServer {
		final Map<String, RelayClientConnection> clients = new ConcurrentHashMap<>();
		final Map<WebSocket, RelayClientConnection> connections = new ConcurrentHashMap<>();
		private final CountDownLatch started = new CountDownLatch(1);
		private final Semaphore connectionPermits;
		private final ScheduledExecutorService registrationTimeoutExecutor;
		private final int maxConnections;
		private final Duration registrationTimeout;

		private Map<String, String> connectedServerNames() {
			Map<String, String> connected = new java.util.LinkedHashMap<>();
			clients.forEach((serverId, client) -> connected.put(serverId, client.name));
			return Map.copyOf(connected);
		}

		RelaySocketServer(InetSocketAddress address) {
			this(address, MAX_RELAY_CONNECTIONS, REGISTRATION_TIMEOUT);
		}

		RelaySocketServer(InetSocketAddress address, int maxConnections, Duration registrationTimeout) {
			super(address, List.of(new Draft_6455(List.of(), BaselineProtocol.MAX_IMAGE_UPLOAD_FRAME_BYTES)));
			if (maxConnections < 1) {
				throw new IllegalArgumentException("Maximum relay connections must be positive");
			}
			if (registrationTimeout == null || registrationTimeout.isZero() || registrationTimeout.isNegative()) {
				throw new IllegalArgumentException("Registration timeout must be positive");
			}
			this.maxConnections = maxConnections;
			this.registrationTimeout = registrationTimeout;
			connectionPermits = new Semaphore(maxConnections);
			registrationTimeoutExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
				Thread thread = new Thread(runnable, "baseline-registration-timeout");
				thread.setDaemon(true);
				return thread;
			});
			BaselineServer.this.relay = this;
		}

		@Override
		public void onOpen(WebSocket socket, ClientHandshake handshake) {
			if (!connectionPermits.tryAcquire()) {
				System.err.printf("Rejected WebSocket connection from %s: maximum of %d reached%n",
						socket.getRemoteSocketAddress(), maxConnections);
				socket.close(CONNECTION_LIMIT_CLOSE_CODE, "Relay connection limit reached");
				return;
			}

			RelayClientConnection client = new RelayClientConnection(
					socket, this, chatScopes, accountService, () -> discordModule);
			connections.put(socket, client);
			try {
				ScheduledFuture<?> deadline = registrationTimeoutExecutor.schedule(
						client::expireRegistration, registrationTimeout.toMillis(), TimeUnit.MILLISECONDS);
				client.setRegistrationDeadline(deadline);
			} catch (RejectedExecutionException e) {
				if (connections.remove(socket, client)) {
					connectionPermits.release();
				}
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
					if (clients.remove(client.id, client)) {
						Integration discord = discordModule;
						if (discord != null) {
							discord.markServerOffline(client.id, client.name);
						}
					}
					System.out.printf("Disconnected: %s (%s)%n", client.name, client.id);
				}
			}
		}

		@Override
		public void onMessage(WebSocket socket, String json) {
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
				if (client.id == null) {
					if (!frame.type().equals("HELLO")) {
						client.sendError("Expected HELLO before other frames");
						socket.close();
					} else if (client.beginRegistration()) {
						client.register(frame);
					}
				} else {
					client.handleFrame(frame);
				}
			} catch (IllegalArgumentException e) {
				client.sendError(e.getMessage());
				if (client.id == null) {
					socket.close();
				}
			} catch (IOException e) {
				System.err.println("Baseline request failed: " + e.getMessage());
				socket.close();
			}
		}

		@Override
		public void onMessage(WebSocket socket, ByteBuffer binaryMessage) {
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
			if (binaryMessage.remaining() > BaselineProtocol.MAX_IMAGE_UPLOAD_FRAME_BYTES) {
				client.sendError("Image upload frame is too large");
				return;
			}
			ByteBuffer uploadFrame = ByteBuffer.allocate(binaryMessage.remaining());
			uploadFrame.put(binaryMessage.slice()).flip();
			try {
				imageUploadExecutor.execute(() -> client.handleImageUpload(uploadFrame));
			} catch (RejectedExecutionException e) {
				client.sendError("Baseline image upload queue is full");
			}
		}

		@Override
		public void onError(WebSocket socket, Exception error) {
			System.err.println("Baseline WebSocket error: " + error.getMessage());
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
				registrationTimeoutExecutor.shutdownNow();
			}
		}

		boolean awaitStarted() throws InterruptedException {
			return started.await(10, TimeUnit.SECONDS);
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
			String json = BaselineProtocol.encodeChat(message);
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
					client.socket.close();
				}
			}
			Integration discord = discordModule;
			if (publishToDiscord && discord != null) {
				discord.publishChat(message);
			}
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
			Integration discord = discordModule;
			if (discord != null) {
				discord.publishEvent(event);
			}
		}

		private boolean hasChatAudience(String channel) {
			if (chatScopes.isNetworkChannel(channel)) {
				return true;
			}
			return clients.values().stream().anyMatch(client -> chatScopes.canReceive(client.id, channel));
		}

		private void broadcastDiscordMessage(String json) {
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
			int recipientCount = (int) clients.values().stream()
					.filter(client -> chatScopes.canReceive(client.id, message.channel())).count();
			System.out.printf("[%s] %s: %s (Discord; forwarded to %d connected client%s)%n",
					message.channel(), message.user().displayName(), consoleText(message.message()),
					recipientCount, recipientCount == 1 ? "" : "s");
			broadcastFrame(json);
		}

		private void publishConnectedStatuses() throws IOException {
			ArrayList<RelayClientConnection> connectedClients;
			synchronized (clients) {
				connectedClients = new ArrayList<>(clients.values());
			}
			for (RelayClientConnection client : connectedClients) {
				if (client.latestStatus == null) {
					Integration discord = discordModule;
					if (discord != null) {
						discord.markServerOnline(client.id, client.name);
					}
				} else {
					client.publishLastStatus();
				}
			}
		}
	}

}
