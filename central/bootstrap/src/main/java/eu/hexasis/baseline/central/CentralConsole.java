package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

final class CentralConsole {
	private static final String CONSOLE_SERVER_ID = "baseline-central";
	private static final String CONSOLE_SERVER_NAME = "Console";
	private static final UUID CONSOLE_PLAYER_UUID =
			UUID.nameUUIDFromBytes("baseline-central-console".getBytes(StandardCharsets.UTF_8));
	private static final AtomicBoolean CONSOLE_THREAD_STARTED = new AtomicBoolean();
	private static final AtomicReference<CentralConsole> ACTIVE_CONSOLE = new AtomicReference<>();

	private final AccountService accountService;
	private final ChatScopeConfiguration chatScopes;
	private final Consumer<String> frameBroadcaster;
	private final Supplier<Map<String, String>> connectedServers;
	private final Predicate<String> hasChatAudience;

	CentralConsole(AccountService accountService, ChatScopeConfiguration chatScopes,
			Consumer<String> frameBroadcaster,
			Supplier<Map<String, String>> connectedServers,
			Predicate<String> hasChatAudience) {
		this.accountService = accountService;
		this.chatScopes = chatScopes;
		this.frameBroadcaster = frameBroadcaster;
		this.connectedServers = connectedServers;
		this.hasChatAudience = hasChatAudience;
	}

	static void printLogicMessage(String message) {
		System.out.println("[Logic] " + consoleText(message));
	}

	void start() {
		ACTIVE_CONSOLE.set(this);
		if (!CONSOLE_THREAD_STARTED.compareAndSet(false, true)) {
			return;
		}
		Thread consoleThread = new Thread(() -> {
			try (java.io.BufferedReader console = new java.io.BufferedReader(
					new java.io.InputStreamReader(System.in, StandardCharsets.UTF_8))) {
				String line;
				while ((line = console.readLine()) != null) {
					CentralConsole activeConsole = ACTIVE_CONSOLE.get();
					if (activeConsole != null) {
						activeConsole.handleCommand(line);
					}
				}
			} catch (java.io.IOException e) {
				System.err.println("Central console input failed: " + e.getMessage());
			}
		}, "baseline-console");
		consoleThread.setDaemon(true);
		consoleThread.start();
	}

	private void handleCommand(String line) {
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
			handleEventCommand(trimmedLine.startsWith("/") ? trimmedLine.substring(1) : trimmedLine);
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

		frameBroadcaster.accept(BaselineProtocol.encodeChat(new BaselineChatMessage(
				CONSOLE_SERVER_ID, CONSOLE_SERVER_NAME, channel,
				new BaselineUser(CONSOLE_PLAYER_UUID, CONSOLE_SERVER_NAME, Map.of()), message)));
	}

	String executeAdminSay(String channelName, String message) {
		if (message == null || message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("Message must be 1-2000 characters");
		}
		String channel = resolveAdminChannel(channelName);
		BaselineChatMessage chatMessage = new BaselineChatMessage(
				CONSOLE_SERVER_ID, CONSOLE_SERVER_NAME, channel,
				new BaselineUser(CONSOLE_PLAYER_UUID, CONSOLE_SERVER_NAME, Map.of()), message);
		frameBroadcaster.accept(BaselineProtocol.encodeChat(chatMessage));
		return "Broadcast message to " + channel;
	}

	String executeAdminEvent(String type, String channelOrServer, String details) {
		String channel = resolveAdminChannel(channelOrServer);
		BaselineEvent event = consoleEvent(type, channel, details);
		frameBroadcaster.accept(BaselineProtocol.encodeEvent(event));
		return "Broadcast " + type + " event to " + channel;
	}

	private void handleEventCommand(String commandLine) {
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
			String channel = resolveAdminChannel(fields[2]);
			BaselineEvent event = consoleEvent(fields[1], channel, fields[3]);
			frameBroadcaster.accept(BaselineProtocol.encodeEvent(event));
		} catch (IllegalArgumentException e) {
			System.err.println("Event command failed: " + e.getMessage());
		}
	}

	private String resolveAdminChannel(String channelOrServer) {
		return resolveAdminChannel(channelOrServer, chatScopes,
				connectedServers.get(), hasChatAudience);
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
				colorHex = "#FF5555";
			}
			case "death" -> {
				title = "Player died";
				content = details;
				colorHex = "#AA0000";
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

	static String consoleText(String text) {
		return text.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n");
	}

	private String resolveConsoleChannel(String channelName) {
		if (channelName.equalsIgnoreCase("global")
				|| channelName.equalsIgnoreCase(chatScopes.generalChannelName())
				|| channelName.equalsIgnoreCase(chatScopes.globalChannel())) {
			return chatScopes.globalChannel();
		}

		if (channelName.contains("/")) {
			return hasChatAudience.test(channelName) ? channelName : chatScopes.globalChannel();
		}
		String serverId = resolveConnectedServerId(channelName, connectedServers.get());
		if (serverId != null) {
			return chatScopes.serverChannel(serverId);
		}
		if (chatScopes.isNetworkScope(channelName)) {
			return BaselineProtocol.channelForScope(channelName, chatScopes.generalChannelName());
		}
		return chatScopes.globalChannel();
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
}