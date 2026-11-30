package eu.hexasis.baseline.central;

import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

final class AccountStore implements AutoCloseable {
	private static final Pattern NICKNAME_PATTERN =
			Pattern.compile("[A-Za-z0-9_](?:[A-Za-z0-9_ ]{0,30}[A-Za-z0-9_])?");
	private static final Pattern ROLE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");

	record Account(
			UUID id, long creationOrder, long createdAt, String nickname, List<Link> links, List<ServerRole> roles) {
	}

	record Link(String platform, String externalId, long linkedAt) {
	}

	record ServerRole(String serverId, String roleId, long grantedAt) {
	}

	private final Connection connection;

	AccountStore(java.nio.file.Path databasePath) throws SQLException {
		java.nio.file.Path absolutePath = databasePath.toAbsolutePath().normalize();
		java.nio.file.Path parent = absolutePath.getParent();
		try {
			if (parent != null) {
				java.nio.file.Files.createDirectories(parent);
			}
		} catch (java.io.IOException e) {
			throw new SQLException("Could not create database directory " + parent, e);
		}
		connection = DriverManager.getConnection("jdbc:sqlite:" + absolutePath);
		try (Statement statement = connection.createStatement()) {
			statement.execute("PRAGMA foreign_keys = ON");
			statement.execute("PRAGMA busy_timeout = 5000");
			statement.execute("PRAGMA journal_mode = WAL");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS accounts (
						creation_order INTEGER PRIMARY KEY AUTOINCREMENT,
						account_id TEXT NOT NULL UNIQUE,
						created_at INTEGER NOT NULL,
						nickname TEXT
					)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS account_links (
						platform TEXT NOT NULL CHECK (platform IN ('minecraft', 'discord')),
						external_id TEXT NOT NULL,
						account_id TEXT NOT NULL REFERENCES accounts(account_id) ON DELETE CASCADE,
						linked_at INTEGER NOT NULL,
						PRIMARY KEY (platform, external_id)
					)
					""");
			statement.execute("""
					CREATE INDEX IF NOT EXISTS account_links_by_account
					ON account_links(account_id)
					""");
			statement.execute("""
					CREATE TABLE IF NOT EXISTS server_roles (
						account_id TEXT NOT NULL REFERENCES accounts(account_id) ON DELETE CASCADE,
						server_id TEXT NOT NULL,
						role_id TEXT NOT NULL,
						granted_at INTEGER NOT NULL,
						PRIMARY KEY (account_id, server_id, role_id)
					)
					""");
			statement.execute("""
					CREATE INDEX IF NOT EXISTS server_roles_by_server
					ON server_roles(server_id, role_id)
					""");
		} catch (SQLException e) {
			connection.close();
			throw e;
		}
	}

	synchronized UUID create(String nickname) throws SQLException {
		if (nickname != null) {
			validateNickname(nickname);
		}
		UUID id = UUID.randomUUID();
		try (PreparedStatement statement = connection.prepareStatement(
				"INSERT INTO accounts(account_id, created_at, nickname) VALUES (?, ?, ?)")) {
			statement.setString(1, id.toString());
			statement.setLong(2, System.currentTimeMillis());
			statement.setString(3, nickname);
			statement.executeUpdate();
		}
		return id;
	}

	synchronized Account find(UUID accountId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order, account_id, created_at, nickname FROM accounts WHERE account_id = ?")) {
			statement.setString(1, accountId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? loadAccount(result) : null;
			}
		}
	}

	synchronized List<Account> list() throws SQLException {
		List<Account> accounts = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT creation_order, account_id, created_at, nickname FROM accounts ORDER BY creation_order");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				accounts.add(loadAccount(result));
			}
		}
		return List.copyOf(accounts);
	}

	synchronized UUID merge(UUID firstId, UUID secondId) throws SQLException {
		if (firstId.equals(secondId)) {
			requireAccount(firstId);
			return firstId;
		}
		return inTransaction(() -> {
			Account first = find(firstId);
			Account second = find(secondId);
			if (first == null || second == null) {
				throw new IllegalArgumentException("Both account IDs must exist");
			}
			Account oldest = compareAge(first, second) <= 0 ? first : second;
			Account newer = oldest.id().equals(first.id()) ? second : first;

			if (oldest.nickname() == null && newer.nickname() != null) {
				try (PreparedStatement update = connection.prepareStatement(
						"UPDATE accounts SET nickname = ? WHERE account_id = ?")) {
					update.setString(1, newer.nickname());
					update.setString(2, oldest.id().toString());
					update.executeUpdate();
				}
			}
			try (PreparedStatement moveLinks = connection.prepareStatement(
					"UPDATE account_links SET account_id = ? WHERE account_id = ?");
					PreparedStatement moveRoles = connection.prepareStatement("""
							INSERT OR IGNORE INTO server_roles(account_id, server_id, role_id, granted_at)
							SELECT ?, server_id, role_id, granted_at FROM server_roles WHERE account_id = ?
							""");
					PreparedStatement deleteRoles = connection.prepareStatement(
							"DELETE FROM server_roles WHERE account_id = ?");
					PreparedStatement deleteAccount = connection.prepareStatement(
							"DELETE FROM accounts WHERE account_id = ?")) {
				moveLinks.setString(1, oldest.id().toString());
				moveLinks.setString(2, newer.id().toString());
				moveLinks.executeUpdate();
				moveRoles.setString(1, oldest.id().toString());
				moveRoles.setString(2, newer.id().toString());
				moveRoles.executeUpdate();
				deleteRoles.setString(1, newer.id().toString());
				deleteRoles.executeUpdate();
				deleteAccount.setString(1, newer.id().toString());
				deleteAccount.executeUpdate();
			}
			return oldest.id();
		});
	}

	synchronized void link(UUID accountId, String platform, String externalId) throws SQLException {
		requireAccount(accountId);
		String normalizedPlatform = normalizePlatform(platform);
		String normalizedExternalId = normalizeExternalId(normalizedPlatform, externalId);
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT INTO account_links(platform, external_id, account_id, linked_at)
				VALUES (?, ?, ?, ?)
				""")) {
			statement.setString(1, normalizedPlatform);
			statement.setString(2, normalizedExternalId);
			statement.setString(3, accountId.toString());
			statement.setLong(4, System.currentTimeMillis());
			statement.executeUpdate();
		} catch (SQLException e) {
			if (isConstraintViolation(e)) {
				throw new IllegalArgumentException("That " + normalizedPlatform + " identity is already linked");
			}
			throw e;
		}
	}

	synchronized void unlink(UUID accountId, String platform, String externalId) throws SQLException {
		requireAccount(accountId);
		String normalizedPlatform = normalizePlatform(platform);
		String normalizedExternalId = normalizeExternalId(normalizedPlatform, externalId);
		try (PreparedStatement statement = connection.prepareStatement("""
				DELETE FROM account_links
				WHERE account_id = ? AND platform = ? AND external_id = ?
				""")) {
			statement.setString(1, accountId.toString());
			statement.setString(2, normalizedPlatform);
			statement.setString(3, normalizedExternalId);
			if (statement.executeUpdate() == 0) {
				throw new IllegalArgumentException("That identity is not linked to this account");
			}
		}
	}

	synchronized void setNickname(UUID accountId, String nickname) throws SQLException {
		requireAccount(accountId);
		validateNickname(nickname);
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE accounts SET nickname = ? WHERE account_id = ?")) {
			statement.setString(1, nickname);
			statement.setString(2, accountId.toString());
			statement.executeUpdate();
		}
	}

	synchronized void clearNickname(UUID accountId) throws SQLException {
		requireAccount(accountId);
		try (PreparedStatement statement = connection.prepareStatement(
				"UPDATE accounts SET nickname = NULL WHERE account_id = ?")) {
			statement.setString(1, accountId.toString());
			statement.executeUpdate();
		}
	}

	synchronized void grantRole(UUID accountId, String serverId, String roleId) throws SQLException {
		requireAccount(accountId);
		validateRole(serverId, roleId);
		try (PreparedStatement statement = connection.prepareStatement("""
				INSERT OR IGNORE INTO server_roles(account_id, server_id, role_id, granted_at)
				VALUES (?, ?, ?, ?)
				""")) {
			statement.setString(1, accountId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleId);
			statement.setLong(4, System.currentTimeMillis());
			statement.executeUpdate();
		}
	}

	synchronized void revokeRole(UUID accountId, String serverId, String roleId) throws SQLException {
		requireAccount(accountId);
		validateRole(serverId, roleId);
		try (PreparedStatement statement = connection.prepareStatement("""
				DELETE FROM server_roles WHERE account_id = ? AND server_id = ? AND role_id = ?
				""")) {
			statement.setString(1, accountId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleId);
			if (statement.executeUpdate() == 0) {
				throw new IllegalArgumentException("That role is not assigned to this account");
			}
		}
	}

	synchronized boolean hasRole(UUID accountId, String serverId, String roleId) throws SQLException {
		validateRole(serverId, roleId);
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT 1 FROM server_roles
				WHERE account_id = ? AND server_id = ? AND role_id = ?
				""")) {
			statement.setString(1, accountId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	synchronized boolean hasMinecraftRole(UUID playerId, String serverId, String roleId) throws SQLException {
		validateRole(serverId, roleId);
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT 1 FROM account_links l
				JOIN server_roles r ON r.account_id = l.account_id
				WHERE l.platform = 'minecraft' AND l.external_id = ?
					AND r.server_id = ? AND r.role_id = ?
				""")) {
			statement.setString(1, playerId.toString());
			statement.setString(2, serverId);
			statement.setString(3, roleId);
			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	synchronized String nicknameForMinecraft(UUID playerId, String fallback) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT a.nickname
				FROM account_links l JOIN accounts a ON a.account_id = l.account_id
				WHERE l.platform = 'minecraft' AND l.external_id = ? AND a.nickname IS NOT NULL
				""")) {
			statement.setString(1, playerId.toString());
			try (ResultSet result = statement.executeQuery()) {
				return result.next() ? result.getString(1) : fallback;
			}
		}
	}

	synchronized Map<UUID, String> minecraftNicknames() throws SQLException {
		Map<UUID, String> nicknames = new LinkedHashMap<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT l.external_id, a.nickname
				FROM account_links l JOIN accounts a ON a.account_id = l.account_id
				WHERE l.platform = 'minecraft' AND a.nickname IS NOT NULL
				ORDER BY l.linked_at, l.external_id
				""");
				ResultSet result = statement.executeQuery()) {
			while (result.next()) {
				nicknames.put(UUID.fromString(result.getString(1)), result.getString(2));
			}
		}
		return Map.copyOf(nicknames);
	}

	private Account loadAccount(ResultSet result) throws SQLException {
		UUID id = UUID.fromString(result.getString("account_id"));
		List<Link> links = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT platform, external_id, linked_at FROM account_links
				WHERE account_id = ? ORDER BY platform, external_id
				""")) {
			statement.setString(1, id.toString());
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					links.add(new Link(rows.getString("platform"), rows.getString("external_id"),
							rows.getLong("linked_at")));
				}
			}
		}
		List<ServerRole> roles = new ArrayList<>();
		try (PreparedStatement statement = connection.prepareStatement("""
				SELECT server_id, role_id, granted_at FROM server_roles
				WHERE account_id = ? ORDER BY server_id, role_id
				""")) {
			statement.setString(1, id.toString());
			try (ResultSet rows = statement.executeQuery()) {
				while (rows.next()) {
					roles.add(new ServerRole(rows.getString("server_id"), rows.getString("role_id"),
							rows.getLong("granted_at")));
				}
			}
		}
		return new Account(id, result.getLong("creation_order"), result.getLong("created_at"),
				result.getString("nickname"),
				List.copyOf(links), List.copyOf(roles));
	}

	private void requireAccount(UUID accountId) throws SQLException {
		try (PreparedStatement statement = connection.prepareStatement(
				"SELECT 1 FROM accounts WHERE account_id = ?")) {
			statement.setString(1, accountId.toString());
			try (ResultSet result = statement.executeQuery()) {
				if (!result.next()) {
					throw new IllegalArgumentException("Account does not exist: " + accountId);
				}
			}
		}
	}

	private <T> T inTransaction(SqlOperation<T> operation) throws SQLException {
		boolean previousAutoCommit = connection.getAutoCommit();
		connection.setAutoCommit(false);
		try {
			T value = operation.run();
			connection.commit();
			return value;
		} catch (SQLException | RuntimeException e) {
			connection.rollback();
			throw e;
		} finally {
			connection.setAutoCommit(previousAutoCommit);
		}
	}

	private static int compareAge(Account first, Account second) {
		return Long.compare(first.creationOrder(), second.creationOrder());
	}

	private static String normalizePlatform(String platform) {
		String normalized = platform.toLowerCase(Locale.ROOT);
		if (!normalized.equals("minecraft") && !normalized.equals("discord")) {
			throw new IllegalArgumentException("Platform must be minecraft or discord");
		}
		return normalized;
	}

	private static String normalizeExternalId(String platform, String externalId) {
		if (platform.equals("minecraft")) {
			UUID uuid;
			try {
				uuid = UUID.fromString(externalId);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Minecraft identity must be a UUID", e);
			}
			if (!uuid.toString().equalsIgnoreCase(externalId)) {
				throw new IllegalArgumentException("Minecraft UUID must be canonical");
			}
			return uuid.toString();
		}
		if (!externalId.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException("Discord identity must be a numeric account ID");
		}
		return externalId;
	}

	private static void validateNickname(String nickname) {
		if (!NICKNAME_PATTERN.matcher(nickname).matches()) {
			throw new IllegalArgumentException(
					"Nickname must be 1-32 characters using letters, numbers, underscores, and spaces, with no leading or trailing spaces");
		}
	}

	private static void validateRole(String serverId, String roleId) {
		if (!BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Server ID must be lowercase kebab case");
		}
		if (!ROLE_ID_PATTERN.matcher(roleId).matches()) {
			throw new IllegalArgumentException("Role ID must be lowercase kebab case");
		}
	}

	private static boolean isConstraintViolation(SQLException error) {
		for (SQLException current = error; current != null; current = current.getNextException()) {
			if (current.getErrorCode() == 19) {
				return true;
			}
		}
		return false;
	}

	@FunctionalInterface
	private interface SqlOperation<T> {
		T run() throws SQLException;
	}

	@Override
	public synchronized void close() throws SQLException {
		connection.close();
	}
}
