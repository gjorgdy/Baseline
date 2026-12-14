package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminOidcConfiguration;
import eu.hexasis.baseline.admin.PocketIdOidcClient;
import eu.hexasis.baseline.central.stores.AccountService;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;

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
		Path databaseFile = Path.of("data", "baseline.sqlite");
		String channelPrefix = "baseline";
		String generalChannelName = "general";

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> port = Integer.parseInt(requireValue(args, ++i, "--port"));
				case "--admin-host" -> adminHost = requireValue(args, ++i, "--admin-host");
				case "--admin-port" -> adminPort = Integer.parseInt(requireValue(args, ++i, "--admin-port"));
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
		AdminOidcConfiguration oidcConfiguration =
				AdminOidcConfiguration.fromEnvironmentFile(Path.of(".env"), System.getenv());

		try (AccountService accounts = new AccountService(databaseFile, channelPrefix, generalChannelName)) {
			CentralSettings settings = CentralSettings.loadOrInitialize(accounts);
			new BaselineServer(host, port, adminHost, adminPort,
					new ChatScopeConfiguration(channelPrefix, generalChannelName), accounts, settings,
					new PocketIdOidcClient(oidcConfiguration)).run();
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

}
