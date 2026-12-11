package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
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
import java.sql.SQLException;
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
import java.util.function.Supplier;

final class RelaySocketServer extends WebSocketServer {
	static final int REGISTRATION_TIMEOUT_CLOSE_CODE = 1008;
	private static final int MAX_RELAY_CONNECTIONS = 100;
	private static final Duration REGISTRATION_TIMEOUT = Duration.ofSeconds(10);
	private static final int CONNECTION_LIMIT_CLOSE_CODE = 1013;

	final Map<String, RelayClientConnection> clients = new ConcurrentHashMap<>();
	final Map<WebSocket, RelayClientConnection> connections = new ConcurrentHashMap<>();

	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Supplier<Integration> discordModule;
	private final CountDownLatch started = new CountDownLatch(1);
	private final Semaphore connectionPermits;
	private final ScheduledExecutorService registrationTimeoutExecutor;
	private final ThreadPoolExecutor imageUploadExecutor = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(2), runnable -> {
				Thread thread = new Thread(runnable, "baseline-image-upload");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	private final int maxConnections;
	private final Duration registrationTimeout;

	RelaySocketServer(InetSocketAddress address, ChatScopeConfiguration chatScopes,
			AccountService accountService, Supplier<Integration> discordModule) {
		this(address, MAX_RELAY_CONNECTIONS, REGISTRATION_TIMEOUT,
				chatScopes, accountService, discordModule);
	}

	RelaySocketServer(InetSocketAddress address, int maxConnections, Duration registrationTimeout,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Supplier<Integration> discordModule) {
		super(address, List.of(new Draft_6455(List.of(), BaselineProtocol.MAX_IMAGE_UPLOAD_FRAME_BYTES)));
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
		connectionPermits = new Semaphore(maxConnections);
		registrationTimeoutExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "baseline-registration-timeout");
			thread.setDaemon(true);
			return thread;
		});
	}

	Map<String, String> connectedServerNames() {
		Map<String, String> connected = new java.util.LinkedHashMap<>();
		clients.forEach((serverId, client) -> connected.put(serverId, client.name));
		return Map.copyOf(connected);
	}

	BaselineServerStatus connectedServerStatus(String serverId) {
		RelayClientConnection client = clients.get(serverId);
		return client == null ? null : client.latestStatus;
	}

	void refreshWhitelists() throws IOException {
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			client.refreshWhitelistSnapshot();
		}
	}

	void refreshMentionDirectories() {
		List<BaselineUser> mentionUsers;
		try {
			mentionUsers = accountService.mentionUsers();
		} catch (SQLException e) {
			System.err.println("Could not refresh Baseline mention users: " + e.getMessage());
			return;
		}
		for (RelayClientConnection client : List.copyOf(clients.values())) {
			try {
				client.sendMentionSnapshot(mentionUsers);
			} catch (IOException e) {
				System.err.println("Could not send Baseline mention users to " + client.id + ": " + e.getMessage());
				client.socket.close();
			}
		}
	}

	boolean awaitStarted() throws InterruptedException {
		return started.await(10, TimeUnit.SECONDS);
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
					Integration discord = discordModule.get();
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
			shutdownImageUploads();
		}
	}

	void shutdownImageUploads() {
		imageUploadExecutor.shutdownNow();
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
		Integration discord = discordModule.get();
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
		int recipientCount = (int) clients.values().stream()
				.filter(client -> chatScopes.canReceive(client.id, message.channel())).count();
		System.out.printf("[%s] %s: %s (Discord; forwarded to %d connected client%s)%n",
				message.channel(), message.user().displayName(), BaselineServer.consoleText(message.message()),
				recipientCount, recipientCount == 1 ? "" : "s");
		broadcastFrame(json);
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