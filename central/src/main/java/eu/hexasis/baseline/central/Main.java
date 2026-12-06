package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Configuration;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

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
		Path databaseFile = Path.of("data", "baseline.sqlite");
		String channelPrefix = "baseline";
		String generalChannelName = "general";
		Map<String, String> serverScopes = new HashMap<>();
		Configuration discordConfiguration = Configuration.load();
		boolean discordEnabled = discordConfiguration.enabled();

		for (int i = 0; i < args.length; i++) {
			switch (args[i]) {
				case "--host" -> host = requireValue(args, ++i, "--host");
				case "--port" -> port = Integer.parseInt(requireValue(args, ++i, "--port"));
				case "--database" -> databaseFile = Path.of(requireValue(args, ++i, "--database"));
				case "--channel-prefix" -> channelPrefix =
						requireValue(args, ++i, "--channel-prefix");
				case "--general-channel-name" -> generalChannelName =
						requireValue(args, ++i, "--general-channel-name");
				case "--server-scope" -> addServerScope(
						serverScopes, requireValue(args, ++i, "--server-scope"));
				case "--discord-enabled" -> discordEnabled = true;
				case "--no-discord" -> discordEnabled = false;
				default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
			}
		}
		discordConfiguration = discordConfiguration.withEnabled(discordEnabled);
		discordConfiguration.validate();
		BaselineServer.validateChannelNames(channelPrefix, generalChannelName, serverScopes);

		try (AccountService accounts = new AccountService(databaseFile)) {
			new BaselineServer(host, port, new ChatScopeConfiguration(channelPrefix, generalChannelName, serverScopes),
					accounts, discordConfiguration).run();
		} catch (SQLException e) {
			throw new IllegalStateException("Could not open Baseline account database.", e);
		}
	}

	private static String requireValue(String[] args, int index, String option) {
		if (index >= args.length) {
			throw new IllegalArgumentException("Missing value for " + option);
		}
		return args[index];
	}

	private static void addServerScope(Map<String, String> serverScopes, String assignment) {
		int separator = assignment.indexOf('=');
		if (separator <= 0 || separator == assignment.length() - 1
				|| assignment.indexOf('=', separator + 1) >= 0) {
			throw new IllegalArgumentException("Server scope must use <server-id>=<scope>");
		}
		String serverId = assignment.substring(0, separator);
		String scope = assignment.substring(separator + 1);
		if (serverScopes.putIfAbsent(serverId, scope) != null) {
			throw new IllegalArgumentException("Server scope was configured more than once for " + serverId);
		}
	}
}
