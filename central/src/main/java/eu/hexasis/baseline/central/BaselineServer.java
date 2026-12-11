package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Predicate;

final class BaselineServer {
	private final String host;
	private final int port;
	private final int adminPort;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Configuration discordConfiguration;
	private final CentralConsole console;
	private volatile RelaySocketServer relay;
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
		relay = new RelaySocketServer(
				new InetSocketAddress(host, port), chatScopes, accountService, () -> discordModule);
		accountService.addAccountChangeListener(ignored -> {
			RelaySocketServer currentRelay = relay;
			if (currentRelay != null) {
				currentRelay.refreshMentionDirectories();
			}
		});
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
			relay.shutdownImageUploads();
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

	BaselineServerStatus connectedServerStatus(String serverId) {
		return relay == null ? null : relay.connectedServerStatus(serverId);
	}

	void refreshWhitelists() throws IOException {
		if (relay != null) {
			relay.refreshWhitelists();
		}
	}

}
