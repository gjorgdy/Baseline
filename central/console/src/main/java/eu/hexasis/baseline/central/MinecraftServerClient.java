package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineProtocol.Frame;
import eu.hexasis.baseline.server.config.GameServerConfig;
import eu.hexasis.baseline.server.config.GameServerConfigDefaults;

import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

public final class MinecraftServerClient {
	private MinecraftServerClient() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length != 0) {
			throw new IllegalArgumentException("Configure the console client in config/baseline-client.json");
		}
		GameServerConfig config = GameServerConfig.loadOrCreate(
				Path.of("config", "baseline-client.json"),
				"console-client", "Console Client", "C",
				BaselineProtocol.serverColorHex("console-client"), "minecraft", new GameServerConfigDefaults());
		UUID playerUuid = UUID.nameUUIDFromBytes(
				(config.serverId() + ":" + config.serverName()).getBytes(StandardCharsets.UTF_8));
		try (HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
			ClientListener listener = new ClientListener(
					config.serverId(), config.serverName(), config.profilePictureUrl(), config.serverToken());
			WebSocket socket = httpClient.newWebSocketBuilder()
					.connectTimeout(Duration.ofSeconds(5))
					.buildAsync(config.endpoint(), listener)
					.get(10, TimeUnit.SECONDS);
			listener.registered.get(10, TimeUnit.SECONDS);
			System.out.printf("Connected to the relay as %s (%s). Type a message or /quit.%n",
					config.serverName(), listener.serverScope);
			printHelp();

			try (java.io.BufferedReader console = new java.io.BufferedReader(
					new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8))) {
				String input;
				while ((input = console.readLine()) != null) {
					String commandLine = input.strip();
					if (commandLine.isEmpty()) {
						continue;
					}

					String command = commandLine.startsWith("/")
							? commandLine.substring(1) : commandLine;
					int separator = command.indexOf(' ');
					String name = separator < 0 ? command : command.substring(0, separator);
					String argument = separator < 0 ? "" : command.substring(separator + 1).stripLeading();

					switch (name.toLowerCase(java.util.Locale.ROOT)) {
						case "help" -> printHelp();
						case "quit", "exit" -> {
							socket.sendText(BaselineProtocol.frame("QUIT", Map.of()), true).join();
							socket.sendClose(WebSocket.NORMAL_CLOSURE, "client quit").join();
							return;
						}
						case "say" -> sendMessage(socket, config, playerUuid,
								listener.localChatChannel(), argument);
						case "global" -> sendMessage(socket, config, playerUuid,
								listener.globalChannel(), argument);
						default -> {
							if (input.startsWith("/")) {
								System.out.println("Unknown command. Type /help for commands.");
							} else if (input.startsWith("!")) {
								sendMessage(socket, config, playerUuid, listener.globalChannel(),
										input.substring(1).stripLeading());
							} else {
								sendMessage(socket, config, playerUuid,
										listener.localChatChannel(), input);
							}
						}
					}
				}
			}
			socket.sendText(BaselineProtocol.frame("QUIT", Map.of()), true).join();
			socket.sendClose(WebSocket.NORMAL_CLOSURE, "client quit").join();
		}
	}

	private static void sendMessage(
				WebSocket socket, GameServerConfig config, UUID playerUuid, String channel, String message) {
		if (message.isBlank()) {
			System.out.println("Message cannot be empty.");
			return;
		}
		var data = new com.google.gson.JsonObject();
		data.addProperty("channel", channel);
		data.add("user", BaselineProtocol.encodeUser(
				new eu.hexasis.baseline.protocol.BaselineUser(playerUuid, config.serverName(), Map.of())));
		data.addProperty("message", message);
		socket.sendText(BaselineProtocol.frame("MESSAGE", data), true).join();
	}

	private static void printHelp() {
		System.out.println("""
				Commands:
				  /help              Show this help
				  /say <message>     Send to this server's scope
				  /global <message>  Send to the network scope
				  /quit              Disconnect and exit

				You can also type a message directly; prefix it with ! for network chat.
				""");
	}

	private static final class ClientListener implements WebSocket.Listener {
		private final String id;
		private final String name;
		private final String profilePictureUrl;
		private final String serverToken;
		private final CompletableFuture<Void> registered = new CompletableFuture<>();
		private final StringBuilder text = new StringBuilder();
		private boolean welcomed;
		private String networkScope = "baseline";
		private String serverScope;
		private String generalChannelName = "general";

		private ClientListener(String id, String name, String profilePictureUrl, String serverToken) {
			this.id = id;
			this.name = name;
			this.profilePictureUrl = profilePictureUrl;
			this.serverToken = serverToken;
			this.serverScope = id;
		}

		private String localChatChannel() {
			return BaselineProtocol.channelForScope(serverScope, generalChannelName);
		}

		private String globalChannel() {
			return BaselineProtocol.channelForScope(networkScope, generalChannelName);
		}

		@Override
		public void onOpen(WebSocket webSocket) {
			var registration = new com.google.gson.JsonObject();
			registration.addProperty("server_name", name);
			registration.addProperty("profile_picture_url", profilePictureUrl);
			registration.addProperty("server_token", serverToken);
			webSocket.sendText(BaselineProtocol.frame("HELLO", registration), true);
			webSocket.request(1);
		}

		@Override
		public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
			text.append(data);
			if (text.length() > BaselineProtocol.MAX_FRAME_LENGTH) {
				registered.completeExceptionally(new IllegalArgumentException("Frame is too long"));
				webSocket.abort();
				return CompletableFuture.completedFuture(null);
			}
			if (last) {
				try {
					Frame frame = BaselineProtocol.parseFrame(text.toString());
					text.setLength(0);
					if (!welcomed && frame.type().equals("WELCOME")) {
						networkScope = channelName(frame.data(), "network_scope");
						serverScope = channelName(frame.data(), "server_scope");
						generalChannelName = channelName(frame.data(), "general_channel_name");
						welcomed = true;
					} else if (frame.type().equals("SYNC")) {
						registered.complete(null);
					} else if (frame.type().equals("CHAT")) {
						var chat = BaselineProtocol.decodeChat(frame);
						System.out.printf("[%s] %s: %s%n",
								chat.channel(), chat.user().displayName(), consoleText(chat.message()));
					} else if (frame.type().equals("EVENT")) {
						var event = BaselineProtocol.decodeEvent(frame);
						System.out.printf("[%s] %s%s%n", event.channel(), event.title(),
								event.content() == null || event.content().isBlank()
										? "" : ": " + event.content());
					} else if (frame.type().equals("ERROR")) {
						String message = BaselineProtocol.requireString(frame.data(), "message");
						System.err.println("Relay server: " + message);
						if (!welcomed) {
							registered.completeExceptionally(new IllegalStateException(message));
						}
					}
				} catch (RuntimeException e) {
					registered.completeExceptionally(e);
					webSocket.abort();
				}
			}
			webSocket.request(1);
			return CompletableFuture.completedFuture(null);
		}

		private static String consoleText(String text) {
			return text.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n");
		}

		@Override
		public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
			registered.completeExceptionally(
					new IllegalStateException("Relay closed the connection: " + reason));
			return CompletableFuture.completedFuture(null);
		}

		@Override
		public void onError(WebSocket webSocket, Throwable error) {
			registered.completeExceptionally(error);
		}

		private String channelName(com.google.gson.JsonObject data, String key) {
			String name = BaselineProtocol.requireString(data, key);
			if (name.length() > 128 || !name.matches("[a-z0-9]+(?:-[a-z0-9]+)*")) {
				throw new IllegalArgumentException(
						"Frame field '" + key + "' must be 1-128 characters of lowercase kebab case");
			}
			return name;
		}
	}
}
