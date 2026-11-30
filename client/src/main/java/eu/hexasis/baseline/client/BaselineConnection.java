package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class BaselineConnection {
	private static final int RECONNECT_DELAY_SECONDS = 5;
	private static final int OUTBOUND_QUEUE_CAPACITY = 256;

	public enum SendResult {
		ACCEPTED,
		NOT_CONNECTED,
		QUEUE_FULL
	}

	private final BaselineClientConfig config;
	private final BaselineLogger logger;
	private final Consumer<BaselineChatMessage> chatHandler;
	private final Consumer<UUID> nicknameUpdateHandler;
	private final LinkedBlockingQueue<String> outbound = new LinkedBlockingQueue<>(OUTBOUND_QUEUE_CAPACITY);
	private final Set<UUID> pendingNicknameLookups = ConcurrentHashMap.newKeySet();
	private final Object connectionLock = new Object();
	private volatile boolean running = true;
	private boolean connected;
	private volatile Socket activeSocket;

	public BaselineConnection(
			BaselineClientConfig config,
			BaselineLogger logger,
			Consumer<BaselineChatMessage> chatHandler) {
		this(config, logger, chatHandler, ignored -> { });
	}

	public BaselineConnection(
			BaselineClientConfig config,
			BaselineLogger logger,
			Consumer<BaselineChatMessage> chatHandler,
			Consumer<UUID> nicknameUpdateHandler) {
		this.config = config;
		this.logger = logger;
		this.chatHandler = chatHandler;
		this.nicknameUpdateHandler = nicknameUpdateHandler;
	}

	public void start() {
		Thread thread = new Thread(this::connectLoop, "baseline-connection");
		thread.setDaemon(true);
		thread.start();
	}

	public SendResult sendChat(UUID playerUuid, String playerName, String text) {
		String displayName = NicknameRegistry.displayNameFor(playerUuid, playerName);
		boolean global = text.startsWith("!");
		String message = normalizeMessage(text);
		if (message.isBlank()) {
			return SendResult.ACCEPTED;
		}

		String channel = global ? BaselineProtocol.GLOBAL_CHANNEL
				: BaselineProtocol.channelForServer(config.serverId());
		synchronized (connectionLock) {
			if (!connected) {
				chatHandler.accept(offlineChatMessage(config, playerUuid, displayName, text));
				return SendResult.NOT_CONNECTED;
			}
			if (!outbound.offer("MESSAGE\t" + BaselineProtocol.encode(channel)
					+ "\t" + BaselineProtocol.encode(playerUuid.toString())
					+ "\t" + BaselineProtocol.encode(displayName)
					+ "\t" + BaselineProtocol.encode(message))) {
				return SendResult.QUEUE_FULL;
			}
		}
		chatHandler.accept(new BaselineChatMessage(
				config.serverId(), config.serverName(), channel, playerUuid, displayName, message));
		return SendResult.ACCEPTED;
	}

	public void requestNickname(UUID playerUuid) {
		pendingNicknameLookups.add(playerUuid);
		synchronized (connectionLock) {
			enqueuePendingNicknameLookups();
		}
	}

	public static BaselineChatMessage offlineChatMessage(
			BaselineClientConfig config, UUID playerUuid, String playerName, String text) {
		String message = normalizeMessage(text);
		return new BaselineChatMessage(config.serverId(), config.serverName(),
				BaselineProtocol.offlineChannelForServer(config.serverId()), playerUuid,
				NicknameRegistry.displayNameFor(playerUuid, playerName), message);
	}

	public static String normalizeMessage(String text) {
		return text.startsWith("!") ? text.substring(1).stripLeading() : text;
	}

	public void stop() {
		running = false;
		synchronized (connectionLock) {
			connected = false;
			outbound.clear();
		}
		Socket socket = activeSocket;
		if (socket != null) {
			try {
				socket.close();
			} catch (IOException e) {
				logger.warn("Error closing Baseline connection.", e);
			}
		}
	}

	private void connectLoop() {
		boolean failureWarningLogged = false;
		while (running) {
			try (Socket socket = new Socket()) {
				activeSocket = socket;
				socket.connect(new InetSocketAddress(config.host(), config.port()), 5_000);
				BufferedReader reader = new BufferedReader(
						new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
				BufferedWriter writer = new BufferedWriter(
						new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

				writeLine(writer, "HELLO\t" + BaselineProtocol.encode(config.serverId())
						+ "\t" + BaselineProtocol.encode(config.serverName()));
				String response = reader.readLine();
				if (!"WELCOME".equals(response)) {
					throw new IOException(response == null
							? "Baseline closed the connection during registration" : response);
				}
				NicknameRegistry.clear();
				String initialMessage;
				while ((initialMessage = reader.readLine()) != null && !initialMessage.equals("NICK_END")) {
					handleServerLine(initialMessage);
				}
				if (initialMessage == null) {
					throw new IOException("Baseline closed the connection during nickname synchronization");
				}
				logger.info("Synchronized " + NicknameRegistry.size() + " nickname(s) from Baseline.");
				NicknameRegistry.snapshot().entrySet().stream()
						.sorted(Map.Entry.comparingByKey())
						.forEach(entry -> logger.info(
								"Nickname: " + entry.getKey() + " -> " + entry.getValue()));

				synchronized (connectionLock) {
					connected = true;
					enqueuePendingNicknameLookups();
				}
				failureWarningLogged = false;
				logger.info("Connected to Baseline at " + config.host() + ":" + config.port()
						+ " as " + config.serverId() + ".");
				Thread writerThread = startWriter(socket, writer);
				try {
					String line;
					while (running && (line = reader.readLine()) != null) {
						handleServerLine(line);
					}
				} finally {
					synchronized (connectionLock) {
						connected = false;
						outbound.clear();
					}
					socket.close();
					writerThread.interrupt();
					writerThread.join(1000);
				}
			} catch (IOException e) {
				if (running && !failureWarningLogged) {
					logger.warn("Baseline connection failed: " + e.getMessage());
					failureWarningLogged = true;
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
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

	private Thread startWriter(Socket socket, BufferedWriter writer) {
		Thread thread = new Thread(() -> {
			try {
				while (running && !socket.isClosed()) {
					String line = outbound.poll(1, TimeUnit.SECONDS);
					if (line != null) {
						writeLine(writer, line);
						synchronized (connectionLock) {
							enqueuePendingNicknameLookups();
						}
					}
				}
			} catch (IOException e) {
				if (running && !socket.isClosed()) {
					logger.warn("Failed to send chat to Baseline: " + e.getMessage());
				}
				try {
					socket.close();
				} catch (IOException closeError) {
					logger.warn("Error closing failed Baseline connection.", closeError);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}, "baseline-writer");
		thread.setDaemon(true);
		thread.start();
		return thread;
	}

	private void handleServerLine(String line) {
		String[] fields = line.split("\t", -1);
		if (fields.length == 7 && fields[0].equals("CHAT")) {
			try {
				String sourceServerId = BaselineProtocol.decode(fields[1]);
				String sourceServerName = BaselineProtocol.decode(fields[2]);
				String channel = BaselineProtocol.decode(fields[3]);
				UUID playerUuid = UUID.fromString(BaselineProtocol.decode(fields[4]));
				String playerName = NicknameRegistry.displayNameFor(
						playerUuid, BaselineProtocol.decode(fields[5]));
				if (NicknameRegistry.setNickname(playerUuid, playerName)) {
					nicknameUpdateHandler.accept(playerUuid);
				}
				pendingNicknameLookups.remove(playerUuid);
				String message = BaselineProtocol.decode(fields[6]);
				if (config.serverId().equals(sourceServerId)) {
					return;
				}
				chatHandler.accept(new BaselineChatMessage(
						sourceServerId, sourceServerName, channel, playerUuid, playerName, message));
			} catch (IllegalArgumentException e) {
				logger.warn("Ignoring malformed chat from Baseline.", e);
			}
		} else if (fields.length == 2 && fields[0].equals("ERROR")) {
			try {
				logger.warn("Baseline: " + BaselineProtocol.decode(fields[1]));
			} catch (IllegalArgumentException e) {
				logger.warn("Received malformed error from Baseline.", e);
			}
		} else if (fields.length == 3 && fields[0].equals("NICK")) {
			try {
				UUID playerId = UUID.fromString(BaselineProtocol.decode(fields[1]));
				String nickname = BaselineProtocol.decode(fields[2]);
				if (NicknameRegistry.setNickname(playerId, nickname)) {
					nicknameUpdateHandler.accept(playerId);
				}
				pendingNicknameLookups.remove(playerId);
			} catch (IllegalArgumentException e) {
				logger.warn("Ignoring malformed nickname from Baseline.", e);
			}
		}
	}

	private void enqueuePendingNicknameLookups() {
		if (!connected) {
			return;
		}
		for (UUID playerId : pendingNicknameLookups) {
			String request = "NICK_REQUEST\t" + BaselineProtocol.encode(playerId.toString());
			if (!outbound.offer(request)) {
				return;
			}
			pendingNicknameLookups.remove(playerId);
		}
	}

	private static void writeLine(BufferedWriter writer, String line) throws IOException {
		writer.write(line);
		writer.newLine();
		writer.flush();
	}
}
