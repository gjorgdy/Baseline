package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.Link;
import eu.hexasis.baseline.central.objects.UserRole;
import eu.hexasis.baseline.central.stores.AccountService;

import java.io.PrintStream;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

public final class AccountManagementCli {
	private AccountManagementCli() {
	}

	static void runCommandLine(String[] args) throws Exception {
		runCommandLine(args, CentralEnvironmentSettings.empty());
	}

	static void runCommandLine(String[] args, CentralEnvironmentSettings centralEnvironmentSettings) throws Exception {
		Path database = Path.of("data", "baseline.sqlite");
		int commandStart = 0;
		if (args.length >= 2 && args[0].equals("--database")) {
			database = Path.of(args[1]);
			commandStart = 2;
		}
		if (commandStart == args.length || args[commandStart].equals("help")) {
			printHelp();
			return;
		}

		String[] command = Arrays.copyOfRange(args, commandStart, args.length);
		try (AccountService accounts = new AccountService(database)) {
			CentralSettings settings = centralEnvironmentSettings.applyTo(
					CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings()));
			run(accounts, command, System.out, settings.serverId());
		}
	}

	static void run(AccountService accounts, String[] args) throws SQLException {
		run(accounts, args, System.out);
	}

	static void run(AccountService accounts, String[] args, PrintStream output) throws SQLException {
		String centralServerId = CentralSettings.fromStoredValuesOrDefaults(accounts.applicationSettings()).serverId();
		run(accounts, args, output, centralServerId);
	}

	private static void run(AccountService accounts, String[] args, PrintStream output, String centralServerId)
			throws SQLException {
		if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
			printHelp(output);
			return;
		}
		switch (args[0]) {
			case "stats" -> {
				requireLength(args, 1, "stats");
				output.println(BaselineStatisticsFormatter.summary(accounts.statistics()));
			}
			case "create" -> {
				String nickname = args.length == 1 ? null : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
				UUID id = accounts.create(nickname);
				output.println("Created account " + id);
			}
			case "list" -> {
				requireLength(args, 1, "list");
				for (Account account : accounts.list()) {
					output.printf("%s  created=%s  nickname=%s  links=%d  roles=%d%n",
							account.id(), Instant.ofEpochMilli(account.createdAt()),
							account.nickname() == null ? "-" : account.nickname(),
							account.links().size(), account.roles().size());
				}
			}
			case "show" -> {
				requireLength(args, 2, "show <account_id>");
				Account account = requireAccount(accounts, parseId(args[1]));
				output.printf("Account: %s%nCreated: %s%nNickname: %s%n",
						account.id(), Instant.ofEpochMilli(account.createdAt()),
						account.nickname() == null ? "-" : account.nickname());
				output.println("Links:");
				if (account.links().isEmpty()) {
					output.println("  (none)");
				}
				for (Link link : account.links()) {
					output.printf("  %s %s%n", link.platform(), link.externalId());
				}
				output.println("Roles:");
				if (account.roles().isEmpty()) {
					output.println("  (none)");
				}
				for (UserRole role : account.roles()) {
					output.printf("  %s/%s (%s) color=%s priority=%d%n",
							roleScopeName(role.serverId(), centralServerId), role.roleId(), role.displayName(),
							role.color() == null ? "#FFFFFF" : role.color(), role.priority());
				}
			}
			case "merge" -> {
				requireLength(args, 3, "merge <account_id> <account_id>");
				UUID survivor = accounts.merge(parseId(args[1]), parseId(args[2]));
				output.println("Merged accounts. Oldest account retained: " + survivor);
			}
			case "link", "unlink" -> {
				requireLength(args, 4, args[0] + " <account_id> <minecraft|hytale|discord> <external_id>");
				UUID accountId = parseId(args[1]);
				if (args[0].equals("link")) {
					accounts.link(accountId, args[2], args[3]);
					output.println("Linked " + args[2] + " identity to " + accountId);
				} else {
					accounts.unlink(accountId, args[2], args[3]);
					output.println("Unlinked " + args[2] + " identity from " + accountId);
				}
			}
			case "nickname" -> {
				requireLength(args, 3, "nickname <account_id> <nickname>");
				UUID accountId = parseId(args[1]);
				accounts.setNickname(accountId, joinTail(args, 2));
				output.println("Updated nickname for " + accountId);
			}
			case "clear-nickname" -> {
				requireLength(args, 2, "clear-nickname <account_id>");
				UUID accountId = parseId(args[1]);
				accounts.clearNickname(accountId);
				output.println("Cleared nickname for " + accountId);
			}
			case "server" -> {
				if (args.length == 3 && args[1].equals("token")) {
					output.println("Rotated server token (save this in the game server config): "
							+ accounts.createServerToken(args[2]));
					break;
				}
				if (args.length < 4 || !args[1].equals("register")) {
					throw usage("server register <server_id> <display_name> [profile_picture_url] | server token <server_id>");
				}
				String lastArgument = args[args.length - 1];
				String profilePictureUrl = args.length >= 5 && lastArgument.contains("://")
						? lastArgument : null;
				int displayNameEnd = profilePictureUrl == null ? args.length : args.length - 1;
				String displayName = String.join(" ", Arrays.copyOfRange(args, 3, displayNameEnd));
				if (args[2].equals(centralServerId)) {
					throw new IllegalArgumentException("Game server ID must not match the Central Server ID");
				}
				String token = accounts.registerServer(args[2], displayName, profilePictureUrl);
				output.printf("Registered server %s (%s)%n", args[2], displayName);
				output.println("Server token (save this in the game server config): " + token);
			}
			case "role" -> {
				if (args.length < 2) {
					throw usage("role <define|grant|revoke> ...");
				}
				switch (args[1]) {
					case "define" -> {
						if (args.length < 5) {
							throw usage("role define <server_id|*> <role_id> <display_name> [#RRGGBB] [priority]");
						}
						int priority = 0;
						int optionsEnd = args.length;
						if (args[optionsEnd - 1].matches("-?\\d+")) {
							try {
								priority = Integer.parseInt(args[optionsEnd - 1]);
							} catch (NumberFormatException e) {
								throw usage("Role priority must be a 32-bit integer");
							}
							optionsEnd--;
						}
						String color = optionsEnd > 4 && args[optionsEnd - 1].matches("#[0-9a-fA-F]{6}")
								? args[optionsEnd - 1] : null;
						int displayNameEnd = color == null ? optionsEnd : optionsEnd - 1;
						String displayName = String.join(" ", Arrays.copyOfRange(args, 4, displayNameEnd));
						String serverId = roleScope(args[2], centralServerId);
						accounts.registerRole(serverId, args[3], displayName, color, priority);
						output.printf("Registered role %s/%s (%s)%n",
								roleScopeName(serverId, centralServerId), args[3], displayName);
					}
					case "grant", "revoke" -> {
						if (args.length != 5) {
							throw usage("role <grant|revoke> <account_id> <server_id|*> <role_id>");
						}
						UUID accountId = parseId(args[2]);
						String serverId = roleScope(args[3], centralServerId);
						if (args[1].equals("grant")) {
							accounts.grantRole(accountId, serverId, args[4]);
							output.printf("Granted %s/%s to %s%n",
									roleScopeName(serverId, centralServerId), args[4], accountId);
						} else {
							accounts.revokeRole(accountId, serverId, args[4]);
							output.printf("Revoked %s/%s from %s%n",
									roleScopeName(serverId, centralServerId), args[4], accountId);
						}
					}
					default -> throw usage("role <define|grant|revoke> ...");
				}
			}
			default -> throw usage("Unknown command: " + args[0]);
		}
	}


	private static Account requireAccount(AccountService accounts, UUID id) throws SQLException {
		Account account = accounts.find(id);
		if (account == null) {
			throw new IllegalArgumentException("Account does not exist: " + id);
		}
		return account;
	}

	private static UUID parseId(String text) {
		try {
			UUID id = UUID.fromString(text);
			if (!id.toString().equalsIgnoreCase(text)) {
				throw new IllegalArgumentException();
			}
			return id;
		} catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Account ID must be a canonical UUID: " + text, e);
		}
	}

	private static String joinTail(String[] args, int start) {
		return String.join(" ", Arrays.copyOfRange(args, start, args.length));
	}

	private static String roleScopeName(String serverId, String centralServerId) {
		return CentralServerScope.fromStoredScope(serverId, centralServerId);
	}

	private static String roleScope(String scope, String centralServerId) {
		return CentralServerScope.toStoredScope(scope, centralServerId);
	}

	private static void requireLength(String[] args, int expected, String usage) {
		if (args.length != expected) {
			throw usage(usage);
		}
	}

	private static IllegalArgumentException usage(String error) {
		return new IllegalArgumentException(error + System.lineSeparator()
				+ "Run the account CLI with 'help' to see usage.");
	}

	static void printHelp() {
		printHelp(System.out);
	}

	static void printHelp(PrintStream output) {
		output.println("""
				Account management

				Usage: :central:run --args="account [--database <path>] <command>"

				  stats
				  create [nickname]
				  list
				  show <account_id>
				  merge <account_id> <account_id>
				  link <account_id> <minecraft|hytale|discord> <external_id>
				  unlink <account_id> <minecraft|hytale|discord> <external_id>
				  nickname <account_id> <nickname>
				  clear-nickname <account_id>
				  server register <server_id> <display_name> [profile_picture_url]
				  server token <server_id> (rotate/reissue credential)
				  role define <server_id|*> <role_id> <display_name> [#RRGGBB] [priority]
				  role <grant|revoke> <account_id> <server_id|*> <role_id>

				Register a server and define roles before assigning them. Use * as the global scope for roles that apply
				to every server; server-specific roles override no global membership. Higher role priorities take
				precedence; the default priority is 0 and omitted colors display as white.
				""");
	}
}
