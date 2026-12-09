package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineImageUploadCodec;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import eu.hexasis.baseline.protocol.BaselineUser;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import java.util.function.Predicate;

final class BaselineServer {
	private static final int MAX_RELAY_CONNECTIONS = 100;
	private static final Duration REGISTRATION_TIMEOUT = Duration.ofSeconds(10);
	private static final int CONNECTION_LIMIT_CLOSE_CODE = 1013;
	private static final int REGISTRATION_TIMEOUT_CLOSE_CODE = 1008;
	private static final String CONSOLE_SERVER_ID = "baseline-central";
	private static final String CONSOLE_SERVER_NAME = "Baseline";
	private static final UUID CONSOLE_PLAYER_UUID =
			UUID.nameUUIDFromBytes("baseline-central-console".getBytes(StandardCharsets.UTF_8));

	private final String host;
	private final int port;
	private final int adminPort;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Configuration discordConfiguration;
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
			startConsole();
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

	private void startConsole() {
		Thread consoleThread = new Thread(() -> {
			try (java.io.BufferedReader console = new java.io.BufferedReader(
					new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = console.readLine()) != null) {
					handleConsoleCommand(line);
				}
			} catch (IOException e) {
				System.err.println("Central console input failed: " + e.getMessage());
			}
		}, "baseline-console");
		consoleThread.setDaemon(true);
		consoleThread.start();
	}

	private void handleConsoleCommand(String line) {
		String trimmedLine = line.strip();
		if (trimmedLine.equalsIgnoreCase("help") || trimmedLine.equalsIgnoreCase("/help")) {
			printConsoleHelp();
			return;
		}
		String accountCommand = accountCommand(trimmedLine);
		if (accountCommand != null) {
			try {
				AccountManagementCli.run(accountService,
						accountCommand.isEmpty() ? new String[0] : accountCommand.split("\\s+"));
			} catch (SQLException | IllegalArgumentException e) {
				System.err.println("Account command failed: " + e.getMessage());
			}
			return;
		}
		if (trimmedLine.equalsIgnoreCase("event") || trimmedLine.regionMatches(true, 0, "event ", 0, 6)
				|| trimmedLine.equalsIgnoreCase("/event")
				|| trimmedLine.regionMatches(true, 0, "/event ", 0, 7)) {
			handleConsoleEvent(trimmedLine.startsWith("/") ? trimmedLine.substring(1) : trimmedLine);
			return;
		}
		if (!trimmedLine.startsWith("say ") && !trimmedLine.startsWith("/say ")) {
			if (!trimmedLine.isEmpty()) {
				System.out.println("Usage: say <channel> <message> | event help");
			}
			return;
		}

		String arguments = trimmedLine.startsWith("/") ? trimmedLine.substring(1) : trimmedLine;
		String[] fields = arguments.split("\\s+", 3);
		if (fields.length < 3 || fields[2].isBlank()) {
			System.out.println("Usage: say <channel> <message>");
			return;
		}
		String channel = resolveConsoleChannel(fields[1]);
		String message = fields[2].strip();
		if (message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
			System.out.println("Message must be 1-2000 characters");
			return;
		}

		System.out.printf("[%s] %s: %s%n", channel, CONSOLE_SERVER_NAME, consoleText(message));
		relay.broadcastFrame(BaselineProtocol.encodeChat(new BaselineChatMessage(
				CONSOLE_SERVER_ID, CONSOLE_SERVER_NAME, channel,
				new BaselineUser(CONSOLE_PLAYER_UUID, CONSOLE_SERVER_NAME, Map.of()), message)));
	}

	private static String consoleText(String text) {
		return text.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n");
	}

	private void handleConsoleEvent(String commandLine) {
		String[] fields = commandLine.split("\\s+", 4);
		if (fields.length == 1 || fields.length == 2 && fields[1].equalsIgnoreCase("help")) {
			printEventHelp();
			return;
		}
		if (fields.length < 4) {
			printEventHelp();
			return;
		}

		try {
			String channel = resolveEventChannel(fields[2]);
			BaselineEvent event = consoleEvent(fields[1], channel, fields[3]);
			relay.broadcastFrame(BaselineProtocol.encodeEvent(event));
			System.out.printf("[%s] %s%s%n", channel, event.title(),
					event.content() == null ? "" : ": " + event.content());
		} catch (IllegalArgumentException e) {
			System.err.println("Event command failed: " + e.getMessage());
		}
	}

	static BaselineEvent consoleEvent(String type, String channel, String details) {
		String title;
		String content;
		String colorHex;
		switch (type.toLowerCase(java.util.Locale.ROOT)) {
			case "join" -> {
				title = "Player joined";
				content = details + " joined the server";
				colorHex = "#55FF55";
			}
			case "leave" -> {
				title = "Player left";
				content = details + " left the server";
				colorHex = "#FFAA00";
			}
			case "death" -> {
				title = "Player died";
				content = details;
				colorHex = "#FF5555";
			}
			case "advancement" -> {
				int separator = details.indexOf(' ');
				if (separator <= 0 || separator == details.length() - 1) {
					throw new IllegalArgumentException(
							"Advancement event details must be <player> <advancement>");
				}
				title = "Advancement earned";
				content = details.substring(0, separator) + " earned " + details.substring(separator + 1);
				colorHex = "#AA55FF";
			}
			default -> throw new IllegalArgumentException(
					"Event type must be join, leave, death, or advancement");
		}
		BaselineEvent event = new BaselineEvent(CONSOLE_SERVER_ID, CONSOLE_SERVER_NAME,
				channel, Integer.parseInt(colorHex.substring(1), 16), title, null, null, content);
		BaselineProtocol.validateEvent(event);
		return event;
	}

	private String resolveAdminChannel(String channelOrServer) {
		return resolveAdminChannel(
				channelOrServer, chatScopes, relay.connectedServerNames(), relay::hasChatAudience);
	}

	static String resolveAdminChannel(String channelOrServer, ChatScopeConfiguration chatScopes,
			Map<String, String> connectedServers, Predicate<String> hasChatAudience) {
		if (channelOrServer.equalsIgnoreCase("global")
				|| channelOrServer.equalsIgnoreCase(chatScopes.generalChannelName())
				|| channelOrServer.equalsIgnoreCase(chatScopes.globalChannel())) {
			return chatScopes.globalChannel();
		}
		if (channelOrServer.contains("/")) {
			if (hasChatAudience.test(channelOrServer)) {
				return channelOrServer;
			}
			throw new IllegalArgumentException("Channel must have a network or connected server audience");
		}

		String serverId = resolveConnectedServerId(channelOrServer, connectedServers);
		if (serverId != null) {
			return chatScopes.serverChannel(serverId);
		}
		if (chatScopes.isNetworkScope(channelOrServer)) {
			return chatScopes.globalChannel();
		}
		throw new IllegalArgumentException(
				"Value must be a network channel, a channel with a connected audience, or a connected server ID or name");
	}

	private String resolveEventChannel(String channelOrServer) {
		return resolveAdminChannel(channelOrServer);
	}

	static String resolveConnectedServerId(String destination, Map<String, String> connectedServers) {
		String normalizedId = destination.toLowerCase(java.util.Locale.ROOT);
		if (connectedServers.containsKey(normalizedId)) {
			return normalizedId;
		}
		List<String> matchingServerIds = connectedServers.entrySet().stream()
				.filter(entry -> entry.getValue().equalsIgnoreCase(destination))
				.map(Map.Entry::getKey)
				.toList();
		if (matchingServerIds.size() > 1) {
			throw new IllegalArgumentException("Server name is ambiguous; use its connected server ID");
		}
		return matchingServerIds.isEmpty() ? null : matchingServerIds.get(0);
	}

	private static void printEventHelp() {
		System.out.println("""
				Usage: event <join|leave|death|advancement> <channel-or-server> <details>
				  event join survival Alex
				  event leave survival Alex
				  event death survival Alex was slain by Zombie
				  event advancement survival Alex Stone Age
				Use a network channel, a channel with a connected audience, or a connected server ID or name.
				Event colors and titles match the Minecraft join, leave, death, and advancement announcements.
				""");
	}

	private static void printConsoleHelp() {
		System.out.println("""
				Baseline central console commands
				  help
				    Show this help.
				  stats
				    Show linked accounts, channels, roles, and parent roles.
				  say <channel> <message>
				Send chat to global or a connected server (unknown targets use global).
				  event <join|leave|death|advancement> <channel-or-server> <details>
				    Broadcast a test event; use event help for examples.
				  account <command>
				    Manage accounts, links, nicknames, servers, and roles; use account help for details.
				""");
	}

	private static String accountCommand(String line) {
		String commandLine = line.startsWith("/") ? line.substring(1).stripLeading() : line;
		if (commandLine.equalsIgnoreCase("account")) {
			return "help";
		}
		if (commandLine.regionMatches(true, 0, "account ", 0, "account ".length())) {
			return commandLine.substring("account ".length()).strip();
		}
		String command = commandLine.split("\\s+", 2)[0].toLowerCase(java.util.Locale.ROOT);
		return switch (command) {
			case "help", "stats", "create", "list", "show", "merge", "link", "unlink",
					"nickname", "clear-nickname", "role" -> commandLine;
			default -> null;
		};
	}

	private String resolveConsoleChannel(String channelName) {
		if (channelName.equalsIgnoreCase("global")
				|| channelName.equalsIgnoreCase(chatScopes.generalChannelName())
				|| channelName.equalsIgnoreCase(globalChannel())) {
			return globalChannel();
		}

		if (channelName.contains("/")) {
			return relay.hasChatAudience(channelName) ? channelName : globalChannel();
		}
		String serverId = resolveConnectedServerId(channelName, relay.connectedServerNames());
		if (serverId != null) {
			return chatScopes.serverChannel(serverId);
		}
		if (chatScopes.isNetworkScope(channelName)) {
			return BaselineProtocol.channelForScope(channelName, chatScopes.generalChannelName());
		}
		return globalChannel();
	}

	String executeAdminSay(String channelName, String message) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		if (message == null || message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("Message must be 1-2000 characters");
		}
		String channel = resolveAdminChannel(channelName);
		BaselineChatMessage chatMessage = new BaselineChatMessage(
				CONSOLE_SERVER_ID, CONSOLE_SERVER_NAME, channel,
				new BaselineUser(CONSOLE_PLAYER_UUID, CONSOLE_SERVER_NAME, Map.of()), message);
		relay.broadcastFrame(BaselineProtocol.encodeChat(chatMessage));
		return "Broadcast message to " + channel;
	}

	String executeAdminEvent(String type, String channelOrServer, String details) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		String channel = resolveAdminChannel(channelOrServer);
		BaselineEvent event = consoleEvent(type, channel, details);
		relay.broadcastFrame(BaselineProtocol.encodeEvent(event));
		return "Broadcast " + type + " event to " + channel;
	}

	Map<String, String> connectedServerNames() {
		return relay == null ? Map.of() : relay.connectedServerNames();
	}

	final class RelaySocketServer extends WebSocketServer {
		private final Map<String, ClientConnection> clients = new ConcurrentHashMap<>();
		private final Map<WebSocket, ClientConnection> connections = new ConcurrentHashMap<>();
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

			ClientConnection client = new ClientConnection(socket);
			connections.put(socket, client);
			try {
				ScheduledFuture<?> deadline = registrationTimeoutExecutor.schedule(
						() -> expireUnregisteredConnection(client), registrationTimeout.toMillis(), TimeUnit.MILLISECONDS);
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
			ClientConnection client = connections.remove(socket);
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

		private void expireUnregisteredConnection(ClientConnection client) {
			synchronized (client) {
				if (!client.registrationStarted && connections.get(client.socket) == client) {
					client.registrationExpired = true;
					System.err.printf("Closing WebSocket connection from %s: HELLO registration timed out%n",
							client.socket.getRemoteSocketAddress());
					client.socket.close(REGISTRATION_TIMEOUT_CLOSE_CODE, "HELLO registration timed out");
				}
			}
		}

		@Override
		public void onMessage(WebSocket socket, String json) {
			ClientConnection client = connections.get(socket);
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
			ClientConnection client = connections.get(socket);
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

		private void broadcastFrame(String json) {
			Frame frame = BaselineProtocol.parseFrame(json);
			if (frame.type().equals("CHAT")) {
				broadcastChat(BaselineProtocol.decodeChat(frame), true);
				return;
			}
			if (frame.type().equals("EVENT")) {
				broadcastEvent(BaselineProtocol.decodeEvent(frame));
				return;
			}
			ArrayList<ClientConnection> recipients;
			synchronized (clients) {
				recipients = new ArrayList<>(clients.values());
			}
			for (ClientConnection client : recipients) {
				try {
					client.send(json);
				} catch (RuntimeException e) {
					client.socket.close();
				}
			}
		}

		private void broadcastChat(BaselineChatMessage message, boolean publishToDiscord) {
			String json = BaselineProtocol.encodeChat(message);
			ArrayList<ClientConnection> recipients;
			synchronized (clients) {
				recipients = new ArrayList<>(clients.values());
			}
			for (ClientConnection client : recipients) {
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
			ArrayList<ClientConnection> recipients;
			synchronized (clients) {
				recipients = new ArrayList<>(clients.values());
			}
			for (ClientConnection client : recipients) {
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
			ArrayList<ClientConnection> connectedClients;
			synchronized (clients) {
				connectedClients = new ArrayList<>(clients.values());
			}
			for (ClientConnection client : connectedClients) {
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

	private final class ClientConnection {
		private final WebSocket socket;
		private volatile String id;
		private String name;
		private boolean authenticated;
		private volatile BaselineServerStatus latestStatus;
		private boolean registrationStarted;
		private boolean registrationExpired;
		private ScheduledFuture<?> registrationDeadline;

		private ClientConnection(WebSocket socket) {
			this.socket = socket;
		}

		private synchronized boolean beginRegistration() {
			if (registrationStarted || registrationExpired || !socket.isOpen()) {
				return false;
			}
			registrationStarted = true;
			cancelRegistrationDeadline();
			return true;
		}

		private synchronized void setRegistrationDeadline(ScheduledFuture<?> deadline) {
			registrationDeadline = deadline;
			if (registrationStarted || registrationExpired || !socket.isOpen()) {
				deadline.cancel(false);
			}
		}

		private synchronized void cancelRegistrationDeadline() {
			if (registrationDeadline != null) {
				registrationDeadline.cancel(false);
				registrationDeadline = null;
			}
		}

		private void register(Frame frame) throws IOException {
			id = BaselineProtocol.requireString(frame.data(), "server_id");
			name = BaselineProtocol.requireString(frame.data(), "server_name");
			String profilePictureUrl = optionalString(frame.data(), "profile_picture_url");
			String serverToken = optionalString(frame.data(), "server_token");
			if (!BaselineProtocol.isValidServerId(id)) {
				sendError("Server ID must be kebab case (lowercase letters, numbers, and single hyphens)");
				socket.close();
				return;
			}
			if (id.equals(chatScopes.networkScope())) {
				sendError("Server local scope cannot equal the network scope");
				socket.close();
				return;
			}
			if (name.isBlank() || name.length() > 128) {
				sendError("Server name must be 1-128 characters");
				socket.close();
				return;
			}
			try {
				authenticated = accountService.authenticateServer(id, serverToken);
				if (!authenticated) {
					id = null;
					sendError("Server authentication failed");
					socket.close();
					return;
				}
				if (profilePictureUrl != null) {
					BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
				}
				accountService.registerConnectedServer(id, name, profilePictureUrl);
			} catch (IllegalArgumentException e) {
				sendError(e.getMessage());
				socket.close();
				return;
			} catch (SQLException e) {
				throw new IOException("Could not save server registration: " + e.getMessage(), e);
			}

			synchronized (relay.clients) {
				if (relay.clients.putIfAbsent(id, this) != null) {
					id = null;
					sendError("Server ID is already connected");
					socket.close();
					return;
				}
				send(BaselineProtocol.frame("WELCOME", Map.of(
						"network_scope", chatScopes.networkScope(),
						"server_scope", id,
						"general_channel_name", chatScopes.generalChannelName())));
				Map<UUID, String> nicknames;
				Map<UUID, String> roleColors;
				try {
					nicknames = accountService.minecraftNicknames();
					roleColors = accountService.minecraftRoleColors();
				} catch (SQLException e) {
					throw new IOException("Could not load account display data", e);
				}
				Map<String, String> nicknameDictionary = new java.util.LinkedHashMap<>();
				nicknames.forEach((playerId, nickname) -> nicknameDictionary.put(playerId.toString(), nickname));
				Map<String, String> roleColorDictionary = new java.util.LinkedHashMap<>();
				roleColors.forEach((playerId, color) -> roleColorDictionary.put(playerId.toString(), color));
				send(BaselineProtocol.frame("NICK_SYNC", Map.of(
						"nicknames", nicknameDictionary,
						"role_colors", roleColorDictionary)));
			}
			if (authenticated) {
				sendWhitelistSnapshot();
			}
			System.out.printf("Connected: %s (%s)%n", name, id);
			Integration discord = discordModule;
			if (discord != null) {
				discord.markServerOnline(id, name);
			}
		}

		private String optionalString(JsonObject data, String key) {
			var value = data.get(key);
			if (value == null || value.isJsonNull()) {
				return null;
			}
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Frame field '" + key + "' must be a string or null");
			}
			return value.getAsString();
		}

		private void handleFrame(Frame frame) throws IOException {
			switch (frame.type()) {
				case "QUIT" -> socket.close();
				case "WHITELIST_REQUEST" -> sendWhitelistSnapshot();
				case "NICK_REQUEST" -> handleNicknameRequest(
						BaselineProtocol.requireString(frame.data(), "player_uuid"));
				case "MESSAGE" -> handleMessage(frame);
				case "EVENT" -> handleEvent(frame);
				case "STATUS" -> handleStatus(frame);
				default -> sendError("Expected MESSAGE, EVENT, STATUS, NICK_REQUEST, WHITELIST_REQUEST, or QUIT");
			}
		}

		private void sendWhitelistSnapshot() throws IOException {
			if (!authenticated) {
				sendError("Whitelist sync requires an authenticated Minecraft server");
				return;
			}
			List<UUID> allowedPlayers;
			try {
				allowedPlayers = accountService.whitelistedMinecraftPlayers(id);
			} catch (SQLException e) {
				throw new IOException("Could not load whitelist roles for " + id, e);
			}
			int chunkSize = 200;
			int chunkCount = Math.max(1, (allowedPlayers.size() + chunkSize - 1) / chunkSize);
			if (chunkCount > 1_000) {
				throw new IOException("Whitelist for " + id + " exceeds the supported snapshot size");
			}
			String snapshotId = UUID.randomUUID().toString();
			for (int chunkIndex = 0; chunkIndex < chunkCount; chunkIndex++) {
				int fromIndex = chunkIndex * chunkSize;
				int toIndex = Math.min(fromIndex + chunkSize, allowedPlayers.size());
				List<String> playerUuids = allowedPlayers.subList(fromIndex, toIndex).stream()
						.map(UUID::toString).toList();
				JsonArray playerArray = new JsonArray();
				playerUuids.forEach(playerArray::add);
				JsonObject data = new JsonObject();
				data.addProperty("server_id", id);
				data.addProperty("snapshot_id", snapshotId);
				data.addProperty("chunk_index", chunkIndex);
				data.addProperty("chunk_count", chunkCount);
				data.add("player_uuids", playerArray);
				send(BaselineProtocol.frame("WHITELIST_SYNC", data));
			}
		}

		private void handleImageUpload(ByteBuffer binaryMessage) {
			if (id == null || !socket.isOpen() || relay.clients.get(id) != this) {
				return;
			}
			try {
				BaselineImageUpload upload = BaselineImageUploadCodec.decode(binaryMessage);
				BaselineImageUploadMetadata metadata = upload.metadata();
				if (!isAllowedImageUploadChannel(metadata.channel(), chatScopes, id)) {
					sendError("Channel is not available to this server");
					return;
				}
				BaselineUser suppliedUser = metadata.user();
				if (suppliedUser.nickname() != null
						&& (suppliedUser.nickname().isBlank() || suppliedUser.nickname().length() > 128)) {
					sendError("User nickname must be 1-128 non-blank characters when present");
					return;
				}
				UUID playerUuid = suppliedUser.minecraftUuid();
				BaselineUser resolvedUser = resolveUser(suppliedUser);
				if (playerUuid == null || !playerUuid.equals(resolvedUser.minecraftUuid())) {
					sendError("Resolved image user does not match the Minecraft player");
					return;
				}
				BaselineImageUploadMetadata resolvedMetadata = new BaselineImageUploadMetadata(
						metadata.channel(), resolvedUser, metadata.fileName(), metadata.contentType(),
						metadata.caption(), metadata.byteLength());
				BaselineImageUpload resolvedUpload = new BaselineImageUpload(resolvedMetadata, upload.imageBytes());
				Integration discord = discordModule;
				if (discord == null) {
					sendError("Discord integration is disabled");
					return;
				}
				String sourceServerId = id;
				String sourceServerName = name;
				discord.publishImage(resolvedUpload, published -> {
					if (!published) {
						return;
					}
					BaselineChatMessage shareMessage = imageShareMessage(
							sourceServerId, sourceServerName, resolvedMetadata);
					relay.broadcastChat(shareMessage, false);
					System.out.printf("[%s] %s shared an image%n",
							metadata.channel(), resolvedUser.displayName());
				});
			} catch (IllegalArgumentException e) {
				sendError(e.getMessage());
			} catch (IOException e) {
				System.err.println("Could not process Baseline image upload: " + e.getMessage());
				sendError("Could not process image upload");
			}
		}

		private void handleStatus(Frame frame) throws IOException {
			try {
				BaselineServerStatus status = BaselineProtocol.decodeServerStatus(frame);
				if (!id.equals(status.serverId())) {
					sendError("Status server ID does not match this connection");
					return;
				}
				latestStatus = status;
				publishStatus(status);
			} catch (IllegalArgumentException e) {
				sendError(e.getMessage());
			}
		}

		private void publishLastStatus() throws IOException {
			BaselineServerStatus status = latestStatus;
			if (status != null) {
				publishStatus(status);
			}
		}

		private void publishStatus(BaselineServerStatus status) throws IOException {
			Integration discord = discordModule;
			if (discord == null) {
				return;
			}
			discord.updateServerStatus(status.serverId(), status.serverName(), status.uptimeSeconds(),
					status.players().size(), status.maxPlayers());
		}

		private void handleEvent(Frame frame) {
			try {
				BaselineEvent event = BaselineProtocol.decodeEvent(frame);
				if (!id.equals(event.sourceServerId())) {
					sendError("Event source server ID does not match this connection");
					return;
				}
				if (!chatScopes.canPublish(id, event.channel())) {
					sendError("Channel is not available to this server");
					return;
				}
				BaselineEvent broadcastEvent = new BaselineEvent(
						id, name, event.channel(), event.color(), event.title(),
						event.icon(), event.image(), event.content(), event.author(), event.authorColor());
				Integration discord = discordModule;
				if (discord != null) {
					if (event.title().equals("server_started")) {
						discord.markServerOnline(id, name);
					} else if (event.title().equals("server_closed")) {
						discord.markServerOffline(id, name);
					}
				}
				System.out.printf("[%s] %s%s%n", event.channel(), event.title(),
						event.content() == null || event.content().isBlank()
								? "" : ": " + consoleText(event.content()));
				relay.broadcastFrame(BaselineProtocol.encodeEvent(broadcastEvent));
			} catch (IllegalArgumentException e) {
				sendError(e.getMessage());
			}
		}

		private void handleMessage(Frame frame) throws IOException {
			try {
				String channel = BaselineProtocol.requireString(frame.data(), "channel");
				BaselineUser suppliedUser = BaselineProtocol.decodeUser(
						requireObject(frame.data(), "user"));
				String message = BaselineProtocol.requireString(frame.data(), "message");
				String sourceUsername = BaselineProtocol.optionalString(frame.data(), "source_username");
				if (!chatScopes.canPublish(id, channel)) {
					sendError("Channel is not available to this server");
					return;
				}
				if (suppliedUser.nickname() != null
						&& (suppliedUser.nickname().isBlank() || suppliedUser.nickname().length() > 128)) {
					sendError("User nickname must be 1-128 non-blank characters when present");
					return;
				}
				if (message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
					sendError("Message must be 1-2000 characters");
					return;
				}
				if (sourceUsername != null && (sourceUsername.isBlank() || sourceUsername.length() > 128)) {
					sendError("Original username must be 1-128 non-blank characters when present");
					return;
				}
				BaselineUser user = resolveUser(suppliedUser);
				System.out.printf("[%s] %s: %s%n", channel, user.displayName(), consoleText(message));
				relay.broadcastFrame(BaselineProtocol.encodeChat(new BaselineChatMessage(
						id, name, channel, user, message, "Minecraft",
						sourceUsername == null ? suppliedUser.displayName() : sourceUsername)));
			} catch (IllegalArgumentException e) {
				sendError(e.getMessage());
			}
		}

		private JsonObject requireObject(JsonObject data, String key) {
			var value = data.get(key);
			if (value == null || !value.isJsonObject()) {
				throw new IllegalArgumentException("Frame field '" + key + "' must be an object");
			}
			return value.getAsJsonObject();
		}

		private BaselineUser resolveUser(BaselineUser suppliedUser) throws IOException {
			try {
				return accountService.resolveChatUser(suppliedUser);
			} catch (SQLException e) {
				throw new IOException("Could not resolve chat user " + suppliedUser.id(), e);
			}
		}

		private void handleNicknameRequest(String playerUuid) throws IOException {
			try {
				UUID uuid = UUID.fromString(playerUuid);
				if (!uuid.toString().equalsIgnoreCase(playerUuid)) {
					sendError("Player UUID must be canonical");
					return;
				}
				String nickname = resolveNickname(uuid, "");
				String roleColor = resolveRoleColor(uuid);
				send(BaselineProtocol.frame("NICK", Map.of(
						"player_uuid", uuid.toString(),
						"nickname", nickname,
						"role_color", roleColor == null ? "#FFFFFF" : roleColor)));
			} catch (IllegalArgumentException e) {
				sendError("Nickname request must contain a valid player UUID");
			}
		}

		private synchronized void send(String json) {
			if (socket.isOpen()) {
				socket.send(json);
			}
		}

		private void sendError(String message) {
			send(BaselineProtocol.frame("ERROR", Map.of("message", message)));
		}
	}

	private String resolveNickname(UUID playerId, String fallback) throws IOException {
		try {
			return accountService.nicknameForMinecraft(playerId, fallback);
		} catch (SQLException e) {
			throw new IOException("Could not look up account nickname for " + playerId, e);
		}
	}

	private String resolveRoleColor(UUID playerId) throws IOException {
		try {
			return accountService.roleColorForMinecraft(playerId);
		} catch (SQLException e) {
			throw new IOException("Could not look up account role color for " + playerId, e);
		}
	}
}
