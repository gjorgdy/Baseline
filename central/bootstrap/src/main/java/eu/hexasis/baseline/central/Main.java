package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminAuthenticator;
import eu.hexasis.baseline.admin.AdminOidcConfiguration;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.admin.PocketIdOidcClient;
import eu.hexasis.baseline.central.stores.AccountRepositoryFactory;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.DiscordEnvironmentSettings;
import eu.hexasis.baseline.discord.DiscordListenerFactory;
import eu.hexasis.baseline.discord.EventTaskExecutor;
import eu.hexasis.baseline.discord.GameProfileResolver;
import eu.hexasis.baseline.discord.Integration;
import eu.hexasis.baseline.discord.PlayerDbProfileResolver;
import eu.hexasis.baseline.discord.Warnings;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class Main {
	private Main() {
	}

	public static void main(String[] args) throws Exception {
		Map<String, String> environment =
				AdminOidcConfiguration.readEnvironmentFile(Path.of(".env"), System.getenv());
		CentralEnvironmentSettings centralEnvironment = CentralEnvironmentSettings.fromEnvironment(environment);
		if (args.length > 0 && args[0].equals("account")) {
			AccountManagementCli.runCommandLine(Arrays.copyOfRange(args, 1, args.length), centralEnvironment);
			return;
		}

		String host = "127.0.0.1";
		int port = 25579;
		String adminHost = "127.0.0.1";
		int adminPort = 25580;
		boolean adminEnabled = parseBoolean(environment.getOrDefault("WEB_ADMIN_ENABLED", "true"),
				"WEB_ADMIN_ENABLED");
		Path databaseFile = Path.of("data", "baseline.sqlite");
		String channelPrefix = "baseline";
		String generalChannelName = "general";

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> port = Integer.parseInt(requireValue(args, ++i, "--port"));
				case "--admin-host" -> adminHost = requireValue(args, ++i, "--admin-host");
				case "--admin-port" -> adminPort = Integer.parseInt(requireValue(args, ++i, "--admin-port"));
				case "--admin-enabled" -> adminEnabled = parseBoolean(requireValue(args, ++i, "--admin-enabled"),
						"--admin-enabled");
				case "--database" -> databaseFile = Path.of(requireValue(args, ++i, "--database"));
				case "--channel-prefix" -> channelPrefix =
						requireValue(args, ++i, "--channel-prefix");
				case "--general-channel-name" -> generalChannelName =
						requireValue(args, ++i, "--general-channel-name");
				default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
			}
		}
		if (adminPort < 1 || adminPort > 65535) {
			throw new IllegalArgumentException("--admin-port must be between 1 and 65535");
		}
		BaselineServer.validateChannelNames(channelPrefix, generalChannelName);
		Optional<AdminOidcConfiguration> oidcConfiguration = adminEnabled
				? AdminOidcConfiguration.fromEnvironmentIfConfigured(environment)
				: Optional.empty();
		if (adminEnabled && oidcConfiguration.isEmpty() && !InetAddress.getByName(adminHost).isLoopbackAddress()) {
			System.out.printf("OIDC is not configured; restricting the admin panel to loopback instead of %s.%n",
					adminHost);
			adminHost = "127.0.0.1";
		}
		DiscordEnvironmentSettings discordEnvironment = DiscordEnvironmentSettings.fromEnvironment(environment);
		GameProfileResolver profileResolver = new PlayerDbProfileResolver(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(),
				URI.create("https://playerdb.co/api/player/"), "Baseline central");

		try (AccountService accounts = new AccountService(
				AccountRepositoryFactory.openDefault(databaseFile), channelPrefix, generalChannelName)) {
			CentralSettings storedSettings = CentralSettings.loadOrInitialize(accounts);
			CentralSettings centralSettings = centralEnvironment.applyTo(storedSettings);
			if (accounts.serverDisplayNames().containsKey(centralSettings.serverId())) {
				throw new IllegalArgumentException("Central Server ID must not match a registered game server ID");
			}
			Configuration effectiveDiscord = discordEnvironment.applyTo(storedSettings.discordConfiguration());
			effectiveDiscord.validate();
			ChatScopeConfiguration chatScopes = new ChatScopeConfiguration(channelPrefix, generalChannelName);
			AdminAuthenticator authenticator = oidcConfiguration.map(PocketIdOidcClient::new).orElse(null);
			Warnings discordWarnings = new Warnings(effectiveDiscord);
			String relayHost = host;
			int relayPort = port;
			String adminListenHost = adminHost;
			int adminListenPort = adminPort;
			try (EventTaskExecutor discordEventTasks = new EventTaskExecutor(discordWarnings)) {
				IpGeolocationClient geolocationClient = new IpGeolocationClient(HttpClient.newBuilder()
						.connectTimeout(Duration.ofSeconds(3))
						.followRedirects(HttpClient.Redirect.NEVER)
						.build());
				DiscordListenerFactory listenerFactory = DiscordListenerFactory.standard();
				CentralRuntimeServices runtimeServices = new CentralRuntimeServices(
						server -> new CentralConsole(accounts, chatScopes, server::broadcastConsoleFrame,
								server::connectedServerNames, server::hasChatAudience),
						accountService -> new PlayerGeolocationService(accountService, geolocationClient),
						(server, playerIpAddressListener) -> new RelaySocketServer(
								new InetSocketAddress(relayHost, relayPort), centralSettings.websocketPath(),
								centralSettings.serverId(), chatScopes, accounts,
								server::discordIntegration, playerIpAddressListener),
						(server, relay) -> new Integration(effectiveDiscord,
								new AccountServiceDiscordAdapter(accounts, centralSettings.serverId()), server.adminGlobalChannel(),
								relay::broadcastDiscordMessage, profileResolver, listenerFactory,
								discordWarnings, discordEventTasks),
					server -> {
						CentralAdminPanelService panelService = createAdminPanelService(accounts, server, profileResolver,
								discordEnvironment, centralEnvironment, centralSettings);
						return new AdminPanel(new InetSocketAddress(adminListenHost, adminListenPort), panelService,
								authenticator, server.startupTimeMillis(), panelService::serverName);
					});
				new BaselineServer(host, port, adminHost, adminPort,
						chatScopes, accounts, centralSettings.websocketPath(), effectiveDiscord,
						adminEnabled, authenticator != null, runtimeServices).run();
			}
		} catch (SQLException e) {
			throw new IllegalStateException("Could not open account database.", e);
		}
	}

	private static CentralAdminPanelService createAdminPanelService(AccountService accounts, BaselineServer server,
			GameProfileResolver profileResolver, DiscordEnvironmentSettings discordEnvironmentSettings,
			CentralEnvironmentSettings centralEnvironmentSettings, CentralSettings centralSettings) {
		ExternalUsernameCache discordUsernameCache = new ExternalUsernameCache(discordUserId -> {
			Integration integration = server.discordIntegration();
			return integration == null
					? CompletableFuture.completedFuture(Optional.empty())
					: integration.resolveDiscordUsername(discordUserId);
		});
		ExternalUsernameCache minecraftUsernameCache = new ExternalUsernameCache(
				profileId -> profileResolver.resolveUsername("minecraft", UUID.fromString(profileId)));
		ExternalUsernameCache hytaleUsernameCache = new ExternalUsernameCache(
				profileId -> profileResolver.resolveUsername("hytale", UUID.fromString(profileId)));
		return new CentralAdminPanelService(accounts, server, new PlayerStatisticsService(accounts, server),
				server::discordIntegration, discordEnvironmentSettings, centralEnvironmentSettings,
				centralSettings.serverName(), centralSettings.serverId(), profileResolver,
				discordUsernameCache, minecraftUsernameCache, hytaleUsernameCache);
	}

	private static String requireValue(String[] args, int index, String option) {
		if (index >= args.length) {
			throw new IllegalArgumentException("Missing value for " + option);
		}
		return args[index];
	}

	private static boolean parseBoolean(String value, String settingName) {
		if (value.equalsIgnoreCase("true")) {
			return true;
		}
		if (value.equalsIgnoreCase("false")) {
			return false;
		}
		throw new IllegalArgumentException(settingName + " must be true or false");
	}

}
