package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminOidcConfiguration;
import eu.hexasis.baseline.admin.PocketIdOidcClient;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.central.stores.AccountRepositoryFactory;
import eu.hexasis.baseline.discord.Configuration;
import eu.hexasis.baseline.discord.DiscordEnvironmentSettings;

import java.net.InetAddress;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

public final class Main {
	private Main() {
	}

	public static void main(String[] args) throws Exception {
		if (args.length > 0 && args[0].equals("account")) {
			AccountManagementCli.runCommandLine(Arrays.copyOfRange(args, 1, args.length));
			return;
		}

		String host = "127.0.0.1";
		int port = 25579;
		String adminHost = "127.0.0.1";
		int adminPort = 25580;
		Map<String, String> environment =
				AdminOidcConfiguration.readEnvironmentFile(Path.of(".env"), System.getenv());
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

		try (AccountService accounts = new AccountService(
				AccountRepositoryFactory.openDefault(databaseFile), channelPrefix, generalChannelName)) {
			CentralSettings storedSettings = CentralSettings.loadOrInitialize(accounts);
			Configuration effectiveDiscord = discordEnvironment.applyTo(storedSettings.discordConfiguration());
			effectiveDiscord.validate();
			CentralSettings settings = new CentralSettings(effectiveDiscord, storedSettings.websocketPath());
			new BaselineServer(host, port, adminHost, adminPort,
					new ChatScopeConfiguration(channelPrefix, generalChannelName), accounts, settings,
					oidcConfiguration.map(PocketIdOidcClient::new).orElse(null), adminEnabled,
					discordEnvironment).run();
		} catch (SQLException e) {
			throw new IllegalStateException("Could not open account database.", e);
		}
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
