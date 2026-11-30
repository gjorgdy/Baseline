package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class BaselineServer {
	private static final int HANDSHAKE_TIMEOUT_MILLIS = 10_000;
	private static final String CONSOLE_SERVER_ID = "baseline-central";
	private static final String CONSOLE_SERVER_NAME = "Baseline";
	private static final UUID CONSOLE_PLAYER_UUID =
			UUID.nameUUIDFromBytes("baseline-central-console".getBytes(StandardCharsets.UTF_8));

	private final String host;
	private final int port;
	private final NicknameStore nicknameStore;
	private final Map<String, ClientConnection> clients = new ConcurrentHashMap<>();
	private final ExecutorService clientExecutor = Executors.newCachedThreadPool();

	BaselineServer(String host, int port, NicknameStore nicknameStore) {
		this.host = host;
		this.port = port;
		this.nicknameStore = nicknameStore;
	}

	void run() throws IOException {
		try (ServerSocket serverSocket = new ServerSocket()) {
			serverSocket.bind(new InetSocketAddress(host, port));
			System.out.printf("Baseline server listening on %s:%d%n", host, port);
			startConsole();
			while (!serverSocket.isClosed()) {
				clientExecutor.execute(new ClientConnection(serverSocket.accept()));
			}
		} finally {
			clientExecutor.shutdownNow();
			for (ClientConnection client : clients.values()) {
				client.close();
			}
		}
	}

	private void startConsole() {
		Thread consoleThread = new Thread(() -> {
			try (BufferedReader console = new BufferedReader(
					new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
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
		if (!trimmedLine.startsWith("say ") && !trimmedLine.startsWith("/say ")) {
			if (!trimmedLine.isEmpty()) {
				System.out.println("Usage: say <channel> <message>");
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

		System.out.printf("[%s] %s: %s%n", channel, CONSOLE_SERVER_NAME, message);
		broadcast("CHAT\t" + BaselineProtocol.encode(CONSOLE_SERVER_ID) + "\t"
				+ BaselineProtocol.encode(CONSOLE_SERVER_NAME) + "\t"
				+ BaselineProtocol.encode(channel) + "\t"
				+ BaselineProtocol.encode(CONSOLE_PLAYER_UUID.toString()) + "\t"
				+ BaselineProtocol.encode(CONSOLE_SERVER_NAME) + "\t"
				+ BaselineProtocol.encode(message));
	}

	private String resolveConsoleChannel(String channelName) {
		if (channelName.equalsIgnoreCase("global")
				|| channelName.equalsIgnoreCase(BaselineProtocol.GLOBAL_CHANNEL)) {
			return BaselineProtocol.GLOBAL_CHANNEL;
		}

		String serverId = channelName.startsWith("baseline/")
				? channelName.substring("baseline/".length()) : channelName;
		if (BaselineProtocol.isValidServerId(serverId) && clients.containsKey(serverId)) {
			return BaselineProtocol.channelForServer(serverId);
		}
		return BaselineProtocol.GLOBAL_CHANNEL;
	}

	private void broadcast(String line) {
		ArrayList<ClientConnection> recipients;
		synchronized (clients) {
			recipients = new ArrayList<>(clients.values());
		}
		for (ClientConnection client : recipients) {
			try {
				client.send(line);
			} catch (IOException e) {
				client.close();
			}
		}
	}

	private final class ClientConnection implements Runnable {
		private final Socket socket;
		private BufferedReader reader;
		private BufferedWriter writer;
		private String id;
		private String name;

		private ClientConnection(Socket socket) {
			this.socket = socket;
		}

		@Override
		public void run() {
			try {
				socket.setSoTimeout(HANDSHAKE_TIMEOUT_MILLIS);
				reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
				writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

				String hello = readLine();
				if (!register(hello)) {
					return;
				}
				socket.setSoTimeout(0);
				System.out.printf("Connected: %s (%s)%n", name, id);

				String line;
				while ((line = readLine()) != null) {
					if (line.equals("QUIT")) {
						break;
					}
					handleMessage(line);
				}
			} catch (IOException e) {
				if (id != null) {
					System.out.printf("Disconnected: %s (%s)%n", name, id);
				}
			} finally {
				if (id != null) {
					clients.remove(id, this);
				}
				close();
			}
		}

		private boolean register(String hello) throws IOException {
			if (hello == null) {
				return false;
			}

			String[] fields = hello.split("\t", -1);
			if (fields.length != 3 || !fields[0].equals("HELLO")) {
				sendError("Expected HELLO, server-id, and server-name");
				return false;
			}

			try {
				id = BaselineProtocol.decode(fields[1]);
				name = BaselineProtocol.decode(fields[2]);
			} catch (IllegalArgumentException e) {
				sendError("Server ID and name must be URL-safe Base64");
				return false;
			}

			if (!BaselineProtocol.isValidServerId(id) || name.isBlank() || name.length() > 128) {
				sendError("Server ID must be kebab case (lowercase letters, numbers, and single hyphens); name must be 1-128 characters");
				return false;
			}
			synchronized (clients) {
				if (clients.putIfAbsent(id, this) != null) {
					sendError("Server ID is already connected");
					return false;
				}
				send("WELCOME");
				for (Map.Entry<UUID, String> nickname : nicknameStore.all().entrySet()) {
					send("NICK\t" + BaselineProtocol.encode(nickname.getKey().toString())
							+ "\t" + BaselineProtocol.encode(nickname.getValue()));
				}
				send("NICK_END");
			}
			return true;
		}

		private void handleMessage(String line) throws IOException {
			String[] fields = line.split("\t", -1);
			if (fields.length == 2 && fields[0].equals("NICK_REQUEST")) {
				handleNicknameRequest(fields[1]);
				return;
			}
			if (fields.length != 5 || !fields[0].equals("MESSAGE")) {
				sendError("Expected MESSAGE, channel, player UUID, player name, and message text");
				return;
			}

			try {
				String channel = BaselineProtocol.decode(fields[1]);
				String playerUuid = BaselineProtocol.decode(fields[2]);
				String playerName = BaselineProtocol.decode(fields[3]);
				String message = BaselineProtocol.decode(fields[4]);
				if (!BaselineProtocol.isGlobalChannel(channel)
						&& !channel.equals(BaselineProtocol.channelForServer(id))) {
					sendError("Channel is not available to this server");
					return;
				}
				if (!UUID.fromString(playerUuid).toString().equalsIgnoreCase(playerUuid)) {
					sendError("Player UUID must be canonical");
					return;
				}
				if (playerName.isBlank() || playerName.length() > 128) {
					sendError("Player name must be 1-128 characters");
					return;
				}
				if (message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
					sendError("Message must be 1-2000 characters");
					return;
				}
				String displayName = nicknameStore.nicknameFor(UUID.fromString(playerUuid), playerName);
				System.out.printf("[%s] %s: %s%n", channel, displayName, message);
				broadcast("CHAT\t" + BaselineProtocol.encode(id) + "\t"
						+ BaselineProtocol.encode(name) + "\t" + BaselineProtocol.encode(channel)
						+ "\t" + BaselineProtocol.encode(playerUuid) + "\t"
						+ BaselineProtocol.encode(displayName) + "\t" + BaselineProtocol.encode(message));
			} catch (IllegalArgumentException e) {
				sendError("Message fields must be valid URL-safe Base64 and player UUID");
			}
		}

		private void handleNicknameRequest(String encodedPlayerUuid) throws IOException {
			try {
				String playerUuid = BaselineProtocol.decode(encodedPlayerUuid);
				UUID uuid = UUID.fromString(playerUuid);
				if (!uuid.toString().equalsIgnoreCase(playerUuid)) {
					sendError("Player UUID must be canonical");
					return;
				}
				String nickname = nicknameStore.nicknameFor(uuid, "");
				send("NICK\t" + BaselineProtocol.encode(uuid.toString())
						+ "\t" + BaselineProtocol.encode(nickname));
			} catch (IllegalArgumentException e) {
				sendError("Nickname request must contain a valid URL-safe Base64 player UUID");
			}
		}

		private String readLine() throws IOException {
			StringBuilder line = new StringBuilder();
			int character;
			while ((character = reader.read()) != -1) {
				if (character == '\n') {
					return line.toString();
				}
				if (character != '\r') {
					line.append((char) character);
					if (line.length() > BaselineProtocol.MAX_LINE_LENGTH) {
						throw new IOException("Protocol line is too long");
					}
				}
			}
			return line.isEmpty() ? null : line.toString();
		}

		private synchronized void send(String line) throws IOException {
			writer.write(line);
			writer.newLine();
			writer.flush();
		}

		private void sendError(String message) throws IOException {
			send("ERROR\t" + BaselineProtocol.encode(message));
		}

		private void close() {
			try {
				socket.close();
			} catch (IOException ignored) {
				// Closing a connection during shutdown is best-effort.
			}
		}
	}
}
