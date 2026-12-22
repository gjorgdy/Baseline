package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadMetadata;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineServerStatus;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class BaselineServer implements CentralServerOperations {
	private final String host;
	private final int port;
	private final String adminHost;
	private final int adminPort;
	private final String websocketPath;
	private final ChatScopeConfiguration chatScopes;
	private final AccountService accountService;
	private final Configuration discordConfiguration;
	private final boolean adminPanelEnabled;
	private final boolean adminAuthenticationEnabled;
	private final CentralRuntimeServices runtimeServices;
	private final long startupTimeMillis = System.currentTimeMillis();
	private final CentralConsole console;
	private volatile RelaySocketServer relay;
	private volatile Integration discordModule;
	private AdminPanel adminPanel;
	private volatile boolean ready;
	private volatile boolean restartRequested;
	private volatile Thread centralThread;

	BaselineServer(
			String host, int port, String adminHost, int adminPort,
			ChatScopeConfiguration chatScopes, AccountService accountService,
			String websocketPath, Configuration discordConfiguration, boolean adminPanelEnabled,
			boolean adminAuthenticationEnabled,
			CentralRuntimeServices runtimeServices) {
		this.host = host;
		this.port = port;
		this.adminHost = adminHost;
		this.adminPort = adminPort;
		this.websocketPath = websocketPath;
		this.chatScopes = chatScopes;
		this.accountService = accountService;
		this.discordConfiguration = discordConfiguration;
		this.adminPanelEnabled = adminPanelEnabled;
		this.adminAuthenticationEnabled = adminAuthenticationEnabled;
		this.runtimeServices = java.util.Objects.requireNonNull(runtimeServices);
		console = runtimeServices.consoleFactory().apply(this);
	}

	long startupTimeMillis() {
		return startupTimeMillis;
	}

	void broadcastConsoleFrame(String frame) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		relay.broadcastFrame(frame);
	}

	static void validateChannelNames(String prefix, String generalName) {
		new ChatScopeConfiguration(prefix, generalName);
	}

	@Override
	public String adminGlobalChannel() {
		return chatScopes.globalChannel();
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
				sourceServerId + AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX,
				sourceServerName, metadata.channel(), metadata.user(), message,
				"Minecraft", metadata.user().displayName());
	}

	boolean run() throws IOException, InterruptedException {
		centralThread = Thread.currentThread();
		try (PlayerGeolocationService geolocationService =
				runtimeServices.geolocationServiceFactory().apply(accountService)) {
			relay = runtimeServices.relayFactory().apply(this, geolocationService::geolocate);
			relay.start();
			if (!relay.awaitStarted()) {
				relay.stop(1000);
				throw new IOException("Timed out starting WebSocket server");
			}
			try {
				System.out.printf("WebSocket server listening on %s:%d%s%n", host, port, websocketPath);
				if (discordConfiguration.enabled()) {
					discordModule = runtimeServices.discordIntegrationFactory().apply(this, relay);
					discordModule.start();
					relay.refreshDiscordEmojiSnapshots(discordModule.discordEmojis());
					relay.publishConnectedStatuses();
				} else {
					System.out.println("Discord integration is disabled (enable it in DISCORD_ENABLED or admin settings).");
				}
				if (adminPanelEnabled) {
					adminPanel = runtimeServices.adminPanelFactory().create(this);
					adminPanel.start();
					System.out.printf("Admin panel listening on http://%s:%d%n", adminHost, adminPanel.port());
					if (!adminAuthenticationEnabled) {
						System.out.println("OIDC is not configured; the admin panel is unauthenticated and restricted to loopback.");
					}
				} else {
					System.out.println("Admin panel is disabled (set WEB_ADMIN_ENABLED=true to enable it).");
				}
				ready = true;
				System.out.println("Type /help to see available console commands.");
				console.start();
				if (!restartRequested) {
					try {
						new CountDownLatch(1).await();
					} catch (InterruptedException exception) {
						if (!restartRequested) {
							throw exception;
						}
					}
				}
			} finally {
				if (restartRequested) {
					Thread.interrupted();
				}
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
				if (shutdownInterruption != null && !restartRequested) {
					Thread.currentThread().interrupt();
				}
			}
		}
		centralThread = null;
		return restartRequested;
	}

	void requestRestart() {
		restartRequested = true;
		Thread thread = centralThread;
		if (ready && thread != null) {
			thread.interrupt();
		}
	}

	Integration discordIntegration() {
		return discordModule;
	}

	boolean hasChatAudience(String channel) {
		return relay != null && relay.hasChatAudience(channel);
	}

	@Override
	public boolean isReady() {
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

	@Override
	public String executeAdminSay(String channelName, String message) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		return console.executeAdminSay(channelName, message);
	}

	@Override
	public String executeAdminEvent(String type, String channelOrServer, String details) {
		if (relay == null) {
			throw new IllegalStateException("The central relay is not running");
		}
		return console.executeAdminEvent(type, channelOrServer, details);
	}

	@Override
	public Map<String, String> connectedServerNames() {
		return relay == null ? Map.of() : relay.connectedServerNames();
	}

	@Override
	public void addRelayTrafficListener(Consumer<JsonObject> listener) {
		if (relay != null) {
			relay.addTrafficListener(listener);
		}
	}

	@Override
	public void removeRelayTrafficListener(Consumer<JsonObject> listener) {
		if (relay != null) {
			relay.removeTrafficListener(listener);
		}
	}

	@Override
	public List<BaselineOnlinePlayer> onlinePlayers() {
		return relay == null ? List.of() : relay.onlinePlayers();
	}

	@Override
	public JsonObject relayTrafficStatistics() {
		return relay == null ? new JsonObject() : relay.trafficStatistics();
	}

	@Override
	public JsonObject overviewActivity() {
		return relay == null ? new JsonObject() : relay.overviewActivity();
	}

	@Override
	public BaselineServerStatus connectedServerStatus(String serverId) {
		return relay == null ? null : relay.connectedServerStatus(serverId);
	}

	@Override
	public Long lastHeartbeatAtMillis(String serverId) {
		return relay == null ? null : relay.lastHeartbeatAtMillis(serverId);
	}

	void refreshWhitelists() throws IOException {
		if (relay != null) {
			relay.refreshWhitelists();
		}
	}

}
