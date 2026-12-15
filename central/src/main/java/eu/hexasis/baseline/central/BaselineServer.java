package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.admin.AdminAuthenticator;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.DiscordEnvironmentSettings;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class BaselineServer {
	private final String host;
	private final int port;
	private final String adminHost;
	private final int adminPort;
	private final String websocketPath;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Configuration discordConfiguration;
	private final AdminAuthenticator adminAuthenticator;
	private final boolean adminPanelEnabled;
	private final DiscordEnvironmentSettings discordEnvironmentSettings;
	private final CentralConsole console;
	private volatile RelaySocketServer relay;
	private volatile Integration discordModule;
	private AdminPanel adminPanel;
	private volatile boolean ready;

	BaselineServer(
			String host, int port, String adminHost, int adminPort,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			Configuration discordConfiguration) {
		this(host, port, adminHost, adminPort, chatScopes, accountService,
				new CentralSettings(discordConfiguration, WebSocketPath.DEFAULT_PATH), null);
	}

	BaselineServer(
			String host, int port, String adminHost, int adminPort,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			CentralSettings settings) {
		this(host, port, adminHost, adminPort, chatScopes, accountService, settings, null);
	}

	BaselineServer(
			String host, int port, String adminHost, int adminPort,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			CentralSettings settings, AdminAuthenticator adminAuthenticator) {
		this(host, port, adminHost, adminPort, chatScopes, accountService, settings, adminAuthenticator, true,
				DiscordEnvironmentSettings.empty());
	}

	BaselineServer(
			String host, int port, String adminHost, int adminPort,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			CentralSettings settings, AdminAuthenticator adminAuthenticator, boolean adminPanelEnabled,
			DiscordEnvironmentSettings discordEnvironmentSettings) {
		this.host = host;
		this.port = port;
		this.adminHost = adminHost;
		this.adminPort = adminPort;
		this.websocketPath = settings.websocketPath();
		this.chatScopes = chatScopes;
		this.accountService = accountService;
		this.discordConfiguration = settings.discordConfiguration();
		this.adminAuthenticator = adminAuthenticator;
		this.adminPanelEnabled = adminPanelEnabled;
		this.discordEnvironmentSettings = discordEnvironmentSettings;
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
			String sourceServerId, String sourceServerName,
			BaselineImageUploadMetadata metadata, String discordMediaProxyUrl) {
		if (discordMediaProxyUrl == null || discordMediaProxyUrl.isBlank()) {
			throw new IllegalArgumentException("Discord media proxy URL is required");
		}
		String caption = metadata.caption() == null || metadata.caption().isBlank()
				? null : BaselineProtocol.normalizeEscapedNewlines(metadata.caption());
		String imageLink = "[[" + metadata.fileName() + "]](" + discordMediaProxyUrl + ")";
		String message;
		if (caption == null) {
			message = "Shared an image: " + imageLink;
		} else {
			int captionLength = BaselineProtocol.MAX_MESSAGE_LENGTH - imageLink.length() - 1;
			if (captionLength < 1) {
				message = "Shared an image: " + imageLink;
			} else {
				if (caption.length() > captionLength) {
					caption = caption.substring(0, captionLength);
				}
				message = caption + " " + imageLink;
			}
		}
		if (message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("Discord media proxy URL exceeds the message limit");
		}
		return new BaselineChatMessage(
				sourceServerId + "-image-share", sourceServerName, metadata.channel(), metadata.user(), message,
				"Minecraft", metadata.user().displayName());
	}

	void run() throws IOException, InterruptedException {
		try (PlayerGeolocationService geolocationService = new PlayerGeolocationService(accountService)) {
			relay = new RelaySocketServer(new InetSocketAddress(host, port), websocketPath,
					chatScopes, accountService, () -> discordModule, geolocationService::geolocate);
			relay.start();
			if (!relay.awaitStarted()) {
				relay.stop(1000);
				throw new IOException("Timed out starting WebSocket server");
			}
			try {
				System.out.printf("WebSocket server listening on %s:%d%s%n", host, port, websocketPath);
				if (discordConfiguration.enabled()) {
					discordModule = new Integration(
							discordConfiguration, new AccountServiceDiscordAdapter(accountService),
							globalChannel(), relay::broadcastDiscordMessage);
					discordModule.start();
					relay.publishConnectedStatuses();
				} else {
					System.out.println("Discord integration is disabled (enable it in DISCORD_ENABLED or admin settings).");
				}
				if (adminPanelEnabled) {
					adminPanel = new AdminPanel(new InetSocketAddress(adminHost, adminPort),
							new CentralAdminPanelService(accountService, this, () -> discordModule,
									discordEnvironmentSettings), adminAuthenticator);
					adminPanel.start();
					System.out.printf("Admin panel listening on http://%s:%d%n", adminHost, adminPanel.port());
					if (adminAuthenticator == null) {
						System.out.println("OIDC is not configured; the admin panel is unauthenticated and restricted to loopback.");
					}
				} else {
					System.out.println("Admin panel is disabled (set WEB_ADMIN_ENABLED=true to enable it).");
				}
				ready = true;
				System.out.println("Type /help to see available console commands.");
				console.start();
				new CountDownLatch(1).await();
			} finally {
				ready = false;
				if (adminPanel != null) {
					adminPanel.close();
				}
				InterruptedException shutdownInterruption = null;
				try {
					relay.shutdownGracefully(java.time.Duration.ofSeconds(10));
				} catch (InterruptedException exception) {
					shutdownInterruption = exception;
				}
				if (discordModule != null) {
					discordModule.close();
				}
				try {
					accountService.closeAllPlayerSessions(System.currentTimeMillis());
				} catch (SQLException exception) {
					System.err.println("Could not close active player sessions: " + exception.getMessage());
				}
				if (shutdownInterruption != null) {
					Thread.currentThread().interrupt();
				}
			}
		}
	}

	boolean isReady() {
		return ready;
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

	void addRelayTrafficListener(Consumer<JsonObject> listener) {
		if (relay != null) {
			relay.addTrafficListener(listener);
		}
	}

	void removeRelayTrafficListener(Consumer<JsonObject> listener) {
		if (relay != null) {
			relay.removeTrafficListener(listener);
		}
	}

	List<BaselineOnlinePlayer> onlinePlayers() {
		return relay == null ? List.of() : relay.onlinePlayers();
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
