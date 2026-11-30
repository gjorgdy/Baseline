package eu.hexasis.baseline.central;

import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

public final class AccountManagementCli {
	private AccountManagementCli() {
	}

	static void runCommandLine(String[] args) throws Exception {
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
		try (AccountStore accounts = new AccountStore(database)) {
			run(accounts, command);
		}
	}

	static void run(AccountStore accounts, String[] args) throws SQLException {
		if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
			printHelp();
			return;
		}
		switch (args[0]) {
			case "create" -> {
				String nickname = args.length == 1 ? null : String.join(" ", Arrays.copyOfRange(args, 1, args.length));
				UUID id = accounts.create(nickname);
				System.out.println("Created account " + id);
			}
			case "list" -> {
				requireLength(args, 1, "list");
				for (AccountStore.Account account : accounts.list()) {
					System.out.printf("%s  created=%s  nickname=%s  links=%d  roles=%d%n",
							account.id(), Instant.ofEpochMilli(account.createdAt()),
							account.nickname() == null ? "-" : account.nickname(),
							account.links().size(), account.roles().size());
				}
			}
			case "show" -> {
				requireLength(args, 2, "show <account_id>");
				AccountStore.Account account = requireAccount(accounts, parseId(args[1]));
				System.out.printf("Account: %s%nCreated: %s%nNickname: %s%n",
						account.id(), Instant.ofEpochMilli(account.createdAt()),
						account.nickname() == null ? "-" : account.nickname());
				System.out.println("Links:");
				if (account.links().isEmpty()) {
					System.out.println("  (none)");
				}
				for (AccountStore.Link link : account.links()) {
					System.out.printf("  %s %s%n", link.platform(), link.externalId());
				}
				System.out.println("Server roles:");
				if (account.roles().isEmpty()) {
					System.out.println("  (none)");
				}
				for (AccountStore.ServerRole role : account.roles()) {
					System.out.printf("  %s/%s%n", role.serverId(), role.roleId());
				}
			}
			case "merge" -> {
				requireLength(args, 3, "merge <account_id> <account_id>");
				UUID survivor = accounts.merge(parseId(args[1]), parseId(args[2]));
				System.out.println("Merged accounts. Oldest account retained: " + survivor);
			}
			case "link", "unlink" -> {
				requireLength(args, 4, args[0] + " <account_id> <minecraft|discord> <external_id>");
				UUID accountId = parseId(args[1]);
				if (args[0].equals("link")) {
					accounts.link(accountId, args[2], args[3]);
					System.out.println("Linked " + args[2] + " identity to " + accountId);
				} else {
					accounts.unlink(accountId, args[2], args[3]);
					System.out.println("Unlinked " + args[2] + " identity from " + accountId);
				}
			}
			case "nickname" -> {
				requireLength(args, 3, "nickname <account_id> <nickname>");
				UUID accountId = parseId(args[1]);
				accounts.setNickname(accountId, joinTail(args, 2));
				System.out.println("Updated nickname for " + accountId);
			}
			case "clear-nickname" -> {
				requireLength(args, 2, "clear-nickname <account_id>");
				UUID accountId = parseId(args[1]);
				accounts.clearNickname(accountId);
				System.out.println("Cleared nickname for " + accountId);
			}
			case "role" -> {
				if (args.length != 5 || !(args[1].equals("grant") || args[1].equals("revoke"))) {
					throw usage("role <grant|revoke> <account_id> <server_id> <role_id>");
				}
				UUID accountId = parseId(args[2]);
				if (args[1].equals("grant")) {
					accounts.grantRole(accountId, args[3], args[4]);
					System.out.printf("Granted %s/%s to %s%n", args[3], args[4], accountId);
				} else {
					accounts.revokeRole(accountId, args[3], args[4]);
					System.out.printf("Revoked %s/%s from %s%n", args[3], args[4], accountId);
				}
			}
			default -> throw usage("Unknown command: " + args[0]);
		}
	}

	private static AccountStore.Account requireAccount(AccountStore accounts, UUID id) throws SQLException {
		AccountStore.Account account = accounts.find(id);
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
		System.out.println("""
				Baseline account management

				Usage: :central:run --args="account [--database <path>] <command>"

				  create [nickname]
				  list
				  show <account_id>
				  merge <account_id> <account_id>
				  link <account_id> <minecraft|discord> <external_id>
				  unlink <account_id> <minecraft|discord> <external_id>
				  nickname <account_id> <nickname>
				  clear-nickname <account_id>
				  role <grant|revoke> <account_id> <server_id> <role_id>

				Role IDs are scoped to a server, e.g. fabric-server/whitelist.
				""");
	}
}
