package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminAuthenticator;
import eu.hexasis.baseline.admin.AdminOidcConfiguration;
import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.admin.PocketIdOidcClient;
import eu.hexasis.baseline.central.stores.AccountRepositoryFactory;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.central.stores.SqliteAccountRepository;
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
		boolean demoMode = Arrays.asList(args).contains("--demo");
		Map<String, String> environment =
				AdminOidcConfiguration.readEnvironmentFile(Path.of(".env"), System.getenv());
		CentralEnvironmentSettings centralEnvironment = demoMode
				? CentralEnvironmentSettings.empty()
				: CentralEnvironmentSettings.fromEnvironment(environment);
		if (args.length > 0 && args[0].equals("account")) {
			AccountManagementCli.runCommandLine(Arrays.copyOfRange(args, 1, args.length), centralEnvironment);
			return;
		}

		String host = "127.0.0.1";
		Integer portOverride = demoMode ? 25580 : null;
		String adminHost = "127.0.0.1";
		Integer adminPortOverride = demoMode ? 8080 : null;
		boolean adminEnabled = demoMode || parseBoolean(environment.getOrDefault("WEB_ADMIN_ENABLED", "true"),
				"WEB_ADMIN_ENABLED");
		Path databaseFile = Path.of("data", "baseline.sqlite");
		boolean databaseSpecified = false;
		String channelPrefix = "baseline";
		String generalChannelName = "general";

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--demo" -> demoMode = true;
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> portOverride = CentralSettings.parsePort(
					requireValue(args, ++i, "--port"), "--port");
				case "--admin-host" -> adminHost = requireValue(args, ++i, "--admin-host");
				case "--admin-port" -> adminPortOverride = CentralSettings.parsePort(
					requireValue(args, ++i, "--admin-port"), "--admin-port");
				case "--admin-enabled" -> adminEnabled = parseBoolean(requireValue(args, ++i, "--admin-enabled"),
						"--admin-enabled");
				case "--database" -> {
					databaseFile = Path.of(requireValue(args, ++i, "--database"));
					databaseSpecified = true;
				}
				case "--channel-prefix" -> channelPrefix =
						requireValue(args, ++i, "--channel-prefix");
				case "--general-channel-name" -> generalChannelName =
						requireValue(args, ++i, "--general-channel-name");
				default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
			}
		}
		if (demoMode && databaseSpecified) {
			throw new IllegalArgumentException("--database cannot be used with --demo; demo data is always in memory");
		}
		if (demoMode && (!InetAddress.getByName(host).isLoopbackAddress()
				|| !InetAddress.getByName(adminHost).isLoopbackAddress())) {
			throw new IllegalArgumentException("Demo mode only allows loopback relay and web-panel hosts");
		}
		BaselineServer.validateChannelNames(channelPrefix, generalChannelName);
		Optional<AdminOidcConfiguration> oidcConfiguration = adminEnabled && !demoMode
				? AdminOidcConfiguration.fromEnvironmentIfConfigured(environment)
				: Optional.empty();
		CentralEnvironmentSettings configuredCentralEnvironment =
				centralEnvironment.withListenerPortOverrides(adminPortOverride, portOverride);
		if (adminEnabled && oidcConfiguration.isEmpty() && !InetAddress.getByName(adminHost).isLoopbackAddress()) {
			System.out.printf("OIDC is not configured; restricting the admin panel to loopback instead of %s.%n",
					adminHost);
			adminHost = "127.0.0.1";
		}
		DiscordEnvironmentSettings discordEnvironment = demoMode
				? DiscordEnvironmentSettings.empty()
				: DiscordEnvironmentSettings.fromEnvironment(environment);
		GameProfileResolver profileResolver = demoMode ? new DemoGameProfileResolver() : new PlayerDbProfileResolver(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build(),
				URI.create("https://playerdb.co/api/player/"), "Baseline central");
		DemoDiscordBot demoDiscordBot = demoMode ? new DemoDiscordBot() : null;

		try (AccountService accounts = new AccountService(
				demoMode ? SqliteAccountRepository.inMemory() : AccountRepositoryFactory.openDefault(databaseFile),
				channelPrefix, generalChannelName)) {
			Map<String, String> demoServerTokens = demoMode ? DemoDataSeeder.seed(accounts) : Map.of();
			AdminAuthenticator authenticator = oidcConfiguration.map(PocketIdOidcClient::new).orElse(null);
			while (true) {
				CentralSettings storedSettings = CentralSettings.loadOrInitialize(accounts);
				CentralSettings centralSettings = configuredCentralEnvironment.applyTo(storedSettings);
				if (accounts.serverDisplayNames().containsKey(centralSettings.serverId())) {
					throw new IllegalArgumentException("Central Server ID must not match a registered game server ID");
				}
				Configuration effectiveDiscord = discordEnvironment.applyTo(storedSettings.discordConfiguration());
				effectiveDiscord.validate();
				int relayPort = portOverride == null ? centralSettings.websocketPort() : portOverride;
				int adminListenPort = adminPortOverride == null ? centralSettings.webAdminPort() : adminPortOverride;
				CentralSettings.validatePort(relayPort, "WebSocket port");
				CentralSettings.validatePort(adminListenPort, "Web admin port");
				String relayHost = host;
				String adminListenHost = adminHost;
				ChatScopeConfiguration chatScopes = new ChatScopeConfiguration(channelPrefix, generalChannelName);
				Warnings discordWarnings = new Warnings(effectiveDiscord);
				try (DemoGameServerSimulator demoSimulator = demoMode
						? new DemoGameServerSimulator(
							demoRelayUri(relayHost, relayPort, centralSettings.websocketPath()), demoServerTokens)
						: null;
						EventTaskExecutor discordEventTasks = new EventTaskExecutor(discordWarnings)) {
					if (demoSimulator != null) {
						demoSimulator.start();
						System.out.println("Web panel demo is using in-memory data, simulated servers, and loopback-only listeners.");
					}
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
									discordEnvironment, configuredCentralEnvironment, centralSettings, server::requestRestart,
									demoDiscordBot);
							return new AdminPanel(new InetSocketAddress(adminListenHost, adminListenPort), panelService,
									authenticator, server.startupTimeMillis(), panelService::serverName, panelService::webAdminLogo);
						});
					boolean restart = new BaselineServer(relayHost, relayPort, adminListenHost, adminListenPort,
							chatScopes, accounts, centralSettings.websocketPath(), effectiveDiscord,
							adminEnabled, authenticator != null, runtimeServices).run();
					if (!restart) {
						break;
					}
					Thread.interrupted();
					System.out.println("Restarting Central Server with the saved settings.");
				}
			}
		} catch (SQLException e) {
			throw new IllegalStateException("Could not open account database.", e);
		}
	}

	private static URI demoRelayUri(String host, int port, String websocketPath) throws Exception {
		String loopbackAddress = InetAddress.getByName(host).getHostAddress();
		return new URI("ws", null, loopbackAddress, port, websocketPath, null, null);
	}

	private static CentralAdminPanelService createAdminPanelService(AccountService accounts, BaselineServer server,
			GameProfileResolver profileResolver, DiscordEnvironmentSettings discordEnvironmentSettings,
			CentralEnvironmentSettings centralEnvironmentSettings, CentralSettings centralSettings,
			Runnable restartCentral, DemoDiscordBot demoDiscordBot) {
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
				centralSettings.serverName(), centralSettings.serverId(), centralSettings.webAdminLogo(), profileResolver,
				discordUsernameCache, minecraftUsernameCache, hytaleUsernameCache, restartCentral, demoDiscordBot);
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
